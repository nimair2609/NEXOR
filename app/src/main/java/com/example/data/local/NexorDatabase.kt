package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.local.dao.CallScriptDao
import com.example.data.local.dao.CallSummaryDao
import com.example.data.local.dao.ChatDao
import com.example.data.local.dao.MemoryDao
import com.example.data.local.dao.NoteDao
import com.example.data.local.dao.NotificationDao
import com.example.data.local.dao.PrivacyAuditDao
import com.example.data.local.dao.ScheduledReminderDao
import com.example.data.local.dao.TaskHistoryDao
import com.example.data.local.dao.VoiceProfileDao
import com.example.data.local.entity.CallScriptEntity
import com.example.data.local.entity.CallSummaryEntity
import com.example.data.local.entity.ChatMessageEntity
import com.example.data.local.entity.MemoryEntity
import com.example.data.local.entity.NoteEntity
import com.example.data.local.entity.NotificationRecordEntity
import com.example.data.local.entity.PrivacyAuditEntity
import com.example.data.local.entity.ScheduledReminderEntity
import com.example.data.local.entity.TaskHistoryEntity
import com.example.data.local.entity.TaskStepAuditEntity
import com.example.data.local.entity.VoiceProfileEntity
import com.example.security.NexorCryptoManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Database(
    entities = [
        MemoryEntity::class,
        NoteEntity::class,
        ChatMessageEntity::class,
        NotificationRecordEntity::class,
        VoiceProfileEntity::class,
        PrivacyAuditEntity::class,
        CallSummaryEntity::class,
        TaskHistoryEntity::class,
        TaskStepAuditEntity::class,
        ScheduledReminderEntity::class,
        CallScriptEntity::class
    ],
    version = 8,
    exportSchema = false
)
abstract class NexorDatabase : RoomDatabase() {
    abstract fun memoryDao(): MemoryDao
    abstract fun noteDao(): NoteDao
    abstract fun chatDao(): ChatDao
    abstract fun notificationDao(): NotificationDao
    abstract fun voiceProfileDao(): VoiceProfileDao
    abstract fun privacyAuditDao(): PrivacyAuditDao
    abstract fun callSummaryDao(): CallSummaryDao
    abstract fun taskHistoryDao(): TaskHistoryDao
    abstract fun scheduledReminderDao(): ScheduledReminderDao
    abstract fun callScriptDao(): CallScriptDao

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

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `chat_messages` ADD COLUMN `searchResultsJson` TEXT DEFAULT NULL")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `privacy_audit_logs` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `eventType` TEXT NOT NULL,
                        `details` TEXT NOT NULL,
                        `timestamp` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `call_summaries` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `callId` TEXT NOT NULL,
                        `callerLabel` TEXT NOT NULL,
                        `callerNumberMasked` TEXT NOT NULL,
                        `callDirection` TEXT NOT NULL,
                        `durationSeconds` INTEGER NOT NULL DEFAULT 0,
                        `aiAssisted` INTEGER NOT NULL DEFAULT 0,
                        `summaryText` TEXT NOT NULL,
                        `notesText` TEXT NOT NULL DEFAULT '',
                        `timestamp` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `task_history` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `planId` TEXT NOT NULL,
                        `requestText` TEXT NOT NULL,
                        `detectedLanguage` TEXT NOT NULL DEFAULT 'AUTO',
                        `executionState` TEXT NOT NULL,
                        `overallSuccess` INTEGER NOT NULL DEFAULT 0,
                        `summaryMessage` TEXT NOT NULL,
                        `stepCount` INTEGER NOT NULL DEFAULT 0,
                        `createdAtMs` INTEGER NOT NULL,
                        `completedAtMs` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `task_step_audit` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `planId` TEXT NOT NULL,
                        `stepId` TEXT NOT NULL,
                        `capabilityId` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `verificationStatus` TEXT NOT NULL,
                        `message` TEXT NOT NULL,
                        `evidence` TEXT NOT NULL DEFAULT '',
                        `attempts` INTEGER NOT NULL DEFAULT 1,
                        `durationMs` INTEGER NOT NULL DEFAULT 0,
                        `timestampMs` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `call_summaries` ADD COLUMN `callTransport` TEXT NOT NULL DEFAULT 'SIM'")
                db.execSQL("ALTER TABLE `call_summaries` ADD COLUMN `reasonForCalling` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `call_summaries` ADD COLUMN `discussionPoints` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `call_summaries` ADD COLUMN `callerRequests` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `call_summaries` ADD COLUMN `datesAndDeadlines` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `call_summaries` ADD COLUMN `commitmentsMade` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `call_summaries` ADD COLUMN `followUpActions` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `call_summaries` ADD COLUMN `urgency` TEXT NOT NULL DEFAULT 'MEDIUM'")
                db.execSQL("ALTER TABLE `call_summaries` ADD COLUMN `recordingConsentStatus` TEXT NOT NULL DEFAULT 'NOT_ASKED'")
                db.execSQL("ALTER TABLE `call_summaries` ADD COLUMN `encryptedTranscript` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `call_summaries` ADD COLUMN `bossDecision` TEXT NOT NULL DEFAULT 'UNSET'")
                db.execSQL("ALTER TABLE `call_summaries` ADD COLUMN `linkedCallLogId` TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `scheduled_reminders` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `title` TEXT NOT NULL,
                        `kind` TEXT NOT NULL DEFAULT 'REMINDER',
                        `triggerAtMillis` INTEGER NOT NULL,
                        `repeatDaysCsv` TEXT NOT NULL DEFAULT '',
                        `isEnabled` INTEGER NOT NULL DEFAULT 1,
                        `isSnoozed` INTEGER NOT NULL DEFAULT 0,
                        `isFired` INTEGER NOT NULL DEFAULT 0,
                        `timezoneId` TEXT NOT NULL DEFAULT 'UTC',
                        `requestCode` INTEGER NOT NULL DEFAULT 0,
                        `createdAtMs` INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `call_scripts` (
                        `profileId` TEXT NOT NULL PRIMARY KEY,
                        `profileDisplayName` TEXT NOT NULL,
                        `companyName` TEXT NOT NULL,
                        `language` TEXT NOT NULL DEFAULT 'AUTO',
                        `greetingScript` TEXT NOT NULL,
                        `introScript` TEXT NOT NULL,
                        `callerIdScript` TEXT NOT NULL,
                        `purposeScript` TEXT NOT NULL,
                        `generalQuestionsScript` TEXT NOT NULL,
                        `emergencyScript` TEXT NOT NULL,
                        `holdScript` TEXT NOT NULL,
                        `transferScript` TEXT NOT NULL,
                        `unavailableScript` TEXT NOT NULL,
                        `closingScript` TEXT NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL DEFAULT 0,
                        `isCustomized` INTEGER NOT NULL DEFAULT 0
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
                .addMigrations(
                    MIGRATION_1_2,
                    MIGRATION_2_3,
                    MIGRATION_3_4,
                    MIGRATION_4_5,
                    MIGRATION_5_6,
                    MIGRATION_6_7,
                    MIGRATION_7_8
                )
                .addCallback(object : Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        super.onCreate(db)
                        val crypto = NexorCryptoManager()
                        CoroutineScope(Dispatchers.IO).launch {
                            val database = getDatabase(context)
                            database.memoryDao().insertMemory(
                                MemoryEntity(
                                    category = "PROJECT",
                                    title = "Project VYBE",
                                    content = crypto.encrypt("VYBE is an exclusive high-performance NR Group digital platform initiative."),
                                    isProtected = true
                                )
                            )
                            database.memoryDao().insertMemory(
                                MemoryEntity(
                                    category = "ORGANIZATION",
                                    title = "NR Group",
                                    content = crypto.encrypt("NR Group is the parent enterprise and creator of NEXOR personal assistant."),
                                    isProtected = true
                                )
                            )
                            database.memoryDao().insertMemory(
                                MemoryEntity(
                                    category = "COMMUNICATION",
                                    title = "Language Preferences",
                                    content = crypto.encrypt("Preferred languages: English, Hindi, and Hinglish. Natural conversational tone."),
                                    isProtected = false
                                )
                            )
                            database.memoryDao().insertMemory(
                                MemoryEntity(
                                    category = "CONTACT",
                                    title = "JCS Group",
                                    content = crypto.encrypt("Primary WhatsApp collaborative group for executive updates."),
                                    isProtected = false
                                )
                            )
                            database.noteDao().insertNote(
                                NoteEntity(
                                    title = "Welcome to NEXOR",
                                    content = crypto.encrypt("NEXOR can search the live web, remember notes, calculate math, launch apps, and converse offline or with custom AI."),
                                    tag = "WELCOME",
                                    isPinned = true
                                )
                            )
                            database.privacyAuditDao().insertAuditLog(
                                PrivacyAuditEntity(
                                    eventType = "ENCRYPTION_INIT",
                                    details = "Initialized local AES-256-GCM database protection (Keystore=${crypto.isHardwareKeystoreAvailable})."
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
