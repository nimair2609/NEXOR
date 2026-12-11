package com.example.ui.call

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Message
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.example.data.repository.PhoneContact

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhoneContactsTab(
    contacts: List<PhoneContact>,
    hasReadContactsPermission: Boolean,
    hasWriteContactsPermission: Boolean,
    showContactPhotos: Boolean,
    onRequestPermissions: () -> Unit,
    onCallContact: (PhoneContact) -> Unit,
    onToggleFavourite: (PhoneContact, Boolean) -> Unit,
    onCreateContact: (String, String) -> Unit,
    onUpdateContact: (PhoneContact, String, String) -> Unit,
    onDeleteContact: (PhoneContact) -> Unit,
    prefillNewContactNumber: String? = null,
    onConsumedPrefillNumber: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var searchQuery by remember { mutableStateOf("") }
    var selectedContact by remember { mutableStateOf<PhoneContact?>(null) }
    var showCreateDialog by remember(prefillNewContactNumber) {
        mutableStateOf(!prefillNewContactNumber.isNullOrBlank())
    }
    var newName by remember { mutableStateOf("") }
    var newNumber by remember(prefillNewContactNumber) { mutableStateOf(prefillNewContactNumber.orEmpty()) }
    var editContactTarget by remember { mutableStateOf<PhoneContact?>(null) }
    var editName by remember { mutableStateOf("") }
    var editNumber by remember { mutableStateOf("") }
    var deleteConfirmTarget by remember { mutableStateOf<PhoneContact?>(null) }

    val filtered = remember(contacts, searchQuery) {
        if (searchQuery.isBlank()) contacts
        else contacts.filter {
            it.displayName.contains(searchQuery, ignoreCase = true) ||
                it.phoneNumber.contains(searchQuery, ignoreCase = true)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Text(
                text = "Contacts",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = PhoneColors.TextPrimary,
                modifier = Modifier.padding(top = 8.dp, bottom = 10.dp)
            )

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search contacts", color = PhoneColors.TextMuted, fontSize = 14.sp) },
                leadingIcon = {
                    Icon(Icons.Default.Search, contentDescription = null, tint = PhoneColors.AquaCyan)
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = PhoneColors.NavyCard,
                    unfocusedContainerColor = PhoneColors.NavyCard,
                    focusedBorderColor = PhoneColors.ElectricBlue,
                    unfocusedBorderColor = PhoneColors.Border,
                    focusedTextColor = PhoneColors.TextPrimary,
                    unfocusedTextColor = PhoneColors.TextPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("contacts_search_input")
            )

            Spacer(modifier = Modifier.height(12.dp))

            if (!hasReadContactsPermission) {
                PhonePermissionNoticeCard(
                    title = "Contacts Permission Required",
                    description = "Allow Contacts access to search, view, create, and update contacts directly inside NEXOR.",
                    buttonLabel = "Grant Contacts Permission",
                    onGrantClick = onRequestPermissions
                )
            } else if (filtered.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = if (searchQuery.isBlank()) "No contacts found on device." else "No contacts match \"$searchQuery\".",
                        fontSize = 14.sp,
                        color = PhoneColors.TextMuted
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 84.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(filtered, key = { "${it.contactId}_${it.phoneNumber}" }) { contact ->
                        Surface(
                            color = PhoneColors.NavyCard,
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, PhoneColors.Border),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedContact = contact }
                                .testTag("contact_item_${contact.displayName}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ContactAvatarRing(
                                    name = contact.displayName,
                                    photoUri = contact.photoUri,
                                    showPhoto = showContactPhotos,
                                    size = 44.dp
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = contact.displayName,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = PhoneColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = contact.phoneNumber,
                                        fontSize = 12.sp,
                                        color = PhoneColors.TextMuted,
                                        maxLines = 1
                                    )
                                }
                                if (contact.isStarred) {
                                    Icon(
                                        imageVector = Icons.Default.Star,
                                        contentDescription = "Favourite",
                                        tint = PhoneColors.Amber,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                }
                                IconButton(
                                    onClick = { onCallContact(contact) },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Call,
                                        contentDescription = "Call ${contact.displayName}",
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

        FloatingActionButton(
            onClick = {
                if (!hasWriteContactsPermission) {
                    onRequestPermissions()
                } else {
                    newName = ""
                    newNumber = ""
                    showCreateDialog = true
                }
            },
            shape = CircleShape,
            containerColor = PhoneColors.ElectricBlue,
            contentColor = Color.White,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(bottom = 16.dp)
                .testTag("add_contact_fab")
        ) {
            Icon(Icons.Default.Add, contentDescription = "Create Contact")
        }
    }

    selectedContact?.let { contact ->
        ModalBottomSheet(
            onDismissRequest = { selectedContact = null },
            containerColor = PhoneColors.NavySurface,
            contentColor = PhoneColors.TextPrimary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ContactAvatarRing(
                        name = contact.displayName,
                        photoUri = contact.photoUri,
                        showPhoto = showContactPhotos,
                        size = 56.dp,
                        ringGlow = true
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = contact.displayName,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = PhoneColors.TextPrimary
                        )
                        Text(
                            text = "${contact.phoneNumber} • ${contact.label}",
                            fontSize = 13.sp,
                            color = PhoneColors.TextSecondary
                        )
                    }
                    IconButton(onClick = {
                        onToggleFavourite(contact, !contact.isStarred)
                        selectedContact = contact.copy(isStarred = !contact.isStarred)
                    }) {
                        Icon(
                            imageVector = if (contact.isStarred) Icons.Default.Star else Icons.Default.StarOutline,
                            contentDescription = "Toggle Favourite",
                            tint = if (contact.isStarred) PhoneColors.Amber else PhoneColors.AquaCyan
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = {
                            selectedContact = null
                            onCallContact(contact)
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
                            selectedContact = null
                            val smsIntent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${contact.phoneNumber}")).apply {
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
                            editContactTarget = contact
                            editName = contact.displayName
                            editNumber = contact.phoneNumber
                            selectedContact = null
                        },
                        border = BorderStroke(1.dp, PhoneColors.BorderBright),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Edit")
                    }
                    OutlinedButton(
                        onClick = {
                            deleteConfirmTarget = contact
                            selectedContact = null
                        },
                        border = BorderStroke(1.dp, PhoneColors.Red.copy(alpha = 0.6f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = PhoneColors.Red),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Delete")
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
            }
        }
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = {
                showCreateDialog = false
                onConsumedPrefillNumber()
            },
            containerColor = PhoneColors.NavySurface,
            title = { Text("New Contact", color = PhoneColors.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text("Name") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = newNumber,
                        onValueChange = { newNumber = it },
                        label = { Text("Phone Number") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newName.isNotBlank() && newNumber.isNotBlank()) {
                            onCreateContact(newName, newNumber)
                            showCreateDialog = false
                            onConsumedPrefillNumber()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PhoneColors.ElectricBlue)
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showCreateDialog = false
                    onConsumedPrefillNumber()
                }) {
                    Text("Cancel")
                }
            }
        )
    }

    editContactTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { editContactTarget = null },
            containerColor = PhoneColors.NavySurface,
            title = { Text("Edit Contact", color = PhoneColors.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = editName,
                        onValueChange = { editName = it },
                        label = { Text("Name") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = editNumber,
                        onValueChange = { editNumber = it },
                        label = { Text("Phone Number") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (editName.isNotBlank() && editNumber.isNotBlank()) {
                            onUpdateContact(target, editName, editNumber)
                            editContactTarget = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PhoneColors.ElectricBlue)
                ) {
                    Text("Update")
                }
            },
            dismissButton = {
                TextButton(onClick = { editContactTarget = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    deleteConfirmTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteConfirmTarget = null },
            containerColor = PhoneColors.NavySurface,
            title = { Text("Delete Contact?", color = PhoneColors.Red, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Remove ${target.displayName} (${target.phoneNumber}) from your device contacts?",
                    color = PhoneColors.TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteContact(target)
                        deleteConfirmTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PhoneColors.Red, contentColor = Color.White)
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmTarget = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}
