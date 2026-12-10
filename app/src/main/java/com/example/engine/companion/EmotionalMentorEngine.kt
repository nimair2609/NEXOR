package com.example.engine.companion

import com.example.data.repository.NexorSettings
import java.util.Locale

data class EmotionalCueAssessment(
    val detectedMoodTag: String, // NEUTRAL, TIRED, STRESSED, DISCOURAGED, POSITIVE
    val confidenceSignalsCount: Int,
    val tentativeObservation: String?,
    val mentorPromptGuidance: String
)

/**
 * Emotional Intelligence & Personal Mentor Mode Engine for NEXOR 2.1.
 *
 * Safeguards:
 * - Respects user toggle `emotionalAnalysisEnabled`.
 * - Never claims certainty or diagnoses mental health.
 * - Never infers mood from a single isolated signal (requires >= 2 corroborating signals).
 * - Never manipulates, guilt-trips, creates dependency, or claims human emotions.
 * - Uses voice-tone variability strictly as an optional weak cue when explicitly enabled.
 */
class EmotionalMentorEngine {

    fun assessEmotionalCues(
        recentUserTurns: List<String>,
        currentInput: String,
        settings: NexorSettings,
        voiceEnergyVariance: Float? = null,
        currentHour: Int = 12
    ): EmotionalCueAssessment {
        if (!settings.emotionalAnalysisEnabled) {
            return EmotionalCueAssessment(
                detectedMoodTag = "DISABLED",
                confidenceSignalsCount = 0,
                tentativeObservation = null,
                mentorPromptGuidance = "Emotional cue adaptation is turned off by user preference. Respond as a helpful, clear personal companion addressing Boss."
            )
        }

        val combinedTurns = (recentUserTurns + currentInput).map { it.trim() }.filter { it.isNotBlank() }
        val lowerCurrent = currentInput.lowercase(Locale.ROOT)
        val lowerRecent = combinedTurns.takeLast(3).joinToString(" ").lowercase(Locale.ROOT)

        var stressSignals = 0
        var tiredSignals = 0
        var discouragedSignals = 0
        var positiveSignals = 0

        // Signal 1: Explicit statement or recurring stressful/tired wording
        val stressWords = listOf("stressed", "overwhelmed", "anxious", "too much work", "burned out", "burnout", "pressure", "panic")
        val tiredWords = listOf("tired", "exhausted", "sleepy", "drained", "long day", "no energy", "thak gaya", "thak")
        val discouragedWords = listOf("stuck", "failing", "confused", "lost", "nothing works", "give up", "bad day", "frustrated", "upset")
        val positiveWords = listOf("excited", "nailed it", "happy", "great news", "finished", "awesome", "proud", "got selected")

        if (stressWords.any { lowerCurrent.contains(it) }) stressSignals++
        if (stressWords.any { w -> recentUserTurns.count { it.lowercase(Locale.ROOT).contains(w) } >= 1 }) stressSignals++

        if (tiredWords.any { lowerCurrent.contains(it) }) tiredSignals++
        if (tiredWords.any { w -> recentUserTurns.count { it.lowercase(Locale.ROOT).contains(w) } >= 1 }) tiredSignals++

        if (discouragedWords.any { lowerCurrent.contains(it) }) discouragedSignals++
        if (discouragedWords.any { w -> recentUserTurns.count { it.lowercase(Locale.ROOT).contains(w) } >= 1 }) discouragedSignals++

        if (positiveWords.any { lowerCurrent.contains(it) }) positiveSignals++
        if (positiveWords.any { w -> recentUserTurns.count { it.lowercase(Locale.ROOT).contains(w) } >= 1 }) positiveSignals++

        // Signal 2: Behavioral shift — sudden brevity / quiet short replies across recent turns vs prior turns
        if (recentUserTurns.size >= 3) {
            val earlierAvg = recentUserTurns.dropLast(1).map { it.length }.average()
            val lastTwoShort = combinedTurns.takeLast(2).all { it.length <= 14 }
            if (earlierAvg >= 32.0 && lastTwoShort && !lowerCurrent.startsWith("yes") && !lowerCurrent.startsWith("ok")) {
                tiredSignals++
                stressSignals++
            }
        }

        // Signal 3: Late-night work context (only corroborates tired/stress cues, never alone)
        if ((currentHour >= 23 || currentHour < 5) && (lowerRecent.contains("work") || lowerRecent.contains("code") || lowerRecent.contains("study") || tiredSignals > 0)) {
            tiredSignals++
        }

        // Signal 4: Explicit multi-phrasing ("honestly", "really", punctuation/repetition + cue)
        if ((lowerCurrent.contains("really") || lowerCurrent.contains("honestly") || lowerCurrent.contains("so ")) &&
            (stressWords.any { lowerCurrent.contains(it) } || tiredWords.any { lowerCurrent.contains(it) } || discouragedWords.any { lowerCurrent.contains(it) })
        ) {
            if (stressSignals > 0) stressSignals++
            if (tiredSignals > 0) tiredSignals++
            if (discouragedSignals > 0) discouragedSignals++
        }

        // Signal 5: Optional voice acoustic energy cue (only if explicitly enabled & hardware data exists)
        if (settings.voiceToneCuesEnabled && voiceEnergyVariance != null && voiceEnergyVariance < 0.08f) {
            tiredSignals++
        }

        // Multi-signal threshold: MUST have >= 2 signals before forming even a tentative cue
        return when {
            stressSignals >= 2 -> EmotionalCueAssessment(
                detectedMoodTag = "STRESSED",
                confidenceSignalsCount = stressSignals,
                tentativeObservation = "It sounds like a lot might be on your plate right now, Boss.",
                mentorPromptGuidance = "Mentor Mode: User may be feeling stretched or pressured (never claim certainty, never diagnose). Acknowledge gently, offer to listen first or break things into one small practical step."
            )
            tiredSignals >= 2 -> EmotionalCueAssessment(
                detectedMoodTag = "TIRED",
                confidenceSignalsCount = tiredSignals,
                tentativeObservation = "You seem a bit tired right now, Boss.",
                mentorPromptGuidance = "Mentor Mode: User seems low on energy (keep phrasing tentative like 'you seem'). Keep reply calm, brief, supportive, and suggest a short rest if appropriate."
            )
            discouragedSignals >= 2 -> EmotionalCueAssessment(
                detectedMoodTag = "DISCOURAGED",
                confidenceSignalsCount = discouragedSignals,
                tentativeObservation = "It sounds like today has been frustrating, Boss.",
                mentorPromptGuidance = "Mentor Mode: Listen warmly first without toxic positivity or lecturing. Ask if they want to vent or troubleshoot one step together."
            )
            positiveSignals >= 2 -> EmotionalCueAssessment(
                detectedMoodTag = "POSITIVE",
                confidenceSignalsCount = positiveSignals,
                tentativeObservation = null,
                mentorPromptGuidance = "User seems in great spirits! Celebrate warmly as a supportive friend while staying natural."
            )
            else -> EmotionalCueAssessment(
                detectedMoodTag = "NEUTRAL",
                confidenceSignalsCount = 0,
                tentativeObservation = null,
                mentorPromptGuidance = "Supportive Personal Mentor Mode active: communicate warmly and honestly as Boss's smart companion. Respectfully push back if a proposed plan sounds rushed or risky, offer practical steps when asked."
            )
        }
    }

