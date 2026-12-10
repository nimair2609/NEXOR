package com.example.data.repository

import com.example.data.local.dao.MemoryDao
import com.example.data.local.entity.MemoryEntity
import com.example.security.NexorCryptoManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.Locale

class MemoryRepository(
    private val memoryDao: MemoryDao,
    private val cryptoManager: NexorCryptoManager = NexorCryptoManager()
) {

    companion object {
        const val CATEGORY_PERMANENT = "PERMANENT" // User preferences, long-term preferences, communication style
        const val CATEGORY_GOALS = "GOALS" // User-approved goals, habits, learning milestones
        const val CATEGORY_WORKING = "WORKING" // Current tasks, pending work, deadlines, ongoing plans
        const val CATEGORY_KNOWLEDGE = "KNOWLEDGE" // Personal notes, meeting summaries, decisions, project info
    }

    private fun MemoryEntity.decrypted(): MemoryEntity {
        return copy(content = cryptoManager.decrypt(content))
    }

    val allMemories: Flow<List<MemoryEntity>> = memoryDao.getAllMemoriesFlow().map { list ->
        list.map { it.decrypted() }
    }

    suspend fun getMemoriesSnapshot(): List<MemoryEntity> =
        memoryDao.getAllMemories().map { it.decrypted() }

    suspend fun searchMemories(query: String): List<MemoryEntity> {
        val lower = query.trim().lowercase(Locale.ROOT)
        if (lower.isBlank()) return getMemoriesSnapshot()
        return getMemoriesSnapshot().filter {
            it.title.lowercase(Locale.ROOT).contains(lower) ||
                it.content.lowercase(Locale.ROOT).contains(lower) ||
                it.category.lowercase(Locale.ROOT).contains(lower)
        }
    }

    suspend fun getMemoriesByCategory(category: String): List<MemoryEntity> {
        val all = getMemoriesSnapshot()
        val target = category.uppercase(Locale.ROOT)
        return all.filter {
            it.category.uppercase(Locale.ROOT) == target ||
                (target == CATEGORY_PERMANENT && (it.category == "PREFERENCE" || it.category == "PROFILE" || it.category == "INSTRUCTION")) ||
                (target == CATEGORY_GOALS && (it.category == "GOAL" || it.category == "HABIT" || it.category == "MENTOR")) ||
                (target == CATEGORY_WORKING && (it.category == "PROJECT" || it.category == "TASK")) ||
                (target == CATEGORY_KNOWLEDGE && (it.category == "CONTACT" || it.category == "ORGANIZATION" || it.category == "COMMUNICATION"))
        }
    }

    suspend fun saveMemory(category: String, title: String, content: String, isProtected: Boolean = false): Long {
        val entity = MemoryEntity(
            category = category.uppercase().trim(),
            title = title.trim(),
            content = cryptoManager.encrypt(content.trim()),
            isProtected = isProtected
        )
        return memoryDao.insertMemory(entity)
    }

    suspend fun updateMemory(memory: MemoryEntity) {
        memoryDao.updateMemory(memory.copy(content = cryptoManager.encrypt(memory.content)))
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
