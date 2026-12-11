package com.example.engine.ai

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.example.data.local.entity.ChatMessageEntity
import com.example.data.local.entity.MemoryEntity
import com.example.data.repository.NexorSettings
import com.example.engine.control.WhatsAppReplyAssistant
import com.example.engine.control.WhatsAppReplyTone
import com.example.engine.search.SearchResultItem
import com.example.security.NexorCryptoManager
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.ConnectionPool
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/**
 * Intelligent AI Orchestration Engine for NEXOR.
 * Supports:
 * 1. SARVAM (Default): Sarvam AI (sarvam-105b-conversations / sarvam-105b) for natural Hinglish, Hindi & English
 * 2. GEMINI: Google Gemini via Firebase AI Logic + App Check (zero embedded API key)
 * 3. OFFLINE_GEMMA: Gemma 3 1B INT4 on-device LLM via Google AI Edge LiteRT-LM runtime
 * 4. OFFLINE_SMART: 100% on-device reasoning, zero cloud or network access
 * 5. GROQ: High-speed cloud intelligence (llama-3.3-70b-versatile, mixtral)
 * 6. LOCAL_SERVER: Self-hosted Ollama, LM Studio, vLLM
 * 7. OPENAI_COMPATIBLE: Any standard HTTPS endpoint
 *
 * Naturally bilingual across English, Hindi, and Hinglish, with live search follow-up context.
 */
