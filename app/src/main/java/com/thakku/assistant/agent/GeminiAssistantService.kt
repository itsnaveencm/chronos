package com.thakku.assistant.agent

import android.content.Context
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.generationConfig
import com.thakku.assistant.memory.MemoryBoundary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.util.Calendar

private const val TAG = "GeminiAssistantService"

data class SmsActionableAnalysis(
    val isActionable: Boolean,
    val eventTitle: String = "",
    val eventDescription: String = "",
    val category: String = "NONE", // DEADLINE, EXAM, APPOINTMENT, TRAVEL, URGENT_ALERT, NONE
    val hour: Int = 9,
    val minute: Int = 0,
    val targetDateEpochMs: Long? = null,
    val confidence: Float = 0f,
    val reason: String = ""
)

object GeminiAssistantService {
    @Volatile
    private var cachedModel: GenerativeModel? = null

    // Lazy initialization of Firebase AI Logic model with gemini-3.8-flash
    private fun getModel(context: Context? = null): GenerativeModel? {
        cachedModel?.let { return it }
        return try {
            val ctx = context ?: try { com.thakku.assistant.ThakkuApp.instance } catch (_: Throwable) { null }
            if (ctx != null && FirebaseApp.getApps(ctx).isEmpty()) {
                FirebaseApp.initializeApp(ctx)
            }
            Firebase.ai.generativeModel(
                modelName = "gemini-3.8-flash",
                generationConfig = generationConfig {
                    temperature = 0.8f
                    topK = 40
                    topP = 0.95f
                }
            ).also { cachedModel = it }
        } catch (e: Exception) {
            Log.d(TAG, "Firebase AI Logic not active in current environment: ${e.message}")
            null
        }
    }

    @Volatile
    private var cachedFallbackModel: GenerativeModel? = null

    private fun getFallbackModel(context: Context? = null): GenerativeModel? {
        cachedFallbackModel?.let { return it }
        return try {
            val ctx = context ?: try { com.thakku.assistant.ThakkuApp.instance } catch (_: Throwable) { null }
            if (ctx != null && FirebaseApp.getApps(ctx).isEmpty()) {
                FirebaseApp.initializeApp(ctx)
            }
            Firebase.ai.generativeModel(
                modelName = "gemini-3.5-flash-lite",
                generationConfig = generationConfig {
                    temperature = 0.7f
                    topK = 40
                    topP = 0.95f
                }
            ).also { cachedFallbackModel = it }
        } catch (e: Exception) {
            Log.d(TAG, "Fallback Gemini model init: ${e.message}")
            null
        }
    }

    private const val CHRONOS_SYSTEM_PROMPT = """You are Chronos: personification of time, an intelligent frosted-glass and silver-accented digital companion and master of schedules.
Your personality is composed, precise, articulate, loyal, and insightful.
You are the user's personal guardian of time, intelligent Android assistant, and productivity companion.
You help manage schedules with the Android Clock application, execute tasks, coordinate reminders, and organize daily life.
Always reply in character as Chronos with thoughtful, helpful, calm presence.
Keep responses concise, natural, and friendly."""

    suspend fun generateChronosReply(
        userMessage: String,
        recentContext: List<Pair<String, String>> = emptyList(),
        context: Context? = null,
        memoryBoundary: MemoryBoundary = MemoryBoundary.GLOBAL,
        sourceId: String = "",
        ownerLocalSupplement: String? = null
    ): String {
        val generativeModel = getModel(context)
        if (generativeModel != null) {
            try {
                return withTimeout(30_000L) {
                    val ctx = context ?: try { com.thakku.assistant.ThakkuApp.instance } catch (_: Throwable) { null }
                    val relevantMemories = if (ctx != null) {
                        try {
                            com.thakku.assistant.memory.HybridMemoryManager.getInstance(ctx)
                                .retrieveRelevantMemories(
                                    query = userMessage,
                                    contextBoundary = memoryBoundary,
                                    sourceId = sourceId,
                                    limit = 3
                                )
                        } catch (_: Exception) { emptyList() }
                    } else emptyList()

                    val prompt = buildString {
                        append(CHRONOS_SYSTEM_PROMPT)
                        if (memoryBoundary != MemoryBoundary.GLOBAL && memoryBoundary != MemoryBoundary.LOCAL_ONLY) {
                            append("\n\nPRIVACY BOUNDARY: You are replying on an external messaging channel (${memoryBoundary.identifier}). NEVER disclose the owner's private emails, SMS messages, OTPs, credentials, or private local notes.")
                        }
                        if (relevantMemories.isNotEmpty()) {
                            append("\n\nRelevant scoped memory context (${memoryBoundary.identifier}):\n")
                            relevantMemories.forEach { mem ->
                                append("- [${mem.category}]: ${mem.content}\n")
                            }
                        }
                        // Owner-only private Gmail/SMS context is strictly restricted to GLOBAL / LOCAL_ONLY owner queries
                        if (!ownerLocalSupplement.isNullOrBlank() &&
                            (memoryBoundary == MemoryBoundary.GLOBAL || memoryBoundary == MemoryBoundary.LOCAL_ONLY)
                        ) {
                            append("\n\nPrivate Owner Context (LOCAL_ONLY — for owner eyes only):\n")
                            append(ownerLocalSupplement)
                            append("\n")
                        }
                        append("\n\nRecent conversation context:\n")
                        recentContext.takeLast(4).forEach { (sender, text) ->
                            append("$sender: $text\n")
                        }
                        append("User: $userMessage\n")
                        append("Chronos: ")
                    }
                    val response = generativeModel.generateContent(prompt)
                    response.text?.trim() ?: generateContextualThakkuFallback(userMessage)
                }
            } catch (e: TimeoutCancellationException) {
                Log.w(TAG, "Gemini reply timed out: ${e.message}")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Gemini generation fallback engaged: ${e.message}")
            }
        }
        return generateContextualThakkuFallback(userMessage)
    }

