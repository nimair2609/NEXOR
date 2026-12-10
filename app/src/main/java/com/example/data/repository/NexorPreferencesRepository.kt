package com.example.data.repository

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.security.NexorCryptoManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "nexor_user_preferences")

data class NexorSettings(
    val customApiKey: String = "",
    val aiProvider: String = "SARVAM", // SARVAM (default: sarvam-105b-conversations), GEMINI (Firebase AI Logic), OFFLINE_SMART, OFFLINE_GEMMA, GROQ, LOCAL_SERVER, OPENAI_COMPATIBLE
    val sarvamModel: String = "sarvam-105b-conversations", // sarvam-105b-conversations (Hinglish/Hindi/English) or sarvam-105b
    val sarvamBackendUrl: String = "", // HTTPS secure proxy URL (SARVAM_API_KEY lives exclusively on backend/.env)
    val sarvamApiKey: String = "", // Optional runtime AES-256 encrypted user key (never hardcoded in APK)
    val geminiModel: String = "gemini-3.8-flash", // Configurable at runtime: gemini-3.8-flash, gemini-3.5-flash-lite, gemini-4-argon
    val localServerUrl: String = "http://192.168.1.100:11434/v1",
    val localServerModel: String = "llama3",
    val openAiBaseUrl: String = "https://api.openai.com/v1",
    val openAiModel: String = "gpt-4o-mini",
    val groqApiKey: String = "",
    val groqModel: String = "llama-3.3-70b-versatile",
    val wakeWordEnabled: Boolean = true,
    val wakeWordPhrase: String = "Hey NR",
    val wakeWordSensitivity: Float = 0.75f,
    val voiceAuthEnabled: Boolean = false,
    val voiceAuthStrictness: Float = 0.70f,
    val speechRate: Float = 0.92f, // Human-like conversational delivery (0.92x)
    val speechPitch: Float = 1.02f, // Natural pitch (1.02x)
    val sentencePauseMs: Long = 350L, // Natural 350ms pause between sentences
    val ttsLanguage: String = "en-IN",
    val preferredResponseLanguage: String = "AUTO", // AUTO, en-IN, hi-IN, bn-IN, en-US
    val ttsVoiceName: String = "",
    val ttsProvider: String = "ELEVENLABS", // ELEVENLABS, SARVAM_TTS, or ANDROID_TTS
    val elevenLabsBackendUrl: String = "", // HTTPS secure proxy URL (ELEVENLABS_API_KEY lives exclusively on backend)
    val elevenLabsVoiceId: String = "P1bg08DkjqiVEzOn76yG",
    val elevenLabsModelId: String = "eleven_multilingual_v2", // eleven_multilingual_v2 or eleven_flash_v2_5
    val autoSpeakResponse: Boolean = true,
    val spokenResponseEnabled: Boolean = true,
    val emergencyMicMute: Boolean = false,
    val screenOffListening: Boolean = true,
    val readWhatsAppNotifications: Boolean = true,
    val filterOtpNotifications: Boolean = true,
    val darkTheme: Boolean = true,
    val offlineModelName: String = "gemma3-1b-it-int4.litertlm",
    val offlineModelPath: String = "",
    val fallbackPin: String = "1234",
    val conversationMemoryEnabled: Boolean = true,
    val continuousConversationEnabled: Boolean = true,
    val responseStyle: String = "CONCISE", // CONCISE (JARVIS), BALANCED, or DETAILED
    val aiCallAssistantEnabled: Boolean = false, // Master AI Call Assistant switch (default OFF)
    val aiCallAutoAnswerEnabled: Boolean = false, // Permanently false invariant (no auto-answer)
    val aiCallLanguage: String = "AUTO", // AUTO, en-IN, hi-IN, HINGLISH
    val aiCallCloudProcessingAllowed: Boolean = false, // Requires explicit user opt-in
    val aiCallSaveSummariesEnabled: Boolean = false, // Opt-in encrypted local vault
    val aiCallStoreTranscriptsEnabled: Boolean = false, // Disabled by default
    val proactiveConversationsEnabled: Boolean = true,
    val proactiveFrequency: String = "OCCASIONAL", // RARE, OCCASIONAL, REGULAR
    val quietHoursEnabled: Boolean = true,
    val quietHoursStartHour: Int = 22,
    val quietHoursEndHour: Int = 7,
    val proactiveTopics: String = "Space,Science,Nature,Tech,Life,Humor",
    val proactiveDeliveryMode: String = "TEXT", // TEXT, VOICE_AND_TEXT
    val proactiveAllowMusicInterrupt: Boolean = false,
    val emotionalAnalysisEnabled: Boolean = true,
    val voiceToneCuesEnabled: Boolean = false,
    val preferredWhatsappReplyTone: String = "FRIENDLY" // FRIENDLY, CASUAL, HINGLISH, PROFESSIONAL, FUNNY, CARING
)

