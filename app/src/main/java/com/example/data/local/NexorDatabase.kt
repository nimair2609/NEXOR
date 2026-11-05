package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.local.dao.ChatDao
import com.example.data.local.dao.MemoryDao
import com.example.data.local.dao.NoteDao
import com.example.data.local.dao.NotificationDao
import com.example.data.local.dao.VoiceProfileDao
import com.example.data.local.entity.ChatMessageEntity
import com.example.data.local.entity.MemoryEntity
import com.example.data.local.entity.NoteEntity
import com.example.data.local.entity.NotificationRecordEntity
import com.example.data.local.entity.VoiceProfileEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Database(
    entities = [
        MemoryEntity::class,
        NoteEntity::class,
        ChatMessageEntity::class,
        NotificationRecordEntity::class,
        VoiceProfileEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class NexorDatabase : RoomDatabase() {
    abstract fun memoryDao(): MemoryDao
    abstract fun noteDao(): NoteDao
    abstract fun chatDao(): ChatDao
    abstract fun notificationDao(): NotificationDao
    abstract fun voiceProfileDao(): VoiceProfileDao

    companion object {
        @Volatile
        private var INSTANCE: NexorDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `personal_notes` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `title` TEXT NOT NULL,
                        `content` TEXT NOT NULL,
                        `tag` TEXT NOT NULL,
                        `timestamp` INTEGER NOT NULL,
                        `isPinned` INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
            }
        }

        fun getDatabase(context: Context): NexorDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    NexorDatabase::class.java,
                    "nexor_secure_local.db"
                )
                .addMigrations(MIGRATION_1_2)
                .addCallback(object : Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        super.onCreate(db)
                        // Seed initial standard memories for NR Group / NEXORA
                        CoroutineScope(Dispatchers.IO).launch {
                            val database = getDatabase(context)
                            database.memoryDao().insertMemory(
                                MemoryEntity(
                                    category = "PROJECT",
                                    title = "Project VYBE",
                                    content = "VYBE is an exclusive high-performance NR Group digital platform initiative.",
                                    isProtected = true
                                )
                            )
                            database.memoryDao().insertMemory(
                                MemoryEntity(
                                    category = "ORGANIZATION",
                                    title = "NR Group",
                                    content = "NR Group is the parent enterprise and creator of NEXORA personal assistant.",
                                    isProtected = true
                                )
                            )
                            database.memoryDao().insertMemory(
                                MemoryEntity(
                                    category = "COMMUNICATION",
                                    title = "Language Preferences",
                                    content = "Preferred languages: English, Hindi, and Hinglish. Natural conversational tone.",
                                    isProtected = false
                                )
                            )
                            database.memoryDao().insertMemory(
                                MemoryEntity(
                                    category = "CONTACT",
                                    title = "JCS Group",
                                    content = "Primary WhatsApp collaborative group for executive updates.",
                                    isProtected = false
                                )
                            )
                            database.noteDao().insertNote(
                                NoteEntity(
                                    title = "Welcome to NEXORA",
                                    content = "NEXORA can remember notes, calculate math, launch apps, and converse offline or with custom AI.",
                                    tag = "WELCOME",
                                    isPinned = true
                                )
                            )
                        }
                    }
                })
                .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
