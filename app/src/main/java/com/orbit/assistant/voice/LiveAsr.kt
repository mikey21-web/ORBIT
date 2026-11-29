package com.orbit.assistant.voice

import com.orbit.assistant.core.model.ModelError
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString

/**
 * \u6587\u5b57\u63a7\u5236\u5e27 + \u4e8c\u8fdb\u5236 PCM \u97f3\u9891\u7684\u6d41\u5f0f\u8bc6\u522b(\u81ea\u5efa Fun-ASR\u3001\u767e\u70bc\u5b9e\u65f6\u8bc6\u522b)\u3002
 * \u5404\u5bb6\u53ea\u5728 [LiveAsrProtocol] \u91cc\u4e0d\u540c:\u5f00\u573a\u53d1\u4ec0\u4e48\u3001\u6536\u5c3e\u53d1\u4ec0\u4e48\u3001\u600e\u4e48\u8bfb\u670d\u52a1\u7aef\u7684\u6d88\u606f;\u8fde\u63a5\u3001\u4e0a\u4f20\u3001\u7b49\u7ec8\u7ed3\u679c\u90fd\u5728\u8fd9\u91cc\u3002
 */
internal interface LiveAsrProtocol {
    /** \u8fde\u4e0a\u540e\u5148\u53d1\u7684\u6587\u5b57\u6d88\u606f;\u53d1\u5b8c\u7b49 [LiveAsrUpdate.Started] \u624d\u5f00\u59cb\u9001\u97f3\u9891\u3002 */
    fun opening(): List<String>

    /** \u5f55\u97f3\u7ed3\u675f\u3001\u6700\u540e\u4e00\u5305\u97f3\u9891\u9001\u5b8c\u540e\u53d1\u7684\u6587\u5b57\u6d88\u606f;\u4e4b\u540e\u7b49 [LiveAsrUpdate.Ended]\u3002 */
    fun closing(): List<String>

    /** \u4e24\u5305\u97f3\u9891\u4e4b\u95f4\u81f3\u5c11\u9694\u591a\u5c11\u6beb\u79d2;0 \u8868\u793a\u6765\u591a\u5c11\u9001\u591a\u5c11(\u8fde\u4e0a\u524d\u6512\u4e0b\u7684\u97f3\u9891\u5c3d\u5feb\u8ffd\u4e0a)\u3002 */
    val packetGapMs: Long get() = 0

    /** \u8bfb\u4e00\u6761\u670d\u52a1\u7aef\u6d88\u606f(\u4e8c\u8fdb\u5236\u6d88\u606f\u6309 UTF-8 \u6587\u5b57\u8bfb)\u3002\u670d\u52a1\u7aef\u62a5\u9519\u65f6\u629b [LiveAsrError]\u3002 */
    fun read(message: String): LiveAsrUpdate
}

internal sealed interface LiveAsrUpdate {
    /** \u670d\u52a1\u7aef\u51c6\u5907\u597d\u6536\u97f3\u9891\u4e86\u3002 */
    data object Started : LiveAsrUpdate

    /** \u5230\u6b64\u523b\u7684\u5168\u6587:[stable] \u662f\u5df2\u7ecf\u5b9a\u4e0b\u7684\u53e5\u5b50,[tail] \u662f\u8fd8\u5728\u53d8\u7684\u90a3\u53e5\u3002\u6bcf\u6b21\u90fd\u662f\u6574\u4efd\u66ff\u6362,\u4e0d\u662f\u589e\u91cf\u3002 */
    data class Text(val stable: String, val tail: String) : LiveAsrUpdate

    /** \u8fd9\u6b21\u8bc6\u522b\u7ed3\u675f;[text] \u4e3a null \u65f6\u7528\u6700\u540e\u4e00\u6b21 [Text] \u7684\u5168\u6587\u3002 */
    data class Ended(val text: String? = null) : LiveAsrUpdate

    /** \u5fc3\u8df3\u3001\u786e\u8ba4\u4e4b\u7c7b,\u4e0d\u6539\u6587\u5b57\u3002 */
    data object None : LiveAsrUpdate
}

