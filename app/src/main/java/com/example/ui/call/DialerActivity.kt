package com.example.ui.call

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import android.os.Bundle
import android.provider.CallLog
import android.provider.ContactsContract
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhoneMissed
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.NexorApplication
import com.example.data.repository.NexorSettings
import com.example.ui.components.CyberBadge
import com.example.ui.components.cyberOutlinedTextFieldColors
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.NexorNeonGreen

val BlackOpsBg = Color(0xFF070B0A)
val BlackOpsSurface = Color(0xFF0F1714)
val ToxicGreen = Color(0xFF00FF66)
val ElectricCyan = Color(0xFF00E5FF)
val MatrixBorder = Color(0xFF1B382B)
val TextMuted = Color(0xFF8FA89B)

data class RecentCallItem(
    val name: String,
    val number: String,
    val type: Int, // 1: Incoming, 2: Outgoing, 3: Missed
    val date: Long,
    val duration: Long
)

data class ContactItem(
    val name: String,
    val number: String,
    val photoUri: String?
)

class DialerActivity : ComponentActivity() {

    private var initialNumberState = mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.BLACK),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.BLACK)
        )
        extractNumberFromIntent(intent)

        val app = application as NexorApplication
        setContent {
            val settings by app.preferencesRepository.settingsFlow.collectAsState(initial = NexorSettings())
            var roleStatus by remember { mutableStateOf(app.dialerRoleManager.getStatus()) }
            val lifecycleOwner = LocalLifecycleOwner.current

            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        roleStatus = app.dialerRoleManager.getStatus()
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            MyApplicationTheme(darkTheme = true) {
                BlackOpsDialerScreen(
                    initialNumber = initialNumberState.value,
                    isNexorDefaultDialer = roleStatus.isNexorDefaultDialer,
                    onPlaceCall = { number ->
                        val (ok, msg) = app.callManager.placeOutgoingCall(number)
                        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                        if (ok) finish()
                    },
                    onBack = { finish() }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractNumberFromIntent(intent)
    }

    private fun extractNumberFromIntent(intent: Intent?) {
        val schemePart = intent?.data?.schemeSpecificPart?.trim().orEmpty()
        if (schemePart.isNotBlank()) {
            initialNumberState.value = schemePart
        }
    }
}

@Composable
fun BlackOpsDialerScreen(
    initialNumber: String,
    isNexorDefaultDialer: Boolean,
    onPlaceCall: (String) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var selectedTab by remember { mutableIntStateOf(2) } // 0: Contacts, 1: Recents, 2: Terminal
    var numberInput by remember(initialNumber) { mutableStateOf(initialNumber) }

    // Load Recents and Contacts if permission granted
    var recentsList by remember { mutableStateOf<List<RecentCallItem>>(emptyList()) }
    var contactsList by remember { mutableStateOf<List<ContactItem>>(emptyList()) }
    var searchQuery by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        // Load Recents
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED) {
            try {
                val cursor = context.contentResolver.query(
                    CallLog.Calls.CONTENT_URI,
                    arrayOf(CallLog.Calls.CACHED_NAME, CallLog.Calls.NUMBER, CallLog.Calls.DATE, CallLog.Calls.TYPE, CallLog.Calls.DURATION),
                    null, null, CallLog.Calls.DEFAULT_SORT_ORDER + " LIMIT 60"
                )
                cursor?.use {
                    val nameIdx = it.getColumnIndex(CallLog.Calls.CACHED_NAME)
                    val numIdx = it.getColumnIndex(CallLog.Calls.NUMBER)
                    val typeIdx = it.getColumnIndex(CallLog.Calls.TYPE)
                    val dateIdx = it.getColumnIndex(CallLog.Calls.DATE)
                    val durIdx = it.getColumnIndex(CallLog.Calls.DURATION)
                    val list = mutableListOf<RecentCallItem>()
                    while (it.moveToNext()) {
                        val name = if (nameIdx >= 0) it.getString(nameIdx) else null
                        val num = if (numIdx >= 0) it.getString(numIdx) else "Unknown"
                        val type = if (typeIdx >= 0) it.getInt(typeIdx) else CallLog.Calls.INCOMING_TYPE
                        val date = if (dateIdx >= 0) it.getLong(dateIdx) else System.currentTimeMillis()
                        val dur = if (durIdx >= 0) it.getLong(durIdx) else 0L
                        list.add(RecentCallItem(name = name ?: num, number = num, type = type, date = date, duration = dur))
                    }
                    recentsList = list
                }
            } catch (_: Exception) {}
        }

        // Load Contacts
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) {
            try {
                val cursor = context.contentResolver.query(
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER, ContactsContract.CommonDataKinds.Phone.PHOTO_URI),
                    null, null, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC LIMIT 100"
                )
                cursor?.use {
                    val nameIdx = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                    val numIdx = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                    val photoIdx = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.PHOTO_URI)
                    val list = mutableListOf<ContactItem>()
                    while (it.moveToNext()) {
                        val name = if (nameIdx >= 0) it.getString(nameIdx) else "Unknown"
                        val num = if (numIdx >= 0) it.getString(numIdx) else ""
                        val photo = if (photoIdx >= 0) it.getString(photoIdx) else null
                        list.add(ContactItem(name = name, number = num, photoUri = photo))
                    }
                    contactsList = list
                }
            } catch (_: Exception) {}
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BlackOpsBg)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .imePadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top Tactical Header
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(ToxicGreen)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "NEXOR // BLACK OPS",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = ToxicGreen,
                            letterSpacing = 1.2.sp
                        )
                    }
                    CyberBadge(
                        text = if (isNexorDefaultDialer) "SYSTEM ONLINE" else "DIALER READY",
                        color = ToxicGreen
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "COMMUNICATION COMMAND CENTRE // 001",
                    fontSize = 10.sp,
                    color = TextMuted,
                    letterSpacing = 0.8.sp
                )
            }

            // Tab Content Area
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
            ) {
                when (selectedTab) {
                    0 -> ContactsTab(
                        contacts = contactsList,
                        searchQuery = searchQuery,
                        onSearchChange = { searchQuery = it },
                        onCallContact = { num -> onPlaceCall(num) }
                    )
                    1 -> RecentsTab(
                        recents = recentsList,
                        onCall = { num -> onPlaceCall(num) }
                    )
                    else -> TerminalTab(
                        numberInput = numberInput,
                        onNumberChange = { numberInput = it },
                        contacts = contactsList,
                        onPlaceCall = { num -> onPlaceCall(num) }
                    )
                }
            }

            // Bottom Navigation Tabs (CONTACTS, RECENTS, TERMINAL) matching user design
            Surface(
                color = BlackOpsSurface,
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(1.dp, MatrixBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                TabRow(
                    selectedTabIndex = selectedTab,
                    containerColor = Color.Transparent,
                    contentColor = ToxicGreen,
                    indicator = { tabPositions ->
                        TabRowDefaults.SecondaryIndicator(
                            modifier = Modifier.tabIndicatorOffset(tabPositions[selectedTab]),
                            height = 2.dp,
                            color = ToxicGreen
                        )
                    },
                    divider = {}
                ) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        icon = { Icon(Icons.Default.Contacts, contentDescription = "Contacts", tint = if (selectedTab == 0) ToxicGreen else TextMuted, modifier = Modifier.size(18.dp)) },
                        text = { Text("CONTACTS", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = if (selectedTab == 0) ToxicGreen else TextMuted) },
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("tab_contacts")
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        icon = { Icon(Icons.Default.History, contentDescription = "Recents", tint = if (selectedTab == 1) ToxicGreen else TextMuted, modifier = Modifier.size(18.dp)) },
                        text = { Text("RECENTS", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = if (selectedTab == 1) ToxicGreen else TextMuted) },
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("tab_recents")
                    )
                    Tab(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        icon = { Icon(Icons.Default.Dialpad, contentDescription = "Terminal", tint = if (selectedTab == 2) ToxicGreen else TextMuted, modifier = Modifier.size(18.dp)) },
                        text = { Text("TERMINAL", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = if (selectedTab == 2) ToxicGreen else TextMuted) },
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("tab_terminal")
                    )
                }
            }
        }
    }
}

