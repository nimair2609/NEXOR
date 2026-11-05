package com.example.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.NexorCrimson
import com.example.ui.theme.NexorCyan
import com.example.ui.theme.NexorCyanGlow
import com.example.ui.theme.NexorNeonGreen
import com.example.ui.theme.NexorObsidian
import com.example.ui.theme.NexorSurfaceCard
import com.example.ui.theme.NexorSurfaceCardBorder
import com.example.ui.theme.NexorSurfaceDark
import com.example.ui.theme.NexorTextMuted
import com.example.ui.theme.NexorTextPrimary
import com.example.ui.theme.NexorTextSecondary
import com.example.ui.viewmodel.NexorViewModel

@Composable
fun SettingsScreen(
    viewModel: NexorViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsState()
    val isTesting by viewModel.isTestingConnection.collectAsState()
    val testStatus by viewModel.connectionTestStatus.collectAsState()

    var apiKeyInput by remember(settings.customApiKey) { mutableStateOf(settings.customApiKey) }
    var localServerUrlInput by remember(settings.localServerUrl) { mutableStateOf(settings.localServerUrl) }
    var localServerModelInput by remember(settings.localServerModel) { mutableStateOf(settings.localServerModel) }
    var openAiBaseUrlInput by remember(settings.openAiBaseUrl) { mutableStateOf(settings.openAiBaseUrl) }
    var openAiModelInput by remember(settings.openAiModel) { mutableStateOf(settings.openAiModel) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(NexorObsidian)
            .padding(16.dp)
            .imePadding()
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
                    text = "Independent AI engines, voice synthesis & privacy",
                    fontSize = 12.sp,
                    color = NexorTextMuted
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 1. Modular AI Architecture Selector (Independent AI Engine)
        Card(
            colors = CardDefaults.cardColors(containerColor = NexorSurfaceCard),
            border = androidx.compose.foundation.BorderStroke(1.dp, NexorSurfaceCardBorder),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Computer, contentDescription = null, tint = NexorCyan, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "AI ENGINE ARCHITECTURE",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = NexorCyanGlow,
                        letterSpacing = 1.sp
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Select your AI provider. NEXOR can operate 100% offline without any API key, connect to your self-hosted Ollama server, or use cloud models.",
                    fontSize = 12.sp,
                    color = NexorTextSecondary,
                    lineHeight = 18.sp
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Provider Options
                val providers = listOf(
                    Triple("OFFLINE_SMART", "Offline Smart (Recommended)", "Zero cloud or API key. 100% on-device commands & math."),
                    Triple("LOCAL_SERVER", "Self-Hosted Local Server", "Connect to Ollama, LM Studio, or vLLM at your local IP."),
                    Triple("GEMINI", "Google Gemini Flash", "Cloud intelligence using Gemini 3.8/2.5 Flash API."),
                    Triple("OPENAI_COMPATIBLE", "OpenAI Compatible Endpoint", "Custom cloud endpoint (OpenRouter, Groq, DeepSeek).")
                )

                providers.forEach { (id, title, desc) ->
                    val isSelected = settings.aiProvider.equals(id, ignoreCase = true)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSelected) NexorSurfaceDark else androidx.compose.ui.graphics.Color.Transparent)
                            .border(1.dp, if (isSelected) NexorCyan else androidx.compose.ui.graphics.Color.Transparent, RoundedCornerShape(10.dp))
                            .clickable {
                                viewModel.updateAiProvider(id)
                                viewModel.clearConnectionTestStatus()
                            }
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = isSelected,
                            onClick = {
                                viewModel.updateAiProvider(id)
                                viewModel.clearConnectionTestStatus()
                            },
                            colors = RadioButtonDefaults.colors(selectedColor = NexorCyan, unselectedColor = NexorTextMuted)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = title,
                                fontSize = 13.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) NexorCyan else NexorTextPrimary
                            )
                            Text(
                                text = desc,
                                fontSize = 11.sp,
                                color = NexorTextMuted
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Specific Fields based on selected Provider
                when (settings.aiProvider) {
                    "LOCAL_SERVER" -> {
                        Text("Local Inference Endpoint", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = NexorCyan)
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedTextField(
                            value = localServerUrlInput,
                            onValueChange = { localServerUrlInput = it },
                            label = { Text("Server Base URL") },
                            placeholder = { Text("http://192.168.1.100:11434/v1") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("local_server_url_input")
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = localServerModelInput,
                            onValueChange = { localServerModelInput = it },
                            label = { Text("Model Name") },
                            placeholder = { Text("llama3.2 or mistral") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("local_server_model_input")
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = {
                                viewModel.updateLocalServerConfig(localServerUrlInput, localServerModelInput)
                                Toast.makeText(context, "Local server settings saved", Toast.LENGTH_SHORT).show()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = NexorCyan, contentColor = NexorObsidian),
                            modifier = Modifier.fillMaxWidth().testTag("save_local_server_btn")
                        ) {
                            Text("Save Local Server Config", fontWeight = FontWeight.Bold)
                        }
                    }

                    "GEMINI" -> {
                        Text("Google Gemini API", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = NexorCyan)
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedTextField(
                            value = apiKeyInput,
                            onValueChange = { apiKeyInput = it },
                            label = { Text("Gemini API Key (Optional Override)") },
                            placeholder = { Text("AIzaSy…") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("gemini_api_key_input")
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = {
                                viewModel.updateApiKey(apiKeyInput)
                                Toast.makeText(context, "Gemini API key saved", Toast.LENGTH_SHORT).show()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = NexorCyan, contentColor = NexorObsidian),
                            modifier = Modifier.fillMaxWidth().testTag("save_gemini_key_btn")
                        ) {
                            Text("Save Gemini Key", fontWeight = FontWeight.Bold)
                        }
                    }

                    "OPENAI_COMPATIBLE" -> {
                        Text("OpenAI-Compatible Cloud Endpoint", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = NexorCyan)
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedTextField(
                            value = openAiBaseUrlInput,
                            onValueChange = { openAiBaseUrlInput = it },
                            label = { Text("Endpoint Base URL") },
                            placeholder = { Text("https://api.openai.com/v1") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("openai_url_input")
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = openAiModelInput,
                            onValueChange = { openAiModelInput = it },
                            label = { Text("Model Name") },
                            placeholder = { Text("gpt-4o-mini") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("openai_model_input")
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = apiKeyInput,
                            onValueChange = { apiKeyInput = it },
                            label = { Text("API Key / Bearer Token") },
                            placeholder = { Text("sk-…") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("openai_api_key_input")
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = {
                                viewModel.updateOpenAiConfig(openAiBaseUrlInput, openAiModelInput)
                                viewModel.updateApiKey(apiKeyInput)
                                Toast.makeText(context, "OpenAI-compatible settings saved", Toast.LENGTH_SHORT).show()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = NexorCyan, contentColor = NexorObsidian),
                            modifier = Modifier.fillMaxWidth().testTag("save_openai_config_btn")
                        ) {
                            Text("Save Endpoint Config", fontWeight = FontWeight.Bold)
                        }
                    }

                    else -> {
                        // OFFLINE_SMART
                        Text(
                            text = "✓ Offline mode active. All calculations, notes, phone commands, and personal memory reasoning run completely on your device with 0 network calls.",
                            fontSize = 12.sp,
                            color = NexorNeonGreen
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Test Connection Button & Indicator
                OutlinedButton(
                    onClick = { viewModel.testAiConnection() },
                    enabled = !isTesting,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = NexorCyan),
                    modifier = Modifier.fillMaxWidth().testTag("test_ai_connection_button")
                ) {
                    if (isTesting) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), color = NexorCyan, strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Testing Connection…")
                    } else {
                        Icon(Icons.Default.NetworkCheck, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Test ${settings.aiProvider} Connection", fontWeight = FontWeight.Bold)
                    }
                }

                if (testStatus != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = testStatus ?: "",
                        fontSize = 12.sp,
                        color = if (testStatus?.contains("error", ignoreCase = true) == true || testStatus?.contains("failed", ignoreCase = true) == true) NexorCrimson else NexorNeonGreen
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 2. Wake Word Engine Card
        Card(
            colors = CardDefaults.cardColors(containerColor = NexorSurfaceCard),
            border = androidx.compose.foundation.BorderStroke(1.dp, NexorSurfaceCardBorder),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Mic, contentDescription = null, tint = NexorCyan, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "WAKE WORD ENGINE",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = NexorCyanGlow,
                                letterSpacing = 1.sp
                            )
                            Text(
                                text = "Phrase: \"Hey NR\" or \"NR\"",
                                fontSize = 11.sp,
                                color = NexorTextMuted
                            )
                        }
                    }
                    Switch(
                        checked = settings.wakeWordEnabled,
                        onCheckedChange = { viewModel.updateWakeWordEnabled(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = NexorCyan,
                            checkedTrackColor = NexorCyan.copy(alpha = 0.3f),
                            uncheckedThumbColor = NexorTextMuted,
                            uncheckedTrackColor = NexorSurfaceDark
                        ),
                        modifier = Modifier.testTag("wake_word_switch")
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(text = "Screen-Off Listening", fontSize = 13.sp, color = NexorTextPrimary)
                    Switch(
                        checked = settings.screenOffListening,
                        onCheckedChange = { viewModel.updateScreenOffListening(it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = NexorCyan, checkedTrackColor = NexorCyan.copy(alpha = 0.3f))
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 3. Speech Synthesis (TTS) Card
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
                        text = "SPEECH SYNTHESIS (TTS)",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = NexorCyanGlow,
                        letterSpacing = 1.sp
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = "Speaking Speed: ${String.format(java.util.Locale.US, "%.2f", settings.speechRate)}x",
                    fontSize = 13.sp,
                    color = NexorTextPrimary
                )
                Slider(
                    value = settings.speechRate,
                    onValueChange = { viewModel.updateSpeechRate(it) },
                    valueRange = 0.75f..1.5f,
                    colors = SliderDefaults.colors(thumbColor = NexorCyan, activeTrackColor = NexorCyan)
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = "Speaking Pitch: ${String.format(java.util.Locale.US, "%.2f", settings.speechPitch)}x",
                    fontSize = 13.sp,
                    color = NexorTextPrimary
                )
                Slider(
                    value = settings.speechPitch,
                    onValueChange = { viewModel.updateSpeechPitch(it) },
                    valueRange = 0.8f..1.4f,
                    colors = SliderDefaults.colors(thumbColor = NexorCyan, activeTrackColor = NexorCyan)
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 4. WhatsApp Automation & Privacy Card
        Card(
            colors = CardDefaults.cardColors(containerColor = NexorSurfaceCard),
            border = androidx.compose.foundation.BorderStroke(1.dp, NexorSurfaceCardBorder),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Security, contentDescription = null, tint = NexorCyan, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "WHATSAPP & PRIVACY",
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
                        Text(text = "Read WhatsApp Notifications", fontSize = 13.sp, color = NexorTextPrimary)
                        Text(text = "Allows voice readout of messages upon request", fontSize = 11.sp, color = NexorTextMuted)
                    }
                    Switch(
                        checked = settings.readWhatsAppNotifications,
                        onCheckedChange = { viewModel.updateReadWhatsApp(it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = NexorCyan, checkedTrackColor = NexorCyan.copy(alpha = 0.3f))
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = "Filter OTPs & Bank Codes", fontSize = 13.sp, color = NexorTextPrimary)
                        Text(text = "Prevents speaking sensitive financial codes aloud", fontSize = 11.sp, color = NexorTextMuted)
                    }
                    Switch(
                        checked = settings.filterOtpNotifications,
                        onCheckedChange = { viewModel.updateFilterOtp(it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = NexorCyan, checkedTrackColor = NexorCyan.copy(alpha = 0.3f))
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 5. Product & Build Identity Card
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
                        text = "SYSTEM IDENTITY",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = NexorCyanGlow,
                        letterSpacing = 1.sp
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(text = "App Name: NEXORA (NEXOR by NR Group)", fontSize = 12.sp, color = NexorTextPrimary)
                Text(text = "Target Device: OPPO CPH2639", fontSize = 12.sp, color = NexorTextMuted)
                Text(text = "Package ID: com.aistudio.nexor.nrgp", fontSize = 12.sp, color = NexorTextMuted)
                Text(text = "Database Version: 2 (Room with MIGRATION_1_2)", fontSize = 12.sp, color = NexorTextMuted)
                Text(text = "Engine: Multi-Provider (Offline Smart / Ollama / Gemini / OpenAI)", fontSize = 12.sp, color = NexorNeonGreen)
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}
