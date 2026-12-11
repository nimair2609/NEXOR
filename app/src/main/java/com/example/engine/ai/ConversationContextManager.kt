package com.example.engine.ai

import com.example.engine.control.ContactMatch
import com.example.engine.control.WhatsAppReplyTone
import java.util.Locale

sealed class PendingClarification {
    data class MusicStyle(
        val originalQuery: String,
        val suggestedQuery: String,
        val question: String
    ) : PendingClarification()

    data class ContactSelection(
        val actionKind: String, // "CALL", "SMS", "WHATSAPP", "FIND"
        val queryName: String,
        val pendingMessage: String? = null,
        val candidates: List<ContactMatch>
    ) : PendingClarification()

    data class WhatsAppReadSelection(
        val senderNames: List<String>
    ) : PendingClarification()

    data class WhatsAppPhotoCheck(
        val senderName: String,
        val notificationKey: String? = null,
        val mediaUriString: String? = null
    ) : PendingClarification()

    data class AlarmOrReminderTime(
        val kind: String, // "ALARM" or "REMINDER"
        val title: String,
        val originalUtterance: String,
        val slotName: String
    ) : PendingClarification()
}

enum class ClarificationDecision {
    AFFIRMATIVE,
    NEGATIVE,
    ALTERNATIVE
}

/**
 * Lightweight short-term working memory for multi-turn dialogue continuity:
 * resolves pronouns/references ("him", "her", "that app", "reply to Rahul", "make it more friendly")
 * and handles pending clarification / WhatsApp reply refinement turns cleanly.
 */
class ConversationContextManager {
    @Volatile
    var lastAppName: String? = null
        private set

    @Volatile
    var lastContactName: String? = null
        private set

    @Volatile
    var lastContactNumber: String? = null
        private set

    @Volatile
    var lastMusicQuery: String? = null
        private set

    @Volatile
    var lastSearchQuery: String? = null
        private set

    @Volatile
    var lastWhatsAppSender: String? = null
        private set

    @Volatile
    var lastWhatsAppIncomingContext: String? = null
        private set

    @Volatile
    var lastWhatsAppDraft: String? = null
        private set

    @Volatile
    var lastWhatsAppTone: WhatsAppReplyTone = WhatsAppReplyTone.FRIENDLY
        private set

    @Volatile
    var pendingClarification: PendingClarification? = null
        private set

    fun recordAppOpened(appName: String) {
        if (appName.isNotBlank()) lastAppName = appName.trim()
    }

    fun recordContactReferenced(name: String, number: String? = null) {
        if (name.isNotBlank()) lastContactName = name.trim()
        if (!number.isNullOrBlank()) lastContactNumber = number.trim()
    }

    fun recordMusicQuery(query: String) {
        if (query.isNotBlank()) lastMusicQuery = query.trim()
    }

    fun recordSearchQuery(query: String) {
        if (query.isNotBlank()) lastSearchQuery = query.trim()
    }

    fun recordWhatsAppThread(
        sender: String,
        incomingContext: String? = null,
        draft: String? = null,
        tone: WhatsAppReplyTone = lastWhatsAppTone
    ) {
        if (sender.isNotBlank()) {
            lastWhatsAppSender = sender.trim()
            lastContactName = sender.trim()
        }
        if (!incomingContext.isNullOrBlank()) {
            lastWhatsAppIncomingContext = incomingContext.trim()
        }
        if (draft != null) {
            lastWhatsAppDraft = draft.trim()
        }
        lastWhatsAppTone = tone
    }

    fun clearWhatsAppDraft() {
        lastWhatsAppDraft = null
    }

    fun setClarification(clarification: PendingClarification?) {
        pendingClarification = clarification
    }

    fun clearClarification() {
        pendingClarification = null
    }

    fun classifyYesNo(input: String): ClarificationDecision {
        val clean = input.lowercase(Locale.ROOT).trim()
            .replace(Regex("[^a-z0-9\\s\\u0900-\\u09FF]"), "")
            .trim()
        val yesTokens = setOf(
            "yes", "yeah", "yep", "sure", "ok", "okay", "please", "do it",
            "yes please", "read them", "read it", "haan", "ha", "ji", "theek hai", "karo", "kar do",
            "হ্যাঁ", "বেশ", "ঠিক আছে"
        )
        val noTokens = setOf(
            "no", "nope", "nah", "cancel", "nevermind", "never mind",
            "nahi", "na", "mat karo", "না", "থাক"
        )
        return when {
            yesTokens.contains(clean) || yesTokens.any { clean.startsWith("$it ") } -> ClarificationDecision.AFFIRMATIVE
            noTokens.contains(clean) || noTokens.any { clean.startsWith("$it ") } -> ClarificationDecision.NEGATIVE
            else -> ClarificationDecision.ALTERNATIVE
        }
    }

