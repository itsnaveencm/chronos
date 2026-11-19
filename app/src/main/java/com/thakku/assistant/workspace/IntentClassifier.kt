package com.thakku.assistant.workspace

enum class MessageIntent {
    BOT_COMMAND,          // "bot", "bot off", "pm"
    ACKNOWLEDGEMENT,      // "ok", "hmm", "aah", "sheri", emojis -> SUPPRESS REPLY (SILENCE)
    MEANINGLESS_NOISE,    // keyboard smash, "asdfg", ".....", "???" -> SILENCE
    UNCLEAR_MESSAGE,      // "nee endha thenga aada ee parayunne?" -> CLARIFY
    CONVERSATION_END,     // "bye", "good night", "gn" -> reply once and end
    REMINDER_REQUEST,     // "remind me to...", "ormippikku", "naale 8 manikku..."
    REMINDER_MANAGEMENT,  // "reminders", "cancel reminder", "change reminder"
    CALCULATION,          // "15% of 2000", "25 * 4", "ethraya 500 + 300"
    WEB_RESEARCH,         // current events, recent news, today's weather, results, who is current...
    KNOWLEDGE_QUERY,      // universal knowledge: science, tech, history, programming, facts
    FOLLOW_UP,            // "ath engane different aanu?", "disadvantages entha?"
    CASUAL_CONVERSATION,  // general friendly Manglish chat
    INCOMPLETE_MESSAGE    // "eda", "machu", "oru karyam" (batching wait)
}

object IntentClassifier {

    private val ACKNOWLEDGEMENT_SET = setOf(
        "ok", "k", "hmm", "hmmm", "hmmmm", "aah", "aa", "aha", "sheri", "cool",
        "super", "nice", "fine", "kk", "hm", "yes", "no", "sherida", "sheri machu",
        "ok machu", "ok da", "k da", "aaha", "oh", "oho", "shari", "athe", "nalla movie aanu",
        "nallatha", "shariyannu", "ath sheriya", "athre ullu"
    )

    private val EMOJI_ONLY_REGEX = Regex("""^[\p{So}\p{Sk}\p{Sm}\p{Sc}\p{C}\s\uD83C-\uDBFF\uDC00-\uDFFF]+$""")
    private val KEYBOARD_SMASH_REGEX = Regex("""(?i)\b(asdf\w*|qwerty\w*|zxcv\w*|[bcdfghjklmnpqrstvwxyz]{6,})\b""")
    private val REPEATED_CHAR_SMASH = Regex("""^(.)\1{4,}$""")

