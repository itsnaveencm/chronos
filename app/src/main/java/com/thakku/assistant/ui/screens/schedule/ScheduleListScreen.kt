package com.thakku.assistant.ui.screens.schedule

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import com.thakku.assistant.schedule.ClockHandoffHelper
import com.thakku.assistant.schedule.ScheduleManager
import com.thakku.assistant.ui.components.GlassButton
import com.thakku.assistant.ui.components.GlassCard
import com.thakku.assistant.ui.theme.ThakkuColors
import com.thakku.assistant.viewmodel.ThakkuViewModel

@Composable
fun ScheduleListScreen(
    viewModel: ThakkuViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val schedules by viewModel.schedules.collectAsState()

    var showCreateDialog by remember { mutableStateOf(false) }

    // Dialog state holders from ViewModel
    val activeReviewSchedule by viewModel.activeReviewSchedule.collectAsState()
    val pendingConfirmationSchedule by viewModel.pendingConfirmationSchedule.collectAsState()
    val fallbackSchedule by viewModel.fallbackSchedule.collectAsState()
    val honestCancelSchedule by viewModel.honestCancelSchedule.collectAsState()

    // Dialog: Review before Clock Handoff
    activeReviewSchedule?.let { schedule ->
        ScheduleReviewDialog(
            schedule = schedule,
            onConfirmHandoff = {
                viewModel.launchClockHandoff(schedule, context)
            },
            onDismiss = {
                viewModel.dismissScheduleReview()
            }
        )
    }

    // Dialog: Return from Clock Confirmation
    pendingConfirmationSchedule?.let { schedule ->
        ClockConfirmationDialog(
            schedule = schedule,
            onConfirmedSaved = {
                viewModel.confirmClockAlarmSaved(schedule.id)
            },
            onRetryHandoff = {
                viewModel.retryClockHandoff(schedule.id, context)
            },
            onKeepInApp = {
                viewModel.chooseChronosInternalAlarm(schedule.id)
            },
            onDismiss = {
                viewModel.dismissPendingConfirmation()
            }
        )
    }

    // Dialog: Fallback for Date Specific / Missing Clock
    fallbackSchedule?.let { schedule ->
        ScheduleDateFallbackDialog(
            schedule = schedule,
            onChooseChronosAlarm = {
                viewModel.chooseChronosInternalAlarm(schedule.id)
            },
            onChooseCalendarEvent = {
                viewModel.chooseCalendarEvent(schedule.id, context)
            },
            onCancel = {
                viewModel.dismissFallbackDialog()
            }
        )
    }

    // Dialog: Honest Cancellation
    honestCancelSchedule?.let { schedule ->
        HonestCancellationDialog(
            schedule = schedule,
            onCancelHereAndOpenClock = {
                viewModel.confirmHonestCancel(schedule.id, openClock = true, activityContext = context)
            },
            onCancelHereOnly = {
                viewModel.confirmHonestCancel(schedule.id, openClock = false, activityContext = context)
            },
            onDismiss = {
                viewModel.dismissHonestCancelDialog()
            }
        )
    }

    // Create Modal
    if (showCreateDialog) {
        CreateScheduleDialog(
            onDismiss = { showCreateDialog = false },
            onCreate = { title, description, hour, minute, isRecurring, repeatDays, targetDate ->
                viewModel.createSchedule(title, description, hour, minute, isRecurring, repeatDays, targetDate)
            }
        )
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 6.dp)
        ) {
            // Header with App Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "SMART SCHEDULES",
                        style = MaterialTheme.typography.headlineMedium.copy(
                            color = ThakkuColors.TextPrimary
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Integrated with system Android Clock app",
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = ThakkuColors.TextMuted,
                            fontSize = 11.5.sp
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    // Quick launch Clock App
                    Box(
                        modifier = Modifier
                            .heightIn(min = 40.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0x22FFFFFF))
                            .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(14.dp))
                            .clickable {
                                ClockHandoffHelper.launchShowAlarms(context)
                            }
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                            .testTag("btn_open_clock_app"),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Default.AccessTime, contentDescription = null, tint = ThakkuColors.FrostedWhite, modifier = Modifier.size(15.dp))
                            Text(
                                text = "Clock App",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = ThakkuColors.TextPrimary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    // New Schedule trigger
                    Box(
                        modifier = Modifier
                            .heightIn(min = 40.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White)
                            .clickable { showCreateDialog = true }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .testTag("btn_new_schedule"),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
                            Text(
                                text = "New",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.Black,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Quick Timer Strip
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0x1817191D))
                    .border(1.dp, Color(0x26FFFFFF), RoundedCornerShape(16.dp))
                    .padding(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.HourglassBottom, contentDescription = null, tint = ThakkuColors.FrostedWhite, modifier = Modifier.size(18.dp))
                        Column {
                            Text(
                                text = "QUICK FOCUS TIMER",
                                style = MaterialTheme.typography.titleSmall.copy(
                                    color = ThakkuColors.TextPrimary
                                )
                            )
                            Text("Launches countdown timer in Clock", fontSize = 10.5.sp, color = ThakkuColors.TextMuted)
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(15 to "15m", 25 to "25m", 45 to "45m").forEach { (mins, label) ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0x26FFFFFF))
                                    .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(10.dp))
                                    .clickable {
                                        ClockHandoffHelper.launchTimerHandoff(context, "Focus Sprint ($label)", mins * 60)
                                    }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                                    .testTag("timer_$label")
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontSize = 11.sp,
                                        color = ThakkuColors.TextPrimary
                                    )
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Schedule List
            if (schedules.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = 40.dp),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(Color(0x1AFFFFFF))
                                .border(1.dp, Color(0x33FFFFFF), CircleShape)
                        ) {
                            Icon(Icons.Default.Alarm, contentDescription = null, tint = ThakkuColors.FrostedWhite, modifier = Modifier.size(28.dp))
                        }
                        Text(
                            text = "No Schedules Configured",
                            fontWeight = FontWeight.Bold,
                            color = ThakkuColors.TextPrimary,
                            fontSize = 15.sp
                        )
                        Text(
                            text = "Create a schedule to validate and pass alarms to your Android Clock application.",
                            color = ThakkuColors.TextMuted,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 30.dp)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        GlassButton(
                            onClick = { showCreateDialog = true },
                            isPrimary = true,
                            modifier = Modifier.testTag("btn_empty_create_schedule")
                        ) {
                            Text("+ Create First Schedule", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 90.dp)
                ) {
                    items(schedules, key = { it.id }) { schedule ->
                        ScheduleCard(
                            schedule = schedule,
                            onReview = { viewModel.openScheduleReview(schedule) },
                            onConfirmSaved = { viewModel.confirmClockAlarmSaved(schedule.id) },
                            onRetry = { viewModel.retryClockHandoff(schedule.id, context) },
                            onCancel = { viewModel.requestCancelSchedule(schedule) },
                            onDelete = { viewModel.deleteSchedule(schedule.id) },
                            onOpenClock = { ClockHandoffHelper.launchShowAlarms(context) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ScheduleCard(
    schedule: ScheduleEntity,
    onReview: () -> Unit,
    onConfirmSaved: () -> Unit,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
    onOpenClock: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isConfirmed = schedule.status == ScheduleManager.STATUS_USER_CONFIRMED
    val isHandedOff = schedule.status == ScheduleManager.STATUS_HANDED_OFF
    val isCancelled = schedule.status == ScheduleManager.STATUS_CANCELLED
    val isFallback = schedule.status == ScheduleManager.STATUS_FALLBACK_REQUIRED

    GlassCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("schedule_card_${schedule.id}"),
        shape = RoundedCornerShape(18.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Top Row: Time, Recurrence & Status Badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = ClockHandoffHelper.formatTime(schedule.hour, schedule.minute),
                        style = MaterialTheme.typography.displaySmall.copy(
                            color = if (isCancelled) ThakkuColors.TextMuted else ThakkuColors.TextPrimary
                        )
                    )

                    // Destination Pill
                    val destLabel = when (schedule.destinationType) {
                        ScheduleManager.DEST_CLOCK_APP -> "Clock App"
                        ScheduleManager.DEST_CHRONOS_ALARM -> "In-App Alarm"
                        ScheduleManager.DEST_CALENDAR_EVENT -> "Calendar"
                        else -> "Clock"
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0x1FFFFFFF))
                            .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(8.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(destLabel, fontSize = 9.5.sp, color = ThakkuColors.SilverAccent, fontWeight = FontWeight.Medium)
                    }
                }

                // Status Pill
                StatusBadge(status = schedule.status)
            }

            // Title & Description
            Column {
                Text(
                    text = schedule.title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isCancelled) ThakkuColors.TextMuted else ThakkuColors.TextPrimary
                )
                if (schedule.description.isNotBlank()) {
                    Text(
                        text = schedule.description,
                        fontSize = 11.5.sp,
                        color = ThakkuColors.TextMuted,
                        maxLines = 2
                    )
                }
            }

            // Recurrence info
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = if (schedule.isRecurring) Icons.Default.Repeat else Icons.Default.Today,
                    contentDescription = null,
                    tint = ThakkuColors.TextMuted,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = ClockHandoffHelper.formatRepeatDays(schedule.repeatDays),
                    fontSize = 11.sp,
                    color = ThakkuColors.TextMuted
                )
            }

            // Divider
            HorizontalDivider(
                modifier = Modifier.padding(vertical = 2.dp),
                color = Color(0x1AFFFFFF),
                thickness = 0.8.dp
            )

            // Action Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Secondary actions: Delete or Cancel
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (!isCancelled) {
                        TextButton(
                            onClick = onCancel,
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text("Cancel", fontSize = 11.sp, color = ThakkuColors.TextMuted)
                        }
                    }
                    TextButton(
                        onClick = onDelete,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text("Delete", fontSize = 11.sp, color = ThakkuColors.CoralRed.copy(alpha = 0.8f))
                    }
                }

                // Primary actionable button based on state
                when {
                    isHandedOff -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0x22FFFFFF))
                                    .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(10.dp))
                                    .clickable { onRetry() }
                                    .padding(horizontal = 8.dp, vertical = 5.dp)
                            ) {
                                Text("Re-open", fontSize = 10.5.sp, color = ThakkuColors.TextMuted)
                            }

                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color.White)
                                    .clickable { onConfirmSaved() }
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(Icons.Default.Check, contentDescription = null, tint = Color.Black, modifier = Modifier.size(12.dp))
                                    Text("Confirm Saved", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                                }
                            }
                        }
                    }
                    schedule.status == ScheduleManager.STATUS_REVIEW_PENDING ||
                    schedule.status == ScheduleManager.STATUS_HANDOFF_PENDING -> {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.White)
                                .clickable { onReview() }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Default.OpenInNew, contentDescription = null, tint = Color.Black, modifier = Modifier.size(12.dp))
                                Text("Review & Handoff", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                            }
                        }
                    }
                    isConfirmed && schedule.destinationType == ScheduleManager.DEST_CLOCK_APP -> {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0x1AFFFFFF))
                                .border(1.dp, Color(0x26FFFFFF), RoundedCornerShape(10.dp))
                                .clickable { onOpenClock() }
                                .padding(horizontal = 8.dp, vertical = 5.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Default.Alarm, contentDescription = null, tint = ThakkuColors.FrostedWhite, modifier = Modifier.size(12.dp))
                                Text("View in Clock", fontSize = 10.5.sp, color = ThakkuColors.TextPrimary)
                            }
                        }
                    }
                    else -> {}
                }
            }
        }
    }
}

