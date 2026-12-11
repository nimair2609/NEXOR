package com.example.engine.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaPlayer
import android.os.Build
import android.util.Log
import com.example.security.NexorCryptoManager
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.ConnectionPool
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

/**
 * Official ElevenLabs Streaming TTS Engine for NEXOR.
 *
 * Security invariants:
 * - Locked Voice ID: P1bg08DkjqiVEzOn76yG (never replaced or substituted).
 * - ZERO ElevenLabs API keys stored or referenced in Android source code or BuildConfig.
 *   All requests route through the configured secure backend proxy (with Firebase App Check token
 *   attached when available), keeping ELEVENLABS_API_KEY exclusively on the backend server.
 * - Supports English, Hindi, and Hinglish using official ElevenLabs multilingual models
 *   (eleven_multilingual_v2 and eleven_flash_v2_5).
 * - Implements chunked streaming playback with pipelined sentence pre-fetching, plus
 *   immediate Play, Pause, Resume, Stop, and Barge-in Interrupt controls.
 */
class ElevenLabsTtsEngine(
    private val context: Context,
    private val cryptoManager: NexorCryptoManager = NexorCryptoManager(),
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectionPool(ConnectionPool(5, 5, TimeUnit.MINUTES))
        .retryOnConnectionFailure(true)
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(12, TimeUnit.SECONDS)
        .build(),
    private val appCheckTokenProvider: suspend () -> String? = { defaultFetchAppCheckToken(context) }
) {
    companion object {
        private const val TAG = "ElevenLabsTtsEngine"

        // Default voice ID for NEXOR (also used when user leaves custom Voice ID blank)
        const val LOCKED_VOICE_ID = "P1bg08DkjqiVEzOn76yG"
        private val VOICE_ID_REGEX = Regex("^[A-Za-z0-9]{10,40}$")

        fun resolveVoiceId(rawVoiceId: String?): String {
            val clean = rawVoiceId?.trim().orEmpty()
            return if (clean.matches(VOICE_ID_REGEX)) clean else LOCKED_VOICE_ID
        }

        // Official ElevenLabs multilingual models supporting English and Hindi/Hinglish
        const val MODEL_MULTILINGUAL_V2 = "eleven_multilingual_v2"
        const val MODEL_FLASH_V2_5 = "eleven_flash_v2_5"

        val SUPPORTED_MODELS = listOf(
            MODEL_MULTILINGUAL_V2,
            MODEL_FLASH_V2_5
        )

        const val DEFAULT_OUTPUT_FORMAT = "mp3_44100_128"
        private const val STREAM_LATENCY_OPTIMIZATION = 3
        private const val MEDIA_TYPE_JSON = "application/json; charset=utf-8"

        private suspend fun defaultFetchAppCheckToken(context: Context): String? {
            return try {
                if (FirebaseApp.getApps(context).isEmpty()) return null
                withTimeoutOrNull(2500L) {
                    suspendCancellableCoroutine { cont ->
                        FirebaseAppCheck.getInstance()
                            .getAppCheckToken(false)
                            .addOnSuccessListener { token ->
                                if (cont.isActive) cont.resume(token.token)
                            }
                            .addOnFailureListener {
                                if (cont.isActive) cont.resume(null)
                            }
                    }
                }
            } catch (_: Exception) {
                null
            }
        }
    }

    enum class PlaybackState {
        IDLE,
        STREAMING_BUFFERING,
        PLAYING,
        PAUSED,
        ERROR
    }

    data class ConnectionTestResult(
        val success: Boolean,
        val voiceId: String = LOCKED_VOICE_ID,
        val voiceName: String? = null,
        val modelId: String = MODEL_MULTILINGUAL_V2,
        val latencyMs: Long = 0L,
        val message: String,
        val httpStatus: Int? = null
    )

    private sealed class StreamedAudioChunk {
        data class Mp3FileChunk(val file: File) : StreamedAudioChunk()
        data class PcmStreamError(val message: String) : StreamedAudioChunk()
    }

    private val lock = Any()
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var audioFocusRequest: AudioFocusRequest? = null
    private var isAudioFocusAcquired = false

    private var activePlaybackJob: Job? = null
    private var activeMediaPlayer: MediaPlayer? = null
    private var activeAudioTrack: AudioTrack? = null
    private val inFlightCalls = mutableListOf<Call>()
    private val activeTempFiles = mutableListOf<File>()

    @Volatile
    var playbackState: PlaybackState = PlaybackState.IDLE
        private set

    private val pauseFlag = AtomicBoolean(false)
    private var onStateChangedCallback: ((PlaybackState) -> Unit)? = null
    private var activeSessionToken: Long = 0L

    private val audioCache by lazy { TtsAudioCache(context) }
    val cacheHits: Int
        get() = audioCache.hits

    @Volatile
    private var cachedAppCheckToken: String? = null

    @Volatile
    private var cachedAppCheckAtMs: Long = 0L

    private var activeSentenceChannel: Channel<String>? = null

    private suspend fun getAppCheckTokenCached(): String? {
        val now = System.currentTimeMillis()
        val existing = cachedAppCheckToken
        if (!existing.isNullOrBlank() && (now - cachedAppCheckAtMs) < 240_000L) {
            return existing
        }
        val fresh = appCheckTokenProvider()
        if (!fresh.isNullOrBlank()) {
            cachedAppCheckToken = fresh
            cachedAppCheckAtMs = System.currentTimeMillis()
        }
        return fresh
    }

    fun isSpeaking(): Boolean =
        playbackState == PlaybackState.STREAMING_BUFFERING || playbackState == PlaybackState.PLAYING

    fun isPaused(): Boolean = playbackState == PlaybackState.PAUSED

    fun isActive(): Boolean = isSpeaking() || isPaused()

    fun normalizeModelId(rawModelId: String?): String {
        val clean = rawModelId?.trim().orEmpty()
        return if (clean in SUPPORTED_MODELS) clean else MODEL_MULTILINGUAL_V2
    }

    fun resolveVoiceId(rawVoiceId: String?): String = Companion.resolveVoiceId(rawVoiceId)

    /**
     * Validates whether the configured ElevenLabs model & voice reliably support the target language/script.
     * Standard ElevenLabs multilingual v2 / flash v2.5 support English, Hindi, and Hinglish well,
     * while Bengali script/speech is routed to Sarvam Bulbul or Android TTS for accurate pronunciation.
     */
    fun validateLanguageSupport(
        languageCode: String,
        text: String,
        modelId: String = MODEL_MULTILINGUAL_V2
    ): Pair<Boolean, String> {
        val activeModel = normalizeModelId(modelId)
        val hasBengaliScript = text.any { it in '\u0980'..'\u09FF' }
        val isBengaliLang = languageCode.equals("bn-IN", ignoreCase = true) || languageCode.equals("bn", ignoreCase = true)
        if (hasBengaliScript || isBengaliLang) {
            return Pair(
                false,
                "ElevenLabs ($activeModel) does not reliably support Bengali pronunciation; using Sarvam / Android TTS fallback."
            )
        }
        return Pair(true, "Supported on $activeModel (English/Hindi/Hinglish; pronunciation depends on selected voice).")
    }

    private fun isNetlifyFunctionUrl(cleanBaseUrl: String): Boolean {
        val lower = cleanBaseUrl.lowercase(Locale.ROOT)
        return lower.contains("/.netlify/functions/") || lower.endsWith("/elevenlabs")
    }

    fun buildStreamUrl(validatedBaseUrl: String, voiceId: String = LOCKED_VOICE_ID): String {
        val clean = validatedBaseUrl.trim().trimEnd('/')
        val resolvedVoice = resolveVoiceId(voiceId)
        return when {
            clean.endsWith("/v1") ->
                "$clean/text-to-speech/$resolvedVoice/stream?output_format=$DEFAULT_OUTPUT_FORMAT&optimize_streaming_latency=$STREAM_LATENCY_OPTIMIZATION"
            isNetlifyFunctionUrl(clean) -> clean
            else -> "$clean/api/tts/stream"
        }
    }

    fun buildTestUrl(validatedBaseUrl: String, voiceId: String = LOCKED_VOICE_ID): String {
        val clean = validatedBaseUrl.trim().trimEnd('/')
        val resolvedVoice = resolveVoiceId(voiceId)
        return when {
            clean.endsWith("/v1") -> "$clean/voices/$resolvedVoice"
            isNetlifyFunctionUrl(clean) -> "$clean?action=test&voice_id=$resolvedVoice"
            else -> "$clean/api/tts/test?voice_id=$resolvedVoice"
        }
    }

    fun buildStreamRequestPayload(
        text: String,
        modelId: String = MODEL_MULTILINGUAL_V2,
        speechRate: Float = 1.15f,
        voiceId: String = LOCKED_VOICE_ID
    ): JSONObject {
        val activeModel = normalizeModelId(modelId)
        val resolvedVoice = resolveVoiceId(voiceId)
        val clampedSpeed = speechRate.coerceIn(0.75f, 1.25f).toDouble()
        return JSONObject().apply {
            put("text", text)
            put("voice_id", resolvedVoice)
            put("voiceId", resolvedVoice)
            put("model_id", activeModel)
            put("output_format", DEFAULT_OUTPUT_FORMAT)
            put("optimize_streaming_latency", STREAM_LATENCY_OPTIMIZATION)
            put("voice_settings", JSONObject().apply {
                put("stability", 0.50)
                put("similarity_boost", 0.78)
                put("style", 0.20)
                put("use_speaker_boost", true)
                put("speed", clampedSpeed)
            })
        }
    }

    /**
     * Cleans markdown/code artifacts while preserving natural English, Hindi (Devanagari), and Hinglish cadence.
     */
    fun sanitizeForSpeech(rawText: String): String {
        return rawText
            .replace(Regex("```[\\s\\S]*?```"), " ")
            .replace(Regex("`[^`]*`"), " ")
            .replace(Regex("\\[([^\\]]+)\\]\\([^)]+\\)"), "$1")
            .replace(Regex("!\\[[^\\]]*\\]\\([^)]+\\)"), " ")
            .replace(Regex("[*_~]{1,3}"), "")
            .replace(Regex("(?m)^#{1,6}\\s+"), "")
            .replace(Regex("(?m)^[\\s*•-]+\\s+"), "")
            .replace(Regex("\\[[^\\]]+\\]"), "")
            .replace(" & ", " and ")
            .replace(" %", " percent")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    /**
     * Splits text into natural streaming sentence segments (~220 chars max per segment)
     * so chunk 1 begins playing quickly while chunk 2+ pre-stream concurrently.
     */
    fun splitIntoStreamingChunks(rawText: String): List<String> {
        val cleaned = sanitizeForSpeech(rawText)
        if (cleaned.isBlank()) return emptyList()

        val rawSentences = cleaned.split(Regex("(?<=[.!?।])\\s+"))
        val chunks = mutableListOf<String>()
        val currentBatch = StringBuilder()

        for (sentence in rawSentences) {
            val s = sentence.trim()
            if (s.isBlank()) continue
            if (chunks.isEmpty() && currentBatch.isEmpty()) {
                // Keep chunk 1 concise so Time-To-First-Audio stays minimal
                if (s.length <= 220) {
                    chunks.add(s)
                } else {
                    val splitAt = s.lastIndexOf(',', 200).takeIf { it > 40 } ?: 200
                    chunks.add(s.substring(0, splitAt).trim())
                    currentBatch.append(s.substring(splitAt).trimStart(',', ' '))
                }
            } else {
                if (currentBatch.isNotEmpty() && currentBatch.length + s.length + 1 > 260) {
                    chunks.add(currentBatch.toString().trim())
                    currentBatch.clear()
                }
                if (currentBatch.isNotEmpty()) currentBatch.append(' ')
                currentBatch.append(s)
            }
        }
        if (currentBatch.isNotEmpty()) {
            chunks.add(currentBatch.toString().trim())
        }
        return chunks.ifEmpty { listOf(cleaned.take(2500)) }
    }

    private fun updateState(newState: PlaybackState) {
        playbackState = newState
        onStateChangedCallback?.invoke(newState)
    }

    private fun requestAudioFocus(): Boolean {
        if (audioManager == null) return false
        return try {
            val res = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(attrs)
                    .setAcceptsDelayedFocusGain(false)
                    .setOnAudioFocusChangeListener { focusChange ->
                        when (focusChange) {
                            AudioManager.AUDIOFOCUS_LOSS -> stop()
                            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> pause()
                        }
                    }
                    .build()
                audioFocusRequest = req
                audioManager.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                audioManager.requestAudioFocus(
                    { focusChange ->
                        if (focusChange == AudioManager.AUDIOFOCUS_LOSS) stop()
                    },
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
                )
            }
            isAudioFocusAcquired = (res == AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
            isAudioFocusAcquired
        } catch (e: Exception) {
            Log.w(TAG, "AudioFocus request warning: ${e.message}")
            false
        }
    }

    private fun abandonAudioFocus() {
        if (!isAudioFocusAcquired || audioManager == null) return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                audioFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
            } else {
                @Suppress("DEPRECATION")
                audioManager.abandonAudioFocus(null)
            }
        } catch (_: Exception) {
        } finally {
            isAudioFocusAcquired = false
            audioFocusRequest = null
        }
    }

    /**
     * Opens an incremental streaming session backed by a single persistent coroutine and Channel
     * so sentence 1 begins audio synthesis & playback immediately without waiting for full LLM completion.
     */
    fun startStreamingSession(
        scope: CoroutineScope,
        backendUrl: String,
        modelId: String = MODEL_MULTILINGUAL_V2,
        speechRate: Float = 0.92f,
        voiceId: String = LOCKED_VOICE_ID,
        onStateChanged: (PlaybackState) -> Unit = {},
        onStart: () -> Unit = {},
        onDone: () -> Unit = {},
        onError: (String) -> Unit = {}
    ): Boolean {
        stop()

        val urlValidation = cryptoManager.validateEndpointUrl(backendUrl, allowLocalLan = true)
        if (urlValidation.isFailure) {
            val errMsg = if (backendUrl.isBlank()) {
                "ElevenLabs backend proxy URL is not configured in Settings."
            } else {
                urlValidation.exceptionOrNull()?.message ?: "Invalid ElevenLabs backend URL."
            }
            onError(errMsg)
            return false
        }

        val validatedBase = urlValidation.getOrThrow()
        val resolvedVoice = resolveVoiceId(voiceId)
        val activeModel = normalizeModelId(modelId)
        val streamUrl = buildStreamUrl(validatedBase, resolvedVoice)

        val channel = Channel<String>(Channel.UNLIMITED)
        val sessionToken = System.currentTimeMillis()
        synchronized(lock) {
            activeSessionToken = sessionToken
            onStateChangedCallback = onStateChanged
            pauseFlag.set(false)
            activeSentenceChannel = channel
        }

        updateState(PlaybackState.STREAMING_BUFFERING)
        requestAudioFocus()

        activePlaybackJob = scope.launch(Dispatchers.IO) {
            var startedCallbackFired = false
            try {
                val appCheckToken = getAppCheckTokenCached()
                var pendingPrefetch: Deferred<Result<StreamedAudioChunk>>? = null

                while (isActive && sessionToken == activeSessionToken) {
                    val currentDeferred = if (pendingPrefetch != null) {
                        val d = pendingPrefetch
                        pendingPrefetch = null
                        d
                    } else {
                        val nextText = channel.receiveCatching().getOrNull() ?: break
                        async {
                            fetchAudioChunk(streamUrl, nextText, activeModel, speechRate, resolvedVoice, appCheckToken)
                        }
                    }

                    // Speculatively pre-fetch the next queued sentence if already waiting in the channel
                    val lookahead = channel.tryReceive().getOrNull()
                    if (lookahead != null) {
                        pendingPrefetch = async {
                            fetchAudioChunk(streamUrl, lookahead, activeModel, speechRate, resolvedVoice, appCheckToken)
                        }
                    }

                    while (pauseFlag.get() && isActive && sessionToken == activeSessionToken) {
                        delay(80)
                    }
                    if (!isActive || sessionToken != activeSessionToken) {
                        pendingPrefetch?.cancel()
                        return@launch
                    }

                    val chunkResult = currentDeferred.await()
                    if (chunkResult.isFailure) {
                        pendingPrefetch?.cancel()
                        val err = chunkResult.exceptionOrNull()?.message ?: "ElevenLabs streaming failed."
                        if (isActive && sessionToken == activeSessionToken) {
                            cleanupSessionResources()
                            withContext(Dispatchers.Main) {
                                updateState(PlaybackState.ERROR)
                                onError(err)
                            }
                        }
                        return@launch
                    }

                    val chunk = chunkResult.getOrThrow()
                    if (chunk is StreamedAudioChunk.PcmStreamError) {
                        pendingPrefetch?.cancel()
                        if (isActive && sessionToken == activeSessionToken) {
                            cleanupSessionResources()
                            withContext(Dispatchers.Main) {
                                updateState(PlaybackState.ERROR)
                                onError(chunk.message)
                            }
                        }
                        return@launch
                    }

                    if (!startedCallbackFired && isActive && sessionToken == activeSessionToken) {
                        startedCallbackFired = true
                        withContext(Dispatchers.Main) {
                            if (!pauseFlag.get()) {
                                updateState(PlaybackState.PLAYING)
                            }
                            onStart()
                        }
                    }

                    when (chunk) {
                        is StreamedAudioChunk.Mp3FileChunk -> {
                            playMp3ChunkSuspending(chunk.file, sessionToken)
                            safeDeleteFile(chunk.file)
                        }
                        is StreamedAudioChunk.PcmStreamError -> Unit
                    }
                }

                if (isActive && sessionToken == activeSessionToken) {
                    cleanupSessionResources()
                    withContext(Dispatchers.Main) {
                        updateState(PlaybackState.IDLE)
                        onDone()
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (sessionToken == activeSessionToken) {
                    val safeErr = cryptoManager.sanitizeErrorMessage(e, "ElevenLabs streaming error")
                    Log.w(TAG, "ElevenLabs streaming session failed: $safeErr")
                    cleanupSessionResources()
                    withContext(Dispatchers.Main) {
                        updateState(PlaybackState.ERROR)
                        onError(safeErr)
                    }
                }
            }
        }
        return true
    }

    fun enqueueSentence(rawSentence: String) {
        val cleaned = sanitizeForSpeech(rawSentence)
        if (cleaned.isBlank()) return
        val ch = synchronized(lock) { activeSentenceChannel }
        ch?.trySend(cleaned)
    }

    fun finishStreamingSession() {
        val ch = synchronized(lock) { activeSentenceChannel }
        ch?.close()
    }

    /**
     * Streams speech audio from the secure ElevenLabs backend proxy or Netlify Function
     * using the configured Voice ID (defaults to P1bg08DkjqiVEzOn76yG) and multilingual model.
     */
    fun speakStreaming(
        scope: CoroutineScope,
        backendUrl: String,
        text: String,
        modelId: String = MODEL_MULTILINGUAL_V2,
        speechRate: Float = 0.92f,
        voiceId: String = LOCKED_VOICE_ID,
        onStateChanged: (PlaybackState) -> Unit = {},
        onStart: () -> Unit = {},
        onDone: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        stop()

        val urlValidation = cryptoManager.validateEndpointUrl(backendUrl, allowLocalLan = true)
        if (urlValidation.isFailure) {
            val errMsg = if (backendUrl.isBlank()) {
                "ElevenLabs backend proxy URL is not configured in Settings."
            } else {
                urlValidation.exceptionOrNull()?.message ?: "Invalid ElevenLabs backend URL."
            }
            onError(errMsg)
            return
        }
        val validatedBase = urlValidation.getOrThrow()
        val resolvedVoice = resolveVoiceId(voiceId)

        val chunks = splitIntoStreamingChunks(text)
        if (chunks.isEmpty()) {
            onDone()
            return
        }

        val sessionToken = System.currentTimeMillis()
        synchronized(lock) {
            activeSessionToken = sessionToken
            onStateChangedCallback = onStateChanged
            pauseFlag.set(false)
        }

        updateState(PlaybackState.STREAMING_BUFFERING)
        requestAudioFocus()

        activePlaybackJob = scope.launch(Dispatchers.IO) {
            var startedCallbackFired = false
            try {
                val appCheckToken = getAppCheckTokenCached()
                val streamUrl = buildStreamUrl(validatedBase, resolvedVoice)
                val activeModel = normalizeModelId(modelId)

                // Pipeline sentence chunk fetching so chunk i+1 streams while chunk i plays
                var currentDeferred: Deferred<Result<StreamedAudioChunk>> = async {
                    fetchAudioChunk(streamUrl, chunks.first(), activeModel, speechRate, resolvedVoice, appCheckToken)
                }

                for (i in chunks.indices) {
                    if (!isActive || sessionToken != activeSessionToken) {
                        return@launch
                    }

                    // Wait while user paused playback before starting next chunk
                    while (pauseFlag.get() && isActive && sessionToken == activeSessionToken) {
                        delay(80)
                    }
                    if (!isActive || sessionToken != activeSessionToken) return@launch

                    val nextDeferred = if (i + 1 < chunks.size) {
                        async {
                            fetchAudioChunk(streamUrl, chunks[i + 1], activeModel, speechRate, resolvedVoice, appCheckToken)
                        }
                    } else null

                    val chunkResult = currentDeferred.await()
                    if (chunkResult.isFailure) {
                        nextDeferred?.cancel()
                        val err = chunkResult.exceptionOrNull()?.message ?: "ElevenLabs streaming failed."
                        if (isActive && sessionToken == activeSessionToken) {
                            cleanupSessionResources()
                            withContext(Dispatchers.Main) {
                                updateState(PlaybackState.ERROR)
                                onError(err)
                            }
                        }
                        return@launch
                    }

                    val chunk = chunkResult.getOrThrow()
                    if (chunk is StreamedAudioChunk.PcmStreamError) {
                        nextDeferred?.cancel()
                        if (isActive && sessionToken == activeSessionToken) {
                            cleanupSessionResources()
                            withContext(Dispatchers.Main) {
                                updateState(PlaybackState.ERROR)
                                onError(chunk.message)
                            }
                        }
                        return@launch
                    }

                    if (!startedCallbackFired && isActive && sessionToken == activeSessionToken) {
                        startedCallbackFired = true
                        withContext(Dispatchers.Main) {
                            if (!pauseFlag.get()) {
                                updateState(PlaybackState.PLAYING)
                            }
                            onStart()
                        }
                    }

                    when (chunk) {
                        is StreamedAudioChunk.Mp3FileChunk -> {
                            playMp3ChunkSuspending(chunk.file, sessionToken)
                            safeDeleteFile(chunk.file)
                        }
                        is StreamedAudioChunk.PcmStreamError -> Unit
                    }

                    if (nextDeferred != null) {
                        currentDeferred = nextDeferred
                    }
                }

                if (isActive && sessionToken == activeSessionToken) {
                    cleanupSessionResources()
                    withContext(Dispatchers.Main) {
                        updateState(PlaybackState.IDLE)
                        onDone()
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (sessionToken == activeSessionToken) {
                    val safeErr = cryptoManager.sanitizeErrorMessage(e, "ElevenLabs streaming error")
                    Log.w(TAG, "ElevenLabs playback failed: $safeErr")
                    cleanupSessionResources()
                    withContext(Dispatchers.Main) {
                        updateState(PlaybackState.ERROR)
                        onError(safeErr)
                    }
                }
            }
        }
    }

    private fun fetchAudioChunk(
        streamUrl: String,
        chunkText: String,
        modelId: String,
        speechRate: Float,
        voiceId: String,
        appCheckToken: String?
    ): Result<StreamedAudioChunk> {
        val cacheKey = audioCache.buildKey(
            provider = "ELEVENLABS",
            voiceId = voiceId,
            modelId = modelId,
            languageCode = "auto",
            speechRate = speechRate,
            text = chunkText
        )
        if (audioCache.isCacheable(chunkText)) {
            val cachedBytes = audioCache.get(cacheKey)
            if (cachedBytes != null) {
                val cachedFile = File.createTempFile("nexor_el_cache_", ".mp3", context.cacheDir)
                synchronized(lock) { activeTempFiles.add(cachedFile) }
                cachedFile.writeBytes(cachedBytes)
                return Result.success(StreamedAudioChunk.Mp3FileChunk(cachedFile))
            }
        }

        val payloadJson = buildStreamRequestPayload(chunkText, modelId, speechRate, voiceId)
        val reqBuilder = Request.Builder()
            .url(streamUrl)
            .addHeader("Accept", "audio/mpeg, audio/pcm, application/json")
            .post(payloadJson.toString().toRequestBody(MEDIA_TYPE_JSON.toMediaType()))

        if (!appCheckToken.isNullOrBlank()) {
            reqBuilder.addHeader("X-Firebase-AppCheck", appCheckToken)
        }

        val call = client.newCall(reqBuilder.build())
        synchronized(lock) {
            inFlightCalls.add(call)
        }

        return try {
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    val errText = response.body?.string().orEmpty()
                    return Result.failure(IllegalStateException(formatHttpError(response.code, errText)))
                }

                val body = response.body
                    ?: return Result.failure(IllegalStateException("ElevenLabs proxy returned an empty audio body."))
                val contentType = response.header("Content-Type")?.lowercase(Locale.ROOT).orEmpty()

                if (contentType.contains("audio/pcm")) {
                    // Stream PCM directly through AudioTrack
                    playPcmStreamBlocking(body.byteStream(), activeSessionToken)
                    return Result.success(StreamedAudioChunk.Mp3FileChunk(File.createTempFile("nexor_pcm_done_", ".tmp", context.cacheDir).apply { writeBytes(ByteArray(0)) }))
                }

                val tempFile = File.createTempFile("nexor_el_", ".mp3", context.cacheDir)
                synchronized(lock) {
                    activeTempFiles.add(tempFile)
                }

                val cacheBuffer = if (audioCache.isCacheable(chunkText)) ByteArrayOutputStream() else null
                body.byteStream().use { input ->
                    FileOutputStream(tempFile).use { output ->
                        val buffer = ByteArray(8192)
                        var read: Int
                        var totalBytes = 0L
                        while (input.read(buffer).also { read = it } != -1) {
                            output.write(buffer, 0, read)
                            cacheBuffer?.write(buffer, 0, read)
                            totalBytes += read
                        }
                        output.flush()
                        if (totalBytes <= 0L) {
                            safeDeleteFile(tempFile)
                            return Result.failure(IllegalStateException("ElevenLabs returned zero audio bytes."))
                        }
                    }
                }
                if (cacheBuffer != null) {
                    audioCache.put(cacheKey, cacheBuffer.toByteArray(), chunkText)
                }
                Result.success(StreamedAudioChunk.Mp3FileChunk(tempFile))
            }
        } catch (e: IOException) {
            if (call.isCanceled()) {
                Result.failure(CancellationException("Playback interrupted"))
            } else {
                Result.failure(IllegalStateException(cryptoManager.sanitizeErrorMessage(e, "Network error reaching ElevenLabs backend")))
            }
        } catch (e: Exception) {
            Result.failure(IllegalStateException(cryptoManager.sanitizeErrorMessage(e, "ElevenLabs stream failure")))
        } finally {
            synchronized(lock) {
                inFlightCalls.remove(call)
            }
        }
    }

    private fun playPcmStreamBlocking(input: java.io.InputStream, sessionToken: Long) {
        val sampleRate = 24000
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(8192)

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(minBuf * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        synchronized(lock) {
            activeAudioTrack = track
        }

        try {
            track.play()
            val buf = ByteArray(4096)
            var bytesRead: Int
            while (input.read(buf).also { bytesRead = it } != -1) {
                if (sessionToken != activeSessionToken) break
                while (pauseFlag.get() && sessionToken == activeSessionToken) {
                    Thread.sleep(60)
                }
                if (sessionToken != activeSessionToken) break
                track.write(buf, 0, bytesRead)
            }
        } finally {
            synchronized(lock) {
                if (activeAudioTrack === track) activeAudioTrack = null
            }
            try {
                if (track.playState == AudioTrack.PLAYSTATE_PLAYING || track.playState == AudioTrack.PLAYSTATE_PAUSED) {
                    track.stop()
                }
                track.release()
            } catch (_: Exception) {}
        }
    }

    private suspend fun playMp3ChunkSuspending(mp3File: File, sessionToken: Long) {
        if (mp3File.length() <= 0L) return

        suspendCancellableCoroutine<Unit> { cont ->
            val player = MediaPlayer()
            synchronized(lock) {
                activeMediaPlayer = player
            }

            fun releasePlayer() {
                synchronized(lock) {
                    if (activeMediaPlayer === player) {
                        activeMediaPlayer = null
                    }
                }
                try {
                    if (player.isPlaying) player.stop()
                } catch (_: Exception) {}
                try {
                    player.release()
                } catch (_: Exception) {}
            }

            cont.invokeOnCancellation {
                releasePlayer()
            }

            try {
                player.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                player.setDataSource(mp3File.absolutePath)
                player.setOnPreparedListener { mp ->
                    if (sessionToken != activeSessionToken || !cont.isActive) {
                        releasePlayer()
                        return@setOnPreparedListener
                    }
                    if (!pauseFlag.get()) {
                        mp.start()
                        updateState(PlaybackState.PLAYING)
                    }
                }
                player.setOnCompletionListener {
                    releasePlayer()
                    if (cont.isActive) cont.resume(Unit)
                }
                player.setOnErrorListener { _, what, extra ->
                    Log.w(TAG, "MediaPlayer error what=$what extra=$extra")
                    releasePlayer()
                    if (cont.isActive) cont.resume(Unit)
                    true
                }
                player.prepareAsync()
            } catch (e: Exception) {
                Log.w(TAG, "Failed preparing MediaPlayer chunk: ${e.message}")
                releasePlayer()
                if (cont.isActive) cont.resume(Unit)
            }
        }
    }

    fun pause(): Boolean {
        if (!isActive() || pauseFlag.get()) return false
        pauseFlag.set(true)
        synchronized(lock) {
            try {
                if (activeMediaPlayer?.isPlaying == true) {
                    activeMediaPlayer?.pause()
                }
            } catch (_: Exception) {}
            try {
                if (activeAudioTrack?.playState == AudioTrack.PLAYSTATE_PLAYING) {
                    activeAudioTrack?.pause()
                }
            } catch (_: Exception) {}
        }
        updateState(PlaybackState.PAUSED)
        return true
    }

    fun resume(): Boolean {
        if (playbackState != PlaybackState.PAUSED) return false
        pauseFlag.set(false)
        synchronized(lock) {
            try {
                activeMediaPlayer?.let { mp ->
                    if (!mp.isPlaying) mp.start()
                }
            } catch (_: Exception) {}
            try {
                activeAudioTrack?.let { track ->
                    if (track.playState == AudioTrack.PLAYSTATE_PAUSED) track.play()
                }
            } catch (_: Exception) {}
        }
        updateState(PlaybackState.PLAYING)
        return true
    }

    fun stop() {
        synchronized(lock) {
            activeSessionToken = System.currentTimeMillis() + 1L
            pauseFlag.set(false)
            activeSentenceChannel?.close()
            activeSentenceChannel = null
        }
        activePlaybackJob?.cancel()
        activePlaybackJob = null
        cleanupSessionResources()
        updateState(PlaybackState.IDLE)
    }

    fun interrupt() {
        stop()
    }

    private fun cleanupSessionResources() {
        synchronized(lock) {
            inFlightCalls.toList().forEach { call ->
                try { call.cancel() } catch (_: Exception) {}
            }
            inFlightCalls.clear()

            activeMediaPlayer?.let { mp ->
                try {
                    if (mp.isPlaying) mp.stop()
                } catch (_: Exception) {}
                try { mp.release() } catch (_: Exception) {}
            }
            activeMediaPlayer = null

            activeAudioTrack?.let { track ->
                try {
                    track.pause()
                    track.flush()
                    track.stop()
                } catch (_: Exception) {}
                try { track.release() } catch (_: Exception) {}
            }
            activeAudioTrack = null

            activeTempFiles.toList().forEach { safeDeleteFile(it) }
            activeTempFiles.clear()
        }
        abandonAudioFocus()
    }

    private fun safeDeleteFile(file: File) {
        try {
            if (file.exists()) file.delete()
        } catch (_: Exception) {}
    }

    /**
     * Real connection & voice verification test against the secure ElevenLabs backend proxy or Netlify Function.
     * Verifies configured Voice ID (defaults to P1bg08DkjqiVEzOn76yG) and reports latency & diagnostics.
     */
    suspend fun testVoiceConnection(
        backendUrl: String,
        modelId: String = MODEL_MULTILINGUAL_V2,
        voiceId: String = LOCKED_VOICE_ID
    ): ConnectionTestResult = withContext(Dispatchers.IO) {
        val activeModel = normalizeModelId(modelId)
        val expectedVoice = resolveVoiceId(voiceId)
        val trimmedUrl = backendUrl.trim()
        if (trimmedUrl.isBlank()) {
            return@withContext ConnectionTestResult(
                success = false,
                voiceId = expectedVoice,
                modelId = activeModel,
                message = "ElevenLabs proxy URL is not set. Deploy netlify/functions/elevenlabs.mjs or /backend with ELEVENLABS_API_KEY and enter its HTTPS URL."
            )
        }

        val urlValidation = cryptoManager.validateEndpointUrl(trimmedUrl, allowLocalLan = true)
        if (urlValidation.isFailure) {
            return@withContext ConnectionTestResult(
                success = false,
                voiceId = expectedVoice,
                modelId = activeModel,
                message = urlValidation.exceptionOrNull()?.message ?: "Invalid backend proxy URL."
            )
        }

        val validatedBase = urlValidation.getOrThrow()
        val testUrl = buildTestUrl(validatedBase, expectedVoice)
        val appCheckToken = appCheckTokenProvider()
        val startMs = System.currentTimeMillis()

        val reqBuilder = Request.Builder()
            .url(testUrl)
            .addHeader("Accept", "application/json")
            .get()
        if (!appCheckToken.isNullOrBlank()) {
            reqBuilder.addHeader("X-Firebase-AppCheck", appCheckToken)
        }

        try {
            client.newCall(reqBuilder.build()).execute().use { response ->
                val latency = System.currentTimeMillis() - startMs
                val rawBody = response.body?.string().orEmpty()

                if (!response.isSuccessful) {
                    return@withContext ConnectionTestResult(
                        success = false,
                        voiceId = expectedVoice,
                        modelId = activeModel,
                        latencyMs = latency,
                        httpStatus = response.code,
                        message = formatHttpError(response.code, rawBody, expectedVoice)
                    )
                }

                val json = try { JSONObject(rawBody) } catch (_: Exception) { null }
                val returnedVoiceId = json?.optString("voiceId")?.ifBlank { null }
                    ?: json?.optString("voice_id")?.ifBlank { null }
                    ?: expectedVoice

                if (returnedVoiceId != expectedVoice) {
                    return@withContext ConnectionTestResult(
                        success = false,
                        voiceId = returnedVoiceId,
                        modelId = activeModel,
                        latencyMs = latency,
                        httpStatus = response.code,
                        message = "Voice verification mismatch: backend returned '$returnedVoiceId' instead of expected '$expectedVoice'."
                    )
                }

                val voiceName = json?.optString("voiceName")?.ifBlank { null }
                    ?: json?.optString("name")?.ifBlank { null }
                    ?: "NEXOR Voice"

                ConnectionTestResult(
                    success = true,
                    voiceId = expectedVoice,
                    voiceName = voiceName,
                    modelId = activeModel,
                    latencyMs = latency,
                    httpStatus = response.code,
                    message = "ElevenLabs Voice \"$voiceName\" ($expectedVoice) verified via $activeModel in ${latency}ms."
                )
            }
        } catch (e: Exception) {
            val latency = System.currentTimeMillis() - startMs
            val safeError = cryptoManager.sanitizeErrorMessage(e, "Network error")
            ConnectionTestResult(
                success = false,
                voiceId = expectedVoice,
                modelId = activeModel,
                latencyMs = latency,
                message = "ElevenLabs voice test failed after ${latency}ms: $safeError"
            )
        }
    }

    internal fun formatHttpError(statusCode: Int, rawBody: String, voiceId: String = LOCKED_VOICE_ID): String {
        val parsedMsg = try {
            val json = JSONObject(rawBody)
            json.optString("error").ifBlank {
                json.optJSONObject("detail")?.optString("message").orEmpty()
                    .ifBlank { json.optString("detail") }
                    .ifBlank { json.optString("message") }
            }
        } catch (_: Exception) {
            ""
        }.trim()

        if (parsedMsg.isNotBlank()) {
            return cryptoManager.sanitizeErrorMessage(IllegalStateException(parsedMsg))
        }

        return when (statusCode) {
            401 -> "ElevenLabs rejected server authentication (HTTP 401). Verify ELEVENLABS_API_KEY on the backend."
            403 -> "Access denied (HTTP 403). Check App Check attestation or ElevenLabs account permissions."
            404 -> "Voice ID $voiceId not found on ElevenLabs or backend route missing (HTTP 404)."
            429 -> "ElevenLabs quota or rate limit exceeded (HTTP 429). Please retry shortly."
            503 -> "ElevenLabs backend proxy reports ELEVENLABS_API_KEY is not configured (HTTP 503)."
            else -> "ElevenLabs backend returned HTTP $statusCode."
        }
    }
}
