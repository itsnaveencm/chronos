package com.thakku.assistant.ui.screens.channels

import android.Manifest
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thakku.assistant.sms.SmsAutonomyLevel
import com.thakku.assistant.ui.components.*
import com.thakku.assistant.ui.theme.ChronosTextStyles
import com.thakku.assistant.ui.theme.ThakkuColors
import com.thakku.assistant.viewmodel.ThakkuViewModel
import kotlinx.coroutines.launch

/**
 * Channels -> SMS Reminder Radar Room
 *
 * Wired directly to SmsReminderEngine:
 * - Explicit READ-ONLY SHIELD badge confirming zero SEND_SMS capability
 * - RECEIVE_SMS / READ_SMS runtime permission request flow
 * - Promotional spam & OTP filter toggle + priority alert trigger rules
 * - Selective Autonomy mode (Ask Approval First vs Auto-Schedule Immediately)
 * - Log of detected SMS items showing Android Clock / Pending Approval routing status
 */
@Composable
fun SmsRadarRoom(
    viewModel: ThakkuViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val smsEngine = viewModel.smsReminderEngine

    val autonomyLevel by smsEngine.autonomyLevel.collectAsState()
    val recentSms by smsEngine.recentSms.collectAsState()
    val lastStatus by smsEngine.lastStatus.collectAsState()

    var hasPermissions by remember { mutableStateOf(smsEngine.hasReadOnlySmsPermissions()) }
    var statusBanner by remember { mutableStateOf<String?>(null) }

    val radarPrefs = remember { context.getSharedPreferences("chronos_sms_radar_prefs", Context.MODE_PRIVATE) }
    var spamFilterEnabled by remember { mutableStateOf(radarPrefs.getBoolean("spam_filter_enabled", true)) }
    val priorityRules = remember {
        mutableStateMapOf(
            "Deadlines" to radarPrefs.getBoolean("rule_deadlines", true),
            "Exams & Admit Cards" to radarPrefs.getBoolean("rule_exams", true),
            "Appointments" to radarPrefs.getBoolean("rule_appointments", true),
            "Travel & Flights" to radarPrefs.getBoolean("rule_travel", true)
        )
    }

    val smsPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        hasPermissions = (grants[Manifest.permission.RECEIVE_SMS] == true || smsEngine.hasReceiveSmsPermission()) &&
            (grants[Manifest.permission.READ_SMS] == true || smsEngine.hasReadSmsPermission())
        smsEngine.refreshDiagnostics()
        if (hasPermissions) {
            scope.launch {
                smsEngine.refreshRecentInboxSms()
                statusBanner = "Read-Only SMS Radar active (RECEIVE_SMS + READ_SMS)."
            }
        } else {
            statusBanner = "Read-Only SMS permissions were denied."
        }
    }

    AtmosphericBackground(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("sms_radar_room"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "sms_header") {
                ChronosPageHeader(
                    title = "SMS Reminder Radar",
                    subtitle = "Channels → Read-Only SMS",
                    onBack = onBack,
                    backTestTag = "sms_room_back"
                )
            }

            // Explicit READ-ONLY SHIELD Card
            item(key = "sms_shield_card") {
                BentoCard(
                    modifier = Modifier.testTag("sms_read_only_shield_card"),
                    isHighlighted = hasPermissions
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.VerifiedUser,
                                contentDescription = "Read-Only Shield",
                                tint = ThakkuColors.MutedLavender,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "READ-ONLY SHIELD",
                                style = ChronosTextStyles.dotCardTitle.copy(color = ThakkuColors.MutedLavender)
                            )
                        }
                        ChronosStatusPill(
                            text = if (hasPermissions) "ACTIVE" else "GRANT ACCESS",
                            isHighlight = hasPermissions,
                            isAlert = !hasPermissions
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Zero SEND_SMS capability in AndroidManifest. CHRONOS can only inspect incoming SMS locally to detect exams, deadlines, appointments, and travel alerts.",
                        fontSize = 12.sp,
                        color = ThakkuColors.TitaniumMuted,
                        lineHeight = 16.sp
                    )

                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (!hasPermissions) {
                            GlassButton(
                                onClick = {
                                    smsPermLauncher.launch(
                                        arrayOf(Manifest.permission.RECEIVE_SMS, Manifest.permission.READ_SMS)
                                    )
                                },
                                isPrimary = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("sms_grant_permissions_btn")
                            ) {
                                Text(
                                    "Grant Read-Only SMS",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = ThakkuColors.MutedLavender
                                )
                            }
                        } else {
                            GlassButton(
                                onClick = {
                                    scope.launch {
                                        val res = smsEngine.refreshRecentInboxSms()
                                        statusBanner = if (res.isSuccess) "Scanned ${res.getOrNull()?.size ?: 0} recent inbox messages."
                                        else res.exceptionOrNull()?.message
                                    }
                                },
                                isPrimary = true,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    "Scan Recent Inbox",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = ThakkuColors.MutedLavender
                                )
                            }
                        }
                    }

                    val notice = statusBanner ?: lastStatus
                    if (!notice.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(text = notice, fontSize = 11.5.sp, color = ThakkuColors.MutedLavender)
                    }
                }
            }

            // Spam Filter + Priority Trigger Rules + Selective Autonomy
            item(key = "sms_rules_card") {
                BentoCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Promotional & OTP Local Filter",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = ThakkuColors.TextPrimary
                            )
                            Text(
                                text = "Blocks OTPs, cashback spam, and routine bank alerts before Gemini",
                                fontSize = 11.sp,
                                color = ThakkuColors.TitaniumMuted
                            )
                        }
                        Switch(
                            checked = spamFilterEnabled,
                            onCheckedChange = {
                                spamFilterEnabled = it
                                radarPrefs.edit().putBoolean("spam_filter_enabled", it).apply()
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = ThakkuColors.AmoledBlack,
                                checkedTrackColor = ThakkuColors.MutedLavender
                            )
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    GlassDivider()
                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = "REMINDER AUTONOMY",
                        style = ChronosTextStyles.dotCardTitle
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    ChronosSegmentedControl(
                        options = listOf(
                            Triple(SmsAutonomyLevel.APPROVAL_REQUIRED, "Approval First", 0),
                            Triple(SmsAutonomyLevel.AUTO_SCHEDULE, "Auto-Schedule", 0)
                        ),
                        selected = autonomyLevel,
                        onSelect = { smsEngine.setAutonomyLevel(it) }
                    )

                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "PRIORITY ALERT TRIGGER RULES",
                        style = ChronosTextStyles.dotCardTitle
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(priorityRules.keys.toList()) { rule ->
                            val enabled = priorityRules[rule] == true
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50.dp))
                                    .background(if (enabled) ThakkuColors.MutedLavenderTint else ThakkuColors.BentoSurfaceElevated)
                                    .border(
                                        1.dp,
                                        if (enabled) ThakkuColors.MutedLavenderBorder else ThakkuColors.BentoBorder,
                                        RoundedCornerShape(50.dp)
                                    )
                                    .clickable {
                                        priorityRules[rule] = !enabled
                                    }
                                    .padding(horizontal = 11.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = rule,
                                    fontSize = 11.5.sp,
                                    fontWeight = if (enabled) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (enabled) ThakkuColors.MutedLavender else ThakkuColors.TitaniumMuted
                                )
                            }
                        }
                    }
                }
            }

            // Detected SMS Routing Log
            item(key = "sms_log_header") {
                ChronosSectionHeader(title = "DETECTED SMS LOG (${recentSms.size})")
            }

            if (recentSms.isEmpty()) {
                item(key = "sms_log_empty") {
                    ChronosEmptyState(
                        icon = Icons.Default.Sms,
                        title = "No SMS Events Logged Yet",
                        subtitle = "Incoming actionable SMS messages will appear here with their Android Clock or Pending Approval routing status."
                    )
                }
            } else {
                items(recentSms, key = { it.id }) { sms ->
                    val isActionable = sms.classification != "FILTERED" && sms.classification != "NON_ACTIONABLE"
                    BentoCard(contentPadding = PaddingValues(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = sms.sender,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = ThakkuColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            ChronosStatusPill(
                                text = sms.classification,
                                isHighlight = isActionable
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = sms.body,
                            fontSize = 12.sp,
                            color = ThakkuColors.TitaniumSilver,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            lineHeight = 16.sp
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = sms.reminderAction ?: "Read-only inspection",
                                fontSize = 11.sp,
                                color = if (isActionable) ThakkuColors.MutedLavender else ThakkuColors.TitaniumMuted
                            )
                            Text(
                                text = sms.formattedTime,
                                fontSize = 10.5.sp,
                                color = ThakkuColors.TextMuted
                            )
                        }
                    }
                }
            }
        }
    }
}