/** \u670d\u52a1\u7aef\u62a5\u7684\u9519:\u53ea\u5e26\u9519\u8bef\u7801,\u4e0d\u5e26\u670d\u52a1\u7aef\u539f\u8bdd(\u53ef\u80fd\u56de\u663e\u51ed\u636e\u6216\u8bf4\u7684\u8bdd)\u3002[auth] \u662f\u9274\u6743\u3001\u989d\u5ea6\u4e00\u7c7b,\u754c\u9762\u6307\u53bb\u8bbe\u7f6e\u3002 */
internal class LiveAsrError(val code: String, val auth: Boolean = false) : IOException("ASR error $code")

internal interface LiveAsrSocket {
    /** \u670d\u52a1\u7aef\u7684\u6d88\u606f;\u8fde\u63a5\u65ad\u4e86\u5c31\u5173\u4e0a(\u5f02\u5e38\u65ad\u5f00\u65f6\u5e26\u7740\u539f\u56e0)\u3002 */
    val incoming: ReceiveChannel<String>
    fun sendText(text: String)
    fun sendAudio(pcm: ByteArray)
    fun close()
}

/** \u72ec\u7acb\u7684 OkHttp WebSocket:\u4e0d\u8ddf\u968f\u91cd\u5b9a\u5411(\u51ed\u636e\u53ea\u53d1\u5f80\u586b\u7684\u90a3\u4e2a\u5730\u5740),\u8bfb\u4e0d\u8bbe\u8d85\u65f6(\u8bf4\u8bdd\u65f6\u53ef\u80fd\u5f88\u4e45\u6ca1\u6709\u7ed3\u679c)\u3002 */
internal class LiveAsrTransport(private val client: OkHttpClient = http) {
    suspend fun connect(url: String, headers: Map<String, String> = emptyMap()): LiveAsrSocket {
        val ready = CompletableDeferred<Unit>()
        val messages = Channel<String>(64)
        val request = Request.Builder().url(url).apply { headers.forEach { (k, v) -> header(k, v) } }.build()
        val socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) { ready.complete(Unit) }
            override fun onMessage(webSocket: WebSocket, text: String) { offer(webSocket, text) }
            override fun onMessage(webSocket: WebSocket, bytes: ByteString) { offer(webSocket, bytes.utf8()) }
            private fun offer(webSocket: WebSocket, text: String) {
                if (text.length > MAX_MESSAGE || messages.trySend(text).isFailure) {
                    messages.close(IOException("ASR response buffer exceeded")); webSocket.cancel()
                }
            }
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                messages.close(); webSocket.close(code, null)
            }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) { messages.close() }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val error = when (response?.code) {
                    401, 403 -> ModelError.Auth()
                    429 -> ModelError.RateLimited(null)
                    else -> ModelError.Network()
                }
                response?.close()
                ready.completeExceptionally(error)
                messages.close(error)
            }
        })
        try { ready.await() } catch (e: Throwable) { socket.cancel(); messages.cancel(); throw e }
        return object : LiveAsrSocket {
            override val incoming = messages
            override fun sendText(text: String) { if (!socket.send(text)) throw IOException("ASR send failed") }
            override fun sendAudio(pcm: ByteArray) {
                if (socket.queueSize() > MAX_QUEUE || !socket.send(pcm.toByteString())) throw IOException("ASR send failed")
            }
            override fun close() { socket.cancel(); messages.cancel() }
        }
    }

    companion object {
        private const val MAX_MESSAGE = 1024 * 1024
        private const val MAX_QUEUE = 256 * 1024L
        private val http = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS).followRedirects(false).followSslRedirects(false)
            .retryOnConnectionFailure(false).build()
    }
}

