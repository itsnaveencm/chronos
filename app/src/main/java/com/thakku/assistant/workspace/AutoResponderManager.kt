package com.thakku.assistant.workspace

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

private const val TAG = "AutoResponderManager"
private const val PREFS_NAME = "thakku_auto_responder_prefs"
private const val KEY_WHATSAPP_MESSAGES = "saved_whatsapp_messages"

data class AutoReplyRule(
    val id: String,
    val targetApp: String, // "WhatsApp", "Gmail", "SMS"
    val contactFilter: String,
    val triggerKeyword: String,
    val replyText: String,
    val isEnabled: Boolean = true,
    val timesTriggered: Int = 0,
    val lastTriggered: String = "Not triggered yet"
)

data class WhatsAppChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val sender: String,
    val text: String,
    val timestamp: String,
    val isIncoming: Boolean,
    val isBotReply: Boolean = false,
    val isHandoverNotice: Boolean = false
)

data class WhatsAppMessageItem(
    val id: String,
    val contactName: String,
    val contactPhone: String,
    val text: String,
    val timestamp: String,
    val isIncoming: Boolean,
    val autoReplied: Boolean = false,
    val autoReplyText: String? = null,
    val conversation: List<WhatsAppChatMessage> = emptyList()
)

data class SmsMessageItem(
    val id: String,
    val senderName: String,
    val senderPhone: String,
    val snippet: String,
    val timestamp: String,
    val conversation: List<Pair<Boolean, String>> // (isIncoming, messageText)
)

class AutoResponderManager(private val context: Context? = null) {
    private val prefs = context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    companion object {
        @Volatile
        private var instance: AutoResponderManager? = null

        @Volatile
        var lastOwnerActivityTime: Long = 0L

        fun recordOwnerActivity() {
            lastOwnerActivityTime = System.currentTimeMillis()
        }

        fun isOwnerActiveRecently(windowMs: Long = 2 * 60 * 1000L): Boolean {
            return (System.currentTimeMillis() - lastOwnerActivityTime) < windowMs
        }

        fun getInstance(context: Context): AutoResponderManager {
            return instance ?: synchronized(this) {
                instance ?: AutoResponderManager(context.applicationContext).also { instance = it }
            }
        }
    }

    // Active assistant signals when a message is received or handled
    private val _isAssistantActive = MutableStateFlow(false)
    val isAssistantActive: StateFlow<Boolean> = _isAssistantActive.asStateFlow()

    private val _latestAlertMessage = MutableStateFlow<String?>(null)
    val latestAlertMessage: StateFlow<String?> = _latestAlertMessage.asStateFlow()

    private val _lastIncomingTimestamp = MutableStateFlow(0L)
    val lastIncomingTimestamp: StateFlow<Long> = _lastIncomingTimestamp.asStateFlow()

    // Active Auto-Reply Rules
    private val _rules = MutableStateFlow(
        listOf(
            AutoReplyRule(
                id = "rule-1",
                targetApp = "WhatsApp",
                contactFilter = "Mom",
                triggerKeyword = "where are you",
                replyText = "In library studying with Thakku, will call you soon! ❤️",
                isEnabled = true,
                timesTriggered = 3,
                lastTriggered = "10:30 AM"
            ),
            AutoReplyRule(
                id = "rule-2",
                targetApp = "WhatsApp",
                contactFilter = "Study Group",
                triggerKeyword = "notes",
                replyText = "Physics Milestone 1 notes uploaded on Google Drive: bit.ly/thakku-notes",
                isEnabled = true,
                timesTriggered = 5,
                lastTriggered = "Yesterday"
            ),
            AutoReplyRule(
                id = "rule-3",
                targetApp = "Gmail",
                contactFilter = "Professor Sharma",
                triggerKeyword = "submission",
                replyText = "Dear Prof. Sharma, Received. My finalized physics project proposal will be submitted by 5:00 PM today.",
                isEnabled = true,
                timesTriggered = 1,
                lastTriggered = "Nov 02"
            ),
            AutoReplyRule(
                id = "rule-4",
                targetApp = "SMS",
                contactFilter = "Lab Assistant",
                triggerKeyword = "timing",
                replyText = "Confirmed for 2:30 PM slot at Floor 3 lab.",
                isEnabled = true,
                timesTriggered = 2,
                lastTriggered = "Oct 30"
            )
        )
    )
    val rules: StateFlow<List<AutoReplyRule>> = _rules.asStateFlow()

