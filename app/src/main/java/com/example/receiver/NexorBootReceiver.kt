package com.example.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.NexorApplication
import com.example.service.NexorVoiceService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class NexorBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null || intent?.action != Intent.ACTION_BOOT_COMPLETED) return

        val app = context.applicationContext as? NexorApplication ?: return
        CoroutineScope(Dispatchers.IO).launch {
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
        }
    }
}
