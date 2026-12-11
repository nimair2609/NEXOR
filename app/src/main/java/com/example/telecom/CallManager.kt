package com.example.telecom

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.os.OutcomeReceiver
import android.os.SystemClock
import android.provider.ContactsContract
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.CallEndpoint
import android.telecom.DisconnectCause
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telecom.VideoProfile
import android.telephony.PhoneNumberUtils
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID

enum class NexorCallState {
    IDLE,
    RINGING,
    DIALING,
    CONNECTING,
    ACTIVE,
    HOLDING,
    DISCONNECTING,
    DISCONNECTED,
    SELECT_PHONE_ACCOUNT;

    companion object {
        fun fromTelecomState(state: Int): NexorCallState = when (state) {
            Call.STATE_RINGING -> RINGING
            Call.STATE_DIALING, Call.STATE_PULLING_CALL -> DIALING
            Call.STATE_CONNECTING, Call.STATE_NEW -> CONNECTING
            Call.STATE_ACTIVE -> ACTIVE
            Call.STATE_HOLDING -> HOLDING
            Call.STATE_DISCONNECTING -> DISCONNECTING
            Call.STATE_DISCONNECTED -> DISCONNECTED
            Call.STATE_SELECT_PHONE_ACCOUNT -> SELECT_PHONE_ACCOUNT
            else -> IDLE
        }
    }
}

enum class CallAudioRoute {
    EARPIECE,
    SPEAKER,
    BLUETOOTH,
    WIRED_HEADSET
}

data class ManagedCallUiModel(
    val callId: String,
    val callerName: String?,
    val phoneNumber: String,
    val displayLabel: String,
    val contactPhotoUri: String?,
    val state: NexorCallState,
    val isIncoming: Boolean,
    val isEmergency: Boolean,
    val connectedAtElapsedMs: Long?,
    val durationSeconds: Long = 0L,
    val canHold: Boolean = false,
    val canSeparate: Boolean = false,
    val disconnectCauseLabel: String? = null,
    val simLabel: String? = null,
    val isVoipSession: Boolean = false,
    val callTransportLabel: String = "SIM"
)

data class TelecomUiState(
    val calls: List<ManagedCallUiModel> = emptyList(),
    val primaryCall: ManagedCallUiModel? = null,
    val secondaryCall: ManagedCallUiModel? = null,
    val isMuted: Boolean = false,
    val currentAudioRoute: CallAudioRoute = CallAudioRoute.EARPIECE,
    val supportedAudioRoutes: Set<CallAudioRoute> = setOf(CallAudioRoute.EARPIECE, CallAudioRoute.SPEAKER),
    val bluetoothEndpointNames: List<String> = emptyList(),
    val lastEndedSummaryCandidate: EndedCallRecord? = null,
    val lastError: String? = null
)

data class EndedCallRecord(
    val callId: String,
    val callerLabel: String,
    val phoneNumber: String,
    val isIncoming: Boolean,
    val isEmergency: Boolean,
    val durationSeconds: Long,
    val disconnectCauseLabel: String?,
    val endedAtTimestampMs: Long = System.currentTimeMillis(),
    val isVoipSession: Boolean = false,
    val callTransportLabel: String = "SIM"
)

/**
 * Abstraction over Android InCallService call/audio control for clean separation and unit testing.
 */
interface CallSessionDelegate {
    fun answer()
    fun reject(reason: String? = null)
    fun disconnect()
    fun hold()
    fun unhold()
    fun playDtmfTone(digit: Char)
    fun stopDtmfTone()
}

interface ServiceAudioControlDelegate {
    fun setMuted(muted: Boolean)
    fun switchAudioRoute(route: CallAudioRoute)
}

/**
 * Central Android Telecom call state & control coordinator for NEXOR.
 *
 * Guarantees:
 * - Supports incoming, outgoing, ongoing, holding, disconnecting, disconnected, and multi-call states.
 * - Isolates failures so AI or UI glitches never block normal Telecom call answering, muting, or hangup.
 * - Flags emergency calls cleanly and blocks AI from interfering with emergency calls.
 */
