package com.orbit.assistant.cap.root

import android.os.SystemClock
import android.util.Base64
import com.orbit.assistant.core.cap.root.RootCommandClass
import com.orbit.assistant.core.cap.root.RootPort
import com.orbit.assistant.core.cap.root.RootRun
import com.orbit.assistant.core.device.shell.RootCommandSession
import com.orbit.assistant.core.device.shell.SuAnswer
import com.orbit.assistant.core.device.shell.SuProbe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/**
 * Agent \u7684 root \u547d\u4ee4:\u7ecf `su -c` \u4ee5 root \u8dd1,\u6807\u51c6\u8f93\u51fa\u3001\u6807\u51c6\u9519\u8bef\u5206\u5f00\u6536(\u5404\u6700\u591a 1 MB),\u5230\u65f6\u9650\u7ed3\u675f\u3002
 * \u547d\u4ee4\u5148\u7f16\u6210 base64 \u518d\u5728 root \u7684 sh \u91cc\u89e3\u5f00\u4ea4\u7ed9 `sh -c`:\u5916\u5c42\u90a3\u4e00\u884c\u603b\u662f\u5408\u6cd5\u7684 sh,\u547d\u4ee4\u91cc\u7684\u5f15\u53f7\u3001\u6362\u884c\u539f\u6837\u5230\u8fbe,
 * \u5199\u9519\u7684\u547d\u4ee4\u7531\u91cc\u5c42 sh \u62a5\u9519,\u548c\u300csu \u62d2\u7edd\u4e86\u300d\u5206\u5f97\u5f00(\u5916\u5c42\u5148\u6253\u4e00\u884c\u6807\u8bb0,\u62ff\u4e0d\u5230\u6807\u8bb0\u5c31\u662f su \u6ca1\u8dd1)\u3002
 * Root \u4fa7\u72ec\u7acb\u76d1\u7763\u547d\u4ee4\u8fdb\u7a0b\u7ec4\u3002App \u5230\u65f6\u9650\u6216\u53d6\u6d88\u65f6\u5173\u95ed\u6807\u51c6\u8f93\u5165\uff0c\u901a\u77e5 Root \u4fa7\u7ed3\u675f\u8fdb\u7a0b\u7ec4\u3002
 * [allowed] \u6bcf\u6b21\u6267\u884c\u524d\u90fd\u91cd\u65b0\u68c0\u67e5:\u4efb\u52a1\u88c5\u7740\u7aef\u53e3\u65f6\u7528\u6237\u5173\u6389\u8bbe\u7f6e,\u540e\u9762\u7684\u8c03\u7528\u4e5f\u4e0d\u80fd\u518d\u542f\u52a8 su\u3002
 * [su] \u7ed9\u51fa su \u7684\u5b8c\u6574\u8def\u5f84(\u627e\u4e0d\u5230\u4e3a null);su \u6ca1\u8dd1\u8fd9\u6761\u547d\u4ee4\u65f6\u7ecf [refused] \u62a5\u51fa\u53bb(null \u662f su \u4e0d\u5728\u4e86),\u7531\u8bbe\u7f6e\u90a3\u8fb9\u8bb0\u4e0b\u5e76\u5173\u6389\u8fd9\u4e00\u9879\u3002
 */
