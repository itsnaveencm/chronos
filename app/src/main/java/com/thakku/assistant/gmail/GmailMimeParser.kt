package com.thakku.assistant.gmail

import android.util.Base64
import com.thakku.assistant.workspace.GmailItem
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Hardened MIME parser for Gmail REST API v1 `users.messages.get?format=full` JSON responses.
 *
 * Optimizations:
 * - Recursively traverses nested `multipart/alternative`, `multipart/mixed`, and `multipart/related`.
 * - Skips binary attachment parts without decoding them and caps decoded payload size to prevent OOM.
 * - Prefers `text/plain`; when only `text/html` exists, strips tags, `<style>`, `<script>`, hidden
 *   preheaders, comments, and tracking URLs into crisp plain text.
 * - Strips quoted reply chains (`On ... wrote:`, `> ...`, forwarded headers, signatures) and collapses
 *   whitespace so Gemini summaries stay sharp with minimal token usage.
 */
object GmailMimeParser {

    const val MAX_BASE64_PART_CHARS = 65_536
    const val MAX_CLEAN_BODY_CHARS = 4_000

    private val headStyleScriptRegex = Regex("""(?is)<(head|style|script|noscript|svg|iframe)\b[^>]*>.*?</\1>""")
    private val htmlCommentRegex = Regex("""(?s)<!--.*?-->""")
    private val hiddenElementRegex = Regex("""(?is)<(div|span|p)\b[^>]*style\s*=\s*["'][^"']*(display\s*:\s*none|visibility\s*:\s*hidden|max-height\s*:\s*0)[^"']*["'][^>]*>.*?</\1>""")
    private val trackingUrlRegex = Regex(
        """(?i)https?://[^\s<>)\]]*(utm_[a-z_]+=|fbclid=|gclid=|mc_cid=|mc_eid=|trk=|track|click\.|links\.|email\.mg\.|list-manage\.com|sendgrid\.net|mailchi\.mp|mandrillapp\.com|open\.aspx|redirect)[^\s<>)\]]*"""
    )
    private val longOpaqueUrlRegex = Regex("""(?i)https?://[^\s<>)\]]{90,}""")
    private val emptyBracketLinkRegex = Regex("""\[\s*]|\(\s*\)""")

    // Quoted reply chain & forward boundary markers
    private val gmailOnWroteSingleLineRegex = Regex("""(?im)^\s*On\s+.{6,160}\s+wrote:\s*$""")
    private val gmailOnWroteMultiLineRegex = Regex("""(?ism)^\s*On\s+(Mon|Tue|Wed|Thu|Fri|Sat|Sun|[A-Z][a-z]{2,8}\s+\d{1,2}|\d{1,4}[-/]\d{1,2}).{0,180}\n.{0,120}\bwrote:\s*$""")
    private val originalMessageDividerRegex = Regex("""(?im)^\s*-{2,}\s*(Original Message|Forwarded message)\s*-{2,}\s*$""")
    private val outlookHeaderBlockRegex = Regex("""(?im)^\s*From:\s+.+\n\s*(Sent|Date):\s+.+\n\s*To:\s+.+""")
    private val signatureDelimiterRegex = Regex("""(?m)^--\s*$""")
    private val mobileSignatureRegex = Regex("""(?im)^\s*(Sent from my (iPhone|iPad|Android|Pixel|Nothing Phone|Samsung|Galaxy)|Get Outlook for (iOS|Android))\b.*$""")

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
     * Strips tracking URLs, quoted reply chains, and excessive whitespace, and enforces a strict size cap.
     */
    internal fun extractCleanBody(payload: JSONObject): String {
        val plainParts = mutableListOf<String>()
        val htmlParts = mutableListOf<String>()
        collectMimeParts(payload, plainParts, htmlParts, depth = 0)

        val joinedPlain = plainParts.filter { it.isNotBlank() }.joinToString("\n\n").trim()
        if (joinedPlain.isNotBlank()) {
            val cleaned = cleanEmailTextForAi(joinedPlain)
            if (cleaned.isNotBlank()) return cleaned
        }

        val joinedHtml = htmlParts.filter { it.isNotBlank() }.joinToString("\n\n").trim()
        if (joinedHtml.isNotBlank()) {
            val strippedHtml = stripHtmlToPlainText(joinedHtml)
            return cleanEmailTextForAi(strippedHtml)
        }
        return ""
    }

