package com.thakku.assistant.ui.screens.schedule

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thakku.assistant.data.local.ScheduleEntity
import com.thakku.assistant.schedule.ClockHandoffHelper
import com.thakku.assistant.ui.components.GlassButton
import com.thakku.assistant.ui.components.GlassTextField
import com.thakku.assistant.ui.theme.ThakkuColors
import java.util.Calendar

/**
 * Pre-Handoff Review Dialog.
 * Discloses exactly what will be passed to the Android Clock application.
 */
@Composable
fun ScheduleReviewDialog(
    schedule: ScheduleEntity,
    onConfirmHandoff: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ThakkuColors.GlassSurfaceDark,
        titleContentColor = ThakkuColors.TextPrimary,
        textContentColor = ThakkuColors.TextSecondary,
        modifier = Modifier
            .border(1.dp, ThakkuColors.SpecularGlassBorderBrush, RoundedCornerShape(24.dp))
            .testTag("dialog_schedule_review"),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Alarm,
                    contentDescription = null,
                    tint = ThakkuColors.FrostedWhite,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = "REVIEW CLOCK HANDOFF",
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontSize = 16.sp,
                        color = ThakkuColors.TextPrimary
                    )
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Chronos will pre-fill your Android Clock app with the following configuration:",
                    fontSize = 12.5.sp,
                    color = ThakkuColors.TextSecondary
                )

                // Summary Card
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0x22FFFFFF))
                        .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(16.dp))
                        .padding(14.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Time",
                                fontSize = 12.sp,
                                color = ThakkuColors.TextMuted
                            )
                            Text(
                                text = ClockHandoffHelper.formatTime(schedule.hour, schedule.minute),
                                style = MaterialTheme.typography.displaySmall.copy(
                                    fontSize = 18.sp,
                                    color = ThakkuColors.MutedLavender
                                )
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Alarm Label",
                                fontSize = 12.sp,
                                color = ThakkuColors.TextMuted
                            )
                            Text(
                                text = schedule.title.ifBlank { "Chronos Alarm" },
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = ThakkuColors.TextPrimary
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Repeat Days",
                                fontSize = 12.sp,
                                color = ThakkuColors.TextMuted
                            )
                            Text(
                                text = ClockHandoffHelper.formatRepeatDays(schedule.repeatDays),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = ThakkuColors.SilverAccent
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Target App",
                                fontSize = 12.sp,
                                color = ThakkuColors.TextMuted
                            )
                            Text(
                                text = "Android Clock",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = ThakkuColors.TextPrimary
                            )
                        }
                    }
                }

                // Important Disclosure
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0x14FFFFFF))
                        .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(12.dp))
                        .padding(10.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = null,
                            tint = ThakkuColors.FrostedWhite,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Please tap 'Save' inside the Android Clock application to confirm and store the alarm on your device.",
                            fontSize = 11.5.sp,
                            color = ThakkuColors.TextSecondary,
                            lineHeight = 15.sp
                        )
                    }
                }
            }
        },
        confirmButton = {
            GlassButton(
                onClick = onConfirmHandoff,
                isPrimary = true,
                modifier = Modifier.testTag("btn_confirm_open_clock")
            ) {
                Icon(
                    imageVector = Icons.Default.OpenInNew,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Open Clock App", color = ThakkuColors.TextPrimary, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            GlassButton(
                onClick = onDismiss,
                isPrimary = false,
                modifier = Modifier.testTag("btn_dismiss_review")
            ) {
                Text("Cancel", color = ThakkuColors.TextMuted)
            }
        }
    )
}

/**
 * Post-Handoff Confirmation Dialog.
 * Asks the user if the alarm was successfully saved upon returning from the Clock app.
 */
