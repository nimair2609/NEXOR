package com.example.data.repository

import com.example.data.local.dao.NoteDao
import com.example.data.local.entity.NoteEntity
import com.example.security.NexorCryptoManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.Locale

class NoteRepository(
    private val noteDao: NoteDao,
    private val cryptoManager: NexorCryptoManager = NexorCryptoManager()
) {
    private fun NoteEntity.decrypted(): NoteEntity =
        copy(content = cryptoManager.decrypt(content))

    val allNotes: Flow<List<NoteEntity>> = noteDao.getAllNotesFlow().map { list ->
        list.map { it.decrypted() }
    }

    suspend fun getNotesSnapshot(): List<NoteEntity> =
        noteDao.getAllNotes().map { it.decrypted() }

    suspend fun searchNotes(query: String): List<NoteEntity> {
        val lower = query.trim().lowercase(Locale.ROOT)
        if (lower.isBlank()) return getNotesSnapshot()
        return getNotesSnapshot().filter {
            it.title.lowercase(Locale.ROOT).contains(lower) ||
                it.content.lowercase(Locale.ROOT).contains(lower) ||
                it.tag.lowercase(Locale.ROOT).contains(lower)
        }
    }

    suspend fun saveNote(title: String, content: String, tag: String = "GENERAL", isPinned: Boolean = false): Long {
        val entity = NoteEntity(
            title = title.trim(),
            content = cryptoManager.encrypt(content.trim()),
            tag = tag.uppercase().trim(),
            isPinned = isPinned
        )
        return noteDao.insertNote(entity)
    }

    suspend fun updateNote(note: NoteEntity) {
        noteDao.updateNote(note.copy(content = cryptoManager.encrypt(note.content)))
    }

    suspend fun deleteNote(note: NoteEntity) {
        noteDao.deleteNote(note)
    }

    suspend fun deleteNoteById(id: Long) {
        noteDao.deleteNoteById(id)
    }

    suspend fun saveTask(title: String, deadline: String = "", priority: String = "MEDIUM"): Long {
        return saveNote(
            title = title,
            content = if (deadline.isNotBlank()) "Deadline: $deadline" else "No deadline set",
            tag = "TASK_${priority.uppercase()}",
            isPinned = priority.uppercase() == "HIGH"
        )
    }

    suspend fun toggleTaskCompletion(note: NoteEntity) {
        val newTag = if (note.tag == "TASK_DONE") "TASK_MEDIUM" else "TASK_DONE"
        updateNote(note.copy(tag = newTag))
    }

    suspend fun getPendingTasksSnapshot(): List<NoteEntity> {
        return getNotesSnapshot().filter { it.tag.startsWith("TASK_") && it.tag != "TASK_DONE" }
    }

    suspend fun clearAll() {
        noteDao.clearAllNotes()
    }
}
