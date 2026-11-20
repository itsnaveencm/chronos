package com.thakku.assistant.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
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
import com.thakku.assistant.data.local.TaskEntity
import com.thakku.assistant.ui.components.*
import com.thakku.assistant.ui.theme.ThakkuColors
import com.thakku.assistant.viewmodel.ThakkuViewModel
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun TaskHistoryScreen(
    viewModel: ThakkuViewModel,
    onNavigateToApprovals: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tasks by viewModel.tasks.collectAsState()
    val dateFormatter = remember { SimpleDateFormat("MMM dd, yyyy • HH:mm:ss", Locale.getDefault()) }

    var searchQuery by remember { mutableStateOf("") }
    var filterStatus by remember { mutableStateOf("ALL") }
    var selectedTaskForDetail by remember { mutableStateOf<TaskEntity?>(null) }
    var scheduleFeedbackBanner by remember { mutableStateOf<String?>(null) }
    var selectedDayFilter by remember { mutableStateOf<DayActivity?>(null) }

    val filteredTasks = remember(tasks, searchQuery, filterStatus, selectedDayFilter) {
        tasks.filter { task ->
            val matchesSearch = searchQuery.isBlank() ||
                    task.title.contains(searchQuery, ignoreCase = true) ||
                    task.originalRequest.contains(searchQuery, ignoreCase = true) ||
                    task.summary.contains(searchQuery, ignoreCase = true)

            val matchesFilter = when (filterStatus) {
                "COMPLETED" -> task.status == "completed"
                "BACKGROUND" -> task.summary.contains("closed", ignoreCase = true) || task.summary.contains("background", ignoreCase = true)
                "APPROVAL" -> task.status == "waiting_approval"
                else -> true
            }

            val matchesDay = if (selectedDayFilter != null) {
                val timeToEvaluate = if (task.updatedAt > 0) task.updatedAt else task.createdAt
                timeToEvaluate in selectedDayFilter!!.startOfDayMillis..selectedDayFilter!!.endOfDayMillis
            } else true

            matchesSearch && matchesFilter && matchesDay
        }
    }

    // Task Execution Detail Frosted Modal
    if (selectedTaskForDetail != null) {
        val task = selectedTaskForDetail!!
        AlertDialog(
            onDismissRequest = { selectedTaskForDetail = null },
            containerColor = ThakkuColors.GlassSurfaceDark,
            titleContentColor = ThakkuColors.TextPrimary,
            textContentColor = ThakkuColors.TextSecondary,
            modifier = Modifier.border(1.dp, ThakkuColors.SpecularGlassBorderBrush, RoundedCornerShape(24.dp)),
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (task.status == "completed") Icons.Default.CheckCircle else Icons.Default.Schedule,
                        contentDescription = null,
                        tint = if (task.status == "completed") ThakkuColors.FrostedWhite else ThakkuColors.Amber,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = "Task Execution Details",
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp
                    )
                }
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Title & ID
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0x1F17191D))
                            .border(1.dp, Color(0x26FFFFFF), RoundedCornerShape(12.dp))
                            .padding(10.dp)
                    ) {
                        Column {
                            Text(task.title, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = ThakkuColors.TextPrimary)
                            Text("ID: ${task.id}", fontSize = 10.sp, color = ThakkuColors.TextMuted)
                        }
                    }

                    // Status Badge & Execution Mode
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val (statusColor, statusLabel) = when (task.status) {
                            "completed" -> Pair(ThakkuColors.FrostedWhite, "✓ Completed")
                            "waiting_approval" -> Pair(ThakkuColors.Amber, "⚠️ Needs Approval")
                            "in_progress" -> Pair(ThakkuColors.SoftBlue, "⏳ In Progress")
                            else -> Pair(ThakkuColors.TextMuted, task.status)
                        }
                        GlassBadge(text = statusLabel, color = statusColor)

                        Text(
                            text = "Progress: ${task.progress}%",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = ThakkuColors.FrostedWhite
                        )
                    }

                    // Zero Battery Tag
                    if (task.summary.contains("closed", ignoreCase = true) || task.summary.contains("background", ignoreCase = true)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0x26FFFFFF))
                                .padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Default.BatterySaver, contentDescription = null, tint = ThakkuColors.SilverAccent, modifier = Modifier.size(15.dp))
                            Text(
                                "Zero-Battery Background Alarm Execution (Woke up OS, executed task, returned to sleep)",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium,
                                color = ThakkuColors.FrostedWhite
                            )
                        }
                    }

                    // Original Request
                    Column {
                        Text("Original Prompt / Instruction:", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = ThakkuColors.TextMuted)
                        Text(
                            text = task.originalRequest,
                            fontSize = 12.sp,
                            color = ThakkuColors.TextSecondary,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }

                    // Full Execution Summary
                    Column {
                        Text("Execution Log & Performed Details:", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = ThakkuColors.FrostedWhite)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0x1F0E1712))
                                .border(1.dp, Color(0x1AFFFFFF), RoundedCornerShape(10.dp))
                                .padding(10.dp)
                        ) {
                            Text(
                                text = task.summary,
                                fontSize = 11.5.sp,
                                lineHeight = 17.sp,
                                color = ThakkuColors.TextPrimary
                            )
                        }
                    }

                    // Timestamps
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("Created:", fontSize = 9.5.sp, color = ThakkuColors.TextMuted)
                            Text(dateFormatter.format(Date(task.createdAt)), fontSize = 9.5.sp, color = ThakkuColors.TextSecondary)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("Updated:", fontSize = 9.5.sp, color = ThakkuColors.TextMuted)
                            Text(dateFormatter.format(Date(task.updatedAt)), fontSize = 9.5.sp, color = ThakkuColors.TextSecondary)
                        }
                    }
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (task.status == "waiting_approval") {
                        GlassButton(
                            onClick = {
                                selectedTaskForDetail = null
                                onNavigateToApprovals()
                            },
                            isPrimary = true
                        ) {
                            Text("Review in Approvals", color = ThakkuColors.TextPrimary, fontSize = 11.sp)
                        }
                    }
                    GlassButton(
                        onClick = { selectedTaskForDetail = null },
                        isPrimary = false
                    ) {
                        Text("Close", color = ThakkuColors.TextPrimary, fontSize = 11.sp)
                    }
                }
            }
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 6.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Performed Task History",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        color = ThakkuColors.TextPrimary
                    )
                )
                Text(
                    text = "Logs of verified tasks executed while active or closed",
                    fontSize = 11.sp,
                    color = ThakkuColors.TextMuted
                )
            }

            GlassBadge(
                text = "${tasks.count { it.status == "completed" }} Done",
                color = ThakkuColors.FrostedWhite
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Background Execution Quick Action Card in Frosted Glass
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Default.BatterySaver, contentDescription = null, tint = ThakkuColors.SilverAccent, modifier = Modifier.size(15.dp))
                    Text("Zero-Battery Background Verification", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = ThakkuColors.FrostedWhite)
                }
                Text(
                    "Schedule background tasks to verify they execute even when CHRONOS is closed and swiped away from recent apps.",
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    color = ThakkuColors.TextSecondary
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    GlassButton(
                        onClick = {
                            viewModel.scheduleExactBackgroundTask("Check Gmail & Process Replies", "CHECK_EMAIL", 10L)
                            scheduleFeedbackBanner = "Scheduled Gmail verification for +10s. You can swipe CHRONOS away now!"
                        },
                        isPrimary = true,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.Email, contentDescription = null, modifier = Modifier.size(13.dp), tint = ThakkuColors.SilverAccent)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Email Check (+10s)", fontSize = 11.sp, color = ThakkuColors.TextPrimary)
                    }

                    GlassButton(
                        onClick = {
                            viewModel.scheduleExactBackgroundTask("Check WhatsApp Rules & Auto-Reply", "WHATSAPP_REPLY", 15L)
                            scheduleFeedbackBanner = "Scheduled WhatsApp verification for +15s with 0% battery drain."
                        },
                        isPrimary = false,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.Chat, contentDescription = null, modifier = Modifier.size(13.dp), tint = ThakkuColors.TextSecondary)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("WhatsApp (+15s)", fontSize = 11.sp, color = ThakkuColors.TextSecondary)
                    }

                    GlassButton(
                        onClick = {
                            viewModel.scheduleExactBackgroundTask("55-Day Milestone Study Checkpoint", "STUDY_REMINDER", 20L)
                            scheduleFeedbackBanner = "Scheduled Study milestone checkpoint for +20s."
                        },
                        isPrimary = false,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.Alarm, contentDescription = null, modifier = Modifier.size(13.dp), tint = ThakkuColors.Amber)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Study (+20s)", fontSize = 11.sp, color = ThakkuColors.Amber)
                    }
                }
            }
        }

        if (scheduleFeedbackBanner != null) {
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0x33FFFFFF))
                    .border(1.dp, Color(0x4DFFFFFF), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = scheduleFeedbackBanner!!,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = ThakkuColors.TextPrimary
                )
                IconButton(
                    onClick = { scheduleFeedbackBanner = null },
                    modifier = Modifier.size(20.dp)
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Dismiss", modifier = Modifier.size(12.dp), tint = ThakkuColors.TextMuted)
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Weekly Task Execution Bar Chart
        TaskCompletionWeeklyChart(
            tasks = tasks,
            selectedDayFilter = selectedDayFilter,
            onDaySelected = { day ->
                selectedDayFilter = day
            }
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Search Bar in Frosted Glass
        GlassTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = "Search task history by title or log...",
            leadingIcon = {
                Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp), tint = ThakkuColors.TextMuted)
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(Icons.Default.Clear, contentDescription = "Clear", modifier = Modifier.size(16.dp), tint = ThakkuColors.TextMuted)
                    }
                }
            },
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("task_history_search")
        )

        Spacer(modifier = Modifier.height(8.dp))

        // Filter Chips Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selectedDayFilter != null) {
                Box(
                    modifier = Modifier
                        .testTag("filter_selected_day")
                        .clip(RoundedCornerShape(50.dp))
                        .clickable { selectedDayFilter = null }
                        .background(Color(0x33FFFFFF))
                        .border(1.dp, Color(0x4DFFFFFF), RoundedCornerShape(50.dp))
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "Day: ${selectedDayFilter!!.dayLabel}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = ThakkuColors.TextPrimary
                        )
                        Icon(Icons.Default.Close, contentDescription = "Clear", modifier = Modifier.size(12.dp), tint = ThakkuColors.TextPrimary)
                    }
                }
            }

            listOf(
                "ALL" to "All (${tasks.size})",
                "COMPLETED" to "Completed (${tasks.count { it.status == "completed" }})",
                "BACKGROUND" to "Background (${tasks.count { it.summary.contains("closed", ignoreCase = true) || it.summary.contains("background", ignoreCase = true) }})",
                "APPROVAL" to "Waiting Approval (${tasks.count { it.status == "waiting_approval" }})"
            ).forEach { (filterKey, label) ->
                val isSelected = filterStatus == filterKey
                Box(
                    modifier = Modifier
                        .testTag("filter_$filterKey")
                        .clip(RoundedCornerShape(50.dp))
                        .clickable { filterStatus = filterKey }
                        .background(if (isSelected) Color(0x33FFFFFF) else Color(0x1F17191D))
                        .border(1.dp, if (isSelected) Color(0x4DFFFFFF) else Color(0x1AFFFFFF), RoundedCornerShape(50.dp))
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = label,
                        fontSize = 11.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        color = if (isSelected) ThakkuColors.TextPrimary else ThakkuColors.TextMuted
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Task Cards List
        if (filteredTasks.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.FactCheck,
                        contentDescription = null,
                        tint = ThakkuColors.TextMuted,
                        modifier = Modifier.size(44.dp)
                    )
                    Text("No task logs found", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = ThakkuColors.TextPrimary)
                    Text(
                        if (searchQuery.isNotBlank()) "No records match \"$searchQuery\"." else "Tasks performed by CHRONOS or background scheduler will appear here.",
                        fontSize = 11.sp,
                        color = ThakkuColors.TextMuted
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 60.dp)
            ) {
                items(filteredTasks, key = { it.id }) { task ->
                    TaskHistoryCard(
                        task = task,
                        onViewDetails = { selectedTaskForDetail = task },
                        onDelete = { viewModel.deleteTask(task.id) }
                    )
                }
            }
        }
    }
}

