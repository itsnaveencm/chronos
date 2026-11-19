package com.example

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Base64
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.thakku.assistant.agent.SmsActionableAnalysis
import com.thakku.assistant.background.KillSwitchManager
import com.thakku.assistant.data.local.ThakkuDatabase
import com.thakku.assistant.gmail.GmailApiClient
import com.thakku.assistant.gmail.GmailAuthExpiredException
import com.thakku.assistant.gmail.GmailAuthStatus
import com.thakku.assistant.gmail.GmailIntegrationManager
import com.thakku.assistant.gmail.GmailMimeParser
import com.thakku.assistant.gmail.GmailProfileInfo
import com.thakku.assistant.gmail.GmailTokenFetchResult
import com.thakku.assistant.gmail.GmailTokenProvider
import com.thakku.assistant.memory.HybridMemoryManager
import com.thakku.assistant.memory.MemoryBoundary
import com.thakku.assistant.memory.MemoryCategory
import com.thakku.assistant.schedule.ScheduleManager
import com.thakku.assistant.security.SecureCredentialStore
import com.thakku.assistant.sms.ChronosSmsReceiver
import com.thakku.assistant.sms.SmsAutonomyLevel
import com.thakku.assistant.sms.SmsProcessingOutcome
import com.thakku.assistant.sms.SmsReminderEngine
import com.thakku.assistant.sms.SmsSpamFilter
import com.thakku.assistant.telegram.bot.TelegramBotApiClient
import com.thakku.assistant.telegram.bot.TelegramBotManager
import com.thakku.assistant.workspace.GmailItem
import kotlinx.coroutines.runBlocking
import org.drinkless.tdlib.TdApi
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
class MajorUpdate07Test {

    private lateinit var context: Context
    private lateinit var inMemoryDb: ThakkuDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val activeNetwork = cm.activeNetwork ?: ShadowNetwork.newInstance(2007)
        val caps = ShadowNetworkCapabilities.newInstance()
        Shadows.shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        Shadows.shadowOf(cm).setNetworkCapabilities(activeNetwork, caps)
        KillSwitchManager.setKillSwitch(context, false)
        inMemoryDb = Room.inMemoryDatabaseBuilder(context, ThakkuDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        inMemoryDb.close()
    }

