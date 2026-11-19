package com.thakku.assistant.telegram.bot

import android.content.Context
import android.util.Log
import com.thakku.assistant.agent.GeminiAssistantService
import com.thakku.assistant.background.BackgroundDiagnosticTracker
import com.thakku.assistant.background.BackgroundEventEngine
import com.thakku.assistant.background.BackgroundEventStatus
import com.thakku.assistant.background.BackgroundSourceIntegration
import com.thakku.assistant.background.KillSwitchManager
import com.thakku.assistant.data.local.*
import com.thakku.assistant.memory.HybridMemoryManager
import com.thakku.assistant.memory.MemoryBoundary
import com.thakku.assistant.notifications.TaskNotificationManager
import com.thakku.assistant.security.CentralPermissionEngine
import com.thakku.assistant.security.EvaluationResult
import com.thakku.assistant.security.SecureCredentialStore
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Collections
import java.util.UUID

private const val TAG = "TelegramBotManager"
private const val PREFS_NAME = "chronos_tg_bot_prefs"
private const val LEGACY_KEY_BOT_TOKEN = "tg_bot_token"
private const val KEY_BOT_PAUSED = "tg_bot_paused"
private const val KEY_LAST_UPDATE_ID = "tg_bot_last_update_id"
private const val KEY_LAST_CONNECTED_TS = "tg_bot_last_connected_ts"
private const val KEY_BOT_USERNAME = "tg_bot_cached_username"
private const val KEY_BOT_ID = "tg_bot_cached_id"
private const val KEY_BOT_FIRST_NAME = "tg_bot_cached_name"

enum class BotConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    WEBHOOK_ACTIVE,
    PAUSED,
    ERROR
}

