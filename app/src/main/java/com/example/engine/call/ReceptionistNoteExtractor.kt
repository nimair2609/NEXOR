package com.example.engine.call

import com.example.data.repository.CallScriptSection
import com.example.data.repository.CallScriptTemplate
import com.example.data.repository.NexorSettings
import com.example.engine.ai.MultiProviderAiEngine
import org.json.JSONObject
import java.util.Locale

data class ReceptionistTurn(
    val speaker: String, // "CALLER" or "NEXOR"
    val text: String,
    val timestampMs: Long = System.currentTimeMillis()
)

data class EmergencyEscalationResult(
    val isEmergency: Boolean,
    val severity: String, // CRITICAL, HIGH, NONE
    val matchedSignals: List<String>,
    val reasonSummary: String
)

data class StructuredReceptionistNote(
    val callerName: String,
    val phoneNumber: String,
    val callDateMs: Long,
    val durationSeconds: Long,
    val reasonForCalling: String,
    val conversationSummary: String,
    val discussionPoints: String,
    val callerRequests: String,
    val datesAndDeadlines: String,
    val commitmentsMade: String,
    val followUpActions: String,
    val urgency: String, // LOW, MEDIUM, HIGH, CRITICAL
    val recordingConsentStatus: String, // GRANTED, DECLINED, NOT_ASKED
    val verbatimTranscript: String // Strictly empty unless recordingConsentStatus == "GRANTED"
)

enum class OwnerVoiceDecision {
    ANSWER_MYSELF,
    NEXOR_HANDLE,
    DECLINE,
    UNKNOWN
}

enum class ConsentDecision {
    GRANTED,
    DECLINED,
    UNKNOWN
}

enum class YesNoDecision {
    YES,
    NO,
    UNKNOWN
}

/**
 * Natural-language & JSON extraction engine for NEXOR AI Call Receptionist.
 * Enforces strict zero-fabrication rules: never invents dates, commitments, or caller statements
 * that were not explicitly spoken during the session.
 */
object ReceptionistNoteExtractor {

    fun parseOwnerVoiceDecision(utterance: String): OwnerVoiceDecision {
        val clean = utterance.lowercase(Locale.ROOT).trim()
        if (clean.isBlank()) return OwnerVoiceDecision.UNKNOWN
        return when {
            clean.contains("decline") || clean.contains("reject") || clean.contains("hang up") ||
                clean.contains("disconnect") || clean.contains("kaat do") || clean.contains("mat uthao") ->
                OwnerVoiceDecision.DECLINE
            clean.contains("nexor") || clean.contains("you handle") || clean.contains("handle the call") ||
                clean.contains("handle it") || clean.contains("tum uthao") || clean.contains("sambhal") ||
                clean.contains("ai handle") ->
                OwnerVoiceDecision.NEXOR_HANDLE
            clean.contains("answer myself") || clean.contains("i'll answer") || clean.contains("i will answer") ||
                clean.contains("pick up") || clean.contains("let me") || clean.contains("main baat") ||
                clean.contains("myself") || clean == "answer" ->
                OwnerVoiceDecision.ANSWER_MYSELF
            else -> OwnerVoiceDecision.UNKNOWN
        }
    }

    fun parseRecordingConsent(utterance: String): ConsentDecision {
        val clean = utterance.lowercase(Locale.ROOT).trim()
        if (clean.isBlank()) return ConsentDecision.UNKNOWN
        return when {
            clean.contains("don't record") || clean.contains("do not record") ||
                clean.contains("no transcript") || clean.contains("mat record") ||
                clean.contains("decline") || clean == "no" || clean.startsWith("no,") ||
                clean.contains("nahi") || clean.contains("privacy") ->
                ConsentDecision.DECLINED
            clean.contains("yes") || clean.contains("sure") || clean.contains("okay") ||
                clean == "ok" || clean.contains("go ahead") || clean.contains("fine") ||
                clean.contains("haan") || clean.contains("theek") || clean.contains("consent") ||
                clean.contains("allowed") ->
                ConsentDecision.GRANTED
            else -> ConsentDecision.UNKNOWN
        }
    }

