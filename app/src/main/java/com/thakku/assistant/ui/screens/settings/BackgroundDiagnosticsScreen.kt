package com.thakku.assistant.ui.screens.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thakku.assistant.background.BackgroundDiagnosticState
import com.thakku.assistant.background.BackgroundDiagnosticTracker
import com.thakku.assistant.background.BackgroundEventEngine
import com.thakku.assistant.background.BatteryOptimizationHelper
import com.thakku.assistant.telegram.bot.BotConnectionState
import com.thakku.assistant.telegram.bot.TelegramBotManager
import com.thakku.assistant.ui.components.GlassButton
import com.thakku.assistant.ui.components.GlassCard
import com.thakku.assistant.ui.components.GlassIconButton
import com.thakku.assistant.ui.theme.ThakkuColors
import com.thakku.assistant.wake.WakeCapabilityInspector
import com.thakku.assistant.workspace.WhatsAppNotificationListenerService
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

/**
 * CHRONOS -> System -> Background Intelligence (Major Update 08 Part 13).
 * Displays live telemetry across Wake Engine, WhatsApp, Telegram Bot,
 * Personal Telegram (TDLib), and Battery & Android subsystems with zero green colors
 * and zero credential/body leaks.
 */
@Composable
fun BackgroundDiagnosticsScreen(
    onNavigateBack: () -> Unit,
    applySystemInsets: Boolean = true,
    modifier: Modifier = Modifier
) {
    BackHandler { onNavigateBack() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tracker = remember { BackgroundDiagnosticTracker.getInstance(context) }
    val eventEngine = remember { BackgroundEventEngine.getInstance(context) }
    val botManager = remember { TelegramBotManager.getInstance(context) }

    val state by tracker.state.collectAsState()
    val pipelineEvents by eventEngine.recentEvents.collectAsState()
    val botState by botManager.connectionState.collectAsState()
    var actionNotice by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        val granted = WhatsAppNotificationListenerService.isNotificationAccessGranted(context)
        val connected = WhatsAppNotificationListenerService.instance != null
        tracker.refreshSystemStatus(granted, connected)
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
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        GlassIconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier
                                .size(40.dp)
                                .testTag("btn_diagnostics_back")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = ThakkuColors.TextPrimary
                            )
                        }
                        Column {
                            Text(
                                text = "CHRONOS → SYSTEM",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = ThakkuColors.TextMuted,
                                    letterSpacing = 1.4.sp,
                                    fontSize = 10.sp
                                )
                            )
                            Text(
                                text = "Background Intelligence",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    color = ThakkuColors.TextPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                        }
                    }

                    GlassIconButton(
                        onClick = {
                            val granted = WhatsAppNotificationListenerService.isNotificationAccessGranted(context)
                            val connected = WhatsAppNotificationListenerService.instance != null
                            tracker.refreshSystemStatus(granted, connected)
                            WakeCapabilityInspector.inspect(context)
                        },
                        modifier = Modifier
                            .size(38.dp)
                            .testTag("btn_diagnostics_refresh")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Refresh Telemetry",
                            tint = ThakkuColors.FrostedWhite
                        )
                    }
                }
            }

            if (actionNotice != null) {
                item {
                    GlassCard(
                        shape = RoundedCornerShape(12.dp),
                        backgroundColor = ThakkuColors.GlassCardActive,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = actionNotice ?: "",
                            color = ThakkuColors.FrostedWhite,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }

            // Master Status Banner
            item {
                MonitoringMasterBanner(state = state)
            }

            // Quick Actions for Core Permissions
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HealthStatusRow(
                        title = "Notification Access",
                        subtitle = if (state.isNotificationAccessGranted) "Granted to Chronos" else "Permission missing in Android Settings",
                        isHealthy = state.isNotificationAccessGranted,
                        icon = Icons.Default.NotificationsActive,
                        actionLabel = if (!state.isNotificationAccessGranted) "Enable Access" else "Configured",
                        actionTag = "btn_grant_notif_access",
                        onAction = { WhatsAppNotificationListenerService.openNotificationAccessSettings(context) }
                    )

                    HealthStatusRow(
                        title = "NotificationListener Binding",
                        subtitle = if (state.isListenerConnected) "IPC Active & Bound" else "Disconnected by OS Standby",
                        isHealthy = state.isListenerConnected,
                        icon = Icons.Default.Dns,
                        actionLabel = "Force Rebind",
                        actionTag = "btn_force_rebind",
                        onAction = { WhatsAppNotificationListenerService.requestListenerRebind(context) }
                    )

                    HealthStatusRow(
                        title = "Battery Standby Exemption",
                        subtitle = if (state.isBatteryOptimizationExempt) {
                            "Unrestricted (Doze exempt on Android 16)"
                        } else {
                            "Restricted: Nothing OS may sleep background tasks"
                        },
                        isHealthy = state.isBatteryOptimizationExempt,
                        icon = Icons.Default.BatteryChargingFull,
                        actionLabel = if (!state.isBatteryOptimizationExempt) "Grant Unrestricted" else "Unrestricted",
                        actionTag = "btn_grant_battery_exemption",
                        onAction = { BatteryOptimizationHelper.requestIgnoreBatteryOptimizations(context) }
                    )
                }
            }

            // 1. WAKE ENGINE TELEMETRY
            item {
                TelemetrySubsystemCard(
                    title = "1. Wake Engine Telemetry",
                    icon = Icons.Default.GraphicEq,
                    rows = listOf(
                        "Hardware DSP Availability" to state.wakeHardwareAvailability,
                        "Default Assistant Role" to state.wakeDefaultAssistantStatus,
                        "Wake Phrase" to state.wakePhraseStatus,
                        "Active Detection Mode" to state.wakeActiveDetectionMode,
                        "Microphone Permission" to if (state.wakeMicPermissionGranted) "Granted" else "Not Granted",
                        "Foreground Wake Service" to if (state.wakeForegroundServiceActive) "Active (chronos_wake_engine)" else "Inactive",
                        "Last Wake Activation" to formatTimestampOrNone(state.wakeLastActivationTimestamp),
                        "Last Wake Error" to state.wakeLastError.ifBlank { "None" }
                    )
                )
            }

            // 2. WHATSAPP TELEMETRY
            item {
                TelemetrySubsystemCard(
                    title = "2. WhatsApp Telemetry",
                    icon = Icons.Default.MarkChatRead,
                    rows = listOf(
                        "Notification Access" to if (state.isNotificationAccessGranted) "Granted" else "Missing",
                        "Listener Connected" to if (state.isListenerConnected) "Connected" else "Disconnected",
                        "Notifications Intercepted" to "${state.totalReceivedNotifications}",
                        "Replies Dispatched" to "${state.totalProcessedReplies}",
                        "Last Received Notification" to formatTimestampOrNone(state.lastReceivedNotificationTimestamp),
                        "Last Processed Message" to formatTimestampOrNone(state.lastSuccessfullyProcessedTimestamp),
                        "Last Reply Sent" to formatTimestampOrNone(state.lastWhatsAppReplyTimestamp),
                        "Last Processing Fault" to state.lastProcessingError.ifBlank { "None" }
                    )
                )
            }

            // 3. TELEGRAM BOT TELEMETRY
            item {
                TelemetrySubsystemCard(
                    title = "3. Telegram Bot API Telemetry",
                    icon = Icons.Default.SmartToy,
                    rows = listOf(
                        "Token Validation" to state.botTokenValidationState,
                        "Update Receiver Mode" to state.botUpdateMode,
                        "Webhook Configured" to if (state.botWebhookUrlConfigured) "Yes (Conflict Risk for Polling)" else "No (Polling Clear)",
                        "Last Update Received" to formatTimestampOrNone(state.botLastUpdateReceivedTs),
                        "Last Update Processed" to formatTimestampOrNone(state.botLastUpdateProcessedTs),
                        "Last sendMessage Result" to state.botLastSendMessageResult,
                        "Last Bot Error" to state.botLastError.ifBlank { "None" }
                    ),
                    footerContent = {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (botState == BotConnectionState.WEBHOOK_ACTIVE) {
                                GlassButton(
                                    onClick = {
                                        scope.launch {
                                            val res = botManager.clearWebhookAndEnablePolling()
                                            actionNotice = if (res.isSuccess) {
                                                "Webhook cleared. Long-polling resumed."
                                            } else {
                                                res.exceptionOrNull()?.message ?: "Failed to clear webhook."
                                            }
                                        }
                                    },
                                    isPrimary = true,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Clear Webhook", fontSize = 10.5.sp, color = ThakkuColors.TextPrimary)
                                }
                            }
                            if (botManager.hasConfiguredToken()) {
                                GlassButton(
                                    onClick = {
                                        scope.launch {
                                            val res = botManager.syncPendingUpdatesOnce()
                                            actionNotice = if (res.isSuccess) {
                                                "Synced ${res.getOrNull() ?: 0} updates."
                                            } else {
                                                res.exceptionOrNull()?.message ?: "Sync skipped."
                                            }
                                        }
                                    },
                                    isPrimary = false,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Sync Updates Now", fontSize = 10.5.sp, color = ThakkuColors.TextPrimary)
                                }
                            }
                        }
                    }
                )
            }

            // 4. PERSONAL TELEGRAM (TDLIB) TELEMETRY
            item {
                TelemetrySubsystemCard(
                    title = "4. Personal Telegram (TDLib) Telemetry",
                    icon = Icons.Default.Person,
                    rows = listOf(
                        "TDLib Init Status" to state.tdlibInitStatus,
                        "TDLib Auth State" to state.tdlibAuthState,
                        "Code Delivery Method" to state.tdlibCodeDeliveryMethod,
                        "Session State" to state.tdlibSessionState,
                        "Last TDLib Update" to formatTimestampOrNone(state.tdlibLastUpdateReceivedTs),
                        "Last Reconnection" to formatTimestampOrNone(state.tdlibLastReconnectionTs),
                        "Telegram App Notifications" to when (state.telegramAppNotificationObserved) {
                            true -> "Observed"
                            false -> "Not Observed"
                            null -> "Not Yet Observed"
                        },
                        "Last TDLib Error" to state.tdlibLastError.ifBlank { "None" }
                    )
                )
            }

            // 5. GMAIL READ-ONLY OAUTH TELEMETRY
            item {
                TelemetrySubsystemCard(
                    title = "5. Gmail Read-Only OAuth Telemetry",
                    icon = Icons.Default.Email,
                    rows = listOf(
                        "OAuth Token Status" to state.gmailTokenStatus,
                        "Account" to state.gmailAccountEmail,
                        "Scope & Privacy" to "gmail.readonly (LOCAL_ONLY)",
                        "Synced Messages" to "${state.gmailSyncedCount}",
                        "Last Gmail Sync" to formatTimestampOrNone(state.gmailLastSyncTs),
                        "Last Gmail Error" to state.gmailLastError.ifBlank { "None" }
                    )
                )
            }

            // 6. READ-ONLY SMS LISTENER TELEMETRY
            item {
                TelemetrySubsystemCard(
                    title = "6. Read-Only SMS Reminder Engine",
                    icon = Icons.Default.Sms,
                    rows = listOf(
                        "SMS Permissions" to if (state.smsPermissionGranted) "RECEIVE_SMS + READ_SMS Granted" else "Permission Needed (Read-Only)",
                        "Send Permission" to "DISABLED (Strictly Read-Only)",
                        "Listener Status" to if (state.smsListenerActive) "Active (ChronosSmsReceiver)" else "Inactive",
                        "Selective Autonomy" to state.smsAutonomyMode,
                        "SMS Evaluated / Reminders" to "${state.smsProcessedCount} / ${state.smsRemindersTriggered}"
                    )
                )
            }

            // 7. BATTERY & ANDROID TELEMETRY
            item {
                TelemetrySubsystemCard(
                    title = "7. Battery & Android OS Telemetry",
                    icon = Icons.Default.Memory,
                    rows = listOf(
                        "Background Restricted" to if (state.isBackgroundRestricted) "Yes (Restricted)" else "No (Unrestricted)",
                        "Battery Exemption" to if (state.isBatteryOptimizationExempt) "Exempt from Doze" else "Standard Doze Active",
                        "Active Foreground Services" to if (state.activeForegroundServices.isEmpty()) "None" else state.activeForegroundServices.joinToString(", "),
                        "Last Background Event" to state.lastBackgroundEventSummary.ifBlank { "None" },
                        "Last Event Time" to formatTimestampOrNone(state.lastBackgroundEventTimestamp)
                    )
                )
            }

            // Unified Pipeline Stage Trace
            if (pipelineEvents.isNotEmpty()) {
                item {
                    Text(
                        text = "CENTRAL EVENT ENGINE PIPELINE (${pipelineEvents.size})",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = ThakkuColors.SilverAccent,
                            letterSpacing = 1.2.sp,
                            fontSize = 10.sp
                        )
                    )
                }
                items(pipelineEvents.takeLast(8).reversed()) { ev ->
                    GlassCard(
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${ev.sourceIntegration.name} • ${ev.status.name}",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = ThakkuColors.FrostedWhite
                                )
                                Text(
                                    text = formatTimestamp(ev.timestamp),
                                    fontSize = 9.sp,
                                    color = ThakkuColors.TextMuted
                                )
                            }
                            Text(
                                text = "${ev.eventType} (${ev.permissionScope}): ${ev.stageSummary}",
                                fontSize = 10.5.sp,
                                color = ThakkuColors.TextSecondary
                            )
                        }
                    }
                }
            }

            // Sanitized Event Log
            item {
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "EVENT HISTORY (ZERO-LEAK AUDIT)",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = ThakkuColors.TextMuted,
                            letterSpacing = 1.2.sp,
                            fontSize = 10.sp
                        )
                    )
                    Text(
                        text = "No Tokens / Bodies Logged",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = ThakkuColors.SilverAccent,
                            fontSize = 9.5.sp
                        )
                    )
                }
            }

            if (state.recentEvents.isEmpty()) {
                item {
                    GlassCard(
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "No background events logged yet in current session.",
                                style = MaterialTheme.typography.bodySmall.copy(color = ThakkuColors.TextMuted)
                            )
                        }
                    }
                }
            } else {
                items(state.recentEvents) { event ->
                    DiagnosticEventCard(event = event)
                }
            }

            item {
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun TelemetrySubsystemCard(
    title: String,
    icon: ImageVector,
    rows: List<Pair<String, String>>,
    footerContent: (@Composable () -> Unit)? = null
) {
    GlassCard(
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = ThakkuColors.FrostedWhite,
                    modifier = Modifier.size(17.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.Bold,
                        color = ThakkuColors.TextPrimary
                    )
                )
            }
            HorizontalDivider(color = Color(0x1AFFFFFF), thickness = 0.5.dp)
            rows.forEach { (k, v) ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = k,
                        fontSize = 11.sp,
                        color = ThakkuColors.TextMuted,
                        modifier = Modifier.weight(0.45f)
                    )
                    Text(
                        text = v,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (v.contains("error", ignoreCase = true) || v.contains("Missing", ignoreCase = true) || v.contains("Conflict", ignoreCase = true)) {
                            ThakkuColors.Amber
                        } else {
                            ThakkuColors.TextPrimary
                        },
                        modifier = Modifier.weight(0.55f)
                    )
                }
            }
            if (footerContent != null) {
                Spacer(modifier = Modifier.height(4.dp))
                footerContent()
            }
        }
    }
}

