package com.thakku.assistant.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thakku.assistant.ui.theme.ThakkuColors

/**
 * Atmospheric background that casts soft diffused white/silver ambient lighting over a pure black canvas.
 * Creates physical depth beneath translucent frosted glass elements.
 */
@Composable
fun AtmosphericBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ThakkuColors.DeepBlack)
    ) {
        // Atmospheric diffused light canvas (Smoky white/silver illumination)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val width = size.width
            val height = size.height

            // Top-center soft diffused frosted-white ambient halo
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0x18FFFFFF),
                        Color(0x08FFFFFF),
                        Color(0x02FFFFFF),
                        Color.Transparent
                    ),
                    center = Offset(width * 0.5f, height * 0.12f),
                    radius = width * 0.70f
                )
            )

            // Bottom-right subtle smoky silver reflection
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0x12FFFFFF),
                        Color(0x05FFFFFF),
                        Color.Transparent
                    ),
                    center = Offset(width * 0.88f, height * 0.85f),
                    radius = width * 0.55f
                )
            )

            // Mid-left subtle diffused ambient light
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0x0EFFFFFF),
                        Color(0x03FFFFFF),
                        Color.Transparent
                    ),
                    center = Offset(width * 0.12f, height * 0.50f),
                    radius = width * 0.45f
                )
            )
        }

        content()
    }
}

/**
 * Base translucent frosted-glass container with specular highlights and customizable shape.
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(20.dp),
    backgroundColor: Color = ThakkuColors.GlassSurface,
    borderColor: Color? = null,
    borderBrush: Brush? = null,
    borderWidth: Dp = 1.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val finalBorderBrush = borderBrush ?: if (borderColor != null) {
        SolidColor(borderColor)
    } else {
        ThakkuColors.SpecularGlassBorderBrush
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(backgroundColor)
            .border(width = borderWidth, brush = finalBorderBrush, shape = shape)
    ) {
        content()
    }
}

/**
 * Premium frosted-glass card with optional interactive state and glowing borders.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(20.dp),
    isSelected: Boolean = false,
    onClick: (() -> Unit)? = null,
    backgroundColor: Color = if (isSelected) ThakkuColors.GlassCardActive else ThakkuColors.GlassCard,
    content: @Composable BoxScope.() -> Unit
) {
    val animatedBg by animateColorAsState(targetValue = backgroundColor, label = "glassCardBg")
    val cardBrush = if (isSelected) {
        Brush.linearGradient(
            listOf(
                Color(0x80FFFFFF),
                Color(0x40FFFFFF),
                Color(0x1AFFFFFF)
            )
        )
    } else {
        ThakkuColors.SpecularGlassBorderBrush
    }

    val clickableModifier = if (onClick != null) {
        Modifier.clickable(onClick = onClick)
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .clip(shape)
            .then(clickableModifier)
            .background(animatedBg)
            .border(
                width = if (isSelected) 1.5.dp else 1.dp,
                brush = cardBrush,
                shape = shape
            )
    ) {
        content()
    }
}

/**
 * Translucent frosted glass button with subtle silver/white accent and specular edges.
 */
@Composable
fun GlassButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isPrimary: Boolean = true,
    shape: Shape = RoundedCornerShape(16.dp),
    content: @Composable RowScope.() -> Unit
) {
    val containerColor = if (isPrimary) {
        if (enabled) Color(0x33FFFFFF) else Color(0x14FFFFFF)
    } else {
        if (enabled) Color(0x1AFFFFFF) else Color(0x08FFFFFF)
    }

    val borderBrush = if (isPrimary) {
        Brush.linearGradient(
            listOf(
                Color(0x80FFFFFF),
                Color(0x40FFFFFF),
                Color(0x20FFFFFF)
            )
        )
    } else {
        Brush.linearGradient(
            listOf(
                Color(0x33FFFFFF),
                Color(0x10FFFFFF)
            )
        )
    }

    Surface(
        modifier = modifier
            .clip(shape)
            .clickable(
                enabled = enabled,
                onClick = onClick
            )
            .border(width = 1.dp, brush = borderBrush, shape = shape),
        color = containerColor,
        shape = shape
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            content = content
        )
    }
}

/**
 * Frosted icon button with translucent glass background and crisp icon tint.
 */
@Composable
fun GlassIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = CircleShape,
    isActive: Boolean = false,
    content: @Composable () -> Unit
) {
    val bgColor = if (isActive) Color(0x40FFFFFF) else Color(0x1F292C31)
    val borderBrush = if (isActive) {
        SolidColor(Color.White)
    } else {
        Brush.linearGradient(listOf(Color(0x33FFFFFF), Color(0x10FFFFFF)))
    }

    Box(
        modifier = modifier
            .size(42.dp)
            .clip(shape)
            .clickable(onClick = onClick)
            .background(bgColor)
            .border(width = 1.dp, brush = borderBrush, shape = shape),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

/**
 * Frosted glass text field with sleek specular borders and glowing focus states.
 */
@Composable
fun GlassTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    singleLine: Boolean = true,
    shape: Shape = RoundedCornerShape(24.dp),
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None
) {
    Box(
        modifier = modifier
            .clip(shape)
            .background(ThakkuColors.GlassCard)
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    listOf(
                        Color(0x4DFFFFFF),
                        Color(0x20FFFFFF),
                        Color(0x10FFFFFF)
                    )
                ),
                shape = shape
            )
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            if (leadingIcon != null) {
                leadingIcon()
                Spacer(modifier = Modifier.width(8.dp))
            }

            Box(modifier = Modifier.weight(1f)) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = TextStyle(
                            color = ThakkuColors.TextMuted,
                            fontSize = 14.sp
                        )
                    )
                }

                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = TextStyle(
                        color = ThakkuColors.TextPrimary,
                        fontSize = 14.sp
                    ),
                    cursorBrush = SolidColor(Color.White),
                    singleLine = singleLine,
                    keyboardOptions = keyboardOptions,
                    keyboardActions = keyboardActions,
                    visualTransformation = visualTransformation
                )
            }

            if (trailingIcon != null) {
                Spacer(modifier = Modifier.width(8.dp))
                trailingIcon()
            }
        }
    }
}

/**
 * Pill-shaped glass status badge with glowing silver/white accent dot.
 */
@Composable
fun GlassBadge(
    text: String,
    color: Color = ThakkuColors.SilverAccent,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = modifier
            .clip(RoundedCornerShape(50.dp))
            .background(color.copy(alpha = 0.15f))
            .border(
                width = 1.dp,
                color = color.copy(alpha = 0.35f),
                shape = RoundedCornerShape(50.dp)
            )
            .padding(horizontal = 9.dp, vertical = 4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(color)
        )
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(12.dp)
            )
        }
        Text(
            text = text,
            style = TextStyle(
                color = ThakkuColors.TextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium
            )
        )
    }
}

/**
 * Sleek translucent gradient line divider that softly dissolves towards its edges.
 */
@Composable
fun GlassDivider(
    modifier: Modifier = Modifier,
    brush: Brush = Brush.horizontalGradient(
        listOf(
            Color.Transparent,
            Color(0x26FFFFFF),
            Color(0x4DFFFFFF),
            Color(0x26FFFFFF),
            Color.Transparent
        )
    )
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(brush)
    )
}
