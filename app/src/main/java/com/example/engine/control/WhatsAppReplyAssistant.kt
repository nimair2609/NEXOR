package com.example.engine.control

import java.util.Locale

enum class WhatsAppReplyTone(val label: String, val instructionHint: String) {
    FRIENDLY("Friendly", "Warm, natural, human tone like texting a close friend"),
    CASUAL("Short & Casual", "Short, relaxed everyday texting style"),
    HINGLISH("Hinglish", "Natural Indian Hinglish mixing Hindi & English smoothly"),
    ENGLISH("English", "Clean natural everyday English"),
    HINDI("Hindi", "Warm, natural conversational Hindi"),
    PROFESSIONAL("Professional", "Polite, clear, respectful, concise tone"),
    FUNNY("Funny", "Lighthearted, playful humor without crossing boundaries"),
    CARING("Caring", "Thoughtful, warm, supportive and attentive");

    companion object {
        fun fromString(raw: String?): WhatsAppReplyTone {
            val clean = raw.orEmpty().trim().uppercase(Locale.ROOT)
            return when {
                clean == "CASUAL" || clean.contains("SHORT") -> CASUAL
                clean == "HINGLISH" -> HINGLISH
                clean == "HINDI" -> HINDI
                clean == "ENGLISH" -> ENGLISH
                clean == "PROFESSIONAL" || clean == "FORMAL" -> PROFESSIONAL
                clean == "FUNNY" || clean == "HUMOR" -> FUNNY
                clean == "CARING" || clean == "WARM" -> CARING
                else -> FRIENDLY
            }
        }

        fun detectRequestedTone(text: String): WhatsAppReplyTone? {
            val lower = text.lowercase(Locale.ROOT)
            return when {
                lower.contains("hinglish") -> HINGLISH
                lower.contains("in hindi") || lower.contains("hindi me") || lower.contains("hindi mein") -> HINDI
                lower.contains("in english") -> ENGLISH
                lower.contains("casual") || lower.contains("short") -> CASUAL
                lower.contains("funny") || lower.contains("joke") || lower.contains("witty") -> FUNNY
                lower.contains("professional") || lower.contains("polite") || lower.contains("formal") -> PROFESSIONAL
                lower.contains("caring") || lower.contains("sweet") || lower.contains("warm") -> CARING
                lower.contains("friendly") || lower.contains("friendlier") -> FRIENDLY
                else -> null
            }
        }
    }
}

data class WhatsAppSenderGroup(
    val sender: String,
    val messageCount: Int,
    val unreadMessages: List<String>,
    val latestTimestamp: Long,
    val hasMedia: Boolean = false,
    val mediaType: String? = null,
    val accessibleMediaUri: String? = null,
    val hasInlineBitmap: Boolean = false,
    val canInlineReply: Boolean = false,
    val notificationKey: String? = null
)

object WhatsAppReplyAssistant {

