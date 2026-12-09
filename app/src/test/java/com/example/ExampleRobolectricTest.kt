package com.example

import android.Manifest
import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.NexorDatabase
import com.example.data.model.AssistantVisualState
import com.example.data.repository.MemoryRepository
import com.example.data.repository.NexorSettings
import com.example.data.repository.NoteRepository
import com.example.engine.ai.LiteRtLmEngine
import com.example.engine.ai.LocalIntentFallbackEngine
import com.example.engine.ai.MultiProviderAiEngine
import com.example.engine.control.PhoneControlEngine
import com.example.engine.control.WhatsAppController
import com.example.engine.control.action.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    private lateinit var context: Context
    private lateinit var database: NexorDatabase
    private lateinit var phoneControlEngine: PhoneControlEngine
    private lateinit var whatsAppController: WhatsAppController
    private lateinit var noteRepository: NoteRepository
    private lateinit var memoryRepository: MemoryRepository
    private lateinit var localIntentEngine: LocalIntentFallbackEngine
    private lateinit var actionRegistry: ActionRegistry

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, NexorDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        phoneControlEngine = PhoneControlEngine(context)
        val notificationRepository = com.example.data.repository.NotificationRepository(database.notificationDao())
        whatsAppController = WhatsAppController(context, notificationRepository)
        noteRepository = NoteRepository(database.noteDao())
        memoryRepository = MemoryRepository(database.memoryDao())
        localIntentEngine = LocalIntentFallbackEngine(phoneControlEngine, whatsAppController, noteRepository)
        val actionEngines = ActionEngines(
            context = context,
            phoneControl = phoneControlEngine,
            whatsApp = whatsAppController,
            noteRepository = noteRepository,
            memoryRepository = memoryRepository
        )
        actionRegistry = ActionRegistry(actionEngines)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `inspect LiteRtLm EngineConfig API`() {
        println("=== EngineConfig constructors ===")
        com.google.ai.edge.litertlm.EngineConfig::class.java.constructors.forEach { println(it) }
        println("=== EngineConfig methods ===")
        com.google.ai.edge.litertlm.EngineConfig::class.java.declaredMethods.forEach { println(it) }
        println("=== Engine constructors ===")
        com.google.ai.edge.litertlm.Engine::class.java.constructors.forEach { println(it) }
        println("=== Engine methods ===")
        com.google.ai.edge.litertlm.Engine::class.java.declaredMethods.forEach { println(it) }
    }

    @Test
    fun `read string from context`() {
        val appName = context.getString(R.string.app_name)
        assertEquals("NEXOR", appName)
    }

    @Test
    fun `verify LiteRtLmEngine creates private models directory and starts uninitialized`() {
        val engine = LiteRtLmEngine(context)
        val modelsDir = engine.getModelsDirectory()
        assertTrue("Models directory must exist", modelsDir.exists())
        assertTrue("Models path must be a directory", modelsDir.isDirectory)
        assertEquals(LiteRtLmEngine.State.UNINITIALIZED, engine.currentState)
        engine.close()
    }

    @Test
    fun `verify LiteRtLmEngine validation fails on non-existent or tiny files`() {
        val engine = LiteRtLmEngine(context)
        
        // 1. Non-existent file
        val missingFile = File(engine.getModelsDirectory(), "non_existent.litertlm")
        val missingResult = engine.validateModelFile(missingFile)
        assertTrue("Non-existent model must fail validation", missingResult.isFailure)

        // 2. File too small (< 10 MB)
        val tinyFile = File(engine.getModelsDirectory(), "tiny_test.litertlm")
        tinyFile.writeBytes(ByteArray(1024)) // 1 KB
        try {
            val tinyResult = engine.validateModelFile(tinyFile)
            assertTrue("Tiny model (< 10 MB) must fail validation", tinyResult.isFailure)
        } finally {
            tinyFile.delete()
            engine.close()
        }
    }

    @Test
    fun `verify phone controls for flashlight and volume`() {
        val (onSuccess, onMsg) = phoneControlEngine.controlFlashlight(true)
        assertNotNull(onMsg)

        val (offSuccess, offMsg) = phoneControlEngine.controlFlashlight(false)
        assertNotNull(offMsg)

        val muteMsg = phoneControlEngine.setVolumeMute(true)
        assertTrue(muteMsg.contains("muted", ignoreCase = true) || muteMsg.contains("Volume", ignoreCase = true))

        val unmuteMsg = phoneControlEngine.setVolumeMute(false)
        assertTrue(unmuteMsg.contains("unmuted", ignoreCase = true) || unmuteMsg.contains("Volume", ignoreCase = true))

        val airplaneInfo = phoneControlEngine.getAirplaneModeInfo()
        assertTrue(airplaneInfo.contains("Airplane mode", ignoreCase = true))
    }

    @Test
    fun `verify Hindi and Hinglish voice intent handling`() = runBlocking {
        // Flashlight Hindi
        val torchOnResult = localIntentEngine.processIntent("torch chalu karo", emptyList())
        assertTrue(torchOnResult.handled)
        assertEquals("DEVICE_CONTROL", torchOnResult.actionType)

        val torchOffResult = localIntentEngine.processIntent("torch band karo", emptyList())
        assertTrue(torchOffResult.handled)
        assertEquals("DEVICE_CONTROL", torchOffResult.actionType)

        // Volume Hindi
        val volUpResult = localIntentEngine.processIntent("aawaz badhao", emptyList())
        assertTrue(volUpResult.handled)
        assertEquals("DEVICE_CONTROL", volUpResult.actionType)

        val volMuteResult = localIntentEngine.processIntent("aawaz band karo", emptyList())
        assertTrue(volMuteResult.handled)
        assertEquals("DEVICE_CONTROL", volMuteResult.actionType)

        // Battery query in Hindi
        val batteryResult = localIntentEngine.processIntent("battery kitni hai", emptyList())
        assertTrue(batteryResult.handled)

        // Time query in Hindi
        val timeResult = localIntentEngine.processIntent("kya time ho raha hai", emptyList())
        assertTrue(timeResult.handled)

        // Identity in Hindi
        val identityResult = localIntentEngine.processIntent("tum kaun ho", emptyList())
        assertTrue(identityResult.handled)
        assertTrue(identityResult.speechResponse.contains("NEXOR"))

        // Offline math
        val mathResult = localIntentEngine.processIntent("calculate 15 * 6", emptyList())
        assertTrue(mathResult.handled)
        assertTrue(mathResult.speechResponse.contains("90"))
    }

    @Test
    fun `verify security confirmation gating on sensitive actions`() = runBlocking {
        Shadows.shadowOf(context.applicationContext as Application)
            .grantPermissions(Manifest.permission.READ_CONTACTS)

        // WhatsApp message must require confirmation before sending
        val waResult = localIntentEngine.processIntent("JCS Group ko message bhejo ki All systems normal", emptyList())
        assertTrue(waResult.handled)
        assertTrue("Sensitive messaging must require explicit user confirmation", waResult.requiresConfirmation)
        assertEquals("WHATSAPP_SEND", waResult.actionType)
        assertNotNull(waResult.pendingAction)

        // Phone call to a digit number must require confirmation before placing even without matching saved contacts
        val callResult = localIntentEngine.processIntent("call 9876543210", emptyList())
        assertTrue(callResult.handled)
        assertTrue("Placing calls must require explicit user confirmation", callResult.requiresConfirmation)
        assertEquals("PHONE_CALL", callResult.actionType)
        assertNotNull(callResult.pendingAction)

        // SMS dispatch must require explicit confirmation
        val smsResult = localIntentEngine.processIntent("send SMS to 9876543210 saying Meeting at 4pm", emptyList())
        assertTrue(smsResult.handled)
        assertTrue("SMS dispatch must require explicit user confirmation", smsResult.requiresConfirmation)
        assertEquals("SMS_SEND", smsResult.actionType)
        assertNotNull(smsResult.pendingAction)
    }

    @Test
    fun `verify multi-step compound commands execution`() = runBlocking {
        // Multi-action command joined by "and"
        val multiResult = localIntentEngine.processIntent("torch chalu karo and aawaz badhao", emptyList())
        assertTrue("Multi-step command must be handled", multiResult.handled)
        assertEquals("MULTI_STEP_ACTION", multiResult.actionType)
        assertTrue("Response must confirm flashlight action", multiResult.speechResponse.contains("Flashlight", ignoreCase = true))
        assertTrue("Response must confirm volume action", multiResult.speechResponse.contains("Volume", ignoreCase = true))

        // Device info & Time query
        val infoResult = localIntentEngine.processIntent("tell me my device information", emptyList())
        assertTrue(infoResult.handled)
        assertEquals("DEVICE_INFO", infoResult.actionType)
        assertTrue(infoResult.speechResponse.contains("Android", ignoreCase = true))

        // Settings navigation
        val wifiResult = localIntentEngine.processIntent("open wifi settings", emptyList())
        assertTrue(wifiResult.handled)
        assertEquals("DEVICE_SETTINGS", wifiResult.actionType)

        val btResult = localIntentEngine.processIntent("open bluetooth settings", emptyList())
        assertTrue(btResult.handled)
        assertEquals("DEVICE_SETTINGS", btResult.actionType)
    }

    @Test
    fun `verify conversation memory preference toggle`() = runBlocking {
        val prefs = com.example.data.repository.NexorPreferencesRepository(context)
        prefs.updateConversationMemoryEnabled(false)
        val updated = prefs.settingsFlow.first()
        assertFalse("Conversation memory should be disabled when toggled off", updated.conversationMemoryEnabled)

        prefs.updateConversationMemoryEnabled(true)
        val restored = prefs.settingsFlow.first()
        assertTrue("Conversation memory should be enabled when toggled on", restored.conversationMemoryEnabled)
    }

    @Test
    fun `verify OFFLINE_GEMMA provider never performs cloud calls`() = runBlocking {
        val liteRtEngine = LiteRtLmEngine(context)
        val multiProvider = MultiProviderAiEngine(liteRtEngine)
        val settings = NexorSettings(
            aiProvider = "OFFLINE_GEMMA",
            offlineModelName = "gemma3-1b-it-int4.litertlm"
        )

        // When offline model is uninitialized, it must safely fall back to local smart engine without network failure
        val response = multiProvider.generateResponse(
            userPrompt = "What is the capital of France?",
            conversationHistory = emptyList(),
            personalMemories = emptyList(),
            settings = settings
        )

        assertNotNull(response)
        assertTrue("Response must indicate local fallback or answer without crashing", response.isNotBlank())
        assertFalse("Must not invoke Gemini or OpenAI cloud routes", response.contains("OpenAI API key missing"))

        liteRtEngine.close()
    }

    @Test
    fun `verify ActionRegistry registers default actions with correct risk levels`() {
        val actions = actionRegistry.getAllActions()
        assertTrue("ActionRegistry must register default actions", actions.isNotEmpty())

        val callAction = actionRegistry.getAction(ActionRegistry.ACTION_CALL_CONTACT)
        assertNotNull("Call action must be registered", callAction)
        assertEquals(ActionRiskLevel.HIGH, callAction?.riskLevel)
        assertTrue(callAction!!.requiresInternalAuthorization)

        val smsAction = actionRegistry.getAction(ActionRegistry.ACTION_SEND_SMS)
        assertNotNull("SMS action must be registered", smsAction)
        assertEquals(ActionRiskLevel.HIGH, smsAction?.riskLevel)
        assertTrue(smsAction!!.requiresInternalAuthorization)

        val whatsAppAction = actionRegistry.getAction(ActionRegistry.ACTION_SEND_WHATSAPP)
        assertNotNull("WhatsApp action must be registered", whatsAppAction)
        assertEquals(ActionRiskLevel.MEDIUM, whatsAppAction?.riskLevel)
        assertTrue(whatsAppAction!!.requiresInternalAuthorization)

        val batteryAction = actionRegistry.getAction(ActionRegistry.ACTION_GET_BATTERY)
        assertNotNull("Battery action must be registered", batteryAction)
        assertEquals(ActionRiskLevel.LOW, batteryAction?.riskLevel)
        assertFalse(batteryAction!!.requiresInternalAuthorization)
    }

    @Test
    fun `verify ActionRegistry parameter tampering invalidates approval`() = runBlocking {
        val requestResult = actionRegistry.createActionRequest(
            actionId = ActionRegistry.ACTION_CALL_CONTACT,
            parameters = mapOf("contact" to "John Doe"),
            actionTitle = "Phone Call",
            targetRecipient = "John Doe",
            actionContent = "Initiate call to John Doe",
            consequences = "Will dial phone number"
        )
        assertTrue("Request creation must succeed", requestResult.isSuccess)
        val request = requestResult.getOrThrow()
        assertEquals(ActionState.PENDING_APPROVAL, request.state)

        // Approve action
        val approved = actionRegistry.approveAction(request.requestId)
        assertTrue("Approval should succeed", approved)
        assertEquals(ActionState.APPROVED, actionRegistry.currentActionRequest.value?.state)

        // Simulate user or attacker editing parameter (tampering)
        val updated = actionRegistry.updateActionDraft(request.requestId, mapOf("contact" to "Jane Smith"))
        assertNotNull(updated)
        // Must invalidate prior approval and revert to PENDING_APPROVAL
        assertEquals("Tampered parameters must reset approval to PENDING_APPROVAL", ActionState.PENDING_APPROVAL, updated?.state)
        assertEquals(ActionState.PENDING_APPROVAL, actionRegistry.currentActionRequest.value?.state)
    }

    @Test
    fun `verify ActionRegistry duplicate execution prevention and rejection`() = runBlocking {
        val requestResult = actionRegistry.createActionRequest(
            actionId = ActionRegistry.ACTION_OPEN_SETTINGS,
            parameters = mapOf("screen" to "wifi"),
            actionTitle = "Open Settings",
            targetRecipient = "Android Settings",
            actionContent = "Open WiFi settings",
            consequences = "Navigates to WiFi settings"
        )
        val request = requestResult.getOrThrow()
        val rejectResult = actionRegistry.rejectAction(request.requestId)
        assertFalse("Rejected action must not be successful", rejectResult.success)
        assertEquals(VerificationStatus.VERIFIED_FAILED, rejectResult.verificationStatus)
        assertEquals(null, actionRegistry.currentActionRequest.value)

        // Attempting to execute when no pending action exists must fail safely
        val execResult = actionRegistry.executeAction(request.requestId)
        assertFalse(execResult.success)
        assertEquals("NO_REQUEST", execResult.failureReason)
    }

    @Test
    fun `verify ActionRegistry execute low risk action succeeds and logs audit`() = runBlocking {
        val requestResult = actionRegistry.createActionRequest(
            actionId = ActionRegistry.ACTION_GET_BATTERY,
            parameters = emptyMap(),
            actionTitle = "Battery Status",
            targetRecipient = "BatteryManager",
            actionContent = "Query battery level",
            consequences = "Read-only system query"
        )
        val request = requestResult.getOrThrow()
        // Low risk actions are auto-approved
        assertEquals(ActionState.APPROVED, request.state)

        val execResult = actionRegistry.executeAction(request.requestId)
        assertTrue("Execution must succeed", execResult.success)
        assertEquals(VerificationStatus.VERIFIED_SUCCESS, execResult.verificationStatus)

        // Audit log must record this execution
        val logs = actionRegistry.auditLogs.value
        assertTrue("Audit logs must capture executed action", logs.any { it.actionId == ActionRegistry.ACTION_GET_BATTERY })
    }

    @Test
    fun `verify AssistantVisualState transitions and WAITING window state`() {
        val states = listOf(
            AssistantVisualState.IDLE,
            AssistantVisualState.LISTENING,
            AssistantVisualState.PROCESSING,
            AssistantVisualState.SPEAKING,
            AssistantVisualState.WAITING,
            AssistantVisualState.ERROR
        )
        assertEquals(6, states.size)
        // Verify WAITING state is distinct from IDLE and LISTENING
        assertTrue(AssistantVisualState.WAITING != AssistantVisualState.IDLE)
        assertTrue(AssistantVisualState.WAITING != AssistantVisualState.LISTENING)
    }
}


