package com.example.ui.screens

import android.content.Intent
import android.webkit.WebView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import com.example.ui.call.DialerActivity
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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.model.AssistantStatus
import com.example.data.model.AssistantVisualState
import com.example.data.model.PendingConfirmationAction
import com.example.engine.search.InternetSearchEngine
import com.example.engine.search.SearchResultItem
import com.example.ui.components.AnimatedVoiceOrb
import com.example.ui.components.AudioWaveformVisualizer
import com.example.ui.components.EmotionalRobotAvatar
import com.example.ui.components.cyberOutlinedTextFieldColors
import com.example.ui.theme.NexorAmber
import com.example.ui.theme.NexorBlack
import com.example.ui.theme.NexorCrimson
import com.example.ui.theme.NexorDivider
import com.example.ui.theme.NexorEmerald
import com.example.ui.theme.NexorNeonGlow
import com.example.ui.theme.NexorNeonGreen
import com.example.ui.theme.NexorSurfaceDark
import com.example.ui.theme.NexorTextPrimary
import com.example.ui.theme.NexorTextSecondary
import com.example.ui.viewmodel.NexorViewModel

@OptIn(ExperimentalLayoutApi::class)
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
    val currentEmotion by viewModel.currentEmotion.collectAsState()
    val receptionistState by viewModel.receptionistState.collectAsState()
    val youTubeUiState by viewModel.youTubeUiState.collectAsState()
    val uriHandler = LocalUriHandler.current

    var inputText by remember { mutableStateOf("") }
    var userSentMessage by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val colorScheme = MaterialTheme.colorScheme
    val isImeVisible = WindowInsets.isImeVisible

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            userSentMessage = true
            viewModel.analyzeSelectedWhatsAppPhoto(uri.toString())
        }
    }

    val isHeroMode = recentMessages.isEmpty() &&
        status.streamingText.isBlank() &&
        status.pendingAction == null

    LaunchedEffect(recentMessages.size) {
        if (recentMessages.isNotEmpty() && (userSentMessage || listState.firstVisibleItemIndex <= 1)) {
            listState.animateScrollToItem(0)
            userSentMessage = false
        }
    }

    val isDark = settings.darkTheme
    val backgroundModifier = Modifier
        .fillMaxSize()
        .background(if (isDark) NexorBlack else colorScheme.background)
        .drawBehind {
            if (isDark) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            NexorNeonGreen.copy(alpha = 0.09f),
                            NexorEmerald.copy(alpha = 0.03f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.5f, size.height * (if (isHeroMode) 0.34f else 0.18f)),
                        radius = size.width * 0.65f
                    ),
                    center = Offset(size.width * 0.5f, size.height * (if (isHeroMode) 0.34f else 0.18f)),
                    radius = size.width * 0.65f
                )
            } else {
                drawRect(color = colorScheme.background)
            }
        }

    val primaryTextColor = if (isDark) NexorTextPrimary else colorScheme.onBackground
    val secondaryTextColor = if (isDark) NexorTextSecondary else colorScheme.onSurfaceVariant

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
            // 1. Minimal Borderless Top Header (transparent icons + subtle engine status dot)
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
                    IconButton(
                        onClick = { viewModel.onEmergencyMuteTapped() },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(
                                if (settings.emergencyMicMute) NexorCrimson.copy(alpha = 0.16f) else Color.Transparent
                            )
                            .testTag("emergency_mic_toggle")
                    ) {
                        Icon(
                            imageVector = if (settings.emergencyMicMute) Icons.Default.MicOff else Icons.Default.Mic,
                            contentDescription = if (settings.emergencyMicMute) "Microphone muted" else "Toggle Microphone Mute",
                            tint = if (settings.emergencyMicMute) NexorCrimson else colorScheme.primary,
                            modifier = Modifier.size(21.dp)
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(
                                    if (!status.lastAiError.isNullOrBlank()) NexorAmber else NexorNeonGreen
                                )
                        )
                        Spacer(modifier = Modifier.width(7.dp))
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
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = primaryTextColor.copy(alpha = 0.92f),
                            letterSpacing = 0.7.sp
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (recentMessages.isNotEmpty()) {
                        IconButton(
                            onClick = { viewModel.clearConversationHistory() },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(44.dp)
                                .clip(CircleShape)
                                .testTag("clear_chat_home_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteSweep,
                                contentDescription = "Clear conversation",
                                tint = secondaryTextColor,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    val context = androidx.compose.ui.platform.LocalContext.current
                    IconButton(
                        onClick = {
                            context.startActivity(Intent(context, DialerActivity::class.java))
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(44.dp)
                            .clip(CircleShape)
                            .testTag("home_open_dialer_btn")
                    ) {
                        Icon(
                            imageVector = androidx.compose.material.icons.Icons.Default.PhoneInTalk,
                            contentDescription = "Open Phone Dialer",
                            tint = colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    IconButton(
                        onClick = onOpenMenu,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(44.dp)
                            .clip(CircleShape)
                            .testTag("main_menu_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "Open NEXOR Menu & Settings",
                            tint = colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            // Live Emergency Call Escalation Banner (Part 12)
            val escalation = receptionistState.emergencyEscalation
            if (escalation?.active == true) {
                Spacer(modifier = Modifier.height(6.dp))
                Surface(
                    color = NexorCrimson.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, NexorCrimson),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("assistant_emergency_escalation_banner")
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Warning, contentDescription = null, tint = NexorCrimson, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "URGENT CALL (${escalation.severity}) • ${escalation.callerName.ifBlank { escalation.callerNumber }}",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = NexorCrimson
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = escalation.reason,
                            fontSize = 11.sp,
                            color = primaryTextColor,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Button(
                                onClick = { viewModel.receptionistAnswerMyself(receptionistState.activeCallId) },
                                colors = ButtonDefaults.buttonColors(containerColor = NexorNeonGreen, contentColor = Color.Black),
                                modifier = Modifier.weight(1f).heightIn(min = 40.dp).testTag("home_esc_answer_btn")
                            ) {
                                Text("Answer", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = { viewModel.bossLetNexorContinue() },
                                border = BorderStroke(1.dp, colorScheme.primary),
                                modifier = Modifier.weight(1f).heightIn(min = 40.dp).testTag("home_esc_continue_btn")
                            ) {
                                Text("Let Continue", fontSize = 11.sp)
                            }
                            OutlinedButton(
                                onClick = { viewModel.bossHoldCaller(!receptionistState.isCallerOnHold) },
                                border = BorderStroke(1.dp, NexorAmber),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = NexorAmber),
                                modifier = Modifier.weight(0.9f).heightIn(min = 40.dp).testTag("home_esc_hold_btn")
                            ) {
                                Text(if (receptionistState.isCallerOnHold) "Resume" else "Hold", fontSize = 11.sp)
                            }
                        }
                    }
                }
            }

            // Compact Embedded YouTube IFrame Player Bar (Part 6)
            if (youTubeUiState.isVisible && youTubeUiState.videoId.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Surface(
                    color = colorScheme.surface,
                    border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.7f)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("assistant_youtube_player_card")
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "YouTube • ${youTubeUiState.queryTitle} (${youTubeUiState.playerState.label})",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                IconButton(
                                    onClick = { viewModel.controlYouTube("PLAY") },
                                    modifier = Modifier.size(36.dp).testTag("home_yt_play_btn")
                                ) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = "Play YouTube", tint = NexorNeonGreen, modifier = Modifier.size(18.dp))
                                }
                                IconButton(
                                    onClick = { viewModel.controlYouTube("PAUSE") },
                                    modifier = Modifier.size(36.dp).testTag("home_yt_pause_btn")
                                ) {
                                    Icon(Icons.Default.Pause, contentDescription = "Pause YouTube", tint = NexorAmber, modifier = Modifier.size(18.dp))
                                }
                                IconButton(
                                    onClick = { viewModel.controlYouTube("STOP") },
                                    modifier = Modifier.size(36.dp).testTag("home_yt_close_btn")
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = "Close YouTube", tint = NexorCrimson, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        AndroidView(
                            factory = { ctx ->
                                WebView(ctx).apply {
                                    tag = youTubeUiState.videoId
                                    viewModel.youTubeController.configureWebView(this, youTubeUiState.videoId)
                                }
                            },
                            update = { webView ->
                                if (webView.tag != youTubeUiState.videoId) {
                                    webView.tag = youTubeUiState.videoId
                                    viewModel.youTubeController.configureWebView(webView, youTubeUiState.videoId)
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(8.dp))
                                .testTag("assistant_youtube_webview")
                        )
                    }
                }
            }

            if (isHeroMode) {
                // 2A. Hero Minimalist Screen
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
                            if (settings.emotionalAvatarEnabled) {
                                EmotionalRobotAvatar(
                                    emotion = currentEmotion,
                                    visualState = status.visualState,
                                    audioRms = audioRms,
                                    avatarSize = 220.dp,
                                    modifier = Modifier.clickable { viewModel.onOrbTapped() }
                                )
                            } else {
                                AnimatedVoiceOrb(
                                    visualState = status.visualState,
                                    audioRms = audioRms,
                                    orbSize = 220.dp,
                                    onClick = { viewModel.onOrbTapped() }
                                )
                            }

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
                        text = "NEXOR COMPANION",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.4.sp,
                        color = secondaryTextColor,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = "Hey Boss",
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Medium,
                        color = primaryTextColor,
                        lineHeight = 36.sp,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = "I'm right here whenever you want to talk, check WhatsApp, or explore something curious.",
                        fontSize = 13.sp,
                        color = secondaryTextColor,
                        lineHeight = 19.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )

                    val proactive = status.proactivePrompt
                    if (proactive != null) {
                        Spacer(modifier = Modifier.height(14.dp))
                        ProactiveCompanionBanner(
                            message = proactive.message,
                            topic = proactive.category,
                            onEngage = {
                                userSentMessage = true
                                viewModel.submitTextCommand("Yes, tell me more")
                            },
                            onDismiss = { viewModel.dismissProactivePrompt() }
                        )
                    }

                    val moodHint = status.mentorMoodHint
                    if (!moodHint.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Surface(
                            color = NexorEmerald.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, NexorEmerald.copy(alpha = 0.4f))
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Default.Psychology, contentDescription = null, tint = NexorNeonGreen, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(text = moodHint, fontSize = 11.sp, color = primaryTextColor)
                            }
                        }
                    }

                    val showActiveStatusPill = status.visualState != AssistantVisualState.IDLE ||
                        status.isTtsSpeaking ||
                        status.isTtsPaused ||
                        !status.lastTtsError.isNullOrBlank() ||
                        !status.lastAiError.isNullOrBlank()

                    if (showActiveStatusPill) {
                        Spacer(modifier = Modifier.height(18.dp))
                        PlaybackAndStatusRow(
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
                // 2B. Active Borderless Terminal Chat & Search Results Mode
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
                            if (settings.emotionalAvatarEnabled) {
                                EmotionalRobotAvatar(
                                    emotion = currentEmotion,
                                    visualState = status.visualState,
                                    audioRms = audioRms,
                                    avatarSize = 104.dp,
                                    modifier = Modifier.clickable { viewModel.onOrbTapped() }
                                )
                            } else {
                                AnimatedVoiceOrb(
                                    visualState = status.visualState,
                                    audioRms = audioRms,
                                    orbSize = 104.dp,
                                    onClick = { viewModel.onOrbTapped() }
                                )
                            }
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

                    PlaybackAndStatusRow(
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

                    Spacer(modifier = Modifier.height(8.dp))
                    HorizontalDivider(color = colorScheme.outline.copy(alpha = 0.55f))

                    val proactiveActive = status.proactivePrompt
                    if (proactiveActive != null && status.pendingAction == null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        ProactiveCompanionBanner(
                            message = proactiveActive.message,
                            topic = proactiveActive.category,
                            onEngage = {
                                userSentMessage = true
                                viewModel.submitTextCommand("Yes, tell me more")
                            },
                            onDismiss = { viewModel.dismissProactivePrompt() }
                        )
                    }

                    val activeProgress = status.activeTaskProgress
                    AnimatedVisibility(
                        visible = activeProgress != null && status.pendingAction == null,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        if (activeProgress != null) {
                            Surface(
                                color = colorScheme.surface,
                                border = BorderStroke(1.dp, NexorNeonGreen.copy(alpha = 0.65f)),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp)
                                    .testTag("active_task_progress_card")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "STEP ${activeProgress.currentStepIndex}/${activeProgress.totalSteps} • ${activeProgress.state.name}",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = NexorNeonGreen
                                        )
                                        Text(
                                            text = activeProgress.statusMessage,
                                            fontSize = 12.sp,
                                            color = primaryTextColor,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    TextButton(
                                        onClick = { viewModel.cancelActiveTask() },
                                        modifier = Modifier.heightIn(min = 40.dp).testTag("cancel_active_task_button")
                                    ) {
                                        Text("Cancel", color = NexorCrimson, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }

                    // Autonomy Gate: Functional Bordered Approval Prompt
                    AnimatedVisibility(
                        visible = status.pendingAction != null,
                        enter = fadeIn() + slideInVertically(),
                        exit = fadeOut() + slideOutVertically()
                    ) {
                        val pending = status.pendingAction
                        if (pending != null) {
                            PendingActionConfirmationSection(
                                pending = pending,
                                viewModel = viewModel
                            )
                        }
                    }

                    // Borderless Cyber Transcript Stream
                    LazyColumn(
                        state = listState,
                        reverseLayout = true,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (status.streamingText.isNotBlank()) {
                            item(key = "streaming_response_bubble") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp)
                                        .testTag("streaming_response_bubble"),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(2.5.dp)
                                            .height(34.dp)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(colorScheme.primary)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "NEXOR • STREAMING",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = colorScheme.primary,
                                            letterSpacing = 0.8.sp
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

                        items(recentMessages, key = { it.id }) { msg ->
                            val isUser = msg.sender == "USER"
                            val searchResults = remember(msg.searchResultsJson) {
                                InternetSearchEngine.deserializeResults(msg.searchResultsJson)
                            }

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp)
                            ) {
                                if (isUser) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .widthIn(max = 460.dp)
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(if (isDark) NexorSurfaceDark else colorScheme.primaryContainer.copy(alpha = 0.45f))
                                                .padding(horizontal = 14.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = msg.message,
                                                fontSize = 14.sp,
                                                color = primaryTextColor,
                                                lineHeight = 20.sp
                                            )
                                        }
                                    }
                                } else {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .width(2.5.dp)
                                                .height(22.dp)
                                                .clip(RoundedCornerShape(2.dp))
                                                .background(colorScheme.primary)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "NEXOR",
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = colorScheme.primary,
                                                    letterSpacing = 0.8.sp
                                                )
                                                IconButton(
                                                    onClick = { viewModel.replayMessage(msg.message) },
                                                    modifier = Modifier
                                                        .size(28.dp)
                                                        .testTag("replay_msg_${msg.id}")
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                                        contentDescription = "Play NEXOR response",
                                                        tint = colorScheme.primary,
                                                        modifier = Modifier.size(16.dp)
                                                    )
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
                                                    SearchResultItemRow(
                                                        item = item,
                                                        onClick = {
                                                            try {
                                                                uriHandler.openUri(item.url)
                                                            } catch (_: Exception) {
                                                            }
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    HorizontalDivider(color = colorScheme.outline.copy(alpha = 0.4f), thickness = 0.5.dp)
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // 3. Functional Cyber Command Input Bar ("Ask anything..." + Waveform/Send)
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
                    .clip(RoundedCornerShape(28.dp))
                    .background(pillBrush)
                    .border(
                        width = 1.dp,
                        color = if (isDark) NexorNeonGreen.copy(alpha = 0.55f) else colorScheme.primary.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(28.dp)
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
                            color = secondaryTextColor.copy(alpha = 0.78f)
                        )
                    }
                    BasicTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        textStyle = TextStyle(
                            color = primaryTextColor,
                            fontSize = 15.sp
                        ),
                        cursorBrush = SolidColor(colorScheme.primary),
                        maxLines = 4,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { sendAction() }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("chat_input_field")
                    )
                }

                Spacer(modifier = Modifier.width(4.dp))

                IconButton(
                    onClick = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(44.dp)
                        .clip(CircleShape)
                        .testTag("pick_photo_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Image,
                        contentDescription = "Share a photo with NEXOR",
                        tint = secondaryTextColor,
                        modifier = Modifier.size(20.dp)
                    )
                }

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
                        tint = colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ProactiveCompanionBanner(
    message: String,
    topic: String,
    onEngage: () -> Unit,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        color = colorScheme.surface.copy(alpha = 0.92f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, NexorNeonGreen.copy(alpha = 0.55f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("proactive_prompt_card")
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "COMPANION SPARK • ${topic.uppercase()}",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = NexorNeonGreen,
                    letterSpacing = 0.7.sp
                )
                IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Dismiss", tint = colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = message,
                fontSize = 13.sp,
                color = colorScheme.onSurface,
                lineHeight = 18.sp
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onEngage, modifier = Modifier.heightIn(min = 40.dp)) {
                    Text("Tell me more", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = colorScheme.primary)
                }
                TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 40.dp)) {
                    Text("Maybe later", fontSize = 12.sp, color = colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun PlaybackAndStatusRow(
    status: AssistantStatus,
    isDark: Boolean,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    onInterrupt: () -> Unit,
    onReplayLast: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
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
                    color = NexorNeonGreen.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, NexorNeonGreen.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .clickable(onClick = onResume)
                        .testTag("resume_speaking_button")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = "Resume", tint = NexorNeonGreen, modifier = Modifier.size(12.dp))
                        Spacer(modifier = Modifier.width(2.dp))
                        Text("Play", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = NexorNeonGreen)
                    }
                }
            } else {
                Surface(
                    color = NexorAmber.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, NexorAmber.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .clickable(onClick = onPause)
                        .testTag("pause_speaking_button")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Default.Pause, contentDescription = "Pause", tint = NexorAmber, modifier = Modifier.size(12.dp))
                        Spacer(modifier = Modifier.width(2.dp))
                        Text("Pause", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = NexorAmber)
                    }
                }
            }
            Spacer(modifier = Modifier.width(6.dp))
            Surface(
                color = NexorCrimson.copy(alpha = 0.16f),
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, NexorCrimson.copy(alpha = 0.55f)),
                modifier = Modifier
                    .clickable(onClick = onStop)
                    .testTag("stop_speaking_button")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Icon(Icons.Default.Stop, contentDescription = "Stop", tint = NexorCrimson, modifier = Modifier.size(12.dp))
                    Spacer(modifier = Modifier.width(2.dp))
                    Text("Stop", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = NexorCrimson)
                }
            }
            Spacer(modifier = Modifier.width(6.dp))
            Surface(
                color = NexorEmerald.copy(alpha = 0.16f),
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, NexorEmerald.copy(alpha = 0.55f)),
                modifier = Modifier
                    .clickable(onClick = onInterrupt)
                    .testTag("interrupt_speaking_button")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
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
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, NexorNeonGreen.copy(alpha = 0.5f)),
                modifier = Modifier
                    .clickable(onClick = onReplayLast)
                    .testTag("replay_last_button")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = "Play last response", tint = NexorNeonGreen, modifier = Modifier.size(12.dp))
                    Spacer(modifier = Modifier.width(3.dp))
                    Text("Play", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = NexorNeonGreen)
                }
            }
        }
    }
}