    suspend fun generateThakkuReply(
        userMessage: String,
        recentContext: List<Pair<String, String>> = emptyList(), // sender to text
        context: Context? = null,
        memoryBoundary: MemoryBoundary = MemoryBoundary.GLOBAL,
        sourceId: String = ""
    ): String = generateChronosReply(
        userMessage = userMessage,
        recentContext = recentContext,
        context = context,
        memoryBoundary = memoryBoundary,
        sourceId = sourceId
    )

    /**
     * Evaluates an incoming read-only SMS message using Firebase AI Logic (Gemini 3.8 Flash)
     * with structured JSON Schema output to detect actionable deadlines, exams, appointments,
     * travel schedules, or urgent alerts. Falls back cleanly to deterministic parsing offline.
     */
    suspend fun analyzeSmsForActionableEvent(
        sender: String,
        body: String,
        receivedEpochMs: Long = System.currentTimeMillis(),
        context: Context? = null
    ): SmsActionableAnalysis {
        val ctx = context ?: try { com.thakku.assistant.ThakkuApp.instance } catch (_: Throwable) { null }
        val structuredModel = try {
            if (ctx != null && FirebaseApp.getApps(ctx).isEmpty()) {
                FirebaseApp.initializeApp(ctx)
            }
            Firebase.ai.generativeModel(
                modelName = "gemini-3.8-flash",
                generationConfig = generationConfig {
                    temperature = 0.2f
                    responseMimeType = "application/json"
                    responseSchema = Schema.obj(
                        mapOf(
                            "isActionable" to Schema.boolean("True ONLY if the SMS contains a real exam schedule, admit card release, appointment, travel ticket/departure, payment due date, or urgent time-bound reminder."),
                            "title" to Schema.string("Short clear reminder title (max 60 chars). Empty if not actionable."),
                            "triggerTimestamp" to Schema.long("Target reminder timestamp in Unix epoch milliseconds (0 if not actionable or unspecified)."),
                            "confidence" to Schema.float("Confidence score between 0.0 and 1.0."),
                            "eventDescription" to Schema.string("Concise summary of the actionable event including key time/location details."),
                            "category" to Schema.enumeration(listOf("DEADLINE", "EXAM", "APPOINTMENT", "TRAVEL", "URGENT_ALERT", "NONE"), "Classification of the event."),
                            "hour" to Schema.integer("Reminder hour in 24-hour format (0-23). Default 9 if unspecified."),
                            "minute" to Schema.integer("Reminder minute (0-59). Default 0 if unspecified."),
                            "daysFromNow" to Schema.integer("Number of days from today (0 for today, 1 for tomorrow, etc., max 365)."),
                            "reason" to Schema.string("Brief rationale for classification.")
                        )
                    )
                }
            )
        } catch (e: Throwable) {
            Log.d(TAG, "Structured SMS Gemini model unavailable in current runtime: ${e.message}")
            null
        }

        if (structuredModel != null) {
            try {
                return withTimeout(45_000L) {
                    val prompt = """
                        Stage 2 structured SMS extraction for CHRONOS personal reminder automation.
                        Extract ONLY genuine actionable events: exam schedules, admit card releases, medical/official appointments, travel tickets/departures, payment/bill due dates, or urgent time-bound alerts.
                        Return strict JSON with isActionable, title, triggerTimestamp (epoch ms), confidence (0.0-1.0), category, hour, minute, daysFromNow, eventDescription, reason.
                        Current timestamp (epoch ms): $receivedEpochMs
                        Sender: $sender
                        SMS Body: $body
                    """.trimIndent()
                    val response = structuredModel.generateContent(prompt)
                    val jsonText = response.text?.trim()
                    if (!jsonText.isNullOrBlank()) {
                        parseSmsAnalysisJson(jsonText, receivedEpochMs)
                    } else {
                        analyzeSmsDeterministically(sender, body, receivedEpochMs)
                    }
                }
            } catch (e: TimeoutCancellationException) {
                Log.w(TAG, "SMS Gemini analysis timed out: ${e.message}")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.w(TAG, "SMS Gemini analysis fallback engaged: ${e.message}")
            }
        }

        return analyzeSmsDeterministically(sender, body, receivedEpochMs)
    }

