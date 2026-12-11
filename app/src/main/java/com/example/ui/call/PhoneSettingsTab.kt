package com.example.ui.call

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PhoneMissed
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SimCard
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.repository.NexorSettings

@Composable
fun PhoneSettingsTab(
    settings: NexorSettings,
    isDefaultDialer: Boolean,
    hasCallPermissions: Boolean,
    onUpdateDefaultSim: (String) -> Unit,
    onUpdateCallDisplayMode: (String) -> Unit,
    onUpdateContactDisplayMode: (String) -> Unit,
    onUpdateKeepCallHistory: (Boolean) -> Unit,
    onUpdateShowMissedCalls: (Boolean) -> Unit,
    onUpdateVibrateOnCall: (Boolean) -> Unit,
    onRequestDefaultDialer: () -> Unit,
    onRequestPermissions: () -> Unit,
    onOpenAiCallSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Phone Settings",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = PhoneColors.TextPrimary,
            modifier = Modifier.padding(bottom = 2.dp)
        )

        // Default SIM selector
        SettingsCycleCard(
            icon = Icons.Default.SimCard,
            title = "Default SIM",
            subtitle = "Choose preferred SIM card for calls",
            currentValue = when (settings.defaultSimSlot) {
                "SIM_1" -> "SIM 1"
                "SIM_2" -> "SIM 2"
                else -> "Auto"
            },
            testTag = "phone_setting_default_sim",
            onClick = {
                val next = when (settings.defaultSimSlot) {
                    "AUTO" -> "SIM_1"
                    "SIM_1" -> "SIM_2"
                    else -> "AUTO"
                }
                onUpdateDefaultSim(next)
            }
        )

        // Call Display
        SettingsCycleCard(
            icon = Icons.Default.PhoneAndroid,
            title = "Call Display",
            subtitle = "Full Screen vs Compact incoming card",
            currentValue = if (settings.callDisplayMode == "COMPACT") "Compact" else "Full Screen",
            testTag = "phone_setting_call_display",
            onClick = {
                onUpdateCallDisplayMode(if (settings.callDisplayMode == "COMPACT") "FULL_SCREEN" else "COMPACT")
            }
        )

        // Contact Display
        SettingsCycleCard(
            icon = Icons.Default.Person,
            title = "Contact Display",
            subtitle = "Show photos or clean initials avatars",
            currentValue = if (settings.contactDisplayMode == "MINIMAL") "Minimal" else "With Photo",
            testTag = "phone_setting_contact_display",
            onClick = {
                onUpdateContactDisplayMode(if (settings.contactDisplayMode == "MINIMAL") "WITH_PHOTO" else "MINIMAL")
            }
        )

        // Keep Call History
        SettingsToggleCard(
            icon = Icons.Default.History,
            title = "Keep Call History",
            subtitle = "Display device call logs inside Recents",
            checked = settings.keepCallHistory,
            testTag = "phone_setting_keep_history",
            onCheckedChange = onUpdateKeepCallHistory
        )

        // Show Missed Calls
        SettingsToggleCard(
            icon = Icons.Default.PhoneMissed,
            title = "Show Missed Calls",
            subtitle = "Include missed calls in Recents & filter chip",
            checked = settings.showMissedCalls,
            testTag = "phone_setting_show_missed",
            onCheckedChange = onUpdateShowMissedCalls
        )

        // Vibrate on Call
        SettingsToggleCard(
            icon = Icons.Default.Vibration,
            title = "Vibrate on Call",
            subtitle = "Haptic pulse when placing or answering calls",
            checked = settings.vibrateOnCall,
            testTag = "phone_setting_vibrate",
            onCheckedChange = onUpdateVibrateOnCall
        )

        // Default Dialer & Permissions Card
        Surface(
            color = PhoneColors.NavyCard,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, PhoneColors.BorderBright),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Security, contentDescription = null, tint = PhoneColors.AquaCyan, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Permissions & Default Dialer",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = PhoneColors.TextPrimary
                    )
                }
                Text(
                    text = if (isDefaultDialer) {
                        "NEXOR is your active Default Phone App. Full incoming, outgoing & lockscreen In-Call controls are active."
                    } else {
                        "Set NEXOR as Default Phone App for full lockscreen In-Call UI and quick-reply decline controls."
                    },
                    fontSize = 12.sp,
                    color = PhoneColors.TextSecondary,
                    lineHeight = 17.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (!isDefaultDialer) {
                        Button(
                            onClick = onRequestDefaultDialer,
                            colors = ButtonDefaults.buttonColors(containerColor = PhoneColors.ElectricBlue),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).height(44.dp)
                        ) {
                            Text("Set Default Dialer", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    if (!hasCallPermissions) {
                        Button(
                            onClick = onRequestPermissions,
                            colors = ButtonDefaults.buttonColors(containerColor = PhoneColors.NavyBgElevated),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).height(44.dp)
                        ) {
                            Text("Grant Permissions", fontSize = 12.sp, color = PhoneColors.AquaCyan)
                        }
                    }
                }
                Button(
                    onClick = onOpenAiCallSettings,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PhoneColors.ElectricBlue.copy(alpha = 0.2f),
                        contentColor = PhoneColors.AquaCyan
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().height(44.dp)
                ) {
                    Icon(Icons.Default.Call, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Open AI Call Assistant & Diagnostics", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun SettingsCycleCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    currentValue: String,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        color = PhoneColors.NavyCard,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, PhoneColors.Border),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = title, tint = PhoneColors.AquaCyan, modifier = Modifier.size(22.dp))
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = PhoneColors.TextPrimary)
                Text(subtitle, fontSize = 11.sp, color = PhoneColors.TextMuted)
            }
            Surface(
                color = PhoneColors.ElectricBlue.copy(alpha = 0.18f),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, PhoneColors.ElectricBlue.copy(alpha = 0.5f))
            ) {
                Text(
                    text = currentValue,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = PhoneColors.AquaCyan,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }
    }
}

@Composable
private fun SettingsToggleCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Surface(
        color = PhoneColors.NavyCard,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, PhoneColors.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = title, tint = PhoneColors.AquaCyan, modifier = Modifier.size(22.dp))
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = PhoneColors.TextPrimary)
                Text(subtitle, fontSize = 11.sp, color = PhoneColors.TextMuted)
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = PhoneColors.ElectricBlue,
                    uncheckedThumbColor = PhoneColors.TextMuted,
                    uncheckedTrackColor = PhoneColors.NavyBg
                ),
                modifier = Modifier.testTag(testTag)
            )
        }
    }
}
