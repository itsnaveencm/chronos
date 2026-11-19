package com.thakku.assistant.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thakku.assistant.ui.theme.ThakkuColors
import kotlin.math.*
import kotlin.random.Random

enum class EngineState(val label: String) {
    IDLE("ENGINE ACTIVE"),
    LISTENING("LISTENING"),
    PROCESSING("PROCESSING"),
    SPEAKING("SPEAKING"),
    EXECUTING("EXECUTING"),
    OFFLINE("OFFLINE")
}

/**
 * THE CHRONOS ENGINE
 * A large, animated Mechanical Cosmic Hourglass inspired by Greek celestial armillary spheres.
 * Features:
 * - Dual transparent crystal chambers with specular glass reflections
 * - Flowing cosmic silver particles and settling mound
 * - Two counter-rotating Greek astronomical rings with precision mechanical tick engravings
 * - Polished metallic frame, top cap, and base pedestal
 * - Responsive illumination tied to voice, processing, and execution states
 */
@Composable
fun ChronosEngine(
    state: EngineState,
    modifier: Modifier = Modifier
) {
    val isOffline = state == EngineState.OFFLINE
    val isListening = state == EngineState.LISTENING
    val isProcessing = state == EngineState.PROCESSING
    val isSpeaking = state == EngineState.SPEAKING
    val isExecuting = state == EngineState.EXECUTING

    val infiniteTransition = rememberInfiniteTransition(label = "chronosEngine")

    // Astronomical Ring Rotations
    val ringSpeedMultiplier = when {
        isOffline -> 0f
        isProcessing -> 3.5f
        isExecuting -> 2.5f
        isListening -> 1.5f
        else -> 1.0f
    }

    val outerRingAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = (18000 / ringSpeedMultiplier.coerceAtLeast(0.1f)).toInt(),
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "outerRing"
    )

    val innerRingAngle by infiniteTransition.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = (12000 / ringSpeedMultiplier.coerceAtLeast(0.1f)).toInt(),
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "innerRing"
    )

    // Cosmic Sand Particle Flow Animation (0f to 1f cycle)
    val sandFlowCycle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (isOffline) 100000 else if (isProcessing) 600 else 1100,
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "sandCycle"
    )

    // Pulsing Core Luminescence
    val coreGlowAlpha by infiniteTransition.animateFloat(
        initialValue = if (isOffline) 0.08f else 0.25f,
        targetValue = when {
            isOffline -> 0.12f
            isListening -> 0.85f
            isProcessing -> 0.95f
            isSpeaking -> 0.75f
            isExecuting -> 0.90f
            else -> 0.45f
        },
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (isProcessing) 350 else if (isSpeaking) 450 else 1400,
                easing = FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "coreGlow"
    )

    // Fixed particle seeds to avoid allocations during onDraw
    val particleSeeds = remember {
        List(28) {
            Triple(Random.nextFloat(), Random.nextFloat(), Random.nextFloat())
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("chronos_engine_stage"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        // Hourglass Canvas suspended in space
        Box(
            modifier = Modifier
                .fillMaxWidth(0.85f)
                .aspectRatio(0.88f)
                .clip(RoundedCornerShape(32.dp))
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            Color(0x33292C31).copy(alpha = coreGlowAlpha * 0.4f),
                            Color(0x1417191D),
                            Color.Transparent
                        )
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            ) {
                val w = size.width
                val h = size.height
                val centerX = w / 2f
                val centerY = h / 2f

                // 1. Draw Astronomical Concentric Rings (Greek armillary mechanisms)
                drawAstronomicalRings(
                    centerX = centerX,
                    centerY = centerY,
                    maxRadius = min(w, h) * 0.46f,
                    outerAngle = if (isOffline) 45f else outerRingAngle,
                    innerAngle = if (isOffline) 135f else innerRingAngle,
                    glowAlpha = coreGlowAlpha,
                    isProcessing = isProcessing
                )

                // 2. Draw Crystal Hourglass Chambers (Upper & Lower Bulbs)
                drawCrystalHourglass(
                    centerX = centerX,
                    centerY = centerY,
                    w = w,
                    h = h,
                    glowAlpha = coreGlowAlpha,
                    isListening = isListening,
                    isProcessing = isProcessing
                )

                // 3. Draw Flowing Silver Cosmic Sand & Neck Stream
                drawCosmicSandStream(
                    centerX = centerX,
                    centerY = centerY,
                    w = w,
                    h = h,
                    flowCycle = if (isOffline) 0.5f else sandFlowCycle,
                    particleSeeds = particleSeeds,
                    isOffline = isOffline,
                    isProcessing = isProcessing
                )

                // 4. Draw Precision Mechanical Frame, Base, and Cap
                drawMechanicalFrame(
                    centerX = centerX,
                    centerY = centerY,
                    w = w,
                    h = h,
                    glowAlpha = coreGlowAlpha
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // System Engine Title & Status Capsule
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "THE CHRONOS ENGINE",
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.sp,
                    color = ThakkuColors.FrostedWhite,
                    fontSize = 12.sp
                )
            )

            // Dynamic Status Capsule
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        when (state) {
                            EngineState.OFFLINE -> ThakkuColors.CoralRed.copy(alpha = 0.20f)
                            EngineState.PROCESSING, EngineState.EXECUTING -> Color(0x33FFFFFF)
                            EngineState.LISTENING -> Color(0x40FFFFFF)
                            else -> Color(0x1F292C31)
                        }
                    )
                    .border(
                        1.dp,
                        when (state) {
                            EngineState.OFFLINE -> ThakkuColors.CoralRed.copy(alpha = 0.5f)
                            EngineState.PROCESSING, EngineState.EXECUTING -> Color(0x66FFFFFF)
                            EngineState.LISTENING -> Color(0x80FFFFFF)
                            else -> Color(0x2EFFFFFF)
                        },
                        RoundedCornerShape(12.dp)
                    )
                    .padding(horizontal = 10.dp, vertical = 3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(
                                when (state) {
                                    EngineState.OFFLINE -> ThakkuColors.CoralRed
                                    EngineState.PROCESSING -> Color.White
                                    EngineState.LISTENING -> ThakkuColors.FrostedWhite
                                    else -> ThakkuColors.SilverAccent
                                }
                            )
                    )
                    Text(
                        text = state.label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            color = when (state) {
                                EngineState.OFFLINE -> ThakkuColors.CoralRed
                                else -> ThakkuColors.TextPrimary
                            },
                            letterSpacing = 1.2.sp,
                            fontSize = 10.sp
                        )
                    )
                }
            }
        }
    }
}

