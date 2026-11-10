package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.model.AssistantVisualState
import com.example.ui.theme.NexorAmber
import com.example.ui.theme.NexorCrimson
import com.example.ui.theme.NexorCyan
import com.example.ui.theme.NexorCyanGlow
import com.example.ui.theme.NexorElectricBlue
import com.example.ui.theme.NexorViolet
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun AnimatedVoiceOrb(
    visualState: AssistantVisualState,
    audioRms: Float,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "orb_infinite")

    // Continuous rotation for processing state
    val rotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "rotation"
    )

    // Breathing pulse for idle state
    val breathingPulse by infiniteTransition.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breathingPulse"
    )

    // Dynamic scale driven by audio RMS during listening / speaking
    val dynamicAudioScale = remember { Animatable(1.0f) }
    LaunchedEffect(audioRms) {
        val target = 1.0f + (audioRms.coerceIn(0f, 15f) / 18f)
        dynamicAudioScale.animateTo(
            targetValue = target,
            animationSpec = tween(durationMillis = 80, easing = LinearEasing)
        )
    }

    val primaryColor = when (visualState) {
        AssistantVisualState.IDLE -> NexorCyan
        AssistantVisualState.LISTENING -> NexorCyanGlow
        AssistantVisualState.PROCESSING -> NexorViolet
        AssistantVisualState.SPEAKING -> NexorElectricBlue
        AssistantVisualState.WAITING -> NexorCyanGlow
        AssistantVisualState.ERROR -> NexorCrimson
    }

    val secondaryColor = when (visualState) {
        AssistantVisualState.IDLE -> NexorElectricBlue
        AssistantVisualState.LISTENING -> NexorCyan
        AssistantVisualState.PROCESSING -> NexorCyanGlow
        AssistantVisualState.SPEAKING -> NexorViolet
        AssistantVisualState.WAITING -> NexorElectricBlue
        AssistantVisualState.ERROR -> NexorAmber
    }

    Box(
        modifier = modifier
            .size(240.dp)
            .clip(CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = false, radius = 130.dp),
                onClick = onClick
            )
            .testTag("animated_voice_orb"),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val baseRadius = (size.minDimension / 2f) * 0.55f

            val effectiveScale = when (visualState) {
                AssistantVisualState.IDLE, AssistantVisualState.WAITING -> breathingPulse
                AssistantVisualState.LISTENING, AssistantVisualState.SPEAKING -> dynamicAudioScale.value
                AssistantVisualState.PROCESSING -> 1.0f
                AssistantVisualState.ERROR -> 1.0f
            }

            val currentRadius = baseRadius * effectiveScale

            // 1. Outer Glow Aura
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryColor.copy(alpha = if (visualState == AssistantVisualState.IDLE) 0.25f else 0.45f),
                        secondaryColor.copy(alpha = 0.10f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = currentRadius * 1.55f
                ),
                radius = currentRadius * 1.55f,
                center = center
            )

            // 2. Orbital rings (rotating in processing, pulsing in listening)
            val ringRadius = currentRadius * 1.25f
            val ringStrokeWidth = 2.5.dp.toPx()
            drawCircle(
                color = primaryColor.copy(alpha = 0.35f),
                radius = ringRadius,
                center = center,
                style = Stroke(width = ringStrokeWidth)
            )

            if (visualState == AssistantVisualState.PROCESSING) {
                // Orbital satellites rotating around the orb
                for (i in 0 until 4) {
                    val angle = Math.toRadians((rotation + (i * 90)).toDouble())
                    val dotX = center.x + (ringRadius * cos(angle)).toFloat()
                    val dotY = center.y + (ringRadius * sin(angle)).toFloat()
                    drawCircle(
                        color = NexorCyanGlow,
                        radius = 4.dp.toPx(),
                        center = Offset(dotX, dotY)
                    )
                }
            }

            // 3. Inner Core Orb (Futuristic Gradient)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.95f),
                        primaryColor,
                        secondaryColor,
                        Color(0xFF070B12)
                    ),
                    center = center,
                    radius = currentRadius
                ),
                radius = currentRadius,
                center = center
            )

            // 4. Digital Core Ring
            drawCircle(
                color = Color.White.copy(alpha = 0.6f),
                radius = currentRadius * 0.65f,
                center = center,
                style = Stroke(width = 1.5.dp.toPx())
            )

            // 5. Center Neural Dot
            drawCircle(
                color = Color.White,
                radius = currentRadius * 0.18f,
                center = center
            )
        }
    }
}
