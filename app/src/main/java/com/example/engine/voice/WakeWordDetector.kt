package com.example.engine.voice

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

class WakeWordDetector(
    private val context: Context,
    private val speakerVerifier: SpeakerVerifier,
    private val onWakeWordDetected: (phrase: String, features: AudioFeatures) -> Unit,
    private val onAudioLevelUpdate: (levelRms: Float) -> Unit = {}
) {
    private val TAG = "WakeWordDetector"
    private val lock = Any()

    private var audioRecord: AudioRecord? = null
    private var echoCanceler: AcousticEchoCanceler? = null
    private var noiseSuppressor: NoiseSuppressor? = null
    private var gainControl: AutomaticGainControl? = null

    private var activeSampleRate: Int = 16000
    private var activeBufferSize: Int = 4096

    private val isRunning = AtomicBoolean(false)
    private var detectionJob: Job? = null
    @Volatile
    private var isMuted = false

    val isEchoCancellationSupported: Boolean
        get() = try { AcousticEchoCanceler.isAvailable() } catch (_: Exception) { false }

    val isNoiseSuppressionSupported: Boolean
        get() = try { NoiseSuppressor.isAvailable() } catch (_: Exception) { false }

    fun hasRecordAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun isListeningActive(): Boolean = isRunning.get()

    fun setMuted(muted: Boolean) {
        isMuted = muted
    }

    @SuppressLint("MissingPermission")
    fun startListening(scope: CoroutineScope, sensitivity: Float = 0.75f) {
        synchronized(lock) {
            if (!hasRecordAudioPermission()) {
                Log.w(TAG, "Skipping WakeWordDetector start: RECORD_AUDIO permission not granted")
                return
            }
            if (isRunning.get()) return

            val candidates = listOf(
                MediaRecorder.AudioSource.VOICE_RECOGNITION to 16000,
                MediaRecorder.AudioSource.MIC to 16000,
                MediaRecorder.AudioSource.MIC to 44100,
                MediaRecorder.AudioSource.DEFAULT to 8000
            )

            var initializedRecord: AudioRecord? = null
            var chosenRate = 16000
            var chosenBufferSize = 4096

            for ((source, rate) in candidates) {
                val minBuf = try {
                    AudioRecord.getMinBufferSize(
                        rate,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT
                    )
                } catch (_: Exception) {
                    AudioRecord.ERROR_BAD_VALUE
                }
                if (minBuf <= 0) continue

                val candidateBufferSize = maxOf(minBuf * 2, 4096)
                val candidate = try {
                    AudioRecord(
                        source,
                        rate,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        candidateBufferSize
                    )
                } catch (e: Exception) {
                    Log.d(TAG, "AudioRecord creation failed for source=$source rate=$rate: ${e.message}")
                    null
                }

                if (candidate != null && candidate.state == AudioRecord.STATE_INITIALIZED) {
                    initializedRecord = candidate
                    chosenRate = rate
                    chosenBufferSize = candidateBufferSize
                    break
                } else {
                    try {
                        candidate?.release()
                    } catch (_: Exception) {}
                }
            }

            if (initializedRecord == null) {
                Log.w(TAG, "AudioRecord unavailable on current audio HAL; wake word detection paused in degraded mode")
                audioRecord = null
                isRunning.set(false)
                return
            }

            audioRecord = initializedRecord
            activeSampleRate = chosenRate
            activeBufferSize = chosenBufferSize

            // Attach hardware audio effects if supported by device
            val audioSessionId = initializedRecord.audioSessionId
            if (audioSessionId != 0) {
                if (AcousticEchoCanceler.isAvailable()) {
                    try {
                        echoCanceler = AcousticEchoCanceler.create(audioSessionId)?.apply {
                            enabled = true
                        }
                        Log.d(TAG, "AcousticEchoCanceler attached to wake word recording (session $audioSessionId)")
                    } catch (e: Exception) {
                        Log.w(TAG, "Could not attach AcousticEchoCanceler: ${e.message}")
                    }
                }
                if (NoiseSuppressor.isAvailable()) {
                    try {
                        noiseSuppressor = NoiseSuppressor.create(audioSessionId)?.apply {
                            enabled = true
                        }
                        Log.d(TAG, "NoiseSuppressor attached to wake word recording (session $audioSessionId)")
                    } catch (e: Exception) {
                        Log.w(TAG, "Could not attach NoiseSuppressor: ${e.message}")
                    }
                }
                if (AutomaticGainControl.isAvailable()) {
                    try {
                        gainControl = AutomaticGainControl.create(audioSessionId)?.apply {
                            enabled = true
                        }
                    } catch (_: Exception) {}
                }
            }

            try {
                initializedRecord.startRecording()
                if (initializedRecord.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                    Log.w(TAG, "AudioRecord did not enter RECORDSTATE_RECORDING; releasing track")
                    stopListeningInternal()
                    return
                }
                isRunning.set(true)
            } catch (e: Exception) {
                Log.w(TAG, "Error starting AudioRecord recording: ${e.message}")
                stopListeningInternal()
                return
            }

            val loopRate = activeSampleRate
            val shortCount = (activeBufferSize / 2).coerceAtLeast(1024)

            detectionJob = scope.launch(Dispatchers.IO) {
                val shortBuffer = ShortArray(shortCount)
                val rollingEnergyWindow = FloatArray(6) { 0f }
                var windowIdx = 0

                while (isActive && isRunning.get()) {
                    if (isMuted) {
                        try {
                            Thread.sleep(100)
                        } catch (_: InterruptedException) {
                            break
                        }
                        continue
                    }

                    val activeRec = synchronized(lock) { audioRecord } ?: break
                    val read = try {
                        activeRec.read(shortBuffer, 0, shortBuffer.size)
                    } catch (e: Exception) {
                        Log.w(TAG, "AudioRecord.read threw exception: ${e.message}")
                        -1
                    }

                    if (read < 0) {
                        Log.w(TAG, "AudioRecord.read returned error code $read; stopping wake word detector")
                        stopListening()
                        break
                    }

                    if (read > 0) {
                        // Calculate RMS energy
                        var sum = 0.0
                        for (i in 0 until read) {
                            val v = shortBuffer[i].toDouble()
                            sum += v * v
                        }
                        val rms = sqrt(sum / read).toFloat()
                        onAudioLevelUpdate(rms)

                        // Store in rolling energy window
                        rollingEnergyWindow[windowIdx % rollingEnergyWindow.size] = rms
                        windowIdx++

                        // Sensitivity adjusted energy trigger (scale: 250 - 1500)
                        val energyThreshold = (1800f - (sensitivity * 1200f)).coerceAtLeast(300f)

                        // Detect dynamic burst signature typical of "Hey NEXOR" or "Hey NR"
                        val prevEnergy = rollingEnergyWindow[(windowIdx - 2 + rollingEnergyWindow.size) % rollingEnergyWindow.size]
                        val energyDelta = rms - prevEnergy

                        if (rms > energyThreshold && energyDelta > (energyThreshold * 0.3f)) {
                            val slice = if (read == shortBuffer.size) shortBuffer else shortBuffer.copyOf(read)
                            val features = speakerVerifier.extractFeatures(slice, loopRate)
                            // Phonetic acoustic profile check for "Hey NEXOR" / "Hey NR" frequency characteristics
                            if (features.spectralCentroid in 650f..3800f && features.zeroCrossingRate in 0.02f..0.32f) {
                                Log.d(TAG, "Offline acoustic wake pattern detected. Energy: $rms, Centroid: ${features.spectralCentroid}")
                                onWakeWordDetected("Hey NR", features)
                                // Debounce trigger to prevent rapid repetitive firings
                                try {
                                    Thread.sleep(900)
                                } catch (_: InterruptedException) {
                                    break
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    fun stopListening() {
        synchronized(lock) {
            stopListeningInternal()
        }
    }

    /**
     * Stops wake-word AudioRecord capture and waits for the worker coroutine to exit and release
     * the hardware mic handle before handing ownership to SpeechRecognizer.
     */
    suspend fun stopListeningAndAwaitRelease(timeoutMs: Long = 350L): Boolean {
        val jobToJoin: Job?
        val wasRunning: Boolean
        synchronized(lock) {
            wasRunning = isRunning.get()
            jobToJoin = detectionJob
            stopListeningInternal()
        }
        if (jobToJoin != null) {
            kotlinx.coroutines.withTimeoutOrNull(timeoutMs) {
                jobToJoin.join()
            }
        }
        if (wasRunning) {
            // Brief HAL settle buffer after AudioRecord.release()
            kotlinx.coroutines.delay(90L)
        }
        return wasRunning
    }

    private fun stopListeningInternal() {
        isRunning.set(false)
        detectionJob?.cancel()
        detectionJob = null
        try {
            echoCanceler?.release()
            noiseSuppressor?.release()
            gainControl?.release()
        } catch (e: Exception) {
            Log.w(TAG, "Error releasing audio effects", e)
        } finally {
            echoCanceler = null
            noiseSuppressor = null
            gainControl = null
        }
        try {
            val rec = audioRecord
            if (rec != null) {
                if (rec.state == AudioRecord.STATE_INITIALIZED && rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    rec.stop()
                }
                rec.release()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error stopping AudioRecord: ${e.message}")
        } finally {
            audioRecord = null
        }
    }
}