@Composable
private fun PendingActionConfirmationSection(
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

    Surface(
        color = colorScheme.surface,
        border = BorderStroke(1.2.dp, colorScheme.primary),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .testTag("pending_confirmation_card")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.Security, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "AUTONOMY GATE • APPROVAL REQUIRED",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.primary,
                        letterSpacing = 0.7.sp
                    )
                }
                if (canEditDraft) {
                    TextButton(onClick = { isEditingDraft = !isEditingDraft }, modifier = Modifier.heightIn(min = 40.dp)) {
                        Icon(Icons.Default.Edit, contentDescription = "Edit Draft", tint = colorScheme.primary, modifier = Modifier.size(13.dp))
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(if (isEditingDraft) "Done" else "Edit", fontSize = 11.sp, color = colorScheme.primary)
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            Text(text = pending.actionTitle.uppercase(), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = colorScheme.onSurface)
            Spacer(modifier = Modifier.height(6.dp))

            if (isEditingDraft && canEditDraft) {
                val tfColors = cyberOutlinedTextFieldColors()
                OutlinedTextField(
                    value = draftRecipient,
                    onValueChange = {
                        draftRecipient = it
                        draftModified = true
                        viewModel.modifyPendingActionDraft(it, draftContent)
                    },
                    label = { Text("Target / Title", fontSize = 11.sp) },
                    singleLine = true,
                    colors = tfColors,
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
                    colors = tfColors,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
                )
            } else {
                HorizontalDivider(color = NexorDivider)
                Spacer(modifier = Modifier.height(6.dp))
                Row {
                    Text("Target: ", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = colorScheme.primary)
                    Text(pending.targetRecipient, fontSize = 12.sp, color = colorScheme.onSurface)
                }
                Spacer(modifier = Modifier.height(4.dp))
                Row {
                    Text("Payload: ", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = colorScheme.primary)
                    Text(pending.actionContent, fontSize = 12.sp, color = colorScheme.onSurface)
                }
                Spacer(modifier = Modifier.height(6.dp))
                HorizontalDivider(color = NexorDivider)
            }

            Spacer(modifier = Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Warning, contentDescription = null, tint = NexorAmber, modifier = Modifier.size(15.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(text = pending.consequences, fontSize = 11.sp, color = NexorAmber, lineHeight = 15.sp)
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
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { viewModel.cancelPendingAction() },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = NexorCrimson),
                    border = BorderStroke(1.dp, NexorCrimson.copy(alpha = 0.6f)),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("cancel_pending_button")
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Reject", modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Reject", maxLines = 1, softWrap = false)
                }
                Button(
                    onClick = { viewModel.confirmPendingAction() },
                    colors = ButtonDefaults.buttonColors(containerColor = colorScheme.primary, contentColor = colorScheme.onPrimary),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("confirm_pending_button")
                ) {
                    Icon(Icons.Default.Check, contentDescription = "Approve", modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Approve", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@Composable
private fun SearchResultItemRow(
    item: SearchResultItem,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp)
            .testTag("search_result_card")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = item.source.uppercase(),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = colorScheme.primary,
                letterSpacing = 0.6.sp
            )
            Icon(
                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                contentDescription = "Open link",
                tint = colorScheme.primary,
                modifier = Modifier.size(14.dp)
            )
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = item.title,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = colorScheme.onSurface,
            lineHeight = 17.sp
        )
        if (item.description.isNotBlank()) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = item.description,
                fontSize = 12.sp,
                color = colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 16.sp
            )
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = item.url,
            fontSize = 10.sp,
            color = colorScheme.primary.copy(alpha = 0.85f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(6.dp))
        HorizontalDivider(color = colorScheme.outline.copy(alpha = 0.45f), thickness = 0.5.dp)
    }
}
