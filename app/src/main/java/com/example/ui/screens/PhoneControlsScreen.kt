package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import android.webkit.WebView
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FlashlightOff
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Snooze
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.ViewCarousel
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import com.example.alarm.NaturalTimeParser
import com.example.alarm.TimeParseResult
import com.example.media.YouTubePlayerState
import com.example.security.NexorPermissionEngine
import com.example.ui.components.CyberBadge
import com.example.ui.components.CyberCommandCard
import com.example.ui.components.CyberHorizontalDivider
import com.example.ui.components.CyberSectionHeader
import com.example.ui.components.cyberOutlinedTextFieldColors
import com.example.ui.theme.NexorAmber
import com.example.ui.theme.NexorCrimson
import com.example.ui.theme.NexorEmerald
import com.example.ui.theme.NexorNeonGreen
import com.example.ui.viewmodel.NexorViewModel

@Composable
fun PhoneControlsScreen(
    viewModel: NexorViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val musicUiState by viewModel.musicUiState.collectAsState()
    val youTubeUiState by viewModel.youTubeUiState.collectAsState()
    val screenControlStatus by viewModel.screenControlStatus.collectAsState()
    val screenActionMessage by viewModel.screenActionMessage.collectAsState()
    val scheduledReminders by viewModel.scheduledReminders.collectAsState()
    val permissionSnapshot by viewModel.permissionSnapshot.collectAsState()
    val musicActionMessage by viewModel.musicActionMessage.collectAsState()
    val alarmActionStatus by viewModel.alarmActionStatus.collectAsState()
    var ytQueryInput by remember { mutableStateOf("") }

    var pendingFlashCommand by remember { mutableStateOf<String?>(null) }
    var showCameraRationale by remember { mutableStateOf(false) }
    var showCalendarRationale by remember { mutableStateOf(false) }
    var showScheduleDialog by remember { mutableStateOf(false) }
    var scheduleKind by remember { mutableStateOf("ALARM") }
    var scheduleTitle by remember { mutableStateOf("") }
    var scheduleTimeText by remember { mutableStateOf("") }
    var scheduleParseError by remember { mutableStateOf<String?>(null) }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshMusicLibrary()
        if (!granted) {
            Toast.makeText(context, "Audio permission denied. You can still use Pick Audio.", Toast.LENGTH_SHORT).show()
        }
    }

    val pickAudioLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.addPickedAudioUris(uris)
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshDiagnostics()
        if (granted) {
            pendingFlashCommand?.let { viewModel.submitTextCommand(it) }
        } else {
            Toast.makeText(context, "Camera permission is optional; needed only for flashlight.", Toast.LENGTH_SHORT).show()
        }
        pendingFlashCommand = null
    }

    val calendarPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshDiagnostics()
        viewModel.submitTextCommand("What's on my calendar today?")
        if (!granted) {
            Toast.makeText(context, "Showing local tasks only; Calendar access denied.", Toast.LENGTH_SHORT).show()
        }
    }

    if (showCameraRationale) {
        AlertDialog(
            onDismissRequest = {
                showCameraRationale = false
                pendingFlashCommand = null
            },
            title = { Text("Camera Permission for Flashlight") },
            text = { Text("NEXOR only uses Camera access to toggle the rear LED torch hardware on your device. No photos or video are captured.") },
            confirmButton = {
                Button(onClick = {
                    showCameraRationale = false
                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                }) {
                    Text("Continue")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showCameraRationale = false
                    pendingFlashCommand = null
                }) {
                    Text("Not Now")
                }
            }
        )
    }

    if (showCalendarRationale) {
        AlertDialog(
            onDismissRequest = { showCalendarRationale = false },
            title = { Text("Calendar Access for Daily Agenda") },
            text = { Text("Grant read-only Calendar access so NEXOR can include phone calendar events alongside your local tasks.") },
            confirmButton = {
                Button(onClick = {
                    showCalendarRationale = false
                    calendarPermissionLauncher.launch(Manifest.permission.READ_CALENDAR)
                }) {
                    Text("Allow Calendar")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showCalendarRationale = false
                    viewModel.submitTextCommand("What's on my calendar today?")
                }) {
                    Text("Tasks Only")
                }
            }
        )
    }

    if (showScheduleDialog) {
        val tfColors = cyberOutlinedTextFieldColors()
        AlertDialog(
            onDismissRequest = { showScheduleDialog = false },
            title = { Text(if (scheduleKind == "ALARM") "Schedule NEXOR Alarm" else "Schedule NEXOR Reminder") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = scheduleTitle,
                        onValueChange = { scheduleTitle = it },
                        label = { Text(if (scheduleKind == "ALARM") "Alarm Label" else "Reminder Title") },
                        singleLine = true,
                        colors = tfColors,
                        modifier = Modifier.fillMaxWidth().testTag("schedule_title_input")
                    )
                    OutlinedTextField(
                        value = scheduleTimeText,
                        onValueChange = {
                            scheduleTimeText = it
                            scheduleParseError = null
                        },
                        label = { Text("When (e.g. 6:30 AM, in 15 mins, kal subah 7 baje)") },
                        singleLine = true,
                        colors = tfColors,
                        modifier = Modifier.fillMaxWidth().testTag("schedule_time_input")
                    )
                    if (scheduleParseError != null) {
                        Text(
                            text = scheduleParseError.orEmpty(),
                            fontSize = 11.sp,
                            color = NexorAmber
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        when (val parsed = NaturalTimeParser.parse(scheduleTimeText, isAlarm = scheduleKind == "ALARM")) {
                            is TimeParseResult.Parsed -> {
                                viewModel.createAlarmOrReminder(
                                    title = scheduleTitle.ifBlank {
                                        if (scheduleKind == "ALARM") "NEXOR Alarm" else "NEXOR Reminder"
                                    },
                                    kind = scheduleKind,
                                    triggerAtMillis = parsed.triggerAtMillis,
                                    repeatDaysCsv = parsed.repeatDaysCsv
                                )
                                showScheduleDialog = false
                                scheduleTitle = ""
                                scheduleTimeText = ""
                                scheduleParseError = null
                            }
                            is TimeParseResult.NeedsClarification -> {
                                scheduleParseError = parsed.question
                            }
                            TimeParseResult.Unparsed -> {
                                scheduleParseError = "Please enter a clear time like '7:00 AM' or 'in 20 minutes'."
                            }
                        }
                    },
                    modifier = Modifier.testTag("confirm_schedule_dialog_button")
                ) {
                    Text("Save & Schedule")
                }
            },
            dismissButton = {
                TextButton(onClick = { showScheduleDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    fun triggerFlashlight(turnOn: Boolean) {
        val cmd = if (turnOn) "Turn on flashlight" else "Turn off flashlight"
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            viewModel.submitTextCommand(cmd)
        } else {
            pendingFlashCommand = cmd
            showCameraRationale = true
        }
    }

    fun triggerDailyAgenda() {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED) {
            viewModel.submitTextCommand("What's on my calendar today?")
        } else {
            showCalendarRationale = true
        }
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
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            // Header (Borderless)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Icon(
                    imageVector = Icons.Default.PhoneAndroid,
                    contentDescription = null,
                    tint = colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "DEVICE CONTROL CENTER",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onBackground,
                        letterSpacing = 1.sp
                    )
                    Text(
                        text = "Native Android integrations, hardware & app navigation",
                        fontSize = 12.sp,
                        color = colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            CyberHorizontalDivider()
            Spacer(modifier = Modifier.height(14.dp))

            // Live Telemetry Queries (Borderless)
            CyberSectionHeader(
                title = "LIVE TELEMETRY",
                icon = Icons.Default.BatteryChargingFull
            )
            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { viewModel.submitTextCommand("How much battery is left?") },
                    border = BorderStroke(1.dp, NexorNeonGreen.copy(alpha = 0.65f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = colorScheme.surface,
                        contentColor = NexorNeonGreen
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("check_battery_button")
                ) {
                    Icon(Icons.Default.BatteryChargingFull, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Query Battery", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                }

                OutlinedButton(
                    onClick = { viewModel.submitTextCommand("Check internet connection") },
                    border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.65f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = colorScheme.surface,
                        contentColor = colorScheme.primary
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("check_network_button")
                ) {
                    Icon(Icons.Default.Wifi, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Query Network", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                }
            }

        Spacer(modifier = Modifier.height(16.dp))
        CyberHorizontalDivider()
        Spacer(modifier = Modifier.height(14.dp))

        // Embedded YouTube IFrame Player API Card (Part 6)
        CyberCommandCard(
            isHighlighted = youTubeUiState.isVisible,
            accentColor = if (youTubeUiState.playerState == YouTubePlayerState.PLAYING) NexorNeonGreen else colorScheme.primary,
            modifier = Modifier.testTag("youtube_player_card")
        ) {
            CyberSectionHeader(
                title = "YOUTUBE EMBEDDED PLAYER",
                icon = Icons.Default.PlayArrow,
                badgeText = if (youTubeUiState.isVisible) youTubeUiState.playerState.label.uppercase() else "IFRAME API",
                badgeColor = when (youTubeUiState.playerState) {
                    YouTubePlayerState.PLAYING -> NexorNeonGreen
                    YouTubePlayerState.ERROR -> NexorCrimson
                    else -> colorScheme.primary
                }
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = ytQueryInput,
                    onValueChange = { ytQueryInput = it },
                    label = { Text("Song, video query or YouTube link") },
                    singleLine = true,
                    colors = cyberOutlinedTextFieldColors(),
                    modifier = Modifier.weight(1f).testTag("youtube_query_input")
                )
                Button(
                    onClick = { viewModel.playYouTubeQuery(ytQueryInput) },
                    colors = ButtonDefaults.buttonColors(containerColor = colorScheme.primary, contentColor = colorScheme.onPrimary),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("youtube_play_query_btn")
                ) {
                    Text("Play", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
            if (youTubeUiState.errorDetail.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = youTubeUiState.errorDetail,
                    fontSize = 11.sp,
                    color = NexorCrimson
                )
            }
            if (youTubeUiState.isVisible && youTubeUiState.videoId.isNotBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "${youTubeUiState.queryTitle} (${youTubeUiState.videoId})",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(6.dp))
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
                        .clip(RoundedCornerShape(10.dp))
                        .testTag("youtube_iframe_webview")
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { viewModel.controlYouTube("PLAY") },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("yt_play_btn")
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = "Play YouTube", modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Play", fontSize = 11.sp)
                    }
                    OutlinedButton(
                        onClick = { viewModel.controlYouTube("PAUSE") },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("yt_pause_btn")
                    ) {
                        Icon(Icons.Default.Pause, contentDescription = "Pause YouTube", modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Pause", fontSize = 11.sp)
                    }
                    OutlinedButton(
                        onClick = { viewModel.controlYouTube("STOP") },
                        border = BorderStroke(1.dp, NexorCrimson.copy(alpha = 0.7f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = NexorCrimson),
                        modifier = Modifier.weight(0.8f).heightIn(min = 48.dp).testTag("yt_close_btn")
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Close YouTube", modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Close", fontSize = 11.sp)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
        CyberHorizontalDivider()
        Spacer(modifier = Modifier.height(14.dp))

        // Compliant Screen Lock, Wake & Unlock Assist (Part 5)
        CyberCommandCard(modifier = Modifier.testTag("screen_control_card")) {
            CyberSectionHeader(
                title = "COMPLIANT SCREEN CONTROL",
                icon = Icons.Default.Lock,
                badgeText = if (screenControlStatus.isDeviceLocked) "LOCKED" else "AWAKE",
                badgeColor = if (screenControlStatus.isDeviceLocked) NexorAmber else NexorNeonGreen
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CyberBadge(
                    text = if (screenControlStatus.accessibilityLockAvailable) "ACCESSIBILITY LOCK" else "NO ACC LOCK",
                    color = if (screenControlStatus.accessibilityLockAvailable) NexorNeonGreen else NexorAmber
                )
                CyberBadge(
                    text = if (screenControlStatus.deviceAdminLockAvailable) "ADMIN LOCK READY" else "ADMIN LOCK OFF",
                    color = if (screenControlStatus.deviceAdminLockAvailable) NexorNeonGreen else colorScheme.primary
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { viewModel.lockDeviceScreen() },
                    border = BorderStroke(1.dp, NexorAmber.copy(alpha = 0.7f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = NexorAmber),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("screen_lock_button")
                ) {
                    Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Lock", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = { viewModel.wakeDeviceScreen() },
                    border = BorderStroke(1.dp, NexorNeonGreen.copy(alpha = 0.7f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = NexorNeonGreen),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("screen_wake_button")
                ) {
                    Icon(Icons.Default.WbSunny, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Wake", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = { viewModel.unlockDeviceAssist(context as? Activity) },
                    border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.7f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colorScheme.primary),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1.1f).heightIn(min = 48.dp).testTag("screen_unlock_assist_button")
                ) {
                    Icon(Icons.Default.LockOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Unlock UI", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
            if (!screenActionMessage.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = screenActionMessage.orEmpty(),
                    fontSize = 11.sp,
                    color = colorScheme.primary,
                    lineHeight = 15.sp
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Uses OS Accessibility/Device Admin & KeyguardManager; never bypasses PIN, pattern, or biometric locks.",
                fontSize = 10.sp,
                color = colorScheme.onSurfaceVariant,
                lineHeight = 14.sp
            )
        }

        Spacer(modifier = Modifier.height(16.dp))
        CyberHorizontalDivider()
        Spacer(modifier = Modifier.height(14.dp))

        // Hardware Flashlight & Notifications
        CyberSectionHeader(
            title = "FLASHLIGHT & NOTIFICATIONS",
            icon = Icons.Default.FlashlightOn
        )
        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = { triggerFlashlight(true) },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f).testTag("flashlight_on_button")
            ) {
                Icon(Icons.Default.FlashlightOn, contentDescription = null, tint = NexorAmber, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Torch ON", color = colorScheme.onSurface)
            }
            OutlinedButton(
                onClick = { triggerFlashlight(false) },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f).testTag("flashlight_off_button")
            ) {
                Icon(Icons.Default.FlashlightOff, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Torch OFF", color = colorScheme.onSurface)
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        OutlinedButton(
            onClick = { viewModel.submitTextCommand("Read my recent notifications") },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().testTag("read_all_notifications_button")
        ) {
            Icon(Icons.Default.Notifications, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Read Recent Notifications Aloud", color = colorScheme.primary, fontWeight = FontWeight.SemiBold)
        }

        Spacer(modifier = Modifier.height(8.dp))

        OutlinedButton(
            onClick = { triggerDailyAgenda() },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().testTag("read_today_agenda_button")
        ) {
            Icon(Icons.Default.CalendarToday, contentDescription = null, tint = NexorNeonGreen, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Check Today's Calendar & Tasks", color = colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
        }

        Spacer(modifier = Modifier.height(16.dp))
        CyberHorizontalDivider()
        Spacer(modifier = Modifier.height(14.dp))

        // Application Launchers
        CyberSectionHeader(
            title = "APPLICATION LAUNCHERS",
            icon = Icons.Default.Apps
        )
        Spacer(modifier = Modifier.height(10.dp))

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppLaunchButton("WhatsApp", Icons.AutoMirrored.Filled.Chat, NexorNeonGreen, Modifier.weight(1f)) {
                viewModel.submitTextCommand("Open WhatsApp")
            }
            AppLaunchButton("YouTube", Icons.Default.PlayArrow, NexorEmerald, Modifier.weight(1f)) {
                viewModel.submitTextCommand("Open YouTube")
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppLaunchButton("Camera", Icons.Default.CameraAlt, colorScheme.primary, Modifier.weight(1f)) {
                viewModel.submitTextCommand("Open Camera")
            }
            AppLaunchButton("Settings", Icons.Default.Settings, NexorEmerald, Modifier.weight(1f)) {
                viewModel.submitTextCommand("Open Settings")
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppLaunchButton("Contacts", Icons.Default.Contacts, colorScheme.primary, Modifier.weight(1f)) {
                viewModel.submitTextCommand("Open Contacts")
            }
            AppLaunchButton("VYBE", Icons.Default.Apps, colorScheme.primary, Modifier.weight(1f)) {
                viewModel.submitTextCommand("Open VYBE")
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
        CyberHorizontalDivider()
        Spacer(modifier = Modifier.height(14.dp))

        // Settings & Accessibility Navigation
        CyberSectionHeader(
            title = "SYSTEM NAVIGATION",
            icon = Icons.Default.Home
        )
        Spacer(modifier = Modifier.height(10.dp))

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { viewModel.submitTextCommand("Open wifi settings") },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f).testTag("open_wifi_settings_button")
            ) {
                Icon(Icons.Default.Wifi, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Wi-Fi", fontSize = 12.sp)
            }
            OutlinedButton(
                onClick = { viewModel.submitTextCommand("Open bluetooth settings") },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f).testTag("open_bt_settings_button")
            ) {
                Icon(Icons.Default.Bluetooth, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Bluetooth", fontSize = 12.sp)
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { viewModel.submitTextCommand("Go home") },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f).testTag("go_home_button")
            ) {
                Icon(Icons.Default.Home, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Home", fontSize = 12.sp)
            }
            OutlinedButton(
                onClick = { viewModel.submitTextCommand("Open recent apps") },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f).testTag("recent_apps_button")
            ) {
                Icon(Icons.Default.ViewCarousel, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Recents", fontSize = 12.sp)
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
        CyberHorizontalDivider()
        Spacer(modifier = Modifier.height(14.dp))

        // Volume & Media Controls
        CyberSectionHeader(
            title = "AUDIO & HARDWARE VOLUME",
            icon = Icons.AutoMirrored.Filled.VolumeUp
        )
        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = { viewModel.submitTextCommand("Decrease volume") },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f).testTag("volume_down_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.VolumeDown, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Volume Down")
            }
            OutlinedButton(
                onClick = { viewModel.submitTextCommand("Increase volume") },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f).testTag("volume_up_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Volume Up")
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = { viewModel.submitTextCommand("Previous song") },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f).testTag("media_prev_button")
            ) {
                Icon(Icons.Default.SkipPrevious, contentDescription = "Previous track", modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Prev", fontSize = 12.sp)
            }
            OutlinedButton(
                onClick = { viewModel.submitTextCommand("Pause music") },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f).testTag("media_pause_button")
            ) {
                Icon(Icons.Default.Pause, contentDescription = "Pause media", modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Pause", fontSize = 12.sp)
            }
            OutlinedButton(
                onClick = { viewModel.submitTextCommand("Next song") },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f).testTag("media_next_button")
            ) {
                Icon(Icons.Default.SkipNext, contentDescription = "Next track", modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Next", fontSize = 12.sp)
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
        CyberHorizontalDivider()
        Spacer(modifier = Modifier.height(14.dp))

        // NEXOR Local Music Player (Media3 ExoPlayer)
        CyberCommandCard(
            isHighlighted = musicUiState.isPlaying,
            accentColor = if (musicUiState.isPlaying) NexorNeonGreen else colorScheme.primary,
            modifier = Modifier.testTag("local_music_player_card")
        ) {
            CyberSectionHeader(
                title = "NEXOR LOCAL MUSIC PLAYER",
                icon = Icons.Default.LibraryMusic,
                badgeText = if (musicUiState.isPlaying) "PLAYING" else "${musicUiState.libraryTracks.size} TRACKS",
                badgeColor = if (musicUiState.isPlaying) NexorNeonGreen else colorScheme.primary
            )
            Spacer(modifier = Modifier.height(8.dp))

            val curTrack = musicUiState.currentTrack
            Text(
                text = curTrack?.let { "${it.title} — ${it.artist}" } ?: "No track active",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = if (curTrack != null) colorScheme.primary else colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = musicActionMessage ?: musicUiState.statusNote,
                fontSize = 11.sp,
                color = colorScheme.onSurfaceVariant,
                lineHeight = 15.sp
            )

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!musicUiState.hasMediaPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    OutlinedButton(
                        onClick = { audioPermissionLauncher.launch(Manifest.permission.READ_MEDIA_AUDIO) },
                        border = BorderStroke(1.dp, NexorAmber.copy(alpha = 0.7f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = NexorAmber),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("grant_audio_access_button")
                    ) {
                        Text("Grant Audio", fontSize = 11.sp, softWrap = false)
                    }
                }
                OutlinedButton(
                    onClick = { pickAudioLauncher.launch(arrayOf("audio/*")) },
                    border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.65f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colorScheme.primary),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("pick_audio_files_button")
                ) {
                    Icon(Icons.Default.AudioFile, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Pick Audio", fontSize = 11.sp, softWrap = false)
                }
                OutlinedButton(
                    onClick = { viewModel.refreshMusicLibrary() },
                    border = BorderStroke(1.dp, NexorNeonGreen.copy(alpha = 0.65f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = NexorNeonGreen),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("refresh_music_library_button")
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Scan Library", fontSize = 11.sp, softWrap = false)
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { viewModel.controlMusic("PREVIOUS") },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("music_player_prev_button")
                ) {
                    Icon(Icons.Default.SkipPrevious, contentDescription = "Previous track", modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Prev", fontSize = 12.sp)
                }
                Button(
                    onClick = { viewModel.controlMusic("PLAY_PAUSE") },
                    colors = ButtonDefaults.buttonColors(containerColor = colorScheme.primary, contentColor = colorScheme.onPrimary),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1.2f).heightIn(min = 48.dp).testTag("music_player_toggle_button")
                ) {
                    Icon(
                        imageVector = if (musicUiState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (musicUiState.isPlaying) "Pause music" else "Play music",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(if (musicUiState.isPlaying) "Pause" else "Play", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = { viewModel.controlMusic("NEXT") },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("music_player_next_button")
                ) {
                    Icon(Icons.Default.SkipNext, contentDescription = "Next track", modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Next", fontSize = 12.sp)
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            val repeatLabel = when (musicUiState.repeatMode) {
                Player.REPEAT_MODE_ONE -> "Repeat: ONE"
                Player.REPEAT_MODE_ALL -> "Repeat: ALL"
                else -> "Repeat: OFF"
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = { viewModel.controlMusic("TOGGLE_SHUFFLE") },
                    border = BorderStroke(1.dp, if (musicUiState.shuffleEnabled) NexorNeonGreen else colorScheme.outline.copy(alpha = 0.6f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = if (musicUiState.shuffleEnabled) NexorNeonGreen else colorScheme.onSurface
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("music_shuffle_button")
                ) {
                    Icon(Icons.Default.Shuffle, contentDescription = "Toggle Shuffle", modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(if (musicUiState.shuffleEnabled) "Shuffle: ON" else "Shuffle: OFF", fontSize = 11.sp, maxLines = 1)
                }
                OutlinedButton(
                    onClick = { viewModel.controlMusic("CYCLE_REPEAT") },
                    border = BorderStroke(
                        1.dp,
                        if (musicUiState.repeatMode != Player.REPEAT_MODE_OFF) NexorNeonGreen else colorScheme.outline.copy(alpha = 0.6f)
                    ),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = if (musicUiState.repeatMode != Player.REPEAT_MODE_OFF) NexorNeonGreen else colorScheme.onSurface
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("music_repeat_button")
                ) {
                    Icon(Icons.Default.Repeat, contentDescription = "Cycle Repeat Mode", modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(repeatLabel, fontSize = 11.sp, maxLines = 1)
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            CyberBadge(
                text = "AUDIO OUTPUT: ${musicUiState.audioOutputRoute.uppercase()}",
                color = colorScheme.primary
            )

            if (musicUiState.libraryTracks.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Local Tracks (Tap to Play via Media3)",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(6.dp))
                musicUiState.libraryTracks.take(8).forEach { track ->
                    val isCurrent = curTrack?.id == track.id
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable { viewModel.playMusicTrack(track) }
                            .padding(vertical = 6.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.MusicNote,
                                contentDescription = null,
                                tint = if (isCurrent) NexorNeonGreen else colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = track.title,
                                    fontSize = 13.sp,
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isCurrent) NexorNeonGreen else colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${track.artist} • ${track.album}",
                                    fontSize = 11.sp,
                                    color = colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (isCurrent) {
                            CyberBadge(text = if (musicUiState.isPlaying) "PLAYING" else "LOADED", color = NexorNeonGreen)
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
        CyberHorizontalDivider()
        Spacer(modifier = Modifier.height(14.dp))

        // Persistent Alarms & Reminders Engine
        CyberCommandCard(modifier = Modifier.testTag("alarms_reminders_card")) {
            CyberSectionHeader(
                title = "PERSISTENT ALARMS & REMINDERS",
                icon = Icons.Default.Alarm,
                badgeText = "${scheduledReminders.count { it.isEnabled }} ACTIVE",
                badgeColor = NexorNeonGreen
            )
            Spacer(modifier = Modifier.height(8.dp))

            if (!permissionSnapshot.isExactAlarmsGranted) {
                Text(
                    text = "Exact Alarms permission is currently OFF on this OS version — alarms may fire inexactly during Doze until enabled.",
                    fontSize = 11.sp,
                    color = NexorAmber,
                    lineHeight = 15.sp
                )
                Spacer(modifier = Modifier.height(6.dp))
                OutlinedButton(
                    onClick = {
                        context.startActivity(viewModel.createPermissionSettingsIntent(NexorPermissionEngine.PERM_EXACT_ALARMS))
                    },
                    border = BorderStroke(1.dp, NexorAmber.copy(alpha = 0.7f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = NexorAmber),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("exact_alarm_settings_button")
                ) {
                    Text("Allow Exact Alarms in Settings", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(modifier = Modifier.height(8.dp))
            }

            if (alarmActionStatus != null) {
                Text(
                    text = alarmActionStatus.orEmpty(),
                    fontSize = 11.sp,
                    color = colorScheme.primary,
                    lineHeight = 15.sp
                )
                Spacer(modifier = Modifier.height(8.dp))
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        scheduleKind = "ALARM"
                        scheduleTitle = "Morning Alarm"
                        scheduleTimeText = "7:00 AM"
                        scheduleParseError = null
                        showScheduleDialog = true
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colorScheme.primary, contentColor = colorScheme.onPrimary),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("create_alarm_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("New Alarm", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = {
                        scheduleKind = "REMINDER"
                        scheduleTitle = ""
                        scheduleTimeText = "in 15 minutes"
                        scheduleParseError = null
                        showScheduleDialog = true
                    },
                    border = BorderStroke(1.dp, NexorNeonGreen.copy(alpha = 0.65f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = NexorNeonGreen),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("create_reminder_button")
                ) {
                    Icon(Icons.Default.Notifications, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("New Reminder", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { viewModel.submitTextCommand("Set alarm for 6 AM") },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("set_alarm_shortcut")
                ) {
                    Icon(Icons.Default.Alarm, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Alarm 6:00 AM", fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = { viewModel.submitTextCommand("Set timer for 5 minutes") },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("set_timer_shortcut")
                ) {
                    Icon(Icons.Default.Timer, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Timer 5 Mins", fontSize = 12.sp)
                }
            }

            if (scheduledReminders.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                scheduledReminders.take(10).forEach { item ->
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = item.title,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                CyberBadge(
                                    text = item.kind,
                                    color = if (item.kind == "ALARM") NexorNeonGreen else colorScheme.primary
                                )
                                if (item.isSnoozed) {
                                    CyberBadge(text = "SNOOZED", color = NexorAmber)
                                }
                            }
                            Text(
                                text = NaturalTimeParser.formatTimestamp(item.triggerAtMillis) +
                                    if (item.repeatDaysCsv.isNotBlank()) " • ${item.repeatDaysCsv}" else "",
                                fontSize = 11.sp,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = { viewModel.snoozeReminder(item.id, 10) },
                            modifier = Modifier.size(48.dp).testTag("snooze_reminder_${item.id}")
                        ) {
                            Icon(Icons.Default.Snooze, contentDescription = "Snooze 10 minutes", tint = NexorAmber)
                        }
                        Switch(
                            checked = item.isEnabled,
                            onCheckedChange = { checked -> viewModel.toggleReminder(item, checked) },
                            modifier = Modifier.testTag("toggle_reminder_${item.id}")
                        )
                        IconButton(
                            onClick = { viewModel.deleteReminder(item) },
                            modifier = Modifier.size(48.dp).testTag("delete_reminder_${item.id}")
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete reminder", tint = NexorCrimson)
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))
        }
    }
}

@Composable
private fun AppLaunchButton(
    title: String,
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    OutlinedButton(
        onClick = onClick,
        border = BorderStroke(1.dp, colorScheme.outline),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = colorScheme.surface,
            contentColor = colorScheme.onSurface
        ),
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
            .heightIn(min = 50.dp)
            .testTag("launch_app_${title.lowercase()}")
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = title,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
