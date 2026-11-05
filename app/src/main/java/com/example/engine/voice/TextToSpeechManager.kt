package com.example.engine.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.util.Locale
import java.util.UUID

class TextToSpeechManager(
    private val context: Context,
    private val onInitSuccess: () -> Unit = {},
    private val onInitError: (String) -> Unit = {}
) {
    private val TAG = "TextToSpeechManager"
    private var tts: TextToSpeech? = null
    private var isInitialized = false
    private var currentOnDone: (() -> Unit)? = null
    private var currentOnStart: (() -> Unit)? = null

    init {
        tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                isInitialized = true
                val result = tts?.setLanguage(Locale.forLanguageTag("en-IN"))
                if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                    // Fallback to default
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
                currentOnStart?.invoke()
            }

            override fun onDone(utteranceId: String?) {
                currentOnDone?.invoke()
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                currentOnDone?.invoke()
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                Log.w(TAG, "TTS Utterance error code: $errorCode")
                currentOnDone?.invoke()
            }
        })
    }

    fun speak(
        text: String,
        speechRate: Float = 1.05f,
        speechPitch: Float = 1.0f,
        languageCode: String = "en-IN",
        onStart: (() -> Unit)? = null,
        onDone: (() -> Unit)? = null
    ) {
        if (!isInitialized || tts == null) {
            onDone?.invoke()
            return
        }

        currentOnStart = onStart
        currentOnDone = onDone

        try {
            val locale = when (languageCode) {
                "hi-IN" -> Locale.forLanguageTag("hi-IN")
                "en-US" -> Locale.US
                else -> Locale.forLanguageTag("en-IN")
            }
            tts?.language = locale
            tts?.setSpeechRate(speechRate.coerceIn(0.5f, 2.0f))
            tts?.setPitch(speechPitch.coerceIn(0.5f, 2.0f))

            val utteranceId = UUID.randomUUID().toString()
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        } catch (e: Exception) {
            Log.e(TAG, "Error during TTS speak", e)
            onDone?.invoke()
        }
    }

    fun stop() {
        try {
            tts?.stop()
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping TTS", e)
        }
    }

    fun shutdown() {
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (e: Exception) {
            Log.e(TAG, "Error shutting down TTS", e)
        } finally {
            tts = null
            isInitialized = false
        }
    }
}
