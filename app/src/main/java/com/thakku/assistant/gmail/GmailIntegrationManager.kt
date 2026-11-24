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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import kotlin.coroutines.resume

private const val TAG = "GmailIntegrationMgr"
private const val SYNC_PREFS_NAME = "chronos_gmail_sync_state_v1"
private const val KEY_LAST_HISTORY_ID = "gmail_last_history_id"
private const val KEY_LAST_SYNCED_EPOCH_MS = "gmail_last_synced_epoch_ms"
private const val KEY_CACHED_EMAILS_JSON = "gmail_cached_emails_json"
private const val MAX_CACHED_EMAILS = 30
private const val TOKEN_REFRESH_LEAD_MS = 60_000L

enum class GmailAuthStatus(val label: String) {
    DISCONNECTED("Not Connected"),
    CONNECTING("Authorizing..."),
    NEEDS_CONSENT("Consent Required"),
    TOKEN_VALID("Token Valid"),
    TOKEN_EXPIRED("Refresh Required"),
    OFFLINE("Offline"),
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
 * Hardened Gmail Read Pipeline Manager (Module B).
 *
 * Optimizations & Guarantees:
 * - Strictly read-only OAuth scope (`gmail.readonly`), tokens encrypted in Android Keystore.
 * - Single-flight silent OAuth refresh on expiry or HTTP 401 with strict max-1-retry guard
 *   so sessions never drop unexpectedly or enter infinite retry loops.
 * - Clear UI health states: `Token Valid`, `Refresh Required`, `Offline`, `Consent Required`.
 * - Incremental sync via cached `historyId` (`users/me/history`) and timestamp fallback watermark
 *   so CHRONOS only fetches newly arrived threads rather than re-downloading the full inbox.
 * - Bounded concurrent batch fetching and strict `MemoryBoundary.LOCAL_ONLY` owner isolation
 *   (Gmail data is NEVER exposed to WhatsApp or Telegram contacts).
 */
class GmailIntegrationManager(
    private val context: Context,
    private val apiClient: GmailApiClient = GmailApiClient(),
    private val tokenProvider: GmailTokenProvider = PlayServicesGmailTokenProvider(context)
) {
    private val credentialStore = SecureCredentialStore.getInstance(context)
    private val diagnostics = BackgroundDiagnosticTracker.getInstance(context)
    private val eventEngine = BackgroundEventEngine.getInstance(context)
    private val syncPrefs = context.getSharedPreferences(SYNC_PREFS_NAME, Context.MODE_PRIVATE)
    private val refreshMutex = Mutex()
    private val syncMutex = Mutex()

    private val _authStatus = MutableStateFlow(loadInitialStatus())
    val authStatus: StateFlow<GmailAuthStatus> = _authStatus.asStateFlow()

    private val _accountEmail = MutableStateFlow(
        credentialStore.getSecret(SecureCredentialStore.SECRET_GMAIL_ACCOUNT_EMAIL)
    )
    val accountEmail: StateFlow<String?> = _accountEmail.asStateFlow()

    private val _emails = MutableStateFlow<List<GmailItem>>(loadCachedEmails())
    val emails: StateFlow<List<GmailItem>> = _emails.asStateFlow()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val _lastSyncError = MutableStateFlow<String?>(null)
    val lastSyncError: StateFlow<String?> = _lastSyncError.asStateFlow()

    private val _lastSyncedAt = MutableStateFlow(syncPrefs.getLong(KEY_LAST_SYNCED_EPOCH_MS, 0L))
    val lastSyncedAt: StateFlow<Long> = _lastSyncedAt.asStateFlow()

    private val _lastHistoryId = MutableStateFlow(syncPrefs.getString(KEY_LAST_HISTORY_ID, null))
    val lastHistoryId: StateFlow<String?> = _lastHistoryId.asStateFlow()

    private val _pendingConsentIntent = MutableStateFlow<PendingIntent?>(null)
    val pendingConsentIntent: StateFlow<PendingIntent?> = _pendingConsentIntent.asStateFlow()

    init {
        publishDiagnostics()
    }

    private fun loadInitialStatus(): GmailAuthStatus {
        val token = credentialStore.getSecret(SecureCredentialStore.SECRET_GMAIL_ACCESS_TOKEN)
        if (token.isNullOrBlank()) return GmailAuthStatus.DISCONNECTED
        if (!eventEngine.isNetworkAvailable()) return GmailAuthStatus.OFFLINE
        val expiry = credentialStore.getSecret(SecureCredentialStore.SECRET_GMAIL_TOKEN_EXPIRY)?.toLongOrNull() ?: 0L
        return if (expiry > System.currentTimeMillis()) GmailAuthStatus.TOKEN_VALID else GmailAuthStatus.TOKEN_EXPIRED
    }

    fun isConnected(): Boolean =
        _authStatus.value == GmailAuthStatus.TOKEN_VALID ||
            _authStatus.value == GmailAuthStatus.OFFLINE ||
            !credentialStore.getSecret(SecureCredentialStore.SECRET_GMAIL_ACCESS_TOKEN).isNullOrBlank()

    /**
     * Initiates real Google OAuth 2.0 (`gmail.readonly`) authorization.
     * If user consent is required, emits [pendingConsentIntent] for Compose ActivityResult launcher.
     * If silently authorized, immediately stores token encrypted and syncs inbox.
     */
    suspend fun connectAndSync(): Result<List<GmailItem>> = withContext(Dispatchers.IO) {
        if (!eventEngine.isNetworkAvailable()) {
            _authStatus.value = GmailAuthStatus.OFFLINE
            val err = "Device offline. Reconnect to authorize or sync Gmail."
            _lastSyncError.value = err
            publishDiagnostics()
            return@withContext Result.failure(IllegalStateException(err))
        }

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
     * Incremental Gmail inbox sync:
     * 1. Checks connectivity first -> sets [GmailAuthStatus.OFFLINE] without dropping session/cache.
     * 2. Uses single-flight silent refresh with strict max-1-retry per sync cycle on HTTP 401.
     * 3. Uses cached `historyId` (`users/me/history`) whenever available so unchanged inboxes perform
     *    zero message downloads, and active inboxes fetch only newly arrived unread messages.
     * 4. Batches message downloads cleanly and persists sanitized summaries strictly in LOCAL_ONLY memory.
     */
    suspend fun fetchInboxMessages(
        maxResults: Int = 15,
        query: String? = null,
        allowSilentRefresh: Boolean = true,
        forceFullSync: Boolean = false
    ): Result<List<GmailItem>> = withContext(Dispatchers.IO) {
        if (!eventEngine.isNetworkAvailable()) {
            if (!credentialStore.getSecret(SecureCredentialStore.SECRET_GMAIL_ACCESS_TOKEN).isNullOrBlank()) {
                _authStatus.value = GmailAuthStatus.OFFLINE
            }
            val err = "Device offline. Showing ${_emails.value.size} cached emails."
            _lastSyncError.value = err
            publishDiagnostics()
            return@withContext Result.failure(IllegalStateException(err))
        }

        syncMutex.withLock {
            _isSyncing.value = true
            try {
                // Track whether we have already silently refreshed inside this sync pass (prevents infinite loops)
                var refreshUsedThisSync = false

                var token = getValidOrRefreshedToken(
                    allowSilentRefresh = allowSilentRefresh,
                    onRefreshConsumed = { refreshUsedThisSync = true }
                ) ?: return@withLock Result.failure(
                    IllegalStateException(_lastSyncError.value ?: "Gmail not authorized. Connect Gmail to read your inbox.")
                )

                suspend fun <T> withSingle401Retry(call: suspend (String) -> Result<T>): Result<T> {
                    val first = call(token)
                    if (first.isFailure &&
                        first.exceptionOrNull() is GmailAuthExpiredException &&
                        allowSilentRefresh &&
                        !refreshUsedThisSync
                    ) {
                        refreshUsedThisSync = true
                        Log.i(TAG, "Gmail API returned HTTP 401; executing bounded single silent OAuth refresh.")
                        val refreshed = attemptSilentTokenRefresh(rejectedToken = token)
                        if (refreshed != null) {
                            token = refreshed
                            return call(token)
                        }
                    }
                    return first
                }

                // 1. Fetch profile email address & current mailbox historyId
                val profileRes = withSingle401Retry { t -> apiClient.fetchProfile(t) }
                if (profileRes.isFailure) {
                    return@withLock handleSyncFailure(profileRes.exceptionOrNull(), "Failed to verify Gmail profile.")
                }

                val profile = profileRes.getOrThrow()
                if (profile.emailAddress.isNotBlank()) {
                    _accountEmail.value = profile.emailAddress
                    credentialStore.putSecret(SecureCredentialStore.SECRET_GMAIL_ACCOUNT_EMAIL, profile.emailAddress)
                }

                val cachedHistoryId = syncPrefs.getString(KEY_LAST_HISTORY_ID, null)?.takeIf { it.isNotBlank() }
                val existingEmails = _emails.value
                val existingById = existingEmails.associateBy { it.id }

                // 2. Fast-path no-op when historyId is unchanged and we already have cached emails
                if (!forceFullSync &&
                    query.isNullOrBlank() &&
                    cachedHistoryId != null &&
                    profile.historyId.isNotBlank() &&
                    profile.historyId == cachedHistoryId &&
                    existingEmails.isNotEmpty()
                ) {
                    Log.d(TAG, "Gmail historyId ($cachedHistoryId) unchanged; skipping redundant inbox fetch.")
                    markSyncSucceeded(existingEmails, profile.historyId)
                    return@withLock Result.success(existingEmails)
                }

                // 3. Determine newly arrived message IDs (incremental historyId first -> timestamp/list fallback)
                var newIdsToFetch: List<String>? = null
                var updatedHistoryId = profile.historyId.ifBlank { cachedHistoryId }
                var incrementalMerge = false

                if (!forceFullSync && query.isNullOrBlank() && cachedHistoryId != null && existingEmails.isNotEmpty()) {
                    val historyRes = withSingle401Retry { t ->
                        apiClient.fetchHistoryAddedMessageIds(t, startHistoryId = cachedHistoryId, maxResults = maxResults)
                    }
                    if (historyRes.isSuccess) {
                        val delta = historyRes.getOrThrow()
                        updatedHistoryId = delta.latestHistoryId ?: updatedHistoryId
                        newIdsToFetch = delta.addedMessageIds.filterNot { existingById.containsKey(it) }
                        incrementalMerge = true
                    } else {
                        val ex = historyRes.exceptionOrNull()
                        if (ex is GmailAuthExpiredException) {
                            return@withLock handleSyncFailure(ex, "Gmail session expired.")
                        }
                        if (ex is GmailHistoryExpiredException) {
                            Log.i(TAG, "Cached Gmail historyId expired (404); falling back to incremental list sync.")
                        } else {
                            Log.w(TAG, "History delta unavailable (${ex?.message}); falling back to listMessageIds.")
                        }
                    }
                }

                if (newIdsToFetch == null) {
                    val effectiveQuery = if (!forceFullSync && query.isNullOrBlank() && existingEmails.isNotEmpty()) {
                        val lastSyncEpochSec = (syncPrefs.getLong(KEY_LAST_SYNCED_EPOCH_MS, 0L) / 1000L) - 60L
                        if (lastSyncEpochSec > 0L) "is:unread after:$lastSyncEpochSec" else null
                    } else {
                        query
                    }

                    val listRes = withSingle401Retry { t ->
                        apiClient.listMessageIds(t, maxResults = maxResults, query = effectiveQuery)
                    }
                    if (listRes.isFailure) {
                        return@withLock handleSyncFailure(listRes.exceptionOrNull(), "Failed to list Gmail messages.")
                    }

                    val listedIds = listRes.getOrThrow()
                    if (!effectiveQuery.isNullOrBlank() && query.isNullOrBlank() && existingEmails.isNotEmpty()) {
                        incrementalMerge = true
                        newIdsToFetch = listedIds.filterNot { existingById.containsKey(it) }
                    } else {
                        newIdsToFetch = listedIds
                    }
                }

                // 4. Batch-fetch only uncached/new messages with bounded concurrency
                val idsRequiringNetwork = newIdsToFetch.filterNot { existingById.containsKey(it) }.take(maxResults)
                val fetchedById = LinkedHashMap<String, GmailItem>()

                if (idsRequiringNetwork.isNotEmpty()) {
                    var batchResults = apiClient.fetchMessagesBatch(token, idsRequiringNetwork)
                    val hit401InBatch = batchResults.any { it.exceptionOrNull() is GmailAuthExpiredException }
                    if (hit401InBatch && allowSilentRefresh && !refreshUsedThisSync) {
                        refreshUsedThisSync = true
                        val refreshed = attemptSilentTokenRefresh(rejectedToken = token)
                        if (refreshed != null) {
                            token = refreshed
                            batchResults = apiClient.fetchMessagesBatch(token, idsRequiringNetwork)
                        } else {
                            return@withLock handleSyncFailure(
                                GmailAuthExpiredException("Gmail session expired during batch fetch."),
                                "Gmail session expired. Tap Connect Gmail to refresh."
                            )
                        }
                    } else if (hit401InBatch) {
                        return@withLock handleSyncFailure(
                            GmailAuthExpiredException("Gmail OAuth token rejected (HTTP 401)."),
                            "Refresh required for Gmail read-only access."
                        )
                    }

                    batchResults.forEach { res ->
                        res.getOrNull()?.let { item ->
                            fetchedById[item.id] = item
                        }
                    }
                }

                // 5. Merge newly fetched items cleanly with cached list without duplicates
                val finalMessages = if (incrementalMerge) {
                    val newlyParsed = newIdsToFetch.mapNotNull { id -> fetchedById[id] }
                    val merged = LinkedHashMap<String, GmailItem>()
                    newlyParsed.forEach { merged[it.id] = it }
                    existingEmails.forEach { if (!merged.containsKey(it.id)) merged[it.id] = it }
                    merged.values.take(MAX_CACHED_EMAILS)
                } else {
                    val ordered = newIdsToFetch.mapNotNull { id -> fetchedById[id] ?: existingById[id] }
                    ordered.take(MAX_CACHED_EMAILS)
                }

                markSyncSucceeded(finalMessages, updatedHistoryId)

                // Store sanitized high-level inbox metadata strictly in LOCAL_ONLY owner boundary
                recordInboxSummaryLocally(finalMessages)

                CentralPermissionEngine.getInstance(context).recordAudit(
                    actionType = if (incrementalMerge) "GMAIL_INCREMENTAL_SYNC" else "GMAIL_READ_SYNC",
                    integration = "GMAIL_READONLY",
                    target = _accountEmail.value ?: "owner",
                    details = "Synced ${fetchedById.size} new Gmail messages (${finalMessages.size} cached, historyId=${updatedHistoryId ?: "none"}) into LOCAL_ONLY context.",
                    riskCategory = "CATEGORY_A",
                    outcome = "SUCCESS"
                )
                Result.success(finalMessages)
            } finally {
                _isSyncing.value = false
            }
        }
    }

    private fun markSyncSucceeded(messages: List<GmailItem>, historyId: String?) {
        val nowMs = System.currentTimeMillis()
        _emails.value = messages
        _authStatus.value = GmailAuthStatus.TOKEN_VALID
        _lastSyncError.value = null
        _lastSyncedAt.value = nowMs
        if (!historyId.isNullOrBlank()) {
            _lastHistoryId.value = historyId
        }
        persistSyncState(messages, historyId, nowMs)
        publishDiagnostics()
    }

    private fun handleSyncFailure(ex: Throwable?, fallbackMsg: String): Result<List<GmailItem>> {
        val isOfflineError = !eventEngine.isNetworkAvailable() ||
            ex is java.net.UnknownHostException ||
            ex is java.net.ConnectException ||
            ex is java.net.SocketTimeoutException
        _authStatus.value = when {
            ex is GmailAuthExpiredException -> GmailAuthStatus.TOKEN_EXPIRED
            isOfflineError -> GmailAuthStatus.OFFLINE
            else -> GmailAuthStatus.ERROR
        }
        val err = when {
            ex is GmailAuthExpiredException -> "Refresh required: Gmail OAuth session expired. Tap Connect Gmail to re-authorize."
            isOfflineError -> "Offline: unable to reach Gmail servers."
            else -> ex?.message ?: fallbackMsg
        }
        _lastSyncError.value = err
        publishDiagnostics()
        return Result.failure(ex ?: IllegalStateException(err))
    }

    private suspend fun getValidOrRefreshedToken(
        allowSilentRefresh: Boolean,
        onRefreshConsumed: () -> Unit
    ): String? {
        val cached = credentialStore.getSecret(SecureCredentialStore.SECRET_GMAIL_ACCESS_TOKEN)
        val expiry = credentialStore.getSecret(SecureCredentialStore.SECRET_GMAIL_TOKEN_EXPIRY)?.toLongOrNull() ?: 0L
        if (!cached.isNullOrBlank() && expiry > System.currentTimeMillis() + TOKEN_REFRESH_LEAD_MS) {
            return cached
        }
        if (!allowSilentRefresh) return cached
        onRefreshConsumed()
        return attemptSilentTokenRefresh()
    }

    /**
     * Single-flight silent OAuth refresh guarded by [refreshMutex] so concurrent callers
     * share one refresh instead of triggering parallel auth storms.
     */
    private suspend fun attemptSilentTokenRefresh(rejectedToken: String? = null): String? = refreshMutex.withLock {
        val freshCached = credentialStore.getSecret(SecureCredentialStore.SECRET_GMAIL_ACCESS_TOKEN)
        val freshExpiry = credentialStore.getSecret(SecureCredentialStore.SECRET_GMAIL_TOKEN_EXPIRY)?.toLongOrNull() ?: 0L
        if (!freshCached.isNullOrBlank() &&
            freshCached != rejectedToken &&
            freshExpiry > System.currentTimeMillis() + TOKEN_REFRESH_LEAD_MS
        ) {
            return@withLock freshCached
        }
        when (val res = tokenProvider.requestAccessToken()) {
            is GmailTokenFetchResult.AccessToken -> {
                saveTokenEncrypted(res.token, res.expiresAtMs)
                _authStatus.value = GmailAuthStatus.TOKEN_VALID
                _lastSyncError.value = null
                publishDiagnostics()
                res.token
            }
            is GmailTokenFetchResult.ConsentRequired -> {
                _pendingConsentIntent.value = res.pendingIntent
                _authStatus.value = GmailAuthStatus.NEEDS_CONSENT
                _lastSyncError.value = "Gmail access needs user consent."
                publishDiagnostics()
                null
            }
            is GmailTokenFetchResult.Failure -> {
                _authStatus.value = GmailAuthStatus.TOKEN_EXPIRED
                _lastSyncError.value = res.reason
                publishDiagnostics()
                null
            }
        }
    }

    private fun saveTokenEncrypted(token: String, expiresAtMs: Long) {
        credentialStore.putSecret(SecureCredentialStore.SECRET_GMAIL_ACCESS_TOKEN, token)
        credentialStore.putSecret(SecureCredentialStore.SECRET_GMAIL_TOKEN_EXPIRY, expiresAtMs.toString())
    }

    private fun persistSyncState(messages: List<GmailItem>, historyId: String?, syncedAtMs: Long) {
        val arr = JSONArray()
        messages.take(MAX_CACHED_EMAILS).forEach { m ->
            arr.put(
                JSONObject().apply {
                    put("id", m.id)
                    put("threadId", m.threadId)
                    put("sender", m.sender)
                    put("senderEmail", m.senderEmail)
                    put("subject", m.subject)
                    put("snippet", m.snippet)
                    put("body", m.body.take(1_500))
                    put("timestamp", m.timestamp)
                    put("isUnread", m.isUnread)
                }
            )
        }
        syncPrefs.edit().apply {
            if (!historyId.isNullOrBlank()) putString(KEY_LAST_HISTORY_ID, historyId)
            putLong(KEY_LAST_SYNCED_EPOCH_MS, syncedAtMs)
            putString(KEY_CACHED_EMAILS_JSON, arr.toString())
            apply()
        }
    }

    private fun loadCachedEmails(): List<GmailItem> {
        val raw = syncPrefs.getString(KEY_CACHED_EMAILS_JSON, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val list = ArrayList<GmailItem>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id", "")
                if (id.isBlank()) continue
                list.add(
                    GmailItem(
                        id = id,
                        threadId = o.optString("threadId", ""),
                        sender = o.optString("sender", "Unknown Sender"),
                        senderEmail = o.optString("senderEmail", ""),
                        subject = o.optString("subject", "(No Subject)"),
                        snippet = o.optString("snippet", ""),
                        body = o.optString("body", ""),
                        timestamp = o.optString("timestamp", "Recent"),
                        isUnread = o.optBoolean("isUnread", false)
                    )
                )
            }
            list
        }.getOrDefault(emptyList())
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
        val updated = _emails.value.map { if (it.id == emailId) it.copy(isUnread = false) else it }
        _emails.value = updated
        persistSyncState(updated, _lastHistoryId.value, _lastSyncedAt.value)
    }

    fun disconnect() {
        credentialStore.removeSecret(SecureCredentialStore.SECRET_GMAIL_ACCESS_TOKEN)
        credentialStore.removeSecret(SecureCredentialStore.SECRET_GMAIL_ACCOUNT_EMAIL)
        credentialStore.removeSecret(SecureCredentialStore.SECRET_GMAIL_TOKEN_EXPIRY)
        syncPrefs.edit().clear().apply()
        _accountEmail.value = null
        _emails.value = emptyList()
        _pendingConsentIntent.value = null
        _lastSyncError.value = null
        _lastSyncedAt.value = 0L
        _lastHistoryId.value = null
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
