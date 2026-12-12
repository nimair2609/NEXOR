package com.example.data.repository

import com.example.data.local.dao.CallScriptDao
import com.example.data.local.entity.CallScriptEntity
import com.example.security.NexorCryptoManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class CallScriptProfile(val id: String, val displayName: String) {
    PERSONAL("PERSONAL", "Personal"),
    BUSINESS("BUSINESS", "Business")
}

enum class CallScriptSection(val key: String, val label: String) {
    GREETING("greeting", "1. Greeting"),
    INTRO("intro", "2. AI Receptionist Introduction"),
    CALLER_ID("callerId", "3. Caller Identification"),
    PURPOSE("purpose", "4. Purpose Inquiry"),
    GENERAL_QUESTIONS("generalQuestions", "5. General Questions"),
    EMERGENCY("emergency", "6. Emergency / Urgent Escalation"),
    HOLD("hold", "7. Hold Message"),
    TRANSFER("transfer", "8. Call Transfer Message"),
    UNAVAILABLE("unavailable", "9. Unavailable / Message Taking"),
    CLOSING("closing", "10. Closing")
}

data class CallScriptTemplate(
    val profileId: String = CallScriptProfile.PERSONAL.id,
    val profileDisplayName: String = CallScriptProfile.PERSONAL.displayName,
    val companyName: String = "NR Group",
    val language: String = "AUTO", // EN-IN, HI-IN, HINGLISH, AUTO
    val greeting: String = "",
    val intro: String = "",
    val callerId: String = "",
    val purpose: String = "",
    val generalQuestions: String = "",
    val emergency: String = "",
    val hold: String = "",
    val transfer: String = "",
    val unavailable: String = "",
    val closing: String = "",
    val updatedAtMs: Long = 0L,
    val isCustomized: Boolean = false
) {
    fun valueFor(section: CallScriptSection): String = when (section) {
        CallScriptSection.GREETING -> greeting
        CallScriptSection.INTRO -> intro
        CallScriptSection.CALLER_ID -> callerId
        CallScriptSection.PURPOSE -> purpose
        CallScriptSection.GENERAL_QUESTIONS -> generalQuestions
        CallScriptSection.EMERGENCY -> emergency
        CallScriptSection.HOLD -> hold
        CallScriptSection.TRANSFER -> transfer
        CallScriptSection.UNAVAILABLE -> unavailable
        CallScriptSection.CLOSING -> closing
    }

    fun withSection(section: CallScriptSection, text: String): CallScriptTemplate = when (section) {
        CallScriptSection.GREETING -> copy(greeting = text, isCustomized = true)
        CallScriptSection.INTRO -> copy(intro = text, isCustomized = true)
        CallScriptSection.CALLER_ID -> copy(callerId = text, isCustomized = true)
        CallScriptSection.PURPOSE -> copy(purpose = text, isCustomized = true)
        CallScriptSection.GENERAL_QUESTIONS -> copy(generalQuestions = text, isCustomized = true)
        CallScriptSection.EMERGENCY -> copy(emergency = text, isCustomized = true)
        CallScriptSection.HOLD -> copy(hold = text, isCustomized = true)
        CallScriptSection.TRANSFER -> copy(transfer = text, isCustomized = true)
        CallScriptSection.UNAVAILABLE -> copy(unavailable = text, isCustomized = true)
        CallScriptSection.CLOSING -> copy(closing = text, isCustomized = true)
    }

    fun render(
        section: CallScriptSection,
        ownerName: String,
        callerName: String,
        callerNumber: String = "",
        companyOverride: String? = null,
        nowMs: Long = System.currentTimeMillis()
    ): String {
        val raw = valueFor(section)
        val timeText = SimpleDateFormat("hh:mm a", Locale.US).format(Date(nowMs))
        val effectiveCompany = companyOverride?.takeIf { it.isNotBlank() } ?: companyName.ifBlank { "NR Group" }
        val effectiveCaller = callerName.takeIf { it.isNotBlank() && it != "Unknown Caller" } ?: "there"
        val effectiveNumber = callerNumber.takeIf { it.isNotBlank() } ?: "hidden number"
        return raw
            .replace("{ownerName}", ownerName.ifBlank { "Nimai" })
            .replace("{callerName}", effectiveCaller)
            .replace("{companyName}", effectiveCompany)
            .replace("{callerNumber}", effectiveNumber)
            .replace("{time}", timeText)
            .replace("  ", " ")
            .trim()
    }
}

