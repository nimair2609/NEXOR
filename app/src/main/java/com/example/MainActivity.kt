package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.security.configureAppCheck
import com.example.service.NexorVoiceService
import com.example.ui.screens.AssistantScreen
import com.example.ui.screens.CallAssistantSettingsScreen
import com.example.ui.screens.CallSummaryScreen
import com.example.ui.screens.DeviceDiagnosticsScreen
import com.example.ui.screens.MemoryManagerScreen
import com.example.ui.screens.PhoneControlsScreen
import com.example.ui.screens.PrivacyDashboardScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.VoiceAuthScreen
import com.example.ui.screens.WhatsAppHubScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.NexorCrimson
import com.example.ui.theme.NexorNeonGreen
import com.example.ui.viewmodel.NexorViewModel

enum class NexorTab(val label: String, val subtitle: String, val icon: ImageVector) {
    ASSISTANT("NEXOR", "Voice & AI Assistant", Icons.Default.RecordVoiceOver),
    SETTINGS("Settings", "AI Brain, ElevenLabs Voice, Theme", Icons.Default.Settings),
    PHONE_CALLS("Phone & Calls", "Default Dialer & Call Assistant", Icons.Default.PhoneInTalk),
    CONTROLS("Phone Controls", "Apps, Flashlight, Volume, Alarms", Icons.Default.PhoneAndroid),
    WHATSAPP("WhatsApp & Alerts", "Messages & Notification Reader", Icons.AutoMirrored.Filled.Chat),
    MEMORY("Memory Vault", "Encrypted Personal Preferences", Icons.Default.Psychology),
    VOICE_AUTH("Voice Biometrics", "Hey NR Speaker Verification", Icons.Default.Security),
    DIAGNOSTICS("Device Diagnostics", "OPPO CPH2667 Permissions & Health", Icons.Default.CheckCircle)
}

class MainActivity : ComponentActivity() {

    private val viewModel: NexorViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        enableEdgeToEdge()

