package com.example.ui.call

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.MainActivity
import com.example.NexorApplication
import com.example.data.repository.NexorSettings
import com.example.data.repository.PhoneContact
import com.example.data.repository.PhoneContactsRecentsRepository
import com.example.data.repository.PhoneRecentCall
import com.example.data.repository.SimSlotOption
import kotlinx.coroutines.launch

class DialerActivity : ComponentActivity() {

    private var initialNumberState = mutableStateOf("")

    companion object {
        const val EXTRA_INITIAL_TAB = "extra_initial_tab"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        extractNumberFromIntent(intent)
        val initialTab = intent?.getIntExtra(EXTRA_INITIAL_TAB, 3) ?: 3

        val app = application as NexorApplication
        val repo = PhoneContactsRecentsRepository(this)

        setContent {
            val scope = rememberCoroutineScope()
            val settings by app.preferencesRepository.settingsFlow.collectAsState(initial = NexorSettings())
            var roleStatus by remember { mutableStateOf(app.dialerRoleManager.getStatus()) }
            var contacts by remember { mutableStateOf<List<PhoneContact>>(emptyList()) }
            var recents by remember { mutableStateOf<List<PhoneRecentCall>>(emptyList()) }
            var simSlots by remember { mutableStateOf<List<SimSlotOption>>(emptyList()) }
            var selectedSimIndex by remember { mutableIntStateOf(0) }
            var hasReadContacts by remember { mutableStateOf(repo.hasReadContacts()) }
            var hasWriteContacts by remember { mutableStateOf(repo.hasWriteContacts()) }
            var hasCallLog by remember { mutableStateOf(repo.hasReadCallLog()) }
            var refreshTick by remember { mutableIntStateOf(0) }

            val roleLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.StartActivityForResult()
            ) {
                roleStatus = app.dialerRoleManager.getStatus()
            }

            val permissionsLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestMultiplePermissions()
            ) {
                hasReadContacts = repo.hasReadContacts()
                hasWriteContacts = repo.hasWriteContacts()
                hasCallLog = repo.hasReadCallLog()
                refreshTick++
            }

            val requestAllPhonePermissions = {
                permissionsLauncher.launch(
                    arrayOf(
                        Manifest.permission.READ_CONTACTS,
                        Manifest.permission.WRITE_CONTACTS,
                        Manifest.permission.READ_CALL_LOG,
                        Manifest.permission.CALL_PHONE,
                        Manifest.permission.READ_PHONE_STATE
                    )
                )
            }

            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        roleStatus = app.dialerRoleManager.getStatus()
                        hasReadContacts = repo.hasReadContacts()
                        hasWriteContacts = repo.hasWriteContacts()
                        hasCallLog = repo.hasReadCallLog()
                        refreshTick++
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            LaunchedEffect(settings.defaultSimSlot) {
                selectedSimIndex = when (settings.defaultSimSlot) {
                    "SIM_2" -> 1
                    else -> 0
                }
            }

            LaunchedEffect(refreshTick, settings.keepCallHistory, settings.showMissedCalls) {
                contacts = repo.loadContacts()
                recents = repo.loadRecentCalls(
                    keepHistory = settings.keepCallHistory,
                    showMissed = settings.showMissedCalls
                )
                simSlots = repo.loadSimSlots()
            }

            val favourites = remember(contacts) { contacts.filter { it.isStarred } }

