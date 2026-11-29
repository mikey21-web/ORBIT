package com.orbit.assistant.cap.web

import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.orbit.assistant.core.cap.web.PageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import java.util.UUID
import kotlin.coroutines.resume

/** \u6309\u7f16\u53f7\u505a\u70b9\u51fb\u524d\u7684\u6838\u5bf9:\u70b9\u5f97\u5230([x],[y] \u4e3a\u9876\u5c42\u89c6\u53e3 CSS \u50cf\u7d20)\u3001\u88ab\u522b\u7684\u5143\u7d20\u76d6\u4f4f\u3001\u5728\u89c6\u53e3\u5916\u3001\u5143\u7d20\u5df2\u4e0d\u5728\u3002 */
sealed interface HitResult {
    data class Hit(val x: Int, val y: Int) : HitResult
    data class Obscured(val byName: String) : HitResult
    data object Offscreen : HitResult
    data object Gone : HitResult
}

/** \u969c\u788d\u5224\u5b9a\u7528:\u9875\u9762\u4e0a\u6709\u6ca1\u6709\u5bc6\u7801\u6846,\u8de8\u6e90\u6846\u67b6\u7684\u5b8c\u6574\u5730\u5740\u3002 */
data class PageFacts(val passwordField: Boolean, val frameUrls: List<String>)

/** \u8f93\u5165\u6846\u7684\u5f53\u524d\u503c;\u5bc6\u7801\u6846\u53ea\u7ed9\u957f\u5ea6\u3002 */
sealed interface FieldValue {
    data class Text(val value: String) : FieldValue
    data class Password(val length: Int) : FieldValue
    data object NotAField : FieldValue
}

/**
 * \u9875\u9762\u811a\u672c assets/web/page.js \u7684 App \u7aef:\u6ce8\u5165\u3001\u8c03\u7528\u3001\u8f6e\u8be2\u5f02\u6b65\u7ed3\u679c\u3002\u6a21\u578b\u5199\u7684\u811a\u672c\u4e0d\u7ecf\u8fd9\u91cc
 * (\u8bfb\u811a\u672c\u3001\u9875\u9762\u811a\u672c\u5404\u5728\u81ea\u5df1\u7684\u9694\u79bb\u4e16\u754c\u91cc\u8dd1),\u8fd9\u91cc\u53ea\u8c03\u7528\u6211\u4eec\u81ea\u5df1\u7684\u56fa\u5b9a\u4ee3\u7801\u3002
 * \u7cfb\u7edf\u652f\u6301\u65f6\u5728\u6bcf\u4e2a\u6587\u6863\u5f00\u59cb\u65f6\u6ce8\u5165(\u5148\u4e8e\u9875\u9762\u81ea\u5df1\u7684\u811a\u672c,\u539f\u59cb\u5165\u53e3\u4e0d\u4f1a\u88ab\u9875\u9762\u5148\u6539\u6389),\u5426\u5219\u5728\u52a0\u8f7d\u5b8c\u6210\u540e\u6ce8\u5165\u3002
 * \u9875\u9762\u4e0a\u53ea\u6709\u4e00\u4e2a\u968f\u673a\u540d\u5b57\u7684\u6865\u51fd\u6570,\u8981\u7528\u53ea\u6709\u8fd9\u91cc\u77e5\u9053\u7684\u5bc6\u94a5\u624d\u80fd\u53d6\u5230\u63a5\u53e3;\u9875\u9762\u62ff\u4e0d\u5230\u4efb\u4f55\u901a\u5f80 App \u7684\u5165\u53e3,
 * \u7ed3\u679c\u5168\u90e8\u7531\u8fd9\u91cc\u7ecf evaluateJavascript \u53d6\u56de\u3002\u4e3b\u6587\u6863\u6362\u4e86\u800c\u811a\u672c\u4e0d\u5728\u65f6,\u4e0b\u6b21\u8c03\u7528\u81ea\u52a8\u8865\u6ce8\u5165\u3002
 */
