package com.orbit.assistant.cap.sandbox

import android.net.LocalServerSocket
import android.net.LocalSocket
import android.net.LocalSocketAddress
import android.os.Process
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.put
import java.io.Closeable
import java.io.IOException
import java.security.SecureRandom
import java.util.Base64
import java.util.Collections
import kotlin.concurrent.thread

private const val NAME_CHARS = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
private const val MAX_CONNECTIONS = 4
/** \u8fde\u4e0a\u6765\u4e0d\u8bf4\u8bdd\u3001\u6216\u8bf4\u4e00\u534a\u5c31\u505c\u7684\u5ba2\u6237\u7aef,30 \u79d2\u540e\u65ad\u5f00\u3002 */
private const val CLIENT_TIMEOUT_MS = 30_000
private const val WAKE_DEADLINE_MS = 1_000L
private const val WAKE_RETRY_MS = 50L
private const val TAG = "SandboxBridge"

/**
 * \u6c99\u7bb1\u547d\u4ee4\u56de\u8c03 Orbit \u7684\u6865:\u6bcf\u6b21\u8fd0\u884c\u5f00\u4e00\u4e2a\u62bd\u8c61\u547d\u540d\u7a7a\u95f4\u7684 Unix \u5957\u63a5\u5b57(\u540d\u5b57\u968f\u673a)\u548c\u4e00\u6b21\u6027\u4ee4\u724c,\u7ecf\u73af\u5883\u53d8\u91cf\u4ea4\u7ed9\u547d\u4ee4,
 * \u547d\u4ee4\u7ed3\u675f(\u542b\u8d85\u65f6\u3001\u88ab\u6740\u3001\u53d6\u6d88)\u5373\u5173\u95ed\u3002\u65ad\u7f51\u8fc7\u6ee4\u53ea\u62e6 AF_INET/AF_INET6,\u6240\u4ee5\u65ad\u7f51\u65f6\u6865\u7167\u6837\u80fd\u7528\u3002
 * \u53ea\u63a5\u53d7\u4e0e Orbit \u540c\u4e00\u8eab\u4efd(uid)\u7684\u8fde\u63a5;\u534f\u8bae\u89c1 [BridgeProtocol]\u3002
 */
