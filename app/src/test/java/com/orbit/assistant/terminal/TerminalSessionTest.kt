package com.orbit.assistant.terminal

import com.orbit.assistant.core.cap.sandbox.SandboxShell
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit.SECONDS
import kotlin.concurrent.thread

class TerminalSessionTest {
    private class FakeShell : SandboxShell {
        private val toApp = PipedInputStream(64 * 1024)
        private val fromApp = PipedInputStream(64 * 1024)
        val writer = PipedOutputStream(toApp)
        private val appWriter = PipedOutputStream(fromApp)
        val appWritten: InputStream = fromApp
        override val input: OutputStream = appWriter
        override val output: InputStream = toApp
        override val exited = CompletableDeferred<Int>()
        override val revoked = MutableStateFlow(false)
        @Volatile var closed = false
        override fun close() {
            closed = true
            runCatching { writer.close() }
            runCatching { appWriter.close() }
            runCatching { toApp.close() }
            runCatching { fromApp.close() }
        }
    }

    @Test fun outputGoesToRingBufferAndStateTracksExit() = runBlocking {
        val shell = FakeShell()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val session = TerminalSession("c1", "one", network = false, shell = shell, scope = scope)
        try {
            shell.writer.write("hello\n".toByteArray()); shell.writer.flush()
            withTimeout(2_000) {
                while (!String(session.snapshot()).contains("hello")) Thread.sleep(10)
            }
            assertEquals("hello\n", String(session.snapshot()))

            val input = shell.appWritten
            session.write("ls -la")
            val got = ByteArray(16)
            val n = withTimeout(2_000) { input.read(got) }
            assertEquals("ls -la\n", String(got, 0, n))
            assertEquals("ls -la", session.history.last())

            shell.writer.close()
            shell.exited.complete(7)
            withTimeout(2_000) {
                while (session.phase.value != TerminalSession.Phase.Exited) Thread.sleep(10)
            }
            assertEquals(7, session.exitCode.value)
            withTimeout(2_000) {
                while (!shell.closed || shell.revoked.subscriptionCount.value != 0) delay(10)
            }
        } finally {
            session.close()
            scope.cancel()
        }
        assertTrue(shell.closed)
    }

    /** \u754c\u9762\u4e00\u65f6\u8ddf\u4e0d\u4e0a(\u4e3b\u7ebf\u7a0b\u5361\u4e00\u4e0b)\u65f6\u4e0d\u4e22\u5757:\u4e22\u6389\u7684\u5757\u4f1a\u8ba9\u5c4f\u4e0a\u7f3a\u4e00\u6bb5,\u8fd8\u53ef\u80fd\u5207\u65ad\u8f6c\u4e49\u5e8f\u5217\u6216\u534a\u4e2a\u5b57\u3002 */
    @Test fun aViewerThatFallsBehindStillGetsEveryChunk() = runBlocking {
        val shell = FakeShell()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val session = TerminalSession("c3", null, network = false, shell = shell, scope = scope)
        val seen = ByteArrayOutputStream()
        val subscribed = CompletableDeferred<Unit>()
        val holding = CompletableDeferred<Unit>()
        val resume = CompletableDeferred<Unit>()
        try {
            val viewer = scope.launch {
                session.output.onSubscription { subscribed.complete(Unit) }.collect { chunk ->
                    holding.complete(Unit)
                    resume.await()
                    synchronized(seen) { seen.write(chunk) }
                }
            }
            withTimeout(2_000) { subscribed.await() }
            // \u524d 66 \u884c\u4e00\u884c\u4e00\u5757\u5730\u5199:\u754c\u9762\u624b\u91cc 1 \u5757\u3001\u7f13\u51b2 64 \u5757,\u7b2c 66 \u5757\u8981\u4e48\u6324\u6389\u6700\u65e7\u7684,\u8981\u4e48\u8ba9\u8bfb\u8f93\u51fa\u7684\u4e00\u4fa7\u7b49\u7740\u3002
            // \u6bcf\u5757\u90fd\u662f\u5148\u8fdb\u73af\u5f62\u7f13\u51b2\u518d\u4ea4\u7ed9\u754c\u9762,\u6240\u4ee5\u4e24\u79cd\u5199\u6cd5\u4e0b\u8fd9 66 \u884c\u90fd\u7b49\u5f97\u5230;\u540e\u9762\u7684\u4e00\u6b21\u5199\u5b8c
            for (i in 1..66) {
                val line = "line-$i\n"
                shell.writer.write(line.toByteArray()); shell.writer.flush()
                withTimeout(2_000) { while (!String(session.snapshot()).endsWith(line)) delay(2) }
                // \u754c\u9762\u5148\u62ff\u5230\u7b2c 1 \u5757\u518d\u5199\u540e\u9762\u7684,\u7f13\u51b2\u624d\u662f\u4ece\u7b2c 2 \u5757\u5f00\u59cb\u88c5
                if (i == 1) withTimeout(2_000) { holding.await() }
            }
            shell.writer.write((67..100).joinToString("") { "line-$it\n" }.toByteArray()); shell.writer.flush()
            resume.complete(Unit)
            val all = (1..100).joinToString("") { "line-$it\n" }
            withTimeout(5_000) { while (String(session.snapshot()) != all) delay(10) }
            withTimeoutOrNull(2_000) { while (synchronized(seen) { seen.size() } < all.length) delay(10) }
            assertEquals(all, synchronized(seen) { seen.toString() })
            viewer.cancel()
        } finally {
            session.close()
            scope.cancel()
        }
    }

