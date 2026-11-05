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
        val prompt = rawPrompt.lowercase(Locale.ROOT).trim()

        // 1. Identity & Creators
        if (prompt.contains("who are you") || prompt.contains("tum kaun ho") || prompt.contains("what is your name") || prompt == "nexor" || prompt == "nexora") {
            return CommandResult(
                handled = true,
                speechResponse = "I am NEXOR, your personal AI assistant developed by NR Group."
            )
        }

        if (prompt.contains("who created you") || prompt.contains("who made you") || prompt.contains("tumhe kisne banaya") || prompt.contains("nr group")) {
            return CommandResult(
                handled = true,
                speechResponse = "I was developed by NR Group to give you complete voice control over your phone and digital life."
            )
        }

        // 2. Project VYBE
        if (prompt.contains("vybe") || prompt.contains("what is vybe")) {
            val vybeMemory = personalMemories.firstOrNull { it.title.lowercase().contains("vybe") || it.content.lowercase().contains("vybe") }
            val vybeDesc = vybeMemory?.content ?: "VYBE is an exclusive cutting-edge NR Group ecosystem project and upcoming digital platform."
            return CommandResult(
                handled = true,
                speechResponse = vybeDesc
            )
        }

        // 3. Offline Math Calculations (Instant local arithmetic, percentages, powers)
        val mathResult = MathEngine.evaluate(rawPrompt)
        if (mathResult != null) {
            return CommandResult(
                handled = true,
                speechResponse = mathResult,
                actionType = "CALCULATION"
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
                    return CommandResult(
                        handled = true,
                        speechResponse = "Note saved: \"$content\". You can view it anytime in the Notes tab.",
                        actionType = "NOTE_SAVED"
                    )
                }
            }
        }

        // 5. Notes Retrieval ("read my notes", "show my notes", "what are my notes", "mere notes padho")
        if (prompt.contains("notes") && (prompt.contains("read") || prompt.contains("show") || prompt.contains("what") || prompt.contains("padho") || prompt.contains("batao") || prompt.contains("get"))) {
            val notes = noteRepository.getNotesSnapshot()
            val speech = if (notes.isEmpty()) {
                "You have no saved notes right now. Say \"take a note\" to create one."
            } else {
                val topNotes = notes.take(3).joinToString("; ") { it.content }
                "You have ${notes.size} saved note${if (notes.size > 1) "s" else ""}. Latest: $topNotes"
            }
            return CommandResult(
                handled = true,
                speechResponse = speech,
                actionType = "NOTES_RETRIEVAL"
            )
        }

        // 6. Time queries (English, Hindi, Hinglish)
        if (prompt.contains("time") || prompt.contains("kya time") || prompt.contains("kitna baje")) {
            return CommandResult(
                handled = true,
                speechResponse = phoneControlEngine.getCurrentTime()
            )
        }

        // 7. Date queries
        if (prompt.contains("date") || prompt.contains("aaj kaun sa din") || prompt.contains("today's date") || prompt.contains("aaj ki date")) {
            return CommandResult(
                handled = true,
                speechResponse = phoneControlEngine.getCurrentDate()
            )
        }

        // 8. Battery queries
        if (prompt.contains("battery") || prompt.contains("charge") || prompt.contains("kitni charging")) {
            return CommandResult(
                handled = true,
                speechResponse = phoneControlEngine.getBatteryInfo()
            )
        }

        // 9. Internet / Network queries
        if (prompt.contains("internet") || prompt.contains("wifi") || prompt.contains("network") || prompt.contains("connectivity")) {
            return CommandResult(
                handled = true,
                speechResponse = phoneControlEngine.getNetworkInfo()
            )
        }

        // 10. Flashlight / Torch Controls (English, Hindi, Hinglish)
        if (prompt.contains("flashlight on") || prompt.contains("torch on") || prompt.contains("turn on flashlight") ||
            prompt.contains("turn on torch") || prompt.contains("torch chalu karo") || prompt.contains("torch jalao") ||
            prompt.contains("torch on karo") || prompt.contains("flashlight chalu karo")) {
            val (success, speech) = phoneControlEngine.controlFlashlight(true)
            return CommandResult(handled = true, speechResponse = speech, actionType = "DEVICE_CONTROL", success = success)
        }
        if (prompt.contains("flashlight off") || prompt.contains("torch off") || prompt.contains("turn off flashlight") ||
            prompt.contains("turn off torch") || prompt.contains("torch band karo") || prompt.contains("torch bujhao") ||
            prompt.contains("torch off karo") || prompt.contains("flashlight band karo")) {
            val (success, speech) = phoneControlEngine.controlFlashlight(false)
            return CommandResult(handled = true, speechResponse = speech, actionType = "DEVICE_CONTROL", success = success)
        }

        // 11. Airplane Mode Status & Settings
        if (prompt.contains("airplane mode") || prompt.contains("flight mode") || prompt.contains("hawai mode")) {
            if (prompt.contains("setting") || prompt.contains("open") || prompt.contains("kholo")) {
                val (success, speech) = phoneControlEngine.openAirplaneModeSettings()
                return CommandResult(handled = true, speechResponse = speech, actionType = "DEVICE_SETTINGS", success = success)
            }
            return CommandResult(handled = true, speechResponse = phoneControlEngine.getAirplaneModeInfo(), actionType = "DEVICE_STATUS")
        }

        // 12. Volume controls (English & Hindi)
        if (prompt.contains("volume up") || prompt.contains("increase volume") || prompt.contains("volume badhao") || prompt.contains("aawaz badhao")) {
            return CommandResult(
                handled = true,
                speechResponse = phoneControlEngine.adjustVolume(true),
                actionType = "DEVICE_CONTROL"
            )
        }
        if (prompt.contains("volume down") || prompt.contains("decrease volume") || prompt.contains("volume kam karo") || prompt.contains("aawaz kam karo")) {
            return CommandResult(
                handled = true,
                speechResponse = phoneControlEngine.adjustVolume(false),
                actionType = "DEVICE_CONTROL"
            )
        }
        if (prompt == "mute" || prompt == "mute audio" || prompt.contains("mute volume") || prompt.contains("aawaz band karo") || prompt.contains("chup raho")) {
            return CommandResult(
                handled = true,
                speechResponse = phoneControlEngine.setVolumeMute(true),
                actionType = "DEVICE_CONTROL"
            )
        }
        if (prompt == "unmute" || prompt.contains("unmute audio") || prompt.contains("unmute volume") || prompt.contains("aawaz chalu karo")) {
            return CommandResult(
                handled = true,
                speechResponse = phoneControlEngine.setVolumeMute(false),
                actionType = "DEVICE_CONTROL"
            )
        }

        // 11. WhatsApp checks & unread messages
        if ((prompt.contains("whatsapp") && (prompt.contains("check") || prompt.contains("unread") || prompt.contains("notification") || prompt.contains("message") || prompt.contains("padho") || prompt.contains("dekh"))) ||
            prompt.contains("read my notifications") || prompt.contains("anything important")) {
            val summary = whatsAppController.getWhatsAppSummary()
            return CommandResult(
                handled = true,
                speechResponse = summary
            )
        }

        // 12. WhatsApp message composition ("send message to X saying Y" / "tell X that Y")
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
                    requiresConfirmation = true,
                    pendingAction = PendingConfirmationAction.SendWhatsAppMessage(
                        recipientOrGroup = draft.recipient,
                        message = draft.text
                    )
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
                    requiresConfirmation = true,
                    pendingAction = PendingConfirmationAction.SendWhatsAppMessage(
                        recipientOrGroup = draft.recipient,
                        message = draft.text
                    )
                )
            }
        }

        // 13. Open app ("open whatsapp", "open camera", "open youtube", "open settings", "open vybe")
        if (prompt.startsWith("open ") || prompt.startsWith("launch ") || prompt.endsWith(" kholo")) {
            val appQuery = prompt.removePrefix("open ")
                .removePrefix("launch ")
                .removeSuffix(" kholo")
                .trim()
            val (success, response) = phoneControlEngine.openApp(appQuery)
            return CommandResult(
                handled = true,
                speechResponse = response,
                success = success
            )
        }

        // 14. Phone Call ("call Rahul", "Rahul ko call karo")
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
                requiresConfirmation = true,
                pendingAction = PendingConfirmationAction.CallContact(
                    contactName = resolvedName,
                    phoneNumber = number
                )
            )
        }

        // 15. Alarm ("wake me up at 6 am", "set alarm for 7:30")
        if (prompt.contains("alarm") || prompt.contains("wake me up")) {
            val timeMatcher = Pattern.compile("(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?", Pattern.CASE_INSENSITIVE).matcher(prompt)
            if (timeMatcher.find()) {
                var hour = timeMatcher.group(1)?.toIntOrNull() ?: 6
                val minute = timeMatcher.group(2)?.toIntOrNull() ?: 0
                val amPm = timeMatcher.group(3)?.lowercase()
                if (amPm == "pm" && hour < 12) hour += 12
                if (amPm == "am" && hour == 12) hour = 0

                val (success, response) = phoneControlEngine.setAlarm(hour, minute)
                return CommandResult(handled = true, speechResponse = response, success = success)
            }
        }

        // 16. Timer ("set timer for 5 minutes")
        if (prompt.contains("timer")) {
            val minMatcher = Pattern.compile("(\\d+)\\s*(?:min|minute)", Pattern.CASE_INSENSITIVE).matcher(prompt)
            val secMatcher = Pattern.compile("(\\d+)\\s*(?:sec|second)", Pattern.CASE_INSENSITIVE).matcher(prompt)

            var seconds = 0
            if (minMatcher.find()) seconds += (minMatcher.group(1)?.toIntOrNull() ?: 0) * 60
            if (secMatcher.find()) seconds += secMatcher.group(1)?.toIntOrNull() ?: 0
            if (seconds == 0) seconds = 300 // default 5 mins

            val (success, response) = phoneControlEngine.setTimer(seconds)
            return CommandResult(handled = true, speechResponse = response, success = success)
        }

        // Not a direct local command
        return CommandResult(
            handled = false,
            speechResponse = ""
        )
    }
}