    @Test
    fun test01_ModuleA_TdLibClasspath_BotCommandRouting_AndMemoryBoundaryIsolation() = runBlocking {
        // 1. Verify official TDLib classes are packaged on classpath (without forcing native load on x86_64 JVM)
        val clientClass = Class.forName("org.drinkless.tdlib.Client", false, javaClass.classLoader)
        assertNotNull("org.drinkless.tdlib.Client must be packaged in build", clientClass)

        val tdParams = TdApi.SetTdlibParameters(
            false,
            "/tmp/tdlib_db",
            "/tmp/tdlib_files",
            ByteArray(16) { 7 },
            false,
            false,
            false,
            false,
            123456,
            "0123456789abcdef0123456789abcdef",
            "en",
            "CMF Phone 1",
            "Android 16",
            "1.0"
        )
        assertEquals(123456, tdParams.apiId)
        assertEquals("CMF Phone 1", tdParams.deviceModel)

        // 2. Verify Telegram Bot command routing (/start, /help, /status, /ping)
        val botManager = TelegramBotManager(context, inMemoryDb.thakkuDao(), TelegramBotApiClient())
        val startReply = botManager.routeBotCommand("/start", "Owner")
        assertNotNull(startReply)
        assertTrue(startReply!!.contains("CHRONOS", ignoreCase = true))

        val helpReply = botManager.routeBotCommand("/help@chronos_bot", "Owner")
        assertNotNull(helpReply)
        assertTrue(helpReply!!.contains("/status"))

        val statusReply = botManager.routeBotCommand("/status", "Owner")
        assertNotNull(statusReply)
        assertTrue(statusReply!!.contains("TELEGRAM_BOT", ignoreCase = true))

        val pingReply = botManager.routeBotCommand("/ping", "Owner")
        assertNotNull(pingReply)
        assertTrue(pingReply!!.contains("Pong", ignoreCase = true))

        assertNull("Ordinary chat text must not be intercepted as a slash command", botManager.routeBotCommand("Schedule my dentist visit", "Owner"))

        // 3. Verify strict privacy boundary isolation: LOCAL_ONLY Gmail/SMS memories MUST NEVER leak to Telegram/WhatsApp
        val memoryManager = HybridMemoryManager(context, inMemoryDb.thakkuDao())
        val localInsert = memoryManager.recordMemory(
            content = "Owner Gmail unread summary: Registrar Office — Final Exam Timetable published for Semester 6",
            category = MemoryCategory.INTEGRATION_CONTEXT,
            sourceContext = "Gmail Read-Only Sync",
            contextBoundary = MemoryBoundary.LOCAL_ONLY,
            sourceId = "gmail_owner_local"
        )
        assertTrue("LOCAL_ONLY memory must be recorded", localInsert.isSuccess)

        val botMemories = memoryManager.retrieveRelevantMemories(
            query = "Final Exam Timetable Registrar",
            contextBoundary = MemoryBoundary.TELEGRAM_BOT,
            sourceId = "chat_99"
        )
        val personalMemories = memoryManager.retrieveRelevantMemories(
            query = "Final Exam Timetable Registrar",
            contextBoundary = MemoryBoundary.TELEGRAM_USER,
            sourceId = "chat_99"
        )
        val whatsappMemories = memoryManager.retrieveRelevantMemories(
            query = "Final Exam Timetable Registrar",
            contextBoundary = MemoryBoundary.WHATSAPP,
            sourceId = "contact_99"
        )
        assertTrue("TELEGRAM_BOT must NEVER retrieve LOCAL_ONLY Gmail memory", botMemories.isEmpty())
        assertTrue("TELEGRAM_USER must NEVER retrieve LOCAL_ONLY Gmail memory", personalMemories.isEmpty())
        assertTrue("WHATSAPP must NEVER retrieve LOCAL_ONLY Gmail memory", whatsappMemories.isEmpty())

        val ownerLocalMemories = memoryManager.retrieveRelevantMemories(
            query = "Final Exam Timetable Registrar",
            contextBoundary = MemoryBoundary.LOCAL_ONLY
        )
        assertEquals("Owner LOCAL_ONLY boundary must retrieve its own Gmail memory", 1, ownerLocalMemories.size)
    }

