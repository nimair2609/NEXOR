package com.example.engine.voice

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import java.util.Locale
import java.util.UUID

/**
 * Natural Human-Like Text-to-Speech manager for NEXOR.
 * Provides warm, calm, conversational cadence (~0.92x speed, ~1.02x pitch)
 * with natural inter-sentence pauses (300-450ms) and markdown/emoji stripping.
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

    private var currentOnDone: (() -> Unit)? = null
    private var currentOnStart: (() -> Unit)? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var isSpeaking = false

    init {
        initializeTts()
    }

    private fun initializeTts() {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                isInitialized = true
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
                mainHandler.post { currentOnStart?.invoke() }
            }

            override fun onDone(utteranceId: String?) {
                isSpeaking = false
                mainHandler.post { currentOnDone?.invoke() }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                isSpeaking = false
                mainHandler.post { currentOnDone?.invoke() }
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                Log.w(TAG, "TTS Utterance error code: $errorCode")
                isSpeaking = false
                mainHandler.post { currentOnDone?.invoke() }
            }
        })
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

        // Split on punctuation followed by whitespace or end of line
        val rawSentences = cleaned.split(Regex("(?<=[.!?])\\s+"))
        val result = mutableListOf<String>()

        for (s in rawSentences) {
            val trimmed = s.trim()
            if (trimmed.isNotBlank()) {
                // If a sentence is unusually long (>180 chars), split on commas/semicolons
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

    /**
     * Speaks text with natural rhythm, speed, pitch, and voice settings.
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

        currentOnStart = onStart
        currentOnDone = onDone

        val sentences = splitIntoSentences(text)
        if (sentences.isEmpty()) {
            onDone?.invoke()
            return
        }

        try {
            val targetLocale = when (languageCode) {
                "hi-IN" -> Locale.forLanguageTag("hi-IN")
                "en-US" -> Locale.US
                "en-GB" -> Locale.UK
                else -> Locale.forLanguageTag("en-IN")
            }
            tts?.language = targetLocale
            tts?.setSpeechRate(speechRate.coerceIn(0.5f, 2.0f))
            tts?.setPitch(speechPitch.coerceIn(0.5f, 2.0f))

            // Select specific voice if provided
            if (!voiceName.isNullOrBlank()) {
                val matchedVoice = getAvailableVoices().firstOrNull { it.name == voiceName }
                if (matchedVoice != null) {
                    tts?.voice = matchedVoice
                }
            }

            // Queue sentences with QUEUE_ADD and silence pauses
            for (i in sentences.indices) {
                val sentence = sentences[i]
                val utteranceId = UUID.randomUUID().toString()
                val queueMode = if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
                tts?.speak(sentence, queueMode, null, utteranceId)

                // Add natural pause between sentences if not last sentence
                if (i < sentences.size - 1 && sentencePauseMs > 0) {
                    tts?.playSilentUtterance(sentencePauseMs, TextToSpeech.QUEUE_ADD, null)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error during TTS speak", e)
            onDone?.invoke()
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
            tts?.stop()
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping TTS", e)
        }
    }

    fun isSpeaking(): Boolean = isSpeaking

    fun shutdown() {
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (e: Exception) {
            Log.e(TAG, "Error shutting down TTS", e)
        } finally {
            tts = null
            isInitialized = false
            isSpeaking = false
        }
    }
}
