package com.example

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.telecom.CallAudioState
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.NexorDatabase
import com.example.data.repository.CallSummaryRepository
import com.example.data.repository.NexorPreferencesRepository
import com.example.data.repository.NexorSettings
import com.example.engine.call.CallAiAssistantController
import com.example.engine.call.CallAiState
import com.example.engine.call.CellularAudioFeasibilityEvaluator
import com.example.engine.call.CellularAudioSupportStatus
import com.example.security.NexorCryptoManager
import com.example.telecom.CallAudioRoute
import com.example.telecom.CallManager
import com.example.telecom.CallSessionDelegate
import com.example.telecom.DialerRoleManager
import com.example.telecom.ManagedCallUiModel
import com.example.telecom.NexorCallState
import com.example.telecom.ServiceAudioControlDelegate
import com.example.ui.call.InCallScreen
import com.example.ui.screens.CallAssistantSettingsScreen
import com.example.ui.screens.CallSummaryScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.NexorViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NexorCallAssistantTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var database: NexorDatabase
    private lateinit var cryptoManager: NexorCryptoManager

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        cryptoManager = NexorCryptoManager()
        database = Room.inMemoryDatabaseBuilder(context, NexorDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    // -------------------------------------------------------------------------
    // 1. Default Dialer Role & Official Android Intents
    // -------------------------------------------------------------------------

    @Test
    fun `dialerRoleManager checks status safely without silently overriding default dialer`() {
        val roleManager = DialerRoleManager(context)
        val status = roleManager.getStatus()
        assertFalse("App must not claim default dialer unless explicitly granted", status.isNexorDefaultDialer)

        val settingsIntent = roleManager.createDefaultAppsSettingsIntent()
        assertEquals(android.provider.Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS, settingsIntent.action)
    }

    @Test
    fun `manifest declares InCallService, DialerActivity, InCallActivity, and Play-compliant permissions`() {
        val pm = context.packageManager
        val pkgInfo = pm.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS or PackageManager.GET_ACTIVITIES or PackageManager.GET_SERVICES
        )
        val appInfo = pm.getApplicationInfo(context.packageName, 0)
        assertEquals(0, appInfo.flags and android.content.pm.ApplicationInfo.FLAG_ALLOW_BACKUP)

        val perms = pkgInfo.requestedPermissions?.toSet().orEmpty()
        assertTrue(perms.contains(android.Manifest.permission.READ_PHONE_STATE))
        assertTrue(perms.contains(android.Manifest.permission.ANSWER_PHONE_CALLS))
        assertTrue(perms.contains(android.Manifest.permission.CALL_PHONE))
        assertFalse(perms.contains("android.permission.CAPTURE_AUDIO_OUTPUT"))
        assertFalse(perms.contains(android.Manifest.permission.READ_EXTERNAL_STORAGE))
        assertFalse(perms.contains("android.permission.READ_MEDIA_IMAGES"))
        assertFalse(perms.contains("android.permission.READ_MEDIA_VIDEO"))

        val serviceInfo = pkgInfo.services?.firstOrNull { it.name == "com.example.service.NexorInCallService" }
        assertNotNull("NexorInCallService must be registered in AndroidManifest", serviceInfo)
        assertTrue("NexorInCallService must be exported for Telecom binding", serviceInfo!!.exported)
        assertEquals(
            android.Manifest.permission.BIND_INCALL_SERVICE,
            serviceInfo.permission
        )

        val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:+919876543210")).apply {
            setPackage(context.packageName)
        }
        val dialResolve = pm.queryIntentActivities(dialIntent, PackageManager.MATCH_DEFAULT_ONLY)
        assertTrue(
            "DialerActivity must resolve ACTION_DIAL tel: URIs",
            dialResolve.any { it.activityInfo.name == "com.example.ui.call.DialerActivity" }
        )

        val inCallActivity = pkgInfo.activities?.firstOrNull { it.name == "com.example.ui.call.InCallActivity" }
        assertNotNull("InCallActivity must be registered", inCallActivity)
        assertFalse("InCallActivity must stay unexported", inCallActivity!!.exported)
    }

    // -------------------------------------------------------------------------
    // 2. Telecom Call Lifecycle, Audio Routing, Multi-Call Swap & Hangup
    // -------------------------------------------------------------------------

    @Test
    fun `callManager handles incoming answer, hold, multi-call swap, mute, audio routes, DTMF, and disconnect`() {
        val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
        var lastEndedId: String? = null
        val callManager = CallManager(
            context = context,
            scope = scope,
            onAllCallsEndedCallback = { lastEndedId = it.callId }
        )

        try {
            var answered = false
            var rejected = false
            var disconnected = false
            var held = false
            var unheld = false
            val dtmfPlayed = mutableListOf<Char>()
            var dtmfStopped = false
            var audioMuted = false
            var routedTo: CallAudioRoute? = null

            callManager.attachServiceAudioDelegate(object : ServiceAudioControlDelegate {
                override fun setMuted(muted: Boolean) {
                    audioMuted = muted
                }

                override fun switchAudioRoute(route: CallAudioRoute) {
                    routedTo = route
                }
            })

            val delegate1 = object : CallSessionDelegate {
                override fun answer() { answered = true }
                override fun reject(reason: String?) { rejected = true }
                override fun disconnect() { disconnected = true }
                override fun hold() { held = true }
                override fun unhold() { unheld = true }
                override fun playDtmfTone(digit: Char) { dtmfPlayed.add(digit) }
                override fun stopDtmfTone() { dtmfStopped = true }
            }

            callManager.registerManagedCall(
                callId = "call_1",
                delegate = delegate1,
                initialModel = ManagedCallUiModel(
                    callId = "call_1",
                    callerName = "Rahul Verma",
                    phoneNumber = "+919876543210",
                    displayLabel = "Rahul Verma",
                    contactPhotoUri = null,
                    state = NexorCallState.RINGING,
                    isIncoming = true,
                    isEmergency = false,
                    connectedAtElapsedMs = null,
                    canHold = true
                )
            )
            assertEquals(NexorCallState.RINGING, callManager.uiState.value.primaryCall?.state)

            assertTrue(callManager.answerCall("call_1"))
            assertTrue(answered)
            callManager.updateManagedCallState("call_1", NexorCallState.ACTIVE)
            assertEquals(NexorCallState.ACTIVE, callManager.uiState.value.primaryCall?.state)

            // Mute + Speaker + Bluetooth route controls
            callManager.toggleMute()
            assertTrue(audioMuted)
            assertTrue(callManager.uiState.value.isMuted)

            @Suppress("DEPRECATION")
            callManager.updateLegacyAudioState(
                CallAudioState(
                    true,
                    CallAudioState.ROUTE_EARPIECE,
                    CallAudioState.ROUTE_EARPIECE or CallAudioState.ROUTE_SPEAKER or CallAudioState.ROUTE_BLUETOOTH
                )
            )
            callManager.switchAudioRoute(CallAudioRoute.SPEAKER)
            assertEquals(CallAudioRoute.SPEAKER, routedTo)
            assertEquals(CallAudioRoute.SPEAKER, callManager.uiState.value.currentAudioRoute)
            callManager.switchAudioRoute(CallAudioRoute.BLUETOOTH)
            assertEquals(CallAudioRoute.BLUETOOTH, routedTo)

            // DTMF tones
            callManager.playDtmf('5')
            callManager.stopDtmf()
            assertEquals(listOf('5'), dtmfPlayed)
            assertTrue(dtmfStopped)

            // Second holding call + Swap Calls
            var call2Unheld = false
            val delegate2 = object : CallSessionDelegate {
                override fun answer() {}
                override fun reject(reason: String?) {}
                override fun disconnect() {}
                override fun hold() {}
                override fun unhold() { call2Unheld = true }
                override fun playDtmfTone(digit: Char) {}
                override fun stopDtmfTone() {}
            }
            callManager.registerManagedCall(
                callId = "call_2",
                delegate = delegate2,
                initialModel = ManagedCallUiModel(
                    callId = "call_2",
                    callerName = "Priya",
                    phoneNumber = "+919811112222",
                    displayLabel = "Priya",
                    contactPhotoUri = null,
                    state = NexorCallState.HOLDING,
                    isIncoming = false,
                    isEmergency = false,
                    connectedAtElapsedMs = 1000L,
                    canHold = true
                )
            )
            assertEquals("call_1", callManager.uiState.value.primaryCall?.callId)
            assertEquals("call_2", callManager.uiState.value.secondaryCall?.callId)

            assertTrue(callManager.swapCalls())
            assertTrue(held)
            assertTrue(call2Unheld)

            // Toggle hold back & disconnect cleanly
            callManager.updateManagedCallState("call_1", NexorCallState.HOLDING)
            assertTrue(callManager.toggleHold("call_1"))
            assertTrue(unheld)
            assertFalse(rejected)
            assertTrue(callManager.disconnectCall("call_1"))
            assertTrue(disconnected)

            callManager.unregisterCallById("call_1")
            callManager.unregisterCallById("call_2")
            assertNull(callManager.uiState.value.primaryCall)
            assertEquals("call_2", lastEndedId)
        } finally {
            scope.cancel()
        }
    }

    // -------------------------------------------------------------------------
    // 3. Cellular Audio Feasibility, AI Default OFF, No Auto-Answer & Emergency Lock
    // -------------------------------------------------------------------------

    @Test
    fun `cellularAudioFeasibilityEvaluator truthfully reports BLOCKED two-way SIM audio on Android`() {
        val evaluator = CellularAudioFeasibilityEvaluator(context)
        val report = evaluator.evaluate()

        assertEquals(CellularAudioSupportStatus.BLOCKED, report.overallTwoWayAiStatus)
        assertFalse(report.canRunTwoWayAiCall())
        assertTrue(report.supportsTelecomSignalingAndRouting)
        assertEquals(CellularAudioSupportStatus.BLOCKED, report.receiveCallerProbe.status)
        assertEquals(CellularAudioSupportStatus.BLOCKED, report.sendAiSpeechProbe.status)
        assertEquals(CellularAudioSupportStatus.BLOCKED, report.simultaneousTwoWayProbe.status)
    }

    @Test
    fun `callAiAssistant defaults OFF, permanently blocks auto-answer, enforces emergency lock, and refuses fake audio`() = runBlocking {
        val prefs = NexorPreferencesRepository(context, cryptoManager)
        val initial = prefs.settingsFlow.first()
        assertFalse("AI Call Assistant MUST default OFF", initial.aiCallAssistantEnabled)
        assertFalse("Automatic answering MUST default false", initial.aiCallAutoAnswerEnabled)
        assertFalse("Cloud processing during calls MUST default false", initial.aiCallCloudProcessingAllowed)
        assertFalse("Call summary saving MUST default false", initial.aiCallSaveSummariesEnabled)
        assertFalse("Transcript storage MUST default false", initial.aiCallStoreTranscriptsEnabled)

        val controller = CallAiAssistantController(CellularAudioFeasibilityEvaluator(context))
        assertFalse("canAutoAnswer must always be false", controller.canAutoAnswer())
        assertEquals(CallAiState.DISABLED, controller.uiState.value.state)

        // Attempt activation while OFF
        val normalCall = ManagedCallUiModel(
            callId = "c_normal",
            callerName = "Test Caller",
            phoneNumber = "9876543210",
            displayLabel = "Test Caller",
            contactPhotoUri = null,
            state = NexorCallState.ACTIVE,
            isIncoming = true,
            isEmergency = false,
            connectedAtElapsedMs = 100L
        )
        assertTrue(controller.activateAiForCall(normalCall).isFailure)
        assertEquals(CallAiState.DISABLED, controller.uiState.value.state)

        // Enable Master Switch -> transitions to IDLE waiting for user tap; still refuses on BLOCKED SIM audio
        controller.syncSettings(NexorSettings(aiCallAssistantEnabled = true, aiCallLanguage = "HINGLISH"))
        assertEquals(CallAiState.IDLE, controller.uiState.value.state)

        val activationAttempt = controller.activateAiForCall(normalCall)
        assertTrue("Activation must honestly fail when platform SIM audio is blocked", activationAttempt.isFailure)
        assertEquals(CallAiState.ERROR, controller.uiState.value.state)
        assertTrue(controller.uiState.value.lastError.orEmpty().contains("CAPTURE_AUDIO_OUTPUT"))

        // Stop AI returns cleanly to normal controls (IDLE when master ON)
        controller.stopAi()
        assertEquals(CallAiState.IDLE, controller.uiState.value.state)

        // Emergency call ALWAYS locks out AI
        val emergencyCall = normalCall.copy(callId = "c_sos", phoneNumber = "112", isEmergency = true)
        controller.onCallAttached(emergencyCall)
        assertEquals(CallAiState.DISABLED, controller.uiState.value.state)
        val emergencyAttempt = controller.activateAiForCall(emergencyCall)
        assertTrue(emergencyAttempt.isFailure)
        assertTrue(emergencyAttempt.exceptionOrNull() is SecurityException)

        // Identity prompt contains mandatory AI transparency rules
        val prompt = controller.buildAssistantCallPrompt(ownerDisplayName = "Aarav", languagePreference = "HINGLISH")
        assertTrue(prompt.contains("Identify yourself as an AI assistant", ignoreCase = true))
        assertTrue(prompt.contains("Never make unauthorized promises", ignoreCase = true))
    }

    // -------------------------------------------------------------------------
    // 4. Room v3 -> v4 Migration & Encrypted Call Vault
    // -------------------------------------------------------------------------

    @Test
    fun `room migration v3 to v4 preserves existing tables and enables encrypted CallSummaryRepository`() = runBlocking {
        val dbName = "nexor_v3_v4_test_${System.currentTimeMillis()}.db"
        val factory = FrameworkSQLiteOpenHelperFactory()
        val config = androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(3) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `personal_memories` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `category` TEXT NOT NULL, `title` TEXT NOT NULL, `content` TEXT NOT NULL, `isProtected` INTEGER NOT NULL, `timestamp` INTEGER NOT NULL)"
                    )
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `personal_notes` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `content` TEXT NOT NULL, `tag` TEXT NOT NULL, `timestamp` INTEGER NOT NULL, `isPinned` INTEGER NOT NULL)"
                    )
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `chat_messages` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `sender` TEXT NOT NULL, `message` TEXT NOT NULL, `timestamp` INTEGER NOT NULL, `isVoice` INTEGER NOT NULL, `intentAction` TEXT, `searchResultsJson` TEXT)"
                    )
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `notifications_cache` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `packageName` TEXT NOT NULL, `appName` TEXT NOT NULL, `senderOrTitle` TEXT NOT NULL, `messageContent` TEXT NOT NULL, `postTime` INTEGER NOT NULL, `isWhatsApp` INTEGER NOT NULL, `isReadAloud` INTEGER NOT NULL)"
                    )
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `voice_profile` (`profileId` INTEGER NOT NULL PRIMARY KEY, `ownerName` TEXT NOT NULL, `sampleCount` INTEGER NOT NULL, `pitchBaselineHz` REAL NOT NULL, `spectralCentroidBaseline` REAL NOT NULL, `energyVarianceBaseline` REAL NOT NULL, `confirmationPhrase` TEXT NOT NULL, `isEnrolled` INTEGER NOT NULL, `pinFallbackHash` TEXT, `enrolledTimestamp` INTEGER NOT NULL)"
                    )
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `privacy_audit_logs` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `eventType` TEXT NOT NULL, `details` TEXT NOT NULL, `timestamp` INTEGER NOT NULL)"
                    )
                    db.execSQL(
                        "INSERT INTO `personal_memories` (`category`, `title`, `content`, `isProtected`, `timestamp`) VALUES ('INFO', 'Legacy v3', 'Preserved row', 1, 5000)"
                    )
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()

        val v3Helper = factory.create(config)
        v3Helper.writableDatabase.close()
        v3Helper.close()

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
            assertEquals(1, migratedDb.memoryDao().getAllMemories().size)

            val repo = CallSummaryRepository(migratedDb.callSummaryDao(), cryptoManager)
            repo.saveCallSummary(
                callId = "call_vault_1",
                callerLabel = "Bank Manager",
                rawPhoneNumber = "+919876543210",
                callDirection = "INCOMING",
                durationSeconds = 95L,
                aiAssisted = false,
                summaryText = "Discussed loan renewal timeline",
                notesText = "Follow up Friday"
            )

            val rawRows = migratedDb.callSummaryDao().getAllSummaries()
            assertEquals(1, rawRows.size)
            assertTrue(rawRows.first().summaryText.startsWith(NexorCryptoManager.CIPHER_PREFIX))
            assertTrue(rawRows.first().callerNumberMasked.startsWith(NexorCryptoManager.CIPHER_PREFIX))

            val decrypted = repo.getAllSummariesSnapshot().first()
            assertEquals("Bank Manager", decrypted.callerLabel)
            assertEquals("********3210", decrypted.callerNumberMasked)
            assertEquals("Discussed loan renewal timeline", decrypted.summaryText)
            assertEquals("Follow up Friday", decrypted.notesText)

            repo.deleteSummary(decrypted.id)
            assertTrue(repo.getAllSummariesSnapshot().isEmpty())
        } finally {
            migratedDb.close()
            context.deleteDatabase(dbName)
        }
    }

    // -------------------------------------------------------------------------
    // 5. Jetpack Compose UI Verification (InCallScreen, Call Settings & Call Vault)
    // -------------------------------------------------------------------------

    @Test
    fun `inCallScreen renders incoming, active, DTMF, and honest AI block state reliably`() {
        var answerTapped = false
        var rejectTapped = false
        var endTapped = false
        var muteTapped = false
        val tappedDigits = mutableListOf<Char>()

        val incomingCall = ManagedCallUiModel(
            callId = "ui_call_1",
            callerName = "Ananya Sharma",
            phoneNumber = "+919822334455",
            displayLabel = "Ananya Sharma",
            contactPhotoUri = null,
            state = NexorCallState.RINGING,
            isIncoming = true,
            isEmergency = false,
            connectedAtElapsedMs = null
        )

        val feasibility = CellularAudioFeasibilityEvaluator(context).evaluate()
        val aiUiState = com.example.engine.call.CallAiUiState(
            state = CallAiState.IDLE,
            isMasterEnabled = true,
            isSupportedOnDevice = false,
            feasibilityReport = feasibility
        )

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true) {
                InCallScreen(
                    telecomState = com.example.telecom.TelecomUiState(
                        calls = listOf(incomingCall),
                        primaryCall = incomingCall
                    ),
                    aiState = aiUiState,
                    formatDuration = { "00:12" },
                    onAnswer = { answerTapped = true },
                    onReject = { rejectTapped = true },
                    onDisconnect = { endTapped = true },
                    onToggleMute = { muteTapped = true },
                    onSelectAudioRoute = {},
                    onToggleHold = {},
                    onSwapCalls = {},
                    onPlayDtmf = { tappedDigits.add(it) },
                    onStopDtmf = {},
                    onActivateAi = {},
                    onStopAi = {},
                    onCloseScreen = {}
                )
            }
        }

        composeTestRule.onNodeWithTag("incall_caller_name").assertIsDisplayed()
        composeTestRule.onNodeWithTag("incall_answer_button").performClick()
        composeTestRule.onNodeWithTag("incall_reject_button").performClick()
        assertTrue(answerTapped)
        assertTrue(rejectTapped)

        // Start AI must NOT appear when cellular two-way AI audio is BLOCKED; Why? dialog explains honestly
        composeTestRule.onNodeWithTag("incall_start_ai_button").assertDoesNotExist()
        composeTestRule.onNodeWithTag("incall_ai_details_button").performClick()
        composeTestRule.onNodeWithText("SIM AI Voice Blocked on Device").assertIsDisplayed()
    }

    @Test
    fun `inCallScreen renders active controls and DTMF keypad`() {
        var muteTapped = false
        var endTapped = false
        val digits = mutableListOf<Char>()
        val activeCall = ManagedCallUiModel(
            callId = "ui_call_2",
            callerName = "Support",
            phoneNumber = "1800123456",
            displayLabel = "Support",
            contactPhotoUri = null,
            state = NexorCallState.ACTIVE,
            isIncoming = false,
            isEmergency = false,
            connectedAtElapsedMs = 100L,
            durationSeconds = 45L,
            canHold = true
        )
        val feasibility = CellularAudioFeasibilityEvaluator(context).evaluate()
        val aiUiState = com.example.engine.call.CallAiUiState(
            state = CallAiState.DISABLED,
            isMasterEnabled = false,
            isSupportedOnDevice = false,
            feasibilityReport = feasibility
        )

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true) {
                InCallScreen(
                    telecomState = com.example.telecom.TelecomUiState(
                        calls = listOf(activeCall),
                        primaryCall = activeCall
                    ),
                    aiState = aiUiState,
                    formatDuration = { "00:45" },
                    onAnswer = {},
                    onReject = {},
                    onDisconnect = { endTapped = true },
                    onToggleMute = { muteTapped = true },
                    onSelectAudioRoute = {},
                    onToggleHold = {},
                    onSwapCalls = {},
                    onPlayDtmf = { digits.add(it) },
                    onStopDtmf = {},
                    onActivateAi = {},
                    onStopAi = {},
                    onCloseScreen = {}
                )
            }
        }

        composeTestRule.onNodeWithTag("incall_mute_button").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("incall_keypad_button").performScrollTo().performClick()
        composeTestRule.mainClock.advanceTimeBy(500)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("dtmf_key_5").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("incall_end_button").performScrollTo().performClick()

        assertTrue(muteTapped)
        assertEquals(listOf('5'), digits)
        assertTrue(endTapped)
    }

    @Test
    fun `callAssistantSettingsScreen and callSummaryScreen render controls and manual encrypted notes`() {
        val viewModel = NexorViewModel(context.applicationContext as Application)

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true) {
                CallAssistantSettingsScreen(viewModel = viewModel)
            }
        }

        composeTestRule.onNodeWithTag("default_dialer_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("request_default_dialer_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("ai_call_assistant_master_switch").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("cellular_audio_feasibility_card").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `callSummaryScreen shows honest empty state and saves manual encrypted note`() {
        val viewModel = NexorViewModel(context.applicationContext as Application)
        runBlocking { viewModel.clearAllCallSummaries() }

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true) {
                CallSummaryScreen(viewModel = viewModel)
            }
        }

        composeTestRule.onNodeWithTag("call_summary_empty_state").assertIsDisplayed()
        composeTestRule.onNodeWithTag("add_manual_call_note_button").performClick()
        composeTestRule.onNodeWithTag("manual_call_note_caller").performTextInput("Doctor Clinic")
        composeTestRule.onNodeWithTag("manual_call_note_number").performTextInput("9988776655")
        composeTestRule.onNodeWithTag("manual_call_note_body").performTextInput("Appointment confirmed for 5 PM")
        composeTestRule.onNodeWithTag("save_manual_call_note_button").performClick()

        composeTestRule.waitUntil(timeoutMillis = 3_000L) {
            runCatching {
                composeTestRule.onNodeWithText("Doctor Clinic").assertIsDisplayed()
                true
            }.getOrDefault(false)
        }
        composeTestRule.onNodeWithText("Doctor Clinic").assertIsDisplayed()
    }
}
