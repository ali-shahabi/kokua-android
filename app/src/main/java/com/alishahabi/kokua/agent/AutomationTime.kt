package com.alishahabi.kokua.agent

import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Pure parsing helpers for scheduled messages ("send me hi at 8 PM", "remind me in 10 minutes",
 * "tomorrow 9:00", "2026-12-16 09:00"). All wall-clock times are resolved in [tz] (the phone's
 * local timezone by default).
 */
object AutomationTime {
    private val IN_RE = Regex("""\bin\s+(\d+)\s*(m|min|mins|minute|minutes|h|hr|hrs|hour|hours)\b""", RegexOption.IGNORE_CASE)
    private val ANY_IN_RE = Regex("""\bin\s+\d+\s*(?:mins?|minutes?|m|hours?|hrs?|h)\b""", RegexOption.IGNORE_CASE)
    private val DAY_TIME_RE = Regex("""^(today|tomorrow)[,\s]+(.+)$""", RegexOption.IGNORE_CASE)
    private val ISO_RE = Regex("""^(\d{4})-(\d{1,2})-(\d{1,2})[ t](\d{1,2}):(\d{2})""", RegexOption.IGNORE_CASE)
    private val TIME_RE = Regex("""^(\d{1,2})(?::(\d{2}))?\s*(am|pm|a\.m\.|p\.m\.)?$""", RegexOption.IGNORE_CASE)

    /** Finds a relative phrase like "in 5 minutes" / "in 2 hours" and returns it as minutes. */
    fun parseInMinutes(text: String?): Int? {
        val raw = text?.trim().orEmpty()
        if (raw.isEmpty()) return null
        val match = IN_RE.find(raw) ?: return null
        val count = match.groupValues[1].toIntOrNull() ?: return null
        val unit = match.groupValues[2].lowercase(Locale.US)
        val minutes = if (unit.startsWith("h")) count * 60 else count
        return minutes.takeIf { it in 1..525_600 }
    }

    /** Extracts the relative phrase ("in 5 minutes") from a sentence, if any. */
    fun findRelativePhrase(text: String): String? = ANY_IN_RE.find(text)?.value

    /** Parses a time of day ("18:30", "8:30 PM", "8pm", "8") into (hour24, minute). */
    fun parseTimeOfDay(raw: String): Pair<Int, Int>? {
        val match = TIME_RE.matchEntire(raw.trim()) ?: return null
        var hour = match.groupValues[1].toIntOrNull() ?: return null
        val minute = match.groupValues[2].toIntOrNull() ?: 0
        if (minute !in 0..59) return null
        val marker = match.groupValues[3].lowercase(Locale.US).replace(".", "")
        if (marker.isNotEmpty()) {
            if (hour !in 1..12) return null
            if (marker == "am") {
                if (hour == 12) hour = 0
            } else {
                if (hour != 12) hour += 12
            }
        } else if (hour !in 0..23) {
            return null
        }
        return hour to minute
    }

    /**
     * Resolves an absolute local time string to epoch millis. Without a date prefix the next
     * occurrence is used (today if still in the future, otherwise tomorrow). "today HH:mm" that
     * already passed returns null; "tomorrow HH:mm" always resolves to tomorrow.
     */
    fun parseTime(text: String?, now: Long, tz: TimeZone = TimeZone.getDefault()): Long? {
        val raw = text?.trim().orEmpty()
        if (raw.isEmpty()) return null
        ISO_RE.find(raw)?.let { match ->
            val cal = Calendar.getInstance(tz, Locale.US)
            cal.clear()
            cal.set(
                match.groupValues[1].toInt(),
                match.groupValues[2].toInt() - 1,
                match.groupValues[3].toInt(),
                match.groupValues[4].toInt(),
                match.groupValues[5].toInt(),
                0,
            )
            return cal.timeInMillis
        }
        var dayOffset: Int? = null
        var rest = raw
        DAY_TIME_RE.matchEntire(raw)?.let { match ->
            dayOffset = if (match.groupValues[1].lowercase(Locale.US) == "tomorrow") 1 else 0
            rest = match.groupValues[2].trim()
        }
        val time = parseTimeOfDay(rest) ?: return null
        val cal = Calendar.getInstance(tz, Locale.US).apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, time.first)
            set(Calendar.MINUTE, time.second)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (dayOffset != null) {
            cal.add(Calendar.DAY_OF_YEAR, dayOffset!!)
            if (dayOffset == 0 && cal.timeInMillis <= now + 2_000L) return null
            return cal.timeInMillis
        }
        if (cal.timeInMillis <= now + 2_000L) cal.add(Calendar.DAY_OF_YEAR, 1)
        return cal.timeInMillis
    }

    /** Human-friendly local description like "today 8:00 PM", "tomorrow 7:30 AM" or "Fri Dec 18, 9:00 AM". */
    fun formatFriendly(ms: Long, now: Long, tz: TimeZone = TimeZone.getDefault()): String {
        val target = Calendar.getInstance(tz, Locale.US).apply { timeInMillis = ms }
        val ref = Calendar.getInstance(tz, Locale.US).apply { timeInMillis = now }
        val targetDay = target.get(Calendar.YEAR) * 1000 + target.get(Calendar.DAY_OF_YEAR)
        val refDay = ref.get(Calendar.YEAR) * 1000 + ref.get(Calendar.DAY_OF_YEAR)
        val prefix = when (targetDay - refDay) {
            0 -> "today"
            1 -> "tomorrow"
            -1 -> "yesterday"
            else -> java.text.SimpleDateFormat("EEE MMM d", Locale.US).format(target.time)
        }
        val hour = target.get(Calendar.HOUR_OF_DAY)
        val hour12 = when {
            hour == 0 -> 12
            hour > 12 -> hour - 12
            else -> hour
        }
        val amPm = if (hour < 12) "AM" else "PM"
        val minute = target.get(Calendar.MINUTE).toString().padStart(2, '0')
        return "$prefix $hour12:$minute $amPm"
    }

    /**
     * Trigger epoch for a schedule request: an explicit [inMinutes] wins, then a relative phrase
     * inside [time] ("in 5 minutes"), then an absolute [time]. Null when invalid.
     */
    fun parseTrigger(time: String?, inMinutes: Int?, now: Long, tz: TimeZone = TimeZone.getDefault()): Long? {
        val relative = inMinutes?.takeIf { it > 0 } ?: if (time != null && parseTime(time, now, tz) == null) parseInMinutes(time) else null
        if (relative != null) {
            return if (relative in 1..525_600) now + relative * 60_000L else null
        }
        return parseTime(time, now, tz)
    }
}
