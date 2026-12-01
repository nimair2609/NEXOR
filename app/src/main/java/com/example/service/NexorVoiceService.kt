package com.example.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.NexorApplication
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class NexorVoiceService : Service() {

    private val serviceJob = SupervisorJob()
    private val serviceScope = CoroutineScope(Dispatchers.Default + serviceJob)
    private var wakeLock: PowerManager.WakeLock? = null

    companion object {
        private const val TAG = "NexorVoiceService"
        const val CHANNEL_ID = "nexor_voice_service_channel"
        const val NOTIFICATION_ID = 1001
        const val ACTION_START = "com.example.ACTION_START_VOICE_SERVICE"
        const val ACTION_STOP = "com.example.ACTION_STOP_VOICE_SERVICE"
        const val ACTION_MUTE_MIC = "com.example.ACTION_MUTE_MIC"
        const val EXTRA_USER_STOPPED = "extra_user_stopped"

        private val _isServiceRunning = MutableStateFlow(false)
        val isServiceRunning: StateFlow<Boolean> = _isServiceRunning.asStateFlow()
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()

        // Acquire partial wake lock if screen-off listening is desired
        val powerManager = getSystemService(Context.POWER_SERVICE) as? PowerManager
        wakeLock = powerManager?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "NEXOR:VoiceServiceWakeLock")?.apply {
            setReferenceCounted(false)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        when (intent.action) {
            ACTION_STOP -> {
                if (intent.getBooleanExtra(EXTRA_USER_STOPPED, false)) {
                    serviceScope.launch {
                        (application as? NexorApplication)?.preferencesRepository?.updateWakeWordEnabled(false)
                    }
                }
                stopForegroundService()
                return START_NOT_STICKY
            }
            ACTION_MUTE_MIC -> {
                serviceScope.launch {
                    val app = application as? NexorApplication
                    app?.preferencesRepository?.updateEmergencyMicMute(true)
                }
                return START_NOT_STICKY
            }
            ACTION_START -> {
                // Verify RECORD_AUDIO runtime permission before attempting to launch microphone FGS
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    Log.w(TAG, "Cannot start microphone foreground service: RECORD_AUDIO permission not granted")
                    _isServiceRunning.value = false
                    stopSelf()
                    return START_NOT_STICKY
                }

                val started = startForegroundServiceWithNotification()
                _isServiceRunning.value = started
                if (started) {
                    serviceScope.launch {
                        val app = application as? NexorApplication
                        val settings = app?.preferencesRepository?.settingsFlow?.first()
                        if (settings?.screenOffListening == true) {
                            try {
                                wakeLock?.acquire(10 * 60 * 1000L /* 10 mins timeout safety */)
                            } catch (e: Exception) {
                                Log.w(TAG, "WakeLock acquire failed", e)
                            }
                        }
                        app?.orchestrator?.initialize()
                        app?.orchestrator?.onAudioPermissionGranted()
                    }
                }
                return START_NOT_STICKY
            }
            else -> {
                stopSelf()
                return START_NOT_STICKY
            }
        }
    }

    private fun startForegroundServiceWithNotification(): Boolean {
        return try {
            val openAppIntent = Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingOpenIntent = PendingIntent.getActivity(
                this, 0, openAppIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )

            val muteIntent = Intent(this, NexorVoiceService::class.java).apply {
                action = ACTION_MUTE_MIC
            }
            val pendingMuteIntent = PendingIntent.getService(
                this, 1, muteIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )

            val stopIntent = Intent(this, NexorVoiceService::class.java).apply {
                action = ACTION_STOP
                putExtra(EXTRA_USER_STOPPED, true)
            }
            val pendingStopIntent = PendingIntent.getService(
                this, 2, stopIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )

            val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("NEXOR Voice Guard Active")
                .setContentText("Microphone standby for \"Hey NR\" • Tap to open or stop")
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentIntent(pendingOpenIntent)
                .setOngoing(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .addAction(android.R.drawable.ic_lock_silent_mode, "Mute Mic", pendingMuteIntent)
                .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", pendingStopIntent)
                .build()

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            true
        } catch (e: SecurityException) {
            Log.e(TAG, "SecurityException starting microphone foreground service (missing permissions or background restriction)", e)
            try {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } catch (_: Exception) {}
            stopSelf()
            false
        } catch (e: Exception) {
            Log.e(TAG, "Unexpected error starting foreground service", e)
            try {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } catch (_: Exception) {}
            stopSelf()
            false
        }
    }

    private fun stopForegroundService() {
        _isServiceRunning.value = false
        try {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error releasing wakeLock", e)
        }
        try {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } catch (e: Exception) {
            Log.w(TAG, "Error stopping foreground", e)
        }
        stopSelf()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "NEXOR Voice Assistant Service",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows active background listening status for Hey NR wake phrase"
                setShowBadge(false)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        _isServiceRunning.value = false
        try {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error releasing wakeLock in onDestroy", e)
        }
        serviceScope.cancel()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
