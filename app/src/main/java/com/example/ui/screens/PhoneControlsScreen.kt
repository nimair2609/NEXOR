package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.NexorCyan
import com.example.ui.theme.NexorCyanGlow
import com.example.ui.theme.NexorElectricBlue
import com.example.ui.theme.NexorNeonGreen
import com.example.ui.theme.NexorObsidian
import com.example.ui.theme.NexorSurfaceCard
import com.example.ui.theme.NexorSurfaceCardBorder
import com.example.ui.theme.NexorTextMuted
import com.example.ui.theme.NexorTextPrimary
import com.example.ui.theme.NexorTextSecondary
import com.example.ui.theme.NexorViolet
import com.example.ui.viewmodel.NexorViewModel

@Composable
fun PhoneControlsScreen(
    viewModel: NexorViewModel,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(NexorObsidian)
            .padding(16.dp)
            .verticalScroll(rememberScrollState())
    ) {
        // Header
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Default.PhoneAndroid,
                contentDescription = null,
                tint = NexorCyan,
                modifier = Modifier.size(28.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(
                    text = "DEVICE CONTROL CENTER",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = NexorTextPrimary,
                    letterSpacing = 1.sp
                )
                Text(
                    text = "Native Android integrations & app actions",
                    fontSize = 12.sp,
                    color = NexorTextMuted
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
                colors = CardDefaults.cardColors(containerColor = NexorSurfaceCard),
                border = androidx.compose.foundation.BorderStroke(1.dp, NexorSurfaceCardBorder),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Icon(Icons.Default.BatteryChargingFull, contentDescription = null, tint = NexorNeonGreen)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Battery Status", fontSize = 12.sp, color = NexorTextSecondary)
                    Spacer(modifier = Modifier.height(4.dp))
                    Button(
                        onClick = { viewModel.submitTextCommand("How much battery is left?") },
                        colors = ButtonDefaults.buttonColors(containerColor = NexorNeonGreen.copy(alpha = 0.2f), contentColor = NexorNeonGreen),
                        modifier = Modifier.fillMaxWidth().testTag("check_battery_button")
                    ) {
                        Text("Query Battery", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = NexorSurfaceCard),
                border = androidx.compose.foundation.BorderStroke(1.dp, NexorSurfaceCardBorder),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Icon(Icons.Default.Wifi, contentDescription = null, tint = NexorCyan)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Network Status", fontSize = 12.sp, color = NexorTextSecondary)
                    Spacer(modifier = Modifier.height(4.dp))
                    Button(
                        onClick = { viewModel.submitTextCommand("Check internet connection") },
                        colors = ButtonDefaults.buttonColors(containerColor = NexorCyan.copy(alpha = 0.2f), contentColor = NexorCyan),
                        modifier = Modifier.fillMaxWidth().testTag("check_network_button")
                    ) {
                        Text("Query Network", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Application Launchers
        Text(
            text = "APPLICATION LAUNCHERS",
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = NexorTextSecondary,
            letterSpacing = 1.sp
        )
        Spacer(modifier = Modifier.height(8.dp))

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppLaunchButton("WhatsApp", Icons.AutoMirrored.Filled.Chat, NexorNeonGreen, Modifier.weight(1f)) {
                viewModel.submitTextCommand("Open WhatsApp")
            }
            AppLaunchButton("YouTube", Icons.Default.PlayArrow, NexorElectricBlue, Modifier.weight(1f)) {
                viewModel.submitTextCommand("Open YouTube")
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppLaunchButton("Camera", Icons.Default.CameraAlt, NexorCyan, Modifier.weight(1f)) {
                viewModel.submitTextCommand("Open Camera")
            }
            AppLaunchButton("Settings", Icons.Default.Settings, NexorViolet, Modifier.weight(1f)) {
                viewModel.submitTextCommand("Open Settings")
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppLaunchButton("Contacts", Icons.Default.Contacts, NexorCyanGlow, Modifier.weight(1f)) {
                viewModel.submitTextCommand("Open Contacts")
            }
            AppLaunchButton("VYBE", Icons.Default.Apps, NexorCyan, Modifier.weight(1f)) {
                viewModel.submitTextCommand("Open VYBE")
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Volume & Media Controls
        Text(
            text = "AUDIO & HARDWARE VOLUME",
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = NexorTextSecondary,
            letterSpacing = 1.sp
        )
        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = { viewModel.submitTextCommand("Decrease volume") },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = NexorTextPrimary),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f).testTag("volume_down_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.VolumeDown, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Volume Down")
            }
            OutlinedButton(
                onClick = { viewModel.submitTextCommand("Increase volume") },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = NexorCyan),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f).testTag("volume_up_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Volume Up")
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Alarms & Timers
        Text(
            text = "ALARMS & TIMERS",
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = NexorTextSecondary,
            letterSpacing = 1.sp
        )
        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = { viewModel.submitTextCommand("Set alarm for 6 AM") },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = NexorTextPrimary),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f).testTag("set_alarm_shortcut")
            ) {
                Icon(Icons.Default.Alarm, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Alarm 6:00 AM")
            }
            OutlinedButton(
                onClick = { viewModel.submitTextCommand("Set timer for 5 minutes") },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = NexorTextPrimary),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f).testTag("set_timer_shortcut")
            ) {
                Icon(Icons.Default.Timer, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Timer 5 Mins")
            }
        }
    }
}

@Composable
private fun AppLaunchButton(
    title: String,
    icon: ImageVector,
    tint: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = NexorSurfaceCard),
        border = androidx.compose.foundation.BorderStroke(1.dp, NexorSurfaceCardBorder),
        shape = RoundedCornerShape(12.dp),
        onClick = onClick,
        modifier = modifier.testTag("launch_app_${title.lowercase()}")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(10.dp))
            Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = NexorTextPrimary)
        }
    }
}
