package com.example.engine.call

import com.example.data.repository.NexorSettings
import com.example.telecom.EndedCallRecord
import com.example.telecom.ManagedCallUiModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Explicit AI Call Assistant lifecycle states.
 */
enum class CallAiState {
    DISABLED,
    IDLE,
    LISTENING,
    PROCESSING,
    SPEAKING,
    INTERRUPTED,
    ERROR
}

data class CallAiUiState(
    val state: CallAiState = CallAiState.DISABLED,
    val isMasterEnabled: Boolean = false,
    val isSupportedOnDevice: Boolean = false,
    val isAutoAnswerPermitted: Boolean = false, // Permanently false by product invariant
    val activeCallId: String? = null,
    val activeLanguage: String = "AUTO",
    val statusMessage: String = "AI Call Assistant is OFF",
    val lastError: String? = null,
    val feasibilityReport: CellularAudioFeasibilityReport
)

/**
 * Independent AI Call Assistant state machine & safety gatekeeper.
 *
 * Enforced safety & honesty invariants:
 * 1. Automatic answering is permanently disabled (always returns false).
 * 2. When Master Switch is OFF, state stays DISABLED and zero call audio logic executes.
 * 3. Emergency calls never allow AI activation.
 * 4. If CellularAudioFeasibilityEvaluator reports BLOCKED (as on stock Android / OPPO CPH2667
 *    without CAPTURE_AUDIO_OUTPUT or cellular uplink TX injection), activation transitions cleanly
 *    to ERROR with a truthful explanation and refuses fake mic/speakerphone substitution or fake summaries.
 */
