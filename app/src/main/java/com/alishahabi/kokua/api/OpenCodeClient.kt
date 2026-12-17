package com.alishahabi.kokua.api

import com.alishahabi.kokua.data.ModelInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit

class ApiException(
    val code: Int,
    override val message: String,
    val kind: Kind = Kind.OTHER,
) : Exception(message) {
    enum class Kind { AUTH, FORBIDDEN, RATE_LIMIT, NETWORK, SERVER, BAD_REQUEST, OTHER }
}

interface GoGateway {
    suspend fun fetchModels(apiKey: String): List<ModelInfo>
    suspend fun fetchUsage(apiKey: String): UsageInfo?
    suspend fun complete(
        apiKey: String,
        model: String,
        messages: List<ApiMessage>,
        sessionId: String,
    ): String

    suspend fun streamChat(
        apiKey: String,
        model: String,
        messages: List<ApiMessage>,
        tools: List<JsonObject>,
        sessionId: String,
        onEvent: suspend (StreamEvent) -> Unit,
    )

    /** Returns one embedding vector per input, in order. */
    suspend fun embed(apiKey: String, model: String, inputs: List<String>): List<FloatArray>

    // ---- Provider-aware entry points (default: treat the call as OpenCode Go so older fakes work) ----

    suspend fun fetchModels(provider: String, apiKey: String): List<ModelInfo> = fetchModels(apiKey)

    suspend fun fetchUsage(provider: String, apiKey: String): UsageInfo? = fetchUsage(apiKey)

    suspend fun complete(
        provider: String,
        apiKey: String,
        model: String,
        messages: List<ApiMessage>,
        sessionId: String,
    ): String = complete(apiKey, model, messages, sessionId)

    suspend fun streamChat(
        provider: String,
        apiKey: String,
        model: String,
        messages: List<ApiMessage>,
        tools: List<JsonObject>,
        sessionId: String,
        onEvent: suspend (StreamEvent) -> Unit,
    ) = streamChat(apiKey, model, messages, tools, sessionId, onEvent)

    suspend fun embed(provider: String, apiKey: String, model: String, inputs: List<String>): List<FloatArray> =
        embed(apiKey, model, inputs)
}

/**
 * Client for OpenCode Go's OpenAI-compatible gateway.
 *
 * Chat:  POST {base}/openai/v1/chat/completions   (requires x-opencode-session)
 * List:  GET  {base}/v1/models
 * Usage: GET  {base}/v1/usage
 */
