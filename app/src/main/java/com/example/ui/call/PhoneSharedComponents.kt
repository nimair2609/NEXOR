package com.example.ui.call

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SimCard
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.repository.SimSlotOption
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ContactAvatarRing(
    name: String,
    photoUri: String?,
    showPhoto: Boolean = true,
    size: Dp = 44.dp,
    ringGlow: Boolean = false
) {
    val initials = name.trim()
        .split(Regex("\\s+"))
        .mapNotNull { it.firstOrNull()?.uppercaseChar() }
        .take(2)
        .joinToString("")
        .ifBlank { "NX" }

    val borderBrush = if (ringGlow) {
        Brush.sweepGradient(
            listOf(
                PhoneColors.ElectricBlue,
                PhoneColors.AquaCyan,
                PhoneColors.ElectricBlueSoft,
                PhoneColors.ElectricBlue
            )
        )
    } else {
        Brush.linearGradient(listOf(PhoneColors.BorderBright, PhoneColors.Border))
    }

    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(borderBrush)
            .padding(if (ringGlow) 2.5.dp else 1.5.dp)
            .clip(CircleShape)
            .background(PhoneColors.NavyCard),
        contentAlignment = Alignment.Center
    ) {
        if (showPhoto && !photoUri.isNullOrBlank()) {
            AsyncImage(
                model = photoUri,
                contentDescription = name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = initials,
                fontSize = (size.value * 0.36f).sp,
                fontWeight = FontWeight.Bold,
                color = PhoneColors.AquaCyan
            )
        }
    }
}

@Composable
fun SimPillBadge(
    simLabel: String,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (selected) PhoneColors.ElectricBlue.copy(alpha = 0.22f) else PhoneColors.NavyCard,
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) PhoneColors.ElectricBlue else PhoneColors.BorderBright
        ),
        modifier = modifier.then(
            if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.SimCard,
                contentDescription = simLabel,
                tint = if (selected) PhoneColors.AquaCyan else PhoneColors.TextMuted,
                modifier = Modifier.size(13.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = simLabel,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (selected) PhoneColors.TextPrimary else PhoneColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun SimSlotPickerRow(
    slots: List<SimSlotOption>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        slots.take(2).forEach { slot ->
            SimPillBadge(
                simLabel = if (slot.carrierName.isNotBlank() && slot.carrierName != slot.label) {
                    "${slot.label} • ${slot.carrierName.take(10)}"
                } else {
                    slot.label
                },
                selected = selectedIndex == slot.slotIndex,
                onClick = { onSelect(slot.slotIndex) }
            )
        }
    }
}

@Composable
fun PhonePermissionNoticeCard(
    title: String,
    description: String,
    buttonLabel: String,
    onGrantClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = PhoneColors.NavyCard,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, PhoneColors.BorderBright),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Security,
                    contentDescription = null,
                    tint = PhoneColors.AquaCyan,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = PhoneColors.TextPrimary
                )
            }
            Text(
                text = description,
                fontSize = 13.sp,
                color = PhoneColors.TextSecondary,
                lineHeight = 18.sp
            )
            Button(
                onClick = onGrantClick,
                colors = ButtonDefaults.buttonColors(
                    containerColor = PhoneColors.ElectricBlue,
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.height(48.dp)
            ) {
                Text(buttonLabel, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            }
        }
    }
}

fun formatCallTimestamp(epochMs: Long): String {
    if (epochMs <= 0L) return ""
    val now = System.currentTimeMillis()
    val diffMs = (now - epochMs).coerceAtLeast(0L)
    val oneDayMs = 86_400_000L
    return when {
        diffMs < oneDayMs -> SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(epochMs))
        diffMs < 2 * oneDayMs -> "Yesterday"
        else -> SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(epochMs))
    }
}

fun formatCallDurationShort(durationSeconds: Long): String {
    if (durationSeconds <= 0L) return ""
    val mins = durationSeconds / 60L
    val secs = durationSeconds % 60L
    return if (mins > 0) "${mins}m ${secs}s" else "${secs}s"
}
