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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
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
    orbSize: Dp = 220.dp,
    onClick: () -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "orb_infinite")

    val slowOrbit by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (visualState == AssistantVisualState.PROCESSING) 2600 else 11000,
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "slowOrbit"
    )

    val counterOrbit by infiniteTransition.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (visualState == AssistantVisualState.PROCESSING) 3200 else 15000,
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "counterOrbit"
    )

    val breathingPulse by infiniteTransition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breathingPulse"
    )

    val dynamicAudioScale = remember { Animatable(1.0f) }
    LaunchedEffect(audioRms, visualState) {
        val target = if (visualState == AssistantVisualState.LISTENING || visualState == AssistantVisualState.SPEAKING) {
            1.0f + (audioRms.coerceIn(0f, 15f) / 22f)
        } else {
            1.0f
        }
        dynamicAudioScale.animateTo(
            targetValue = target,
            animationSpec = tween(durationMillis = 80, easing = LinearEasing)
        )
    }

    val brightAccent = when (visualState) {
        AssistantVisualState.IDLE -> Color(0xFF7CE8FF)
        AssistantVisualState.LISTENING -> NexorCyanGlow
        AssistantVisualState.PROCESSING -> Color(0xFFA78BFA)
        AssistantVisualState.SPEAKING -> Color(0xFF60CFFF)
        AssistantVisualState.WAITING -> NexorCyan
        AssistantVisualState.ERROR -> NexorCrimson
    }

    val midBlueAccent = when (visualState) {
        AssistantVisualState.IDLE -> Color(0xFF2563EB)
        AssistantVisualState.LISTENING -> NexorElectricBlue
        AssistantVisualState.PROCESSING -> NexorViolet
        AssistantVisualState.SPEAKING -> Color(0xFF3B82F6)
        AssistantVisualState.WAITING -> NexorElectricBlue
        AssistantVisualState.ERROR -> NexorAmber
    }

    val deepIndigoAccent = when (visualState) {
        AssistantVisualState.ERROR -> Color(0xFF7F1D1D)
        else -> Color(0xFF3730A3)
    }

    Box(
        modifier = modifier
            .size(orbSize)
            .clip(CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = false, radius = orbSize * 0.55f),
                onClick = onClick
            )
            .testTag("animated_voice_orb"),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val baseRadius = (size.minDimension / 2f) * 0.56f

            val effectiveScale = when (visualState) {
                AssistantVisualState.IDLE, AssistantVisualState.WAITING -> breathingPulse
                AssistantVisualState.LISTENING, AssistantVisualState.SPEAKING -> dynamicAudioScale.value
                AssistantVisualState.PROCESSING -> 1.02f
                AssistantVisualState.ERROR -> 1.0f
            }
            val r = baseRadius * effectiveScale

            // 1. Wide ambient atmospheric sapphire bloom behind the sphere
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        midBlueAccent.copy(alpha = if (visualState == AssistantVisualState.IDLE) 0.34f else 0.52f),
                        deepIndigoAccent.copy(alpha = 0.16f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = r * 1.75f
                ),
                radius = r * 1.75f,
                center = center
            )

            // 2. Deep dark translucent glass sphere interior
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF030712),
                        Color(0xFF060E21),
                        midBlueAccent.copy(alpha = 0.32f),
                        brightAccent.copy(alpha = 0.14f)
                    ),
                    center = Offset(center.x - r * 0.12f, center.y - r * 0.12f),
                    radius = r * 1.02f
                ),
                radius = r,
                center = center
            )

            // 3. Swirling layered plasma ribbon 1 (bright cyan-blue diagonal flow)
            rotate(degrees = slowOrbit * 0.45f - 28f, pivot = center) {
                val ovalTopLeft = Offset(center.x - r * 0.98f, center.y - r * 0.78f)
                val ovalSize = Size(r * 1.96f, r * 1.56f)
                drawOval(
                    brush = Brush.sweepGradient(
                        0.0f to Color.Transparent,
                        0.18f to midBlueAccent.copy(alpha = 0.65f),
                        0.36f to brightAccent.copy(alpha = 0.92f),
                        0.48f to Color.White.copy(alpha = 0.85f),
                        0.62f to midBlueAccent.copy(alpha = 0.50f),
                        0.85f to Color.Transparent,
                        1.0f to Color.Transparent,
                        center = center
                    ),
                    topLeft = ovalTopLeft,
                    size = ovalSize,
                    style = Stroke(width = 7.dp.toPx()),
                    blendMode = BlendMode.Screen
                )
            }

            // 4. Swirling layered plasma ribbon 2 (counter-rotating cobalt/violet wave)
            rotate(degrees = counterOrbit * 0.55f + 35f, pivot = center) {
                val ovalTopLeft = Offset(center.x - r * 0.86f, center.y - r * 1.02f)
                val ovalSize = Size(r * 1.72f, r * 2.04f)
                drawOval(
                    brush = Brush.sweepGradient(
                        0.0f to Color.Transparent,
                        0.15f to deepIndigoAccent.copy(alpha = 0.7f),
                        0.35f to midBlueAccent.copy(alpha = 0.85f),
                        0.55f to brightAccent.copy(alpha = 0.78f),
                        0.75f to Color.Transparent,
                        1.0f to Color.Transparent,
                        center = center
                    ),
                    topLeft = ovalTopLeft,
                    size = ovalSize,
                    style = Stroke(width = 5.5.dp.toPx()),
                    blendMode = BlendMode.Screen
                )
            }

            // 5. Crisp luminous glass rim highlight arc (lower-right specular crescent like reference)
            rotate(degrees = slowOrbit * 0.25f, pivot = center) {
                drawCircle(
                    brush = Brush.sweepGradient(
                        0.0f to Color.White.copy(alpha = 0.85f),
                        0.16f to brightAccent.copy(alpha = 0.90f),
                        0.35f to midBlueAccent.copy(alpha = 0.45f),
                        0.58f to deepIndigoAccent.copy(alpha = 0.25f),
                        0.78f to brightAccent.copy(alpha = 0.55f),
                        1.0f to Color.White.copy(alpha = 0.85f),
                        center = center
                    ),
                    radius = r * 0.96f,
                    center = center,
                    style = Stroke(width = 2.6.dp.toPx())
                )
            }

            // 6. Subtle inner caustic veil for 3D depth
            val causticAngle = Math.toRadians((slowOrbit * 0.5).toDouble())
            val causticCenter = Offset(
                x = center.x + (r * 0.35f * cos(causticAngle)).toFloat(),
                y = center.y + (r * 0.35f * sin(causticAngle)).toFloat()
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        brightAccent.copy(alpha = if (visualState == AssistantVisualState.LISTENING || visualState == AssistantVisualState.SPEAKING) 0.35f else 0.18f),
                        Color.Transparent
                    ),
                    center = causticCenter,
                    radius = r * 0.65f
                ),
                radius = r * 0.65f,
                center = causticCenter,
                blendMode = BlendMode.Screen
            )
        }
    }
}
