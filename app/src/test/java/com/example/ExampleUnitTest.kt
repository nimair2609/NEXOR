package com.example

import com.example.data.local.entity.VoiceProfileEntity
import com.example.engine.voice.AudioFeatures
import com.example.engine.voice.SpeakerVerifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun testSpeakerVerifier_PassthroughWhenNotEnrolled() {
        val verifier = SpeakerVerifier()
        val dummyFeatures = AudioFeatures(rmsEnergy = 500f, zeroCrossingRate = 0.1f, estimatedPitchHz = 140f, spectralCentroid = 1500f)

        val result = verifier.verifySpeaker(dummyFeatures, baseline = null)
        assertTrue("Should verify when baseline profile is not yet enrolled", result.isVerified)
        assertEquals(1.0f, result.confidence, 0.01f)
    }

    @Test
    fun testSpeakerVerifier_MatchesOwnerWithinTolerance() {
        val verifier = SpeakerVerifier()
        val baseline = VoiceProfileEntity(
            profileId = 1,
            ownerName = "Registered Owner",
            sampleCount = 3,
            pitchBaselineHz = 135f,
            spectralCentroidBaseline = 1500f,
            isEnrolled = true
        )

        // Close acoustic features
        val closeFeatures = AudioFeatures(
            rmsEnergy = 600f,
            zeroCrossingRate = 0.12f,
            estimatedPitchHz = 138f,
            spectralCentroid = 1520f
        )

        val result = verifier.verifySpeaker(closeFeatures, baseline, strictness = 0.70f)
        assertTrue("Should verify matching owner voice", result.isVerified)
        assertTrue("Confidence should be high (> 0.7)", result.confidence > 0.7f)
    }

    @Test
    fun testSpeakerVerifier_RejectsImposterVoice() {
        val verifier = SpeakerVerifier()
        val baseline = VoiceProfileEntity(
            profileId = 1,
            ownerName = "Registered Owner",
            sampleCount = 3,
            pitchBaselineHz = 120f,
            spectralCentroidBaseline = 1200f,
            isEnrolled = true
        )

        // Drastically different pitch and frequency signature
        val imposterFeatures = AudioFeatures(
            rmsEnergy = 700f,
            zeroCrossingRate = 0.35f,
            estimatedPitchHz = 280f,
            spectralCentroid = 3200f
        )

        val result = verifier.verifySpeaker(imposterFeatures, baseline, strictness = 0.85f)
        assertFalse("Should reject imposter voice", result.isVerified)
    }

    @Test
    fun testEngineConfig_WithCpuBackendAndCacheDir() {
        val config = com.google.ai.edge.litertlm.EngineConfig(
            modelPath = "/data/user/0/com.aistudio.nexor.nrgp/files/models/gemma3-1b-it-int4.litertlm",
            backend = com.google.ai.edge.litertlm.Backend.CPU(),
            maxNumTokens = 1024,
            cacheDir = "/data/user/0/com.aistudio.nexor.nrgp/cache/litertlm"
        )
        assertEquals("/data/user/0/com.aistudio.nexor.nrgp/files/models/gemma3-1b-it-int4.litertlm", config.modelPath)
        assertEquals("/data/user/0/com.aistudio.nexor.nrgp/cache/litertlm", config.cacheDir)
        assertEquals(1024, config.maxNumTokens)
        assertTrue(config.backend is com.google.ai.edge.litertlm.Backend.CPU)
    }

    @Test
    fun testMathEngine_CalculatesAccurately() {
        val result = com.example.engine.ai.MathEngine.evaluate("15% of 800")
        assertEquals("15% of 800 is 120.", result)

        val addResult = com.example.engine.ai.MathEngine.evaluate("what is 125 + 375")
        assertEquals("125 plus 375 is 500.", addResult)
    }

    @Test
    fun testSha256Calculation_ProducesValidChecksum() {
        val tempFile = java.io.File.createTempFile("test_sha", ".txt")
        tempFile.writeText("NEXOR READY TEST")
        val sha = com.example.engine.ai.LiteRtLmEngine.calculateSha256(tempFile)
        assertEquals(64, sha.length)
        tempFile.delete()
    }
}