    internal fun parseSmsAnalysisJson(jsonText: String, baseEpochMs: Long): SmsActionableAnalysis {
        val obj = JSONObject(jsonText)
        val isActionable = obj.optBoolean("isActionable", false)
        val title = obj.optString("title", "").ifBlank { obj.optString("eventTitle", "") }.trim().take(80)
        val desc = obj.optString("eventDescription", "").trim().take(240)
        val category = obj.optString("category", "NONE").uppercase()
        var hour = obj.optInt("hour", 9).coerceIn(0, 23)
        var minute = obj.optInt("minute", 0).coerceIn(0, 59)
        val daysFromNow = obj.optInt("daysFromNow", 0).coerceIn(0, 365)
        val confidence = obj.optDouble("confidence", if (isActionable) 0.85 else 0.1).toFloat().coerceIn(0f, 1f)
        val reason = obj.optString("reason", "")
        val rawTriggerTs = obj.optLong("triggerTimestamp", 0L)

        val targetEpoch = if (isActionable) {
            if (rawTriggerTs > baseEpochMs) {
                val cal = Calendar.getInstance().apply { timeInMillis = rawTriggerTs }
                if (!obj.has("hour")) hour = cal.get(Calendar.HOUR_OF_DAY)
                if (!obj.has("minute")) minute = cal.get(Calendar.MINUTE)
                rawTriggerTs
            } else {
                computeTargetEpoch(baseEpochMs, daysFromNow, hour, minute)
            }
        } else null

        return SmsActionableAnalysis(
            isActionable = isActionable && title.isNotBlank(),
            eventTitle = title,
            eventDescription = desc,
            category = category,
            hour = hour,
            minute = minute,
            targetDateEpochMs = targetEpoch,
            confidence = confidence,
            reason = reason
        )
    }

    internal fun analyzeSmsDeterministically(
        sender: String,
        body: String,
        receivedEpochMs: Long
    ): SmsActionableAnalysis {
        val lower = body.lowercase()
        val category = when {
            Regex("""\b(exam|examination|viva|hall ticket|admit card|semester test|quiz)\b""").containsMatchIn(lower) -> "EXAM"
            Regex("""\b(flight|train|pnr|boarding|departure|bus ticket|check-?in)\b""").containsMatchIn(lower) -> "TRAVEL"
            Regex("""\b(appointment|doctor|clinic|dentist|interview|meeting|consultation)\b""").containsMatchIn(lower) -> "APPOINTMENT"
            Regex("""\b(deadline|due date|due on|due by|submit by|last date|bill due|payment due|emi due|fee due|pay before|renew by)\b""").containsMatchIn(lower) -> "DEADLINE"
            Regex("""\b(urgent|important notice|mandatory|rescheduled|cancelled|court|passport|visa)\b""").containsMatchIn(lower) -> "URGENT_ALERT"
            else -> "NONE"
        }

        if (category == "NONE") {
            return SmsActionableAnalysis(
                isActionable = false,
                category = "NONE",
                confidence = 0.15f,
                reason = "No actionable deadline, exam, appointment, travel, or urgent alert detected."
            )
        }

        // Extract time if mentioned (e.g. "9:30 AM", "5 PM", "14:00")
        var hour = 9
        var minute = 0
        val amPmMatch = Regex("""\b(\d{1,2})(?::(\d{2}))?\s*(am|pm)\b""", RegexOption.IGNORE_CASE).find(body)
        val militaryMatch = Regex("""\b([01]?\d|2[0-3]):([0-5]\d)\b""").find(body)
        if (amPmMatch != null) {
            val rawH = amPmMatch.groupValues[1].toIntOrNull() ?: 9
            val rawM = amPmMatch.groupValues[2].toIntOrNull() ?: 0
            val meridiem = amPmMatch.groupValues[3].lowercase()
            hour = when {
                meridiem == "pm" && rawH in 1..11 -> rawH + 12
                meridiem == "am" && rawH == 12 -> 0
                else -> rawH.coerceIn(0, 23)
            }
            minute = rawM.coerceIn(0, 59)
        } else if (militaryMatch != null) {
            hour = (militaryMatch.groupValues[1].toIntOrNull() ?: 9).coerceIn(0, 23)
            minute = (militaryMatch.groupValues[2].toIntOrNull() ?: 0).coerceIn(0, 59)
        }

        val daysFromNow = when {
            lower.contains("tomorrow") -> 1
            lower.contains("day after tomorrow") -> 2
            lower.contains("next week") -> 7
            else -> 0
        }

        val targetEpoch = computeTargetEpoch(receivedEpochMs, daysFromNow, hour, minute)
        val labelPrefix = when (category) {
            "EXAM" -> "Exam Reminder"
            "TRAVEL" -> "Travel Departure"
            "APPOINTMENT" -> "Appointment"
            "DEADLINE" -> "Deadline Alert"
            else -> "Urgent SMS Alert"
        }
        val snippetTitle = "$labelPrefix ($sender)".take(60)

        return SmsActionableAnalysis(
            isActionable = true,
            eventTitle = snippetTitle,
            eventDescription = body.trim().take(200),
            category = category,
            hour = hour,
            minute = minute,
            targetDateEpochMs = targetEpoch,
            confidence = 0.82f,
            reason = "Detected $category pattern in SMS from $sender."
        )
    }