    private val defaultInitialMessages = listOf(
        WhatsAppMessageItem(
            id = "wa-1",
            contactName = "Mom",
            contactPhone = "+91 98765 43210",
            text = "Where are you? Coming home for dinner?",
            timestamp = "10:30 AM",
            isIncoming = true,
            autoReplied = true,
            autoReplyText = "🤖: Studying in the library right now, will be home around 8 PM! ❤️",
            conversation = listOf(
                WhatsAppChatMessage(
                    sender = "Mom",
                    text = "Good morning beta! How is the revision going?",
                    timestamp = "09:00 AM",
                    isIncoming = true
                ),
                WhatsAppChatMessage(
                    sender = "Thakku",
                    text = "🤖: Good morning! Naveen is revising Chapter 4 formulas right now.",
                    timestamp = "09:01 AM",
                    isIncoming = false,
                    isBotReply = true
                ),
                WhatsAppChatMessage(
                    sender = "Mom",
                    text = "Where are you? Coming home for dinner?",
                    timestamp = "10:30 AM",
                    isIncoming = true
                ),
                WhatsAppChatMessage(
                    sender = "Thakku",
                    text = "🤖: Studying in the library right now, will be home around 8 PM! ❤️",
                    timestamp = "10:30 AM",
                    isIncoming = false,
                    isBotReply = true
                )
            )
        ),
        WhatsAppMessageItem(
            id = "wa-2",
            contactName = "Aarav (Project Lead)",
            contactPhone = "+91 98888 77777",
            text = "Can I talk to you personally about the release?",
            timestamp = "09:45 AM",
            isIncoming = true,
            autoReplied = true,
            autoReplyText = "🤖: I've notified Naveen to message you directly.",
            conversation = listOf(
                WhatsAppChatMessage(
                    sender = "Aarav (Project Lead)",
                    text = "Hey, what is the exact command to run the unit tests?",
                    timestamp = "09:40 AM",
                    isIncoming = true
                ),
                WhatsAppChatMessage(
                    sender = "Thakku",
                    text = "🤖: You can run 'gradle :app:testDebugUnitTest' to execute the test suite!",
                    timestamp = "09:41 AM",
                    isIncoming = false,
                    isBotReply = true
                ),
                WhatsAppChatMessage(
                    sender = "Aarav (Project Lead)",
                    text = "Can I talk to him personally about the release?",
                    timestamp = "09:45 AM",
                    isIncoming = true
                ),
                WhatsAppChatMessage(
                    sender = "Thakku",
                    text = "🤖: I've notified Naveen to message you directly.",
                    timestamp = "09:45 AM",
                    isIncoming = false,
                    isBotReply = true,
                    isHandoverNotice = true
                )
            )
        ),
        WhatsAppMessageItem(
            id = "wa-3",
            contactName = "Priya (Bestie)",
            contactPhone = "+91 97777 66666",
            text = "What is the concept of quantum superposition?",
            timestamp = "Yesterday",
            isIncoming = true,
            autoReplied = true,
            autoReplyText = "🤖: Quantum superposition means a physical system exists in multiple states simultaneously until it is measured!",
            conversation = listOf(
                WhatsAppChatMessage(
                    sender = "Priya (Bestie)",
                    text = "What is the concept of quantum superposition?",
                    timestamp = "Yesterday",
                    isIncoming = true
                ),
                WhatsAppChatMessage(
                    sender = "Thakku",
                    text = "🤖: Quantum superposition means a physical system exists in multiple states simultaneously until it is measured!",
                    timestamp = "Yesterday",
                    isIncoming = false,
                    isBotReply = true
                )
            )
        )
    )