/** [useDocumentStart] \u4e3a false \u65f6\u53ea\u5728\u52a0\u8f7d\u5b8c\u6210\u540e\u6ce8\u5165(\u7cfb\u7edf\u4e0d\u652f\u6301\u6587\u6863\u5f00\u59cb\u6ce8\u5165\u65f6\u5c31\u662f\u8fd9\u6837;\u6d4b\u8bd5\u4e5f\u7528\u5b83)\u3002 */
class PageScript(private val tab: WebTab, private val useDocumentStart: Boolean = true) {
    /** \u9875\u9762\u4e0a\u6865\u51fd\u6570\u7684\u540d\u5b57;\u52a0\u8f7d\u5b8c\u6210\u540e\u6ce8\u5165\u65f6\u6bcf\u4e2a\u6587\u6863\u6362\u4e00\u4e2a(\u8fde\u540c\u5bc6\u94a5),\u6587\u6863\u5f00\u59cb\u6ce8\u5165\u65f6\u56fa\u5b9a\u7528\u6ce8\u518c\u65f6\u7684\u90a3\u4e00\u5bf9\u3002 */
    @Volatile internal var bridgeName = newBridgeName()
        private set
    @Volatile private var secret = UUID.randomUUID().toString()
    private val source: String by lazy {
        tab.view.context.assets.open(ASSET).bufferedReader().use { it.readText() }
    }
    private val bootstrap: String get() = "(\n$source\n)(${quote(bridgeName)},${quote(secret)})"
    private var documentStartRegistered = false

    /** \u662f\u5426\u8d70\u6587\u6863\u5f00\u59cb\u6ce8\u5165;\u4e3a false \u65f6\u9875\u9762\u811a\u672c\u53ef\u80fd\u5148\u4e8e\u672c\u811a\u672c\u6539\u52a8\u5168\u5c40\u5bf9\u8c61\u3002 */
    var documentStart: Boolean = false
        private set

    /** \u6ce8\u518c\u6587\u6863\u5f00\u59cb\u6ce8\u5165(\u53ea\u505a\u4e00\u6b21),\u5e76\u5728\u5f53\u524d\u6587\u6863\u91cc\u8fd8\u6ca1\u6709\u65f6\u6ce8\u5165\u3002 */
    suspend fun install() {
        withContext(Dispatchers.Main) {
            if (!documentStartRegistered) {
                documentStartRegistered = true
                if (useDocumentStart && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                    WebViewCompat.addDocumentStartJavaScript(tab.view, bootstrap, setOf("*"))
                    documentStart = true
                }
            }
        }
        if (!present()) inject()
    }

    private suspend fun present(): Boolean =
        raw("(function(){var g=window[${quote(bridgeName)}];return typeof g==='function'&&!!g(${quote(secret)});})()") == "true"

    // \u52a0\u8f7d\u5b8c\u6210\u540e\u6ce8\u5165:\u6bcf\u4e2a\u65b0\u6587\u6863\u7528\u65b0\u7684\u540d\u5b57\u548c\u5bc6\u94a5,\u4e0a\u4e00\u4e2a\u6587\u6863\u91cc\u6cc4\u9732\u7684\u540d\u5b57\u5bf9\u65b0\u6587\u6863\u6ca1\u7528
    private suspend fun inject() {
        if (!documentStart) {
            bridgeName = newBridgeName()
            secret = UUID.randomUUID().toString()
        }
        raw(bootstrap)
    }

    /**
     * \u89c6\u53e3\u5185\u53ef\u89c1\u5143\u7d20\u7684 JSON(PageTree \u7684\u8f93\u5165\u683c\u5f0f);\u9875\u9762\u8bfb\u4e0d\u5230\u65f6\u7ed9\u7a7a\u6811\u3002
     * \u7f16\u53f7\u8868\u6309 [key](\u5feb\u7167\u53f7)\u5b58,\u9875\u9762\u91cc\u4fdd\u7559\u6700\u8fd1\u51e0\u5f20;[key] \u4e3a null \u65f6\u53ea\u8bfb\u4e0d\u767b\u8bb0\u3002
     */
    suspend fun tree(key: String? = DEFAULT_KEY): String =
        call("tree(${key?.let(::quote) ?: "null"})")?.takeIf { it is JsonObject }?.toString() ?: EMPTY_TREE

