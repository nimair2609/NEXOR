package com.example

import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.example.ui.call.DialerPadScreen
import com.example.ui.screens.AssistantScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.NexorViewModel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NexorCyberUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun restoreDefaultPreferences() = runBlocking {
        withTimeoutOrNull(2_000L) {
            val prefs = (context.applicationContext as NexorApplication).preferencesRepository
            prefs.updateAiProvider("SARVAM")
            prefs.updateSarvamConfig("sarvam-105b-conversations", "", "")
            prefs.updatePreferredResponseLanguage("AUTO")
            prefs.updateElevenLabsModelId("eleven_multilingual_v2")
            prefs.updateDarkTheme(true)
        }
        Unit
    }

    private fun awaitCondition(timeoutMs: Long = 3_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            composeTestRule.waitForIdle()
            if (predicate()) return
            Thread.sleep(25L)
        }
    }

    @Test
    fun settingsScreen_rendersCyberCommandTheme_switchesEngines_andOpensReadableDropdowns() {
        val viewModel = NexorViewModel(context.applicationContext as Application)

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true) {
                SettingsScreen(viewModel = viewModel)
            }
        }
        composeTestRule.waitForIdle()

        // Header & Sarvam Default Engine Panel
        composeTestRule.onNodeWithText("COMMAND SETTINGS").assertIsDisplayed()
        composeTestRule.onNodeWithTag("sarvam_engine_panel").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("sarvam_default_engine_badge").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("sarvam_model_sarvam-105b-conversations").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("sarvam_model_sarvam-105b").performScrollTo().assertIsDisplayed()

        // Switch model button -> 105B Reasoning
        composeTestRule.onNodeWithTag("sarvam_model_sarvam-105b").performScrollTo().performClick()
        awaitCondition { viewModel.settings.value.sarvamModel == "sarvam-105b" }
        assertEquals("sarvam-105b", viewModel.settings.value.sarvamModel)

        // Update backend proxy URL & save Sarvam config
        composeTestRule.onNodeWithTag("sarvam_backend_url_input").performScrollTo()
            .performTextReplacement("https://nexor-proxy.example.com")
        composeTestRule.onNodeWithTag("save_sarvam_config_btn").performScrollTo().performClick()
        awaitCondition { viewModel.settings.value.sarvamBackendUrl == "https://nexor-proxy.example.com" }
        assertEquals("https://nexor-proxy.example.com", viewModel.settings.value.sarvamBackendUrl)

        // Switch provider to GEMINI and back to SARVAM
        composeTestRule.onNodeWithTag("ai_provider_option_gemini").performScrollTo().performClick()
        awaitCondition { viewModel.settings.value.aiProvider == "GEMINI" }
        assertEquals("GEMINI", viewModel.settings.value.aiProvider)

        composeTestRule.onNodeWithTag("ai_provider_option_sarvam").performScrollTo().performClick()
        awaitCondition { viewModel.settings.value.aiProvider == "SARVAM" }
        assertEquals("SARVAM", viewModel.settings.value.aiProvider)

        // Open ElevenLabs Voice Model dropdown & verify readable menu items
        composeTestRule.onNodeWithTag("elevenlabs_model_dropdown").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("eleven_flash_v2_5 (Ultra-Low Latency)").assertIsDisplayed().performClick()
        awaitCondition { viewModel.settings.value.elevenLabsModelId == "eleven_flash_v2_5" }
        assertEquals("eleven_flash_v2_5", viewModel.settings.value.elevenLabsModelId)

        // Open Preferred Response Language dropdown & select Hindi
        composeTestRule.onNodeWithTag("preferred_language_dropdown").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Bengali (বাংলা)").assertIsDisplayed()
        composeTestRule.onNodeWithText("Hindi (हिंदी)").assertIsDisplayed().performClick()
        awaitCondition { viewModel.settings.value.preferredResponseLanguage == "hi-IN" }
        assertEquals("hi-IN", viewModel.settings.value.preferredResponseLanguage)

        // Toggle dark theme switch
        val beforeDark = viewModel.settings.value.darkTheme
        composeTestRule.onNodeWithTag("dark_theme_switch").performScrollTo().performClick()
        awaitCondition { viewModel.settings.value.darkTheme == !beforeDark }
        assertEquals(!beforeDark, viewModel.settings.value.darkTheme)
    }

    @Test
    fun dialerPadScreen_entersDigits_deletesDigit_andTriggersCall() {
        var dialedNumber: String? = null

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true) {
                DialerPadScreen(
                    initialNumber = "",
                    isNexorDefaultDialer = false,
                    onPlaceCall = { dialedNumber = it },
                    onBack = {}
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("dialer_key_1").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("dialer_key_2").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("dialer_key_3").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("dialer_backspace_button").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("dialer_call_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        assertEquals("12", dialedNumber)
    }

    @Test
    fun assistantScreen_rendersHeroOrbHeaderAndChatControlsCleanly() {
        val viewModel = NexorViewModel(context.applicationContext as Application)

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true) {
                AssistantScreen(
                    viewModel = viewModel,
                    onOpenMenu = {}
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("emergency_mic_toggle").assertIsDisplayed()
        composeTestRule.onNodeWithTag("main_menu_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("animated_voice_orb").assertIsDisplayed()
        composeTestRule.onNodeWithTag("chat_input_field").assertIsDisplayed()
    }
}
