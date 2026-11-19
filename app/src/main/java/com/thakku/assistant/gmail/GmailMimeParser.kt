package com.thakku.assistant.gmail

import android.util.Base64
import com.thakku.assistant.workspace.GmailItem
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Parses Gmail REST API v1 `users.messages.get?format=full` JSON responses.
 * Handles Base64URL payloads, recursive `multipart/alternative` and `multipart/mixed`
 * MIME hierarchies, `text/plain` preference, and clean HTML-to-text fallback.
 */
object GmailMimeParser {

    fun parseMessage(messageJson: JSONObject): GmailItem {
        val id = messageJson.optString("id", "")
        val threadId = messageJson.optString("threadId", "")
        val snippet = decodeHtmlEntities(messageJson.optString("snippet", "")).trim()
        val internalDateMs = messageJson.optString("internalDate", "0").toLongOrNull() ?: 0L

        val labelIds = mutableSetOf<String>()
        val labelsArray = messageJson.optJSONArray("labelIds")
        if (labelsArray != null) {
            for (i in 0 until labelsArray.length()) {
                labelIds.add(labelsArray.optString(i))
            }
        }
        val isUnread = labelIds.contains("UNREAD")

        val payload = messageJson.optJSONObject("payload")
        val headersMap = extractHeaders(payload?.optJSONArray("headers"))

        val rawFrom = headersMap["from"].orEmpty()
        val (senderName, senderEmail) = parseSenderHeader(rawFrom)
        val subject = headersMap["subject"].orEmpty().ifBlank { "(No Subject)" }
        val dateHeader = headersMap["date"].orEmpty()
        val formattedTime = formatTimestamp(internalDateMs, dateHeader)

        val cleanBody = if (payload != null) {
            extractCleanBody(payload).ifBlank { snippet }
        } else {
            snippet
        }

        return GmailItem(
            id = id,
            threadId = threadId,
            sender = senderName,
            senderEmail = senderEmail,
            subject = subject,
            snippet = snippet.ifBlank { cleanBody.take(120) },
            body = cleanBody,
            timestamp = formattedTime,
            isUnread = isUnread
        )
    }

    internal fun extractHeaders(headersArray: JSONArray?): Map<String, String> {
        if (headersArray == null) return emptyMap()
        val map = LinkedHashMap<String, String>()
        for (i in 0 until headersArray.length()) {
            val h = headersArray.optJSONObject(i) ?: continue
            val name = h.optString("name", "").trim().lowercase(Locale.ROOT)
            val value = h.optString("value", "").trim()
            if (name.isNotBlank()) {
                map[name] = value
            }
        }
        return map
    }

    internal fun parseSenderHeader(rawFrom: String): Pair<String, String> {
        val trimmed = rawFrom.trim()
        if (trimmed.isBlank()) return "Unknown Sender" to ""
        val angleMatch = Regex("""^(.+?)\s*<([^>]+)>$""").find(trimmed)
        if (angleMatch != null) {
            val name = angleMatch.groupValues[1].trim().removeSurrounding("\"").trim()
            val email = angleMatch.groupValues[2].trim()
            return name.ifBlank { email } to email
        }
        return trimmed to trimmed
    }

    /**
     * Recursively traverses MIME payload parts.
     * Prefers `text/plain` when available; falls back to stripped `text/html`.
     */
    internal fun extractCleanBody(payload: JSONObject): String {
        val plainParts = mutableListOf<String>()
        val htmlParts = mutableListOf<String>()
        collectMimeParts(payload, plainParts, htmlParts)

        val joinedPlain = plainParts.filter { it.isNotBlank() }.joinToString("\n\n").trim()
        if (joinedPlain.isNotBlank()) {
            return normalizeWhitespace(joinedPlain)
        }

        val joinedHtml = htmlParts.filter { it.isNotBlank() }.joinToString("\n\n").trim()
        if (joinedHtml.isNotBlank()) {
            return stripHtmlToPlainText(joinedHtml)
        }
        return ""
    }

