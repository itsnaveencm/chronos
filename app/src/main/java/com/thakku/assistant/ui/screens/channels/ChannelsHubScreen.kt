package com.thakku.assistant.ui.screens.channels

import android.content.Context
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thakku.assistant.background.BackgroundDiagnosticTracker
import com.thakku.assistant.gmail.GmailAuthStatus
import com.thakku.assistant.telegram.bot.BotConnectionState
import com.thakku.assistant.telegram.bot.TelegramBotManager
import com.thakku.assistant.telegram.personal.PersonalAuthState
import com.thakku.assistant.telegram.personal.TelegramPersonalManager
import com.thakku.assistant.ui.components.*
import com.thakku.assistant.ui.theme.ChronosTextStyles
import com.thakku.assistant.ui.theme.ThakkuColors
import com.thakku.assistant.viewmodel.ThakkuViewModel
import com.thakku.assistant.workspace.WhatsAppNotificationListenerService
import kotlinx.coroutines.launch

enum class ChannelRoute {
    HUB,
    WHATSAPP,
    TELEGRAM,
    GMAIL,
    SMS
}

/**
 * HUB 2: CHANNELS
 * Clean vertical stack of 4 full-width AMOLED bento cards (WhatsApp, Telegram, Gmail, SMS),
 * routing to dedicated drill-down Control Rooms wired directly to existing backend state flows.
 */
