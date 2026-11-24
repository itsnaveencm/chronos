package com.thakku.assistant.sms

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Telephony
import android.util.Log
import androidx.core.content.ContextCompat
import com.thakku.assistant.agent.GeminiAssistantService
import com.thakku.assistant.agent.SmsActionableAnalysis
import com.thakku.assistant.agent.ToolRegistry
import com.thakku.assistant.background.BackgroundDiagnosticTracker
import com.thakku.assistant.background.KillSwitchManager
import com.thakku.assistant.data.local.ApprovalEntity
import com.thakku.assistant.data.local.ThakkuDao
import com.thakku.assistant.data.local.ThakkuDatabase
import com.thakku.assistant.memory.HybridMemoryManager
import com.thakku.assistant.memory.MemoryBoundary
import com.thakku.assistant.memory.MemoryCategory
import com.thakku.assistant.notifications.TaskNotificationManager
import com.thakku.assistant.schedule.ClockHandoffHelper
import com.thakku.assistant.schedule.ScheduleManager
import com.thakku.assistant.security.CentralPermissionEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

private const val TAG = "SmsReminderEngine"
private const val PREFS_NAME = "chronos_sms_engine_prefs"
private const val KEY_AUTONOMY_LEVEL = "sms_autonomy_level"
private const val KEY_DEDUP_HASHES = "sms_dedup_hashes_json"
private const val KEY_PROCESSED_COUNT = "sms_processed_count"
private const val KEY_REMINDERS_TRIGGERED = "sms_reminders_triggered"
private const val MAX_DEDUP_HASHES = 300
private const val DEDUP_BUCKET_MS = 15L * 60L * 1000L // 15-minute carrier retry window

enum class SmsAutonomyLevel(val label: String) {
    APPROVAL_REQUIRED("Ask Approval First"),
    AUTO_SCHEDULE("Auto-Schedule Immediately")
}

data class ReadOnlySmsRecord(
    val id: String,
    val sender: String,
    val body: String,
    val timestampMs: Long,
    val formattedTime: String,
    val classification: String = "INBOX",
    val reminderAction: String? = null
)

data class SmsStage1Precheck(
    val shouldRunStage2: Boolean,
    val dedupHash: String,
    val reason: String
)

sealed class SmsProcessingOutcome {
    data class Ignored(val reason: String) : SmsProcessingOutcome()
    data class Deduplicated(val hash: String) : SmsProcessingOutcome()
    data class ApprovalQueued(val approvalId: String, val analysis: SmsActionableAnalysis) : SmsProcessingOutcome()
    data class AutoScheduled(val scheduleId: String, val analysis: SmsActionableAnalysis) : SmsProcessingOutcome()
}

/**
 * Strictly READ-ONLY SMS Intelligence & Reminder Trigger Engine (Module C).
 *
 * Security & Optimization Guarantees:
 * - NEVER requests or uses `SEND_SMS` and NEVER sends SMS replies.
 * - Stage 1 (Zero-API): Drops OTPs, promos, routine bank debit/balance noise, and non-temporal SMS locally.
 * - Stage 2 (Structured Gemini): Runs off-receiver via [SmsAnalysisWorker] with strict JSON schema.
 * - SHA-256 Deduplication (`normalizedSender + normalizedBody + timestampBucket` with adjacent-bucket check)
 *   ensures carrier re-deliveries or inbox re-scans never create duplicate reminders.
 * - Respects Selective Autonomy: queues [ApprovalEntity] by default, or auto-schedules directly via
 *   Major Update 05 [ScheduleManager] when configured by the user.
 * - Stores sanitized SMS notes strictly in [MemoryBoundary.LOCAL_ONLY].
 */
