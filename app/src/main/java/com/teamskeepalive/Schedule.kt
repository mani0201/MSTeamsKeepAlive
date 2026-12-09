package com.teamskeepalive

import java.time.LocalDateTime
import java.time.LocalTime

/** Working-hours window (FR-2). Overnight windows such as 22:00–06:00 are supported. */
object Schedule {

    fun parseTime(s: String?): LocalTime? {
        val m = Regex("""^\s*(\d{1,2}):(\d{2})\s*$""").find(s ?: return null) ?: return null
        val h = m.groupValues[1].toInt()
        val min = m.groupValues[2].toInt()
        if (h !in 0..23 || min !in 0..59) return null
        return LocalTime.of(h, min)
    }

    fun isActiveNow(p: Prefs, now: LocalDateTime = LocalDateTime.now()): Boolean {
        if (!p.scheduleEnabled) return true
        val start = parseTime(p.startTime) ?: LocalTime.of(9, 0)
        val end = parseTime(p.endTime) ?: LocalTime.of(18, 0)
        val t = now.toLocalTime()
        val days = p.activeDays
        return if (start <= end) {
            now.dayOfWeek.value.toString() in days && t >= start && t < end
        } else {
            // Overnight: the part after midnight belongs to the previous day's shift.
            when {
                t >= start -> now.dayOfWeek.value.toString() in days
                t < end -> now.minusDays(1).dayOfWeek.value.toString() in days
                else -> false
            }
        }
    }
}
