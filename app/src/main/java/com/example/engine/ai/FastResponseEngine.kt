package com.example.engine.ai

import com.example.data.repository.NexorSettings
import java.util.Calendar
import java.util.Locale

/**
 * Lightweight zero-network Fast Response Engine for simple everyday conversations.
 *
 * Intercepts unambiguous greetings, check-ins, gratitude, acknowledgments, and quick
 * identity queries in English, Hindi/Hinglish, and Bengali so first response hits
 * in < 5ms without burning cloud API round-trips.
 *
 * Complex, informational, mentoring, or device-control prompts always pass through
 * to the planner / streaming LLM pipeline.
 */
class FastResponseEngine {

    data class FastReply(
        val text: String,
        val emotion: NexorEmotion,
        val category: String
    )

    fun tryGenerateFastReply(
        rawInput: String,
        settings: NexorSettings,
        currentHourOverride: Int? = null
    ): FastReply? {
        val trimmed = rawInput.trim()
        if (trimmed.isBlank()) return null

        val normalized = trimmed.lowercase(Locale.ROOT)
            .replace(Regex("[!?.,।]+$"), "")
            .replace(Regex("\\s+"), " ")
            .trim()

        // Never intercept multi-clause, longer queries, or action/search commands
        val words = normalized.split(" ").filter { it.isNotBlank() }
        if (words.size > 6) return null

        val actionOrQuestionPrefixes = listOf(
            "search ", "open ", "call ", "dial ", "play ", "set ", "remind ", "send ",
            "message ", "text ", "reply ", "what ", "why ", "how ", "when ", "where ",
            "which ", "explain ", "tell me about", "who is ", "kya ", "kyun ", "kab ",
            "kaise ", "batao ", "kholo ", "bajao ", "ki ", "keno ", "kothay ", "bolo "
        )
        // Allow specific quick-status phrases ("how are you", "who are you", "kaise ho", "kemon achho")
        val isQuickStatusOrIdentity = normalized in setOf(
            "how are you", "how r u", "how are you doing", "how's it going", "hows it going",
            "what's up", "whats up", "sup", "you there", "are you there", "are you awake",
            "who are you", "what is your name", "whats your name", "what's your name",
            "kaise ho", "kaise ho bhai", "kya haal", "kya haal hai", "sab theek", "sab badhiya",
            "kemon achho", "kemon acho", "kemon achis", "ki khobor", "তুম কে", "তুমি কে",
            "কেমন আছো", "কেমন আছ", "কি খবর"
        )
        if (!isQuickStatusOrIdentity && actionOrQuestionPrefixes.any { normalized.startsWith(it) }) {
            return null
        }

        val isBn = isBengali(trimmed, normalized)
        val isHindi = !isBn && isHindiOrHinglish(trimmed, normalized)
        val style = settings.personalityStyle.uppercase(Locale.ROOT)
        val hour = currentHourOverride ?: Calendar.getInstance().get(Calendar.HOUR_OF_DAY)

        // 1. Greetings & time-of-day
        if (normalized in setOf(
                "hi", "hii", "hiii", "hello", "hey", "hey there", "hi nexor", "hello nexor",
                "hey nexor", "namaste", "namaskar", "pranam", "nomoshkar", "নমস্কার", "হ্যালো", "হাই"
            )
        ) {
            val reply = when {
                isBn -> "নমস্কার Boss! বলুন, আজ কী নিয়ে কাজ করা যাক?"
                isHindi -> "Namaste Boss! Badhiya mood mein ho? Boliye kya karna hai."
                style == "PLAYFUL" -> "Hey Boss! Systems caffeinated and ready. What's the mission?"
                style == "PROFESSIONAL" -> "Hello, Boss. Ready whenever you are."
                else -> "Hey Boss! Good to hear from you — what are we tackling?"
            }
            return FastReply(reply, NexorEmotion.HAPPY, "FAST_GREETING")
        }

        if (normalized in setOf("good morning", "morning", "suprabhat", "shubh prabhat", "শুভ সকাল")) {
            val reply = when {
                isBn -> "শুভ সকাল Boss! আজকের দিনটা দারুণ কাটুক।"
                isHindi -> "Good morning Boss! Naya din, nayi energy — batao aaj ka kya plan hai?"
                else -> "Good morning, Boss! Ready to make today count."
            }
            return FastReply(reply, NexorEmotion.EXCITED, "FAST_MORNING")
        }

        if (normalized in setOf("good afternoon", "afternoon", "good evening", "evening", "shubh sandhya")) {
            val reply = when {
                isBn -> "শুভ সন্ধ্যা Boss! বলুন, কীভাবে সাহায্য করতে পারি?"
                isHindi -> "Good evening Boss! Din kaisa raha ab tak?"
                hour < 17 -> "Good afternoon, Boss! How's the day shaping up?"
                else -> "Good evening, Boss! What's on the agenda?"
            }
            return FastReply(reply, NexorEmotion.HAPPY, "FAST_GREETING")
        }

        if (normalized in setOf("good night", "goodnight", "gn", "shubh ratri", "শুভ রাত্রি")) {
            val reply = when {
                isBn -> "শুভ রাত্রি Boss! ভালো করে বিশ্রাম নিন।"
                isHindi -> "Good night Boss! Aaram se soiye, kal milte hain."
                else -> "Good night, Boss! Get some solid rest."
            }
            return FastReply(reply, NexorEmotion.CARING, "FAST_GOODNIGHT")
        }

        // 2. Status / Check-in
        if (normalized in setOf(
                "how are you", "how r u", "how are you doing", "how's it going", "hows it going",
                "what's up", "whats up", "sup", "kaise ho", "kaise ho bhai", "kya haal", "kya haal hai",
                "sab theek", "sab badhiya", "kemon achho", "kemon acho", "kemon achis", "ki khobor",
                "কেমন আছো", "কেমন আছ", "কি খবর"
            )
        ) {
            val reply = when {
                isBn -> "একদম দারুণ আছি Boss! সব সিস্টেম রেডি। আপনার খবর কী?"
                isHindi -> "Ekdam mast Boss! Saare systems sharp chal rahe hain. Aap batao?"
                style == "PLAYFUL" -> "Running at full warp speed, Boss! How's your day treating you?"
                style == "PROFESSIONAL" -> "All systems optimal, Boss. How can I assist you?"
                else -> "Running sharp, Boss! How's your day going?"
            }
            return FastReply(reply, NexorEmotion.HAPPY, "FAST_CHECKIN")
        }

        if (normalized in setOf("you there", "are you there", "are you awake", "listening")) {
            val reply = when {
                isBn -> "হ্যাঁ Boss, আমি এখানেই আছি। বলুন।"
                isHindi -> "Haan Boss, bilkul yahin hoon. Boliye!"
                else -> "Right here, Boss. Listening."
            }
            return FastReply(reply, NexorEmotion.CONFIDENT, "FAST_PRESENCE")
        }

        // 3. Identity quick check
        if (normalized in setOf("who are you", "what is your name", "whats your name", "what's your name", "তুমি কে", "তুম কে")) {
            val reply = when {
                isBn -> "আমি নেক্সর, Boss — এনআর গ্রুপের তৈরি আপনার পার্সোনাল এআই।"
                isHindi -> "Main NEXOR hoon Boss — NR Group dwara banaya gaya aapka personal AI companion."
                else -> "I'm NEXOR, Boss — your personal AI companion built by NR Group."
            }
            return FastReply(reply, NexorEmotion.CONFIDENT, "FAST_IDENTITY")
        }

        // 4. Gratitude
        if (normalized in setOf(
                "thanks", "thank you", "thank u", "thx", "ty", "thanks a lot", "thank you so much",
                "shukriya", "dhanyawad", "dhanyavaad", "dhonnobad", "ধন্যবাদ"
            )
        ) {
            val reply = when {
                isBn -> "স্বাগতম Boss! যেকোনো সময় বলবেন।"
                isHindi -> "Hamesha haazir hoon, Boss! Aur kuch chahiye ho toh bolna."
                style == "PLAYFUL" -> "Anytime, Boss! Keeping things smooth is what I do."
                else -> "Anytime, Boss! Always got your back."
            }
            return FastReply(reply, NexorEmotion.CARING, "FAST_THANKS")
        }

        // 5. Farewells
        if (normalized in setOf("bye", "goodbye", "good bye", "see you", "see ya", "later", "chalta hoon", "বিদায়")) {
            val reply = when {
                isBn -> "টাটা Boss! প্রয়োজন হলেই ডাকবেন।"
                isHindi -> "Bye Boss! Jab zaroorat ho bas awaz de dena."
                else -> "Catch you later, Boss! Just say Hey NR whenever you need me."
            }
            return FastReply(reply, NexorEmotion.CARING, "FAST_FAREWELL")
        }

        // 6. Simple acknowledgments
        if (normalized in setOf("ok", "okay", "k", "cool", "nice", "awesome", "great", "got it", "theek hai", "accha", "thik hai", "দারুণ", "বেশ")) {
            val reply = when {
                isBn -> "ঠিক আছে Boss, আমি তৈরি।"
                isHindi -> "Theek hai Boss, main yahin hoon."
                else -> "Got it, Boss."
            }
            return FastReply(reply, NexorEmotion.CONFIDENT, "FAST_ACK")
        }

        return null
    }

    private fun isBengali(raw: String, lower: String): Boolean {
        if (raw.any { it in '\u0980'..'\u09FF' }) return true
        val bnWords = setOf("kemon", "achho", "acho", "achis", "nomoshkar", "dhonnobad", "khobor", "ki")
        return lower.split(" ").any { it in bnWords }
    }

    private fun isHindiOrHinglish(raw: String, lower: String): Boolean {
        if (raw.any { it in '\u0900'..'\u097F' }) return true
        val hiWords = setOf(
            "namaste", "namaskar", "pranam", "kaise", "kya", "haal", "shukriya",
            "dhanyawad", "dhanyavaad", "theek", "thik", "accha", "chalta", "suprabhat", "shubh"
        )
        return lower.split(" ").any { it in hiWords }
    }
}
