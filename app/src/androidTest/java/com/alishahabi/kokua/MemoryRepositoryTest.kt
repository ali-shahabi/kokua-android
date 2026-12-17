package com.alishahabi.kokua

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.alishahabi.kokua.data.AppDatabase
import com.alishahabi.kokua.memory.MemoryRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MemoryRepositoryTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: MemoryRepository

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = MemoryRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun addDedupeSearchAndSupersedeFlow() = runBlocking {
        val now = System.currentTimeMillis()
        val id1 = repo.add("The user's sister Sara lives in Berlin", "people", 4, "auto", entities = listOf("sara", "berlin"), now = now)!!
        // Exact duplicate is ignored, nothing new inserted
        val dup = repo.add("the user's sister sara lives in berlin.", "people", 5, "auto", now = now)!!
        assertEquals(id1, dup)
        assertEquals(1, repo.allActive().size)
        assertEquals(5, repo.allActive().first().importance) // duplicate bumped importance

        val other = repo.add("The user goes to the gym on Monday evenings", "routines", 3, "auto", now = now)!!
        val old = repo.add("The user's dentist is Dr. Ahmadi on Valiasr Street", "notes", 2, "auto", now = now)!!

        // Core digest lists higher importance first
        val digest = repo.coreDigest(2000)
        assertTrue(digest.indexOf("Sara") < digest.indexOf("gym"))

        // FTS search finds the fact by keyword
        val recalled = repo.recall("Where does Sara live?", null, 5)
        assertTrue(recalled.isNotEmpty())
        assertEquals(id1, recalled.first().memory.id)
        assertTrue(repo.recall("gym Monday", null, 5).any { it.memory.id == other })

        // Entity tokens help recall even without embeddings
        val byEntity = repo.recall("berlin", null, 5)
        assertEquals(id1, byEntity.first().memory.id)

        // Semantic recall: a vector close to a memory's embedding surfaces it first
        val embedding = floatArrayOf(1f, 0f, 0f)
        val semanticId = repo.add("The user prefers aisle seats on flights", "preferences", 3, "auto", embedding = embedding, now = now)!!
        val semantic = repo.recall("window or aisle?", floatArrayOf(0.95f, 0.05f, 0f), 3)
        assertTrue(semantic.any { it.memory.id == semanticId })
        assertEquals(semanticId, semantic.first().memory.id)

        // "replaces" supersedes older facts: hidden from active list/retrieval, still stored for audit
        val updated = repo.add(
            "The user's dentist is Dr. Ahmadi on Keshavarz Boulevard",
            "notes", 3, "auto", replaces = listOf(old), now = now + 10,
        )!!
        val active = repo.allActive()
        assertFalse(active.any { it.id == old })
        assertTrue(active.any { it.id == updated })
        assertFalse(repo.recall("dentist Valiasr", null, 5).any { it.memory.id == old })
        val allIncludingInactive = db.memoryDao().allIncludingInactive()
        val superseded = allIncludingInactive.first { it.id == old }
        assertFalse(superseded.active)
        assertEquals(updated, superseded.supersededBy)
        assertEquals(5, db.activityDao().countSince(0))

        // Edit invalidates embedding and refreshes FTS
        assertTrue(repo.update(semanticId, "The user prefers window seats on trains", "preferences", 4))
        val edited = repo.allActive().first { it.id == semanticId }
        assertEquals(null, edited.embedding)
        assertTrue(repo.recall("window seats trains", null, 5).any { it.memory.id == semanticId })
        assertFalse(repo.recall("aisle flights", null, 5).any { it.memory.id == semanticId })

        // Forget by description removes matching active facts
        val forgotten = repo.forgetMatching("gym Monday")
        assertEquals(listOf(other), forgotten.map { it.id })
        assertFalse(repo.allActive().any { it.id == other })

        // Delete one
        repo.delete(semanticId)
        assertFalse(repo.allActive().any { it.id == semanticId })

        // Sensitive facts are rejected
        assertEquals(null, repo.add("Your verification code is 123456", "notes", 3, "auto"))
        assertNotNull(repo.allActive().firstOrNull { it.id == updated })
    }

    @Test
    fun coreDigestRespectsCharacterBudget() = runBlocking {
        repeat(80) { i ->
            val word = "${('a' + i / 26)}${('a' + i % 26)}xy"
            repo.add("The user's $word plan matters", "notes", 3, "auto", now = 1000L + i)
        }
        assertEquals(80, repo.allActive().size)
        val digest = repo.coreDigest(500)
        assertTrue(digest.length <= 500)
        assertTrue(digest.lines().size in 5..20)
    }
}
