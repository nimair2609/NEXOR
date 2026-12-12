package com.example.engine.call

import android.content.Context
import android.util.Log
import com.example.data.local.entity.CallSummaryEntity
import com.example.data.repository.CallScriptProfile
import com.example.data.repository.CallScriptRepository
import com.example.data.repository.CallScriptSection
import com.example.data.repository.CallScriptTemplate
import com.example.data.repository.CallSummaryRepository
import com.example.data.repository.NexorSettings
import com.example.data.repository.PrivacyAuditRepository
import com.example.engine.PriorityInterruptionEngine
import com.example.engine.PriorityTier
import com.example.engine.ai.MultiProviderAiEngine
import com.example.engine.voice.TextToSpeechManager
import com.example.telecom.CallManager
import com.example.telecom.CallNotificationManager
import com.example.telecom.EndedCallRecord
import com.example.telecom.ManagedCallUiModel
import com.example.telecom.NexorCallState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Locale

data class EmergencyEscalationAlert(
    val active: Boolean = false,
    val severity: String = "NONE", // CRITICAL, HIGH, NONE
    val reason: String = "",
    val callerName: String = "",
    val callerNumber: String = "",
    val triggeredAtMs: Long = System.currentTimeMillis(),
    val bossResponded: Boolean = false,
    val actionTaken: String = ""
)

enum class ReceptionistStage {
    IDLE,
    ANNOUNCING_TO_BOSS,
    AWAITING_OWNER_DECISION,
    OWNER_ANSWERING,
    GREETING_CALLER,
    ASKING_RECORDING_CONSENT,
    CONVERSING,
    WRAPPING_UP,
    SAVING_NOTE,
    REPORTING_TO_BOSS,
    READING_SUMMARY,
    COMPLETED,
    DECLINED,
    SIM_BLOCKED
}

data class ReceptionistUiState(
    val stage: ReceptionistStage = ReceptionistStage.IDLE,
    val activeCallId: String? = null,
    val callerName: String = "",
    val callerNumber: String = "",
    val callTransport: CallTransportType = CallTransportType.CELLULAR_SIM,
    val bossDecision: String = "UNSET", // ANSWER_MYSELF, NEXOR_HANDLE, DECLINED, UNSET
    val recordingConsentStatus: String = "NOT_ASKED", // NOT_ASKED, GRANTED, DECLINED
    val isAiSpeaking: Boolean = false,
    val isAiListening: Boolean = false,
    val ownerPromptText: String = "",
    val statusHeadline: String = "Receptionist Standby",
    val statusDetail: String = "Waiting for incoming calls. Never auto-answers without your decision.",
    val liveTurns: List<ReceptionistTurn> = emptyList(),
    val pendingReportRecordId: Long? = null,
    val pendingReportSummary: StructuredReceptionistNote? = null,
    val reportPromptText: String = "",
    val lastBossDecisionNote: String? = null,
    val bridgeStatus: VoipBridgeStatus = VoipBridgeStatus(),
    val emergencyEscalation: EmergencyEscalationAlert? = null,
    val isCallerOnHold: Boolean = false,
    val activeScriptProfile: String = CallScriptProfile.PERSONAL.id
)

/**
 * Core End-to-End Personal AI Call Receptionist Controller integrated into NEXOR.
 *
 * Implements Nimai's 6-stage workflow inside the existing Telecom + AI + Room Vault architecture:
 * 1. Incoming Call Detection -> contacts lookup -> SIP answer policy or voice prompt to Boss
 * 2. Explicit Owner Decision -> Answer Myself / NEXOR Handle / Decline (carrier SIM auto-answer permanently OFF)
 * 3. AI Introduction from editable Call Script Center + Recording Consent Gate
 * 4. Multi-Turn Two-Way VoIP/SIP Conversation + Live Emergency Escalation + Boss Intervention Controls
 * 5. Call End -> Structured Note Encrypted Persistence linked to Call History
 * 6. Report Back to Boss ("Boss, your call with [Name] is finished... Would you like me to read it?")
 */
