package com.example.engine.ai

import com.example.alarm.NaturalTimeParser
import com.example.alarm.TimeParseResult
import com.example.data.local.entity.MemoryEntity
import com.example.data.repository.MemoryRepository
import com.example.engine.control.WhatsAppReplyTone
import com.example.engine.task.CapabilityRegistry
import com.example.engine.task.StepCondition
import com.example.engine.task.TaskClarificationRequest
import com.example.engine.task.TaskPlan
import com.example.engine.task.TaskStep
import org.json.JSONObject
import java.util.Locale

sealed class PlannerDecision {
    data class PlanReady(val plan: TaskPlan) : PlannerDecision()
    data class ClarificationNeeded(
        val request: TaskClarificationRequest,
        val speechResponse: String
    ) : PlannerDecision()
    data object NotHandledOffline : PlannerDecision()
}

data class ParsedAiPlanDirective(
    val spokenText: String,
    val plan: TaskPlan?
)

/**
 * Multilingual Natural-Language Intent & Task Planner (English, Hindi, Hinglish).
 *
 * Responsibilities:
 * - Parses single-step and multi-step requests into structured [TaskPlan] DAGs.
 * - Links dependent steps via `${stepId.outputKey}` placeholders (e.g. find contact -> call/message).
 * - Resolves ambiguous inputs with clarifying questions before running external side effects.
 * - Parses and validates LLM-generated `<<NEXOR_PLAN:{...}>>` plans against [CapabilityRegistry].
 */
