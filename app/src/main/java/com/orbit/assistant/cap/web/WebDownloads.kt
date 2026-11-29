package com.orbit.assistant.cap.web

import com.orbit.assistant.core.workspace.SandboxTree
import android.util.Log
import com.orbit.assistant.core.workspace.GatedFile
import com.orbit.assistant.core.workspace.SandboxError
import com.orbit.assistant.core.workspace.WorkspaceFileGate
import com.orbit.assistant.core.cap.web.DownloadAddressPolicy
import com.orbit.assistant.core.cap.web.DownloadInfo
import com.orbit.assistant.core.cap.web.WebUrlPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.URI
import java.net.URLDecoder
import java.util.Base64
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * \u7f51\u9875\u4e0b\u8f7d:\u6587\u4ef6\u843d\u5728\u672c\u5bf9\u8bdd\u5de5\u4f5c\u533a\u7684 downloads/ \u4e0b(\u6c99\u7bb1\u91cc\u770b\u5230\u7684\u662f /workspace/downloads/<\u540d\u5b57>)\u3002
 * \u5de5\u4f5c\u533a\u53ea\u662f App \u79c1\u6709\u76ee\u5f55\u91cc\u7684\u4e00\u4e2a\u6587\u4ef6\u5939,\u4e0b\u8f7d\u4e0d\u4f9d\u8d56\u6c99\u7bb1\u3002\u4e0b\u8f7d\u7684\u6587\u4ef6\u53ea\u4fdd\u5b58,\u4e0d\u6253\u5f00\u3001\u4e0d\u5b89\u88c5(APK \u4e5f\u4e00\u6837)\u3002
 *
 * - \u540d\u5b57\u53d6 Content-Disposition(\u4f18\u5148 filename*),\u5426\u5219\u53d6\u9875\u9762\u5728\u94fe\u63a5\u4e0a\u7ed9\u7684\u540d\u5b57(`<a download>`,\u7531\u9875\u9762\u811a\u672c\u95ee\u6765),\u518d\u5426\u5219\u53d6\u7f51\u5740\u6700\u540e\u4e00\u6bb5
 *   (blob:/data: \u7684\u7f51\u5740\u4e0d\u7b97);\u53bb\u6389\u8def\u5f84\u3001\u63a7\u5236\u5b57\u7b26\u4e0e\u53cc\u5411\u63a7\u5236\u7b26\u3001\u5f00\u5934\u7684\u70b9,
 *   \u81f3\u591a 80 \u5b57\u3001\u6309\u5b57\u8282\u622a\u77ed(\u4fdd\u7559\u6269\u5c55\u540d),\u7a7a\u540d\u7528 download,\u91cd\u540d\u52a0\u300c (2)\u300d\u3002\u540d\u5b57\u662f\u7f51\u9875\u7ed9\u7684,\u4ea4\u7ed9\u6a21\u578b\u65f6\u6807\u660e\u662f\u7f51\u9875\u6570\u636e\u3002
 * - \u843d\u76d8\u7ecf [gate]:\u5728 downloads/ \u91cc\u65b0\u5efa(\u4ece\u4e0d\u8986\u76d6\u5df2\u6709\u7684\u540d\u5b57),\u6309\u53e5\u67c4\u6838\u5b9e\u540e\u5728\u540c\u4e00\u4e2a\u53e5\u67c4\u4e0a\u5199;\u5931\u8d25\u53ea\u5220\u8fd9\u4e2a\u6587\u4ef6\u672c\u8eab\u3002
 *   downloads/ \u88ab\u6362\u6210\u94fe\u63a5(\u6c99\u7bb1\u91cc\u7684\u547d\u4ee4\u505a\u5f97\u5230)\u65f6\u62d2\u7edd,\u6807 unsafe_path\u3002
 * - \u8bf7\u6c42\u5e26\u4e0a\u8be5\u7f51\u5740\u7684 Cookie(\u6bcf\u6b21\u8df3\u8f6c\u90fd\u6309\u8df3\u8f6c\u540e\u7684\u5730\u5740\u53d6)\u3001UA \u4e0e\u6765\u6e90\u9875;\u53ea\u53d6 http/https\u3002
 *   \u6bcf\u4e00\u8df3\u90fd\u8fc7 [addressRefusal](\u4e0e web_navigate \u540c\u4e00\u6761\u89c4\u5219,\u53e6\u5916\u4e0d\u8bb8\u672c\u673a\u4e0e\u5c40\u57df\u7f51),\u8df3\u5230\u4e0d\u8bb8\u7684\u5730\u5740\u6807 blocked_redirect;
 *   \u57df\u540d\u89e3\u6790\u5230\u5185\u7f51\u4e5f\u62d2\u7edd([dns])\u3002
 * - \u5355\u6587\u4ef6\u4e0a\u9650 [maxBytes],\u8d85\u51fa\u4e2d\u6b62\u3001\u5220\u6389\u534a\u622a\u6587\u4ef6\u3001\u6807 too_large;blob:/data: \u7684\u5185\u5bb9\u4e0a\u9650 [maxBlobBytes]\u3002
 * - \u4e00\u4e2a\u4efb\u52a1\u81f3\u591a [maxFiles] \u4e2a\u6587\u4ef6\u3001\u5171 [maxTotalBytes](download_limit);\u4e00\u6b21\u4e0b\u8f7d(\u542b\u6240\u6709\u8df3\u8f6c)\u81f3\u591a [timeoutMs](timed_out)\u3002
 */
