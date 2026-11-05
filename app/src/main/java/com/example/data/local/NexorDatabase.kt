package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.local.dao.ChatDao
import com.example.data.local.dao.MemoryDao
import com.example.data.local.dao.NotificationDao
import com.example.data.local.dao.VoiceProfileDao
import com.example.data.local.entity.ChatMessageEntity
import com.example.data.local.entity.MemoryEntity
import com.example.data.local.entity.NotificationRecordEntity
import com.example.data.local.entity.VoiceProfileEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Database(
    entities = [
        MemoryEntity::class,
        ChatMessageEntity::class,
        NotificationRecordEntity::class,
        VoiceProfileEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class NexorDatabase : RoomDatabase() {
    abstract fun memoryDao(): MemoryDao
    abstract fun chatDao(): ChatDao
    abstract fun notificationDao(): NotificationDao
    abstract fun voiceProfileDao(): VoiceProfileDao

    companion object {
        @Volatile
        private var INSTANCE: NexorDatabase? = null

        fun getDatabase(context: Context): NexorDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    NexorDatabase::class.java,
                    "nexor_secure_local.db"
                )
                .addCallback(object : Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        super.onCreate(db)
                        // Seed initial standard memories for NR Group / NEXOR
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
                                    content = "NR Group is the parent enterprise and creator of NEXOR personal assistant.",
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
                        }
                    }
                })
                .fallbackToDestructiveMigration()
                .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
