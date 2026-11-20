package com.thakku.assistant.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.core.content.ContextCompat
import com.thakku.assistant.background.BackgroundDiagnosticTracker
import com.thakku.assistant.gmail.GmailAuthStatus
import com.thakku.assistant.memory.MemoryBoundary
import com.thakku.assistant.memory.MemoryCategory
import com.thakku.assistant.schedule.ScheduleManager
import com.thakku.assistant.telegram.personal.TdLibInitStatus
import com.thakku.assistant.telegram.personal.TelegramPersonalManager
import com.thakku.assistant.ui.components.*
import com.thakku.assistant.ui.theme.ChronosTextStyles
import com.thakku.assistant.ui.theme.ThakkuColors
import com.thakku.assistant.viewmodel.ThakkuViewModel
import com.thakku.assistant.workspace.WhatsAppNotificationListenerService
import java.text.SimpleDateFormat
import java.util.*

private enum class VaultSubView {
    HOME,
    FULL_MEMORY,
    FULL_HISTORY
}

/**
 * HUB 3: VAULT (Memory, History & System Diagnostics)
 *
 * Clean collapsible accordion cards on true AMOLED #000000 background:
 * 1. Hybrid Memory Controls (Short-Term Context, Long-Term Owner Memory, Task/Operational Memory)
 * 2. Task & Approval History (chronological log + zero-battery verification with "CHRONOS" branding)
 * 3. System & Permissions Diagnostics (NotificationListenerService, RECEIVE_SMS/READ_SMS,
 *    Android Clock, Gmail OAuth validity, TDLib native arm64-v8a status)
 */
