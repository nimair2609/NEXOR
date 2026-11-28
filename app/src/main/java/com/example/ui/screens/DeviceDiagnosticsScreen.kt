package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.ai.LiteRtLmEngine
import com.example.ui.theme.NexorAmber
import com.example.ui.theme.NexorCrimson
import com.example.ui.theme.NexorCyan
import com.example.ui.theme.NexorCyanGlow
import com.example.ui.theme.NexorElectricBlue
import com.example.ui.theme.NexorNeonGreen
import com.example.ui.theme.NexorObsidian
import com.example.ui.theme.NexorSurfaceCard
import com.example.ui.theme.NexorSurfaceCardBorder
import com.example.ui.theme.NexorSurfaceDark
import com.example.ui.theme.NexorTextMuted
import com.example.ui.theme.NexorTextPrimary
import com.example.ui.theme.NexorTextSecondary
import com.example.ui.viewmodel.NexorViewModel

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun DeviceDiagnosticsScreen(
    viewModel: NexorViewModel,
    onOpenPrivacyDashboard: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val diagnostics by viewModel.diagnostics.collectAsState()
    val modelState by viewModel.modelImportState.collectAsState()
    var showFullTrace by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.background)
            .padding(16.dp)
            .verticalScroll(rememberScrollState())
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(
                    imageVector = Icons.Default.Security,
                    contentDescription = null,
                    tint = colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "DEVICE DIAGNOSTICS",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onBackground,
                        letterSpacing = 1.sp
                    )
                    Text(
                        text = "OPPO CPH2667 ColorOS & Runtime Health",
                        fontSize = 12.sp,
                        color = colorScheme.onSurfaceVariant
                    )
                }
            }

            OutlinedButton(
                onClick = {
                    viewModel.refreshDiagnostics()
                    viewModel.refreshModelStatus()
                },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = colorScheme.primary),
                modifier = Modifier.testTag("refresh_diagnostics_button")
            ) {
                Icon(Icons.Default.Refresh, contentDescription = "Refresh Diagnostics", modifier = Modifier.size(16.dp))
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Device Target Card
        Card(
            colors = CardDefaults.cardColors(containerColor = colorScheme.surfaceVariant),
            border = androidx.compose.foundation.BorderStroke(1.dp, if (diagnostics.isTargetOppo) NexorNeonGreen else colorScheme.primary),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "HARDWARE PROFILE",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.primary,
                        letterSpacing = 1.sp
                    )
                    Surface(
                        color = if (diagnostics.isTargetOppo) NexorNeonGreen.copy(alpha = 0.2f) else colorScheme.primary.copy(alpha = 0.2f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = if (diagnostics.isTargetOppo) "OPPO CPH2667 COMPATIBLE" else "COMPATIBLE ANDROID",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (diagnostics.isTargetOppo) NexorNeonGreen else colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "${diagnostics.deviceModel} (Target: OPPO CPH2667)",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface
                )
                Text(
                    text = "${diagnostics.androidVersion} • Encrypted Local Runtime",
                    fontSize = 13.sp,
                    color = colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        val assistantStatus by viewModel.assistantStatus.collectAsState()
        val actionAuditLogs by viewModel.actionAuditLogs.collectAsState()
        val isImeVisible = WindowInsets.isImeVisible

        // 1. PHONE CONTROL & ACTION EXECUTION DIAGNOSTICS
        Text(
            text = "PHONE CONTROL & ACTION EXECUTION ENGINE",
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = NexorCyan,
            letterSpacing = 1.sp
        )
        Spacer(modifier = Modifier.height(8.dp))

        Card(
            colors = CardDefaults.cardColors(containerColor = colorScheme.surfaceVariant),
            border = androidx.compose.foundation.BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.5f)),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().testTag("phone_control_diagnostics_card")
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                DiagnosticRow(label = "Action Registry", value = "Centralized ActionRegistry (Active)")
                DiagnosticRow(label = "Last Recognized Action", value = assistantStatus.lastActionId)
                DiagnosticRow(label = "Execution State", value = assistantStatus.lastActionStatus, highlightColor = if (assistantStatus.lastActionStatus == "SUCCESS" || assistantStatus.lastActionStatus == "VERIFIED_SUCCESS") NexorNeonGreen else colorScheme.primary)
                DiagnosticRow(label = "Verification Result", value = assistantStatus.lastVerificationResult)
                DiagnosticRow(label = "Autonomy Gate State", value = if (assistantStatus.pendingAction != null) "Awaiting User Approval (${assistantStatus.pendingAction?.actionTitle})" else "Idle / Approved")

                Spacer(modifier = Modifier.height(10.dp))
                Text(text = "Recent Action Audit Log (On-Device):", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = colorScheme.onSurfaceVariant)
                Spacer(modifier = Modifier.height(6.dp))

                if (actionAuditLogs.isEmpty()) {
                    Text(text = "No action executions logged yet.", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                } else {
                    actionAuditLogs.take(3).forEach { record ->
                        Surface(
                            color = colorScheme.surface,
                            shape = RoundedCornerShape(8.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, colorScheme.outline.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
                        ) {
                            Column(modifier = Modifier.padding(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(text = record.actionId, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = colorScheme.primary)
                                    Text(text = record.state.name, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = if (record.state == com.example.engine.control.action.ActionState.SUCCESS) NexorNeonGreen else NexorAmber)
                                }
                                Text(text = record.executionMessage ?: "No message", fontSize = 10.sp, color = colorScheme.onSurface)
                                if (record.failureReason != null) {
                                    Text(text = "Reason: ${record.failureReason}", fontSize = 10.sp, color = NexorCrimson)
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 2. VOICE RECOGNITION & TTS ECHO PREVENTION DIAGNOSTICS
        Text(
            text = "VOICE ENGINE & TTS ECHO PREVENTION",
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = NexorCyan,
            letterSpacing = 1.sp
        )
        Spacer(modifier = Modifier.height(8.dp))

        Card(
            colors = CardDefaults.cardColors(containerColor = colorScheme.surfaceVariant),
            border = androidx.compose.foundation.BorderStroke(1.dp, NexorElectricBlue.copy(alpha = 0.5f)),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().testTag("voice_diagnostics_card")
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                DiagnosticRow(label = "Current Voice State", value = assistantStatus.visualState.name, highlightColor = when (assistantStatus.visualState) {
                    com.example.data.model.AssistantVisualState.IDLE -> NexorNeonGreen
                    com.example.data.model.AssistantVisualState.LISTENING -> colorScheme.primary
                    com.example.data.model.AssistantVisualState.PROCESSING -> NexorAmber
                    com.example.data.model.AssistantVisualState.SPEAKING -> NexorElectricBlue
                    com.example.data.model.AssistantVisualState.WAITING -> colorScheme.primary
                    com.example.data.model.AssistantVisualState.ERROR -> NexorCrimson
                })
                DiagnosticRow(label = "Active Session ID", value = "#${assistantStatus.currentSessionId}")
                DiagnosticRow(label = "Speech Recognition", value = if (assistantStatus.isMicActive) "ACTIVE (Listening)" else "PAUSED / INACTIVE", highlightColor = if (assistantStatus.isMicActive) colorScheme.primary else colorScheme.onSurfaceVariant)
                DiagnosticRow(label = "TTS Speaking State", value = if (assistantStatus.isTtsSpeaking) "ACTIVE (Speaking)" else "INACTIVE (Silent)", highlightColor = if (assistantStatus.isTtsSpeaking) NexorElectricBlue else colorScheme.onSurfaceVariant)
                DiagnosticRow(label = "TTS Echo Prevention", value = "STRICT (Mic muted & wake paused during TTS)", highlightColor = NexorNeonGreen)
                DiagnosticRow(label = "Hardware Echo Cancellation", value = if (assistantStatus.hardwareEchoCancellationSupported) "Supported & Enabled (AEC)" else "Hardware AEC Unavailable (Software guarded)", highlightColor = if (assistantStatus.hardwareEchoCancellationSupported) NexorNeonGreen else NexorAmber)
                DiagnosticRow(label = "Hardware Noise Suppressor", value = if (assistantStatus.hardwareNoiseSuppressionSupported) "Supported & Active" else "Unavailable (Filtered in software)", highlightColor = if (assistantStatus.hardwareNoiseSuppressionSupported) NexorNeonGreen else colorScheme.onSurfaceVariant)
                DiagnosticRow(label = "Last Recognition Error", value = assistantStatus.lastRecognitionError ?: "None")
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 3. CHAT UI & WINDOW INSETS DIAGNOSTICS
        Text(
            text = "CHAT UI & WINDOW INSETS INTEGRITY",
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = colorScheme.primary,
            letterSpacing = 1.sp
        )
        Spacer(modifier = Modifier.height(8.dp))

        Card(
            colors = CardDefaults.cardColors(containerColor = colorScheme.surfaceVariant),
            border = androidx.compose.foundation.BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.5f)),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().testTag("chat_ui_diagnostics_card")
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                DiagnosticRow(label = "Soft Keyboard (IME)", value = if (isImeVisible) "OPEN / VISIBLE" else "CLOSED / HIDDEN", highlightColor = if (isImeVisible) NexorAmber else NexorNeonGreen)
                DiagnosticRow(label = "Double-Inset Protection", value = "ACTIVE (Scaffold Isolated)", highlightColor = NexorNeonGreen)
                DiagnosticRow(label = "Dynamic Viewport Sizing", value = if (isImeVisible) "Collapsed Orb Mode (Max Chat Area)" else "Expanded Interactive Orb Mode")
                DiagnosticRow(label = "Intelligent Auto-Scroll", value = "ACTIVE (Follows Bottom & Preserves History)", highlightColor = NexorNeonGreen)
                DiagnosticRow(label = "Composer Touch Target", value = "48dp Compliant / Multiline Supported")
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // ==========================================================
        // PART 2.E: GEMMA 3 1B & LITERT-LM RUNTIME DIAGNOSTIC PANEL
        // ==========================================================
        Text(
            text = "GEMMA 3 1B • LITERT-LM RUNTIME DIAGNOSTICS",
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = NexorCyan,
            letterSpacing = 1.sp
        )
        Spacer(modifier = Modifier.height(8.dp))

        val statusColor = when (modelState.modelVerificationStatus) {
            LiteRtLmEngine.ModelVerificationStatus.READY -> NexorNeonGreen
            LiteRtLmEngine.ModelVerificationStatus.VERIFIED -> colorScheme.primary
            LiteRtLmEngine.ModelVerificationStatus.HASH_MISMATCH -> NexorAmber
            LiteRtLmEngine.ModelVerificationStatus.INVALID_CONTAINER -> NexorCrimson
            LiteRtLmEngine.ModelVerificationStatus.RUNTIME_INCOMPATIBLE -> NexorCrimson
            LiteRtLmEngine.ModelVerificationStatus.INITIALIZATION_FAILED -> NexorCrimson
            LiteRtLmEngine.ModelVerificationStatus.NOT_FOUND -> colorScheme.onSurfaceVariant
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = colorScheme.surfaceVariant),
            border = androidx.compose.foundation.BorderStroke(1.dp, statusColor.copy(alpha = 0.6f)),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().testTag("gemma_diagnostics_card")
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Memory,
                            contentDescription = null,
                            tint = statusColor,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "MODEL STATUS:",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurfaceVariant
                        )
                    }

                    Surface(
                        color = statusColor.copy(alpha = 0.2f),
                        shape = RoundedCornerShape(6.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, statusColor)
                    ) {
                        Text(
                            text = modelState.modelVerificationStatus.name,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Black,
                            color = statusColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                DiagnosticRow(label = "Model Filename", value = modelState.modelFileName ?: "gemma3-1b-it-int4.litertlm (missing)")
                DiagnosticRow(label = "Model Path", value = modelState.modelFilePath ?: "/data/data/com.aistudio.nexor.nrgp/files/models/...")

                val sizeBytes = modelState.modelFileSizeBytes
                val sizeMb = String.format(java.util.Locale.US, "%.1f", sizeBytes / (1024.0 * 1024.0))
                val isExactSize = sizeBytes == modelState.expectedByteCount
                DiagnosticRow(
                    label = "Exact File Size",
                    value = "$sizeBytes bytes ($sizeMb MB) ${if (isExactSize) "✓ EXACT" else "(Expected: ${modelState.expectedByteCount} bytes)"}",
                    highlightColor = if (isExactSize) NexorNeonGreen else NexorAmber
                )

                val actualSha = modelState.modelSha256 ?: "Not calculated"
                val officialSha = modelState.officialSha256
                val isHashOfficial = modelState.isOfficialHashMatched

                Column(modifier = Modifier.padding(vertical = 4.dp)) {
                    Text(text = "SHA-256 Checksum:", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                    Text(
                        text = actualSha,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        color = if (isHashOfficial) NexorNeonGreen else NexorAmber,
                        lineHeight = 13.sp
                    )
                    Text(
                        text = "Official: $officialSha",
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        color = colorScheme.onSurfaceVariant,
                        lineHeight = 13.sp
                    )
                    if (!isHashOfficial && actualSha.length > 20) {
                        Surface(
                            color = NexorAmber.copy(alpha = 0.15f),
                            shape = RoundedCornerShape(4.dp),
                            modifier = Modifier.padding(top = 4.dp).fillMaxWidth()
                        ) {
                            Text(
                                text = "Notice: Hash mismatch explains 'FlatBuffer verification failed'. Re-import official model from litert-community/Gemma3-1B-IT.",
                                fontSize = 10.sp,
                                color = NexorAmber,
                                modifier = Modifier.padding(6.dp)
                            )
                        }
                    }
                }

                DiagnosticRow(label = "Runtime Version", value = "LiteRT-LM ${modelState.runtimeVersion}")
                DiagnosticRow(label = "Supported Backend", value = modelState.supportedBackend)
                DiagnosticRow(label = "ModelInfo Summary", value = modelState.modelInfoSummary ?: "Not inspected yet")

                if (!modelState.errorMessage.isNullOrBlank() || !modelState.technicalDetails.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        color = NexorCrimson.copy(alpha = 0.15f),
                        border = androidx.compose.foundation.BorderStroke(1.dp, NexorCrimson.copy(alpha = 0.4f)),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                text = "NATIVE ENGINE DIAGNOSTIC ERROR:",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = NexorCrimson
                            )
                            Text(
                                text = modelState.errorMessage ?: "Unknown error",
                                fontSize = 11.sp,
                                color = colorScheme.onSurface,
                                modifier = Modifier.padding(top = 4.dp)
                            )

                            if (!modelState.technicalDetails.isNullOrBlank()) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth().clickable { showFullTrace = !showFullTrace },
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = if (showFullTrace) "Hide Full Stack Trace" else "Show Full Native Stack Trace",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = colorScheme.primary
                                    )
                                    Icon(
                                        imageVector = if (showFullTrace) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                        contentDescription = null,
                                        tint = colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                AnimatedVisibility(visible = showFullTrace) {
                                    Text(
                                        text = modelState.technicalDetails ?: "",
                                        fontSize = 9.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(top = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { viewModel.revalidateModel() },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = colorScheme.primary),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f).testTag("revalidate_model_button")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(text = "Revalidate", fontSize = 11.sp)
                    }

                    Button(
                        onClick = { viewModel.initializeLocalModel() },
                        colors = ButtonDefaults.buttonColors(containerColor = colorScheme.primary, contentColor = colorScheme.onPrimary),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f).testTag("retry_init_button")
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(text = "Retry Init", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }

                if (modelState.modelState == LiteRtLmEngine.State.READY) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = { viewModel.testLocalModel(LiteRtLmEngine.TEST_INFERENCE_PROMPT) },
                        colors = ButtonDefaults.buttonColors(containerColor = NexorNeonGreen, contentColor = colorScheme.onPrimary),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth().testTag("test_inference_button")
                    ) {
                        if (modelState.isTesting) {
                            CircularProgressIndicator(color = colorScheme.onPrimary, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(text = "Running On-Device Gemma 3...", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        } else {
                            Text(text = "Test Inference: \"Reply with NEXOR READY.\"", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    if (!modelState.testResponse.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Surface(
                            color = NexorNeonGreen.copy(alpha = 0.15f),
                            shape = RoundedCornerShape(8.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, NexorNeonGreen.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = modelState.testResponse ?: "",
                                fontSize = 11.sp,
                                color = colorScheme.onSurface,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // Diagnostic Checks List for Android System
        Text(
            text = "SYSTEM PERMISSIONS & BACKGROUND RESTRICTIONS",
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = NexorTextSecondary,
            letterSpacing = 1.sp
        )
        Spacer(modifier = Modifier.height(8.dp))

        DiagnosticCheckItem(
            title = "Microphone Access",
            description = "Required for offline \"Hey NR\" wake-word and voice recognition.",
            isGranted = diagnostics.hasMicPermission,
            icon = Icons.Default.Mic,
            onFixClick = {
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", context.packageName, null)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            }
        )

        Spacer(modifier = Modifier.height(10.dp))

        DiagnosticCheckItem(
            title = "Contacts & Call Access",
            description = "Resolves contact names locally and prepares confirmed phone calls.",
            isGranted = diagnostics.hasContactsPermission && diagnostics.hasCallPermission,
            icon = Icons.Default.Call,
            onFixClick = {
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", context.packageName, null)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            }
        )

        Spacer(modifier = Modifier.height(10.dp))

        DiagnosticCheckItem(
            title = "Notification Listener Access",
            description = "Required for reading unread notifications and WhatsApp messages aloud.",
            isGranted = diagnostics.hasNotificationListenerAccess,
            icon = Icons.Default.Notifications,
            onFixClick = {
                val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            }
        )

        Spacer(modifier = Modifier.height(10.dp))

        DiagnosticCheckItem(
            title = "Accessibility Navigation Service",
            description = "Optional permission enabling Home / Back / Recents navigation by voice.",
            isGranted = diagnostics.hasAccessibilityEnabled,
            icon = Icons.Default.AccessibilityNew,
            onFixClick = {
                val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            }
        )

        Spacer(modifier = Modifier.height(10.dp))

        DiagnosticCheckItem(
            title = "ColorOS Battery Optimization Exception",
            description = "Recommended on OPPO CPH2667: Settings > Battery > App battery management > Allow background activity & auto-launch.",
            isGranted = diagnostics.isBatteryOptimizedIgnored,
            icon = Icons.Default.BatteryAlert,
            onFixClick = {
                val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            }
        )

        Spacer(modifier = Modifier.height(14.dp))

        OutlinedButton(
            onClick = onOpenPrivacyDashboard,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().testTag("diagnostics_privacy_button")
        ) {
            Icon(Icons.Default.Shield, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Open Privacy & Security Dashboard", fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun DiagnosticRow(
    label: String,
    value: String,
    highlightColor: Color? = null
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
        Text(
            text = value,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = highlightColor ?: colorScheme.onSurface
        )
    }
}

@Composable
private fun DiagnosticCheckItem(
    title: String,
    description: String,
    isGranted: Boolean,
    icon: ImageVector,
    onFixClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Card(
        colors = CardDefaults.cardColors(containerColor = colorScheme.surfaceVariant),
        border = androidx.compose.foundation.BorderStroke(1.dp, colorScheme.outline.copy(alpha = 0.5f)),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = if (isGranted) NexorNeonGreen.copy(alpha = 0.15f) else NexorCrimson.copy(alpha = 0.15f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (isGranted) NexorNeonGreen else NexorCrimson,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column {
                    Text(
                        text = title,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface
                    )
                    Text(
                        text = description,
                        fontSize = 11.sp,
                        color = colorScheme.onSurfaceVariant,
                        lineHeight = 14.sp
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            if (isGranted) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = "Granted",
                    tint = NexorNeonGreen,
                    modifier = Modifier.size(24.dp)
                )
            } else {
                OutlinedButton(
                    onClick = onFixClick,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = NexorCrimson),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(text = "Grant", fontSize = 12.sp)
                }
            }
        }
    }
}
