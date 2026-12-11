package com.example.ui.screens

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.repository.NexorSettings
import com.example.engine.task.TaskExecutionState
import com.example.ui.call.DialerActivity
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
fun TaskControlSettingsSection(
    viewModel: NexorViewModel,
    settings: NexorSettings
) {
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val taskHistory by viewModel.recentTaskHistory.collectAsState()

    CyberCommandCard(modifier = Modifier.testTag("universal_task_approval_card")) {
        CyberSectionHeader(
            title = "UNIVERSAL TASK APPROVAL & SECURITY",
            icon = Icons.Default.Shield,
            badgeText = "${viewModel.registeredCapabilitiesCount} CAPABILITIES",
            badgeColor = NexorNeonGreen
        )

        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "Boss control guardrails: NEXOR always blocks silent message sends, silent deletions, and PIN/payment UI automation.",
            fontSize = 11.sp,
            color = colorScheme.onSurfaceVariant,
            lineHeight = 16.sp
        )

        Spacer(modifier = Modifier.height(12.dp))
        ApprovalRuleSwitchRow(
            title = "Ask Before Answering Calls",
            subtitle = "Confirm before voice-answering incoming phone calls",
            checked = settings.askBeforeAnsweringCalls,
            tag = "approval_ask_answer_calls",
            onCheckedChange = { viewModel.updateAskBeforeAnsweringCalls(it) }
        )
        Spacer(modifier = Modifier.height(10.dp))
        ApprovalRuleSwitchRow(
            title = "Ask Before Making Calls",
            subtitle = "Confirm target contact and number before dialing",
            checked = settings.askBeforeMakingCalls,
            tag = "approval_ask_make_calls",
            onCheckedChange = { viewModel.updateAskBeforeMakingCalls(it) }
        )
        Spacer(modifier = Modifier.height(10.dp))
        ApprovalRuleSwitchRow(
            title = "Confirm Calendar Writes",
            subtitle = "Ask before creating or modifying calendar events",
            checked = settings.confirmCalendarWrites,
            tag = "approval_confirm_calendar",
            onCheckedChange = { viewModel.updateConfirmCalendarWrites(it) }
        )
        Spacer(modifier = Modifier.height(10.dp))
        ApprovalRuleSwitchRow(
            title = "Confirm Medium-Risk Settings",
            subtitle = "Require confirmation for brightness or preference updates",
            checked = settings.confirmMediumRiskSettings,
            tag = "approval_confirm_medium",
            onCheckedChange = { viewModel.updateConfirmMediumRiskSettings(it) }
        )
        Spacer(modifier = Modifier.height(10.dp))
        ApprovalRuleSwitchRow(
            title = "Optional Accessibility UI Actions",
            subtitle = "Allow bounded screen navigation only when Accessibility Service is enabled (blocks PIN/OTPs/payments)",
            checked = settings.allowAccessibilityUiActions,
            tag = "approval_allow_a11y",
            onCheckedChange = { viewModel.updateAllowAccessibilityUiActions(it) }
        )

        Spacer(modifier = Modifier.height(14.dp))
        Button(
            onClick = {
                context.startActivity(Intent(context, DialerActivity::class.java))
            },
            colors = ButtonDefaults.buttonColors(
                containerColor = colorScheme.primary,
                contentColor = colorScheme.onPrimary
            ),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("settings_open_nexor_phone_btn")
        ) {
            Icon(Icons.Default.PhoneInTalk, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Open NEXOR Phone & Contacts Hub", fontWeight = FontWeight.Bold)
        }

        Spacer(modifier = Modifier.height(16.dp))
        HorizontalDivider(color = colorScheme.outline.copy(alpha = 0.4f))
        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.VerifiedUser, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "RECENT TASK VERIFICATION LOG",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.primary,
                    letterSpacing = 0.6.sp
                )
            }
            if (taskHistory.isNotEmpty()) {
                OutlinedButton(
                    onClick = {
                        viewModel.clearTaskHistory()
                        Toast.makeText(context, "Task history cleared", Toast.LENGTH_SHORT).show()
                    },
                    border = BorderStroke(1.dp, NexorCrimson.copy(alpha = 0.55f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = NexorCrimson),
                    modifier = Modifier.heightIn(min = 36.dp).testTag("clear_task_history_btn")
                ) {
                    Icon(Icons.Default.Delete, contentDescription = "Clear history", modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Clear", fontSize = 11.sp)
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        if (taskHistory.isEmpty()) {
            Text(
                text = "No multi-step tasks logged yet. Try asking NEXOR: \"Search Rahul's number and call him\" or \"Turn on torch and set volume to 60%\".",
                fontSize = 11.sp,
                color = colorScheme.onSurfaceVariant,
                lineHeight = 16.sp
            )
        } else {
            val formatter = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault())
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                taskHistory.take(5).forEach { record ->
                    val statusColor = when (record.executionState) {
                        TaskExecutionState.COMPLETED.name -> NexorNeonGreen
                        TaskExecutionState.PARTIAL_SUCCESS.name, TaskExecutionState.INTERRUPTED.name -> NexorAmber
                        else -> NexorCrimson
                    }
                    Surface(
                        color = colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = record.executionState,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = statusColor
                                )
                                Text(
                                    text = "${record.stepCount} step(s) • ${formatter.format(Date(record.completedAtMs))}",
                                    fontSize = 10.sp,
                                    color = colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = record.requestSummary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = record.summaryMessage,
                                fontSize = 11.sp,
                                color = colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ApprovalRuleSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    tag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 10.dp)
        ) {
            Text(text = title, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = colorScheme.onSurface)
            Text(text = subtitle, fontSize = 11.sp, color = colorScheme.onSurfaceVariant, lineHeight = 15.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colorScheme.onPrimary,
                checkedTrackColor = colorScheme.primary
            ),
            modifier = Modifier.testTag(tag)
        )
    }
}
