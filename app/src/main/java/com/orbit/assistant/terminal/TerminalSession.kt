package com.orbit.assistant.terminal

import com.orbit.assistant.core.cap.sandbox.SandboxShell
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/** \u73af\u5f62\u7f13\u51b2:\u4fdd\u7559\u6700\u8fd1 [cap] \u5b57\u8282,UI \u91cd\u65b0\u9644\u7740\u65f6\u4ece\u8fd9\u91cc\u91cd\u5efa\u753b\u9762\u3002 */
class TerminalRingBuffer(private val cap: Int) {
    private val buf = ByteArray(cap)
    private var start = 0
    private var size = 0
    private var dropped = 0L

    @Synchronized
    fun append(bytes: ByteArray) {
        if (bytes.isEmpty()) return
        if (bytes.size >= cap) {
            bytes.copyInto(buf, 0, bytes.size - cap)
            start = 0
            size = cap
            dropped += bytes.size.toLong() - cap
            return
        }
        val overflow = size + bytes.size - cap
        if (overflow > 0) {
            start = (start + overflow) % cap
            size -= overflow
            dropped += overflow
        }
        val end = (start + size) % cap
        val first = minOf(bytes.size, cap - end)
        bytes.copyInto(buf, end, 0, first)
        if (first < bytes.size) bytes.copyInto(buf, 0, first, bytes.size)
        size += bytes.size
    }

    @Synchronized
    fun snapshot(): ByteArray {
        val out = ByteArray(size)
        val first = minOf(size, cap - start)
        buf.copyInto(out, 0, start, start + first)
        if (first < size) buf.copyInto(out, first, 0, size - first)
        return out
    }

    /** \u88ab\u4e22\u6389\u7684\u6700\u65e7\u5b57\u8282\u6570;0 \u8868\u793a\u4ece\u4f1a\u8bdd\u5f00\u59cb\u7684\u5185\u5bb9\u90fd\u8fd8\u5728\u3002 */
    @Synchronized
    fun droppedBytes(): Long = dropped
}

/**
 * \u4e00\u4e2a\u7528\u6237\u7ec8\u7aef\u7684\u4f1a\u8bdd:shell \u8fdb\u7a0b\u3001\u8f93\u51fa\u7f13\u51b2\u3001\u8f93\u5165\u548c\u5386\u53f2\u3002
 * \u8f93\u51fa\u540c\u65f6\u8fdb\u73af\u5f62\u7f13\u51b2(\u7ed9\u91cd\u65b0\u9644\u7740\u7684\u754c\u9762)\u548c [output](\u7ed9\u6b63\u5728\u770b\u7684\u754c\u9762)\u3002
 */
