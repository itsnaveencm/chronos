package com.thakku.assistant.ui.screens.settings

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.thakku.assistant.background.BackgroundDiagnosticTracker
import com.thakku.assistant.security.SecureCredentialStore
import com.thakku.assistant.telegram.bot.BotConnectionState
import com.thakku.assistant.telegram.bot.TelegramBotManager
import com.thakku.assistant.telegram.personal.PersonalAuthState
import com.thakku.assistant.telegram.personal.TelegramPersonalManager
import com.thakku.assistant.ui.components.*
import com.thakku.assistant.ui.theme.ThakkuColors
import com.thakku.assistant.viewmodel.ThakkuViewModel
import com.thakku.assistant.wake.ChronosVoiceResponder
import com.thakku.assistant.wake.ChronosWakeForegroundService
import com.thakku.assistant.wake.WakeCapabilityInspector
import com.thakku.assistant.workspace.WhatsAppNotificationListenerService

enum class SystemRoute {
    HOME,
    PERMISSIONS_AUTONOMY,
    BACKGROUND_NOTIFICATIONS,
    BACKGROUND_DIAGNOSTICS,
    TELEGRAM,
    VOICE_AUDIO,
    STORAGE_DATA,
    ABOUT
}

private data class SearchableSystemTarget(
    val id: String,
    val title: String,
    val subtitle: String,
    val keywords: String,
    val icon: ImageVector,
    val badge: String? = null,
    val onOpen: () -> Unit
)

