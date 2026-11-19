package com.thakku.assistant.telegram.bot

import android.util.Log
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

private const val TAG = "TelegramBotApiClient"

@JsonClass(generateAdapter = true)
data class TgUser(
    val id: Long,
    @Json(name = "is_bot") val isBot: Boolean,
    @Json(name = "first_name") val firstName: String,
    val username: String? = null
)

@JsonClass(generateAdapter = true)
data class TgChat(
    val id: Long,
    val type: String, // "private", "group", "supergroup", "channel"
    val title: String? = null,
    val username: String? = null,
    @Json(name = "first_name") val firstName: String? = null,
    @Json(name = "last_name") val lastName: String? = null
) {
    fun getDisplayName(): String = title ?: listOfNotNull(firstName, lastName).joinToString(" ").ifBlank { username ?: "Chat #$id" }
}

@JsonClass(generateAdapter = true)
data class TgMessage(
    @Json(name = "message_id") val messageId: Long,
    val from: TgUser? = null,
    val chat: TgChat,
    val date: Long,
    val text: String? = null,
    @Json(name = "reply_to_message") val replyToMessage: TgMessage? = null
)

@JsonClass(generateAdapter = true)
data class TgUpdate(
    @Json(name = "update_id") val updateId: Long,
    val message: TgMessage? = null,
    @Json(name = "edited_message") val editedMessage: TgMessage? = null
)

@JsonClass(generateAdapter = true)
data class TgWebhookInfo(
    val url: String = "",
    @Json(name = "has_custom_certificate") val hasCustomCertificate: Boolean = false,
    @Json(name = "pending_update_count") val pendingUpdateCount: Int = 0,
    @Json(name = "last_error_date") val lastErrorDate: Long? = null,
    @Json(name = "last_error_message") val lastErrorMessage: String? = null
)

@JsonClass(generateAdapter = true)
data class TgResponseParameters(
    @Json(name = "retry_after") val retryAfter: Int? = null
)

@JsonClass(generateAdapter = true)
data class TgResponse<T>(
    val ok: Boolean,
    val result: T? = null,
    val description: String? = null,
    @Json(name = "error_code") val errorCode: Int? = null,
    val parameters: TgResponseParameters? = null
)

class TelegramApiException(
    val errorCode: Int?,
    val retryAfterSec: Int? = null,
    override val message: String
) : Exception(message)

