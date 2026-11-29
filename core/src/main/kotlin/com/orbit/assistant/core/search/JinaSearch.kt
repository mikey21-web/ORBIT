package com.orbit.assistant.core.search

import com.orbit.assistant.core.net.NetProxy
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/**
 * Jina \u641c\u7d22:`POST https://s.jina.ai/`,\u8bf7\u6c42\u4f53 `{"q","num"}`,`Authorization: Bearer`;
 * \u5e26 `X-Respond-With: no-content` \u53ea\u8981\u6807\u9898\u3001\u7f51\u5740\u548c\u6458\u8981,\u4e0d\u628a\u6bcf\u9875\u6b63\u6587\u62c9\u56de\u6765\u3002\u7ed3\u679c\u5728 `data[]`,\u6458\u8981\u53d6 description,\u6ca1\u6709\u65f6\u53d6 content\u3002
 * \u4e00\u6761\u90fd\u6ca1\u641c\u5230\u65f6 Jina \u56de\u7684\u662f 422(\u5b9e\u6d4b:`{"code":422,"status":42206,"message":"No search results available for query …"}`),
 * \u8fd9\u662f\u300c\u6ca1\u6709\u7ed3\u679c\u300d,\u4e0d\u662f\u51fa\u9519;\u522b\u7684 422 \u7167\u65e7\u5f53\u51fa\u9519\u3002
 */
class JinaSearch(
    apiKey: String,
    private val client: OkHttpClient = NetProxy.shared.client(),
    private val url: HttpUrl = URL.toHttpUrl(),
) : WebSearch {
    private val key = apiKey.trim()

    override suspend fun search(query: String, count: Int): WebSearchResult {
        val n = count.coerceIn(1, WebSearch.MAX_COUNT)
        val request = Request.Builder().url(url).header("Authorization", "Bearer $key").header("X-Respond-With", "no-content")
            .post(SearchHttp.json(buildJsonObject { put("q", query); put("num", n) })).build()
        return SearchHttp.call(client, request, special = ::noResults) { root -> parse(root, n) }
    }

    private fun noResults(response: Response): WebSearchResult? {
        if (response.code != 422) return null
        val body = runCatching { Json.parseToJsonElement(response.peekBody(MAX_ERROR_BODY).string()) as? JsonObject }.getOrNull() ?: return null
        val status = (body["status"] as? JsonPrimitive)?.intOrNull
        val message = (body["message"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        return if (status == NO_RESULTS_STATUS || message.startsWith("No search results", ignoreCase = true)) WebSearchResult.Success(emptyList()) else null
    }

    private fun parse(root: JsonObject, count: Int): WebSearchResult {
        val data = root["data"] as? JsonArray
            ?: return WebSearchResult.Failure("invalid_response", "The Jina search response has no data array.")
        return WebSearchResult.Success(data.mapNotNull { item ->
            val o = item as? JsonObject ?: return@mapNotNull null
            SearchHttp.hit(SearchHttp.text(o, "title"), SearchHttp.text(o, "url"), SearchHttp.text(o, "description").ifBlank { SearchHttp.text(o, "content") })
        }.take(count))
    }

    companion object {
        const val URL = "https://s.jina.ai/"
        /** Jina \u96f6\u547d\u4e2d\u65f6\u9519\u8bef\u4f53\u91cc\u7684 status\u3002 */
        private const val NO_RESULTS_STATUS = 42206
        private const val MAX_ERROR_BODY = 16_384L
    }
}
