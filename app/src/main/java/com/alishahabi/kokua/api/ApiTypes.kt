package com.alishahabi.kokua.api

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

data class ApiToolCall(
    val id: String,
    val name: String,
    val arguments: String,
)

sealed interface ApiMessage {
    data class System(val content: String) : ApiMessage
    data class User(
        val content: String,
        /** Data URLs (data:image/jpeg;base64,...) for attached photos, sent as OpenAI vision parts. */
        val imageDataUrls: List<String> = emptyList(),
    ) : ApiMessage
    data class Assistant(
        val content: String?,
        val toolCalls: List<ApiToolCall> = emptyList(),
    ) : ApiMessage

    data class Tool(val toolCallId: String, val name: String, val content: String) : ApiMessage
}

fun ApiMessage.toJson(): JsonObject = when (this) {
    is ApiMessage.System -> buildJsonObject {
        put("role", "system")
        put("content", content)
    }
    is ApiMessage.User -> buildJsonObject {
        put("role", "user")
        if (imageDataUrls.isEmpty()) {
            put("content", content)
        } else {
            // OpenAI-compatible multimodal content: a text part plus one image_url part per photo.
            put("content", buildJsonArray {
                if (content.isNotBlank()) {
                    add(buildJsonObject {
                        put("type", "text")
                        put("text", content)
                    })
                }
                imageDataUrls.forEach { url ->
                    add(buildJsonObject {
                        put("type", "image_url")
                        put("image_url", buildJsonObject { put("url", url) })
                    })
                }
            })
        }
    }
    is ApiMessage.Assistant -> buildJsonObject {
        put("role", "assistant")
        if (content.isNullOrEmpty() && toolCalls.isNotEmpty()) put("content", JsonNull) else put("content", content ?: "")
        if (toolCalls.isNotEmpty()) {
            put("tool_calls", buildJsonArray {
                toolCalls.forEach { call ->
                    add(buildJsonObject {
                        put("id", call.id)
                        put("type", "function")
                        put("function", buildJsonObject {
                            put("name", call.name)
                            put("arguments", call.arguments)
                        })
                    })
                }
            })
        }
    }
    is ApiMessage.Tool -> buildJsonObject {
        put("role", "tool")
        put("tool_call_id", toolCallId)
        put("name", name)
        put("content", content)
    }
}

fun List<ApiMessage>.toJsonArray(): JsonArray = buildJsonArray { forEach { add(it.toJson()) } }

sealed interface StreamEvent {
    data class Text(val delta: String) : StreamEvent
    data class Reasoning(val delta: String) : StreamEvent
    data class ToolCallDelta(
        val index: Int,
        val id: String?,
        val name: String?,
        val argumentsDelta: String?,
    ) : StreamEvent

    data class Done(val finishReason: String?) : StreamEvent
}

class ToolCallCollector {
    private data class Partial(var id: String = "", var name: String = "", val args: StringBuilder = StringBuilder())

    private val partials = sortedMapOf<Int, Partial>()

    fun add(event: StreamEvent.ToolCallDelta) {
        val p = partials.getOrPut(event.index) { Partial() }
        if (!event.id.isNullOrEmpty()) p.id = event.id
        if (!event.name.isNullOrEmpty()) p.name += event.name
        if (!event.argumentsDelta.isNullOrEmpty()) p.args.append(event.argumentsDelta)
    }

    fun build(fallbackPrefix: String = "call"): List<ApiToolCall> =
        partials.entries.map { (index, p) ->
            ApiToolCall(
                id = p.id.ifEmpty { "${fallbackPrefix}_$index" },
                name = p.name,
                arguments = p.args.toString().ifBlank { "{}" },
            )
        }

    fun isEmpty(): Boolean = partials.isEmpty()
}

data class UsageMeter(val percent: Int, val status: String, val resetsAt: String)

data class UsageInfo(
    val rolling: UsageMeter,
    val weekly: UsageMeter,
    val monthly: UsageMeter,
)

/** Simple JSON field helpers that tolerate OpenAI-compatible shape differences. */
internal fun JsonObject.str(key: String): String? {
    val element = this[key] ?: return null
    if (element is JsonNull) return null
    return (element as? JsonPrimitive)?.content
}

internal fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
internal fun JsonObject.arr(key: String): JsonArray? = this[key] as? JsonArray
internal fun JsonObject.int(key: String): Int? = str(key)?.toIntOrNull()
internal fun JsonObject.long(key: String): Long? = str(key)?.toLongOrNull()
internal fun JsonObject.double(key: String): Double? = str(key)?.toDoubleOrNull()
internal fun JsonObject.bool(key: String): Boolean? = str(key)?.toBooleanStrictOrNull()