    /**
     * \u7ecf DevTools \u5728\u9875\u9762\u4e3b\u73af\u5883\u91cc\u6c42\u503c\u7684\u8868\u8fbe\u5f0f:\u8fd4\u56de\u7f16\u53f7\u8868 [key](null \u4e3a\u6700\u8fd1\u4e00\u6b21\u8bfb\u5c4f)\u91cc\u7684\u5143\u7d20\u6570\u7ec4,\u811a\u672c\u4e0d\u5728\u65f6\u4e3a null\u3002
     * \u53ea\u7ed9 DevTools \u7528(\u8fd4\u56de\u7684\u662f\u5143\u7d20\u5bf9\u8c61),\u4e0d\u7ecf [call]\u3002
     */
    internal fun refNodesExpression(key: String?): String =
        "(function(){var g=window[${quote(bridgeName)}];var m=typeof g==='function'&&g(${quote(secret)});" +
            "return m?m.refNodes(${key?.let(::quote) ?: "null"}):null;})()"

    suspend fun facts(): PageFacts {
        val r = call("facts()") as? JsonObject ?: return PageFacts(false, emptyList())
        val frames = (r["frames"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }
        return PageFacts(r["password"]?.jsonPrimitive?.booleanOrNull == true, frames)
    }

    suspend fun mutationCount(): Long = (call("mutationCount()") as? JsonPrimitive)?.long ?: 0L

    /** \u5148\u628a\u5143\u7d20\u6eda\u8fdb\u89c6\u53e3\u4e2d\u592e,\u518d\u7ed9\u5b83\u53ef\u89c1\u90e8\u5206\u7684\u4e2d\u5fc3(\u9876\u5c42\u89c6\u53e3 CSS \u50cf\u7d20);\u5143\u7d20\u5df2\u4e0d\u5728\u4e3a null\u3002 */
    suspend fun centerOf(ref: String, key: String = DEFAULT_KEY): Pair<Int, Int>? = pair(call("centerOf(${quote(ref)},${quote(key)})"))

    suspend fun hitTest(ref: String, key: String = DEFAULT_KEY): HitResult {
        val r = call("hitTest(${quote(ref)},${quote(key)})") as? JsonObject ?: return HitResult.Gone
        return when (r["k"]?.jsonPrimitive?.content) {
            "hit" -> HitResult.Hit(r["x"]!!.jsonPrimitive.int, r["y"]!!.jsonPrimitive.int)
            "obscured" -> HitResult.Obscured(r["by"]?.jsonPrimitive?.content.orEmpty())
            "offscreen" -> HitResult.Offscreen
            else -> HitResult.Gone
        }
    }

    /** [ref] \u4e3a null \u65f6\u8bfb\u5f53\u524d\u7126\u70b9\u6240\u5728\u7684\u8f93\u5165\u6846\u3002 */
    /** \u9875\u9762\u91cc\u4e00\u4e2a blob: \u7f51\u5740\u7684\u5185\u5bb9;\u8bfb\u4e0d\u51fa\u3001\u8d85\u8fc7 [maxBytes] \u65f6\u7ed9\u539f\u56e0\u3002 */
    sealed interface Blob {
        class Ok(val mime: String?, val bytes: ByteArray) : Blob
        class Failed(val error: String) : Blob
    }

    /**
     * \u8ba9\u9875\u9762\u811a\u672c\u628a blob: \u5185\u5bb9\u8bfb\u6210 base64,\u5206\u6bb5\u53d6\u56de\u518d\u89e3\u7801\u3002\u9875\u9762\u62a5\u7684\u957f\u5ea6\u4e0e\u6bcf\u6bb5\u5185\u5bb9\u90fd\u6309 [BlobChunks] \u7684\u4e0a\u9650\u6838;
     * \u7b49\u7ed3\u679c\u8d85\u65f6\u3001\u51fa\u9519\u90fd\u8ba9\u9875\u9762\u4e22\u6389\u8fd9\u4efd\u5185\u5bb9(\u9875\u9762\u90a3\u8fb9\u53e6\u6709\u5230\u671f\u81ea\u6e05)\u3002
     */
    suspend fun readBlob(url: String, maxBytes: Long): Blob {
        val token = nextToken()
        try {
            if (call("startBlob(${quote(token)},${quote(url)},$maxBytes)") == null) return Blob.Failed(BlobChunks.UNREADABLE)
            val meta = poll(token, BLOB_TIMEOUT_MS) as? JsonObject ?: return Blob.Failed(BlobChunks.UNREADABLE)
            if ((meta["ok"] as? JsonPrimitive)?.booleanOrNull != true) return Blob.Failed((meta["error"] as? JsonPrimitive)?.content ?: BlobChunks.UNREADABLE)
            val length = (meta["length"] as? JsonPrimitive)?.intOrNull ?: return Blob.Failed(BlobChunks.UNREADABLE)
            val chunks = BlobChunks(length, maxBytes)
            chunks.refusal()?.let { return Blob.Failed(it) }
            while (!chunks.complete) {
                val part = (call("blobChunk(${quote(token)},${chunks.received})") as? JsonPrimitive)?.content ?: return Blob.Failed(BlobChunks.UNREADABLE)
                if (part.isEmpty()) break
                chunks.add(part)?.let { return Blob.Failed(it) }
            }
            return when (val o = chunks.finish()) {
                is BlobChunks.Outcome.Ok -> Blob.Ok((meta["mime"] as? JsonPrimitive)?.content?.ifBlank { null }, o.bytes)
                is BlobChunks.Outcome.Failed -> Blob.Failed(o.error)
            }
        } finally {
            call("blobDone(${quote(token)})")
        }
    }

    /**
     * \u9875\u9762\u5728\u6307\u5411 [url] \u7684\u94fe\u63a5\u4e0a\u7ed9\u7684\u4e0b\u8f7d\u540d(`<a download="…">`):\u70b9\u51fb\u65f6\u9875\u9762\u811a\u672c\u8bb0\u4e0b\u7684,\u6216\u6587\u6863\u91cc\u6307\u5411\u5b83\u7684\u94fe\u63a5\u4e0a\u7684\u3002
     * \u6ca1\u6709\u4e3a null\u3002\u540d\u5b57\u662f\u7f51\u9875\u7ed9\u7684,\u7531\u4e0b\u8f7d\u90a3\u8fb9\u6309\u6587\u4ef6\u540d\u89c4\u5219\u6e05\u6d17\u3002\u5f88\u957f\u7684 data: \u7f51\u5740\u4e0d\u62ff\u53bb\u6bd4\u3002
     */
    suspend fun downloadName(url: String): String? {
        if (url.length > MAX_NAMED_URL_CHARS) return null
        return (call("downloadName(${quote(url)})") as? JsonPrimitive)?.takeIf { it.isString }?.content
    }

    /** \u4e3b\u6587\u6863\u54cd\u5e94\u7684 HTTP \u72b6\u6001;\u62ff\u4e0d\u5230\u4e3a null\u3002 */
    suspend fun navStatus(): Int? = (call("navStatus()") as? JsonPrimitive)?.intOrNull

    /** \u5f53\u524d\u7126\u70b9\u662f\u4e0d\u662f\u8fd9\u4e2a\u5143\u7d20(\u6216\u5728\u5b83\u8fd9\u4e2a\u53ef\u7f16\u8f91\u533a\u91cc)\u3002 */
    suspend fun isActive(ref: String, key: String = DEFAULT_KEY): Boolean =
        (call("isActive(${quote(ref)},${quote(key)})") as? JsonPrimitive)?.booleanOrNull == true

    suspend fun fieldValue(ref: String?, key: String = DEFAULT_KEY): FieldValue {
        val r = call("fieldValue(${ref?.let(::quote) ?: "null"},${quote(key)})") as? JsonObject ?: return FieldValue.NotAField
        return when (r["k"]?.jsonPrimitive?.content) {
            "password" -> FieldValue.Password(r["len"]!!.jsonPrimitive.int)
            "text" -> FieldValue.Text(r["v"]?.jsonPrimitive?.content.orEmpty())
            else -> FieldValue.NotAField
        }
    }

    /**
     * \u6574\u9875\u53ef\u8bfb\u6587\u5b57(PageText \u7684 JSON)\u3002[scroll] \u4e3a\u771f\u65f6\u8bfb\u7b2c\u4e00\u9875\u524d\u5148\u5f80\u4e0b\u6eda\u81f3\u591a 5 \u5c4f\u89e6\u53d1\u61d2\u52a0\u8f7d,\u8bfb\u5b8c\u590d\u4f4d;
     * \u6838\u5b9e\u7ed3\u679c\u65f6\u7528 false,\u4e0d\u78b0\u9875\u9762\u7684\u6eda\u52a8\u4f4d\u7f6e\u3002
     */
    suspend fun readPage(maxChars: Int, offset: Int, scroll: Boolean = true): String {
        val token = nextToken()
        val max = maxChars.coerceIn(1, MAX_READ_CHARS)
        if (call("startRead(${quote(token)},$max,${offset.coerceAtLeast(0)},$scroll)") == null) return error("read_failed", "page script unavailable")
        val r = poll(token, READ_TIMEOUT_MS)
        if (r == null) {
            call("discard(${quote(token)})")
            return error("read_failed", "page did not finish reading")
        }
        return r.toString()
    }

    /** web_read_page \u7684\u6574\u9875\u8bfb\u53d6(\u5206\u6bb5\u3001\u53ef\u6298\u53e0\u7684\u5217\u8868\u5757\u3001\u8d28\u91cf\u8ff9\u8c61;\u683c\u5f0f\u89c1 PageDigest),\u4e0d\u6eda\u52a8;\u8bfb\u4e0d\u5230\u4e3a null\u3002 */
    suspend fun digest(): JsonObject? {
        val token = nextToken()
        if (call("startDigest(${quote(token)},${PageDigest.scriptOptions})") == null) return null
        val r = poll(token, READ_TIMEOUT_MS)
        if (r == null) call("discard(${quote(token)})")
        return (r as? JsonObject)?.takeIf { it["error"] == null }
    }

    /** \u6b63\u6587\u7684(\u957f\u5ea6, \u6458\u8981),\u5224\u65ad\u6b63\u6587\u7a33\u5b9a\u7528;\u8bfb\u4e0d\u5230\u4e3a null\u3002 */
    suspend fun contentSample(): Pair<Int, Int>? = runCatching { pair(call("contentSample()")) }.getOrNull()

    /**
     * \u5f80\u4e0b\u6eda\u51e0\u5c4f\u89e6\u53d1\u61d2\u52a0\u8f7d,\u6eda\u5b8c\u624d\u8fd4\u56de;\u4e4b\u540e\u5fc5\u987b\u8c03 [endLazy] \u590d\u4f4d\u6eda\u52a8\u4f4d\u7f6e\u3002\u8fd4\u56de\u4ee4\u724c;\u9875\u9762\u811a\u672c\u4e0d\u5728\u65f6\u4e3a null\u3002
     */
    suspend fun startLazy(): String? {
        val token = nextToken()
        if (call("startLazy(${quote(token)})") == null) return null
        poll(token, LAZY_TIMEOUT_MS)
        return token
    }

    suspend fun endLazy(token: String) {
        call("endLazy(${quote(token)})")
    }

    /** \u6eda\u52a8\u4f4d\u7f6e(CSS \u50cf\u7d20);[ref] \u4e3a null \u65f6\u662f\u9875\u9762\u672c\u8eab\u3002\u5143\u7d20\u5df2\u4e0d\u5728\u4e3a null\u3002 */
    suspend fun scrollState(ref: String?, key: String = DEFAULT_KEY): Pair<Int, Int>? =
        pair(call("scrollState(${ref?.let(::quote) ?: "null"},${quote(key)})"))

    private suspend fun poll(token: String, timeoutMs: Long): JsonElement? {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            val r = call("take(${quote(token)})")
            if (r != null && r !is JsonNull) return r
            if (tab.crashed) return null
            delay(POLL_MS)
        }
        return null
    }

