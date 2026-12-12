package com.example.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.model.AssistantVisualState
import com.example.engine.ai.NexorEmotion

@Composable
fun EmotionalRobotAvatar(
    emotion: NexorEmotion = NexorEmotion.NEUTRAL,
    visualState: AssistantVisualState = AssistantVisualState.IDLE,
    audioRms: Float = 0f,
    avatarSize: Dp = 190.dp,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "robotIdle")
    
    val floatOffsetY by infiniteTransition.animateFloat(
        initialValue = -6f,
        targetValue = 6f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600, easing = androidx.compose.animation.core.FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "floatingBob"
    )

    val blinkAnim by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(3200),
            repeatMode = RepeatMode.Restart
        ),
        label = "blinking"
    )

    val pulseAnim by infiniteTransition.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.18f,
        animationSpec = infiniteRepeatable(
            animation = tween(520),
            repeatMode = RepeatMode.Reverse
        ),
        label = "speakingPulse"
    )

    val thinkingOrbit by infiniteTransition.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = androidx.compose.animation.core.FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "thinkingOrbit"
    )

    val effectiveEmotion = when (visualState) {
        AssistantVisualState.LISTENING -> if (emotion == NexorEmotion.NEUTRAL) NexorEmotion.LISTENING else emotion
        AssistantVisualState.PROCESSING -> if (emotion == NexorEmotion.NEUTRAL) NexorEmotion.THINKING else emotion
        AssistantVisualState.SPEAKING -> if (emotion == NexorEmotion.NEUTRAL) NexorEmotion.SPEAKING else emotion
        AssistantVisualState.ERROR -> NexorEmotion.CONCERNED
        AssistantVisualState.IDLE, AssistantVisualState.WAITING -> emotion
    }

    Box(
        modifier = modifier.size(avatarSize).testTag("animated_voice_orb"),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(avatarSize)) {
            val w = size.width
            val h = size.height
            val cyanGlow = when (effectiveEmotion) {
                NexorEmotion.CONCERNED -> Color(0xFFFFB74D)
                NexorEmotion.ANGRY -> Color(0xFFFF5252)
                NexorEmotion.LISTENING -> Color(0xFF39FF14)
                NexorEmotion.HAPPY, NexorEmotion.LAUGHING, NexorEmotion.EXCITED -> Color(0xFF00FFCC)
                else -> Color(0xFF00E5FF)
            }
            val robotWhite = Color(0xFFF2F5F8)
            val screenBlack = Color(0xFF080C10)

            val headWidth = w * 0.82f
            val headHeight = h * 0.58f
            val headLeft = (w - headWidth) / 2f
            val headTop = (h - headHeight) / 2f + floatOffsetY

            // 1. Floating Arms & Legs (White rounded pods with glowing tips)
            drawRoundRect(
                color = robotWhite,
                topLeft = Offset(headLeft - w * 0.16f, headTop + headHeight * 0.35f),
                size = Size(w * 0.18f, h * 0.18f),
                cornerRadius = CornerRadius(16.dp.toPx(), 16.dp.toPx())
            )
            drawCircle(
                color = cyanGlow,
                radius = 3.dp.toPx(),
                center = Offset(headLeft - w * 0.08f, headTop + headHeight * 0.52f)
            )

            drawRoundRect(
                color = robotWhite,
                topLeft = Offset(headLeft + headWidth - w * 0.02f, headTop + headHeight * 0.35f),
                size = Size(w * 0.18f, h * 0.18f),
                cornerRadius = CornerRadius(16.dp.toPx(), 16.dp.toPx())
            )
            drawCircle(
                color = cyanGlow,
                radius = 3.dp.toPx(),
                center = Offset(headLeft + headWidth + w * 0.08f, headTop + headHeight * 0.52f)
            )

            drawRoundRect(
                color = robotWhite,
                topLeft = Offset(headLeft + headWidth * 0.22f, headTop + headHeight - 2.dp.toPx()),
                size = Size(w * 0.20f, h * 0.22f),
                cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx())
            )
            drawRect(
                color = cyanGlow,
                topLeft = Offset(headLeft + headWidth * 0.22f, headTop + headHeight + h * 0.18f),
                size = Size(w * 0.20f, 3.dp.toPx())
            )

            drawRoundRect(
                color = robotWhite,
                topLeft = Offset(headLeft + headWidth * 0.58f, headTop + headHeight - 2.dp.toPx()),
                size = Size(w * 0.20f, h * 0.22f),
                cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx())
            )
            drawRect(
                color = cyanGlow,
                topLeft = Offset(headLeft + headWidth * 0.58f, headTop + headHeight + h * 0.18f),
                size = Size(w * 0.20f, 3.dp.toPx())
            )

            // 2. Main Rounded Rectangular Head Shell
            drawRoundRect(
                color = robotWhite,
                topLeft = Offset(headLeft, headTop),
                size = Size(headWidth, headHeight),
                cornerRadius = CornerRadius(28.dp.toPx(), 28.dp.toPx())
            )
            drawRoundRect(
                color = cyanGlow.copy(alpha = 0.35f),
                topLeft = Offset(headLeft, headTop),
                size = Size(headWidth, headHeight),
                cornerRadius = CornerRadius(28.dp.toPx(), 28.dp.toPx()),
                style = Stroke(width = 2.dp.toPx())
            )

            // 3. Black Digital Display Screen
            val screenWidth = headWidth * 0.82f
            val screenHeight = headHeight * 0.68f
            val screenLeft = headLeft + (headWidth - screenWidth) / 2f
            val screenTop = headTop + (headHeight - screenHeight) / 2f

            drawRoundRect(
                color = screenBlack,
                topLeft = Offset(screenLeft, screenTop),
                size = Size(screenWidth, screenHeight),
                cornerRadius = CornerRadius(20.dp.toPx(), 20.dp.toPx())
            )

            // 4. Three Status Lights
            val lightY = headTop + headHeight * 0.78f
            val lightStartX = headLeft + headWidth * 0.70f
            for (i in 0..2) {
                val activeLight = when (effectiveEmotion) {
                    NexorEmotion.THINKING -> ((thinkingOrbit + 1f) * 1.5f).toInt().coerceIn(0, 2) == i
                    else -> true
                }
                drawCircle(
                    color = if (activeLight) cyanGlow else cyanGlow.copy(alpha = 0.25f),
                    radius = 2.5.dp.toPx(),
                    center = Offset(lightStartX + i * 7.dp.toPx(), lightY)
                )
            }

            // 5. Emotional Eyes + Reactive Digital Mouth
            val eyeCenterY = screenTop + screenHeight * 0.39f
            val leftEyeCenterX = screenLeft + screenWidth * 0.32f
            val rightEyeCenterX = screenLeft + screenWidth * 0.68f
            val blinkScale = if (blinkAnim > 0.94f) 0.14f else 1f
            val eyeRadius = w * 0.082f * blinkScale

            val isSpeaking = visualState == AssistantVisualState.SPEAKING || audioRms > 0.08f
            val actualGlowColor = if (isSpeaking) cyanGlow.copy(alpha = 1f) else cyanGlow

            drawRobotEyes(
                emotion = effectiveEmotion,
                leftX = leftEyeCenterX,
                rightX = rightEyeCenterX,
                y = eyeCenterY,
                radius = eyeRadius,
                glowColor = actualGlowColor,
                pulse = if (isSpeaking) pulseAnim else 1f,
                thinkingOffset = thinkingOrbit
            )

            drawRobotMouth(
                emotion = effectiveEmotion,
                centerX = screenLeft + screenWidth * 0.50f,
                centerY = screenTop + screenHeight * 0.74f,
                width = screenWidth * 0.42f,
                glowColor = actualGlowColor,
                isSpeaking = isSpeaking,
                audioRms = audioRms,
                pulse = pulseAnim,
                thinkingOffset = thinkingOrbit
            )
        }
    }
}

