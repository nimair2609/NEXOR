package com.example.ui.call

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
import androidx.compose.material.icons.filled.BluetoothAudio
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.Hearing
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SwapCalls
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.engine.call.CallAiState
import com.example.engine.call.CallAiUiState
import com.example.telecom.CallAudioRoute
import com.example.telecom.ManagedCallUiModel
import com.example.telecom.NexorCallState
import com.example.telecom.TelecomUiState
import com.example.ui.components.CyberBadge
import com.example.ui.theme.NexorAmber
import com.example.ui.theme.NexorCrimson
import com.example.ui.theme.NexorNeonGreen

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
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val primaryCall = telecomState.primaryCall
    val secondaryCall = telecomState.secondaryCall

    var showDtmfPad by remember { mutableStateOf(false) }
    var dtmfDigits by remember { mutableStateOf("") }
    var showAiBlockedDialog by remember { mutableStateOf(false) }

    if (showAiBlockedDialog) {
        AlertDialog(
            onDismissRequest = { showAiBlockedDialog = false },
            title = { Text("SIM AI Voice Blocked on Device", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    text = aiState.feasibilityReport.summaryMessage +
                        "\n\nNormal calling, mute, speaker, hold, and Bluetooth routing continue working reliably.",
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
            },
            confirmButton = {
                Button(onClick = { showAiBlockedDialog = false }) {
                    Text("Understood")
                }
            }
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.background)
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
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onBackground
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = telecomState.lastEndedSummaryCandidate?.let {
                        "${it.callerLabel} • ${formatDuration(it.durationSeconds)}"
                    } ?: "No active SIM call.",
                    fontSize = 14.sp,
                    color = colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(20.dp))
                Button(
                    onClick = onCloseScreen,
                    modifier = Modifier.testTag("incall_close_button")
                ) {
                    Text("Close")
                }
            }
            return@Box
        }

        Column(
            modifier = Modifier
                .widthIn(max = 540.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top Status + Secondary Call Swap Header
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = if (primaryCall.isEmergency) NexorCrimson.copy(alpha = 0.2f) else colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(
                            1.dp,
                            if (primaryCall.isEmergency) NexorCrimson else colorScheme.outline.copy(alpha = 0.55f)
                        ),
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .padding(end = 8.dp)
                    ) {
                        Text(
                            text = when {
                                primaryCall.isEmergency -> "EMERGENCY CALL"
                                primaryCall.state == NexorCallState.RINGING -> "INCOMING SIM CALL"
                                primaryCall.state == NexorCallState.HOLDING -> "CALL ON HOLD"
                                primaryCall.state == NexorCallState.DIALING -> "DIALING…"
                                primaryCall.state == NexorCallState.CONNECTING -> "CONNECTING…"
                                primaryCall.state == NexorCallState.ACTIVE -> "ACTIVE • ${formatDuration(primaryCall.durationSeconds)}"
                                else -> primaryCall.state.name
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (primaryCall.isEmergency) NexorCrimson else colorScheme.primary,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }

                    // AI State Pill
                    val aiPillColor = when (aiState.state) {
                        CallAiState.LISTENING, CallAiState.SPEAKING -> NexorNeonGreen
                        CallAiState.PROCESSING -> NexorAmber
                        CallAiState.ERROR, CallAiState.INTERRUPTED -> NexorCrimson
                        else -> colorScheme.onSurfaceVariant
                    }
                    CyberBadge(
                        text = "AI: ${aiState.state.name}",
                        color = aiPillColor,
                        modifier = Modifier.testTag("incall_ai_state_badge")
                    )
                }

                if (secondaryCall != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Card(
                        colors = CardDefaults.cardColors(containerColor = colorScheme.surfaceVariant),
                        border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.4f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Second Call: ${secondaryCall.displayLabel}",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colorScheme.onSurface
                                )
                                Text(
                                    text = secondaryCall.state.name,
                                    fontSize = 10.sp,
                                    color = colorScheme.onSurfaceVariant
                                )
                            }
                            OutlinedButton(
                                onClick = onSwapCalls,
                                modifier = Modifier.testTag("incall_swap_button")
                            ) {
                                Icon(Icons.Default.SwapCalls, contentDescription = "Swap calls", modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Swap", fontSize = 12.sp)
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(22.dp))

                // Caller Avatar + Identity
                Box(
                    modifier = Modifier
                        .size(88.dp)
                        .clip(CircleShape)
                        .background(colorScheme.primary.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    if (!primaryCall.contactPhotoUri.isNullOrBlank()) {
                        AsyncImage(
                            model = primaryCall.contactPhotoUri,
                            contentDescription = "Caller photo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        val initials = primaryCall.displayLabel
                            .trim()
                            .split(" ")
                            .mapNotNull { it.firstOrNull()?.uppercaseChar() }
                            .take(2)
                            .joinToString("")
                            .ifBlank { "NR" }
                        Text(
                            text = initials,
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.primary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = primaryCall.displayLabel,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onBackground,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("incall_caller_name")
                )

                if (primaryCall.phoneNumber.isNotBlank() && primaryCall.phoneNumber != primaryCall.displayLabel) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = primaryCall.phoneNumber,
                        fontSize = 15.sp,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("incall_caller_number")
                    )
                }

                if (primaryCall.state == NexorCallState.ACTIVE || primaryCall.state == NexorCallState.HOLDING) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = formatDuration(primaryCall.durationSeconds),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = NexorNeonGreen,
                        modifier = Modifier.testTag("incall_duration")
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // AI Call Assistant Status & Controls Card (Honest Gating)
            if (!primaryCall.isEmergency) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = colorScheme.surfaceVariant),
                    border = BorderStroke(
                        1.dp,
                        if (aiState.isSupportedOnDevice && aiState.isMasterEnabled) {
                            colorScheme.primary.copy(alpha = 0.6f)
                        } else {
                            colorScheme.outline.copy(alpha = 0.4f)
                        }
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(
                                    imageVector = if (aiState.isSupportedOnDevice) Icons.Default.Psychology else Icons.Default.Info,
                                    contentDescription = "AI Call Assistant",
                                    tint = if (aiState.isSupportedOnDevice) colorScheme.primary else NexorAmber,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text(
                                        text = "NEXOR AI Call Assistant",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = colorScheme.onSurface
                                    )
                                    Text(
                                        text = aiState.statusMessage,
                                        fontSize = 11.sp,
                                        color = colorScheme.onSurfaceVariant,
                                        lineHeight = 15.sp
                                    )
                                }
                            }

                            if (!aiState.isSupportedOnDevice) {
                                TextButton(
                                    onClick = { showAiBlockedDialog = true },
                                    modifier = Modifier.testTag("incall_ai_details_button")
                                ) {
                                    Text("Why?", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        if (aiState.isMasterEnabled && aiState.isSupportedOnDevice) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                val isAiRunning = aiState.state == CallAiState.LISTENING ||
                                    aiState.state == CallAiState.PROCESSING ||
                                    aiState.state == CallAiState.SPEAKING

                                Button(
                                    onClick = { onActivateAi(primaryCall) },
                                    enabled = !isAiRunning,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("incall_start_ai_button")
                                ) {
                                    Text("Activate AI", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }

                                OutlinedButton(
                                    onClick = onStopAi,
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = NexorCrimson),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("incall_stop_ai_button")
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
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("incall_return_normal_button")
                            ) {
                                Text("Return to Normal Call Controls", fontSize = 12.sp)
                            }
                        }
                    }
                }
            } else {
                Surface(
                    color = NexorCrimson.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, NexorCrimson.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Warning, contentDescription = null, tint = NexorCrimson)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Emergency call detected. AI Call Assistant is permanently locked OFF.",
                            fontSize = 12.sp,
                            color = colorScheme.onSurface
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Primary Controls Section
            if (primaryCall.state == NexorCallState.RINGING) {
                // Incoming Call Controls
                Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    AudioRouteRow(
                        telecomState = telecomState,
                        onSelectAudioRoute = onSelectAudioRoute
                    )
                    Spacer(modifier = Modifier.height(18.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Button(
                            onClick = { onReject(primaryCall.callId) },
                            colors = ButtonDefaults.buttonColors(containerColor = NexorCrimson, contentColor = Color.White),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(58.dp)
                                .testTag("incall_reject_button")
                        ) {
                            Icon(Icons.Default.CallEnd, contentDescription = "Decline call")
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Decline", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        }

                        Button(
                            onClick = { onAnswer(primaryCall.callId) },
                            colors = ButtonDefaults.buttonColors(containerColor = NexorNeonGreen, contentColor = Color.Black),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(58.dp)
                                .testTag("incall_answer_button")
                        ) {
                            Icon(Icons.Default.Call, contentDescription = "Answer call")
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Answer", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            } else {
                // Active / Ongoing Call Controls
                Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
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
                                val next = if (telecomState.currentAudioRoute == CallAudioRoute.SPEAKER) {
                                    CallAudioRoute.EARPIECE
                                } else {
                                    CallAudioRoute.SPEAKER
                                }
                                onSelectAudioRoute(next)
                            }
                        )
                        CallActionTile(
                            icon = Icons.Default.BluetoothAudio,
                            label = "Bluetooth",
                            isActive = telecomState.currentAudioRoute == CallAudioRoute.BLUETOOTH,
                            enabled = telecomState.supportedAudioRoutes.contains(CallAudioRoute.BLUETOOTH),
                            testTag = "incall_bluetooth_button",
                            modifier = Modifier.weight(1f),
                            onClick = {
                                val next = if (telecomState.currentAudioRoute == CallAudioRoute.BLUETOOTH) {
                                    CallAudioRoute.EARPIECE
                                } else {
                                    CallAudioRoute.BLUETOOTH
                                }
                                onSelectAudioRoute(next)
                            }
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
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
                            icon = Icons.Default.Dialpad,
                            label = "Keypad",
                            isActive = showDtmfPad,
                            enabled = true,
                            testTag = "incall_keypad_button",
                            modifier = Modifier.weight(1f),
                            onClick = { showDtmfPad = !showDtmfPad }
                        )
                    }

                    AnimatedVisibility(visible = showDtmfPad) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(colorScheme.surfaceVariant)
                                .padding(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            if (dtmfDigits.isNotEmpty()) {
                                Text(
                                    text = dtmfDigits,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colorScheme.primary,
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
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp)
                                                .padding(vertical = 2.dp)
                                                .testTag("dtmf_key_$digit")
                                        ) {
                                            Text(digit.toString(), fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    Button(
                        onClick = { onDisconnect(primaryCall.callId) },
                        colors = ButtonDefaults.buttonColors(containerColor = NexorCrimson, contentColor = Color.White),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(58.dp)
                            .testTag("incall_end_button")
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

@Composable
private fun AudioRouteRow(
    telecomState: TelecomUiState,
    onSelectAudioRoute: (CallAudioRoute) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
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
                color = if (selected) colorScheme.primary.copy(alpha = 0.2f) else colorScheme.surfaceVariant,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(
                    1.dp,
                    if (selected) colorScheme.primary else colorScheme.outline.copy(alpha = 0.4f)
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
                        tint = if (selected) colorScheme.primary else colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = label,
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) colorScheme.primary else colorScheme.onSurface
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
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        color = when {
            !enabled -> colorScheme.surfaceVariant.copy(alpha = 0.35f)
            isActive -> colorScheme.primary.copy(alpha = 0.2f)
            else -> colorScheme.surfaceVariant
        },
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            1.dp,
            if (isActive && enabled) colorScheme.primary else colorScheme.outline.copy(alpha = 0.35f)
        ),
        modifier = modifier
            .height(64.dp)
            .clip(RoundedCornerShape(14.dp))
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
                    !enabled -> colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                    isActive -> colorScheme.primary
                    else -> colorScheme.onSurface
                },
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                color = if (!enabled) colorScheme.onSurfaceVariant.copy(alpha = 0.4f) else colorScheme.onSurface
            )
        }
    }
}
