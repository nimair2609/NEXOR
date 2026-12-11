package com.example.ui.call

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.repository.NexorSettings
import com.example.data.repository.PhoneContact
import com.example.data.repository.PhoneRecentCall
import com.example.data.repository.SimSlotOption

private data class PhoneNavTab(
    val index: Int,
    val label: String,
    val tag: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector
)

@Composable
fun PhoneHubScreen(
    initialNumber: String,
    initialTabIndex: Int = 3,
    isDefaultDialer: Boolean,
    settings: NexorSettings,
    contacts: List<PhoneContact>,
    favourites: List<PhoneContact>,
    recents: List<PhoneRecentCall>,
    simSlots: List<SimSlotOption>,
    selectedSimIndex: Int,
    hasReadContactsPermission: Boolean,
    hasWriteContactsPermission: Boolean,
    hasCallLogPermission: Boolean,
    onSelectSimIndex: (Int) -> Unit,
    onPlaceCall: (String, SimSlotOption?) -> Unit,
    onToggleFavourite: (PhoneContact, Boolean) -> Unit,
    onCreateContact: (String, String) -> Unit,
    onUpdateContact: (PhoneContact, String, String) -> Unit,
    onDeleteContact: (PhoneContact) -> Unit,
    onUpdateDefaultSim: (String) -> Unit,
    onUpdateCallDisplayMode: (String) -> Unit,
    onUpdateContactDisplayMode: (String) -> Unit,
    onUpdateKeepCallHistory: (Boolean) -> Unit,
    onUpdateShowMissedCalls: (Boolean) -> Unit,
    onUpdateVibrateOnCall: (Boolean) -> Unit,
    onRequestDefaultDialer: () -> Unit,
    onRequestPermissions: () -> Unit,
    onOpenAiCallSettings: () -> Unit,
    onBack: () -> Unit,
    quickCallCandidate: QuickCallCandidate? = null,
    onDismissQuickCall: () -> Unit = {}
) {
    var selectedTab by remember { mutableIntStateOf(initialTabIndex.coerceIn(0, 4)) }
    var numberInput by remember(initialNumber) { mutableStateOf(initialNumber) }
    var prefillSaveNumber by remember { mutableStateOf<String?>(null) }
    var localQuickCandidate by remember(quickCallCandidate) { mutableStateOf(quickCallCandidate) }

    val activeSimSlot = remember(simSlots, selectedSimIndex) {
        simSlots.firstOrNull { it.slotIndex == selectedSimIndex } ?: simSlots.firstOrNull()
    }

    val navTabs = remember {
        listOf(
            PhoneNavTab(0, "Favourites", "phone_tab_favourites", Icons.Default.Star),
            PhoneNavTab(1, "Recents", "phone_tab_recents", Icons.Default.History),
            PhoneNavTab(2, "Contacts", "phone_tab_contacts", Icons.Default.Contacts),
            PhoneNavTab(3, "Keypad", "phone_tab_keypad", Icons.Default.Dialpad),
            PhoneNavTab(4, "Settings", "phone_tab_settings", Icons.Default.Settings)
        )
    }

    Scaffold(
        containerColor = PhoneColors.NavyBg,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack, modifier = Modifier.size(44.dp)) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to NEXOR",
                            tint = PhoneColors.TextPrimary
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "NEXOR Phone",
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        color = PhoneColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Assistant Quick Call action button
                val previewTarget = remember(numberInput, contacts, favourites) {
                    when {
                        numberInput.isNotBlank() -> {
                            val match = contacts.firstOrNull { it.phoneNumber.contains(numberInput) }
                            QuickCallCandidate(
                                displayName = match?.displayName ?: numberInput,
                                phoneNumber = match?.phoneNumber ?: numberInput,
                                photoUri = match?.photoUri
                            )
                        }
                        favourites.isNotEmpty() -> {
                            val fav = favourites.first()
                            QuickCallCandidate(fav.displayName, fav.phoneNumber, fav.photoUri)
                        }
                        contacts.isNotEmpty() -> {
                            val first = contacts.first()
                            QuickCallCandidate(first.displayName, first.phoneNumber, first.photoUri)
                        }
                        else -> null
                    }
                }
                Surface(
                    color = PhoneColors.NavyCard,
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, PhoneColors.BorderBright),
                    modifier = Modifier.testTag("quick_call_header_button")
                ) {
                    IconButton(
                        onClick = {
                            if (previewTarget != null) {
                                localQuickCandidate = previewTarget
                            } else {
                                selectedTab = 3
                            }
                        },
                        modifier = Modifier.size(42.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.GraphicEq,
                            contentDescription = "NEXOR Quick Call",
                            tint = PhoneColors.AquaCyan,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        },
        bottomBar = {
            NavigationBar(
                containerColor = PhoneColors.NavySurface,
                tonalElevation = 0.dp,
                modifier = Modifier.navigationBarsPadding()
            ) {
                navTabs.forEach { tab ->
                    val selected = selectedTab == tab.index
                    NavigationBarItem(
                        selected = selected,
                        onClick = { selectedTab = tab.index },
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
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = PhoneColors.AquaCyan,
                            selectedTextColor = PhoneColors.AquaCyan,
                            indicatorColor = PhoneColors.ElectricBlue.copy(alpha = 0.22f),
                            unselectedIconColor = PhoneColors.TextMuted,
                            unselectedTextColor = PhoneColors.TextMuted
                        ),
                        modifier = Modifier.testTag(tab.tag)
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(PhoneColors.NavyBg, PhoneColors.NavyBgElevated)
                    )
                )
                .padding(innerPadding)
                .imePadding()
        ) {
            when (selectedTab) {
                0 -> PhoneFavouritesTab(
                    favourites = favourites,
                    allContacts = contacts,
                    hasContactsPermission = hasReadContactsPermission,
                    showContactPhotos = settings.contactDisplayMode != "MINIMAL",
                    onRequestPermissions = onRequestPermissions,
                    onCallContact = { contact ->
                        localQuickCandidate = QuickCallCandidate(
                            displayName = contact.displayName,
                            phoneNumber = contact.phoneNumber,
                            photoUri = contact.photoUri
                        )
                    },
                    onToggleFavourite = onToggleFavourite
                )
                1 -> PhoneRecentsTab(
                    recents = recents,
                    keepCallHistory = settings.keepCallHistory,
                    showMissedCalls = settings.showMissedCalls,
                    hasCallLogPermission = hasCallLogPermission,
                    onRequestPermissions = onRequestPermissions,
                    onCallNumber = { number -> onPlaceCall(number, activeSimSlot) },
                    onSaveToContacts = { number ->
                        prefillSaveNumber = number
                        selectedTab = 2
                    }
                )
                2 -> PhoneContactsTab(
                    contacts = contacts,
                    hasReadContactsPermission = hasReadContactsPermission,
                    hasWriteContactsPermission = hasWriteContactsPermission,
                    showContactPhotos = settings.contactDisplayMode != "MINIMAL",
                    onRequestPermissions = onRequestPermissions,
                    onCallContact = { contact -> onPlaceCall(contact.phoneNumber, activeSimSlot) },
                    onToggleFavourite = onToggleFavourite,
                    onCreateContact = onCreateContact,
                    onUpdateContact = onUpdateContact,
                    onDeleteContact = onDeleteContact,
                    prefillNewContactNumber = prefillSaveNumber,
                    onConsumedPrefillNumber = { prefillSaveNumber = null }
                )
                3 -> PhoneKeypadTab(
                    numberInput = numberInput,
                    onNumberChange = { numberInput = it },
                    contacts = contacts,
                    simSlots = simSlots,
                    selectedSimIndex = selectedSimIndex,
                    onSelectSimIndex = onSelectSimIndex,
                    onPlaceCall = { number -> onPlaceCall(number, activeSimSlot) },
                    onSaveNumberToContacts = { number ->
                        prefillSaveNumber = number
                        selectedTab = 2
                    }
                )
                else -> PhoneSettingsTab(
                    settings = settings,
                    isDefaultDialer = isDefaultDialer,
                    hasCallPermissions = hasReadContactsPermission && hasCallLogPermission,
                    onUpdateDefaultSim = onUpdateDefaultSim,
                    onUpdateCallDisplayMode = onUpdateCallDisplayMode,
                    onUpdateContactDisplayMode = onUpdateContactDisplayMode,
                    onUpdateKeepCallHistory = onUpdateKeepCallHistory,
                    onUpdateShowMissedCalls = onUpdateShowMissedCalls,
                    onUpdateVibrateOnCall = onUpdateVibrateOnCall,
                    onRequestDefaultDialer = onRequestDefaultDialer,
                    onRequestPermissions = onRequestPermissions,
                    onOpenAiCallSettings = onOpenAiCallSettings
                )
            }
        }
    }

    localQuickCandidate?.let { candidate ->
        NexorQuickCallSheet(
            candidate = candidate,
            simSlots = simSlots,
            selectedSimIndex = selectedSimIndex,
            onSelectSim = onSelectSimIndex,
            onConfirmCall = {
                val targetNumber = candidate.phoneNumber
                localQuickCandidate = null
                onDismissQuickCall()
                onPlaceCall(targetNumber, activeSimSlot)
            },
            onDismiss = {
                localQuickCandidate = null
                onDismissQuickCall()
            }
        )
    }
}
