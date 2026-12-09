package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.FlashlightOff
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.ViewCarousel
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.ui.theme.NexorAmber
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
    var pendingFlashCommand by remember { mutableStateOf<String?>(null) }
    var showCameraRationale by remember { mutableStateOf(false) }
    var showCalendarRationale by remember { mutableStateOf(false) }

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
            // Header
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colorScheme.primary.copy(alpha = 0.14f))
                        .border(1.dp, colorScheme.primary.copy(alpha = 0.45f), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.PhoneAndroid,
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                }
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

            Spacer(modifier = Modifier.height(16.dp))

            // Live Telemetry Cards (Battery & Network)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
                    border = BorderStroke(1.dp, colorScheme.outline.copy(alpha = 0.65f)),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Icon(Icons.Default.BatteryChargingFull, contentDescription = null, tint = NexorNeonGreen)
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("Battery Status", fontSize = 12.sp, color = colorScheme.onSurfaceVariant)
                        Spacer(modifier = Modifier.height(6.dp))
                        Button(
                            onClick = { viewModel.submitTextCommand("How much battery is left?") },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = NexorNeonGreen.copy(alpha = 0.16f),
                                contentColor = NexorNeonGreen
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("check_battery_button")
                        ) {
                            Text("Query Battery", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                        }
                    }
                }

                Card(
                    colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
                    border = BorderStroke(1.dp, colorScheme.outline.copy(alpha = 0.65f)),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Icon(Icons.Default.Wifi, contentDescription = null, tint = colorScheme.primary)
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("Network Status", fontSize = 12.sp, color = colorScheme.onSurfaceVariant)
                        Spacer(modifier = Modifier.height(6.dp))
                        Button(
                            onClick = { viewModel.submitTextCommand("Check internet connection") },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colorScheme.primary.copy(alpha = 0.16f),
                                contentColor = colorScheme.primary
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("check_network_button")
                        ) {
                            Text("Query Network", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }

        Spacer(modifier = Modifier.height(16.dp))

        // Hardware Flashlight & Notifications
        Text(
            text = "FLASHLIGHT & NOTIFICATIONS",
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = colorScheme.onSurfaceVariant,
            letterSpacing = 1.sp
        )
        Spacer(modifier = Modifier.height(8.dp))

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

        // Application Launchers
        Text(
            text = "APPLICATION LAUNCHERS",
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = colorScheme.onSurfaceVariant,
            letterSpacing = 1.sp
        )
        Spacer(modifier = Modifier.height(8.dp))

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

        // Settings & Accessibility Navigation
        Text(
            text = "SYSTEM NAVIGATION & SETTINGS",
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = colorScheme.onSurfaceVariant,
            letterSpacing = 1.sp
        )
        Spacer(modifier = Modifier.height(8.dp))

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

        // Volume & Media Controls
        Text(
            text = "AUDIO & HARDWARE VOLUME",
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = colorScheme.onSurfaceVariant,
            letterSpacing = 1.sp
        )
        Spacer(modifier = Modifier.height(8.dp))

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

        // Alarms & Timers
        Text(
            text = "ALARMS & TIMERS",
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = colorScheme.onSurfaceVariant,
            letterSpacing = 1.sp
        )
        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = { viewModel.submitTextCommand("Set alarm for 6 AM") },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f).testTag("set_alarm_shortcut")
            ) {
                Icon(Icons.Default.Alarm, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Alarm 6:00 AM")
            }
            OutlinedButton(
                onClick = { viewModel.submitTextCommand("Set timer for 5 minutes") },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f).testTag("set_timer_shortcut")
            ) {
                Icon(Icons.Default.Timer, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Timer 5 Mins")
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
    Card(
        colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
        border = BorderStroke(1.dp, colorScheme.outline.copy(alpha = 0.65f)),
        shape = RoundedCornerShape(12.dp),
        onClick = onClick,
        modifier = modifier
            .heightIn(min = 50.dp)
            .testTag("launch_app_${title.lowercase()}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(10.dp))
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
}
