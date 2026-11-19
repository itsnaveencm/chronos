package com.thakku.assistant.telegram.personal

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.util.Log
import com.thakku.assistant.agent.GeminiAssistantService
import com.thakku.assistant.background.BackgroundDiagnosticTracker
import com.thakku.assistant.background.BackgroundEventEngine
import com.thakku.assistant.background.BackgroundEventStatus
import com.thakku.assistant.background.BackgroundSourceIntegration
import com.thakku.assistant.background.KillSwitchManager
import com.thakku.assistant.data.local.*
import com.thakku.assistant.memory.HybridMemoryManager
import com.thakku.assistant.memory.MemoryBoundary
import com.thakku.assistant.memory.MemoryCategory
import com.thakku.assistant.notifications.TaskNotificationManager
import com.thakku.assistant.security.CentralPermissionEngine
import com.thakku.assistant.security.EvaluationResult
import com.thakku.assistant.security.SecureCredentialStore
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume

private const val TAG = "TelegramPersonalManager"
private const val PREFS_NAME = "chronos_tg_personal_prefs"
private const val KEY_AUTH_STATE = "personal_auth_state"
private const val KEY_USER_PHONE = "personal_phone"
private const val KEY_USER_NAME = "personal_name"
private const val KEY_USER_USERNAME = "personal_username"
private const val KEY_USER_ID = "personal_user_id"
private const val KEY_NOTIFICATION_FALLBACK_ENABLED = "personal_notification_fallback_enabled"

enum class PersonalAuthState {
    UNAUTHORIZED,
    WAIT_TDLIB_PARAMETERS,
    WAIT_PHONE_NUMBER,
    WAIT_CODE,
    WAIT_EMAIL_ADDRESS,
    WAIT_EMAIL_CODE,
    WAIT_REGISTRATION,
    WAIT_PASSWORD,
    READY,
    AUTHORIZED, // Backward-compatible alias mapped with READY
    LOGGING_OUT,
    CLOSING,
    CLOSED,
    BLOCKED_MISSING_PREREQUISITES,
    ERROR
}

enum class TdLibInitStatus(val label: String) {
    NOT_INITIALIZED("Not Initialized"),
    NATIVE_MISSING("Native TDLib Binary Missing (libtdjni.so)"),
    API_CREDENTIALS_MISSING("In-App Telegram API ID / Hash Not Configured"),
    READY("TDLib Initialized & Ready"),
    ERROR("Initialization Error")
}

enum class TdLibConfigState(val label: String) {
    CREDENTIALS_NOT_CONFIGURED("Credentials Not Configured"),
    CREDENTIALS_SAVED("Credentials Saved"),
    TDLIB_INIT_SUCCESS("TDLib Initialisation Successful"),
    TDLIB_INIT_FAILED("TDLib Initialisation Failed"),
    AUTH_PENDING("Authentication Pending"),
    PERSONAL_CONNECTED("Personal Account Connected")
}

enum class AuthenticationCodeDeliveryType(val displayName: String) {
    NONE("Not Requested"),
    TELEGRAM_MESSAGE("Telegram Service Message (Check logged-in Telegram app)"),
    SMS("SMS Text Message"),
    CALL("Phone Call"),
    FLASH_CALL("Flash Call"),
    MISSED_CALL("Missed Call"),
    EMAIL_ADDRESS("Email Verification Code"),
    FRAGMENT("Fragment Anonymous Number"),
    FIREBASE_SMS_UNAVAILABLE("Firebase SMS (Official Client Only - Unavailable to 3rd Party)")
}

data class TdLibAuthDiagnostics(
    val configState: TdLibConfigState = TdLibConfigState.CREDENTIALS_NOT_CONFIGURED,
    val tdlibInitStatus: TdLibInitStatus = TdLibInitStatus.NOT_INITIALIZED,
    val nativeLibraryLoaded: Boolean = false,
    val tdlibClientClassPresent: Boolean = false,
    val apiIdConfigured: Boolean = false,
    val apiHashConfigured: Boolean = false,
    val keystoreBacked: Boolean = false,
    val supportedAbis: List<String> = emptyList(),
    val authState: PersonalAuthState = PersonalAuthState.UNAUTHORIZED,
    val phoneSubmissionStatus: String = "Not submitted",
    val codeDeliveryType: AuthenticationCodeDeliveryType = AuthenticationCodeDeliveryType.NONE,
    val maskedDestination: String = "",
    val retryTimeoutSeconds: Int = 0,
    val nextCodeType: String = "",
    val passwordHint: String = "",
    val phoneValidationError: String? = null,
    val lastConfigTestMessage: String? = null,
    val currentError: String? = null,
    val databaseEncryptionActive: Boolean = false
)

data class TelegramAccountProfile(
    val userId: String,
    val firstName: String,
    val lastName: String = "",
    val username: String? = null,
    val phoneNumber: String
)

/**
 * Personal Telegram Account Manager (Channel 2 — Real TDLib Client via org.drinkless.tdlib.Client
 * + libtdjni.so + Separate Optional Notification Fallback).
 *
 * Strictly NEVER fabricates login code delivery or authentication success.
 * Uses Android Keystore AES-256-GCM credentials (strictly separated from Bot API token).
 */
