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
        if (context == null || intent?.action != Intent.ACTION_BOOT_COMPLETED) return

        // On Android 14+ (API 34+ / targetSdk 36), starting a microphone foreground service from
        // the background (including BOOT_COMPLETED) is strictly prohibited by Android OS.
        // The service will start cleanly when the user opens the application.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            Log.d(TAG, "Skipping background microphone FGS start on Android 14+; service will start upon UI launch.")
            return
        }

        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            Log.d(TAG, "RECORD_AUDIO not granted on boot; skipping service start.")
            return
        }

        val app = context.applicationContext as? NexorApplication ?: return
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val settings = app.preferencesRepository.settingsFlow.first()
                if (settings.wakeWordEnabled && !settings.emergencyMicMute) {
                    val serviceIntent = Intent(context, NexorVoiceService::class.java).apply {
                        action = NexorVoiceService.ACTION_START
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        context.startForegroundService(serviceIntent)
                    } else {
                        context.startService(serviceIntent)
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to start NexorVoiceService on boot", e)
            }
        }
    }
}