class NexorPreferencesRepository(
    private val context: Context,
    private val cryptoManager: NexorCryptoManager = NexorCryptoManager()
) {

    private object Keys {
        val CUSTOM_API_KEY = stringPreferencesKey("custom_api_key")
        val AI_PROVIDER = stringPreferencesKey("ai_provider")
        val SARVAM_MODEL = stringPreferencesKey("sarvam_model")
        val SARVAM_BACKEND_URL = stringPreferencesKey("sarvam_backend_url")
        val SARVAM_API_KEY = stringPreferencesKey("sarvam_api_key")
        val GEMINI_MODEL = stringPreferencesKey("gemini_model")
        val LOCAL_SERVER_URL = stringPreferencesKey("local_server_url")
        val LOCAL_SERVER_MODEL = stringPreferencesKey("local_server_model")
        val OPENAI_BASE_URL = stringPreferencesKey("openai_base_url")
        val OPENAI_MODEL = stringPreferencesKey("openai_model")
        val GROQ_API_KEY = stringPreferencesKey("groq_api_key")
        val GROQ_MODEL = stringPreferencesKey("groq_model")
        val WAKE_WORD_ENABLED = booleanPreferencesKey("wake_word_enabled")
        val WAKE_WORD_PHRASE = stringPreferencesKey("wake_word_phrase")
        val WAKE_WORD_SENSITIVITY = floatPreferencesKey("wake_word_sensitivity")
        val VOICE_AUTH_ENABLED = booleanPreferencesKey("voice_auth_enabled")
        val VOICE_AUTH_STRICTNESS = floatPreferencesKey("voice_auth_strictness")
        val SPEECH_RATE = floatPreferencesKey("speech_rate")
        val SPEECH_PITCH = floatPreferencesKey("speech_pitch")
        val SENTENCE_PAUSE_MS = longPreferencesKey("sentence_pause_ms")
        val TTS_LANGUAGE = stringPreferencesKey("tts_language")
        val PREFERRED_RESPONSE_LANG = stringPreferencesKey("preferred_response_lang")
        val TTS_VOICE_NAME = stringPreferencesKey("tts_voice_name")
        val TTS_PROVIDER = stringPreferencesKey("tts_provider")
        val ELEVENLABS_BACKEND_URL = stringPreferencesKey("elevenlabs_backend_url")
        val ELEVENLABS_VOICE_ID = stringPreferencesKey("elevenlabs_voice_id")
        val ELEVENLABS_MODEL_ID = stringPreferencesKey("elevenlabs_model_id")
        val AUTO_SPEAK_RESPONSE = booleanPreferencesKey("auto_speak_response")
        val SPOKEN_RESPONSE_ENABLED = booleanPreferencesKey("spoken_response_enabled")
        val EMERGENCY_MIC_MUTE = booleanPreferencesKey("emergency_mic_mute")
        val SCREEN_OFF_LISTENING = booleanPreferencesKey("screen_off_listening")
        val READ_WHATSAPP_NOTIF = booleanPreferencesKey("read_whatsapp_notif")
        val FILTER_OTP_NOTIF = booleanPreferencesKey("filter_otp_notif")
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val FALLBACK_PIN = stringPreferencesKey("fallback_pin")
        val OFFLINE_MODEL_NAME = stringPreferencesKey("offline_model_name")
        val OFFLINE_MODEL_PATH = stringPreferencesKey("offline_model_path")
        val CONVERSATION_MEMORY_ENABLED = booleanPreferencesKey("conversation_memory_enabled")
        val CONTINUOUS_CONVERSATION_ENABLED = booleanPreferencesKey("continuous_conversation_enabled")
        val RESPONSE_STYLE = stringPreferencesKey("response_style")
        val AI_CALL_ASSISTANT_ENABLED = booleanPreferencesKey("ai_call_assistant_enabled")
        val AI_CALL_AUTO_ANSWER_ENABLED = booleanPreferencesKey("ai_call_auto_answer_enabled")
        val AI_CALL_LANGUAGE = stringPreferencesKey("ai_call_language")
        val AI_CALL_CLOUD_PROCESSING_ALLOWED = booleanPreferencesKey("ai_call_cloud_processing_allowed")
        val AI_CALL_SAVE_SUMMARIES_ENABLED = booleanPreferencesKey("ai_call_save_summaries_enabled")
        val AI_CALL_STORE_TRANSCRIPTS_ENABLED = booleanPreferencesKey("ai_call_store_transcripts_enabled")
        val PROACTIVE_CONVERSATIONS_ENABLED = booleanPreferencesKey("proactive_conversations_enabled")
        val PROACTIVE_FREQUENCY = stringPreferencesKey("proactive_frequency")
        val QUIET_HOURS_ENABLED = booleanPreferencesKey("quiet_hours_enabled")
        val QUIET_HOURS_START_HOUR = intPreferencesKey("quiet_hours_start_hour")
        val QUIET_HOURS_END_HOUR = intPreferencesKey("quiet_hours_end_hour")
        val PROACTIVE_TOPICS = stringPreferencesKey("proactive_topics")
        val PROACTIVE_DELIVERY_MODE = stringPreferencesKey("proactive_delivery_mode")
        val PROACTIVE_ALLOW_MUSIC_INTERRUPT = booleanPreferencesKey("proactive_allow_music_interrupt")
        val EMOTIONAL_ANALYSIS_ENABLED = booleanPreferencesKey("emotional_analysis_enabled")
        val VOICE_TONE_CUES_ENABLED = booleanPreferencesKey("voice_tone_cues_enabled")
        val PREFERRED_WHATSAPP_REPLY_TONE = stringPreferencesKey("preferred_whatsapp_reply_tone")
    }

    val settingsFlow: Flow<NexorSettings> = context.dataStore.data.map { prefs ->
        val savedGeminiModel = prefs[Keys.GEMINI_MODEL]?.trim().orEmpty()
        val normalizedGeminiModel = when {
            savedGeminiModel.isBlank() ||
                savedGeminiModel.startsWith("gemini-1.") ||
                savedGeminiModel.startsWith("gemini-2.") -> "gemini-3.8-flash"
            else -> savedGeminiModel
        }
        val savedSarvamModel = prefs[Keys.SARVAM_MODEL]?.trim().orEmpty()
        val normalizedSarvamModel = when (savedSarvamModel) {
            "sarvam-105b", "sarvam-105b-conversations" -> savedSarvamModel
            else -> "sarvam-105b-conversations"
        }
        NexorSettings(
            customApiKey = cryptoManager.decrypt(prefs[Keys.CUSTOM_API_KEY] ?: ""),
            aiProvider = prefs[Keys.AI_PROVIDER] ?: "SARVAM",
            sarvamModel = normalizedSarvamModel,
            sarvamBackendUrl = prefs[Keys.SARVAM_BACKEND_URL] ?: "",
            sarvamApiKey = cryptoManager.decrypt(prefs[Keys.SARVAM_API_KEY] ?: ""),
            geminiModel = normalizedGeminiModel,
            localServerUrl = prefs[Keys.LOCAL_SERVER_URL] ?: "http://192.168.1.100:11434/v1",
            localServerModel = prefs[Keys.LOCAL_SERVER_MODEL] ?: "llama3",
            openAiBaseUrl = prefs[Keys.OPENAI_BASE_URL] ?: "https://api.openai.com/v1",
            openAiModel = prefs[Keys.OPENAI_MODEL] ?: "gpt-4o-mini",
            groqApiKey = cryptoManager.decrypt(prefs[Keys.GROQ_API_KEY] ?: ""),
            groqModel = prefs[Keys.GROQ_MODEL] ?: "llama-3.3-70b-versatile",
            wakeWordEnabled = prefs[Keys.WAKE_WORD_ENABLED] ?: true,
            wakeWordPhrase = prefs[Keys.WAKE_WORD_PHRASE] ?: "Hey NR",
            wakeWordSensitivity = prefs[Keys.WAKE_WORD_SENSITIVITY] ?: 0.75f,
            voiceAuthEnabled = prefs[Keys.VOICE_AUTH_ENABLED] ?: false,
            voiceAuthStrictness = prefs[Keys.VOICE_AUTH_STRICTNESS] ?: 0.70f,
            speechRate = prefs[Keys.SPEECH_RATE] ?: 0.92f,
            speechPitch = prefs[Keys.SPEECH_PITCH] ?: 1.02f,
            sentencePauseMs = prefs[Keys.SENTENCE_PAUSE_MS] ?: 350L,
            ttsLanguage = prefs[Keys.TTS_LANGUAGE] ?: "en-IN",
            preferredResponseLanguage = prefs[Keys.PREFERRED_RESPONSE_LANG] ?: "AUTO",
            ttsVoiceName = prefs[Keys.TTS_VOICE_NAME] ?: "",
            ttsProvider = prefs[Keys.TTS_PROVIDER] ?: "ELEVENLABS",
            elevenLabsBackendUrl = prefs[Keys.ELEVENLABS_BACKEND_URL] ?: "",
            elevenLabsVoiceId = (prefs[Keys.ELEVENLABS_VOICE_ID] ?: "P1bg08DkjqiVEzOn76yG")
                .ifBlank { "P1bg08DkjqiVEzOn76yG" },
            elevenLabsModelId = (prefs[Keys.ELEVENLABS_MODEL_ID] ?: "eleven_multilingual_v2")
                .ifBlank { "eleven_multilingual_v2" },
            autoSpeakResponse = prefs[Keys.AUTO_SPEAK_RESPONSE] ?: true,
            spokenResponseEnabled = prefs[Keys.SPOKEN_RESPONSE_ENABLED] ?: true,
            emergencyMicMute = prefs[Keys.EMERGENCY_MIC_MUTE] ?: false,
            screenOffListening = prefs[Keys.SCREEN_OFF_LISTENING] ?: true,
            readWhatsAppNotifications = prefs[Keys.READ_WHATSAPP_NOTIF] ?: true,
            filterOtpNotifications = prefs[Keys.FILTER_OTP_NOTIF] ?: true,
            darkTheme = prefs[Keys.DARK_THEME] ?: true,
            fallbackPin = cryptoManager.decrypt(prefs[Keys.FALLBACK_PIN] ?: "").ifBlank { "1234" },
            offlineModelName = prefs[Keys.OFFLINE_MODEL_NAME] ?: "gemma3-1b-it-int4.litertlm",
            offlineModelPath = prefs[Keys.OFFLINE_MODEL_PATH] ?: "",
            conversationMemoryEnabled = prefs[Keys.CONVERSATION_MEMORY_ENABLED] ?: true,
            continuousConversationEnabled = prefs[Keys.CONTINUOUS_CONVERSATION_ENABLED] ?: true,
            responseStyle = (prefs[Keys.RESPONSE_STYLE] ?: "CONCISE").uppercase().let {
                if (it in setOf("CONCISE", "BALANCED", "DETAILED")) it else "CONCISE"
            },
            aiCallAssistantEnabled = prefs[Keys.AI_CALL_ASSISTANT_ENABLED] ?: false,
            aiCallAutoAnswerEnabled = false, // Permanently disabled invariant
            aiCallLanguage = (prefs[Keys.AI_CALL_LANGUAGE] ?: "AUTO").uppercase().let {
                when (it) {
                    "EN-IN", "HI-IN", "HINGLISH", "AUTO" -> it
                    else -> "AUTO"
                }
            },
            aiCallCloudProcessingAllowed = prefs[Keys.AI_CALL_CLOUD_PROCESSING_ALLOWED] ?: false,
            aiCallSaveSummariesEnabled = prefs[Keys.AI_CALL_SAVE_SUMMARIES_ENABLED] ?: false,
            aiCallStoreTranscriptsEnabled = prefs[Keys.AI_CALL_STORE_TRANSCRIPTS_ENABLED] ?: false,
            proactiveConversationsEnabled = prefs[Keys.PROACTIVE_CONVERSATIONS_ENABLED] ?: true,
            proactiveFrequency = (prefs[Keys.PROACTIVE_FREQUENCY] ?: "OCCASIONAL").uppercase().let {
                if (it in setOf("RARE", "OCCASIONAL", "REGULAR")) it else "OCCASIONAL"
            },
            quietHoursEnabled = prefs[Keys.QUIET_HOURS_ENABLED] ?: true,
            quietHoursStartHour = (prefs[Keys.QUIET_HOURS_START_HOUR] ?: 22).coerceIn(0, 23),
            quietHoursEndHour = (prefs[Keys.QUIET_HOURS_END_HOUR] ?: 7).coerceIn(0, 23),
            proactiveTopics = (prefs[Keys.PROACTIVE_TOPICS] ?: "Space,Science,Nature,Tech,Life,Humor")
                .ifBlank { "Space,Science,Nature,Tech,Life,Humor" },
            proactiveDeliveryMode = (prefs[Keys.PROACTIVE_DELIVERY_MODE] ?: "TEXT").uppercase().let {
                if (it in setOf("TEXT", "VOICE_AND_TEXT")) it else "TEXT"
            },
            proactiveAllowMusicInterrupt = prefs[Keys.PROACTIVE_ALLOW_MUSIC_INTERRUPT] ?: false,
            emotionalAnalysisEnabled = prefs[Keys.EMOTIONAL_ANALYSIS_ENABLED] ?: true,
            voiceToneCuesEnabled = prefs[Keys.VOICE_TONE_CUES_ENABLED] ?: false,
            preferredWhatsappReplyTone = (prefs[Keys.PREFERRED_WHATSAPP_REPLY_TONE] ?: "FRIENDLY").uppercase().let {
                if (it in setOf("FRIENDLY", "CASUAL", "HINGLISH", "PROFESSIONAL", "FUNNY", "CARING", "ENGLISH", "HINDI")) it else "FRIENDLY"
            }
        )
    }

    suspend fun updateDarkTheme(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DARK_THEME] = enabled }
    }

    suspend fun updateContinuousConversationEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.CONTINUOUS_CONVERSATION_ENABLED] = enabled }
    }

    suspend fun updateOfflineModelConfig(name: String, path: String) {
        context.dataStore.edit {
            it[Keys.OFFLINE_MODEL_NAME] = name
            it[Keys.OFFLINE_MODEL_PATH] = path
        }
    }

    suspend fun updateCustomApiKey(key: String) {
        val trimmed = key.trim()
        context.dataStore.edit {
            it[Keys.CUSTOM_API_KEY] = if (trimmed.isEmpty()) "" else cryptoManager.encrypt(trimmed)
        }
    }

    suspend fun updateAiProvider(provider: String) {
        context.dataStore.edit { it[Keys.AI_PROVIDER] = provider }
    }

    suspend fun updateSarvamModel(model: String) {
        val clean = model.trim()
        val normalized = if (clean == "sarvam-105b") "sarvam-105b" else "sarvam-105b-conversations"
        context.dataStore.edit { it[Keys.SARVAM_MODEL] = normalized }
    }

    suspend fun updateSarvamConfig(model: String, backendUrl: String, apiKey: String) {
        val trimmedModel = model.trim()
        val normalizedModel = if (trimmedModel == "sarvam-105b") "sarvam-105b" else "sarvam-105b-conversations"
        val trimmedKey = apiKey.trim()
        context.dataStore.edit {
            it[Keys.SARVAM_MODEL] = normalizedModel
            it[Keys.SARVAM_BACKEND_URL] = backendUrl.trim()
            it[Keys.SARVAM_API_KEY] = if (trimmedKey.isEmpty()) "" else cryptoManager.encrypt(trimmedKey)
        }
    }

    suspend fun updateGeminiModel(model: String) {
        val clean = model.trim().ifBlank { "gemini-3.8-flash" }
        context.dataStore.edit { it[Keys.GEMINI_MODEL] = clean }
    }

    suspend fun updateGroqConfig(apiKey: String, model: String) {
        val trimmedKey = apiKey.trim()
        context.dataStore.edit {
            it[Keys.GROQ_API_KEY] = if (trimmedKey.isEmpty()) "" else cryptoManager.encrypt(trimmedKey)
            it[Keys.GROQ_MODEL] = model.trim()
        }
    }

    suspend fun updateLocalServerConfig(url: String, model: String) {
        context.dataStore.edit {
            it[Keys.LOCAL_SERVER_URL] = url.trim()
            it[Keys.LOCAL_SERVER_MODEL] = model.trim()
        }
    }

    suspend fun updateOpenAiConfig(baseUrl: String, model: String) {
        context.dataStore.edit {
            it[Keys.OPENAI_BASE_URL] = baseUrl.trim()
            it[Keys.OPENAI_MODEL] = model.trim()
        }
    }

    suspend fun updateWakeWordEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.WAKE_WORD_ENABLED] = enabled }
    }

    suspend fun updateWakeWordPhrase(phrase: String) {
        context.dataStore.edit { it[Keys.WAKE_WORD_PHRASE] = phrase }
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

    suspend fun updateSentencePauseMs(pauseMs: Long) {
        context.dataStore.edit { it[Keys.SENTENCE_PAUSE_MS] = pauseMs }
    }

    suspend fun updateTtsLanguage(lang: String) {
        context.dataStore.edit { it[Keys.TTS_LANGUAGE] = lang }
    }

    suspend fun updatePreferredResponseLanguage(lang: String) {
        context.dataStore.edit { it[Keys.PREFERRED_RESPONSE_LANG] = lang }
    }

    suspend fun updateTtsVoiceName(voiceName: String) {
        context.dataStore.edit { it[Keys.TTS_VOICE_NAME] = voiceName }
    }

    suspend fun updateTtsProvider(provider: String) {
        val clean = when (provider.uppercase()) {
            "ANDROID_TTS" -> "ANDROID_TTS"
            "SARVAM_TTS" -> "SARVAM_TTS"
            else -> "ELEVENLABS"
        }
        context.dataStore.edit { it[Keys.TTS_PROVIDER] = clean }
    }

    suspend fun updateElevenLabsBackendUrl(url: String) {
        context.dataStore.edit { it[Keys.ELEVENLABS_BACKEND_URL] = url.trim() }
    }

    suspend fun updateElevenLabsVoiceId(voiceId: String) {
        val clean = voiceId.trim().ifBlank { "P1bg08DkjqiVEzOn76yG" }
        context.dataStore.edit { it[Keys.ELEVENLABS_VOICE_ID] = clean }
    }

    suspend fun updateElevenLabsModelId(modelId: String) {
        val clean = modelId.trim().ifBlank { "eleven_multilingual_v2" }
        context.dataStore.edit { it[Keys.ELEVENLABS_MODEL_ID] = clean }
    }

    suspend fun updateAutoSpeakResponse(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_SPEAK_RESPONSE] = enabled }
    }

    suspend fun updateSpokenResponseEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SPOKEN_RESPONSE_ENABLED] = enabled }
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
        val trimmed = pin.trim()
        context.dataStore.edit {
            it[Keys.FALLBACK_PIN] = if (trimmed.isEmpty()) "" else cryptoManager.encrypt(trimmed)
        }
    }

    suspend fun updateConversationMemoryEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.CONVERSATION_MEMORY_ENABLED] = enabled }
    }

    suspend fun updateResponseStyle(style: String) {
        val clean = when (style.uppercase().trim()) {
            "DETAILED" -> "DETAILED"
            "BALANCED" -> "BALANCED"
            else -> "CONCISE"
        }
        context.dataStore.edit { it[Keys.RESPONSE_STYLE] = clean }
    }

    suspend fun updateAiCallAssistantEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AI_CALL_ASSISTANT_ENABLED] = enabled }
    }

    suspend fun updateAiCallLanguage(lang: String) {
        val clean = when (lang.uppercase().trim()) {
            "EN-IN", "ENGLISH" -> "EN-IN"
            "HI-IN", "HINDI" -> "HI-IN"
            "HINGLISH" -> "HINGLISH"
            else -> "AUTO"
        }
        context.dataStore.edit { it[Keys.AI_CALL_LANGUAGE] = clean }
    }

    suspend fun updateAiCallCloudProcessingAllowed(allowed: Boolean) {
        context.dataStore.edit { it[Keys.AI_CALL_CLOUD_PROCESSING_ALLOWED] = allowed }
    }

    suspend fun updateAiCallSaveSummariesEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AI_CALL_SAVE_SUMMARIES_ENABLED] = enabled }
    }

    suspend fun updateAiCallStoreTranscriptsEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AI_CALL_STORE_TRANSCRIPTS_ENABLED] = enabled }
    }

    suspend fun updateProactiveConversationsEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.PROACTIVE_CONVERSATIONS_ENABLED] = enabled }
    }

    suspend fun updateProactiveFrequency(frequency: String) {
        val clean = frequency.uppercase().trim().let {
            if (it in setOf("RARE", "OCCASIONAL", "REGULAR")) it else "OCCASIONAL"
        }
        context.dataStore.edit { it[Keys.PROACTIVE_FREQUENCY] = clean }
    }

    suspend fun updateQuietHoursEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.QUIET_HOURS_ENABLED] = enabled }
    }

    suspend fun updateQuietHoursRange(startHour: Int, endHour: Int) {
        context.dataStore.edit {
            it[Keys.QUIET_HOURS_START_HOUR] = startHour.coerceIn(0, 23)
            it[Keys.QUIET_HOURS_END_HOUR] = endHour.coerceIn(0, 23)
        }
    }

    suspend fun updateProactiveTopics(topicsCsv: String) {
        context.dataStore.edit {
            it[Keys.PROACTIVE_TOPICS] = topicsCsv.trim().ifBlank { "Space,Science,Nature,Tech,Life,Humor" }
        }
    }

    suspend fun updateProactiveDeliveryMode(mode: String) {
        val clean = if (mode.uppercase().trim() == "VOICE_AND_TEXT") "VOICE_AND_TEXT" else "TEXT"
        context.dataStore.edit { it[Keys.PROACTIVE_DELIVERY_MODE] = clean }
    }

    suspend fun updateProactiveAllowMusicInterrupt(allowed: Boolean) {
        context.dataStore.edit { it[Keys.PROACTIVE_ALLOW_MUSIC_INTERRUPT] = allowed }
    }

    suspend fun updateEmotionalAnalysisEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.EMOTIONAL_ANALYSIS_ENABLED] = enabled }
    }

    suspend fun updateVoiceToneCuesEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.VOICE_TONE_CUES_ENABLED] = enabled }
    }

    suspend fun updatePreferredWhatsappReplyTone(tone: String) {
        val clean = tone.uppercase().trim().let {
            if (it in setOf("FRIENDLY", "CASUAL", "HINGLISH", "PROFESSIONAL", "FUNNY", "CARING", "ENGLISH", "HINDI")) it else "FRIENDLY"
        }
        context.dataStore.edit { it[Keys.PREFERRED_WHATSAPP_REPLY_TONE] = clean }
    }

    suspend fun clearAllCredentials() {
        context.dataStore.edit {
            it.remove(Keys.CUSTOM_API_KEY)
            it.remove(Keys.GROQ_API_KEY)
            it.remove(Keys.SARVAM_API_KEY)
        }
    }
}

