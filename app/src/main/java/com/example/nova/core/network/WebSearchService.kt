package com.example.nova.core.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder

data class WebSearchResult(
    val title: String,
    val summary: String,
    val sourceUrl: String
)

class WebSearchService {
    suspend fun search(query: String): Result<WebSearchResult> = withContext(Dispatchers.IO) {
        runCatching {
            val trimmed = query.trim()
            val encoded = URLEncoder.encode(trimmed, "UTF-8")

            // 1. DuckDuckGo Instant Answer API
            val ddgUrl = "https://api.duckduckgo.com/?q=$encoded&format=json&no_html=1&skip_disambig=1"
            val ddgReq = Request.Builder()
                .url(ddgUrl)
                .header("User-Agent", "NOVA-Android-Assistant/2.0")
                .get()
                .build()
            NetworkModule.okHttpClient.newCall(ddgReq).execute().use { response ->
                if (response.isSuccessful) {
                    val body = response.body?.string().orEmpty()
                    if (body.isNotBlank()) {
                        val json = JSONObject(body)
                        val abstractText = json.optString("AbstractText", "")
                        val heading = json.optString("Heading", trimmed)
                        val abstractUrl = json.optString("AbstractURL", "")
                        if (abstractText.isNotBlank()) {
                            return@runCatching WebSearchResult(
                                title = heading.ifBlank { trimmed },
                                summary = abstractText,
                                sourceUrl = abstractUrl.ifBlank { "https://duckduckgo.com/?q=$encoded" }
                            )
                        }
                    }
                }
            }

            // 2. Wikipedia REST Summary API fallback
            val wikiSlug = URLEncoder.encode(trimmed.replace(" ", "_"), "UTF-8")
            val wikiUrl = "https://en.wikipedia.org/api/rest_v1/page/summary/$wikiSlug"
            val wikiReq = Request.Builder()
                .url(wikiUrl)
                .header("User-Agent", "NOVA-Android-Assistant/2.0")
                .get()
                .build()
            NetworkModule.okHttpClient.newCall(wikiReq).execute().use { response ->
                if (response.isSuccessful) {
                    val body = response.body?.string().orEmpty()
                    if (body.isNotBlank()) {
                        val json = JSONObject(body)
                        val extract = json.optString("extract", "")
                        val title = json.optString("title", trimmed)
                        val pageUrl = json.optJSONObject("content_urls")
                            ?.optJSONObject("desktop")
                            ?.optString("page", "")
                            .orEmpty()
                        if (extract.isNotBlank()) {
                            return@runCatching WebSearchResult(
                                title = title,
                                summary = extract,
                                sourceUrl = pageUrl.ifBlank { "https://en.wikipedia.org/wiki/$wikiSlug" }
                            )
                        }
                    }
                }
            }

            throw IllegalStateException("No instant web summary found for \"$trimmed\".")
        }
    }
}
