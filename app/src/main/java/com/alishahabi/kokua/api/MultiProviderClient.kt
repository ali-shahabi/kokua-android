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
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.net.URLEncoder

// ---------------------------------------------------------------------------------------------
// Provider configurations
// ---------------------------------------------------------------------------------------------

enum class ModelListKind { OPENROUTER, OPENAI, GEMINI, CUSTOM }

enum class ModelAuth { BEARER, QUERY_KEY }

data class ModelsRequest(
    val url: String,
    val auth: ModelAuth = ModelAuth.BEARER,
    val kind: ModelListKind,
)

data class ProviderConfig(
    val id: String,
    val displayName: String,
    /** Base for OpenAI-compatible /chat/completions and /embeddings. */
    val chatBaseUrl: String,
    val models: ModelsRequest,
    /** Optional auth check endpoint (OpenRouter's /key) hit before listing models. */
    val keyCheckUrl: String? = null,
    val extraHeaders: Map<String, String> = emptyMap(),
    val embeddingsSupported: Boolean = false,
)

object ProviderConfigs {
    val openRouter = ProviderConfig(
        id = AiProviders.OPENROUTER,
        displayName = "OpenRouter",
        chatBaseUrl = "https://openrouter.ai/api/v1",
        models = ModelsRequest(
            url = "https://openrouter.ai/api/v1/models",
            auth = ModelAuth.BEARER,
            kind = ModelListKind.OPENROUTER,
        ),
        keyCheckUrl = "https://openrouter.ai/api/v1/key",
        extraHeaders = mapOf("X-Title" to "Kokua"),
        embeddingsSupported = false,
    )

    val openAi = ProviderConfig(
        id = AiProviders.OPENAI,
        displayName = "OpenAI",
        chatBaseUrl = "https://api.openai.com/v1",
        models = ModelsRequest(
            url = "https://api.openai.com/v1/models",
            auth = ModelAuth.BEARER,
            kind = ModelListKind.OPENAI,
        ),
        embeddingsSupported = true,
    )

    val gemini = ProviderConfig(
        id = AiProviders.GEMINI,
        displayName = "Gemini",
        chatBaseUrl = "https://generativelanguage.googleapis.com/v1beta/openai",
        models = ModelsRequest(
            url = "https://generativelanguage.googleapis.com/v1beta/models",
            auth = ModelAuth.QUERY_KEY,
            kind = ModelListKind.GEMINI,
        ),
        embeddingsSupported = false,
    )

    val all: Map<String, ProviderConfig> = listOf(openRouter, openAi, gemini).associateBy { it.id }

    /** Config for a user-supplied OpenAI-compatible endpoint (already normalized base URL). */
    fun custom(baseUrl: String): ProviderConfig = ProviderConfig(
        id = AiProviders.CUSTOM,
        displayName = "Custom endpoint",
        chatBaseUrl = baseUrl,
        models = ModelsRequest(
            url = "$baseUrl/models",
            auth = ModelAuth.BEARER,
            kind = ModelListKind.CUSTOM,
        ),
        embeddingsSupported = false,
    )
}

/**
 * Normalizes a user-entered OpenAI-compatible base URL:
 *  - trims whitespace, adds https:// when no scheme is given;
 *  - only http/https URLs are accepted;
 *  - strips a trailing /chat/completions (people often paste the full endpoint);
 *  - appends /v1 when the URL has no path (so "https://api.example.com" works);
 *  - strips trailing slashes, query and fragment.
 * Returns null when the input is blank or not a valid URL.
 */
