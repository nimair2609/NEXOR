package com.example.ui.call

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.repository.SimSlotOption
import kotlin.math.sin

data class QuickCallCandidate(
    val displayName: String,
    val phoneNumber: String,
    val photoUri: String? = null
)

/**
 * Assistant-driven Quick Call confirmation sheet ("NEXOR Assistant -> Call [Name]?")
 * guaranteeing user confirmation before initiating outbound cellular calls.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NexorQuickCallSheet(
    candidate: QuickCallCandidate,
    simSlots: List<SimSlotOption>,
    selectedSimIndex: Int,
    onSelectSim: (Int) -> Unit,
    onConfirmCall: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = PhoneColors.NavySurface,
        contentColor = PhoneColors.TextPrimary,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        NexorQuickCallCardContent(
            candidate = candidate,
            simSlots = simSlots,
            selectedSimIndex = selectedSimIndex,
            onSelectSim = onSelectSim,
            onConfirmCall = onConfirmCall,
            onDismiss = onDismiss,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp)
        )
    }
}

@Composable
fun NexorQuickCallCardContent(
    candidate: QuickCallCandidate,
    simSlots: List<SimSlotOption>,
    selectedSimIndex: Int,
    onSelectSim: (Int) -> Unit,
    onConfirmCall: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "quickCallWave")
    val wavePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 6.283185f,
        animationSpec = infiniteRepeatable(animation = tween(1600), repeatMode = RepeatMode.Restart),
        label = "wavePhase"
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        listOf(
                            PhoneColors.AquaCyan.copy(alpha = 0.35f),
                            PhoneColors.ElectricBlue.copy(alpha = 0.12f)
                        )
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.GraphicEq,
                contentDescription = "NEXOR Assistant",
                tint = PhoneColors.AquaCyan,
                modifier = Modifier.size(28.dp)
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = "NEXOR Assistant",
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = PhoneColors.AquaCyan,
            letterSpacing = 0.6.sp
        )

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = "Call ${candidate.displayName}?",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = PhoneColors.TextPrimary,
            textAlign = TextAlign.Center,
            modifier = Modifier.testTag("quick_call_title")
        )

        Spacer(modifier = Modifier.height(16.dp))

        Surface(
            color = PhoneColors.NavyCard,
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, PhoneColors.BorderBright),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ContactAvatarRing(
                    name = candidate.displayName,
                    photoUri = candidate.photoUri,
                    size = 54.dp,
                    ringGlow = true
                )
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = candidate.displayName,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = PhoneColors.TextPrimary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = candidate.phoneNumber,
                        fontSize = 13.sp,
                        color = PhoneColors.TextSecondary
                    )
                }
            }
        }

        if (simSlots.isNotEmpty()) {
            Spacer(modifier = Modifier.height(12.dp))
            SimSlotPickerRow(
                slots = simSlots,
                selectedIndex = selectedSimIndex,
                onSelect = onSelectSim
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Button(
                onClick = onConfirmCall,
                colors = ButtonDefaults.buttonColors(
                    containerColor = PhoneColors.ElectricBlue,
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(52.dp)
                    .testTag("quick_call_confirm_btn")
            ) {
                Icon(Icons.Default.Call, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Call Now", fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }

            OutlinedButton(
                onClick = onDismiss,
                border = BorderStroke(1.dp, PhoneColors.BorderBright),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(52.dp)
                    .testTag("quick_call_cancel_btn")
            ) {
                Text("Cancel", fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = PhoneColors.TextPrimary)
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
        ) {
            val barCount = 26
            val step = size.width / barCount
            val midY = size.height / 2f
            for (i in 0 until barCount) {
                val x = i * step + step / 2f
                val envelope = sin((i.toFloat() / barCount) * 3.14159f)
                val amp = (0.3f + 0.7f * kotlin.math.abs(sin(wavePhase + i * 0.45f))) * envelope * (size.height * 0.45f)
                drawLine(
                    color = if (i % 2 == 0) PhoneColors.AquaCyan else PhoneColors.ElectricBlue,
                    start = Offset(x, midY - amp),
                    end = Offset(x, midY + amp),
                    strokeWidth = 3.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
    }
}
