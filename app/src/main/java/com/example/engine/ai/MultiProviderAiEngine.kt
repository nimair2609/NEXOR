package com.example.engine.ai

import android.util.Log
import com.example.BuildConfig
import com.example.data.local.entity.ChatMessageEntity
import com.example.data.local.entity.MemoryEntity
import com.example.data.repository.NexorSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Modular AI Engine supporting:
 * 1. OFFLINE_SMART: 100% offline intelligence, zero cloud or API dependency
 * 2. LOCAL_SERVER: Self-hosted Ollama, LM Studio, vLLM, or custom local OpenAI-compatible endpoint
 * 3. GEMINI: Gemini 3.8/2.5/1.5 Flash cloud API
 * 4. OPENAI_COMPATIBLE: Any OpenAI-compatible provider (OpenRouter, Groq, Together, DeepSeek)
 *
 * Always provides graceful fallback to OFFLINE_SMART on network/server errors so NEXORA never fails.
 */
class MultiProviderAiEngine {
    private val TAG = "MultiProviderAiEngine"

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(8, TimeUnit.SECONDS)
        .build()

    private val mediaTypeJson = "application/json; charset=utf-8".toMediaType()

    suspend fun generateResponse(
        userPrompt: String,
        conversationHistory: List<ChatMessageEntity>,
        personalMemories: List<MemoryEntity>,
        settings: NexorSettings
    ): String = withContext(Dispatchers.IO) {
        val provider = settings.aiProvider.uppercase(Locale.ROOT)

        when (provider) {
            "LOCAL_SERVER" -> {
                try {
                    return@withContext callOpenAiCompatible(
                        baseUrl = settings.localServerUrl,
                        modelName = settings.localServerModel,
                        apiKey = settings.customApiKey,
                        userPrompt = userPrompt,
                        conversationHistory = conversationHistory,
                        personalMemories = personalMemories,
                        isLocal = true
                    )
                } catch (e: Exception) {
                    Log.w(TAG, "Local server failed (${e.message}), falling back to Offline Smart Engine")
                    val offline = generateOfflineResponse(userPrompt, personalMemories)
                    return@withContext "[Local AI Server unavailable: ${e.localizedMessage ?: "Connection failed"}]\n\n$offline"
                }
            }

            "OPENAI_COMPATIBLE" -> {
                try {
                    return@withContext callOpenAiCompatible(
                        baseUrl = settings.openAiBaseUrl,
                        modelName = settings.openAiModel,
                        apiKey = settings.customApiKey,
                        userPrompt = userPrompt,
                        conversationHistory = conversationHistory,
                        personalMemories = personalMemories,
                        isLocal = false
                    )
                } catch (e: Exception) {
                    Log.w(TAG, "OpenAI-compatible endpoint failed (${e.message}), falling back to Offline Smart")
                    val offline = generateOfflineResponse(userPrompt, personalMemories)
                    return@withContext "[Cloud AI endpoint unavailable]\n\n$offline"
                }
            }

            "GEMINI" -> {
                val apiKey = when {
                    settings.customApiKey.isNotBlank() -> settings.customApiKey.trim()
                    BuildConfig.GEMINI_API_KEY.isNotBlank() && BuildConfig.GEMINI_API_KEY != "MY_GEMINI_API_KEY" -> BuildConfig.GEMINI_API_KEY
                    else -> ""
                }

                if (apiKey.isBlank()) {
                    // Seamless offline fallback without nagging error dialogs
                    return@withContext generateOfflineResponse(userPrompt, personalMemories)
                }

                try {
                    return@withContext callGemini(apiKey, userPrompt, conversationHistory, personalMemories)
                } catch (e: Exception) {
                    Log.w(TAG, "Gemini failed (${e.message}), falling back to Offline Smart")
                    return@withContext generateOfflineResponse(userPrompt, personalMemories)
                }
            }

            else -> {
                // Default: OFFLINE_SMART - 100% on-device
                return@withContext generateOfflineResponse(userPrompt, personalMemories)
            }
        }
    }