    /**
     * Generates a human-sounding reply locally when offline or before/alongside AI polishing.
     * Avoids stiff robotic templates like "I am currently travelling to your location".
     */
    fun draftHumanReply(
        recipient: String,
        rawIntent: String,
        incomingContext: String = "",
        tone: WhatsAppReplyTone = WhatsAppReplyTone.FRIENDLY
    ): String {
        val cleanRecipient = WhatsAppNotificationCache.normalizeSenderName(recipient)
        val intentLower = rawIntent.trim().lowercase(Locale.ROOT)
        val contextLower = incomingContext.trim().lowercase(Locale.ROOT)
        val isBroTone = contextLower.contains("bro") || contextLower.contains("bhai") || contextLower.contains("yaar")
        val isMom = cleanRecipient.equals("mom", ignoreCase = true) ||
            cleanRecipient.equals("maa", ignoreCase = true) ||
            cleanRecipient.equals("mummy", ignoreCase = true)

        val coreTopic = extractTopicIntent(intentLower, contextLower)

        return when (coreTopic) {
            ReplyTopic.ON_MY_WAY -> when (tone) {
                WhatsAppReplyTone.CASUAL -> if (isBroTone) "Bro, on my way! Be there soon" else "On my way! Give me a few mins"
                WhatsAppReplyTone.HINGLISH -> if (isBroTone) "Bro bas nikal raha hu, thodi der mein pahunchta hu!" else "Bas aa raha hu, thoda time do!"
                WhatsAppReplyTone.HINDI -> "बस निकल रहा हूँ, थोड़ी देर में पहुँचता हूँ।"
                WhatsAppReplyTone.PROFESSIONAL -> "On my way now — should be there shortly."
                WhatsAppReplyTone.FUNNY -> "Already zooming there! Don't start without me 😄"
                WhatsAppReplyTone.CARING -> if (isMom) "Just left, Mom! Will reach safely soon ❤️" else "On my way now — see you in a bit!"
                WhatsAppReplyTone.FRIENDLY, WhatsAppReplyTone.ENGLISH ->
                    if (isBroTone) "Bro, on my way! Just give me a little time 😄"
                    else "Hey! On my way, just give me a little time!"
            }

            ReplyTopic.CALL_LATER -> when (tone) {
                WhatsAppReplyTone.CASUAL -> "Hey, a little busy right now — I'll call you in a bit!"
                WhatsAppReplyTone.HINGLISH -> if (isMom) "Mom, abhi thoda busy hu, thodi der mein call karta hu ❤️" else "Yaar abhi thoda kaam mein hu, thodi der mein call karta hu!"
                WhatsAppReplyTone.HINDI -> if (isMom) "मम्मी, अभी थोड़ा व्यस्त हूँ, थोड़ी देर में कॉल करता हूँ।" else "अभी थोड़ा व्यस्त हूँ, थोड़ी देर में कॉल करता हूँ।"
                WhatsAppReplyTone.PROFESSIONAL -> "In the middle of something right now — I'll give you a call shortly."
                WhatsAppReplyTone.FUNNY -> "Swamped right now! Will ring you back before I forget my own name 😄"
                WhatsAppReplyTone.CARING -> if (isMom) "Mom, tied up for a bit — I'll call you as soon as I'm free ❤️" else "Tied up right now, will call you soon!"
                WhatsAppReplyTone.FRIENDLY, WhatsAppReplyTone.ENGLISH ->
                    if (isMom) "Hey Mom, I'm a bit tied up right now — I'll call you a little later!"
                    else "Hey, I'm caught up right now — I'll call you later!"
            }

            ReplyTopic.RUNNING_LATE -> when (tone) {
                WhatsAppReplyTone.CASUAL -> "Running a few mins late, sorry! Almost there"
                WhatsAppReplyTone.HINGLISH -> "Thoda late ho raha hu, sorry yaar — bas aa raha hu!"
                WhatsAppReplyTone.HINDI -> "माफ़ करना, थोड़ा लेट हो रहा हूँ, बस पहुँच रहा हूँ।"
                WhatsAppReplyTone.PROFESSIONAL -> "Running a few minutes behind schedule — thank you for your patience."
                WhatsAppReplyTone.FUNNY -> "Traffic is testing my patience today 😅 Running a few mins late!"
                WhatsAppReplyTone.CARING -> "Hey, running a little late — hope you're doing okay waiting, almost there!"
                WhatsAppReplyTone.FRIENDLY, WhatsAppReplyTone.ENGLISH -> "Hey! Running a few minutes late, almost there!"
            }

            ReplyTopic.PHOTO_REACTION -> when (tone) {
                WhatsAppReplyTone.CASUAL -> "Nice click! Looks great"
                WhatsAppReplyTone.HINGLISH -> "Arre mast photo hai yaar! Kahan ki hai?"
                WhatsAppReplyTone.HINDI -> "बहुत बढ़िया फोटो है!"
                WhatsAppReplyTone.PROFESSIONAL -> "Thanks for sharing this photo!"
                WhatsAppReplyTone.FUNNY -> "Okay wait, that shot is actually super cool 😄"
                WhatsAppReplyTone.CARING -> "Loved seeing this photo, thanks for sharing!"
                WhatsAppReplyTone.FRIENDLY, WhatsAppReplyTone.ENGLISH -> "Nice photo! Thanks for sharing it 😄"
            }

            ReplyTopic.MEETING_TIME -> when (tone) {
                WhatsAppReplyTone.CASUAL -> "Works for me! What time suits you?"
                WhatsAppReplyTone.HINGLISH -> "Haan bilkul milte hai! Tu bata kab free hai?"
                WhatsAppReplyTone.HINDI -> "हाँ बिल्कुल मिलते हैं, बताओ किस समय मिलना ठीक रहेगा?"
                WhatsAppReplyTone.PROFESSIONAL -> "Tomorrow works well. Let me know what time suits you best."
                WhatsAppReplyTone.FUNNY -> "Count me in! Just pick a time that doesn't require an alarm 😄"
                WhatsAppReplyTone.CARING -> "I'd love to catch up! Whenever works comfortably for you works for me."
                WhatsAppReplyTone.FRIENDLY, WhatsAppReplyTone.ENGLISH -> "Sounds good! Let me know what time works best for you."
            }

            ReplyTopic.CUSTOM -> polishCustomDraft(rawIntent, isMom, tone)
        }
    }

