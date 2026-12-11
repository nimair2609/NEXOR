package com.example.telecom

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.R
import com.example.receiver.CallNotificationActionReceiver
import com.example.ui.call.InCallActivity

/**
 * Posts high-priority Incoming Call notifications (with ringtone channel & full-screen intent)
 * and Ongoing Call notifications with Answer / Reject / End Call actions.
 */
class CallNotificationManager(private val context: Context) {

    companion object {
        const val CHANNEL_INCOMING_CALL = "nexor_incoming_calls_v1"
        const val CHANNEL_ONGOING_CALL = "nexor_ongoing_calls_v1"
        const val CHANNEL_RECEPTIONIST_NOTES = "nexor_receptionist_notes_v1"
        const val NOTIFICATION_ID_ACTIVE_CALL = 26670
        const val NOTIFICATION_ID_RECEPTIONIST_NOTE = 26671
    }

    private val notificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager

    fun ensureChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val mgr = notificationManager ?: return

        val ringtoneUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val incomingChannel = NotificationChannel(
            CHANNEL_INCOMING_CALL,
            "Incoming Calls",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Alerts for incoming SIM phone calls when NEXOR is the default phone app"
            setSound(ringtoneUri, audioAttributes)
            enableVibration(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        val ongoingChannel = NotificationChannel(
            CHANNEL_ONGOING_CALL,
            "Active Phone Calls",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Persistent controls for active NEXOR phone calls"
            setSound(null, null)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        val receptionistChannel = NotificationChannel(
            CHANNEL_RECEPTIONIST_NOTES,
            "AI Receptionist Call Notes",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Structured notes and follow-ups from NEXOR AI Receptionist calls"
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        }

        mgr.createNotificationChannel(incomingChannel)
        mgr.createNotificationChannel(ongoingChannel)
        mgr.createNotificationChannel(receptionistChannel)
    }

    fun showIncomingCallNotification(call: ManagedCallUiModel) {
        ensureChannels()
        val mgr = notificationManager ?: return

        val inCallIntent = Intent(context, InCallActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_NO_USER_ACTION or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(InCallActivity.EXTRA_CALL_ID, call.callId)
        }
        val fullScreenPi = PendingIntent.getActivity(
            context,
            101,
            inCallIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val answerPi = PendingIntent.getBroadcast(
            context,
            102,
            Intent(context, CallNotificationActionReceiver::class.java).apply {
                action = CallNotificationActionReceiver.ACTION_ANSWER_CALL
                putExtra(CallNotificationActionReceiver.EXTRA_CALL_ID, call.callId)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val nexorHandlePi = PendingIntent.getBroadcast(
            context,
            106,
            Intent(context, CallNotificationActionReceiver::class.java).apply {
                action = CallNotificationActionReceiver.ACTION_NEXOR_HANDLE_CALL
                putExtra(CallNotificationActionReceiver.EXTRA_CALL_ID, call.callId)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val rejectPi = PendingIntent.getBroadcast(
            context,
            103,
            Intent(context, CallNotificationActionReceiver::class.java).apply {
                action = CallNotificationActionReceiver.ACTION_REJECT_CALL
                putExtra(CallNotificationActionReceiver.EXTRA_CALL_ID, call.callId)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val subtitle = if (call.callerName != null && call.phoneNumber.isNotBlank()) {
            "${call.phoneNumber} • ${call.callTransportLabel}"
        } else {
            "Incoming ${call.callTransportLabel} Call"
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_INCOMING_CALL)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(call.displayLabel)
            .setContentText(subtitle)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setContentIntent(fullScreenPi)
            .setFullScreenIntent(fullScreenPi, true)
            .addAction(android.R.drawable.ic_menu_call, "Answer", answerPi)
            .addAction(android.R.drawable.ic_btn_speak_now, "NEXOR AI", nexorHandlePi)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Decline", rejectPi)
            .build()

        try {
            mgr.notify(NOTIFICATION_ID_ACTIVE_CALL, notification)
        } catch (_: SecurityException) {
            // POST_NOTIFICATIONS denied on API 33+
        }
    }

    fun showOngoingCallNotification(call: ManagedCallUiModel, formattedDuration: String) {
        ensureChannels()
        val mgr = notificationManager ?: return

        val inCallIntent = Intent(context, InCallActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(InCallActivity.EXTRA_CALL_ID, call.callId)
        }
        val contentPi = PendingIntent.getActivity(
            context,
            104,
            inCallIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val endPi = PendingIntent.getBroadcast(
            context,
            105,
            Intent(context, CallNotificationActionReceiver::class.java).apply {
                action = CallNotificationActionReceiver.ACTION_END_CALL
                putExtra(CallNotificationActionReceiver.EXTRA_CALL_ID, call.callId)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stateText = when (call.state) {
            NexorCallState.HOLDING -> "On Hold • $formattedDuration"
            NexorCallState.DIALING, NexorCallState.CONNECTING -> "Dialing…"
            NexorCallState.ACTIVE -> "Active ${call.callTransportLabel} • $formattedDuration"
            else -> call.state.name
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ONGOING_CALL)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(call.displayLabel)
            .setContentText(stateText)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(contentPi)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "End Call", endPi)
            .build()

        try {
            mgr.notify(NOTIFICATION_ID_ACTIVE_CALL, notification)
        } catch (_: SecurityException) {
        }
    }

    fun showReceptionistNoteNotification(
        callerName: String,
        reason: String,
        urgency: String
    ) {
        ensureChannels()
        val mgr = notificationManager ?: return
        val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("extra_open_receptionist_dashboard", true)
        } ?: return

        val contentPi = PendingIntent.getActivity(
            context,
            107,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val readPi = PendingIntent.getBroadcast(
            context,
            108,
            Intent(context, CallNotificationActionReceiver::class.java).apply {
                action = CallNotificationActionReceiver.ACTION_READ_RECEPTIONIST_NOTE
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_RECEPTIONIST_NOTES)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("NEXOR Note: $callerName ($urgency)")
            .setContentText("Regarding: $reason")
            .setStyle(NotificationCompat.BigTextStyle().bigText("Boss, your call with $callerName is finished. Reason: $reason. Tap to review structured note."))
            .setAutoCancel(true)
            .setContentIntent(contentPi)
            .addAction(android.R.drawable.ic_lock_silent_mode_off, "Read Aloud", readPi)
            .build()

        try {
            mgr.notify(NOTIFICATION_ID_RECEPTIONIST_NOTE, notification)
        } catch (_: SecurityException) {
        }
    }

    fun cancelCallNotification() {
        notificationManager?.cancel(NOTIFICATION_ID_ACTIVE_CALL)
    }
}
