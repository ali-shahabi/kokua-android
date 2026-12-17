package com.alishahabi.kokua.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RtlTest {
    @Test
    fun persianAndArabicTextIsDetectedAsRtl() {
        assertTrue(isRtlText("سلام! چطوری؟"))
        assertTrue(isRtlText("امروز چنده؟ موجودی حساب من چقدره؟"))
        assertTrue(isRtlText("مرحبا بالعالم"))
        assertTrue(isRtlText("שלום עולם"))
    }

    @Test
    fun englishTextStaysLtr() {
        assertFalse(isRtlText("Hello, how are you?"))
        assertFalse(isRtlText("Summarize my recent messages"))
        assertFalse(isRtlText("**Bold** heading"))
    }

    @Test
    fun directionFollowsTheFirstStrongCharacter() {
        // Leading digits, emoji or punctuation are neutral: the first letter decides.
        assertTrue(isRtlText("123 سلام"))
        assertTrue(isRtlText("😀 سلام دنیا"))
        assertTrue(isRtlText("... سلام"))
        assertFalse(isRtlText("123 Hello"))
        assertTrue(isRtlText("😀 سلام is Persian for hello"))
        assertFalse(isRtlText("😀 Hello سلام"))
        // Only neutral characters fall back to LTR.
        assertFalse(isRtlText("12345 !!! 😀"))
        assertFalse(isRtlText(""))
    }

    @Test
    fun persianScriptDetectionIsSeparateFromDirection() {
        assertTrue(hasPersianLetters("جستجوی آب و هوا"))
        assertFalse(hasPersianLetters("weather forecast"))
        assertFalse(hasPersianLetters("12345"))
    }
}
