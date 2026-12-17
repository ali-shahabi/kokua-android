package com.alishahabi.kokua.agent

import com.alishahabi.kokua.BuildConfig
import com.alishahabi.kokua.api.ApiException
import com.alishahabi.kokua.api.ApiMessage
import com.alishahabi.kokua.api.GoGateway
import com.alishahabi.kokua.data.FeedItem
import com.alishahabi.kokua.data.SettingsStore
import com.alishahabi.kokua.memory.MemoryRepository
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Builds the personal Feed tab with a single non-streaming model call: the feed instructions,
 * the user's core memory and today's date go in, a JSON array of posts comes back.
 * Demo mode returns a small locally assembled sample feed instead.
 */
class FeedEngine(
    private val gateway: GoGateway,
    private val settings: SettingsStore,
    private val memoryRepository: MemoryRepository,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    suspend fun generate(): List<FeedItem> {
        val state = settings.state.value
        val now = clock()
        if (state.demoMode) return demoItems(now)
        val apiKey = settings.apiKey()
            ?: throw ApiException(401, "Add an API key in Settings to build your feed.")
        val model = state.modelId.ifBlank {
            throw ApiException(400, "Pick a model in Settings first.")
        }
        val core = runCatching { memoryRepository.coreDigest(1400) }.getOrDefault("")
        val prompt = buildString {
            append("Feed instructions from the user:\n")
            append(state.feedInstructions.trim())
            append("\n\nWhat you know about the user (long-term memory):\n")
            append(core.ifBlank { "(no memories yet)" })
            append("\n\nDate: ").append(KokuaAgent.formatDateTime(now)).append("\n")
            append("Generate 5 fresh feed items for today. Return the JSON array only.")
        }
        val raw = gateway.complete(
            state.activeProvider,
            apiKey,
            model,
            listOf(ApiMessage.System(FEED_SYSTEM_PROMPT), ApiMessage.User(prompt)),
            state.sessionId,
        )
        val items = parseFeedItems(raw, now)
        if (items.isEmpty()) throw IllegalStateException("The model didn't return a usable feed. Try refreshing.")
        return items
    }

    /** Sample feed for demo mode so the tab can be QA'd without a key. */
    fun demoItems(now: Long = clock()): List<FeedItem> = listOf(
        FeedItem(
            id = "demo_feed_1",
            emoji = "📬",
            title = "Your day, wrapped into one short brief",
            body = if (BuildConfig.SMS_INBOX) "Ask Kōkua to summarize what arrived today — texts, notifications and anything that still needs a reply. It checks your local index first instead of guessing."
            else "Ask Kōkua to summarize what arrived today — notifications and anything that still needs a reply. It checks your local index first instead of guessing.",
            createdAt = now - 12 * 60_000L,
        ),
        FeedItem(
            id = "demo_feed_2",
            emoji = "💡",
            title = "A messy note can become a clear plan",
            body = "Share dates, people and constraints in chat and Kōkua will organize them into steps you can keep, discuss and turn into a goal.",
            createdAt = now - 55 * 60_000L,
        ),
        FeedItem(
            id = "demo_feed_3",
            emoji = "🎯",
            title = "Goals work better with a next step",
            body = "Open Goals and add the next small action. Tracking shows what's moving; Goals is for what you're aiming at.",
            createdAt = now - 3 * 3_600_000L,
        ),
        FeedItem(
            id = "demo_feed_4",
            emoji = "🔍",
            title = "Look things up without leaving the chat",
            body = "Kōkua can search the web and read pages, then answer with clickable sources. Try asking about a release, a price or a recipe.",
            createdAt = now - 5 * 3_600_000L,
        ),
    )

    companion object {
        const val FEED_SYSTEM_PROMPT =
            "You write a short personal feed for the user, like a calm daily digest. Follow the user's feed instructions. " +
                "Return ONLY a JSON array of 5 objects with fields: emoji (one emoji), title (short headline under 70 characters), " +
                "body (2-3 sentences, 160-320 characters, clear and direct), linkLabel (optional short label or empty), " +
                "linkUrl (optional real http(s) URL only if you are confident it exists, else empty). No markdown, no code fences. " +
                "Vary the topics: something useful, something to know, something to try, something from the user's world."
    }
}

/** Tolerant parser for the feed JSON: accepts a bare array, fenced JSON or an {items:[...]} wrapper. */
internal fun parseFeedItems(raw: String, now: Long): List<FeedItem> {
    val json = Json { ignoreUnknownKeys = true; isLenient = true }
    var text = raw.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
    val arrayStart = text.indexOf('[')
    val arrayEnd = text.lastIndexOf(']')
    val elements: JsonArray = when {
        arrayStart >= 0 && arrayEnd > arrayStart -> runCatching {
            json.parseToJsonElement(text.substring(arrayStart, arrayEnd + 1)) as? JsonArray
        }.getOrNull()
        else -> {
            val objStart = text.indexOf('{')
            val objEnd = text.lastIndexOf('}')
            if (objStart >= 0 && objEnd > objStart) {
                val root = runCatching {
                    json.parseToJsonElement(text.substring(objStart, objEnd + 1)) as? JsonObject
                }.getOrNull()
                root?.get("items") as? JsonArray
            } else null
        }
    } ?: return emptyList()
    return elements.mapIndexedNotNull { index, element ->
        val obj = element as? JsonObject ?: return@mapIndexedNotNull null
        fun str(key: String): String = (obj[key] as? JsonPrimitive)?.content.orEmpty().trim()
        val title = str("title").take(120)
        val body = str("body").take(600)
        if (title.isBlank() || body.isBlank()) return@mapIndexedNotNull null
        val link = str("linkUrl")
        val safeLink = if (link.startsWith("http://") || link.startsWith("https://")) link.take(400) else ""
        FeedItem(
            id = "feed_${now}_$index",
            emoji = str("emoji").takeIf { it.isNotBlank() }?.take(8) ?: "✨",
            title = title,
            body = body,
            linkUrl = safeLink,
            linkLabel = if (safeLink.isNotBlank()) str("linkLabel").take(60).ifBlank { "Open link" } else "",
            createdAt = now,
        )
    }.take(6)
}

/** True when the stored feed is missing or older than [maxAgeMs]. */
fun feedNeedsRefresh(items: List<FeedItem>, now: Long, maxAgeMs: Long = 6 * 3_600_000L): Boolean {
    val newest = items.maxOfOrNull { it.createdAt } ?: return true
    return items.isEmpty() || now - newest > maxAgeMs
}
