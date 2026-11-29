package com.orbit.assistant.core.search

import com.orbit.assistant.core.net.NetProxy
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * You.com \u7f51\u9875\u641c\u7d22\u3002\u6ca1\u6709\u5bc6\u94a5\u65f6\u8d70\u514d\u8d39\u7684 `GET https://api.you.com/v1/agents/search?query=&count=`(\u4e0d\u7528\u8d26\u53f7,\u6bcf\u5929 100 \u6b21);
 * \u6709\u5bc6\u94a5\u65f6\u8d70 `POST https://ydc-index.io/v1/search`,\u5e26 X-API-Key\u3002\u4e24\u8fb9\u8fd4\u56de\u540c\u4e00\u79cd `{"results":{"web":[…]}}`,
 * \u6458\u8981\u53d6 description,\u6ca1\u6709\u65f6\u53d6\u7b2c\u4e00\u6bb5 snippets\u3002\u4e00\u6761\u90fd\u6ca1\u641c\u5230\u65f6\u63a5\u53e3\u7167\u6837\u56de 200,\u4f46 `results` \u91cc\u6ca1\u6709 `web`(`{"results":{}}`),
 * \u8fd9\u662f\u300c\u6ca1\u6709\u7ed3\u679c\u300d,\u4e0d\u662f\u51fa\u9519\u3002
 */
class YouSearch(
    apiKey: String? = null,
    private val client: OkHttpClient = NetProxy.shared.client(),
    private val keylessUrl: HttpUrl = KEYLESS_URL.toHttpUrl(),
    private val keyedUrl: HttpUrl = KEYED_URL.toHttpUrl(),
) : WebSearch {
    private val key = apiKey?.trim()?.takeIf(String::isNotEmpty)

    override suspend fun search(query: String, count: Int): WebSearchResult {
        val n = count.coerceIn(1, WebSearch.MAX_COUNT)
        val request = if (key == null) {
            Request.Builder().url(keylessUrl.newBuilder().addQueryParameter("query", query).addQueryParameter("count", n.toString()).build()).get()
        } else {
            Request.Builder().url(keyedUrl).header("X-API-Key", key)
                .post(SearchHttp.json(buildJsonObject { put("query", query); put("count", n) }))
        }.build()
        return SearchHttp.call(client, request) { root -> parse(root, n) }
    }

    private fun parse(root: JsonObject, count: Int): WebSearchResult {
        val results = root["results"] as? JsonObject
            ?: return WebSearchResult.Failure("invalid_response", "The search service response has no results object.")
        val web = when (val w = results["web"]) {
            null, JsonNull -> return WebSearchResult.Success(emptyList())
            is JsonArray -> w
            else -> return WebSearchResult.Failure("invalid_response", "The search service response has a results.web that is not an array.")
        }
        return WebSearchResult.Success(web.take(count).mapNotNull { item ->
            val o = item as? JsonObject ?: return@mapNotNull null
            val snippets = (o["snippets"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
            val snippet = SearchHttp.text(o, "description").ifBlank { snippets.firstOrNull().orEmpty() }
            SearchHttp.hit(SearchHttp.text(o, "title"), SearchHttp.text(o, "url"), snippet)
        })
    }

    companion object {
        const val KEYLESS_URL = "https://api.you.com/v1/agents/search"
        const val KEYED_URL = "https://ydc-index.io/v1/search"
    }
}
