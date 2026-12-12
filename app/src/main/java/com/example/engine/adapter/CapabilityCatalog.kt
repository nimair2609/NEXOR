package com.example.engine.adapter

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import com.example.alarm.NexorAlarmScheduler
import com.example.data.repository.AlarmReminderRepository
import com.example.data.repository.MemoryRepository
import com.example.data.repository.NexorPreferencesRepository
import com.example.data.repository.NoteRepository
import com.example.data.repository.NotificationRepository
import com.example.engine.control.PhoneControlEngine
import com.example.engine.control.WhatsAppController
import com.example.engine.search.InternetSearchEngine
import com.example.engine.task.CapabilityAvailability
import com.example.engine.task.CapabilityCategory
import com.example.engine.task.CapabilityDescriptor
import com.example.engine.task.CapabilityRegistry
import com.example.engine.task.TaskRiskLevel
import com.example.engine.task.VerificationMode
import com.example.media.MusicPlayerController
import com.example.media.YouTubeIframeController
import com.example.security.ScreenControlManager
import com.example.service.NexorAccessibilityService
import com.example.telecom.CallManager

/**
 * Registers all built-in NEXOR Android execution capabilities and their runtime probes.
 * New domains/adapters can be added cleanly without rewriting the central orchestrator.
 */
object CapabilityCatalog {