    private fun collectMimeParts(
        part: JSONObject,
        plainOut: MutableList<String>,
        htmlOut: MutableList<String>
    ) {
        val mimeType = part.optString("mimeType", "").lowercase(Locale.ROOT)
        val bodyObj = part.optJSONObject("body")
        val encodedData = bodyObj?.optString("data", "").orEmpty()

        if (encodedData.isNotBlank()) {
            when {
                mimeType.startsWith("text/plain") -> {
                    plainOut.add(decodeBase64Url(encodedData))
                }
                mimeType.startsWith("text/html") -> {
                    htmlOut.add(decodeBase64Url(encodedData))
                }
                mimeType.isBlank() -> {
                    plainOut.add(decodeBase64Url(encodedData))
                }
            }
        }

        val childParts = part.optJSONArray("parts") ?: return
        for (i in 0 until childParts.length()) {
            val child = childParts.optJSONObject(i) ?: continue
            collectMimeParts(child, plainOut, htmlOut)
        }
    }

    /**
     * Decodes RFC 4648 Base64URL strings (converting '-' -> '+', '_' -> '/', and restoring '=' padding).
     */
    fun decodeBase64Url(base64Url: String): String {
        val clean = base64Url.trim().replace("\n", "").replace("\r", "")
        if (clean.isBlank()) return ""
        return try {
            val bytes = Base64.decode(clean, Base64.URL_SAFE or Base64.NO_WRAP)
            String(bytes, Charsets.UTF_8)
        } catch (_: Throwable) {
            try {
                var std = clean.replace('-', '+').replace('_', '/')
                val mod = std.length % 4
                if (mod != 0) std += "=".repeat(4 - mod)
                val bytes = java.util.Base64.getDecoder().decode(std)
                String(bytes, Charsets.UTF_8)
            } catch (_: Throwable) {
                ""
            }
        }
    }

    /**
     * Converts HTML email content into clean, readable plain text by removing style/script/head blocks,
     * converting block breaks to newlines, removing tags, and decoding HTML entities.
     */
    fun stripHtmlToPlainText(html: String): String {
        var text = html
        // Remove <head>, <style>, <script> blocks entirely
        text = text.replace(Regex("""(?is)<head\b[^>]*>.*?</head>"""), " ")
        text = text.replace(Regex("""(?is)<style\b[^>]*>.*?</style>"""), " ")
        text = text.replace(Regex("""(?is)<script\b[^>]*>.*?</script>"""), " ")
        // Preserve logical line breaks for common block elements
        text = text.replace(Regex("""(?i)<br\s*/?>"""), "\n")
        text = text.replace(Regex("""(?i)</(p|div|li|tr|h[1-6])>"""), "\n")
        text = text.replace(Regex("""(?i)<li\b[^>]*>"""), "• ")
        // Strip remaining HTML tags
        text = text.replace(Regex("""<[^>]+>"""), "")
        // Decode common HTML entities
        text = decodeHtmlEntities(text)
        return normalizeWhitespace(text)
    }

    private fun decodeHtmlEntities(input: String): String {
        return input
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace(Regex("""&#(\d+);""")) { m ->
                val code = m.groupValues[1].toIntOrNull()
                if (code != null && code in 32..65535) code.toChar().toString() else ""
            }
    }

    private fun normalizeWhitespace(input: String): String {
        return input
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .lines()
            .map { it.trimEnd() }
            .joinToString("\n")
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()
    }

    private fun formatTimestamp(internalDateMs: Long, fallbackHeader: String): String {
        if (internalDateMs > 0L) {
            val now = System.currentTimeMillis()
            val diffMs = now - internalDateMs
            val sdf = if (diffMs < 24L * 3600L * 1000L) {
                SimpleDateFormat("h:mm a", Locale.getDefault())
            } else {
                SimpleDateFormat("MMM dd", Locale.getDefault())
            }
            return sdf.format(Date(internalDateMs))
        }
        return fallbackHeader.take(16).ifBlank { "Recent" }
    }
}
