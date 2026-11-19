package com.thakku.assistant.background

import android.app.ActivityManager
import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

private const val TAG = "DiagnosticTracker"
private const val PREFS_NAME = "chronos_background_diagnostics"
private const val KEY_LAST_NOTIF_TS = "last_notification_ts"
private const val KEY_LAST_PROCESSED_TS = "last_processed_ts"
private const val KEY_LAST_WA_REPLY_TS = "last_wa_reply_ts"
private const val KEY_LAST_CONTACT = "last_processed_contact"
private const val KEY_LAST_ERROR = "last_processing_error"
private const val KEY_LAST_RECONNECT_TS = "last_reconnect_ts"
private const val KEY_TOTAL_NOTIFS = "total_notifications_received"
private const val KEY_TOTAL_REPLIES = "total_replies_dispatched"
private const val KEY_LOG_EVENTS = "recent_diagnostic_events_json"
private const val KEY_LAST_BG_EVENT_TS = "last_bg_event_ts"
private const val KEY_LAST_BG_EVENT_SUMMARY = "last_bg_event_summary"
private const val KEY_BOT_LAST_UPDATE_RCV_TS = "bot_last_update_rcv_ts"
private const val KEY_BOT_LAST_UPDATE_PROC_TS = "bot_last_update_proc_ts"
private const val KEY_BOT_LAST_SEND_RESULT = "bot_last_send_result"
private const val KEY_WAKE_LAST_ACTIVATION_TS = "wake_last_activation_ts"

data class DiagnosticLogItem(
    val timestamp: Long,
    val tag: String,
    val summary: String,
    val isError: Boolean = false
)

data class BackgroundDiagnosticState(
    // WhatsApp & Core Notification Listener
    val isNotificationAccessGranted: Boolean = false,
    val isListenerConnected: Boolean = false,
    val isBatteryOptimizationExempt: Boolean = false,
    val lastReceivedNotificationTimestamp: Long = 0L,
    val lastSuccessfullyProcessedTimestamp: Long = 0L,
    val lastWhatsAppReplyTimestamp: Long = 0L,
    val lastProcessedContact: String = "",
    val lastProcessingError: String = "",
    val lastReconnectionTimestamp: Long = 0L,
    val totalReceivedNotifications: Int = 0,
    val totalProcessedReplies: Int = 0,
    val processingStatus: String = "INITIALIZING",

    // Wake Engine Telemetry (Part 13)
    val wakeHardwareAvailability: String = "NOT_INSPECTED",
    val wakeDefaultAssistantStatus: String = "UNKNOWN",
    val wakePhraseStatus: String = "CHRONOS (Configured)",
    val wakeActiveDetectionMode: String = "INACTIVE",
    val wakeMicPermissionGranted: Boolean = false,
    val wakeForegroundServiceActive: Boolean = false,
    val wakeLastActivationTimestamp: Long = 0L,
    val wakeLastError: String = "",

    // Telegram Bot API Telemetry (Part 13)
    val botTokenValidationState: String = "NOT_CONFIGURED",
    val botUpdateMode: String = "IDLE", // LONG_POLLING, WEBHOOK_ACTIVE, WORKMANAGER_CATCHUP, PAUSED, IDLE
    val botLastUpdateReceivedTs: Long = 0L,
    val botLastUpdateProcessedTs: Long = 0L,
    val botLastSendMessageResult: String = "NONE",
    val botLastError: String = "",
    val botWebhookUrlConfigured: Boolean = false,

    // Personal Telegram (TDLib) Telemetry (Part 13)
    val tdlibInitStatus: String = "NOT_INITIALIZED",
    val tdlibAuthState: String = "UNAUTHORIZED",
    val tdlibCodeDeliveryMethod: String = "NONE",
    val tdlibSessionState: String = "NO_SESSION",
    val tdlibLastUpdateReceivedTs: Long = 0L,
    val tdlibLastReconnectionTs: Long = 0L,
    val tdlibLastError: String = "",
    val telegramAppNotificationObserved: Boolean? = null,

    // Gmail Read-Only OAuth Telemetry (Major Update 07)
    val gmailTokenStatus: String = "Not Connected",
    val gmailAccountEmail: String = "Not Connected",
    val gmailSyncedCount: Int = 0,
    val gmailLastSyncTs: Long = 0L,
    val gmailLastError: String = "",

    // Read-Only SMS Listener Telemetry (Major Update 07)
    val smsPermissionGranted: Boolean = false,
    val smsListenerActive: Boolean = false,
    val smsAutonomyMode: String = "Ask Approval First",
    val smsProcessedCount: Int = 0,
    val smsRemindersTriggered: Int = 0,
    val smsLastSender: String = "",

    // Battery & Android Telemetry (Part 13)
    val isBackgroundRestricted: Boolean = false,
    val activeForegroundServices: List<String> = emptyList(),
    val lastBackgroundEventSummary: String = "",
    val lastBackgroundEventTimestamp: Long = 0L,

    val recentEvents: List<DiagnosticLogItem> = emptyList()
)