@Composable
fun ClockConfirmationDialog(
    schedule: ScheduleEntity,
    onConfirmedSaved: () -> Unit,
    onRetryHandoff: () -> Unit,
    onKeepInApp: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ThakkuColors.GlassSurfaceDark,
        titleContentColor = ThakkuColors.TextPrimary,
        textContentColor = ThakkuColors.TextSecondary,
        modifier = Modifier
            .border(1.dp, ThakkuColors.SpecularGlassBorderBrush, RoundedCornerShape(24.dp))
            .testTag("dialog_clock_confirmation"),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.CheckCircleOutline,
                    contentDescription = null,
                    tint = ThakkuColors.FrostedWhite,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = "Did you save this alarm in Clock?",
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Handoff completed for \"${schedule.title}\" (${ClockHandoffHelper.formatTime(schedule.hour, schedule.minute)}). Confirming helps Chronos keep your schedule status accurate.",
                    fontSize = 12.5.sp,
                    color = ThakkuColors.TextSecondary
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    // Option 1: Saved in Clock
                    GlassButton(
                        onClick = onConfirmedSaved,
                        isPrimary = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("btn_confirm_saved_in_clock")
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Yes, Saved in Clock", fontWeight = FontWeight.Bold)
                    }

                    // Option 2: Not Saved / Retry
                    GlassButton(
                        onClick = onRetryHandoff,
                        isPrimary = false,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("btn_retry_clock_handoff")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("No, Re-open Clock")
                    }

                    // Option 3: Keep as in-app only
                    GlassButton(
                        onClick = onKeepInApp,
                        isPrimary = false,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("btn_keep_in_app")
                    ) {
                        Icon(Icons.Default.AccessTime, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Keep as Chronos In-App Alarm")
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("btn_dismiss_confirmation")
            ) {
                Text("Decide Later", color = ThakkuColors.TextMuted, fontSize = 12.sp)
            }
        }
    )
}

/**
 * Fallback Dialog for Specific Calendar Dates or Missing Clock App.
 */
@Composable
fun ScheduleDateFallbackDialog(
    schedule: ScheduleEntity,
    onChooseChronosAlarm: () -> Unit,
    onChooseCalendarEvent: () -> Unit,
    onCancel: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onCancel,
        containerColor = ThakkuColors.GlassSurfaceDark,
        titleContentColor = ThakkuColors.TextPrimary,
        textContentColor = ThakkuColors.TextSecondary,
        modifier = Modifier
            .border(1.dp, ThakkuColors.SpecularGlassBorderBrush, RoundedCornerShape(24.dp))
            .testTag("dialog_date_fallback"),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Event,
                    contentDescription = null,
                    tint = ThakkuColors.FrostedWhite,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = "Date-Specific Scheduling",
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "The Android Clock app supports recurring weekday alarms or the next 24-hour cycle, but does not accept arbitrary future calendar dates. Choose how Chronos should handle this schedule:",
                    fontSize = 12.sp,
                    color = ThakkuColors.TextSecondary,
                    lineHeight = 16.sp
                )

                // Option A: Chronos Alarm
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0x22FFFFFF))
                        .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(14.dp))
                        .clickable { onChooseChronosAlarm() }
                        .padding(12.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.NotificationsActive,
                            contentDescription = null,
                            tint = ThakkuColors.FrostedWhite,
                            modifier = Modifier.size(22.dp)
                        )
                        Column {
                            Text(
                                text = "Option A: Chronos Internal Alarm",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = ThakkuColors.TextPrimary
                            )
                            Text(
                                text = "Uses Chronos exact wake engine with independent battery-saving wakeups.",
                                fontSize = 11.sp,
                                color = ThakkuColors.TextMuted
                            )
                        }
                    }
                }

                // Option B: Calendar Event
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0x22FFFFFF))
                        .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(14.dp))
                        .clickable { onChooseCalendarEvent() }
                        .padding(12.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.CalendarMonth,
                            contentDescription = null,
                            tint = ThakkuColors.SilverAccent,
                            modifier = Modifier.size(22.dp)
                        )
                        Column {
                            Text(
                                text = "Option B: Android Calendar Event",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = ThakkuColors.TextPrimary
                            )
                            Text(
                                text = "Adds event to Google Calendar with exact notification alert.",
                                fontSize = 11.sp,
                                color = ThakkuColors.TextMuted
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            GlassButton(
                onClick = onCancel,
                isPrimary = false,
                modifier = Modifier.testTag("btn_cancel_fallback")
            ) {
                Text("Cancel", color = ThakkuColors.TextMuted)
            }
        }
    )
}

