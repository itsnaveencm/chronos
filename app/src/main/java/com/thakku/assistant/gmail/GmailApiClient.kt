package com.thakku.assistant.gmail

import com.thakku.assistant.workspace.GmailItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.ResponseBody
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class GmailAuthExpiredException(message: String) : Exception(message)
class GmailHistoryExpiredException(message: String) : Exception(message)
class GmailApiException(val httpCode: Int, message: String) : Exception(message)

data class GmailProfileInfo(
    val emailAddress: String,
    val messagesTotal: Int,
    val threadsTotal: Int,
    val historyId: String = ""
)

data class GmailHistoryDelta(
    val addedMessageIds: List<String>,
    val latestHistoryId: String?
)

/**
 * Hardened Gmail REST API v1 read-only client (`gmail.readonly` scope).
 *
 * Optimizations:
 * - Supports incremental sync via `users/me/profile` (`historyId`) and `users/me/history`.
 * - Caps HTTP response body reads to [MAX_RESPONSE_BODY_BYTES] to prevent memory spikes from
 *   oversized emails or attachments.
 * - Batches message fetches with bounded concurrency via [fetchMessagesBatch].
 * - Throws [GmailAuthExpiredException] on HTTP 401 and [GmailHistoryExpiredException] on stale historyId (HTTP 404).
 */
