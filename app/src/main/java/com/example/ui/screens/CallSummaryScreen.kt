package com.example.ui.screens

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.entity.CallSummaryEntity
import com.example.ui.components.CyberBadge
import com.example.ui.components.CyberCommandCard
import com.example.ui.components.cyberOutlinedTextFieldColors
import com.example.ui.theme.NexorCrimson
import com.example.ui.theme.NexorNeonGreen
import com.example.ui.viewmodel.NexorViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun CallSummaryScreen(
    viewModel: NexorViewModel,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val summaries by viewModel.callSummaries.collectAsState()
    var showAddNoteDialog by remember { mutableStateOf(false) }

    if (showAddNoteDialog) {
        var callerInput by remember { mutableStateOf("") }
        var numberInput by remember { mutableStateOf("") }
        var noteInput by remember { mutableStateOf("") }

        val tfColors = cyberOutlinedTextFieldColors()
        AlertDialog(
            onDismissRequest = { showAddNoteDialog = false },
            containerColor = colorScheme.surface,
            title = { Text("Add Encrypted Call Note", fontWeight = FontWeight.Bold, color = colorScheme.primary) },
            text = {
                Column {
                    Text(
                        text = "Manual notes are encrypted with Android Keystore AES-256-GCM and stay strictly on-device.",
                        fontSize = 11.sp,
                        color = colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = callerInput,
                        onValueChange = { callerInput = it },
                        label = { Text("Caller Name") },
                        singleLine = true,
                        colors = tfColors,
                        modifier = Modifier.fillMaxWidth().testTag("manual_call_note_caller")
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedTextField(
                        value = numberInput,
                        onValueChange = { numberInput = it },
                        label = { Text("Phone Number (masked at rest)") },
                        singleLine = true,
                        colors = tfColors,
                        modifier = Modifier.fillMaxWidth().testTag("manual_call_note_number")
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedTextField(
                        value = noteInput,
                        onValueChange = { noteInput = it },
                        label = { Text("Call Note / Follow-up") },
                        minLines = 2,
                        colors = tfColors,
                        modifier = Modifier.fillMaxWidth().testTag("manual_call_note_body")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.saveManualCallNoteSummary(
                            callerLabel = callerInput.ifBlank { "Manual Entry" },
                            rawPhoneNumber = numberInput,
                            direction = "MANUAL_NOTE",
                            durationSeconds = 0L,
                            noteText = noteInput
                        )
                        showAddNoteDialog = false
                    },
                    enabled = noteInput.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = colorScheme.primary, contentColor = colorScheme.onPrimary),
                    modifier = Modifier.testTag("save_manual_call_note_button")
                ) {
                    Text("Save Encrypted", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddNoteDialog = false }) {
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
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
                .imePadding()
                .navigationBarsPadding()
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(colorScheme.primary.copy(alpha = 0.14f))
                            .border(1.dp, colorScheme.primary.copy(alpha = 0.45f), RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.History, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(22.dp))
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "CALL VAULT & NOTES",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onBackground,
                            letterSpacing = 1.sp
                        )
                        Text(
                            text = "AES-256-GCM encrypted • No raw audio • Local only",
                            fontSize = 11.sp,
                            color = colorScheme.onSurfaceVariant,
                            lineHeight = 15.sp
                        )
                    }
                }
                OutlinedButton(
                    onClick = { showAddNoteDialog = true },
                    border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.65f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colorScheme.primary),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("add_manual_call_note_button")
                ) {
                    Icon(Icons.Default.NoteAdd, contentDescription = "Add manual call note", modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Note", fontSize = 12.sp, fontWeight = FontWeight.Bold, softWrap = false)
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (summaries.isEmpty()) {
                CyberCommandCard(modifier = Modifier.testTag("call_summary_empty_state")) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Security, contentDescription = null, tint = colorScheme.primary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "No Call Summaries Saved",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "NEXOR never fabricates AI call summaries when cellular voice capture is restricted on Android. You can optionally save manual encrypted post-call notes using the Note button above.",
                        fontSize = 12.sp,
                        color = colorScheme.onSurfaceVariant,
                        lineHeight = 18.sp
                    )
                }
            } else {
                OutlinedButton(
                    onClick = {
                        viewModel.clearAllCallSummaries()
                        Toast.makeText(context, "All call summaries deleted", Toast.LENGTH_SHORT).show()
                    },
                    border = BorderStroke(1.dp, NexorCrimson.copy(alpha = 0.6f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = NexorCrimson),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("vault_clear_all_button")
                ) {
                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Delete All Call Summaries", fontWeight = FontWeight.SemiBold)
                }
                Spacer(modifier = Modifier.height(10.dp))

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(summaries, key = { it.id }) { item ->
                        CallSummaryCard(
                            item = item,
                            onDelete = { viewModel.deleteCallSummary(item.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CallSummaryCard(
    item: CallSummaryEntity,
    onDelete: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val dateLabel = remember(item.timestamp) {
        SimpleDateFormat("dd MMM yyyy • hh:mm a", Locale.getDefault()).format(Date(item.timestamp))
    }

    CyberCommandCard(isHighlighted = item.aiAssisted) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = item.callerLabel,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface
                )
                Text(
                    text = "${item.callerNumberMasked.ifBlank { "No number" }} • ${item.callDirection} • $dateLabel",
                    fontSize = 11.sp,
                    color = colorScheme.onSurfaceVariant
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                CyberBadge(
                    text = if (item.aiAssisted) "AI" else "Manual",
                    color = if (item.aiAssisted) NexorNeonGreen else colorScheme.primary
                )
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete summary", tint = NexorCrimson, modifier = Modifier.size(18.dp))
                }
            }
        }

        if (item.summaryText.isNotBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = item.summaryText,
                fontSize = 12.sp,
                color = colorScheme.onSurfaceVariant
            )
        }
        if (item.notesText.isNotBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = item.notesText,
                fontSize = 13.sp,
                color = colorScheme.onSurface
            )
        }
    }
}