/**
 * Draws the celestial rotating rings with Greek-inspired tick marks and degree engravings.
 */
private fun DrawScope.drawAstronomicalRings(
    centerX: Float,
    centerY: Float,
    maxRadius: Float,
    outerAngle: Float,
    innerAngle: Float,
    glowAlpha: Float,
    isProcessing: Boolean
) {
    val center = Offset(centerX, centerY)

    // Ambient background nebula glow
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color.White.copy(alpha = glowAlpha * 0.18f),
                ThakkuColors.MediumGlass.copy(alpha = glowAlpha * 0.08f),
                Color.Transparent
            ),
            center = center,
            radius = maxRadius * 1.15f
        ),
        radius = maxRadius * 1.15f,
        center = center
    )

    // Outer Astronomical Ring
    rotate(outerAngle, center) {
        drawCircle(
            color = Color(0x40FFFFFF),
            radius = maxRadius,
            center = center,
            style = Stroke(width = 1.5.dp.toPx())
        )

        // Engraved Greek celestial marks around the outer perimeter (12 zodiac / temporal ticks)
        for (i in 0 until 12) {
            val angleDeg = i * 30f
            val rad = Math.toRadians(angleDeg.toDouble())
            val startR = maxRadius - 6.dp.toPx()
            val endR = maxRadius + 2.dp.toPx()

            drawLine(
                color = if (i % 3 == 0) Color(0x99FFFFFF) else Color(0x4DFFFFFF),
                start = Offset((centerX + startR * cos(rad)).toFloat(), (centerY + startR * sin(rad)).toFloat()),
                end = Offset((centerX + endR * cos(rad)).toFloat(), (centerY + endR * sin(rad)).toFloat()),
                strokeWidth = if (i % 3 == 0) 2.dp.toPx() else 1.dp.toPx()
            )
        }

        // Planetary marker bead
        val beadAngle = Math.toRadians(45.0)
        drawCircle(
            color = Color.White,
            radius = 3.dp.toPx(),
            center = Offset((centerX + maxRadius * cos(beadAngle)).toFloat(), (centerY + maxRadius * sin(beadAngle)).toFloat())
        )
    }

    // Inner Astronomical Ring (counter-rotating with degree subdivisions)
    val innerRadius = maxRadius * 0.82f
    rotate(innerAngle, center) {
        drawCircle(
            color = Color(0x33FFFFFF),
            radius = innerRadius,
            center = center,
            style = Stroke(
                width = 1.2.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 14f), 0f)
            )
        )

        // 24 Hour subdivisions
        for (i in 0 until 24) {
            val angleDeg = i * 15f
            val rad = Math.toRadians(angleDeg.toDouble())
            val startR = innerRadius - 4.dp.toPx()
            val endR = innerRadius

            drawLine(
                color = Color(0x59FFFFFF),
                start = Offset((centerX + startR * cos(rad)).toFloat(), (centerY + startR * sin(rad)).toFloat()),
                end = Offset((centerX + endR * cos(rad)).toFloat(), (centerY + endR * sin(rad)).toFloat()),
                strokeWidth = 1.dp.toPx()
            )
        }
    }
}

