package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.VolumeUp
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.AssistantVisualState
import com.example.data.model.PendingConfirmationAction
import com.example.ui.components.AnimatedVoiceOrb
import com.example.ui.components.AudioWaveformVisualizer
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
fun AssistantScreen(
    viewModel: NexorViewModel,
    modifier: Modifier = Modifier
) {
    val status by viewModel.assistantStatus.collectAsState()
    val audioRms by viewModel.audioWaveRms.collectAsState()
    val recentMessages by viewModel.recentMessages.collectAsState()
    val settings by viewModel.settings.collectAsState()

    var inputText by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val isImeVisible = WindowInsets.isImeVisible
    var userSentMessage by remember { mutableStateOf(false) }

    // Intelligent auto-scroll: Follow latest when user sends a message, or when incoming message
    // arrives while already reading near the bottom. Never force-scroll if reading older history.
    LaunchedEffect(recentMessages.size) {
        if (recentMessages.isNotEmpty()) {
            val isLatestUser = recentMessages.firstOrNull()?.sender == "USER"
            if (userSentMessage || isLatestUser || listState.firstVisibleItemIndex <= 1) {
                listState.animateScrollToItem(0)
            }
            userSentMessage = false
        }
    }

    // When keyboard opens, ensure latest message stays in view if user is already at the bottom
    LaunchedEffect(isImeVisible) {
        if (isImeVisible && recentMessages.isNotEmpty() && listState.firstVisibleItemIndex <= 1) {
            listState.animateScrollToItem(0)
        }
    }

    val quickCommands = listOf(
        "Take a note: Buy groceries",
        "4500 * 18%",
        "Read my notes",
        "What's my battery?",
        "Check my WhatsApp",
        "What time is it?",
        "Who created you?",
        "What is VYBE?",
        "Open Camera",
        "Set alarm for 6 AM"
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(NexorObsidian)
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .imePadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // 1. Top Bar with NEXORA Official Logo, Brand & Engine Indicator
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Official Logo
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
                            color = NexorCyan,
                            letterSpacing = 2.sp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            color = NexorSurfaceCard,
                            shape = RoundedCornerShape(6.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, NexorSurfaceCardBorder)
                        ) {
                            Text(
                                text = "NR GROUP",
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = NexorCyanGlow
                            )
                        }
                    }
                    Text(
                        text = "Your Voice. Your Phone. Your Assistant.",
                        fontSize = 10.sp,
                        color = NexorTextMuted
                    )
                }
            }

            // Top Status Badges (Active Engine & Mic Mute)
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Active Engine Chip
                Surface(
                    color = NexorSurfaceCard,
                    shape = RoundedCornerShape(12.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, NexorSurfaceCardBorder)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(if (settings.aiProvider == "OFFLINE_SMART" || settings.aiProvider == "OFFLINE_GEMMA") NexorNeonGreen else NexorCyan)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = when (settings.aiProvider) {
                                "OFFLINE_GEMMA" -> "Gemma 3 1B"
                                "LOCAL_SERVER" -> "Local AI"
                                "GEMINI" -> "Gemini"
                                "OPENAI_COMPATIBLE" -> "OpenAI"
                                else -> "Offline"
                            },
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = NexorTextPrimary
                        )
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))

                // Mic Status / Kill Switch Button
                IconButton(
                    onClick = { viewModel.onEmergencyMuteTapped() },
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(if (settings.emergencyMicMute) NexorCrimson.copy(alpha = 0.2f) else NexorSurfaceCard)
                        .border(1.dp, if (settings.emergencyMicMute) NexorCrimson else NexorSurfaceCardBorder, CircleShape)
                        .testTag("emergency_mic_toggle")
                ) {
                    Icon(
                        imageVector = if (settings.emergencyMicMute) Icons.Default.MicOff else Icons.Default.Mic,
                        contentDescription = "Emergency Mic Mute",
                        tint = if (settings.emergencyMicMute) NexorCrimson else NexorNeonGreen,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        // Explicit Offline Mode Indicator Pill
        if (settings.aiProvider == "OFFLINE_GEMMA" || settings.aiProvider == "OFFLINE_SMART") {
            Surface(
                color = NexorNeonGreen.copy(alpha = 0.1f),
                shape = RoundedCornerShape(20.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, NexorNeonGreen.copy(alpha = 0.35f)),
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
                                "⚡ OFFLINE AI • Gemma 3 1B LiteRT-LM • ${status.lastInferenceLatencyMs}ms"
                            settings.aiProvider == "OFFLINE_GEMMA" ->
                                "⚡ OFFLINE AI • Gemma 3 1B LiteRT-LM Engine • 100% On-Device"
                            status.lastInferenceLatencyMs > 0 ->
                                "⚡ OFFLINE AI • Local Intent Engine • ${status.lastInferenceLatencyMs}ms"
                            else ->
                                "⚡ OFFLINE AI • Local Intent & Memory Engine • Zero Cloud"
                        },
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = NexorNeonGreen,
                        letterSpacing = 0.5.sp
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        // 2. Central Animated Voice Orb & Waveform (smoothly collapsed when keyboard is open to give chat 100% space)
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

                // Audio Waveform Activity
                AudioWaveformVisualizer(
                    audioRms = audioRms,
                    isSpeakingOrListening = status.visualState == AssistantVisualState.LISTENING || status.visualState == AssistantVisualState.SPEAKING
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        // 3. State Status Banner
        Surface(
            color = NexorSurfaceCard.copy(alpha = 0.85f),
            shape = RoundedCornerShape(16.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, NexorSurfaceCardBorder),
            modifier = Modifier.padding(horizontal = 8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(
                            when (status.visualState) {
                                AssistantVisualState.IDLE -> NexorNeonGreen
                                AssistantVisualState.LISTENING -> NexorCyanGlow
                                AssistantVisualState.PROCESSING -> NexorAmber
                                AssistantVisualState.SPEAKING -> NexorElectricBlue
                                AssistantVisualState.WAITING -> NexorCyanGlow
                                AssistantVisualState.ERROR -> NexorCrimson
                            }
                        )
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = status.statusMessage,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = NexorTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )

                if (status.visualState == AssistantVisualState.SPEAKING) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        color = NexorCrimson.copy(alpha = 0.2f),
                        shape = RoundedCornerShape(10.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, NexorCrimson.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .clickable { viewModel.stopSpeaking() }
                            .testTag("stop_speaking_button")
                    ) {
                        Text(
                            text = "Stop",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = NexorCrimson,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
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
                        pending is PendingConfirmationAction.CallContact

                Card(
                    colors = CardDefaults.cardColors(containerColor = NexorSurfaceCard),
                    border = androidx.compose.foundation.BorderStroke(1.5.dp, NexorCyan),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        // Header
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Security,
                                    contentDescription = null,
                                    tint = NexorCyan,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "AUTONOMY GATE • APPROVAL REQUIRED",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = NexorCyan,
                                    letterSpacing = 1.sp
                                )
                            }
                            if (canEditDraft) {
                                TextButton(
                                    onClick = { isEditingDraft = !isEditingDraft },
                                    modifier = Modifier.height(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Edit,
                                        contentDescription = "Edit Draft",
                                        tint = NexorCyanGlow,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text(
                                        text = if (isEditingDraft) "Done Editing" else "Edit Draft",
                                        fontSize = 11.sp,
                                        color = NexorCyanGlow
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        // Action Title
                        Text(
                            text = pending.actionTitle.uppercase(),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Black,
                            color = NexorTextPrimary
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        // Target & Payload Area
                        if (isEditingDraft && canEditDraft) {
                            OutlinedTextField(
                                value = draftRecipient,
                                onValueChange = {
                                    draftRecipient = it
                                    draftModified = true
                                    viewModel.modifyPendingActionDraft(it, draftContent)
                                },
                                label = { Text("Target / Recipient", fontSize = 11.sp, color = NexorTextMuted) },
                                singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = NexorCyan,
                                    unfocusedBorderColor = NexorSurfaceCardBorder,
                                    focusedTextColor = NexorTextPrimary,
                                    unfocusedTextColor = NexorTextPrimary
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
                                label = { Text("Message / Content", fontSize = 11.sp, color = NexorTextMuted) },
                                minLines = 2,
                                maxLines = 4,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = NexorCyan,
                                    unfocusedBorderColor = NexorSurfaceCardBorder,
                                    focusedTextColor = NexorTextPrimary,
                                    unfocusedTextColor = NexorTextPrimary
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 3.dp)
                            )
                        } else {
                            Surface(
                                color = NexorSurfaceDark,
                                shape = RoundedCornerShape(10.dp),
                                border = androidx.compose.foundation.BorderStroke(1.dp, NexorSurfaceCardBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Row {
                                        Text("Target: ", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = NexorCyanGlow)
                                        Text(pending.targetRecipient, fontSize = 12.sp, color = NexorTextPrimary)
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Row {
                                        Text("Payload: ", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = NexorCyanGlow)
                                        Text(pending.actionContent, fontSize = 12.sp, color = NexorTextPrimary)
                                    }
                                }
                            }
                        }

                        // Consequence Alert Box
                        Spacer(modifier = Modifier.height(8.dp))
                        Surface(
                            color = NexorAmber.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(8.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, NexorAmber.copy(alpha = 0.35f)),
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
                                    color = NexorAmber,
                                    lineHeight = 15.sp
                                )
                            }
                        }

                        // Invalidation warning if draft was modified
                        if (draftModified) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "⚠️ Draft parameters were altered. Prior approval has been invalidated. Please review before proceeding.",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = NexorCyan
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // Action Buttons: Reject & Cancel vs Approve & Execute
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
                                colors = ButtonDefaults.buttonColors(containerColor = NexorCyan, contentColor = NexorObsidian),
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

        // 6. Transcript Area (Recent conversation exchanges)
        LazyColumn(
            state = listState,
            reverseLayout = true,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(recentMessages) { msg ->
                val isUser = msg.sender == "USER"
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
                ) {
                    Surface(
                        color = if (isUser) NexorElectricBlue.copy(alpha = 0.25f) else NexorSurfaceCard,
                        shape = RoundedCornerShape(
                            topStart = 16.dp,
                            topEnd = 16.dp,
                            bottomStart = if (isUser) 16.dp else 4.dp,
                            bottomEnd = if (isUser) 4.dp else 16.dp
                        ),
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            if (isUser) NexorElectricBlue.copy(alpha = 0.6f) else NexorSurfaceCardBorder
                        ),
                        modifier = Modifier.fillMaxWidth(0.85f)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = if (isUser) "You" else "NEXORA",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isUser) NexorCyan else NexorCyanGlow
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = msg.message,
                                fontSize = 14.sp,
                                color = NexorTextPrimary,
                                lineHeight = 20.sp
                            )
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
                    color = NexorSurfaceCard,
                    shape = RoundedCornerShape(20.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, NexorSurfaceCardBorder),
                    modifier = Modifier
                        .clickable { viewModel.submitTextCommand(cmd) }
                        .testTag("quick_command_${cmd.take(8)}")
                ) {
                    Text(
                        text = cmd,
                        fontSize = 12.sp,
                        color = NexorCyan,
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
                placeholder = { Text("Ask anything, calculate, note or command…", fontSize = 13.sp, color = NexorTextMuted) },
                singleLine = false,
                minLines = 1,
                maxLines = 4,
                shape = RoundedCornerShape(20.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = NexorCyan,
                    unfocusedBorderColor = NexorSurfaceCardBorder,
                    focusedTextColor = NexorTextPrimary,
                    unfocusedTextColor = NexorTextPrimary,
                    focusedContainerColor = NexorSurfaceCard,
                    unfocusedContainerColor = NexorSurfaceCard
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
                    .background(NexorCyan)
                    .testTag("send_command_button")
            ) {
                Icon(
                    imageVector = if (inputText.isNotBlank()) Icons.AutoMirrored.Filled.Send else Icons.Default.Mic,
                    contentDescription = "Send or Speak",
                    tint = NexorObsidian,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}
