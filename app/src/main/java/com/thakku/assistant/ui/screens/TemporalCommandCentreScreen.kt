package com.thakku.assistant.ui.screens

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thakku.assistant.data.local.ScheduleEntity
import com.thakku.assistant.data.local.TaskEntity
import com.thakku.assistant.schedule.ClockHandoffHelper
import com.thakku.assistant.schedule.ScheduleManager
import com.thakku.assistant.ui.components.*
import com.thakku.assistant.ui.screens.schedule.*
import com.thakku.assistant.ui.theme.ThakkuColors
import com.thakku.assistant.viewmodel.ThakkuViewModel
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.*

/**
 * TEMPORAL COMMAND CENTRE
 * The central home screen of CHRONOS, centered around the animated Mechanical Cosmic Hourglass.
 */
@Composable
fun TemporalCommandCentreScreen(
    viewModel: ThakkuViewModel,
    onNavigateToTab: (ThakkuTab) -> Unit,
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
    val chatMessages by viewModel.chatMessages.collectAsState()
    val pendingApprovals by viewModel.pendingApprovals.collectAsState()

    var commandText by remember { mutableStateOf("") }

    // Live Clock State (updates every second for celestial precision)
    var currentTimeMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            currentTimeMillis = System.currentTimeMillis()
            delay(1000L)
        }
    }

    val timeFormat = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
    val dateFormat = remember { SimpleDateFormat("EEEE, MMMM d, yyyy", Locale.getDefault()) }

    // Dialog state holders from ViewModel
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
            onCancelHereAndOpenClock = { viewModel.confirmHonestCancel(schedule.id, openClock = true, activityContext = context) },
            onCancelHereOnly = { viewModel.confirmHonestCancel(schedule.id, openClock = false, activityContext = context) },
            onDismiss = { viewModel.dismissHonestCancelDialog() }
        )
    }

    AtmosphericBackground(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("temporal_command_centre"),
            contentPadding = PaddingValues(top = 6.dp, bottom = 90.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // A. Main Engine Stage (~55-60% of visible viewport)
            item(key = "engine_stage") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    ChronosEngine(
                        state = engineState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    )
                }
            }

            // C. Wide Frosted Command Console
            item(key = "command_console") {
                TemporalCommandConsole(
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

            // D. Temporal Dashboard Section Title
            item(key = "dashboard_title") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "TEMPORAL DASHBOARD",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.5.sp,
                            color = ThakkuColors.TextMuted,
                            fontSize = 11.sp
                        )
                    )
                    Text(
                        text = "Live Telemetry",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = ThakkuColors.SilverAccent,
                            fontSize = 10.sp
                        )
                    )
                }
            }

            // D.1 Current Time & Date Panel
            item(key = "panel_clock") {
                CelestialClockPanel(
                    timeString = timeFormat.format(Date(currentTimeMillis)),
                    dateString = dateFormat.format(Date(currentTimeMillis)),
                    timezoneId = TimeZone.getDefault().id
                )
            }

            // D.2 Upcoming Smart Schedules Panel
            item(key = "panel_schedules") {
                UpcomingSchedulesPanel(
                    schedules = schedules,
                    onViewAllSchedules = { onNavigateToTab(ThakkuTab.SCHEDULES) },
                    onScheduleClick = { schedule ->
                        if (schedule.status == ScheduleManager.STATUS_HANDED_OFF) {
                            viewModel.openPendingConfirmation(schedule)
                        } else {
                            viewModel.openScheduleReview(schedule)
                        }
                    }
                )
            }

            // D.3 Today's Tasks & Completion Progress
            item(key = "panel_tasks") {
                TasksProgressPanel(
                    tasks = tasks,
                    pendingApprovalsCount = pendingApprovals.size,
                    onViewTasks = { onNavigateToTab(ThakkuTab.TASKS) }
                )
            }

            // D.4 Upcoming Reminders Panel
            item(key = "panel_reminders") {
                RemindersTelemetryPanel(
                    reminders = reminders,
                    onManageWorkspace = { onNavigateToTab(ThakkuTab.WORKSPACE) }
                )
            }

            // D.5 Recent Assistant Activity Log
            item(key = "panel_activity") {
                RecentActivityLogPanel(
                    recentMessages = chatMessages.takeLast(4)
                )
            }

            // D.6 Core Service Status
            item(key = "panel_services") {
                CoreServiceStatusPanel(
                    isKillSwitchActive = isKillSwitchActive,
                    onOpenDiagnostics = { viewModel.openBackgroundDiagnostics() }
                )
            }
        }
    }
}

/**
 * Command Console Bar.
 */
