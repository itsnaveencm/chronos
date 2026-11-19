package com.thakku.assistant.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FactCheck
import androidx.compose.material.icons.automirrored.outlined.FactCheck
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thakku.assistant.ui.theme.ThakkuColors

enum class ThakkuTab(
    val title: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    COMMAND("Command", Icons.Filled.HourglassBottom, Icons.Outlined.HourglassBottom, "tab_command"),
    SCHEDULES("Schedules", Icons.Filled.Schedule, Icons.Outlined.Schedule, "tab_schedules"),
    TASKS("Tasks", Icons.AutoMirrored.Filled.FactCheck, Icons.AutoMirrored.Outlined.FactCheck, "tab_tasks"),
    WORKSPACE("Workspace", Icons.Filled.Work, Icons.Outlined.WorkOutline, "tab_workspace"),
    SYSTEM("System", Icons.Filled.Settings, Icons.Outlined.Settings, "tab_system");

    companion object {
        val ASSISTANT get() = COMMAND
        val PET get() = SCHEDULES
        val MAPS get() = WORKSPACE
    }
}

/**
 * Premium Floating Frosted Glass Navigation Dock.
 * Built according to the approved monochrome black-and-foggy-white glass design identity.
 * Features:
 * - Ultra-crisp specular white edge illumination
 * - Balanced touch targets adhering to 48dp Android standards
 * - Adaptive layout with max width constraints (responsive on tablets & phones)
 * - Animated tactile selection indicators with soft luminous glow
 * - Full system gesture inset compliance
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
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        // Floating Frosted Glass Dock Container with responsive width constraint
        Box(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .shadow(
                    elevation = 16.dp,
                    shape = RoundedCornerShape(28.dp),
                    ambientColor = Color.Black.copy(alpha = 0.8f),
                    spotColor = Color.White.copy(alpha = 0.08f)
                )
                .clip(RoundedCornerShape(28.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color(0xE617191D), // Dark smoky glass top
                            Color(0xF208090B)  // Deep obsidian base
                        )
                    )
                )
                .border(
                    width = 1.dp,
                    brush = Brush.verticalGradient(
                        listOf(
                            Color(0x66FFFFFF), // Specular highlight rim
                            Color(0x26FFFFFF),
                            Color(0x0DFFFFFF)
                        )
                    ),
                    shape = RoundedCornerShape(28.dp)
                )
                .padding(horizontal = 6.dp, vertical = 6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                ThakkuTab.values().forEach { tab ->
                    val isSelected = currentTab == tab

                    // Animated pill background for selected destination
                    val tabBgColor by animateColorAsState(
                        targetValue = if (isSelected) Color(0x33FFFFFF) else Color.Transparent,
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        label = "dockTabBg"
                    )

                    val tabBorderColor by animateColorAsState(
                        targetValue = if (isSelected) Color(0x59FFFFFF) else Color.Transparent,
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        label = "dockTabBorder"
                    )

                    val iconScale by animateFloatAsState(
                        targetValue = if (isSelected) 1.08f else 1.0f,
                        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                        label = "dockIconScale"
                    )

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 52.dp)
                            .testTag(tab.testTag)
                            .clip(RoundedCornerShape(22.dp))
                            .background(tabBgColor)
                            .border(
                                width = if (isSelected) 1.dp else 0.dp,
                                color = tabBorderColor,
                                shape = RoundedCornerShape(22.dp)
                            )
                            .clickable {
                                onTabSelected(tab)
                            }
                            .padding(vertical = 6.dp, horizontal = 2.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            // Icon container with optional approval count badge
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.scale(iconScale)
                            ) {
                                if (tab == ThakkuTab.TASKS && pendingApprovalsCount > 0) {
                                    BadgedBox(
                                        badge = {
                                            Badge(
                                                containerColor = ThakkuColors.CoralRed,
                                                contentColor = Color.White,
                                                modifier = Modifier.offset(x = 6.dp, y = (-4).dp)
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
                                            tint = if (isSelected) ThakkuColors.FrostedWhite else ThakkuColors.TextMuted,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                } else {
                                    Icon(
                                        imageVector = if (isSelected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.title,
                                        tint = if (isSelected) ThakkuColors.FrostedWhite else ThakkuColors.TextMuted,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(3.dp))

                            // Tab Label
                            Text(
                                text = tab.title,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                color = if (isSelected) ThakkuColors.FrostedWhite else ThakkuColors.TextMuted
                            )

                            // Subtle luminous active dot indicator underneath selected label
                            if (isSelected) {
                                Spacer(modifier = Modifier.height(2.dp))
                                Box(
                                    modifier = Modifier
                                        .size(3.dp)
                                        .clip(CircleShape)
                                        .background(Color.White)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