/**
 * Draws the dual transparent crystal glass chambers (Upper & Lower Bulbs) with narrow central neck.
 */
private fun DrawScope.drawCrystalHourglass(
    centerX: Float,
    centerY: Float,
    w: Float,
    h: Float,
    glowAlpha: Float,
    isListening: Boolean,
    isProcessing: Boolean
) {
    val glassWidth = w * 0.52f
    val glassHeight = h * 0.74f
    val topY = centerY - glassHeight / 2f
    val bottomY = centerY + glassHeight / 2f
    val neckRadius = 9.dp.toPx()

    // Hourglass Glass Contour Path
    val path = Path().apply {
        moveTo(centerX - glassWidth / 2f, topY)
        // Upper chamber contour curving inwards to the neck
        cubicTo(
            centerX - glassWidth / 2f, centerY - glassHeight * 0.28f,
            centerX - neckRadius * 1.5f, centerY - glassHeight * 0.12f,
            centerX - neckRadius, centerY
        )
        // Lower chamber contour expanding outwards from the neck
        cubicTo(
            centerX - neckRadius * 1.5f, centerY + glassHeight * 0.12f,
            centerX - glassWidth / 2f, centerY + glassHeight * 0.28f,
            centerX - glassWidth / 2f, bottomY
        )
        // Bottom base line
        lineTo(centerX + glassWidth / 2f, bottomY)
        // Lower chamber right side
        cubicTo(
            centerX + glassWidth / 2f, centerY + glassHeight * 0.28f,
            centerX + neckRadius * 1.5f, centerY + glassHeight * 0.12f,
            centerX + neckRadius, centerY
        )
        // Upper chamber right side
        cubicTo(
            centerX + neckRadius * 1.5f, centerY - glassHeight * 0.12f,
            centerX + glassWidth / 2f, centerY - glassHeight * 0.28f,
            centerX + glassWidth / 2f, topY
        )
        close()
    }

    // Crystal Glass Translucent Body Fill
    drawPath(
        path = path,
        brush = Brush.verticalGradient(
            colors = listOf(
                Color(0x38FFFFFF).copy(alpha = if (isListening) 0.55f else 0.22f),
                Color(0x1A17191D),
                Color(0x40FFFFFF).copy(alpha = glowAlpha * 0.35f),
                Color(0x1A17191D),
                Color(0x30FFFFFF)
            ),
            startY = topY,
            endY = bottomY
        )
    )

    // Specular Frosted Glass Outline Rim
    drawPath(
        path = path,
        brush = Brush.verticalGradient(
            colors = listOf(
                Color(0x80FFFFFF),
                Color(0x33FFFFFF),
                Color(0x99FFFFFF), // Illuminated central neck
                Color(0x33FFFFFF),
                Color(0x66FFFFFF)
            ),
            startY = topY,
            endY = bottomY
        ),
        style = Stroke(width = 1.8.dp.toPx())
    )

    // Vertical Specular Glass Sheen Highlight (left edge reflection)
    val reflectionPath = Path().apply {
        moveTo(centerX - glassWidth * 0.42f, topY + 8.dp.toPx())
        cubicTo(
            centerX - glassWidth * 0.42f, centerY - glassHeight * 0.25f,
            centerX - neckRadius * 1.8f, centerY - glassHeight * 0.15f,
            centerX - neckRadius * 1.4f, centerY - 6.dp.toPx()
        )
    }
    drawPath(
        path = reflectionPath,
        color = Color(0x59FFFFFF),
        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
    )
}

