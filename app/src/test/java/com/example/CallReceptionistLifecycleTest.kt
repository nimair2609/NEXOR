package com.example

import android.app.Application
import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.NexorDatabase
import com.example.data.repository.CallSummaryRepository
import com.example.data.repository.NexorSettings
import com.example.engine.call.CallAiAssistantController
import com.example.engine.call.CallReceptionistController
import com.example.engine.call.CallTransportType
import com.example.engine.call.CellularAudioFeasibilityEvaluator
import com.example.engine.call.ReceptionistNoteExtractor
import com.example.engine.call.ReceptionistStage
import com.example.engine.call.VoipReceptionistAudioBridge
import com.example.security.NexorCryptoManager
import com.example.telecom.CallManager
import com.example.telecom.CallSessionDelegate
import com.example.telecom.ManagedCallUiModel
import com.example.telecom.NexorCallState
import com.example.ui.screens.ReceptionistDashboardScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.NexorViewModel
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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CallReceptionistLifecycleTest {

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

    private fun pumpMainLooperUntil(timeoutMs: Long = 4_000L, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!condition() && System.currentTimeMillis() < deadline) {
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
            ShadowLooper.idleMainLooper()
            Thread.sleep(20)
        }
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        ShadowLooper.idleMainLooper()
    }

    // -------------------------------------------------------------------------
    // 1. Room v5 -> v6 Migration & Structured Encrypted Call Note Schema
    // -------------------------------------------------------------------------

    @Test
    fun `room migration v5 to v6 preserves call_summaries and stores encrypted structured note fields`() = runBlocking {
        val dbName = "nexor_v5_v6_test_${System.currentTimeMillis()}.db"
        val factory = FrameworkSQLiteOpenHelperFactory()
        val config = androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(5) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL("CREATE TABLE IF NOT EXISTS `personal_memories` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `category` TEXT NOT NULL, `title` TEXT NOT NULL, `content` TEXT NOT NULL, `isProtected` INTEGER NOT NULL, `timestamp` INTEGER NOT NULL)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `personal_notes` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `content` TEXT NOT NULL, `tag` TEXT NOT NULL, `timestamp` INTEGER NOT NULL, `isPinned` INTEGER NOT NULL)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `chat_messages` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `sender` TEXT NOT NULL, `message` TEXT NOT NULL, `timestamp` INTEGER NOT NULL, `isVoice` INTEGER NOT NULL, `intentAction` TEXT, `searchResultsJson` TEXT)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `notifications_cache` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `packageName` TEXT NOT NULL, `appName` TEXT NOT NULL, `senderOrTitle` TEXT NOT NULL, `messageContent` TEXT NOT NULL, `postTime` INTEGER NOT NULL, `isWhatsApp` INTEGER NOT NULL, `isReadAloud` INTEGER NOT NULL)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `voice_profile` (`profileId` INTEGER NOT NULL PRIMARY KEY, `ownerName` TEXT NOT NULL, `sampleCount` INTEGER NOT NULL, `pitchBaselineHz` REAL NOT NULL, `spectralCentroidBaseline` REAL NOT NULL, `energyVarianceBaseline` REAL NOT NULL, `confirmationPhrase` TEXT NOT NULL, `isEnrolled` INTEGER NOT NULL, `pinFallbackHash` TEXT, `enrolledTimestamp` INTEGER NOT NULL)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `privacy_audit_logs` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `eventType` TEXT NOT NULL, `details` TEXT NOT NULL, `timestamp` INTEGER NOT NULL)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `call_summaries` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `callId` TEXT NOT NULL, `callerLabel` TEXT NOT NULL, `callerNumberMasked` TEXT NOT NULL, `callDirection` TEXT NOT NULL, `durationSeconds` INTEGER NOT NULL, `aiAssisted` INTEGER NOT NULL, `summaryText` TEXT NOT NULL, `notesText` TEXT NOT NULL, `timestamp` INTEGER NOT NULL)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `task_history` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `planId` TEXT NOT NULL, `requestText` TEXT NOT NULL, `detectedLanguage` TEXT NOT NULL, `executionState` TEXT NOT NULL, `overallSuccess` INTEGER NOT NULL, `summaryMessage` TEXT NOT NULL, `stepCount` INTEGER NOT NULL, `createdAtMs` INTEGER NOT NULL, `completedAtMs` INTEGER NOT NULL)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `task_step_audit` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `planId` TEXT NOT NULL, `stepId` TEXT NOT NULL, `capabilityId` TEXT NOT NULL, `title` TEXT NOT NULL, `verificationStatus` TEXT NOT NULL, `message` TEXT NOT NULL, `evidence` TEXT NOT NULL, `attempts` INTEGER NOT NULL, `durationMs` INTEGER NOT NULL, `timestampMs` INTEGER NOT NULL)")
                    db.execSQL("INSERT INTO `call_summaries` (`callId`, `callerLabel`, `callerNumberMasked`, `callDirection`, `durationSeconds`, `aiAssisted`, `summaryText`, `notesText`, `timestamp`) VALUES ('legacy_1', 'Riya', '******1234', 'INCOMING', 40, 0, 'Legacy note', 'Call back', 9000)")
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()

        val v5Helper = factory.create(config)
        v5Helper.writableDatabase.close()
        v5Helper.close()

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
            val rawLegacy = migratedDb.callSummaryDao().getAllSummaries()
            assertEquals(1, rawLegacy.size)
            assertEquals("legacy_1", rawLegacy.first().callId)
            assertEquals("NOT_ASKED", rawLegacy.first().recordingConsentStatus)

            val repo = CallSummaryRepository(migratedDb.callSummaryDao(), cryptoManager)
            val savedId = repo.saveStructuredReceptionistNote(
                callId = "voip_888",
                callTransport = "VOIP_SIP",
                callerLabel = "Ananya Verma",
                rawPhoneNumber = "+91 9876543210",
                callDirection = "INCOMING",
                durationSeconds = 72L,
                aiAssisted = true,
                reasonForCalling = "Tomorrow's meeting",
                summaryText = "Ananya called regarding tomorrow's meeting at 11 AM.",
                discussionPoints = "1. Requested meeting tomorrow at 11 AM.",
                callerRequests = "Confirm 11 AM slot",
                datesAndDeadlines = "tomorrow, 11 AM",
                commitmentsMade = "None (only Nimai confirms commitments)",
                followUpActions = "Reply to Ananya with 11 AM confirmation.",
                urgency = "HIGH",
                recordingConsentStatus = "GRANTED",
                transcriptText = "CALLER: Around 11 AM works.",
                bossDecision = "NEXOR_HANDLE"
            )

            val encryptedRaw = migratedDb.callSummaryDao().getSummaryById(savedId)
            assertNotNull(encryptedRaw)
            assertTrue(encryptedRaw!!.reasonForCalling.startsWith(NexorCryptoManager.CIPHER_PREFIX))
            assertTrue(encryptedRaw.encryptedTranscript.startsWith(NexorCryptoManager.CIPHER_PREFIX))

            val decrypted = repo.getSummaryById(savedId)
            assertNotNull(decrypted)
            assertEquals("Ananya Verma", decrypted!!.callerLabel)
            assertEquals("Tomorrow's meeting", decrypted.reasonForCalling)
            assertEquals("HIGH", decrypted.urgency)
            assertEquals("GRANTED", decrypted.recordingConsentStatus)
            assertEquals("CALLER: Around 11 AM works.", decrypted.encryptedTranscript)
            assertEquals("voip_888", decrypted.linkedCallLogId)
        } finally {
            migratedDb.close()
            context.deleteDatabase(dbName)
        }
    }

    // -------------------------------------------------------------------------
    // 2. Stage 1 & 2: Boss Prompt + Answer Myself / Decline / SIM Block Safety
    // -------------------------------------------------------------------------

    @Test
    fun `incoming call prompts Boss with exact details and honors Answer Myself and Decline without auto AI`() {
        val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
        val callManager = CallManager(context, scope)
        val repo = CallSummaryRepository(database.callSummaryDao(), cryptoManager)
        val feasibility = CellularAudioFeasibilityEvaluator(context)
        val controller = CallReceptionistController(
            context = context,
            scope = scope,
            callManager = callManager,
            feasibilityEvaluator = feasibility,
            voipBridge = VoipReceptionistAudioBridge(context),
            callSummaryRepository = repo,
            callAiController = CallAiAssistantController(feasibility)
        )
        controller.syncSettings(NexorSettings(receptionistOwnerName = "Nimai", receptionistVoiceAnnouncementEnabled = true))

        try {
            var answered = false
            var rejected = false
            val callModel = ManagedCallUiModel(
                callId = "sim_call_1",
                callerName = "Priya Nair",
                phoneNumber = "+91 9811223344",
                displayLabel = "Priya Nair",
                contactPhotoUri = null,
                state = NexorCallState.RINGING,
                isIncoming = true,
                isEmergency = false,
                connectedAtElapsedMs = null
            )
            callManager.registerManagedCall(
                callId = "sim_call_1",
                delegate = object : CallSessionDelegate {
                    override fun answer() { answered = true }
                    override fun reject(reason: String?) { rejected = true }
                    override fun disconnect() {}
                    override fun hold() {}
                    override fun unhold() {}
                    override fun playDtmfTone(digit: Char) {}
                    override fun stopDtmfTone() {}
                },
                initialModel = callModel
            )

            controller.onIncomingCallDetected(callModel)
            val prompt = controller.uiState.value.ownerPromptText
            assertTrue(prompt.contains("Hi Boss, incoming call from Priya Nair"))
            assertTrue(prompt.contains("+91 9811223344"))
            assertTrue(prompt.contains("Should I answer, or should I handle the call?"))
            assertEquals("UNSET", controller.uiState.value.bossDecision)
            assertFalse("Must never auto-answer", answered)

            // Test Answer Myself
            assertTrue(controller.onOwnerChooseAnswerMyself("sim_call_1"))
            assertTrue(answered)
            assertEquals("ANSWER_MYSELF", controller.uiState.value.bossDecision)
            assertEquals(ReceptionistStage.OWNER_ANSWERING, controller.uiState.value.stage)

            // Test SIM Call Safety: NEXOR Handle must honestly transition to SIM_BLOCKED on cellular SIM
            controller.onIncomingCallDetected(callModel)
            val simHandleResult = controller.onOwnerChooseNexorHandle("sim_call_1")
            assertFalse("Carrier SIM call must honestly refuse fake two-way AI", simHandleResult)
            assertEquals(ReceptionistStage.SIM_BLOCKED, controller.uiState.value.stage)
            assertEquals("SIM_BLOCKED", controller.uiState.value.bossDecision)

            // Test Decline
            controller.onIncomingCallDetected(callModel)
            assertTrue(controller.onOwnerChooseDecline("sim_call_1"))
            assertTrue(rejected)
            assertEquals(ReceptionistStage.DECLINED, controller.uiState.value.stage)
            assertTrue(controller.uiState.value.statusDetail.contains("declined, Boss"))
        } finally {
            scope.cancel()
        }
    }

    // -------------------------------------------------------------------------
    // 3. Full 6-Stage VoIP/SIP Receptionist Workflow (Consent GRANTED vs DECLINED)
    // -------------------------------------------------------------------------

    @Test
    fun `full 6-stage VoIP receptionist flow identifies AI, extracts details, persists note, and prompts Boss`() = runBlocking {
        val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
        val repo = CallSummaryRepository(database.callSummaryDao(), cryptoManager)
        val feasibility = CellularAudioFeasibilityEvaluator(context)
        lateinit var controller: CallReceptionistController
        val callManager = CallManager(
            context = context,
            scope = scope,
            onAllCallsEndedCallback = { ended -> controller.endCallAndPrepareBossReport(ended) }
        )
        controller = CallReceptionistController(
            context = context,
            scope = scope,
            callManager = callManager,
            feasibilityEvaluator = feasibility,
            voipBridge = VoipReceptionistAudioBridge(context),
            callSummaryRepository = repo,
            callAiController = CallAiAssistantController(feasibility)
        )
        controller.syncSettings(
            NexorSettings(
                receptionistOwnerName = "Nimai",
                aiCallCloudProcessingAllowed = false
            )
        )

        try {
            val voipModel = controller.launchVoipReceptionistIncomingSession(
                callerName = "Karan Mehta",
                phoneNumber = "+91 9900112233"
            )
            assertEquals(CallTransportType.VOIP_SIP, controller.uiState.value.callTransport)

            // Stage 2B -> Stage 3: Boss chooses NEXOR Handle
            assertTrue(controller.onOwnerChooseNexorHandle(voipModel.callId))
            assertEquals(ReceptionistStage.ASKING_RECORDING_CONSENT, controller.uiState.value.stage)
            val greeting = controller.uiState.value.statusDetail
            assertTrue(greeting.contains("Hello! This is NEXOR, the AI assistant of Nimai."))
            assertTrue(greeting.contains("Boss is busy right now"))

            // Stage 3: Caller grants consent
            controller.onCallerSpeechTurn("Yes, sure you may transcribe this call.")
            assertEquals("GRANTED", controller.uiState.value.recordingConsentStatus)
            assertEquals(ReceptionistStage.CONVERSING, controller.uiState.value.stage)

            // Stage 4: Multi-turn meeting + time extraction (no unauthorized commitments)
            controller.onCallerSpeechTurn("I wanted to speak with Nimai regarding tomorrow's meeting.")
            pumpMainLooperUntil { controller.uiState.value.liveTurns.count { it.speaker == "CALLER" } >= 2 }
            pumpMainLooperUntil { controller.uiState.value.liveTurns.count { it.speaker == "NEXOR" } >= 4 }

            controller.onCallerSpeechTurn("Around 11 AM. Please ask him to confirm.")
            pumpMainLooperUntil { controller.uiState.value.liveTurns.count { it.speaker == "CALLER" } >= 3 }
            pumpMainLooperUntil { controller.uiState.value.liveTurns.count { it.speaker == "NEXOR" } >= 5 }

            // Stage 5: Disconnect call -> triggers endCallAndPrepareBossReport -> saves Room DB -> Stage 6 Boss Report
            assertTrue(callManager.disconnectCall(voipModel.callId))
            pumpMainLooperUntil { controller.uiState.value.stage == ReceptionistStage.REPORTING_TO_BOSS }

            val afterEndState = controller.uiState.value
            assertEquals(ReceptionistStage.REPORTING_TO_BOSS, afterEndState.stage)
            assertTrue(afterEndState.reportPromptText.contains("Boss, your call with Karan Mehta is finished."))
            assertTrue(afterEndState.reportPromptText.contains("Would you like me to read it?"))

            val savedNotes = repo.getAllSummariesSnapshot()
            assertEquals(1, savedNotes.size)
            val saved = savedNotes.first()
            assertEquals("Karan Mehta", saved.callerLabel)
            assertEquals("VOIP_SIP", saved.callTransport)
            assertEquals("GRANTED", saved.recordingConsentStatus)
            assertTrue(saved.reasonForCalling.contains("meeting", ignoreCase = true))
            assertTrue(saved.datesAndDeadlines.contains("11 AM", ignoreCase = true))
            assertTrue(saved.commitmentsMade.contains("None", ignoreCase = true))
            assertTrue(saved.encryptedTranscript.contains("Around 11 AM"))

            // Stage 6 YES -> Reading Summary -> Completed
            controller.onBossReportDecision(readAloud = true)
            assertEquals(ReceptionistStage.COMPLETED, controller.uiState.value.stage)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `declined recording consent guarantees zero transcript retained in state and database`() = runBlocking {
        val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
        val repo = CallSummaryRepository(database.callSummaryDao(), cryptoManager)
        val feasibility = CellularAudioFeasibilityEvaluator(context)
        lateinit var controller: CallReceptionistController
        val callManager = CallManager(
            context = context,
            scope = scope,
            onAllCallsEndedCallback = { ended -> controller.endCallAndPrepareBossReport(ended) }
        )
        controller = CallReceptionistController(
            context = context,
            scope = scope,
            callManager = callManager,
            feasibilityEvaluator = feasibility,
            voipBridge = VoipReceptionistAudioBridge(context),
            callSummaryRepository = repo,
            callAiController = CallAiAssistantController(feasibility)
        )

        try {
            val voipModel = controller.launchVoipReceptionistIncomingSession("Sonia Rao", "+91 9810010010")
            controller.onOwnerChooseNexorHandle(voipModel.callId)

            // Caller declines recording/transcription
            controller.onCallerSpeechTurn("No, please do not record or keep a transcript.")
            assertEquals("DECLINED", controller.uiState.value.recordingConsentStatus)
            assertTrue(controller.uiState.value.liveTurns.isEmpty())

            controller.onCallerSpeechTurn("Urgent payment update for today invoice 4500.")
            pumpMainLooperUntil { controller.uiState.value.isAiListening }
            assertTrue("Live transcript UI turns must stay empty when consent declined", controller.uiState.value.liveTurns.isEmpty())

            callManager.disconnectCall(voipModel.callId)
            pumpMainLooperUntil { controller.uiState.value.stage == ReceptionistStage.REPORTING_TO_BOSS }

            val saved = repo.getAllSummariesSnapshot().first()
            assertEquals("DECLINED", saved.recordingConsentStatus)
            assertEquals("", saved.encryptedTranscript)
            assertEquals("HIGH", saved.urgency)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `voice parser handles English, Hindi, and Hinglish owner decisions cleanly`() {
        assertEquals(com.example.engine.call.OwnerVoiceDecision.ANSWER_MYSELF, ReceptionistNoteExtractor.parseOwnerVoiceDecision("I'll answer myself"))
        assertEquals(com.example.engine.call.OwnerVoiceDecision.NEXOR_HANDLE, ReceptionistNoteExtractor.parseOwnerVoiceDecision("NEXOR tum uthao aur handle the call"))
        assertEquals(com.example.engine.call.OwnerVoiceDecision.DECLINE, ReceptionistNoteExtractor.parseOwnerVoiceDecision("Please decline call kaat do"))
        assertEquals(com.example.engine.call.YesNoDecision.YES, ReceptionistNoteExtractor.parseYesNo("Haan batao please"))
        assertEquals(com.example.engine.call.YesNoDecision.NO, ReceptionistNoteExtractor.parseYesNo("Not now, later"))
    }

    // -------------------------------------------------------------------------
    // 4. Dashboard Compose UI: Status Card, Note Rendering & Edit Flow
    // -------------------------------------------------------------------------

    @Test
    fun `receptionistDashboardScreen renders status card, saved structured note, edit and delete actions`() {
        val viewModel = NexorViewModel(context.applicationContext as Application)
        runBlocking {
            viewModel.clearAllCallSummaries()
            (context.applicationContext as NexorApplication).callSummaryRepository.saveStructuredReceptionistNote(
                callId = "ui_note_1",
                callTransport = "VOIP_SIP",
                callerLabel = "Vikram Joshi",
                rawPhoneNumber = "+91 9820011223",
                callDirection = "INCOMING",
                durationSeconds = 55L,
                aiAssisted = true,
                reasonForCalling = "Project kickoff agenda",
                summaryText = "Vikram called regarding Project kickoff agenda.",
                discussionPoints = "1. Requested agenda review.",
                callerRequests = "Send updated PDF",
                datesAndDeadlines = "Friday, 4 PM",
                commitmentsMade = "None",
                followUpActions = "Send updated PDF to Vikram.",
                urgency = "MEDIUM",
                recordingConsentStatus = "GRANTED",
                transcriptText = "CALLER: Please send updated PDF by Friday 4 PM.",
                bossDecision = "NEXOR_HANDLE"
            )
        }

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true) {
                ReceptionistDashboardScreen(viewModel = viewModel)
            }
        }

        composeTestRule.onNodeWithTag("receptionist_status_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("start_voip_receptionist_btn").assertIsDisplayed()

        val summaryId = runBlocking {
            (context.applicationContext as NexorApplication).callSummaryRepository.getAllSummariesSnapshot().first().id
        }

        composeTestRule.waitUntil(timeoutMillis = 3_000L) {
            runCatching {
                composeTestRule.onNodeWithTag("receptionist_lazy_list")
                    .performScrollToNode(hasTestTag("receptionist_note_card_$summaryId"))
                composeTestRule.onNodeWithText("Vikram Joshi").assertIsDisplayed()
                true
            }.getOrDefault(false)
        }
        composeTestRule.onNodeWithTag("receptionist_lazy_list")
            .performScrollToNode(hasTestTag("receptionist_note_card_$summaryId"))
        composeTestRule.onNodeWithText("Vikram Joshi").assertIsDisplayed()
        composeTestRule.onNodeWithText("Project kickoff agenda").assertIsDisplayed()

        // Swipe up slightly so bottom Edit button of the tall card is inside viewport
        composeTestRule.onNodeWithTag("receptionist_lazy_list").performTouchInput { swipeUp() }
        composeTestRule.waitForIdle()

        // Open Edit dialog on saved summary
        composeTestRule.onNodeWithTag("receptionist_note_edit_$summaryId")
            .assertIsDisplayed()
            .performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("edit_note_caller_input")
            .assertIsDisplayed()
            .performTextReplacement("Vikram Joshi Jr")
        composeTestRule.onNodeWithTag("save_edited_note_btn").performClick()

        composeTestRule.waitUntil(timeoutMillis = 5_000L) {
            ShadowLooper.idleMainLooper()
            runCatching {
                composeTestRule.onNodeWithTag("receptionist_lazy_list").performTouchInput { swipeDown() }
                composeTestRule.onNodeWithTag("receptionist_lazy_list")
                    .performScrollToNode(hasTestTag("receptionist_note_card_$summaryId"))
                composeTestRule.onNodeWithText("Vikram Joshi Jr").assertIsDisplayed()
                true
            }.getOrDefault(false)
        }
    }
}