    fun buildDefaultRegistry(
        context: Context,
        phoneControl: PhoneControlEngine,
        whatsAppController: WhatsAppController,
        noteRepository: NoteRepository,
        memoryRepository: MemoryRepository,
        notificationRepository: NotificationRepository? = null,
        internetSearchEngine: InternetSearchEngine? = null,
        preferencesRepository: NexorPreferencesRepository? = null,
        callManager: CallManager? = null,
        musicPlayerController: MusicPlayerController? = null,
        alarmReminderRepository: AlarmReminderRepository? = null,
        nexorAlarmScheduler: NexorAlarmScheduler? = null,
        youTubeIframeController: YouTubeIframeController? = null,
        screenControlManager: ScreenControlManager? = null
    ): CapabilityRegistry {
        val registry = CapabilityRegistry()

        val telecomContacts = TelecomContactsAdapter(context, phoneControl, callManager)
        val mediaSystem = MediaSystemAdapter(
            context = context,
            phoneControl = phoneControl,
            musicPlayerController = musicPlayerController,
            youTubeIframeController = youTubeIframeController,
            screenControlManager = screenControlManager ?: ScreenControlManager(context)
        )
        val calendarAlarm = CalendarAlarmAdapter(
            context = context,
            phoneControl = phoneControl,
            noteRepository = noteRepository,
            alarmReminderRepository = alarmReminderRepository,
            nexorAlarmScheduler = nexorAlarmScheduler
        )
        val messagingNotif = MessagingNotificationAdapter(
            phoneControl = phoneControl,
            whatsAppController = whatsAppController,
            notificationRepository = notificationRepository,
            androidContext = context
        )
        val filesCameraNav = FilesCameraNavAdapter(
            context = context,
            phoneControl = phoneControl,
            noteRepository = noteRepository,
            memoryRepository = memoryRepository,
            internetSearchEngine = internetSearchEngine,
            preferencesRepository = preferencesRepository
        )
        val accessibilityAdapter = AccessibilityUiAdapter(context, phoneControl)

        registry.registerAll(
            listOf(
                // --- Contacts & Telecom ---
                CapabilityDescriptor(
                    id = "contacts.find",
                    category = CapabilityCategory.CONTACTS,
                    description = "Look up a contact's display name and phone number by name",
                    parameterSchema = mapOf("query" to "string"),
                    requiredPermissions = listOf(Manifest.permission.READ_CONTACTS),
                    riskLevel = TaskRiskLevel.MEDIUM,
                    verificationMode = VerificationMode.OS_STATE_QUERY,
                    adapter = telecomContacts
                ),
                CapabilityDescriptor(
                    id = "contacts.create",
                    category = CapabilityCategory.CONTACTS,
                    description = "Create a new contact entry with name and phone number",
                    parameterSchema = mapOf("name" to "string", "phoneNumber" to "string"),
                    requiredPermissions = listOf(Manifest.permission.WRITE_CONTACTS, Manifest.permission.READ_CONTACTS),
                    riskLevel = TaskRiskLevel.MEDIUM,
                    verificationMode = VerificationMode.OS_STATE_QUERY,
                    adapter = telecomContacts
                ),
                CapabilityDescriptor(
                    id = "contacts.toggle_favourite",
                    category = CapabilityCategory.CONTACTS,
                    description = "Star or unstar a contact in Favourites",
                    parameterSchema = mapOf("contact" to "string", "starred" to "boolean"),
                    requiredPermissions = listOf(Manifest.permission.WRITE_CONTACTS, Manifest.permission.READ_CONTACTS),
                    riskLevel = TaskRiskLevel.MEDIUM,
                    verificationMode = VerificationMode.OS_STATE_QUERY,
                    adapter = telecomContacts
                ),
                CapabilityDescriptor(
                    id = "telecom.place_call",
                    category = CapabilityCategory.TELECOM,
                    description = "Place an outgoing voice call to a contact or phone number",
                    parameterSchema = mapOf("contact" to "string", "phoneNumber" to "string"),
                    requiredPermissions = listOf(Manifest.permission.CALL_PHONE),
                    riskLevel = TaskRiskLevel.HIGH,
                    isExternallyVisibleSideEffect = true,
                    verificationMode = VerificationMode.CALLBACK_OBSERVATION,
                    fallbackCapabilityId = "telecom.dial_number",
                    adapter = telecomContacts
                ),
                CapabilityDescriptor(
                    id = "telecom.dial_number",
                    category = CapabilityCategory.TELECOM,
                    description = "Open the phone dialer prefilled with a contact number",
                    parameterSchema = mapOf("phoneNumber" to "string", "contact" to "string"),
                    riskLevel = TaskRiskLevel.LOW,
                    verificationMode = VerificationMode.INTENT_HANDOFF_ONLY,
                    adapter = telecomContacts
                ),
                CapabilityDescriptor(
                    id = "telecom.answer_call",
                    category = CapabilityCategory.TELECOM,
                    description = "Answer a ringing incoming call",
                    riskLevel = TaskRiskLevel.HIGH,
                    isExternallyVisibleSideEffect = true,
                    verificationMode = VerificationMode.CALLBACK_OBSERVATION,
                    adapter = telecomContacts
                ),
                CapabilityDescriptor(
                    id = "telecom.end_call",
                    category = CapabilityCategory.TELECOM,
                    description = "Disconnect the active call",
                    riskLevel = TaskRiskLevel.HIGH,
                    isExternallyVisibleSideEffect = true,
                    verificationMode = VerificationMode.CALLBACK_OBSERVATION,
                    adapter = telecomContacts
                ),
                CapabilityDescriptor(
                    id = "telecom.mute",
                    category = CapabilityCategory.TELECOM,
                    description = "Mute or unmute microphone on the active call",
                    parameterSchema = mapOf("muted" to "boolean"),
                    riskLevel = TaskRiskLevel.LOW,
                    verificationMode = VerificationMode.CALLBACK_OBSERVATION,
                    adapter = telecomContacts
                ),
                CapabilityDescriptor(
                    id = "telecom.speaker",
                    category = CapabilityCategory.TELECOM,
                    description = "Toggle speakerphone on the active call",
                    parameterSchema = mapOf("enabled" to "boolean"),
                    riskLevel = TaskRiskLevel.LOW,
                    verificationMode = VerificationMode.CALLBACK_OBSERVATION,
                    adapter = telecomContacts
                ),
                CapabilityDescriptor(
                    id = "telecom.hold",
                    category = CapabilityCategory.TELECOM,
                    description = "Hold or resume the active call",
                    riskLevel = TaskRiskLevel.LOW,
                    verificationMode = VerificationMode.CALLBACK_OBSERVATION,
                    adapter = telecomContacts
                ),

                // --- Apps, Media & System ---
                CapabilityDescriptor(
                    id = "apps.launch",
                    category = CapabilityCategory.APPS,
                    description = "Open an installed application by name",
                    parameterSchema = mapOf("appName" to "string"),
                    riskLevel = TaskRiskLevel.LOW,
                    verificationMode = VerificationMode.INTENT_HANDOFF_ONLY,
                    adapter = mediaSystem
                ),
                CapabilityDescriptor(
                    id = "media.play_music",
                    category = CapabilityCategory.MEDIA,
                    description = "Search or play music/song/playlist via installed music app",
                    parameterSchema = mapOf("query" to "string"),
                    riskLevel = TaskRiskLevel.LOW,
                    verificationMode = VerificationMode.OS_STATE_QUERY,
                    adapter = mediaSystem
                ),
                CapabilityDescriptor(
                    id = "media.control",
                    category = CapabilityCategory.MEDIA,
                    description = "Control active media playback (PLAY, PAUSE, NEXT, PREVIOUS, STOP)",
                    parameterSchema = mapOf("command" to "PLAY|PAUSE|NEXT|PREVIOUS|STOP"),
                    riskLevel = TaskRiskLevel.LOW,
                    verificationMode = VerificationMode.OS_STATE_QUERY,
                    adapter = mediaSystem
                ),
                CapabilityDescriptor(
                    id = "media.youtube_play",
                    category = CapabilityCategory.MEDIA,
                    description = "Play a song or video inside NEXOR's embedded YouTube IFrame Player API view",
                    parameterSchema = mapOf("query" to "string", "url" to "string"),
                    riskLevel = TaskRiskLevel.LOW,
                    verificationMode = VerificationMode.CALLBACK_OBSERVATION,
                    adapter = mediaSystem
                ),
                CapabilityDescriptor(
                    id = "media.shuffle",
                    category = CapabilityCategory.MEDIA,
                    description = "Toggle or set music shuffle mode",
                    parameterSchema = mapOf("state" to "ON|OFF|TOGGLE"),
                    riskLevel = TaskRiskLevel.LOW,
                    verificationMode = VerificationMode.OS_STATE_QUERY,
                    adapter = mediaSystem
                ),
                CapabilityDescriptor(
                    id = "media.repeat",
                    category = CapabilityCategory.MEDIA,
                    description = "Set music repeat mode (OFF, ONE, ALL, CYCLE)",
                    parameterSchema = mapOf("mode" to "OFF|ONE|ALL|CYCLE"),
                    riskLevel = TaskRiskLevel.LOW,
                    verificationMode = VerificationMode.OS_STATE_QUERY,
                    adapter = mediaSystem
                ),
                CapabilityDescriptor(
                    id = "system.lock_screen",
                    category = CapabilityCategory.SYSTEM,
                    description = "Lock device screen using Accessibility global lock or active Device Admin",
                    riskLevel = TaskRiskLevel.MEDIUM,
                    verificationMode = VerificationMode.CALLBACK_OBSERVATION,
                    adapter = mediaSystem
                ),
                CapabilityDescriptor(
                    id = "system.wake_screen",
                    category = CapabilityCategory.SYSTEM,
                    description = "Wake device display using Android PowerManager within OS limits",
                    riskLevel = TaskRiskLevel.LOW,
                    verificationMode = VerificationMode.OS_STATE_QUERY,
                    adapter = mediaSystem
                ),
                CapabilityDescriptor(
                    id = "system.unlock_assist",
                    category = CapabilityCategory.SYSTEM,
                    description = "Trigger OS Keyguard authentication prompt (PIN/pattern/biometric) cleanly",
                    riskLevel = TaskRiskLevel.MEDIUM,
                    verificationMode = VerificationMode.CALLBACK_OBSERVATION,
                    adapter = mediaSystem
                ),
                CapabilityDescriptor(
                    id = "system.volume",
                    category = CapabilityCategory.SYSTEM,
                    description = "Adjust media volume (UP, DOWN, MUTE, UNMUTE, or percent 0-100)",
                    parameterSchema = mapOf("direction" to "UP|DOWN|MUTE|UNMUTE", "percent" to "int"),
                    riskLevel = TaskRiskLevel.LOW,
                    verificationMode = VerificationMode.OS_STATE_QUERY,
                    adapter = mediaSystem
                ),
                CapabilityDescriptor(
                    id = "system.brightness",
                    category = CapabilityCategory.SYSTEM,
                    description = "Adjust screen brightness or open Display settings",
                    parameterSchema = mapOf("direction" to "UP|DOWN|MAX|MIN", "percent" to "int"),
                    riskLevel = TaskRiskLevel.MEDIUM,
                    verificationMode = VerificationMode.OS_STATE_QUERY,
                    adapter = mediaSystem
                ),
                CapabilityDescriptor(
                    id = "system.flashlight",
                    category = CapabilityCategory.SYSTEM,
                    description = "Turn device flashlight ON or OFF",
                    parameterSchema = mapOf("state" to "ON|OFF"),
                    riskLevel = TaskRiskLevel.LOW,
                    verificationMode = VerificationMode.OS_STATE_QUERY,
                    adapter = mediaSystem,
                    deviceAvailabilityProbe = { ctx ->
                        val cm = ctx.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
                        val hasFlash = try {
                            cm?.cameraIdList?.any {
                                cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                            } == true
                        } catch (_: Exception) {
                            ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_FLASH)
                        }
                        if (hasFlash) CapabilityAvailability.AVAILABLE else CapabilityAvailability.UNAVAILABLE_ON_DEVICE
                    }
                ),
                CapabilityDescriptor(
                    id = "system.open_settings",
                    category = CapabilityCategory.SYSTEM,
                    description = "Open Android Settings screens (WIFI, BLUETOOTH, BATTERY, SOUND, DISPLAY, APPS, MAIN)",
                    parameterSchema = mapOf("type" to "WIFI|BLUETOOTH|BATTERY|SOUND|DISPLAY|APPS|AIRPLANE|MAIN"),
                    riskLevel = TaskRiskLevel.LOW,
                    verificationMode = VerificationMode.INTENT_HANDOFF_ONLY,
                    adapter = mediaSystem
                ),
                CapabilityDescriptor(
                    id = "system.status",
                    category = CapabilityCategory.SYSTEM,
                    description = "Read battery, network, hardware specs, time, date, or airplane status",
                    parameterSchema = mapOf("kind" to "BATTERY|NETWORK|DEVICE|TIME|DATE|AIRPLANE|ALL"),
                    riskLevel = TaskRiskLevel.LOW,
                    verificationMode = VerificationMode.OS_STATE_QUERY,
                    adapter = mediaSystem
                ),

                // --- Calendar, Alarms & Reminders ---
                CapabilityDescriptor(
                    id = "calendar.get_agenda",
                    category = CapabilityCategory.CALENDAR,
                    description = "Check today's, tomorrow's, or weekly schedule and reminders",
                    parameterSchema = mapOf("dayHint" to "TODAY|TOMORROW|WEEK"),
                    riskLevel = TaskRiskLevel.LOW,
                    verificationMode = VerificationMode.OS_STATE_QUERY,
                    adapter = calendarAlarm
                ),
                CapabilityDescriptor(
                    id = "calendar.create_event",
                    category = CapabilityCategory.CALENDAR,
                    description = "Create a calendar event or scheduled reminder",
                    parameterSchema = mapOf("title" to "string", "timeHint" to "string"),
                    riskLevel = TaskRiskLevel.MEDIUM,
                    verificationMode = VerificationMode.OS_STATE_QUERY,
                    adapter = calendarAlarm
                ),
                CapabilityDescriptor(
                    id = "calendar.create_reminder",
                    category = CapabilityCategory.ALARMS_REMINDERS,
                    description = "Save a time-bound reminder to NEXOR planner & Calendar",
                    parameterSchema = mapOf("title" to "string", "timeHint" to "string"),
                    riskLevel = TaskRiskLevel.MEDIUM,
                    verificationMode = VerificationMode.LOCAL_DB_READBACK,
                    adapter = calendarAlarm
                ),
                CapabilityDescriptor(
                    id = "calendar.open",
                    category = CapabilityCategory.CALENDAR,
                    description = "Open the device Calendar app",
                    riskLevel = TaskRiskLevel.LOW,
                    verificationMode = VerificationMode.INTENT_HANDOFF_ONLY,
                    adapter = calendarAlarm
                ),
                CapabilityDescriptor(
                    id = "alarm.set",
                    category = CapabilityCategory.ALARMS_REMINDERS,
                    description = "Schedule a persistent alarm in Room & AlarmManager",
                    parameterSchema = mapOf("hour" to "0..23", "minute" to "0..59", "label" to "string", "timeHint" to "string"),
                    requiredPermissions = listOf(Manifest.permission.SET_ALARM),
                    riskLevel = TaskRiskLevel.LOW,
                    verificationMode = VerificationMode.LOCAL_DB_READBACK,
                    adapter = calendarAlarm
                ),
                CapabilityDescriptor(
                    id = "alarm.list",
                    category = CapabilityCategory.ALARMS_REMINDERS,
                    description = "List saved NEXOR alarms",
                    riskLevel = TaskRiskLevel.LOW,
                    verificationMode = VerificationMode.LOCAL_DB_READBACK,
                    adapter = calendarAlarm
                ),
                CapabilityDescriptor(
                    id = "alarm.cancel",
                    category = CapabilityCategory.ALARMS_REMINDERS,
                    description = "Cancel an active NEXOR alarm",
                    parameterSchema = mapOf("id" to "long", "query" to "string"),
                    riskLevel = TaskRiskLevel.MEDIUM,
                    verificationMode = VerificationMode.LOCAL_DB_READBACK,
                    adapter = calendarAlarm
                ),
                CapabilityDescriptor(
                    id = "alarm.snooze",
                    category = CapabilityCategory.ALARMS_REMINDERS,
                    description = "Snooze an alarm by 10 minutes",
                    parameterSchema = mapOf("minutes" to "int"),
                    riskLevel = TaskRiskLevel.LOW,
                    verificationMode = VerificationMode.LOCAL_DB_READBACK,
                    adapter = calendarAlarm
                ),
                CapabilityDescriptor(
                    id = "reminder.create",
                    category = CapabilityCategory.ALARMS_REMINDERS,
                    description = "Schedule a persistent encrypted reminder with AlarmManager",
                    parameterSchema = mapOf("title" to "string", "timeHint" to "string", "triggerAtMillis" to "long"),
                    riskLevel = TaskRiskLevel.LOW,
                    verificationMode = VerificationMode.LOCAL_DB_READBACK,
                    adapter = calendarAlarm
                ),
                CapabilityDescriptor(
                    id = "reminder.list",
                    category = CapabilityCategory.ALARMS_REMINDERS,
                    description = "List scheduled NEXOR reminders",
                    riskLevel = TaskRiskLevel.LOW,
                    verificationMode = VerificationMode.LOCAL_DB_READBACK,
                    adapter = calendarAlarm
                ),
                CapabilityDescriptor(
                    id = "reminder.delete",
                    category = CapabilityCategory.ALARMS_REMINDERS,
                    description = "Delete a scheduled NEXOR reminder",
                    parameterSchema = mapOf("id" to "long", "query" to "string"),
                    riskLevel = TaskRiskLevel.MEDIUM,
                    verificationMode = VerificationMode.LOCAL_DB_READBACK,
                    adapter = calendarAlarm
                ),
                CapabilityDescriptor(
                    id = "alarm.show",
                    category = CapabilityCategory.ALARMS_REMINDERS,
                    description = "Show existing alarms in NEXOR or Clock app",
                    riskLevel = TaskRiskLevel.LOW,
                    verificationMode = VerificationMode.LOCAL_DB_READBACK,
                    adapter = calendarAlarm
                ),
                CapabilityDescriptor(
                    id = "alarm.set_timer",
                    category = CapabilityCategory.ALARMS_REMINDERS,
                    description = "Start a countdown timer in seconds",
                    parameterSchema = mapOf("seconds" to "int", "label" to "string"),
                    requiredPermissions = listOf(Manifest.permission.SET_ALARM),
                    riskLevel = TaskRiskLevel.LOW,
                    verificationMode = VerificationMode.INTENT_HANDOFF_ONLY,
                    adapter = calendarAlarm
                ),

                // --- Messaging & Notifications ---
                CapabilityDescriptor(
                    id = "messaging.send_whatsapp",
                    category = CapabilityCategory.MESSAGING,
                    description = "Draft and send a confirmed WhatsApp message to a contact",
                    parameterSchema = mapOf("recipient" to "string", "message" to "string", "tone" to "string"),
                    riskLevel = TaskRiskLevel.HIGH,
                    isExternallyVisibleSideEffect = true,
                    verificationMode = VerificationMode.INTENT_HANDOFF_ONLY,
                    adapter = messagingNotif
                ),
                CapabilityDescriptor(
                    id = "messaging.send_sms",
                    category = CapabilityCategory.MESSAGING,
                    description = "Prepare an SMS message draft in Android Messages",
                    parameterSchema = mapOf("recipient" to "string", "phoneNumber" to "string", "message" to "string"),
                    riskLevel = TaskRiskLevel.HIGH,
                    isExternallyVisibleSideEffect = true,
                    verificationMode = VerificationMode.INTENT_HANDOFF_ONLY,
                    adapter = messagingNotif
                ),
                CapabilityDescriptor(
                    id = "messaging.open_whatsapp_chat",
                    category = CapabilityCategory.MESSAGING,
                    description = "Open WhatsApp conversation view",
                    parameterSchema = mapOf("recipient" to "string"),
                    riskLevel = TaskRiskLevel.LOW,
                    verificationMode = VerificationMode.INTENT_HANDOFF_ONLY,
                    adapter = messagingNotif
                ),
                CapabilityDescriptor(
                    id = "notifications.read",
                    category = CapabilityCategory.NOTIFICATIONS,
                    description = "Read recent device notifications",
                    riskLevel = TaskRiskLevel.MEDIUM,
                    verificationMode = VerificationMode.LOCAL_DB_READBACK,
                    adapter = messagingNotif
                ),
                CapabilityDescriptor(
                    id = "notifications.read_whatsapp_sender",
                    category = CapabilityCategory.NOTIFICATIONS,
                    description = "Read unread WhatsApp messages from a specific sender or list unread overview",
                    parameterSchema = mapOf("sender" to "string"),
                    riskLevel = TaskRiskLevel.MEDIUM,
                    verificationMode = VerificationMode.LOCAL_DB_READBACK,
                    adapter = messagingNotif
                ),
                CapabilityDescriptor(
                    id = "notifications.summarize_whatsapp",
                    category = CapabilityCategory.NOTIFICATIONS,
                    description = "Summarize all unread WhatsApp messages",
                    riskLevel = TaskRiskLevel.MEDIUM,
                    verificationMode = VerificationMode.LOCAL_DB_READBACK,
                    adapter = messagingNotif
                ),
                CapabilityDescriptor(
                    id = "notifications.reply_active",
                    category = CapabilityCategory.NOTIFICATIONS,
                    description = "Reply inline using an active notification's RemoteInput PendingIntent",
                    parameterSchema = mapOf("recipient" to "string", "message" to "string", "notificationKey" to "string"),
                    riskLevel = TaskRiskLevel.HIGH,
                    isExternallyVisibleSideEffect = true,
                    verificationMode = VerificationMode.CALLBACK_OBSERVATION,
                    adapter = messagingNotif
                ),
                CapabilityDescriptor(
                    id = "notifications.next",
                    category = CapabilityCategory.NOTIFICATIONS,
                    description = "Advance and read the next chronological unread notification in queue",
                    riskLevel = TaskRiskLevel.LOW,
                    verificationMode = VerificationMode.LOCAL_DB_READBACK,
                    adapter = messagingNotif
                ),
                CapabilityDescriptor(
                    id = "notifications.read_full",
                    category = CapabilityCategory.NOTIFICATIONS,
                    description = "Read the complete active notification or conversation thread",
                    riskLevel = TaskRiskLevel.LOW,
                    verificationMode = VerificationMode.LOCAL_DB_READBACK,
                    adapter = messagingNotif
                ),
                CapabilityDescriptor(
                    id = "notifications.stop_reading",
                    category = CapabilityCategory.NOTIFICATIONS,
                    description = "Stop notification reading queue and release focus cleanly",
                    riskLevel = TaskRiskLevel.LOW,
                    verificationMode = VerificationMode.LOCAL_DB_READBACK,
                    adapter = messagingNotif
                ),

                // --- Browser, Maps, Camera, Files & Memory ---
                CapabilityDescriptor(
                    id = "browser.open_website",
                    category = CapabilityCategory.BROWSER_SEARCH,
                    description = "Open a safe https:// or http:// URL in browser",
                    parameterSchema = mapOf("url" to "string"),
                    riskLevel = TaskRiskLevel.LOW,
                    verificationMode = VerificationMode.INTENT_HANDOFF_ONLY,
                    adapter = filesCameraNav
                ),
                CapabilityDescriptor(
                    id = "browser.web_search",
                    category = CapabilityCategory.BROWSER_SEARCH,
                    description = "Run a live web, news, weather, or YouTube search",
                    parameterSchema = mapOf("query" to "string"),
                    riskLevel = TaskRiskLevel.LOW,
                    verificationMode = VerificationMode.OS_STATE_QUERY,
                    adapter = filesCameraNav
                ),
                CapabilityDescriptor(
                    id = "navigation.maps",
                    category = CapabilityCategory.LOCATION_NAV,
                    description = "Launch Google Maps navigation to a destination",
                    parameterSchema = mapOf("destination" to "string"),
                    riskLevel = TaskRiskLevel.LOW,
                    verificationMode = VerificationMode.INTENT_HANDOFF_ONLY,
                    adapter = filesCameraNav
                ),
                CapabilityDescriptor(
                    id = "camera.open",
                    category = CapabilityCategory.CAMERA,
                    description = "Open device Camera for photo or video capture",
                    parameterSchema = mapOf("mode" to "PHOTO|VIDEO"),
                    riskLevel = TaskRiskLevel.LOW,
                    verificationMode = VerificationMode.INTENT_HANDOFF_ONLY,
                    adapter = filesCameraNav
                ),
                CapabilityDescriptor(
                    id = "files.open_picker_info",
                    category = CapabilityCategory.FILES,
                    description = "Open system document picker for safe file selection",
                    parameterSchema = mapOf("mimeType" to "string"),
                    riskLevel = TaskRiskLevel.LOW,
                    verificationMode = VerificationMode.INTENT_HANDOFF_ONLY,
                    adapter = filesCameraNav
                ),
                CapabilityDescriptor(
                    id = "memory.save_note",
                    category = CapabilityCategory.MEMORY_NOTES,
                    description = "Save a personal note in encrypted Room database",
                    parameterSchema = mapOf("title" to "string", "content" to "string"),
                    riskLevel = TaskRiskLevel.LOW,
                    verificationMode = VerificationMode.LOCAL_DB_READBACK,
                    adapter = filesCameraNav
                ),
                CapabilityDescriptor(
                    id = "memory.read_notes",
                    category = CapabilityCategory.MEMORY_NOTES,
                    description = "Read saved personal notes",
                    riskLevel = TaskRiskLevel.LOW,
                    verificationMode = VerificationMode.LOCAL_DB_READBACK,
                    adapter = filesCameraNav
                ),
                CapabilityDescriptor(
                    id = "memory.create_task",
                    category = CapabilityCategory.MEMORY_NOTES,
                    description = "Add a to-do task with optional deadline and priority",
                    parameterSchema = mapOf("title" to "string", "deadline" to "string", "priority" to "HIGH|MEDIUM"),
                    riskLevel = TaskRiskLevel.LOW,
                    verificationMode = VerificationMode.LOCAL_DB_READBACK,
                    adapter = filesCameraNav
                ),
                CapabilityDescriptor(
                    id = "memory.query_tasks",
                    category = CapabilityCategory.MEMORY_NOTES,
                    description = "List pending tasks in NEXOR planner",
                    riskLevel = TaskRiskLevel.LOW,
                    verificationMode = VerificationMode.LOCAL_DB_READBACK,
                    adapter = filesCameraNav
                ),
                CapabilityDescriptor(
                    id = "memory.complete_task",
                    category = CapabilityCategory.MEMORY_NOTES,
                    description = "Mark a task completed",
                    parameterSchema = mapOf("title" to "string"),
                    riskLevel = TaskRiskLevel.LOW,
                    verificationMode = VerificationMode.LOCAL_DB_READBACK,
                    adapter = filesCameraNav
                ),
                CapabilityDescriptor(
                    id = "memory.save_memory",
                    category = CapabilityCategory.MEMORY_NOTES,
                    description = "Save a long-term personal preference/fact in encrypted memory",
                    parameterSchema = mapOf("category" to "string", "title" to "string", "content" to "string"),
                    riskLevel = TaskRiskLevel.MEDIUM,
                    verificationMode = VerificationMode.LOCAL_DB_READBACK,
                    adapter = filesCameraNav
                ),
                CapabilityDescriptor(
                    id = "memory.manage_setting",
                    category = CapabilityCategory.SYSTEM,
                    description = "Toggle a NEXOR internal setting",
                    parameterSchema = mapOf("preference" to "string", "value" to "ON|OFF"),
                    riskLevel = TaskRiskLevel.MEDIUM,
                    verificationMode = VerificationMode.LOCAL_DB_READBACK,
                    adapter = filesCameraNav
                ),

                // --- Accessibility ---
                CapabilityDescriptor(
                    id = "accessibility.global_nav",
                    category = CapabilityCategory.ACCESSIBILITY,
                    description = "Navigate system UI (HOME, BACK, RECENTS, NOTIFICATIONS)",
                    parameterSchema = mapOf("target" to "HOME|BACK|RECENTS|NOTIFICATIONS"),
                    requiresSpecialAccess = "NEXOR Accessibility Service",
                    minSdk = Build.VERSION_CODES.N,
                    riskLevel = TaskRiskLevel.LOW,
                    verificationMode = VerificationMode.CALLBACK_OBSERVATION,
                    adapter = accessibilityAdapter
                ),
                CapabilityDescriptor(
                    id = "accessibility.ui_interact",
                    category = CapabilityCategory.ACCESSIBILITY,
                    description = "Perform user-authorized screen navigation actions when Accessibility UI mode is enabled",
                    parameterSchema = mapOf("action" to "string"),
                    requiresSpecialAccess = "NEXOR Accessibility Service",
                    riskLevel = TaskRiskLevel.MEDIUM,
                    verificationMode = VerificationMode.CALLBACK_OBSERVATION,
                    adapter = accessibilityAdapter,
                    deviceAvailabilityProbe = { ctx ->
                        if (NexorAccessibilityService.isEnabledInSystemSettings(ctx)) {
                            CapabilityAvailability.AVAILABLE
                        } else {
                            CapabilityAvailability.NEEDS_SPECIAL_ACCESS
                        }
                    }
                )
            )
        )
        return registry
    }
}