@Composable
private fun TemporalCommandConsole(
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
            .padding(horizontal = 14.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Processing Step Indicator
        AnimatedVisibility(
            visible = isProcessing || thinkingStep != null,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0x22FFFFFF))
                    .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(12.dp),
                        color = Color.White,
                        strokeWidth = 1.5.dp
                    )
                    Text(
                        text = thinkingStep ?: "Chronos is analyzing temporal sequence...",
                        fontSize = 11.sp,
                        color = ThakkuColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Frosted Glass Console Input Dock
        GlassSurface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            backgroundColor = ThakkuColors.GlassSurfaceDark,
            borderColor = Color(0x3DFFFFFF)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Voice Microphone Trigger
                GlassIconButton(
                    onClick = onToggleVoice,
                    isActive = isVoiceActive,
                    modifier = Modifier
                        .size(38.dp)
                        .testTag("temporal_mic_button")
                ) {
                    Icon(
                        imageVector = if (isVoiceActive) Icons.Default.MicOff else Icons.Default.Mic,
                        contentDescription = "Microphone",
                        tint = if (isVoiceActive) ThakkuColors.CoralRed else Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }

                // Command Console Input
                GlassTextField(
                    value = commandText,
                    onValueChange = onCommandTextChange,
                    placeholder = "Enter temporal command or ask Chronos...",
                    modifier = Modifier
                        .weight(1f)
                        .testTag("temporal_command_input"),
                    shape = RoundedCornerShape(16.dp)
                )

                // Dispatch Command Button
                val canSubmit = commandText.isNotBlank() && !isProcessing
                GlassIconButton(
                    onClick = onSubmitCommand,
                    isActive = canSubmit,
                    modifier = Modifier
                        .size(38.dp)
                        .testTag("temporal_send_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.ArrowForward,
                        contentDescription = "Execute Command",
                        tint = if (canSubmit) Color.White else ThakkuColors.TextMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

/**
 * D.1 Celestial Clock Panel.
 */
@Composable
private fun CelestialClockPanel(
    timeString: String,
    dateString: String,
    timezoneId: String
) {
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp),
        shape = RoundedCornerShape(18.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = timeString,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                    color = ThakkuColors.TextPrimary
                )
                Text(
                    text = dateString,
                    fontSize = 11.5.sp,
                    color = ThakkuColors.TextMuted
                )
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0x22FFFFFF))
                    .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(10.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Default.Public, contentDescription = null, tint = ThakkuColors.FrostedWhite, modifier = Modifier.size(12.dp))
                    Text(timezoneId, fontSize = 10.sp, color = ThakkuColors.SilverAccent, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

/**
 * D.2 Upcoming Smart Schedules Panel.
 */
@Composable
private fun UpcomingSchedulesPanel(
    schedules: List<ScheduleEntity>,
    onViewAllSchedules: () -> Unit,
    onScheduleClick: (ScheduleEntity) -> Unit
) {
    val activeSchedules = schedules.filter { it.status != ScheduleManager.STATUS_CANCELLED }.take(3)

    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp),
        shape = RoundedCornerShape(18.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Default.Alarm, contentDescription = null, tint = ThakkuColors.FrostedWhite, modifier = Modifier.size(16.dp))
                    Text(
                        text = "Upcoming Schedules",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = ThakkuColors.TextPrimary
                    )
                }

                Text(
                    text = "View Hub (${schedules.size})",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = ThakkuColors.SilverAccent,
                    modifier = Modifier.clickable { onViewAllSchedules() }
                )
            }

            if (activeSchedules.isEmpty()) {
                Text(
                    text = "No schedules active. Tap 'Schedules' in bottom dock to set an alarm in Android Clock.",
                    fontSize = 11.5.sp,
                    color = ThakkuColors.TextMuted
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    activeSchedules.forEach { schedule ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0x18FFFFFF))
                                .border(1.dp, Color(0x26FFFFFF), RoundedCornerShape(12.dp))
                                .clickable { onScheduleClick(schedule) }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = schedule.title,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = ThakkuColors.TextPrimary
                                )
                                Text(
                                    text = "${ClockHandoffHelper.formatTime(schedule.hour, schedule.minute)} • ${ClockHandoffHelper.formatRepeatDays(schedule.repeatDays)}",
                                    fontSize = 10.5.sp,
                                    color = ThakkuColors.TextMuted
                                )
                            }

                            StatusBadge(status = schedule.status)
                        }
                    }
                }
            }
        }
    }
}

/**
 * D.3 Today's Tasks & Execution Progress.
 */
@Composable
private fun TasksProgressPanel(
    tasks: List<TaskEntity>,
    pendingApprovalsCount: Int,
    onViewTasks: () -> Unit
) {
    val completedCount = tasks.count { it.status == "completed" }
    val totalCount = tasks.size.coerceAtLeast(1)
    val progressPercent = (completedCount * 100) / totalCount

    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp),
        shape = RoundedCornerShape(18.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Default.Checklist, contentDescription = null, tint = ThakkuColors.FrostedWhite, modifier = Modifier.size(16.dp))
                    Text(
                        text = "Autonomous Tasks",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = ThakkuColors.TextPrimary
                    )
                }

                Text(
                    text = "Manage ($completedCount/$totalCount)",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = ThakkuColors.SilverAccent,
                    modifier = Modifier.clickable { onViewTasks() }
                )
            }

            // Progress Bar
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                LinearProgressIndicator(
                    progress = { completedCount.toFloat() / totalCount.toFloat() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = Color.White,
                    trackColor = Color(0x33FFFFFF),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("$progressPercent% Goals Completed", fontSize = 10.sp, color = ThakkuColors.TextMuted)
                    if (pendingApprovalsCount > 0) {
                        Text(
                            "$pendingApprovalsCount Approvals Waiting",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = ThakkuColors.CoralRed
                        )
                    }
                }
            }
        }
    }
}

