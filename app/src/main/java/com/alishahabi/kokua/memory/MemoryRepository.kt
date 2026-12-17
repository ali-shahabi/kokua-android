package com.alishahabi.kokua.memory

import com.alishahabi.kokua.data.ActivityEntity
import com.alishahabi.kokua.data.ActivityTypes
import com.alishahabi.kokua.data.AppDatabase
import com.alishahabi.kokua.data.MemoryCategories
import com.alishahabi.kokua.data.MemoryEntity
import com.alishahabi.kokua.data.MemoryFts
import kotlinx.coroutines.flow.Flow
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

object VectorCodec {
    fun toBytes(vector: FloatArray): ByteArray {
        val buffer = ByteBuffer.allocate(vector.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (v in vector) buffer.putFloat(v)
        return buffer.array()
    }

    fun fromBytes(bytes: ByteArray): FloatArray {
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val out = FloatArray(bytes.size / 4)
        for (i in out.indices) out[i] = buffer.float
        return out
    }

    fun cosine(a: FloatArray, b: FloatArray): Float {
        if (a.isEmpty() || a.size != b.size) return 0f
        var dot = 0f
        var na = 0f
        var nb = 0f
        for (i in a.indices) {
            dot += a[i] * b[i]
            na += a[i] * a[i]
            nb += b[i] * b[i]
        }
        if (na == 0f || nb == 0f) return 0f
        return dot / (sqrt(na) * sqrt(nb))
    }
}

data class RecalledMemory(val memory: MemoryEntity, val score: Float)

/**
 * Native hybrid memory store:
 *  - Tier 1 "core": active facts ranked by importance (always injected, capped)
 *  - Tier 3 "archive": SQLite + FTS4 + optional embeddings, fused retrieval
 *    (semantic cosine + BM25-ish keyword rank + entity match + importance + recency)
 *
 * Write path is add-only with explicit `replaces` links; nothing is silently overwritten.
 */
class MemoryRepository(private val db: AppDatabase) {
    private val dao = db.memoryDao()
    private val activityDao = db.activityDao()

    val memories: Flow<List<MemoryEntity>> = dao.observeActive()
    val activeCount: Flow<Int> = dao.observeActiveCount()

    suspend fun allActive(): List<MemoryEntity> = dao.allActive()

    suspend fun topActive(limit: Int): List<MemoryEntity> = dao.topActive(limit)

    suspend fun add(
        text: String,
        category: String,
        importance: Int,
        source: String,
        entities: List<String> = emptyList(),
        embedding: FloatArray? = null,
        replaces: List<Long> = emptyList(),
        now: Long = System.currentTimeMillis(),
    ): Long? {
        val cleanText = normalizeFact(text) ?: return null
        if (looksSensitiveOrEphemeral(cleanText)) return null
        val cleanCategory = MemoryCategories.normalize(category)
        val cleanImportance = importance.coerceIn(1, 5)
        val cleanEntities = cleanEntities(entities)

        // Near-duplicate guard keeps the store clean when the same fact is heard twice.
        val existing = dao.allActive()
        val duplicate = existing.firstOrNull { isDuplicate(it.text, cleanText) }
        if (duplicate != null) {
            if (cleanImportance > duplicate.importance) {
                dao.update(duplicate.copy(importance = cleanImportance, updatedAt = now))
            }
            return duplicate.id
        }

        val entity = MemoryEntity(
            text = cleanText,
            category = cleanCategory,
            importance = cleanImportance,
            source = source,
            entities = if (cleanEntities.isEmpty()) extractEntityHints(cleanText) else cleanEntities,
            embedding = embedding?.let { VectorCodec.toBytes(it) },
            active = true,
            createdAt = now,
            updatedAt = now,
        )
        val newId = dao.insert(entity)
        dao.insertFts(MemoryFts(rowId = newId, text = cleanText, entities = entity.entities))

        // Mark replaced facts as superseded (kept for audit, excluded from retrieval).
        val activeIds = existing.map { it.id }.toSet()
        val superseded = replaces.filter { it != newId && it in activeIds }
        if (superseded.isNotEmpty()) {
            val toUpdate = existing.filter { it.id in superseded }
            dao.updateAll(toUpdate.map { it.copy(active = false, supersededBy = newId, updatedAt = now) })
            superseded.forEach { dao.deleteFts(it) }
        }

        val title = if (superseded.isEmpty()) "Remembered something new" else "Updated a memory"
        activityDao.insert(
            ActivityEntity(
                type = ActivityTypes.MEMORY,
                title = title,
                detail = cleanText,
                timestamp = now,
            )
        )
        return newId
    }