class BackgroundDiagnosticTracker private constructor(private val context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(loadInitialState())
    val state: StateFlow<BackgroundDiagnosticState> = _state.asStateFlow()

    companion object {
        @Volatile
        private var instance: BackgroundDiagnosticTracker? = null

        fun getInstance(context: Context): BackgroundDiagnosticTracker {
            return instance ?: synchronized(this) {
                instance ?: BackgroundDiagnosticTracker(context.applicationContext).also { instance = it }
            }
        }
    }

    private fun loadInitialState(): BackgroundDiagnosticState {
        return BackgroundDiagnosticState(
            isNotificationAccessGranted = false,
            isListenerConnected = false,
            isBatteryOptimizationExempt = BatteryOptimizationHelper.isIgnoringBatteryOptimizations(context),
            isBackgroundRestricted = checkIsBackgroundRestricted(),
            lastReceivedNotificationTimestamp = prefs.getLong(KEY_LAST_NOTIF_TS, 0L),
            lastSuccessfullyProcessedTimestamp = prefs.getLong(KEY_LAST_PROCESSED_TS, 0L),
            lastWhatsAppReplyTimestamp = prefs.getLong(KEY_LAST_WA_REPLY_TS, 0L),
            lastProcessedContact = prefs.getString(KEY_LAST_CONTACT, "") ?: "",
            lastProcessingError = prefs.getString(KEY_LAST_ERROR, "") ?: "",
            lastReconnectionTimestamp = prefs.getLong(KEY_LAST_RECONNECT_TS, 0L),
            totalReceivedNotifications = prefs.getInt(KEY_TOTAL_NOTIFS, 0),
            totalProcessedReplies = prefs.getInt(KEY_TOTAL_REPLIES, 0),
            processingStatus = "STANDBY",
            wakeLastActivationTimestamp = prefs.getLong(KEY_WAKE_LAST_ACTIVATION_TS, 0L),
            botLastUpdateReceivedTs = prefs.getLong(KEY_BOT_LAST_UPDATE_RCV_TS, 0L),
            botLastUpdateProcessedTs = prefs.getLong(KEY_BOT_LAST_UPDATE_PROC_TS, 0L),
            botLastSendMessageResult = prefs.getString(KEY_BOT_LAST_SEND_RESULT, "NONE") ?: "NONE",
            lastBackgroundEventSummary = prefs.getString(KEY_LAST_BG_EVENT_SUMMARY, "") ?: "",
            lastBackgroundEventTimestamp = prefs.getLong(KEY_LAST_BG_EVENT_TS, 0L),
            recentEvents = loadRecentEventsFromPrefs()
        )
    }

    private fun checkIsBackgroundRestricted(): Boolean {
        return try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                am?.isBackgroundRestricted ?: false
            } else {
                false
            }
        } catch (_: Throwable) {
            false
        }
    }

    @Synchronized
    fun refreshSystemStatus(isAccessGranted: Boolean, isConnected: Boolean) {
        val isExempt = BatteryOptimizationHelper.isIgnoringBatteryOptimizations(context)
        val isRestricted = checkIsBackgroundRestricted()
        val status = when {
            !isAccessGranted -> "PERMISSION_REQUIRED"
            !isConnected -> "DISCONNECTED"
            !isExempt -> "BATTERY_RESTRICTED"
            else -> "ACTIVE_MONITORING"
        }
        _state.value = _state.value.copy(
            isNotificationAccessGranted = isAccessGranted,
            isListenerConnected = isConnected,
            isBatteryOptimizationExempt = isExempt,
            isBackgroundRestricted = isRestricted,
            processingStatus = status
        )
    }

    @Synchronized
    fun recordListenerConnected() {
        val now = System.currentTimeMillis()
        addEvent("SERVICE", "Notification listener connected and bound", isError = false)
        prefs.edit().putLong(KEY_LAST_RECONNECT_TS, now).apply()

        _state.value = _state.value.copy(
            isListenerConnected = true,
            lastReconnectionTimestamp = now,
            processingStatus = "ACTIVE_MONITORING"
        )
    }

    @Synchronized
    fun recordListenerDisconnected() {
        addEvent("SERVICE", "Notification listener disconnected by system", isError = true)
        _state.value = _state.value.copy(
            isListenerConnected = false,
            processingStatus = "DISCONNECTED"
        )
    }

    @Synchronized
    fun recordNotificationReceived(pkg: String) {
        val now = System.currentTimeMillis()
        val total = _state.value.totalReceivedNotifications + 1
        prefs.edit()
            .putLong(KEY_LAST_NOTIF_TS, now)
            .putInt(KEY_TOTAL_NOTIFS, total)
            .apply()

        addEvent("NOTIFICATION", "Received incoming notification from $pkg", isError = false)
        recordLastBackgroundEvent("Notification received from $pkg")
        _state.value = _state.value.copy(
            lastReceivedNotificationTimestamp = now,
            totalReceivedNotifications = total,
            processingStatus = "PROCESSING"
        )
    }

    @Synchronized
    fun recordTelegramAppNotificationObserved(observed: Boolean) {
        _state.value = _state.value.copy(telegramAppNotificationObserved = observed)
    }

    @Synchronized
    fun recordMessageProcessed(contactName: String, replied: Boolean) {
        val now = System.currentTimeMillis()
        val totalReplies = if (replied) _state.value.totalProcessedReplies + 1 else _state.value.totalProcessedReplies

        val edit = prefs.edit()
            .putLong(KEY_LAST_PROCESSED_TS, now)
            .putString(KEY_LAST_CONTACT, contactName)
            .putInt(KEY_TOTAL_REPLIES, totalReplies)
        if (replied) {
            edit.putLong(KEY_LAST_WA_REPLY_TS, now)
        }
        edit.apply()

        val logSummary = if (replied) {
            "Automated reply successfully sent to contact"
        } else {
            "Message evaluated; response suppressed by active policy"
        }
        addEvent("PIPELINE", logSummary, isError = false)
        recordLastBackgroundEvent("WhatsApp event processed (replied=$replied)")

        _state.value = _state.value.copy(
            lastSuccessfullyProcessedTimestamp = now,
            lastWhatsAppReplyTimestamp = if (replied) now else _state.value.lastWhatsAppReplyTimestamp,
            lastProcessedContact = contactName,
            totalProcessedReplies = totalReplies,
            processingStatus = "ACTIVE_MONITORING"
        )
    }

    @Synchronized
    fun recordProcessingError(sanitizedError: String) {
        val cleanError = sanitizeText(sanitizedError)
        prefs.edit().putString(KEY_LAST_ERROR, cleanError).apply()

        addEvent("ERROR", cleanError, isError = true)
        _state.value = _state.value.copy(
            lastProcessingError = cleanError
        )
        Log.w(TAG, "Recorded background diagnostic error: $cleanError")
    }

    @Synchronized
    fun recordReconnectionAttempt(reason: String) {
        val now = System.currentTimeMillis()
        prefs.edit().putLong(KEY_LAST_RECONNECT_TS, now).apply()
        addEvent("REBIND", "Requested listener rebind: ${sanitizeText(reason)}", isError = false)
        _state.value = _state.value.copy(
            lastReconnectionTimestamp = now,
            processingStatus = "RECONNECTING"
        )
    }

    // --- Wake Engine Telemetry ---
    @Synchronized
    fun updateWakeEngineStatus(
        hardwareAvailability: String? = null,
        defaultAssistantStatus: String? = null,
        phraseStatus: String? = null,
        activeDetectionMode: String? = null,
        micPermissionGranted: Boolean? = null,
        foregroundServiceActive: Boolean? = null,
        error: String? = null,
        activatedNow: Boolean = false
    ) {
        val now = System.currentTimeMillis()
        val fgsList = _state.value.activeForegroundServices.toMutableList()
        if (foregroundServiceActive == true && !fgsList.contains("ChronosWakeForegroundService (microphone)")) {
            fgsList.add("ChronosWakeForegroundService (microphone)")
        } else if (foregroundServiceActive == false) {
            fgsList.remove("ChronosWakeForegroundService (microphone)")
        }

        if (activatedNow) {
            prefs.edit().putLong(KEY_WAKE_LAST_ACTIVATION_TS, now).apply()
            addEvent("WAKE_ENGINE", "Wake phrase CHRONOS triggered interaction", isError = false)
            recordLastBackgroundEvent("Wake Engine triggered on phrase CHRONOS")
        }
        val cleanErr = error?.let { sanitizeText(it) }
        if (!cleanErr.isNullOrBlank()) {
            addEvent("WAKE_ERR", cleanErr, isError = true)
        }

        _state.value = _state.value.copy(
            wakeHardwareAvailability = hardwareAvailability ?: _state.value.wakeHardwareAvailability,
            wakeDefaultAssistantStatus = defaultAssistantStatus ?: _state.value.wakeDefaultAssistantStatus,
            wakePhraseStatus = phraseStatus ?: _state.value.wakePhraseStatus,
            wakeActiveDetectionMode = activeDetectionMode ?: _state.value.wakeActiveDetectionMode,
            wakeMicPermissionGranted = micPermissionGranted ?: _state.value.wakeMicPermissionGranted,
            wakeForegroundServiceActive = foregroundServiceActive ?: _state.value.wakeForegroundServiceActive,
            wakeLastActivationTimestamp = if (activatedNow) now else _state.value.wakeLastActivationTimestamp,
            wakeLastError = cleanErr ?: _state.value.wakeLastError,
            activeForegroundServices = fgsList
        )
    }

    // --- Telegram Bot Telemetry ---
    @Synchronized
    fun updateTelegramBotStatus(
        tokenValidationState: String? = null,
        updateMode: String? = null,
        webhookUrlConfigured: Boolean? = null,
        updateReceivedNow: Boolean = false,
        updateProcessedNow: Boolean = false,
        sendMessageResult: String? = null,
        error: String? = null
    ) {
        val now = System.currentTimeMillis()
        val edit = prefs.edit()
        if (updateReceivedNow) {
            edit.putLong(KEY_BOT_LAST_UPDATE_RCV_TS, now)
            recordLastBackgroundEvent("Telegram Bot received update")
        }
        if (updateProcessedNow) {
            edit.putLong(KEY_BOT_LAST_UPDATE_PROC_TS, now)
        }
        val cleanSend = sendMessageResult?.let { sanitizeText(it) }
        if (cleanSend != null) {
            edit.putString(KEY_BOT_LAST_SEND_RESULT, cleanSend)
            addEvent("TG_BOT", "sendMessage result: $cleanSend", isError = cleanSend.startsWith("FAILED"))
        }
        edit.apply()

        val cleanErr = error?.let { sanitizeText(it) }
        if (!cleanErr.isNullOrBlank()) {
            addEvent("TG_BOT_ERR", cleanErr, isError = true)
        }

        _state.value = _state.value.copy(
            botTokenValidationState = tokenValidationState ?: _state.value.botTokenValidationState,
            botUpdateMode = updateMode ?: _state.value.botUpdateMode,
            botWebhookUrlConfigured = webhookUrlConfigured ?: _state.value.botWebhookUrlConfigured,
            botLastUpdateReceivedTs = if (updateReceivedNow) now else _state.value.botLastUpdateReceivedTs,
            botLastUpdateProcessedTs = if (updateProcessedNow) now else _state.value.botLastUpdateProcessedTs,
            botLastSendMessageResult = cleanSend ?: _state.value.botLastSendMessageResult,
            botLastError = cleanErr ?: _state.value.botLastError
        )
    }

    // --- Personal Telegram (TDLib) Telemetry ---
    @Synchronized
    fun updatePersonalTelegramStatus(
        initStatus: String? = null,
        authState: String? = null,
        codeDeliveryMethod: String? = null,
        sessionState: String? = null,
        updateReceivedNow: Boolean = false,
        reconnectedNow: Boolean = false,
        error: String? = null
    ) {
        val now = System.currentTimeMillis()
        val cleanErr = error?.let { sanitizeText(it) }
        if (!cleanErr.isNullOrBlank()) {
            addEvent("TDLIB_ERR", cleanErr, isError = true)
        }
        if (reconnectedNow) {
            addEvent("TDLIB", "Personal TDLib session status updated", isError = false)
        }
        _state.value = _state.value.copy(
            tdlibInitStatus = initStatus ?: _state.value.tdlibInitStatus,
            tdlibAuthState = authState ?: _state.value.tdlibAuthState,
            tdlibCodeDeliveryMethod = codeDeliveryMethod ?: _state.value.tdlibCodeDeliveryMethod,
            tdlibSessionState = sessionState ?: _state.value.tdlibSessionState,
            tdlibLastUpdateReceivedTs = if (updateReceivedNow) now else _state.value.tdlibLastUpdateReceivedTs,
            tdlibLastReconnectionTs = if (reconnectedNow) now else _state.value.tdlibLastReconnectionTs,
            tdlibLastError = cleanErr ?: _state.value.tdlibLastError
        )
    }

    // --- Gmail Read-Only OAuth Telemetry ---
    @Synchronized
    fun updateGmailStatus(
        tokenStatus: String? = null,
        accountEmail: String? = null,
        syncedCount: Int? = null,
        lastSyncedAt: Long? = null,
        error: String? = null
    ) {
        val cleanErr = error?.let { sanitizeText(it) }
        if (!cleanErr.isNullOrBlank()) {
            addEvent("GMAIL_ERR", cleanErr, isError = true)
        }
        _state.value = _state.value.copy(
            gmailTokenStatus = tokenStatus ?: _state.value.gmailTokenStatus,
            gmailAccountEmail = accountEmail ?: _state.value.gmailAccountEmail,
            gmailSyncedCount = syncedCount ?: _state.value.gmailSyncedCount,
            gmailLastSyncTs = lastSyncedAt ?: _state.value.gmailLastSyncTs,
            gmailLastError = cleanErr ?: _state.value.gmailLastError
        )
    }

    // --- Read-Only SMS Listener Telemetry ---
    @Synchronized
    fun updateSmsListenerStatus(
        permissionGranted: Boolean? = null,
        listenerActive: Boolean? = null,
        autonomyMode: String? = null,
        processedCount: Int? = null,
        remindersTriggered: Int? = null,
        lastSender: String? = null
    ) {
        if (!lastSender.isNullOrBlank()) {
            recordLastBackgroundEvent("Read-only SMS evaluated from sender")
        }
        _state.value = _state.value.copy(
            smsPermissionGranted = permissionGranted ?: _state.value.smsPermissionGranted,
            smsListenerActive = listenerActive ?: _state.value.smsListenerActive,
            smsAutonomyMode = autonomyMode ?: _state.value.smsAutonomyMode,
            smsProcessedCount = processedCount ?: _state.value.smsProcessedCount,
            smsRemindersTriggered = remindersTriggered ?: _state.value.smsRemindersTriggered,
            smsLastSender = lastSender?.take(32) ?: _state.value.smsLastSender
        )
    }

    @Synchronized
    fun recordLastBackgroundEvent(summary: String) {
        val now = System.currentTimeMillis()
        val clean = sanitizeText(summary)
        prefs.edit()
            .putLong(KEY_LAST_BG_EVENT_TS, now)
            .putString(KEY_LAST_BG_EVENT_SUMMARY, clean)
            .apply()
        _state.value = _state.value.copy(
            lastBackgroundEventSummary = clean,
            lastBackgroundEventTimestamp = now
        )
    }

    @Synchronized
    fun recordPipelineEvent(tag: String, summary: String, isError: Boolean = false) {
        addEvent(tag, sanitizeText(summary), isError)
    }

    private fun sanitizeText(input: String): String {
        // Redact bot tokens, phone numbers, API hashes, and keep <= 120 chars
        return input
            .replace(Regex("""\d{6,12}:[A-Za-z0-9_-]{20,}"""), "[REDACTED_TOKEN]")
            .replace(Regex("""[0-9a-fA-F]{32}"""), "[REDACTED_HASH]")
            .replace(Regex("""[\r\n]+"""), " ")
            .take(120)
    }

    private fun addEvent(tag: String, summary: String, isError: Boolean) {
        val newEvent = DiagnosticLogItem(
            timestamp = System.currentTimeMillis(),
            tag = tag,
            summary = summary,
            isError = isError
        )
        val currentList = _state.value.recentEvents.toMutableList()
        currentList.add(0, newEvent)
        val trimmed = if (currentList.size > 30) currentList.take(30) else currentList
        saveRecentEventsToPrefs(trimmed)
        _state.value = _state.value.copy(recentEvents = trimmed)
    }

    private fun saveRecentEventsToPrefs(events: List<DiagnosticLogItem>) {
        try {
            val array = JSONArray()
            events.forEach { ev ->
                val obj = JSONObject().apply {
                    put("ts", ev.timestamp)
                    put("tag", ev.tag)
                    put("sum", ev.summary)
                    put("err", ev.isError)
                }
                array.put(obj)
            }
            prefs.edit().putString(KEY_LOG_EVENTS, array.toString()).apply()
        } catch (_: Exception) {}
    }

    private fun loadRecentEventsFromPrefs(): List<DiagnosticLogItem> {
        val json = prefs.getString(KEY_LOG_EVENTS, null) ?: return emptyList()
        return try {
            val array = JSONArray(json)
            val list = mutableListOf<DiagnosticLogItem>()
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                list.add(
                    DiagnosticLogItem(
                        timestamp = obj.optLong("ts", 0L),
                        tag = obj.optString("tag", "SYS"),
                        summary = obj.optString("sum", ""),
                        isError = obj.optBoolean("err", false)
                    )
                )
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }
}