class TerminalSession internal constructor(
    val conversationId: String,
    val title: String?,
    /** \u4f1a\u8bdd\u542f\u52a8\u65f6\u51bb\u7ed3\u7684\u8054\u7f51\u72b6\u6001;\u4e2d\u9014\u6539\u8bbe\u7f6e\u53ea\u5f71\u54cd\u65b0\u4f1a\u8bdd\u3002 */
    val network: Boolean,
    private val shell: SandboxShell,
    scope: CoroutineScope,
) {
    enum class Phase { Running, Exited, Revoked, Closed }

    private val _phase = MutableStateFlow(Phase.Running)
    val phase: StateFlow<Phase> = _phase.asStateFlow()

    private val _exitCode = MutableStateFlow<Int?>(null)
    val exitCode: StateFlow<Int?> = _exitCode.asStateFlow()

    private val ring = TerminalRingBuffer(1 shl 20)
    // \u754c\u9762\u4e00\u65f6\u8ddf\u4e0d\u4e0a\u65f6\u8bfb\u8f93\u51fa\u7684\u8fd9\u4e00\u4fa7\u7b49\u7740,\u4e0d\u4e22\u5757:\u4e22\u6389\u7684\u5757\u4f1a\u8ba9\u5c4f\u4e0a\u7f3a\u4e00\u6bb5,\u8fd8\u53ef\u80fd\u5207\u65ad\u8f6c\u4e49\u5e8f\u5217\u6216\u534a\u4e2a UTF-8 \u5b57\u3002
    // \u7b49\u7740\u7684\u65f6\u5019\u8f93\u51fa\u7ba1\u9053\u5199\u6ee1,\u6c99\u7bb1\u90a3\u5934\u505c\u4e0b\u6765,\u8f93\u5165\u548c\u6539\u7a97\u53e3\u5927\u5c0f\u4e5f\u8981\u7b49\u754c\u9762\u8d76\u4e0a\u624d\u5904\u7406\u3002\u6ca1\u6709\u754c\u9762\u5728\u770b\u65f6 emit \u4e0d\u7b49,\u53ea\u8fdb\u73af\u5f62\u7f13\u51b2
    private val _output = MutableSharedFlow<ByteArray>(extraBufferCapacity = 64)
    val output: kotlinx.coroutines.flow.SharedFlow<ByteArray> = _output

    /** \u672c\u6b21\u4f1a\u8bdd\u91cc\u7528\u6237\u8f93\u5165\u8fc7\u7684\u884c;\u53ea\u5728\u5185\u5b58\u91cc,\u4e0d\u5199\u76d8\u3002 */
    val history = ArrayDeque<String>()

    /** PTY \u81ea\u5df1\u56de\u663e,\u754c\u9762\u4e0d\u8981\u518d\u628a\u8f93\u5165\u753b\u4e00\u904d\u3002 */
    val echoInput = false

    private val shellClosed = AtomicBoolean()
    /** \u89c1 [writeBytes];\u5728 [lifecycle] \u4e4b\u524d\u5efa\u597d,\u5b83\u6536\u5c3e\u65f6\u8981\u5173\u6389\u8fd9\u4e2a\u7ebf\u7a0b\u3002 */
    private val writer = Executors.newSingleThreadExecutor { r -> Thread(r, "orbit-terminal-write").apply { isDaemon = true } }
    private val lifecycle = scope.launch {
        try {
            val revocations = launch {
                shell.revoked.collect { revoked ->
                    if (revoked) _phase.compareAndSet(Phase.Running, Phase.Revoked)
                }
            }
            val reader = launch(Dispatchers.IO) { drainOutput() }
            val code = shell.exited.await()
            _exitCode.value = code
            _phase.update {
                when {
                    it != Phase.Running -> it
                    shell.revoked.value -> Phase.Revoked
                    else -> Phase.Exited
                }
            }
            revocations.cancel()
            reader.join()
        } finally {
            releaseShell()
        }
    }

    private suspend fun drainOutput() {
        val buf = ByteArray(16 * 1024)
        try {
            shell.output.use { input ->
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    if (n == 0) continue
                    val chunk = buf.copyOf(n)
                    ring.append(chunk)
                    _output.emit(chunk)
                }
            }
        } catch (_: IOException) {
            // A closed pipe can race with exit, revocation or an explicit close.
        }
    }

    fun write(line: String) {
        if (line.isNotEmpty()) {
            history.addLast(line)
            while (history.size > 200) history.removeFirst()
        }
        writeBytes((line + "\n").toByteArray())
    }

    /**
     * \u5199\u8fdb shell \u7684\u5b57\u4ea4\u7ed9\u8fd9\u4e2a\u4f1a\u8bdd\u81ea\u5df1\u7684\u7ebf\u7a0b\u6309\u5148\u540e\u5199,\u8c03\u7528\u65b9\u4e0d\u7b49:\u754c\u9762\u843d\u540e\u65f6\u6c99\u7bb1\u90a3\u5934\u4e0d\u8bfb\u8f93\u5165,\u8f93\u5165\u7ba1\u9053\u4f1a\u5199\u6ee1,
     * \u5728\u4e3b\u7ebf\u7a0b\u4e0a\u76f4\u63a5\u5199\u5c31\u628a\u4e3b\u7ebf\u7a0b\u5361\u4f4f,\u800c\u6536\u8f93\u51fa\u7684\u4e5f\u662f\u4e3b\u7ebf\u7a0b,\u4e24\u8fb9\u4e92\u76f8\u7b49\u3002\u5199\u4e0d\u8fdb\u53bb(\u4f1a\u8bdd\u5df2\u5173)\u7684\u4e22\u6389\u3002
     */
    fun writeBytes(bytes: ByteArray) {
        runCatching { writer.execute { runCatching { shell.input.write(bytes); shell.input.flush() } } }
    }

    /** \u754c\u9762\u5927\u5c0f\u53d8\u4e86(\u8f6c\u5c4f\u3001\u5b57\u4f53\u53d8\u5316\u3001\u5206\u5c4f);orbitrun \u4f1a\u628a\u65b0\u7684\u884c\u5217\u6570\u5199\u8fdb pty\u3002 */
    fun resize(cols: Int, rows: Int) {
        if (cols !in 1..1000 || rows !in 1..1000) return
        runCatching { shell.resize(cols, rows) }
    }

    /** \u4ece\u4f1a\u8bdd\u5f00\u59cb\u5230\u73b0\u5728\u7684\u8f93\u51fa(\u6700\u65e7\u7684\u8d85\u51fa\u7f13\u51b2\u7684\u90e8\u5206\u5df2\u7ecf\u4e22\u6389)\u3002 */
    fun snapshot(): ByteArray = ring.snapshot()

    fun droppedBytes(): Long = ring.droppedBytes()

    fun close() {
        _phase.value = Phase.Closed
        lifecycle.cancel()
        releaseShell()
    }

    private fun releaseShell() {
        if (shellClosed.compareAndSet(false, true)) {
            writer.shutdownNow()
            // Pipe cleanup can block. It must outlive cancellation of the session's coroutine.
            thread(isDaemon = true, name = "orbit-terminal-close") { runCatching { shell.close() } }
        }
    }
}