    suspend fun update(id: Long, text: String, category: String, importance: Int, now: Long = System.currentTimeMillis()): Boolean {
        val existing = dao.byId(id) ?: return false
        val cleanText = normalizeFact(text) ?: return false
        if (looksSensitiveOrEphemeral(cleanText)) return false
        val updated = existing.copy(
            text = cleanText,
            category = MemoryCategories.normalize(category),
            importance = importance.coerceIn(1, 5),
            entities = extractEntityHints(cleanText),
            embedding = null, // re-embedded lazily by the maintenance step
            updatedAt = now,
        )
        dao.update(updated)
        dao.deleteFts(id)
        if (updated.active) dao.insertFts(MemoryFts(rowId = id, text = updated.text, entities = updated.entities))
        return true
    }

    suspend fun delete(id: Long) {
        dao.delete(id)
        dao.deleteFts(id)
    }

    suspend fun clearAll() {
        dao.clear()
        dao.clearFts()
    }

    suspend fun setEmbedding(id: Long, embedding: FloatArray) {
        val existing = dao.byId(id) ?: return
        if (!existing.active) return
        dao.update(existing.copy(embedding = VectorCodec.toBytes(embedding)))
    }

    suspend fun markAccessed(ids: List<Long>, now: Long = System.currentTimeMillis()) {
        if (ids.isNotEmpty()) runCatching { dao.touch(ids, now) }
    }

    /** Facts still missing an embedding vector (used for backfill and after edits). */
    suspend fun missingEmbeddings(limit: Int = 24): List<MemoryEntity> =
        dao.allActive().filter { it.embedding == null }.take(limit)

    /**
     * Tier 1 core digest: compact, always available to the model. Capped in characters so
     * a large archive never inflates every request.
     */
    suspend fun coreDigest(maxChars: Int = 2400): String {
        val active = dao.topActive(80)
        if (active.isEmpty()) return ""
        val builder = StringBuilder()
        for (m in active) {
            val line = "- [${MemoryCategories.label(m.category)}${if (m.importance >= 5) " · pinned" else ""}] ${m.text}\n"
            if (builder.length + line.length > maxChars) break
            builder.append(line)
        }
        return builder.toString().trimEnd()
    }

    /**
     * Tier 3 archive retrieval for a user message. Returns the best matching active facts.
     * If no query signal exists, falls back to important recent facts.
     */
    suspend fun recall(query: String, queryEmbedding: FloatArray?, limit: Int = 6): List<RecalledMemory> {
        val active = dao.allActive()
        if (active.isEmpty()) return emptyList()
        val tokens = tokenize(query)
        if (tokens.isEmpty()) return emptyList()
        val ftsIds = ftsSearch(tokens.joinToString(" OR ") { "\"$it\"" }, 60)
        val keywordRank = ftsIds.withIndex().associate { (i, id) -> id to (1f - i / 60f).coerceAtLeast(0.05f) }

        val scored = active.map { memory ->
            val semantic = if (queryEmbedding != null && memory.embedding != null) {
                VectorCodec.cosine(queryEmbedding, VectorCodec.fromBytes(memory.embedding)).coerceIn(0f, 1f)
            } else null
            val keyword = keywordRank[memory.id] ?: lexicalScore(tokens, memory.text)
            val entityText = memory.entities.lowercase()
            val entityHits = tokens.count { entityText.split(',').any { e -> e.trim().isNotEmpty() && (e.trim() == it || e.trim().contains(it)) } }
            val entity = (entityHits.toFloat() / tokens.size.coerceAtMost(3)).coerceIn(0f, 1f)
            val importance = (memory.importance - 1) / 4f
            val days = ((System.currentTimeMillis() - memory.updatedAt).coerceAtLeast(0L)) / 86_400_000f
            val recency = 1f / (1f + days / 30f)
            val score = if (semantic != null) {
                0.40f * semantic + 0.28f * keyword + 0.16f * entity + 0.09f * importance + 0.07f * recency
            } else {
                0.50f * keyword + 0.25f * entity + 0.15f * importance + 0.10f * recency
            }
            // Importance and recency only break ties; a fact must match the query in some way.
            val hasSignal = keyword > 0f || entity > 0f || (semantic != null && semantic >= 0.3f)
            RecalledMemory(memory, score).takeIf { hasSignal && it.score >= 0.16f }
        }.filterNotNull()
            .sortedByDescending { it.score }
            .take(limit)
        markAccessed(scored.map { it.memory.id })
        return scored
    }

