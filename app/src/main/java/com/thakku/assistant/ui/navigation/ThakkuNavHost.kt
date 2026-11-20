package com.thakku.assistant.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.thakku.assistant.ui.components.*
import com.thakku.assistant.ui.screens.TemporalCommandCentreScreen
import com.thakku.assistant.ui.screens.VaultHubScreen
import com.thakku.assistant.ui.screens.channels.ChannelRoute
import com.thakku.assistant.ui.screens.channels.ChannelsHubScreen
import com.thakku.assistant.ui.screens.schedule.ScheduleListScreen
import com.thakku.assistant.ui.screens.settings.BackgroundAndNotificationsScreen
import com.thakku.assistant.ui.screens.settings.BackgroundDiagnosticsScreen
import com.thakku.assistant.ui.screens.settings.TelegramConnectionCentreScreen
import com.thakku.assistant.ui.theme.ThakkuColors
import com.thakku.assistant.viewmodel.ThakkuViewModel
import kotlin.math.roundToInt

/**
 * Root Navigation Shell for CHRONOS (3-Hub Architecture):
 * - Hub 1: Command (`TemporalCommandCentreScreen` with untouched Mechanical Cosmic Hourglass + 2x2 Bento Grid)
 * - Hub 2: Channels (`ChannelsHubScreen` -> WhatsApp, Telegram, Gmail, SMS drill-down Control Rooms)
 * - Hub 3: Vault (`VaultHubScreen` -> Hybrid Memory, Task & Approval History, System Diagnostics)
 *
 * Preserves full Major Update 05 Schedule Hub modal, Telegram Connection Centre, Background Diagnostics,
 * Quick Settings Drawer, and Master Kill Switch hibernation overlay.
 */