    fun parseYesNo(utterance: String): YesNoDecision {
        val clean = utterance.lowercase(Locale.ROOT).trim()
        if (clean.isBlank()) return YesNoDecision.UNKNOWN
        return when {
            clean.startsWith("no") || clean.contains("don't") || clean.contains("not now") ||
                clean.contains("later") || clean.contains("nahi") || clean.contains("rehne do") ->
                YesNoDecision.NO
            clean.startsWith("yes") || clean.contains("yeah") || clean.contains("please") ||
                clean.contains("read it") || clean.contains("haan") || clean.contains("sunao") ||
                clean.contains("batao") || clean.contains("sure") ->
                YesNoDecision.YES
            else -> YesNoDecision.UNKNOWN
        }
    }

    fun detectLanguageCode(text: String, preferred: String): String {
        val pref = preferred.uppercase(Locale.ROOT)
        if (pref == "HI-IN" || pref == "HINDI") return "hi-IN"
        if (pref == "EN-IN" || pref == "ENGLISH") return "en-IN"
        val hasDevanagari = text.any { it in '\u0900'..'\u097F' }
        val lower = text.lowercase(Locale.ROOT)
        val hinglishWords = listOf("hai", "haan", "nahi", "karo", "batao", "kal", "aaj", "baat", "baje", "bolna")
        val isHinglish = hasDevanagari || lower.split(Regex("\\s+")).any { it in hinglishWords }
        return if (hasDevanagari) "hi-IN" else if (isHinglish) "en-IN" else "en-IN"
    }

    fun generateLocalReceptionistReply(
        callerText: String,
        priorTurns: List<ReceptionistTurn>,
        ownerName: String,
        preferredLanguage: String
    ): String {
        val clean = callerText.lowercase(Locale.ROOT).trim()
        val lowerWords = clean.split(Regex("\\s+"))
        val isHinglish = preferredLanguage.equals("HINGLISH", ignoreCase = true) ||
            preferredLanguage.equals("HI-IN", ignoreCase = true) ||
            callerText.any { it in '\u0900'..'\u097F' } ||
            lowerWords.any { it in setOf("hai", "haan", "nahi", "kal", "aaj", "baje", "baat", "bol", "karna", "milega") }

        val callerTurns = priorTurns.filter { it.speaker == "CALLER" }.map { it.text.lowercase(Locale.ROOT) }
        val hasTimeOrDate = callerTurns.any { containsTimeOrDateHint(it) } || containsTimeOrDateHint(clean)

        return when {
            clean.contains("thank") || clean.contains("bye") || clean.contains("that's all") ||
                clean.contains("dhanyawad") || clean.contains("shukriya") || clean.contains("bas itna") -> {
                if (isHinglish) {
                    "Shukriya! Maine aapka message $ownerName ke conversation note mein save kar liya hai. Aapka din shubh ho."
                } else {
                    "Thank you! I've included everything in the conversation note for $ownerName. Have a great day."
                }
            }
            (clean.contains("meeting") || clean.contains("appointment") || clean.contains("schedule") || clean.contains("call back")) && !hasTimeOrDate -> {
                if (isHinglish) {
                    "Bilkul, main $ownerName ko bata dunga. Kya aap bata sakte hain ki kaunsa samay ya tareekh aapke liye theek rahegi?"
                } else {
                    "Certainly. Could you please tell me what time or date you would prefer for $ownerName?"
                }
            }
            containsTimeOrDateHint(clean) || containsAmountHint(clean) -> {
                if (isHinglish) {
                    "Theek hai, maine woh samay aur details $ownerName ke note mein likh li hain. Kya kuch aur jankari jodni hai?"
                } else {
                    "Thank you. I'll include that in the conversation note for $ownerName. Is there anything else you'd like me to pass along?"
                }
            }
            clean.contains("urgent") || clean.contains("emergency") || clean.contains("asap") || clean.contains("jaldi") -> {
                if (isHinglish) {
                    "Main samajh gaya ki yeh urgent hai. Main ise high priority mark karke $ownerName ko turant notify karunga. Kripya short details bata dein."
                } else {
                    "I understand this is urgent. I'm flagging this as high priority for $ownerName right away. Please share any key details I should include."
                }
            }
            else -> {
                if (isHinglish) {
                    "Ji, maine note kar liya hai. Kya iske baare mein koi specific deadline ya follow-up request hai jo main Boss ko bataun?"
                } else {
                    "Got it, I've noted that down. Could you share any deadline, amount, or specific follow-up action $ownerName should take?"
                }
            }
        }
    }

