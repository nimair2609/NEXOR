package com.example.engine.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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

    @Volatile
    private var latestPartialText: String = ""

    @Volatile
    private var currentLanguagePref: String = "en-IN"

    @Volatile
    private var currentPreferOnDevice: Boolean = false

    @Volatile
    private var retriedTransientErrorForSession: Boolean = false

    private var usingOnDeviceRecognizer = false
    private var readyWatchdogJob: Job? = null
    private var sessionWatchdogJob: Job? = null

    @Volatile
    var lastSttLatencyMs: Long = 0L
        private set

    @Volatile
    private var speechStartMs: Long = 0L

    @Volatile
    private var speechEndMs: Long = 0L

    private fun recordSttLatency() {
        val now = System.currentTimeMillis()
        val ref = when {
            speechEndMs > 0L -> speechEndMs
            speechStartMs > 0L -> speechStartMs
            else -> now
        }
        lastSttLatencyMs = (now - ref).coerceAtLeast(1L)
    }

    private val audioManager: AudioManager? =
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var focusRequest: AudioFocusRequest? = null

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

    private fun requestMicAudioFocus() {
        val am = audioManager ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANT)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setWillPauseWhenDucked(true)
                    .build()
                focusRequest = req
                am.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            }
        } catch (e: Exception) {
            Log.w(TAG, "AudioFocus request warning: ${e.message}")
        }
    }

    private fun abandonMicAudioFocus() {
        val am = audioManager ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                focusRequest?.let { am.abandonAudioFocusRequest(it) }
                focusRequest = null
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(null)
            }
        } catch (_: Exception) {
        }
    }

    private fun startWatchdogs(sessionId: Long) {
        readyWatchdogJob?.cancel()
        sessionWatchdogJob?.cancel()

        readyWatchdogJob = scope.launch(Dispatchers.Main) {
            delay(3800L)
            if (activeSessionId == sessionId && resultDispatchedForSession != sessionId) {
                Log.w(TAG, "SpeechRecognizer ready timeout for session $sessionId")
                handleInternalTimeout(sessionId, "Microphone engine did not become ready in time")
            }
        }

        sessionWatchdogJob = scope.launch(Dispatchers.Main) {
            delay(15_000L)
            if (activeSessionId == sessionId && resultDispatchedForSession != sessionId) {
                Log.w(TAG, "SpeechRecognizer session watchdog elapsed for session $sessionId")
                val recoveredPartial = latestPartialText.trim()
                if (recoveredPartial.isNotBlank()) {
                    _isListening.set(false)
                    resultDispatchedForSession = sessionId
                    activeSessionId = 0L
                    abandonMicAudioFocus()
                    try {
                        speechRecognizer?.stopListening()
                    } catch (_: Exception) {
                    }
                    recordSttLatency()
                    onFinalResult(recoveredPartial, sessionId)
                } else {
                    handleInternalTimeout(sessionId, "Voice input timed out waiting for speech")
                }
            }
        }
    }

    private fun cancelWatchdogs() {
        readyWatchdogJob?.cancel()
        readyWatchdogJob = null
        sessionWatchdogJob?.cancel()
        sessionWatchdogJob = null
    }

    private fun handleInternalTimeout(sessionId: Long, message: String) {
        if (activeSessionId != sessionId) return
        _isListening.set(false)
        activeSessionId = 0L
        cancelWatchdogs()
        abandonMicAudioFocus()
        try {
            speechRecognizer?.cancel()
        } catch (_: Exception) {
        }
        onError(SpeechRecognizer.ERROR_SPEECH_TIMEOUT, message, sessionId)
    }

    private fun createListener(): RecognitionListener {
        return object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                val current = activeSessionId
                if (current == 0L) return
                readyWatchdogJob?.cancel()
                _isListening.set(true)
                scope.launch(Dispatchers.Main) { onReadyForSpeech(current) }
            }

            override fun onBeginningOfSpeech() {
                readyWatchdogJob?.cancel()
                speechStartMs = System.currentTimeMillis()
                speechEndMs = 0L
                _isListening.set(true)
            }

            override fun onRmsChanged(rmsdB: Float) {
                if (activeSessionId == 0L) return
                scope.launch(Dispatchers.Main) { onRmsChanged(rmsdB) }
            }

            override fun onBufferReceived(buffer: ByteArray?) {}

            override fun onEndOfSpeech() {
                speechEndMs = System.currentTimeMillis()
                _isListening.set(false)
            }

            override fun onError(error: Int) {
                val current = activeSessionId
                _isListening.set(false)
                cancelWatchdogs()
                if (current == 0L) {
                    abandonMicAudioFocus()
                    Log.d(TAG, "Ignoring recognition error $error for stale/inactive session")
                    return
                }

                // Recover from transient HAL / busy errors once by resetting recognizer + short backoff
                val isTransientBusyOrAudio =
                    error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY ||
                        error == SpeechRecognizer.ERROR_AUDIO
                if (isTransientBusyOrAudio && !retriedTransientErrorForSession) {
                    retriedTransientErrorForSession = true
                    Log.w(TAG, "Transient SpeechRecognizer error ($error) on session $current; retrying once cleanly")
                    scope.launch(Dispatchers.Main) {
                        try {
                            speechRecognizer?.cancel()
                            initRecognizer(preferOnDevice = currentPreferOnDevice)
                            delay(220L)
                            if (activeSessionId == current) {
                                startRecognizerInternal(
                                    sessionId = current,
                                    languagePreference = currentLanguagePref,
                                    preferOnDevice = currentPreferOnDevice
                                )
                            }
                        } catch (e: Exception) {
                            Log.e(TAG, "Retry failed on session $current: ${e.message}")
                            activeSessionId = 0L
                            abandonMicAudioFocus()
                            onError(error, "Recognition retry failed", current)
                        }
                    }
                    return
                }

                // If Android emitted NO_MATCH/TIMEOUT while partial text was already captured, preserve it
                val partialFallback = latestPartialText.trim()
                if ((error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) &&
                    partialFallback.length >= 2 &&
                    resultDispatchedForSession != current
                ) {
                    resultDispatchedForSession = current
                    activeSessionId = 0L
                    abandonMicAudioFocus()
                    recordSttLatency()
                    scope.launch(Dispatchers.Main) {
                        onFinalResult(partialFallback, current)
                    }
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
                abandonMicAudioFocus()
                scope.launch(Dispatchers.Main) { onError(error, msg, current) }
            }

            override fun onResults(results: Bundle?) {
                val current = activeSessionId
                _isListening.set(false)
                cancelWatchdogs()
                abandonMicAudioFocus()
                if (current == 0L || resultDispatchedForSession == current) {
                    Log.d(TAG, "Ignoring results for stale or already dispatched session $current")
                    return
                }

                resultDispatchedForSession = current
                activeSessionId = 0L
                recordSttLatency()

                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val recognizedText = matches?.firstOrNull()?.takeIf { it.isNotBlank() }
                    ?: latestPartialText.trim()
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
                    latestPartialText = partial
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
        latestPartialText = ""
        currentLanguagePref = languagePreference
        currentPreferOnDevice = preferOnDevice
        retriedTransientErrorForSession = false
        speechStartMs = System.currentTimeMillis()
        speechEndMs = 0L

        requestMicAudioFocus()
        startRecognizerInternal(sessionId, languagePreference, preferOnDevice)
    }

    private fun startRecognizerInternal(
        sessionId: Long,
        languagePreference: String,
        preferOnDevice: Boolean
    ) {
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
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1800L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1400L)
            putExtra("android.speech.extra.EXTRA_ADDITIONAL_LANGUAGES", extraLanguages)
        }

        try {
            speechRecognizer?.startListening(intent)
            _isListening.set(true)
            startWatchdogs(sessionId)
            Log.d(TAG, "SpeechRecognizer started (lang=$resolvedPrimary, onDevice=$usingOnDeviceRecognizer, session=$sessionId)")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start listening for session $sessionId", e)
            _isListening.set(false)
            activeSessionId = 0L
            cancelWatchdogs()
            abandonMicAudioFocus()
            onError(-1, e.message ?: "Failed to start listening", sessionId)
        }
    }

    fun stopListening() {
        activeSessionId = 0L
        cancelWatchdogs()
        abandonMicAudioFocus()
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
        cancelWatchdogs()
        abandonMicAudioFocus()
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
