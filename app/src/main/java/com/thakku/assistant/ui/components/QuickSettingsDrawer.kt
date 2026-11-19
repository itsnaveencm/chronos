package com.thakku.assistant.ui.components

import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thakku.assistant.ui.theme.ThakkuColors
import com.thakku.assistant.viewmodel.ThakkuViewModel

@Composable
fun QuickSettingsDrawer(
    viewModel: ThakkuViewModel,
    isOpen: Boolean,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val device = viewModel.deviceManager
    val isKillSwitchActive by viewModel.isKillSwitchActive.collectAsState()
    val isFlashlightOn by device.isFlashlightOn.collectAsState()
    val batteryLevel by device.batteryLevel.collectAsState()
    val isCharging by device.isCharging.collectAsState()
    val isWifiConnected by device.isWifiConnected.collectAsState()
    val mediaVol by device.mediaVolume.collectAsState()
    val ringVol by device.ringVolume.collectAsState()
    val alarmVol by device.alarmVolume.collectAsState()
    val brightness by device.brightness.collectAsState()
    val cacheSizeMb by device.cacheSizeMb.collectAsState()
    val context = LocalContext.current

    var cleanNotice by remember { mutableStateOf<String?>(null) }

    AnimatedVisibility(
        visible = isOpen,
        enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
        modifier = modifier
    ) {
        GlassSurface(
            shape = RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp),
            backgroundColor = ThakkuColors.GlassSurfaceDark,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(Color(0x33FFFFFF))
                                .border(1.dp, Color(0x4DFFFFFF), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Tune, contentDescription = null, tint = ThakkuColors.FrostedWhite, modifier = Modifier.size(16.dp))
                        }
                        Column {
                            Text(
                                text = "Control Center",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = ThakkuColors.TextPrimary
                                )
                            )
                            Text(
                                text = "System Telemetry & Device Controls",
                                style = MaterialTheme.typography.labelSmall.copy(color = ThakkuColors.TextMuted, fontSize = 10.sp)
                            )
                        }
                    }
                    GlassIconButton(onClick = onClose, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Close Drawer", tint = ThakkuColors.TextPrimary)
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Master Kill Switch in Frosted Card
                GlassCard(
                    shape = RoundedCornerShape(18.dp),
                    backgroundColor = if (isKillSwitchActive) Color(0x33E26D68) else ThakkuColors.GlassCard,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(if (isKillSwitchActive) ThakkuColors.CoralRed.copy(alpha = 0.25f) else Color(0x33FFFFFF))
                                        .border(1.dp, if (isKillSwitchActive) ThakkuColors.CoralRed else Color(0x4DFFFFFF), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PowerSettingsNew,
                                        contentDescription = "Kill Switch",
                                        tint = if (isKillSwitchActive) ThakkuColors.CoralRed else ThakkuColors.FrostedWhite,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Column {
                                    Text(
                                        text = if (isKillSwitchActive) "Emergency Hibernation" else "Master Kill Switch",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        color = if (isKillSwitchActive) ThakkuColors.CoralRed else ThakkuColors.TextPrimary
                                    )
                                    Text(
                                        text = if (isKillSwitchActive)
                                            "Background halted • 0% Battery • WhatsApp Bot paused"
                                        else
                                            "Completely pause all background tasks and bot listeners",
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            color = ThakkuColors.TextMuted,
                                            fontSize = 11.sp
                                        )
                                    )
                                }
                            }

                            Switch(
                                checked = isKillSwitchActive,
                                onCheckedChange = { viewModel.setKillSwitch(it) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = ThakkuColors.CoralRed,
                                    uncheckedThumbColor = ThakkuColors.TextMuted,
                                    uncheckedTrackColor = Color(0x3317191D)
                                )
                            )
                        }

                        if (isKillSwitchActive) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                GlassButton(
                                    onClick = { viewModel.setKillSwitch(false) },
                                    isPrimary = true,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null, tint = ThakkuColors.TextPrimary, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Resume App", color = ThakkuColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                                GlassButton(
                                    onClick = { (context as? android.app.Activity)?.finishAffinity() },
                                    isPrimary = false,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = null, tint = ThakkuColors.CoralRed, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Exit Process", color = ThakkuColors.CoralRed, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Quick Tiles Grid (2 columns)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    QuickTile(
                        title = "Torch",
                        subtitle = if (isFlashlightOn) "ON" else "Off",
                        icon = if (isFlashlightOn) Icons.Default.FlashlightOn else Icons.Default.FlashlightOff,
                        isActive = isFlashlightOn,
                        onClick = { device.toggleFlashlight() },
                        modifier = Modifier.weight(1f)
                    )
                    QuickTile(
                        title = "Haptics",
                        subtitle = "Tactile Pulse",
                        icon = Icons.Default.Vibration,
                        isActive = true,
                        onClick = { device.triggerHaptics() },
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    QuickTile(
                        title = "Wi-Fi",
                        subtitle = if (isWifiConnected) "Connected" else "Offline",
                        icon = Icons.Default.Wifi,
                        isActive = isWifiConnected,
                        onClick = { device.checkNetworkStatus() },
                        modifier = Modifier.weight(1f)
                    )
                    QuickTile(
                        title = "Battery",
                        subtitle = "$batteryLevel%${if (isCharging) " ⚡" else ""}",
                        icon = if (isCharging) Icons.Default.BatteryChargingFull else Icons.Default.BatteryStd,
                        isActive = true,
                        onClick = {},
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Screen Brightness Slider
                Text("Display Brightness", style = MaterialTheme.typography.labelSmall.copy(color = ThakkuColors.TextMuted))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.BrightnessLow, contentDescription = null, tint = ThakkuColors.TextMuted, modifier = Modifier.size(16.dp))
                    Slider(
                        value = brightness,
                        onValueChange = { device.setScreenBrightness(null, it) },
                        modifier = Modifier.weight(1f),
                        colors = SliderDefaults.colors(
                            thumbColor = ThakkuColors.FrostedWhite,
                            activeTrackColor = ThakkuColors.SilverAccent,
                            inactiveTrackColor = Color(0x3317191D)
                        )
                    )
                    Icon(Icons.Default.BrightnessHigh, contentDescription = null, tint = ThakkuColors.FrostedWhite, modifier = Modifier.size(16.dp))
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Volume Streams Sliders
                Text("Volume Streams", style = MaterialTheme.typography.labelSmall.copy(color = ThakkuColors.TextMuted))
                VolumeRow(label = "Media", icon = Icons.Default.VolumeUp, value = mediaVol, onValueChange = { device.setMediaVolume(it) })
                VolumeRow(label = "Ringtone", icon = Icons.Default.Notifications, value = ringVol, onValueChange = { device.setRingVolume(it) })
                VolumeRow(label = "Alarms", icon = Icons.Default.Alarm, value = alarmVol, onValueChange = { device.setAlarmVolume(it) })

                Spacer(modifier = Modifier.height(12.dp))

                // Storage & Cache Cleaner
                GlassCard(
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("Cache Storage", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = ThakkuColors.TextPrimary)
                            Text(
                                cleanNotice ?: "${"%.1f".format(cacheSizeMb)} MB temp files",
                                style = MaterialTheme.typography.bodySmall.copy(color = ThakkuColors.TextMuted, fontSize = 11.sp)
                            )
                        }
                        GlassButton(
                            onClick = {
                                val freed = device.clearCache()
                                cleanNotice = "Cleaned ${"%.1f".format(freed)} MB!"
                            },
                            isPrimary = true,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Purge Cache", color = ThakkuColors.TextPrimary, fontSize = 11.sp)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // CHRONOS -> Settings -> Integrations -> Telegram
                Text("INTEGRATIONS & CHANNELS", style = MaterialTheme.typography.labelSmall.copy(color = ThakkuColors.TextMuted, letterSpacing = 1.2.sp, fontSize = 10.sp))
                Spacer(modifier = Modifier.height(6.dp))

                GlassCard(
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onClose()
                            viewModel.openTelegramConnectionCentre()
                        }
                        .testTag("telegram_connection_centre_tile")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(Color(0x26FFFFFF))
                                    .border(1.dp, Color(0x33FFFFFF), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Send, contentDescription = null, tint = ThakkuColors.FrostedWhite, modifier = Modifier.size(16.dp))
                            }
                            Column {
                                Text("Telegram Connection Centre", fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = ThakkuColors.TextPrimary)
                                Text("CHRONOS → Settings → Integrations → Telegram", fontSize = 9.5.sp, color = ThakkuColors.SilverAccent)
                            }
                        }
                        Icon(Icons.Default.ChevronRight, contentDescription = null, tint = ThakkuColors.TextMuted, modifier = Modifier.size(18.dp))
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // CHRONOS -> Settings -> Background & Notifications
                GlassCard(
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onClose()
                            viewModel.openBackgroundNotifications()
                        }
                        .testTag("background_notifications_tile")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(Color(0x26FFFFFF))
                                    .border(1.dp, Color(0x33FFFFFF), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.NotificationsActive, contentDescription = null, tint = ThakkuColors.FrostedWhite, modifier = Modifier.size(16.dp))
                            }
                            Column {
                                Text("Background & Notifications", fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = ThakkuColors.TextPrimary)
                                Text("CHRONOS → Settings → Background & Notifications", fontSize = 9.5.sp, color = ThakkuColors.SilverAccent)
                            }
                        }
                        Icon(Icons.Default.ChevronRight, contentDescription = null, tint = ThakkuColors.TextMuted, modifier = Modifier.size(18.dp))
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // CHRONOS -> System -> Background Intelligence
                GlassCard(
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onClose()
                            viewModel.openBackgroundDiagnostics()
                        }
                        .testTag("background_diagnostics_tile")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(Color(0x26FFFFFF))
                                    .border(1.dp, Color(0x33FFFFFF), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.HealthAndSafety, contentDescription = null, tint = ThakkuColors.FrostedWhite, modifier = Modifier.size(16.dp))
                            }
                            Column {
                                Text("Background Intelligence", fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = ThakkuColors.TextPrimary)
                                Text("CHRONOS → System → Background Intelligence", fontSize = 9.5.sp, color = ThakkuColors.SilverAccent)
                            }
                        }
                        Icon(Icons.Default.ChevronRight, contentDescription = null, tint = ThakkuColors.TextMuted, modifier = Modifier.size(18.dp))
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Native App Intents Bar
                Text("Native Quick Launch", style = MaterialTheme.typography.labelSmall.copy(color = ThakkuColors.TextMuted))
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    IntentIcon(name = "Phone", icon = Icons.Default.Phone, onClick = { device.launchDialer() })
                    IntentIcon(name = "Messages", icon = Icons.Default.Message, onClick = { device.launchSms() })
                    IntentIcon(name = "Maps", icon = Icons.Default.Map, onClick = { device.launchMaps() })
                    IntentIcon(name = "Web", icon = Icons.Default.Language, onClick = { device.launchBrowser() })
                }
            }
        }
    }
}

