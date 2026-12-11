package com.example.engine.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.data.local.entity.ChatMessageEntity
import com.example.data.local.entity.MemoryEntity
import com.example.data.model.PendingConfirmationAction
import com.example.data.repository.MemoryRepository
import com.example.engine.control.action.ActionRegistry
import com.example.engine.search.InternetSearchEngine
import com.example.engine.search.SearchResultItem
import com.example.security.NexorCryptoManager
import com.google.firebase.Firebase
import com.google.firebase.ai.FirebaseAI
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.FunctionCallPart
import com.google.firebase.ai.type.FunctionDeclaration
import com.google.firebase.ai.type.FunctionResponsePart
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import java.net.URI
import java.util.Locale

data class ToolExecutionFeedback(
    val success: Boolean,
    val summary: String,
    val actionId: String,
    val parameters: Map<String, String> = emptyMap(),
    val pendingConfirmation: PendingConfirmationAction? = null,
    val searchResultsJson: String? = null
)

interface GeminiToolExecutor {
    suspend fun executeTool(name: String, validatedArgs: Map<String, String>): ToolExecutionFeedback
}

data class GeminiTurnResult(
    val responseText: String,
    val actionId: String = "AI_QUERY",
    val actionParameters: Map<String, String> = emptyMap(),
    val pendingConfirmation: PendingConfirmationAction? = null,
    val searchResultsJson: String? = null,
    val isSuccess: Boolean = true,
    val errorMessage: String? = null
)

/**
 * Production Google Gemini Brain via Firebase AI Logic + App Check.
 *
 * - Routes exclusively through Firebase.ai (GenerativeBackend.googleAI()) with ZERO embedded API keys.
 * - Supports configurable Gemini 3.x / 4 models at runtime without rebuilding the APK.
 * - Streams responses for low-latency conversational UX.
 * - Executes strictly validated structured tool/function calls with confirmation gating on sensitive actions.
 * - Retries transient network/quota errors with exponential backoff and surfaces real errors transparently.
 */