@Composable
fun VaultHubScreen(
    viewModel: ThakkuViewModel,
    onOpenSchedules: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var subView by remember { mutableStateOf(VaultSubView.HOME) }

    val memories by viewModel.memories.collectAsState()
    val tasks by viewModel.tasks.collectAsState()
    val pendingApprovals by viewModel.pendingApprovals.collectAsState()
    val allApprovals by viewModel.allApprovals.collectAsState()
    val schedules by viewModel.schedules.collectAsState()
    val gmailStatus by viewModel.gmailManager.authStatus.collectAsState()
    val gmailAccount by viewModel.gmailManager.accountEmail.collectAsState()
    val diagTracker = remember { BackgroundDiagnosticTracker.getInstance(context) }
    val diagState by diagTracker.state.collectAsState()
    val personalManager = remember { TelegramPersonalManager.getInstance(context) }
    val personalDiag by personalManager.authDiagnostics.collectAsState()
    val personalState by personalManager.authState.collectAsState()

    val vaultPrefs = remember { context.getSharedPreferences("chronos_vault_memory_prefs", Context.MODE_PRIVATE) }
    var shortTermEnabled by remember { mutableStateOf(vaultPrefs.getBoolean("mem_short_term", true)) }
    var longTermOwnerEnabled by remember { mutableStateOf(vaultPrefs.getBoolean("mem_long_term_owner", true)) }
    var taskOperationalEnabled by remember { mutableStateOf(vaultPrefs.getBoolean("mem_task_operational", true)) }

    var memoryExpanded by remember { mutableStateOf(true) }
    var historyExpanded by remember { mutableStateOf(false) }
    var diagnosticsExpanded by remember { mutableStateOf(true) }

    var showAddMemoryDialog by remember { mutableStateOf(false) }
    var newMemoryText by remember { mutableStateOf("") }
    var vaultNotice by remember { mutableStateOf<String?>(null) }

    val timeFormat = remember { SimpleDateFormat("MMM dd • HH:mm", Locale.getDefault()) }

    LaunchedEffect(subView) {
        val granted = WhatsAppNotificationListenerService.isNotificationAccessGranted(context)
        val connected = WhatsAppNotificationListenerService.instance != null
        diagTracker.refreshSystemStatus(granted, connected)
        viewModel.smsReminderEngine.refreshDiagnostics()
    }

    BackHandler(enabled = subView != VaultSubView.HOME) {
        subView = VaultSubView.HOME
    }

    if (showAddMemoryDialog) {
        AlertDialog(
            onDismissRequest = { showAddMemoryDialog = false },
            containerColor = ThakkuColors.BentoSurface,
            titleContentColor = ThakkuColors.TextPrimary,
            textContentColor = ThakkuColors.TitaniumSilver,
            modifier = Modifier.border(1.dp, ThakkuColors.BentoBorder, RoundedCornerShape(20.dp)),
            title = {
                Text(
                    "ADD OWNER MEMORY",
                    style = ChronosTextStyles.dotSectionHeader.copy(color = ThakkuColors.MutedLavender)
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Stored in isolated LOCAL_ONLY owner boundary. Never exposed to external WhatsApp or Telegram contacts.",
                        fontSize = 11.5.sp,
                        color = ThakkuColors.TitaniumMuted
                    )
                    GlassTextField(
                        value = newMemoryText,
                        onValueChange = { newMemoryText = it },
                        placeholder = "e.g., Semester 6 lab exam starts Dec 15 at 9:30 AM",
                        singleLine = false
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (newMemoryText.isNotBlank()) {
                            viewModel.addHybridMemory(
                                category = MemoryCategory.SAVED_FACTS.label,
                                content = newMemoryText.trim(),
                                source = "Owner Vault",
                                boundary = MemoryBoundary.LOCAL_ONLY.identifier
                            )
                            newMemoryText = ""
                            showAddMemoryDialog = false
                            vaultNotice = "Saved to isolated LOCAL_ONLY Owner Memory."
                        }
                    }
                ) {
                    Text("Save", color = ThakkuColors.MutedLavender, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddMemoryDialog = false }) {
                    Text("Cancel", color = ThakkuColors.TitaniumMuted)
                }
            }
        )
    }

    when (subView) {
        VaultSubView.FULL_MEMORY -> {
            AtmosphericBackground(modifier = modifier.fillMaxSize()) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                        ChronosPageHeader(
                            title = "Hybrid Memory Explorer",
                            subtitle = "Vault → Memory Bank",
                            onBack = { subView = VaultSubView.HOME }
                        )
                    }
                    MemoryScreen(viewModel = viewModel, modifier = Modifier.weight(1f))
                }
            }
        }
        VaultSubView.FULL_HISTORY -> {
            AtmosphericBackground(modifier = modifier.fillMaxSize()) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                        ChronosPageHeader(
                            title = "Task & Approval History",
                            subtitle = "Vault → Execution Log",
                            onBack = { subView = VaultSubView.HOME }
                        )
                    }
                    TaskHistoryScreen(
                        viewModel = viewModel,
                        onNavigateToApprovals = { subView = VaultSubView.HOME },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
        VaultSubView.HOME -> {
            val ownerMemories = memories.filter {
                it.contextBoundary == MemoryBoundary.GLOBAL.identifier ||
                    it.contextBoundary == MemoryBoundary.LOCAL_ONLY.identifier
            }
            val operationalMemories = memories.filter {
                it.contextBoundary == MemoryBoundary.WHATSAPP.identifier ||
                    it.contextBoundary == MemoryBoundary.TELEGRAM_BOT.identifier ||
                    it.contextBoundary == MemoryBoundary.TELEGRAM_USER.identifier ||
                    it.category.contains("Task", ignoreCase = true)
            }

            val notifGranted = WhatsAppNotificationListenerService.isNotificationAccessGranted(context)
            val notifConnected = WhatsAppNotificationListenerService.instance != null
            val smsGranted = viewModel.smsReminderEngine.hasReadOnlySmsPermissions()
            val sendSmsDeclared = runCatching {
                val pm = context.packageManager
                val pkgInfo = pm.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
                pkgInfo.requestedPermissions?.contains(Manifest.permission.SEND_SMS) == true
            }.getOrDefault(false)
            val activeSchedulesCount = schedules.count { it.status != ScheduleManager.STATUS_CANCELLED }
            val tdlibLoaded = personalDiag.tdlibInitStatus == TdLibInitStatus.READY

            AtmosphericBackground(modifier = modifier.fillMaxSize()) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("vault_hub_list"),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item(key = "vault_header") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "VAULT",
                                style = MaterialTheme.typography.headlineLarge.copy(
                                    color = ThakkuColors.TextPrimary
                                )
                            )
                            Text(
                                text = "MEMORY • HISTORY • SYSTEM DIAGNOSTICS",
                                style = ChronosTextStyles.dotStatusSubtitle.copy(
                                    fontSize = 10.sp,
                                    color = ThakkuColors.TitaniumMuted
                                )
                            )
                        }
                    }

                    if (vaultNotice != null) {
                        item(key = "vault_notice") {
                            BentoCard(isHighlighted = true, contentPadding = PaddingValues(12.dp)) {
                                Text(text = vaultNotice!!, fontSize = 12.sp, color = ThakkuColors.MutedLavender)
                            }
                        }
                    }

                    // =========================================================================
                    // ACCORDION 1: HYBRID MEMORY CONTROLS
                    // =========================================================================
                    item(key = "accordion_memory") {
                        BentoAccordionCard(
                            title = "Hybrid Memory Controls",
                            subtitle = "${memories.size} isolated records • Owner & Channel Boundaries",
                            icon = Icons.Default.Psychology,
                            badge = "${memories.size}",
                            expanded = memoryExpanded,
                            onToggle = { memoryExpanded = !memoryExpanded },
                            testTag = "vault_accordion_memory"
                        ) {
                            MemoryTierRow(
                                title = "Short-Term Context",
                                subtitle = "Active session conversation buffer for immediate follow-ups",
                                enabled = shortTermEnabled,
                                onToggle = {
                                    shortTermEnabled = it
                                    vaultPrefs.edit().putBoolean("mem_short_term", it).apply()
                                }
                            )
                            MemoryTierRow(
                                title = "Long-Term Owner Memory (${ownerMemories.size})",
                                subtitle = "GLOBAL & LOCAL_ONLY facts (Gmail/SMS strictly owner-only)",
                                enabled = longTermOwnerEnabled,
                                onToggle = {
                                    longTermOwnerEnabled = it
                                    vaultPrefs.edit().putBoolean("mem_long_term_owner", it).apply()
                                }
                            )
                            MemoryTierRow(
                                title = "Task & Operational Memory (${operationalMemories.size})",
                                subtitle = "Schedules & per-contact isolated WhatsApp/Telegram boundaries",
                                enabled = taskOperationalEnabled,
                                onToggle = {
                                    taskOperationalEnabled = it
                                    vaultPrefs.edit().putBoolean("mem_task_operational", it).apply()
                                }
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                GlassButton(
                                    onClick = { showAddMemoryDialog = true },
                                    isPrimary = true,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Add Fact", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = ThakkuColors.MutedLavender)
                                }
                                GlassButton(
                                    onClick = { subView = VaultSubView.FULL_MEMORY },
                                    isPrimary = false,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Inspect All", fontSize = 12.sp, color = ThakkuColors.TitaniumSilver)
                                }
                            }

                            if (memories.isNotEmpty()) {
                                memories.take(3).forEach { mem ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(ThakkuColors.BentoSurfaceElevated)
                                            .border(1.dp, ThakkuColors.BentoBorder, RoundedCornerShape(12.dp))
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = mem.contextBoundary,
                                                style = ChronosTextStyles.dotCardTitle.copy(
                                                    fontSize = 9.sp,
                                                    color = ThakkuColors.MutedLavender
                                                )
                                            )
                                            Text(
                                                text = mem.content,
                                                fontSize = 12.sp,
                                                color = ThakkuColors.TextPrimary,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        IconButton(onClick = { viewModel.deleteMemory(mem.id) }) {
                                            Icon(
                                                imageVector = Icons.Default.DeleteOutline,
                                                contentDescription = "Delete Memory",
                                                tint = ThakkuColors.TitaniumMuted,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // =========================================================================
                    // ACCORDION 2: TASK & APPROVAL HISTORY
                    // =========================================================================
                    item(key = "accordion_history") {
                        BentoAccordionCard(
                            title = "Task & Approval History",
                            subtitle = "${tasks.size} tasks • ${pendingApprovals.size} pending approvals",
                            icon = Icons.Default.History,
                            badge = if (pendingApprovals.isNotEmpty()) "${pendingApprovals.size} PENDING" else "${tasks.size}",
                            expanded = historyExpanded,
                            onToggle = { historyExpanded = !historyExpanded },
                            testTag = "vault_accordion_history"
                        ) {
                            // Pending Approvals inline resolution
                            if (pendingApprovals.isNotEmpty()) {
                                Text(
                                    text = "PENDING SELECTIVE AUTONOMY APPROVALS",
                                    style = ChronosTextStyles.dotCardTitle.copy(color = ThakkuColors.MutedLavender)
                                )
                                pendingApprovals.take(3).forEach { approval ->
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(ThakkuColors.MutedLavenderTint)
                                            .border(1.dp, ThakkuColors.MutedLavenderBorder, RoundedCornerShape(14.dp))
                                            .padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = approval.actionTitle,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = ThakkuColors.TextPrimary
                                        )
                                        Text(
                                            text = approval.consequence,
                                            fontSize = 11.5.sp,
                                            color = ThakkuColors.TitaniumSilver,
                                            lineHeight = 16.sp
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 38.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(ThakkuColors.MutedLavender)
                                                    .clickable { viewModel.approveAction(approval) },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text("Approve", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = ThakkuColors.AmoledBlack)
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 38.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(ThakkuColors.SlateButton)
                                                    .clickable { viewModel.rejectAction(approval) },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text("Deny", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ThakkuColors.TitaniumSilver)
                                            }
                                        }
                                    }
                                }
                            }

                            // Zero-Battery Background Verification (scrubbed to CHRONOS)
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(ThakkuColors.BentoSurfaceElevated)
                                    .border(1.dp, ThakkuColors.BentoBorder, RoundedCornerShape(14.dp))
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "ZERO-BATTERY BACKGROUND VERIFICATION",
                                    style = ChronosTextStyles.dotCardTitle
                                )
                                Text(
                                    text = "Verify background execution even when CHRONOS is closed and swiped away from recent apps.",
                                    fontSize = 11.5.sp,
                                    color = ThakkuColors.TitaniumMuted,
                                    lineHeight = 16.sp
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    GlassButton(
                                        onClick = {
                                            viewModel.scheduleExactBackgroundTask(
                                                "CHRONOS Background Check",
                                                "CHECK_EMAIL",
                                                10L
                                            )
                                            vaultNotice = "Scheduled CHRONOS background verification for +10s."
                                        },
                                        isPrimary = true,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Run +10s Check", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = ThakkuColors.MutedLavender)
                                    }
                                    GlassButton(
                                        onClick = { subView = VaultSubView.FULL_HISTORY },
                                        isPrimary = false,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Full Log", fontSize = 11.5.sp, color = ThakkuColors.TitaniumSilver)
                                    }
                                }
                            }

                            // Recent chronological task & approval entries
                            val recentTasks = tasks.sortedByDescending { it.updatedAt }.take(4)
                            if (recentTasks.isEmpty() && allApprovals.isEmpty()) {
                                Text(
                                    text = "No executed tasks or past approvals logged yet.",
                                    fontSize = 12.sp,
                                    color = ThakkuColors.TitaniumMuted
                                )
                            } else {
                                recentTasks.forEach { task ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(ThakkuColors.BentoSurfaceElevated)
                                            .border(1.dp, ThakkuColors.BentoBorder, RoundedCornerShape(12.dp))
                                            .padding(horizontal = 12.dp, vertical = 9.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = task.title,
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = ThakkuColors.TextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = timeFormat.format(Date(if (task.updatedAt > 0) task.updatedAt else task.createdAt)),
                                                fontSize = 10.5.sp,
                                                color = ThakkuColors.TitaniumMuted
                                            )
                                        }
                                        ChronosStatusPill(
                                            text = task.status.uppercase(),
                                            isHighlight = task.status == "completed",
                                            isAlert = task.status == "rejected"
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // =========================================================================
                    // ACCORDION 3: SYSTEM & PERMISSIONS DIAGNOSTICS
                    // =========================================================================
                    item(key = "accordion_diagnostics") {
                        BentoAccordionCard(
                            title = "System & Permissions Diagnostics",
                            subtitle = "Live runtime health • Android 16 & arm64-v8a",
                            icon = Icons.Default.MonitorHeart,
                            badge = if (notifGranted && smsGranted) "HEALTHY" else "CHECK",
                            expanded = diagnosticsExpanded,
                            onToggle = { diagnosticsExpanded = !diagnosticsExpanded },
                            testTag = "vault_accordion_diagnostics"
                        ) {
                            DiagnosticStatusRow(
                                title = "NotificationListenerService",
                                detail = when {
                                    !notifGranted -> "Permission not granted"
                                    notifConnected -> "Bound & actively monitoring WhatsApp"
                                    else -> "Granted • awaiting OS bind"
                                },
                                badge = if (notifGranted && notifConnected) "ACTIVE" else if (notifGranted) "STANDBY" else "MISSING",
                                isHealthy = notifGranted && notifConnected,
                                isAlert = !notifGranted,
                                onClick = {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        )
                                    }
                                }
                            )

                            DiagnosticStatusRow(
                                title = "RECEIVE_SMS / READ_SMS",
                                detail = if (!sendSmsDeclared) "Read-Only Shield verified (zero SEND_SMS)" else "Warning: SEND_SMS detected",
                                badge = if (smsGranted && !sendSmsDeclared) "READ-ONLY" else "NEEDS PERM",
                                isHealthy = smsGranted && !sendSmsDeclared,
                                isAlert = !smsGranted || sendSmsDeclared
                            )

                            DiagnosticStatusRow(
                                title = "Android Clock Integration",
                                detail = "$activeSchedulesCount active schedules synced with Major Update 05 engine",
                                badge = "READY",
                                isHealthy = true,
                                isAlert = false,
                                onClick = onOpenSchedules
                            )

                            DiagnosticStatusRow(
                                title = "Gmail OAuth Token Validity",
                                detail = gmailAccount ?: "Read-only OAuth not connected",
                                badge = if (gmailStatus == GmailAuthStatus.TOKEN_VALID) "VALID" else gmailStatus.name,
                                isHealthy = gmailStatus == GmailAuthStatus.TOKEN_VALID,
                                isAlert = gmailStatus == GmailAuthStatus.TOKEN_EXPIRED || gmailStatus == GmailAuthStatus.ERROR
                            )

                            DiagnosticStatusRow(
                                title = "TDLib Native (arm64-v8a)",
                                detail = "libtdjni.so: ${personalDiag.tdlibInitStatus.name} • Session: ${personalState.name}",
                                badge = if (tdlibLoaded) "LOADED" else personalDiag.tdlibInitStatus.name,
                                isHealthy = tdlibLoaded,
                                isAlert = !tdlibLoaded,
                                onClick = { viewModel.openTelegramConnectionCentre() }
                            )

                            Spacer(modifier = Modifier.height(2.dp))
                            GlassButton(
                                onClick = { viewModel.openBackgroundDiagnostics() },
                                isPrimary = true,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Open Full Runtime Telemetry",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = ThakkuColors.MutedLavender
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MemoryTierRow(
    title: String,
    subtitle: String,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(ThakkuColors.BentoSurfaceElevated)
            .border(1.dp, ThakkuColors.BentoBorder, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = ThakkuColors.TextPrimary
            )
            Text(
                text = subtitle,
                fontSize = 11.sp,
                color = ThakkuColors.TitaniumMuted,
                lineHeight = 15.sp
            )
        }
        Switch(
            checked = enabled,
            onCheckedChange = onToggle,
            colors = SwitchDefaults.colors(
                checkedThumbColor = ThakkuColors.AmoledBlack,
                checkedTrackColor = ThakkuColors.MutedLavender,
                uncheckedThumbColor = ThakkuColors.TitaniumMuted,
                uncheckedTrackColor = ThakkuColors.BentoSurface
            )
        )
    }
}

@Composable
private fun DiagnosticStatusRow(
    title: String,
    detail: String,
    badge: String,
    isHealthy: Boolean,
    isAlert: Boolean,
    onClick: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .background(ThakkuColors.BentoSurfaceElevated)
            .border(1.dp, ThakkuColors.BentoBorder, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
                text = title,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = ThakkuColors.TextPrimary
            )
            Text(
                text = detail,
                fontSize = 11.sp,
                color = ThakkuColors.TitaniumMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        ChronosStatusPill(
            text = badge,
            isHighlight = isHealthy,
            isAlert = isAlert
        )
    }
}
