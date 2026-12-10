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
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.security.NexorPermissionEngine
import com.example.security.PermissionAuditItem
import com.example.security.PermissionState
import com.example.ui.components.CyberBadge
import com.example.ui.components.CyberCommandCard
import com.example.ui.components.CyberHorizontalDivider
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
    val permissionSnapshot by viewModel.permissionSnapshot.collectAsState()
    val messages by viewModel.recentMessages.collectAsState()
    val memories by viewModel.personalMemories.collectAsState()
    val notes by viewModel.allNotes.collectAsState()
    val notifications by viewModel.whatsAppNotifications.collectAsState()
    val auditLogs by viewModel.privacyAuditLogs.collectAsState()
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshDiagnostics()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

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

            Spacer(modifier = Modifier.height(10.dp))
            CyberHorizontalDivider()
            Spacer(modifier = Modifier.height(12.dp))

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

            // 2. Permissions Transparency Section (Live OS Verified 3-State Engine)
            CyberCommandCard(modifier = Modifier.testTag("privacy_permissions_card")) {
                val grantedCount = permissionSnapshot.items.count { it.state == PermissionState.GRANTED }
                val totalCount = permissionSnapshot.items.size
                CyberSectionHeader(
                    title = "PERMISSION TRANSPARENCY",
                    icon = Icons.Default.Security,
                    badgeText = "$grantedCount/$totalCount ACTIVE"
                )
                Spacer(modifier = Modifier.height(6.dp))

                val verifiedLabel = remember(permissionSnapshot.lastVerifiedAtMs) {
                    if (permissionSnapshot.lastVerifiedAtMs <= 0L) {
                        "Last verified: Pending"
                    } else {
                        val fmt = SimpleDateFormat("dd MMM, hh:mm:ss a", Locale.getDefault())
                        "Last verified: ${fmt.format(Date(permissionSnapshot.lastVerifiedAtMs))}"
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = verifiedLabel,
                        fontSize = 11.sp,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp)
                            .testTag("privacy_last_verified_text")
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(
                            onClick = {
                                viewModel.verifyPermissionsNow("Privacy Dashboard")
                                Toast.makeText(context, "Live OS permission check updated", Toast.LENGTH_SHORT).show()
                            },
                            border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.65f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = colorScheme.primary),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("verify_permissions_button")
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Verify Again", fontSize = 11.sp, softWrap = false)
                        }
                        TextButton(
                            onClick = {
                                context.startActivity(viewModel.createAppInfoSettingsIntent())
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("privacy_app_settings_button")
                        ) {
                            Text("App Info", fontSize = 11.sp, softWrap = false)
                        }
                    }
                }

                if (permissionSnapshot.hasRestrictedSettingsGuideNeeded) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .testTag("privacy_restricted_settings_notice"),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(
                            modifier = Modifier
                                .width(2.5.dp)
                                .height(46.dp)
                                .background(NexorAmber)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Android 13-16 / ColorOS Restricted Settings",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = NexorAmber
                            )
                            Text(
                                text = "For sideloaded APKs, Android blocks Notification Listener & Accessibility until you open App Info -> top-right menu (⋮) -> Allow restricted settings.",
                                fontSize = 11.sp,
                                color = colorScheme.onSurfaceVariant,
                                lineHeight = 15.sp
                            )
                            TextButton(
                                onClick = { context.startActivity(viewModel.createAppInfoSettingsIntent()) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("restricted_settings_app_info_button")
                            ) {
                                Text("Open App Info to Allow Restricted Settings", fontSize = 11.sp)
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                permissionSnapshot.items.forEach { item ->
                    PermissionAuditRow(
                        item = item,
                        onOpenSettings = {
                            if (item.id == NexorPermissionEngine.PERM_DEFAULT_DIALER &&
                                item.state == PermissionState.NOT_GRANTED
                            ) {
                                val reqIntent = viewModel.createRequestDefaultDialerIntent()
                                if (reqIntent != null) {
                                    context.startActivity(reqIntent)
                                } else {
                                    context.startActivity(viewModel.createPermissionSettingsIntent(item.id))
                                }
                            } else {
                                context.startActivity(viewModel.createPermissionSettingsIntent(item.id))
                            }
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 3. Stored Local Data Summary & JSON Export
            CyberCommandCard {
                CyberSectionHeader(
                    title = "DATA FOOTPRINT & EXPORT",
                    icon = Icons.Default.Storage
                )
                Spacer(modifier = Modifier.height(10.dp))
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
                CyberSectionHeader(
                    title = "GRANULAR DATA CONTROLS",
                    icon = Icons.Default.DeleteForever,
                    badgeText = "DANGER",
                    badgeColor = NexorCrimson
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
            CyberCommandCard(showBottomDivider = false) {
                CyberSectionHeader(
                    title = "RECENT PRIVACY AUDIT LOG",
                    icon = Icons.Default.Security
                )
                Spacer(modifier = Modifier.height(10.dp))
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
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(2.dp)
                                    .height(28.dp)
                                    .background(colorScheme.primary)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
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
private fun PermissionAuditRow(
    item: PermissionAuditItem,
    onOpenSettings: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val (statusIcon, statusColor) = when (item.state) {
        PermissionState.GRANTED -> Icons.Default.CheckCircle to NexorNeonGreen
        PermissionState.NOT_GRANTED -> Icons.Default.Warning to NexorAmber
        PermissionState.RESTRICTED_OR_UNAVAILABLE -> Icons.Default.Block to NexorCrimson
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .testTag("permission_row_${item.id}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(22.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = statusIcon,
                    contentDescription = item.state.name,
                    tint = statusColor,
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
                        text = item.title,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurface,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp)
                    )
                    CyberBadge(
                        text = item.state.name,
                        color = statusColor,
                        modifier = Modifier.testTag("permission_badge_${item.id}")
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = item.purpose,
                    fontSize = 11.sp,
                    color = colorScheme.onSurfaceVariant,
                    lineHeight = 15.sp
                )
                if (item.diagnosticDetail.isNotBlank()) {
                    Text(
                        text = item.diagnosticDetail,
                        fontSize = 10.sp,
                        color = statusColor,
                        lineHeight = 14.sp,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
                if (!item.restrictedReason.isNullOrBlank()) {
                    Text(
                        text = item.restrictedReason,
                        fontSize = 10.sp,
                        color = NexorAmber,
                        lineHeight = 14.sp,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
                if (item.state != PermissionState.GRANTED || item.isServiceBound == false) {
                    Spacer(modifier = Modifier.height(4.dp))
                    OutlinedButton(
                        onClick = onOpenSettings,
                        border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.55f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = colorScheme.primary),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("open_settings_${item.id}")
                    ) {
                        Text("Open Settings", fontSize = 11.sp, softWrap = false)
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        CyberHorizontalDivider(color = colorScheme.outline.copy(alpha = 0.35f))
    }
}
