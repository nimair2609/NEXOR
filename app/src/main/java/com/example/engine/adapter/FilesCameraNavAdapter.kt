package com.example.engine.adapter

import android.content.Context
import android.content.Intent
import android.provider.MediaStore
import com.example.data.repository.MemoryRepository
import com.example.data.repository.NexorPreferencesRepository
import com.example.data.repository.NoteRepository
import com.example.engine.control.PhoneControlEngine
import com.example.engine.search.InternetSearchEngine
import com.example.engine.task.AdapterExecutionOutput
import com.example.engine.task.ExecutionAdapter
import com.example.engine.task.TaskExecutionContext
import com.example.engine.task.TaskVerificationStatus
import com.example.engine.task.VerificationOutcome

class FilesCameraNavAdapter(
    private val context: Context,
    private val phoneControl: PhoneControlEngine,
    private val noteRepository: NoteRepository,
    private val memoryRepository: MemoryRepository,
    private val internetSearchEngine: InternetSearchEngine? = null,
    private val preferencesRepository: NexorPreferencesRepository? = null
) : ExecutionAdapter {

    override val adapterName: String = "FilesCameraNavAdapter"

    override suspend fun execute(
        capabilityId: String,
        params: Map<String, String>,
        context: TaskExecutionContext
    ): AdapterExecutionOutput {
        return when (capabilityId) {
            "browser.open_website" -> {
                val url = params["url"].orEmpty().trim()
                val (ok, msg) = phoneControl.openWebsite(url)
                AdapterExecutionOutput(dispatched = ok, isManualHandoff = ok, message = msg)
            }

            "browser.web_search" -> {
                val query = params["query"].orEmpty().trim()
                val engine = internetSearchEngine ?: return AdapterExecutionOutput(
                    dispatched = false,
                    message = "Live search engine unavailable."
                )
                if (query.isBlank()) {
                    return AdapterExecutionOutput(dispatched = false, message = "Search query cannot be blank.")
                }
                val res = engine.search(query)
                val serialized = InternetSearchEngine.serializeResults(res.results)
                AdapterExecutionOutput(
                    dispatched = res.isSuccess,
                    message = res.summary,
                    outputData = mapOf(
                        "query" to query,
                        "searchResultsJson" to serialized,
                        "topUrl" to (res.results.firstOrNull()?.url ?: "")
                    ),
                    alreadyVerifiedStatus = if (res.isSuccess) TaskVerificationStatus.VERIFIED_SUCCESS else TaskVerificationStatus.VERIFIED_FAILED
                )
            }

            "navigation.maps" -> {
                val dest = (params["destination"] ?: params["query"]).orEmpty().trim()
                val (ok, msg) = phoneControl.navigateMaps(dest)
                AdapterExecutionOutput(dispatched = ok, isManualHandoff = ok, message = msg)
            }

            "camera.open" -> {
                val mode = params["mode"]?.uppercase().orEmpty()
                val action = if (mode == "VIDEO") MediaStore.ACTION_VIDEO_CAPTURE else MediaStore.ACTION_IMAGE_CAPTURE
                return try {
                    val camIntent = Intent(action).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                    if (camIntent.resolveActivity(this.context.packageManager) != null) {
                        this.context.startActivity(camIntent)
                        AdapterExecutionOutput(
                            dispatched = true,
                            isManualHandoff = true,
                            message = "Opened Camera app, Boss."
                        )
                    } else {
                        val (ok, msg) = phoneControl.openApp("camera")
                        AdapterExecutionOutput(dispatched = ok, isManualHandoff = ok, message = msg)
                    }
                } catch (e: Exception) {
                    AdapterExecutionOutput(
                        dispatched = false,
                        message = "Could not open Camera: ${e.localizedMessage ?: "error"}"
                    )
                }
            }

            "files.open_picker_info" -> {
                try {
                    val docsIntent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = params["mimeType"] ?: "*/*"
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    if (docsIntent.resolveActivity(this.context.packageManager) != null) {
                        this.context.startActivity(docsIntent)
                        AdapterExecutionOutput(
                            dispatched = true,
                            isManualHandoff = true,
                            message = "Opened Android's file picker so you can select a document safely, Boss."
                        )
                    } else {
                        AdapterExecutionOutput(
                            dispatched = false,
                            message = "No system document picker activity available on this device."
                        )
                    }
                } catch (_: Exception) {
                    AdapterExecutionOutput(
                        dispatched = false,
                        message = "Files access uses Android's document picker from the app UI, Boss."
                    )
                }
            }

            "memory.save_note" -> {
                val content = params["content"].orEmpty().trim()
                val title = (params["title"]?.takeIf { it.isNotBlank() } ?: content.take(30)).trim()
                val tag = (params["tag"] ?: "VOICE_NOTE").uppercase()
                if (content.isBlank()) {
                    return AdapterExecutionOutput(dispatched = false, message = "Note content cannot be empty.")
                }
                val id = noteRepository.saveNote(title = title, content = content, tag = tag)
                AdapterExecutionOutput(
                    dispatched = true,
                    message = "Got it, Boss! I saved that note: \"$content\".",
                    outputData = mapOf("noteId" to id.toString(), "title" to title)
                )
            }

            "memory.read_notes" -> {
                val notes = noteRepository.getNotesSnapshot()
                val msg = if (notes.isEmpty()) {
                    "You don't have any saved notes yet, Boss."
                } else {
                    "Here are your latest notes, Boss: ${notes.take(3).joinToString("; ") { it.content }}"
                }
                AdapterExecutionOutput(
                    dispatched = true,
                    message = msg,
                    outputData = mapOf("count" to notes.size.toString()),
                    alreadyVerifiedStatus = TaskVerificationStatus.VERIFIED_SUCCESS
                )
            }

            "memory.create_task" -> {
                val title = params["title"].orEmpty().trim()
                val deadline = params["deadline"].orEmpty().trim()
                val priority = (params["priority"] ?: "MEDIUM").uppercase()
                if (title.isBlank()) {
                    return AdapterExecutionOutput(dispatched = false, message = "Task title required.")
                }
                val id = noteRepository.saveTask(title = title, deadline = deadline, priority = priority)
                AdapterExecutionOutput(
                    dispatched = true,
                    message = "Done, Boss! Added task \"$title\" to your planner.",
                    outputData = mapOf("taskId" to id.toString(), "title" to title)
                )
            }

            "memory.query_tasks" -> {
                val pending = noteRepository.getPendingTasksSnapshot()
                val msg = if (pending.isEmpty()) {
                    "You have no pending tasks right now, Boss."
                } else {
                    val top = pending.take(3).joinToString("; ") { it.title }
                    "You have ${pending.size} pending task${if (pending.size > 1) "s" else ""}, Boss: $top."
                }
                AdapterExecutionOutput(
                    dispatched = true,
                    message = msg,
                    outputData = mapOf("pendingCount" to pending.size.toString()),
                    alreadyVerifiedStatus = TaskVerificationStatus.VERIFIED_SUCCESS
                )
            }

            "memory.complete_task" -> {
                val query = params["title"].orEmpty().trim()
                val pending = noteRepository.getPendingTasksSnapshot()
                val match = if (query.isNotBlank()) {
                    pending.firstOrNull { it.title.contains(query, ignoreCase = true) } ?: pending.firstOrNull()
                } else pending.firstOrNull()
                if (match == null) {
                    return AdapterExecutionOutput(dispatched = false, message = "No pending task found matching \"$query\".")
                }
                noteRepository.toggleTaskCompletion(match)
                AdapterExecutionOutput(
                    dispatched = true,
                    message = "Marked \"${match.title}\" completed, Boss!",
                    outputData = mapOf("title" to match.title)
                )
            }

            "memory.save_memory" -> {
                val cat = (params["category"] ?: MemoryRepository.CATEGORY_PERMANENT).uppercase()
                val title = (params["title"] ?: "Preference").trim()
                val content = params["content"].orEmpty().trim()
                if (content.isBlank()) {
                    return AdapterExecutionOutput(dispatched = false, message = "Memory content required.")
                }
                val id = memoryRepository.saveMemory(cat, title, content)
                AdapterExecutionOutput(
                    dispatched = true,
                    message = "Saved to encrypted local memory, Boss: \"$content\".",
                    outputData = mapOf("memoryId" to id.toString())
                )
            }

            "memory.manage_setting" -> executeManageSetting(params)

            else -> AdapterExecutionOutput(
                dispatched = false,
                message = "Unsupported files/nav/memory capability: $capabilityId"
            )
        }
    }

    override suspend fun verify(
        capabilityId: String,
        params: Map<String, String>,
        output: AdapterExecutionOutput,
        context: TaskExecutionContext
    ): VerificationOutcome {
        if (!output.dispatched) {
            return VerificationOutcome(
                status = TaskVerificationStatus.VERIFIED_FAILED,
                evidence = output.message
            )
        }
        return when (capabilityId) {
            "memory.save_note", "memory.create_task" -> {
                val title = output.outputData["title"].orEmpty()
                val exists = noteRepository.getNotesSnapshot().any { it.title.contains(title, ignoreCase = true) }
                VerificationOutcome(
                    status = if (exists) TaskVerificationStatus.VERIFIED_SUCCESS else TaskVerificationStatus.UNVERIFIED,
                    evidence = "Verified encrypted NoteRepository readback (found=$exists)."
                )
            }

            "memory.save_memory" -> {
                val id = output.outputData["memoryId"]?.toLongOrNull()
                val exists = id != null && memoryRepository.getMemoriesSnapshot().any { it.id == id }
                VerificationOutcome(
                    status = if (exists) TaskVerificationStatus.VERIFIED_SUCCESS else TaskVerificationStatus.UNVERIFIED,
                    evidence = "Verified encrypted MemoryRepository readback (found=$exists)."
                )
            }

            "browser.open_website", "navigation.maps", "camera.open", "files.open_picker_info" -> VerificationOutcome(
                status = TaskVerificationStatus.LAUNCHED_MANUAL_HANDOFF,
                evidence = output.message
            )

            else -> VerificationOutcome(
                status = output.alreadyVerifiedStatus ?: TaskVerificationStatus.VERIFIED_SUCCESS,
                evidence = output.message
            )
        }
    }

    private suspend fun executeManageSetting(params: Map<String, String>): AdapterExecutionOutput {
        val repo = preferencesRepository ?: return AdapterExecutionOutput(
            dispatched = false,
            message = "Preferences repository unavailable."
        )
        val pref = (params["preference"] ?: params["setting"]).orEmpty().uppercase().trim()
        val rawVal = (params["value"] ?: "ON").uppercase().trim()
        val enabled = rawVal in setOf("ON", "TRUE", "ENABLE", "ENABLED", "YES", "1")
        return when (pref) {
            "WAKE_WORD", "HEY_NR" -> {
                repo.updateWakeWordEnabled(enabled)
                AdapterExecutionOutput(true, "Wake word listener ${if (enabled) "enabled" else "disabled"}, Boss.")
            }
            "SPOKEN_RESPONSE", "VOICE_RESPONSE", "SPEECH" -> {
                repo.updateSpokenResponseEnabled(enabled)
                AdapterExecutionOutput(true, "Spoken voice replies ${if (enabled) "enabled" else "muted"}, Boss.")
            }
            "WHATSAPP_READ", "WHATSAPP_NOTIFICATIONS" -> {
                repo.updateReadWhatsAppNotifications(enabled)
                AdapterExecutionOutput(true, "WhatsApp notification reading ${if (enabled) "enabled" else "disabled"}, Boss.")
            }
            "CONTINUOUS_CONVERSATION" -> {
                repo.updateContinuousConversationEnabled(enabled)
                AdapterExecutionOutput(true, "Continuous conversation mode ${if (enabled) "enabled" else "disabled"}, Boss.")
            }
            "ASK_BEFORE_MAKING_CALLS" -> {
                repo.updateApprovalPolicyPreferences(askBeforeMakingCalls = enabled)
                AdapterExecutionOutput(true, "Ask before making calls ${if (enabled) "enabled" else "disabled"}, Boss.")
            }
            "ASK_BEFORE_ANSWERING_CALLS" -> {
                repo.updateApprovalPolicyPreferences(askBeforeAnsweringCalls = enabled)
                AdapterExecutionOutput(true, "Ask before answering calls ${if (enabled) "enabled" else "disabled"}, Boss.")
            }
            else -> AdapterExecutionOutput(false, "Unsupported NEXOR setting \"$pref\".")
        }
    }
}