class CallAiAssistantController(
    private val feasibilityEvaluator: CellularAudioFeasibilityEvaluator
) {
    private val initialReport = feasibilityEvaluator.evaluate()

    private val _uiState = MutableStateFlow(
        CallAiUiState(
            state = CallAiState.DISABLED,
            isMasterEnabled = false,
            isSupportedOnDevice = initialReport.canRunTwoWayAiCall(),
            isAutoAnswerPermitted = false,
            statusMessage = "AI Call Assistant is OFF",
            feasibilityReport = initialReport
        )
    )
    val uiState: StateFlow<CallAiUiState> = _uiState.asStateFlow()

    @Volatile
    private var currentSettings: NexorSettings = NexorSettings()

    @Volatile
    private var attachedEmergencyCall: Boolean = false

    fun canAutoAnswer(): Boolean = false

    fun refreshFeasibility(): CellularAudioFeasibilityReport {
        val report = feasibilityEvaluator.evaluate()
        _uiState.value = _uiState.value.copy(
            isSupportedOnDevice = report.canRunTwoWayAiCall(),
            feasibilityReport = report
        )
        return report
    }

    fun syncSettings(settings: NexorSettings) {
        currentSettings = settings
        val report = refreshFeasibility()
        if (!settings.aiCallAssistantEnabled) {
            _uiState.value = _uiState.value.copy(
                state = CallAiState.DISABLED,
                isMasterEnabled = false,
                isAutoAnswerPermitted = false,
                activeCallId = null,
                activeLanguage = settings.aiCallLanguage,
                statusMessage = "AI Call Assistant is OFF",
                lastError = null,
                feasibilityReport = report
            )
        } else {
            val nextState = if (_uiState.value.state == CallAiState.DISABLED) CallAiState.IDLE else _uiState.value.state
            _uiState.value = _uiState.value.copy(
                state = nextState,
                isMasterEnabled = true,
                isAutoAnswerPermitted = false,
                activeLanguage = settings.aiCallLanguage,
                statusMessage = if (report.canRunTwoWayAiCall()) {
                    "Ready for manual per-call activation"
                } else {
                    "Waiting • Two-way SIM AI voice blocked by Android platform restrictions"
                },
                feasibilityReport = report
            )
        }
    }

    fun onCallAttached(call: ManagedCallUiModel) {
        attachedEmergencyCall = call.isEmergency
        if (!currentSettings.aiCallAssistantEnabled) {
            _uiState.value = _uiState.value.copy(
                state = CallAiState.DISABLED,
                activeCallId = null,
                statusMessage = "AI Call Assistant is OFF",
                lastError = null
            )
            return
        }
        if (call.isEmergency) {
            _uiState.value = _uiState.value.copy(
                state = CallAiState.DISABLED,
                activeCallId = null,
                statusMessage = "Emergency Call — AI Call Assistant locked OFF",
                lastError = null
            )
            return
        }
        _uiState.value = _uiState.value.copy(
            state = CallAiState.IDLE,
            activeCallId = call.callId,
            lastError = null,
            statusMessage = if (_uiState.value.isSupportedOnDevice) {
                "Tap Activate AI to begin"
            } else {
                "Normal Call Mode (Two-way AI SIM audio blocked by Android)"
            }
        )
    }

    /**
     * Attempts manual per-call AI activation. Never triggers automatically.
     * Returns Result.failure with an explicit, truthful platform explanation when blocked.
     */
    fun activateAiForCall(call: ManagedCallUiModel?): Result<Unit> {
        val report = refreshFeasibility()
        if (!currentSettings.aiCallAssistantEnabled) {
            val msg = "Enable AI Call Assistant in Settings > Phone & Calls first."
            _uiState.value = _uiState.value.copy(state = CallAiState.DISABLED, lastError = msg, statusMessage = msg)
            return Result.failure(IllegalStateException(msg))
        }
        if (call == null) {
            val msg = "No active call available for AI assistance."
            _uiState.value = _uiState.value.copy(state = CallAiState.ERROR, lastError = msg, statusMessage = msg)
            return Result.failure(IllegalStateException(msg))
        }
        if (call.isEmergency || attachedEmergencyCall) {
            val msg = "AI Call Assistant is permanently blocked on emergency calls."
            _uiState.value = _uiState.value.copy(state = CallAiState.ERROR, lastError = msg, statusMessage = msg)
            return Result.failure(SecurityException(msg))
        }
        if (!report.canRunTwoWayAiCall()) {
            val msg = "Two-way AI SIM audio is blocked on ${report.deviceLabel}: Android restricts VOICE_DOWNLINK capture (requires CAPTURE_AUDIO_OUTPUT) and provides no public VOICE_UPLINK injection API."
            _uiState.value = _uiState.value.copy(
                state = CallAiState.ERROR,
                activeCallId = call.callId,
                isSupportedOnDevice = false,
                lastError = msg,
                statusMessage = "AI Voice Call Blocked (Android Platform Restriction)"
            )
            return Result.failure(UnsupportedOperationException(msg))
        }

        _uiState.value = _uiState.value.copy(
            state = CallAiState.LISTENING,
            activeCallId = call.callId,
            lastError = null,
            statusMessage = "AI Call Assistant listening"
        )
        return Result.success(Unit)
    }

    /**
     * Explicit state transitions used when a genuine two-way media bridge is available.
     */
    fun transitionTo(nextState: CallAiState, message: String? = null) {
        if (!currentSettings.aiCallAssistantEnabled && nextState != CallAiState.DISABLED) return
        _uiState.value = _uiState.value.copy(
            state = nextState,
            statusMessage = message ?: when (nextState) {
                CallAiState.DISABLED -> "AI Call Assistant is OFF"
                CallAiState.IDLE -> "Idle"
                CallAiState.LISTENING -> "Listening to caller…"
                CallAiState.PROCESSING -> "Processing response…"
                CallAiState.SPEAKING -> "Speaking to caller…"
                CallAiState.INTERRUPTED -> "Interrupted by caller"
                CallAiState.ERROR -> "AI Call Assistant error"
            }
        )
    }

    fun interruptSpeaking() {
        if (_uiState.value.state == CallAiState.SPEAKING) {
            _uiState.value = _uiState.value.copy(
                state = CallAiState.INTERRUPTED,
                statusMessage = "Interrupted — caller speaking"
            )
        }
    }

    fun stopAi() {
        val next = if (currentSettings.aiCallAssistantEnabled) CallAiState.IDLE else CallAiState.DISABLED
        _uiState.value = _uiState.value.copy(
            state = next,
            activeCallId = null,
            lastError = null,
            statusMessage = if (currentSettings.aiCallAssistantEnabled) {
                "Returned to normal call controls"
            } else {
                "AI Call Assistant is OFF"
            }
        )
    }

    fun onAllCallsEnded(endedRecord: EndedCallRecord?) {
        attachedEmergencyCall = false
        stopAi()
    }

    /**
     * Builds the mandatory identity, honesty, and anti-commitment system prompt for AI call handling.
     */
    fun buildAssistantCallPrompt(
        ownerDisplayName: String = "the phone owner",
        languagePreference: String = currentSettings.aiCallLanguage
    ): String {
        val langNote = when (languagePreference.uppercase()) {
            "HI-IN", "HINDI" -> "Respond naturally in polite Hindi."
            "HINGLISH" -> "Respond naturally in conversational Hinglish."
            "EN-IN", "ENGLISH" -> "Respond in clear, polite Indian English."
            else -> "Match the caller's language naturally (English, Hindi, or Hinglish)."
        }
        return """
            You are NEXOR, an AI call assistant answering on behalf of $ownerDisplayName.
            Rules:
            - Clearly identify yourself as an AI assistant right away; never pretend to be human.
            - Keep answers brief, natural, polite, and conversational.
            - Ask who is calling and the purpose of the call.
            - Never make unauthorized promises, financial approvals, OTP disclosures, or legal commitments.
            - Never claim a call detail or summary unless directly heard.
            - $langNote
        """.trimIndent()
    }
}
