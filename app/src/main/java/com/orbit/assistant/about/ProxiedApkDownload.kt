package com.orbit.assistant.about

import android.net.Network
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import okhttp3.Call
import okhttp3.ConnectionPool
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import javax.net.SocketFactory
import kotlin.coroutines.coroutineContext

/**
 * \u5e94\u7528\u5185\u66f4\u65b0\u4e0b\u8f7d,\u7528\u4e8e\u7ed1\u5b9a Wi-Fi \u7684\u81ea\u52a8\u4e0b\u8f7d\u4ee5\u53ca\u4f7f\u7528\u5e94\u7528\u4ee3\u7406\u7684\u624b\u52a8\u4e0b\u8f7d\u3002
 * \u5148\u5199\u5230 `<\u76ee\u6807>.part`,\u4e0b\u5b8c\u6574\u4e86\u518d\u6539\u540d\u6210\u76ee\u6807\u6587\u4ef6,\u6240\u4ee5\u300c\u76ee\u6807\u6587\u4ef6\u5728\u300d\u5c31\u662f\u4e0b\u597d\u4e86\u3002
 * \u8fdb\u7a0b\u91cc\u53ea\u6709\u4e00\u4efd(\u540c\u4e00\u65f6\u95f4\u53ea\u4e0b\u4e00\u4e2a);\u8fdb\u7a0b\u88ab\u6740\u540e\u6ca1\u4e0b\u5b8c\u7684\u7b97\u5931\u8d25,\u7528\u6237\u91cd\u8bd5\u5373\u53ef\u3002
 */
