package com.example.data.repository

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "nexor_user_preferences")

data class NexorSettings(
    val customApiKey: String = "",
    val aiProvider: String = "OFFLINE_SMART", // OFFLINE_SMART, LOCAL_SERVER, GEMINI, OPENAI_COMPATIBLE
    val localServerUrl: String = "http://192.168.1.100:11434/v1",
    val localServerModel: String = "llama3",
    val openAiBaseUrl: String = "https://api.openai.com/v1",
    val openAiModel: String = "gpt-4o-mini",
    val wakeWordEnabled: Boolean = true,
    val wakeWordPhrase: String = "Hey NR",
    val wakeWordSensitivity: Float = 0.75f,
    val voiceAuthEnabled: Boolean = false,
    val voiceAuthStrictness: Float = 0.70f,
    val speechRate: Float = 1.05f,
    val speechPitch: Float = 1.0f,
    val ttsLanguage: String = "en-IN",
    val emergencyMicMute: Boolean = false,
    val screenOffListening: Boolean = true,
    val readWhatsAppNotifications: Boolean = true,
    val filterOtpNotifications: Boolean = true,
    val darkTheme: Boolean = true,
    val fallbackPin: String = "1234",
    val offlineModelName: String = "gemma3-1b-it-int4.litertlm",
    val offlineModelPath: String = "",
    val conversationMemoryEnabled: Boolean = true
)

class NexorPreferencesRepository(private val context: Context) {

    private object Keys {
        val CUSTOM_API_KEY = stringPreferencesKey("custom_api_key")
        val AI_PROVIDER = stringPreferencesKey("ai_provider")
        val LOCAL_SERVER_URL = stringPreferencesKey("local_server_url")
        val LOCAL_SERVER_MODEL = stringPreferencesKey("local_server_model")
        val OPENAI_BASE_URL = stringPreferencesKey("openai_base_url")
        val OPENAI_MODEL = stringPreferencesKey("openai_model")
        val WAKE_WORD_ENABLED = booleanPreferencesKey("wake_word_enabled")
        val WAKE_WORD_PHRASE = stringPreferencesKey("wake_word_phrase")
        val WAKE_WORD_SENSITIVITY = floatPreferencesKey("wake_word_sensitivity")
        val VOICE_AUTH_ENABLED = booleanPreferencesKey("voice_auth_enabled")
        val VOICE_AUTH_STRICTNESS = floatPreferencesKey("voice_auth_strictness")
        val SPEECH_RATE = floatPreferencesKey("speech_rate")
        val SPEECH_PITCH = floatPreferencesKey("speech_pitch")
        val TTS_LANGUAGE = stringPreferencesKey("tts_language")
        val EMERGENCY_MIC_MUTE = booleanPreferencesKey("emergency_mic_mute")
        val SCREEN_OFF_LISTENING = booleanPreferencesKey("screen_off_listening")
        val READ_WHATSAPP_NOTIF = booleanPreferencesKey("read_whatsapp_notif")
        val FILTER_OTP_NOTIF = booleanPreferencesKey("filter_otp_notif")
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val FALLBACK_PIN = stringPreferencesKey("fallback_pin")
        val OFFLINE_MODEL_NAME = stringPreferencesKey("offline_model_name")
        val OFFLINE_MODEL_PATH = stringPreferencesKey("offline_model_path")
        val CONVERSATION_MEMORY_ENABLED = booleanPreferencesKey("conversation_memory_enabled")
    }

