package com.example.ui.screens

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.filled.Brightness4
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import com.example.engine.ai.LiteRtLmEngine
import com.example.engine.voice.ElevenLabsTtsEngine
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.NexorCrimson
import com.example.ui.theme.NexorNeonGreen
import com.example.ui.viewmodel.NexorViewModel

@Composable
fun SettingsScreen(
    viewModel: NexorViewModel,
    onOpenPrivacyDashboard: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsState()
    val assistantStatus by viewModel.assistantStatus.collectAsState()
    val isTesting by viewModel.isTestingConnection.collectAsState()
    val testStatus by viewModel.connectionTestStatus.collectAsState()
    val isTestingElevenLabs by viewModel.isTestingElevenLabs.collectAsState()
    val elevenLabsTestResult by viewModel.elevenLabsTestResult.collectAsState()
    val modelImportState by viewModel.modelImportState.collectAsState()
    val isVoiceServiceRunning by viewModel.isVoiceServiceRunning.collectAsState()
    val diagnostics by viewModel.diagnostics.collectAsState()
    var showApiKeys by remember { mutableStateOf(false) }

    var apiKeyInput by remember(settings.customApiKey) { mutableStateOf(settings.customApiKey) }
    var sarvamModelInput by remember(settings.sarvamModel) { mutableStateOf(settings.sarvamModel) }
    var sarvamBackendUrlInput by remember(settings.sarvamBackendUrl) { mutableStateOf(settings.sarvamBackendUrl) }
    var sarvamApiKeyInput by remember(settings.sarvamApiKey) { mutableStateOf(settings.sarvamApiKey) }
    var geminiModelInput by remember(settings.geminiModel) { mutableStateOf(settings.geminiModel) }
    var groqApiKeyInput by remember(settings.groqApiKey) { mutableStateOf(settings.groqApiKey) }
    var groqModelInput by remember(settings.groqModel) { mutableStateOf(settings.groqModel) }
    var localServerUrlInput by remember(settings.localServerUrl) { mutableStateOf(settings.localServerUrl) }
    var localServerModelInput by remember(settings.localServerModel) { mutableStateOf(settings.localServerModel) }
    var openAiBaseUrlInput by remember(settings.openAiBaseUrl) { mutableStateOf(settings.openAiBaseUrl) }
    var openAiModelInput by remember(settings.openAiModel) { mutableStateOf(settings.openAiModel) }
    var elevenLabsBackendUrlInput by remember(settings.elevenLabsBackendUrl) { mutableStateOf(settings.elevenLabsBackendUrl) }
    var elevenLabsVoiceIdInput by remember(settings.elevenLabsVoiceId) { mutableStateOf(settings.elevenLabsVoiceId) }
    var testModelPromptInput by remember { mutableStateOf("Explain what makes Gemma 3 1B special in 2 sentences.") }

    val modelPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.importModelFromUri(uri)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.background)
            .padding(16.dp)
            .imePadding()
            .verticalScroll(rememberScrollState())
    ) {
        // Header
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Default.Settings,
                contentDescription = null,
                tint = colorScheme.primary,
                modifier = Modifier.size(28.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(
                    text = "NEXOR SETTINGS",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onBackground,
                    letterSpacing = 1.sp
                )
                Text(
                    text = "Independent AI engines, theme, voice synthesis & privacy",
                    fontSize = 12.sp,
                    color = colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Appearance & Privacy Quick Card
        Card(
            colors = CardDefaults.cardColors(containerColor = colorScheme.surfaceVariant),
            border = androidx.compose.foundation.BorderStroke(1.dp, colorScheme.outline.copy(alpha = 0.5f)),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.Brightness4, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "Dark Cyber Theme",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colorScheme.onSurface
                            )
                            Text(
                                text = if (settings.darkTheme) "Obsidian & Cyan dark mode active" else "Clean high-contrast light mode active",
                                fontSize = 11.sp,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Switch(
                        checked = settings.darkTheme,
                        onCheckedChange = { viewModel.updateDarkTheme(it) },
                        modifier = Modifier.testTag("dark_theme_switch")
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Button(
                    onClick = onOpenPrivacyDashboard,
                    colors = ButtonDefaults.buttonColors(containerColor = colorScheme.primary, contentColor = colorScheme.onPrimary),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_open_privacy_button")
                ) {
                    Icon(Icons.Default.Shield, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Open Privacy & Security Dashboard", fontWeight = FontWeight.Bold)
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 1. Modular AI Architecture Selector (Independent AI Engine)
        Card(
            colors = CardDefaults.cardColors(containerColor = colorScheme.surfaceVariant),
            border = androidx.compose.foundation.BorderStroke(1.dp, colorScheme.outline.copy(alpha = 0.5f)),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Computer, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "AI ENGINE ARCHITECTURE",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.primary,
                        letterSpacing = 1.sp
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Select your AI provider. NEXOR operates 100% offline for device commands and supports encrypted cloud keys or self-hosted Ollama.",
                    fontSize = 12.sp,
                    color = colorScheme.onSurfaceVariant,
                    lineHeight = 18.sp
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Provider Options
                val providers = listOf(
                    Triple("SARVAM", "Sarvam AI (Default • Hinglish / Hindi / English)", "Natural multilingual chat (sarvam-105b-conversations) via secure backend or encrypted key."),
                    Triple("GEMINI", "Google Gemini (Firebase AI Logic)", "Cloud intelligence via Firebase AI Logic & App Check with zero embedded API key."),
                    Triple("OFFLINE_GEMMA", "Offline Gemma 3 1B (LiteRT-LM On-Device)", "Compatible with gemma3-1b-it-int4.litertlm. 100% local neural model with zero cloud fallback."),
                    Triple("OFFLINE_SMART", "Offline Smart (Rules & Memory)", "Zero cloud or API key. 100% on-device commands & math."),
                    Triple("GROQ", "Groq Cloud Intelligence (Optional)", "Ultra-fast cloud AI with Llama 3.3 70B. Only runs when explicitly chosen."),
                    Triple("LOCAL_SERVER", "Self-Hosted Local Server", "Connect to Ollama, LM Studio, or vLLM at your local IP."),
                    Triple("OPENAI_COMPATIBLE", "OpenAI Compatible Endpoint", "Custom cloud endpoint (OpenRouter, DeepSeek, etc.).")
                )

                providers.forEach { (id, title, desc) ->
                    val isSelected = settings.aiProvider.equals(id, ignoreCase = true)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSelected) colorScheme.surface else androidx.compose.ui.graphics.Color.Transparent)
                            .border(1.dp, if (isSelected) colorScheme.primary else androidx.compose.ui.graphics.Color.Transparent, RoundedCornerShape(10.dp))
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
                            colors = RadioButtonDefaults.colors(selectedColor = colorScheme.primary, unselectedColor = colorScheme.onSurfaceVariant)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = title,
                                fontSize = 13.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) colorScheme.primary else colorScheme.onSurface
                            )
                            Text(
                                text = desc,
                                fontSize = 11.sp,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Specific Fields based on selected Provider
                when (settings.aiProvider) {
                    "SARVAM" -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(colorScheme.surface)
                                .border(1.dp, colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                                .padding(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Sarvam AI • Hinglish, Hindi & English",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colorScheme.primary
                                )
                                Surface(
                                    color = NexorNeonGreen.copy(alpha = 0.16f),
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = "Default Engine",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = NexorNeonGreen,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Connect via your NEXOR backend URL (keeps SARVAM_API_KEY in backend/.env) or enter your Sarvam key below (AES-256 encrypted on device).",
                                fontSize = 11.sp,
                                color = colorScheme.onSurfaceVariant,
                                lineHeight = 16.sp
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "Sarvam Model",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                val modelChoices = listOf(
                                    "sarvam-105b-conversations" to "105B Conversational",
                                    "sarvam-105b" to "105B Reasoning"
                                )
                                modelChoices.forEach { (modelId, label) ->
                                    val selected = sarvamModelInput == modelId
                                    Surface(
                                        color = if (selected) colorScheme.primary.copy(alpha = 0.18f) else colorScheme.surfaceVariant,
                                        shape = RoundedCornerShape(8.dp),
                                        border = androidx.compose.foundation.BorderStroke(
                                            1.dp,
                                            if (selected) colorScheme.primary else colorScheme.outline.copy(alpha = 0.5f)
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clickable {
                                                sarvamModelInput = modelId
                                                viewModel.updateSarvamModel(modelId)
                                                viewModel.clearConnectionTestStatus()
                                            }
                                            .testTag("sarvam_model_$modelId")
                                    ) {
                                        Text(
                                            text = label,
                                            fontSize = 11.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                            color = if (selected) colorScheme.primary else colorScheme.onSurface,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            OutlinedTextField(
                                value = sarvamBackendUrlInput,
                                onValueChange = { sarvamBackendUrlInput = it },
                                label = { Text("NEXOR Backend Proxy URL (Recommended)") },
                                placeholder = { Text("https://your-nexor-backend.run.app") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("sarvam_backend_url_input")
                            )
                            if (settings.elevenLabsBackendUrl.isNotBlank() && sarvamBackendUrlInput.isBlank()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Automatically using ElevenLabs backend URL: ${settings.elevenLabsBackendUrl}",
                                    fontSize = 10.sp,
                                    color = colorScheme.primary
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedTextField(
                                value = sarvamApiKeyInput,
                                onValueChange = { sarvamApiKeyInput = it },
                                label = { Text("Direct Sarvam API Key (Optional, AES-256)") },
                                placeholder = { Text("sk_… (leave blank when using backend proxy)") },
                                singleLine = true,
                                visualTransformation = if (showApiKeys) VisualTransformation.None else PasswordVisualTransformation(),
                                trailingIcon = {
                                    IconButton(onClick = { showApiKeys = !showApiKeys }) {
                                        Icon(if (showApiKeys) Icons.Default.VisibilityOff else Icons.Default.Visibility, contentDescription = "Toggle key visibility")
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().testTag("sarvam_api_key_input")
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Button(
                                onClick = {
                                    viewModel.updateSarvamConfig(sarvamModelInput, sarvamBackendUrlInput, sarvamApiKeyInput)
                                    viewModel.clearConnectionTestStatus()
                                    Toast.makeText(context, "Sarvam AI configuration saved", Toast.LENGTH_SHORT).show()
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = colorScheme.primary, contentColor = colorScheme.onPrimary),
                                modifier = Modifier.fillMaxWidth().testTag("save_sarvam_config_btn")
                            ) {
                                Text("Save Sarvam AI Config", fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    "GROQ" -> {
                        Text("Groq Cloud Intelligence Configuration (AES-256 Encrypted)", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = colorScheme.primary)
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedTextField(
                            value = groqApiKeyInput,
                            onValueChange = { groqApiKeyInput = it },
                            label = { Text("Groq API Key") },
                            placeholder = { Text("gsk_…") },
                            singleLine = true,
                            visualTransformation = if (showApiKeys) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showApiKeys = !showApiKeys }) {
                                    Icon(if (showApiKeys) Icons.Default.VisibilityOff else Icons.Default.Visibility, contentDescription = "Toggle key visibility")
                                }
                            },
                            modifier = Modifier.fillMaxWidth().testTag("groq_api_key_input")
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = groqModelInput,
                            onValueChange = { groqModelInput = it },
                            label = { Text("Groq Model") },
                            placeholder = { Text("llama-3.3-70b-versatile") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("groq_model_input")
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = {
                                viewModel.updateGroqConfig(groqApiKeyInput, groqModelInput)
                                Toast.makeText(context, "Encrypted Groq configuration saved", Toast.LENGTH_SHORT).show()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = colorScheme.primary, contentColor = colorScheme.onPrimary),
                            modifier = Modifier.fillMaxWidth().testTag("save_groq_config_btn")
                        ) {
                            Text("Save Groq Configuration", fontWeight = FontWeight.Bold)
                        }
                    }

                    "LOCAL_SERVER" -> {
                        Text("Local Inference Endpoint", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = colorScheme.primary)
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
                            colors = ButtonDefaults.buttonColors(containerColor = colorScheme.primary, contentColor = colorScheme.onPrimary),
                            modifier = Modifier.fillMaxWidth().testTag("save_local_server_btn")
                        ) {
                            Text("Save Local Server Config", fontWeight = FontWeight.Bold)
                        }
                    }

                    "GEMINI" -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(colorScheme.surface)
                                .border(1.dp, colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                                .padding(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Firebase AI Logic • Zero API Key in APK",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colorScheme.primary
                                )
                                Surface(
                                    color = (if (viewModel.appCheckConfigured) NexorNeonGreen else NexorCrimson).copy(alpha = 0.16f),
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = if (viewModel.appCheckConfigured) "App Check Active" else "App Check Issue",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (viewModel.appCheckConfigured) NexorNeonGreen else NexorCrimson,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Attestation: ${viewModel.appCheckProviderMode}. Gemini calls go through Firebase AI SDK with no hardcoded or user-entered Gemini API keys.",
                                fontSize = 11.sp,
                                color = colorScheme.onSurfaceVariant,
                                lineHeight = 16.sp
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "Active Gemini Model (Runtime Configurable)",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                com.example.engine.ai.GeminiAiEngine.SUPPORTED_MODELS.forEach { presetModel ->
                                    val selected = settings.geminiModel == presetModel
                                    Surface(
                                        color = if (selected) colorScheme.primary.copy(alpha = 0.18f) else colorScheme.surfaceVariant,
                                        shape = RoundedCornerShape(8.dp),
                                        border = androidx.compose.foundation.BorderStroke(
                                            1.dp,
                                            if (selected) colorScheme.primary else colorScheme.outline.copy(alpha = 0.5f)
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clickable {
                                                geminiModelInput = presetModel
                                                viewModel.updateGeminiModel(presetModel)
                                                viewModel.clearConnectionTestStatus()
                                                Toast.makeText(context, "Model set to $presetModel", Toast.LENGTH_SHORT).show()
                                            }
                                            .testTag("gemini_preset_$presetModel")
                                    ) {
                                        Text(
                                            text = presetModel.removePrefix("gemini-"),
                                            fontSize = 11.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                            color = if (selected) colorScheme.primary else colorScheme.onSurface,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedTextField(
                                value = geminiModelInput,
                                onValueChange = { geminiModelInput = it },
                                label = { Text("Custom Gemini Model ID") },
                                placeholder = { Text("gemini-3.8-flash") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("gemini_model_input")
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Button(
                                onClick = {
                                    viewModel.updateGeminiModel(geminiModelInput)
                                    viewModel.clearConnectionTestStatus()
                                    Toast.makeText(context, "Gemini model updated at runtime", Toast.LENGTH_SHORT).show()
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = colorScheme.primary, contentColor = colorScheme.onPrimary),
                                modifier = Modifier.fillMaxWidth().testTag("save_gemini_model_btn")
                            ) {
                                Text("Apply Gemini Model", fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    "OPENAI_COMPATIBLE" -> {
                        Text("OpenAI-Compatible Cloud Endpoint (HTTPS)", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = colorScheme.primary)
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedButton(
                            onClick = {
                                openAiBaseUrlInput = "https://api.groq.com/openai/v1"
                                openAiModelInput = "llama-3.3-70b-versatile"
                                viewModel.applyGroqPreset(apiKeyInput)
                                Toast.makeText(context, "Groq Preset (Llama 3.3 70B) applied!", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.fillMaxWidth().testTag("groq_preset_btn"),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = colorScheme.primary)
                        ) {
                            Icon(Icons.Default.Cloud, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Use Groq Cloud Preset (Llama 3.3 70B)", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = openAiBaseUrlInput,
                            onValueChange = { openAiBaseUrlInput = it },
                            label = { Text("Endpoint Base URL (HTTPS required)") },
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
                            placeholder = { Text("gsk_… or sk-…") },
                            singleLine = true,
                            visualTransformation = if (showApiKeys) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showApiKeys = !showApiKeys }) {
                                    Icon(if (showApiKeys) Icons.Default.VisibilityOff else Icons.Default.Visibility, contentDescription = "Toggle key visibility")
                                }
                            },
                            modifier = Modifier.fillMaxWidth().testTag("openai_api_key_input")
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = {
                                viewModel.updateOpenAiConfig(openAiBaseUrlInput, openAiModelInput)
                                viewModel.updateApiKey(apiKeyInput)
                                Toast.makeText(context, "Encrypted endpoint settings saved", Toast.LENGTH_SHORT).show()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = colorScheme.primary, contentColor = colorScheme.onPrimary),
                            modifier = Modifier.fillMaxWidth().testTag("save_openai_config_btn")
                        ) {
                            Text("Save Endpoint Config", fontWeight = FontWeight.Bold)
                        }
                    }

                    "OFFLINE_GEMMA", "OFFLINE_SMART" -> {
                        // OFFLINE_GEMMA & OFFLINE_SMART - 100% On-Device Intelligence
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(colorScheme.surface)
                                .border(1.dp, colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                                .padding(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.Computer,
                                        contentDescription = null,
                                        tint = colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "GEMMA 3 1B INT4 (LITERT-LM)",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = colorScheme.primary
                                    )
                                }

                                // Status Badge
                                val badgeColor = when (modelImportState.modelState) {
                                    LiteRtLmEngine.State.READY -> NexorNeonGreen
                                    LiteRtLmEngine.State.INITIALIZING -> colorScheme.primary
                                    LiteRtLmEngine.State.ERROR -> NexorCrimson
                                    LiteRtLmEngine.State.UNINITIALIZED -> if (modelImportState.modelFileName != null) colorScheme.primary else colorScheme.onSurfaceVariant
                                }
                                val badgeText = when (modelImportState.modelState) {
                                    LiteRtLmEngine.State.READY -> "✓ Ready"
                                    LiteRtLmEngine.State.INITIALIZING -> "Initializing…"
                                    LiteRtLmEngine.State.ERROR -> "Load Error"
                                    LiteRtLmEngine.State.UNINITIALIZED -> if (modelImportState.modelFileName != null) "In Storage" else "Not Imported"
                                }

                                Surface(
                                    color = badgeColor.copy(alpha = 0.15f),
                                    shape = RoundedCornerShape(6.dp),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, badgeColor.copy(alpha = 0.4f))
                                ) {
                                    Text(
                                        text = badgeText,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = badgeColor,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            // Model Details & Integrity Diagnostics
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(colorScheme.background)
                                    .padding(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("Model File:", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                                    Text(
                                        text = modelImportState.modelFileName ?: "gemma3-1b-it-int4.litertlm",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (modelImportState.modelFileName != null) colorScheme.onSurface else NexorCrimson
                                    )
                                }

                                if (modelImportState.modelFilePath != null) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Column {
                                        Text("Destination Path:", fontSize = 10.sp, color = colorScheme.onSurfaceVariant)
                                        Text(
                                            text = modelImportState.modelFilePath ?: "",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Normal,
                                            color = colorScheme.primary
                                        )
                                    }
                                }

                                if (modelImportState.sourceUri != null) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Column {
                                        Text("Source URI (SAF):", fontSize = 10.sp, color = colorScheme.onSurfaceVariant)
                                        Text(
                                            text = modelImportState.sourceUri ?: "",
                                            fontSize = 10.sp,
                                            color = colorScheme.onSurfaceVariant,
                                            maxLines = 1
                                        )
                                    }
                                }

                                if (modelImportState.modelFileSizeBytes > 0L) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("Exact Size:", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                                        Text(
                                            text = "${modelImportState.modelFileSizeBytes} bytes (${String.format(java.util.Locale.US, "%.1f MB", modelImportState.modelFileSizeBytes / (1024.0 * 1024.0))})",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colorScheme.onSurface
                                        )
                                    }
                                }

                                if (modelImportState.modelSha256 != null) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Column {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text("SHA-256 Digest:", fontSize = 10.sp, color = colorScheme.onSurfaceVariant)
                                            Text("Verified Match", fontSize = 10.sp, color = NexorNeonGreen)
                                        }
                                        Text(
                                            text = modelImportState.modelSha256 ?: "",
                                            fontSize = 9.sp,
                                            color = colorScheme.onSurfaceVariant
                                        )
                                    }
                                }

                                if (modelImportState.modelInfoSummary != null) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Column {
                                        Text("Container Metadata:", fontSize = 10.sp, color = colorScheme.onSurfaceVariant)
                                        Text(
                                            text = modelImportState.modelInfoSummary ?: "",
                                            fontSize = 10.sp,
                                            color = colorScheme.primary
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(4.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("Inference Runtime:", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                                    Text(
                                        text = "Official LiteRT-LM 0.18.0 (CPU)",
                                        fontSize = 11.sp,
                                        color = NexorNeonGreen
                                    )
                                }
                            }

                            // Import Progress Indicator
                            if (modelImportState.isImporting) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = modelImportState.statusMessage.ifBlank { "Copying model file to private storage..." },
                                    fontSize = 11.sp,
                                    color = colorScheme.primary
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                LinearProgressIndicator(
                                    progress = { modelImportState.importProgress },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(3.dp)),
                                    color = colorScheme.primary,
                                    trackColor = colorScheme.surfaceVariant
                                )
                            }

                            // Error Display & Stack Trace
                            if (modelImportState.errorMessage != null) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = NexorCrimson.copy(alpha = 0.12f)),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, NexorCrimson.copy(alpha = 0.5f)),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                Icons.Default.Info,
                                                contentDescription = null,
                                                tint = NexorCrimson,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = "Verification / Load Diagnostic",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = NexorCrimson
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = modelImportState.errorMessage ?: "",
                                            fontSize = 11.sp,
                                            color = colorScheme.onSurface,
                                            lineHeight = 16.sp
                                        )

                                        if (!modelImportState.technicalDetails.isNullOrBlank()) {
                                            Spacer(modifier = Modifier.height(6.dp))
                                            Text("Native Trace / Root Cause:", fontSize = 10.sp, color = colorScheme.onSurfaceVariant)
                                            Text(
                                                text = modelImportState.technicalDetails ?: "",
                                                fontSize = 9.sp,
                                                color = colorScheme.onSurfaceVariant,
                                                maxLines = 6
                                            )
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            // Import Model Action Button (SAF File Picker)
                            Button(
                                onClick = {
                                    modelPickerLauncher.launch(arrayOf("*/*"))
                                },
                                enabled = !modelImportState.isImporting,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colorScheme.primary,
                                    contentColor = colorScheme.onPrimary
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("import_model_button")
                            ) {
                                if (modelImportState.isImporting) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        color = colorScheme.onPrimary,
                                        strokeWidth = 2.dp
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Importing Model…", fontWeight = FontWeight.Bold)
                                } else {
                                    Icon(
                                        Icons.Default.Folder,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = if (modelImportState.modelFileName != null) "Import New Model (.litertlm)" else "Import Model (.litertlm)",
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            Text(
                                text = "Select your downloaded gemma3-1b-it-int4.litertlm file via Android Storage Access Framework. It will be copied into NEXOR's private application storage.",
                                fontSize = 10.sp,
                                color = colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp, start = 2.dp, end = 2.dp),
                                lineHeight = 14.sp
                            )

                            // Initialize & Management actions if model exists
                            if (modelImportState.modelFileName != null && !modelImportState.isImporting) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { viewModel.initializeLocalModel() },
                                        enabled = modelImportState.modelState != LiteRtLmEngine.State.INITIALIZING,
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = colorScheme.primary),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        if (modelImportState.modelState == LiteRtLmEngine.State.INITIALIZING) {
                                            CircularProgressIndicator(modifier = Modifier.size(14.dp), color = colorScheme.primary, strokeWidth = 2.dp)
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Loading…", fontSize = 11.sp)
                                        } else {
                                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Reload Model", fontSize = 11.sp)
                                        }
                                    }

                                    OutlinedButton(
                                        onClick = { viewModel.deleteLocalModel() },
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = NexorCrimson),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Delete Model", fontSize = 11.sp)
                                    }
                                }
                            }

                            // Interactive Test Model Section
                            Spacer(modifier = Modifier.height(14.dp))
                            Text(
                                text = "TEST LOCAL MODEL INFERENCE",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.primary,
                                letterSpacing = 0.5.sp
                            )
                            Spacer(modifier = Modifier.height(6.dp))

                            OutlinedTextField(
                                value = testModelPromptInput,
                                onValueChange = { testModelPromptInput = it },
                                label = { Text("Test Prompt") },
                                singleLine = false,
                                maxLines = 3,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = colorScheme.primary,
                                    unfocusedBorderColor = colorScheme.outline.copy(alpha = 0.5f),
                                    focusedTextColor = colorScheme.onSurface,
                                    unfocusedTextColor = colorScheme.onSurface,
                                    focusedContainerColor = colorScheme.surface,
                                    unfocusedContainerColor = colorScheme.surface
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("test_model_prompt_input")
                            )

                            Spacer(modifier = Modifier.height(8.dp))

                            Button(
                                onClick = {
                                    viewModel.testLocalModel(testModelPromptInput)
                                },
                                enabled = !modelImportState.isTesting && modelImportState.modelState == LiteRtLmEngine.State.READY,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (modelImportState.modelState == LiteRtLmEngine.State.READY) NexorNeonGreen else colorScheme.surfaceVariant,
                                    contentColor = colorScheme.onPrimary,
                                    disabledContainerColor = colorScheme.surfaceVariant,
                                    disabledContentColor = colorScheme.onSurfaceVariant
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("test_model_button")
                            ) {
                                if (modelImportState.isTesting) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        color = colorScheme.onPrimary,
                                        strokeWidth = 2.dp
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Generating on-device…", fontWeight = FontWeight.Bold)
                                } else {
                                    Icon(
                                        Icons.Default.PlayArrow,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = if (modelImportState.modelState == LiteRtLmEngine.State.READY) "Test Model (Local Inference)" else "Import & Load Model to Test",
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            // Test Response Output Card
                            if (modelImportState.testResponse != null) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = colorScheme.onPrimary),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, NexorNeonGreen.copy(alpha = 0.5f)),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                Icons.Default.CheckCircle,
                                                contentDescription = null,
                                                tint = NexorNeonGreen,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "100% On-Device LiteRT-LM Response",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = NexorNeonGreen
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = modelImportState.testResponse ?: "",
                                            fontSize = 12.sp,
                                            color = colorScheme.onSurface,
                                            lineHeight = 18.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Test Connection Button & Indicator
                OutlinedButton(
                    onClick = { viewModel.testAiConnection() },
                    enabled = !isTesting,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colorScheme.primary),
                    modifier = Modifier.fillMaxWidth().testTag("test_ai_connection_button")
                ) {
                    if (isTesting) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), color = colorScheme.primary, strokeWidth = 2.dp)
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
            colors = CardDefaults.cardColors(containerColor = colorScheme.surfaceVariant),
            border = androidx.compose.foundation.BorderStroke(1.dp, colorScheme.outline.copy(alpha = 0.5f)),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.Mic, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "VOICE ACTIVITY GUARD (\"Hey NR\")",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colorScheme.primary,
                                    letterSpacing = 1.sp
                                )
                                Surface(
                                    color = (if (isVoiceServiceRunning) NexorNeonGreen else colorScheme.onSurfaceVariant).copy(alpha = 0.16f),
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = if (isVoiceServiceRunning) "ACTIVE" else "IDLE",
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isVoiceServiceRunning) NexorNeonGreen else colorScheme.onSurfaceVariant,
                                        modifier = Modifier
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                            .testTag("voice_service_status_badge")
                                    )
                                }
                            }
                            Text(
                                text = "Local acoustic VAD pre-trigger -> on-device SpeechRecognizer phrase check (no standby cloud upload)",
                                fontSize = 11.sp,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Switch(
                        checked = settings.wakeWordEnabled,
                        onCheckedChange = { viewModel.updateWakeWordEnabled(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = colorScheme.primary,
                            checkedTrackColor = colorScheme.primary.copy(alpha = 0.3f),
                            uncheckedThumbColor = colorScheme.onSurfaceVariant,
                            uncheckedTrackColor = colorScheme.surface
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
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = "Screen-Off Foreground Guard", fontSize = 13.sp, color = colorScheme.onSurface)
                        Text(
                            text = "Keeps microphone foreground notification active while screen locks (subject to OEM battery rules)",
                            fontSize = 11.sp,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = settings.screenOffListening,
                        onCheckedChange = { viewModel.updateScreenOffListening(it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = colorScheme.primary, checkedTrackColor = colorScheme.primary.copy(alpha = 0.3f))
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedButton(
                    onClick = {
                        try {
                            context.startActivity(viewModel.buildBatteryOptimizationIntent())
                        } catch (_: Exception) {
                            try {
                                context.startActivity(android.content.Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                            } catch (_: Exception) {
                                Toast.makeText(context, "Open Battery settings manually to allow background activity.", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth().testTag("battery_optimization_btn")
                ) {
                    Text(
                        text = if (diagnostics.isBatteryOptimizedIgnored) {
                            "Battery Optimization Unrestricted ✓"
                        } else {
                            "Disable Battery Optimization for Hands-Free"
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (diagnostics.isBatteryOptimizedIgnored) NexorNeonGreen else colorScheme.primary
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "OPPO ColorOS / Android 14+ Tip: Enable 'Allow background activity', enable 'Auto-Launch' if listed, and lock NEXOR in Recents. After reboot, Android requires one tap on the notification or app icon to restart mic listening.",
                    fontSize = 10.sp,
                    color = colorScheme.onSurfaceVariant,
                    lineHeight = 14.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 3. Voice & Human Personality Card
        Card(
            colors = CardDefaults.cardColors(containerColor = colorScheme.surfaceVariant),
            border = androidx.compose.foundation.BorderStroke(1.dp, colorScheme.outline.copy(alpha = 0.5f)),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().testTag("voice_personality_card")
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.RecordVoiceOver, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "VOICE & HUMAN PERSONALITY",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.primary,
                            letterSpacing = 1.sp
                        )
                    }

                    Surface(
                        color = NexorNeonGreen.copy(alpha = 0.15f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = when (settings.ttsProvider.uppercase()) {
                                "ELEVENLABS" -> "ELEVENLABS STREAM"
                                "SARVAM_TTS" -> "SARVAM BULBUL TTS"
                                else -> "ON-DEVICE TTS"
                            },
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = NexorNeonGreen,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // ElevenLabs Neural Voice Configuration
                Surface(
                    color = colorScheme.surface.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(12.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, colorScheme.outline.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Voice Output Engine",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colorScheme.onSurface
                            )
                            Surface(
                                color = colorScheme.primary.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = "Voice ID: ${ElevenLabsTtsEngine.resolveVoiceId(settings.elevenLabsVoiceId)}",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colorScheme.primary,
                                    modifier = Modifier
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                        .testTag("elevenlabs_locked_voice_badge")
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        val ttsProviders = listOf(
                            "ELEVENLABS" to "ElevenLabs Streaming (English & Hindi/Hinglish)",
                            "SARVAM_TTS" to "Sarvam Bulbul TTS (English / Hindi / Bengali)",
                            "ANDROID_TTS" to "On-Device Android TTS (Offline Fallback)"
                        )
                        ttsProviders.forEach { (code, label) ->
                            val isSelected = settings.ttsProvider.equals(code, ignoreCase = true)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { viewModel.updateTtsProvider(code) }
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = isSelected,
                                    onClick = { viewModel.updateTtsProvider(code) },
                                    colors = RadioButtonDefaults.colors(selectedColor = colorScheme.primary)
                                )
                                Text(
                                    text = label,
                                    fontSize = 12.sp,
                                    color = if (isSelected) colorScheme.primary else colorScheme.onSurface
                                )
                            }
                        }

                        if (settings.ttsProvider.equals("ELEVENLABS", ignoreCase = true)) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Multilingual Model",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            val elModels = listOf(
                                ElevenLabsTtsEngine.MODEL_MULTILINGUAL_V2 to "eleven_multilingual_v2 (English & Hindi/Hinglish)",
                                ElevenLabsTtsEngine.MODEL_FLASH_V2_5 to "eleven_flash_v2_5 (Ultra-Low Latency)"
                            )
                            elModels.forEach { (modelCode, modelLabel) ->
                                val isSelected = settings.elevenLabsModelId == modelCode
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { viewModel.updateElevenLabsModelId(modelCode) }
                                        .padding(horizontal = 4.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    RadioButton(
                                        selected = isSelected,
                                        onClick = { viewModel.updateElevenLabsModelId(modelCode) },
                                        colors = RadioButtonDefaults.colors(selectedColor = colorScheme.primary)
                                    )
                                    Text(
                                        text = modelLabel,
                                        fontSize = 11.sp,
                                        color = if (isSelected) colorScheme.primary else colorScheme.onSurface
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedTextField(
                                value = elevenLabsVoiceIdInput,
                                onValueChange = { elevenLabsVoiceIdInput = it },
                                label = { Text("ElevenLabs Voice ID", fontSize = 11.sp) },
                                placeholder = { Text(ElevenLabsTtsEngine.LOCKED_VOICE_ID, fontSize = 11.sp) },
                                singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = colorScheme.primary,
                                    unfocusedBorderColor = colorScheme.outline
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("elevenlabs_voice_id_input")
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Note: Bengali text automatically falls back to Sarvam Bulbul / Android TTS when the selected ElevenLabs voice does not support Bengali.",
                                fontSize = 10.sp,
                                color = colorScheme.onSurfaceVariant
                            )

                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedTextField(
                                value = elevenLabsBackendUrlInput,
                                onValueChange = { elevenLabsBackendUrlInput = it },
                                label = { Text("Netlify / Proxy Function URL (HTTPS)", fontSize = 11.sp) },
                                placeholder = { Text("https://your-site.netlify.app/.netlify/functions/elevenlabs", fontSize = 11.sp) },
                                singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = colorScheme.primary,
                                    unfocusedBorderColor = colorScheme.outline
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("elevenlabs_backend_url_input")
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Security: ELEVENLABS_API_KEY stays exclusively in Netlify / backend environment variables — zero credentials in the APK.",
                                fontSize = 10.sp,
                                color = colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = {
                                        viewModel.updateElevenLabsBackendUrl(elevenLabsBackendUrlInput)
                                        viewModel.updateElevenLabsVoiceId(elevenLabsVoiceIdInput)
                                        Toast.makeText(context, "Saved ElevenLabs Voice & Proxy URL", Toast.LENGTH_SHORT).show()
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = colorScheme.primary,
                                        contentColor = colorScheme.onPrimary
                                    ),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("save_elevenlabs_url_btn")
                                ) {
                                    Text("Save Config", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }

                                OutlinedButton(
                                    onClick = {
                                        viewModel.updateElevenLabsBackendUrl(elevenLabsBackendUrlInput)
                                        viewModel.updateElevenLabsVoiceId(elevenLabsVoiceIdInput)
                                        viewModel.testElevenLabsVoiceConnection(
                                            customBackendUrl = elevenLabsBackendUrlInput,
                                            customModelId = settings.elevenLabsModelId,
                                            customVoiceId = elevenLabsVoiceIdInput
                                        )
                                    },
                                    enabled = !isTestingElevenLabs,
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("test_elevenlabs_voice_btn")
                                ) {
                                    if (isTestingElevenLabs) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(14.dp),
                                            strokeWidth = 2.dp
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Testing…", fontSize = 12.sp)
                                    } else {
                                        Icon(Icons.Default.NetworkCheck, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Test Voice", fontSize = 12.sp)
                                    }
                                }
                            }

                            elevenLabsTestResult?.let { testRes ->
                                Spacer(modifier = Modifier.height(8.dp))
                                Surface(
                                    color = if (testRes.success) NexorNeonGreen.copy(alpha = 0.14f) else NexorCrimson.copy(alpha = 0.14f),
                                    shape = RoundedCornerShape(8.dp),
                                    border = androidx.compose.foundation.BorderStroke(
                                        1.dp,
                                        if (testRes.success) NexorNeonGreen.copy(alpha = 0.5f) else NexorCrimson.copy(alpha = 0.5f)
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("elevenlabs_test_result_banner")
                                ) {
                                    Text(
                                        text = testRes.message,
                                        fontSize = 11.sp,
                                        color = if (testRes.success) NexorNeonGreen else NexorCrimson,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Speaking Speed Slider
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Speech Rate (Delivery Pace)",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = colorScheme.onSurface
                    )
                    Text(
                        text = "${String.format(java.util.Locale.US, "%.2f", settings.speechRate)}x ${if (settings.speechRate in 0.90f..0.94f) "(Natural)" else ""}",
                        fontSize = 12.sp,
                        color = colorScheme.primary
                    )
                }
                Slider(
                    value = settings.speechRate,
                    onValueChange = { viewModel.updateSpeechRate(it) },
                    valueRange = 0.75f..1.4f,
                    colors = SliderDefaults.colors(thumbColor = colorScheme.primary, activeTrackColor = colorScheme.primary),
                    modifier = Modifier.testTag("speech_rate_slider")
                )

                Spacer(modifier = Modifier.height(8.dp))

                // Pitch Slider
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Voice Pitch (Tone Warmth)",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = colorScheme.onSurface
                    )
                    Text(
                        text = "${String.format(java.util.Locale.US, "%.2f", settings.speechPitch)}x ${if (settings.speechPitch in 1.01f..1.03f) "(Warm)" else ""}",
                        fontSize = 12.sp,
                        color = colorScheme.primary
                    )
                }
                Slider(
                    value = settings.speechPitch,
                    onValueChange = { viewModel.updateSpeechPitch(it) },
                    valueRange = 0.8f..1.3f,
                    colors = SliderDefaults.colors(thumbColor = colorScheme.primary, activeTrackColor = colorScheme.primary),
                    modifier = Modifier.testTag("speech_pitch_slider")
                )

                Spacer(modifier = Modifier.height(8.dp))

                // Inter-sentence pause
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Sentence Pause Rhythm",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = colorScheme.onSurface
                    )
                    Text(
                        text = "${settings.sentencePauseMs} ms",
                        fontSize = 12.sp,
                        color = colorScheme.primary
                    )
                }
                Slider(
                    value = settings.sentencePauseMs.toFloat(),
                    onValueChange = { viewModel.updateSentencePauseMs(it.toLong()) },
                    valueRange = 100f..700f,
                    colors = SliderDefaults.colors(thumbColor = colorScheme.primary, activeTrackColor = colorScheme.primary)
                )

                Spacer(modifier = Modifier.height(10.dp))

                // Preferred Response Language selector
                Text(text = "Preferred Response Language", fontSize = 12.sp, color = colorScheme.onSurfaceVariant)
                Spacer(modifier = Modifier.height(4.dp))
                val languages = listOf(
                    "AUTO" to "Auto-Detect (English / Hindi / Bengali)",
                    "en-IN" to "Indian English",
                    "hi-IN" to "Hindi (हिंदी)",
                    "bn-IN" to "Bengali (বাংলা)",
                    "en-US" to "English (US)"
                )
                languages.forEach { (code, label) ->
                    val isSelected = settings.preferredResponseLanguage == code
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                viewModel.updatePreferredResponseLanguage(code)
                                if (code != "AUTO") viewModel.updateTtsLanguage(code)
                            }
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = isSelected,
                            onClick = {
                                viewModel.updatePreferredResponseLanguage(code)
                                if (code != "AUTO") viewModel.updateTtsLanguage(code)
                            },
                            colors = RadioButtonDefaults.colors(selectedColor = colorScheme.primary)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = label,
                            fontSize = 12.sp,
                            color = if (isSelected) colorScheme.primary else colorScheme.onSurface
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Response Style Selector
                Text(text = "Spoken Response Style", fontSize = 12.sp, color = colorScheme.onSurfaceVariant)
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val styles = listOf(
                        "CONCISE" to "Concise",
                        "BALANCED" to "Balanced",
                        "DETAILED" to "Detailed"
                    )
                    styles.forEach { (code, label) ->
                        val isSelected = settings.responseStyle.equals(code, ignoreCase = true)
                        Surface(
                            color = if (isSelected) colorScheme.primary.copy(alpha = 0.18f) else colorScheme.surface,
                            shape = RoundedCornerShape(8.dp),
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                if (isSelected) colorScheme.primary else colorScheme.outline.copy(alpha = 0.5f)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .clickable { viewModel.updateResponseStyle(code) }
                                .testTag("response_style_$code")
                        ) {
                            Text(
                                text = label,
                                fontSize = 11.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                color = if (isSelected) colorScheme.primary else colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Spoken response toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = "Speak Responses Aloud", fontSize = 13.sp, color = colorScheme.onSurface)
                        Text(text = "Use natural Android TTS for voice answers", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = settings.spokenResponseEnabled,
                        onCheckedChange = { viewModel.updateSpokenResponseEnabled(it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = colorScheme.primary, checkedTrackColor = colorScheme.primary.copy(alpha = 0.3f))
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Continuous Conversation toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = "Continuous Conversation Mode", fontSize = 13.sp, color = colorScheme.onSurface)
                        Text(text = "Automatically listens for your follow-up reply 500ms after speaking finishes", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = settings.continuousConversationEnabled,
                        onCheckedChange = { viewModel.updateContinuousConversationEnabled(it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = NexorNeonGreen, checkedTrackColor = NexorNeonGreen.copy(alpha = 0.3f)),
                        modifier = Modifier.testTag("continuous_conversation_toggle")
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Voice Preview & Playback Controls (Play / Pause / Resume / Stop)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            if (assistantStatus.isTtsPaused) {
                                viewModel.resumeSpeaking()
                            } else {
                                viewModel.previewVoice()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = colorScheme.primary, contentColor = colorScheme.onPrimary),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f).testTag("preview_voice_btn")
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (assistantStatus.isTtsPaused) "Resume" else "Play",
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }

                    OutlinedButton(
                        onClick = { viewModel.pauseSpeaking() },
                        enabled = assistantStatus.isTtsSpeaking && !assistantStatus.isTtsPaused,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f).testTag("pause_voice_btn")
                    ) {
                        Icon(Icons.Default.Pause, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(text = "Pause", fontSize = 12.sp)
                    }

                    OutlinedButton(
                        onClick = { viewModel.stopSpeaking() },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = NexorCrimson),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f).testTag("stop_voice_btn")
                    ) {
                        Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(text = "Stop", fontSize = 12.sp)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 4. WhatsApp Automation & Privacy Card
        Card(
            colors = CardDefaults.cardColors(containerColor = colorScheme.surfaceVariant),
            border = androidx.compose.foundation.BorderStroke(1.dp, colorScheme.outline.copy(alpha = 0.5f)),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Security, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "WHATSAPP & PRIVACY",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.primary,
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
                        Text(text = "Read WhatsApp Notifications", fontSize = 13.sp, color = colorScheme.onSurface)
                        Text(text = "Allows voice readout of messages upon request", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = settings.readWhatsAppNotifications,
                        onCheckedChange = { viewModel.updateReadWhatsApp(it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = colorScheme.primary, checkedTrackColor = colorScheme.primary.copy(alpha = 0.3f))
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = "Filter OTPs & Bank Codes", fontSize = 13.sp, color = colorScheme.onSurface)
                        Text(text = "Prevents speaking sensitive financial codes aloud", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = settings.filterOtpNotifications,
                        onCheckedChange = { viewModel.updateFilterOtp(it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = colorScheme.primary, checkedTrackColor = colorScheme.primary.copy(alpha = 0.3f))
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 5. Local Conversation Memory & Privacy Card
        Card(
            colors = CardDefaults.cardColors(containerColor = colorScheme.surfaceVariant),
            border = androidx.compose.foundation.BorderStroke(1.dp, colorScheme.outline.copy(alpha = 0.5f)),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Security, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "LOCAL CONVERSATION MEMORY",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.primary,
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
                        Text(text = "Retain Local Conversation History", fontSize = 13.sp, color = colorScheme.onSurface)
                        Text(text = "Stores conversations locally in Room DB v2 for seamless session context. Zero cloud upload.", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = settings.conversationMemoryEnabled,
                        onCheckedChange = { viewModel.updateConversationMemoryEnabled(it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = colorScheme.primary, checkedTrackColor = colorScheme.primary.copy(alpha = 0.3f)),
                        modifier = Modifier.testTag("conversation_memory_switch")
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedButton(
                    onClick = {
                        viewModel.clearConversationHistory()
                        Toast.makeText(context, "Local conversation history cleared", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = NexorCrimson),
                    modifier = Modifier.fillMaxWidth().testTag("clear_conversation_history_button")
                ) {
                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Clear Conversation History", fontWeight = FontWeight.Bold)
                }

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = "🔒 Privacy Guarantee: Offline AI modes (OFFLINE_GEMMA and OFFLINE_SMART) execute 100% locally. Passwords, auth tokens, and sensitive credentials are never stored in memory.",
                    fontSize = 10.sp,
                    color = colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 5. Product & Build Identity Card
        Card(
            colors = CardDefaults.cardColors(containerColor = colorScheme.surfaceVariant),
            border = androidx.compose.foundation.BorderStroke(1.dp, colorScheme.outline.copy(alpha = 0.5f)),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Info, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "SYSTEM IDENTITY",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.primary,
                        letterSpacing = 1.sp
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(text = "App Name: NEXOR (by NR Group)", fontSize = 12.sp, color = colorScheme.onSurface)
                Text(text = "Target Device: OPPO CPH2667", fontSize = 12.sp, color = colorScheme.onSurfaceVariant)
                Text(text = "Package ID: com.aistudio.nexor.nrgp", fontSize = 12.sp, color = colorScheme.onSurfaceVariant)
                Text(text = "Database Version: 3 (Encrypted Room with MIGRATION_1_2 & MIGRATION_2_3)", fontSize = 12.sp, color = colorScheme.onSurfaceVariant)
                Text(text = "Engine: Multi-Provider + Keyless Live HTTPS Web Search", fontSize = 12.sp, color = NexorNeonGreen)
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}
