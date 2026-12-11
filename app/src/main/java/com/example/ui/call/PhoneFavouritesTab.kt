package com.example.ui.call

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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.repository.PhoneContact

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhoneFavouritesTab(
    favourites: List<PhoneContact>,
    allContacts: List<PhoneContact>,
    hasContactsPermission: Boolean,
    showContactPhotos: Boolean,
    onRequestPermissions: () -> Unit,
    onCallContact: (PhoneContact) -> Unit,
    onToggleFavourite: (PhoneContact, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var showAddSheet by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Favourites",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = PhoneColors.TextPrimary
                )
                Text(
                    text = "${favourites.size} speed-dial contacts",
                    fontSize = 12.sp,
                    color = PhoneColors.TextMuted
                )
            }
            OutlinedButton(
                onClick = { showAddSheet = true },
                border = BorderStroke(1.dp, PhoneColors.BorderBright),
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier.height(40.dp).testTag("add_favourite_button")
            ) {
                Icon(
                    Icons.Default.Add,
                    contentDescription = "Add Favourite",
                    tint = PhoneColors.AquaCyan,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Add Favourite", fontSize = 12.sp, color = PhoneColors.TextPrimary)
            }
        }

        if (!hasContactsPermission) {
            Spacer(modifier = Modifier.height(12.dp))
            PhonePermissionNoticeCard(
                title = "Contacts Access Needed",
                description = "Grant Contacts permission so NEXOR can display your starred favourites for one-tap speed dialing.",
                buttonLabel = "Grant Contacts Access",
                onGrantClick = onRequestPermissions
            )
            return
        }

        if (favourites.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Default.StarOutline,
                        contentDescription = null,
                        tint = PhoneColors.AquaCyan,
                        modifier = Modifier.size(44.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "No favourites yet",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PhoneColors.TextPrimary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Star important contacts for instant access.",
                        fontSize = 13.sp,
                        color = PhoneColors.TextMuted
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Button(
                        onClick = { showAddSheet = true },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = PhoneColors.ElectricBlue,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Add Favourite")
                    }
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(top = 6.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(favourites, key = { "${it.contactId}_${it.phoneNumber}" }) { contact ->
                    Surface(
                        color = PhoneColors.NavyCard,
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.dp, PhoneColors.Border),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onCallContact(contact) }
                            .testTag("favourite_card_${contact.contactId}")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(modifier = Modifier.fillMaxWidth()) {
                                ContactAvatarRing(
                                    name = contact.displayName,
                                    photoUri = contact.photoUri,
                                    showPhoto = showContactPhotos,
                                    size = 62.dp,
                                    ringGlow = true
                                )
                                IconButton(
                                    onClick = { onToggleFavourite(contact, false) },
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Star,
                                        contentDescription = "Remove favourite",
                                        tint = PhoneColors.Amber,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = contact.displayName,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = PhoneColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = contact.label,
                                fontSize = 11.sp,
                                color = PhoneColors.TextMuted,
                                maxLines = 1
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Surface(
                                color = PhoneColors.Green.copy(alpha = 0.16f),
                                shape = CircleShape,
                                border = BorderStroke(1.dp, PhoneColors.Green.copy(alpha = 0.55f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(38.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxSize(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        Icons.Default.Call,
                                        contentDescription = "Call ${contact.displayName}",
                                        tint = PhoneColors.Green,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Call",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = PhoneColors.Green
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAddSheet = false },
            containerColor = PhoneColors.NavySurface,
            contentColor = PhoneColors.TextPrimary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp)
            ) {
                Text(
                    text = "Add to Favourites",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = PhoneColors.TextPrimary
                )
                Spacer(modifier = Modifier.height(10.dp))
                val unstarred = remember(allContacts) { allContacts.filter { !it.isStarred } }
                if (unstarred.isEmpty()) {
                    Text(
                        text = "All available contacts are already starred or no contacts loaded.",
                        fontSize = 13.sp,
                        color = PhoneColors.TextMuted,
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.height(320.dp)
                    ) {
                        items(unstarred, key = { "${it.contactId}_${it.phoneNumber}" }) { c ->
                            Surface(
                                color = PhoneColors.NavyCard,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onToggleFavourite(c, true)
                                        showAddSheet = false
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    ContactAvatarRing(
                                        name = c.displayName,
                                        photoUri = c.photoUri,
                                        showPhoto = showContactPhotos,
                                        size = 40.dp
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = c.displayName,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = PhoneColors.TextPrimary
                                        )
                                        Text(
                                            text = c.phoneNumber,
                                            fontSize = 12.sp,
                                            color = PhoneColors.TextMuted
                                        )
                                    }
                                    Icon(
                                        Icons.Default.StarOutline,
                                        contentDescription = "Star",
                                        tint = PhoneColors.AquaCyan
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}