/**
 * D.4 Upcoming Reminders Panel.
 */
@Composable
private fun RemindersTelemetryPanel(
    reminders: List<com.thakku.assistant.data.local.ReminderEntity>,
    onManageWorkspace: () -> Unit
) {
    val activeReminders = reminders.filter { it.status == "active" }.take(2)

    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp),
        shape = RoundedCornerShape(18.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Default.NotificationsNone, contentDescription = null, tint = ThakkuColors.FrostedWhite, modifier = Modifier.size(16.dp))
                    Text(
                        text = "Active Reminders",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = ThakkuColors.TextPrimary
                    )
                }

                Text(
                    text = "Workspace",
                    fontSize = 11.sp,
                    color = ThakkuColors.SilverAccent,
                    modifier = Modifier.clickable { onManageWorkspace() }
                )
            }

            if (activeReminders.isEmpty()) {
                Text(
                    text = "No active reminders scheduled.",
                    fontSize = 11.sp,
                    color = ThakkuColors.TextMuted
                )
            } else {
                activeReminders.forEach { r ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "• ${r.description}",
                            fontSize = 11.5.sp,
                            color = ThakkuColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "For ${r.requestingContact}",
                            fontSize = 10.sp,
                            color = ThakkuColors.TextMuted
                        )
                    }
                }
            }
        }
    }
}

/**
 * D.5 Recent Assistant Activity Log.
 */
@Composable
private fun RecentActivityLogPanel(
    recentMessages: List<com.thakku.assistant.data.local.ChatMessageEntity>
) {
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp),
        shape = RoundedCornerShape(18.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Default.History, contentDescription = null, tint = ThakkuColors.FrostedWhite, modifier = Modifier.size(16.dp))
                Text(
                    text = "Chronos Activity Stream",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = ThakkuColors.TextPrimary
                )
            }

            if (recentMessages.isEmpty()) {
                Text(
                    text = "Awaiting command executions.",
                    fontSize = 11.sp,
                    color = ThakkuColors.TextMuted
                )
            } else {
                recentMessages.forEach { msg ->
                    val isChronos = msg.sender == "thakku" || msg.sender == "chronos"
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = if (isChronos) "CHRONOS:" else "USER:",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isChronos) ThakkuColors.FrostedWhite else ThakkuColors.TextMuted
                        )
                        Text(
                            text = msg.text.replace("**", "").replace("\n", " "),
                            fontSize = 11.sp,
                            color = ThakkuColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

/**
 * D.6 Core Service Status.
 */
@Composable
private fun CoreServiceStatusPanel(
    isKillSwitchActive: Boolean,
    onOpenDiagnostics: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val diagState by com.thakku.assistant.background.BackgroundDiagnosticTracker.getInstance(context).state.collectAsState()
    val isWakeRunning by com.thakku.assistant.wake.ChronosWakeForegroundService.isRunning.collectAsState()

    val waStatus = when {
        isKillSwitchActive -> "OFFLINE"
        !diagState.isNotificationAccessGranted -> "NO_ACCESS"
        diagState.isListenerConnected -> "LISTENING"
        else -> "REBIND"
    }
    val tgStatus = when {
        isKillSwitchActive -> "OFFLINE"
        diagState.botUpdateMode == "LONG_POLLING" || diagState.botUpdateMode == "WORKMANAGER_CATCHUP" -> "POLLING"
        diagState.botUpdateMode == "WEBHOOK_ACTIVE" -> "WEBHOOK"
        diagState.tdlibAuthState == "READY" || diagState.tdlibAuthState == "AUTHORIZED" -> "TDLIB"
        else -> "STANDBY"
    }
    val wakeStatus = when {
        isKillSwitchActive -> "OFFLINE"
        isWakeRunning -> "LISTENING"
        else -> "MANUAL"
    }

    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp)
            .clickable { onOpenDiagnostics() },
        shape = RoundedCornerShape(18.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "System Telemetry & Engine Services",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = ThakkuColors.TextPrimary
                )
                Text(
                    text = "Inspect →",
                    fontSize = 10.5.sp,
                    color = ThakkuColors.SilverAccent
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                ServicePill("WhatsApp", waStatus)
                ServicePill("Telegram", tgStatus)
                ServicePill("Wake Engine", wakeStatus)
                ServicePill("ClockSync", "ACTIVE")
            }
        }
    }
}

@Composable
private fun ServicePill(name: String, status: String) {
    val isAlert = status == "OFFLINE" || status == "NO_ACCESS" || status == "WEBHOOK"
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0x18FFFFFF))
            .border(1.dp, Color(0x26FFFFFF), RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp, vertical = 5.dp)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(name, fontSize = 8.5.sp, color = ThakkuColors.TextMuted)
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = status,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Bold,
                color = if (isAlert) ThakkuColors.CoralRed else ThakkuColors.FrostedWhite
            )
        }
    }
}