open class GmailApiClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()
) {
    open suspend fun fetchProfile(accessToken: String): Result<GmailProfileInfo> = withContext(Dispatchers.IO) {
        val url = "$GMAIL_BASE_URL/users/me/profile"
        executeGetJson(url, accessToken).map { json ->
            GmailProfileInfo(
                emailAddress = json.optString("emailAddress", ""),
                messagesTotal = json.optInt("messagesTotal", 0),
                threadsTotal = json.optInt("threadsTotal", 0),
                historyId = json.optString("historyId", "")
            )
        }
    }

    /**
     * Queries `users/me/history` starting from a cached [startHistoryId] so CHRONOS only fetches
     * newly arrived unread message IDs instead of re-downloading the entire inbox.
     */
    open suspend fun fetchHistoryAddedMessageIds(
        accessToken: String,
        startHistoryId: String,
        maxResults: Int = 25,
        labelId: String? = "UNREAD"
    ): Result<GmailHistoryDelta> = withContext(Dispatchers.IO) {
        val labelParam = if (!labelId.isNullOrBlank()) {
            "&labelId=" + URLEncoder.encode(labelId, "UTF-8")
        } else ""
        val url = "$GMAIL_BASE_URL/users/me/history?startHistoryId=${URLEncoder.encode(startHistoryId, "UTF-8")}" +
            "&historyTypes=messageAdded&maxResults=${maxResults.coerceIn(1, 50)}$labelParam"

        executeGetJson(url, accessToken, treat404AsHistoryExpired = true).map { json ->
            val latestHistory = json.optString("historyId", "").ifBlank { null }
            val historyArr = json.optJSONArray("history")
            val addedIds = LinkedHashSet<String>()
            if (historyArr != null) {
                for (i in 0 until historyArr.length()) {
                    val entry = historyArr.optJSONObject(i) ?: continue
                    val addedArr = entry.optJSONArray("messagesAdded") ?: continue
                    for (j in 0 until addedArr.length()) {
                        val msg = addedArr.optJSONObject(j)?.optJSONObject("message") ?: continue
                        val id = msg.optString("id", "")
                        if (id.isNotBlank()) {
                            addedIds.add(id)
                        }
                    }
                }
            }
            GmailHistoryDelta(
                addedMessageIds = addedIds.toList(),
                latestHistoryId = latestHistory
            )
        }
    }

    open suspend fun listMessageIds(
        accessToken: String,
        maxResults: Int = 15,
        query: String? = null
    ): Result<List<String>> = withContext(Dispatchers.IO) {
        val qParam = if (!query.isNullOrBlank()) {
            "&q=" + URLEncoder.encode(query, "UTF-8")
        } else ""
        val url = "$GMAIL_BASE_URL/users/me/messages?maxResults=${maxResults.coerceIn(1, 50)}$qParam"
        executeGetJson(url, accessToken).map { json ->
            val arr = json.optJSONArray("messages") ?: return@map emptyList()
            val ids = ArrayList<String>(arr.length())
            for (i in 0 until arr.length()) {
                val id = arr.optJSONObject(i)?.optString("id", "").orEmpty()
                if (id.isNotBlank()) ids.add(id)
            }
            ids
        }
    }

    open suspend fun fetchMessageFull(accessToken: String, messageId: String): Result<GmailItem> = withContext(Dispatchers.IO) {
        val encodedId = URLEncoder.encode(messageId, "UTF-8")
        val url = "$GMAIL_BASE_URL/users/me/messages/$encodedId?format=full"
        executeGetJson(url, accessToken).map { json ->
            GmailMimeParser.parseMessage(json)
        }
    }

    /**
     * Fetches a batch of messages concurrently using a bounded semaphore to avoid thread/memory spikes
     * while preserving input ordering.
     */
    open suspend fun fetchMessagesBatch(
        accessToken: String,
        messageIds: List<String>,
        maxConcurrency: Int = DEFAULT_BATCH_CONCURRENCY
    ): List<Result<GmailItem>> = withContext(Dispatchers.IO) {
        if (messageIds.isEmpty()) return@withContext emptyList()
        val semaphore = Semaphore(maxConcurrency.coerceIn(1, 6))
        coroutineScope {
            messageIds.map { id ->
                async {
                    semaphore.withPermit {
                        fetchMessageFull(accessToken, id)
                    }
                }
            }.awaitAll()
        }
    }

    private fun executeGetJson(
        url: String,
        accessToken: String,
        treat404AsHistoryExpired: Boolean = false
    ): Result<JSONObject> {
        return try {
            val request = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $accessToken")
                .header("Accept", "application/json")
                .get()
                .build()

            httpClient.newCall(request).execute().use { response ->
                val bodyStr = readCappedResponseBody(response.body, MAX_RESPONSE_BODY_BYTES)
                when {
                    response.code == 401 -> {
                        Result.failure(GmailAuthExpiredException("Gmail OAuth token expired or revoked (HTTP 401)."))
                    }
                    response.code == 403 -> {
                        Result.failure(GmailApiException(403, "Gmail API access forbidden (HTTP 403). Verify gmail.readonly scope consent."))
                    }
                    response.code == 404 && treat404AsHistoryExpired -> {
                        Result.failure(GmailHistoryExpiredException("Gmail historyId expired (HTTP 404); full incremental resync required."))
                    }
                    !response.isSuccessful -> {
                        val errDetail = runCatching {
                            JSONObject(bodyStr).optJSONObject("error")?.optString("message")
                        }.getOrNull() ?: "HTTP ${response.code}"
                        Result.failure(GmailApiException(response.code, "Gmail API error (${response.code}): $errDetail"))
                    }
                    else -> {
                        Result.success(JSONObject(bodyStr.ifBlank { "{}" }))
                    }
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    internal fun readCappedResponseBody(body: ResponseBody?, maxBytes: Int): String {
        if (body == null) return ""
        val input = body.byteStream()
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        while (total < maxBytes) {
            val toRead = minOf(buffer.size, maxBytes - total)
            val read = input.read(buffer, 0, toRead)
            if (read == -1) break
            out.write(buffer, 0, read)
            total += read
        }
        return out.toString(Charsets.UTF_8.name())
    }

    companion object {
        private const val GMAIL_BASE_URL = "https://gmail.googleapis.com/gmail/v1"
        const val MAX_RESPONSE_BODY_BYTES = 512 * 1024 // 512 KB cap per API call
        const val DEFAULT_BATCH_CONCURRENCY = 4
    }
}
