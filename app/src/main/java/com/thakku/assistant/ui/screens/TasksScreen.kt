package com.thakku.assistant.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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

import androidx.activity.compose.BackHandler

enum class TaskHubSubTab { GOALS, APPROVALS, HISTORY }

@Composable
fun TasksScreen(
    viewModel: ThakkuViewModel,
    onNavigateToApprovals: () -> Unit,
    initialSubTab: TaskHubSubTab = TaskHubSubTab.GOALS,
    modifier: Modifier = Modifier
) {
    val tasks by viewModel.tasks.collectAsState()
    val pendingApprovals by viewModel.pendingApprovals.collectAsState()
    var currentSubTab by remember(initialSubTab) { mutableStateOf(initialSubTab) }

    BackHandler(enabled = currentSubTab != TaskHubSubTab.GOALS) {
        currentSubTab = TaskHubSubTab.GOALS
    }

    var showNewTaskDialog by remember { mutableStateOf(false) }
    var newTaskTitle by remember { mutableStateOf("") }
    var newTaskRequest by remember { mutableStateOf("") }

    if (showNewTaskDialog) {
        AlertDialog(
            onDismissRequest = { showNewTaskDialog = false },
            containerColor = ThakkuColors.GlassSurfaceDark,
            titleContentColor = ThakkuColors.TextPrimary,
            textContentColor = ThakkuColors.TextSecondary,
            modifier = Modifier.border(1.dp, ThakkuColors.SpecularGlassBorderBrush, RoundedCornerShape(24.dp)),
            title = {
                Text("Launch Autonomous Goal", fontWeight = FontWeight.Bold)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Describe an objective for Chronos to plan, sequence into steps, and execute:",
                        fontSize = 12.sp,
                        color = ThakkuColors.TextSecondary
                    )
                    GlassTextField(
                        value = newTaskTitle,
                        onValueChange = { newTaskTitle = it },
                        placeholder = "Goal Title (e.g. Physics Prep Cycle)"
                    )
                    GlassTextField(
                        value = newTaskRequest,
                        onValueChange = { newTaskRequest = it },
                        placeholder = "Instructions (e.g. Create study plan and set reminders)",
                        singleLine = false
                    )
                }
            },
            confirmButton = {
                GlassButton(
                    onClick = {
                        if (newTaskRequest.isNotBlank()) {
                            viewModel.sendUserMessage(newTaskRequest)
                            showNewTaskDialog = false
                            newTaskTitle = ""
                            newTaskRequest = ""
                        }
                    },
                    isPrimary = true
                ) {
                    Text("Launch Goal", color = ThakkuColors.TextPrimary)
                }
            },
            dismissButton = {
                GlassButton(
                    onClick = { showNewTaskDialog = false },
                    isPrimary = false
                ) {
                    Text("Cancel", color = ThakkuColors.TextMuted)
                }
            }
        )
    }

    AtmosphericBackground(modifier = modifier) {
        Column(modifier = Modifier.fillMaxSize()) {

            // Streamlined 3-pill Segmented Control (Goals | Approvals | History)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                ChronosSegmentedControl(
                    options = listOf(
                        Triple(TaskHubSubTab.GOALS, "Goals", 0),
                        Triple(TaskHubSubTab.APPROVALS, "Approvals", pendingApprovals.size),
                        Triple(TaskHubSubTab.HISTORY, "History", 0)
                    ),
                    selected = currentSubTab,
                    onSelect = { currentSubTab = it }
                )
            }

            // Sub-Tab Content
            when (currentSubTab) {
                TaskHubSubTab.HISTORY -> {
                    TaskHistoryScreen(
                        viewModel = viewModel,
                        onNavigateToApprovals = { currentSubTab = TaskHubSubTab.APPROVALS }
                    )
                }
                TaskHubSubTab.APPROVALS -> {
                    ApprovalsScreen(viewModel = viewModel)
                }
                TaskHubSubTab.GOALS -> {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "Autonomous Goals & Tasks",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = ThakkuColors.TextPrimary
                                )
                            )
                            Text(
                                text = "Multi-step tool sequences planned and verified with zero battery drain.",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = ThakkuColors.TextMuted,
                                    fontSize = 11.5.sp
                                )
                            )

                            Spacer(modifier = Modifier.height(10.dp))

                            // Battery-Optimized Background Wake-Up Card
                            GlassCard(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(18.dp)
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.BatterySaver,
                                            contentDescription = null,
                                            tint = ThakkuColors.SilverAccent,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            "Zero-Battery Event Scheduling",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp,
                                            color = ThakkuColors.FrostedWhite
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        "Alarms wake the receiver at the exact second even when Chronos is closed and swiped away. It completes execution and sleeps immediately.",
                                        fontSize = 11.sp,
                                        lineHeight = 16.sp,
                                        color = ThakkuColors.TextSecondary
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        GlassButton(
                                            onClick = {
                                                viewModel.scheduleExactBackgroundTask("Check Gmail & Auto-Respond", "CHECK_EMAIL", 12L)
                                            },
                                            isPrimary = true,
                                            shape = RoundedCornerShape(10.dp)
                                        ) {
                                            Text("Email Check (12s)", fontSize = 10.sp, color = ThakkuColors.TextPrimary)
                                        }
                                        GlassButton(
                                            onClick = {
                                                viewModel.scheduleExactBackgroundTask("Check WhatsApp Rules & Reply", "WHATSAPP_REPLY", 18L)
                                            },
                                            isPrimary = false,
                                            shape = RoundedCornerShape(10.dp)
                                        ) {
                                            Text("WhatsApp (18s)", fontSize = 10.sp, color = ThakkuColors.TextSecondary)
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            if (tasks.isEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.FactCheck,
                                            contentDescription = null,
                                            tint = ThakkuColors.TextMuted,
                                            modifier = Modifier.size(44.dp)
                                        )
                                        Text(
                                            "No autonomous goals queued yet.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = ThakkuColors.TextSecondary
                                        )
                                        GlassButton(
                                            onClick = { showNewTaskDialog = true },
                                            isPrimary = true
                                        ) {
                                            Text("Create Your First Goal", color = ThakkuColors.TextPrimary)
                                        }
                                    }
                                }
                            } else {
                                LazyColumn(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    contentPadding = PaddingValues(bottom = 70.dp)
                                ) {
                                    items(tasks, key = { it.id }) { task ->
                                        TaskCard(
                                            task = task,
                                            onNavigateToApprovals = { currentSubTab = TaskHubSubTab.APPROVALS },
                                            onDelete = { viewModel.deleteTask(task.id) }
                                        )
                                    }
                                }
                            }
                        }

                        // Floating Glass Action Button
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(16.dp)
                        ) {
                            GlassButton(
                                onClick = { showNewTaskDialog = true },
                                isPrimary = true,
                                shape = RoundedCornerShape(50.dp),
                                modifier = Modifier.testTag("new_task_fab")
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, tint = ThakkuColors.FrostedWhite)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("New Goal", fontWeight = FontWeight.Bold, color = ThakkuColors.TextPrimary)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TaskCard(
    task: TaskEntity,
    onNavigateToApprovals: () -> Unit,
    onDelete: () -> Unit
) {
    val dateFormatter = remember { SimpleDateFormat("MMM dd, HH:mm", Locale.getDefault()) }

    GlassCard(
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            // Title & Status
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = task.title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        color = ThakkuColors.TextPrimary
                    ),
                    modifier = Modifier.weight(1f)
                )

                val (statusColor, statusLabel) = when (task.status) {
                    "waiting_approval" -> Pair(ThakkuColors.Amber, "Needs Approval")
                    "completed" -> Pair(ThakkuColors.FrostedWhite, "Completed")
                    "in_progress" -> Pair(ThakkuColors.SoftBlue, "In Progress")
                    "rejected" -> Pair(ThakkuColors.CoralRed, "Declined")
                    else -> Pair(ThakkuColors.TextMuted, task.status)
                }

                GlassBadge(
                    text = statusLabel,
                    color = statusColor
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Original Request Quote
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0x1F000000))
                    .border(1.dp, Color(0x1AFFFFFF), RoundedCornerShape(8.dp))
                    .padding(8.dp)
            ) {
                Text(
                    text = "\"${task.originalRequest}\"",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                    color = ThakkuColors.TextSecondary
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Progress Bar with Specular Glow
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Progress",
                    style = MaterialTheme.typography.labelSmall.copy(color = ThakkuColors.TextMuted)
                )
                Text(
                    text = "${task.progress}%",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        color = ThakkuColors.TextPrimary
                    )
                )
            }
            Spacer(modifier = Modifier.height(4.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color(0x2617191D))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction = (task.progress / 100f).coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(3.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(ThakkuColors.SilverAccent, Color.White)
                            )
                        )
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (task.summary.contains("while closed", ignoreCase = true)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0x26FFFFFF))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Default.Verified, contentDescription = null, tint = ThakkuColors.SilverAccent, modifier = Modifier.size(13.dp))
                    Text(
                        "⚡ Executed in background with 0% battery drain",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = ThakkuColors.FrostedWhite
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
            }

            Text(
                text = task.summary,
                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 18.sp),
                color = ThakkuColors.TextSecondary,
                fontSize = 12.5.sp
            )

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = dateFormatter.format(Date(task.updatedAt)),
                    style = MaterialTheme.typography.labelSmall.copy(color = ThakkuColors.TextMuted, fontSize = 10.sp)
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (task.status == "waiting_approval") {
                        GlassButton(
                            onClick = onNavigateToApprovals,
                            isPrimary = true,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Shield,
                                contentDescription = null,
                                modifier = Modifier.size(13.dp),
                                tint = ThakkuColors.Amber
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Review Approval", color = ThakkuColors.Amber, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    GlassIconButton(
                        onClick = onDelete,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = "Delete Task",
                            tint = ThakkuColors.TextMuted,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}
