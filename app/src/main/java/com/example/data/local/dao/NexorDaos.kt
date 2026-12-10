package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.local.entity.CallSummaryEntity
import com.example.data.local.entity.ChatMessageEntity
import com.example.data.local.entity.MemoryEntity
import com.example.data.local.entity.NoteEntity
import com.example.data.local.entity.NotificationRecordEntity
import com.example.data.local.entity.PrivacyAuditEntity
import com.example.data.local.entity.VoiceProfileEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface MemoryDao {
    @Query("SELECT * FROM personal_memories ORDER BY timestamp DESC")
    fun getAllMemoriesFlow(): Flow<List<MemoryEntity>>

    @Query("SELECT * FROM personal_memories ORDER BY timestamp DESC")
    suspend fun getAllMemories(): List<MemoryEntity>

    @Query("SELECT * FROM personal_memories WHERE category = :category ORDER BY timestamp DESC")
    fun getMemoriesByCategory(category: String): Flow<List<MemoryEntity>>

    @Query("SELECT * FROM personal_memories WHERE title LIKE '%' || :query || '%' OR content LIKE '%' || :query || '%'")
    suspend fun searchMemories(query: String): List<MemoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMemory(memory: MemoryEntity): Long

    @Update
    suspend fun updateMemory(memory: MemoryEntity)

    @Delete
    suspend fun deleteMemory(memory: MemoryEntity)

    @Query("DELETE FROM personal_memories WHERE id = :id")
    suspend fun deleteMemoryById(id: Long)

    @Query("DELETE FROM personal_memories")
    suspend fun clearAllMemories()
}

@Dao
interface NoteDao {
    @Query("SELECT * FROM personal_notes ORDER BY isPinned DESC, timestamp DESC")
    fun getAllNotesFlow(): Flow<List<NoteEntity>>

    @Query("SELECT * FROM personal_notes ORDER BY isPinned DESC, timestamp DESC")
    suspend fun getAllNotes(): List<NoteEntity>

    @Query("SELECT * FROM personal_notes WHERE title LIKE '%' || :query || '%' OR content LIKE '%' || :query || '%'")
    suspend fun searchNotes(query: String): List<NoteEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNote(note: NoteEntity): Long

    @Update
    suspend fun updateNote(note: NoteEntity)

    @Delete
    suspend fun deleteNote(note: NoteEntity)

    @Query("DELETE FROM personal_notes WHERE id = :id")
    suspend fun deleteNoteById(id: Long)

    @Query("DELETE FROM personal_notes")
    suspend fun clearAllNotes()
}

@Dao
interface ChatDao {
    @Query("SELECT * FROM chat_messages ORDER BY timestamp DESC LIMIT :limit")
    fun getRecentMessagesFlow(limit: Int = 100): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_messages ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getRecentMessages(limit: Int = 10): List<ChatMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: ChatMessageEntity): Long

    @Query("DELETE FROM chat_messages")
    suspend fun clearHistory()
}

@Dao
interface NotificationDao {
    @Query("SELECT * FROM notifications_cache ORDER BY postTime DESC LIMIT 100")
    fun getAllNotificationsFlow(): Flow<List<NotificationRecordEntity>>

    @Query("SELECT * FROM notifications_cache ORDER BY postTime DESC LIMIT :limit")
    suspend fun getRecentNotifications(limit: Int = 10): List<NotificationRecordEntity>

    @Query("SELECT * FROM notifications_cache WHERE isWhatsApp = 1 ORDER BY postTime DESC")
    fun getWhatsAppNotificationsFlow(): Flow<List<NotificationRecordEntity>>

    @Query("SELECT * FROM notifications_cache WHERE isWhatsApp = 1 AND isReadAloud = 0 ORDER BY postTime DESC")
    suspend fun getUnreadWhatsAppNotifications(): List<NotificationRecordEntity>

    @Query("SELECT COUNT(*) FROM notifications_cache WHERE isWhatsApp = 1 AND isReadAloud = 0")
    suspend fun getUnreadWhatsAppCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNotification(notification: NotificationRecordEntity): Long

    @Query("UPDATE notifications_cache SET isReadAloud = 1 WHERE isWhatsApp = 1")
    suspend fun markWhatsAppRead()

    @Query("UPDATE notifications_cache SET isReadAloud = 1 WHERE isWhatsApp = 1 AND LOWER(senderOrTitle) LIKE '%' || LOWER(:senderQuery) || '%'")
    suspend fun markWhatsAppSenderRead(senderQuery: String)

    @Query("DELETE FROM notifications_cache WHERE postTime < :cutoff")
    suspend fun cleanOldNotifications(cutoff: Long)

    @Query("DELETE FROM notifications_cache")
    suspend fun clearAllNotifications()
}

@Dao
interface VoiceProfileDao {
    @Query("SELECT * FROM voice_profile WHERE profileId = 1 LIMIT 1")
    fun getProfileFlow(): Flow<VoiceProfileEntity?>

    @Query("SELECT * FROM voice_profile WHERE profileId = 1 LIMIT 1")
    suspend fun getProfile(): VoiceProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveProfile(profile: VoiceProfileEntity)

    @Query("DELETE FROM voice_profile")
    suspend fun deleteProfile()
}

@Dao
interface PrivacyAuditDao {
    @Query("SELECT * FROM privacy_audit_logs ORDER BY timestamp DESC LIMIT 50")
    fun getAuditLogsFlow(): Flow<List<PrivacyAuditEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAuditLog(log: PrivacyAuditEntity): Long

    @Query("DELETE FROM privacy_audit_logs")
    suspend fun clearAuditLogs()
}

@Dao
interface CallSummaryDao {
    @Query("SELECT * FROM call_summaries ORDER BY timestamp DESC")
    fun getAllSummariesFlow(): Flow<List<CallSummaryEntity>>

    @Query("SELECT * FROM call_summaries ORDER BY timestamp DESC")
    suspend fun getAllSummaries(): List<CallSummaryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSummary(summary: CallSummaryEntity): Long

    @Query("DELETE FROM call_summaries WHERE id = :id")
    suspend fun deleteSummaryById(id: Long)

    @Query("DELETE FROM call_summaries")
    suspend fun clearAllSummaries()
}

