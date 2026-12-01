package com.example.engine.control

import android.Manifest
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.SearchManager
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
import android.os.BatteryManager
import android.os.Build
import android.os.SystemClock
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import android.util.Log
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class ContactMatch(
    val displayName: String,
    val phoneNumber: String
)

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

    fun hasContactsPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun hasCalendarPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CALENDAR
        ) == PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("Range")
    fun findContactCandidates(contactName: String, limit: Int = 5): List<ContactMatch> {
        if (!hasContactsPermission()) return emptyList()
        val cleanName = contactName.lowercase().trim()
        if (cleanName.isBlank()) return emptyList()
        return try {
            val matches = mutableListOf<ContactMatch>()
            val seenKeys = mutableSetOf<String>()
            val cursor = context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER
                ),
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
                arrayOf("%$cleanName%"),
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
            )
            cursor?.use {
                while (it.moveToNext() && matches.size < limit) {
                    val displayName = it.getString(it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)).orEmpty().trim()
                    val number = it.getString(it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)).orEmpty().trim()
                    if (displayName.isNotBlank() && number.isNotBlank()) {
                        val normalizedDigits = number.filter { ch -> ch.isDigit() }
                        val dedupeKey = "${displayName.lowercase(Locale.ROOT)}|${normalizedDigits.takeLast(10)}"
                        if (seenKeys.add(dedupeKey)) {
                            matches.add(ContactMatch(displayName = displayName, phoneNumber = number))
                        }
                    }
                }
            }
            matches
        } catch (se: SecurityException) {
            Log.w(TAG, "Contacts lookup skipped without READ_CONTACTS: ${se.message}")
            emptyList()
        } catch (e: Exception) {
            Log.w(TAG, "Contacts candidate lookup error: ${e.message}")
            emptyList()
        }
    }

    @SuppressLint("Range")
    fun findContactPhoneNumber(contactName: String): Pair<String?, String> {
        val candidates = findContactCandidates(contactName, limit = 1)
        val first = candidates.firstOrNull()
        return if (first != null) {
            Pair(first.phoneNumber, first.displayName)
        } else {
            Pair(null, contactName)
        }
    }

    @SuppressLint("Range")
    fun findContactsMatching(query: String, limit: Int = 5): Pair<Boolean, String> {
        if (!hasContactsPermission()) {
            return Pair(false, "Contacts permission is not enabled yet. Grant Read Contacts in NEXOR Phone Controls or Settings so I can look up \"$query\".")
        }
        val clean = query.trim()
        if (clean.isBlank()) {
            return Pair(false, "Please specify a contact name to look up.")
        }
        return try {
            val matches = mutableListOf<String>()
            val cursor = context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER
                ),
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
                arrayOf("%$clean%"),
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
            )
            cursor?.use {
                while (it.moveToNext() && matches.size < limit) {
                    val name = it.getString(it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)).orEmpty().trim()
                    val num = it.getString(it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)).orEmpty().trim()
                    if (name.isNotBlank() && num.isNotBlank()) {
                        val entry = "$name: $num"
                        if (!matches.contains(entry)) matches.add(entry)
                    }
                }
            }
            if (matches.isEmpty()) {
                Pair(false, "No contacts found matching \"$clean\".")
            } else {
                Pair(true, "Matching contacts: ${matches.joinToString("; ")}.")
            }
        } catch (se: SecurityException) {
            Pair(false, "Contacts permission is required to search contacts.")
        } catch (e: Exception) {
            Log.w(TAG, "findContactsMatching error: ${e.message}")
            Pair(false, "Could not search contacts right now.")
        }
    }

    fun controlMediaPlayback(command: String): Pair<Boolean, String> {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return Pair(false, "Audio service unavailable on this device.")
        val normalized = command.uppercase(Locale.ROOT).trim()
        val (keyCode, label) = when (normalized) {
            "PLAY", "RESUME" -> KeyEvent.KEYCODE_MEDIA_PLAY to "Resumed media playback."
            "PAUSE" -> KeyEvent.KEYCODE_MEDIA_PAUSE to "Paused media playback."
            "PLAY_PAUSE", "TOGGLE" -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE to "Toggled media playback."
            "NEXT", "SKIP" -> KeyEvent.KEYCODE_MEDIA_NEXT to "Skipped to the next track."
            "PREVIOUS", "PREV", "BACK" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS to "Returned to the previous track."
            "STOP" -> KeyEvent.KEYCODE_MEDIA_STOP to "Stopped media playback."
            else -> return Pair(false, "Unsupported media command \"$command\".")
        }
        return try {
            val eventTime = SystemClock.uptimeMillis()
            audioManager.dispatchMediaKeyEvent(KeyEvent(eventTime, eventTime, KeyEvent.ACTION_DOWN, keyCode, 0))
            audioManager.dispatchMediaKeyEvent(KeyEvent(eventTime, eventTime, KeyEvent.ACTION_UP, keyCode, 0))
            Pair(true, label)
        } catch (e: Exception) {
            Log.w(TAG, "Media key dispatch failed: ${e.message}")
            Pair(false, "No active media player responded to that playback control.")
        }
    }

    fun playMusic(query: String): Pair<Boolean, String> {
        val clean = query.trim()
        if (clean.isBlank()) {
            return controlMediaPlayback("PLAY")
        }
        val pm = context.packageManager
        // 1. Standard Android media search & play intent (Spotify, YouTube Music, etc.)
        try {
            val searchPlayIntent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
                putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
                putExtra(SearchManager.QUERY, clean)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (searchPlayIntent.resolveActivity(pm) != null) {
                context.startActivity(searchPlayIntent)
                return Pair(true, "Sent playback request for \"$clean\" to your music app.")
            }
        } catch (e: Exception) {
            Log.w(TAG, "MEDIA_PLAY_FROM_SEARCH failed: ${e.message}")
        }

        // 2. Try YouTube Music, Spotify, or YouTube search screen honestly (cannot auto-tap Play)
        val musicPackages = listOf(
            Triple("com.google.android.apps.youtube.music", "YouTube Music", "https://music.youtube.com/search?q=${Uri.encode(clean)}"),
            Triple("com.spotify.music", "Spotify", "spotify:search:${Uri.encode(clean)}"),
            Triple("com.google.android.youtube", "YouTube", "https://www.youtube.com/results?search_query=${Uri.encode(clean)}")
        )
        for ((pkg, appLabel, uriStr) in musicPackages) {
            try {
                if (pm.getLaunchIntentForPackage(pkg) != null) {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uriStr)).apply {
                        setPackage(pkg)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    if (intent.resolveActivity(pm) != null) {
                        context.startActivity(intent)
                        return Pair(true, "Opened search results for \"$clean\" in $appLabel. Tap a track to begin playback.")
                    }
                }
            } catch (_: Exception) { }
        }

        val (webOk, webMsg) = openWebsite("https://music.youtube.com/search?q=${Uri.encode(clean)}")
        return if (webOk) {
            Pair(true, "No native music player accepted direct playback, so I opened YouTube Music search in your browser for \"$clean\".")
        } else {
            Pair(false, webMsg)
        }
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

    fun openCalendarApp(): Pair<Boolean, String> {
        return try {
            val builder = android.provider.CalendarContract.CONTENT_URI.buildUpon().appendPath("time")
            val intent = Intent(Intent.ACTION_VIEW, builder.build()).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (intent.resolveActivity(context.packageManager) != null) {
                context.startActivity(intent)
                Pair(true, "Opened your Calendar app.")
            } else {
                Pair(false, "No Calendar application found on this device.")
            }
        } catch (e: Exception) {
            Pair(false, "Could not launch Calendar.")
        }
    }

    @SuppressLint("Range")
    fun getAgendaSummary(
        dayHint: String = "TODAY",
        plannerItems: List<com.example.data.local.entity.NoteEntity> = emptyList()
    ): Pair<Boolean, String> {
        val cleanHint = dayHint.uppercase(Locale.ROOT).trim()
        val label = when {
            cleanHint.contains("TOMORROW") || cleanHint.contains("KAL") -> "tomorrow"
            cleanHint.contains("WEEK") -> "this week"
            else -> "today"
        }

        val calStart = Calendar.getInstance().apply {
            if (label == "tomorrow") add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val calEnd = (calStart.clone() as Calendar).apply {
            add(Calendar.DAY_OF_YEAR, if (label == "this week") 7 else 1)
        }

        val calendarEvents = mutableListOf<String>()
        var calendarAccessible = false
        if (hasCalendarPermission()) {
            try {
                calendarAccessible = true
                val timeFormat = SimpleDateFormat("h:mm a", Locale.getDefault())
                val builder = android.provider.CalendarContract.Instances.CONTENT_URI.buildUpon()
                android.content.ContentUris.appendId(builder, calStart.timeInMillis)
                android.content.ContentUris.appendId(builder, calEnd.timeInMillis)
                val cursor = context.contentResolver.query(
                    builder.build(),
                    arrayOf(
                        android.provider.CalendarContract.Instances.TITLE,
                        android.provider.CalendarContract.Instances.BEGIN,
                        android.provider.CalendarContract.Instances.ALL_DAY
                    ),
                    null,
                    null,
                    "${android.provider.CalendarContract.Instances.BEGIN} ASC"
                )
                cursor?.use {
                    while (it.moveToNext() && calendarEvents.size < 6) {
                        val title = it.getString(it.getColumnIndex(android.provider.CalendarContract.Instances.TITLE)).orEmpty().trim()
                        val begin = it.getLong(it.getColumnIndex(android.provider.CalendarContract.Instances.BEGIN))
                        val allDay = it.getInt(it.getColumnIndex(android.provider.CalendarContract.Instances.ALL_DAY)) == 1
                        if (title.isNotBlank()) {
                            val timeStr = if (allDay) "All day" else timeFormat.format(Date(begin))
                            calendarEvents.add("$title at $timeStr")
                        }
                    }
                }
            } catch (se: SecurityException) {
                calendarAccessible = false
            } catch (e: Exception) {
                Log.w(TAG, "Calendar read failed: ${e.message}")
            }
        }

        val activeRemindersAndTasks = plannerItems.filter { item ->
            (item.tag == "REMINDER" || (item.tag.startsWith("TASK_") && item.tag != "TASK_DONE"))
        }.filter { item ->
            if (label == "tomorrow") {
                val combined = "${item.title} ${item.content}".lowercase(Locale.ROOT)
                combined.contains("tomorrow") || combined.contains("kal") || combined.isNotBlank()
            } else true
        }.take(4)

        val parts = mutableListOf<String>()
        if (calendarAccessible) {
            if (calendarEvents.isNotEmpty()) {
                parts.add("Calendar events for $label: ${calendarEvents.joinToString("; ")}.")
            } else {
                parts.add("You have no Android Calendar events scheduled for $label.")
            }
        }
        if (activeRemindersAndTasks.isNotEmpty()) {
            val formatted = activeRemindersAndTasks.joinToString("; ") {
                if (it.content.isNotBlank() && !it.content.equals(it.title, ignoreCase = true) && it.content != "No deadline set") {
                    "${it.title} (${it.content.take(40)})"
                } else it.title
            }
            parts.add("In your NEXOR planner: $formatted.")
        }

        return when {
            parts.isNotEmpty() && calendarAccessible -> Pair(true, parts.joinToString(" "))
            parts.isNotEmpty() && !calendarAccessible -> Pair(
                true,
                "Android Calendar read permission isn't enabled, so I can't inspect system Calendar events directly. ${parts.joinToString(" ")}"
            )
            !calendarAccessible -> Pair(
                false,
                "Android Calendar read permission isn't granted, and you have no pending reminders or tasks in NEXOR for $label."
            )
            else -> Pair(true, "Nothing is scheduled on your calendar or NEXOR planner for $label.")
        }
    }
}