    val settingsFlow: Flow<NexorSettings> = context.dataStore.data.map { prefs ->
        NexorSettings(
            customApiKey = prefs[Keys.CUSTOM_API_KEY] ?: "",
            aiProvider = prefs[Keys.AI_PROVIDER] ?: "OFFLINE_SMART",
            localServerUrl = prefs[Keys.LOCAL_SERVER_URL] ?: "http://192.168.1.100:11434/v1",
            localServerModel = prefs[Keys.LOCAL_SERVER_MODEL] ?: "llama3",
            openAiBaseUrl = prefs[Keys.OPENAI_BASE_URL] ?: "https://api.openai.com/v1",
            openAiModel = prefs[Keys.OPENAI_MODEL] ?: "gpt-4o-mini",
            wakeWordEnabled = prefs[Keys.WAKE_WORD_ENABLED] ?: true,
            wakeWordPhrase = prefs[Keys.WAKE_WORD_PHRASE] ?: "Hey NR",
            wakeWordSensitivity = prefs[Keys.WAKE_WORD_SENSITIVITY] ?: 0.75f,
            voiceAuthEnabled = prefs[Keys.VOICE_AUTH_ENABLED] ?: false,
            voiceAuthStrictness = prefs[Keys.VOICE_AUTH_STRICTNESS] ?: 0.70f,
            speechRate = prefs[Keys.SPEECH_RATE] ?: 1.05f,
            speechPitch = prefs[Keys.SPEECH_PITCH] ?: 1.0f,
            ttsLanguage = prefs[Keys.TTS_LANGUAGE] ?: "en-IN",
            emergencyMicMute = prefs[Keys.EMERGENCY_MIC_MUTE] ?: false,
            screenOffListening = prefs[Keys.SCREEN_OFF_LISTENING] ?: true,
            readWhatsAppNotifications = prefs[Keys.READ_WHATSAPP_NOTIF] ?: true,
            filterOtpNotifications = prefs[Keys.FILTER_OTP_NOTIF] ?: true,
            darkTheme = prefs[Keys.DARK_THEME] ?: true,
            fallbackPin = prefs[Keys.FALLBACK_PIN] ?: "1234",
            offlineModelName = prefs[Keys.OFFLINE_MODEL_NAME] ?: "gemma3-1b-it-int4.litertlm",
            offlineModelPath = prefs[Keys.OFFLINE_MODEL_PATH] ?: "",
            conversationMemoryEnabled = prefs[Keys.CONVERSATION_MEMORY_ENABLED] ?: true
        )
    }

    suspend fun updateOfflineModelConfig(name: String, path: String) {
        context.dataStore.edit {
            it[Keys.OFFLINE_MODEL_NAME] = name
            it[Keys.OFFLINE_MODEL_PATH] = path
        }
    }

    suspend fun updateCustomApiKey(key: String) {
        context.dataStore.edit { it[Keys.CUSTOM_API_KEY] = key }
    }

    suspend fun updateAiProvider(provider: String) {
        context.dataStore.edit { it[Keys.AI_PROVIDER] = provider }
    }

    suspend fun updateLocalServerConfig(url: String, model: String) {
        context.dataStore.edit {
            it[Keys.LOCAL_SERVER_URL] = url
            it[Keys.LOCAL_SERVER_MODEL] = model
        }
    }

    suspend fun updateOpenAiConfig(baseUrl: String, model: String) {
        context.dataStore.edit {
            it[Keys.OPENAI_BASE_URL] = baseUrl
            it[Keys.OPENAI_MODEL] = model
        }
    }

    suspend fun updateWakeWordEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.WAKE_WORD_ENABLED] = enabled }
    }

    suspend fun updateEmergencyMicMute(muted: Boolean) {
        context.dataStore.edit { it[Keys.EMERGENCY_MIC_MUTE] = muted }
    }

    suspend fun updateVoiceAuthEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.VOICE_AUTH_ENABLED] = enabled }
    }

    suspend fun updateSpeechRate(rate: Float) {
        context.dataStore.edit { it[Keys.SPEECH_RATE] = rate }
    }

    suspend fun updateSpeechPitch(pitch: Float) {
        context.dataStore.edit { it[Keys.SPEECH_PITCH] = pitch }
    }

    suspend fun updateTtsLanguage(lang: String) {
        context.dataStore.edit { it[Keys.TTS_LANGUAGE] = lang }
    }

    suspend fun updateScreenOffListening(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SCREEN_OFF_LISTENING] = enabled }
    }

    suspend fun updateReadWhatsAppNotifications(enabled: Boolean) {
        context.dataStore.edit { it[Keys.READ_WHATSAPP_NOTIF] = enabled }
    }

    suspend fun updateFilterOtpNotifications(enabled: Boolean) {
        context.dataStore.edit { it[Keys.FILTER_OTP_NOTIF] = enabled }
    }

    suspend fun updateFallbackPin(pin: String) {
        context.dataStore.edit { it[Keys.FALLBACK_PIN] = pin }
    }

    suspend fun updateConversationMemoryEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.CONVERSATION_MEMORY_ENABLED] = enabled }
    }
}
