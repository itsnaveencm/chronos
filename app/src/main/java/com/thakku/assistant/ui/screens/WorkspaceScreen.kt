package com.thakku.assistant.ui.screens

import android.Manifest
import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import com.thakku.assistant.ui.components.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thakku.assistant.ui.theme.ThakkuColors
import com.thakku.assistant.viewmodel.ThakkuViewModel
import com.thakku.assistant.workspace.*
import kotlinx.coroutines.launch

import androidx.activity.compose.BackHandler
import com.thakku.assistant.telegram.bot.BotConnectionState
import com.thakku.assistant.telegram.bot.TelegramBotManager
import com.thakku.assistant.telegram.personal.PersonalAuthState
import com.thakku.assistant.telegram.personal.TelegramPersonalManager
import com.thakku.assistant.ui.screens.settings.TelegramConnectionCentreScreen

enum class WorkspaceSection {
    HUB,
    CONTACTS, WHATSAPP, TELEGRAM, GMAIL, SMS,
    MEMORY, AUTONOMY_RULES,
    MAPS, TASKS, CALENDAR, SHEETS, KEEP
}

@Composable
fun WorkspaceScreen(
    viewModel: ThakkuViewModel,
    initialSection: WorkspaceSection = WorkspaceSection.HUB,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val workspace = viewModel.workspaceManager
    val autoResponder = viewModel.autoResponderManager
    val contactsManager = viewModel.contactsManager
    val userProfile by workspace.userProfile.collectAsState()
    val tasks by workspace.tasks.collectAsState()
    val gmailManager = viewModel.gmailManager
    val gmailAuthStatus by gmailManager.authStatus.collectAsState()
    val gmailAccountEmail by gmailManager.accountEmail.collectAsState()
    val emails by gmailManager.emails.collectAsState()
    val isSyncingGmail by gmailManager.isSyncing.collectAsState()
    val gmailLastError by gmailManager.lastSyncError.collectAsState()
    val pendingGmailConsent by gmailManager.pendingConsentIntent.collectAsState()

    val smsEngine = viewModel.smsReminderEngine
    val smsAutonomyLevel by smsEngine.autonomyLevel.collectAsState()
    val readOnlySmsList by smsEngine.recentSms.collectAsState()
    val smsEngineLastStatus by smsEngine.lastStatus.collectAsState()
    var smsPermissionsGranted by remember { mutableStateOf(smsEngine.hasReadOnlySmsPermissions()) }

    val events by workspace.events.collectAsState()
    val sheets by workspace.spreadsheets.collectAsState()
    val notes by workspace.notes.collectAsState()
    val whatsAppList by autoResponder.whatsAppMessages.collectAsState()
    val smsList by autoResponder.smsMessages.collectAsState()
    val autoReplyRules by autoResponder.rules.collectAsState()
    val contacts by contactsManager.contacts.collectAsState()
    val isSyncingContacts by contactsManager.isSyncing.collectAsState()
    val isReplyToAllEnabled by contactsManager.isReplyToAllEnabled.collectAsState()
    val ownerMode by viewModel.ownerMode.collectAsState()
    val remindersList by viewModel.reminders.collectAsState()

    var syncStatusBanner by remember { mutableStateOf<String?>(null) }

    val gmailConsentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            coroutineScope.launch {
                val res = gmailManager.handleConsentActivityResult(result.data)
                syncStatusBanner = if (res.isSuccess) {
                    "Gmail connected (${res.getOrNull()?.size ?: 0} messages synced)."
                } else {
                    res.exceptionOrNull()?.message ?: "Gmail authorization failed."
                }
            }
        } else {
            gmailManager.consumePendingConsentIntent()
            syncStatusBanner = "Gmail OAuth consent cancelled."
        }
    }

    LaunchedEffect(pendingGmailConsent) {
        val intent = pendingGmailConsent
        if (intent != null) {
            runCatching {
                gmailConsentLauncher.launch(IntentSenderRequest.Builder(intent.intentSender).build())
            }.onFailure {
                gmailManager.consumePendingConsentIntent()
                syncStatusBanner = "Unable to launch Google OAuth consent screen."
            }
        }
    }

    val smsPermissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        smsPermissionsGranted = (grants[Manifest.permission.RECEIVE_SMS] == true || smsEngine.hasReceiveSmsPermission()) &&
            (grants[Manifest.permission.READ_SMS] == true || smsEngine.hasReadSmsPermission())
        smsEngine.refreshDiagnostics()
        if (smsPermissionsGranted) {
            coroutineScope.launch {
                smsEngine.refreshRecentInboxSms()
                syncStatusBanner = "Read-Only SMS listener enabled (RECEIVE_SMS + READ_SMS)."
            }
        } else {
            syncStatusBanner = "Read-Only SMS permissions were denied."
        }
    }

    val contactsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            coroutineScope.launch {
                val count = contactsManager.syncDeviceContacts()
                syncStatusBanner = if (count > 0) "Synced $count contacts from phone address book!" else "Device contacts synchronized."
            }
        } else {
            syncStatusBanner = "Permission denied. Using active contact list."
        }
    }

    var activeSection by remember(initialSection) { mutableStateOf(initialSection) }
    val memoriesList by viewModel.memories.collectAsState()
    val botManager = remember { TelegramBotManager.getInstance(context) }
    val botState by botManager.connectionState.collectAsState()
    val personalManager = remember { TelegramPersonalManager.getInstance(context) }
    val personalState by personalManager.authState.collectAsState()

    BackHandler(enabled = activeSection != WorkspaceSection.HUB) {
        activeSection = WorkspaceSection.HUB
    }

    // Detail Popups
    var selectedEmailForDetail by remember { mutableStateOf<GmailItem?>(null) }
    var selectedWhatsAppForDetail by remember { mutableStateOf<WhatsAppMessageItem?>(null) }
    var selectedSmsForDetail by remember { mutableStateOf<SmsMessageItem?>(null) }

    // Dialog states
    var showAddTaskDialog by remember { mutableStateOf(false) }
    var newTaskTitle by remember { mutableStateOf("") }
    var newTaskNotes by remember { mutableStateOf("") }

    var showComposeEmailDialog by remember { mutableStateOf(false) }
    var emailTo by remember { mutableStateOf("") }
    var emailSubject by remember { mutableStateOf("") }
    var emailBody by remember { mutableStateOf("") }

    var showAddRuleDialog by remember { mutableStateOf(false) }
    var ruleApp by remember { mutableStateOf("WhatsApp") }
    var ruleContact by remember { mutableStateOf("") }
    var ruleKeyword by remember { mutableStateOf("") }
    var ruleReply by remember { mutableStateOf("") }

    var testSimulationResult by remember { mutableStateOf<String?>(null) }
    var simulatedSender by remember { mutableStateOf("Mom") }
    var simulatedMessage by remember { mutableStateOf("Are you in the library?") }
    var isSimulating by remember { mutableStateOf(false) }

    var contactSearchQuery by remember { mutableStateOf("") }
    var contactFilterMode by remember { mutableStateOf("ALL") } // "ALL", "AUTHORIZED", "MUTED"
    var showAddContactDialog by remember { mutableStateOf(false) }
    var newContactName by remember { mutableStateOf("") }
    var newContactPhone by remember { mutableStateOf("") }
    var newContactTone by remember { mutableStateOf("Friendly and polite personal assistant") }

    var editingContactForTone by remember { mutableStateOf<DeviceContact?>(null) }
    var editedToneText by remember { mutableStateOf("") }

    var showEditOwnerDialog by remember { mutableStateOf(false) }
    var editOwnerNameInput by remember { mutableStateOf(contactsManager.getOwnerName()) }

    if (showAddContactDialog) {
        AlertDialog(
            onDismissRequest = { showAddContactDialog = false },
            title = { Text("Add Contact for Auto-Reply") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Add a contact and specify custom AI instructions for Thakku when replying.", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = newContactName,
                        onValueChange = { newContactName = it },
                        label = { Text("Contact Name *") },
                        placeholder = { Text("e.g. Alex, Mentor, Dad") },
                        modifier = Modifier.fillMaxWidth().testTag("add_contact_name_input"),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = newContactPhone,
                        onValueChange = { newContactPhone = it },
                        label = { Text("Phone Number") },
                        placeholder = { Text("e.g. +91 98765 00000") },
                        modifier = Modifier.fillMaxWidth().testTag("add_contact_phone_input"),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = newContactTone,
                        onValueChange = { newContactTone = it },
                        label = { Text("Custom Persona / Response Tone") },
                        placeholder = { Text("e.g. In exam hall, will call back after 5 PM") },
                        modifier = Modifier.fillMaxWidth().testTag("add_contact_tone_input"),
                        minLines = 2
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newContactName.isNotBlank()) {
                            contactsManager.addManualContact(newContactName, newContactPhone, newContactTone)
                            showAddContactDialog = false
                            newContactName = ""
                            newContactPhone = ""
                            newContactTone = "Friendly and polite personal assistant"
                            syncStatusBanner = "Contact added and auto-reply authorized!"
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0x33FFFFFF)),
                    modifier = Modifier.testTag("confirm_add_contact_button")
                ) {
                    Text("Add & Authorize", color = ThakkuColors.FrostedWhite)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddContactDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (editingContactForTone != null) {
        AlertDialog(
            onDismissRequest = { editingContactForTone = null },
            title = { Text("Customize Tone for ${editingContactForTone?.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Set custom AI instructions or tone for Thakku when generating auto-replies for this contact:", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = editedToneText,
                        onValueChange = { editedToneText = it },
                        label = { Text("Persona / Context Instructions") },
                        placeholder = { Text("e.g. Studying for finals, polite and brief") },
                        modifier = Modifier.fillMaxWidth().testTag("edit_tone_input"),
                        minLines = 3
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        editingContactForTone?.let {
                            contactsManager.updateContactTone(it.id, editedToneText)
                            syncStatusBanner = "Updated auto-reply persona for ${it.name}!"
                        }
                        editingContactForTone = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0x33FFFFFF)),
                    modifier = Modifier.testTag("save_tone_button")
                ) {
                    Text("Save Tone", color = ThakkuColors.FrostedWhite)
                }
            },
            dismissButton = {
                TextButton(onClick = { editingContactForTone = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showEditOwnerDialog) {
        AlertDialog(
            onDismissRequest = { showEditOwnerDialog = false },
            title = { Text("Edit Assistant Owner Name") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Thakku introduces himself to your WhatsApp contacts as your personal assistant. Customize how your name appears to them in chats:",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = editOwnerNameInput,
                        onValueChange = { editOwnerNameInput = it },
                        label = { Text("Your Name (Owner)") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("edit_owner_name_input"),
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (editOwnerNameInput.isNotBlank()) {
                            contactsManager.setOwnerName(editOwnerNameInput.trim())
                            syncStatusBanner = "Updated assistant owner name to '${editOwnerNameInput.trim()}'!"
                        }
                        showEditOwnerDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0x33FFFFFF)),
                    modifier = Modifier.testTag("confirm_save_owner_name_btn")
                ) {
                    Text("Save Name", color = ThakkuColors.FrostedWhite)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditOwnerDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Gmail Full Detail Modal
    GmailDetailModal(
        email = selectedEmailForDetail,
        onDismiss = { selectedEmailForDetail = null },
        onSendReply = { reply ->
            workspace.sendEmail(selectedEmailForDetail?.senderEmail ?: "", "Re: ${selectedEmailForDetail?.subject}", reply)
        }
    )

    // WhatsApp Full Detail Modal
    WhatsAppDetailModal(
        message = selectedWhatsAppForDetail,
        contactsManager = contactsManager,
        autoResponder = autoResponder,
        onDismiss = { selectedWhatsAppForDetail = null }
    )

    // SMS Full Detail Modal
    SmsDetailModal(
        sms = selectedSmsForDetail,
        onDismiss = { selectedSmsForDetail = null },
        onSendReply = { reply ->
            selectedSmsForDetail?.let {
                autoResponder.sendSmsReply(it.id, reply)
            }
        }
    )

    // Setup Auto-Responder Rule Dialog
    if (showAddRuleDialog) {
        AlertDialog(
            onDismissRequest = { showAddRuleDialog = false },
            title = { Text("New Auto-Responder Rule") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Target App:", style = MaterialTheme.typography.labelSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("WhatsApp", "Gmail", "SMS").forEach { app ->
                            FilterChip(
                                selected = ruleApp == app,
                                onClick = { ruleApp = app },
                                label = { Text(app, fontSize = 11.sp) }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = ruleContact,
                        onValueChange = { ruleContact = it },
                        label = { Text("Contact / Sender Filter") },
                        placeholder = { Text("e.g. Mom, Study Group, Prof") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = ruleKeyword,
                        onValueChange = { ruleKeyword = it },
                        label = { Text("Trigger Keyword in Message") },
                        placeholder = { Text("e.g. where are you, notes, submission") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = ruleReply,
                        onValueChange = { ruleReply = it },
                        label = { Text("Automated Reply to Send") },
                        placeholder = { Text("e.g. In library studying with Thakku, will call soon!") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (ruleContact.isNotBlank() && ruleKeyword.isNotBlank() && ruleReply.isNotBlank()) {
                            autoResponder.addRule(ruleApp, ruleContact, ruleKeyword, ruleReply)
                            showAddRuleDialog = false
                            ruleContact = ""
                            ruleKeyword = ""
                            ruleReply = ""
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0x33FFFFFF))
                ) { Text("Save Rule", color = ThakkuColors.FrostedWhite) }
            },
            dismissButton = {
                TextButton(onClick = { showAddRuleDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Add Task Dialog
    if (showAddTaskDialog) {
        AlertDialog(
            onDismissRequest = { showAddTaskDialog = false },
            title = { Text("New Google Task") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newTaskTitle,
                        onValueChange = { newTaskTitle = it },
                        label = { Text("Task Title") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newTaskNotes,
                        onValueChange = { newTaskNotes = it },
                        label = { Text("Notes / Details") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newTaskTitle.isNotBlank()) {
                            workspace.addTask(newTaskTitle, newTaskNotes, "Today")
                            showAddTaskDialog = false
                            newTaskTitle = ""
                            newTaskNotes = ""
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0x33FFFFFF))
                ) { Text("Create Task", color = ThakkuColors.FrostedWhite) }
            },
            dismissButton = {
                TextButton(onClick = { showAddTaskDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Compose Email Dialog
    if (showComposeEmailDialog) {
        AlertDialog(
            onDismissRequest = { showComposeEmailDialog = false },
            title = { Text("Compose Gmail") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = emailTo,
                        onValueChange = { emailTo = it },
                        label = { Text("To") },
                        placeholder = { Text("colleague@example.com") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = emailSubject,
                        onValueChange = { emailSubject = it },
                        label = { Text("Subject") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = emailBody,
                        onValueChange = { emailBody = it },
                        label = { Text("Body") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 3
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (emailSubject.isNotBlank()) {
                            workspace.sendEmail(emailTo, emailSubject, emailBody)
                            showComposeEmailDialog = false
                            emailTo = ""
                            emailSubject = ""
                            emailBody = ""
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0x33FFFFFF))
                ) { Text("Send", color = ThakkuColors.FrostedWhite) }
            },
            dismissButton = {
                TextButton(onClick = { showComposeEmailDialog = false }) { Text("Cancel") }
            }
        )
    }

    AtmosphericBackground(modifier = modifier) {
        if (activeSection == WorkspaceSection.TELEGRAM) {
            TelegramConnectionCentreScreen(
                viewModel = viewModel,
                onNavigateBack = { activeSection = WorkspaceSection.HUB },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                if (activeSection != WorkspaceSection.HUB) {
                    val sectionTitle = when (activeSection) {
                        WorkspaceSection.CONTACTS -> "Contact Auto-Reply Manager"
                        WorkspaceSection.WHATSAPP -> "WhatsApp AI Assistant"
                        WorkspaceSection.GMAIL -> "Gmail Inbox"
                        WorkspaceSection.SMS -> "SMS Messages"
                        WorkspaceSection.MEMORY -> "Temporal Memory Vault"
                        WorkspaceSection.AUTONOMY_RULES -> "AI & Autonomy Rules"
                        WorkspaceSection.MAPS -> "Maps & Navigation"
                        WorkspaceSection.TASKS -> "Google Tasks Lists"
                        WorkspaceSection.CALENDAR -> "Calendar & Agenda"
                        WorkspaceSection.SHEETS -> "Drive & Sheets"
                        WorkspaceSection.KEEP -> "Keep Notes"
                        else -> "Workspace"
                    }
                    ChronosPageHeader(
                        title = sectionTitle,
                        subtitle = "Workspace",
                        onBack = { activeSection = WorkspaceSection.HUB },
                        backTestTag = "workspace_detail_back"
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                }

                // Section Content
                when (activeSection) {
                    WorkspaceSection.HUB -> {
                        val tgBadge = when {
                            botState == BotConnectionState.CONNECTED || personalState == PersonalAuthState.READY -> "Connected"
                            personalManager.hasSavedTdLibCredentials() || botManager.hasConfiguredToken() -> "Configured"
                            else -> "Setup"
                        }
                        val waAccess = WhatsAppNotificationListenerService.isNotificationAccessGranted(context)
                        val waConnected = waAccess && WhatsAppNotificationListenerService.instance != null

                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("workspace_hub_list"),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(bottom = 92.dp)
                        ) {
                            item {
                                ChronosPageHeader(
                                    title = "Workspace",
                                    subtitle = "COMMUNICATIONS • INTELLIGENCE • PRODUCTIVITY"
                                )
                            }

                            // User Profile & Google Account Frosted Card
                            item {
                                GlassCard(
                                    shape = RoundedCornerShape(20.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .padding(12.dp)
                                            .fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(38.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(0x33FFFFFF))
                                                    .border(1.dp, Color(0x66FFFFFF), CircleShape),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    userProfile.name.take(1).uppercase(),
                                                    color = ThakkuColors.FrostedWhite,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 17.sp
                                                )
                                            }
                                            Column {
                                                Text(userProfile.name, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyLarge, color = ThakkuColors.TextPrimary)
                                                Text(userProfile.email, style = MaterialTheme.typography.bodySmall.copy(color = ThakkuColors.TextMuted))
                                            }
                                        }

                                        GlassButton(
                                            onClick = { workspace.toggleGoogleSignIn() },
                                            isPrimary = userProfile.isSignedIn,
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (userProfile.isSignedIn) Icons.Default.CheckCircle else Icons.Default.AccountCircle,
                                                contentDescription = null,
                                                tint = if (userProfile.isSignedIn) ThakkuColors.FrostedWhite else ThakkuColors.TextMuted,
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = if (userProfile.isSignedIn) "Connected" else "Sign In",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (userProfile.isSignedIn) ThakkuColors.TextPrimary else ThakkuColors.TextMuted,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }
                            }

                            // 1. COMMUNICATIONS
                            item {
                                Spacer(modifier = Modifier.height(2.dp))
                                ChronosSectionHeader(title = "Communications")
                            }
                            item {
                                ChronosHubRow(
                                    title = "WhatsApp AI Assistant",
                                    subtitle = "Background notification listener, availability mode & reply simulator",
                                    icon = Icons.Default.Chat,
                                    badge = if (waConnected) "Active" else if (waAccess) "Rebind" else "Grant Access",
                                    isHighlighted = waConnected,
                                    isAlert = !waAccess,
                                    testTag = "ws_tile_whatsapp",
                                    onClick = { activeSection = WorkspaceSection.WHATSAPP }
                                )
                            }
                            item {
                                ChronosHubRow(
                                    title = "Telegram Connection Centre",
                                    subtitle = "Official Bot API & Personal TDLib channels, permissions & policy",
                                    icon = Icons.Default.Send,
                                    badge = tgBadge,
                                    isHighlighted = botState == BotConnectionState.CONNECTED || personalState == PersonalAuthState.READY,
                                    testTag = "ws_tile_telegram",
                                    onClick = { activeSection = WorkspaceSection.TELEGRAM }
                                )
                            }
                            item {
                                ChronosHubRow(
                                    title = "Gmail",
                                    subtitle = if (gmailAccountEmail != null) {
                                        "$gmailAccountEmail • ${emails.count { it.isUnread }} unread (read-only)"
                                    } else {
                                        "Connect Google OAuth (gmail.readonly) for private owner inbox"
                                    },
                                    icon = Icons.Default.Email,
                                    badge = when {
                                        emails.any { it.isUnread } -> "${emails.count { it.isUnread }} Unread"
                                        gmailAuthStatus == com.thakku.assistant.gmail.GmailAuthStatus.TOKEN_VALID -> "Synced"
                                        else -> "Connect"
                                    },
                                    isHighlighted = gmailAuthStatus == com.thakku.assistant.gmail.GmailAuthStatus.TOKEN_VALID,
                                    testTag = "ws_tile_gmail",
                                    onClick = { activeSection = WorkspaceSection.GMAIL }
                                )
                            }
                            item {
                                ChronosHubRow(
                                    title = "SMS Messages",
                                    subtitle = "Read-only SMS reminder listener • ${smsAutonomyLevel.label}",
                                    icon = Icons.Default.Sms,
                                    badge = if (smsPermissionsGranted) "Read-Only" else "Setup",
                                    isHighlighted = smsPermissionsGranted,
                                    testTag = "ws_tile_sms",
                                    onClick = { activeSection = WorkspaceSection.SMS }
                                )
                            }

                            // 2. CONTACTS
                            item {
                                Spacer(modifier = Modifier.height(2.dp))
                                ChronosSectionHeader(title = "Contacts")
                            }
                            item {
                                ChronosHubRow(
                                    title = "Contact Auto-Reply Manager",
                                    subtitle = "Sync phone address book & authorize contacts for AI vs personal mode",
                                    icon = Icons.Default.People,
                                    badge = "${contacts.count { it.isAutoReplyEnabled }}/${contacts.size}",
                                    isHighlighted = contacts.any { it.isAutoReplyEnabled },
                                    testTag = "ws_tile_contacts",
                                    onClick = { activeSection = WorkspaceSection.CONTACTS }
                                )
                            }

                            // 3. INTELLIGENCE
                            item {
                                Spacer(modifier = Modifier.height(2.dp))
                                ChronosSectionHeader(title = "Intelligence")
                            }
                            item {
                                ChronosHubRow(
                                    title = "Memory Vault",
                                    subtitle = "Long-term context isolated by Global, WhatsApp & Telegram boundaries",
                                    icon = Icons.Default.Psychology,
                                    badge = "${memoriesList.size} Facts",
                                    testTag = "ws_tile_memory",
                                    onClick = { activeSection = WorkspaceSection.MEMORY }
                                )
                            }
                            item {
                                ChronosHubRow(
                                    title = "AI & Autonomy Rules",
                                    subtitle = "Custom keyword triggers & Owner Availability (${ownerMode.name})",
                                    icon = Icons.Default.AutoAwesome,
                                    badge = "${autoReplyRules.size} Rules",
                                    testTag = "ws_tile_autonomy",
                                    onClick = { activeSection = WorkspaceSection.AUTONOMY_RULES }
                                )
                            }

                            // 4. PRODUCTIVITY
                            item {
                                Spacer(modifier = Modifier.height(2.dp))
                                ChronosSectionHeader(title = "Productivity")
                            }
                            item {
                                ChronosHubRow(
                                    title = "Maps & Navigation",
                                    subtitle = "Places, EV stations & local route discovery",
                                    icon = Icons.Default.Map,
                                    testTag = "ws_tile_maps",
                                    onClick = { activeSection = WorkspaceSection.MAPS }
                                )
                            }
                            item {
                                ChronosHubRow(
                                    title = "Calendar & Agenda",
                                    subtitle = "Upcoming meetings, events & schedule blocks",
                                    icon = Icons.Default.CalendarMonth,
                                    badge = "${events.size}",
                                    testTag = "ws_tile_calendar",
                                    onClick = { activeSection = WorkspaceSection.CALENDAR }
                                )
                            }
                            item {
                                ChronosHubRow(
                                    title = "Keep Notes & Checklists",
                                    subtitle = "Quick thoughts, checklists & study notes",
                                    icon = Icons.Default.NoteAlt,
                                    badge = "${notes.size}",
                                    testTag = "ws_tile_keep",
                                    onClick = { activeSection = WorkspaceSection.KEEP }
                                )
                            }
                            item {
                                ChronosHubRow(
                                    title = "Drive & Sheets",
                                    subtitle = "Structured sheets & workspace tables",
                                    icon = Icons.Default.TableChart,
                                    badge = "${sheets.size}",
                                    testTag = "ws_tile_sheets",
                                    onClick = { activeSection = WorkspaceSection.SHEETS }
                                )
                            }
                            item {
                                ChronosHubRow(
                                    title = "Quick Lists (Google Tasks)",
                                    subtitle = "${tasks.count { !it.isCompleted }} pending checklist items",
                                    icon = Icons.Default.CheckBox,
                                    badge = "${tasks.count { !it.isCompleted }} Open",
                                    testTag = "ws_tile_tasks",
                                    onClick = { activeSection = WorkspaceSection.TASKS }
                                )
                            }
                        }
                    }

                    WorkspaceSection.MEMORY -> {
                        MemoryScreen(
                            viewModel = viewModel,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    WorkspaceSection.MAPS -> {
                        MapsScreen(
                            viewModel = viewModel,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    WorkspaceSection.AUTONOMY_RULES -> {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 84.dp)
                        ) {
                            item {
                                GlassCard(shape = RoundedCornerShape(16.dp)) {
                                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text("Owner Availability Mode", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = ThakkuColors.TextPrimary)
                                        Text("Active: ${ownerMode.name}", fontSize = 12.sp, color = ThakkuColors.SilverAccent)
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            com.thakku.assistant.workspace.OwnerMode.values().forEach { mode ->
                                                val isSelected = ownerMode == mode
                                                FilterChip(
                                                    selected = isSelected,
                                                    onClick = { viewModel.setOwnerMode(mode) },
                                                    label = { Text(mode.name, fontSize = 11.sp, maxLines = 1, softWrap = false) },
                                                    colors = FilterChipDefaults.filterChipColors(
                                                        selectedContainerColor = Color(0x4DFFFFFF),
                                                        selectedLabelColor = Color.White
                                                    ),
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            item {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    ChronosSectionHeader(title = "Keyword Auto-Reply Rules (${autoReplyRules.size})")
                                    GlassButton(onClick = { showAddRuleDialog = true }, isPrimary = true) {
                                        Icon(Icons.Default.Add, contentDescription = null, tint = ThakkuColors.FrostedWhite, modifier = Modifier.size(15.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Add Rule", fontSize = 11.sp, color = ThakkuColors.TextPrimary, maxLines = 1, softWrap = false)
                                    }
                                }
                            }
                            if (autoReplyRules.isEmpty()) {
                                item {
                                    ChronosEmptyState(
                                        icon = Icons.Default.Rule,
                                        title = "No Keyword Rules Yet",
                                        subtitle = "Add keyword triggers for WhatsApp, Gmail, or SMS."
                                    )
                                }
                            } else {
                                items(autoReplyRules, key = { it.id }) { rule ->
                                    GlassCard(shape = RoundedCornerShape(14.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text("${rule.targetApp} • ${rule.contactFilter}", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = ThakkuColors.TextPrimary)
                                                Text("Keyword: \"${rule.triggerKeyword}\"", fontSize = 11.5.sp, color = ThakkuColors.SilverAccent)
                                                Text("Reply: ${rule.replyText}", fontSize = 11.sp, color = ThakkuColors.TextMuted)
                                            }
                                            IconButton(onClick = { autoResponder.deleteRule(rule.id) }) {
                                                Icon(Icons.Default.DeleteOutline, contentDescription = "Delete Rule", tint = ThakkuColors.CoralRed)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    WorkspaceSection.CONTACTS -> {
                val filteredContacts = remember(contacts, contactSearchQuery, contactFilterMode) {
                    contacts.filter { contact ->
                        val matchesSearch = contactSearchQuery.isBlank() ||
                                contact.name.contains(contactSearchQuery, ignoreCase = true) ||
                                contact.phoneNumber.contains(contactSearchQuery)
                        val matchesFilter = when (contactFilterMode) {
                            "AUTHORIZED" -> contact.isAutoReplyEnabled
                            "MUTED" -> !contact.isAutoReplyEnabled
                            else -> true
                        }
                        matchesSearch && matchesFilter
                    }
                }

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    // Header Banner with Metrics
                    item {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(
                                            "Contact Auto-Reply Manager",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 15.sp,
                                            color = ThakkuColors.FrostedWhite
                                        )
                                        Text(
                                            "Sync device contacts & authorize who receives Gemini replies",
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }

                                    Button(
                                        onClick = {
                                            contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                                            coroutineScope.launch {
                                                val count = contactsManager.syncDeviceContacts()
                                                syncStatusBanner = if (count > 0) "Synced $count contacts from phone address book!" else "Device contacts checked."
                                            }
                                        },
                                        enabled = !isSyncingContacts,
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0x33FFFFFF)),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                        modifier = Modifier.testTag("sync_device_contacts_btn")
                                    ) {
                                        if (isSyncingContacts) {
                                            CircularProgressIndicator(modifier = Modifier.size(13.dp), color = Color.White, strokeWidth = 2.dp)
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Syncing...", fontSize = 11.sp)
                                        } else {
                                            Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(14.dp), tint = ThakkuColors.FrostedWhite)
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Sync Phone", fontSize = 11.sp, color = ThakkuColors.FrostedWhite)
                                        }
                                    }
                                }

                                // 3 Metric Stat Badges
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(8.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Text("${contacts.size}", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                            Text("Total", fontSize = 10.sp, color = MaterialTheme.colorScheme.outline)
                                        }
                                    }

                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = Color(0x26FFFFFF),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(8.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Text("${contacts.count { it.isAutoReplyEnabled }}", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = ThakkuColors.FrostedWhite)
                                            Text("Authorized", fontSize = 10.sp, color = ThakkuColors.SilverAccent)
                                        }
                                    }

                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(8.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Text("${contacts.count { !it.isAutoReplyEnabled }}", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color.Gray)
                                            Text("Muted", fontSize = 10.sp, color = Color.Gray)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Sync Status Banner (if set)
                    if (syncStatusBanner != null) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color(0x26FFFFFF),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = syncStatusBanner!!,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = ThakkuColors.FrostedWhite
                                    )
                                    IconButton(
                                        onClick = { syncStatusBanner = null },
                                        modifier = Modifier.size(20.dp)
                                    ) {
                                        Icon(Icons.Default.Close, contentDescription = "Dismiss", modifier = Modifier.size(12.dp))
                                    }
                                }
                            }
                        }
                    }

                    // Search & Actions Bar
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = contactSearchQuery,
                                onValueChange = { contactSearchQuery = it },
                                placeholder = { Text("Search by name or number...") },
                                leadingIcon = {
                                    Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.outline)
                                },
                                trailingIcon = {
                                    if (contactSearchQuery.isNotEmpty()) {
                                        IconButton(onClick = { contactSearchQuery = "" }) {
                                            Icon(Icons.Default.Clear, contentDescription = "Clear", modifier = Modifier.size(16.dp))
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("contact_search_bar"),
                                singleLine = true
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Filter chips
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    listOf("ALL" to "All (${contacts.size})", "AUTHORIZED" to "Authorized (${contacts.count { it.isAutoReplyEnabled }})", "MUTED" to "Muted (${contacts.count { !it.isAutoReplyEnabled }})").forEach { (mode, label) ->
                                        FilterChip(
                                            selected = contactFilterMode == mode,
                                            onClick = { contactFilterMode = mode },
                                            label = { Text(label, fontSize = 10.sp) },
                                            modifier = Modifier.testTag("filter_chip_$mode")
                                        )
                                    }
                                }

                                // Bulk Actions & Add Button
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                                    TextButton(
                                        onClick = {
                                            val anyOff = contacts.any { !it.isAutoReplyEnabled }
                                            contactsManager.toggleAllContacts(anyOff)
                                            syncStatusBanner = if (anyOff) "Authorized auto-reply for ALL contacts." else "Muted auto-reply for all contacts."
                                        },
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            if (contacts.any { !it.isAutoReplyEnabled }) "Select All" else "Deselect All",
                                            fontSize = 11.sp,
                                            color = ThakkuColors.FrostedWhite
                                        )
                                    }

                                    FilledTonalIconButton(
                                        onClick = { showAddContactDialog = true },
                                        modifier = Modifier
                                            .size(32.dp)
                                            .testTag("add_custom_contact_btn")
                                    ) {
                                        Icon(Icons.Default.PersonAdd, contentDescription = "Add Contact", modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }

                    // Contact Cards List
                    if (filteredContacts.isEmpty()) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Default.PeopleOutline, contentDescription = null, modifier = Modifier.size(36.dp), tint = MaterialTheme.colorScheme.outline)
                                    Text("No contacts found", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                    Text(
                                        if (contactSearchQuery.isNotBlank()) "No matches for \"$contactSearchQuery\"." else "Tap 'Sync Phone' to import from your device address book.",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Button(
                                        onClick = {
                                            contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                                            coroutineScope.launch { contactsManager.syncDeviceContacts() }
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0x33FFFFFF))
                                    ) {
                                        Text("Sync Contacts Now", color = ThakkuColors.FrostedWhite)
                                    }
                                }
                            }
                        }
                    } else {
                        items(filteredContacts, key = { it.id }) { contact ->
                            Card(
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (contact.isAutoReplyEnabled) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                                ),
                                border = if (contact.isAutoReplyEnabled) androidx.compose.foundation.BorderStroke(1.2.dp, Color(0x4DFFFFFF)) else null,
                                elevation = CardDefaults.cardElevation(defaultElevation = if (contact.isAutoReplyEnabled) 2.dp else 0.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("contact_item_${contact.id}")
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(42.dp)
                                                    .clip(CircleShape)
                                                    .background(
                                                        if (contact.isAutoReplyEnabled) Color(0x4DFFFFFF)
                                                        else Color.Gray.copy(alpha = 0.4f)
                                                    ),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    contact.name.take(1).uppercase(),
                                                    color = Color.White,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 16.sp
                                                )
                                            }

                                            Column {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Text(
                                                        contact.name,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 14.sp
                                                    )
                                                    Surface(
                                                        shape = RoundedCornerShape(4.dp),
                                                        color = if (contact.isFromDevice) Color(0x33FFFFFF) else Color.LightGray.copy(alpha = 0.3f)
                                                    ) {
                                                        Text(
                                                            if (contact.isFromDevice) "Device" else "Custom",
                                                            fontSize = 9.sp,
                                                            fontWeight = FontWeight.Medium,
                                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                }

                                                Text(
                                                    contact.phoneNumber,
                                                    fontSize = 11.sp,
                                                    color = MaterialTheme.colorScheme.outline
                                                )
                                            }
                                        }

                                        // Primary Switch Toggle
                                        Column(horizontalAlignment = Alignment.End) {
                                            Switch(
                                                checked = contact.isAutoReplyEnabled,
                                                onCheckedChange = { contactsManager.toggleContactAutoReply(contact.id) },
                                                colors = SwitchDefaults.colors(
                                                    checkedThumbColor = Color.White,
                                                    checkedTrackColor = Color(0x66FFFFFF)
                                                ),
                                                modifier = Modifier.testTag("toggle_contact_${contact.id}")
                                            )
                                            Text(
                                                text = when {
                                                    !contact.isAutoReplyEnabled -> "Muted"
                                                    contact.isPersonalChatActive -> "Personal (Silent)"
                                                    else -> "AI Bot Active"
                                                },
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = when {
                                                    !contact.isAutoReplyEnabled -> Color.Gray
                                                    contact.isPersonalChatActive -> ThakkuColors.Amber
                                                    else -> ThakkuColors.FrostedWhite
                                                }
                                            )
                                        }
                                    }

                                    // Mode Switch Bar for Authorized Contacts
                                    if (contact.isAutoReplyEnabled) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = if (contact.isPersonalChatActive)
                                                    "👤 In Personal Mode: Thakku is silent for user"
                                                else
                                                    "🤖 In AI Bot Mode: Answers Q&A like ChatGPT/Gemini",
                                                fontSize = 10.sp,
                                                color = if (contact.isPersonalChatActive) ThakkuColors.Charcoal else ThakkuColors.FrostedWhite,
                                                fontWeight = FontWeight.Medium
                                            )

                                            TextButton(
                                                onClick = {
                                                    contactsManager.setPersonalChatMode(contact.id, !contact.isPersonalChatActive)
                                                },
                                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                                            ) {
                                                Text(
                                                    if (contact.isPersonalChatActive) "Resume AI Bot" else "Pause for Personal",
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (contact.isPersonalChatActive) ThakkuColors.FrostedWhite else ThakkuColors.Amber
                                                )
                                            }
                                        }
                                    }

                                    // Persona Tone & Instructions Row
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (contact.isAutoReplyEnabled) Color(0x26FFFFFF) else Color.LightGray.copy(alpha = 0.15f),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                 editingContactForTone = contact
                                                 editedToneText = contact.customContext
                                            }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Icon(
                                                    Icons.Default.Psychology,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(14.dp),
                                                    tint = if (contact.isAutoReplyEnabled) ThakkuColors.FrostedWhite else Color.Gray
                                                )
                                                Text(
                                                    text = "AI Tone: ${contact.customContext}",
                                                    fontSize = 11.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1
                                                )
                                            }
                                            Icon(
                                                Icons.Default.Edit,
                                                contentDescription = "Edit Persona Tone",
                                                modifier = Modifier.size(13.dp),
                                                tint = ThakkuColors.FrostedWhite
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            WorkspaceSection.TELEGRAM -> {
                com.thakku.assistant.ui.screens.settings.TelegramConnectionCentreScreen(
                    viewModel = viewModel,
                    onNavigateBack = { activeSection = WorkspaceSection.CONTACTS }
                )
            }

            WorkspaceSection.GMAIL -> {
                GlassCard(
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().testTag("gmail_oauth_status_card")
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Gmail Read-Only OAuth (${gmailAuthStatus.label})",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = ThakkuColors.TextPrimary
                                )
                                Text(
                                    text = gmailAccountEmail ?: "Scope: gmail.readonly • Private LOCAL_ONLY boundary",
                                    fontSize = 11.sp,
                                    color = ThakkuColors.TextMuted
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                GlassButton(
                                    onClick = {
                                        coroutineScope.launch {
                                            if (gmailManager.isConnected()) {
                                                gmailManager.fetchInboxMessages()
                                            } else {
                                                gmailManager.connectAndSync()
                                            }
                                        }
                                    },
                                    isPrimary = !gmailManager.isConnected(),
                                    modifier = Modifier.testTag("btn_gmail_connect_or_sync")
                                ) {
                                    Text(
                                        text = when {
                                            isSyncingGmail -> "Syncing..."
                                            gmailManager.isConnected() -> "Refresh"
                                            else -> "Connect Gmail"
                                        },
                                        fontSize = 11.sp,
                                        color = ThakkuColors.TextPrimary
                                    )
                                }
                                if (gmailManager.isConnected()) {
                                    GlassButton(
                                        onClick = { gmailManager.disconnect() },
                                        isPrimary = false,
                                        modifier = Modifier.testTag("btn_gmail_disconnect")
                                    ) {
                                        Text("Disconnect", fontSize = 11.sp, color = ThakkuColors.TextMuted)
                                    }
                                }
                            }
                        }
                        if (!gmailLastError.isNullOrBlank()) {
                            Text(
                                text = gmailLastError ?: "",
                                fontSize = 11.sp,
                                color = ThakkuColors.Amber
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                if (emails.isEmpty()) {
                    ChronosEmptyState(
                        icon = Icons.Default.Email,
                        title = if (gmailManager.isConnected()) "No Messages Loaded Yet" else "Gmail Not Connected",
                        subtitle = if (gmailManager.isConnected()) {
                            "Tap Refresh to pull recent messages via Gmail REST API v1."
                        } else {
                            "Connect your Google account with read-only gmail.readonly consent. Email contents stay strictly private in LOCAL_ONLY memory."
                        }
                    )
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(emails, key = { it.id }) { email ->
                            Card(
                                shape = RoundedCornerShape(12.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (email.isUnread) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                ),
                                elevation = CardDefaults.cardElevation(defaultElevation = if (email.isUnread) 2.dp else 0.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        gmailManager.markEmailReadLocally(email.id)
                                        selectedEmailForDetail = email
                                    }
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            if (email.isUnread) {
                                                Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(ThakkuColors.FrostedWhite))
                                            }
                                            Text(email.sender, fontWeight = if (email.isUnread) FontWeight.Bold else FontWeight.Normal, fontSize = 13.sp)
                                        }
                                        Text(email.timestamp, style = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.outline))
                                    }
                                    Text(email.subject, fontWeight = if (email.isUnread) FontWeight.SemiBold else FontWeight.Normal, style = MaterialTheme.typography.bodyMedium, fontSize = 13.sp)
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(email.snippet, style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant), maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }

            WorkspaceSection.WHATSAPP -> {
                val hasNotificationAccess = WhatsAppNotificationListenerService.isNotificationAccessGranted(context)
                LaunchedEffect(hasNotificationAccess) {
                    if (hasNotificationAccess) {
                        WhatsAppNotificationListenerService.requestListenerRebind(context)
                    }
                }

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    // WhatsApp Bot Setup & Owner Header Card
                    item {
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = Color(0x26FFFFFF)
                            ),
                            border = androidx.compose.foundation.BorderStroke(1.2.dp, Color(0x4DFFFFFF)),
                            modifier = Modifier.fillMaxWidth().testTag("whatsapp_bot_overview_card")
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                                                .size(34.dp)
                                                .clip(CircleShape)
                                                .background(Color(0x33FFFFFF)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(Icons.Default.SmartToy, contentDescription = null, tint = ThakkuColors.FrostedWhite, modifier = Modifier.size(20.dp))
                                        }
                                        Column {
                                            Text(
                                                "WhatsApp AI Personal Assistant Bot",
                                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                                color = ThakkuColors.FrostedWhite
                                            )
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Text(
                                                    "Assistant for: ${contactsManager.getOwnerName()}",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = ThakkuColors.SilverAccent
                                                )
                                                Icon(
                                                    Icons.Default.Edit,
                                                    contentDescription = "Edit Owner Name",
                                                    modifier = Modifier
                                                        .size(12.dp)
                                                        .clickable {
                                                            editOwnerNameInput = contactsManager.getOwnerName()
                                                            showEditOwnerDialog = true
                                                        },
                                                    tint = ThakkuColors.FrostedWhite
                                                )
                                            }
                                        }
                                    }

                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = Color(0x33FFFFFF)
                                    ) {
                                        Text(
                                            "Gemini 3.8",
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 10.sp,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text("How Thakku Works on WhatsApp:", fontWeight = FontWeight.Bold, fontSize = 11.sp, color = ThakkuColors.FrostedWhite)
                                        Text("• 🤖 Toggled Contacts: Chat with Thakku as your personal assistant. They can ask ANY question (like ChatGPT/Gemini) and get answers in chat.", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text("• 👤 Personal Chat Handover: If they ask to speak/talk to you personally (\"pm me\", \"talk to him\"), Thakku replies: \"I am Thakku, his personal assistant. What do you want to communicate with him?\" and pauses AI replies.", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text("• 🤫 Silent in Personal Mode: When personal chat is active, Thakku takes NO ACTION so you can chat with them directly.", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text("• 🚫 Untoggled Contacts: Receive nothing (completely muted).", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(if (hasNotificationAccess && WhatsAppNotificationListenerService.instance != null) ThakkuColors.FrostedWhite else ThakkuColors.CoralRed)
                                        )
                                        Text(
                                            text = if (hasNotificationAccess && WhatsAppNotificationListenerService.instance != null) "Listener Active & Bound" else "Listener Disconnected",
                                            fontSize = 10.5.sp,
                                            color = ThakkuColors.TextMuted
                                        )
                                    }

                                    Text(
                                        text = "Open Diagnostics →",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = ThakkuColors.SilverAccent,
                                        modifier = Modifier
                                            .clickable { viewModel.openBackgroundDiagnostics() }
                                            .testTag("btn_open_diagnostics_from_workspace")
                                    )
                                }
                            }
                        }
                    }

                    // Module 2: Owner Availability & Mode Control Card
                    item {
                        Card(
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = androidx.compose.foundation.BorderStroke(1.2.dp, Color(0x4DFFFFFF)),
                            modifier = Modifier.fillMaxWidth().testTag("owner_availability_card")
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Icon(
                                            imageVector = when (ownerMode) {
                                                com.thakku.assistant.workspace.OwnerMode.AVAILABLE -> Icons.Default.Person
                                                com.thakku.assistant.workspace.OwnerMode.AWAY -> Icons.Default.SmartToy
                                                com.thakku.assistant.workspace.OwnerMode.AUTO -> Icons.Default.Autorenew
                                            },
                                            contentDescription = null,
                                            tint = when (ownerMode) {
                                                com.thakku.assistant.workspace.OwnerMode.AVAILABLE -> ThakkuColors.Amber
                                                com.thakku.assistant.workspace.OwnerMode.AWAY -> ThakkuColors.FrostedWhite
                                                com.thakku.assistant.workspace.OwnerMode.AUTO -> ThakkuColors.SilverAccent
                                            },
                                            modifier = Modifier.size(22.dp)
                                        )
                                        Column {
                                            Text("Owner Availability Mode", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                            Text(
                                                when (ownerMode) {
                                                    com.thakku.assistant.workspace.OwnerMode.AVAILABLE -> "AVAILABLE: Bot paused across all chats"
                                                    com.thakku.assistant.workspace.OwnerMode.AWAY -> "AWAY: Thakku active for enabled contacts"
                                                    com.thakku.assistant.workspace.OwnerMode.AUTO -> "AUTO: Active when idle (>2 min)"
                                                },
                                                fontSize = 10.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }

                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = when (ownerMode) {
                                            com.thakku.assistant.workspace.OwnerMode.AVAILABLE -> ThakkuColors.Amber.copy(alpha = 0.2f)
                                            com.thakku.assistant.workspace.OwnerMode.AWAY -> Color(0x33FFFFFF)
                                            com.thakku.assistant.workspace.OwnerMode.AUTO -> Color(0x26FFFFFF)
                                        }
                                    ) {
                                        Text(
                                            text = ownerMode.name,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = when (ownerMode) {
                                                com.thakku.assistant.workspace.OwnerMode.AVAILABLE -> ThakkuColors.Charcoal
                                                com.thakku.assistant.workspace.OwnerMode.AWAY -> ThakkuColors.FrostedWhite
                                                com.thakku.assistant.workspace.OwnerMode.AUTO -> ThakkuColors.SilverAccent
                                            },
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    com.thakku.assistant.workspace.OwnerMode.values().forEach { mode ->
                                        val isSelected = ownerMode == mode
                                        FilterChip(
                                            selected = isSelected,
                                            onClick = { viewModel.setOwnerMode(mode) },
                                            label = {
                                                Text(
                                                    text = when (mode) {
                                                        com.thakku.assistant.workspace.OwnerMode.AUTO -> "⚡ Auto"
                                                        com.thakku.assistant.workspace.OwnerMode.AVAILABLE -> "👤 Available"
                                                        com.thakku.assistant.workspace.OwnerMode.AWAY -> "🌴 Away"
                                                    },
                                                    fontSize = 11.sp,
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                                )
                                            },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = Color(0x4DFFFFFF),
                                                selectedLabelColor = Color.White
                                            ),
                                            modifier = Modifier.weight(1f).testTag("owner_mode_${mode.name.lowercase()}")
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "Takeover active? Reset all chats:",
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.outline
                                    )
                                    TextButton(
                                        onClick = {
                                            viewModel.clearAllTakeovers()
                                            syncStatusBanner = "All manual conversation takeovers cleared! Bot resumed for enabled contacts."
                                        },
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text("Clear Takeovers", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = ThakkuColors.FrostedWhite)
                                    }
                                }
                            }
                        }
                    }

                    // Module 10: Active Reminders Manager Card
                    item {
                        Card(
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth().testTag("whatsapp_reminders_card")
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Icon(Icons.Default.Alarm, contentDescription = null, tint = ThakkuColors.FrostedWhite, modifier = Modifier.size(20.dp))
                                        Text("WhatsApp Contact Reminders", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = Color(0x33FFFFFF)
                                    ) {
                                        Text(
                                            "${remindersList.count { it.status == "active" }} Active (Asia/Kolkata)",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = ThakkuColors.FrostedWhite,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }

                                if (remindersList.isEmpty()) {
                                    Text(
                                        "No reminders scheduled. Contacts can message \"naale ravile 8 manikku ormippikku\" or \"remind me tomorrow\" in chat.",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        remindersList.forEach { rem ->
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = if (rem.status == "active") Color(0x26FFFFFF) else Color.LightGray.copy(alpha = 0.2f),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                            Text(rem.requestingContact, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                                            Surface(
                                                                shape = RoundedCornerShape(4.dp),
                                                                color = if (rem.status == "active") Color(0x33FFFFFF) else Color.Gray.copy(alpha = 0.2f)
                                                            ) {
                                                                Text(
                                                                    rem.status.uppercase(),
                                                                    fontSize = 8.sp,
                                                                    fontWeight = FontWeight.Bold,
                                                                    color = if (rem.status == "active") ThakkuColors.FrostedWhite else Color.Gray,
                                                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                                                )
                                                            }
                                                        }
                                                        Text(rem.description, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface)
                                                        val timeStr = java.text.SimpleDateFormat("hh:mm a", java.util.Locale.getDefault()).apply {
                                                            timeZone = java.util.TimeZone.getTimeZone("Asia/Kolkata")
                                                        }.format(java.util.Date(rem.scheduledEpochMs))
                                                        Text("⏰ $timeStr (IST)", fontSize = 10.sp, color = ThakkuColors.SilverAccent)
                                                    }
                                                    IconButton(
                                                        onClick = { viewModel.deleteReminder(rem.id) },
                                                        modifier = Modifier.size(24.dp)
                                                    ) {
                                                        Icon(Icons.Default.Delete, contentDescription = "Delete Reminder", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Global Auto-Reply Switch Card
                    item {
                        Card(
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isReplyToAllEnabled) Color(0x26FFFFFF) else MaterialTheme.colorScheme.surface
                            ),
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                if (isReplyToAllEnabled) Color(0x4DFFFFFF) else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier.fillMaxWidth().testTag("auto_reply_to_all_card")
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isReplyToAllEnabled) Icons.Default.People else Icons.Default.Person,
                                        contentDescription = null,
                                        tint = if (isReplyToAllEnabled) ThakkuColors.FrostedWhite else MaterialTheme.colorScheme.outline,
                                        modifier = Modifier.size(24.dp)
                                    )
                                    Column {
                                        Text(
                                            "Auto-Reply to All WhatsApp Chats",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            color = if (isReplyToAllEnabled) ThakkuColors.FrostedWhite else MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            if (isReplyToAllEnabled)
                                                "Active for ALL chats (including unsaved numbers & new messages). Personal handover still works!"
                                            else
                                                "Only replying to authorized contacts toggled ON in the list below.",
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Switch(
                                    checked = isReplyToAllEnabled,
                                    onCheckedChange = { contactsManager.setAutoReplyToAll(it) },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = Color.White,
                                        checkedTrackColor = Color(0x66FFFFFF)
                                    ),
                                    modifier = Modifier.testTag("auto_reply_to_all_switch")
                                )
                            }
                        }
                    }

                    // Notification Access Status Card
                    item {
                        Card(
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (hasNotificationAccess) Color(0x26FFFFFF) else MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = if (hasNotificationAccess) Icons.Default.CheckCircle else Icons.Default.NotificationsActive,
                                    contentDescription = null,
                                    tint = if (hasNotificationAccess) ThakkuColors.FrostedWhite else MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(24.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (hasNotificationAccess) "WhatsApp Notification Interception Active" else "Notification Listener Access Required",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        color = if (hasNotificationAccess) ThakkuColors.FrostedWhite else MaterialTheme.colorScheme.error
                                    )
                                    Text(
                                        text = if (hasNotificationAccess) "Thakku is reading incoming WhatsApp messages and replying directly via notification quick-reply actions."
                                        else "Allow Thakku to read incoming WhatsApp notifications to send instant Gemini replies without opening WhatsApp.",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (!hasNotificationAccess) {
                                    Button(
                                        onClick = {
                                            WhatsAppNotificationListenerService.openNotificationAccessSettings(context)
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                        modifier = Modifier.testTag("enable_notification_access_button")
                                    ) {
                                        Text("Grant", fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }

                    // Contacts List with Dual-Mode Controls
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    "WhatsApp Bot Contacts & Toggles:",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = ThakkuColors.FrostedWhite
                                )
                                Text(
                                    "${contacts.count { it.isAutoReplyEnabled }} active (${contacts.count { it.isAutoReplyEnabled && it.isPersonalChatActive }} in personal chat mode)",
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            FilledTonalButton(
                                onClick = {
                                    contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                                    coroutineScope.launch { contactsManager.syncDeviceContacts() }
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(13.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Sync Contacts", fontSize = 11.sp)
                            }
                        }
                    }

                    items(contacts, key = { it.id }) { contact ->
                        Card(
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = when {
                                    !contact.isAutoReplyEnabled -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                                    contact.isPersonalChatActive -> ThakkuColors.WarmCream.copy(alpha = 0.5f)
                                    else -> MaterialTheme.colorScheme.surface
                                }
                            ),
                            border = when {
                                !contact.isAutoReplyEnabled -> null
                                contact.isPersonalChatActive -> androidx.compose.foundation.BorderStroke(1.2.dp, ThakkuColors.Amber)
                                else -> androidx.compose.foundation.BorderStroke(1.2.dp, Color(0x4DFFFFFF))
                            },
                            modifier = Modifier.fillMaxWidth().testTag("whatsapp_contact_${contact.id}")
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(38.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    when {
                                                        !contact.isAutoReplyEnabled -> Color.Gray.copy(alpha = 0.5f)
                                                        contact.isPersonalChatActive -> ThakkuColors.Amber
                                                        else -> Color(0x4DFFFFFF)
                                                    }
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                contact.name.take(1).uppercase(),
                                                color = Color.White,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 15.sp
                                            )
                                        }
                                        Column {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Text(contact.name, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                                Surface(
                                                    shape = RoundedCornerShape(4.dp),
                                                    color = when {
                                                        !contact.isAutoReplyEnabled -> Color.Gray.copy(alpha = 0.15f)
                                                        contact.isPersonalChatActive -> ThakkuColors.Amber.copy(alpha = 0.2f)
                                                        else -> Color(0x33FFFFFF)
                                                    }
                                                ) {
                                                    Text(
                                                        text = when {
                                                            !contact.isAutoReplyEnabled -> "Untoggled (Muted)"
                                                            contact.isPersonalChatActive -> "👤 Personal Chat (Silent)"
                                                            else -> "🤖 AI Assistant Active"
                                                        },
                                                        fontSize = 9.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = when {
                                                            !contact.isAutoReplyEnabled -> Color.Gray
                                                            contact.isPersonalChatActive -> ThakkuColors.Charcoal
                                                            else -> ThakkuColors.FrostedWhite
                                                        },
                                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                            Text(contact.phoneNumber, fontSize = 11.sp, color = MaterialTheme.colorScheme.outline)
                                        }
                                    }

                                    Column(horizontalAlignment = Alignment.End) {
                                        Switch(
                                            checked = contact.isAutoReplyEnabled,
                                            onCheckedChange = { contactsManager.toggleContactAutoReply(contact.id) },
                                            colors = SwitchDefaults.colors(
                                                checkedThumbColor = Color.White,
                                                checkedTrackColor = Color(0x66FFFFFF)
                                            ),
                                            modifier = Modifier.testTag("toggle_contact_${contact.id}")
                                        )
                                    }
                                }

                                // Interactive State & Actions for Toggled Contacts
                                if (contact.isAutoReplyEnabled) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (contact.isPersonalChatActive) ThakkuColors.Amber.copy(alpha = 0.15f) else Color(0x26FFFFFF),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = if (contact.isPersonalChatActive)
                                                        "🤫 Thakku is silent: Owner is chatting personally"
                                                    else
                                                        "🤖 Thakku answers all Q&A like ChatGPT/Gemini",
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = if (contact.isPersonalChatActive) ThakkuColors.Charcoal else ThakkuColors.FrostedWhite
                                                )
                                                Text(
                                                    text = "Tone: ${contact.customContext}",
                                                    fontSize = 9.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1
                                                )
                                            }

                                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                                                if (contact.isPersonalChatActive) {
                                                    FilledTonalButton(
                                                        onClick = {
                                                            contactsManager.setPersonalChatMode(contact.id, false)
                                                            syncStatusBanner = "Resumed Thakku AI Assistant Bot for ${contact.name}!"
                                                        },
                                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                                                    ) {
                                                        Text("Resume Bot", fontSize = 10.sp)
                                                    }
                                                } else {
                                                    OutlinedButton(
                                                        onClick = {
                                                            contactsManager.setPersonalChatMode(contact.id, true)
                                                            syncStatusBanner = "Paused Thakku for ${contact.name}: Personal Chat Mode active."
                                                        },
                                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                                                    ) {
                                                        Text("Personal Mode", fontSize = 10.sp)
                                                    }
                                                }

                                                IconButton(
                                                    onClick = {
                                                        editingContactForTone = contact
                                                        editedToneText = contact.customContext
                                                    },
                                                    modifier = Modifier.size(24.dp)
                                                ) {
                                                    Icon(Icons.Default.Edit, contentDescription = "Edit tone", modifier = Modifier.size(13.dp))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Interactive Live WhatsApp Bot Simulator
                    item {
                        Card(
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = Color(0x26FFFFFF)),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0x4DFFFFFF)),
                            modifier = Modifier.fillMaxWidth().testTag("live_whatsapp_simulator")
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Default.Bolt, contentDescription = null, tint = ThakkuColors.FrostedWhite, modifier = Modifier.size(18.dp))
                                    Text("Interactive WhatsApp Bot Simulator", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = ThakkuColors.FrostedWhite)
                                }
                                Text(
                                    "Test how Chronos behaves for toggled contacts vs untoggled contacts, including open-ended Q&A and personal chat handover:",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                // Sender selection chips
                                Text("1. Select Incoming WhatsApp Contact:", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.outline)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    contacts.forEach { c ->
                                        val statusLabel = when {
                                            !c.isAutoReplyEnabled -> "(OFF)"
                                            c.isPersonalChatActive -> "(Personal)"
                                            else -> "(AI Bot)"
                                        }
                                        FilterChip(
                                            selected = simulatedSender == c.name,
                                            onClick = { simulatedSender = c.name },
                                            label = {
                                                Text(
                                                    "${c.name} $statusLabel",
                                                    fontSize = 11.sp,
                                                    fontWeight = if (simulatedSender == c.name) FontWeight.Bold else FontWeight.Normal
                                                )
                                            }
                                        )
                                    }
                                }

                                // Quick Test Prompts
                                Text("2. Quick Preset Message Prompts:", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.outline)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    listOf(
                                        "❓ Q&A: Photosynthesis" to "What is photosynthesis and why is it important?",
                                        "❓ Q&A: Coding Question" to "Can you write a python function to check if a string is palindrome?",
                                        "💬 Personal: Talk to him" to "Hey, I need to talk to ${contactsManager.getOwnerName()} personally about the project.",
                                        "💬 Subsequent: Meeting" to "Are you free for a call tonight at 8?",
                                        "🔄 Resume: #ai" to "#ai"
                                    ).forEach { (chipLabel, promptText) ->
                                        FilledTonalButton(
                                            onClick = { simulatedMessage = promptText },
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                        ) {
                                            Text(chipLabel, fontSize = 10.sp)
                                        }
                                    }
                                }

                                OutlinedTextField(
                                    value = simulatedMessage,
                                    onValueChange = { simulatedMessage = it },
                                    label = { Text("Simulated WhatsApp Message Text") },
                                    placeholder = { Text("Ask any question or say 'talk to him personally'...") },
                                    modifier = Modifier.fillMaxWidth().testTag("simulate_whatsapp_input"),
                                    singleLine = false,
                                    maxLines = 3
                                )

                                Button(
                                    onClick = {
                                        isSimulating = true
                                        viewModel.simulateWhatsAppMessage(simulatedSender, simulatedMessage) { res ->
                                            testSimulationResult = res
                                            isSimulating = false
                                        }
                                    },
                                    enabled = !isSimulating && simulatedMessage.isNotBlank(),
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0x33FFFFFF)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("simulate_whatsapp_btn")
                                ) {
                                    if (isSimulating) {
                                        CircularProgressIndicator(modifier = Modifier.size(14.dp), color = Color.White, strokeWidth = 2.dp)
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Consulting Gemini 3.8 Flash...", fontSize = 12.sp, color = ThakkuColors.FrostedWhite)
                                    } else {
                                        Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(14.dp), tint = ThakkuColors.FrostedWhite)
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Send Simulated Message to Chronos", fontSize = 12.sp, color = ThakkuColors.FrostedWhite)
                                    }
                                }

                                if (testSimulationResult != null) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = when {
                                            testSimulationResult!!.contains("NO ACTION") -> ThakkuColors.WarmCream
                                            testSimulationResult!!.contains("Handover") -> ThakkuColors.Amber.copy(alpha = 0.2f)
                                            testSimulationResult!!.contains("Ignored") -> Color.LightGray.copy(alpha = 0.35f)
                                            else -> Color(0x26FFFFFF)
                                        },
                                        border = androidx.compose.foundation.BorderStroke(1.dp, when {
                                            testSimulationResult!!.contains("NO ACTION") -> ThakkuColors.Amber
                                            testSimulationResult!!.contains("Handover") -> ThakkuColors.Amber
                                            testSimulationResult!!.contains("Ignored") -> Color.Gray
                                            else -> Color(0x4DFFFFFF)
                                        }),
                                        modifier = Modifier.fillMaxWidth().testTag("simulation_result_card")
                                    ) {
                                        Column(modifier = Modifier.padding(12.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = when {
                                                        testSimulationResult!!.contains("NO ACTION") -> "🤫 Chronos Silenced (Personal Chat Active)"
                                                        testSimulationResult!!.contains("Handover") -> "👤 Personal Handover Dispatched"
                                                        testSimulationResult!!.contains("Ignored") -> "🚫 Untoggled Contact (Muted)"
                                                        else -> "🤖 Chronos AI Assistant Replied"
                                                    },
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 11.sp,
                                                    color = when {
                                                        testSimulationResult!!.contains("NO ACTION") -> ThakkuColors.Charcoal
                                                        testSimulationResult!!.contains("Handover") -> ThakkuColors.FrostedWhite
                                                        testSimulationResult!!.contains("Ignored") -> Color.DarkGray
                                                        else -> ThakkuColors.FrostedWhite
                                                    }
                                                )
                                                IconButton(
                                                    onClick = { testSimulationResult = null },
                                                    modifier = Modifier.size(18.dp)
                                                ) {
                                                    Icon(Icons.Default.Close, contentDescription = "Dismiss", modifier = Modifier.size(12.dp))
                                                }
                                            }
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(
                                                testSimulationResult!!,
                                                fontSize = 11.sp,
                                                lineHeight = 16.sp,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Recent WhatsApp Message Logs
                    item {
                        Text(
                            "Recent WhatsApp Logs (Tap to inspect):",
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = ThakkuColors.FrostedWhite
                        )
                    }

                    items(whatsAppList, key = { it.id }) { wa ->
                        Card(
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedWhatsAppForDetail = wa }
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(wa.contactName, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    Text(wa.timestamp, fontSize = 10.sp, color = MaterialTheme.colorScheme.outline)
                                }
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(wa.text, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)

                                if (wa.autoReplied && wa.autoReplyText != null) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = Color(0x26FFFFFF),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = ThakkuColors.FrostedWhite, modifier = Modifier.size(13.dp))
                                            Text(
                                                "Auto-Replied: ${wa.autoReplyText}",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = ThakkuColors.FrostedWhite
                                            )
                                        }
                                    }
                                } else if (!wa.autoReplied) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        "Muted (Contact not toggled)",
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.outline
                                    )
                                }
                            }
                        }
                    }
                }
            }

            WorkspaceSection.SMS -> {
                GlassCard(
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().testTag("sms_readonly_status_card")
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (smsPermissionsGranted) "Read-Only SMS Listener Active" else "Read-Only SMS Permission Needed",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = ThakkuColors.TextPrimary
                                )
                                Text(
                                    text = "Strictly read-only (RECEIVE_SMS + READ_SMS). SEND_SMS is never requested.",
                                    fontSize = 10.5.sp,
                                    color = ThakkuColors.TextMuted
                                )
                            }
                            GlassButton(
                                onClick = {
                                    if (!smsPermissionsGranted) {
                                        smsPermissionsLauncher.launch(
                                            arrayOf(
                                                Manifest.permission.RECEIVE_SMS,
                                                Manifest.permission.READ_SMS
                                            )
                                        )
                                    } else {
                                        coroutineScope.launch { smsEngine.refreshRecentInboxSms() }
                                    }
                                },
                                isPrimary = !smsPermissionsGranted,
                                modifier = Modifier.testTag("btn_sms_permission_or_refresh")
                            ) {
                                Text(
                                    text = if (smsPermissionsGranted) "Scan Inbox" else "Grant Access",
                                    fontSize = 11.sp,
                                    color = ThakkuColors.TextPrimary
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            com.thakku.assistant.sms.SmsAutonomyLevel.values().forEach { level ->
                                FilterChip(
                                    selected = smsAutonomyLevel == level,
                                    onClick = { smsEngine.setAutonomyLevel(level) },
                                    label = { Text(level.label, fontSize = 10.5.sp, maxLines = 1) },
                                    modifier = Modifier.weight(1f).testTag("sms_autonomy_${level.name.lowercase()}")
                                )
                            }
                        }

                        if (!smsEngineLastStatus.isNullOrBlank()) {
                            Text(
                                text = smsEngineLastStatus ?: "",
                                fontSize = 11.sp,
                                color = ThakkuColors.SilverAccent
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                if (readOnlySmsList.isEmpty()) {
                    ChronosEmptyState(
                        icon = Icons.Default.Sms,
                        title = if (smsPermissionsGranted) "Listening for Actionable SMS" else "SMS Monitoring Paused",
                        subtitle = if (smsPermissionsGranted) {
                            "Incoming deadlines, exam alerts, travel bookings, and appointments will trigger reminders automatically while OTPs & spam are filtered locally."
                        } else {
                            "Grant read-only RECEIVE_SMS & READ_SMS permissions to enable intelligent reminder extraction."
                        }
                    )
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(readOnlySmsList, key = { it.id }) { sms ->
                            Card(
                                shape = RoundedCornerShape(12.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedSmsForDetail = SmsMessageItem(
                                            id = sms.id,
                                            senderName = sms.sender,
                                            senderPhone = sms.sender,
                                            snippet = sms.body.take(120),
                                            timestamp = sms.formattedTime,
                                            conversation = mutableListOf(true to sms.body)
                                        )
                                    }
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("${sms.sender} • ${sms.classification}", fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                                        Text(sms.formattedTime, fontSize = 10.sp, color = MaterialTheme.colorScheme.outline)
                                    }
                                    Text(sms.body, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                                    if (!sms.reminderAction.isNullOrBlank()) {
                                        Text(
                                            text = sms.reminderAction,
                                            fontSize = 10.5.sp,
                                            color = ThakkuColors.SilverAccent
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            WorkspaceSection.TASKS -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("My Tasks", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                    IconButton(onClick = { showAddTaskDialog = true }) {
                        Icon(Icons.Default.AddCircle, contentDescription = "Add Task", tint = ThakkuColors.FrostedWhite)
                    }
                }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(tasks, key = { it.id }) { task ->
                        Card(
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp).fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Checkbox(
                                        checked = task.isCompleted,
                                        onCheckedChange = { workspace.toggleTask(task.id) }
                                    )
                                    Column {
                                        Text(
                                            text = task.title,
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (task.isCompleted) Color.Gray else MaterialTheme.colorScheme.onSurface
                                            )
                                        )
                                        if (task.notes.isNotBlank()) {
                                            Text(task.notes, style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.outline))
                                        }
                                        Text("Due: ${task.dueDate}", style = MaterialTheme.typography.labelSmall.copy(color = ThakkuColors.TextMuted, fontSize = 10.sp))
                                    }
                                }
                                IconButton(onClick = { workspace.deleteTask(task.id) }) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = "Delete", tint = MaterialTheme.colorScheme.outline)
                                }
                            }
                        }
                    }
                }
            }

            WorkspaceSection.CALENDAR -> {
                Text("Upcoming Agenda", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                Spacer(modifier = Modifier.height(6.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(events, key = { it.id }) { event ->
                        Card(
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(4.dp)
                                        .height(40.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(Color(event.colorHex))
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(event.title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                                    Text("${event.date} • ${event.time}", style = MaterialTheme.typography.labelSmall.copy(color = ThakkuColors.FrostedWhite))
                                    Text(event.location, style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.outline))
                                }
                            }
                        }
                    }
                }
            }

            WorkspaceSection.SHEETS -> {
                Text("Google Drive & Sheets", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                Spacer(modifier = Modifier.height(6.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(sheets, key = { it.id }) { sheet ->
                        Card(
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(sheet.title, fontWeight = FontWeight.Bold)
                                Spacer(modifier = Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(ThakkuColors.WarmCream)
                                        .padding(4.dp)
                                ) {
                                    sheet.columns.forEach { col ->
                                        Text(col, modifier = Modifier.weight(1f), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                                sheet.rows.take(3).forEach { row ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp, horizontal = 4.dp)
                                    ) {
                                        row.forEach { cell ->
                                            Text(cell, modifier = Modifier.weight(1f), fontSize = 10.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            WorkspaceSection.KEEP -> {
                Text("Google Keep Notes", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                Spacer(modifier = Modifier.height(6.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(notes, key = { it.id }) { note ->
                        Card(
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = Color(note.colorHex)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(note.title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                                Spacer(modifier = Modifier.height(4.dp))
                                if (note.isChecklist) {
                                    note.checklistItems.forEachIndexed { idx, item ->
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.clickable { workspace.toggleChecklistItem(note.id, idx) }
                                        ) {
                                            Checkbox(
                                                checked = item.isChecked,
                                                onCheckedChange = { workspace.toggleChecklistItem(note.id, idx) }
                                            )
                                            Text(item.text, fontSize = 12.sp, color = if (item.isChecked) Color.Gray else Color.Black)
                                        }
                                    }
                                } else {
                                    Text(note.content, style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp, color = Color.Black))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
}
}