@Composable
fun ChannelsHubScreen(
    viewModel: ThakkuViewModel,
    initialRoute: ChannelRoute = ChannelRoute.HUB,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var currentRoute by remember(initialRoute) { mutableStateOf(initialRoute) }

    val diagTracker = remember { BackgroundDiagnosticTracker.getInstance(context) }
    val diagState by diagTracker.state.collectAsState()
    val isKillSwitchActive by viewModel.isKillSwitchActive.collectAsState()

    val contacts by viewModel.contactsManager.contacts.collectAsState()
    val isReplyToAll by viewModel.contactsManager.isReplyToAllEnabled.collectAsState()
    val ownerMode by viewModel.ownerMode.collectAsState()
    val whatsAppThreads by viewModel.autoResponderManager.whatsAppMessages.collectAsState()

    val botManager = remember { TelegramBotManager.getInstance(context) }
    val personalManager = remember { TelegramPersonalManager.getInstance(context) }
    val botState by botManager.connectionState.collectAsState()
    val personalState by personalManager.authState.collectAsState()
    val botChats by viewModel.telegramBotChats.collectAsState()
    val userChats by viewModel.telegramUserChats.collectAsState()

    val gmailStatus by viewModel.gmailManager.authStatus.collectAsState()
    val gmailEmails by viewModel.gmailManager.emails.collectAsState()
    val gmailAccount by viewModel.gmailManager.accountEmail.collectAsState()

    val smsEngine = viewModel.smsReminderEngine
    val smsAutonomy by smsEngine.autonomyLevel.collectAsState()
    val recentSms by smsEngine.recentSms.collectAsState()

    val channelPrefs = remember { context.getSharedPreferences("chronos_channel_master_prefs", Context.MODE_PRIVATE) }
    var gmailScanEnabled by remember { mutableStateOf(channelPrefs.getBoolean("gmail_scan_enabled", true)) }
    var smsRadarEnabled by remember { mutableStateOf(channelPrefs.getBoolean("sms_radar_enabled", true)) }

    LaunchedEffect(currentRoute) {
        val granted = WhatsAppNotificationListenerService.isNotificationAccessGranted(context)
        val connected = WhatsAppNotificationListenerService.instance != null
        diagTracker.refreshSystemStatus(granted, connected)
        smsEngine.refreshDiagnostics()
    }

    BackHandler(enabled = currentRoute != ChannelRoute.HUB) {
        currentRoute = ChannelRoute.HUB
    }

    when (currentRoute) {
        ChannelRoute.WHATSAPP -> {
            WhatsAppControlRoom(
                viewModel = viewModel,
                onBack = { currentRoute = ChannelRoute.HUB },
                modifier = modifier
            )
        }
        ChannelRoute.TELEGRAM -> {
            TelegramControlRoom(
                viewModel = viewModel,
                onBack = { currentRoute = ChannelRoute.HUB },
                modifier = modifier
            )
        }
        ChannelRoute.GMAIL -> {
            GmailIntelligenceRoom(
                viewModel = viewModel,
                onBack = { currentRoute = ChannelRoute.HUB },
                modifier = modifier
            )
        }
        ChannelRoute.SMS -> {
            SmsRadarRoom(
                viewModel = viewModel,
                onBack = { currentRoute = ChannelRoute.HUB },
                modifier = modifier
            )
        }
        ChannelRoute.HUB -> {
            val enabledContactsCount = contacts.count { it.isAutoReplyEnabled }
            val waConnected = diagState.isNotificationAccessGranted && diagState.isListenerConnected && !isKillSwitchActive
            val waBadge = when {
                isKillSwitchActive -> "OFFLINE"
                !diagState.isNotificationAccessGranted -> "NO ACCESS"
                diagState.isListenerConnected -> "LISTENING"
                else -> "STANDBY"
            }

            val tgActive = (botState == BotConnectionState.CONNECTED || personalState == PersonalAuthState.AUTHORIZED) && !isKillSwitchActive
            val tgBadge = when {
                isKillSwitchActive -> "OFFLINE"
                botState == BotConnectionState.CONNECTED && personalState == PersonalAuthState.AUTHORIZED -> "DUAL LIVE"
                personalState == PersonalAuthState.AUTHORIZED -> "TDLIB LIVE"
                botState == BotConnectionState.CONNECTED -> "BOT LIVE"
                botState == BotConnectionState.PAUSED -> "PAUSED"
                else -> "SETUP"
            }
            val tgChatsCount = botChats.size + userChats.size

            val unreadEmails = gmailEmails.count { it.isUnread }
            val gmailBadge = when (gmailStatus) {
                GmailAuthStatus.TOKEN_VALID -> "TOKEN VALID"
                GmailAuthStatus.NEEDS_CONSENT -> "CONSENT"
                GmailAuthStatus.TOKEN_EXPIRED -> "REFRESH REQ"
                GmailAuthStatus.OFFLINE -> "OFFLINE"
                GmailAuthStatus.CONNECTING -> "SYNCING"
                GmailAuthStatus.ERROR -> "ERROR"
                GmailAuthStatus.DISCONNECTED -> "NOT LINKED"
            }

            val smsPermOk = smsEngine.hasReadOnlySmsPermissions()
            val smsBadge = when {
                isKillSwitchActive -> "OFFLINE"
                smsPermOk && smsRadarEnabled -> "READ-ONLY LIVE"
                smsPermOk -> "PAUSED"
                else -> "NEEDS PERM"
            }

            AtmosphericBackground(modifier = modifier.fillMaxSize()) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("channels_hub_list"),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item(key = "channels_header") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "CHANNELS",
                                style = MaterialTheme.typography.headlineLarge.copy(
                                    color = ThakkuColors.TextPrimary
                                )
                            )
                            Text(
                                text = "COMMUNICATION & SIGNAL CONTROL ROOMS",
                                style = ChronosTextStyles.dotStatusSubtitle.copy(
                                    fontSize = 10.sp,
                                    color = ThakkuColors.TitaniumMuted
                                )
                            )
                        }
                    }

                    // 1. WHATSAPP BENTO CARD
                    item(key = "channel_whatsapp") {
                        ChannelMasterBentoCard(
                            title = "WhatsApp",
                            subtitle = "Natural Conversation & Passive Response Engine • Mode: ${ownerMode.name}",
                            icon = Icons.Default.ChatBubbleOutline,
                            connectionBadge = waBadge,
                            isConnected = waConnected,
                            isAlert = !diagState.isNotificationAccessGranted,
                            pillTags = listOf(
                                "$enabledContactsCount Active Contacts",
                                "${whatsAppThreads.size} Threads"
                            ),
                            toggleChecked = isReplyToAll || enabledContactsCount > 0,
                            onToggleChange = { enabled ->
                                viewModel.contactsManager.setAutoReplyToAll(enabled)
                            },
                            testTag = "channel_card_whatsapp",
                            onClick = { currentRoute = ChannelRoute.WHATSAPP }
                        )
                    }

                    // 2. TELEGRAM BENTO CARD
                    item(key = "channel_telegram") {
                        ChannelMasterBentoCard(
                            title = "Telegram",
                            subtitle = "Dual-Channel: Official Bot API + Personal Account (TDLib arm64-v8a)",
                            icon = Icons.Default.Send,
                            connectionBadge = tgBadge,
                            isConnected = tgActive,
                            isAlert = botState == BotConnectionState.ERROR,
                            pillTags = listOf(
                                "Bot: ${botState.name}",
                                if (tgChatsCount > 0) "$tgChatsCount Chats" else "TDLib: ${personalState.name}"
                            ),
                            toggleChecked = botState == BotConnectionState.CONNECTED,
                            onToggleChange = { enable ->
                                if (enable) {
                                    scope.launch { botManager.resume() }
                                } else {
                                    botManager.pause()
                                }
                            },
                            testTag = "channel_card_telegram",
                            onClick = { currentRoute = ChannelRoute.TELEGRAM }
                        )
                    }

                    // 3. GMAIL BENTO CARD
                    item(key = "channel_gmail") {
                        ChannelMasterBentoCard(
                            title = "Gmail",
                            subtitle = gmailAccount?.let { "Read-Only OAuth ($it) • Local-Only Isolated" }
                                ?: "Read-Only OAuth 2.0 (gmail.readonly) & MIME Digest Reader",
                            icon = Icons.Default.MailOutline,
                            connectionBadge = gmailBadge,
                            isConnected = gmailStatus == GmailAuthStatus.TOKEN_VALID,
                            isAlert = gmailStatus == GmailAuthStatus.TOKEN_EXPIRED || gmailStatus == GmailAuthStatus.ERROR,
                            pillTags = listOf(
                                "$unreadEmails Unread",
                                "${gmailEmails.size} Synced"
                            ),
                            toggleChecked = gmailScanEnabled && gmailStatus == GmailAuthStatus.TOKEN_VALID,
                            onToggleChange = { enable ->
                                gmailScanEnabled = enable
                                channelPrefs.edit().putBoolean("gmail_scan_enabled", enable).apply()
                                if (enable) {
                                    scope.launch { viewModel.gmailManager.connectAndSync() }
                                }
                            },
                            testTag = "channel_card_gmail",
                            onClick = { currentRoute = ChannelRoute.GMAIL }
                        )
                    }

                    // 4. SMS BENTO CARD
                    item(key = "channel_sms") {
                        ChannelMasterBentoCard(
                            title = "SMS Radar",
                            subtitle = "Strictly Read-Only Shield (Zero SEND_SMS) • Intelligent Reminder Engine",
                            icon = Icons.Default.Sms,
                            connectionBadge = smsBadge,
                            isConnected = smsPermOk && smsRadarEnabled && !isKillSwitchActive,
                            isAlert = !smsPermOk,
                            pillTags = listOf(
                                "READ-ONLY SHIELD",
                                smsAutonomy.label,
                                "${recentSms.size} Logged"
                            ),
                            toggleChecked = smsRadarEnabled && smsPermOk,
                            onToggleChange = { enable ->
                                smsRadarEnabled = enable
                                channelPrefs.edit().putBoolean("sms_radar_enabled", enable).apply()
                                if (!smsPermOk) {
                                    currentRoute = ChannelRoute.SMS
                                }
                            },
                            testTag = "channel_card_sms",
                            onClick = { currentRoute = ChannelRoute.SMS }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChannelMasterBentoCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    connectionBadge: String,
    isConnected: Boolean,
    isAlert: Boolean,
    pillTags: List<String>,
    toggleChecked: Boolean,
    onToggleChange: (Boolean) -> Unit,
    testTag: String,
    onClick: () -> Unit
) {
    BentoCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag),
        isHighlighted = isConnected,
        onClick = onClick,
        contentPadding = PaddingValues(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (isConnected) ThakkuColors.MutedLavenderTint else ThakkuColors.BentoSurfaceElevated)
                    .border(
                        1.dp,
                        if (isConnected) ThakkuColors.MutedLavenderBorder else ThakkuColors.BentoBorder,
                        RoundedCornerShape(14.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = if (isConnected) ThakkuColors.MutedLavender else ThakkuColors.TitaniumSilver,
                    modifier = Modifier.size(22.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = title,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = ThakkuColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    ChronosStatusPill(
                        text = connectionBadge,
                        isHighlight = isConnected,
                        isAlert = isAlert
                    )
                }
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = ThakkuColors.TitaniumMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 16.sp
                )
            }

            Switch(
                checked = toggleChecked,
                onCheckedChange = onToggleChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = ThakkuColors.AmoledBlack,
                    checkedTrackColor = ThakkuColors.MutedLavender,
                    uncheckedThumbColor = ThakkuColors.TitaniumMuted,
                    uncheckedTrackColor = ThakkuColors.BentoSurfaceElevated,
                    uncheckedBorderColor = ThakkuColors.BentoBorder
                )
            )
        }

        Spacer(modifier = Modifier.height(12.dp))
        GlassDivider()
        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                pillTags.take(2).forEach { tag ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50.dp))
                            .background(ThakkuColors.BentoSurfaceElevated)
                            .border(1.dp, ThakkuColors.BentoBorder, RoundedCornerShape(50.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = tag,
                            fontSize = 10.sp,
                            color = ThakkuColors.TitaniumSilver,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = "Open",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = ThakkuColors.MutedLavender
                )
                Icon(
                    imageVector = Icons.Default.ChevronRight,
                    contentDescription = "Open $title Control Room",
                    tint = ThakkuColors.MutedLavender,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