@Composable
fun TaskHistoryCard(
    task: TaskEntity,
    onViewDetails: () -> Unit,
    onDelete: () -> Unit
) {
    val timeFormatter = remember { SimpleDateFormat("MMM dd • HH:mm:ss", Locale.getDefault()) }
    val isBackgroundRun = task.summary.contains("closed", ignoreCase = true) || task.summary.contains("background", ignoreCase = true)

    GlassCard(
        shape = RoundedCornerShape(16.dp),
        onClick = onViewDetails,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("task_history_card_${task.id}")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // Header Row: Title, Status, and Timestamp
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(
                                when (task.status) {
                                    "completed" -> Color(0x33FFFFFF)
                                    "waiting_approval" -> Color(0x33D4A359)
                                    else -> Color(0x2617191D)
                                }
                            )
                            .border(
                                1.dp,
                                when (task.status) {
                                    "completed" -> Color(0x4DFFFFFF)
                                    "waiting_approval" -> ThakkuColors.Amber
                                    else -> Color(0x26FFFFFF)
                                },
                                CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = when (task.status) {
                                "completed" -> Icons.Default.Check
                                "waiting_approval" -> Icons.Default.Shield
                                else -> Icons.Default.Schedule
                            },
                            contentDescription = null,
                            tint = when (task.status) {
                                "completed" -> ThakkuColors.FrostedWhite
                                "waiting_approval" -> ThakkuColors.Amber
                                else -> ThakkuColors.TextMuted
                            },
                            modifier = Modifier.size(16.dp)
                        )
                    }

                    Column {
                        Text(
                            text = task.title,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp,
                            color = ThakkuColors.TextPrimary
                        )
                        Text(
                            text = timeFormatter.format(Date(task.updatedAt)),
                            fontSize = 10.sp,
                            color = ThakkuColors.TextMuted
                        )
                    }
                }

                val (badgeColor, badgeText) = when (task.status) {
                    "completed" -> Pair(ThakkuColors.FrostedWhite, "Completed")
                    "waiting_approval" -> Pair(ThakkuColors.Amber, "Needs Approval")
                    else -> Pair(ThakkuColors.TextMuted, task.status)
                }
                GlassBadge(text = badgeText, color = badgeColor)
            }

            // Zero-Battery Tag
            if (isBackgroundRun) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0x26FFFFFF))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Default.Verified, contentDescription = null, tint = ThakkuColors.SilverAccent, modifier = Modifier.size(12.dp))
                    Text(
                        "⚡ Background Execution • 0% Battery Drain",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = ThakkuColors.FrostedWhite
                    )
                }
            }

            // Request Snippet
            Text(
                text = "\"${task.originalRequest}\"",
                fontSize = 11.5.sp,
                color = ThakkuColors.TextSecondary,
                maxLines = 1
            )

            // Performed Result Log Summary
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0x1F000000))
                    .border(1.dp, Color(0x15FFFFFF), RoundedCornerShape(8.dp))
                    .padding(8.dp)
            ) {
                Text(
                    text = task.summary,
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = ThakkuColors.TextPrimary,
                    maxLines = 3
                )
            }

            // Footer Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable { onViewDetails() }
                ) {
                    Text("View Full Details", fontSize = 11.sp, color = ThakkuColors.FrostedWhite, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(12.dp), tint = ThakkuColors.FrostedWhite)
                }

                GlassIconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = "Delete Log", modifier = Modifier.size(15.dp), tint = ThakkuColors.TextMuted)
                }
            }
        }
    }
}
