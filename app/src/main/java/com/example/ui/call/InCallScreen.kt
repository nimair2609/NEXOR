package com.example.ui.call

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AddIcCall
import androidx.compose.material.icons.filled.BluetoothAudio
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.Hearing
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Message
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SwapCalls
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.call.CallAiState
import com.example.engine.call.CallAiUiState
import com.example.engine.call.ReceptionistStage
import com.example.engine.call.ReceptionistUiState
import com.example.telecom.CallAudioRoute
import com.example.telecom.ManagedCallUiModel
import com.example.telecom.NexorCallState
import com.example.telecom.TelecomUiState
import com.example.ui.components.CyberBadge

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun InCallScreen(
    telecomState: TelecomUiState,
    aiState: CallAiUiState,
    formatDuration: (Long) -> String,
    onAnswer: (String?) -> Unit,
    onReject: (String?) -> Unit,
    onDisconnect: (String?) -> Unit,
    onToggleMute: () -> Unit,
    onSelectAudioRoute: (CallAudioRoute) -> Unit,
    onToggleHold: (String?) -> Unit,
    onSwapCalls: () -> Unit,
    onPlayDtmf: (Char) -> Unit,
    onStopDtmf: () -> Unit,
    onActivateAi: (ManagedCallUiModel?) -> Unit,
    onStopAi: () -> Unit,
    onCloseScreen: () -> Unit,
    modifier: Modifier = Modifier,
    onRejectWithMessage: (String?, String) -> Unit = { callId, _ -> onReject(callId) },
    onAddCall: () -> Unit = {},
    compactMode: Boolean = false,
    receptionistState: ReceptionistUiState = ReceptionistUiState(),
    onNexorHandle: (String?) -> Unit = {}
) {
    val primaryCall = telecomState.primaryCall
    val secondaryCall = telecomState.secondaryCall

    var showDtmfPad by remember { mutableStateOf(false) }
    var dtmfDigits by remember { mutableStateOf("") }
    var showAiBlockedDialog by remember { mutableStateOf(false) }
    var showQuickReplySheet by remember { mutableStateOf(false) }
    var showMoreSheet by remember { mutableStateOf(false) }

    val pulseTransition = rememberInfiniteTransition(label = "callRingPulse")
    val ringGlowAlpha by pulseTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(animation = tween(1400), repeatMode = RepeatMode.Reverse),
        label = "ringGlowAlpha"
    )

    if (showAiBlockedDialog) {
        AlertDialog(
            onDismissRequest = { showAiBlockedDialog = false },
            containerColor = PhoneColors.NavySurface,
            title = { Text("SIM AI Voice Blocked on Device", fontWeight = FontWeight.Bold, color = PhoneColors.TextPrimary) },
            text = {
                Text(
                    text = aiState.feasibilityReport.summaryMessage +
                        "\n\nNormal calling, mute, speaker, hold, and Bluetooth routing continue working reliably.",
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = PhoneColors.TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = { showAiBlockedDialog = false },
                    colors = ButtonDefaults.buttonColors(containerColor = PhoneColors.ElectricBlue)
                ) {
                    Text("Understood")
                }
            }
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(PhoneColors.NavyBg, PhoneColors.NavyBgElevated, PhoneColors.NavyBg)
                )
            )
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.Center
    ) {
        if (primaryCall == null) {
            Column(
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Call Ended",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = PhoneColors.TextPrimary
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = telecomState.lastEndedSummaryCandidate?.let {
                        "${it.callerLabel} • ${formatDuration(it.durationSeconds)}"
                    } ?: "No active SIM call.",
                    fontSize = 14.sp,
                    color = PhoneColors.TextMuted
                )
                Spacer(modifier = Modifier.height(22.dp))
                Button(
                    onClick = onCloseScreen,
                    colors = ButtonDefaults.buttonColors(containerColor = PhoneColors.ElectricBlue),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.height(48.dp).testTag("incall_close_button")
                ) {
                    Text("Close", fontWeight = FontWeight.Bold)
                }
            }
            return@Box
        }

        Column(
            modifier = Modifier
                .widthIn(max = 540.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top Status + SIM Badge + Secondary Call Header
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f, fill = false)
                    ) {
                        Surface(
                            color = if (primaryCall.isEmergency) PhoneColors.Red.copy(alpha = 0.22f) else PhoneColors.NavyCard,
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(
                                1.dp,
                                if (primaryCall.isEmergency) PhoneColors.Red else PhoneColors.BorderBright
                            )
                        ) {
                            Text(
                                text = when {
                                    primaryCall.isEmergency -> "EMERGENCY CALL"
                                    primaryCall.state == NexorCallState.RINGING -> "INCOMING CALL"
                                    primaryCall.state == NexorCallState.HOLDING -> "ON HOLD"
                                    primaryCall.state == NexorCallState.DIALING -> "Calling…"
                                    primaryCall.state == NexorCallState.CONNECTING -> "Connecting…"
                                    primaryCall.state == NexorCallState.ACTIVE -> "ACTIVE • ${formatDuration(primaryCall.durationSeconds)}"
                                    else -> primaryCall.state.name
                                },
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (primaryCall.isEmergency) PhoneColors.Red else PhoneColors.AquaCyan,
                                maxLines = 1,
                                modifier = Modifier
                                    .padding(horizontal = 12.dp, vertical = 5.dp)
                                    .testTag("incall_outgoing_status")
                            )
                        }

                        val simBadgeText = primaryCall.simLabel?.takeIf { it.isNotBlank() } ?: "SIM 1"
                        SimPillBadge(
                            simLabel = simBadgeText,
                            selected = false,
                            modifier = Modifier.testTag("incall_sim_badge")
                        )
                    }

                    val aiPillColor = when (aiState.state) {
                        CallAiState.LISTENING, CallAiState.SPEAKING -> PhoneColors.Green
                        CallAiState.PROCESSING -> PhoneColors.Amber
                        CallAiState.ERROR, CallAiState.INTERRUPTED -> PhoneColors.Red
                        else -> PhoneColors.TextMuted
                    }
                    CyberBadge(
                        text = "AI: ${aiState.state.name}",
                        color = aiPillColor,
                        modifier = Modifier.testTag("incall_ai_state_badge")
                    )
                }

                if (secondaryCall != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    HorizontalDivider(color = PhoneColors.Border)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Second Call: ${secondaryCall.displayLabel}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = PhoneColors.TextPrimary
                            )
                            Text(
                                text = secondaryCall.state.name,
                                fontSize = 10.sp,
                                color = PhoneColors.TextMuted
                            )
                        }
                        OutlinedButton(
                            onClick = onSwapCalls,
                            border = BorderStroke(1.dp, PhoneColors.BorderBright),
                            modifier = Modifier.testTag("incall_swap_button")
                        ) {
                            Icon(Icons.Default.SwapCalls, contentDescription = "Swap calls", modifier = Modifier.size(16.dp), tint = PhoneColors.AquaCyan)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Swap", fontSize = 12.sp, color = PhoneColors.TextPrimary)
                        }
                    }
                    HorizontalDivider(color = PhoneColors.Border)
                }

                Spacer(modifier = Modifier.height(if (compactMode || primaryCall.state == NexorCallState.RINGING) 8.dp else 18.dp))

                // Glowing Navy & Electric Blue Avatar Ring
                val ringOuterSize = if (compactMode || primaryCall.state == NexorCallState.RINGING) 74.dp else 96.dp
                val ringAvatarSize = if (compactMode || primaryCall.state == NexorCallState.RINGING) 66.dp else 84.dp
                Box(
                    modifier = Modifier
                        .size(ringOuterSize)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                listOf(
                                    PhoneColors.ElectricBlue.copy(alpha = ringGlowAlpha * 0.45f),
                                    Color.Transparent
                                )
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    ContactAvatarRing(
                        name = primaryCall.displayLabel,
                        photoUri = primaryCall.contactPhotoUri,
                        size = ringAvatarSize,
                        ringGlow = true
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = primaryCall.displayLabel,
                    fontSize = if (compactMode || primaryCall.state == NexorCallState.RINGING) 21.sp else 25.sp,
                    fontWeight = FontWeight.Bold,
                    color = PhoneColors.TextPrimary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("incall_caller_name")
                )

                if (primaryCall.phoneNumber.isNotBlank() && primaryCall.phoneNumber != primaryCall.displayLabel) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = primaryCall.phoneNumber,
                        fontSize = 15.sp,
                        color = PhoneColors.TextSecondary,
                        modifier = Modifier.testTag("incall_caller_number")
                    )
                }

                when (primaryCall.state) {
                    NexorCallState.ACTIVE, NexorCallState.HOLDING -> {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = formatDuration(primaryCall.durationSeconds),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = PhoneColors.AquaCyan,
                            modifier = Modifier.testTag("incall_duration")
                        )
                    }
                    NexorCallState.DIALING, NexorCallState.CONNECTING -> {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Calling…",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = PhoneColors.AquaCyan
                        )
                    }
                    else -> Unit
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Honest AI Call Assistant Card
            if (!primaryCall.isEmergency) {
                Surface(
                    color = PhoneColors.NavyCard.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, PhoneColors.Border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(
                                    imageVector = if (aiState.isSupportedOnDevice) Icons.Default.Psychology else Icons.Default.Info,
                                    contentDescription = "AI Call Assistant",
                                    tint = if (aiState.isSupportedOnDevice) PhoneColors.AquaCyan else PhoneColors.Amber,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text(
                                        text = if (receptionistState.bossDecision == "NEXOR_HANDLE") {
                                            "NEXOR AI Receptionist • ${receptionistState.stage.name}"
                                        } else {
                                            "NEXOR AI Call Assistant"
                                        },
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = PhoneColors.TextPrimary
                                    )
                                    Text(
                                        text = when {
                                            receptionistState.stage == ReceptionistStage.SIM_BLOCKED ->
                                                receptionistState.statusDetail
                                            receptionistState.bossDecision == "NEXOR_HANDLE" ->
                                                "Consent: ${receptionistState.recordingConsentStatus} • ${receptionistState.statusDetail}"
                                            else -> aiState.statusMessage
                                        },
                                        fontSize = 11.sp,
                                        color = if (receptionistState.stage == ReceptionistStage.SIM_BLOCKED) PhoneColors.Amber else PhoneColors.TextMuted,
                                        lineHeight = 14.sp
                                    )
                                }
                            }
                            if (!aiState.isSupportedOnDevice && !primaryCall.isVoipSession) {
                                TextButton(
                                    onClick = { showAiBlockedDialog = true },
                                    modifier = Modifier.testTag("incall_ai_details_button")
                                ) {
                                    Text("Why?", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = PhoneColors.AquaCyan)
                                }
                            }
                        }

                        if ((aiState.isMasterEnabled && aiState.isSupportedOnDevice) || primaryCall.isVoipSession) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                val isAiRunning = aiState.state == CallAiState.LISTENING ||
                                    aiState.state == CallAiState.PROCESSING ||
                                    aiState.state == CallAiState.SPEAKING

                                Button(
                                    onClick = {
                                        if (primaryCall.isVoipSession) onNexorHandle(primaryCall.callId)
                                        else onActivateAi(primaryCall)
                                    },
                                    enabled = !isAiRunning,
                                    colors = ButtonDefaults.buttonColors(containerColor = PhoneColors.ElectricBlue),
                                    modifier = Modifier.weight(1f).testTag("incall_start_ai_button")
                                ) {
                                    Text(if (primaryCall.isVoipSession) "NEXOR Handle" else "Activate AI", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }

                                OutlinedButton(
                                    onClick = onStopAi,
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = PhoneColors.Red),
                                    border = BorderStroke(1.dp, PhoneColors.Red.copy(alpha = 0.6f)),
                                    modifier = Modifier.weight(1f).testTag("incall_stop_ai_button")
                                ) {
                                    Icon(Icons.Default.Stop, contentDescription = "Stop AI", modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Stop AI", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        } else if (aiState.state == CallAiState.ERROR) {
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedButton(
                                onClick = onStopAi,
                                border = BorderStroke(1.dp, PhoneColors.BorderBright),
                                modifier = Modifier.fillMaxWidth().testTag("incall_return_normal_button")
                            ) {
                                Text("Return to Normal Call Controls", fontSize = 12.sp, color = PhoneColors.TextPrimary)
                            }
                        }
                    }
                }
            } else {
                Surface(
                    color = PhoneColors.Red.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, PhoneColors.Red.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Warning, contentDescription = null, tint = PhoneColors.Red)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Emergency call detected. AI Call Assistant is permanently locked OFF.",
                            fontSize = 12.sp,
                            color = PhoneColors.TextPrimary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Primary Controls Section by Call State
            when (primaryCall.state) {
                NexorCallState.RINGING -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        AudioRouteRow(
                            telecomState = telecomState,
                            onSelectAudioRoute = onSelectAudioRoute
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = { onReject(primaryCall.callId) },
                                colors = ButtonDefaults.buttonColors(containerColor = PhoneColors.Red, contentColor = Color.White),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.weight(1f).height(50.dp).testTag("incall_reject_button")
                            ) {
                                Icon(Icons.Default.CallEnd, contentDescription = "Decline call")
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Decline", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                            Button(
                                onClick = { onAnswer(primaryCall.callId) },
                                colors = ButtonDefaults.buttonColors(containerColor = PhoneColors.Green, contentColor = PhoneColors.NavyBg),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.weight(1f).height(50.dp).testTag("incall_answer_button")
                            ) {
                                Icon(Icons.Default.Call, contentDescription = "Answer call myself")
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Answer", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
                        ) {
                            Button(
                                onClick = { onNexorHandle(primaryCall.callId) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = PhoneColors.ElectricBlue,
                                    contentColor = Color.White
                                ),
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier.height(40.dp).testTag("incall_nexor_handle_button")
                            ) {
                                Icon(Icons.Default.Psychology, contentDescription = "NEXOR handle call", modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("NEXOR Handle", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = { showQuickReplySheet = true },
                                border = BorderStroke(1.dp, PhoneColors.BorderBright),
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier.height(40.dp).testTag("incall_quick_reply_button")
                            ) {
                                Icon(Icons.Default.Message, contentDescription = "Decline with message", tint = PhoneColors.AquaCyan, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Message", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = PhoneColors.TextPrimary)
                            }
                        }
                    }
                }

                NexorCallState.DIALING, NexorCallState.CONNECTING -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CallActionTile(
                                icon = if (telecomState.isMuted) Icons.Default.MicOff else Icons.Default.Mic,
                                label = if (telecomState.isMuted) "Unmute" else "Mute",
                                isActive = telecomState.isMuted,
                                enabled = true,
                                testTag = "incall_mute_button",
                                modifier = Modifier.weight(1f),
                                onClick = onToggleMute
                            )
                            CallActionTile(
                                icon = Icons.AutoMirrored.Filled.VolumeUp,
                                label = "Speaker",
                                isActive = telecomState.currentAudioRoute == CallAudioRoute.SPEAKER,
                                enabled = true,
                                testTag = "incall_speaker_button",
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    onSelectAudioRoute(
                                        if (telecomState.currentAudioRoute == CallAudioRoute.SPEAKER) {
                                            CallAudioRoute.EARPIECE
                                        } else {
                                            CallAudioRoute.SPEAKER
                                        }
                                    )
                                }
                            )
                        }
                        Spacer(modifier = Modifier.height(18.dp))
                        Button(
                            onClick = { onDisconnect(primaryCall.callId) },
                            colors = ButtonDefaults.buttonColors(containerColor = PhoneColors.Red, contentColor = Color.White),
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth().height(58.dp).testTag("incall_end_button")
                        ) {
                            Icon(Icons.Default.CallEnd, contentDescription = "Cancel outgoing call")
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Cancel", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                else -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // Row 1: Mute | Keypad | Speaker
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CallActionTile(
                                icon = if (telecomState.isMuted) Icons.Default.MicOff else Icons.Default.Mic,
                                label = if (telecomState.isMuted) "Unmute" else "Mute",
                                isActive = telecomState.isMuted,
                                enabled = true,
                                testTag = "incall_mute_button",
                                modifier = Modifier.weight(1f),
                                onClick = onToggleMute
                            )
                            CallActionTile(
                                icon = Icons.Default.Dialpad,
                                label = "Keypad",
                                isActive = showDtmfPad,
                                enabled = true,
                                testTag = "incall_keypad_button",
                                modifier = Modifier.weight(1f),
                                onClick = { showDtmfPad = !showDtmfPad }
                            )
                            CallActionTile(
                                icon = Icons.AutoMirrored.Filled.VolumeUp,
                                label = "Speaker",
                                isActive = telecomState.currentAudioRoute == CallAudioRoute.SPEAKER,
                                enabled = true,
                                testTag = "incall_speaker_button",
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    onSelectAudioRoute(
                                        if (telecomState.currentAudioRoute == CallAudioRoute.SPEAKER) {
                                            CallAudioRoute.EARPIECE
                                        } else {
                                            CallAudioRoute.SPEAKER
                                        }
                                    )
                                }
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // Row 2: Add Call | Hold | Bluetooth | More
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CallActionTile(
                                icon = Icons.Default.AddIcCall,
                                label = "Add Call",
                                isActive = false,
                                enabled = true,
                                testTag = "incall_add_call_button",
                                modifier = Modifier.weight(1f),
                                onClick = onAddCall
                            )
                            CallActionTile(
                                icon = if (primaryCall.state == NexorCallState.HOLDING) Icons.Default.PlayArrow else Icons.Default.Pause,
                                label = if (primaryCall.state == NexorCallState.HOLDING) "Resume" else "Hold",
                                isActive = primaryCall.state == NexorCallState.HOLDING,
                                enabled = primaryCall.canHold || primaryCall.state == NexorCallState.ACTIVE || primaryCall.state == NexorCallState.HOLDING,
                                testTag = "incall_hold_button",
                                modifier = Modifier.weight(1f),
                                onClick = { onToggleHold(primaryCall.callId) }
                            )
                            CallActionTile(
                                icon = Icons.Default.BluetoothAudio,
                                label = "Bluetooth",
                                isActive = telecomState.currentAudioRoute == CallAudioRoute.BLUETOOTH,
                                enabled = telecomState.supportedAudioRoutes.contains(CallAudioRoute.BLUETOOTH),
                                testTag = "incall_bluetooth_button",
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    onSelectAudioRoute(
                                        if (telecomState.currentAudioRoute == CallAudioRoute.BLUETOOTH) {
                                            CallAudioRoute.EARPIECE
                                        } else {
                                            CallAudioRoute.BLUETOOTH
                                        }
                                    )
                                }
                            )
                            CallActionTile(
                                icon = Icons.Default.MoreHoriz,
                                label = "More",
                                isActive = showMoreSheet,
                                enabled = true,
                                testTag = "incall_more_button",
                                modifier = Modifier.weight(1f),
                                onClick = { showMoreSheet = true }
                            )
                        }

                        AnimatedVisibility(visible = showDtmfPad) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 12.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(PhoneColors.NavyCard)
                                    .padding(12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                if (dtmfDigits.isNotEmpty()) {
                                    Text(
                                        text = dtmfDigits,
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = PhoneColors.AquaCyan,
                                        modifier = Modifier.padding(bottom = 8.dp)
                                    )
                                }
                                val rows = listOf(
                                    listOf('1', '2', '3'),
                                    listOf('4', '5', '6'),
                                    listOf('7', '8', '9'),
                                    listOf('*', '0', '#')
                                )
                                rows.forEach { rowDigits ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        rowDigits.forEach { digit ->
                                            OutlinedButton(
                                                onClick = {
                                                    dtmfDigits += digit
                                                    onPlayDtmf(digit)
                                                    onStopDtmf()
                                                },
                                                border = BorderStroke(1.dp, PhoneColors.BorderBright),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(48.dp)
                                                    .padding(vertical = 2.dp)
                                                    .testTag("dtmf_key_$digit")
                                            ) {
                                                Text(digit.toString(), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = PhoneColors.TextPrimary)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        Button(
                            onClick = { onDisconnect(primaryCall.callId) },
                            colors = ButtonDefaults.buttonColors(containerColor = PhoneColors.Red, contentColor = Color.White),
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth().height(58.dp).testTag("incall_end_button")
                        ) {
                            Icon(Icons.Default.CallEnd, contentDescription = "End call")
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("End Call", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }

    if (showQuickReplySheet && primaryCall != null) {
        val presets = listOf(
            "I'll call you right back",
            "In a meeting right now",
            "On my way",
            "Please text me"
        )
        ModalBottomSheet(
            onDismissRequest = { showQuickReplySheet = false },
            containerColor = PhoneColors.NavySurface,
            contentColor = PhoneColors.TextPrimary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Decline with Quick Reply",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = PhoneColors.TextPrimary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    presets.forEach { preset ->
                        SuggestionChip(
                            onClick = {
                                showQuickReplySheet = false
                                onRejectWithMessage(primaryCall.callId, preset)
                            },
                            label = { Text(preset, color = PhoneColors.TextPrimary, fontSize = 13.sp) },
                            colors = SuggestionChipDefaults.suggestionChipColors(containerColor = PhoneColors.NavyCard),
                            border = BorderStroke(1.dp, PhoneColors.BorderBright)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }

    if (showMoreSheet) {
        ModalBottomSheet(
            onDismissRequest = { showMoreSheet = false },
            containerColor = PhoneColors.NavySurface,
            contentColor = PhoneColors.TextPrimary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "More Call Options",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = PhoneColors.TextPrimary
                )
                Text(
                    text = "Audio Output Route",
                    fontSize = 12.sp,
                    color = PhoneColors.TextMuted
                )
                AudioRouteRow(
                    telecomState = telecomState,
                    onSelectAudioRoute = { route ->
                        onSelectAudioRoute(route)
                        showMoreSheet = false
                    }
                )
                OutlinedButton(
                    onClick = {
                        showMoreSheet = false
                        onAddCall()
                    },
                    border = BorderStroke(1.dp, PhoneColors.BorderBright),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Icon(Icons.Default.AddIcCall, contentDescription = null, tint = PhoneColors.AquaCyan, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Add Another Call", color = PhoneColors.TextPrimary)
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun AudioRouteRow(
    telecomState: TelecomUiState,
    onSelectAudioRoute: (CallAudioRoute) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val routes = buildList {
            add(Triple(CallAudioRoute.EARPIECE, "Earpiece", Icons.Default.Hearing))
            add(Triple(CallAudioRoute.SPEAKER, "Speaker", Icons.AutoMirrored.Filled.VolumeUp))
            if (telecomState.supportedAudioRoutes.contains(CallAudioRoute.BLUETOOTH)) {
                add(Triple(CallAudioRoute.BLUETOOTH, "Bluetooth", Icons.Default.BluetoothAudio))
            }
        }
        routes.forEach { (route, label, icon) ->
            val selected = telecomState.currentAudioRoute == route
            Surface(
                color = if (selected) PhoneColors.ElectricBlue.copy(alpha = 0.22f) else PhoneColors.NavyCard,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(
                    1.dp,
                    if (selected) PhoneColors.AquaCyan else PhoneColors.Border
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onSelectAudioRoute(route) }
            ) {
                Row(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        tint = if (selected) PhoneColors.AquaCyan else PhoneColors.TextMuted,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = label,
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) PhoneColors.AquaCyan else PhoneColors.TextPrimary
                    )
                }
            }
        }
    }
}

@Composable
private fun CallActionTile(
    icon: ImageVector,
    label: String,
    isActive: Boolean,
    enabled: Boolean,
    testTag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        color = when {
            !enabled -> PhoneColors.NavyCard.copy(alpha = 0.35f)
            isActive -> PhoneColors.ElectricBlue.copy(alpha = 0.25f)
            else -> PhoneColors.NavyCard
        },
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(
            1.dp,
            if (isActive && enabled) PhoneColors.AquaCyan else PhoneColors.Border
        ),
        modifier = modifier
            .height(66.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = when {
                    !enabled -> PhoneColors.TextMuted.copy(alpha = 0.4f)
                    isActive -> PhoneColors.AquaCyan
                    else -> PhoneColors.TextPrimary
                },
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                color = if (!enabled) PhoneColors.TextMuted.copy(alpha = 0.4f) else PhoneColors.TextPrimary
            )
        }
    }
}