@Composable
private fun MonitoringMasterBanner(state: BackgroundDiagnosticState) {
    val isAllGood = state.isNotificationAccessGranted && state.isListenerConnected && state.isBatteryOptimizationExempt
    val bannerBg = when {
        isAllGood -> Brush.linearGradient(listOf(Color(0x2EFFFFFF), Color(0x1417191D)))
        !state.isNotificationAccessGranted -> Brush.linearGradient(listOf(Color(0x33E26D68), Color(0x1F2B1516)))
        !state.isListenerConnected -> Brush.linearGradient(listOf(Color(0x33E5A93C), Color(0x1F2A1E0B)))
        else -> Brush.linearGradient(listOf(Color(0x2E292C31), Color(0x1F17191D)))
    }

    val bannerBorder = when {
        isAllGood -> Color(0x66FFFFFF)
        !state.isNotificationAccessGranted -> ThakkuColors.CoralRed.copy(alpha = 0.5f)
        !state.isListenerConnected -> Color(0x80E5A93C)
        else -> Color(0x4DE2E4E9)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .border(1.dp, bannerBorder, RoundedCornerShape(18.dp))
            .background(bannerBg)
            .padding(14.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(Color(0x33FFFFFF))
                    .border(1.dp, bannerBorder, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isAllGood) Icons.Default.Security else Icons.Default.WarningAmber,
                    contentDescription = null,
                    tint = ThakkuColors.FrostedWhite,
                    modifier = Modifier.size(22.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "STATUS: ${state.processingStatus}",
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = if (isAllGood) ThakkuColors.FrostedWhite else ThakkuColors.Amber,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                )
                Text(
                    text = if (isAllGood) {
                        "Chronos is actively monitoring authorized channels."
                    } else if (!state.isNotificationAccessGranted) {
                        "Grant Notification Access to enable background message receipt."
                    } else if (!state.isListenerConnected) {
                        "Listener disconnected. Tap 'Force Rebind' below to reconnect."
                    } else {
                        "Grant Unrestricted Battery to ensure network connectivity in Doze."
                    },
                    style = MaterialTheme.typography.bodySmall.copy(
                        color = ThakkuColors.TextPrimary,
                        fontSize = 11.5.sp
                    )
                )
            }
        }
    }
}

