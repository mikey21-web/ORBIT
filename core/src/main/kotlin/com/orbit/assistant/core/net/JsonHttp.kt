package com.orbit.assistant.core.net

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException

/**
 * \u5404\u5bb6\u5916\u90e8 JSON \u63a5\u53e3(\u7f51\u9875\u641c\u7d22\u3001\u7f51\u9875\u6293\u53d6)\u5171\u7528\u7684\u90a3\u4e00\u6bb5:\u53d1\u8bf7\u6c42\u3001\u628a\u5e38\u89c1\u7684 HTTP \u72b6\u6001\u6362\u6210\u7ed9\u6a21\u578b\u7684\u5931\u8d25\u3001\u8bfb JSON\u3002
 * \u5404\u5bb6\u7279\u6b8a\u7684\u72b6\u6001\u7531 [call] \u7684 special \u5148\u8ba4:\u53ef\u4ee5\u662f\u4e00\u79cd\u5931\u8d25,\u4e5f\u53ef\u4ee5\u662f\u7ed3\u679c(\u6bd4\u5982 Jina \u96f6\u547d\u4e2d\u56de\u7684 422)\u3002
 * [service] \u53ea\u8fdb\u7ed9\u6a21\u578b\u7684\u8bf4\u6cd5("search service"\u3001"fetch service")\u3002
 */
internal object JsonHttp {
    private const val MAX_RESPONSE_CHARS = 1_000_000
    private val JSON_TYPE = "application/json".toMediaType()
    private const val USER_AGENT = "Orbit (+https://github.com/mikey21-web/ORBIT)"

    /** \u4e00\u6b21\u8c03\u7528\u6ca1\u6210\u7684\u539f\u56e0;\u7531\u8c03\u7528\u65b9\u6362\u6210\u81ea\u5df1\u7684\u5931\u8d25\u7c7b\u578b\u3002 */
    data class Failure(val code: String, val message: String, val retryAfterSeconds: Long? = null)

    fun json(body: JsonObject): RequestBody = body.toString().toRequestBody(JSON_TYPE)

    /**
     * \u8fd4\u56de [T]:special \u5148\u8ba4\u54cd\u5e94(\u8fd4\u56de\u7ed3\u679c\u5c31\u7167\u5b83\u7684),\u518d\u6309 HTTP \u72b6\u6001\u6362\u6210\u5931\u8d25,\u5426\u5219\u8bfb JSON \u4ea4\u7ed9 parse\u3002
     * \u7f51\u7edc\u4e0d\u901a\u65f6\u4e5f\u8d70 [failure]\u3002
     */
    suspend fun <T> call(
        client: OkHttpClient,
        request: Request,
        service: String,
        timeoutSec: Int? = null,
        special: (Response) -> T? = { null },
        failure: (Failure) -> T,
        parse: (JsonObject) -> T,
    ): T {
        val r = request.newBuilder().header("Accept", "application/json").header("User-Agent", USER_AGENT).build()
        return try {
            client.newCall(r).awaitBody(timeoutSec) { response ->
                special(response)?.let { return@awaitBody it }
                failureOf(response, service)?.let { return@awaitBody failure(it) }
                val body = response.body?.charStream()?.use { reader ->
                    val text = StringBuilder()
                    val buffer = CharArray(8192)
                    while (true) {
                        // \u591a\u8bfb\u4e00\u4e2a\u5b57\u7b26\u5224\u5b9a\u8d85\u9650\uff0c\u907f\u514d\u7b49\u5f85\u8d85\u5927\u6b63\u6587\u5168\u90e8\u4e0b\u8f7d\u5b8c\u6210\u3002
                        val count = reader.read(buffer, 0, minOf(buffer.size, MAX_RESPONSE_CHARS - text.length + 1))
                        if (count == -1) break
                        if (text.length + count > MAX_RESPONSE_CHARS) {
                            return@awaitBody failure(Failure("invalid_response", "The $service service response is too large."))
                        }
                        text.append(buffer, 0, count)
                    }
                    text.toString()
                }.orEmpty()
                val root = try { Json.parseToJsonElement(body) as? JsonObject } catch (e: IllegalArgumentException) { null }
                    ?: return@awaitBody failure(Failure("invalid_response", "The $service service did not return a JSON object."))
                parse(root)
            }
        } catch (e: IOException) {
            failure(Failure("offline", "The $service service could not be reached; check the network and proxy."))
        }
    }

    private fun failureOf(response: Response, service: String): Failure? = when (response.code) {
        in 200..299 -> null
        401, 403 -> Failure("authentication_failed", "The $service service rejected the configured API key.")
        402 -> Failure("quota_exhausted", "The $service service reports that its quota or credits are exhausted.")
        429 -> Failure(
            "rate_limited", "The $service service is rate limiting requests; retry later or use the browser.",
            response.header("Retry-After")?.toLongOrNull()?.coerceAtLeast(0),
        )
        else -> Failure("service_unavailable", "The $service service returned HTTP ${response.code}.")
    }

    /** \u8bfb\u4e00\u4e2a\u5b57\u7b26\u4e32\u5b57\u6bb5;\u6ca1\u6709\u3001\u4e0d\u662f\u5b57\u7b26\u4e32\u3001\u5168\u662f\u7a7a\u767d\u90fd\u6309\u7a7a\u4e32\u3002 */
    fun text(o: JsonObject, name: String): String = (o[name] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
}