@Composable
private fun TerminalTab(
    numberInput: String,
    onNumberChange: (String) -> Unit,
    contacts: List<ContactItem>,
    onPlaceCall: (String) -> Unit
) {
    val context = LocalContext.current
    val matchedContact = remember(numberInput, contacts) {
        if (numberInput.isBlank()) null
        else contacts.firstOrNull { it.number.contains(numberInput, ignoreCase = true) }
    }

    // Radar pulse animation
    val infiniteTransition = rememberInfiniteTransition(label = "radar")
    val radarAlpha by infiniteTransition.animateFloat(
        initialValue = 0.2f,
        targetValue = 0.9f,
        animationSpec = infiniteRepeatable(animation = tween(1500), repeatMode = RepeatMode.Reverse),
        label = "radarAlpha"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Comm Link Card with Radar & Number Display
        Surface(
            color = BlackOpsSurface,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, MatrixBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier.size(36.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        drawCircle(color = ToxicGreen.copy(alpha = radarAlpha), radius = size.minDimension / 2f, style = Stroke(width = 1.5.dp.toPx()))
                        drawCircle(color = ElectricCyan.copy(alpha = 0.4f), radius = size.minDimension / 3f, style = Stroke(width = 1.dp.toPx()))
                    }
                    Icon(Icons.Default.Call, contentDescription = null, tint = ToxicGreen, modifier = Modifier.size(16.dp))
                }

                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = matchedContact?.name ?: "COMM LINK",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    letterSpacing = 1.sp
                )
                Text(
                    text = if (matchedContact != null) matchedContact.number else "READY FOR CONNECTION",
                    fontSize = 11.sp,
                    color = ElectricCyan,
                    letterSpacing = 0.6.sp
                )

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = if (numberInput.isBlank()) "+91 XXXXX XXXXX" else numberInput,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = ToxicGreen,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("terminal_number_display")
                    )
                    if (numberInput.isNotEmpty()) {
                        Spacer(modifier = Modifier.width(8.dp))
                        IconButton(
                            onClick = { onNumberChange(numberInput.dropLast(1)) },
                            modifier = Modifier.size(32.dp).testTag("terminal_backspace")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Backspace, contentDescription = "Backspace", tint = TextMuted, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Numeric Keypad
        val dialRows = listOf(
            listOf("1", "2", "3"),
            listOf("4", "5", "6"),
            listOf("7", "8", "9"),
            listOf("*", "0", "#")
        )
        dialRows.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                row.forEach { key ->
                    Surface(
                        color = BlackOpsSurface,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, MatrixBorder),
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .clickable { onNumberChange(numberInput + key) }
                            .testTag("keypad_$key")
                    ) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = key,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                color = ToxicGreen
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }

        Spacer(modifier = Modifier.height(4.dp))

        // Initiate Call Button (Toxic Green)
        Button(
            onClick = {
                if (numberInput.isBlank()) {
                    Toast.makeText(context, "Enter tactical frequency / number", Toast.LENGTH_SHORT).show()
                } else {
                    onPlaceCall(numberInput)
                }
            },
            colors = ButtonDefaults.buttonColors(containerColor = ToxicGreen, contentColor = Color.Black),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .testTag("initiate_call_button")
        ) {
            Icon(Icons.Default.Call, contentDescription = "Call", modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(10.dp))
            Text("INITIATE CALL", fontSize = 16.sp, fontWeight = FontWeight.Black, letterSpacing = 1.2.sp)
        }
    }
}