class CallScriptRepository(
    private val dao: CallScriptDao,
    private val cryptoManager: NexorCryptoManager = NexorCryptoManager()
) {

    fun observeProfile(
        profile: CallScriptProfile,
        language: String = "AUTO"
    ): Flow<CallScriptTemplate> =
        dao.observeProfile(profile.id).map { entity ->
            entity?.let { decryptEntity(it) } ?: defaultTemplate(profile, language)
        }

    fun observeAllProfiles(): Flow<List<CallScriptTemplate>> =
        dao.observeAllFlow().map { list ->
            val byId = list.associateBy { it.profileId.uppercase(Locale.ROOT) }
            CallScriptProfile.entries.map { profile ->
                byId[profile.id]?.let { decryptEntity(it) } ?: defaultTemplate(profile, "AUTO")
            }
        }

    suspend fun getProfileSnapshot(
        profile: CallScriptProfile,
        language: String = "AUTO"
    ): CallScriptTemplate {
        val existing = dao.getProfile(profile.id)
        if (existing != null) return decryptEntity(existing)
        val seeded = defaultTemplate(profile, language)
        dao.upsert(encryptTemplate(seeded))
        return seeded
    }

    suspend fun ensureDefaultsSeeded() {
        CallScriptProfile.entries.forEach { profile ->
            if (dao.getProfile(profile.id) == null) {
                dao.upsert(encryptTemplate(defaultTemplate(profile, "AUTO")))
            }
        }
    }

    suspend fun saveTemplate(template: CallScriptTemplate) {
        val stamped = template.copy(
            updatedAtMs = System.currentTimeMillis(),
            isCustomized = true
        )
        dao.upsert(encryptTemplate(stamped))
    }

    suspend fun restoreDefaults(
        profile: CallScriptProfile,
        language: String = "AUTO"
    ): CallScriptTemplate {
        val defaults = defaultTemplate(profile, language).copy(
            updatedAtMs = System.currentTimeMillis(),
            isCustomized = false
        )
        dao.upsert(encryptTemplate(defaults))
        return defaults
    }

    private fun encryptTemplate(t: CallScriptTemplate): CallScriptEntity =
        CallScriptEntity(
            profileId = t.profileId,
            profileDisplayName = t.profileDisplayName,
            companyName = cryptoManager.encrypt(t.companyName),
            language = t.language,
            greetingScript = cryptoManager.encrypt(t.greeting),
            introScript = cryptoManager.encrypt(t.intro),
            callerIdScript = cryptoManager.encrypt(t.callerId),
            purposeScript = cryptoManager.encrypt(t.purpose),
            generalQuestionsScript = cryptoManager.encrypt(t.generalQuestions),
            emergencyScript = cryptoManager.encrypt(t.emergency),
            holdScript = cryptoManager.encrypt(t.hold),
            transferScript = cryptoManager.encrypt(t.transfer),
            unavailableScript = cryptoManager.encrypt(t.unavailable),
            closingScript = cryptoManager.encrypt(t.closing),
            updatedAtMs = t.updatedAtMs,
            isCustomized = t.isCustomized
        )

    private fun decryptEntity(e: CallScriptEntity): CallScriptTemplate =
        CallScriptTemplate(
            profileId = e.profileId,
            profileDisplayName = e.profileDisplayName,
            companyName = cryptoManager.decrypt(e.companyName).ifBlank { "NR Group" },
            language = e.language,
            greeting = cryptoManager.decrypt(e.greetingScript),
            intro = cryptoManager.decrypt(e.introScript),
            callerId = cryptoManager.decrypt(e.callerIdScript),
            purpose = cryptoManager.decrypt(e.purposeScript),
            generalQuestions = cryptoManager.decrypt(e.generalQuestionsScript),
            emergency = cryptoManager.decrypt(e.emergencyScript),
            hold = cryptoManager.decrypt(e.holdScript),
            transfer = cryptoManager.decrypt(e.transferScript),
            unavailable = cryptoManager.decrypt(e.unavailableScript),
            closing = cryptoManager.decrypt(e.closingScript),
            updatedAtMs = e.updatedAtMs,
            isCustomized = e.isCustomized
        )

    companion object {
        fun defaultTemplate(
            profile: CallScriptProfile,
            language: String = "AUTO"
        ): CallScriptTemplate {
            val lang = language.uppercase(Locale.ROOT)
            return when {
                profile == CallScriptProfile.BUSINESS && lang == "HI-IN" -> CallScriptTemplate(
                    profileId = profile.id,
                    profileDisplayName = profile.displayName,
                    companyName = "NR Group",
                    language = lang,
                    greeting = "नमस्ते, {companyName} की कॉल लाइन पर आपका स्वागत है।",
                    intro = "मैं NEXOR बोल रहा हूँ, {ownerName} का AI असिस्टेंट। {ownerName} अभी मीटिंग में हैं, मैं आपकी कैसे मदद कर सकता हूँ?",
                    callerId = "कृपया अपना पूरा नाम और कंपनी या संस्था बताएं ताकि मैं सही नोट रख सकूँ।",
                    purpose = "आप किस काम या प्रोजेक्ट के सिलसिले में संपर्क कर रहे हैं?",
                    generalQuestions = "क्या इसके लिए कोई समय-सीमा, मीटिंग स्लॉट या रेफरेंस नंबर है?",
                    emergency = "समझ गया, यह काफी ज़रूरी लग रहा है। मैं अभी {ownerName} को इमरजेंसी अलर्ट भेज रहा हूँ, कृपया लाइन पर बने रहें।",
                    hold = "कृपया थोड़ा होल्ड करें, मैं {ownerName} से कन्फर्म कर रहा हूँ।",
                    transfer = "मैं आपकी कॉल अभी {ownerName} को ट्रांसफर कर रहा हूँ, कृपया जुड़े रहें।",
                    unavailable = "{ownerName} अभी उपलब्ध नहीं हैं। क्या आप चाहेंगे कि मैं आपका संदेश उनके लिए नोट कर लूँ?",
                    closing = "कॉल करने के लिए धन्यवाद {callerName}। मैंने आपकी जानकारी {ownerName} के लिए सेव कर ली है।",
                    isCustomized = false
                )
                profile == CallScriptProfile.BUSINESS && lang == "HINGLISH" -> CallScriptTemplate(
                    profileId = profile.id,
                    profileDisplayName = profile.displayName,
                    companyName = "NR Group",
                    language = lang,
                    greeting = "Hello! {companyName} call desk mein aapka swagat hai.",
                    intro = "Main NEXOR bol raha hoon, {ownerName} ka AI assistant. {ownerName} abhi busy hain, main aapki kaise help kar sakta hoon?",
                    callerId = "Please apna naam aur company bata dijiye taaki main proper note save kar sakoon.",
                    purpose = "Aap kis business ya project ke baare mein baat karna chahte hain?",
                    generalQuestions = "Kya koi deadline, callback time, ya reference detail share karni hai?",
                    emergency = "Samajh gaya, yeh urgent lag raha hai. Main turant {ownerName} ko live alert bhej raha hoon, please line par rahiye.",
                    hold = "Ek second hold kijiye please, main {ownerName} se check kar raha hoon.",
                    transfer = "Main aapki call abhi {ownerName} ko transfer kar raha hoon, please connected rahiye.",
                    unavailable = "{ownerName} abhi available nahi hain. Kya main aapka message unke liye record kar loon?",
                    closing = "Thank you {callerName}! Maine saari details {ownerName} ke liye note kar li hain. Have a great day!",
                    isCustomized = false
                )
                profile == CallScriptProfile.BUSINESS -> CallScriptTemplate(
                    profileId = profile.id,
                    profileDisplayName = profile.displayName,
                    companyName = "NR Group",
                    language = lang,
                    greeting = "Hello, thank you for calling {ownerName}'s desk at {companyName}.",
                    intro = "I am NEXOR, {ownerName}'s AI assistant. {ownerName} is currently tied up, so I am handling calls right now. How may I assist you?",
                    callerId = "May I have your full name and organization for our call log?",
                    purpose = "Could you briefly share what this call is regarding?",
                    generalQuestions = "Is there a specific timeline, reference, or preferred callback window I should note for {ownerName}?",
                    emergency = "I hear that this is urgent. I am escalating this immediately to {ownerName} right now — please stay on the line.",
                    hold = "Please hold for a moment while I connect with {ownerName}.",
                    transfer = "I am transferring you directly to {ownerName} now. Please hold on.",
                    unavailable = "{ownerName} is unable to take the call right now. Would you like me to take a detailed message and priority callback request?",
                    closing = "Thank you for calling {companyName}, {callerName}. I have logged everything for {ownerName} to review right away.",
                    isCustomized = false
                )
                lang == "HI-IN" -> CallScriptTemplate(
                    profileId = profile.id,
                    profileDisplayName = profile.displayName,
                    companyName = "NR Group",
                    language = lang,
                    greeting = "नमस्ते {callerName}!",
                    intro = "मैं NEXOR बोल रहा हूँ, {ownerName} का AI असिस्टेंट। बॉस अभी व्यस्त हैं, इसलिए मैं कॉल संभाल रहा हूँ। बताइए मैं आपकी कैसे मदद कर सकता हूँ?",
                    callerId = "माफ़ कीजिए, क्या आप अपना नाम बता सकते हैं?",
                    purpose = "आप किस बारे में बात करना चाहते हैं ताकि मैं बॉस को बता सकूँ?",
                    generalQuestions = "क्या इसमें कोई ज़रूरी समय या तारीख़ है जो मुझे नोट करनी चाहिए?",
                    emergency = "मैं समझ रहा हूँ कि यह इमरजेंसी है। मैं तुरंत बॉस को अलर्ट भेज रहा हूँ, कृपया लाइन पर बने रहें।",
                    hold = "कृपया एक पल होल्ड करें, मैं अभी बॉस से संपर्क कर रहा हूँ।",
                    transfer = "मैं आपकी कॉल अभी {ownerName} को ट्रांसफर कर रहा हूँ।",
                    unavailable = "बॉस अभी कॉल नहीं उठा सकते। क्या मैं आपका संदेश लिख लूँ?",
                    closing = "धन्यवाद {callerName}! मैंने आपका संदेश {ownerName} के लिए सेव कर लिया है।",
                    isCustomized = false
                )
                lang == "HINGLISH" -> CallScriptTemplate(
                    profileId = profile.id,
                    profileDisplayName = profile.displayName,
                    companyName = "NR Group",
                    language = lang,
                    greeting = "Hello {callerName}!",
                    intro = "Main NEXOR hoon, {ownerName} ka AI assistant. Boss abhi thode busy hain, toh main call handle kar raha hoon. Bataiye kaise help kar sakta hoon?",
                    callerId = "Aapka naam kya note karoon please?",
                    purpose = "Aap kis baare mein call kar rahe hain taaki main Boss ko exact update de sakoon?",
                    generalQuestions = "Koi urgent deadline ya preferred callback time hai jo main note kar loon?",
                    emergency = "Samajh gaya, yeh kaafi urgent hai. Main abhi turant {ownerName} ko live escalate kar raha hoon, please line par rahiye.",
                    hold = "Please thoda hold kijiye, main {ownerName} se check kar raha hoon.",
                    transfer = "Main aapki call abhi {ownerName} ko transfer kar raha hoon.",
                    unavailable = "{ownerName} abhi free nahi hain. Kya main unke liye aapka message note kar loon?",
                    closing = "Thank you {callerName}! Maine aapka message {ownerName} ke liye save kar liya hai.",
                    isCustomized = false
                )
                else -> CallScriptTemplate(
                    profileId = profile.id,
                    profileDisplayName = profile.displayName,
                    companyName = "NR Group",
                    language = lang,
                    greeting = "Hello {callerName}!",
                    intro = "This is NEXOR, the AI assistant of {ownerName}. Boss is busy right now, so I'm handling the call. How can I help you?",
                    callerId = "May I know your name so I can pass it along accurately?",
                    purpose = "Could you please share why you are calling so I can brief {ownerName}?",
                    generalQuestions = "Is there a specific time, date, or action item I should include in my note?",
                    emergency = "I understand this is urgent. I am alerting {ownerName} immediately with high priority — please stay on the line.",
                    hold = "Please hold on for just a moment while I check with {ownerName}.",
                    transfer = "Transferring your call directly to {ownerName} now. Please hold.",
                    unavailable = "{ownerName} is unavailable right now. Would you like me to take a message so Boss can get back to you?",
                    closing = "Thank you for calling, {callerName}. I have saved all the details for {ownerName}. Have a good day!",
                    isCustomized = false
                )
            }
        }
    }
}
