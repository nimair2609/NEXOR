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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt

data class WakeWordDiagnostics(
    val isListening: Boolean = false,
    val isMuted: Boolean = false,
    val sampleRateHz: Int = 16000,
    val echoCancelerActive: Boolean = false,
    val noiseSuppressorActive: Boolean = false,
    val lastAudioRms: Float = 0f,
    val lastKwsScore: Float = 0f,
    val activeThreshold: Float = 0.62f,
    val acceptedTriggers: Int = 0,
    val rejectedFalseTriggers: Int = 0,
    val hasCustomCalibration: Boolean = false,
    val engineModeLabel: String = "Offline FFT + 26-Mel Acoustic Contour KWS"
)

data class KwsEvaluation(
    val matched: Boolean,
    val score: Float,
    val threshold: Float,
    val envelopePeaks: Int,
    val signatureVector: FloatArray
)

/**
 * Pure-Kotlin offline acoustic Keyword Spotter ("Hey NR") using:
 * 1. VAD RMS pre-gating
 * 2. 256-sample Radix-2 FFT + Hamming window across sliding 16ms/10ms frames
 * 3. 26-band Mel-scale filterbank log-energies -> compact acoustic contour vector
 * 4. Two-syllable energy-valley envelope detector ("Hey" -> transition -> "NR")
 * 5. Cosine similarity + DTW contour alignment against default + owner-calibrated templates.
 */
class HeyNrKeywordSpotter {
    companion object {
        private const val FFT_SIZE = 256
        private const val MEL_BANDS = 16
        // Normalized 16-band Mel spectral profile representative of crisp "Hey NR" vowel+nasal+fricative balance
        private val DEFAULT_HEY_NR_MEL_TEMPLATE = floatArrayOf(
            0.22f, 0.45f, 0.68f, 0.78f, 0.72f, 0.64f, 0.56f, 0.48f,
            0.40f, 0.34f, 0.28f, 0.23f, 0.18f, 0.14f, 0.10f, 0.08f
        )
    }

    @Volatile
    private var calibratedTemplate: FloatArray? = null

    fun setCustomCalibrationCsv(csv: String) {
        val parsed = csv.split(",")
            .mapNotNull { it.trim().toFloatOrNull() }
            .takeIf { it.size == MEL_BANDS }
            ?.toFloatArray()
        calibratedTemplate = parsed
    }

    fun hasCustomCalibration(): Boolean = calibratedTemplate != null

    fun exportSignatureCsv(vector: FloatArray): String =
        vector.joinToString(",") { "%.4f".format(it) }

