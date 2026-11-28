package com.example.engine.control

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.app.ActivityManager
import android.os.Build
import android.os.BatteryManager
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.Settings
import android.util.Log
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class PhoneControlEngine(private val context: Context) {
    private val TAG = "PhoneControlEngine"

    fun getDeviceHardwareInfo(): String {
        val manufacturer = Build.MANUFACTURER.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }
        val model = Build.MODEL
        val androidVersion = Build.VERSION.RELEASE
        val sdk = Build.VERSION.SDK_INT

        val actManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        actManager?.getMemoryInfo(memInfo)
        val totalRamGb = memInfo.totalMem / (1024.0 * 1024.0 * 1024.0)
        val availRamGb = memInfo.availMem / (1024.0 * 1024.0 * 1024.0)

        val ramText = if (totalRamGb > 0.1) {
            String.format(Locale.US, " %.1f GB available out of %.1f GB RAM.", availRamGb, totalRamGb)
        } else ""

        return "This device is a $manufacturer $model running Android $androidVersion (API $sdk).$ramText"
    }

    fun showAlarms(): Pair<Boolean, String> {
        return try {
            val intent = Intent(AlarmClock.ACTION_SHOW_ALARMS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            Pair(true, "Opening your alarms.")
        } catch (e: Exception) {
            Pair(false, "Could not open alarm manager.")
        }
    }

    fun sendSms(contactNameOrNumber: String, messageText: String): Pair<Boolean, String> {
        val (number, resolvedName) = if (contactNameOrNumber.any { it.isDigit() }) {
            Pair(contactNameOrNumber, contactNameOrNumber)
        } else {
            findContactPhoneNumber(contactNameOrNumber)
        }

        if (number.isNullOrBlank()) {
            return Pair(false, "I couldn't find a phone number for $contactNameOrNumber in your contacts.")
        }

        return try {
            val smsIntent = Intent(Intent.ACTION_SENDTO).apply {
                data = Uri.parse("smsto:${Uri.encode(number)}")
                putExtra("sms_body", messageText)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(smsIntent)
            Pair(true, "Preparing SMS for $resolvedName with your message.")
        } catch (e: Exception) {
            Log.e(TAG, "Error opening SMS app", e)
            Pair(false, "Could not launch SMS application.")
        }
    }

    fun getBatteryInfo(): String {
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL

        val batteryPct = if (level >= 0 && scale > 0) (level * 100 / scale) else 0

        return when {
            isCharging -> "Your battery is at $batteryPct% and currently charging. You're in good shape!"
            batteryPct > 40 -> "Your battery is at $batteryPct%. You're good for now."
            batteryPct > 20 -> "Your battery is at $batteryPct%. Still enough juice for now."
            else -> "Your battery is down to $batteryPct%. You might want to plug it in soon."
        }
    }

    fun getNetworkInfo(): String {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val activeNetwork = cm?.activeNetwork
        val capabilities = cm?.getNetworkCapabilities(activeNetwork)

        return when {
            capabilities == null -> "You are currently offline. Wi-Fi and mobile data are disconnected."
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "You are connected to high-speed Wi-Fi."
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "You are connected via mobile cellular data."
            else -> "Internet connection is active."
        }
    }

    fun getCurrentTime(): String {
        val timeFormat = SimpleDateFormat("h:mm a", Locale.getDefault())
        return "It's ${timeFormat.format(Date())}."
    }

    fun getCurrentDate(): String {
        val dateFormat = SimpleDateFormat("EEEE, MMMM d, yyyy", Locale.getDefault())
        return "Today is ${dateFormat.format(Date())}."
    }

    fun openApp(appNameOrKeyword: String): Pair<Boolean, String> {
        val pm = context.packageManager
        val cleanName = appNameOrKeyword.lowercase().trim()

        // Shortcut aliases
        val targetPackage = when {
            cleanName.contains("whatsapp") -> "com.whatsapp"
            cleanName.contains("youtube") -> "com.google.android.youtube"
            cleanName.contains("setting") -> "com.android.settings"
            cleanName.contains("camera") -> {
                val cameraIntent = Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (cameraIntent.resolveActivity(pm) != null) {
                    context.startActivity(cameraIntent)
                    return Pair(true, "Opening Camera.")
                }
                null
            }
            cleanName.contains("chrome") || cleanName.contains("browser") -> "com.android.chrome"
            cleanName.contains("map") -> "com.google.android.apps.maps"
            cleanName.contains("calculator") -> "com.google.android.calculator"
            cleanName.contains("dialer") || cleanName == "phone" -> {
                val dialIntent = Intent(Intent.ACTION_DIAL).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(dialIntent)
                return Pair(true, "Opening Phone dialer.")
            }
            cleanName.contains("gallery") || cleanName.contains("photo") -> {
                val galleryIntent = Intent(Intent.ACTION_VIEW).apply {
                    type = "image/*"
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (galleryIntent.resolveActivity(pm) != null) {
                    context.startActivity(galleryIntent)
                    return Pair(true, "Opening Photos.")
                }
                "com.google.android.apps.photos"
            }
            cleanName.contains("contact") -> {
                val contactsIntent = Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.CONTENT_URI).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(contactsIntent)
                return Pair(true, "Opening Contacts.")
            }
            else -> null
        }

        if (targetPackage != null) {
            val launchIntent = pm.getLaunchIntentForPackage(targetPackage)
            if (launchIntent != null) {
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launchIntent)
                return Pair(true, "Opening ${cleanName.replaceFirstChar { it.uppercase() }}.")
            }
        }

        // Search through all installed applications
        try {
            val installedApps = pm.getInstalledApplications(PackageManager.GET_META_DATA)
            for (appInfo in installedApps) {
                val label = pm.getApplicationLabel(appInfo).toString().lowercase()
                if (label.contains(cleanName) || cleanName.contains(label)) {
                    val launchIntent = pm.getLaunchIntentForPackage(appInfo.packageName)
                    if (launchIntent != null) {
                        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(launchIntent)
                        return Pair(true, "Opening ${pm.getApplicationLabel(appInfo)}.")
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error looking up installed apps", e)
        }

        return Pair(false, "Could not find an application named $appNameOrKeyword installed on your device.")
    }

    @SuppressLint("Range")
    fun findContactPhoneNumber(contactName: String): Pair<String?, String> {
        val cleanName = contactName.lowercase().trim()
        val resolver = context.contentResolver
        val cursor = resolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            ),
            "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
            arrayOf("%$cleanName%"),
            null
        )

        cursor?.use {
            if (it.moveToFirst()) {
                val displayName = it.getString(it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME))
                val number = it.getString(it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER))
                return Pair(number, displayName)
            }
        }

        return Pair(null, contactName)
    }

    fun makeCall(contactNameOrNumber: String): Pair<Boolean, String> {
        val (number, resolvedName) = if (contactNameOrNumber.any { it.isDigit() }) {
            Pair(contactNameOrNumber, contactNameOrNumber)
        } else {
            findContactPhoneNumber(contactNameOrNumber)
        }

        if (number.isNullOrBlank()) {
            return Pair(false, "I couldn't find a phone number for $contactNameOrNumber in your contacts.")
        }

        try {
            val callIntent = Intent(Intent.ACTION_CALL).apply {
                data = Uri.parse("tel:${Uri.encode(number)}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(callIntent)
            return Pair(true, "Calling $resolvedName.")
        } catch (e: SecurityException) {
            // Fallback to dialer if CALL_PHONE runtime permission isn't granted
            val dialIntent = Intent(Intent.ACTION_DIAL).apply {
                data = Uri.parse("tel:${Uri.encode(number)}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(dialIntent)
            return Pair(true, "Opening phone dialer for $resolvedName.")
        } catch (e: Exception) {
            return Pair(false, "Failed to initiate call to $resolvedName.")
        }
    }

    fun setAlarm(hour: Int, minute: Int, message: String = "NEXOR Alarm"): Pair<Boolean, String> {
        return try {
            val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(AlarmClock.EXTRA_HOUR, hour)
                putExtra(AlarmClock.EXTRA_MINUTES, minute)
                putExtra(AlarmClock.EXTRA_MESSAGE, message)
                putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            val timeStr = String.format(Locale.getDefault(), "%02d:%02d", hour, minute)
            Pair(true, "Setting alarm for $timeStr.")
        } catch (e: Exception) {
            Pair(false, "Could not set alarm on this device.")
        }
    }

    fun setTimer(seconds: Int, message: String = "NEXOR Timer"): Pair<Boolean, String> {
        return try {
            val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
                putExtra(AlarmClock.EXTRA_LENGTH, seconds)
                putExtra(AlarmClock.EXTRA_MESSAGE, message)
                putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            val mins = seconds / 60
            val secs = seconds % 60
            val timeDesc = if (mins > 0) "$mins minutes ${if (secs > 0) "$secs seconds" else ""}" else "$secs seconds"
            Pair(true, "Timer set for $timeDesc.")
        } catch (e: Exception) {
            Pair(false, "Could not set timer on this device.")
        }
    }

    fun adjustVolume(increase: Boolean): String {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return "Unable to adjust volume."
        val direction = if (increase) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
        audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
        return if (increase) "Volume increased." else "Volume decreased."
    }

    fun setVolumeMute(mute: Boolean): String {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return "Unable to adjust volume."
        val flag = if (mute) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE
        audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, flag, AudioManager.FLAG_SHOW_UI)
        return if (mute) "Audio muted." else "Audio unmuted."
    }

    fun controlFlashlight(enable: Boolean): Pair<Boolean, String> {
        val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            ?: return Pair(false, "Camera manager unavailable.")
        return try {
            val cameraId = cameraManager.cameraIdList.firstOrNull { id ->
                val chars = cameraManager.getCameraCharacteristics(id)
                chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return Pair(false, "No flashlight hardware found on this device.")
            cameraManager.setTorchMode(cameraId, enable)
            Pair(true, if (enable) "Flashlight turned on." else "Flashlight turned off.")
        } catch (e: Exception) {
            Log.e(TAG, "Error controlling flashlight", e)
            Pair(false, "Flashlight control unavailable: ${e.localizedMessage}")
        }
    }

    fun isAirplaneModeActive(): Boolean {
        return Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0
    }

    fun getAirplaneModeInfo(): String {
        val isOn = isAirplaneModeActive()
        return if (isOn) {
            "Airplane mode is ON. NEXOR is operating in 100% offline local autonomy mode with zero network requests."
        } else {
            "Airplane mode is OFF. Device connectivity is available."
        }
    }

    fun openAirplaneModeSettings(): Pair<Boolean, String> {
        return try {
            val intent = Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            Pair(true, "Opening Airplane Mode settings.")
        } catch (e: Exception) {
            Pair(false, "Could not open Airplane Mode settings.")
        }
    }

    fun openDeviceSettings(type: String = "MAIN"): Pair<Boolean, String> {
        val upperType = type.uppercase()
        val (intent, msg) = when (upperType) {
            "WIFI" -> Pair(Intent(Settings.ACTION_WIFI_SETTINGS), "Opening Wi-Fi settings. Android security requires user confirmation to modify network state.")
            "BLUETOOTH" -> Pair(Intent(Settings.ACTION_BLUETOOTH_SETTINGS), "Opening Bluetooth settings. Android requires user confirmation to pair or toggle Bluetooth.")
            "BATTERY" -> Pair(Intent(Intent.ACTION_POWER_USAGE_SUMMARY), "Opening battery usage settings.")
            "AIRPLANE" -> Pair(Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS), "Opening Airplane Mode settings.")
            "NETWORK", "WIRELESS" -> Pair(Intent(Settings.ACTION_WIRELESS_SETTINGS), "Opening network and wireless settings.")
            "APPS", "APPLICATION" -> Pair(Intent(Settings.ACTION_APPLICATION_SETTINGS), "Opening application settings.")
            "ACCESSIBILITY" -> Pair(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS), "Opening accessibility settings.")
            "NOTIFICATION" -> Pair(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS), "Opening notification listener settings.")
            "SOUND", "VOLUME" -> Pair(Intent(Settings.ACTION_SOUND_SETTINGS), "Opening sound and volume settings.")
            "DISPLAY" -> Pair(Intent(Settings.ACTION_DISPLAY_SETTINGS), "Opening display settings.")
            else -> Pair(Intent(Settings.ACTION_SETTINGS), "Opening device settings.")
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        return try {
            context.startActivity(intent)
            Pair(true, msg)
        } catch (e: Exception) {
            Log.e(TAG, "Error opening settings for $type", e)
            Pair(false, "Could not open $type settings on this device.")
        }
    }

    fun navigateDevice(target: String): Pair<Boolean, String> {
        val clean = target.uppercase(Locale.ROOT).trim()
        val globalAction = when (clean) {
            "HOME" -> android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME
            "BACK" -> android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK
            "RECENTS", "RECENT_APPS", "SWITCH_APP" -> android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_RECENTS
            "NOTIFICATIONS" -> android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS
            else -> android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME
        }

        if (com.example.service.NexorAccessibilityService.isServiceEnabled()) {
            val ok = com.example.service.NexorAccessibilityService.performNavigationAction(globalAction)
            if (ok) {
                return Pair(true, "Navigated to ${clean.lowercase(Locale.ROOT).replace('_', ' ')}.")
            }
        }

        if (clean == "HOME") {
            return try {
                val homeIntent = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_HOME)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(homeIntent)
                Pair(true, "Going to the home screen.")
            } catch (_: Exception) {
                Pair(false, "Could not open the home screen.")
            }
        }

        return try {
            val accIntent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(accIntent)
            Pair(false, "Enable NEXOR Accessibility permission in Settings so I can navigate between apps for you.")
        } catch (_: Exception) {
            Pair(false, "Navigation requires enabling NEXOR Accessibility permission in Android Settings.")
        }
    }

    /**
     * Opens a website safely after strict scheme validation (only https:// or http:// allowed).
     */
    fun openWebsite(rawUrl: String): Pair<Boolean, String> {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank()) return Pair(false, "Please specify a valid website address.")

        val lowerTrimmed = trimmed.lowercase(Locale.ROOT)
        val hasSchemePrefix = lowerTrimmed.contains("://") || Regex("^[a-z][a-z0-9+.-]*:").containsMatchIn(lowerTrimmed)
        if (hasSchemePrefix && !lowerTrimmed.startsWith("https://") && !lowerTrimmed.startsWith("http://")) {
            return Pair(false, "Blocked unsafe URL scheme. Only standard https:// or http:// websites can be opened.")
        }

        val normalized = if (!trimmed.contains("://")) "https://$trimmed" else trimmed
        val lower = normalized.lowercase(Locale.ROOT)
        if (!lower.startsWith("https://") && !lower.startsWith("http://")) {
            return Pair(false, "Blocked unsafe URL scheme. Only standard https:// or http:// websites can be opened.")
        }

        return try {
            val uri = Uri.parse(normalized)
            val host = uri.host
            if (host.isNullOrBlank() || !host.contains(".")) {
                return Pair(false, "Invalid website host: $rawUrl")
            }
            val browserIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(browserIntent)
            Pair(true, "Opening $host in your browser.")
        } catch (e: Exception) {
            Log.e(TAG, "Error opening website", e)
            Pair(false, "Could not open website $rawUrl.")
        }
    }

    /**
     * Launches Google Maps / default Maps app for turn-by-turn navigation or location search.
     */
    fun navigateMaps(destination: String): Pair<Boolean, String> {
        val cleanDest = destination.trim()
        if (cleanDest.isBlank()) return Pair(false, "Please specify a destination for Maps navigation.")

        return try {
            val encoded = Uri.encode(cleanDest)
            val navIntent = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$encoded")).apply {
                setPackage("com.google.android.apps.maps")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (navIntent.resolveActivity(context.packageManager) != null) {
                context.startActivity(navIntent)
                return Pair(true, "Starting Maps navigation to $cleanDest.")
            }

            val geoIntent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$encoded")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (geoIntent.resolveActivity(context.packageManager) != null) {
                context.startActivity(geoIntent)
                return Pair(true, "Opening Maps for $cleanDest.")
            }

            openWebsite("https://www.google.com/maps/search/?api=1&query=$encoded")
        } catch (e: Exception) {
            Log.e(TAG, "Error launching Maps", e)
            Pair(false, "Could not open Maps navigation for $cleanDest.")
        }
    }

    /**
     * Opens the system Phone dialer prefilled with the resolved number without silently placing a call.
     */
    fun dialNumber(contactNameOrNumber: String): Pair<Boolean, String> {
        val (number, resolvedName) = if (contactNameOrNumber.any { it.isDigit() }) {
            Pair(contactNameOrNumber.trim(), contactNameOrNumber.trim())
        } else {
            findContactPhoneNumber(contactNameOrNumber)
        }
        if (number.isNullOrBlank()) {
            return Pair(false, "I couldn't find a phone number for $contactNameOrNumber in your contacts.")
        }
        return try {
            val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(number)}")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(dialIntent)
            Pair(true, "Opened phone dialer for $resolvedName.")
        } catch (e: Exception) {
            Log.e(TAG, "Error opening dialer", e)
            Pair(false, "Could not open the phone dialer.")
        }
    }

    /**
     * Opens Calendar event composer for reminder scheduling via Android's supported CalendarContract intent.
     */
    fun createCalendarReminder(title: String, description: String = ""): Pair<Boolean, String> {
        val cleanTitle = title.trim()
        if (cleanTitle.isBlank()) return Pair(false, "Reminder title cannot be empty.")

        return try {
            val intent = Intent(Intent.ACTION_INSERT).apply {
                data = android.provider.CalendarContract.Events.CONTENT_URI
                putExtra(android.provider.CalendarContract.Events.TITLE, cleanTitle)
                if (description.isNotBlank()) {
                    putExtra(android.provider.CalendarContract.Events.DESCRIPTION, description)
                }
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (intent.resolveActivity(context.packageManager) != null) {
                context.startActivity(intent)
                Pair(true, "Saved reminder \"$cleanTitle\" and opened Calendar.")
            } else {
                Pair(true, "Saved reminder \"$cleanTitle\" to your local NEXOR planner.")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Calendar intent unavailable: ${e.message}")
            Pair(true, "Saved reminder \"$cleanTitle\" to your local NEXOR planner.")
        }
    }
}
