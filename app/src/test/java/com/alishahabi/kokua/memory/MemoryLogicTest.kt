package com.alishahabi.kokua.memory

import com.alishahabi.kokua.data.MemoryCategories
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryLogicTest {
    @Test
    fun vectorCodecRoundTripsAndCosineMatchesDirection() {
        val a = floatArrayOf(1f, 0f, 0f)
        val b = floatArrayOf(1f, 0f, 0f)
        val c = floatArrayOf(0f, 1f, 0f)
        val decoded = VectorCodec.fromBytes(VectorCodec.toBytes(a))
        assertArrayEquals(a, decoded, 0.0001f)
        assertEquals(1f, VectorCodec.cosine(a, decoded), 0.0001f)
        assertEquals(0f, VectorCodec.cosine(a, c), 0.0001f)
        assertEquals(0f, VectorCodec.cosine(a, floatArrayOf()), 0.0001f)
        assertEquals(0f, VectorCodec.cosine(floatArrayOf(0f, 0f), b), 0.0001f)
        assertEquals(1f, VectorCodec.cosine(floatArrayOf(1f, 1f), floatArrayOf(2f, 2f)), 0.0001f)
    }

    @Test
    fun normalizeFactCleansWhitespaceTruncatesAndConvertsMyToThirdPerson() {
        assertEquals("The user's sister Sara lives in Berlin", MemoryRepository.normalizeFact("  my   sister Sara lives in Berlin.  "))
        assertEquals("The user is a morning person", MemoryRepository.normalizeFact("I'm a morning person"))
        assertEquals("The user is a teacher", MemoryRepository.normalizeFact("I am a teacher"))
        assertEquals("Prefers aisle seats", MemoryRepository.normalizeFact("Prefers aisle seats"))
        assertNull(MemoryRepository.normalizeFact("  a  "))
        assertNull(MemoryRepository.normalizeFact(""))
        assertEquals(420, MemoryRepository.normalizeFact("x".repeat(600))!!.length)
    }

    @Test
    fun duplicateDetectionCatchesExactContainmentAndNearDuplicates() {
        assertTrue(MemoryRepository.isDuplicate("The user prefers morning meetings", "the user prefers morning meetings!"))
        assertTrue(MemoryRepository.isDuplicate("The user's sister Sara lives in Berlin", "The user's sister Sara lives in Berlin and works there"))
        assertTrue(MemoryRepository.isDuplicate("The user goes to the gym on Monday evenings", "The user goes to the gym on Monday evening"))
        assertFalse(MemoryRepository.isDuplicate("The user prefers tea", "The user has a dentist appointment on Friday"))
        assertFalse(MemoryRepository.isDuplicate("The user's sister is Sara", "The user's brother is Ali"))
    }

    @Test
    fun ephemeralAndSensitiveFactsAreRejected() {
        assertTrue(MemoryRepository.looksSensitiveOrEphemeral("Your verification code is 483920"))
        assertTrue(MemoryRepository.looksSensitiveOrEphemeral("The password is hunter2 for wifi"))
        assertTrue(MemoryRepository.looksSensitiveOrEphemeral("Card 4111111111111111 on file"))
        assertFalse(MemoryRepository.looksSensitiveOrEphemeral("The user's sister Sara lives in Berlin"))
        assertFalse(MemoryRepository.looksSensitiveOrEphemeral("Dentist appointment on Dec 18 at 15:00"))
    }

    @Test
    fun tokenizationAndLexicalOverlap() {
        assertEquals(listOf("dentist", "appointment", "12"), MemoryRepository.tokenize("Dentist appointment, a b 12!!"))
        assertEquals(1f, MemoryRepository.lexicalScore(listOf("dentist", "appointment"), "The dentist appointment is Friday"), 0.0001f)
        assertEquals(0f, MemoryRepository.lexicalScore(listOf("gym"), "The dentist appointment is Friday"), 0.0001f)
        assertEquals(listOf("sara", "berlin"), MemoryRepository.tokenize("sara.berlin! sara"))
    }

    @Test
    fun categoryNormalizationCoversAliases() {
        assertEquals(MemoryCategories.PREFERENCES, MemoryCategories.normalize("Preference"))
        assertEquals(MemoryCategories.PROFILE, MemoryCategories.normalize("identity"))
        assertEquals(MemoryCategories.PEOPLE, MemoryCategories.normalize("relationships"))
        assertEquals(MemoryCategories.ROUTINES, MemoryCategories.normalize("habit"))
        assertEquals(MemoryCategories.NOTES, MemoryCategories.normalize("something-else"))
        assertEquals("People", MemoryCategories.label("people"))
        assertEquals("Notes", MemoryCategories.label("unknown"))
    }
}