fun normalizeCustomBaseUrl(raw: String): String? {
    var text = raw.trim()
    if (text.isEmpty()) return null
    val hasScheme = text.contains("://")
    if (hasScheme && !text.startsWith("http://", ignoreCase = true) && !text.startsWith("https://", ignoreCase = true)) {
        return null
    }
    if (!hasScheme) text = "https://$text"
    val url = text.toHttpUrlOrNull() ?: return null
    if (url.host.isBlank()) return null
    // Remote endpoints must use HTTPS; plain http is accepted only for local/LAN servers
    // (e.g. Ollama/LM Studio on localhost, 10.0.2.2 or a private-network IP).
    if (url.scheme == "http" && !isLocalHost(url.host)) return null
    var path = url.encodedPath.trimEnd('/')
    if (path.endsWith("/chat/completions")) path = path.removeSuffix("/chat/completions")
    if (path.isEmpty()) path = "/v1"
    val rebuilt = url.newBuilder().encodedPath(path).query(null).fragment(null).build()
    return rebuilt.toString().trimEnd('/')
}

private fun isLocalHost(host: String): Boolean {
    val h = host.lowercase().trim('[', ']')
    if (h == "localhost" || h == "127.0.0.1" || h == "::1" || h == "10.0.2.2" || h.endsWith(".local")) return true
    val parts = h.split('.').map { it.toIntOrNull() ?: return false }
    if (parts.size != 4 || parts.any { it !in 0..255 }) return false
    return parts[0] == 10 ||
        (parts[0] == 192 && parts[1] == 168) ||
        (parts[0] == 172 && parts[1] in 16..31)
}

/** Parses GET {baseUrl}/models from any OpenAI-compatible server. */
internal fun parseCustomModels(root: JsonObject): List<ModelInfo> {
    val data = root.arr("data")?.takeIf { it.isNotEmpty() } ?: root.arr("models") ?: return emptyList()
    return data.mapNotNull { element ->
        val m = element as? JsonObject ?: return@mapNotNull null
        val id = m.str("id")?.takeIf { it.isNotBlank() } ?: m.str("name")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
        val display = m.str("display_name")?.takeIf { it.isNotBlank() }
            ?: m.str("name")?.takeIf { it.isNotBlank() && it != id }
            ?: id
        ModelInfo(
            id = id,
            name = display,
            description = m.str("description").orEmpty().trim().lineSequence().firstOrNull().orEmpty().take(160),
            context = m.int("context_length") ?: m.int("context_window") ?: m.obj("top_provider")?.int("context_length") ?: 0,
            featured = false,
            hasTools = true,
        )
    }.distinctBy { it.id }.sortedBy { it.id.lowercase() }
}

// ---------------------------------------------------------------------------------------------
// OpenAI-compatible chat client used by OpenRouter, OpenAI and Gemini (compat endpoint)
// ---------------------------------------------------------------------------------------------