/**
 * Draws flowing cosmic silver sand particles and mounds inside the chambers.
 */
private fun DrawScope.drawCosmicSandStream(
    centerX: Float,
    centerY: Float,
    w: Float,
    h: Float,
    flowCycle: Float,
    particleSeeds: List<Triple<Float, Float, Float>>,
    isOffline: Boolean,
    isProcessing: Boolean
) {
    val glassWidth = w * 0.52f
    val glassHeight = h * 0.74f
    val topY = centerY - glassHeight / 2f
    val bottomY = centerY + glassHeight / 2f

    // 1. Upper Chamber Sand Mound (funnel shape slowly diminishing)
    val upperMoundPath = Path().apply {
        moveTo(centerX - glassWidth * 0.38f, topY + 12.dp.toPx())
        lineTo(centerX + glassWidth * 0.38f, topY + 12.dp.toPx())
        lineTo(centerX + 6.dp.toPx(), centerY - 8.dp.toPx())
        lineTo(centerX - 6.dp.toPx(), centerY - 8.dp.toPx())
        close()
    }
    drawPath(
        path = upperMoundPath,
        brush = Brush.verticalGradient(
            colors = listOf(
                Color(0x66FFFFFF),
                Color(0x40B9BBC0),
                Color(0x80FFFFFF)
            ),
            startY = topY + 12.dp.toPx(),
            endY = centerY - 8.dp.toPx()
        )
    )

    // 2. Central Trickling Sand Stream through the neck
    if (!isOffline) {
        drawLine(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.White,
                    Color(0xD9FFFFFF),
                    Color(0x80FFFFFF)
                ),
                startY = centerY - 10.dp.toPx(),
                endY = bottomY - 14.dp.toPx()
            ),
            start = Offset(centerX, centerY - 10.dp.toPx()),
            end = Offset(centerX, bottomY - 14.dp.toPx()),
            strokeWidth = if (isProcessing) 3.5.dp.toPx() else 2.2.dp.toPx(),
            cap = StrokeCap.Round
        )
    }

    // 3. Falling Celestial Silver Sand Particles
    if (!isOffline) {
        val streamLength = (bottomY - 14.dp.toPx()) - (centerY)
        for (i in particleSeeds.indices) {
            val (seedX, seedSpeed, seedSize) = particleSeeds[i]
            val progress = (flowCycle * (0.8f + seedSpeed * 0.4f) + (i.toFloat() / particleSeeds.size)) % 1f
            val py = centerY + progress * streamLength
            val drift = (seedX - 0.5f) * (6.dp.toPx() * (progress + 0.2f))
            val px = centerX + drift
            val pRadius = (1.2f + seedSize * 1.5f).dp.toPx()

            drawCircle(
                color = Color.White.copy(alpha = (1f - progress * 0.4f).coerceIn(0.2f, 1f)),
                radius = pRadius,
                center = Offset(px, py)
            )
        }
    }

    // 4. Lower Chamber Settling Sand Mound (rising pyramid/dune)
    val lowerMoundPath = Path().apply {
        moveTo(centerX - glassWidth * 0.42f, bottomY - 2.dp.toPx())
        lineTo(centerX + glassWidth * 0.42f, bottomY - 2.dp.toPx())
        // Pyramid peak where sand hits
        lineTo(centerX + 12.dp.toPx(), bottomY - 24.dp.toPx())
        lineTo(centerX, bottomY - 28.dp.toPx())
        lineTo(centerX - 12.dp.toPx(), bottomY - 24.dp.toPx())
        close()
    }
    drawPath(
        path = lowerMoundPath,
        brush = Brush.verticalGradient(
            colors = listOf(
                Color.White,
                Color(0x80B9BBC0),
                Color(0x4017191D)
            ),
            startY = bottomY - 28.dp.toPx(),
            endY = bottomY - 2.dp.toPx()
        )
    )
}