class TelegramPersonalManager(
    private val context: Context,
    private val dao: ThakkuDao = ThakkuDatabase.getDatabase(context).thakkuDao()
) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val credentialStore = SecureCredentialStore.getInstance(context)
    private val diagnosticsTracker = BackgroundDiagnosticTracker.getInstance(context)
    private val eventEngine = BackgroundEventEngine.getInstance(context)
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val clientMutex = Mutex()

    private val _authState = MutableStateFlow(PersonalAuthState.UNAUTHORIZED)
    val authState: StateFlow<PersonalAuthState> = _authState.asStateFlow()

    private val _userProfile = MutableStateFlow<TelegramAccountProfile?>(null)
    val userProfile: StateFlow<TelegramAccountProfile?> = _userProfile.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _authDiagnostics = MutableStateFlow(TdLibAuthDiagnostics())
    val authDiagnostics: StateFlow<TdLibAuthDiagnostics> = _authDiagnostics.asStateFlow()

    private val _notificationFallbackEnabled = MutableStateFlow(
        prefs.getBoolean(KEY_NOTIFICATION_FALLBACK_ENABLED, false)
    )
    val notificationFallbackEnabled: StateFlow<Boolean> = _notificationFallbackEnabled.asStateFlow()

    @Volatile
    private var tdClient: Client? = null

    @Volatile
    private var lastNativeLoadFailure: String? = null

    private var retryCountdownJob: Job? = null

    @Volatile
    private var pendingPhone: String? = null

    private val chatTitleCache = ConcurrentHashMap<Long, String>()

    init {
        inspectTdLibEnvironment()
        restoreSessionIfGenuine()
    }

    /**
     * Inspects actual TDLib native binary (libtdjni.so), Java Client class,
     * and Keystore-encrypted in-app Telegram API credentials.
     * Never logs, prints, or exposes API ID or API hash.
     */
    fun inspectTdLibEnvironment(overrideConfigState: TdLibConfigState? = null): TdLibAuthDiagnostics {
        val abis = Build.SUPPORTED_ABIS?.toList() ?: emptyList()

        // Check Client class presence WITHOUT triggering static initializer prematurely
        val clientClassPresent = try {
            Class.forName("org.drinkless.tdlib.Client", false, javaClass.classLoader)
            true
        } catch (_: Throwable) {
            false
        }

        val nativeLoaded = if (clientClassPresent) {
            try {
                System.loadLibrary("tdjni")
                lastNativeLoadFailure = null
                true
            } catch (e: Throwable) {
                lastNativeLoadFailure = "${e.javaClass.simpleName}: ${e.message ?: "libtdjni.so failed to load"}"
                Log.w(TAG, "Native libtdjni.so unavailable in current runtime: ${e.javaClass.simpleName}")
                false
            }
        } else {
            lastNativeLoadFailure = "org.drinkless.tdlib.Client class missing from APK"
            false
        }

        val apiIdStr = credentialStore.getSecret(SecureCredentialStore.SECRET_TELEGRAM_API_ID)?.trim().orEmpty()
        val apiHashStr = credentialStore.getSecret(SecureCredentialStore.SECRET_TELEGRAM_API_HASH)?.trim().orEmpty()
        val apiIdValid = apiIdStr.isNotBlank() && apiIdStr.all { it.isDigit() } && (apiIdStr.toIntOrNull() ?: 0) > 0
        val apiHashValid = Regex("""^[0-9a-fA-F]{32,64}$""").matches(apiHashStr)
        val hasSavedCredentials = apiIdValid && apiHashValid

        val dbDir = File(context.filesDir, "chronos_tdlib_db")
        if (!dbDir.exists()) dbDir.mkdirs()
        if (hasSavedCredentials) {
            credentialStore.getOrCreateRandomKeyHex(SecureCredentialStore.SECRET_TDLIB_DB_KEY, 32)
        }
        val dbKeyActive = credentialStore.hasSecret(SecureCredentialStore.SECRET_TDLIB_DB_KEY)

        val initStatus = when {
            !hasSavedCredentials && (!clientClassPresent || !nativeLoaded) -> TdLibInitStatus.NATIVE_MISSING
            !hasSavedCredentials -> TdLibInitStatus.API_CREDENTIALS_MISSING
            !clientClassPresent || !nativeLoaded -> TdLibInitStatus.NATIVE_MISSING
            else -> TdLibInitStatus.READY
        }

        val blockerMsg = when {
            !hasSavedCredentials ->
                "Enter your Telegram API ID and API Hash from https://my.telegram.org below and tap Save Credentials."
            initStatus == TdLibInitStatus.NATIVE_MISSING ->
                "Saved credentials are encrypted locally, but native libtdjni.so failed to load (${lastNativeLoadFailure ?: "ABI mismatch"}; ABIs: ${abis.joinToString().ifBlank { "arm64-v8a" }})."
            else -> null
        }

        val resolvedConfigState = overrideConfigState ?: when {
            !hasSavedCredentials -> TdLibConfigState.CREDENTIALS_NOT_CONFIGURED
            _authState.value == PersonalAuthState.READY || _authState.value == PersonalAuthState.AUTHORIZED ->
                TdLibConfigState.PERSONAL_CONNECTED
            _authState.value in setOf(
                PersonalAuthState.WAIT_TDLIB_PARAMETERS,
                PersonalAuthState.WAIT_PHONE_NUMBER,
                PersonalAuthState.WAIT_CODE,
                PersonalAuthState.WAIT_EMAIL_ADDRESS,
                PersonalAuthState.WAIT_EMAIL_CODE,
                PersonalAuthState.WAIT_REGISTRATION,
                PersonalAuthState.WAIT_PASSWORD
            ) -> TdLibConfigState.AUTH_PENDING
            _authDiagnostics.value.configState == TdLibConfigState.TDLIB_INIT_SUCCESS && initStatus == TdLibInitStatus.READY ->
                TdLibConfigState.TDLIB_INIT_SUCCESS
            _authDiagnostics.value.configState == TdLibConfigState.TDLIB_INIT_FAILED ->
                TdLibConfigState.TDLIB_INIT_FAILED
            else -> TdLibConfigState.CREDENTIALS_SAVED
        }

        val updated = _authDiagnostics.value.copy(
            configState = resolvedConfigState,
            tdlibInitStatus = initStatus,
            nativeLibraryLoaded = nativeLoaded,
            tdlibClientClassPresent = clientClassPresent,
            apiIdConfigured = apiIdValid,
            apiHashConfigured = apiHashValid,
            keystoreBacked = credentialStore.isHardwareKeystoreActive(),
            supportedAbis = abis,
            currentError = blockerMsg,
            databaseEncryptionActive = dbKeyActive
        )
        _authDiagnostics.value = updated

        diagnosticsTracker.updatePersonalTelegramStatus(
            initStatus = initStatus.label,
            authState = _authState.value.name,
            codeDeliveryMethod = updated.codeDeliveryType.name,
            sessionState = if (_userProfile.value != null) "ACTIVE" else resolvedConfigState.label,
            error = blockerMsg ?: ""
        )

        return updated
    }

    fun isKeystoreProtected(): Boolean = credentialStore.isHardwareKeystoreActive()

    fun hasSavedTdLibCredentials(): Boolean {
        val apiIdStr = credentialStore.getSecret(SecureCredentialStore.SECRET_TELEGRAM_API_ID)?.trim().orEmpty()
        val apiHashStr = credentialStore.getSecret(SecureCredentialStore.SECRET_TELEGRAM_API_HASH)?.trim().orEmpty()
        return apiIdStr.isNotBlank() &&
            apiIdStr.all { it.isDigit() } &&
            (apiIdStr.toIntOrNull() ?: 0) > 0 &&
            Regex("""^[0-9a-fA-F]{32,64}$""").matches(apiHashStr)
    }

    fun validateApiCredentials(rawApiId: String, rawApiHash: String): Result<Pair<Int, String>> {
        val cleanId = rawApiId.trim()
        val cleanHash = rawApiHash.trim()
        if (cleanId.isBlank()) {
            return Result.failure(IllegalArgumentException("Telegram API ID cannot be empty."))
        }
        if (!cleanId.all { it.isDigit() }) {
            return Result.failure(IllegalArgumentException("Telegram API ID must contain only digits (e.g., 12345678)."))
        }
        val parsedId = cleanId.toIntOrNull()
        if (parsedId == null || parsedId <= 0) {
            return Result.failure(IllegalArgumentException("Telegram API ID must be a valid positive integer."))
        }
        if (cleanHash.isBlank()) {
            return Result.failure(IllegalArgumentException("Telegram API Hash cannot be empty."))
        }
        if (!Regex("""^[0-9a-fA-F]{32,64}$""").matches(cleanHash)) {
            return Result.failure(IllegalArgumentException("Telegram API Hash must be a valid hexadecimal string (32+ hex characters from my.telegram.org)."))
        }
        return Result.success(parsedId to cleanHash)
    }

    /**
     * Validates format and encrypts Telegram API ID + API Hash inside Android Keystore-backed vault.
     * Never logs, prints, or claims credentials are server-verified solely from syntax validation.
     */
    suspend fun saveTdLibCredentials(rawApiId: String, rawApiHash: String): Result<Unit> = withContext(Dispatchers.IO) {
        val validated = validateApiCredentials(rawApiId, rawApiHash)
        if (validated.isFailure) {
            val err = validated.exceptionOrNull()?.message ?: "Invalid Telegram API credentials."
            _statusMessage.value = err
            _authDiagnostics.value = _authDiagnostics.value.copy(lastConfigTestMessage = err)
            return@withContext Result.failure(IllegalArgumentException(err))
        }
        val (apiIdInt, cleanHash) = validated.getOrThrow()

        credentialStore.putSecret(SecureCredentialStore.SECRET_TELEGRAM_API_ID, apiIdInt.toString())
        credentialStore.putSecret(SecureCredentialStore.SECRET_TELEGRAM_API_HASH, cleanHash)
        credentialStore.getOrCreateRandomKeyHex(SecureCredentialStore.SECRET_TDLIB_DB_KEY, 32)

        val storageKind = if (credentialStore.isHardwareKeystoreActive()) "Android Keystore AES-256-GCM" else "Encrypted Local Vault"
        val notice = "Credentials encrypted and stored locally ($storageKind). Tap 'Test Configuration' to initialise TDLib."
        _statusMessage.value = notice
        val env = inspectTdLibEnvironment(overrideConfigState = TdLibConfigState.CREDENTIALS_SAVED)
        _authDiagnostics.value = env.copy(
            configState = TdLibConfigState.CREDENTIALS_SAVED,
            lastConfigTestMessage = notice
        )

        CentralPermissionEngine.getInstance(context).recordAudit(
            actionType = "TDLIB_CREDENTIALS_SAVED",
            integration = "TELEGRAM_USER",
            target = "Local Keystore Vault",
            details = "Stored encrypted TDLib API credentials locally (values redacted).",
            riskCategory = "CATEGORY_C",
            outcome = "SUCCESS"
        )
        Result.success(Unit)
    }

    /**
     * Verifies saved credentials and genuinely initialises the native TDLib Client engine.
     * Never claims server acceptance until actual TDLib authentication completes.
     */
    suspend fun testTdLibConfiguration(): Result<String> = withContext(Dispatchers.IO) {
        val storedId = credentialStore.getSecret(SecureCredentialStore.SECRET_TELEGRAM_API_ID)?.trim().orEmpty()
        val storedHash = credentialStore.getSecret(SecureCredentialStore.SECRET_TELEGRAM_API_HASH)?.trim().orEmpty()
        val validated = validateApiCredentials(storedId, storedHash)
        if (validated.isFailure) {
            val msg = "No valid Telegram API credentials saved. Enter API ID and API Hash and tap Save Credentials."
            val env = inspectTdLibEnvironment(overrideConfigState = TdLibConfigState.CREDENTIALS_NOT_CONFIGURED)
            _authDiagnostics.value = env.copy(
                configState = TdLibConfigState.CREDENTIALS_NOT_CONFIGURED,
                lastConfigTestMessage = msg
            )
            _statusMessage.value = msg
            return@withContext Result.failure(IllegalStateException(msg))
        }

        val env = inspectTdLibEnvironment()
        if (!env.tdlibClientClassPresent || !env.nativeLibraryLoaded) {
            val failMsg = "TDLib initialisation failed: credentials are encrypted locally, but native libtdjni.so could not be loaded (${lastNativeLoadFailure ?: "missing binary"})."
            _authDiagnostics.value = env.copy(
                configState = TdLibConfigState.TDLIB_INIT_FAILED,
                lastConfigTestMessage = failMsg,
                currentError = failMsg
            )
            _statusMessage.value = failMsg
            diagnosticsTracker.updatePersonalTelegramStatus(
                initStatus = TdLibInitStatus.NATIVE_MISSING.label,
                sessionState = TdLibConfigState.TDLIB_INIT_FAILED.label,
                error = failMsg
            )
            return@withContext Result.failure(IllegalStateException(failMsg))
        }

        // Native TDLib library IS present: initialize real Client and validate SetTdlibParameters
        val initOutcome = ensureNativeTdClientStarted()
        return@withContext if (initOutcome.isSuccess) {
            val okMsg = "TDLib native engine (libtdjni.so) initialised cleanly with Keystore-encrypted credentials. Ready for phone sign-in."
            _authDiagnostics.value = _authDiagnostics.value.copy(
                configState = if (_authState.value == PersonalAuthState.READY || _authState.value == PersonalAuthState.AUTHORIZED) {
                    TdLibConfigState.PERSONAL_CONNECTED
                } else {
                    TdLibConfigState.TDLIB_INIT_SUCCESS
                },
                tdlibInitStatus = TdLibInitStatus.READY,
                lastConfigTestMessage = okMsg,
                currentError = null
            )
            _statusMessage.value = okMsg
            diagnosticsTracker.updatePersonalTelegramStatus(
                initStatus = TdLibInitStatus.READY.label,
                sessionState = TdLibConfigState.TDLIB_INIT_SUCCESS.label,
                error = ""
            )
            Result.success(okMsg)
        } else {
            val errMsg = initOutcome.exceptionOrNull()?.message ?: "TDLib initialisation failed."
            _authDiagnostics.value = env.copy(
                configState = TdLibConfigState.TDLIB_INIT_FAILED,
                lastConfigTestMessage = errMsg,
                currentError = errMsg
            )
            _statusMessage.value = errMsg
            diagnosticsTracker.updatePersonalTelegramStatus(
                initStatus = TdLibInitStatus.ERROR.label,
                sessionState = TdLibConfigState.TDLIB_INIT_FAILED.label,
                error = errMsg
            )
            Result.failure(IllegalStateException(errMsg))
        }
    }

    /**
     * Starts or returns the active native TDLib Client instance and attaches the full update handler.
     */
    private suspend fun ensureNativeTdClientStarted(): Result<Client> = clientMutex.withLock {
        tdClient?.let { return@withLock Result.success(it) }

        val env = inspectTdLibEnvironment()
        if (!env.nativeLibraryLoaded || !env.tdlibClientClassPresent) {
            return@withLock Result.failure(
                IllegalStateException("Native TDLib runtime unavailable (${lastNativeLoadFailure ?: "libtdjni.so missing"})."))
        }
        if (!env.apiIdConfigured || !env.apiHashConfigured) {
            return@withLock Result.failure(
                IllegalStateException("Telegram API ID and API Hash must be saved before starting TDLib."))
        }

        return@withLock try {
            // Suppress verbose TDLib C++ logs so secrets/phone numbers never appear in logcat
            runCatching { Client.execute(TdApi.SetLogVerbosityLevel(1)) }

            val created = Client.create(
                { updateObj -> handleTdUpdate(updateObj) },
                { updateErr ->
                    Log.w(TAG, "TDLib update handler exception: ${updateErr.javaClass.simpleName}")
                    diagnosticsTracker.updatePersonalTelegramStatus(
                        error = "TDLib update error: ${updateErr.message ?: updateErr.javaClass.simpleName}"
                    )
                },
                { defaultErr ->
                    Log.w(TAG, "TDLib default exception: ${defaultErr.javaClass.simpleName}")
                    diagnosticsTracker.updatePersonalTelegramStatus(
                        error = "TDLib client error: ${defaultErr.message ?: defaultErr.javaClass.simpleName}"
                    )
                }
            )
            tdClient = created
            // Immediately push current network state so TDLib connects swiftly
            syncNetworkTypeWithTdLib(created)
            Result.success(created)
        } catch (e: Throwable) {
            val msg = "TDLib Client.create failed (${e.javaClass.simpleName}): ${e.message}"
            Log.e(TAG, msg)
            Result.failure(IllegalStateException(msg, e))
        }
    }

    private fun buildTdlibParameters(): TdApi.SetTdlibParameters? {
        val apiId = credentialStore.getSecret(SecureCredentialStore.SECRET_TELEGRAM_API_ID)?.trim()?.toIntOrNull()
        val apiHash = credentialStore.getSecret(SecureCredentialStore.SECRET_TELEGRAM_API_HASH)?.trim()
        if (apiId == null || apiId <= 0 || apiHash.isNullOrBlank()) return null

        val dbDir = File(context.filesDir, "chronos_tdlib_db").apply { if (!exists()) mkdirs() }
        val filesDir = File(context.filesDir, "chronos_tdlib_files").apply { if (!exists()) mkdirs() }
        val dbKeyHex = credentialStore.getOrCreateRandomKeyHex(SecureCredentialStore.SECRET_TDLIB_DB_KEY, 32)

        return TdApi.SetTdlibParameters(
            false, // useTestDc
            dbDir.absolutePath,
            filesDir.absolutePath,
            dbKeyHex.toByteArray(Charsets.UTF_8),
            true,  // useFileDatabase
            true,  // useChatInfoDatabase
            true,  // useMessageDatabase
            false, // useSecretChats
            apiId,
            apiHash,
            "en",
            Build.MODEL ?: "Android",
            Build.VERSION.RELEASE ?: "16",
            "1.0"
        )
    }

    private fun handleTdUpdate(obj: TdApi.Object?) {
        when (obj) {
            is TdApi.UpdateAuthorizationState -> {
                handleTdAuthorizationState(obj.authorizationState)
            }
            is TdApi.UpdateConnectionState -> {
                val stateLabel = when (obj.state) {
                    is TdApi.ConnectionStateReady -> "CONNECTED"
                    is TdApi.ConnectionStateConnecting -> "CONNECTING"
                    is TdApi.ConnectionStateConnectingToProxy -> "CONNECTING_PROXY"
                    is TdApi.ConnectionStateUpdating -> "UPDATING"
                    is TdApi.ConnectionStateWaitingForNetwork -> "WAITING_NETWORK"
                    else -> obj.state?.javaClass?.simpleName ?: "UNKNOWN"
                }
                diagnosticsTracker.updatePersonalTelegramStatus(
                    sessionState = stateLabel,
                    reconnectedNow = obj.state is TdApi.ConnectionStateReady
                )
            }
            is TdApi.UpdateNewMessage -> {
                obj.message?.let { msg ->
                    scope.launch { handleTdIncomingMessage(msg) }
                }
            }
            is TdApi.UpdateNewChat -> {
                obj.chat?.let { chat ->
                    chatTitleCache[chat.id] = chat.title ?: "Chat ${chat.id}"
                }
            }
        }
    }

    private fun handleTdAuthorizationState(state: TdApi.AuthorizationState?) {
        when (state) {
            is TdApi.AuthorizationStateWaitTdlibParameters -> {
                onTdLibAuthorizationStateUpdate(PersonalAuthState.WAIT_TDLIB_PARAMETERS)
                val params = buildTdlibParameters()
                val client = tdClient
                if (params != null && client != null) {
                    client.send(params) { res ->
                        if (res is TdApi.Error) {
                            onTdLibAuthorizationStateUpdate(
                                state = PersonalAuthState.ERROR,
                                errorMsg = "TDLib SetTdlibParameters error (${res.code}): ${res.message}"
                            )
                        }
                    }
                } else {
                    onTdLibAuthorizationStateUpdate(
                        state = PersonalAuthState.BLOCKED_MISSING_PREREQUISITES,
                        errorMsg = "Encrypted Telegram API ID / API Hash missing when TDLib requested parameters."
                    )
                }
            }

            is TdApi.AuthorizationStateWaitPhoneNumber -> {
                onTdLibAuthorizationStateUpdate(PersonalAuthState.WAIT_PHONE_NUMBER)
                val queuedPhone = pendingPhone
                if (!queuedPhone.isNullOrBlank()) {
                    scope.launch { submitPhoneToTdLib(queuedPhone) }
                }
            }

            is TdApi.AuthorizationStateWaitCode -> {
                val info = state.codeInfo
                val delivery = mapCodeDeliveryType(info?.type)
                val nextLabel = info?.nextType?.let { mapCodeDeliveryType(it).displayName } ?: ""
                val masked = info?.phoneNumber?.takeIf { it.isNotBlank() }?.let { maskPhone(it) }
                    ?: pendingPhone?.let { maskPhone(it) }
                    ?: ""
                onTdLibAuthorizationStateUpdate(
                    state = PersonalAuthState.WAIT_CODE,
                    codeDeliveryType = delivery,
                    maskedDestination = masked,
                    retryTimeoutSec = info?.timeout ?: 60,
                    nextCodeType = nextLabel
                )
            }

            is TdApi.AuthorizationStateWaitEmailAddress -> {
                onTdLibAuthorizationStateUpdate(PersonalAuthState.WAIT_EMAIL_ADDRESS)
            }

            is TdApi.AuthorizationStateWaitEmailCode -> {
                val emailPattern = state.codeInfo?.emailAddressPattern ?: ""
                onTdLibAuthorizationStateUpdate(
                    state = PersonalAuthState.WAIT_EMAIL_CODE,
                    codeDeliveryType = AuthenticationCodeDeliveryType.EMAIL_ADDRESS,
                    maskedDestination = emailPattern
                )
            }

            is TdApi.AuthorizationStateWaitRegistration -> {
                onTdLibAuthorizationStateUpdate(PersonalAuthState.WAIT_REGISTRATION)
            }

            is TdApi.AuthorizationStateWaitPassword -> {
                onTdLibAuthorizationStateUpdate(
                    state = PersonalAuthState.WAIT_PASSWORD,
                    passwordHint = state.passwordHint ?: ""
                )
            }

            is TdApi.AuthorizationStateReady -> {
                pendingPhone = null
                retryCountdownJob?.cancel()
                onTdLibAuthorizationStateUpdate(PersonalAuthState.READY)
                scope.launch { onSessionBecameReady() }
            }

            is TdApi.AuthorizationStateLoggingOut -> {
                onTdLibAuthorizationStateUpdate(PersonalAuthState.LOGGING_OUT)
            }

            is TdApi.AuthorizationStateClosing -> {
                onTdLibAuthorizationStateUpdate(PersonalAuthState.CLOSING)
            }

            is TdApi.AuthorizationStateClosed -> {
                tdClient = null
                _userProfile.value = null
                onTdLibAuthorizationStateUpdate(PersonalAuthState.UNAUTHORIZED)
            }
        }
    }

    private fun mapCodeDeliveryType(type: TdApi.AuthenticationCodeType?): AuthenticationCodeDeliveryType {
        return when (type) {
            is TdApi.AuthenticationCodeTypeTelegramMessage -> AuthenticationCodeDeliveryType.TELEGRAM_MESSAGE
            is TdApi.AuthenticationCodeTypeSms -> AuthenticationCodeDeliveryType.SMS
            is TdApi.AuthenticationCodeTypeCall -> AuthenticationCodeDeliveryType.CALL
            is TdApi.AuthenticationCodeTypeFlashCall -> AuthenticationCodeDeliveryType.FLASH_CALL
            is TdApi.AuthenticationCodeTypeMissedCall -> AuthenticationCodeDeliveryType.MISSED_CALL
            is TdApi.AuthenticationCodeTypeFragment -> AuthenticationCodeDeliveryType.FRAGMENT
            is TdApi.AuthenticationCodeTypeFirebaseAndroid -> AuthenticationCodeDeliveryType.FIREBASE_SMS_UNAVAILABLE
            else -> AuthenticationCodeDeliveryType.TELEGRAM_MESSAGE
        }
    }

    private suspend fun onSessionBecameReady() {
        val client = tdClient ?: return
        val meRes = sendTdRequest(client, TdApi.GetMe())
        if (meRes is TdApi.User) {
            val activeUsername = meRes.usernames?.editableUsername?.takeIf { it.isNotBlank() }
                ?: meRes.usernames?.activeUsernames?.firstOrNull()
            val phoneFormatted = if (meRes.phoneNumber.startsWith("+")) meRes.phoneNumber else "+${meRes.phoneNumber}"
            val profile = TelegramAccountProfile(
                userId = meRes.id.toString(),
                firstName = meRes.firstName ?: "Owner",
                lastName = meRes.lastName ?: "",
                username = activeUsername,
                phoneNumber = phoneFormatted
            )
            _userProfile.value = profile
            prefs.edit()
                .putString(KEY_AUTH_STATE, PersonalAuthState.READY.name)
                .putString(KEY_USER_ID, profile.userId)
                .putString(KEY_USER_NAME, profile.firstName)
                .putString(KEY_USER_USERNAME, profile.username ?: "")
                .putString(KEY_USER_PHONE, profile.phoneNumber)
                .apply()

            _authDiagnostics.value = _authDiagnostics.value.copy(
                configState = TdLibConfigState.PERSONAL_CONNECTED,
                authState = PersonalAuthState.READY,
                phoneSubmissionStatus = "Connected (${maskPhone(profile.phoneNumber)})",
                currentError = null
            )
            _statusMessage.value = "Connected as ${profile.firstName}${if (!profile.username.isNullOrBlank()) " (@${profile.username})" else ""}."

            CentralPermissionEngine.getInstance(context).recordAudit(
                actionType = "TDLIB_ACCOUNT_CONNECTED",
                integration = "TELEGRAM_USER",
                target = maskPhone(profile.phoneNumber),
                details = "Personal Telegram account authenticated via official TDLib.",
                riskCategory = "CATEGORY_C",
                outcome = "SUCCESS"
            )
        }

        // Warm recent chat list so incoming messages have resolved titles
        sendTdRequest(client, TdApi.LoadChats(TdApi.ChatListMain(), 40))
    }

    /**
     * Handles real incoming TDLib personal messages with strict privacy isolation:
     * - Default UNAUTHORIZED for newly discovered chats.
     * - Memory context strictly isolated to MemoryBoundary.TELEGRAM_USER + chatId.
     * - Never shares owner Gmail, SMS, or GLOBAL private memories with contacts.
     */
    private suspend fun handleTdIncomingMessage(msg: TdApi.Message) {
        if (KillSwitchManager.isKillSwitchActive(context)) return
        if (msg.isOutgoing || msg.isChannelPost) return

        val textContent = (msg.content as? TdApi.MessageText)?.text?.text?.trim() ?: return
        if (textContent.isBlank()) return

        val chatIdStr = msg.chatId.toString()
        val chatTitle = resolveChatTitle(msg.chatId)
        val senderIdStr = when (val sender = msg.senderId) {
            is TdApi.MessageSenderUser -> sender.userId.toString()
            is TdApi.MessageSenderChat -> sender.chatId.toString()
            else -> "unknown"
        }
        val accountLabel = _userProfile.value?.username ?: _userProfile.value?.firstName ?: "tdlib_personal"

        diagnosticsTracker.updatePersonalTelegramStatus(updateReceivedNow = true)
        eventEngine.recordStage(
            BackgroundSourceIntegration.TELEGRAM_USER_TDLIB,
            accountLabel, chatIdStr, "td_msg_${msg.id}",
            "INCOMING_MESSAGE", BackgroundEventStatus.RECEIVED,
            "TDLIB_PERSONAL", "Incoming TDLib message in chat #$chatIdStr"
        )

        val sanitized = CentralPermissionEngine.getInstance(context).sanitizeUntrustedMessage(textContent)

        val existingChat = dao.getTelegramUserChat(chatIdStr)
        val isNewChat = existingChat == null
        val chatEntity = existingChat?.copy(
            title = chatTitle,
            lastMessageId = msg.id,
            lastMessageText = sanitized,
            updatedAt = System.currentTimeMillis()
        ) ?: TelegramUserChatEntity(
            chatId = chatIdStr,
            title = chatTitle,
            chatType = if (msg.chatId < 0) "group" else "private",
            isAuthorized = false,
            isAutoReplyEnabled = false,
            isExcludedFromMemory = false,
            customTone = "Calm, helpful personal assistant",
            lastMessageId = msg.id,
            lastMessageText = sanitized,
            updatedAt = System.currentTimeMillis()
        )
        dao.insertTelegramUserChat(chatEntity)

        dao.insertTelegramMessage(
            TelegramMessageEntity(
                id = UUID.randomUUID().toString(),
                sourceMode = "PERSONAL",
                chatId = chatIdStr,
                telegramMessageId = msg.id,
                senderId = senderIdStr,
                senderName = chatTitle,
                text = sanitized,
                timestamp = msg.date * 1000L,
                isOutgoing = false,
                deliveryStatus = "RECEIVED"
            )
        )

        if (chatEntity.isAuthorized && !chatEntity.isExcludedFromMemory) {
            runCatching {
                HybridMemoryManager.getInstance(context).recordMemory(
                    content = "Telegram Personal chat '$chatTitle': ${sanitized.take(120)}",
                    category = MemoryCategory.INTEGRATION_CONTEXT,
                    sourceContext = "Telegram Personal ($chatTitle)",
                    contextBoundary = MemoryBoundary.TELEGRAM_USER,
                    sourceId = chatIdStr
                )
            }
        }

        if (!chatEntity.isAuthorized) {
            eventEngine.recordStage(
                BackgroundSourceIntegration.TELEGRAM_USER_TDLIB,
                accountLabel, chatIdStr, "td_msg_${msg.id}",
                "PERMISSION_CHECK", BackgroundEventStatus.DENIED_PERMISSION,
                "CHAT_NOT_AUTHORIZED", "Personal chat authorization disabled"
            )
            if (isNewChat) {
                TaskNotificationManager(context).notifyBotApprovalOrDiscovery(
                    chatId = chatIdStr,
                    chatTitle = chatTitle,
                    requiresAuthorization = true,
                    previewHint = "New Personal Telegram chat detected; authorize in Telegram Centre."
                )
            }
            return
        }

        val eval = eventEngine.evaluateOutboundDispatch(
            sourceIntegration = BackgroundSourceIntegration.TELEGRAM_USER_TDLIB,
            sourceAccount = accountLabel,
            chatOrContactId = chatIdStr,
            eventId = "td_msg_${msg.id}",
            targetDisplay = "$chatTitle ($chatIdStr)",
            isChatOrContactAuthorized = chatEntity.isAuthorized,
            isPreAuthorizedAutoReply = chatEntity.isAutoReplyEnabled,
            isPausedOrOwnerBusy = false,
            sanitizedSummary = "AI reply for Telegram Personal chat '$chatTitle'",
            payloadJson = """{"chatId":"$chatIdStr","replyTo":${msg.id},"channel":"PERSONAL"}"""
        )

        when (eval) {
            is EvaluationResult.Allowed -> {
                generateAndSendPersonalReply(msg.chatId, chatTitle, msg.id, sanitized, chatEntity.customTone)
            }
            is EvaluationResult.RequiresApproval -> {
                TaskNotificationManager(context).notifyBotApprovalOrDiscovery(
                    chatId = chatIdStr,
                    chatTitle = chatTitle,
                    requiresAuthorization = false,
                    previewHint = "Approve Personal Telegram reply in CHRONOS Vault."
                )
            }
            is EvaluationResult.Blocked -> Unit
        }
    }

    private suspend fun generateAndSendPersonalReply(
        chatId: Long,
        chatTitle: String,
        replyToMessageId: Long,
        incomingText: String,
        customTone: String
    ) {
        val client = tdClient ?: return
        if (!eventEngine.isNetworkAvailable()) return

        val chatIdStr = chatId.toString()
        val historyRows = dao.getRecentTelegramMessages(chatIdStr, 8).reversed()
        val recentContext = historyRows.map { row ->
            (if (row.isOutgoing) "Chronos" else row.senderName) to row.text
        }

        val prompt = "[Channel: Telegram Personal | Chat: $chatTitle | Tone: $customTone]\n$incomingText"
        val replyText = GeminiAssistantService.generateChronosReply(
            userMessage = prompt,
            recentContext = recentContext,
            context = context,
            memoryBoundary = MemoryBoundary.TELEGRAM_USER,
            sourceId = chatIdStr
        )
        if (replyText.isBlank()) return

        val inputContent = TdApi.InputMessageText(TdApi.FormattedText(replyText, null), null, true)
        val sendRequest = TdApi.SendMessage(
            chatId,
            null,
            TdApi.InputMessageReplyToMessage(replyToMessageId, null, 0),
            null,
            null,
            inputContent
        )
        val res = sendTdRequest(client, sendRequest)
        val sentMsg = res as? TdApi.Message
        val succeeded = sentMsg != null

        dao.insertTelegramMessage(
            TelegramMessageEntity(
                id = UUID.randomUUID().toString(),
                sourceMode = "PERSONAL",
                chatId = chatIdStr,
                telegramMessageId = sentMsg?.id ?: 0L,
                senderId = _userProfile.value?.userId ?: "owner",
                senderName = "Chronos",
                text = replyText,
                timestamp = System.currentTimeMillis(),
                isOutgoing = true,
                deliveryStatus = if (succeeded) "SENT" else "FAILED",
                replyToMessageId = replyToMessageId
            )
        )

        eventEngine.recordStage(
            BackgroundSourceIntegration.TELEGRAM_USER_TDLIB,
            _userProfile.value?.username ?: "tdlib",
            chatIdStr,
            "td_reply_${sentMsg?.id ?: replyToMessageId}",
            "SEND_MESSAGE",
            if (succeeded) BackgroundEventStatus.PROCESSED_REPLIED else BackgroundEventStatus.FAILED,
            if (succeeded) "TDLIB_SENT" else "TDLIB_SEND_FAILED",
            if (succeeded) "Sent reply via TDLib" else ((res as? TdApi.Error)?.message ?: "TDLib send failed")
        )
    }

    private suspend fun resolveChatTitle(chatId: Long): String {
        chatTitleCache[chatId]?.let { return it }
        val client = tdClient ?: return "Telegram Chat $chatId"
        val res = sendTdRequest(client, TdApi.GetChat(chatId))
        val title = (res as? TdApi.Chat)?.title?.takeIf { it.isNotBlank() } ?: "Telegram Chat $chatId"
        chatTitleCache[chatId] = title
        return title
    }

    private suspend fun sendTdRequest(client: Client, function: TdApi.Function<*>): TdApi.Object? {
        return withTimeoutOrNull(20_000L) {
            suspendCancellableCoroutine { cont ->
                client.send(function) { obj ->
                    if (cont.isActive) cont.resume(obj)
                }
            }
        }
    }

    private fun syncNetworkTypeWithTdLib(client: Client) {
        val networkType = detectTdNetworkType()
        runCatching { client.send(TdApi.SetNetworkType(networkType)) {} }
    }

    private fun detectTdNetworkType(): TdApi.NetworkType {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
            when {
                caps == null || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) -> TdApi.NetworkTypeNone()
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> TdApi.NetworkTypeWiFi()
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> TdApi.NetworkTypeMobile()
                else -> TdApi.NetworkTypeOther()
            }
        } catch (_: Throwable) {
            TdApi.NetworkTypeOther()
        }
    }

    /**
     * Auto-reconnect hook called by app foregrounding or WorkManager connectivity recovery.
     */
    suspend fun reconnectIfSessionExists(): Boolean = withContext(Dispatchers.IO) {
        if (KillSwitchManager.isKillSwitchActive(context)) return@withContext false
        if (!hasSavedTdLibCredentials()) return@withContext false
        val savedState = prefs.getString(KEY_AUTH_STATE, null)
        if (savedState != PersonalAuthState.READY.name && savedState != PersonalAuthState.AUTHORIZED.name) {
            return@withContext false
        }
        val env = inspectTdLibEnvironment()
        if (env.tdlibInitStatus != TdLibInitStatus.READY) return@withContext false

        val clientRes = ensureNativeTdClientStarted()
        clientRes.getOrNull()?.let { client ->
            syncNetworkTypeWithTdLib(client)
            diagnosticsTracker.updatePersonalTelegramStatus(reconnectedNow = true)
            return@withContext true
        }
        false
    }

    /**
     * Permanently clears stored Telegram API ID, API Hash, DB encryption key, and local TDLib session.
     */
    suspend fun clearTdLibCredentials(): Result<Boolean> = withContext(Dispatchers.IO) {
        retryCountdownJob?.cancel()
        pendingPhone = null

        tdClient?.let { client ->
            runCatching { sendTdRequest(client, TdApi.Close()) }
        }
        tdClient = null

        credentialStore.removeSecret(SecureCredentialStore.SECRET_TELEGRAM_API_ID)
        credentialStore.removeSecret(SecureCredentialStore.SECRET_TELEGRAM_API_HASH)
        credentialStore.removeSecret(SecureCredentialStore.SECRET_TDLIB_DB_KEY)
        prefs.edit().clear().apply()
        try {
            File(context.filesDir, "chronos_tdlib_db").deleteRecursively()
            File(context.filesDir, "chronos_tdlib_files").deleteRecursively()
        } catch (_: Exception) {}

        _userProfile.value = null
        _authState.value = PersonalAuthState.UNAUTHORIZED
        val msg = "Telegram API credentials and local TDLib session cleared."
        _statusMessage.value = msg
        val env = inspectTdLibEnvironment(overrideConfigState = TdLibConfigState.CREDENTIALS_NOT_CONFIGURED)
        _authDiagnostics.value = env.copy(
            configState = TdLibConfigState.CREDENTIALS_NOT_CONFIGURED,
            phoneSubmissionStatus = "Not submitted",
            codeDeliveryType = AuthenticationCodeDeliveryType.NONE,
            maskedDestination = "",
            retryTimeoutSeconds = 0,
            lastConfigTestMessage = msg
        )

        CentralPermissionEngine.getInstance(context).recordAudit(
            actionType = "TDLIB_CREDENTIALS_CLEARED",
            integration = "TELEGRAM_USER",
            target = "Local Keystore Vault",
            details = "Wiped stored Telegram API credentials and TDLib session keys.",
            riskCategory = "CATEGORY_D",
            outcome = "SUCCESS"
        )
        Result.success(true)
    }

    private fun restoreSessionIfGenuine() {
        val env = _authDiagnostics.value
        val savedState = prefs.getString(KEY_AUTH_STATE, null)
        val savedPhone = prefs.getString(KEY_USER_PHONE, null)
        val savedName = prefs.getString(KEY_USER_NAME, null)
        val savedUsername = prefs.getString(KEY_USER_USERNAME, null)?.takeIf { it.isNotBlank() }
        val savedId = prefs.getString(KEY_USER_ID, null)

        if (savedState == PersonalAuthState.AUTHORIZED.name || savedState == PersonalAuthState.READY.name) {
            if (env.tdlibInitStatus == TdLibInitStatus.READY && !savedPhone.isNullOrBlank()) {
                _userProfile.value = TelegramAccountProfile(
                    userId = savedId ?: "tdlib-owner",
                    firstName = savedName ?: "Owner",
                    username = savedUsername,
                    phoneNumber = savedPhone
                )
                _authState.value = PersonalAuthState.READY
                _authDiagnostics.value = env.copy(
                    configState = TdLibConfigState.PERSONAL_CONNECTED,
                    authState = PersonalAuthState.READY,
                    phoneSubmissionStatus = "Restoring encrypted TDLib session (${maskPhone(savedPhone)})"
                )
                _statusMessage.value = "Restoring TDLib session..."
                scope.launch {
                    if (!KillSwitchManager.isKillSwitchActive(context)) {
                        ensureNativeTdClientStarted()
                    }
                }
            } else {
                prefs.edit()
                    .remove(KEY_AUTH_STATE)
                    .remove(KEY_USER_PHONE)
                    .remove(KEY_USER_NAME)
                    .remove(KEY_USER_USERNAME)
                    .remove(KEY_USER_ID)
                    .apply()
                _userProfile.value = null
                _authState.value = PersonalAuthState.UNAUTHORIZED
            }
        }
    }

    /**
     * Strict international E.164 validation BEFORE submitting to TDLib.
     * Supports Indian numbers (+91XXXXXXXXXX: exact 10 digits after +91) and E.164 (+[1-9][0-9]{7,14}).
     */
    fun validateInternationalPhone(rawPhone: String): Result<String> {
        val clean = rawPhone.trim().replace(Regex("""[\s\-()]"""), "")
        if (!clean.startsWith("+")) {
            return Result.failure(IllegalArgumentException("Include country code starting with '+' (e.g. +919876543210)."))
        }
        val digits = clean.drop(1)
        if (!digits.all { it.isDigit() }) {
            return Result.failure(IllegalArgumentException("Phone number must contain only digits after '+'."))
        }
        if (clean.startsWith("+91")) {
            val indianLocal = clean.removePrefix("+91")
            if (indianLocal.length != 10 || indianLocal.first() !in '6'..'9') {
                return Result.failure(IllegalArgumentException("Indian mobile number must follow +91XXXXXXXXXX (10 digits starting with 6-9)."))
            }
        } else if (digits.length !in 8..15) {
            return Result.failure(IllegalArgumentException("International number must be 8 to 15 digits after '+'."))
        }
        return Result.success(clean)
    }

    /**
     * Step 1: Validate phone number, verify TDLib prerequisites, start native TDLib Client,
     * and dispatch genuine TdApi.SetAuthenticationPhoneNumber.
     * NEVER simulates or fakes code delivery.
     */
    suspend fun sendPhoneNumber(phoneNumber: String): Result<Boolean> = withContext(Dispatchers.IO) {
        val phoneResult = validateInternationalPhone(phoneNumber)
        if (phoneResult.isFailure) {
            val msg = phoneResult.exceptionOrNull()?.message ?: "Invalid phone format"
            _authDiagnostics.value = _authDiagnostics.value.copy(phoneValidationError = msg)
            _statusMessage.value = msg
            return@withContext Result.failure(IllegalArgumentException(msg))
        }
        val cleanPhone = phoneResult.getOrThrow()
        _authDiagnostics.value = _authDiagnostics.value.copy(phoneValidationError = null)

        val env = inspectTdLibEnvironment()
        if (env.tdlibInitStatus != TdLibInitStatus.READY) {
            _authState.value = PersonalAuthState.BLOCKED_MISSING_PREREQUISITES
            val blocker = env.currentError ?: "TDLib prerequisites missing."
            _statusMessage.value = blocker
            _authDiagnostics.value = env.copy(
                authState = PersonalAuthState.BLOCKED_MISSING_PREREQUISITES,
                phoneSubmissionStatus = "Blocked (pre-flight check failed)",
                codeDeliveryType = AuthenticationCodeDeliveryType.NONE,
                currentError = blocker
            )
            diagnosticsTracker.updatePersonalTelegramStatus(
                initStatus = env.tdlibInitStatus.label,
                authState = "BLOCKED_MISSING_PREREQUISITES",
                codeDeliveryMethod = "NONE",
                sessionState = "BLOCKED",
                error = blocker
            )
            CentralPermissionEngine.getInstance(context).recordAudit(
                actionType = "TDLIB_AUTH_BLOCKED",
                integration = "TELEGRAM_USER",
                target = maskPhone(cleanPhone),
                details = "Aborted phone submission: ${env.tdlibInitStatus.label}",
                riskCategory = "CATEGORY_C",
                outcome = "BLOCKED"
            )
            return@withContext Result.failure(IllegalStateException(blocker))
        }

        if (!eventEngine.isNetworkAvailable()) {
            val netErr = "No internet connection. Cannot reach Telegram DC servers."
            _statusMessage.value = netErr
            _authDiagnostics.value = env.copy(currentError = netErr)
            return@withContext Result.failure(IllegalStateException(netErr))
        }

        pendingPhone = cleanPhone
        _authDiagnostics.value = _authDiagnostics.value.copy(
            configState = TdLibConfigState.AUTH_PENDING,
            phoneSubmissionStatus = "Connecting to Telegram DC (${maskPhone(cleanPhone)})...",
            currentError = null
        )
        _statusMessage.value = "Initialising TDLib & requesting login code from Telegram..."

        val clientRes = ensureNativeTdClientStarted()
        if (clientRes.isFailure) {
            val err = clientRes.exceptionOrNull()?.message ?: "Failed to start TDLib native client."
            _authState.value = PersonalAuthState.ERROR
            _statusMessage.value = err
            _authDiagnostics.value = _authDiagnostics.value.copy(
                authState = PersonalAuthState.ERROR,
                phoneSubmissionStatus = "Client start failed",
                currentError = err
            )
            return@withContext Result.failure(IllegalStateException(err))
        }

        // If TDLib is already in WAIT_PHONE_NUMBER, submit immediately; otherwise
        // handleTdAuthorizationState will auto-submit as soon as SetTdlibParameters completes.
        if (_authState.value == PersonalAuthState.WAIT_PHONE_NUMBER) {
            return@withContext submitPhoneToTdLib(cleanPhone)
        }
        Result.success(true)
    }

    private suspend fun submitPhoneToTdLib(cleanPhone: String): Result<Boolean> {
        val client = tdClient ?: return Result.failure(IllegalStateException("TDLib client not initialized."))
        val settings = TdApi.PhoneNumberAuthenticationSettings(
            false, // allowFlashCall
            false, // allowMissedCall
            false, // isCurrentPhoneNumber
            false, // hasUnknownPhoneNumber
            false, // allowSmsRetrieverApi
            null,  // firebaseAuthenticationSettings
            null   // authenticationTokens
        )
        val res = sendTdRequest(client, TdApi.SetAuthenticationPhoneNumber(cleanPhone, settings))
        return when (res) {
            is TdApi.Ok -> {
                _authDiagnostics.value = _authDiagnostics.value.copy(
                    phoneSubmissionStatus = "Submitted to Telegram (${maskPhone(cleanPhone)})",
                    currentError = null
                )
                Result.success(true)
            }
            is TdApi.Error -> {
                val errMsg = "Telegram rejected phone number (${res.code}): ${res.message}"
                _statusMessage.value = errMsg
                _authDiagnostics.value = _authDiagnostics.value.copy(
                    phoneSubmissionStatus = "Error (${res.code})",
                    currentError = errMsg
                )
                diagnosticsTracker.updatePersonalTelegramStatus(error = errMsg)
                Result.failure(IllegalStateException(errMsg))
            }
            else -> {
                val errMsg = "Timed out waiting for Telegram DC response."
                _statusMessage.value = errMsg
                _authDiagnostics.value = _authDiagnostics.value.copy(currentError = errMsg)
                Result.failure(IllegalStateException(errMsg))
            }
        }
    }

    /**
     * Processes genuine TDLib AuthorizationState updates & authenticationCodeInfo metadata when TDLib is active.
     */
    fun onTdLibAuthorizationStateUpdate(
        state: PersonalAuthState,
        codeDeliveryType: AuthenticationCodeDeliveryType = AuthenticationCodeDeliveryType.NONE,
        maskedDestination: String = "",
        retryTimeoutSec: Int = 0,
        nextCodeType: String = "",
        passwordHint: String = "",
        errorMsg: String? = null
    ) {
        val nextConfigState = when (state) {
            PersonalAuthState.READY, PersonalAuthState.AUTHORIZED -> TdLibConfigState.PERSONAL_CONNECTED
            PersonalAuthState.WAIT_TDLIB_PARAMETERS,
            PersonalAuthState.WAIT_PHONE_NUMBER,
            PersonalAuthState.WAIT_CODE,
            PersonalAuthState.WAIT_EMAIL_ADDRESS,
            PersonalAuthState.WAIT_EMAIL_CODE,
            PersonalAuthState.WAIT_REGISTRATION,
            PersonalAuthState.WAIT_PASSWORD -> TdLibConfigState.AUTH_PENDING
            PersonalAuthState.ERROR, PersonalAuthState.BLOCKED_MISSING_PREREQUISITES -> TdLibConfigState.TDLIB_INIT_FAILED
            else -> _authDiagnostics.value.configState
        }

        _authState.value = state
        _authDiagnostics.value = _authDiagnostics.value.copy(
            configState = nextConfigState,
            authState = state,
            codeDeliveryType = codeDeliveryType,
            maskedDestination = maskedDestination,
            retryTimeoutSeconds = retryTimeoutSec,
            nextCodeType = nextCodeType,
            passwordHint = passwordHint,
            currentError = errorMsg
        )

        if (retryTimeoutSec > 0) {
            startRetryCountdown(retryTimeoutSec)
        }

        _statusMessage.value = when (state) {
            PersonalAuthState.WAIT_TDLIB_PARAMETERS -> "Configuring encrypted TDLib parameters..."
            PersonalAuthState.WAIT_PHONE_NUMBER -> "TDLib ready. Enter your phone number to receive a Telegram login code."
            PersonalAuthState.WAIT_CODE -> when (codeDeliveryType) {
                AuthenticationCodeDeliveryType.TELEGRAM_MESSAGE ->
                    "Code sent via Telegram service message to your active Telegram app ($maskedDestination)."
                AuthenticationCodeDeliveryType.SMS ->
                    "Verification code sent via SMS to $maskedDestination."
                AuthenticationCodeDeliveryType.EMAIL_ADDRESS ->
                    "Verification code sent via Email to $maskedDestination."
                else -> "Waiting for Telegram authentication code (${codeDeliveryType.displayName})."
            }
            PersonalAuthState.WAIT_EMAIL_ADDRESS -> "Telegram requires an email address for verification."
            PersonalAuthState.WAIT_EMAIL_CODE -> "Enter the code sent to your email ($maskedDestination)."
            PersonalAuthState.WAIT_PASSWORD -> "Two-Step Verification cloud password required${if (passwordHint.isNotBlank()) " (Hint: $passwordHint)" else ""}."
            PersonalAuthState.WAIT_REGISTRATION -> "Telegram account registration required for this phone number."
            PersonalAuthState.READY, PersonalAuthState.AUTHORIZED -> "TDLib personal account authorized."
            else -> errorMsg ?: "TDLib state: ${state.name}"
        }

        diagnosticsTracker.updatePersonalTelegramStatus(
            authState = state.name,
            codeDeliveryMethod = codeDeliveryType.name,
            sessionState = if (state == PersonalAuthState.READY || state == PersonalAuthState.AUTHORIZED) "ACTIVE" else state.name,
            error = errorMsg ?: ""
        )
    }

    private fun startRetryCountdown(initialSeconds: Int) {
        retryCountdownJob?.cancel()
        retryCountdownJob = scope.launch {
            var remaining = initialSeconds
            while (remaining > 0 && isActive) {
                _authDiagnostics.value = _authDiagnostics.value.copy(retryTimeoutSeconds = remaining)
                delay(1000L)
                remaining--
            }
            _authDiagnostics.value = _authDiagnostics.value.copy(retryTimeoutSeconds = 0)
        }
    }

    /**
     * Step 2: Submits OTP verification code to genuine TDLib via TdApi.CheckAuthenticationCode.
     */
    suspend fun checkAuthenticationCode(code: String): Result<Boolean> = withContext(Dispatchers.IO) {
        val cleanCode = code.trim()
        if (cleanCode.length < 5 || !cleanCode.all { it.isDigit() }) {
            return@withContext Result.failure(IllegalArgumentException("Enter a valid numeric Telegram login code (5+ digits)."))
        }
        val env = inspectTdLibEnvironment()
        if (env.tdlibInitStatus != TdLibInitStatus.READY) {
            val msg = env.currentError ?: "TDLib is not initialized."
            return@withContext Result.failure(IllegalStateException(msg))
        }
        val client = tdClient ?: return@withContext Result.failure(
            IllegalStateException("No active TDLib client session. Submit your phone number first.")
        )

        val res = sendTdRequest(client, TdApi.CheckAuthenticationCode(cleanCode))
        when (res) {
            is TdApi.Ok -> {
                _statusMessage.value = "Code accepted. Completing Telegram session handshake..."
                Result.success(true)
            }
            is TdApi.Error -> {
                val errMsg = "Verification code rejected (${res.code}): ${res.message}"
                _statusMessage.value = errMsg
                _authDiagnostics.value = _authDiagnostics.value.copy(currentError = errMsg)
                diagnosticsTracker.updatePersonalTelegramStatus(error = errMsg)
                Result.failure(IllegalStateException(errMsg))
            }
            else -> Result.failure(IllegalStateException("Timed out verifying authentication code with Telegram."))
        }
    }

    /**
     * Step 3: Submits Two-Step Verification cloud password via TdApi.CheckAuthenticationPassword.
     */
    suspend fun checkAuthenticationPassword(password: String): Result<Boolean> = withContext(Dispatchers.IO) {
        if (password.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Cloud password cannot be blank."))
        }
        val env = inspectTdLibEnvironment()
        if (env.tdlibInitStatus != TdLibInitStatus.READY) {
            val msg = env.currentError ?: "TDLib is not initialized."
            return@withContext Result.failure(IllegalStateException(msg))
        }
        val client = tdClient ?: return@withContext Result.failure(
            IllegalStateException("No active TDLib client session.")
        )

        val res = sendTdRequest(client, TdApi.CheckAuthenticationPassword(password))
        when (res) {
            is TdApi.Ok -> {
                _statusMessage.value = "2FA password verified. Finalizing Telegram session..."
                Result.success(true)
            }
            is TdApi.Error -> {
                val errMsg = "2FA password rejected (${res.code}): ${res.message}"
                _statusMessage.value = errMsg
                _authDiagnostics.value = _authDiagnostics.value.copy(currentError = errMsg)
                Result.failure(IllegalStateException(errMsg))
            }
            else -> Result.failure(IllegalStateException("Timed out verifying 2FA cloud password with Telegram."))
        }
    }

    fun cancelAuthFlow() {
        retryCountdownJob?.cancel()
        pendingPhone = null
        val env = inspectTdLibEnvironment()
        _authState.value = PersonalAuthState.UNAUTHORIZED
        _statusMessage.value = null
        _authDiagnostics.value = env.copy(
            authState = PersonalAuthState.UNAUTHORIZED,
            phoneSubmissionStatus = "Cancelled by user",
            codeDeliveryType = AuthenticationCodeDeliveryType.NONE,
            maskedDestination = "",
            retryTimeoutSeconds = 0,
            phoneValidationError = null
        )
    }

    /**
     * Explicit logout: sends TdApi.LogOut() to Telegram servers when active, then wipes local encryption keys & TDLib DB directory.
     */
    suspend fun logOut(): Result<Boolean> = withContext(Dispatchers.IO) {
        retryCountdownJob?.cancel()
        pendingPhone = null
        _authState.value = PersonalAuthState.LOGGING_OUT
        _statusMessage.value = "Terminating TDLib session and clearing local keys..."

        tdClient?.let { client ->
            runCatching { sendTdRequest(client, TdApi.LogOut()) }
            runCatching { sendTdRequest(client, TdApi.Close()) }
        }
        tdClient = null

        prefs.edit().clear().apply()
        credentialStore.removeSecret(SecureCredentialStore.SECRET_TDLIB_DB_KEY)
        try {
            File(context.filesDir, "chronos_tdlib_db").deleteRecursively()
            File(context.filesDir, "chronos_tdlib_files").deleteRecursively()
        } catch (_: Exception) {}

        _userProfile.value = null
        _authState.value = PersonalAuthState.UNAUTHORIZED
        _statusMessage.value = "Logged out. Local TDLib session keys wiped."
        inspectTdLibEnvironment()

        CentralPermissionEngine.getInstance(context).recordAudit(
            actionType = "TDLIB_SESSION_TERMINATED",
            integration = "TELEGRAM_USER",
            target = "Local Device",
            details = "Terminated TDLib session and purged local database keys.",
            riskCategory = "CATEGORY_D",
            outcome = "SUCCESS"
        )
        Result.success(true)
    }

    /**
     * Optional notification-based fallback for personal Telegram notifications.
     * Strictly distinct from TDLib and disabled by default.
     */
    fun setNotificationFallbackEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_NOTIFICATION_FALLBACK_ENABLED, enabled).apply()
        _notificationFallbackEnabled.value = enabled
        diagnosticsTracker.recordPipelineEvent(
            "TG_FALLBACK",
            if (enabled) "Optional Telegram notification fallback enabled (separate from TDLib)"
            else "Optional Telegram notification fallback disabled"
        )
    }

    suspend fun setChatAuthorized(chatId: String, authorized: Boolean) {
        val chat = dao.getTelegramUserChat(chatId) ?: return
        dao.updateTelegramUserChat(chat.copy(isAuthorized = authorized, updatedAt = System.currentTimeMillis()))
    }

    suspend fun setChatAutoReply(chatId: String, enabled: Boolean) {
        val chat = dao.getTelegramUserChat(chatId) ?: return
        dao.updateTelegramUserChat(chat.copy(isAutoReplyEnabled = enabled, updatedAt = System.currentTimeMillis()))
    }

    suspend fun setChatMemoryExcluded(chatId: String, excluded: Boolean) {
        val chat = dao.getTelegramUserChat(chatId) ?: return
        dao.updateTelegramUserChat(chat.copy(isExcludedFromMemory = excluded, updatedAt = System.currentTimeMillis()))
    }

    private fun maskPhone(phone: String): String {
        if (phone.length < 6) return "***"
        return phone.take(3) + "****" + phone.takeLast(3)
    }

    companion object {
        @Volatile
        private var instance: TelegramPersonalManager? = null

        fun getInstance(context: Context): TelegramPersonalManager {
            return instance ?: synchronized(this) {
                instance ?: TelegramPersonalManager(context.applicationContext).also { instance = it }
            }
        }
    }
}
