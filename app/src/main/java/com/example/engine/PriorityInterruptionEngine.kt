package com.example.engine

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap

/**
 * Central priority & interruption resolver (Part 15).
 * Strict precedence:
 * 1. Emergency call escalations
 * 2. Active calls & Boss voice interrupts
 * 3. Security-sensitive operations
 * 4. Explicit Boss commands
 * 5. Important notifications
 * 6. Music and entertainment
 * 7. Routine reminders / proactive chatter
 */
enum class PriorityTier(val weight: Int, val label: String) {
    EMERGENCY_CALL_ESCALATION(100, "Emergency Call Escalation"),
    ACTIVE_CALL_OR_BOSS_INTERRUPT(90, "Active Call / Boss Interrupt"),
    SECURITY_SENSITIVE_OP(80, "Security Operation"),
    EXPLICIT_BOSS_COMMAND(70, "Boss Command"),
    IMPORTANT_NOTIFICATION(60, "Important Notification"),
    MUSIC_ENTERTAINMENT(40, "Music & Entertainment"),
    ROUTINE_REMINDER(30, "Routine Reminder")
}

enum class InterruptionAction {
    PROCEED,
    PREEMPT_LOWER_PRIORITY,
    DUCK_OR_PAUSE_MUSIC,
    DEFER_LOWER_PRIORITY
}

data class ActivePriorityClaim(
    val sourceId: String,
    val tier: PriorityTier,
    val reason: String,
    val startedAtMs: Long = System.currentTimeMillis()
)

data class PriorityStateSnapshot(
    val activeClaims: List<ActivePriorityClaim> = emptyList(),
    val highestTier: PriorityTier? = null,
    val micOwner: String? = null,
    val musicPausedByPriority: Boolean = false,
    val lastPreemptionNote: String = ""
)

class PriorityInterruptionEngine {

    private val claims = ConcurrentHashMap<String, ActivePriorityClaim>()
    private val _state = MutableStateFlow(PriorityStateSnapshot())
    val state: StateFlow<PriorityStateSnapshot> = _state.asStateFlow()

    @Volatile
    private var currentMicOwner: String? = null

    @Volatile
    private var currentMicTier: PriorityTier? = null

    @Volatile
    private var musicPausedForHigherPriority: Boolean = false

    @Synchronized
    fun acquire(
        sourceId: String,
        tier: PriorityTier,
        reason: String
    ): InterruptionAction {
        val currentTop = highestActiveTierLocked()
        claims[sourceId] = ActivePriorityClaim(
            sourceId = sourceId,
            tier = tier,
            reason = reason
        )

        val action = when {
            currentTop != null && tier.weight > currentTop.weight -> {
                if (claims.values.any { it.tier == PriorityTier.MUSIC_ENTERTAINMENT } &&
                    tier.weight >= PriorityTier.IMPORTANT_NOTIFICATION.weight
                ) {
                    musicPausedForHigherPriority = true
                    publishLocked("Preempted ${currentTop.label} & paused/ducked music for ${tier.label}")
                    InterruptionAction.DUCK_OR_PAUSE_MUSIC
                } else {
                    publishLocked("Preempted ${currentTop.label} for ${tier.label}")
                    InterruptionAction.PREEMPT_LOWER_PRIORITY
                }
            }
            currentTop != null && tier.weight < currentTop.weight -> {
                publishLocked("Deferred $sourceId (${tier.label}) behind ${currentTop.label}")
                InterruptionAction.DEFER_LOWER_PRIORITY
            }
            else -> {
                publishLocked("Acquired ${tier.label} ($sourceId)")
                InterruptionAction.PROCEED
            }
        }
        return action
    }

    @Synchronized
    fun release(sourceId: String): Boolean {
        val removed = claims.remove(sourceId) != null
        if (currentMicOwner == sourceId) {
            currentMicOwner = null
            currentMicTier = null
        }
        val shouldResumeMusic = musicPausedForHigherPriority &&
            claims.values.none { it.tier.weight >= PriorityTier.IMPORTANT_NOTIFICATION.weight }
        if (shouldResumeMusic) {
            musicPausedForHigherPriority = false
        }
        publishLocked(if (removed) "Released $sourceId" else _state.value.lastPreemptionNote)
        return shouldResumeMusic
    }

    @Synchronized
    fun canAcquireMic(requesterId: String, tier: PriorityTier): Boolean {
        val ownerTier = currentMicTier
        if (currentMicOwner == null || currentMicOwner == requesterId || ownerTier == null) {
            currentMicOwner = requesterId
            currentMicTier = tier
            publishLocked("Mic granted to $requesterId (${tier.label})")
            return true
        }
        return if (tier.weight >= ownerTier.weight) {
            currentMicOwner = requesterId
            currentMicTier = tier
            publishLocked("Mic preempted for $requesterId (${tier.label})")
            true
        } else {
            publishLocked("Mic denied to $requesterId (${tier.label}); held by $currentMicOwner (${ownerTier.label})")
            false
        }
    }

    @Synchronized
    fun releaseMic(ownerId: String) {
        if (currentMicOwner == ownerId) {
            currentMicOwner = null
            currentMicTier = null
            publishLocked("Mic released by $ownerId")
        }
    }

    @Synchronized
    fun shouldPreemptTts(incomingTier: PriorityTier): Boolean {
        val top = highestActiveTierLocked() ?: return false
        return incomingTier.weight > top.weight
    }

    @Synchronized
    fun hasHigherOrEqualActive(minTier: PriorityTier): Boolean {
        val top = highestActiveTierLocked() ?: return false
        return top.weight >= minTier.weight
    }

    @Synchronized
    fun shouldAllowMusicInterrupt(proactiveAllowed: Boolean): Boolean {
        val emergencyOrCallActive = claims.values.any {
            it.tier == PriorityTier.EMERGENCY_CALL_ESCALATION ||
                it.tier == PriorityTier.ACTIVE_CALL_OR_BOSS_INTERRUPT ||
                it.tier == PriorityTier.SECURITY_SENSITIVE_OP
        }
        if (emergencyOrCallActive) return false
        val bossCommandActive = claims.values.any { it.tier == PriorityTier.EXPLICIT_BOSS_COMMAND }
        return !bossCommandActive && proactiveAllowed
    }

    @Synchronized
    fun resetForTests() {
        claims.clear()
        currentMicOwner = null
        currentMicTier = null
        musicPausedForHigherPriority = false
        publishLocked("")
    }

    private fun highestActiveTierLocked(): PriorityTier? =
        claims.values.maxByOrNull { it.tier.weight }?.tier

    private fun publishLocked(note: String) {
        val ordered = claims.values.sortedByDescending { it.tier.weight }
        _state.value = PriorityStateSnapshot(
            activeClaims = ordered,
            highestTier = ordered.firstOrNull()?.tier,
            micOwner = currentMicOwner,
            musicPausedByPriority = musicPausedForHigherPriority,
            lastPreemptionNote = note
        )
    }
}