@Composable
fun QuickTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    isActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor = if (isActive) Color(0xD9292C31) else Color(0x9917191D)
    val borderColor = if (isActive) Color(0x66FFFFFF) else Color(0x1AFFFFFF)

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .background(bgColor)
            .border(1.dp, borderColor, RoundedCornerShape(16.dp))
            .padding(12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = if (isActive) ThakkuColors.FrostedWhite else ThakkuColors.TextMuted,
                modifier = Modifier.size(20.dp)
            )
            Column {
                Text(title, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = ThakkuColors.TextPrimary)
                Text(subtitle, fontSize = 10.sp, color = if (isActive) ThakkuColors.FrostedWhite else ThakkuColors.TextMuted)
            }
        }
    }
}

@Composable
fun VolumeRow(
    label: String,
    icon: ImageVector,
    value: Float,
    onValueChange: (Float) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = label, tint = ThakkuColors.TextMuted, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(label, fontSize = 11.sp, color = ThakkuColors.TextMuted, modifier = Modifier.width(55.dp))
        Slider(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.weight(1f),
            colors = SliderDefaults.colors(
                thumbColor = ThakkuColors.FrostedWhite,
                activeTrackColor = ThakkuColors.SilverAccent,
                inactiveTrackColor = Color(0x3317191D)
            )
        )
    }
}

@Composable
fun IntentIcon(
    name: String,
    icon: ImageVector,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(Color(0x3317191D))
                .border(1.dp, ThakkuColors.SpecularGlassBorderBrush, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = name, tint = ThakkuColors.FrostedWhite, modifier = Modifier.size(20.dp))
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(name, fontSize = 10.sp, color = ThakkuColors.TextMuted)
    }
}