class IntentPlannerEngine(
    private val capabilityRegistry: CapabilityRegistry
) {

    fun detectLanguage(rawText: String): String {
        val text = rawText.trim()
        if (text.any { it in '\u0980'..'\u09FF' }) return "bn-IN"
        if (text.any { it in '\u0900'..'\u097F' }) return "hi-IN"
        val lower = text.lowercase(Locale.ROOT)
        val hinglishTokens = setOf(
            "karo", "karna", "kardo", "bhejo", "bhej", "batao", "lagao", "kholo", "chalu",
            "band", "badhao", "kam", "likho", "padho", "kal", "aaj", "subah", "shaam",
            "raat", "mujhe", "mera", "meri", "mere", "usse", "usko", "unko", "aur", "phir",
            "ki", "ko", "mein", "ka", "ke", "yaad", "rakho", "dhundo", "nikalo", "jalao",
            "bujhao", "kisko", "uthao", "kaato"
        )
        val words = lower.split(Regex("[\\s,?!.]+")).filter { it.isNotBlank() }
        return if (words.any { it in hinglishTokens }) "HINGLISH" else "en-IN"
    }

    /**
     * Parses a natural-language command into either a single-step or multi-step [TaskPlan],
     * a clarification prompt, or delegates back to legacy/conversational engines.
     */
    fun planOffline(
        rawPrompt: String,
        personalMemories: List<MemoryEntity> = emptyList()
    ): PlannerDecision {
        val clean = rawPrompt.trim()
        if (clean.isBlank()) return PlannerDecision.NotHandledOffline
        val lang = detectLanguage(clean)
        val lower = clean.lowercase(Locale.ROOT)

        // 1. Linked Contact Lookup + Call ("Search Rahul's number and call him" / "Rahul ka number dhundo aur call karo")
        val findAndCallRegex = Regex(
            "(?:search|find|look\\s+up|dhundo|nikalo)\\s+([a-zA-Z0-9\\s]{1,28}?)(?:'s|s|\\s+ka|\\s+ki)?\\s+(?:phone\\s+)?number\\s+(?:and|aur|then|phir)\\s+(?:call|dial|phone|ring)\\s+(?:him|her|them|it|karo|kar\\s+do|lagao)",
            RegexOption.IGNORE_CASE
        )
        val findAndCallHinglishSovRegex = Regex(
            "([a-zA-Z0-9\\s]{1,28}?)(?:\\s+ka|\\s+ki|'s)\\s+(?:phone\\s+)?number\\s+(?:dhundo|nikalo|search\\s+karo|find\\s+karo)\\s+(?:and|aur|then|phir)\\s+(?:usse\\s+|usko\\s+)?(?:call|phone|dial)\\s+(?:karo|kar\\s+do|lagao)",
            RegexOption.IGNORE_CASE
        )
        val findCallName = findAndCallRegex.find(clean)?.groupValues?.get(1)?.trim()
            ?: findAndCallHinglishSovRegex.find(clean)?.groupValues?.get(1)?.trim()
        if (!findCallName.isNullOrBlank()) {
            val name = findCallName
            val findId = "step_find_contact"
            val callId = "step_place_call"
            return PlannerDecision.PlanReady(
                TaskPlan(
                    originalRequest = clean,
                    detectedLanguage = lang,
                    summary = "Look up $name's number and place call",
                    steps = listOf(
                        TaskStep(
                            stepId = findId,
                            capabilityId = "contacts.find",
                            title = "Find contact number for $name",
                            inputParams = mapOf("query" to name)
                        ),
                        TaskStep(
                            stepId = callId,
                            capabilityId = "telecom.place_call",
                            title = "Call \${$findId.displayName}",
                            inputParams = mapOf(
                                "contact" to "\${$findId.displayName}",
                                "phoneNumber" to "\${$findId.phoneNumber}"
                            ),
                            dependsOn = listOf(findId),
                            condition = StepCondition(
                                sourceStepId = findId,
                                outputKey = "phoneNumber",
                                requireNonBlank = true
                            ),
                            isExternallyVisibleSideEffect = true
                        )
                    )
                )
            )
        }

        // 2. Active Call Voice Controls (Answer / Hang up / Mute / Speaker / Hold)
        if (lower.matches(Regex("^(?:answer|pick\\s+up|accept)\\s+(?:the\\s+)?(?:incoming\\s+)?call.*")) ||
            lower.contains("call uthao") || lower.contains("phone uthao") || lower.contains("call receive karo")
        ) {
            return PlannerDecision.PlanReady(
                singleStepPlan(clean, lang, "Answer incoming call", "telecom.answer_call", "Answer call", external = true)
            )
        }
        if (lower.matches(Regex("^(?:end|hang\\s+up|disconnect|cut)\\s+(?:the\\s+)?call.*")) ||
            lower.contains("call kaato") || lower.contains("phone kaato") || lower.contains("call band karo")
        ) {
            return PlannerDecision.PlanReady(
                singleStepPlan(clean, lang, "End active call", "telecom.end_call", "End call", external = true)
            )
        }
        if (lower.contains("mute call") || lower.contains("mute my call") || lower.contains("call mute karo")) {
            return PlannerDecision.PlanReady(
                singleStepPlan(clean, lang, "Mute active call", "telecom.mute", "Mute call", mapOf("muted" to "true"))
            )
        }
        if (lower.contains("unmute call") || lower.contains("unmute my call") || lower.contains("call unmute karo")) {
            return PlannerDecision.PlanReady(
                singleStepPlan(clean, lang, "Unmute active call", "telecom.mute", "Unmute call", mapOf("muted" to "false"))
            )
        }
        if (lower.contains("speaker on") || lower.contains("turn on speaker") || lower.contains("speaker chalu karo")) {
            return PlannerDecision.PlanReady(
                singleStepPlan(clean, lang, "Switch call to speakerphone", "telecom.speaker", "Speakerphone ON", mapOf("enabled" to "true"))
            )
        }
        if (lower.contains("speaker off") || lower.contains("turn off speaker") || lower.contains("speaker band karo")) {
            return PlannerDecision.PlanReady(
                singleStepPlan(clean, lang, "Switch call off speakerphone", "telecom.speaker", "Speakerphone OFF", mapOf("enabled" to "false"))
            )
        }
        if (lower.contains("hold call") || lower.contains("put call on hold") || lower.contains("call hold karo")) {
            return PlannerDecision.PlanReady(
                singleStepPlan(clean, lang, "Toggle call hold", "telecom.hold", "Hold call")
            )
        }

        // 3. Compound Multi-Step Commands separated by and / aur / then / phir (except inside message text or search queries)
        val isSingleComposition = lower.contains(" saying ") || lower.contains(" ki ") ||
            lower.startsWith("send ") || lower.startsWith("tell ") ||
            lower.startsWith("whatsapp ") || lower.startsWith("search ") || lower.startsWith("find ")
        if (!isSingleComposition &&
            Regex("\\s+(?:and|aur|then|phir)\\s+", RegexOption.IGNORE_CASE).containsMatchIn(clean)
        ) {
            val parts = clean.split(Regex("\\s+(?:and|aur|then|phir)\\s+", RegexOption.IGNORE_CASE))
                .map { it.trim() }
                .filter { it.isNotBlank() }
            if (parts.size >= 2) {
                val plannedSteps = mutableListOf<TaskStep>()
                var priorStepId: String? = null
                parts.forEachIndexed { idx, part ->
                    val single = parseSingleClauseToStep(
                        clause = part,
                        stepIndex = idx + 1,
                        previousStepId = priorStepId,
                        personalMemories = personalMemories
                    )
                    if (single != null) {
                        val linked = if (priorStepId != null) {
                            single.copy(dependsOn = listOf(priorStepId!!))
                        } else {
                            single
                        }
                        plannedSteps.add(linked)
                        priorStepId = linked.stepId
                    }
                }
                if (plannedSteps.size >= 2) {
                    return PlannerDecision.PlanReady(
                        TaskPlan(
                            originalRequest = clean,
                            detectedLanguage = lang,
                            summary = plannedSteps.joinToString(" -> ") { it.title },
                            steps = plannedSteps
                        )
                    )
                }
            }
        }

        // 3b. Persistent Alarms & Reminders (EN / Hindi / Hinglish + ambiguity clarification)
        planAlarmOrReminderDecision(clean, lower, lang)?.let { return it }

        // 4. Single-step new / expanded universal phone operator clauses
        val singleStep = parseSingleClauseToStep(
            clause = clean,
            stepIndex = 1,
            previousStepId = null,
            personalMemories = personalMemories,
            onlyExpandedUniversalClauses = true
        )
        if (singleStep != null) {
            return PlannerDecision.PlanReady(
                TaskPlan(
                    originalRequest = clean,
                    detectedLanguage = lang,
                    summary = singleStep.title,
                    steps = listOf(singleStep)
                )
            )
        }

        // Ambiguity check: user says "call" or "message" without naming anyone
        if (lower in setOf("call", "make a call", "phone karo", "call karo", "kisi ko call karo")) {
            return PlannerDecision.ClarificationNeeded(
                request = TaskClarificationRequest(
                    question = if (lang == "HINGLISH" || lang == "hi-IN") {
                        "Boss, kisko call lagana hai? Naam ya number bataiye."
                    } else {
                        "Who would you like me to call, Boss? Tell me a contact name or number."
                    },
                    slotName = "contact"
                ),
                speechResponse = if (lang == "HINGLISH" || lang == "hi-IN") {
                    "Boss, kisko call lagana hai? Naam ya number bataiye."
                } else {
                    "Who would you like me to call, Boss? Tell me a contact name or number."
                }
            )
        }

        return PlannerDecision.NotHandledOffline
    }

    /**
     * Parses structured multi-step plans emitted by Cloud or On-device LLMs:
     * `<<NEXOR_PLAN:{"summary":"...","steps":[{"id":"s1","capability":"contacts.find","args":{"query":"Rahul"}}]}>>`
     */
    fun parseStructuredPlan(rawAiReply: String, originalRequest: String): ParsedAiPlanDirective {
        val markerRegex = Regex("<<NEXOR_PLAN:(\\{.*?\\})>>", setOf(RegexOption.DOT_MATCHES_ALL))
        val match = markerRegex.find(rawAiReply)
            ?: return ParsedAiPlanDirective(spokenText = rawAiReply.trim(), plan = null)

        val cleanedSpeech = rawAiReply.removeRange(match.range).trim()
        return try {
            val root = JSONObject(match.groupValues[1])
            val summary = root.optString("summary", originalRequest).trim()
            val stepsArr = root.optJSONArray("steps")
                ?: return ParsedAiPlanDirective(cleanedSpeech, null)

            val validSteps = mutableListOf<TaskStep>()
            for (i in 0 until stepsArr.length()) {
                val obj = stepsArr.optJSONObject(i) ?: continue
                val capId = obj.optString("capability", "").trim()
                val descriptor = capabilityRegistry.get(capId) ?: continue // Allowlist check!

                val stepId = obj.optString("id", "step_${i + 1}").trim().ifBlank { "step_${i + 1}" }
                val title = obj.optString("title", descriptor.description).trim()
                val argsObj = obj.optJSONObject("args")
                val argsMap = mutableMapOf<String, String>()
                if (argsObj != null) {
                    val keys = argsObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        argsMap[k] = argsObj.opt(k)?.toString().orEmpty()
                    }
                }
                val depsArr = obj.optJSONArray("dependsOn")
                val deps = buildList {
                    if (depsArr != null) {
                        for (d in 0 until depsArr.length()) {
                            depsArr.optString(d).takeIf { it.isNotBlank() }?.let { add(it) }
                        }
                    }
                }
                validSteps.add(
                    TaskStep(
                        stepId = stepId,
                        capabilityId = capId,
                        title = title,
                        inputParams = argsMap,
                        dependsOn = deps,
                        fallbackCapabilityId = descriptor.fallbackCapabilityId,
                        isExternallyVisibleSideEffect = descriptor.isExternallyVisibleSideEffect
                    )
                )
            }

            if (validSteps.isEmpty()) {
                ParsedAiPlanDirective(cleanedSpeech, null)
            } else {
                ParsedAiPlanDirective(
                    spokenText = cleanedSpeech,
                    plan = TaskPlan(
                        originalRequest = originalRequest,
                        detectedLanguage = detectLanguage(originalRequest),
                        summary = summary,
                        steps = validSteps
                    )
                )
            }
        } catch (_: Exception) {
            ParsedAiPlanDirective(cleanedSpeech.ifBlank { rawAiReply.trim() }, null)
        }
    }

    private fun parseSingleClauseToStep(
        clause: String,
        stepIndex: Int,
        previousStepId: String?,
        personalMemories: List<MemoryEntity>,
        onlyExpandedUniversalClauses: Boolean = false
    ): TaskStep? {
        val clean = clause.trim()
        val lower = clean.lowercase(Locale.ROOT)
        val stepId = "step_$stepIndex"

        // Brightness control
        if (lower.contains("brightness")) {
            val pct = Regex("(\\d{1,3})\\s*%?").find(lower)?.groupValues?.get(1)?.toIntOrNull()
            val params = when {
                pct != null -> mapOf("percent" to pct.coerceIn(5, 100).toString())
                lower.contains("max") || lower.contains("full") -> mapOf("direction" to "MAX")
                lower.contains("min") || lower.contains("low") -> mapOf("direction" to "MIN")
                lower.contains("down") || lower.contains("decrease") || lower.contains("kam") -> mapOf("direction" to "DOWN")
                else -> mapOf("direction" to "UP")
            }
            return TaskStep(stepId, "system.brightness", "Adjust screen brightness", params)
        }

        // Camera launch
        if (lower == "open camera" || lower == "camera kholo" || lower == "take a photo" ||
            lower == "take photo" || lower == "photo khicho" || lower == "record video"
        ) {
            val mode = if (lower.contains("video")) "VIDEO" else "PHOTO"
            return TaskStep(stepId, "camera.open", "Open Camera ($mode)", mapOf("mode" to mode))
        }

        // System File / Document picker
        if (lower == "open files" || lower == "pick a file" || lower == "open document" ||
            lower.contains("files kholo") || lower.contains("document pick")
        ) {
            return TaskStep(stepId, "files.open_picker_info", "Open Android file picker", emptyMap())
        }

        // Create Contact ("add contact Priya 9876543210" / "save contact Rahul 9988776655")
        val createContactRegex = Regex(
            "(?:create|add|save)\\s+contact\\s+([a-zA-Z\\s]{1,30}?)\\s+(\\+?\\d[\\d\\s-]{6,15})",
            RegexOption.IGNORE_CASE
        )
        createContactRegex.find(clean)?.let { m ->
            val name = m.groupValues[1].trim()
            val num = m.groupValues[2].replace(Regex("\\s+"), "")
            return TaskStep(
                stepId = stepId,
                capabilityId = "contacts.create",
                title = "Save contact $name",
                inputParams = mapOf("name" to name, "phoneNumber" to num)
            )
        }

        // Favourite Contact ("add Priya to favourites" / "star Rahul in favourites")
        val favRegex = Regex(
            "(?:add|mark|star)\\s+([a-zA-Z0-9\\s]{1,28}?)\\s+(?:to|in|as)\\s+(?:my\\s+)?favou?rites?",
            RegexOption.IGNORE_CASE
        )
        favRegex.find(clean)?.let { m ->
            val name = m.groupValues[1].trim()
            return TaskStep(
                stepId = stepId,
                capabilityId = "contacts.toggle_favourite",
                title = "Add $name to Favourites",
                inputParams = mapOf("contact" to name, "starred" to "true")
            )
        }

        // Explicit percentage volume ("set volume to 60%")
        val volumePctRegex = Regex("(?:set\\s+)?volume\\s+(?:to\\s+)?(\\d{1,3})\\s*%?", RegexOption.IGNORE_CASE)
        volumePctRegex.find(clean)?.let { m ->
            val pct = m.groupValues[1].toIntOrNull()?.coerceIn(0, 100) ?: 50
            return TaskStep(stepId, "system.volume", "Set volume to $pct%", mapOf("percent" to pct.toString()))
        }

        // Hindi / Hinglish Call commands ("Rahul ko call karo", "Priya ko phone lagao")
        val hiCallRegex = Regex("([a-zA-Z0-9+\\s]{1,30}?)\\s+ko\\s+(?:call|phone)\\s+(?:karo|lagao|kar\\s+do)", RegexOption.IGNORE_CASE)
        hiCallRegex.find(clean)?.let { m ->
            val target = m.groupValues[1].trim()
            return TaskStep(
                stepId = stepId,
                capabilityId = "telecom.place_call",
                title = "Call $target",
                inputParams = mapOf("contact" to target),
                isExternallyVisibleSideEffect = true
            )
        }

        // Hindi / Hinglish WhatsApp ("Neha ko WhatsApp karo ki ...")
        val hiWaRegex = Regex("([a-zA-Z0-9\\s]{1,28}?)\\s+ko\\s+whatsapp\\s+(?:karo|bhejo)\\s+(?:ki\\s+)?(.+)", RegexOption.IGNORE_CASE)
        hiWaRegex.find(clean)?.let { m ->
            val recipient = m.groupValues[1].trim()
            val msg = m.groupValues[2].trim()
            return TaskStep(
                stepId = stepId,
                capabilityId = "messaging.send_whatsapp",
                title = "Send WhatsApp message to $recipient",
                inputParams = mapOf("recipient" to recipient, "message" to msg, "tone" to WhatsAppReplyTone.HINGLISH.name),
                isExternallyVisibleSideEffect = true
            )
        }

        // Quick Connectivity panel ("wifi panel kholo" / "quick wifi")
        if (lower.contains("wifi panel") || lower.contains("internet panel")) {
            return TaskStep(
                stepId,
                "system.open_settings",
                "Open Connectivity panel",
                mapOf("type" to "WIFI", "usePanel" to "true")
            )
        }

        // Compliant Screen Lock / Wake / Unlock Assist
        if (lower.contains("lock screen") || lower.contains("lock my phone") || lower.contains("lock the phone") ||
            lower.contains("lock device") || lower.contains("screen lock karo") || lower.contains("phone lock karo")
        ) {
            return TaskStep(stepId, "system.lock_screen", "Lock device screen", emptyMap())
        }
        if (lower.contains("wake screen") || lower.contains("wake up screen") || lower.contains("wake the screen")) {
            return TaskStep(stepId, "system.wake_screen", "Wake device screen", emptyMap())
        }
        if (lower.contains("unlock phone") || lower.contains("unlock my phone") || lower.contains("unlock screen") ||
            lower.contains("unlock device") || lower.contains("phone unlock karo")
        ) {
            return TaskStep(stepId, "system.unlock_assist", "Prompt secure device unlock", emptyMap())
        }

        // Embedded YouTube IFrame Player API playback
        val ytPlayRegex = Regex(
            "(?:play\\s+(.+?)\\s+on\\s+youtube|(?:play\\s+)?youtube\\s+(.+))",
            RegexOption.IGNORE_CASE
        )
        ytPlayRegex.find(clean)?.let { m ->
            val q = (m.groupValues[1].ifBlank { m.groupValues[2] }).trim()
            if (q.isNotBlank()) {
                return TaskStep(stepId, "media.youtube_play", "Play on YouTube: $q", mapOf("query" to q))
            }
        }

        // Media Shuffle & Repeat controls
        if (lower.contains("shuffle on") || lower.contains("turn on shuffle") || lower.contains("shuffle chalu")) {
            return TaskStep(stepId, "media.shuffle", "Turn shuffle ON", mapOf("state" to "ON"))
        }
        if (lower.contains("shuffle off") || lower.contains("turn off shuffle") || lower.contains("shuffle band")) {
            return TaskStep(stepId, "media.shuffle", "Turn shuffle OFF", mapOf("state" to "OFF"))
        }
        if (lower == "shuffle" || lower.contains("toggle shuffle")) {
            return TaskStep(stepId, "media.shuffle", "Toggle shuffle", mapOf("state" to "TOGGLE"))
        }
        if (lower.contains("repeat one") || lower.contains("repeat this song") || lower.contains("repeat current")) {
            return TaskStep(stepId, "media.repeat", "Repeat current track", mapOf("mode" to "ONE"))
        }
        if (lower.contains("repeat all") || lower.contains("repeat playlist")) {
            return TaskStep(stepId, "media.repeat", "Repeat playlist", mapOf("mode" to "ALL"))
        }
        if (lower.contains("repeat off") || lower.contains("stop repeat")) {
            return TaskStep(stepId, "media.repeat", "Turn repeat OFF", mapOf("mode" to "OFF"))
        }

        // Chronological Notification Queue Navigation
        if (lower.contains("next message") || lower.contains("next notification") ||
            lower.contains("read the next") || lower.contains("agla message")
        ) {
            return TaskStep(stepId, "notifications.next", "Read next unread message", emptyMap())
        }
        if (lower.contains("full message") || lower.contains("read full") || lower.contains("poora message") ||
            lower.contains("entire message")
        ) {
            return TaskStep(stepId, "notifications.read_full", "Read full active message", emptyMap())
        }
        if (lower.contains("stop reading") || lower.contains("padhna band")) {
            return TaskStep(stepId, "notifications.stop_reading", "Stop reading notifications", emptyMap())
        }

        if (onlyExpandedUniversalClauses) return null

        // --- General clauses usable inside Multi-Step Plans ("Turn on torch and set volume to 50%", etc.) ---
        if (lower.contains("torch on") || lower.contains("flashlight on") || lower.contains("torch jalao") || lower.contains("turn on torch") || lower.contains("turn on flashlight")) {
            return TaskStep(stepId, "system.flashlight", "Turn flashlight ON", mapOf("state" to "ON"))
        }
        if (lower.contains("torch off") || lower.contains("flashlight off") || lower.contains("torch band") || lower.contains("turn off torch") || lower.contains("turn off flashlight")) {
            return TaskStep(stepId, "system.flashlight", "Turn flashlight OFF", mapOf("state" to "OFF"))
        }
        if (lower.contains("volume up") || lower.contains("increase volume") || lower.contains("volume badhao") || lower.contains("aawaz badhao")) {
            return TaskStep(stepId, "system.volume", "Increase volume", mapOf("direction" to "UP"))
        }
        if (lower.contains("volume down") || lower.contains("decrease volume") || lower.contains("volume kam") || lower.contains("aawaz kam")) {
            return TaskStep(stepId, "system.volume", "Decrease volume", mapOf("direction" to "DOWN"))
        }
        if (lower == "mute" || lower.contains("mute volume") || lower.contains("mute phone")) {
            return TaskStep(stepId, "system.volume", "Mute audio", mapOf("direction" to "MUTE"))
        }
        if (lower.contains("wifi") && (lower.contains("open") || lower.contains("setting") || lower.contains("kholo"))) {
            return TaskStep(stepId, "system.open_settings", "Open Wi-Fi settings", mapOf("type" to "WIFI"))
        }
        if (lower.contains("bluetooth") && (lower.contains("open") || lower.contains("setting") || lower.contains("kholo"))) {
            return TaskStep(stepId, "system.open_settings", "Open Bluetooth settings", mapOf("type" to "BLUETOOTH"))
        }
        if (lower.contains("calendar") || lower.contains("schedule") || lower.contains("agenda")) {
            val hint = if (lower.contains("tomorrow") || lower.contains("kal")) "TOMORROW" else "TODAY"
            return TaskStep(stepId, "calendar.get_agenda", "Check $hint calendar agenda", mapOf("dayHint" to hint))
        }
        if (lower.startsWith("remind me to ")) {
            val title = clean.removePrefix("remind me to ").trim()
            return TaskStep(stepId, "calendar.create_reminder", "Create reminder: $title", mapOf("title" to title, "timeHint" to ""))
        }
        if (lower.contains("alarm")) {
            val parsed = parseAlarmHourMinute(lower)
            if (parsed != null) {
                return TaskStep(
                    stepId,
                    "alarm.set",
                    "Set alarm for %02d:%02d".format(parsed.first, parsed.second),
                    mapOf("hour" to parsed.first.toString(), "minute" to parsed.second.toString(), "label" to "NEXOR Alarm")
                )
            }
        }
        if (lower.startsWith("open ")) {
            val target = clean.substringAfter(" ").trim()
            return if (target.contains(".com") || target.contains(".in") || target.contains(".org")) {
                TaskStep(stepId, "browser.open_website", "Open website $target", mapOf("url" to target))
            } else {
                TaskStep(stepId, "apps.launch", "Open $target", mapOf("appName" to target))
            }
        }
        if (lower.startsWith("call ") || lower.startsWith("dial ")) {
            val rawTarget = clean.substringAfter(" ").trim()
            val usePreviousContact = previousStepId != null && rawTarget.lowercase() in setOf("him", "her", "them", "that number")
            val params = if (usePreviousContact) {
                mapOf("contact" to "\${$previousStepId.displayName}", "phoneNumber" to "\${$previousStepId.phoneNumber}")
            } else {
                mapOf("contact" to rawTarget)
            }
            return TaskStep(stepId, "telecom.place_call", "Call $rawTarget", params, isExternallyVisibleSideEffect = true)
        }
        if (lower.startsWith("play ")) {
            val q = clean.substringAfter(" ").trim()
            return TaskStep(stepId, "media.play_music", "Play music: $q", mapOf("query" to q))
        }
        if (lower.contains("pause music") || lower.contains("pause song")) {
            return TaskStep(stepId, "media.control", "Pause playback", mapOf("command" to "PAUSE"))
        }
        if (lower.contains("next song") || lower.contains("next track")) {
            return TaskStep(stepId, "media.control", "Next track", mapOf("command" to "NEXT"))
        }
        if (lower.startsWith("remember ")) {
            val body = clean.removePrefix("remember ").removePrefix("that ").trim()
            return TaskStep(
                stepId,
                "memory.save_memory",
                "Save memory",
                mapOf("category" to MemoryRepository.CATEGORY_PERMANENT, "title" to body.take(28), "content" to body)
            )
        }
        if (lower.contains("battery")) {
            return TaskStep(stepId, "system.status", "Check battery status", mapOf("kind" to "BATTERY"))
        }
        if (lower.contains("network") || lower.contains("internet status")) {
            return TaskStep(stepId, "system.status", "Check network status", mapOf("kind" to "NETWORK"))
        }
        if (lower.contains("time") && lower.length < 32) {
            return TaskStep(stepId, "system.status", "Check current time", mapOf("kind" to "TIME"))
        }

        // Saved memory hint check (unused warning guard)
        if (personalMemories.isNotEmpty() && lower == "my preferences") {
            return TaskStep(stepId, "memory.read_notes", "Read saved notes", emptyMap())
        }

        return null
    }

    private fun planAlarmOrReminderDecision(
        clean: String,
        lower: String,
        lang: String
    ): PlannerDecision? {
        if (lower.contains("show alarm") || lower.contains("list alarm") || lower.contains("my alarms") ||
            lower.contains("alarm dikhao") || lower.contains("alarms batao")
        ) {
            return PlannerDecision.PlanReady(
                singleStepPlan(clean, lang, "List scheduled alarms", "alarm.list", "List alarms")
            )
        }
        if (lower.contains("cancel alarm") || lower.contains("delete alarm") || lower.contains("turn off alarm") ||
            lower.contains("alarm band") || lower.contains("alarm hatao")
        ) {
            val query = clean.replace(Regex("^(?:cancel|delete|remove|turn\\s+off)\\s+(?:the\\s+)?(?:my\\s+)?alarms?\\s*", RegexOption.IGNORE_CASE), "").trim()
            return PlannerDecision.PlanReady(
                singleStepPlan(clean, lang, "Cancel alarm", "alarm.cancel", "Cancel alarm", mapOf("query" to query))
            )
        }
        if (lower.contains("snooze alarm") || lower.contains("alarm snooze")) {
            return PlannerDecision.PlanReady(
                singleStepPlan(clean, lang, "Snooze alarm 10 minutes", "alarm.snooze", "Snooze alarm", mapOf("minutes" to "10"))
            )
        }
        if (lower.contains("list reminder") || lower.contains("show reminder") || lower.contains("my reminders") ||
            lower.contains("reminder dikhao") || lower.contains("reminders batao")
        ) {
            return PlannerDecision.PlanReady(
                singleStepPlan(clean, lang, "List scheduled reminders", "reminder.list", "List reminders")
            )
        }
        if (lower.startsWith("delete reminder") || lower.startsWith("cancel reminder") || lower.startsWith("remove reminder")) {
            val q = clean.replace(Regex("^(?:delete|cancel|remove)\\s+(?:the\\s+)?(?:my\\s+)?reminders?\\s*", RegexOption.IGNORE_CASE), "").trim()
            return PlannerDecision.PlanReady(
                singleStepPlan(clean, lang, "Delete reminder", "reminder.delete", "Delete reminder", mapOf("query" to q))
            )
        }

        val isAlarmReq = (lower.contains("set") || lower.contains("lagao") || lower.contains("wake me") || lower.contains("uthana")) &&
            (lower.contains("alarm") || lower.contains("wake me"))
        if (isAlarmReq) {
            return when (val parsed = NaturalTimeParser.parse(clean, isAlarm = true)) {
                is TimeParseResult.Parsed -> PlannerDecision.PlanReady(
                    singleStepPlan(
                        clean,
                        lang,
                        "Set alarm for ${parsed.exactTimeDescription}",
                        "alarm.set",
                        "Set alarm (${parsed.exactTimeDescription})",
                        mapOf(
                            "hour" to parsed.hour24.toString(),
                            "minute" to parsed.minute.toString(),
                            "triggerAtMillis" to parsed.triggerAtMillis.toString(),
                            "repeatDaysCsv" to parsed.repeatDaysCsv,
                            "timeHint" to clean,
                            "label" to "NEXOR Alarm"
                        )
                    )
                )
                is TimeParseResult.NeedsClarification -> PlannerDecision.ClarificationNeeded(
                    request = TaskClarificationRequest(
                        question = parsed.question,
                        slotName = parsed.slotName,
                        targetStepId = "ALARM::$clean"
                    ),
                    speechResponse = parsed.question
                )
                TimeParseResult.Unparsed -> null
            }
        }

        val isReminderReq = lower.startsWith("remind me") || lower.contains("yaad dila") ||
            lower.startsWith("set a reminder") || lower.startsWith("create a reminder") ||
            lower.startsWith("set reminder")
        if (isReminderReq) {
            val title = extractReminderTitle(clean)
            return when (val parsed = NaturalTimeParser.parse(clean, isAlarm = false)) {
                is TimeParseResult.Parsed -> PlannerDecision.PlanReady(
                    singleStepPlan(
                        clean,
                        lang,
                        "Schedule reminder \"$title\"",
                        "reminder.create",
                        "Reminder: $title",
                        mapOf(
                            "title" to title,
                            "timeHint" to clean,
                            "triggerAtMillis" to parsed.triggerAtMillis.toString(),
                            "repeatDaysCsv" to parsed.repeatDaysCsv
                        )
                    )
                )
                is TimeParseResult.NeedsClarification -> PlannerDecision.ClarificationNeeded(
                    request = TaskClarificationRequest(
                        question = parsed.question,
                        slotName = parsed.slotName,
                        targetStepId = "REMINDER::$title"
                    ),
                    speechResponse = parsed.question
                )
                TimeParseResult.Unparsed -> null
            }
        }
        return null
    }

    private fun extractReminderTitle(raw: String): String {
        return raw
            .replace(Regex("^(?:please\\s+)?(?:remind\\s+me\\s+to|set\\s+(?:a\\s+)?reminder\\s+(?:to|for)|create\\s+(?:a\\s+)?reminder\\s+(?:to|for))\\s*", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s+(?:in|after)\\s+\\d{1,3}\\s*(?:mins?|minutes?|hrs?|hours?|secs?|seconds?).*$", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s+(?:tomorrow|kal|tonight|today|aaj)\\b.*$", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s+(?:at|for)\\s+\\d{1,2}(?::\\d{2})?\\s*(?:am|pm)?\\b.*$", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s*(?:yaad\\s+dilana|yaad\\s+dila\\s+dena)\\s*$", RegexOption.IGNORE_CASE), "")
            .trim()
            .ifBlank { "NEXOR Reminder" }
    }

    private fun parseAlarmHourMinute(lower: String): Pair<Int, Int>? {
        val m = Regex("(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm|baje|subah|shaam|raat)?").find(lower) ?: return null
        var h = m.groupValues[1].toIntOrNull() ?: return null
        val min = m.groupValues[2].toIntOrNull() ?: 0
        val mer = m.groupValues[3]
        if ((mer == "pm" || mer == "shaam" || mer == "raat") && h in 1..11) h += 12
        if ((mer == "am" || mer == "subah") && h == 12) h = 0
        if (h !in 0..23 || min !in 0..59) return null
        return h to min
    }

    private fun singleStepPlan(
        originalRequest: String,
        language: String,
        summary: String,
        capabilityId: String,
        title: String,
        params: Map<String, String> = emptyMap(),
        external: Boolean = false
    ): TaskPlan {
        return TaskPlan(
            originalRequest = originalRequest,
            detectedLanguage = language,
            summary = summary,
            steps = listOf(
                TaskStep(
                    stepId = "step_1",
                    capabilityId = capabilityId,
                    title = title,
                    inputParams = params,
                    isExternallyVisibleSideEffect = external
                )
            )
        )
    }
}
