package com.example.engine.voice

import com.example.data.local.entity.VoiceProfileEntity
import kotlin.math.abs
import kotlin.math.sqrt

data class AudioFeatures(
    val rmsEnergy: Float,
    val zeroCrossingRate: Float,
    val estimatedPitchHz: Float,
    val spectralCentroid: Float
)

data class VerificationResult(
    val isVerified: Boolean,
    val confidence: Float,
    val reason: String
)

class SpeakerVerifier {

    /**
     * Extracts acoustic features from a 16-bit PCM audio buffer.
     * Sample rate is typically 16000 Hz.
     */
    fun extractFeatures(audioBuffer: ShortArray, sampleRate: Int = 16000): AudioFeatures {
        if (audioBuffer.isEmpty()) {
            return AudioFeatures(0f, 0f, 0f, 0f)
        }

        // 1. RMS Energy
        var sumSquares = 0.0
        var zeroCrossings = 0
        for (i in audioBuffer.indices) {
            val sample = audioBuffer[i].toDouble()
            sumSquares += sample * sample
            if (i > 0 && ((audioBuffer[i] >= 0 && audioBuffer[i - 1] < 0) || (audioBuffer[i] < 0 && audioBuffer[i - 1] >= 0))) {
                zeroCrossings++
            }
        }
        val rms = sqrt(sumSquares / audioBuffer.size).toFloat()
        val zcr = zeroCrossings.toFloat() / audioBuffer.size

        // 2. Pitch estimation via Autocorrelation (lag range 50Hz - 400Hz)
        val minLag = sampleRate / 400 // 40 samples at 16kHz
        val maxLag = sampleRate / 50  // 320 samples at 16kHz
        var bestCorrelation = 0.0
        var bestLag = 0

        val maxCheck = minOf(audioBuffer.size - maxLag, 2048)
        if (maxCheck > 0) {
            for (lag in minLag..maxLag) {
                var correlation = 0.0
                for (i in 0 until maxCheck step 2) {
                    correlation += audioBuffer[i].toDouble() * audioBuffer[i + lag].toDouble()
                }
                if (correlation > bestCorrelation) {
                    bestCorrelation = correlation
                    bestLag = lag
                }
            }
        }
        val pitchHz = if (bestLag > 0) sampleRate.toFloat() / bestLag else 130f

        // 3. Spectral Centroid approximation using absolute differential slopes
        var weightedSum = 0.0
        var totalMagnitude = 0.0
        for (i in 1 until audioBuffer.size) {
            val freqApprox = i.toFloat() * (sampleRate / 2f) / audioBuffer.size
            val magnitude = abs(audioBuffer[i].toDouble())
            weightedSum += freqApprox * magnitude
            totalMagnitude += magnitude
        }
        val centroid = if (totalMagnitude > 0.0) (weightedSum / totalMagnitude).toFloat() else 1500f

        return AudioFeatures(
            rmsEnergy = rms,
            zeroCrossingRate = zcr,
            estimatedPitchHz = pitchHz,
            spectralCentroid = centroid
        )
    }

    /**
     * Verifies extracted audio features against the enrolled owner's baseline profile.
     */
    fun verifySpeaker(
        features: AudioFeatures,
        baseline: VoiceProfileEntity?,
        strictness: Float = 0.70f
    ): VerificationResult {
        if (baseline == null || !baseline.isEnrolled) {
            return VerificationResult(
                isVerified = true, // Pass through if owner hasn't enrolled yet
                confidence = 1.0f,
                reason = "Voice profile not yet enrolled. Passthrough active."
            )
        }

        // Calculate normalized similarity scores across pitch and spectral centroid
        val pitchDiffRatio = abs(features.estimatedPitchHz - baseline.pitchBaselineHz) / (baseline.pitchBaselineHz.coerceAtLeast(80f))
        val centroidDiffRatio = abs(features.spectralCentroid - baseline.spectralCentroidBaseline) / (baseline.spectralCentroidBaseline.coerceAtLeast(500f))

        val pitchScore = (1.0f - (pitchDiffRatio * 1.5f)).coerceIn(0f, 1f)
        val centroidScore = (1.0f - (centroidDiffRatio * 1.2f)).coerceIn(0f, 1f)

        // Combined biometric confidence score
        val confidence = (pitchScore * 0.55f + centroidScore * 0.45f)
        val passed = confidence >= (1.0f - strictness * 0.6f)

        return VerificationResult(
            isVerified = passed,
            confidence = confidence,
            reason = if (passed) "Owner voice verified (${(confidence * 100).toInt()}%)"
                     else "Unauthorized voice detected (${(confidence * 100).toInt()}% match)"
        )
    }
}
