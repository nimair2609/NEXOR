package com.example.data.repository

import com.example.data.local.dao.NoteDao
import com.example.data.local.entity.NoteEntity
import kotlinx.coroutines.flow.Flow

class NoteRepository(private val noteDao: NoteDao) {
    val allNotes: Flow<List<NoteEntity>> = noteDao.getAllNotesFlow()

    suspend fun getNotesSnapshot(): List<NoteEntity> = noteDao.getAllNotes()

    suspend fun searchNotes(query: String): List<NoteEntity> = noteDao.searchNotes(query)

    suspend fun saveNote(title: String, content: String, tag: String = "GENERAL", isPinned: Boolean = false): Long {
        val entity = NoteEntity(
            title = title.trim(),
            content = content.trim(),
            tag = tag.uppercase().trim(),
            isPinned = isPinned
        )
        return noteDao.insertNote(entity)
    }

    suspend fun updateNote(note: NoteEntity) {
        noteDao.updateNote(note)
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