class TelegramBotManager(
    private val context: Context,
    private val dao: ThakkuDao = ThakkuDatabase.getDatabase(context).thakkuDao(),
    private val apiClient: TelegramBotApiClient = TelegramBotApiClient()
) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val credentialStore = SecureCredentialStore.getInstance(context)
    private val diagnostics = BackgroundDiagnosticTracker.getInstance(context)
    private val eventEngine = BackgroundEventEngine.getInstance(context)
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private val _connectionState = MutableStateFlow(BotConnectionState.DISCONNECTED)
    val connectionState: StateFlow<BotConnectionState> = _connectionState.asStateFlow()

    private val _botUser = MutableStateFlow<TgUser?>(loadCachedBotUser())
    val botUser: StateFlow<TgUser?> = _botUser.asStateFlow()

    private val _webhookInfo = MutableStateFlow<TgWebhookInfo?>(null)
    val webhookInfo: StateFlow<TgWebhookInfo?> = _webhookInfo.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _lastConnectedAt = MutableStateFlow(prefs.getLong(KEY_LAST_CONNECTED_TS, 0L))
    val lastConnectedAt: StateFlow<Long> = _lastConnectedAt.asStateFlow()

    private var pollingJob: Job? = null
    private var autoConnectJob: Job? = null
    private val connectMutex = Mutex()

    @Volatile
    private var lastUpdateId: Long = prefs.getLong(KEY_LAST_UPDATE_ID, 0L)

    // In-memory LRU deduplication of processed update IDs in addition to monotonic persisted offset
    private val processedUpdateIds = Collections.synchronizedSet(LinkedHashSet<Long>())

    init {
        migrateLegacyPlaintextTokenIfPresent()
        val savedToken = getSavedToken()
        val isPaused = prefs.getBoolean(KEY_BOT_PAUSED, false)
        if (!savedToken.isNullOrBlank()) {
            if (isPaused) {
                _connectionState.value = BotConnectionState.PAUSED
                diagnostics.updateTelegramBotStatus(
                    tokenValidationState = "SAVED_PAUSED",
                    updateMode = "PAUSED"
                )
            } else {
                diagnostics.updateTelegramBotStatus(
                    tokenValidationState = "SAVED_VALIDATING",
                    updateMode = "INITIALIZING"
                )
                if (!KillSwitchManager.isKillSwitchActive(context)) {
                    autoConnectJob = scope.launch {
                        validateAndConnectInternal(savedToken, startPolling = true)
                    }
                }
            }
        } else {
            diagnostics.updateTelegramBotStatus(
                tokenValidationState = "NOT_CONFIGURED",
                updateMode = "IDLE"
            )
        }
    }

    private fun migrateLegacyPlaintextTokenIfPresent() {
        val legacyToken = prefs.getString(LEGACY_KEY_BOT_TOKEN, null)
        if (!legacyToken.isNullOrBlank()) {
            credentialStore.putSecret(SecureCredentialStore.SECRET_TELEGRAM_BOT_TOKEN, legacyToken)
            prefs.edit().remove(LEGACY_KEY_BOT_TOKEN).apply()
            Log.i(TAG, "Migrated legacy bot token into Android Keystore encrypted vault.")
        }
    }

    private fun loadCachedBotUser(): TgUser? {
        val id = prefs.getLong(KEY_BOT_ID, -1L)
        val name = prefs.getString(KEY_BOT_FIRST_NAME, null)
        val username = prefs.getString(KEY_BOT_USERNAME, null)
        return if (id > 0L && !name.isNullOrBlank()) {
            TgUser(id = id, isBot = true, firstName = name, username = username)
        } else null
    }

    fun getSavedToken(): String? {
        migrateLegacyPlaintextTokenIfPresent()
        return credentialStore.getSecret(SecureCredentialStore.SECRET_TELEGRAM_BOT_TOKEN)
    }

    fun hasConfiguredToken(): Boolean = !getSavedToken().isNullOrBlank()

    fun isKeystoreProtected(): Boolean = credentialStore.isHardwareKeystoreActive()

    suspend fun saveTokenAndConnect(token: String): Result<TgUser> {
        val cleanToken = token.trim()
        if (cleanToken.isBlank()) {
            return Result.failure(IllegalArgumentException("Bot token cannot be blank."))
        }
        if (!Regex("""^\d{6,12}:[A-Za-z0-9_-]{20,}$""").matches(cleanToken)) {
            val msg = "Invalid BotFather token format. Expected format: <bot_id>:<secret>."
            _errorMessage.value = msg
            diagnostics.updateTelegramBotStatus(tokenValidationState = "INVALID_FORMAT", error = msg)
            return Result.failure(IllegalArgumentException(msg))
        }

        prefs.edit().putBoolean(KEY_BOT_PAUSED, false).apply()
        val result = validateAndConnect(cleanToken, startPolling = true)
        if (result.isSuccess) {
            credentialStore.putSecret(SecureCredentialStore.SECRET_TELEGRAM_BOT_TOKEN, cleanToken)
            CentralPermissionEngine.getInstance(context).recordAudit(
                actionType = "TELEGRAM_BOT_CONFIGURED",
                integration = "TELEGRAM_BOT",
                target = "@${result.getOrNull()?.username ?: "bot"}",
                details = "Telegram bot token verified via getMe and secured in encrypted store.",
                riskCategory = "CATEGORY_C",
                outcome = "SUCCESS"
            )
        }
        return result
    }

    suspend fun validateAndConnect(token: String, startPolling: Boolean = true): Result<TgUser> {
        autoConnectJob?.cancel()
        autoConnectJob = null
        return validateAndConnectInternal(token, startPolling)
    }

    private suspend fun validateAndConnectInternal(token: String, startPolling: Boolean): Result<TgUser> = connectMutex.withLock {
        if (token.isBlank()) {
            val err = "No Telegram Bot token configured."
            _connectionState.value = BotConnectionState.DISCONNECTED
            _errorMessage.value = err
            diagnostics.updateTelegramBotStatus(tokenValidationState = "NOT_CONFIGURED", updateMode = "IDLE", error = err)
            return@withLock Result.failure(IllegalArgumentException(err))
        }

        _connectionState.value = BotConnectionState.CONNECTING
        _errorMessage.value = null

        val res = eventEngine.withBoundedIdempotentRetry(maxAttempts = 2, initialDelayMs = 800L, operationName = "telegram_getMe") {
            apiClient.getMe(token)
        }

        return if (res.isSuccess) {
            val user = res.getOrThrow()
            val now = System.currentTimeMillis()
            _botUser.value = user
            _lastConnectedAt.value = now
            prefs.edit()
                .putLong(KEY_BOT_ID, user.id)
                .putString(KEY_BOT_FIRST_NAME, user.firstName)
                .putString(KEY_BOT_USERNAME, user.username)
                .putLong(KEY_LAST_CONNECTED_TS, now)
                .apply()

            // Stage 3: Check webhook configuration before polling (Part 6.3 & 6.4)
            val webhookRes = apiClient.getWebhookInfo(token)
            val webhook = webhookRes.getOrNull()
            _webhookInfo.value = webhook
            val hasExternalWebhook = !webhook?.url.isNullOrBlank()

            if (hasExternalWebhook) {
                // Do NOT run getUpdates simultaneously with an active webhook (Part 6.4)!
                pollingJob?.cancel()
                pollingJob = null
                _connectionState.value = BotConnectionState.WEBHOOK_ACTIVE
                val msg = "External webhook is active (${webhook?.url}). Long-polling getUpdates is disabled to avoid HTTP 409 Conflict unless webhook is cleared."
                _errorMessage.value = msg
                diagnostics.updateTelegramBotStatus(
                    tokenValidationState = "VALID (@${user.username ?: user.id})",
                    updateMode = "WEBHOOK_ACTIVE",
                    webhookUrlConfigured = true,
                    error = "Webhook active; polling suspended to prevent 409 conflict"
                )
            } else {
                _connectionState.value = if (prefs.getBoolean(KEY_BOT_PAUSED, false)) {
                    BotConnectionState.PAUSED
                } else {
                    BotConnectionState.CONNECTED
                }
                diagnostics.updateTelegramBotStatus(
                    tokenValidationState = "VALID (@${user.username ?: user.id})",
                    updateMode = if (prefs.getBoolean(KEY_BOT_PAUSED, false)) "PAUSED" else if (startPolling) "LONG_POLLING" else "STANDBY",
                    webhookUrlConfigured = false,
                    error = ""
                )
                if (startPolling && !prefs.getBoolean(KEY_BOT_PAUSED, false) && !KillSwitchManager.isKillSwitchActive(context)) {
                    startUpdatesPolling(token)
                }
            }
            Result.success(user)
        } else {
            val apiErr = res.exceptionOrNull()
            val errMsg = when (apiErr) {
                is TelegramApiException -> when (apiErr.errorCode) {
                    401 -> "Bot token rejected by Telegram (HTTP 401 Unauthorized). Generate or paste a valid @BotFather token."
                    else -> "Telegram API error (${apiErr.errorCode}): ${apiErr.message}"
                }
                else -> apiErr?.message ?: "Validation failed (check network connectivity)"
            }
            _connectionState.value = BotConnectionState.ERROR
            _errorMessage.value = errMsg
            diagnostics.updateTelegramBotStatus(
                tokenValidationState = "VALIDATION_FAILED",
                updateMode = "ERROR",
                error = errMsg
            )
            Result.failure(Exception(errMsg))
        }
    }

    /**
     * Explicitly clears a conflicting webhook on Telegram servers so Android long-polling / WorkManager catch-up works cleanly.
     */
    suspend fun clearWebhookAndEnablePolling(): Result<Boolean> {
        val token = getSavedToken() ?: return Result.failure(IllegalStateException("No bot token saved"))
        val res = apiClient.deleteWebhook(token, dropPendingUpdates = false)
        return if (res.isSuccess) {
            _webhookInfo.value = TgWebhookInfo(url = "")
            _errorMessage.value = null
            _connectionState.value = BotConnectionState.CONNECTED
            diagnostics.updateTelegramBotStatus(
                updateMode = "LONG_POLLING",
                webhookUrlConfigured = false,
                error = ""
            )
            if (!prefs.getBoolean(KEY_BOT_PAUSED, false)) {
                startUpdatesPolling(token)
            }
            Result.success(true)
        } else {
            val err = res.exceptionOrNull()?.message ?: "Failed to clear webhook"
            _errorMessage.value = err
            diagnostics.updateTelegramBotStatus(error = err)
            Result.failure(Exception(err))
        }
    }

    fun startUpdatesPolling(tokenOverride: String? = null) {
        val token = tokenOverride ?: getSavedToken() ?: return
        if (KillSwitchManager.isKillSwitchActive(context) || prefs.getBoolean(KEY_BOT_PAUSED, false)) {
            return
        }
        pollingJob?.cancel()
        _connectionState.value = BotConnectionState.CONNECTED
        diagnostics.updateTelegramBotStatus(updateMode = "LONG_POLLING")

        pollingJob = scope.launch {
            Log.i(TAG, "Starting Telegram Bot updates polling loop (offset=${lastUpdateId + 1})...")
            var consecutiveErrors = 0
            while (isActive) {
                if (KillSwitchManager.isKillSwitchActive(context) || prefs.getBoolean(KEY_BOT_PAUSED, false)) {
                    break
                }
                if (!eventEngine.isNetworkAvailable()) {
                    diagnostics.updateTelegramBotStatus(updateMode = "WAITING_NETWORK", error = "Device offline; waiting for network")
                    delay(8000L)
                    continue
                }

                try {
                    val updatesRes = apiClient.getUpdates(token, offset = lastUpdateId + 1, timeoutSec = 15)
                    if (updatesRes.isSuccess) {
                        consecutiveErrors = 0
                        val updates = updatesRes.getOrNull() ?: emptyList()
                        if (updates.isNotEmpty()) {
                            diagnostics.updateTelegramBotStatus(updateMode = "LONG_POLLING", updateReceivedNow = true, error = "")
                        }
                        for (update in updates) {
                            processSingleUpdateSafely(token, update)
                        }
                    } else {
                        consecutiveErrors++
                        val err = updatesRes.exceptionOrNull()
                        if (err is TelegramApiException && err.errorCode == 409) {
                            // Webhook conflict detected — stop polling immediately per Part 6.4!
                            _connectionState.value = BotConnectionState.WEBHOOK_ACTIVE
                            val conflictMsg = "HTTP 409 Conflict: Another webhook or polling client is active on this bot token."
                            _errorMessage.value = conflictMsg
                            diagnostics.updateTelegramBotStatus(
                                updateMode = "WEBHOOK_CONFLICT",
                                webhookUrlConfigured = true,
                                error = conflictMsg
                            )
                            break
                        } else if (err is TelegramApiException && err.errorCode == 401) {
                            _connectionState.value = BotConnectionState.ERROR
                            val authErr = "Bot token revoked/unauthorized (401). Please reconfigure token."
                            _errorMessage.value = authErr
                            diagnostics.updateTelegramBotStatus(tokenValidationState = "REVOKED_401", updateMode = "ERROR", error = authErr)
                            break
                        } else if (err is TelegramApiException && err.errorCode == 429) {
                            val waitMs = ((err.retryAfterSec ?: 10).coerceIn(5, 60)) * 1000L
                            diagnostics.updateTelegramBotStatus(error = "Telegram rate limit (429); backing off ${waitMs / 1000}s")
                            delay(waitMs)
                        } else {
                            val backoffMs = (3000L * (1 shl consecutiveErrors.coerceAtMost(4))).coerceAtMost(30_000L)
                            diagnostics.updateTelegramBotStatus(error = err?.message ?: "getUpdates network error")
                            delay(backoffMs)
                        }
                    }
                } catch (e: CancellationException) {
                    break
                } catch (e: Exception) {
                    Log.w(TAG, "Error in updates loop: ${e.javaClass.simpleName}")
                    diagnostics.updateTelegramBotStatus(error = e.message ?: e.javaClass.simpleName)
                    delay(5000L)
                }
            }
        }
    }

    /**
     * Bounded single-shot catch-up used by WorkManager & manual sync when app is in background or resumed.
     */
    suspend fun syncPendingUpdatesOnce(): Result<Int> {
        val token = getSavedToken() ?: return Result.failure(IllegalStateException("No bot token"))
        if (KillSwitchManager.isKillSwitchActive(context) || prefs.getBoolean(KEY_BOT_PAUSED, false)) {
            return Result.success(0)
        }
        if (!eventEngine.isNetworkAvailable()) {
            return Result.failure(IllegalStateException("Network offline"))
        }

        val webhookRes = apiClient.getWebhookInfo(token)
        val webhook = webhookRes.getOrNull()
        _webhookInfo.value = webhook
        if (!webhook?.url.isNullOrBlank()) {
            _connectionState.value = BotConnectionState.WEBHOOK_ACTIVE
            diagnostics.updateTelegramBotStatus(
                updateMode = "WEBHOOK_ACTIVE",
                webhookUrlConfigured = true,
                error = "External webhook active; skipping getUpdates"
            )
            return Result.success(0)
        }

        val updatesRes = apiClient.getUpdates(token, offset = lastUpdateId + 1, timeoutSec = 0)
        return if (updatesRes.isSuccess) {
            val updates = updatesRes.getOrNull() ?: emptyList()
            if (updates.isNotEmpty()) {
                diagnostics.updateTelegramBotStatus(updateMode = "WORKMANAGER_CATCHUP", updateReceivedNow = true)
            }
            for (update in updates) {
                processSingleUpdateSafely(token, update)
            }
            Result.success(updates.size)
        } else {
            val msg = updatesRes.exceptionOrNull()?.message ?: "Catch-up getUpdates failed"
            diagnostics.updateTelegramBotStatus(error = msg)
            Result.failure(Exception(msg))
        }
    }

    private suspend fun processSingleUpdateSafely(token: String, update: TgUpdate) {
        if (!processedUpdateIds.add(update.updateId) || update.updateId <= lastUpdateId) {
            eventEngine.recordStage(
                BackgroundSourceIntegration.TELEGRAM_BOT,
                _botUser.value?.username ?: "bot",
                update.message?.chat?.id?.toString() ?: "unknown",
                "tg_upd_${update.updateId}",
                "BOT_UPDATE",
                BackgroundEventStatus.DEDUPLICATED,
                "MONOTONIC_OFFSET",
                "Skipped duplicate Telegram update_id"
            )
            return
        }
        if (processedUpdateIds.size > 200) {
            processedUpdateIds.iterator().let { if (it.hasNext()) { it.next(); it.remove() } }
        }
        lastUpdateId = update.updateId
        prefs.edit().putLong(KEY_LAST_UPDATE_ID, lastUpdateId).apply()

        handleIncomingUpdate(token, update)
    }

    fun pause() {
        autoConnectJob?.cancel()
        autoConnectJob = null
        pollingJob?.cancel()
        pollingJob = null
        prefs.edit().putBoolean(KEY_BOT_PAUSED, true).apply()
        _connectionState.value = BotConnectionState.PAUSED
        diagnostics.updateTelegramBotStatus(updateMode = "PAUSED")
    }

    fun resume() {
        prefs.edit().putBoolean(KEY_BOT_PAUSED, false).apply()
        val token = getSavedToken()
        if (!token.isNullOrBlank()) {
            autoConnectJob?.cancel()
            autoConnectJob = scope.launch { validateAndConnectInternal(token, startPolling = true) }
        }
    }

    fun disconnect() {
        autoConnectJob?.cancel()
        autoConnectJob = null
        pollingJob?.cancel()
        pollingJob = null
        prefs.edit()
            .remove(LEGACY_KEY_BOT_TOKEN)
            .remove(KEY_BOT_PAUSED)
            .remove(KEY_LAST_UPDATE_ID)
            .remove(KEY_LAST_CONNECTED_TS)
            .remove(KEY_BOT_ID)
            .remove(KEY_BOT_USERNAME)
            .remove(KEY_BOT_FIRST_NAME)
            .apply()
        credentialStore.removeSecret(SecureCredentialStore.SECRET_TELEGRAM_BOT_TOKEN)
        lastUpdateId = 0L
        _botUser.value = null
        _webhookInfo.value = null
        _errorMessage.value = null
        _connectionState.value = BotConnectionState.DISCONNECTED
        diagnostics.updateTelegramBotStatus(
            tokenValidationState = "DISCONNECTED",
            updateMode = "IDLE",
            webhookUrlConfigured = false,
            sendMessageResult = "NONE",
            error = ""
        )
    }

    private suspend fun handleIncomingUpdate(token: String, update: TgUpdate) {
        val msg = update.message ?: update.editedMessage ?: return
        val text = msg.text ?: return
        val chatId = msg.chat.id.toString()
        val chatTitle = msg.chat.getDisplayName()
        val botLabel = _botUser.value?.username ?: "telegram_bot"

        // Stage 1-2: Receive & Sanitize untrusted input against prompt injection
        eventEngine.recordStage(
            BackgroundSourceIntegration.TELEGRAM_BOT,
            botLabel, chatId, "tg_upd_${update.updateId}",
            "INCOMING_MESSAGE", BackgroundEventStatus.RECEIVED,
            "TELEGRAM_BOT_API", "Message received in chat #$chatId"
        )
        val sanitized = CentralPermissionEngine.getInstance(context).sanitizeUntrustedMessage(text)

        // Stage 3: Ingest or update Chat record in Room (new chats default to UNAUTHORIZED)
        val existingChat = dao.getTelegramBotChat(chatId)
        val isNewChat = existingChat == null
        val chatEntity = existingChat?.copy(
            title = chatTitle,
            chatType = msg.chat.type,
            lastMessageId = msg.messageId,
            lastMessageText = sanitized,
            updatedAt = System.currentTimeMillis()
        ) ?: TelegramBotChatEntity(
            chatId = chatId,
            title = chatTitle,
            chatType = msg.chat.type,
            isAuthorized = false,
            isAutoReplyEnabled = false,
            customTone = "Helpful and concise assistant",
            lastMessageId = msg.messageId,
            lastMessageText = sanitized,
            updatedAt = System.currentTimeMillis()
        )
        dao.insertTelegramBotChat(chatEntity)

        // Stage 4: Record message in Room
        val messageEntity = TelegramMessageEntity(
            id = UUID.randomUUID().toString(),
            sourceMode = "BOT",
            chatId = chatId,
            telegramMessageId = msg.messageId,
            senderId = msg.from?.id?.toString() ?: "unknown",
            senderName = msg.from?.firstName ?: "User",
            text = sanitized,
            timestamp = msg.date * 1000L,
            isOutgoing = false,
            deliveryStatus = "RECEIVED",
            replyToMessageId = msg.replyToMessage?.messageId
        )
        dao.insertTelegramMessage(messageEntity)

        // Retain non-sensitive context in isolated TELEGRAM_BOT boundary if chat is authorized
        if (chatEntity.isAuthorized) {
            try {
                HybridMemoryManager.getInstance(context).recordMemory(
                    content = "Telegram Bot message in '$chatTitle': ${sanitized.take(120)}",
                    category = com.thakku.assistant.memory.MemoryCategory.INTEGRATION_CONTEXT,
                    sourceContext = "Telegram Bot ($chatTitle)",
                    contextBoundary = MemoryBoundary.TELEGRAM_BOT,
                    sourceId = chatId
                )
            } catch (_: Exception) {}
        }

        // Stage 5: Notify user if this is an unauthorized/newly discovered chat so it isn't silently lost!
        if (!chatEntity.isAuthorized) {
            eventEngine.recordStage(
                BackgroundSourceIntegration.TELEGRAM_BOT,
                botLabel, chatId, "tg_upd_${update.updateId}",
                "PERMISSION_CHECK", BackgroundEventStatus.DENIED_PERMISSION,
                "CHAT_NOT_AUTHORIZED", "Chat authorization disabled"
            )
            diagnostics.updateTelegramBotStatus(updateProcessedNow = true)
            if (isNewChat) {
                TaskNotificationManager(context).notifyBotApprovalOrDiscovery(
                    chatId = chatId,
                    chatTitle = chatTitle,
                    requiresAuthorization = true,
                    previewHint = "New Telegram Bot chat discovered; enable in Telegram Connection Centre."
                )
            }
            return
        }

        // Stage 6: Evaluate through Central Background Event Engine & Permission Engine
        val eval = eventEngine.evaluateOutboundDispatch(
            sourceIntegration = BackgroundSourceIntegration.TELEGRAM_BOT,
            sourceAccount = botLabel,
            chatOrContactId = chatId,
            eventId = "tg_upd_${update.updateId}",
            targetDisplay = "$chatTitle ($chatId)",
            isChatOrContactAuthorized = chatEntity.isAuthorized,
            isPreAuthorizedAutoReply = chatEntity.isAutoReplyEnabled,
            isPausedOrOwnerBusy = prefs.getBoolean(KEY_BOT_PAUSED, false),
            sanitizedSummary = "AI reply for Telegram Bot chat '$chatTitle'",
            payloadJson = """{"chatId":"$chatId","replyTo":${msg.messageId}}"""
        )

        when (eval) {
            is EvaluationResult.Allowed -> {
                generateAndSendBotReply(token, chatId, chatTitle, msg.messageId, sanitized, chatEntity.customTone)
            }
            is EvaluationResult.RequiresApproval -> {
                TaskNotificationManager(context).notifyBotApprovalOrDiscovery(
                    chatId = chatId,
                    chatTitle = chatTitle,
                    requiresAuthorization = false,
                    previewHint = "Enable Auto-Reply on this chat or approve in Vault."
                )
                diagnostics.updateTelegramBotStatus(updateProcessedNow = true)
            }
            is EvaluationResult.Blocked -> {
                diagnostics.updateTelegramBotStatus(updateProcessedNow = true)
            }
        }
    }

    private suspend fun generateAndSendBotReply(
        token: String,
        chatId: String,
        chatTitle: String,
        replyToMessageId: Long,
        incomingText: String,
        customTone: String
    ) {
        if (!eventEngine.isNetworkAvailable()) {
            diagnostics.updateTelegramBotStatus(
                sendMessageResult = "FAILED_OFFLINE",
                error = "Cannot invoke Gemini or Telegram sendMessage while offline"
            )
            return
        }

        // Built-in bot command routing (/start, /help, /status, /ping) before Gemini dispatch
        val commandReply = routeBotCommand(incomingText, chatTitle)
        val replyText = if (commandReply != null) {
            commandReply
        } else {
            // Retrieve recent conversation history for this specific chat ONLY (strict boundary)
            val historyRows = dao.getRecentTelegramMessages(chatId, 8).reversed()
            val recentContext = historyRows.map { row ->
                (if (row.isOutgoing) "Chronos Bot" else row.senderName) to row.text
            }

            val promptWithTone = "[Channel: Telegram Bot | Chat: $chatTitle | Persona Tone: $customTone]\n$incomingText"
            GeminiAssistantService.generateChronosReply(
                userMessage = promptWithTone,
                recentContext = recentContext,
                context = context,
                memoryBoundary = MemoryBoundary.TELEGRAM_BOT,
                sourceId = chatId
            )
        }

        if (replyText.isBlank()) {
            diagnostics.updateTelegramBotStatus(
                updateProcessedNow = true,
                sendMessageResult = "SKIPPED_EMPTY"
            )
            return
        }

        // Stage 10-11: Send via Telegram Bot API and verify response (never retry blindly on uncertain failure)
        val sendRes = apiClient.sendMessage(
            token = token,
            chatId = chatId,
            text = replyText,
            replyToMessageId = replyToMessageId
        )

        if (sendRes.isSuccess) {
            val sentMsg = sendRes.getOrNull()
            dao.insertTelegramMessage(
                TelegramMessageEntity(
                    id = UUID.randomUUID().toString(),
                    sourceMode = "BOT",
                    chatId = chatId,
                    telegramMessageId = sentMsg?.messageId ?: System.currentTimeMillis(),
                    senderId = _botUser.value?.id?.toString() ?: "bot",
                    senderName = _botUser.value?.firstName ?: "Chronos Bot",
                    text = replyText,
                    timestamp = System.currentTimeMillis(),
                    isOutgoing = true,
                    deliveryStatus = "SENT",
                    replyToMessageId = replyToMessageId
                )
            )
            diagnostics.updateTelegramBotStatus(
                updateProcessedNow = true,
                sendMessageResult = "OK (msg_id=${sentMsg?.messageId ?: 0})",
                error = ""
            )
            eventEngine.recordStage(
                BackgroundSourceIntegration.TELEGRAM_BOT,
                _botUser.value?.username ?: "bot",
                chatId,
                "tg_msg_${sentMsg?.messageId ?: replyToMessageId}",
                "SEND_MESSAGE",
                BackgroundEventStatus.PROCESSED_REPLIED,
                "SEND_VERIFIED",
                "Verified sendMessage delivery"
            )
        } else {
            val errDesc = sendRes.exceptionOrNull()?.message ?: "sendMessage failed"
            dao.insertTelegramMessage(
                TelegramMessageEntity(
                    id = UUID.randomUUID().toString(),
                    sourceMode = "BOT",
                    chatId = chatId,
                    telegramMessageId = 0L,
                    senderId = _botUser.value?.id?.toString() ?: "bot",
                    senderName = _botUser.value?.firstName ?: "Chronos Bot",
                    text = replyText,
                    timestamp = System.currentTimeMillis(),
                    isOutgoing = true,
                    deliveryStatus = "FAILED",
                    replyToMessageId = replyToMessageId
                )
            )
            diagnostics.updateTelegramBotStatus(
                updateProcessedNow = true,
                sendMessageResult = "FAILED ($errDesc)",
                error = errDesc
            )
            eventEngine.recordStage(
                BackgroundSourceIntegration.TELEGRAM_BOT,
                _botUser.value?.username ?: "bot",
                chatId,
                "tg_reply_fail_$replyToMessageId",
                "SEND_MESSAGE",
                BackgroundEventStatus.FAILED,
                "SEND_FAILED",
                errDesc
            )
        }
    }

    internal fun routeBotCommand(incomingText: String, chatTitle: String): String? {
        val trimmed = incomingText.trim()
        if (!trimmed.startsWith("/")) return null
        val cmd = trimmed.substringBefore(" ").substringBefore("@").lowercase()
        val botName = _botUser.value?.username?.let { "@$it" } ?: "CHRONOS Bot"
        return when (cmd) {
            "/start" -> "Greetings from $botName. This chat ($chatTitle) is authorized on CHRONOS. Send any message or /help to view commands."
            "/help" -> "CHRONOS Bot Commands:\n• /start — Verify connection\n• /status — Check CHRONOS bot channel state\n• /ping — Latency & health check\nOr ask any question directly for Gemini 3.8 assistance."
            "/status" -> "CHRONOS Bot ($botName) is active (${_connectionState.value.name}). Privacy boundary: TELEGRAM_BOT (isolated from owner private Gmail/SMS)."
            "/ping" -> "Pong — CHRONOS Bot channel online."
            else -> null
        }
    }

    suspend fun setChatAuthorized(chatId: String, authorized: Boolean) {
        val chat = dao.getTelegramBotChat(chatId) ?: return
        dao.updateTelegramBotChat(chat.copy(isAuthorized = authorized, updatedAt = System.currentTimeMillis()))
    }

    suspend fun setChatAutoReply(chatId: String, enabled: Boolean) {
        val chat = dao.getTelegramBotChat(chatId) ?: return
        dao.updateTelegramBotChat(chat.copy(isAutoReplyEnabled = enabled, updatedAt = System.currentTimeMillis()))
    }

    companion object {
        @Volatile
        private var instance: TelegramBotManager? = null

        fun getInstance(context: Context): TelegramBotManager {
            return instance ?: synchronized(this) {
                instance ?: TelegramBotManager(context.applicationContext).also { instance = it }
            }
        }
    }
}
