package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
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
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeviceUnknown
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.NexorAmber
import com.example.ui.theme.NexorCrimson
import com.example.ui.theme.NexorCyan
import com.example.ui.theme.NexorCyanGlow
import com.example.ui.theme.NexorNeonGreen
import com.example.ui.theme.NexorObsidian
import com.example.ui.theme.NexorSurfaceCard
import com.example.ui.theme.NexorSurfaceCardBorder
import com.example.ui.theme.NexorTextMuted
import com.example.ui.theme.NexorTextPrimary
import com.example.ui.theme.NexorTextSecondary
import com.example.ui.viewmodel.NexorViewModel

@Composable
fun DeviceDiagnosticsScreen(
    viewModel: NexorViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val diagnostics by viewModel.diagnostics.collectAsState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(NexorObsidian)
            .padding(16.dp)
            .verticalScroll(rememberScrollState())
    ) {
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
                    modifier = Modifier.size(28.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "DEVICE DIAGNOSTICS",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = NexorTextPrimary,
                        letterSpacing = 1.sp
                    )
                    Text(
                        text = "OPPO CPH2639 & ColorOS Compatibility Check",
                        fontSize = 12.sp,
                        color = NexorTextMuted
                    )
                }
            }

            OutlinedButton(
                onClick = { viewModel.refreshDiagnostics() },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = NexorCyan),
                modifier = Modifier.testTag("refresh_diagnostics_button")
            ) {
                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Device Target Card
        Card(
            colors = CardDefaults.cardColors(containerColor = NexorSurfaceCard),
            border = androidx.compose.foundation.BorderStroke(1.dp, if (diagnostics.isTargetOppo) NexorNeonGreen else NexorCyan),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "HARDWARE PROFILE",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = NexorCyanGlow,
                        letterSpacing = 1.sp
                    )
                    Surface(
                        color = if (diagnostics.isTargetOppo) NexorNeonGreen.copy(alpha = 0.2f) else NexorCyan.copy(alpha = 0.2f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = if (diagnostics.isTargetOppo) "TARGET OPPO DETECTED" else "COMPATIBLE ANDROID",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (diagnostics.isTargetOppo) NexorNeonGreen else NexorCyan,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = diagnostics.deviceModel,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = NexorTextPrimary
                )
                Text(
                    text = diagnostics.androidVersion,
                    fontSize = 13.sp,
                    color = NexorTextSecondary
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Diagnostic Checks List
        Text(
            text = "SYSTEM PERMISSIONS & BACKGROUND RESTRICTIONS",
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = NexorTextSecondary,
            letterSpacing = 1.sp
        )
        Spacer(modifier = Modifier.height(8.dp))

        DiagnosticCheckItem(
            title = "Microphone Access",
            description = "Required for offline \"Hey NR\" wake-word and voice recognition.",
            isGranted = diagnostics.hasMicPermission,
            icon = Icons.Default.Mic,
            onFixClick = {
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", context.packageName, null)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            }
        )

        Spacer(modifier = Modifier.height(10.dp))

        DiagnosticCheckItem(
            title = "Notification Listener Access",
            description = "Required for reading unread WhatsApp notifications aloud.",
            isGranted = diagnostics.hasNotificationListenerAccess,
            icon = Icons.Default.Notifications,
            onFixClick = {
                val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            }
        )

        Spacer(modifier = Modifier.height(10.dp))

        DiagnosticCheckItem(
            title = "ColorOS Battery Optimization Exception",
            description = "Allows background wake-word listening on OPPO CPH2639 without system killing the service.",
            isGranted = diagnostics.isBatteryOptimizedIgnored,
            icon = Icons.Default.BatteryAlert,
            onFixClick = {
                val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            }
        )

        Spacer(modifier = Modifier.height(16.dp))

        // ColorOS Setup Instructions for OPPO CPH2639
        Card(
            colors = CardDefaults.cardColors(containerColor = NexorSurfaceCard),
            border = androidx.compose.foundation.BorderStroke(1.dp, NexorSurfaceCardBorder),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "OPPO COLOROS BACKGROUND INSTRUCTIONS",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = NexorCyan,
                    letterSpacing = 1.sp
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "To ensure \"Hey NR\" wake phrase works continuously in the background on your OPPO CPH2639:\n" +
                            "1. Go to Settings > Battery > More battery settings > App battery management > NEXOR.\n" +
                            "2. Enable \"Allow background activity\" and \"Allow auto-launch\".\n" +
                            "3. Lock NEXOR in Recent Tasks (Swipe up, tap 3 dots on NEXOR, select Lock).",
                    fontSize = 12.sp,
                    color = NexorTextSecondary,
                    lineHeight = 18.sp
                )
            }
        }
    }
}

@Composable
private fun DiagnosticCheckItem(
    title: String,
    description: String,
    isGranted: Boolean,
    icon: ImageVector,
    onFixClick: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = NexorSurfaceCard),
        border = androidx.compose.foundation.BorderStroke(1.dp, if (isGranted) NexorNeonGreen.copy(alpha = 0.4f) else NexorAmber.copy(alpha = 0.6f)),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (isGranted) NexorNeonGreen else NexorAmber,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = title,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = NexorTextPrimary
                    )
                }

                Icon(
                    imageVector = if (isGranted) Icons.Default.CheckCircle else Icons.Default.Error,
                    contentDescription = null,
                    tint = if (isGranted) NexorNeonGreen else NexorAmber,
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = description,
                fontSize = 12.sp,
                color = NexorTextSecondary
            )

            if (!isGranted) {
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = onFixClick,
                    colors = ButtonDefaults.buttonColors(containerColor = NexorAmber, contentColor = NexorObsidian),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.testTag("fix_permission_${title.take(6).lowercase()}")
                ) {
                    Text("Grant / Configure in Android Settings", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
