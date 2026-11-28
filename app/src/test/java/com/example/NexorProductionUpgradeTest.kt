package com.example

import android.Manifest
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Looper
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.NexorDatabase
import com.example.data.model.PendingConfirmationAction
import com.example.data.repository.ChatRepository
import com.example.data.repository.MemoryRepository
import com.example.data.repository.NexorPreferencesRepository
import com.example.data.repository.NexorSettings
import com.example.data.repository.NoteRepository
import com.example.data.repository.NotificationRepository
import com.example.data.repository.VoiceAuthRepository
import com.example.engine.NexorOrchestrator
import com.example.engine.ai.GeminiAiEngine
import com.example.engine.ai.LocalIntentFallbackEngine
import com.example.engine.ai.MultiProviderAiEngine
import com.example.engine.control.PhoneControlEngine
import com.example.engine.control.WhatsAppController
import com.example.engine.control.action.ActionEngines
import com.example.engine.control.action.ActionRegistry
import com.example.engine.search.InternetSearchEngine
import com.example.engine.search.SearchResultItem
import com.example.engine.voice.SpeakerVerifier
import com.example.engine.voice.WakeWordDetector
import com.example.security.NexorCryptoManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NexorProductionUpgradeTest {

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
    // 1. Security & AES-256-GCM Encryption Tests
    // -------------------------------------------------------------------------

    @Test
    fun `cryptoManager encrypts with random IVs and decrypts cleanly`() {
        val secret = "AIzaSyTestSecretKeyForUnitTestsOnly12345"
        val cipher1 = cryptoManager.encrypt(secret)
        val cipher2 = cryptoManager.encrypt(secret)

        assertTrue(cipher1.startsWith(NexorCryptoManager.CIPHER_PREFIX))
        assertTrue(cipher2.startsWith(NexorCryptoManager.CIPHER_PREFIX))
        assertNotEquals("Randomized IV must produce distinct ciphertexts", cipher1, cipher2)
        assertNotEquals(secret, cipher1)

        assertEquals(secret, cryptoManager.decrypt(cipher1))
        assertEquals(secret, cryptoManager.decrypt(cipher2))
    }

    @Test
    fun `cryptoManager seamlessly reads legacy plaintext and redacts secrets in errors`() {
        val legacyPlaintext = "Legacy unencrypted user preference"
        assertEquals(legacyPlaintext, cryptoManager.decrypt(legacyPlaintext))
        assertEquals("", cryptoManager.decrypt(""))

        val leakyException = RuntimeException(
            "HTTP 403 key=AIzaSyAbCdEfGhIjKlMnOpQrStUvWxYz1234 Bearer sk-proj1234567890abcdef gsk_1234567890abcdefghij ?key=mysecret"
        )
        val sanitized = cryptoManager.sanitizeErrorMessage(leakyException)
        assertFalse(sanitized.contains("AIzaSyAbCdEf"))
        assertFalse(sanitized.contains("sk-proj1234567890abcdef"))
        assertFalse(sanitized.contains("gsk_1234567890abcdefghij"))
        assertFalse(sanitized.contains("mysecret"))
        assertTrue(sanitized.contains("[REDACTED"))
    }

    @Test
    fun `validateEndpointUrl enforces HTTPS for cloud and permits HTTP only on private LAN`() {
        assertTrue(cryptoManager.validateEndpointUrl("https://api.openai.com/v1", allowLocalLan = false).isSuccess)
        assertTrue(cryptoManager.validateEndpointUrl("https://api.groq.com/openai/v1", allowLocalLan = true).isSuccess)
        assertTrue(cryptoManager.validateEndpointUrl("http://192.168.1.100:11434/v1", allowLocalLan = true).isSuccess)
        assertTrue(cryptoManager.validateEndpointUrl("http://localhost:11434/v1", allowLocalLan = true).isSuccess)

        // Public cleartext HTTP and embedded URL credentials must be blocked
        assertTrue(cryptoManager.validateEndpointUrl("http://api.openai.com/v1", allowLocalLan = false).isFailure)
        assertTrue(cryptoManager.validateEndpointUrl("http://api.openai.com/v1", allowLocalLan = true).isFailure)
        assertTrue(cryptoManager.validateEndpointUrl("https://user:pass@api.openai.com/v1", allowLocalLan = true).isFailure)
        assertTrue(cryptoManager.validateEndpointUrl("ftp://example.com/model", allowLocalLan = true).isFailure)
    }

    @Test
    fun `preferences repository encrypts API keys, uses Hey NR default, and toggles dark theme`() = runBlocking {
        val prefs = NexorPreferencesRepository(context, cryptoManager)

        val initial = prefs.settingsFlow.first()
        assertEquals("Hey NR", initial.wakeWordPhrase)

        prefs.updateCustomApiKey("AIzaSySampleKey9876543210abcdefg")
        prefs.updateGroqConfig("gsk_sampleGroqSecretKey12345678", "llama-3.3-70b-versatile")
        prefs.updateDarkTheme(false)

        val updated = prefs.settingsFlow.first()
        assertEquals("AIzaSySampleKey9876543210abcdefg", updated.customApiKey)
        assertEquals("gsk_sampleGroqSecretKey12345678", updated.groqApiKey)
        assertFalse(updated.darkTheme)

        prefs.clearAllCredentials()
        val wiped = prefs.settingsFlow.first()
        assertEquals("", wiped.customApiKey)
        assertEquals("", wiped.groqApiKey)

        // Restore dark theme
        prefs.updateDarkTheme(true)
    }

    // -------------------------------------------------------------------------
    // 2. Encrypted Repositories & Room DB Migration (v1 -> v2 -> v3)
    // -------------------------------------------------------------------------

    @Test
    fun `encrypted memory and note repositories roundtrip plaintext via DAO encryption`() = runBlocking {
        val memoryRepo = MemoryRepository(database.memoryDao(), cryptoManager)
        val noteRepo = NoteRepository(database.noteDao(), cryptoManager)

        memoryRepo.saveMemory(
            category = MemoryRepository.CATEGORY_PERMANENT,
            title = "Coffee Preference",
            content = "User prefers black coffee without sugar"
        )
        noteRepo.saveNote(
            title = "Flight Reminder",
            content = "Check in at 6:30 AM tomorrow",
            tag = "TRAVEL"
        )

        // Raw DAO entries must be encrypted on disk
        val rawMem = database.memoryDao().getAllMemories().first()
        val rawNote = database.noteDao().getAllNotes().first()
        assertTrue(rawMem.content.startsWith(NexorCryptoManager.CIPHER_PREFIX))
        assertTrue(rawNote.content.startsWith(NexorCryptoManager.CIPHER_PREFIX))

        // Decrypted repository snapshots match plaintext cleanly
        val decryptedMemories = memoryRepo.getMemoriesSnapshot()
        assertEquals("User prefers black coffee without sugar", decryptedMemories.first().content)
        val searched = memoryRepo.searchMemories("black coffee")
        assertEquals(1, searched.size)

        val decryptedNotes = noteRepo.getNotesSnapshot()
        assertEquals("Check in at 6:30 AM tomorrow", decryptedNotes.first().content)
    }

    @Test
    fun `room migrations v1 to v2 to v3 preserve existing memories and chats non-destructively`() = runBlocking {
        val dbName = "nexor_migration_test_${System.currentTimeMillis()}.db"
        val factory = FrameworkSQLiteOpenHelperFactory()
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `personal_memories` (
                            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                            `category` TEXT NOT NULL,
                            `title` TEXT NOT NULL,
                            `content` TEXT NOT NULL,
                            `isProtected` INTEGER NOT NULL,
                            `timestamp` INTEGER NOT NULL
                        )
                        """.trimIndent()
                    )
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `chat_messages` (
                            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                            `sender` TEXT NOT NULL,
                            `message` TEXT NOT NULL,
                            `timestamp` INTEGER NOT NULL,
                            `isVoice` INTEGER NOT NULL,
                            `intentAction` TEXT
                        )
                        """.trimIndent()
                    )
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `notifications_cache` (
                            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                            `packageName` TEXT NOT NULL,
                            `appName` TEXT NOT NULL,
                            `senderOrTitle` TEXT NOT NULL,
                            `messageContent` TEXT NOT NULL,
                            `postTime` INTEGER NOT NULL,
                            `isWhatsApp` INTEGER NOT NULL,
                            `isReadAloud` INTEGER NOT NULL
                        )
                        """.trimIndent()
                    )
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `voice_profile` (
                            `profileId` INTEGER NOT NULL PRIMARY KEY,
                            `ownerName` TEXT NOT NULL,
                            `sampleCount` Int NOT NULL,
                            `pitchBaselineHz` REAL NOT NULL,
                            `spectralCentroidBaseline` REAL NOT NULL,
                            `energyVarianceBaseline` REAL NOT NULL,
                            `confirmationPhrase` TEXT NOT NULL,
                            `isEnrolled` INTEGER NOT NULL,
                            `pinFallbackHash` TEXT,
                            `enrolledTimestamp` INTEGER NOT NULL
                        )
                        """.trimIndent().replace("`sampleCount` Int NOT NULL", "`sampleCount` INTEGER NOT NULL")
                    )

                    // Seed legacy v1 records
                    db.execSQL(
                        "INSERT INTO `personal_memories` (`category`, `title`, `content`, `isProtected`, `timestamp`) VALUES ('PROJECT', 'Legacy Project', 'Legacy plaintext content', 1, 1000)"
                    )
                    db.execSQL(
                        "INSERT INTO `chat_messages` (`sender`, `message`, `timestamp`, `isVoice`, `intentAction`) VALUES ('USER', 'Legacy hello message', 1001, 0, NULL)"
                    )
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()

        val legacyHelper = factory.create(config)
        legacyHelper.writableDatabase.close()
        legacyHelper.close()

        val migratedDb = Room.databaseBuilder(context, NexorDatabase::class.java, dbName)
            .addMigrations(NexorDatabase.MIGRATION_1_2, NexorDatabase.MIGRATION_2_3)
            .allowMainThreadQueries()
            .build()

        try {
            val memoryRepo = MemoryRepository(migratedDb.memoryDao(), cryptoManager)
            val memories = memoryRepo.getMemoriesSnapshot()
            assertEquals(1, memories.size)
            assertEquals("Legacy plaintext content", memories.first().content)

            val chatRepo = com.example.data.repository.ChatRepository(migratedDb.chatDao(), cryptoManager)
            val messages = chatRepo.recentMessages.first()
            assertEquals(1, messages.size)
            assertEquals("Legacy hello message", messages.first().message)
            assertEquals(null, messages.first().searchResultsJson)

            // Verify new v2 & v3 tables are operational
            migratedDb.privacyAuditDao().insertAuditLog(
                com.example.data.local.entity.PrivacyAuditEntity(
                    eventType = "MIGRATION_VERIFIED",
                    details = "v1->v3 succeeded"
                )
            )
            assertEquals(1, migratedDb.privacyAuditDao().getAuditLogsFlow().first().size)
        } finally {
            migratedDb.close()
            context.deleteDatabase(dbName)
        }
    }

    // -------------------------------------------------------------------------
    // 3. Live Internet Search Engine & Parser Verification
    // -------------------------------------------------------------------------

    @Test
    fun `internetSearchEngine parses Google News RSS, DuckDuckGo, Wikipedia, and YouTube payloads`() {
        val engine = InternetSearchEngine()

        val rssXml = """
            <rss><channel>
              <item>
                <title>India launches AI compute cluster - TechDaily</title>
                <link>https://example.com/india-ai-news</link>
                <description>&lt;b&gt;New AI infrastructure&lt;/b&gt; announced today.</description>
                <source>TechDaily</source>
                <pubDate>Fri, 27 Nov 2026 09:00:00 GMT</pubDate>
              </item>
            </channel></rss>
        """.trimIndent()
        val newsItems = engine.parseGoogleNewsRssXml(rssXml)
        assertEquals(1, newsItems.size)
        assertEquals("India launches AI compute cluster", newsItems.first().title)
        assertEquals("TechDaily", newsItems.first().source)
        assertEquals("https://example.com/india-ai-news", newsItems.first().url)

        val ddgJson = """
            {
              "Heading": "Kotlin",
              "AbstractText": "Kotlin is a cross-platform statically typed language.",
              "AbstractURL": "https://kotlinlang.org/",
              "AbstractSource": "Official"
            }
        """.trimIndent()
        val ddgItems = engine.parseDuckDuckGoInstantJson(ddgJson)
        assertEquals(1, ddgItems.size)
        assertEquals("https://kotlinlang.org/", ddgItems.first().url)

        val wikiJson = """
            {"query":{"search":[{"title":"OPPO Reno","snippet":"<span>OPPO</span> smartphone series."}]}}
        """.trimIndent()
        val wikiItems = engine.parseWikipediaJson(wikiJson)
        assertEquals(1, wikiItems.size)
        assertTrue(wikiItems.first().url.contains("Wikipedia", ignoreCase = true) || wikiItems.first().url.contains("wikipedia.org"))

        val ytHtml = """
            <html><script>var ytInitialData = {"contents":{"videoRenderer":{"videoId":"dQw4w9WgXcQ","title":{"runs":[{"text":"Excel Pivot Tables Tutorial"}]},"ownerText":{"runs":[{"text":"ExcelPro"}]},"lengthText":{"simpleText":"12:34"}}}};</script></html>
        """.trimIndent()
        val ytItems = engine.parseYouTubeSearchHtml(ytHtml)
        assertEquals(1, ytItems.size)
        assertEquals("Excel Pivot Tables Tutorial", ytItems.first().title)
        assertEquals("https://www.youtube.com/watch?v=dQw4w9WgXcQ", ytItems.first().url)

        // JSON serialization round-trip
        val json = InternetSearchEngine.serializeResults(ytItems)
        val restored = InternetSearchEngine.deserializeResults(json)
        assertEquals(ytItems, restored)
    }

    @Test
    fun `internetSearchEngine returns live intercepted results and honest errors without fabrication`() = runBlocking {
        // Success scenario via synthetic OkHttp Interceptor
        val successClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val url = chain.request().url.toString()
                val bodyText = when {
                    url.contains("news.google.com") -> """
                        <rss><channel><item>
                          <title>India Today Tech Summit - Reuters</title>
                          <link>https://reuters.com/tech-summit</link>
                          <description>Keynote highlights from New Delhi.</description>
                          <source>Reuters</source>
                        </item></channel></rss>
                    """.trimIndent()
                    else -> "{}"
                }
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(bodyText.toResponseBody("application/xml".toMediaType()))
                    .build()
            })
            .build()

        val liveEngine = InternetSearchEngine(client = successClient)
        val newsRes = liveEngine.search("What happened in India today?")
        assertTrue(newsRes.isSuccess)
        assertEquals(1, newsRes.results.size)
        assertEquals("https://reuters.com/tech-summit", newsRes.results.first().url)

        // Offline / IOException scenario must NEVER fabricate results
        val offlineClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor {
                throw IOException("No network route")
            })
            .build()
        val offlineEngine = InternetSearchEngine(client = offlineClient)
        val errRes = offlineEngine.search("Search the latest AI news")
        assertFalse(errRes.isSuccess)
        assertTrue("Must never fabricate fake search items", errRes.results.isEmpty())
        assertNotNull(errRes.errorMessage)
    }

    // -------------------------------------------------------------------------
    // 4. Search Follow-ups, Hinglish Intents & ActionRegistry Alignment
    // -------------------------------------------------------------------------

    @Test
    fun `multiProviderAiEngine answers follow-up queries using recentSearchContext without inventing sources`() = runBlocking {
        val multiProvider = MultiProviderAiEngine(cryptoManager = cryptoManager)
        val recentResults = listOf(
            SearchResultItem(
                title = "Top Budget Laptop 2026",
                description = "ASUS Vivobook Go 15 under 30000 INR with Ryzen 3 and 8GB RAM.",
                source = "91mobiles",
                url = "https://91mobiles.com/vivobook"
            )
        )

        val followUp = multiProvider.generateResponse(
            userPrompt = "Tell me more about the first result",
            conversationHistory = emptyList(),
            personalMemories = emptyList(),
            settings = NexorSettings(aiProvider = "OFFLINE_SMART"),
            recentSearchContext = recentResults
        )

        assertTrue(followUp.contains("Top Budget Laptop 2026"))
        assertTrue(followUp.contains("91mobiles"))
        assertTrue(followUp.contains("ASUS Vivobook Go 15"))
    }

    @Test
    fun `localIntentFallbackEngine gates memory saving, triggers live search, and aligns all actionIds with ActionRegistry`() = runBlocking {
        val phoneControl = PhoneControlEngine(context)
        val notifRepo = NotificationRepository(database.notificationDao(), cryptoManager)
        val whatsApp = WhatsAppController(context, notifRepo)
        val noteRepo = NoteRepository(database.noteDao(), cryptoManager)
        val memoryRepo = MemoryRepository(database.memoryDao(), cryptoManager)

        val mockSearchClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val xml = """
                    <rss><channel><item>
                      <title>AI Breakthrough Headline - Wired</title>
                      <link>https://wired.com/ai-news</link>
                      <description>Research update.</description>
                      <source>Wired</source>
                    </item></channel></rss>
                """.trimIndent()
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(xml.toResponseBody("application/xml".toMediaType()))
                    .build()
            })
            .build()
        val searchEngine = InternetSearchEngine(client = mockSearchClient)

        val intentEngine = LocalIntentFallbackEngine(
            phoneControlEngine = phoneControl,
            whatsAppController = whatsApp,
            noteRepository = noteRepo,
            notificationRepository = notifRepo,
            internetSearchEngine = searchEngine
        )
        val registry = ActionRegistry(
            ActionEngines(
                context = context,
                phoneControl = phoneControl,
                whatsApp = whatsApp,
                noteRepository = noteRepo,
                memoryRepository = memoryRepo,
                notificationRepository = notifRepo,
                internetSearchEngine = searchEngine
            )
        )

        // Memory saving in Hinglish must require user confirmation
        val memIntent = intentEngine.processIntent("yaad rakho ki meri meeting 5 PM ko hai", emptyList())
        assertTrue(memIntent.handled)
        assertTrue(memIntent.requiresConfirmation)
        assertTrue(memIntent.pendingAction is PendingConfirmationAction.SaveMemory)
        assertNotNull(registry.getAction(memIntent.actionId!!))

        // Live search intent must populate searchResultsJson and align with ACTION_WEB_SEARCH
        val searchIntent = intentEngine.processIntent("Search the latest AI news", emptyList())
        assertTrue(searchIntent.handled)
        assertEquals(ActionRegistry.ACTION_WEB_SEARCH, searchIntent.actionId)
        assertNotNull(searchIntent.searchResultsJson)
        assertNotNull(registry.getAction(searchIntent.actionId!!))

        // Device navigation and notification checks must align with registered actions
        val navIntent = intentEngine.processIntent("go home", emptyList())
        assertTrue(navIntent.handled)
        assertEquals(ActionRegistry.ACTION_NAVIGATE_DEVICE, navIntent.actionId)
        assertNotNull(registry.getAction(navIntent.actionId!!))

        val notifIntent = intentEngine.processIntent("read my notifications", emptyList())
        assertTrue(notifIntent.handled)
        assertEquals(ActionRegistry.ACTION_READ_NOTIFICATIONS, notifIntent.actionId)
        assertNotNull(registry.getAction(notifIntent.actionId!!))
    }

    // -------------------------------------------------------------------------
    // 5. Manifest Backup & Play Policy Permission Audit
    // -------------------------------------------------------------------------

    @Test
    fun `manifest disables unencrypted backup and omits prohibited broad storage permissions`() {
        val appInfo = context.applicationInfo
        assertEquals(
            "allowBackup must be false to protect encrypted keys & Room database",
            0,
            appInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP
        )

        val pkgInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS
        )
        val requested = pkgInfo.requestedPermissions?.toSet() ?: emptySet()

        assertTrue(requested.contains(Manifest.permission.RECORD_AUDIO))
        assertTrue(requested.contains(Manifest.permission.INTERNET))
        assertTrue(requested.contains(Manifest.permission.FOREGROUND_SERVICE_MICROPHONE))
        assertFalse("Prohibited broad storage permission must not be requested", requested.contains("android.permission.READ_EXTERNAL_STORAGE"))
        assertFalse("Prohibited media images permission must not be requested", requested.contains("android.permission.READ_MEDIA_IMAGES"))
        assertFalse("Prohibited media video permission must not be requested", requested.contains("android.permission.READ_MEDIA_VIDEO"))
    }

    // -------------------------------------------------------------------------
    // 6. Firebase AI Logic Tool Validation, Backoff, Runtime Model & Secret Audit
    // -------------------------------------------------------------------------

    @Test
    fun `geminiAiEngine strictly validates tool arguments and rejects dangerous or arbitrary calls`() {
        val engine = GeminiAiEngine(cryptoManager)

        // Valid calls pass
        val validWeb = engine.validateToolArguments("open_website", mapOf("url" to "wikipedia.org"))
        assertTrue(validWeb.isSuccess)
        assertEquals("https://wikipedia.org", validWeb.getOrThrow()["url"])

        val validAlarm = engine.validateToolArguments("set_alarm", mapOf("hour" to "6", "minute" to "30", "label" to "Yoga"))
        assertTrue(validAlarm.isSuccess)
        assertEquals("6", validAlarm.getOrThrow()["hour"])

        val validPref = engine.validateToolArguments("manage_preference", mapOf("preference" to "dark_theme", "value" to "light"))
        assertTrue(validPref.isSuccess)

        // Unsafe URL schemes & invalid hosts blocked
        assertTrue(engine.validateToolArguments("open_website", mapOf("url" to "javascript:alert(1)")).isFailure)
        assertTrue(engine.validateToolArguments("open_website", mapOf("url" to "file:///data/local/tmp")).isFailure)

        // Out-of-range alarm blocked
        assertTrue(engine.validateToolArguments("set_alarm", mapOf("hour" to "25", "minute" to "0")).isFailure)
        assertTrue(engine.validateToolArguments("set_alarm", mapOf("hour" to "8", "minute" to "75")).isFailure)

        // Unwhitelisted / arbitrary shell tools strictly blocked
        assertTrue(engine.validateToolArguments("run_shell_command", mapOf("cmd" to "rm -rf /")).isFailure)
        assertTrue(engine.validateToolArguments("manage_preference", mapOf("preference" to "root_access", "value" to "true")).isFailure)
    }

    @Test
    fun `geminiAiEngine retries transient errors with backoff and fails fast on 403 App Check errors`() = runBlocking {
        val engine = GeminiAiEngine(cryptoManager)

        assertTrue(engine.isTransientError(IOException("Network reset")))
        assertTrue(engine.isTransientError(RuntimeException("HTTP 429 quota exceeded")))
        assertFalse(engine.isTransientError(RuntimeException("HTTP 403 App Check token rejected")))

        var transientAttempts = 0
        val recovered = engine.retryWithExponentialBackoff(maxAttempts = 3, initialDelayMs = 5L) {
            transientAttempts++
            if (transientAttempts < 3) throw IOException("Temporary socket timeout")
            "Recovered"
        }
        assertEquals("Recovered", recovered)
        assertEquals(3, transientAttempts)

        var fatalAttempts = 0
        var caughtFatal = false
        try {
            engine.retryWithExponentialBackoff(maxAttempts = 3, initialDelayMs = 5L) {
                fatalAttempts++
                throw IllegalStateException("403 App Check attestation failed")
            }
        } catch (_: IllegalStateException) {
            caughtFatal = true
        }
        assertTrue(caughtFatal)
        assertEquals("Non-transient 403/App Check error must not retry", 1, fatalAttempts)
    }

    @Test
    fun `preferences repository defaults to Firebase Gemini 3_8 Flash and supports runtime model updates`() = runBlocking {
        val prefs = NexorPreferencesRepository(context, cryptoManager)
        val initial = prefs.settingsFlow.first()
        assertEquals("GEMINI", initial.aiProvider)
        assertEquals("gemini-3.8-flash", initial.geminiModel)

        prefs.updateGeminiModel("gemini-4-argon")
        assertEquals("gemini-4-argon", prefs.settingsFlow.first().geminiModel)

        // Legacy deprecated model strings normalize cleanly to default supported model
        prefs.updateGeminiModel("gemini-2.0-flash")
        assertEquals("gemini-3.8-flash", prefs.settingsFlow.first().geminiModel)
    }

    @Test
    fun `actionRegistry registers new website, maps, reminder, and preference actions and phoneControl blocks unsafe URLs`() = runBlocking {
        val phoneControl = PhoneControlEngine(context)
        val notifRepo = NotificationRepository(database.notificationDao(), cryptoManager)
        val whatsApp = WhatsAppController(context, notifRepo)
        val noteRepo = NoteRepository(database.noteDao(), cryptoManager)
        val memoryRepo = MemoryRepository(database.memoryDao(), cryptoManager)
        val prefsRepo = NexorPreferencesRepository(context, cryptoManager)

        val registry = ActionRegistry(
            ActionEngines(
                context = context,
                phoneControl = phoneControl,
                whatsApp = whatsApp,
                noteRepository = noteRepo,
                memoryRepository = memoryRepo,
                notificationRepository = notifRepo,
                preferencesRepository = prefsRepo
            )
        )

        assertNotNull(registry.getAction(ActionRegistry.ACTION_OPEN_WEBSITE))
        assertNotNull(registry.getAction(ActionRegistry.ACTION_NAVIGATE_MAPS))
        assertNotNull(registry.getAction(ActionRegistry.ACTION_CREATE_REMINDER))
        assertNotNull(registry.getAction(ActionRegistry.ACTION_MANAGE_PREFERENCE))

        val blocked = phoneControl.openWebsite("javascript:alert(1)")
        assertFalse(blocked.first)
        assertTrue(blocked.second.contains("Blocked", ignoreCase = true))

        // Preference management action executes cleanly on local DataStore
        val prefAction = registry.getAction(ActionRegistry.ACTION_MANAGE_PREFERENCE)!!
        val res = prefAction.execute(mapOf("preference" to "speech_rate", "value" to "1.1"), ActionEngines(
            context = context,
            phoneControl = phoneControl,
            whatsApp = whatsApp,
            noteRepository = noteRepo,
            memoryRepository = memoryRepo,
            preferencesRepository = prefsRepo
        ))
        assertTrue(res.success)
        assertEquals(1.1f, prefsRepo.settingsFlow.first().speechRate, 0.01f)
    }

    @Test
    fun `buildConfig contains no embedded Gemini API key`() {
        val fields = BuildConfig::class.java.declaredFields.associate { it.name to it.get(null)?.toString().orEmpty() }
        val geminiKeyVal = fields["GEMINI_API_KEY"].orEmpty()
        assertTrue("BuildConfig must not contain an embedded Gemini API key", geminiKeyVal.isBlank())
    }

    // -------------------------------------------------------------------------
    // 7. AudioRecord / WakeWordDetector Permission & Lifecycle Guards
    // -------------------------------------------------------------------------

    @Test
    fun `wakeWordDetector safely skips AudioRecord initialization without RECORD_AUDIO permission`() = runBlocking {
        val testScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
        try {
            val detector = WakeWordDetector(
                context = context,
                speakerVerifier = SpeakerVerifier(),
                onWakeWordDetected = { _, _ -> }
            )
            assertFalse("Robolectric default app must not hold RECORD_AUDIO before grant", detector.hasRecordAudioPermission())

            detector.startListening(testScope, 0.75f)
            assertFalse("WakeWordDetector must remain inactive when RECORD_AUDIO is denied", detector.isListeningActive())

            // stopListening must be safe and idempotent even when never started
            detector.stopListening()
            assertFalse(detector.isListeningActive())
        } finally {
            testScope.cancel()
        }
    }

    @Test
    fun `orchestrator initializes cleanly without RECORD_AUDIO permission and reports missing permission on manual mic tap`() = runBlocking {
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
            delay(100)
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertFalse(
                "WakeWordDetector must not start AudioRecord during cold startup without RECORD_AUDIO permission",
                orchestrator.wakeWordDetector?.isListeningActive() == true
            )

            orchestrator.startManualListening()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            delay(50)
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertFalse(orchestrator.assistantStatus.value.isMicActive)
            assertTrue(
                orchestrator.assistantStatus.value.statusMessage.contains("permission", ignoreCase = true)
            )
        } finally {
            orchestrator.shutdown()
            testScope.cancel()
        }
    }
}
