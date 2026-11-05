package com.example.ui.screens

import android.content.Intent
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

    var testRecipient by remember { mutableStateOf("JCS Group") }
    var testMessage by remember { mutableStateOf("Today I am busy, I will be late.") }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(NexorObsidian)
            .padding(16.dp)
    ) {
        // Header
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.Chat,
                contentDescription = null,
                tint = NexorNeonGreen,
                modifier = Modifier.size(28.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(
                    text = "WHATSAPP & NOTIFICATIONS",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = NexorTextPrimary,
                    letterSpacing = 1.sp
                )
                Text(
                    text = "Permission-based reading & voice composition",
                    fontSize = 12.sp,
                    color = NexorTextMuted
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Notification Listener Permission Status
        if (!diagnostics.hasNotificationListenerAccess) {
            Card(
                colors = CardDefaults.cardColors(containerColor = NexorSurfaceCard),
                border = androidx.compose.foundation.BorderStroke(1.dp, NexorCyan),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "Notification Access Required",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = NexorCyan
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "To allow NEXOR to read WhatsApp messages aloud when you ask, grant Notification Listener permission.",
                        fontSize = 12.sp,
                        color = NexorTextSecondary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = {
                            val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(intent)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = NexorCyan, contentColor = NexorObsidian),
                        modifier = Modifier.testTag("enable_notification_access_button")
                    ) {
                        Text("Enable Notification Access", fontWeight = FontWeight.Bold)
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }

        // WhatsApp Voice Message Composer Card
        Card(
            colors = CardDefaults.cardColors(containerColor = NexorSurfaceCard),
            border = androidx.compose.foundation.BorderStroke(1.dp, NexorSurfaceCardBorder),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = "TEST VOICE MESSAGE COMPOSER",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = NexorCyanGlow,
                    letterSpacing = 1.sp
                )
                Spacer(modifier = Modifier.height(8.dp))

                OutlinedTextField(
                    value = testRecipient,
                    onValueChange = { testRecipient = it },
                    label = { Text("Contact or Group", fontSize = 12.sp) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = NexorCyan,
                        unfocusedBorderColor = NexorSurfaceCardBorder,
                        focusedTextColor = NexorTextPrimary,
                        unfocusedTextColor = NexorTextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("whatsapp_recipient_input")
                )

                Spacer(modifier = Modifier.height(8.dp))

                OutlinedTextField(
                    value = testMessage,
                    onValueChange = { testMessage = it },
                    label = { Text("Message Body", fontSize = 12.sp) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = NexorCyan,
                        unfocusedBorderColor = NexorSurfaceCardBorder,
                        focusedTextColor = NexorTextPrimary,
                        unfocusedTextColor = NexorTextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("whatsapp_message_input")
                )

                Spacer(modifier = Modifier.height(10.dp))

                Button(
                    onClick = {
                        val command = "Send message to $testRecipient saying $testMessage"
                        viewModel.submitTextCommand(command)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NexorNeonGreen, contentColor = NexorObsidian),
                    modifier = Modifier.fillMaxWidth().testTag("test_compose_whatsapp_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Prepare Message & Ask Confirmation", fontWeight = FontWeight.Bold)
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // WhatsApp Notification Feed Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "CACHED NOTIFICATIONS (${whatsAppNotifications.size})",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = NexorTextSecondary,
                letterSpacing = 1.sp
            )

            OutlinedButton(
                onClick = { viewModel.submitTextCommand("Check my WhatsApp notifications") },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = NexorCyan),
                modifier = Modifier.testTag("read_notifications_aloud_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Read Aloud", fontSize = 12.sp)
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (whatsAppNotifications.isEmpty()) {
            Surface(
                color = NexorSurfaceCard,
                shape = RoundedCornerShape(12.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, NexorSurfaceCardBorder),
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(Icons.Default.Notifications, contentDescription = null, tint = NexorTextMuted, modifier = Modifier.size(36.dp))
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("No WhatsApp notifications received yet.", fontSize = 13.sp, color = NexorTextMuted)
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(whatsAppNotifications) { notif ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = NexorSurfaceCard),
                        border = androidx.compose.foundation.BorderStroke(1.dp, NexorSurfaceCardBorder),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = notif.senderOrTitle,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = NexorCyan
                                )
                                val timeStr = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(notif.postTime))
                                Text(
                                    text = timeStr,
                                    fontSize = 11.sp,
                                    color = NexorTextMuted
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = notif.messageContent,
                                fontSize = 13.sp,
                                color = NexorTextPrimary
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Transparent Privacy Notice
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 4.dp)
        ) {
            Icon(Icons.Default.Info, contentDescription = null, tint = NexorTextMuted, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "Reports only notifications exposed by Android. Zero undocumented private APIs.",
                fontSize = 11.sp,
                color = NexorTextMuted
            )
        }
    }
}