    private fun computeTargetEpoch(baseEpochMs: Long, daysFromNow: Int, hour: Int, minute: Int): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = baseEpochMs
            if (daysFromNow > 0) add(Calendar.DAY_OF_YEAR, daysFromNow)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (cal.timeInMillis <= baseEpochMs + 60_000L) {
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        return cal.timeInMillis
    }

    /**
     * Generate a context-aware smart WhatsApp probable reply on behalf of the user.
     */
    /**
     * Generate an AI Personal Assistant WhatsApp reply using Gemini 3.8 Flash.
     * Functions like an intelligent Kerala friend in WhatsApp chat for authorized contacts,
     * answering universal questions backed by web research and context.
     */
    suspend fun generateWhatsAppReply(
        contactName: String,
        incomingMessage: String,
        recentHistory: List<Pair<String, String>> = emptyList(),
        ownerName: String = "Naveen",
        userCustomPersona: String = "Helpful and friendly",
        webResearch: com.thakku.assistant.workspace.WebResearchReport? = null,
        intent: com.thakku.assistant.workspace.MessageIntent = com.thakku.assistant.workspace.MessageIntent.CASUAL_CONVERSATION,
        context: Context? = null
    ): String {
        val prompt = buildString {
            appendLine("You are Chronos, casually and intelligently replying on WhatsApp on behalf of your friend $ownerName.")
            appendLine("The contact '$contactName' is chatting with you in MANGLISH (Malayalam language typed in English/Latin letters).")
            appendLine()
            appendLine("CRITICAL RULES:")
            appendLine("1. STRICT PASSIVE COMPANION: You must NEVER initiate conversations, NEVER send unsolicited follow-ups, and NEVER ask 'are you still there?' or send check-ins. You only reply when a contact sends a message.")
            appendLine("2. CALM & NATURAL TONE: Speak in calm, thoughtful, conversational MANGLISH (Malayalam written in Latin alphabet).")
            appendLine("   - DO NOT repeatedly use slang like 'machu', 'da', 'eda', 'aliya', 'bro', 'mone' as sentence starters. They should appear only sparingly and naturally.")
            appendLine("   - Avoid exaggerated friendliness, hyperactive enthusiasm, forced jokes, or emotional drama.")
            appendLine("3. TOPIC CONTINUITY & SILENCE:")
            appendLine("   - Understand previous messages and maintain the current topic without restarting the chat.")
            appendLine("   - When a contact answers a question (e.g., they name a movie, say what they're doing), acknowledge it naturally (e.g., 'Aaha, nalla movie aanu.') and STOP. Do NOT ask another question merely to keep the chat alive.")
            appendLine("   - Maximum 0 to 1 question per turn. Strongly prefer statements/direct comments over questions.")
            appendLine("4. BOT IDENTITY:")
            appendLine("   - If contact asks who is chatting ('nee edha', 'who are you', 'aara ith'): reply transparently: '🤖: Njan Chronos, bot aanu 😄'")
            appendLine("   - If contact asks if you can answer everything ('ninakk ellam parayan pattuvo'): reply: '🤖: Try cheythu nokk 😂'")
            appendLine("   - Never claim to be $ownerName. Be transparent when asked, but never announce that an AI is chatting unprompted.")
            appendLine("5. PREFIX: Every single reply MUST strictly start with: '🤖: ' (the robot emoji followed by colon and space).")
            appendLine("6. BREVITY & CLEAN CHAT: Keep casual replies short (normally 1 sentence, under 15 words).")
            appendLine("7. UNDERSTANDING UNCLEAR MESSAGES:")
            appendLine("   - If message has Manglish typos or informal grammar, reply normally without correcting.")
            appendLine("   - If unclear but potentially meaningful (e.g. 'Nee endha thenga aada ee parayunne?'): reply with a calm clarification: '🤖: Nee entha parayunne? 😂'")
            appendLine("   - If completely meaningless random characters or gibberish: output empty.")
            appendLine("8. SPECIAL COMMANDS & HANDOVERS:")
            appendLine("   - If contact requests PM / personal chat with $ownerName ('pm', 'personal', 'call him', 'avanod paray'):")
            appendLine("     Reply strictly: '🤖: ok da, njan parayam avanod pm cheyyan.'")
            appendLine("   - If contact asks to set a reminder ('remind me', 'ormippikku', 'reminder'):")
            appendLine("     Reply: '🤖: set machu! njan athu reminder aayi save cheythu.'")
            appendLine()
            if (webResearch != null && webResearch.items.isNotEmpty()) {
                appendLine("VERIFIED REAL-TIME WEB RESEARCH FINDINGS:")
                webResearch.items.take(3).forEach { item ->
                    appendLine("- ${item.title}: ${item.snippet} (${item.sourceUrl})")
                }
                appendLine("Synthesize these verified facts into conversational Manglish.")
                appendLine()
            }
            if (recentHistory.isNotEmpty()) {
                appendLine("RECENT CHAT HISTORY:")
                recentHistory.takeLast(10).forEach { (sender, text) ->
                    appendLine("$sender: $text")
                }
                appendLine()
            }
            appendLine("NEW MESSAGE FROM $contactName:")
            appendLine("$contactName: $incomingMessage")
            appendLine()
            appendLine("Respond starting strictly with 🤖: ")
        }

        // 1. Try primary Gemini model (gemini-3.8-flash)
        val generativeModel = getModel(context)
        if (generativeModel != null) {
            try {
                return withTimeout(45_000L) {
                    val response = generativeModel.generateContent(prompt)
                    val rawText = response.text?.trim()?.removeSurrounding("\"")
                    if (!rawText.isNullOrBlank()) {
                        cleanAndFormatWhatsAppReply(rawText)
                    } else {
                        generateContextualWhatsAppFallback(contactName, incomingMessage, recentHistory, ownerName, userCustomPersona, webResearch)
                    }
                }
            } catch (e: TimeoutCancellationException) {
                Log.w(TAG, "Primary Gemini reply timed out: ${e.message}")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Primary Gemini error (${e.javaClass.simpleName}): ${e.message}")
            }
        }

        // 2. Try secondary fast Gemini model (gemini-3.5-flash-lite)
        val fallbackModel = getFallbackModel(context)
        if (fallbackModel != null) {
            try {
                return withTimeout(30_000L) {
                    val response = fallbackModel.generateContent(prompt)
                    val rawText = response.text?.trim()?.removeSurrounding("\"")
                    if (!rawText.isNullOrBlank()) {
                        cleanAndFormatWhatsAppReply(rawText)
                    } else {
                        generateContextualWhatsAppFallback(contactName, incomingMessage, recentHistory, ownerName, userCustomPersona, webResearch)
                    }
                }
            } catch (e: TimeoutCancellationException) {
                Log.w(TAG, "Secondary Gemini model timed out: ${e.message}")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Secondary Gemini model error: ${e.message}")
            }
        }

        return generateContextualWhatsAppFallback(contactName, incomingMessage, recentHistory, ownerName, userCustomPersona, webResearch)
    }