/**
 * Honest Cancellation Notice Dialog.
 * Clarifies that Android does not allow 3rd party apps to delete alarms in Clock.
 */
@Composable
fun HonestCancellationDialog(
    schedule: ScheduleEntity,
    onCancelHereAndOpenClock: () -> Unit,
    onCancelHereOnly: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ThakkuColors.GlassSurfaceDark,
        titleContentColor = ThakkuColors.TextPrimary,
        textContentColor = ThakkuColors.TextSecondary,
        modifier = Modifier
            .border(1.dp, ThakkuColors.SpecularGlassBorderBrush, RoundedCornerShape(24.dp))
            .testTag("dialog_honest_cancellation"),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.WarningAmber,
                    contentDescription = null,
                    tint = ThakkuColors.FrostedWhite,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = "Cancel Schedule Notice",
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Chronos will mark \"${schedule.title}\" as cancelled in your Chronos list.",
                    fontSize = 12.5.sp,
                    color = ThakkuColors.TextPrimary
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0x1AFFFFFF))
                        .border(1.dp, Color(0x26FFFFFF), RoundedCornerShape(12.dp))
                        .padding(10.dp)
                ) {
                    Text(
                        text = "Android security policies do not permit third-party applications to delete or disable alarms saved inside the system Clock app. To silence or remove this alarm completely, please disable it in Clock.",
                        fontSize = 11.5.sp,
                        color = ThakkuColors.TextSecondary,
                        lineHeight = 15.sp
                    )
                }
            }
        },
        confirmButton = {
            GlassButton(
                onClick = onCancelHereAndOpenClock,
                isPrimary = true,
                modifier = Modifier.testTag("btn_cancel_and_open_clock")
            ) {
                Icon(Icons.Default.Alarm, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Open Clock App", color = ThakkuColors.TextPrimary, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            GlassButton(
                onClick = onCancelHereOnly,
                isPrimary = false,
                modifier = Modifier.testTag("btn_cancel_here_only")
            ) {
                Text("Cancel in Chronos Only", color = ThakkuColors.TextMuted)
            }
        }
    )
}

/**
 * Create Schedule Modal with time picker and day selectors.
 */