private fun DrawScope.drawRobotEyes(
    emotion: NexorEmotion,
    leftX: Float,
    rightX: Float,
    y: Float,
    radius: Float,
    glowColor: Color,
    pulse: Float,
    thinkingOffset: Float
) {
    val adjustedRadius = radius * pulse

    when (emotion) {
        NexorEmotion.HAPPY, NexorEmotion.LAUGHING, NexorEmotion.EXCITED -> {
            val pathLeft = Path().apply {
                moveTo(leftX - adjustedRadius, y + adjustedRadius * 0.4f)
                quadraticTo(leftX, y - adjustedRadius * 1.25f, leftX + adjustedRadius, y + adjustedRadius * 0.4f)
            }
            val pathRight = Path().apply {
                moveTo(rightX - adjustedRadius, y + adjustedRadius * 0.4f)
                quadraticTo(rightX, y - adjustedRadius * 1.25f, rightX + adjustedRadius, y + adjustedRadius * 0.4f)
            }
            drawPath(pathLeft, glowColor, style = Stroke(width = 4.dp.toPx()))
            drawPath(pathRight, glowColor, style = Stroke(width = 4.dp.toPx()))
        }
        NexorEmotion.ANGRY -> {
            drawCircle(glowColor, radius = adjustedRadius * 0.85f, center = Offset(leftX, y))
            drawCircle(glowColor, radius = adjustedRadius * 0.85f, center = Offset(rightX, y))
            drawLine(Color(0xFF080C10), Offset(leftX - adjustedRadius, y - adjustedRadius), Offset(leftX + adjustedRadius, y - adjustedRadius * 0.25f), strokeWidth = 4.dp.toPx())
            drawLine(Color(0xFF080C10), Offset(rightX - adjustedRadius, y - adjustedRadius * 0.25f), Offset(rightX + adjustedRadius, y - adjustedRadius), strokeWidth = 4.dp.toPx())
        }
        NexorEmotion.SAD -> {
            val pathLeft = Path().apply {
                moveTo(leftX - adjustedRadius, y - adjustedRadius * 0.3f)
                quadraticTo(leftX, y + adjustedRadius * 1.05f, leftX + adjustedRadius, y - adjustedRadius * 0.3f)
            }
            val pathRight = Path().apply {
                moveTo(rightX - adjustedRadius, y - adjustedRadius * 0.3f)
                quadraticTo(rightX, y + adjustedRadius * 1.05f, rightX + adjustedRadius, y - adjustedRadius * 0.3f)
            }
            drawPath(pathLeft, glowColor, style = Stroke(width = 3.5.dp.toPx()))
            drawPath(pathRight, glowColor, style = Stroke(width = 3.5.dp.toPx()))
        }
        NexorEmotion.CONCERNED -> {
            drawCircle(glowColor, radius = adjustedRadius * 0.9f, center = Offset(leftX, y))
            drawCircle(glowColor, radius = adjustedRadius * 0.9f, center = Offset(rightX, y))
            // Raised inner worried brows
            drawLine(glowColor, Offset(leftX - adjustedRadius, y - adjustedRadius * 0.9f), Offset(leftX + adjustedRadius * 0.6f, y - adjustedRadius * 1.35f), strokeWidth = 2.5.dp.toPx())
            drawLine(glowColor, Offset(rightX - adjustedRadius * 0.6f, y - adjustedRadius * 1.35f), Offset(rightX + adjustedRadius, y - adjustedRadius * 0.9f), strokeWidth = 2.5.dp.toPx())
        }
        NexorEmotion.THINKING -> {
            // Left eye slightly squinted, right eye scanning smoothly
            drawRoundRect(
                color = glowColor,
                topLeft = Offset(leftX - adjustedRadius, y - adjustedRadius * 0.35f),
                size = Size(adjustedRadius * 2f, adjustedRadius * 0.7f),
                cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
            )
            drawCircle(
                color = glowColor,
                radius = adjustedRadius * 0.95f,
                center = Offset(rightX + thinkingOffset * adjustedRadius * 0.35f, y - adjustedRadius * 0.25f)
            )
            drawCircle(
                color = Color(0xFF080C10),
                radius = adjustedRadius * 0.32f,
                center = Offset(rightX + thinkingOffset * adjustedRadius * 0.55f, y - adjustedRadius * 0.3f)
            )
        }
        NexorEmotion.LISTENING -> {
            // Focused concentric listening eyes
            drawCircle(glowColor.copy(alpha = 0.35f), radius = adjustedRadius * 1.35f, center = Offset(leftX, y))
            drawCircle(glowColor.copy(alpha = 0.35f), radius = adjustedRadius * 1.35f, center = Offset(rightX, y))
            drawCircle(glowColor, radius = adjustedRadius * 0.95f, center = Offset(leftX, y))
            drawCircle(glowColor, radius = adjustedRadius * 0.95f, center = Offset(rightX, y))
            drawCircle(Color.White, radius = adjustedRadius * 0.3f, center = Offset(leftX - adjustedRadius * 0.2f, y - adjustedRadius * 0.2f))
            drawCircle(Color.White, radius = adjustedRadius * 0.3f, center = Offset(rightX - adjustedRadius * 0.2f, y - adjustedRadius * 0.2f))
        }
        NexorEmotion.SURPRISED -> {
            drawCircle(glowColor, radius = adjustedRadius * 1.15f, center = Offset(leftX, y))
            drawCircle(glowColor, radius = adjustedRadius * 1.15f, center = Offset(rightX, y))
            drawCircle(Color(0xFF080C10), radius = adjustedRadius * 0.45f, center = Offset(leftX, y))
            drawCircle(Color(0xFF080C10), radius = adjustedRadius * 0.45f, center = Offset(rightX, y))
        }
        NexorEmotion.PLAYFUL, NexorEmotion.SARCASTIC -> {
            drawCircle(glowColor, radius = adjustedRadius * 0.9f, center = Offset(leftX, y))
            drawRoundRect(
                color = glowColor,
                topLeft = Offset(rightX - adjustedRadius * 0.8f, y - adjustedRadius * 0.18f),
                size = Size(adjustedRadius * 1.6f, adjustedRadius * 0.36f),
                cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
            )
        }
        NexorEmotion.CURIOUS -> {
            drawCircle(glowColor, radius = adjustedRadius * 0.85f, center = Offset(leftX, y))
            drawCircle(glowColor, radius = adjustedRadius * 1.08f, center = Offset(rightX, y - adjustedRadius * 0.15f))
        }
        else -> {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White, glowColor, glowColor.copy(alpha = 0.4f)),
                    center = Offset(leftX, y),
                    radius = adjustedRadius.coerceAtLeast(1f)
                ),
                radius = adjustedRadius,
                center = Offset(leftX, y)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White, glowColor, glowColor.copy(alpha = 0.4f)),
                    center = Offset(rightX, y),
                    radius = adjustedRadius.coerceAtLeast(1f)
                ),
                radius = adjustedRadius,
                center = Offset(rightX, y)
            )
        }
    }
}

