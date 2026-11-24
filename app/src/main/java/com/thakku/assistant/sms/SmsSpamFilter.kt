package com.thakku.assistant.sms

import java.util.Locale

/**
 * Stage 1 (Zero-API) local deterministic pre-filter for Read-Only SMS messages (Module C).
 *
 * Immediately drops:
 * 1. Short/empty messages (< 10 chars).
 * 2. OTPs, 2FA, CVV, MPIN, login/verification codes (never sent to Gemini).
 * 3. Promotional/marketing/gambling/loan/telecom data quota spam (via body regex + DLT sender-ID checks).
 * 4. Routine bank balance/debit/credit/UPI/ATM alerts without a payment due date.
 * 5. Messages lacking both actionable domain cues (exam, admit card, appointment, travel, bill due, etc.)
 *    and temporal/date cues — preventing wasted battery and Gemini quota on casual chatter or receipts.
 */
object SmsSpamFilter {

    data class FilterDecision(
        val shouldProcessWithAi: Boolean,
        val reason: String
    )

    // Stage 1A: OTP / Verification / Security codes — strictly blocked locally
    private val otpPatterns = listOf(
        Regex("""(?i)\b(otp|one[\s-]*time[\s-]*pass(word|code)?|verification\s+code|login\s+code|auth(entication)?\s+code|security\s+code|secret\s+code|cvv|mpin|tpin|m-?pin)\b"""),
        Regex("""(?i)\buse\s+\d{4,8}\s+to\s+(verify|login|sign\s*in|authenticate|confirm)\b"""),
        Regex("""(?i)\b\d{4,8}\s+is\s+your\s+(otp|verification|login|secret|security|one[\s-]*time)\b"""),
        Regex("""(?i)\bdo\s+not\s+share\s+(this\s+)?(otp|code|pin|password)\b"""),
        Regex("""(?i)\bG-\d{5,8}\b"""),
        Regex("""(?i)\bvalid\s+for\s+\d{1,2}\s*(min|mins|minutes|sec|seconds)\b.*\b\d{4,8}\b""")
    )

    // Stage 1B: Promotional, marketing, loan, gaming, and telecom data-quota spam
    private val promotionalPatterns = listOf(
        Regex("""(?i)\b(flat\s+\d+%\s*off|up\s*to\s+\d+%\s*off|upto\s+\d+%\s*off|cashback|mega\s+sale|flash\s+sale|big\s+billion|exclusive\s+offer|promo\s*code|coupon|voucher|win\s+rs\.?|jackpot|rummy|dream11|fantasy\s+league|betting|casino|pre-?approved\s+loan|instant\s+loan|personal\s+loan|credit\s+card\s+offer|apply\s+now|shop\s+now|order\s+now|grab\s+now|buy\s+now|limited\s+period\s+offer|unsubscribe|opt\s*out|reply\s+stop|click\s+here\s+to\s+claim)\b"""),
        Regex("""(?i)\b(50%\s+data\s+used|90%\s+data\s+used|100%\s+daily\s+data|daily\s+data\s+quota|recharge\s+now|pack\s+expires|jio\s+plan|airtel\s+thanks|vi\s+pack|bsnl\s+offer|data\s+quota\s+exhausted|unlimited\s+5g|caller\s+tune)\b""")
    )

    // Indian TRAI DLT promotional sender IDs end with "-P" (e.g., "VM-SHOPPR-P") or numeric promo shortcodes
    private val promotionalSenderPattern = Regex("""(?i)^([A-Z]{2}-[A-Z0-9]{3,12}-P|PROMO|OFFER|DEALS|LOAN|RUMMY|WIN\d*)$""")

    // Routine bank/UPI debit/credit/balance alerts without a due date
    private val routineBankTxnPattern = Regex(
        """(?i)\b(debited|credited|a/c\s*x+|acct\s*x+|account\s*x+|upi\s*ref|imps\s*ref|neft\s*ref|avl\s*bal|available\s+balance|clear\s+bal|withdrawn|spent\s+on\s+(your\s+)?(card|credit|debit)|txn\s+of\s+rs\.?|sent\s+rs\.?\s*\d+)\b"""
    )

