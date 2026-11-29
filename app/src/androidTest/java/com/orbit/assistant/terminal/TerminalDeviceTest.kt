package com.orbit.assistant.terminal

import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.orbit.assistant.OrbitApp
import com.orbit.assistant.cap.sandbox.AndroidSandbox
import com.orbit.assistant.cap.sandbox.SandboxState
import com.orbit.assistant.core.cap.sandbox.SandboxStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * \u771f\u673a spike:\u786e\u8ba4 PRoot \u91cc\u7684 pty \u80fd\u7528(\u7528\u6237\u7ec8\u7aef\u7684 P0 \u95e8\u69db)\u3002
 * \u9700\u8981 arm64 \u8bbe\u5907\u3001\u5df2\u88c5\u597d\u8fd0\u884c\u73af\u5883;\u5176\u4ed6\u8bbe\u5907\u4e0a\u81ea\u52a8\u8df3\u8fc7\u3002
 */
@RunWith(AndroidJUnit4::class)
class TerminalDeviceTest {
    private val app: OrbitApp get() = ApplicationProvider.getApplicationContext()
    private val output = StringBuilder()
    private var shell: com.orbit.assistant.core.cap.sandbox.SandboxShell? = null

    @Before
    fun setUp() {
        val ready = runBlocking {
            val sandbox = AndroidSandbox(app, SandboxState.get(app))
            sandbox.awaitReady(120_000)
        }
        assumeTrue("sandbox must be ready", ready is SandboxStatus.Ready)
    }

    @After
    fun tearDown() {
        runCatching { shell?.close() }
    }

    @Test
    fun ptyShellBasicsAndCtrlC() { runBlocking {
        val sandbox = AndroidSandbox(app, SandboxState.get(app))
        val s = sandbox.openShell("terminal-device-test-${System.currentTimeMillis()}", 80, 24)
        shell = s
        val reader = launch(Dispatchers.IO) {
            runCatching {
                s.output.bufferedReader().useLines { lines ->
                    lines.forEach { line -> synchronized(output) { output.append(line).append('\n') } }
                }
            }
        }
        try {
            send(s, "tty\n")
            await("/dev/pts/")
            send(s, "stty size\n")
            await("24 80")
            send(s, "echo MARK_$((1+1))\n")
            await("MARK_2")

            s.resize(100, 40)
            delay(500)
            send(s, "stty size\n")
            await("40 100")

            send(s, "sleep 30\n")
            delay(1_000)
            s.input.write(byteArrayOf(3)) // Ctrl+C
            s.input.flush()
            delay(500)
            send(s, "echo AFTER_$((2+2))\n")
            await("AFTER_4", 8_000)
            Log.i("TerminalDeviceTest", output.toString())
        } finally {
            runCatching { s.close() }
            reader.cancel()
        }
    }
}

    private fun send(s: com.orbit.assistant.core.cap.sandbox.SandboxShell, text: String) {
        s.input.write(text.toByteArray())
        s.input.flush()
    }

    private suspend fun await(needle: String, ms: Long = 10_000) {
        withTimeout(ms) {
            while (true) {
                if (synchronized(output) { output.contains(needle) }) return@withTimeout
                delay(50)
            }
        }
        assertTrue("missing $needle in:\n$output", synchronized(output) { output.contains(needle) })
    }
}