@Composable
fun ThakkuNavHost(
    viewModel: ThakkuViewModel,
    modifier: Modifier = Modifier
) {
    var currentTab by remember { mutableStateOf(ThakkuTab.COMMAND) }
    var channelsInitialRoute by remember { mutableStateOf(ChannelRoute.HUB) }
    var isScheduleHubOpen by remember { mutableStateOf(false) }

    val mascotMood by viewModel.mascotMood.collectAsState()
    val isMuted by viewModel.soundPlayer.isMuted.collectAsState()
    val isKillSwitchActive by viewModel.isKillSwitchActive.collectAsState()
    val pendingApprovals by viewModel.pendingApprovals.collectAsState()
    val isQuickSettingsOpen by viewModel.isQuickSettingsOpen.collectAsState()
    val isInstallModalOpen by viewModel.isInstallModalOpen.collectAsState()
    val isTelegramConnectionCentreOpen by viewModel.isTelegramConnectionCentreOpen.collectAsState()
    val isBackgroundDiagnosticsOpen by viewModel.isBackgroundDiagnosticsOpen.collectAsState()
    val isBackgroundNotificationsOpen by viewModel.isBackgroundNotificationsOpen.collectAsState()
    val screenShakeTrigger by viewModel.screenShakeTrigger.collectAsState()

    BackHandler(enabled = currentTab != ThakkuTab.COMMAND) {
        currentTab = ThakkuTab.COMMAND
    }

    val shakeOffset = remember { Animatable(0f) }
    LaunchedEffect(screenShakeTrigger) {
        if (screenShakeTrigger > 0) {
            shakeOffset.snapTo(0f)
            shakeOffset.animateTo(
                targetValue = 0f,
                animationSpec = keyframes {
                    durationMillis = 250
                    -8f at 50
                    8f at 100
                    -4f at 150
                    4f at 200
                    0f at 250
                }
            )
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ThakkuColors.AmoledBlack)
            .offset { IntOffset(shakeOffset.value.roundToInt(), 0) }
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = ThakkuColors.AmoledBlack,
            topBar = {
                ThakkuTopBar(
                    mood = mascotMood,
                    isMuted = isMuted,
                    pendingApprovalsCount = pendingApprovals.size,
                    isKillSwitchActive = isKillSwitchActive,
                    onMoodClick = { viewModel.openQuickSettings() },
                    onToggleMute = { viewModel.soundPlayer.toggleMute() },
                    onToggleKillSwitch = { viewModel.toggleKillSwitch() },
                    onOpenQuickSettings = { viewModel.toggleQuickSettings() },
                    onOpenInstall = { viewModel.toggleInstallModal() }
                )
            },
            bottomBar = {
                ThakkuBottomBar(
                    currentTab = currentTab,
                    pendingApprovalsCount = pendingApprovals.size,
                    onTabSelected = { tab ->
                        if (tab == ThakkuTab.CHANNELS) {
                            channelsInitialRoute = ChannelRoute.HUB
                        }
                        currentTab = tab
                    }
                )
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                when (currentTab) {
                    ThakkuTab.COMMAND -> TemporalCommandCentreScreen(
                        viewModel = viewModel,
                        onNavigateToTab = { tab ->
                            if (tab == ThakkuTab.CHANNELS) channelsInitialRoute = ChannelRoute.HUB
                            currentTab = tab
                        },
                        onOpenSchedules = { isScheduleHubOpen = true }
                    )
                    ThakkuTab.CHANNELS -> ChannelsHubScreen(
                        viewModel = viewModel,
                        initialRoute = channelsInitialRoute
                    )
                    ThakkuTab.VAULT -> VaultHubScreen(
                        viewModel = viewModel,
                        onOpenSchedules = { isScheduleHubOpen = true }
                    )
                }

                // AMOLED Hibernation Overlay when Master Kill Switch is ON
                if (isKillSwitchActive) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(ThakkuColors.GlassOverlay),
                        contentAlignment = Alignment.Center
                    ) {
                        BentoCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            contentPadding = PaddingValues(24.dp)
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(68.dp)
                                        .clip(CircleShape)
                                        .background(ThakkuColors.CoralRed.copy(alpha = 0.16f))
                                        .border(1.dp, ThakkuColors.CoralRed.copy(alpha = 0.6f), CircleShape)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PowerSettingsNew,
                                        contentDescription = "Hibernating",
                                        tint = ThakkuColors.CoralRed,
                                        modifier = Modifier.size(34.dp)
                                    )
                                }

                                Spacer(modifier = Modifier.height(16.dp))

                                Text(
                                    text = "CHRONOS is Hibernating",
                                    style = MaterialTheme.typography.titleLarge.copy(
                                        fontWeight = FontWeight.Bold,
                                        color = ThakkuColors.TextPrimary
                                    )
                                )

                                Spacer(modifier = Modifier.height(8.dp))

                                Text(
                                    text = "Master Kill Switch is ON. Background WhatsApp listener, Telegram sessions, SMS radar, and scheduled automation are paused.",
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        color = ThakkuColors.TitaniumMuted,
                                        textAlign = TextAlign.Center,
                                        lineHeight = 20.sp,
                                        fontSize = 13.sp
                                    )
                                )

                                Spacer(modifier = Modifier.height(20.dp))

                                GlassButton(
                                    onClick = { viewModel.setKillSwitch(false) },
                                    isPrimary = true,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(
                                        Icons.Default.PowerSettingsNew,
                                        contentDescription = null,
                                        tint = ThakkuColors.MutedLavender,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        "Resume CHRONOS",
                                        fontWeight = FontWeight.Bold,
                                        color = ThakkuColors.MutedLavender
                                    )
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                val context = LocalContext.current
                                GlassButton(
                                    onClick = { (context as? android.app.Activity)?.finishAffinity() },
                                    isPrimary = false,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = null,
                                        tint = ThakkuColors.CoralRed,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        "Exit Process Completely",
                                        fontWeight = FontWeight.SemiBold,
                                        color = ThakkuColors.CoralRed
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Major Update 05 Full Schedule & Android Clock Hub Overlay
        if (isScheduleHubOpen) {
            Dialog(
                onDismissRequest = { isScheduleHubOpen = false },
                properties = DialogProperties(usePlatformDefaultWidth = false)
            ) {
                AtmosphericBackground(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(WindowInsets.statusBars)
                    ) {
                        Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                            ChronosPageHeader(
                                title = "Schedules & Clock",
                                subtitle = "CHRONOS → Android Clock Engine",
                                onBack = { isScheduleHubOpen = false },
                                backTestTag = "schedule_hub_back"
                            )
                        }
                        ScheduleListScreen(
                            viewModel = viewModel,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        QuickSettingsDrawer(
            viewModel = viewModel,
            isOpen = isQuickSettingsOpen,
            onClose = { viewModel.toggleQuickSettings() }
        )

        InstallModal(
            isOpen = isInstallModalOpen,
            onDismiss = { viewModel.toggleInstallModal() }
        )

        if (isTelegramConnectionCentreOpen) {
            Dialog(
                onDismissRequest = { viewModel.closeTelegramConnectionCentre() },
                properties = DialogProperties(usePlatformDefaultWidth = false)
            ) {
                TelegramConnectionCentreScreen(
                    viewModel = viewModel,
                    onNavigateBack = { viewModel.closeTelegramConnectionCentre() },
                    applySystemInsets = true,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        if (isBackgroundDiagnosticsOpen) {
            Dialog(
                onDismissRequest = { viewModel.closeBackgroundDiagnostics() },
                properties = DialogProperties(usePlatformDefaultWidth = false)
            ) {
                BackgroundDiagnosticsScreen(
                    onNavigateBack = { viewModel.closeBackgroundDiagnostics() },
                    applySystemInsets = true,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        if (isBackgroundNotificationsOpen) {
            Dialog(
                onDismissRequest = { viewModel.closeBackgroundNotifications() },
                properties = DialogProperties(usePlatformDefaultWidth = false)
            ) {
                BackgroundAndNotificationsScreen(
                    onNavigateBack = { viewModel.closeBackgroundNotifications() },
                    onOpenDiagnostics = {
                        viewModel.closeBackgroundNotifications()
                        viewModel.openBackgroundDiagnostics()
                    },
                    onOpenTelegramCentre = {
                        viewModel.closeBackgroundNotifications()
                        viewModel.openTelegramConnectionCentre()
                    },
                    applySystemInsets = true,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}
