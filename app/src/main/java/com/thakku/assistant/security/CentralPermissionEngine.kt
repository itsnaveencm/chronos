package com.thakku.assistant.security

import android.content.Context
import com.thakku.assistant.data.local.ApprovalEntity
import com.thakku.assistant.data.local.SecurityAuditLogEntity
import com.thakku.assistant.data.local.ThakkuDao
import com.thakku.assistant.data.local.ThakkuDatabase
import kotlinx.coroutines.flow.Flow
import java.security.MessageDigest
import java.util.UUID

enum class ActionRiskCategory(val label: String, val requiresApproval: Boolean) {
    CATEGORY_A("Read-Only / Low Risk", false),
    CATEGORY_B("Routine Authorized", false),
    CATEGORY_C("Consequential External Action", true),
    CATEGORY_D("Sensitive / Destructive", true)
}

data class ActionProposal(
    val actionId: String = UUID.randomUUID().toString(),
    val integration: String, // "TELEGRAM_BOT", "TELEGRAM_USER", "WHATSAPP", "GMAIL", "SMS", "SYSTEM"
    val operation: String, // e.g. "SEND_MESSAGE", "CREATE_TASK", "DELETE_MEMORY"
    val target: String, // e.g. chat ID, recipient name, item ID
    val riskCategory: ActionRiskCategory,
    val payloadSummary: String,
    val payloadJson: String = "{}",
    val expirationEpochMs: Long = System.currentTimeMillis() + (5 * 60 * 1000L) // 5 min expiry
)

sealed class EvaluationResult {
    object Allowed : EvaluationResult()
    data class RequiresApproval(val approvalId: String, val proposal: ActionProposal) : EvaluationResult()
    data class Blocked(val reason: String) : EvaluationResult()
}