    /** \u8c03\u7528\u9875\u9762\u811a\u672c\u7684\u4e00\u4e2a\u65b9\u6cd5;\u811a\u672c\u4e0d\u5728(\u4e3b\u6587\u6863\u6362\u8fc7)\u65f6\u6ce8\u5165\u540e\u91cd\u8bd5\u4e00\u6b21\u3002\u53d6\u4e0d\u5230\u7ed3\u679c\u4e3a null\u3002 */
    private suspend fun call(expr: String): JsonElement? {
        repeat(2) { attempt ->
            val js = "(function(){var g=window[${quote(bridgeName)}];var m=typeof g==='function'&&g(${quote(secret)});" +
                "if(!m)return {missing:1};return {v:m.$expr};})()"
            val r = raw(js) ?: return null
            if (r == "null") return null
            val o = runCatching { Json.parseToJsonElement(r) }.getOrNull() as? JsonObject ?: return null
            if (o["missing"] == null) return o["v"] ?: JsonNull
            if (attempt == 0) inject()
        }
        return null
    }

    /** evaluateJavascript \u7684\u539f\u59cb\u56de\u8c03\u5b57\u7b26\u4e32;\u8d85\u65f6\u6216\u6807\u7b7e\u5df2\u4f5c\u5e9f\u4e3a null\u3002 */
    private suspend fun raw(js: String, timeoutMs: Long = CALL_TIMEOUT_MS): String? {
        if (tab.crashed) return null
        return withTimeoutOrNull(timeoutMs) {
            withContext(Dispatchers.Main) {
                suspendCancellableCoroutine { c -> tab.view.evaluateJavascript(js) { c.resume(it) } }
            }
        }
    }

