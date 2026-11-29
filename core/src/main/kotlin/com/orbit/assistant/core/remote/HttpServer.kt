package com.orbit.assistant.core.remote

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.util.concurrent.Semaphore
import java.util.concurrent.atomic.AtomicBoolean

/** \u4e00\u6b21 HTTP \u8bf7\u6c42\u3002\u5934\u540d\u4e00\u5f8b\u5c0f\u5199;[remote] \u662f\u5bf9\u65b9\u7684\u5730\u5740(\u9650\u6d41\u3001\u8fd1\u671f\u8fde\u63a5\u6309\u5b83\u7b97)\u3002 */
class HttpRequest(
    val method: String,
    val path: String,
    val headers: Map<String, String>,
    val body: ByteArray,
    val remote: InetAddress,
    val query: String = "",
    /** \u5931\u8d25\u51b7\u5374\u6309\u5b83\u8bb0\u3002\u672c\u5730\u76d1\u542c\u5c31\u662f\u5bf9\u65b9\u5730\u5740;\u7ecf\u7f51\u5173\u8f6c\u53d1\u7684\u662f\u7f51\u5173\u770b\u5230\u7684\u8c03\u7528\u65b9\u5730\u5740,\u4e0e\u672c\u5730\u5730\u5740\u5206\u5f00\u8bb0\u3002 */
    val source: String = remote.hostAddress ?: "?",
    /** \u5df2\u8ba4\u8bc1\u8fde\u63a5\u7684\u4efb\u52a1\u5f52\u5c5e;\u672a\u7ecf\u8fc7 RemoteAccess \u7684\u9002\u914d\u5668\u8c03\u7528\u53ea\u4f7f\u7528\u517c\u5bb9\u4f5c\u7528\u57df\u3002 */
    val accessOwner: String? = null,
) {
    fun header(name: String): String? = headers[name.lowercase()]
    fun ownedBy(owner: String) = HttpRequest(method, path, headers, body, remote, query, source, owner)
}

class HttpResponse(val status: Int, val body: ByteArray = ByteArray(0), val headers: Map<String, String> = emptyMap()) {
    companion object {
        fun json(status: Int, text: String, extra: Map<String, String> = emptyMap()) =
            HttpResponse(status, text.toByteArray(Charsets.UTF_8), mapOf("Content-Type" to "application/json") + extra)

        fun empty(status: Int, extra: Map<String, String> = emptyMap()) = HttpResponse(status, ByteArray(0), extra)
    }
}

/** \u8bf7\u6c42\u672c\u8eab\u4e0d\u5408 HTTP \u89c4\u77e9(\u592a\u5927\u3001\u683c\u5f0f\u4e0d\u5bf9):\u76f4\u63a5\u56de [status] \u5e76\u65ad\u5f00\u3002 */
class HttpProtocolException(val status: Int, message: String) : IOException(message)

/**
 * \u53ea\u4e3a\u7535\u8111\u8fde\u63a5\u7528\u7684\u6781\u7b80 HTTP/1.1 \u670d\u52a1:\u4e00\u4e2a\u7aef\u53e3\u3001\u6bcf\u4e2a\u8fde\u63a5\u4e00\u4e2a\u7ebf\u7a0b\u3001\u8fde\u63a5\u6570\u6709\u4e0a\u9650,\u8bf7\u6c42\u5934\u548c\u6b63\u6587\u90fd\u6709\u5927\u5c0f\u4e0a\u9650\u3002
 * \u53ea\u8ba4 Content-Length \u548c chunked \u4e24\u79cd\u6b63\u6587;\u4e0d\u505a TLS(\u53ea\u5728\u5c40\u57df\u7f51\u548c\u79c1\u6709\u7f51\u7edc\u91cc\u7528,\u9760\u8bbf\u95ee\u4ee4\u724c\u628a\u5173)\u3002
 * [accept] \u6309\u4e24\u7aef\u5730\u5740\u51b3\u5b9a\u6536\u4e0d\u6536\u8fd9\u4e2a\u8fde\u63a5(\u4e0d\u6536\u5c31\u5f53\u573a\u5173\u6389,\u4e0d\u56de\u4efb\u4f55\u5b57\u8282)\u3002
 */
