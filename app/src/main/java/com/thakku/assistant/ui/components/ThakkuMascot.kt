package com.thakku.assistant.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.thakku.assistant.ui.theme.ThakkuColors

enum class MascotMood {
    HAPPY,
    EXCITED,
    CURIOUS,
    CONFUSED,
    THINKING,
    LISTENING,
    TALKING,
    SLEEPY,
    SAD,
    PLAYFUL,
    CELEBRATING,
    WORKING,
    DONE
}

@Composable
fun ThakkuMascot(
    mood: MascotMood,
    modifier: Modifier = Modifier.size(160.dp),
    onPet: (() -> Unit)? = null
) {
    val infiniteTransition = rememberInfiniteTransition(label = "mascot")

    // Interactive 3D touch responsive tilt
    var touchTiltX by remember { mutableFloatStateOf(0f) }
    var touchTiltY by remember { mutableFloatStateOf(0f) }

    val animatedTiltX by animateFloatAsState(targetValue = touchTiltX, animationSpec = spring(stiffness = Spring.StiffnessLow), label = "tiltX")
    val animatedTiltY by animateFloatAsState(targetValue = touchTiltY, animationSpec = spring(stiffness = Spring.StiffnessLow), label = "tiltY")

    // Sprout bounce animation
    val sproutBounce by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = when (mood) {
            MascotMood.EXCITED, MascotMood.CELEBRATING -> 14f
            MascotMood.WORKING, MascotMood.PLAYFUL -> 10f
            MascotMood.THINKING, MascotMood.CURIOUS -> 7f
            MascotMood.SAD -> -5f // drooping
            MascotMood.SLEEPY -> 1f
            else -> 5f
        },
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (mood) {
                    MascotMood.EXCITED, MascotMood.CELEBRATING -> 320
                    MascotMood.WORKING, MascotMood.TALKING -> 420
                    MascotMood.SLEEPY -> 1300
                    else -> 700
                },
                easing = FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "sprout"
    )

    // 3D breathing / floating
    val bodyFloat by infiniteTransition.animateFloat(
        initialValue = -3f,
        targetValue = if (mood == MascotMood.EXCITED || mood == MascotMood.CELEBRATING) 5f else 3f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "bodyFloat"
    )

    // Mouth / speech oscillation for TALKING
    val talkingWave by infiniteTransition.animateFloat(
        initialValue = 0.2f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(200, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "talkingWave"
    )

    // Visor eye pulse for THINKING / LISTENING
    val visorPulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(550, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "visorPulse"
    )

    // Confetti rotation for CELEBRATING
    val confettiRotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(4000, easing = LinearEasing)
        ),
        label = "confetti"
    )

    Box(
        modifier = modifier
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onPet?.invoke() }
                )
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDrag = { change, dragAmount ->
                        change.consume()
                        touchTiltX = (touchTiltX + dragAmount.x * 0.08f).coerceIn(-15f, 15f)
                        touchTiltY = (touchTiltY + dragAmount.y * 0.08f).coerceIn(-15f, 15f)
                    },
                    onDragEnd = {
                        touchTiltX = 0f
                        touchTiltY = 0f
                    },
                    onDragCancel = {
                        touchTiltX = 0f
                        touchTiltY = 0f
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height

            val shiftX = animatedTiltX
            val shiftY = animatedTiltY + bodyFloat

            // 1. 3D Floating Shadow on ground
            drawOval(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.Black.copy(alpha = 0.45f),
                        Color.Black.copy(alpha = 0.15f),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.5f, h * 0.90f),
                    radius = w * 0.35f
                ),
                topLeft = Offset(w * 0.20f, h * 0.84f),
                size = Size(w * 0.60f, h * 0.12f)
            )

            // Confetti particles for CELEBRATING (Smoky silver/frosted confetti)
            if (mood == MascotMood.CELEBRATING) {
                val confettiColors = listOf(
                    ThakkuColors.FrostedWhite,
                    ThakkuColors.SilverAccent,
                    ThakkuColors.TextSecondary,
                    Color(0x99FFFFFF),
                    Color(0xFFE2E4E9)
                )
                for (i in 0..7) {
                    val angle = Math.toRadians((i * 45.0 + confettiRotation))
                    val dist = w * 0.44f
                    val cx = w * 0.5f + (dist * Math.cos(angle)).toFloat()
                    val cy = h * 0.5f + (dist * Math.sin(angle)).toFloat()
                    drawCircle(
                        color = confettiColors[i % confettiColors.size],
                        radius = w * 0.024f,
                        center = Offset(cx, cy)
                    )
                }
            }

            // Head tilt for CURIOUS mood
            val curiousTilt = if (mood == MascotMood.CURIOUS) w * 0.04f else 0f
            val totalShiftX = shiftX + curiousTilt

            // 2. 3D Outer Hood with spherical depth gradient (Monochrome charcoal/glass)
            val hoodTopLeft = Offset(w * 0.22f + totalShiftX, h * 0.22f + shiftY)
            val hoodSize = Size(w * 0.56f, h * 0.65f)
            val hoodCorner = CornerRadius(w * 0.28f, h * 0.32f)

            // Hood base volumetric radial brush (Curved metallic/glass charcoal reflection)
            drawRoundRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF3E434D), // 3D highlight top-left
                        Color(0xFF22262D), // Base body charcoal
                        Color(0xFF0F1115)  // Deep shadow rim
                    ),
                    center = Offset(hoodTopLeft.x + hoodSize.width * 0.38f, hoodTopLeft.y + hoodSize.height * 0.35f),
                    radius = hoodSize.width * 0.70f
                ),
                topLeft = hoodTopLeft,
                size = hoodSize,
                cornerRadius = hoodCorner
            )

            // 3. 3D Inner Face with ambient occlusion and frosted lighting
            val faceTopLeft = Offset(w * 0.28f + totalShiftX * 1.15f, h * 0.30f + shiftY * 1.1f)
            val faceSize = Size(w * 0.44f, h * 0.48f)
            val faceCorner = CornerRadius(w * 0.22f, h * 0.24f)

            // Inner hood dark recess shadow (3D depth junction)
            drawRoundRect(
                color = Color(0xFF101216),
                topLeft = Offset(faceTopLeft.x - 2f, faceTopLeft.y - 2f),
                size = Size(faceSize.width + 4f, faceSize.height + 4f),
                cornerRadius = CornerRadius(faceCorner.x + 2f, faceCorner.y + 2f)
            )

            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFFFFFFFF), // Top pure frosted light
                        Color(0xFFF0F1F5), // Frosted face surface
                        Color(0xFFD4D6DC)  // Bottom chin shadow
                    ),
                    startY = faceTopLeft.y,
                    endY = faceTopLeft.y + faceSize.height
                ),
                topLeft = faceTopLeft,
                size = faceSize,
                cornerRadius = faceCorner
            )

            // 4. 3D Digital Visor with curved glass specular reflection
            val visorTopLeft = Offset(w * 0.33f + totalShiftX * 1.35f, h * 0.39f + shiftY * 1.25f)
            val visorSize = Size(w * 0.34f, h * 0.24f)
            val visorCorner = CornerRadius(w * 0.10f, h * 0.10f)

            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFF22262D), Color(0xFF121418), Color(0xFF060709)),
                    startY = visorTopLeft.y,
                    endY = visorTopLeft.y + visorSize.height
                ),
                topLeft = visorTopLeft,
                size = visorSize,
                cornerRadius = visorCorner
            )

            // 3D Glass Specular Reflection Highlight (curved arc gleam)
            drawRoundRect(
                brush = Brush.linearGradient(
                    colors = listOf(Color.White.copy(alpha = 0.35f), Color.Transparent),
                    start = Offset(visorTopLeft.x, visorTopLeft.y),
                    end = Offset(visorTopLeft.x + visorSize.width * 0.7f, visorTopLeft.y + visorSize.height * 0.5f)
                ),
                topLeft = Offset(visorTopLeft.x + 4f, visorTopLeft.y + 3f),
                size = Size(visorSize.width - 8f, visorSize.height * 0.38f),
                cornerRadius = CornerRadius(w * 0.08f, w * 0.08f)
            )

            // Visor Rim Metallic Bezel
            drawRoundRect(
                color = Color(0xFF424652),
                topLeft = visorTopLeft,
                size = visorSize,
                cornerRadius = visorCorner,
                style = Stroke(width = 1.8f)
            )

            val eyeColor = if (mood == MascotMood.THINKING || mood == MascotMood.LISTENING) {
                ThakkuColors.FrostedWhite.copy(alpha = visorPulseAlpha)
            } else {
                ThakkuColors.FrostedWhite
            }

            val baseY = visorTopLeft.y + visorSize.height * 0.44f
            val leftEyeX = visorTopLeft.x + visorSize.width * 0.28f
            val rightEyeX = visorTopLeft.x + visorSize.width * 0.72f

            // 5. Visor Eyes (Glowing 3D display)
            when (mood) {
                MascotMood.HAPPY, MascotMood.DONE, MascotMood.CELEBRATING -> {
                    // Smiling arcs
                    drawArc(
                        color = eyeColor,
                        startAngle = 180f,
                        sweepAngle = 180f,
                        useCenter = false,
                        topLeft = Offset(leftEyeX - w * 0.04f, baseY - h * 0.025f),
                        size = Size(w * 0.08f, h * 0.06f),
                        style = Stroke(width = w * 0.032f, cap = StrokeCap.Round)
                    )
                    drawArc(
                        color = eyeColor,
                        startAngle = 180f,
                        sweepAngle = 180f,
                        useCenter = false,
                        topLeft = Offset(rightEyeX - w * 0.04f, baseY - h * 0.025f),
                        size = Size(w * 0.08f, h * 0.06f),
                        style = Stroke(width = w * 0.032f, cap = StrokeCap.Round)
                    )
                }

                MascotMood.EXCITED -> {
                    // Wide open shining 3D star eyes
                    drawCircle(color = ThakkuColors.FrostedWhite, radius = w * 0.045f, center = Offset(leftEyeX, baseY))
                    drawCircle(color = ThakkuColors.Charcoal, radius = w * 0.016f, center = Offset(leftEyeX + 2f, baseY - 2f))
                    drawCircle(color = ThakkuColors.FrostedWhite, radius = w * 0.045f, center = Offset(rightEyeX, baseY))
                    drawCircle(color = ThakkuColors.Charcoal, radius = w * 0.016f, center = Offset(rightEyeX + 2f, baseY - 2f))
                }

                MascotMood.CURIOUS -> {
                    drawCircle(color = eyeColor, radius = w * 0.042f, center = Offset(leftEyeX, baseY - 2f))
                    drawCircle(color = eyeColor, radius = w * 0.028f, center = Offset(rightEyeX, baseY + 2f))
                }

                MascotMood.CONFUSED -> {
                    drawCircle(color = eyeColor, radius = w * 0.038f, center = Offset(leftEyeX, baseY))
                    drawLine(
                        color = eyeColor,
                        start = Offset(rightEyeX - w * 0.03f, baseY),
                        end = Offset(rightEyeX + w * 0.03f, baseY),
                        strokeWidth = w * 0.03f,
                        cap = StrokeCap.Round
                    )
                }

                MascotMood.THINKING -> {
                    // Scanning light dots
                    drawCircle(color = eyeColor, radius = w * 0.024f, center = Offset(leftEyeX - 6f, baseY))
                    drawCircle(color = eyeColor, radius = w * 0.032f, center = Offset(leftEyeX + 6f, baseY))
                    drawCircle(color = eyeColor, radius = w * 0.024f, center = Offset(rightEyeX, baseY))
                }

                MascotMood.LISTENING -> {
                    // Concentric soundwaves on eyes
                    drawArc(
                        color = eyeColor,
                        startAngle = 220f,
                        sweepAngle = 100f,
                        useCenter = false,
                        topLeft = Offset(leftEyeX - w * 0.04f, baseY - h * 0.03f),
                        size = Size(w * 0.08f, h * 0.06f),
                        style = Stroke(width = w * 0.025f, cap = StrokeCap.Round)
                    )
                    drawArc(
                        color = eyeColor,
                        startAngle = 220f,
                        sweepAngle = 100f,
                        useCenter = false,
                        topLeft = Offset(rightEyeX - w * 0.04f, baseY - h * 0.03f),
                        size = Size(w * 0.08f, h * 0.06f),
                        style = Stroke(width = w * 0.025f, cap = StrokeCap.Round)
                    )
                }

                MascotMood.TALKING -> {
                    // Open happy eyes + animated mouth oscillation
                    drawCircle(color = eyeColor, radius = w * 0.036f, center = Offset(leftEyeX, baseY - 2f))
                    drawCircle(color = eyeColor, radius = w * 0.036f, center = Offset(rightEyeX, baseY - 2f))

                    // Mouth waveform below eyes
                    val mouthY = baseY + h * 0.045f
                    drawLine(
                        color = eyeColor,
                        start = Offset(visorTopLeft.x + visorSize.width * 0.40f, mouthY),
                        end = Offset(visorTopLeft.x + visorSize.width * 0.60f, mouthY),
                        strokeWidth = w * 0.022f * talkingWave,
                        cap = StrokeCap.Round
                    )
                }

                MascotMood.SLEEPY -> {
                    // Closed sleepy lines
                    drawLine(
                        color = eyeColor.copy(alpha = 0.7f),
                        start = Offset(leftEyeX - w * 0.035f, baseY),
                        end = Offset(leftEyeX + w * 0.035f, baseY),
                        strokeWidth = w * 0.026f,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = eyeColor.copy(alpha = 0.7f),
                        start = Offset(rightEyeX - w * 0.035f, baseY),
                        end = Offset(rightEyeX + w * 0.035f, baseY),
                        strokeWidth = w * 0.026f,
                        cap = StrokeCap.Round
                    )
                }

                MascotMood.SAD -> {
                    // Inverted downturned arcs
                    drawArc(
                        color = eyeColor,
                        startAngle = 0f,
                        sweepAngle = 180f,
                        useCenter = false,
                        topLeft = Offset(leftEyeX - w * 0.04f, baseY - h * 0.015f),
                        size = Size(w * 0.08f, h * 0.06f),
                        style = Stroke(width = w * 0.03f, cap = StrokeCap.Round)
                    )
                    drawArc(
                        color = eyeColor,
                        startAngle = 0f,
                        sweepAngle = 180f,
                        useCenter = false,
                        topLeft = Offset(rightEyeX - w * 0.04f, baseY - h * 0.015f),
                        size = Size(w * 0.08f, h * 0.06f),
                        style = Stroke(width = w * 0.03f, cap = StrokeCap.Round)
                    )
                }

                MascotMood.PLAYFUL -> {
                    // Wink on left eye, star on right
                    drawLine(
                        color = eyeColor,
                        start = Offset(leftEyeX - w * 0.035f, baseY),
                        end = Offset(leftEyeX + w * 0.035f, baseY),
                        strokeWidth = w * 0.028f,
                        cap = StrokeCap.Round
                    )
                    drawCircle(color = ThakkuColors.FrostedWhite, radius = w * 0.045f, center = Offset(rightEyeX, baseY))
                    drawCircle(color = ThakkuColors.Charcoal, radius = w * 0.018f, center = Offset(rightEyeX, baseY))
                }

                MascotMood.WORKING -> {
                    // Modern horizontal digital scanner visor eye bar
                    drawLine(
                        color = eyeColor,
                        start = Offset(visorTopLeft.x + visorSize.width * 0.20f, baseY),
                        end = Offset(visorTopLeft.x + visorSize.width * 0.80f, baseY),
                        strokeWidth = w * 0.032f,
                        cap = StrokeCap.Round
                    )
                }
            }

            // Cheerful blush spots
            if (mood == MascotMood.HAPPY || mood == MascotMood.EXCITED || mood == MascotMood.PLAYFUL) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFFE2E4E9).copy(alpha = 0.35f), Color.Transparent),
                        center = Offset(faceTopLeft.x + faceSize.width * 0.18f, faceTopLeft.y + faceSize.height * 0.68f),
                        radius = w * 0.045f
                    ),
                    radius = w * 0.045f,
                    center = Offset(faceTopLeft.x + faceSize.width * 0.18f, faceTopLeft.y + faceSize.height * 0.68f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFFE2E4E9).copy(alpha = 0.35f), Color.Transparent),
                        center = Offset(faceTopLeft.x + faceSize.width * 0.82f, faceTopLeft.y + faceSize.height * 0.68f),
                        radius = w * 0.045f
                    ),
                    radius = w * 0.045f,
                    center = Offset(faceTopLeft.x + faceSize.width * 0.82f, faceTopLeft.y + faceSize.height * 0.68f)
                )
            }

            // 6. 3D Layered Headphones on sides (Metallic charcoal/silver)
            val headphoneWiggle = if (mood == MascotMood.PLAYFUL) bodyFloat * 1.5f else 0f

            // Left Earcup with 3D bevel
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(Color(0xFF101216), Color(0xFF2B2F38), Color(0xFF15181E))
                ),
                topLeft = Offset(w * 0.16f + totalShiftX * 0.8f, h * 0.42f + shiftY + headphoneWiggle),
                size = Size(w * 0.08f, h * 0.20f),
                cornerRadius = CornerRadius(8f, 8f)
            )
            // Left earcup metallic rim
            drawRoundRect(
                color = Color(0xFF555A66),
                topLeft = Offset(w * 0.16f + totalShiftX * 0.8f, h * 0.42f + shiftY + headphoneWiggle),
                size = Size(w * 0.08f, h * 0.20f),
                cornerRadius = CornerRadius(8f, 8f),
                style = Stroke(width = 1.5f)
            )
            drawCircle(
                color = ThakkuColors.FrostedWhite,
                radius = w * 0.02f,
                center = Offset(w * 0.20f + totalShiftX * 0.8f, h * 0.52f + shiftY)
            )

            // Right Earcup with 3D bevel
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(Color(0xFF15181E), Color(0xFF2B2F38), Color(0xFF101216))
                ),
                topLeft = Offset(w * 0.76f + totalShiftX * 0.8f, h * 0.42f + shiftY - headphoneWiggle),
                size = Size(w * 0.08f, h * 0.20f),
                cornerRadius = CornerRadius(8f, 8f)
            )
            drawRoundRect(
                color = Color(0xFF555A66),
                topLeft = Offset(w * 0.76f + totalShiftX * 0.8f, h * 0.42f + shiftY - headphoneWiggle),
                size = Size(w * 0.08f, h * 0.20f),
                cornerRadius = CornerRadius(8f, 8f),
                style = Stroke(width = 1.5f)
            )
            drawCircle(
                color = ThakkuColors.FrostedWhite,
                radius = w * 0.02f,
                center = Offset(w * 0.80f + totalShiftX * 0.8f, h * 0.52f + shiftY)
            )

            // 7. 3D Sprout Antenna with volumetric silver curvature & shadow on head
            val sproutBaseX = w * 0.50f + totalShiftX
            val sproutBaseY = h * 0.23f + shiftY
            val sproutTipY = h * 0.08f + shiftY - sproutBounce

            // Sprout contact shadow on top of hood
            drawOval(
                color = Color.Black.copy(alpha = 0.35f),
                topLeft = Offset(sproutBaseX - w * 0.04f, sproutBaseY - h * 0.015f),
                size = Size(w * 0.08f, h * 0.03f)
            )

            // 3D Frosted Silver Leaf / Antenna
            drawOval(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFFFFFFF), // Pure white tip
                        ThakkuColors.SilverAccent,
                        Color(0xFF525763)
                    ),
                    center = Offset(sproutBaseX - 2f, sproutTipY + h * 0.04f),
                    radius = w * 0.06f
                ),
                topLeft = Offset(sproutBaseX - w * 0.045f, sproutTipY),
                size = Size(w * 0.09f, h * 0.12f)
            )
            // Leaf central vein
            drawLine(
                color = Color(0xFF3E434D),
                start = Offset(sproutBaseX, sproutTipY + 4f),
                end = Offset(sproutBaseX, sproutBaseY),
                strokeWidth = w * 0.018f,
                cap = StrokeCap.Round
            )
        }
    }
}