class CallManager(
    private val context: Context,
    private val scope: CoroutineScope,
    private val elapsedRealtimeProvider: () -> Long = { SystemClock.elapsedRealtime() },
    private val onAllCallsEndedCallback: ((EndedCallRecord) -> Unit)? = null
) {
    private val tag = "NexorCallManager"

    private data class InternalCallEntry(
        val callId: String,
        val delegate: CallSessionDelegate,
        val androidCall: Call?,
        var model: ManagedCallUiModel,
        val createdOrder: Long
    )

    private val lock = Any()
    private val activeEntries = linkedMapOf<String, InternalCallEntry>()
    private val androidCallIdMap = mutableMapOf<Call, String>()
    private var entrySequence = 0L

    @Volatile
    private var serviceAudioDelegate: ServiceAudioControlDelegate? = null

    @Volatile
    private var availableEndpointsApi34: List<CallEndpoint> = emptyList()

    private val _uiState = MutableStateFlow(TelecomUiState())
    val uiState: StateFlow<TelecomUiState> = _uiState.asStateFlow()

    private var durationTickerJob: Job? = null

    fun attachServiceAudioDelegate(delegate: ServiceAudioControlDelegate?) {
        serviceAudioDelegate = delegate
    }

    fun registerAndroidCall(call: Call): String {
        val existingId = synchronized(lock) { androidCallIdMap[call] }
        if (existingId != null) return existingId

        val callId = "call_${UUID.randomUUID().toString().take(12)}"
        val model = buildModelFromAndroidCall(callId, call, previousModel = null)
        val delegate = object : CallSessionDelegate {
            override fun answer() {
                call.answer(VideoProfile.STATE_AUDIO_ONLY)
            }

            override fun reject(reason: String?) {
                call.reject(false, reason)
            }

            override fun disconnect() {
                call.disconnect()
            }

            override fun hold() {
                call.hold()
            }

            override fun unhold() {
                call.unhold()
            }

            override fun playDtmfTone(digit: Char) {
                call.playDtmfTone(digit)
            }

            override fun stopDtmfTone() {
                call.stopDtmfTone()
            }
        }

        synchronized(lock) {
            androidCallIdMap[call] = callId
            activeEntries[callId] = InternalCallEntry(
                callId = callId,
                delegate = delegate,
                androidCall = call,
                model = model,
                createdOrder = ++entrySequence
            )
        }
        startDurationTickerIfNeeded()
        publishState()
        return callId
    }

    fun updateAndroidCall(call: Call) {
        val callId = synchronized(lock) { androidCallIdMap[call] } ?: return
        synchronized(lock) {
            val entry = activeEntries[callId] ?: return
            entry.model = buildModelFromAndroidCall(callId, call, previousModel = entry.model)
        }
        startDurationTickerIfNeeded()
        publishState()
    }

    fun unregisterAndroidCall(call: Call): EndedCallRecord? {
        val callId = synchronized(lock) { androidCallIdMap.remove(call) } ?: return null
        return unregisterCallById(callId)
    }

    /**
     * Test-friendly & synthetic call registration helper used by unit tests and session adapters.
     */
    fun registerManagedCall(
        callId: String,
        delegate: CallSessionDelegate,
        initialModel: ManagedCallUiModel
    ) {
        synchronized(lock) {
            activeEntries[callId] = InternalCallEntry(
                callId = callId,
                delegate = delegate,
                androidCall = null,
                model = initialModel,
                createdOrder = ++entrySequence
            )
        }
        startDurationTickerIfNeeded()
        publishState()
    }

    /**
     * Registers a local or SIP-bridged self-managed VoIP incoming call that carries app-owned
     * two-way audio for the NEXOR AI Call Receptionist pipeline.
     */
    fun startSelfManagedVoipReceptionistCall(
        callerName: String?,
        phoneNumber: String,
        isIncoming: Boolean = true
    ): ManagedCallUiModel {
        val callId = "voip_${UUID.randomUUID().toString().take(10)}"
        val resolvedName = callerName?.takeIf { it.isNotBlank() }
        val resolvedNumber = phoneNumber.trim()
        val display = resolvedName ?: resolvedNumber.ifBlank { "Unknown VoIP Caller" }

        val delegate = object : CallSessionDelegate {
            override fun answer() {
                updateManagedCallState(callId, NexorCallState.ACTIVE)
            }

            override fun reject(reason: String?) {
                updateManagedCallState(callId, NexorCallState.DISCONNECTED, reason ?: "Declined")
                unregisterCallById(callId)
            }

            override fun disconnect() {
                updateManagedCallState(callId, NexorCallState.DISCONNECTED, "Ended")
                unregisterCallById(callId)
            }

            override fun hold() {
                updateManagedCallState(callId, NexorCallState.HOLDING)
            }

            override fun unhold() {
                updateManagedCallState(callId, NexorCallState.ACTIVE)
            }

            override fun playDtmfTone(digit: Char) {}
            override fun stopDtmfTone() {}
        }

        val model = ManagedCallUiModel(
            callId = callId,
            callerName = resolvedName,
            phoneNumber = resolvedNumber,
            displayLabel = display,
            contactPhotoUri = null,
            state = if (isIncoming) NexorCallState.RINGING else NexorCallState.ACTIVE,
            isIncoming = isIncoming,
            isEmergency = false,
            connectedAtElapsedMs = if (isIncoming) null else elapsedRealtimeProvider(),
            canHold = true,
            simLabel = "VoIP/SIP",
            isVoipSession = true,
            callTransportLabel = "VOIP_SIP"
        )
        registerManagedCall(callId, delegate, model)
        return model
    }

    fun updateManagedCallState(
        callId: String,
        newState: NexorCallState,
        disconnectCauseLabel: String? = null
    ) {
        synchronized(lock) {
            val entry = activeEntries[callId] ?: return
            val nowElapsed = elapsedRealtimeProvider()
            val connectedAt = when {
                entry.model.connectedAtElapsedMs != null -> entry.model.connectedAtElapsedMs
                newState == NexorCallState.ACTIVE -> nowElapsed
                else -> null
            }
            val computedDuration = if (connectedAt != null) {
                ((nowElapsed - connectedAt).coerceAtLeast(0L)) / 1000L
            } else {
                entry.model.durationSeconds
            }
            entry.model = entry.model.copy(
                state = newState,
                connectedAtElapsedMs = connectedAt,
                durationSeconds = computedDuration,
                disconnectCauseLabel = disconnectCauseLabel ?: entry.model.disconnectCauseLabel
            )
        }
        startDurationTickerIfNeeded()
        publishState()
    }

    fun unregisterCallById(callId: String): EndedCallRecord? {
        var endedRecord: EndedCallRecord? = null
        var noCallsRemaining = false
        synchronized(lock) {
            val removed = activeEntries.remove(callId) ?: return null
            val m = removed.model
            val finalDuration = if (m.connectedAtElapsedMs != null) {
                ((elapsedRealtimeProvider() - m.connectedAtElapsedMs).coerceAtLeast(0L)) / 1000L
            } else {
                m.durationSeconds
            }
            endedRecord = EndedCallRecord(
                callId = m.callId,
                callerLabel = m.displayLabel,
                phoneNumber = m.phoneNumber,
                isIncoming = m.isIncoming,
                isEmergency = m.isEmergency,
                durationSeconds = finalDuration,
                disconnectCauseLabel = m.disconnectCauseLabel,
                isVoipSession = m.isVoipSession,
                callTransportLabel = m.callTransportLabel
            )
            noCallsRemaining = activeEntries.isEmpty()
        }

        if (noCallsRemaining) {
            durationTickerJob?.cancel()
            durationTickerJob = null
        }
        publishState(endedRecord)
        if (noCallsRemaining && endedRecord != null) {
            onAllCallsEndedCallback?.invoke(endedRecord!!)
        }
        return endedRecord
    }

    fun updateLegacyAudioState(audioState: CallAudioState?) {
        if (audioState == null) return
        val supported = mutableSetOf<CallAudioRoute>()
        val mask = audioState.supportedRouteMask
        if ((mask and CallAudioState.ROUTE_EARPIECE) != 0) supported.add(CallAudioRoute.EARPIECE)
        if ((mask and CallAudioState.ROUTE_SPEAKER) != 0) supported.add(CallAudioRoute.SPEAKER)
        if ((mask and CallAudioState.ROUTE_BLUETOOTH) != 0) supported.add(CallAudioRoute.BLUETOOTH)
        if ((mask and CallAudioState.ROUTE_WIRED_HEADSET) != 0) supported.add(CallAudioRoute.WIRED_HEADSET)
        if (supported.isEmpty()) {
            supported.add(CallAudioRoute.EARPIECE)
            supported.add(CallAudioRoute.SPEAKER)
        }

        val current = when (audioState.route) {
            CallAudioState.ROUTE_SPEAKER -> CallAudioRoute.SPEAKER
            CallAudioState.ROUTE_BLUETOOTH -> CallAudioRoute.BLUETOOTH
            CallAudioState.ROUTE_WIRED_HEADSET -> CallAudioRoute.WIRED_HEADSET
            else -> CallAudioRoute.EARPIECE
        }

        val btNames = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                audioState.supportedBluetoothDevices.mapNotNull { dev ->
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
                    ) {
                        "Bluetooth Audio"
                    } else {
                        dev.name?.takeIf { it.isNotBlank() } ?: "Bluetooth Audio"
                    }
                }.distinct()
            } catch (_: SecurityException) {
                if (supported.contains(CallAudioRoute.BLUETOOTH)) listOf("Bluetooth Audio") else emptyList()
            }
        } else {
            emptyList()
        }

        _uiState.value = _uiState.value.copy(
            isMuted = audioState.isMuted,
            currentAudioRoute = current,
            supportedAudioRoutes = supported,
            bluetoothEndpointNames = btNames
        )
    }

    @SuppressLint("NewApi")
    fun updateCallEndpointApi34(endpoint: CallEndpoint) {
        val mapped = mapEndpointType(endpoint.endpointType)
        _uiState.value = _uiState.value.copy(currentAudioRoute = mapped)
    }

    @SuppressLint("NewApi")
    fun updateAvailableEndpointsApi34(endpoints: List<CallEndpoint>) {
        availableEndpointsApi34 = endpoints
        val routes = endpoints.map { mapEndpointType(it.endpointType) }.toSet()
            .ifEmpty { setOf(CallAudioRoute.EARPIECE, CallAudioRoute.SPEAKER) }
        val btNames = endpoints
            .filter { it.endpointType == CallEndpoint.TYPE_BLUETOOTH }
            .mapNotNull { it.endpointName?.toString()?.takeIf { name -> name.isNotBlank() } }
            .distinct()
        _uiState.value = _uiState.value.copy(
            supportedAudioRoutes = routes,
            bluetoothEndpointNames = btNames
        )
    }

    fun findEndpointForRouteApi34(route: CallAudioRoute): CallEndpoint? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return null
        val targetType = when (route) {
            CallAudioRoute.EARPIECE -> CallEndpoint.TYPE_EARPIECE
            CallAudioRoute.SPEAKER -> CallEndpoint.TYPE_SPEAKER
            CallAudioRoute.BLUETOOTH -> CallEndpoint.TYPE_BLUETOOTH
            CallAudioRoute.WIRED_HEADSET -> CallEndpoint.TYPE_WIRED_HEADSET
        }
        return availableEndpointsApi34.firstOrNull { it.endpointType == targetType }
    }

    @SuppressLint("NewApi")
    private fun mapEndpointType(type: Int): CallAudioRoute = when (type) {
        CallEndpoint.TYPE_SPEAKER -> CallAudioRoute.SPEAKER
        CallEndpoint.TYPE_BLUETOOTH -> CallAudioRoute.BLUETOOTH
        CallEndpoint.TYPE_WIRED_HEADSET -> CallAudioRoute.WIRED_HEADSET
        else -> CallAudioRoute.EARPIECE
    }

    fun updateMuteStateOnly(isMuted: Boolean) {
        _uiState.value = _uiState.value.copy(isMuted = isMuted)
    }

    fun answerCall(callId: String? = _uiState.value.primaryCall?.callId): Boolean {
        val entry = findEntry(callId) ?: return false
        return try {
            entry.delegate.answer()
            true
        } catch (e: Exception) {
            Log.e(tag, "answerCall failed", e)
            recordError("Failed to answer call: ${e.localizedMessage}")
            false
        }
    }

    fun rejectCall(callId: String? = _uiState.value.primaryCall?.callId): Boolean {
        val entry = findEntry(callId) ?: return false
        return try {
            entry.delegate.reject(null)
            true
        } catch (e: Exception) {
            Log.e(tag, "rejectCall failed", e)
            recordError("Failed to reject call: ${e.localizedMessage}")
            false
        }
    }

    fun rejectWithMessage(
        callId: String? = _uiState.value.primaryCall?.callId,
        message: String
    ): Boolean {
        val cleanMessage = message.trim()
        if (cleanMessage.isBlank()) return rejectCall(callId)
        val entry = findEntry(callId) ?: return false
        return try {
            val androidCall = entry.androidCall
            if (androidCall != null) {
                androidCall.reject(true, cleanMessage)
            } else {
                entry.delegate.reject(cleanMessage)
            }
            true
        } catch (e: Exception) {
            Log.e(tag, "rejectWithMessage failed", e)
            recordError("Failed to decline with message: ${e.localizedMessage}")
            false
        }
    }

    fun disconnectCall(callId: String? = _uiState.value.primaryCall?.callId): Boolean {
        val entry = findEntry(callId) ?: return false
        return try {
            entry.delegate.disconnect()
            true
        } catch (e: Exception) {
            Log.e(tag, "disconnectCall failed", e)
            recordError("Failed to end call: ${e.localizedMessage}")
            false
        }
    }

    fun toggleHold(callId: String? = _uiState.value.primaryCall?.callId): Boolean {
        val entry = findEntry(callId) ?: return false
        return try {
            if (entry.model.state == NexorCallState.HOLDING) {
                entry.delegate.unhold()
            } else {
                entry.delegate.hold()
            }
            true
        } catch (e: Exception) {
            Log.e(tag, "toggleHold failed", e)
            recordError("Hold toggle failed: ${e.localizedMessage}")
            false
        }
    }

    fun swapCalls(): Boolean {
        val snapshot = synchronized(lock) { activeEntries.values.toList() }
        if (snapshot.size < 2) return false
        val activeCall = snapshot.firstOrNull { it.model.state == NexorCallState.ACTIVE }
        val heldCall = snapshot.firstOrNull { it.model.state == NexorCallState.HOLDING }
        return try {
            activeCall?.delegate?.hold()
            heldCall?.delegate?.unhold()
            true
        } catch (e: Exception) {
            Log.e(tag, "swapCalls failed", e)
            recordError("Could not swap calls: ${e.localizedMessage}")
            false
        }
    }

    fun toggleMute(): Boolean {
        val next = !_uiState.value.isMuted
        return setMuted(next)
    }

    fun setMuted(muted: Boolean): Boolean {
        return try {
            serviceAudioDelegate?.setMuted(muted)
            _uiState.value = _uiState.value.copy(isMuted = muted)
            true
        } catch (e: Exception) {
            Log.e(tag, "setMuted failed", e)
            false
        }
    }

    fun switchAudioRoute(route: CallAudioRoute): Boolean {
        return try {
            serviceAudioDelegate?.switchAudioRoute(route)
            _uiState.value = _uiState.value.copy(currentAudioRoute = route)
            true
        } catch (e: Exception) {
            Log.e(tag, "switchAudioRoute failed", e)
            false
        }
    }

    fun playDtmf(digit: Char, callId: String? = _uiState.value.primaryCall?.callId) {
        val entry = findEntry(callId) ?: return
        try {
            entry.delegate.playDtmfTone(digit)
        } catch (e: Exception) {
            Log.w(tag, "playDtmf failed: ${e.message}")
        }
    }

    fun stopDtmf(callId: String? = _uiState.value.primaryCall?.callId) {
        val entry = findEntry(callId) ?: return
        try {
            entry.delegate.stopDtmfTone()
        } catch (e: Exception) {
            Log.w(tag, "stopDtmf failed: ${e.message}")
        }
    }

    /**
     * Places an outgoing call using TelecomManager.placeCall when NEXOR is Default Dialer,
     * which Android docs mandate so emergency calls route safely through the platform stack.
     */
    @JvmOverloads
    fun placeOutgoingCall(
        rawNumber: String,
        accountHandle: PhoneAccountHandle? = null
    ): Pair<Boolean, String> {
        val clean = rawNumber.trim()
        if (clean.isBlank()) return Pair(false, "Please enter a phone number.")
        val uri = Uri.fromParts("tel", clean, null)
        val telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            ?: return Pair(false, "Telecom service unavailable.")

        val hasCallPhone = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CALL_PHONE
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasCallPhone) {
            return try {
                val dialIntent = android.content.Intent(android.content.Intent.ACTION_DIAL, uri).apply {
                    addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(dialIntent)
                Pair(true, "Opened dialer for $clean (grant Phone permission for one-tap calling).")
            } catch (e: Exception) {
                Pair(false, "Could not launch dialer: ${e.localizedMessage}")
            }
        }

        return try {
            val extras = android.os.Bundle().apply {
                if (accountHandle != null) {
                    putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, accountHandle)
                }
            }
            telecomManager.placeCall(uri, extras)
            Pair(true, "Placing call to $clean.")
        } catch (se: SecurityException) {
            Pair(false, "Missing CALL_PHONE permission: ${se.localizedMessage}")
        } catch (e: Exception) {
            Pair(false, "Failed to place call: ${e.localizedMessage}")
        }
    }

    fun clearLastEndedRecord() {
        _uiState.value = _uiState.value.copy(lastEndedSummaryCandidate = null)
    }

    fun resetAll() {
        synchronized(lock) {
            activeEntries.clear()
            androidCallIdMap.clear()
        }
        durationTickerJob?.cancel()
        durationTickerJob = null
        _uiState.value = TelecomUiState()
    }

    private fun findEntry(callId: String?): InternalCallEntry? = synchronized(lock) {
        when {
            callId != null -> activeEntries[callId]
            else -> activeEntries.values.firstOrNull()
        }
    }

    private fun buildModelFromAndroidCall(
        callId: String,
        call: Call,
        previousModel: ManagedCallUiModel?
    ): ManagedCallUiModel {
        val details = call.details
        val state = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            NexorCallState.fromTelecomState(details.state)
        } else {
            @Suppress("DEPRECATION")
            NexorCallState.fromTelecomState(call.state)
        }

        val handleUri = details?.handle
        val phoneNumber = handleUri?.schemeSpecificPart?.trim().orEmpty()
        val contactLookup = if (phoneNumber.isNotBlank()) lookupContactByNumber(phoneNumber) else null

        val sdkDisplayName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            details?.contactDisplayName?.takeIf { it.isNotBlank() }
        } else {
            null
        }
        val callerDisplayName = details?.callerDisplayName?.takeIf { it.isNotBlank() }
            ?: sdkDisplayName
            ?: contactLookup?.first
            ?: previousModel?.callerName

        val sdkPhotoUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            details?.contactPhotoUri?.toString()
        } else {
            null
        }
        val contactPhoto = sdkPhotoUri
            ?: contactLookup?.second
            ?: previousModel?.contactPhotoUri

        val displayLabel = callerDisplayName
            ?: phoneNumber.ifBlank { "Private / Unknown Number" }

        val isIncoming = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            details?.callDirection == Call.Details.DIRECTION_INCOMING
        } else {
            previousModel?.isIncoming ?: (state == NexorCallState.RINGING)
        }

        val isEmergencyNumber = try {
            val isCallbackMode = details?.hasProperty(Call.Details.PROPERTY_EMERGENCY_CALLBACK_MODE) == true
            val emergencyNum = phoneNumber.isNotBlank() && PhoneNumberUtils.isEmergencyNumber(phoneNumber)
            isCallbackMode || emergencyNum
        } catch (_: Exception) {
            false
        }

        val nowElapsed = elapsedRealtimeProvider()
        val connectedAt = when {
            previousModel?.connectedAtElapsedMs != null -> previousModel.connectedAtElapsedMs
            state == NexorCallState.ACTIVE -> nowElapsed
            else -> null
        }

        val capabilities = details?.callCapabilities ?: 0
        val canHold = (capabilities and Call.Details.CAPABILITY_SUPPORT_HOLD) != 0 ||
            (capabilities and Call.Details.CAPABILITY_HOLD) != 0
        val canSeparate = (capabilities and Call.Details.CAPABILITY_SEPARATE_FROM_CONFERENCE) != 0

        val causeLabel = details?.disconnectCause?.let { cause ->
            when (cause.code) {
                DisconnectCause.LOCAL -> "Ended by you"
                DisconnectCause.REMOTE -> "Ended by caller"
                DisconnectCause.MISSED -> "Missed call"
                DisconnectCause.REJECTED -> "Declined"
                DisconnectCause.BUSY -> "Line busy"
                DisconnectCause.ERROR -> cause.label?.toString() ?: "Call failed"
                else -> cause.label?.toString()
            }
        }

        val durationSeconds = if (connectedAt != null) {
            ((nowElapsed - connectedAt).coerceAtLeast(0L)) / 1000L
        } else {
            0L
        }

        val isSelfManagedVoip = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            details?.hasProperty(Call.Details.PROPERTY_SELF_MANAGED) == true ||
                handleUri?.scheme.equals("sip", ignoreCase = true)
        } else {
            handleUri?.scheme.equals("sip", ignoreCase = true)
        }
        val simLabel = if (isSelfManagedVoip) {
            "VoIP/SIP"
        } else {
            resolveSimLabel(details?.accountHandle, previousModel?.simLabel)
        }

        return ManagedCallUiModel(
            callId = callId,
            callerName = callerDisplayName,
            phoneNumber = phoneNumber,
            displayLabel = displayLabel,
            contactPhotoUri = contactPhoto,
            state = state,
            isIncoming = isIncoming,
            isEmergency = isEmergencyNumber,
            connectedAtElapsedMs = connectedAt,
            durationSeconds = durationSeconds,
            canHold = canHold,
            canSeparate = canSeparate,
            disconnectCauseLabel = causeLabel,
            simLabel = simLabel,
            isVoipSession = isSelfManagedVoip || previousModel?.isVoipSession == true,
            callTransportLabel = if (isSelfManagedVoip) "VOIP_SIP" else "SIM"
        )
    }

    private fun resolveSimLabel(handle: PhoneAccountHandle?, fallback: String?): String? {
        if (handle == null) return fallback
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {
            return fallback ?: "SIM 1"
        }
        return try {
            val telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            val label = telecomManager?.getPhoneAccount(handle)?.label?.toString()?.takeIf { it.isNotBlank() }
            label ?: fallback ?: "SIM 1"
        } catch (_: SecurityException) {
            fallback ?: "SIM 1"
        } catch (_: Exception) {
            fallback ?: "SIM 1"
        }
    }

    @SuppressLint("Range")
    private fun lookupContactByNumber(number: String): Pair<String?, String?>? {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) return null

        return try {
            val lookupUri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                Uri.encode(number)
            )
            context.contentResolver.query(
                lookupUri,
                arrayOf(
                    ContactsContract.PhoneLookup.DISPLAY_NAME,
                    ContactsContract.PhoneLookup.PHOTO_URI
                ),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val name = cursor.getString(cursor.getColumnIndex(ContactsContract.PhoneLookup.DISPLAY_NAME))
                    val photo = cursor.getString(cursor.getColumnIndex(ContactsContract.PhoneLookup.PHOTO_URI))
                    Pair(name?.takeIf { it.isNotBlank() }, photo?.takeIf { it.isNotBlank() })
                } else {
                    null
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun startDurationTickerIfNeeded() {
        val hasConnectedCall = synchronized(lock) {
            activeEntries.values.any { it.model.connectedAtElapsedMs != null && it.model.state != NexorCallState.DISCONNECTED }
        }
        if (!hasConnectedCall) return
        if (durationTickerJob?.isActive == true) return

        durationTickerJob = scope.launch {
            while (isActive) {
                delay(1000L)
                val shouldContinue = synchronized(lock) {
                    val now = elapsedRealtimeProvider()
                    var anyAlive = false
                    activeEntries.values.forEach { entry ->
                        val connectedAt = entry.model.connectedAtElapsedMs
                        if (connectedAt != null && entry.model.state != NexorCallState.DISCONNECTED) {
                            anyAlive = true
                            val secs = ((now - connectedAt).coerceAtLeast(0L)) / 1000L
                            entry.model = entry.model.copy(durationSeconds = secs)
                        }
                    }
                    anyAlive
                }
                publishState()
                if (!shouldContinue) break
            }
        }
    }

    private fun publishState(endedRecord: EndedCallRecord? = null) {
        val models = synchronized(lock) {
            activeEntries.values
                .sortedWith(
                    compareBy<InternalCallEntry>(
                        { entry ->
                            when (entry.model.state) {
                                NexorCallState.RINGING -> 0
                                NexorCallState.ACTIVE -> 1
                                NexorCallState.DIALING, NexorCallState.CONNECTING -> 2
                                NexorCallState.HOLDING -> 3
                                else -> 4
                            }
                        },
                        { it.createdOrder }
                    )
                )
                .map { it.model }
        }
        val current = _uiState.value
        _uiState.value = current.copy(
            calls = models,
            primaryCall = models.firstOrNull(),
            secondaryCall = models.getOrNull(1),
            lastEndedSummaryCandidate = endedRecord ?: current.lastEndedSummaryCandidate
        )
    }

    private fun recordError(msg: String) {
        _uiState.value = _uiState.value.copy(lastError = msg)
    }

    fun formatDuration(seconds: Long): String {
        val mins = seconds / 60L
        val secs = seconds % 60L
        return String.format(java.util.Locale.US, "%02d:%02d", mins, secs)
    }
}