@Composable
private fun HealthStatusRow(
    title: String,
    subtitle: String,
    isHealthy: Boolean,
    icon: ImageVector,
    actionLabel: String,
    actionTag: String,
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
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(if (isHealthy) Color(0x2EFFFFFF) else Color(0x26E26D68))
                        .border(1.dp, if (isHealthy) Color(0x66FFFFFF) else Color(0x66E26D68), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (isHealthy) ThakkuColors.FrostedWhite else ThakkuColors.CoralRed,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Column {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = FontWeight.Bold,
                            color = ThakkuColors.TextPrimary,
                            fontSize = 12.5.sp
                        )
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = ThakkuColors.TextMuted,
                            fontSize = 10.5.sp
                        )
                    )
                }
            }

            GlassButton(
                onClick = onAction,
                isPrimary = !isHealthy,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.testTag(actionTag)
            ) {
                Text(
                    text = actionLabel,
                    fontSize = 11.sp,
                    color = ThakkuColors.TextPrimary
                )
            }
        }
    }
}

@Composable
private fun DiagnosticEventCard(event: com.thakku.assistant.background.DiagnosticLogItem) {
    GlassCard(
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (event.isError) ThakkuColors.CoralRed else ThakkuColors.FrostedWhite)
            )
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "[${event.tag}]",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = if (event.isError) ThakkuColors.CoralRed else ThakkuColors.FrostedWhite,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp
                        )
                    )
                    Text(
                        text = formatTimestamp(event.timestamp),
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = ThakkuColors.TextMuted,
                            fontSize = 9.sp
                        )
                    )
                }
                Text(
                    text = event.summary,
                    style = MaterialTheme.typography.bodySmall.copy(
                        color = ThakkuColors.TextPrimary,
                        fontSize = 11.sp
                    )
                )
            }
        }
    }
}

private fun formatTimestampOrNone(epochMs: Long): String {
    if (epochMs <= 0L) return "None Recorded"
    return formatTimestamp(epochMs)
}

private fun formatTimestamp(epochMs: Long): String {
    val date = Date(epochMs)
    val sdf = SimpleDateFormat("dd MMM, hh:mm:ss a", Locale.getDefault())
    return sdf.format(date)
}
