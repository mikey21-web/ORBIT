package com.orbit.assistant.core.search

import com.orbit.assistant.core.net.NetProxy
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * DeepSeek \u641c\u7d22:`POST https://api.deepseek.com/v1/tools/search`,`Authorization: Bearer`,
 * \u8bf7\u6c42\u4f53 `{"query","count","need_content":false}`\u3002\u53ea\u8981\u6807\u9898\u3001\u7f51\u5740\u548c\u6458\u8981,\u4e0d\u628a\u6574\u9875\u6b63\u6587\u62c9\u56de\u6765;
 * \u7ed3\u679c\u5728 `results[]`,\u6458\u8981\u53d6 snippet,\u6ca1\u6709\u65f6\u53d6 summary\u3002\u5bc6\u94a5\u548c\u5bf9\u8bdd\u7528\u7684\u662f\u540c\u4e00\u4e2a DeepSeek API Key\u3002
 */
class DeepSeekSearch(
    apiKey: String,
    private val client: OkHttpClient = NetProxy.shared.client(),
    private val url: HttpUrl = URL.toHttpUrl(),
) : WebSearch {
    private val key = apiKey.trim()

    override suspend fun search(query: String, count: Int): WebSearchResult {
        val n = count.coerceIn(1, WebSearch.MAX_COUNT)
        val body = buildJsonObject {
            put("query", query)
            put("count", n)
            // \u6b63\u6587\u6309\u9875\u8ba1\u8d39,\u6458\u8981\u591f\u7528
            put("need_content", false)
        }
        val request = Request.Builder().url(url).header("Authorization", "Bearer $key").post(SearchHttp.json(body)).build()
        return SearchHttp.call(client, request) { root -> parse(root, n) }
    }

    private fun parse(root: JsonObject, count: Int): WebSearchResult {
        val results = root["results"] as? JsonArray
            ?: return WebSearchResult.Failure("invalid_response", "The DeepSeek response has no results array.")
        return WebSearchResult.Success(results.mapNotNull { item ->
            val o = item as? JsonObject ?: return@mapNotNull null
            SearchHttp.hit(
                SearchHttp.text(o, "title"),
                SearchHttp.text(o, "url"),
                SearchHttp.text(o, "snippet").ifBlank { SearchHttp.text(o, "summary") },
            )
        }.take(count))
    }

    companion object {
        const val URL = "https://api.deepseek.com/v1/tools/search"
    }
}
