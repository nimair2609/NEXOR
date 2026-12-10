package com.example.engine.ai

import com.example.data.local.entity.MemoryEntity
import com.example.data.model.CommandResult
import com.example.data.model.PendingConfirmationAction
import com.example.data.repository.MemoryRepository
import com.example.data.repository.NoteRepository
import com.example.data.repository.NotificationRepository
import com.example.engine.control.PhoneControlEngine
import com.example.engine.control.WhatsAppController
import com.example.engine.control.WhatsAppNotificationCache
import com.example.engine.control.WhatsAppReplyAssistant
import com.example.engine.control.WhatsAppReplyTone
import com.example.engine.control.action.ActionRegistry
import com.example.engine.search.InternetSearchEngine
import java.util.Locale
import java.util.regex.Pattern

class LocalIntentFallbackEngine(
    private val phoneControlEngine: PhoneControlEngine,
    private val whatsAppController: WhatsAppController,
    private val noteRepository: NoteRepository,
    private val notificationRepository: NotificationRepository? = null,
    private val internetSearchEngine: InternetSearchEngine? = null
) {

    suspend fun processIntent(
        rawPrompt: String,
        personalMemories: List<MemoryEntity>,
        defaultReplyTone: WhatsAppReplyTone = WhatsAppReplyTone.FRIENDLY,
        activeWhatsAppSender: String? = null
    ): CommandResult {
        val cleanPrompt = rawPrompt.trim()
        val lower = cleanPrompt.lowercase(Locale.ROOT)

        // Multi-Step AI Commands handling (e.g. "turn on the torch and increase the volume")
        val isMessageComposition = lower.contains("saying") || lower.contains(" ki ") ||
            lower.startsWith("send message") || lower.startsWith("send sms") ||
            lower.startsWith("text ") || lower.contains("ko message bhejo") || lower.contains("ko sms bhejo") ||
            lower.startsWith("search ") || lower.startsWith("find ")

        if (!isMessageComposition && (lower.contains(" and ") || lower.contains(" aur ") || lower.contains(" then ") || lower.contains(" phir "))) {
            val delimiterRegex = Regex("\\s+(?:and|aur|then|phir)\\s+", RegexOption.IGNORE_CASE)
            val parts = cleanPrompt.split(delimiterRegex).map { it.trim() }.filter { it.isNotBlank() }
            if (parts.size >= 2) {
                val subResults = parts.map { processSingleIntent(it, personalMemories, defaultReplyTone, activeWhatsAppSender) }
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
                        actionId = ActionRegistry.ACTION_MULTI_STEP,
                        parameters = mapOf("steps" to parts.joinToString(" | "))
                    )
                }
            }
        }

        return processSingleIntent(rawPrompt, personalMemories, defaultReplyTone, activeWhatsAppSender)
    }

    private suspend fun processSingleIntent(
        rawPrompt: String,
        personalMemories: List<MemoryEntity>,
        defaultReplyTone: WhatsAppReplyTone = WhatsAppReplyTone.FRIENDLY,
        activeWhatsAppSender: String? = null
    ): CommandResult {
        val prompt = rawPrompt.lowercase(Locale.ROOT).trim()

        // 1. Identity & Creators
        if (prompt.contains("who are you") || prompt.contains("tum kaun ho") || prompt.contains("what is your name") ||
            prompt == "nexor" || prompt == "nexora" || prompt.contains("tumi ke") ||
            rawPrompt.contains("তুমি কে") || rawPrompt.contains("তোমার নাম")) {
            val isBengali = rawPrompt.any { it in '\u0980'..'\u09FF' } || prompt.contains("tumi ke")
            val speech = if (isBengali) {
                "আমি নেক্সর, এনআর গ্রুপের তৈরি আপনার ব্যক্তিগত এআই সহকারী।"
            } else {
                "I am NEXOR, your personal AI assistant developed by NR Group."
            }
            return CommandResult(
                handled = true,
                speechResponse = speech,
                actionType = "IDENTITY",
                actionId = ActionRegistry.ACTION_IDENTITY
            )
        }

        if (prompt.contains("who created you") || prompt.contains("who made you") || prompt.contains("tumhe kisne banaya") || prompt.contains("nr group")) {
            return CommandResult(
                handled = true,
                speechResponse = "I was developed by NR Group to give you complete voice control over your phone and digital life.",
                actionType = "IDENTITY",
                actionId = ActionRegistry.ACTION_IDENTITY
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
                actionId = ActionRegistry.ACTION_IDENTITY
            )
        }

        // 3. Offline Math Calculations
        val mathResult = MathEngine.evaluate(rawPrompt)
        if (mathResult != null) {
            return CommandResult(
                handled = true,
                speechResponse = mathResult,
                actionType = "CALCULATION",
                actionId = ActionRegistry.ACTION_CALCULATE,
                parameters = mapOf("query" to rawPrompt)
            )
        }

        // 4. User-approved Preference / Memory Saving ("remember that ...", "yaad rakho ...")
        val memoryPatterns = listOf(
            Pattern.compile("^(?:please\\s+)?remember(?:\\s+that)?\\s+(.+)", Pattern.CASE_INSENSITIVE),
            Pattern.compile("^save\\s+(?:to|in)\\s+memory(?:\\s+that|\\s*:)?\\s+(.+)", Pattern.CASE_INSENSITIVE),
            Pattern.compile("^yaad\\s+rakho(?:\\s+ki)?\\s+(.+)", Pattern.CASE_INSENSITIVE)
        )
        for (pattern in memoryPatterns) {
            val matcher = pattern.matcher(rawPrompt)
            if (matcher.find()) {
                val memoryBody = matcher.group(1)?.trim() ?: ""
                if (memoryBody.isNotBlank()) {
                    val title = if (memoryBody.length > 28) memoryBody.take(28) + "…" else memoryBody
                    val isHindi = prompt.contains("yaad") || prompt.contains("rakho")
                    val speech = if (isHindi) {
                        "Kya main aapki encrypted memory mein yeh save kar loon: \"$memoryBody\"? Haan ya confirm bolein."
                    } else {
                        "Would you like me to remember this in your encrypted local memory: \"$memoryBody\"? Say confirm or tap Approve."
                    }
                    return CommandResult(
                        handled = true,
                        speechResponse = speech,
                        actionType = "MEMORY_SAVE",
                        actionId = ActionRegistry.ACTION_SAVE_MEMORY,
                        requiresConfirmation = true,
                        pendingAction = PendingConfirmationAction.SaveMemory(
                            category = MemoryRepository.CATEGORY_PERMANENT,
                            title = title,
                            content = memoryBody
                        ),
                        parameters = mapOf(
                            "category" to MemoryRepository.CATEGORY_PERMANENT,
                            "title" to title,
                            "content" to memoryBody
                        )
                    )
                }
            }
        }

        // 5. Notes & Reminders creation
        val noteSavePatterns = listOf(
            Pattern.compile("^(?:take|write|make|add|save)(?:\\s+a)?\\s+note(?:\\s+that|\\s*:)?\\s+(.+)", Pattern.CASE_INSENSITIVE),
            Pattern.compile("^note\\s+down(?:\\s+that|\\s*:)?\\s+(.+)", Pattern.CASE_INSENSITIVE),
            Pattern.compile("^remind\\s+me\\s+to\\s+(.+)", Pattern.CASE_INSENSITIVE),
            Pattern.compile("^set\\s+(?:a\\s+)?reminder(?:\\s+to|\\s+for)?\\s+(.+)", Pattern.CASE_INSENSITIVE),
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
                        actionId = ActionRegistry.ACTION_SAVE_NOTE,
                        parameters = mapOf("content" to content, "tag" to tag)
                    )
                }
            }
        }

        // 6. Notes Retrieval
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
                actionId = ActionRegistry.ACTION_READ_NOTES
            )
        }

        // 7. Task and Planning Engine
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
                        actionId = ActionRegistry.ACTION_CREATE_TASK,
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
                    val highMsg = if (highPriority != null) " Ek high priority ka hai: \"${highPriority.title}\"." else ""
                    "Tumhare ${pending.size} tasks pending hain.$highMsg"
                } else {
                    val highMsg = if (highPriority != null) " One is high priority: \"${highPriority.title}\"." else ""
                    "You have ${pending.size} pending task${if (pending.size > 1) "s" else ""}.$highMsg"
                }
            }
            return CommandResult(
                handled = true,
                speechResponse = speech,
                actionType = "TASKS_QUERY",
                actionId = ActionRegistry.ACTION_QUERY_TASKS
            )
        }

        if (prompt.startsWith("complete task") || prompt.startsWith("finish task") || prompt.contains("task complete karo")) {
            val taskQuery = rawPrompt.replace(Regex("^(?:complete|finish)\\s+task\\s*", RegexOption.IGNORE_CASE), "")
                .replace(Regex("task complete karo", RegexOption.IGNORE_CASE), "").trim()
            val pending = noteRepository.getPendingTasksSnapshot()
            val targetTask = if (taskQuery.isNotBlank()) {
                pending.firstOrNull { it.title.contains(taskQuery, ignoreCase = true) } ?: pending.firstOrNull()
            } else pending.firstOrNull()

            return if (targetTask != null) {
                noteRepository.toggleTaskCompletion(targetTask)
                CommandResult(
                    handled = true,
                    speechResponse = "Task completed: \"${targetTask.title}\". Great job!",
                    actionType = "TASK_COMPLETED",
                    actionId = ActionRegistry.ACTION_COMPLETE_TASK,
                    parameters = mapOf("title" to targetTask.title)
                )
            } else {
                CommandResult(
                    handled = true,
                    speechResponse = "No pending task found matching \"$taskQuery\".",
                    actionType = "TASK_NOT_FOUND",
                    actionId = ActionRegistry.ACTION_COMPLETE_TASK,
                    success = false
                )
            }
        }

        // 7b. Calendar & Daily Agenda ("What's on my calendar tomorrow?", "What's my schedule today?")
        if (prompt.contains("open calendar") || prompt == "calendar") {
            val (ok, msg) = phoneControlEngine.openCalendarApp()
            return CommandResult(
                handled = true,
                speechResponse = msg,
                actionType = "OPEN_CALENDAR",
                actionId = ActionRegistry.ACTION_GET_AGENDA,
                success = ok
            )
        }
        if ((prompt.contains("calendar") || prompt.contains("agenda") || prompt.contains("schedule") ||
                prompt.contains("events") || prompt.contains("kal ka plan") || rawPrompt.contains("ক্যালেন্ডার")) &&
            !prompt.contains("remind") && !prompt.contains("add event")
        ) {
            val dayHint = when {
                prompt.contains("tomorrow") || prompt.contains("kal") || rawPrompt.contains("আগামীকাল") -> "TOMORROW"
                prompt.contains("week") -> "WEEK"
                else -> "TODAY"
            }
            val plannerItems = noteRepository.getNotesSnapshot()
            val (ok, msg) = phoneControlEngine.getAgendaSummary(dayHint, plannerItems)
            return CommandResult(
                handled = true,
                speechResponse = msg,
                actionType = "GET_AGENDA",
                actionId = ActionRegistry.ACTION_GET_AGENDA,
                parameters = mapOf("day_hint" to dayHint),
                success = ok
            )
        }

        // 8. Time & Date queries
        if (prompt.contains("time") || prompt.contains("kya time") || prompt.contains("kitna baje") || prompt.contains("time batao") ||
            prompt.contains("koto baje") || prompt.contains("shomoy koto") || rawPrompt.contains("কটা বাজে") || rawPrompt.contains("সময় কত")) {
            return CommandResult(
                handled = true,
                speechResponse = phoneControlEngine.getCurrentTime(),
                actionType = "TIME_QUERY",
                actionId = ActionRegistry.ACTION_GET_TIME
            )
        }

        if (prompt.contains("date") || prompt.contains("aaj kaun sa din") || prompt.contains("today's date") || prompt.contains("aaj ki date") ||
            prompt.contains("ajker tarikh") || prompt.contains("aj ki bar") || rawPrompt.contains("তারিখ") || rawPrompt.contains("আজ কি বার")) {
            return CommandResult(
                handled = true,
                speechResponse = phoneControlEngine.getCurrentDate(),
                actionType = "DATE_QUERY",
                actionId = ActionRegistry.ACTION_GET_DATE
            )
        }

        // 9. Battery, Device Info, Network
        if (prompt.contains("battery") || prompt.contains("charge") || prompt.contains("kitni charging") || prompt.contains("battery percentage") ||
            rawPrompt.contains("ব্যাটারি")) {
            return CommandResult(
                handled = true,
                speechResponse = phoneControlEngine.getBatteryInfo(),
                actionType = "BATTERY_QUERY",
                actionId = ActionRegistry.ACTION_GET_BATTERY
            )
        }

        if (prompt.contains("device information") || prompt.contains("device info") || prompt.contains("device details") ||
            prompt.contains("phone details") || prompt.contains("phone info") || prompt.contains("phone ki jankari")) {
            return CommandResult(
                handled = true,
                speechResponse = phoneControlEngine.getDeviceHardwareInfo(),
                actionType = "DEVICE_INFO",
                actionId = ActionRegistry.ACTION_GET_DEVICE_INFO
            )
        }

        if (prompt.contains("internet") || prompt.contains("network status") || prompt.contains("connectivity")) {
            return CommandResult(
                handled = true,
                speechResponse = phoneControlEngine.getNetworkInfo(),
                actionType = "NETWORK_QUERY",
                actionId = ActionRegistry.ACTION_GET_NETWORK
            )
        }

        // 10. Flashlight / Torch Controls
        if (prompt.contains("flashlight on") || prompt.contains("torch on") || prompt.contains("turn on flashlight") ||
            prompt.contains("turn on torch") || prompt.contains("turn on the torch") || prompt.contains("torch chalu karo") ||
            prompt.contains("torch jalao") || prompt.contains("torch on karo") || prompt.contains("flashlight chalu karo") ||
            prompt.contains("light on") || prompt.contains("light jalao") || prompt.contains("light chalu karo") ||
            prompt.contains("torch jwalo") || prompt.contains("torch on koro") ||
            rawPrompt.contains("টর্চ জ্বালাও") || rawPrompt.contains("লাইট জ্বালাও")) {
            val (success, speech) = phoneControlEngine.controlFlashlight(true)
            return CommandResult(
                handled = true,
                speechResponse = speech,
                actionType = "DEVICE_CONTROL",
                actionId = ActionRegistry.ACTION_TORCH_CONTROL,
                parameters = mapOf("state" to "ON"),
                success = success
            )
        }
        if (prompt.contains("flashlight off") || prompt.contains("torch off") || prompt.contains("turn off flashlight") ||
            prompt.contains("turn off torch") || prompt.contains("turn off the torch") || prompt.contains("torch band karo") ||
            prompt.contains("torch bujhao") || prompt.contains("torch off karo") || prompt.contains("flashlight band karo") ||
            prompt.contains("light off") || prompt.contains("light bujhao") || prompt.contains("light band karo") ||
            prompt.contains("torch bondho koro") ||
            rawPrompt.contains("টর্চ বন্ধ") || rawPrompt.contains("লাইট বন্ধ")) {
            val (success, speech) = phoneControlEngine.controlFlashlight(false)
            return CommandResult(
                handled = true,
                speechResponse = speech,
                actionType = "DEVICE_CONTROL",
                actionId = ActionRegistry.ACTION_TORCH_CONTROL,
                parameters = mapOf("state" to "OFF"),
                success = success
            )
        }

        // 11. Airplane Mode & Settings
        if (prompt.contains("airplane mode") || prompt.contains("flight mode") || prompt.contains("hawai mode")) {
            if (prompt.contains("setting") || prompt.contains("open") || prompt.contains("kholo")) {
                val (success, speech) = phoneControlEngine.openAirplaneModeSettings()
                return CommandResult(
                    handled = true,
                    speechResponse = speech,
                    actionType = "DEVICE_SETTINGS",
                    actionId = ActionRegistry.ACTION_OPEN_SETTINGS,
                    parameters = mapOf("type" to "AIRPLANE"),
                    success = success
                )
            }
            return CommandResult(
                handled = true,
                speechResponse = phoneControlEngine.getAirplaneModeInfo(),
                actionType = "DEVICE_STATUS",
                actionId = ActionRegistry.ACTION_GET_AIRPLANE_STATUS
            )
        }

        if (prompt.contains("wifi setting") || prompt.contains("wi-fi setting") || prompt == "open wifi" || prompt == "wifi kholo") {
            val (success, speech) = phoneControlEngine.openDeviceSettings("WIFI")
            return CommandResult(handled = true, speechResponse = speech, actionType = "DEVICE_SETTINGS", actionId = ActionRegistry.ACTION_OPEN_SETTINGS, parameters = mapOf("type" to "WIFI"), success = success)
        }
        if (prompt.contains("bluetooth setting") || prompt == "open bluetooth" || prompt == "bluetooth kholo") {
            val (success, speech) = phoneControlEngine.openDeviceSettings("BLUETOOTH")
            return CommandResult(handled = true, speechResponse = speech, actionType = "DEVICE_SETTINGS", actionId = ActionRegistry.ACTION_OPEN_SETTINGS, parameters = mapOf("type" to "BLUETOOTH"), success = success)
        }
        if (prompt.contains("network setting") || prompt.contains("wireless setting")) {
            val (success, speech) = phoneControlEngine.openDeviceSettings("NETWORK")
            return CommandResult(handled = true, speechResponse = speech, actionType = "DEVICE_SETTINGS", actionId = ActionRegistry.ACTION_OPEN_SETTINGS, parameters = mapOf("type" to "NETWORK"), success = success)
        }
        if (prompt.contains("app setting") || prompt.contains("application setting")) {
            val (success, speech) = phoneControlEngine.openDeviceSettings("APPS")
            return CommandResult(handled = true, speechResponse = speech, actionType = "DEVICE_SETTINGS", actionId = ActionRegistry.ACTION_OPEN_SETTINGS, parameters = mapOf("type" to "APPS"), success = success)
        }

        // 12. Device Navigation (Home, Back, Recent Apps)
        if (prompt == "go home" || prompt == "home screen" || prompt.contains("go to home") || prompt.contains("home jao")) {
            val (ok, msg) = phoneControlEngine.navigateDevice("HOME")
            return CommandResult(handled = true, speechResponse = msg, actionType = "DEVICE_NAVIGATION", actionId = ActionRegistry.ACTION_NAVIGATE_DEVICE, parameters = mapOf("target" to "HOME"), success = ok)
        }
        if (prompt == "go back" || prompt == "navigate back" || prompt == "peeche jao") {
            val (ok, msg) = phoneControlEngine.navigateDevice("BACK")
            return CommandResult(handled = true, speechResponse = msg, actionType = "DEVICE_NAVIGATION", actionId = ActionRegistry.ACTION_NAVIGATE_DEVICE, parameters = mapOf("target" to "BACK"), success = ok)
        }
        if (prompt.contains("recent apps") || prompt.contains("switch app") || prompt.contains("app switcher")) {
            val (ok, msg) = phoneControlEngine.navigateDevice("RECENTS")
            return CommandResult(handled = true, speechResponse = msg, actionType = "DEVICE_NAVIGATION", actionId = ActionRegistry.ACTION_NAVIGATE_DEVICE, parameters = mapOf("target" to "RECENTS"), success = ok)
        }

        // 13. Volume controls
        if (prompt.contains("volume up") || prompt.contains("increase volume") || prompt.contains("volume badhao") ||
            prompt.contains("aawaz badhao") || prompt.contains("turn up volume") || prompt.contains("aawaz tez karo") ||
            prompt.contains("sound barao") || prompt.contains("awaj barao") ||
            rawPrompt.contains("সাউন্ড বাড়াও") || rawPrompt.contains("আওয়াজ বাড়াও")) {
            return CommandResult(
                handled = true,
                speechResponse = phoneControlEngine.adjustVolume(true),
                actionType = "DEVICE_CONTROL",
                actionId = ActionRegistry.ACTION_VOLUME_CONTROL,
                parameters = mapOf("direction" to "UP")
            )
        }
        if (prompt.contains("volume down") || prompt.contains("decrease volume") || prompt.contains("volume kam karo") ||
            prompt.contains("aawaz kam karo") || prompt.contains("turn down volume") || prompt.contains("aawaz dheemi karo") ||
            prompt.contains("sound komao") || prompt.contains("awaj komao") ||
            rawPrompt.contains("সাউন্ড কমাও") || rawPrompt.contains("আওয়াজ কমাও")) {
            return CommandResult(
                handled = true,
                speechResponse = phoneControlEngine.adjustVolume(false),
                actionType = "DEVICE_CONTROL",
                actionId = ActionRegistry.ACTION_VOLUME_CONTROL,
                parameters = mapOf("direction" to "DOWN")
            )
        }
        if (prompt == "mute" || prompt == "mute the phone" || prompt == "mute audio" || prompt.contains("mute volume") ||
            prompt.contains("aawaz band karo") || prompt.contains("chup raho") || prompt.contains("phone mute karo")) {
            return CommandResult(
                handled = true,
                speechResponse = phoneControlEngine.setVolumeMute(true),
                actionType = "DEVICE_CONTROL",
                actionId = ActionRegistry.ACTION_VOLUME_CONTROL,
                parameters = mapOf("direction" to "MUTE")
            )
        }
        if (prompt == "unmute" || prompt == "unmute the phone" || prompt.contains("unmute audio") || prompt.contains("unmute volume") ||
            prompt.contains("aawaz chalu karo") || prompt.contains("phone unmute karo")) {
            return CommandResult(
                handled = true,
                speechResponse = phoneControlEngine.setVolumeMute(false),
                actionType = "DEVICE_CONTROL",
                actionId = ActionRegistry.ACTION_VOLUME_CONTROL,
                parameters = mapOf("direction" to "UNMUTE")
            )
        }

        // 14. WhatsApp Intelligence: Grouped Unread Reading, Sender Readouts, Summaries & Photo Checks
        val senderReadPattern = Pattern.compile(
            "(?:read|check|what\\s+did|show)\\s+([a-zA-Z][a-zA-Z0-9\\s]{0,24}?)(?:'s|s)?\\s+(?:whatsapp\\s+)?(?:messages?|msgs?|texts?|say|sent|photo)",
            Pattern.CASE_INSENSITIVE
        )
        val senderReadMatcher = senderReadPattern.matcher(rawPrompt)
        if (senderReadMatcher.find()) {
            val candidateSender = senderReadMatcher.group(1)?.trim().orEmpty()
                .replace(Regex("^(?:my|unread|new|all)\\s+", RegexOption.IGNORE_CASE), "")
                .trim()
            if (candidateSender.isNotBlank() &&
                !candidateSender.equals("my", ignoreCase = true) &&
                !candidateSender.equals("unread", ignoreCase = true) &&
                !candidateSender.equals("whatsapp", ignoreCase = true) &&
                !candidateSender.equals("notification", ignoreCase = true) &&
                !candidateSender.equals("notifications", ignoreCase = true)
            ) {
                val (group, speech) = whatsAppController.readMessagesFromSender(candidateSender)
                val clarification = if (group != null && group.hasMedia && group.mediaType == "PHOTO") {
                    PendingClarification.WhatsAppPhotoCheck(
                        senderName = group.sender,
                        notificationKey = group.notificationKey,
                        mediaUriString = group.accessibleMediaUri
                    )
                } else null
                return CommandResult(
                    handled = true,
                    speechResponse = speech,
                    actionType = "WHATSAPP_CHECK",
                    actionId = ActionRegistry.ACTION_READ_NOTIFICATIONS,
                    parameters = mapOf("sender" to (group?.sender ?: candidateSender)),
                    clarification = clarification
                )
            }
        }

        if (prompt.contains("summarize") && (prompt.contains("whatsapp") || prompt.contains("messages") || prompt.contains("notifications"))) {
            val summary = whatsAppController.summarizeAllUnread()
            return CommandResult(
                handled = true,
                speechResponse = summary,
                actionType = "WHATSAPP_SUMMARY",
                actionId = ActionRegistry.ACTION_READ_NOTIFICATIONS
            )
        }

        val isWhatsAppReadQuery = (prompt.contains("whatsapp") && (prompt.contains("check") || prompt.contains("unread") || prompt.contains("notification") || prompt.contains("message") || prompt.contains("any new") || prompt.contains("padho") || prompt.contains("dekh") || prompt.contains("summary"))) ||
            prompt.contains("read my unread messages") ||
            prompt.contains("any unread messages") ||
            prompt.contains("who messaged me") ||
            prompt.contains("kiska message aaya")

        if (isWhatsAppReadQuery) {
            val groups = whatsAppController.getGroupedUnreadThreads()
            val overview = whatsAppController.getConversationalOverview()
            val clarification = when {
                groups.size == 1 && groups.first().hasMedia && groups.first().mediaType == "PHOTO" -> {
                    val g = groups.first()
                    PendingClarification.WhatsAppPhotoCheck(
                        senderName = g.sender,
                        notificationKey = g.notificationKey,
                        mediaUriString = g.accessibleMediaUri
                    )
                }
                groups.isNotEmpty() -> PendingClarification.WhatsAppReadSelection(groups.map { it.sender })
                else -> null
            }
            return CommandResult(
                handled = true,
                speechResponse = overview,
                actionType = "WHATSAPP_CHECK",
                actionId = ActionRegistry.ACTION_READ_NOTIFICATIONS,
                parameters = mapOf("senders" to groups.joinToString(",") { it.sender }),
                clarification = clarification
            )
        }

        if (prompt.contains("open") && (prompt.contains("whatsapp photo") || prompt.contains("that photo") || prompt.contains("the photo"))) {
            val target = activeWhatsAppSender ?: whatsAppController.getGroupedUnreadThreads().firstOrNull { it.hasMedia }?.sender ?: "WhatsApp"
            val (ok, msg) = whatsAppController.openChat(target)
            return CommandResult(
                handled = true,
                speechResponse = msg,
                actionType = "OPEN_WHATSAPP_MEDIA",
                actionId = ActionRegistry.ACTION_OPEN_APP,
                success = ok
            )
        }

        if (prompt.contains("read my notifications") || prompt.contains("check notifications") ||
            prompt.contains("mere notifications") || prompt.contains("anything important")) {
            val repo = notificationRepository
            val speech = if (repo != null) {
                val recent = repo.getRecentNotifications(5)
                if (recent.isEmpty()) {
                    "Boss, you have no recent notifications right now. Make sure Notification Access is granted in Diagnostics if you're expecting alerts."
                } else {
                    val details = recent.joinToString(". ") { "${it.appName} from ${it.senderOrTitle}: ${it.messageContent.take(60)}" }
                    "Boss, here are your latest notifications: $details"
                }
            } else {
                whatsAppController.getConversationalOverview()
            }
            return CommandResult(
                handled = true,
                speechResponse = speech,
                actionType = "NOTIFICATIONS_READ",
                actionId = ActionRegistry.ACTION_READ_NOTIFICATIONS
            )
        }

        // 15. WhatsApp Reply Assistant & Natural Multi-Tone Composition
        val requestedTone = WhatsAppReplyTone.detectRequestedTone(rawPrompt) ?: defaultReplyTone

        if ((prompt.contains("don't send") || prompt.contains("do not send") || prompt.contains("dont send")) &&
            (prompt.contains("just show") || prompt.contains("show me") || prompt.contains("draft"))
        ) {
            val recipient = activeWhatsAppSender ?: whatsAppController.getGroupedUnreadThreads().firstOrNull()?.sender ?: "that contact"
            val incomingCtx = if (recipient != "that contact") whatsAppController.getLatestUnreadContextForSender(recipient) else ""
            val preview = WhatsAppReplyAssistant.draftHumanReply(
                recipient = recipient,
                rawIntent = rawPrompt.replace(Regex("don'?t send.*", RegexOption.IGNORE_CASE), "").trim().ifBlank { "on my way" },
                incomingContext = incomingCtx,
                tone = requestedTone
            )
            return CommandResult(
                handled = true,
                speechResponse = "Boss, I won't send anything yet. Here's the draft for $recipient: \"$preview\"",
                actionType = "WHATSAPP_DRAFT_PREVIEW",
                requiresConfirmation = false
            )
        }

        val sendPattern1 = Pattern.compile("(?:send\\s+(?:a\\s+)?message\\s+to|tell|text|whatsapp)\\s+([a-zA-Z0-9\\s]+?)(?:\\s+(?:saying|that)\\s+)(.+)", Pattern.CASE_INSENSITIVE)
        val matcher1 = sendPattern1.matcher(rawPrompt)
        if (matcher1.find()) {
            val recipient = matcher1.group(1)?.trim() ?: ""
            val messageBody = matcher1.group(2)?.trim() ?: ""
            if (recipient.isNotBlank() && messageBody.isNotBlank()) {
                val incomingCtx = whatsAppController.getLatestUnreadContextForSender(recipient)
                val finalMessage = if (rawPrompt.lowercase(Locale.ROOT).startsWith("tell ")) {
                    WhatsAppReplyAssistant.draftHumanReply(recipient, messageBody, incomingCtx, requestedTone)
                } else {
                    messageBody
                }
                val draft = whatsAppController.prepareDraft(recipient, finalMessage, requestedTone)
                return CommandResult(
                    handled = true,
                    speechResponse = "Boss, here's a draft for ${draft.recipient}: \"${draft.text}\". Should I send it?",
                    actionType = "WHATSAPP_SEND",
                    actionId = ActionRegistry.ACTION_SEND_WHATSAPP,
                    requiresConfirmation = true,
                    pendingAction = PendingConfirmationAction.SendWhatsAppMessage(
                        recipientOrGroup = draft.recipient,
                        message = draft.text,
                        replyTone = draft.tone.name,
                        hasRemoteInput = draft.hasRemoteInput,
                        notificationKey = draft.notificationKey
                    ),
                    parameters = mapOf("recipient" to draft.recipient, "message" to draft.text, "tone" to draft.tone.name)
                )
            }
        }

        // Natural "Tell Mom I'll call her later" (no explicit 'that'/'saying')
        val tellDirectPattern = Pattern.compile("^tell\\s+([a-zA-Z0-9]+)\\s+(?!that\\b|saying\\b)(.+)", Pattern.CASE_INSENSITIVE)
        val tellDirectMatcher = tellDirectPattern.matcher(rawPrompt)
        if (tellDirectMatcher.find()) {
            val recipient = tellDirectMatcher.group(1)?.trim().orEmpty()
            val intentBody = tellDirectMatcher.group(2)?.trim().orEmpty()
            if (recipient.isNotBlank() && intentBody.isNotBlank()) {
                val incomingCtx = whatsAppController.getLatestUnreadContextForSender(recipient)
                val crafted = WhatsAppReplyAssistant.draftHumanReply(recipient, intentBody, incomingCtx, requestedTone)
                val draft = whatsAppController.prepareDraft(recipient, crafted, requestedTone)
                return CommandResult(
                    handled = true,
                    speechResponse = "Boss, I drafted this for ${draft.recipient}: \"${draft.text}\". Want me to send it?",
                    actionType = "WHATSAPP_SEND",
                    actionId = ActionRegistry.ACTION_SEND_WHATSAPP,
                    requiresConfirmation = true,
                    pendingAction = PendingConfirmationAction.SendWhatsAppMessage(
                        recipientOrGroup = draft.recipient,
                        message = draft.text,
                        replyTone = draft.tone.name,
                        hasRemoteInput = draft.hasRemoteInput,
                        notificationKey = draft.notificationKey
                    ),
                    parameters = mapOf("recipient" to draft.recipient, "message" to draft.text, "tone" to draft.tone.name)
                )
            }
        }

        val replyPattern = Pattern.compile(
            "^reply\\s+(?:to\\s+)?([a-zA-Z0-9\\s]+?)(?:\\s+(?:saying|with|that)\\s+(.+))?$",
            Pattern.CASE_INSENSITIVE
        )
        val replyMatcher = replyPattern.matcher(rawPrompt)
        if (replyMatcher.find()) {
            val rawTarget = replyMatcher.group(1)?.trim().orEmpty()
            val cleanedTarget = rawTarget
                .replace(Regex("\\s+(?:in|with|casually|friendly|funny|caring|professional|hinglish|hindi|english).*$", RegexOption.IGNORE_CASE), "")
                .trim()
            val isStyleOnlyReply = rawTarget.lowercase(Locale.ROOT) in setOf("casually", "friendly", "funny", "caring", "professional", "in hinglish", "in hindi", "in english")
            val recipient = if (isStyleOnlyReply) {
                activeWhatsAppSender ?: whatsAppController.getGroupedUnreadThreads().firstOrNull()?.sender.orEmpty()
            } else {
                cleanedTarget
            }
            val intentBody = replyMatcher.group(2)?.trim().orEmpty()
            if (recipient.isNotBlank()) {
                val incomingCtx = whatsAppController.getLatestUnreadContextForSender(recipient)
                val crafted = WhatsAppReplyAssistant.draftHumanReply(recipient, intentBody, incomingCtx, requestedTone)
                val draft = whatsAppController.prepareDraft(recipient, crafted, requestedTone)
                return CommandResult(
                    handled = true,
                    speechResponse = "Boss, here's a ${requestedTone.label.lowercase()} reply for ${draft.recipient}: \"${draft.text}\". Should I send it?",
                    actionType = "WHATSAPP_SEND",
                    actionId = ActionRegistry.ACTION_SEND_WHATSAPP,
                    requiresConfirmation = true,
                    pendingAction = PendingConfirmationAction.SendWhatsAppMessage(
                        recipientOrGroup = draft.recipient,
                        message = draft.text,
                        replyTone = draft.tone.name,
                        hasRemoteInput = draft.hasRemoteInput,
                        notificationKey = draft.notificationKey
                    ),
                    parameters = mapOf("recipient" to draft.recipient, "message" to draft.text, "tone" to draft.tone.name)
                )
            }
        }

        if (prompt.startsWith("say ") || prompt.startsWith("draft reply")) {
            val body = rawPrompt.replace(Regex("^(?:say|draft\\s+reply(?:\\s+saying)?)\\s+", RegexOption.IGNORE_CASE), "").trim()
            if (body.isNotBlank()) {
                val recipient = activeWhatsAppSender ?: whatsAppController.getGroupedUnreadThreads().firstOrNull()?.sender
                val incomingCtx = recipient?.let { whatsAppController.getLatestUnreadContextForSender(it) }.orEmpty()
                val crafted = WhatsAppReplyAssistant.draftHumanReply(recipient ?: "friend", body, incomingCtx, requestedTone)
                if (recipient != null) {
                    val draft = whatsAppController.prepareDraft(recipient, crafted, requestedTone)
                    return CommandResult(
                        handled = true,
                        speechResponse = "Boss, here's how that sounds for ${draft.recipient}: \"${draft.text}\". Should I send it?",
                        actionType = "WHATSAPP_SEND",
                        actionId = ActionRegistry.ACTION_SEND_WHATSAPP,
                        requiresConfirmation = true,
                        pendingAction = PendingConfirmationAction.SendWhatsAppMessage(
                            recipientOrGroup = draft.recipient,
                            message = draft.text,
                            replyTone = draft.tone.name,
                            hasRemoteInput = draft.hasRemoteInput,
                            notificationKey = draft.notificationKey
                        ),
                        parameters = mapOf("recipient" to draft.recipient, "message" to draft.text, "tone" to draft.tone.name)
                    )
                } else {
                    return CommandResult(
                        handled = true,
                        speechResponse = "Boss, here's a natural draft: \"$crafted\". Who should I send it to?",
                        actionType = "WHATSAPP_DRAFT_ONLY"
                    )
                }
            }
        }

        val sendPatternHinglish = Pattern.compile("([a-zA-Z0-9\\s]+?)\\s+ko\\s+message\\s+bhejo\\s+(?:ki|saying)\\s+(.+)", Pattern.CASE_INSENSITIVE)
        val matcherHinglish = sendPatternHinglish.matcher(rawPrompt)
        if (matcherHinglish.find()) {
            val recipient = matcherHinglish.group(1)?.trim() ?: ""
            val messageBody = matcherHinglish.group(2)?.trim() ?: ""
            if (recipient.isNotBlank() && messageBody.isNotBlank()) {
                val draft = whatsAppController.prepareDraft(recipient, messageBody, WhatsAppReplyTone.HINGLISH)
                return CommandResult(
                    handled = true,
                    speechResponse = "Boss, aapka message ${draft.recipient} ke liye ready hai: \"${draft.text}\". Kya main WhatsApp mein bhej doon? Haan ya confirm bolein.",
                    actionType = "WHATSAPP_SEND",
                    actionId = ActionRegistry.ACTION_SEND_WHATSAPP,
                    requiresConfirmation = true,
                    pendingAction = PendingConfirmationAction.SendWhatsAppMessage(
                        recipientOrGroup = draft.recipient,
                        message = draft.text,
                        replyTone = draft.tone.name,
                        hasRemoteInput = draft.hasRemoteInput,
                        notificationKey = draft.notificationKey
                    ),
                    parameters = mapOf("recipient" to draft.recipient, "message" to draft.text, "tone" to draft.tone.name)
                )
            }
        }

        // 16. SMS composition (with contact lookup / disambiguation)
        val smsPattern = Pattern.compile("(?:send\\s+(?:an?\\s+)?sms\\s+to|sms)\\s+([a-zA-Z0-9\\s]+?)(?:\\s+(?:saying|that)\\s+)(.+)", Pattern.CASE_INSENSITIVE)
        val smsMatcher = smsPattern.matcher(rawPrompt)
        if (smsMatcher.find()) {
            val recipient = smsMatcher.group(1)?.trim() ?: ""
            val messageBody = smsMatcher.group(2)?.trim() ?: ""
            if (recipient.isNotBlank() && messageBody.isNotBlank()) {
                val hasDigits = recipient.any { it.isDigit() }
                if (!hasDigits && !phoneControlEngine.hasContactsPermission()) {
                    return CommandResult(
                        handled = true,
                        speechResponse = "I need Contacts permission to look up $recipient for SMS. Please grant Read Contacts or provide the phone number.",
                        actionType = "PERMISSION_REQUIRED",
                        actionId = ActionRegistry.ACTION_FIND_CONTACT,
                        parameters = mapOf("query" to recipient),
                        success = false
                    )
                }
                val candidates = if (hasDigits) emptyList() else phoneControlEngine.findContactCandidates(recipient, limit = 5)
                if (candidates.size > 1) {
                    val listing = candidates.mapIndexed { idx, c -> "${idx + 1}. ${c.displayName}" }.joinToString(", ")
                    return CommandResult(
                        handled = true,
                        speechResponse = "I found ${candidates.size} contacts matching $recipient: $listing. Which one should I text?",
                        actionType = "CONTACT_DISAMBIGUATION",
                        actionId = ActionRegistry.ACTION_SEND_SMS,
                        parameters = mapOf("recipient" to recipient, "message" to messageBody),
                        clarification = PendingClarification.ContactSelection(
                            actionKind = "SMS",
                            queryName = recipient,
                            pendingMessage = messageBody,
                            candidates = candidates
                        )
                    )
                }
                val resolvedRecipient = if (hasDigits) recipient else candidates.firstOrNull()?.phoneNumber ?: recipient
                val displayRecipient = if (hasDigits) recipient else candidates.firstOrNull()?.displayName ?: recipient
                if (!hasDigits && candidates.isEmpty()) {
                    return CommandResult(
                        handled = true,
                        speechResponse = "I couldn't find a saved contact named \"$recipient\" for SMS. Please tell me their phone number.",
                        actionType = "CONTACT_NOT_FOUND",
                        actionId = ActionRegistry.ACTION_FIND_CONTACT,
                        parameters = mapOf("query" to recipient),
                        success = false
                    )
                }
                return CommandResult(
                    handled = true,
                    speechResponse = "I prepared an SMS for $displayRecipient: \"$messageBody\". Would you like me to prepare it? Say yes or confirm.",
                    actionType = "SMS_SEND",
                    actionId = ActionRegistry.ACTION_SEND_SMS,
                    requiresConfirmation = true,
                    pendingAction = PendingConfirmationAction.SendSms(
                        recipientOrNumber = resolvedRecipient,
                        message = messageBody
                    ),
                    parameters = mapOf("recipient" to displayRecipient, "message" to messageBody)
                )
            }
        }

        // 16b. Find Contact (handles multiple-match disambiguation)
        val contactLookupPatterns = listOf(
            Pattern.compile("^(?:find|search|lookup|look\\s+up)\\s+contact\\s+(.+)", Pattern.CASE_INSENSITIVE),
            Pattern.compile("^(?:what\\s+is|get|find)\\s+(.+?)\\s+(?:phone\\s+)?number$", Pattern.CASE_INSENSITIVE),
            Pattern.compile("^(.+?)\\s+ka\\s+(?:phone\\s+)?number\\s*(?:batao|nikalo)?$", Pattern.CASE_INSENSITIVE),
            Pattern.compile("^(.+?)\\s+er\\s+(?:phone\\s+)?number\\s*(?:bolo|khujo)?$", Pattern.CASE_INSENSITIVE)
        )
        for (pattern in contactLookupPatterns) {
            val matcher = pattern.matcher(rawPrompt.trim())
            if (matcher.find()) {
                val query = matcher.group(1)?.trim().orEmpty()
                if (query.isNotBlank()) {
                    val candidates = phoneControlEngine.findContactCandidates(query, limit = 5)
                    if (candidates.size > 1) {
                        val listing = candidates.mapIndexed { idx, c -> "${idx + 1}. ${c.displayName} (${c.phoneNumber})" }.joinToString(", ")
                        return CommandResult(
                            handled = true,
                            speechResponse = "I found ${candidates.size} matching contacts: $listing. Which one do you mean?",
                            actionType = "CONTACT_DISAMBIGUATION",
                            actionId = ActionRegistry.ACTION_FIND_CONTACT,
                            parameters = mapOf("query" to query),
                            clarification = PendingClarification.ContactSelection(
                                actionKind = "FIND",
                                queryName = query,
                                candidates = candidates
                            )
                        )
                    }
                    val (success, response) = phoneControlEngine.findContactsMatching(query)
                    return CommandResult(
                        handled = true,
                        speechResponse = response,
                        actionType = "FIND_CONTACT",
                        actionId = ActionRegistry.ACTION_FIND_CONTACT,
                        parameters = mapOf("query" to query),
                        success = success
                    )
                }
            }
        }

        // 16c. Media Playback Controls (pause, resume, next, previous, stop) & Music Search/Play
        val mediaCmd = when {
            prompt == "pause" || prompt.contains("pause music") || prompt.contains("pause song") ||
                prompt.contains("pause playback") || prompt.contains("gaana roko") || prompt.contains("gaan thamao") ||
                rawPrompt.contains("গান থামাও") -> "PAUSE"
            prompt == "resume music" || prompt.contains("resume song") || prompt.contains("continue music") ||
                prompt.contains("resume playback") || prompt.contains("গান চালাও") -> "PLAY"
            prompt.contains("next song") || prompt.contains("next track") || prompt.contains("skip song") ||
                prompt.contains("skip track") || prompt.contains("agla gaana") || prompt.contains("porer gaan") ||
                rawPrompt.contains("পরের গান") -> "NEXT"
            prompt.contains("previous song") || prompt.contains("previous track") || prompt.contains("last song") ||
                prompt.contains("pichla gaana") || prompt.contains("ager gaan") ||
                rawPrompt.contains("আগের গান") -> "PREVIOUS"
            prompt.contains("stop music") || prompt.contains("stop song") || prompt.contains("music band karo") -> "STOP"
            else -> null
        }
        if (mediaCmd != null) {
            val (success, response) = phoneControlEngine.controlMediaPlayback(mediaCmd)
            return CommandResult(
                handled = true,
                speechResponse = response,
                actionType = "MEDIA_CONTROL",
                actionId = ActionRegistry.ACTION_MEDIA_CONTROL,
                parameters = mapOf("command" to mediaCmd),
                success = success
            )
        }

        // Open-ended music discovery prompt -> ask short clarifying question before launching music app
        if ((prompt.startsWith("find ") || prompt.startsWith("suggest ") || prompt.startsWith("recommend ")) &&
            (prompt.contains("music") || prompt.contains("songs") || prompt.contains("playlist")) &&
            !prompt.contains("instrumental") && !prompt.contains("lofi") && !prompt.contains("youtube")
        ) {
            val cleanQuery = rawPrompt.trim()
                .replace(Regex("^(?:find|suggest|recommend)\\s+(?:me\\s+)?(?:some\\s+)?", RegexOption.IGNORE_CASE), "")
                .trim()
                .ifBlank { "relaxing music" }
            val question = "Would you prefer instrumental music?"
            return CommandResult(
                handled = true,
                speechResponse = question,
                actionType = "MUSIC_CLARIFICATION",
                actionId = ActionRegistry.ACTION_PLAY_MUSIC,
                parameters = mapOf("query" to cleanQuery),
                clarification = PendingClarification.MusicStyle(
                    originalQuery = cleanQuery,
                    suggestedQuery = "instrumental $cleanQuery",
                    question = question
                )
            )
        }

        if ((prompt == "play music" || prompt == "play song" || prompt.startsWith("play ") ||
                prompt.contains("gana bajao") || prompt.contains("gaan bajao") || rawPrompt.contains("গান বাজাও")) &&
            !prompt.contains("play store")
        ) {
            val musicQuery = rawPrompt.trim()
                .replace(Regex("^(?:play\\s+music|play\\s+song|play\\s+the\\s+song|play)\\s*", RegexOption.IGNORE_CASE), "")
                .replace(Regex("(?:gana\\s+bajao|gaan\\s+bajao|গান\\s+বাজাও)$", RegexOption.IGNORE_CASE), "")
                .trim()
            val (success, response) = phoneControlEngine.playMusic(musicQuery)
            return CommandResult(
                handled = true,
                speechResponse = response,
                actionType = "PLAY_MUSIC",
                actionId = ActionRegistry.ACTION_PLAY_MUSIC,
                parameters = mapOf("query" to musicQuery),
                success = success
            )
        }

        // 17. Live Internet Search (detect before Open App / General AI so "search YouTube for Excel tutorials" runs real search!)
        if (isInternetSearchQuery(prompt) && internetSearchEngine != null) {
            val searchResponse = internetSearchEngine.search(rawPrompt)
            val serialized = if (searchResponse.results.isNotEmpty()) {
                InternetSearchEngine.serializeResults(searchResponse.results)
            } else null

            return CommandResult(
                handled = true,
                speechResponse = searchResponse.summary,
                actionType = "WEB_SEARCH",
                actionId = ActionRegistry.ACTION_WEB_SEARCH,
                parameters = mapOf("query" to searchResponse.query, "engine" to searchResponse.engineUsed),
                success = searchResponse.isSuccess,
                searchResultsJson = serialized
            )
        }

        // 17b. Open Website
        val urlMatcher = Pattern.compile(
            "^(?:open|visit|go\\s+to|launch)\\s+(?:website\\s+)?((?:https?://)?[a-z0-9-]+(?:\\.[a-z0-9-]+)+(?:/\\S*)?)$",
            Pattern.CASE_INSENSITIVE
        ).matcher(rawPrompt.trim())
        if (urlMatcher.find()) {
            val targetUrl = urlMatcher.group(1)?.trim() ?: ""
            val (success, response) = phoneControlEngine.openWebsite(targetUrl)
            return CommandResult(
                handled = true,
                speechResponse = response,
                actionType = "OPEN_WEBSITE",
                actionId = ActionRegistry.ACTION_OPEN_WEBSITE,
                parameters = mapOf("url" to targetUrl),
                success = success
            )
        }

        // 17c. Navigate with Maps
        val mapsMatcher = Pattern.compile(
            "^(?:navigate\\s+to|directions\\s+to|take\\s+me\\s+to|route\\s+to|maps\\s+to)\\s+(.+)",
            Pattern.CASE_INSENSITIVE
        ).matcher(rawPrompt.trim())
        if (mapsMatcher.find()) {
            val destination = mapsMatcher.group(1)?.trim() ?: ""
            if (destination.isNotBlank()) {
                val (success, response) = phoneControlEngine.navigateMaps(destination)
                return CommandResult(
                    handled = true,
                    speechResponse = response,
                    actionType = "NAVIGATE_MAPS",
                    actionId = ActionRegistry.ACTION_NAVIGATE_MAPS,
                    parameters = mapOf("destination" to destination),
                    success = success
                )
            }
        }

        // 18. Open App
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
                actionId = ActionRegistry.ACTION_OPEN_APP,
                parameters = mapOf("appName" to appQuery),
                success = success
            )
        }

        // 19. Phone Call (with multiple-contact disambiguation + missing permission honesty)
        if (prompt.startsWith("call ") || prompt.endsWith(" ko call karo") || prompt.endsWith(" ko phone lagao")) {
            val contactQuery = prompt.removePrefix("call ")
                .removeSuffix(" ko call karo")
                .removeSuffix(" ko phone lagao")
                .trim()
            val hasDigits = contactQuery.any { it.isDigit() }
            if (!hasDigits && !phoneControlEngine.hasContactsPermission()) {
                return CommandResult(
                    handled = true,
                    speechResponse = "I need Contacts permission to look up $contactQuery. Please grant Read Contacts in Menu -> Phone Controls or Diagnostics, or say the phone number directly.",
                    actionType = "PERMISSION_REQUIRED",
                    actionId = ActionRegistry.ACTION_FIND_CONTACT,
                    parameters = mapOf("query" to contactQuery),
                    success = false
                )
            }
            val candidates = if (hasDigits) emptyList() else phoneControlEngine.findContactCandidates(contactQuery, limit = 5)
            if (candidates.size > 1) {
                val listing = candidates.mapIndexed { idx, c -> "${idx + 1}. ${c.displayName}" }.joinToString(", ")
                return CommandResult(
                    handled = true,
                    speechResponse = "I found ${candidates.size} matching contacts: $listing. Which one do you mean?",
                    actionType = "CONTACT_DISAMBIGUATION",
                    actionId = ActionRegistry.ACTION_CALL_CONTACT,
                    parameters = mapOf("contact" to contactQuery),
                    clarification = PendingClarification.ContactSelection(
                        actionKind = "CALL",
                        queryName = contactQuery,
                        candidates = candidates
                    )
                )
            }
            val (number, resolvedName) = if (hasDigits) {
                Pair(contactQuery, contactQuery)
            } else if (candidates.size == 1) {
                Pair(candidates[0].phoneNumber, candidates[0].displayName)
            } else {
                Pair(null, contactQuery)
            }
            if (!hasDigits && number.isNullOrBlank()) {
                return CommandResult(
                    handled = true,
                    speechResponse = "I couldn't find a saved contact named \"$contactQuery\". Would you like to spell the name or tell me the number?",
                    actionType = "CONTACT_NOT_FOUND",
                    actionId = ActionRegistry.ACTION_FIND_CONTACT,
                    parameters = mapOf("query" to contactQuery),
                    success = false
                )
            }
            return CommandResult(
                handled = true,
                speechResponse = "Do you want to place a call to $resolvedName? Say yes or confirm.",
                actionType = "PHONE_CALL",
                actionId = ActionRegistry.ACTION_CALL_CONTACT,
                requiresConfirmation = true,
                pendingAction = PendingConfirmationAction.CallContact(
                    contactName = resolvedName,
                    phoneNumber = number
                ),
                parameters = mapOf("contact" to resolvedName)
            )
        }

        // 20. Alarms
        if (prompt.contains("open alarm") || prompt.contains("show alarm") || prompt.contains("alarm dikhao") ||
            prompt.contains("alarm kholo") || prompt.contains("cancel alarm") || prompt.contains("alarm band karo")) {
            val (success, response) = phoneControlEngine.showAlarms()
            return CommandResult(
                handled = true,
                speechResponse = response,
                actionType = "ALARM_SHOW",
                actionId = ActionRegistry.ACTION_SHOW_ALARMS,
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
                    actionId = ActionRegistry.ACTION_SET_ALARM,
                    parameters = mapOf("hour" to hour.toString(), "minute" to minute.toString()),
                    success = success
                )
            }
        }

        // 21. Timers
        if (prompt.contains("timer")) {
            val minMatcher = Pattern.compile("(\\d+)\\s*(?:min|minute)", Pattern.CASE_INSENSITIVE).matcher(prompt)
            val secMatcher = Pattern.compile("(\\d+)\\s*(?:sec|second)", Pattern.CASE_INSENSITIVE).matcher(prompt)

            var seconds = 0
            if (minMatcher.find()) seconds += (minMatcher.group(1)?.toIntOrNull() ?: 0) * 60
            if (secMatcher.find()) seconds += secMatcher.group(1)?.toIntOrNull() ?: 0
            if (seconds == 0) seconds = 300

            val (success, response) = phoneControlEngine.setTimer(seconds)
            return CommandResult(
                handled = true,
                speechResponse = response,
                actionType = "TIMER_SET",
                actionId = ActionRegistry.ACTION_SET_TIMER,
                parameters = mapOf("seconds" to seconds.toString()),
                success = success
            )
        }

        return CommandResult(
            handled = false,
            speechResponse = ""
        )
    }

    internal fun isInternetSearchQuery(lowerPrompt: String): Boolean {
        val prefixes = listOf(
            "search ", "search youtube", "find ", "google ", "look up ",
            "what happened ", "latest ", "today's news", "todays news",
            "what's the weather", "whats the weather", "weather in ", "weather at ", "forecast for "
        )
        if (prefixes.any { lowerPrompt.startsWith(it) }) return true

        val keywords = listOf(
            "latest ai news", "latest news", "news today", "khabar batao", "ajker khobor", "khobor",
            "bangla news", "bengali news", "dhundho", "search youtube for", "on youtube",
            "best laptop under", "weather forecast", "temperature today", "mausam", "abohawa",
            "cricket score", "sports update", "match score",
            "আবহাওয়া", "मौसम", "খবর", "সংবাদ", "समाचार", "खबर"
        )
        return keywords.any { lowerPrompt.contains(it) }
    }
}
