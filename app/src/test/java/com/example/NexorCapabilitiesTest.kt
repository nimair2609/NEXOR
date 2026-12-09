package com.example

import android.content.Context
import android.content.pm.PackageManager
import android.os.Looper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.NexorDatabase
import com.example.data.repository.ChatRepository
import com.example.data.repository.MemoryRepository
import com.example.data.repository.NexorPreferencesRepository
import com.example.data.repository.NexorSettings
import com.example.data.repository.NoteRepository
import com.example.data.repository.NotificationRepository
import com.example.data.repository.VoiceAuthRepository
import com.example.engine.NexorOrchestrator
import com.example.engine.ai.ClarificationDecision
import com.example.engine.ai.ConversationContextManager
import com.example.engine.ai.GeminiAiEngine
import com.example.engine.ai.LocalIntentFallbackEngine
import com.example.engine.ai.MultiProviderAiEngine
import com.example.engine.ai.PendingClarification
import com.example.engine.control.ContactMatch
import com.example.engine.control.PhoneControlEngine
import com.example.engine.control.WhatsAppController
import com.example.engine.control.action.ActionRegistry
import com.example.engine.search.InternetSearchEngine
import com.example.engine.search.SearchResultItem
import com.example.engine.voice.ElevenLabsTtsEngine
import com.example.engine.voice.SarvamTtsEngine
import com.example.security.NexorCryptoManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NexorCapabilitiesTest {

    private lateinit var context: Context
    private lateinit var cryptoManager: NexorCryptoManager
    private lateinit var database: NexorDatabase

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
    // 1. JARVIS Short-Term Context, Clarifications & Disambiguation
    // -------------------------------------------------------------------------

    @Test
    fun `conversationContextManager resolves pronouns, yes-no replies, and contact candidates`() {
        val ctx = ConversationContextManager()

        ctx.recordAppOpened("WhatsApp")
        assertEquals("open WhatsApp", ctx.resolveReferences("open that app"))
        assertEquals("open WhatsApp", ctx.resolveReferences("open it"))

        ctx.recordContactReferenced("Rahul Verma", "+919876543210")
        assertEquals("call Rahul Verma", ctx.resolveReferences("call him"))
        assertEquals("text Rahul Verma", ctx.resolveReferences("message her"))

        assertEquals(ClarificationDecision.AFFIRMATIVE, ctx.classifyYesNo("Yes, please"))
        assertEquals(ClarificationDecision.AFFIRMATIVE, ctx.classifyYesNo("haan"))
        assertEquals(ClarificationDecision.NEGATIVE, ctx.classifyYesNo("nahi"))
        assertEquals(ClarificationDecision.NEGATIVE, ctx.classifyYesNo("না"))
        assertEquals(ClarificationDecision.ALTERNATIVE, ctx.classifyYesNo("lofi beats"))

        val candidates = listOf(
            ContactMatch("Rahul Sharma", "+911111111111"),
            ContactMatch("Rahul Verma", "+912222222222"),
            ContactMatch("Rahul Dev", "+913333333333")
        )
        assertEquals("Rahul Verma", ctx.selectContactCandidate("second one", candidates)?.displayName)
        assertEquals("Rahul Dev", ctx.selectContactCandidate("Rahul Dev", candidates)?.displayName)
        assertEquals("Rahul Sharma", ctx.selectContactCandidate("1", candidates)?.displayName)
    }

    // -------------------------------------------------------------------------
    // 2. Unified Non-Gemini Action Directive Parsing & Allowlist Safety
    // -------------------------------------------------------------------------

    @Test
    fun `multiProviderAiEngine extracts valid allowlisted action directives and blocks unsafe tools`() {
        val multi = MultiProviderAiEngine(context = context)
        val gemini = GeminiAiEngine()

        val rawSarvamReply = """Opening WhatsApp for you right away. <<NEXOR_ACTION:{"tool":"open_app","args":{"app_name":"WhatsApp"}}>>"""
        val parsed = multi.parseAiActionDirective(rawSarvamReply)
        assertEquals("Opening WhatsApp for you right away.", parsed.spokenText)
        assertEquals("open_app", parsed.toolName)
        assertEquals("WhatsApp", parsed.args["app_name"])
        assertTrue(gemini.validateToolArguments(parsed.toolName!!, parsed.args).isSuccess)

        // Arbitrary/unallowlisted tool must be rejected by validator
        val unsafeReply = """Running command. <<NEXOR_ACTION:{"tool":"exec_shell","args":{"cmd":"rm -rf /"}}>>"""
        val unsafeParsed = multi.parseAiActionDirective(unsafeReply)
        assertEquals("exec_shell", unsafeParsed.toolName)
        assertTrue(gemini.validateToolArguments(unsafeParsed.toolName!!, unsafeParsed.args).isFailure)

        // Malformed JSON must degrade gracefully without crashing or firing actions
        val brokenReply = """Sure! <<NEXOR_ACTION:{not valid json>>"""
        val brokenParsed = multi.parseAiActionDirective(brokenReply)
        assertNull(brokenParsed.toolName)
        assertTrue(brokenParsed.spokenText.contains("Sure!"))
    }

    // -------------------------------------------------------------------------
    // 3. ElevenLabs Netlify Proxy URL, Configurable Voice ID & Bengali Fallback
    // -------------------------------------------------------------------------

    @Test
    fun `elevenLabsTtsEngine supports Netlify function URLs, custom voice IDs, and honest Bengali fallback`() {
        val engine = ElevenLabsTtsEngine(context = context, cryptoManager = cryptoManager)

        val netlifyUrl = "https://nexor-assistant.netlify.app/.netlify/functions/elevenlabs"
        assertEquals(netlifyUrl, engine.buildStreamUrl(netlifyUrl, "CustomVoiceId12345"))
        assertEquals(
            "$netlifyUrl?action=test&voice_id=CustomVoiceId12345",
            engine.buildTestUrl(netlifyUrl, "CustomVoiceId12345")
        )

        // Blank or invalid voice ID reverts safely to default voice
        assertEquals(ElevenLabsTtsEngine.LOCKED_VOICE_ID, engine.resolveVoiceId(""))
        assertEquals("CustomVoiceId12345", engine.resolveVoiceId("CustomVoiceId12345"))

        val (enSupported, _) = engine.validateLanguageSupport("en-IN", "Hello, how can I help?")
        assertTrue(enSupported)

        val (bnCodeSupported, bnReason) = engine.validateLanguageSupport("bn-IN", "Hello")
        assertFalse(bnCodeSupported)
        assertTrue(bnReason.contains("Bengali", ignoreCase = true))

        val (bnScriptSupported, _) = engine.validateLanguageSupport("AUTO", "আজকের আবহাওয়া কেমন?")
        assertFalse(bnScriptSupported)
    }

    // -------------------------------------------------------------------------
    // 4. Sarvam Bulbul TTS Routing & Lifecycle Safety
    // -------------------------------------------------------------------------

    @Test
    fun `sarvamTtsEngine resolves backend route safely, detects Hindi and Bengali, and stops cleanly`() {
        val sarvam = SarvamTtsEngine(context = context, cryptoManager = cryptoManager)

        // Must never post Sarvam payloads to an ElevenLabs Netlify function endpoint
        assertNull(sarvam.resolveProxyTtsUrl("https://site.netlify.app/.netlify/functions/elevenlabs"))
        assertEquals(
            "https://nexor-api.example.com/api/tts/sarvam",
            sarvam.resolveProxyTtsUrl("https://nexor-api.example.com/")
        )

        assertEquals("bn-IN", sarvam.resolveLanguageCode("AUTO", "আজকের খবর বলো"))
        assertEquals("hi-IN", sarvam.resolveLanguageCode("AUTO", "आज का मौसम कैसा है?"))
        assertEquals("en-IN", sarvam.resolveLanguageCode("AUTO", "Turn on the flashlight"))

        sarvam.stop()
        sarvam.interrupt()
        assertFalse(sarvam.isSpeaking())
    }

    // -------------------------------------------------------------------------
    // 5. Bengali Intents, Calendar Agenda & Live Search Queries
    // -------------------------------------------------------------------------

    @Test
    fun `localIntentEngine handles Bengali commands and calendar agenda queries`() = runBlocking {
        val noteRepo = NoteRepository(database.noteDao(), cryptoManager)
        val notifRepo = NotificationRepository(database.notificationDao(), cryptoManager)
        val phoneControl = PhoneControlEngine(context)
        val whatsApp = WhatsAppController(context, notifRepo)
        val engine = LocalIntentFallbackEngine(
            phoneControlEngine = phoneControl,
            whatsAppController = whatsApp,
            noteRepository = noteRepo,
            notificationRepository = notifRepo,
            internetSearchEngine = InternetSearchEngine()
        )

        noteRepo.saveTask(title = "Dentist appointment", deadline = "5 PM", priority = "HIGH")

        val agendaResult = engine.processIntent("What's on my calendar today?", emptyList())
        assertTrue(agendaResult.handled)
        assertEquals(ActionRegistry.ACTION_GET_AGENDA, agendaResult.actionId)
        assertTrue(agendaResult.speechResponse.contains("Dentist appointment"))

        val bnTime = engine.processIntent("সময় কত", emptyList())
        assertTrue(bnTime.handled)
        assertEquals(ActionRegistry.ACTION_GET_TIME, bnTime.actionId)

        val bnAgenda = engine.processIntent("আমার ক্যালেন্ডার দেখাও", emptyList())
        assertTrue(bnAgenda.handled)
        assertEquals(ActionRegistry.ACTION_GET_AGENDA, bnAgenda.actionId)

        assertTrue(engine.isInternetSearchQuery("what's the weather in kolkata"))
        assertTrue(engine.isInternetSearchQuery("আজকের খবর"))
        assertTrue(engine.isInternetSearchQuery("cricket score today"))
    }

    @Test
    fun `internetSearchEngine plans multilingual queries and preserves source attribution`() = runBlocking {
        val capturedUrls = mutableListOf<String>()
        val mockClient = okhttp3.OkHttpClient.Builder()
            .addInterceptor(okhttp3.Interceptor { chain ->
                val url = chain.request().url.toString()
                capturedUrls.add(url)
                val xml = """
                    <rss><channel><item>
                      <title>Kolkata 31C Partly Cloudy - Weather Desk</title>
                      <link>https://weather.example.com/kolkata</link>
                      <description>Light breeze with humidity at 68%.</description>
                      <source>Weather Desk</source>
                      <pubDate>Today 10:00 AM</pubDate>
                    </item></channel></rss>
                """.trimIndent()
                okhttp3.Response.Builder()
                    .request(chain.request())
                    .protocol(okhttp3.Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(
                        xml.let {
                            @Suppress("DEPRECATION")
                            okhttp3.ResponseBody.create(null, it)
                        }
                    )
                    .build()
            })
            .build()

        val searchEngine = InternetSearchEngine(client = mockClient)
        val bnRes = searchEngine.search("আজকের খবর")
        assertTrue(bnRes.isSuccess)
        assertTrue(capturedUrls.any { it.contains("hl=bn") })

        val hiRes = searchEngine.search("आज की खबर")
        assertTrue(hiRes.isSuccess)
        assertTrue(capturedUrls.any { it.contains("hl=hi") })

        val weatherNews = searchEngine.search("weather today Kolkata")
        assertTrue(weatherNews.isSuccess)
        assertTrue(weatherNews.summary.contains("Weather Desk"))
        assertTrue(weatherNews.summary.contains("Today 10:00 AM"))
        assertTrue(weatherNews.summary.contains("Kolkata 31C"))
    }

    // -------------------------------------------------------------------------
    // 6. Orchestrator Stage-2 Wake Verification & Multi-Turn Clarification Flow
    // -------------------------------------------------------------------------

    @Test
    fun `orchestrator parses Hey NR wake phrase and completes multi-turn music clarification`() = runBlocking {
        val testScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
        val prefsRepo = NexorPreferencesRepository(context, cryptoManager)
        val memoryRepo = MemoryRepository(database.memoryDao(), cryptoManager)
        val noteRepo = NoteRepository(database.noteDao(), cryptoManager)
        val chatRepo = ChatRepository(database.chatDao(), cryptoManager)
        val notifRepo = NotificationRepository(database.notificationDao(), cryptoManager)
        val voiceRepo = VoiceAuthRepository(database.voiceProfileDao())

        val orchestrator = NexorOrchestrator(
            context = context,
            scope = testScope,
            preferencesRepository = prefsRepo,
            memoryRepository = memoryRepo,
            noteRepository = noteRepo,
            chatRepository = chatRepo,
            notificationRepository = notifRepo,
            voiceAuthRepository = voiceRepo
        )

        try {
            orchestrator.initialize()
            prefsRepo.updateSpokenResponseEnabled(false)
            prefsRepo.updateConversationMemoryEnabled(true)
            delay(80)
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            // Stage-2 wake verification parser
            assertEquals(Pair(true, ""), orchestrator.parseWakePhrase("Hey NR"))
            assertEquals(Pair(true, "open WhatsApp"), orchestrator.parseWakePhrase("Hey NR, open WhatsApp"))
            assertEquals(Pair(false, "hello world"), orchestrator.parseWakePhrase("hello world"))

            // Turn 1: Open-ended music discovery asks clarifying question
            orchestrator.processCommand("Find some relaxing music", isVoice = false)
            repeat(40) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                if (orchestrator.contextManager.pendingClarification is PendingClarification.MusicStyle &&
                    orchestrator.assistantStatus.value.currentSpokenText.isNotBlank()
                ) {
                    return@repeat
                }
                delay(50)
            }
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            assertTrue(orchestrator.contextManager.pendingClarification is PendingClarification.MusicStyle)
            assertEquals("Would you prefer instrumental music?", orchestrator.assistantStatus.value.currentSpokenText)

            // Turn 2: Short affirmative "Yes" executes music intent for instrumental relaxing music
            orchestrator.processCommand("Yes", isVoice = false)
            repeat(40) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                if (orchestrator.contextManager.pendingClarification == null &&
                    orchestrator.assistantStatus.value.lastActionId == ActionRegistry.ACTION_PLAY_MUSIC
                ) {
                    return@repeat
                }
                delay(50)
            }
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            assertNull(orchestrator.contextManager.pendingClarification)
            assertEquals("instrumental relaxing music", orchestrator.contextManager.lastMusicQuery)
            assertEquals(ActionRegistry.ACTION_PLAY_MUSIC, orchestrator.assistantStatus.value.lastActionId)
        } finally {
            orchestrator.shutdown()
            testScope.cancel()
        }
    }

    // -------------------------------------------------------------------------
    // 7. Manifest Permissions & Android Assistant Role Sanity
    // -------------------------------------------------------------------------

    @Test
    fun `manifest declares READ_CALENDAR while excluding prohibited broad media permissions`() {
        val pkgInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS
        )
        val permissions = pkgInfo.requestedPermissions?.toSet() ?: emptySet()
        assertTrue(permissions.contains(android.Manifest.permission.READ_CALENDAR))
        assertFalse(permissions.contains("android.permission.READ_EXTERNAL_STORAGE"))
        assertFalse(permissions.contains("android.permission.READ_MEDIA_IMAGES"))
    }
}