class OpenAiCompatibleClient(
    private val config: ProviderConfig,
    private val http: OkHttpClient = OpenCodeGoClient.defaultHttpClient(),
    private val json: Json = Json { ignoreUnknownKeys = true; isLenient = true },
    private val reasoningEffortProvider: () -> String = { "default" },
) : GoGateway {

    /** Model listing and key validation happen in [MultiProviderGateway]. */
    override suspend fun fetchModels(apiKey: String): List<ModelInfo> = emptyList()

    override suspend fun fetchUsage(apiKey: String): UsageInfo? = null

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
            applyReasoningEffort()
        }
        val body = executeText(chatRequest(apiKey, payload, stream = false))
        val root = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull()
            ?: throw ApiException(0, "Unexpected response from ${config.displayName}.")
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
            applyReasoningEffort()
            if (tools.isNotEmpty()) {
                put("tools", JsonArray(tools))
                put("tool_choice", JsonPrimitive("auto"))
            }
        }
        val request = chatRequest(apiKey, payload, stream = true)
        withContext(Dispatchers.IO) {
            val call = http.newCall(request)
            val job = currentCoroutineContext()[Job]
            val handle = job?.invokeOnCompletion { cause -> if (cause != null) call.cancel() }
            try {
                call.execute().use { response ->
                    if (!response.isSuccessful) throw httpError(response)
                    val contentType = response.header("Content-Type").orEmpty().lowercase()
                    val source = response.body?.source()
                        ?: throw ApiException(0, "Empty response from ${config.displayName}.")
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
                                val text = contentText(delta)
                                if (text.isNotEmpty()) onEvent(StreamEvent.Text(text))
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
                                            argumentsDelta = fn?.str("arguments") ?: fn?.get("arguments")?.toString(),
                                        )
                                    )
                                }
                            }
                            choice.str("finish_reason")?.let { onEvent(StreamEvent.Done(it)) }
                        }
                        if (!sawDone) onEvent(StreamEvent.Done(null))
                    } else {
                        // Some providers answer with a plain JSON completion even when stream=true.
                        val text = source.readUtf8()
                        val root = json.parseToJsonElement(text) as? JsonObject
                            ?: throw ApiException(0, "Unexpected response from ${config.displayName}.")
                        extractError(root)?.let { throw it }
                        val choice = root.arr("choices")?.firstOrNull() as? JsonObject
                            ?: throw ApiException(0, "The model returned no choices.")
                        val message = choice.obj("message")
                        if (message != null) {
                            contentText(message).takeIf { it.isNotEmpty() }?.let { onEvent(StreamEvent.Text(it)) }
                            message.str("reasoning_content")?.takeIf { it.isNotEmpty() }
                                ?.let { onEvent(StreamEvent.Reasoning(it)) }
                            message.arr("tool_calls")?.forEachIndexed { index, element ->
                                val tc = element as? JsonObject ?: return@forEachIndexed
                                val fn = tc.obj("function")
                                val args = fn?.str("arguments") ?: fn?.get("arguments")?.toString() ?: "{}"
                                onEvent(StreamEvent.ToolCallDelta(index, tc.str("id"), fn?.str("name"), args))
                            }
                        }
                        onEvent(StreamEvent.Done(choice.str("finish_reason")))
                    }
                }
            } catch (e: CancellationException) {
                call.cancel()
                throw e
            } catch (e: IOException) {
                if (job?.isCancelled == true) throw CancellationException("Cancelled")
                throw ApiException(
                    0,
                    "Couldn't reach ${config.displayName}. Check your internet connection.",
                    ApiException.Kind.NETWORK,
                )
            } finally {
                handle?.dispose()
            }
        }
    }

    override suspend fun embed(apiKey: String, model: String, inputs: List<String>): List<FloatArray> {
        if (!config.embeddingsSupported || inputs.isEmpty()) return emptyList()
        val payload = buildJsonObject {
            put("model", model)
            put("input", buildJsonArray { inputs.forEach { add(JsonPrimitive(it)) } })
        }
        val request = baseRequestBuilder("${config.chatBaseUrl}/embeddings", apiKey)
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

    /** OpenAI uses `reasoning_effort`; OpenRouter's unified API uses `reasoning: { effort }`. */
    private fun kotlinx.serialization.json.JsonObjectBuilder.applyReasoningEffort() {
        val effort = reasoningEffortProvider().trim().lowercase()
        if (effort.isBlank() || effort == "default") return
        if (config.id == AiProviders.OPENROUTER) {
            put("reasoning", buildJsonObject { put("effort", effort) })
        } else {
            put("reasoning_effort", effort)
        }
    }

    private fun chatRequest(apiKey: String, payload: JsonObject, stream: Boolean): Request =
        baseRequestBuilder("${config.chatBaseUrl}/chat/completions", apiKey)
            .header("Accept", if (stream) "text/event-stream" else "application/json")
            .post(payload.toString().toRequestBody(JSON_MEDIA))
            .build()

    private fun baseRequestBuilder(url: String, apiKey: String): Request.Builder {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", OpenCodeGoClient.USER_AGENT)
        // Local/custom OpenAI-compatible servers may not need a key at all.
        if (apiKey.trim().isNotEmpty()) builder.header("Authorization", "Bearer ${apiKey.trim()}")
        config.extraHeaders.forEach { (name, value) -> builder.header(name, value) }
        return builder
    }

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
            throw ApiException(
                0,
                "Couldn't reach ${config.displayName}. Check your internet connection.",
                ApiException.Kind.NETWORK,
            )
        } finally {
            handle?.dispose()
        }
    }

    private fun httpError(response: Response): ApiException {
        val text = runCatching { response.body?.string().orEmpty() }.getOrDefault("")
        return httpError(response.code, text, response.message)
    }

    private fun httpError(code: Int, body: String, reason: String): ApiException =
        providerHttpError(config.displayName, code, body, reason, json)

    private fun extractError(root: JsonObject): ApiException? = providerStreamError(config.displayName, root, json)

    private fun contentText(message: JsonObject): String {
        val content = message["content"] ?: return ""
        return when (content) {
            is JsonPrimitive -> if (content.content == "null") "" else content.content
            is JsonArray -> content.mapNotNull { part ->
                (part as? JsonObject)?.str("text")
            }.joinToString("")
            else -> ""
        }
    }

    private companion object {
        val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    }
}

