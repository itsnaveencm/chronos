package com.thakku.assistant.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.HourglassBottom
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.outlined.HourglassBottom
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.thakku.assistant.ui.theme.DotMatrixFontFamily
import com.thakku.assistant.ui.theme.ThakkuColors

/**
 * Clean 3-Hub Navigation Destinations for CHRONOS:
 * - COMMAND: Home Dashboard (Mechanical Cosmic Hourglass, Dot-Matrix Clock, Forecast Strip, 2x2 Bento Grid, Command Input)
 * - CHANNELS: Workspace & 4 Dedicated Drill-Down Control Rooms (WhatsApp, Telegram, Gmail, SMS)
 * - VAULT: Hybrid Memory Controls, Task & Approval History, System & Permissions Diagnostics
 */
enum class ThakkuTab(
    val title: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    COMMAND("Command", Icons.Filled.HourglassBottom, Icons.Outlined.HourglassBottom, "tab_command"),
    CHANNELS("Channels", Icons.Filled.Hub, Icons.Outlined.Hub, "tab_channels"),
    VAULT("Vault", Icons.Filled.Inventory2, Icons.Outlined.Inventory2, "tab_vault");

    companion object {
        // Backward-compatible route aliases for existing callers
        val ASSISTANT get() = COMMAND
        val SCHEDULES get() = COMMAND
        val PET get() = COMMAND
        val WORKSPACE get() = CHANNELS
        val MAPS get() = CHANNELS
        val TASKS get() = VAULT
        val SYSTEM get() = VAULT
    }
}

/**
 * Battery-optimized AMOLED 3-Tab Bottom Navigation Bar.
 * Matte charcoal dock (#121316) with 1dp hairline border (#24262D),
 * Muted Soft Lavender active pill (#1F1B2E tint + #B8A9E8 accent),
 * and Brushed Titanium Silver inactive icons (#9CA3AF).
 */
@Composable
fun ThakkuBottomBar(
    currentTab: ThakkuTab,
    pendingApprovalsCount: Int,
    onTabSelected: (ThakkuTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(ThakkuColors.AmoledBlack)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(ThakkuColors.BentoSurface)
                .border(
                    width = 1.dp,
                    color = ThakkuColors.BentoBorder,
                    shape = RoundedCornerShape(24.dp)
                )
                .padding(horizontal = 6.dp, vertical = 6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ThakkuTab.values().forEach { tab ->
                    val isSelected = currentTab == tab

                    val pillBg by animateColorAsState(
                        targetValue = if (isSelected) ThakkuColors.MutedLavenderTint else Color.Transparent,
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        label = "navPillBg"
                    )
                    val pillBorder by animateColorAsState(
                        targetValue = if (isSelected) ThakkuColors.MutedLavenderBorder else Color.Transparent,
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        label = "navPillBorder"
                    )
                    val contentTint by animateColorAsState(
                        targetValue = if (isSelected) ThakkuColors.MutedLavender else ThakkuColors.TitaniumMuted,
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        label = "navContentTint"
                    )

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 52.dp)
                            .testTag(tab.testTag)
                            .clip(RoundedCornerShape(18.dp))
                            .background(pillBg)
                            .border(
                                width = if (isSelected) 1.dp else 0.dp,
                                color = pillBorder,
                                shape = RoundedCornerShape(18.dp)
                            )
                            .clickable { onTabSelected(tab) }
                            .padding(vertical = 7.dp, horizontal = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            if (tab == ThakkuTab.VAULT && pendingApprovalsCount > 0) {
                                BadgedBox(
                                    badge = {
                                        Badge(
                                            containerColor = ThakkuColors.MutedLavender,
                                            contentColor = ThakkuColors.AmoledBlack,
                                            modifier = Modifier.offset(x = 6.dp, y = (-3).dp)
                                        ) {
                                            Text(
                                                text = if (pendingApprovalsCount > 9) "9+" else "$pendingApprovalsCount",
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = if (isSelected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.title,
                                        tint = contentTint,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            } else {
                                Icon(
                                    imageVector = if (isSelected) tab.selectedIcon else tab.unselectedIcon,
                                    contentDescription = tab.title,
                                    tint = contentTint,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            Spacer(modifier = Modifier.height(3.dp))

                            Text(
                                text = tab.title.uppercase(),
                                fontFamily = DotMatrixFontFamily,
                                fontSize = 10.sp,
                                letterSpacing = 1.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = contentTint
                            )

                            if (isSelected) {
                                Spacer(modifier = Modifier.height(2.dp))
                                Box(
                                    modifier = Modifier
                                        .size(width = 16.dp, height = 2.dp)
                                        .clip(CircleShape)
                                        .background(ThakkuColors.MutedLavender)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
