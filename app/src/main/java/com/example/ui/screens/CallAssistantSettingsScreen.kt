package com.example.ui.screens

import android.app.Activity
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import com.example.engine.call.CapabilityProbeResult
import com.example.engine.call.CellularAudioSupportStatus
import com.example.security.NexorPermissionEngine
import com.example.security.PermissionState
import com.example.ui.call.DialerActivity
import com.example.ui.components.CyberBadge
import com.example.ui.components.CyberCommandCard
import com.example.ui.components.CyberHorizontalDivider
import com.example.ui.components.CyberSectionHeader
import com.example.ui.theme.NexorAmber
import com.example.ui.theme.NexorCrimson
import com.example.ui.theme.NexorNeonGreen
import com.example.ui.viewmodel.NexorViewModel

/**
 * Dedicated Settings -> Phone & Calls -> NEXOR Call Assistant screen.
 * Separates Section A (Default Phone App / ROLE_DIALER) from Section B (AI Call Assistant).
 */
@Composable
fun CallAssistantSettingsScreen(
    viewModel: NexorViewModel,
    onOpenCallSummaries: () -> Unit = {},
    onOpenReceptionistDashboard: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsState()
    val roleStatus by viewModel.dialerRoleStatus.collectAsState()
    val permissionSnapshot by viewModel.permissionSnapshot.collectAsState()
    val aiState by viewModel.callAiUiState.collectAsState()
    val sipEngineState by viewModel.sipEngineState.collectAsState()
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshDialerRoleStatus()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val roleRequestLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { _ ->
        viewModel.verifyPermissionsNow("Default Dialer Prompt")
        val latest = viewModel.dialerRoleStatus.value
        val msg = when {
            latest.isNexorDefaultDialer -> "Verified: NEXOR is your Default Phone app."
            latest.isRestrictedOrUnavailable ->
                latest.unavailableReason ?: "Default dialer role is unavailable on this profile."
            else ->
                "Existing Phone app kept as default (${latest.currentDefaultDialerPackage ?: "System Dialer"})."
        }
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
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
                .imePadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Default.PhoneInTalk,
                    contentDescription = null,
                    tint = colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "PHONE & CALL ASSISTANT",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onBackground,
                        letterSpacing = 1.sp
                    )
                    Text(
                        text = "Default Dialer (ROLE_DIALER) & independent AI Call settings",
                        fontSize = 12.sp,
                        color = colorScheme.onSurfaceVariant,
                        lineHeight = 16.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            CyberHorizontalDivider()
            Spacer(modifier = Modifier.height(12.dp))

            // ============================================================
            // SECTION A: DEFAULT PHONE APPLICATION (ROLE_DIALER)
            // ============================================================
            val dialerAudit = permissionSnapshot.itemFor(NexorPermissionEngine.PERM_DEFAULT_DIALER)
            val dialerState = dialerAudit?.state ?: when {
                roleStatus.isNexorDefaultDialer -> PermissionState.GRANTED
                roleStatus.isRestrictedOrUnavailable -> PermissionState.RESTRICTED_OR_UNAVAILABLE
                else -> PermissionState.NOT_GRANTED
            }
            val dialerBadgeColor = when (dialerState) {
                PermissionState.GRANTED -> NexorNeonGreen
                PermissionState.NOT_GRANTED -> NexorAmber
                PermissionState.RESTRICTED_OR_UNAVAILABLE -> NexorCrimson
            }

            CyberCommandCard(
                isHighlighted = roleStatus.isNexorDefaultDialer,
                modifier = Modifier.testTag("default_dialer_card")
            ) {
                CyberSectionHeader(
                    title = "DEFAULT PHONE APPLICATION",
                    icon = Icons.Default.Call,
                    badgeText = dialerState.name,
                    badgeColor = dialerBadgeColor
                )

                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = when {
                        roleStatus.isNexorDefaultDialer ->
                            "Verified via RoleManager: NEXOR holds ROLE_DIALER and provides incoming/active call controls via InCallService."
                        roleStatus.isRestrictedOrUnavailable ->
                            roleStatus.unavailableReason ?: "ROLE_DIALER is restricted or unavailable on this profile."
                        roleStatus.roleLostToOtherDialer ->
                            "Another dialer (${roleStatus.currentDefaultDialerPackage ?: "System Phone"}) replaced NEXOR as default. Tap Retry below to switch back."
                        else ->
                            "Your existing Android Phone app remains default (${roleStatus.currentDefaultDialerPackage ?: "System Dialer"}). You can switch anytime using Android's official prompt."
                    },
                    fontSize = 12.sp,
                    color = if (roleStatus.roleLostToOtherDialer || roleStatus.isRestrictedOrUnavailable) NexorAmber else colorScheme.onSurfaceVariant,
                    lineHeight = 17.sp
                )

                Spacer(modifier = Modifier.height(12.dp))

                Button(
                    onClick = {
                        val intent = viewModel.createRequestDefaultDialerIntent()
                        if (intent != null) {
                            roleRequestLauncher.launch(intent)
                        } else {
                            Toast.makeText(
                                context,
                                "Role dialog unavailable or already resolved; opening Default Apps Settings.",
                                Toast.LENGTH_SHORT
                            ).show()
                            context.startActivity(viewModel.createDefaultAppsSettingsIntent())
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colorScheme.primary, contentColor = colorScheme.onPrimary),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("request_default_dialer_button")
                ) {
                    Icon(Icons.Default.Call, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = when {
                            roleStatus.isNexorDefaultDialer -> "Re-check Default Dialer Role"
                            roleStatus.roleLostToOtherDialer -> "Retry Default Dialer Role"
                            else -> "Set NEXOR as Default Phone App"
                        },
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            try {
                                context.startActivity(viewModel.createDefaultAppsSettingsIntent())
                            } catch (_: Exception) {
                                Toast.makeText(context, "Open Settings > Apps > Default Apps > Phone app", Toast.LENGTH_LONG).show()
                            }
                        },
                        border = BorderStroke(1.dp, colorScheme.outline.copy(alpha = 0.7f)),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("switch_back_dialer_button")
                    ) {
                        Text("Open Settings", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                    }

                    OutlinedButton(
                        onClick = { viewModel.verifyPermissionsNow("Dialer Settings") },
                        border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.55f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = colorScheme.primary),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("verify_dialer_role_button")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Verify Again", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                    }

                    OutlinedButton(
                        onClick = {
                            context.startActivity(Intent(context, DialerActivity::class.java))
                        },
                        border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.65f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = colorScheme.primary),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("open_nexor_dialer_button")
                    ) {
                        Icon(Icons.Default.Dialpad, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Dialer", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // ============================================================
            // SECTION B: AI CALL ASSISTANT (INDEPENDENT MASTER TOGGLE)
            // ============================================================
            CyberCommandCard(
                isHighlighted = settings.aiCallAssistantEnabled,
                modifier = Modifier.testTag("ai_call_assistant_card")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.Psychology, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "AI Call Assistant (Master Switch)",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.onSurface
                            )
                            Text(
                                text = if (settings.aiCallAssistantEnabled) {
                                    "Manual opt-in armed (default OFF at install; no auto-answer)"
                                } else {
                                    "OFF — Zero call audio or AI call sessions run"
                                },
                                fontSize = 11.sp,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Switch(
                        checked = settings.aiCallAssistantEnabled,
                        onCheckedChange = { viewModel.updateAiCallAssistantEnabled(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = NexorNeonGreen,
                            checkedTrackColor = NexorNeonGreen.copy(alpha = 0.3f)
                        ),
                        modifier = Modifier.testTag("ai_call_assistant_master_switch")
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                CyberHorizontalDivider()
                Spacer(modifier = Modifier.height(10.dp))

                // Auto-Answer Permanently Disabled Lock Row (Borderless)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Lock, contentDescription = null, tint = NexorAmber, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "Automatic Answering: Permanently Disabled",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.onSurface
                        )
                        Text(
                            text = "Incoming SIM calls always require manual user answer.",
                            fontSize = 10.sp,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                CyberHorizontalDivider()
                Spacer(modifier = Modifier.height(10.dp))

                // Honest Cellular Audio Feasibility Section (Borderless)
                val report = aiState.feasibilityReport
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("cellular_audio_feasibility_card")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "CELLULAR AUDIO FEASIBILITY",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = NexorAmber,
                            letterSpacing = 0.8.sp,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 8.dp)
                        )
                        CyberBadge(
                            text = report.overallTwoWayAiStatus.name,
                            color = if (report.canRunTwoWayAiCall()) NexorNeonGreen else NexorCrimson
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = report.summaryMessage,
                        fontSize = 11.sp,
                        color = colorScheme.onSurface,
                        lineHeight = 16.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    ProbeRow(report.speakerAndBluetoothProbe)
                    ProbeRow(report.receiveCallerProbe)
                    ProbeRow(report.sendAiSpeechProbe)
                    ProbeRow(report.simultaneousTwoWayProbe)
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Call Language Selector
                Text(
                    text = "Call Assistant Language Preference",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val langs = listOf(
                        "AUTO" to "Auto",
                        "EN-IN" to "English",
                        "HI-IN" to "Hindi",
                        "HINGLISH" to "Hinglish"
                    )
                    langs.forEach { (code, label) ->
                        val selected = settings.aiCallLanguage.equals(code, ignoreCase = true)
                        Surface(
                            color = if (selected) colorScheme.primary.copy(alpha = 0.18f) else colorScheme.surface,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(
                                1.dp,
                                if (selected) colorScheme.primary else colorScheme.outline.copy(alpha = 0.4f)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { viewModel.updateAiCallLanguage(code) }
                                .testTag("call_lang_$code")
                        ) {
                            Row(
                                modifier = Modifier.fillMaxSize(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 11.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    color = if (selected) colorScheme.primary else colorScheme.onSurface,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Cloud Consent Disclosure Toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text("Cloud AI Processing Consent", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = colorScheme.onSurface)
                        Text(
                            "Explicit opt-in required before any call text is sent to cloud AI (OFF by default).",
                            fontSize = 11.sp,
                            color = colorScheme.onSurfaceVariant,
                            lineHeight = 15.sp
                        )
                    }
                    Switch(
                        checked = settings.aiCallCloudProcessingAllowed,
                        onCheckedChange = { viewModel.updateAiCallCloudProcessingAllowed(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = colorScheme.onPrimary,
                            checkedTrackColor = colorScheme.primary
                        ),
                        modifier = Modifier.testTag("call_cloud_consent_switch")
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Encrypted Summaries Toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text("Save Encrypted Call Notes", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = colorScheme.onSurface)
                        Text(
                            "Stores opt-in summaries locally using AES-256-GCM. Never records raw audio or auto-uploads.",
                            fontSize = 11.sp,
                            color = colorScheme.onSurfaceVariant,
                            lineHeight = 15.sp
                        )
                    }
                    Switch(
                        checked = settings.aiCallSaveSummariesEnabled,
                        onCheckedChange = { viewModel.updateAiCallSaveSummariesEnabled(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = colorScheme.onPrimary,
                            checkedTrackColor = colorScheme.primary
                        ),
                        modifier = Modifier.testTag("call_save_summaries_switch")
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onOpenCallSummaries,
                        border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.65f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = colorScheme.primary),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("open_call_summaries_button")
                    ) {
                        Icon(Icons.Default.History, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Call Vault", fontSize = 12.sp, maxLines = 1, softWrap = false)
                    }

                    OutlinedButton(
                        onClick = {
                            viewModel.clearAllCallSummaries()
                            Toast.makeText(context, "Encrypted call summaries cleared", Toast.LENGTH_SHORT).show()
                        },
                        border = BorderStroke(1.dp, NexorCrimson.copy(alpha = 0.6f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = NexorCrimson),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("clear_call_summaries_button")
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Clear Vault", fontSize = 12.sp, maxLines = 1, softWrap = false)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                CyberHorizontalDivider()
                Spacer(modifier = Modifier.height(10.dp))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("call_settings_sip_summary")
                ) {
                    Text(
                        text = "SIP ENGINE, ANSWER POLICY & SCRIPT CENTER",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.primary,
                        letterSpacing = 0.8.sp
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "SIP: ${sipEngineState.registrationStatus.name} • Policy: ${settings.sipAnswerPolicy} • Script: ${settings.activeCallScriptProfile}",
                        fontSize = 11.sp,
                        color = colorScheme.onSurface,
                        lineHeight = 16.sp
                    )
                    Text(
                        text = "Configure RFC-3261 SIP domain/port/transport, STUN NAT, SIP answer rules, and 10-section Personal/Business call scripts inside the Receptionist Dashboard.",
                        fontSize = 10.sp,
                        color = colorScheme.onSurfaceVariant,
                        lineHeight = 14.sp
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Button(
                    onClick = onOpenReceptionistDashboard,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colorScheme.primary,
                        contentColor = colorScheme.onPrimary
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("open_receptionist_dashboard_button")
                ) {
                    Icon(Icons.Default.SupportAgent, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Configure SIP, Policy & Call Scripts", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Privacy Notice (Borderless)
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Security, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Privacy Guarantee: Zero background call recording, zero raw audio persistence, and unencrypted backups remain disabled (allowBackup=false).",
                    fontSize = 11.sp,
                    color = colorScheme.onSurfaceVariant,
                    lineHeight = 15.sp
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun ProbeRow(probe: CapabilityProbeResult) {
    val colorScheme = MaterialTheme.colorScheme
    val isSupported = probe.status == CellularAudioSupportStatus.SUPPORTED
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = if (isSupported) Icons.Default.CheckCircle else Icons.Default.Block,
            contentDescription = null,
            tint = if (isSupported) NexorNeonGreen else NexorCrimson,
            modifier = Modifier.size(14.dp).padding(top = 2.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "${probe.title}: ${probe.status.name}",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = colorScheme.onSurface
            )
            Text(
                text = probe.detail,
                fontSize = 10.sp,
                color = colorScheme.onSurfaceVariant,
                lineHeight = 14.sp
            )
        }
    }
}
