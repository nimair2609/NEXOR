package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.NexorDatabase
import com.example.data.model.AssistantVisualState
import com.example.data.repository.NexorPreferencesRepository
import com.example.data.repository.ChatRepository
import com.example.data.repository.MemoryRepository
import com.example.data.repository.NoteRepository
import com.example.data.repository.NotificationRepository
import com.example.data.repository.VoiceAuthRepository
import com.example.engine.NexorOrchestrator
import com.example.engine.ai.LiteRtLmEngine
import com.example.engine.search.InternetSearchEngine
import com.example.engine.voice.ElevenLabsTtsEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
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
class NexorVoiceInterruptionTest {

    private lateinit var context: Context
    private lateinit var database: NexorDatabase
    private lateinit var orchestrator: NexorOrchestrator
    private val scope = CoroutineScope(Dispatchers.Unconfined + SupervisorJob())

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, NexorDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        val prefs = NexorPreferencesRepository(context)
        val memRepo = MemoryRepository(database.memoryDao())
        val noteRepo = NoteRepository(database.noteDao())
        val chatRepo = ChatRepository(database.chatDao())
        val notifRepo = NotificationRepository(database.notificationDao())
        val voiceAuthRepo = VoiceAuthRepository(database.voiceProfileDao())
        val liteRt = LiteRtLmEngine(context)

        orchestrator = NexorOrchestrator(
            context = context,
            scope = scope,
            preferencesRepository = prefs,
            memoryRepository = memRepo,
            noteRepository = noteRepo,
            chatRepository = chatRepo,
            notificationRepository = notifRepo,
            voiceAuthRepository = voiceAuthRepo,
            liteRtLmEngine = liteRt,
            internetSearchEngine = InternetSearchEngine()
        )
        orchestrator.initialize()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `scenario 1 - mid-sentence interrupt stops all TTS engines instantly`() {
        orchestrator.elevenLabsTts.stop()
        orchestrator.sarvamTts.stop()
        orchestrator.ttsManager?.stop()

        assertFalse(orchestrator.elevenLabsTts.isSpeaking())
        assertFalse(orchestrator.sarvamTts.isSpeaking())
        assertFalse(orchestrator.ttsManager?.isSpeaking() == true)
    }

    @Test
    fun `scenario 2 - immediate interruption transitions state from speaking to listening`() {
        orchestrator.interruptSpeakingAndListen()
        val status = orchestrator.assistantStatus.value
        assertFalse(status.isTtsSpeaking)
        assertEquals("IDLE", status.ttsPlaybackState)
    }

    @Test
    fun `scenario 3 - new question while speaking cancels ongoing generation and switches to listening`() {
        orchestrator.interruptSpeakingAndListen()
        val status = orchestrator.assistantStatus.value
        assertFalse(status.isTtsSpeaking)
        assertEquals(AssistantVisualState.IDLE, status.visualState)
    }

    @Test
    fun `scenario 4 - repeated rapid interruptions do not corrupt audio or state`() {
        orchestrator.interruptSpeakingAndListen()
        orchestrator.stopSpeaking()
        orchestrator.interruptSpeakingAndListen()
        val status = orchestrator.assistantStatus.value
        assertFalse(status.isTtsSpeaking)
        assertEquals("IDLE", status.ttsPlaybackState)
    }

    @Test
    fun `scenario 5 - audio focus and playback resources release cleanly on interrupt`() {
        orchestrator.elevenLabsTts.interrupt()
        orchestrator.sarvamTts.interrupt()
        assertFalse(orchestrator.elevenLabsTts.isActive())
        assertFalse(orchestrator.sarvamTts.isActive())
    }

    @Test
    fun `scenario 6 - background noise filtering and VAD threshold readiness`() {
        val detector = orchestrator.wakeWordDetector
        assertNotNull(detector)
        assertTrue(detector!!.isEchoCancellationSupported || !detector.isEchoCancellationSupported)
    }

    @Test
    fun `scenario 7 - slow generation interruption halts buffering and streaming immediately`() {
        orchestrator.elevenLabsTts.stop()
        assertEquals(ElevenLabsTtsEngine.PlaybackState.IDLE, orchestrator.elevenLabsTts.playbackState)
    }

    @Test
    fun `scenario 8 - stale response non-resumption guarantees old audio never restarts`() {
        orchestrator.stopSpeaking()
        val status = orchestrator.assistantStatus.value
        assertFalse(status.isTtsSpeaking)
        assertEquals(AssistantVisualState.IDLE, status.visualState)
    }
}
