package com.orbit.assistant.cap.phone.setup

import com.orbit.assistant.core.device.shell.SuAnswer
import com.orbit.assistant.core.device.shell.SuProbe
import java.io.File
import java.io.InputStream
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/**
 * \u624b\u673a\u4e0a\u7684 su:\u627e\u5b83\u3001\u95ee\u5b83\u3001\u7ecf\u5b83\u8dd1\u8fdb\u7a0b\u3002\u53ea\u6309\u80fd\u529b\u5224\u65ad(\u627e\u5f97\u5230 su \u6587\u4ef6\u3001\u8dd1\u51fa\u6765\u7684 uid),\u4e0d\u8ba4\u662f\u54ea\u79cd root\u3002
 * \u6240\u6709\u65b9\u6cd5\u90fd\u4f1a\u963b\u585e(su \u53ef\u80fd\u6b63\u5f39\u7740\u6388\u6743\u6846\u7b49\u7528\u6237),\u53ea\u5728 IO \u7ebf\u7a0b\u4e0a\u8c03\u3002
 */
object RootShell {
    /** su \u7684\u5b8c\u6574\u8def\u5f84;\u627e\u4e0d\u5230\u4e3a null\u3002 */
    fun su(): String? = SuProbe.find(System.getenv("PATH")) { runCatching { File(it).exists() }.getOrDefault(false) }

    /**
     * \u95ee su \u4e00\u6b21:\u4ee5 [uid](0 \u662f root,2000 \u662f shell)\u8dd1 `id`,\u6700\u591a\u7b49 [timeoutMs](\u7b2c\u4e00\u6b21\u4f1a\u5f39\u6388\u6743\u6846,\u8981\u7ed9\u7528\u6237\u65f6\u95f4)\u3002
     * \u627e\u4e0d\u5230 su \u4e3a null\u3002
     */
    fun ask(uid: Int, timeoutMs: Long): SuAnswer? {
        val su = su() ?: return null
        val args = if (uid == 0) SuProbe.rootArgs(su, "id") else SuProbe.shellArgs(su, "id")
        val p = runCatching { start(args) }.getOrElse { return SuAnswer.Denied }
        val out = collect(p.inputStream)
        val exited = p.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
        if (!exited) p.destroyForcibly()
        val text = runCatching { out.get(1, TimeUnit.SECONDS) }.getOrDefault("")
        return SuProbe.answer(text, timedOut = !exited, expectUid = uid)
    }

    /** \u8d77\u4e00\u4e2a su \u8fdb\u7a0b;\u6807\u51c6\u9519\u8bef\u5e76\u8fdb\u6807\u51c6\u8f93\u51fa(\u62d2\u7edd\u65f6 su \u7684\u8bf4\u660e\u5728\u90a3\u91cc)\u3002 */
    fun start(args: List<String>): Process = ProcessBuilder(args).redirectErrorStream(true).start()

    /**
     * \u8bfb\u8fdb\u7a0b\u8f93\u51fa,\u76f4\u5230\u8bfb\u5230\u4e00\u884c uid(\u8fd4\u56de\u5b83)\u3001\u6d41\u7ed3\u675f(null:su \u6ca1\u8dd1\u547d\u4ee4\u5c31\u9000\u51fa\u4e86)\u6216\u5230 [timeoutMs](\u629b java.util.concurrent.TimeoutException)\u3002
     * \u8d85\u65f6\u7531\u8c03\u7528\u65b9\u7ed3\u675f\u8fdb\u7a0b\u3002
     */
    fun readUid(p: Process, timeoutMs: Long): Int? {
        val f = onThread {
            val r = p.inputStream.bufferedReader()
            generateSequence { runCatching { r.readLine() }.getOrNull() }.firstNotNullOfOrNull(SuProbe::uid)
        }
        return f.get(timeoutMs, TimeUnit.MILLISECONDS)
    }

    /** \u5728\u5355\u72ec\u7684\u7ebf\u7a0b\u4e0a\u505a\u963b\u585e\u7684\u8bfb(\u4e0d\u5360\u516c\u5171\u7ebf\u7a0b\u6c60)\u3002 */
    fun <T> onThread(block: () -> T): CompletableFuture<T> = CompletableFuture<T>().also { f ->
        Thread({ runCatching(block).fold({ f.complete(it) }, { f.completeExceptionally(it) }) }, "orbit-su").apply { isDaemon = true }.start()
    }

    /** \u5728\u53e6\u4e00\u6761\u7ebf\u7a0b\u4e0a\u628a [stream] \u8bfb\u5b8c(\u6700\u591a [max] \u5b57\u8282,\u591a\u7684\u4e22\u6389)\u3002 */
    fun collect(stream: InputStream, max: Int = 16 * 1024): CompletableFuture<String> = onThread {
        val buf = java.io.ByteArrayOutputStream()
        val chunk = ByteArray(4096)
        runCatching {
            while (true) {
                val n = stream.read(chunk)
                if (n < 0) break
                if (buf.size() < max) buf.write(chunk, 0, minOf(n, max - buf.size()))
            }
        }
        buf.toString(Charsets.UTF_8.name())
    }
}