        setContent {
            val settings by viewModel.settings.collectAsState()

            MyApplicationTheme(darkTheme = settings.darkTheme) {
                MainAppContent(
                    viewModel = viewModel,
                    onStartVoiceService = { startVoiceBackgroundService() }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        configureAppCheck(this, intent)
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshDiagnostics()
        val currentSettings = viewModel.settings.value
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            viewModel.onAudioPermissionGranted()
            if (currentSettings.wakeWordEnabled && !currentSettings.emergencyMicMute) {
                startVoiceBackgroundService()
            }
        }
    }

    private fun startVoiceBackgroundService() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            val serviceIntent = Intent(this, NexorVoiceService::class.java).apply {
                action = NexorVoiceService.ACTION_START
            }
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    startForegroundService(serviceIntent)
                } else {
                    startService(serviceIntent)
                }
            } catch (_: Exception) {
                // Foreground service start restrictions handling
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainAppContent(
    viewModel: NexorViewModel,
    onStartVoiceService: () -> Unit
) {
    var selectedTab by remember { mutableStateOf(NexorTab.ASSISTANT) }
    var showPrivacyDashboard by remember { mutableStateOf(false) }
    var showCallSummaryVault by remember { mutableStateOf(false) }
    var showMenuSheet by remember { mutableStateOf(false) }
    val settings by viewModel.settings.collectAsState()
    val pendingPrompt by viewModel.pendingPermissionPrompt.collectAsState()

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        viewModel.refreshDiagnostics()
        val micGranted = permissions[Manifest.permission.RECORD_AUDIO] == true ||
            viewModel.hasRecordAudioPermission()
        val promptType = pendingPrompt?.permissionType
        if (micGranted) {
            viewModel.onAudioPermissionGranted()
            if (promptType == "WAKE_GUARD_PERMS") {
                viewModel.confirmEnableWakeWordAfterPermission()
                onStartVoiceService()
            }
        }
        viewModel.dismissPermissionPrompt()
    }

    if (!showPrivacyDashboard && (showCallSummaryVault || selectedTab != NexorTab.ASSISTANT)) {
        BackHandler {
            if (showCallSummaryVault) {
                showCallSummaryVault = false
            } else {
                selectedTab = NexorTab.ASSISTANT
            }
        }
    }

    val colorScheme = MaterialTheme.colorScheme

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colorScheme.background)
    ) {
        if (showPrivacyDashboard) {
            PrivacyDashboardScreen(
                viewModel = viewModel,
                onBack = { showPrivacyDashboard = false },
                modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing)
            )
        } else if (selectedTab == NexorTab.ASSISTANT) {
            AssistantScreen(
                viewModel = viewModel,
                onOpenPrivacyDashboard = { showPrivacyDashboard = true },
                onOpenMenu = { showMenuSheet = true }
            )
        } else {
            Scaffold(
                containerColor = colorScheme.background,
                contentWindowInsets = WindowInsets.safeDrawing,
                topBar = {
                    Column {
                        TopAppBar(
                            title = {
                                Column {
                                    Text(
                                        text = if (showCallSummaryVault) "Call Vault" else selectedTab.label,
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = colorScheme.primary
                                    )
                                    Text(
                                        text = if (showCallSummaryVault) "Encrypted On-Device Call Notes" else selectedTab.subtitle,
                                        fontSize = 11.sp,
                                        color = colorScheme.onSurfaceVariant
                                    )
                                }
                            },
                            navigationIcon = {
                                IconButton(
                                    onClick = {
                                        if (showCallSummaryVault) {
                                            showCallSummaryVault = false
                                        } else {
                                            selectedTab = NexorTab.ASSISTANT
                                        }
                                    },
                                    modifier = Modifier.testTag("menu_back_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = "Back",
                                        tint = colorScheme.primary
                                    )
                                }
                            },
                            actions = {
                                IconButton(
                                    onClick = { showMenuSheet = true },
                                    modifier = Modifier.testTag("secondary_menu_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.MoreVert,
                                        contentDescription = "Open NEXOR Menu",
                                        tint = colorScheme.primary
                                    )
                                }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = colorScheme.surface
                            )
                        )
                        HorizontalDivider(color = colorScheme.outline.copy(alpha = 0.6f))
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .background(colorScheme.background)
                ) {
                    if (showCallSummaryVault && selectedTab == NexorTab.PHONE_CALLS) {
                        CallSummaryScreen(viewModel = viewModel)
                    } else {
                        when (selectedTab) {
                            NexorTab.CONTROLS -> PhoneControlsScreen(viewModel = viewModel)
                            NexorTab.WHATSAPP -> WhatsAppHubScreen(viewModel = viewModel)
                            NexorTab.MEMORY -> MemoryManagerScreen(viewModel = viewModel)
                            NexorTab.VOICE_AUTH -> VoiceAuthScreen(viewModel = viewModel)
                            NexorTab.DIAGNOSTICS -> DeviceDiagnosticsScreen(
                                viewModel = viewModel,
                                onOpenPrivacyDashboard = { showPrivacyDashboard = true }
                            )
                            NexorTab.PHONE_CALLS -> CallAssistantSettingsScreen(
                                viewModel = viewModel,
                                onOpenCallSummaries = { showCallSummaryVault = true }
                            )
                            NexorTab.SETTINGS -> SettingsScreen(
                                viewModel = viewModel,
                                onOpenPrivacyDashboard = { showPrivacyDashboard = true },
                                onOpenPhoneCalls = {
                                    showCallSummaryVault = false
                                    selectedTab = NexorTab.PHONE_CALLS
                                }
                            )
                            NexorTab.ASSISTANT -> Unit
                        }
                    }
                }
            }
        }

        if (showMenuSheet) {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { showMenuSheet = false },
                sheetState = sheetState,
                containerColor = colorScheme.surface,
                contentColor = colorScheme.onSurface,
                modifier = Modifier.testTag("nexor_menu_sheet")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "NEXOR MENU",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.primary,
                                letterSpacing = 1.2.sp
                            )
                            Text(
                                text = "NR Group • Settings & Tools",
                                fontSize = 11.sp,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                        Surface(
                            color = colorScheme.primary.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                text = when {
                                    settings.ttsProvider.equals("ELEVENLABS", ignoreCase = true) ->
                                        "Voice: ${settings.elevenLabsVoiceId.take(6)}…"
                                    settings.ttsProvider.equals("SARVAM_TTS", ignoreCase = true) ->
                                        "Sarvam TTS"
                                    else -> "Android TTS"
                                },
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Quick Emergency Mic Switch inside Menu
                    Surface(
                        color = if (settings.emergencyMicMute) NexorCrimson.copy(alpha = 0.12f) else colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(
                            1.dp,
                            if (settings.emergencyMicMute) NexorCrimson.copy(alpha = 0.5f) else colorScheme.outline.copy(alpha = 0.4f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(
                                    imageVector = if (settings.emergencyMicMute) Icons.Default.MicOff else Icons.Default.Mic,
                                    contentDescription = null,
                                    tint = if (settings.emergencyMicMute) NexorCrimson else NexorNeonGreen,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = if (settings.emergencyMicMute) "Microphone Muted" else "Microphone Active",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Emergency audio shutdown switch",
                                        fontSize = 11.sp,
                                        color = colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Switch(
                                checked = !settings.emergencyMicMute,
                                onCheckedChange = { viewModel.onEmergencyMuteTapped() },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = NexorNeonGreen,
                                    checkedTrackColor = NexorNeonGreen.copy(alpha = 0.3f)
                                )
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    HorizontalDivider(color = colorScheme.outline.copy(alpha = 0.25f))
                    Spacer(modifier = Modifier.height(10.dp))

                    val menuTargets = listOf(
                        NexorTab.SETTINGS,
                        NexorTab.PHONE_CALLS,
                        NexorTab.CONTROLS,
                        NexorTab.WHATSAPP,
                        NexorTab.MEMORY,
                        NexorTab.VOICE_AUTH,
                        NexorTab.DIAGNOSTICS
                    )

                    menuTargets.forEach { tab ->
                        MenuSheetItem(
                            icon = tab.icon,
                            title = tab.label,
                            subtitle = tab.subtitle,
                            isSelected = selectedTab == tab && !showPrivacyDashboard && !showCallSummaryVault,
                            testTagName = "menu_item_${tab.name.lowercase()}",
                            onClick = {
                                showPrivacyDashboard = false
                                showCallSummaryVault = false
                                selectedTab = tab
                                showMenuSheet = false
                            }
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                    }

                    MenuSheetItem(
                        icon = Icons.Default.Shield,
                        title = "Privacy & Security Vault",
                        subtitle = "Keystore audit, export, and data deletion",
                        isSelected = showPrivacyDashboard,
                        testTagName = "menu_item_privacy",
                        onClick = {
                            showPrivacyDashboard = true
                            showMenuSheet = false
                        }
                    )

                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }

        pendingPrompt?.let { req ->
            AlertDialog(
                onDismissRequest = { viewModel.dismissPermissionPrompt() },
                title = { Text(req.title, fontWeight = FontWeight.Bold) },
                text = { Text(req.rationale, fontSize = 13.sp, lineHeight = 19.sp) },
                confirmButton = {
                    Button(
                        onClick = {
                            if (req.androidPermissions.isNotEmpty()) {
                                permissionLauncher.launch(req.androidPermissions.toTypedArray())
                            } else {
                                viewModel.dismissPermissionPrompt()
                            }
                        }
                    ) {
                        Text("Continue")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { viewModel.dismissPermissionPrompt() }) {
                        Text("Not Now")
                    }
                }
            )
        }
    }
}

@Composable
private fun MenuSheetItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    isSelected: Boolean,
    testTagName: String,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        color = if (isSelected) colorScheme.primary.copy(alpha = 0.14f) else colorScheme.surfaceVariant.copy(alpha = 0.65f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            1.dp,
            if (isSelected) colorScheme.primary.copy(alpha = 0.55f) else colorScheme.outline.copy(alpha = 0.25f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag(testTagName)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(colorScheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isSelected) colorScheme.primary else colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    fontSize = 11.sp,
                    color = colorScheme.onSurfaceVariant
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