    fun classifyLiveEmergency(
        callerText: String,
        priorTurns: List<ReceptionistTurn> = emptyList()
    ): EmergencyEscalationResult {
        val recentCallerText = (priorTurns.filter { it.speaker == "CALLER" }.map { it.text } + callerText)
            .joinToString(" ")
            .lowercase(Locale.ROOT)
            .trim()
        val currentLower = callerText.lowercase(Locale.ROOT).trim()

        val criticalSignals = listOf(
            "hospital", "accident", "ambulance", "icu", "bleeding", "injured",
            "heart attack", "unconscious", "fire", "police", "medical emergency",
            "serious emergency", "life threatening", "collapsed", "er "
        )
        val highSignals = listOf(
            "emergency", "urgent", "immediately", "asap", "right now", "jaldi",
            "turant", "bahut zaroori", "critical", "transfer me", "connect me to boss",
            "speak to nimai", "deadline today", "server down", "outage"
        )

        val matchedCritical = criticalSignals.filter { currentLower.contains(it) || recentCallerText.contains(it) }
        if (matchedCritical.isNotEmpty()) {
            return EmergencyEscalationResult(
                isEmergency = true,
                severity = "CRITICAL",
                matchedSignals = matchedCritical,
                reasonSummary = "Critical urgency signal detected (${matchedCritical.take(3).joinToString(", ")}): ${callerText.take(120)}"
            )
        }

        val matchedHigh = highSignals.filter { currentLower.contains(it) }
        if (matchedHigh.isNotEmpty()) {
            return EmergencyEscalationResult(
                isEmergency = true,
                severity = "HIGH",
                matchedSignals = matchedHigh,
                reasonSummary = "Urgent caller escalation (${matchedHigh.take(3).joinToString(", ")}): ${callerText.take(120)}"
            )
        }

        return EmergencyEscalationResult(
            isEmergency = false,
            severity = "NONE",
            matchedSignals = emptyList(),
            reasonSummary = ""
        )
    }

    suspend fun generateAiReceptionistReply(
        callerText: String,
        priorTurns: List<ReceptionistTurn>,
        ownerName: String,
        settings: NexorSettings,
        aiEngine: MultiProviderAiEngine?,
        scriptTemplate: CallScriptTemplate? = null,
        isEmergencyTurn: Boolean = false
    ): String {
        val clean = callerText.lowercase(Locale.ROOT).trim()
        val templateHint = when {
            isEmergencyTurn && scriptTemplate != null -> scriptTemplate.render(
                section = CallScriptSection.EMERGENCY,
                ownerName = ownerName,
                callerName = "there"
            )
            (clean.contains("thank") || clean.contains("bye") || clean.contains("that's all")) && scriptTemplate != null ->
                scriptTemplate.render(CallScriptSection.CLOSING, ownerName = ownerName, callerName = "there")
            else -> null
        }

        val fallback = if (!templateHint.isNullOrBlank()) {
            templateHint
        } else {
            generateLocalReceptionistReply(
                callerText = callerText,
                priorTurns = priorTurns,
                ownerName = ownerName,
                preferredLanguage = settings.aiCallLanguage
            )
        }

        if (!settings.aiCallCloudProcessingAllowed || aiEngine == null) {
            return fallback
        }

        val transcriptWindow = priorTurns.takeLast(6).joinToString("\n") { "${it.speaker}: ${it.text}" }
        val scriptGuidance = scriptTemplate?.let { tpl ->
            """
            Active Call Script Profile: ${tpl.profileDisplayName} (${tpl.companyName})
            - Unavailable style: "${tpl.render(CallScriptSection.UNAVAILABLE, ownerName, "Caller")}"
            - General questions guidance: "${tpl.render(CallScriptSection.GENERAL_QUESTIONS, ownerName, "Caller")}"
            - Emergency guidance: "${tpl.render(CallScriptSection.EMERGENCY, ownerName, "Caller")}"
            Adapt the tone and facts naturally from this script without sounding robotic.
            """.trimIndent()
        }.orEmpty()

        val prompt = """
            You are NEXOR, the AI phone receptionist assisting $ownerName (referred to as Boss internally, but refer to him politely as "$ownerName" with callers).
            Strict rules:
            - Clearly remain an AI assistant; NEVER pretend to be $ownerName.
            - NEVER make unauthorized commitments, promises, approvals, financial agreements, or OTP disclosures.
            - Ask concise, polite follow-up questions (1-2 sentences) to clarify reason for calling, preferred time/date, amounts, urgency, and requests.
            - Respond naturally in the caller's language (English, Hindi, or Hinglish).
            - Never invent details.
            $scriptGuidance

            Conversation so far:
            $transcriptWindow

            Caller just said: "$callerText"
            Reply politely as NEXOR AI Receptionist:
        """.trimIndent()

        return try {
            val aiReply = aiEngine.generateResponse(
                userPrompt = prompt,
                conversationHistory = emptyList(),
                personalMemories = emptyList(),
                settings = settings
            ).trim()
            if (aiReply.isBlank() ||
                aiReply.contains("offline mode", ignoreCase = true) ||
                aiReply.contains("not configured", ignoreCase = true) ||
                aiReply.contains("unavailable", ignoreCase = true)
            ) {
                fallback
            } else {
                aiEngine.parseAiActionDirective(aiReply).spokenText.ifBlank { fallback }
            }
        } catch (_: Exception) {
            fallback
        }
    }

