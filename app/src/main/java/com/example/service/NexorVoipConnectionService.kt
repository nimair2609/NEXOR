package com.example.service

import android.net.Uri
import android.os.Build
import android.telecom.Connection
import android.telecom.ConnectionRequest
import android.telecom.ConnectionService
import android.telecom.DisconnectCause
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.util.Log
import com.example.NexorApplication
import com.example.telecom.CallSessionDelegate
import com.example.telecom.ManagedCallUiModel
import com.example.telecom.NexorCallState
import java.util.UUID

/**
 * Official Android Telecom Self-Managed ConnectionService for NEXOR VoIP / SIP Receptionist calls.
 *
 * Allows NEXOR to establish and manage VoIP/SIP two-way audio sessions with full platform
 * cooperation alongside standard SIM carrier calls, powering the autonomous AI Receptionist pipeline.
 */
class NexorVoipConnectionService : ConnectionService() {

    companion object {
        private const val TAG = "NexorVoipConnService"
        const val EXTRA_CALLER_NAME = "extra_voip_caller_name"
        const val EXTRA_CALLER_NUMBER = "extra_voip_caller_number"
    }

    override fun onCreateIncomingConnection(
        connectionManagerPhoneAccount: PhoneAccountHandle?,
        request: ConnectionRequest?
    ): Connection {
        val extras = request?.extras
        val callerName = extras?.getString(EXTRA_CALLER_NAME)?.takeIf { it.isNotBlank() } ?: "VoIP Caller"
        val callerNumber = extras?.getString(EXTRA_CALLER_NUMBER)
            ?: request?.address?.schemeSpecificPart
            ?: "sip:caller@voip"

        return createManagedVoipConnection(
            callerName = callerName,
            callerNumber = callerNumber,
            isIncoming = true
        )
    }

    override fun onCreateOutgoingConnection(
        connectionManagerPhoneAccount: PhoneAccountHandle?,
        request: ConnectionRequest?
    ): Connection {
        val callerNumber = request?.address?.schemeSpecificPart ?: "sip:callee@voip"
        return createManagedVoipConnection(
            callerName = callerNumber,
            callerNumber = callerNumber,
            isIncoming = false
        )
    }

    override fun onCreateIncomingConnectionFailed(
        connectionManagerPhoneAccount: PhoneAccountHandle?,
        request: ConnectionRequest?
    ) {
        Log.w(TAG, "Self-managed incoming VoIP connection request rejected by Telecom")
    }

    private fun createManagedVoipConnection(
        callerName: String,
        callerNumber: String,
        isIncoming: Boolean
    ): Connection {
        val callId = "voip_${UUID.randomUUID().toString().take(10)}"
        val app = applicationContext as? NexorApplication

        val connection = object : Connection() {
            override fun onAnswer() {
                super.onAnswer()
                setActive()
                app?.voipReceptionistAudioBridge?.sipProtocolEngine?.state?.value?.activeSipCall?.let {
                    app.voipReceptionistAudioBridge.sipProtocolEngine.answerIncomingCall(it)
                }
                app?.callManager?.updateManagedCallState(callId, NexorCallState.ACTIVE)
            }

            override fun onReject() {
                super.onReject()
                setDisconnected(DisconnectCause(DisconnectCause.REJECTED))
                destroy()
                app?.voipReceptionistAudioBridge?.sipProtocolEngine?.rejectIncomingCall()
                app?.callManager?.unregisterCallById(callId)
            }

            override fun onDisconnect() {
                super.onDisconnect()
                setDisconnected(DisconnectCause(DisconnectCause.LOCAL))
                destroy()
                app?.voipReceptionistAudioBridge?.sipProtocolEngine?.sendByeAndTerminate()
                app?.callManager?.unregisterCallById(callId)
            }

            override fun onHold() {
                super.onHold()
                setOnHold()
                app?.voipReceptionistAudioBridge?.holdActiveSipCall(true)
                app?.callManager?.updateManagedCallState(callId, NexorCallState.HOLDING)
            }

            override fun onUnhold() {
                super.onUnhold()
                setActive()
                app?.voipReceptionistAudioBridge?.holdActiveSipCall(false)
                app?.callManager?.updateManagedCallState(callId, NexorCallState.ACTIVE)
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            connection.connectionProperties = Connection.PROPERTY_SELF_MANAGED
        }
        connection.setAddress(Uri.fromParts("sip", callerNumber, null), TelecomManager.PRESENTATION_ALLOWED)
        connection.setCallerDisplayName(callerName, TelecomManager.PRESENTATION_ALLOWED)
        connection.audioModeIsVoip = true
        if (isIncoming) {
            connection.setRinging()
        } else {
            connection.setDialing()
        }

        val delegate = object : CallSessionDelegate {
            override fun answer() = connection.onAnswer()
            override fun reject(reason: String?) = connection.onReject()
            override fun disconnect() = connection.onDisconnect()
            override fun hold() = connection.onHold()
            override fun unhold() = connection.onUnhold()
            override fun playDtmfTone(digit: Char) {}
            override fun stopDtmfTone() {}
        }

        val uiModel = ManagedCallUiModel(
            callId = callId,
            callerName = callerName,
            phoneNumber = callerNumber,
            displayLabel = callerName,
            contactPhotoUri = null,
            state = if (isIncoming) NexorCallState.RINGING else NexorCallState.DIALING,
            isIncoming = isIncoming,
            isEmergency = false,
            connectedAtElapsedMs = null,
            canHold = true,
            simLabel = "VoIP/SIP",
            isVoipSession = true,
            callTransportLabel = "VOIP_SIP"
        )
        app?.callManager?.registerManagedCall(callId, delegate, uiModel)
        if (isIncoming) {
            app?.callReceptionistController?.onIncomingCallDetected(uiModel)
        }
        return connection
    }
}
