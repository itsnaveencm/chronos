package com.thakku.assistant.sms

/**
 * Local deterministic pre-filter for Read-Only SMS messages (Module C).
 * Filters out OTPs, promotional marketing, cashback/loan spam, and routine carrier/bank noise
 * BEFORE invoking Gemini so battery, latency, and quota are preserved and zero false reminders fire.
 */
object SmsSpamFilter {

    data class FilterDecision(
        val shouldProcessWithAi: Boolean,
        val reason: String
    )

    private val otpPatterns = listOf(
        Regex("""(?i)\b(otp|one[\s-]*time[\s-]*pass(word|code)?|verification\s+code|login\s+code|auth(entication)?\s+code|security\s+code|cvv|mpin|tpin)\b"""),
        Regex("""(?i)\buse\s+\d{4,8}\s+to\s+(verify|login|sign\s*in|authenticate|confirm)\b"""),
        Regex("""(?i)\b\d{4,8}\s+is\s+your\s+(otp|verification|login|secret|security)\b"""),
        Regex("""(?i)\bdo\s+not\s+share\s+(this\s+)?(otp|code|pin)\b""")
    )

    private val promotionalPatterns = listOf(
        Regex("""(?i)\b(flat\s+\d+%\s*off|upto\s+\d+%\s*off|cashback|mega\s+sale|flash\s+sale|exclusive\s+offer|promo\s*code|coupon|win\s+rs\.?|jackpot|rummy|dream11|fantasy\s+league|betting|pre-?approved\s+loan|instant\s+loan|credit\s+card\s+offer|apply\s+now|shop\s+now|order\s+now|unsubscribe|opt\s*out|reply\s+stop)\b"""),
        Regex("""(?i)\b(50%\s+data\s+used|90%\s+data\s+used|100%\s+daily\s+data|recharge\s+now|pack\s+expires|jio\s+plan|airtel\s+thanks|vi\s+pack|data\s+quota\s+exhausted)\b""")
    )

    // Actionable keywords that override ambiguous promotional/carrier sender IDs (e.g. university/airline/hospital alerts)
    private val highPriorityActionSignals = listOf(
        Regex("""(?i)\b(exam|examination|hall\s+ticket|viva|deadline|due\s+(date|on|by)|last\s+date|submit\s+by|appointment|doctor|clinic|interview|flight|train|pnr|boarding|departure|court|passport|visa|rescheduled|mandatory)\b""")
    )

    fun evaluate(sender: String, body: String): FilterDecision {
        val cleanBody = body.trim()
        if (cleanBody.length < 10) {
            return FilterDecision(false, "Ignored short/empty SMS (<10 chars).")
        }

        // 1. Always drop OTP / 2FA / verification codes (highest priority privacy & noise guard)
        for (pattern in otpPatterns) {
            if (pattern.containsMatchIn(cleanBody)) {
                return FilterDecision(false, "Blocked OTP / verification code locally.")
            }
        }

        // 2. Check if message carries high-priority actionable signals (exams, travel, appointments, deadlines)
        val hasHighPrioritySignal = highPriorityActionSignals.any { it.containsMatchIn(cleanBody) }
        if (hasHighPrioritySignal) {
            return FilterDecision(true, "Matched actionable event signal; forwarding to Gemini analysis.")
        }

        // 3. Block promotional/marketing/carrier spam
        for (pattern in promotionalPatterns) {
            if (pattern.containsMatchIn(cleanBody)) {
                return FilterDecision(false, "Blocked promotional/carrier spam locally.")
            }
        }

        // 4. Filter pure transactional debit/credit alerts that have no due date or deadline
        val isRoutineBankTxn = Regex("""(?i)\b(debited|credited|a/c\s*x+|acct\s*x+|upi\s*ref|avl\s*bal|available\s+balance)\b""").containsMatchIn(cleanBody)
        if (isRoutineBankTxn) {
            return FilterDecision(false, "Blocked routine bank balance/transaction alert (no due date).")
        }

        return FilterDecision(true, "Passed local spam filter; eligible for Gemini analysis.")
    }
}
