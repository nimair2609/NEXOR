package com.example.ui.call

import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.example.NexorApplication
import com.example.ui.theme.MyApplicationTheme

/**
 * Lockscreen-capable In-Call Activity displayed when NEXOR serves as Android's Default Dialer.
 */
class InCallActivity : ComponentActivity() {

    companion object {
        const val EXTRA_CALL_ID = "extra_call_id"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableLockscreenPresentation()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.BLACK),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.BLACK)
        )

        val app = application as NexorApplication
        setContent {
            val settings by app.preferencesRepository.settingsFlow.collectAsState(initial = com.example.data.repository.NexorSettings())
            val telecomState by app.callManager.uiState.collectAsState()
            val aiState by app.callAiAssistantController.uiState.collectAsState()

            LaunchedEffect(settings.darkTheme) {
                if (settings.darkTheme) {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
                        navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    )
                } else {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
                        navigationBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                    )
                }
            }

            LaunchedEffect(telecomState.calls.isEmpty()) {
                if (telecomState.calls.isEmpty() && telecomState.lastEndedSummaryCandidate != null) {
                    // Keep brief call-ended view or close cleanly on tap
                }
            }

            MyApplicationTheme(darkTheme = settings.darkTheme) {
                InCallScreen(
                    telecomState = telecomState,
                    aiState = aiState,
                    formatDuration = { secs -> app.callManager.formatDuration(secs) },
                    onAnswer = { id -> app.callManager.answerCall(id) },
                    onReject = { id ->
                        app.callManager.rejectCall(id)
                        if (app.callManager.uiState.value.calls.size <= 1) finish()
                    },
                    onDisconnect = { id ->
                        app.callManager.disconnectCall(id)
                        app.callAiAssistantController.stopAi()
                    },
                    onToggleMute = { app.callManager.toggleMute() },
                    onSelectAudioRoute = { route -> app.callManager.switchAudioRoute(route) },
                    onToggleHold = { id -> app.callManager.toggleHold(id) },
                    onSwapCalls = { app.callManager.swapCalls() },
                    onPlayDtmf = { digit -> app.callManager.playDtmf(digit) },
                    onStopDtmf = { app.callManager.stopDtmf() },
                    onActivateAi = { call -> app.callAiAssistantController.activateAiForCall(call) },
                    onStopAi = { app.callAiAssistantController.stopAi() },
                    onCloseScreen = {
                        app.callManager.clearLastEndedRecord()
                        finish()
                    }
                )
            }
        }
    }

    private fun enableLockscreenPresentation() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
            val keyguardManager = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
            keyguardManager?.requestDismissKeyguard(this, null)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            )
        }
    }
}