    /**
     * Generates a strictly grounded StructuredReceptionistNote from actual observed conversation turns.
     * Uses LLM extraction when cloud processing is explicitly allowed, always falling back to
     * deterministic zero-fabrication extraction if unavailable or malformed.
     */
    suspend fun buildStructuredNote(
        callerName: String,
        phoneNumber: String,
        callDateMs: Long,
        durationSeconds: Long,
        turns: List<ReceptionistTurn>,
        recordingConsentStatus: String,
        settings: NexorSettings,
        aiEngine: MultiProviderAiEngine? = null
    ): StructuredReceptionistNote {
        val deterministic = extractDeterministic(
            callerName = callerName,
            phoneNumber = phoneNumber,
            callDateMs = callDateMs,
            durationSeconds = durationSeconds,
            turns = turns,
            recordingConsentStatus = recordingConsentStatus
        )

        val callerUtterances = turns.filter { it.speaker == "CALLER" }.map { it.text.trim() }.filter { it.isNotBlank() }
        if (callerUtterances.isEmpty() || !settings.aiCallCloudProcessingAllowed || aiEngine == null) {
            return deterministic
        }

        val convoText = turns.joinToString("\n") { "${it.speaker}: ${it.text}" }
        val extractionPrompt = """
            Extract ONLY factual fields strictly observed in the call conversation below.
            DO NOT invent, guess, or fabricate any facts not explicitly stated by the caller.
            Return ONLY valid JSON with keys:
            {
              "reason": "...",
              "summary": "...",
              "discussionPoints": "...",
              "requests": "...",
              "datesAndDeadlines": "...",
              "commitmentsMade": "...",
              "followUpActions": "...",
              "urgency": "LOW|MEDIUM|HIGH|CRITICAL"
            }
            If a field was not discussed, set it to "Not discussed" or "None".

            Caller: $callerName ($phoneNumber)
            Conversation:
            $convoText
        """.trimIndent()

        return try {
            val raw = aiEngine.generateResponse(
                userPrompt = extractionPrompt,
                conversationHistory = emptyList(),
                personalMemories = emptyList(),
                settings = settings
            )
            val jsonMatch = Regex("\\{[\\s\\S]*\\}").find(raw)?.value ?: return deterministic
            val obj = JSONObject(jsonMatch)
            val urgency = obj.optString("urgency", deterministic.urgency).uppercase(Locale.ROOT).let {
                if (it in setOf("LOW", "MEDIUM", "HIGH", "CRITICAL")) it else deterministic.urgency
            }
            deterministic.copy(
                reasonForCalling = obj.optString("reason").takeIf { it.isNotBlank() } ?: deterministic.reasonForCalling,
                conversationSummary = obj.optString("summary").takeIf { it.isNotBlank() } ?: deterministic.conversationSummary,
                discussionPoints = obj.optString("discussionPoints").takeIf { it.isNotBlank() } ?: deterministic.discussionPoints,
                callerRequests = obj.optString("requests").takeIf { it.isNotBlank() } ?: deterministic.callerRequests,
                datesAndDeadlines = obj.optString("datesAndDeadlines").takeIf { it.isNotBlank() } ?: deterministic.datesAndDeadlines,
                commitmentsMade = obj.optString("commitmentsMade").takeIf { it.isNotBlank() } ?: deterministic.commitmentsMade,
                followUpActions = obj.optString("followUpActions").takeIf { it.isNotBlank() } ?: deterministic.followUpActions,
                urgency = urgency
            )
        } catch (_: Exception) {
            deterministic
        }
    }

