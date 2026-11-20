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
import androidx.compose.material.icons.filled.HourglassBottom
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thakku.assistant.ui.theme.DotMatrixFontFamily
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
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(ThakkuColors.AmoledBlack)
            .windowInsetsPadding(WindowInsets.statusBars)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Minimal CHRONOS Dot-Matrix Wordmark
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onMoodClick() }
                    .padding(vertical = 4.dp, horizontal = 2.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(ThakkuColors.BentoSurface)
                        .border(1.dp, ThakkuColors.BentoBorder, RoundedCornerShape(10.dp))
                ) {
                    Icon(
                        imageVector = Icons.Default.HourglassBottom,
                        contentDescription = "CHRONOS",
                        tint = if (isKillSwitchActive) ThakkuColors.CoralRed else ThakkuColors.MutedLavender,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "CHRONOS",
                            fontFamily = DotMatrixFontFamily,
                            fontSize = 16.sp,
                            letterSpacing = 2.4.sp,
                            color = ThakkuColors.TextPrimary
                        )
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isKillSwitchActive) ThakkuColors.CoralRed
                                    else ThakkuColors.MutedLavender
                                )
                        )
                    }
                    Text(
                        text = if (isKillSwitchActive) "HIBERNATING" else "AMOLED ENGINE",
                        fontFamily = DotMatrixFontFamily,
                        fontSize = 9.sp,
                        letterSpacing = 1.6.sp,
                        color = if (isKillSwitchActive) ThakkuColors.CoralRed else ThakkuColors.TitaniumMuted
                    )
                }
            }

            // Minimal Top Action Controls (48dp accessible touch targets)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Kill Switch Capsule
                Surface(
                    shape = RoundedCornerShape(50.dp),
                    color = if (isKillSwitchActive) ThakkuColors.CoralRed.copy(alpha = 0.16f) else ThakkuColors.BentoSurface,
                    modifier = Modifier
                        .heightIn(min = 38.dp)
                        .clip(RoundedCornerShape(50.dp))
                        .testTag("top_kill_switch")
                        .clickable { onToggleKillSwitch() }
                        .border(
                            1.dp,
                            if (isKillSwitchActive) ThakkuColors.CoralRed.copy(alpha = 0.5f) else ThakkuColors.BentoBorder,
                            RoundedCornerShape(50.dp)
                        )
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.PowerSettingsNew,
                            contentDescription = "Master Kill Switch",
                            tint = if (isKillSwitchActive) ThakkuColors.CoralRed else ThakkuColors.MutedLavender,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (isKillSwitchActive) "OFF" else "SYNC",
                            fontFamily = DotMatrixFontFamily,
                            fontSize = 10.sp,
                            letterSpacing = 1.sp,
                            color = if (isKillSwitchActive) ThakkuColors.CoralRed else ThakkuColors.TitaniumSilver
                        )
                    }
                }

                // Sound Mute Toggle
                GlassIconButton(
                    onClick = onToggleMute,
                    isActive = !isMuted,
                    modifier = Modifier
                        .size(40.dp)
                        .testTag("top_mute_toggle")
                ) {
                    Icon(
                        imageVector = if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = "Sound Mute Toggle",
                        tint = if (isMuted) ThakkuColors.TextMuted else ThakkuColors.TitaniumSilver,
                        modifier = Modifier.size(18.dp)
                    )
                }

                // Quick Control Center Drawer
                GlassIconButton(
                    onClick = onOpenQuickSettings,
                    modifier = Modifier
                        .size(40.dp)
                        .testTag("top_quick_settings")
                ) {
                    BadgedBox(
                        badge = {
                            if (pendingApprovalsCount > 0) {
                                Badge(
                                    containerColor = ThakkuColors.MutedLavender,
                                    contentColor = ThakkuColors.AmoledBlack
                                ) {
                                    Text("$pendingApprovalsCount", fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = "Quick Settings",
                            tint = ThakkuColors.TitaniumSilver,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        GlassDivider()
    }
}
