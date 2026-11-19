package com.thakku.assistant.workspace

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

private const val TAG = "WebSearchService"

data class SearchResultItem(
    val title: String,
    val snippet: String,
    val sourceUrl: String
)

data class WebResearchReport(
    val query: String,
    val items: List<SearchResultItem>,
    val topSourceUrl: String? = null,
    val isConfident: Boolean = true
)

object WebSearchService {

    private val httpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .build()
    }

    suspend fun performResearch(query: String): WebResearchReport = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
            .replace(Regex("""(?i)\b(aara|entha|enthanu|search|look up|parayamo|what is|who is|evide)\b"""), "")
            .trim()
        val searchQuery = if (cleanQuery.isNotBlank()) cleanQuery else query

        val results = mutableListOf<SearchResultItem>()

        try {
            // 1. Query DuckDuckGo Instant Answer API (Zero-click factual verification)
            val encoded = URLEncoder.encode(searchQuery, "UTF-8")
            val ddgUrl = "https://api.duckduckgo.com/?q=$encoded&format=json&no_html=1&skip_disambig=1"
            val request = Request.Builder()
                .url(ddgUrl)
                .header("User-Agent", "Mozilla/5.0 (Android; Thakku-Assistant/1.0)")
                .build()

            val response = httpClient.newCall(request).execute()
            if (response.isSuccessful) {
                val body = response.body?.string().orEmpty()
                if (body.isNotBlank()) {
                    val json = JSONObject(body)
                    val abstractText = json.optString("AbstractText", "")
                    val abstractSource = json.optString("AbstractSource", "")
                    val abstractUrl = json.optString("AbstractURL", "")
                    val heading = json.optString("Heading", searchQuery)

                    if (abstractText.isNotBlank()) {
                        results.add(
                            SearchResultItem(
                                title = if (abstractSource.isNotBlank()) "$heading ($abstractSource)" else heading,
                                snippet = abstractText,
                                sourceUrl = abstractUrl.ifBlank { "https://duckduckgo.com/?q=$encoded" }
                            )
                        )
                    }

                    // Also check RelatedTopics
                    val related = json.optJSONArray("RelatedTopics")
                    if (related != null) {
                        for (i in 0 until minOf(related.length(), 3)) {
                            val topicObj = related.optJSONObject(i) ?: continue
                            val text = topicObj.optString("Text", "")
                            val firstUrl = topicObj.optString("FirstURL", "")
                            if (text.isNotBlank() && results.none { it.snippet == text }) {
                                results.add(
                                    SearchResultItem(
                                        title = "Related reference",
                                        snippet = text,
                                        sourceUrl = firstUrl
                                    )
                                )
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "DDG API query failed: ${e.message}")
        }

        // 2. If DDG is empty, check Wikipedia API for knowledge topics
        if (results.isEmpty()) {
            try {
                val encoded = URLEncoder.encode(searchQuery, "UTF-8")
                val wikiUrl = "https://en.wikipedia.org/api/rest_v1/page/summary/$encoded"
                val request = Request.Builder()
                    .url(wikiUrl)
                    .header("User-Agent", "ThakkuAssistant/1.0 (Android; contact@thakku.app)")
                    .build()
                val response = httpClient.newCall(request).execute()
                if (response.isSuccessful) {
                    val body = response.body?.string().orEmpty()
                    if (body.isNotBlank()) {
                        val json = JSONObject(body)
                        val title = json.optString("title", "")
                        val extract = json.optString("extract", "")
                        val pageUrl = json.optJSONObject("content_urls")
                            ?.optJSONObject("desktop")
                            ?.optString("page", "") ?: "https://en.wikipedia.org/wiki/$encoded"
                        if (extract.isNotBlank()) {
                            results.add(
                                SearchResultItem(
                                    title = title,
                                    snippet = extract,
                                    sourceUrl = pageUrl
                                )
                            )
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Wiki API query failed: ${e.message}")
            }
        }

        val topUrl = results.firstOrNull()?.sourceUrl?.takeIf { it.isNotBlank() }
        WebResearchReport(
            query = searchQuery,
            items = results,
            topSourceUrl = topUrl,
            isConfident = results.isNotEmpty()
        )
    }
}
