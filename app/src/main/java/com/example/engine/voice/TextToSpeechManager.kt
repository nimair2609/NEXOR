package com.example.engine.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import java.util.Locale
import java.util.UUID

/**
 * Authoritative Text-to-Speech manager for NEXOR.
 * Provides natural conversational cadence, robust audio focus management,
 * and guaranteed single-completion tracking to prevent premature recognition echo loops.
 */
class TextToSpeechManager(
    private val context: Context,
    private val onInitSuccess: () -> Unit = {},
    private val onInitError: (String) -> Unit = {}
) {
    companion object {
        private const val TAG = "TextToSpeechManager"
        const val DEFAULT_SPEECH_RATE = 0.92f
        const val DEFAULT_SPEECH_PITCH = 1.02f
        const val DEFAULT_SENTENCE_PAUSE_MS = 350L
    }

    private var tts: TextToSpeech? = null
    var isInitialized = false
        private set

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var audioFocusRequest: AudioFocusRequest? = null
    var isAudioFocusAcquired = false
        private set

    private var currentOnDone: (() -> Unit)? = null
    private var currentOnStart: (() -> Unit)? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var isSpeaking = false

    @Volatile
    private var isPaused = false

    @Volatile
    private var currentExpectedFinalUtteranceId: String? = null

    @Volatile
    private var activeSpeechSessionId: Long = 0L

    private var queuedSentences: MutableList<String> = mutableListOf()
    @Volatile
    private var currentSentenceIndex: Int = 0
    private var lastSpeechRate: Float = DEFAULT_SPEECH_RATE
    private var lastSpeechPitch: Float = DEFAULT_SPEECH_PITCH
    private var lastLanguageCode: String = "en-IN"
    private var lastVoiceName: String? = null
    private var lastSentencePauseMs: Long = DEFAULT_SENTENCE_PAUSE_MS

    // Cached TTS configuration state to avoid redundant Binder IPC calls per utterance
    private var appliedLanguageTag: String? = null
    private var appliedVoiceName: String? = null
    private var appliedSpeechRate: Float = -1f
    private var appliedSpeechPitch: Float = -1f
    private var cachedVoicesForLookup: List<Voice> = emptyList()

    // Incremental streaming session state
    private val streamLock = Any()
    private var isStreamingSessionOpen = false
    private var streamingUtteranceCounter = 0
    private var lastEnqueuedStreamingUtteranceId: String? = null
    private var streamingStartedFired = false
    private val completedStreamingUtteranceIds = HashSet<String>()

    init {
        initializeTts()
    }

    private fun initializeTts() {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                isInitialized = true
                tts?.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                val result = tts?.setLanguage(Locale.forLanguageTag("en-IN"))
                if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts?.language = Locale.getDefault()
                }
                setupProgressListener()
                onInitSuccess()
            } else {
                Log.e(TAG, "TTS Initialization failed with status $status")
                onInitError("TTS Initialization failed ($status)")
            }
        }
    }

    private fun setupProgressListener() {
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                isSpeaking = true
                val idx = utteranceId?.substringAfterLast("_")?.toIntOrNull()
                if (idx != null) {
                    currentSentenceIndex = idx
                }
                val shouldNotifyStart = synchronized(streamLock) {
                    if (streamingStartedFired) {
                        false
                    } else {
                        streamingStartedFired = true
                        true
                    }
                }
                if (shouldNotifyStart) {
                    mainHandler.post { currentOnStart?.invoke() }
                }
            }

            override fun onDone(utteranceId: String?) {
                val shouldComplete = synchronized(streamLock) {
                    if (utteranceId != null) {
                        completedStreamingUtteranceIds.add(utteranceId)
                    }
                    utteranceId != null && utteranceId == currentExpectedFinalUtteranceId && !isStreamingSessionOpen
                }
                // Critical Echo Fix: ONLY fire completion when the FINAL queued utterance finishes
                if (shouldComplete) {
                    Log.d(TAG, "Final utterance $utteranceId completed. Finishing speaking session.")
                    finishCompletedSpeechSession()
                } else {
                    Log.d(TAG, "Intermediate sentence utterance $utteranceId done. Continuing speech...")
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                handleSpeechError(utteranceId, -1)
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                handleSpeechError(utteranceId, errorCode)
            }
        })
    }

    private fun finishCompletedSpeechSession() {
        isSpeaking = false
        isPaused = false
        synchronized(streamLock) {
            isStreamingSessionOpen = false
            lastEnqueuedStreamingUtteranceId = null
            completedStreamingUtteranceIds.clear()
        }
        queuedSentences.clear()
        currentSentenceIndex = 0
        currentExpectedFinalUtteranceId = null
        abandonAudioFocus()
        val callback = currentOnDone
        currentOnDone = null
        currentOnStart = null
        mainHandler.post { callback?.invoke() }
    }

    private fun handleSpeechError(utteranceId: String?, errorCode: Int) {
        Log.w(TAG, "TTS Utterance error for id=$utteranceId, code=$errorCode")
        val shouldComplete = synchronized(streamLock) {
            if (utteranceId != null) {
                completedStreamingUtteranceIds.add(utteranceId)
            }
            utteranceId == null || (utteranceId == currentExpectedFinalUtteranceId && !isStreamingSessionOpen)
        }
        if (shouldComplete) {
            finishCompletedSpeechSession()
        }
    }

    private fun requestAudioFocus(): Boolean {
        if (audioManager == null) return false
        return try {
            val res = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val playbackAttributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
                val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(playbackAttributes)
                    .setAcceptsDelayedFocusGain(false)
                    .setOnAudioFocusChangeListener { focusChange ->
                        if (focusChange == AudioManager.AUDIOFOCUS_LOSS) {
                            stop()
                        }
                    }
                    .build()
                audioFocusRequest = request
                audioManager.requestAudioFocus(request)
            } else {
                @Suppress("DEPRECATION")
                audioManager.requestAudioFocus(
                    { focusChange -> if (focusChange == AudioManager.AUDIOFOCUS_LOSS) stop() },
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
                )
            }
            isAudioFocusAcquired = (res == AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
            isAudioFocusAcquired
        } catch (e: Exception) {
            Log.w(TAG, "Audio focus request error: ${e.message}")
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
        } catch (e: Exception) {
            Log.w(TAG, "Abandon audio focus error", e)
        } finally {
            isAudioFocusAcquired = false
            audioFocusRequest = null
        }
    }

    /**
     * Cleans raw text for natural speech synthesis:
     * - Strips markdown formatting (bold, italic, headers, bullets, code blocks, URLs)
     * - Cleans bracketed tags [like this]
     * - Converts math operators and abbreviations to spoken words
     */
    fun sanitizeForSpeech(rawText: String): String {
        return rawText
            // Remove code blocks
            .replace(Regex("```[\\s\\S]*?```"), " ")
            .replace(Regex("`[^`]*`"), " ")
            // Remove markdown links [text](url) -> text
            .replace(Regex("\\[([^\\]]+)\\]\\([^)]+\\)"), "$1")
            // Remove image links
            .replace(Regex("!\\[[^\\]]*\\]\\([^)]+\\)"), " ")
            // Remove bold/italics
            .replace(Regex("[*_~]{1,3}"), "")
            // Remove headers
            .replace(Regex("(?m)^#{1,6}\\s+"), "")
            // Remove list bullets
            .replace(Regex("(?m)^[\\s*•-]+\\s+"), "")
            // Remove bracketed system tags like [Gemma 3 local error: ...]
            .replace(Regex("\\[[^\\]]+\\]"), "")
            // Replace common symbols with words for clear pronunciation
            .replace(" & ", " and ")
            .replace(" %", " percent")
            .replace("+", " plus ")
            .replace("=", " equals ")
            // Normalize spaces
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    /**
     * Splits long text into natural sentence units for smooth pacing and pause insertion.
     */
    private fun splitIntoSentences(text: String): List<String> {
        val cleaned = sanitizeForSpeech(text)
        if (cleaned.isBlank()) return emptyList()

        // Split on English, Hindi, and Bengali sentence punctuation followed by whitespace
        val rawSentences = cleaned.split(Regex("(?<=[.!?।])\\s+"))
        val result = mutableListOf<String>()

        for (s in rawSentences) {
            val trimmed = s.trim()
            if (trimmed.isNotBlank()) {
                if (trimmed.length > 180 && (trimmed.contains(",") || trimmed.contains(";"))) {
                    val subParts = trimmed.split(Regex("(?<=[,;])\\s+"))
                    result.addAll(subParts.map { it.trim() }.filter { it.isNotBlank() })
                } else {
                    result.add(trimmed)
                }
            }
        }
        return if (result.isEmpty()) listOf(cleaned) else result
    }

    private fun applyTtsParametersIfNeeded(
        speechRate: Float,
        speechPitch: Float,
        languageCode: String,
        voiceName: String?
    ) {
        val engine = tts ?: return
        val normalizedRate = speechRate.coerceIn(0.5f, 2.0f)
        val normalizedPitch = speechPitch.coerceIn(0.5f, 2.0f)

        if (!languageCode.equals(appliedLanguageTag, ignoreCase = true)) {
            val targetLocale = when {
                languageCode.equals("bn-IN", ignoreCase = true) -> Locale.forLanguageTag("bn-IN")
                languageCode.equals("hi-IN", ignoreCase = true) -> Locale.forLanguageTag("hi-IN")
                languageCode.equals("en-US", ignoreCase = true) -> Locale.US
                languageCode.equals("en-GB", ignoreCase = true) -> Locale.UK
                else -> Locale.forLanguageTag("en-IN")
            }
            val langResult = engine.setLanguage(targetLocale)
            if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                val fallbackTag = if (targetLocale.language == "bn") Locale.forLanguageTag("bn") else Locale.forLanguageTag("en-IN")
                val fbResult = engine.setLanguage(fallbackTag)
                if (fbResult == TextToSpeech.LANG_MISSING_DATA || fbResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                    engine.language = Locale.getDefault()
                }
            }
            appliedLanguageTag = languageCode
        }

        if (kotlin.math.abs(appliedSpeechRate - normalizedRate) > 0.01f) {
            engine.setSpeechRate(normalizedRate)
            appliedSpeechRate = normalizedRate
        }
        if (kotlin.math.abs(appliedSpeechPitch - normalizedPitch) > 0.01f) {
            engine.setPitch(normalizedPitch)
            appliedSpeechPitch = normalizedPitch
        }

        val voiceToMatch = voiceName?.trim()
        if (!voiceToMatch.isNullOrBlank() && !voiceToMatch.equals(appliedVoiceName, ignoreCase = true)) {
            if (cachedVoicesForLookup.isEmpty()) {
                cachedVoicesForLookup = getAvailableVoices()
            }
            var matchedVoice = cachedVoicesForLookup.firstOrNull {
                it.name.equals(voiceToMatch, ignoreCase = true) ||
                    it.name.contains(voiceToMatch, ignoreCase = true)
            }
            if (matchedVoice == null) {
                // Refresh once in case new engine voices finished loading
                cachedVoicesForLookup = getAvailableVoices()
                matchedVoice = cachedVoicesForLookup.firstOrNull {
                    it.name.equals(voiceToMatch, ignoreCase = true) ||
                        it.name.contains(voiceToMatch, ignoreCase = true)
                } ?: cachedVoicesForLookup.firstOrNull {
                    it.locale.toLanguageTag().equals(languageCode, ignoreCase = true)
                }
            }
            if (matchedVoice != null) {
                engine.voice = matchedVoice
                appliedVoiceName = voiceToMatch
                Log.d(TAG, "Applied TTS voice: ${matchedVoice.name} (locale=${matchedVoice.locale})")
            } else if (cachedVoicesForLookup.isNotEmpty()) {
                engine.voice = cachedVoicesForLookup.first()
                appliedVoiceName = voiceToMatch
                Log.w(TAG, "Voice '$voiceToMatch' not found; fell back to ${cachedVoicesForLookup.first().name}")
            }
        }
    }

    /**
     * Opens an incremental streaming TTS session that reuses the already-initialized TTS engine
     * and speaks sentences as soon as they arrive from the LLM stream (no stop/reconnect per sentence).
     */
    fun startStreamingSession(
        speechRate: Float = DEFAULT_SPEECH_RATE,
        speechPitch: Float = DEFAULT_SPEECH_PITCH,
        languageCode: String = "en-IN",
        voiceName: String? = null,
        sentencePauseMs: Long = DEFAULT_SENTENCE_PAUSE_MS,
        onStart: (() -> Unit)? = null,
        onDone: (() -> Unit)? = null
    ): Boolean {
        if (!isInitialized || tts == null) {
            onDone?.invoke()
            return false
        }

        stop()

        activeSpeechSessionId = System.currentTimeMillis()
        currentOnStart = onStart
        currentOnDone = onDone
        queuedSentences.clear()
        currentSentenceIndex = 0
        isPaused = false
        lastSpeechRate = speechRate
        lastSpeechPitch = speechPitch
        lastLanguageCode = languageCode
        lastVoiceName = voiceName
        lastSentencePauseMs = sentencePauseMs

        synchronized(streamLock) {
            isStreamingSessionOpen = true
            streamingUtteranceCounter = 0
            lastEnqueuedStreamingUtteranceId = null
            streamingStartedFired = false
            completedStreamingUtteranceIds.clear()
            currentExpectedFinalUtteranceId = null
        }

        requestAudioFocus()
        isSpeaking = true
        try {
            applyTtsParametersIfNeeded(speechRate, speechPitch, languageCode, voiceName)
        } catch (e: Exception) {
            Log.w(TAG, "Error preparing streaming TTS params: ${e.message}")
        }
        return true
    }

    fun enqueueStreamingSentence(rawSentence: String) {
        if (!isInitialized || tts == null) return
        val cleaned = sanitizeForSpeech(rawSentence)
        if (cleaned.isBlank()) return

        val utteranceId: String
        val queueMode: Int
        val insertLeadingPause: Boolean
        synchronized(streamLock) {
            if (!isStreamingSessionOpen) return
            val idx = streamingUtteranceCounter++
            utteranceId = "stream_${activeSpeechSessionId}_$idx"
            lastEnqueuedStreamingUtteranceId = utteranceId
            queueMode = if (idx == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            insertLeadingPause = (idx > 0 && lastSentencePauseMs > 0L)
            queuedSentences.add(cleaned)
        }

        try {
            if (insertLeadingPause) {
                tts?.playSilentUtterance(lastSentencePauseMs, TextToSpeech.QUEUE_ADD, null)
            }
            tts?.speak(cleaned, queueMode, null, utteranceId)
        } catch (e: Exception) {
            Log.e(TAG, "Error enqueuing streaming sentence", e)
        }
    }

    fun finishStreamingSession() {
        val shouldCompleteNow: Boolean
        synchronized(streamLock) {
            isStreamingSessionOpen = false
            val finalId = lastEnqueuedStreamingUtteranceId
            if (finalId == null) {
                shouldCompleteNow = true
            } else if (completedStreamingUtteranceIds.contains(finalId)) {
                shouldCompleteNow = true
            } else {
                currentExpectedFinalUtteranceId = finalId
                shouldCompleteNow = false
            }
        }
        if (shouldCompleteNow) {
            finishCompletedSpeechSession()
        }
    }

    /**
     * Speaks text with natural rhythm, speed, pitch, and voice settings.
     * Guaranteed single onDone invocation when all sentences finish speaking.
     */
    fun speak(
        text: String,
        speechRate: Float = DEFAULT_SPEECH_RATE,
        speechPitch: Float = DEFAULT_SPEECH_PITCH,
        languageCode: String = "en-IN",
        voiceName: String? = null,
        sentencePauseMs: Long = DEFAULT_SENTENCE_PAUSE_MS,
        onStart: (() -> Unit)? = null,
        onDone: (() -> Unit)? = null
    ) {
        if (!isInitialized || tts == null) {
            onDone?.invoke()
            return
        }

        // Interrupt any previous speech immediately
        stop()

        val sentences = splitIntoSentences(text)
        if (sentences.isEmpty()) {
            onDone?.invoke()
            return
        }

        activeSpeechSessionId = System.currentTimeMillis()
        currentOnStart = onStart
        currentOnDone = onDone
        queuedSentences = sentences.toMutableList()
        currentSentenceIndex = 0
        isPaused = false
        lastSpeechRate = speechRate
        lastSpeechPitch = speechPitch
        lastLanguageCode = languageCode
        lastVoiceName = voiceName
        lastSentencePauseMs = sentencePauseMs

        synchronized(streamLock) {
            isStreamingSessionOpen = false
            streamingStartedFired = false
            completedStreamingUtteranceIds.clear()
        }

        enqueueRemainingSentences(startIndex = 0)
    }

    private fun enqueueRemainingSentences(startIndex: Int) {
        if (!isInitialized || tts == null || startIndex >= queuedSentences.size) {
            finishCompletedSpeechSession()
            return
        }

        requestAudioFocus()
        isSpeaking = true
        isPaused = false

        try {
            applyTtsParametersIfNeeded(
                speechRate = lastSpeechRate,
                speechPitch = lastSpeechPitch,
                languageCode = lastLanguageCode,
                voiceName = lastVoiceName
            )

            val finalIdx = queuedSentences.size - 1
            val finalId = "utterance_${activeSpeechSessionId}_final"
            currentExpectedFinalUtteranceId = finalId

            // Queue remaining sentences with QUEUE_ADD and silence pauses
            for (i in startIndex..finalIdx) {
                val sentence = queuedSentences[i]
                val utteranceId = if (i == finalIdx) finalId else "utterance_${activeSpeechSessionId}_$i"
                val queueMode = if (i == startIndex) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
                tts?.speak(sentence, queueMode, null, utteranceId)

                if (i < finalIdx && lastSentencePauseMs > 0) {
                    tts?.playSilentUtterance(lastSentencePauseMs, TextToSpeech.QUEUE_ADD, null)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error during TTS speak", e)
            finishCompletedSpeechSession()
        }
    }

    fun pause(): Boolean {
        if (!isSpeaking || queuedSentences.isEmpty()) return false
        isPaused = true
        isSpeaking = false
        synchronized(streamLock) {
            isStreamingSessionOpen = false
        }
        currentExpectedFinalUtteranceId = null
        try {
            tts?.stop()
        } catch (e: Exception) {
            Log.w(TAG, "Error pausing TTS", e)
        } finally {
            abandonAudioFocus()
        }
        return true
    }

    fun resume(): Boolean {
        if (!isPaused || queuedSentences.isEmpty()) return false
        synchronized(streamLock) {
            streamingStartedFired = false
            completedStreamingUtteranceIds.clear()
        }
        enqueueRemainingSentences(currentSentenceIndex.coerceIn(0, queuedSentences.lastIndex))
        return true
    }

    fun isPaused(): Boolean = isPaused

    fun setVoice(voiceName: String?) {
        lastVoiceName = voiceName
        appliedVoiceName = null
        cachedVoicesForLookup = emptyList()
        if (isInitialized && tts != null && !voiceName.isNullOrBlank()) {
            val available = getAvailableVoices()
            cachedVoicesForLookup = available
            val matched = available.firstOrNull {
                it.name.equals(voiceName, ignoreCase = true) ||
                    it.name.contains(voiceName, ignoreCase = true)
            }
            if (matched != null) {
                tts?.voice = matched
                appliedVoiceName = voiceName
                Log.d(TAG, "Successfully applied voice change: ${matched.name}")
            } else {
                Log.w(TAG, "Voice name '$voiceName' not found among ${available.size} voices")
            }
        }
    }

    fun getAvailableVoices(): List<Voice> {
        return try {
            tts?.voices?.toList() ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }

    /**
     * Stop speaking immediately on user interrupt (e.g. user taps mic or starts speaking).
     */
    fun stop() {
        try {
            isSpeaking = false
            isPaused = false
            synchronized(streamLock) {
                isStreamingSessionOpen = false
                lastEnqueuedStreamingUtteranceId = null
                streamingStartedFired = false
                completedStreamingUtteranceIds.clear()
            }
            queuedSentences.clear()
            currentSentenceIndex = 0
            currentExpectedFinalUtteranceId = null
            currentOnStart = null
            currentOnDone = null
            tts?.stop()
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping TTS", e)
        } finally {
            abandonAudioFocus()
        }
    }

    fun isSpeaking(): Boolean = isSpeaking

    fun shutdown() {
        try {
            stop()
            tts?.shutdown()
        } catch (e: Exception) {
            Log.e(TAG, "Error shutting down TTS", e)
        } finally {
            tts = null
            isInitialized = false
            isSpeaking = false
            abandonAudioFocus()
        }
    }
}
