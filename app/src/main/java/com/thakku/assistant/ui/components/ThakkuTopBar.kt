package com.thakku.assistant.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thakku.assistant.ui.theme.ThakkuColors

@Composable
fun ThakkuTopBar(
    mood: MascotMood,
    isMuted: Boolean,
    pendingApprovalsCount: Int,
    isKillSwitchActive: Boolean = false,
    onMoodClick: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleKillSwitch: () -> Unit = {},
    onOpenQuickSettings: () -> Unit,
    onOpenInstall: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(ThakkuColors.GlassSurface)
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    listOf(
                        Color(0x38FFFFFF),
                        Color(0x18FFFFFF),
                        Color(0x08FFFFFF)
                    )
                ),
                shape = RoundedCornerShape(0.dp)
            )
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Mascot Branding with Frosted Halo
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(18.dp))
                    .clickable { onMoodClick() }
                    .padding(vertical = 4.dp, horizontal = 4.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                listOf(
                                    Color(0x33FFFFFF),
                                    Color(0x1417191D),
                                    Color.Transparent
                                )
                            )
                        )
                        .border(1.dp, Color(0x3DFFFFFF), CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Default.HourglassBottom,
                        contentDescription = "Chronos Celestial Engine",
                        tint = ThakkuColors.FrostedWhite,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Column {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "CHRONOS",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.5.sp,
                                color = ThakkuColors.TextPrimary
                            )
                        )
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(if (isKillSwitchActive) ThakkuColors.CoralRed else Color.White)
                        )
                    }
                    Text(
                        text = if (isKillSwitchActive) "OFFLINE • Emergency Stop" else "TEMPORAL INTELLIGENCE SYSTEM",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = if (isKillSwitchActive) ThakkuColors.CoralRed else ThakkuColors.TextMuted,
                            fontSize = 9.5.sp,
                            fontWeight = if (isKillSwitchActive) FontWeight.Bold else FontWeight.Medium,
                            letterSpacing = 0.8.sp
                        )
                    )
                }
            }

            // Top Action Controls
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Master Kill Switch Capsule
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (isKillSwitchActive) ThakkuColors.CoralRed.copy(alpha = 0.20f) else Color(0x1F292C31),
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onToggleKillSwitch() }
                        .border(
                            1.dp,
                            if (isKillSwitchActive) ThakkuColors.CoralRed.copy(alpha = 0.5f) else Color(0x29FFFFFF),
                            RoundedCornerShape(16.dp)
                        )
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(if (isKillSwitchActive) ThakkuColors.CoralRed else ThakkuColors.SilverAccent)
                        )
                        Icon(
                            imageVector = Icons.Default.PowerSettingsNew,
                            contentDescription = "Master Kill Switch",
                            tint = if (isKillSwitchActive) ThakkuColors.CoralRed else ThakkuColors.SilverAccent,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (isKillSwitchActive) "KILLED" else "ONLINE",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                color = if (isKillSwitchActive) ThakkuColors.CoralRed else ThakkuColors.TextPrimary,
                                fontSize = 10.sp
                            )
                        )
                    }
                }

                // Sound Mute Toggle
                GlassIconButton(
                    onClick = onToggleMute,
                    isActive = isMuted,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = "Sound Mute Toggle",
                        tint = if (isMuted) ThakkuColors.TextMuted else ThakkuColors.SilverAccent,
                        modifier = Modifier.size(18.dp)
                    )
                }

                // Phone Install Modal
                GlassIconButton(
                    onClick = onOpenInstall,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.QrCode2,
                        contentDescription = "Install on Phone",
                        tint = ThakkuColors.TextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                // Control Center Drawer Trigger
                GlassIconButton(
                    onClick = onOpenQuickSettings,
                    modifier = Modifier.size(36.dp)
                ) {
                    BadgedBox(
                        badge = {
                            if (pendingApprovalsCount > 0) {
                                Badge(
                                    containerColor = ThakkuColors.CoralRed,
                                    contentColor = Color.White
                                ) {
                                    Text("$pendingApprovalsCount", fontSize = 9.sp)
                                }
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = "Control Center",
                            tint = ThakkuColors.SilverAccent,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }
        }
    }
}
