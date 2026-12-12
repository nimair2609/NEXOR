package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Brightness4
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import com.example.engine.control.WhatsAppReplyTone
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.ai.GeminiAiEngine
import com.example.engine.ai.LiteRtLmEngine
import com.example.engine.voice.ElevenLabsTtsEngine
import com.example.ui.components.CyberBadge
import com.example.ui.components.CyberCommandCard
import com.example.ui.components.CyberDropdownSelector
import com.example.ui.components.CyberHorizontalDivider
import com.example.ui.components.CyberSectionHeader
import com.example.ui.components.CyberSelectableOptionRow
import com.example.ui.components.cyberOutlinedTextFieldColors
import com.example.ui.theme.NexorAmber
import com.example.ui.theme.NexorCrimson
import com.example.ui.theme.NexorNeonGreen
import com.example.ui.viewmodel.NexorViewModel
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: NexorViewModel,
    onOpenPrivacyDashboard: () -> Unit = {},
    onOpenPhoneCalls: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsState()
    val dialerRoleStatus by viewModel.dialerRoleStatus.collectAsState()
    val callAiUiState by viewModel.callAiUiState.collectAsState()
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
    val androidVoices = remember { viewModel.getAvailableAndroidVoices() }

    val modelPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.importModelFromUri(uri)
        }
    }

    val textFieldColors = cyberOutlinedTextFieldColors()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
                .imePadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            // Header (Borderless)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "COMMAND SETTINGS",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onBackground,
                            letterSpacing = 1.sp
                        )
                        Text(
                            text = "AI engines, theme, voice synthesis & privacy",
                            fontSize = 12.sp,
                            color = colorScheme.onSurfaceVariant,
                            lineHeight = 16.sp
                        )
                    }
                }
                CyberBadge(text = "ONLINE", color = NexorNeonGreen)
            }

            Spacer(modifier = Modifier.height(12.dp))
            CyberHorizontalDivider()
            Spacer(modifier = Modifier.height(12.dp))

            // Appearance & Privacy Section
            CyberCommandCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Brightness4,
                            contentDescription = null,
                            tint = colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Cyber Command Dark Theme",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colorScheme.onSurface
                            )
                            Text(
                                text = if (settings.darkTheme) {
                                    "Pure Black (#000000) & Neon Green active"
                                } else {
                                    "Clean high-contrast light mode active"
                                },
                                fontSize = 11.sp,
                                color = colorScheme.onSurfaceVariant,
                                lineHeight = 15.sp
                            )
                        }
                    }
                    Switch(
                        checked = settings.darkTheme,
                        onCheckedChange = { viewModel.updateDarkTheme(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = colorScheme.onPrimary,
                            checkedTrackColor = colorScheme.primary,
                            uncheckedThumbColor = colorScheme.onSurfaceVariant,
                            uncheckedTrackColor = colorScheme.surfaceVariant
                        ),
                        modifier = Modifier.testTag("dark_theme_switch")
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Button(
                    onClick = onOpenPrivacyDashboard,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colorScheme.primary,
                        contentColor = colorScheme.onPrimary
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("settings_open_privacy_button")
                ) {
                    Icon(Icons.Default.Shield, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Open Privacy & Security Dashboard",
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Phone & Calls • Default Dialer & AI Call Assistant Entry
            CyberCommandCard {
                CyberSectionHeader(
                    title = "PHONE & CALLS • CALL ASSISTANT",
                    icon = Icons.Default.PhoneInTalk,
                    badgeText = if (dialerRoleStatus.isNexorDefaultDialer) "DEFAULT DIALER" else "SYSTEM PHONE",
                    badgeColor = if (dialerRoleStatus.isNexorDefaultDialer) NexorNeonGreen else colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = if (dialerRoleStatus.isNexorDefaultDialer) {
                        "Default Phone App: NEXOR (${dialerRoleStatus.currentDefaultDialerPackage ?: "active"})"
                    } else {
                        "Default Phone App: System Phone (${dialerRoleStatus.currentDefaultDialerPackage ?: "Android default"})"
                    },
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "AI Call Assistant: ${if (callAiUiState.isMasterEnabled) "ON" else "OFF (Default)"} • SIM Audio Feasibility: ${callAiUiState.feasibilityReport.overallTwoWayAiStatus.name}",
                    fontSize = 11.sp,
                    color = colorScheme.onSurfaceVariant,
                    lineHeight = 16.sp
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedButton(
                    onClick = onOpenPhoneCalls,
                    border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.65f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colorScheme.primary),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("settings_open_phone_calls_button")
                ) {
                    Icon(Icons.Default.PhoneInTalk, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Open Phone & Calls", fontWeight = FontWeight.Bold)
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 1. Modular AI Engine Architecture Selector
            CyberCommandCard(isHighlighted = true) {
                CyberSectionHeader(
                    title = "AI ENGINE ARCHITECTURE",
                    icon = Icons.Default.Computer,
                    badgeText = settings.aiProvider.uppercase()
                )

                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Select your primary intelligence engine. Device actions run locally while cloud chat supports Sarvam AI, Firebase Gemini, or private servers.",
                    fontSize = 12.sp,
                    color = colorScheme.onSurfaceVariant,
                    lineHeight = 17.sp
                )

                Spacer(modifier = Modifier.height(12.dp))

                data class AiProviderOption(
                    val id: String,
                    val title: String,
                    val description: String,
                    val badge: String? = null
                )

                val providers = listOf(
                    AiProviderOption(
                        id = "SARVAM",
                        title = "Sarvam AI",
                        description = "Hinglish, Hindi & English natural chat (sarvam-105b) via proxy or encrypted key.",
                        badge = "DEFAULT"
                    ),
                    AiProviderOption(
                        id = "GEMINI",
                        title = "Google Gemini (Firebase AI Logic)",
                        description = "Cloud intelligence via Firebase AI Logic & App Check with zero embedded API key."
                    ),
                    AiProviderOption(
                        id = "OFFLINE_GEMMA",
                        title = "Offline Gemma 3 1B (LiteRT-LM)",
                        description = "On-device neural model (gemma3-1b-it-int4.litertlm) with zero cloud fallback."
                    ),
                    AiProviderOption(
                        id = "OFFLINE_SMART",
                        title = "Offline Smart (Rules & Memory)",
                        description = "Zero cloud or API key. 100% on-device commands, notes, timers & math."
                    ),
                    AiProviderOption(
                        id = "GROQ",
                        title = "Groq Cloud Intelligence",
                        description = "Ultra-fast Llama 3.3 70B inference when explicitly chosen."
                    ),
                    AiProviderOption(
                        id = "LOCAL_SERVER",
                        title = "Self-Hosted Local Server",
                        description = "Connect to Ollama, LM Studio, or vLLM on your local network."
                    ),
                    AiProviderOption(
                        id = "OPENAI_COMPATIBLE",
                        title = "OpenAI Compatible Endpoint",
                        description = "Custom HTTPS endpoint (OpenRouter, DeepSeek, or compatible servers)."
                    )
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    providers.forEach { option ->
                        val isSelected = settings.aiProvider.equals(option.id, ignoreCase = true)
                        CyberSelectableOptionRow(
                            title = option.title,
                            description = option.description,
                            isSelected = isSelected,
                            badgeText = option.badge,
                            testTagName = "ai_provider_option_${option.id.lowercase()}",
                            onClick = {
                                viewModel.updateAiProvider(option.id)
                                viewModel.clearConnectionTestStatus()
                            }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Active Engine Configuration Panel (Borderless)
                when (settings.aiProvider) {
                    "SARVAM" -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("sarvam_engine_panel")
                        ) {
                            CyberSectionHeader(
                                title = "Sarvam AI Configuration",
                                icon = Icons.Default.GraphicEq
                            )
                            Spacer(modifier = Modifier.height(10.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 10.dp)
                                ) {
                                    Text(
                                        text = "Default Engine",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Sarvam AI • Hinglish, Hindi & English",
                                        fontSize = 11.sp,
                                        color = colorScheme.primary
                                    )
                                }
                                CyberBadge(
                                    text = "✓ Default",
                                    color = NexorNeonGreen,
                                    outlined = true,
                                    modifier = Modifier.testTag("sarvam_default_engine_badge")
                                )
                            }

                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Connect via your NEXOR backend URL (keeps SARVAM_API_KEY on server) or enter your Sarvam key below (AES-256 encrypted on device).",
                                fontSize = 11.sp,
                                color = colorScheme.onSurfaceVariant,
                                lineHeight = 16.sp
                            )

                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "Sarvam Model",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(6.dp))

                            // Aligned Equal-Height Model Buttons (functional borders)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(IntrinsicSize.Max),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                val modelChoices = listOf(
                                    Triple("sarvam-105b-conversations", "105B Conversational", "Fast multilingual chat"),
                                    Triple("sarvam-105b", "105B Reasoning", "Deep multi-step logic")
                                )
                                modelChoices.forEach { (modelId, title, subtitle) ->
                                    val selected = sarvamModelInput == modelId
                                    val tileBg by animateColorAsState(
                                        targetValue = if (selected) colorScheme.primary.copy(alpha = 0.14f) else colorScheme.surface,
                                        animationSpec = tween(180),
                                        label = "sarvamModelBg"
                                    )
                                    val tileBorder by animateColorAsState(
                                        targetValue = if (selected) colorScheme.primary else colorScheme.outline.copy(alpha = 0.7f),
                                        animationSpec = tween(180),
                                        label = "sarvamModelBorder"
                                    )
                                    Surface(
                                        color = tileBg,
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(if (selected) 1.4.dp else 1.dp, tileBorder),
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                            .heightIn(min = 58.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable {
                                                sarvamModelInput = modelId
                                                viewModel.updateSarvamModel(modelId)
                                                viewModel.clearConnectionTestStatus()
                                            }
                                            .testTag("sarvam_model_$modelId")
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .padding(horizontal = 10.dp, vertical = 8.dp),
                                            verticalArrangement = Arrangement.Center
                                        ) {
                                            Text(
                                                text = title,
                                                fontSize = 12.sp,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                                color = if (selected) colorScheme.primary else colorScheme.onSurface,
                                                maxLines = 2
                                            )
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = subtitle,
                                                fontSize = 10.sp,
                                                color = colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))
                            OutlinedTextField(
                                value = sarvamBackendUrlInput,
                                onValueChange = { sarvamBackendUrlInput = it },
                                label = { Text("NEXOR Backend Proxy URL (Recommended)") },
                                placeholder = { Text("https://nexor-voice-proxy.onrender.com") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.Public,
                                        contentDescription = null,
                                        tint = colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                singleLine = true,
                                colors = textFieldColors,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Uri,
                                    imeAction = ImeAction.Next
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("sarvam_backend_url_input")
                            )

                            if (settings.elevenLabsBackendUrl.isNotBlank() && sarvamBackendUrlInput.isBlank()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Automatically using Voice proxy URL: ${settings.elevenLabsBackendUrl}",
                                    fontSize = 10.sp,
                                    color = colorScheme.primary
                                )
                            }

                            Spacer(modifier = Modifier.height(10.dp))
                            OutlinedTextField(
                                value = sarvamApiKeyInput,
                                onValueChange = { sarvamApiKeyInput = it },
                                label = { Text("Direct Sarvam API Key (Optional, AES-256)") },
                                placeholder = { Text("sk_… (leave blank when using backend proxy)") },
                                singleLine = true,
                                colors = textFieldColors,
                                visualTransformation = if (showApiKeys) VisualTransformation.None else PasswordVisualTransformation(),
                                trailingIcon = {
                                    IconButton(
                                        onClick = { showApiKeys = !showApiKeys },
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Icon(
                                            imageVector = if (showApiKeys) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                            contentDescription = "Toggle key visibility",
                                            tint = colorScheme.primary
                                        )
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("sarvam_api_key_input")
                            )

                            Spacer(modifier = Modifier.height(12.dp))
                            Button(
                                onClick = {
                                    viewModel.updateSarvamConfig(sarvamModelInput, sarvamBackendUrlInput, sarvamApiKeyInput)
                                    viewModel.clearConnectionTestStatus()
                                    Toast.makeText(context, "Sarvam AI configuration saved", Toast.LENGTH_SHORT).show()
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colorScheme.primary,
                                    contentColor = colorScheme.onPrimary
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("save_sarvam_config_btn")
                            ) {
                                Text("Save Sarvam AI Config", fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    "GROQ" -> {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            CyberSectionHeader(
                                title = "Groq Cloud Configuration",
                                icon = Icons.Default.Cloud,
                                badgeText = "AES-256"
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            OutlinedTextField(
                                value = groqApiKeyInput,
                                onValueChange = { groqApiKeyInput = it },
                                label = { Text("Groq API Key") },
                                placeholder = { Text("gsk_…") },
                                singleLine = true,
                                colors = textFieldColors,
                                visualTransformation = if (showApiKeys) VisualTransformation.None else PasswordVisualTransformation(),
                                trailingIcon = {
                                    IconButton(onClick = { showApiKeys = !showApiKeys }) {
                                        Icon(
                                            imageVector = if (showApiKeys) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                            contentDescription = "Toggle key visibility",
                                            tint = colorScheme.primary
                                        )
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
                                colors = textFieldColors,
                                modifier = Modifier.fillMaxWidth().testTag("groq_model_input")
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Button(
                                onClick = {
                                    viewModel.updateGroqConfig(groqApiKeyInput, groqModelInput)
                                    Toast.makeText(context, "Encrypted Groq configuration saved", Toast.LENGTH_SHORT).show()
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = colorScheme.primary, contentColor = colorScheme.onPrimary),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("save_groq_config_btn")
                            ) {
                                Text("Save Groq Configuration", fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    "LOCAL_SERVER" -> {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            CyberSectionHeader(
                                title = "Local Inference Endpoint",
                                icon = Icons.Default.Computer
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            OutlinedTextField(
                                value = localServerUrlInput,
                                onValueChange = { localServerUrlInput = it },
                                label = { Text("Server Base URL") },
                                placeholder = { Text("http://192.168.1.100:11434/v1") },
                                singleLine = true,
                                colors = textFieldColors,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                                modifier = Modifier.fillMaxWidth().testTag("local_server_url_input")
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedTextField(
                                value = localServerModelInput,
                                onValueChange = { localServerModelInput = it },
                                label = { Text("Model Name") },
                                placeholder = { Text("llama3.2 or mistral") },
                                singleLine = true,
                                colors = textFieldColors,
                                modifier = Modifier.fillMaxWidth().testTag("local_server_model_input")
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Button(
                                onClick = {
                                    viewModel.updateLocalServerConfig(localServerUrlInput, localServerModelInput)
                                    Toast.makeText(context, "Local server settings saved", Toast.LENGTH_SHORT).show()
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = colorScheme.primary, contentColor = colorScheme.onPrimary),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("save_local_server_btn")
                            ) {
                                Text("Save Local Server Config", fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    "GEMINI" -> {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            CyberSectionHeader(
                                title = "Firebase AI Logic • Gemini",
                                icon = Icons.Default.Cloud,
                                badgeText = if (viewModel.appCheckConfigured) "App Check Active" else "App Check Issue",
                                badgeColor = if (viewModel.appCheckConfigured) NexorNeonGreen else NexorCrimson
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Attestation: ${viewModel.appCheckProviderMode}. Gemini runs via Firebase AI SDK with zero embedded API key.",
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
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(IntrinsicSize.Max),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                GeminiAiEngine.SUPPORTED_MODELS.forEach { presetModel ->
                                    val selected = settings.geminiModel == presetModel
                                    Surface(
                                        color = if (selected) colorScheme.primary.copy(alpha = 0.14f) else colorScheme.surface,
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(
                                            1.dp,
                                            if (selected) colorScheme.primary else colorScheme.outline.copy(alpha = 0.7f)
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                            .heightIn(min = 48.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable {
                                                geminiModelInput = presetModel
                                                viewModel.updateGeminiModel(presetModel)
                                                viewModel.clearConnectionTestStatus()
                                                Toast.makeText(context, "Model set to $presetModel", Toast.LENGTH_SHORT).show()
                                            }
                                            .testTag("gemini_preset_$presetModel")
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
                                        ) {
                                            Text(
                                                text = presetModel.removePrefix("gemini-"),
                                                fontSize = 11.sp,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                color = if (selected) colorScheme.primary else colorScheme.onSurface,
                                                textAlign = TextAlign.Center,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            OutlinedTextField(
                                value = geminiModelInput,
                                onValueChange = { geminiModelInput = it },
                                label = { Text("Custom Gemini Model ID") },
                                placeholder = { Text("gemini-3.8-flash") },
                                singleLine = true,
                                colors = textFieldColors,
                                modifier = Modifier.fillMaxWidth().testTag("gemini_model_input")
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Button(
                                onClick = {
                                    viewModel.updateGeminiModel(geminiModelInput)
                                    viewModel.clearConnectionTestStatus()
                                    Toast.makeText(context, "Gemini model updated", Toast.LENGTH_SHORT).show()
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = colorScheme.primary, contentColor = colorScheme.onPrimary),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("save_gemini_model_btn")
                            ) {
                                Text("Apply Gemini Model", fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    "OPENAI_COMPATIBLE" -> {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            CyberSectionHeader(
                                title = "OpenAI-Compatible Endpoint",
                                icon = Icons.Default.Public,
                                badgeText = "HTTPS"
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedButton(
                                onClick = {
                                    openAiBaseUrlInput = "https://api.groq.com/openai/v1"
                                    openAiModelInput = "llama-3.3-70b-versatile"
                                    viewModel.applyGroqPreset(apiKeyInput)
                                    Toast.makeText(context, "Groq Preset (Llama 3.3 70B) applied!", Toast.LENGTH_SHORT).show()
                                },
                                border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.6f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = colorScheme.primary),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("groq_preset_btn")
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
                                colors = textFieldColors,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                                modifier = Modifier.fillMaxWidth().testTag("openai_url_input")
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedTextField(
                                value = openAiModelInput,
                                onValueChange = { openAiModelInput = it },
                                label = { Text("Model Name") },
                                placeholder = { Text("gpt-4o-mini") },
                                singleLine = true,
                                colors = textFieldColors,
                                modifier = Modifier.fillMaxWidth().testTag("openai_model_input")
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedTextField(
                                value = apiKeyInput,
                                onValueChange = { apiKeyInput = it },
                                label = { Text("API Key / Bearer Token") },
                                placeholder = { Text("gsk_… or sk-…") },
                                singleLine = true,
                                colors = textFieldColors,
                                visualTransformation = if (showApiKeys) VisualTransformation.None else PasswordVisualTransformation(),
                                trailingIcon = {
                                    IconButton(onClick = { showApiKeys = !showApiKeys }) {
                                        Icon(
                                            imageVector = if (showApiKeys) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                            contentDescription = "Toggle key visibility",
                                            tint = colorScheme.primary
                                        )
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().testTag("openai_api_key_input")
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Button(
                                onClick = {
                                    viewModel.updateOpenAiConfig(openAiBaseUrlInput, openAiModelInput)
                                    viewModel.updateApiKey(apiKeyInput)
                                    Toast.makeText(context, "Encrypted endpoint settings saved", Toast.LENGTH_SHORT).show()
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = colorScheme.primary, contentColor = colorScheme.onPrimary),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("save_openai_config_btn")
                            ) {
                                Text("Save Endpoint Config", fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    "OFFLINE_GEMMA", "OFFLINE_SMART" -> {
                        Column(modifier = Modifier.fillMaxWidth()) {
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

                            CyberSectionHeader(
                                title = "Gemma 3 1B INT4 (LiteRT-LM)",
                                icon = Icons.Default.Computer,
                                badgeText = badgeText,
                                badgeColor = badgeColor
                            )

                            Spacer(modifier = Modifier.height(10.dp))

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                TelemetryRow(
                                    label = "Model File",
                                    value = modelImportState.modelFileName ?: "gemma3-1b-it-int4.litertlm",
                                    valueColor = if (modelImportState.modelFileName != null) colorScheme.onSurface else NexorCrimson
                                )
                                modelImportState.modelFilePath?.let { path ->
                                    Text("Destination Path:", fontSize = 10.sp, color = colorScheme.onSurfaceVariant)
                                    Text(path, fontSize = 10.sp, color = colorScheme.primary)
                                }
                                modelImportState.sourceUri?.let { uri ->
                                    Text("Source URI (SAF):", fontSize = 10.sp, color = colorScheme.onSurfaceVariant)
                                    Text(uri, fontSize = 10.sp, color = colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                if (modelImportState.modelFileSizeBytes > 0L) {
                                    TelemetryRow(
                                        label = "Exact Size",
                                        value = "${modelImportState.modelFileSizeBytes} bytes (${String.format(Locale.US, "%.1f MB", modelImportState.modelFileSizeBytes / (1024.0 * 1024.0))})"
                                    )
                                }
                                modelImportState.modelSha256?.let { sha ->
                                    TelemetryRow("SHA-256 Digest", "Verified Match", NexorNeonGreen)
                                    Text(sha, fontSize = 9.sp, fontFamily = FontFamily.Monospace, color = colorScheme.onSurfaceVariant)
                                }
                                modelImportState.modelInfoSummary?.let { info ->
                                    Text("Container Metadata:", fontSize = 10.sp, color = colorScheme.onSurfaceVariant)
                                    Text(info, fontSize = 10.sp, color = colorScheme.primary)
                                }
                                TelemetryRow("Inference Runtime", "LiteRT-LM 0.18.0 (CPU)", NexorNeonGreen)
                            }
                            CyberHorizontalDivider()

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
                                    trackColor = colorScheme.surface
                                )
                            }

                            if (modelImportState.errorMessage != null) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(2.5.dp)
                                            .height(36.dp)
                                            .background(NexorCrimson)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Default.Info, contentDescription = null, tint = NexorCrimson, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Verification / Load Diagnostic", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = NexorCrimson)
                                        }
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(modelImportState.errorMessage ?: "", fontSize = 11.sp, color = colorScheme.onSurface, lineHeight = 16.sp)
                                        if (!modelImportState.technicalDetails.isNullOrBlank()) {
                                            Spacer(modifier = Modifier.height(6.dp))
                                            Text("Native Trace / Root Cause:", fontSize = 10.sp, color = colorScheme.onSurfaceVariant)
                                            Text(modelImportState.technicalDetails ?: "", fontSize = 9.sp, color = colorScheme.onSurfaceVariant, maxLines = 6)
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))
                            Button(
                                onClick = { modelPickerLauncher.launch(arrayOf("*/*")) },
                                enabled = !modelImportState.isImporting,
                                colors = ButtonDefaults.buttonColors(containerColor = colorScheme.primary, contentColor = colorScheme.onPrimary),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("import_model_button")
                            ) {
                                if (modelImportState.isImporting) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), color = colorScheme.onPrimary, strokeWidth = 2.dp)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Importing Model…", fontWeight = FontWeight.Bold)
                                } else {
                                    Icon(Icons.Default.Folder, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = if (modelImportState.modelFileName != null) "Import New Model (.litertlm)" else "Import Model (.litertlm)",
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            Text(
                                text = "Select your downloaded gemma3-1b-it-int4.litertlm file via Android Storage Access Framework.",
                                fontSize = 10.sp,
                                color = colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 6.dp),
                                lineHeight = 14.sp
                            )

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
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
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
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                    ) {
                                        Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Delete Model", fontSize = 11.sp)
                                    }
                                }
                            }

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
                                colors = textFieldColors,
                                modifier = Modifier.fillMaxWidth().testTag("test_model_prompt_input")
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Button(
                                onClick = { viewModel.testLocalModel(testModelPromptInput) },
                                enabled = !modelImportState.isTesting && modelImportState.modelState == LiteRtLmEngine.State.READY,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (modelImportState.modelState == LiteRtLmEngine.State.READY) NexorNeonGreen else colorScheme.surfaceVariant,
                                    contentColor = colorScheme.onPrimary,
                                    disabledContainerColor = colorScheme.surface,
                                    disabledContentColor = colorScheme.onSurfaceVariant
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("test_model_button")
                            ) {
                                if (modelImportState.isTesting) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), color = colorScheme.onPrimary, strokeWidth = 2.dp)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Generating on-device…", fontWeight = FontWeight.Bold)
                                } else {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = if (modelImportState.modelState == LiteRtLmEngine.State.READY) "Test Model (Local Inference)" else "Import & Load Model to Test",
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            if (modelImportState.testResponse != null) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(2.5.dp)
                                            .height(36.dp)
                                            .background(NexorNeonGreen)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = NexorNeonGreen, modifier = Modifier.size(14.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("100% On-Device LiteRT-LM Response", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = NexorNeonGreen)
                                        }
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(modelImportState.testResponse ?: "", fontSize = 12.sp, color = colorScheme.onSurface, lineHeight = 18.sp)
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedButton(
                    onClick = { viewModel.testAiConnection() },
                    enabled = !isTesting,
                    border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.65f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colorScheme.primary),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("test_ai_connection_button")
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

            Spacer(modifier = Modifier.height(16.dp))

            // 2. Wake Word Engine Card
            CyberCommandCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.Mic, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(18.dp))
                            Text(
                                text = "VOICE ACTIVITY GUARD",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.primary,
                                letterSpacing = 0.8.sp,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            CyberBadge(
                                text = if (isVoiceServiceRunning) "ACTIVE" else "IDLE",
                                color = if (isVoiceServiceRunning) NexorNeonGreen else colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("voice_service_status_badge")
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "\"Hey NR\" local acoustic VAD pre-trigger -> on-device SpeechRecognizer check (zero standby upload)",
                            fontSize = 11.sp,
                            color = colorScheme.onSurfaceVariant,
                            lineHeight = 16.sp
                        )
                    }
                    Switch(
                        checked = settings.wakeWordEnabled,
                        onCheckedChange = { viewModel.updateWakeWordEnabled(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = colorScheme.onPrimary,
                            checkedTrackColor = colorScheme.primary
                        ),
                        modifier = Modifier.testTag("wake_word_switch")
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = colorScheme.outline.copy(alpha = 0.4f))
                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 10.dp)
                    ) {
                        Text(text = "Screen-Off Foreground Guard", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = colorScheme.onSurface)
                        Text(
                            text = "Keeps microphone foreground notification active while screen locks (subject to OEM battery rules)",
                            fontSize = 11.sp,
                            color = colorScheme.onSurfaceVariant,
                            lineHeight = 15.sp
                        )
                    }
                    Switch(
                        checked = settings.screenOffListening,
                        onCheckedChange = { viewModel.updateScreenOffListening(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = colorScheme.onPrimary,
                            checkedTrackColor = colorScheme.primary
                        )
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedButton(
                    onClick = {
                        try {
                            context.startActivity(viewModel.buildBatteryOptimizationIntent())
                        } catch (_: Exception) {
                            try {
                                context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                            } catch (_: Exception) {
                                Toast.makeText(context, "Open Battery settings manually to allow background activity.", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    border = BorderStroke(1.dp, (if (diagnostics.isBatteryOptimizedIgnored) NexorNeonGreen else colorScheme.primary).copy(alpha = 0.6f)),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("battery_optimization_btn")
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
                    text = "OPPO ColorOS / Android 14+ Tip: Enable 'Allow background activity', enable 'Auto-Launch' if listed, and lock NEXOR in Recents.",
                    fontSize = 10.sp,
                    color = colorScheme.onSurfaceVariant,
                    lineHeight = 14.sp
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 3. Voice & Human Personality Card
            CyberCommandCard(modifier = Modifier.testTag("voice_personality_card")) {
                CyberSectionHeader(
                    title = "VOICE & HUMAN PERSONALITY",
                    icon = Icons.Default.RecordVoiceOver,
                    badgeText = when (settings.ttsProvider.uppercase()) {
                        "ELEVENLABS" -> "ELEVENLABS STREAM"
                        "SARVAM_TTS" -> "SARVAM BULBUL TTS"
                        else -> "ON-DEVICE TTS"
                    },
                    badgeColor = NexorNeonGreen
                )

                Spacer(modifier = Modifier.height(14.dp))

                // Voice Output Engine Selector (Borderless)
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Voice Output Engine",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 8.dp)
                        )
                        CyberBadge(
                            text = "ID: ${ElevenLabsTtsEngine.resolveVoiceId(settings.elevenLabsVoiceId).take(10)}…",
                            color = colorScheme.primary,
                            modifier = Modifier.testTag("elevenlabs_locked_voice_badge")
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    val ttsProviders = listOf(
                        Triple("ELEVENLABS", "ElevenLabs Streaming", "Natural neural voice (English & Hindi/Hinglish)"),
                        Triple("SARVAM_TTS", "Sarvam Bulbul TTS", "Indian multilingual fallback (English / Hindi / Bengali)"),
                        Triple("ANDROID_TTS", "On-Device Android TTS", "Offline system voice fallback with zero network use")
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ttsProviders.forEach { (code, title, subtitle) ->
                            val isSelected = settings.ttsProvider.equals(code, ignoreCase = true)
                            CyberSelectableOptionRow(
                                title = title,
                                description = subtitle,
                                isSelected = isSelected,
                                testTagName = "tts_provider_${code.lowercase()}",
                                onClick = { viewModel.updateTtsProvider(code) }
                            )
                        }
                    }

                    if (settings.ttsProvider.equals("ELEVENLABS", ignoreCase = true)) {
                        Spacer(modifier = Modifier.height(12.dp))
                        CyberDropdownSelector(
                            label = "Multilingual Voice Model",
                            selectedValue = settings.elevenLabsModelId,
                            options = listOf(
                                ElevenLabsTtsEngine.MODEL_MULTILINGUAL_V2 to "eleven_multilingual_v2 (English & Hindi/Hinglish)",
                                ElevenLabsTtsEngine.MODEL_FLASH_V2_5 to "eleven_flash_v2_5 (Ultra-Low Latency)"
                            ),
                            onOptionSelected = { viewModel.updateElevenLabsModelId(it) },
                            anchorTestTag = "elevenlabs_model_dropdown"
                        )

                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedTextField(
                            value = elevenLabsVoiceIdInput,
                            onValueChange = { elevenLabsVoiceIdInput = it },
                            label = { Text("ElevenLabs Voice ID") },
                            placeholder = { Text(ElevenLabsTtsEngine.LOCKED_VOICE_ID) },
                            singleLine = true,
                            colors = textFieldColors,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("elevenlabs_voice_id_input")
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Bengali responses automatically fall back to Sarvam Bulbul / Android TTS when needed.",
                            fontSize = 10.sp,
                            color = colorScheme.onSurfaceVariant
                        )

                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedTextField(
                            value = elevenLabsBackendUrlInput,
                            onValueChange = { elevenLabsBackendUrlInput = it },
                            label = { Text("Netlify / Proxy Function URL (HTTPS)") },
                            placeholder = { Text("https://your-site.netlify.app/.netlify/functions/elevenlabs") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Link,
                                    contentDescription = null,
                                    tint = colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            singleLine = true,
                            colors = textFieldColors,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("elevenlabs_backend_url_input")
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Security: ELEVENLABS_API_KEY remains strictly in server/Netlify environment variables.",
                            fontSize = 10.sp,
                            color = colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(10.dp))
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
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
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
                                border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.65f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = colorScheme.primary),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("test_elevenlabs_voice_btn")
                            ) {
                                if (isTestingElevenLabs) {
                                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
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
                                color = (if (testRes.success) NexorNeonGreen else NexorCrimson).copy(alpha = 0.14f),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(
                                    1.dp,
                                    (if (testRes.success) NexorNeonGreen else NexorCrimson).copy(alpha = 0.55f)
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

                if (settings.ttsProvider.equals("ANDROID_TTS", ignoreCase = true)) {
                    Spacer(modifier = Modifier.height(14.dp))
                    CyberSectionHeader(
                        title = "Android Voice Settings (NekoSpeak / System)",
                        icon = Icons.Default.RecordVoiceOver,
                        badgeText = "${androidVoices.size} Voices Available"
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Select your preferred installed system voice (such as NekoSpeak male voice). NEXOR will use it for all offline speech.",
                        fontSize = 11.sp,
                        color = colorScheme.onSurfaceVariant,
                        lineHeight = 16.sp
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    var voiceInput by remember(settings.ttsVoiceName) { mutableStateOf(settings.ttsVoiceName) }
                    OutlinedTextField(
                        value = voiceInput,
                        onValueChange = { 
                            voiceInput = it
                            viewModel.updateTtsVoiceName(it)
                        },
                        label = { Text("Selected Voice Identifier / Name") },
                        placeholder = { Text("e.g. NekoSpeak Male or en-in-x-...-local") },
                        singleLine = true,
                        colors = textFieldColors,
                        modifier = Modifier.fillMaxWidth().testTag("android_voice_name_input")
                    )

                    if (androidVoices.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Discovered system voices (${androidVoices.size}):",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            androidVoices.take(12).forEach { v ->
                                val isChosen = voiceInput.equals(v.name, ignoreCase = true)
                                Surface(
                                    color = if (isChosen) colorScheme.primary.copy(alpha = 0.2f) else colorScheme.surface,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, if (isChosen) colorScheme.primary else colorScheme.outline.copy(alpha = 0.5f)),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            voiceInput = v.name
                                            viewModel.updateTtsVoiceName(v.name)
                                            Toast.makeText(context, "Selected voice: ${v.name}", Toast.LENGTH_SHORT).show()
                                        }
                                        .padding(horizontal = 8.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = "${v.name.take(28)} (${v.locale})",
                                        fontSize = 10.sp,
                                        color = if (isChosen) colorScheme.primary else colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = {
                            viewModel.previewVoice("Namaste! This is a test of your selected Android voice.")
                            Toast.makeText(context, "Testing Android voice preview...", Toast.LENGTH_SHORT).show()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = colorScheme.primary, contentColor = colorScheme.onPrimary),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("test_android_voice_btn")
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Test Selected Android Voice", fontWeight = FontWeight.Bold)
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Sliders
                SliderSettingRow(
                    label = "Speech Rate (Delivery Pace)",
                    valueLabel = "${String.format(Locale.US, "%.2f", settings.speechRate)}x${if (settings.speechRate in 0.90f..0.94f) " (Natural)" else ""}"
                )
                Slider(
                    value = settings.speechRate,
                    onValueChange = { viewModel.updateSpeechRate(it) },
                    valueRange = 0.75f..1.4f,
                    colors = SliderDefaults.colors(
                        thumbColor = colorScheme.primary,
                        activeTrackColor = colorScheme.primary,
                        inactiveTrackColor = colorScheme.outline.copy(alpha = 0.5f)
                    ),
                    modifier = Modifier.testTag("speech_rate_slider")
                )

                Spacer(modifier = Modifier.height(6.dp))

                SliderSettingRow(
                    label = "Voice Pitch (Tone Warmth)",
                    valueLabel = "${String.format(Locale.US, "%.2f", settings.speechPitch)}x${if (settings.speechPitch in 1.01f..1.03f) " (Warm)" else ""}"
                )
                Slider(
                    value = settings.speechPitch,
                    onValueChange = { viewModel.updateSpeechPitch(it) },
                    valueRange = 0.8f..1.3f,
                    colors = SliderDefaults.colors(
                        thumbColor = colorScheme.primary,
                        activeTrackColor = colorScheme.primary,
                        inactiveTrackColor = colorScheme.outline.copy(alpha = 0.5f)
                    ),
                    modifier = Modifier.testTag("speech_pitch_slider")
                )

                Spacer(modifier = Modifier.height(6.dp))

                SliderSettingRow(
                    label = "Sentence Pause Rhythm",
                    valueLabel = "${settings.sentencePauseMs} ms"
                )
                Slider(
                    value = settings.sentencePauseMs.toFloat(),
                    onValueChange = { viewModel.updateSentencePauseMs(it.toLong()) },
                    valueRange = 100f..700f,
                    colors = SliderDefaults.colors(
                        thumbColor = colorScheme.primary,
                        activeTrackColor = colorScheme.primary,
                        inactiveTrackColor = colorScheme.outline.copy(alpha = 0.5f)
                    )
                )

                Spacer(modifier = Modifier.height(10.dp))

                // Full-Width Readable Preferred Language Dropdown
                CyberDropdownSelector(
                    label = "Preferred Response Language",
                    selectedValue = settings.preferredResponseLanguage,
                    options = listOf(
                        "AUTO" to "Auto-Detect (English / Hindi / Bengali)",
                        "en-IN" to "Indian English (en-IN)",
                        "hi-IN" to "Hindi (हिंदी)",
                        "bn-IN" to "Bengali (বাংলা)",
                        "en-US" to "English (US)"
                    ),
                    onOptionSelected = { code ->
                        viewModel.updatePreferredResponseLanguage(code)
                        if (code != "AUTO") viewModel.updateTtsLanguage(code)
                    },
                    anchorTestTag = "preferred_language_dropdown"
                )

                Spacer(modifier = Modifier.height(14.dp))

                // Response Style Selector (Aligned Equal Height Buttons)
                Text(
                    text = "Spoken Response Style",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Max),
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
                            color = if (isSelected) colorScheme.primary.copy(alpha = 0.14f) else colorScheme.surface,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(
                                if (isSelected) 1.3.dp else 1.dp,
                                if (isSelected) colorScheme.primary else colorScheme.outline.copy(alpha = 0.55f)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { viewModel.updateResponseStyle(code) }
                                .testTag("response_style_$code")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 12.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) colorScheme.primary else colorScheme.onSurface,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 10.dp)
                    ) {
                        Text(text = "Speak Responses Aloud", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = colorScheme.onSurface)
                        Text(text = "Read assistant replies automatically", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = settings.spokenResponseEnabled,
                        onCheckedChange = { viewModel.updateSpokenResponseEnabled(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = colorScheme.onPrimary,
                            checkedTrackColor = colorScheme.primary
                        )
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 10.dp)
                    ) {
                        Text(text = "Continuous Conversation Mode", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = colorScheme.onSurface)
                        Text(
                            text = "Automatically listens for your follow-up reply 500ms after speaking finishes",
                            fontSize = 11.sp,
                            color = colorScheme.onSurfaceVariant,
                            lineHeight = 15.sp
                        )
                    }
                    Switch(
                        checked = settings.continuousConversationEnabled,
                        onCheckedChange = { viewModel.updateContinuousConversationEnabled(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = colorScheme.onPrimary,
                            checkedTrackColor = NexorNeonGreen
                        ),
                        modifier = Modifier.testTag("continuous_conversation_toggle")
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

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
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colorScheme.primary,
                            contentColor = colorScheme.onPrimary
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("preview_voice_btn")
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (assistantStatus.isTtsPaused) "Resume" else "Play",
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            maxLines = 1
                        )
                    }

                    OutlinedButton(
                        onClick = { viewModel.pauseSpeaking() },
                        enabled = assistantStatus.isTtsSpeaking && !assistantStatus.isTtsPaused,
                        border = BorderStroke(1.dp, colorScheme.outline),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("pause_voice_btn")
                    ) {
                        Icon(Icons.Default.Pause, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(text = "Pause", fontSize = 12.sp, maxLines = 1)
                    }

                    OutlinedButton(
                        onClick = { viewModel.stopSpeaking() },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = NexorCrimson),
                        border = BorderStroke(1.dp, NexorCrimson.copy(alpha = 0.55f)),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("stop_voice_btn")
                    ) {
                        Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(text = "Stop", fontSize = 12.sp, maxLines = 1)
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 3B. Emotional Personality & Robot Avatar Card
            CyberCommandCard(modifier = Modifier.testTag("emotional_personality_card")) {
                CyberSectionHeader(
                    title = "EMOTIONAL PERSONALITY & ROBOT AVATAR",
                    icon = Icons.Default.AutoAwesome,
                    badgeText = "LIVE EMOTION AI",
                    badgeColor = NexorNeonGreen
                )

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(text = "Emotional Robot Avatar", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = colorScheme.onSurface)
                        Text(text = "Display animated white robot assistant face with glowing cyan eyes", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = settings.emotionalAvatarEnabled,
                        onCheckedChange = { viewModel.updateEmotionalPersonality(avatarEnabled = it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = colorScheme.onPrimary, checkedTrackColor = colorScheme.primary),
                        modifier = Modifier.testTag("switch_emotional_avatar")
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(text = "Dynamic Facial Expressions", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = colorScheme.onSurface)
                        Text(text = "Change robot eye shapes based on sentiment (Happy, Sad, Angry, Surprised)", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = settings.facialExpressionsEnabled,
                        onCheckedChange = { viewModel.updateEmotionalPersonality(facialExpressions = it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = colorScheme.onPrimary, checkedTrackColor = colorScheme.primary),
                        modifier = Modifier.testTag("switch_facial_expressions")
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(text = "Emotional Voice Modulation", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = colorScheme.onSurface)
                        Text(text = "Adjust pitch and speech delivery pace dynamically for empathy", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = settings.emotionalVoiceEnabled,
                        onCheckedChange = { viewModel.updateEmotionalPersonality(emotionalVoice = it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = colorScheme.onPrimary, checkedTrackColor = colorScheme.primary),
                        modifier = Modifier.testTag("switch_emotional_voice")
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(text = "Auto Emotional Reactions", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = colorScheme.onSurface)
                        Text(text = "Automatically analyze user messages and express empathetic reactions", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = settings.autoEmotionalReactionsEnabled,
                        onCheckedChange = { viewModel.updateEmotionalPersonality(autoReactions = it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = colorScheme.onPrimary, checkedTrackColor = colorScheme.primary),
                        modifier = Modifier.testTag("switch_auto_emotional_reactions")
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(text = "Speaking Pulse & Bobbing Animation", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = colorScheme.onSurface)
                        Text(text = "Animate robot floating bob and speech audio wave pulse", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = settings.speakingAnimationEnabled,
                        onCheckedChange = { viewModel.updateEmotionalPersonality(speakingAnimation = it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = colorScheme.onPrimary, checkedTrackColor = colorScheme.primary),
                        modifier = Modifier.testTag("switch_speaking_animation")
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                CyberDropdownSelector(
                    label = "Emotion Intensity",
                    selectedValue = settings.emotionIntensity,
                    options = listOf(
                        "LOW" to "Low (Subtle expressions)",
                        "MEDIUM" to "Medium (Standard expression)",
                        "HIGH" to "High (Expressive & Energetic)"
                    ),
                    onOptionSelected = { viewModel.updateEmotionalPersonality(intensity = it) },
                    anchorTestTag = "emotion_intensity_dropdown"
                )

                Spacer(modifier = Modifier.height(12.dp))

                CyberDropdownSelector(
                    label = "Personality Style",
                    selectedValue = settings.personalityStyle,
                    options = listOf(
                        "BALANCED" to "Balanced (Jarvis / Professional & Warm)",
                        "FRIENDLY" to "Friendly (Caring & Supportive)",
                        "PLAYFUL" to "Playful (Witty & Humorous)",
                        "PROFESSIONAL" to "Professional (Precise & Direct)"
                    ),
                    onOptionSelected = { viewModel.updateEmotionalPersonality(style = it) },
                    anchorTestTag = "personality_style_dropdown"
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 4. WhatsApp Automation & Privacy Card
            CyberCommandCard {
                CyberSectionHeader(
                    title = "WHATSAPP & PRIVACY",
                    icon = Icons.Default.Security
                )

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 10.dp)
                    ) {
                        Text(text = "Read WhatsApp Notifications", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = colorScheme.onSurface)
                        Text(text = "Allows voice readout of messages upon request", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = settings.readWhatsAppNotifications,
                        onCheckedChange = { viewModel.updateReadWhatsApp(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = colorScheme.onPrimary,
                            checkedTrackColor = colorScheme.primary
                        )
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 10.dp)
                    ) {
                        Text(text = "Filter OTPs & Bank Codes", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = colorScheme.onSurface)
                        Text(text = "Prevents speaking sensitive financial codes aloud", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = settings.filterOtpNotifications,
                        onCheckedChange = { viewModel.updateFilterOtp(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = colorScheme.onPrimary,
                            checkedTrackColor = colorScheme.primary
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 5. Local Conversation Memory & Privacy Card
            CyberCommandCard {
                CyberSectionHeader(
                    title = "LOCAL CONVERSATION MEMORY",
                    icon = Icons.Default.Security,
                    badgeText = if (settings.conversationMemoryEnabled) "ENABLED" else "OFF",
                    badgeColor = if (settings.conversationMemoryEnabled) NexorNeonGreen else colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 10.dp)
                    ) {
                        Text(text = "Retain Local Conversation History", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = colorScheme.onSurface)
                        Text(
                            text = "Stores conversations locally in encrypted Room DB for seamless session context.",
                            fontSize = 11.sp,
                            color = colorScheme.onSurfaceVariant,
                            lineHeight = 15.sp
                        )
                    }
                    Switch(
                        checked = settings.conversationMemoryEnabled,
                        onCheckedChange = { viewModel.updateConversationMemoryEnabled(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = colorScheme.onPrimary,
                            checkedTrackColor = colorScheme.primary
                        ),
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
                    border = BorderStroke(1.dp, NexorCrimson.copy(alpha = 0.55f)),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("clear_conversation_history_button")
                ) {
                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Clear Conversation History", fontWeight = FontWeight.Bold)
                }

                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Privacy Guarantee: Offline AI modes (OFFLINE_GEMMA and OFFLINE_SMART) execute 100% locally.",
                    fontSize = 10.sp,
                    color = colorScheme.onSurfaceVariant,
                    lineHeight = 14.sp
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 5B. NEXOR 2.1 Personal Companion & Emotional Mentor Settings
            Box(modifier = Modifier.fillMaxWidth().testTag("companion_mentor_settings_panel")) {
            CyberCommandCard {
                CyberSectionHeader(
                    title = "PERSONAL COMPANION & MENTOR",
                    icon = Icons.Default.AutoAwesome,
                    badgeText = if (settings.proactiveConversationsEnabled) "PROACTIVE" else "MANUAL",
                    badgeColor = if (settings.proactiveConversationsEnabled) NexorNeonGreen else colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text("Proactive Conversations", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = colorScheme.onSurface)
                        Text("NEXOR occasionally initiates curious topics or check-ins without repeating old prompts.", fontSize = 11.sp, color = colorScheme.onSurfaceVariant, lineHeight = 15.sp)
                    }
                    Switch(
                        checked = settings.proactiveConversationsEnabled,
                        onCheckedChange = { viewModel.updateProactiveConversationsEnabled(it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = colorScheme.onPrimary, checkedTrackColor = colorScheme.primary),
                        modifier = Modifier.testTag("proactive_conversations_switch")
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text("Initiation Frequency", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurfaceVariant)
                Spacer(modifier = Modifier.height(6.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("RARE" to "Rare", "OCCASIONAL" to "Occasional", "REGULAR" to "Regular").forEach { (freq, label) ->
                        val sel = settings.proactiveFrequency.equals(freq, ignoreCase = true)
                        Surface(
                            color = if (sel) colorScheme.primary.copy(alpha = 0.16f) else colorScheme.surface,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, if (sel) colorScheme.primary else colorScheme.outline.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 42.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { viewModel.updateProactiveFrequency(freq) }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(label, fontSize = 12.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal, color = if (sel) colorScheme.primary else colorScheme.onSurface)
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text("Quiet Hours (${String.format(Locale.US, "%02d:00", settings.quietHoursStartHour)} – ${String.format(Locale.US, "%02d:00", settings.quietHoursEndHour)})", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = colorScheme.onSurface)
                        Text("Never interrupt during sleep or quiet hours.", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = settings.quietHoursEnabled,
                        onCheckedChange = { viewModel.updateQuietHoursEnabled(it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = colorScheme.onPrimary, checkedTrackColor = colorScheme.primary),
                        modifier = Modifier.testTag("quiet_hours_switch")
                    )
                }

                if (settings.quietHoursEnabled) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                val nextStart = (settings.quietHoursStartHour + 1) % 24
                                viewModel.updateQuietHoursRange(nextStart, settings.quietHoursEndHour)
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 42.dp)
                        ) {
                            Text("Start: ${String.format(Locale.US, "%02d:00", settings.quietHoursStartHour)}", fontSize = 11.sp)
                        }
                        OutlinedButton(
                            onClick = {
                                val nextEnd = (settings.quietHoursEndHour + 1) % 24
                                viewModel.updateQuietHoursRange(settings.quietHoursStartHour, nextEnd)
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 42.dp)
                        ) {
                            Text("End: ${String.format(Locale.US, "%02d:00", settings.quietHoursEndHour)}", fontSize = 11.sp)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Text("Preferred Curiosity Topics", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurfaceVariant)
                Spacer(modifier = Modifier.height(6.dp))
                val activeTopics = settings.proactiveTopics.split(",").map { it.trim() }.filter { it.isNotBlank() }.toSet()
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("Space", "Science", "Nature", "Tech", "Life", "Humor").forEach { topic ->
                        val isSel = activeTopics.any { it.equals(topic, ignoreCase = true) }
                        Surface(
                            color = if (isSel) NexorNeonGreen.copy(alpha = 0.16f) else colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, if (isSel) NexorNeonGreen else colorScheme.outline.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    val updated = if (isSel && activeTopics.size > 1) {
                                        activeTopics.filterNot { it.equals(topic, ignoreCase = true) }
                                    } else {
                                        (activeTopics + topic).distinct()
                                    }
                                    viewModel.updateProactiveTopics(updated.joinToString(","))
                                }
                        ) {
                            Text(
                                text = topic,
                                fontSize = 11.sp,
                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                                color = if (isSel) NexorNeonGreen else colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text("Speak Proactive Prompts", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = colorScheme.onSurface)
                        Text("ON = Voice + Text • OFF = Quiet Text card only", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = settings.proactiveDeliveryMode == "VOICE_AND_TEXT",
                        onCheckedChange = { enabled ->
                            viewModel.updateProactiveDeliveryMode(if (enabled) "VOICE_AND_TEXT" else "TEXT")
                        },
                        colors = SwitchDefaults.colors(checkedThumbColor = colorScheme.onPrimary, checkedTrackColor = colorScheme.primary)
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text("Allow Interrupting Music", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = colorScheme.onSurface)
                        Text("Disabled by default so music & calls stay undisturbed.", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = settings.proactiveAllowMusicInterrupt,
                        onCheckedChange = { viewModel.updateProactiveAllowMusicInterrupt(it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = colorScheme.onPrimary, checkedTrackColor = colorScheme.primary)
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text("Emotional Mentor Mode", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = colorScheme.onSurface)
                        Text("Uses multiple conversational cues with tentative supportive guidance. Never diagnoses.", fontSize = 11.sp, color = colorScheme.onSurfaceVariant, lineHeight = 15.sp)
                    }
                    Switch(
                        checked = settings.emotionalAnalysisEnabled,
                        onCheckedChange = { viewModel.updateEmotionalAnalysisEnabled(it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = colorScheme.onPrimary, checkedTrackColor = NexorNeonGreen),
                        modifier = Modifier.testTag("emotional_analysis_switch")
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text("Acoustic Voice Tone Cues", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = colorScheme.onSurface)
                        Text("Opt-in local energy variation hint during speech input (off by default).", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = settings.voiceToneCuesEnabled,
                        onCheckedChange = { viewModel.updateVoiceToneCuesEnabled(it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = colorScheme.onPrimary, checkedTrackColor = colorScheme.primary)
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                Text("Default WhatsApp Reply Personality", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurfaceVariant)
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        WhatsAppReplyTone.FRIENDLY,
                        WhatsAppReplyTone.CASUAL,
                        WhatsAppReplyTone.HINGLISH,
                        WhatsAppReplyTone.PROFESSIONAL,
                        WhatsAppReplyTone.FUNNY,
                        WhatsAppReplyTone.CARING
                    ).forEach { tone ->
                        val sel = settings.preferredWhatsappReplyTone.equals(tone.name, ignoreCase = true)
                        Surface(
                            color = if (sel) colorScheme.primary.copy(alpha = 0.16f) else colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, if (sel) colorScheme.primary else colorScheme.outline.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { viewModel.updatePreferredWhatsappReplyTone(tone.name) }
                        ) {
                            Text(
                                text = tone.label,
                                fontSize = 11.sp,
                                fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                                color = if (sel) colorScheme.primary else colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                OutlinedButton(
                    onClick = {
                        viewModel.triggerProactiveCheckIn(manual = true)
                        Toast.makeText(context, "Proactive spark triggered for Boss", Toast.LENGTH_SHORT).show()
                    },
                    border = BorderStroke(1.dp, NexorNeonGreen.copy(alpha = 0.65f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = NexorNeonGreen),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("trigger_proactive_spark_btn")
                ) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Trigger Proactive Spark Now", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 5C. Universal Task Approval Policy, Capabilities & Verification Log
            TaskControlSettingsSection(
                viewModel = viewModel,
                settings = settings
            )

            Spacer(modifier = Modifier.height(16.dp))

            // 6. Product & Build Identity Section
            CyberCommandCard(showBottomDivider = false) {
                CyberSectionHeader(
                    title = "SYSTEM IDENTITY",
                    icon = Icons.Default.Info,
                    badgeText = "v8 ROOM"
                )
                Spacer(modifier = Modifier.height(10.dp))
                TelemetryRow("Application", "NEXOR (by NR Group)")
                TelemetryRow("Target Device", "OPPO CPH2667")
                TelemetryRow("Package ID", "com.aistudio.nexor.nrgp")
                TelemetryRow("Encrypted DB", "Room v8 (1->2->3->4->5->6->7->8)")
                TelemetryRow("Search & AI", "Multi-Provider + Keyless HTTPS", NexorNeonGreen)
            }

            Spacer(modifier = Modifier.height(28.dp))
        }
    }
}

@Composable
private fun SliderSettingRow(
    label: String,
    valueLabel: String
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = colorScheme.onSurface,
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp)
        )
        Text(
            text = valueLabel,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            color = colorScheme.primary,
            softWrap = false,
            maxLines = 1
        )
    }
}

@Composable
private fun TelemetryRow(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            color = colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 12.dp)
        )
        Text(
            text = value,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = valueColor,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f)
        )
    }
}
