package com.thakku.assistant.ui.screens.channels

import android.Manifest
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import com.thakku.assistant.background.BackgroundDiagnosticTracker
import com.thakku.assistant.memory.HybridMemoryManager
import com.thakku.assistant.ui.components.*
import com.thakku.assistant.ui.theme.ChronosTextStyles
import com.thakku.assistant.ui.theme.ThakkuColors
import com.thakku.assistant.viewmodel.ThakkuViewModel
import com.thakku.assistant.workspace.DeviceContact
import com.thakku.assistant.workspace.OwnerMode
import com.thakku.assistant.workspace.WhatsAppNotificationListenerService
import kotlinx.coroutines.launch

/**
 * Channels -> WhatsApp Control Room
 *
 * Wired directly to existing backend flows:
 * - NotificationListenerService status & permission deep-link
 * - OwnerAvailabilityManager segmented selector (AUTO | AVAILABLE | AWAY)
 * - Natural Conversation & Passive Response Engine toggle (passive reply mode, Kerala Manglish parser)
 * - Searchable Contact Auto-Reply Manager with per-contact toggles, manual takeover indicator,
 *   and `bot` / `bot off` / `pm` command status
 * - Per-contact isolated memory viewer & clear action
 */
@Composable
fun WhatsAppControlRoom(
    viewModel: ThakkuViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val contactsManager = viewModel.contactsManager
    val ownerAvailability = viewModel.ownerAvailabilityManager
    val contacts by contactsManager.contacts.collectAsState()
    val isSyncing by contactsManager.isSyncing.collectAsState()
    val isReplyToAll by contactsManager.isReplyToAllEnabled.collectAsState()
    val ownerMode by viewModel.ownerMode.collectAsState()
    val memories by viewModel.memories.collectAsState()

    val diagState by remember { BackgroundDiagnosticTracker.getInstance(context) }.state.collectAsState()
    val hasNotificationAccess = WhatsAppNotificationListenerService.isNotificationAccessGranted(context)
    val isListenerBound = WhatsAppNotificationListenerService.instance != null

    val waPrefs = remember { context.getSharedPreferences("chronos_wa_engine_prefs", Context.MODE_PRIVATE) }
    var passiveEngineEnabled by remember { mutableStateOf(waPrefs.getBoolean("passive_engine_enabled", true)) }
    var searchQuery by remember { mutableStateOf("") }
    var statusNotice by remember { mutableStateOf<String?>(null) }
    var memoryContactSheet by remember { mutableStateOf<DeviceContact?>(null) }

    val contactsPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            scope.launch {
                val synced = contactsManager.syncDeviceContacts()
                statusNotice = "Synced $synced contacts from device."
            }
        } else {
            statusNotice = "READ_CONTACTS permission denied."
        }
    }

    val filteredContacts = remember(contacts, searchQuery) {
        if (searchQuery.isBlank()) contacts
        else contacts.filter {
            it.name.contains(searchQuery, ignoreCase = true) ||
                it.phoneNumber.contains(searchQuery, ignoreCase = true)
        }
    }

    // Per-contact isolated memory viewer modal
    memoryContactSheet?.let { contact ->
        val contactMemories = memories.filter { mem ->
            mem.contextBoundary.equals("WHATSAPP", ignoreCase = true) &&
                (mem.sourceId.equals(contact.name, ignoreCase = true) ||
                    mem.sourceContext.contains(contact.name, ignoreCase = true) ||
                    mem.content.contains(contact.name, ignoreCase = true))
        }
        AlertDialog(
            onDismissRequest = { memoryContactSheet = null },
            containerColor = ThakkuColors.BentoSurface,
            titleContentColor = ThakkuColors.TextPrimary,
            textContentColor = ThakkuColors.TitaniumSilver,
            modifier = Modifier.border(1.dp, ThakkuColors.BentoBorder, RoundedCornerShape(20.dp)),
            title = {
                Text(
                    text = "ISOLATED MEMORY • ${contact.name.uppercase()}",
                    style = ChronosTextStyles.dotSectionHeader.copy(color = ThakkuColors.MutedLavender)
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Boundary: WHATSAPP (strictly isolated from owner Gmail, SMS, and other contacts).",
                        fontSize = 11.5.sp,
                        color = ThakkuColors.TitaniumMuted
                    )
                    if (contactMemories.isEmpty()) {
                        Text(
                            text = "No isolated WhatsApp memory entries stored for ${contact.name}.",
                            fontSize = 12.5.sp,
                            color = ThakkuColors.TextPrimary
                        )
                    } else {
                        contactMemories.take(6).forEach { mem ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(ThakkuColors.BentoSurfaceElevated)
                                    .border(1.dp, ThakkuColors.BentoBorder, RoundedCornerShape(12.dp))
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = mem.content,
                                    fontSize = 12.sp,
                                    color = ThakkuColors.TextPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(onClick = { viewModel.deleteMemory(mem.id) }) {
                                    Icon(
                                        imageVector = Icons.Default.DeleteOutline,
                                        contentDescription = "Delete Memory",
                                        tint = ThakkuColors.CoralRed,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (contactMemories.isNotEmpty()) {
                    TextButton(
                        onClick = {
                            scope.launch {
                                HybridMemoryManager.getInstance(context).deleteMemoriesForSource(contact.name)
                                contactMemories.forEach { viewModel.deleteMemory(it.id) }
                                statusNotice = "Cleared isolated memory for ${contact.name}."
                                memoryContactSheet = null
                            }
                        }
                    ) {
                        Text("Clear All", color = ThakkuColors.CoralRed, fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { memoryContactSheet = null }) {
                    Text("Close", color = ThakkuColors.MutedLavender)
                }
            }
        )
    }

    AtmosphericBackground(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("whatsapp_control_room"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "wa_header") {
                ChronosPageHeader(
                    title = "WhatsApp Control Room",
                    subtitle = "Channels → WhatsApp",
                    onBack = onBack,
                    backTestTag = "wa_room_back"
                )
            }

            // Listener Connection Status Card
            item(key = "wa_listener_status") {
                BentoCard(isHighlighted = hasNotificationAccess && isListenerBound) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "NOTIFICATION LISTENER",
                                style = ChronosTextStyles.dotCardTitle
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = when {
                                    !hasNotificationAccess -> "Notification Access Required"
                                    isListenerBound -> "Connected • Monitoring Background Replies"
                                    else -> "Granted • Waiting for System Rebind"
                                },
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = ThakkuColors.TextPrimary
                            )
                        }
                        ChronosStatusPill(
                            text = if (hasNotificationAccess && isListenerBound) "LIVE" else if (hasNotificationAccess) "STANDBY" else "GRANT",
                            isHighlight = hasNotificationAccess && isListenerBound,
                            isAlert = !hasNotificationAccess
                        )
                    }
                    if (!hasNotificationAccess) {
                        Spacer(modifier = Modifier.height(10.dp))
                        GlassButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                            },
                            isPrimary = true,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Grant Notification Access",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = ThakkuColors.MutedLavender
                            )
                        }
                    }
                }
            }

            // Owner Availability Segmented Pill Selector (AUTO | AVAILABLE | AWAY)
            item(key = "wa_owner_mode") {
                BentoCard {
                    Text(
                        text = "OWNER AVAILABILITY",
                        style = ChronosTextStyles.dotCardTitle
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = when (ownerMode) {
                            OwnerMode.AUTO -> "AUTO: CHRONOS replies only while you are inactive."
                            OwnerMode.AVAILABLE -> "AVAILABLE: CHRONOS stays silent while you handle chats."
                            OwnerMode.AWAY -> "AWAY: Passive Response Engine active for enabled contacts."
                        },
                        fontSize = 12.sp,
                        color = ThakkuColors.TitaniumMuted
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    ChronosSegmentedControl(
                        options = listOf(
                            Triple(OwnerMode.AUTO, "AUTO", 0),
                            Triple(OwnerMode.AVAILABLE, "AVAILABLE", 0),
                            Triple(OwnerMode.AWAY, "AWAY", 0)
                        ),
                        selected = ownerMode,
                        onSelect = { mode ->
                            ownerAvailability.setMode(mode)
                            statusNotice = "Owner availability set to ${mode.name}."
                        },
                        modifier = Modifier.testTag("wa_owner_mode_selector")
                    )
                }
            }

            // Natural Conversation & Passive Response Engine Card
            item(key = "wa_passive_engine") {
                BentoCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "PASSIVE RESPONSE ENGINE",
                                style = ChronosTextStyles.dotCardTitle.copy(color = ThakkuColors.MutedLavender)
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = "Natural Conversation & Kerala Manglish Parser",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = ThakkuColors.TextPrimary
                            )
                            Text(
                                text = "Supports passive replies, anti-repetition debounce, and live `bot`, `bot off`, and `pm` contact commands.",
                                fontSize = 11.5.sp,
                                color = ThakkuColors.TitaniumMuted,
                                lineHeight = 16.sp
                            )
                        }
                        Switch(
                            checked = passiveEngineEnabled,
                            onCheckedChange = { enabled ->
                                passiveEngineEnabled = enabled
                                waPrefs.edit().putBoolean("passive_engine_enabled", enabled).apply()
                                if (!enabled) contactsManager.setAutoReplyToAll(false)
                            },
                            modifier = Modifier.testTag("wa_passive_engine_switch"),
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = ThakkuColors.AmoledBlack,
                                checkedTrackColor = ThakkuColors.MutedLavender,
                                uncheckedThumbColor = ThakkuColors.TitaniumMuted,
                                uncheckedTrackColor = ThakkuColors.BentoSurfaceElevated
                            )
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    GlassDivider()
                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Auto-Reply to All Unknown/Saved Contacts",
                            fontSize = 12.sp,
                            color = ThakkuColors.TitaniumSilver,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = isReplyToAll,
                            onCheckedChange = { contactsManager.setAutoReplyToAll(it) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = ThakkuColors.AmoledBlack,
                                checkedTrackColor = ThakkuColors.MutedLavender
                            )
                        )
                    }
                }
            }

            if (statusNotice != null) {
                item(key = "wa_notice") {
                    BentoCard(isHighlighted = true, contentPadding = PaddingValues(12.dp)) {
                        Text(
                            text = statusNotice!!,
                            fontSize = 12.sp,
                            color = ThakkuColors.MutedLavender
                        )
                    }
                }
            }

            // Searchable Contact Auto-Reply Manager Header
            item(key = "wa_contacts_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "CONTACT AUTO-REPLY MANAGER (${filteredContacts.size})",
                        style = ChronosTextStyles.dotSectionHeader.copy(fontSize = 11.5.sp)
                    )
                    Text(
                        text = if (isSyncing) "Syncing..." else "Sync Device",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = ThakkuColors.MutedLavender,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(enabled = !isSyncing) {
                                if (contactsManager.hasContactsPermission()) {
                                    scope.launch {
                                        val synced = contactsManager.syncDeviceContacts()
                                        statusNotice = "Synced $synced device contacts."
                                    }
                                } else {
                                    contactsPermLauncher.launch(Manifest.permission.READ_CONTACTS)
                                }
                            }
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    )
                }
            }

            item(key = "wa_contact_search") {
                GlassTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = "Search contacts by name or number...",
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            tint = ThakkuColors.TitaniumMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("wa_contact_search_input")
                )
            }

            items(filteredContacts, key = { it.id }) { contact ->
                val isTakenOver = ownerAvailability.isConversationTakenOverByOwner(contact.name)
                val cmdStatus = when {
                    isTakenOver -> "MANUAL TAKEOVER"
                    contact.isPersonalChatActive -> "PM / SILENT"
                    contact.isAutoReplyEnabled -> "BOT ACTIVE"
                    else -> "BOT OFF"
                }
                val isCmdHighlighted = contact.isAutoReplyEnabled && !contact.isPersonalChatActive && !isTakenOver

                BentoCard(contentPadding = PaddingValues(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = contact.name,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = ThakkuColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = contact.phoneNumber,
                                fontSize = 11.5.sp,
                                color = ThakkuColors.TitaniumMuted
                            )
                        }
                        ChronosStatusPill(
                            text = cmdStatus,
                            isHighlight = isCmdHighlighted,
                            isAlert = isTakenOver
                        )
                        Switch(
                            checked = contact.isAutoReplyEnabled,
                            onCheckedChange = { contactsManager.toggleContactAutoReply(contact.id) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = ThakkuColors.AmoledBlack,
                                checkedTrackColor = ThakkuColors.MutedLavender,
                                uncheckedThumbColor = ThakkuColors.TitaniumMuted,
                                uncheckedTrackColor = ThakkuColors.BentoSurfaceElevated
                            )
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Toggle PM / Bot Resume
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(ThakkuColors.BentoSurfaceElevated)
                                .border(1.dp, ThakkuColors.BentoBorder, RoundedCornerShape(10.dp))
                                .clickable {
                                    if (isTakenOver) {
                                        ownerAvailability.resumeConversationByOwner(contact.name)
                                        statusNotice = "Cleared manual takeover for ${contact.name}."
                                    } else {
                                        val nextPm = !contact.isPersonalChatActive
                                        contactsManager.setPersonalChatMode(contact.id, nextPm, "Owner toggled in Control Room")
                                        statusNotice = if (nextPm) "PM silent mode active for ${contact.name}."
                                        else "Resumed CHRONOS bot for ${contact.name}."
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = when {
                                    isTakenOver -> "Resume Bot"
                                    contact.isPersonalChatActive -> "Exit PM Mode"
                                    else -> "Set PM Silent"
                                },
                                fontSize = 11.sp,
                                color = ThakkuColors.TitaniumSilver,
                                fontWeight = FontWeight.Medium
                            )
                        }

                        // Isolated Memory Viewer / Clear
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(ThakkuColors.MutedLavenderTint)
                                .border(1.dp, ThakkuColors.MutedLavenderBorder, RoundedCornerShape(10.dp))
                                .clickable { memoryContactSheet = contact }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "Isolated Memory",
                                fontSize = 11.sp,
                                color = ThakkuColors.MutedLavender,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }
    }
}