/**
 * \u8fb9\u8bf4\u8fb9\u8f6c\u65f6\u544a\u8bc9\u670d\u52a1\u8bf4\u7684\u662f\u54ea\u79cd\u8bed\u8a00;[Auto] \u4e0d\u6307\u5b9a,\u7531\u670d\u52a1\u81ea\u5df1\u5224\u65ad\u3002\u5b58\u7684\u662f [code](\u4e5f\u662f\u767e\u70bc `language_hints` \u7528\u7684\u8bed\u8a00\u4ee3\u7801),
 * \u53ea\u80fd\u5f80\u540e\u52a0\u3002\u81ea\u5efa Fun-ASR \u670d\u52a1\u7684\u63d0\u793a\u8bcd\u6309\u4e2d\u6587\u8bed\u8a00\u540d\u5199(\u300c\u8bed\u97f3\u8f6c\u5199\u6210\u4e2d\u6587\u300d),\u6240\u4ee5\u53e6\u6709 [funAsrName]\u3002
 * \u670d\u52a1\u80fd\u4e0d\u80fd\u8bc6\u522b\u67d0\u79cd\u8bed\u8a00\u53d6\u51b3\u4e8e\u5b83\u8dd1\u7684\u6a21\u578b(Fun-ASR-Nano \u53ea\u6709\u4e2d\u3001\u82f1\u3001\u65e5,\u591a\u8bed\u79cd\u7248\u672c\u66f4\u591a)\u3002
 */
enum class AsrLanguage(val code: String, val funAsrName: String) {
    Auto("", ""),
    Chinese("zh", "\u4e2d\u6587"),
    English("en", "\u82f1\u6587"),
    Japanese("ja", "\u65e5\u6587"),
    Cantonese("yue", "\u7ca4\u8bed"),
    Korean("ko", "\u97e9\u6587"),
    ;

    companion object {
        /** \u8bfb\u4e0d\u51fa\u6765\u3001\u4e0d\u8ba4\u8bc6\u7684\u4e00\u5f8b\u5f53 [Auto],\u4e0d\u8ba9\u6574\u6761\u9009\u62e9\u5931\u6548\u3002 */
        fun of(code: String?): AsrLanguage = entries.firstOrNull { it.code == code } ?: Auto
    }
}

/** \u62fc\u6587\u5b57:\u524d\u540e\u4e24\u6bb5\u90fd\u662f\u62c9\u4e01\u5b57\u6bcd\u6216\u6570\u5b57\u65f6\u4e2d\u95f4\u8865\u4e00\u4e2a\u7a7a\u683c,\u4e2d\u6587\u76f4\u63a5\u63a5\u4e0a\u3002 */
internal fun joinAsr(parts: List<String>): String = parts.filter(String::isNotEmpty).fold("") { acc, s ->
    if (acc.isNotEmpty() && acc.last().isLetterOrDigit() && acc.last().code < 128 && s.first().isLetterOrDigit() && s.first().code < 128) "$acc $s" else acc + s
}

/** \u5c0f\u7aef PCM16\u3002 */
internal fun pcmBytes(pcm: ShortArray, size: Int = pcm.size): ByteArray {
    val data = ByteBuffer.allocate(size * 2).order(ByteOrder.LITTLE_ENDIAN)
    for (i in 0 until size) data.putShort(pcm[i])
    return data.array()
}

/**
 * \u4e00\u6b21\u6309\u4f4f\u8bf4\u8bdd:\u5f55\u97f3\u548c\u4e0a\u4f20\u3001\u6536\u7ed3\u679c\u540c\u65f6\u8fdb\u884c;\u677e\u5f00\u540e\u9001\u5b8c\u5269\u4e0b\u7684\u97f3\u9891\u548c\u6536\u5c3e\u6d88\u606f,\u7b49\u670d\u52a1\u7aef\u8bf4\u7ed3\u675f\u624d\u7ed9 Final\u3002
 * \u65ad\u5f00\u3001\u8d85\u65f6\u90fd\u7b97\u5931\u8d25,\u4e0d\u628a\u6ca1\u6536\u5b8c\u7684\u4e2d\u95f4\u7ed3\u679c\u5f53\u6700\u7ec8\u6587\u5b57\u4ea4\u51fa\u53bb(\u4ea4\u51fa\u53bb\u7684\u5b57\u4f1a\u63a5\u7740\u53d1\u7ed9\u6a21\u578b)\u3002
 * \u6309\u4f4f\u591a\u4e45\u90fd\u884c([unlimited]):\u53ea\u6709\u8fde\u63a5\u3001\u7b49\u5f00\u59cb\u3001\u7b49\u7ec8\u7ed3\u679c\u5404\u6709\u65f6\u9650,\u6574\u6b21\u4f1a\u8bdd\u4e0d\u8bbe\u4e0a\u9650\u3002
 */
