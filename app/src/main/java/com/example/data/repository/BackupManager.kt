package com.example.data.repository

import com.example.data.local.entity.MemoryEntity
import com.example.data.local.entity.NoteEntity
import org.json.JSONArray
import org.json.JSONObject

data class BackupResult(
    val success: Boolean,
    val memoriesRestored: Int = 0,
    val notesRestored: Int = 0,
    val message: String
)

class BackupManager(
    private val memoryRepository: MemoryRepository,
    private val noteRepository: NoteRepository
) {

    suspend fun generateBackupJson(): String {
        val memories = memoryRepository.getMemoriesSnapshot()
        val notes = noteRepository.getNotesSnapshot()

        val root = JSONObject().apply {
            put("app", "NEXORA")
            put("version", 2)
            put("exportTimestamp", System.currentTimeMillis())

            val memArray = JSONArray()
            memories.forEach { mem ->
                memArray.put(JSONObject().apply {
                    put("category", mem.category)
                    put("title", mem.title)
                    put("content", mem.content)
                    put("isProtected", mem.isProtected)
                    put("timestamp", mem.timestamp)
                })
            }
            put("memories", memArray)

            val noteArray = JSONArray()
            notes.forEach { n ->
                noteArray.put(JSONObject().apply {
                    put("title", n.title)
                    put("content", n.content)
                    put("tag", n.tag)
                    put("timestamp", n.timestamp)
                    put("isPinned", n.isPinned)
                })
            }
            put("notes", noteArray)
        }

        return root.toString(2)
    }

    suspend fun restoreFromJson(jsonString: String): BackupResult {
        return try {
            val root = JSONObject(jsonString)
            if (!root.has("app") || (!root.optString("app").equals("NEXORA", true) && !root.optString("app").equals("NEXOR", true))) {
                return BackupResult(false, message = "Invalid backup format: Not a NEXORA backup file.")
            }

            var memCount = 0
            val memArray = root.optJSONArray("memories")
            if (memArray != null) {
                for (i in 0 until memArray.length()) {
                    val obj = memArray.getJSONObject(i)
                    val cat = obj.optString("category", "GENERAL")
                    val title = obj.optString("title", "Untitled")
                    val content = obj.optString("content", "")
                    if (title.isNotBlank() && content.isNotBlank()) {
                        memoryRepository.saveMemory(cat, title, content)
                        memCount++
                    }
                }
            }

            var noteCount = 0
            val noteArray = root.optJSONArray("notes")
            if (noteArray != null) {
                for (i in 0 until noteArray.length()) {
                    val obj = noteArray.getJSONObject(i)
                    val title = obj.optString("title", "Untitled Note")
                    val content = obj.optString("content", "")
                    val tag = obj.optString("tag", "GENERAL")
                    val isPinned = obj.optBoolean("isPinned", false)
                    if (title.isNotBlank() && content.isNotBlank()) {
                        noteRepository.saveNote(title, content, tag, isPinned)
                        noteCount++
                    }
                }
            }

            BackupResult(
                success = true,
                memoriesRestored = memCount,
                notesRestored = noteCount,
                message = "Restored $memCount memories and $noteCount notes successfully."
            )
        } catch (e: Exception) {
            BackupResult(false, message = "Failed to parse backup: ${e.message}")
        }
    }
}
