package com.example.engine.ai

import android.util.Log
import com.example.BuildConfig
import com.example.data.local.entity.ChatMessageEntity
import com.example.data.local.entity.MemoryEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class GeminiAiEngine {
    private val TAG = "GeminiAiEngine"

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    suspend fun generateResponse(
        userPrompt: String,
        conversationHistory: List<ChatMessageEntity>,
        personalMemories: List<MemoryEntity>,
        customApiKey: String? = null
    ): String = withContext(Dispatchers.IO) {
        val apiKey = when {
            !customApiKey.isNullOrBlank() -> customApiKey.trim()
            BuildConfig.GEMINI_API_KEY.isNotBlank() && BuildConfig.GEMINI_API_KEY != "MY_GEMINI_API_KEY" -> BuildConfig.GEMINI_API_KEY
            else -> ""
        }

        if (apiKey.isBlank()) {
            throw IllegalStateException("API_KEY_MISSING")
        }

        // Build system context with personal memories and NR Group guidelines
        val memoriesSummary = personalMemories.joinToString("\n") { "- [${it.category}] ${it.title}: ${it.content}" }
        val systemInstruction = """
            You are NEXOR, a personal voice-controlled AI assistant created and engineered by NR Group for the registered device owner.
            Tagline: "Your Voice. Your Phone. Your Assistant."
            Primary phone device: OPPO CPH2639.
            
            Key Rules:
            1. Speak conversationally, naturally, concisely, and with executive clarity.
            2. Fully understand English, Hindi, and natural everyday Hinglish (e.g., "Mera WhatsApp check karo", "Aaj ka mausam kaisa hai?").
            3. When answering in Hindi or Hinglish, speak colloquially yet professionally as a trusted executive assistant.
            4. Keep answers brief (1-3 sentences) because your response will be read aloud through text-to-speech. Avoid markdown bullets or symbols that sound awkward in speech.
            5. Personal Memory Context:
            $memoriesSummary
            
            6. Project VYBE & NR Group:
            - If asked about VYBE, refer to the owner's project information (exclusive NR Group platform initiative). Never invent fictitious details.
            - If asked who you are, identify proudly as NEXOR, personal AI assistant developed by NR Group.
        """.trimIndent()

        val contentsArray = JSONArray()

        // Include recent conversation turns for context
        val recentHistory = conversationHistory.takeLast(6)
        for (item in recentHistory) {
            val role = if (item.sender == "USER") "user" else "model"
            contentsArray.put(
                JSONObject().apply {
                    put("role", role)
                    put("parts", JSONArray().put(JSONObject().put("text", item.message)))
                }
            )
        }

        // Add current user prompt
        contentsArray.put(
            JSONObject().apply {
                put("role", "user")
                put("parts", JSONArray().put(JSONObject().put("text", userPrompt)))
            }
        )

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
        var lastError: Exception? = null

        val mediaType = "application/json; charset=utf-8".toMediaType()
        val body = rootJson.toString().toRequestBody(mediaType)

        for (modelName in models) {
            val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$modelName:generateContent?key=$apiKey"
            val request = Request.Builder()
                .url(endpoint)
                .post(body)
                .build()

            try {
                client.newCall(request).execute().use { response ->
                    val responseBody = response.body?.string() ?: ""
                    if (!response.isSuccessful) {
                        Log.w(TAG, "Gemini model $modelName returned error: ${response.code} $responseBody")
                        lastError = Exception("API Error: ${response.code}")
                        return@use // Try next model in list
                    }

                    val jsonResponse = JSONObject(responseBody)
                    val candidates = jsonResponse.optJSONArray("candidates")
                    if (candidates != null && candidates.length() > 0) {
                        val firstCandidate = candidates.getJSONObject(0)
                        val content = firstCandidate.optJSONObject("content")
                        val parts = content?.optJSONArray("parts")
                        if (parts != null && parts.length() > 0) {
                            return@withContext parts.getJSONObject(0).optString("text", "I'm here.")
                        }
                    }
                    return@withContext "I'm ready for your command."
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed calling model $modelName: ${e.message}")
                lastError = e
            }
        }

        throw lastError ?: Exception("Unable to reach Gemini AI service.")
    }
}