class MultiProviderAiEngine(
    private val liteRtLmEngine: LiteRtLmEngine? = null,
    private val cryptoManager: NexorCryptoManager = NexorCryptoManager(),
    private val context: Context? = null,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectionPool(ConnectionPool(6, 5, TimeUnit.MINUTES))
        .retryOnConnectionFailure(true)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(24, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .build(),
    private val appCheckTokenProvider: suspend () -> String? = { defaultFetchAppCheckToken(context) }
) {
    companion object {
        const val SARVAM_DEFAULT_MODEL = "sarvam-105b-conversations"
        const val SARVAM_REASONING_MODEL = "sarvam-105b"
        val SARVAM_SUPPORTED_MODELS = listOf(SARVAM_DEFAULT_MODEL, SARVAM_REASONING_MODEL)
        const val SARVAM_DIRECT_CHAT_URL = "https://api.sarvam.ai/v1/chat/completions"

        fun normalizeSarvamModel(raw: String?): String {
            val clean = raw?.trim().orEmpty()
            return if (clean in SARVAM_SUPPORTED_MODELS) clean else SARVAM_DEFAULT_MODEL
        }

        private suspend fun defaultFetchAppCheckToken(context: Context?): String? {
            if (context == null) return null
            return try {
                if (FirebaseApp.getApps(context).isEmpty()) return null
                withTimeoutOrNull(2500L) {
                    suspendCancellableCoroutine { cont ->
                        FirebaseAppCheck.getInstance()
                            .getAppCheckToken(false)
                            .addOnSuccessListener { token ->
                                if (cont.isActive) cont.resume(token.token)
                            }
                            .addOnFailureListener {
                                if (cont.isActive) cont.resume(null)
                            }
                    }
                }
            } catch (_: Exception) {
                null
            }
        }
    }

    private val TAG = "MultiProviderAiEngine"
    val geminiAiEngine = GeminiAiEngine(cryptoManager)

    private val mediaTypeJson = "application/json; charset=utf-8".toMediaType()

    @Volatile
    private var cachedAppCheckToken: String? = null

    @Volatile
    private var cachedAppCheckAtMs: Long = 0L

    private suspend fun getAppCheckTokenCached(): String? {
        val now = System.currentTimeMillis()
        val existing = cachedAppCheckToken
        if (!existing.isNullOrBlank() && (now - cachedAppCheckAtMs) < 240_000L) {
            return existing
        }
        val fresh = appCheckTokenProvider()
        if (!fresh.isNullOrBlank()) {
            cachedAppCheckToken = fresh
            cachedAppCheckAtMs = System.currentTimeMillis()
        }
        return fresh
    }

    internal fun isDetailedQuery(prompt: String, responseStyle: String): Boolean {
        return geminiAiEngine.isDetailedQuery(prompt, responseStyle)
    }

    internal fun selectRelevantMemories(
        userPrompt: String,
        personalMemories: List<MemoryEntity>,
        limit: Int = 6
    ): List<MemoryEntity> {
        return geminiAiEngine.selectRelevantMemories(userPrompt, personalMemories, limit)
    }

    data class ParsedAiDirective(
        val spokenText: String,
        val toolName: String? = null,
        val args: Map<String, String> = emptyMap()
    )

    fun parseAiActionDirective(rawReply: String): ParsedAiDirective {
        val markerRegex = Regex("<<NEXOR_ACTION:(\\{.*?\\})>>", setOf(RegexOption.DOT_MATCHES_ALL))
        val match = markerRegex.find(rawReply) ?: return ParsedAiDirective(spokenText = rawReply.trim())
        val cleanedSpeech = rawReply.removeRange(match.range).trim()
        return try {
            val jsonObj = JSONObject(match.groupValues[1])
            val tool = jsonObj.optString("tool", "").trim()
            val argsObj = jsonObj.optJSONObject("args")
            val argsMap = mutableMapOf<String, String>()
            if (argsObj != null) {
                val keys = argsObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    argsMap[k] = argsObj.opt(k)?.toString().orEmpty()
                }
            }
            if (tool.isBlank()) {
                ParsedAiDirective(spokenText = cleanedSpeech)
            } else {
                ParsedAiDirective(spokenText = cleanedSpeech, toolName = tool, args = argsMap)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Malformed NEXOR_ACTION directive ignored safely: ${e.message}")
            ParsedAiDirective(spokenText = cleanedSpeech.ifBlank { rawReply.trim() })
        }
    }

    private fun actionDirectiveInstruction(responseStyle: String): String {
        val styleLine = when (responseStyle.uppercase(Locale.ROOT)) {
            "DETAILED" -> "Provide thorough, well-structured explanations when helpful."
            "BALANCED" -> "Keep replies clear and natural in 2–4 concise sentences unless more detail is requested."
            else -> "JARVIS Concise Mode: keep responses calm, poised, and concise (1–2 crisp sentences suited for spoken audio) unless detail is explicitly requested."
        }
        return """
            - $styleLine
            - Device Actions: When the user clearly asks to perform a phone action (open app, set alarm, check calendar/agenda, create reminder, play/control music, look up contact, open website, navigate maps, check time/date, live web search, prepare phone call, update NEXOR setting), output ONE compact JSON directive at the very end of your response on its own line:
              <<NEXOR_ACTION:{"tool":"<tool_name>","args":{...}}>>
              Allowed tools: open_app(app_name), open_settings(setting_type), set_alarm(hour,minute,label), create_reminder(title,time_hint), open_website(url), navigate_maps(destination), get_time_date(), get_agenda(day_hint), web_search(query), play_music(query), media_control(command), find_contact(query), dial_phone(contact_or_number), save_user_preference(title,content), manage_preference(preference,value).
            - Multi-Step Phone Plans: When the user requests 2 or more linked actions (e.g. find a contact then call or message them, adjust brightness + set alarm, open camera/files, etc.), you may instead output:
              <<NEXOR_PLAN:{"summary":"<short summary>","steps":[{"id":"s1","capability":"<capability_id>","title":"<step title>","args":{...},"dependsOn":["s0"]}]}>>
              Use `${'$'}{s1.outputKey}` to pass outputs between steps (for example `${'$'}{s1.phoneNumber}` from `contacts.find` to `telecom.place_call`). Never fabricate completion if a device step hasn't run.
            - Never invent completed actions, fake URLs, calendar events, or execute arbitrary code. If unsure or ambiguous, ask a brief clarifying question without emitting <<NEXOR_ACTION:...>> or <<NEXOR_PLAN:...>>.
        """.trimIndent()
    }

    suspend fun generateResponse(
        userPrompt: String,
        conversationHistory: List<ChatMessageEntity>,
        personalMemories: List<MemoryEntity>,
        settings: NexorSettings,
        recentSearchContext: List<SearchResultItem> = emptyList(),
        contextSummary: String = "",
        mentorGuidance: String = ""
    ): String = generateResponseStreaming(
        userPrompt = userPrompt,
        conversationHistory = conversationHistory,
        personalMemories = personalMemories,
        settings = settings,
        recentSearchContext = recentSearchContext,
        contextSummary = contextSummary,
        mentorGuidance = mentorGuidance
    )

    suspend fun generateResponseStreaming(
        userPrompt: String,
        conversationHistory: List<ChatMessageEntity>,
        personalMemories: List<MemoryEntity>,
        settings: NexorSettings,
        recentSearchContext: List<SearchResultItem> = emptyList(),
        contextSummary: String = "",
        mentorGuidance: String = "",
        onPartialToken: (String) -> Unit = {},
        onSentenceReady: (String) -> Unit = {},
        onFirstTokenMs: (Long) -> Unit = {}
    ): String = withContext(Dispatchers.IO) {
        val startMs = System.currentTimeMillis()
        val provider = settings.aiProvider.uppercase(Locale.ROOT)
        var anySentenceEmitted = false
        val guardedSentenceCallback: (String) -> Unit = { sentence ->
            anySentenceEmitted = true
            onSentenceReady(sentence)
        }

        fun emitFullTextFallback(text: String) {
            onFirstTokenMs(System.currentTimeMillis() - startMs)
            onPartialToken(text)
            if (!anySentenceEmitted) {
                val emitter = StreamingSentenceEmitter { s, _ -> guardedSentenceCallback(s) }
                emitter.onDelta(text)
                emitter.flushRemaining()
            }
        }

        when (provider) {
            "SARVAM" -> {
                val model = normalizeSarvamModel(settings.sarvamModel)
                val proxyUrl = resolveSarvamProxyUrl(settings)
                val directApiKey = settings.sarvamApiKey.trim()

                if (proxyUrl.isBlank() && directApiKey.isBlank()) {
                    val offline = generateOfflineResponse(userPrompt, personalMemories, conversationHistory, recentSearchContext)
                    val msg = "Sarvam AI is not configured yet in Settings, so I am answering offline. $offline"
                    emitFullTextFallback(msg)
                    return@withContext msg
                }

                try {
                    if (proxyUrl.isNotBlank()) {
                        return@withContext callSarvamProxyStreaming(
                            proxyBaseUrl = proxyUrl,
                            modelName = model,
                            userPrompt = userPrompt,
                            conversationHistory = conversationHistory,
                            personalMemories = personalMemories,
                            recentSearchContext = recentSearchContext,
                            preferredLanguage = settings.preferredResponseLanguage,
                            responseStyle = settings.responseStyle,
                            contextSummary = contextSummary,
                            mentorGuidance = mentorGuidance,
                            requestStartMs = startMs,
                            onPartialToken = onPartialToken,
                            onSentenceReady = guardedSentenceCallback,
                            onFirstTokenMs = onFirstTokenMs
                        )
                    } else {
                        return@withContext callSarvamDirectStreaming(
                            apiKey = directApiKey,
                            modelName = model,
                            userPrompt = userPrompt,
                            conversationHistory = conversationHistory,
                            personalMemories = personalMemories,
                            recentSearchContext = recentSearchContext,
                            preferredLanguage = settings.preferredResponseLanguage,
                            responseStyle = settings.responseStyle,
                            contextSummary = contextSummary,
                            mentorGuidance = mentorGuidance,
                            requestStartMs = startMs,
                            onPartialToken = onPartialToken,
                            onSentenceReady = guardedSentenceCallback,
                            onFirstTokenMs = onFirstTokenMs
                        )
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val err = cryptoManager.sanitizeErrorMessage(e, "Network error")
                    Log.w(TAG, "Sarvam AI request failed ($err), falling back to Offline Smart")
                    val offline = generateOfflineResponse(userPrompt, personalMemories, conversationHistory, recentSearchContext)
                    val fallback = "Sarvam AI is currently unreachable ($err), so I am using offline mode. $offline"
                    emitFullTextFallback(fallback)
                    return@withContext fallback
                }
            }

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
                        val reply = liteRtLmEngine.generateResponse(enrichedPrompt)
                        emitFullTextFallback(reply)
                        return@withContext reply
                    } catch (e: Exception) {
                        Log.w(TAG, "Gemma 3 LiteRT local inference error: ${cryptoManager.sanitizeErrorMessage(e)}")
                        val offline = generateOfflineResponse(userPrompt, personalMemories, conversationHistory, recentSearchContext)
                        val fallback = "[Gemma 3 local inference error — using local fallback]\n\n$offline"
                        emitFullTextFallback(fallback)
                        return@withContext fallback
                    }
                } else {
                    val offline = generateOfflineResponse(userPrompt, personalMemories, conversationHistory, recentSearchContext)
                    val modelName = settings.offlineModelName.ifBlank { "gemma3-1b-it-int4.litertlm" }
                    val fallback = "[Gemma 3 model \"$modelName\" not loaded — running local intelligence]\n\n$offline"
                    emitFullTextFallback(fallback)
                    return@withContext fallback
                }
            }

            "GROQ" -> {
                val apiKey = settings.groqApiKey.ifBlank { settings.customApiKey }.trim()
                if (apiKey.isBlank()) {
                    val offline = generateOfflineResponse(userPrompt, personalMemories, conversationHistory, recentSearchContext)
                    val fallback = "Groq API key is not configured yet, so I am using offline mode. $offline"
                    emitFullTextFallback(fallback)
                    return@withContext fallback
                }

                try {
                    return@withContext callOpenAiCompatibleStreaming(
                        baseUrl = "https://api.groq.com/openai/v1",
                        modelName = settings.groqModel.ifBlank { "llama-3.3-70b-versatile" },
                        apiKey = apiKey,
                        userPrompt = userPrompt,
                        conversationHistory = conversationHistory,
                        personalMemories = personalMemories,
                        recentSearchContext = recentSearchContext,
                        isLocal = false,
                        responseStyle = settings.responseStyle,
                        contextSummary = contextSummary,
                        mentorGuidance = mentorGuidance,
                        requestStartMs = startMs,
                        onPartialToken = onPartialToken,
                        onSentenceReady = guardedSentenceCallback,
                        onFirstTokenMs = onFirstTokenMs
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Groq cloud intelligence request failed: ${cryptoManager.sanitizeErrorMessage(e)}")
                    val offline = generateOfflineResponse(userPrompt, personalMemories, conversationHistory, recentSearchContext)
                    val fallback = "Groq is currently unreachable, so I am running offline. $offline"
                    emitFullTextFallback(fallback)
                    return@withContext fallback
                }
            }

            "LOCAL_SERVER" -> {
                try {
                    return@withContext callOpenAiCompatibleStreaming(
                        baseUrl = settings.localServerUrl,
                        modelName = settings.localServerModel,
                        apiKey = settings.customApiKey,
                        userPrompt = userPrompt,
                        conversationHistory = conversationHistory,
                        personalMemories = personalMemories,
                        recentSearchContext = recentSearchContext,
                        isLocal = true,
                        responseStyle = settings.responseStyle,
                        contextSummary = contextSummary,
                        mentorGuidance = mentorGuidance,
                        requestStartMs = startMs,
                        onPartialToken = onPartialToken,
                        onSentenceReady = guardedSentenceCallback,
                        onFirstTokenMs = onFirstTokenMs
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Local server failed (${cryptoManager.sanitizeErrorMessage(e)}), falling back to Offline Smart")
                    val offline = generateOfflineResponse(userPrompt, personalMemories, conversationHistory, recentSearchContext)
                    val fallback = "Local AI server is unreachable, so I switched to offline mode. $offline"
                    emitFullTextFallback(fallback)
                    return@withContext fallback
                }
            }

            "OPENAI_COMPATIBLE" -> {
                try {
                    return@withContext callOpenAiCompatibleStreaming(
                        baseUrl = settings.openAiBaseUrl,
                        modelName = settings.openAiModel,
                        apiKey = settings.customApiKey,
                        userPrompt = userPrompt,
                        conversationHistory = conversationHistory,
                        personalMemories = personalMemories,
                        recentSearchContext = recentSearchContext,
                        isLocal = false,
                        responseStyle = settings.responseStyle,
                        contextSummary = contextSummary,
                        mentorGuidance = mentorGuidance,
                        requestStartMs = startMs,
                        onPartialToken = onPartialToken,
                        onSentenceReady = guardedSentenceCallback,
                        onFirstTokenMs = onFirstTokenMs
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "OpenAI-compatible endpoint failed (${cryptoManager.sanitizeErrorMessage(e)}), falling back to Offline Smart")
                    val offline = generateOfflineResponse(userPrompt, personalMemories, conversationHistory, recentSearchContext)
                    val fallback = "The cloud AI endpoint is unavailable right now, so I am running offline. $offline"
                    emitFullTextFallback(fallback)
                    return@withContext fallback
                }
            }

            "GEMINI" -> {
                try {
                    return@withContext geminiAiEngine.generateTurnWithTools(
                        userPrompt = userPrompt,
                        conversationHistory = conversationHistory,
                        personalMemories = personalMemories,
                        recentSearchContext = recentSearchContext,
                        modelName = settings.geminiModel,
                        preferredLanguage = settings.preferredResponseLanguage,
                        responseStyle = settings.responseStyle,
                        contextSummary = contextSummary,
                        mentorGuidance = mentorGuidance,
                        onPartialToken = onPartialToken,
                        onSentenceReady = guardedSentenceCallback,
                        onFirstTokenLatencyMs = onFirstTokenMs
                    ).responseText
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val err = cryptoManager.sanitizeErrorMessage(e, "Firebase AI unavailable")
                    Log.w(TAG, "Gemini Firebase AI Logic failed ($err), falling back to Offline Smart")
                    val offline = generateOfflineResponse(userPrompt, personalMemories, conversationHistory, recentSearchContext)
                    val fallback = "Gemini is unavailable right now ($err), so I switched to offline mode. $offline"
                    emitFullTextFallback(fallback)
                    return@withContext fallback
                }
            }

            else -> {
                val offline = generateOfflineResponse(userPrompt, personalMemories, conversationHistory, recentSearchContext)
                emitFullTextFallback(offline)
                return@withContext offline
            }
        }
    }

    suspend fun generateGeminiTurnWithTools(
        userPrompt: String,
        conversationHistory: List<ChatMessageEntity>,
        personalMemories: List<MemoryEntity>,
        settings: NexorSettings,
        recentSearchContext: List<SearchResultItem> = emptyList(),
        contextSummary: String = "",
        mentorGuidance: String = "",
        toolExecutor: GeminiToolExecutor? = null,
        onPartialToken: (String) -> Unit = {},
        onSentenceReady: (String) -> Unit = {},
        onFirstTokenLatencyMs: (Long) -> Unit = {}
    ): GeminiTurnResult {
        return geminiAiEngine.generateTurnWithTools(
            userPrompt = userPrompt,
            conversationHistory = conversationHistory,
            personalMemories = personalMemories,
            recentSearchContext = recentSearchContext,
            modelName = settings.geminiModel,
            preferredLanguage = settings.preferredResponseLanguage,
            responseStyle = settings.responseStyle,
            contextSummary = contextSummary,
            mentorGuidance = mentorGuidance,
            toolExecutor = toolExecutor,
            onPartialToken = onPartialToken,
            onSentenceReady = onSentenceReady,
            onFirstTokenLatencyMs = onFirstTokenLatencyMs
        )
    }

    suspend fun analyzeWhatsAppImage(
        bitmap: Bitmap,
        senderName: String,
        userQuestion: String = "",
        settings: NexorSettings
    ): Pair<Boolean, String> {
        return geminiAiEngine.analyzeWhatsAppImage(
            bitmap = bitmap,
            senderName = senderName,
            userQuestion = userQuestion,
            preferredTone = settings.preferredWhatsappReplyTone,
            modelName = settings.geminiModel
        )
    }

    suspend fun draftSmartWhatsAppReply(
        recipient: String,
        incomingContext: String,
        rawUserIntent: String,
        tone: WhatsAppReplyTone,
        settings: NexorSettings
    ): String {
        val localDraft = WhatsAppReplyAssistant.draftHumanReply(
            recipient = recipient,
            rawIntent = rawUserIntent,
            incomingContext = incomingContext,
            tone = tone
        )
        val hasOnlineEngine = settings.aiProvider.equals("GEMINI", ignoreCase = true) ||
            (settings.aiProvider.equals("SARVAM", ignoreCase = true) && (resolveSarvamProxyUrl(settings).isNotBlank() || settings.sarvamApiKey.isNotBlank())) ||
            (settings.aiProvider.equals("GROQ", ignoreCase = true) && settings.groqApiKey.isNotBlank())

        if (!hasOnlineEngine || (rawUserIntent.isBlank() && incomingContext.isBlank())) {
            return localDraft
        }

        val prompt = buildString {
            append("Draft ONE natural, human WhatsApp reply message to $recipient. ")
            if (incomingContext.isNotBlank()) append("Their incoming message: \"$incomingContext\". ")
            if (rawUserIntent.isNotBlank()) append("What Boss wants to convey: \"$rawUserIntent\". ")
            append("Required tone/language: ${tone.label} (${tone.instructionHint}). ")
            append("Return ONLY the ready-to-send WhatsApp message text — no quotes, no preamble, no robotic phrases.")
        }

        return try {
            val aiDraft = withTimeoutOrNull(8_000L) {
                generateResponse(
                    userPrompt = prompt,
                    conversationHistory = emptyList(),
                    personalMemories = emptyList(),
                    settings = settings
                )
            }?.trim()?.trim('"')
            if (!aiDraft.isNullOrBlank() &&
                !aiDraft.contains("offline mode", ignoreCase = true) &&
                !aiDraft.contains("unavailable", ignoreCase = true) &&
                !aiDraft.contains("not configured", ignoreCase = true)
            ) {
                aiDraft
            } else {
                localDraft
            }
        } catch (_: Exception) {
            localDraft
        }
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

    private fun isBengali(text: String): Boolean {
        if (text.any { it in '\u0980'..'\u09FF' }) return true
        val lower = text.lowercase(Locale.ROOT)
        val bnWords = listOf("kemon", "achho", "tumi", "bhalo", "khobor", "nomoshkar", "dhonnobad", "amar")
        val words = lower.split(Regex("\\s+"))
        return words.any { it in bnWords }
    }

    fun generateOfflineResponse(
        prompt: String,
        memories: List<MemoryEntity>,
        conversationHistory: List<ChatMessageEntity> = emptyList(),
        recentSearchContext: List<SearchResultItem> = emptyList()
    ): String {
        val clean = prompt.lowercase(Locale.ROOT).trim()
        val isBn = isBengali(prompt)
        val isHindi = !isBn && isHindiOrHinglish(clean)
        if (isBn && (clean.contains("kemon") || clean.contains("nomoshkar") || prompt.contains("কেমন") || prompt.contains("নমস্কার"))) {
            return "নমস্কার Boss! আমি নেক্সর। বলুন, আজ কী নিয়ে কাজ করা যাক?"
        }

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
                    "Boss, pichhle search results ka summary yeh raha:\n$summaryLines"
                } else {
                    "Boss, here is a summary from those search results:\n$summaryLines"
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
            return if (isHindi) "Bilkul Boss! Main ise turant kar raha hoon." else "On it, Boss! Taking care of that right now."
        }
        if (clean == "make it shorter" || clean == "chhota karo" || clean == "in short") {
            return if (isHindi) "Seedhe shabdon mein Boss: sab set aur ready hai." else "Short version, Boss: everything is set and ready."
        }
        if (clean.contains("continue") || clean.contains("aage batao")) {
            return if (isHindi) "Haan Boss, wahin se aage badhte hain. Agla step batao?" else "Right where we left off, Boss. What's the next move?"
        }

        // 2. Personal memories lookup
        for (m in memories) {
            val titleMatches = m.title.lowercase().split(" ").any { it.length > 3 && clean.contains(it) }
            val keyMatches = clean.contains(m.category.lowercase()) || clean.contains(m.title.lowercase())
            if (titleMatches || keyMatches) {
                return if (isHindi) {
                    "Boss, aapke saved record ke mutabiq (${m.title}): ${m.content}"
                } else {
                    "Boss, from what you saved about ${m.title}: ${m.content}"
                }
            }
        }

        // 3. Identity & Creator
        if (clean.contains("who are you") || clean.contains("kya ho tum") || clean.contains("tum kaun ho") || clean.contains("about yourself")) {
            return if (isHindi) {
                "Main NEXOR hoon Boss — NR Group dwara banaya gaya aapka personal AI companion aur mentor."
            } else {
                "I'm NEXOR, Boss — your personal AI companion and mentor engineered by NR Group."
            }
        }

        if (clean.contains("nr group") || clean.contains("who made you") || clean.contains("creator") || clean.contains("kisne banaya")) {
            return if (isHindi) {
                "Mujhe NR Group ne banaya hai Boss, strong local privacy aur natural phone control ke saath."
            } else {
                "I was created by NR Group, Boss — built around strong local privacy and natural voice control."
            }
        }

        if (clean.contains("vybe")) {
            return if (isHindi) {
                "VYBE ek exclusive cutting-edge NR Group platform project hai, Boss."
            } else {
                "VYBE is an exclusive cutting-edge NR Group ecosystem project and upcoming digital platform, Boss."
            }
        }

        // 4. Greetings
        if (clean.startsWith("hello") || clean.startsWith("hi ") || clean == "hi" || clean.startsWith("hey") || clean.contains("namaste")) {
            return if (isHindi) {
                "Namaste Boss! Badhiya mood mein ho? Aaj kis cheez pe kaam karein?"
            } else {
                "Hey Boss! Good to hear from you — what are we tackling today?"
            }
        }

        // 5. How are you
        if (clean.contains("how are you") || clean.contains("kaise ho") || clean.contains("sab theek") || clean.contains("kya haal")) {
            return if (isHindi) {
                "Ekdam mast, Boss! Saare systems sharp chal rahe hain. Aapka din kaisa ja raha hai?"
            } else {
                "Running sharp, Boss! How's your day treating you so far?"
            }
        }

        // 6. Day planning & tasks
        if (clean.contains("plan my day") || clean.contains("din plan karo") || clean.contains("aaj ka schedule")) {
            return if (isHindi) {
                "Chaliye Boss, din sort karte hain! Pending tasks aur reminders nikaal kar clean schedule banate hain."
            } else {
                "Let's map out your day, Boss! I can pull your pending tasks and calendar events so you hit the top priorities first."
            }
        }

        // 7. General help & capabilities
        if (clean.contains("what can you do") || clean.contains("help") || clean.contains("kya kar sakte ho") || clean.contains("features")) {
            return if (isHindi) {
                "Boss, main WhatsApp notifications padh aur reply draft kar sakta hoon, tasks & goals track kar sakta hoon, live web search aur phone controls sambhal sakta hoon — aur kabhi chhota break bhi yaad dila deta hoon."
            } else {
                "Boss, I can summarize WhatsApp messages and draft human-style replies, check photos you share with me, brainstorm as your personal mentor, run live search, and handle phone controls — always with your say-so."
            }
        }

        // 8. Conversational fallback
        return if (isHindi) {
            "Samajh gaya, Boss! Live web results ke liye \"Search ...\" bolein, ya deep AI chats ke liye Settings mein Sarvam/Gemini enable rakhein."
        } else {
            "Got it, Boss! Say \"Search ...\" for live answers, ask me about WhatsApp messages, or enable Gemini/Sarvam in Settings for deep open-ended chats."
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
        val lines = recentSearchContext.take(3).mapIndexed { index, item ->
            "${index + 1}. [${item.source}] ${item.title} — ${item.description.take(120)} (${item.url})"
        }.joinToString("\n")
        return "\nRecent Live Search Results (use for follow-up questions without inventing links):\n$lines"
    }

    private fun consumeStreamingOrJsonResponse(
        response: Response,
        requestStartMs: Long,
        emptyErrorLabel: String,
        onPartialToken: (String) -> Unit,
        onSentenceReady: (String) -> Unit,
        onFirstTokenMs: (Long) -> Unit
    ): String {
        val contentType = response.header("Content-Type").orEmpty().lowercase(Locale.ROOT)
        val body = response.body ?: throw IllegalStateException("Empty body from $emptyErrorLabel")
        val sentenceEmitter = StreamingSentenceEmitter { sentence, _ ->
            onSentenceReady(sentence)
        }
        val fullBuilder = StringBuilder()
        var firstTokenReported = false

        if (contentType.contains("text/event-stream")) {
            val source = body.source()
            while (true) {
                val line = source.readUtf8Line() ?: break
                val trimmed = line.trim()
                if (trimmed.isEmpty() || trimmed.startsWith(":")) continue
                if (!trimmed.startsWith("data:")) continue
                val dataPayload = trimmed.removePrefix("data:").trim()
                if (dataPayload == "[DONE]") break

                val deltaText = try {
                    val obj = JSONObject(dataPayload)
                    val choices = obj.optJSONArray("choices")
                    val firstChoice = choices?.optJSONObject(0)
                    firstChoice?.optJSONObject("delta")?.optString("content").orEmpty()
                        .ifEmpty { firstChoice?.optJSONObject("message")?.optString("content").orEmpty() }
                        .ifEmpty { obj.optString("reply") }
                } catch (_: Exception) {
                    ""
                }

                if (deltaText.isNotEmpty()) {
                    if (!firstTokenReported) {
                        firstTokenReported = true
                        onFirstTokenMs(System.currentTimeMillis() - requestStartMs)
                    }
                    fullBuilder.append(deltaText)
                    onPartialToken(fullBuilder.toString())
                    sentenceEmitter.onDelta(deltaText)
                }
            }
            val resultText = fullBuilder.toString().trim()
            if (resultText.isNotBlank()) {
                sentenceEmitter.flushRemaining()
                return resultText
            }
        }

        // Standard single JSON payload (also fallback if SSE body had no data: chunks)
        val rawBody = if (fullBuilder.isNotEmpty()) fullBuilder.toString() else body.string()
        val json = JSONObject(rawBody)
        val reply = json.optString("reply").trim().ifBlank {
            json.optJSONArray("choices")
                ?.optJSONObject(0)
                ?.optJSONObject("message")
                ?.optString("content")
                ?.trim()
                .orEmpty()
        }
        if (reply.isBlank()) {
            throw IllegalStateException("Empty response from $emptyErrorLabel")
        }
        if (!firstTokenReported) {
            onFirstTokenMs(System.currentTimeMillis() - requestStartMs)
        }
        onPartialToken(reply)
        sentenceEmitter.onDelta(reply)
        sentenceEmitter.flushRemaining()
        return reply
    }

    private suspend fun callOpenAiCompatibleStreaming(
        baseUrl: String,
        modelName: String,
        apiKey: String,
        userPrompt: String,
        conversationHistory: List<ChatMessageEntity>,
        personalMemories: List<MemoryEntity>,
        recentSearchContext: List<SearchResultItem>,
        isLocal: Boolean,
        responseStyle: String = "CONCISE",
        contextSummary: String = "",
        mentorGuidance: String = "",
        requestStartMs: Long = System.currentTimeMillis(),
        onPartialToken: (String) -> Unit = {},
        onSentenceReady: (String) -> Unit = {},
        onFirstTokenMs: (Long) -> Unit = {}
    ): String = withContext(Dispatchers.IO) {
        val validatedBase = cryptoManager.validateEndpointUrl(baseUrl, allowLocalLan = isLocal)
            .getOrElse { throw IllegalStateException(it.message ?: "Blocked unsafe endpoint URL") }

        val normalizedUrl = if (validatedBase.endsWith("/chat/completions")) {
            validatedBase
        } else {
            "${validatedBase.trimEnd('/')}/chat/completions"
        }

        val relevantMemories = selectRelevantMemories(userPrompt, personalMemories, limit = 6)
        val memoriesSummary = if (relevantMemories.isEmpty()) {
            "None saved yet."
        } else {
            relevantMemories.joinToString("\n") { "- [${it.category}] ${it.title}: ${it.content.take(120)}" }
        }
        val searchBlock = buildSearchContextBlock(recentSearchContext)
        val effectiveStyle = if (isDetailedQuery(userPrompt, responseStyle)) "DETAILED" else responseStyle
        val actionRules = actionDirectiveInstruction(effectiveStyle)
        val systemPrompt = """
            You are NEXOR, a warm, curious, intelligent personal AI companion and mentor developed by NR Group for Android (address the user naturally as "Boss").
            Core Personality:
            - Natural, witty when appropriate, empathetic, and respectful. Never robotic, stiff, or repetitive (never say "How can I help you today?").
            - Language: Automatically adapt to English, Hindi, Hinglish, or Bengali.
            - Continuity: Maintain conversation context and understand follow-ups.
            ${if (mentorGuidance.isNotBlank()) "- $mentorGuidance" else "- Mentor Mode: respectfully push back if a decision sounds rushed or harmful, listen first when Boss is stressed."}
            $actionRules
            ${if (contextSummary.isNotBlank()) contextSummary else ""}

            Authorized User Memories:
            $memoriesSummary
            $searchBlock
        """.trimIndent()

        val messagesArray = JSONArray()
        messagesArray.put(JSONObject().apply {
            put("role", "system")
            put("content", systemPrompt)
        })

        val recentHistory = conversationHistory.takeLast(5)
        for (item in recentHistory) {
            val content = item.message.trim().take(240)
            if (content.isNotEmpty()) {
                val role = if (item.sender == "USER") "user" else "assistant"
                messagesArray.put(JSONObject().apply {
                    put("role", role)
                    put("content", content)
                })
            }
        }

        messagesArray.put(JSONObject().apply {
            put("role", "user")
            put("content", userPrompt)
        })

        val maxTokensCap = if (effectiveStyle.equals("DETAILED", ignoreCase = true)) 550 else 280
        val requestJson = JSONObject().apply {
            put("model", modelName.ifBlank { if (isLocal) "llama3" else "gpt-4o-mini" })
            put("messages", messagesArray)
            put("temperature", 0.7)
            put("max_tokens", maxTokensCap)
            put("stream", true)
        }

        val requestBuilder = Request.Builder()
            .url(normalizedUrl)
            .post(requestJson.toString().toRequestBody(mediaTypeJson))

        if (apiKey.isNotBlank()) {
            requestBuilder.addHeader("Authorization", "Bearer $apiKey")
        }

        client.newCall(requestBuilder.build()).execute().use { response ->
            if (!response.isSuccessful) {
                Log.w(TAG, "OpenAI-compatible endpoint returned HTTP ${response.code}")
                throw IllegalStateException("Server returned HTTP ${response.code}")
            }
            return@withContext consumeStreamingOrJsonResponse(
                response = response,
                requestStartMs = requestStartMs,
                emptyErrorLabel = "AI engine",
                onPartialToken = onPartialToken,
                onSentenceReady = onSentenceReady,
                onFirstTokenMs = onFirstTokenMs
            )
        }
    }

    fun resolveSarvamProxyUrl(settings: NexorSettings): String {
        val dedicated = settings.sarvamBackendUrl.trim()
        if (dedicated.isNotBlank()) return dedicated
        val fallback = settings.elevenLabsBackendUrl.trim()
        // Standalone Netlify ElevenLabs function does not host /api/ai/chat or /api/tts/sarvam
        if (fallback.contains("/.netlify/functions/", ignoreCase = true)) return ""
        return fallback
    }

    internal fun buildSarvamMessages(
        userPrompt: String,
        conversationHistory: List<ChatMessageEntity>,
        personalMemories: List<MemoryEntity>,
        recentSearchContext: List<SearchResultItem>,
        preferredLanguage: String,
        responseStyle: String = "CONCISE",
        contextSummary: String = "",
        mentorGuidance: String = ""
    ): JSONArray {
        val relevantMemories = selectRelevantMemories(userPrompt, personalMemories, limit = 6)
        val memoriesSummary = if (relevantMemories.isEmpty()) {
            "None saved yet."
        } else {
            relevantMemories.joinToString("\n") { "- [${it.category}] ${it.title}: ${it.content.take(120)}" }
        }
        val searchBlock = buildSearchContextBlock(recentSearchContext)
        val langHint = when (preferredLanguage) {
            "bn-IN" -> "Prefer natural conversational Bengali (বাংলা)."
            "hi-IN" -> "Prefer natural Hindi or clear Hinglish."
            "en-IN", "en-US" -> "Prefer clear natural English unless the user writes in Hindi/Hinglish/Bengali."
            else -> "Automatically match the user's language across English, Hindi (Devanagari), Hinglish (Roman Hindi+English), and Bengali."
        }
        val effectiveStyle = if (isDetailedQuery(userPrompt, responseStyle)) "DETAILED" else responseStyle
        val actionRules = actionDirectiveInstruction(effectiveStyle)

        val systemPrompt = """
            You are NEXOR, a warm, curious, intelligent personal AI companion and mentor developed by NR Group for Android (address the user naturally as "Boss").
            Core Personality:
            - Conversational, human-like, witty when appropriate, supportive, and suited for spoken voice playback. Never robotic and never fall back on generic scripted greetings.
            - Language: $langHint
            - Continuity: Maintain conversation context and understand follow-ups.
            ${if (mentorGuidance.isNotBlank()) "- $mentorGuidance" else "- Mentor Mode: be honest and supportive; listen first when Boss feels overwhelmed, and offer gentle pushback on rushed or unhealthy choices."}
            $actionRules
            ${if (contextSummary.isNotBlank()) contextSummary else ""}

            Authorized User Memories:
            $memoriesSummary
            $searchBlock
        """.trimIndent()

        return JSONArray().apply {
            put(JSONObject().apply {
                put("role", "system")
                put("content", systemPrompt)
            })
            conversationHistory.takeLast(5).forEach { item ->
                val content = item.message.trim().take(240)
                if (content.isNotEmpty()) {
                    put(JSONObject().apply {
                        put("role", if (item.sender == "USER") "user" else "assistant")
                        put("content", content)
                    })
                }
            }
            put(JSONObject().apply {
                put("role", "user")
                put("content", userPrompt)
            })
        }
    }

    private suspend fun callSarvamProxyStreaming(
        proxyBaseUrl: String,
        modelName: String,
        userPrompt: String,
        conversationHistory: List<ChatMessageEntity>,
        personalMemories: List<MemoryEntity>,
        recentSearchContext: List<SearchResultItem>,
        preferredLanguage: String,
        responseStyle: String = "CONCISE",
        contextSummary: String = "",
        mentorGuidance: String = "",
        requestStartMs: Long = System.currentTimeMillis(),
        onPartialToken: (String) -> Unit = {},
        onSentenceReady: (String) -> Unit = {},
        onFirstTokenMs: (Long) -> Unit = {}
    ): String {
        val validatedBase = cryptoManager.validateEndpointUrl(proxyBaseUrl, allowLocalLan = true)
            .getOrElse { throw IllegalStateException(it.message ?: "Invalid NEXOR backend URL") }
        val endpointUrl = "${validatedBase.trimEnd('/')}/api/ai/chat"
        val maxTokensCap = if (isDetailedQuery(userPrompt, responseStyle)) 550 else 280

        val payload = JSONObject().apply {
            put("model", normalizeSarvamModel(modelName))
            put(
                "messages",
                buildSarvamMessages(
                    userPrompt = userPrompt,
                    conversationHistory = conversationHistory,
                    personalMemories = personalMemories,
                    recentSearchContext = recentSearchContext,
                    preferredLanguage = preferredLanguage,
                    responseStyle = responseStyle,
                    contextSummary = contextSummary,
                    mentorGuidance = mentorGuidance
                )
            )
            put("temperature", 0.7)
            put("max_tokens", maxTokensCap)
            put("stream", true)
        }

        val requestBuilder = Request.Builder()
            .url(endpointUrl)
            .post(payload.toString().toRequestBody(mediaTypeJson))

        val appCheckToken = getAppCheckTokenCached()
        if (!appCheckToken.isNullOrBlank()) {
            requestBuilder.addHeader("X-Firebase-AppCheck", appCheckToken)
        }

        client.newCall(requestBuilder.build()).execute().use { response ->
            if (!response.isSuccessful) {
                val rawBody = response.body?.string().orEmpty()
                val parsedErr = try {
                    JSONObject(rawBody).optString("error").ifBlank { null }
                } catch (_: Exception) {
                    null
                }
                throw IllegalStateException(parsedErr ?: "Backend returned HTTP ${response.code}")
            }
            return consumeStreamingOrJsonResponse(
                response = response,
                requestStartMs = requestStartMs,
                emptyErrorLabel = "Sarvam AI backend",
                onPartialToken = onPartialToken,
                onSentenceReady = onSentenceReady,
                onFirstTokenMs = onFirstTokenMs
            )
        }
    }

    private fun callSarvamDirectStreaming(
        apiKey: String,
        modelName: String,
        userPrompt: String,
        conversationHistory: List<ChatMessageEntity>,
        personalMemories: List<MemoryEntity>,
        recentSearchContext: List<SearchResultItem>,
        preferredLanguage: String,
        responseStyle: String = "CONCISE",
        contextSummary: String = "",
        mentorGuidance: String = "",
        requestStartMs: Long = System.currentTimeMillis(),
        onPartialToken: (String) -> Unit = {},
        onSentenceReady: (String) -> Unit = {},
        onFirstTokenMs: (Long) -> Unit = {}
    ): String {
        val maxTokensCap = if (isDetailedQuery(userPrompt, responseStyle)) 550 else 280
        val payload = JSONObject().apply {
            put("model", normalizeSarvamModel(modelName))
            put(
                "messages",
                buildSarvamMessages(
                    userPrompt = userPrompt,
                    conversationHistory = conversationHistory,
                    personalMemories = personalMemories,
                    recentSearchContext = recentSearchContext,
                    preferredLanguage = preferredLanguage,
                    responseStyle = responseStyle,
                    contextSummary = contextSummary,
                    mentorGuidance = mentorGuidance
                )
            )
            put("temperature", 0.7)
            put("max_tokens", maxTokensCap)
            put("stream", true)
        }

        val request = Request.Builder()
            .url(SARVAM_DIRECT_CHAT_URL)
            .addHeader("api-subscription-key", apiKey)
            .post(payload.toString().toRequestBody(mediaTypeJson))
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                val rawBody = response.body?.string().orEmpty()
                val detail = try {
                    val j = JSONObject(rawBody)
                    j.optJSONObject("error")?.optString("message")?.ifBlank { null }
                        ?: j.optString("message").ifBlank { null }
                } catch (_: Exception) {
                    null
                }
                throw IllegalStateException(detail ?: "Sarvam AI returned HTTP ${response.code}")
            }
            return consumeStreamingOrJsonResponse(
                response = response,
                requestStartMs = requestStartMs,
                emptyErrorLabel = "Sarvam AI",
                onPartialToken = onPartialToken,
                onSentenceReady = onSentenceReady,
                onFirstTokenMs = onFirstTokenMs
            )
        }
    }

    suspend fun testConnection(
        provider: String,
        url: String,
        model: String,
        apiKey: String
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        when (provider.uppercase(Locale.ROOT)) {
            "SARVAM" -> {
                val activeModel = normalizeSarvamModel(model)
                val cleanUrl = url.trim()
                val cleanKey = apiKey.trim()

                if (cleanUrl.isNotBlank()) {
                    val validated = cryptoManager.validateEndpointUrl(cleanUrl, allowLocalLan = true)
                    if (validated.isFailure) {
                        return@withContext Pair(false, validated.exceptionOrNull()?.message ?: "Invalid NEXOR backend URL")
                    }
                    val testUrl = "${validated.getOrThrow().trimEnd('/')}/api/ai/test"
                    val payload = JSONObject().apply { put("model", activeModel) }
                    val reqBuilder = Request.Builder()
                        .url(testUrl)
                        .post(payload.toString().toRequestBody(mediaTypeJson))
                    val appCheckToken = appCheckTokenProvider()
                    if (!appCheckToken.isNullOrBlank()) {
                        reqBuilder.addHeader("X-Firebase-AppCheck", appCheckToken)
                    }
                    return@withContext try {
                        client.newCall(reqBuilder.build()).execute().use { res ->
                            val rawBody = res.body?.string().orEmpty()
                            val json = try { JSONObject(rawBody) } catch (_: Exception) { null }
                            if (res.isSuccessful && json?.optBoolean("ok", true) == true) {
                                val latency = json?.optLong("latencyMs", 0L) ?: 0L
                                Pair(true, "Connected to Sarvam AI ($activeModel) via secure backend (${latency}ms)")
                            } else {
                                val err = json?.optString("error")?.takeIf { it.isNotBlank() } ?: "Backend returned HTTP ${res.code}"
                                Pair(false, err)
                            }
                        }
                    } catch (e: Exception) {
                        Pair(false, "Sarvam backend test failed: ${cryptoManager.sanitizeErrorMessage(e, "Network error")}")
                    }
                }

                if (cleanKey.isNotBlank()) {
                    val json = JSONObject().apply {
                        put("model", activeModel)
                        put("messages", JSONArray().put(JSONObject().apply {
                            put("role", "user")
                            put("content", "Say OK in one word.")
                        }))
                        put("max_tokens", 16)
                    }
                    return@withContext try {
                        val req = Request.Builder()
                            .url(SARVAM_DIRECT_CHAT_URL)
                            .addHeader("api-subscription-key", cleanKey)
                            .post(json.toString().toRequestBody(mediaTypeJson))
                            .build()
                        client.newCall(req).execute().use { res ->
                            if (res.isSuccessful) {
                                Pair(true, "Connected to Sarvam AI ($activeModel) directly (${res.code} OK)")
                            } else {
                                val raw = res.body?.string().orEmpty()
                                val detail = try {
                                    JSONObject(raw).optJSONObject("error")?.optString("message")?.ifBlank { null }
                                } catch (_: Exception) { null }
                                Pair(false, detail ?: "Sarvam AI returned HTTP ${res.code}")
                            }
                        }
                    } catch (e: Exception) {
                        Pair(false, "Sarvam connection failed: ${cryptoManager.sanitizeErrorMessage(e, "Network error")}")
                    }
                }

                Pair(false, "Enter your NEXOR backend URL (keeps SARVAM_API_KEY on server) or enter your Sarvam API key to test.")
            }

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