@Composable
private fun RecentsTab(
    recents: List<RecentCallItem>,
    onCall: (String) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Text(
            text = "RECENT COMMUNICATIONS (${recents.size})",
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = ElectricCyan,
            letterSpacing = 1.sp
        )
        Spacer(modifier = Modifier.height(8.dp))

        if (recents.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No recent call signals intercepted.", fontSize = 12.sp, color = TextMuted)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(recents) { item ->
                    Surface(
                        color = BlackOpsSurface,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MatrixBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onCall(item.number) }
                            .testTag("recent_item_${item.number}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(
                                    imageVector = when (item.type) {
                                        CallLog.Calls.MISSED_TYPE -> Icons.Default.PhoneMissed
                                        else -> Icons.Default.Call
                                    },
                                    contentDescription = null,
                                    tint = if (item.type == CallLog.Calls.MISSED_TYPE) Color(0xFFFF4444) else ToxicGreen,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = item.name,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                    Text(
                                        text = item.number,
                                        fontSize = 11.sp,
                                        color = TextMuted
                                    )
                                }
                            }
                            Icon(
                                imageVector = Icons.Default.Call,
                                contentDescription = "Call",
                                tint = ToxicGreen,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ContactsTab(
    contacts: List<ContactItem>,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    onCallContact: (String) -> Unit
) {
    val filtered = remember(contacts, searchQuery) {
        if (searchQuery.isBlank()) contacts
        else contacts.filter {
            it.name.contains(searchQuery, ignoreCase = true) || it.number.contains(searchQuery)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchChange,
            placeholder = { Text("Search tactical contacts…", fontSize = 13.sp, color = TextMuted) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = ToxicGreen) },
            singleLine = true,
            colors = cyberOutlinedTextFieldColors(),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().testTag("contacts_search_input")
        )

        Spacer(modifier = Modifier.height(10.dp))

        if (filtered.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No matching contacts found.", fontSize = 12.sp, color = TextMuted)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filtered) { contact ->
                    Surface(
                        color = BlackOpsSurface,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MatrixBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { if (contact.number.isNotBlank()) onCallContact(contact.number) }
                            .testTag("contact_item_${contact.name}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Surface(
                                    color = ToxicGreen.copy(alpha = 0.12f),
                                    shape = CircleShape,
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.Default.Person, contentDescription = null, tint = ToxicGreen, modifier = Modifier.size(18.dp))
                                    }
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = contact.name,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                    Text(
                                        text = contact.number.ifBlank { "No number assigned" },
                                        fontSize = 11.sp,
                                        color = TextMuted
                                    )
                                }
                            }
                            if (contact.number.isNotBlank()) {
                                Icon(
                                    imageVector = Icons.Default.Call,
                                    contentDescription = "Call",
                                    tint = ToxicGreen,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
