package com.thakku.assistant.ui.navigation

import androidx.compose.animation.*
import androidx.compose.animation.core.*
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.activity.compose.BackHandler
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thakku.assistant.ui.components.*
import com.thakku.assistant.ui.screens.*
import com.thakku.assistant.ui.screens.settings.SystemHubScreen
import com.thakku.assistant.ui.theme.ThakkuColors
import com.thakku.assistant.viewmodel.ThakkuViewModel
import kotlin.math.roundToInt

@Composable
fun ThakkuNavHost(
    viewModel: ThakkuViewModel,
    modifier: Modifier = Modifier
) {
    var currentTab by remember { mutableStateOf(ThakkuTab.COMMAND) }
    var workspaceInitialSection by remember { mutableStateOf(WorkspaceSection.HUB) }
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

    // Tactile screen shake animation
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
            .offset { IntOffset(shakeOffset.value.roundToInt(), 0) }
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = ThakkuColors.DeepBlack,
            topBar = {
                ThakkuTopBar(
                    mood = mascotMood,
                    isMuted = isMuted,
                    pendingApprovalsCount = pendingApprovals.size,
                    isKillSwitchActive = isKillSwitchActive,
                    onMoodClick = {
                        viewModel.openQuickSettings()
                    },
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
                        if (tab == ThakkuTab.WORKSPACE) {
                            workspaceInitialSection = WorkspaceSection.HUB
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
                            if (tab == ThakkuTab.WORKSPACE) workspaceInitialSection = WorkspaceSection.HUB
                            currentTab = tab
                        }
                    )
                    ThakkuTab.SCHEDULES -> com.thakku.assistant.ui.screens.schedule.ScheduleListScreen(
                        viewModel = viewModel
                    )
                    ThakkuTab.TASKS -> TasksScreen(
                        viewModel = viewModel,
                        onNavigateToApprovals = {}
                    )
                    ThakkuTab.WORKSPACE -> WorkspaceScreen(
                        viewModel = viewModel,
                        initialSection = workspaceInitialSection
                    )
                    ThakkuTab.SYSTEM -> SystemHubScreen(
                        viewModel = viewModel,
                        onNavigateToTab = { tab ->
                            if (tab == ThakkuTab.WORKSPACE) workspaceInitialSection = WorkspaceSection.HUB
                            currentTab = tab
                        },
                        onOpenWhatsAppWorkspace = {
                            workspaceInitialSection = WorkspaceSection.WHATSAPP
                            currentTab = ThakkuTab.WORKSPACE
                        }
                    )
                }

                // Full Frosted Glass Hibernation Overlay when Master Kill Switch is ON
                if (isKillSwitchActive) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(ThakkuColors.GlassOverlay),
                        contentAlignment = Alignment.Center
                    ) {
                        GlassSurface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            shape = RoundedCornerShape(28.dp),
                            backgroundColor = ThakkuColors.GlassSurfaceDark,
                            borderColor = ThakkuColors.CoralRed.copy(alpha = 0.5f)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(72.dp)
                                        .clip(CircleShape)
                                        .background(ThakkuColors.CoralRed.copy(alpha = 0.2f))
                                        .border(1.5.dp, ThakkuColors.CoralRed, CircleShape)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PowerSettingsNew,
                                        contentDescription = "Hibernating",
                                        tint = ThakkuColors.CoralRed,
                                        modifier = Modifier.size(38.dp)
                                    )
                                }

                                Spacer(modifier = Modifier.height(16.dp))

                                Text(
                                    text = "Chronos is Hibernating",
                                    style = MaterialTheme.typography.titleLarge.copy(
                                        fontWeight = FontWeight.Bold,
                                        color = ThakkuColors.TextPrimary
                                    )
                                )

                                Spacer(modifier = Modifier.height(8.dp))

                                Text(
                                    text = "Emergency Kill Switch is ON. Background WhatsApp bot listener, alarm schedules, and battery usage are completely stopped.",
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        color = ThakkuColors.TextSecondary,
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
                                        tint = ThakkuColors.FrostedWhite,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        "Resume Chronos (Turn Off Kill Switch)",
                                        fontWeight = FontWeight.Bold,
                                        color = ThakkuColors.TextPrimary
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

        // Pull-Down Quick Settings Control Center
        QuickSettingsDrawer(
            viewModel = viewModel,
            isOpen = isQuickSettingsOpen,
            onClose = { viewModel.toggleQuickSettings() }
        )

        // Physical Phone Install QR Code Modal
        InstallModal(
            isOpen = isInstallModalOpen,
            onDismiss = { viewModel.toggleInstallModal() }
        )

        // CHRONOS -> Settings -> Integrations -> Telegram Connection Centre
        if (isTelegramConnectionCentreOpen) {
            androidx.compose.ui.window.Dialog(
                onDismissRequest = { viewModel.closeTelegramConnectionCentre() },
                properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
            ) {
                com.thakku.assistant.ui.screens.settings.TelegramConnectionCentreScreen(
                    viewModel = viewModel,
                    onNavigateBack = { viewModel.closeTelegramConnectionCentre() },
                    applySystemInsets = true,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // CHRONOS -> System -> Background Intelligence
        if (isBackgroundDiagnosticsOpen) {
            androidx.compose.ui.window.Dialog(
                onDismissRequest = { viewModel.closeBackgroundDiagnostics() },
                properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
            ) {
                com.thakku.assistant.ui.screens.settings.BackgroundDiagnosticsScreen(
                    onNavigateBack = { viewModel.closeBackgroundDiagnostics() },
                    applySystemInsets = true,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // CHRONOS -> Settings -> Background & Notifications
        if (isBackgroundNotificationsOpen) {
            androidx.compose.ui.window.Dialog(
                onDismissRequest = { viewModel.closeBackgroundNotifications() },
                properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
            ) {
                com.thakku.assistant.ui.screens.settings.BackgroundAndNotificationsScreen(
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
