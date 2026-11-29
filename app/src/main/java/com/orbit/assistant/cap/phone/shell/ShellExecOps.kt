package com.orbit.assistant.cap.phone.shell

import android.os.Bundle
import android.util.Log
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import com.orbit.assistant.cap.phone.shell.ShellService.Companion.TAG
import com.orbit.assistant.cap.phone.shell.ShellService.Companion.CMD_TIMEOUT_S
import com.orbit.assistant.cap.phone.shell.ShellService.Companion.COMMAND_OUTPUT_MAX
import com.orbit.assistant.cap.phone.shell.ShellService.Companion.READER_JOIN_MS

// \u52a9\u624b\u670d\u52a1:\u6267\u884c\u547d\u4ee4\u4e0e\u89e3\u9501
internal fun ShellService.commandResult(code: Int, output: String) = Bundle().apply { putInt("exitCode", code); putString("output", output) }

/** \u4ee5 shell \u8eab\u4efd\u8dd1 `sh -c`,\u5408\u5e76\u8f93\u51fa,\u9650\u65f6\u9650\u957f;[displayId] \u4e0d\u4e3a\u7a7a\u65f6\u653e\u8fdb ORBIT_DISPLAY_ID\u3002 */
internal fun ShellService.exec(command: String, displayId: Int?): Bundle {
    fun result(code: Int, output: String) = commandResult(code, output)
    if (command.isBlank() || command.length > 4_000) return result(-1, "Invalid command length.")
    val process = try {
        ProcessBuilder("/system/bin/sh", "-c", command).redirectErrorStream(true)
            .apply { if (displayId != null) environment()["ORBIT_DISPLAY_ID"] = displayId.toString() }.start()
    } catch (t: Throwable) {
        return result(-1, t.message ?: "Command could not start.")
    }
    val bytes = ByteArrayOutputStream()
    val reader = Thread {
        runCatching {
            process.inputStream.use { input ->
                val buffer = ByteArray(4096)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    if (bytes.size() < COMMAND_OUTPUT_MAX) bytes.write(buffer, 0, minOf(count, COMMAND_OUTPUT_MAX - bytes.size()))
                }
            }
        }
    }.apply { isDaemon = true; start() }
    val finished = process.waitFor(CMD_TIMEOUT_S, TimeUnit.SECONDS)
    if (!finished) process.destroyForcibly()
    reader.join(READER_JOIN_MS)
    val output = bytes.toString(Charsets.UTF_8.name()) + if (bytes.size() >= COMMAND_OUTPUT_MAX) "\n[output truncated]" else ""
    return result(if (finished) process.exitValue() else -1, output)
}

internal fun ShellService.exec(vararg cmd: String): Int = sh(*cmd).first

/**
 * \u8dd1\u4e00\u6761 shell \u547d\u4ee4,\u8fd4\u56de (\u9000\u51fa\u7801, \u8f93\u51fa);\u8d85\u65f6\u8fd4\u56de -1\u3002
 * \u8f93\u51fa\u5728\u5355\u72ec\u7ebf\u7a0b\u91cc\u8bfb,\u5361\u4f4f\u7684\u547d\u4ee4\u4e0d\u4f1a\u628a binder \u7ebf\u7a0b\u6c38\u8fdc\u5835\u4f4f\u3002
 */
internal fun ShellService.sh(vararg cmd: String): Pair<Int, String> {
    val p = try {
        ProcessBuilder(*cmd).redirectErrorStream(true).start()
    } catch (t: Throwable) {
        Log.w(TAG, "exec ${cmd.joinToString(" ")} failed", t)
        return -1 to ""
    }
    val output = AtomicReference("")
    val reader = Thread { output.set(runCatching { p.inputStream.bufferedReader().readText() }.getOrDefault("")) }
        .apply { isDaemon = true; start() }
    if (!p.waitFor(CMD_TIMEOUT_S, TimeUnit.SECONDS)) {
        p.destroyForcibly()
        Log.w(TAG, "exec ${cmd.joinToString(" ")} timed out")
        return -1 to ""
    }
    reader.join(READER_JOIN_MS)
    return p.exitValue() to output.get()
}
