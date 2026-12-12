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

/**
 * Pure face-only robotic companion avatar for NEXOR.
 * Perfectly matches the reference identity:
 * - Rounded white ceramic outer shell with mechanical side speaker pods.
 * - Glossy black digital face screen.
 * - Expressive cyan LED eyes and animated digital mouth.
 * - No humanoid torso, arms, hands, or legs.
 */
@Composable
fun EmotionalRobotAvatar(
    emotion: NexorEmotion = NexorEmotion.NEUTRAL,
    visualState: AssistantVisualState = AssistantVisualState.IDLE,
    audioRms: Float = 0f,
    avatarSize: Dp = 190.dp,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "robotFaceIdle")

    val floatOffsetY by infiniteTransition.animateFloat(
        initialValue = -5f,
        targetValue = 5f,
        animationSpec = infiniteRepeatable(
            animation = tween(1800, easing = androidx.compose.animation.core.FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "floatingHeadBob"
    )

    val blinkAnim by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(3400),
            repeatMode = RepeatMode.Restart
        ),
        label = "blinking"
    )

    val pulseAnim by infiniteTransition.animateFloat(
        initialValue = 0.82f,
        targetValue = 1.20f,
        animationSpec = infiniteRepeatable(
            animation = tween(480),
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
            val robotWhite = Color(0xFFF4F7FB)
            val shellShadow = Color(0xFF101820)
            val screenBlack = Color(0xFF06090E)

            // Center the floating head
            val headWidth = w * 0.86f
            val headHeight = h * 0.72f
            val headLeft = (w - headWidth) / 2f
            val headTop = (h - headHeight) / 2f + floatOffsetY

            // 1. Mechanical Side Speaker Pods / Ear Modules
            val podWidth = w * 0.12f
            val podHeight = h * 0.32f
            val podTop = headTop + (headHeight - podHeight) / 2f

            // Left Pod
            drawRoundRect(
                color = shellShadow,
                topLeft = Offset(headLeft - podWidth * 0.6f, podTop),
                size = Size(podWidth * 1.2f, podHeight),
                cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx())
            )
            drawRoundRect(
                color = robotWhite,
                topLeft = Offset(headLeft - podWidth * 0.4f, podTop + 3.dp.toPx()),
                size = Size(podWidth, podHeight - 6.dp.toPx()),
                cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx())
            )
            drawCircle(
                color = cyanGlow,
                radius = 3.dp.toPx(),
                center = Offset(headLeft, podTop + podHeight * 0.5f)
            )

            // Right Pod
            drawRoundRect(
                color = shellShadow,
                topLeft = Offset(headLeft + headWidth - podWidth * 0.6f, podTop),
                size = Size(podWidth * 1.2f, podHeight),
                cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx())
            )
            drawRoundRect(
                color = robotWhite,
                topLeft = Offset(headLeft + headWidth - podWidth * 0.8f, podTop + 3.dp.toPx()),
                size = Size(podWidth, podHeight - 6.dp.toPx()),
                cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx())
            )
            drawCircle(
                color = cyanGlow,
                radius = 3.dp.toPx(),
                center = Offset(headLeft + headWidth, podTop + podHeight * 0.5f)
            )

            // 2. Rounded White Ceramic Main Head Shell
            drawRoundRect(
                color = shellShadow,
                topLeft = Offset(headLeft, headTop + 4.dp.toPx()),
                size = Size(headWidth, headHeight),
                cornerRadius = CornerRadius(36.dp.toPx(), 36.dp.toPx())
            )
            drawRoundRect(
                color = robotWhite,
                topLeft = Offset(headLeft, headTop),
                size = Size(headWidth, headHeight),
                cornerRadius = CornerRadius(36.dp.toPx(), 36.dp.toPx())
            )
            // Subtle top highlight sheen
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.White.copy(alpha = 0.5f), Color.Transparent),
                    startY = headTop,
                    endY = headTop + headHeight * 0.35f
                ),
                topLeft = Offset(headLeft + 4.dp.toPx(), headTop + 2.dp.toPx()),
                size = Size(headWidth - 8.dp.toPx(), headHeight * 0.35f),
                cornerRadius = CornerRadius(32.dp.toPx(), 32.dp.toPx())
            )

            // 3. Glossy Black Digital Face Display Screen
            val screenWidth = headWidth * 0.80f
            val screenHeight = headHeight * 0.64f
            val screenLeft = headLeft + (headWidth - screenWidth) / 2f
            val screenTop = headTop + (headHeight - screenHeight) / 2f + 2.dp.toPx()

            drawRoundRect(
                color = screenBlack,
                topLeft = Offset(screenLeft, screenTop),
                size = Size(screenWidth, screenHeight),
                cornerRadius = CornerRadius(24.dp.toPx(), 24.dp.toPx())
            )
            drawRoundRect(
                color = cyanGlow.copy(alpha = 0.3f),
                topLeft = Offset(screenLeft, screenTop),
                size = Size(screenWidth, screenHeight),
                cornerRadius = CornerRadius(24.dp.toPx(), 24.dp.toPx()),
                style = Stroke(width = 1.5.dp.toPx())
            )

            // 4. Emotional LED Eyes + Reactive Digital Mouth inside Face Screen
            val eyeCenterY = screenTop + screenHeight * 0.38f
            val leftEyeCenterX = screenLeft + screenWidth * 0.32f
            val rightEyeCenterX = screenLeft + screenWidth * 0.68f
            val blinkScale = if (blinkAnim > 0.94f) 0.12f else 1f
            val eyeRadius = w * 0.080f * blinkScale

            val isSpeaking = visualState == AssistantVisualState.SPEAKING || audioRms > 0.08f
            val actualGlowColor = if (isSpeaking) cyanGlow.copy(alpha = 1f) else cyanGlow

            drawRobotFaceEyes(
                emotion = effectiveEmotion,
                leftX = leftEyeCenterX,
                rightX = rightEyeCenterX,
                y = eyeCenterY,
                radius = eyeRadius,
                glowColor = actualGlowColor,
                pulse = if (isSpeaking) pulseAnim else 1f,
                thinkingOffset = thinkingOrbit
            )

            drawRobotFaceMouth(
                emotion = effectiveEmotion,
                centerX = screenLeft + screenWidth * 0.50f,
                centerY = screenTop + screenHeight * 0.74f,
                width = screenWidth * 0.44f,
                glowColor = actualGlowColor,
                isSpeaking = isSpeaking,
                audioRms = audioRms,
                pulse = pulseAnim,
                thinkingOffset = thinkingOrbit
            )
        }
    }
}

