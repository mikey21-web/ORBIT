package com.orbit.assistant.core.search

import com.orbit.assistant.core.net.NetProxy
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Exa \u641c\u7d22:`POST https://api.exa.ai/search`,`Authorization: Bearer`,\u8bf7\u6c42\u4f53 `{"query","numResults","contents":{"highlights":true}}`\u3002
 * \u53ea\u8981 highlights(\u548c\u67e5\u8be2\u76f8\u5173\u7684\u7247\u6bb5,\u4e0d\u53e6\u6536\u8d39),\u4e0d\u8981\u6574\u9875 text;\u6458\u8981\u53d6 highlights,\u6ca1\u6709\u65f6\u53d6 summary \u6216 text\u3002
 */
class ExaSearch(
    apiKey: String,
    private val client: OkHttpClient = NetProxy.shared.client(),
    private val url: HttpUrl = URL.toHttpUrl(),
) : WebSearch {
    private val key = apiKey.trim()

    override suspend fun search(query: String, count: Int): WebSearchResult {
        val n = count.coerceIn(1, WebSearch.MAX_COUNT)
        val body = buildJsonObject {
            put("query", query)
            put("numResults", n)
            putJsonObject("contents") { put("highlights", true) }
        }
        val request = Request.Builder().url(url).header("Authorization", "Bearer $key").post(SearchHttp.json(body)).build()
        return SearchHttp.call(client, request) { root -> parse(root, n) }
    }

    private fun parse(root: JsonObject, count: Int): WebSearchResult {
        val results = root["results"] as? JsonArray
            ?: return WebSearchResult.Failure("invalid_response", "The Exa response has no results array.")
        return WebSearchResult.Success(results.mapNotNull { item ->
            val o = item as? JsonObject ?: return@mapNotNull null
            val highlights = (o["highlights"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim() }?.filter(String::isNotEmpty).orEmpty()
            val snippet = highlights.joinToString(" … ").ifBlank { SearchHttp.text(o, "summary").ifBlank { SearchHttp.text(o, "text") } }
            SearchHttp.hit(SearchHttp.text(o, "title"), SearchHttp.text(o, "url"), snippet)
        }.take(count))
    }

    companion object {
        const val URL = "https://api.exa.ai/search"
    }
}