    @Test
    fun test02_ModuleB_GmailMimeParser_AndOAuth401SilentRefresh() = runBlocking {
        // 1a. Multipart/alternative MIME message: text/plain preferred over text/html
        val plainText = "Hello Owner,\nYour Distributed Systems midterm is tomorrow at 10:00 AM in Hall 4."
        val htmlText = "<html><body><p>HTML duplicate that should not win when plain exists.</p></body></html>"
        val multipartAlternativeJson = JSONObject().apply {
            put("id", "msg_alt_001")
            put("threadId", "thr_alt_001")
            put("snippet", "Hello Owner, Your Distributed Systems midterm...")
            put("internalDate", System.currentTimeMillis().toString())
            put("labelIds", JSONArray(listOf("INBOX", "UNREAD")))
            put("payload", JSONObject().apply {
                put("mimeType", "multipart/alternative")
                put("headers", JSONArray().apply {
                    put(JSONObject().put("name", "From").put("value", "\"Prof. Nair\" <nair@university.edu>"))
                    put(JSONObject().put("name", "Subject").put("value", "Midterm Hall Allocation"))
                    put(JSONObject().put("name", "Date").put("value", "Thu, 19 Nov 2026 09:00:00 +0530"))
                })
                put("parts", JSONArray().apply {
                    put(JSONObject().apply {
                        put("mimeType", "text/plain")
                        put("body", JSONObject().put("data", encodeBase64Url(plainText)))
                    })
                    put(JSONObject().apply {
                        put("mimeType", "text/html")
                        put("body", JSONObject().put("data", encodeBase64Url(htmlText)))
                    })
                })
            })
        }

        val parsedAlt = GmailMimeParser.parseMessage(multipartAlternativeJson)
        assertEquals("msg_alt_001", parsedAlt.id)
        assertEquals("thr_alt_001", parsedAlt.threadId)
        assertEquals("Prof. Nair", parsedAlt.sender)
        assertEquals("nair@university.edu", parsedAlt.senderEmail)
        assertEquals("Midterm Hall Allocation", parsedAlt.subject)
        assertTrue(parsedAlt.isUnread)
        assertEquals(plainText, parsedAlt.body)

        // 1b. Nested multipart/mixed with HTML-only body -> stripped cleanly with zero raw tags/scripts/styles
        val rawHtmlOnly = """
            <html>
              <head><style>.hidden { color: red; }</style><script>alert('xss');</script></head>
              <body>
                <div>Flight 6E-204 &amp; Boarding Pass</div>
                <p>Gate closes at 5:45 AM.<br/>Don&#39;t forget your ID.</p>
              </body>
            </html>
        """.trimIndent()
        val htmlOnlyJson = JSONObject().apply {
            put("id", "msg_html_002")
            put("threadId", "thr_html_002")
            put("snippet", "Flight 6E-204")
            put("internalDate", System.currentTimeMillis().toString())
            put("labelIds", JSONArray(listOf("INBOX")))
            put("payload", JSONObject().apply {
                put("mimeType", "multipart/mixed")
                put("headers", JSONArray().apply {
                    put(JSONObject().put("name", "From").put("value", "IndiGo Airlines <alerts@goindigo.in>"))
                    put(JSONObject().put("name", "Subject").put("value", "Boarding Pass Ready"))
                })
                put("parts", JSONArray().apply {
                    put(JSONObject().apply {
                        put("mimeType", "text/html")
                        put("body", JSONObject().put("data", encodeBase64Url(rawHtmlOnly)))
                    })
                })
            })
        }

        val parsedHtml = GmailMimeParser.parseMessage(htmlOnlyJson)
        assertFalse(parsedHtml.isUnread)
        assertTrue(parsedHtml.body.contains("Flight 6E-204 & Boarding Pass"))
        assertTrue(parsedHtml.body.contains("Don't forget your ID."))
        assertFalse("Style block must be stripped", parsedHtml.body.contains(".hidden"))
        assertFalse("Script block must be stripped", parsedHtml.body.contains("alert("))
        assertFalse("HTML tags must be stripped", parsedHtml.body.contains("<div>"))

        // 2. Verify GmailIntegrationManager silent OAuth refresh on HTTP 401
        val store = SecureCredentialStore.getInstance(context)
        store.putSecret(SecureCredentialStore.SECRET_GMAIL_ACCESS_TOKEN, "expired_token_v1")
        store.putSecret(
            SecureCredentialStore.SECRET_GMAIL_TOKEN_EXPIRY,
            (System.currentTimeMillis() + 600_000L).toString()
        )

        var refreshInvocations = 0
        val fakeTokenProvider = object : GmailTokenProvider {
            override suspend fun requestAccessToken(): GmailTokenFetchResult {
                refreshInvocations++
                return GmailTokenFetchResult.AccessToken(
                    token = "fresh_token_v2",
                    expiresAtMs = System.currentTimeMillis() + 3_000_000L
                )
            }

            override fun extractTokenFromActivityResult(data: Intent?): Result<String> {
                return Result.success("fresh_token_v2")
            }
        }

        val fakeApiClient = object : GmailApiClient() {
            override suspend fun fetchProfile(accessToken: String): Result<GmailProfileInfo> {
                return if (accessToken == "expired_token_v1") {
                    Result.failure(GmailAuthExpiredException("HTTP 401"))
                } else {
                    Result.success(GmailProfileInfo("owner@gmail.com", 42, 18))
                }
            }

            override suspend fun listMessageIds(
                accessToken: String,
                maxResults: Int,
                query: String?
            ): Result<List<String>> {
                return if (accessToken == "fresh_token_v2") {
                    Result.success(listOf("msg_alt_001"))
                } else {
                    Result.failure(GmailAuthExpiredException("HTTP 401"))
                }
            }

            override suspend fun fetchMessageFull(accessToken: String, messageId: String): Result<GmailItem> {
                return Result.success(parsedAlt)
            }
        }

        val gmailManager = GmailIntegrationManager(context, fakeApiClient, fakeTokenProvider)
        val syncResult = gmailManager.fetchInboxMessages(maxResults = 10)
        assertTrue("Sync must recover seamlessly after HTTP 401 silent refresh", syncResult.isSuccess)
        assertEquals(1, refreshInvocations)
        assertEquals(GmailAuthStatus.TOKEN_VALID, gmailManager.authStatus.value)
        assertEquals("owner@gmail.com", gmailManager.accountEmail.value)
        assertEquals(1, gmailManager.emails.value.size)
        assertEquals("fresh_token_v2", store.getSecret(SecureCredentialStore.SECRET_GMAIL_ACCESS_TOKEN))

        // Verify owner-local Gmail summary context works
        val ownerCtx = gmailManager.buildOwnerLocalGmailContext()
        assertTrue(ownerCtx.contains("Midterm Hall Allocation"))

        gmailManager.disconnect()
        assertEquals(GmailAuthStatus.DISCONNECTED, gmailManager.authStatus.value)
        assertNull(store.getSecret(SecureCredentialStore.SECRET_GMAIL_ACCESS_TOKEN))
    }

