package com.example

import android.app.Application
import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.entity.MemoryEntity
import com.example.data.model.AssistantStatus
import com.example.data.model.LatencyMetrics
import com.example.data.repository.NexorSettings
import com.example.engine.ai.FastResponseEngine
import com.example.engine.ai.GeminiAiEngine
import com.example.engine.ai.MultiProviderAiEngine
import com.example.engine.ai.NexorEmotion
import com.example.engine.ai.StreamingSentenceEmitter
import com.example.engine.voice.TtsAudioCache
import com.example.ui.screens.DeviceDiagnosticsScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.NexorViewModel
import java.io.File
import org.junit.After
import org.junit.Assert.assertArrayEquals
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
class NexorFastResponseOptimizationTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var tempCacheDir: File

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        tempCacheDir = File(context.cacheDir, "test_tts_audio_cache_${System.nanoTime()}").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        tempCacheDir.deleteRecursively()
    }

    @Test
    fun `fastResponseEngine replies instantly in English Hindi and Bengali and skips complex queries`() {
        val engine = FastResponseEngine()
        val settings = NexorSettings()

        val enHi = engine.tryGenerateFastReply("Hello!", settings)
        assertNotNull(enHi)
        assertEquals("FAST_GREETING", enHi!!.category)
        assertEquals(NexorEmotion.HAPPY, enHi.emotion)
        assertTrue(enHi.text.contains("Boss"))

        val hiNamaste = engine.tryGenerateFastReply("Namaste", settings)
        assertNotNull(hiNamaste)
        assertTrue(hiNamaste!!.text.contains("Namaste Boss", ignoreCase = true))

        val bnKemon = engine.tryGenerateFastReply("কেমন আছো?", settings)
        assertNotNull(bnKemon)
        assertEquals("FAST_CHECKIN", bnKemon!!.category)
        assertTrue(bnKemon.text.contains("Boss"))

        val thx = engine.tryGenerateFastReply("Thanks a lot", settings)
        assertNotNull(thx)
        assertEquals("FAST_THANKS", thx!!.category)

        // Action / question / multi-clause queries must NOT be intercepted
        assertNull(engine.tryGenerateFastReply("Search weather in Kolkata today", settings))
        assertNull(engine.tryGenerateFastReply("Call Rahul right now", settings))
        assertNull(engine.tryGenerateFastReply("Explain quantum computing in simple terms for me please", settings))
    }

    @Test
    fun `streamingSentenceEmitter emits sentences incrementally protects decimals and strips action directives`() {
        val emitted = mutableListOf<Pair<String, Boolean>>()
        val emitter = StreamingSentenceEmitter(maxClauseLengthBeforeCommaSplit = 80) { sentence, isFirst ->
            emitted.add(sentence to isFirst)
        }

        emitter.onDelta("Pi is 3.14 today. ")
        assertEquals(1, emitted.size)
        assertEquals("Pi is 3.14 today." to true, emitted[0])

        emitter.onDelta("Here is your answer! How are you")
        assertEquals(2, emitted.size)
        assertEquals("Here is your answer!" to false, emitted[1])

        // Partial directive arriving at tail must not be spoken aloud
        emitter.onDelta("? <<NEXOR_ACT")
        assertEquals(3, emitted.size)
        assertEquals("How are you?" to false, emitted[2])

        emitter.onDelta("ION:web_search:{\"query\":\"test\"}>>")
        emitter.flushRemaining()
        assertEquals(3, emitted.size)
        assertFalse(emitted.any { it.first.contains("NEXOR_ACTION") })
    }

    @Test
    fun `ttsAudioCache caches short phrases tracks hits misses skips long strings and evicts LRU`() {
        val cache = TtsAudioCache(cacheRootDir = tempCacheDir, maxEntries = 2, maxPhraseLength = 20)

        val k1 = cache.buildKey("SARVAM_TTS", "anushka", "bulbul:v2", "en-IN", 1.0f, "Hello Boss")
        assertNull(cache.get(k1))
        assertEquals(1, cache.misses)

        val audio1 = byteArrayOf(1, 2, 3, 4)
        cache.put(k1, audio1, "Hello Boss")
        assertArrayEquals(audio1, cache.get(k1))
        assertEquals(1, cache.hits)

        // Over maxPhraseLength -> ignored
        val longText = "This phrase is definitely way longer than twenty chars"
        val kLong = cache.buildKey("SARVAM_TTS", "anushka", "bulbul:v2", "en-IN", 1.0f, longText)
        cache.put(kLong, byteArrayOf(9, 9), longText)
        assertNull(cache.get(kLong))

        // Add k2 and k3 -> maxEntries = 2 evicts least-recently-used k1
        val k2 = cache.buildKey("SARVAM_TTS", "anushka", "bulbul:v2", "en-IN", 1.0f, "Okay")
        val k3 = cache.buildKey("SARVAM_TTS", "anushka", "bulbul:v2", "en-IN", 1.0f, "Sure")
        cache.put(k2, byteArrayOf(5, 6), "Okay")
        cache.put(k3, byteArrayOf(7, 8), "Sure")

        assertEquals(2, cache.size())
        assertNull(cache.get(k1))
        assertNotNull(cache.get(k2))
        assertNotNull(cache.get(k3))
    }

    @Test
    fun `context compaction selects top relevant memories and detects concise vs detailed queries`() {
        val gemini = GeminiAiEngine()
        val multi = MultiProviderAiEngine(context = context)

        assertFalse(gemini.isDetailedQuery("What's the time?", "CONCISE"))
        assertTrue(gemini.isDetailedQuery("Explain how transformers work step by step", "CONCISE"))
        assertTrue(multi.isDetailedQuery("Hi", "DETAILED"))

        val memories = (1..10).map { idx ->
            MemoryEntity(
                id = idx.toLong(),
                category = if (idx == 9) "PROJECTS" else "GENERAL",
                title = if (idx == 9) "Kotlin Voice Engine" else "Memory $idx",
                content = if (idx == 9) "Optimizing low latency streaming pipeline" else "Unrelated fact number $idx"
            )
        }
        val selected = gemini.selectRelevantMemories("How is my Kotlin streaming pipeline?", memories, limit = 6)
        assertEquals(6, selected.size)
        assertEquals("Kotlin Voice Engine", selected.first().title)
    }

    @Test
    fun `latencyMetrics defaults and assistantStatus copy store separated stage timings`() {
        val metrics = LatencyMetrics(
            sttLatencyMs = 140L,
            aiFirstTokenLatencyMs = 380L,
            aiTotalLatencyMs = 920L,
            ttsFirstAudioLatencyMs = 210L,
            ttsTotalLatencyMs = 1850L,
            endToEndLatencyMs = 730L,
            lastResponseRoute = "SARVAM_STREAM",
            cachedTtsHits = 2
        )
        val status = AssistantStatus(latencyMetrics = metrics)
        assertEquals(140L, status.latencyMetrics.sttLatencyMs)
        assertEquals(380L, status.latencyMetrics.aiFirstTokenLatencyMs)
        assertEquals(210L, status.latencyMetrics.ttsFirstAudioLatencyMs)
        assertEquals(730L, status.latencyMetrics.endToEndLatencyMs)
        assertEquals("SARVAM_STREAM", status.latencyMetrics.lastResponseRoute)
        assertEquals(2, status.latencyMetrics.cachedTtsHits)
    }

    @Test
    fun `deviceDiagnosticsScreen displays latency telemetry card`() {
        val viewModel = NexorViewModel(context.applicationContext as Application)
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true) {
                DeviceDiagnosticsScreen(viewModel = viewModel)
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("latency_telemetry_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("RESPONSE LATENCY TELEMETRY").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("STT Finalization").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("TTS First Audio").performScrollTo().assertIsDisplayed()
    }
}
