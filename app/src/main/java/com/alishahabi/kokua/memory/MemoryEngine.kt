package com.alishahabi.kokua.memory

import com.alishahabi.kokua.api.ApiMessage
import com.alishahabi.kokua.api.GoGateway
import com.alishahabi.kokua.api.arr
import com.alishahabi.kokua.api.int
import com.alishahabi.kokua.api.obj
import com.alishahabi.kokua.api.str
import com.alishahabi.kokua.data.AppDatabase
import com.alishahabi.kokua.data.MemoryCategories
import com.alishahabi.kokua.data.SettingsStore
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ExtractedFact(
    val text: String,
    val category: String,
    val importance: Int,
    val entities: List<String>,
    val replaces: List<Long>,
)

data class MemoryScanResult(
    val scanned: Int = 0,
    val learned: Int = 0,
    val error: String? = null,
    val skipped: Boolean = false,
)

/**
 * Background write path for memory:
 *  - [runScan] reads new SMS + notifications since the cursor, extracts durable facts with a
 *    single LLM pass (Mem0-style add-only facts + `replaces` links), then optionally embeds them.
 *  - [maybeCompact] rolls old turns of the one continuous chat into a dated summary so the
 *    transcript sent to the model stays bounded.
 */
class MemoryEngine(
    private val gateway: GoGateway,
    private val repository: MemoryRepository,
    private val db: AppDatabase,
    private val settings: SettingsStore,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun runScan(): MemoryScanResult {
        val state = settings.state.value
        if (state.demoMode || !state.autoMemory) return MemoryScanResult(skipped = true)
        val apiKey = settings.apiKey() ?: return MemoryScanResult(skipped = true)
        val model = state.backgroundModelId.ifBlank { state.modelId }
        if (model.isBlank()) return MemoryScanResult(skipped = true)

        val now = clock()
        val cursor = state.lastMemoryScan
        // First run looks back 24h only, so a huge archive never causes a giant one-shot call.
        val start = if (cursor == 0L) now - DAY_MS else cursor
        val sms = db.smsDao().newerThan(start, 40)
        val notifs = db.notificationDao().newerThan(start, 40)
        val items = buildList {
            sms.forEach {
                add(
                    ScanItem(
                        time = it.date,
                        line = "[sms ${formatTime(it.date)}] ${if (it.type == 2) "me →" else "from"} ${it.address}: ${it.body.take(320)}",
                    )
                )
            }
            notifs.forEach {
                val head = listOf(it.title, it.text).filter { p -> p.isNotBlank() }.joinToString(" — ").take(260)
                add(ScanItem(time = it.postTime, line = "[notification ${formatTime(it.postTime)}] ${it.appName}: $head"))
            }
        }.sortedBy { it.time }

        if (items.isEmpty()) {
            settings.setLastMemoryScan(now)
            return MemoryScanResult(scanned = 0, learned = 0)
        }
        val batch = items.take(40)
        val existing = repository.topActive(60)
        val existingBlock = if (existing.isEmpty()) "(none yet)" else existing.joinToString("\n") {
            "${it.id}: ${it.text.take(140)}"
        }
        val dataBlock = batch.joinToString("\n") { it.line }

        val messages = listOf(
            ApiMessage.System(EXTRACTION_SYSTEM_PROMPT),
            ApiMessage.User(
                "Current time: ${formatDateTime(now)}\n\n" +
                    "Existing memories:\n$existingBlock\n\n" +
                    "New phone data (oldest first):\n$dataBlock\n\n" +
                    "Return the JSON object only."
            ),
        )
        val raw = try {
            gateway.complete(state.activeProvider, apiKey, model, messages, state.sessionId)
        } catch (e: Exception) {
            val msg = e.message ?: "Memory scan failed"
            settings.setLastMemoryScan(cursor, error = msg)
            return MemoryScanResult(scanned = batch.size, error = msg)
        }

        val facts = parseExtraction(raw)
        val validIds = existing.map { it.id }.toSet()
        var learned = 0
        for (fact in facts) {
            if (fact.text.isBlank() || MemoryRepository.looksSensitiveOrEphemeral(fact.text)) continue
            val id = repository.add(
                text = fact.text,
                category = MemoryCategories.normalize(fact.category),
                importance = fact.importance,
                source = "auto",
                entities = fact.entities,
                replaces = fact.replaces.filter { it in validIds },
                now = now,
            )
            if (id != null) learned++
        }
        embedMissing()
        val nextCursor = if (items.size > batch.size) batch.maxOf { it.time } else now
        settings.setLastMemoryScan(nextCursor)
        return MemoryScanResult(scanned = batch.size, learned = learned)
    }

    /** Embed any active memories that don't have a vector yet, in a single batched call. */
    suspend fun embedMissing(): Int {
        val state = settings.state.value
        if (state.demoMode || !state.provider.embeddingsSupported) return 0
        val apiKey = settings.apiKey() ?: return 0
        val missing = repository.missingEmbeddings(24)
        if (missing.isEmpty()) return 0
        return runCatching {
            val vectors = gateway.embed(state.activeProvider, apiKey, EMBEDDING_MODEL, missing.map { it.text })
            missing.forEachIndexed { index, memory ->
                vectors.getOrNull(index)?.let { repository.setEmbedding(memory.id, it) }
            }
            missing.size
        }.getOrDefault(0)
    }

    /** Embedding for a single query; null when unavailable (retrieval then uses keyword+entity). */
    suspend fun embedQuery(text: String): FloatArray? {
        val state = settings.state.value
        if (state.demoMode || text.isBlank() || !state.provider.embeddingsSupported) return null
        val apiKey = settings.apiKey() ?: return null
        return runCatching {
            gateway.embed(state.activeProvider, apiKey, EMBEDDING_MODEL, listOf(text.take(1200))).firstOrNull()
        }.getOrNull()
    }

    /**
     * Tier 2: fold the oldest unsummarized turns into the rolling conversation summary once
     * the chat grows past ~60 messages. Keeps the newest 30 messages verbatim.
     */
    suspend fun maybeCompact(): Boolean {
        val state = settings.state.value
        if (state.demoMode) return false
        val apiKey = settings.apiKey() ?: return false
        val model = state.backgroundModelId.ifBlank { state.modelId }
        if (model.isBlank()) return false

        val unsummarized = db.chatDao().after(state.summarizedUpToId, 500)
        if (unsummarized.size <= KEEP_RECENT + 10) return false
        val older = unsummarized.dropLast(KEEP_RECENT)
        if (older.isEmpty()) return false
        val unsummarizedChars = unsummarized.sumOf { it.content.length }
        if (unsummarized.size <= COMPACT_MESSAGE_THRESHOLD && unsummarizedChars <= COMPACT_CHAR_THRESHOLD) return false

        // Cap one compaction pass by characters so the request stays cheap.
        val chunk = mutableListOf<com.alishahabi.kokua.data.ChatMessageEntity>()
        var chars = 0
        for (m in older) {
            val cost = m.content.length + 24
            if (chunk.isNotEmpty() && chars + cost > COMPACT_CHUNK_CHARS) break
            chunk.add(m)
            chars += cost
        }
        if (chunk.isEmpty()) return false
        val transcript = chunk.joinToString("\n") { m ->
            val who = if (m.role == "user") "User" else "Assistant"
            "$who (${formatDateTime(m.timestamp)}): ${m.content.take(1400)}"
        }
        val messages = listOf(
            ApiMessage.System(COMPACTION_SYSTEM_PROMPT),
            ApiMessage.User(
                "Existing summary:\n${state.conversationSummary.ifBlank { "(none)" }}\n\n" +
                    "Older conversation turns to fold in:\n$transcript\n\nWrite the updated summary."
            ),
        )
        val summary = runCatching { gateway.complete(state.activeProvider, apiKey, model, messages, state.sessionId) }.getOrNull()?.trim()
        if (summary.isNullOrBlank()) return false
        settings.setSummary(summary.take(7000), chunk.last().id)
        return true
    }

    private data class ScanItem(val time: Long, val line: String)

    companion object {
        private val json = Json { ignoreUnknownKeys = true; isLenient = true }

        fun parseExtraction(raw: String): List<ExtractedFact> {
            val cleaned = raw.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
            val start = cleaned.indexOf('{')
            val end = cleaned.lastIndexOf('}')
            if (start < 0 || end <= start) return emptyList()
            val root = runCatching { json.parseToJsonElement(cleaned.substring(start, end + 1)) as? JsonObject }.getOrNull()
                ?: return emptyList()
            val facts = root.arr("facts") ?: return emptyList()
            return facts.mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                val text = obj.str("text")?.trim().orEmpty()
                if (text.isBlank()) return@mapNotNull null
                val entities = when (val e = obj["entities"]) {
                    is JsonArray -> e.mapNotNull { (it as? JsonPrimitive)?.content }
                    is JsonPrimitive -> e.content.split(',').map { it.trim() }
                    else -> emptyList()
                }.filter { it.isNotBlank() }
                val replaces = when (val r = obj["replaces"]) {
                    is JsonArray -> r.mapNotNull { (it as? JsonPrimitive)?.content?.toLongOrNull() }
                    is JsonPrimitive -> r.content.split(',').mapNotNull { it.trim().toLongOrNull() }
                    else -> emptyList()
                }
                ExtractedFact(
                    text = text,
                    category = obj.str("category") ?: MemoryCategories.NOTES,
                    importance = (obj.int("importance") ?: 3).coerceIn(1, 5),
                    entities = entities,
                    replaces = replaces,
                )
            }
        }

        const val EMBEDDING_MODEL = "text-embedding-3-small"
        private const val DAY_MS = 24 * 60 * 60 * 1000L
        private const val KEEP_RECENT = 30
        private const val COMPACT_MESSAGE_THRESHOLD = 60
        private const val COMPACT_CHAR_THRESHOLD = 90_000
        private const val COMPACT_CHUNK_CHARS = 45_000

        fun formatTime(ms: Long): String = SimpleDateFormat("MMM d, HH:mm", Locale.US).format(Date(ms))
        fun formatDateTime(ms: Long): String = SimpleDateFormat("EEE, MMM d yyyy HH:mm", Locale.US).format(Date(ms))

        val EXTRACTION_SYSTEM_PROMPT = """
            You maintain the long-term memory of a personal assistant app called Kōkua.
            You receive new phone data (SMS messages and app notifications) and the assistant's existing memories.
            Extract ONLY durable facts worth remembering for weeks or months about the user and the people in their life.

            Good facts: relationships and names ("Sara is the user's sister"), stable preferences ("Prefers aisle seats"),
            routines ("Gym on Monday and Thursday evenings"), ongoing plans and commitments ("Dentist appointment on Dec 18 at 15:00"),
            important dates, memberships, subscriptions, ongoing projects, and lasting changes.
            Do NOT store: one-time codes/OTPs, passwords, card or bank numbers, promotions, forwarded jokes, generic news,
            package tracking updates that expire today, or anything already covered by an existing memory.

            Rules:
            - Each fact is one short third-person sentence that makes sense on its own (max ~25 words).
            - Use the user's perspective ("The user ...", or the person's name). Never mention "notification" or "SMS".
            - categories: profile, people, preferences, routines, notes.
            - importance: 1 (minor) to 5 (core identity / important ongoing commitment).
            - entities: 0-4 lowercase names/places/organizations the fact is about.
            - replaces: IDs of existing memories that this new fact corrects or makes outdated (for example a changed time,
              new address, cancelled plan, updated preference). Only use IDs from the provided existing memories. Empty if none.
            - If nothing is worth remembering, return empty facts. Never invent details.

            Return STRICT JSON only, no prose:
            {"facts":[{"text":"...","category":"people","importance":3,"entities":["sara"],"replaces":[]}]}
        """.trimIndent()

        val COMPACTION_SYSTEM_PROMPT = """
            You compact the history of a long-running conversation between a user and their personal assistant Kōkua.
            Merge the existing summary with the older turns into one updated summary that keeps everything needed to
            continue the conversation naturally: user identity and people, decisions, promises, open questions, dates,
            pending tasks, preferences and emotional context. Prefer specific names, numbers and dates. Drop small talk,
            greetings and duplicated details. Write in compact third-person notes, max 600 words, plain text only.
        """.trimIndent()
    }
}
