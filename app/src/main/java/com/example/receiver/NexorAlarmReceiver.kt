package com.example.receiver

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.NexorApplication
import com.example.alarm.NaturalTimeParser
import com.example.alarm.NexorAlarmScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Handles firing Room-backed exact alarms & reminders plus user Snooze (+10m) and Dismiss
 * actions directly from the alarm/reminder notification.
 */
class NexorAlarmReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "NexorAlarmReceiver"
        const val ACTION_FIRE_ALARM_REMINDER = "com.example.action.FIRE_ALARM_REMINDER"
        const val ACTION_SNOZE = "com.example.action.ALARM_SNOZE"
        const val ACTION_DISMISS = "com.example.action.ALARM_DISMISS"
        const val CHANNEL_ALARMS = "nexor_alarms_channel"
        const val CHANNEL_REMINDERS = "nexor_reminders_channel"
        const val SNOOZE_DURATION_MS = 10 * 60_000L
    }

    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null || intent == null) return
        val reminderId = intent.getLongExtra(NexorAlarmScheduler.EXTRA_REMINDER_ID, -1L)
        val fallbackTitle = intent.getStringExtra(NexorAlarmScheduler.EXTRA_REMINDER_TITLE).orEmpty()
        val fallbackKind = intent.getStringExtra(NexorAlarmScheduler.EXTRA_REMINDER_KIND).orEmpty()

        val app = context.applicationContext as? NexorApplication
        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    ACTION_FIRE_ALARM_REMINDER -> {
                        val entity = if (reminderId > 0L) app?.alarmReminderRepository?.getById(reminderId) else null
                        val title = entity?.title ?: fallbackTitle.ifBlank { "NEXOR Reminder" }
                        val kind = entity?.kind ?: fallbackKind.ifBlank { "REMINDER" }
                        val notifId = if (reminderId > 0L) (50_000 + reminderId.toInt()) else 50_001

                        postAlertNotification(context, reminderId, notifId, title, kind)

                        if (entity != null && app != null) {
                            val nextRepeat = NaturalTimeParser.computeNextRepeatMillis(
                                entity.triggerAtMillis,
                                entity.repeatDaysCsv
                            )
                            val updated = app.alarmReminderRepository.markFired(entity.id, nextRepeat)
                            if (updated != null && updated.isEnabled && nextRepeat != null) {
                                app.nexorAlarmScheduler.schedule(updated)
                            }
                        }
                    }

                    ACTION_SNOZE -> {
                        val notifId = if (reminderId > 0L) (50_000 + reminderId.toInt()) else 50_001
                        dismissNotification(context, notifId)
                        if (reminderId > 0L && app != null) {
                            val newTrigger = System.currentTimeMillis() + SNOOZE_DURATION_MS
                            val snoozed = app.alarmReminderRepository.markSnoozed(reminderId, newTrigger)
                            if (snoozed != null) {
                                app.nexorAlarmScheduler.schedule(snoozed)
                            }
                        }
                    }

                    ACTION_DISMISS -> {
                        val notifId = if (reminderId > 0L) (50_000 + reminderId.toInt()) else 50_001
                        dismissNotification(context, notifId)
                        if (reminderId > 0L && app != null) {
                            app.alarmReminderRepository.setEnabled(reminderId, false)?.let {
                                app.nexorAlarmScheduler.cancel(it)
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Alarm receiver error: ${e.message}", e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun dismissNotification(context: Context, notifId: Int) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        nm.cancel(notifId)
    }

    private fun postAlertNotification(
        context: Context,
        reminderId: Long,
        notifId: Int,
        title: String,
        kind: String
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            Log.w(TAG, "POST_NOTIFICATIONS not granted; alarm notification skipped for \"$title\".")
            return
        }

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val isAlarm = kind.uppercase() == "ALARM"
        val channelId = if (isAlarm) CHANNEL_ALARMS else CHANNEL_REMINDERS

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val existing = nm.getNotificationChannel(channelId)
            if (existing == null) {
                val channel = NotificationChannel(
                    channelId,
                    if (isAlarm) "NEXOR Exact Alarms" else "NEXOR Reminders",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    enableVibration(true)
                    if (isAlarm) {
                        val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                        setSound(
                            soundUri,
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_ALARM)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                .build()
                        )
                    }
                }
                nm.createNotificationChannel(channel)
            }
        }

        val openPending = PendingIntent.getActivity(
            context,
            notifId + 1,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val snoozeIntent = Intent(context, NexorAlarmReceiver::class.java).apply {
            action = ACTION_SNOZE
            putExtra(NexorAlarmScheduler.EXTRA_REMINDER_ID, reminderId)
            putExtra(NexorAlarmScheduler.EXTRA_REMINDER_TITLE, title)
            putExtra(NexorAlarmScheduler.EXTRA_REMINDER_KIND, kind)
        }
        val snoozePending = PendingIntent.getBroadcast(
            context,
            notifId + 2,
            snoozeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val dismissIntent = Intent(context, NexorAlarmReceiver::class.java).apply {
            action = ACTION_DISMISS
            putExtra(NexorAlarmScheduler.EXTRA_REMINDER_ID, reminderId)
        }
        val dismissPending = PendingIntent.getBroadcast(
            context,
            notifId + 3,
            dismissIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(if (isAlarm) "NEXOR Alarm: $title" else "NEXOR Reminder: $title")
            .setContentText("Scheduled alert for Boss")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(if (isAlarm) NotificationCompat.CATEGORY_ALARM else NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(openPending)
            .setAutoCancel(true)
            .addAction(android.R.drawable.ic_popup_reminder, "Snooze 10m", snoozePending)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Dismiss", dismissPending)

        nm.notify(notifId, builder.build())
    }
}