@Composable
fun StatusBadge(status: String) {
    val (label, bgColor, textColor, borderColor) = when (status) {
        ScheduleManager.STATUS_USER_CONFIRMED -> Quad(
            "Saved in Clock",
            Color(0x33FFFFFF),
            Color.White,
            Color(0x66FFFFFF)
        )
        ScheduleManager.STATUS_HANDED_OFF -> Quad(
            "Handoff Sent",
            Color(0x26FFFFFF),
            ThakkuColors.FrostedWhite,
            Color(0x4DFFFFFF)
        )
        ScheduleManager.STATUS_REVIEW_PENDING -> Quad(
            "Review Pending",
            Color(0x1F292C31),
            ThakkuColors.SilverAccent,
            Color(0x33FFFFFF)
        )
        ScheduleManager.STATUS_HANDOFF_PENDING -> Quad(
            "Pending Save",
            Color(0x1F292C31),
            ThakkuColors.TextSecondary,
            Color(0x26FFFFFF)
        )
        ScheduleManager.STATUS_FALLBACK_REQUIRED -> Quad(
            "Action Needed",
            Color(0x33FFFFFF),
            Color.White,
            Color(0x59FFFFFF)
        )
        ScheduleManager.STATUS_CANCELLED -> Quad(
            "Cancelled",
            Color(0x14FFFFFF),
            ThakkuColors.TextMuted,
            Color(0x1FFFFFFF)
        )
        ScheduleManager.STATUS_COMPLETED -> Quad(
            "Completed",
            Color(0x22FFFFFF),
            ThakkuColors.FrostedWhite,
            Color(0x40FFFFFF)
        )
        else -> Quad(
            status,
            Color(0x14FFFFFF),
            ThakkuColors.TextMuted,
            Color(0x1FFFFFFF)
        )
    }

    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bgColor)
            .border(1.dp, borderColor, RoundedCornerShape(8.dp))
            .padding(horizontal = 7.dp, vertical = 2.5.dp)
    ) {
        Text(
            text = label,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold,
            color = textColor
        )
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
