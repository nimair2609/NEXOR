package com.example.service

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Build
import android.os.OutcomeReceiver
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.CallEndpoint
import android.telecom.InCallService
import android.util.Log
import com.example.NexorApplication
import com.example.telecom.CallAudioRoute
import com.example.telecom.CallNotificationManager
import com.example.telecom.NexorCallState
import com.example.telecom.ServiceAudioControlDelegate
import com.example.ui.call.InCallActivity

/**
 * Production Android Telecom InCallService for NEXOR.
 *
 * Responsibilities:
 * - Binds to Android Telecom framework when NEXOR holds RoleManager.ROLE_DIALER.
 * - Tracks all incoming, outgoing, held, and disconnected calls safely via CallManager.
 * - Manages Telecom audio routes (Earpiece, Speaker, Bluetooth, Wired Headset) across API 24-36.
 * - Launches InCallActivity and manages Incoming/Ongoing Call notifications.
 * - Guarantees AI failures or disabled state NEVER disrupt normal SIM calling.
 */
class NexorInCallService : InCallService() {

    private val tag = "NexorInCallService"
    private lateinit var notificationManager: CallNotificationManager
    private val callCallbacks = mutableMapOf<Call, Call.Callback>()

    private val audioControlDelegate = object : ServiceAudioControlDelegate {
        override fun setMuted(muted: Boolean) {
            try {
                this@NexorInCallService.setMuted(muted)
            } catch (e: Exception) {
                Log.w(tag, "setMuted failed: ${e.message}")
            }
        }

        override fun switchAudioRoute(route: CallAudioRoute) {
            try {
                val app = application as? NexorApplication ?: return
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    val endpoint = app.callManager.findEndpointForRouteApi34(route)
                    if (endpoint != null) {
                        requestCallEndpointChange(
                            endpoint,
                            mainExecutor,
                            object : OutcomeReceiver<Void, android.telecom.CallEndpointException> {
                                override fun onResult(result: Void?) {
                                    app.callManager.updateCallEndpointApi34(endpoint)
                                }

                                override fun onError(error: android.telecom.CallEndpointException) {
                                    Log.w(tag, "CallEndpoint switch error: ${error.message}")
                                    fallbackLegacyAudioRoute(route)
                                }
                            }
                        )
                        return
                    }
                }
                fallbackLegacyAudioRoute(route)
            } catch (e: Exception) {
                Log.w(tag, "switchAudioRoute failed: ${e.message}")
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun fallbackLegacyAudioRoute(route: CallAudioRoute) {
        val flag = when (route) {
            CallAudioRoute.EARPIECE -> CallAudioState.ROUTE_EARPIECE
            CallAudioRoute.SPEAKER -> CallAudioState.ROUTE_SPEAKER
            CallAudioRoute.BLUETOOTH -> CallAudioState.ROUTE_BLUETOOTH
            CallAudioRoute.WIRED_HEADSET -> CallAudioState.ROUTE_WIRED_HEADSET
        }
        setAudioRoute(flag)
    }

    override fun onCreate() {
        super.onCreate()
        notificationManager = CallNotificationManager(this)
        notificationManager.ensureChannels()
        val app = application as? NexorApplication
        app?.callManager?.attachServiceAudioDelegate(audioControlDelegate)
    }

    override fun onDestroy() {
        val app = application as? NexorApplication
        app?.callManager?.attachServiceAudioDelegate(null)
        callCallbacks.forEach { (call, cb) ->
            try {
                call.unregisterCallback(cb)
            } catch (_: Exception) { }
        }
        callCallbacks.clear()
        notificationManager.cancelCallNotification()
        super.onDestroy()
    }

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        val app = application as? NexorApplication ?: return
        val callId = app.callManager.registerAndroidCall(call)

        val callback = object : Call.Callback() {
            override fun onStateChanged(call: Call, state: Int) {
                app.callManager.updateAndroidCall(call)
                syncNotificationAndAiState(app)
            }

            override fun onDetailsChanged(call: Call, details: Call.Details) {
                app.callManager.updateAndroidCall(call)
                syncNotificationAndAiState(app)
            }
        }
        callCallbacks[call] = callback
        call.registerCallback(callback)

        // Safely notify AI & Receptionist controllers; never throws or blocks call UI
        try {
            val primary = app.callManager.uiState.value.primaryCall
            if (primary != null) {
                app.callAiAssistantController.onCallAttached(primary)
                if (primary.isIncoming && primary.state == NexorCallState.RINGING) {
                    app.callReceptionistController.onIncomingCallDetected(primary)
                }
            }
        } catch (e: Exception) {
            Log.w(tag, "AI call attachment skipped cleanly: ${e.message}")
        }

        syncNotificationAndAiState(app)
        launchInCallUi(callId)
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        callCallbacks.remove(call)?.let { cb ->
            try {
                call.unregisterCallback(cb)
            } catch (_: Exception) { }
        }
        val app = application as? NexorApplication ?: return
        val endedRecord = app.callManager.unregisterAndroidCall(call)

        if (app.callManager.uiState.value.calls.isEmpty()) {
            notificationManager.cancelCallNotification()
            try {
                app.callAiAssistantController.onAllCallsEnded(endedRecord)
            } catch (e: Exception) {
                Log.w(tag, "AI teardown error suppressed: ${e.message}")
            }
        } else {
            syncNotificationAndAiState(app)
        }
    }

    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun onCallAudioStateChanged(audioState: CallAudioState?) {
        super.onCallAudioStateChanged(audioState)
        val app = application as? NexorApplication ?: return
        app.callManager.updateLegacyAudioState(audioState)
    }

    @SuppressLint("NewApi")
    override fun onCallEndpointChanged(callEndpoint: CallEndpoint) {
        super.onCallEndpointChanged(callEndpoint)
        val app = application as? NexorApplication ?: return
        app.callManager.updateCallEndpointApi34(callEndpoint)
    }

    @SuppressLint("NewApi")
    override fun onAvailableCallEndpointsChanged(availableEndpoints: List<CallEndpoint>) {
        super.onAvailableCallEndpointsChanged(availableEndpoints)
        val app = application as? NexorApplication ?: return
        app.callManager.updateAvailableEndpointsApi34(availableEndpoints)
    }

    @SuppressLint("NewApi")
    override fun onMuteStateChanged(isMuted: Boolean) {
        super.onMuteStateChanged(isMuted)
        val app = application as? NexorApplication ?: return
        app.callManager.updateMuteStateOnly(isMuted)
    }

    private fun syncNotificationAndAiState(app: NexorApplication) {
        val state = app.callManager.uiState.value
        val primary = state.primaryCall
        if (primary == null) {
            notificationManager.cancelCallNotification()
            return
        }
        if (primary.state == NexorCallState.RINGING) {
            notificationManager.showIncomingCallNotification(primary)
        } else {
            val formatted = app.callManager.formatDuration(primary.durationSeconds)
            notificationManager.showOngoingCallNotification(primary, formatted)
        }
    }

    private fun launchInCallUi(callId: String) {
        try {
            val intent = Intent(this, InCallActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(InCallActivity.EXTRA_CALL_ID, callId)
            }
            startActivity(intent)
        } catch (e: Exception) {
            Log.w(tag, "Direct InCallActivity start restricted; relying on notification intent: ${e.message}")
        }
    }
}