    /** \u8f93\u5165\u6ca1\u4eba\u8bfb(\u6c99\u7bb1\u90a3\u5934\u5728\u7b49\u754c\u9762)\u65f6,\u5199\u8f93\u5165\u4e5f\u4e0d\u80fd\u5361\u4f4f\u8c03\u7528\u65b9:\u6309\u952e\u884c\u662f\u5728\u4e3b\u7ebf\u7a0b\u4e0a\u5199\u7684\u3002 */
    @Test fun writingDoesNotBlockTheCallerWhenInputIsNotRead() = runBlocking {
        val shell = FakeShell()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val session = TerminalSession("c4", null, network = false, shell = shell, scope = scope)
        try {
            val caller = Thread { session.writeBytes(ByteArray(200_000)); session.writeBytes("\u001b[A".toByteArray()) }
            caller.start()
            caller.join(2_000)
            assertFalse("writeBytes waited for the shell to read its input", caller.isAlive)
        } finally {
            session.close()
            scope.cancel()
        }
    }

    @Test fun closingDoesNotWaitForShellCleanupOnTheCaller() {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val returned = CountDownLatch(1)
        val cleaned = CountDownLatch(1)
        val backing = FakeShell()
        val shell = object : SandboxShell by backing {
            override fun close() {
                entered.countDown()
                release.await(5, SECONDS)
                backing.close()
                cleaned.countDown()
            }
        }
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher())
        val session = TerminalSession("c5", null, network = false, shell = shell, scope = scope)
        val caller = thread(isDaemon = true) {
            session.close()
            returned.countDown()
        }
        try {
            assertTrue(entered.await(2, SECONDS))
            assertTrue("close waited for shell cleanup", returned.await(1, SECONDS))
            assertEquals(TerminalSession.Phase.Closed, session.phase.value)
        } finally {
            release.countDown()
            caller.join(2_000)
            scope.cancel()
            assertTrue(cleaned.await(2, SECONDS))
        }
    }

    @Test fun revocationWinsOverExit() = runBlocking {
        val shell = FakeShell()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val session = TerminalSession("c2", null, network = false, shell = shell, scope = scope)
        try {
            shell.revoked.value = true
            withTimeout(2_000) {
                while (session.phase.value != TerminalSession.Phase.Revoked) Thread.sleep(10)
            }
            assertEquals(TerminalSession.Phase.Revoked, session.phase.value)
        } finally {
            session.close()
            scope.cancel()
        }
    }

    @Test fun ringBufferKeepsTheNewestBytes() {
        val ring = TerminalRingBuffer(8)
        ring.append("abc".toByteArray())
        ring.append("defgh".toByteArray())
        assertEquals("abcdefgh", String(ring.snapshot()))
        assertEquals(0, ring.droppedBytes())
        ring.append("ijkl".toByteArray())
        assertEquals("efghijkl", String(ring.snapshot()))
        assertEquals(4, ring.droppedBytes())
        ring.append("0123456789".toByteArray())
        assertEquals("23456789", String(ring.snapshot()))
        assertEquals(6, ring.droppedBytes())
    }
}