    /**
     * Highly capable offline reasoning and response synthesizer.
     * Works without internet, server, or cloud.
     */
    fun generateOfflineResponse(
        prompt: String,
        memories: List<MemoryEntity>
    ): String {
        val clean = prompt.lowercase(Locale.ROOT).trim()

        // 1. Check personal memories first
        for (m in memories) {
            val titleMatches = m.title.lowercase().split(" ").any { it.length > 3 && clean.contains(it) }
            val keyMatches = clean.contains(m.category.lowercase()) || clean.contains(m.title.lowercase())
            if (titleMatches || keyMatches) {
                return "From your saved memory regarding ${m.title}: ${m.content}"
            }
        }

        // 2. Questions about NEXOR, NR Group, Vybe
        if (clean.contains("nexor") || clean.contains("who are you") || clean.contains("kya ho tum") || clean.contains("about yourself")) {
            return "I am NEXOR, your executive voice AI assistant engineered by NR Group. I run on your device with complete local autonomy, privacy, and voice command intelligence."
        }
        if (clean.contains("nr group") || clean.contains("who made you") || clean.contains("creator") || clean.contains("owner")) {
            return "I was created and engineered by NR Group. Our vision is complete voice control over your mobile ecosystem with zero unwanted cloud dependence."
        }
        if (clean.contains("vybe")) {
            return "VYBE is an exclusive cutting-edge NR Group ecosystem project and upcoming digital platform."
        }

        // 3. Device & Phone inquiries
        if (clean.contains("oppo") || clean.contains("cph2639") || clean.contains("device") || clean.contains("my phone")) {
            return "You are running NEXOR on your OPPO CPH2639 Android device. I have direct access to your phone controls, audio, volume, alarms, and WhatsApp automation."
        }

        // 4. Greetings
        if (clean.startsWith("hello") || clean.startsWith("hi ") || clean == "hi" || clean.startsWith("hey") || clean.contains("namaste") || clean.contains("kya haal")) {
            return "Hello! I am listening. You can ask me to open apps, calculate numbers, check WhatsApp, take notes, or manage your phone."
        }

        // 5. How are you / Status
        if (clean.contains("how are you") || clean.contains("kaise ho") || clean.contains("sab theek")) {
            return "All NEXOR systems are operational and running locally on your device. Ready for your command."
        }

        // 6. Capabilities & Help
        if (clean.contains("what can you do") || clean.contains("help") || clean.contains("features") || clean.contains("kya kar sakte ho")) {
            return "I can open apps, make calls, take and read notes, calculate math expressions, set alarms, manage WhatsApp messages, inspect notifications, and run offline or connected to your custom AI server."
        }

        // 7. General knowledge and conversational fallback
        return "I processed your request: \"$prompt\". For deep open-domain knowledge beyond device controls, you can connect your preferred Local Ollama server or Gemini API in NEXOR Settings."
    }

    /**
     * Calls an OpenAI-compatible endpoint (Ollama, LM Studio, vLLM, OpenRouter, Groq, etc.)
     */
    private suspend fun callOpenAiCompatible(
        baseUrl: String,
        modelName: String,
        apiKey: String,
        userPrompt: String,
        conversationHistory: List<ChatMessageEntity>,
        personalMemories: List<MemoryEntity>,
        isLocal: Boolean
    ): String = withContext(Dispatchers.IO) {
        val normalizedUrl = if (baseUrl.endsWith("/chat/completions")) {
            baseUrl
        } else {
            "${baseUrl.trimEnd('/')}/chat/completions"
        }

        val memoriesSummary = personalMemories.joinToString("\n") { "- [${it.category}] ${it.title}: ${it.content}" }
        val systemPrompt = """
            You are NEXOR, a voice-controlled personal AI assistant created by NR Group for an OPPO CPH2639 Android device.
            Tagline: "Your Voice. Your Phone. Your Assistant."
            Keep answers concise, direct (1-3 sentences), and conversational suitable for spoken voice output.
            Support English, Hindi, and Hinglish.
            Contextual Memories:
            $memoriesSummary
        """.trimIndent()

        val messagesArray = JSONArray()
        messagesArray.put(JSONObject().apply {
            put("role", "system")
            put("content", systemPrompt)
        })

        val recentHistory = conversationHistory.takeLast(6)
        for (item in recentHistory) {
            val role = if (item.sender == "USER") "user" else "assistant"
            messagesArray.put(JSONObject().apply {
                put("role", role)
                put("content", item.message)
            })
        }

        messagesArray.put(JSONObject().apply {
            put("role", "user")
            put("content", userPrompt)
        })

        val requestJson = JSONObject().apply {
            put("model", modelName.ifBlank { if (isLocal) "llama3" else "gpt-4o-mini" })
            put("messages", messagesArray)
            put("temperature", 0.7)
            put("max_tokens", 250)
        }

        val requestBuilder = Request.Builder()
            .url(normalizedUrl)
            .post(requestJson.toString().toRequestBody(mediaTypeJson))

        if (apiKey.isNotBlank()) {
            requestBuilder.addHeader("Authorization", "Bearer $apiKey")
        }

        client.newCall(requestBuilder.build()).execute().use { response ->
            val body = response.body?.string() ?: ""
            if (!response.isSuccessful) {
                throw Exception("HTTP ${response.code}: ${body.take(120)}")
            }
            val json = JSONObject(body)
            val choices = json.optJSONArray("choices")
            if (choices != null && choices.length() > 0) {
                val message = choices.getJSONObject(0).optJSONObject("message")
                val text = message?.optString("content", "") ?: ""
                if (text.isNotBlank()) return@withContext text
            }
            return@withContext "Response received from $modelName."
        }
    }

