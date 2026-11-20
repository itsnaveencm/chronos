package com.thakku.assistant.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thakku.assistant.background.BackgroundDiagnosticTracker
import com.thakku.assistant.data.local.ApprovalEntity
import com.thakku.assistant.data.local.ScheduleEntity
import com.thakku.assistant.gmail.GmailAuthStatus
import com.thakku.assistant.schedule.ClockHandoffHelper
import com.thakku.assistant.schedule.ScheduleManager
import com.thakku.assistant.telegram.bot.BotConnectionState
import com.thakku.assistant.telegram.bot.TelegramBotManager
import com.thakku.assistant.telegram.personal.PersonalAuthState
import com.thakku.assistant.telegram.personal.TelegramPersonalManager
import com.thakku.assistant.ui.components.*
import com.thakku.assistant.ui.screens.schedule.*
import com.thakku.assistant.ui.theme.ChronosTextStyles
import com.thakku.assistant.ui.theme.DotMatrixFontFamily
import com.thakku.assistant.ui.theme.ThakkuColors
import com.thakku.assistant.viewmodel.ThakkuViewModel
import com.thakku.assistant.wake.ChronosWakeForegroundService
import com.thakku.assistant.workspace.OwnerMode
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.*

/**
 * HUB 1: COMMAND (Home Dashboard)
 *
 * Structure:
 * 1. Top Hero: Untouched Mechanical Cosmic Hourglass (`ChronosEngine`)
 * 2. Temporal Readout: Dot-Matrix status subtitle (`CHRONOS • IN SYNCHRONY`) + large Dot-Matrix digital clock + active schedule line
 * 3. Horizontal Pill Strip (Weather-Forecast style): Upcoming Android Clock synced slots & quick focus mode
 * 4. 2x2 Modular Bento Grid (12dp spacing, #121316 matte cards, #24262D 1dp borders, 20dp corners):
 *    - Card 1: UP NEXT & Approvals (inline Approve #B8A9E8 / Deny #24262D)
 *    - Card 2: INTELLIGENCE & Channels Pulse (WhatsApp, Telegram, Gmail, SMS + Gemini readiness)
 *    - Card 3: TIME VAULT Summary (memories, active reminders, completed tasks)
 *    - Card 4: QUICK CONTROLS (Max 3 actions: Voice/Wake, Owner Mode, Diagnostics)
 * 5. Bottom Command Input Pill ("How can I help you manage your time?" + Mic trigger)
 */
