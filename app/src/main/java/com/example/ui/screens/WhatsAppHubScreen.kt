package com.example.ui.screens

import android.content.Intent
import android.provider.Settings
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.security.NexorPermissionEngine
import com.example.security.PermissionState
import com.example.ui.components.CyberBadge
import com.example.ui.components.CyberCommandCard
import com.example.ui.components.CyberHorizontalDivider
import com.example.ui.components.CyberSectionHeader
import com.example.ui.components.cyberOutlinedTextFieldColors
import com.example.ui.theme.NexorAmber
import com.example.ui.theme.NexorCrimson
import com.example.ui.theme.NexorNeonGreen
import com.example.ui.viewmodel.NexorViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun WhatsAppHubScreen(
    viewModel: NexorViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val whatsAppNotifications by viewModel.whatsAppNotifications.collectAsState()
    val diagnostics by viewModel.diagnostics.collectAsState()
    val permissionSnapshot by viewModel.permissionSnapshot.collectAsState()
    val colorScheme = MaterialTheme.colorScheme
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

    var testRecipient by remember { mutableStateOf("JCS Group") }
    var testMessage by remember { mutableStateOf("Today I am busy, I will be late.") }

    val tfColors = cyberOutlinedTextFieldColors()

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
                .imePadding()
                .navigationBarsPadding()
                .padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Chat,
                    contentDescription = null,
                    tint = NexorNeonGreen,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "WHATSAPP & NOTIFICATIONS",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onBackground,
                        letterSpacing = 1.sp
                    )
                    Text(
                        text = "Permission-based reading & confirmed composition",
                        fontSize = 12.sp,
                        color = colorScheme.onSurfaceVariant,
                        lineHeight = 16.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            CyberHorizontalDivider()
            Spacer(modifier = Modifier.height(12.dp))

            val notifAudit = permissionSnapshot.itemFor(NexorPermissionEngine.PERM_NOTIFICATION_LISTENER)
            val notifState = notifAudit?.state ?: diagnostics.notificationListenerPermissionState
            if (!diagnostics.hasNotificationListenerAccess || !diagnostics.isNotificationListenerBound) {
                val badgeColor = when (notifState) {
                    PermissionState.GRANTED -> NexorNeonGreen
                    PermissionState.NOT_GRANTED -> NexorAmber
                    PermissionState.RESTRICTED_OR_UNAVAILABLE -> NexorCrimson
                }
                CyberCommandCard(isHighlighted = true, accentColor = badgeColor) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (diagnostics.hasNotificationListenerAccess) {
                                "Notification Listener Rebinding"
                            } else {
                                "Notification Access Required"
                            },
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.primary,
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        )
                        CyberBadge(text = notifState.name, color = badgeColor)
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = notifAudit?.restrictedReason
                            ?: notifAudit?.diagnosticDetail
                            ?: "To allow NEXOR to read WhatsApp and other notifications aloud when you ask, grant Notification Listener permission.",
                        fontSize = 12.sp,
                        color = colorScheme.onSurfaceVariant,
                        lineHeight = 16.sp
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = {
                            context.startActivity(viewModel.createNotificationListenerSettingsIntent())
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = colorScheme.primary, contentColor = colorScheme.onPrimary),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("enable_notification_access_button")
                    ) {
                        Text("Open Notification Settings", fontWeight = FontWeight.Bold)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { viewModel.verifyPermissionsNow("WhatsApp Hub") },
                            border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.6f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = colorScheme.primary),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("whatsapp_verify_access_button")
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Verify Again", fontSize = 12.sp, softWrap = false)
                        }
                        if (notifAudit?.supportsRestrictedSettingsUnlock == true) {
                            OutlinedButton(
                                onClick = { context.startActivity(viewModel.createAppInfoSettingsIntent()) },
                                border = BorderStroke(1.dp, NexorAmber.copy(alpha = 0.65f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = NexorAmber),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("whatsapp_app_info_button")
                            ) {
                                Text("App Info (⋮)", fontSize = 12.sp, softWrap = false)
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            CyberCommandCard {
                CyberSectionHeader(
                    title = "MESSAGE COMPOSER",
                    icon = Icons.AutoMirrored.Filled.Send,
                    badgeText = "CONFIRM GATED"
                )
                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = testRecipient,
                    onValueChange = { testRecipient = it },
                    label = { Text("Contact or Group", fontSize = 12.sp) },
                    singleLine = true,
                    colors = tfColors,
                    modifier = Modifier.fillMaxWidth().testTag("whatsapp_recipient_input")
                )

                Spacer(modifier = Modifier.height(8.dp))

                OutlinedTextField(
                    value = testMessage,
                    onValueChange = { testMessage = it },
                    label = { Text("Message Body", fontSize = 12.sp) },
                    colors = tfColors,
                    modifier = Modifier.fillMaxWidth().testTag("whatsapp_message_input")
                )

                Spacer(modifier = Modifier.height(12.dp))

                Button(
                    onClick = {
                        val command = "Send message to $testRecipient saying $testMessage"
                        viewModel.submitTextCommand(command)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colorScheme.primary,
                        contentColor = colorScheme.onPrimary
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("test_compose_whatsapp_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Prepare Message & Ask Confirmation", fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            CyberSectionHeader(
                title = "CACHED NOTIFICATIONS",
                icon = Icons.Default.Notifications,
                badgeText = "${whatsAppNotifications.size}"
            )
            Spacer(modifier = Modifier.height(8.dp))

            OutlinedButton(
                onClick = { viewModel.submitTextCommand("Check my WhatsApp notifications") },
                border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.65f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = colorScheme.primary),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("read_notifications_aloud_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Read Notifications Aloud", fontSize = 12.sp, fontWeight = FontWeight.Bold, softWrap = false)
            }

            Spacer(modifier = Modifier.height(8.dp))

            if (whatsAppNotifications.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(Icons.Default.Notifications, contentDescription = null, tint = colorScheme.onSurfaceVariant, modifier = Modifier.size(30.dp))
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("No WhatsApp notifications received yet.", fontSize = 13.sp, color = colorScheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(whatsAppNotifications) { notif ->
                        CyberCommandCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = notif.senderOrTitle,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colorScheme.primary,
                                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                                )
                                val timeStr = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(notif.postTime))
                                Text(
                                    text = timeStr,
                                    fontSize = 11.sp,
                                    color = colorScheme.onSurfaceVariant,
                                    softWrap = false
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = notif.messageContent,
                                fontSize = 13.sp,
                                color = colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 4.dp)
            ) {
                Icon(Icons.Default.Info, contentDescription = null, tint = colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Reports only notifications exposed by Android. Zero undocumented private APIs.",
                    fontSize = 11.sp,
                    color = colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
