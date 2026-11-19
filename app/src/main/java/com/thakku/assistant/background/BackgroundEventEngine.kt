package com.thakku.assistant.background

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import com.thakku.assistant.security.ActionProposal
import com.thakku.assistant.security.ActionRiskCategory
import com.thakku.assistant.security.CentralPermissionEngine
import com.thakku.assistant.security.EvaluationResult
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.IOException
import java.util.UUID

private const val TAG = "BackgroundEventEngine"

enum class BackgroundSourceIntegration {
    WHATSAPP,
    TELEGRAM_BOT,
    TELEGRAM_USER_TDLIB,
    TELEGRAM_USER_NOTIFICATION,
    GMAIL,
    SMS,
    WAKE_ENGINE
}

enum class BackgroundEventStatus {
    RECEIVED,
    VALIDATED,
    REJECTED_INVALID,
    REJECTED_UNAUTHENTICATED,
    DENIED_PERMISSION,
    SUPPRESSED_PAUSED,
    DEDUPLICATED,
    QUEUED_OFFLINE,
    AWAITING_APPROVAL,
    PROCESSED_REPLIED,
    PROCESSED_SILENT,
    FAILED
}

/**
 * Unified sanitized event record for the Central Background Event Engine (Part 10).
 * Never holds raw credentials, auth codes, or confidential message bodies.
 */
data class BackgroundEventRecord(
    val sourceIntegration: BackgroundSourceIntegration,
    val sourceAccount: String,
    val chatOrContactId: String,
    val eventId: String = UUID.randomUUID().toString(),
    val timestamp: Long = System.currentTimeMillis(),
    val eventType: String,
    val status: BackgroundEventStatus,
    val permissionScope: String,
    val stageSummary: String = ""
)

/**
 * Shared internal pipeline for incoming background events across WhatsApp,
 * Telegram Bot, Personal Telegram, Wake Engine, Gmail, and SMS while
 * strictly preserving separate integration authentication & memory boundaries.
 */
class BackgroundEventEngine private constructor(private val context: Context) {

    private val tracker = BackgroundDiagnosticTracker.getInstance(context)
    private val permissionEngine = CentralPermissionEngine.getInstance(context)

    private val _recentEvents = MutableStateFlow<List<BackgroundEventRecord>>(emptyList())
    val recentEvents: StateFlow<List<BackgroundEventRecord>> = _recentEvents.asStateFlow()

    @Synchronized
    fun recordStage(
        sourceIntegration: BackgroundSourceIntegration,
        sourceAccount: String,
        chatOrContactId: String,
        eventId: String,
        eventType: String,
        status: BackgroundEventStatus,
        permissionScope: String,
        stageSummary: String = ""
    ): BackgroundEventRecord {
        val record = BackgroundEventRecord(
            sourceIntegration = sourceIntegration,
            sourceAccount = sourceAccount,
            chatOrContactId = chatOrContactId,
            eventId = eventId,
            timestamp = System.currentTimeMillis(),
            eventType = eventType,
            status = status,
            permissionScope = permissionScope,
            stageSummary = stageSummary.take(100)
        )
        val updated = (_recentEvents.value + record).takeLast(40)
        _recentEvents.value = updated
        tracker.recordLastBackgroundEvent("${sourceIntegration.name}: ${status.name}")
        return record
    }