class CallReceptionistController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val callManager: CallManager,
    private val feasibilityEvaluator: CellularAudioFeasibilityEvaluator,
    private val voipBridge: VoipReceptionistAudioBridge,
    private val callSummaryRepository: CallSummaryRepository,
    private val callAiController: CallAiAssistantController,
    private val multiProviderAiEngine: MultiProviderAiEngine? = null,
    private val privacyAuditRepository: PrivacyAuditRepository? = null,
    private val callNotificationManager: CallNotificationManager? = null,
    private val ttsProvider: () -> TextToSpeechManager? = { null },
    private val voiceListenCallback: ((onResult: (String) -> Unit) -> Unit)? = null,
    private val callScriptRepository: CallScriptRepository? = null,
    private val priorityEngine: PriorityInterruptionEngine? = null
) {
    companion object {
        private const val TAG = "CallReceptionistCtrl"
    }

    private val _uiState = MutableStateFlow(
        ReceptionistUiState(bridgeStatus = voipBridge.bridgeStatus.value)
    )
    val uiState: StateFlow<ReceptionistUiState> = _uiState.asStateFlow()

    @Volatile
    private var currentSettings: NexorSettings = NexorSettings()

    @Volatile
    private var sessionStartMs: Long = 0L

    @Volatile
    private var activeCallScriptSnapshot: CallScriptTemplate? = null

    @Volatile
    private var cachedPersonalScript: CallScriptTemplate? = null

    @Volatile
    private var cachedBusinessScript: CallScriptTemplate? = null

    @Volatile
    private var lastEscalationCallId: String? = null

    @Volatile
    private var lastEscalationSeverity: String = "NONE"

    private val sessionTurns = mutableListOf<ReceptionistTurn>()

    init {
        callScriptRepository?.let { repo ->
            scope.launch(Dispatchers.IO) {
                repo.observeAllProfiles().collect { profiles ->
                    profiles.forEach { tpl ->
                        when (tpl.profileId.uppercase(Locale.ROOT)) {
                            CallScriptProfile.BUSINESS.id -> cachedBusinessScript = tpl
                            else -> cachedPersonalScript = tpl
                        }
                    }
                }
            }
        }
    }

    fun syncSettings(settings: NexorSettings) {
        currentSettings = settings
        _uiState.value = _uiState.value.copy(
            bridgeStatus = voipBridge.bridgeStatus.value,
            activeScriptProfile = settings.activeCallScriptProfile
        )
    }

    private fun resolveActiveScriptTemplateForNewCall(): CallScriptTemplate {
        val profile = if (currentSettings.activeCallScriptProfile.equals(CallScriptProfile.BUSINESS.id, ignoreCase = true)) {
            CallScriptProfile.BUSINESS
        } else {
            CallScriptProfile.PERSONAL
        }
        val cached = if (profile == CallScriptProfile.BUSINESS) cachedBusinessScript else cachedPersonalScript
        return cached ?: CallScriptRepository.defaultTemplate(profile, currentSettings.aiCallLanguage)
    }

    /**
     * Stage 1: Incoming Call Detection, SIP Policy Gate, & Voice Announcement to Boss.
     * Carrier SIM calls NEVER auto-answer regardless of policy.
     */
    fun onIncomingCallDetected(call: ManagedCallUiModel) {
        if (!call.isIncoming || call.isEmergency) return

        sessionTurns.clear()
        sessionStartMs = System.currentTimeMillis()
        lastEscalationCallId = null
        lastEscalationSeverity = "NONE"
        activeCallScriptSnapshot = resolveActiveScriptTemplateForNewCall()

        val callerKnown = call.callerName?.takeIf { it.isNotBlank() }
        val spokenName = callerKnown ?: "an unknown number"
        val spokenNumber = call.phoneNumber.ifBlank { "unknown number" }
        val transport = if (call.isVoipSession) CallTransportType.VOIP_SIP else CallTransportType.CELLULAR_SIM

        priorityEngine?.acquire(
            sourceId = "call_${call.callId}",
            tier = PriorityTier.ACTIVE_CALL_OR_BOSS_INTERRUPT,
            reason = "Incoming call from $spokenName"
        )

        // Part 9: SIP auto-answer policy applies strictly to SIP/VoIP calls ONLY (SIM stays permanently locked OFF)
        if (call.isVoipSession) {
            val policy = currentSettings.sipAnswerPolicy.uppercase(Locale.ROOT)
            val isApprovedCaller = isSipCallerApproved(callerKnown.orEmpty(), spokenNumber, currentSettings.sipApprovedCallers)
            val shouldAutoAi = when (policy) {
                "AUTO_ANSWER_APPROVED_SIP" -> isApprovedCaller
                "AUTO_ANSWER_UNKNOWN_SIP_AI" -> true
                else -> false
            }
            if (shouldAutoAi) {
                scope.launch(Dispatchers.IO) {
                    privacyAuditRepository?.logEvent(
                        "SIP_AUTO_ANSWER_AI",
                        "SIP call from ${callerKnown ?: spokenNumber} auto-handled by NEXOR AI ($policy)."
                    )
                }
                _uiState.value = ReceptionistUiState(
                    stage = ReceptionistStage.ANNOUNCING_TO_BOSS,
                    activeCallId = call.callId,
                    callerName = callerKnown ?: "Unknown Number",
                    callerNumber = spokenNumber,
                    callTransport = transport,
                    bossDecision = "NEXOR_HANDLE",
                    bridgeStatus = voipBridge.bridgeStatus.value,
                    activeScriptProfile = activeCallScriptSnapshot?.profileId ?: currentSettings.activeCallScriptProfile
                )
                onOwnerChooseNexorHandle(call.callId)
                return
            }
        }

        val announcement = "Hi Boss, incoming call from $spokenName. The number is $spokenNumber. Should I answer, or should I handle the call?"

        _uiState.value = ReceptionistUiState(
            stage = ReceptionistStage.ANNOUNCING_TO_BOSS,
            activeCallId = call.callId,
            callerName = callerKnown ?: "Unknown Number",
            callerNumber = spokenNumber,
            callTransport = transport,
            bossDecision = "UNSET",
            recordingConsentStatus = "NOT_ASKED",
            isAiSpeaking = currentSettings.receptionistVoiceAnnouncementEnabled,
            isAiListening = false,
            ownerPromptText = announcement,
            statusHeadline = "Incoming Call from ${callerKnown ?: spokenNumber}",
            statusDetail = announcement,
            bridgeStatus = voipBridge.bridgeStatus.value,
            activeScriptProfile = activeCallScriptSnapshot?.profileId ?: currentSettings.activeCallScriptProfile
        )

        if (currentSettings.receptionistVoiceAnnouncementEnabled) {
            speakTts(
                text = announcement,
                language = "en-IN",
                onStart = {
                    _uiState.value = _uiState.value.copy(
                        stage = ReceptionistStage.ANNOUNCING_TO_BOSS,
                        isAiSpeaking = true
                    )
                },
                onDone = {
                    val cur = _uiState.value
                    if (cur.activeCallId == call.callId && cur.bossDecision == "UNSET") {
                        _uiState.value = cur.copy(
                            stage = ReceptionistStage.AWAITING_OWNER_DECISION,
                            isAiSpeaking = false
                        )
                        voiceListenCallback?.invoke { ownerSpoken ->
                            handleOwnerVoiceDecision(ownerSpoken)
                        }
                    }
                }
            )
        } else {
            _uiState.value = _uiState.value.copy(
                stage = ReceptionistStage.AWAITING_OWNER_DECISION,
                isAiSpeaking = false
            )
        }
    }

    private fun isSipCallerApproved(callerName: String, phoneNumber: String, approvedSet: Set<String>): Boolean {
        if (approvedSet.isEmpty()) return false
        val nameLower = callerName.lowercase(Locale.ROOT).trim()
        val numLower = phoneNumber.lowercase(Locale.ROOT).trim()
        val digitsOnly = phoneNumber.filter { it.isDigit() }
        return approvedSet.any { entry ->
            (nameLower.isNotBlank() && (nameLower == entry || nameLower.contains(entry))) ||
                (numLower.isNotBlank() && (numLower == entry || numLower.contains(entry))) ||
                (digitsOnly.isNotBlank() && digitsOnly.endsWith(entry.filter { it.isDigit() }.ifBlank { "___none___" }))
        }
    }

    fun handleOwnerVoiceDecision(spokenText: String) {
        when (ReceptionistNoteExtractor.parseOwnerVoiceDecision(spokenText)) {
            OwnerVoiceDecision.ANSWER_MYSELF -> onOwnerChooseAnswerMyself(_uiState.value.activeCallId)
            OwnerVoiceDecision.NEXOR_HANDLE -> onOwnerChooseNexorHandle(_uiState.value.activeCallId)
            OwnerVoiceDecision.DECLINE -> onOwnerChooseDecline(_uiState.value.activeCallId)
            OwnerVoiceDecision.UNKNOWN -> Unit
        }
    }

    /**
     * Stage 2A: Owner chooses ANSWER MYSELF -> stop AI receptionist flow immediately, answer call.
     */
    fun onOwnerChooseAnswerMyself(callId: String? = _uiState.value.activeCallId): Boolean {
        val targetId = callId ?: callManager.uiState.value.primaryCall?.callId
        ttsProvider()?.stop()
        voipBridge.holdActiveSipCall(false)
        voipBridge.endCommunicationSession()
        callAiController.stopAi()

        val escalated = _uiState.value.emergencyEscalation?.copy(
            bossResponded = true,
            actionTaken = "ANSWER_MYSELF"
        )
        _uiState.value = _uiState.value.copy(
            stage = ReceptionistStage.OWNER_ANSWERING,
            bossDecision = "ANSWER_MYSELF",
            isAiSpeaking = false,
            isAiListening = false,
            isCallerOnHold = false,
            emergencyEscalation = escalated,
            statusHeadline = "Answered by Boss",
            statusDetail = "AI receptionist stopped cleanly. Normal call conversation active.",
            lastBossDecisionNote = "Boss chose Answer Myself"
        )
        return callManager.answerCall(targetId)
    }

    /**
     * Stage 2C: Owner chooses DECLINE -> reject call and report cleanly.
     */
    fun onOwnerChooseDecline(callId: String? = _uiState.value.activeCallId): Boolean {
        val targetId = callId ?: callManager.uiState.value.primaryCall?.callId
        val caller = _uiState.value.callerName.ifBlank { "the caller" }
        ttsProvider()?.stop()
        voipBridge.endCommunicationSession()
        callAiController.stopAi()

        val rejected = callManager.rejectCall(targetId)
        val report = "Call from $caller declined, Boss."
        _uiState.value = _uiState.value.copy(
            stage = ReceptionistStage.DECLINED,
            bossDecision = "DECLINED",
            isAiSpeaking = false,
            isAiListening = false,
            statusHeadline = "Call Declined",
            statusDetail = report,
            lastBossDecisionNote = report
        )
        callNotificationManager?.cancelCallNotification()
        speakTts(text = report, language = "en-IN")
        return rejected
    }

    /**
     * Stage 2B & Stage 3: Owner explicitly chooses NEXOR HANDLE THE CALL.
     * Answers call and starts AI receptionist session ONLY if emergency lock is clear and
     * two-way audio pipeline is genuinely supported (VoIP/SIP or privileged device audio).
     */
    fun onOwnerChooseNexorHandle(callId: String? = _uiState.value.activeCallId): Boolean {
        val targetId = callId ?: callManager.uiState.value.primaryCall?.callId
        val activeCall = callManager.uiState.value.calls.firstOrNull { it.callId == targetId }
            ?: callManager.uiState.value.primaryCall

        if (activeCall == null) {
            _uiState.value = _uiState.value.copy(
                stage = ReceptionistStage.IDLE,
                statusHeadline = "No Active Incoming Call",
                statusDetail = "Start a VoIP/SIP session or wait for an incoming call."
            )
            return false
        }

        if (activeCall.isEmergency) {
            val msg = "Emergency calls never permit AI receptionist handling, Boss."
            _uiState.value = _uiState.value.copy(
                stage = ReceptionistStage.SIM_BLOCKED,
                bossDecision = "ANSWER_MYSELF",
                statusHeadline = "Emergency Call Lock",
                statusDetail = msg,
                lastBossDecisionNote = msg
            )
            return false
        }

        val feasibility = feasibilityEvaluator.evaluate()
        val canHandleTwoWay = activeCall.isVoipSession || feasibility.canRunTwoWayAiCall()

        if (!canHandleTwoWay) {
            ttsProvider()?.stop()
            val blockedMsg = "Boss, Android blocks two-way AI voice capture/injection on standard carrier SIM calls (${feasibility.deviceLabel}). Tap Answer Myself for normal calling, or connect via VoIP/SIP mode for autonomous AI Receptionist handling."
            _uiState.value = _uiState.value.copy(
                stage = ReceptionistStage.SIM_BLOCKED,
                callTransport = CallTransportType.CELLULAR_SIM,
                bossDecision = "SIM_BLOCKED",
                isAiSpeaking = false,
                isAiListening = false,
                statusHeadline = "SIM Two-Way AI Blocked by Android",
                statusDetail = blockedMsg,
                lastBossDecisionNote = blockedMsg
            )
            speakTts(text = blockedMsg, language = "en-IN")
            return false
        }

        // Answer VoIP/SIP call & engage two-way communication audio bridge
        callManager.answerCall(activeCall.callId)
        voipBridge.beginCommunicationSession(useSpeakerphone = true)
        sessionStartMs = System.currentTimeMillis()
        sessionTurns.clear()

        val script = activeCallScriptSnapshot ?: resolveActiveScriptTemplateForNewCall().also {
            activeCallScriptSnapshot = it
        }
        val ownerName = currentSettings.receptionistOwnerName.ifBlank { "Nimai" }
        val renderedIntro = script.render(
            section = CallScriptSection.INTRO,
            ownerName = ownerName,
            callerName = activeCall.displayLabel,
            callerNumber = activeCall.phoneNumber
        )
        val introGreeting = if (renderedIntro.startsWith("Hello!", ignoreCase = true) ||
            renderedIntro.startsWith("Main ", ignoreCase = true) ||
            renderedIntro.startsWith("नमस्ते") ||
            renderedIntro.startsWith("मैं ") ||
            script.isCustomized
        ) {
            renderedIntro
        } else {
            "Hello! $renderedIntro"
        }
        val consentQuestion = "Before we continue, may I transcribe and summarize this call for $ownerName's private notes? Please say yes or no."

        sessionTurns.add(ReceptionistTurn(speaker = "NEXOR", text = introGreeting))
        sessionTurns.add(ReceptionistTurn(speaker = "NEXOR", text = consentQuestion))

        callAiController.transitionTo(CallAiState.SPEAKING, "Speaking NEXOR Receptionist introduction…")

        _uiState.value = _uiState.value.copy(
            stage = ReceptionistStage.ASKING_RECORDING_CONSENT,
            activeCallId = activeCall.callId,
            callerName = activeCall.displayLabel,
            callerNumber = activeCall.phoneNumber.ifBlank { "VoIP Caller" },
            callTransport = if (activeCall.isVoipSession) CallTransportType.VOIP_SIP else CallTransportType.CELLULAR_SIM,
            bossDecision = "NEXOR_HANDLE",
            recordingConsentStatus = "NOT_ASKED",
            isAiSpeaking = true,
            isAiListening = false,
            isCallerOnHold = false,
            activeScriptProfile = script.profileId,
            statusHeadline = "NEXOR Handling Call (${activeCall.displayLabel})",
            statusDetail = "$introGreeting\n$consentQuestion",
            liveTurns = sessionTurns.toList(),
            bridgeStatus = voipBridge.bridgeStatus.value
        )

        voipBridge.speakOverBridge(
            ttsManager = ttsProvider(),
            text = "$introGreeting $consentQuestion",
            languageCode = "en-IN",
            onStart = {
                _uiState.value = _uiState.value.copy(isAiSpeaking = true, isAiListening = false)
                callAiController.transitionTo(CallAiState.SPEAKING, "Greeting caller & asking consent…")
            },
            onDone = {
                if (_uiState.value.stage == ReceptionistStage.ASKING_RECORDING_CONSENT) {
                    _uiState.value = _uiState.value.copy(isAiSpeaking = false, isAiListening = true)
                    callAiController.transitionTo(CallAiState.LISTENING, "Listening for caller consent & purpose…")
                    voiceListenCallback?.invoke { callerReply ->
                        onCallerSpeechTurn(callerReply)
                    }
                }
            }
        )
        return true
    }

    /**
     * Stage 3 & Stage 4: Processes a caller speech utterance (either live STT or VoIP stream turn).
     * Handles Recording Consent response FIRST if status is NOT_ASKED, and never retains transcript if declined.
     */
    fun onCallerSpeechTurn(callerSpeech: String) {
        val clean = callerSpeech.trim()
        if (clean.isBlank()) return
        val cur = _uiState.value
        val ownerName = currentSettings.receptionistOwnerName.ifBlank { "Nimai" }

        // If awaiting consent, evaluate consent BEFORE recording or retaining transcript
        if (cur.stage == ReceptionistStage.ASKING_RECORDING_CONSENT) {
            val consent = ReceptionistNoteExtractor.parseRecordingConsent(clean)
            if (consent == ConsentDecision.DECLINED) {
                // Strictly discard any retained transcript turns if caller declines recording/transcription
                sessionTurns.clear()
                val ack = "Understood. I will not keep a recording or transcript of this call. Please go ahead and share how I can help $ownerName."
                callAiController.transitionTo(CallAiState.SPEAKING, "Consent declined — zero transcript retained")
                _uiState.value = _uiState.value.copy(
                    stage = ReceptionistStage.CONVERSING,
                    recordingConsentStatus = "DECLINED",
                    isAiSpeaking = true,
                    isAiListening = false,
                    statusDetail = ack,
                    liveTurns = emptyList()
                )
                voipBridge.speakOverBridge(
                    ttsManager = ttsProvider(),
                    text = ack,
                    onDone = {
                        val now = _uiState.value
                        if (now.stage == ReceptionistStage.CONVERSING) {
                            _uiState.value = now.copy(isAiSpeaking = false, isAiListening = true)
                            callAiController.transitionTo(CallAiState.LISTENING, "Listening (no transcript retained)…")
                            voiceListenCallback?.invoke { callerReply ->
                                onCallerSpeechTurn(callerReply)
                            }
                        }
                    }
                )
                return
            } else if (consent == ConsentDecision.GRANTED) {
                sessionTurns.add(ReceptionistTurn(speaker = "CALLER", text = clean))
                val ack = "Thank you for confirming. Please tell me how I can help $ownerName."
                sessionTurns.add(ReceptionistTurn(speaker = "NEXOR", text = ack))
                _uiState.value = _uiState.value.copy(
                    stage = ReceptionistStage.CONVERSING,
                    recordingConsentStatus = "GRANTED",
                    isAiSpeaking = true,
                    isAiListening = false,
                    statusDetail = ack,
                    liveTurns = sessionTurns.toList()
                )
                voipBridge.speakOverBridge(
                    ttsManager = ttsProvider(),
                    text = ack,
                    onDone = {
                        val now = _uiState.value
                        if (now.stage == ReceptionistStage.CONVERSING) {
                            _uiState.value = now.copy(isAiSpeaking = false, isAiListening = true)
                            callAiController.transitionTo(CallAiState.LISTENING, "Listening to caller…")
                            voiceListenCallback?.invoke { callerReply ->
                                onCallerSpeechTurn(callerReply)
                            }
                        }
                    }
                )
                return
            } else {
                // Caller jumped straight into their purpose without an explicit yes/no:
                // Treat transcript retention conservatively as DECLINED unless consent explicitly given later!
                _uiState.value = _uiState.value.copy(
                    stage = ReceptionistStage.CONVERSING,
                    recordingConsentStatus = "DECLINED"
                )
            }
        }

        // Normal Stage 4 turn: store turn in memory for summary extraction (persisted ONLY if consent GRANTED)
        val consentGranted = _uiState.value.recordingConsentStatus == "GRANTED"
        sessionTurns.add(ReceptionistTurn(speaker = "CALLER", text = clean))

        // Part 12: Continuous Live Emergency Detection without spamming alerts
        val emergencyCheck = ReceptionistNoteExtractor.classifyLiveEmergency(clean, sessionTurns.toList())
        val callIdKey = cur.activeCallId ?: cur.callerNumber
        if (emergencyCheck.isEmergency &&
            (lastEscalationCallId != callIdKey ||
                (emergencyCheck.severity == "CRITICAL" && lastEscalationSeverity != "CRITICAL"))
        ) {
            lastEscalationCallId = callIdKey
            lastEscalationSeverity = emergencyCheck.severity
            priorityEngine?.acquire(
                sourceId = "emergency_$callIdKey",
                tier = PriorityTier.EMERGENCY_CALL_ESCALATION,
                reason = emergencyCheck.reasonSummary
            )
            val alert = EmergencyEscalationAlert(
                active = true,
                severity = emergencyCheck.severity,
                reason = emergencyCheck.reasonSummary,
                callerName = cur.callerName,
                callerNumber = cur.callerNumber,
                triggeredAtMs = System.currentTimeMillis(),
                bossResponded = false
            )
            _uiState.value = _uiState.value.copy(emergencyEscalation = alert)
            callNotificationManager?.showReceptionistNoteNotification(
                callerName = cur.callerName,
                reason = "URGENT LIVE CALL: ${emergencyCheck.severity}",
                urgency = emergencyCheck.severity
            )
            scope.launch(Dispatchers.IO) {
                privacyAuditRepository?.logEvent(
                    "LIVE_CALL_EMERGENCY_ESCALATION",
                    "Escalated active call (${emergencyCheck.severity}) for Boss intervention."
                )
            }
        }

        callAiController.transitionTo(CallAiState.PROCESSING, "Understanding caller message…")
        _uiState.value = _uiState.value.copy(
            stage = ReceptionistStage.CONVERSING,
            isAiListening = false,
            isAiSpeaking = false,
            statusHeadline = "Processing Caller Message",
            liveTurns = if (consentGranted) sessionTurns.toList() else emptyList()
        )

        val scriptSnap = activeCallScriptSnapshot
        scope.launch(Dispatchers.Main) {
            val aiReply = ReceptionistNoteExtractor.generateAiReceptionistReply(
                callerText = clean,
                priorTurns = sessionTurns.toList(),
                ownerName = ownerName,
                settings = currentSettings,
                aiEngine = multiProviderAiEngine,
                scriptTemplate = scriptSnap,
                isEmergencyTurn = emergencyCheck.isEmergency
            )
            sessionTurns.add(ReceptionistTurn(speaker = "NEXOR", text = aiReply))

            val ttsLang = ReceptionistNoteExtractor.detectLanguageCode(clean, currentSettings.aiCallLanguage)
            callAiController.transitionTo(CallAiState.SPEAKING, "NEXOR replying to caller…")
            _uiState.value = _uiState.value.copy(
                stage = ReceptionistStage.CONVERSING,
                isAiSpeaking = true,
                isAiListening = false,
                statusHeadline = "NEXOR Speaking to ${cur.callerName}",
                statusDetail = aiReply,
                liveTurns = if (consentGranted) sessionTurns.toList() else emptyList()
            )

            voipBridge.speakOverBridge(
                ttsManager = ttsProvider(),
                text = aiReply,
                languageCode = ttsLang,
                onDone = {
                    val nowState = _uiState.value
                    if (nowState.stage == ReceptionistStage.CONVERSING && !nowState.isCallerOnHold) {
                        _uiState.value = nowState.copy(isAiSpeaking = false, isAiListening = true)
                        callAiController.transitionTo(CallAiState.LISTENING, "Listening to caller…")
                        voiceListenCallback?.invoke { callerReply ->
                            onCallerSpeechTurn(callerReply)
                        }
                    }
                }
            )
        }
    }

    /**
     * Part 12 Boss Live Intervention Controls during an active or escalated call.
     */
    fun onBossInterruptLetNexorContinue() {
        val alert = _uiState.value.emergencyEscalation?.copy(
            active = false,
            bossResponded = true,
            actionTaken = "LET_NEXOR_CONTINUE"
        )
        _uiState.value = _uiState.value.copy(
            emergencyEscalation = alert,
            lastBossDecisionNote = "Boss instructed NEXOR to continue handling the call."
        )
    }

    fun onBossHoldCaller(hold: Boolean) {
        val cur = _uiState.value
        val ownerName = currentSettings.receptionistOwnerName.ifBlank { "Nimai" }
        val script = activeCallScriptSnapshot ?: resolveActiveScriptTemplateForNewCall()
        val holdMsg = if (hold) {
            script.render(CallScriptSection.HOLD, ownerName, cur.callerName, cur.callerNumber)
        } else {
            "Thank you for holding. I'm back on the line with you."
        }
        voipBridge.holdActiveSipCall(hold)
        val alert = cur.emergencyEscalation?.copy(
            bossResponded = true,
            actionTaken = if (hold) "CALL_HOLD" else "CALL_RESUMED"
        )
        _uiState.value = cur.copy(
            isCallerOnHold = hold,
            emergencyEscalation = alert,
            statusHeadline = if (hold) "Caller On Hold (${cur.callerName})" else "Call Resumed (${cur.callerName})",
            statusDetail = holdMsg,
            lastBossDecisionNote = if (hold) "Boss placed caller on hold." else "Boss resumed caller audio."
        )
        voipBridge.speakOverBridge(ttsProvider(), holdMsg)
    }

    fun onBossTransferCall(target: String) {
        val cur = _uiState.value
        val cleanTarget = target.trim().ifBlank { currentSettings.receptionistOwnerName.ifBlank { "boss" } }
        val ownerName = currentSettings.receptionistOwnerName.ifBlank { "Nimai" }
        val script = activeCallScriptSnapshot ?: resolveActiveScriptTemplateForNewCall()
        val transferMsg = script.render(CallScriptSection.TRANSFER, ownerName, cur.callerName, cur.callerNumber)
        val (transferred, sipNote) = voipBridge.transferActiveSipCall(cleanTarget)
        val alert = cur.emergencyEscalation?.copy(
            active = false,
            bossResponded = true,
            actionTaken = "TRANSFER_CALL"
        )
        _uiState.value = cur.copy(
            emergencyEscalation = alert,
            statusHeadline = if (transferred) "Transferring Call -> $cleanTarget" else "Transfer Status",
            statusDetail = if (transferred) "$transferMsg ($sipNote)" else sipNote,
            lastBossDecisionNote = "Boss requested transfer to $cleanTarget ($sipNote)"
        )
        voipBridge.speakOverBridge(ttsProvider(), transferMsg)
    }

    fun onBossAskCallerWhatHappened() {
        val cur = _uiState.value
        val ownerName = currentSettings.receptionistOwnerName.ifBlank { "Nimai" }
        val promptCaller = "Please tell me briefly what happened and how urgent this is for $ownerName so I can relay it immediately."
        sessionTurns.add(ReceptionistTurn(speaker = "NEXOR", text = promptCaller))
        _uiState.value = cur.copy(
            isAiSpeaking = true,
            statusHeadline = "Asking Caller for Emergency Details",
            statusDetail = promptCaller,
            emergencyEscalation = cur.emergencyEscalation?.copy(
                bossResponded = true,
                actionTaken = "ASK_DETAILS"
            ),
            liveTurns = if (cur.recordingConsentStatus == "GRANTED") sessionTurns.toList() else emptyList(),
            lastBossDecisionNote = "Boss asked NEXOR to clarify what happened."
        )
        voipBridge.speakOverBridge(
            ttsManager = ttsProvider(),
            text = promptCaller,
            onDone = {
                val now = _uiState.value
                if (now.stage == ReceptionistStage.CONVERSING) {
                    _uiState.value = now.copy(isAiSpeaking = false, isAiListening = true)
                    voiceListenCallback?.invoke { reply -> onCallerSpeechTurn(reply) }
                }
            }
        )
    }

    /**
     * Stage 5 & Stage 6: Call Ends -> Save Structured Note -> Report Back to Boss via Voice.
     */
    fun endCallAndPrepareBossReport(endedRecord: EndedCallRecord? = null) {
        val cur = _uiState.value
        cur.activeCallId?.let { cid ->
            priorityEngine?.release("call_$cid")
            priorityEngine?.release("emergency_$cid")
        }
        voipBridge.holdActiveSipCall(false)
        voipBridge.endCommunicationSession()
        callAiController.onAllCallsEnded(endedRecord)

        // If owner answered personally or declined, just reset cleanly
        if (cur.bossDecision != "NEXOR_HANDLE") {
            if (cur.stage != ReceptionistStage.DECLINED && cur.stage != ReceptionistStage.SIM_BLOCKED) {
                _uiState.value = ReceptionistUiState(bridgeStatus = voipBridge.bridgeStatus.value)
            }
            return
        }

        val callId = endedRecord?.callId ?: cur.activeCallId ?: "voip_${System.currentTimeMillis()}"
        val callerName = endedRecord?.callerLabel?.ifBlank { cur.callerName } ?: cur.callerName.ifBlank { "Caller" }
        val callerNumber = endedRecord?.phoneNumber?.ifBlank { cur.callerNumber } ?: cur.callerNumber
        val durationSec = endedRecord?.durationSeconds?.takeIf { it > 0L }
            ?: ((System.currentTimeMillis() - sessionStartMs).coerceAtLeast(0L) / 1000L)

        _uiState.value = cur.copy(
            stage = ReceptionistStage.SAVING_NOTE,
            isAiSpeaking = false,
            isAiListening = false,
            statusHeadline = "Saving Structured Note…",
            statusDetail = "Encrypting caller summary and follow-up actions."
        )

        val capturedTurns = sessionTurns.toList()
        val consentStatus = cur.recordingConsentStatus

        scope.launch(Dispatchers.Main) {
            val structured = ReceptionistNoteExtractor.buildStructuredNote(
                callerName = callerName,
                phoneNumber = callerNumber,
                callDateMs = sessionStartMs.takeIf { it > 0L } ?: System.currentTimeMillis(),
                durationSeconds = durationSec,
                turns = capturedTurns,
                recordingConsentStatus = consentStatus,
                settings = currentSettings,
                aiEngine = multiProviderAiEngine
            )

            val savedId = callSummaryRepository.saveStructuredReceptionistNote(
                callId = callId,
                callTransport = cur.callTransport.name,
                callerLabel = structured.callerName,
                rawPhoneNumber = structured.phoneNumber,
                callDirection = "INCOMING",
                durationSeconds = structured.durationSeconds,
                aiAssisted = true,
                reasonForCalling = structured.reasonForCalling,
                summaryText = structured.conversationSummary,
                discussionPoints = structured.discussionPoints,
                callerRequests = structured.callerRequests,
                datesAndDeadlines = structured.datesAndDeadlines,
                commitmentsMade = structured.commitmentsMade,
                followUpActions = structured.followUpActions,
                urgency = structured.urgency,
                recordingConsentStatus = structured.recordingConsentStatus,
                transcriptText = structured.verbatimTranscript,
                bossDecision = "NEXOR_HANDLE",
                timestampMs = structured.callDateMs
            )

            privacyAuditRepository?.logEvent(
                "RECEPTIONIST_NOTE_SAVED",
                "Saved encrypted AI Receptionist note #$savedId (consent=${structured.recordingConsentStatus}, urgency=${structured.urgency})."
            )

            val reportPrompt = "Boss, your call with ${structured.callerName} is finished. ${structured.callerName} was calling regarding ${structured.reasonForCalling}. I've prepared your conversation note. Would you like me to read it?"

            callNotificationManager?.showReceptionistNoteNotification(
                callerName = structured.callerName,
                reason = structured.reasonForCalling,
                urgency = structured.urgency
            )

            _uiState.value = _uiState.value.copy(
                stage = ReceptionistStage.REPORTING_TO_BOSS,
                activeCallId = null,
                pendingReportRecordId = savedId,
                pendingReportSummary = structured,
                reportPromptText = reportPrompt,
                statusHeadline = "Report Ready for Boss",
                statusDetail = reportPrompt,
                bridgeStatus = voipBridge.bridgeStatus.value
            )

            speakTts(
                text = reportPrompt,
                language = "en-IN",
                onStart = {
                    _uiState.value = _uiState.value.copy(isAiSpeaking = true)
                },
                onDone = {
                    _uiState.value = _uiState.value.copy(isAiSpeaking = false)
                    if (_uiState.value.stage == ReceptionistStage.REPORTING_TO_BOSS) {
                        voiceListenCallback?.invoke { bossReply ->
                            handleBossReportVoiceReply(bossReply)
                        }
                    }
                }
            )
        }
    }

    fun handleBossReportVoiceReply(spokenReply: String) {
        when (ReceptionistNoteExtractor.parseYesNo(spokenReply)) {
            YesNoDecision.YES -> onBossReportDecision(readAloud = true)
            YesNoDecision.NO -> onBossReportDecision(readAloud = false)
            YesNoDecision.UNKNOWN -> Unit
        }
    }

    /**
     * Stage 6 YES/NO Handler:
     * YES -> Read complete structured note aloud using NEXOR TTS.
     * NO  -> Confirm saved quietly in encrypted Call Vault & Receptionist Dashboard.
     */
    fun onBossReportDecision(readAloud: Boolean) {
        val summary = _uiState.value.pendingReportSummary
        if (!readAloud || summary == null) {
            ttsProvider()?.stop()
            _uiState.value = _uiState.value.copy(
                stage = ReceptionistStage.COMPLETED,
                isAiSpeaking = false,
                statusHeadline = "Conversation Note Saved",
                statusDetail = "Saved safely in your encrypted Call History & Receptionist Dashboard, Boss."
            )
            return
        }

        val spokenNote = formatNoteForTts(summary)
        _uiState.value = _uiState.value.copy(
            stage = ReceptionistStage.READING_SUMMARY,
            isAiSpeaking = true,
            statusHeadline = "Reading Note for ${summary.callerName}",
            statusDetail = spokenNote
        )

        speakTts(
            text = spokenNote,
            language = "en-IN",
            onDone = {
                _uiState.value = _uiState.value.copy(
                    stage = ReceptionistStage.COMPLETED,
                    isAiSpeaking = false,
                    statusHeadline = "Finished Reading Note",
                    statusDetail = "Note stored safely in your encrypted Receptionist Dashboard."
                )
            }
        )
    }

    fun playSavedNoteAloud(record: CallSummaryEntity) {
        val text = buildString {
            append("Boss, call note for ${record.callerLabel}. ")
            if (record.reasonForCalling.isNotBlank()) {
                append("Reason for calling: ${record.reasonForCalling}. ")
            }
            if (record.summaryText.isNotBlank()) {
                append("${record.summaryText}. ")
            }
            if (record.datesAndDeadlines.isNotBlank() && record.datesAndDeadlines != "None mentioned") {
                append("Dates or deadlines: ${record.datesAndDeadlines}. ")
            }
            if (record.followUpActions.isNotBlank()) {
                append("Pending follow-up action: ${record.followUpActions}. ")
            }
            append("Urgency level: ${record.urgency}. Transcript consent status: ${record.recordingConsentStatus}.")
        }
        _uiState.value = _uiState.value.copy(
            isAiSpeaking = true,
            statusHeadline = "Playing Note: ${record.callerLabel}",
            statusDetail = text
        )
        speakTts(
            text = text,
            language = "en-IN",
            onDone = {
                _uiState.value = _uiState.value.copy(isAiSpeaking = false)
            }
        )
    }

    fun stopSpeakingNote() {
        ttsProvider()?.stop()
        _uiState.value = _uiState.value.copy(isAiSpeaking = false)
    }

    /**
     * Convenience test & VoIP bridge starter: starts a real self-managed Telecom / CallManager VoIP
     * incoming call carrying two-way audio so Boss can run the full 6-stage Receptionist flow.
     */
    fun launchVoipReceptionistIncomingSession(
        callerName: String,
        phoneNumber: String
    ): ManagedCallUiModel {
        val model = callManager.startSelfManagedVoipReceptionistCall(
            callerName = callerName,
            phoneNumber = phoneNumber,
            isIncoming = true
        )
        onIncomingCallDetected(model)
        return model
    }

    fun resetToIdle() {
        ttsProvider()?.stop()
        voipBridge.endCommunicationSession()
        sessionTurns.clear()
        _uiState.value = ReceptionistUiState(bridgeStatus = voipBridge.bridgeStatus.value)
    }

    private fun formatNoteForTts(note: StructuredReceptionistNote): String = buildString {
        append("Here is the note for your call with ${note.callerName}. ")
        append("Urgency: ${note.urgency}. ")
        append("Reason for calling: ${note.reasonForCalling}. ")
        append("Summary: ${note.conversationSummary}. ")
        if (note.datesAndDeadlines.isNotBlank() && note.datesAndDeadlines != "None mentioned") {
            append("Dates and deadlines mentioned: ${note.datesAndDeadlines}. ")
        }
        if (note.callerRequests.isNotBlank() && note.callerRequests != "None") {
            append("Requests: ${note.callerRequests}. ")
        }
        append("Follow-up actions: ${note.followUpActions}. ")
        append("Recording and transcript consent was ${note.recordingConsentStatus.lowercase(Locale.ROOT)}.")
    }

    private fun speakTts(
        text: String,
        language: String = "en-IN",
        onStart: (() -> Unit)? = null,
        onDone: (() -> Unit)? = null
    ) {
        val mgr = ttsProvider()
        if (mgr == null || !mgr.isInitialized) {
            Log.d(TAG, "TTS unavailable in current context; state transition continues cleanly")
            onStart?.invoke()
            onDone?.invoke()
            return
        }
        mgr.speak(
            text = text,
            speechRate = currentSettings.speechRate,
            speechPitch = currentSettings.speechPitch,
            languageCode = language,
            onStart = onStart,
            onDone = onDone
        )
    }
}