class RootCommands(
    private val su: () -> String?,
    private val allowed: () -> Boolean,
    private val refused: (SuAnswer?) -> Unit,
) : RootPort {
    override suspend fun run(command: String, timeoutMs: Long): RootRun = runInterruptible(Dispatchers.IO) {
        // \u8bbe\u7f6e\u662f\u4efb\u52a1\u8fd0\u884c\u671f\u95f4\u4e5f\u80fd\u6539\u7684;\u7aef\u53e3\u53ea\u662f\u88c5\u914d\u7ed3\u679c,\u4e0d\u662f\u957f\u671f\u6709\u6548\u7684\u6388\u6743\u51ed\u8bc1
        if (!allowed()) return@runInterruptible RootRun.Denied
        val su = su() ?: return@runInterruptible RootRun.Unavailable.also { refused(null) }
        val started = SystemClock.elapsedRealtime()
        val p = runCatching { ProcessBuilder(SuProbe.rootArgs(su, script(command))).start() }
            .getOrElse { return@runInterruptible RootRun.Denied.also { refused(SuAnswer.Denied) } }
        val out = onThread { drain(p.inputStream) }
        val err = onThread { drain(p.errorStream) }
        val exited = try {
            p.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
        } finally {
            stop(p)
        }
        val duration = SystemClock.elapsedRealtime() - started
        val (stdout, outDropped) = awaitOutput(out)
        val (stderr, errDropped) = awaitOutput(err)
        if (!stdout.startsWith(MARK)) {
            // \u6807\u8bb0\u90fd\u6ca1\u6253\u51fa\u6765:su \u6ca1\u8dd1\u8fd9\u6761\u547d\u4ee4
            val a = if (!exited) SuAnswer.NoAnswer else SuAnswer.Denied
            refused(a)
            return@runInterruptible if (a == SuAnswer.NoAnswer) RootRun.NoAnswer else RootRun.Denied
        }
        val exit = if (exited) p.exitValue() else -1
        RootRun.Done(exit, !exited, stdout.removePrefix(MARK).removePrefix("\n"), stderr, outDropped + errDropped, duration)
    }

    private fun stop(p: Process) {
        // \u5373\u4f7f su \u662f\u5b88\u62a4\u8fdb\u7a0b\u7684\u5ba2\u6237\u7aef\uff0c\u5173\u95ed\u7ba1\u9053\u4e5f\u4f1a\u901a\u77e5\u5b9e\u9645\u6267\u884c\u547d\u4ee4\u7684 Root \u7aef\u3002
        runCatching { p.outputStream.close() }
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(STOP_GRACE_MS)
        var interrupted = false
        try {
            while (p.isAlive) {
                val remaining = deadline - System.nanoTime()
                if (remaining <= 0) {
                    p.destroyForcibly()
                    return
                }
                try {
                    if (p.waitFor(remaining, TimeUnit.NANOSECONDS)) return
                } catch (_: InterruptedException) {
                    // \u7ed9\u76d1\u7763\u811a\u672c\u65f6\u95f4\u5904\u7406 EOF\uff0c\u907f\u514d\u5148\u6740\u6389\u8fd8\u6ca1\u5f00\u59cb\u76d1\u542c\u7684 su\u3002
                    interrupted = true
                }
            }
        } finally {
            if (interrupted) Thread.currentThread().interrupt()
        }
    }

    private fun script(command: String): String {
        val b64 = Base64.encodeToString(command.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        val path = if (RootCommandClass.classify(command) == RootCommandClass.Kind.ReadOnly) {
            "export PATH=${RootCommandClass.SYSTEM_COMMAND_PATH}; "
        } else ""
        return path + "echo $MARK; c=\"\$(echo $b64 | base64 -d)\"; " +
            RootCommandSession.androidScript
    }

    private fun awaitOutput(output: CompletableFuture<Pair<String, Long>>): Pair<String, Long> = try {
        output.get(2, TimeUnit.SECONDS)
    } catch (e: InterruptedException) {
        throw e
    } catch (_: Exception) {
        "" to 0L
    }

    /** \u5728\u5355\u72ec\u7684\u7ebf\u7a0b\u4e0a\u8bfb(\u4e0d\u5360\u516c\u5171\u7ebf\u7a0b\u6c60)\u3002 */
    private fun <T> onThread(block: () -> T): CompletableFuture<T> = CompletableFuture<T>().also { f ->
        Thread({ runCatching(block).fold({ f.complete(it) }, { f.completeExceptionally(it) }) }, "orbit-root").apply { isDaemon = true }.start()
    }

    /** \u8bfb\u5b8c\u4e00\u4e2a\u6d41,\u6700\u591a\u7559 [MAX_BYTES],\u591a\u7684\u6570\u7740\u4e22\u6389\u3002 */
    private fun drain(stream: InputStream): Pair<String, Long> {
        val buf = ByteArrayOutputStream()
        var dropped = 0L
        val chunk = ByteArray(8192)
        runCatching {
            while (true) {
                val n = stream.read(chunk)
                if (n < 0) break
                val keep = minOf(n, MAX_BYTES - buf.size())
                if (keep > 0) buf.write(chunk, 0, keep)
                dropped += n - keep
            }
        }
        return buf.toString(Charsets.UTF_8.name()) to dropped
    }

    private companion object {
        const val MARK = "__orbit_root_ok__"
        const val MAX_BYTES = 1 shl 20
        const val STOP_GRACE_MS = 2_000L
    }
}