            NexorPhoneTheme {
                PhoneHubScreen(
                    initialNumber = initialNumberState.value,
                    initialTabIndex = initialTab,
                    isDefaultDialer = roleStatus.isNexorDefaultDialer,
                    settings = settings,
                    contacts = contacts,
                    favourites = favourites,
                    recents = recents,
                    simSlots = simSlots,
                    selectedSimIndex = selectedSimIndex,
                    hasReadContactsPermission = hasReadContacts,
                    hasWriteContactsPermission = hasWriteContacts,
                    hasCallLogPermission = hasCallLog,
                    onSelectSimIndex = { idx -> selectedSimIndex = idx },
                    onPlaceCall = { number, simSlot ->
                        if (settings.vibrateOnCall) {
                            triggerCallHapticPulse(this@DialerActivity)
                        }
                        val (ok, msg) = app.callManager.placeOutgoingCall(number, simSlot?.accountHandle)
                        Toast.makeText(this@DialerActivity, msg, Toast.LENGTH_SHORT).show()
                        if (ok) finish()
                    },
                    onToggleFavourite = { contact, starred ->
                        scope.launch {
                            val ok = repo.setStarred(contact.contactId, starred)
                            if (ok) {
                                refreshTick++
                            } else if (!hasWriteContacts) {
                                requestAllPhonePermissions()
                            } else {
                                Toast.makeText(this@DialerActivity, "Could not update favourite", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    onCreateContact = { name, number ->
                        scope.launch {
                            val ok = repo.createContact(name, number)
                            Toast.makeText(
                                this@DialerActivity,
                                if (ok) "Saved contact $name" else "Contacts write permission required",
                                Toast.LENGTH_SHORT
                            ).show()
                            if (ok) refreshTick++
                        }
                    },
                    onUpdateContact = { contact, newName, newNumber ->
                        scope.launch {
                            val ok = repo.updateContact(contact.contactId, newName, newNumber)
                            Toast.makeText(
                                this@DialerActivity,
                                if (ok) "Updated contact" else "Could not update contact",
                                Toast.LENGTH_SHORT
                            ).show()
                            if (ok) refreshTick++
                        }
                    },
                    onDeleteContact = { contact ->
                        scope.launch {
                            val ok = repo.deleteContact(contact.lookupKey, contact.contactId)
                            Toast.makeText(
                                this@DialerActivity,
                                if (ok) "Deleted ${contact.displayName}" else "Could not delete contact",
                                Toast.LENGTH_SHORT
                            ).show()
                            if (ok) refreshTick++
                        }
                    },
                    onUpdateDefaultSim = { slot ->
                        scope.launch { app.preferencesRepository.updatePhoneSettings(defaultSimSlot = slot) }
                    },
                    onUpdateCallDisplayMode = { mode ->
                        scope.launch { app.preferencesRepository.updatePhoneSettings(callDisplayMode = mode) }
                    },
                    onUpdateContactDisplayMode = { mode ->
                        scope.launch { app.preferencesRepository.updatePhoneSettings(contactDisplayMode = mode) }
                    },
                    onUpdateKeepCallHistory = { keep ->
                        scope.launch { app.preferencesRepository.updatePhoneSettings(keepCallHistory = keep) }
                    },
                    onUpdateShowMissedCalls = { show ->
                        scope.launch { app.preferencesRepository.updatePhoneSettings(showMissedCalls = show) }
                    },
                    onUpdateVibrateOnCall = { vib ->
                        scope.launch { app.preferencesRepository.updatePhoneSettings(vibrateOnCall = vib) }
                    },
                    onRequestDefaultDialer = {
                        val intent = app.dialerRoleManager.createRequestDefaultDialerIntent()
                        if (intent != null) {
                            roleLauncher.launch(intent)
                        } else {
                            startActivity(app.dialerRoleManager.createDefaultAppsSettingsIntent())
                        }
                    },
                    onRequestPermissions = requestAllPhonePermissions,
                    onOpenAiCallSettings = {
                        startActivity(Intent(this@DialerActivity, MainActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        })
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

    @Suppress("DEPRECATION")
    private fun triggerCallHapticPulse(context: Context) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator?.vibrate(VibrationEffect.createOneShot(45L, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                val v = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    v?.vibrate(VibrationEffect.createOneShot(45L, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    v?.vibrate(45L)
                }
            }
        } catch (_: Exception) {
            // Best-effort haptics
        }
    }
}

/**
 * Backward-compatible composable wrapper preserving NEXOR's public Phone Keypad test contract
 * while rendering the upgraded Dark Navy & Electric Blue Phone experience.
 */
@Composable
fun BlackOpsDialerScreen(
    initialNumber: String,
    isNexorDefaultDialer: Boolean,
    onPlaceCall: (String) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val repo = remember(context) { PhoneContactsRecentsRepository(context) }
    var numberInput by remember(initialNumber) { mutableStateOf(initialNumber) }
    var simSlots by remember {
        mutableStateOf(
            listOf(
                SimSlotOption(0, "SIM 1", "Primary SIM"),
                SimSlotOption(1, "SIM 2", "Secondary SIM")
            )
        )
    }
    var selectedSimIndex by remember { mutableIntStateOf(0) }
    var contacts by remember { mutableStateOf<List<PhoneContact>>(emptyList()) }

    LaunchedEffect(Unit) {
        contacts = repo.loadContacts()
        simSlots = repo.loadSimSlots()
    }

    NexorPhoneTheme {
        PhoneHubScreen(
            initialNumber = numberInput,
            initialTabIndex = 3,
            isDefaultDialer = isNexorDefaultDialer,
            settings = NexorSettings(),
            contacts = contacts,
            favourites = contacts.filter { it.isStarred },
            recents = emptyList(),
            simSlots = simSlots,
            selectedSimIndex = selectedSimIndex,
            hasReadContactsPermission = repo.hasReadContacts(),
            hasWriteContactsPermission = repo.hasWriteContacts(),
            hasCallLogPermission = repo.hasReadCallLog(),
            onSelectSimIndex = { selectedSimIndex = it },
            onPlaceCall = { number, _ -> onPlaceCall(number) },
            onToggleFavourite = { _, _ -> },
            onCreateContact = { _, _ -> },
            onUpdateContact = { _, _, _ -> },
            onDeleteContact = { _ -> },
            onUpdateDefaultSim = {},
            onUpdateCallDisplayMode = {},
            onUpdateContactDisplayMode = {},
            onUpdateKeepCallHistory = {},
            onUpdateShowMissedCalls = {},
            onUpdateVibrateOnCall = {},
            onRequestDefaultDialer = {},
            onRequestPermissions = {},
            onOpenAiCallSettings = {},
            onBack = onBack
        )
    }
}
