package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.AssistantVisualState
import com.example.data.model.PendingConfirmationAction
import com.example.engine.search.InternetSearchEngine
import com.example.engine.search.SearchResultItem
import com.example.ui.components.AnimatedVoiceOrb
import com.example.ui.components.AudioWaveformVisualizer
import com.example.ui.theme.NexorAmber
import com.example.ui.theme.NexorCrimson
import com.example.ui.theme.NexorElectricBlue
import com.example.ui.theme.NexorNeonGreen
import com.example.ui.viewmodel.NexorViewModel

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun AssistantScreen(
    viewModel: NexorViewModel,
    onOpenPrivacyDashboard: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val status by viewModel.assistantStatus.collectAsState()
    val audioRms by viewModel.audioWaveRms.collectAsState()
    val recentMessages by viewModel.recentMessages.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val colorScheme = MaterialTheme.colorScheme
    val uriHandler = LocalUriHandler.current

    var inputText by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val isImeVisible = WindowInsets.isImeVisible
    var userSentMessage by remember { mutableStateOf(false) }

    LaunchedEffect(recentMessages.size) {
        if (recentMessages.isNotEmpty()) {
            val isLatestUser = recentMessages.firstOrNull()?.sender == "USER"
            if (userSentMessage || isLatestUser || listState.firstVisibleItemIndex <= 1) {
                listState.animateScrollToItem(0)
            }
            userSentMessage = false
        }
    }

    LaunchedEffect(isImeVisible) {
        if (isImeVisible && recentMessages.isNotEmpty() && listState.firstVisibleItemIndex <= 1) {
            listState.animateScrollToItem(0)
        }
    }

    val quickCommands = listOf(
        "Search the latest AI news",
        "Find the best laptop under 30000",
        "Search YouTube for Excel tutorials",
        "What happened in India today?",
        "Read my notifications",
        "4500 * 18%",
        "What's my battery?",
        "Remember my favorite drink is masala chai",
        "Open Camera",
        "Set alarm for 6 AM"
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.background)
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .imePadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // 1. Top Bar with NEXOR Logo, NR Group Badge, Engine Indicator, Privacy Shield & Emergency Mic Mute
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.nexor_logo),
                    contentDescription = "NEXOR Logo",
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(8.dp))
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "NEXOR",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Black,
                            color = colorScheme.primary,
                            letterSpacing = 2.sp
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            color = colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, colorScheme.outline.copy(alpha = 0.6f))
                        ) {
                            Text(
                                text = "NR GROUP",
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.primary
                            )
                        }
                    }
                    Text(
                        text = "Your Voice. Your Phone. Your Assistant.",
                        fontSize = 10.sp,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                // Active Engine Chip
                Surface(
                    color = colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, colorScheme.outline.copy(alpha = 0.6f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(
                                    if (settings.aiProvider == "OFFLINE_SMART" || settings.aiProvider == "OFFLINE_GEMMA")
                                        NexorNeonGreen
                                    else colorScheme.primary
                                )
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = when (settings.aiProvider) {
                                "OFFLINE_GEMMA" -> "Gemma 3"
                                "LOCAL_SERVER" -> "Local AI"
                                "GEMINI" -> when {
                                    settings.geminiModel.contains("3.5") -> "Gemini 3.5"
                                    settings.geminiModel.contains("4") -> "Gemini 4"
                                    else -> "Gemini 3.8"
                                }
                                "GROQ" -> "Groq"
                                "OPENAI_COMPATIBLE" -> "OpenAI"
                                else -> "Offline"
                            },
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.onSurface
                        )
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))

                // Privacy Dashboard Shortcut
                IconButton(
                    onClick = onOpenPrivacyDashboard,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(colorScheme.surfaceVariant)
                        .border(1.dp, colorScheme.outline.copy(alpha = 0.6f), CircleShape)
                        .testTag("open_privacy_dashboard_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Shield,
                        contentDescription = "Privacy Dashboard",
                        tint = colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                // Emergency Mic Mute Kill Switch
                IconButton(
                    onClick = { viewModel.onEmergencyMuteTapped() },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(if (settings.emergencyMicMute) NexorCrimson.copy(alpha = 0.2f) else colorScheme.surfaceVariant)
                        .border(1.dp, if (settings.emergencyMicMute) NexorCrimson else colorScheme.outline.copy(alpha = 0.6f), CircleShape)
                        .testTag("emergency_mic_toggle")
                ) {
                    Icon(
                        imageVector = if (settings.emergencyMicMute) Icons.Default.MicOff else Icons.Default.Mic,
                        contentDescription = if (settings.emergencyMicMute) "Microphone muted" else "Emergency Mic Mute",
                        tint = if (settings.emergencyMicMute) NexorCrimson else NexorNeonGreen,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        // Offline Mode Indicator Pill
        if (settings.aiProvider == "OFFLINE_GEMMA" || settings.aiProvider == "OFFLINE_SMART") {
            Surface(
                color = NexorNeonGreen.copy(alpha = 0.12f),
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, NexorNeonGreen.copy(alpha = 0.4f)),
                modifier = Modifier.padding(horizontal = 4.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(NexorNeonGreen)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = when {
                            settings.aiProvider == "OFFLINE_GEMMA" && status.lastInferenceLatencyMs > 0 ->
                                "OFFLINE AI • Gemma 3 1B LiteRT-LM • ${status.lastInferenceLatencyMs}ms"
                            settings.aiProvider == "OFFLINE_GEMMA" ->
                                "OFFLINE AI • Gemma 3 1B LiteRT-LM • On-Device"
                            status.lastInferenceLatencyMs > 0 ->
                                "OFFLINE AI • Local Intent + Live Web Search • ${status.lastInferenceLatencyMs}ms"
                            else ->
                                "OFFLINE AI • Local Intent & Live Search Ready"
                        },
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = NexorNeonGreen,
                        letterSpacing = 0.4.sp
                    )
                }
            }
        } else if (settings.aiProvider == "GEMINI") {
            val isErr = !status.lastAiError.isNullOrBlank()
            val pillColor = when {
                isErr -> NexorCrimson
                status.aiConnectionState == "STREAMING" -> NexorElectricBlue
                else -> colorScheme.primary
            }
            Surface(
                color = pillColor.copy(alpha = 0.12f),
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, pillColor.copy(alpha = 0.4f)),
                modifier = Modifier.padding(horizontal = 4.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(pillColor)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = when {
                            isErr -> status.lastAiError ?: "Gemini unavailable — offline fallback active"
                            status.aiConnectionState == "STREAMING" -> "FIREBASE AI • ${settings.geminiModel} • Streaming…"
                            status.lastInferenceLatencyMs > 0 ->
                                "FIREBASE AI • ${settings.geminiModel} • App Check • ${status.lastInferenceLatencyMs}ms"
                            else ->
                                "FIREBASE AI • ${settings.geminiModel} • App Check Ready"
                        },
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = pillColor,
                        letterSpacing = 0.3.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        // 2. Central Animated Voice Orb & Waveform (smoothly collapsed when keyboard is open)
        AnimatedVisibility(
            visible = !isImeVisible,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedVoiceOrb(
                        visualState = status.visualState,
                        audioRms = audioRms,
                        onClick = { viewModel.onOrbTapped() }
                    )
                }

                AudioWaveformVisualizer(
                    audioRms = audioRms,
                    isSpeakingOrListening = status.visualState == AssistantVisualState.LISTENING || status.visualState == AssistantVisualState.SPEAKING
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        // 3. State Status Banner
        Surface(
            color = colorScheme.surfaceVariant.copy(alpha = 0.9f),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, colorScheme.outline.copy(alpha = 0.6f)),
            modifier = Modifier.padding(horizontal = 8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(
                            when (status.visualState) {
                                AssistantVisualState.IDLE -> NexorNeonGreen
                                AssistantVisualState.LISTENING -> colorScheme.primary
                                AssistantVisualState.PROCESSING -> NexorAmber
                                AssistantVisualState.SPEAKING -> NexorElectricBlue
                                AssistantVisualState.WAITING -> colorScheme.primary
                                AssistantVisualState.ERROR -> NexorCrimson
                            }
                        )
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = status.statusMessage,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )

                if (status.visualState == AssistantVisualState.SPEAKING || status.isTtsSpeaking) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        color = NexorCrimson.copy(alpha = 0.2f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, NexorCrimson.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .clickable { viewModel.stopSpeaking() }
                            .testTag("stop_speaking_button")
                    ) {
                        Text(
                            text = "Stop",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = NexorCrimson,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                } else if (!status.currentSpokenText.isNullOrBlank()) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        color = colorScheme.primary.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .clickable { viewModel.replayLastResponse() }
                            .testTag("replay_last_button")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Replay,
                                contentDescription = "Replay last response",
                                tint = colorScheme.primary,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = "Replay",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.primary
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        // 5. Autonomy Gate: Pending Action Confirmation Card
        AnimatedVisibility(
            visible = status.pendingAction != null,
            enter = fadeIn() + slideInVertically(),
            exit = fadeOut() + slideOutVertically()
        ) {
            val pending = status.pendingAction
            if (pending != null) {
                var isEditingDraft by remember(pending) { mutableStateOf(false) }
                var draftRecipient by remember(pending) { mutableStateOf(pending.targetRecipient) }
                var draftContent by remember(pending) { mutableStateOf(pending.actionContent) }
                var draftModified by remember(pending) { mutableStateOf(false) }

                val canEditDraft = pending is PendingConfirmationAction.SendWhatsAppMessage ||
                    pending is PendingConfirmationAction.SendSms ||
                    pending is PendingConfirmationAction.CallContact ||
                    pending is PendingConfirmationAction.SaveMemory

                Card(
                    colors = CardDefaults.cardColors(containerColor = colorScheme.surfaceVariant),
                    border = BorderStroke(1.5.dp, colorScheme.primary),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .testTag("pending_confirmation_card")
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Security,
                                    contentDescription = null,
                                    tint = colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "AUTONOMY GATE • APPROVAL REQUIRED",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colorScheme.primary,
                                    letterSpacing = 0.8.sp
                                )
                            }
                            if (canEditDraft) {
                                TextButton(
                                    onClick = { isEditingDraft = !isEditingDraft },
                                    modifier = Modifier.height(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Edit,
                                        contentDescription = "Edit Draft",
                                        tint = colorScheme.primary,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text(
                                        text = if (isEditingDraft) "Done Editing" else "Edit Draft",
                                        fontSize = 11.sp,
                                        color = colorScheme.primary
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = pending.actionTitle.uppercase(),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Black,
                            color = colorScheme.onSurface
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        if (isEditingDraft && canEditDraft) {
                            OutlinedTextField(
                                value = draftRecipient,
                                onValueChange = {
                                    draftRecipient = it
                                    draftModified = true
                                    viewModel.modifyPendingActionDraft(it, draftContent)
                                },
                                label = { Text("Target / Title", fontSize = 11.sp) },
                                singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = colorScheme.primary,
                                    unfocusedBorderColor = colorScheme.outline
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 3.dp)
                            )
                            OutlinedTextField(
                                value = draftContent,
                                onValueChange = {
                                    draftContent = it
                                    draftModified = true
                                    viewModel.modifyPendingActionDraft(draftRecipient, it)
                                },
                                label = { Text("Message / Content", fontSize = 11.sp) },
                                minLines = 2,
                                maxLines = 4,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = colorScheme.primary,
                                    unfocusedBorderColor = colorScheme.outline
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 3.dp)
                            )
                        } else {
                            Surface(
                                color = colorScheme.surface,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, colorScheme.outline.copy(alpha = 0.5f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Row {
                                        Text("Target: ", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = colorScheme.primary)
                                        Text(pending.targetRecipient, fontSize = 12.sp, color = colorScheme.onSurface)
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Row {
                                        Text("Payload: ", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = colorScheme.primary)
                                        Text(pending.actionContent, fontSize = 12.sp, color = colorScheme.onSurface)
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        Surface(
                            color = NexorAmber.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, NexorAmber.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Warning,
                                    contentDescription = null,
                                    tint = NexorAmber,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = pending.consequences,
                                    fontSize = 11.sp,
                                    color = colorScheme.onSurface,
                                    lineHeight = 15.sp
                                )
                            }
                        }

                        if (draftModified) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Draft parameters were altered. Review carefully before approving.",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = colorScheme.primary
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            OutlinedButton(
                                onClick = { viewModel.cancelPendingAction() },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = NexorCrimson),
                                modifier = Modifier.testTag("cancel_pending_button")
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Reject", modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Reject & Cancel")
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Button(
                                onClick = { viewModel.confirmPendingAction() },
                                colors = ButtonDefaults.buttonColors(containerColor = colorScheme.primary, contentColor = colorScheme.onPrimary),
                                modifier = Modifier.testTag("confirm_pending_button")
                            ) {
                                Icon(Icons.Default.Check, contentDescription = "Approve", modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Approve & Execute", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        // 6. Transcript Area (Recent conversation exchanges + clickable Live Web Search Results)
        LazyColumn(
            state = listState,
            reverseLayout = true,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (status.streamingText.isNotBlank()) {
                item(key = "streaming_response_bubble") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Start
                    ) {
                        Surface(
                            color = colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = 4.dp, bottomEnd = 16.dp),
                            border = BorderStroke(1.dp, NexorElectricBlue.copy(alpha = 0.7f)),
                            modifier = Modifier
                                .fillMaxWidth(0.88f)
                                .testTag("streaming_response_bubble")
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = "NEXOR • Streaming…",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = NexorElectricBlue
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = status.streamingText,
                                    fontSize = 14.sp,
                                    color = colorScheme.onSurface,
                                    lineHeight = 20.sp
                                )
                            }
                        }
                    }
                }
            }

            items(recentMessages, key = { it.id }) { msg ->
                val isUser = msg.sender == "USER"
                val searchResults = remember(msg.searchResultsJson) {
                    InternetSearchEngine.deserializeResults(msg.searchResultsJson)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
                ) {
                    Surface(
                        color = if (isUser) colorScheme.primaryContainer else colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(
                            topStart = 16.dp,
                            topEnd = 16.dp,
                            bottomStart = if (isUser) 16.dp else 4.dp,
                            bottomEnd = if (isUser) 4.dp else 16.dp
                        ),
                        border = BorderStroke(
                            1.dp,
                            if (isUser) colorScheme.primary.copy(alpha = 0.55f) else colorScheme.outline.copy(alpha = 0.5f)
                        ),
                        modifier = Modifier.fillMaxWidth(0.88f)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (isUser) "You" else "NEXOR",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colorScheme.primary
                                )
                                if (!isUser) {
                                    IconButton(
                                        onClick = { viewModel.replayMessage(msg.message) },
                                        modifier = Modifier
                                            .size(28.dp)
                                            .testTag("replay_msg_${msg.id}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                            contentDescription = "Replay NEXOR response",
                                            tint = colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = msg.message,
                                fontSize = 14.sp,
                                color = colorScheme.onSurface,
                                lineHeight = 20.sp
                            )

                            if (searchResults.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.Public,
                                        contentDescription = null,
                                        tint = colorScheme.primary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "LIVE WEB RESULTS (${searchResults.size})",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = colorScheme.primary,
                                        letterSpacing = 0.6.sp
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                searchResults.forEach { item ->
                                    SearchResultCard(
                                        item = item,
                                        onClick = {
                                            try {
                                                uriHandler.openUri(item.url)
                                            } catch (_: Exception) {
                                            }
                                        }
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                }
                            }
                        }
                    }
                }
            }
        }

        // 7. Quick Suggestion Command Chips
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(horizontal = 2.dp)
        ) {
            items(quickCommands) { cmd ->
                Surface(
                    color = colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, colorScheme.outline.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .clickable { viewModel.submitTextCommand(cmd) }
                        .testTag("quick_command_${cmd.take(8)}")
                ) {
                    Text(
                        text = cmd,
                        fontSize = 12.sp,
                        color = colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }

        // 8. Text & Voice Input Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                placeholder = { Text("Ask, search the web, calculate, or command…", fontSize = 13.sp, color = colorScheme.onSurfaceVariant) },
                singleLine = false,
                minLines = 1,
                maxLines = 4,
                shape = RoundedCornerShape(20.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = colorScheme.primary,
                    unfocusedBorderColor = colorScheme.outline.copy(alpha = 0.6f),
                    focusedTextColor = colorScheme.onSurface,
                    unfocusedTextColor = colorScheme.onSurface,
                    focusedContainerColor = colorScheme.surfaceVariant,
                    unfocusedContainerColor = colorScheme.surfaceVariant
                ),
                modifier = Modifier
                    .weight(1f)
                    .testTag("chat_input_field")
            )

            Spacer(modifier = Modifier.width(8.dp))

            IconButton(
                onClick = {
                    if (inputText.isNotBlank()) {
                        userSentMessage = true
                        viewModel.submitTextCommand(inputText)
                        inputText = ""
                    } else {
                        viewModel.onOrbTapped()
                    }
                },
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(colorScheme.primary)
                    .testTag("send_command_button")
            ) {
                Icon(
                    imageVector = if (inputText.isNotBlank()) Icons.AutoMirrored.Filled.Send else Icons.Default.Mic,
                    contentDescription = "Send or Speak",
                    tint = colorScheme.onPrimary,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@Composable
private fun SearchResultCard(
    item: SearchResultItem,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        color = colorScheme.surface,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, colorScheme.outline.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("search_result_card")
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = colorScheme.primary.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(5.dp)
                ) {
                    Text(
                        text = item.source,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                    contentDescription = "Open link",
                    tint = colorScheme.primary,
                    modifier = Modifier.size(14.dp)
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = item.title,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = colorScheme.onSurface,
                lineHeight = 17.sp
            )
            if (item.description.isNotBlank()) {
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = item.description,
                    fontSize = 12.sp,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 16.sp
                )
            }
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = item.url,
                fontSize = 10.sp,
                color = colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
