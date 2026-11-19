package com.thakku.assistant.ui.screens.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.core.content.ContextCompat
import com.thakku.assistant.background.BackgroundDiagnosticTracker
import com.thakku.assistant.background.BatteryOptimizationHelper
import com.thakku.assistant.telegram.bot.TelegramBotManager
import com.thakku.assistant.telegram.personal.TelegramPersonalManager
import com.thakku.assistant.ui.components.*
import com.thakku.assistant.ui.theme.ThakkuColors
import com.thakku.assistant.wake.ChronosVoiceResponder
import com.thakku.assistant.wake.ChronosWakeForegroundService
import com.thakku.assistant.wake.WakeCapabilityInspector
import com.thakku.assistant.workspace.WhatsAppNotificationListenerService
import java.text.SimpleDateFormat
import java.util.*

/**
 * CHRONOS -> Settings -> Background & Notifications (Major Update 08 Part 9).
 * Centralises Android permissions, Telegram guidance & links, WhatsApp listener controls,
 * and explicit user-enabled CHRONOS Wake Engine activation & disclosure.
 */
@Composable
fun BackgroundAndNotificationsScreen(
    onNavigateBack: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenTelegramCentre: () -> Unit,
    applySystemInsets: Boolean = true,
    modifier: Modifier = Modifier
) {
    BackHandler { onNavigateBack() }
    val context = LocalContext.current

    val tracker = remember { BackgroundDiagnosticTracker.getInstance(context) }
    val diagState by tracker.state.collectAsState()

    val wakeSnapshot by WakeCapabilityInspector.snapshot.collectAsState()
    val isWakeRunning by ChronosWakeForegroundService.isRunning.collectAsState()

    val voiceResponder = remember { ChronosVoiceResponder.getInstance(context) }
    val voiceResponsesEnabled by voiceResponder.voiceResponsesEnabled.collectAsState()

    val botManager = remember { TelegramBotManager.getInstance(context) }
    val botState by botManager.connectionState.collectAsState()

    val personalManager = remember { TelegramPersonalManager.getInstance(context) }
    val personalState by personalManager.authState.collectAsState()
    val personalFallbackEnabled by personalManager.notificationFallbackEnabled.collectAsState()

    var showWakeDisclosureDialog by remember { mutableStateOf(false) }
    var noticeText by remember { mutableStateOf<String?>(null) }

    val micPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        WakeCapabilityInspector.inspect(context)
        if (granted) {
            showWakeDisclosureDialog = true
        } else {
            noticeText = "Microphone permission is required for voice commands and Wake Engine."
        }
    }

    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        WakeCapabilityInspector.inspect(context)
        noticeText = if (granted) "Notification permission granted." else "Notification permission denied. Grant it in App Settings."
    }

    val roleLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        WakeCapabilityInspector.inspect(context)
    }

    LaunchedEffect(Unit) {
        val access = WhatsAppNotificationListenerService.isNotificationAccessGranted(context)
        val connected = WhatsAppNotificationListenerService.instance != null
        tracker.refreshSystemStatus(access, connected)
        WakeCapabilityInspector.inspect(context)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ThakkuColors.DeepBlack)
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .let {
                    if (applySystemInsets) {
                        it.windowInsetsPadding(WindowInsets.statusBars)
                            .windowInsetsPadding(WindowInsets.navigationBars)
                    } else it
                }
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        GlassIconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier
                                .size(40.dp)
                                .testTag("btn_bg_notif_back")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = ThakkuColors.FrostedWhite
                            )
                        }
                        Column {
                            Text(
                                text = "CHRONOS → Settings",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = ThakkuColors.SilverAccent,
                                    letterSpacing = 1.1.sp,
                                    fontSize = 10.sp
                                )
                            )
                            Text(
                                text = "Background & Notifications",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    color = ThakkuColors.TextPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                        }
                    }

                    GlassButton(
                        onClick = onOpenDiagnostics,
                        isPrimary = false,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("btn_open_bg_intelligence")
                    ) {
                        Text("Telemetry", fontSize = 11.sp, color = ThakkuColors.FrostedWhite)
                    }
                }
            }

            if (noticeText != null) {
                item {
                    GlassCard(
                        shape = RoundedCornerShape(14.dp),
                        backgroundColor = ThakkuColors.GlassCardActive,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = noticeText ?: "",
                            color = ThakkuColors.FrostedWhite,
                            fontSize = 11.5.sp,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }

            // SECTION 1: ANDROID PERMISSIONS
            item {
                SectionHeader("ANDROID PERMISSIONS")
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val hasPostNotif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
                    } else true

                    PermissionActionCard(
                        title = "App Notification Permission",
                        status = if (hasPostNotif) "Granted" else "Required for alerts & wake indicator",
                        isReady = hasPostNotif,
                        icon = Icons.Default.Notifications,
                        actionLabel = if (hasPostNotif) "Settings" else "Grant",
                        tag = "perm_post_notifications",
                        onAction = {
                            if (!hasPostNotif && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                openAppNotificationSettings(context, context.packageName)
                            }
                        }
                    )

                    PermissionActionCard(
                        title = "Notification Listener Access",
                        status = if (diagState.isNotificationAccessGranted) {
                            if (diagState.isListenerConnected) "Granted & Bound" else "Granted (Rebind Available)"
                        } else {
                            "Disabled in Android Settings"
                        },
                        isReady = diagState.isNotificationAccessGranted && diagState.isListenerConnected,
                        icon = Icons.Default.NotificationsActive,
                        actionLabel = "Configure",
                        tag = "perm_notification_listener",
                        onAction = { WhatsAppNotificationListenerService.openNotificationAccessSettings(context) }
                    )

                    PermissionActionCard(
                        title = "Microphone Access (RECORD_AUDIO)",
                        status = if (wakeSnapshot.micPermissionGranted) "Granted for voice & wake engine" else "Not granted",
                        isReady = wakeSnapshot.micPermissionGranted,
                        icon = Icons.Default.Mic,
                        actionLabel = if (wakeSnapshot.micPermissionGranted) "Settings" else "Grant",
                        tag = "perm_microphone",
                        onAction = {
                            if (!wakeSnapshot.micPermissionGranted) {
                                micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            } else {
                                openAppDetailsSettings(context)
                            }
                        }
                    )

                    PermissionActionCard(
                        title = "Battery Optimization State",
                        status = if (diagState.isBatteryOptimizationExempt) {
                            "Unrestricted (Doze Exempt)"
                        } else {
                            "Optimized — Nothing OS may throttle background tasks"
                        },
                        isReady = diagState.isBatteryOptimizationExempt,
                        icon = Icons.Default.BatteryChargingFull,
                        actionLabel = if (diagState.isBatteryOptimizationExempt) "Verified" else "Allow",
                        tag = "perm_battery_optimization",
                        onAction = { BatteryOptimizationHelper.requestIgnoreBatteryOptimizations(context) }
                    )

                    PermissionActionCard(
                        title = "Default Digital Assistant Role",
                        status = if (wakeSnapshot.isDefaultAssistantHeld) {
                            "CHRONOS is Default Digital Assistant"
                        } else if (wakeSnapshot.assistantRoleAvailable) {
                            "Not set (Required for system Assistant gesture)"
                        } else {
                            "Assistant role unavailable on this build"
                        },
                        isReady = wakeSnapshot.isDefaultAssistantHeld,
                        icon = Icons.Default.Assistant,
                        actionLabel = if (wakeSnapshot.isDefaultAssistantHeld) "Settings" else "Set Default",
                        tag = "perm_default_assistant",
                        onAction = {
                            try {
                                roleLauncher.launch(WakeCapabilityInspector.createRequestAssistantRoleIntent(context))
                            } catch (_: Throwable) {
                                context.startActivity(WakeCapabilityInspector.createVoiceInputSettingsIntent())
                            }
                        }
                    )

                    PermissionActionCard(
                        title = "Background Activity Restrictions",
                        status = if (diagState.isBackgroundRestricted) {
                            "Restricted by Android / Nothing OS"
                        } else {
                            "No OS background restriction detected"
                        },
                        isReady = !diagState.isBackgroundRestricted,
                        icon = Icons.Default.SettingsApplications,
                        actionLabel = "App Info",
                        tag = "perm_background_restriction",
                        onAction = { openAppDetailsSettings(context) }
                    )
                }
            }

            // SECTION 2: CHRONOS WAKE ENGINE
            item {
                Spacer(modifier = Modifier.height(4.dp))
                SectionHeader("CHRONOS WAKE ENGINE (PHRASE: \"CHRONOS\")")
            }

            item {
                GlassCard(
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Hands-Free Wake Phrase Fallback",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.5.sp,
                                    color = ThakkuColors.TextPrimary
                                )
                                Text(
                                    text = wakeSnapshot.activeModeLabel,
                                    fontSize = 10.5.sp,
                                    color = ThakkuColors.SilverAccent
                                )
                            }
                            GlassBadge(
                                text = if (isWakeRunning) "LISTENING" else "IDLE",
                                color = if (isWakeRunning) ThakkuColors.FrostedWhite else ThakkuColors.TextMuted
                            )
                        }

                        Text(
                            text = "Hardware DSP Status: ${wakeSnapshot.hardwareHotwordStatus.detail}",
                            fontSize = 11.sp,
                            color = ThakkuColors.TextMuted,
                            lineHeight = 15.sp
                        )

                        HorizontalDivider(color = Color(0x1AFFFFFF), thickness = 0.5.dp)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    text = "Enable Foreground Wake Service",
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp,
                                    color = ThakkuColors.TextPrimary
                                )
                                Text(
                                    text = "Shows persistent microphone indicator notification while active.",
                                    fontSize = 10.sp,
                                    color = ThakkuColors.TextMuted
                                )
                            }
                            Switch(
                                checked = isWakeRunning,
                                onCheckedChange = { wantEnable ->
                                    if (wantEnable) {
                                        if (!wakeSnapshot.micPermissionGranted) {
                                            micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        } else {
                                            showWakeDisclosureDialog = true
                                        }
                                    } else {
                                        ChronosWakeForegroundService.stop(context)
                                        noticeText = "CHRONOS Wake Engine stopped."
                                    }
                                },
                                modifier = Modifier.testTag("switch_wake_engine"),
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = ThakkuColors.DeepBlack,
                                    checkedTrackColor = ThakkuColors.FrostedWhite,
                                    uncheckedThumbColor = ThakkuColors.TextMuted,
                                    uncheckedTrackColor = ThakkuColors.GlassSurfaceDark
                                )
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    text = "Spoken Voice Responses (TTS)",
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp,
                                    color = ThakkuColors.TextPrimary
                                )
                                Text(
                                    text = "Read answers aloud when triggered by wake phrase or microphone.",
                                    fontSize = 10.sp,
                                    color = ThakkuColors.TextMuted
                                )
                            }
                            Switch(
                                checked = voiceResponsesEnabled,
                                onCheckedChange = { voiceResponder.setVoiceResponsesEnabled(it) },
                                modifier = Modifier.testTag("switch_voice_tts"),
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = ThakkuColors.DeepBlack,
                                    checkedTrackColor = ThakkuColors.FrostedWhite,
                                    uncheckedThumbColor = ThakkuColors.TextMuted,
                                    uncheckedTrackColor = ThakkuColors.GlassSurfaceDark
                                )
                            )
                        }
                    }
                }
            }

            // SECTION 3: TELEGRAM
            item {
                Spacer(modifier = Modifier.height(4.dp))
                SectionHeader("TELEGRAM NOTIFICATIONS & RECEIVERS")
            }

            item {
                GlassCard(
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val tgObservedLabel = when (diagState.telegramAppNotificationObserved) {
                            true -> "Observed Active (Notifications visible to listener)"
                            false -> "Not Observed"
                            null -> "Not Yet Observed in Current Session"
                        }

                        TelemetryPairRow("Telegram App Notifications", tgObservedLabel)
                        TelemetryPairRow("Bot API Receiver", "${botState.name} (${diagState.botUpdateMode})")
                        TelemetryPairRow("Personal TDLib Auth", "${personalState.name} (${diagState.tdlibInitStatus})")

                        Text(
                            text = "Note: For Telegram notifications to work reliably, ensure Private Chat and Group notifications are enabled inside the Telegram app settings, and disable Bot Privacy Mode via @BotFather if reading group replies.",
                            fontSize = 10.5.sp,
                            color = ThakkuColors.TextMuted,
                            lineHeight = 14.sp
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    text = "Optional Notification Fallback",
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp,
                                    color = ThakkuColors.TextPrimary
                                )
                                Text(
                                    text = "Separate from TDLib. Records visible Telegram notifications silently without auto-replying.",
                                    fontSize = 10.sp,
                                    color = ThakkuColors.TextMuted
                                )
                            }
                            Switch(
                                checked = personalFallbackEnabled,
                                onCheckedChange = { personalManager.setNotificationFallbackEnabled(it) },
                                modifier = Modifier.testTag("switch_tg_notif_fallback"),
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = ThakkuColors.DeepBlack,
                                    checkedTrackColor = ThakkuColors.FrostedWhite,
                                    uncheckedThumbColor = ThakkuColors.TextMuted,
                                    uncheckedTrackColor = ThakkuColors.GlassSurfaceDark
                                )
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            GlassButton(
                                onClick = { openAppNotificationSettings(context, "org.telegram.messenger") },
                                isPrimary = false,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Telegram Notif Settings", fontSize = 10.5.sp, color = ThakkuColors.TextPrimary)
                            }
                            GlassButton(
                                onClick = onOpenTelegramCentre,
                                isPrimary = true,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Telegram Centre", fontSize = 10.5.sp, color = ThakkuColors.TextPrimary)
                            }
                        }
                    }
                }
            }

            // SECTION 4: WHATSAPP
            item {
                Spacer(modifier = Modifier.height(4.dp))
                SectionHeader("WHATSAPP BACKGROUND LISTENER")
            }

            item {
                GlassCard(
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        TelemetryPairRow(
                            "Notification Access",
                            if (diagState.isNotificationAccessGranted) "Granted" else "Permission Missing"
                        )
                        TelemetryPairRow(
                            "Listener Connection",
                            if (diagState.isListenerConnected) "Bound & Connected" else "Disconnected"
                        )
                        TelemetryPairRow(
                            "Last Received Notification",
                            formatBgTimestamp(diagState.lastReceivedNotificationTimestamp)
                        )
                        TelemetryPairRow(
                            "Last Processed Message",
                            formatBgTimestamp(diagState.lastSuccessfullyProcessedTimestamp)
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            GlassButton(
                                onClick = { WhatsAppNotificationListenerService.requestListenerRebind(context) },
                                isPrimary = false,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Rebind Listener", fontSize = 11.sp, color = ThakkuColors.TextPrimary)
                            }
                            GlassButton(
                                onClick = { openAppNotificationSettings(context, "com.whatsapp") },
                                isPrimary = false,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("WhatsApp Notif Settings", fontSize = 10.5.sp, color = ThakkuColors.TextPrimary)
                            }
                        }
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    if (showWakeDisclosureDialog) {
        AlertDialog(
            onDismissRequest = { showWakeDisclosureDialog = false },
            containerColor = ThakkuColors.GlassSurfaceDark,
            titleContentColor = ThakkuColors.TextPrimary,
            textContentColor = ThakkuColors.TextSecondary,
            modifier = Modifier.border(1.dp, ThakkuColors.SpecularGlassBorderBrush, RoundedCornerShape(24.dp)),
            title = { Text("Enable CHRONOS Wake Engine?", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "When enabled, CHRONOS starts a foreground microphone service that displays the ongoing notification: \"CHRONOS is listening for its wake phrase.\"",
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    )
                    Text(
                        text = "• Privacy: Local voice-activity detection stays on your device. No raw audio recordings are saved or uploaded to Gemini.\n" +
                            "• Battery: Continuous VAD consumes additional battery compared to manual voice activation. You can stop listening anytime from the notification or here.",
                        fontSize = 11.sp,
                        color = ThakkuColors.TextMuted,
                        lineHeight = 16.sp
                    )
                }
            },
            confirmButton = {
                GlassButton(
                    onClick = {
                        showWakeDisclosureDialog = false
                        val res = ChronosWakeForegroundService.start(context)
                        noticeText = if (res.isSuccess) {
                            "CHRONOS Wake Engine started. Say \"CHRONOS\" anytime."
                        } else {
                            res.exceptionOrNull()?.message ?: "Could not start Wake Engine."
                        }
                    },
                    isPrimary = true,
                    modifier = Modifier.testTag("btn_confirm_start_wake")
                ) {
                    Text("Start Listening", color = ThakkuColors.TextPrimary, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                GlassButton(onClick = { showWakeDisclosureDialog = false }, isPrimary = false) {
                    Text("Cancel", color = ThakkuColors.TextMuted)
                }
            }
        )
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelSmall.copy(
            color = ThakkuColors.SilverAccent,
            letterSpacing = 1.3.sp,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold
        )
    )
}

@Composable
private fun PermissionActionCard(
    title: String,
    status: String,
    isReady: Boolean,
    icon: ImageVector,
    actionLabel: String,
    tag: String,
    onAction: () -> Unit
) {
    GlassCard(
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f).padding(end = 8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(if (isReady) Color(0x2EFFFFFF) else Color(0x26E26D68))
                        .border(1.dp, if (isReady) Color(0x66FFFFFF) else Color(0x66E26D68), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (isReady) ThakkuColors.FrostedWhite else ThakkuColors.CoralRed,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Column {
                    Text(
                        text = title,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp,
                        color = ThakkuColors.TextPrimary
                    )
                    Text(
                        text = status,
                        fontSize = 10.5.sp,
                        color = if (isReady) ThakkuColors.SilverAccent else ThakkuColors.TextMuted
                    )
                }
            }
            GlassButton(
                onClick = onAction,
                isPrimary = !isReady,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.testTag(tag)
            ) {
                Text(actionLabel, fontSize = 11.sp, color = ThakkuColors.TextPrimary)
            }
        }
    }
}

@Composable
private fun TelemetryPairRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            color = ThakkuColors.TextMuted,
            modifier = Modifier.weight(0.45f)
        )
        Text(
            text = value,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = ThakkuColors.TextPrimary,
            modifier = Modifier.weight(0.55f)
        )
    }
}

private fun formatBgTimestamp(epochMs: Long): String {
    if (epochMs <= 0L) return "None Recorded"
    val sdf = SimpleDateFormat("dd MMM, hh:mm:ss a", Locale.getDefault())
    return sdf.format(Date(epochMs))
}

private fun openAppNotificationSettings(context: Context, pkg: String) {
    try {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, pkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", pkg, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        context.startActivity(intent)
    } catch (_: Throwable) {
        openAppDetailsSettings(context)
    }
}

private fun openAppDetailsSettings(context: Context) {
    try {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Throwable) {}
}
