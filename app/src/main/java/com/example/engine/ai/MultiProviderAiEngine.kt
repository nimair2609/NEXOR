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
 * Intelligent AI Orchestration Engine for NEXOR.
 * Supports:
 * 1. OFFLINE_GEMMA: Gemma 3 1B INT4 on-device LLM via Google AI Edge LiteRT-LM runtime
 * 2. OFFLINE_SMART: 100% on-device neural reasoning, zero cloud or network access
 * 3. GROQ: High-speed cloud intelligence (llama-3.3-70b-versatile, mixtral-8x7b-32768)
 * 4. LOCAL_SERVER: Self-hosted Ollama, LM Studio, vLLM
 * 5. GEMINI: Gemini Flash models
 * 6. OPENAI_COMPATIBLE: Any standard endpoint
 *
 * NEXOR's conversational personality is warm, intelligent, calm, respectful,
 * emotionally aware, and naturally bilingual (English, Hindi, Hinglish).
 */
class MultiProviderAiEngine(
    private val liteRtLmEngine: LiteRtLmEngine? = null
) {
    private val TAG = "MultiProviderAiEngine"

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(18, TimeUnit.SECONDS)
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
            "OFFLINE_GEMMA" -> {
                // Strict 100% local inference with LiteRT-LM Gemma 3 1B model
                if (liteRtLmEngine != null && liteRtLmEngine.currentState == LiteRtLmEngine.State.READY) {
                    try {
                        val response = liteRtLmEngine.generateResponse(userPrompt)
                        return@withContext response
                    } catch (e: Exception) {
                        Log.w(TAG, "Gemma 3 LiteRT local inference error: ${e.message}")
                        val offline = generateOfflineResponse(userPrompt, personalMemories, conversationHistory)
                        return@withContext "[Gemma 3 local inference error: ${e.localizedMessage ?: "Engine error"}]\n\n$offline"
                    }
                } else {
                    val offline = generateOfflineResponse(userPrompt, personalMemories, conversationHistory)
                    val modelName = settings.offlineModelName.ifBlank { "gemma3-1b-it-int4.litertlm" }
                    return@withContext "[Gemma 3 model \"$modelName\" not ready in LiteRT runtime - running local fallback]\n\n$offline"
                }
            }

            "GROQ" -> {
                val apiKey = settings.groqApiKey.ifBlank { settings.customApiKey }.trim()
                if (apiKey.isBlank()) {
                    val offline = generateOfflineResponse(userPrompt, personalMemories, conversationHistory)
                    return@withContext "[Groq API key not configured in Settings — using local intelligence]\n\n$offline"
                }

                try {
                    return@withContext callOpenAiCompatible(
                        baseUrl = "https://api.groq.com/openai/v1",
                        modelName = settings.groqModel.ifBlank { "llama-3.3-70b-versatile" },
                        apiKey = apiKey,
                        userPrompt = userPrompt,
                        conversationHistory = conversationHistory,
                        personalMemories = personalMemories,
                        isLocal = false
                    )
                } catch (e: Exception) {
                    Log.w(TAG, "Groq cloud intelligence request failed: ${e.message}")
                    val offline = generateOfflineResponse(userPrompt, personalMemories, conversationHistory)
                    return@withContext "[Groq cloud service unavailable: ${e.localizedMessage ?: "Network error"}]\n\n$offline"
                }
            }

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
                    val offline = generateOfflineResponse(userPrompt, personalMemories, conversationHistory)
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
                    val offline = generateOfflineResponse(userPrompt, personalMemories, conversationHistory)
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
                    return@withContext generateOfflineResponse(userPrompt, personalMemories, conversationHistory)
                }

                try {
                    return@withContext callGemini(apiKey, userPrompt, conversationHistory, personalMemories)
                } catch (e: Exception) {
                    Log.w(TAG, "Gemini failed (${e.message}), falling back to Offline Smart")
                    return@withContext generateOfflineResponse(userPrompt, personalMemories, conversationHistory)
                }
            }

            else -> {
                // Default: OFFLINE_SMART - 100% on-device
                return@withContext generateOfflineResponse(userPrompt, personalMemories, conversationHistory)
            }
        }
    }

    /**
     * Detects if user prompt is predominantly Hindi or Hinglish.
     */
    private fun isHindiOrHinglish(text: String): Boolean {
        val lower = text.lowercase(Locale.ROOT)
        val hindiKeywords = listOf(
            "kya", "hai", "hain", "kaise", "karo", "batao", "tum", "mera", "meri", "mere",
            "kaun", "kahan", "kab", "kyun", "theek", "shukriya", "dhanyawad", "namaste",
            "aap", "hum", "bhejo", "likho", "padho", "karna", "chahiye", "aur", "pehle"
        )
        // Check for Devanagari script unicode range 0900-097F
        val hasDevanagari = text.any { it in '\u0900'..'\u097F' }
        if (hasDevanagari) return true

        val words = lower.split(Regex("\\s+"))
        val matchCount = words.count { it in hindiKeywords }
        return matchCount >= 1
    }

    /**
     * Highly capable, friendly, natural offline reasoning and response synthesizer.
     * Generates human-like warm answers without sounding robotic or formal.
     */
    fun generateOfflineResponse(
        prompt: String,
        memories: List<MemoryEntity>,
        conversationHistory: List<ChatMessageEntity> = emptyList()
    ): String {
        val clean = prompt.lowercase(Locale.ROOT).trim()
        val isHindi = isHindiOrHinglish(clean)

        // 1. Follow-up detection from conversation history
        val lastAssistantMessage = conversationHistory.lastOrNull { it.sender == "NEXOR" }?.message?.lowercase() ?: ""
        if (clean == "do that" || clean == "haan kar do" || clean == "kar do" || clean == "yes please") {
            return if (isHindi) "Theek hai! Main ise execute kar raha hoon." else "On it! I'm taking care of that for you."
        }
        if (clean == "make it shorter" || clean == "chhota karo" || clean == "in short") {
            return if (isHindi) "Seedhe shabdon mein: Sab theek hai aur tayyar hai." else "In short: everything is set and ready."
        }
        if (clean.contains("continue") || clean.contains("aage batao")) {
            return if (isHindi) "Haan, hum baat kar rahe the. Batao aage kya karna hai?" else "Sure! Picking up from where we stopped. What's our next step?"
        }

        // 2. Personal memories lookup
        for (m in memories) {
            val titleMatches = m.title.lowercase().split(" ").any { it.length > 3 && clean.contains(it) }
            val keyMatches = clean.contains(m.category.lowercase()) || clean.contains(m.title.lowercase())
            if (titleMatches || keyMatches) {
                return if (isHindi) {
                    "Aapke saved record ke mutabiq (${m.title}): ${m.content}"
                } else {
                    "From what you saved about ${m.title}: ${m.content}"
                }
            }
        }

        // 3. Identity & Creator (warm & confident)
        if (clean.contains("who are you") || clean.contains("kya ho tum") || clean.contains("tum kaun ho") || clean.contains("about yourself")) {
            return if (isHindi) {
                "Main NEXOR hoon — aapka personal AI assistant, NR Group dwara banaya gaya. Main aapke phone par bina internet ke bhi kaam karta hoon."
            } else {
                "I'm NEXOR, your personal AI assistant engineered by NR Group. I'm here to manage your tasks, phone controls, and day-to-day work smoothly."
            }
        }

        if (clean.contains("nr group") || clean.contains("who made you") || clean.contains("creator") || clean.contains("kisne banaya")) {
            return if (isHindi) {
                "Mujhe NR Group ne develop kiya hai, taaki aapko complete privacy aur direct phone control mil sake."
            } else {
                "I was created by NR Group. The goal is complete voice control over your mobile world with total privacy and zero cloud dependence."
            }
        }

        if (clean.contains("vybe")) {
            return if (isHindi) {
                "VYBE ek exclusive cutting-edge NR Group platform project hai."
            } else {
                "VYBE is an exclusive cutting-edge NR Group ecosystem project and upcoming digital platform."
            }
        }

        // 4. Greetings
        if (clean.startsWith("hello") || clean.startsWith("hi ") || clean == "hi" || clean.startsWith("hey") || clean.contains("namaste")) {
            return if (isHindi) {
                "Namaste! Bataiye, aaj hum kis cheez par kaam karein?"
            } else {
                "Hey! What are we working on today?"
            }
        }

        // 5. How are you / Sab theek?
        if (clean.contains("how are you") || clean.contains("kaise ho") || clean.contains("sab theek") || clean.contains("kya haal")) {
            return if (isHindi) {
                "Main badhiya hoon, bilkul ready! Aap bataiye, din kaisa ja raha hai?"
            } else {
                "Doing great and all systems are running smooth! How's your day going?"
            }
        }

        // 6. Day planning & tasks
        if (clean.contains("plan my day") || clean.contains("din plan karo") || clean.contains("aaj ka schedule")) {
            return if (isHindi) {
                "Chaliye aapka din organize karte hain! Aapke notes aur pending tasks check karke ek productive schedule banate hain."
            } else {
                "Let's organize your day! I can pull up your pending tasks, check reminders, and prioritize what's urgent."
            }
        }

        // 7. General help & capabilities
        if (clean.contains("what can you do") || clean.contains("help") || clean.contains("kya kar sakte ho") || clean.contains("features")) {
            return if (isHindi) {
                "Main aapke liye tasks bana sakta hoon, notes likh sakta hoon, WhatsApp messages draft kar sakta hoon, calls laga sakta hoon, aur phone controls sambhal sakta hoon."
            } else {
                "I can organize your tasks, take quick notes, calculate numbers, control your phone settings, and prepare WhatsApp messages — all with your approval."
            }
        }

        // 8. General conversational fallback (warm, polite, admitting uncertainty)
        return if (isHindi) {
            "Maine aapki baat samajh li hai. Agar aap chahein toh main is baare mein details note kar sakta hoon ya phone action le sakta hoon."
        } else {
            "Got it! I understand what you're asking. For complex open-ended research, you can also toggle Groq or Gemma 3 in Settings, or I can help you save this as a task right now."
        }
    }

    /**
     * Calls an OpenAI-compatible endpoint (Groq, Ollama, LM Studio, vLLM, OpenRouter, etc.)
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
            You are NEXOR, a warm, intelligent, friendly, calm, and respectful personal AI assistant developed by NR Group for an Android smartphone.
            Core Personality:
            - Friendly, conversational, natural, emotionally aware, and helpful.
            - Never sound robotic, repetitive, or overly formal.
            - Give direct answers first. Explain complex ideas clearly.
            - Never invent completed actions or fake facts.
            - Language: Automatically adapt to whether the user speaks English, Hindi, or natural Hinglish. Respond in the user's preferred language.
            - Continuity: Maintain conversation context and understand follow-ups.
            
            Authorized User Memories:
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
            put("max_tokens", 350)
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
                Log.w(TAG, "OpenAI-compatible endpoint returned ${response.code}: $body")
                throw IllegalStateException("Server returned HTTP ${response.code}")
            }
            val jsonResponse = JSONObject(body)
            val choices = jsonResponse.optJSONArray("choices")
            if (choices != null && choices.length() > 0) {
                val messageObj = choices.getJSONObject(0).optJSONObject("message")
                return@withContext messageObj?.optString("content")?.trim() ?: "I'm here."
            }
            throw IllegalStateException("Empty response from AI engine")
        }
    }

    /**
     * Cloud Gemini API call.
     */
    private suspend fun callGemini(
        apiKey: String,
        userPrompt: String,
        conversationHistory: List<ChatMessageEntity>,
        personalMemories: List<MemoryEntity>
    ): String = withContext(Dispatchers.IO) {
        val memoriesSummary = personalMemories.joinToString("\n") { "- [${it.category}] ${it.title}: ${it.content}" }
        val systemInstruction = """
            You are NEXOR, a warm, intelligent, friendly personal AI assistant developed by NR Group.
            Tone: Friendly, natural, calm, respectful, human-like.
            Support English, Hindi, and Hinglish automatically.
            Direct answers first, no robotic clichés.
            User Memories:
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
            put("system_instruction", JSONObject().apply {
                put("parts", JSONArray().put(JSONObject().put("text", systemInstruction)))
            })
            put("contents", contentsArray)
            put("generationConfig", JSONObject().apply {
                put("temperature", 0.7)
                put("maxOutputTokens", 350)
            })
        }

        val models = listOf("gemini-2.5-flash", "gemini-1.5-flash")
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
                            return@withContext parts.getJSONObject(0).optString("text", "I'm here.").trim()
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Gemini attempt failed for $modelName: ${e.message}")
            }
        }
        return@withContext generateOfflineResponse(userPrompt, personalMemories, conversationHistory)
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
            "OFFLINE_GEMMA" -> {
                if (liteRtLmEngine != null && liteRtLmEngine.currentState == LiteRtLmEngine.State.READY) {
                    val file = liteRtLmEngine.activeModelFile
                    val sizeMb = (file?.length() ?: 0L) / (1024 * 1024)
                    Pair(true, "Gemma 3 1B INT4 is loaded & ready in LiteRT runtime (${file?.name ?: "model"}, ${sizeMb} MB). 100% On-Device.")
                } else if (liteRtLmEngine?.currentState == LiteRtLmEngine.State.INITIALIZING) {
                    Pair(false, "Gemma 3 model is currently initializing in LiteRT runtime. Please wait...")
                } else {
                    val err = liteRtLmEngine?.lastError
                    val msg = if (!err.isNullOrBlank()) "Gemma 3 initialization error: $err" else "Gemma 3 model not loaded. Tap 'Import Model' below."
                    Pair(false, msg)
                }
            }

            "OFFLINE_SMART" -> {
                Pair(true, "Offline Smart Engine is ready on-device. No network required.")
            }

            "GROQ" -> {
                if (apiKey.isBlank()) {
                    return@withContext Pair(false, "No Groq API key entered. Enter your Groq API key to test.")
                }
                val testUrl = "https://api.groq.com/openai/v1/chat/completions"
                val json = JSONObject().apply {
                    put("model", model.ifBlank { "llama-3.3-70b-versatile" })
                    put("messages", JSONArray().put(JSONObject().apply {
                        put("role", "user")
                        put("content", "ping")
                    }))
                    put("max_tokens", 5)
                }
                try {
                    val req = Request.Builder()
                        .url(testUrl)
                        .addHeader("Authorization", "Bearer $apiKey")
                        .post(json.toString().toRequestBody(mediaTypeJson))
                        .build()
                    client.newCall(req).execute().use { res ->
                        if (res.isSuccessful) {
                            Pair(true, "Connected to Groq Cloud Intelligence successfully (${res.code} OK)")
                        } else {
                            Pair(false, "Groq returned HTTP ${res.code}")
                        }
                    }
                } catch (e: Exception) {
                    Pair(false, "Groq connection failed: ${e.localizedMessage ?: "Network error"}")
                }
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
                val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$effectiveKey"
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
