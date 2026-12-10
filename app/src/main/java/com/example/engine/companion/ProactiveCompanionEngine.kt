package com.example.engine.companion

import android.content.Context
import android.media.AudioManager
import com.example.data.model.AssistantVisualState
import com.example.data.model.ProactivePromptItem
import com.example.data.repository.NexorSettings
import com.example.telecom.CallManager
import java.util.Calendar
import java.util.LinkedHashSet
import kotlin.random.Random

data class ProactiveTopic(
    val id: String,
    val category: String,
    val opener: String,
    val followUpAnswer: String,
    val nextQuestion: String = ""
)

data class ProactiveTimingDecision(
    val allowed: Boolean,
    val reason: String
)

/**
 * Context-aware curiosity, daily check-in, and non-intrusive conversation initiator for NEXOR 2.1.
 * Respects quiet hours, phone calls, active sessions, music playback, and asked-topic history.
 */
class ProactiveCompanionEngine {

    private val askedTopicIds = LinkedHashSet<String>()
    private var lastPromptTimestampMs: Long = 0L

    var activeTopic: ProactiveTopic? = null
        private set

    private val topicLibrary: List<ProactiveTopic> = listOf(
        ProactiveTopic(
            id = "dogs_bark_vehicles",
            category = "Nature",
            opener = "Boss, can I ask you something? Why do dogs sometimes bark at vehicles passing on the road?",
            followUpAnswer = "It's mostly territorial instinct plus motion sensitivity — fast-moving wheels trigger their chase or alert reflex, and when the vehicle drives away, their brain thinks barking successfully protected their zone!",
            nextQuestion = "Have you noticed that near your street too?"
        ),
        ProactiveTopic(
            id = "sunset_sky_color",
            category = "Science",
            opener = "Boss, have you ever wondered why the sky changes colour during sunset?",
            followUpAnswer = "When the sun drops near the horizon, sunlight travels through a much thicker layer of atmosphere. Shorter blue wavelengths scatter away along the path, leaving the warmer reds, oranges, and golds to reach our eyes.",
            nextQuestion = "Do you prefer quiet evenings outdoors when you get a break?"
        ),
        ProactiveTopic(
            id = "space_neutron_star",
            category = "Space",
            opener = "Boss, I found something interesting about space. Want to hear it?",
            followUpAnswer = "A single teaspoon of neutron star matter weighs roughly as much as Mount Everest — because gravity crushes atoms so tightly that protons and electrons merge into pure neutrons.",
            nextQuestion = "Want another wild space fact or should we get back to work?"
        ),
        ProactiveTopic(
            id = "day_checkin",
            category = "Life",
            opener = "Boss, how did your day go?",
            followUpAnswer = "Always good to pause and take stock of the day. Even small wins count — what took most of your energy today?",
            nextQuestion = "Anything unfinished you'd like me to help organize for tomorrow?"
        ),
        ProactiveTopic(
            id = "work_break_nudge",
            category = "Life",
            opener = "Boss, you've been working quite a lot lately. Have you taken a proper break?",
            followUpAnswer = "Even five minutes away from screens — water, a quick stretch, or stepping outside — sharpens focus way more than forcing through fatigue.",
            nextQuestion = "Should I remind you to wrap up on time tonight?"
        ),
        ProactiveTopic(
            id = "octopus_three_hearts",
            category = "Nature",
            opener = "Boss, quick curiosity break — did you know octopuses actually have three hearts?",
            followUpAnswer = "Two pump blood to the gills and one pumps to the rest of the body — and oddly enough, that main heart briefly stops beating while they swim, which is why they prefer crawling!",
            nextQuestion = "Nature really writes weirder sci-fi than humans, right?"
        ),
        ProactiveTopic(
            id = "rubber_duck_tech",
            category = "Tech",
            opener = "Boss, quick tech thought — ever noticed how explaining a problem out loud solves it halfway?",
            followUpAnswer = "Engineers call it rubber-duck debugging: forcing a messy idea into plain spoken sentences immediately highlights the hidden assumption or missing step.",
            nextQuestion = "Got a knotty problem right now you want to bounce off me?"
        ),
        ProactiveTopic(
            id = "light_humor_coffee",
            category = "Humor",
            opener = "Boss, quick observation — humans invented supercomputers and still run primarily on tea, coffee, and sheer willpower. How's the fuel tank looking today?",
            followUpAnswer = "Fair enough! Just making sure you're running on good energy and not fumes.",
            nextQuestion = "Need anything handled hands-free while you recharge?"
        ),
        ProactiveTopic(
            id = "space_voyager_golden",
            category = "Space",
            opener = "Boss, random space thought — Voyager 1 is still cruising beyond our solar system carrying a golden record with Indian classical music on it.",
            followUpAnswer = "Yep — Kesarbai Kerkar's 'Jaat Kahan Ho' was chosen for the Golden Record in 1977, traveling over 24 billion kilometres away right now.",
            nextQuestion = "Pretty wild to think music from Earth is outliving generations in deep space, isn't it?"
        )
    )