// ---------------------------------------------------------------------------------------------
// Multi-provider gateway: routes each call to OpenCode Go or an OpenAI-compatible client
// ---------------------------------------------------------------------------------------------

class MultiProviderGateway(
    private val openCode: OpenCodeGoClient = OpenCodeGoClient(),
    private val http: OkHttpClient = OpenCodeGoClient.defaultHttpClient(),
    private val json: Json = Json { ignoreUnknownKeys = true; isLenient = true },
    /** Optional overrides keyed by provider id, mainly for tests with MockWebServer. */
    configs: Map<String, ProviderConfig>? = null,
    /** Supplies the current base URL for the user's custom OpenAI-compatible provider. */
    private val customBaseUrlProvider: (() -> String)? = null,
    /** Supplies the current thinking effort ("default" omits the parameter). */
    reasoningEffortProvider: (() -> String)? = null,
) : GoGateway {

    private val effortProvider: () -> String = reasoningEffortProvider ?: { "default" }

    private val providerConfigs: Map<String, ProviderConfig> =
        ProviderConfigs.all + (configs ?: emptyMap())

    private val clients: Map<String, OpenAiCompatibleClient> =
        providerConfigs.mapValues { (_, cfg) -> OpenAiCompatibleClient(cfg, http, json, effortProvider) }

    private fun config(provider: String): ProviderConfig? {
        val id = AiProviders.byId(provider).id
        providerConfigs[id]?.let { return it }
        if (id == AiProviders.CUSTOM) {
            val base = normalizeCustomBaseUrl(customBaseUrlProvider?.invoke().orEmpty()) ?: return null
            return ProviderConfigs.custom(base)
        }
        return null
    }

    private fun clientFor(id: String): OpenAiCompatibleClient? {
        clients[id]?.let { return it }
        val cfg = config(id) ?: return null
        return OpenAiCompatibleClient(cfg, http, json, effortProvider)
    }

    // ---- provider-aware ----

    override suspend fun fetchModels(provider: String, apiKey: String): List<ModelInfo> {
        val id = AiProviders.byId(provider).id
        if (id == AiProviders.OPENCODE) return openCode.fetchModels(apiKey)
        val cfg = config(id)
            ?: throw ApiException(400, "Set a valid http(s) base URL for the custom provider first.")
        if (cfg.keyCheckUrl != null) {
            val check = Request.Builder()
                .url(cfg.keyCheckUrl)
                .header("Authorization", "Bearer ${apiKey.trim()}")
                .header("Accept", "application/json")
                .header("User-Agent", OpenCodeGoClient.USER_AGENT)
                .get()
                .build()
            executeText(cfg, check)
        }
        val url = if (cfg.models.auth == ModelAuth.QUERY_KEY) {
            val sep = if (cfg.models.url.contains("?")) "&" else "?"
            cfg.models.url + sep + "key=" + URLEncoder.encode(apiKey.trim(), "UTF-8")
        } else cfg.models.url
        val builder = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", OpenCodeGoClient.USER_AGENT)
        if (cfg.models.auth == ModelAuth.BEARER && apiKey.trim().isNotEmpty()) {
            builder.header("Authorization", "Bearer ${apiKey.trim()}")
        }
        val body = executeText(cfg, builder.get().build())
        val root = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull()
            ?: throw ApiException(0, "Unexpected response from ${cfg.displayName} while listing models.")
        return when (cfg.models.kind) {
            ModelListKind.OPENROUTER -> parseOpenRouterModels(root)
            ModelListKind.OPENAI -> parseOpenAiModels(root)
            ModelListKind.GEMINI -> parseGeminiModels(root)
            ModelListKind.CUSTOM -> parseCustomModels(root)
        }
    }

    override suspend fun fetchUsage(provider: String, apiKey: String): UsageInfo? {
        val id = AiProviders.byId(provider).id
        return if (id == AiProviders.OPENCODE) openCode.fetchUsage(apiKey) else null
    }

    override suspend fun complete(
        provider: String,
        apiKey: String,
        model: String,
        messages: List<ApiMessage>,
        sessionId: String,
    ): String {
        val id = AiProviders.byId(provider).id
        if (id == AiProviders.OPENCODE) return openCode.complete(apiKey, model, messages, sessionId)
        val client = clientFor(id) ?: throw ApiException(400, "Unknown provider: $provider")
        return client.complete(apiKey, model, messages, sessionId)
    }

    override suspend fun streamChat(
        provider: String,
        apiKey: String,
        model: String,
        messages: List<ApiMessage>,
        tools: List<JsonObject>,
        sessionId: String,
        onEvent: suspend (StreamEvent) -> Unit,
    ) {
        val id = AiProviders.byId(provider).id
        if (id == AiProviders.OPENCODE) {
            openCode.streamChat(apiKey, model, messages, tools, sessionId, onEvent)
            return
        }
        val client = clientFor(id) ?: throw ApiException(400, "Unknown provider: $provider")
        client.streamChat(apiKey, model, messages, tools, sessionId, onEvent)
    }

    override suspend fun embed(provider: String, apiKey: String, model: String, inputs: List<String>): List<FloatArray> {
        val id = AiProviders.byId(provider).id
        if (id == AiProviders.OPENCODE) return openCode.embed(apiKey, model, inputs)
        val cfg = config(id) ?: return emptyList()
        if (!cfg.embeddingsSupported) return emptyList()
        return clientFor(id)?.embed(apiKey, model, inputs) ?: emptyList()
    }

    // ---- legacy single-provider entry points (OpenCode Go) ----

    override suspend fun fetchModels(apiKey: String): List<ModelInfo> = openCode.fetchModels(apiKey)

    override suspend fun fetchUsage(apiKey: String): UsageInfo? = openCode.fetchUsage(apiKey)

    override suspend fun complete(apiKey: String, model: String, messages: List<ApiMessage>, sessionId: String): String =
        openCode.complete(apiKey, model, messages, sessionId)

    override suspend fun streamChat(
        apiKey: String,
        model: String,
        messages: List<ApiMessage>,
        tools: List<JsonObject>,
        sessionId: String,
        onEvent: suspend (StreamEvent) -> Unit,
    ) = openCode.streamChat(apiKey, model, messages, tools, sessionId, onEvent)

    override suspend fun embed(apiKey: String, model: String, inputs: List<String>): List<FloatArray> =
        openCode.embed(apiKey, model, inputs)

    private suspend fun executeText(cfg: ProviderConfig, request: Request): String = withContext(Dispatchers.IO) {
        val call = http.newCall(request)
        val job = currentCoroutineContext()[Job]
        val handle = job?.invokeOnCompletion { cause -> if (cause != null) call.cancel() }
        try {
            call.execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw providerHttpError(cfg.displayName, response.code, text, response.message, json)
                }
                text
            }
        } catch (e: CancellationException) {
            call.cancel()
            throw e
        } catch (e: IOException) {
            if (job?.isCancelled == true) throw CancellationException("Cancelled")
            throw ApiException(
                0,
                "Couldn't reach ${cfg.displayName}. Check your internet connection.",
                ApiException.Kind.NETWORK,
            )
        } finally {
            handle?.dispose()
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Shared error helpers + model list parsing (pure, unit-tested)
// ---------------------------------------------------------------------------------------------

private fun parseApiErrorMessage(body: String, json: Json): String? {
    val root = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull() ?: return null
    val error = root["error"]
    return when (error) {
        is JsonObject -> error.str("message") ?: error.toString()
        is JsonPrimitive -> error.content
        null -> root.str("message") ?: root.arr("errors")?.firstOrNull()?.let { e ->
            (e as? JsonObject)?.str("message") ?: (e as? JsonPrimitive)?.content
        }
        else -> error.toString()
    }
}

internal fun providerHttpError(
    displayName: String,
    code: Int,
    body: String,
    reason: String,
    json: Json,
): ApiException {
    val serverMessage = parseApiErrorMessage(body, json)
    val kind = when (code) {
        401 -> ApiException.Kind.AUTH
        403 -> ApiException.Kind.FORBIDDEN
        429 -> ApiException.Kind.RATE_LIMIT
        in 500..599 -> ApiException.Kind.SERVER
        in 400..499 -> ApiException.Kind.BAD_REQUEST
        else -> ApiException.Kind.OTHER
    }
    val message = when (code) {
        401 -> "Invalid API key or it was revoked. Check your $displayName key in Settings."
        403 -> serverMessage?.takeIf { it.isNotBlank() } ?: "This key can't use $displayName."
        429 -> buildString {
            append("Usage limit reached.")
            if (!serverMessage.isNullOrBlank()) append(" $serverMessage")
            append(" Try again in a moment, or pick another model.")
        }
        in 500..599 -> "$displayName is having trouble right now (HTTP $code). Try again in a moment."
        else -> serverMessage?.takeIf { it.isNotBlank() }
            ?: "Request failed (HTTP $code${if (reason.isNotBlank()) " $reason" else ""})."
    }
    return ApiException(code, message, kind)
}

internal fun providerStreamError(displayName: String, root: JsonObject, json: Json): ApiException? {
    val error = root["error"] ?: return null
    val message = when (error) {
        is JsonObject -> error.str("message") ?: error.toString()
        is JsonPrimitive -> error.content
        else -> error.toString()
    }
    return ApiException(0, "$displayName: $message", ApiException.Kind.OTHER)
}

private val OPENROUTER_FEATURED_TOKENS = AiProviders.byId(AiProviders.OPENROUTER).preferredModelIds

internal fun parseOpenRouterModels(root: JsonObject): List<ModelInfo> {
    val data = root.arr("data") ?: return emptyList()
    return data.mapNotNull { element ->
        val m = element as? JsonObject ?: return@mapNotNull null
        val id = m.str("id") ?: return@mapNotNull null
        val outputs = m.obj("architecture")?.arr("output_modalities")
            ?.mapNotNull { (it as? JsonPrimitive)?.content?.lowercase() }
        if (!outputs.isNullOrEmpty() && "text" !in outputs) return@mapNotNull null
        val params = m.arr("supported_parameters")
            ?.mapNotNull { (it as? JsonPrimitive)?.content?.lowercase() }
        if (!params.isNullOrEmpty() && "tools" !in params) return@mapNotNull null
        val pricing = m.obj("pricing")
        val prompt = pricing?.str("prompt")?.toDoubleOrNull()
        val completion = pricing?.str("completion")?.toDoubleOrNull()
        val isFree = prompt == 0.0 && completion == 0.0
        val description = m.str("description").orEmpty().trim().lineSequence().firstOrNull().orEmpty().take(180)
        ModelInfo(
            id = id,
            name = m.str("name")?.takeIf { it.isNotBlank() } ?: id,
            description = description,
            context = m.int("context_length") ?: m.obj("top_provider")?.int("context_length") ?: 0,
            featured = OPENROUTER_FEATURED_TOKENS.any { id.contains(it, ignoreCase = true) },
            free = isFree,
            hasTools = true,
            inputPrice = prompt?.let { it * 1_000_000.0 },
            outputPrice = completion?.let { it * 1_000_000.0 },
        )
    }.sortedWith(
        compareByDescending<ModelInfo> { it.featured }
            .thenByDescending { it.free }
            .thenBy { it.name.lowercase() }
    )
}

private val OPENAI_EXCLUDED_PARTS = listOf(
    "embedding", "tts", "whisper", "dall-e", "dalle", "audio", "transcribe", "realtime",
    "moderation", "sora", "image", "search", "davinci", "babbage", "instruct", "codex",
    "computer-use", "deep-research", "chatgpt-4o-latest",
)
private val OPENAI_CHAT_PREFIXES = listOf("gpt-", "chatgpt-", "o1", "o3", "o4")

internal fun isOpenAiChatModel(id: String): Boolean {
    val lower = id.lowercase()
    if (OPENAI_EXCLUDED_PARTS.any { lower.contains(it) }) return false
    return OPENAI_CHAT_PREFIXES.any { lower.startsWith(it) }
}

private fun openAiContextWindow(id: String): Int {
    val lower = id.lowercase()
    return when {
        lower.startsWith("gpt-5") -> 400_000
        lower.startsWith("gpt-4.1") -> 1_000_000
        lower.startsWith("gpt-4o") -> 128_000
        lower.startsWith("gpt-4") -> 128_000
        lower.startsWith("gpt-3.5") -> 16_385
        lower.startsWith("o1") || lower.startsWith("o3") || lower.startsWith("o4") -> 200_000
        else -> 0
    }
}

internal fun parseOpenAiModels(root: JsonObject): List<ModelInfo> {
    val data = root.arr("data") ?: return emptyList()
    val preferred = AiProviders.byId(AiProviders.OPENAI).preferredModelIds
    return data.mapNotNull { element ->
        val m = element as? JsonObject ?: return@mapNotNull null
        val id = m.str("id") ?: return@mapNotNull null
        if (!isOpenAiChatModel(id)) return@mapNotNull null
        ModelInfo(
            id = id,
            name = id,
            description = "",
            context = openAiContextWindow(id),
            featured = preferred.any { id.equals(it, ignoreCase = true) },
            hasTools = true,
        )
    }.sortedWith(
        compareByDescending<ModelInfo> { it.featured }
            .thenByDescending { openAiContextWindow(it.id) }
            .thenBy { it.id.lowercase() }
    )
}

private val GEMINI_EXCLUDED_PARTS = listOf(
    "embedding", "aqa", "imagen", "veo", "tts", "native-audio", "audio-dialog", "live", "robotics",
)

internal fun prettifyGeminiId(id: String): String {
    val parts = id.split('-')
    return parts.joinToString(" ") { part ->
        when {
            part.isEmpty() -> part
            part[0].isDigit() -> part
            else -> part.replaceFirstChar { it.uppercaseChar() }
        }
    }
}

internal fun parseGeminiModels(root: JsonObject): List<ModelInfo> {
    val models = root.arr("models") ?: return emptyList()
    val preferred = AiProviders.byId(AiProviders.GEMINI).preferredModelIds
    return models.mapNotNull { element ->
        val m = element as? JsonObject ?: return@mapNotNull null
        val rawName = m.str("name") ?: return@mapNotNull null
        val id = rawName.removePrefix("models/")
        val lower = id.lowercase()
        val methods = m.arr("supportedGenerationMethods")
            ?.mapNotNull { (it as? JsonPrimitive)?.content }
        if (!methods.isNullOrEmpty() && "generateContent" !in methods) return@mapNotNull null
        if (GEMINI_EXCLUDED_PARTS.any { lower.contains(it) }) return@mapNotNull null
        if (!lower.startsWith("gemini") && !lower.startsWith("gemma")) return@mapNotNull null
        ModelInfo(
            id = id,
            name = m.str("displayName")?.takeIf { it.isNotBlank() } ?: prettifyGeminiId(id),
            description = m.str("description").orEmpty().trim().lineSequence().firstOrNull().orEmpty().take(180),
            context = m.int("inputTokenLimit") ?: 0,
            featured = preferred.any { id.contains(it, ignoreCase = true) },
            hasTools = true,
        )
    }.sortedWith(
        compareByDescending<ModelInfo> { it.featured }
            .thenBy { it.name.lowercase() }
    )
}
