package com.example.data.repository

import com.example.data.local.dao.MemoryDao
import com.example.data.local.entity.MemoryEntity
import kotlinx.coroutines.flow.Flow
import java.util.Locale

class MemoryRepository(private val memoryDao: MemoryDao) {

    companion object {
        const val CATEGORY_PERMANENT = "PERMANENT" // User preferences, long-term goals, communication style
        const val CATEGORY_WORKING = "WORKING" // Current tasks, pending work, deadlines, ongoing plans
        const val CATEGORY_KNOWLEDGE = "KNOWLEDGE" // Personal notes, meeting summaries, decisions, project info
    }

    val allMemories: Flow<List<MemoryEntity>> = memoryDao.getAllMemoriesFlow()

    suspend fun getMemoriesSnapshot(): List<MemoryEntity> = memoryDao.getAllMemories()

    suspend fun searchMemories(query: String): List<MemoryEntity> = memoryDao.searchMemories(query)

    suspend fun getMemoriesByCategory(category: String): List<MemoryEntity> {
        val all = getMemoriesSnapshot()
        val target = category.uppercase(Locale.ROOT)
        return all.filter {
            it.category.uppercase(Locale.ROOT) == target ||
                    // Backward-compat mapping
                    (target == CATEGORY_PERMANENT && (it.category == "PREFERENCE" || it.category == "PROFILE" || it.category == "INSTRUCTION")) ||
                    (target == CATEGORY_WORKING && (it.category == "PROJECT" || it.category == "TASK")) ||
                    (target == CATEGORY_KNOWLEDGE && (it.category == "CONTACT" || it.category == "ORGANIZATION" || it.category == "COMMUNICATION"))
        }
    }

    suspend fun saveMemory(category: String, title: String, content: String, isProtected: Boolean = false): Long {
        val entity = MemoryEntity(
            category = category.uppercase().trim(),
            title = title.trim(),
            content = content.trim(),
            isProtected = isProtected
        )
        return memoryDao.insertMemory(entity)
    }

    suspend fun updateMemory(memory: MemoryEntity) {
        memoryDao.updateMemory(memory)
    }

    suspend fun deleteMemory(memory: MemoryEntity) {
        memoryDao.deleteMemory(memory)
    }

    suspend fun deleteMemoryById(id: Long) {
        memoryDao.deleteMemoryById(id)
    }

    suspend fun clearAll() {
        memoryDao.clearAllMemories()
    }
}