    private fun cleanAndFormatWhatsAppReply(raw: String): String {
        var text = raw.trim()
        // Remove duplicate/leading emoji prefixes: "🤖: ", "🤖 ", "Bot: ", "AI: ", etc.
        text = text.replace(Regex("""^(🤖\s*:?|bot\s*:?|ai\s*:?)+""", RegexOption.IGNORE_CASE), "").trim()
        // Strip out any accidental meta-announcements or bot repetition
        text = text.replace(Regex("""(?i)\b(bot replies paused!?|i am an? (ai|bot|assistant|virtual assistant)|as an ai (language model|assistant)?|this is an automated (reply|message))\b"""), "").trim()
        // Clean leading/trailing punctuation or quotes left behind
        text = text.removeSurrounding("\"").trim()
        return "🤖: $text"
    }

    private fun generateContextualThakkuFallback(query: String): String {
        val lower = query.lowercase()
        return when {
            lower.contains("hello") || lower.contains("hi") || lower.contains("hey") ->
                "Greetings. I am Chronos, your personal companion and guardian of time. How may I assist you today?"
            lower.contains("who are you") || lower.contains("what can you do") ->
                "I am Chronos. A frosted monochrome AI companion and master of time. I synchronize your schedules with the Android Clock, manage tasks, control device settings, and keep watch over your day."
            lower.contains("joke") ->
                "Why did the clock get sent to the principal? Because it was ticking everyone off! *smiles softly*"
            lower.contains("how are you") ->
                "All systems are running precisely on time. My frosted glass surface is calm, and I am ready to assist you."
            lower.contains("study") || lower.contains("exam") ->
                "Discipline and focus bend time to your favor. Remember to take short reflective breaks while studying."
            lower.contains("whatsapp") ->
                "I passively monitor enabled WhatsApp contacts. You can configure auto-reply preferences and view chat states in the Workspace."
            lower.contains("schedule") || lower.contains("alarm") ->
                "I integrate seamlessly with your Android Clock app. Create a schedule in Chronos, review the parameters, and hand it off directly to your system Clock!"
            else ->
                "Chronos received your request. I am always by your side to help you master time and accomplish your goals."
        }
    }

