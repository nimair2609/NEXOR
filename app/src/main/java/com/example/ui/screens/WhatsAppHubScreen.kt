package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Summarize
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.engine.control.WhatsAppReplyTone
import com.example.security.NexorPermissionEngine
import com.example.security.PermissionState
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WhatsAppHubScreen(
    viewModel: NexorViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val whatsAppNotifications by viewModel.whatsAppNotifications.collectAsState()
    val groupedThreads by viewModel.groupedWhatsAppThreads.collectAsState()
    val settings by viewModel.settings.collectAsState()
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
    var testMessage by remember { mutableStateOf("On my way! Give me a few mins") }
    var selectedTone by remember(settings.preferredWhatsappReplyTone) {
        mutableStateOf(WhatsAppReplyTone.fromString(settings.preferredWhatsappReplyTone))
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.analyzeSelectedWhatsAppPhoto(
                uriString = uri.toString(),
                senderName = testRecipient
            )
        }
    }

    val tfColors = cyberOutlinedTextFieldColors()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
                .imePadding()
                .navigationBarsPadding()
                .padding(16.dp)
                .testTag("whatsapp_hub_lazy_list"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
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
                            text = "WHATSAPP INTELLIGENCE",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onBackground,
                            letterSpacing = 1.sp
                        )
                        Text(
                            text = "Sender grouping, natural drafts & explicit confirmation",
                            fontSize = 12.sp,
                            color = colorScheme.onSurfaceVariant,
                            lineHeight = 16.sp
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                CyberHorizontalDivider()
            }

            val notifAudit = permissionSnapshot.itemFor(NexorPermissionEngine.PERM_NOTIFICATION_LISTENER)
            val notifState = notifAudit?.state ?: diagnostics.notificationListenerPermissionState
            if (!diagnostics.hasNotificationListenerAccess || !diagnostics.isNotificationListenerBound) {
                item {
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
                }
            }

            item {
                val approvedPkgs = settings.approvedNotificationPackages
                val supportedApps = listOf(
                    "com.whatsapp" to "WhatsApp",
                    "com.whatsapp.w4b" to "WA Business",
                    "com.google.android.apps.messaging" to "Messages",
                    "org.telegram.messenger" to "Telegram",
                    "com.Slack" to "Slack",
                    "com.google.android.gm" to "Gmail"
                )
                CyberCommandCard(modifier = Modifier.testTag("notification_assistant_settings_card")) {
                    CyberSectionHeader(
                        title = "REAL-TIME NOTIFICATION ASSISTANT",
                        icon = Icons.Default.Security,
                        badgeText = if (settings.realTimeNotificationVoiceAnnounce) "VOICE ACTIVE" else "SILENT",
                        badgeColor = if (settings.realTimeNotificationVoiceAnnounce) NexorNeonGreen else NexorAmber
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    NotificationSettingToggleRow(
                        label = "Announce incoming messages aloud",
                        checked = settings.realTimeNotificationVoiceAnnounce,
                        testTag = "switch_realtime_notif_voice",
                        onCheckedChange = { viewModel.updateNotificationAssistantSettings(realTimeVoiceAnnounce = it) }
                    )
                    NotificationSettingToggleRow(
                        label = "Allow announcements on lock screen",
                        checked = settings.readNotificationsOnLockscreen,
                        testTag = "switch_notif_lockscreen",
                        onCheckedChange = { viewModel.updateNotificationAssistantSettings(readOnLockscreen = it) }
                    )
                    NotificationSettingToggleRow(
                        label = "Respect Do Not Disturb (DND)",
                        checked = settings.respectDndForNotifications,
                        testTag = "switch_notif_respect_dnd",
                        onCheckedChange = { viewModel.updateNotificationAssistantSettings(respectDnd = it) }
                    )
                    NotificationSettingToggleRow(
                        label = "Confirm before sending sensitive replies",
                        checked = settings.confirmSensitiveReplies,
                        testTag = "switch_confirm_sensitive_replies",
                        onCheckedChange = { viewModel.updateNotificationAssistantSettings(confirmSensitiveReplies = it) }
                    )
                    NotificationSettingToggleRow(
                        label = "Filter OTP & banking alerts from voice/log",
                        checked = settings.filterOtpNotifications,
                        testTag = "switch_filter_otp_alerts",
                        onCheckedChange = { viewModel.updateFilterOtp(it) }
                    )

                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Approved Notification Apps",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        supportedApps.forEach { (pkg, label) ->
                            val selected = approvedPkgs.contains(pkg)
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    val next = approvedPkgs.toMutableSet()
                                    if (selected && next.size > 1) {
                                        next.remove(pkg)
                                    } else {
                                        next.add(pkg)
                                    }
                                    viewModel.updateNotificationAssistantSettings(
                                        approvedPackagesCsv = next.joinToString(",")
                                    )
                                },
                                label = { Text(label, fontSize = 11.sp) },
                                modifier = Modifier.testTag("approved_app_chip_${label.lowercase().replace(" ", "_")}")
                            )
                        }
                    }
                }
            }

            item {
                CyberCommandCard {
                    CyberSectionHeader(
                        title = "REPLY ASSISTANT & COMPOSER",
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
                        label = { Text("Reply Idea or Message", fontSize = 12.sp) },
                        colors = tfColors,
                        modifier = Modifier.fillMaxWidth().testTag("whatsapp_message_input")
                    )

                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Reply Personality Tone",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(
                            listOf(
                                WhatsAppReplyTone.FRIENDLY,
                                WhatsAppReplyTone.CASUAL,
                                WhatsAppReplyTone.HINGLISH,
                                WhatsAppReplyTone.PROFESSIONAL,
                                WhatsAppReplyTone.FUNNY,
                                WhatsAppReplyTone.CARING,
                                WhatsAppReplyTone.HINDI
                            )
                        ) { tone ->
                            val isSel = selectedTone == tone
                            Surface(
                                color = if (isSel) colorScheme.primary.copy(alpha = 0.2f) else colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, if (isSel) colorScheme.primary else colorScheme.outline.copy(alpha = 0.5f)),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable {
                                        selectedTone = tone
                                        viewModel.updatePreferredWhatsappReplyTone(tone.name)
                                    }
                                    .testTag("whatsapp_tone_${tone.name}")
                            ) {
                                Text(
                                    text = tone.label,
                                    fontSize = 11.sp,
                                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isSel) colorScheme.primary else colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Button(
                        onClick = {
                            viewModel.draftWhatsAppReply(
                                senderName = testRecipient,
                                userIntent = testMessage,
                                tone = selectedTone,
                                showDraftOnly = false
                            )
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
                        Text("Draft ${selectedTone.label} Reply & Confirm", fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                viewModel.draftWhatsAppReply(
                                    senderName = testRecipient,
                                    userIntent = testMessage,
                                    tone = selectedTone,
                                    showDraftOnly = true
                                )
                            },
                            border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.6f)),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("show_draft_only_button")
                        ) {
                            Text("Show Draft Only", fontSize = 12.sp, maxLines = 1)
                        }

                        OutlinedButton(
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            border = BorderStroke(1.dp, NexorEmerald.copy(alpha = 0.65f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = NexorNeonGreen),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("whatsapp_pick_photo_button")
                        ) {
                            Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Inspect Photo", fontSize = 12.sp, maxLines = 1)
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { viewModel.submitTextCommand("Any new WhatsApp messages?") },
                        border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.65f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = colorScheme.primary),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("read_notifications_aloud_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Read Unread", fontSize = 12.sp, fontWeight = FontWeight.Bold, softWrap = false)
                    }

                    OutlinedButton(
                        onClick = { viewModel.submitTextCommand("Summarize my WhatsApp notifications") },
                        border = BorderStroke(1.dp, NexorEmerald.copy(alpha = 0.65f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = NexorNeonGreen),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("summarize_whatsapp_button")
                    ) {
                        Icon(Icons.Default.Summarize, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Summarize All", fontSize = 12.sp, fontWeight = FontWeight.Bold, softWrap = false)
                    }
                }
            }

            if (groupedThreads.isNotEmpty()) {
                item {
                    CyberSectionHeader(
                        title = "GROUPED BY SENDER",
                        icon = Icons.AutoMirrored.Filled.Chat,
                        badgeText = "${groupedThreads.size} CHATS"
                    )
                }

                items(groupedThreads, key = { it.sender }) { group ->
                    CyberCommandCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = group.sender,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.primary,
                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                CyberBadge(text = "${group.messageCount} NEW", color = NexorNeonGreen)
                                if (group.hasMedia && group.mediaType != null) {
                                    CyberBadge(text = group.mediaType, color = NexorAmber)
                                }
                                if (group.canInlineReply) {
                                    CyberBadge(text = "INLINE", color = colorScheme.primary)
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        group.unreadMessages.takeLast(3).forEach { msg ->
                            Text(
                                text = "• $msg",
                                fontSize = 13.sp,
                                color = colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(
                                onClick = { viewModel.submitTextCommand("Read ${group.sender}'s messages") },
                                modifier = Modifier.heightIn(min = 40.dp)
                            ) {
                                Text("Read Aloud", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            TextButton(
                                onClick = {
                                    testRecipient = group.sender
                                    viewModel.draftWhatsAppReply(
                                        senderName = group.sender,
                                        userIntent = testMessage,
                                        tone = selectedTone
                                    )
                                },
                                modifier = Modifier.heightIn(min = 40.dp)
                            ) {
                                Text("Draft Reply", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = NexorNeonGreen)
                            }
                        }
                    }
                }
            }

            item {
                CyberSectionHeader(
                    title = "NOTIFICATION LOG",
                    icon = Icons.Default.Notifications,
                    badgeText = "${whatsAppNotifications.size}"
                )
            }

            if (whatsAppNotifications.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(Icons.Default.Notifications, contentDescription = null, tint = colorScheme.onSurfaceVariant, modifier = Modifier.size(30.dp))
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("No WhatsApp notifications received yet.", fontSize = 13.sp, color = colorScheme.onSurfaceVariant)
                    }
                }
            } else {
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

            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.Info, contentDescription = null, tint = colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Uses only Android NotificationListener, RemoteInput, PickVisualMedia & standard intents. Zero encryption bypass.",
                        fontSize = 11.sp,
                        color = colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun NotificationSettingToggleRow(
    label: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f).padding(end = 8.dp)
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