@Composable
fun TemporalCommandCentreScreen(
    viewModel: ThakkuViewModel,
    onNavigateToTab: (ThakkuTab) -> Unit,
    onOpenSchedules: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    val engineState by viewModel.engineState.collectAsState()
    val isVoiceActive by viewModel.isVoiceActive.collectAsState()
    val isProcessing by viewModel.isProcessing.collectAsState()
    val thinkingStep by viewModel.thinkingStep.collectAsState()
    val isKillSwitchActive by viewModel.isKillSwitchActive.collectAsState()

    val schedules by viewModel.schedules.collectAsState()
    val tasks by viewModel.tasks.collectAsState()
    val reminders by viewModel.reminders.collectAsState()
    val memories by viewModel.memories.collectAsState()
    val chatMessages by viewModel.chatMessages.collectAsState()
    val pendingApprovals by viewModel.pendingApprovals.collectAsState()
    val ownerMode by viewModel.ownerMode.collectAsState()

    val diagState by remember { BackgroundDiagnosticTracker.getInstance(context) }.state.collectAsState()
    val botState by remember { TelegramBotManager.getInstance(context) }.connectionState.collectAsState()
    val personalState by remember { TelegramPersonalManager.getInstance(context) }.authState.collectAsState()
    val gmailStatus by viewModel.gmailManager.authStatus.collectAsState()
    val isWakeRunning by ChronosWakeForegroundService.isRunning.collectAsState()

    var commandText by remember { mutableStateOf("") }

    // Live 12-hour Dot-Matrix Clock readout
    var currentTimeMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            currentTimeMillis = System.currentTimeMillis()
            delay(1000L)
        }
    }

    val clockFormat = remember { SimpleDateFormat("hh:mm a", Locale.getDefault()) }
    val dateFormat = remember { SimpleDateFormat("EEE, MMM d", Locale.getDefault()) }

    val activeSchedules = remember(schedules) {
        schedules.filter { it.status != ScheduleManager.STATUS_CANCELLED }
            .sortedWith(compareBy({ it.hour }, { it.minute }))
    }
    val nextSchedule = activeSchedules.firstOrNull()
    val nextApproval = pendingApprovals.firstOrNull()
    val activeRemindersCount = remember(reminders) { reminders.count { it.status == "active" } }
    val completedTasksCount = remember(tasks) { tasks.count { it.status == "completed" } }
    val latestChronosMessage = remember(chatMessages) {
        chatMessages.lastOrNull { it.sender == "thakku" || it.sender == "chronos" }
    }

    // Major Update 05 Scheduling Dialogs (preserved completely intact)
    val activeReviewSchedule by viewModel.activeReviewSchedule.collectAsState()
    val pendingConfirmationSchedule by viewModel.pendingConfirmationSchedule.collectAsState()
    val fallbackSchedule by viewModel.fallbackSchedule.collectAsState()
    val honestCancelSchedule by viewModel.honestCancelSchedule.collectAsState()

    activeReviewSchedule?.let { schedule ->
        ScheduleReviewDialog(
            schedule = schedule,
            onConfirmHandoff = { viewModel.launchClockHandoff(schedule, context) },
            onDismiss = { viewModel.dismissScheduleReview() }
        )
    }
    pendingConfirmationSchedule?.let { schedule ->
        ClockConfirmationDialog(
            schedule = schedule,
            onConfirmedSaved = { viewModel.confirmClockAlarmSaved(schedule.id) },
            onRetryHandoff = { viewModel.retryClockHandoff(schedule.id, context) },
            onKeepInApp = { viewModel.chooseChronosInternalAlarm(schedule.id) },
            onDismiss = { viewModel.dismissPendingConfirmation() }
        )
    }
    fallbackSchedule?.let { schedule ->
        ScheduleDateFallbackDialog(
            schedule = schedule,
            onChooseChronosAlarm = { viewModel.chooseChronosInternalAlarm(schedule.id) },
            onChooseCalendarEvent = { viewModel.chooseCalendarEvent(schedule.id, context) },
            onCancel = { viewModel.dismissFallbackDialog() }
        )
    }
    honestCancelSchedule?.let { schedule ->
        HonestCancellationDialog(
            schedule = schedule,
            onCancelHereAndOpenClock = {
                viewModel.confirmHonestCancel(schedule.id, openClock = true, activityContext = context)
            },
            onCancelHereOnly = {
                viewModel.confirmHonestCancel(schedule.id, openClock = false, activityContext = context)
            },
            onDismiss = { viewModel.dismissHonestCancelDialog() }
        )
    }

    val statusSubtitle = when {
        isKillSwitchActive -> "CHRONOS • HIBERNATING"
        engineState == EngineState.LISTENING -> "CHRONOS • LISTENING"
        engineState == EngineState.PROCESSING -> "CHRONOS • PROCESSING"
        engineState == EngineState.EXECUTING -> "CHRONOS • EXECUTING"
        else -> "CHRONOS • IN SYNCHRONY"
    }

    val scheduleStatusLine = when {
        nextSchedule != null -> {
            val formattedTime = ClockHandoffHelper.formatTime(nextSchedule.hour, nextSchedule.minute)
            "Next: ${nextSchedule.title} at $formattedTime • Android Clock Synced"
        }
        else -> "${dateFormat.format(Date(currentTimeMillis))} • Android Clock Ready"
    }

    AtmosphericBackground(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
        ) {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag("temporal_command_centre"),
                contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // 1. TOP HERO SECTION: Mechanical Cosmic Hourglass (UNTOUCHED)
                item(key = "hero_hourglass") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 360.dp)
                            .padding(horizontal = 24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        ChronosEngine(
                            state = engineState,
                            modifier = Modifier.fillMaxWidth(0.84f)
                        )
                    }
                }

                // 2. TEMPORAL READOUT: Dot-Matrix Status + Digital Clock + Active Schedule Line
                item(key = "temporal_readout") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .testTag("dot_matrix_clock_readout"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = statusSubtitle,
                            style = ChronosTextStyles.dotStatusSubtitle.copy(
                                color = if (isKillSwitchActive) ThakkuColors.CoralRed else ThakkuColors.MutedLavender
                            ),
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = clockFormat.format(Date(currentTimeMillis)).uppercase(Locale.getDefault()),
                            style = MaterialTheme.typography.displayLarge.copy(
                                color = ThakkuColors.TextPrimary
                            ),
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = scheduleStatusLine,
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = ThakkuColors.TitaniumMuted,
                                fontSize = 12.sp
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                // 3. HORIZONTAL PILL STRIP (Weather-Forecast Style)
                item(key = "forecast_pill_strip") {
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("schedule_pill_strip"),
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Quick Focus / Owner Mode Pill
                        item(key = "pill_focus_mode") {
                            ForecastStylePill(
                                topLabel = "MODE",
                                valueLabel = ownerMode.name,
                                icon = when (ownerMode) {
                                    OwnerMode.AUTO -> Icons.Default.AutoAwesome
                                    OwnerMode.AVAILABLE -> Icons.Default.Person
                                    OwnerMode.AWAY -> Icons.Default.Bedtime
                                },
                                isHighlighted = ownerMode == OwnerMode.AWAY,
                                onClick = {
                                    val next = when (ownerMode) {
                                        OwnerMode.AUTO -> OwnerMode.AVAILABLE
                                        OwnerMode.AVAILABLE -> OwnerMode.AWAY
                                        OwnerMode.AWAY -> OwnerMode.AUTO
                                    }
                                    viewModel.ownerAvailabilityManager.setMode(next)
                                }
                            )
                        }

                        // Upcoming Android Clock synced schedules
                        itemsIndexed(activeSchedules.take(6), key = { _, item -> item.id }) { index, schedule ->
                            ForecastStylePill(
                                topLabel = ClockHandoffHelper.formatTime(schedule.hour, schedule.minute),
                                valueLabel = schedule.title,
                                icon = Icons.Default.Alarm,
                                isHighlighted = index == 0,
                                onClick = {
                                    if (schedule.status == ScheduleManager.STATUS_HANDED_OFF) {
                                        viewModel.openPendingConfirmation(schedule)
                                    } else {
                                        viewModel.openScheduleReview(schedule)
                                    }
                                }
                            )
                        }

                        // Open Full Schedule Hub Pill (Major Update 05)
                        item(key = "pill_all_schedules") {
                            ForecastStylePill(
                                topLabel = "CLOCK",
                                valueLabel = if (activeSchedules.isEmpty()) "+ Schedule" else "All (${activeSchedules.size})",
                                icon = Icons.Default.AddAlarm,
                                isHighlighted = activeSchedules.isEmpty(),
                                testTag = "pill_open_schedules",
                                onClick = onOpenSchedules
                            )
                        }
                    }
                }

                // 4. 2x2 MODULAR BENTO GRID (12dp spacing, equal-weight matte dark cards)
                item(key = "bento_grid_row_1") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .height(IntrinsicSize.Max),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // CARD 1 — UP NEXT & APPROVALS
                        BentoUpNextCard(
                            nextSchedule = nextSchedule,
                            pendingApproval = nextApproval,
                            onApprove = { viewModel.approveAction(it) },
                            onDeny = { viewModel.rejectAction(it) },
                            onOpenSchedules = onOpenSchedules,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )

                        // CARD 2 — INTELLIGENCE & CHANNELS PULSE
                        BentoIntelligencePulseCard(
                            waActive = diagState.isNotificationAccessGranted && diagState.isListenerConnected && !isKillSwitchActive,
                            tgActive = (botState == BotConnectionState.CONNECTED || personalState == PersonalAuthState.AUTHORIZED) && !isKillSwitchActive,
                            gmailActive = gmailStatus == GmailAuthStatus.TOKEN_VALID,
                            smsActive = viewModel.smsReminderEngine.hasReadOnlySmsPermissions() && !isKillSwitchActive,
                            geminiReady = !isKillSwitchActive,
                            onClick = { onNavigateToTab(ThakkuTab.CHANNELS) },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                    }
                }

                item(key = "bento_grid_row_2") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .height(IntrinsicSize.Max),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // CARD 3 — TIME VAULT SUMMARY
                        BentoTimeVaultCard(
                            memoriesCount = memories.size,
                            activeRemindersCount = activeRemindersCount,
                            completedTasksCount = completedTasksCount,
                            totalTasksCount = tasks.size,
                            onClick = { onNavigateToTab(ThakkuTab.VAULT) },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )

                        // CARD 4 — QUICK CONTROLS (Max 3 Actions)
                        BentoQuickControlsCard(
                            isVoiceOrWakeActive = isVoiceActive || isWakeRunning,
                            ownerMode = ownerMode,
                            onToggleVoice = { viewModel.toggleVoiceInput() },
                            onCycleOwnerMode = {
                                val next = when (ownerMode) {
                                    OwnerMode.AUTO -> OwnerMode.AVAILABLE
                                    OwnerMode.AVAILABLE -> OwnerMode.AWAY
                                    OwnerMode.AWAY -> OwnerMode.AUTO
                                }
                                viewModel.ownerAvailabilityManager.setMode(next)
                            },
                            onOpenDiagnostics = { viewModel.openBackgroundDiagnostics() },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                    }
                }

                // Subtle latest Gemini response card when owner has interacted
                if (latestChronosMessage != null) {
                    item(key = "latest_reply_preview") {
                        BentoCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(ThakkuColors.MutedLavender)
                                )
                                Text(
                                    text = "LATEST RESPONSE",
                                    style = ChronosTextStyles.dotCardTitle.copy(color = ThakkuColors.MutedLavender)
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = latestChronosMessage.text.replace("**", "").trim(),
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = ThakkuColors.TitaniumSilver,
                                    lineHeight = 18.sp
                                ),
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // 5. PINNED BOTTOM COMMAND INPUT BAR (above 3-tab bottom bar)
            CommandBottomInputBar(
                commandText = commandText,
                onCommandTextChange = { commandText = it },
                isVoiceActive = isVoiceActive,
                isProcessing = isProcessing,
                thinkingStep = thinkingStep,
                onToggleVoice = { viewModel.toggleVoiceInput() },
                onSubmitCommand = {
                    if (commandText.isNotBlank()) {
                        viewModel.sendUserMessage(commandText)
                        commandText = ""
                    }
                }
            )
        }
    }
}

