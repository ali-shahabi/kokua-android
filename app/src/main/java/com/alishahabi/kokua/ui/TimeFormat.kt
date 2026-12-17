package com.alishahabi.kokua.ui

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

fun formatClock(ms: Long): String {
    val text = SimpleDateFormat("h:mm a", Locale.US).format(Date(ms))
    return text.lowercase(Locale.US)
}

fun formatTimeOrDay(ms: Long, now: Long = System.currentTimeMillis()): String {
    val today = startOfDay(now)
    val yesterday = today - DAY_MS
    return when {
        ms >= today -> formatClock(ms)
        ms >= yesterday -> "Yesterday"
        else -> SimpleDateFormat("MMM d", Locale.US).format(Date(ms))
    }
}

fun formatDayHeader(ms: Long, now: Long = System.currentTimeMillis()): String {
    val today = startOfDay(now)
    val yesterday = today - DAY_MS
    return when {
        ms >= today -> "Today"
        ms >= yesterday -> "Yesterday"
        Calendar.getInstance().apply { timeInMillis = ms }.get(Calendar.YEAR) ==
            Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.YEAR) ->
            SimpleDateFormat("EEEE, MMM d", Locale.US).format(Date(ms))
        else -> SimpleDateFormat("MMM d, yyyy", Locale.US).format(Date(ms))
    }
}

fun formatResetTime(iso: String): String {
    if (iso.isBlank()) return ""
    return runCatching {
        val parser = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
            timeZone = java.util.TimeZone.getTimeZone("UTC")
        }
        val date = parser.parse(iso) ?: return iso
        val now = System.currentTimeMillis()
        val diff = date.time - now
        when {
            diff in 0..86_400_000L -> "in " + (diff / 3_600_000L).coerceAtLeast(1) + "h"
            diff > 0 -> SimpleDateFormat("MMM d", Locale.US).format(date)
            else -> "resetting"
        }
    }.getOrDefault("")
}

private const val DAY_MS = 24 * 60 * 60 * 1000L

fun startOfDay(ms: Long): Long = Calendar.getInstance().apply {
    timeInMillis = ms
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
}.timeInMillis
