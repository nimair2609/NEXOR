package com.example.engine.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.util.Base64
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
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

/**
 * Sarvam AI Bulbul TTS Engine (bulbul:v2) for NEXOR.
 *
 * Serves both as the dedicated SARVAM_TTS voice provider and as the automatic middle tier
 * between ElevenLabs and Android TTS (specifically supporting English, Hindi, and Bengali).
 * Prefers routing through the configured backend `/api/tts/sarvam` proxy so SARVAM_API_KEY
 * stays off-device, and supports an optional user-entered AES-256 encrypted direct key if set.
 */
class SarvamTtsEngine(
    private val context: Context,
    private val cryptoManager: NexorCryptoManager = NexorCryptoManager(),
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectionPool(ConnectionPool(5, 5, TimeUnit.MINUTES))
        .retryOnConnectionFailure(true)
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(12, TimeUnit.SECONDS)
        .build(),
    private val appCheckTokenProvider: suspend () -> String? = { defaultFetchAppCheckToken(context) }
) {
    companion object {
        private const val TAG = "SarvamTtsEngine"
        const val DIRECT_TTS_URL = "https://api.sarvam.ai/text-to-speech"
        const val DEFAULT_MODEL = "bulbul:v2"
        const val DEFAULT_SPEAKER = "anushka"
        private const val MEDIA_TYPE_JSON = "application/json; charset=utf-8"

        val SUPPORTED_LANGUAGES = setOf("en-IN", "hi-IN", "bn-IN")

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

    private val lock = Any()
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var audioFocusRequest: AudioFocusRequest? = null
    private var isAudioFocusAcquired = false

    private var activeJob: Job? = null
    private var activeMediaPlayer: MediaPlayer? = null
    private val inFlightCalls = mutableListOf<Call>()
    private val activeTempFiles = mutableListOf<File>()
    private val pauseFlag = AtomicBoolean(false)

    @Volatile
    private var isSpeakingFlag = false

    @Volatile
    private var isPausedFlag = false

    @Volatile
    private var activeSessionToken = 0L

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

    fun isSpeaking(): Boolean = isSpeakingFlag
    fun isPaused(): Boolean = isPausedFlag
    fun isActive(): Boolean = isSpeakingFlag || isPausedFlag

    fun resolveLanguageCode(preferredLang: String, text: String): String {
        val hasBengali = text.any { it in '\u0980'..'\u09FF' }
        val hasDevanagari = text.any { it in '\u0900'..'\u097F' }
        return when {
            hasBengali || preferredLang.equals("bn-IN", ignoreCase = true) -> "bn-IN"
            hasDevanagari || preferredLang.equals("hi-IN", ignoreCase = true) -> "hi-IN"
            else -> "en-IN"
        }
    }

    fun resolveProxyTtsUrl(backendUrl: String): String? {
        val trimmed = backendUrl.trim()
        if (trimmed.isBlank()) return null
        val lower = trimmed.lowercase(Locale.ROOT)
        // Standalone Netlify ElevenLabs proxy handles ElevenLabs only, not Sarvam TTS
        if (lower.contains("/.netlify/functions/elevenlabs")) return null
        val validated = cryptoManager.validateEndpointUrl(trimmed, allowLocalLan = true).getOrNull() ?: return null
        return "${validated.trimEnd('/')}/api/tts/sarvam"
    }

    fun buildDirectPayload(
        text: String,
        languageCode: String,
        speaker: String = DEFAULT_SPEAKER,
        pace: Float = 1.0f
    ): JSONObject {
        val safeLang = if (languageCode in SUPPORTED_LANGUAGES) languageCode else "en-IN"
        return JSONObject().apply {
            put("inputs", JSONArray().put(text))
            put("target_language_code", safeLang)
            put("speaker", speaker.lowercase(Locale.ROOT))
            put("model", DEFAULT_MODEL)
            put("pace", pace.coerceIn(0.6f, 1.5f).toDouble())
            put("enable_preprocessing", true)
        }
    }

    fun buildProxyPayload(
        text: String,
        languageCode: String,
        speaker: String = DEFAULT_SPEAKER,
        pace: Float = 1.0f
    ): JSONObject {
        val safeLang = if (languageCode in SUPPORTED_LANGUAGES) languageCode else "en-IN"
        return JSONObject().apply {
            put("text", text)
            put("language", safeLang)
            put("speaker", speaker.lowercase(Locale.ROOT))
            put("pace", pace.coerceIn(0.6f, 1.5f).toDouble())
        }
    }

    /**
     * Opens an incremental streaming TTS session backed by a persistent coroutine & Channel
     * so sentence 1 begins synthesis & playback immediately as tokens stream from the LLM.
     */
    fun startStreamingSession(
        scope: CoroutineScope,
        backendUrl: String,
        directApiKey: String,
        languageCode: String = "en-IN",
        speechRate: Float = 0.95f,
        onStart: () -> Unit = {},
        onDone: () -> Unit = {},
        onError: (String) -> Unit = {}
    ): Boolean {
        stop()

        val proxyUrl = resolveProxyTtsUrl(backendUrl)
        val cleanKey = directApiKey.trim()
        if (proxyUrl == null && cleanKey.isBlank()) {
            onError("Sarvam TTS backend or API key not configured.")
            return false
        }

        val channel = Channel<String>(Channel.UNLIMITED)
        val sessionToken = System.currentTimeMillis()
        synchronized(lock) {
            activeSessionToken = sessionToken
            pauseFlag.set(false)
            activeSentenceChannel = channel
        }
        isSpeakingFlag = true
        isPausedFlag = false
        requestAudioFocus()

        activeJob = scope.launch(Dispatchers.IO) {
            var started = false
            try {
                val appCheckToken = if (proxyUrl != null) getAppCheckTokenCached() else null
                var pendingPrefetch: Deferred<Result<File>>? = null

                while (isActive && sessionToken == activeSessionToken) {
                    val currentDeferred = if (pendingPrefetch != null) {
                        val d = pendingPrefetch
                        pendingPrefetch = null
                        d
                    } else {
                        val nextText = channel.receiveCatching().getOrNull() ?: break
                        val resolvedLang = resolveLanguageCode(languageCode, nextText)
                        async {
                            fetchWavChunk(proxyUrl, cleanKey, nextText, resolvedLang, speechRate, appCheckToken)
                        }
                    }

                    val lookahead = channel.tryReceive().getOrNull()
                    if (lookahead != null) {
                        val lookaheadLang = resolveLanguageCode(languageCode, lookahead)
                        pendingPrefetch = async {
                            fetchWavChunk(proxyUrl, cleanKey, lookahead, lookaheadLang, speechRate, appCheckToken)
                        }
                    }

                    while (pauseFlag.get() && isActive && sessionToken == activeSessionToken) {
                        delay(80)
                    }
                    if (!isActive || sessionToken != activeSessionToken) {
                        pendingPrefetch?.cancel()
                        return@launch
                    }

                    val audioRes = currentDeferred.await()
                    if (audioRes.isFailure) {
                        pendingPrefetch?.cancel()
                        val err = audioRes.exceptionOrNull()?.message ?: "Sarvam TTS failed"
                        if (isActive && sessionToken == activeSessionToken) {
                            cleanupSessionResources()
                            withContext(Dispatchers.Main) { onError(err) }
                        }
                        return@launch
                    }

                    val wavFile = audioRes.getOrThrow()
                    if (!started && isActive && sessionToken == activeSessionToken) {
                        started = true
                        withContext(Dispatchers.Main) { onStart() }
                    }
                    playWavFileSuspending(wavFile, sessionToken)
                    safeDeleteFile(wavFile)
                }

                if (isActive && sessionToken == activeSessionToken) {
                    cleanupSessionResources()
                    withContext(Dispatchers.Main) { onDone() }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (sessionToken == activeSessionToken) {
                    val safeErr = cryptoManager.sanitizeErrorMessage(e, "Sarvam TTS error")
                    cleanupSessionResources()
                    withContext(Dispatchers.Main) { onError(safeErr) }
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

    fun speak(
        scope: CoroutineScope,
        backendUrl: String,
        directApiKey: String,
        text: String,
        languageCode: String = "en-IN",
        speechRate: Float = 0.95f,
        onStart: () -> Unit = {},
        onDone: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        stop()

        val proxyUrl = resolveProxyTtsUrl(backendUrl)
        val cleanKey = directApiKey.trim()
        if (proxyUrl == null && cleanKey.isBlank()) {
            onError("Sarvam TTS backend or API key not configured.")
            return
        }

        val cleaned = sanitizeForSpeech(text)
        if (cleaned.isBlank()) {
            onDone()
            return
        }

        val resolvedLang = resolveLanguageCode(languageCode, cleaned)
        val chunks = splitIntoChunks(cleaned)
        val sessionToken = System.currentTimeMillis()
        synchronized(lock) {
            activeSessionToken = sessionToken
            pauseFlag.set(false)
        }
        isSpeakingFlag = true
        isPausedFlag = false
        requestAudioFocus()

        activeJob = scope.launch(Dispatchers.IO) {
            var started = false
            try {
                val appCheckToken = if (proxyUrl != null) getAppCheckTokenCached() else null
                var currentDeferred: Deferred<Result<File>>? = if (chunks.isNotEmpty()) {
                    async {
                        fetchWavChunk(
                            proxyUrl = proxyUrl,
                            directApiKey = cleanKey,
                            text = chunks.first(),
                            languageCode = resolvedLang,
                            pace = speechRate,
                            appCheckToken = appCheckToken
                        )
                    }
                } else null

                for (i in chunks.indices) {
                    if (!isActive || sessionToken != activeSessionToken) {
                        currentDeferred?.cancel()
                        return@launch
                    }
                    while (pauseFlag.get() && isActive && sessionToken == activeSessionToken) {
                        delay(80)
                    }
                    if (!isActive || sessionToken != activeSessionToken) {
                        currentDeferred?.cancel()
                        return@launch
                    }

                    val nextDeferred = if (i + 1 < chunks.size) {
                        async {
                            fetchWavChunk(
                                proxyUrl = proxyUrl,
                                directApiKey = cleanKey,
                                text = chunks[i + 1],
                                languageCode = resolvedLang,
                                pace = speechRate,
                                appCheckToken = appCheckToken
                            )
                        }
                    } else null

                    val audioRes = currentDeferred!!.await()
                    if (audioRes.isFailure) {
                        nextDeferred?.cancel()
                        val err = audioRes.exceptionOrNull()?.message ?: "Sarvam TTS failed"
                        if (isActive && sessionToken == activeSessionToken) {
                            cleanupSessionResources()
                            withContext(Dispatchers.Main) { onError(err) }
                        }
                        return@launch
                    }

                    val wavFile = audioRes.getOrThrow()
                    if (!started && isActive && sessionToken == activeSessionToken) {
                        started = true
                        withContext(Dispatchers.Main) { onStart() }
                    }
                    playWavFileSuspending(wavFile, sessionToken)
                    safeDeleteFile(wavFile)
                    currentDeferred = nextDeferred
                }

                if (isActive && sessionToken == activeSessionToken) {
                    cleanupSessionResources()
                    withContext(Dispatchers.Main) { onDone() }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (sessionToken == activeSessionToken) {
                    val safeErr = cryptoManager.sanitizeErrorMessage(e, "Sarvam TTS error")
                    cleanupSessionResources()
                    withContext(Dispatchers.Main) { onError(safeErr) }
                }
            }
        }
    }

    private fun fetchWavChunk(
        proxyUrl: String?,
        directApiKey: String,
        text: String,
        languageCode: String,
        pace: Float,
        appCheckToken: String?
    ): Result<File> {
        val cacheKey = audioCache.buildKey(
            provider = "SARVAM",
            voiceId = DEFAULT_SPEAKER,
            modelId = DEFAULT_MODEL,
            languageCode = languageCode,
            speechRate = pace,
            text = text
        )
        if (audioCache.isCacheable(text)) {
            val cachedBytes = audioCache.get(cacheKey)
            if (cachedBytes != null) {
                val cachedFile = File.createTempFile("nexor_sarvam_cache_", ".wav", context.cacheDir)
                synchronized(lock) { activeTempFiles.add(cachedFile) }
                cachedFile.writeBytes(cachedBytes)
                return Result.success(cachedFile)
            }
        }

        val useProxy = !proxyUrl.isNullOrBlank()
        val reqBuilder = Request.Builder()
            .url(if (useProxy) proxyUrl!! else DIRECT_TTS_URL)

        if (useProxy) {
            if (!appCheckToken.isNullOrBlank()) {
                reqBuilder.addHeader("X-Firebase-AppCheck", appCheckToken)
            }
            reqBuilder.post(buildProxyPayload(text, languageCode, pace = pace).toString().toRequestBody(MEDIA_TYPE_JSON.toMediaType()))
        } else {
            reqBuilder.addHeader("api-subscription-key", directApiKey)
            reqBuilder.post(buildDirectPayload(text, languageCode, pace = pace).toString().toRequestBody(MEDIA_TYPE_JSON.toMediaType()))
        }

        val call = client.newCall(reqBuilder.build())
        synchronized(lock) { inFlightCalls.add(call) }

        return try {
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    val errText = response.body?.string().orEmpty()
                    val parsed = try {
                        val j = JSONObject(errText)
                        j.optString("error").ifBlank { j.optString("message") }
                    } catch (_: Exception) { "" }
                    val msg = parsed.ifBlank { "Sarvam TTS returned HTTP ${response.code}" }
                    return Result.failure(IllegalStateException(cryptoManager.sanitizeErrorMessage(IllegalStateException(msg))))
                }

                val wavBytes: ByteArray = if (useProxy && response.header("Content-Type")?.contains("audio/", ignoreCase = true) == true) {
                    response.body?.bytes() ?: ByteArray(0)
                } else {
                    val raw = response.body?.string().orEmpty()
                    val b64 = JSONObject(raw).optJSONArray("audios")?.optString(0).orEmpty()
                    if (b64.isBlank()) ByteArray(0) else Base64.decode(b64, Base64.DEFAULT)
                }

                if (wavBytes.isEmpty()) {
                    return Result.failure(IllegalStateException("Sarvam TTS returned empty audio."))
                }

                audioCache.put(cacheKey, wavBytes, text)

                val tempFile = File.createTempFile("nexor_sarvam_", ".wav", context.cacheDir)
                synchronized(lock) { activeTempFiles.add(tempFile) }
                tempFile.writeBytes(wavBytes)
                Result.success(tempFile)
            }
        } catch (e: IOException) {
            if (call.isCanceled()) Result.failure(CancellationException("Interrupted"))
            else Result.failure(IllegalStateException(cryptoManager.sanitizeErrorMessage(e, "Network error reaching Sarvam TTS")))
        } catch (e: Exception) {
            Result.failure(IllegalStateException(cryptoManager.sanitizeErrorMessage(e, "Sarvam TTS failure")))
        } finally {
            synchronized(lock) { inFlightCalls.remove(call) }
        }
    }

    private suspend fun playWavFileSuspending(wavFile: File, sessionToken: Long) {
        if (wavFile.length() <= 0L) return
        suspendCancellableCoroutine<Unit> { cont ->
            val player = MediaPlayer()
            synchronized(lock) { activeMediaPlayer = player }

            fun releasePlayer() {
                synchronized(lock) {
                    if (activeMediaPlayer === player) activeMediaPlayer = null
                }
                try { if (player.isPlaying) player.stop() } catch (_: Exception) {}
                try { player.release() } catch (_: Exception) {}
            }

            cont.invokeOnCancellation { releasePlayer() }

            try {
                player.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                player.setDataSource(wavFile.absolutePath)
                player.setOnPreparedListener { mp ->
                    if (sessionToken != activeSessionToken || !cont.isActive) {
                        releasePlayer()
                        return@setOnPreparedListener
                    }
                    if (!pauseFlag.get()) mp.start()
                }
                player.setOnCompletionListener {
                    releasePlayer()
                    if (cont.isActive) cont.resume(Unit)
                }
                player.setOnErrorListener { _, _, _ ->
                    releasePlayer()
                    if (cont.isActive) cont.resume(Unit)
                    true
                }
                player.prepareAsync()
            } catch (_: Exception) {
                releasePlayer()
                if (cont.isActive) cont.resume(Unit)
            }
        }
    }

    fun pause(): Boolean {
        if (!isSpeakingFlag || pauseFlag.get()) return false
        pauseFlag.set(true)
        isSpeakingFlag = false
        isPausedFlag = true
        synchronized(lock) {
            try {
                if (activeMediaPlayer?.isPlaying == true) activeMediaPlayer?.pause()
            } catch (_: Exception) {}
        }
        return true
    }

    fun resume(): Boolean {
        if (!isPausedFlag) return false
        pauseFlag.set(false)
        isPausedFlag = false
        isSpeakingFlag = true
        synchronized(lock) {
            try {
                activeMediaPlayer?.let { if (!it.isPlaying) it.start() }
            } catch (_: Exception) {}
        }
        return true
    }

    fun stop() {
        synchronized(lock) {
            activeSessionToken = System.currentTimeMillis() + 1L
            pauseFlag.set(false)
            activeSentenceChannel?.close()
            activeSentenceChannel = null
        }
        activeJob?.cancel()
        activeJob = null
        cleanupSessionResources()
    }

    fun interrupt() = stop()

    private fun cleanupSessionResources() {
        isSpeakingFlag = false
        isPausedFlag = false
        synchronized(lock) {
            inFlightCalls.toList().forEach { try { it.cancel() } catch (_: Exception) {} }
            inFlightCalls.clear()
            activeMediaPlayer?.let { mp ->
                try { if (mp.isPlaying) mp.stop() } catch (_: Exception) {}
                try { mp.release() } catch (_: Exception) {}
            }
            activeMediaPlayer = null
            activeTempFiles.toList().forEach { safeDeleteFile(it) }
            activeTempFiles.clear()
        }
        abandonAudioFocus()
    }

    private fun requestAudioFocus() {
        if (audioManager == null) return
        try {
            val res = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setOnAudioFocusChangeListener { fc ->
                        when (fc) {
                            AudioManager.AUDIOFOCUS_LOSS -> stop()
                            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> pause()
                        }
                    }
                    .build()
                audioFocusRequest = req
                audioManager.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                audioManager.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            }
            isAudioFocusAcquired = (res == AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        } catch (e: Exception) {
            Log.w(TAG, "AudioFocus warning: ${e.message}")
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

    private fun safeDeleteFile(file: File) {
        try { if (file.exists()) file.delete() } catch (_: Exception) {}
    }

    private fun sanitizeForSpeech(rawText: String): String {
        return rawText
            .replace(Regex("```[\\s\\S]*?```"), " ")
            .replace(Regex("`[^`]*`"), " ")
            .replace(Regex("\\[([^\\]]+)\\]\\([^)]+\\)"), "$1")
            .replace(Regex("[*_~]{1,3}"), "")
            .replace(Regex("\\[[^\\]]+\\]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun splitIntoChunks(text: String): List<String> {
        val sentences = text.split(Regex("(?<=[.!?।])\\s+"))
        val chunks = mutableListOf<String>()
        val batch = StringBuilder()
        for (s in sentences) {
            val t = s.trim()
            if (t.isBlank()) continue
            if (batch.isNotEmpty() && batch.length + t.length + 1 > 420) {
                chunks.add(batch.toString().trim())
                batch.clear()
            }
            if (batch.isNotEmpty()) batch.append(' ')
            batch.append(t)
        }
        if (batch.isNotEmpty()) chunks.add(batch.toString().trim())
        return chunks.ifEmpty { listOf(text.take(450)) }
    }
}