class SandboxBridge(
    private val onProgress: (String) -> Unit,
    private val onShare: suspend (sandboxPath: String, name: String?) -> String,
    private val info: () -> JsonObject = { JsonObject(emptyMap()) },
    private val onPhone: (suspend (String, JsonObject) -> JsonObject)? = null,
) {
    fun open(): Session {
        val rnd = SecureRandom()
        val name = "orbit-bridge-" + String(CharArray(16) { NAME_CHARS[rnd.nextInt(NAME_CHARS.length)] })
        val token = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also(rnd::nextBytes))
        return Session(name, token, LocalServerSocket(name), onProgress, onShare, info, onPhone)
    }

    class Session internal constructor(
        val name: String, val token: String,
        private val server: LocalServerSocket,
        private val onProgress: (String) -> Unit,
        private val onShare: suspend (String, String?) -> String,
        private val info: () -> JsonObject,
        private val onPhone: (suspend (String, JsonObject) -> JsonObject)?,
    ) : Closeable {
        @Volatile private var closed = false
        private val clients = Collections.synchronizedSet(mutableSetOf<LocalSocket>())
        private val gate = ProgressGate()
        /** \u8fdb\u884c\u4e2d\u7684\u5bfc\u51fa\u90fd\u5728\u8fd9\u91cc;\u4f1a\u8bdd\u5173\u95ed\u65f6\u4e00\u8d77\u53d6\u6d88,\u4e0d\u518d\u5f80\u4e0b\u5199\u3002 */
        private val work = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        /** \u5de5\u5177\u4e0a\u4e0b\u6587\u5c5e\u4e8e\u540c\u4e00\u4e2a\u4efb\u52a1,\u6765\u81ea\u591a\u4e2a CLI \u8fde\u63a5\u7684\u624b\u673a\u8bf7\u6c42\u987a\u5e8f\u6267\u884c\u3002 */
        private val phoneLock = Mutex()
        private val acceptor = thread(isDaemon = true, name = "orbit-bridge-accept") { acceptLoop() }

        private fun acceptLoop() {
            while (!closed) {
                val s = try { server.accept() } catch (e: IOException) { break }
                if (closed) { runCatching { s.close() }; break }
                // \u540c\u4e00\u8eab\u4efd\u624d\u63a5;\u8fde\u63a5\u592a\u591a\u5c31\u62d2(\u4e00\u6761\u547d\u4ee4\u7528\u4e0d\u7740\u5f88\u591a)
                val uid = runCatching { s.peerCredentials.uid }.getOrNull()
                if (uid != Process.myUid() || clients.size >= MAX_CONNECTIONS) { runCatching { s.close() }; continue }
                runCatching { s.soTimeout = CLIENT_TIMEOUT_MS }
                clients += s
                thread(isDaemon = true, name = "orbit-bridge-conn") { serve(s) }
            }
        }

        private fun serve(s: LocalSocket) {
            try {
                val input = s.inputStream.buffered()
                val output = s.outputStream
                while (!closed) {
                    val reply = when (val line = BridgeProtocol.readLine(input)) {
                        BridgeProtocol.Line.End -> break
                        BridgeProtocol.Line.TooLarge -> BridgeReply("""{"ok":false,"error":"too_large"}""", close = true)
                        is BridgeProtocol.Line.Text -> runBlocking {
                            BridgeProtocol.handle(line.text, token, ::progress, ::share, info, ::phone) { Log.w(TAG, "bridge request failed", it) }
                        }
                    }
                    output.write((reply.json + "\n").toByteArray(Charsets.UTF_8))
                    output.flush()
                    if (reply.close) break
                }
            } catch (_: IOException) {
                // \u5bf9\u7aef\u65ad\u5f00\u6216\u4f1a\u8bdd\u5173\u95ed
            } catch (_: CancellationException) {
                // \u4f1a\u8bdd\u5173\u95ed\u65f6\u53d6\u6d88\u4e86\u8fdb\u884c\u4e2d\u7684\u5bfc\u51fa
            } finally {
                clients -= s
                runCatching { s.close() }
            }
        }

        private suspend fun share(path: String, name: String?): String {
            if (closed) throw CancellationException("bridge session closed")
            return work.async { onShare(path, name) }.await()
        }

        private suspend fun phone(tool: String, args: JsonObject): JsonObject {
            if (closed) throw CancellationException("bridge session closed")
            val handler = onPhone ?: return kotlinx.serialization.json.buildJsonObject {
                put("ok", false); put("error", "phone_unavailable")
            }
            return work.async { phoneLock.withLock { handler(tool, args) } }.await()
        }

        private fun progress(text: String): Boolean {
            if (closed || !gate.offer()) return false
            onProgress(text)
            return true
        }

        override fun close() {
            if (closed) return
            closed = true
            work.cancel()
            // accept() \u4e0d\u4e00\u5b9a\u56e0 close \u8fd4\u56de:\u81ea\u5df1\u8fde\u4e0a\u53bb\u628a\u5b83\u53eb\u9192(\u8fde\u4e0d\u4e0a\u5c31\u91cd\u8bd5),\u5230\u671f\u9650\u4e3a\u6b62;\u518d\u5173
            val deadline = System.currentTimeMillis() + WAKE_DEADLINE_MS
            while (acceptor.isAlive && System.currentTimeMillis() < deadline) {
                runCatching { LocalSocket().use { it.connect(LocalSocketAddress(name)) } }
                acceptor.join(WAKE_RETRY_MS)
            }
            runCatching { server.close() }
            synchronized(clients) { clients.toList() }.forEach { c ->
                runCatching { c.shutdownInput() }
                runCatching { c.close() }
            }
        }
    }
}
