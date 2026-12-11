package com.example.ui.call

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.SimCard
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.repository.PhoneContact
import com.example.data.repository.SimSlotOption

private data class DialKeySpec(val digit: String, val letters: String)

@Composable
fun PhoneKeypadTab(
    numberInput: String,
    onNumberChange: (String) -> Unit,
    contacts: List<PhoneContact>,
    simSlots: List<SimSlotOption>,
    selectedSimIndex: Int,
    onSelectSimIndex: (Int) -> Unit,
    onPlaceCall: (String) -> Unit,
    onSaveNumberToContacts: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    val matchedContacts = remember(numberInput, contacts) {
        if (numberInput.isBlank()) {
            emptyList()
        } else {
            val cleanQuery = numberInput.filter { it.isDigit() || it == '+' }
            contacts.filter { contact ->
                val cleanNum = contact.phoneNumber.filter { it.isDigit() || it == '+' }
                cleanNum.contains(cleanQuery, ignoreCase = true) ||
                    contact.displayName.contains(numberInput, ignoreCase = true) ||
                    matchesT9Prefix(contact.displayName, cleanQuery)
            }.take(3)
        }
    }

    val activeSim = remember(simSlots, selectedSimIndex) {
        simSlots.firstOrNull { it.slotIndex == selectedSimIndex } ?: simSlots.firstOrNull()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Live T9 / number match suggestions + Save button
        if (matchedContacts.isNotEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                matchedContacts.forEach { contact ->
                    Surface(
                        color = PhoneColors.NavyCard,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, PhoneColors.Border),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onNumberChange(contact.phoneNumber) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ContactAvatarRing(
                                name = contact.displayName,
                                photoUri = contact.photoUri,
                                size = 34.dp
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = contact.displayName,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = PhoneColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = contact.phoneNumber,
                                    fontSize = 11.sp,
                                    color = PhoneColors.AquaCyan
                                )
                            }
                            IconButton(
                                onClick = { onPlaceCall(contact.phoneNumber) },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(Icons.Default.Call, contentDescription = "Call ${contact.displayName}", tint = PhoneColors.Green, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        } else if (numberInput.isNotBlank()) {
            AssistChip(
                onClick = { onSaveNumberToContacts(numberInput) },
                label = { Text("Save to Contacts", fontSize = 12.sp, color = PhoneColors.AquaCyan) },
                leadingIcon = {
                    Icon(Icons.Default.PersonAdd, contentDescription = null, tint = PhoneColors.AquaCyan, modifier = Modifier.size(16.dp))
                },
                colors = AssistChipDefaults.assistChipColors(containerColor = PhoneColors.NavyCard),
                border = AssistChipDefaults.assistChipBorder(enabled = true, borderColor = PhoneColors.BorderBright)
            )
        } else {
            Spacer(modifier = Modifier.height(12.dp))
        }

        // Large Number Display & Backspace
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Text(
                text = if (numberInput.isBlank()) "Enter number" else numberInput,
                fontSize = if (numberInput.length > 13) 24.sp else 32.sp,
                fontWeight = FontWeight.Bold,
                color = if (numberInput.isBlank()) PhoneColors.TextMuted else PhoneColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .testTag("terminal_number_display")
            )
            if (numberInput.isNotEmpty()) {
                Spacer(modifier = Modifier.width(10.dp))
                IconButton(
                    onClick = { onNumberChange(numberInput.dropLast(1)) },
                    modifier = Modifier
                        .size(44.dp)
                        .testTag("terminal_backspace")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Backspace,
                        contentDescription = "Backspace",
                        tint = PhoneColors.TextSecondary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }

        // 12-Key Electric Navy Dialpad
        val dialRows = listOf(
            listOf(DialKeySpec("1", ""), DialKeySpec("2", "ABC"), DialKeySpec("3", "DEF")),
            listOf(DialKeySpec("4", "GHI"), DialKeySpec("5", "JKL"), DialKeySpec("6", "MNO")),
            listOf(DialKeySpec("7", "PQRS"), DialKeySpec("8", "TUV"), DialKeySpec("9", "WXYZ")),
            listOf(DialKeySpec("*", ""), DialKeySpec("0", "+"), DialKeySpec("#", ""))
        )

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            dialRows.forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    row.forEach { keySpec ->
                        Surface(
                            color = PhoneColors.NavyCard,
                            shape = RoundedCornerShape(22.dp),
                            border = BorderStroke(1.dp, PhoneColors.Border),
                            modifier = Modifier
                                .weight(1f)
                                .height(62.dp)
                                .clip(RoundedCornerShape(22.dp))
                                .clickable { onNumberChange(numberInput + keySpec.digit) }
                                .testTag("keypad_${keySpec.digit}")
                        ) {
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = keySpec.digit,
                                    fontSize = 23.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = PhoneColors.TextPrimary
                                )
                                if (keySpec.letters.isNotEmpty()) {
                                    Text(
                                        text = keySpec.letters,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = PhoneColors.TextMuted,
                                        letterSpacing = 1.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Call Action Row + Dual-SIM Toggle Pill
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            // Left spacer to keep Call CTA visually centered alongside right SIM pill
            Spacer(modifier = Modifier.weight(1f))

            Button(
                onClick = {
                    if (numberInput.isBlank()) {
                        Toast.makeText(context, "Enter a phone number", Toast.LENGTH_SHORT).show()
                    } else {
                        onPlaceCall(numberInput)
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = PhoneColors.Green,
                    contentColor = PhoneColors.NavyBg
                ),
                shape = CircleShape,
                modifier = Modifier
                    .width(124.dp)
                    .height(58.dp)
                    .testTag("initiate_call_button")
            ) {
                Icon(Icons.Default.Call, contentDescription = "Call", modifier = Modifier.size(22.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Call", fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 10.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (simSlots.isNotEmpty()) {
                    val simLabel = activeSim?.label ?: "SIM 1"
                    Surface(
                        color = PhoneColors.NavyCard,
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, PhoneColors.BorderBright),
                        modifier = Modifier
                            .clickable {
                                if (simSlots.size > 1) {
                                    val nextIdx = (simSlots.indexOfFirst { it.slotIndex == selectedSimIndex } + 1) % simSlots.size
                                    onSelectSimIndex(simSlots[nextIdx].slotIndex)
                                }
                            }
                            .testTag("sim_slot_toggle_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.SimCard,
                                contentDescription = simLabel,
                                tint = PhoneColors.AquaCyan,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = simLabel,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = PhoneColors.TextPrimary
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun matchesT9Prefix(name: String, digits: String): Boolean {
    if (digits.isBlank() || digits.any { !it.isDigit() }) return false
    val t9 = buildString {
        name.lowercase().forEach { ch ->
            val mapped = when (ch) {
                'a', 'b', 'c' -> '2'
                'd', 'e', 'f' -> '3'
                'g', 'h', 'i' -> '4'
                'j', 'k', 'l' -> '5'
                'm', 'n', 'o' -> '6'
                'p', 'q', 'r', 's' -> '7'
                't', 'u', 'v' -> '8'
                'w', 'x', 'y', 'z' -> '9'
                else -> null
            }
            if (mapped != null) append(mapped)
        }
    }
    return t9.contains(digits)
}
