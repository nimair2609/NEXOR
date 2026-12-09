package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Stop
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.AssistantStatus
import com.example.data.model.AssistantVisualState
import com.example.data.model.PendingConfirmationAction
import com.example.engine.search.InternetSearchEngine
import com.example.engine.search.SearchResultItem
import com.example.ui.components.AnimatedVoiceOrb
import com.example.ui.components.AudioWaveformVisualizer
import com.example.ui.theme.NexorAmber
import com.example.ui.theme.NexorBlack
import com.example.ui.theme.NexorCrimson
import com.example.ui.theme.NexorEmerald
import com.example.ui.theme.NexorNeonDeep
import com.example.ui.theme.NexorNeonGlow
import com.example.ui.theme.NexorNeonGreen
import com.example.ui.theme.NexorSurfaceCard
import com.example.ui.theme.NexorSurfaceDark
import com.example.ui.theme.NexorTextPrimary
import com.example.ui.theme.NexorTextSecondary
import com.example.ui.viewmodel.NexorViewModel

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun AssistantScreen(
    viewModel: NexorViewModel,
    onOpenPrivacyDashboard: () -> Unit = {},
    onOpenMenu: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val status by viewModel.assistantStatus.collectAsState()
    val audioRms by viewModel.audioWaveRms.collectAsState()
    val recentMessages by viewModel.recentMessages.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val colorScheme = MaterialTheme.colorScheme
    val uriHandler = LocalUriHandler.current
    val isDark = settings.darkTheme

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

    val isHeroMode = recentMessages.isEmpty() &&
        status.streamingText.isBlank() &&
        status.pendingAction == null

    val backgroundModifier = Modifier
        .fillMaxSize()
        .drawBehind {
            if (isDark) {
                drawRect(
                    brush = Brush.verticalGradient(
                        0.0f to NexorBlack,
                        0.72f to NexorBlack,
                        1.0f to NexorSurfaceDark
                    )
                )
                // Ultra-subtle cyber terminal grid lines
                val gridStep = 36.dp.toPx()
                val gridColor = NexorNeonGreen.copy(alpha = 0.035f)
                var x = gridStep
                while (x < size.width) {
                    drawLine(
                        color = gridColor,
                        start = Offset(x, 0f),
                        end = Offset(x, size.height),
                        strokeWidth = 1f
                    )
                    x += gridStep
                }
                var y = gridStep
                while (y < size.height) {
                    drawLine(
                        color = gridColor,
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1f
                    )
                    y += gridStep
                }
                // Controlled radial emerald glow behind voice orb
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            NexorNeonGreen.copy(alpha = 0.14f),
                            NexorEmerald.copy(alpha = 0.05f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.5f, size.height * (if (isHeroMode) 0.34f else 0.18f)),
                        radius = size.width * 0.68f
                    ),
                    center = Offset(size.width * 0.5f, size.height * (if (isHeroMode) 0.34f else 0.18f)),
                    radius = size.width * 0.68f
                )
            } else {
                drawRect(color = colorScheme.background)
            }
        }

    val primaryTextColor = if (isDark) NexorTextPrimary else colorScheme.onBackground
    val secondaryTextColor = if (isDark) NexorTextSecondary else colorScheme.onSurfaceVariant
    val glassCircleBg = if (isDark) NexorSurfaceDark else colorScheme.surface
    val glassCircleBorder = if (isDark) colorScheme.outline.copy(alpha = 0.85f) else colorScheme.outline.copy(alpha = 0.45f)

    Box(modifier = modifier.then(backgroundModifier)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 1. Minimalist Top Header (Circular Mic/Status on left, Circular Menu button on right)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Emergency Mic Kill Switch (circular glass icon button)
                    IconButton(
                        onClick = { viewModel.onEmergencyMuteTapped() },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(
                                if (settings.emergencyMicMute) NexorCrimson.copy(alpha = 0.24f) else glassCircleBg
                            )
                            .border(
                                1.dp,
                                if (settings.emergencyMicMute) NexorCrimson.copy(alpha = 0.7f) else glassCircleBorder,
                                CircleShape
                            )
                            .testTag("emergency_mic_toggle")
                    ) {
                        Icon(
                            imageVector = if (settings.emergencyMicMute) Icons.Default.MicOff else Icons.Default.Mic,
                            contentDescription = if (settings.emergencyMicMute) "Microphone muted" else "Toggle Microphone Mute",
                            tint = if (settings.emergencyMicMute) NexorCrimson else primaryTextColor,
                            modifier = Modifier.size(19.dp)
                        )
                    }

                    // Minimal subtle status pill
                    Surface(
                        color = glassCircleBg,
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.dp, glassCircleBorder)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            !status.lastAiError.isNullOrBlank() -> NexorAmber
                                            else -> NexorNeonGreen
                                        }
                                    )
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = when (settings.aiProvider) {
                                    "SARVAM" -> "NEXOR • Sarvam"
                                    "GEMINI" -> "NEXOR • Gemini"
                                    "OFFLINE_GEMMA" -> "NEXOR • Gemma 3"
                                    "OFFLINE_SMART" -> "NEXOR • Offline"
                                    "LOCAL_SERVER" -> "NEXOR • Local AI"
                                    "GROQ" -> "NEXOR • Groq"
                                    "OPENAI_COMPATIBLE" -> "NEXOR • OpenAI"
                                    else -> "NEXOR"
                                },
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = primaryTextColor.copy(alpha = 0.9f),
                                letterSpacing = 0.6.sp
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (recentMessages.isNotEmpty()) {
                        IconButton(
                            onClick = { viewModel.clearConversationHistory() },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(glassCircleBg)
                                .border(1.dp, glassCircleBorder, CircleShape)
                                .testTag("clear_chat_home_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteSweep,
                                contentDescription = "Clear conversation",
                                tint = primaryTextColor,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    // Top-Right Menu Button (houses all Settings & secondary tools)
                    IconButton(
                        onClick = onOpenMenu,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(glassCircleBg)
                            .border(1.dp, glassCircleBorder, CircleShape)
                            .testTag("main_menu_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "Open NEXOR Menu & Settings",
                            tint = primaryTextColor,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }
            }

            if (isHeroMode) {
                // 2A. Hero Minimalist Screen (matches reference screenshot)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .widthIn(max = 560.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    AnimatedVisibility(
                        visible = !isImeVisible,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            AnimatedVoiceOrb(
                                visualState = status.visualState,
                                audioRms = audioRms,
                                orbSize = 220.dp,
                                onClick = { viewModel.onOrbTapped() }
                            )

                            if (status.visualState == AssistantVisualState.LISTENING ||
                                status.visualState == AssistantVisualState.SPEAKING
                            ) {
                                Spacer(modifier = Modifier.height(6.dp))
                                AudioWaveformVisualizer(
                                    audioRms = audioRms,
                                    isSpeakingOrListening = true
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = "Hello, I'm NEXOR",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Normal,
                        color = secondaryTextColor,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = "How can I help\nyou today?",
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Medium,
                        color = primaryTextColor,
                        lineHeight = 34.sp,
                        textAlign = TextAlign.Center
                    )

                    val showActiveStatusPill = status.visualState != AssistantVisualState.IDLE ||
                        status.isTtsSpeaking ||
                        status.isTtsPaused ||
                        !status.lastTtsError.isNullOrBlank() ||
                        !status.lastAiError.isNullOrBlank()

                    if (showActiveStatusPill) {
                        Spacer(modifier = Modifier.height(18.dp))
                        PlaybackAndStatusPill(
                            status = status,
                            isDark = isDark,
                            onPause = { viewModel.pauseSpeaking() },
                            onResume = { viewModel.resumeSpeaking() },
                            onStop = { viewModel.stopSpeaking() },
                            onInterrupt = { viewModel.interruptAndListen() },
                            onReplayLast = { viewModel.replayLastResponse() }
                        )
                    }
                }
            } else {
                // 2B. Active Conversation / Tool / Search Results Mode
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .widthIn(max = 600.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    AnimatedVisibility(
                        visible = !isImeVisible,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            AnimatedVoiceOrb(
                                visualState = status.visualState,
                                audioRms = audioRms,
                                orbSize = 112.dp,
                                onClick = { viewModel.onOrbTapped() }
                            )
                            if (status.visualState == AssistantVisualState.LISTENING ||
                                status.visualState == AssistantVisualState.SPEAKING
                            ) {
                                AudioWaveformVisualizer(
                                    audioRms = audioRms,
                                    isSpeakingOrListening = true
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    PlaybackAndStatusPill(
                        status = status,
                        isDark = isDark,
                        onPause = { viewModel.pauseSpeaking() },
                        onResume = { viewModel.resumeSpeaking() },
                        onStop = { viewModel.stopSpeaking() },
                        onInterrupt = { viewModel.interruptAndListen() },
                        onReplayLast = { viewModel.replayLastResponse() }
                    )

                    val ttsError = status.lastTtsError
                    if (!ttsError.isNullOrBlank() && settings.ttsProvider.equals("ELEVENLABS", ignoreCase = true)) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "ElevenLabs fallback: $ttsError",
                            fontSize = 10.sp,
                            color = NexorAmber,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .padding(horizontal = 8.dp)
                                .testTag("elevenlabs_fallback_notice")
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    // Autonomy Gate: Pending Action Confirmation Card
                    AnimatedVisibility(
                        visible = status.pendingAction != null,
                        enter = fadeIn() + slideInVertically(),
                        exit = fadeOut() + slideOutVertically()
                    ) {
                        val pending = status.pendingAction
                        if (pending != null) {
                            PendingActionConfirmationCard(
                                pending = pending,
                                viewModel = viewModel
                            )
                        }
                    }

                    // Transcript & Clickable Search Results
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
                                        color = if (isDark) NexorSurfaceDark else colorScheme.surfaceVariant,
                                        shape = RoundedCornerShape(
                                            topStart = 18.dp,
                                            topEnd = 18.dp,
                                            bottomStart = 4.dp,
                                            bottomEnd = 18.dp
                                        ),
                                        border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.55f)),
                                        modifier = Modifier
                                            .fillMaxWidth(0.88f)
                                            .testTag("streaming_response_bubble")
                                    ) {
                                        Column(modifier = Modifier.padding(12.dp)) {
                                            Text(
                                                text = "NEXOR • Streaming…",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = colorScheme.primary
                                            )
                                            Spacer(modifier = Modifier.height(3.dp))
                                            Text(
                                                text = status.streamingText,
                                                fontSize = 14.sp,
                                                color = primaryTextColor,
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
                                    color = when {
                                        isDark && isUser -> NexorNeonDeep.copy(alpha = 0.85f)
                                        isDark && !isUser -> NexorSurfaceDark
                                        isUser -> colorScheme.primaryContainer
                                        else -> colorScheme.surfaceVariant
                                    },
                                    shape = RoundedCornerShape(
                                        topStart = 18.dp,
                                        topEnd = 18.dp,
                                        bottomStart = if (isUser) 18.dp else 4.dp,
                                        bottomEnd = if (isUser) 4.dp else 18.dp
                                    ),
                                    border = BorderStroke(
                                        1.dp,
                                        if (isUser) colorScheme.primary.copy(alpha = 0.55f)
                                        else if (isDark) colorScheme.outline.copy(alpha = 0.75f)
                                        else colorScheme.outline.copy(alpha = 0.45f)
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
                                                color = if (isDark) NexorNeonGreen else colorScheme.primary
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
                                                        contentDescription = "Play NEXOR response",
                                                        tint = if (isDark) NexorNeonGreen else colorScheme.primary,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                }
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = msg.message,
                                            fontSize = 14.sp,
                                            color = primaryTextColor,
                                            lineHeight = 20.sp
                                        )

                                        if (searchResults.isNotEmpty()) {
                                            Spacer(modifier = Modifier.height(8.dp))
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(
                                                    imageVector = Icons.Default.Public,
                                                    contentDescription = null,
                                                    tint = if (isDark) NexorNeonGreen else colorScheme.primary,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(
                                                    text = "LIVE WEB RESULTS (${searchResults.size})",
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (isDark) NexorNeonGreen else colorScheme.primary,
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
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 3. Cyber Command Pill Input Bar ("Ask anything..." + Waveform/Send)
            val pillBrush = if (isDark) {
                SolidColor(NexorSurfaceDark)
            } else {
                SolidColor(colorScheme.surface)
            }

            val sendAction = {
                if (inputText.isNotBlank()) {
                    userSentMessage = true
                    viewModel.submitTextCommand(inputText)
                    inputText = ""
                } else {
                    viewModel.onOrbTapped()
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 580.dp)
                    .padding(bottom = 6.dp)
                    .clip(RoundedCornerShape(30.dp))
                    .background(pillBrush)
                    .border(
                        width = 1.2.dp,
                        color = if (isDark) NexorNeonGreen.copy(alpha = 0.55f) else colorScheme.primary.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(30.dp)
                    )
                    .padding(start = 20.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (inputText.isEmpty()) {
                        Text(
                            text = "Ask anything…",
                            fontSize = 15.sp,
                            color = if (isDark) Color.White.copy(alpha = 0.72f) else colorScheme.onSurfaceVariant
                        )
                    }
                    BasicTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        textStyle = TextStyle(
                            color = primaryTextColor,
                            fontSize = 15.sp
                        ),
                        cursorBrush = SolidColor(if (isDark) Color.White else colorScheme.primary),
                        maxLines = 4,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { sendAction() }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("chat_input_field")
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                IconButton(
                    onClick = sendAction,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(44.dp)
                        .clip(CircleShape)
                        .testTag("send_command_button")
                ) {
                    Icon(
                        imageVector = if (inputText.isNotBlank()) Icons.AutoMirrored.Filled.Send else Icons.Default.GraphicEq,
                        contentDescription = if (inputText.isNotBlank()) "Send message" else "Speak to NEXOR",
                        tint = if (isDark) Color.White else colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun PlaybackAndStatusPill(
    status: AssistantStatus,
    isDark: Boolean,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    onInterrupt: () -> Unit,
    onReplayLast: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        color = if (isDark) NexorSurfaceDark else colorScheme.surfaceVariant,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(
            1.dp,
            if (isDark) colorScheme.outline.copy(alpha = 0.75f) else colorScheme.outline.copy(alpha = 0.5f)
        ),
        modifier = Modifier.padding(horizontal = 4.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(
                        when (status.visualState) {
                            AssistantVisualState.IDLE -> NexorNeonGreen
                            AssistantVisualState.LISTENING -> NexorNeonGlow
                            AssistantVisualState.PROCESSING -> NexorAmber
                            AssistantVisualState.SPEAKING -> NexorEmerald
                            AssistantVisualState.WAITING -> NexorNeonGlow
                            AssistantVisualState.ERROR -> NexorCrimson
                        }
                    )
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = status.statusMessage,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = if (isDark) NexorTextPrimary else colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )

            if (status.visualState == AssistantVisualState.SPEAKING || status.isTtsSpeaking || status.isTtsPaused) {
                Spacer(modifier = Modifier.width(8.dp))
                if (status.isTtsPaused) {
                    Surface(
                        color = NexorNeonGreen.copy(alpha = 0.2f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, NexorNeonGreen.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .clickable(onClick = onResume)
                            .testTag("resume_speaking_button")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = "Resume", tint = NexorNeonGreen, modifier = Modifier.size(12.dp))
                            Spacer(modifier = Modifier.width(2.dp))
                            Text("Play", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = NexorNeonGreen)
                        }
                    }
                } else {
                    Surface(
                        color = NexorAmber.copy(alpha = 0.2f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, NexorAmber.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .clickable(onClick = onPause)
                            .testTag("pause_speaking_button")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Icon(Icons.Default.Pause, contentDescription = "Pause", tint = NexorAmber, modifier = Modifier.size(12.dp))
                            Spacer(modifier = Modifier.width(2.dp))
                            Text("Pause", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = NexorAmber)
                        }
                    }
                }
                Spacer(modifier = Modifier.width(6.dp))
                Surface(
                    color = NexorCrimson.copy(alpha = 0.2f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, NexorCrimson.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .clickable(onClick = onStop)
                        .testTag("stop_speaking_button")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Icon(Icons.Default.Stop, contentDescription = "Stop", tint = NexorCrimson, modifier = Modifier.size(12.dp))
                        Spacer(modifier = Modifier.width(2.dp))
                        Text("Stop", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = NexorCrimson)
                    }
                }
                Spacer(modifier = Modifier.width(6.dp))
                Surface(
                    color = NexorEmerald.copy(alpha = 0.18f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, NexorEmerald.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .clickable(onClick = onInterrupt)
                        .testTag("interrupt_speaking_button")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    ) {
                        Icon(Icons.Default.Mic, contentDescription = "Interrupt", tint = NexorNeonGreen, modifier = Modifier.size(12.dp))
                        Spacer(modifier = Modifier.width(2.dp))
                        Text("Interrupt", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = NexorNeonGreen)
                    }
                }
            } else if (status.currentSpokenText.isNotBlank()) {
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    color = NexorNeonGreen.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, NexorNeonGreen.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .clickable(onClick = onReplayLast)
                        .testTag("replay_last_button")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = "Play last response", tint = NexorNeonGreen, modifier = Modifier.size(12.dp))
                        Spacer(modifier = Modifier.width(3.dp))
                        Text("Play", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = NexorNeonGreen)
                    }
                }
            }
        }
    }
}

@Composable
private fun PendingActionConfirmationCard(
    pending: PendingConfirmationAction,
    viewModel: NexorViewModel
) {
    val colorScheme = MaterialTheme.colorScheme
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
                    Icon(Icons.Default.Security, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(18.dp))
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
                    TextButton(onClick = { isEditingDraft = !isEditingDraft }, modifier = Modifier.height(32.dp)) {
                        Icon(Icons.Default.Edit, contentDescription = "Edit Draft", tint = colorScheme.primary, modifier = Modifier.size(13.dp))
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(if (isEditingDraft) "Done Editing" else "Edit Draft", fontSize = 11.sp, color = colorScheme.primary)
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            Text(text = pending.actionTitle.uppercase(), fontSize = 14.sp, fontWeight = FontWeight.Black, color = colorScheme.onSurface)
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
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = colorScheme.primary, unfocusedBorderColor = colorScheme.outline),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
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
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = colorScheme.primary, unfocusedBorderColor = colorScheme.outline),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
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
                Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Warning, contentDescription = null, tint = NexorAmber, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = pending.consequences, fontSize = 11.sp, color = colorScheme.onSurface, lineHeight = 15.sp)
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
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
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
