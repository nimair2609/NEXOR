package com.example.engine.ai

import java.util.Locale

enum class NexorEmotion {
    NEUTRAL,
    HAPPY,
    LAUGHING,
    ANGRY,
    SAD,
    CARING,
    EXCITED,
    SURPRISED,
    CURIOUS,
    CONFIDENT,
    PLAYFUL,
    SARCASTIC
}

data class EmotionResult(
    val emotion: NexorEmotion,
    val confidence: Float,
    val facialExpression: String,
    val speechRateModifier: Float,
    val pitchModifier: Float,
    val empatheticPrefix: String? = null
)

class EmotionEngine {

    fun analyze(text: String, contextHistory: List<String> = emptyList()): EmotionResult {
        val lower = text.lowercase(Locale.ROOT)

        return when {
            lower.contains("joke") || lower.contains("haha") || lower.contains("lol") || lower.contains("dog driving") || lower.contains("funny") ->
                EmotionResult(
                    emotion = NexorEmotion.LAUGHING,
                    confidence = 0.92f,
                    facialExpression = "LAUGHING",
                    speechRateModifier = 1.05f,
                    pitchModifier = 1.06f,
                    empatheticPrefix = "HAHA! "
                )
            lower.contains("deleted") || lower.contains("lost") || lower.contains("mistake") || lower.contains("accident") ->
                EmotionResult(
                    emotion = NexorEmotion.CARING,
                    confidence = 0.88f,
                    facialExpression = "CARING",
                    speechRateModifier = 0.92f,
                    pitchModifier = 0.98f,
                    empatheticPrefix = "Arre boss! Don't panic. "
                )
            lower.contains("promoted") || lower.contains("won") || lower.contains("success") || lower.contains("great news") || lower.contains("fantastic") ->
                EmotionResult(
                    emotion = NexorEmotion.EXCITED,
                    confidence = 0.95f,
                    facialExpression = "EXCITED",
                    speechRateModifier = 1.08f,
                    pitchModifier = 1.08f,
                    empatheticPrefix = "Boss!!! "
                )
            lower.contains("lonely") || lower.contains("sad") || lower.contains("upset") || lower.contains("depressed") || lower.contains("tired") ->
                EmotionResult(
                    emotion = NexorEmotion.SAD,
                    confidence = 0.90f,
                    facialExpression = "SAD",
                    speechRateModifier = 0.88f,
                    pitchModifier = 0.95f,
                    empatheticPrefix = "Hey boss, I'm here. "
                )
            lower.contains("stupid") || lower.contains("idiot") || lower.contains("dumb") || lower.contains("useless") ->
                EmotionResult(
                    emotion = NexorEmotion.PLAYFUL,
                    confidence = 0.85f,
                    facialExpression = "PLAYFUL",
                    speechRateModifier = 1.0f,
                    pitchModifier = 1.04f,
                    empatheticPrefix = "Excuse me, boss! "
                )
            lower.contains("why") || lower.contains("how") || lower.contains("what if") || lower.contains("curious") || lower.contains("explain") ->
                EmotionResult(
                    emotion = NexorEmotion.CURIOUS,
                    confidence = 0.84f,
                    facialExpression = "CURIOUS",
                    speechRateModifier = 0.96f,
                    pitchModifier = 1.02f,
                    empatheticPrefix = "That's an interesting question, boss. "
                )
            lower.contains("angry") || lower.contains("bad") || lower.contains("hate") || lower.contains("worst") ->
                EmotionResult(
                    emotion = NexorEmotion.ANGRY,
                    confidence = 0.82f,
                    facialExpression = "ANGRY",
                    speechRateModifier = 0.95f,
                    pitchModifier = 0.94f,
                    empatheticPrefix = "I understand, boss. "
                )
            lower.contains("surprise") || lower.contains("really?") || lower.contains("wow") || lower.contains("omg") ->
                EmotionResult(
                    emotion = NexorEmotion.SURPRISED,
                    confidence = 0.89f,
                    facialExpression = "SURPRISED",
                    speechRateModifier = 1.04f,
                    pitchModifier = 1.05f,
                    empatheticPrefix = "Whoa! "
                )
            lower.contains("confident") || lower.contains("ready") || lower.contains("sure") || lower.contains("let's do it") ->
                EmotionResult(
                    emotion = NexorEmotion.CONFIDENT,
                    confidence = 0.88f,
                    facialExpression = "CONFIDENT",
                    speechRateModifier = 1.0f,
                    pitchModifier = 1.0f,
                    empatheticPrefix = "Got it, boss. "
                )
            else ->
                EmotionResult(
                    emotion = NexorEmotion.NEUTRAL,
                    confidence = 0.80f,
                    facialExpression = "NEUTRAL",
                    speechRateModifier = 0.98f,
                    pitchModifier = 1.02f
                )
        }
    }
}
