package com.example.alarm

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

sealed class TimeParseResult {
    data class Parsed(
        val triggerAtMillis: Long,
        val repeatDaysCsv: String,
        val exactTimeDescription: String,
        val hour24: Int,
        val minute: Int
    ) : TimeParseResult()

    data class NeedsClarification(
        val question: String,
        val slotName: String
    ) : TimeParseResult()

    data object Unparsed : TimeParseResult()
}

/**
 * Parses English, Hindi, and Hinglish natural-language alarm/reminder times into concrete
 * epoch timestamps and repeat schedules, and detects missing or ambiguous times (e.g. "7" without AM/PM).
 */
object NaturalTimeParser {

    fun parse(
        rawText: String,
        nowMillis: Long = System.currentTimeMillis(),
        isAlarm: Boolean = false
    ): TimeParseResult {
        val clean = rawText.trim()
        if (clean.isBlank()) return TimeParseResult.Unparsed
        val lower = clean.lowercase(Locale.ROOT)

        val repeatDaysCsv = when {
            lower.contains("every day") || lower.contains("everyday") || lower.contains("daily") || lower.contains("roz") -> "DAILY"
            lower.contains("weekday") || lower.contains("weekdays") -> "WEEKDAYS"
            lower.contains("weekend") || lower.contains("weekends") -> "WEEKENDS"
            else -> ""
        }

        // 1. Relative durations: "in 15 minutes", "after 30 mins", "2 hours later", "30 minute baad", "1 ghante baad"
        val relEnRegex = Regex(
            "(?:in|after)\\s+(\\d{1,3})\\s*(sec|secs|second|seconds|min|mins|minute|minutes|hr|hrs|hour|hours)\\b",
            RegexOption.IGNORE_CASE
        )
        val relHiRegex = Regex(
            "(\\d{1,3})\\s*(sec|second|min|mins|minute|minutes|ghanta|ghante|hour|hours)\\s+(?:baad|mein|me|later)",
            RegexOption.IGNORE_CASE
        )
        val relMatch = relEnRegex.find(lower) ?: relHiRegex.find(lower)
        if (relMatch != null) {
            val qty = relMatch.groupValues[1].toLongOrNull() ?: 0L
            val unit = relMatch.groupValues[2].lowercase(Locale.ROOT)
            if (qty > 0L) {
                val deltaMs = when {
                    unit.startsWith("sec") -> qty * 1_000L
                    unit.startsWith("min") -> qty * 60_000L
                    else -> qty * 3_600_000L
                }
                val targetCal = Calendar.getInstance().apply {
                    timeInMillis = nowMillis + deltaMs
                    if (deltaMs >= 60_000L) set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                return TimeParseResult.Parsed(
                    triggerAtMillis = targetCal.timeInMillis,
                    repeatDaysCsv = repeatDaysCsv,
                    exactTimeDescription = formatTimestamp(targetCal.timeInMillis),
                    hour24 = targetCal.get(Calendar.HOUR_OF_DAY),
                    minute = targetCal.get(Calendar.MINUTE)
                )
            }
        }

        // 2. Named time of day without digits ("tonight", "this evening", "tomorrow morning", "kal subah")
        val hasTomorrow = lower.contains("tomorrow") || lower.contains("kal")
        val hasMorningWord = lower.contains("morning") || lower.contains("subah") || lower.contains("savere")
        val hasAfternoonWord = lower.contains("afternoon") || lower.contains("dopahar")
        val hasEveningWord = lower.contains("evening") || lower.contains("shaam") || lower.contains("sham")
        val hasNightWord = lower.contains("night") || lower.contains("tonight") || lower.contains("raat")

        // Match explicit clock time (avoid matching bare "30" inside "30 minutes", which already returned above)
        val clockRegex = Regex(
            "\\b(\\d{1,2})(?::(\\d{2}))?\\s*(a\\.?m\\.?|p\\.?m\\.?|am|pm|baje|o'clock)?\\b",
            RegexOption.IGNORE_CASE
        )
        val numericMatch = clockRegex.findAll(lower).firstOrNull { match ->
            val rawHour = match.groupValues[1].toIntOrNull() ?: return@firstOrNull false
            val hasColon = match.groupValues[2].isNotBlank()
            val hasMeridiem = match.groupValues[3].isNotBlank()
            val preceding = lower.substring(0, match.range.first).trimEnd()
            val looksLikeTime = hasColon || hasMeridiem ||
                preceding.endsWith("at") || preceding.endsWith("for") || preceding.endsWith("pe") ||
                hasTomorrow || hasMorningWord || hasAfternoonWord || hasEveningWord || hasNightWord
            looksLikeTime && rawHour in 0..23
        }

        if (numericMatch != null) {
            var hour = numericMatch.groupValues[1].toIntOrNull() ?: return TimeParseResult.Unparsed
            val minute = numericMatch.groupValues[2].toIntOrNull() ?: 0
            if (minute !in 0..59) return TimeParseResult.Unparsed

            val merRaw = numericMatch.groupValues[3].replace(".", "").lowercase(Locale.ROOT)
            val explicitAm = merRaw == "am" || hasMorningWord
            val explicitPm = merRaw == "pm" || hasAfternoonWord || hasEveningWord || hasNightWord

            if (hour in 13..23) {
                // Unambiguous 24h time
            } else if (explicitAm) {
                if (hour == 12) hour = 0
            } else if (explicitPm) {
                if (hour in 1..11) hour += 12
            } else if (hour in 1..12) {
                // Ambiguous 1..12 without AM/PM or morning/evening cue!
                val langHint = if (lower.contains("baje") || lower.contains("kal") || lower.contains("karo") || lower.contains("lagao")) {
                    "Boss, $hour:${"%02d".format(minute)} subah (AM) ke liye set karun ya shaam/raat (PM) ke liye?"
                } else {
                    "Boss, should I set that for $hour:${"%02d".format(minute)} AM or $hour:${"%02d".format(minute)} PM?"
                }
                return TimeParseResult.NeedsClarification(
                    question = langHint,
                    slotName = "alarm_meridiem"
                )
            }

            val cal = Calendar.getInstance().apply {
                timeInMillis = nowMillis
                set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
                set(Calendar.MINUTE, minute)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                if (hasTomorrow) {
                    add(Calendar.DAY_OF_YEAR, 1)
                } else if (timeInMillis <= nowMillis) {
                    add(Calendar.DAY_OF_YEAR, 1)
                }
            }
            return TimeParseResult.Parsed(
                triggerAtMillis = cal.timeInMillis,
                repeatDaysCsv = repeatDaysCsv,
                exactTimeDescription = formatTimestamp(cal.timeInMillis),
                hour24 = cal.get(Calendar.HOUR_OF_DAY),
                minute = cal.get(Calendar.MINUTE)
            )
        }

        // Daypart defaults if user said e.g. "tomorrow morning" or "tonight" without hour
        if (hasTomorrow || hasMorningWord || hasEveningWord || hasNightWord) {
            val cal = Calendar.getInstance().apply {
                timeInMillis = nowMillis
                val defaultHour = when {
                    hasMorningWord -> 8
                    hasAfternoonWord -> 14
                    hasEveningWord -> 18
                    hasNightWord -> 21
                    else -> if (isAlarm) 7 else 9
                }
                set(Calendar.HOUR_OF_DAY, defaultHour)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                if (hasTomorrow || timeInMillis <= nowMillis) {
                    add(Calendar.DAY_OF_YEAR, 1)
                }
            }
            return TimeParseResult.Parsed(
                triggerAtMillis = cal.timeInMillis,
                repeatDaysCsv = repeatDaysCsv,
                exactTimeDescription = formatTimestamp(cal.timeInMillis),
                hour24 = cal.get(Calendar.HOUR_OF_DAY),
                minute = cal.get(Calendar.MINUTE)
            )
        }

        return TimeParseResult.NeedsClarification(
            question = if (isAlarm) {
                "What time should I set the alarm for, Boss? (For example, 7 AM or tomorrow at 6:30 AM)"
            } else {
                "When would you like me to remind you, Boss? (For example, in 30 minutes or tomorrow at 9 AM)"
            },
            slotName = "alarm_time"
        )
    }

    fun formatTimestamp(triggerAtMillis: Long): String {
        val fmt = SimpleDateFormat("EEE, MMM d • h:mm a", Locale.getDefault())
        return fmt.format(java.util.Date(triggerAtMillis))
    }

    fun computeNextRepeatMillis(currentTriggerMillis: Long, repeatDaysCsv: String): Long? {
        if (repeatDaysCsv.isBlank()) return null
        val cal = Calendar.getInstance().apply { timeInMillis = currentTriggerMillis }
        return when (repeatDaysCsv.uppercase(Locale.ROOT)) {
            "DAILY" -> {
                cal.add(Calendar.DAY_OF_YEAR, 1)
                cal.timeInMillis
            }
            "WEEKDAYS" -> {
                do {
                    cal.add(Calendar.DAY_OF_YEAR, 1)
                } while (cal.get(Calendar.DAY_OF_WEEK) in setOf(Calendar.SATURDAY, Calendar.SUNDAY))
                cal.timeInMillis
            }
            "WEEKENDS" -> {
                do {
                    cal.add(Calendar.DAY_OF_YEAR, 1)
                } while (cal.get(Calendar.DAY_OF_WEEK) !in setOf(Calendar.SATURDAY, Calendar.SUNDAY))
                cal.timeInMillis
            }
            else -> {
                cal.add(Calendar.DAY_OF_YEAR, 1)
                cal.timeInMillis
            }
        }
    }
}
