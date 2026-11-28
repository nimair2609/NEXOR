package com.example.engine.ai

import android.util.Log
import com.example.data.local.entity.ChatMessageEntity
import com.example.data.local.entity.MemoryEntity
import com.example.data.repository.NexorSettings
import com.example.engine.search.SearchResultItem
import com.example.security.NexorCryptoManager
import kotlinx.coroutines.CancellationException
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
 * 1. GEMINI: Google Gemini via Firebase AI Logic + App Check (zero embedded API key)
 * 2. OFFLINE_GEMMA: Gemma 3 1B INT4 on-device LLM via Google AI Edge LiteRT-LM runtime
 * 3. OFFLINE_SMART: 100% on-device reasoning, zero cloud or network access
 * 4. GROQ: High-speed cloud intelligence (llama-3.3-70b-versatile, mixtral)
 * 5. LOCAL_SERVER: Self-hosted Ollama, LM Studio, vLLM
 * 6. OPENAI_COMPATIBLE: Any standard HTTPS endpoint
 *
 * Naturally bilingual across English, Hindi, and Hinglish, with live search follow-up context.
 */
class MultiProviderAiEngine(
    private val liteRtLmEngine: LiteRtLmEngine? = null,
    private val cryptoManager: NexorCryptoManager = NexorCryptoManager()
) {
    private val TAG = "MultiProviderAiEngine"
    val geminiAiEngine = GeminiAiEngine(cryptoManager)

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
        settings: NexorSettings,
        recentSearchContext: List<SearchResultItem> = emptyList()
    ): String = withContext(Dispatchers.IO) {
        val provider = settings.aiProvider.uppercase(Locale.ROOT)

        when (provider) {
            "OFFLINE_GEMMA" -> {
                if (liteRtLmEngine != null && liteRtLmEngine.currentState == LiteRtLmEngine.State.READY) {
                    try {
                        val enrichedPrompt = if (recentSearchContext.isNotEmpty()) {
                            val refs = recentSearchContext.take(3).mapIndexed { idx, item ->
                                "${idx + 1}. ${item.title} (${item.source}): ${item.description}"
                            }.joinToString("\n")
                            "Context from recent web search:\n$refs\n\nUser question: $userPrompt"
                        } else {
                            userPrompt
                        }
                        return@withContext liteRtLmEngine.generateResponse(enrichedPrompt)
                    } catch (e: Exception) {
                        Log.w(TAG, "Gemma 3 LiteRT local inference error: ${cryptoManager.sanitizeErrorMessage(e)}")
                        val offline = generateOfflineResponse(userPrompt, personalMemories, conversationHistory, recentSearchContext)
                        return@withContext "[Gemma 3 local inference error — using local fallback]\n\n$offline"
                    }
                } else {
                    val offline = generateOfflineResponse(userPrompt, personalMemories, conversationHistory, recentSearchContext)
                    val modelName = settings.offlineModelName.ifBlank { "gemma3-1b-it-int4.litertlm" }
                    return@withContext "[Gemma 3 model \"$modelName\" not loaded — running local intelligence]\n\n$offline"
                }
            }

            "GROQ" -> {
                val apiKey = settings.groqApiKey.ifBlank { settings.customApiKey }.trim()
                if (apiKey.isBlank()) {
                    val offline = generateOfflineResponse(userPrompt, personalMemories, conversationHistory, recentSearchContext)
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
                        recentSearchContext = recentSearchContext,
                        isLocal = false
                    )
                } catch (e: Exception) {
                    Log.w(TAG, "Groq cloud intelligence request failed: ${cryptoManager.sanitizeErrorMessage(e)}")
                    val offline = generateOfflineResponse(userPrompt, personalMemories, conversationHistory, recentSearchContext)
                    return@withContext "[Groq cloud service unavailable: ${cryptoManager.sanitizeErrorMessage(e, "Network error")}]\n\n$offline"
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
                        recentSearchContext = recentSearchContext,
                        isLocal = true
                    )
                } catch (e: Exception) {
                    Log.w(TAG, "Local server failed (${cryptoManager.sanitizeErrorMessage(e)}), falling back to Offline Smart")
                    val offline = generateOfflineResponse(userPrompt, personalMemories, conversationHistory, recentSearchContext)
                    return@withContext "[Local AI Server unavailable: ${cryptoManager.sanitizeErrorMessage(e, "Connection failed")}]\n\n$offline"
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
                        recentSearchContext = recentSearchContext,
                        isLocal = false
                    )
                } catch (e: Exception) {
                    Log.w(TAG, "OpenAI-compatible endpoint failed (${cryptoManager.sanitizeErrorMessage(e)}), falling back to Offline Smart")
                    val offline = generateOfflineResponse(userPrompt, personalMemories, conversationHistory, recentSearchContext)
                    return@withContext "[Cloud AI endpoint unavailable]\n\n$offline"
                }
            }

            "GEMINI" -> {
                try {
                    return@withContext geminiAiEngine.generateResponse(
                        userPrompt = userPrompt,
                        conversationHistory = conversationHistory,
                        personalMemories = personalMemories,
                        recentSearchContext = recentSearchContext,
                        modelName = settings.geminiModel
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val err = cryptoManager.sanitizeErrorMessage(e, "Firebase AI unavailable")
                    Log.w(TAG, "Gemini Firebase AI Logic failed ($err), falling back to Offline Smart")
                    val offline = generateOfflineResponse(userPrompt, personalMemories, conversationHistory, recentSearchContext)
                    return@withContext "[Gemini cloud unavailable: $err]\n\n$offline"
                }
            }

            else -> {
                return@withContext generateOfflineResponse(userPrompt, personalMemories, conversationHistory, recentSearchContext)
            }
        }
    }

    suspend fun generateGeminiTurnWithTools(
        userPrompt: String,
        conversationHistory: List<ChatMessageEntity>,
        personalMemories: List<MemoryEntity>,
        settings: NexorSettings,
        recentSearchContext: List<SearchResultItem> = emptyList(),
        toolExecutor: GeminiToolExecutor? = null,
        onPartialToken: (String) -> Unit = {}
    ): GeminiTurnResult {
        return geminiAiEngine.generateTurnWithTools(
            userPrompt = userPrompt,
            conversationHistory = conversationHistory,
            personalMemories = personalMemories,
            recentSearchContext = recentSearchContext,
            modelName = settings.geminiModel,
            preferredLanguage = settings.preferredResponseLanguage,
            toolExecutor = toolExecutor,
            onPartialToken = onPartialToken
        )
    }

    private fun isHindiOrHinglish(text: String): Boolean {
        val lower = text.lowercase(Locale.ROOT)
        val hindiKeywords = listOf(
            "kya", "hai", "hain", "kaise", "karo", "batao", "tum", "mera", "meri", "mere",
            "kaun", "kahan", "kab", "kyun", "theek", "shukriya", "dhanyawad", "namaste",
            "aap", "hum", "bhejo", "likho", "padho", "karna", "chahiye", "aur", "pehle",
            "yaad", "rakho", "samjhao", "baare"
        )
        val hasDevanagari = text.any { it in '\u0900'..'\u097F' }
        if (hasDevanagari) return true

        val words = lower.split(Regex("\\s+"))
        return words.any { it in hindiKeywords }
    }

    fun generateOfflineResponse(
        prompt: String,
        memories: List<MemoryEntity>,
        conversationHistory: List<ChatMessageEntity> = emptyList(),
        recentSearchContext: List<SearchResultItem> = emptyList()
    ): String {
        val clean = prompt.lowercase(Locale.ROOT).trim()
        val isHindi = isHindiOrHinglish(clean)

        // 0. Search follow-up awareness using actual fetched search results (never fabricated)
        if (recentSearchContext.isNotEmpty() && isSearchFollowUp(clean)) {
            val targetIdx = when {
                clean.contains("first") || clean.contains("1") || clean.contains("pehla") -> 0
                clean.contains("second") || clean.contains("2") || clean.contains("doosra") -> 1
                clean.contains("third") || clean.contains("3") || clean.contains("teesra") -> 2
                else -> -1
            }

            if (clean.contains("summarize") || clean.contains("summary") || clean.contains("samjhao") || targetIdx == -1) {
                val summaryLines = recentSearchContext.take(3).mapIndexed { idx, item ->
                    "${idx + 1}. ${item.title} (${item.source}): ${item.description.take(120)}"
                }.joinToString("\n")
                return if (isHindi) {
                    "Pichhle search results ka summary:\n$summaryLines"
                } else {
                    "Here is a summary from those search results:\n$summaryLines"
                }
            } else {
                val item = recentSearchContext.getOrNull(targetIdx) ?: recentSearchContext.first()
                return if (isHindi) {
                    "Result ${targetIdx + 1} (${item.source}): ${item.title} — ${item.description}. Link: ${item.url}"
                } else {
                    "From ${item.source} — ${item.title}: ${item.description}. Link: ${item.url}"
                }
            }
        }

        // 1. Follow-up detection from conversation history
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

        // 3. Identity & Creator
        if (clean.contains("who are you") || clean.contains("kya ho tum") || clean.contains("tum kaun ho") || clean.contains("about yourself")) {
            return if (isHindi) {
                "Main NEXOR hoon — aapka personal AI assistant, NR Group dwara banaya gaya. Main aapke phone par bina internet ke bhi kaam karta hoon."
            } else {
                "I'm NEXOR, your personal AI assistant engineered by NR Group. I'm here to manage your tasks, live search, phone controls, and daily work smoothly."
            }
        }

        if (clean.contains("nr group") || clean.contains("who made you") || clean.contains("creator") || clean.contains("kisne banaya")) {
            return if (isHindi) {
                "Mujhe NR Group ne develop kiya hai, taaki aapko complete privacy aur direct phone control mil sake."
            } else {
                "I was created by NR Group. The goal is complete voice control over your mobile world with strong local privacy."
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

        // 5. How are you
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
                "Main live internet search kar sakta hoon, tasks aur notes save kar sakta hoon, WhatsApp messages draft kar sakta hoon, calls laga sakta hoon, aur phone controls sambhal sakta hoon."
            } else {
                "I can search the live web, organize your tasks and notes, remember approved preferences, control phone settings, and prepare WhatsApp messages — always with your approval."
            }
        }

        // 8. Polite conversational fallback
        return if (isHindi) {
            "Maine aapki baat samajh li hai. Agar aap live jaankari chahte hain toh \"Search ...\" bolein, ya Settings mein Gemini/Groq/Gemma 3 enable karein."
        } else {
            "Got it! For live web answers you can say \"Search ...\", or enable Gemini, Groq, or Gemma 3 in Settings for deep open-ended reasoning."
        }
    }

    private fun isSearchFollowUp(clean: String): Boolean {
        val triggers = listOf(
            "first result", "second result", "third result", "these results", "that article",
            "more about", "explain", "summarize", "detail", "aur batao", "samjhao", "pehla", "doosra"
        )
        return triggers.any { clean.contains(it) }
    }

    private fun buildSearchContextBlock(recentSearchContext: List<SearchResultItem>): String {
        if (recentSearchContext.isEmpty()) return ""
        val lines = recentSearchContext.take(5).mapIndexed { index, item ->
            "${index + 1}. [${item.source}] ${item.title} — ${item.description} (${item.url})"
        }.joinToString("\n")
        return "\nRecent Live Search Results (use for follow-up questions without inventing links):\n$lines"
    }

    private suspend fun callOpenAiCompatible(
        baseUrl: String,
        modelName: String,
        apiKey: String,
        userPrompt: String,
        conversationHistory: List<ChatMessageEntity>,
        personalMemories: List<MemoryEntity>,
        recentSearchContext: List<SearchResultItem>,
        isLocal: Boolean
    ): String = withContext(Dispatchers.IO) {
        val validatedBase = cryptoManager.validateEndpointUrl(baseUrl, allowLocalLan = isLocal)
            .getOrElse { throw IllegalStateException(it.message ?: "Blocked unsafe endpoint URL") }

        val normalizedUrl = if (validatedBase.endsWith("/chat/completions")) {
            validatedBase
        } else {
            "${validatedBase.trimEnd('/')}/chat/completions"
        }

        val memoriesSummary = personalMemories.joinToString("\n") { "- [${it.category}] ${it.title}: ${it.content}" }
        val searchBlock = buildSearchContextBlock(recentSearchContext)
        val systemPrompt = """
            You are NEXOR, a warm, intelligent, friendly, calm, and respectful personal AI assistant developed by NR Group for an Android smartphone (OPPO CPH2667).
            Core Personality:
            - Friendly, conversational, natural, emotionally aware, and helpful.
            - Never sound robotic, repetitive, or overly formal.
            - Give direct answers first. Explain complex ideas clearly.
            - Never invent completed actions, fake URLs, or fake facts.
            - Language: Automatically adapt to whether the user speaks English, Hindi, or natural Hinglish. Respond in the user's preferred language.
            - Continuity: Maintain conversation context and understand follow-ups.
            
            Authorized User Memories:
            $memoriesSummary
            $searchBlock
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
                Log.w(TAG, "OpenAI-compatible endpoint returned HTTP ${response.code}")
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
                    Pair(false, "Groq connection failed: ${cryptoManager.sanitizeErrorMessage(e, "Network error")}")
                }
            }

            "LOCAL_SERVER" -> {
                val validated = cryptoManager.validateEndpointUrl(url, allowLocalLan = true)
                if (validated.isFailure) {
                    return@withContext Pair(false, validated.exceptionOrNull()?.message ?: "Invalid server URL")
                }
                val base = validated.getOrThrow()
                val testUrl = if (base.endsWith("/chat/completions")) base else "${base.trimEnd('/')}/chat/completions"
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
                    Pair(false, "Connection failed: ${cryptoManager.sanitizeErrorMessage(e, "Network error")}")
                }
            }

            "GEMINI" -> {
                geminiAiEngine.testFirebaseAiConnection(model.ifBlank { GeminiAiEngine.DEFAULT_MODEL })
            }

            "OPENAI_COMPATIBLE" -> {
                val validated = cryptoManager.validateEndpointUrl(url, allowLocalLan = false)
                if (validated.isFailure) {
                    return@withContext Pair(false, validated.exceptionOrNull()?.message ?: "HTTPS URL required")
                }
                Pair(true, "HTTPS endpoint validated.")
            }

            else -> Pair(true, "Provider configured.")
        }
    }
}
