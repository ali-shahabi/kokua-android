package com.alishahabi.kokua.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

class AutomationTimeTest {
    private val utc = TimeZone.getTimeZone("UTC")
    // Tuesday 2026-12-15 18:00:00 UTC
    private val now: Long = Calendar.getInstance(utc, Locale.US).apply {
        clear()
        set(2026, Calendar.DECEMBER, 15, 18, 0, 0)
    }.timeInMillis

    private fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        Calendar.getInstance(utc, Locale.US).apply {
            clear()
            set(year, month, day, hour, minute, 0)
        }.timeInMillis

    @Test
    fun parsesRelativeDurations() {
        assertEquals(5, AutomationTime.parseInMinutes("in 5 minutes"))
        assertEquals(1, AutomationTime.parseInMinutes("in 1 minute"))
        assertEquals(90, AutomationTime.parseInMinutes("in 90 mins"))
        assertEquals(120, AutomationTime.parseInMinutes("in 2 hours"))
        assertEquals(60, AutomationTime.parseInMinutes("in 1 hour"))
        assertNull(AutomationTime.parseInMinutes("at 8 PM"))
        assertNull(AutomationTime.parseInMinutes("in 0 minutes"))
        assertNull(AutomationTime.parseInMinutes(null))
    }

    @Test
    fun findsRelativePhraseInSentence() {
        assertEquals("in 10 minutes", AutomationTime.findRelativePhrase("Remind me in 10 minutes to stretch"))
        assertEquals("in 2 hours", AutomationTime.findRelativePhrase("check in in 2 hours please"))
        assertNull(AutomationTime.findRelativePhrase("Send me hi at 8 PM"))
    }

    @Test
    fun parsesTimeOfDayIn12And24HourFormats() {
        assertEquals(18 to 30, AutomationTime.parseTimeOfDay("18:30"))
        assertEquals(8 to 0, AutomationTime.parseTimeOfDay("8"))
        assertEquals(20 to 30, AutomationTime.parseTimeOfDay("8:30 PM"))
        assertEquals(20 to 0, AutomationTime.parseTimeOfDay("8pm"))
        assertEquals(8 to 15, AutomationTime.parseTimeOfDay("8:15 am"))
        assertEquals(0 to 0, AutomationTime.parseTimeOfDay("12am"))
        assertEquals(12 to 0, AutomationTime.parseTimeOfDay("12 PM"))
        assertNull(AutomationTime.parseTimeOfDay("25:00"))
        assertNull(AutomationTime.parseTimeOfDay("13 PM"))
        assertNull(AutomationTime.parseTimeOfDay("8:75 PM"))
        assertNull(AutomationTime.parseTimeOfDay("not a time"))
    }

    @Test
    fun resolvesLocalTimesAgainstNow() {
        // Later today stays today.
        assertEquals(at(2026, Calendar.DECEMBER, 15, 18, 30), AutomationTime.parseTime("18:30", now, utc))
        // Earlier today rolls over to tomorrow.
        assertEquals(at(2026, Calendar.DECEMBER, 16, 8, 0), AutomationTime.parseTime("08:00", now, utc))
        // Explicit tomorrow / today prefixes.
        assertEquals(at(2026, Calendar.DECEMBER, 16, 9, 0), AutomationTime.parseTime("tomorrow 9:00", now, utc))
        assertEquals(at(2026, Calendar.DECEMBER, 16, 9, 0), AutomationTime.parseTime("tomorrow, 9am", now, utc))
        assertNull(AutomationTime.parseTime("today 08:00", now, utc))
        assertEquals(at(2026, Calendar.DECEMBER, 15, 20, 0), AutomationTime.parseTime("today 8:00 PM", now, utc))
        // ISO date-time.
        assertEquals(at(2026, Calendar.DECEMBER, 20, 7, 15), AutomationTime.parseTime("2026-12-20 07:15", now, utc))
        assertNull(AutomationTime.parseTime("sometime soon", now, utc))
    }

    @Test
    fun formatsFriendlyLocalTime() {
        // now is Dec 15 2026 18:00 UTC
        assertEquals("today 8:30 PM", AutomationTime.formatFriendly(at(2026, Calendar.DECEMBER, 15, 20, 30), now, utc))
        assertEquals("tomorrow 7:05 AM", AutomationTime.formatFriendly(at(2026, Calendar.DECEMBER, 16, 7, 5), now, utc))
        assertEquals("yesterday 9:00 AM", AutomationTime.formatFriendly(at(2026, Calendar.DECEMBER, 14, 9, 0), now, utc))
        assertEquals("midnight", "midnight".let { _ ->
            val formatted = AutomationTime.formatFriendly(at(2026, Calendar.DECEMBER, 16, 0, 0), now, utc)
            assertTrue(formatted.endsWith("12:00 AM"))
            "midnight"
        })
        val later = AutomationTime.formatFriendly(at(2026, Calendar.DECEMBER, 20, 12, 0), now, utc)
        assertTrue(later.startsWith("Sun Dec 20"))
        assertTrue(later.endsWith("12:00 PM"))
    }

    @Test
    fun parseTriggerPrefersExplicitMinutesThenRelativeThenAbsolute() {
        // Explicit in_minutes wins over a time string.
        assertEquals(now + 5 * 60_000L, AutomationTime.parseTrigger("8 PM", 5, now, utc))
        // Relative phrase inside `time`.
        assertEquals(now + 5 * 60_000L, AutomationTime.parseTrigger("in 5 minutes", null, now, utc))
        // Absolute local time.
        assertEquals(at(2026, Calendar.DECEMBER, 15, 20, 30), AutomationTime.parseTrigger("8:30 PM", null, now, utc))
        // Invalid.
        assertNull(AutomationTime.parseTrigger("nonsense", null, now, utc))
        assertNull(AutomationTime.parseTrigger(null, 0, now, utc))
        assertNull(AutomationTime.parseTrigger(null, null, now, utc))
    }

    @Test
    fun inMinutesRejectsZeroAndAcceptsWholeRange() {
        assertTrue(AutomationTime.parseInMinutes("in 1 minute") == 1)
        assertNull(AutomationTime.parseInMinutes("in -5 minutes"))
        assertNull(AutomationTime.parseInMinutes("in 1000000 minutes"))
    }
}