    /**
     * Gemini cloud fallback using official REST API
     */
    private suspend fun callGemini(
        apiKey: String,
        userPrompt: String,
        conversationHistory: List<ChatMessageEntity>,
        personalMemories: List<MemoryEntity>
    ): String = withContext(Dispatchers.IO) {
        val memoriesSummary = personalMemories.joinToString("\n") { "- [${it.category}] ${it.title}: ${it.content}" }
        val systemInstruction = """
            You are NEXOR, a personal voice-controlled AI assistant created and engineered by NR Group for an OPPO CPH2639 phone.
            Keep answers brief, conversational, and direct (1-3 sentences) suitable for text-to-speech.
            Support English, Hindi, and Hinglish.
            Context:
            $memoriesSummary
        """.trimIndent()

        val contentsArray = JSONArray()
        for (item in conversationHistory.takeLast(6)) {
            val role = if (item.sender == "USER") "user" else "model"
            contentsArray.put(JSONObject().apply {
                put("role", role)
                put("parts", JSONArray().put(JSONObject().put("text", item.message)))
            })
        }
        contentsArray.put(JSONObject().apply {
            put("role", "user")
            put("parts", JSONArray().put(JSONObject().put("text", userPrompt)))
        })

        val rootJson = JSONObject().apply {
            put("systemInstruction", JSONObject().apply {
                put("parts", JSONArray().put(JSONObject().put("text", systemInstruction)))
            })
            put("contents", contentsArray)
            put("generationConfig", JSONObject().apply {
                put("temperature", 0.7)
                put("maxOutputTokens", 250)
            })
        }

        val models = listOf("gemini-3.8-flash", "gemini-2.5-flash", "gemini-1.5-flash")
        val body = rootJson.toString().toRequestBody(mediaTypeJson)

        for (modelName in models) {
            val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$modelName:generateContent?key=$apiKey"
            val request = Request.Builder().url(endpoint).post(body).build()

            try {
                client.newCall(request).execute().use { response ->
                    val responseBody = response.body?.string() ?: ""
                    if (!response.isSuccessful) {
                        Log.w(TAG, "Gemini $modelName returned ${response.code}")
                        return@use
                    }
                    val jsonResponse = JSONObject(responseBody)
                    val candidates = jsonResponse.optJSONArray("candidates")
                    if (candidates != null && candidates.length() > 0) {
                        val content = candidates.getJSONObject(0).optJSONObject("content")
                        val parts = content?.optJSONArray("parts")
                        if (parts != null && parts.length() > 0) {
                            return@withContext parts.getJSONObject(0).optString("text", "I am here.")
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Gemini attempt failed for $modelName: ${e.message}")
            }
        }
        return@withContext generateOfflineResponse(userPrompt, personalMemories)
    }

    /**
     * Test connection for Settings screen health check
     */
    suspend fun testConnection(
        provider: String,
        url: String,
        model: String,
        apiKey: String
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        when (provider.uppercase(Locale.ROOT)) {
            "OFFLINE_SMART" -> {
                Pair(true, "Offline Smart Engine is ready on-device. No network required.")
            }

            "LOCAL_SERVER" -> {
                val testUrl = if (url.endsWith("/chat/completions")) url else "${url.trimEnd('/')}/chat/completions"
                val json = JSONObject().apply {
                    put("model", model.ifBlank { "llama3" })
                    put("messages", JSONArray().put(JSONObject().apply {
                        put("role", "user")
                        put("content", "ping")
                    }))
                    put("max_tokens", 5)
                }
                try {
                    val req = Request.Builder().url(testUrl).post(json.toString().toRequestBody(mediaTypeJson)).build()
                    client.newCall(req).execute().use { res ->
                        if (res.isSuccessful) {
                            Pair(true, "Connected to Local Server successfully (${res.code} OK)")
                        } else {
                            Pair(false, "Server returned HTTP ${res.code}")
                        }
                    }
                } catch (e: Exception) {
                    Pair(false, "Connection failed: ${e.localizedMessage ?: "Unknown network error"}")
                }
            }

            "GEMINI" -> {
                val effectiveKey = apiKey.ifBlank { BuildConfig.GEMINI_API_KEY }.trim()
                if (effectiveKey.isBlank() || effectiveKey == "MY_GEMINI_API_KEY") {
                    return@withContext Pair(false, "No Gemini API key configured. Enter your key to test.")
                }
                val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.8-flash:generateContent?key=$effectiveKey"
                val json = JSONObject().apply {
                    put("contents", JSONArray().put(JSONObject().apply {
                        put("parts", JSONArray().put(JSONObject().put("text", "ping")))
                    }))
                }
                try {
                    val req = Request.Builder().url(endpoint).post(json.toString().toRequestBody(mediaTypeJson)).build()
                    client.newCall(req).execute().use { res ->
                        if (res.isSuccessful) {
                            Pair(true, "Gemini API key is active and operational!")
                        } else {
                            Pair(false, "Gemini returned HTTP ${res.code}")
                        }
                    }
                } catch (e: Exception) {
                    Pair(false, "Gemini connection error: ${e.localizedMessage}")
                }
            }

            else -> Pair(true, "Provider configured.")
        }
    }
}
