package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.NexorCyan
import com.example.ui.theme.NexorCyanGlow
import com.example.ui.theme.NexorNeonGreen
import com.example.ui.theme.NexorObsidian
import com.example.ui.theme.NexorSurfaceCard
import com.example.ui.theme.NexorSurfaceCardBorder
import com.example.ui.theme.NexorTextMuted
import com.example.ui.theme.NexorTextPrimary
import com.example.ui.theme.NexorTextSecondary
import com.example.ui.viewmodel.NexorViewModel

@Composable
fun SettingsScreen(
    viewModel: NexorViewModel,
    modifier: Modifier = Modifier
) {
    val settings by viewModel.settings.collectAsState()
    var apiKeyInput by remember(settings.customApiKey) { mutableStateOf(settings.customApiKey) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(NexorObsidian)
            .padding(16.dp)
            .verticalScroll(rememberScrollState())
    ) {
        // Header
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Default.Settings,
                contentDescription = null,
                tint = NexorCyan,
                modifier = Modifier.size(28.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(
                    text = "NEXOR SETTINGS",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = NexorTextPrimary,
                    letterSpacing = 1.sp
                )
                Text(
                    text = "AI provider, speech synthesis & privacy options",
                    fontSize = 12.sp,
                    color = NexorTextMuted
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 1. Gemini AI Configuration Card
        Card(
            colors = CardDefaults.cardColors(containerColor = NexorSurfaceCard),
            border = androidx.compose.foundation.BorderStroke(1.dp, NexorSurfaceCardBorder),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Key, contentDescription = null, tint = NexorCyan, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "GEMINI AI CONFIGURATION",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = NexorCyanGlow,
                        letterSpacing = 1.sp
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "NEXOR connects directly to Google's Gemini API for multi-turn conversations in English, Hindi, and Hinglish. Phone controls & WhatsApp work even without an API key.",
                    fontSize = 12.sp,
                    color = NexorTextSecondary,
                    lineHeight = 18.sp
                )

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = apiKeyInput,
                    onValueChange = { apiKeyInput = it },
                    label = { Text("Gemini API Key (Optional Override)", fontSize = 12.sp) },
                    placeholder = { Text("AIzaSy…", color = NexorTextMuted) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = NexorCyan,
                        unfocusedBorderColor = NexorSurfaceCardBorder,
                        focusedTextColor = NexorTextPrimary,
                        unfocusedTextColor = NexorTextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("custom_api_key_input")
                )

                Spacer(modifier = Modifier.height(8.dp))

                Button(
                    onClick = { viewModel.updateApiKey(apiKeyInput) },
                    colors = ButtonDefaults.buttonColors(containerColor = NexorCyan, contentColor = NexorObsidian),
                    modifier = Modifier.align(Alignment.End).testTag("save_api_key_button")
                ) {
                    Text("Save Key", fontWeight = FontWeight.Bold)
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 2. Wake Word Settings
        Card(
            colors = CardDefaults.cardColors(containerColor = NexorSurfaceCard),
            border = androidx.compose.foundation.BorderStroke(1.dp, NexorSurfaceCardBorder),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Mic, contentDescription = null, tint = NexorCyan, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "WAKE WORD ENGINE (\"Hey NR\")",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = NexorCyanGlow,
                        letterSpacing = 1.sp
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Enable \"Hey NR\" Detection", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = NexorTextPrimary)
                        Text("Offline acoustic listener for wake phrase", fontSize = 12.sp, color = NexorTextSecondary)
                    }
                    Switch(
                        checked = settings.wakeWordEnabled,
                        onCheckedChange = { viewModel.updateWakeWordEnabled(it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = NexorObsidian, checkedTrackColor = NexorCyan),
                        modifier = Modifier.testTag("wake_word_switch")
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Screen-Off Listening", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = NexorTextPrimary)
                        Text("Keep wake detection active while device is locked", fontSize = 12.sp, color = NexorTextSecondary)
                    }
                    Switch(
                        checked = settings.screenOffListening,
                        onCheckedChange = { viewModel.updateScreenOffListening(it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = NexorObsidian, checkedTrackColor = NexorCyan),
                        modifier = Modifier.testTag("screen_off_listening_switch")
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 3. Speech & Voice Synthesis (TTS)
        Card(
            colors = CardDefaults.cardColors(containerColor = NexorSurfaceCard),
            border = androidx.compose.foundation.BorderStroke(1.dp, NexorSurfaceCardBorder),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.RecordVoiceOver, contentDescription = null, tint = NexorCyan, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "VOICE RESPONSE ENGINE (TTS)",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = NexorCyanGlow,
                        letterSpacing = 1.sp
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text("Speech Speed: ${(settings.speechRate * 100).toInt()}%", fontSize = 13.sp, color = NexorTextPrimary)
                Slider(
                    value = settings.speechRate,
                    onValueChange = { viewModel.updateSpeechRate(it) },
                    valueRange = 0.75f..1.5f,
                    colors = SliderDefaults.colors(thumbColor = NexorCyan, activeTrackColor = NexorCyan),
                    modifier = Modifier.fillMaxWidth().testTag("speech_rate_slider")
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text("Speech Pitch: ${(settings.speechPitch * 100).toInt()}%", fontSize = 13.sp, color = NexorTextPrimary)
                Slider(
                    value = settings.speechPitch,
                    onValueChange = { viewModel.updateSpeechPitch(it) },
                    valueRange = 0.75f..1.3f,
                    colors = SliderDefaults.colors(thumbColor = NexorCyan, activeTrackColor = NexorCyan),
                    modifier = Modifier.fillMaxWidth().testTag("speech_pitch_slider")
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text("Speech Language Accent", fontSize = 13.sp, color = NexorTextPrimary)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LanguageChip("Indian English", "en-IN", settings.ttsLanguage) { viewModel.updateTtsLanguage(it) }
                    LanguageChip("Hindi Accent", "hi-IN", settings.ttsLanguage) { viewModel.updateTtsLanguage(it) }
                    LanguageChip("US English", "en-US", settings.ttsLanguage) { viewModel.updateTtsLanguage(it) }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 4. Privacy & OTP Filter
        Card(
            colors = CardDefaults.cardColors(containerColor = NexorSurfaceCard),
            border = androidx.compose.foundation.BorderStroke(1.dp, NexorSurfaceCardBorder),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Security, contentDescription = null, tint = NexorNeonGreen, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "PRIVACY & SECURITY CONTROLS",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = NexorNeonGreen,
                        letterSpacing = 1.sp
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Filter OTPs & Bank Alerts", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = NexorTextPrimary)
                        Text("Never read passwords or OTP codes aloud", fontSize = 12.sp, color = NexorTextSecondary)
                    }
                    Switch(
                        checked = settings.filterOtpNotifications,
                        onCheckedChange = { viewModel.updateFilterOtp(it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = NexorObsidian, checkedTrackColor = NexorNeonGreen),
                        modifier = Modifier.testTag("filter_otp_switch")
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Read WhatsApp Notifications", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = NexorTextPrimary)
                        Text("Allow NEXOR to summarize incoming chats", fontSize = 12.sp, color = NexorTextSecondary)
                    }
                    Switch(
                        checked = settings.readWhatsAppNotifications,
                        onCheckedChange = { viewModel.updateReadWhatsApp(it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = NexorObsidian, checkedTrackColor = NexorCyan),
                        modifier = Modifier.testTag("read_whatsapp_switch")
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 5. About & Enterprise
        Card(
            colors = CardDefaults.cardColors(containerColor = NexorSurfaceCard),
            border = androidx.compose.foundation.BorderStroke(1.dp, NexorSurfaceCardBorder),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Info, contentDescription = null, tint = NexorCyan, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "ABOUT NEXOR",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = NexorCyanGlow,
                        letterSpacing = 1.sp
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text("Version: 1.0 (Production Release)", fontSize = 13.sp, color = NexorTextPrimary, fontWeight = FontWeight.SemiBold)
                Text("Developer: NR Group", fontSize = 13.sp, color = NexorTextSecondary)
                Text("Hardware Architecture: OPPO CPH2639 Optimized", fontSize = 13.sp, color = NexorTextSecondary)
                Text("Tagline: Your Voice. Your Phone. Your Assistant.", fontSize = 12.sp, color = NexorTextMuted)
            }
        }
    }
}

@Composable
private fun LanguageChip(
    label: String,
    code: String,
    currentCode: String,
    onSelect: (String) -> Unit
) {
    val isSelected = code == currentCode
    Button(
        onClick = { onSelect(code) },
        colors = ButtonDefaults.buttonColors(
            containerColor = if (isSelected) NexorCyan else NexorSurfaceCard,
            contentColor = if (isSelected) NexorObsidian else NexorTextPrimary
        ),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.testTag("lang_chip_$code")
    ) {
        Text(label, fontSize = 11.sp, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal)
    }
}
