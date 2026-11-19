package com.thakku.assistant.ui.screens.settings

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thakku.assistant.background.BackgroundDiagnosticTracker
import com.thakku.assistant.data.local.TelegramBotChatEntity
import com.thakku.assistant.data.local.TelegramMessageEntity
import com.thakku.assistant.data.local.TelegramUserChatEntity
import com.thakku.assistant.telegram.bot.BotConnectionState
import com.thakku.assistant.telegram.bot.TelegramBotManager
import com.thakku.assistant.telegram.personal.PersonalAuthState
import com.thakku.assistant.telegram.personal.TdLibConfigState
import com.thakku.assistant.telegram.personal.TdLibInitStatus
import com.thakku.assistant.telegram.personal.TelegramPersonalManager
import com.thakku.assistant.ui.components.*
import com.thakku.assistant.ui.theme.ThakkuColors
import com.thakku.assistant.viewmodel.ThakkuViewModel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

enum class TelegramRoute {
    LANDING,
    BOT_DETAIL,
    PERSONAL_DETAIL,
    CHAT_PERMISSIONS,
    POLICY_AUTONOMY,
    DIAGNOSTICS
}

private const val TG_POLICY_PREFS = "chronos_tg_policy_prefs"

@Composable
fun TelegramConnectionCentreScreen(
    viewModel: ThakkuViewModel,
    onNavigateBack: () -> Unit,
    initialRoute: TelegramRoute = TelegramRoute.LANDING,
    applySystemInsets: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    val botManager = remember { TelegramBotManager.getInstance(context) }
    val personalManager = remember { TelegramPersonalManager.getInstance(context) }
    val diagnosticTracker = remember { BackgroundDiagnosticTracker.getInstance(context) }

    val botState by botManager.connectionState.collectAsState()
    val botUser by botManager.botUser.collectAsState()
    val botError by botManager.errorMessage.collectAsState()
    val botWebhookInfo by botManager.webhookInfo.collectAsState()
    val botLastConnectedAt by botManager.lastConnectedAt.collectAsState()

    val personalState by personalManager.authState.collectAsState()
    val personalProfile by personalManager.userProfile.collectAsState()
    val personalStatusMsg by personalManager.statusMessage.collectAsState()
    val personalDiagnostics by personalManager.authDiagnostics.collectAsState()
    val notificationFallbackEnabled by personalManager.notificationFallbackEnabled.collectAsState()

    val diagState by diagnosticTracker.state.collectAsState()
    val botChats by viewModel.telegramBotChats.collectAsState(initial = emptyList())
    val userChats by viewModel.telegramUserChats.collectAsState(initial = emptyList())
    val recentTgMessages by viewModel.telegramMessages.collectAsState(initial = emptyList())

    var currentRoute by remember(initialRoute) { mutableStateOf(initialRoute) }
    var feedbackNotice by remember { mutableStateOf<String?>(null) }

    // Bot setup inputs
    var botTokenInput by remember { mutableStateOf("") }
    var isTokenMasked by remember { mutableStateOf(true) }
    var isTestingBot by remember { mutableStateOf(false) }

    // Personal TDLib inputs (never pre-populated with stored credentials)
    var tdlibApiIdInput by remember { mutableStateOf("") }
    var tdlibApiHashInput by remember { mutableStateOf("") }
    var isApiHashMasked by remember { mutableStateOf(true) }
    var tdlibValidationError by remember { mutableStateOf<String?>(null) }
    var isTestingTdLib by remember { mutableStateOf(false) }
    var phoneInput by remember { mutableStateOf("") }
    var codeInput by remember { mutableStateOf("") }
    var passwordInput by remember { mutableStateOf("") }

    // Persisted policy toggles
    val policyPrefs = remember { context.getSharedPreferences(TG_POLICY_PREFS, Context.MODE_PRIVATE) }
    var allowReadMessages by remember { mutableStateOf(policyPrefs.getBoolean("allow_read", true)) }
    var allowSummarize by remember { mutableStateOf(policyPrefs.getBoolean("allow_summarize", true)) }
    var allowDraftReplies by remember { mutableStateOf(policyPrefs.getBoolean("allow_draft", true)) }
    var allowSendWithApproval by remember { mutableStateOf(policyPrefs.getBoolean("allow_send_approval", true)) }
    var allowExtractTasks by remember { mutableStateOf(policyPrefs.getBoolean("allow_extract_tasks", true)) }
    var allowContextInMemory by remember { mutableStateOf(policyPrefs.getBoolean("allow_memory", true)) }

    val timeFormat = remember { SimpleDateFormat("MMM dd, HH:mm", Locale.getDefault()) }

    BackHandler(enabled = currentRoute != TelegramRoute.LANDING) {
        currentRoute = TelegramRoute.LANDING
    }

    AtmosphericBackground(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .let { if (applySystemInsets) it.windowInsetsPadding(WindowInsets.statusBars) else it }
                .imePadding()
                .padding(horizontal = 14.dp, vertical = 6.dp)
        ) {
            val (headerTitle, headerSub) = when (currentRoute) {
                TelegramRoute.LANDING -> "Telegram Connection Centre" to "CHRONOS → Integrations → Telegram"
                TelegramRoute.BOT_DETAIL -> "Telegram Bot API" to "Official @BotFather Bot Setup"
                TelegramRoute.PERSONAL_DETAIL -> "Personal Telegram (TDLib)" to "In-App Keystore Vault & Account Auth"
                TelegramRoute.CHAT_PERMISSIONS -> "Telegram Chat Permissions" to "Bot & Personal Access Controls"
                TelegramRoute.POLICY_AUTONOMY -> "Telegram Policy & Autonomy" to "AI Capabilities & Human Gate"
                TelegramRoute.DIAGNOSTICS -> "Telegram Diagnostics" to "Live Receiver & Stream Telemetry"
            }

            ChronosPageHeader(
                title = headerTitle,
                subtitle = headerSub,
                onBack = {
                    if (currentRoute == TelegramRoute.LANDING) onNavigateBack()
                    else currentRoute = TelegramRoute.LANDING
                },
                backTestTag = "tg_header_back"
            )

            if (!feedbackNotice.isNullOrBlank()) {
                GlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    shape = RoundedCornerShape(12.dp),
                    backgroundColor = Color(0x26FFFFFF),
                    borderColor = Color(0x4DFFFFFF)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = feedbackNotice ?: "",
                            fontSize = 11.5.sp,
                            color = ThakkuColors.FrostedWhite,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = { feedbackNotice = null },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Dismiss", tint = ThakkuColors.TextMuted, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            when (currentRoute) {
                TelegramRoute.LANDING -> {
                    TelegramLandingContent(
                        botState = botState,
                        botUser = botUser,
                        botLastConnectedAt = botLastConnectedAt,
                        hasSavedBotToken = botManager.hasConfiguredToken(),
                        botChats = botChats,
                        userChats = userChats,
                        personalState = personalState,
                        personalProfile = personalProfile,
                        personalDiagnostics = personalDiagnostics,
                        recentMessageCount = recentTgMessages.size,
                        timeFormat = timeFormat,
                        onOpenBotDetail = { currentRoute = TelegramRoute.BOT_DETAIL },
                        onTestBot = {
                            scope.launch {
                                val saved = botManager.getSavedToken()
                                if (saved.isNullOrBlank()) {
                                    currentRoute = TelegramRoute.BOT_DETAIL
                                    feedbackNotice = "Configure a Bot API token first."
                                } else {
                                    isTestingBot = true
                                    val res = botManager.validateAndConnect(saved, startPolling = botState != BotConnectionState.PAUSED)
                                    isTestingBot = false
                                    feedbackNotice = if (res.isSuccess) {
                                        "Bot test succeeded (@${res.getOrNull()?.username ?: "bot"})."
                                    } else {
                                        "Bot test failed: ${res.exceptionOrNull()?.message}"
                                    }
                                }
                            }
                        },
                        onToggleBotPause = {
                            if (botState == BotConnectionState.PAUSED) {
                                botManager.resume()
                                feedbackNotice = "Telegram Bot listener resumed."
                            } else {
                                botManager.pause()
                                feedbackNotice = "Telegram Bot listener paused."
                            }
                        },
                        onDisconnectBot = {
                            botManager.disconnect()
                            botTokenInput = ""
                            feedbackNotice = "Telegram Bot disconnected and Keystore token wiped."
                        },
                        onOpenPersonalDetail = { currentRoute = TelegramRoute.PERSONAL_DETAIL },
                        onLogoutPersonal = {
                            scope.launch {
                                personalManager.logOut()
                                feedbackNotice = "Personal Telegram session cleared."
                            }
                        },
                        onOpenChatPermissions = { currentRoute = TelegramRoute.CHAT_PERMISSIONS },
                        onOpenPolicy = { currentRoute = TelegramRoute.POLICY_AUTONOMY },
                        onOpenDiagnostics = { currentRoute = TelegramRoute.DIAGNOSTICS }
                    )
                }

                TelegramRoute.BOT_DETAIL -> {
                    TelegramBotDetailScreen(
                        botState = botState,
                        botUser = botUser,
                        botError = botError,
                        botWebhookInfo = botWebhookInfo,
                        botLastConnectedAt = botLastConnectedAt,
                        hasConfiguredToken = botManager.hasConfiguredToken(),
                        isKeystoreProtected = botManager.isKeystoreProtected(),
                        tokenInput = botTokenInput,
                        onTokenInputChange = { botTokenInput = it },
                        isTokenMasked = isTokenMasked,
                        onToggleMask = { isTokenMasked = !isTokenMasked },
                        onPasteToken = {
                            val clip = clipboard.getText()?.text?.trim().orEmpty()
                            if (clip.isNotBlank()) botTokenInput = clip
                        },
                        isTesting = isTestingBot,
                        timeFormat = timeFormat,
                        onValidateAndSave = {
                            scope.launch {
                                val res = botManager.saveTokenAndConnect(botTokenInput)
                                if (res.isSuccess) {
                                    feedbackNotice = "Bot @${res.getOrNull()?.username} verified and secured in Keystore."
                                    botTokenInput = ""
                                } else {
                                    feedbackNotice = res.exceptionOrNull()?.message ?: "Validation failed."
                                }
                            }
                        },
                        onTestSaved = {
                            scope.launch {
                                val saved = botManager.getSavedToken()
                                if (saved.isNullOrBlank()) {
                                    feedbackNotice = "Enter and save a Bot Token first."
                                } else {
                                    isTestingBot = true
                                    val res = botManager.validateAndConnect(saved, startPolling = botState != BotConnectionState.PAUSED)
                                    isTestingBot = false
                                    feedbackNotice = if (res.isSuccess) {
                                        "Connection verified (@${res.getOrNull()?.username})."
                                    } else {
                                        "Test failed: ${res.exceptionOrNull()?.message}"
                                    }
                                }
                            }
                        },
                        onTogglePause = {
                            if (botState == BotConnectionState.PAUSED) botManager.resume() else botManager.pause()
                        },
                        onClearWebhook = {
                            scope.launch {
                                val res = botManager.clearWebhookAndEnablePolling()
                                feedbackNotice = if (res.isSuccess) {
                                    "Webhook cleared. Long-polling updates enabled."
                                } else {
                                    res.exceptionOrNull()?.message ?: "Failed to clear webhook."
                                }
                            }
                        },
                        onSyncUpdates = {
                            scope.launch {
                                val res = botManager.syncPendingUpdatesOnce()
                                feedbackNotice = if (res.isSuccess) {
                                    "Synced ${res.getOrNull() ?: 0} update(s)."
                                } else {
                                    res.exceptionOrNull()?.message ?: "Sync failed."
                                }
                            }
                        },
                        onDisconnect = {
                            botManager.disconnect()
                            botTokenInput = ""
                            feedbackNotice = "Bot disconnected and token removed."
                        }
                    )
                }

                TelegramRoute.PERSONAL_DETAIL -> {
                    TelegramPersonalDetailScreen(
                        personalState = personalState,
                        personalProfile = personalProfile,
                        personalStatusMsg = personalStatusMsg,
                        personalDiagnostics = personalDiagnostics,
                        notificationFallbackEnabled = notificationFallbackEnabled,
                        hasSavedCredentials = personalManager.hasSavedTdLibCredentials(),
                        isKeystoreProtected = personalManager.isKeystoreProtected(),
                        apiIdInput = tdlibApiIdInput,
                        onApiIdChange = { filtered ->
                            tdlibApiIdInput = filtered.filter { it.isDigit() }
                            tdlibValidationError = null
                        },
                        apiHashInput = tdlibApiHashInput,
                        onApiHashChange = {
                            tdlibApiHashInput = it
                            tdlibValidationError = null
                        },
                        isApiHashMasked = isApiHashMasked,
                        onToggleHashVisibility = { isApiHashMasked = !isApiHashMasked },
                        onPasteHash = {
                            val clip = clipboard.getText()?.text?.trim().orEmpty()
                            if (clip.isNotBlank()) {
                                tdlibApiHashInput = clip
                                tdlibValidationError = null
                            }
                        },
                        validationError = tdlibValidationError,
                        isTestingConfig = isTestingTdLib,
                        phoneInput = phoneInput,
                        onPhoneChange = { phoneInput = it },
                        codeInput = codeInput,
                        onCodeChange = { codeInput = it },
                        passwordInput = passwordInput,
                        onPasswordChange = { passwordInput = it },
                        onSaveCredentials = {
                            scope.launch {
                                val res = personalManager.saveTdLibCredentials(tdlibApiIdInput, tdlibApiHashInput)
                                if (res.isSuccess) {
                                    tdlibValidationError = null
                                    tdlibApiIdInput = ""
                                    tdlibApiHashInput = ""
                                    isApiHashMasked = true
                                    feedbackNotice = "Telegram API ID & Hash encrypted in Keystore."
                                } else {
                                    tdlibValidationError = res.exceptionOrNull()?.message
                                }
                            }
                        },
                        onTestConfiguration = {
                            scope.launch {
                                isTestingTdLib = true
                                val res = personalManager.testTdLibConfiguration()
                                isTestingTdLib = false
                                feedbackNotice = res.getOrNull() ?: res.exceptionOrNull()?.message
                            }
                        },
                        onClearCredentials = {
                            scope.launch {
                                personalManager.clearTdLibCredentials()
                                tdlibApiIdInput = ""
                                tdlibApiHashInput = ""
                                tdlibValidationError = null
                                isApiHashMasked = true
                                feedbackNotice = "Saved Telegram API credentials cleared from Keystore."
                            }
                        },
                        onSubmitPhone = {
                            scope.launch {
                                val res = personalManager.sendPhoneNumber(phoneInput)
                                if (res.isFailure) feedbackNotice = res.exceptionOrNull()?.message
                            }
                        },
                        onSubmitCode = {
                            scope.launch {
                                val res = personalManager.checkAuthenticationCode(codeInput)
                                if (res.isFailure) feedbackNotice = res.exceptionOrNull()?.message
                            }
                        },
                        onSubmitPassword = {
                            scope.launch {
                                val res = personalManager.checkAuthenticationPassword(passwordInput)
                                if (res.isFailure) feedbackNotice = res.exceptionOrNull()?.message
                            }
                        },
                        onCancelAuth = { personalManager.cancelAuthFlow() },
                        onLogout = {
                            scope.launch {
                                personalManager.logOut()
                                feedbackNotice = "Personal Telegram session cleared."
                            }
                        },
                        onToggleFallback = { personalManager.setNotificationFallbackEnabled(it) }
                    )
                }

                TelegramRoute.CHAT_PERMISSIONS -> {
                    TelegramChatPermissionsScreen(
                        botChats = botChats,
                        userChats = userChats,
                        onToggleBotAuth = { chatId, auth -> scope.launch { botManager.setChatAuthorized(chatId, auth) } },
                        onToggleBotAutoReply = { chatId, enabled -> scope.launch { botManager.setChatAutoReply(chatId, enabled) } },
                        onToggleUserAuth = { chatId, auth -> scope.launch { personalManager.setChatAuthorized(chatId, auth) } },
                        onToggleUserAutoReply = { chatId, enabled -> scope.launch { personalManager.setChatAutoReply(chatId, enabled) } },
                        onToggleUserMemoryExclusion = { chatId, excl -> scope.launch { personalManager.setChatMemoryExcluded(chatId, excl) } }
                    )
                }

                TelegramRoute.POLICY_AUTONOMY -> {
                    TelegramPolicyScreen(
                        allowRead = allowReadMessages,
                        onReadChange = { allowReadMessages = it; policyPrefs.edit().putBoolean("allow_read", it).apply() },
                        allowSummarize = allowSummarize,
                        onSummarizeChange = { allowSummarize = it; policyPrefs.edit().putBoolean("allow_summarize", it).apply() },
                        allowDraft = allowDraftReplies,
                        onDraftChange = { allowDraftReplies = it; policyPrefs.edit().putBoolean("allow_draft", it).apply() },
                        allowSendApproval = allowSendWithApproval,
                        onSendApprovalChange = { allowSendWithApproval = it; policyPrefs.edit().putBoolean("allow_send_approval", it).apply() },
                        allowExtractTasks = allowExtractTasks,
                        onExtractTasksChange = { allowExtractTasks = it; policyPrefs.edit().putBoolean("allow_extract_tasks", it).apply() },
                        allowMemory = allowContextInMemory,
                        onMemoryChange = { allowContextInMemory = it; policyPrefs.edit().putBoolean("allow_memory", it).apply() }
                    )
                }

                TelegramRoute.DIAGNOSTICS -> {
                    TelegramDiagnosticsScreen(
                        diagState = diagState,
                        botState = botState,
                        personalDiagnostics = personalDiagnostics,
                        messages = recentTgMessages,
                        timeFormat = timeFormat
                    )
                }
            }
        }
    }
}