private fun DrawScope.drawRobotMouth(
    emotion: NexorEmotion,
    centerX: Float,
    centerY: Float,
    width: Float,
    glowColor: Color,
    isSpeaking: Boolean,
    audioRms: Float,
    pulse: Float,
    thinkingOffset: Float
) {
    if (isSpeaking || emotion == NexorEmotion.SPEAKING) {
        // Real-time multi-bar speech waveform mouth synced to audioRms & pulse
        val barCount = 5
        val spacing = width / barCount
        val energy = (audioRms.coerceIn(0.15f, 1f) * pulse).coerceIn(0.2f, 1.3f)
        for (i in 0 until barCount) {
            val weight = when (i) {
                2 -> 1.0f
                1, 3 -> 0.72f
                else -> 0.45f
            }
            val barH = (5.dp.toPx() + 10.dp.toPx() * energy * weight).coerceAtMost(18.dp.toPx())
            val x = centerX - width / 2f + spacing * i + spacing * 0.25f
            drawRoundRect(
                color = glowColor,
                topLeft = Offset(x, centerY - barH / 2f),
                size = Size(spacing * 0.5f, barH),
                cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
            )
        }
        return
    }

    when (emotion) {
        NexorEmotion.HAPPY, NexorEmotion.LAUGHING, NexorEmotion.EXCITED, NexorEmotion.CARING, NexorEmotion.PLAYFUL -> {
            val smile = Path().apply {
                moveTo(centerX - width * 0.45f, centerY - 2.dp.toPx())
                quadraticTo(centerX, centerY + 8.dp.toPx(), centerX + width * 0.45f, centerY - 2.dp.toPx())
            }
            drawPath(smile, glowColor, style = Stroke(width = 3.dp.toPx()))
        }
        NexorEmotion.SAD, NexorEmotion.ANGRY, NexorEmotion.CONCERNED -> {
            val frown = Path().apply {
                moveTo(centerX - width * 0.4f, centerY + 4.dp.toPx())
                quadraticTo(centerX, centerY - 5.dp.toPx(), centerX + width * 0.4f, centerY + 4.dp.toPx())
            }
            drawPath(frown, glowColor, style = Stroke(width = 3.dp.toPx()))
        }
        NexorEmotion.SURPRISED -> {
            drawCircle(glowColor, radius = 5.dp.toPx(), center = Offset(centerX, centerY), style = Stroke(width = 2.5.dp.toPx()))
        }
        NexorEmotion.THINKING -> {
            val x = centerX + thinkingOffset * (width * 0.22f)
            drawRoundRect(
                color = glowColor,
                topLeft = Offset(x - width * 0.16f, centerY - 1.5.dp.toPx()),
                size = Size(width * 0.32f, 3.dp.toPx()),
                cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
            )
        }
        else -> {
            drawRoundRect(
                color = glowColor.copy(alpha = 0.85f),
                topLeft = Offset(centerX - width * 0.35f, centerY - 1.5.dp.toPx()),
                size = Size(width * 0.7f, 3.dp.toPx()),
                cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
            )
        }
    }
}
