package com.thakku.assistant.gmail

import com.thakku.assistant.workspace.GmailItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class GmailAuthExpiredException(message: String) : Exception(message)
class GmailApiException(val httpCode: Int, message: String) : Exception(message)

data class GmailProfileInfo(
    val emailAddress: String,
    val messagesTotal: Int,
    val threadsTotal: Int
)

/**
 * Real Gmail REST API v1 read-only client (`gmail.readonly` scope).
 * Executes `users/me/profile`, `users/me/messages`, and `users/me/messages/{id}?format=full`.
 * Throws [GmailAuthExpiredException] on HTTP 401 so [GmailIntegrationManager] can trigger silent refresh.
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
                threadsTotal = json.optInt("threadsTotal", 0)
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
        val url = "$GMAIL_BASE_URL/users/me/messages/$messageId?format=full"
        executeGetJson(url, accessToken).map { json ->
            GmailMimeParser.parseMessage(json)
        }
    }

    private fun executeGetJson(url: String, accessToken: String): Result<JSONObject> {
        return try {
            val request = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $accessToken")
                .header("Accept", "application/json")
                .get()
                .build()

            httpClient.newCall(request).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                when {
                    response.code == 401 -> {
                        Result.failure(GmailAuthExpiredException("Gmail OAuth token expired or revoked (HTTP 401)."))
                    }
                    response.code == 403 -> {
                        Result.failure(GmailApiException(403, "Gmail API access forbidden (HTTP 403). Verify gmail.readonly scope consent."))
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

    companion object {
        private const val GMAIL_BASE_URL = "https://gmail.googleapis.com/gmail/v1"
    }
}
