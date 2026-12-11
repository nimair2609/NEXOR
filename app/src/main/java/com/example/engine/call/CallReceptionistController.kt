package com.example.engine.call

import android.content.Context
import android.util.Log
import com.example.data.local.entity.CallSummaryEntity
import com.example.data.repository.CallSummaryRepository
import com.example.data.repository.NexorSettings
import com.example.data.repository.PrivacyAuditRepository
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
    val bridgeStatus: VoipBridgeStatus = VoipBridgeStatus()
)

/**
 * Core End-to-End Personal AI Call Receptionist Controller integrated into NEXOR.
 *
 * Implements Nimai's 6-stage workflow inside the existing Telecom + AI + Room Vault architecture:
 * 1. Incoming Call Detection -> contacts lookup -> voice prompt to Boss
 * 2. Explicit Owner Decision -> Answer Myself / NEXOR Handle / Decline (never auto-AI)
 * 3. AI Introduction ("Hello! This is NEXOR, the AI assistant of Nimai...") + Recording Consent Gate
 * 4. Multi-Turn Two-Way VoIP Conversation + Non-Fabricating Entity Extraction (EN / HI / Hinglish)
 * 5. Call End -> Structured Note Encrypted Persistence linked to Call History
 * 6. Report Back to Boss ("Boss, your call with [Name] is finished... Would you like me to read it?")
 *
 * Platform Honesty Guarantee:
 * - Standard carrier SIM calls cannot run third-party two-way downlink/uplink audio on stock Android.
 *   Choosing "NEXOR Handle" on a carrier SIM call truthfully transitions to SIM_BLOCKED with clear guidance,
 *   never faking voice injection or fabricated notes.
 * - VoIP / SIP self-managed calls execute the full two-way audio bridge cleanly.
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
    private val voiceListenCallback: ((onResult: (String) -> Unit) -> Unit)? = null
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

    private val sessionTurns = mutableListOf<ReceptionistTurn>()

    fun syncSettings(settings: NexorSettings) {
        currentSettings = settings
        _uiState.value = _uiState.value.copy(bridgeStatus = voipBridge.bridgeStatus.value)
    }

    /**
     * Stage 1: Incoming Call Detection & Voice Announcement to Boss.
     * Never automatically answers or engages AI handling without explicit Owner consent.
     */
    fun onIncomingCallDetected(call: ManagedCallUiModel) {
        if (!call.isIncoming || call.isEmergency) return

        sessionTurns.clear()
        sessionStartMs = System.currentTimeMillis()
        val callerKnown = call.callerName?.takeIf { it.isNotBlank() }
        val spokenName = callerKnown ?: "an unknown number"
        val spokenNumber = call.phoneNumber.ifBlank { "unknown number" }

        val announcement = "Hi Boss, incoming call from $spokenName. The number is $spokenNumber. Should I answer, or should I handle the call?"
        val transport = if (call.isVoipSession) CallTransportType.VOIP_SIP else CallTransportType.CELLULAR_SIM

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
            bridgeStatus = voipBridge.bridgeStatus.value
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
        voipBridge.endCommunicationSession()
        callAiController.stopAi()

        _uiState.value = _uiState.value.copy(
            stage = ReceptionistStage.OWNER_ANSWERING,
            bossDecision = "ANSWER_MYSELF",
            isAiSpeaking = false,
            isAiListening = false,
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

        val ownerName = currentSettings.receptionistOwnerName.ifBlank { "Nimai" }
        val introGreeting = "Hello! This is NEXOR, the AI assistant of $ownerName. Boss is busy right now, so I'm handling the call. How can I help you?"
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

        callAiController.transitionTo(CallAiState.PROCESSING, "Understanding caller message…")
        _uiState.value = _uiState.value.copy(
            stage = ReceptionistStage.CONVERSING,
            isAiListening = false,
            isAiSpeaking = false,
            statusHeadline = "Processing Caller Message",
            liveTurns = if (consentGranted) sessionTurns.toList() else emptyList()
        )

        scope.launch(Dispatchers.Main) {
            val aiReply = ReceptionistNoteExtractor.generateAiReceptionistReply(
                callerText = clean,
                priorTurns = sessionTurns.toList(),
                ownerName = ownerName,
                settings = currentSettings,
                aiEngine = multiProviderAiEngine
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
                    if (nowState.stage == ReceptionistStage.CONVERSING) {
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
     * Stage 5 & Stage 6: Call Ends -> Save Structured Note -> Report Back to Boss via Voice.
     */
    fun endCallAndPrepareBossReport(endedRecord: EndedCallRecord? = null) {
        val cur = _uiState.value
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