class GeminiAiEngine(
    private val cryptoManager: NexorCryptoManager = NexorCryptoManager()
) {
    companion object {
        private const val TAG = "GeminiAiEngine"
        const val DEFAULT_MODEL = "gemini-3.8-flash"
        val SUPPORTED_MODELS = listOf(
            "gemini-3.8-flash",
            "gemini-3.5-flash-lite",
            "gemini-4-argon"
        )
        private const val CALL_TIMEOUT_MS = 60_000L
        private const val MAX_ATTEMPTS = 3

        val ALLOWED_SETTINGS = setOf(
            "MAIN", "WIFI", "BLUETOOTH", "BATTERY", "AIRPLANE",
            "NETWORK", "APPS", "ACCESSIBILITY", "NOTIFICATION", "SOUND", "DISPLAY"
        )
        val ALLOWED_PREFERENCES = setOf("dark_theme", "spoken_response", "speech_rate", "language")
        val ALLOWED_MEDIA_COMMANDS = setOf("PLAY", "PAUSE", "PLAY_PAUSE", "NEXT", "PREVIOUS", "STOP")
    }

    // Lazily initialized only when cloud inference is requested (never at app startup)
    private val firebaseAi: FirebaseAI by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI())
    }

    @Volatile
    private var cachedModelKey: String? = null

    @Volatile
    private var cachedModel: GenerativeModel? = null

    private fun normalizeModelName(raw: String?): String {
        val clean = raw?.trim().orEmpty()
        return when {
            clean.isBlank() -> DEFAULT_MODEL
            clean.startsWith("gemini-1.") || clean.startsWith("gemini-2.") -> DEFAULT_MODEL
            else -> clean
        }
    }

    internal fun isDetailedQuery(prompt: String, responseStyle: String): Boolean {
        if (responseStyle.equals("DETAILED", ignoreCase = true)) return true
        val lower = prompt.lowercase(Locale.ROOT)
        val detailKeywords = listOf(
            "explain", "detail", "detailed", "step by step", "how does", "how to", "why does",
            "compare", "difference", "write ", "code", "essay", "story", "list ", "plan ",
            "summarize", "summary", "samjhao", "vistar", "bataiye"
        )
        val wordCount = lower.split(Regex("\\s+")).count { it.isNotBlank() }
        return wordCount > 18 || detailKeywords.any { lower.contains(it) }
    }

    internal fun selectRelevantMemories(
        userPrompt: String,
        personalMemories: List<MemoryEntity>,
        limit: Int = 6
    ): List<MemoryEntity> {
        if (personalMemories.size <= limit) return personalMemories
        val keywords = userPrompt.lowercase(Locale.ROOT)
            .split(Regex("[^a-z0-9\\u0900-\\u09FF]+"))
            .filter { it.length > 2 }
            .toSet()
        if (keywords.isEmpty()) return personalMemories.take(limit)
        return personalMemories.sortedByDescending { mem ->
            val hay = "${mem.category} ${mem.title} ${mem.content}".lowercase(Locale.ROOT)
            keywords.count { hay.contains(it) }
        }.take(limit)
    }

    private fun buildSystemInstruction(
        userPrompt: String,
        personalMemories: List<MemoryEntity>,
        recentSearchContext: List<SearchResultItem>,
        preferredLanguage: String,
        responseStyle: String = "CONCISE",
        contextSummary: String = "",
        mentorGuidance: String = ""
    ): String {
        val relevantMemories = selectRelevantMemories(userPrompt, personalMemories, limit = 6)
        val memoriesSummary = if (relevantMemories.isEmpty()) {
            "None."
        } else {
            relevantMemories.joinToString("\n") {
                "- [${it.category}] ${it.title}: ${it.content.take(120)}"
            }
        }

        val searchSummary = if (recentSearchContext.isEmpty()) {
            "None."
        } else {
            recentSearchContext.take(3).mapIndexed { idx, item ->
                "${idx + 1}. ${item.title} (${item.source}) — ${item.description.take(120)} [${item.url}]"
            }.joinToString("\n")
        }

        val languageHint = when (preferredLanguage) {
            "bn-IN" -> "Respond naturally in Bengali (বাংলা) or natural Bengali-English."
            "hi-IN" -> "Prefer natural conversational Hindi/Hinglish when appropriate."
            "en-US" -> "Respond in clear, friendly English."
            else -> "Match the user's language naturally across English, Indian English, Hindi, Hinglish, and Bengali."
        }

        val detailed = isDetailedQuery(userPrompt, responseStyle)
        val styleHint = when {
            detailed -> "Provide thorough, well-structured explanations while keeping phrasing easy to listen to."
            responseStyle.equals("BALANCED", ignoreCase = true) ->
                "Keep replies clear and natural in 2-3 concise sentences unless more detail is requested."
            else -> "Keep responses warm, concise, and conversational (1-2 crisp sentences suited for spoken playback) unless detail is explicitly requested."
        }

        val mentorBlock = if (mentorGuidance.isNotBlank()) {
            "\nMentor Safeguards: $mentorGuidance. Never claim emotional certainty or diagnose mental health."
        } else {
            "\nMentor Mode: Be a warm, curious friend and trusted mentor; listen first if Boss is stressed, push back gently if a plan sounds rushed."
        }

        return """
            You are NEXOR, Boss's personal AI companion & mentor by NR Group on OPPO CPH2667 (wake phrase: "Hey NR").
            - Address the user naturally as "Boss" without overusing it. Sound human, sharp, witty when fitting — never robotic or repetitive ("How can I help you today?").
            - Understand English, Hindi, Hinglish, and Bengali. $languageHint
            - $styleHint
            - Use provided function tools for device actions, calendar/agenda, music, contacts, websites, Maps, alarms, reminders, time/date, web search, preferences, or dialer.
            - Never invent facts, URLs, events, or unseen image contents. Ask confirmation for sensitive actions (calls, messages, preferences).$mentorBlock
            ${if (contextSummary.isNotBlank()) "\n$contextSummary" else ""}
            Memories:
            $memoriesSummary
            Search Context:
            $searchSummary
        """.trimIndent()
    }

    private fun buildTools(): List<Tool> {
        val declarations = listOf(
            FunctionDeclaration(
                name = "open_app",
                description = "Opens an installed Android application on the phone (e.g., WhatsApp, YouTube, Camera, Settings, Chrome, Maps).",
                parameters = mapOf(
                    "app_name" to Schema.string("Application name to open, e.g. WhatsApp or YouTube")
                )
            ),
            FunctionDeclaration(
                name = "open_settings",
                description = "Opens a specific Android Settings screen.",
                parameters = mapOf(
                    "setting_type" to Schema.enumeration(
                        values = ALLOWED_SETTINGS.toList(),
                        description = "Target settings category"
                    )
                )
            ),
            FunctionDeclaration(
                name = "set_alarm",
                description = "Schedules an alarm clock for a 24-hour time.",
                parameters = mapOf(
                    "hour" to Schema.integer("Hour in 24-hour format (0 to 23)"),
                    "minute" to Schema.integer("Minute (0 to 59)"),
                    "label" to Schema.string("Optional short alarm label")
                ),
                optionalParameters = listOf("label")
            ),
            FunctionDeclaration(
                name = "create_reminder",
                description = "Saves a reminder in NEXOR's encrypted planner and opens Calendar if available.",
                parameters = mapOf(
                    "title" to Schema.string("Short reminder title"),
                    "time_hint" to Schema.string("Optional time or date description")
                ),
                optionalParameters = listOf("time_hint")
            ),
            FunctionDeclaration(
                name = "open_website",
                description = "Opens a public https:// or http:// website in the default browser.",
                parameters = mapOf(
                    "url" to Schema.string("Website URL or domain, e.g. https://wikipedia.org")
                )
            ),
            FunctionDeclaration(
                name = "dial_phone",
                description = "Prepares a phone dialer action after user confirmation. Requires explicit confirmation.",
                parameters = mapOf(
                    "contact_or_number" to Schema.string("Contact name or phone number")
                )
            ),
            FunctionDeclaration(
                name = "navigate_maps",
                description = "Starts turn-by-turn navigation or searches a place in Google Maps.",
                parameters = mapOf(
                    "destination" to Schema.string("Destination name or address")
                )
            ),
            FunctionDeclaration(
                name = "get_time_date",
                description = "Reads the device's current local time and calendar date.",
                parameters = emptyMap()
            ),
            FunctionDeclaration(
                name = "web_search",
                description = "Performs a live HTTPS internet search for current news, facts, products, or YouTube videos.",
                parameters = mapOf(
                    "query" to Schema.string("Search query keywords")
                )
            ),
            FunctionDeclaration(
                name = "save_user_preference",
                description = "Proposes saving a personal fact or preference into NEXOR's encrypted local memory (user confirmation required).",
                parameters = mapOf(
                    "title" to Schema.string("Short memory title"),
                    "content" to Schema.string("Preference or fact to remember")
                )
            ),
            FunctionDeclaration(
                name = "manage_preference",
                description = "Updates a supported local NEXOR assistant preference.",
                parameters = mapOf(
                    "preference" to Schema.enumeration(
                        values = ALLOWED_PREFERENCES.toList(),
                        description = "Preference key to update"
                    ),
                    "value" to Schema.string("New value: dark/light, on/off, speed float like 0.95, or language en-IN/hi-IN/bn-IN")
                )
            ),
            FunctionDeclaration(
                name = "play_music",
                description = "Searches and plays a song, artist, or playlist using the user's installed music app.",
                parameters = mapOf(
                    "query" to Schema.string("Song title, artist, or genre to play")
                )
            ),
            FunctionDeclaration(
                name = "media_control",
                description = "Controls active media playback on the phone.",
                parameters = mapOf(
                    "command" to Schema.enumeration(
                        values = ALLOWED_MEDIA_COMMANDS.toList(),
                        description = "Media transport command"
                    )
                )
            ),
            FunctionDeclaration(
                name = "find_contact",
                description = "Looks up a saved contact phone number if Contacts permission is granted.",
                parameters = mapOf(
                    "query" to Schema.string("Contact name to look up")
                )
            ),
            FunctionDeclaration(
                name = "get_agenda",
                description = "Reads the user's scheduled tasks, reminders, and Android Calendar events (when granted) for today, tomorrow, or this week.",
                parameters = mapOf(
                    "day_hint" to Schema.enumeration(
                        values = listOf("TODAY", "TOMORROW", "WEEK"),
                        description = "Target day or range"
                    )
                )
            )
        )
        return listOf(Tool.functionDeclarations(declarations))
    }

    private fun getOrCreateModel(
        modelName: String,
        systemInstructionText: String,
        enableTools: Boolean,
        maxOutputTokensLimit: Int = 700
    ): GenerativeModel {
        val key = "$modelName|$enableTools|$maxOutputTokensLimit|${cryptoManager.sha256(systemInstructionText)}"
        cachedModel?.let { existing ->
            if (cachedModelKey == key) return existing
        }

        val config = generationConfig {
            temperature = 0.7f
            maxOutputTokens = maxOutputTokensLimit
        }

        val created = firebaseAi.generativeModel(
            modelName = modelName,
            generationConfig = config,
            tools = if (enableTools) buildTools() else null,
            systemInstruction = content("system") { text(systemInstructionText) }
        )
        cachedModelKey = key
        cachedModel = created
        return created
    }

    /**
     * Strictly validates AI-generated tool/function arguments before any device action runs.
     * Rejects unwhitelisted tools, malformed URLs, out-of-range numbers, and control characters.
     */
    fun validateToolArguments(name: String, rawArgs: Map<String, String>): Result<Map<String, String>> {
        val cleanMap = rawArgs.mapValues { (_, v) ->
            v.replace(Regex("[\\u0000-\\u001F\\u007F]"), " ").trim().take(240)
        }
        return when (name) {
            "open_app" -> {
                val app = cleanMap["app_name"].orEmpty()
                if (app.isBlank()) Result.failure(IllegalArgumentException("Missing app_name"))
                else Result.success(mapOf("app_name" to app))
            }
            "open_settings" -> {
                val type = cleanMap["setting_type"].orEmpty().uppercase(Locale.ROOT)
                val resolved = if (type in ALLOWED_SETTINGS) type else "MAIN"
                Result.success(mapOf("setting_type" to resolved))
            }
            "set_alarm" -> {
                val hour = cleanMap["hour"]?.toIntOrNull()
                val minute = cleanMap["minute"]?.toIntOrNull() ?: 0
                if (hour == null || hour !in 0..23 || minute !in 0..59) {
                    Result.failure(IllegalArgumentException("Invalid alarm time (hour=$hour, minute=$minute)"))
                } else {
                    Result.success(
                        mapOf(
                            "hour" to hour.toString(),
                            "minute" to minute.toString(),
                            "label" to (cleanMap["label"]?.ifBlank { "NEXOR Alarm" } ?: "NEXOR Alarm")
                        )
                    )
                }
            }
            "create_reminder" -> {
                val title = cleanMap["title"].orEmpty()
                if (title.isBlank()) Result.failure(IllegalArgumentException("Missing reminder title"))
                else Result.success(mapOf("title" to title, "time_hint" to cleanMap["time_hint"].orEmpty()))
            }
            "open_website" -> {
                val raw = cleanMap["url"].orEmpty()
                val lowerRaw = raw.lowercase(Locale.ROOT)
                val hasSchemePrefix = lowerRaw.contains("://") || Regex("^[a-z][a-z0-9+.-]*:").containsMatchIn(lowerRaw)
                if (hasSchemePrefix && !lowerRaw.startsWith("https://") && !lowerRaw.startsWith("http://")) {
                    return Result.failure(IllegalArgumentException("Only http/https URLs are permitted"))
                }
                val normalized = if (raw.isNotBlank() && !raw.contains("://")) "https://$raw" else raw
                val lower = normalized.lowercase(Locale.ROOT)
                if (!lower.startsWith("https://") && !lower.startsWith("http://")) {
                    Result.failure(IllegalArgumentException("Only http/https URLs are permitted"))
                } else {
                    val parsed = try { URI(normalized) } catch (_: Exception) { null }
                    if (parsed?.host.isNullOrBlank()) Result.failure(IllegalArgumentException("Malformed website URL"))
                    else Result.success(mapOf("url" to normalized))
                }
            }
            "dial_phone" -> {
                val target = cleanMap["contact_or_number"].orEmpty()
                if (target.isBlank()) Result.failure(IllegalArgumentException("Missing contact_or_number"))
                else Result.success(mapOf("contact_or_number" to target))
            }
            "navigate_maps" -> {
                val dest = cleanMap["destination"].orEmpty()
                if (dest.isBlank()) Result.failure(IllegalArgumentException("Missing destination"))
                else Result.success(mapOf("destination" to dest))
            }
            "get_time_date" -> Result.success(emptyMap())
            "web_search" -> {
                val query = cleanMap["query"].orEmpty()
                if (query.isBlank()) Result.failure(IllegalArgumentException("Missing search query"))
                else Result.success(mapOf("query" to query))
            }
            "save_user_preference" -> {
                val title = cleanMap["title"].orEmpty().ifBlank { "Preference" }
                val content = cleanMap["content"].orEmpty()
                if (content.isBlank()) Result.failure(IllegalArgumentException("Missing preference content"))
                else Result.success(mapOf("title" to title, "content" to content))
            }
            "manage_preference" -> {
                val pref = cleanMap["preference"].orEmpty().lowercase(Locale.ROOT)
                val value = cleanMap["value"].orEmpty()
                if (pref !in ALLOWED_PREFERENCES || value.isBlank()) {
                    Result.failure(IllegalArgumentException("Unsupported preference update '$pref'"))
                } else {
                    Result.success(mapOf("preference" to pref, "value" to value))
                }
            }
            "play_music" -> {
                val query = cleanMap["query"].orEmpty()
                Result.success(mapOf("query" to query))
            }
            "media_control" -> {
                val cmd = cleanMap["command"].orEmpty().uppercase(Locale.ROOT)
                if (cmd !in ALLOWED_MEDIA_COMMANDS) {
                    Result.failure(IllegalArgumentException("Unsupported media command '$cmd'"))
                } else {
                    Result.success(mapOf("command" to cmd))
                }
            }
            "find_contact" -> {
                val query = cleanMap["query"].orEmpty()
                if (query.isBlank()) Result.failure(IllegalArgumentException("Missing contact name"))
                else Result.success(mapOf("query" to query))
            }
            "get_agenda" -> {
                val hint = cleanMap["day_hint"].orEmpty().uppercase(Locale.ROOT).let {
                    if (it in setOf("TODAY", "TOMORROW", "WEEK")) it else "TODAY"
                }
                Result.success(mapOf("day_hint" to hint))
            }
            else -> Result.failure(IllegalArgumentException("Unknown or disallowed tool: $name"))
        }
    }

    suspend fun generateTurnWithTools(
        userPrompt: String,
        conversationHistory: List<ChatMessageEntity>,
        personalMemories: List<MemoryEntity>,
        recentSearchContext: List<SearchResultItem> = emptyList(),
        modelName: String = DEFAULT_MODEL,
        preferredLanguage: String = "AUTO",
        responseStyle: String = "CONCISE",
        contextSummary: String = "",
        mentorGuidance: String = "",
        toolExecutor: GeminiToolExecutor? = null,
        onPartialToken: (String) -> Unit = {},
        onSentenceReady: (String) -> Unit = {},
        onFirstTokenLatencyMs: (Long) -> Unit = {}
    ): GeminiTurnResult = withContext(Dispatchers.IO) {
        val requestStartMs = System.currentTimeMillis()
        var firstTokenReported = false
        val activeModelName = normalizeModelName(modelName)
        val systemText = buildSystemInstruction(
            userPrompt = userPrompt,
            personalMemories = personalMemories,
            recentSearchContext = recentSearchContext,
            preferredLanguage = preferredLanguage,
            responseStyle = responseStyle,
            contextSummary = contextSummary,
            mentorGuidance = mentorGuidance
        )
        val maxOutputCap = if (isDetailedQuery(userPrompt, responseStyle)) 700 else 280
        val model = getOrCreateModel(
            modelName = activeModelName,
            systemInstructionText = systemText,
            enableTools = toolExecutor != null,
            maxOutputTokensLimit = maxOutputCap
        )

        val historyContents = conversationHistory
            .filter { it.message.isNotBlank() }
            .takeLast(5)
            .map { msg ->
                val role = if (msg.sender == "USER") "user" else "model"
                content(role) { text(msg.message.take(280)) }
            }

        try {
            val result = retryWithExponentialBackoff(
                maxAttempts = MAX_ATTEMPTS,
                initialDelayMs = 600L
            ) {
                withTimeout(CALL_TIMEOUT_MS) {
                    val chat = model.startChat(history = historyContents)
                    val streamedBuilder = StringBuilder()
                    var detectedFunctionCalls: List<FunctionCallPart> = emptyList()
                    val sentenceEmitter = StreamingSentenceEmitter { sentence, _ ->
                        onSentenceReady(sentence)
                    }

                    chat.sendMessageStream(userPrompt).collect { chunk ->
                        val chunkCalls = chunk.functionCalls
                        if (chunkCalls.isNotEmpty()) {
                            detectedFunctionCalls = detectedFunctionCalls + chunkCalls
                        }
                        val chunkText = chunk.text.orEmpty()
                        if (chunkText.isNotEmpty()) {
                            if (!firstTokenReported) {
                                firstTokenReported = true
                                onFirstTokenLatencyMs(System.currentTimeMillis() - requestStartMs)
                            }
                            streamedBuilder.append(chunkText)
                            onPartialToken(streamedBuilder.toString())
                            if (detectedFunctionCalls.isEmpty()) {
                                sentenceEmitter.onDelta(chunkText)
                            }
                        }
                    }

                    if (detectedFunctionCalls.isNotEmpty() && toolExecutor != null) {
                        val firstCall = detectedFunctionCalls.first()
                        val rawArgs = firstCall.args.mapValues { (_, elem) ->
                            when (elem) {
                                is JsonPrimitive -> elem.contentOrNull ?: elem.intOrNull?.toString() ?: elem.booleanOrNull?.toString() ?: elem.toString()
                                else -> elem.toString()
                            }
                        }

                        val validation = validateToolArguments(firstCall.name, rawArgs)
                        if (validation.isFailure) {
                            val reason = validation.exceptionOrNull()?.message ?: "Invalid tool arguments"
                            return@withTimeout GeminiTurnResult(
                                responseText = "I couldn't run that action safely: $reason.",
                                actionId = "TOOL_VALIDATION_BLOCKED",
                                isSuccess = false,
                                errorMessage = reason
                            )
                        }

                        val feedback = toolExecutor.executeTool(firstCall.name, validation.getOrThrow())

                        // If sensitive action requires explicit user confirmation, surface immediately
                        if (feedback.pendingConfirmation != null) {
                            return@withTimeout GeminiTurnResult(
                                responseText = feedback.summary,
                                actionId = feedback.actionId,
                                actionParameters = feedback.parameters,
                                pendingConfirmation = feedback.pendingConfirmation,
                                searchResultsJson = feedback.searchResultsJson,
                                isSuccess = true
                            )
                        }

                        // Feed structured tool execution result back into Gemini so it speaks naturally
                        val toolResultJson = buildJsonObject {
                            put("success", feedback.success)
                            put("summary", feedback.summary)
                        }
                        val functionResponseContent = content("function") {
                            part(FunctionResponsePart(firstCall.name, toolResultJson, firstCall.id))
                        }

                        sentenceEmitter.reset()
                        val finalStreamBuilder = StringBuilder()
                        chat.sendMessageStream(functionResponseContent).collect { chunk ->
                            val t = chunk.text.orEmpty()
                            if (t.isNotEmpty()) {
                                if (!firstTokenReported) {
                                    firstTokenReported = true
                                    onFirstTokenLatencyMs(System.currentTimeMillis() - requestStartMs)
                                }
                                finalStreamBuilder.append(t)
                                onPartialToken(finalStreamBuilder.toString())
                                sentenceEmitter.onDelta(t)
                            }
                        }

                        val finalText = finalStreamBuilder.toString().trim().ifBlank { feedback.summary }
                        if (finalStreamBuilder.isNotBlank()) {
                            sentenceEmitter.flushRemaining()
                        } else if (feedback.summary.isNotBlank()) {
                            onSentenceReady(feedback.summary)
                        }
                        return@withTimeout GeminiTurnResult(
                            responseText = finalText,
                            actionId = feedback.actionId,
                            actionParameters = feedback.parameters,
                            searchResultsJson = feedback.searchResultsJson,
                            isSuccess = feedback.success
                        )
                    }

                    val textOut = streamedBuilder.toString().trim()
                    if (textOut.isBlank()) {
                        throw IllegalStateException("Gemini returned an empty response.")
                    }
                    sentenceEmitter.flushRemaining()
                    GeminiTurnResult(responseText = textOut, isSuccess = true)
                }
            }
            result
        } catch (e: CancellationException) {
            throw e
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Gemini request timed out after ${CALL_TIMEOUT_MS}ms", e)
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Firebase AI Logic generation failed: ${cryptoManager.sanitizeErrorMessage(e)}", e)
            throw e
        }
    }

    suspend fun generateResponse(
        userPrompt: String,
        conversationHistory: List<ChatMessageEntity>,
        personalMemories: List<MemoryEntity>,
        recentSearchContext: List<SearchResultItem> = emptyList(),
        modelName: String = DEFAULT_MODEL,
        preferredLanguage: String = "AUTO",
        responseStyle: String = "CONCISE",
        contextSummary: String = "",
        mentorGuidance: String = ""
    ): String {
        val turn = generateTurnWithTools(
            userPrompt = userPrompt,
            conversationHistory = conversationHistory,
            personalMemories = personalMemories,
            recentSearchContext = recentSearchContext,
            modelName = modelName,
            preferredLanguage = preferredLanguage,
            responseStyle = responseStyle,
            contextSummary = contextSummary,
            mentorGuidance = mentorGuidance
        )
        return turn.responseText
    }

    suspend fun analyzeWhatsAppImage(
        bitmap: Bitmap,
        senderName: String,
        userQuestion: String = "",
        preferredTone: String = "FRIENDLY",
        modelName: String = DEFAULT_MODEL
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val activeModel = normalizeModelName(modelName)
        val promptText = buildString {
            append("You are NEXOR, Boss's personal AI companion. ")
            append("Boss received this photo${if (senderName.isNotBlank()) " from $senderName" else ""} and asked you to inspect it. ")
            if (userQuestion.isNotBlank()) {
                append("Boss's request: \"$userQuestion\". ")
            }
            append("1. Describe accurately what is clearly visible in 1-2 short sentences (never guess or fabricate details you cannot see). ")
            append("2. Suggest ONE short, natural, human WhatsApp reply in $preferredTone tone.")
        }
        try {
            val response = withTimeout(30_000L) {
                val visionModel = firebaseAi.generativeModel(activeModel)
                visionModel.generateContent(
                    content {
                        image(bitmap)
                        text(promptText)
                    }
                )
            }
            val text = response.text?.trim().orEmpty()
            if (text.isNotBlank()) {
                Pair(true, text)
            } else {
                Pair(false, "I could read the image file, Boss, but Gemini didn't return a description.")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val safe = cryptoManager.sanitizeErrorMessage(e, "Image analysis failed")
            Log.e(TAG, "analyzeWhatsAppImage failed: $safe", e)
            Pair(false, "I opened the selected photo, Boss, but couldn't analyze it online right now ($safe).")
        }
    }

    suspend fun testFirebaseAiConnection(modelName: String = DEFAULT_MODEL): Pair<Boolean, String> =
        withContext(Dispatchers.IO) {
            val activeModel = normalizeModelName(modelName)
            try {
                val response = withTimeout(25_000L) {
                    val probeModel = firebaseAi.generativeModel(activeModel)
                    probeModel.generateContent("Respond with OK.")
                }
                val text = response.text?.trim().orEmpty()
                if (text.isNotBlank()) {
                    Pair(true, "Firebase AI Logic connected ($activeModel) with App Check attestation.")
                } else {
                    Pair(false, "Firebase AI returned an empty response for $activeModel.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: TimeoutCancellationException) {
                Pair(false, "Firebase AI verification timed out after 25s. Check network connectivity.")
            } catch (e: Exception) {
                val safeMsg = cryptoManager.sanitizeErrorMessage(e, "Firebase AI verification failed")
                Log.e(TAG, "Firebase AI testConnection error: $safeMsg", e)
                Pair(false, "Firebase AI error: $safeMsg")
            }
        }

    internal suspend fun <T> retryWithExponentialBackoff(
        maxAttempts: Int = MAX_ATTEMPTS,
        initialDelayMs: Long = 600L,
        factor: Double = 2.0,
        block: suspend () -> T
    ): T {
        var currentDelay = initialDelayMs
        var attempt = 0
        while (true) {
            try {
                return block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                attempt++
                if (attempt >= maxAttempts || !isTransientError(e)) {
                    throw e
                }
                Log.w(TAG, "Transient Gemini error on attempt $attempt/$maxAttempts; retrying in ${currentDelay}ms")
                delay(currentDelay)
                currentDelay = (currentDelay * factor).toLong().coerceAtMost(5_000L)
            }
        }
    }

    internal fun isTransientError(e: Exception): Boolean {
        val msg = e.message?.lowercase(Locale.ROOT).orEmpty()
        // Never retry App Check 403 / permission denied / invalid argument errors
        if (msg.contains("app check") || msg.contains("403") || msg.contains("permission_denied") || msg.contains("invalid")) {
            return false
        }
        return msg.contains("timeout") ||
            msg.contains("429") ||
            msg.contains("quota") ||
            msg.contains("unavailable") ||
            msg.contains("503") ||
            msg.contains("500") ||
            msg.contains("network") ||
            msg.contains("reset") ||
            e is java.io.IOException
    }
}
