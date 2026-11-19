package com.thakku.assistant.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.BatterySaver
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thakku.assistant.data.local.TaskEntity
import com.thakku.assistant.ui.theme.ThakkuColors
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

data class DayActivity(
    val dayIndex: Int,
    val dayLabel: String,
    val dateLabel: String,
    val fullDateString: String,
    val count: Int,
    val backgroundCount: Int,
    val isToday: Boolean,
    val startOfDayMillis: Long,
    val endOfDayMillis: Long,
    val tasks: List<TaskEntity>
)

/**
 * Premium Frosted-Glass Weekly Bar Chart visualizing completed tasks
 * over the past 7 days with velocity metrics and zero-battery background ratio.
 */
@Composable
fun TaskCompletionWeeklyChart(
    tasks: List<TaskEntity>,
    modifier: Modifier = Modifier,
    selectedDayFilter: DayActivity? = null,
    onDaySelected: ((DayActivity?) -> Unit)? = null
) {
    val completedTasks = remember(tasks) {
        tasks.filter { it.status == "completed" }
    }

    val dayActivities = remember(completedTasks) {
        val dayFormat = SimpleDateFormat("EEE", Locale.getDefault())
        val shortDateFormat = SimpleDateFormat("MMM d", Locale.getDefault())
        val fullDateFormat = SimpleDateFormat("EEEE, MMMM d, yyyy", Locale.getDefault())

        (6 downTo 0).map { daysAgo ->
            val cal = Calendar.getInstance().apply {
                add(Calendar.DAY_OF_YEAR, -daysAgo)
            }
            val startOfDay = Calendar.getInstance().apply {
                timeInMillis = cal.timeInMillis
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            val endOfDay = startOfDay + (24 * 60 * 60 * 1000L) - 1L

            val matchingTasks = completedTasks.filter { task ->
                val timeToEvaluate = if (task.updatedAt > 0) task.updatedAt else task.createdAt
                timeToEvaluate in startOfDay..endOfDay
            }

            val isToday = (daysAgo == 0)
            val bgCount = matchingTasks.count {
                it.summary.contains("closed", ignoreCase = true) ||
                    it.summary.contains("background", ignoreCase = true) ||
                    it.originalRequest.contains("Background", ignoreCase = true)
            }

            DayActivity(
                dayIndex = 6 - daysAgo,
                dayLabel = if (isToday) "Today" else dayFormat.format(cal.time),
                dateLabel = shortDateFormat.format(cal.time),
                fullDateString = fullDateFormat.format(cal.time),
                count = matchingTasks.size,
                backgroundCount = bgCount,
                isToday = isToday,
                startOfDayMillis = startOfDay,
                endOfDayMillis = endOfDay,
                tasks = matchingTasks
            )
        }
    }

    val totalWeeklyCompleted = remember(dayActivities) { dayActivities.sumOf { it.count } }
    val totalBackgroundExecuted = remember(dayActivities) { dayActivities.sumOf { it.backgroundCount } }
    val dailyAverage = remember(totalWeeklyCompleted) { totalWeeklyCompleted / 7.0 }
    val peakDay = remember(dayActivities) { dayActivities.maxByOrNull { it.count } }
    val maxCount = remember(dayActivities) {
        maxOf(dayActivities.maxOfOrNull { it.count } ?: 0, 3)
    }

    var internalSelectedDay by remember { mutableStateOf<DayActivity?>(selectedDayFilter) }
    val activeDay = selectedDayFilter ?: internalSelectedDay

    GlassCard(
        shape = RoundedCornerShape(20.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("weekly_chart_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            // Header with Title & Velocity
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(Color(0x33FFFFFF))
                            .border(1.dp, Color(0x4DFFFFFF), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.BarChart,
                            contentDescription = null,
                            tint = ThakkuColors.SilverAccent,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "Weekly Velocity",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = ThakkuColors.TextPrimary
                        )
                        Text(
                            text = "Completed tasks rolling over 7 days",
                            fontSize = 10.sp,
                            color = ThakkuColors.TextMuted
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0x33FFFFFF))
                        .border(1.dp, Color(0x4DFFFFFF), RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "$totalWeeklyCompleted Done",
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = ThakkuColors.FrostedWhite
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Key Metrics Pill Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MetricPill(
                    icon = Icons.Default.CheckCircle,
                    label = "Total",
                    value = "$totalWeeklyCompleted",
                    modifier = Modifier.weight(1f)
                )
                MetricPill(
                    icon = Icons.Default.TrendingUp,
                    label = "Avg/day",
                    value = String.format(Locale.getDefault(), "%.1f", dailyAverage),
                    modifier = Modifier.weight(1f)
                )
                MetricPill(
                    icon = Icons.Default.DateRange,
                    label = "Peak",
                    value = if (peakDay != null && peakDay.count > 0) "${peakDay.dayLabel} (${peakDay.count})" else "None",
                    modifier = Modifier.weight(1.2f)
                )
                MetricPill(
                    icon = Icons.Default.BatterySaver,
                    label = "0% Batt",
                    value = "$totalBackgroundExecuted bg",
                    modifier = Modifier.weight(1.1f)
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 7-Day Bar Chart Visualizer
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(130.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0x3309110D))
                    .border(1.dp, Color(0x1AFFFFFF), RoundedCornerShape(14.dp))
                    .padding(horizontal = 8.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    dayActivities.forEach { dayActivity ->
                        val isSelected = activeDay?.dayIndex == dayActivity.dayIndex
                        WeeklyBarColumn(
                            dayActivity = dayActivity,
                            maxCount = maxCount,
                            isSelected = isSelected,
                            modifier = Modifier
                                .weight(1f)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {
                                    val nextSelected = if (isSelected) null else dayActivity
                                    internalSelectedDay = nextSelected
                                    onDaySelected?.invoke(nextSelected)
                                }
                                .testTag("chart_bar_${dayActivity.dayIndex}")
                        )
                    }
                }
            }

            // Interactive Day Detail Tooltip / Card
            AnimatedVisibility(
                visible = activeDay != null,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                if (activeDay != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (activeDay.count > 0) Color(0x3317191D) else Color(0x1A17191D))
                            .border(
                                1.dp,
                                if (activeDay.count > 0) Color(0x4DFFFFFF) else Color(0x1AFFFFFF),
                                RoundedCornerShape(12.dp)
                            )
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                            .testTag("chart_selected_day_details")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "${activeDay.fullDateString}:",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        color = ThakkuColors.FrostedWhite
                                    )
                                    if (activeDay.isToday) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(4.dp))
                                                .background(ThakkuColors.FrostedWhite)
                                                .padding(horizontal = 4.dp, vertical = 1.dp)
                                        ) {
                                            Text(
                                                "Today",
                                                color = ThakkuColors.DeepBlack,
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }

                                Text(
                                    text = if (activeDay.count == 0) {
                                        "No tasks completed on this day."
                                    } else {
                                        "${activeDay.count} completed (${activeDay.backgroundCount} ran in background with 0% battery)"
                                    },
                                    fontSize = 11.sp,
                                    color = ThakkuColors.TextSecondary
                                )
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (onDaySelected != null && activeDay.count > 0) {
                                    TextButton(
                                        onClick = {
                                            onDaySelected.invoke(activeDay)
                                        }
                                    ) {
                                        Text("Filter", fontSize = 11.sp, color = ThakkuColors.FrostedWhite, fontWeight = FontWeight.Bold)
                                    }
                                }

                                IconButton(
                                    onClick = {
                                        internalSelectedDay = null
                                        onDaySelected?.invoke(null)
                                    },
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = "Close Day Inspection",
                                        tint = ThakkuColors.TextMuted,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0x2617191D))
            .border(1.dp, Color(0x1FFFFFFF), RoundedCornerShape(10.dp))
            .padding(vertical = 5.dp, horizontal = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = ThakkuColors.SilverAccent,
                    modifier = Modifier.size(10.dp)
                )
                Text(
                    text = label,
                    fontSize = 9.sp,
                    color = ThakkuColors.TextMuted
                )
            }
            Text(
                text = value,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                color = ThakkuColors.TextPrimary,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun WeeklyBarColumn(
    dayActivity: DayActivity,
    maxCount: Int,
    isSelected: Boolean,
    modifier: Modifier = Modifier
) {
    val targetFraction = remember(dayActivity.count, maxCount) {
        if (maxCount <= 0) 0.08f else (dayActivity.count.toFloat() / maxCount.toFloat()).coerceIn(0.08f, 1f)
    }

    val animatedHeightFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "bar_height_${dayActivity.dayIndex}"
    )

    Column(
        modifier = modifier.padding(horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Bottom
    ) {
        Text(
            text = "${dayActivity.count}",
            fontSize = 10.sp,
            fontWeight = if (isSelected || dayActivity.isToday) FontWeight.Bold else FontWeight.Medium,
            color = when {
                isSelected -> ThakkuColors.FrostedWhite
                dayActivity.isToday -> ThakkuColors.SilverAccent
                dayActivity.count > 0 -> ThakkuColors.TextPrimary
                else -> ThakkuColors.TextMuted
            }
        )

        Spacer(modifier = Modifier.height(2.dp))

        Box(
            modifier = Modifier
                .width(18.dp)
                .height(72.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(
                    if (isSelected) Color(0x33FFFFFF)
                    else Color(0x1F17191D)
                ),
            contentAlignment = Alignment.BottomCenter
        ) {
            val barBrush = remember(isSelected, dayActivity.isToday, dayActivity.count) {
                when {
                    isSelected -> Brush.verticalGradient(
                        colors = listOf(Color(0xFFFFFFFF), Color(0x99FFFFFF))
                    )
                    dayActivity.isToday -> Brush.verticalGradient(
                        colors = listOf(Color(0xFFFFFFFF), ThakkuColors.SilverAccent)
                    )
                    dayActivity.count > 0 -> Brush.verticalGradient(
                        colors = listOf(ThakkuColors.SilverAccent, Color(0xFF292C31))
                    )
                    else -> Brush.verticalGradient(
                        colors = listOf(Color(0x33FFFFFF), Color(0x10FFFFFF))
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(animatedHeightFraction)
                    .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 2.dp, bottomEnd = 2.dp))
                    .background(barBrush)
            )
        }

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = dayActivity.dayLabel,
            fontSize = 9.sp,
            fontWeight = if (dayActivity.isToday || isSelected) FontWeight.Bold else FontWeight.Normal,
            color = if (dayActivity.isToday) ThakkuColors.FrostedWhite else ThakkuColors.TextSecondary,
            textAlign = TextAlign.Center
        )

        Text(
            text = dayActivity.dateLabel,
            fontSize = 8.sp,
            color = ThakkuColors.TextMuted,
            textAlign = TextAlign.Center
        )
    }
}