class OpenCodeGoClient(
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val http: OkHttpClient = defaultHttpClient(),
    private val json: Json = Json { ignoreUnknownKeys = true; isLenient = true },
    private val reasoningEffortProvider: () -> String = { "default" },
) : GoGateway {

    override suspend fun fetchModels(apiKey: String): List<ModelInfo> {
        val request = Request.Builder()
            .url("$baseUrl/v1/models")
            .header("Authorization", "Bearer ${apiKey.trim()}")
            .header("Accept", "application/json")
            .header("User-Agent", USER_AGENT)
            .get()
            .build()
        val body = executeText(request)
        val root = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull()
            ?: throw ApiException(0, "OpenCode returned an unexpected response while listing models.")
        return parseModels(root)
    }

    override suspend fun fetchUsage(apiKey: String): UsageInfo? {
        val request = Request.Builder()
            .url("$baseUrl/v1/usage")
            .header("Authorization", "Bearer ${apiKey.trim()}")
            .header("Accept", "application/json")
            .header("User-Agent", USER_AGENT)
            .get()
            .build()
        return runCatching {
            val root = json.parseToJsonElement(executeText(request)) as JsonObject
            val usage = root.obj("usage") ?: return null
            fun meter(name: String): UsageMeter? {
                val m = usage.obj(name) ?: return null
                return UsageMeter(
                    percent = m.int("percent") ?: 0,
                    status = m.str("status") ?: "ok",
                    resetsAt = m.str("resetsAt") ?: "",
                )
            }
            val rolling = meter("rolling") ?: return null
            val weekly = meter("weekly") ?: return null
            val monthly = meter("monthly") ?: return null
            UsageInfo(rolling, weekly, monthly)
        }.getOrNull()
    }

    override suspend fun complete(
        apiKey: String,
        model: String,
        messages: List<ApiMessage>,
        sessionId: String,
    ): String {
        val payload = buildJsonObject {
            put("model", model)
            put("messages", messages.toJsonArray())
            put("stream", false)
            val effort = reasoningEffortProvider().trim().lowercase()
            if (effort.isNotEmpty() && effort != "default") put("reasoning_effort", effort)
        }
        val request = chatRequest(apiKey, sessionId, payload, stream = false)
        val body = executeText(request)
        val root = json.parseToJsonElement(body) as? JsonObject
            ?: throw ApiException(0, "Unexpected response from the model.")
        extractError(root)?.let { throw it }
        val message = root.arr("choices")?.firstOrNull()?.let { it as? JsonObject }?.obj("message")
            ?: throw ApiException(0, "The model returned no message.")
        return contentText(message)
    }

    override suspend fun streamChat(
        apiKey: String,
        model: String,
        messages: List<ApiMessage>,
        tools: List<JsonObject>,
        sessionId: String,
        onEvent: suspend (StreamEvent) -> Unit,
    ) {
        val payload = buildJsonObject {
            put("model", model)
            put("messages", messages.toJsonArray())
            put("stream", true)
            val effort = reasoningEffortProvider().trim().lowercase()
            if (effort.isNotEmpty() && effort != "default") put("reasoning_effort", effort)
            if (tools.isNotEmpty()) {
                put("tools", JsonArray(tools))
                put("tool_choice", JsonPrimitive("auto"))
            }
        }
        val request = chatRequest(apiKey, sessionId, payload, stream = true)
        withContext(Dispatchers.IO) {
            val call = http.newCall(request)
            val job = currentCoroutineContext()[Job]
            val handle = job?.invokeOnCompletion { cause -> if (cause != null) call.cancel() }
            try {
                call.execute().use { response ->
                    if (!response.isSuccessful) throw httpError(response)
                    val contentType = response.header("Content-Type").orEmpty().lowercase()
                    val source = response.body?.source()
                        ?: throw ApiException(0, "Empty response from OpenCode.")
                    if (contentType.contains("text/event-stream")) {
                        var sawDone = false
                        while (true) {
                            val line = source.readUtf8Line() ?: break
                            val trimmed = line.trim()
                            if (!trimmed.startsWith("data:")) continue
                            val data = trimmed.removePrefix("data:").trim()
                            if (data.isEmpty()) continue
                            if (data == "[DONE]") {
                                sawDone = true
                                break
                            }
                            val chunk = runCatching { json.parseToJsonElement(data) as? JsonObject }.getOrNull()
                                ?: continue
                            extractError(chunk)?.let { throw it }
                            val choice = chunk.arr("choices")?.firstOrNull() as? JsonObject ?: continue
                            val delta = choice.obj("delta") ?: choice.obj("message")
                            if (delta != null) {
                                val text = delta.str("content")
                                if (!text.isNullOrEmpty()) onEvent(StreamEvent.Text(text))
                                val reasoning = delta.str("reasoning_content") ?: delta.str("reasoning")
                                if (!reasoning.isNullOrEmpty()) onEvent(StreamEvent.Reasoning(reasoning))
                                delta.arr("tool_calls")?.forEachIndexed { fallbackIndex, element ->
                                    val tc = element as? JsonObject ?: return@forEachIndexed
                                    val index = tc.int("index") ?: fallbackIndex
                                    val fn = tc.obj("function")
                                    onEvent(
                                        StreamEvent.ToolCallDelta(
                                            index = index,
                                            id = tc.str("id"),
                                            name = fn?.str("name"),
                                            argumentsDelta = fn?.str("arguments"),
                                        )
                                    )
                                }
                            }
                            choice.str("finish_reason")?.let { onEvent(StreamEvent.Done(it)) }
                        }
                        if (!sawDone) onEvent(StreamEvent.Done(null))
                    } else {
                        // Some gateways / models answer with a plain JSON completion even when stream=true.
                        val text = source.readUtf8()
                        val root = json.parseToJsonElement(text) as? JsonObject
                            ?: throw ApiException(0, "Unexpected response from the model.")
                        extractError(root)?.let { throw it }
                        val choice = root.arr("choices")?.firstOrNull() as? JsonObject
                            ?: throw ApiException(0, "The model returned no choices.")
                        val message = choice.obj("message")
                        if (message != null) {
                            emitMessageEvents(message, onEvent)
                        }
                        onEvent(StreamEvent.Done(choice.str("finish_reason")))
                    }
                }
            } catch (e: CancellationException) {
                call.cancel()
                throw e
            } catch (e: IOException) {
                if (job?.isCancelled == true) throw CancellationException("Cancelled")
                throw ApiException(0, "Couldn't reach OpenCode. Check your internet connection.", ApiException.Kind.NETWORK)
            } finally {
                handle?.dispose()
            }
        }
    }

    override suspend fun embed(apiKey: String, model: String, inputs: List<String>): List<FloatArray> {
        if (inputs.isEmpty()) return emptyList()
        val payload = buildJsonObject {
            put("model", model)
            put("input", buildJsonArray { inputs.forEach { add(JsonPrimitive(it)) } })
        }
        val request = Request.Builder()
            .url("$baseUrl/openai/v1/embeddings")
            .header("Authorization", "Bearer ${apiKey.trim()}")
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .post(payload.toString().toRequestBody(JSON_MEDIA))
            .build()
        val body = executeText(request)
        val root = json.parseToJsonElement(body) as? JsonObject
            ?: throw ApiException(0, "Unexpected response from the embeddings endpoint.")
        extractError(root)?.let { throw it }
        val data = root.arr("data") ?: return emptyList()
        return data.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val arr = obj.arr("embedding") ?: return@mapNotNull null
            FloatArray(arr.size) { i -> (arr[i] as? JsonPrimitive)?.content?.toFloatOrNull() ?: 0f }
        }
    }

    private suspend fun emitMessageEvents(message: JsonObject, onEvent: suspend (StreamEvent) -> Unit) {
        message.str("reasoning_content")?.takeIf { it.isNotEmpty() }?.let { onEvent(StreamEvent.Reasoning(it)) }
        contentText(message).takeIf { it.isNotEmpty() }?.let { onEvent(StreamEvent.Text(it)) }
        message.arr("tool_calls")?.forEachIndexed { index, element ->
            val tc = element as? JsonObject ?: return@forEachIndexed
            val fn = tc.obj("function")
            val args = fn?.str("arguments") ?: fn?.get("arguments")?.toString() ?: "{}"
            onEvent(StreamEvent.ToolCallDelta(index, tc.str("id"), fn?.str("name"), args))
        }
    }

    private fun contentText(message: JsonObject): String {
        val content = message["content"] ?: return ""
        return when (content) {
            is JsonPrimitive -> content.content
            is JsonArray -> content.mapNotNull { part ->
                (part as? JsonObject)?.str("text")
            }.joinToString("")
            else -> ""
        }
    }

    private fun chatRequest(apiKey: String, sessionId: String, payload: JsonObject, stream: Boolean): Request =
        Request.Builder()
            .url("$baseUrl/openai/v1/chat/completions")
            .header("Authorization", "Bearer ${apiKey.trim()}")
            .header("x-opencode-session", sessionId)
            .header("User-Agent", USER_AGENT)
            .header("Accept", if (stream) "text/event-stream" else "application/json")
            .post(payload.toString().toRequestBody(JSON_MEDIA))
            .build()

    private suspend fun executeText(request: Request): String = withContext(Dispatchers.IO) {
        val call = http.newCall(request)
        val job = currentCoroutineContext()[Job]
        val handle = job?.invokeOnCompletion { cause -> if (cause != null) call.cancel() }
        try {
            call.execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) throw httpError(response.code, text, response.message)
                text
            }
        } catch (e: CancellationException) {
            call.cancel()
            throw e
        } catch (e: IOException) {
            if (job?.isCancelled == true) throw CancellationException("Cancelled")
            throw ApiException(0, "Couldn't reach OpenCode. Check your internet connection.", ApiException.Kind.NETWORK)
        } finally {
            handle?.dispose()
        }
    }

    private fun httpError(response: Response): ApiException {
        val text = runCatching { response.body?.string().orEmpty() }.getOrDefault("")
        return httpError(response.code, text, response.message)
    }

    private fun httpError(code: Int, body: String, reason: String): ApiException {
        val serverMessage = parseErrorMessage(body)
        val kind = when (code) {
            401 -> ApiException.Kind.AUTH
            403 -> ApiException.Kind.FORBIDDEN
            429 -> ApiException.Kind.RATE_LIMIT
            in 500..599 -> ApiException.Kind.SERVER
            in 400..499 -> ApiException.Kind.BAD_REQUEST
            else -> ApiException.Kind.OTHER
        }
        val message = when (code) {
            401 -> "Invalid API key or it was revoked. Check your OpenCode Go key in Settings."
            403 -> serverMessage?.takeIf { it.isNotBlank() }
                ?: "This key can't use OpenCode Go. An active Go subscription is required."
            429 -> buildString {
                append("Usage limit reached.")
                if (!serverMessage.isNullOrBlank()) append(" $serverMessage")
                append(" Try again when your limit resets, or pick another model.")
            }
            in 500..599 -> "OpenCode is having trouble right now (HTTP $code). Try again in a moment."
            else -> serverMessage?.takeIf { it.isNotBlank() }
                ?: "Request failed (HTTP $code${if (reason.isNotBlank()) " $reason" else ""})."
        }
        return ApiException(code, message, kind)
    }

    private fun extractError(root: JsonObject): ApiException? {
        val error = root["error"] ?: return null
        val message = when (error) {
            is JsonObject -> error.str("message") ?: error.toString()
            is JsonPrimitive -> error.content
            else -> error.toString()
        }
        // A stream chunk may carry an error object; surface it as a readable API error.
        return ApiException(0, message, ApiException.Kind.OTHER)
    }

    private fun parseErrorMessage(body: String): String? {
        val root = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull() ?: return null
        val error = root["error"]
        return when (error) {
            is JsonObject -> error.str("message") ?: error.toString()
            is JsonPrimitive -> error.content
            null -> root.str("message")
            else -> error.toString()
        }
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://opencode.ai/inference/go"
        const val USER_AGENT = "kokua-android/1.1.0 (Android)"
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(180, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .callTimeout(0, TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(true)
            .build()

        fun parseModels(root: JsonObject): List<ModelInfo> {
            val data = root.arr("data") ?: return emptyList()
            return data.mapNotNull { element ->
                val m = element as? JsonObject ?: return@mapNotNull null
                val id = m.str("id") ?: return@mapNotNull null
                val type = m.str("type")?.lowercase() ?: "chat"
                if (type != "chat") return@mapNotNull null
                val capabilities = m.obj("capabilities")
                val toolsSupported = (capabilities?.obj("tools")?.bool("supported")) ?: true
                if (!toolsSupported) return@mapNotNull null
                val go = m.obj("go")
                val cost = m.obj("cost")?.obj("text")
                ModelInfo(
                    id = id,
                    name = m.str("name")?.takeIf { it.isNotBlank() } ?: id,
                    description = m.str("description") ?: "",
                    context = m.obj("limit")?.int("context") ?: 0,
                    featured = go?.bool("featured") ?: false,
                    training = go?.bool("training") ?: false,
                    free = go != null && (go["monthly_usage"] == null || go["monthly_usage"].toString() == "null"),
                    monthlyUsage = go?.obj("monthly_usage")?.int("go"),
                    hasTools = toolsSupported,
                    inputPrice = cost?.obj("input")?.double("price"),
                    outputPrice = cost?.obj("output")?.double("price"),
                )
            }.sortedWith(
                compareByDescending<ModelInfo> { it.featured }
                    .thenBy { it.training }
                    .thenBy { it.name.lowercase() }
            )
        }
    }
}
