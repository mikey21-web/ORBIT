package app.orbit.glasses.seeq

import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicInteger

/** Transport seam: the Android BLE implementation will implement this interface. */
interface SeeQCommandTransport {
    fun send(frame: ByteArray)
    fun isConnected(): Boolean
}

/**
 * Serialized command queue with command-id response correlation, bounded retry,
 * timeout, persistent (0x73) listeners, and cancellation on disconnect.
 *
 * The vendor's respMap is keyed by command byte, so ORBIT allows exactly one
 * outstanding request at a time. This prevents overlapping writes to the same key.
 */
class SeeQCommandQueue(
    private val transport: SeeQCommandTransport,
    private val defaultTimeoutMs: Long = 5_000L,
    private val maxRetries: Int = 2
) : AutoCloseable {

    private val lock = Any()
    private val worker: ExecutorService = Executors.newSingleThreadExecutor { r ->
        Thread(r, "orbit-seeq-command-queue").apply { isDaemon = true }
    }
    private val timer: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "orbit-seeq-command-timer").apply { isDaemon = true }
    }
    private val parser = SeeQFrameStreamParser()
    private val persistent = mutableMapOf<Int, MutableList<(SeeQProtocol.Frame) -> Unit>>()
    private val pendingLock = Any()
    private var pending: Pending? = null
    private var timeoutTask: java.util.concurrent.ScheduledFuture<*>? = null

    private val _unmatchedResponses = AtomicInteger()
    private val _duplicateResponses = AtomicInteger()
    private val _timedOutCommands = AtomicInteger()
    val unmatchedResponses: Int get() = _unmatchedResponses.get()
    val duplicateResponses: Int get() = _duplicateResponses.get()
    val timedOutCommands: Int get() = _timedOutCommands.get()

    private data class Pending(
        val command: Int,
        val frame: ByteArray,
        val future: CompletableFuture<SeeQProtocol.Frame>,
        val timeoutMs: Long,
        var attempts: Int = 0
    )

    /** Feed raw notification bytes from the notify characteristic. Never log payloads. */
    fun onNotification(bytes: ByteArray) {
        val result = parser.append(bytes)
        result.frames.forEach(::dispatch)
    }

    private fun dispatch(frame: SeeQProtocol.Frame) {
        if (frame.command == SeeQProtocol.PERSISTENT_NOTIFY_KEY) {
            synchronized(persistent) {
                persistent[frame.command]?.toList()?.forEach { runCatching { it(frame) } }
            }
            return
        }
        val current = synchronized(pendingLock) { pending }
        if (current != null && current.command == frame.command) {
            synchronized(pendingLock) {
                timeoutTask?.cancel(false)
                timeoutTask = null
                pending = null
            }
            if (!current.future.complete(frame)) _duplicateResponses.incrementAndGet()
            return
        }
        if (current == null) _unmatchedResponses.incrementAndGet()
        else _unmatchedResponses.incrementAndGet() // out-of-order for a different command
    }

    fun addPersistentListener(command: Int, listener: (SeeQProtocol.Frame) -> Unit) {
        synchronized(persistent) { persistent.getOrPut(command) { mutableListOf() } += listener }
    }

    fun removePersistentListener(command: Int, listener: (SeeQProtocol.Frame) -> Unit) {
        synchronized(persistent) { persistent[command]?.remove(listener) }
    }

    /** Enqueue a command. Only one command is outstanding at any instant. */
    fun submit(command: Int, payload: ByteArray = byteArrayOf(), timeoutMs: Long = defaultTimeoutMs):
        CompletableFuture<SeeQProtocol.Frame> {
        require(command in 0..0xFF)
        val future = CompletableFuture<SeeQProtocol.Frame>()
        worker.execute {
            if (!transport.isConnected()) {
                future.completeExceptionally(IllegalStateException("transport disconnected"))
                return@execute
            }
            val job = Pending(command, SeeQProtocol.encode(command, payload), future, timeoutMs)
            synchronized(pendingLock) { pending = job }
            transmitWithTimeout(job)
        }
        return future
    }

    private fun transmitWithTimeout(job: Pending) {
        job.attempts++
        transport.send(job.frame.copyOf())
        synchronized(pendingLock) {
            timeoutTask?.cancel(false)
            timeoutTask = timer.schedule({
                onTimeout(job)
            }, job.timeoutMs, TimeUnit.MILLISECONDS)
        }
    }

    private fun onTimeout(job: Pending) {
        val current = synchronized(pendingLock) { pending }
        if (current !== job) return
        _timedOutCommands.incrementAndGet()
        if (job.attempts <= maxRetries && transport.isConnected()) {
            transmitWithTimeout(job)
        } else {
            synchronized(pendingLock) { pending = null }
            job.future.completeExceptionally(TimeoutException("no response to 0x${"%02X".format(job.command)}"))
        }
    }

    /** Cancel outstanding work (e.g. on disconnect or adapter-off). */
    fun cancelAll(reason: String) {
        parser.reset()
        val job = synchronized(pendingLock) {
            timeoutTask?.cancel(false)
            timeoutTask = null
            val p = pending
            pending = null
            p
        }
        job?.future?.completeExceptionally(IllegalStateException(reason))
    }

    val pendingCommand: Int?
        get() = synchronized(pendingLock) { pending?.command }

    override fun close() {
        cancelAll("queue closed")
        worker.shutdownNow()
        timer.shutdownNow()
    }
}
