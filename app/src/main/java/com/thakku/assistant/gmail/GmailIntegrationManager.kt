package com.thakku.assistant.gmail

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.thakku.assistant.background.BackgroundDiagnosticTracker
import com.thakku.assistant.background.BackgroundEventEngine
import com.thakku.assistant.memory.HybridMemoryManager
import com.thakku.assistant.memory.MemoryBoundary
import com.thakku.assistant.memory.MemoryCategory
import com.thakku.assistant.security.CentralPermissionEngine
import com.thakku.assistant.security.SecureCredentialStore
import com.thakku.assistant.workspace.GmailItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

private const val TAG = "GmailIntegrationMgr"

enum class GmailAuthStatus(val label: String) {
    DISCONNECTED("Not Connected"),
    CONNECTING("Authorizing..."),
    NEEDS_CONSENT("Consent Required"),
    TOKEN_VALID("OAuth Token Valid"),
    TOKEN_EXPIRED("Token Expired"),
    ERROR("Authorization Error")
}

/**
 * Abstracts Android OAuth 2.0 `gmail.readonly` token acquisition and silent refresh
 * using Google Play Services `Identity.getAuthorizationClient`.
 */
interface GmailTokenProvider {
    suspend fun requestAccessToken(): GmailTokenFetchResult
    fun extractTokenFromActivityResult(data: Intent?): Result<String>
}

sealed class GmailTokenFetchResult {
    data class AccessToken(val token: String, val expiresAtMs: Long) : GmailTokenFetchResult()
    data class ConsentRequired(val pendingIntent: PendingIntent) : GmailTokenFetchResult()
    data class Failure(val reason: String) : GmailTokenFetchResult()
}

class PlayServicesGmailTokenProvider(private val context: Context) : GmailTokenProvider {
    private val authClient = Identity.getAuthorizationClient(context)

    override suspend fun requestAccessToken(): GmailTokenFetchResult = suspendCancellableCoroutine { cont ->
        try {
            val request = AuthorizationRequest.builder()
                .setRequestedScopes(listOf(Scope(GMAIL_READONLY_SCOPE)))
                .build()

            authClient.authorize(request)
                .addOnSuccessListener { result: AuthorizationResult ->
                    if (!cont.isActive) return@addOnSuccessListener
                    val token = result.accessToken
                    val resolution = result.pendingIntent
                    when {
                        !result.hasResolution() && !token.isNullOrBlank() -> {
                            cont.resume(
                                GmailTokenFetchResult.AccessToken(
                                    token = token,
                                    expiresAtMs = System.currentTimeMillis() + DEFAULT_TOKEN_TTL_MS
                                )
                            )
                        }
                        result.hasResolution() && resolution != null -> {
                            cont.resume(GmailTokenFetchResult.ConsentRequired(resolution))
                        }
                        else -> {
                            cont.resume(GmailTokenFetchResult.Failure("Google Play Services returned neither a Gmail access token nor a consent intent."))
                        }
                    }
                }
                .addOnFailureListener { e ->
                    if (cont.isActive) {
                        cont.resume(GmailTokenFetchResult.Failure("Google OAuth authorization failed: ${e.message ?: e.javaClass.simpleName}"))
                    }
                }
        } catch (t: Throwable) {
            if (cont.isActive) {
                cont.resume(GmailTokenFetchResult.Failure("Play Services Authorization unavailable: ${t.message ?: t.javaClass.simpleName}"))
            }
        }
    }

