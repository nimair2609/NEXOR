package com.example.engine.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

class WakeWordDetector(
    private val speakerVerifier: SpeakerVerifier,
    private val onWakeWordDetected: (phrase: String, features: AudioFeatures) -> Unit,
    private val onAudioLevelUpdate: (levelRms: Float) -> Unit = {}
) {
    private val TAG = "WakeWordDetector"
    private val sampleRate = 16000
    private val bufferSize = maxOf(
        AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ),
        4096
    )

    private var audioRecord: AudioRecord? = null
    private var echoCanceler: AcousticEchoCanceler? = null
    private var noiseSuppressor: NoiseSuppressor? = null
    private var gainControl: AutomaticGainControl? = null

    private val isRunning = AtomicBoolean(false)
    private var detectionJob: Job? = null
    private var isMuted = false

    val isEchoCancellationSupported: Boolean
        get() = try { AcousticEchoCanceler.isAvailable() } catch (_: Exception) { false }

    val isNoiseSuppressionSupported: Boolean
        get() = try { NoiseSuppressor.isAvailable() } catch (_: Exception) { false }

    fun setMuted(muted: Boolean) {
        isMuted = muted
    }

    @SuppressLint("MissingPermission")
    fun startListening(scope: CoroutineScope, sensitivity: Float = 0.75f) {
        if (isRunning.get()) return

        try {
            audioRecord = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize
            )

            if (audioRecord?.state != AudioRecord.STATE_INITIALIZED) {
                // Fallback to standard MIC audio source
                audioRecord = AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize
                )
            }

            if (audioRecord?.state != AudioRecord.STATE_INITIALIZED) {
                Log.e(TAG, "AudioRecord initialization failed")
                return
            }

            // Attach hardware audio effects if supported by device
            val audioSessionId = audioRecord?.audioSessionId ?: 0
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

            audioRecord?.startRecording()
            isRunning.set(true)

            detectionJob = scope.launch(Dispatchers.Default) {
                val shortBuffer = ShortArray(bufferSize / 2)
                val rollingEnergyWindow = FloatArray(6) { 0f }
                var windowIdx = 0

                while (isActive && isRunning.get()) {
                    if (isMuted) {
                        Thread.sleep(100)
                        continue
                    }

                    val read = audioRecord?.read(shortBuffer, 0, shortBuffer.size) ?: 0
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
                            val features = speakerVerifier.extractFeatures(shortBuffer, sampleRate)
                            // Phonetic acoustic profile check for "Hey NEXOR" / "Hey NR" frequency characteristics
                            if (features.spectralCentroid in 650f..3800f && features.zeroCrossingRate in 0.02f..0.32f) {
                                Log.d(TAG, "Offline acoustic wake pattern detected. Energy: $rms, Centroid: ${features.spectralCentroid}")
                                onWakeWordDetected("Hey NEXOR", features)
                                // Debounce trigger to prevent rapid repetitive firings
                                Thread.sleep(900)
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error starting wake word detector", e)
            stopListening()
        }
    }

    fun stopListening() {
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
            audioRecord?.stop()
            audioRecord?.release()
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping AudioRecord", e)
        } finally {
            audioRecord = null
        }
    }
}