    fun extractDeterministic(
        callerName: String,
        phoneNumber: String,
        callDateMs: Long,
        durationSeconds: Long,
        turns: List<ReceptionistTurn>,
        recordingConsentStatus: String
    ): StructuredReceptionistNote {
        val callerLines = turns.filter { it.speaker == "CALLER" }.map { it.text.trim() }.filter { it.isNotBlank() }
        val consent = recordingConsentStatus.uppercase(Locale.ROOT).let {
            if (it in setOf("GRANTED", "DECLINED", "NOT_ASKED")) it else "NOT_ASKED"
        }

        if (callerLines.isEmpty()) {
            return StructuredReceptionistNote(
                callerName = callerName,
                phoneNumber = phoneNumber,
                callDateMs = callDateMs,
                durationSeconds = durationSeconds,
                reasonForCalling = "No caller message captured",
                conversationSummary = "Call ended before caller stated a detailed message.",
                discussionPoints = "None recorded",
                callerRequests = "None",
                datesAndDeadlines = "None mentioned",
                commitmentsMade = "None (NEXOR does not make unauthorized commitments)",
                followUpActions = "Check missed/handled call details with $callerName if needed.",
                urgency = "LOW",
                recordingConsentStatus = consent,
                verbatimTranscript = ""
            )
        }

        // Exclude consent-only utterances when substantive statements follow
        val substantiveLines = callerLines.filterNot { line ->
            val l = line.lowercase(Locale.ROOT)
            val isPureConsent = parseRecordingConsent(line) == ConsentDecision.GRANTED &&
                !l.contains("regarding") && !l.contains("about") && !l.contains("wanted to") &&
                !l.contains("meeting") && !l.contains("payment") && !l.contains("urgent")
            isPureConsent && callerLines.size > 1
        }.ifEmpty { callerLines }

        val combined = substantiveLines.joinToString(" ")
        val lowerCombined = combined.lowercase(Locale.ROOT)

        // Reason: prioritize explicit reason/topic markers before generic length heuristic
        val reasonCandidate = substantiveLines.firstOrNull { line ->
            val l = line.lowercase(Locale.ROOT)
            l.contains("regarding") || l.contains("about") || l.contains("wanted to") ||
                l.contains("calling for") || l.contains("meeting") || l.contains("payment") ||
                l.contains("delivery") || l.contains("schedule")
        } ?: substantiveLines.firstOrNull { it.length > 18 } ?: substantiveLines.first()

        val reasonClean = extractConciseReason(reasonCandidate)

        val dateMatches = extractDatesAndTimes(substantiveLines)
        val requestLines = substantiveLines.filter { line ->
            val l = line.lowercase(Locale.ROOT)
            l.contains("please") || l.contains("need") || l.contains("want") ||
                l.contains("send") || l.contains("call back") || l.contains("callback") ||
                l.contains("confirm") || l.contains("schedule") || l.contains("meet") ||
                l.contains("bata") || l.contains("bhej") || l.contains("karna") ||
                containsAmountHint(l)
        }

        val urgency = when {
            lowerCombined.contains("emergency") || lowerCombined.contains("immediately") ||
                lowerCombined.contains("critical") || lowerCombined.contains("hospital") -> "CRITICAL"
            lowerCombined.contains("urgent") || lowerCombined.contains("asap") ||
                lowerCombined.contains("today") || lowerCombined.contains("jaldi") -> "HIGH"
            lowerCombined.contains("tomorrow") || lowerCombined.contains("meeting") ||
                lowerCombined.contains("deadline") || containsAmountHint(lowerCombined) -> "MEDIUM"
            else -> "LOW"
        }

        val discussionBullets = substantiveLines.mapIndexed { idx, line -> "${idx + 1}. $line" }.joinToString("\n")
        val requestsText = if (requestLines.isNotEmpty()) {
            requestLines.distinct().joinToString("; ")
        } else {
            substantiveLines.first()
        }
        val followUps = buildString {
            append("Review message from $callerName regarding $reasonClean")
            if (dateMatches.isNotBlank() && dateMatches != "None mentioned") {
                append(" (Time/Date mentioned: $dateMatches)")
            }
            append(".")
        }

        val summary = buildString {
            append("$callerName called regarding $reasonClean.")
            if (dateMatches.isNotBlank() && dateMatches != "None mentioned") {
                append(" Preferred time/date mentioned: $dateMatches.")
            }
            if (requestLines.isNotEmpty()) {
                append(" Key request: ${requestLines.first()}.")
            }
        }

        val transcript = if (consent == "GRANTED") {
            turns.joinToString("\n") { "${it.speaker}: ${it.text}" }
        } else {
            ""
        }

        return StructuredReceptionistNote(
            callerName = callerName,
            phoneNumber = phoneNumber,
            callDateMs = callDateMs,
            durationSeconds = durationSeconds,
            reasonForCalling = reasonClean,
            conversationSummary = summary,
            discussionPoints = discussionBullets,
            callerRequests = requestsText,
            datesAndDeadlines = dateMatches.ifBlank { "None mentioned" },
            commitmentsMade = "None (NEXOR informed caller that only Nimai confirms commitments)",
            followUpActions = followUps,
            urgency = urgency,
            recordingConsentStatus = consent,
            verbatimTranscript = transcript
        )
    }

