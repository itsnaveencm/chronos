package com.thakku.assistant.ui.screens.channels

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thakku.assistant.telegram.bot.BotConnectionState
import com.thakku.assistant.telegram.bot.TelegramBotManager
import com.thakku.assistant.telegram.personal.PersonalAuthState
import com.thakku.assistant.telegram.personal.TdLibInitStatus
import com.thakku.assistant.telegram.personal.TelegramPersonalManager
import com.thakku.assistant.ui.components.*
import com.thakku.assistant.ui.theme.ChronosTextStyles
import com.thakku.assistant.ui.theme.ThakkuColors
import com.thakku.assistant.viewmodel.ThakkuViewModel
import kotlinx.coroutines.launch

/**
 * Channels -> Telegram Dual-Channel Control Room
 *
 * Strictly separates both authentication architectures:
 * - Module A: Official Telegram Bot API (masked Keystore-backed bot token, polling/webhook status pill, command routing toggle)
 * - Module B: Personal Telegram Account via TDLib arm64-v8a (native libtdjni.so health badge, step-by-step
 *   API ID / API Hash / Phone / inline OTP & 2FA verification, and personal chat whitelist controls)
 */
@Composable
fun TelegramControlRoom(
    viewModel: ThakkuViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val botManager = remember { TelegramBotManager.getInstance(context) }
    val personalManager = remember { TelegramPersonalManager.getInstance(context) }

    val botState by botManager.connectionState.collectAsState()
    val botUser by botManager.botUser.collectAsState()
    val botError by botManager.errorMessage.collectAsState()

    val personalState by personalManager.authState.collectAsState()
    val personalProfile by personalManager.userProfile.collectAsState()
    val personalStatusMsg by personalManager.statusMessage.collectAsState()
    val personalDiag by personalManager.authDiagnostics.collectAsState()

    val userChats by viewModel.telegramUserChats.collectAsState()

    val tgPrefs = remember { context.getSharedPreferences("chronos_tg_control_prefs", Context.MODE_PRIVATE) }
    var commandRoutingEnabled by remember { mutableStateOf(tgPrefs.getBoolean("bot_command_routing", true)) }

    // Bot API inputs
    var botTokenInput by remember { mutableStateOf("") }
    var maskBotToken by remember { mutableStateOf(true) }
    var botFeedback by remember { mutableStateOf<String?>(null) }

    // Personal TDLib inputs (never pre-populated with stored secrets)
    var apiIdInput by remember { mutableStateOf("") }
    var apiHashInput by remember { mutableStateOf("") }
    var maskApiHash by remember { mutableStateOf(true) }
    var phoneInput by remember { mutableStateOf("") }
    var otpInput by remember { mutableStateOf("") }
    var twoFaInput by remember { mutableStateOf("") }
    var tdlibFeedback by remember { mutableStateOf<String?>(null) }

    val isTdLibNativeReady = personalDiag.tdlibInitStatus == TdLibInitStatus.READY

    AtmosphericBackground(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .testTag("telegram_control_room"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "tg_room_header") {
                ChronosPageHeader(
                    title = "Telegram Control Room",
                    subtitle = "Channels → Telegram Dual-Channel",
                    onBack = onBack,
                    backTestTag = "tg_room_back",
                    trailing = {
                        GlassIconButton(
                            onClick = { viewModel.openTelegramConnectionCentre() },
                            modifier = Modifier.size(42.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Tune,
                                contentDescription = "Advanced Telegram Settings",
                                tint = ThakkuColors.TitaniumSilver,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                )
            }

            // =========================================================================
            // MODULE A: OFFICIAL TELEGRAM BOT API
            // =========================================================================
            item(key = "tg_module_a_bot") {
                BentoCard(
                    modifier = Modifier.testTag("tg_room_module_a"),
                    isHighlighted = botState == BotConnectionState.CONNECTED
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "MODULE A • OFFICIAL BOT API",
                                style = ChronosTextStyles.dotCardTitle.copy(color = ThakkuColors.MutedLavender)
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = botUser?.let { "${it.firstName} (@${it.username ?: "bot"})" }
                                    ?: "No Bot Connected",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = ThakkuColors.TextPrimary
                            )
                        }
                        ChronosStatusPill(
                            text = when (botState) {
                                BotConnectionState.CONNECTED -> "POLLING LIVE"
                                BotConnectionState.WEBHOOK_ACTIVE -> "WEBHOOK ACTIVE"
                                BotConnectionState.PAUSED -> "PAUSED"
                                BotConnectionState.CONNECTING -> "CONNECTING"
                                BotConnectionState.ERROR -> "ERROR"
                                BotConnectionState.DISCONNECTED -> "DISCONNECTED"
                            },
                            isHighlight = botState == BotConnectionState.CONNECTED,
                            isAlert = botState == BotConnectionState.ERROR || botState == BotConnectionState.WEBHOOK_ACTIVE
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    GlassTextField(
                        value = botTokenInput,
                        onValueChange = { botTokenInput = it },
                        placeholder = if (!botManager.getSavedToken().isNullOrBlank()) "Encrypted token saved • paste to replace" else "Paste @BotFather token (Keystore encrypted)",
                        visualTransformation = if (maskBotToken) PasswordVisualTransformation() else VisualTransformation.None,
                        trailingIcon = {
                            IconButton(
                                onClick = { maskBotToken = !maskBotToken },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = if (maskBotToken) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                    contentDescription = "Toggle bot token visibility",
                                    tint = ThakkuColors.TitaniumMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("tg_room_bot_token_input")
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GlassButton(
                            onClick = {
                                scope.launch {
                                    val candidate = botTokenInput.trim().ifBlank { botManager.getSavedToken().orEmpty() }
                                    if (candidate.isBlank()) {
                                        botFeedback = "Enter a valid @BotFather token first."
                                    } else {
                                        val res = botManager.validateAndConnect(candidate, startPolling = true)
                                        botFeedback = if (res.isSuccess) {
                                            botTokenInput = ""
                                            "Verified & encrypted in Android Keystore."
                                        } else {
                                            res.exceptionOrNull()?.message ?: "Bot validation failed."
                                        }
                                    }
                                }
                            },
                            isPrimary = true,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Connect Bot", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = ThakkuColors.MutedLavender)
                        }

                        if (botState == BotConnectionState.WEBHOOK_ACTIVE) {
                            GlassButton(
                                onClick = {
                                    scope.launch {
                                        val res = botManager.clearWebhookAndEnablePolling()
                                        botFeedback = if (res.isSuccess) "Webhook cleared • Long polling active."
                                        else res.exceptionOrNull()?.message
                                    }
                                },
                                isPrimary = false,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Clear Webhook", fontSize = 12.sp, color = ThakkuColors.TitaniumSilver)
                            }
                        } else {
                            GlassButton(
                                onClick = {
                                    botManager.disconnect()
                                    botFeedback = "Bot disconnected and token purged."
                                },
                                isPrimary = false,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Disconnect", fontSize = 12.sp, color = ThakkuColors.TitaniumSilver)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    GlassDivider()
                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Slash-Command Routing",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = ThakkuColors.TextPrimary
                            )
                            Text(
                                text = "/start, /help, /status, /ping • Isolated TELEGRAM_BOT boundary",
                                fontSize = 11.sp,
                                color = ThakkuColors.TitaniumMuted
                            )
                        }
                        Switch(
                            checked = commandRoutingEnabled,
                            onCheckedChange = { enabled ->
                                commandRoutingEnabled = enabled
                                tgPrefs.edit().putBoolean("bot_command_routing", enabled).apply()
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = ThakkuColors.AmoledBlack,
                                checkedTrackColor = ThakkuColors.MutedLavender
                            )
                        )
                    }

                    val msg = botFeedback ?: botError
                    if (!msg.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(text = msg, fontSize = 11.5.sp, color = ThakkuColors.MutedLavender)
                    }
                }
            }

            // =========================================================================
            // MODULE B: PERSONAL ACCOUNT VIA TDLIB (arm64-v8a)
            // =========================================================================
            item(key = "tg_module_b_tdlib") {
                BentoCard(
                    modifier = Modifier.testTag("tg_room_module_b"),
                    isHighlighted = personalState == PersonalAuthState.AUTHORIZED
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "MODULE B • PERSONAL TDLIB (ARM64-V8A)",
                                style = ChronosTextStyles.dotCardTitle.copy(color = ThakkuColors.MutedLavender)
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = personalProfile?.let { "${it.firstName} ${it.username?.let { u -> "(@$u)" } ?: ""}" }
                                    ?: "Personal Account Session",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = ThakkuColors.TextPrimary
                            )
                        }
                        ChronosStatusPill(
                            text = if (isTdLibNativeReady) "libtdjni.so Loaded" else personalDiag.tdlibInitStatus.name,
                            isHighlight = isTdLibNativeReady,
                            isAlert = !isTdLibNativeReady
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ChronosStatusPill(
                            text = "Session: ${personalState.name}",
                            isHighlight = personalState == PersonalAuthState.AUTHORIZED
                        )
                        ChronosStatusPill(
                            text = if (personalManager.hasSavedTdLibCredentials()) "API Vault Saved" else "No API Keys",
                            isHighlight = personalManager.hasSavedTdLibCredentials()
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Step 1: API ID & API Hash
                    Text(
                        text = "STEP 1 • MY.TELEGRAM.ORG CREDENTIALS",
                        style = ChronosTextStyles.dotCardTitle
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    GlassTextField(
                        value = apiIdInput,
                        onValueChange = { apiIdInput = it.filter { ch -> ch.isDigit() } },
                        placeholder = if (personalDiag.apiIdConfigured) "API ID saved • enter new numeric ID" else "Telegram API ID (numeric)",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("tg_room_api_id_input")
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    GlassTextField(
                        value = apiHashInput,
                        onValueChange = { apiHashInput = it },
                        placeholder = if (personalDiag.apiHashConfigured) "API Hash saved • paste 32-char hash" else "Telegram API Hash (32-char hex)",
                        visualTransformation = if (maskApiHash) PasswordVisualTransformation() else VisualTransformation.None,
                        trailingIcon = {
                            IconButton(
                                onClick = { maskApiHash = !maskApiHash },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = if (maskApiHash) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                    contentDescription = "Toggle API Hash visibility",
                                    tint = ThakkuColors.TitaniumMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("tg_room_api_hash_input")
                    )

                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GlassButton(
                            onClick = {
                                scope.launch {
                                    val res = personalManager.saveTdLibCredentials(apiIdInput, apiHashInput)
                                    tdlibFeedback = if (res.isSuccess) {
                                        apiIdInput = ""
                                        apiHashInput = ""
                                        "TDLib credentials encrypted in Android Keystore."
                                    } else {
                                        res.exceptionOrNull()?.message ?: "Invalid API credentials."
                                    }
                                }
                            },
                            isPrimary = true,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Save Vault", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = ThakkuColors.MutedLavender)
                        }
                        GlassButton(
                            onClick = {
                                scope.launch {
                                    val res = personalManager.testTdLibConfiguration()
                                    tdlibFeedback = if (res.isSuccess) res.getOrNull()
                                    else res.exceptionOrNull()?.message
                                }
                            },
                            isPrimary = false,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Test TDLib", fontSize = 12.sp, color = ThakkuColors.TitaniumSilver)
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    GlassDivider()
                    Spacer(modifier = Modifier.height(10.dp))

                    // Step 2: Phone Number + Inline OTP / 2FA Verification
                    Text(
                        text = "STEP 2 • PHONE & INLINE OTP / 2FA LOGIN",
                        style = ChronosTextStyles.dotCardTitle
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    GlassTextField(
                        value = phoneInput,
                        onValueChange = { phoneInput = it },
                        placeholder = "Phone number with country code (+91...)",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("tg_room_phone_input")
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GlassButton(
                            onClick = {
                                scope.launch {
                                    val res = personalManager.sendPhoneNumber(phoneInput)
                                    tdlibFeedback = if (res.isSuccess) "Login code requested via TDLib."
                                    else res.exceptionOrNull()?.message
                                }
                            },
                            isPrimary = true,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Send Code", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = ThakkuColors.MutedLavender)
                        }
                        if (personalState == PersonalAuthState.AUTHORIZED) {
                            GlassButton(
                                onClick = {
                                    scope.launch {
                                        personalManager.logOut()
                                        tdlibFeedback = "Logged out from Telegram Personal TDLib."
                                    }
                                },
                                isPrimary = false,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Log Out", fontSize = 12.sp, color = ThakkuColors.CoralRed)
                            }
                        }
                    }

                    // Inline OTP verification row
                    if (personalState == PersonalAuthState.WAIT_CODE || otpInput.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            GlassTextField(
                                value = otpInput,
                                onValueChange = { otpInput = it.filter { ch -> ch.isDigit() } },
                                placeholder = "Enter Telegram OTP code",
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f)
                            )
                            GlassButton(
                                onClick = {
                                    scope.launch {
                                        val res = personalManager.checkAuthenticationCode(otpInput)
                                        tdlibFeedback = if (res.isSuccess) {
                                            otpInput = ""
                                            "OTP verified."
                                        } else res.exceptionOrNull()?.message
                                    }
                                },
                                isPrimary = true
                            ) {
                                Text("Verify", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = ThakkuColors.MutedLavender)
                            }
                        }
                    }

                    // Inline 2FA password verification row
                    if (personalState == PersonalAuthState.WAIT_PASSWORD) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            GlassTextField(
                                value = twoFaInput,
                                onValueChange = { twoFaInput = it },
                                placeholder = "Enter 2FA Cloud Password",
                                visualTransformation = PasswordVisualTransformation(),
                                modifier = Modifier.weight(1f)
                            )
                            GlassButton(
                                onClick = {
                                    scope.launch {
                                        val res = personalManager.checkAuthenticationPassword(twoFaInput)
                                        tdlibFeedback = if (res.isSuccess) {
                                            twoFaInput = ""
                                            "2FA password verified."
                                        } else res.exceptionOrNull()?.message
                                    }
                                },
                                isPrimary = true
                            ) {
                                Text("Unlock", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = ThakkuColors.MutedLavender)
                            }
                        }
                    }

                    val tdStatus = tdlibFeedback ?: personalStatusMsg
                    if (!tdStatus.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(text = tdStatus, fontSize = 11.5.sp, color = ThakkuColors.TitaniumSilver, lineHeight = 16.sp)
                    }
                }
            }

            // Personal Chat Whitelist Controls
            item(key = "tg_whitelist_header") {
                ChronosSectionHeader(title = "PERSONAL CHAT WHITELIST (${userChats.size})")
            }

            if (userChats.isEmpty()) {
                item(key = "tg_whitelist_empty") {
                    ChronosEmptyState(
                        icon = Icons.Default.VerifiedUser,
                        title = "No Personal Chats Discovered Yet",
                        subtitle = "Once TDLib is authorized, incoming chats appear here disabled by default until you explicitly whitelist them."
                    )
                }
            } else {
                items(userChats, key = { it.chatId }) { chat ->
                    BentoCard(contentPadding = PaddingValues(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = chat.title,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = ThakkuColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = chat.lastMessageText.ifBlank { "Chat #${chat.chatId}" },
                                    fontSize = 11.5.sp,
                                    color = ThakkuColors.TitaniumMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Switch(
                                checked = chat.isAuthorized,
                                onCheckedChange = { allowed ->
                                    scope.launch {
                                        personalManager.setChatAuthorized(chat.chatId, allowed)
                                    }
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = ThakkuColors.AmoledBlack,
                                    checkedTrackColor = ThakkuColors.MutedLavender
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}