@Composable
private fun ForecastStylePill(
    topLabel: String,
    valueLabel: String,
    icon: ImageVector,
    isHighlighted: Boolean,
    testTag: String? = null,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .widthIn(min = 96.dp, max = 148.dp)
            .let { if (testTag != null) it.testTag(testTag) else it }
            .clip(RoundedCornerShape(20.dp))
            .background(if (isHighlighted) ThakkuColors.MutedLavenderTint else ThakkuColors.BentoSurface)
            .border(
                width = 1.dp,
                color = if (isHighlighted) ThakkuColors.MutedLavenderBorder else ThakkuColors.BentoBorder,
                shape = RoundedCornerShape(20.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Text(
            text = topLabel.uppercase(Locale.getDefault()),
            style = MaterialTheme.typography.titleSmall.copy(
                fontSize = 10.sp,
                letterSpacing = 1.sp,
                color = if (isHighlighted) ThakkuColors.MutedLavender else ThakkuColors.TitaniumMuted
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Icon(
            imageVector = icon,
            contentDescription = valueLabel,
            tint = if (isHighlighted) ThakkuColors.MutedLavender else ThakkuColors.TitaniumSilver,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = valueLabel,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            color = ThakkuColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun BentoUpNextCard(
    nextSchedule: ScheduleEntity?,
    pendingApproval: ApprovalEntity?,
    onApprove: (ApprovalEntity) -> Unit,
    onDeny: (ApprovalEntity) -> Unit,
    onOpenSchedules: () -> Unit,
    modifier: Modifier = Modifier
) {
    BentoCard(
        modifier = modifier.testTag("bento_card_up_next"),
        isHighlighted = pendingApproval != null,
        onClick = if (pendingApproval == null) onOpenSchedules else null,
        contentPadding = PaddingValues(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "UP NEXT",
                style = MaterialTheme.typography.titleSmall.copy(
                    color = if (pendingApproval != null) ThakkuColors.MutedLavender else ThakkuColors.TitaniumMuted
                )
            )
            Icon(
                imageVector = if (pendingApproval != null) Icons.Default.VerifiedUser else Icons.Default.Alarm,
                contentDescription = null,
                tint = if (pendingApproval != null) ThakkuColors.MutedLavender else ThakkuColors.TitaniumMuted,
                modifier = Modifier.size(15.dp)
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (pendingApproval != null) {
            Text(
                text = pendingApproval.actionTitle,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = ThakkuColors.TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 17.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = pendingApproval.consequence,
                fontSize = 11.sp,
                color = ThakkuColors.TitaniumMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 14.sp
            )
            Spacer(modifier = Modifier.weight(1f, fill = true))
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 38.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(ThakkuColors.MutedLavender)
                        .testTag("bento_inline_approve")
                        .clickable { onApprove(pendingApproval) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Approve",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = ThakkuColors.AmoledBlack,
                        maxLines = 1
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 38.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(ThakkuColors.SlateButton)
                        .testTag("bento_inline_deny")
                        .clickable { onDeny(pendingApproval) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Deny",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = ThakkuColors.TitaniumSilver,
                        maxLines = 1
                    )
                }
            }
        } else if (nextSchedule != null) {
            Text(
                text = ClockHandoffHelper.formatTime(nextSchedule.hour, nextSchedule.minute),
                style = MaterialTheme.typography.displaySmall.copy(
                    fontSize = 22.sp,
                    color = ThakkuColors.MutedLavender
                )
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = nextSchedule.title,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = ThakkuColors.TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.weight(1f, fill = true))
            Spacer(modifier = Modifier.height(8.dp))
            ChronosStatusPill(
                text = if (nextSchedule.destinationType == ScheduleManager.DEST_CLOCK_APP) "Clock Synced" else "CHRONOS Alarm",
                isHighlight = true
            )
        } else {
            Text(
                text = "Clear Queue",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = ThakkuColors.TextPrimary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "No pending approvals or upcoming alarms.",
                fontSize = 11.5.sp,
                color = ThakkuColors.TitaniumMuted,
                lineHeight = 16.sp
            )
            Spacer(modifier = Modifier.weight(1f, fill = true))
            Spacer(modifier = Modifier.height(8.dp))
            ChronosStatusPill(text = "Open Clock Hub")
        }
    }
}

@Composable
private fun BentoIntelligencePulseCard(
    waActive: Boolean,
    tgActive: Boolean,
    gmailActive: Boolean,
    smsActive: Boolean,
    geminiReady: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    BentoCard(
        modifier = modifier.testTag("bento_card_intelligence"),
        onClick = onClick,
        contentPadding = PaddingValues(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "INTELLIGENCE",
                style = MaterialTheme.typography.titleSmall.copy(color = ThakkuColors.TitaniumMuted)
            )
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(if (geminiReady) ThakkuColors.MutedLavender else ThakkuColors.CoralRed)
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            ChannelPulseRow("WhatsApp", waActive)
            ChannelPulseRow("Telegram", tgActive)
            ChannelPulseRow("Gmail", gmailActive)
            ChannelPulseRow("SMS Shield", smsActive)
        }

        Spacer(modifier = Modifier.weight(1f, fill = true))
        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = if (geminiReady) "Gemini Ready" else "Agent Paused",
            fontFamily = DotMatrixFontFamily,
            fontSize = 10.sp,
            letterSpacing = 1.sp,
            color = if (geminiReady) ThakkuColors.MutedLavender else ThakkuColors.CoralRed
        )
    }
}

@Composable
private fun ChannelPulseRow(label: String, isActive: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 11.5.sp,
            color = ThakkuColors.TitaniumSilver,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(50.dp))
                .background(if (isActive) ThakkuColors.MutedLavenderTint else ThakkuColors.BentoSurfaceElevated)
                .border(
                    width = 1.dp,
                    color = if (isActive) ThakkuColors.MutedLavenderBorder else ThakkuColors.BentoBorder,
                    shape = RoundedCornerShape(50.dp)
                )
                .padding(horizontal = 6.dp, vertical = 2.dp)
        ) {
            Text(
                text = if (isActive) "LIVE" else "IDLE",
                fontFamily = DotMatrixFontFamily,
                fontSize = 8.5.sp,
                letterSpacing = 0.8.sp,
                color = if (isActive) ThakkuColors.MutedLavender else ThakkuColors.TextMuted
            )
        }
    }
}

@Composable
private fun BentoTimeVaultCard(
    memoriesCount: Int,
    activeRemindersCount: Int,
    completedTasksCount: Int,
    totalTasksCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val progress = if (totalTasksCount > 0) {
        (completedTasksCount.toFloat() / totalTasksCount.toFloat()).coerceIn(0f, 1f)
    } else 0f

    BentoCard(
        modifier = modifier.testTag("bento_card_time_vault"),
        onClick = onClick,
        contentPadding = PaddingValues(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "TIME VAULT",
                style = MaterialTheme.typography.titleSmall.copy(color = ThakkuColors.TitaniumMuted)
            )
            Icon(
                imageVector = Icons.Default.Inventory2,
                contentDescription = null,
                tint = ThakkuColors.TitaniumMuted,
                modifier = Modifier.size(15.dp)
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            VaultMetricMini(value = "$memoriesCount", label = "Memories")
            VaultMetricMini(value = "$activeRemindersCount", label = "Reminders")
            VaultMetricMini(value = "$completedTasksCount", label = "Done")
        }

        Spacer(modifier = Modifier.weight(1f, fill = true))
        Spacer(modifier = Modifier.height(10.dp))

        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp)),
            color = ThakkuColors.MutedLavender,
            trackColor = ThakkuColors.BentoBorder
        )
        Spacer(modifier = Modifier.height(5.dp))
        Text(
            text = if (totalTasksCount > 0) "$completedTasksCount/$totalTasksCount tasks completed" else "Isolated owner vault",
            fontSize = 10.5.sp,
            color = ThakkuColors.TitaniumMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun VaultMetricMini(value: String, label: String) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(
            text = value,
            style = MaterialTheme.typography.displaySmall.copy(color = ThakkuColors.TextPrimary)
        )
        Text(
            text = label,
            fontSize = 10.sp,
            color = ThakkuColors.TitaniumMuted
        )
    }
}

