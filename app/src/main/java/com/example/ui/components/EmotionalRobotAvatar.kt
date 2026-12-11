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
        initialValue = 1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(3500),
            repeatMode = RepeatMode.Reverse
        ),
        label = "blinking"
    )

    val pulseAnim by infiniteTransition.animateFloat(
        initialValue = 0.8f,
        targetValue = 1.2f,
        animationSpec = infiniteRepeatable(
            animation = tween(600),
            repeatMode = RepeatMode.Reverse
        ),
        label = "speakingPulse"
    )

    Box(
        modifier = modifier.size(avatarSize).testTag("animated_voice_orb"),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(avatarSize)) {
            val w = size.width
            val h = size.height
            val cyanGlow = Color(0xFF00E5FF)
            val robotWhite = Color(0xFFF2F5F8)
            val screenBlack = Color(0xFF080C10)

            val headWidth = w * 0.82f
            val headHeight = h * 0.58f
            val headLeft = (w - headWidth) / 2f
            val headTop = (h - headHeight) / 2f + floatOffsetY

            // 1. Floating Arms & Legs (White rounded pods with cyan tips)
            // Left Arm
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

            // Right Arm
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

            // Left Leg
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

            // Right Leg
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

            // 2. Main Rounded Rectangular Head Shell (White)
            drawRoundRect(
                color = robotWhite,
                topLeft = Offset(headLeft, headTop),
                size = Size(headWidth, headHeight),
                cornerRadius = CornerRadius(28.dp.toPx(), 28.dp.toPx())
            )

            // Head inner shadow / border depth
            drawRoundRect(
                color = Color(0xFFD4DCE6),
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

            // 4. Three Cyan Indicator Lights on Lower Right of Head
            val lightY = headTop + headHeight * 0.78f
            val lightStartX = headLeft + headWidth * 0.70f
            for (i in 0..2) {
                drawCircle(
                    color = cyanGlow,
                    radius = 2.5.dp.toPx(),
                    center = Offset(lightStartX + i * 7.dp.toPx(), lightY)
                )
            }

            // 5. Emotional Eyes & Face Expressions
            val eyeCenterY = screenTop + screenHeight * 0.44f
            val leftEyeCenterX = screenLeft + screenWidth * 0.32f
            val rightEyeCenterX = screenLeft + screenWidth * 0.68f
            val eyeRadius = w * 0.085f * if (blinkAnim < 0.2f) 0.1f else 1f

            val isSpeaking = visualState == AssistantVisualState.SPEAKING || audioRms > 0.1f
            val actualGlowColor = if (isSpeaking) Color(0xFF00FFFF) else cyanGlow

            drawRobotEyes(
                emotion = emotion,
                leftX = leftEyeCenterX,
                rightX = rightEyeCenterX,
                y = eyeCenterY,
                radius = eyeRadius,
                glowColor = actualGlowColor,
                pulse = if (isSpeaking) pulseAnim else 1f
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
    pulse: Float
) {
    val adjustedRadius = radius * pulse

    when (emotion) {
        NexorEmotion.HAPPY, NexorEmotion.LAUGHING -> {
            // Upward curved happy eyes (^_^)
            val pathLeft = Path().apply {
                moveTo(leftX - adjustedRadius, y + adjustedRadius * 0.4f)
                quadraticTo(leftX, y - adjustedRadius * 1.2f, leftX + adjustedRadius, y + adjustedRadius * 0.4f)
            }
            val pathRight = Path().apply {
                moveTo(rightX - adjustedRadius, y + adjustedRadius * 0.4f)
                quadraticTo(rightX, y - adjustedRadius * 1.2f, rightX + adjustedRadius, y + adjustedRadius * 0.4f)
            }
            drawPath(pathLeft, glowColor, style = Stroke(width = 4.dp.toPx()))
            drawPath(pathRight, glowColor, style = Stroke(width = 4.dp.toPx()))
        }
        NexorEmotion.ANGRY -> {
            // Inward tilted fierce eyes (\ /)
            drawCircle(glowColor, radius = adjustedRadius * 0.85f, center = Offset(leftX, y))
            drawCircle(glowColor, radius = adjustedRadius * 0.85f, center = Offset(rightX, y))
            // Angry brow lines
            drawLine(Color.Black, Offset(leftX - radius, y - radius), Offset(leftX + radius, y - radius * 0.3f), strokeWidth = 4.dp.toPx())
            drawLine(Color.Black, Offset(rightX - radius, y - radius * 0.3f), Offset(rightX + radius, y - radius), strokeWidth = 4.dp.toPx())
        }
        NexorEmotion.SAD -> {
            // Downward sad curves (/ \)
            val pathLeft = Path().apply {
                moveTo(leftX - adjustedRadius, y - adjustedRadius * 0.3f)
                quadraticTo(leftX, y + adjustedRadius * 1.1f, leftX + adjustedRadius, y - adjustedRadius * 0.3f)
            }
            val pathRight = Path().apply {
                moveTo(rightX - adjustedRadius, y - adjustedRadius * 0.3f)
                quadraticTo(rightX, y + adjustedRadius * 1.1f, rightX + adjustedRadius, y - adjustedRadius * 0.3f)
            }
            drawPath(pathLeft, glowColor, style = Stroke(width = 4.dp.toPx()))
            drawPath(pathRight, glowColor, style = Stroke(width = 4.dp.toPx()))
        }
        NexorEmotion.SURPRISED -> {
            // Wide circular eyes (O O)
            drawCircle(glowColor, radius = adjustedRadius * 1.15f, center = Offset(leftX, y))
            drawCircle(glowColor, radius = adjustedRadius * 1.15f, center = Offset(rightX, y))
            drawCircle(Color.Black, radius = adjustedRadius * 0.45f, center = Offset(leftX, y))
            drawCircle(Color.Black, radius = adjustedRadius * 0.45f, center = Offset(rightX, y))
        }
        NexorEmotion.PLAYFUL, NexorEmotion.SARCASTIC -> {
            // Wink / playful eyes (^ .)
            drawCircle(glowColor, radius = adjustedRadius * 0.9f, center = Offset(leftX, y))
            drawCircle(glowColor, radius = adjustedRadius * 0.5f, center = Offset(rightX, y))
        }
        NexorEmotion.CURIOUS -> {
            // One normal, one raised/tilted eye
            drawCircle(glowColor, radius = adjustedRadius * 0.9f, center = Offset(leftX, y))
            drawCircle(glowColor, radius = adjustedRadius * 1.05f, center = Offset(rightX, y))
        }
        else -> {
            // Default glowing cyan eyes
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White, glowColor, glowColor.copy(alpha = 0.4f)),
                    center = Offset(leftX, y),
                    radius = adjustedRadius
                ),
                radius = adjustedRadius,
                center = Offset(leftX, y)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White, glowColor, glowColor.copy(alpha = 0.4f)),
                    center = Offset(rightX, y),
                    radius = adjustedRadius
                ),
                radius = adjustedRadius,
                center = Offset(rightX, y)
            )
        }
    }
}
