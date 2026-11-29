package com.orbit.assistant.core.search

import com.orbit.assistant.core.net.JsonHttp
import kotlinx.serialization.json.JsonObject
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.Response

/**
 * \u5404\u5bb6\u641c\u7d22\u670d\u52a1\u5546\u5171\u7528\u7684\u90a3\u4e00\u6bb5:\u53d1\u8bf7\u6c42\u3001\u628a\u5e38\u89c1\u7684 HTTP \u72b6\u6001\u6362\u6210\u7ed9\u6a21\u578b\u7684\u5931\u8d25\u3001\u8bfb JSON\u3002
 * \u5404\u5bb6\u7279\u6b8a\u7684\u72b6\u6001\u7531 [special] \u5148\u8ba4:\u53ef\u4ee5\u662f\u4e00\u79cd\u5931\u8d25(\u6bd4\u5982 SearXNG \u7684 403),\u4e5f\u53ef\u4ee5\u662f\u7ed3\u679c(\u6bd4\u5982 Jina \u96f6\u547d\u4e2d\u56de\u7684 422)\u3002
 */
internal object SearchHttp {
    /** \u4e00\u6761\u6458\u8981\u6700\u591a\u8fd9\u4e48\u957f:\u7aef\u70b9\u4e0d\u53ef\u4fe1,\u4e0d\u80fd\u628a\u6574\u9875\u6b63\u6587\u585e\u8fdb\u6a21\u578b\u4e0a\u4e0b\u6587\u3002 */
    private const val MAX_SNIPPET_CHARS = 600

    fun json(body: JsonObject): RequestBody = JsonHttp.json(body)

    suspend fun call(
        client: OkHttpClient,
        request: Request,
        special: (Response) -> WebSearchResult? = { null },
        parse: (JsonObject) -> WebSearchResult,
    ): WebSearchResult = JsonHttp.call(
        client, request, "search", special = special,
        failure = { WebSearchResult.Failure(it.code, it.message, it.retryAfterSeconds) },
        parse = parse,
    )

    fun text(o: JsonObject, name: String): String = JsonHttp.text(o, name)

    /** \u6ca1\u6709\u7f51\u5740\u7684\u7ed3\u679c\u4e0d\u8981;\u6458\u8981\u622a\u77ed\u3002 */
    fun hit(title: String, url: String, snippet: String): WebSearchHit? =
        if (url.isBlank()) null else WebSearchHit(title, url, snippet.trim().let(::clip))

    /** \u6309\u7801\u70b9\u622a\u77ed:\u6458\u8981\u6765\u81ea\u4e0d\u53ef\u4fe1\u7aef\u70b9,emoji \u7b49\u4ee3\u7406\u5bf9\u4e0d\u80fd\u88ab\u5207\u6210\u534a\u4e2a\u5b57\u7b26\u3002 */
    private fun clip(s: String): String =
        if (s.codePointCount(0, s.length) <= MAX_SNIPPET_CHARS) s
        else s.substring(0, s.offsetByCodePoints(0, MAX_SNIPPET_CHARS)) + "…"
}