    private fun collectMimeParts(
        part: JSONObject,
        plainOut: MutableList<String>,
        htmlOut: MutableList<String>,
        depth: Int
    ) {
        if (depth > 8) return // Guard against pathological nested MIME structures
        val mimeType = part.optString("mimeType", "").lowercase(Locale.ROOT)
        val filename = part.optString("filename", "").trim()
        val bodyObj = part.optJSONObject("body")
        val attachmentId = bodyObj?.optString("attachmentId", "").orEmpty()

        // Skip binary/file attachments without decoding them
        if (attachmentId.isNotBlank() || (filename.isNotBlank() && !mimeType.startsWith("text/"))) {
            return
        }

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
            collectMimeParts(child, plainOut, htmlOut, depth + 1)
        }
    }

    /**
     * Decodes RFC 4648 Base64URL strings safely into UTF-8 with a size cap to prevent memory spikes.
     */
    fun decodeBase64Url(base64Url: String): String {
        val rawClean = base64Url.trim().replace("\n", "").replace("\r", "")
        if (rawClean.isBlank()) return ""
        val capped = if (rawClean.length > MAX_BASE64_PART_CHARS) {
            // Keep length a multiple of 4 for clean Base64 boundary
            rawClean.substring(0, MAX_BASE64_PART_CHARS - (MAX_BASE64_PART_CHARS % 4))
        } else {
            rawClean
        }
        return try {
            val bytes = Base64.decode(capped, Base64.URL_SAFE or Base64.NO_WRAP)
            String(bytes, Charsets.UTF_8)
        } catch (_: Throwable) {
            try {
                var std = capped.replace('-', '+').replace('_', '/')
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
     * Converts HTML email content into clean, readable plain text by removing style/script/head/hidden
     * blocks, HTML comments, tags, tracking URLs, and decoding HTML entities.
     */
    fun stripHtmlToPlainText(html: String): String {
        var text = html
        // Remove comments, hidden preheaders, and head/style/script/svg/iframe blocks
        text = htmlCommentRegex.replace(text, " ")
        text = headStyleScriptRegex.replace(text, " ")
        text = hiddenElementRegex.replace(text, " ")
        // Preserve logical line breaks for common block elements
        text = text.replace(Regex("""(?i)<br\s*/?>"""), "\n")
        text = text.replace(Regex("""(?i)</(p|div|li|tr|h[1-6]|blockquote|section|article)>"""), "\n")
        text = text.replace(Regex("""(?i)<li\b[^>]*>"""), "• ")
        // Strip remaining HTML tags
        text = text.replace(Regex("""<[^>]+>"""), "")
        // Decode named, decimal, and hex HTML entities
        text = decodeHtmlEntities(text)
        // Strip tracking URLs
        text = stripTrackingUrls(text)
        return normalizeWhitespace(text)
    }

    /**
     * Strips quoted reply chains (`On ... wrote:`, `> ...`, forwarded headers, signatures),
     * noisy tracking URLs, and excessive whitespace to minimize Gemini token usage.
     */
    fun stripQuotedReplyChains(input: String): String {
        var text = input.replace("\r\n", "\n").replace("\r", "\n")

        // Truncate at earliest reply/forward header boundary (only if there is real content above it)
        val boundaryPatterns = listOf(
            gmailOnWroteMultiLineRegex,
            gmailOnWroteSingleLineRegex,
            originalMessageDividerRegex,
            outlookHeaderBlockRegex,
            signatureDelimiterRegex
        )

        var cutIndex = text.length
        for (regex in boundaryPatterns) {
            val match = regex.find(text)
            if (match != null && match.range.first in 1 until cutIndex) {
                val prefix = text.substring(0, match.range.first).trim()
                if (prefix.length >= 12) {
                    cutIndex = match.range.first
                }
            }
        }
        if (cutIndex < text.length) {
            text = text.substring(0, cutIndex)
        }

        // Remove individual quoted lines starting with '>' and boilerplate mobile signatures
        val filteredLines = text.lines().filterNot { line ->
            val trimmed = line.trimStart()
            trimmed.startsWith(">") || mobileSignatureRegex.matches(trimmed)
        }

        return normalizeWhitespace(filteredLines.joinToString("\n"))
    }

    internal fun stripTrackingUrls(input: String): String {
        var text = trackingUrlRegex.replace(input, "")
        text = longOpaqueUrlRegex.replace(text, "")
        text = emptyBracketLinkRegex.replace(text, "")
        return text
    }

    private fun cleanEmailTextForAi(rawText: String): String {
        val withoutTracking = stripTrackingUrls(rawText)
        val withoutQuotes = stripQuotedReplyChains(withoutTracking)
        val normalized = normalizeWhitespace(withoutQuotes)
        return if (normalized.length > MAX_CLEAN_BODY_CHARS) {
            normalized.take(MAX_CLEAN_BODY_CHARS).trimEnd() + "…"
        } else {
            normalized
        }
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
            .replace("&mdash;", "—")
            .replace("&ndash;", "–")
            .replace("&bull;", "•")
            .replace(Regex("""&#(\d+);""")) { m ->
                val code = m.groupValues[1].toIntOrNull()
                if (code != null && code in 32..65535) code.toChar().toString() else ""
            }
            .replace(Regex("""(?i)&#x([0-9a-f]+);""")) { m ->
                val code = m.groupValues[1].toIntOrNull(16)
                if (code != null && code in 32..65535) code.toChar().toString() else ""
            }
    }

    private fun normalizeWhitespace(input: String): String {
        return input
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .replace("\u200B", "") // Zero-width space common in marketing HTML
            .replace("\u00A0", " ")
            .lines()
            .map { it.replace(Regex("""[ \t]{2,}"""), " ").trimEnd() }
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
