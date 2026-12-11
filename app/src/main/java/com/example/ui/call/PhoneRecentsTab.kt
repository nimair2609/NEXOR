package com.example.ui.call

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.CallLog
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Message
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PhoneMissed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.repository.PhoneRecentCall

private enum class RecentsFilter(val label: String, val tag: String) {
    ALL("All", "recents_filter_all"),
    MISSED("Missed", "recents_filter_missed"),
    INCOMING("Incoming", "recents_filter_incoming"),
    OUTGOING("Outgoing", "recents_filter_outgoing")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhoneRecentsTab(
    recents: List<PhoneRecentCall>,
    keepCallHistory: Boolean,
    showMissedCalls: Boolean,
    hasCallLogPermission: Boolean,
    onRequestPermissions: () -> Unit,
    onCallNumber: (String) -> Unit,
    onSaveToContacts: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var activeFilter by remember { mutableStateOf(RecentsFilter.ALL) }
    var selectedCall by remember { mutableStateOf<PhoneRecentCall?>(null) }

    val filtered = remember(recents, activeFilter, showMissedCalls) {
        recents.filter { item ->
            if (!showMissedCalls && item.callType == CallLog.Calls.MISSED_TYPE) return@filter false
            when (activeFilter) {
                RecentsFilter.ALL -> true
                RecentsFilter.MISSED -> item.callType == CallLog.Calls.MISSED_TYPE
                RecentsFilter.INCOMING -> item.callType == CallLog.Calls.INCOMING_TYPE
                RecentsFilter.OUTGOING -> item.callType == CallLog.Calls.OUTGOING_TYPE
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        Text(
            text = "Recents",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = PhoneColors.TextPrimary,
            modifier = Modifier.padding(top = 8.dp, bottom = 8.dp)
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            RecentsFilter.entries.forEach { filter ->
                if (filter == RecentsFilter.MISSED && !showMissedCalls) return@forEach
                val selected = activeFilter == filter
                FilterChip(
                    selected = selected,
                    onClick = { activeFilter = filter },
                    label = {
                        Text(
                            text = filter.label,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = PhoneColors.NavyCard,
                        labelColor = PhoneColors.TextSecondary,
                        selectedContainerColor = PhoneColors.ElectricBlue,
                        selectedLabelColor = Color.White
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = selected,
                        borderColor = PhoneColors.Border,
                        selectedBorderColor = PhoneColors.AquaCyan
                    ),
                    modifier = Modifier.testTag(filter.tag)
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (!keepCallHistory) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "Call history display is turned off in Phone Settings.",
                    fontSize = 13.sp,
                    color = PhoneColors.TextMuted
                )
            }
            return
        }

        if (!hasCallLogPermission) {
            PhonePermissionNoticeCard(
                title = "Call Log Access Needed",
                description = "Grant Call Log permission to view recent incoming, outgoing, and missed calls.",
                buttonLabel = "Grant Call Log Access",
                onGrantClick = onRequestPermissions
            )
            return
        }

        if (filtered.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "No recent calls in this category.",
                    fontSize = 14.sp,
                    color = PhoneColors.TextMuted
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(filtered, key = { it.id }) { item ->
                    val isMissed = item.callType == CallLog.Calls.MISSED_TYPE
                    val typeLabel = when (item.callType) {
                        CallLog.Calls.MISSED_TYPE -> "Missed call"
                        CallLog.Calls.OUTGOING_TYPE -> "Outgoing"
                        CallLog.Calls.REJECTED_TYPE -> "Declined"
                        else -> "Incoming"
                    }
                    val durationPart = formatCallDurationShort(item.durationSeconds).let {
                        if (it.isNotBlank()) " • $it" else ""
                    }
                    val typeIcon = when (item.callType) {
                        CallLog.Calls.MISSED_TYPE -> Icons.Default.PhoneMissed
                        CallLog.Calls.OUTGOING_TYPE -> Icons.AutoMirrored.Filled.CallMade
                        else -> Icons.AutoMirrored.Filled.CallReceived
                    }
                    val typeTint = if (isMissed) PhoneColors.Red else PhoneColors.Green

                    Surface(
                        color = PhoneColors.NavyCard,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, PhoneColors.Border),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedCall = item }
                            .testTag("recent_item_${item.number}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = typeIcon,
                                contentDescription = typeLabel,
                                tint = typeTint,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.name,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isMissed) PhoneColors.Red else PhoneColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "$typeLabel$durationPart",
                                        fontSize = 12.sp,
                                        color = if (isMissed) PhoneColors.Red.copy(alpha = 0.85f) else PhoneColors.TextMuted
                                    )
                                    if (!item.simLabel.isNullOrBlank()) {
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = item.simLabel,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = PhoneColors.AquaCyan
                                        )
                                    }
                                }
                            }
                            Text(
                                text = formatCallTimestamp(item.dateMs),
                                fontSize = 11.sp,
                                color = PhoneColors.TextMuted
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            IconButton(
                                onClick = { onCallNumber(item.number) },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Call,
                                    contentDescription = "Call ${item.name}",
                                    tint = PhoneColors.ElectricBlueSoft,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    selectedCall?.let { detail ->
        ModalBottomSheet(
            onDismissRequest = { selectedCall = null },
            containerColor = PhoneColors.NavySurface,
            contentColor = PhoneColors.TextPrimary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = detail.name,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = PhoneColors.TextPrimary
                )
                Text(
                    text = "${detail.number} • ${formatCallTimestamp(detail.dateMs)}",
                    fontSize = 13.sp,
                    color = PhoneColors.TextSecondary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = {
                            selectedCall = null
                            onCallNumber(detail.number)
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = PhoneColors.ElectricBlue,
                            contentColor = Color.White
                        ),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(Icons.Default.Call, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Call")
                    }
                    OutlinedButton(
                        onClick = {
                            selectedCall = null
                            val smsIntent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${detail.number}")).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            runCatching { context.startActivity(smsIntent) }
                        },
                        border = BorderStroke(1.dp, PhoneColors.BorderBright),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(Icons.Default.Message, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Message")
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val num = detail.number
                            selectedCall = null
                            onSaveToContacts(num)
                        },
                        border = BorderStroke(1.dp, PhoneColors.BorderBright),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Save Contact")
                    }
                    OutlinedButton(
                        onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            clipboard?.setPrimaryClip(ClipData.newPlainText("Phone number", detail.number))
                            Toast.makeText(context, "Number copied", Toast.LENGTH_SHORT).show()
                            selectedCall = null
                        },
                        border = BorderStroke(1.dp, PhoneColors.BorderBright),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Copy")
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
            }
        }
    }
}