class SmsReminderEngine(
    private val context: Context,
    private val dao: ThakkuDao = ThakkuDatabase.getDatabase(context).thakkuDao(),
    private val analyzer: suspend (String, String, Long) -> SmsActionableAnalysis = { sender, body, ts ->
        GeminiAssistantService.analyzeSmsForActionableEvent(sender, body, ts, context)
    }
) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val diagnostics = BackgroundDiagnosticTracker.getInstance(context)

    private val _autonomyLevel = MutableStateFlow(loadAutonomyLevel())
    val autonomyLevel: StateFlow<SmsAutonomyLevel> = _autonomyLevel.asStateFlow()

    private val _recentSms = MutableStateFlow<List<ReadOnlySmsRecord>>(emptyList())
    val recentSms: StateFlow<List<ReadOnlySmsRecord>> = _recentSms.asStateFlow()

    private val _lastStatus = MutableStateFlow<String?>(null)
    val lastStatus: StateFlow<String?> = _lastStatus.asStateFlow()

    init {
        publishDiagnostics(lastSender = null)
    }

    private fun loadAutonomyLevel(): SmsAutonomyLevel {
        val raw = prefs.getString(KEY_AUTONOMY_LEVEL, SmsAutonomyLevel.APPROVAL_REQUIRED.name)
        return runCatching { SmsAutonomyLevel.valueOf(raw ?: SmsAutonomyLevel.APPROVAL_REQUIRED.name) }
            .getOrDefault(SmsAutonomyLevel.APPROVAL_REQUIRED)
    }

    fun setAutonomyLevel(level: SmsAutonomyLevel) {
        prefs.edit().putString(KEY_AUTONOMY_LEVEL, level.name).apply()
        _autonomyLevel.value = level
        publishDiagnostics(lastSender = null)
    }

    fun hasReceiveSmsPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED

    fun hasReadSmsPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED

    fun hasReadOnlySmsPermissions(): Boolean = hasReceiveSmsPermission() && hasReadSmsPermission()

    fun refreshDiagnostics() {
        publishDiagnostics(lastSender = null)
    }

    /**
     * Fast Stage 1 pre-check called inside [ChronosSmsReceiver] (`goAsync()`):
     * - Checks SHA-256 deduplication without marking Stage 2 complete yet.
     * - Runs zero-API local regex filter; if blocked, marks hash & logs locally so WorkManager
     *   is NEVER woken for OTPs, bank spam, promos, or casual messages.
     */
    fun prefilterIncomingSms(
        sender: String,
        body: String,
        receivedEpochMs: Long = System.currentTimeMillis()
    ): SmsStage1Precheck {
        val cleanSender = sender.trim().ifBlank { "Unknown Sender" }
        val cleanBody = body.trim()
        val dedupHash = computeSmsDedupHash(cleanSender, cleanBody, receivedEpochMs, null)

        if (isAlreadyProcessedInWindow(cleanSender, cleanBody, receivedEpochMs)) {
            return SmsStage1Precheck(false, dedupHash, "Deduplicated at Stage 1 pre-check.")
        }

        val filterDecision = SmsSpamFilter.evaluate(cleanSender, cleanBody)
        if (!filterDecision.shouldProcessWithAi) {
            markProcessed(dedupHash)
            incrementProcessedCount()
            prependRecentRecord(
                ReadOnlySmsRecord(
                    id = dedupHash.take(12),
                    sender = cleanSender,
                    body = cleanBody,
                    timestampMs = receivedEpochMs,
                    formattedTime = formatSmsTime(receivedEpochMs),
                    classification = "FILTERED",
                    reminderAction = filterDecision.reason
                )
            )
            publishDiagnostics(lastSender = cleanSender)
            return SmsStage1Precheck(false, dedupHash, filterDecision.reason)
        }

        return SmsStage1Precheck(true, dedupHash, filterDecision.reason)
    }

    /**
     * Core two-stage SMS pipeline invoked by [SmsAnalysisWorker] (or directly in tests / inbox scans).
     */
    suspend fun processIncomingSms(
        sender: String,
        body: String,
        receivedEpochMs: Long = System.currentTimeMillis(),
        messageId: String? = null
    ): SmsProcessingOutcome = withContext(Dispatchers.IO) {
        if (KillSwitchManager.isKillSwitchActive(context)) {
            return@withContext SmsProcessingOutcome.Ignored("Master Kill Switch is active.")
        }

        val cleanSender = sender.trim().ifBlank { "Unknown Sender" }
        val cleanBody = body.trim()
        val dedupHash = computeSmsDedupHash(cleanSender, cleanBody, receivedEpochMs, messageId)

        if (isAlreadyProcessedInWindow(cleanSender, cleanBody, receivedEpochMs)) {
            Log.d(TAG, "Deduplicated SMS hash=$dedupHash from $cleanSender")
            return@withContext SmsProcessingOutcome.Deduplicated(dedupHash)
        }
        markProcessed(dedupHash)
        incrementProcessedCount()

        // Stage 1: Zero-API local pre-filter (blocks OTPs, promos, routine bank alerts, non-temporal noise)
        val filterDecision = SmsSpamFilter.evaluate(cleanSender, cleanBody)
        if (!filterDecision.shouldProcessWithAi) {
            prependRecentRecord(
                ReadOnlySmsRecord(
                    id = dedupHash.take(12),
                    sender = cleanSender,
                    body = cleanBody,
                    timestampMs = receivedEpochMs,
                    formattedTime = formatSmsTime(receivedEpochMs),
                    classification = "FILTERED",
                    reminderAction = filterDecision.reason
                )
            )
            publishDiagnostics(lastSender = cleanSender)
            return@withContext SmsProcessingOutcome.Ignored(filterDecision.reason)
        }

        // Stage 2: Structured Gemini analysis (strict JSON schema: isActionable, title, triggerTimestamp, confidence)
        val analysis = analyzer(cleanSender, cleanBody, receivedEpochMs)
        if (!analysis.isActionable || analysis.confidence < 0.60f || analysis.eventTitle.isBlank()) {
            prependRecentRecord(
                ReadOnlySmsRecord(
                    id = dedupHash.take(12),
                    sender = cleanSender,
                    body = cleanBody,
                    timestampMs = receivedEpochMs,
                    formattedTime = formatSmsTime(receivedEpochMs),
                    classification = "NON_ACTIONABLE",
                    reminderAction = analysis.reason.ifBlank { "No reminder needed" }
                )
            )
            publishDiagnostics(lastSender = cleanSender)
            return@withContext SmsProcessingOutcome.Ignored(
                analysis.reason.ifBlank { "SMS did not contain an actionable deadline or event." }
            )
        }

        // Step 3: Store sanitized SMS summary strictly in LOCAL_ONLY owner boundary
        runCatching {
            HybridMemoryManager.getInstance(context).recordMemory(
                content = "SMS ${analysis.category} from $cleanSender: ${analysis.eventTitle} (${analysis.eventDescription.take(120)})",
                category = MemoryCategory.TASK_MEMORY,
                sourceContext = "Read-Only SMS Intelligence",
                contextBoundary = MemoryBoundary.LOCAL_ONLY,
                sourceId = "sms_owner_local"
            )
        }

        val triggeredCount = prefs.getInt(KEY_REMINDERS_TRIGGERED, 0) + 1
        prefs.edit().putInt(KEY_REMINDERS_TRIGGERED, triggeredCount).apply()

        // Step 4: Selective Autonomy Execution (Major Update 05 Schedule Engine vs Pending Approvals Gate)
        val outcome = if (_autonomyLevel.value == SmsAutonomyLevel.AUTO_SCHEDULE) {
            executeAutoSchedule(cleanSender, analysis, dedupHash)
        } else {
            queueReminderApproval(cleanSender, analysis, dedupHash)
        }

        val actionSummary = when (outcome) {
            is SmsProcessingOutcome.AutoScheduled ->
                "Auto-scheduled (${ClockHandoffHelper.formatTime(analysis.hour, analysis.minute)})"
            is SmsProcessingOutcome.ApprovalQueued ->
                "Pending Approval (${ClockHandoffHelper.formatTime(analysis.hour, analysis.minute)})"
            else -> null
        }

        prependRecentRecord(
            ReadOnlySmsRecord(
                id = dedupHash.take(12),
                sender = cleanSender,
                body = cleanBody,
                timestampMs = receivedEpochMs,
                formattedTime = formatSmsTime(receivedEpochMs),
                classification = analysis.category,
                reminderAction = actionSummary
            )
        )
        _lastStatus.value = "${analysis.category}: ${analysis.eventTitle} — ${actionSummary ?: "Processed"}"
        publishDiagnostics(lastSender = cleanSender)
        outcome
    }

    private suspend fun executeAutoSchedule(
        sender: String,
        analysis: SmsActionableAnalysis,
        dedupHash: String
    ): SmsProcessingOutcome {
        val createRes = ScheduleManager.createSchedule(
            context = context,
            title = analysis.eventTitle,
            description = "[SMS from $sender] ${analysis.eventDescription}",
            hour = analysis.hour,
            minute = analysis.minute,
            isRecurring = false,
            repeatDays = "",
            targetDateEpochMs = analysis.targetDateEpochMs,
            destinationType = ScheduleManager.DEST_CHRONOS_ALARM
        )
        val schedule = createRes.getOrNull()
            ?: return SmsProcessingOutcome.Ignored("Schedule validation failed: ${createRes.exceptionOrNull()?.message}")

        ScheduleManager.scheduleAsChronosInternalAlarm(context, schedule.id)

        CentralPermissionEngine.getInstance(context).recordAudit(
            actionType = "SMS_REMINDER_AUTO_SCHEDULED",
            integration = "SMS_READONLY",
            target = analysis.eventTitle,
            details = "Auto-scheduled ${analysis.category} reminder from SMS ($sender) via CHRONOS Schedule Engine (hash=${dedupHash.take(8)}).",
            riskCategory = "CATEGORY_B",
            outcome = "SUCCESS"
        )
        return SmsProcessingOutcome.AutoScheduled(schedule.id, analysis)
    }

    private suspend fun queueReminderApproval(
        sender: String,
        analysis: SmsActionableAnalysis,
        dedupHash: String
    ): SmsProcessingOutcome {
        val approvalId = "sms-appr-${dedupHash.take(12)}"
        val payloadObj = JSONObject().apply {
            put("title", analysis.eventTitle)
            put("description", "[SMS from $sender] ${analysis.eventDescription}")
            put("category", analysis.category)
            put("sender", sender)
            put("hour", analysis.hour)
            put("minute", analysis.minute)
            if (analysis.targetDateEpochMs != null) {
                put("targetDateEpochMs", analysis.targetDateEpochMs)
            }
            put("smsHash", dedupHash)
        }
        val payloadJson = payloadObj.toString()
        val timeFormatted = ClockHandoffHelper.formatTime(analysis.hour, analysis.minute)

        val approval = ApprovalEntity(
            id = approvalId,
            taskId = "sms-intel-${dedupHash.take(8)}",
            stepId = "sms-reminder-step",
            actionTitle = "Schedule SMS Reminder: ${analysis.eventTitle}",
            toolName = TOOL_SMS_SCHEDULE_REMINDER,
            payloadJson = payloadJson,
            payloadHash = ToolRegistry.calculateSha256(payloadJson),
            consequence = "Detected ${analysis.category} from $sender. Approving will schedule a CHRONOS exact reminder at $timeFormatted.",
            permission = "CATEGORY_B",
            decision = "pending",
            timestamp = System.currentTimeMillis()
        )
        dao.insertApproval(approval)

        TaskNotificationManager(context).notifyApprovalRequired(
            taskId = approval.taskId,
            taskTitle = "SMS ${analysis.category} Detected",
            actionTitle = analysis.eventTitle,
            consequence = "From $sender • Scheduled time: $timeFormatted. Tap to approve in CHRONOS."
        )

        CentralPermissionEngine.getInstance(context).recordAudit(
            actionType = "SMS_REMINDER_APPROVAL_QUEUED",
            integration = "SMS_READONLY",
            target = analysis.eventTitle,
            details = "Queued reminder approval for ${analysis.category} SMS from $sender (hash=${dedupHash.take(8)}).",
            riskCategory = "CATEGORY_B",
            outcome = "PENDING_APPROVAL"
        )
        return SmsProcessingOutcome.ApprovalQueued(approvalId, analysis)
    }

    /**
     * Executes an approved SMS reminder approval card directly through Major Update 05 [ScheduleManager].
     */
    suspend fun executeApprovedSmsReminder(payloadJson: String): Result<String> = withContext(Dispatchers.IO) {
        return@withContext try {
            val obj = JSONObject(payloadJson)
            val title = obj.optString("title", "SMS Reminder").ifBlank { "SMS Reminder" }
            val description = obj.optString("description", "Created from read-only SMS intelligence")
            val hour = obj.optInt("hour", 9).coerceIn(0, 23)
            val minute = obj.optInt("minute", 0).coerceIn(0, 59)
            val rawTarget = obj.optLong("targetDateEpochMs", -1L)
            val targetEpoch = if (rawTarget > System.currentTimeMillis()) rawTarget else null

            val createRes = ScheduleManager.createSchedule(
                context = context,
                title = title,
                description = description,
                hour = hour,
                minute = minute,
                isRecurring = false,
                repeatDays = "",
                targetDateEpochMs = targetEpoch,
                destinationType = ScheduleManager.DEST_CHRONOS_ALARM
            )
            val schedule = createRes.getOrThrow()
            ScheduleManager.scheduleAsChronosInternalAlarm(context, schedule.id)
            Result.success("Scheduled \"$title\" at ${ClockHandoffHelper.formatTime(hour, minute)} via CHRONOS Schedule Engine.")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Reads recent inbox SMS messages via ContentResolver when READ_SMS is granted.
     * Strictly read-only — never modifies or sends SMS.
     */
    suspend fun refreshRecentInboxSms(limit: Int = 20): Result<List<ReadOnlySmsRecord>> = withContext(Dispatchers.IO) {
        if (!hasReadSmsPermission()) {
            publishDiagnostics(lastSender = null)
            return@withContext Result.failure(SecurityException("READ_SMS permission not granted."))
        }
        return@withContext try {
            val records = mutableListOf<ReadOnlySmsRecord>()
            val projection = arrayOf(
                Telephony.Sms._ID,
                Telephony.Sms.ADDRESS,
                Telephony.Sms.BODY,
                Telephony.Sms.DATE
            )
            context.contentResolver.query(
                Telephony.Sms.Inbox.CONTENT_URI,
                projection,
                null,
                null,
                "${Telephony.Sms.DATE} DESC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(Telephony.Sms._ID)
                val addrIdx = cursor.getColumnIndex(Telephony.Sms.ADDRESS)
                val bodyIdx = cursor.getColumnIndex(Telephony.Sms.BODY)
                val dateIdx = cursor.getColumnIndex(Telephony.Sms.DATE)
                while (cursor.moveToNext() && records.size < limit) {
                    val id = if (idIdx >= 0) cursor.getString(idIdx) ?: UUID.randomUUID().toString() else UUID.randomUUID().toString()
                    val sender = if (addrIdx >= 0) cursor.getString(addrIdx) ?: "Unknown" else "Unknown"
                    val body = if (bodyIdx >= 0) cursor.getString(bodyIdx) ?: "" else ""
                    val dateMs = if (dateIdx >= 0) cursor.getLong(dateIdx) else System.currentTimeMillis()
                    val filter = SmsSpamFilter.evaluate(sender, body)
                    records.add(
                        ReadOnlySmsRecord(
                            id = id,
                            sender = sender,
                            body = body,
                            timestampMs = dateMs,
                            formattedTime = formatSmsTime(dateMs),
                            classification = if (filter.shouldProcessWithAi) "ELIGIBLE" else "FILTERED",
                            reminderAction = if (!filter.shouldProcessWithAi) filter.reason else null
                        )
                    )
                }
            }
            _recentSms.value = records
            publishDiagnostics(lastSender = records.firstOrNull()?.sender)
            Result.success(records)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Computes canonical SHA-256 deduplication hash from `normalizedSender + normalizedBody + timestampBucket`.
     * Independent of volatile carrier/inbox message IDs so redeliveries and inbox re-scans produce
     * identical hashes and never create duplicate reminders.
     */
    internal fun computeSmsDedupHash(
        sender: String,
        body: String,
        receivedEpochMs: Long,
        @Suppress("UNUSED_PARAMETER") messageId: String? = null
    ): String {
        val bucket = receivedEpochMs / DEDUP_BUCKET_MS
        return computeBucketHash(sender, body, bucket)
    }

    private fun computeBucketHash(sender: String, body: String, bucket: Long): String {
        val normSender = sender.trim().lowercase(Locale.ROOT).replace(Regex("""\s+"""), "")
        val normBody = body.trim().lowercase(Locale.ROOT).replace(Regex("""\s+"""), " ")
        val canonical = "sms:$normSender|$normBody|$bucket"
        val digest = MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    /**
     * Checks both the current 15-minute bucket and the immediately preceding bucket
     * so duplicate deliveries arriving across a bucket boundary are still deduplicated.
     */
    @Synchronized
    private fun isAlreadyProcessedInWindow(sender: String, body: String, receivedEpochMs: Long): Boolean {
        val stored = loadProcessedHashes().toSet()
        if (stored.isEmpty()) return false
        val bucket = receivedEpochMs / DEDUP_BUCKET_MS
        val currentHash = computeBucketHash(sender, body, bucket)
        if (stored.contains(currentHash)) return true
        val previousHash = computeBucketHash(sender, body, bucket - 1L)
        return stored.contains(previousHash)
    }

    @Synchronized
    private fun markProcessed(hash: String) {
        val list = loadProcessedHashes().toMutableList()
        if (!list.contains(hash)) {
            list.add(0, hash)
        }
        val trimmed = if (list.size > MAX_DEDUP_HASHES) list.take(MAX_DEDUP_HASHES) else list
        val arr = JSONArray()
        trimmed.forEach { arr.put(it) }
        prefs.edit().putString(KEY_DEDUP_HASHES, arr.toString()).apply()
    }

    private fun incrementProcessedCount() {
        val totalProcessed = prefs.getInt(KEY_PROCESSED_COUNT, 0) + 1
        prefs.edit().putInt(KEY_PROCESSED_COUNT, totalProcessed).apply()
    }

    private fun loadProcessedHashes(): List<String> {
        val raw = prefs.getString(KEY_DEDUP_HASHES, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { idx -> arr.optString(idx) }.filter { it.isNotBlank() }
        }.getOrDefault(emptyList())
    }

    fun clearDeduplicationCache() {
        prefs.edit().remove(KEY_DEDUP_HASHES).apply()
    }

    private fun prependRecentRecord(record: ReadOnlySmsRecord) {
        val current = _recentSms.value.filterNot { it.id == record.id }
        _recentSms.value = (listOf(record) + current).take(30)
    }

    private fun formatSmsTime(epochMs: Long): String {
        val sdf = SimpleDateFormat("dd MMM, h:mm a", Locale.getDefault())
        return sdf.format(Date(epochMs))
    }

    private fun publishDiagnostics(lastSender: String?) {
        diagnostics.updateSmsListenerStatus(
            permissionGranted = hasReadOnlySmsPermissions(),
            listenerActive = hasReceiveSmsPermission() && !KillSwitchManager.isKillSwitchActive(context),
            autonomyMode = _autonomyLevel.value.label,
            processedCount = prefs.getInt(KEY_PROCESSED_COUNT, 0),
            remindersTriggered = prefs.getInt(KEY_REMINDERS_TRIGGERED, 0),
            lastSender = lastSender
        )
    }

    companion object {
        const val TOOL_SMS_SCHEDULE_REMINDER = "SMS_SCHEDULE_REMINDER"

        @Volatile
        private var instance: SmsReminderEngine? = null

        fun getInstance(context: Context): SmsReminderEngine {
            return instance ?: synchronized(this) {
                instance ?: SmsReminderEngine(context.applicationContext).also { instance = it }
            }
        }
    }
}