class WebDownloads(
    private val workspaceDir: File,
    private val gate: WorkspaceFileGate,
    /** \u5de5\u4f5c\u533a\u6240\u5728\u90a3\u68f5\u6811\u7684\u9501:\u4e0b\u8f7d\u843d\u76d8\u5728\u5b83\u7684\u8bb8\u53ef\u91cc\u5199\u3002 */
    private val tree: SandboxTree,
    http: OkHttpClient,
    private val cookies: (String) -> String?,
    private val scope: CoroutineScope,
    private val maxBytes: Long = 200L shl 20,
    private val maxBlobBytes: Long = 20L shl 20,
    private val maxFiles: Int = 50,
    private val maxTotalBytes: Long = 1L shl 30,
    private val timeoutMs: Long = 10 * 60_000L,
    /** \u4e0d\u80fd\u53d6\u7684\u539f\u56e0(null = \u80fd\u53d6);\u6d4b\u8bd5\u91cc\u653e\u884c\u672c\u673a\u7684\u6d4b\u8bd5\u670d\u52a1\u5668\u3002 */
    private val addressRefusal: (String) -> String? = DownloadAddressPolicy::refusal,
    dns: Dns = DownloadAddressPolicy.guardedDns(),
) {
    private class Entry(val file: String, val mime: String?) {
        @Volatile var bytes = 0L
        @Volatile var status = RUNNING
        @Volatile var error: String? = null
        /** \u5199\u5165\u7528\u7684\u53e5\u67c4(\u5df2\u8fc7\u5173\u53e3\u6838\u5b9e);\u7ed3\u675f(\u5b8c\u6210\u6216\u5931\u8d25)\u65f6\u5173\u6389\u3002 */
        var gated: GatedFile? = null
        /** \u5360\u7740\u4efb\u52a1\u989d\u5ea6(\u4e00\u4e2a\u6587\u4ef6 + [charged] \u4e2a\u5df2\u5199\u7684\u5b57\u8282)\u3002 */
        var counted = false
        var charged = 0L
    }

    private val entries = mutableListOf<Entry>()
    /** \u989d\u5ea6:\u5360\u7740\u7684\u6587\u4ef6\u6570\u4e0e\u5df2\u5199\u5b57\u8282\u6570,\u90fd\u5728 synchronized(entries) \u91cc\u6539\u3002 */
    private var files = 0
    private var totalBytes = 0L

    private val client = http.newBuilder()
        // \u8df3\u8f6c\u81ea\u5df1\u4e00\u8df3\u4e00\u8df3\u8d70,\u6bcf\u4e00\u8df3\u90fd\u67e5\u5730\u5740
        .followRedirects(false)
        .followSslRedirects(false)
        .dns(dns)
        // \u8df3\u8f6c\u540e\u7684\u6bcf\u4e00\u6b21\u8bf7\u6c42\u90fd\u6309\u5b83\u81ea\u5df1\u7684\u5730\u5740\u5e26 Cookie
        .addNetworkInterceptor { chain ->
            val req = chain.request()
            val c = cookies(req.url.toString())
            chain.proceed(if (c.isNullOrEmpty()) req else req.newBuilder().header("Cookie", c).build())
        }
        .build()

    /** \u6b63\u5728\u95ee\u9875\u9762\u8981\u540d\u5b57\u3001\u8fd8\u6ca1\u767b\u8bb0\u7684\u4e0b\u8f7d\u3002 */
    private val naming = AtomicInteger()

    /**
     * \u9875\u9762\u7ed9\u4e0b\u8f7d\u8d77\u7684\u540d\u5b57(`<a download>`)\u53ea\u5728\u9875\u9762\u91cc,\u4e0b\u8f7d\u76d1\u542c\u62ff\u4e0d\u5230:\u5148\u7528 [pageName] \u95ee\u9875\u9762,\u95ee\u5230(\u6216\u95ee\u4e0d\u5230)\u540e\u4ea4\u7ed9 [then] \u767b\u8bb0\u3002
     * \u95ee\u540d\u5b57\u7684\u8fd9\u4e00\u4f1a\u513f\u4e5f\u7b97\u4e0b\u8f7d\u5df2\u5f00\u59cb,[awaitNamed] \u7b49\u5b83\u4eec\u767b\u8bb0\u5b8c\u3002[then] \u5728\u5199 `files/sandbox/` \u7684\u8bb8\u53ef\u91cc\u8dd1(\u89c1 SandboxTree)\u3002
     */
    fun withPageName(pageName: suspend () -> String?, then: (String?) -> Unit) {
        naming.incrementAndGet()
        scope.launch {
            try {
                val name = try { pageName() } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
                tree.shared { then(name) }
            } finally {
                naming.decrementAndGet()
            }
        }
    }

    /** \u7b49\u6b63\u5728\u95ee\u540d\u5b57\u7684\u4e0b\u8f7d\u90fd\u767b\u8bb0\u4e0a,\u81f3\u591a [capMs]\u3002 */
    suspend fun awaitNamed(capMs: Long) {
        withTimeoutOrNull(capMs) { while (naming.get() > 0) delay(NAMING_POLL_MS) }
    }

    /**
     * \u5f00\u59cb\u4e0b\u8f7d [url];\u7acb\u5373\u8fd4\u56de\u6c99\u7bb1\u8def\u5f84,\u72b6\u6001\u5148\u662f running\u3002[suggested] \u662f\u9875\u9762\u7ed9\u7684\u540d\u5b57\u3002
     * [viaPage]:\u81ea\u5df1\u56e0 TLS / \u63e1\u624b\u4e00\u7c7b\u7684\u9519\u8bef\u8fde\u4e0d\u4e0a\u65f6(\u8fd8\u6ca1\u5199\u8fdb\u4efb\u4f55\u5b57\u8282)\u6539\u7531\u9875\u9762\u7528\u6d4f\u89c8\u5668\u81ea\u5df1\u7684\u7f51\u7edc\u6808\u53bb\u53d6(\u81f3\u591a\u7ed9\u7684\u5b57\u8282\u6570);
     * \u53d6\u5230\u4e3a (\u5185\u5bb9, \u7c7b\u578b),\u53d6\u4e0d\u5230\u4e3a null\u3002\u4e0d\u7ed9\u5c31\u4e0d\u6362\u3002\u8c03\u7528\u65b9\u53ea\u5728\u7f51\u5740\u548c\u9875\u9762\u540c\u6e90\u65f6\u7ed9\u5b83(\u9875\u9762\u90a3\u8fb9\u4e5f\u53ea\u53d6\u540c\u6e90\u3001\u4e0d\u8ddf\u968f\u8df3\u8f6c);
     * \u6362\u8def\u524d\u518d\u8fc7\u4e00\u904d\u5730\u5740\u89c4\u5219\u3002
     */
    fun start(
        url: String, ua: String, contentDisposition: String?, mime: String?, referer: String?, suggested: String? = null,
        viaPage: (suspend (Long) -> Pair<ByteArray, String?>?)? = null,
    ): String {
        val name = fileName(contentDisposition, url, mime, suggested)
        if (WebUrlPolicy.checkNavigable(url) != null || !(url.startsWith("http://", true) || url.startsWith("https://", true))) {
            return failed(name, mime, "not_a_web_address")
        }
        if (addressRefusal(url) != null) return failed(name, mime, BLOCKED_ADDRESS)
        val entry = reserve(name, mime)
        if (entry.status == FAILED) return entry.file
        scope.launch {
            val unreached = try {
                tree.shared { fetch(url, ua, referer, entry) }
            } catch (e: CancellationException) {
                fail(entry, "cancelled")
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "download failed", e)
                networkError(e)
            }
            if (unreached != null) fallBack(entry, url, unreached, viaPage)
        }
        return entry.file
    }

    /**
     * \u81ea\u5df1\u6ca1\u8fde\u4e0a([reason] \u5e26\u7740\u771f\u5b9e\u7684\u51fa\u9519\u7c7b\u578b):\u662f TLS / \u63e1\u624b\u4e00\u7c7b\u3001\u7ed9\u4e86 [viaPage]\u3001\u5730\u5740\u4ecd\u8fc7\u5f97\u4e86\u89c4\u5219\u65f6\u6539\u7531\u9875\u9762\u53bb\u53d6,
     * \u53d6\u5230\u5c31\u5b58\u4e0b;\u5426\u5219\u7167\u539f\u56e0\u8bb0\u5931\u8d25\u3002
     */
    private suspend fun fallBack(entry: Entry, url: String, reason: String, viaPage: (suspend (Long) -> Pair<ByteArray, String?>?)?) {
        val usable = viaPage?.takeIf { reason.startsWith(TLS_ERROR) && addressRefusal(url) == null }
        val got = usable?.let { read ->
            try { read(maxBlobBytes) } catch (e: CancellationException) { fail(entry, "cancelled"); throw e } catch (e: Exception) { null }
        }
        if (got == null) return fail(entry, reason)
        if (got.first.size > maxBlobBytes) return fail(entry, TOO_LARGE)
        tree.shared { write(entry, got.first) }
    }

    /** \u9875\u9762\u811a\u672c\u8bfb\u51fa\u6765\u7684 blob: \u5185\u5bb9,\u6216\u89e3\u51fa\u6765\u7684 data: \u5185\u5bb9,\u76f4\u63a5\u5b58\u4e0b\u3002 */
    fun save(sourceUrl: String, contentDisposition: String?, mime: String?, bytes: ByteArray, suggested: String? = null): String {
        val name = localName(sourceUrl, contentDisposition, mime, suggested)
        if (bytes.size > maxBlobBytes) return failed(name, mime, TOO_LARGE)
        val entry = reserve(name, mime)
        if (entry.status == FAILED) return entry.file
        write(entry, bytes)
        return entry.file
    }

    /**
     * blob: \u4e0b\u8f7d:\u5148\u767b\u8bb0(running),\u518d\u7531 [read] \u8ba9\u9875\u9762\u628a\u5185\u5bb9\u8bfb\u51fa\u6765(\u81f3\u591a [maxBlobBytes]);\u8bfb\u4e0d\u51fa\u7ed9\u539f\u56e0\u3002
     * [read] \u8fd4\u56de (\u5185\u5bb9, \u9875\u9762\u62a5\u7684\u7c7b\u578b) \u6216\u5931\u8d25\u539f\u56e0\u3002
     */
    fun startFrom(
        sourceUrl: String, contentDisposition: String?, mime: String?, suggested: String? = null,
        read: suspend (Long) -> Pair<ByteArray, String?>?,
    ): String {
        val name = localName(sourceUrl, contentDisposition, mime, suggested)
        val entry = reserve(name, mime)
        if (entry.status == FAILED) return entry.file
        scope.launch {
            try {
                val got = read(maxBlobBytes) ?: return@launch fail(entry, "unreadable")
                if (got.first.size > maxBlobBytes) return@launch fail(entry, TOO_LARGE)
                tree.shared { write(entry, got.first) }
            } catch (e: CancellationException) {
                fail(entry, "cancelled")
                throw e
            } catch (e: BlobRefused) {
                fail(entry, e.reason)
            } catch (e: Exception) {
                Log.w(TAG, "blob download failed", e)
                fail(entry, "unreadable")
            }
        }
        return entry.file
    }

    /** [startFrom] \u7684\u8bfb\u53d6\u65b9\u62a5\u7684\u660e\u786e\u539f\u56e0(\u5982 too_large)\u3002 */
    class BlobRefused(val reason: String) : Exception(reason)

    private fun localName(sourceUrl: String, contentDisposition: String?, mime: String?, suggested: String?) =
        fileName(contentDisposition, sourceUrl.takeUnless { it.startsWith("blob:", true) || it.startsWith("data:", true) }.orEmpty(), mime, suggested)

    private fun write(entry: Entry, bytes: ByteArray) {
        try {
            if (!charge(entry, bytes.size.toLong())) return fail(entry, DOWNLOAD_LIMIT)
            entry.gated!!.write(bytes)
            entry.bytes = bytes.size.toLong()
            done(entry)
        } catch (e: IOException) {
            fail(entry, "write_failed")
        }
    }

    /**
     * data: \u7f51\u5740:\u6309 base64 \u6216\u767e\u5206\u53f7\u7f16\u7801\u89e3\u51fa\u6765\u5b58\u4e0b;\u89e3\u4e0d\u51fa\u6765\u8bb0\u5931\u8d25\u3002
     * \u89e3\u7801\u524d\u5148\u6309\u957f\u5ea6\u5224\u65ad:base64 \u6bcf 4 \u4e2a\u5b57\u662f 3 \u4e2a\u5b57\u8282,\u767e\u5206\u53f7\u7f16\u7801\u6bcf\u4e2a\u5b57\u8282\u81f3\u5c11 1 \u4e2a\u5b57,\u8d85\u51fa\u4e0a\u9650\u7684\u4e0d\u89e3\u3002
     */
    fun dataUrl(url: String, contentDisposition: String?, suggested: String? = null): String {
        val comma = url.indexOf(',')
        val header = if (comma < 0) "" else url.substring(0, comma)
        val mime = header.removePrefix("data:").substringBefore(';').ifBlank { null }
        val base64 = header.endsWith(";base64", true)
        val payloadLength = if (comma < 0) 0L else (url.length - comma - 1).toLong()
        val limit = if (base64) maxBlobBytes * 4 / 3 + 8 else maxBlobBytes * 3
        if (payloadLength > limit) return failed(fileName(contentDisposition, "", mime, suggested), mime, TOO_LARGE)
        val payload = if (comma < 0) "" else url.substring(comma + 1)
        val bytes = runCatching {
            if (base64) Base64.getDecoder().decode(payload) else decodeDataPayload(payload)
        }.getOrNull() ?: return failed(fileName(contentDisposition, "", mime, suggested), mime, "bad_data_url")
        return save(url, contentDisposition, mime, bytes, suggested)
    }

    fun list(): List<DownloadInfo> = synchronized(entries) {
        entries.map { DownloadInfo(it.file, it.bytes, it.mime, it.status, it.error) }
    }

    /** \u8fd9\u6b21\u4e4b\u540e\u65b0\u5f00\u59cb\u7684\u4e0b\u8f7d;\u7528\u6765\u5728\u89e6\u53d1\u4e0b\u8f7d\u7684\u90a3\u6b21\u52a8\u4f5c\u7ed3\u679c\u91cc\u63d0\u4e00\u53e5\u3002 */
    fun count(): Int = synchronized(entries) { entries.size }

    fun since(count: Int): List<DownloadInfo> = list().drop(count)

    /**
     * \u4e00\u8df3\u4e00\u8df3\u5730\u53d6:\u6bcf\u4e00\u8df3\u5148\u67e5\u5730\u5740;\u6574\u4e2a\u4e0b\u8f7d(\u542b\u8df3\u8f6c\u4e0e\u8bfb\u6b63\u6587)\u4e0d\u8d85\u8fc7 [timeoutMs]\u3002
     * \u8fde\u4e0d\u4e0a(\u8fd8\u6ca1\u5199\u8fdb\u4efb\u4f55\u5b57\u8282)\u65f6\u4e0d\u8bb0\u5931\u8d25,\u8fd4\u56de\u539f\u56e0\u4ea4\u7ed9\u8c03\u7528\u65b9\u6362\u8def;\u5176\u4f59\u60c5\u51b5\u81ea\u5df1\u8bb0\u5b8c,\u8fd4\u56de null\u3002
     */
    private fun fetch(url: String, ua: String, referer: String?, entry: Entry): String? {
        val deadline = System.nanoTime() + timeoutMs * 1_000_000
        var current = url.toHttpUrlOrNull() ?: return fail(entry, "not_a_web_address").let { null }
        var hops = 0
        while (true) {
            val left = (deadline - System.nanoTime()) / 1_000_000
            if (left <= 0) return fail(entry, TIMED_OUT).let { null }
            val req = Request.Builder().url(current).header("User-Agent", ua).apply { referer?.let { header("Referer", it) } }.build()
            val call = client.newCall(req)
            call.timeout().timeout(left, TimeUnit.MILLISECONDS)
            val resp = try {
                call.execute()
            } catch (e: IOException) {
                val reason = failureOf(e, hops, deadline)
                // TLS / \u63e1\u624b\u4e00\u7c7b\u7684\u9519\u8bef\u3001\u800c\u4e14\u8fd8\u5728\u7b2c\u4e00\u8df3:\u4ea4\u7ed9\u8c03\u7528\u65b9\u51b3\u5b9a\u8981\u4e0d\u8981\u6539\u7531\u9875\u9762\u53bb\u53d6;\u5730\u5740\u88ab\u62d2\u3001\u8d85\u65f6\u3001\u8df3\u8f6c\u540e\u7684\u9519\u8bef\u7167\u5b9e\u8bb0
                if (reason.startsWith(TLS_ERROR) && hops == 0) return reason
                return fail(entry, reason).let { null }
            }
            try {
                if (resp.isRedirect) {
                    val next = resp.header("Location")?.let { resp.request.url.resolve(it) } ?: return fail(entry, "http_${resp.code}").let { null }
                    if (++hops > MAX_REDIRECTS) return fail(entry, "too_many_redirects").let { null }
                    if (addressRefusal(next.toString()) != null) return fail(entry, BLOCKED_REDIRECT).let { null }
                    current = next
                    continue
                }
                if (!resp.isSuccessful) return fail(entry, "http_${resp.code}").let { null }
                val body = resp.body ?: return fail(entry, "empty_response").let { null }
                if (body.contentLength() > maxBytes) return fail(entry, TOO_LARGE).let { null }
                val out = entry.gated ?: return null
                val input = body.byteStream()
                val buf = ByteArray(BUFFER)
                var total = 0L
                while (true) {
                    val n = try { input.read(buf) } catch (e: IOException) { return fail(entry, failureOf(e, hops, deadline)).let { null } }
                    if (n < 0) break
                    total += n
                    if (total > maxBytes) return fail(entry, TOO_LARGE).let { null }
                    if (!charge(entry, n.toLong())) return fail(entry, DOWNLOAD_LIMIT).let { null }
                    out.write(if (n == buf.size) buf else buf.copyOf(n))
                    entry.bytes = total
                    if (System.nanoTime() > deadline) return fail(entry, TIMED_OUT).let { null }
                }
                return done(entry).let { null }
            } finally {
                resp.close()
            }
        }
    }

    private fun failureOf(e: IOException, hops: Int, deadline: Long): String = when {
        generateSequence<Throwable>(e) { it.cause }.any { it is DownloadAddressPolicy.BlockedAddress } -> if (hops == 0) BLOCKED_ADDRESS else BLOCKED_REDIRECT
        System.nanoTime() >= deadline || e is java.io.InterruptedIOException -> TIMED_OUT
        else -> networkError(e)
    }

    /**
     * \u7f51\u7edc\u9519\u8bef\u5e26\u4e0a\u771f\u5b9e\u7684\u51fa\u9519\u7c7b\u578b(\u6700\u91cc\u5c42\u7684\u539f\u56e0),\u4f8b\u5982 tls_error (SSLHandshakeException: …)\u3001network_error (UnknownHostException: …);
     * \u8bc1\u4e66\u3001\u63e1\u624b\u4e00\u7c7b(SSLException)\u5355\u72ec\u53eb tls_error\u3002
     */
    private fun networkError(e: Throwable): String {
        val chain = generateSequence(e) { it.cause }.toList()
        val root = chain.last()
        val detail = root.message?.lineSequence()?.firstOrNull()?.take(MAX_ERROR_DETAIL)?.let { ": $it" }.orEmpty()
        val kind = if (chain.any { it is javax.net.ssl.SSLException }) TLS_ERROR else NETWORK_ERROR
        return "$kind (${root.javaClass.simpleName}$detail)"
    }

    /**
     * \u5360\u4e00\u4e2a\u540d\u5b57\u548c\u4e00\u4efd\u989d\u5ea6:\u7ecf\u5173\u53e3\u5728 downloads/ \u91cc\u65b0\u5efa\u7a7a\u6587\u4ef6(\u4e0d\u8ddf\u968f\u94fe\u63a5\u3001\u4e0d\u8986\u76d6\u5df2\u6709\u7684),\u53e5\u67c4\u7559\u7740\u5199\u3002
     * \u989d\u5ea6\u4e0d\u591f\u6216\u76ee\u5f55\u4e0d\u5b89\u5168\u65f6\u8fd4\u56de\u4e00\u6761\u5df2\u5931\u8d25\u7684\u8bb0\u5f55\u3002
     */
    private fun reserve(name: String, mime: String?): Entry = synchronized(entries) {
        if (files >= maxFiles) return failedEntry(name, mime, DOWNLOAD_LIMIT)
        // \u5173\u53e3\u62d2\u7edd(downloads/ \u88ab\u6362\u6210\u94fe\u63a5\u7b49)\u6216\u5efa\u4e0d\u4e86:\u8bb0 unsafe_path
        val opened = try {
            workspaceDir.mkdirs()
            gate.createNumbered(workspaceDir, DIR, name, MAX_SAME_NAME)
        } catch (e: SandboxError) {
            null
        } catch (e: IOException) {
            null
        } ?: return failedEntry(name, mime, UNSAFE_PATH)
        files++
        Entry("$SANDBOX_DIR/${opened.first}", mime).also {
            it.gated = opened.second
            it.counted = true
            entries += it
        }
    }

    /** \u8bb0\u4e0b [n] \u4e2a\u521a\u5199\u7684\u5b57\u8282;\u4efb\u52a1\u603b\u91cf\u8d85\u4e86\u4e3a false\u3002 */
    private fun charge(entry: Entry, n: Long): Boolean = synchronized(entries) {
        if (totalBytes + n > maxTotalBytes) return false
        totalBytes += n
        entry.charged += n
        true
    }

    private fun done(entry: Entry) = synchronized(entry) {
        if (entry.status != RUNNING) return
        entry.status = DONE
        entry.gated?.close()
        entry.gated = null
    }

    private fun failed(name: String, mime: String?, error: String): String = failedEntry(name, mime, error).file

    private fun failedEntry(name: String, mime: String?, error: String): Entry =
        Entry("$SANDBOX_DIR/$name", mime).also { it.status = FAILED; it.error = error; synchronized(entries) { entries += it } }

    /** \u5931\u8d25:\u5220\u6389\u8fd9\u4e2a\u4e0b\u8f7d\u81ea\u5df1\u5efa\u7684\u6587\u4ef6(\u53e5\u67c4\u6838\u5b9e\u8fc7\u7684\u90a3\u4e2a,\u540d\u5b57\u88ab\u6362\u6210\u522b\u7684\u5c31\u4e0d\u52a8),\u9000\u56de\u989d\u5ea6\u3002 */
    private fun fail(entry: Entry, error: String) {
        synchronized(entry) {
            if (entry.status != RUNNING) return
            entry.status = FAILED
            entry.error = error
            entry.gated?.let { g -> runCatching { g.delete() }; g.close() }
            entry.gated = null
        }
        synchronized(entries) {
            if (entry.counted) {
                entry.counted = false
                files--
                totalBytes -= entry.charged
            }
        }
    }

    companion object {
        const val RUNNING = "running"
        const val DONE = "done"
        const val FAILED = "failed"
        const val TOO_LARGE = "too_large"
        const val UNSAFE_PATH = "unsafe_path"
        const val BLOCKED_ADDRESS = "blocked_address"
        const val BLOCKED_REDIRECT = "blocked_redirect"
        const val DOWNLOAD_LIMIT = "download_limit"
        const val TIMED_OUT = "timed_out"
        const val NETWORK_ERROR = "network_error"
        const val TLS_ERROR = "tls_error"
        private const val MAX_ERROR_DETAIL = 120
        private const val MAX_REDIRECTS = 10
        /** \u540d\u5b57\u662f\u7f51\u9875\u7ed9\u7684,\u4ea4\u7ed9\u6a21\u578b\u524d\u9650\u957f\u3002 */
        const val MAX_NAME_CHARS = 80
        private const val TAG = "OrbitDownloads"
        private const val DIR = "downloads"
        private const val SANDBOX_DIR = "/workspace/downloads"
        private const val BUFFER = 64 * 1024
        private const val MAX_SAME_NAME = 999
        private const val MAX_NAME_BYTES = 200
        private const val MAX_EXT_BYTES = 20
        private const val FALLBACK = "download"
        private const val NAMING_POLL_MS = 20L

        private val FILENAME_STAR = Regex("""filename\*\s*=\s*([^']*)'[^']*'([^;]+)""", RegexOption.IGNORE_CASE)
        private val FILENAME_QUOTED = Regex("""filename\s*=\s*"((?:[^"\\]|\\.)*)"""", RegexOption.IGNORE_CASE)
        private val FILENAME_TOKEN = Regex("""filename\s*=\s*([^;\s]+)""", RegexOption.IGNORE_CASE)
        /** \u63a7\u5236\u5b57\u7b26\u3001\u53cc\u5411\u63a7\u5236\u7b26\u4e0e\u96f6\u5bbd\u5b57\u7b26:\u80fd\u628a\u300cexe\u300d\u663e\u793a\u6210\u300cpdf\u300d\u4e4b\u7c7b\u3002 */
        private val UNSAFE_CHARS = Regex("[\\u0000-\\u001f\\u007f-\\u009f\\u061c\\u200b-\\u200f\\u202a-\\u202e\\u2066-\\u2069\\ufeff]")
        private val MIME_EXT = mapOf(
            "application/pdf" to "pdf", "text/csv" to "csv", "text/plain" to "txt", "application/json" to "json",
            "application/zip" to "zip", "image/png" to "png", "image/jpeg" to "jpg", "image/gif" to "gif", "image/webp" to "webp",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" to "xlsx",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document" to "docx",
            "application/vnd.ms-excel" to "xls", "application/msword" to "doc", "text/html" to "html",
        )

        /** \u975e Base64 data: \u5185\u5bb9:+ \u548c\u7a7a\u683c\u539f\u6837\u4fdd\u7559,%HH \u76f4\u63a5\u7ed9\u51fa\u4e00\u4e2a\u5b57\u8282,\u672a\u8f6c\u4e49 Unicode \u6309 UTF-8 \u7f16\u7801\u3002 */
        private fun decodeDataPayload(payload: String): ByteArray {
            fun hex(c: Char) = when (c) {
                in '0'..'9' -> c - '0'
                in 'a'..'f' -> c - 'a' + 10
                in 'A'..'F' -> c - 'A' + 10
                else -> -1
            }
            val out = ByteArrayOutputStream(payload.length)
            var start = 0
            while (start < payload.length) {
                if (payload[start] != '%') {
                    val end = payload.indexOf('%', start).let { if (it < 0) payload.length else it }
                    out.write(payload.substring(start, end).toByteArray(Charsets.UTF_8))
                    start = end
                } else {
                    require(start + 2 < payload.length) { "incomplete percent escape" }
                    val high = hex(payload[start + 1])
                    val low = hex(payload[start + 2])
                    require(high >= 0 && low >= 0) { "invalid percent escape" }
                    out.write((high shl 4) or low)
                    start += 3
                }
            }
            return out.toByteArray()
        }

        /** \u4e0b\u8f7d\u7684\u6587\u4ef6\u540d:\u89c1\u7c7b\u8bf4\u660e\u3002[suggested] \u662f\u9875\u9762\u7ed9\u7684\u540d\u5b57(`<a download>`),\u6392\u5728\u54cd\u5e94\u5934\u4e4b\u540e\u3001\u7f51\u5740\u4e4b\u524d\u3002 */
        fun fileName(contentDisposition: String?, url: String, mime: String?, suggested: String? = null): String {
            val fromHeader = contentDisposition?.let { cd ->
                FILENAME_STAR.find(cd)?.let { m ->
                    val charset = m.groupValues[1].ifBlank { "UTF-8" }
                    runCatching { URLDecoder.decode(m.groupValues[2].trim().replace("+", "%2B"), charset) }.getOrNull()
                } ?: FILENAME_QUOTED.find(cd)?.groupValues?.get(1)?.replace(Regex("""\\(.)"""), "$1")
                    ?: FILENAME_TOKEN.find(cd)?.groupValues?.get(1)
            }
            val fromUrl = runCatching { URI(url).rawPath }.getOrNull()?.substringAfterLast('/')
                ?.let { runCatching { URLDecoder.decode(it.replace("+", "%2B"), "UTF-8") }.getOrNull() }
            var name = clean(fromHeader ?: "").ifEmpty { clean(suggested ?: "") }.ifEmpty { clean(fromUrl ?: "") }.ifEmpty { FALLBACK }
            if (!name.contains('.')) MIME_EXT[mime?.substringBefore(';')?.trim()?.lowercase()]?.let { name = "$name.$it" }
            return fitBytes(name)
        }

        private fun clean(raw: String): String {
            // \u53ea\u7559\u6700\u540e\u4e00\u6bb5:\u6b63\u659c\u6760\u3001\u53cd\u659c\u6760\u90fd\u7b97\u5206\u9694\u7b26
            val last = raw.substringAfterLast('/').substringAfterLast('\\')
            return last.replace(UNSAFE_CHARS, "").trim().trimStart('.').trim().takeUnless { it == "." || it == ".." }.orEmpty()
        }

        private fun fitBytes(name: String): String {
            fun chars(t: String) = t.codePointCount(0, t.length)
            if (name.toByteArray().size <= MAX_NAME_BYTES && chars(name) <= MAX_NAME_CHARS) return name
            val ext = name.substringAfterLast('.', "").takeIf { it.isNotEmpty() && it.toByteArray().size <= MAX_EXT_BYTES }?.let { ".$it" }.orEmpty()
            var base = name.removeSuffix(ext)
            // \u6309\u7801\u70b9\u622a,\u4e0d\u5288\u5f00\u4ee3\u7406\u5bf9
            while (((base + ext).toByteArray().size > MAX_NAME_BYTES || chars(base + ext) > MAX_NAME_CHARS) && base.isNotEmpty()) {
                base = base.substring(0, base.offsetByCodePoints(base.length, -1))
            }
            return (base + ext).ifEmpty { FALLBACK }
        }
    }
}