    /** Remove active memories that match every significant token of a "forget ..." request. */
    suspend fun forgetMatching(query: String): List<MemoryEntity> {
        val tokens = tokenize(query)
        if (tokens.isEmpty()) return emptyList()
        val active = dao.allActive()
        val matches = active.filter { m -> tokens.all { normalizeForCompare(m.text).contains(it) } }
            .ifEmpty { active.filter { m -> tokens.any { normalizeForCompare(m.text).contains(it) } } }
        matches.forEach { delete(it.id) }
        return matches
    }

    private suspend fun ftsSearch(match: String, limit: Int): List<Long> = runCatching {
        dao.searchFts(match, limit)
    }.getOrDefault(emptyList())

    companion object {
        private val TOKEN_REGEX = Regex("[\\p{L}\\p{N}]{2,}")
        private val OTP_LIKE = Regex("\\b\\d{4,8}\\b")

        fun tokenize(text: String): List<String> =
            TOKEN_REGEX.findAll(text.lowercase()).map { it.value }.filter { it.length >= 2 }.distinct().take(12).toList()

        fun normalizeForCompare(text: String): String =
            text.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

        fun normalizeFact(text: String): String? {
            val clean = text.trim().replace(Regex("\\s+"), " ").trimEnd('.', ' ')
            if (clean.length < 3) return null
            return thirdPerson(clean).take(420)
        }

        /** Light perspective cleanup so facts read as third-person notes even if written casually. */
        fun thirdPerson(text: String): String = when {
            Regex("(?i)^my\\b").containsMatchIn(text) -> text.replaceFirst(Regex("(?i)^my\\b"), "The user's")
            Regex("(?i)^i am\\b").containsMatchIn(text) -> text.replaceFirst(Regex("(?i)^i am\\b"), "The user is")
            Regex("(?i)^i'm\\b").containsMatchIn(text) -> text.replaceFirst(Regex("(?i)^i'm\\b"), "The user is")
            else -> text
        }

        /** Cheap guard against storing one-time codes, passwords or card-like numbers as long-term memory. */
        fun looksSensitiveOrEphemeral(text: String): Boolean {
            val lower = text.lowercase()
            val alwaysSensitive = listOf(
                "password is", "passcode is", "pin is", "cvv", "verification code", "one-time code", "one time code",
            )
            if (alwaysSensitive.any { lower.contains(it) }) return true
            if (listOf("otp", "passcode").any { lower.contains(it) } && OTP_LIKE.containsMatchIn(text)) return true
            return Regex("\\b\\d{16}\\b").containsMatchIn(text)
        }

        fun isDuplicate(a: String, b: String): Boolean {
            val na = normalizeForCompare(a)
            val nb = normalizeForCompare(b)
            if (na == nb) return true
            if (na.length >= 18 && nb.length >= 18 && (na.contains(nb) || nb.contains(na))) return true
            val ta = na.split(' ').filter { it.length > 2 }.toSet()
            val tb = nb.split(' ').filter { it.length > 2 }.toSet()
            if (ta.isEmpty() || tb.isEmpty()) return false
            val overlap = ta.intersect(tb).size.toFloat() / maxOf(ta.size, tb.size)
            return overlap >= 0.82f && kotlin.math.abs(na.length - nb.length) <= maxOf(na.length, nb.length) / 3
        }

        fun cleanEntities(entities: List<String>): String =
            entities.map { it.trim().lowercase().take(40) }.filter { it.isNotEmpty() }.distinct().take(8).joinToString(", ")

        /** Very light on-device entity hints (capitalized words) for when the model omits entities. */
        fun extractEntityHints(text: String): String {
            val words = Regex("\\b[A-Z][a-zA-Z]{2,}\\b").findAll(text).map { it.value.lowercase() }.distinct().take(6)
            return words.joinToString(", ")
        }

        fun lexicalScore(tokens: List<String>, text: String): Float {
            val hay = normalizeForCompare(text)
            if (tokens.isEmpty()) return 0f
            val hits = tokens.count { hay.contains(it) }
            return (hits.toFloat() / tokens.size).coerceIn(0f, 1f)
        }
    }
}