internal class LiveSpeech(
    private val recorder: StreamingRecorder,
    private val protocol: LiveAsrProtocol,
    private val connect: suspend () -> LiveAsrSocket,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val connectTimeoutMs: Long = 10_000,
    private val finalTimeoutMs: Long = 10_000,
    private val packetSamples: Int = PACKET_SAMPLES,
) : SpeechSession {
    private val out = SessionEvents()
    override val events: Flow<SpeechEvent> = out.flow
    override val live = true
    // \u8fb9\u8bf4\u8fb9\u4f20\u3001\u4e0d\u6512\u6574\u6bb5\u5f55\u97f3:\u6309\u4f4f\u591a\u4e45\u90fd\u884c
    override val unlimited = true
    private var work: Job? = null
    private var levels: Job? = null
    private var stopping: Job? = null
    private var released = false

    init {
        if (!recorder.start()) out.finish(SpeechEvent.Failed(SpeechFailure.MicUnavailable))
        else {
            levels = scope.launch { recorder.level.collect { out.send(SpeechEvent.Level(it)) } }
            work = scope.launch { runSession() }
        }
    }

    private suspend fun runSession() {
        var socket: LiveAsrSocket? = null
        try {
            run {
                val connection = withTimeout(connectTimeoutMs) { connect() }
                socket = connection
                protocol.opening().forEach(connection::sendText)
                var text = LiveAsrUpdate.Text("", "")
                // \u670d\u52a1\u7aef\u786e\u8ba4\u524d\u4e0d\u9001\u97f3\u9891;\u8fd9\u671f\u95f4\u7684\u5f55\u97f3\u7559\u5728\u5f55\u97f3\u5668\u7684\u961f\u5217\u91cc
                withTimeout(connectTimeoutMs) {
                    while (true) {
                        when (val u = protocol.read(connection.incoming.receive())) {
                            LiveAsrUpdate.Started -> break
                            is LiveAsrUpdate.Text -> text = u
                            is LiveAsrUpdate.Ended -> throw IOException("ASR ended before start")
                            LiveAsrUpdate.None -> Unit
                        }
                    }
                }
                coroutineScope {
                    val result = async {
                        for (message in connection.incoming) {
                            when (val u = protocol.read(message)) {
                                is LiveAsrUpdate.Text -> if (u != text) {
                                    text = u
                                    if (u.stable.isNotEmpty() || u.tail.isNotEmpty()) out.send(SpeechEvent.Partial(u.stable, u.tail))
                                }
                                is LiveAsrUpdate.Ended -> return@async (u.text ?: joinAsr(listOf(text.stable, text.tail))).trim()
                                LiveAsrUpdate.Started, LiveAsrUpdate.None -> Unit
                            }
                        }
                        throw IOException("ASR closed before final result")
                    }
                    val audioEnded = CompletableDeferred<Unit>()
                    val sender = launch {
                        val buffer = ShortArray(packetSamples)
                        var size = 0
                        var next = 0L
                        suspend fun send(count: Int) {
                            val wait = next - System.nanoTime()
                            if (wait > 0) delay((wait + 999_999) / 1_000_000)
                            connection.sendAudio(pcmBytes(buffer, count))
                            next = System.nanoTime() + protocol.packetGapMs * 1_000_000
                        }
                        for (chunk in recorder.chunks) {
                            var offset = 0
                            while (offset < chunk.size) {
                                val count = minOf(buffer.size - size, chunk.size - offset)
                                chunk.copyInto(buffer, size, offset, offset + count)
                                size += count; offset += count
                                if (size == buffer.size) { send(size); size = 0 }
                            }
                        }
                        if (size > 0) send(size)
                        protocol.closing().forEach(connection::sendText)
                        audioEnded.complete(Unit)
                    }
                    try {
                        val finalText = select<String> {
                            result.onAwait { it }
                            audioEnded.onAwait { withTimeout(finalTimeoutMs) { result.await() } }
                        }
                        out.finish(SpeechEvent.Final(finalText))
                    } finally { sender.cancelAndJoin() }
                }
            }
        } catch (e: TimeoutCancellationException) {
            out.finish(SpeechEvent.Failed(SpeechFailure.Network))
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: LiveAsrError) {
            out.finish(SpeechEvent.Failed(SpeechFailure.Provider(if (e.auth) ModelError.Auth() else ModelError.BadResponse("ASR error ${e.code}"))))
        } catch (e: ModelError) {
            out.finish(SpeechEvent.Failed(SpeechFailure.Provider(e)))
        } catch (e: IOException) {
            out.finish(SpeechEvent.Failed(SpeechFailure.Network))
        } catch (_: Exception) {
            out.finish(SpeechEvent.Failed(SpeechFailure.Provider(ModelError.BadResponse("Invalid ASR response"))))
        } finally {
            socket?.close()
            levels?.cancel()
            recorder.cancel()
        }
    }

    @Synchronized override fun release() {
        if (released || out.finished || out.cancelled) return
        released = true
        out.send(SpeechEvent.Converting)
        levels?.cancel()
        stopping = scope.launch { recorder.stop() }
    }

    @Synchronized override fun cancel() {
        if (!out.cancel()) return
        work?.cancel(); levels?.cancel(); stopping?.cancel()
        recorder.cancel()
    }

    companion object {
        /** 100 ms \u4e00\u5305(16 kHz \u5355\u58f0\u9053)\u3002 */
        const val PACKET_SAMPLES = 1600
    }
}

