package com.example.engine.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

class SpeechRecognitionManager(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onReadyForSpeech: (sessionId: Long) -> Unit,
    private val onRmsChanged: (rmsDb: Float) -> Unit,
    private val onPartialResult: (partialText: String, sessionId: Long) -> Unit,
    private val onFinalResult: (fullText: String, sessionId: Long) -> Unit,
    private val onError: (errorCode: Int, errorMessage: String, sessionId: Long) -> Unit
) {
    private val TAG = "SpeechRecognitionMgr"
    private var speechRecognizer: SpeechRecognizer? = null
    val isListening: Boolean
        get() = _isListening.get()
    private val _isListening = AtomicBoolean(false)

    @Volatile
    var activeSessionId: Long = 0L
        private set

    @Volatile
    private var resultDispatchedForSession: Long = 0L

    private var usingOnDeviceRecognizer = false

    init {
        initRecognizer(preferOnDevice = false)
    }

    fun isOnDeviceRecognitionSupported(): Boolean {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
    }

    private fun initRecognizer(preferOnDevice: Boolean = false) {
        try {
            speechRecognizer?.destroy()
            speechRecognizer = null
            if (preferOnDevice && isOnDeviceRecognitionSupported() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                speechRecognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(context).apply {
                    setRecognitionListener(createListener())
                }
                usingOnDeviceRecognizer = true
                return
            }
            if (SpeechRecognizer.isRecognitionAvailable(context)) {
                speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                    setRecognitionListener(createListener())
                }
                usingOnDeviceRecognizer = false
            } else {
                Log.w(TAG, "Speech recognition is not available on this device")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error creating SpeechRecognizer (preferOnDevice=$preferOnDevice)", e)
            usingOnDeviceRecognizer = false
        }
    }

    private fun createListener(): RecognitionListener {
        return object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                val current = activeSessionId
                if (current == 0L) return
                _isListening.set(true)
                scope.launch(Dispatchers.Main) { onReadyForSpeech(current) }
            }

            override fun onBeginningOfSpeech() {
                _isListening.set(true)
            }

            override fun onRmsChanged(rmsdB: Float) {
                if (activeSessionId == 0L) return
                scope.launch(Dispatchers.Main) { onRmsChanged(rmsdB) }
            }

            override fun onBufferReceived(buffer: ByteArray?) {}

            override fun onEndOfSpeech() {
                _isListening.set(false)
            }

            override fun onError(error: Int) {
                val current = activeSessionId
                _isListening.set(false)
                if (current == 0L) {
                    Log.d(TAG, "Ignoring recognition error $error for stale/inactive session")
                    return
                }

                val msg = when (error) {
                    SpeechRecognizer.ERROR_AUDIO -> "Audio recording error"
                    SpeechRecognizer.ERROR_CLIENT -> "Client error"
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Insufficient permissions"
                    SpeechRecognizer.ERROR_NETWORK -> "Network error"
                    SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network timeout"
                    SpeechRecognizer.ERROR_NO_MATCH -> "No speech recognized"
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Recognition engine busy"
                    SpeechRecognizer.ERROR_SERVER -> "Server error"
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Speech input timeout"
                    else -> "Speech recognition error ($error)"
                }
                Log.w(TAG, "SpeechRecognizer error for session $current: $msg")
                activeSessionId = 0L
                scope.launch(Dispatchers.Main) { onError(error, msg, current) }
            }

            override fun onResults(results: Bundle?) {
                val current = activeSessionId
                _isListening.set(false)
                if (current == 0L || resultDispatchedForSession == current) {
                    Log.d(TAG, "Ignoring results for stale or already dispatched session $current")
                    return
                }

                resultDispatchedForSession = current
                activeSessionId = 0L

                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val recognizedText = matches?.firstOrNull() ?: ""
                Log.d(TAG, "Recognized speech for session $current: \"$recognizedText\"")
                scope.launch(Dispatchers.Main) {
                    onFinalResult(recognizedText, current)
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val current = activeSessionId
                if (current == 0L) return

                val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val partial = matches?.firstOrNull() ?: ""
                if (partial.isNotBlank()) {
                    scope.launch(Dispatchers.Main) {
                        onPartialResult(partial, current)
                    }
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        }
    }

    fun startListening(
        sessionId: Long,
        languagePreference: String = "en-IN",
        preferOnDevice: Boolean = false
    ) {
        stopListening()

        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            Log.w(TAG, "Cannot start SpeechRecognizer: RECORD_AUDIO permission not granted")
            onError(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS, "Microphone permission required", sessionId)
            return
        }

        activeSessionId = sessionId
        resultDispatchedForSession = 0L

        val wantsOnDevice = preferOnDevice && isOnDeviceRecognitionSupported()
        if (speechRecognizer == null || wantsOnDevice != usingOnDeviceRecognizer) {
            initRecognizer(wantsOnDevice)
        }

        val resolvedPrimary = when (languagePreference.trim()) {
            "bn-IN" -> "bn-IN"
            "hi-IN" -> "hi-IN"
            "en-US" -> "en-US"
            else -> "en-IN"
        }
        val extraLanguages = listOf("en-IN", "hi-IN", "bn-IN", "en-US")
            .filter { it != resolvedPrimary }
            .toTypedArray()

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, resolvedPrimary)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, resolvedPrimary)
            putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra("android.speech.extra.EXTRA_ADDITIONAL_LANGUAGES", extraLanguages)
        }

        try {
            speechRecognizer?.startListening(intent)
            _isListening.set(true)
            Log.d(TAG, "SpeechRecognizer started (lang=$resolvedPrimary, onDevice=$usingOnDeviceRecognizer, session=$sessionId)")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start listening for session $sessionId", e)
            _isListening.set(false)
            activeSessionId = 0L
            onError(-1, e.message ?: "Failed to start listening", sessionId)
        }
    }

    fun stopListening() {
        activeSessionId = 0L
        if (_isListening.getAndSet(false)) {
            try {
                speechRecognizer?.stopListening()
                speechRecognizer?.cancel()
            } catch (e: Exception) {
                Log.e(TAG, "Error stopping SpeechRecognizer", e)
            }
        }
    }

    fun cancel() {
        activeSessionId = 0L
        _isListening.set(false)
        try {
            speechRecognizer?.cancel()
        } catch (e: Exception) {
            Log.e(TAG, "Error cancelling SpeechRecognizer", e)
        }
    }

    fun destroy() {
        stopListening()
        try {
            speechRecognizer?.destroy()
        } catch (e: Exception) {
            Log.e(TAG, "Error destroying SpeechRecognizer", e)
        } finally {
            speechRecognizer = null
        }
    }
}