@Composable
private fun TelegramLandingContent(
    botState: BotConnectionState,
    botUser: com.thakku.assistant.telegram.bot.TgUser?,
    botLastConnectedAt: Long,
    hasSavedBotToken: Boolean,
    botChats: List<TelegramBotChatEntity>,
    userChats: List<TelegramUserChatEntity>,
    personalState: PersonalAuthState,
    personalProfile: com.thakku.assistant.telegram.personal.TelegramAccountProfile?,
    personalDiagnostics: com.thakku.assistant.telegram.personal.TdLibAuthDiagnostics,
    recentMessageCount: Int,
    timeFormat: SimpleDateFormat,
    onOpenBotDetail: () -> Unit,
    onTestBot: () -> Unit,
    onToggleBotPause: () -> Unit,
    onDisconnectBot: () -> Unit,
    onOpenPersonalDetail: () -> Unit,
    onLogoutPersonal: () -> Unit,
    onOpenChatPermissions: () -> Unit,
    onOpenPolicy: () -> Unit,
    onOpenDiagnostics: () -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("tg_landing_list"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        item {
            ChronosSectionHeader(title = "Connection Channels")
        }

        // Connection A: Telegram Bot API Card
        item {
            val botAuthorizedCount = botChats.count { it.isAuthorized }
            val botStatusLabel = when (botState) {
                BotConnectionState.CONNECTED -> "CONNECTED"
                BotConnectionState.CONNECTING -> "CONNECTING"
                BotConnectionState.WEBHOOK_ACTIVE -> "WEBHOOK CONFLICT"
                BotConnectionState.PAUSED -> "PAUSED"
                BotConnectionState.ERROR -> "ERROR"
                BotConnectionState.DISCONNECTED -> "DISCONNECTED"
            }
            val isBotAlert = botState == BotConnectionState.ERROR || botState == BotConnectionState.WEBHOOK_ACTIVE

            GlassCard(
                shape = RoundedCornerShape(22.dp),
                isSelected = botState == BotConnectionState.CONNECTED,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("tg_card_bot")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(Color(0x22FFFFFF))
                                    .border(1.dp, Color(0x33FFFFFF), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.SmartToy, contentDescription = null, tint = ThakkuColors.FrostedWhite, modifier = Modifier.size(20.dp))
                            }
                            Column {
                                Text("Telegram Bot API", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = ThakkuColors.TextPrimary)
                                Text(
                                    text = if (botUser != null) "${botUser.firstName} (@${botUser.username ?: botUser.id})" else "Not connected • Official BotFather Token",
                                    fontSize = 11.5.sp,
                                    color = if (botUser != null) ThakkuColors.SilverAccent else ThakkuColors.TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        ChronosStatusPill(
                            text = botStatusLabel,
                            isHighlight = botState == BotConnectionState.CONNECTED,
                            isAlert = isBotAlert
                        )
                    }

                    Text(
                        text = buildString {
                            append("Auth: ${if (hasSavedBotToken) "Keystore Encrypted" else "Not configured"}")
                            append(" • Authorized chats: $botAuthorizedCount/${botChats.size}")
                            if (botLastConnectedAt > 0L) {
                                append(" • Last: ${timeFormat.format(Date(botLastConnectedAt))}")
                            }
                        },
                        fontSize = 11.sp,
                        color = ThakkuColors.TextMuted,
                        lineHeight = 15.sp
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GlassButton(
                            onClick = onOpenBotDetail,
                            isPrimary = true,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 44.dp)
                                .testTag("tg_open_bot_setup")
                        ) {
                            Text(
                                text = if (hasSavedBotToken) "Configure Bot" else "Connect Bot",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = ThakkuColors.TextPrimary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        if (hasSavedBotToken) {
                            GlassButton(
                                onClick = onTestBot,
                                isPrimary = false,
                                modifier = Modifier
                                    .weight(0.8f)
                                    .heightIn(min = 44.dp)
                            ) {
                                Text("Test", fontSize = 11.5.sp, color = ThakkuColors.FrostedWhite, maxLines = 1, softWrap = false)
                            }
                        }
                    }

                    if (hasSavedBotToken) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            GlassButton(
                                onClick = onToggleBotPause,
                                isPrimary = false,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 40.dp)
                            ) {
                                Text(
                                    text = if (botState == BotConnectionState.PAUSED) "Resume Polling" else "Pause Bot",
                                    fontSize = 11.sp,
                                    color = ThakkuColors.SilverAccent,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                            GlassButton(
                                onClick = onDisconnectBot,
                                isPrimary = false,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 40.dp)
                            ) {
                                Text(
                                    text = "Disconnect",
                                    fontSize = 11.sp,
                                    color = ThakkuColors.CoralRed,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }
        }

        // Connection B: Personal Telegram Account (TDLib) Card
        item {
            val isPersonalConnected = personalState == PersonalAuthState.READY || personalState == PersonalAuthState.AUTHORIZED
            val hasCreds = personalDiagnostics.apiIdConfigured && personalDiagnostics.apiHashConfigured
            val personalStatusLabel = when {
                isPersonalConnected -> "CONNECTED"
                personalDiagnostics.configState == TdLibConfigState.TDLIB_INIT_FAILED -> "TDLIB NATIVE MISSING"
                personalDiagnostics.configState == TdLibConfigState.AUTH_PENDING -> "AUTH PENDING"
                hasCreds -> "VAULT SAVED"
                else -> "NOT CONFIGURED"
            }

            GlassCard(
                shape = RoundedCornerShape(22.dp),
                isSelected = isPersonalConnected,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("tg_card_personal")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(Color(0x22FFFFFF))
                                    .border(1.dp, Color(0x33FFFFFF), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Person, contentDescription = null, tint = ThakkuColors.FrostedWhite, modifier = Modifier.size(20.dp))
                            }
                            Column {
                                Text("Personal Telegram Account", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = ThakkuColors.TextPrimary)
                                Text(
                                    text = if (personalProfile != null) {
                                        "${personalProfile.firstName} ${personalProfile.lastName}".trim() +
                                            (personalProfile.username?.let { " (@$it)" } ?: " (${personalProfile.phoneNumber})")
                                    } else {
                                        "TDLib Client • Local Keystore Credentials"
                                    },
                                    fontSize = 11.5.sp,
                                    color = if (personalProfile != null) ThakkuColors.SilverAccent else ThakkuColors.TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        ChronosStatusPill(
                            text = personalStatusLabel,
                            isHighlight = isPersonalConnected || hasCreds,
                            isAlert = personalDiagnostics.configState == TdLibConfigState.TDLIB_INIT_FAILED
                        )
                    }

                    Text(
                        text = buildString {
                            append("API ID: ${if (personalDiagnostics.apiIdConfigured) "Saved" else "Missing"}")
                            append(" • API Hash: ${if (personalDiagnostics.apiHashConfigured) "Saved" else "Missing"}")
                            append(" • TDLib: ${if (personalDiagnostics.nativeLibraryLoaded) "Ready" else "Binary Required"}")
                            append(" • Chats: ${userChats.count { it.isAuthorized }}/${userChats.size}")
                        },
                        fontSize = 11.sp,
                        color = ThakkuColors.TextMuted,
                        lineHeight = 15.sp
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GlassButton(
                            onClick = onOpenPersonalDetail,
                            isPrimary = true,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 44.dp)
                                .testTag("tg_open_personal_setup")
                        ) {
                            Text(
                                text = if (hasCreds) "Credentials & Auth" else "Configure API & Account",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = ThakkuColors.TextPrimary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        if (isPersonalConnected) {
                            GlassButton(
                                onClick = onLogoutPersonal,
                                isPrimary = false,
                                modifier = Modifier
                                    .weight(0.65f)
                                    .heightIn(min = 44.dp)
                            ) {
                                Text("Logout", fontSize = 11.5.sp, color = ThakkuColors.CoralRed, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }
        }

        item {
            Spacer(modifier = Modifier.height(2.dp))
            ChronosSectionHeader(title = "Configuration & Governance")
        }

        item {
            ChronosHubRow(
                title = "Chat Permissions",
                subtitle = "Per-chat ingestion, auto-reply, and memory isolation across Bot & Personal",
                icon = Icons.Default.VerifiedUser,
                badge = "${botChats.count { it.isAuthorized } + userChats.count { it.isAuthorized }} Active",
                testTag = "tg_nav_permissions",
                onClick = onOpenChatPermissions
            )
        }

        item {
            ChronosHubRow(
                title = "Policy & Autonomy",
                subtitle = "Selective AI summarization, reply drafting, and mandatory human approval gate",
                icon = Icons.Default.Security,
                testTag = "tg_nav_policy",
                onClick = onOpenPolicy
            )
        }

        item {
            ChronosHubRow(
                title = "Diagnostics & Message Stream",
                subtitle = "Bot polling/webhook state, TDLib initialization health, and recent messages",
                icon = Icons.Default.MonitorHeart,
                badge = "$recentMessageCount Msgs",
                testTag = "tg_nav_diagnostics",
                onClick = onOpenDiagnostics
            )
        }
    }
}

@Composable
private fun TelegramBotDetailScreen(
    botState: BotConnectionState,
    botUser: com.thakku.assistant.telegram.bot.TgUser?,
    botError: String?,
    botWebhookInfo: com.thakku.assistant.telegram.bot.TgWebhookInfo?,
    botLastConnectedAt: Long,
    hasConfiguredToken: Boolean,
    isKeystoreProtected: Boolean,
    tokenInput: String,
    onTokenInputChange: (String) -> Unit,
    isTokenMasked: Boolean,
    onToggleMask: () -> Unit,
    onPasteToken: () -> Unit,
    isTesting: Boolean,
    timeFormat: SimpleDateFormat,
    onValidateAndSave: () -> Unit,
    onTestSaved: () -> Unit,
    onTogglePause: () -> Unit,
    onClearWebhook: () -> Unit,
    onSyncUpdates: () -> Unit,
    onDisconnect: () -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("tg_bot_detail_list"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 28.dp)
    ) {
        item {
            GlassCard(shape = RoundedCornerShape(20.dp)) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Bot Status", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = ThakkuColors.TextPrimary)
                        ChronosStatusPill(
                            text = botState.name,
                            isHighlight = botState == BotConnectionState.CONNECTED,
                            isAlert = botState == BotConnectionState.ERROR || botState == BotConnectionState.WEBHOOK_ACTIVE
                        )
                    }
                    if (botUser != null) {
                        Text(
                            text = "Verified Identity: ${botUser.firstName} (@${botUser.username ?: botUser.id}) • ID ${botUser.id}",
                            fontSize = 12.sp,
                            color = ThakkuColors.SilverAccent
                        )
                    } else {
                        Text(
                            text = "No verified bot active. Obtain a token from @BotFather in Telegram.",
                            fontSize = 11.5.sp,
                            color = ThakkuColors.TextMuted
                        )
                    }
                    if (botLastConnectedAt > 0L) {
                        Text(
                            text = "Last verified connection: ${timeFormat.format(Date(botLastConnectedAt))}",
                            fontSize = 11.sp,
                            color = ThakkuColors.TextMuted
                        )
                    }
                    if (!botWebhookInfo?.url.isNullOrBlank()) {
                        Text(
                            text = "External webhook active: ${botWebhookInfo?.url} (long-polling paused to prevent 409 conflict)",
                            fontSize = 11.sp,
                            color = ThakkuColors.Amber
                        )
                    }
                }
            }
        }

        item {
            GlassCard(shape = RoundedCornerShape(20.dp)) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = if (hasConfiguredToken) "Replace Bot API Token" else "Enter Bot API Token",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = ThakkuColors.TextPrimary
                    )
                    Text(
                        text = "1. Open Telegram → search @BotFather → send /newbot.\n2. Copy the HTTP API token and paste it below.",
                        fontSize = 11.5.sp,
                        color = ThakkuColors.TextMuted,
                        lineHeight = 16.sp
                    )

                    GlassTextField(
                        value = tokenInput,
                        onValueChange = onTokenInputChange,
                        placeholder = "123456789:ABCdefGhIJKlmNoPQRsTUVwxyZ",
                        singleLine = true,
                        visualTransformation = if (isTokenMasked) PasswordVisualTransformation() else VisualTransformation.None,
                        trailingIcon = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = onPasteToken, modifier = Modifier.size(36.dp)) {
                                    Icon(Icons.Default.ContentPaste, contentDescription = "Paste Token", tint = ThakkuColors.SilverAccent, modifier = Modifier.size(18.dp))
                                }
                                IconButton(
                                    onClick = onToggleMask,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .testTag("tg_bot_token_visibility")
                                ) {
                                    Icon(
                                        imageVector = if (isTokenMasked) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                        contentDescription = if (isTokenMasked) "Reveal Token" else "Hide Token",
                                        tint = ThakkuColors.SilverAccent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("tg_bot_token_input")
                    )

                    if (!botError.isNullOrBlank()) {
                        Text(
                            text = botError,
                            fontSize = 11.sp,
                            color = ThakkuColors.CoralRed,
                            lineHeight = 15.sp
                        )
                    }

                    Text(
                        text = if (isKeystoreProtected) {
                            "Storage: Hardware-backed Android Keystore AES-256-GCM. Never logged or sent to AI."
                        } else {
                            "Storage: Encrypted local vault. Never logged or sent to AI."
                        },
                        fontSize = 10.5.sp,
                        color = ThakkuColors.SilverAccent
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GlassButton(
                            onClick = onValidateAndSave,
                            isPrimary = true,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 46.dp)
                                .testTag("tg_bot_save_button")
                        ) {
                            Text("Validate & Connect", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = ThakkuColors.TextPrimary, maxLines = 1, softWrap = false)
                        }

                        if (hasConfiguredToken) {
                            GlassButton(
                                onClick = onTestSaved,
                                isPrimary = false,
                                modifier = Modifier
                                    .weight(0.8f)
                                    .heightIn(min = 46.dp)
                                    .testTag("tg_bot_test_button")
                            ) {
                                Text(if (isTesting) "Testing..." else "Test API", fontSize = 12.sp, color = ThakkuColors.FrostedWhite, maxLines = 1, softWrap = false)
                            }
                        }
                    }

                    if (hasConfiguredToken) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            GlassButton(
                                onClick = onTogglePause,
                                isPrimary = false,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 42.dp)
                            ) {
                                Text(
                                    text = if (botState == BotConnectionState.PAUSED) "Resume" else "Pause",
                                    fontSize = 11.5.sp,
                                    color = ThakkuColors.SilverAccent,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                            GlassButton(
                                onClick = onSyncUpdates,
                                isPrimary = false,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 42.dp)
                            ) {
                                Text("Sync Now", fontSize = 11.5.sp, color = ThakkuColors.FrostedWhite, maxLines = 1, softWrap = false)
                            }
                        }

                        if (botState == BotConnectionState.WEBHOOK_ACTIVE) {
                            GlassButton(
                                onClick = onClearWebhook,
                                isPrimary = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 44.dp)
                            ) {
                                Text("Clear External Webhook & Enable Polling", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = ThakkuColors.TextPrimary)
                            }
                        }

                        GlassButton(
                            onClick = onDisconnect,
                            isPrimary = false,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 42.dp)
                        ) {
                            Text("Disconnect Bot & Wipe Token", fontSize = 11.5.sp, color = ThakkuColors.CoralRed)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TelegramPersonalDetailScreen(
    personalState: PersonalAuthState,
    personalProfile: com.thakku.assistant.telegram.personal.TelegramAccountProfile?,
    personalStatusMsg: String?,
    personalDiagnostics: com.thakku.assistant.telegram.personal.TdLibAuthDiagnostics,
    notificationFallbackEnabled: Boolean,
    hasSavedCredentials: Boolean,
    isKeystoreProtected: Boolean,
    apiIdInput: String,
    onApiIdChange: (String) -> Unit,
    apiHashInput: String,
    onApiHashChange: (String) -> Unit,
    isApiHashMasked: Boolean,
    onToggleHashVisibility: () -> Unit,
    onPasteHash: () -> Unit,
    validationError: String?,
    isTestingConfig: Boolean,
    phoneInput: String,
    onPhoneChange: (String) -> Unit,
    codeInput: String,
    onCodeChange: (String) -> Unit,
    passwordInput: String,
    onPasswordChange: (String) -> Unit,
    onSaveCredentials: () -> Unit,
    onTestConfiguration: () -> Unit,
    onClearCredentials: () -> Unit,
    onSubmitPhone: () -> Unit,
    onSubmitCode: () -> Unit,
    onSubmitPassword: () -> Unit,
    onCancelAuth: () -> Unit,
    onLogout: () -> Unit,
    onToggleFallback: (Boolean) -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("tg_personal_detail_list"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 32.dp)
    ) {
        // Section 1: In-App Keystore API Credentials (NO env vars, NO AI Studio secrets)
        item {
            GlassCard(shape = RoundedCornerShape(20.dp)) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Telegram API Credentials", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = ThakkuColors.TextPrimary)
                            Text(
                                text = "From my.telegram.org → API development tools",
                                fontSize = 11.sp,
                                color = ThakkuColors.TextMuted
                            )
                        }
                        ChronosStatusPill(
                            text = when (personalDiagnostics.configState) {
                                TdLibConfigState.PERSONAL_CONNECTED -> "CONNECTED"
                                TdLibConfigState.TDLIB_INIT_SUCCESS -> "TDLIB READY"
                                TdLibConfigState.TDLIB_INIT_FAILED -> "INIT FAILED"
                                TdLibConfigState.CREDENTIALS_SAVED -> "SAVED"
                                TdLibConfigState.AUTH_PENDING -> "AUTH PENDING"
                                TdLibConfigState.CREDENTIALS_NOT_CONFIGURED -> "UNCONFIGURED"
                            },
                            isHighlight = hasSavedCredentials,
                            isAlert = personalDiagnostics.configState == TdLibConfigState.TDLIB_INIT_FAILED
                        )
                    }

                    Text(
                        text = if (isKeystoreProtected) {
                            "Vault: Android Keystore AES-256-GCM (local device only — never uploaded or placed in env vars)."
                        } else {
                            "Vault: Encrypted local device storage (never uploaded or placed in env vars)."
                        },
                        fontSize = 10.5.sp,
                        color = ThakkuColors.SilverAccent,
                        lineHeight = 14.5.sp
                    )

                    Text("Telegram API ID (Numeric)", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = ThakkuColors.TextSecondary)
                    GlassTextField(
                        value = apiIdInput,
                        onValueChange = onApiIdChange,
                        placeholder = if (personalDiagnostics.apiIdConfigured) "Saved in Keystore (enter new ID to replace)" else "e.g. 12345678",
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("tdlib_api_id_input")
                    )

                    Text("Telegram API Hash (Hex Secret)", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = ThakkuColors.TextSecondary)
                    GlassTextField(
                        value = apiHashInput,
                        onValueChange = onApiHashChange,
                        placeholder = if (personalDiagnostics.apiHashConfigured) "Saved in Keystore (paste new hash to replace)" else "32-character hex API hash",
                        singleLine = true,
                        visualTransformation = if (isApiHashMasked) PasswordVisualTransformation() else VisualTransformation.None,
                        trailingIcon = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = onPasteHash, modifier = Modifier.size(36.dp)) {
                                    Icon(Icons.Default.ContentPaste, contentDescription = "Paste API Hash", tint = ThakkuColors.SilverAccent, modifier = Modifier.size(18.dp))
                                }
                                IconButton(
                                    onClick = onToggleHashVisibility,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .testTag("tdlib_hash_visibility_toggle")
                                ) {
                                    Icon(
                                        imageVector = if (isApiHashMasked) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                        contentDescription = if (isApiHashMasked) "Reveal API Hash" else "Hide API Hash",
                                        tint = ThakkuColors.SilverAccent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("tdlib_api_hash_input")
                    )

                    val activeMsg = validationError
                        ?: personalDiagnostics.lastConfigTestMessage
                        ?: personalDiagnostics.currentError
                    if (!activeMsg.isNullOrBlank()) {
                        val isErr = validationError != null ||
                            personalDiagnostics.configState == TdLibConfigState.TDLIB_INIT_FAILED ||
                            activeMsg.contains("failed", ignoreCase = true) ||
                            activeMsg.contains("invalid", ignoreCase = true) ||
                            activeMsg.contains("missing", ignoreCase = true) ||
                            activeMsg.contains("cannot be", ignoreCase = true)
                        Text(
                            text = activeMsg,
                            fontSize = 11.sp,
                            color = if (isErr) ThakkuColors.CoralRed else ThakkuColors.SilverAccent,
                            lineHeight = 15.sp
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GlassButton(
                            onClick = onSaveCredentials,
                            isPrimary = true,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 46.dp)
                                .testTag("tdlib_save_credentials_button")
                        ) {
                            Text("Save Credentials", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = ThakkuColors.TextPrimary, maxLines = 1, softWrap = false)
                        }

                        GlassButton(
                            onClick = onTestConfiguration,
                            isPrimary = false,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 46.dp)
                                .testTag("tdlib_test_config_button")
                        ) {
                            Text(if (isTestingConfig) "Testing..." else "Test Config", fontSize = 11.5.sp, color = ThakkuColors.TextPrimary, maxLines = 1, softWrap = false)
                        }
                    }

                    if (hasSavedCredentials) {
                        GlassButton(
                            onClick = onClearCredentials,
                            isPrimary = false,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 42.dp)
                                .testTag("tdlib_clear_credentials_button")
                        ) {
                            Text("Clear Credentials", fontSize = 11.5.sp, color = ThakkuColors.CoralRed, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }

        // Section 2: TDLib Authentication State Machine
        item {
            GlassCard(shape = RoundedCornerShape(20.dp)) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Account Authentication (TDLib)", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = ThakkuColors.TextPrimary)
                        ChronosStatusPill(
                            text = personalState.name,
                            isHighlight = personalState == PersonalAuthState.READY || personalState == PersonalAuthState.AUTHORIZED,
                            isAlert = personalState == PersonalAuthState.BLOCKED_MISSING_PREREQUISITES || personalState == PersonalAuthState.ERROR
                        )
                    }

                    Text(
                        text = "TDLib Runtime: ${personalDiagnostics.tdlibInitStatus.label}",
                        fontSize = 11.sp,
                        color = if (personalDiagnostics.tdlibInitStatus == TdLibInitStatus.READY) ThakkuColors.FrostedWhite else ThakkuColors.Amber
                    )

                    when (personalState) {
                        PersonalAuthState.READY, PersonalAuthState.AUTHORIZED -> {
                            Text(
                                text = "Signed in as ${personalProfile?.firstName ?: "Owner"} (${personalProfile?.phoneNumber ?: "Verified"})",
                                fontSize = 12.5.sp,
                                color = ThakkuColors.FrostedWhite
                            )
                            GlassButton(
                                onClick = onLogout,
                                isPrimary = false,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 44.dp)
                            ) {
                                Text("Log Out Personal Session", fontSize = 12.sp, color = ThakkuColors.CoralRed)
                            }
                        }

                        PersonalAuthState.WAIT_CODE -> {
                            Text(
                                text = personalStatusMsg ?: "Enter the verification code delivered by Telegram.",
                                fontSize = 12.sp,
                                color = ThakkuColors.TextSecondary
                            )
                            Text(
                                text = "Delivery: ${personalDiagnostics.codeDeliveryType.displayName}" +
                                    if (personalDiagnostics.retryTimeoutSeconds > 0) " • Resend in ${personalDiagnostics.retryTimeoutSeconds}s" else "",
                                fontSize = 11.sp,
                                color = ThakkuColors.SilverAccent
                            )
                            GlassTextField(
                                value = codeInput,
                                onValueChange = onCodeChange,
                                placeholder = "Enter login code",
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                GlassButton(
                                    onClick = onSubmitCode,
                                    isPrimary = true,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 46.dp)
                                        .testTag("connect_personal_button")
                                ) {
                                    Text("Submit Code", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = ThakkuColors.TextPrimary)
                                }
                                GlassButton(onClick = onCancelAuth, isPrimary = false, modifier = Modifier.weight(0.6f).heightIn(min = 46.dp)) {
                                    Text("Cancel", fontSize = 12.sp, color = ThakkuColors.TextMuted)
                                }
                            }
                        }

                        PersonalAuthState.WAIT_PASSWORD -> {
                            Text(
                                text = "Two-Step Verification password required" +
                                    if (personalDiagnostics.passwordHint.isNotBlank()) " (Hint: ${personalDiagnostics.passwordHint})" else ".",
                                fontSize = 12.sp,
                                color = ThakkuColors.TextSecondary
                            )
                            GlassTextField(
                                value = passwordInput,
                                onValueChange = onPasswordChange,
                                placeholder = "Cloud Password",
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                GlassButton(
                                    onClick = onSubmitPassword,
                                    isPrimary = true,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 46.dp)
                                        .testTag("connect_personal_button")
                                ) {
                                    Text("Verify Password", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = ThakkuColors.TextPrimary)
                                }
                                GlassButton(onClick = onCancelAuth, isPrimary = false, modifier = Modifier.weight(0.6f).heightIn(min = 46.dp)) {
                                    Text("Cancel", fontSize = 12.sp, color = ThakkuColors.TextMuted)
                                }
                            }
                        }

                        else -> {
                            Text(
                                text = "Phone number with international country code (e.g. +91XXXXXXXXXX):",
                                fontSize = 11.5.sp,
                                color = ThakkuColors.TextMuted
                            )
                            GlassTextField(
                                value = phoneInput,
                                onValueChange = onPhoneChange,
                                placeholder = "+919876543210",
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("tdlib_phone_input")
                            )
                            if (!personalDiagnostics.phoneValidationError.isNullOrBlank()) {
                                Text(
                                    text = personalDiagnostics.phoneValidationError,
                                    fontSize = 11.sp,
                                    color = ThakkuColors.CoralRed
                                )
                            }
                            GlassButton(
                                onClick = onSubmitPhone,
                                isPrimary = hasSavedCredentials,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 46.dp)
                                    .testTag("connect_personal_button")
                            ) {
                                Icon(Icons.Default.Login, contentDescription = null, tint = ThakkuColors.FrostedWhite, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Connect Personal Account", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = ThakkuColors.TextPrimary)
                            }
                        }
                    }
                }
            }
        }

        // Section 3: Separate Notification Fallback
        item {
            GlassCard(shape = RoundedCornerShape(18.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(
                            text = "Notification Fallback (Separate from TDLib)",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = ThakkuColors.TextPrimary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Observe incoming Telegram notifications passively when TDLib is unavailable.",
                            fontSize = 11.sp,
                            color = ThakkuColors.TextMuted,
                            lineHeight = 15.sp
                        )
                    }
                    Switch(
                        checked = notificationFallbackEnabled,
                        onCheckedChange = onToggleFallback,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = ThakkuColors.FrostedWhite,
                            checkedTrackColor = ThakkuColors.SilverAccent,
                            uncheckedThumbColor = ThakkuColors.TextMuted,
                            uncheckedTrackColor = ThakkuColors.GlassSurfaceDark
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun TelegramChatPermissionsScreen(
    botChats: List<TelegramBotChatEntity>,
    userChats: List<TelegramUserChatEntity>,
    onToggleBotAuth: (String, Boolean) -> Unit,
    onToggleBotAutoReply: (String, Boolean) -> Unit,
    onToggleUserAuth: (String, Boolean) -> Unit,
    onToggleUserAutoReply: (String, Boolean) -> Unit,
    onToggleUserMemoryExclusion: (String, Boolean) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        item {
            Text(
                text = "Connected does not mean authorized. Newly discovered Bot or Personal chats default to disabled until granted below.",
                fontSize = 11.5.sp,
                color = ThakkuColors.TextMuted,
                lineHeight = 16.sp
            )
        }

        if (botChats.isEmpty() && userChats.isEmpty()) {
            item {
                ChronosEmptyState(
                    icon = Icons.Default.VerifiedUser,
                    title = "No Telegram Chats Discovered",
                    subtitle = "Send a message to your connected Bot or link your Personal account to authorize specific chats."
                )
            }
        }

        if (botChats.isNotEmpty()) {
            item { ChronosSectionHeader(title = "Bot API Chats (${botChats.size})") }
            items(botChats, key = { "bot-${it.chatId}" }) { chat ->
                ChatPermissionCard(
                    title = chat.title,
                    subtitle = "Bot Chat #${chat.chatId} • ${chat.chatType.uppercase()}",
                    isAuthorized = chat.isAuthorized,
                    isAutoReply = chat.isAutoReplyEnabled,
                    isExcludedFromMemory = false,
                    showMemoryToggle = false,
                    onToggleAuth = { onToggleBotAuth(chat.chatId, it) },
                    onToggleAutoReply = { onToggleBotAutoReply(chat.chatId, it) },
                    onToggleMemoryExclusion = {}
                )
            }
        }

        if (userChats.isNotEmpty()) {
            item { ChronosSectionHeader(title = "Personal TDLib Chats (${userChats.size})") }
            items(userChats, key = { "user-${it.chatId}" }) { chat ->
                ChatPermissionCard(
                    title = chat.title,
                    subtitle = "Personal Chat #${chat.chatId} • ${chat.chatType.uppercase()}",
                    isAuthorized = chat.isAuthorized,
                    isAutoReply = chat.isAutoReplyEnabled,
                    isExcludedFromMemory = chat.isExcludedFromMemory,
                    showMemoryToggle = true,
                    onToggleAuth = { onToggleUserAuth(chat.chatId, it) },
                    onToggleAutoReply = { onToggleUserAutoReply(chat.chatId, it) },
                    onToggleMemoryExclusion = { onToggleUserMemoryExclusion(chat.chatId, it) }
                )
            }
        }
    }
}

@Composable
private fun TelegramPolicyScreen(
    allowRead: Boolean,
    onReadChange: (Boolean) -> Unit,
    allowSummarize: Boolean,
    onSummarizeChange: (Boolean) -> Unit,
    allowDraft: Boolean,
    onDraftChange: (Boolean) -> Unit,
    allowSendApproval: Boolean,
    onSendApprovalChange: (Boolean) -> Unit,
    allowExtractTasks: Boolean,
    onExtractTasksChange: (Boolean) -> Unit,
    allowMemory: Boolean,
    onMemoryChange: (Boolean) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        item {
            Text(
                text = "Configure global AI capabilities for authorized Telegram chats. Outgoing dispatches remain gated by the central CHRONOS permission engine.",
                fontSize = 11.5.sp,
                color = ThakkuColors.TextMuted,
                lineHeight = 16.sp
            )
        }
        item {
            GlassCard(shape = RoundedCornerShape(18.dp)) {
                Column(modifier = Modifier.padding(14.dp)) {
                    PolicySwitchRow("Read Authorized Messages", "Allow Chronos to ingest messages from explicitly approved chats", allowRead, onReadChange)
                    PolicySwitchRow("Summarize Unread Threads", "Permit AI to create concise digests of long discussions", allowSummarize, onSummarizeChange)
                    PolicySwitchRow("Draft Proposed Replies", "Allow AI to compose reply drafts for user review", allowDraft, onDraftChange)
                    PolicySwitchRow("Send Replies (Human Gate)", "Strictly require human approval before any message is dispatched", allowSendApproval, onSendApprovalChange)
                    PolicySwitchRow("Extract Tasks & Deadlines", "Propose tasks and reminders from detected deadlines", allowExtractTasks, onExtractTasksChange)
                    PolicySwitchRow("Retain Facts in Memory", "Store non-sensitive continuity facts in isolated Telegram memory boundaries", allowMemory, onMemoryChange)
                }
            }
        }
    }
}

@Composable
private fun TelegramDiagnosticsScreen(
    diagState: com.thakku.assistant.background.BackgroundDiagnosticState,
    botState: BotConnectionState,
    personalDiagnostics: com.thakku.assistant.telegram.personal.TdLibAuthDiagnostics,
    messages: List<TelegramMessageEntity>,
    timeFormat: SimpleDateFormat
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        item { ChronosSectionHeader(title = "Telegram Bot API Diagnostics") }
        item {
            GlassCard(shape = RoundedCornerShape(16.dp)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    DiagLine("Connection State", botState.name)
                    DiagLine("Token State", diagState.botTokenValidationState)
                    DiagLine("Receiver Mode", diagState.botUpdateMode)
                    DiagLine("External Webhook", if (diagState.botWebhookUrlConfigured) "Active (Polling paused)" else "None")
                    DiagLine("Last Update Received", if (diagState.botLastUpdateReceivedTs > 0L) timeFormat.format(Date(diagState.botLastUpdateReceivedTs)) else "None yet")
                    DiagLine("Last sendMessage", diagState.botLastSendMessageResult)
                    if (diagState.botLastError.isNotBlank()) {
                        Text("Last Error: ${diagState.botLastError}", fontSize = 11.sp, color = ThakkuColors.CoralRed)
                    }
                }
            }
        }

        item { ChronosSectionHeader(title = "Personal Telegram (TDLib) Diagnostics") }
        item {
            GlassCard(shape = RoundedCornerShape(16.dp)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    DiagLine("API ID Configured", if (personalDiagnostics.apiIdConfigured) "YES (Keystore)" else "NO")
                    DiagLine("API Hash Configured", if (personalDiagnostics.apiHashConfigured) "YES (Keystore)" else "NO")
                    DiagLine("TDLib Native Library", personalDiagnostics.tdlibInitStatus.label)
                    DiagLine("Auth State", personalDiagnostics.authState.name)
                    DiagLine("Code Delivery", personalDiagnostics.codeDeliveryType.displayName)
                    DiagLine("Session State", diagState.tdlibSessionState)
                    if (diagState.tdlibLastError.isNotBlank()) {
                        Text("Last Error: ${diagState.tdlibLastError}", fontSize = 11.sp, color = ThakkuColors.CoralRed)
                    }
                }
            }
        }

        item { ChronosSectionHeader(title = "Recent Telegram Stream (${messages.size})") }
        if (messages.isEmpty()) {
            item {
                ChronosEmptyState(
                    icon = Icons.Default.Forum,
                    title = "No Telegram Messages Logged",
                    subtitle = "Messages ingested through authorized Bot or Personal chats will appear here."
                )
            }
        } else {
            items(messages, key = { it.id }) { msg ->
                GlassCard(shape = RoundedCornerShape(14.dp)) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                text = "${msg.senderName} [${msg.sourceMode}]",
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = ThakkuColors.TextPrimary
                            )
                            Text(
                                text = timeFormat.format(Date(msg.timestamp)),
                                fontSize = 10.sp,
                                color = ThakkuColors.TextMuted
                            )
                        }
                        Text(msg.text, fontSize = 11.5.sp, color = ThakkuColors.TextSecondary, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagLine(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, fontSize = 11.5.sp, color = ThakkuColors.TextMuted)
        Text(value, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = ThakkuColors.TextPrimary)
    }
}

