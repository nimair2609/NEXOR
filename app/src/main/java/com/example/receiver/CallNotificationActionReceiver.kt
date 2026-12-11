package com.example.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.NexorApplication
import com.example.telecom.CallNotificationManager

/**
 * Handles Answer / Decline / End Call actions triggered directly from Telecom call notifications.
 */
class CallNotificationActionReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_ANSWER_CALL = "com.aistudio.nexor.nrgp.ACTION_ANSWER_CALL"
        const val ACTION_NEXOR_HANDLE_CALL = "com.aistudio.nexor.nrgp.ACTION_NEXOR_HANDLE_CALL"
        const val ACTION_REJECT_CALL = "com.aistudio.nexor.nrgp.ACTION_REJECT_CALL"
        const val ACTION_END_CALL = "com.aistudio.nexor.nrgp.ACTION_END_CALL"
        const val ACTION_READ_RECEPTIONIST_NOTE = "com.aistudio.nexor.nrgp.ACTION_READ_RECEPTIONIST_NOTE"
        const val EXTRA_CALL_ID = "extra_call_id"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? NexorApplication ?: return
        val callId = intent.getStringExtra(EXTRA_CALL_ID)

        when (intent.action) {
            ACTION_ANSWER_CALL -> {
                app.callReceptionistController.onOwnerChooseAnswerMyself(callId)
            }
            ACTION_NEXOR_HANDLE_CALL -> {
                app.callReceptionistController.onOwnerChooseNexorHandle(callId)
            }
            ACTION_REJECT_CALL -> {
                app.callReceptionistController.onOwnerChooseDecline(callId)
                CallNotificationManager(context).cancelCallNotification()
            }
            ACTION_END_CALL -> {
                app.callManager.disconnectCall(callId)
                app.callAiAssistantController.stopAi()
                CallNotificationManager(context).cancelCallNotification()
            }
            ACTION_READ_RECEPTIONIST_NOTE -> {
                app.callReceptionistController.onBossReportDecision(readAloud = true)
            }
        }
    }
}
