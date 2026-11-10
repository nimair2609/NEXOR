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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import com.example.engine.ai.LiteRtLmEngine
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
    val modelImportState by viewModel.modelImportState.collectAsState()

    var apiKeyInput by remember(settings.customApiKey) { mutableStateOf(settings.customApiKey) }
    var groqApiKeyInput by remember(settings.groqApiKey) { mutableStateOf(settings.groqApiKey) }
    var groqModelInput by remember(settings.groqModel) { mutableStateOf(settings.groqModel) }
    var localServerUrlInput by remember(settings.localServerUrl) { mutableStateOf(settings.localServerUrl) }
    var localServerModelInput by remember(settings.localServerModel) { mutableStateOf(settings.localServerModel) }
    var openAiBaseUrlInput by remember(settings.openAiBaseUrl) { mutableStateOf(settings.openAiBaseUrl) }
    var openAiModelInput by remember(settings.openAiModel) { mutableStateOf(settings.openAiModel) }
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
                    Triple("OFFLINE_GEMMA", "Offline Gemma 3 1B (LiteRT-LM On-Device)", "Compatible with gemma3-1b-it-int4.litertlm. 100% local neural model with zero cloud fallback."),
                    Triple("OFFLINE_SMART", "Offline Smart (Rules & Memory)", "Zero cloud or API key. 100% on-device commands & math."),
                    Triple("GROQ", "Groq Cloud Intelligence (Optional)", "Ultra-fast cloud AI with Llama 3.3 70B. Only runs when explicitly chosen."),
                    Triple("LOCAL_SERVER", "Self-Hosted Local Server", "Connect to Ollama, LM Studio, or vLLM at your local IP."),
                    Triple("GEMINI", "Google Gemini Flash", "Cloud intelligence using Gemini 2.5 Flash API."),
                    Triple("OPENAI_COMPATIBLE", "OpenAI Compatible Endpoint", "Custom cloud endpoint (OpenRouter, DeepSeek, etc.).")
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
                    "GROQ" -> {
                        Text("Groq Cloud Intelligence Configuration", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = NexorCyan)
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedTextField(
                            value = groqApiKeyInput,
                            onValueChange = { groqApiKeyInput = it },
                            label = { Text("Groq API Key") },
                            placeholder = { Text("gsk_…") },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = NexorCyan,
                                unfocusedBorderColor = NexorSurfaceCardBorder,
                                focusedTextColor = NexorTextPrimary,
                                unfocusedTextColor = NexorTextPrimary
                            ),
                            modifier = Modifier.fillMaxWidth().testTag("groq_api_key_input")
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = groqModelInput,
                            onValueChange = { groqModelInput = it },
                            label = { Text("Groq Model") },
                            placeholder = { Text("llama-3.3-70b-versatile") },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = NexorCyan,
                                unfocusedBorderColor = NexorSurfaceCardBorder,
                                focusedTextColor = NexorTextPrimary,
                                unfocusedTextColor = NexorTextPrimary
                            ),
                            modifier = Modifier.fillMaxWidth().testTag("groq_model_input")
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = {
                                viewModel.updateGroqConfig(groqApiKeyInput, groqModelInput)
                                Toast.makeText(context, "Groq configuration saved", Toast.LENGTH_SHORT).show()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = NexorCyan, contentColor = NexorObsidian),
                            modifier = Modifier.fillMaxWidth().testTag("save_groq_config_btn")
                        ) {
                            Text("Save Groq Configuration", fontWeight = FontWeight.Bold)
                        }
                    }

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
                        OutlinedButton(
                            onClick = {
                                openAiBaseUrlInput = "https://api.groq.com/openai/v1"
                                openAiModelInput = "llama-3.3-70b-versatile"
                                viewModel.applyGroqPreset(apiKeyInput)
                                Toast.makeText(context, "Groq Preset (Llama 3.3 70B) applied!", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.fillMaxWidth().testTag("groq_preset_btn"),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = NexorCyanGlow)
                        ) {
                            Icon(Icons.Default.Cloud, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("⚡ Use Groq Cloud Preset (Llama 3.3 70B)", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        Spacer(modifier = Modifier.height(8.dp))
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
                            placeholder = { Text("gsk_… or sk-…") },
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

                    "OFFLINE_GEMMA", "OFFLINE_SMART" -> {
                        // OFFLINE_GEMMA & OFFLINE_SMART - 100% On-Device Intelligence
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(NexorSurfaceDark)
                                .border(1.dp, NexorSurfaceCardBorder, RoundedCornerShape(12.dp))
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
                                        tint = NexorCyan,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "GEMMA 3 1B INT4 (LITERT-LM)",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = NexorCyanGlow
                                    )
                                }

                                // Status Badge
                                val badgeColor = when (modelImportState.modelState) {
                                    LiteRtLmEngine.State.READY -> NexorNeonGreen
                                    LiteRtLmEngine.State.INITIALIZING -> NexorCyan
                                    LiteRtLmEngine.State.ERROR -> NexorCrimson
                                    LiteRtLmEngine.State.UNINITIALIZED -> if (modelImportState.modelFileName != null) NexorCyan else NexorTextMuted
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
                                    .background(NexorObsidian.copy(alpha = 0.6f))
                                    .padding(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("Model File:", fontSize = 11.sp, color = NexorTextMuted)
                                    Text(
                                        text = modelImportState.modelFileName ?: "gemma3-1b-it-int4.litertlm",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (modelImportState.modelFileName != null) NexorTextPrimary else NexorCrimson
                                    )
                                }

                                if (modelImportState.modelFilePath != null) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Column {
                                        Text("Destination Path:", fontSize = 10.sp, color = NexorTextMuted)
                                        Text(
                                            text = modelImportState.modelFilePath ?: "",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Normal,
                                            color = NexorCyanGlow
                                        )
                                    }
                                }

                                if (modelImportState.sourceUri != null) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Column {
                                        Text("Source URI (SAF):", fontSize = 10.sp, color = NexorTextMuted)
                                        Text(
                                            text = modelImportState.sourceUri ?: "",
                                            fontSize = 10.sp,
                                            color = NexorTextSecondary,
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
                                        Text("Exact Size:", fontSize = 11.sp, color = NexorTextMuted)
                                        Text(
                                            text = "${modelImportState.modelFileSizeBytes} bytes (${String.format(java.util.Locale.US, "%.1f MB", modelImportState.modelFileSizeBytes / (1024.0 * 1024.0))})",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = NexorTextPrimary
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
                                            Text("SHA-256 Digest:", fontSize = 10.sp, color = NexorTextMuted)
                                            Text("Verified Match", fontSize = 10.sp, color = NexorNeonGreen)
                                        }
                                        Text(
                                            text = modelImportState.modelSha256 ?: "",
                                            fontSize = 9.sp,
                                            color = NexorTextSecondary
                                        )
                                    }
                                }

                                if (modelImportState.modelInfoSummary != null) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Column {
                                        Text("Container Metadata:", fontSize = 10.sp, color = NexorTextMuted)
                                        Text(
                                            text = modelImportState.modelInfoSummary ?: "",
                                            fontSize = 10.sp,
                                            color = NexorCyan
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(4.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("Inference Runtime:", fontSize = 11.sp, color = NexorTextMuted)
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
                                    color = NexorCyan
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                LinearProgressIndicator(
                                    progress = { modelImportState.importProgress },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(3.dp)),
                                    color = NexorCyan,
                                    trackColor = NexorSurfaceCard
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
                                            color = NexorTextPrimary,
                                            lineHeight = 16.sp
                                        )

                                        if (!modelImportState.technicalDetails.isNullOrBlank()) {
                                            Spacer(modifier = Modifier.height(6.dp))
                                            Text("Native Trace / Root Cause:", fontSize = 10.sp, color = NexorTextMuted)
                                            Text(
                                                text = modelImportState.technicalDetails ?: "",
                                                fontSize = 9.sp,
                                                color = NexorTextSecondary,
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
                                    containerColor = NexorCyan,
                                    contentColor = NexorObsidian
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("import_model_button")
                            ) {
                                if (modelImportState.isImporting) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        color = NexorObsidian,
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
                                color = NexorTextMuted,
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
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = NexorCyan),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        if (modelImportState.modelState == LiteRtLmEngine.State.INITIALIZING) {
                                            CircularProgressIndicator(modifier = Modifier.size(14.dp), color = NexorCyan, strokeWidth = 2.dp)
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
                                color = NexorCyan,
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
                                    focusedBorderColor = NexorCyan,
                                    unfocusedBorderColor = NexorSurfaceCardBorder,
                                    focusedTextColor = NexorTextPrimary,
                                    unfocusedTextColor = NexorTextPrimary,
                                    focusedContainerColor = NexorSurfaceDark,
                                    unfocusedContainerColor = NexorSurfaceDark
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
                                    containerColor = if (modelImportState.modelState == LiteRtLmEngine.State.READY) NexorNeonGreen else NexorSurfaceCard,
                                    contentColor = NexorObsidian,
                                    disabledContainerColor = NexorSurfaceCard,
                                    disabledContentColor = NexorTextMuted
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("test_model_button")
                            ) {
                                if (modelImportState.isTesting) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        color = NexorObsidian,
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
                                    colors = CardDefaults.cardColors(containerColor = NexorObsidian),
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
                                            color = NexorTextPrimary,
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

        // 3. Voice & Human Personality Card
        Card(
            colors = CardDefaults.cardColors(containerColor = NexorSurfaceCard),
            border = androidx.compose.foundation.BorderStroke(1.dp, NexorSurfaceCardBorder),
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
                        Icon(Icons.Default.RecordVoiceOver, contentDescription = null, tint = NexorCyan, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "VOICE & HUMAN PERSONALITY",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = NexorCyanGlow,
                            letterSpacing = 1.sp
                        )
                    }

                    Surface(
                        color = NexorNeonGreen.copy(alpha = 0.15f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = "NATURAL PROSODY",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = NexorNeonGreen,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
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
                        color = NexorTextPrimary
                    )
                    Text(
                        text = "${String.format(java.util.Locale.US, "%.2f", settings.speechRate)}x ${if (settings.speechRate in 0.90f..0.94f) "(Natural)" else ""}",
                        fontSize = 12.sp,
                        color = NexorCyan
                    )
                }
                Slider(
                    value = settings.speechRate,
                    onValueChange = { viewModel.updateSpeechRate(it) },
                    valueRange = 0.75f..1.4f,
                    colors = SliderDefaults.colors(thumbColor = NexorCyan, activeTrackColor = NexorCyan),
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
                        color = NexorTextPrimary
                    )
                    Text(
                        text = "${String.format(java.util.Locale.US, "%.2f", settings.speechPitch)}x ${if (settings.speechPitch in 1.01f..1.03f) "(Warm)" else ""}",
                        fontSize = 12.sp,
                        color = NexorCyan
                    )
                }
                Slider(
                    value = settings.speechPitch,
                    onValueChange = { viewModel.updateSpeechPitch(it) },
                    valueRange = 0.8f..1.3f,
                    colors = SliderDefaults.colors(thumbColor = NexorCyan, activeTrackColor = NexorCyan),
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
                        color = NexorTextPrimary
                    )
                    Text(
                        text = "${settings.sentencePauseMs} ms",
                        fontSize = 12.sp,
                        color = NexorCyan
                    )
                }
                Slider(
                    value = settings.sentencePauseMs.toFloat(),
                    onValueChange = { viewModel.updateSentencePauseMs(it.toLong()) },
                    valueRange = 100f..700f,
                    colors = SliderDefaults.colors(thumbColor = NexorCyan, activeTrackColor = NexorCyan)
                )

                Spacer(modifier = Modifier.height(10.dp))

                // Preferred Response Language selector
                Text(text = "Preferred Response Language", fontSize = 12.sp, color = NexorTextMuted)
                Spacer(modifier = Modifier.height(4.dp))
                val languages = listOf(
                    "AUTO" to "Auto-Detect (English / Hindi / Hinglish)",
                    "en-IN" to "Indian English",
                    "hi-IN" to "Hindi (हिंदी)",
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
                            colors = RadioButtonDefaults.colors(selectedColor = NexorCyan)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = label,
                            fontSize = 12.sp,
                            color = if (isSelected) NexorCyan else NexorTextPrimary
                        )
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
                        Text(text = "Speak Responses Aloud", fontSize = 13.sp, color = NexorTextPrimary)
                        Text(text = "Use natural Android TTS for voice answers", fontSize = 11.sp, color = NexorTextMuted)
                    }
                    Switch(
                        checked = settings.spokenResponseEnabled,
                        onCheckedChange = { viewModel.updateSpokenResponseEnabled(it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = NexorCyan, checkedTrackColor = NexorCyan.copy(alpha = 0.3f))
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
                        Text(text = "Continuous Conversation Mode", fontSize = 13.sp, color = NexorTextPrimary)
                        Text(text = "Automatically listens for your follow-up reply 500ms after speaking finishes", fontSize = 11.sp, color = NexorTextMuted)
                    }
                    Switch(
                        checked = settings.continuousConversationEnabled,
                        onCheckedChange = { viewModel.updateContinuousConversationEnabled(it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = NexorNeonGreen, checkedTrackColor = NexorNeonGreen.copy(alpha = 0.3f)),
                        modifier = Modifier.testTag("continuous_conversation_toggle")
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Voice Preview Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { viewModel.previewVoice() },
                        colors = ButtonDefaults.buttonColors(containerColor = NexorCyan, contentColor = NexorObsidian),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f).testTag("preview_voice_btn")
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = "Preview Voice", fontWeight = FontWeight.Bold)
                    }

                    OutlinedButton(
                        onClick = { viewModel.stopSpeaking() },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = NexorCrimson),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f).testTag("stop_voice_btn")
                    ) {
                        Text(text = "Stop Audio")
                    }
                }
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

        // 5. Local Conversation Memory & Privacy Card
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
                        text = "LOCAL CONVERSATION MEMORY",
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
                        Text(text = "Retain Local Conversation History", fontSize = 13.sp, color = NexorTextPrimary)
                        Text(text = "Stores conversations locally in Room DB v2 for seamless session context. Zero cloud upload.", fontSize = 11.sp, color = NexorTextMuted)
                    }
                    Switch(
                        checked = settings.conversationMemoryEnabled,
                        onCheckedChange = { viewModel.updateConversationMemoryEnabled(it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = NexorCyan, checkedTrackColor = NexorCyan.copy(alpha = 0.3f)),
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
                    color = NexorTextMuted
                )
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
                Text(text = "Engine: Multi-Provider (LiteRT-LM Gemma 3 1B / Offline Smart / Ollama / Gemini / OpenAI)", fontSize = 12.sp, color = NexorNeonGreen)
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}
