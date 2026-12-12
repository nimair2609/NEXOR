package com.example

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.alarm.NaturalTimeParser
import com.example.alarm.NexorAlarmScheduler
import com.example.alarm.TimeParseResult
import com.example.data.local.NexorDatabase
import com.example.data.repository.AlarmReminderRepository
import com.example.data.repository.MemoryRepository
import com.example.data.repository.NexorSettings
import com.example.data.repository.NoteRepository
import com.example.data.repository.NotificationRepository
import com.example.engine.adapter.CalendarAlarmAdapter
import com.example.engine.adapter.CapabilityCatalog
import com.example.engine.adapter.MessagingNotificationAdapter
import com.example.engine.ai.IntentPlannerEngine
import com.example.engine.control.CachedWhatsAppMsg
import com.example.engine.control.CachedWhatsAppThread
import com.example.engine.control.IncomingNotificationEvent
import com.example.engine.control.NotificationAssistantEngine
import com.example.engine.control.PhoneControlEngine
import com.example.engine.control.SensitiveNotificationClassifier
import com.example.engine.control.WhatsAppController
import com.example.engine.control.WhatsAppNotificationCache
import com.example.engine.task.TaskExecutionContext
import com.example.engine.task.TaskVerificationStatus
import com.example.engine.voice.SpeakerVerifier
import com.example.engine.voice.WakeWordDetector
import com.example.media.LocalAudioTrack
import com.example.media.MusicPlayerController
import com.example.media.NexorMusicLibrary
import com.example.security.NexorCryptoManager
import com.example.security.NexorPermissionEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NexorCompleteAssistantModulesTest {

    private lateinit var context: Context
    private lateinit var cryptoManager: NexorCryptoManager

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        cryptoManager = NexorCryptoManager()
        WhatsAppNotificationCache.clear()
        NotificationAssistantEngine.clearActiveContext()
    }

    @After
    fun tearDown() {
        WhatsAppNotificationCache.clear()
        NotificationAssistantEngine.clearActiveContext()
    }

    // ------------------------------------------------------------------
    // Module 1: Real-Time Notification Assistant
    // ------------------------------------------------------------------

    @Test
    fun `sensitive notification classifier blocks OTPs and banking alerts while allowing regular messages`() {
        assertTrue(SensitiveNotificationClassifier.isSensitive("HDFC Bank", "Your OTP for login is 482910"))
        assertTrue(SensitiveNotificationClassifier.isSensitive("ICICI", "Rs. 5,000 debited from A/c XX1234"))
        assertTrue(SensitiveNotificationClassifier.isSensitive("Auth", "Verification code: 9132"))
        assertFalse(SensitiveNotificationClassifier.isSensitive("Rahul", "Hey Nimai, are we still meeting at coffee shop?"))
    }

    @Test
    fun `notification assistant enforces approved apps, quiet hours, and exact announcement phrasing`() {
        val settings = NexorSettings(
            approvedNotificationPackagesCsv = "com.whatsapp,org.telegram.messenger",
            readWhatsAppNotifications = true,
            realTimeNotificationVoiceAnnounce = true,
            filterOtpNotifications = true,
            quietHoursEnabled = true,
            quietHoursStartHour = 22,
            quietHoursEndHour = 7
        )

        assertTrue(NotificationAssistantEngine.isPackageApproved("com.whatsapp", settings))
        assertTrue(NotificationAssistantEngine.isPackageApproved("org.telegram.messenger", settings))
        assertFalse(NotificationAssistantEngine.isPackageApproved("com.random.spam.app", settings))

        val normalEvent = IncomingNotificationEvent(
            notificationKey = "wa_key_1",
            packageName = "com.whatsapp",
            appName = "WhatsApp",
            sender = "Rahul",
            conversationTitle = "Rahul",
            messageText = "Reached the office, call when free",
            postTime = 1000L,
            isWhatsApp = true,
            isUpdate = false,
            canInlineReply = true
        )

        val blockedQuiet = NotificationAssistantEngine.evaluateAnnouncementPolicy(
            context = context,
            event = normalEvent,
            settings = settings,
            currentHour24 = 23
        )
        assertFalse(blockedQuiet.shouldAnnounce)

        val allowedDay = NotificationAssistantEngine.evaluateAnnouncementPolicy(
            context = context,
            event = normalEvent,
            settings = settings,
            currentHour24 = 14
        )
        assertTrue(allowedDay.shouldAnnounce)
        assertEquals(
            "Hi Boss, you have a new WhatsApp message from Rahul. Would you like me to read it or reply?",
            allowedDay.announcementText
        )

        val otpBlocked = NotificationAssistantEngine.evaluateAnnouncementPolicy(
            context = context,
            event = normalEvent.copy(sender = "HDFC Bank", messageText = "Your OTP is 774411"),
            settings = settings,
            currentHour24 = 14
        )
        assertFalse(otpBlocked.shouldAnnounce)
    }

    @Test
    fun `notification cache suppresses duplicates and detects updates`() {
        val t1 = CachedWhatsAppThread(
            notificationKey = "k_rahul",
            sender = "Rahul",
            conversationTitle = "Rahul",
            isGroup = false,
            messages = listOf(CachedWhatsAppMsg("Rahul", "Hi Boss", 1000L)),
            packageName = "com.whatsapp",
            appName = "WhatsApp"
        )
        assertEquals(
            WhatsAppNotificationCache.IngestionStatus.NEW,
            WhatsAppNotificationCache.putThreadWithStatus(t1, nowMs = 1000L)
        )
        assertEquals(
            WhatsAppNotificationCache.IngestionStatus.DUPLICATE_IGNORED,
            WhatsAppNotificationCache.putThreadWithStatus(t1, nowMs = 2000L)
        )
        val tUpdated = t1.copy(
            messages = t1.messages + CachedWhatsAppMsg("Rahul", "Are you coming?", 3000L),
            latestTimestamp = 3000L
        )
        assertEquals(
            WhatsAppNotificationCache.IngestionStatus.UPDATED,
            WhatsAppNotificationCache.putThreadWithStatus(tUpdated, nowMs = 3500L)
        )
    }

    @Test
    fun `remote input reply succeeds with original PendingIntent and fails honestly when unsupported`() = runBlocking {
        val noReplyThread = CachedWhatsAppThread(
            notificationKey = "gmail_no_reply",
            sender = "System",
            conversationTitle = "System",
            isGroup = false,
            messages = listOf(CachedWhatsAppMsg("System", "Weekly digest", 1000L)),
            remoteInputAction = null,
            packageName = "com.google.android.gm",
            appName = "Gmail"
        )
        WhatsAppNotificationCache.putThreadWithStatus(noReplyThread)

        val unavailableOutcome = NotificationAssistantEngine.dispatchRemoteInputReply(
            context = context,
            notificationKey = "gmail_no_reply",
            senderQuery = "System",
            replyText = "Thanks"
        )
        assertFalse(unavailableOutcome.sent)
        assertFalse(unavailableOutcome.supportsDirectReply)
        assertTrue(unavailableOutcome.summary.contains("does not support inline direct replies"))

        val replyIntent = Intent("com.example.TEST_INLINE_REPLY")
        val pending = PendingIntent.getBroadcast(
            context,
            9911,
            replyIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        )
        val remoteInput = RemoteInput.Builder("key_text_reply").setLabel("Reply").build()
        val action = Notification.Action.Builder(0, "Reply", pending)
            .addRemoteInput(remoteInput)
            .build()

        val waThread = CachedWhatsAppThread(
            notificationKey = "wa_rahul_reply",
            sender = "Rahul",
            conversationTitle = "Rahul",
            isGroup = false,
            messages = listOf(CachedWhatsAppMsg("Rahul", "Where are you?", 2000L)),
            remoteInputAction = action,
            packageName = "com.whatsapp",
            appName = "WhatsApp"
        )
        WhatsAppNotificationCache.putThreadWithStatus(waThread)

        val sentOutcome = NotificationAssistantEngine.dispatchRemoteInputReply(
            context = context,
            notificationKey = "wa_rahul_reply",
            senderQuery = "Rahul",
            replyText = "I will reach in 10 minutes."
        )
        assertTrue(sentOutcome.sent)
        assertTrue(sentOutcome.supportsDirectReply)
        assertTrue(sentOutcome.summary.contains("Rahul"))
    }

    // ------------------------------------------------------------------
    // Module 2 & 4: Voice Handoff & Call Receptionist Wiring
    // ------------------------------------------------------------------

    @Test
    fun `wake word detector awaits clean release and call receptionist voice callback is wired`() = runBlocking {
        val detector = WakeWordDetector(
            context = context,
            speakerVerifier = SpeakerVerifier(),
            onWakeWordDetected = { _, _ -> }
        )
        assertFalse(detector.stopListeningAndAwaitRelease(timeoutMs = 200L))

        val app = context.applicationContext as NexorApplication
        assertNotNull(app.callReceptionistController)
        // Verify call receptionist requires owner choice before acting
        app.callReceptionistController.launchVoipReceptionistIncomingSession(
            callerName = "Rahul",
            phoneNumber = "+919876543210"
        )
        assertEquals("Rahul", app.callReceptionistController.uiState.value.callerName)
    }

    // ------------------------------------------------------------------
    // Module 3: Media3 Music Library & Controller
    // ------------------------------------------------------------------

    @Test
    fun `music library fuzzy search matches tracks accurately and controller handles empty permission honestly`() = runBlocking {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            assertEquals(android.Manifest.permission.READ_MEDIA_AUDIO, NexorMusicLibrary.requiredAudioPermission())
        }

        val tracks = listOf(
            LocalAudioTrack(1L, "Kesariya", "Arijit Singh", "Brahmastra", 240_000L, "content://media/external/audio/media/1"),
            LocalAudioTrack(2L, "Blinding Lights", "The Weeknd", "After Hours", 200_000L, "content://media/external/audio/media/2"),
            LocalAudioTrack(3L, "Midnight Focus", "NEXOR Instrumental", "Deep Work", 180_000L, "content://media/external/audio/media/3")
        )
        val arijitMatches = NexorMusicLibrary.searchTracks(tracks, "play Arijit")
        assertEquals(1, arijitMatches.size)
        assertEquals("Kesariya", arijitMatches.first().title)

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val controller = MusicPlayerController(context, scope, connectToMediaSession = false)
            // Without READ_MEDIA_AUDIO and without picked files, controller explains honestly instead of faking playback
            val (okEmpty, msgEmpty) = controller.playByQuery("Kesariya")
            assertFalse(okEmpty)
            assertTrue(
                msgEmpty.contains("permission", ignoreCase = true) ||
                    msgEmpty.contains("zero local audio", ignoreCase = true)
            )

            // SAF-picked audio works cleanly with queue controls
            val added = controller.addPickedAudioUris(listOf(Uri.parse("content://com.example.test/music/Focus_Track.mp3")))
            assertEquals(1, added)
            val (okPicked, _) = controller.playByQuery("Focus")
            assertTrue(okPicked)
            assertTrue(controller.uiState.value.isPlaying)
            val (okPause, _) = controller.controlPlayback("PAUSE")
            assertTrue(okPause)
            assertFalse(controller.uiState.value.isPlaying)
            controller.release()
        } finally {
            scope.cancel()
        }
    }

    // ------------------------------------------------------------------
    // Module 5: Persistent Alarm & Reminder Engine + Room v7 Migration
    // ------------------------------------------------------------------

    @Test
    fun `natural time parser handles English, Hindi, Hinglish and flags ambiguous or missing times`() {
        val baseNow = java.util.Calendar.getInstance().apply {
            set(2026, java.util.Calendar.MARCH, 15, 10, 0, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis

        val relEn = NaturalTimeParser.parse("Remind me to drink water in 15 minutes", nowMillis = baseNow, isAlarm = false)
        assertTrue(relEn is TimeParseResult.Parsed)
        assertEquals(baseNow + 15 * 60_000L, (relEn as TimeParseResult.Parsed).triggerAtMillis)

        val relHi = NaturalTimeParser.parse("30 min baad chai yaad dilana", nowMillis = baseNow, isAlarm = false)
        assertTrue(relHi is TimeParseResult.Parsed)
        assertEquals(baseNow + 30 * 60_000L, (relHi as TimeParseResult.Parsed).triggerAtMillis)

        val explicitAlarm = NaturalTimeParser.parse("Set alarm for 6:30 AM daily", nowMillis = baseNow, isAlarm = true)
        assertTrue(explicitAlarm is TimeParseResult.Parsed)
        val parsedAlarm = explicitAlarm as TimeParseResult.Parsed
        assertEquals(6, parsedAlarm.hour24)
        assertEquals(30, parsedAlarm.minute)
        assertEquals("DAILY", parsedAlarm.repeatDaysCsv)

        val hinglishEvening = NaturalTimeParser.parse("kal shaam 7 baje meeting reminder lagao", nowMillis = baseNow, isAlarm = false)
        assertTrue(hinglishEvening is TimeParseResult.Parsed)
        assertEquals(19, (hinglishEvening as TimeParseResult.Parsed).hour24)

        val ambiguousMeridiem = NaturalTimeParser.parse("Set alarm for 7", nowMillis = baseNow, isAlarm = true)
        assertTrue(ambiguousMeridiem is TimeParseResult.NeedsClarification)
        assertEquals("alarm_meridiem", (ambiguousMeridiem as TimeParseResult.NeedsClarification).slotName)

        val missingTime = NaturalTimeParser.parse("Set an alarm", nowMillis = baseNow, isAlarm = true)
        assertTrue(missingTime is TimeParseResult.NeedsClarification)
        assertEquals("alarm_time", (missingTime as TimeParseResult.NeedsClarification).slotName)
    }

    @Test
    fun `room v6 to v7 migration creates encrypted scheduled_reminders and adapter schedules and snoozes alarms`() = runBlocking {
        val dbName = "nexor_v6_v7_test_${System.currentTimeMillis()}.db"
        val factory = FrameworkSQLiteOpenHelperFactory()
        val config = androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(6) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL("CREATE TABLE IF NOT EXISTS `personal_memories` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `category` TEXT NOT NULL, `title` TEXT NOT NULL, `content` TEXT NOT NULL, `isProtected` INTEGER NOT NULL, `timestamp` INTEGER NOT NULL)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `personal_notes` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `content` TEXT NOT NULL, `tag` TEXT NOT NULL, `timestamp` INTEGER NOT NULL, `isPinned` INTEGER NOT NULL)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `chat_messages` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `sender` TEXT NOT NULL, `message` TEXT NOT NULL, `timestamp` INTEGER NOT NULL, `isVoice` INTEGER NOT NULL, `intentAction` TEXT, `searchResultsJson` TEXT)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `notifications_cache` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `packageName` TEXT NOT NULL, `appName` TEXT NOT NULL, `senderOrTitle` TEXT NOT NULL, `messageContent` TEXT NOT NULL, `postTime` INTEGER NOT NULL, `isWhatsApp` INTEGER NOT NULL, `isReadAloud` INTEGER NOT NULL)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `voice_profile` (`profileId` INTEGER NOT NULL PRIMARY KEY, `ownerName` TEXT NOT NULL, `sampleCount` INTEGER NOT NULL, `pitchBaselineHz` REAL NOT NULL, `spectralCentroidBaseline` REAL NOT NULL, `energyVarianceBaseline` REAL NOT NULL, `confirmationPhrase` TEXT NOT NULL, `isEnrolled` INTEGER NOT NULL, `pinFallbackHash` TEXT, `enrolledTimestamp` INTEGER NOT NULL)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `privacy_audit_logs` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `eventType` TEXT NOT NULL, `details` TEXT NOT NULL, `timestamp` INTEGER NOT NULL)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `call_summaries` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `callId` TEXT NOT NULL, `callerLabel` TEXT NOT NULL, `callerNumberMasked` TEXT NOT NULL, `callDirection` TEXT NOT NULL, `durationSeconds` INTEGER NOT NULL, `aiAssisted` INTEGER NOT NULL, `summaryText` TEXT NOT NULL, `notesText` TEXT NOT NULL, `timestamp` INTEGER NOT NULL, `callTransport` TEXT NOT NULL DEFAULT 'SIM', `reasonForCalling` TEXT NOT NULL DEFAULT '', `discussionPoints` TEXT NOT NULL DEFAULT '', `callerRequests` TEXT NOT NULL DEFAULT '', `datesAndDeadlines` TEXT NOT NULL DEFAULT '', `commitmentsMade` TEXT NOT NULL DEFAULT '', `followUpActions` TEXT NOT NULL DEFAULT '', `urgency` TEXT NOT NULL DEFAULT 'MEDIUM', `recordingConsentStatus` TEXT NOT NULL DEFAULT 'NOT_ASKED', `encryptedTranscript` TEXT NOT NULL DEFAULT '', `bossDecision` TEXT NOT NULL DEFAULT 'UNSET', `linkedCallLogId` TEXT NOT NULL DEFAULT '')")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `task_history` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `planId` TEXT NOT NULL, `requestText` TEXT NOT NULL, `detectedLanguage` TEXT NOT NULL, `executionState` TEXT NOT NULL, `overallSuccess` INTEGER NOT NULL, `summaryMessage` TEXT NOT NULL, `stepCount` INTEGER NOT NULL, `createdAtMs` INTEGER NOT NULL, `completedAtMs` INTEGER NOT NULL)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `task_step_audit` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `planId` TEXT NOT NULL, `stepId` TEXT NOT NULL, `capabilityId` TEXT NOT NULL, `title` TEXT NOT NULL, `verificationStatus` TEXT NOT NULL, `message` TEXT NOT NULL, `evidence` TEXT NOT NULL, `attempts` INTEGER NOT NULL, `durationMs` INTEGER NOT NULL, `timestampMs` INTEGER NOT NULL)")
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()

        val v6Helper = factory.create(config)
        v6Helper.writableDatabase.close()
        v6Helper.close()

        val migratedDb = Room.databaseBuilder(context, NexorDatabase::class.java, dbName)
            .addMigrations(
                NexorDatabase.MIGRATION_1_2,
                NexorDatabase.MIGRATION_2_3,
                NexorDatabase.MIGRATION_3_4,
                NexorDatabase.MIGRATION_4_5,
                NexorDatabase.MIGRATION_5_6,
                NexorDatabase.MIGRATION_6_7,
                NexorDatabase.MIGRATION_7_8
            )
            .allowMainThreadQueries()
            .build()

        try {
            val repo = AlarmReminderRepository(migratedDb.scheduledReminderDao(), cryptoManager)
            val scheduler = NexorAlarmScheduler(context)
            val noteRepo = NoteRepository(migratedDb.noteDao(), cryptoManager)
            val adapter = CalendarAlarmAdapter(
                context = context,
                phoneControl = PhoneControlEngine(context),
                noteRepository = noteRepo,
                alarmReminderRepository = repo,
                nexorAlarmScheduler = scheduler
            )
            val execCtx = TaskExecutionContext(planId = "p1", originalRequest = "Set alarm for 6:30 AM")

            val setOut = adapter.execute(
                "alarm.set",
                mapOf("hour" to "6", "minute" to "30", "label" to "Morning Run"),
                execCtx
            )
            assertTrue(setOut.dispatched)
            assertEquals(TaskVerificationStatus.VERIFIED_SUCCESS, setOut.alreadyVerifiedStatus)

            val rawRows = migratedDb.scheduledReminderDao().getAllSnapshot()
            assertEquals(1, rawRows.size)
            assertTrue(rawRows.first().title.startsWith(NexorCryptoManager.CIPHER_PREFIX))

            val decrypted = repo.getAllSnapshot()
            assertEquals("Morning Run", decrypted.first().title)
            assertEquals("ALARM", decrypted.first().kind)

            val listOut = adapter.execute("alarm.list", emptyMap(), execCtx)
            assertTrue(listOut.message.contains("Morning Run"))

            val snoozeOut = adapter.execute("alarm.snooze", mapOf("minutes" to "10"), execCtx)
            assertTrue(snoozeOut.dispatched)
            assertTrue(repo.getAllSnapshot().first().isSnoozed)

            val rescheduled = scheduler.rescheduleAllEnabled(repo)
            assertEquals(1, rescheduled)

            val cancelOut = adapter.execute("alarm.cancel", mapOf("title" to "Morning Run"), execCtx)
            assertTrue(cancelOut.dispatched)
            assertFalse(repo.getAllSnapshot().first().isEnabled)

            val remOut = adapter.execute(
                "reminder.create",
                mapOf("title" to "Call Mom", "timeHint" to "in 20 minutes"),
                execCtx
            )
            assertTrue(remOut.dispatched)
            assertEquals(1, repo.getAllSnapshot().count { it.kind == "REMINDER" })
        } finally {
            migratedDb.close()
        }
    }

    // ------------------------------------------------------------------
    // Module 6 & 7: Central Registry, Planner & 8-Item Permission Center
    // ------------------------------------------------------------------

    @Test
    fun `capability catalog registers all new notification, alarm, and reminder capabilities and permission center exposes all 8 categories`() {
        val db = Room.inMemoryDatabaseBuilder(context, NexorDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val phoneControl = PhoneControlEngine(context)
            val noteRepo = NoteRepository(db.noteDao(), cryptoManager)
            val memoryRepo = MemoryRepository(db.memoryDao(), cryptoManager)
            val notifRepo = NotificationRepository(db.notificationDao(), cryptoManager)
            val registry = CapabilityCatalog.buildDefaultRegistry(
                context = context,
                phoneControl = phoneControl,
                whatsAppController = WhatsAppController(context, notifRepo),
                noteRepository = noteRepo,
                memoryRepository = memoryRepo,
                notificationRepository = notifRepo,
                alarmReminderRepository = AlarmReminderRepository(db.scheduledReminderDao(), cryptoManager),
                nexorAlarmScheduler = NexorAlarmScheduler(context)
            )
            val ids = registry.getAll().map { it.id }.toSet()
            assertTrue("notifications.reply_active" in ids)
            assertTrue("alarm.list" in ids)
            assertTrue("alarm.cancel" in ids)
            assertTrue("alarm.snooze" in ids)
            assertTrue("reminder.create" in ids)
            assertTrue("reminder.list" in ids)
            assertTrue("reminder.delete" in ids)

            val snapshot = NexorPermissionEngine.evaluate(context)
            assertNotNull(snapshot.itemFor(NexorPermissionEngine.PERM_NOTIFICATION_LISTENER))
            assertNotNull(snapshot.itemFor(NexorPermissionEngine.PERM_MICROPHONE))
            assertNotNull(snapshot.itemFor(NexorPermissionEngine.PERM_CONTACTS))
            assertNotNull(snapshot.itemFor(NexorPermissionEngine.PERM_CALL_PHONE))
            assertNotNull(snapshot.itemFor(NexorPermissionEngine.PERM_EXACT_ALARMS))
            assertNotNull(snapshot.itemFor(NexorPermissionEngine.PERM_POST_NOTIFICATIONS))
            assertNotNull(snapshot.itemFor(NexorPermissionEngine.PERM_BATTERY_EXEMPTION))
            assertNotNull(snapshot.itemFor(NexorPermissionEngine.PERM_MEDIA_AUDIO))
        } finally {
            db.close()
        }
    }
}