@Composable
fun SystemHubScreen(
    viewModel: ThakkuViewModel,
    onNavigateToTab: (ThakkuTab) -> Unit,
    onOpenWhatsAppWorkspace: () -> Unit,
    initialRoute: SystemRoute = SystemRoute.HOME,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    val isKillSwitchActive by viewModel.isKillSwitchActive.collectAsState()
    val isMuted by viewModel.soundPlayer.isMuted.collectAsState()
    val pendingApprovals by viewModel.pendingApprovals.collectAsState()
    val schedules by viewModel.schedules.collectAsState()

    val tracker = remember { BackgroundDiagnosticTracker.getInstance(context) }
    val diagState by tracker.state.collectAsState()

    val botManager = remember { TelegramBotManager.getInstance(context) }
    val botState by botManager.connectionState.collectAsState()
    val botUser by botManager.botUser.collectAsState()

    val personalManager = remember { TelegramPersonalManager.getInstance(context) }
    val personalState by personalManager.authState.collectAsState()
    val personalDiagnostics by personalManager.authDiagnostics.collectAsState()

    val wakeSnapshot by WakeCapabilityInspector.snapshot.collectAsState()
    val isWakeRunning by ChronosWakeForegroundService.isRunning.collectAsState()
    val voiceResponder = remember { ChronosVoiceResponder.getInstance(context) }
    val voiceResponsesEnabled by voiceResponder.voiceResponsesEnabled.collectAsState()

    val cacheSizeMb by viewModel.deviceManager.cacheSizeMb.collectAsState()

    var currentRoute by remember(initialRoute) { mutableStateOf(initialRoute) }
    var telegramInitialRoute by remember { mutableStateOf(TelegramRoute.LANDING) }
    var searchQuery by remember { mutableStateOf("") }
    var cacheNotice by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(currentRoute) {
        val granted = WhatsAppNotificationListenerService.isNotificationAccessGranted(context)
        val connected = WhatsAppNotificationListenerService.instance != null
        tracker.refreshSystemStatus(granted, connected)
        WakeCapabilityInspector.inspect(context)
    }

    BackHandler(enabled = currentRoute != SystemRoute.HOME) {
        currentRoute = SystemRoute.HOME
    }

    when (currentRoute) {
        SystemRoute.BACKGROUND_NOTIFICATIONS -> {
            BackgroundAndNotificationsScreen(
                onNavigateBack = { currentRoute = SystemRoute.HOME },
                onOpenDiagnostics = { currentRoute = SystemRoute.BACKGROUND_DIAGNOSTICS },
                onOpenTelegramCentre = {
                    telegramInitialRoute = TelegramRoute.LANDING
                    currentRoute = SystemRoute.TELEGRAM
                },
                applySystemInsets = false,
                modifier = modifier
            )
        }

        SystemRoute.BACKGROUND_DIAGNOSTICS -> {
            BackgroundDiagnosticsScreen(
                onNavigateBack = { currentRoute = SystemRoute.HOME },
                applySystemInsets = false,
                modifier = modifier
            )
        }

        SystemRoute.TELEGRAM -> {
            TelegramConnectionCentreScreen(
                viewModel = viewModel,
                onNavigateBack = { currentRoute = SystemRoute.HOME },
                initialRoute = telegramInitialRoute,
                applySystemInsets = false,
                modifier = modifier
            )
        }

        SystemRoute.PERMISSIONS_AUTONOMY -> {
            PermissionsAndAutonomyScreen(
                isKillSwitchActive = isKillSwitchActive,
                pendingApprovalsCount = pendingApprovals.size,
                hasNotificationAccess = diagState.isNotificationAccessGranted,
                hasMicPermission = wakeSnapshot.micPermissionGranted,
                isIgnoringBattery = diagState.isBatteryOptimizationExempt,
                onToggleKillSwitch = { viewModel.setKillSwitch(it) },
                onOpenApprovals = { onNavigateToTab(ThakkuTab.TASKS) },
                onOpenBackgroundPermissions = { currentRoute = SystemRoute.BACKGROUND_NOTIFICATIONS },
                onOpenListenerSettings = {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                },
                onBack = { currentRoute = SystemRoute.HOME },
                modifier = modifier
            )
        }

        SystemRoute.VOICE_AUDIO -> {
            VoiceAndAppearanceScreen(
                voiceResponsesEnabled = voiceResponsesEnabled,
                isMuted = isMuted,
                isWakeRunning = isWakeRunning,
                onToggleVoiceResponses = { voiceResponder.setVoiceResponsesEnabled(it) },
                onToggleMute = { viewModel.soundPlayer.toggleMute() },
                onTestHaptics = { viewModel.deviceManager.triggerHaptics() },
                onOpenWakeSettings = { currentRoute = SystemRoute.BACKGROUND_NOTIFICATIONS },
                onBack = { currentRoute = SystemRoute.HOME },
                modifier = modifier
            )
        }

        SystemRoute.STORAGE_DATA -> {
            StorageAndDataScreen(
                context = context,
                cacheSizeMb = cacheSizeMb,
                cleanNotice = cacheNotice,
                onPurgeCache = {
                    val freed = viewModel.deviceManager.clearCache()
                    cacheNotice = "Cleared ${"%.1f".format(freed)} MB of temporary cache."
                },
                onBack = { currentRoute = SystemRoute.HOME },
                modifier = modifier
            )
        }

        SystemRoute.ABOUT -> {
            AboutChronosScreen(
                tdlibReady = personalDiagnostics.nativeLibraryLoaded,
                onBack = { currentRoute = SystemRoute.HOME },
                modifier = modifier
            )
        }

        SystemRoute.HOME -> {
            val waSummary = when {
                !diagState.isNotificationAccessGranted -> "Permission Needed"
                diagState.isListenerConnected -> "Listening"
                else -> "Standby"
            }
            val tgSummary = when {
                botState == BotConnectionState.CONNECTED && (personalState == PersonalAuthState.READY || personalState == PersonalAuthState.AUTHORIZED) -> "Bot + Personal Active"
                botState == BotConnectionState.CONNECTED -> "Bot @${botUser?.username ?: "Active"}"
                personalDiagnostics.apiIdConfigured && personalDiagnostics.apiHashConfigured -> "Keystore Configured"
                else -> "Not Configured"
            }

            val searchableTargets = remember(
                diagState, botState, personalState, personalDiagnostics,
                isKillSwitchActive, isWakeRunning, voiceResponsesEnabled, cacheSizeMb, pendingApprovals.size
            ) {
                listOf(
                    SearchableSystemTarget(
                        id = "tg_centre",
                        title = "Telegram Connection Centre",
                        subtitle = "Manage Telegram Bot API & Personal TDLib integration",
                        keywords = "telegram bot token integration chat permissions policy",
                        icon = Icons.Default.Send,
                        badge = tgSummary,
                        onOpen = {
                            telegramInitialRoute = TelegramRoute.LANDING
                            currentRoute = SystemRoute.TELEGRAM
                        }
                    ),
                    SearchableSystemTarget(
                        id = "tg_bot",
                        title = "Telegram Bot API Setup",
                        subtitle = "@BotFather token, webhook/polling receiver, test connection",
                        keywords = "telegram botfather token webhook polling 409",
                        icon = Icons.Default.SmartToy,
                        badge = botState.name,
                        onOpen = {
                            telegramInitialRoute = TelegramRoute.BOT_DETAIL
                            currentRoute = SystemRoute.TELEGRAM
                        }
                    ),
                    SearchableSystemTarget(
                        id = "tg_personal",
                        title = "Personal Telegram Account (TDLib)",
                        subtitle = "Telegram API ID, API Hash Keystore vault & account sign-in",
                        keywords = "telegram personal tdlib api id hash keystore login phone 2fa",
                        icon = Icons.Default.Person,
                        badge = if (personalDiagnostics.apiIdConfigured && personalDiagnostics.apiHashConfigured) "VAULT SAVED" else "SETUP",
                        onOpen = {
                            telegramInitialRoute = TelegramRoute.PERSONAL_DETAIL
                            currentRoute = SystemRoute.TELEGRAM
                        }
                    ),
                    SearchableSystemTarget(
                        id = "wa_listener",
                        title = "WhatsApp Notification Listener",
                        subtitle = "Background incoming message listener & contact rules",
                        keywords = "whatsapp notification listener background reply contacts",
                        icon = Icons.Default.Chat,
                        badge = waSummary,
                        onOpen = onOpenWhatsAppWorkspace
                    ),
                    SearchableSystemTarget(
                        id = "bg_notifications",
                        title = "Background & Notifications Centre",
                        subtitle = "Android Notification Access, Battery Optimization & Wake Engine",
                        keywords = "background notifications battery optimization nothing os wake engine microphone",
                        icon = Icons.Default.NotificationsActive,
                        badge = if (isWakeRunning) "Wake ON" else "Standby",
                        onOpen = { currentRoute = SystemRoute.BACKGROUND_NOTIFICATIONS }
                    ),
                    SearchableSystemTarget(
                        id = "bg_diagnostics",
                        title = "Background Diagnostics & Telemetry",
                        subtitle = "Live pipeline telemetry, WorkManager catch-up & service health",
                        keywords = "diagnostics telemetry pipeline logs workmanager service health",
                        icon = Icons.Default.MonitorHeart,
                        onOpen = { currentRoute = SystemRoute.BACKGROUND_DIAGNOSTICS }
                    ),
                    SearchableSystemTarget(
                        id = "perms_autonomy",
                        title = "Permissions, Privacy & Autonomy",
                        subtitle = "Master Kill Switch, human approvals, and permission status",
                        keywords = "permissions privacy kill switch approval gate security",
                        icon = Icons.Default.Shield,
                        badge = if (isKillSwitchActive) "KILLED" else if (pendingApprovals.isNotEmpty()) "${pendingApprovals.size} Pending" else "Active",
                        onOpen = { currentRoute = SystemRoute.PERMISSIONS_AUTONOMY }
                    ),
                    SearchableSystemTarget(
                        id = "voice_audio",
                        title = "Voice, Audio & Haptics",
                        subtitle = "Spoken TTS responses, sound mute, haptics & monochrome glass theme",
                        keywords = "voice tts speech mute audio haptics theme appearance",
                        icon = Icons.Default.GraphicEq,
                        badge = if (voiceResponsesEnabled) "TTS ON" else "Silent",
                        onOpen = { currentRoute = SystemRoute.VOICE_AUDIO }
                    ),
                    SearchableSystemTarget(
                        id = "storage_data",
                        title = "Storage, Cache & Keystore Vault",
                        subtitle = "${"%.1f".format(cacheSizeMb)} MB cache • Encrypted credential status",
                        keywords = "storage cache clear data keystore vault reset",
                        icon = Icons.Default.Storage,
                        badge = "${"%.1f".format(cacheSizeMb)} MB",
                        onOpen = { currentRoute = SystemRoute.STORAGE_DATA }
                    ),
                    SearchableSystemTarget(
                        id = "about_chronos",
                        title = "About CHRONOS",
                        subtitle = "Version, device target, and local security guarantees",
                        keywords = "about version chronos privacy architecture",
                        icon = Icons.Default.Info,
                        onOpen = { currentRoute = SystemRoute.ABOUT }
                    )
                )
            }

            val filteredSearch = remember(searchQuery, searchableTargets) {
                if (searchQuery.isBlank()) emptyList()
                else {
                    val q = searchQuery.trim()
                    searchableTargets.filter {
                        it.title.contains(q, ignoreCase = true) ||
                            it.subtitle.contains(q, ignoreCase = true) ||
                            it.keywords.contains(q, ignoreCase = true)
                    }
                }
            }

            AtmosphericBackground(modifier = modifier) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp)
                        .testTag("system_hub_list"),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(top = 8.dp, bottom = 96.dp)
                ) {
                    item {
                        ChronosPageHeader(
                            title = "System & Settings",
                            subtitle = "CHRONOS CONTROL ARCHITECTURE"
                        )
                    }

                    // Live Searchable Settings Bar
                    item {
                        GlassTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = "Search settings, Telegram, WhatsApp, voice, permissions...",
                            leadingIcon = {
                                Icon(Icons.Default.Search, contentDescription = "Search Settings", tint = ThakkuColors.SilverAccent)
                            },
                            trailingIcon = {
                                if (searchQuery.isNotBlank()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Default.Clear, contentDescription = "Clear Search", tint = ThakkuColors.TextMuted)
                                    }
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("system_settings_search")
                        )
                    }

                    if (searchQuery.isNotBlank()) {
                        item {
                            ChronosSectionHeader(title = "Search Results (${filteredSearch.size})")
                        }
                        if (filteredSearch.isEmpty()) {
                            item {
                                ChronosEmptyState(
                                    icon = Icons.Default.SearchOff,
                                    title = "No matching settings",
                                    subtitle = "Try searching for Telegram, WhatsApp, Battery, Voice, Cache, or Kill Switch."
                                )
                            }
                        } else {
                            items(filteredSearch, key = { it.id }) { target ->
                                ChronosHubRow(
                                    title = target.title,
                                    subtitle = target.subtitle,
                                    icon = target.icon,
                                    badge = target.badge,
                                    onClick = target.onOpen
                                )
                            }
                        }
                    } else {
                        // Group 1: Permissions & Privacy
                        item { ChronosSectionHeader(title = "Permissions & Privacy") }
                        item {
                            ChronosHubRow(
                                title = "Permissions & Autonomy",
                                subtitle = "Notification access, microphone, Master Kill Switch & approval gate",
                                icon = Icons.Default.Shield,
                                badge = if (isKillSwitchActive) "KILLED" else if (pendingApprovals.isNotEmpty()) "${pendingApprovals.size} Approvals" else "Secured",
                                isAlert = isKillSwitchActive || !diagState.isNotificationAccessGranted,
                                testTag = "sys_permissions_autonomy",
                                onClick = { currentRoute = SystemRoute.PERMISSIONS_AUTONOMY }
                            )
                        }

                        // Group 2: Background Intelligence
                        item {
                            Spacer(modifier = Modifier.height(2.dp))
                            ChronosSectionHeader(title = "Background Intelligence")
                        }
                        item {
                            ChronosHubRow(
                                title = "Background & Notifications",
                                subtitle = "Nothing OS battery exemption, Notification Access & Wake Engine",
                                icon = Icons.Default.NotificationsActive,
                                badge = if (isWakeRunning) "Wake Active" else "Standby",
                                isHighlighted = isWakeRunning,
                                testTag = "sys_bg_notifications",
                                onClick = { currentRoute = SystemRoute.BACKGROUND_NOTIFICATIONS }
                            )
                        }
                        item {
                            ChronosHubRow(
                                title = "Background Diagnostics",
                                subtitle = "Live WhatsApp/Telegram receivers, WorkManager sync & event logs",
                                icon = Icons.Default.MonitorHeart,
                                badge = "Inspect",
                                testTag = "sys_bg_diagnostics",
                                onClick = { currentRoute = SystemRoute.BACKGROUND_DIAGNOSTICS }
                            )
                        }

                        // Group 3: Integrations
                        item {
                            Spacer(modifier = Modifier.height(2.dp))
                            ChronosSectionHeader(title = "Integrations")
                        }
                        item {
                            ChronosHubRow(
                                title = "Telegram Connection Centre",
                                subtitle = "Separate Bot API & Personal TDLib configuration, permissions & policy",
                                icon = Icons.Default.Send,
                                badge = tgSummary,
                                isHighlighted = botState == BotConnectionState.CONNECTED || personalState == PersonalAuthState.READY,
                                isAlert = botState == BotConnectionState.ERROR || botState == BotConnectionState.WEBHOOK_ACTIVE,
                                testTag = "sys_telegram_integration",
                                onClick = {
                                    telegramInitialRoute = TelegramRoute.LANDING
                                    currentRoute = SystemRoute.TELEGRAM
                                }
                            )
                        }
                        item {
                            ChronosHubRow(
                                title = "WhatsApp Listener",
                                subtitle = "NotificationListenerService monitoring & contact auto-reply rules",
                                icon = Icons.Default.Chat,
                                badge = waSummary,
                                isHighlighted = diagState.isListenerConnected,
                                isAlert = !diagState.isNotificationAccessGranted,
                                testTag = "sys_whatsapp_integration",
                                onClick = onOpenWhatsAppWorkspace
                            )
                        }
                        item {
                            ChronosHubRow(
                                title = "Android Clock Sync",
                                subtitle = "Native alarm & timer handoff across scheduled cycles",
                                icon = Icons.Default.AccessTime,
                                badge = "${schedules.size} Active",
                                testTag = "sys_clock_integration",
                                onClick = { onNavigateToTab(ThakkuTab.SCHEDULES) }
                            )
                        }

                        // Group 4: Application
                        item {
                            Spacer(modifier = Modifier.height(2.dp))
                            ChronosSectionHeader(title = "Application")
                        }
                        item {
                            ChronosHubRow(
                                title = "Voice, Audio & Appearance",
                                subtitle = "TTS voice replies, mute, tactile haptics & monochrome glass theme",
                                icon = Icons.Default.GraphicEq,
                                badge = if (isMuted) "Muted" else if (voiceResponsesEnabled) "TTS ON" else "Standard",
                                testTag = "sys_voice_audio",
                                onClick = { currentRoute = SystemRoute.VOICE_AUDIO }
                            )
                        }
                        item {
                            ChronosHubRow(
                                title = "Storage, Cache & Keystore",
                                subtitle = "${"%.1f".format(cacheSizeMb)} MB temp cache • Local encrypted vault inspection",
                                icon = Icons.Default.Storage,
                                badge = "${"%.1f".format(cacheSizeMb)} MB",
                                testTag = "sys_storage_data",
                                onClick = { currentRoute = SystemRoute.STORAGE_DATA }
                            )
                        }
                        item {
                            ChronosHubRow(
                                title = "About CHRONOS",
                                subtitle = "Temporal Intelligence System v${BuildConfig.VERSION_NAME}",
                                icon = Icons.Default.Info,
                                testTag = "sys_about",
                                onClick = { currentRoute = SystemRoute.ABOUT }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionsAndAutonomyScreen(
    isKillSwitchActive: Boolean,
    pendingApprovalsCount: Int,
    hasNotificationAccess: Boolean,
    hasMicPermission: Boolean,
    isIgnoringBattery: Boolean,
    onToggleKillSwitch: (Boolean) -> Unit,
    onOpenApprovals: () -> Unit,
    onOpenBackgroundPermissions: () -> Unit,
    onOpenListenerSettings: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    AtmosphericBackground(modifier = modifier) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(top = 8.dp, bottom = 90.dp)
        ) {
            item {
                ChronosPageHeader(
                    title = "Permissions & Autonomy",
                    subtitle = "System → Permissions & Privacy",
                    onBack = onBack
                )
            }

            item {
                GlassCard(
                    shape = RoundedCornerShape(18.dp),
                    backgroundColor = if (isKillSwitchActive) Color(0x33E26D68) else ThakkuColors.GlassCard
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                            Text(
                                text = "Master Emergency Kill Switch",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = if (isKillSwitchActive) ThakkuColors.CoralRed else ThakkuColors.TextPrimary
                            )
                            Text(
                                text = "Immediately pauses all background listeners, alarms, and automated dispatches.",
                                fontSize = 11.5.sp,
                                color = ThakkuColors.TextMuted,
                                lineHeight = 15.sp
                            )
                        }
                        Switch(
                            checked = isKillSwitchActive,
                            onCheckedChange = onToggleKillSwitch,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = ThakkuColors.CoralRed,
                                uncheckedThumbColor = ThakkuColors.TextMuted,
                                uncheckedTrackColor = Color(0x3317191D)
                            )
                        )
                    }
                }
            }

            item { ChronosSectionHeader(title = "Android Runtime Permissions") }
            item {
                GlassCard(shape = RoundedCornerShape(18.dp)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        PermissionStatusLine("Notification Listener Access", hasNotificationAccess)
                        PermissionStatusLine("Microphone (Voice & Wake)", hasMicPermission)
                        PermissionStatusLine("Unrestricted Battery Mode", isIgnoringBattery)
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            GlassButton(
                                onClick = onOpenBackgroundPermissions,
                                isPrimary = true,
                                modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                            ) {
                                Text("Manage Permissions", fontSize = 11.5.sp, color = ThakkuColors.TextPrimary, maxLines = 1, softWrap = false)
                            }
                            GlassButton(
                                onClick = onOpenListenerSettings,
                                isPrimary = false,
                                modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                            ) {
                                Text("Android Listener", fontSize = 11.5.sp, color = ThakkuColors.FrostedWhite, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }

            item {
                ChronosHubRow(
                    title = "Human Approval Gate Queue",
                    subtitle = "Inspect or approve pending sensitive outgoing actions",
                    icon = Icons.Default.VerifiedUser,
                    badge = if (pendingApprovalsCount > 0) "$pendingApprovalsCount Waiting" else "Clear",
                    isAlert = pendingApprovalsCount > 0,
                    onClick = onOpenApprovals
                )
            }
        }
    }
}

@Composable
private fun PermissionStatusLine(label: String, granted: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, fontSize = 12.5.sp, color = ThakkuColors.TextSecondary)
        ChronosStatusPill(
            text = if (granted) "GRANTED" else "MISSING",
            isHighlight = granted,
            isAlert = !granted
        )
    }
}