@Composable
private fun ChatPermissionCard(
    title: String,
    subtitle: String,
    isAuthorized: Boolean,
    isAutoReply: Boolean,
    isExcludedFromMemory: Boolean,
    showMemoryToggle: Boolean,
    onToggleAuth: (Boolean) -> Unit,
    onToggleAutoReply: (Boolean) -> Unit,
    onToggleMemoryExclusion: (Boolean) -> Unit
) {
    GlassCard(shape = RoundedCornerShape(16.dp)) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = ThakkuColors.TextPrimary)
                    Text(subtitle, fontSize = 10.5.sp, color = ThakkuColors.TextMuted)
                }
                ChronosStatusPill(
                    text = if (isAuthorized) "AUTHORIZED" else "LOCKED",
                    isHighlight = isAuthorized
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Ingestion Enabled", fontSize = 11.5.sp, color = ThakkuColors.TextSecondary)
                Switch(
                    checked = isAuthorized,
                    onCheckedChange = onToggleAuth,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = ThakkuColors.FrostedWhite,
                        checkedTrackColor = ThakkuColors.SilverAccent,
                        uncheckedThumbColor = ThakkuColors.TextMuted,
                        uncheckedTrackColor = ThakkuColors.GlassSurfaceDark
                    )
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Auto-Reply Enabled", fontSize = 11.5.sp, color = ThakkuColors.TextSecondary)
                Switch(
                    checked = isAutoReply,
                    onCheckedChange = onToggleAutoReply,
                    enabled = isAuthorized,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = ThakkuColors.FrostedWhite,
                        checkedTrackColor = ThakkuColors.SilverAccent,
                        uncheckedThumbColor = ThakkuColors.TextMuted,
                        uncheckedTrackColor = ThakkuColors.GlassSurfaceDark
                    )
                )
            }

            if (showMemoryToggle) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Exclude From Memory", fontSize = 11.5.sp, color = ThakkuColors.TextSecondary)
                    Switch(
                        checked = isExcludedFromMemory,
                        onCheckedChange = onToggleMemoryExclusion,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = ThakkuColors.FrostedWhite,
                            checkedTrackColor = ThakkuColors.SilverAccent,
                            uncheckedThumbColor = ThakkuColors.TextMuted,
                            uncheckedTrackColor = ThakkuColors.GlassSurfaceDark
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun PolicySwitchRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, color = ThakkuColors.TextPrimary)
            Text(description, fontSize = 10.5.sp, color = ThakkuColors.TextMuted, lineHeight = 14.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = ThakkuColors.FrostedWhite,
                checkedTrackColor = ThakkuColors.SilverAccent,
                uncheckedThumbColor = ThakkuColors.TextMuted,
                uncheckedTrackColor = ThakkuColors.GlassSurfaceDark
            )
        )
    }
}