private fun DrawScope.drawRobotFaceEyes(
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
                quadraticTo(leftX, y - adjustedRadius * 1.3f, leftX + adjustedRadius, y + adjustedRadius * 0.4f)
            }
            val pathRight = Path().apply {
                moveTo(rightX - adjustedRadius, y + adjustedRadius * 0.4f)
                quadraticTo(rightX, y - adjustedRadius * 1.3f, rightX + adjustedRadius, y + adjustedRadius * 0.4f)
            }
            drawPath(pathLeft, glowColor, style = Stroke(width = 4.dp.toPx()))
            drawPath(pathRight, glowColor, style = Stroke(width = 4.dp.toPx()))
        }
        NexorEmotion.ANGRY -> {
            drawCircle(glowColor, radius = adjustedRadius * 0.85f, center = Offset(leftX, y))
            drawCircle(glowColor, radius = adjustedRadius * 0.85f, center = Offset(rightX, y))
            drawLine(Color(0xFF06090E), Offset(leftX - adjustedRadius, y - adjustedRadius), Offset(leftX + adjustedRadius, y - adjustedRadius * 0.25f), strokeWidth = 4.dp.toPx())
            drawLine(Color(0xFF06090E), Offset(rightX - adjustedRadius, y - adjustedRadius * 0.25f), Offset(rightX + adjustedRadius, y - adjustedRadius), strokeWidth = 4.dp.toPx())
        }
        NexorEmotion.SAD -> {
            val pathLeft = Path().apply {
                moveTo(leftX - adjustedRadius, y - adjustedRadius * 0.3f)
                quadraticTo(leftX, y + adjustedRadius * 1.1f, leftX + adjustedRadius, y - adjustedRadius * 0.3f)
            }
            val pathRight = Path().apply {
                moveTo(rightX - adjustedRadius, y - adjustedRadius * 0.3f)
                quadraticTo(rightX, y + adjustedRadius * 1.1f, rightX + adjustedRadius, y - adjustedRadius * 0.3f)
            }
            drawPath(pathLeft, glowColor, style = Stroke(width = 3.5.dp.toPx()))
            drawPath(pathRight, glowColor, style = Stroke(width = 3.5.dp.toPx()))
        }
        NexorEmotion.CONCERNED -> {
            drawCircle(glowColor, radius = adjustedRadius * 0.9f, center = Offset(leftX, y))
            drawCircle(glowColor, radius = adjustedRadius * 0.9f, center = Offset(rightX, y))
            drawLine(glowColor, Offset(leftX - adjustedRadius, y - adjustedRadius * 0.9f), Offset(leftX + adjustedRadius * 0.6f, y - adjustedRadius * 1.35f), strokeWidth = 2.5.dp.toPx())
            drawLine(glowColor, Offset(rightX - adjustedRadius * 0.6f, y - adjustedRadius * 1.35f), Offset(rightX + adjustedRadius, y - adjustedRadius * 0.9f), strokeWidth = 2.5.dp.toPx())
        }
        NexorEmotion.THINKING -> {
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
                color = Color(0xFF06090E),
                radius = adjustedRadius * 0.32f,
                center = Offset(rightX + thinkingOffset * adjustedRadius * 0.55f, y - adjustedRadius * 0.3f)
            )
        }
        NexorEmotion.LISTENING -> {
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
            drawCircle(Color(0xFF06090E), radius = adjustedRadius * 0.45f, center = Offset(leftX, y))
            drawCircle(Color(0xFF06090E), radius = adjustedRadius * 0.45f, center = Offset(rightX, y))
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

private fun DrawScope.drawRobotFaceMouth(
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