    // Explicit payment/bill due override so real due-date reminders from banks/utilities still pass
    private val paymentDueSignal = Regex(
        """(?i)\b(due\s+(date|on|by)|payment\s+due|bill\s+due|pay\s+before|last\s+date\s+to\s+pay|emi\s+due|fee\s+due|min\s+due|total\s+due)\b"""
    )

    // Stage 1C: High-priority actionable event domains (exams, admit cards, travel, appointments, deadlines)
    private val actionableDomainSignals = Regex(
        """(?i)\b(exam|examination|admit\s+card|hall\s+ticket|viva|practical|assignment|submission|deadline|due\s+(date|on|by)|last\s+date|submit\s+by|appointment|doctor|clinic|hospital|dentist|interview|flight|train|pnr|boarding|departure|bus\s+ticket|check-?in|court|hearing|passport|visa|biometric|rescheduled|mandatory|payment\s+due|bill\s+due|emi\s+due|fee\s+due|renew\s+by|webinar|meeting\s+scheduled|scheduled\s+(for|at|on))\b"""
    )

    // Stage 1D: Explicit temporal / date / time cues
    private val temporalCuesPattern = Regex(
        """(?i)\b(today|tomorrow|tonight|day\s+after|next\s+week|this\s+(monday|tuesday|wednesday|thursday|friday|saturday|sunday)|on\s+(mon|tue|wed|thu|fri|sat|sun)|before\s+\d{1,2}|by\s+\d{1,2}|\d{1,2}:\d{2}(\s*[ap]m)?|\d{1,2}\s*[ap]m|\d{1,2}[-/]\d{1,2}([-/]\d{2,4})?|\d{1,2}\s+(jan|feb|mar|apr|may|jun|jul|aug|sep|sept|oct|nov|dec)[a-z]*|(jan|feb|mar|apr|may|jun|jul|aug|sep|sept|oct|nov|dec)[a-z]*\s+\d{1,2})\b"""
    )

    fun evaluate(sender: String, body: String): FilterDecision {
        val cleanSender = sender.trim()
        val cleanBody = body.trim()
        if (cleanBody.length < 10) {
            return FilterDecision(false, "Stage 1 drop: short/empty SMS (<10 chars).")
        }

        // 1. Always drop OTP / 2FA / verification codes (highest-priority privacy & quota guard)
        for (pattern in otpPatterns) {
            if (pattern.containsMatchIn(cleanBody)) {
                return FilterDecision(false, "Stage 1 drop: OTP / verification code blocked locally.")
            }
        }

        val hasActionableDomain = actionableDomainSignals.containsMatchIn(cleanBody)
        val hasTemporalCue = temporalCuesPattern.containsMatchIn(cleanBody)
        val hasPaymentDue = paymentDueSignal.containsMatchIn(cleanBody)

        // 2. Drop TRAI promotional sender IDs unless carrying an explicit actionable domain + time/date cue
        if (promotionalSenderPattern.matches(cleanSender.uppercase(Locale.ROOT)) && !(hasActionableDomain && hasTemporalCue)) {
            return FilterDecision(false, "Stage 1 drop: promotional sender ID ($cleanSender).")
        }

        // 3. Block promotional/marketing/telecom spam (even if it mentions "today" or "midnight")
        for (pattern in promotionalPatterns) {
            if (pattern.containsMatchIn(cleanBody) && !hasActionableDomain) {
                return FilterDecision(false, "Stage 1 drop: promotional/telecom spam blocked locally.")
            }
        }

        // 4. Filter routine bank debit/credit/balance alerts unless they carry an explicit payment due date
        if (routineBankTxnPattern.containsMatchIn(cleanBody) && !hasPaymentDue) {
            return FilterDecision(false, "Stage 1 drop: routine bank balance/debit alert (no due date).")
        }

        // 5. High-priority actionable event signals (exam, admit card, appointment, flight, payment due, etc.)
        if (hasActionableDomain) {
            return FilterDecision(true, "Stage 1 pass: actionable event signal detected.")
        }

        // 6. Drop messages without any time/date/action cues so Gemini is never called on casual/non-event SMS
        if (!hasTemporalCue) {
            return FilterDecision(false, "Stage 1 drop: no actionable event or time/date cue.")
        }

        // 7. Temporal cue alone without obvious spam/bank noise -> allow Stage 2 Gemini structured check
        return FilterDecision(true, "Stage 1 pass: temporal/date cue detected for Stage 2 extraction.")
    }
}