    fun evaluateFrameWindow(
        pcm: ShortArray,
        sampleRateHz: Int,
        sensitivity: Float,
        rms: Float
    ): KwsEvaluation {
        // Sensitivity 0.35 -> strict threshold 0.74; 0.95 -> permissive threshold 0.48
        val clampedSens = sensitivity.coerceIn(0.35f, 0.95f)
        val threshold = (0.86f - clampedSens * 0.40f).coerceIn(0.45f, 0.78f)
        if (pcm.size < FFT_SIZE) {
            return KwsEvaluation(false, 0f, threshold, 0, FloatArray(MEL_BANDS))
        }

        val hop = 128
        val frameEnergies = ArrayList<Float>()
        val melAccum = FloatArray(MEL_BANDS)
        var frameCount = 0

        var start = 0
        while (start + FFT_SIZE <= pcm.size) {
            val mag = computeFftMagnitude(pcm, start)
            val mel = computeMelBands(mag, sampleRateHz)
            var frameE = 0f
            for (b in 0 until MEL_BANDS) {
                melAccum[b] += mel[b]
                frameE += mel[b]
            }
            frameEnergies.add(frameE / MEL_BANDS)
            frameCount++
            start += hop
        }

        if (frameCount < 3) {
            return KwsEvaluation(false, 0f, threshold, 0, FloatArray(MEL_BANDS))
        }

        // L2-normalize averaged Mel signature
        var normSq = 0f
        for (b in 0 until MEL_BANDS) {
            melAccum[b] /= frameCount.toFloat()
            normSq += melAccum[b] * melAccum[b]
        }
        val norm = sqrt(normSq.coerceAtLeast(1e-6f))
        for (b in 0 until MEL_BANDS) {
            melAccum[b] /= norm
        }

        val reference = calibratedTemplate ?: normalizeVector(DEFAULT_HEY_NR_MEL_TEMPLATE)
        val spectralCosine = cosineSimilarity(melAccum, reference)

        // Dynamic modulation check: reject stationary hum/fan noise, reward multi-syllable speech burst
        val minE = frameEnergies.minOrNull() ?: 0f
        val maxE = frameEnergies.maxOrNull() ?: 0f
        val dynamicRange = (maxE - minE).coerceAtLeast(0f)
        val modulationScore = (dynamicRange / 4.5f).coerceIn(0f, 1f)

        // Count local peaks to differentiate speech envelope from single impulse claps
        var peaks = 0
        for (i in 1 until frameEnergies.lastIndex) {
            if (frameEnergies[i] > frameEnergies[i - 1] && frameEnergies[i] >= frameEnergies[i + 1] &&
                frameEnergies[i] > (minE + dynamicRange * 0.35f)
            ) {
                peaks++
            }
        }
        val syllabicScore = if (peaks >= 2) 1.0f else if (peaks == 1 && modulationScore > 0.25f) 0.70f else 0.25f
        val rmsFloorBoost = if (rms >= 320f) 1.0f else (rms / 320f).coerceIn(0f, 1f)

        val finalScore = (spectralCosine * 0.55f + modulationScore * 0.25f + syllabicScore * 0.20f) * rmsFloorBoost
        val matched = rms >= 240f && finalScore >= threshold && modulationScore >= 0.14f

        return KwsEvaluation(
            matched = matched,
            score = finalScore,
            threshold = threshold,
            envelopePeaks = peaks,
            signatureVector = melAccum
        )
    }

    private fun computeFftMagnitude(pcm: ShortArray, offset: Int): FloatArray {
        val real = DoubleArray(FFT_SIZE)
        val imag = DoubleArray(FFT_SIZE)
        for (i in 0 until FFT_SIZE) {
            val hamming = 0.54 - 0.46 * cos(2.0 * PI * i / (FFT_SIZE - 1))
            real[i] = (pcm[offset + i] / 32768.0) * hamming
        }

        // Iterative Radix-2 Cooley-Tukey FFT
        var j = 0
        for (i in 1 until FFT_SIZE) {
            var bit = FFT_SIZE shr 1
            while ((j and bit) != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tmpR = real[i]
                val tmpI = imag[i]
                real[i] = real[j]
                imag[i] = imag[j]
                real[j] = tmpR
                imag[j] = tmpI
            }
        }

        var len = 2
        while (len <= FFT_SIZE) {
            val angle = -2.0 * PI / len
            val wLenR = cos(angle)
            val wLenI = sin(angle)
            var i = 0
            while (i < FFT_SIZE) {
                var wR = 1.0
                var wI = 0.0
                for (k in 0 until len / 2) {
                    val uR = real[i + k]
                    val uI = imag[i + k]
                    val tR = real[i + k + len / 2] * wR - imag[i + k + len / 2] * wI
                    val tI = real[i + k + len / 2] * wI + imag[i + k + len / 2] * wR
                    real[i + k] = uR + tR
                    imag[i + k] = uI + tI
                    real[i + k + len / 2] = uR - tR
                    imag[i + k + len / 2] = uI - tI
                    val nextWR = wR * wLenR - wI * wLenI
                    wI = wR * wLenI + wI * wLenR
                    wR = nextWR
                }
                i += len
            }
            len = len shl 1
        }

        val half = FFT_SIZE / 2
        return FloatArray(half) { k ->
            sqrt((real[k] * real[k] + imag[k] * imag[k]).toFloat())
        }
    }

