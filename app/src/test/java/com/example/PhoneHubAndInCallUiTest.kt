package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.data.repository.NexorSettings
import com.example.data.repository.PhoneContact
import com.example.data.repository.PhoneRecentCall
import com.example.data.repository.SimSlotOption
import com.example.engine.call.CallAiState
import com.example.engine.call.CallAiUiState
import com.example.engine.call.CellularAudioFeasibilityEvaluator
import com.example.telecom.ManagedCallUiModel
import com.example.telecom.NexorCallState
import com.example.telecom.TelecomUiState
import com.example.ui.call.InCallScreen
import com.example.ui.call.NexorPhoneTheme
import com.example.ui.call.NexorQuickCallCardContent
import com.example.ui.call.PhoneHubScreen
import com.example.ui.call.QuickCallCandidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PhoneHubAndInCallUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun `phoneHubScreen navigates all 5 tabs and dials with selected Dual-SIM slot`() {
        var placedNumber: String? = null
        var placedSimLabel: String? = null
        var selectedSimIdx = 0

        val sampleContacts = listOf(
            PhoneContact(
                contactId = 1L,
                lookupKey = "k1",
                displayName = "Priya Sharma",
                phoneNumber = "+919876543210",
                isStarred = true
            ),
            PhoneContact(
                contactId = 2L,
                lookupKey = "k2",
                displayName = "Rahul Mehta",
                phoneNumber = "+919876533333",
                isStarred = false
            )
        )
        val simSlots = listOf(
            SimSlotOption(0, "SIM 1", "Airtel"),
            SimSlotOption(1, "SIM 2", "Jio")
        )

        composeTestRule.setContent {
            NexorPhoneTheme {
                PhoneHubScreen(
                    initialNumber = "",
                    initialTabIndex = 3,
                    isDefaultDialer = true,
                    settings = NexorSettings(),
                    contacts = sampleContacts,
                    favourites = sampleContacts.filter { it.isStarred },
                    recents = listOf(
                        PhoneRecentCall(
                            id = 10L,
                            name = "Rahul Mehta",
                            number = "+919876533333",
                            callType = android.provider.CallLog.Calls.MISSED_TYPE,
                            dateMs = System.currentTimeMillis(),
                            durationSeconds = 0L,
                            simLabel = "SIM 1"
                        )
                    ),
                    simSlots = simSlots,
                    selectedSimIndex = selectedSimIdx,
                    hasReadContactsPermission = true,
                    hasWriteContactsPermission = true,
                    hasCallLogPermission = true,
                    onSelectSimIndex = { selectedSimIdx = it },
                    onPlaceCall = { num, slot ->
                        placedNumber = num
                        placedSimLabel = slot?.label
                    },
                    onToggleFavourite = { _, _ -> },
                    onCreateContact = { _, _ -> },
                    onUpdateContact = { _, _, _ -> },
                    onDeleteContact = { _ -> },
                    onUpdateDefaultSim = {},
                    onUpdateCallDisplayMode = {},
                    onUpdateContactDisplayMode = {},
                    onUpdateKeepCallHistory = {},
                    onUpdateShowMissedCalls = {},
                    onUpdateVibrateOnCall = {},
                    onRequestDefaultDialer = {},
                    onRequestPermissions = {},
                    onOpenAiCallSettings = {},
                    onBack = {}
                )
            }
        }

        // Navigate Favourites -> Recents -> Contacts -> Settings -> Keypad
        composeTestRule.onNodeWithTag("phone_tab_favourites").performClick()
        composeTestRule.onNodeWithText("Priya Sharma").assertIsDisplayed()

        composeTestRule.onNodeWithTag("phone_tab_recents").performClick()
        composeTestRule.onNodeWithTag("recents_filter_missed").assertIsDisplayed()
        composeTestRule.onNodeWithText("Rahul Mehta").assertIsDisplayed()

        composeTestRule.onNodeWithTag("phone_tab_contacts").performClick()
        composeTestRule.onNodeWithTag("contacts_search_input").assertIsDisplayed()

        composeTestRule.onNodeWithTag("phone_tab_settings").performClick()
        composeTestRule.onNodeWithTag("phone_setting_default_sim").assertIsDisplayed()

        composeTestRule.onNodeWithTag("phone_tab_keypad").performClick()
        composeTestRule.onNodeWithTag("keypad_9").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("keypad_8").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("sim_slot_toggle_pill").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("initiate_call_button").performScrollTo().performClick()

        assertEquals("98", placedNumber)
        assertEquals("SIM 1", placedSimLabel)
    }

    @Test
    fun `nexorQuickCallCard confirms and cancels cleanly`() {
        var confirmed = false
        var cancelled = false

        composeTestRule.setContent {
            NexorPhoneTheme {
                NexorQuickCallCardContent(
                    candidate = QuickCallCandidate("Priya Sharma", "+919876543210"),
                    simSlots = listOf(SimSlotOption(0, "SIM 1", "Primary")),
                    selectedSimIndex = 0,
                    onSelectSim = {},
                    onConfirmCall = { confirmed = true },
                    onDismiss = { cancelled = true }
                )
            }
        }

        composeTestRule.onNodeWithText("Call Priya Sharma?").assertIsDisplayed()
        composeTestRule.onNodeWithTag("quick_call_confirm_btn").performClick()
        composeTestRule.onNodeWithTag("quick_call_cancel_btn").performClick()

        assertTrue(confirmed)
        assertTrue(cancelled)
    }

    @Test
    fun `inCallScreen renders SIM badge, outgoing Cancel, and quick reply preset decline`() {
        var rejectedMessage: String? = null
        var disconnectedOutgoing = false
        val feasibility = CellularAudioFeasibilityEvaluator(context).evaluate()
        val aiState = CallAiUiState(
            state = CallAiState.DISABLED,
            isMasterEnabled = false,
            isSupportedOnDevice = false,
            feasibilityReport = feasibility
        )

        val incomingCall = ManagedCallUiModel(
            callId = "in_1",
            callerName = "Priya Sharma",
            phoneNumber = "+919876543210",
            displayLabel = "Priya Sharma",
            contactPhotoUri = null,
            state = NexorCallState.RINGING,
            isIncoming = true,
            isEmergency = false,
            connectedAtElapsedMs = null,
            simLabel = "SIM 2"
        )

        val currentCallState = androidx.compose.runtime.mutableStateOf(incomingCall)

        composeTestRule.setContent {
            val activeModel = currentCallState.value
            NexorPhoneTheme {
                InCallScreen(
                    telecomState = TelecomUiState(calls = listOf(activeModel), primaryCall = activeModel),
                    aiState = aiState,
                    formatDuration = { "00:00" },
                    onAnswer = {},
                    onReject = {},
                    onDisconnect = { disconnectedOutgoing = true },
                    onToggleMute = {},
                    onSelectAudioRoute = {},
                    onToggleHold = {},
                    onSwapCalls = {},
                    onPlayDtmf = {},
                    onStopDtmf = {},
                    onActivateAi = {},
                    onStopAi = {},
                    onCloseScreen = {},
                    onRejectWithMessage = { _, msg -> rejectedMessage = msg }
                )
            }
        }

        composeTestRule.onNodeWithTag("incall_sim_badge").assertIsDisplayed()
        composeTestRule.onNodeWithText("SIM 2").assertIsDisplayed()
        composeTestRule.onNodeWithTag("incall_quick_reply_button").performScrollTo().performClick()
        composeTestRule.mainClock.advanceTimeBy(500)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("On my way").performClick()
        assertEquals("On my way", rejectedMessage)

        // Transition to outgoing DIALING state and verify Cancel button
        currentCallState.value = incomingCall.copy(callId = "out_1", state = NexorCallState.DIALING, isIncoming = false)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Cancel").performScrollTo().performClick()
        assertTrue(disconnectedOutgoing)
    }
}
