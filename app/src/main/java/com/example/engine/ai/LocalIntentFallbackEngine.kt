package com.example.engine.ai

import com.example.data.local.entity.MemoryEntity
import com.example.data.model.CommandResult
import com.example.data.model.PendingConfirmationAction
import com.example.data.repository.NoteRepository
import com.example.engine.control.PhoneControlEngine
import com.example.engine.control.WhatsAppController
import java.util.Locale
import java.util.regex.Pattern

class LocalIntentFallbackEngine(
    private val phoneControlEngine: PhoneControlEngine,
    private val whatsAppController: WhatsAppController,
    private val noteRepository: NoteRepository
) {

    suspend fun processIntent(
        rawPrompt: String,
        personalMemories: List<MemoryEntity>
    ): CommandResult {
        val cleanPrompt = rawPrompt.trim()
        val lower = cleanPrompt.lowercase(Locale.ROOT)

        // Multi-Step AI Commands handling (e.g. "turn on the torch and increase the volume")
        // Exclude message drafting so "saying I will come and bring food" is preserved intact
        val isMessageComposition = lower.contains("saying") || lower.contains(" ki ") ||
                lower.startsWith("send message") || lower.startsWith("send sms") ||
                lower.startsWith("text ") || lower.contains("ko message bhejo") || lower.contains("ko sms bhejo")

        if (!isMessageComposition && (lower.contains(" and ") || lower.contains(" aur ") || lower.contains(" then ") || lower.contains(" phir "))) {
            val delimiterRegex = Regex("\\s+(?:and|aur|then|phir)\\s+", RegexOption.IGNORE_CASE)
            val parts = cleanPrompt.split(delimiterRegex).map { it.trim() }.filter { it.isNotBlank() }
            if (parts.size >= 2) {
                val subResults = parts.map { processSingleIntent(it, personalMemories) }
                val handledSubResults = subResults.filter { it.handled }
                if (handledSubResults.isNotEmpty()) {
                    val combinedSpeech = handledSubResults.joinToString(" ") { it.speechResponse.trim() }
                    val lastPending = handledSubResults.firstOrNull { it.requiresConfirmation }?.pendingAction
                    return CommandResult(
                        handled = true,
                        speechResponse = combinedSpeech,
                        actionType = "MULTI_STEP_ACTION",
                        requiresConfirmation = lastPending != null,
                        pendingAction = lastPending,
                        success = handledSubResults.all { it.success },
                        actionId = "ACTION_MULTI_STEP",
                        parameters = mapOf("steps" to parts.joinToString(" | "))
                    )
                }
            }
        }

        return processSingleIntent(rawPrompt, personalMemories)
    }

    private suspend fun processSingleIntent(
        rawPrompt: String,
        personalMemories: List<MemoryEntity>
    ): CommandResult {
        val prompt = rawPrompt.lowercase(Locale.ROOT).trim()

        // 1. Identity & Creators
        if (prompt.contains("who are you") || prompt.contains("tum kaun ho") || prompt.contains("what is your name") || prompt == "nexor" || prompt == "nexora") {
            return CommandResult(
                handled = true,
                speechResponse = "I am NEXOR, your personal AI assistant developed by NR Group.",
                actionType = "IDENTITY",
                actionId = "ACTION_IDENTITY"
            )
        }

        if (prompt.contains("who created you") || prompt.contains("who made you") || prompt.contains("tumhe kisne banaya") || prompt.contains("nr group")) {
            return CommandResult(
                handled = true,
                speechResponse = "I was developed by NR Group to give you complete voice control over your phone and digital life.",
                actionType = "IDENTITY",
                actionId = "ACTION_CREATOR"
            )
        }

        // 2. Project VYBE
        if (prompt.contains("vybe") || prompt.contains("what is vybe")) {
            val vybeMemory = personalMemories.firstOrNull { it.title.lowercase().contains("vybe") || it.content.lowercase().contains("vybe") }
            val vybeDesc = vybeMemory?.content ?: "VYBE is an exclusive cutting-edge NR Group ecosystem project and upcoming digital platform."
            return CommandResult(
                handled = true,
                speechResponse = vybeDesc,
                actionType = "PROJECT_INFO",
                actionId = "ACTION_VYBE_INFO"
            )
        }

        // 3. Offline Math Calculations (Instant local arithmetic, percentages, powers, square roots)
        val mathResult = MathEngine.evaluate(rawPrompt)
        if (mathResult != null) {
            return CommandResult(
                handled = true,
                speechResponse = mathResult,
                actionType = "CALCULATION",
                actionId = "ACTION_CALCULATE",
                parameters = mapOf("query" to rawPrompt)
            )
        }

        // 4. Notes & Reminders creation ("take a note ...", "note down ...", "save note ...", "remind me to ...")
        val noteSavePatterns = listOf(
            Pattern.compile("^(?:take|write|make|add|save)(?:\\s+a)?\\s+note(?:\\s+that|\\s*:)?\\s+(.+)", Pattern.CASE_INSENSITIVE),
            Pattern.compile("^note\\s+down(?:\\s+that|\\s*:)?\\s+(.+)", Pattern.CASE_INSENSITIVE),
            Pattern.compile("^remind\\s+me\\s+to\\s+(.+)", Pattern.CASE_INSENSITIVE),
            Pattern.compile("^ek\\s+note\\s+likho(?:\\s+ki)?\\s+(.+)", Pattern.CASE_INSENSITIVE)
        )

        for (pattern in noteSavePatterns) {
            val matcher = pattern.matcher(rawPrompt)
            if (matcher.find()) {
                val content = matcher.group(1)?.trim() ?: ""
                if (content.isNotBlank()) {
                    val title = if (content.length > 25) content.take(25) + "…" else content
                    val tag = if (rawPrompt.lowercase().contains("remind")) "REMINDER" else "VOICE_NOTE"
                    noteRepository.saveNote(title = title, content = content, tag = tag)
                    val isHindi = prompt.contains("likho") || prompt.contains("karo") || prompt.contains("batao")
                    val speech = if (isHindi) {
                        "Note save kar diya: \"$content\". Yeh aapke Notes tab mein mil jayega."
                    } else {
                        "Got it! I've saved that as a note: \"$content\"."
                    }
                    return CommandResult(
                        handled = true,
                        speechResponse = speech,
                        actionType = "NOTE_SAVED",
                        actionId = "ACTION_SAVE_NOTE",
                        parameters = mapOf("content" to content, "tag" to tag)
                    )
                }
            }
        }

        // 5. Notes Retrieval ("read my notes", "show my notes", "what are my notes", "mere notes padho")
        if (prompt.contains("notes") && (prompt.contains("read") || prompt.contains("show") || prompt.contains("what") || prompt.contains("padho") || prompt.contains("batao") || prompt.contains("get"))) {
            val notes = noteRepository.getNotesSnapshot()
            val isHindi = prompt.contains("padho") || prompt.contains("batao") || prompt.contains("mere")
            val speech = if (notes.isEmpty()) {
                if (isHindi) "Aapke paas abhi koi notes nahi hain. \"Take a note\" keh kar naya note bana sakte hain."
                else "You don't have any saved notes yet. Just say \"take a note\" whenever you want to jot something down."
            } else {
                val topNotes = notes.take(3).joinToString("; ") { it.content }
                if (isHindi) "Aapke ${notes.size} notes hain. Latest: $topNotes"
                else "Here are your latest notes: $topNotes"
            }
            return CommandResult(
                handled = true,
                speechResponse = speech,
                actionType = "NOTES_RETRIEVAL",
                actionId = "ACTION_READ_NOTES"
            )
        }

        // 5b. Task and Planning Engine ("create task ...", "add task ...", "task banao ...", "show tasks", "complete task ...")
        val taskSavePatterns = listOf(
            Pattern.compile("^(?:create|add|new|make)(?:\\s+a)?\\s+task(?:\\s*:)?\\s+(.+)", Pattern.CASE_INSENSITIVE),
            Pattern.compile("^task\\s+banao(?:\\s*:)?\\s+(.+)", Pattern.CASE_INSENSITIVE),
            Pattern.compile("^mera\\s+task\\s+likho(?:\\s*:)?\\s+(.+)", Pattern.CASE_INSENSITIVE)
        )
        for (pattern in taskSavePatterns) {
            val matcher = pattern.matcher(rawPrompt)
            if (matcher.find()) {
                val fullTask = matcher.group(1)?.trim() ?: ""
                if (fullTask.isNotBlank()) {
                    var title = fullTask
                    var deadline = ""
                    val priority = if (rawPrompt.lowercase().contains("urgent") || rawPrompt.lowercase().contains("high priority")) "HIGH" else "MEDIUM"
                    if (fullTask.contains("by ", ignoreCase = true)) {
                        val parts = fullTask.split(Regex("\\s+by\\s+", RegexOption.IGNORE_CASE), limit = 2)
                        title = parts[0].trim()
                        deadline = parts.getOrNull(1)?.trim() ?: ""
                    }
                    noteRepository.saveTask(title = title, deadline = deadline, priority = priority)
                    val isHindi = prompt.contains("banao") || prompt.contains("likho") || prompt.contains("mera")
                    val speech = if (isHindi) {
                        "Done! Maine \"$title\" task aapki list mein add kar diya hai."
                    } else {
                        "Done! I've added that task to your list."
                    }
                    return CommandResult(
                        handled = true,
                        speechResponse = speech,
                        actionType = "TASK_CREATED",
                        actionId = "ACTION_CREATE_TASK",
                        parameters = mapOf("title" to title, "deadline" to deadline, "priority" to priority)
                    )
                }
            }
        }

        if (prompt.contains("task") && (prompt.contains("show") || prompt.contains("pending") || prompt.contains("what") || prompt.contains("list") || prompt.contains("mere") || prompt.contains("batao"))) {
            val pending = noteRepository.getPendingTasksSnapshot()
            val isHindi = prompt.contains("mere") || prompt.contains("kya") || prompt.contains("batao") || prompt.contains("hain")
            val speech = if (pending.isEmpty()) {
                if (isHindi) "Tumhare koi pending tasks nahi hain. Sab complete hai!"
                else "You don't have any pending tasks right now. Ready when you need me!"
            } else {
                val highPriority = pending.firstOrNull { it.tag.contains("HIGH") }
                if (isHindi) {
                    val highMsg = if (highPriority != null) " Ek high priority ka hai: \"${highPriority.title}\". Chaho toh pehle woh dekhte hain." else ""
                    "Tumhare ${pending.size} tasks pending hain.$highMsg"
                } else {
                    val highMsg = if (highPriority != null) " One is high priority: \"${highPriority.title}\". Want to tackle that first?" else ""
                    "You have ${pending.size} pending task${if (pending.size > 1) "s" else ""}.$highMsg"
                }
            }
            return CommandResult(
                handled = true,
                speechResponse = speech,
                actionType = "TASKS_QUERY",
                actionId = "ACTION_QUERY_TASKS"
            )
        }

        if (prompt.startsWith("complete task") || prompt.startsWith("finish task") || prompt.contains("task complete karo")) {
            val taskQuery = rawPrompt.replace(Regex("^(?:complete|finish)\\s+task\\s*", RegexOption.IGNORE_CASE), "")
                .replace(Regex("task complete karo", RegexOption.IGNORE_CASE), "").trim()
            val pending = noteRepository.getPendingTasksSnapshot()
            val targetTask = if (taskQuery.isNotBlank()) {
                pending.firstOrNull { it.title.contains(taskQuery, ignoreCase = true) } ?: pending.firstOrNull()
            } else pending.firstOrNull()

            if (targetTask != null) {
                noteRepository.toggleTaskCompletion(targetTask)
                return CommandResult(
                    handled = true,
                    speechResponse = "Task completed: \"${targetTask.title}\". Great job!",
                    actionType = "TASK_COMPLETED",
                    actionId = "ACTION_COMPLETE_TASK",
                    parameters = mapOf("title" to targetTask.title)
                )
            } else {
                return CommandResult(
                    handled = true,
                    speechResponse = "No pending task found matching \"$taskQuery\".",
                    actionType = "TASK_NOT_FOUND",
                    actionId = "ACTION_TASK_NOT_FOUND"
                )
            }
        }

        // 6. Time queries (English, Hindi, Hinglish)
        if (prompt.contains("time") || prompt.contains("kya time") || prompt.contains("kitna baje") || prompt.contains("time batao")) {
            return CommandResult(
                handled = true,
                speechResponse = phoneControlEngine.getCurrentTime(),
                actionType = "TIME_QUERY",
                actionId = "ACTION_GET_TIME"
            )
        }

        // 7. Date queries
        if (prompt.contains("date") || prompt.contains("aaj kaun sa din") || prompt.contains("today's date") || prompt.contains("aaj ki date")) {
            return CommandResult(
                handled = true,
                speechResponse = phoneControlEngine.getCurrentDate(),
                actionType = "DATE_QUERY",
                actionId = "ACTION_GET_DATE"
            )
        }

        // 8. Battery queries
        if (prompt.contains("battery") || prompt.contains("charge") || prompt.contains("kitni charging") || prompt.contains("battery percentage")) {
            return CommandResult(
                handled = true,
                speechResponse = phoneControlEngine.getBatteryInfo(),
                actionType = "BATTERY_QUERY",
                actionId = "ACTION_GET_BATTERY"
            )
        }

        // 9. Device Hardware Information queries
        if (prompt.contains("device information") || prompt.contains("device info") || prompt.contains("device details") ||
            prompt.contains("phone details") || prompt.contains("phone info") || prompt.contains("phone ki jankari")) {
            return CommandResult(
                handled = true,
                speechResponse = phoneControlEngine.getDeviceHardwareInfo(),
                actionType = "DEVICE_INFO",
                actionId = "ACTION_GET_DEVICE_INFO"
            )
        }

        // 10. Internet / Network queries
        if (prompt.contains("internet") || prompt.contains("network status") || prompt.contains("connectivity")) {
            return CommandResult(
                handled = true,
                speechResponse = phoneControlEngine.getNetworkInfo(),
                actionType = "NETWORK_QUERY",
                actionId = "ACTION_GET_NETWORK"
            )
        }

        // 11. Flashlight / Torch Controls (English, Hindi, Hinglish)
        if (prompt.contains("flashlight on") || prompt.contains("torch on") || prompt.contains("turn on flashlight") ||
            prompt.contains("turn on torch") || prompt.contains("turn on the torch") || prompt.contains("torch chalu karo") ||
            prompt.contains("torch jalao") || prompt.contains("torch on karo") || prompt.contains("flashlight chalu karo") ||
            prompt.contains("light on") || prompt.contains("light jalao") || prompt.contains("light chalu karo")) {
            val (success, speech) = phoneControlEngine.controlFlashlight(true)
            return CommandResult(
                handled = true,
                speechResponse = speech,
                actionType = "DEVICE_CONTROL",
                actionId = "ACTION_TORCH_ON",
                success = success
            )
        }
        if (prompt.contains("flashlight off") || prompt.contains("torch off") || prompt.contains("turn off flashlight") ||
            prompt.contains("turn off torch") || prompt.contains("turn off the torch") || prompt.contains("torch band karo") ||
            prompt.contains("torch bujhao") || prompt.contains("torch off karo") || prompt.contains("flashlight band karo") ||
            prompt.contains("light off") || prompt.contains("light bujhao") || prompt.contains("light band karo")) {
            val (success, speech) = phoneControlEngine.controlFlashlight(false)
            return CommandResult(
                handled = true,
                speechResponse = speech,
                actionType = "DEVICE_CONTROL",
                actionId = "ACTION_TORCH_OFF",
                success = success
            )
        }

        // 12. Airplane Mode Status & Settings
        if (prompt.contains("airplane mode") || prompt.contains("flight mode") || prompt.contains("hawai mode")) {
            if (prompt.contains("setting") || prompt.contains("open") || prompt.contains("kholo")) {
                val (success, speech) = phoneControlEngine.openAirplaneModeSettings()
                return CommandResult(
                    handled = true,
                    speechResponse = speech,
                    actionType = "DEVICE_SETTINGS",
                    actionId = "ACTION_OPEN_AIRPLANE_SETTINGS",
                    success = success
                )
            }
            return CommandResult(
                handled = true,
                speechResponse = phoneControlEngine.getAirplaneModeInfo(),
                actionType = "DEVICE_STATUS",
                actionId = "ACTION_GET_AIRPLANE_STATUS"
            )
        }

        // 13. System Settings Direct Intents (Wi-Fi, Bluetooth, Network, App Settings)
        if (prompt.contains("wifi setting") || prompt.contains("wi-fi setting") || prompt == "open wifi" || prompt == "wifi kholo") {
            val (success, speech) = phoneControlEngine.openDeviceSettings("WIFI")
            return CommandResult(handled = true, speechResponse = speech, actionType = "DEVICE_SETTINGS", actionId = "ACTION_OPEN_WIFI", success = success)
        }
        if (prompt.contains("bluetooth setting") || prompt == "open bluetooth" || prompt == "bluetooth kholo") {
            val (success, speech) = phoneControlEngine.openDeviceSettings("BLUETOOTH")
            return CommandResult(handled = true, speechResponse = speech, actionType = "DEVICE_SETTINGS", actionId = "ACTION_OPEN_BLUETOOTH", success = success)
        }
        if (prompt.contains("network setting") || prompt.contains("wireless setting")) {
            val (success, speech) = phoneControlEngine.openDeviceSettings("NETWORK")
            return CommandResult(handled = true, speechResponse = speech, actionType = "DEVICE_SETTINGS", actionId = "ACTION_OPEN_NETWORK", success = success)
        }
        if (prompt.contains("app setting") || prompt.contains("application setting")) {
            val (success, speech) = phoneControlEngine.openDeviceSettings("APPS")
            return CommandResult(handled = true, speechResponse = speech, actionType = "DEVICE_SETTINGS", actionId = "ACTION_OPEN_APPS", success = success)
        }

        // 14. Volume controls (English & Hindi)
        if (prompt.contains("volume up") || prompt.contains("increase volume") || prompt.contains("volume badhao") ||
            prompt.contains("aawaz badhao") || prompt.contains("turn up volume") || prompt.contains("aawaz tez karo")) {
            return CommandResult(
                handled = true,
                speechResponse = phoneControlEngine.adjustVolume(true),
                actionType = "DEVICE_CONTROL",
                actionId = "ACTION_VOLUME_UP"
            )
        }
        if (prompt.contains("volume down") || prompt.contains("decrease volume") || prompt.contains("volume kam karo") ||
            prompt.contains("aawaz kam karo") || prompt.contains("turn down volume") || prompt.contains("aawaz dheemi karo")) {
            return CommandResult(
                handled = true,
                speechResponse = phoneControlEngine.adjustVolume(false),
                actionType = "DEVICE_CONTROL",
                actionId = "ACTION_VOLUME_DOWN"
            )
        }
        if (prompt == "mute" || prompt == "mute the phone" || prompt == "mute audio" || prompt.contains("mute volume") ||
            prompt.contains("aawaz band karo") || prompt.contains("chup raho") || prompt.contains("phone mute karo")) {
            return CommandResult(
                handled = true,
                speechResponse = phoneControlEngine.setVolumeMute(true),
                actionType = "DEVICE_CONTROL",
                actionId = "ACTION_VOLUME_MUTE"
            )
        }
        if (prompt == "unmute" || prompt == "unmute the phone" || prompt.contains("unmute audio") || prompt.contains("unmute volume") ||
            prompt.contains("aawaz chalu karo") || prompt.contains("phone unmute karo")) {
            return CommandResult(
                handled = true,
                speechResponse = phoneControlEngine.setVolumeMute(false),
                actionType = "DEVICE_CONTROL",
                actionId = "ACTION_VOLUME_UNMUTE"
            )
        }

        // 15. WhatsApp checks & unread messages
        if ((prompt.contains("whatsapp") && (prompt.contains("check") || prompt.contains("unread") || prompt.contains("notification") || prompt.contains("message") || prompt.contains("padho") || prompt.contains("dekh"))) ||
            prompt.contains("read my notifications") || prompt.contains("anything important")) {
            val summary = whatsAppController.getWhatsAppSummary()
            return CommandResult(
                handled = true,
                speechResponse = summary,
                actionType = "WHATSAPP_CHECK",
                actionId = "ACTION_CHECK_WHATSAPP"
            )
        }

        // 16. WhatsApp message composition ("send message to X saying Y" / "tell X that Y")
        val sendPattern1 = Pattern.compile("(?:send\\s+(?:a\\s+)?message\\s+to|tell|text)\\s+([a-zA-Z0-9\\s]+?)(?:\\s+(?:saying|that)\\s+)(.+)", Pattern.CASE_INSENSITIVE)
        val matcher1 = sendPattern1.matcher(rawPrompt)
        if (matcher1.find()) {
            val recipient = matcher1.group(1)?.trim() ?: ""
            val messageBody = matcher1.group(2)?.trim() ?: ""
            if (recipient.isNotBlank() && messageBody.isNotBlank()) {
                val draft = whatsAppController.prepareDraft(recipient, messageBody)
                return CommandResult(
                    handled = true,
                    speechResponse = "I prepared your WhatsApp message for ${draft.recipient}: \"${draft.text}\". Would you like me to send it? Please say confirm or yes.",
                    actionType = "WHATSAPP_SEND",
                    actionId = "ACTION_SEND_WHATSAPP",
                    requiresConfirmation = true,
                    pendingAction = PendingConfirmationAction.SendWhatsAppMessage(
                        recipientOrGroup = draft.recipient,
                        message = draft.text
                    ),
                    parameters = mapOf("recipient" to draft.recipient, "message" to draft.text)
                )
            }
        }

        // Hinglish WhatsApp pattern ("JCS Group ko message bhejo ki I will be late")
        val sendPatternHinglish = Pattern.compile("([a-zA-Z0-9\\s]+?)\\s+ko\\s+message\\s+bhejo\\s+(?:ki|saying)\\s+(.+)", Pattern.CASE_INSENSITIVE)
        val matcherHinglish = sendPatternHinglish.matcher(rawPrompt)
        if (matcherHinglish.find()) {
            val recipient = matcherHinglish.group(1)?.trim() ?: ""
            val messageBody = matcherHinglish.group(2)?.trim() ?: ""
            if (recipient.isNotBlank() && messageBody.isNotBlank()) {
                val draft = whatsAppController.prepareDraft(recipient, messageBody)
                return CommandResult(
                    handled = true,
                    speechResponse = "Aapka message ${draft.recipient} ke liye ready hai: \"${draft.text}\". Kya main ise bhej doon? Haan ya confirm bolein.",
                    actionType = "WHATSAPP_SEND",
                    actionId = "ACTION_SEND_WHATSAPP",
                    requiresConfirmation = true,
                    pendingAction = PendingConfirmationAction.SendWhatsAppMessage(
                        recipientOrGroup = draft.recipient,
                        message = draft.text
                    ),
                    parameters = mapOf("recipient" to draft.recipient, "message" to draft.text)
                )
            }
        }

        // 17. SMS composition ("send SMS to X saying Y", "X ko SMS bhejo ki Y")
        val smsPattern = Pattern.compile("(?:send\\s+(?:an?\\s+)?sms\\s+to|sms)\\s+([a-zA-Z0-9\\s]+?)(?:\\s+(?:saying|that)\\s+)(.+)", Pattern.CASE_INSENSITIVE)
        val smsMatcher = smsPattern.matcher(rawPrompt)
        if (smsMatcher.find()) {
            val recipient = smsMatcher.group(1)?.trim() ?: ""
            val messageBody = smsMatcher.group(2)?.trim() ?: ""
            if (recipient.isNotBlank() && messageBody.isNotBlank()) {
                return CommandResult(
                    handled = true,
                    speechResponse = "I prepared an SMS for $recipient: \"$messageBody\". Would you like me to dispatch it? Say yes or confirm.",
                    actionType = "SMS_SEND",
                    actionId = "ACTION_SEND_SMS",
                    requiresConfirmation = true,
                    pendingAction = PendingConfirmationAction.SendSms(
                        recipientOrNumber = recipient,
                        message = messageBody
                    ),
                    parameters = mapOf("recipient" to recipient, "message" to messageBody)
                )
            }
        }

        // 18. Open App ("open whatsapp", "open camera", "open youtube", "open settings", "open vybe")
        if (prompt.startsWith("open ") || prompt.startsWith("launch ") || prompt.endsWith(" kholo")) {
            val appQuery = prompt.removePrefix("open ")
                .removePrefix("launch ")
                .removeSuffix(" kholo")
                .trim()
            val (success, response) = phoneControlEngine.openApp(appQuery)
            return CommandResult(
                handled = true,
                speechResponse = response,
                actionType = "APP_LAUNCH",
                actionId = "ACTION_LAUNCH_APP",
                parameters = mapOf("appName" to appQuery),
                success = success
            )
        }

        // 19. Phone Call ("call Rahul", "Rahul ko call karo")
        if (prompt.startsWith("call ") || prompt.endsWith(" ko call karo") || prompt.endsWith(" ko phone lagao")) {
            val contactQuery = prompt.removePrefix("call ")
                .removeSuffix(" ko call karo")
                .removeSuffix(" ko phone lagao")
                .trim()
            val (number, resolvedName) = phoneControlEngine.findContactPhoneNumber(contactQuery)
            return CommandResult(
                handled = true,
                speechResponse = "Do you want to place a call to $resolvedName? Say yes or confirm.",
                actionType = "PHONE_CALL",
                actionId = "ACTION_CALL_CONTACT",
                requiresConfirmation = true,
                pendingAction = PendingConfirmationAction.CallContact(
                    contactName = resolvedName,
                    phoneNumber = number
                ),
                parameters = mapOf("contact" to resolvedName)
            )
        }

        // 20. Alarms ("set alarm for 6 am", "wake me up at 7:30", "open alarms", "cancel alarm")
        if (prompt.contains("open alarm") || prompt.contains("show alarm") || prompt.contains("alarm dikhao") ||
            prompt.contains("alarm kholo") || prompt.contains("cancel alarm") || prompt.contains("alarm band karo")) {
            val (success, response) = phoneControlEngine.showAlarms()
            return CommandResult(
                handled = true,
                speechResponse = response,
                actionType = "ALARM_SHOW",
                actionId = "ACTION_SHOW_ALARMS",
                success = success
            )
        }

        if (prompt.contains("alarm") || prompt.contains("wake me up")) {
            val timeMatcher = Pattern.compile("(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?", Pattern.CASE_INSENSITIVE).matcher(prompt)
            if (timeMatcher.find()) {
                var hour = timeMatcher.group(1)?.toIntOrNull() ?: 6
                val minute = timeMatcher.group(2)?.toIntOrNull() ?: 0
                val amPm = timeMatcher.group(3)?.lowercase()
                if (amPm == "pm" && hour < 12) hour += 12
                if (amPm == "am" && hour == 12) hour = 0

                val (success, response) = phoneControlEngine.setAlarm(hour, minute)
                return CommandResult(
                    handled = true,
                    speechResponse = response,
                    actionType = "ALARM_SET",
                    actionId = "ACTION_SET_ALARM",
                    parameters = mapOf("hour" to hour.toString(), "minute" to minute.toString()),
                    success = success
                )
            }
        }

        // 21. Timers ("set timer for 10 minutes", "5 minute ka timer")
        if (prompt.contains("timer")) {
            val minMatcher = Pattern.compile("(\\d+)\\s*(?:min|minute)", Pattern.CASE_INSENSITIVE).matcher(prompt)
            val secMatcher = Pattern.compile("(\\d+)\\s*(?:sec|second)", Pattern.CASE_INSENSITIVE).matcher(prompt)

            var seconds = 0
            if (minMatcher.find()) seconds += (minMatcher.group(1)?.toIntOrNull() ?: 0) * 60
            if (secMatcher.find()) seconds += secMatcher.group(1)?.toIntOrNull() ?: 0
            if (seconds == 0) seconds = 300 // default 5 mins

            val (success, response) = phoneControlEngine.setTimer(seconds)
            return CommandResult(
                handled = true,
                speechResponse = response,
                actionType = "TIMER_SET",
                actionId = "ACTION_SET_TIMER",
                parameters = mapOf("seconds" to seconds.toString()),
                success = success
            )
        }

        // Not a direct local command
        return CommandResult(
            handled = false,
            speechResponse = ""
        )
    }
}
