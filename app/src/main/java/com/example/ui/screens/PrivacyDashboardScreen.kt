package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.CyberBadge
import com.example.ui.components.CyberCommandCard
import com.example.ui.components.CyberSectionHeader
import com.example.ui.theme.NexorAmber
import com.example.ui.theme.NexorCrimson
import com.example.ui.theme.NexorNeonGreen
import com.example.ui.viewmodel.NexorViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun PrivacyDashboardScreen(
    viewModel: NexorViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val settings by viewModel.settings.collectAsState()
    val diagnostics by viewModel.diagnostics.collectAsState()
    val messages by viewModel.recentMessages.collectAsState()
    val memories by viewModel.personalMemories.collectAsState()
    val notes by viewModel.allNotes.collectAsState()
    val notifications by viewModel.whatsAppNotifications.collectAsState()
    val auditLogs by viewModel.privacyAuditLogs.collectAsState()

    var showFullWipeDialog by remember { mutableStateOf(false) }

    val colorScheme = MaterialTheme.colorScheme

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
            // Header with Back Button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("privacy_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = colorScheme.primary
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.Default.Shield,
                    contentDescription = null,
                    tint = NexorNeonGreen,
                    modifier = Modifier.size(26.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "PRIVACY & SECURITY DASHBOARD",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onBackground,
                        letterSpacing = 0.8.sp
                    )
                    Text(
                        text = "Encryption, permission transparency & data control",
                        fontSize = 12.sp,
                        color = colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 1. Encryption & Storage Posture Card
            CyberCommandCard(
                isHighlighted = true,
                accentColor = NexorNeonGreen,
                modifier = Modifier.testTag("privacy_encryption_card")
            ) {
                CyberSectionHeader(
                    title = "ON-DEVICE ENCRYPTION POSTURE",
                    icon = Icons.Default.Lock,
                    badgeText = "AES-256-GCM"
                )

                Spacer(modifier = Modifier.height(10.dp))

                PrivacyStatusRow(
                    label = "Master Encryption",
                    value = if (viewModel.isHardwareKeystoreAvailable) "Android Keystore AES-256-GCM" else "AES-256-GCM (Fallback)",
                    highlight = NexorNeonGreen
                )
                PrivacyStatusRow(
                    label = "API Keys & Credentials",
                    value = "Encrypted in DataStore",
                    highlight = colorScheme.primary
                )
                PrivacyStatusRow(
                    label = "Database Security",
                    value = "Room v4 Encrypted + allowBackup=false",
                    highlight = colorScheme.primary
                )
                PrivacyStatusRow(
                    label = "OTP & Banking Shield",
                    value = if (settings.filterOtpNotifications) "Active (Never stored/spoken)" else "Disabled",
                    highlight = if (settings.filterOtpNotifications) NexorNeonGreen else NexorAmber
                )
                PrivacyStatusRow(
                    label = "Live Web Search",
                    value = "Keyless HTTPS only",
                    highlight = NexorNeonGreen
                )
                PrivacyStatusRow(
                    label = "Firebase AI & App Check",
                    value = "${viewModel.appCheckProviderMode} • Zero key in APK",
                    highlight = if (viewModel.appCheckConfigured) NexorNeonGreen else NexorAmber
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 2. Permissions Transparency Card
            CyberCommandCard(modifier = Modifier.testTag("privacy_permissions_card")) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    ) {
                        Icon(Icons.Default.Security, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "PERMISSION TRANSPARENCY",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.primary,
                            letterSpacing = 0.8.sp
                        )
                    }
                    TextButton(onClick = {
                        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = Uri.fromParts("package", context.packageName, null)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(intent)
                    }) {
                        Text("App Settings", fontSize = 12.sp, softWrap = false)
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                PermissionExplainRow(
                    name = "Microphone (RECORD_AUDIO)",
                    purpose = "Voice commands, 'Hey NR' wake phrase & local voice enrollment.",
                    granted = diagnostics.hasMicPermission
                )
                PermissionExplainRow(
                    name = "Contacts (READ_CONTACTS)",
                    purpose = "Resolves names locally when you ask to call or message a contact.",
                    granted = diagnostics.hasContactsPermission
                )
                PermissionExplainRow(
                    name = "Phone (CALL_PHONE)",
                    purpose = "Prepares dialer/call actions strictly after explicit confirmation.",
                    granted = diagnostics.hasCallPermission
                )
                PermissionExplainRow(
                    name = "Camera (CAMERA)",
                    purpose = "Controls flashlight hardware on supported devices.",
                    granted = diagnostics.hasCameraPermission
                )
                PermissionExplainRow(
                    name = "Notification Listener",
                    purpose = "Reads recent messages aloud when requested; OTPs are filtered out.",
                    granted = diagnostics.hasNotificationListenerAccess
                )
                PermissionExplainRow(
                    name = "Accessibility Navigation",
                    purpose = "Optional Home / Back / Recents gesture navigation on your command.",
                    granted = diagnostics.hasAccessibilityEnabled
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 3. Stored Local Data Summary & JSON Export
            CyberCommandCard {
                Text(
                    text = "DATA FOOTPRINT & EXPORT",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.primary,
                    letterSpacing = 1.sp
                )
                Spacer(modifier = Modifier.height(8.dp))
                PrivacyStatusRow("Chat Messages", "${messages.size} stored locally")
                PrivacyStatusRow("Personal Memories", "${memories.size} encrypted items")
                PrivacyStatusRow("Notes & Tasks", "${notes.size} encrypted items")
                PrivacyStatusRow("Cached Notifications", "${notifications.size} recent alerts")

                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            viewModel.exportBackupJson { json ->
                                clipboardManager.setText(AnnotatedString(json))
                                viewModel.logPrivacyExport("User copied encrypted-unlocked JSON export (${memories.size} memories, ${notes.size} notes).")
                                Toast.makeText(context, "Privacy JSON export copied", Toast.LENGTH_SHORT).show()
                            }
                        },
                        border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.65f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = colorScheme.primary),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("privacy_copy_export_button")
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Copy JSON", fontSize = 12.sp, softWrap = false)
                    }

                    Button(
                        onClick = {
                            viewModel.exportBackupJson { json ->
                                viewModel.logPrivacyExport("User shared JSON data export.")
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "application/json"
                                    putExtra(Intent.EXTRA_SUBJECT, "NEXOR Data Export")
                                    putExtra(Intent.EXTRA_TEXT, json)
                                }
                                context.startActivity(Intent.createChooser(shareIntent, "Export NEXOR Data"))
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = colorScheme.primary, contentColor = colorScheme.onPrimary),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("privacy_share_export_button")
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Share Export", fontSize = 12.sp, fontWeight = FontWeight.Bold, softWrap = false)
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 4. Granular & Full Deletion Controls
            CyberCommandCard(accentColor = NexorCrimson) {
                Text(
                    text = "GRANULAR DATA CONTROLS",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = NexorCrimson,
                    letterSpacing = 1.sp
                )
                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            viewModel.clearConversationHistory()
                            Toast.makeText(context, "Chat history cleared", Toast.LENGTH_SHORT).show()
                        },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = NexorCrimson),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("privacy_clear_chat_button")
                    ) {
                        Text("Clear Chat", fontSize = 12.sp)
                    }

                    OutlinedButton(
                        onClick = {
                            viewModel.clearAllNotifications()
                            Toast.makeText(context, "Notifications cleared", Toast.LENGTH_SHORT).show()
                        },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = NexorCrimson),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("privacy_clear_notifications_button")
                    ) {
                        Icon(Icons.Default.NotificationsOff, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Clear Alerts", fontSize = 12.sp)
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            viewModel.clearAllMemories()
                            Toast.makeText(context, "Personal memories cleared", Toast.LENGTH_SHORT).show()
                        },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = NexorCrimson),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("privacy_clear_memories_button")
                    ) {
                        Text("Clear Memories", fontSize = 12.sp)
                    }

                    OutlinedButton(
                        onClick = {
                            viewModel.clearAllCredentials()
                            Toast.makeText(context, "Saved API keys & PIN cleared", Toast.LENGTH_SHORT).show()
                        },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = NexorCrimson),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("privacy_clear_keys_button")
                    ) {
                        Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Clear Keys", fontSize = 12.sp)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Button(
                    onClick = { showFullWipeDialog = true },
                    colors = ButtonDefaults.buttonColors(containerColor = NexorCrimson, contentColor = colorScheme.onError),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("privacy_wipe_all_button")
                ) {
                    Icon(Icons.Default.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Delete All Local Data", fontWeight = FontWeight.Bold)
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 5. Recent Privacy Audit Log
            CyberCommandCard {
                Text(
                    text = "RECENT PRIVACY AUDIT LOG",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.primary,
                    letterSpacing = 1.sp
                )
                Spacer(modifier = Modifier.height(8.dp))
                if (auditLogs.isEmpty()) {
                    Text(
                        text = "No privacy audit events recorded yet.",
                        fontSize = 12.sp,
                        color = colorScheme.onSurfaceVariant
                    )
                } else {
                    auditLogs.take(6).forEach { log ->
                        val dateStr = remember(log.timestamp) {
                            SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()).format(Date(log.timestamp))
                        }
                        Surface(
                            color = colorScheme.surface,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, colorScheme.outline.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp)
                        ) {
                            Column(modifier = Modifier.padding(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = log.eventType,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = colorScheme.primary
                                    )
                                    Text(
                                        text = dateStr,
                                        fontSize = 10.sp,
                                        color = colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = log.details,
                                    fontSize = 11.sp,
                                    color = colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    if (showFullWipeDialog) {
        AlertDialog(
            onDismissRequest = { showFullWipeDialog = false },
            containerColor = colorScheme.surface,
            icon = { Icon(Icons.Default.Warning, contentDescription = null, tint = NexorCrimson) },
            title = {
                Text(
                    text = "Delete All Local Data?",
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface
                )
            },
            text = {
                Text(
                    text = "This permanently removes your local chat history, encrypted memories, notes, tasks, cached notifications, voice biometric profile, and saved API keys from this device.",
                    fontSize = 13.sp,
                    color = colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.wipeAllLocalData()
                        showFullWipeDialog = false
                        Toast.makeText(context, "All local NEXOR data erased", Toast.LENGTH_LONG).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NexorCrimson)
                ) {
                    Text("Erase Everything", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showFullWipeDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun PrivacyStatusRow(
    label: String,
    value: String,
    highlight: androidx.compose.ui.graphics.Color? = null
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            color = colorScheme.onSurfaceVariant,
            modifier = Modifier
                .weight(0.42f)
                .padding(end = 8.dp)
        )
        Text(
            text = value,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = highlight ?: colorScheme.onSurface,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(0.58f)
        )
    }
}

@Composable
private fun PermissionExplainRow(
    name: String,
    purpose: String,
    granted: Boolean
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .padding(top = 2.dp)
                .size(22.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (granted) Icons.Default.CheckCircle else Icons.Default.Warning,
                contentDescription = if (granted) "Granted" else "Not granted",
                tint = if (granted) NexorNeonGreen else NexorAmber,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = name,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.onSurface,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp)
                )
                CyberBadge(
                    text = if (granted) "GRANTED" else "OPTIONAL",
                    color = if (granted) NexorNeonGreen else NexorAmber
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = purpose,
                fontSize = 11.sp,
                color = colorScheme.onSurfaceVariant,
                lineHeight = 15.sp
            )
        }
    }
}
