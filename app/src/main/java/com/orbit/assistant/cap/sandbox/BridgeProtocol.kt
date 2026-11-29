package com.orbit.assistant.cap.sandbox

import com.orbit.assistant.core.workspace.SandboxError
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.security.MessageDigest

/** \u4e00\u884c\u56de\u590d;[close] \u4e3a true \u65f6\u56de\u5b8c\u5c31\u65ad\u5f00\u8fde\u63a5\u3002 */
class BridgeReply(val json: String, val close: Boolean = false)

/**
 * \u6c99\u7bb1\u91cc `orbit` \u547d\u4ee4\u4e0e Orbit \u4e4b\u95f4\u7684\u534f\u8bae:\u4e00\u884c\u4e00\u4e2a JSON \u8bf7\u6c42 `{"token","method","params"}`,\u4e00\u884c\u4e00\u4e2a JSON \u56de\u590d\u3002
 * \u624b\u673a\u65b9\u6cd5\u53ea\u8f6c\u7ed9\u5f53\u524d\u4efb\u52a1\u7684\u52a8\u4f5c\u5165\u53e3;\u547d\u4ee4\u8fdb\u7a0b\u4e0d\u80fd\u76f4\u63a5\u63a5\u89e6\u865a\u62df\u5c4f\u3002
 */
object BridgeProtocol {
    const val MAX_REQUEST = 64 * 1024
    const val MAX_PROGRESS = 300

    sealed interface Line {
        class Text(val text: String) : Line
        data object TooLarge : Line
        data object End : Line
    }

    /** \u8bfb\u4e00\u884c(\u4e0d\u542b\u6362\u884c);\u8d85\u8fc7 [max] \u5b57\u8282\u5c31\u4e0d\u518d\u8bfb\u4e0b\u53bb\u3002\u672b\u5c3e\u6ca1\u6709\u6362\u884c\u7684\u534a\u884c\u7b97\u7ed3\u675f\u3002 */
    fun readLine(input: InputStream, max: Int = MAX_REQUEST): Line {
        val buf = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b < 0) return Line.End
            if (b == '\n'.code) return Line.Text(buf.toString(Charsets.UTF_8.name()))
            if (buf.size() >= max) return Line.TooLarge
            buf.write(b)
        }
    }

    /**
     * [progress] \u8fd4\u56de false \u8868\u793a\u8fd9\u6b21\u88ab\u9650\u6d41\u4e22\u6389\u4e86;[share] \u6536\u5230\u6c99\u7bb1\u8def\u5f84\u4e0e\u53ef\u9009\u7684\u4fdd\u5b58\u540d,\u5931\u8d25\u629b [SandboxError];
     * [info] \u7ed9\u51fa Orbit \u7248\u672c\u3001\u662f\u5426\u8054\u7f51\u7b49\u3002\u4ee4\u724c\u4e0d\u5bf9\u3001\u8bf7\u6c42\u4e0d\u662f JSON \u5bf9\u8c61\u6216\u592a\u5927:\u56de\u4e00\u4e2a\u9519\u8bef\u5e76\u65ad\u5f00\u3002
     */
    suspend fun handle(
        line: String, token: String,
        progress: (String) -> Boolean,
        share: suspend (String, String?) -> String,
        info: () -> JsonObject,
        phone: (suspend (String, JsonObject) -> JsonObject)? = null,
        /** \u610f\u5916\u7684\u5931\u8d25\u4ea4\u7ed9 Orbit \u81ea\u5df1\u8bb0\u65e5\u5fd7;\u56de\u7ed9\u6c99\u7bb1\u7684\u53ea\u6709\u9519\u8bef\u7801\u3002 */
        onError: (Throwable) -> Unit = {},
    ): BridgeReply {
        if (line.toByteArray(Charsets.UTF_8).size > MAX_REQUEST) return error("too_large", close = true)
        val req = try { Json.parseToJsonElement(line) as? JsonObject } catch (e: SerializationException) { null }
            ?: return error("bad_request", close = true)
        val given = (req["token"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        if (given == null || !MessageDigest.isEqual(given.toByteArray(), token.toByteArray())) return error("bad_token", close = true)
        val params = req["params"] as? JsonObject ?: JsonObject(emptyMap())
        fun str(k: String) = (params[k] as? JsonPrimitive)?.takeIf { it.isString }?.content
        return when ((req["method"] as? JsonPrimitive)?.content) {
            "progress" -> {
                val text = str("text")?.let(::cleanProgress)?.takeIf { it.isNotEmpty() } ?: return error("bad_params")
                ok { put("shown", progress(text)) }
            }
            "share" -> {
                val path = str("path") ?: return error("bad_params")
                try {
                    val saved = share(path, str("name"))
                    ok { put("savedAs", saved) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: SandboxError) {
                    error(e.code, e.message)
                } catch (e: Exception) {
                    onError(e)
                    error("share_failed")
                }
            }
            "info" -> BridgeReply(JsonObject(mapOf("ok" to JsonPrimitive(true)) + info()).toString())
            "phone" -> {
                val tool = str("tool")?.takeIf { it.length in 1..80 } ?: return error("bad_params")
                val args = params["args"] as? JsonObject ?: return error("bad_params")
                val handler = phone ?: return error("phone_unavailable")
                try {
                    BridgeReply(handler(tool, args).toString())
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    onError(e)
                    error("phone_failed")
                }
            }
            else -> error("unknown_method")
        }
    }

    /**
     * \u4efb\u52a1\u5361\u7247\u4e0a\u7684\u4e00\u884c\u5b57:\u53bb\u6389\u63a7\u5236\u5b57\u7b26\u3001\u683c\u5f0f\u5b57\u7b26(\u96f6\u5bbd\u5b57\u7b26\u3001\u6539\u5199\u65b9\u5411\u7684\u5b57\u7b26\u7b49,\u80fd\u8ba9\u663e\u793a\u7684\u5b57\u548c\u5b9e\u9645\u7684\u5b57\u5bf9\u4e0d\u4e0a)
     * \u548c\u884c/\u6bb5\u5206\u9694\u7b26,\u6309\u7801\u70b9\u622a\u5230 [MAX_PROGRESS] \u4e2a(\u4e0d\u5288\u5f00\u4ee3\u7406\u5bf9)\u3002
     */
    internal fun cleanProgress(s: String): String {
        val out = StringBuilder()
        var count = 0
        var i = 0
        while (i < s.length && count < MAX_PROGRESS) {
            val cp = s.codePointAt(i)
            i += Character.charCount(cp)
            if (Character.isISOControl(cp) || Character.getType(cp) == Character.FORMAT.toInt() || cp == 0x2028 || cp == 0x2029) continue
            out.appendCodePoint(cp)
            count++
        }
        return out.toString().trim()
    }

    private fun ok(b: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit) = BridgeReply(buildJsonObject { put("ok", true); b() }.toString())

    private fun error(code: String, message: String? = null, close: Boolean = false) = BridgeReply(buildJsonObject {
        put("ok", false); put("error", code); message?.let { put("message", it) }
    }.toString(), close)
}

/** \u6bcf [intervalMs] \u6700\u591a\u653e\u8fc7\u4e00\u6b21\u8fdb\u5ea6,\u591a\u4f59\u7684\u4e22\u5f03\u3002 */
class ProgressGate(private val intervalMs: Long = 1_000, private val now: () -> Long = System::currentTimeMillis) {
    private var last = Long.MIN_VALUE

    @Synchronized fun offer(): Boolean {
        val t = now()
        if (last != Long.MIN_VALUE && t - last < intervalMs) return false
        last = t
        return true
    }
}
