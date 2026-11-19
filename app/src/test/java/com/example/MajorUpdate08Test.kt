package com.example

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.thakku.assistant.background.BackgroundDiagnosticTracker
import com.thakku.assistant.background.BackgroundEventEngine
import com.thakku.assistant.background.BackgroundSourceIntegration
import com.thakku.assistant.background.KillSwitchManager
import com.thakku.assistant.data.local.ThakkuDatabase
import com.thakku.assistant.security.EvaluationResult
import com.thakku.assistant.security.SecureCredentialStore
import com.thakku.assistant.telegram.bot.*
import com.thakku.assistant.telegram.personal.PersonalAuthState
import com.thakku.assistant.telegram.personal.TdLibConfigState
import com.thakku.assistant.telegram.personal.TdLibInitStatus
import com.thakku.assistant.telegram.personal.TelegramPersonalManager
import com.thakku.assistant.wake.ChronosVoiceInteractionService
import com.thakku.assistant.wake.ChronosWakeForegroundService
import com.thakku.assistant.wake.WakeCapabilityInspector
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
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
class MajorUpdate08Test {

    private lateinit var context: Context
    private lateinit var db: ThakkuDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val activeNetwork = cm.activeNetwork ?: ShadowNetwork.newInstance(1001)
        val caps = ShadowNetworkCapabilities.newInstance()
        Shadows.shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        Shadows.shadowOf(cm).setNetworkCapabilities(activeNetwork, caps)
        KillSwitchManager.setKillSwitch(context, false)
        db = Room.inMemoryDatabaseBuilder(context, ThakkuDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun test01_SecureCredentialStore_ProtectsAndRedactsSecrets() {
        val store = SecureCredentialStore.getInstance(context)
        val sampleToken = "123456789:ABCDEFghijklmnopQRSTuvwxyz123456"
        store.putSecret(SecureCredentialStore.SECRET_TELEGRAM_BOT_TOKEN, sampleToken)
        assertEquals(sampleToken, store.getSecret(SecureCredentialStore.SECRET_TELEGRAM_BOT_TOKEN))

        // Diagnostics must redact bot tokens and 32-char hex API hashes
        val tracker = BackgroundDiagnosticTracker.getInstance(context)
        val fakeHash = "0123456789abcdef0123456789abcdef"
        tracker.recordProcessingError("Auth failed token=$sampleToken hash=$fakeHash")
        val logged = tracker.state.value.lastProcessingError
        assertFalse("Token must be redacted in diagnostics", logged.contains(sampleToken))
        assertFalse("API hash must be redacted in diagnostics", logged.contains(fakeHash))
        assertTrue(logged.contains("[REDACTED_TOKEN]"))
        assertTrue(logged.contains("[REDACTED_HASH]"))

        store.removeSecret(SecureCredentialStore.SECRET_TELEGRAM_BOT_TOKEN)
        assertNull(store.getSecret(SecureCredentialStore.SECRET_TELEGRAM_BOT_TOKEN))
    }

    @Test
    fun test02_TelegramBotManager_LegacyTokenMigrationAndWebhookConflictRecovery() = runBlocking {
        // Clear any pre-existing token in secure store
        val store = SecureCredentialStore.getInstance(context)
        store.removeSecret(SecureCredentialStore.SECRET_TELEGRAM_BOT_TOKEN)

        // Simulate legacy plaintext token stored prior to Major Update 08
        val botPrefs = context.getSharedPreferences("chronos_tg_bot_prefs", Context.MODE_PRIVATE)
        val token = "987654321:ValidTestTokenWithSufficientLengthABC"
        botPrefs.edit().putString("tg_bot_token", token).putBoolean("tg_bot_paused", false).apply()

        var webhookActiveOnServer = true
        val fakeClient = object : TelegramBotApiClient() {
            override suspend fun getMe(token: String): Result<TgUser> {
                return Result.success(TgUser(id = 987654321L, isBot = true, firstName = "ChronosTest", username = "chronos_test_bot"))
            }

            override suspend fun getWebhookInfo(token: String): Result<TgWebhookInfo> {
                return Result.success(
                    if (webhookActiveOnServer) TgWebhookInfo(url = "https://example.com/tg-hook", pendingUpdateCount = 2)
                    else TgWebhookInfo(url = "")
                )
            }

            override suspend fun deleteWebhook(token: String, dropPendingUpdates: Boolean): Result<Boolean> {
                webhookActiveOnServer = false
                return Result.success(true)
            }

            override suspend fun getUpdates(token: String, offset: Long, timeoutSec: Int): Result<List<TgUpdate>> {
                return Result.success(
                    listOf(
                        TgUpdate(
                            updateId = 500L,
                            message = TgMessage(
                                messageId = 10L,
                                from = TgUser(id = 42L, isBot = false, firstName = "Aarav"),
                                chat = TgChat(id = 42L, type = "private", firstName = "Aarav"),
                                date = System.currentTimeMillis() / 1000L,
                                text = "Hello Chronos Bot!"
                            )
                        )
                    )
                )
            }
        }

        val manager = TelegramBotManager(context, db.thakkuDao(), fakeClient)
        // Legacy plaintext key must have been migrated to SecureCredentialStore and purged from SharedPreferences
        assertNull("Plaintext token must be removed from SharedPreferences", botPrefs.getString("tg_bot_token", null))
        assertEquals(token, manager.getSavedToken())

        // Connecting while server reports an active webhook must enter WEBHOOK_ACTIVE (preventing HTTP 409)
        val connectRes = manager.validateAndConnect(token, startPolling = false)
        assertTrue("Expected connectRes success but failed: ${connectRes.exceptionOrNull()?.message}", connectRes.isSuccess)
        assertEquals(BotConnectionState.WEBHOOK_ACTIVE, manager.connectionState.value)

        // Clearing webhook switches cleanly to CONNECTED & allows catch-up sync
        val clearRes = manager.clearWebhookAndEnablePolling()
        assertTrue("Expected clearRes success but failed: ${clearRes.exceptionOrNull()?.message}", clearRes.isSuccess)
        assertEquals(BotConnectionState.CONNECTED, manager.connectionState.value)

        // Pause polling before bounded one-shot sync test
        manager.pause()
        assertEquals(BotConnectionState.PAUSED, manager.connectionState.value)
        botPrefs.edit().putBoolean("tg_bot_paused", false).apply()

        val syncRes = manager.syncPendingUpdatesOnce()
        assertTrue("Expected syncRes success but failed: ${syncRes.exceptionOrNull()?.message}", syncRes.isSuccess)
        assertEquals(1, syncRes.getOrNull())
        val savedChat = db.thakkuDao().getTelegramBotChat("42")
        assertNotNull("New bot chat must be persisted for user review", savedChat)
        assertFalse("New discovered chat must NOT be pre-authorized by default", savedChat!!.isAuthorized)
        manager.pause()
    }

    @Test
    fun test03_TelegramPersonalManager_StrictPhoneValidationAndNoFakeCodeDelivery() = runBlocking {
        val store = SecureCredentialStore.getInstance(context)
        store.removeSecret(SecureCredentialStore.SECRET_TELEGRAM_API_ID)
        store.removeSecret(SecureCredentialStore.SECRET_TELEGRAM_API_HASH)

        // Verify BuildConfig does NOT expose TELEGRAM_API_ID or TELEGRAM_API_HASH
        val buildConfigFields = BuildConfig::class.java.fields.map { it.name }.toSet()
        assertFalse("TELEGRAM_API_ID must not exist in BuildConfig", buildConfigFields.contains("TELEGRAM_API_ID"))
        assertFalse("TELEGRAM_API_HASH must not exist in BuildConfig", buildConfigFields.contains("TELEGRAM_API_HASH"))

        val manager = TelegramPersonalManager(context, db.thakkuDao())
        assertFalse(manager.hasSavedTdLibCredentials())
        assertEquals(TdLibConfigState.CREDENTIALS_NOT_CONFIGURED, manager.authDiagnostics.value.configState)

        // 1-3. Empty, invalid API ID, and invalid API Hash must fail validation cleanly
        assertTrue(manager.saveTdLibCredentials("", "").isFailure)
        assertTrue(manager.saveTdLibCredentials("903354:BotTokenNotApiId", "0123456789abcdef0123456789abcdef").isFailure)
        assertTrue(manager.saveTdLibCredentials("12345678", "short-hash").isFailure)
        assertFalse(manager.hasSavedTdLibCredentials())

        // 4. Save valid credentials locally in encrypted vault
        val sampleApiId = "24681357"
        val sampleApiHash = "0123456789abcdef0123456789abcdef"
        val saveRes = manager.saveTdLibCredentials(sampleApiId, sampleApiHash)
        assertTrue("Valid API ID & hash should save locally", saveRes.isSuccess)
        assertTrue(manager.hasSavedTdLibCredentials())
        assertEquals(TdLibConfigState.CREDENTIALS_SAVED, manager.authDiagnostics.value.configState)

        // Ensure credentials are NOT stored in plaintext SharedPreferences or leaked in diagnostics
        val personalPrefs = context.getSharedPreferences("chronos_tg_personal_prefs", Context.MODE_PRIVATE)
        assertFalse(personalPrefs.all.values.any { it.toString().contains(sampleApiHash) })
        val diagState = BackgroundDiagnosticTracker.getInstance(context).state.value
        assertFalse(diagState.tdlibLastError.contains(sampleApiHash))
        assertFalse(diagState.recentEvents.any { it.summary.contains(sampleApiHash) || it.summary.contains(sampleApiId) })

        // 5-6. Simulate app close & reopen: new manager instance retains saved encrypted credentials
        val reopenedManager = TelegramPersonalManager(context, db.thakkuDao())
        assertTrue(reopenedManager.hasSavedTdLibCredentials())
        assertTrue(reopenedManager.authDiagnostics.value.apiIdConfigured)
        assertTrue(reopenedManager.authDiagnostics.value.apiHashConfigured)
        assertEquals(TdLibConfigState.CREDENTIALS_SAVED, reopenedManager.authDiagnostics.value.configState)

        // 7. Test TDLib configuration honestly reports TDLIB_INIT_FAILED when native libtdjni.so is absent
        val testRes = reopenedManager.testTdLibConfiguration()
        assertTrue("testTdLibConfiguration must fail honestly without libtdjni.so", testRes.isFailure)
        assertEquals(TdLibConfigState.TDLIB_INIT_FAILED, reopenedManager.authDiagnostics.value.configState)
        assertEquals(TdLibInitStatus.NATIVE_MISSING, reopenedManager.authDiagnostics.value.tdlibInitStatus)

        // Invalid phone formats must fail validation BEFORE touching TDLib
        assertTrue(reopenedManager.validateInternationalPhone("9876543210").isFailure)
        assertTrue(reopenedManager.validateInternationalPhone("+911234567890").isFailure) // does not start with 6..9
        assertTrue(reopenedManager.validateInternationalPhone("+9198765432").isFailure) // only 8 digits after +91
        assertTrue(reopenedManager.validateInternationalPhone("+919876543210").isSuccess)
        assertTrue(reopenedManager.validateInternationalPhone("+14155552671").isSuccess)

        // When TDLib native library is absent, sendPhoneNumber MUST fail honestly without faking WAIT_CODE
        val sendRes = reopenedManager.sendPhoneNumber("+919876543210")
        assertTrue("sendPhoneNumber must fail when TDLib binaries are absent", sendRes.isFailure)
        assertEquals(PersonalAuthState.BLOCKED_MISSING_PREREQUISITES, reopenedManager.authState.value)
        assertEquals(TdLibInitStatus.NATIVE_MISSING, reopenedManager.authDiagnostics.value.tdlibInitStatus)
        assertNotEquals(PersonalAuthState.WAIT_CODE, reopenedManager.authState.value)
        assertNotEquals(PersonalAuthState.AUTHORIZED, reopenedManager.authState.value)

        // Optional notification fallback toggle is strictly separate from TDLib
        reopenedManager.setNotificationFallbackEnabled(true)
        assertTrue(reopenedManager.notificationFallbackEnabled.value)
        reopenedManager.setNotificationFallbackEnabled(false)
        assertFalse(reopenedManager.notificationFallbackEnabled.value)

        // 9-10. Clear Credentials removes API ID, API Hash, and keys completely
        val clearCredsRes = reopenedManager.clearTdLibCredentials()
        assertTrue(clearCredsRes.isSuccess)
        assertFalse(reopenedManager.hasSavedTdLibCredentials())
        assertEquals(TdLibConfigState.CREDENTIALS_NOT_CONFIGURED, reopenedManager.authDiagnostics.value.configState)
        assertNull(store.getSecret(SecureCredentialStore.SECRET_TELEGRAM_API_ID))
        assertNull(store.getSecret(SecureCredentialStore.SECRET_TELEGRAM_API_HASH))

        // Logout clears session state cleanly
        val logoutRes = reopenedManager.logOut()
        assertTrue(logoutRes.isSuccess)
        assertEquals(PersonalAuthState.UNAUTHORIZED, reopenedManager.authState.value)
    }

    @Test
    fun test04_BackgroundEventEngine_EnforcesKillSwitchAuthorizationAndApprovalGates() = runBlocking {
        val engine = BackgroundEventEngine.getInstance(context)

        // 1. Unauthorized contact/chat is blocked
        val unauth = engine.evaluateOutboundDispatch(
            sourceIntegration = BackgroundSourceIntegration.WHATSAPP,
            sourceAccount = "Listener",
            chatOrContactId = "unknown",
            eventId = "ev-1",
            targetDisplay = "Unknown",
            isChatOrContactAuthorized = false,
            isPreAuthorizedAutoReply = true,
            isPausedOrOwnerBusy = false,
            sanitizedSummary = "Test reply",
            payloadJson = "{}"
        )
        assertTrue(unauth is EvaluationResult.Blocked)

        // 2. Authorized chat without auto-reply pre-authorization requires human approval
        val approvalReq = engine.evaluateOutboundDispatch(
            sourceIntegration = BackgroundSourceIntegration.TELEGRAM_BOT,
            sourceAccount = "@chronos_bot",
            chatOrContactId = "42",
            eventId = "ev-2",
            targetDisplay = "Aarav",
            isChatOrContactAuthorized = true,
            isPreAuthorizedAutoReply = false,
            isPausedOrOwnerBusy = false,
            sanitizedSummary = "Draft reply",
            payloadJson = "{}"
        )
        assertTrue(approvalReq is EvaluationResult.RequiresApproval)

        // 3. Authorized + pre-authorized + not paused -> Allowed
        val allowed = engine.evaluateOutboundDispatch(
            sourceIntegration = BackgroundSourceIntegration.TELEGRAM_BOT,
            sourceAccount = "@chronos_bot",
            chatOrContactId = "42",
            eventId = "ev-3",
            targetDisplay = "Aarav",
            isChatOrContactAuthorized = true,
            isPreAuthorizedAutoReply = true,
            isPausedOrOwnerBusy = false,
            sanitizedSummary = "Auto reply",
            payloadJson = "{}"
        )
        assertTrue(allowed is EvaluationResult.Allowed)

        // 4. Master Kill Switch blocks even authorized dispatch
        KillSwitchManager.setKillSwitch(context, true)
        val killed = engine.evaluateOutboundDispatch(
            sourceIntegration = BackgroundSourceIntegration.TELEGRAM_BOT,
            sourceAccount = "@chronos_bot",
            chatOrContactId = "42",
            eventId = "ev-4",
            targetDisplay = "Aarav",
            isChatOrContactAuthorized = true,
            isPreAuthorizedAutoReply = true,
            isPausedOrOwnerBusy = false,
            sanitizedSummary = "Auto reply",
            payloadJson = "{}"
        )
        assertTrue(killed is EvaluationResult.Blocked)
        KillSwitchManager.setKillSwitch(context, false)
    }

    @Test
    fun test05_WakeEngine_PhraseMatchingAndManifestDeclarations() {
        val m1 = ChronosWakeForegroundService.matchChronosWakePhrase("Chronos")
        assertTrue(m1.matched)
        assertNull(m1.trailingCommand)

        val m2 = ChronosWakeForegroundService.matchChronosWakePhrase("Hey Chronos set an alarm for 7 am")
        assertTrue(m2.matched)
        assertEquals("set an alarm for 7 am", m2.trailingCommand)

        val m3 = ChronosWakeForegroundService.matchChronosWakePhrase("What is the weather in Tokyo")
        assertFalse(m3.matched)

        // Verify WakeCapabilityInspector runs safely on SDK 36
        val snap = WakeCapabilityInspector.inspect(context)
        assertNotNull(snap.hardwareHotwordStatus)

        // Verify Manifest service declarations for Android 16 compliance
        val pm = context.packageManager
        val wakeServiceInfo = pm.getServiceInfo(
            ComponentName(context, ChronosWakeForegroundService::class.java),
            PackageManager.GET_META_DATA
        )
        assertFalse("Wake FGS must not be exported", wakeServiceInfo.exported)
        assertEquals(
            "Wake FGS must declare foregroundServiceType=microphone",
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
            wakeServiceInfo.foregroundServiceType and ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        )

        val voiceServiceInfo = pm.getServiceInfo(
            ComponentName(context, ChronosVoiceInteractionService::class.java),
            PackageManager.GET_META_DATA
        )
        assertEquals("android.permission.BIND_VOICE_INTERACTION", voiceServiceInfo.permission)
    }
}