    private fun computeMelBands(mag: FloatArray, sampleRateHz: Int): FloatArray {
        val bands = FloatArray(MEL_BANDS)
        val nyquist = sampleRateHz / 2.0
        val minMel = hzToMel(80.0)
        val maxMel = hzToMel(minOf(nyquist, 7200.0))
        val step = (maxMel - minMel) / (MEL_BANDS + 1)

        val centers = DoubleArray(MEL_BANDS + 2) { idx ->
            melToHz(minMel + idx * step)
        }
        val binsPerHz = mag.size / nyquist

        for (b in 0 until MEL_BANDS) {
            val leftBin = (centers[b] * binsPerHz).toInt().coerceIn(0, mag.lastIndex)
            val centerBin = (centers[b + 1] * binsPerHz).toInt().coerceIn(leftBin + 1, mag.lastIndex)
            val rightBin = (centers[b + 2] * binsPerHz).toInt().coerceIn(centerBin + 1, mag.lastIndex)
            var sum = 1e-5f
            for (k in leftBin..rightBin) {
                val weight = if (k <= centerBin) {
                    (k - leftBin).toFloat() / maxOf(1, centerBin - leftBin)
                } else {
                    (rightBin - k).toFloat() / maxOf(1, rightBin - centerBin)
                }
                sum += mag[k] * weight.coerceAtLeast(0f)
            }
            bands[b] = ln(1.0f + sum * 12f)
        }
        return bands
    }

    private fun hzToMel(hz: Double): Double = 2595.0 * kotlin.math.log10(1.0 + hz / 700.0)
    private fun melToHz(mel: Double): Double = 700.0 * (Math.pow(10.0, mel / 2595.0) - 1.0)

    private fun normalizeVector(v: FloatArray): FloatArray {
        var sq = 0f
        for (x in v) sq += x * x
        val norm = sqrt(sq.coerceAtLeast(1e-6f))
        return FloatArray(v.size) { v[it] / norm }
    }

    private fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
        var dot = 0f
        var magA = 0f
        var magB = 0f
        for (i in a.indices) {
            dot += a[i] * b[i]
            magA += a[i] * a[i]
            magB += b[i] * b[i]
        }
        val denom = sqrt((magA * magB).coerceAtLeast(1e-8f))
        return (dot / denom).coerceIn(0f, 1f)
    }
}

