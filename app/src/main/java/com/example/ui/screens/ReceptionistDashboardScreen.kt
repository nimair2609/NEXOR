package com.example.ui.screens

import android.widget.Toast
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.entity.CallSummaryEntity
import com.example.engine.call.ReceptionistStage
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
fun ReceptionistDashboardScreen(
    viewModel: NexorViewModel,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsState()
    val receptionistState by viewModel.receptionistState.collectAsState()
    val bridgeStatus by viewModel.voipBridgeStatus.collectAsState()
    val callAiUiState by viewModel.callAiUiState.collectAsState()
    val summaries by viewModel.callSummaries.collectAsState()
    val sipTestStatus by viewModel.sipTestStatus.collectAsState()

    var showVoipLauncherDialog by remember { mutableStateOf(false) }
    var showConfigDialog by remember { mutableStateOf(false) }
    var editingSummary by remember { mutableStateOf<CallSummaryEntity?>(null) }
    var callerUtteranceInput by remember { mutableStateOf("") }

    if (showVoipLauncherDialog) {
        var callerNameInput by remember { mutableStateOf("Rohan Verma") }
        var callerNumberInput by remember { mutableStateOf("+91 9876543210") }
        val tfColors = cyberOutlinedTextFieldColors()

        AlertDialog(
            onDismissRequest = { showVoipLauncherDialog = false },
            containerColor = colorScheme.surface,
            title = {
                Text(
                    text = "Start VoIP AI Receptionist Call",
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.primary
                )
            },
            text = {
                Column {
                    Text(
                        text = "Initiates a self-managed Telecom VoIP call (MODE_IN_COMMUNICATION) so NEXOR announces the caller to Boss and waits for your decision before answering or engaging AI.",
                        fontSize = 12.sp,
                        color = colorScheme.onSurfaceVariant,
                        lineHeight = 17.sp
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = callerNameInput,
                        onValueChange = { callerNameInput = it },
                        label = { Text("Caller Name (leave blank for unknown)") },
                        singleLine = true,
                        colors = tfColors,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("voip_caller_name_input")
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = callerNumberInput,
                        onValueChange = { callerNumberInput = it },
                        label = { Text("Caller Number / SIP URI") },
                        singleLine = true,
                        colors = tfColors,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("voip_caller_number_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.launchVoipReceptionistSession(
                            callerName = callerNameInput,
                            phoneNumber = callerNumberInput
                        )
                        showVoipLauncherDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NexorNeonGreen,
                        contentColor = Color.Black
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("confirm_launch_voip_btn")
                ) {
                    Text("Ring Incoming Call", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showVoipLauncherDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showConfigDialog) {
        var ownerNameInput by remember(settings.receptionistOwnerName) {
            mutableStateOf(settings.receptionistOwnerName)
        }
        var voiceAnnounceEnabled by remember(settings.receptionistVoiceAnnouncementEnabled) {
            mutableStateOf(settings.receptionistVoiceAnnouncementEnabled)
        }
        var voipSipEnabled by remember(settings.voipSipEnabled) {
            mutableStateOf(settings.voipSipEnabled)
        }
        var sipServerInput by remember(settings.voipSipServer) {
            mutableStateOf(settings.voipSipServer)
        }
        var sipUserInput by remember(settings.voipSipUsername) {
            mutableStateOf(settings.voipSipUsername)
        }
        var sipPassInput by remember(settings.voipSipPassword) {
            mutableStateOf(settings.voipSipPassword)
        }
        val tfColors = cyberOutlinedTextFieldColors()

        AlertDialog(
            onDismissRequest = { showConfigDialog = false },
            containerColor = colorScheme.surface,
            title = {
                Text(
                    text = "Receptionist & VoIP/SIP Setup",
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.primary
                )
            },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    OutlinedTextField(
                        value = ownerNameInput,
                        onValueChange = { ownerNameInput = it },
                        label = { Text("Owner Name (introduced to callers)") },
                        singleLine = true,
                        colors = tfColors,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("config_owner_name_input")
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text("Boss Voice Screening Prompt", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Speaks \"Hi Boss, incoming call from...\" aloud on ring.",
                                fontSize = 11.sp,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = voiceAnnounceEnabled,
                            onCheckedChange = { voiceAnnounceEnabled = it },
                            colors = SwitchDefaults.colors(checkedTrackColor = colorScheme.primary),
                            modifier = Modifier.testTag("config_voice_announce_switch")
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text("Enable VoIP / SIP Account Mode", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                "App-owned SIP channel for full two-way AI call audio.",
                                fontSize = 11.sp,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = voipSipEnabled,
                            onCheckedChange = { voipSipEnabled = it },
                            colors = SwitchDefaults.colors(checkedTrackColor = colorScheme.primary),
                            modifier = Modifier.testTag("config_voip_sip_switch")
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = sipServerInput,
                        onValueChange = { sipServerInput = it },
                        label = { Text("SIP Domain / Host (e.g. sip.example.com)") },
                        singleLine = true,
                        colors = tfColors,
                        modifier = Modifier.fillMaxWidth().testTag("config_sip_server_input")
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedTextField(
                        value = sipUserInput,
                        onValueChange = { sipUserInput = it },
                        label = { Text("SIP Username / Extension") },
                        singleLine = true,
                        colors = tfColors,
                        modifier = Modifier.fillMaxWidth().testTag("config_sip_user_input")
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedTextField(
                        value = sipPassInput,
                        onValueChange = { sipPassInput = it },
                        label = { Text("SIP Password (encrypted at rest)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        colors = tfColors,
                        modifier = Modifier.fillMaxWidth().testTag("config_sip_pass_input")
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            viewModel.testSipReachability(
                                server = sipServerInput,
                                port = 5060,
                                username = sipUserInput,
                                password = sipPassInput
                            )
                        },
                        border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("config_test_sip_btn")
                    ) {
                        Text("Test SIP Reachability", fontWeight = FontWeight.SemiBold)
                    }
                    if (!sipTestStatus.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = sipTestStatus ?: "",
                            fontSize = 11.sp,
                            color = NexorAmber
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.updateReceptionistConfig(
                            ownerName = ownerNameInput,
                            voiceAnnouncementEnabled = voiceAnnounceEnabled,
                            voipSipEnabled = voipSipEnabled,
                            voipSipServer = sipServerInput,
                            voipSipUsername = sipUserInput,
                            voipSipPassword = sipPassInput
                        )
                        showConfigDialog = false
                        Toast.makeText(context, "Receptionist settings updated", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("save_receptionist_config_btn")
                ) {
                    Text("Save", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfigDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    editingSummary?.let { record ->
        var callerEdit by remember(record.id) { mutableStateOf(record.callerLabel) }
        var reasonEdit by remember(record.id) { mutableStateOf(record.reasonForCalling) }
        var summaryEdit by remember(record.id) { mutableStateOf(record.summaryText) }
        var followUpEdit by remember(record.id) { mutableStateOf(record.followUpActions) }
        var datesEdit by remember(record.id) { mutableStateOf(record.datesAndDeadlines) }
        var urgencyEdit by remember(record.id) { mutableStateOf(record.urgency) }
        var notesEdit by remember(record.id) { mutableStateOf(record.notesText) }
        val tfColors = cyberOutlinedTextFieldColors()

        AlertDialog(
            onDismissRequest = { editingSummary = null },
            containerColor = colorScheme.surface,
            title = {
                Text(
                    text = "Edit Structured Call Note",
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.primary
                )
            },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    OutlinedTextField(
                        value = callerEdit,
                        onValueChange = { callerEdit = it },
                        label = { Text("Caller Name") },
                        singleLine = true,
                        colors = tfColors,
                        modifier = Modifier.fillMaxWidth().testTag("edit_note_caller_input")
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedTextField(
                        value = reasonEdit,
                        onValueChange = { reasonEdit = it },
                        label = { Text("Reason for Calling") },
                        colors = tfColors,
                        modifier = Modifier.fillMaxWidth().testTag("edit_note_reason_input")
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedTextField(
                        value = summaryEdit,
                        onValueChange = { summaryEdit = it },
                        label = { Text("Conversation Summary") },
                        minLines = 2,
                        colors = tfColors,
                        modifier = Modifier.fillMaxWidth().testTag("edit_note_summary_input")
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedTextField(
                        value = datesEdit,
                        onValueChange = { datesEdit = it },
                        label = { Text("Dates & Deadlines") },
                        colors = tfColors,
                        modifier = Modifier.fillMaxWidth().testTag("edit_note_dates_input")
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedTextField(
                        value = followUpEdit,
                        onValueChange = { followUpEdit = it },
                        label = { Text("Follow-Up Actions") },
                        colors = tfColors,
                        modifier = Modifier.fillMaxWidth().testTag("edit_note_followup_input")
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text("Urgency", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurfaceVariant)
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("LOW", "MEDIUM", "HIGH", "CRITICAL").forEach { level ->
                            val selected = urgencyEdit.equals(level, ignoreCase = true)
                            Surface(
                                color = if (selected) colorScheme.primary.copy(alpha = 0.2f) else colorScheme.surface,
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, if (selected) colorScheme.primary else colorScheme.outline.copy(alpha = 0.5f)),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { urgencyEdit = level }
                                    .testTag("edit_urgency_$level")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = level,
                                        fontSize = 10.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) colorScheme.primary else colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedTextField(
                        value = notesEdit,
                        onValueChange = { notesEdit = it },
                        label = { Text("Boss Additional Notes") },
                        colors = tfColors,
                        modifier = Modifier.fillMaxWidth().testTag("edit_note_extra_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.updateCallSummaryNote(
                            id = record.id,
                            callerLabel = callerEdit,
                            reasonForCalling = reasonEdit,
                            summaryText = summaryEdit,
                            followUpActions = followUpEdit,
                            datesAndDeadlines = datesEdit,
                            urgency = urgencyEdit,
                            notesText = notesEdit
                        )
                        editingSummary = null
                        Toast.makeText(context, "Structured note updated", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("save_edited_note_btn")
                ) {
                    Text("Save Changes", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { editingSummary = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
                .imePadding()
                .navigationBarsPadding()
                .padding(16.dp)
                .testTag("receptionist_lazy_list")
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.SupportAgent,
                            contentDescription = "AI Receptionist",
                            tint = colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "AI CALL RECEPTIONIST",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.onBackground,
                                letterSpacing = 1.sp
                            )
                            Text(
                                text = "Boss-gated screening for ${settings.receptionistOwnerName} • EN/HI/Hinglish",
                                fontSize = 11.sp,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = { showConfigDialog = true },
                        border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.6f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = colorScheme.primary),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("receptionist_config_btn")
                    ) {
                        Icon(Icons.Default.Settings, contentDescription = "Configure Receptionist", modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Setup", fontSize = 12.sp, fontWeight = FontWeight.Bold, softWrap = false)
                    }
                }
            }

            // Card 1: Status & Transport Controls
            item {
                val stageBadgeColor = when (receptionistState.stage) {
                    ReceptionistStage.CONVERSING,
                    ReceptionistStage.ASKING_RECORDING_CONSENT,
                    ReceptionistStage.GREETING_CALLER -> NexorNeonGreen
                    ReceptionistStage.ANNOUNCING_TO_BOSS,
                    ReceptionistStage.AWAITING_OWNER_DECISION,
                    ReceptionistStage.REPORTING_TO_BOSS,
                    ReceptionistStage.READING_SUMMARY -> NexorAmber
                    ReceptionistStage.SIM_BLOCKED,
                    ReceptionistStage.DECLINED -> NexorCrimson
                    else -> colorScheme.primary
                }

                CyberCommandCard(
                    isHighlighted = receptionistState.stage != ReceptionistStage.IDLE,
                    modifier = Modifier.testTag("receptionist_status_card")
                ) {
                    CyberSectionHeader(
                        title = "RECEPTIONIST STATUS",
                        icon = Icons.Default.PhoneInTalk,
                        badgeText = receptionistState.stage.name,
                        badgeColor = stageBadgeColor
                    )

                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = receptionistState.statusHeadline,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = receptionistState.statusDetail,
                        fontSize = 12.sp,
                        color = colorScheme.onSurfaceVariant,
                        lineHeight = 17.sp
                    )

                    Spacer(modifier = Modifier.height(10.dp))
                    CyberHorizontalDivider()
                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CyberBadge(
                            text = "SIM AI: ${callAiUiState.feasibilityReport.overallTwoWayAiStatus.name}",
                            color = if (callAiUiState.feasibilityReport.canRunTwoWayAiCall()) NexorNeonGreen else NexorAmber
                        )
                        CyberBadge(
                            text = if (bridgeStatus.sipConfigReady) "SIP READY" else "VOIP TWO-WAY READY",
                            color = NexorNeonGreen
                        )
                        CyberBadge(
                            text = "NO AUTO-ANSWER",
                            color = colorScheme.primary
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { showVoipLauncherDialog = true },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colorScheme.primary,
                                contentColor = colorScheme.onPrimary
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("start_voip_receptionist_btn")
                        ) {
                            Icon(Icons.Default.Call, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Start VoIP Call",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (receptionistState.isAiSpeaking) {
                            OutlinedButton(
                                onClick = { viewModel.stopSpeakingCallNote() },
                                border = BorderStroke(1.dp, NexorAmber),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = NexorAmber),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("receptionist_stop_tts_btn")
                            ) {
                                Icon(Icons.Default.Stop, contentDescription = "Stop Voice", modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Stop TTS", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        } else if (receptionistState.stage != ReceptionistStage.IDLE) {
                            OutlinedButton(
                                onClick = { viewModel.resetReceptionistIdle() },
                                border = BorderStroke(1.dp, colorScheme.outline),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("receptionist_reset_btn")
                            ) {
                                Text("Standby", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }

            // Card 2: Active Receptionist Session / Owner Decision / Live Consent & Conversation / Boss Report
            if (receptionistState.stage != ReceptionistStage.IDLE) {
                item {
                    CyberCommandCard(
                        isHighlighted = true,
                        modifier = Modifier.testTag("receptionist_active_session_card")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    text = receptionistState.callerName.ifBlank { "Active Caller" },
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colorScheme.onSurface
                                )
                                Text(
                                    text = "${receptionistState.callerNumber} • ${receptionistState.callTransport.name}",
                                    fontSize = 11.sp,
                                    color = colorScheme.onSurfaceVariant
                                )
                            }
                            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                val consentColor = when (receptionistState.recordingConsentStatus) {
                                    "GRANTED" -> NexorNeonGreen
                                    "DECLINED" -> NexorCrimson
                                    else -> NexorAmber
                                }
                                CyberBadge(
                                    text = "CONSENT: ${receptionistState.recordingConsentStatus}",
                                    color = consentColor
                                )
                                if (receptionistState.isAiSpeaking) {
                                    CyberBadge(text = "AI SPEAKING", color = NexorAmber)
                                } else if (receptionistState.isAiListening) {
                                    CyberBadge(text = "AI LISTENING", color = NexorNeonGreen)
                                }
                            }
                        }

                        // Stage 1/2: Owner 3-way choice
                        if (receptionistState.stage == ReceptionistStage.ANNOUNCING_TO_BOSS ||
                            receptionistState.stage == ReceptionistStage.AWAITING_OWNER_DECISION
                        ) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "Boss Decision Required (No automatic AI pickup):",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = NexorAmber
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Button(
                                    onClick = { viewModel.receptionistAnswerMyself(receptionistState.activeCallId) },
                                    colors = ButtonDefaults.buttonColors(containerColor = NexorNeonGreen, contentColor = Color.Black),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("receptionist_answer_myself_btn")
                                ) {
                                    Text("Answer Myself", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Button(
                                    onClick = { viewModel.receptionistNexorHandle(receptionistState.activeCallId) },
                                    colors = ButtonDefaults.buttonColors(containerColor = colorScheme.primary, contentColor = colorScheme.onPrimary),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("receptionist_nexor_handle_btn")
                                ) {
                                    Text("NEXOR Handle", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                OutlinedButton(
                                    onClick = { viewModel.receptionistDecline(receptionistState.activeCallId) },
                                    border = BorderStroke(1.dp, NexorCrimson),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = NexorCrimson),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("receptionist_decline_btn")
                                ) {
                                    Text("Decline", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }

                        // Stage 3/4: Live Consent & Caller Speech Bridge
                        if (receptionistState.stage == ReceptionistStage.ASKING_RECORDING_CONSENT ||
                            receptionistState.stage == ReceptionistStage.CONVERSING
                        ) {
                            Spacer(modifier = Modifier.height(10.dp))
                            CyberHorizontalDivider()
                            Spacer(modifier = Modifier.height(10.dp))

                            if (receptionistState.stage == ReceptionistStage.ASKING_RECORDING_CONSENT) {
                                Text(
                                    text = "Caller Recording Consent Quick Actions:",
                                    fontSize = 11.sp,
                                    color = colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { viewModel.receptionistSubmitCallerSpeech("Yes, you can transcribe this call.") },
                                        border = BorderStroke(1.dp, NexorNeonGreen),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = NexorNeonGreen),
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("caller_grant_consent_btn")
                                    ) {
                                        Text("Grant Consent", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                    OutlinedButton(
                                        onClick = { viewModel.receptionistSubmitCallerSpeech("No, please do not record or keep transcript.") },
                                        border = BorderStroke(1.dp, NexorCrimson),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = NexorCrimson),
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("caller_decline_consent_btn")
                                    ) {
                                        Text("Decline Consent", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                            }

                            if (receptionistState.recordingConsentStatus == "DECLINED") {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(NexorCrimson.copy(alpha = 0.1f))
                                        .padding(10.dp)
                                ) {
                                    Icon(Icons.Default.Lock, contentDescription = null, tint = NexorCrimson, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Caller declined recording/transcription. Zero verbatim transcript is displayed or retained.",
                                        fontSize = 11.sp,
                                        color = colorScheme.onSurface
                                    )
                                }
                            } else if (receptionistState.liveTurns.isNotEmpty()) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(colorScheme.surface)
                                        .padding(10.dp)
                                        .testTag("receptionist_live_transcript_box")
                                ) {
                                    receptionistState.liveTurns.forEach { turn ->
                                        val isNexor = turn.speaker == "NEXOR"
                                        Row(modifier = Modifier.fillMaxWidth()) {
                                            Text(
                                                text = if (isNexor) "NEXOR: " else "CALLER: ",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isNexor) colorScheme.primary else NexorAmber
                                            )
                                            Text(
                                                text = turn.text,
                                                fontSize = 11.sp,
                                                color = colorScheme.onSurface,
                                                lineHeight = 15.sp
                                            )
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = callerUtteranceInput,
                                    onValueChange = { callerUtteranceInput = it },
                                    label = { Text("Caller Turn (EN / HI / Hinglish)") },
                                    singleLine = true,
                                    colors = cyberOutlinedTextFieldColors(),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("receptionist_caller_speech_input")
                                )
                                IconButton(
                                    onClick = {
                                        if (callerUtteranceInput.isNotBlank()) {
                                            viewModel.receptionistSubmitCallerSpeech(callerUtteranceInput)
                                            callerUtteranceInput = ""
                                        }
                                    },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("receptionist_send_caller_speech_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.Send,
                                        contentDescription = "Send caller utterance",
                                        tint = colorScheme.primary
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))
                            Button(
                                onClick = { viewModel.receptionistEndCurrentCall() },
                                colors = ButtonDefaults.buttonColors(containerColor = NexorCrimson, contentColor = Color.White),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("receptionist_end_call_btn")
                            ) {
                                Icon(Icons.Default.CallEnd, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("End Call & Generate Structured Note", fontWeight = FontWeight.Bold)
                            }
                        }

                        // Stage 6: Boss Post-Call Report YES / NO Prompt
                        if (receptionistState.stage == ReceptionistStage.REPORTING_TO_BOSS) {
                            Spacer(modifier = Modifier.height(10.dp))
                            CyberHorizontalDivider()
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = receptionistState.reportPromptText,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = colorScheme.onSurface,
                                lineHeight = 18.sp
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = { viewModel.receptionistBossReportDecision(readAloud = true) },
                                    colors = ButtonDefaults.buttonColors(containerColor = NexorNeonGreen, contentColor = Color.Black),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("receptionist_read_yes_btn")
                                ) {
                                    Icon(Icons.Default.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Yes, Read Note", fontWeight = FontWeight.Bold)
                                }
                                OutlinedButton(
                                    onClick = { viewModel.receptionistBossReportDecision(readAloud = false) },
                                    border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.7f)),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colorScheme.primary),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("receptionist_read_no_btn")
                                ) {
                                    Text("No, Save Quietly", fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }

            // Section Header for Encrypted Structured Notes
            item {
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "CONVERSATION NOTES (${summaries.size})",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.primary,
                        letterSpacing = 1.sp
                    )
                    CyberBadge(text = "AES-256-GCM", color = NexorNeonGreen)
                }
            }

            if (summaries.isEmpty()) {
                item {
                    CyberCommandCard(
                        showBottomDivider = false,
                        modifier = Modifier.testTag("receptionist_notes_empty_card")
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Security, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "No Call Notes Yet",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.onSurface
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Completed AI Receptionist VoIP calls and manual call notes appear here with reason, requests, deadlines, urgency, and consent status.",
                            fontSize = 12.sp,
                            color = colorScheme.onSurfaceVariant,
                            lineHeight = 17.sp
                        )
                    }
                }
            } else {
                items(summaries, key = { it.id }) { item ->
                    StructuredReceptionistNoteCard(
                        item = item,
                        onPlay = { viewModel.playCallSummaryAloud(item) },
                        onEdit = { editingSummary = item },
                        onWipeTranscript = {
                            viewModel.wipeCallRecordTranscript(item.id)
                            Toast.makeText(context, "Transcript wiped for #${item.id}", Toast.LENGTH_SHORT).show()
                        },
                        onDelete = { viewModel.deleteCallSummary(item.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun StructuredReceptionistNoteCard(
    item: CallSummaryEntity,
    onPlay: () -> Unit,
    onEdit: () -> Unit,
    onWipeTranscript: () -> Unit,
    onDelete: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    var showTranscript by remember { mutableStateOf(false) }

    val dateFormatted = remember(item.timestamp) {
        SimpleDateFormat("dd MMM yyyy • hh:mm a", Locale.getDefault()).format(Date(item.timestamp))
    }
    val durationFormatted = remember(item.durationSeconds) {
        val m = item.durationSeconds / 60L
        val s = item.durationSeconds % 60L
        if (m > 0L) "${m}m ${s}s" else "${s}s"
    }
    val urgencyColor = when (item.urgency.uppercase(Locale.ROOT)) {
        "CRITICAL", "HIGH" -> NexorCrimson
        "MEDIUM" -> NexorAmber
        else -> NexorNeonGreen
    }
    val consentColor = when (item.recordingConsentStatus.uppercase(Locale.ROOT)) {
        "GRANTED" -> NexorNeonGreen
        "DECLINED" -> NexorCrimson
        else -> NexorAmber
    }

    CyberCommandCard(
        isHighlighted = item.aiAssisted,
        modifier = Modifier.testTag("receptionist_note_card_${item.id}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = item.callerLabel,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface
                )
                Text(
                    text = "${item.callerNumberMasked.ifBlank { "No number" }} • $dateFormatted • $durationFormatted",
                    fontSize = 11.sp,
                    color = colorScheme.onSurfaceVariant
                )
            }
            CyberBadge(text = item.urgency, color = urgencyColor)
        }

        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CyberBadge(text = item.callTransport, color = colorScheme.primary)
            CyberBadge(text = "CONSENT: ${item.recordingConsentStatus}", color = consentColor)
            if (item.bossDecision.isNotBlank() && item.bossDecision != "UNSET") {
                CyberBadge(text = item.bossDecision, color = NexorAmber)
            }
        }

        if (item.reasonForCalling.isNotBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            NoteFieldRow(label = "Reason", value = item.reasonForCalling)
        }
        if (item.summaryText.isNotBlank()) {
            NoteFieldRow(label = "Summary", value = item.summaryText)
        }
        if (item.discussionPoints.isNotBlank() && item.discussionPoints != "None recorded") {
            NoteFieldRow(label = "Discussion", value = item.discussionPoints)
        }
        if (item.callerRequests.isNotBlank() && item.callerRequests != "None") {
            NoteFieldRow(label = "Requests", value = item.callerRequests)
        }
        if (item.datesAndDeadlines.isNotBlank() && item.datesAndDeadlines != "None mentioned") {
            NoteFieldRow(label = "Dates / Deadlines", value = item.datesAndDeadlines)
        }
        if (item.commitmentsMade.isNotBlank()) {
            NoteFieldRow(label = "Commitments", value = item.commitmentsMade)
        }
        if (item.followUpActions.isNotBlank()) {
            NoteFieldRow(label = "Follow-Up Actions", value = item.followUpActions)
        }
        if (item.notesText.isNotBlank()) {
            NoteFieldRow(label = "Boss Note", value = item.notesText)
        }

        if (item.recordingConsentStatus == "GRANTED" && item.encryptedTranscript.isNotBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            TextButton(
                onClick = { showTranscript = !showTranscript },
                modifier = Modifier.heightIn(min = 48.dp).testTag("toggle_transcript_btn_${item.id}")
            ) {
                Text(
                    text = if (showTranscript) "Hide Consented Transcript" else "Show Consented Transcript",
                    fontSize = 11.sp,
                    color = colorScheme.primary
                )
            }
            if (showTranscript) {
                Text(
                    text = item.encryptedTranscript,
                    fontSize = 11.sp,
                    color = colorScheme.onSurfaceVariant,
                    lineHeight = 16.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(colorScheme.surface)
                        .padding(10.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        CyberHorizontalDivider()
        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedButton(
                    onClick = onPlay,
                    border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.6f)),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("receptionist_note_play_${item.id}")
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = "Play Note Aloud", modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Play", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = onEdit,
                    border = BorderStroke(1.dp, NexorAmber.copy(alpha = 0.6f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = NexorAmber),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("receptionist_note_edit_${item.id}")
                ) {
                    Icon(Icons.Default.Edit, contentDescription = "Edit Note", modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Edit", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }

                if (item.encryptedTranscript.isNotBlank()) {
                    IconButton(
                        onClick = onWipeTranscript,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("receptionist_note_wipe_tx_${item.id}")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.VolumeOff,
                            contentDescription = "Wipe Transcript",
                            tint = NexorAmber,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            IconButton(
                onClick = onDelete,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("receptionist_note_delete_${item.id}")
            ) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = "Delete Call Note",
                    tint = NexorCrimson,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun NoteFieldRow(label: String, value: String) {
    val colorScheme = MaterialTheme.colorScheme
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(
            text = label.uppercase(Locale.ROOT),
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = colorScheme.primary,
            letterSpacing = 0.5.sp
        )
        Text(
            text = value,
            fontSize = 12.sp,
            color = colorScheme.onSurface,
            lineHeight = 16.sp
        )
    }
}