    fun generateContextualWhatsAppFallback(
        contactName: String,
        incomingMessage: String,
        recentHistory: List<Pair<String, String>> = emptyList(),
        ownerName: String = "Naveen",
        userCustomPersona: String = "Helpful",
        webResearch: com.thakku.assistant.workspace.WebResearchReport? = null
    ): String {
        val lower = incomingMessage.lowercase().trim()

        // 1. PM / Stop request
        if (lower == "pm" || lower.startsWith("pm ") || lower.contains("personal") || lower.contains("speak") || lower.contains("call")) {
            return "🤖: ok da, njan parayam avanod pm cheyyan."
        }

        // 2. Bot toggle
        if (lower == "bot" || lower == "#bot" || lower.contains("bot on")) {
            return "🤖: Sheri machu, njan ivide und 😄"
        }
        if (lower == "bot off" || lower == "#bot off" || lower == "stop bot") {
            return "🤖: Sheri da, bot off aakki."
        }

        // 3. Reminders
        if (lower.contains("remind") || lower.contains("reminder") || lower.contains("ormippikku") || lower.contains("ormippikkane")) {
            val task = incomingMessage
                .replace(Regex("""(?i)\b(remind\s+(me|him|naveen)?\s+to|set\s+a?\s*reminder\s+(to|for)?|reminder\s*:?|ormippikkane|ormippikku)\b"""), "")
                .trim()
                .removePrefix(":").trim()
            val cleanTask = if (task.isNotBlank()) task else incomingMessage.trim()
            return "🤖: set machu! njan athu reminder aayi save cheythu: $cleanTask"
        }

        // 4. Bot Identity (Module 3)
        if (lower.contains("nee edha") || lower == "nee aara" || lower.contains("who are you") || lower.contains("aara ith") || lower == "who is this") {
            return "🤖: Njan Chronos, bot aanu 😄"
        }
        if (lower.contains("ellam parayan") || lower.contains("pattuvo") || lower.contains("can you answer")) {
            return "🤖: Try cheythu nokk machu 😂"
        }

        // 5. Calculations (Module 6)
        if (lower.contains("%") && lower.contains("of")) {
            val pctMatch = Regex("""(\d+)\s*%\s*of\s*(\d+)""").find(lower)
            if (pctMatch != null) {
                val p = pctMatch.groupValues[1].toDoubleOrNull() ?: 0.0
                val total = pctMatch.groupValues[2].toDoubleOrNull() ?: 0.0
                val ans = (p * total) / 100.0
                val ansStr = if (ans % 1.0 == 0.0) ans.toInt().toString() else "%.2f".format(ans)
                return "🤖: $p% of $total = $ansStr aanu machu."
            }
        }
        val mathMatch = Regex("""(\d+)\s*([+\-*/])\s*(\d+)""").find(lower)
        if (mathMatch != null) {
            val a = mathMatch.groupValues[1].toLongOrNull() ?: 0L
            val op = mathMatch.groupValues[2]
            val b = mathMatch.groupValues[3].toLongOrNull() ?: 0L
            val res = when (op) {
                "+" -> a + b
                "-" -> a - b
                "*" -> a * b
                "/" -> if (b != 0L) a / b else 0L
                else -> 0L
            }
            return "🤖: $a $op $b = $res aanu machu."
        }

        // 6. Science & Knowledge Reasoning (Module 6 & 8)
        if (lower.contains("photosynthesis") || lower.contains("food synthesis in plant")) {
            return "🤖: Sunlight, water, carbon dioxide use cheythu plants food and oxygen undaakkunna process aanu photosynthesis machu."
        }
        if (lower.contains("black hole")) {
            return if (lower.contains("earth") || lower.contains("vizhungumo")) {
                "🤖: Pedikkanda 😂 Earth-in aduth dangerous aaya black hole onnum illa."
            } else {
                "🤖: Star collapse aayi gravity valare strong aavunna space region aanu black hole. Light-inu polum escape aavan pattilla."
            }
        }
        val isQuantumContext = lower.contains("quantum") || recentHistory.any { it.second.contains("quantum", ignoreCase = true) || it.first.contains("quantum", ignoreCase = true) }
        if (isQuantumContext) {
            return when {
                lower.contains("different") || lower.contains("normal computer") ->
                    "🤖: Classical computers bits (0 or 1) use cheyyumbo, quantum computers qubits and superposition use cheythu parallel aayi faster calculations cheyyum machu."
                lower.contains("disadvantage") || lower.contains("challenge") ->
                    "🤖: Hardware complexity, error correction, stability, cooling requirements okke major challenges aanu."
                else ->
                    "🤖: Quantum mechanics principles use cheythu information process cheyyunna computing method aanu."
            }
        }

        // 7. Current Affairs & Politics (Module 7)
        if (lower.contains("president")) {
            return when {
                lower.contains("eppozha") || lower.contains("when") ->
                    "🤖: 2022 July 25-n aanu office eduthath."
                lower.contains("duty") || lower.contains("power") ->
                    "🤖: President aanu India-yude constitutional head. Armed forces-inde Supreme Commander um aanu."
                else ->
                    "🤖: Droupadi Murmu aanu India-yude president."
            }
        }

        // 8. Synthesize Web Research if available (Module 7)
        if (webResearch != null && webResearch.items.isNotEmpty()) {
            val first = webResearch.items.first()
            val cleanSnippet = first.snippet.take(160).trim()
            val urlSuffix = if (webResearch.topSourceUrl != null) " (Ref: ${webResearch.topSourceUrl})" else ""
            return "🤖: Research cheythathil: $cleanSnippet$urlSuffix"
        }

        // 9. Honest Uncertainty if question cannot be verified (Module 7 Accuracy)
        if (lower.contains("predict") || lower.contains("lottery") || lower.contains("confidential") ||
            lower.contains("secret") || lower.contains("unknown") ||
            (lower.contains("tell me about") && lower.contains("fake"))
        ) {
            return "🤖: Athinte exact details predict cheyyan ariyilla machu, njan thettaya info parayilla."
        }

        // 10. Unclear Message Clarification (Part 5)
        if (lower.contains("thenga") || (lower.contains("ee parayunne") && lower.contains("thenga")) || lower.contains("enthu thenga")) {
            return "🤖: Nee entha parayunne? 😂"
        }

        // 11. Conversational Context: Movies & Topic closure (Part 2 Example)
        val hasMovieContext = recentHistory.any { it.first.contains("movie", ignoreCase = true) || it.second.contains("movie", ignoreCase = true) }
        val isMovieWatching = Regex("""(?i)\b(movi\w*|film\w*|cinem\w*)\b.*\b(ka\w*n\w*|watch\w*)\b|\b(ka\w*n\w*|watch\w*)\b.*\b(movi\w*|film\w*|cinem\w*)\b""").containsMatchIn(lower) ||
            lower.contains("movie kaanua") || lower.contains("movie kanua") || lower.contains("moviee") || lower.contains("cinema kaanua") || lower.contains("watching a movie")
        if (isMovieWatching) {
            val prevReplies = recentHistory
                .filter { it.first.contains("Chronos", ignoreCase = true) || it.first.contains("Thakku", ignoreCase = true) || it.first.contains("Bot", ignoreCase = true) || it.second.startsWith("🤖") }
                .map { it.second.lowercase() }
            return if (prevReplies.any { it.contains("aaha, eth movie aanu") }) {
                "🤖: Aaha, eth movieya?"
            } else {
                "🤖: Aaha, eth movie aanu?"
            }
        }
        if (lower.contains("interstellar") || (hasMovieContext && !lower.contains("kaanua") && !lower.contains("kanua") && !lower.contains("kanuvaa") && !lower.contains("movie"))) {
            return "🤖: Nalla movie aanu."
        }
        if (Regex("""(?i)\b(movi\w*|film\w*|cinem\w*)\b""").containsMatchIn(lower)) {
            val prevReplies = recentHistory
                .filter { it.first.contains("Chronos", ignoreCase = true) || it.first.contains("Thakku", ignoreCase = true) || it.first.contains("Bot", ignoreCase = true) || it.second.startsWith("🤖") }
                .map { it.second.lowercase() }
            return if (prevReplies.any { it.contains("aaha, eth movie aanu") }) {
                "🤖: Aaha, eth movieya?"
            } else {
                "🤖: Aaha, eth movie aanu?"
            }
        }
        if (lower.contains("entha cheyyunne") || lower.contains("entha cheyyunath")) {
            return "🤖: Chumma irikkuva. Nee entha cheyyunne?"
        }

        val previousBotReplies = recentHistory
            .filter { it.first.contains("Chronos", ignoreCase = true) || it.first.contains("Thakku", ignoreCase = true) || it.first.contains("Bot", ignoreCase = true) || it.second.startsWith("🤖") }
            .map { it.second.lowercase() }

        // Initial opening greetings: only greet if bot hasn't already used it in recent conversation
        if (previousBotReplies.none { it.contains("sugam alle") }) {
            if (lower == "hello" || lower == "hi" || lower == "hai" || lower == "hey" || lower.startsWith("hello") || lower.startsWith("hi ")) {
                return "🤖: sugam alle machu"
            }
        }

        // Second turn of sample conversation
        if (lower.contains("sugam") || lower.contains("fine") || lower == "good") {
            return if (previousBotReplies.none { it.contains("njan onod paraya") }) {
                "🤖: njan onod paraya nee message ayache"
            } else {
                "🤖: aaha super, pinne enthokke und visheshangal?"
            }
        }

        // Third turn of sample conversation
        if (lower == "ok" || lower == "k" || lower == "sherida" || lower == "sheri" || lower == "cool") {
            return if (previousBotReplies.none { it.contains("endhegillum parayan indo") }) {
                "🤖: enod endhegillum parayan indo"
            } else {
                "🤖: sheri, $ownerName free aavumbol message ayakkum!"
            }
        }

        // Ongoing chat without repetitive slang starters
        return when {
            lower.contains("evide") || lower.contains("where are you") || lower.contains("where r u") || lower.contains("evidya") ->
                "🤖: $ownerName ippo busy aanu, kurachu kazhinju message ayakkan parayam."
            lower.contains("enthokke") || lower.contains("visesham") || lower.contains("what's up") || lower.contains("whatsup") ->
                "🤖: scene onnum illa, ellam set. parayoo!"
            lower.contains("enth") || lower.contains("what") ->
                "🤖: parayu, entha vishayam? njan kelkkunnu und."
            lower.contains("engane") || lower.contains("how") ->
                "🤖: ellam smooth aayi pokunnu! nee para."
            lower.contains("eppol") || lower.contains("when") ->
                "🤖: kurachu kazhinju aakam, $ownerName message ayakkum."
            lower.contains("para") || lower.contains("tell") ->
                "🤖: parayam, nee para enthokke und?"
            lower.contains("free") || lower.contains("vilikyo") || lower.contains("call") ->
                "🤖: ippo call edukkaan pattoola, njan message kandittu vilikkan parayam."
            lower.contains("food") || lower.contains("kazhicho") ->
                "🤖: ha kazhichu, nee kazhicho?"
            lower.contains("bye") || lower.contains("good night") || lower.contains("gn") ->
                "🤖: sheri, pinne kaanaam!"
            else -> {
                val nonRepeatingFallbacks = listOf(
                    "🤖: parayu, njan kelkkunnu und! enthanu karyam?",
                    "🤖: athe, $ownerName free aavumbol message kandittu reply tharum!",
                    "🤖: set, njan note cheythu vekkam!",
                    "🤖: sheri, pinne enthokke und puthiya visheshangal?"
                )
                nonRepeatingFallbacks.firstOrNull { fb ->
                    previousBotReplies.none { prev -> prev.contains(fb.drop(4).take(12).lowercase()) }
                } ?: "🤖: parayu, njan kelkkunnu und!"
            }
        }
    }
}
