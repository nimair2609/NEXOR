package com.example

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.media.AudioManager
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.NexorDatabase
import com.example.data.model.AssistantVisualState
import com.example.data.model.PendingConfirmationAction
import com.example.data.repository.MemoryRepository
import com.example.data.repository.NexorSettings
import com.example.data.repository.NoteRepository
import com.example.data.repository.NotificationRepository
import com.example.engine.ai.ConversationContextManager
import com.example.engine.ai.LocalIntentFallbackEngine
import com.example.engine.ai.MultiProviderAiEngine
import com.example.engine.companion.EmotionalMentorEngine
import com.example.engine.companion.ProactiveCompanionEngine
import com.example.engine.control.PhoneControlEngine
import com.example.engine.control.WhatsAppController
import com.example.engine.control.WhatsAppNotificationCache
import com.example.engine.control.WhatsAppReplyAssistant
import com.example.engine.control.WhatsAppReplyTone
import com.example.engine.search.InternetSearchEngine
import com.example.security.NexorCryptoManager
import com.example.ui.screens.AssistantScreen
import com.example.ui.screens.MemoryManagerScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.WhatsAppHubScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.NexorViewModel
import java.io.File
import java.io.FileOutputStream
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
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NexorCompanionUpgradeTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var database: NexorDatabase
    private lateinit var notificationRepo: NotificationRepository
    private lateinit var memoryRepo: MemoryRepository
    private lateinit var noteRepo: NoteRepository
    private lateinit var whatsAppController: WhatsAppController
    private lateinit var fallbackEngine: LocalIntentFallbackEngine

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        WhatsAppNotificationCache.clear()
        database = Room.inMemoryDatabaseBuilder(context, NexorDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val crypto = NexorCryptoManager()
        notificationRepo = NotificationRepository(database.notificationDao(), crypto)
        memoryRepo = MemoryRepository(database.memoryDao(), crypto)
        noteRepo = NoteRepository(database.noteDao(), crypto)
        whatsAppController = WhatsAppController(context, notificationRepo)
        fallbackEngine = LocalIntentFallbackEngine(
            phoneControlEngine = PhoneControlEngine(context),
            whatsAppController = whatsAppController,
            noteRepository = noteRepo,
            notificationRepository = notificationRepo,
            internetSearchEngine = InternetSearchEngine()
        )
    }

    @After
    fun tearDown() {
        WhatsAppNotificationCache.clear()
        database.close()
    }

    @Test
    fun `whatsappNotificationCache normalizes sender names and detects media markers`() {
        assertEquals("Rahul", WhatsAppNotificationCache.normalizeSenderName("Rahul (3 messages)"))
        assertEquals("Mom", WhatsAppNotificationCache.normalizeSenderName("Mom (1 message)"))
        assertEquals("PHOTO", WhatsAppNotificationCache.detectMediaTypeFromText("📷 Photo"))
        assertEquals("AUDIO", WhatsAppNotificationCache.detectMediaTypeFromText("🎤 Voice message (0:14)"))
        assertEquals("DOCUMENT", WhatsAppNotificationCache.detectMediaTypeFromText("📄 invoice.pdf"))
    }

    @Test
    fun `whatsappController groups multiple unread messages by sender and reads specific sender`() = runBlocking {
        notificationRepo.recordNotification(
            packageName = "com.whatsapp",
            appName = "WhatsApp",
            title = "Rahul (2 messages)",
            text = "Hey, want to meet tomorrow?",
            isWhatsApp = true
        )
        notificationRepo.recordNotification(
            packageName = "com.whatsapp",
            appName = "WhatsApp",
            title = "Rahul",
            text = "What time will you be available?",
            isWhatsApp = true
        )
        notificationRepo.recordNotification(
            packageName = "com.whatsapp",
            appName = "WhatsApp",
            title = "Mom",
            text = "Call me once you reach home beta.",
            isWhatsApp = true
        )

        val groups = whatsAppController.getGroupedUnreadThreads()
        assertEquals(2, groups.size)

        val overview = whatsAppController.getConversationalOverview()
        assertTrue("Overview should address Boss: $overview", overview.contains("Boss"))
        assertTrue("Overview should group Rahul's messages: $overview", overview.contains("Rahul"))
        assertTrue("Overview should mention Mom: $overview", overview.contains("Mom"))
        assertTrue("Overview should offer to read them: $overview", overview.contains("Should I read them?"))

        val (rahulGroup, rahulSpeech) = whatsAppController.readMessagesFromSender("Rahul")
        assertNotNull(rahulGroup)
        assertTrue(rahulSpeech.contains("Rahul"))
        assertTrue(rahulSpeech.contains("meet tomorrow"))
        assertTrue(rahulSpeech.contains("reply", ignoreCase = true))
    }

    @Test
    fun `whatsappReplyAssistant generates natural human replies across tones without robotic phrases`() {
        val friendly = WhatsAppReplyAssistant.draftHumanReply(
            recipient = "Rahul",
            rawIntent = "on my way",
            incomingContext = "Bro, where are you?",
            tone = WhatsAppReplyTone.FRIENDLY
        )
        assertFalse(friendly.contains("currently travelling", ignoreCase = true))
        assertTrue(friendly.contains("on my way", ignoreCase = true))

        val hinglish = WhatsAppReplyAssistant.draftHumanReply(
            recipient = "Rahul",
            rawIntent = "on my way",
            incomingContext = "Bro, where are you?",
            tone = WhatsAppReplyTone.HINGLISH
        )
        assertTrue(hinglish.contains("nikal", ignoreCase = true) || hinglish.contains("aa raha", ignoreCase = true))

        val momCaring = WhatsAppReplyAssistant.draftHumanReply(
            recipient = "Mom",
            rawIntent = "I'll call her later",
            incomingContext = "",
            tone = WhatsAppReplyTone.CARING
        )
        assertTrue(momCaring.contains("Mom", ignoreCase = true) && momCaring.contains("call", ignoreCase = true))

        val funny = WhatsAppReplyAssistant.draftHumanReply(
            recipient = "Rahul",
            rawIntent = "on my way",
            incomingContext = "Bro, where are you?",
            tone = WhatsAppReplyTone.FUNNY
        )
        assertTrue(funny.isNotBlank() && !funny.contains("currently travelling", ignoreCase = true))
    }

    @Test
    fun `localIntentFallback supports unread queries, Tell Mom, Reply casually, Say, and Show Draft Only`() = runBlocking {
        notificationRepo.recordNotification(
            packageName = "com.whatsapp",
            appName = "WhatsApp",
            title = "Rahul",
            text = "Bro, where are you?",
            isWhatsApp = true
        )

        val unreadQuery = fallbackEngine.processIntent("Any new WhatsApp messages?", emptyList())
        assertTrue(unreadQuery.handled)
        assertTrue(unreadQuery.speechResponse.contains("Rahul"))

        val summarizeQuery = fallbackEngine.processIntent("Summarize my WhatsApp notifications", emptyList())
        assertTrue(summarizeQuery.handled)
        assertTrue(summarizeQuery.speechResponse.contains("Rahul"))

        val tellMom = fallbackEngine.processIntent("Tell Mom I'll call her later", emptyList())
        assertTrue(tellMom.handled)
        assertTrue(tellMom.requiresConfirmation)
        assertTrue(tellMom.pendingAction is PendingConfirmationAction.SendWhatsAppMessage)
        assertEquals("Mom", tellMom.pendingAction?.targetRecipient)

        val sayCommand = fallbackEngine.processIntent(
            rawPrompt = "Say I'm on my way",
            personalMemories = emptyList(),
            activeWhatsAppSender = "Rahul"
        )
        assertTrue(sayCommand.handled)
        assertTrue(sayCommand.requiresConfirmation)

        val casualReply = fallbackEngine.processIntent(
            rawPrompt = "Reply casually",
            personalMemories = emptyList(),
            activeWhatsAppSender = "Rahul"
        )
        assertTrue(casualReply.handled)
        assertTrue(casualReply.requiresConfirmation)

        val justShow = fallbackEngine.processIntent(
            rawPrompt = "Don't send it, just show me",
            personalMemories = emptyList(),
            activeWhatsAppSender = "Rahul"
        )
        assertTrue(justShow.handled)
        assertFalse(justShow.requiresConfirmation)
    }

    @Test
    fun `whatsapp photo notification is honest when image is inaccessible and loads valid temp image safely`() = runBlocking {
        notificationRepo.recordNotification(
            packageName = "com.whatsapp",
            appName = "WhatsApp",
            title = "Rahul",
            text = "📷 Photo",
            isWhatsApp = true
        )

        val overview = whatsAppController.getConversationalOverview()
        assertTrue("Should ask Boss whether to check photo: $overview", overview.contains("Rahul") && overview.contains("photo", ignoreCase = true))
        assertFalse("Must never fabricate image contents from notification only", overview.contains("wearing") || overview.contains("standing"))

        // Non-existent / restricted URI safely returns null instead of throwing or fabricating
        assertNull(whatsAppController.loadAccessibleBitmap("content://com.whatsapp.provider/private/99999.jpg"))

        // Legitimate user-accessible file URI decodes cleanly
        val tempFile = File(context.cacheDir, "test_whatsapp_photo.png")
        val bmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        FileOutputStream(tempFile).use { out -> bmp.compress(Bitmap.CompressFormat.PNG, 100, out) }
        val loaded = whatsAppController.loadAccessibleBitmap(Uri.fromFile(tempFile).toString())
        assertNotNull(loaded)
        tempFile.delete()
        Unit
    }

    @Test
    fun `proactiveCompanionEngine never repeats asked topics and supports follow-up explanations`() {
        val engine = ProactiveCompanionEngine()
        val settings = NexorSettings(
            proactiveConversationsEnabled = true,
            proactiveTopics = "Nature,Space,Science,Life,Humor"
        )
        val seenTopics = mutableSetOf<String>()
        repeat(5) {
            val prompt = engine.generateNextPrompt(settings, preferIdleCuriosity = true)
            assertTrue("Should address Boss: ${prompt.message}", prompt.message.contains("Boss"))
            assertTrue("Should not repeat topic ${prompt.topicId}", seenTopics.add(prompt.topicId))
        }

        val dogsPrompt = ProactiveCompanionEngine().apply {
            // Generate prompts until dogs_bark_vehicles or verify direct follow-up lookup via a topic-matching cycle
        }
        // Explicitly test follow-up state using a custom topic preference targeting Nature
        val natureOnlySettings = settings.copy(proactiveTopics = "Nature")
        val firstNature = dogsPrompt.generateNextPrompt(natureOnlySettings, preferIdleCuriosity = true)
        val followUp = dogsPrompt.getFollowUpForUserReply("Why?")
        assertNotNull("Expected follow-up explanation for ${firstNature.topicId}", followUp)
    }

    @Test
    fun `proactiveCompanionEngine respects quiet hours midnight wrap, active music, and active voice states`() {
        val engine = ProactiveCompanionEngine()
        val settings = NexorSettings(
            proactiveConversationsEnabled = true,
            quietHoursEnabled = true,
            quietHoursStartHour = 22,
            quietHoursEndHour = 7,
            proactiveAllowMusicInterrupt = false
        )

        // Midnight-wrapping quiet hours block 23:00 and 03:00, allow 14:00
        val nightBlock = engine.evaluateTiming(settings, context, AssistantVisualState.IDLE, lastUserInteractionMs = 0L, hourOfDayOverride = 23)
        assertFalse(nightBlock.allowed)

        val earlyMorningBlock = engine.evaluateTiming(settings, context, AssistantVisualState.IDLE, lastUserInteractionMs = 0L, hourOfDayOverride = 3)
        assertFalse(earlyMorningBlock.allowed)

        val afternoonAllowed = engine.evaluateTiming(settings, context, AssistantVisualState.IDLE, lastUserInteractionMs = 0L, hourOfDayOverride = 14)
        assertTrue(afternoonAllowed.allowed)

        // Active conversation / speaking state blocks
        val speakingBlock = engine.evaluateTiming(settings, context, AssistantVisualState.SPEAKING, lastUserInteractionMs = 0L, hourOfDayOverride = 14)
        assertFalse(speakingBlock.allowed)

        // Active music blocks unless explicitly allowed
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        Shadows.shadowOf(audioManager).setIsMusicActive(true)
        val musicBlock = engine.evaluateTiming(settings, context, AssistantVisualState.IDLE, lastUserInteractionMs = 0L, hourOfDayOverride = 14)
        assertFalse(musicBlock.allowed)

        val musicAllowed = engine.evaluateTiming(
            settings.copy(proactiveAllowMusicInterrupt = true),
            context,
            AssistantVisualState.IDLE,
            lastUserInteractionMs = 0L,
            hourOfDayOverride = 14
        )
        assertTrue(musicAllowed.allowed)
        Shadows.shadowOf(audioManager).setIsMusicActive(false)
    }

    @Test
    fun `emotionalMentorEngine requires multiple signals, avoids diagnosis, and pushes back gently on unhealthy choices`() {
        val mentor = EmotionalMentorEngine()
        val settings = NexorSettings(emotionalAnalysisEnabled = true, voiceToneCuesEnabled = false)

        // Single mild isolated cue should NOT jump to conclusions
        val singleSignal = mentor.assessEmotionalCues(
            recentUserTurns = emptyList(),
            currentInput = "ok",
            settings = settings,
            currentHour = 14
        )
        assertEquals("NEUTRAL", singleSignal.detectedMoodTag)
        assertNull(singleSignal.tentativeObservation)

        // Two+ corroborating cues (explicit wording + exhaustion / late-night) triggers tentative support
        val multiSignal = mentor.assessEmotionalCues(
            recentUserTurns = listOf("It's been a super long day with endless pressure"),
            currentInput = "Honestly I am so exhausted tonight",
            settings = settings,
            currentHour = 23
        )
        assertTrue(multiSignal.confidenceSignalsCount >= 2)
        assertTrue(multiSignal.detectedMoodTag != "NEUTRAL")
        assertNotNull(multiSignal.tentativeObservation)
        assertTrue(
            "Should use tentative phrasing: ${multiSignal.tentativeObservation}",
            multiSignal.tentativeObservation!!.contains("seem", ignoreCase = true) ||
                multiSignal.tentativeObservation!!.contains("sounds like", ignoreCase = true)
        )
        assertFalse(multiSignal.tentativeObservation!!.contains("depressed", ignoreCase = true))

        // Disabled emotional analysis yields DISABLED
        val disabled = mentor.assessEmotionalCues(
            recentUserTurns = listOf("exhausted"),
            currentInput = "I am exhausted and overwhelmed",
            settings = settings.copy(emotionalAnalysisEnabled = false),
            currentHour = 23
        )
        assertEquals("DISABLED", disabled.detectedMoodTag)

        // Respectful mentor pushback on impulsive/unhealthy plan
        val pushback = mentor.generateLocalMentorResponse(
            input = "I'll just skip sleep all week to finish",
            assessment = multiSignal
        )
        assertTrue(pushback.contains("Boss") && pushback.contains("sleep", ignoreCase = true))
    }

    @Test
    fun `aiPersonality uses warm Boss identity and removes repetitive robotic opener`() {
        val ai = MultiProviderAiEngine(context = context)
        val offlineHello = ai.generateOfflineResponse("hello", emptyList())
        assertTrue("Offline reply should address Boss: $offlineHello", offlineHello.contains("Boss"))
        assertFalse("Must avoid repetitive opener", offlineHello.contains("How can I help you today", ignoreCase = true))

        val sarvamMessages = ai.buildSarvamMessages(
            userPrompt = "Hey NEXOR, what's up?",
            conversationHistory = emptyList(),
            personalMemories = emptyList(),
            recentSearchContext = emptyList(),
            preferredLanguage = "AUTO",
            mentorGuidance = "User may seem tired"
        )
        val systemMsg = sarvamMessages.optJSONObject(0)?.optString("content").orEmpty()
        assertTrue(systemMsg.contains("Boss"))
        assertTrue(systemMsg.contains("User may seem tired"))
        assertFalse(systemMsg.contains("How can I help you today", ignoreCase = true))
    }

    @Test
    fun `memoryRepository supports GOALS tier, inline updateMemory, clearAll, and retention toggle`() = runBlocking {
        val prefs = (context.applicationContext as NexorApplication).preferencesRepository
        prefs.updateConversationMemoryEnabled(false)
        assertFalse(prefs.settingsFlow.first().conversationMemoryEnabled)
        prefs.updateConversationMemoryEnabled(true)

        memoryRepo.saveMemory(MemoryRepository.CATEGORY_GOALS, "Morning Run", "Run 5km three times a week")
        val saved = memoryRepo.getMemoriesSnapshot().first { it.title == "Morning Run" }
        assertEquals(MemoryRepository.CATEGORY_GOALS, saved.category)

        memoryRepo.updateMemory(saved.copy(content = "Run 5km four times a week"))
        val updated = memoryRepo.getMemoriesSnapshot().first { it.id == saved.id }
        assertEquals("Run 5km four times a week", updated.content)

        memoryRepo.clearAll()
        assertTrue(memoryRepo.getMemoriesSnapshot().isEmpty())
    }

    @Test
    fun `conversationContextManager tracks whatsapp draft and resolves pronouns cleanly`() {
        val ctx = ConversationContextManager()
        ctx.recordWhatsAppThread(sender = "Rahul", incomingContext = "Where are you?", draft = "On my way!", tone = WhatsAppReplyTone.CASUAL)
        assertEquals("reply to Rahul", ctx.resolveReferences("reply to him"))
        assertEquals("text Rahul", ctx.resolveReferences("message him"))
        assertEquals("Rahul", ctx.lastWhatsAppSender)
        assertEquals("On my way!", ctx.lastWhatsAppDraft)
    }

    @Test
    fun `assistantAndWhatsAppScreens render Boss greeting and WhatsApp controls`() {
        val viewModel = NexorViewModel(context.applicationContext as Application)
        var screen by mutableIntStateOf(0)

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true) {
                when (screen) {
                    0 -> AssistantScreen(viewModel = viewModel)
                    1 -> WhatsAppHubScreen(viewModel = viewModel)
                    2 -> MemoryManagerScreen(viewModel = viewModel)
                    else -> SettingsScreen(viewModel = viewModel)
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Hey Boss").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pick_photo_button").assertIsDisplayed()

        composeTestRule.runOnUiThread { screen = 1 }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("whatsapp_hub_lazy_list").performScrollToNode(hasTestTag("show_draft_only_button"))
        composeTestRule.onNodeWithTag("show_draft_only_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("whatsapp_pick_photo_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("whatsapp_hub_lazy_list").performScrollToNode(hasTestTag("summarize_whatsapp_button"))
        composeTestRule.onNodeWithTag("summarize_whatsapp_button").assertIsDisplayed()

        composeTestRule.runOnUiThread { screen = 2 }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("memory_enabled_switch").assertIsDisplayed()

        composeTestRule.runOnUiThread { screen = 3 }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("companion_mentor_settings_panel").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("proactive_conversations_switch").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("emotional_analysis_switch").performScrollTo().assertIsDisplayed()
    }
}