    fun adjustDraftTone(currentDraft: String, targetTone: WhatsAppReplyTone, recipient: String): String {
        val base = currentDraft.trim()
        if (base.isBlank()) return draftHumanReply(recipient, "", "", targetTone)

        // Check if current draft matches known intents so tone rewriting stays idiomatic
        val topic = extractTopicIntent(base.lowercase(Locale.ROOT), "")
        if (topic != ReplyTopic.CUSTOM) {
            return draftHumanReply(recipient, base, "", targetTone)
        }

        val stripped = base
            .removeSuffix(" 😄")
            .removeSuffix(" ❤️")
            .trim()
            .replace(Regex("^(Hey!?|Hi!?|Bro,?|Arre)\\s+", RegexOption.IGNORE_CASE), "")
            .trim()
            .ifBlank { base }

        return when (targetTone) {
            WhatsAppReplyTone.CASUAL -> stripped.replaceFirstChar { it.lowercase(Locale.ROOT) }
            WhatsAppReplyTone.FRIENDLY -> "Hey! ${stripped.replaceFirstChar { it.uppercase(Locale.ROOT) }} 😄"
            WhatsAppReplyTone.HINGLISH -> "Hey, $stripped — baaki batao kya scene hai!"
            WhatsAppReplyTone.HINDI -> stripped
            WhatsAppReplyTone.ENGLISH -> stripped.replaceFirstChar { it.uppercase(Locale.ROOT) }
            WhatsAppReplyTone.PROFESSIONAL -> stripped.replaceFirstChar { it.uppercase(Locale.ROOT) }
                .let { if (it.endsWith(".") || it.endsWith("!") || it.endsWith("?")) it else "$it." }
            WhatsAppReplyTone.FUNNY -> "$stripped 😄 (promise!)"
            WhatsAppReplyTone.CARING -> "Hey, ${stripped.replaceFirstChar { it.lowercase(Locale.ROOT) }} — take care!"
        }
    }

    private enum class ReplyTopic {
        ON_MY_WAY,
        CALL_LATER,
        RUNNING_LATE,
        PHOTO_REACTION,
        MEETING_TIME,
        CUSTOM
    }

    private fun extractTopicIntent(intentLower: String, contextLower: String): ReplyTopic {
        return when {
            intentLower.contains("on my way") ||
                intentLower.contains("coming") ||
                intentLower.contains("leaving now") ||
                intentLower.contains("aa raha") ||
                intentLower.contains("nikal raha") -> ReplyTopic.ON_MY_WAY

            intentLower.contains("call") && (intentLower.contains("later") || intentLower.contains("baad") || intentLower.contains("soon") || intentLower.contains("bit")) ->
                ReplyTopic.CALL_LATER

            intentLower.contains("late") || intentLower.contains("delay") || intentLower.contains("stuck in traffic") ->
                ReplyTopic.RUNNING_LATE

            intentLower.isBlank() && (contextLower.contains("where are you") || contextLower.contains("kahan") || contextLower.contains("kidhar")) ->
                ReplyTopic.ON_MY_WAY

            intentLower.isBlank() && (contextLower.contains("meet") || contextLower.contains("available") || contextLower.contains("time")) ->
                ReplyTopic.MEETING_TIME

            intentLower.isBlank() && (contextLower.contains("photo") || contextLower.contains("image") || contextLower.contains("pic")) ->
                ReplyTopic.PHOTO_REACTION

            else -> ReplyTopic.CUSTOM
        }
    }

    private fun polishCustomDraft(rawText: String, isMom: Boolean, tone: WhatsAppReplyTone): String {
        val cleaned = rawText.trim()
            .replace(Regex("^(say|tell\\s+\\S+|reply(?:\\s+with)?|that)\\s+", RegexOption.IGNORE_CASE), "")
            .trim()
            .ifBlank { "Hey! Got your message, talk soon." }

        val capitalized = cleaned.replaceFirstChar { it.uppercase(Locale.ROOT) }
        return when (tone) {
            WhatsAppReplyTone.CASUAL -> cleaned
            WhatsAppReplyTone.FUNNY -> "$capitalized 😄"
            WhatsAppReplyTone.CARING -> if (isMom) "$capitalized ❤️" else "Hey, $cleaned!"
            WhatsAppReplyTone.HINGLISH -> capitalized
            WhatsAppReplyTone.PROFESSIONAL -> if (capitalized.endsWith(".") || capitalized.endsWith("?") || capitalized.endsWith("!")) capitalized else "$capitalized."
            WhatsAppReplyTone.HINDI -> capitalized
            WhatsAppReplyTone.FRIENDLY, WhatsAppReplyTone.ENGLISH -> capitalized
        }
    }
}