    private fun pair(e: JsonElement?): Pair<Int, Int>? {
        val a = e as? JsonArray ?: return null
        if (a.size != 2) return null
        return a[0].jsonPrimitive.int to a[1].jsonPrimitive.int
    }

    private fun nextToken() = UUID.randomUUID().toString()

    private fun error(code: String, message: String) = buildJsonObject {
        put("ok", false)
        put("error", code)
        put("message", message)
    }.toString()

    private fun quote(s: String) = JsonPrimitive(s).toString()

    companion object {
        private fun newBridgeName() = "_" + UUID.randomUUID().toString().replace("-", "").take(16)
        private const val ASSET = "web/page.js"
        private const val MAX_NAMED_URL_CHARS = 100_000
        /** \u4e0d\u6307\u5b9a\u5feb\u7167\u53f7\u65f6\u9875\u9762\u811a\u672c\u7528\u7684\u7f16\u53f7\u8868\u3002 */
        const val DEFAULT_KEY = "default"
        private const val MAX_READ_CHARS = 30_000
        private const val READ_TIMEOUT_MS = 15_000L
        /** \u6eda\u51e0\u5c4f\u3001\u6bcf\u5c4f\u7b49\u4e00\u4f1a\u513f,\u6b63\u5e38\u4e24\u79d2\u5185\u6eda\u5b8c;\u9875\u9762\u5361\u4f4f\u65f6\u4e0d\u4e3a\u5b83\u62d6\u4f4f\u8bfb\u9875\u3002 */
        private const val LAZY_TIMEOUT_MS = 5_000L
        private const val BLOB_TIMEOUT_MS = 30_000L
        private const val CALL_TIMEOUT_MS = 5_000L
        private const val POLL_MS = 100L
        private const val EMPTY_TREE = """{"els":[],"vw":0,"vh":0,"dpr":1,"trunc":false,"mut":0}"""
    }
}
