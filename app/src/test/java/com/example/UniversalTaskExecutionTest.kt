package com.example

import android.content.Context
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import com.example.engine.ai.IntentPlannerEngine
import com.example.engine.ai.PlannerDecision
import com.example.engine.task.AdapterExecutionOutput
import com.example.engine.task.ApprovalEngine
import com.example.engine.task.ApprovalRequirement
import com.example.engine.task.CapabilityAvailability
import com.example.engine.task.CapabilityCategory
import com.example.engine.task.CapabilityDescriptor
import com.example.engine.task.CapabilityRegistry
import com.example.engine.task.ExecutionAdapter
import com.example.engine.task.PendingStepApproval
import com.example.engine.task.StepCondition
import com.example.engine.task.TaskApprovalPolicy
import com.example.engine.task.TaskExecutionContext
import com.example.engine.task.TaskExecutionState
import com.example.engine.task.TaskExecutor
import com.example.engine.task.TaskPlan
import com.example.engine.task.TaskRiskLevel
import com.example.engine.task.TaskStep
import com.example.engine.task.TaskVerificationStatus
import com.example.engine.task.VerificationMode
import com.example.engine.task.VerificationOutcome
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UniversalTaskExecutionTest {

    private lateinit var context: Context
    private lateinit var registry: CapabilityRegistry
    private lateinit var approvalEngine: ApprovalEngine

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        registry = CapabilityRegistry()
        approvalEngine = ApprovalEngine(TaskApprovalPolicy.DEFAULT)
    }

    @Test
    fun `intentPlanner detects English, Hindi, Hinglish, and builds linked contact-to-call DAG`() {
        val planner = IntentPlannerEngine(registry)

        assertEquals("en-IN", planner.detectLanguage("Turn on flashlight and check battery"))
        assertEquals("HINGLISH", planner.detectLanguage("Rahul ka number dhundo aur call karo"))
        assertEquals("hi-IN", planner.detectLanguage("राहुल को कॉल करो"))

        val linkedDecision = planner.planOffline("Rahul ka number dhundo aur call karo")
        assertTrue(linkedDecision is PlannerDecision.PlanReady)
        val plan = (linkedDecision as PlannerDecision.PlanReady).plan
        assertEquals(2, plan.steps.size)
        assertEquals("contacts.find", plan.steps[0].capabilityId)
        assertEquals("telecom.place_call", plan.steps[1].capabilityId)
        assertEquals(listOf("step_find_contact"), plan.steps[1].dependsOn)
        assertEquals("\${step_find_contact.phoneNumber}", plan.steps[1].inputParams["phoneNumber"])

        val compoundDecision = planner.planOffline("Check battery and open camera")
        assertTrue(compoundDecision is PlannerDecision.PlanReady)
        val compoundPlan = (compoundDecision as PlannerDecision.PlanReady).plan
        assertEquals(2, compoundPlan.steps.size)
        assertEquals("system.status", compoundPlan.steps[0].capabilityId)
        assertEquals("camera.open", compoundPlan.steps[1].capabilityId)
    }

    @Test
    fun `approvalEngine enforces immutable silent message lock, blocks OTP accessibility, and rejects tampered parameters`() {
        // Attempting to disable message confirmation via copy/enforced must keep askBeforeSendingMessages = true
        val permissiveAttempt = TaskApprovalPolicy(
            askBeforeAnsweringCalls = false,
            askBeforeSendingMessages = false,
            askBeforeMakingCalls = false,
            allowAccessibilityUiActions = true
        ).enforced()
        assertTrue("Messaging must never run silently without confirmation", permissiveAttempt.askBeforeSendingMessages)
        approvalEngine.updatePolicy(permissiveAttempt)

        val stubAdapter = object : ExecutionAdapter {
            override val adapterName = "Stub"
            override suspend fun execute(capabilityId: String, params: Map<String, String>, context: TaskExecutionContext) =
                AdapterExecutionOutput(true, "ok")
            override suspend fun verify(capabilityId: String, params: Map<String, String>, output: AdapterExecutionOutput, context: TaskExecutionContext) =
                VerificationOutcome(TaskVerificationStatus.VERIFIED_SUCCESS, "ok")
        }

        val whatsappDesc = CapabilityDescriptor(
            id = "messaging.send_whatsapp",
            category = CapabilityCategory.MESSAGING,
            description = "Send WhatsApp message",
            riskLevel = TaskRiskLevel.HIGH,
            isExternallyVisibleSideEffect = true,
            adapter = stubAdapter
        )
        val msgEval = approvalEngine.evaluateStep(
            TaskStep(capabilityId = "messaging.send_whatsapp", title = "Send WhatsApp", isExternallyVisibleSideEffect = true),
            whatsappDesc,
            mapOf("recipient" to "Rahul", "message" to "Hello")
        )
        assertTrue(msgEval is ApprovalRequirement.RequiresConfirmation)

        // Accessibility blocked near OTP/PIN/Payment targets
        val accessDesc = CapabilityDescriptor(
            id = "accessibility.ui_tap",
            category = CapabilityCategory.ACCESSIBILITY,
            description = "Tap UI control",
            riskLevel = TaskRiskLevel.MEDIUM,
            adapter = stubAdapter
        )
        val otpEval = approvalEngine.evaluateStep(
            TaskStep(capabilityId = "accessibility.ui_tap", title = "Enter UPI PIN and confirm payment"),
            accessDesc,
            mapOf("target" to "UPI PIN")
        )
        assertTrue(otpEval is ApprovalRequirement.BlockedBySecurityPolicy)

        // Parameter freeze tamper rejection
        val pending = approvalEngine.registerPendingApproval(
            PendingStepApproval(
                planId = "p1",
                stepId = "s1",
                capabilityId = "messaging.send_whatsapp",
                title = "Send WhatsApp",
                riskLevel = TaskRiskLevel.HIGH,
                targetLabel = "Rahul",
                contentPreview = "Hi",
                consequences = "Confirm",
                frozenParams = mapOf("recipient" to "Rahul", "message" to "Hi")
            )
        )
        assertFalse(
            "Tampered parameters must fail freeze verification",
            approvalEngine.consumeApproval(pending.approvalId, mapOf("recipient" to "Unknown", "message" to "Hi"))
        )
    }

    @Test
    fun `taskExecutor chains step outputs, enforces single-attempt on external side effects, and pauses for approval`() = runBlocking {
        var callInvocationCount = 0
        val adapter = object : ExecutionAdapter {
            override val adapterName = "TestAdapter"
            override suspend fun execute(
                capabilityId: String,
                params: Map<String, String>,
                context: TaskExecutionContext
            ): AdapterExecutionOutput {
                return when (capabilityId) {
                    "contacts.find" -> AdapterExecutionOutput(
                        dispatched = true,
                        message = "Found Priya",
                        outputData = mapOf("displayName" to "Priya", "phoneNumber" to "+919876543210")
                    )
                    "telecom.place_call" -> {
                        callInvocationCount++
                        AdapterExecutionOutput(
                            dispatched = true,
                            message = "Dialed ${params["phoneNumber"]}",
                            isManualHandoff = true
                        )
                    }
                    else -> AdapterExecutionOutput(false, "Unknown")
                }
            }

            override suspend fun verify(
                capabilityId: String,
                params: Map<String, String>,
                output: AdapterExecutionOutput,
                context: TaskExecutionContext
            ): VerificationOutcome {
                return if (output.isManualHandoff) {
                    VerificationOutcome(TaskVerificationStatus.LAUNCHED_MANUAL_HANDOFF, "Telecom handed off")
                } else {
                    VerificationOutcome(TaskVerificationStatus.VERIFIED_SUCCESS, "Verified in Contacts")
                }
            }
        }

        registry.registerAll(
            listOf(
                CapabilityDescriptor(
                    id = "contacts.find",
                    category = CapabilityCategory.CONTACTS,
                    description = "Find contact",
                    minSdk = Build.VERSION_CODES.N,
                    riskLevel = TaskRiskLevel.LOW,
                    verificationMode = VerificationMode.OS_STATE_QUERY,
                    adapter = adapter,
                    deviceAvailabilityProbe = { CapabilityAvailability.AVAILABLE }
                ),
                CapabilityDescriptor(
                    id = "telecom.place_call",
                    category = CapabilityCategory.TELECOM,
                    description = "Place call",
                    minSdk = Build.VERSION_CODES.N,
                    riskLevel = TaskRiskLevel.HIGH,
                    isExternallyVisibleSideEffect = true,
                    verificationMode = VerificationMode.INTENT_HANDOFF_ONLY,
                    adapter = adapter,
                    deviceAvailabilityProbe = { CapabilityAvailability.AVAILABLE }
                )
            )
        )

        val executor = TaskExecutor(context, registry, approvalEngine)
        val plan = TaskPlan(
            originalRequest = "Find Priya's number and call her",
            steps = listOf(
                TaskStep(
                    stepId = "step_find",
                    capabilityId = "contacts.find",
                    title = "Find Priya",
                    inputParams = mapOf("query" to "Priya")
                ),
                TaskStep(
                    stepId = "step_call",
                    capabilityId = "telecom.place_call",
                    title = "Call Priya",
                    inputParams = mapOf(
                        "contact" to "\${step_find.displayName}",
                        "phoneNumber" to "\${step_find.phoneNumber}"
                    ),
                    dependsOn = listOf("step_find"),
                    condition = StepCondition("step_find", "phoneNumber", requireNonBlank = true),
                    maxRetries = 3, // Executor must clamp externally visible actions to 1 attempt
                    isExternallyVisibleSideEffect = true
                )
            )
        )

        val paused = executor.executePlan(plan)
        assertEquals(TaskExecutionState.AWAITING_APPROVAL, paused.executionState)
        assertNotNull(paused.pendingApproval)
        assertEquals("+919876543210", paused.pendingApproval?.frozenParams?.get("phoneNumber"))
        assertEquals(0, callInvocationCount)

        val resumed = executor.resolvePendingApproval(approved = true)
        assertNotNull(resumed)
        assertEquals(TaskExecutionState.COMPLETED, resumed!!.executionState)
        assertEquals(1, callInvocationCount)
        assertEquals(TaskVerificationStatus.VERIFIED_SUCCESS, resumed.stepResults[0].status)
        assertEquals(TaskVerificationStatus.LAUNCHED_MANUAL_HANDOFF, resumed.stepResults[1].status)
    }

    @Test
    fun `intentPlanner validates LLM NEXOR_PLAN JSON against CapabilityRegistry allowlist`() {
        val dummyAdapter = object : ExecutionAdapter {
            override val adapterName = "Dummy"
            override suspend fun execute(capabilityId: String, params: Map<String, String>, context: TaskExecutionContext) =
                AdapterExecutionOutput(true, "ok")
            override suspend fun verify(capabilityId: String, params: Map<String, String>, output: AdapterExecutionOutput, context: TaskExecutionContext) =
                VerificationOutcome(TaskVerificationStatus.VERIFIED_SUCCESS, "ok")
        }
        registry.register(
            CapabilityDescriptor(
                id = "system.flashlight",
                category = CapabilityCategory.SYSTEM,
                description = "Torch",
                riskLevel = TaskRiskLevel.LOW,
                adapter = dummyAdapter
            )
        )
        val planner = IntentPlannerEngine(registry)
        val llmReply = """
            Turning on your flashlight now, Boss.
            <<NEXOR_PLAN:{"summary":"Torch on","steps":[
                {"id":"s1","capability":"system.flashlight","title":"Torch ON","args":{"state":"ON"}},
                {"id":"s2","capability":"unknown.evil_action","title":"Ignored","args":{}}
            ]}>>
        """.trimIndent()

        val parsed = planner.parseStructuredPlan(llmReply, "turn on torch")
        assertEquals("Turning on your flashlight now, Boss.", parsed.spokenText)
        assertNotNull(parsed.plan)
        assertEquals(1, parsed.plan!!.steps.size)
        assertEquals("system.flashlight", parsed.plan!!.steps.first().capabilityId)
    }
}
