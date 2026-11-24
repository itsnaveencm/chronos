package com.example

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.provider.Telephony
import android.util.Base64
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.thakku.assistant.agent.GeminiAssistantService
import com.thakku.assistant.agent.SmsActionableAnalysis
import com.thakku.assistant.background.KillSwitchManager
import com.thakku.assistant.data.local.ThakkuDatabase
import com.thakku.assistant.gmail.GmailApiClient
import com.thakku.assistant.gmail.GmailAuthExpiredException
import com.thakku.assistant.gmail.GmailAuthStatus
import com.thakku.assistant.gmail.GmailHistoryDelta
import com.thakku.assistant.gmail.GmailHistoryExpiredException
import com.thakku.assistant.gmail.GmailIntegrationManager
import com.thakku.assistant.gmail.GmailMimeParser
import com.thakku.assistant.gmail.GmailProfileInfo
import com.thakku.assistant.gmail.GmailTokenFetchResult
import com.thakku.assistant.gmail.GmailTokenProvider
import com.thakku.assistant.security.SecureCredentialStore
import com.thakku.assistant.sms.ChronosSmsReceiver
import com.thakku.assistant.sms.SmsAutonomyLevel
import com.thakku.assistant.sms.SmsProcessingOutcome
import com.thakku.assistant.sms.SmsReminderEngine
import com.thakku.assistant.sms.SmsSpamFilter
import com.thakku.assistant.workspace.GmailItem
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetwork
import org.robolectric.shadows.ShadowNetworkCapabilities

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GmailSmsOptimizationTest {

    private lateinit var context: Context
    private lateinit var inMemoryDb: ThakkuDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        setOnlineState(true)
        KillSwitchManager.setKillSwitch(context, false)
        // Reset persisted Gmail sync cache between tests
        context.getSharedPreferences("chronos_gmail_sync_state_v1", Context.MODE_PRIVATE)
            .edit().clear().commit()
        inMemoryDb = Room.inMemoryDatabaseBuilder(context, ThakkuDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        inMemoryDb.close()
    }

    private fun setOnlineState(online: Boolean) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val activeNetwork = cm.activeNetwork ?: ShadowNetwork.newInstance(3009)
        val caps = ShadowNetworkCapabilities.newInstance()
        if (online) {
            Shadows.shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }
        Shadows.shadowOf(cm).setNetworkCapabilities(activeNetwork, caps)
    }

    @Test
    fun test01_GmailIncrementalSync_HistoryIdNoOp_DeltaFetch_And404Fallback() = runBlocking {
        val store = SecureCredentialStore.getInstance(context)
        store.putSecret(SecureCredentialStore.SECRET_GMAIL_ACCESS_TOKEN, "valid_token_v1")
        store.putSecret(
            SecureCredentialStore.SECRET_GMAIL_TOKEN_EXPIRY,
            (System.currentTimeMillis() + 3_600_000L).toString()
        )

        var currentHistoryId = "10001"
        var simulateExpiredHistory404 = false
        var listCalls = 0
        var historyCalls = 0
        val fetchedMessageIds = mutableListOf<String>()

        val sampleMessages = mapOf(
            "m1" to GmailItem(id = "m1", threadId = "t1", sender = "Prof. Rao", senderEmail = "rao@uni.edu", subject = "Lab Schedule", snippet = "Lab at 2 PM", body = "Lab at 2 PM", timestamp = "10:00", isUnread = true),
            "m2" to GmailItem(id = "m2", threadId = "t2", sender = "Registrar", senderEmail = "reg@uni.edu", subject = "Admit Card", snippet = "Download now", body = "Download admit card before Friday", timestamp = "11:00", isUnread = true),
            "m3" to GmailItem(id = "m3", threadId = "t3", sender = "Airline", senderEmail = "fly@air.in", subject = "Check-in Open", snippet = "Check in", body = "Web check-in open for flight 6E-112", timestamp = "12:00", isUnread = true)
        )

        val fakeApiClient = object : GmailApiClient() {
            override suspend fun fetchProfile(accessToken: String): Result<GmailProfileInfo> {
                return Result.success(GmailProfileInfo("owner@gmail.com", 50, 20, currentHistoryId))
            }

            override suspend fun listMessageIds(
                accessToken: String,
                maxResults: Int,
                query: String?
            ): Result<List<String>> {
                listCalls++
                return if (simulateExpiredHistory404) {
                    Result.success(listOf("m3"))
                } else {
                    Result.success(listOf("m1"))
                }
            }

            override suspend fun fetchHistoryAddedMessageIds(
                accessToken: String,
                startHistoryId: String,
                maxResults: Int,
                labelId: String?
            ): Result<GmailHistoryDelta> {
                historyCalls++
                return if (simulateExpiredHistory404) {
                    Result.failure(GmailHistoryExpiredException("History ID $startHistoryId expired"))
                } else {
                    Result.success(GmailHistoryDelta(addedMessageIds = listOf("m2", "m1"), latestHistoryId = "10002"))
                }
            }

            override suspend fun fetchMessageFull(accessToken: String, messageId: String): Result<GmailItem> {
                fetchedMessageIds.add(messageId)
                return Result.success(sampleMessages.getValue(messageId))
            }
        }

        val noOpTokenProvider = object : GmailTokenProvider {
            override suspend fun requestAccessToken(): GmailTokenFetchResult =
                GmailTokenFetchResult.Failure("Should not refresh valid token")
            override fun extractTokenFromActivityResult(data: Intent?): Result<String> =
                Result.failure(IllegalStateException("unused"))
        }

        val manager = GmailIntegrationManager(context, fakeApiClient, noOpTokenProvider)

        // Pass 1: Initial sync fetches m1 and caches historyId = 10001
        val res1 = manager.fetchInboxMessages(maxResults = 10)
        assertTrue(res1.isSuccess)
        assertEquals(1, listCalls)
        assertEquals(0, historyCalls)
        assertEquals(listOf("m1"), fetchedMessageIds)
        assertEquals("10001", manager.lastHistoryId.value)
        assertEquals(GmailAuthStatus.TOKEN_VALID, manager.authStatus.value)
        assertEquals("Token Valid", manager.authStatus.value.label)

        // Pass 2: Unchanged historyId (10001) -> ZERO list/history/message fetches!
        val res2 = manager.fetchInboxMessages(maxResults = 10)
        assertTrue(res2.isSuccess)
        assertEquals(1, listCalls)
        assertEquals(0, historyCalls)
        assertEquals("Unchanged historyId must skip redundant message downloads", listOf("m1"), fetchedMessageIds)

        // Pass 3: historyId advances to 10002 -> uses users/me/history delta and ONLY downloads uncached m2 (skips m1!)
        currentHistoryId = "10002"
        val res3 = manager.fetchInboxMessages(maxResults = 10)
        assertTrue(res3.isSuccess)
        assertEquals(1, listCalls)
        assertEquals(1, historyCalls)
        assertEquals("Delta sync must fetch ONLY uncached message m2", listOf("m1", "m2"), fetchedMessageIds)
        assertEquals(listOf("m2", "m1"), manager.emails.value.map { it.id })

        // Pass 4: Stale historyId returns HTTP 404 -> falls back gracefully to incremental list query & merges m3
        currentHistoryId = "20099"
        simulateExpiredHistory404 = true
        val res4 = manager.fetchInboxMessages(maxResults = 10)
        assertTrue(res4.isSuccess)
        assertEquals(2, listCalls)
        assertEquals(2, historyCalls)
        assertEquals(listOf("m1", "m2", "m3"), fetchedMessageIds)
        assertEquals(listOf("m3", "m2", "m1"), manager.emails.value.map { it.id })
    }

    @Test
    fun test02_Gmail401BoundedSingleRetry_NoInfiniteLoop_AndOfflineHealthState() = runBlocking {
        val store = SecureCredentialStore.getInstance(context)
        store.putSecret(SecureCredentialStore.SECRET_GMAIL_ACCESS_TOKEN, "stale_token")
        store.putSecret(
            SecureCredentialStore.SECRET_GMAIL_TOKEN_EXPIRY,
            (System.currentTimeMillis() + 600_000L).toString()
        )
        store.putSecret(SecureCredentialStore.SECRET_GMAIL_ACCOUNT_EMAIL, "owner@gmail.com")

        var refreshCount = 0
        var profileAttempts = 0

        val fakeTokenProvider = object : GmailTokenProvider {
            override suspend fun requestAccessToken(): GmailTokenFetchResult {
                refreshCount++
                return GmailTokenFetchResult.AccessToken("still_rejected_token", System.currentTimeMillis() + 3_000_000L)
            }
            override fun extractTokenFromActivityResult(data: Intent?): Result<String> =
                Result.failure(IllegalStateException("unused"))
        }

        // Persistent HTTP 401 on every call to verify there is NEVER an infinite retry loop
        val always401Client = object : GmailApiClient() {
            override suspend fun fetchProfile(accessToken: String): Result<GmailProfileInfo> {
                profileAttempts++
                return Result.failure(GmailAuthExpiredException("HTTP 401 Unauthorized"))
            }
        }

        val manager = GmailIntegrationManager(context, always401Client, fakeTokenProvider)
        val failRes = manager.fetchInboxMessages(maxResults = 10)
        assertTrue(failRes.isFailure)
        assertEquals("Must attempt silent OAuth refresh AT MOST ONCE per sync", 1, refreshCount)
        assertEquals("Must execute initial call + single post-refresh retry only", 2, profileAttempts)
        assertEquals(GmailAuthStatus.TOKEN_EXPIRED, manager.authStatus.value)
        assertEquals("Refresh Required", manager.authStatus.value.label)
        assertEquals("Session account email must NOT be wiped on transient refresh failure", "owner@gmail.com", manager.accountEmail.value)

        // Offline transition preserves account & surfaces explicit Offline status
        setOnlineState(false)
        val offlineRes = manager.fetchInboxMessages(maxResults = 10)
        assertTrue(offlineRes.isFailure)
        assertEquals(GmailAuthStatus.OFFLINE, manager.authStatus.value)
        assertEquals("Offline", manager.authStatus.value.label)
        assertEquals("owner@gmail.com", manager.accountEmail.value)
    }

    @Test
    fun test03_GmailMimeParser_StripsQuotedReplyChains_TrackingUrls_AndSkipsAttachments() {
        val rawBodyWithQuotesAndTracking = """
            Hi Owner,
            Your Viva Voce is rescheduled to Thursday at 11:30 AM in Room 204.
            Details: https://university.edu/viva?utm_source=newsletter&utm_medium=email&utm_campaign=fall26
            Track: https://click.sendgrid.net/ls/click?upn=abc1234567890
            > Previous quoted line that must be removed
            
            On Wed, Nov 18, 2026 at 4:10 PM Prof. Verma <verma@university.edu> wrote:
            > Please confirm your availability for the viva next week.
            > Regards, Verma
            
            -- 
            Department of Computer Science
            Sent from my iPhone
        """.trimIndent()

        val json = JSONObject().apply {
            put("id", "msg_quote_01")
            put("threadId", "thr_quote_01")
            put("snippet", "Your Viva Voce is rescheduled")
            put("internalDate", System.currentTimeMillis().toString())
            put("labelIds", JSONArray(listOf("INBOX", "UNREAD")))
            put("payload", JSONObject().apply {
                put("mimeType", "multipart/mixed")
                put("headers", JSONArray().apply {
                    put(JSONObject().put("name", "From").put("value", "Prof. Verma <verma@university.edu>"))
                    put(JSONObject().put("name", "Subject").put("value", "Re: Viva Voce Schedule"))
                })
                put("parts", JSONArray().apply {
                    put(JSONObject().apply {
                        put("mimeType", "text/plain")
                        put("body", JSONObject().put("data", encodeBase64Url(rawBodyWithQuotesAndTracking)))
                    })
                    put(JSONObject().apply {
                        put("mimeType", "application/pdf")
                        put("filename", "huge_syllabus.pdf")
                        put("body", JSONObject().put("attachmentId", "ANGjdJ8_binary_attachment_id"))
                    })
                })
            })
        }

        val parsed = GmailMimeParser.parseMessage(json)
        assertTrue("Core actionable sentence must remain", parsed.body.contains("Your Viva Voce is rescheduled to Thursday at 11:30 AM in Room 204."))
        assertFalse("On ... wrote: reply chain must be stripped", parsed.body.contains("Please confirm your availability"))
        assertFalse("Quoted '>' lines must be stripped", parsed.body.contains("Previous quoted line"))
        assertFalse("Tracking URLs must be stripped", parsed.body.contains("utm_source"))
        assertFalse("SendGrid tracking redirect must be stripped", parsed.body.contains("sendgrid.net"))
        assertFalse("Signature block must be stripped", parsed.body.contains("Sent from my iPhone"))

        // Also test HTML hidden preheader + style/script + entity decoding
        val htmlClean = GmailMimeParser.stripHtmlToPlainText(
            """
            <html>
              <head><style>body { font-size: 12px; }</style></head>
              <body>
                <div style="display:none;max-height:0px;">Invisible marketing preheader noise</div>
                <!-- Tracking pixel comment -->
                <p>Hall Ticket #42 &amp; Gate 3 &#x2014; 9:00 AM</p>
                <a href="https://track.mailchi.mp/click?utm_campaign=promo">https://track.mailchi.mp/click?utm_campaign=promo</a>
              </body>
            </html>
            """.trimIndent()
        )
        assertTrue(htmlClean.contains("Hall Ticket #42 & Gate 3"))
        assertFalse("Hidden preheader must be stripped", htmlClean.contains("Invisible marketing preheader"))
        assertFalse("CSS styles must be stripped", htmlClean.contains("font-size"))
        assertFalse("Mailchimp tracking URL must be stripped", htmlClean.contains("mailchi.mp"))
    }

    @Test
    fun test04_SmsStage1PreFilter_MultiPartPduReassembly_StrictSchema_AndSha256Dedup() = runBlocking {
        // 1. Stage 1 zero-API filter checks
        assertFalse("G-OTP must drop", SmsSpamFilter.evaluate("VK-GOOGLE", "G-482910 is your Google verification code.").shouldProcessWithAi)
        assertFalse("TRAI -P promotional sender must drop", SmsSpamFilter.evaluate("VM-MYNTRA-P", "Special weekend collection live now on app.").shouldProcessWithAi)
        assertFalse("Casual non-temporal SMS must drop", SmsSpamFilter.evaluate("+919876543210", "Hey bro just reached home safely, call whenever free.").shouldProcessWithAi)
        assertFalse("Routine bank UPI alert must drop", SmsSpamFilter.evaluate("AX-SBIINB", "Dear UPI user A/C X9012 debited by 450.00 Ref 8821923. Avl Bal Rs 9200.").shouldProcessWithAi)

        assertTrue("Admit card SMS must pass Stage 1", SmsSpamFilter.evaluate("VM-NTAEXM", "Your JEE Admit Card is live. Download before 25 Nov 5:00 PM.").shouldProcessWithAi)
        assertTrue("Payment due date SMS must pass Stage 1 even from bank", SmsSpamFilter.evaluate("VK-HDFCBK", "Credit Card A/C XX9912 payment due on 28 Nov. Pay before 5:00 PM to avoid late fee.").shouldProcessWithAi)
        assertTrue("Appointment SMS must pass Stage 1", SmsSpamFilter.evaluate("VM-APOLLO", "Appointment confirmed with Dr. Nair tomorrow at 10:30 AM.").shouldProcessWithAi)

        // 2. Multi-part PDU reassembly via ChronosSmsReceiver.extractMessagesBySender
        val pduPart1 = buildGsmDeliverPdu("+919876543210", "Final exam tomorrow at 9:30 AM ")
        val pduPart2 = buildGsmDeliverPdu("+919876543210", "in Hall B. Bring your admit card.")
        val smsIntent = Intent(Telephony.Sms.Intents.SMS_RECEIVED_ACTION).apply {
            putExtra("pdus", arrayOf(pduPart1, pduPart2))
            putExtra("format", "3gpp")
        }
        val reassembled = ChronosSmsReceiver.extractMessagesBySender(smsIntent)
        assertEquals("Two PDU parts from same sender must reassemble into 1 SMS", 1, reassembled.size)
        assertEquals(2, reassembled[0].partCount)
        assertEquals("Final exam tomorrow at 9:30 AM in Hall B. Bring your admit card.", reassembled[0].body)

        // 3. Stage 2 strict JSON schema parsing (`isActionable`, `title`, `triggerTimestamp`, `confidence`)
        val baseEpoch = 1_795_000_000_000L
        val targetTriggerEpoch = baseEpoch + 86_400_000L
        val strictJson = """
            {
              "isActionable": true,
              "title": "JEE Admit Card Download Deadline",
              "triggerTimestamp": $targetTriggerEpoch,
              "confidence": 0.95,
              "category": "EXAM",
              "eventDescription": "Download JEE Admit Card before 5:00 PM.",
              "reason": "Explicit admit card deadline detected."
            }
        """.trimIndent()
        val parsedSchema = GeminiAssistantService.parseSmsAnalysisJson(strictJson, baseEpoch)
        assertTrue(parsedSchema.isActionable)
        assertEquals("JEE Admit Card Download Deadline", parsedSchema.eventTitle)
        assertEquals(targetTriggerEpoch, parsedSchema.targetDateEpochMs)
        assertEquals(0.95f, parsedSchema.confidence, 0.001f)

        // 4. SHA-256 deduplication across carrier redeliveries & 15-min bucket boundary
        val dbDao = inMemoryDb.thakkuDao()
        var aiCalls = 0
        val countingAnalyzer: suspend (String, String, Long) -> SmsActionableAnalysis = { _, body, ts ->
            aiCalls++
            SmsActionableAnalysis(
                isActionable = true,
                category = "EXAM",
                eventTitle = "Final Exam Hall B",
                eventDescription = body,
                hour = 9,
                minute = 30,
                targetDateEpochMs = ts + 86_400_000L,
                confidence = 0.93f,
                reason = "Confirmed exam event."
            )
        }

        val engine = SmsReminderEngine(context, dbDao, countingAnalyzer)
        engine.clearDeduplicationCache()
        engine.setAutonomyLevel(SmsAutonomyLevel.APPROVAL_REQUIRED)

        // Place timestamp 10 seconds before a 15-minute bucket boundary, and redeliver 20 seconds later (next bucket!)
        val bucketMs = 15L * 60L * 1000L
        val boundary = ((System.currentTimeMillis() / bucketMs) + 1) * bucketMs
        val tsFirst = boundary - 10_000L
        val tsRetryNextBucket = boundary + 10_000L

        val firstOutcome = engine.processIncomingSms(
            sender = "VM-UNIVEX",
            body = "Final exam tomorrow at 9:30 AM in Hall B. Bring your admit card.",
            receivedEpochMs = tsFirst,
            messageId = "carrier-msg-1"
        )
        assertTrue("First actionable SMS must queue approval", firstOutcome is SmsProcessingOutcome.ApprovalQueued)
        assertEquals(1, aiCalls)

        val retryOutcome = engine.processIncomingSms(
            sender = "vm-univex",
            body = "Final   exam tomorrow at 9:30 AM in Hall B.   Bring your admit card.",
            receivedEpochMs = tsRetryNextBucket,
            messageId = "carrier-msg-2-different-id"
        )
        assertTrue("Redelivered SMS across 15m bucket boundary must deduplicate via SHA-256", retryOutcome is SmsProcessingOutcome.Deduplicated)
        assertEquals("Gemini must NOT be invoked for deduplicated SMS", 1, aiCalls)
        assertNotNull(engine.prefilterIncomingSms("VM-UNIVEX", "Final exam tomorrow at 9:30 AM in Hall B. Bring your admit card.", tsRetryNextBucket).also {
            assertFalse("Stage 1 prefilter must also reject already-processed hash", it.shouldRunStage2)
        })
    }

    private fun encodeBase64Url(plain: String): String {
        return Base64.encodeToString(
            plain.toByteArray(Charsets.UTF_8),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )
    }

    /**
     * Constructs a minimal valid 3GPP GSM SMS-DELIVER PDU (UCS-2 / 16-bit encoding) for Robolectric
     * multi-part SMS reassembly testing.
     */
    private fun buildGsmDeliverPdu(sender: String, body: String): ByteArray {
        val out = ArrayList<Byte>()
        // SMSC length = 0 (use default SMSC)
        out.add(0x00)
        // First octet: SMS-DELIVER (0x04)
        out.add(0x04)
        // Originating address (international numeric digits)
        val digits = sender.filter { it.isDigit() }
        out.add(digits.length.toByte())
        out.add(0x91.toByte()) // Type-of-address: International ISDN/telephone
        var i = 0
        while (i < digits.length) {
            val low = digits[i].digitToInt()
            val high = if (i + 1 < digits.length) digits[i + 1].digitToInt() else 0x0F
            out.add(((high shl 4) or low).toByte())
            i += 2
        }
        // Protocol identifier (TP-PID = 0x00)
        out.add(0x00)
        // Data coding scheme (TP-DCS = 0x08 -> UCS2 16-bit for exact ASCII/Unicode text)
        out.add(0x08)
        // Service center timestamp (7 semi-octet bytes: 26-11-24 10:30:00 +00)
        out.addAll(listOf(0x62, 0x11, 0x42, 0x01, 0x03, 0x00, 0x00).map { it.toByte() })
        // User data (UCS-2 big endian)
        val ucs2 = body.toByteArray(Charsets.UTF_16BE)
        out.add(ucs2.size.toByte())
        ucs2.forEach { out.add(it) }
        return out.toByteArray()
    }
}