@Composable
private fun VoiceAndAppearanceScreen(
    voiceResponsesEnabled: Boolean,
    isMuted: Boolean,
    isWakeRunning: Boolean,
    onToggleVoiceResponses: (Boolean) -> Unit,
    onToggleMute: () -> Unit,
    onTestHaptics: () -> Unit,
    onOpenWakeSettings: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    AtmosphericBackground(modifier = modifier) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(top = 8.dp, bottom = 90.dp)
        ) {
            item {
                ChronosPageHeader(
                    title = "Voice, Audio & Appearance",
                    subtitle = "System → Application",
                    onBack = onBack
                )
            }

            item {
                GlassCard(shape = RoundedCornerShape(18.dp)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text("Spoken Voice Responses (TTS)", fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = ThakkuColors.TextPrimary)
                                Text("Read command replies aloud when triggered by voice or Wake Engine.", fontSize = 11.sp, color = ThakkuColors.TextMuted)
                            }
                            Switch(
                                checked = voiceResponsesEnabled,
                                onCheckedChange = onToggleVoiceResponses,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = ThakkuColors.FrostedWhite,
                                    checkedTrackColor = ThakkuColors.SilverAccent,
                                    uncheckedThumbColor = ThakkuColors.TextMuted,
                                    uncheckedTrackColor = ThakkuColors.GlassSurfaceDark
                                )
                            )
                        }

                        HorizontalDivider(color = Color(0x1AFFFFFF))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text("System UI Sound Effects", fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = ThakkuColors.TextPrimary)
                                Text(if (isMuted) "Muted" else "Chimes & feedback sounds enabled", fontSize = 11.sp, color = ThakkuColors.TextMuted)
                            }
                            GlassButton(onClick = onToggleMute, isPrimary = !isMuted) {
                                Icon(
                                    imageVector = if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                                    contentDescription = null,
                                    tint = ThakkuColors.FrostedWhite,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (isMuted) "Unmute" else "Mute", fontSize = 11.5.sp, color = ThakkuColors.TextPrimary)
                            }
                        }

                        HorizontalDivider(color = Color(0x1AFFFFFF))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text("Tactile Haptic Pulse", fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = ThakkuColors.TextPrimary)
                                Text("Test physical feedback pulse on device motor.", fontSize = 11.sp, color = ThakkuColors.TextMuted)
                            }
                            GlassButton(onClick = onTestHaptics, isPrimary = false) {
                                Text("Test Pulse", fontSize = 11.5.sp, color = ThakkuColors.FrostedWhite)
                            }
                        }
                    }
                }
            }

            item {
                ChronosHubRow(
                    title = "Wake Word Listening Engine",
                    subtitle = "Configure explicit opt-in 'Hey Chronos' foreground detection",
                    icon = Icons.Default.Mic,
                    badge = if (isWakeRunning) "ACTIVE" else "MANUAL",
                    onClick = onOpenWakeSettings
                )
            }

            item {
                GlassCard(shape = RoundedCornerShape(18.dp)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Visual Identity", fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = ThakkuColors.TextPrimary)
                        Text(
                            text = "Monochrome Obsidian & Frosted Glass theme is locked to maintain high contrast and OLED efficiency across CMF Phone 1 / Nothing OS.",
                            fontSize = 11.5.sp,
                            color = ThakkuColors.TextMuted,
                            lineHeight = 16.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StorageAndDataScreen(
    context: android.content.Context,
    cacheSizeMb: Float,
    cleanNotice: String?,
    onPurgeCache: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val store = remember { SecureCredentialStore.getInstance(context) }
    val hasBotToken = store.hasSecret(SecureCredentialStore.SECRET_TELEGRAM_BOT_TOKEN)
    val hasTdLibCreds = store.hasSecret(SecureCredentialStore.SECRET_TELEGRAM_API_ID) &&
        store.hasSecret(SecureCredentialStore.SECRET_TELEGRAM_API_HASH)

    AtmosphericBackground(modifier = modifier) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(top = 8.dp, bottom = 90.dp)
        ) {
            item {
                ChronosPageHeader(
                    title = "Storage, Cache & Vault",
                    subtitle = "System → Application",
                    onBack = onBack
                )
            }

            item {
                GlassCard(shape = RoundedCornerShape(18.dp)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("Application Cache", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = ThakkuColors.TextPrimary)
                                Text(
                                    text = cleanNotice ?: "${"%.1f".format(cacheSizeMb)} MB temporary storage",
                                    fontSize = 11.5.sp,
                                    color = ThakkuColors.TextMuted
                                )
                            }
                            GlassButton(onClick = onPurgeCache, isPrimary = true) {
                                Text("Purge Cache", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = ThakkuColors.TextPrimary)
                            }
                        }
                    }
                }
            }

            item {
                GlassCard(shape = RoundedCornerShape(18.dp)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Android Keystore Vault Status", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = ThakkuColors.TextPrimary)
                        PermissionStatusLine("Hardware Keystore AES-256-GCM", store.isHardwareKeystoreActive())
                        PermissionStatusLine("Telegram Bot Token Vaulted", hasBotToken)
                        PermissionStatusLine("TDLib API ID & Hash Vaulted", hasTdLibCreds)
                    }
                }
            }
        }
    }
}