open class TelegramBotApiClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .build()

    private val moshi = Moshi.Builder()
        .add(KotlinJsonAdapterFactory())
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    open suspend fun getMe(token: String): Result<TgUser> = withContext(Dispatchers.IO) {
        try {
            val url = "https://api.telegram.org/bot$token/getMe"
            val request = Request.Builder().url(url).get().build()
            client.newCall(request).execute().use { response ->
                val body = response.body?.string() ?: ""
                val adapter = moshi.adapter<TgResponse<TgUser>>(
                    com.squareup.moshi.Types.newParameterizedType(TgResponse::class.java, TgUser::class.java)
                )
                val parsed = adapter.fromJson(body)

                if (parsed?.ok == true && parsed.result != null) {
                    Result.success(parsed.result)
                } else {
                    val code = parsed?.errorCode ?: response.code
                    val desc = parsed?.description ?: "Invalid Bot Token (HTTP $code)"
                    Result.failure(TelegramApiException(code, parsed?.parameters?.retryAfter, desc))
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "getMe error: ${e.javaClass.simpleName}")
            Result.failure(e)
        }
    }

    open suspend fun getWebhookInfo(token: String): Result<TgWebhookInfo> = withContext(Dispatchers.IO) {
        try {
            val url = "https://api.telegram.org/bot$token/getWebhookInfo"
            val request = Request.Builder().url(url).get().build()
            client.newCall(request).execute().use { response ->
                val body = response.body?.string() ?: ""
                val adapter = moshi.adapter<TgResponse<TgWebhookInfo>>(
                    com.squareup.moshi.Types.newParameterizedType(TgResponse::class.java, TgWebhookInfo::class.java)
                )
                val parsed = adapter.fromJson(body)
                if (parsed?.ok == true && parsed.result != null) {
                    Result.success(parsed.result)
                } else {
                    val code = parsed?.errorCode ?: response.code
                    Result.failure(TelegramApiException(code, message = parsed?.description ?: "getWebhookInfo failed (HTTP $code)"))
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "getWebhookInfo error: ${e.javaClass.simpleName}")
            Result.failure(e)
        }
    }

    open suspend fun deleteWebhook(token: String, dropPendingUpdates: Boolean = false): Result<Boolean> = withContext(Dispatchers.IO) {
        try {
            val url = "https://api.telegram.org/bot$token/deleteWebhook?drop_pending_updates=$dropPendingUpdates"
            val request = Request.Builder().url(url).post("{}".toRequestBody(jsonMediaType)).build()
            client.newCall(request).execute().use { response ->
                val body = response.body?.string() ?: ""
                val adapter = moshi.adapter<TgResponse<Boolean>>(
                    com.squareup.moshi.Types.newParameterizedType(TgResponse::class.java, Boolean::class.javaObjectType)
                )
                val parsed = adapter.fromJson(body)
                if (parsed?.ok == true) {
                    Result.success(parsed.result ?: true)
                } else {
                    val code = parsed?.errorCode ?: response.code
                    Result.failure(TelegramApiException(code, message = parsed?.description ?: "deleteWebhook failed (HTTP $code)"))
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "deleteWebhook error: ${e.javaClass.simpleName}")
            Result.failure(e)
        }
    }

    open suspend fun getUpdates(token: String, offset: Long = 0, timeoutSec: Int = 10): Result<List<TgUpdate>> = withContext(Dispatchers.IO) {
        try {
            val url = "https://api.telegram.org/bot$token/getUpdates?offset=$offset&timeout=$timeoutSec&allowed_updates=[\"message\",\"edited_message\"]"
            val request = Request.Builder().url(url).get().build()
            client.newCall(request).execute().use { response ->
                val body = response.body?.string() ?: ""
                val listType = com.squareup.moshi.Types.newParameterizedType(List::class.java, TgUpdate::class.java)
                val adapter = moshi.adapter<TgResponse<List<TgUpdate>>>(
                    com.squareup.moshi.Types.newParameterizedType(TgResponse::class.java, listType)
                )
                val parsed = adapter.fromJson(body)

                if (parsed?.ok == true && parsed.result != null) {
                    Result.success(parsed.result)
                } else {
                    val code = parsed?.errorCode ?: response.code
                    val desc = parsed?.description ?: "Failed to fetch updates (HTTP $code)"
                    Result.failure(TelegramApiException(code, parsed?.parameters?.retryAfter, desc))
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    open suspend fun sendMessage(
        token: String,
        chatId: String,
        text: String,
        replyToMessageId: Long? = null
    ): Result<TgMessage> = withContext(Dispatchers.IO) {
        try {
            val url = "https://api.telegram.org/bot$token/sendMessage"
            val payloadMap = mutableMapOf<String, Any>(
                "chat_id" to chatId,
                "text" to text
            )
            if (replyToMessageId != null) {
                payloadMap["reply_to_message_id"] = replyToMessageId
            }

            val jsonBody = moshi.adapter(Map::class.java).toJson(payloadMap)
            val request = Request.Builder()
                .url(url)
                .post(jsonBody.toRequestBody(jsonMediaType))
                .build()

            client.newCall(request).execute().use { response ->
                val body = response.body?.string() ?: ""
                val adapter = moshi.adapter<TgResponse<TgMessage>>(
                    com.squareup.moshi.Types.newParameterizedType(TgResponse::class.java, TgMessage::class.java)
                )
                val parsed = adapter.fromJson(body)

                if (parsed?.ok == true && parsed.result != null) {
                    Result.success(parsed.result)
                } else {
                    val code = parsed?.errorCode ?: response.code
                    val desc = parsed?.description ?: "Send message failed (HTTP $code)"
                    Result.failure(TelegramApiException(code, parsed?.parameters?.retryAfter, desc))
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "sendMessage error: ${e.javaClass.simpleName}")
            Result.failure(e)
        }
    }
}
