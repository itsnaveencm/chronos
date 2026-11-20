package com.thakku.assistant.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thakku.assistant.ui.theme.ChronosTextStyles
import com.thakku.assistant.ui.theme.DotMatrixFontFamily
import com.thakku.assistant.ui.theme.ThakkuColors

/**
 * Shared CHRONOS AMOLED Dot-Matrix & Muted Lavender Bento Design System.
 */

@Composable
fun BentoCard(
    modifier: Modifier = Modifier,
    isHighlighted: Boolean = false,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(14.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val bg = if (isHighlighted) ThakkuColors.MutedLavenderTint else ThakkuColors.BentoSurface
    val border = if (isHighlighted) ThakkuColors.MutedLavenderBorder else ThakkuColors.BentoBorder
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(20.dp))
            .padding(contentPadding),
        content = content
    )
}

@Composable
fun BentoAccordionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    badge: String? = null,
    expanded: Boolean,
    onToggle: () -> Unit,
    testTag: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(ThakkuColors.BentoSurface)
            .border(
                width = 1.dp,
                color = if (expanded) ThakkuColors.MutedLavenderBorder else ThakkuColors.BentoBorder,
                shape = RoundedCornerShape(20.dp)
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .let { if (testTag != null) it.testTag(testTag) else it }
                .clickable(onClick = onToggle)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (expanded) ThakkuColors.MutedLavenderTint else ThakkuColors.BentoSurfaceElevated)
                    .border(
                        1.dp,
                        if (expanded) ThakkuColors.MutedLavenderBorder else ThakkuColors.BentoBorder,
                        RoundedCornerShape(12.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = if (expanded) ThakkuColors.MutedLavender else ThakkuColors.TitaniumSilver,
                    modifier = Modifier.size(20.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title.uppercase(),
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontSize = 12.5.sp,
                        color = ThakkuColors.TextPrimary
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(
                        color = ThakkuColors.TitaniumMuted,
                        fontSize = 11.5.sp
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (!badge.isNullOrBlank()) {
                ChronosStatusPill(
                    text = badge,
                    isHighlight = expanded
                )
            }

            Icon(
                imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                tint = if (expanded) ThakkuColors.MutedLavender else ThakkuColors.TitaniumMuted,
                modifier = Modifier.size(20.dp)
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                GlassDivider()
                Spacer(modifier = Modifier.height(2.dp))
                content()
            }
        }
    }
}

@Composable
fun ChronosPageHeader(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    backTestTag: String? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (onBack != null) {
            GlassIconButton(
                onClick = onBack,
                modifier = Modifier
                    .size(48.dp)
                    .let { if (backTestTag != null) it.testTag(backTestTag) else it }
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = ThakkuColors.TitaniumSilver,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle.uppercase(),
                    style = ChronosTextStyles.dotStatusSubtitle.copy(
                        fontSize = 10.sp,
                        letterSpacing = 1.6.sp,
                        color = ThakkuColors.MutedLavender
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = title.uppercase(),
                style = MaterialTheme.typography.headlineMedium.copy(
                    color = ThakkuColors.TextPrimary
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (trailing != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                content = trailing
            )
        }
    }
}

@Composable
fun ChronosSectionHeader(
    title: String,
    trailingLabel: String? = null,
    onTrailingClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.headlineSmall.copy(
                fontSize = 11.5.sp,
                color = ThakkuColors.TitaniumMuted
            )
        )
        if (!trailingLabel.isNullOrBlank() && onTrailingClick != null) {
            Text(
                text = trailingLabel,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = ThakkuColors.MutedLavender,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onTrailingClick)
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
fun ChronosHubRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    badge: String? = null,
    isAlert: Boolean = false,
    isHighlighted: Boolean = false,
    testTag: String? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    GlassCard(
        shape = RoundedCornerShape(20.dp),
        isSelected = isHighlighted,
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .let { if (testTag != null) it.testTag(testTag) else it }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        when {
                            isAlert -> ThakkuColors.CoralRed.copy(alpha = 0.14f)
                            isHighlighted -> ThakkuColors.MutedLavenderTint
                            else -> ThakkuColors.BentoSurfaceElevated
                        }
                    )
                    .border(
                        1.dp,
                        when {
                            isAlert -> ThakkuColors.CoralRed.copy(alpha = 0.45f)
                            isHighlighted -> ThakkuColors.MutedLavenderBorder
                            else -> ThakkuColors.BentoBorder
                        },
                        RoundedCornerShape(12.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = when {
                        isAlert -> ThakkuColors.CoralRed
                        isHighlighted -> ThakkuColors.MutedLavender
                        else -> ThakkuColors.TitaniumSilver
                    },
                    modifier = Modifier.size(20.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    color = ThakkuColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    fontSize = 11.5.sp,
                    color = ThakkuColors.TitaniumMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 15.sp
                )
            }

            if (!badge.isNullOrBlank()) {
                ChronosStatusPill(
                    text = badge,
                    isHighlight = isHighlighted,
                    isAlert = isAlert
                )
            }

            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = ThakkuColors.TitaniumMuted,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
fun ChronosStatusPill(
    text: String,
    isHighlight: Boolean = false,
    isAlert: Boolean = false,
    modifier: Modifier = Modifier
) {
    val bg = when {
        isAlert -> ThakkuColors.CoralRed.copy(alpha = 0.16f)
        isHighlight -> ThakkuColors.MutedLavenderTint
        else -> ThakkuColors.BentoSurfaceElevated
    }
    val border = when {
        isAlert -> ThakkuColors.CoralRed.copy(alpha = 0.48f)
        isHighlight -> ThakkuColors.MutedLavenderBorder
        else -> ThakkuColors.BentoBorder
    }
    val fg = when {
        isAlert -> ThakkuColors.CoralRed
        isHighlight -> ThakkuColors.MutedLavender
        else -> ThakkuColors.TitaniumSilver
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(50.dp))
            .padding(horizontal = 9.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            color = fg,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
fun <T> ChronosSegmentedControl(
    options: List<Triple<T, String, Int>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    GlassSurface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        backgroundColor = ThakkuColors.BentoSurface,
        borderColor = ThakkuColors.BentoBorder
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            options.forEach { (key, label, badgeCount) ->
                val isSelected = selected == key
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onSelect(key) }
                        .background(if (isSelected) ThakkuColors.MutedLavenderTint else Color.Transparent)
                        .border(
                            width = 1.dp,
                            color = if (isSelected) ThakkuColors.MutedLavenderBorder else Color.Transparent,
                            shape = RoundedCornerShape(12.dp)
                        )
                        .padding(horizontal = 6.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = label,
                            fontSize = 12.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) ThakkuColors.MutedLavender else ThakkuColors.TitaniumMuted
                        )
                        if (badgeCount > 0) {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(ThakkuColors.MutedLavender)
                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                            ) {
                                Text(
                                    text = if (badgeCount > 9) "9+" else "$badgeCount",
                                    fontSize = 9.sp,
                                    color = ThakkuColors.AmoledBlack,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ChronosEmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    BentoCard(modifier = modifier.fillMaxWidth(), contentPadding = PaddingValues(24.dp)) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = ThakkuColors.TitaniumMuted,
                modifier = Modifier.size(34.dp)
            )
            Text(
                text = title,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                color = ThakkuColors.TextPrimary
            )
            Text(
                text = subtitle,
                fontSize = 12.sp,
                color = ThakkuColors.TitaniumMuted,
                lineHeight = 17.sp
            )
            if (!actionLabel.isNullOrBlank() && onAction != null) {
                Spacer(modifier = Modifier.height(4.dp))
                GlassButton(
                    onClick = onAction,
                    isPrimary = true
                ) {
                    Text(
                        text = actionLabel,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = ThakkuColors.MutedLavender,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}