    // WhatsApp Message Threads with full multi-turn conversation history
    private val _whatsAppMessages = MutableStateFlow<List<WhatsAppMessageItem>>(loadPersistedOrDefaultMessages())
    val whatsAppMessages: StateFlow<List<WhatsAppMessageItem>> = _whatsAppMessages.asStateFlow()

    // SMS Message Threads
    private val _smsMessages = MutableStateFlow(
        listOf(
            SmsMessageItem(
                id = "sms-1",
                senderName = "Lab Assistant",
                senderPhone = "+91 90000 11111",
                snippet = "Please confirm timing for Physics Lab slot tomorrow...",
                timestamp = "11:20 AM",
                conversation = listOf(
                    true to "Please confirm timing for Physics Lab slot tomorrow.",
                    false to "Confirmed for 2:30 PM slot at Floor 3 lab.",
                    true to "Great, workstation #4 is reserved for you."
                )
            ),
            SmsMessageItem(
                id = "sms-2",
                senderName = "Bank Alerts",
                senderPhone = "VK-HDFCBK",
                snippet = "Txn of INR 120.00 at Green Sprout Cafe on card ending 4082...",
                timestamp = "Yesterday",
                conversation = listOf(
                    true to "Txn of INR 120.00 at Green Sprout Cafe on card ending 4082. Avail Bal: INR 8,420.00"
                )
            )
        )
    )
    val smsMessages: StateFlow<List<SmsMessageItem>> = _smsMessages.asStateFlow()

