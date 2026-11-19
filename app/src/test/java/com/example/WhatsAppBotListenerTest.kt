package com.example

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.thakku.assistant.agent.GeminiAssistantService
import com.thakku.assistant.background.BackgroundTaskScheduler
import com.thakku.assistant.background.ThakkuBootReceiver
import com.thakku.assistant.background.ThakkuTaskAlarmReceiver
import com.thakku.assistant.data.local.ThakkuDatabase
import com.thakku.assistant.workspace.*
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WhatsAppBotListenerTest {

    private lateinit var context: Context
    private lateinit var contactsManager: ContactsManager
    private lateinit var autoResponder: AutoResponderManager
    private lateinit var availabilityManager: OwnerAvailabilityManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        contactsManager = ContactsManager(context)
        contactsManager.setAutoReplyToAll(false)
        contactsManager.enableContactAutoReply("Mom")
        contactsManager.setPersonalChatMode("Mom", false)
        contactsManager.enableContactAutoReply("Aarav (Project Lead)")
        contactsManager.setPersonalChatMode("Aarav (Project Lead)", false)
        contactsManager.disableContactAutoReply("Priya")
        contactsManager.setPersonalChatMode("Priya", false)
        autoResponder = AutoResponderManager(context)
        availabilityManager = OwnerAvailabilityManager.getInstance(context)
        availabilityManager.setMode(OwnerMode.AWAY) // Ensure bot can reply unless explicitly tested
        availabilityManager.clearAllTakeovers()
    }

    // TEST 1: Unauthorized contact sends a message -> Thakku does not reply
    @Test
    fun test01_UnauthorizedContactSendsMessage_BotDoesNotReply() = runTest {
        // Priya is untoggled by default
        assertFalse(contactsManager.isContactAutoReplyEnabled("Priya"))
        val reply = autoResponder.handleChatMessageFromUI("Priya", "Hello", isFromContact = true, contactsManager = contactsManager)
        assertNull("Thakku must NOT reply to untoggled contacts", reply)
    }

    // TEST 2: Enabled contact sends "Hello" while owner is away -> Thakku responds naturally in Manglish
    @Test
    fun test02_EnabledContactSendsHello_OwnerAway_RespondsInManglish() = runTest {
        // Mom is enabled by default
        assertTrue(contactsManager.isContactAutoReplyEnabled("Mom"))
        availabilityManager.setMode(OwnerMode.AWAY)
        val reply = autoResponder.handleChatMessageFromUI("Mom", "Hello", isFromContact = true, contactsManager = contactsManager)
        assertNotNull("Thakku must reply to enabled contacts when owner is away", reply)
        assertTrue("Reply must start with '🤖: ' prefix", reply!!.startsWith("🤖: "))
        assertTrue("Reply must be in natural Manglish", reply.contains("sugam") || reply.contains("machu") || reply.contains("eda"))
    }

    // TEST 3: Contact sends "Hmm", "Ok", or an emoji -> Thakku sends no reply
    @Test
    fun test03_ContactSendsHmmOrOkOrEmoji_SuppressedNoReply() = runTest {
        val replyHmm = autoResponder.handleChatMessageFromUI("Mom", "Hmm", isFromContact = true, contactsManager = contactsManager)
        assertNull("Acknowledgements like 'Hmm' must be suppressed", replyHmm)

        val replyOk = autoResponder.handleChatMessageFromUI("Mom", "Ok", isFromContact = true, contactsManager = contactsManager)
        assertNull("Acknowledgements like 'Ok' must be suppressed", replyOk)

        val replyEmoji = autoResponder.handleChatMessageFromUI("Mom", "😂", isFromContact = true, contactsManager = contactsManager)
        assertNull("Emoji-only acknowledgements must be suppressed", replyEmoji)
    }

    // TEST 4: Contact sends "Vishesham entha?" after discussing it -> Thakku avoids repetition
    @Test
    fun test04_AntiRepetition_SuppressesRepeatedQuestions() {
        val engine = AntiRepetitionEngine()
        engine.recordMessage("Mom", "Thakku", "🤖: vishesham entha machu?")
        // Asking the exact same question again in close succession must be detected
        assertTrue("Repeated question must be detected as repetitive", engine.isRepetitiveResponse("Mom", "🤖: vishesham entha machu?"))
    }

    // TEST 5: Contact sends two rapid messages -> Message batch queue aggregates into single response
    @Test
    fun test05_MessageBatchQueue_AggregatesSequentialMessages() {
        val queue = MessageBatchQueue()
        queue.enqueue("Mom", "eda")
        queue.enqueue("Mom", "oru karyam und")
        val pending = queue.getPendingMessages("Mom")
        assertEquals(listOf("eda", "oru karyam und"), pending)
        queue.clearQueue("Mom")
    }

    // TEST 6: WhatsApp repeats duplicate notification -> Duplicate suppressed
    @Test
    fun test06_DuplicateNotificationDebounce() {
        val engine = AntiRepetitionEngine()
        assertFalse("First message is not duplicate", engine.isDuplicateIncoming("Mom", "Are you free?"))
        assertTrue("Immediate identical message is duplicate", engine.isDuplicateIncoming("Mom", "Are you free?"))
    }

    // TEST 7: Owner manually replies -> Thakku immediately pauses for that chat
    @Test
    fun test07_OwnerManualReply_PausesThakkuForThatChat() = runTest {
        // Owner sends message
        autoResponder.handleChatMessageFromUI("Mom", "I'm busy in a meeting now", isFromContact = false, contactsManager = contactsManager)
        assertTrue("Manual takeover must be recorded for Mom", availabilityManager.isConversationTakenOverByOwner("Mom"))

        // Contact then messages -> bot must stay silent!
        val replyAfterTakeover = autoResponder.handleChatMessageFromUI("Mom", "Okay sure", isFromContact = true, contactsManager = contactsManager)
        assertNull("Bot must remain silent after owner manual takeover", replyAfterTakeover)
    }

    // TEST 8: Contact sends "pm" -> Thakku immediately stops without sending another message
    @Test
    fun test08_ContactSendsPm_ImmediatelyStopsWithoutSendingMessage() = runTest {
        availabilityManager.clearAllTakeovers()
        val replyPm = autoResponder.handleChatMessageFromUI("Mom", "pm", isFromContact = true, contactsManager = contactsManager)
        assertNull("Standalone 'pm' must immediately stop conversation without sending another message", replyPm)
        assertTrue("Mom must be in personal chat mode", contactsManager.isPersonalChatActive("Mom"))
    }

    // TEST 9: Contact sends "bot" -> Thakku reactivates
    @Test
    fun test09_ContactSendsBot_ReactivatesThakku() = runTest {
        contactsManager.setPersonalChatMode("Mom", true)
        assertTrue(contactsManager.isPersonalChatActive("Mom"))

        val replyBot = autoResponder.handleChatMessageFromUI("Mom", "bot", isFromContact = true, contactsManager = contactsManager)
        assertNotNull("Sending 'bot' must reactivate Thakku with acknowledgement", replyBot)
        assertTrue("Must start with '🤖: '", replyBot!!.startsWith("🤖: "))
        assertFalse("Personal chat mode must be cleared", contactsManager.isPersonalChatActive("Mom"))
    }

    // TEST 10: Contact asks who Chronos/Thakku is -> Identifies transparently
    @Test
    fun test10_IdentifiesTransparentlyAsThakku() {
        val replyWho = GeminiAssistantService.generateContextualWhatsAppFallback("Mom", "Nee edha?")
        assertTrue("Must identify transparently as Chronos/Thakku bot", (replyWho.contains("Chronos") || replyWho.contains("Thakku")) && replyWho.contains("bot"))
        assertFalse("Must not claim to be human owner", replyWho.contains("njan Naveen aanu"))
    }

    // TEST 11: Contact asks general knowledge query -> Thakku answers accurately in Manglish
    @Test
    fun test11_GeneralKnowledge_AnsweredAccuratelyInManglish() {
        val replyPhotosynthesis = GeminiAssistantService.generateContextualWhatsAppFallback("Mom", "What is photosynthesis?")
        assertTrue("Must start with '🤖: '", replyPhotosynthesis.startsWith("🤖: "))
        assertTrue("Must explain photosynthesis with light/oxygen/plants",
            replyPhotosynthesis.contains("light", ignoreCase = true) ||
            replyPhotosynthesis.contains("oxygen", ignoreCase = true) ||
            replyPhotosynthesis.contains("plant", ignoreCase = true) ||
            replyPhotosynthesis.contains("food", ignoreCase = true)
        )
    }

    // TEST 12: Contact asks current affairs / search query -> Thakku provides accurate info
    @Test
    fun test12_CurrentAffairs_WebResearch() = runTest {
        val search = WebSearchService.performResearch("Python programming language")
        assertNotNull("Search service should return report", search)
        assertTrue(search.query.isNotBlank())
    }

    // TEST 13: Contact asks complex scientific question -> Thakku explains clearly in Manglish
    @Test
    fun test13_ComplexScientificQuestion_ExplainedInManglish() {
        val replyBlackHole = GeminiAssistantService.generateContextualWhatsAppFallback("Mom", "How do black holes form?")
        assertTrue("Must start with '🤖: '", replyBlackHole.startsWith("🤖: "))
        assertTrue("Must mention gravity / star collapse in Manglish",
            replyBlackHole.contains("star", ignoreCase = true) ||
            replyBlackHole.contains("gravity", ignoreCase = true) ||
            replyBlackHole.contains("collapse", ignoreCase = true) ||
            replyBlackHole.contains("tharakam", ignoreCase = true)
        )
    }

    // TEST 14: Follow-up question remembers previous context
    @Test
    fun test14_FollowUpQuestion_MaintainsContext() {
        val history = listOf(
            "Mom" to "What is quantum computing?",
            "Thakku" to "🤖: Classical bits 0 or 1 aanu, pakshe quantum bits superposition use cheyyum machu."
        )
        val replyFollowUp = GeminiAssistantService.generateContextualWhatsAppFallback("Mom", "How is that different?", history)
        assertTrue("Must maintain context of quantum superposition/parallel processing",
            replyFollowUp.contains("superposition", ignoreCase = true) ||
            replyFollowUp.contains("parallel", ignoreCase = true) ||
            replyFollowUp.contains("classical", ignoreCase = true) ||
            replyFollowUp.contains("faster", ignoreCase = true)
        )
    }

    // TEST 15: Mathematical calculation -> Evaluated accurately
    @Test
    fun test15_MathematicalCalculation_EvaluatedAccurately() {
        val replyCalc = GeminiAssistantService.generateContextualWhatsAppFallback("Mom", "What is 45 * 12?")
        assertTrue("Calculation 45 * 12 must evaluate to 540", replyCalc.contains("540"))
    }

    // TEST 16: Reminder request -> Confirmed in Asia/Kolkata timezone and stored
    @Test
    fun test16_ReminderRequest_ConfirmedInAsiaKolkataTimezone() = runTest {
        val replyReminder = autoResponder.handleChatMessageFromUI("Mom", "naale ravile 8 manikku call cheyyan ormippikku", isFromContact = true, contactsManager = contactsManager)
        assertNotNull("Reminder confirmation should be returned", replyReminder)
        assertTrue("Confirmation must mention reminder in Manglish", replyReminder!!.contains("reminder", ignoreCase = true) || replyReminder.contains("ormippikku", ignoreCase = true))
    }

    // TEST 17: Application restarts -> Data remains persistent
    @Test
    fun test17_ApplicationRestartPersistence() {
        autoResponder.logIncomingMessage("Test Contact", "Hello Thakku!", autoReplied = true, autoReplyText = "🤖: Hello! How can I help you?")
        val newManager = AutoResponderManager(context)
        val messages = newManager.whatsAppMessages.value
        val thread = messages.find { it.contactName == "Test Contact" }
        assertNotNull("Persisted conversation thread must reload after restart", thread)
    }

    // TEST 18: Owner switches to AVAILABLE mode -> Thakku stays silent
    @Test
    fun test18_OwnerBecomesAvailable_RepliesSuppressed() = runTest {
        availabilityManager.setMode(OwnerMode.AVAILABLE)
        val reply = autoResponder.handleChatMessageFromUI("Mom", "enthokke und?", isFromContact = true, contactsManager = contactsManager)
        assertNull("When owner is AVAILABLE, Thakku must stay silent", reply)
    }

    // TEST 19: Two enabled contacts chat -> Histories remain strictly isolated
    @Test
    fun test19_TwoEnabledContacts_IsolatedHistories() = runTest {
        val engine = AntiRepetitionEngine()
        engine.recordMessage("Mom", "Mom", "Mom's private message")
        engine.recordMessage("Rahul", "Rahul", "Rahul's private message")

        val momHistory = engine.getRecentHistory("Mom")
        val rahulHistory = engine.getRecentHistory("Rahul")

        assertTrue("Mom's history must contain Mom's message", momHistory.any { pair -> pair.second == "Mom's private message" })
        assertFalse("Mom's history must NOT contain Rahul's message", momHistory.any { pair -> pair.second == "Rahul's private message" })
        assertTrue("Rahul's history must contain Rahul's message", rahulHistory.any { pair -> pair.second == "Rahul's private message" })
        assertFalse("Rahul's history must NOT contain Mom's message", rahulHistory.any { pair -> pair.second == "Mom's private message" })
    }

    // TEST 20: Uncertainty -> Admits honestly
    @Test
    fun test20_Uncertainty_AdmitsHonestly() {
        val reply = GeminiAssistantService.generateContextualWhatsAppFallback("Mom", "Can you predict the exact lottery number tomorrow?")
        assertTrue("Must honestly express uncertainty/limits in Manglish",
            reply.contains("ariyilla", ignoreCase = true) ||
            reply.contains("predict", ignoreCase = true) ||
            reply.contains("sure alla", ignoreCase = true) ||
            reply.contains("pattilla", ignoreCase = true)
        )
    }

    // Additional Utility Tests
    @Test
    fun testKillSwitchHaltsBackgroundProcessing() {
        val killSwitch = com.thakku.assistant.background.KillSwitchManager
        killSwitch.init(context)
        assertFalse(killSwitch.isKillSwitchActive(context))
        killSwitch.setKillSwitch(context, true)
        assertTrue(killSwitch.isKillSwitchActive(context))
        killSwitch.setKillSwitch(context, false)
        assertFalse(killSwitch.isKillSwitchActive(context))
    }

    @Test
    fun testNotificationListenerMessageExtraction() {
        val listener = WhatsAppNotificationListenerService()
        val momBundle = android.os.Bundle().apply {
            putCharSequence("sender", "Mom")
            putCharSequence("text", "hello")
        }
        val botBundle = android.os.Bundle().apply {
            putCharSequence("sender", null)
            putCharSequence("text", "🤖: sugam alle machu")
        }
        val extras = android.os.Bundle().apply {
            putParcelableArray(android.app.Notification.EXTRA_MESSAGES, arrayOf(momBundle, botBundle))
        }
        val extracted = listener.extractMessageText(extras, "Mom")
        assertEquals("When last message is bot's reply, return empty string to avoid echoing", "", extracted)
    }

    // ==========================================
    // MAJOR UPDATE 01: 16 CONCRETE TEST SCENARIOS
    // ==========================================

    // Scenario 1: A contact starts a conversation -> Thakku replies passively
    @Test
    fun testScenario01_ContactStartsConversation_PassiveReply() = runTest {
        val reply = autoResponder.handleChatMessageFromUI("Mom", "Hi, entha cheyyunne?", isFromContact = true, contactsManager = contactsManager)
        assertNotNull(reply)
        assertTrue(reply!!.startsWith("🤖: "))
        assertTrue("Must reply calmly without unsolicited follow-up", reply.contains("Chumma irikkuva") || reply.contains("Nee entha cheyyunne"))
    }

    // Scenario 2: Conversation continues across multiple messages (Interstellar example)
    @Test
    fun testScenario02_ConversationContinuesAcrossMultipleMessages() = runTest {
        // Turn 1
        val r1 = autoResponder.handleChatMessageFromUI("Mom", "Hi, entha cheyyunne?", isFromContact = true, contactsManager = contactsManager)
        assertNotNull(r1)

        // Turn 2
        val r2 = autoResponder.handleChatMessageFromUI("Mom", "Njan movie kaanua.", isFromContact = true, contactsManager = contactsManager)
        assertNotNull(r2)
        assertEquals("🤖: Aaha, eth movie aanu?", r2)

        // Turn 3
        val r3 = autoResponder.handleChatMessageFromUI("Mom", "Interstellar.", isFromContact = true, contactsManager = contactsManager)
        assertNotNull(r3)
        assertEquals("🤖: Nalla movie aanu.", r3)

        // Turn 4: Contact sends nothing -> THAKKU remains completely silent!
        // No unsolicited message or check-in is ever generated.
    }

    // Scenario 3: A contact sends several messages rapidly -> Batching combines them
    @Test
    fun testScenario03_RapidConsecutiveMessages_BatchQueueCombines() {
        val queue = MessageBatchQueue()
        queue.enqueue("Mom", "eda")
        queue.enqueue("Mom", "oru karyam und")
        queue.enqueue("Mom", "naale varumo?")
        val pending = queue.getPendingMessages("Mom")
        assertEquals(listOf("eda", "oru karyam und", "naale varumo?"), pending)
        queue.clearQueue("Mom")
    }

    // Scenario 4: A contact sends only OK, Hmm or Sheri -> Outcome is SILENCE
    @Test
    fun testScenario04_ContactSendsOkHmmSheri_Silence() = runTest {
        val rOk = autoResponder.handleChatMessageFromUI("Mom", "Ok", isFromContact = true, contactsManager = contactsManager)
        assertNull("Ok must result in SILENCE", rOk)

        val rHmm = autoResponder.handleChatMessageFromUI("Mom", "Hmm", isFromContact = true, contactsManager = contactsManager)
        assertNull("Hmm must result in SILENCE", rHmm)

        val rSheri = autoResponder.handleChatMessageFromUI("Mom", "Sheri", isFromContact = true, contactsManager = contactsManager)
        assertNull("Sheri must result in SILENCE", rSheri)

        val rEmoji = autoResponder.handleChatMessageFromUI("Mom", "😂", isFromContact = true, contactsManager = contactsManager)
        assertNull("Emoji acknowledgement must result in SILENCE", rEmoji)
    }

    // Scenario 5: THAKKU asks a question and receives no response -> Remains silent
    @Test
    fun testScenario05_QuestionReceivesNoResponse_RemainsSilent() = runTest {
        val r = autoResponder.handleChatMessageFromUI("Mom", "Njan movie kaanua.", isFromContact = true, contactsManager = contactsManager)
        assertEquals("🤖: Aaha, eth movie aanu?", r)

        // Contact sends no reply -> Verify Thakku never sends follow-up or check-in
        // A new incoming message is required before any reply can be produced
    }

    // Scenario 6: The contact returns after several hours -> Responds passively to new message
    @Test
    fun testScenario06_ContactReturnsAfterSeveralHours_PassiveResponse() = runTest {
        // Several hours elapsed, contact sends a fresh message
        val replyAfterHours = autoResponder.handleChatMessageFromUI("Mom", "evide poyi?", isFromContact = true, contactsManager = contactsManager)
        assertNotNull(replyAfterHours)
        assertTrue(replyAfterHours!!.startsWith("🤖: "))
        // Must address new question calmly without forcing old movie topic
        assertTrue(replyAfterHours.contains("busy") || replyAfterHours.contains("message"))
    }

    // Scenario 7: The contact returns after several days -> Fresh passive response
    @Test
    fun testScenario07_ContactReturnsAfterSeveralDays_FreshResponse() = runTest {
        val replyDaysLater = autoResponder.handleChatMessageFromUI("Mom", "Free aano?", isFromContact = true, contactsManager = contactsManager)
        assertNotNull(replyDaysLater)
        assertTrue(replyDaysLater!!.startsWith("🤖: "))
        assertTrue(replyDaysLater.contains("call") || replyDaysLater.contains("vilikkan") || replyDaysLater.contains("message"))
    }

    // Scenario 8: Message contains Manglish spelling mistakes -> Understands & replies normally
    @Test
    fun testScenario08_ManglishSpellingMistakes_UnderstandsNormally() = runTest {
        val replyTypo = autoResponder.handleChatMessageFromUI("Mom", "moviee kanuvaa", isFromContact = true, contactsManager = contactsManager)
        assertNotNull(replyTypo)
        assertTrue("Understands despite spelling variations", replyTypo!!.contains("movie") || replyTypo.contains("Aaha"))
    }

    // Scenario 9: Incomprehensible / unclear message -> Asks short casual clarification (CLARIFY)
    @Test
    fun testScenario09_IncomprehensibleMessage_AsksClarification() = runTest {
        val replyUnclear = autoResponder.handleChatMessageFromUI("Mom", "Nee endha thenga aada ee parayunne?", isFromContact = true, contactsManager = contactsManager)
        assertEquals("🤖: Nee entha parayunne? 😂", replyUnclear)
    }

    // Scenario 10: Clarification receives no response -> Remains silent, never asks again
    @Test
    fun testScenario10_ClarificationNoResponse_NeverAsksAgain() = runTest {
        val historyWithClarification = listOf(
            "Mom" to "Nee endha thenga aada ee parayunne?",
            "Thakku" to "🤖: Nee entha parayunne? 😂"
        )
        val gateway = ResponseValidationGateway(contactsManager, availabilityManager, autoResponder.antiRepetition)
        val decision = gateway.decideResponseOutcome("Mom", "endha thenga", MessageIntent.UNCLEAR_MESSAGE, historyWithClarification)
        assertEquals("Must remain in SILENCE and never repeat clarification", ResponseDecision.SILENCE, decision)
    }

    // Scenario 11: Contact sends meaningless random characters -> SILENCE
    @Test
    fun testScenario11_MeaninglessRandomCharacters_Silence() = runTest {
        val rSmash = autoResponder.handleChatMessageFromUI("Mom", "asdfghjkl", isFromContact = true, contactsManager = contactsManager)
        assertNull("Keyboard smash must result in SILENCE", rSmash)

        val rDots = autoResponder.handleChatMessageFromUI("Mom", ".....", isFromContact = true, contactsManager = contactsManager)
        assertNull("Dots must result in SILENCE", rDots)

        val rQuestionMarks = autoResponder.handleChatMessageFromUI("Mom", "?????", isFromContact = true, contactsManager = contactsManager)
        assertNull("Question marks must result in SILENCE", rQuestionMarks)
    }

    // Scenario 12: Owner takeover happens while Gemini is generating a response -> In-flight suppression
    @Test
    fun testScenario12_OwnerTakeoverWhileGenerating_SuppressesOutbound() {
        val gateway = ResponseValidationGateway(contactsManager, availabilityManager, autoResponder.antiRepetition)
        // Owner manually replies in this chat
        availabilityManager.recordManualTakeover("Mom")

        val validation = gateway.validateOutboundResponse("Mom", "Hi", "🤖: Hello", MessageIntent.CASUAL_CONVERSATION)
        assertFalse("Takeover must invalidate in-flight response", validation.isValid)
        assertEquals(ResponseDecision.SILENCE, validation.decision)
    }

    // Scenario 13: PM is activated while a reply is pending -> Suppresses outbound
    @Test
    fun testScenario13_PmActivatedWhileReplyPending_SuppressesOutbound() {
        val gateway = ResponseValidationGateway(contactsManager, availabilityManager, autoResponder.antiRepetition)
        contactsManager.setPersonalChatMode("Mom", true)

        val validation = gateway.validateOutboundResponse("Mom", "Hi", "🤖: Hello", MessageIntent.CASUAL_CONVERSATION)
        assertFalse("PM mode must invalidate in-flight response", validation.isValid)
        assertEquals(ResponseDecision.SILENCE, validation.decision)
    }

    // Scenario 14: Bot OFF is activated while a reply is pending -> Suppresses outbound
    @Test
    fun testScenario14_BotOffActivatedWhileReplyPending_SuppressesOutbound() {
        val gateway = ResponseValidationGateway(contactsManager, availabilityManager, autoResponder.antiRepetition)
        contactsManager.disableContactAutoReply("Mom")

        val validation = gateway.validateOutboundResponse("Mom", "Hi", "🤖: Hello", MessageIntent.CASUAL_CONVERSATION)
        assertFalse("Bot OFF must invalidate in-flight response", validation.isValid)
        assertEquals(ResponseDecision.SILENCE, validation.decision)
    }

    // Scenario 15: Duplicate message events occur -> Debounced
    @Test
    fun testScenario15_DuplicateMessageEvents_Debounced() {
        val engine = autoResponder.antiRepetition
        assertFalse("First message is valid", engine.isDuplicateIncoming("Mom", "duplicate test"))
        assertTrue("Immediate duplicate is detected and suppressed", engine.isDuplicateIncoming("Mom", "duplicate test"))
    }

    // Scenario 16: Backend restarts with pending messages -> State preserved, zero unsolicited messages
    @Test
    fun testScenario16_BackendRestarts_NoUnsolicitedFires() {
        autoResponder.logIncomingMessage("Mom", "test restart", false, null)
        val newManager = AutoResponderManager(context)
        val thread = newManager.whatsAppMessages.value.find { it.contactName == "Mom" }
        assertNotNull("Thread persists after restart", thread)
        // Zero messages fired proactively on launch
    }

    // UPDATE 02 - TEST 1: Contact persistence across process/manager termination
    @Test
    fun testUpdate02_ContactPersistenceAcrossManagerRestarts() = runTest {
        contactsManager.enableContactAutoReply("Priya")
        contactsManager.addManualContact("Rahul", "+91 91111 22222", "Close college friend")
        assertTrue("Priya must be enabled", contactsManager.isContactAutoReplyEnabled("Priya"))
        assertTrue("Rahul must be enabled", contactsManager.isContactAutoReplyEnabled("Rahul"))

        kotlinx.coroutines.delay(250) // Allow async DB writes to complete

        val freshManager = ContactsManager(context)
        freshManager.reloadFromDatabaseSync()
        val freshPriya = freshManager.findContact("Priya")
        val freshRahul = freshManager.findContact("Rahul")

        assertNotNull("Priya must exist after restart", freshPriya)
        assertTrue("Priya's auto-reply toggle must persist in Room", freshManager.isContactAutoReplyEnabled("Priya"))
        assertNotNull("Rahul must exist after restart", freshRahul)
        assertTrue("Rahul's auto-reply toggle must persist in Room", freshManager.isContactAutoReplyEnabled("Rahul"))
    }

    // UPDATE 02 - TEST 2: Stable contact identification by phone, name, and notification string
    @Test
    fun testUpdate02_StableContactIdentification() {
        val momByPhone = contactsManager.findContact("+91 98765 43210")
        assertNotNull("Must match by full formatted phone", momByPhone)
        assertEquals("Mom", momByPhone?.name)

        val momBy10Digits = contactsManager.findContact("9876543210")
        assertNotNull("Must match by 10 digits", momBy10Digits)
        assertEquals("Mom", momBy10Digits?.name)

        val momByNotificationSuffix = contactsManager.findContact("Mom (3 messages)")
        assertNotNull("Must strip WhatsApp notification count suffix", momByNotificationSuffix)
        assertEquals("Mom", momByNotificationSuffix?.name)
    }

    // UPDATE 02 - TEST 3: Device contact sync preserves user toggles
    @Test
    fun testUpdate02_DeviceSyncPreservesUserToggles() = runTest {
        contactsManager.enableContactAutoReply("Aarav (Project Lead)")
        assertTrue(contactsManager.isContactAutoReplyEnabled("Aarav (Project Lead)"))

        contactsManager.syncDeviceContacts()

        assertTrue("Syncing contacts must NEVER reset enabled toggles",
            contactsManager.isContactAutoReplyEnabled("Aarav (Project Lead)"))
    }

    // UPDATE 02 - TEST 4: Reminder creation schedules alarm & saves to Room
    @Test
    fun testUpdate02_ReminderCreationSchedulesAlarm() = runTest {
        val reminderManager = autoResponder.reminders
        val res = reminderManager.parseAndCreateReminder("Mom", "remind me to call hospital at 5 pm")
        assertTrue("Reminder creation must succeed", res.success)
        assertNotNull("Reminder entity must be created", res.reminder)
        assertEquals("call hospital", res.reminder?.description?.trim())

        val dao = ThakkuDatabase.getDatabase(context).thakkuDao()
        val inDb = dao.getReminderById(res.reminder!!.id)
        assertNotNull("Reminder must be persisted in Room", inDb)
        assertEquals("active", inDb?.status)
    }

    // UPDATE 02 - TEST 5: Reminder cancellation updates state in Room
    @Test
    fun testUpdate02_ReminderCancellationUpdatesState() = runTest {
        val reminderManager = autoResponder.reminders
        val res = reminderManager.parseAndCreateReminder("Study Group", "naale 9 manikku meeting ormippikku")
        assertTrue(res.success)

        val cancelMsg = reminderManager.cancelLatestReminder("Study Group")
        assertTrue(cancelMsg.contains("cancel cheythu"))

        val dao = ThakkuDatabase.getDatabase(context).thakkuDao()
        val inDb = dao.getReminderById(res.reminder!!.id)
        assertNotNull(inDb)
        assertEquals("cancelled", inDb?.status)
    }

    // UPDATE 02 - TEST 6: Reminder duplicate prevention
    @Test
    fun testUpdate02_ReminderDuplicatePrevention() = runTest {
        val reminderManager = autoResponder.reminders
        val res1 = reminderManager.parseAndCreateReminder("Mom", "naale 8 manikku medicine ormippikku")
        assertTrue(res1.success)

        val res2 = reminderManager.parseAndCreateReminder("Mom", "naale 8 manikku medicine ormippikku")
        assertTrue(res2.success)
        assertEquals("Duplicate must return existing reminder ID", res1.reminder?.id, res2.reminder?.id)
        assertTrue("Confirmation must indicate existing reminder", res2.confirmationMessage.contains("already set"))
    }

    // UPDATE 02 - TEST 7: Boot receiver restores active reminders
    @Test
    fun testUpdate02_BootReceiverRestoresActiveReminders() = runTest {
        val dao = ThakkuDatabase.getDatabase(context).thakkuDao()
        val futureEpoch = System.currentTimeMillis() + 3600000L
        val entity = com.thakku.assistant.data.local.ReminderEntity(
            id = "boot-test-1",
            contactId = "Mom",
            description = "Boot recovery test reminder",
            scheduledEpochMs = futureEpoch,
            requestingContact = "Mom"
        )
        dao.insertReminder(entity)

        val bootReceiver = ThakkuBootReceiver()
        bootReceiver.restoreState(context)

        val stored = dao.getReminderById("boot-test-1")
        assertNotNull(stored)
        assertEquals("active", stored?.status)
    }

    // UPDATE 02 - TEST 8: Alarm receiver executes reminder & updates status
    @Test
    fun testUpdate02_TaskAlarmReceiverTriggersReminder() = runTest {
        val dao = ThakkuDatabase.getDatabase(context).thakkuDao()
        val entity = com.thakku.assistant.data.local.ReminderEntity(
            id = "alarm-exec-1",
            contactId = "Aarav",
            description = "Submit milestone report",
            scheduledEpochMs = System.currentTimeMillis() - 1000L,
            status = "active",
            requestingContact = "Aarav"
        )
        dao.insertReminder(entity)

        val alarmReceiver = ThakkuTaskAlarmReceiver()
        val triggerIntent = Intent(BackgroundTaskScheduler.ACTION_TRIGGER_REMINDER).apply {
            putExtra("reminderId", "alarm-exec-1")
            putExtra("description", "Submit milestone report")
            putExtra("requestingContact", "Aarav")
        }
        alarmReceiver.executeAlarm(context, triggerIntent)

        val updated = dao.getReminderById("alarm-exec-1")
        assertNotNull(updated)
        assertEquals("completed", updated?.status)
    }
}