    fun classify(message: String, recentHistory: List<Pair<String, String>> = emptyList()): MessageIntent {
        val trimmed = message.trim()
        val lower = trimmed.lowercase()

        // 1. Standalone Bot Commands (Strict whole string matches)
        if (lower == "bot" || lower == "#bot" || lower == "bot on") {
            return MessageIntent.BOT_COMMAND
        }
        if (lower == "bot off" || lower == "#bot off" || lower == "stop bot") {
            return MessageIntent.BOT_COMMAND
        }
        if (lower == "pm" || lower == "dm" || lower == "#pm") {
            return MessageIntent.BOT_COMMAND
        }

        // 2. Meaningless Noise (Punctuation-only, keyboard smash, gibberish) -> SILENCE
        if (trimmed.length > 1 && trimmed.all { !it.isLetterOrDigit() } && !EMOJI_ONLY_REGEX.matches(trimmed)) {
            return MessageIntent.MEANINGLESS_NOISE
        }
        if (KEYBOARD_SMASH_REGEX.matches(lower) || (REPEATED_CHAR_SMASH.matches(lower) && !ACKNOWLEDGEMENT_SET.contains(lower))) {
            return MessageIntent.MEANINGLESS_NOISE
        }

        // 3. Acknowledgements (No reply needed according to clean chat & silence rules)
        if (ACKNOWLEDGEMENT_SET.contains(lower) || (trimmed.length <= 4 && ACKNOWLEDGEMENT_SET.any { lower.startsWith(it) })) {
            return MessageIntent.ACKNOWLEDGEMENT
        }
        if (EMOJI_ONLY_REGEX.matches(trimmed) && trimmed.length <= 6) {
            return MessageIntent.ACKNOWLEDGEMENT
        }

        // 4. Unclear but potentially meaningful messages -> CLARIFY
        if (lower.contains("endha thenga") || lower.contains("enthu thenga") ||
            lower.contains("entha thenga") || lower.contains("ee parayunne") && lower.contains("thenga") ||
            lower.contains("entharanu") && lower.length < 12
        ) {
            return MessageIntent.UNCLEAR_MESSAGE
        }

        // 3. Conversation End
        if (lower == "bye" || lower == "good night" || lower == "gn" || lower == "goodnight" ||
            lower == "tata" || lower == "pinne kaanaam" || lower == "see you" || lower.startsWith("bye ")
        ) {
            return MessageIntent.CONVERSATION_END
        }

        // 4. Reminder Management (listing or cancelling reminders)
        if (lower == "reminders" || lower == "my reminders" || lower.contains("show reminders") ||
            lower.contains("list reminders") || lower.startsWith("cancel reminder") ||
            lower.startsWith("delete reminder") || lower.startsWith("change reminder")
        ) {
            return MessageIntent.REMINDER_MANAGEMENT
        }

        // 5. Reminder Request
        if (lower.contains("remind") || lower.contains("reminder") ||
            lower.contains("ormippikku") || lower.contains("ormippikkane") ||
            lower.contains("ormapputhanam") || lower.contains("ormappikkanam") ||
            (lower.contains("naale") && (lower.contains("manikku") || lower.contains("call") || lower.contains("gym") || lower.contains("pokanam")))
        ) {
            return MessageIntent.REMINDER_REQUEST
        }

        // 6. Incomplete message / teaser fragments
        val fragmentWords = setOf("eda", "machu", "machane", "bro", "oru karyam", "oru karyam und", "kelkkunno", "parayatte")
        if (fragmentWords.contains(lower) || lower == "eda" || lower == "machu") {
            return MessageIntent.INCOMPLETE_MESSAGE
        }

        // 7. Calculations
        val hasMathSymbols = lower.contains(Regex("""\b(\d+[\s]*[+\-*/%^][\s]*\d+)\b""")) ||
                lower.contains("calculate") || lower.contains("percentage") || lower.contains("square root") ||
                lower.contains(Regex("""\b\d+%\s+of\s+\d+\b""")) || lower.contains("ethraya") && lower.contains(Regex("""\d+"""))
        if (hasMathSymbols) {
            return MessageIntent.CALCULATION
        }

        // 8. Follow-up detection (when referring to prior subject without naming it)
        val isFollowUpPattern = lower.startsWith("ath ") || lower.startsWith("ith ") ||
                lower.contains("athinte") || lower.contains("ithinte") ||
                lower.contains("disadvantages entha") || lower.contains("advantages entha") ||
                lower.contains("engane different") || lower.contains("pinne entha undaye") ||
                lower == "why?" || lower == "engane?" || lower == "enthu kondu?" || lower.startsWith("ennitu ")
        if (isFollowUpPattern && recentHistory.isNotEmpty()) {
            return MessageIntent.FOLLOW_UP
        }

        // 9. Web Research (time-sensitive, recent, live queries)
        val searchTriggers = listOf(
            "current", "latest", "today", "yesterday", "recent", "who is the current",
            "weather", "score", "match", "exam date", "result", "election",
            "gold rate", "petrol price", "president aara", "prime minister aara",
            "cm aara", "governor aara", "notification", "released", "news",
            "ippozhathe", "puthiya", "innathe", "raavilathey"
        )
        if (searchTriggers.any { lower.contains(it) }) {
            return MessageIntent.WEB_RESEARCH
        }

        // 10. Knowledge Query (science, tech, geography, history, general explanation)
        val knowledgeTriggers = listOf(
            "entha", "enthanu", "what is", "how does", "why is", "who was", "where is",
            "explain", "meaning", "definition", "science", "physics", "quantum",
            "black hole", "gravity", "computer", "algorithm", "python", "kotlin",
            "history", "photosynthesis", "dna", "earth", "moon", "sun", "galaxy"
        )
        if (knowledgeTriggers.any { lower.contains(it) } || lower.endsWith("?")) {
            return MessageIntent.KNOWLEDGE_QUERY
        }

        // Default to casual Manglish chat
        return MessageIntent.CASUAL_CONVERSATION
    }
}
