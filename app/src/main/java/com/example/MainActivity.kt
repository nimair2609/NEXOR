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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.service.NexorVoiceService
import com.example.ui.screens.AssistantScreen
import com.example.ui.screens.DeviceDiagnosticsScreen
import com.example.ui.screens.MemoryManagerScreen
import com.example.ui.screens.PhoneControlsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.VoiceAuthScreen
import com.example.ui.screens.WhatsAppHubScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.NexorCyan
import com.example.ui.theme.NexorObsidian
import com.example.ui.theme.NexorSurfaceCard
import com.example.ui.theme.NexorSurfaceDark
import com.example.ui.theme.NexorTextMuted
import com.example.ui.theme.NexorTextPrimary
import com.example.ui.viewmodel.NexorViewModel

enum class NexorTab(val label: String, val icon: ImageVector) {
    ASSISTANT("NEXOR", Icons.Default.RecordVoiceOver),
    CONTROLS("Controls", Icons.Default.PhoneAndroid),
    WHATSAPP("WhatsApp", Icons.AutoMirrored.Filled.Chat),
    MEMORY("Memory", Icons.Default.Psychology),
    VOICE_AUTH("Voice ID", Icons.Default.Security),
    DIAGNOSTICS("OPPO", Icons.Default.CheckCircle),
    SETTINGS("Settings", Icons.Default.Settings)
}

class MainActivity : ComponentActivity() {

    private val viewModel: NexorViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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

    override fun onResume() {
        super.onResume()
        startVoiceBackgroundService()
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
            } catch (e: Exception) {
                // Foreground service start restrictions handling
            }
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun MainAppContent(
    viewModel: NexorViewModel,
    onStartVoiceService: () -> Unit
) {
    var selectedTab by remember { mutableStateOf(NexorTab.ASSISTANT) }

    // Request necessary runtime permissions
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        viewModel.refreshDiagnostics()
        if (permissions[Manifest.permission.RECORD_AUDIO] == true) {
            onStartVoiceService()
        }
    }

    LaunchedEffect(Unit) {
        val permissions = mutableListOf(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.CALL_PHONE
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        permissionLauncher.launch(permissions.toTypedArray())
    }

    // Android back button handling
    if (selectedTab != NexorTab.ASSISTANT) {
        BackHandler {
            selectedTab = NexorTab.ASSISTANT
        }
    }

    val isImeVisible = WindowInsets.isImeVisible

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing.only(
            androidx.compose.foundation.layout.WindowInsetsSides.Horizontal +
            androidx.compose.foundation.layout.WindowInsetsSides.Top
        ),
        bottomBar = {
            androidx.compose.animation.AnimatedVisibility(
                visible = !isImeVisible,
                enter = androidx.compose.animation.slideInVertically { it },
                exit = androidx.compose.animation.slideOutVertically { it }
            ) {
                NavigationBar(
                    containerColor = NexorSurfaceDark,
                    modifier = Modifier
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .testTag("main_navigation_bar")
                ) {
                    NexorTab.entries.forEach { tab ->
                        val isSelected = selectedTab == tab
                        NavigationBarItem(
                            selected = isSelected,
                            onClick = { selectedTab = tab },
                            icon = {
                                Icon(
                                    imageVector = tab.icon,
                                    contentDescription = tab.label,
                                    modifier = Modifier.size(20.dp)
                                )
                            },
                            label = {
                                Text(
                                    text = tab.label,
                                    fontSize = 10.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                )
                            },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = NexorObsidian,
                                selectedTextColor = NexorCyan,
                                indicatorColor = NexorCyan,
                                unselectedIconColor = NexorTextMuted,
                                unselectedTextColor = NexorTextMuted
                            ),
                            modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(NexorObsidian)
        ) {
            when (selectedTab) {
                NexorTab.ASSISTANT -> AssistantScreen(viewModel = viewModel)
                NexorTab.CONTROLS -> PhoneControlsScreen(viewModel = viewModel)
                NexorTab.WHATSAPP -> WhatsAppHubScreen(viewModel = viewModel)
                NexorTab.MEMORY -> MemoryManagerScreen(viewModel = viewModel)
                NexorTab.VOICE_AUTH -> VoiceAuthScreen(viewModel = viewModel)
                NexorTab.DIAGNOSTICS -> DeviceDiagnosticsScreen(viewModel = viewModel)
                NexorTab.SETTINGS -> SettingsScreen(viewModel = viewModel)
            }
        }
    }
}
