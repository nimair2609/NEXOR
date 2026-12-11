package com.example.receiver

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.NexorApplication
import com.example.service.NexorVoiceService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class NexorBootReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "NexorBootReceiver"
    }

    override fun onReceive(context: Context?, intent: Intent?) {
        val action = intent?.action ?: return
        if (context == null) return
        val supported = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED
        )
        if (action !in supported) return

        val app = context.applicationContext as? NexorApplication ?: return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                // Always reschedule persisted exact alarms & reminders regardless of RECORD_AUDIO grant
                val rescheduled = app.nexorAlarmScheduler.rescheduleAllEnabled(app.alarmReminderRepository)
                Log.d(TAG, "Rescheduled $rescheduled enabled alarm/reminder(s) on $action.")

                if (action != Intent.ACTION_BOOT_COMPLETED) return@launch
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    Log.d(TAG, "RECORD_AUDIO not granted on boot; skipping voice service start.")
                    return@launch
                }

                val settings = app.preferencesRepository.settingsFlow.first()
                if (!settings.wakeWordEnabled || settings.emergencyMicMute) return@launch

                // Android 14+ (API 34+) prohibits starting FOREGROUND_SERVICE_TYPE_MICROPHONE directly
                // from BOOT_COMPLETED. Post a quiet tap-to-resume notification instead when permitted.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    val hasPostNotif = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) == PackageManager.PERMISSION_GRANTED
                    if (hasPostNotif) {
                        postBootResumeNotification(context)
                    } else {
                        Log.d(TAG, "Android 14+ boot detected; mic FGS resumes when user opens NEXOR.")
                    }
                    return@launch
                }

                val serviceIntent = Intent(context, NexorVoiceService::class.java).apply {
                    this.action = NexorVoiceService.ACTION_START
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(serviceIntent)
                } else {
                    context.startService(serviceIntent)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to handle $action in NexorBootReceiver", e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun postBootResumeNotification(context: Context) {
        try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? android.app.NotificationManager ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = android.app.NotificationChannel(
                    NexorVoiceService.CHANNEL_ID,
                    "NEXOR Always-On Voice Guard",
                    android.app.NotificationManager.IMPORTANCE_LOW
                )
                nm.createNotificationChannel(channel)
            }
            val launchIntent = Intent(context, com.example.MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pending = android.app.PendingIntent.getActivity(
                context,
                1002,
                launchIntent,
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
            )
            val notification = androidx.core.app.NotificationCompat.Builder(context, NexorVoiceService.CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle("NEXOR \"Hey NR\" Ready to Resume")
                .setContentText("Android paused background mic on reboot. Tap to resume hands-free listening.")
                .setContentIntent(pending)
                .setAutoCancel(true)
                .setPriority(androidx.core.app.NotificationCompat.PRIORITY_LOW)
                .build()
            nm.notify(1002, notification)
        } catch (e: Exception) {
            Log.w(TAG, "Could not post boot resume notification", e)
        }
    }
}