    fun isMentorTopic(input: String): Boolean {
        val lower = input.lowercase(Locale.ROOT)
        val triggers = listOf(
            "advice", "mentor", "career", "productive", "productivity", "focus", "procrastinat",
            "decision", "should i", "goal", "habit", "motivat", "stressed", "overwhelmed",
            "tired", "exhausted", "burnout", "feeling down", "bad day", "time management", "skip sleep"
        )
        return triggers.any { lower.contains(it) }
    }

    fun generateLocalMentorResponse(
        input: String,
        assessment: EmotionalCueAssessment
    ): String {
        val lower = input.lowercase(Locale.ROOT)

        // Respectful pushback on clearly unhealthy/impulsive choices
        if (lower.contains("skip sleep") || lower.contains("pull an all nighter") || lower.contains("all-nighter") || lower.contains("no sleep")) {
            return "Boss, honestly I'd push back a little on skipping sleep altogether. You'll get diminishing returns after a couple of hours and tomorrow takes the hit — how about wrapping just one high-priority item for 30 minutes and getting proper rest?"
        }
        if (lower.contains("quit my job") && (lower.contains("today") || lower.contains("right now") || lower.contains("angry"))) {
            return "Boss, if things are heated right now, I'd hold off on making a final move today. Let's cool down, list what's pushing you toward leaving versus what backup you want lined up, and then decide with a clear head."
        }

        return when (assessment.detectedMoodTag) {
            "STRESSED" -> "${assessment.tentativeObservation ?: "Sounds like a lot is hitting at once, Boss."} Do you want to just talk it out first, or should we pick the single smallest thing to clear off your plate right now?"
            "TIRED" -> "${assessment.tentativeObservation ?: "You seem pretty drained, Boss."} No need to push hard on everything tonight — grab some water or rest, and tell me if there's one quick thing I can take care of for you."
            "DISCOURAGED" -> "${assessment.tentativeObservation ?: "That sounds really frustrating, Boss."} Take a breath — I'm right here if you want to vent, or if you want we can look at one practical next step together."
            "POSITIVE" -> "That's awesome news, Boss! Really glad things are clicking — want to lock in the next milestone while momentum is high?"
            else -> when {
                lower.contains("procrastinat") || lower.contains("focus") || lower.contains("productive") ->
                    "Boss, when focus stalls, big tasks feel heavier than they are. Pick one 10-minute starter piece — not the whole project — and let's clear just that first. What's the top item on your desk?"
                lower.contains("career") || lower.contains("decision") || lower.contains("should i") ->
                    "Let's break it down cleanly, Boss: what's the upside if it works, what's the worst-case downside, and is that downside reversible? Tell me the two options you're weighing and I'll give you an honest take."
                lower.contains("goal") || lower.contains("habit") ->
                    "I'm with you, Boss. Consistency beats intensity every time — want to pick a small daily habit and save that goal to your Memory Vault so I can help keep you accountable?"
                else ->
                    "I've got your back, Boss. Tell me what's on your mind — whether you just want to bounce ideas around or map out practical next steps."
            }
        }
    }
}