class ProxiedApkDownload(
    private val http: OkHttpClient,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    @Volatile private var job: Job? = null
    @Volatile private var call: Call? = null
    @Volatile private var target: File? = null
    @Volatile private var bytes = 0L
    @Volatile private var total = -1L

    /**
     * \u6309 [sources] \u7684\u987a\u5e8f\u4e0b\u8f7d,\u524d\u4e00\u4e2a\u5931\u8d25\u5c31\u6362\u4e0b\u4e00\u4e2a;\u6bcf\u4e2a\u6765\u6e90\u4e0b\u5b8c\u90fd\u5148\u8fc7 [verify](\u5927\u5c0f\u3001\u6458\u8981),
     * \u4e0d\u901a\u8fc7\u4e5f\u5f53\u8fd9\u4e2a\u6765\u6e90\u5931\u8d25\u3002\u5168\u90e8\u5931\u8d25\u65f6\u8fdb\u7a0b\u91cc\u4e0d\u7559\u76ee\u6807\u6587\u4ef6,\u72b6\u6001\u56de\u5230 Failed,\u7528\u6237\u53ef\u91cd\u8bd5\u3002
     */
    @Synchronized
    fun start(
        sources: List<String>,
        file: File,
        wifi: Network? = null,
        verify: (File) -> Unit = {},
    ) {
        require(sources.isNotEmpty()) { "no download source" }
        cancel()
        target = file
        bytes = 0
        total = -1
        // \u4f7f\u7528 Wi-Fi \u81ea\u5df1\u7684 DNS \u548c socket\uff0c\u65ad\u5f00\u540e\u8fde\u63a5\u5931\u8d25\uff0c\u4e0d\u4f1a\u5207\u5230\u79fb\u52a8\u6570\u636e\u7ee7\u7eed\u4e0b\u8f7d\u3002
        val client = wifi?.let { network ->
            wifiBoundClient(http, network.socketFactory, object : Dns {
                override fun lookup(hostname: String): List<InetAddress> = network.getAllByName(hostname).toList()
            })
        } ?: http
        val download = scope.launch(start = CoroutineStart.LAZY) {
            val current = coroutineContext[Job]!!
            for (url in sources) {
                coroutineContext.ensureActive()
                synchronized(this@ProxiedApkDownload) {
                    if (job === current) { bytes = 0; total = -1 }
                }
                try {
                    fetch(client, url, file, onCall = { next ->
                        synchronized(this@ProxiedApkDownload) {
                            if (job === current && current.isActive) call = next else next.cancel()
                        }
                    }) { done, size ->
                        synchronized(this@ProxiedApkDownload) {
                            if (job === current) { bytes = done; total = size }
                        }
                    }
                    coroutineContext.ensureActive()
                    verify(file)
                    coroutineContext.ensureActive()
                    return@launch
                } catch (e: CancellationException) {
                    file.delete()
                    throw e
                } catch (_: Exception) {
                    // \u53d6\u6d88\u5bfc\u81f4\u7684\u8fde\u63a5\u5f02\u5e38\u4e0d\u80fd\u89e6\u53d1\u4e0b\u4e00\u4e2a\u6765\u6e90\u3002
                    file.delete()
                    coroutineContext.ensureActive()
                }
            }
        }
        job = download
        download.start()
    }

    /** [file] \u8fd9\u4e00\u4efd\u7684\u72b6\u6001:\u6b63\u5728\u4e0b\u3001\u4e0b\u597d\u4e86,\u6216\u5931\u8d25(\u6ca1\u5728\u4e0b\u3001\u4e5f\u6ca1\u6709\u5b8c\u6574\u7684\u6587\u4ef6)\u3002 */
    @Synchronized
    fun state(file: File): ApkDownloadState = when {
        job?.isActive == true && target == file -> ApkDownloadState(DownloadPhase.Downloading, bytes, total)
        file.isFile -> ApkDownloadState(DownloadPhase.Ready, file.length(), file.length())
        else -> ApkDownloadState(DownloadPhase.Failed)
    }

    @Synchronized
    fun cancel() {
        job?.cancel()
        // \u8fde\u5e26\u6390\u65ad\u8fde\u63a5,\u4e0d\u7b49\u8bfb\u5b8c\u8fd9\u4e00\u5757
        call?.cancel()
        job = null
        call = null
        target?.let { File(it.path + PART).delete() }
    }

    companion object {
        private const val PART = ".part"

        /** \u6bcf\u6b21\u8def\u7531\uff08\u5305\u62ec\u91cd\u5b9a\u5411\uff09\u90fd\u6309\u76ee\u6807\u9009\u4ee3\u7406\uff0c\u7981\u6b62\u7ed5\u8fc7 Wi-Fi socket factory \u7684 SOCKS\u3002 */
        internal fun wifiBoundClient(http: OkHttpClient, sockets: SocketFactory, dns: Dns): OkHttpClient {
            val delegate = http.proxySelector
            val selector = object : ProxySelector() {
                override fun select(uri: URI): List<Proxy> {
                    val proxies = http.proxy?.let { listOf(it) } ?: delegate.select(uri)
                    if (proxies.any { it.type() == Proxy.Type.SOCKS }) {
                        // IOException is retried by OkHttp during route selection, so fail without retrying.
                        throw IllegalStateException("SOCKS proxy cannot be bound to Wi-Fi")
                    }
                    return proxies
                }

                override fun connectFailed(uri: URI, address: SocketAddress, error: IOException) {
                    delegate.connectFailed(uri, address, error)
                }
            }
            return http.newBuilder().proxy(null).proxySelector(selector).socketFactory(sockets).dns(dns)
                .connectionPool(ConnectionPool()).build()
        }

        /** \u628a [url] \u4e0b\u5230 [file]:\u8fb9\u4e0b\u8fb9\u62a5\u8fdb\u5ea6(\u5df2\u4e0b\u3001\u603b\u5171,\u4e0d\u77e5\u9053\u603b\u5171\u4e3a -1);\u4e0d\u662f 2xx\u3001\u6216\u6ca1\u4e0b\u5b8c\u6574\u5c31\u629b\u9519,\u4e0d\u7559\u76ee\u6807\u6587\u4ef6\u3002 */
        suspend fun fetch(http: OkHttpClient, url: String, file: File, onCall: (Call) -> Unit = {}, progress: (Long, Long) -> Unit) {
            val part = File(file.path + PART)
            try {
                val call = http.newCall(Request.Builder().url(url).build())
                onCall(call)
                coroutineContext.ensureActive()
                call.execute().use { resp ->
                    if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
                    val body = resp.body ?: throw IOException("empty body")
                    val size = body.contentLength()
                    var done = 0L
                    progress(0, size)
                    body.byteStream().use { input ->
                        part.outputStream().use { out ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                coroutineContext.ensureActive()
                                val n = input.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n)
                                done += n
                                progress(done, size)
                            }
                        }
                    }
                    if (size >= 0 && done != size) throw IOException("incomplete download")
                }
                coroutineContext.ensureActive()
                if (!part.renameTo(file)) throw IOException("cannot move download")
            } finally {
                part.delete()
            }
        }
    }
}