@Composable
private fun BentoQuickControlsCard(
    isVoiceOrWakeActive: Boolean,
    ownerMode: OwnerMode,
    onToggleVoice: () -> Unit,
    onCycleOwnerMode: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    modifier: Modifier = Modifier
) {
    BentoCard(
        modifier = modifier.testTag("bento_card_quick_controls"),
        contentPadding = PaddingValues(14.dp)
    ) {
        Text(
            text = "CONTROLS",
            style = MaterialTheme.typography.titleSmall.copy(color = ThakkuColors.TitaniumMuted)
        )
        Spacer(modifier = Modifier.height(10.dp))

        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            QuickControlRowButton(
                label = if (isVoiceOrWakeActive) "Voice: Active" else "Voice / Wake",
                icon = if (isVoiceOrWakeActive) Icons.Default.Mic else Icons.Default.MicNone,
                isActive = isVoiceOrWakeActive,
                testTag = "quick_ctrl_voice",
                onClick = onToggleVoice
            )
            QuickControlRowButton(
                label = "Mode: ${ownerMode.name}",
                icon = Icons.Default.PersonOutline,
                isActive = ownerMode == OwnerMode.AWAY,
                testTag = "quick_ctrl_mode",
                onClick = onCycleOwnerMode
            )
            QuickControlRowButton(
                label = "Diagnostics",
                icon = Icons.Default.MonitorHeart,
                isActive = false,
                testTag = "quick_ctrl_diagnostics",
                onClick = onOpenDiagnostics
            )
        }
    }
}