/**
 * \u4e0d\u8bf4\u8bdd\u53ea\u8d70\u5f00\u573a:\u8fde\u5f97\u4e0a\u3001\u670d\u52a1\u7aef\u56de\u4e86\u300c\u5f00\u59cb\u300d(\u5730\u5740\u3001\u9274\u6743\u3001\u6a21\u578b\u90fd\u8ba4)\u5c31\u7b97\u901a,\u968f\u540e\u53d1\u6536\u5c3e\u6d88\u606f\u3001\u65ad\u5f00\u3002
 * \u8bbe\u7f6e\u9875\u4fdd\u5b58\u524d\u7528,\u4e0d\u9001\u97f3\u9891,\u4e0d\u4ea7\u751f\u8bc6\u522b\u65f6\u957f;\u4e0d\u7b49\u670d\u52a1\u7aef\u5bf9\u7a7a\u8bc6\u522b\u7684\u6536\u5c3e\u56de\u5e94(\u5404\u5bb6\u5bf9\u6ca1\u6709\u97f3\u9891\u7684\u8bc6\u522b\u600e\u4e48\u6536\u5c3e\u4e0d\u4e00\u5b9a)\u3002
 * \u5931\u8d25\u629b [LiveAsrError]\u3001[ModelError] \u6216 IOException\u3002
 */
internal suspend fun probeLiveAsr(protocol: LiveAsrProtocol, connect: suspend () -> LiveAsrSocket, timeoutMs: Long = 8_000) {
    withTimeout(timeoutMs) {
        val socket = connect()
        try {
            protocol.opening().forEach(socket::sendText)
            for (message in socket.incoming) {
                when (protocol.read(message)) {
                    LiveAsrUpdate.Started -> {
                        runCatching { protocol.closing().forEach(socket::sendText) }
                        return@withTimeout
                    }
                    is LiveAsrUpdate.Ended -> throw IOException("ASR ended before start")
                    else -> Unit
                }
            }
            throw IOException("ASR closed during probe")
        } finally { socket.close() }
    }
}