class MiniHttpServer(
    private val bind: InetSocketAddress,
    private val handler: (HttpRequest) -> HttpResponse,
    private val accept: (local: InetAddress, remote: InetAddress) -> Boolean = { _, _ -> true },
    private val maxConnections: Int = 16,
    private val readTimeoutMs: Int = 30_000,
    private val onError: (Throwable) -> Unit = {},
) {
    private val running = AtomicBoolean(false)
    private val slots = Semaphore(maxConnections)
    private val open = java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<Socket, Boolean>())
    @Volatile private var server: ServerSocket? = null

    /** \u5b9e\u9645\u76d1\u542c\u7684\u7aef\u53e3(\u7ed9 0 \u65f6\u7531\u7cfb\u7edf\u6311)\u3002 */
    val port: Int get() = server?.localPort ?: -1

    /** \u7ed1\u5b9a\u7aef\u53e3\u5e76\u5f00\u59cb\u6536\u8fde\u63a5;\u7ed1\u5b9a\u5931\u8d25\u629b\u51fa\u5f02\u5e38(\u7aef\u53e3\u88ab\u5360\u7b49)\u3002 */
    @Synchronized fun start() {
        check(!running.get()) { "already running" }
        val s = ServerSocket()
        s.reuseAddress = true
        try { s.bind(bind, 32) } catch (e: IOException) { s.close(); throw e }
        server = s
        running.set(true)
        Thread({ acceptLoop(s) }, "remote-accept").apply { isDaemon = true }.start()
    }

    @Synchronized fun stop() {
        running.set(false)
        runCatching { server?.close() }
        server = null
        open.forEach { runCatching { it.close() } }
        open.clear()
    }

    private fun acceptLoop(s: ServerSocket) {
        while (running.get()) {
            val socket = try { s.accept() } catch (e: IOException) { if (running.get()) onError(e); break }
            if (!accept(socket.localAddress, socket.inetAddress)) { runCatching { socket.close() }; continue }
            if (!slots.tryAcquire()) {
                runCatching { socket.soTimeout = 2_000; write(socket.getOutputStream(), HttpResponse.empty(503), close = true); socket.close() }
                continue
            }
            open += socket
            Thread({
                try { serve(socket) } finally {
                    open -= socket
                    runCatching { socket.close() }
                    slots.release()
                }
            }, "remote-conn").apply { isDaemon = true }.start()
        }
    }

    private fun serve(socket: Socket) {
        try {
            socket.soTimeout = readTimeoutMs
            socket.tcpNoDelay = true
            val input = BufferedInputStream(socket.getInputStream())
            val output = socket.getOutputStream()
            while (running.get()) {
                val request = try { readRequest(input, socket.inetAddress, output) ?: return } catch (e: HttpProtocolException) {
                    write(output, HttpResponse.empty(e.status), close = true)
                    return
                }
                val response = try { handler(request) } catch (e: Exception) { onError(e); HttpResponse.empty(500) }
                val close = request.header("connection")?.split(',')
                    ?.any { it.trim().equals("close", ignoreCase = true) } == true
                write(output, response, close, headOnly = request.method == "HEAD")
                if (close) return
            }
        } catch (_: SocketException) {
        } catch (_: java.net.SocketTimeoutException) {
        } catch (e: IOException) {
            onError(e)
        }
    }

    companion object {
        const val MAX_HEAD = 16 * 1024
        const val MAX_BODY = 256 * 1024

        /**
         * \u8bfb\u4e00\u4e2a\u8bf7\u6c42;\u5bf9\u65b9\u5728\u8bf7\u6c42\u5f00\u59cb\u524d\u5173\u4e86\u8fde\u63a5\u65f6\u8fd4\u56de null\u3002\u5bf9\u65b9\u5148\u95ee\u80fd\u4e0d\u80fd\u53d1\u6b63\u6587(`Expect: 100-continue`,
         * \u547d\u4ee4\u884c\u5de5\u5177\u53d1\u7a0d\u5927\u7684\u6b63\u6587\u65f6\u4f1a\u8fd9\u6837)\u800c\u7ed9\u4e86 [output] \u65f6,\u5148\u7b54\u4e00\u53e5\u300c\u7ee7\u7eed\u300d,\u514d\u5f97\u5b83\u5e72\u7b49\u3002
         */
        fun readRequest(input: InputStream, remote: InetAddress, output: OutputStream? = null): HttpRequest? {
            val head = readHead(input) ?: return null
            val lines = head.split("\r\n")
            val parts = lines.first().split(' ')
            if (parts.size != 3 || !parts[2].startsWith("HTTP/1.")) throw HttpProtocolException(400, "bad request line")
            val headers = HashMap<String, String>()
            for (line in lines.drop(1)) {
                if (line.isEmpty()) continue
                val colon = line.indexOf(':')
                if (colon <= 0) throw HttpProtocolException(400, "bad header")
                val name = line.substring(0, colon).trim().lowercase()
                val value = line.substring(colon + 1).trim()
                // \u540c\u540d\u5934\u5408\u5e76;Content-Length \u91cd\u590d\u4e14\u4e0d\u540c\u65f6\u6309\u574f\u8bf7\u6c42
                headers[name] = headers[name]?.let { old ->
                    if (name == "content-length" && old != value) throw HttpProtocolException(400, "conflicting length")
                    if (name == "content-length") old else "$old, $value"
                } ?: value
            }
            if (output != null && headers["expect"].equals("100-continue", ignoreCase = true)) {
                output.write("HTTP/1.1 100 Continue\r\n\r\n".toByteArray(Charsets.ISO_8859_1))
                output.flush()
            }
            val body = when {
                headers["transfer-encoding"]?.lowercase()?.contains("chunked") == true -> readChunked(input)
                headers["content-length"] != null -> {
                    val n = headers["content-length"]!!.toLongOrNull() ?: throw HttpProtocolException(400, "bad length")
                    if (n < 0) throw HttpProtocolException(400, "bad length")
                    if (n > MAX_BODY) throw HttpProtocolException(413, "body too large")
                    readExactly(input, n.toInt())
                }
                else -> ByteArray(0)
            }
            val target = parts[1]
            return HttpRequest(parts[0], target.substringBefore('?'), headers, body, remote, target.substringAfter('?', ""))
        }

        private fun readHead(input: InputStream): String? {
            val buf = ByteArrayOutputStream()
            var matched = 0
            val end = byteArrayOf('\r'.code.toByte(), '\n'.code.toByte(), '\r'.code.toByte(), '\n'.code.toByte())
            while (matched < 4) {
                val b = input.read()
                if (b < 0) {
                    if (buf.size() == 0) return null
                    throw HttpProtocolException(400, "truncated head")
                }
                // \u4e24\u4e2a\u8bf7\u6c42\u4e4b\u95f4\u591a\u51fa\u6765\u7684\u7a7a\u884c\u5ffd\u7565
                if (buf.size() == 0 && (b == '\r'.code || b == '\n'.code)) continue
                buf.write(b)
                if (buf.size() > MAX_HEAD) throw HttpProtocolException(431, "head too large")
                matched = if (b.toByte() == end[matched]) matched + 1 else if (b.toByte() == end[0]) 1 else 0
            }
            return String(buf.toByteArray(), 0, buf.size() - 4, Charsets.ISO_8859_1)
        }

        private fun readExactly(input: InputStream, n: Int): ByteArray {
            val out = ByteArray(n)
            var off = 0
            while (off < n) {
                val r = input.read(out, off, n - off)
                if (r < 0) throw HttpProtocolException(400, "truncated body")
                off += r
            }
            return out
        }

        private fun readLine(input: InputStream): String {
            val sb = StringBuilder()
            while (true) {
                val b = input.read()
                if (b < 0) throw HttpProtocolException(400, "truncated chunk")
                if (b == '\n'.code) return sb.toString().trimEnd('\r')
                sb.append(b.toChar())
                if (sb.length > 1024) throw HttpProtocolException(400, "chunk line too long")
            }
        }

        private fun readChunked(input: InputStream): ByteArray {
            val out = ByteArrayOutputStream()
            while (true) {
                val size = readLine(input).substringBefore(';').trim().toIntOrNull(16) ?: throw HttpProtocolException(400, "bad chunk")
                // \u6309\u5269\u4f59\u989d\u5ea6\u68c0\u67e5,\u907f\u514d\u76f8\u52a0\u6ea2\u51fa\u540e\u653e\u884c\u8d85\u5927\u5206\u5757\u5e76\u5c1d\u8bd5\u5206\u914d\u5185\u5b58\u3002
                if (size < 0 || size > MAX_BODY - out.size()) throw HttpProtocolException(413, "body too large")
                if (size == 0) {
                    while (readLine(input).isNotEmpty()) Unit
                    return out.toByteArray()
                }
                out.write(readExactly(input, size))
                readLine(input)
            }
        }

        private val REASONS = mapOf(
            200 to "OK", 201 to "Created", 202 to "Accepted", 400 to "Bad Request", 401 to "Unauthorized", 403 to "Forbidden",
            404 to "Not Found", 405 to "Method Not Allowed", 406 to "Not Acceptable", 409 to "Conflict", 413 to "Payload Too Large",
            415 to "Unsupported Media Type", 429 to "Too Many Requests", 431 to "Request Header Fields Too Large",
            500 to "Internal Server Error", 503 to "Service Unavailable",
        )

        /** HEAD \u4fdd\u7559\u6b63\u6587\u5bf9\u5e94\u7684\u54cd\u5e94\u5934\u548c\u957f\u5ea6\uff0c\u4f46\u4e0d\u53d1\u9001\u6b63\u6587\u3002 */
        fun write(output: OutputStream, r: HttpResponse, close: Boolean, headOnly: Boolean = false) {
            val head = StringBuilder("HTTP/1.1 ${r.status} ${REASONS[r.status] ?: "Status"}\r\n")
            r.headers.forEach { (k, v) -> head.append(k).append(": ").append(v).append("\r\n") }
            head.append("Content-Length: ").append(r.body.size).append("\r\n")
            head.append("Cache-Control: no-store\r\n")
            if (close) head.append("Connection: close\r\n")
            head.append("\r\n")
            output.write(head.toString().toByteArray(Charsets.ISO_8859_1))
            if (!headOnly) output.write(r.body)
            output.flush()
        }
    }
}