    @Test
    fun test03_ModuleC_SmsSpamFilter_AndStrictlyReadOnlyManifestPolicy() {
        // 1. OTPs, promotional spam, and routine bank alerts MUST be blocked locally
        assertFalse(SmsSpamFilter.evaluate("VK-HDFCBK", "Your OTP is 482910. Do not share this code with anyone.").shouldProcessWithAi)
        assertFalse(SmsSpamFilter.evaluate("AD-SHOPPR", "Mega sale! Flat 50% OFF cashback offer. Shop now before midnight!").shouldProcessWithAi)
        assertFalse(SmsSpamFilter.evaluate("AX-ICICIB", "Acct XX1234 debited for Rs 250.00 via UPI ref 99812345. Avl Bal Rs 14200.").shouldProcessWithAi)
        assertFalse(SmsSpamFilter.evaluate("JM-JIOINF", "You have consumed 90% daily data quota. Recharge now for uninterrupted speed.").shouldProcessWithAi)

        // 2. Actionable academic/travel/medical events MUST pass local filter
        assertTrue(SmsSpamFilter.evaluate("VM-UNIVEX", "Final exam tomorrow at 9:30 AM in Hall B. Bring your hall ticket.").shouldProcessWithAi)
        assertTrue(SmsSpamFilter.evaluate("AD-INDIGO", "Flight 6E-204 departure tomorrow 6:15 AM from Terminal 2. Boarding starts 5:30 AM.").shouldProcessWithAi)
        assertTrue(SmsSpamFilter.evaluate("VM-CLINIC", "Doctor appointment confirmed at 4:00 PM tomorrow with Dr. Menon.").shouldProcessWithAi)

        // 3. Manifest policy verification: RECEIVE_SMS + READ_SMS + ChronosSmsReceiver declared, SEND_SMS STRICTLY FORBIDDEN
        val pm = context.packageManager
        val pkgInfo = pm.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS or PackageManager.GET_RECEIVERS
        )
        val requestedPermissions = pkgInfo.requestedPermissions?.toSet().orEmpty()
        assertTrue("Manifest must declare RECEIVE_SMS", requestedPermissions.contains(Manifest.permission.RECEIVE_SMS))
        assertTrue("Manifest must declare READ_SMS", requestedPermissions.contains(Manifest.permission.READ_SMS))
        assertFalse("Manifest MUST NEVER declare SEND_SMS", requestedPermissions.contains(Manifest.permission.SEND_SMS))