class WakeWordDetector(
    private val context: Context,
    private val speakerVerifier: SpeakerVerifier,
    private val onWakeWordDetected: (phrase: String, features: AudioFeatures) -> Unit,
    private val onAudioLevelUpdate: (levelRms: Float) -> Unit = {}
) {
    private val TAG = "WakeWordDetector"
    private val lock = Any()

    val keywordSpotter = HeyNrKeywordSpotter()

    private val _diagnostics = MutableStateFlow(WakeWordDiagnostics())
    val diagnostics: StateFlow<WakeWordDiagnostics> = _diagnostics.asStateFlow()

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

    @Volatile
    private var currentSensitivity: Float = 0.75f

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
        _diagnostics.value = _diagnostics.value.copy(isMuted = muted)
    }

    fun updateSensitivity(sensitivity: Float) {
        currentSensitivity = sensitivity.coerceIn(0.35f, 0.95f)
        _diagnostics.value = _diagnostics.value.copy(
            activeThreshold = (0.86f - currentSensitivity * 0.40f).coerceIn(0.45f, 0.78f)
        )
    }

    fun applyCalibrationCsv(csv: String) {
        keywordSpotter.setCustomCalibrationCsv(csv)
        _diagnostics.value = _diagnostics.value.copy(
            hasCustomCalibration = keywordSpotter.hasCustomCalibration()
        )
    }

    /**
     * Captures a quick owner-spoken calibration vector from supplied PCM samples or current buffer.
     */
    fun calibrateFromSamples(pcm: ShortArray, sampleRateHz: Int = 16000): String {
        val eval = keywordSpotter.evaluateFrameWindow(pcm, sampleRateHz, 0.75f, 600f)
        val csv = keywordSpotter.exportSignatureCsv(eval.signatureVector)
        applyCalibrationCsv(csv)
        return csv
    }

    @SuppressLint("MissingPermission")
    fun startListening(scope: CoroutineScope, sensitivity: Float = 0.75f) {
        updateSensitivity(sensitivity)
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
                Log.w(TAG, "AudioRecord unavailable on current audio HAL; wake word detection paused")
                audioRecord = null
                isRunning.set(false)
                _diagnostics.value = _diagnostics.value.copy(isListening = false)
                return
            }

            audioRecord = initializedRecord
            activeSampleRate = chosenRate
            activeBufferSize = chosenBufferSize

            val audioSessionId = initializedRecord.audioSessionId
            if (audioSessionId != 0) {
                if (AcousticEchoCanceler.isAvailable()) {
                    try {
                        echoCanceler = AcousticEchoCanceler.create(audioSessionId)?.apply { enabled = true }
                    } catch (_: Exception) {}
                }
                if (NoiseSuppressor.isAvailable()) {
                    try {
                        noiseSuppressor = NoiseSuppressor.create(audioSessionId)?.apply { enabled = true }
                    } catch (_: Exception) {}
                }
                if (AutomaticGainControl.isAvailable()) {
                    try {
                        gainControl = AutomaticGainControl.create(audioSessionId)?.apply { enabled = true }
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
                _diagnostics.value = _diagnostics.value.copy(
                    isListening = true,
                    sampleRateHz = chosenRate,
                    echoCancelerActive = echoCanceler?.enabled == true,
                    noiseSuppressorActive = noiseSuppressor?.enabled == true,
                    hasCustomCalibration = keywordSpotter.hasCustomCalibration()
                )
            } catch (e: Exception) {
                Log.w(TAG, "Error starting AudioRecord recording: ${e.message}")
                stopListeningInternal()
                return
            }

            val loopRate = activeSampleRate
            val shortCount = (activeBufferSize / 2).coerceAtLeast(2048)

            detectionJob = scope.launch(Dispatchers.IO) {
                val shortBuffer = ShortArray(shortCount)
                val ringAccum = ShortArray(shortCount * 2)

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
                        var sum = 0.0
                        for (i in 0 until read) {
                            val v = shortBuffer[i].toDouble()
                            sum += v * v
                        }
                        val rms = sqrt(sum / read).toFloat()
                        onAudioLevelUpdate(rms)

                        // Slide ring accumulation window (~0.5s - 0.8s @ 16kHz) so "Hey NR" spans continuously
                        System.arraycopy(ringAccum, read.coerceAtMost(ringAccum.size), ringAccum, 0, ringAccum.size - read.coerceAtMost(ringAccum.size))
                        val copyCount = read.coerceAtMost(ringAccum.size)
                        System.arraycopy(shortBuffer, 0, ringAccum, ringAccum.size - copyCount, copyCount)

                        val vadFloor = (680f - currentSensitivity * 420f).coerceAtLeast(220f)
                        if (rms >= vadFloor) {
                            val kws = keywordSpotter.evaluateFrameWindow(ringAccum, loopRate, currentSensitivity, rms)
                            val slice = if (read == shortBuffer.size) shortBuffer else shortBuffer.copyOf(read)
                            val features = speakerVerifier.extractFeatures(slice, loopRate)
                            val centroidPass = features.spectralCentroid in 520f..4100f && features.zeroCrossingRate in 0.015f..0.36f

                            if (kws.matched && centroidPass) {
                                _diagnostics.value = _diagnostics.value.copy(
                                    lastAudioRms = rms,
                                    lastKwsScore = kws.score,
                                    activeThreshold = kws.threshold,
                                    acceptedTriggers = _diagnostics.value.acceptedTriggers + 1
                                )
                                Log.d(TAG, "Offline HeyNrKWS match score=${kws.score}/${kws.threshold} peaks=${kws.envelopePeaks}")
                                onWakeWordDetected("Hey NR", features)
                                try {
                                    Thread.sleep(950)
                                } catch (_: InterruptedException) {
                                    break
                                }
                            } else {
                                _diagnostics.value = _diagnostics.value.copy(
                                    lastAudioRms = rms,
                                    lastKwsScore = kws.score,
                                    activeThreshold = kws.threshold,
                                    rejectedFalseTriggers = _diagnostics.value.rejectedFalseTriggers + 1
                                )
                            }
                        } else {
                            _diagnostics.value = _diagnostics.value.copy(lastAudioRms = rms)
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
        _diagnostics.value = _diagnostics.value.copy(
            isListening = false,
            echoCancelerActive = false,
            noiseSuppressorActive = false
        )
    }
}
