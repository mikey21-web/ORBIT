package com.orbit.assistant.plugin

import com.orbit.assistant.core.tool.ScriptResult
import com.orbit.assistant.core.tool.ScriptRunner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/**
 * \u5728 App \u8fdb\u7a0b\u5185\u8dd1\u63d2\u4ef6\u811a\u672c:`sh <script> <argsFile>`\u3002stdout/stderr \u5168\u6536,\u8d85\u65f6\u7528 [destroyForcibly] \u6740\u6389\u3002
 * [shell] \u9ed8\u8ba4 `/system/bin/sh`,\u6d4b\u8bd5\u91cc\u6ce8\u5165 `sh`;`ORBIT_ARGS_FILE` \u4e0e [envProvider] \u7684\u914d\u7f6e(\u73af\u5883\u53d8\u91cf\u9875)\u90fd\u8fdb\u8fdb\u7a0b\u73af\u5883\u3002
 */
class PluginScriptRunner(
    private val shell: String = "/system/bin/sh",
    private val envProvider: () -> Map<String, String> = { emptyMap() },
) : ScriptRunner {
    override suspend fun run(script: File, argsFile: File, env: Map<String, String>, timeoutMs: Long): ScriptResult =
        withContext(Dispatchers.IO) {
            val pb = ProcessBuilder(shell, script.absolutePath, argsFile.absolutePath)
            pb.environment().apply {
                put("ORBIT_ARGS_FILE", argsFile.absolutePath)
                putAll(envProvider())
                putAll(env)
            }
            val process = pb.start()
            val outF = CompletableFuture.supplyAsync { readCapped(process.inputStream, MAX_OUTPUT_BYTES) }
            val errF = CompletableFuture.supplyAsync { readCapped(process.errorStream, MAX_OUTPUT_BYTES) }
            val finished = process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
            if (!finished) {
                process.destroyForcibly()
                process.waitFor(2, TimeUnit.SECONDS)
            }
            val exitCode = if (finished) process.exitValue() else -1
            fun read(f: CompletableFuture<String>): String = runCatching { f.get(2, TimeUnit.SECONDS) }.getOrDefault("")
            ScriptResult(exitCode, read(outF), read(errF), !finished)
        }

    override suspend fun runStdin(script: File, stdin: String, env: Map<String, String>, timeoutMs: Long): ScriptResult =
        withContext(Dispatchers.IO) {
            val pb = ProcessBuilder(shell, script.absolutePath)
            pb.environment().apply {
                putAll(envProvider())
                putAll(env)
            }
            val process = pb.start()
            val outF = CompletableFuture.supplyAsync { readCapped(process.inputStream, MAX_OUTPUT_BYTES) }
            val errF = CompletableFuture.supplyAsync { readCapped(process.errorStream, MAX_OUTPUT_BYTES) }
            CompletableFuture.runAsync { runCatching { process.outputStream.use { it.write(stdin.toByteArray(Charsets.UTF_8)) } } }
            val finished = process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
            if (!finished) {
                process.destroyForcibly()
                process.waitFor(2, TimeUnit.SECONDS)
            }
            val exitCode = if (finished) process.exitValue() else -1
            fun read(f: CompletableFuture<String>): String = runCatching { f.get(2, TimeUnit.SECONDS) }.getOrDefault("")
            ScriptResult(exitCode, read(outF), read(errF), !finished)
        }
}

/** \u63d2\u4ef6\u811a\u672c\u8f93\u51fa\u6700\u591a\u8fdb\u5185\u5b58\u8fd9\u4e48\u591a;\u518d\u591a\u7684\u4e22\u5f03(\u514d\u5f97\u4e00\u4e2a\u811a\u672c\u628a\u5185\u5b58\u5199\u7206)\u3002 */
private const val MAX_OUTPUT_BYTES = 1_000_000

/** \u8bfb [input] \u6700\u591a [maxBytes] \u5b57\u8282,\u5176\u4f59\u8bfb\u5b8c\u4e22\u5f03\u540e\u8fd4\u56de\u3002 */
internal fun readCapped(input: java.io.InputStream, maxBytes: Int): String {
    val out = java.io.ByteArrayOutputStream()
    val chunk = ByteArray(8192)
    var total = 0
    while (total < maxBytes) {
        val n = input.read(chunk, 0, minOf(chunk.size, maxBytes - total))
        if (n < 0) break
        out.write(chunk, 0, n)
        total += n
    }
    while (input.read(chunk) >= 0) { /* drain the rest so the process isn't blocked on a full pipe */ }
    return String(out.toByteArray(), Charsets.UTF_8)
}