@Composable
private fun AboutChronosScreen(
    tdlibReady: Boolean,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    AtmosphericBackground(modifier = modifier) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(top = 8.dp, bottom = 90.dp)
        ) {
            item {
                ChronosPageHeader(
                    title = "About CHRONOS",
                    subtitle = "System → Application",
                    onBack = onBack
                )
            }

            item {
                GlassCard(shape = RoundedCornerShape(20.dp)) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("CHRONOS Temporal Intelligence System", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = ThakkuColors.TextPrimary)
                        Text("Version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", fontSize = 12.sp, color = ThakkuColors.SilverAccent)
                        HorizontalDivider(color = Color(0x1AFFFFFF))
                        Text(
                            text = "• Local persistence via Room SQLite (thakku_database v5)\n" +
                                "• Secrets protected locally with Android Keystore AES-256-GCM\n" +
                                "• Background WhatsApp & notification processing via NotificationListenerService + WorkManager\n" +
                                "• Telegram Bot API long-polling with webhook conflict guard\n" +
                                "• Personal Telegram TDLib binary status: ${if (tdlibReady) "Bundled & Ready" else "Requires native libtdjni.so AAR"}",
                            fontSize = 11.5.sp,
                            color = ThakkuColors.TextSecondary,
                            lineHeight = 18.sp
                        )
                    }
                }
            }
        }
    }
}
