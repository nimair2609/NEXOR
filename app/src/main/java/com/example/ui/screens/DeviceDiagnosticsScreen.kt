package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.engine.ai.LiteRtLmEngine
import com.example.security.NexorPermissionEngine
import com.example.security.PermissionState
import com.example.ui.components.CyberBadge
import com.example.ui.components.CyberCommandCard
import com.example.ui.components.CyberHorizontalDivider
import com.example.ui.components.CyberSectionHeader
import com.example.ui.theme.NexorAmber
import com.example.ui.theme.NexorCrimson
import com.example.ui.theme.NexorEmerald
import com.example.ui.theme.NexorNeonGreen
import com.example.ui.viewmodel.NexorViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
    val permissionSnapshot by viewModel.permissionSnapshot.collectAsState()
    val modelState by viewModel.modelImportState.collectAsState()
    val sipEngineState by viewModel.sipEngineState.collectAsState()
    val wakeWordDiagnostics by viewModel.wakeWordDiagnostics.collectAsState()
    val settings by viewModel.settings.collectAsState()
    var showFullTrace by remember { mutableStateOf(false) }
    val lifecycleOwner = LocalLifecycleOwner.current

    val runtimePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.verifyPermissionsNow("Device Diagnostics Runtime Grant")
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshDiagnostics()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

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
                .padding(16.dp)
        ) {
            // Header (Borderless)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Security,
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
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
                    border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.65f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colorScheme.primary),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("refresh_diagnostics_button")
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh Diagnostics", modifier = Modifier.size(18.dp))
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            CyberHorizontalDivider()
            Spacer(modifier = Modifier.height(12.dp))

            // Device Target Card
            CyberCommandCard(isHighlighted = diagnostics.isTargetOppo) {
                CyberSectionHeader(
                    title = "HARDWARE PROFILE",
                    icon = Icons.Default.Security,
                    badgeText = if (diagnostics.isTargetOppo) "OPPO CPH2667" else "ANDROID",
                    badgeColor = if (diagnostics.isTargetOppo) NexorNeonGreen else colorScheme.primary
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "${diagnostics.deviceModel} (Target: OPPO CPH2667)",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface
                )
                Text(
                    text = "${diagnostics.androidVersion} • Encrypted Local Runtime",
                    fontSize = 12.sp,
                    color = colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            val assistantStatus by viewModel.assistantStatus.collectAsState()
            val actionAuditLogs by viewModel.actionAuditLogs.collectAsState()
            val isImeVisible = WindowInsets.isImeVisible

            // 1. PHONE CONTROL & ACTION EXECUTION DIAGNOSTICS
            CyberCommandCard(modifier = Modifier.testTag("phone_control_diagnostics_card")) {
                CyberSectionHeader(
                    title = "PHONE CONTROL ENGINE",
                    icon = Icons.Default.PlayArrow
                )
                Spacer(modifier = Modifier.height(10.dp))
                DiagnosticRow(label = "Action Registry", value = "Centralized ActionRegistry (Active)")
                DiagnosticRow(label = "Last Recognized Action", value = assistantStatus.lastActionId)
                DiagnosticRow(label = "Execution State", value = assistantStatus.lastActionStatus, highlightColor = if (assistantStatus.lastActionStatus == "SUCCESS" || assistantStatus.lastActionStatus == "VERIFIED_SUCCESS") NexorNeonGreen else colorScheme.primary)
                DiagnosticRow(label = "Verification Result", value = assistantStatus.lastVerificationResult)
                DiagnosticRow(label = "Autonomy Gate State", value = if (assistantStatus.pendingAction != null) "Awaiting Approval (${assistantStatus.pendingAction?.actionTitle})" else "Idle / Approved")

                Spacer(modifier = Modifier.height(10.dp))
                Text(text = "Recent Action Audit Log (On-Device):", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = colorScheme.onSurfaceVariant)
                Spacer(modifier = Modifier.height(6.dp))

                if (actionAuditLogs.isEmpty()) {
                    Text(text = "No action executions logged yet.", fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                } else {
                    actionAuditLogs.take(3).forEach { record ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(2.dp)
                                    .height(28.dp)
                                    .background(if (record.state == com.example.engine.control.action.ActionState.SUCCESS) NexorNeonGreen else NexorAmber)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = record.actionId,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = colorScheme.primary,
                                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                                    )
                                    Text(
                                        text = record.state.name,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (record.state == com.example.engine.control.action.ActionState.SUCCESS) NexorNeonGreen else NexorAmber,
                                        softWrap = false
                                    )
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

            Spacer(modifier = Modifier.height(12.dp))

            // 2. VOICE RECOGNITION & TTS ECHO PREVENTION DIAGNOSTICS
            CyberCommandCard(modifier = Modifier.testTag("voice_diagnostics_card")) {
                CyberSectionHeader(
                    title = "VOICE & ECHO PREVENTION",
                    icon = Icons.Default.Mic
                )
                Spacer(modifier = Modifier.height(10.dp))
                DiagnosticRow(label = "Current Voice State", value = assistantStatus.visualState.name, highlightColor = when (assistantStatus.visualState) {
                    com.example.data.model.AssistantVisualState.IDLE -> NexorNeonGreen
                    com.example.data.model.AssistantVisualState.LISTENING -> colorScheme.primary
                    com.example.data.model.AssistantVisualState.PROCESSING -> NexorAmber
                    com.example.data.model.AssistantVisualState.SPEAKING -> NexorEmerald
                    com.example.data.model.AssistantVisualState.WAITING -> colorScheme.primary
                    com.example.data.model.AssistantVisualState.ERROR -> NexorCrimson
                })
                DiagnosticRow(label = "Active Session ID", value = "#${assistantStatus.currentSessionId}")
                DiagnosticRow(label = "Speech Recognition", value = if (assistantStatus.isMicActive) "ACTIVE (Listening)" else "PAUSED / INACTIVE", highlightColor = if (assistantStatus.isMicActive) colorScheme.primary else colorScheme.onSurfaceVariant)
                DiagnosticRow(label = "TTS Speaking State", value = if (assistantStatus.isTtsSpeaking) "ACTIVE (Speaking)" else "INACTIVE (Silent)", highlightColor = if (assistantStatus.isTtsSpeaking) NexorEmerald else colorScheme.onSurfaceVariant)
                DiagnosticRow(label = "TTS Echo Prevention", value = "STRICT (Mic muted during TTS)", highlightColor = NexorNeonGreen)
                DiagnosticRow(label = "Hardware Echo Cancel", value = if (assistantStatus.hardwareEchoCancellationSupported) "Supported & Enabled (AEC)" else "Software Guarded", highlightColor = if (assistantStatus.hardwareEchoCancellationSupported) NexorNeonGreen else NexorAmber)
                DiagnosticRow(label = "Hardware Noise Suppr.", value = if (assistantStatus.hardwareNoiseSuppressionSupported) "Supported & Active" else "Software Filtered", highlightColor = if (assistantStatus.hardwareNoiseSuppressionSupported) NexorNeonGreen else colorScheme.onSurfaceVariant)
                DiagnosticRow(label = "Last Recog. Error", value = assistantStatus.lastRecognitionError ?: "None")
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 2b. ULTRA-FAST RESPONSE & LATENCY TELEMETRY
            val latency = assistantStatus.latencyMetrics
            fun formatLatency(ms: Long): String = if (ms <= 0L) "Pending" else "$ms ms"
            CyberCommandCard(
                isHighlighted = latency.endToEndLatencyMs in 1L..2000L,
                accentColor = if (latency.endToEndLatencyMs in 1L..2000L) NexorNeonGreen else colorScheme.primary,
                modifier = Modifier.testTag("latency_telemetry_card")
            ) {
                CyberSectionHeader(
                    title = "RESPONSE LATENCY TELEMETRY",
                    icon = Icons.Default.Timer,
                    badgeText = latency.lastResponseRoute,
                    badgeColor = if (latency.endToEndLatencyMs in 1L..2000L) NexorNeonGreen else colorScheme.primary
                )
                Spacer(modifier = Modifier.height(10.dp))
                DiagnosticRow(label = "Last Route", value = latency.lastResponseRoute, highlightColor = colorScheme.primary)
                DiagnosticRow(label = "STT Finalization", value = formatLatency(latency.sttLatencyMs))
                DiagnosticRow(
                    label = "AI First Token",
                    value = formatLatency(latency.aiFirstTokenLatencyMs),
                    highlightColor = if (latency.aiFirstTokenLatencyMs in 1L..1200L) NexorNeonGreen else null
                )
                DiagnosticRow(label = "AI Total Generation", value = formatLatency(latency.aiTotalLatencyMs))
                DiagnosticRow(
                    label = "TTS First Audio",
                    value = formatLatency(latency.ttsFirstAudioLatencyMs),
                    highlightColor = if (latency.ttsFirstAudioLatencyMs in 1L..1000L) NexorNeonGreen else null
                )
                DiagnosticRow(label = "TTS Total Playback", value = formatLatency(latency.ttsTotalLatencyMs))
                DiagnosticRow(
                    label = "End-to-End Turn",
                    value = formatLatency(latency.endToEndLatencyMs),
                    highlightColor = when {
                        latency.endToEndLatencyMs <= 0L -> null
                        latency.endToEndLatencyMs <= 2000L -> NexorNeonGreen
                        else -> NexorAmber
                    }
                )
                DiagnosticRow(label = "TTS Cache Hits", value = "${latency.cachedTtsHits} reused")
            }

        Spacer(modifier = Modifier.height(12.dp))

        // 3. CHAT UI & WINDOW INSETS DIAGNOSTICS
        CyberCommandCard(modifier = Modifier.testTag("chat_ui_diagnostics_card")) {
            CyberSectionHeader(
                title = "UI & WINDOW INSETS",
                icon = Icons.Default.Shield
            )
            Spacer(modifier = Modifier.height(10.dp))
            DiagnosticRow(label = "Soft Keyboard (IME)", value = if (isImeVisible) "OPEN / VISIBLE" else "CLOSED / HIDDEN", highlightColor = if (isImeVisible) NexorAmber else NexorNeonGreen)
            DiagnosticRow(label = "Double-Inset Protection", value = "ACTIVE (Scaffold Isolated)", highlightColor = NexorNeonGreen)
            DiagnosticRow(label = "Dynamic Viewport Sizing", value = if (isImeVisible) "Collapsed Orb Mode" else "Expanded Orb Mode")
            DiagnosticRow(label = "Intelligent Auto-Scroll", value = "ACTIVE (Bottom & History)", highlightColor = NexorNeonGreen)
            DiagnosticRow(label = "Composer Touch Target", value = "48dp Compliant / Multiline")
        }

        Spacer(modifier = Modifier.height(14.dp))

        val statusColor = when (modelState.modelVerificationStatus) {
            LiteRtLmEngine.ModelVerificationStatus.READY -> NexorNeonGreen
            LiteRtLmEngine.ModelVerificationStatus.VERIFIED -> colorScheme.primary
            LiteRtLmEngine.ModelVerificationStatus.HASH_MISMATCH -> NexorAmber
            LiteRtLmEngine.ModelVerificationStatus.INVALID_CONTAINER -> NexorCrimson
            LiteRtLmEngine.ModelVerificationStatus.RUNTIME_INCOMPATIBLE -> NexorCrimson
            LiteRtLmEngine.ModelVerificationStatus.INITIALIZATION_FAILED -> NexorCrimson
            LiteRtLmEngine.ModelVerificationStatus.NOT_FOUND -> colorScheme.onSurfaceVariant
        }

        CyberCommandCard(
            isHighlighted = modelState.modelVerificationStatus == LiteRtLmEngine.ModelVerificationStatus.READY,
            accentColor = statusColor,
            modifier = Modifier.testTag("gemma_diagnostics_card")
        ) {
            CyberSectionHeader(
                title = "GEMMA 3 1B • LITERT-LM",
                icon = Icons.Default.Memory,
                badgeText = modelState.modelVerificationStatus.name,
                badgeColor = statusColor
            )
            Spacer(modifier = Modifier.height(10.dp))

            DiagnosticRow(label = "Model Filename", value = modelState.modelFileName ?: "gemma3-1b-it-int4.litertlm")
            DiagnosticRow(label = "Model Path", value = modelState.modelFilePath ?: "/files/models/...")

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
                        Text(
                            text = "Notice: Hash mismatch explains 'FlatBuffer verification failed'. Re-import official model from litert-community/Gemma3-1B-IT.",
                            fontSize = 10.sp,
                            color = NexorAmber,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }

                DiagnosticRow(label = "Runtime Version", value = "LiteRT-LM ${modelState.runtimeVersion}")
                DiagnosticRow(label = "Supported Backend", value = modelState.supportedBackend)
                DiagnosticRow(label = "ModelInfo Summary", value = modelState.modelInfoSummary ?: "Not inspected yet")

                if (!modelState.errorMessage.isNullOrBlank() || !modelState.technicalDetails.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier
                                .width(2.5.dp)
                                .height(36.dp)
                                .background(NexorCrimson)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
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
                        border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.65f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = colorScheme.primary),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("revalidate_model_button")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(text = "Revalidate", fontSize = 12.sp, maxLines = 1, softWrap = false)
                    }

                    Button(
                        onClick = { viewModel.initializeLocalModel() },
                        colors = ButtonDefaults.buttonColors(containerColor = colorScheme.primary, contentColor = colorScheme.onPrimary),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("retry_init_button")
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(text = "Retry Init", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                }

                if (modelState.modelState == LiteRtLmEngine.State.READY) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = { viewModel.testLocalModel(LiteRtLmEngine.TEST_INFERENCE_PROMPT) },
                        colors = ButtonDefaults.buttonColors(containerColor = NexorNeonGreen, contentColor = colorScheme.onPrimary),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("test_inference_button")
                    ) {
                        if (modelState.isTesting) {
                            CircularProgressIndicator(color = colorScheme.onPrimary, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(text = "Running On-Device Gemma 3...", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        } else {
                            Text(text = "Test Inference: \"Reply with NEXOR READY.\"", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    if (!modelState.testResponse.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(modifier = Modifier.fillMaxWidth()) {
                            Box(
                                modifier = Modifier
                                    .width(2.5.dp)
                                    .height(28.dp)
                                    .background(NexorNeonGreen)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = modelState.testResponse ?: "",
                                fontSize = 11.sp,
                                color = colorScheme.onSurface
                            )
                        }
                    }
                }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Diagnostic Checks List for Android System
        CyberSectionHeader(
            title = "SYSTEM PERMISSIONS & RESTRICTIONS",
            icon = Icons.Default.Security,
            badgeText = "${permissionSnapshot.items.count { it.state == PermissionState.GRANTED }}/${permissionSnapshot.items.size}"
        )
        Spacer(modifier = Modifier.height(6.dp))

        val verifiedAtText = remember(permissionSnapshot.lastVerifiedAtMs) {
            if (permissionSnapshot.lastVerifiedAtMs <= 0L) {
                "Last verified: Pending"
            } else {
                val fmt = SimpleDateFormat("hh:mm:ss a", Locale.getDefault())
                "Last verified: ${fmt.format(Date(permissionSnapshot.lastVerifiedAtMs))}"
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = verifiedAtText,
                fontSize = 11.sp,
                color = colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f).padding(end = 8.dp)
            )
            OutlinedButton(
                onClick = { viewModel.verifyPermissionsNow("Device Diagnostics") },
                border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.65f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = colorScheme.primary),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("diagnostics_verify_again_button")
            ) {
                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Verify Again", fontSize = 11.sp, softWrap = false)
            }
        }

        if (permissionSnapshot.hasRestrictedSettingsGuideNeeded) {
            Spacer(modifier = Modifier.height(8.dp))
            CyberCommandCard(
                accentColor = NexorAmber,
                modifier = Modifier.testTag("restricted_settings_guide_banner")
            ) {
                Text(
                    text = "Restricted Settings Detected (Android 13-16 / ColorOS)",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = NexorAmber
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "If Accessibility or Notification Listener toggles appear blocked/greyed out on sideloaded builds, open App Info -> ⋮ -> Allow restricted settings, then return and toggle them on.",
                    fontSize = 11.sp,
                    color = colorScheme.onSurfaceVariant,
                    lineHeight = 15.sp
                )
                Spacer(modifier = Modifier.height(6.dp))
                OutlinedButton(
                    onClick = { context.startActivity(viewModel.createAppInfoSettingsIntent()) },
                    border = BorderStroke(1.dp, NexorAmber.copy(alpha = 0.7f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = NexorAmber),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Open App Info", fontSize = 12.sp, softWrap = false)
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        val micItem = permissionSnapshot.itemFor(NexorPermissionEngine.PERM_MICROPHONE)
        DiagnosticCheckItem(
            title = "Microphone Access",
            description = micItem?.restrictedReason ?: "Required for offline \"Hey NR\" wake-word and voice recognition.",
            state = micItem?.state ?: if (diagnostics.hasMicPermission) PermissionState.GRANTED else PermissionState.NOT_GRANTED,
            icon = Icons.Default.Mic,
            onFixClick = { runtimePermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) }
        )

        Spacer(modifier = Modifier.height(10.dp))

        val contactsState = permissionSnapshot.itemFor(NexorPermissionEngine.PERM_CONTACTS)?.state
            ?: if (diagnostics.hasContactsPermission) PermissionState.GRANTED else PermissionState.NOT_GRANTED
        val callState = permissionSnapshot.itemFor(NexorPermissionEngine.PERM_CALL_PHONE)?.state
            ?: if (diagnostics.hasCallPermission) PermissionState.GRANTED else PermissionState.NOT_GRANTED
        val contactsAndCallState = when {
            contactsState == PermissionState.GRANTED && callState == PermissionState.GRANTED -> PermissionState.GRANTED
            contactsState == PermissionState.RESTRICTED_OR_UNAVAILABLE || callState == PermissionState.RESTRICTED_OR_UNAVAILABLE -> PermissionState.RESTRICTED_OR_UNAVAILABLE
            else -> PermissionState.NOT_GRANTED
        }
        DiagnosticCheckItem(
            title = "Contacts & Call Access",
            description = "Resolves contact names locally and prepares confirmed phone calls.",
            state = contactsAndCallState,
            icon = Icons.Default.Call,
            onFixClick = {
                if (contactsState != PermissionState.GRANTED) {
                    runtimePermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                } else {
                    context.startActivity(viewModel.createAppInfoSettingsIntent())
                }
            }
        )

        Spacer(modifier = Modifier.height(10.dp))

        val notifItem = permissionSnapshot.itemFor(NexorPermissionEngine.PERM_NOTIFICATION_LISTENER)
        DiagnosticCheckItem(
            title = "Notification Listener Access",
            description = notifItem?.let {
                "${it.serviceBindingDetail ?: ""} • ${it.restrictedReason ?: "Reads unread notifications and WhatsApp messages aloud."}"
            } ?: "Required for reading unread notifications and WhatsApp messages aloud.",
            state = notifItem?.state ?: diagnostics.notificationListenerPermissionState,
            icon = Icons.Default.Notifications,
            onFixClick = { context.startActivity(viewModel.createNotificationListenerSettingsIntent()) }
        )

        Spacer(modifier = Modifier.height(10.dp))

        val postNotifItem = permissionSnapshot.itemFor(NexorPermissionEngine.PERM_POST_NOTIFICATIONS)
        DiagnosticCheckItem(
            title = "Notification Permission (Android 13+)",
            description = postNotifItem?.diagnosticDetail ?: "Allows persistent alarms, reminders, call controls, and foreground voice status.",
            state = postNotifItem?.state ?: if (diagnostics.hasNotificationPermission) PermissionState.GRANTED else PermissionState.NOT_GRANTED,
            icon = Icons.Default.Notifications,
            modifier = Modifier.testTag("diag_post_notifications_card"),
            onFixClick = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    runtimePermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    context.startActivity(viewModel.createAppInfoSettingsIntent())
                }
            }
        )

        Spacer(modifier = Modifier.height(10.dp))

        val exactAlarmItem = permissionSnapshot.itemFor(NexorPermissionEngine.PERM_EXACT_ALARMS)
        DiagnosticCheckItem(
            title = "Exact Alarms & Reminders",
            description = exactAlarmItem?.diagnosticDetail ?: "Fires scheduled alarms and reminders on the exact minute even in Doze mode.",
            state = exactAlarmItem?.state ?: if (permissionSnapshot.isExactAlarmsGranted) PermissionState.GRANTED else PermissionState.NOT_GRANTED,
            icon = Icons.Default.Alarm,
            modifier = Modifier.testTag("diag_exact_alarms_card"),
            onFixClick = {
                context.startActivity(viewModel.createPermissionSettingsIntent(NexorPermissionEngine.PERM_EXACT_ALARMS))
            }
        )

        Spacer(modifier = Modifier.height(10.dp))

        val mediaAudioItem = permissionSnapshot.itemFor(NexorPermissionEngine.PERM_MEDIA_AUDIO)
        DiagnosticCheckItem(
            title = "Music & Local Audio Access",
            description = mediaAudioItem?.diagnosticDetail ?: "Indexes on-device tracks in MediaStore so NEXOR Music Player can play local songs.",
            state = mediaAudioItem?.state ?: if (permissionSnapshot.isMediaAudioGranted) PermissionState.GRANTED else PermissionState.NOT_GRANTED,
            icon = Icons.Default.LibraryMusic,
            modifier = Modifier.testTag("diag_media_audio_card"),
            onFixClick = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    runtimePermissionLauncher.launch(Manifest.permission.READ_MEDIA_AUDIO)
                } else {
                    context.startActivity(viewModel.createAppInfoSettingsIntent())
                }
            }
        )

        Spacer(modifier = Modifier.height(10.dp))

        val accItem = permissionSnapshot.itemFor(NexorPermissionEngine.PERM_ACCESSIBILITY)
        DiagnosticCheckItem(
            title = "Accessibility Navigation Service",
            description = accItem?.let {
                "${it.serviceBindingDetail ?: ""} • ${it.restrictedReason ?: "Optional permission enabling Home / Back / Recents navigation by voice."}"
            } ?: "Optional permission enabling Home / Back / Recents navigation by voice.",
            state = accItem?.state ?: diagnostics.accessibilityPermissionState,
            icon = Icons.Default.AccessibilityNew,
            onFixClick = { context.startActivity(viewModel.createAccessibilitySettingsIntent()) }
        )

        Spacer(modifier = Modifier.height(10.dp))

        val batteryItem = permissionSnapshot.itemFor(NexorPermissionEngine.PERM_BATTERY_EXEMPTION)
        DiagnosticCheckItem(
            title = "ColorOS Battery Optimization Exception",
            description = "Recommended on OPPO CPH2667: Settings > Battery > App battery management > Allow background activity & auto-launch.",
            state = batteryItem?.state ?: if (diagnostics.isBatteryOptimizedIgnored) PermissionState.GRANTED else PermissionState.NOT_GRANTED,
            icon = Icons.Default.BatteryAlert,
            onFixClick = { context.startActivity(viewModel.createPermissionSettingsIntent(NexorPermissionEngine.PERM_BATTERY_EXEMPTION)) }
        )

        Spacer(modifier = Modifier.height(10.dp))

        val phoneStatePerm = permissionSnapshot.itemFor(NexorPermissionEngine.PERM_READ_PHONE_STATE)?.state
            ?: if (diagnostics.hasReadPhoneStatePermission) PermissionState.GRANTED else PermissionState.NOT_GRANTED
        val answerCallsPerm = permissionSnapshot.itemFor(NexorPermissionEngine.PERM_ANSWER_PHONE_CALLS)?.state
            ?: if (diagnostics.hasAnswerPhoneCallsPermission) PermissionState.GRANTED else PermissionState.NOT_GRANTED
        val telecomPermState = when {
            phoneStatePerm == PermissionState.GRANTED && answerCallsPerm == PermissionState.GRANTED -> PermissionState.GRANTED
            phoneStatePerm == PermissionState.RESTRICTED_OR_UNAVAILABLE || answerCallsPerm == PermissionState.RESTRICTED_OR_UNAVAILABLE -> PermissionState.RESTRICTED_OR_UNAVAILABLE
            else -> PermissionState.NOT_GRANTED
        }
        DiagnosticCheckItem(
            title = "Telecom Phone State & Answer Permissions",
            description = "READ_PHONE_STATE & ANSWER_PHONE_CALLS for Telecom call controls when Phone & Calls features are used.",
            state = telecomPermState,
            icon = Icons.Default.Call,
            onFixClick = { context.startActivity(viewModel.createAppInfoSettingsIntent()) }
        )

        Spacer(modifier = Modifier.height(10.dp))

        val dialerItem = permissionSnapshot.itemFor(NexorPermissionEngine.PERM_DEFAULT_DIALER)
        DiagnosticCheckItem(
            title = "Default Phone App Role (Optional)",
            description = dialerItem?.diagnosticDetail ?: if (diagnostics.isNexorDefaultDialer) {
                "NEXOR holds Android ROLE_DIALER for Telecom InCallService UI."
            } else {
                "System Phone app remains default (recommended unless testing NEXOR dialer UI)."
            },
            state = dialerItem?.state ?: diagnostics.dialerPermissionState,
            icon = Icons.Default.Shield,
            onFixClick = {
                val reqIntent = viewModel.createRequestDefaultDialerIntent()
                if (reqIntent != null) {
                    context.startActivity(reqIntent)
                } else {
                    context.startActivity(viewModel.createDefaultAppsSettingsIntent())
                }
            }
        )

        Spacer(modifier = Modifier.height(10.dp))

        val deviceAdminItem = permissionSnapshot.itemFor(NexorPermissionEngine.PERM_DEVICE_ADMIN)
        DiagnosticCheckItem(
            title = "Device Admin Screen Lock (Optional)",
            description = deviceAdminItem?.diagnosticDetail
                ?: "Enables lockScreen() fallback via DevicePolicyManager if Accessibility lock is off.",
            state = deviceAdminItem?.state
                ?: if (diagnostics.hasDeviceAdminLock) PermissionState.GRANTED else PermissionState.NOT_GRANTED,
            icon = Icons.Default.Lock,
            modifier = Modifier.testTag("diag_device_admin_card"),
            onFixClick = {
                context.startActivity(viewModel.createPermissionSettingsIntent(NexorPermissionEngine.PERM_DEVICE_ADMIN))
            }
        )

        Spacer(modifier = Modifier.height(10.dp))

        val btItem = permissionSnapshot.itemFor(NexorPermissionEngine.PERM_BLUETOOTH_CONNECT)
        DiagnosticCheckItem(
            title = "Bluetooth Audio Connect (Android 12+)",
            description = btItem?.diagnosticDetail
                ?: "Detects Bluetooth headset output routing for Music & VoIP Receptionist audio.",
            state = btItem?.state
                ?: if (diagnostics.hasBluetoothConnectPermission) PermissionState.GRANTED else PermissionState.NOT_GRANTED,
            icon = Icons.Default.Bluetooth,
            modifier = Modifier.testTag("diag_bluetooth_connect_card"),
            onFixClick = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    runtimePermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                } else {
                    context.startActivity(viewModel.createAppInfoSettingsIntent())
                }
            }
        )

        Spacer(modifier = Modifier.height(14.dp))

        // SIP & VoIP Readiness Summary Card
        CyberCommandCard(modifier = Modifier.testTag("diag_sip_readiness_card")) {
            CyberSectionHeader(
                title = "SIP & VOIP READINESS",
                icon = Icons.Default.PhoneInTalk,
                badgeText = sipEngineState.registrationStatus.name,
                badgeColor = if (sipEngineState.registrationStatus == com.example.engine.call.SipRegistrationStatus.REGISTERED) NexorNeonGreen else colorScheme.primary
            )
            Spacer(modifier = Modifier.height(8.dp))
            DiagnosticRow("SIP Mode Enabled", if (settings.voipSipEnabled) "YES (${settings.voipSipTransport} :${settings.voipSipPort})" else "Standby / Self-Managed VoIP")
            DiagnosticRow("Registration Status", sipEngineState.lastStatusMessage)
            DiagnosticRow("STUN Public Mapping", sipEngineState.publicMappedIp?.let { "$it:${sipEngineState.publicMappedPort}" } ?: "Not probed yet")
            DiagnosticRow("Carrier SIM Auto-Answer", "Permanently Locked OFF", NexorNeonGreen)
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Wake-Word Offline KWS Diagnostics Card (Part 8)
        CyberCommandCard(modifier = Modifier.testTag("wake_word_kws_diagnostics_card")) {
            CyberSectionHeader(
                title = "WAKE-WORD OFFLINE KWS",
                icon = Icons.Default.GraphicEq,
                badgeText = if (wakeWordDiagnostics.isListening) "LISTENING" else "IDLE",
                badgeColor = if (wakeWordDiagnostics.isListening) NexorNeonGreen else colorScheme.primary
            )
            Spacer(modifier = Modifier.height(8.dp))
            DiagnosticRow("Detector Engine", wakeWordDiagnostics.engineModeLabel)
            DiagnosticRow("Sample Rate / DSP", "${wakeWordDiagnostics.sampleRateHz} Hz • AEC=${wakeWordDiagnostics.echoCancelerActive} • NS=${wakeWordDiagnostics.noiseSuppressorActive}")
            DiagnosticRow("KWS Score / Threshold", "${"%.2f".format(wakeWordDiagnostics.lastKwsScore)} / ${"%.2f".format(wakeWordDiagnostics.activeThreshold)}")
            DiagnosticRow("Triggers (OK / Rejected)", "${wakeWordDiagnostics.acceptedTriggers} accepted • ${wakeWordDiagnostics.rejectedFalseTriggers} rejected")
            DiagnosticRow("Owner Calibration", if (wakeWordDiagnostics.hasCustomCalibration) "Calibrated Signature Active" else "Default \"Hey NR\" Profile")

            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Wake-Word Sensitivity: ${"%.2f".format(settings.wakeWordSensitivity)}",
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = colorScheme.onSurface
            )
            Slider(
                value = settings.wakeWordSensitivity,
                onValueChange = { viewModel.updateWakeWordSensitivity(it) },
                valueRange = 0.35f..0.95f,
                modifier = Modifier.testTag("diag_wake_word_sensitivity_slider")
            )
            OutlinedButton(
                onClick = { viewModel.resetWakeWordCalibration() },
                border = BorderStroke(1.dp, NexorAmber.copy(alpha = 0.7f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = NexorAmber),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("diag_reset_wake_calibration_btn")
            ) {
                Text("Reset Wake-Word Calibration", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        OutlinedButton(
            onClick = onOpenPrivacyDashboard,
            border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.65f)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = colorScheme.primary),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("diagnostics_privacy_button")
        ) {
            Icon(Icons.Default.Shield, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Open Privacy & Security Dashboard", fontWeight = FontWeight.Bold)
        }
        Spacer(modifier = Modifier.height(16.dp))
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
            modifier = Modifier
                .weight(0.42f)
                .padding(end = 8.dp)
        )
        Text(
            text = value,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = highlightColor ?: colorScheme.onSurface,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(0.58f)
        )
    }
}

@Composable
private fun DiagnosticCheckItem(
    title: String,
    description: String,
    state: PermissionState,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    onFixClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val isGranted = state == PermissionState.GRANTED
    val statusColor = when (state) {
        PermissionState.GRANTED -> NexorNeonGreen
        PermissionState.NOT_GRANTED -> NexorAmber
        PermissionState.RESTRICTED_OR_UNAVAILABLE -> NexorCrimson
    }
    CyberCommandCard(isHighlighted = isGranted, accentColor = statusColor, modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = statusColor,
                    modifier = Modifier.size(20.dp)
                )

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = title,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface,
                            modifier = Modifier.weight(1f).padding(end = 6.dp)
                        )
                        CyberBadge(text = state.name, color = statusColor)
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = description,
                        fontSize = 11.sp,
                        color = colorScheme.onSurfaceVariant,
                        lineHeight = 15.sp
                    )
                }
            }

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
                    border = BorderStroke(1.dp, statusColor.copy(alpha = 0.65f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = statusColor),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(text = "Open Settings", fontSize = 11.sp, softWrap = false, maxLines = 1)
                }
            }
        }
    }
}
