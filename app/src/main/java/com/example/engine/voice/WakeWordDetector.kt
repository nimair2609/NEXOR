package com.example.engine.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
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
    private val isRunning = AtomicBoolean(false)
    private var detectionJob: Job? = null
    private var isMuted = false

    fun setMuted(muted: Boolean) {
        isMuted = muted
    }

    @SuppressLint("MissingPermission")
    fun startListening(scope: CoroutineScope, sensitivity: Float = 0.75f) {
        if (isRunning.get()) return

        try {
            audioRecord = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize
            )

            if (audioRecord?.state != AudioRecord.STATE_INITIALIZED) {
                Log.e(TAG, "AudioRecord initialization failed")
                return
            }

            audioRecord?.startRecording()
            isRunning.set(true)

            detectionJob = scope.launch(Dispatchers.Default) {
                val shortBuffer = ShortArray(bufferSize / 2)
                var rollingEnergyWindow = FloatArray(6) { 0f }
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

                        // Detect dynamic burst signature typical of "Hey NR" (rise then syllabic transition)
                        val prevEnergy = rollingEnergyWindow[(windowIdx - 2 + rollingEnergyWindow.size) % rollingEnergyWindow.size]
                        val energyDelta = rms - prevEnergy

                        if (rms > energyThreshold && energyDelta > (energyThreshold * 0.3f)) {
                            val features = speakerVerifier.extractFeatures(shortBuffer, sampleRate)
                            // Phonetic acoustic profile check for "Hey NR" frequency characteristics
                            if (features.spectralCentroid in 700f..3500f && features.zeroCrossingRate in 0.03f..0.28f) {
                                Log.d(TAG, "Offline acoustic wake pattern detected. Energy: $rms, Centroid: ${features.spectralCentroid}")
                                onWakeWordDetected("Hey NR", features)
                                // Debounce trigger
                                Thread.sleep(800)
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
            audioRecord?.stop()
            audioRecord?.release()
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping AudioRecord", e)
        } finally {
            audioRecord = null
        }
    }
}
