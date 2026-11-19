package com.thakku.assistant.workspace

import android.app.Notification
import android.app.RemoteInput
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.thakku.assistant.agent.GeminiAssistantService
import com.thakku.assistant.background.BackgroundDiagnosticTracker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.Collections
import java.util.UUID

private const val TAG = "WhatsAppNotificationListener"

class WhatsAppNotificationListenerService : NotificationListenerService() {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private val deduplicator by lazy { MessageDeduplicator(applicationContext) }

    // In-memory LRU cache as secondary backup
    private val processedMessageCache = Collections.synchronizedMap(
        object : LinkedHashMap<String, Long>(40, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean {
                return size > 50
            }
        }
    )

    private var lastAutoReplySent: String? = null

    companion object {
        private const val WHATSAPP_PKG = "com.whatsapp"
        private const val WHATSAPP_BUSINESS_PKG = "com.whatsapp.w4b"
        private const val TELEGRAM_PKG = "org.telegram.messenger"
        private const val TELEGRAM_WEB_PKG = "org.telegram.messenger.web"

        @Volatile
        var instance: WhatsAppNotificationListenerService? = null

        @Volatile
        var autoResponderManager: AutoResponderManager? = null

        @Volatile
        var contactsManager: ContactsManager? = null

        fun isNotificationAccessGranted(context: Context): Boolean {
            val enabledListeners = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ) ?: ""
            val myPackage = context.packageName
            return enabledListeners.contains(myPackage)
        }

        fun openNotificationAccessSettings(context: Context) {
            val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }

        fun requestListenerRebind(context: Context) {
            val granted = isNotificationAccessGranted(context)
            try {
                BackgroundDiagnosticTracker.getInstance(context).refreshSystemStatus(
                    isAccessGranted = granted,
                    isConnected = instance != null
                )
            } catch (_: Exception) {}

            if (granted) {
                try {
                    requestRebind(ComponentName(context, WhatsAppNotificationListenerService::class.java))
                    Log.d(TAG, "Requested rebind for WhatsAppNotificationListenerService")
                    try {
                        BackgroundDiagnosticTracker.getInstance(context).recordReconnectionAttempt("Lifecycle rebind request")
                    } catch (_: Exception) {}
                } catch (e: Throwable) {
                    Log.d(TAG, "requestRebind not available or failed: ${e.message}")
                    try {
                        BackgroundDiagnosticTracker.getInstance(context).recordProcessingError("requestRebind failed: ${e.message}")
                    } catch (_: Exception) {}
                }
            }
        }

