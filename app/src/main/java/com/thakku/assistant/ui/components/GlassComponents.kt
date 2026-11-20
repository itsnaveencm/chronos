package com.thakku.assistant.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thakku.assistant.ui.theme.GeometricSansFontFamily
import com.thakku.assistant.ui.theme.ThakkuColors

/**
 * Pure AMOLED Pitch-Black (#000000) background container.
 * Eliminates all neon halos and disco gradients for OLED battery efficiency on CMF Phone 1.
 */
@Composable
fun AtmosphericBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ThakkuColors.AmoledBlack)
    ) {
        content()
    }
}

/**
 * Matte dark charcoal Bento surface (#121316) with 20dp rounded corners and subtle 1dp hairline border (#24262D).
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(20.dp),
    backgroundColor: Color = ThakkuColors.BentoSurface,
    borderColor: Color? = null,
    borderBrush: Brush? = null,
    borderWidth: Dp = 1.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val finalBorderBrush = borderBrush ?: SolidColor(borderColor ?: ThakkuColors.BentoBorder)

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
 * Modular Bento Card (#121316) with 1dp hairline border (#24262D), zero drop-shadow clutter,
 * and muted lavender selection highlight (#1F1B2E tint + #B8A9E8 hairline).
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(20.dp),
    isSelected: Boolean = false,
    onClick: (() -> Unit)? = null,
    backgroundColor: Color = if (isSelected) ThakkuColors.MutedLavenderTint else ThakkuColors.BentoSurface,
    content: @Composable BoxScope.() -> Unit
) {
    val animatedBg by animateColorAsState(targetValue = backgroundColor, label = "bentoCardBg")
    val borderCol = if (isSelected) ThakkuColors.MutedLavenderBorder else ThakkuColors.BentoBorder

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
                width = 1.dp,
                color = borderCol,
                shape = shape
            )
    ) {
        content()
    }
}

/**
 * Clean matte Bento button:
 * - Primary: Muted Lavender tint (#1F1B2E) with crisp lavender border (#B8A9E8) and legible text
 * - Secondary: Matte Slate (#24262D) with titanium border
 */
@Composable
fun GlassButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isPrimary: Boolean = true,
    shape: Shape = RoundedCornerShape(14.dp),
    content: @Composable RowScope.() -> Unit
) {
    val containerColor = if (isPrimary) {
        if (enabled) ThakkuColors.MutedLavenderTint else Color(0xFF15141C)
    } else {
        if (enabled) ThakkuColors.SlateButton else Color(0xFF16171C)
    }

    val borderColor = if (isPrimary) {
        if (enabled) ThakkuColors.MutedLavender.copy(alpha = 0.65f) else ThakkuColors.BentoBorder
    } else {
        if (enabled) ThakkuColors.BentoBorder else ThakkuColors.BentoBorderSubtle
    }

    Surface(
        modifier = modifier
            .heightIn(min = 44.dp)
            .clip(shape)
            .clickable(
                enabled = enabled,
                onClick = onClick
            )
            .border(width = 1.dp, color = borderColor, shape = shape),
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
 * Matte Bento Icon Button with 48dp accessible touch target option and muted lavender active state.
 */
@Composable
fun GlassIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = CircleShape,
    isActive: Boolean = false,
    content: @Composable () -> Unit
) {
    val bgColor = if (isActive) ThakkuColors.MutedLavenderTint else ThakkuColors.BentoSurfaceElevated
    val borderColor = if (isActive) ThakkuColors.MutedLavender else ThakkuColors.BentoBorder

    Box(
        modifier = modifier
            .size(42.dp)
            .clip(shape)
            .clickable(onClick = onClick)
            .background(bgColor)
            .border(width = 1.dp, color = borderColor, shape = shape),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

/**
 * Clean geometric text input field on matte charcoal (#121316) with 1dp hairline border (#24262D)
 * and Muted Lavender cursor.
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
    shape: Shape = RoundedCornerShape(16.dp),
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None
) {
    Box(
        modifier = modifier
            .clip(shape)
            .background(ThakkuColors.BentoSurfaceElevated)
            .border(
                width = 1.dp,
                color = ThakkuColors.BentoBorder,
                shape = shape
            )
            .padding(horizontal = 14.dp, vertical = 11.dp)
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
                            fontFamily = GeometricSansFontFamily,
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
                        fontFamily = GeometricSansFontFamily,
                        color = ThakkuColors.TextPrimary,
                        fontSize = 14.sp
                    ),
                    cursorBrush = SolidColor(ThakkuColors.MutedLavender),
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
 * Matte status pill badge with understated accent indicator dot.
 */
@Composable
fun GlassBadge(
    text: String,
    color: Color = ThakkuColors.MutedLavender,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = modifier
            .clip(RoundedCornerShape(50.dp))
            .background(color.copy(alpha = 0.14f))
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
                fontFamily = GeometricSansFontFamily,
                color = ThakkuColors.TextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium
            )
        )
    }
}

/**
 * Clean 1dp hairline divider (#24262D).
 */
@Composable
fun GlassDivider(
    modifier: Modifier = Modifier,
    brush: Brush = SolidColor(ThakkuColors.BentoBorder)
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(brush)
    )
}
