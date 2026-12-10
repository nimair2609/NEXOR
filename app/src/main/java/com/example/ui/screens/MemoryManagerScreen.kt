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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Restore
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
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.entity.MemoryEntity
import com.example.data.local.entity.NoteEntity
import com.example.data.repository.MemoryRepository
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

@Composable
fun MemoryManagerScreen(
    viewModel: NexorViewModel,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current

    val memories by viewModel.personalMemories.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val notes by viewModel.allNotes.collectAsState()
    val backupRestoreStatus by viewModel.backupRestoreStatus.collectAsState()

    val regularNotes = remember(notes) { notes.filter { !it.tag.startsWith("TASK_") } }
    val taskNotes = remember(notes) { notes.filter { it.tag.startsWith("TASK_") } }
    val pendingTasks = remember(taskNotes) { taskNotes.filter { it.tag != "TASK_DONE" } }

    var selectedTab by remember { mutableIntStateOf(0) } // 0: Memories, 1: Notes, 2: Tasks & Planner, 3: Backup & Restore

    var selectedMemoryTier by remember { mutableStateOf("ALL") }
    val filteredMemories = remember(memories, selectedMemoryTier) {
        if (selectedMemoryTier == "ALL") {
            memories
        } else {
            memories.filter { it.category.equals(selectedMemoryTier, ignoreCase = true) }
        }
    }

    var showAddMemoryDialog by remember { mutableStateOf(false) }
    var newMemoryTitle by remember { mutableStateOf("") }
    var newMemoryContent by remember { mutableStateOf("") }
    var newMemoryCategory by remember { mutableStateOf("PERMANENT") }

    var editingMemory by remember { mutableStateOf<MemoryEntity?>(null) }
    var editMemoryTitle by remember { mutableStateOf("") }
    var editMemoryContent by remember { mutableStateOf("") }
    var editMemoryCategory by remember { mutableStateOf("PERMANENT") }
    var showClearAllMemoriesConfirm by remember { mutableStateOf(false) }

    var showAddNoteDialog by remember { mutableStateOf(false) }
    var newNoteTitle by remember { mutableStateOf("") }
    var newNoteContent by remember { mutableStateOf("") }
    var newNoteTag by remember { mutableStateOf("GENERAL") }

    var showAddTaskDialog by remember { mutableStateOf(false) }
    var newTaskTitle by remember { mutableStateOf("") }
    var newTaskDeadline by remember { mutableStateOf("") }
    var newTaskPriority by remember { mutableStateOf("MEDIUM") }

    var importJsonInput by remember { mutableStateOf("") }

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
            // Top Header (Borderless)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        imageVector = Icons.Default.Psychology,
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "DATA & PLANNER",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onBackground,
                            letterSpacing = 1.sp
                        )
                        Text(
                            text = "Personal memories, smart notes & task planner",
                            fontSize = 12.sp,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Borderless Navigation Tabs (Memories / Notes / Tasks & Planner / Backup & Restore)
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = Color.Transparent,
                contentColor = colorScheme.primary,
                divider = { CyberHorizontalDivider() },
                indicator = { tabPositions ->
                    TabRowDefaults.SecondaryIndicator(
                        modifier = Modifier.tabIndicatorOffset(tabPositions[selectedTab]),
                        color = colorScheme.primary
                    )
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("Memories (${memories.size})", fontSize = 10.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, fontWeight = if (selectedTab == 0) FontWeight.Bold else FontWeight.Normal) },
                    icon = { Icon(Icons.Default.Psychology, contentDescription = null, modifier = Modifier.size(15.dp)) }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Notes (${regularNotes.size})", fontSize = 10.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, fontWeight = if (selectedTab == 1) FontWeight.Bold else FontWeight.Normal) },
                    icon = { Icon(Icons.Default.EditNote, contentDescription = null, modifier = Modifier.size(15.dp)) }
                )
                Tab(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    text = { Text("Tasks (${pendingTasks.size})", fontSize = 10.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, fontWeight = if (selectedTab == 2) FontWeight.Bold else FontWeight.Normal) },
                    icon = { Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(15.dp)) }
                )
                Tab(
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    text = { Text("Backup", fontSize = 10.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, fontWeight = if (selectedTab == 3) FontWeight.Bold else FontWeight.Normal) },
                    icon = { Icon(Icons.Default.Backup, contentDescription = null, modifier = Modifier.size(15.dp)) }
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

        // Tab Content
        when (selectedTab) {
            0 -> {
                // TAB 0: MEMORIES
                CyberCommandCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = "Memory & Context Retention",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.onSurface
                            )
                            Text(
                                text = "Toggle context memory or clear stored entries. Private WhatsApp chats are never auto-saved.",
                                fontSize = 11.sp,
                                color = colorScheme.onSurfaceVariant,
                                lineHeight = 15.sp
                            )
                        }
                        Switch(
                            checked = settings.conversationMemoryEnabled,
                            onCheckedChange = { viewModel.updateConversationMemoryEnabled(it) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = colorScheme.onPrimary,
                                checkedTrackColor = colorScheme.primary
                            ),
                            modifier = Modifier.testTag("memory_enabled_switch")
                        )
                    }
                    if (memories.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = { showClearAllMemoriesConfirm = true },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = NexorCrimson),
                            border = BorderStroke(1.dp, NexorCrimson.copy(alpha = 0.55f)),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 42.dp)
                                .testTag("clear_all_memories_button")
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Clear All Memories (${memories.size})", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = "Assistant Memory Tiers",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.primary
                        )
                        Text(
                            text = "Permanent identity, goals, working context & knowledge",
                            fontSize = 11.sp,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                    Button(
                        onClick = {
                            newMemoryCategory = if (selectedMemoryTier != "ALL") selectedMemoryTier else "PERMANENT"
                            showAddMemoryDialog = true
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = colorScheme.primary, contentColor = colorScheme.onPrimary),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.heightIn(min = 48.dp).testTag("add_memory_button")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Add", modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Add Memory", fontSize = 12.sp, fontWeight = FontWeight.Bold, softWrap = false)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Tier Filter Chips
                val tiers = listOf(
                    "ALL" to "All (${memories.size})",
                    MemoryRepository.CATEGORY_PERMANENT to "Permanent (${memories.count { it.category.equals(MemoryRepository.CATEGORY_PERMANENT, true) }})",
                    MemoryRepository.CATEGORY_GOALS to "Goals (${memories.count { it.category.equals(MemoryRepository.CATEGORY_GOALS, true) }})",
                    MemoryRepository.CATEGORY_WORKING to "Working (${memories.count { it.category.equals(MemoryRepository.CATEGORY_WORKING, true) }})",
                    MemoryRepository.CATEGORY_KNOWLEDGE to "Knowledge (${memories.count { it.category.equals(MemoryRepository.CATEGORY_KNOWLEDGE, true) }})"
                )

                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(tiers) { (tierKey, tierLabel) ->
                        val isSelected = selectedMemoryTier.equals(tierKey, ignoreCase = true)
                        val chipColor = when (tierKey) {
                            MemoryRepository.CATEGORY_PERMANENT -> colorScheme.primary
                            MemoryRepository.CATEGORY_GOALS -> NexorEmerald
                            MemoryRepository.CATEGORY_WORKING -> NexorAmber
                            MemoryRepository.CATEGORY_KNOWLEDGE -> NexorNeonGreen
                            else -> NexorEmerald
                        }
                        Surface(
                            color = if (isSelected) chipColor.copy(alpha = 0.22f) else colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(
                                1.dp,
                                if (isSelected) chipColor else colorScheme.outline.copy(alpha = 0.5f)
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { selectedMemoryTier = tierKey }
                        ) {
                            Text(
                                text = tierLabel,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                fontSize = 11.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                color = if (isSelected) chipColor else colorScheme.onSurfaceVariant,
                                softWrap = false
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (filteredMemories.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (memories.isEmpty()) {
                                "No personal memories stored.\nAdd memories to teach NEXOR personal facts."
                            } else {
                                "No memories found in tier '$selectedMemoryTier'.\nSelect 'All' or add a new entry for this tier."
                            },
                            color = colorScheme.onSurfaceVariant,
                            fontSize = 13.sp,
                            lineHeight = 20.sp,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(filteredMemories) { mem ->
                            MemoryItemCard(
                                memory = mem,
                                onEdit = {
                                    editingMemory = mem
                                    editMemoryTitle = mem.title
                                    editMemoryContent = mem.content
                                    editMemoryCategory = mem.category
                                },
                                onDelete = { viewModel.deleteMemory(mem) }
                            )
                        }
                    }
                }
            }

            1 -> {
                // TAB 1: NOTES & REMINDERS
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Offline Voice & Text Notes",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.primary
                    )
                    Button(
                        onClick = { showAddNoteDialog = true },
                        colors = ButtonDefaults.buttonColors(containerColor = colorScheme.primary, contentColor = colorScheme.onPrimary),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag("add_note_button")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Add", modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("New Note", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                if (regularNotes.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No notes saved yet.\nSay \"Hey NR, take a note: buy groceries\" or tap New Note.",
                            color = colorScheme.onSurfaceVariant,
                            fontSize = 13.sp,
                            lineHeight = 20.sp
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(regularNotes) { note ->
                            NoteItemCard(
                                note = note,
                                onConvertToTask = {
                                    viewModel.convertNoteToTask(note, deadline = "Today", priority = "MEDIUM")
                                    Toast.makeText(context, "Note converted to Task!", Toast.LENGTH_SHORT).show()
                                },
                                onDelete = { viewModel.deleteNote(note) }
                            )
                        }
                    }
                }
            }

            2 -> {
                // TAB 2: TASKS & PLANNER
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Action Items & Daily Planner",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.primary
                        )
                        Text(
                            text = "${pendingTasks.size} pending • ${taskNotes.size - pendingTasks.size} completed",
                            fontSize = 11.sp,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                    Button(
                        onClick = { showAddTaskDialog = true },
                        colors = ButtonDefaults.buttonColors(containerColor = colorScheme.primary, contentColor = colorScheme.onPrimary),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag("add_task_button")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Add Task", modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("New Task", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                if (taskNotes.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No tasks planned.\nSay \"Hey NR, create task finalize presentation by tomorrow\" or tap New Task.",
                            color = colorScheme.onSurfaceVariant,
                            fontSize = 13.sp,
                            lineHeight = 20.sp
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(taskNotes) { taskNote ->
                            TaskItemCard(
                                task = taskNote,
                                onToggleCompletion = { viewModel.toggleTaskCompletion(taskNote) },
                                onDelete = { viewModel.deleteNote(taskNote) }
                            )
                        }
                    }
                }
            }

            3 -> {
                // TAB 3: BACKUP & RESTORE (Borderless)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                ) {
                    CyberCommandCard {
                        CyberSectionHeader(
                            title = "SECURE JSON EXPORT",
                            icon = Icons.Default.Backup
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Export all personal memories, notes, and assistant records into a portable, schema-validated JSON format for offline safe keeping or phone migration.",
                            fontSize = 12.sp,
                            color = colorScheme.onSurfaceVariant,
                            lineHeight = 18.sp
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = {
                                viewModel.exportBackupJson { jsonString ->
                                    clipboardManager.setText(AnnotatedString(jsonString))
                                    Toast.makeText(context, "Full Backup copied to clipboard!", Toast.LENGTH_LONG).show()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = colorScheme.primary, contentColor = colorScheme.onPrimary),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("export_backup_button")
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Export & Copy Backup JSON", fontWeight = FontWeight.Bold)
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    CyberCommandCard(showBottomDivider = false) {
                        CyberSectionHeader(
                            title = "RESTORE FROM JSON BACKUP",
                            icon = Icons.Default.Restore
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Paste a previously exported NEXOR backup JSON to restore memories and notes onto this device without erasing other existing records.",
                            fontSize = 12.sp,
                            color = colorScheme.onSurfaceVariant,
                            lineHeight = 18.sp
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedTextField(
                            value = importJsonInput,
                            onValueChange = { importJsonInput = it },
                            placeholder = { Text("Paste {\"app\": \"NEXOR\", ...} JSON here", fontSize = 12.sp, color = colorScheme.onSurfaceVariant) },
                            minLines = 4,
                            maxLines = 8,
                            colors = tfColors,
                            modifier = Modifier.fillMaxWidth().testTag("import_json_input")
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = {
                                if (importJsonInput.isNotBlank()) {
                                    viewModel.importBackupJson(importJsonInput) { success, msg ->
                                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                        if (success) importJsonInput = ""
                                    }
                                } else {
                                    Toast.makeText(context, "Please paste JSON backup first", Toast.LENGTH_SHORT).show()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = NexorNeonGreen, contentColor = colorScheme.onPrimary),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("restore_backup_button")
                        ) {
                            Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Verify & Restore Data", fontWeight = FontWeight.Bold)
                        }
                        if (backupRestoreStatus != null) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = backupRestoreStatus ?: "",
                                fontSize = 12.sp,
                                color = colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
        }
    }

    // Add Memory Dialog
    if (showAddMemoryDialog) {
        AlertDialog(
            onDismissRequest = { showAddMemoryDialog = false },
            containerColor = colorScheme.surface,
            title = { Text("Add Personal Memory", color = colorScheme.primary, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    OutlinedTextField(
                        value = newMemoryTitle,
                        onValueChange = { newMemoryTitle = it },
                        label = { Text("Title") },
                        singleLine = true,
                        colors = tfColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Tier Preset:",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            MemoryRepository.CATEGORY_PERMANENT to colorScheme.primary,
                            MemoryRepository.CATEGORY_GOALS to NexorEmerald,
                            MemoryRepository.CATEGORY_WORKING to NexorAmber,
                            MemoryRepository.CATEGORY_KNOWLEDGE to NexorNeonGreen
                        ).forEach { (tier, color) ->
                            val isSel = newMemoryCategory.equals(tier, ignoreCase = true)
                            Surface(
                                color = if (isSel) color.copy(alpha = 0.25f) else colorScheme.surface,
                                shape = RoundedCornerShape(8.dp),
                                border = androidx.compose.foundation.BorderStroke(1.dp, if (isSel) color else colorScheme.outline.copy(alpha = 0.5f)),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { newMemoryCategory = tier }
                            ) {
                                Text(
                                    text = tier,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSel) color else colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = newMemoryCategory,
                        onValueChange = { newMemoryCategory = it },
                        label = { Text("Category Tag") },
                        singleLine = true,
                        colors = tfColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = newMemoryContent,
                        onValueChange = { newMemoryContent = it },
                        label = { Text("Content / Knowledge") },
                        minLines = 3,
                        colors = tfColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newMemoryTitle.isNotBlank() && newMemoryContent.isNotBlank()) {
                            viewModel.addMemory(newMemoryCategory, newMemoryTitle, newMemoryContent)
                            newMemoryTitle = ""
                            newMemoryContent = ""
                            showAddMemoryDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colorScheme.primary, contentColor = colorScheme.onPrimary)
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddMemoryDialog = false }) {
                    Text("Cancel", color = colorScheme.onSurfaceVariant)
                }
            }
        )
    }

    // Edit Memory Dialog
    val activeEdit = editingMemory
    if (activeEdit != null) {
        AlertDialog(
            onDismissRequest = { editingMemory = null },
            containerColor = colorScheme.surface,
            title = { Text("Edit Memory", color = colorScheme.primary, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    OutlinedTextField(
                        value = editMemoryTitle,
                        onValueChange = { editMemoryTitle = it },
                        label = { Text("Title") },
                        singleLine = true,
                        colors = tfColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = editMemoryCategory,
                        onValueChange = { editMemoryCategory = it },
                        label = { Text("Category Tag") },
                        singleLine = true,
                        colors = tfColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = editMemoryContent,
                        onValueChange = { editMemoryContent = it },
                        label = { Text("Content") },
                        minLines = 3,
                        colors = tfColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (editMemoryTitle.isNotBlank() && editMemoryContent.isNotBlank()) {
                            viewModel.updateMemory(
                                activeEdit.copy(
                                    category = editMemoryCategory.trim().ifBlank { MemoryRepository.CATEGORY_PERMANENT },
                                    title = editMemoryTitle.trim(),
                                    content = editMemoryContent.trim(),
                                    timestamp = System.currentTimeMillis()
                                )
                            )
                            editingMemory = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colorScheme.primary, contentColor = colorScheme.onPrimary)
                ) {
                    Text("Update")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingMemory = null }) {
                    Text("Cancel", color = colorScheme.onSurfaceVariant)
                }
            }
        )
    }

    if (showClearAllMemoriesConfirm) {
        AlertDialog(
            onDismissRequest = { showClearAllMemoriesConfirm = false },
            containerColor = colorScheme.surface,
            title = { Text("Clear All Memories?", color = NexorCrimson, fontWeight = FontWeight.Bold) },
            text = { Text("This deletes all saved memory entries from your device. This action cannot be undone.") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.clearAllMemories()
                        showClearAllMemoriesConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NexorCrimson, contentColor = colorScheme.onPrimary)
                ) {
                    Text("Clear All")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearAllMemoriesConfirm = false }) {
                    Text("Cancel", color = colorScheme.onSurfaceVariant)
                }
            }
        )
    }

    // Add Note Dialog
    if (showAddNoteDialog) {
        AlertDialog(
            onDismissRequest = { showAddNoteDialog = false },
            containerColor = colorScheme.surface,
            title = { Text("Create Note or Reminder", color = colorScheme.primary, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    OutlinedTextField(
                        value = newNoteTitle,
                        onValueChange = { newNoteTitle = it },
                        label = { Text("Title") },
                        singleLine = true,
                        colors = tfColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = newNoteTag,
                        onValueChange = { newNoteTag = it },
                        label = { Text("Tag (e.g. GENERAL, WORK, REMINDER)") },
                        singleLine = true,
                        colors = tfColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = newNoteContent,
                        onValueChange = { newNoteContent = it },
                        label = { Text("Note Content") },
                        minLines = 3,
                        colors = tfColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newNoteContent.isNotBlank()) {
                            val title = if (newNoteTitle.isBlank()) newNoteContent.take(25) else newNoteTitle
                            viewModel.addNote(title, newNoteContent, newNoteTag)
                            newNoteTitle = ""
                            newNoteContent = ""
                            showAddNoteDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colorScheme.primary, contentColor = colorScheme.onPrimary)
                ) {
                    Text("Save Note")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddNoteDialog = false }) {
                    Text("Cancel", color = colorScheme.onSurfaceVariant)
                }
            }
        )
    }

    // Add Task Dialog
    if (showAddTaskDialog) {
        AlertDialog(
            onDismissRequest = { showAddTaskDialog = false },
            containerColor = colorScheme.surface,
            title = { Text("Create New Task & Plan", color = colorScheme.primary, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    OutlinedTextField(
                        value = newTaskTitle,
                        onValueChange = { newTaskTitle = it },
                        label = { Text("Task Title / Objective") },
                        singleLine = true,
                        colors = tfColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = newTaskDeadline,
                        onValueChange = { newTaskDeadline = it },
                        label = { Text("Deadline (e.g. Today 5 PM, Friday)") },
                        singleLine = true,
                        colors = tfColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Priority Level", fontSize = 12.sp, color = colorScheme.onSurfaceVariant)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("HIGH", "MEDIUM", "LOW").forEach { priority ->
                            val isSelected = newTaskPriority == priority
                            val chipColor = when (priority) {
                                "HIGH" -> NexorCrimson
                                "MEDIUM" -> NexorAmber
                                else -> NexorNeonGreen
                            }
                            Surface(
                                color = if (isSelected) chipColor.copy(alpha = 0.25f) else colorScheme.surfaceVariant,
                                border = BorderStroke(
                                    1.dp,
                                    if (isSelected) chipColor else colorScheme.outline.copy(alpha = 0.5f)
                                ),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { newTaskPriority = priority }
                            ) {
                                Text(
                                    text = priority,
                                    color = if (isSelected) chipColor else colorScheme.onSurfaceVariant,
                                    fontSize = 12.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    modifier = Modifier.padding(vertical = 8.dp),
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newTaskTitle.isNotBlank()) {
                            viewModel.saveTask(newTaskTitle, newTaskDeadline, newTaskPriority)
                            newTaskTitle = ""
                            newTaskDeadline = ""
                            newTaskPriority = "MEDIUM"
                            showAddTaskDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colorScheme.primary, contentColor = colorScheme.onPrimary)
                ) {
                    Text("Create Task")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddTaskDialog = false }) {
                    Text("Cancel", color = colorScheme.onSurfaceVariant)
                }
            }
        )
    }
}

@Composable
fun MemoryItemCard(
    memory: MemoryEntity,
    onEdit: () -> Unit = {},
    onDelete: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    CyberCommandCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                val tierBadgeColor = when {
                    memory.category.equals(MemoryRepository.CATEGORY_PERMANENT, ignoreCase = true) -> colorScheme.primary
                    memory.category.equals(MemoryRepository.CATEGORY_GOALS, ignoreCase = true) -> NexorEmerald
                    memory.category.equals(MemoryRepository.CATEGORY_WORKING, ignoreCase = true) -> NexorAmber
                    memory.category.equals(MemoryRepository.CATEGORY_KNOWLEDGE, ignoreCase = true) -> NexorNeonGreen
                    else -> NexorEmerald
                }
                CyberBadge(
                    text = memory.category.uppercase(),
                    color = tierBadgeColor
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = memory.title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = memory.content,
                    fontSize = 13.sp,
                    color = colorScheme.onSurfaceVariant,
                    lineHeight = 18.sp
                )
            }
            Row {
                IconButton(
                    onClick = onEdit,
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("edit_memory_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = "Edit Memory",
                        tint = colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(onClick = onDelete, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "Delete",
                        tint = NexorCrimson.copy(alpha = 0.8f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun NoteItemCard(
    note: NoteEntity,
    onConvertToTask: () -> Unit,
    onDelete: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val dateStr = remember(note.timestamp) {
        SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()).format(Date(note.timestamp))
    }

    CyberCommandCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CyberBadge(text = note.tag.uppercase(), color = NexorNeonGreen)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = dateStr,
                        fontSize = 11.sp,
                        color = colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = note.title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = note.content,
                    fontSize = 13.sp,
                    color = colorScheme.onSurfaceVariant,
                    lineHeight = 18.sp
                )
            }
            IconButton(onClick = onDelete, modifier = Modifier.minimumInteractiveComponentSize()) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = "Delete Note",
                    tint = NexorCrimson.copy(alpha = 0.8f),
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            OutlinedButton(
                onClick = onConvertToTask,
                border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.6f)),
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = colorScheme.primary)
            ) {
                Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Convert to Task", fontSize = 11.sp)
            }
        }
    }
}