    override fun extractTokenFromActivityResult(data: Intent?): Result<String> {
        return try {
            val result = authClient.getAuthorizationResultFromIntent(data)
            val token = result.accessToken
            if (!token.isNullOrBlank()) {
                Result.success(token)
            } else {
                Result.failure(IllegalStateException("Google consent completed without returning a Gmail access token."))
            }
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    companion object {
        const val GMAIL_READONLY_SCOPE = "https://www.googleapis.com/auth/gmail.readonly"
        private const val DEFAULT_TOKEN_TTL_MS = 50L * 60L * 1000L // 50 minutes conservative TTL
    }
}

/**
 * Real Gmail Read Pipeline Manager (Module B).
 *
 * Security & Privacy Guarantees:
 * - Strictly read-only OAuth scope (`gmail.readonly`).
 * - Access tokens encrypted at rest via Android Keystore (`SecureCredentialStore`).
 * - Silent refresh on expiry or HTTP 401 before failing.
 * - Parsed Gmail summaries stored ONLY in `MemoryBoundary.LOCAL_ONLY` — NEVER exposed
 *   to WhatsApp or Telegram external contacts.
 */
class GmailIntegrationManager(
    private val context: Context,
    private val apiClient: GmailApiClient = GmailApiClient(),
    private val tokenProvider: GmailTokenProvider = PlayServicesGmailTokenProvider(context)
) {
    private val credentialStore = SecureCredentialStore.getInstance(context)
    private val diagnostics = BackgroundDiagnosticTracker.getInstance(context)
    private val eventEngine = BackgroundEventEngine.getInstance(context)

    private val _authStatus = MutableStateFlow(loadInitialStatus())
    val authStatus: StateFlow<GmailAuthStatus> = _authStatus.asStateFlow()

    private val _accountEmail = MutableStateFlow(
        credentialStore.getSecret(SecureCredentialStore.SECRET_GMAIL_ACCOUNT_EMAIL)
    )
    val accountEmail: StateFlow<String?> = _accountEmail.asStateFlow()

    private val _emails = MutableStateFlow<List<GmailItem>>(emptyList())
    val emails: StateFlow<List<GmailItem>> = _emails.asStateFlow()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val _lastSyncError = MutableStateFlow<String?>(null)
    val lastSyncError: StateFlow<String?> = _lastSyncError.asStateFlow()

    private val _lastSyncedAt = MutableStateFlow(0L)
    val lastSyncedAt: StateFlow<Long> = _lastSyncedAt.asStateFlow()

    private val _pendingConsentIntent = MutableStateFlow<PendingIntent?>(null)
    val pendingConsentIntent: StateFlow<PendingIntent?> = _pendingConsentIntent.asStateFlow()

    init {
        publishDiagnostics()
    }

    private fun loadInitialStatus(): GmailAuthStatus {
        val token = credentialStore.getSecret(SecureCredentialStore.SECRET_GMAIL_ACCESS_TOKEN)
        if (token.isNullOrBlank()) return GmailAuthStatus.DISCONNECTED
        val expiry = credentialStore.getSecret(SecureCredentialStore.SECRET_GMAIL_TOKEN_EXPIRY)?.toLongOrNull() ?: 0L
        return if (expiry > System.currentTimeMillis()) GmailAuthStatus.TOKEN_VALID else GmailAuthStatus.TOKEN_EXPIRED
    }

    fun isConnected(): Boolean =
        _authStatus.value == GmailAuthStatus.TOKEN_VALID || !credentialStore.getSecret(SecureCredentialStore.SECRET_GMAIL_ACCESS_TOKEN).isNullOrBlank()

    /**
     * Initiates real Google OAuth 2.0 (`gmail.readonly`) authorization.
     * If user consent is required, emits [pendingConsentIntent] for Compose ActivityResult launcher.
     * If silently authorized, immediately stores token encrypted and syncs inbox.
     */
    suspend fun connectAndSync(): Result<List<GmailItem>> = withContext(Dispatchers.IO) {
        _authStatus.value = GmailAuthStatus.CONNECTING
        _lastSyncError.value = null
        publishDiagnostics()

        when (val fetchRes = tokenProvider.requestAccessToken()) {
            is GmailTokenFetchResult.AccessToken -> {
                saveTokenEncrypted(fetchRes.token, fetchRes.expiresAtMs)
                _pendingConsentIntent.value = null
                _authStatus.value = GmailAuthStatus.TOKEN_VALID
                publishDiagnostics()
                fetchInboxMessages(allowSilentRefresh = false)
            }
            is GmailTokenFetchResult.ConsentRequired -> {
                _pendingConsentIntent.value = fetchRes.pendingIntent
                _authStatus.value = GmailAuthStatus.NEEDS_CONSENT
                val msg = "Google consent required for read-only Gmail access."
                _lastSyncError.value = msg
                publishDiagnostics()
                Result.failure(IllegalStateException(msg))
            }
            is GmailTokenFetchResult.Failure -> {
                _authStatus.value = GmailAuthStatus.ERROR
                _lastSyncError.value = fetchRes.reason
                publishDiagnostics()
                Result.failure(IllegalStateException(fetchRes.reason))
            }
        }
    }

    fun consumePendingConsentIntent() {
        _pendingConsentIntent.value = null
    }

    /**
     * Completes interactive Google OAuth consent after ActivityResult returns.
     */
    suspend fun handleConsentActivityResult(data: Intent?): Result<List<GmailItem>> = withContext(Dispatchers.IO) {
        _pendingConsentIntent.value = null
        val tokenRes = tokenProvider.extractTokenFromActivityResult(data)
        if (tokenRes.isFailure) {
            val err = tokenRes.exceptionOrNull()?.message ?: "Gmail OAuth consent was cancelled or failed."
            _authStatus.value = GmailAuthStatus.ERROR
            _lastSyncError.value = err
            publishDiagnostics()
            return@withContext Result.failure(IllegalStateException(err))
        }
        val token = tokenRes.getOrThrow()
        saveTokenEncrypted(token, System.currentTimeMillis() + 50L * 60L * 1000L)
        _authStatus.value = GmailAuthStatus.TOKEN_VALID
        _lastSyncError.value = null
        publishDiagnostics()
        fetchInboxMessages(allowSilentRefresh = false)
    }

    /**
     * Fetches real Gmail messages via `users/me/messages` -> `users/me/messages/{id}?format=full`.
     * Automatically performs silent OAuth token refresh on local expiry or HTTP 401!
     */
    suspend fun fetchInboxMessages(
        maxResults: Int = 15,
        query: String? = null,
        allowSilentRefresh: Boolean = true
    ): Result<List<GmailItem>> = withContext(Dispatchers.IO) {
        if (!eventEngine.isNetworkAvailable()) {
            val err = "Device offline. Cannot refresh Gmail inbox."
            _lastSyncError.value = err
            publishDiagnostics()
            return@withContext Result.failure(IllegalStateException(err))
        }

        _isSyncing.value = true
        try {
            var token = getValidOrRefreshedToken(allowSilentRefresh)
                ?: return@withContext Result.failure(
                    IllegalStateException(_lastSyncError.value ?: "Gmail not authorized. Connect Gmail to read your inbox.")
                )

            // 1. Fetch profile email address (and verify token validity)
            var profileRes = apiClient.fetchProfile(token)
            if (profileRes.isFailure && profileRes.exceptionOrNull() is GmailAuthExpiredException && allowSilentRefresh) {
                Log.i(TAG, "Gmail token returned HTTP 401; attempting silent OAuth refresh.")
                val refreshed = attemptSilentTokenRefresh()
                if (refreshed != null) {
                    token = refreshed
                    profileRes = apiClient.fetchProfile(token)
                } else {
                    _authStatus.value = GmailAuthStatus.TOKEN_EXPIRED
                    val err = "Gmail session expired. Tap Connect Gmail to re-authorize."
                    _lastSyncError.value = err
                    publishDiagnostics()
                    return@withContext Result.failure(GmailAuthExpiredException(err))
                }
            }

            profileRes.getOrNull()?.let { profile ->
                if (profile.emailAddress.isNotBlank()) {
                    _accountEmail.value = profile.emailAddress
                    credentialStore.putSecret(SecureCredentialStore.SECRET_GMAIL_ACCOUNT_EMAIL, profile.emailAddress)
                }
            }

            // 2. Fetch message IDs via messages.list
            var listRes = apiClient.listMessageIds(token, maxResults = maxResults, query = query)
            if (listRes.isFailure && listRes.exceptionOrNull() is GmailAuthExpiredException && allowSilentRefresh) {
                val refreshed = attemptSilentTokenRefresh()
                if (refreshed != null) {
                    token = refreshed
                    listRes = apiClient.listMessageIds(token, maxResults = maxResults, query = query)
                }
            }

            if (listRes.isFailure) {
                val ex = listRes.exceptionOrNull()
                if (ex is GmailAuthExpiredException) {
                    _authStatus.value = GmailAuthStatus.TOKEN_EXPIRED
                } else {
                    _authStatus.value = GmailAuthStatus.ERROR
                }
                val err = ex?.message ?: "Failed to list Gmail messages."
                _lastSyncError.value = err
                publishDiagnostics()
                return@withContext Result.failure(ex ?: IllegalStateException(err))
            }

            // 3. Fetch full MIME payloads via messages.get?format=full and decode via GmailMimeParser
            val ids = listRes.getOrThrow()
            val parsedMessages = mutableListOf<GmailItem>()
            for (msgId in ids) {
                val fullRes = apiClient.fetchMessageFull(token, msgId)
                fullRes.getOrNull()?.let { parsedMessages.add(it) }
            }

            _emails.value = parsedMessages
            _authStatus.value = GmailAuthStatus.TOKEN_VALID
            _lastSyncError.value = null
            _lastSyncedAt.value = System.currentTimeMillis()
            publishDiagnostics()

            // Store sanitized high-level inbox metadata strictly in LOCAL_ONLY owner boundary
            recordInboxSummaryLocally(parsedMessages)

            CentralPermissionEngine.getInstance(context).recordAudit(
                actionType = "GMAIL_READ_SYNC",
                integration = "GMAIL_READONLY",
                target = _accountEmail.value ?: "owner",
                details = "Synced ${parsedMessages.size} Gmail messages into owner LOCAL_ONLY context.",
                riskCategory = "CATEGORY_A",
                outcome = "SUCCESS"
            )
            Result.success(parsedMessages)
        } finally {
            _isSyncing.value = false
        }
    }

    private suspend fun getValidOrRefreshedToken(allowSilentRefresh: Boolean): String? {
        val cached = credentialStore.getSecret(SecureCredentialStore.SECRET_GMAIL_ACCESS_TOKEN)
        val expiry = credentialStore.getSecret(SecureCredentialStore.SECRET_GMAIL_TOKEN_EXPIRY)?.toLongOrNull() ?: 0L
        if (!cached.isNullOrBlank() && expiry > System.currentTimeMillis() + 30_000L) {
            return cached
        }
        return if (allowSilentRefresh) attemptSilentTokenRefresh() else cached
    }

    private suspend fun attemptSilentTokenRefresh(): String? {
        return when (val res = tokenProvider.requestAccessToken()) {
            is GmailTokenFetchResult.AccessToken -> {
                saveTokenEncrypted(res.token, res.expiresAtMs)
                _authStatus.value = GmailAuthStatus.TOKEN_VALID
                res.token
            }
            is GmailTokenFetchResult.ConsentRequired -> {
                _pendingConsentIntent.value = res.pendingIntent
                _authStatus.value = GmailAuthStatus.NEEDS_CONSENT
                _lastSyncError.value = "Gmail access needs user consent."
                null
            }
            is GmailTokenFetchResult.Failure -> {
                _authStatus.value = GmailAuthStatus.TOKEN_EXPIRED
                _lastSyncError.value = res.reason
                null
            }
        }
    }

    private fun saveTokenEncrypted(token: String, expiresAtMs: Long) {
        credentialStore.putSecret(SecureCredentialStore.SECRET_GMAIL_ACCESS_TOKEN, token)
        credentialStore.putSecret(SecureCredentialStore.SECRET_GMAIL_TOKEN_EXPIRY, expiresAtMs.toString())
    }

    /**
     * Strictly stores Gmail inbox summaries under MemoryBoundary.LOCAL_ONLY
     * so WhatsApp and Telegram bots/contacts can NEVER retrieve owner email data.
     */
    private suspend fun recordInboxSummaryLocally(items: List<GmailItem>) {
        val unread = items.filter { it.isUnread }.take(3)
        if (unread.isEmpty()) return
        val summary = unread.joinToString("; ") { "${it.sender}: ${it.subject}" }.take(220)
        runCatching {
            HybridMemoryManager.getInstance(context).recordMemory(
                content = "Owner Gmail unread summary: $summary",
                category = MemoryCategory.INTEGRATION_CONTEXT,
                sourceContext = "Gmail Read-Only Sync",
                contextBoundary = MemoryBoundary.LOCAL_ONLY,
                sourceId = "gmail_owner_local"
            )
        }
    }

    /**
     * Builds concise private Gmail context strictly for owner-facing CHRONOS Command Console queries.
     * NEVER invoke from WhatsApp, Telegram Bot, or Telegram Personal reply pipelines.
     */
    fun buildOwnerLocalGmailContext(maxEmails: Int = 6): String {
        val current = _emails.value.take(maxEmails)
        if (current.isEmpty()) {
            return "Gmail status: ${_authStatus.value.label}. No live emails synced yet."
        }
        return buildString {
            appendLine("Owner Gmail Inbox (${_accountEmail.value ?: "Connected Account"}, read-only):")
            current.forEachIndexed { idx, mail ->
                val unreadTag = if (mail.isUnread) "[UNREAD] " else ""
                appendLine("${idx + 1}. $unreadTag From: ${mail.sender} | Subject: ${mail.subject} | Time: ${mail.timestamp}")
                appendLine("   Summary: ${mail.body.take(180).replace("\n", " ")}")
            }
        }
    }

    fun markEmailReadLocally(emailId: String) {
        _emails.value = _emails.value.map { if (it.id == emailId) it.copy(isUnread = false) else it }
    }

    fun disconnect() {
        credentialStore.removeSecret(SecureCredentialStore.SECRET_GMAIL_ACCESS_TOKEN)
        credentialStore.removeSecret(SecureCredentialStore.SECRET_GMAIL_ACCOUNT_EMAIL)
        credentialStore.removeSecret(SecureCredentialStore.SECRET_GMAIL_TOKEN_EXPIRY)
        _accountEmail.value = null
        _emails.value = emptyList()
        _pendingConsentIntent.value = null
        _lastSyncError.value = null
        _lastSyncedAt.value = 0L
        _authStatus.value = GmailAuthStatus.DISCONNECTED
        publishDiagnostics()
    }

    private fun publishDiagnostics() {
        diagnostics.updateGmailStatus(
            tokenStatus = _authStatus.value.label,
            accountEmail = _accountEmail.value ?: "Not Connected",
            syncedCount = _emails.value.size,
            lastSyncedAt = _lastSyncedAt.value,
            error = _lastSyncError.value ?: ""
        )
    }

    companion object {
        @Volatile
        private var instance: GmailIntegrationManager? = null

        fun getInstance(context: Context): GmailIntegrationManager {
            return instance ?: synchronized(this) {
                instance ?: GmailIntegrationManager(context.applicationContext).also { instance = it }
            }
        }
    }
}