    private fun extractConciseReason(raw: String): String {
        val cleaned = raw.trim()
        val regardingIdx = cleaned.lowercase(Locale.ROOT).indexOf("regarding ")
        if (regardingIdx >= 0) {
            return cleaned.substring(regardingIdx + "regarding ".length).trim().trimEnd('.', '!')
        }
        val aboutIdx = cleaned.lowercase(Locale.ROOT).indexOf("about ")
        if (aboutIdx >= 0) {
            return cleaned.substring(aboutIdx + "about ".length).trim().trimEnd('.', '!')
        }
        return cleaned.take(120).trimEnd('.', '!')
    }

    private fun extractDatesAndTimes(lines: List<String>): String {
        val text = lines.joinToString(" | ")
        val patterns = listOf(
            Regex("\\b(today|tomorrow|tonight|kal|aaj|parso|monday|tuesday|wednesday|thursday|friday|saturday|sunday)\\b", RegexOption.IGNORE_CASE),
            Regex("\\b\\d{1,2}(:\\d{2})?\\s?(am|pm|baje)\\b", RegexOption.IGNORE_CASE),
            Regex("\\b\\d{1,2}[/-]\\d{1,2}([/-]\\d{2,4})?\\b"),
            Regex("\\b(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\\s+\\d{1,2}\\b", RegexOption.IGNORE_CASE)
        )
        val matches = mutableListOf<String>()
        for (p in patterns) {
            p.findAll(text).forEach { m -> matches.add(m.value.trim()) }
        }
        return matches.distinct().joinToString(", ")
    }

    private fun containsTimeOrDateHint(lower: String): Boolean {
        return Regex("\\b(\\d{1,2}(:\\d{2})?\\s?(am|pm|baje)|today|tomorrow|monday|tuesday|wednesday|thursday|friday|saturday|sunday|kal|aaj)\\b")
            .containsMatchIn(lower)
    }

    private fun containsAmountHint(lower: String): Boolean {
        return Regex("(₹|rs\\.?|inr|usd|\\$|rupees|lakh|thousand|\\b\\d{3,}\\b)")
            .containsMatchIn(lower)
    }
}