/**
 * Draws the metallic mechanical pillars, top plate, and bottom pedestal base.
 */
private fun DrawScope.drawMechanicalFrame(
    centerX: Float,
    centerY: Float,
    w: Float,
    h: Float,
    glowAlpha: Float
) {
    val frameWidth = w * 0.62f
    val glassHeight = h * 0.74f
    val topY = centerY - glassHeight / 2f
    val bottomY = centerY + glassHeight / 2f
    val capHeight = 10.dp.toPx()

    // Upper Metallic Cap
    val topCapRect = Rect(
        offset = Offset(centerX - frameWidth / 2f, topY - capHeight),
        size = Size(frameWidth, capHeight)
    )
    drawRoundRect(
        brush = Brush.horizontalGradient(
            colors = listOf(
                Color(0x4D17191D),
                Color(0xFFE5E7EB),
                Color(0xFF9CA3AF),
                Color(0xFFF3F4F6),
                Color(0x4D17191D)
            ),
            startX = topCapRect.left,
            endX = topCapRect.right
        ),
        topLeft = topCapRect.topLeft,
        size = topCapRect.size,
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx())
    )

    // Bottom Metallic Pedestal Base
    val bottomBaseRect = Rect(
        offset = Offset(centerX - frameWidth / 2f, bottomY),
        size = Size(frameWidth, capHeight + 4.dp.toPx())
    )
    drawRoundRect(
        brush = Brush.horizontalGradient(
            colors = listOf(
                Color(0x4D17191D),
                Color(0xFFE5E7EB),
                Color(0xFF9CA3AF),
                Color(0xFFF3F4F6),
                Color(0x4D17191D)
            ),
            startX = bottomBaseRect.left,
            endX = bottomBaseRect.right
        ),
        topLeft = bottomBaseRect.topLeft,
        size = bottomBaseRect.size,
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx())
    )

    // Twin Outer Metallic Support Pillars (left and right)
    val leftPillarX = centerX - frameWidth * 0.46f
    val rightPillarX = centerX + frameWidth * 0.46f

    // Left Pillar
    drawLine(
        brush = Brush.horizontalGradient(
            colors = listOf(Color(0xFF9CA3AF), Color.White, Color(0xFF6B7280)),
            startX = leftPillarX - 2.dp.toPx(),
            endX = leftPillarX + 2.dp.toPx()
        ),
        start = Offset(leftPillarX, topY),
        end = Offset(leftPillarX, bottomY),
        strokeWidth = 3.5.dp.toPx(),
        cap = StrokeCap.Round
    )

    // Right Pillar
    drawLine(
        brush = Brush.horizontalGradient(
            colors = listOf(Color(0xFF9CA3AF), Color.White, Color(0xFF6B7280)),
            startX = rightPillarX - 2.dp.toPx(),
            endX = rightPillarX + 2.dp.toPx()
        ),
        start = Offset(rightPillarX, topY),
        end = Offset(rightPillarX, bottomY),
        strokeWidth = 3.5.dp.toPx(),
        cap = StrokeCap.Round
    )

    // Decorative Central Horizon Ring Alignment Ticks
    drawLine(
        color = Color(0x66FFFFFF),
        start = Offset(centerX - frameWidth * 0.46f, centerY),
        end = Offset(centerX + frameWidth * 0.46f, centerY),
        strokeWidth = 1.dp.toPx(),
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 10f), 0f)
    )
}
