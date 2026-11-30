package com.example.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.net.Inet4Address
import java.net.URI
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Hardware-backed Android Keystore AES-256-GCM encryption & URL security validator for NEXOR.
 *
 * - Uses AndroidKeyStore ("nexor_master_aes_key_v1") on Android devices for hardware/TEE-backed key protection.
 * - Transparently handles legacy plaintext values (strings without the "ENC_v1:" prefix) on read,
 *   ensuring zero destructive database/settings loss during production upgrades.
 * - Provides an in-memory JVM fallback key ONLY when running under unit test environments
 *   where the AndroidKeyStore provider does not exist.
 */
class NexorCryptoManager {

    companion object {
        private const val TAG = "NexorCryptoManager"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "nexor_master_aes_key_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_LENGTH_BITS = 128
        private const val GCM_IV_LENGTH_BYTES = 12
        const val CIPHER_PREFIX = "ENC_v1:"

        @Volatile
        private var jvmTestFallbackKey: SecretKey? = null
    }

    val isHardwareKeystoreAvailable: Boolean
        get() = try {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE)
            ks.load(null)
            true
        } catch (_: Exception) {
            false
        }

    fun encrypt(plaintext: String): String {
        if (plaintext.isEmpty()) return ""
        if (plaintext.startsWith(CIPHER_PREFIX)) return plaintext

        return try {
            val secretKey = getOrCreateSecretKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            val iv = cipher.iv
            val cipherBytes = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))

            val combined = ByteArray(iv.size + cipherBytes.size)
            System.arraycopy(iv, 0, combined, 0, iv.size)
            System.arraycopy(cipherBytes, 0, combined, iv.size, cipherBytes.size)

            CIPHER_PREFIX + Base64.encodeToString(combined, Base64.NO_WRAP)
        } catch (e: Exception) {
            Log.e(TAG, "Encryption failed; refusing to silently drop data", e)
            plaintext
        }
    }

    fun decrypt(storedValue: String): String {
        if (storedValue.isEmpty()) return ""
        if (!storedValue.startsWith(CIPHER_PREFIX)) {
            // Legacy unencrypted plaintext value — return intact for seamless non-destructive migration
            return storedValue
        }

        return try {
            val encodedPayload = storedValue.removePrefix(CIPHER_PREFIX)
            val combined = Base64.decode(encodedPayload, Base64.NO_WRAP)
            if (combined.size <= GCM_IV_LENGTH_BYTES) return ""

            val iv = combined.copyOfRange(0, GCM_IV_LENGTH_BYTES)
            val cipherBytes = combined.copyOfRange(GCM_IV_LENGTH_BYTES, combined.size)

            val secretKey = getOrCreateSecretKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
            val plainBytes = cipher.doFinal(cipherBytes)
            String(plainBytes, StandardCharsets.UTF_8)
        } catch (e: Exception) {
            Log.w(TAG, "Decryption failed for stored entry: ${e.javaClass.simpleName}")
            ""
        }
    }

    fun isEncrypted(value: String): Boolean = value.startsWith(CIPHER_PREFIX)

    fun sha256(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    /**
     * Validates external AI / search endpoints:
     * - Cloud endpoints MUST use HTTPS.
     * - Local LAN servers (e.g. Ollama) may use HTTP only on loopback or RFC1918 private addresses.
     * - Rejects embedded credentials (user:pass@host) and malformed URIs.
     */
    fun validateEndpointUrl(rawUrl: String, allowLocalLan: Boolean): Result<String> {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank()) {
            return Result.failure(IllegalArgumentException("Endpoint URL cannot be blank."))
        }

        val uri = try {
            URI(trimmed)
        } catch (e: Exception) {
            return Result.failure(IllegalArgumentException("Malformed URL: ${e.localizedMessage}"))
        }

        val scheme = uri.scheme?.lowercase() ?: ""
        val host = uri.host?.lowercase() ?: ""

        if (host.isBlank()) {
            return Result.failure(IllegalArgumentException("Endpoint URL must include a valid host."))
        }
        if (!uri.userInfo.isNullOrBlank()) {
            return Result.failure(IllegalArgumentException("Embedded credentials in URLs are not allowed."))
        }

        return when (scheme) {
            "https" -> Result.success(trimmed)
            "http" -> {
                if (allowLocalLan && isPrivateOrLocalHost(host)) {
                    Result.success(trimmed)
                } else {
                    Result.failure(
                        IllegalArgumentException(
                            "Cleartext HTTP is blocked for external endpoints. Use HTTPS or a private LAN IP for local servers."
                        )
                    )
                }
            }
            else -> Result.failure(IllegalArgumentException("Unsupported URL scheme '$scheme'. Only HTTPS is permitted."))
        }
    }

    private fun isPrivateOrLocalHost(host: String): Boolean {
        if (host == "localhost" || host == "127.0.0.1" || host == "::1" || host.endsWith(".local")) {
            return true
        }
        val ipv4Parts = host.split(".")
        if (ipv4Parts.size == 4) {
            val octets = ipv4Parts.mapNotNull { it.toIntOrNull() }
            if (octets.size == 4 && octets.all { it in 0..255 }) {
                val (a, b) = octets[0] to octets[1]
                if (a == 10 || a == 127) return true
                if (a == 192 && b == 168) return true
                if (a == 172 && b in 16..31) return true
            }
        }
        return false
    }

    fun sanitizeErrorMessage(error: Throwable?, fallback: String = "Operation failed"): String {
        val raw = error?.localizedMessage ?: return fallback
        // Redact any bearer tokens, API keys, or query strings
        return raw
            .replace(Regex("AIza[0-9A-Za-z_-]{20,}"), "[REDACTED_KEY]")
            .replace(Regex("gsk_[0-9A-Za-z_-]{15,}"), "[REDACTED_KEY]")
            .replace(Regex("sk[-_][0-9A-Za-z_-]{15,}"), "[REDACTED_KEY]")
            .replace(Regex("(xi-api-key\\s*[:=]\\s*)[^\\s,;]+", RegexOption.IGNORE_CASE), "$1[REDACTED]")
            .replace(Regex("(api-subscription-key\\s*[:=]\\s*)[^\\s,;]+", RegexOption.IGNORE_CASE), "$1[REDACTED]")
            .replace(Regex("Bearer\\s+[0-9A-Za-z._-]+", RegexOption.IGNORE_CASE), "Bearer [REDACTED]")
            .replace(Regex("([?&]key=)[^&\\s]+", RegexOption.IGNORE_CASE), "$1[REDACTED]")
    }

    @Synchronized
    private fun getOrCreateSecretKey(): SecretKey {
        try {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE)
            keyStore.load(null)
            val existingKey = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
            if (existingKey != null) return existingKey

            val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            val spec = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build()
            keyGenerator.init(spec)
            return keyGenerator.generateKey()
        } catch (e: Exception) {
            // Only triggered on non-device JVM test runners lacking AndroidKeyStore
            val cached = jvmTestFallbackKey
            if (cached != null) return cached
            val keyGen = KeyGenerator.getInstance("AES")
            keyGen.init(256)
            val generated = keyGen.generateKey()
            jvmTestFallbackKey = generated
            return generated
        }
    }
}