@Composable
private fun QuickControlRowButton(
    label: String,
    icon: ImageVector,
    isActive: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (isActive) ThakkuColors.MutedLavenderTint else ThakkuColors.BentoSurfaceElevated)
            .border(
                1.dp,
                if (isActive) ThakkuColors.MutedLavenderBorder else ThakkuColors.BentoBorder,
                RoundedCornerShape(10.dp)
            )
            .testTag(testTag)
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (isActive) ThakkuColors.MutedLavender else ThakkuColors.TitaniumSilver,
            modifier = Modifier.size(15.dp)
        )
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = if (isActive) ThakkuColors.MutedLavender else ThakkuColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun CommandBottomInputBar(
    commandText: String,
    onCommandTextChange: (String) -> Unit,
    isVoiceActive: Boolean,
    isProcessing: Boolean,
    thinkingStep: String?,
    onToggleVoice: () -> Unit,
    onSubmitCommand: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(ThakkuColors.AmoledBlack)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        AnimatedVisibility(
            visible = isProcessing || thinkingStep != null,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(ThakkuColors.MutedLavenderTint)
                    .border(1.dp, ThakkuColors.MutedLavenderBorder, RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(12.dp),
                    color = ThakkuColors.MutedLavender,
                    strokeWidth = 1.6.dp
                )
                Text(
                    text = thinkingStep ?: "CHRONOS is analyzing your request...",
                    fontSize = 11.5.sp,
                    color = ThakkuColors.MutedLavender,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(ThakkuColors.BentoSurface)
                .border(1.dp, ThakkuColors.BentoBorder, RoundedCornerShape(28.dp))
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GlassIconButton(
                onClick = onToggleVoice,
                isActive = isVoiceActive,
                modifier = Modifier
                    .size(40.dp)
                    .testTag("temporal_mic_button")
            ) {
                Icon(
                    imageVector = if (isVoiceActive) Icons.Default.MicOff else Icons.Default.Mic,
                    contentDescription = "Voice Command",
                    tint = if (isVoiceActive) ThakkuColors.CoralRed else ThakkuColors.MutedLavender,
                    modifier = Modifier.size(18.dp)
                )
            }

            GlassTextField(
                value = commandText,
                onValueChange = onCommandTextChange,
                placeholder = "How can I help you manage your time?",
                modifier = Modifier
                    .weight(1f)
                    .testTag("temporal_command_input"),
                shape = RoundedCornerShape(20.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { onSubmitCommand() })
            )

            val canSubmit = commandText.isNotBlank() && !isProcessing
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(if (canSubmit) ThakkuColors.MutedLavender else ThakkuColors.BentoSurfaceElevated)
                    .border(
                        1.dp,
                        if (canSubmit) ThakkuColors.MutedLavender else ThakkuColors.BentoBorder,
                        CircleShape
                    )
                    .testTag("temporal_send_button")
                    .clickable(enabled = canSubmit, onClick = onSubmitCommand),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = "Send Command",
                    tint = if (canSubmit) ThakkuColors.AmoledBlack else ThakkuColors.TextMuted,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