@Composable
fun CreateScheduleDialog(
    onDismiss: () -> Unit,
    onCreate: (title: String, description: String, hour: Int, minute: Int, isRecurring: Boolean, repeatDays: String, targetDateEpochMs: Long?) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var hour by remember { mutableIntStateOf(7) }
    var minute by remember { mutableIntStateOf(0) }
    var isRecurring by remember { mutableStateOf(false) }

    // Selected days: Calendar.SUNDAY(1)..Calendar.SATURDAY(7)
    val selectedDays = remember { mutableStateListOf<Int>() }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ThakkuColors.GlassSurfaceDark,
        titleContentColor = ThakkuColors.TextPrimary,
        textContentColor = ThakkuColors.TextSecondary,
        modifier = Modifier
            .border(1.dp, ThakkuColors.SpecularGlassBorderBrush, RoundedCornerShape(24.dp))
            .testTag("dialog_create_schedule"),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.Schedule, contentDescription = null, tint = ThakkuColors.FrostedWhite)
                Text("Create Smart Schedule", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            }
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                GlassTextField(
                    value = title,
                    onValueChange = { title = it },
                    placeholder = "Schedule Title (e.g. Deep Work Focus)",
                    modifier = Modifier.testTag("input_schedule_title")
                )

                GlassTextField(
                    value = description,
                    onValueChange = { description = it },
                    placeholder = "Notes or Purpose (Optional)",
                    modifier = Modifier.testTag("input_schedule_description")
                )

                // Time adjustment controls
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0x22FFFFFF))
                        .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(16.dp))
                        .padding(12.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = ClockHandoffHelper.formatTime(hour, minute),
                            style = MaterialTheme.typography.displayMedium.copy(
                                fontSize = 26.sp,
                                color = ThakkuColors.TextPrimary
                            )
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Quick adjust buttons
                            listOf(-60 to "-1h", -15 to "-15m", 15 to "+15m", 60 to "+1h").forEach { (delta, label) ->
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color(0x26FFFFFF))
                                        .clickable {
                                            var totalMins = hour * 60 + minute + delta
                                            if (totalMins < 0) totalMins += 24 * 60
                                            totalMins %= (24 * 60)
                                            hour = totalMins / 60
                                            minute = totalMins % 60
                                        }
                                        .padding(horizontal = 8.dp, vertical = 5.dp)
                                ) {
                                    Text(label, fontSize = 11.sp, color = ThakkuColors.TextPrimary, fontWeight = FontWeight.Medium)
                                }
                            }
                        }
                    }
                }

                // Recurrence toggle
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0x18FFFFFF))
                        .clickable { isRecurring = !isRecurring }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Repeat Schedule", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = ThakkuColors.TextPrimary)
                        Text("Recur on selected days of the week", fontSize = 11.sp, color = ThakkuColors.TextMuted)
                    }
                    Switch(
                        checked = isRecurring,
                        onCheckedChange = { isRecurring = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = Color(0x66FFFFFF),
                            uncheckedThumbColor = ThakkuColors.TextMuted,
                            uncheckedTrackColor = Color(0x22FFFFFF)
                        )
                    )
                }

                // Repeating day chips (Mon - Sun)
                if (isRecurring) {
                    val daysList = listOf(
                        Calendar.MONDAY to "M",
                        Calendar.TUESDAY to "T",
                        Calendar.WEDNESDAY to "W",
                        Calendar.THURSDAY to "T",
                        Calendar.FRIDAY to "F",
                        Calendar.SATURDAY to "S",
                        Calendar.SUNDAY to "S"
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        daysList.forEach { (calDay, shortName) ->
                            val isDaySelected = selectedDays.contains(calDay)
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(if (isDaySelected) Color(0x66FFFFFF) else Color(0x1AFFFFFF))
                                    .border(1.dp, if (isDaySelected) Color.White else Color(0x26FFFFFF), CircleShape)
                                    .clickable {
                                        if (isDaySelected) selectedDays.remove(calDay) else selectedDays.add(calDay)
                                    }
                            ) {
                                Text(
                                    text = shortName,
                                    fontSize = 11.sp,
                                    fontWeight = if (isDaySelected) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isDaySelected) Color.White else ThakkuColors.TextMuted
                                )
                            }
                        }
                    }

                    // Preset buttons (Weekdays, Daily)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0x22FFFFFF))
                                .clickable {
                                    selectedDays.clear()
                                    selectedDays.addAll(listOf(Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY, Calendar.THURSDAY, Calendar.FRIDAY))
                                }
                                .padding(vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Weekdays (M-F)", fontSize = 11.sp, color = ThakkuColors.TextPrimary)
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0x22FFFFFF))
                                .clickable {
                                    selectedDays.clear()
                                    selectedDays.addAll(listOf(Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY, Calendar.THURSDAY, Calendar.FRIDAY, Calendar.SATURDAY, Calendar.SUNDAY))
                                }
                                .padding(vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Every Day", fontSize = 11.sp, color = ThakkuColors.TextPrimary)
                        }
                    }
                }
            }
        },
        confirmButton = {
            GlassButton(
                onClick = {
                    if (title.isNotBlank()) {
                        val repeatDaysStr = if (isRecurring) selectedDays.joinToString(",") else ""
                        onCreate(title, description, hour, minute, isRecurring, repeatDaysStr, null)
                        onDismiss()
                    }
                },
                isPrimary = true,
                modifier = Modifier.testTag("btn_save_schedule_draft")
            ) {
                Text("Review & Handoff", color = ThakkuColors.TextPrimary, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            GlassButton(
                onClick = onDismiss,
                isPrimary = false,
                modifier = Modifier.testTag("btn_cancel_create_schedule")
            ) {
                Text("Cancel", color = ThakkuColors.TextMuted)
            }
        }
    )
}
