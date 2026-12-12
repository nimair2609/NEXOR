package com.example

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.NexorDatabase
import com.example.engine.task.StepResult
import com.example.engine.task.TaskExecutionState
import com.example.engine.task.TaskHistoryRepository
import com.example.engine.task.TaskPlan
import com.example.engine.task.TaskResult
import com.example.engine.task.TaskStep
import com.example.engine.task.TaskVerificationStatus
import com.example.security.NexorCryptoManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NexorDatabaseV5MigrationTest {

    private lateinit var context: Context
    private lateinit var cryptoManager: NexorCryptoManager

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        cryptoManager = NexorCryptoManager()
    }

    @Test
    fun `room migration v4 to v5 preserves existing data and stores encrypted TaskHistoryRepository audits`() = runBlocking {
        val dbName = "nexor_v4_v5_test_${System.currentTimeMillis()}.db"
        val factory = FrameworkSQLiteOpenHelperFactory()
        val config = androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(4) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL("CREATE TABLE IF NOT EXISTS `personal_memories` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `category` TEXT NOT NULL, `title` TEXT NOT NULL, `content` TEXT NOT NULL, `isProtected` INTEGER NOT NULL, `timestamp` INTEGER NOT NULL)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `personal_notes` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `content` TEXT NOT NULL, `tag` TEXT NOT NULL, `timestamp` INTEGER NOT NULL, `isPinned` INTEGER NOT NULL)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `chat_messages` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `sender` TEXT NOT NULL, `message` TEXT NOT NULL, `timestamp` INTEGER NOT NULL, `isVoice` INTEGER NOT NULL, `intentAction` TEXT, `searchResultsJson` TEXT)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `notifications_cache` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `packageName` TEXT NOT NULL, `appName` TEXT NOT NULL, `senderOrTitle` TEXT NOT NULL, `messageContent` TEXT NOT NULL, `postTime` INTEGER NOT NULL, `isWhatsApp` INTEGER NOT NULL, `isReadAloud` INTEGER NOT NULL)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `voice_profile` (`profileId` INTEGER NOT NULL PRIMARY KEY, `ownerName` TEXT NOT NULL, `sampleCount` INTEGER NOT NULL, `pitchBaselineHz` REAL NOT NULL, `spectralCentroidBaseline` REAL NOT NULL, `energyVarianceBaseline` REAL NOT NULL, `confirmationPhrase` TEXT NOT NULL, `isEnrolled` INTEGER NOT NULL, `pinFallbackHash` TEXT, `enrolledTimestamp` INTEGER NOT NULL)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `privacy_audit_logs` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `eventType` TEXT NOT NULL, `details` TEXT NOT NULL, `timestamp` INTEGER NOT NULL)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `call_summaries` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `callId` TEXT NOT NULL, `callerLabel` TEXT NOT NULL, `callerNumberMasked` TEXT NOT NULL, `callDirection` TEXT NOT NULL, `durationSeconds` INTEGER NOT NULL, `aiAssisted` INTEGER NOT NULL, `summaryText` TEXT NOT NULL, `notesText` TEXT NOT NULL, `timestamp` INTEGER NOT NULL)")
                    db.execSQL("INSERT INTO `call_summaries` (`callId`, `callerLabel`, `callerNumberMasked`, `callDirection`, `durationSeconds`, `aiAssisted`, `summaryText`, `notesText`, `timestamp`) VALUES ('c1', 'V4 Caller', '****1234', 'INCOMING', 40, 0, 'Preserved summary', 'Notes', 9000)")
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()

        val v4Helper = factory.create(config)
        v4Helper.writableDatabase.close()
        v4Helper.close()

        val migratedDb = Room.databaseBuilder(context, NexorDatabase::class.java, dbName)
            .addMigrations(
                NexorDatabase.MIGRATION_1_2,
                NexorDatabase.MIGRATION_2_3,
                NexorDatabase.MIGRATION_3_4,
                NexorDatabase.MIGRATION_4_5,
                NexorDatabase.MIGRATION_5_6,
                NexorDatabase.MIGRATION_6_7,
                NexorDatabase.MIGRATION_7_8
            )
            .allowMainThreadQueries()
            .build()

        try {
            val preservedSummaries = migratedDb.callSummaryDao().getAllSummaries()
            assertEquals(1, preservedSummaries.size)
            assertEquals("V4 Caller", preservedSummaries.first().callerLabel)

            val historyRepo = TaskHistoryRepository(migratedDb.taskHistoryDao(), cryptoManager)
            val plan = TaskPlan(
                planId = "plan_v5_1",
                originalRequest = "Rahul ka number dhundo aur call karo",
                detectedLanguage = "HINGLISH",
                summary = "Find Rahul and place call",
                steps = listOf(TaskStep(stepId = "s1", capabilityId = "contacts.find", title = "Find Rahul"))
            )
            val result = TaskResult(
                planId = "plan_v5_1",
                originalRequest = plan.originalRequest,
                executionState = TaskExecutionState.COMPLETED,
                overallSuccess = true,
                summaryMessage = "Verified Rahul (+919811112222) and launched dialer.",
                stepResults = listOf(
                    StepResult(
                        stepId = "s1",
                        capabilityId = "contacts.find",
                        title = "Find Rahul",
                        status = TaskVerificationStatus.VERIFIED_SUCCESS,
                        message = "Found Rahul in Contacts.",
                        evidence = "ContactsContract match id=7"
                    )
                )
            )
            historyRepo.recordTaskResult(plan, result)

            val rawTaskRow = migratedDb.taskHistoryDao().getRecentTasks(5).first()
            assertTrue(rawTaskRow.requestText.startsWith(NexorCryptoManager.CIPHER_PREFIX))
            assertTrue(rawTaskRow.summaryMessage.startsWith(NexorCryptoManager.CIPHER_PREFIX))

            val decryptedTasks = historyRepo.getRecentTasksSnapshot(5)
            assertEquals("Rahul ka number dhundo aur call karo", decryptedTasks.first().requestSummary)
            assertEquals("HINGLISH", decryptedTasks.first().detectedLanguage)

            val audits = historyRepo.getStepAuditsForPlan("plan_v5_1")
            assertEquals(1, audits.size)
            assertEquals("VERIFIED_SUCCESS", audits.first().verificationStatus)
            assertEquals("Found Rahul in Contacts.", audits.first().message)

            historyRepo.clearAll()
            assertTrue(historyRepo.getRecentTasksSnapshot().isEmpty())
        } finally {
            migratedDb.close()
            context.deleteDatabase(dbName)
        }
    }
}