        fun syncActiveNotifications(context: Context) {
            val service = instance ?: return
            try {
                val active = service.activeNotifications ?: return
                for (sbn in active) {
                    service.onNotificationPosted(sbn)
                }
                Log.d(TAG, "Synced ${active.size} active notifications on app open.")
            } catch (e: Exception) {
                Log.e(TAG, "Error syncing active notifications: ${e.message}")
            }
        }
    }

    private fun getSafeContactsManager(): ContactsManager {
        return try {
            com.thakku.assistant.ThakkuApp.instance.contactsManager
        } catch (_: Exception) {
            contactsManager ?: synchronized(this) {
                contactsManager ?: ContactsManager(applicationContext).also { contactsManager = it }
            }
        }
    }

    private fun getSafeAutoResponder(): AutoResponderManager {
        return try {
            com.thakku.assistant.ThakkuApp.instance.autoResponderManager
        } catch (_: Exception) {
            autoResponderManager ?: synchronized(this) {
                autoResponderManager ?: AutoResponderManager.getInstance(applicationContext).also { autoResponderManager = it }
            }
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        instance = this
        try {
            com.thakku.assistant.agent.configureAppCheck(applicationContext, null)
        } catch (e: Exception) {
            Log.w(TAG, "App Check init in listener: ${e.message}")
        }
        try {
            BackgroundDiagnosticTracker.getInstance(applicationContext).recordListenerConnected()
        } catch (_: Exception) {}
        Log.i(TAG, "Chronos WhatsApp Notification Listener connected & active.")
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        instance = null
        Log.w(TAG, "Chronos WhatsApp Notification Listener disconnected. Triggering auto-rebind recovery...")
        try {
            BackgroundDiagnosticTracker.getInstance(applicationContext).recordListenerDisconnected()
        } catch (_: Exception) {}

        // Critical fix for Android 16 / Nothing OS: Automatically re-bind rather than waiting for user to reopen app
        try {
            requestRebind(ComponentName(this, WhatsAppNotificationListenerService::class.java))
            BackgroundDiagnosticTracker.getInstance(applicationContext).recordReconnectionAttempt("onListenerDisconnected auto-recovery")
            Log.i(TAG, "Successfully invoked requestRebind after disconnect event.")
        } catch (e: Throwable) {
            Log.w(TAG, "Auto-rebind failed: ${e.message}")
            try {
                BackgroundDiagnosticTracker.getInstance(applicationContext).recordProcessingError("Auto-rebind recovery failed: ${e.javaClass.simpleName}")
            } catch (_: Exception) {}
        }
    }

    private val batchQueue = MessageBatchQueue(scope, batchWindowMs = 2500L)

    private fun isGroupConversation(extras: Bundle, senderTitle: String): Boolean {
        if (extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, false)) return true
        val conversationTitle = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()
        if (!conversationTitle.isNullOrBlank() && !conversationTitle.equals(senderTitle, ignoreCase = true)) {
            return true
        }
        val lower = senderTitle.lowercase()
        return lower.contains("group") || lower.contains("family") || lower.contains("batch") || lower.contains("team")
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        if (sbn == null) return

        // Emergency Kill Switch: immediately halt all background notification processing
        if (com.thakku.assistant.background.KillSwitchManager.isKillSwitchActive(applicationContext)) {
            Log.d(TAG, "Master kill switch is ON. Ignoring incoming WhatsApp notification to eliminate background battery drain.")
            return
        }

        val pkg = sbn.packageName
        if (pkg == TELEGRAM_PKG || pkg == TELEGRAM_WEB_PKG) {
            handleTelegramAppNotification(sbn, pkg)
            return
        }
        if (pkg != WHATSAPP_PKG && pkg != WHATSAPP_BUSINESS_PKG) return

        try {
            BackgroundDiagnosticTracker.getInstance(applicationContext).recordNotificationReceived(pkg)
        } catch (_: Exception) {}

        val notification = sbn.notification ?: return
        val extras = notification.extras ?: return

        // Skip ongoing events (voice/video calls, WhatsApp Web sync, media upload/backup in progress)
        if (sbn.isOngoing || (notification.flags and Notification.FLAG_ONGOING_EVENT) != 0) {
            Log.d(TAG, "Ignoring ongoing notification from $pkg")
            return
        }
        if (notification.category == Notification.CATEGORY_CALL ||
            notification.category == Notification.CATEGORY_SERVICE ||
            notification.category == Notification.CATEGORY_PROGRESS
        ) {
            Log.d(TAG, "Ignoring non-chat category notification: ${notification.category}")
            return
        }

        // 1. Extract Sender Title
        val senderTitle = extractSenderTitle(extras)
        if (senderTitle.isBlank()) {
            Log.d(TAG, "Ignoring notification with blank sender title.")
            return
        }

        // Skip generic summary notifications
        if (senderTitle.equals("WhatsApp", ignoreCase = true) ||
            senderTitle.equals("WhatsApp Web", ignoreCase = true) ||
            senderTitle.contains("new messages", ignoreCase = true)
        ) {
            Log.d(TAG, "Ignoring generic WhatsApp summary notification: $senderTitle")
            return
        }

        // Module 1: Strict Group Conversation Filter
        if (isGroupConversation(extras, senderTitle)) {
            Log.d(TAG, "Ignoring WhatsApp group message from: $senderTitle")
            return
        }

        // 2. Extract Message Text (strictly excluding bot replies and outgoing device messages)
        val messageText = extractMessageText(extras, senderTitle)
        if (messageText.isBlank()) {
            Log.d(TAG, "Ignoring notification with no new contact message text from $senderTitle")
            return
        }

        // 3. Prevent self-reply echo
        if (isBotMessage(messageText)) {
            Log.d(TAG, "Ignoring self bot message echo for $senderTitle: $messageText")
            return
        }

        val currentContactsManager = getSafeContactsManager()
        val currentAutoResponder = getSafeAutoResponder()
        val availabilityManager = OwnerAvailabilityManager.getInstance(applicationContext)

        // 4. Standalone Command: 'bot' (Resume/Enable)
        if (currentContactsManager.checkIfMessageResumesAiBot(messageText)) {
            currentContactsManager.enableContactAutoReply(senderTitle)
            currentContactsManager.setPersonalChatMode(senderTitle, false)
            availabilityManager.resumeConversationByOwner(senderTitle)
            val botOnReply = currentContactsManager.getBotResumedMessage()
            lastAutoReplySent = botOnReply
            scope.launch {
                sendDirectReply(notification, botOnReply)
                currentAutoResponder.logIncomingMessage(senderTitle, messageText, true, botOnReply)
                postThakkuActiveNotification(senderTitle, botOnReply, isHandover = false)
            }
            return
        }

        // 5. Standalone Command: 'bot off' (Disable)
        if (currentContactsManager.checkIfMessageDisablesAiBot(messageText)) {
            currentContactsManager.disableContactAutoReply(senderTitle)
            val botOffReply = currentContactsManager.getBotDisabledMessage()
            lastAutoReplySent = botOffReply
            scope.launch {
                sendDirectReply(notification, botOffReply)
                currentAutoResponder.logIncomingMessage(senderTitle, messageText, true, botOffReply)
                postThakkuActiveNotification(senderTitle, botOffReply, isHandover = false)
            }
            return
        }

        // 6. Standalone Command: 'pm' (Immediate silent pause)
        if (currentContactsManager.checkIfStandalonePm(messageText)) {
            currentContactsManager.setPersonalChatMode(senderTitle, true, messageText)
            batchQueue.cancelBatch(senderTitle)
            Log.i(TAG, "Contact '$senderTitle' sent standalone PM. Immediately stopped conversation silently.")
            currentAutoResponder.logIncomingMessage(senderTitle, messageText, false, "[PM Received - Conversation paused]")
            return
        }

        // 7. Verify Contact Authorization Toggle (only chat with toggled people)
        val isAuthorized = currentContactsManager.isContactAutoReplyEnabled(senderTitle)
        if (!isAuthorized) {
            Log.d(TAG, "Contact '$senderTitle' is NOT toggled for auto-reply. Muting (no reply sent).")
            currentAutoResponder.logIncomingMessage(senderTitle, messageText, false, null)
            return
        }

        // 8. Check Personal Chat Mode: If active, bot stops completely!
        if (currentContactsManager.isPersonalChatActive(senderTitle)) {
            Log.d(TAG, "Personal Chat Mode (PM) active for '$senderTitle'. Thakku is stopped and takes NO action.")
            currentAutoResponder.logIncomingMessage(senderTitle, messageText, false, "[PM Active - Bot stopped]")
            return
        }

        // 9. Module 2: Check Owner Availability & Manual Takeover
        if (availabilityManager.isOwnerAvailable(senderTitle)) {
            Log.d(TAG, "Owner is AVAILABLE or actively managing chat with '$senderTitle'. Thakku remains silent.")
            return
        }

        // 10. General PM / personal chat request inside sentences
        val isRequestingPersonal = currentContactsManager.checkIfMessageRequestsPersonalChat(messageText)
        if (isRequestingPersonal) {
            currentContactsManager.setPersonalChatMode(senderTitle, true, messageText)
            batchQueue.cancelBatch(senderTitle)
            scope.launch {
                val handoverReply = currentContactsManager.getPersonalChatHandoverMessage()
                lastAutoReplySent = handoverReply
                sendDirectReply(notification, handoverReply)
                currentAutoResponder.logIncomingMessage(senderTitle, messageText, true, handoverReply)
                postThakkuActiveNotification(senderTitle, handoverReply, isHandover = true)
            }
            return
        }

        // 11. Debounce duplicate notifications within 6 seconds using persistent two-tier cache
        if (deduplicator.isDuplicateAndRecord(senderTitle, messageText, 6000L)) {
            Log.d(TAG, "Debounced duplicate notification for $senderTitle: $messageText")
            return
        }

        Log.i(TAG, "Enqueueing message from '$senderTitle' into MessageBatchQueue: $messageText")
        currentAutoResponder.logIncomingMessage(senderTitle, messageText, false, null)

        // Acquire temporary partial wake lock (max 10s) to keep CPU awake during batch window on Nothing OS / Android 16
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        val wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Chronos:WhatsAppMessageWakeLock")
        try {
            wakeLock?.acquire(10_000L)
        } catch (_: Exception) {}

        // 12. Smart Message Batching Queue (Module 5)
        batchQueue.enqueueMessage(senderTitle, messageText) { combinedText ->
            val eventEngine = try {
                com.thakku.assistant.background.BackgroundEventEngine.getInstance(applicationContext)
            } catch (_: Throwable) { null }
            val eventId = UUID.randomUUID().toString()
            eventEngine?.recordStage(
                sourceIntegration = com.thakku.assistant.background.BackgroundSourceIntegration.WHATSAPP,
                sourceAccount = "WhatsApp Listener",
                chatOrContactId = senderTitle,
                eventId = eventId,
                eventType = "INCOMING_BATCH",
                status = com.thakku.assistant.background.BackgroundEventStatus.RECEIVED,
                permissionScope = "CONTACT_AUTHORIZED",
                stageSummary = "Batch ready for evaluation"
            )
            try {
                // Re-check owner availability right before processing batch
                if (availabilityManager.isOwnerAvailable(senderTitle)) {
                    Log.d(TAG, "Owner became available while batching for $senderTitle. Suppressing.")
                    try {
                        BackgroundDiagnosticTracker.getInstance(applicationContext).recordMessageProcessed(senderTitle, replied = false)
                    } catch (_: Exception) {}
                    return@enqueueMessage
                }
                if (currentContactsManager.isPersonalChatActive(senderTitle)) {
                    Log.d(TAG, "Personal Chat Mode became active for $senderTitle. Suppressing.")
                    try {
                        BackgroundDiagnosticTracker.getInstance(applicationContext).recordMessageProcessed(senderTitle, replied = false)
                    } catch (_: Exception) {}
                    return@enqueueMessage
                }

                val recentHistory = currentAutoResponder.getRecentConversation(senderTitle, limit = 10)
                val intent = IntentClassifier.classify(combinedText, recentHistory)

                val gateway = ResponseValidationGateway(currentContactsManager, availabilityManager, currentAutoResponder.antiRepetition)
                val decision = gateway.decideResponseOutcome(senderTitle, combinedText, intent, recentHistory)

                if (decision == ResponseDecision.SILENCE) {
                    Log.i(TAG, "Backend safeguard: Response decision is SILENCE for '$senderTitle' ('$combinedText'). No automated reply sent.")
                    try {
                        BackgroundDiagnosticTracker.getInstance(applicationContext).recordMessageProcessed(senderTitle, replied = false)
                        eventEngine?.recordStage(
                            com.thakku.assistant.background.BackgroundSourceIntegration.WHATSAPP,
                            "WhatsApp Listener", senderTitle, eventId, "OUTBOUND_DECISION",
                            com.thakku.assistant.background.BackgroundEventStatus.PROCESSED_SILENT,
                            "VALIDATION_GATEWAY", "Suppressed by safeguard"
                        )
                    } catch (_: Exception) {}
                    return@enqueueMessage
                }

                val needsNetworkForReply = decision != ResponseDecision.CLARIFY &&
                    intent != MessageIntent.REMINDER_MANAGEMENT &&
                    intent != MessageIntent.REMINDER_REQUEST

                if (needsNetworkForReply && eventEngine != null && !eventEngine.isNetworkAvailable()) {
                    Log.w(TAG, "Device offline during WhatsApp AI generation for '$senderTitle'; scheduling recovery.")
                    eventEngine.recordStage(
                        com.thakku.assistant.background.BackgroundSourceIntegration.WHATSAPP,
                        "WhatsApp Listener", senderTitle, eventId, "AI_GENERATION",
                        com.thakku.assistant.background.BackgroundEventStatus.QUEUED_OFFLINE,
                        "NETWORK_CHECK", "Device offline; remote Gemini call skipped"
                    )
                    try {
                        BackgroundDiagnosticTracker.getInstance(applicationContext)
                            .recordProcessingError("NETWORK_UNAVAILABLE: Offline when generating WhatsApp reply")
                        com.thakku.assistant.background.ChronosBackgroundWorker
                            .enqueueConnectivityRecoverySync(applicationContext)
                    } catch (_: Exception) {}
                    return@enqueueMessage
                }

                val ownerName = currentContactsManager.getOwnerName()
                val customContext = currentContactsManager.getContactCustomContext(senderTitle)

                val replyText = if (decision == ResponseDecision.CLARIFY) {
                    "🤖: Nee entha parayunne? 😂"
                } else {
                    when (intent) {
                        MessageIntent.REMINDER_MANAGEMENT -> {
                            val lower = combinedText.lowercase().trim()
                            if (lower.contains("cancel") || lower.contains("delete")) {
                                currentAutoResponder.reminders.cancelLatestReminder(senderTitle)
                            } else {
                                currentAutoResponder.reminders.listReminders(senderTitle)
                            }
                        }
                        MessageIntent.REMINDER_REQUEST -> {
                            val parsed = currentAutoResponder.reminders.parseAndCreateReminder(senderTitle, combinedText)
                            parsed.confirmationMessage
                        }
                        MessageIntent.WEB_RESEARCH -> {
                            val report = WebSearchService.performResearch(combinedText)
                            GeminiAssistantService.generateWhatsAppReply(
                                contactName = senderTitle,
                                incomingMessage = combinedText,
                                recentHistory = recentHistory,
                                ownerName = ownerName,
                                userCustomPersona = customContext,
                                webResearch = report,
                                intent = intent,
                                context = applicationContext
                            )
                        }
                        else -> {
                            GeminiAssistantService.generateWhatsAppReply(
                                contactName = senderTitle,
                                incomingMessage = combinedText,
                                recentHistory = recentHistory,
                                ownerName = ownerName,
                                userCustomPersona = customContext,
                                intent = intent,
                                context = applicationContext
                            )
                        }
                    }
                }

                // In-flight Re-check immediately before sending
                val validation = gateway.validateOutboundResponse(senderTitle, combinedText, replyText, intent)
                if (!validation.isValid) {
                    Log.w(TAG, "Suppressed by validation gateway: ${validation.reason}")
                    try {
                        BackgroundDiagnosticTracker.getInstance(applicationContext).recordMessageProcessed(senderTitle, replied = false)
                    } catch (_: Exception) {}
                    return@enqueueMessage
                }

                lastAutoReplySent = replyText
                val sent = sendDirectReply(notification, replyText)
                if (sent) {
                    currentAutoResponder.logIncomingMessage(senderTitle, combinedText, true, replyText)
                    currentAutoResponder.antiRepetition.recordMessage(senderTitle, "Thakku", replyText)
                    postThakkuActiveNotification(senderTitle, replyText, isHandover = false)
                    try {
                        BackgroundDiagnosticTracker.getInstance(applicationContext).recordMessageProcessed(senderTitle, replied = true)
                        eventEngine?.recordStage(
                            com.thakku.assistant.background.BackgroundSourceIntegration.WHATSAPP,
                            "WhatsApp Listener", senderTitle, eventId, "REMOTE_INPUT_REPLY",
                            com.thakku.assistant.background.BackgroundEventStatus.PROCESSED_REPLIED,
                            "REMOTE_INPUT", "Quick reply sent"
                        )
                    } catch (_: Exception) {}
                } else {
                    try {
                        BackgroundDiagnosticTracker.getInstance(applicationContext).recordProcessingError("Failed to send quick reply via RemoteInput")
                        eventEngine?.recordStage(
                            com.thakku.assistant.background.BackgroundSourceIntegration.WHATSAPP,
                            "WhatsApp Listener", senderTitle, eventId, "REMOTE_INPUT_REPLY",
                            com.thakku.assistant.background.BackgroundEventStatus.FAILED,
                            "REMOTE_INPUT", "RemoteInput action missing or failed"
                        )
                    } catch (_: Exception) {}
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error in batch reply processing: ${e.message}", e)
                try {
                    BackgroundDiagnosticTracker.getInstance(applicationContext).recordProcessingError(e.message ?: e.javaClass.simpleName)
                } catch (_: Exception) {}
            } finally {
                try {
                    if (wakeLock?.isHeld == true) {
                        wakeLock.release()
                    }
                } catch (_: Exception) {}
            }
        }
    }

    /**
     * Strictly isolated handler for Telegram app notifications (Part 8).
     * Never leaks into WhatsApp contacts/memory or fabricates TDLib status.
     */
    private fun handleTelegramAppNotification(sbn: StatusBarNotification, pkg: String) {
        try {
            BackgroundDiagnosticTracker.getInstance(applicationContext).recordTelegramAppNotificationObserved(true)
        } catch (_: Exception) {}

        val personalMgr = try {
            com.thakku.assistant.telegram.personal.TelegramPersonalManager.getInstance(applicationContext)
        } catch (_: Throwable) { null }

        if (personalMgr?.notificationFallbackEnabled?.value != true) {
            return
        }

        val notification = sbn.notification ?: return
        val extras = notification.extras ?: return
        if (sbn.isOngoing || (notification.flags and Notification.FLAG_ONGOING_EVENT) != 0) return
        if (notification.category == Notification.CATEGORY_CALL ||
            notification.category == Notification.CATEGORY_SERVICE ||
            notification.category == Notification.CATEGORY_PROGRESS
        ) return

        val senderTitle = extractSenderTitle(extras)
        if (senderTitle.isBlank() ||
            senderTitle.equals("Telegram", ignoreCase = true) ||
            senderTitle.contains("new messages", ignoreCase = true)
        ) return

        val messageText = extractMessageText(extras, senderTitle)
        if (messageText.isBlank()) return

        if (deduplicator.isDuplicateAndRecord("tg_notif_$senderTitle", messageText, 6000L)) {
            return
        }

        val sanitizedChatKey = "tg_notif_" + senderTitle.lowercase().replace(Regex("""[^a-z0-9]+"""), "_").trim('_')
        val eventEngine = try {
            com.thakku.assistant.background.BackgroundEventEngine.getInstance(applicationContext)
        } catch (_: Throwable) { null }
        val eventId = UUID.randomUUID().toString()

        eventEngine?.recordStage(
            sourceIntegration = com.thakku.assistant.background.BackgroundSourceIntegration.TELEGRAM_USER_NOTIFICATION,
            sourceAccount = pkg,
            chatOrContactId = sanitizedChatKey,
            eventId = eventId,
            eventType = "NOTIFICATION_FALLBACK_INGEST",
            status = com.thakku.assistant.background.BackgroundEventStatus.PROCESSED_SILENT,
            permissionScope = "OPT_IN_NOTIFICATION_FALLBACK",
            stageSummary = "Recorded Telegram notification event cleanly (no unsolicited reply)"
        )

        scope.launch {
            try {
                val dao = com.thakku.assistant.data.local.ThakkuDatabase.getDatabase(applicationContext).thakkuDao()
                dao.insertTelegramMessage(
                    com.thakku.assistant.data.local.TelegramMessageEntity(
                        id = UUID.randomUUID().toString(),
                        sourceMode = "NOTIFICATION_FALLBACK",
                        chatId = sanitizedChatKey,
                        telegramMessageId = System.currentTimeMillis(),
                        senderId = senderTitle,
                        senderName = senderTitle,
                        text = messageText,
                        timestamp = System.currentTimeMillis(),
                        isOutgoing = false,
                        deliveryStatus = "INGESTED_FALLBACK"
                    )
                )
            } catch (e: Exception) {
                Log.w(TAG, "Telegram notification fallback record skipped: ${e.message}")
            }
        }
    }

    fun isBotMessage(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.startsWith("🤖:") || trimmed.startsWith("🤖 ") || trimmed.startsWith("🤖")) return true
        if (trimmed.startsWith("Thakku:", ignoreCase = true) || trimmed.startsWith("Bot:", ignoreCase = true)) return true
        val lastSent = lastAutoReplySent?.trim()
        if (!lastSent.isNullOrBlank()) {
            if (trimmed.equals(lastSent, ignoreCase = true)) return true
            val cleanTrimmed = trimmed.replace(Regex("""^[🤖:\s]+"""), "").trim()
            val cleanLast = lastSent.replace(Regex("""^[🤖:\s]+"""), "").trim()
            if (cleanTrimmed.isNotEmpty() && cleanTrimmed.equals(cleanLast, ignoreCase = true)) return true
        }
        return false
    }

    private fun extractMessagingStyleHistory(extras: Bundle, contactName: String): List<Pair<String, String>> {
        val messagesParcel = extras.getParcelableArray(Notification.EXTRA_MESSAGES) ?: return emptyList()
        val list = mutableListOf<Pair<String, String>>()
        for (item in messagesParcel) {
            val bundle = item as? Bundle ?: continue
            val text = bundle.getCharSequence("text")?.toString()?.trim() ?: continue
            if (text.isBlank()) continue

            val senderCharSequence = bundle.getCharSequence("sender")
            val senderLabel = when {
                isBotMessage(text) -> "Thakku (Bot)"
                senderCharSequence == null || senderCharSequence.toString().equals("You", ignoreCase = true) -> "Owner"
                else -> contactName
            }
            list.add(senderLabel to text)
        }
        return list
    }

    private fun postThakkuActiveNotification(sender: String, messageText: String, isHandover: Boolean) {
        try {
            val intent = Intent(this, com.thakku.assistant.MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra("OPEN_SECTION", "WHATSAPP")
                putExtra("CONTACT_NAME", sender)
            }
            val pendingIntent = android.app.PendingIntent.getActivity(
                this,
                sender.hashCode(),
                intent,
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
            )

            val title = if (isHandover) {
                "👤 Thakku Handover: $sender needs you"
            } else {
                "🤖 Thakku Active: Replied to $sender"
            }

            val notif = Notification.Builder(this, com.thakku.assistant.ThakkuApp.CHANNEL_ACTIVE_ASSISTANT)
                .setSmallIcon(android.R.drawable.stat_notify_chat)
                .setContentTitle(title)
                .setContentText(messageText)
                .setStyle(Notification.BigTextStyle().bigText(messageText))
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .build()

            val manager = getSystemService(android.app.NotificationManager::class.java)
            manager?.notify(sender.hashCode(), notif)
        } catch (e: Exception) {
            Log.e(TAG, "Error posting Thakku active notification: ${e.message}")
        }
    }

    private fun extractSenderTitle(extras: Bundle): String {
        var raw = extras.getString(Notification.EXTRA_TITLE)
            ?: extras.getString(Notification.EXTRA_CONVERSATION_TITLE)
            ?: extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
            ?: ""

        // Strip trailing message count suffixes e.g. " (2 messages)" or " (2 new messages)"
        raw = raw.replace(Regex("""\s*\(\d+\s+(?:new\s+)?messages?\)\s*$""", RegexOption.IGNORE_CASE), "").trim()
        raw = raw.trimEnd(':', ' ', '-')

        // If title is generic app name ("WhatsApp") or summary, attempt extracting individual sender from MessagingStyle messages
        if (raw.isBlank() || raw.equals("WhatsApp", ignoreCase = true) || raw.contains("new messages", ignoreCase = true)) {
            val messagesParcel = extras.getParcelableArray(Notification.EXTRA_MESSAGES)
            if (!messagesParcel.isNullOrEmpty()) {
                val lastBundle = messagesParcel.last() as? Bundle
                val senderFromBundle = lastBundle?.getCharSequence("sender")?.toString()
                if (!senderFromBundle.isNullOrBlank()) {
                    raw = senderFromBundle.trim()
                }
            }
        }

        return raw
    }

    fun extractMessageText(extras: Bundle, contactName: String = ""): String {
        // 1. Check for MessagingStyle list first (modern WhatsApp format on Android 9-16)
        val messagesParcel = extras.getParcelableArray(Notification.EXTRA_MESSAGES)
        if (!messagesParcel.isNullOrEmpty()) {
            val lastBundle = messagesParcel.last() as? Bundle
            if (lastBundle != null) {
                val lastText = lastBundle.getCharSequence("text")?.toString()?.trim() ?: ""
                val lastSender = lastBundle.getCharSequence("sender")?.toString()?.trim()

                // If the newest message in the notification was sent by the bot:
                if (isBotMessage(lastText)) {
                    return ""
                }

                // If the newest message in the notification was sent by the device owner:
                val isOutgoing = lastSender == null || lastSender.equals("You", ignoreCase = true)
                if (isOutgoing) {
                    AutoResponderManager.recordOwnerActivity()
                    return ""
                }

                // The newest message was sent by the contact!
                if (lastText.isNotBlank()) {
                    return lastText
                }
            }

            // Fallback for multi-message batches: search backwards for the newest non-bot contact message
            for (i in messagesParcel.indices.reversed()) {
                val bundle = messagesParcel[i] as? Bundle ?: continue
                val textFromBundle = bundle.getCharSequence("text")?.toString()?.trim() ?: continue
                if (textFromBundle.isBlank()) continue

                // Strictly skip bot messages / auto-replies
                if (isBotMessage(textFromBundle)) {
                    continue
                }

                val senderName = bundle.getCharSequence("sender")?.toString()?.trim()
                val isOutgoing = senderName == null || senderName.equals("You", ignoreCase = true)
                if (isOutgoing) {
                    AutoResponderManager.recordOwnerActivity()
                    continue
                }

                return textFromBundle
            }
            return ""
        }

        // 2. Check BigText
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim()
        if (!bigText.isNullOrBlank() && !isBotMessage(bigText)) {
            return bigText
        }

        // 3. Fallback to standard EXTRA_TEXT
        val standardText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim()
        if (!standardText.isNullOrBlank() && !isBotMessage(standardText)) {
            return standardText
        }

        // 4. Fallback to EXTRA_TEXT_LINES (InboxStyle)
        val lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
        if (!lines.isNullOrEmpty()) {
            for (i in lines.indices.reversed()) {
                val line = lines[i]?.toString()?.trim() ?: continue
                if (line.isNotBlank() && !isBotMessage(line)) {
                    return line
                }
            }
        }

        return ""
    }

    private fun sendDirectReply(notification: Notification, replyText: String): Boolean {
        val actionList = mutableListOf<Notification.Action>()
        notification.actions?.let { actionList.addAll(it) }
        try {
            val wearableActions = Notification.WearableExtender(notification).actions
            if (!wearableActions.isNullOrEmpty()) {
                actionList.addAll(wearableActions)
            }
        } catch (_: Throwable) {}

        // Priority 1: Match actions with semantic reply or title containing "Reply"
        val replyAction = actionList.firstOrNull { action ->
            !action.remoteInputs.isNullOrEmpty() &&
            (action.semanticAction == Notification.Action.SEMANTIC_ACTION_REPLY ||
             action.title?.toString()?.contains("Reply", ignoreCase = true) == true)
        } ?: actionList.firstOrNull { action ->
            !action.remoteInputs.isNullOrEmpty()
        }

        if (replyAction == null || replyAction.remoteInputs.isNullOrEmpty()) {
            Log.w(TAG, "No quick reply action with RemoteInputs found in notification.")
            return false
        }

        return try {
            val intent = Intent().addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            val bundle = Bundle()
            for (remoteInput in replyAction.remoteInputs) {
                bundle.putCharSequence(remoteInput.resultKey, replyText)
            }
            RemoteInput.addResultsToIntent(replyAction.remoteInputs, intent, bundle)
            replyAction.actionIntent.send(this, 0, intent)
            Log.i(TAG, "Successfully dispatched direct reply via RemoteInput to action: ${replyAction.title}")
            true
        } catch (e: Exception) {
            Log.e(TAG, "Error executing RemoteInput quick reply", e)
            false
        }
    }
}