    /**
     * Checks Kill Switch + integration permission + CentralPermissionEngine rules cleanly.
     */
    suspend fun evaluateOutboundDispatch(
        sourceIntegration: BackgroundSourceIntegration,
        sourceAccount: String,
        chatOrContactId: String,
        eventId: String,
        targetDisplay: String,
        isChatOrContactAuthorized: Boolean,
        isPreAuthorizedAutoReply: Boolean,
        isPausedOrOwnerBusy: Boolean,
        sanitizedSummary: String,
        payloadJson: String
    ): EvaluationResult {
        if (KillSwitchManager.isKillSwitchActive(context)) {
            recordStage(
                sourceIntegration, sourceAccount, chatOrContactId, eventId,
                "OUTBOUND_DISPATCH", BackgroundEventStatus.SUPPRESSED_PAUSED,
                "KILL_SWITCH", "Suppressed by master kill switch"
            )
            return EvaluationResult.Blocked("Master Kill Switch is active.")
        }

        if (!isChatOrContactAuthorized) {
            recordStage(
                sourceIntegration, sourceAccount, chatOrContactId, eventId,
                "OUTBOUND_DISPATCH", BackgroundEventStatus.DENIED_PERMISSION,
                "CHAT_UNAUTHORIZED", "Chat/contact authorization disabled"
            )
            return EvaluationResult.Blocked("Chat or contact is not authorized.")
        }

        if (isPausedOrOwnerBusy) {
            recordStage(
                sourceIntegration, sourceAccount, chatOrContactId, eventId,
                "OUTBOUND_DISPATCH", BackgroundEventStatus.SUPPRESSED_PAUSED,
                "PAUSED_OR_OWNER_ACTIVE", "Integration paused or owner managing chat"
            )
            return EvaluationResult.Blocked("Paused or owner active.")
        }

        val proposal = ActionProposal(
            integration = sourceIntegration.name,
            operation = "SEND_EXTERNAL_REPLY",
            target = targetDisplay,
            riskCategory = ActionRiskCategory.CATEGORY_C,
            payloadSummary = sanitizedSummary,
            payloadJson = payloadJson
        )

        val eval = permissionEngine.evaluateAction(
            proposal = proposal,
            isPreAuthorizedRuleActive = isPreAuthorizedAutoReply
        )

        when (eval) {
            is EvaluationResult.Allowed -> {
                recordStage(
                    sourceIntegration, sourceAccount, chatOrContactId, eventId,
                    "OUTBOUND_DISPATCH", BackgroundEventStatus.VALIDATED,
                    "AUTO_REPLY_AUTHORIZED", "Authorized for dispatch"
                )
            }
            is EvaluationResult.RequiresApproval -> {
                recordStage(
                    sourceIntegration, sourceAccount, chatOrContactId, eventId,
                    "OUTBOUND_DISPATCH", BackgroundEventStatus.AWAITING_APPROVAL,
                    "HUMAN_APPROVAL_REQUIRED", "Queued in Vault approval gate"
                )
            }
            is EvaluationResult.Blocked -> {
                recordStage(
                    sourceIntegration, sourceAccount, chatOrContactId, eventId,
                    "OUTBOUND_DISPATCH", BackgroundEventStatus.DENIED_PERMISSION,
                    "POLICY_BLOCKED", eval.reason
                )
            }
        }
        return eval
    }

    /**
     * Checks live device internet connectivity before making remote Gemini or Telegram calls.
     */
    fun isNetworkAvailable(): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (e: Throwable) {
            Log.w(TAG, "Connectivity check fallback: ${e.message}")
            true
        }
    }

    /**
     * Bounded retry with exponential backoff for IDEMPOTENT operations only (e.g., getMe, getUpdates, read sync).
     * Never use for non-idempotent outbound message sends whose delivery outcome may be uncertain!
     */
    suspend fun <T> withBoundedIdempotentRetry(
        maxAttempts: Int = 3,
        initialDelayMs: Long = 1000L,
        operationName: String,
        block: suspend (attempt: Int) -> Result<T>
    ): Result<T> {
        var currentDelay = initialDelayMs
        var lastError: Throwable? = null
        for (attempt in 1..maxAttempts) {
            if (!isNetworkAvailable()) {
                return Result.failure(IOException("Network offline before $operationName"))
            }
            val result = try {
                block(attempt)
            } catch (e: Exception) {
                Result.failure(e)
            }
            if (result.isSuccess) return result
            lastError = result.exceptionOrNull()
            if (attempt < maxAttempts) {
                Log.d(TAG, "$operationName attempt $attempt failed (${lastError?.message}); backing off ${currentDelay}ms")
                delay(currentDelay)
                currentDelay *= 2
            }
        }
        return Result.failure(lastError ?: IOException("$operationName failed after $maxAttempts attempts"))
    }

    companion object {
        @Volatile
        private var instance: BackgroundEventEngine? = null

        fun getInstance(context: Context): BackgroundEventEngine {
            return instance ?: synchronized(this) {
                instance ?: BackgroundEventEngine(context.applicationContext).also { instance = it }
            }
        }
    }
}