    private fun loadPersistedOrDefaultMessages(): List<WhatsAppMessageItem> {
        val savedJson = prefs?.getString(KEY_WHATSAPP_MESSAGES, null)
        if (savedJson.isNullOrBlank()) {
            return defaultInitialMessages
        }
        return try {
            val array = JSONArray(savedJson)
            val result = mutableListOf<WhatsAppMessageItem>()
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val convoArray = obj.optJSONArray("conversation")
                val convoList = mutableListOf<WhatsAppChatMessage>()
                if (convoArray != null) {
                    for (j in 0 until convoArray.length()) {
                        val chatObj = convoArray.getJSONObject(j)
                        convoList.add(
                            WhatsAppChatMessage(
                                id = chatObj.optString("id", UUID.randomUUID().toString()),
                                sender = chatObj.optString("sender", ""),
                                text = chatObj.optString("text", ""),
                                timestamp = chatObj.optString("timestamp", ""),
                                isIncoming = chatObj.optBoolean("isIncoming", true),
                                isBotReply = chatObj.optBoolean("isBotReply", false),
                                isHandoverNotice = chatObj.optBoolean("isHandoverNotice", false)
                            )
                        )
                    }
                }
                result.add(
                    WhatsAppMessageItem(
                        id = obj.optString("id", UUID.randomUUID().toString()),
                        contactName = obj.optString("contactName", ""),
                        contactPhone = obj.optString("contactPhone", ""),
                        text = obj.optString("text", ""),
                        timestamp = obj.optString("timestamp", ""),
                        isIncoming = obj.optBoolean("isIncoming", true),
                        autoReplied = obj.optBoolean("autoReplied", false),
                        autoReplyText = obj.optString("autoReplyText").takeIf { it.isNotBlank() },
                        conversation = convoList
                    )
                )
            }
            if (result.isEmpty()) defaultInitialMessages else result
        } catch (e: Exception) {
            Log.w(TAG, "Failed to parse saved messages, falling back to defaults", e)
            defaultInitialMessages
        }
    }

    private fun persistMessages() {
        val p = prefs ?: return
        try {
            val array = JSONArray()
            for (item in _whatsAppMessages.value) {
                val obj = JSONObject()
                obj.put("id", item.id)
                obj.put("contactName", item.contactName)
                obj.put("contactPhone", item.contactPhone)
                obj.put("text", item.text)
                obj.put("timestamp", item.timestamp)
                obj.put("isIncoming", item.isIncoming)
                obj.put("autoReplied", item.autoReplied)
                obj.put("autoReplyText", item.autoReplyText ?: "")
                val convoArray = JSONArray()
                for (chat in item.conversation) {
                    val chatObj = JSONObject()
                    chatObj.put("id", chat.id)
                    chatObj.put("sender", chat.sender)
                    chatObj.put("text", chat.text)
                    chatObj.put("timestamp", chat.timestamp)
                    chatObj.put("isIncoming", chat.isIncoming)
                    chatObj.put("isBotReply", chat.isBotReply)
                    chatObj.put("isHandoverNotice", chat.isHandoverNotice)
                    convoArray.put(chatObj)
                }
                obj.put("conversation", convoArray)
                array.put(obj)
            }
            p.edit().putString(KEY_WHATSAPP_MESSAGES, array.toString()).apply()
        } catch (e: Exception) {
            Log.e(TAG, "Error persisting WhatsApp messages", e)
        }
    }

    fun toggleRule(ruleId: String) {
        _rules.value = _rules.value.map {
            if (it.id == ruleId) it.copy(isEnabled = !it.isEnabled) else it
        }
    }

    fun addRule(targetApp: String, contact: String, keyword: String, reply: String) {
        val newRule = AutoReplyRule(
            id = "rule-" + UUID.randomUUID().toString().take(6),
            targetApp = targetApp,
            contactFilter = contact,
            triggerKeyword = keyword,
            replyText = reply
        )
        _rules.value = listOf(newRule) + _rules.value
    }

    fun deleteRule(ruleId: String) {
        _rules.value = _rules.value.filterNot { it.id == ruleId }
    }

    fun getRecentConversation(contactName: String, limit: Int = 8): List<Pair<String, String>> {
        val thread = _whatsAppMessages.value.firstOrNull { it.contactName.equals(contactName, ignoreCase = true) }
        return thread?.conversation?.takeLast(limit)?.map { chat ->
            val senderLabel = when {
                chat.isIncoming -> contactName
                chat.isBotReply -> "Thakku (Bot)"
                else -> "Owner"
            }
            senderLabel to chat.text
        } ?: emptyList()
    }

    fun sendWhatsAppReply(contactName: String, replyText: String) {
        recordOwnerActivity()
        val nowTime = java.text.SimpleDateFormat("hh:mm a", java.util.Locale.getDefault()).format(java.util.Date())
        val outgoingChat = WhatsAppChatMessage(
            sender = "You",
            text = replyText,
            timestamp = nowTime,
            isIncoming = false,
            isBotReply = false
        )

        val currentList = _whatsAppMessages.value
        val existingIndex = currentList.indexOfFirst { it.contactName.equals(contactName, ignoreCase = true) }

        if (existingIndex >= 0) {
            val existing = currentList[existingIndex]
            val updated = existing.copy(
                text = "You: $replyText",
                timestamp = nowTime,
                isIncoming = false,
                conversation = existing.conversation + outgoingChat
            )
            val mutable = currentList.toMutableList()
            mutable.removeAt(existingIndex)
            mutable.add(0, updated)
            _whatsAppMessages.value = mutable
        } else {
            val newItem = WhatsAppMessageItem(
                id = "wa-" + UUID.randomUUID().toString().take(6),
                contactName = contactName,
                contactPhone = "+91 98765 00000",
                text = "You: $replyText",
                timestamp = nowTime,
                isIncoming = false,
                autoReplied = false,
                conversation = listOf(outgoingChat)
            )
            _whatsAppMessages.value = listOf(newItem) + currentList
        }
        persistMessages()
    }

    fun sendSmsReply(smsId: String, replyText: String) {
        _smsMessages.value = _smsMessages.value.map { sms ->
            if (sms.id == smsId) {
                val updatedConvo = sms.conversation + (false to replyText)
                sms.copy(conversation = updatedConvo, snippet = "You: $replyText", timestamp = "Just now")
            } else sms
        }
    }

    fun logIncomingMessage(
        sender: String,
        messageText: String,
        autoReplied: Boolean,
        autoReplyText: String?
    ) {
        val nowTime = java.text.SimpleDateFormat("hh:mm a", java.util.Locale.getDefault()).format(java.util.Date())
        val incomingChat = WhatsAppChatMessage(
            sender = sender,
            text = messageText,
            timestamp = nowTime,
            isIncoming = true
        )
        val botChat = if (autoReplied && !autoReplyText.isNullOrBlank()) {
            val isHandover = autoReplyText.contains("personal assistant", ignoreCase = true)
            WhatsAppChatMessage(
                sender = "Thakku",
                text = autoReplyText,
                timestamp = nowTime,
                isIncoming = false,
                isBotReply = true,
                isHandoverNotice = isHandover
            )
        } else null

        val currentList = _whatsAppMessages.value
        val existingIndex = currentList.indexOfFirst { it.contactName.equals(sender, ignoreCase = true) }

        if (existingIndex >= 0) {
            val existing = currentList[existingIndex]
            val updatedConvo = existing.conversation + listOfNotNull(incomingChat, botChat)
            val updated = existing.copy(
                text = if (autoReplyText != null) "Thakku: $autoReplyText" else "$sender: $messageText",
                timestamp = nowTime,
                isIncoming = true,
                autoReplied = autoReplied,
                autoReplyText = autoReplyText,
                conversation = updatedConvo
            )
            val mutable = currentList.toMutableList()
            mutable.removeAt(existingIndex)
            mutable.add(0, updated)
            _whatsAppMessages.value = mutable
        } else {
            val newItem = WhatsAppMessageItem(
                id = "wa-" + UUID.randomUUID().toString().take(6),
                contactName = sender,
                contactPhone = "+91 98765 43210",
                text = if (autoReplyText != null) "Thakku: $autoReplyText" else messageText,
                timestamp = nowTime,
                isIncoming = true,
                autoReplied = autoReplied,
                autoReplyText = autoReplyText,
                conversation = listOfNotNull(incomingChat, botChat)
            )
            _whatsAppMessages.value = listOf(newItem) + currentList
        }

        // Trigger active assistant status
        _isAssistantActive.value = true
        _latestAlertMessage.value = if (autoReplied) "Thakku Replied to $sender" else "New message from $sender"
        _lastIncomingTimestamp.value = System.currentTimeMillis()

        persistMessages()
    }

    private val antiRepetitionEngine = AntiRepetitionEngine()
    private val reminderManager by lazy { ReminderManager(context ?: com.thakku.assistant.ThakkuApp.instance) }

    val antiRepetition: AntiRepetitionEngine get() = antiRepetitionEngine
    val reminders: ReminderManager get() = reminderManager

    // Monitoring metrics for dashboard
    private val _suppressedAcksCount = MutableStateFlow(0)
    val suppressedAcksCount: StateFlow<Int> = _suppressedAcksCount.asStateFlow()

    private val _searchCount = MutableStateFlow(0)
    val searchCount: StateFlow<Int> = _searchCount.asStateFlow()

    suspend fun handleChatMessageFromUI(
        contactName: String,
        text: String,
        isFromContact: Boolean,
        contactsManager: ContactsManager
    ): String? {
        val nowTime = java.text.SimpleDateFormat("hh:mm a", java.util.Locale.getDefault()).format(java.util.Date())
        val availabilityManager = OwnerAvailabilityManager.getInstance(context ?: com.thakku.assistant.ThakkuApp.instance)

        if (!isFromContact) {
            // Sent by owner directly: record manual takeover for this conversation!
            availabilityManager.recordManualTakeover(contactName)
            sendWhatsAppReply(contactName, text)
            return null
        }

        // Sent as contact speaking to Thakku / Owner
        val incomingChat = WhatsAppChatMessage(
            sender = contactName,
            text = text,
            timestamp = nowTime,
            isIncoming = true
        )
        appendMessageToContact(contactName, incomingChat)
        antiRepetitionEngine.recordMessage(contactName, contactName, text)

        val intent = IntentClassifier.classify(text, getRecentConversation(contactName, 6))

        // 1. Standalone Command: 'bot' (Resume / Enable)
        if (contactsManager.checkIfMessageResumesAiBot(text)) {
            contactsManager.enableContactAutoReply(contactName)
            contactsManager.setPersonalChatMode(contactName, false)
            availabilityManager.resumeConversationByOwner(contactName)
            val resumeMsg = contactsManager.getBotResumedMessage()
            val botChat = WhatsAppChatMessage(
                sender = "Thakku",
                text = resumeMsg,
                timestamp = nowTime,
                isIncoming = false,
                isBotReply = true
            )
            appendMessageToContact(contactName, botChat)
            antiRepetitionEngine.recordMessage(contactName, "Thakku", resumeMsg)
            return resumeMsg
        }

        // 2. Standalone Command: 'bot off' (Disable)
        if (contactsManager.checkIfMessageDisablesAiBot(text)) {
            contactsManager.disableContactAutoReply(contactName)
            val offMsg = contactsManager.getBotDisabledMessage()
            val botChat = WhatsAppChatMessage(
                sender = "Thakku",
                text = offMsg,
                timestamp = nowTime,
                isIncoming = false,
                isBotReply = true
            )
            appendMessageToContact(contactName, botChat)
            antiRepetitionEngine.recordMessage(contactName, "Thakku", offMsg)
            return offMsg
        }

        // 3. Standalone Command: 'pm' (Immediate silent pause)
        if (contactsManager.checkIfStandalonePm(text)) {
            contactsManager.setPersonalChatMode(contactName, true, text)
            // Immediately stop conversation WITHOUT sending another message
            return null
        }

        // 4. Check if contact is toggled/authorized
        val isToggled = contactsManager.isContactAutoReplyEnabled(contactName)
        if (!isToggled) {
            return null // Muted - only chat with toggled people
        }

        // 5. Check Personal Chat Mode: If active, bot stops completely!
        val isPersonalChat = contactsManager.isPersonalChatActive(contactName)
        if (isPersonalChat) {
            return null // Silent
        }

        // 6. Check Owner Availability & Manual Takeover
        if (availabilityManager.isOwnerAvailable(contactName)) {
            Log.d(TAG, "Owner is available/active. Thakku stays silent so owner can reply directly.")
            return null
        }

        // 7. General PM / personal chat request inside sentences
        val isPersonalRequest = contactsManager.checkIfMessageRequestsPersonalChat(text)
        if (isPersonalRequest) {
            contactsManager.setPersonalChatMode(contactName, true, text)
            val handoverMsg = contactsManager.getPersonalChatHandoverMessage()
            val botChat = WhatsAppChatMessage(
                sender = "Thakku",
                text = handoverMsg,
                timestamp = nowTime,
                isIncoming = false,
                isBotReply = true,
                isHandoverNotice = true
            )
            appendMessageToContact(contactName, botChat)
            antiRepetitionEngine.recordMessage(contactName, "Thakku", handoverMsg)
            return handoverMsg
        }

        // 8. Explicit Backend Response Decision Safeguard (Part 6)
        val gateway = ResponseValidationGateway(contactsManager, availabilityManager, antiRepetitionEngine)
        val decision = gateway.decideResponseOutcome(contactName, text, intent, getRecentConversation(contactName, 6))

        if (decision == ResponseDecision.SILENCE) {
            _suppressedAcksCount.value += 1
            Log.i(TAG, "Backend safeguard: Response decision is SILENCE for '$contactName' ('$text'). No automated reply sent.")
            return null
        }

        if (decision == ResponseDecision.CLARIFY) {
            val clarifyReply = "🤖: Nee entha parayunne? 😂"
            val botChat = WhatsAppChatMessage(
                sender = "Thakku",
                text = clarifyReply,
                timestamp = nowTime,
                isIncoming = false,
                isBotReply = true
            )
            appendMessageToContact(contactName, botChat)
            antiRepetitionEngine.recordMessage(contactName, "Thakku", clarifyReply)
            return clarifyReply
        }

        // 9. Reminder Management (List or Cancel)
        if (intent == MessageIntent.REMINDER_MANAGEMENT) {
            val lower = text.lowercase().trim()
            val replyText = if (lower.contains("cancel") || lower.contains("delete")) {
                reminderManager.cancelLatestReminder(contactName)
            } else {
                reminderManager.listReminders(contactName)
            }
            val botChat = WhatsAppChatMessage(
                sender = "Thakku",
                text = replyText,
                timestamp = nowTime,
                isIncoming = false,
                isBotReply = true
            )
            appendMessageToContact(contactName, botChat)
            antiRepetitionEngine.recordMessage(contactName, "Thakku", replyText)
            return replyText
        }

        // 10. Reminder Request
        if (intent == MessageIntent.REMINDER_REQUEST) {
            val parseResult = reminderManager.parseAndCreateReminder(contactName, text)
            val replyText = parseResult.confirmationMessage
            val botChat = WhatsAppChatMessage(
                sender = "Thakku",
                text = replyText,
                timestamp = nowTime,
                isIncoming = false,
                isBotReply = true
            )
            appendMessageToContact(contactName, botChat)
            antiRepetitionEngine.recordMessage(contactName, "Thakku", replyText)
            return replyText
        }

        // 11. Web Research Integration
        var webResearchReport: WebResearchReport? = null
        if (intent == MessageIntent.WEB_RESEARCH) {
            _searchCount.value += 1
            webResearchReport = WebSearchService.performResearch(text)
        }

        // 12. Contextual AI Reply via Gemini / Engine
        val ownerName = contactsManager.getOwnerName()
        val tone = contactsManager.getContactCustomContext(contactName)
        val recentHistory = getRecentConversation(contactName, limit = 10)

        // Re-check owner availability right before generating/sending
        if (availabilityManager.isOwnerAvailable(contactName)) {
            Log.d(TAG, "Owner became available right before reply generation. Aborting.")
            return null
        }

        val geminiReply = com.thakku.assistant.agent.GeminiAssistantService.generateWhatsAppReply(
            contactName = contactName,
            incomingMessage = text,
            recentHistory = recentHistory,
            ownerName = ownerName,
            userCustomPersona = tone,
            webResearch = webResearchReport,
            intent = intent,
            context = context
        )

        val validationGateway = ResponseValidationGateway(contactsManager, availabilityManager, antiRepetitionEngine)
        val validation = validationGateway.validateOutboundResponse(contactName, text, geminiReply, intent)
        if (!validation.isValid) {
            Log.w(TAG, "Outbound reply suppressed by validation gateway: ${validation.reason}")
            return null
        }

        val botChat = WhatsAppChatMessage(
            sender = "Thakku",
            text = geminiReply,
            timestamp = nowTime,
            isIncoming = false,
            isBotReply = true
        )
        appendMessageToContact(contactName, botChat)
        antiRepetitionEngine.recordMessage(contactName, "Thakku", geminiReply)
        return geminiReply
    }

    private fun appendMessageToContact(contactName: String, message: WhatsAppChatMessage) {
        val currentList = _whatsAppMessages.value
        val existingIndex = currentList.indexOfFirst { it.contactName.equals(contactName, ignoreCase = true) }

        if (existingIndex >= 0) {
            val existing = currentList[existingIndex]
            val updated = existing.copy(
                text = "${message.sender}: ${message.text}",
                timestamp = message.timestamp,
                isIncoming = message.isIncoming,
                conversation = existing.conversation + message
            )
            val mutable = currentList.toMutableList()
            mutable[existingIndex] = updated
            _whatsAppMessages.value = mutable
        } else {
            val newItem = WhatsAppMessageItem(
                id = "wa-" + UUID.randomUUID().toString().take(6),
                contactName = contactName,
                contactPhone = "+91 98765 00000",
                text = "${message.sender}: ${message.text}",
                timestamp = message.timestamp,
                isIncoming = message.isIncoming,
                conversation = listOf(message)
            )
            _whatsAppMessages.value = listOf(newItem) + currentList
        }

        // Trigger active assistant status
        _isAssistantActive.value = true
        _latestAlertMessage.value = "New activity from $contactName"
        _lastIncomingTimestamp.value = System.currentTimeMillis()

        persistMessages()
    }
}