    /**
     * Resolves unambiguous short-term pronoun/demonstrative references against recent entities.
     */
    fun resolveReferences(rawCommand: String): String {
        var resolved = rawCommand.trim()

        lastAppName?.let { app ->
            resolved = resolved.replace(
                Regex("\\b(?:that app|that application|the previous app|same app)\\b", RegexOption.IGNORE_CASE),
                app
            )
            if (resolved.equals("open it", ignoreCase = true) || resolved.equals("launch it", ignoreCase = true)) {
                resolved = "open $app"
            }
        }

        val recentPerson = lastWhatsAppSender ?: lastContactName
        recentPerson?.let { contact ->
            resolved = resolved.replace(
                Regex("\\b(?:call|dial|phone|ring)\\s+(?:him|her|them)\\b", RegexOption.IGNORE_CASE),
                "call $contact"
            )
            resolved = resolved.replace(
                Regex("\\b(?:reply\\s+to)\\s+(?:him|her|them)\\b", RegexOption.IGNORE_CASE),
                "reply to $contact"
            )
            resolved = resolved.replace(
                Regex("\\b(?:message|text|tell)\\s+(?:him|her|them)\\b", RegexOption.IGNORE_CASE),
                "text $contact"
            )
            resolved = resolved.replace(
                Regex("\\bsend\\s+(?:an?\\s+)?sms\\s+to\\s+(?:him|her|them)\\b", RegexOption.IGNORE_CASE),
                "send sms to $contact"
            )
            resolved = resolved.replace(
                Regex("\\bwhats\\s+(?:his|her|their)\\s+(?:phone\\s+)?number\\b", RegexOption.IGNORE_CASE),
                "find $contact phone number"
            )
            resolved = resolved.replace(
                Regex("\\bfind\\s+(?:his|her|their)\\s+number\\b", RegexOption.IGNORE_CASE),
                "find $contact phone number"
            )
        }

        return resolved
    }

    fun selectContactCandidate(input: String, candidates: List<ContactMatch>): ContactMatch? {
        if (candidates.isEmpty()) return null
        val clean = input.lowercase(Locale.ROOT).trim()

        val ordinalMap = mapOf(
            "1" to 0, "first" to 0, "first one" to 0, "1st" to 0, "pehla" to 0,
            "2" to 1, "second" to 1, "second one" to 1, "2nd" to 1, "doosra" to 1,
            "3" to 2, "third" to 2, "third one" to 2, "3rd" to 2, "teesra" to 2,
            "4" to 3, "fourth" to 3, "4th" to 3,
            "5" to 4, "fifth" to 4, "5th" to 4
        )
        ordinalMap.entries.firstOrNull { (k, _) ->
            clean == k || clean.contains("the $k") || clean.contains("number $k") || clean.contains("option $k")
        }?.let { (_, idx) ->
            return candidates.getOrNull(idx)
        }

        return candidates.firstOrNull { c ->
            val nameLower = c.displayName.lowercase(Locale.ROOT)
            nameLower == clean ||
                nameLower.contains(clean) ||
                clean.split(Regex("\\s+")).filter { it.length >= 2 }.all { token -> nameLower.contains(token) } ||
                c.phoneNumber.filter { it.isDigit() }.endsWith(clean.filter { it.isDigit() }.takeIf { it.length >= 4 } ?: "____")
        }
    }

    fun buildPromptContextSummary(): String {
        val parts = mutableListOf<String>()
        lastAppName?.let { parts.add("Last app discussed/opened: $it") }
        lastContactName?.let { parts.add("Last contact mentioned: $it") }
        lastWhatsAppSender?.let { parts.add("Active WhatsApp conversation sender: $it") }
        lastWhatsAppIncomingContext?.let { parts.add("Latest unread WhatsApp preview from $lastWhatsAppSender: ${it.take(180)}") }
        lastWhatsAppDraft?.let { parts.add("Current WhatsApp draft (${lastWhatsAppTone.label}): $it") }
        lastMusicQuery?.let { parts.add("Last music query: $it") }
        lastSearchQuery?.let { parts.add("Last live search topic: $it") }
        return if (parts.isEmpty()) "" else "Recent Short-Term Context:\n" + parts.joinToString("\n")
    }
}