        val receiverInfo = pm.getReceiverInfo(
            ComponentName(context, ChronosSmsReceiver::class.java),
            PackageManager.GET_META_DATA
        )
        assertEquals("android.permission.BROADCAST_SMS", receiverInfo.permission)
        assertTrue("ChronosSmsReceiver must be exported to receive system SMS_RECEIVED broadcasts", receiverInfo.exported)
    }

    @Test
    fun test04_ModuleC_SmsDeduplication_SelectiveAutonomy_AndScheduleManagerIntegration() = runBlocking {
        val dbDao = ThakkuDatabase.getDatabase(context).thakkuDao()
        val fixedNow = System.currentTimeMillis()
        val fakeAnalyzer: suspend (String, String, Long) -> SmsActionableAnalysis = { _, body, _ ->
            if (body.contains("Flight", ignoreCase = true)) {
                SmsActionableAnalysis(
                    isActionable = true,
                    category = "TRAVEL",
                    eventTitle = "Flight 6E-204 Departure",
                    eventDescription = body,
                    hour = 6,
                    minute = 15,
                    targetDateEpochMs = fixedNow + 86_400_000L,
                    confidence = 0.94f,
                    reason = "Confirmed flight departure time detected."
                )
            } else {
                SmsActionableAnalysis(
                    isActionable = true,
                    category = "EXAM",
                    eventTitle = "Final Exam Hall B",
                    eventDescription = body,
                    hour = 9,
                    minute = 30,
                    targetDateEpochMs = fixedNow + 86_400_000L,
                    confidence = 0.96f,
                    reason = "Confirmed exam schedule detected."
                )
            }
        }

        val engine = SmsReminderEngine(context, dbDao, fakeAnalyzer)
        engine.clearDeduplicationCache()

        // 1. Default mode: APPROVAL_REQUIRED -> queues ApprovalEntity
        engine.setAutonomyLevel(SmsAutonomyLevel.APPROVAL_REQUIRED)
        val examBody = "Final exam tomorrow at 9:30 AM in Hall B. Bring your hall ticket."
        val outcome1 = engine.processIncomingSms(
            sender = "VM-UNIVEX",
            body = examBody,
            receivedEpochMs = fixedNow,
            messageId = "sms-exam-001"
        )
        assertTrue("Expected ApprovalQueued but got $outcome1", outcome1 is SmsProcessingOutcome.ApprovalQueued)
        val queuedApprovalId = (outcome1 as SmsProcessingOutcome.ApprovalQueued).approvalId

        // 2. Duplicate delivery of the exact same SMS MUST be deduplicated cleanly
        val dupOutcome = engine.processIncomingSms(
            sender = "VM-UNIVEX",
            body = examBody,
            receivedEpochMs = fixedNow + 1500L,
            messageId = "sms-exam-001"
        )
        assertTrue("Duplicate SMS must be deduplicated, got $dupOutcome", dupOutcome is SmsProcessingOutcome.Deduplicated)

        // 3. Approving the queued SMS reminder creates a real ScheduleEntity via Major Update 05 ScheduleManager
        val pendingApprovals = dbDao.getPendingApprovals()
        val approvalEntity = pendingApprovals.firstOrNull { it.id == queuedApprovalId }
        assertNotNull("Queued SMS approval card must be persisted in Room", approvalEntity)
        assertEquals(SmsReminderEngine.TOOL_SMS_SCHEDULE_REMINDER, approvalEntity!!.toolName)

        val execRes = engine.executeApprovedSmsReminder(approvalEntity.payloadJson)
        assertTrue("Executing approved SMS reminder must succeed: ${execRes.exceptionOrNull()?.message}", execRes.isSuccess)

        val schedulesAfterApproval = dbDao.getAllSchedules()
        val examSchedule = schedulesAfterApproval.firstOrNull { it.title == "Final Exam Hall B" }
        assertNotNull("Major Update 05 ScheduleManager must store approved SMS schedule", examSchedule)
        assertEquals(9, examSchedule!!.hour)
        assertEquals(30, examSchedule.minute)
        assertEquals(ScheduleManager.DEST_CHRONOS_ALARM, examSchedule.destinationType)
        assertEquals(ScheduleManager.STATUS_USER_CONFIRMED, examSchedule.status)

        // 4. AUTO_SCHEDULE mode: flight departure SMS directly creates a confirmed ScheduleEntity
        engine.setAutonomyLevel(SmsAutonomyLevel.AUTO_SCHEDULE)
        val flightBody = "Flight 6E-204 departure tomorrow 6:15 AM from Terminal 2."
        val autoOutcome = engine.processIncomingSms(
            sender = "AD-INDIGO",
            body = flightBody,
            receivedEpochMs = fixedNow + 5000L,
            messageId = "sms-flight-002"
        )
        assertTrue("Expected AutoScheduled in AUTO_SCHEDULE mode, got $autoOutcome", autoOutcome is SmsProcessingOutcome.AutoScheduled)
        val createdScheduleId = (autoOutcome as SmsProcessingOutcome.AutoScheduled).scheduleId

        val flightSchedule = dbDao.getAllSchedules().firstOrNull { it.id == createdScheduleId }
        assertNotNull("Auto-scheduled flight reminder must exist in ScheduleManager Room table", flightSchedule)
        assertEquals("Flight 6E-204 Departure", flightSchedule!!.title)
        assertEquals(6, flightSchedule.hour)
        assertEquals(15, flightSchedule.minute)
    }

    private fun encodeBase64Url(plain: String): String {
        return Base64.encodeToString(
            plain.toByteArray(Charsets.UTF_8),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )
    }
}