@Composable
fun TaskItemCard(
    task: NoteEntity,
    onToggleCompletion: () -> Unit,
    onDelete: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDone = task.tag == "TASK_DONE"
    val priority = when {
        task.tag.contains("HIGH") -> "HIGH"
        task.tag.contains("LOW") -> "LOW"
        else -> "MEDIUM"
    }
    val priorityColor = when (priority) {
        "HIGH" -> NexorCrimson
        "MEDIUM" -> NexorAmber
        else -> NexorNeonGreen
    }

    CyberCommandCard(
        isHighlighted = !isDone && priority == "HIGH",
        accentColor = priorityColor
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onToggleCompletion() }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(
                onClick = onToggleCompletion,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(
                    imageVector = if (isDone) Icons.Default.CheckCircle else Icons.Default.Check,
                    contentDescription = if (isDone) "Completed" else "Mark Complete",
                    tint = if (isDone) NexorNeonGreen else colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
            }

            Spacer(modifier = Modifier.width(4.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CyberBadge(
                        text = if (isDone) "COMPLETED" else "$priority PRIORITY",
                        color = if (isDone) colorScheme.onSurfaceVariant else priorityColor
                    )
                    if (task.content.isNotBlank()) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = task.content,
                            fontSize = 11.sp,
                            color = colorScheme.primary
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = task.title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isDone) colorScheme.onSurfaceVariant else colorScheme.onSurface,
                    style = if (isDone) androidx.compose.ui.text.TextStyle(
                        textDecoration = androidx.compose.ui.text.style.TextDecoration.LineThrough
                    ) else androidx.compose.ui.text.TextStyle()
                )
            }

            IconButton(onClick = onDelete, modifier = Modifier.minimumInteractiveComponentSize()) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = "Delete Task",
                    tint = NexorCrimson.copy(alpha = 0.8f),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
