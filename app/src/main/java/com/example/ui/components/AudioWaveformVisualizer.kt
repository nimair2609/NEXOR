package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import com.example.ui.theme.NexorEmerald
import com.example.ui.theme.NexorNeonDeep
import com.example.ui.theme.NexorNeonGlow
import com.example.ui.theme.NexorNeonGreen
import kotlin.math.sin
import kotlin.random.Random

@Composable
fun AudioWaveformVisualizer(
    audioRms: Float,
    isSpeakingOrListening: Boolean,
    modifier: Modifier = Modifier,
    barCount: Int = 24
) {
    val animatedRms = remember { Animatable(0f) }

    LaunchedEffect(audioRms) {
        val target = if (isSpeakingOrListening) audioRms.coerceIn(0.5f, 15f) else 0f
        animatedRms.animateTo(target, tween(60, easing = LinearEasing))
    }

    Canvas(modifier = modifier.fillMaxWidth().height(44.dp)) {
        val width = size.width
        val height = size.height
        val barWidth = (width / (barCount * 1.6f)).coerceAtLeast(3f)
        val spacing = (width - (barCount * barWidth)) / (barCount - 1).coerceAtLeast(1)

        val gradient = Brush.verticalGradient(
            colors = listOf(NexorNeonGlow, NexorNeonGreen, NexorEmerald, NexorNeonDeep),
            startY = 0f,
            endY = height
        )

        for (i in 0 until barCount) {
            val factor = sin((i.toFloat() / barCount) * Math.PI).toFloat()
            val noise = if (isSpeakingOrListening) (Random.nextFloat() * 0.35f + 0.65f) else 0.1f
            val barHeight = if (isSpeakingOrListening) {
                ((animatedRms.value / 15f) * height * factor * noise).coerceIn(6.dp.toPx(), height * 0.95f)
            } else {
                4.dp.toPx()
            }

            val x = i * (barWidth + spacing)
            val y = (height - barHeight) / 2f

            drawRoundRect(
                brush = gradient,
                topLeft = Offset(x, y),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}
