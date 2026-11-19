package com.thakku.assistant.workspace

import android.util.Log

private const val TAG = "ResponseValidation"

enum class ResponseDecision {
    RESPOND,
    CLARIFY,
    SILENCE
}

data class ValidationResult(
    val isValid: Boolean,
    val reason: String = "OK",
    val decision: ResponseDecision = ResponseDecision.RESPOND
)

class ResponseValidationGateway(
    private val contactsManager: ContactsManager,
    private val availabilityManager: OwnerAvailabilityManager,
    private val antiRepetitionEngine: AntiRepetitionEngine
) {

    /**
     * Pre-generation decision mechanism. Evaluates whether Thakku should RESPOND, CLARIFY, or remain in SILENCE.
     * Enforces the primary rule: THAKKU must never initiate, check-in, or respond to conversational dead-ends.
     */
    fun decideResponseOutcome(
        contactName: String,
        incomingMessage: String,
        intent: MessageIntent,
        recentHistory: List<Pair<String, String>> = emptyList()
    ): ResponseDecision {
        // 1. Is the contact explicitly authorized?
        if (!contactsManager.isContactAutoReplyEnabled(contactName)) {
            Log.d(TAG, "Decide outcome: Contact '$contactName' is untoggled. Outcome: SILENCE")
            return ResponseDecision.SILENCE
        }

        // 2. Personal Chat Mode (PM) active?
        if (contactsManager.isPersonalChatActive(contactName)) {
            Log.d(TAG, "Decide outcome: Personal chat active for '$contactName'. Outcome: SILENCE")
            return ResponseDecision.SILENCE
        }

        // 3. Owner available or in manual takeover?
        if (availabilityManager.isOwnerAvailable(contactName)) {
            Log.d(TAG, "Decide outcome: Owner available or taking over for '$contactName'. Outcome: SILENCE")
            return ResponseDecision.SILENCE
        }

        // 4. Acknowledgements / Noise / Dead-end messages -> SILENCE
        if (intent == MessageIntent.ACKNOWLEDGEMENT || intent == MessageIntent.MEANINGLESS_NOISE) {
            Log.d(TAG, "Decide outcome: Message '$incomingMessage' is ack or noise. Outcome: SILENCE")
            return ResponseDecision.SILENCE
        }

        // 5. Incomplete single teasers without prior context -> SILENCE until batching or context arrives
        if (intent == MessageIntent.INCOMPLETE_MESSAGE && recentHistory.isEmpty()) {
            Log.d(TAG, "Decide outcome: Incomplete teaser fragment. Outcome: SILENCE")
            return ResponseDecision.SILENCE
        }

        // 6. Unclear messages -> CLARIFY (unless previous bot message was already a clarification)
        if (intent == MessageIntent.UNCLEAR_MESSAGE) {
            val lastBotReply = recentHistory.lastOrNull {
                it.first.contains("Thakku", ignoreCase = true) || it.second.startsWith("🤖")
            }?.second
            if (lastBotReply != null && (lastBotReply.contains("entha parayunne") || lastBotReply.contains("manassilaayilla") || lastBotReply.contains("uddeshichath"))) {
                Log.d(TAG, "Clarification was already sent with no intelligible response. Outcome: SILENCE.")
                return ResponseDecision.SILENCE
            }
            return ResponseDecision.CLARIFY
        }

        return ResponseDecision.RESPOND
    }

    /**
     * Final gatekeeping check immediately before any WhatsApp automated reply is dispatched.
     * Prevents race conditions, delayed stale messages, or leakages.
     */
    fun validateOutboundResponse(
        contactName: String,
        incomingMessage: String,
        candidateReply: String,
        intent: MessageIntent
    ): ValidationResult {
        // 1. Is the contact explicitly authorized?
        if (!contactsManager.isContactAutoReplyEnabled(contactName)) {
            return ValidationResult(false, "Contact '$contactName' is not toggled for auto-reply.", ResponseDecision.SILENCE)
        }

        // 2. Has the contact sent PM or is in personal chat mode?
        if (contactsManager.isPersonalChatActive(contactName)) {
            return ValidationResult(false, "Personal Chat Mode (PM) is active for '$contactName'. Bot is silent.", ResponseDecision.SILENCE)
        }

        // 3. Is the owner available or has taken over?
        if (availabilityManager.isOwnerAvailable(contactName)) {
            return ValidationResult(false, "Owner is available or actively managing conversation with '$contactName'.", ResponseDecision.SILENCE)
        }

        // 4. Is this response necessary? (Suppression of ACKNOWLEDGEMENTS or MEANINGLESS NOISE)
        if (intent == MessageIntent.ACKNOWLEDGEMENT || intent == MessageIntent.MEANINGLESS_NOISE) {
            return ValidationResult(false, "Message is acknowledgement or noise ('$incomingMessage'). Suppressing unnecessary reply for clean chat.", ResponseDecision.SILENCE)
        }

        // 5. Is the candidate reply blank or malformed?
        if (candidateReply.isBlank()) {
            return ValidationResult(false, "Candidate reply is empty.", ResponseDecision.SILENCE)
        }

        // 6. Anti-repetition check
        if (antiRepetitionEngine.isRepetitive(contactName, candidateReply)) {
            return ValidationResult(false, "Candidate reply was flagged as repetitive by AntiRepetitionEngine.", ResponseDecision.SILENCE)
        }

        return ValidationResult(true, "Validation passed.", ResponseDecision.RESPOND)
    }
}