    fun evaluateTiming(
        settings: NexorSettings,
        context: Context,
        visualState: AssistantVisualState = AssistantVisualState.IDLE,
        lastUserInteractionMs: Long = 0L,
        nowMs: Long = System.currentTimeMillis(),
        hourOfDayOverride: Int? = null,
        callManager: CallManager? = null
    ): ProactiveTimingDecision {
        if (!settings.proactiveConversationsEnabled) {
            return ProactiveTimingDecision(false, "Proactive conversations disabled in settings")
        }

        val currentHour = hourOfDayOverride ?: Calendar.getInstance().apply { timeInMillis = nowMs }.get(Calendar.HOUR_OF_DAY)
        if (settings.quietHoursEnabled && isWithinQuietHours(currentHour, settings.quietHoursStartHour, settings.quietHoursEndHour)) {
            return ProactiveTimingDecision(false, "Quiet hours active (${settings.quietHoursStartHour}:00–${settings.quietHoursEndHour}:00)")
        }

        // Check active or ringing calls via CallManager and AudioManager mode
        val activeCalls = callManager?.uiState?.value?.calls.orEmpty()
        if (activeCalls.isNotEmpty()) {
            return ProactiveTimingDecision(false, "Phone call in progress")
        }
        val audioManager = try {
            context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        } catch (_: Exception) {
            null
        }
        val mode = audioManager?.mode ?: AudioManager.MODE_NORMAL
        if (mode == AudioManager.MODE_IN_CALL ||
            mode == AudioManager.MODE_IN_COMMUNICATION ||
            mode == AudioManager.MODE_RINGTONE
        ) {
            return ProactiveTimingDecision(false, "Call or communication audio active")
        }

        // Never interrupt active music unless user explicitly opted in
        val isMusicPlaying = try {
            audioManager?.isMusicActive == true
        } catch (_: Exception) {
            false
        }
        if (isMusicPlaying && !settings.proactiveAllowMusicInterrupt) {
            return ProactiveTimingDecision(false, "Music playback active (interruptions disabled)")
        }

        // Never interrupt an active listening/processing/speaking turn
        if (visualState != AssistantVisualState.IDLE && visualState != AssistantVisualState.WAITING) {
            return ProactiveTimingDecision(false, "Assistant is currently busy ($visualState)")
        }

        // Respect conversational breathing room after user's last turn
        if (lastUserInteractionMs > 0L && (nowMs - lastUserInteractionMs) < 90_000L) {
            return ProactiveTimingDecision(false, "Recent user turn active; avoiding interruption")
        }

        // Respect frequency pacing
        val minIntervalMs = when (settings.proactiveFrequency.uppercase()) {
            "RARE" -> 6 * 3600_000L
            "REGULAR" -> 45 * 60_000L
            else -> 2 * 3600_000L // OCCASIONAL default
        }
        if (lastPromptTimestampMs > 0L && (nowMs - lastPromptTimestampMs) < minIntervalMs) {
            return ProactiveTimingDecision(false, "Frequency cooldown active (${settings.proactiveFrequency})")
        }

        return ProactiveTimingDecision(true, "Timing window clear")
    }

    fun generateNextPrompt(
        settings: NexorSettings,
        preferIdleCuriosity: Boolean = false,
        hourOfDay: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    ): ProactivePromptItem {
        val preferredCategories = settings.proactiveTopics
            .split(",")
            .map { it.trim().lowercase() }
            .filter { it.isNotBlank() }
            .toSet()

        val candidatesByTopic = if (preferredCategories.isNotEmpty()) {
            topicLibrary.filter { it.category.lowercase() in preferredCategories }.ifEmpty { topicLibrary }
        } else {
            topicLibrary
        }

        val unseen = candidatesByTopic.filter { it.id !in askedTopicIds }
        val pool = if (unseen.isNotEmpty()) {
            unseen
        } else {
            // Reset cycle cleanly once every topic has been covered, avoiding immediate repeat of activeTopic
            val previousId = activeTopic?.id
            askedTopicIds.clear()
            candidatesByTopic.filter { it.id != previousId }.ifEmpty { candidatesByTopic }
        }

        val picked = when {
            preferIdleCuriosity -> {
                pool.firstOrNull { it.category in setOf("Nature", "Science", "Space", "Humor") } ?: pool.random(Random)
            }
            hourOfDay >= 19 -> {
                pool.firstOrNull { it.id == "day_checkin" || it.id == "work_break_nudge" } ?: pool.random(Random)
            }
            else -> pool.first()
        }

        askedTopicIds.add(picked.id)
        activeTopic = picked
        lastPromptTimestampMs = System.currentTimeMillis()

        return ProactivePromptItem(
            topicId = picked.id,
            category = picked.category,
            message = picked.opener,
            followUpHint = picked.nextQuestion
        )
    }

    fun getFollowUpForUserReply(userReply: String): String? {
        val current = activeTopic ?: return null
        val lower = userReply.trim().lowercase()
        val isEngagement = lower == "why" ||
            lower == "why?" ||
            lower == "yes" ||
            lower == "yeah" ||
            lower == "sure" ||
            lower == "haan" ||
            lower.contains("tell me") ||
            lower.contains("what is it") ||
            lower.contains("hear it") ||
            lower.contains("batao") ||
            lower.contains("kyun") ||
            lower.contains("how come") ||
            lower.contains("interesting")

        if (!isEngagement) return null
        val suffix = if (current.nextQuestion.isNotBlank()) " ${current.nextQuestion}" else ""
        val reply = "${current.followUpAnswer}$suffix"
        activeTopic = null
        return reply
    }

    fun resetHistory() {
        askedTopicIds.clear()
        lastPromptTimestampMs = 0L
        activeTopic = null
    }

    companion object {
        fun isWithinQuietHours(hour: Int, startHour: Int, endHour: Int): Boolean {
            if (startHour == endHour) return false
            return if (startHour < endHour) {
                hour in startHour until endHour
            } else {
                // Midnight wrap e.g., 22..7
                hour >= startHour || hour < endHour
            }
        }
    }
}
