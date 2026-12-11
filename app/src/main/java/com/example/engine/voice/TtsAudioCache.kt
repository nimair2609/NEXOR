package com.example.engine.voice

import android.content.Context
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

/**
 * Thread-safe bounded LRU audio disk cache for TTS responses (MP3 / WAV).
 *
 * Avoids redundant network synthesis for repeated acknowledgments, greetings,
 * short confirmations, and common phrases across Sarvam & ElevenLabs.
 */
class TtsAudioCache(
    private val cacheRootDir: File,
    private val maxEntries: Int = 30,
    private val maxPhraseLength: Int = 220
) {
    constructor(
        context: Context,
        maxEntries: Int = 30,
        maxPhraseLength: Int = 220
    ) : this(File(context.cacheDir, "tts_audio_cache"), maxEntries, maxPhraseLength)

    private val lock = Any()
    private val lruMap = object : LinkedHashMap<String, File>(maxEntries + 2, 0.75f, true) {}
    private val hitCounter = AtomicInteger(0)
    private val missCounter = AtomicInteger(0)

    val hits: Int
        get() = hitCounter.get()

    val misses: Int
        get() = missCounter.get()

    init {
        if (!cacheRootDir.exists()) {
            cacheRootDir.mkdirs()
        }
    }

    fun buildKey(
        provider: String,
        voiceId: String,
        modelId: String,
        languageCode: String,
        speechRate: Float,
        text: String
    ): String {
        val rateBucket = String.format(Locale.US, "%.2f", speechRate)
        val normalizedText = text.trim().replace(Regex("\\s+"), " ")
        val raw = "${provider.uppercase(Locale.ROOT)}|${voiceId.trim()}|${modelId.trim()}|${languageCode.lowercase(Locale.ROOT)}|$rateBucket|$normalizedText"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun isCacheable(text: String): Boolean {
        val trimmed = text.trim()
        return trimmed.isNotEmpty() && trimmed.length <= maxPhraseLength
    }

    fun get(key: String): ByteArray? {
        synchronized(lock) {
            val file = lruMap[key] ?: File(cacheRootDir, "$key.aud").takeIf { it.exists() && it.length() > 0L }
            if (file != null && file.exists() && file.length() > 0L) {
                lruMap[key] = file
                val bytes = try {
                    file.readBytes()
                } catch (_: Exception) {
                    null
                }
                if (bytes != null && bytes.isNotEmpty()) {
                    hitCounter.incrementAndGet()
                    return bytes
                }
            }
            missCounter.incrementAndGet()
            return null
        }
    }

    fun put(key: String, audioBytes: ByteArray, rawText: String) {
        if (!isCacheable(rawText) || audioBytes.isEmpty()) return
        synchronized(lock) {
            if (!cacheRootDir.exists()) {
                cacheRootDir.mkdirs()
            }
            val target = File(cacheRootDir, "$key.aud")
            try {
                target.writeBytes(audioBytes)
                lruMap[key] = target
                evictIfNeededLocked()
            } catch (_: Exception) {
                try { target.delete() } catch (_: Exception) {}
            }
        }
    }

    fun size(): Int = synchronized(lock) { lruMap.size }

    fun clear() {
        synchronized(lock) {
            lruMap.values.forEach { file ->
                try { if (file.exists()) file.delete() } catch (_: Exception) {}
            }
            lruMap.clear()
            cacheRootDir.listFiles()?.forEach { file ->
                try { file.delete() } catch (_: Exception) {}
            }
        }
    }

    private fun evictIfNeededLocked() {
        val iterator = lruMap.entries.iterator()
        while (lruMap.size > maxEntries && iterator.hasNext()) {
            val eldest = iterator.next()
            try {
                if (eldest.value.exists()) eldest.value.delete()
            } catch (_: Exception) {}
            iterator.remove()
        }
    }
}