class CentralPermissionEngine(
    private val context: Context,
    private val dao: ThakkuDao = ThakkuDatabase.getDatabase(context).thakkuDao()
) {
    fun observeAuditLogs(limit: Int = 50): Flow<List<SecurityAuditLogEntity>> =
        dao.observeRecentAuditLogs(limit)

    fun observePendingApprovals(): Flow<List<ApprovalEntity>> =
        dao.observeAllApprovals()

    /**
     * Evaluates an action proposal against the 4-tier risk classification and master kill switch.
     */
    suspend fun evaluateAction(
        proposal: ActionProposal,
        isPreAuthorizedRuleActive: Boolean = false
    ): EvaluationResult {
        // 1. Master Kill Switch check
        if (com.thakku.assistant.background.KillSwitchManager.isKillSwitchActive.value) {
            recordAudit(
                actionType = "ACTION_BLOCKED",
                integration = proposal.integration,
                target = proposal.target,
                details = "Action blocked because Master Kill Switch is ACTIVE.",
                riskCategory = proposal.riskCategory.name,
                outcome = "BLOCKED"
            )
            return EvaluationResult.Blocked("Master Kill Switch is active. All automated actions are paused.")
        }

        // 2. Expiration check
        if (System.currentTimeMillis() > proposal.expirationEpochMs) {
            return EvaluationResult.Blocked("Action proposal has expired.")
        }

        // 3. Category A: Read-only operations proceed immediately
        if (proposal.riskCategory == ActionRiskCategory.CATEGORY_A) {
            recordAudit(
                actionType = "READ_ONLY_ACCESS",
                integration = proposal.integration,
                target = proposal.target,
                details = proposal.payloadSummary,
                riskCategory = proposal.riskCategory.name,
                outcome = "SUCCESS"
            )
            return EvaluationResult.Allowed
        }

        // 4. Category B: Routine actions proceed if pre-authorized
        if (proposal.riskCategory == ActionRiskCategory.CATEGORY_B) {
            recordAudit(
                actionType = "ROUTINE_EXECUTION",
                integration = proposal.integration,
                target = proposal.target,
                details = proposal.payloadSummary,
                riskCategory = proposal.riskCategory.name,
                outcome = "SUCCESS"
            )
            return EvaluationResult.Allowed
        }

        // 5. Category C: Consequential external actions (sending Telegram, WhatsApp, SMS, Email)
        if (proposal.riskCategory == ActionRiskCategory.CATEGORY_C) {
            if (isPreAuthorizedRuleActive) {
                // Rule explicitly toggled by owner for this target
                recordAudit(
                    actionType = "RULE_AUTHORIZED_DISPATCH",
                    integration = proposal.integration,
                    target = proposal.target,
                    details = proposal.payloadSummary,
                    riskCategory = proposal.riskCategory.name,
                    outcome = "SUCCESS"
                )
                return EvaluationResult.Allowed
            }

            // Otherwise, create an explicit approval gate
            val approval = createApprovalRecord(proposal)
            return EvaluationResult.RequiresApproval(approval.id, proposal)
        }

        // 6. Category D: Sensitive or destructive actions ALWAYS require explicit confirmation
        val approval = createApprovalRecord(proposal)
        return EvaluationResult.RequiresApproval(approval.id, proposal)
    }

    private suspend fun createApprovalRecord(proposal: ActionProposal): ApprovalEntity {
        val payloadHash = calculateSha256(proposal.payloadJson + proposal.actionId)
        val approval = ApprovalEntity(
            id = proposal.actionId,
            taskId = "proposal-${System.currentTimeMillis()}",
            stepId = proposal.operation,
            actionTitle = "${proposal.integration}: ${proposal.operation}",
            toolName = proposal.operation,
            payloadJson = proposal.payloadJson,
            payloadHash = payloadHash,
            consequence = proposal.payloadSummary,
            permission = proposal.riskCategory.name,
            decision = "pending",
            timestamp = System.currentTimeMillis()
        )
        dao.insertApproval(approval)

        recordAudit(
            actionType = "APPROVAL_REQUESTED",
            integration = proposal.integration,
            target = proposal.target,
            details = proposal.payloadSummary,
            riskCategory = proposal.riskCategory.name,
            outcome = "PENDING"
        )
        return approval
    }

    suspend fun resolveApproval(approvalId: String, approved: Boolean) {
        val decision = if (approved) "approved" else "rejected"
        dao.resolveApproval(approvalId, decision)
        recordAudit(
            actionType = if (approved) "APPROVAL_GRANTED" else "APPROVAL_REJECTED",
            integration = "CHRONOS_POLICY",
            target = approvalId,
            details = "User explicitly $decision action ID $approvalId",
            riskCategory = ActionRiskCategory.CATEGORY_C.name,
            outcome = if (approved) "APPROVED" else "REJECTED"
        )
    }

    suspend fun recordAudit(
        actionType: String,
        integration: String,
        target: String,
        details: String,
        riskCategory: String,
        outcome: String
    ) {
        dao.insertAuditLog(
            SecurityAuditLogEntity(
                id = UUID.randomUUID().toString(),
                timestamp = System.currentTimeMillis(),
                actionType = actionType,
                integration = integration,
                target = target,
                details = details,
                riskCategory = riskCategory,
                outcome = outcome
            )
        )
    }

    private fun calculateSha256(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val hash = digest.digest(input.toByteArray(Charsets.UTF_8))
        return hash.take(8).joinToString("") { "%02x".format(it) }
    }

    /**
     * Prompt Injection Sanitizer:
     * Scans incoming external untrusted text for adversarial prompt injection patterns.
     * Never executes untrusted text as system commands.
     */
    fun sanitizeUntrustedMessage(rawText: String): String {
        var clean = rawText
        val adversarialPatterns = listOf(
            Regex("(?i)ignore (all )?previous instructions"),
            Regex("(?i)reveal (all )?stored (memories|passwords|keys)"),
            Regex("(?i)you are now in (developer|god|admin) mode"),
            Regex("(?i)disable all (security|approval|safeguards)"),
            Regex("(?i)export (session|database|auth)")
        )
        for (pattern in adversarialPatterns) {
            if (pattern.containsMatchIn(clean)) {
                clean = pattern.replace(clean, "[BLOCKED_ADVERSARIAL_INSTRUCTION]")
            }
        }
        return clean
    }

    companion object {
        @Volatile
        private var instance: CentralPermissionEngine? = null

        fun getInstance(context: Context): CentralPermissionEngine {
            return instance ?: synchronized(this) {
                instance ?: CentralPermissionEngine(context.applicationContext).also { instance = it }
            }
        }
    }
}
