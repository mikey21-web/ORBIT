package com.orbit.assistant.voice

import com.orbit.assistant.core.model.ModelError
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** \u8fb9\u8bf4\u8fb9\u8f6c\u7684\u4f1a\u8bdd:\u6309\u4f4f\u65f6\u4e0a\u4f20\u3001\u6536\u7ed3\u679c,\u677e\u5f00\u540e\u6536\u5c3e,\u53ea\u5728\u670d\u52a1\u7aef\u8bf4\u7ed3\u675f\u65f6\u7ed9 Final\u3002\u7528\u81ea\u5efa Fun-ASR \u7684\u534f\u8bae\u8dd1\u3002 */
class LiveSpeechTest {
    private class Capture(private val starts: Boolean = true) : StreamingRecorder {
        override val level = MutableStateFlow(0f)
        override val chunks = Channel<ShortArray>(100)
        var cancelled = false
        override fun start() = starts
        override fun stop(): ShortArray { chunks.close(); return shortArrayOf() }
        override fun cancel() { cancelled = true; chunks.cancel() }
    }

    private sealed interface Out {
        data class Text(val text: String) : Out
        class Audio(val pcm: ByteArray) : Out
    }

    private class Socket : LiveAsrSocket {
        override val incoming = Channel<String>(32)
        val sent = Channel<Out>(64)
        var closed = false
        override fun sendText(text: String) { check(sent.trySend(Out.Text(text)).isSuccess) }
        override fun sendAudio(pcm: ByteArray) { check(sent.trySend(Out.Audio(pcm)).isSuccess) }
        override fun close() { closed = true; incoming.cancel() }
    }

    private fun test(block: suspend CoroutineScope.() -> Unit) = runBlocking { withTimeout(5_000) { block() } }

    private fun CoroutineScope.collect(session: SpeechSession): Channel<SpeechEvent> = Channel<SpeechEvent>(32).also { output ->
        launch { session.events.filter { it !is SpeechEvent.Level }.collect { output.send(it) }; output.close() }
    }

    private suspend fun Socket.text() = (sent.receive() as Out.Text).text
    private suspend fun Socket.audio() = (sent.receive() as Out.Audio).pcm

    @Test fun uploadsWhileHeldAndGivesFinalOnlyAfterStopped() = test {
        val capture = Capture(); val socket = Socket()
        val session = LiveSpeech(capture, FunAsrProtocol(), { socket }, this)
        val events = collect(session)
        assertTrue(session.live)
        // \u8fb9\u8bf4\u8fb9\u4f20:\u6309\u4f4f\u591a\u4e45\u90fd\u884c
        assertTrue(session.unlimited)
        assertEquals("START", socket.text())
        // \u670d\u52a1\u7aef\u786e\u8ba4\u524d\u5f55\u5230\u7684\u97f3\u9891\u5148\u7559\u7740
        repeat(2) { capture.chunks.send(ShortArray(800) { 7 }) }
        yield()
        assertTrue(socket.sent.tryReceive().isFailure)
        socket.incoming.send("""{"event": "started"}""")
        val first = socket.audio()
        assertEquals(LiveSpeech.PACKET_SAMPLES * 2, first.size)
        assertEquals(7.toByte(), first[0]); assertEquals(0.toByte(), first[1]) // \u5c0f\u7aef
        socket.incoming.send("""{"sentences": [], "partial": "\u4f60\u597d", "is_final": false}""")
        assertEquals(SpeechEvent.Partial("", "\u4f60\u597d"), events.receive())
        // \u4e00\u6837\u7684\u5feb\u7167\u4e0d\u91cd\u590d\u53d1
        socket.incoming.send("""{"sentences": [], "partial": "\u4f60\u597d", "is_final": false}""")
        socket.incoming.send("""{"sentences": [{"text": "\u4f60\u597d\u3002"}], "partial": "\u6253\u5f00", "is_final": false}""")
        assertEquals(SpeechEvent.Partial("\u4f60\u597d\u3002", "\u6253\u5f00"), events.receive())
        capture.chunks.send(shortArrayOf(1, 2, 3))
        session.release(); session.release()
        assertEquals(SpeechEvent.Converting, events.receive())
        // \u4e0d\u8db3\u4e00\u5305\u7684\u5c3e\u5df4\u7167\u6837\u9001\u51fa\u53bb,\u7136\u540e\u662f\u6536\u5c3e\u6d88\u606f
        assertArrayEquals(byteArrayOf(1, 0, 2, 0, 3, 0), socket.audio())
        assertEquals("STOP", socket.text())
        socket.incoming.send("""{"sentences": [{"text": "\u4f60\u597d\u3002"}, {"text": "\u6253\u5f00\u5fae\u4fe1\u3002"}], "partial": "", "is_final": true}""")
        assertEquals(SpeechEvent.Partial("\u4f60\u597d\u3002\u6253\u5f00\u5fae\u4fe1\u3002", ""), events.receive())
        assertTrue(events.tryReceive().isFailure) // \u7ec8\u7ed3\u679c\u5230\u4e86\u8fd8\u8981\u7b49 stopped
        socket.incoming.send("""{"event": "stopped"}""")
        assertEquals(SpeechEvent.Final("\u4f60\u597d\u3002\u6253\u5f00\u5fae\u4fe1\u3002"), events.receive())
        assertTrue(events.receiveCatching().isClosed)
        yield()
        assertTrue(socket.closed); assertTrue(capture.cancelled)
    }

    // \u65ad\u5f00\u4f46\u6ca1\u7b49\u5230\u7ed3\u675f:\u5931\u8d25,\u4e0d\u628a\u6ca1\u6536\u5b8c\u7684\u4e2d\u95f4\u7ed3\u679c\u5f53\u6700\u7ec8\u6587\u5b57(\u4ea4\u51fa\u53bb\u7684\u5b57\u4f1a\u53d1\u7ed9\u6a21\u578b)
    @Test fun disconnectBeforeEndFails() = test {
        val capture = Capture(); val socket = Socket()
        val session = LiveSpeech(capture, FunAsrProtocol(), { socket }, this)
        val events = collect(session)
        socket.text(); socket.incoming.send("""{"event": "started"}""")
        socket.incoming.send("""{"sentences": [], "partial": "\u4e00\u534a", "is_final": false}""")
        assertEquals(SpeechEvent.Partial("", "\u4e00\u534a"), events.receive())
        socket.incoming.close()
        assertEquals(SpeechEvent.Failed(SpeechFailure.Network), events.receive())
    }

    @Test fun finalWaitTimesOut() = test {
        val capture = Capture(); val socket = Socket()
        val session = LiveSpeech(capture, FunAsrProtocol(), { socket }, this, finalTimeoutMs = 30)
        val events = collect(session)
        socket.text(); socket.incoming.send("""{"event": "started"}""")
        session.release()
        assertEquals(SpeechEvent.Converting, events.receive())
        assertEquals("STOP", socket.text())
        assertEquals(SpeechEvent.Failed(SpeechFailure.Network), events.receive())
        yield()
        assertTrue(socket.closed)
    }

    @Test fun serviceErrorsAndAuthAreReported() = test {
        val socket = Socket()
        val session = LiveSpeech(Capture(), BailianProtocol("fun-asr-realtime"), { socket }, this)
        val events = collect(session)
        socket.text()
        socket.incoming.send("""{"header":{"event":"task-failed","error_code":"InvalidApiKey","error_message":"x"},"payload":{}}""")
        val failed = events.receive() as SpeechEvent.Failed
        assertTrue((failed.why as SpeechFailure.Provider).error is ModelError.Auth)

        val handshake = LiveSpeech(Capture(), FunAsrProtocol(), { throw ModelError.Auth() }, this)
        val second = collect(handshake).receive() as SpeechEvent.Failed
        assertTrue((second.why as SpeechFailure.Provider).error is ModelError.Auth)
    }

    @Test fun micThatDoesNotStartFailsAtOnce() = test {
        val events = collect(LiveSpeech(Capture(starts = false), FunAsrProtocol(), { error("not called") }, this))
        assertEquals(SpeechEvent.Failed(SpeechFailure.MicUnavailable), events.receive())
    }

    @Test fun cancelDropsLateResults() = test {
        val capture = Capture(); val socket = Socket(); val ready = CompletableDeferred<Unit>()
        val session = LiveSpeech(capture, FunAsrProtocol(), { ready.await(); socket }, this)
        val events = collect(session)
        session.cancel(); session.cancel()
        ready.complete(Unit)
        assertTrue(events.receiveCatching().isClosed)
        assertTrue(capture.cancelled)
    }

    @Test fun bailianPacketsArePacedAndFunAsrIsNot() {
        assertEquals(50L, BailianProtocol("fun-asr-realtime").packetGapMs)
        assertEquals(0L, FunAsrProtocol().packetGapMs)
    }

    @Test fun probePassesOnStartAndSendsClosing() = test {
        val socket = Socket()
        val done = launch { probeLiveAsr(FunAsrProtocol(), { socket }) }
        assertEquals("START", socket.text())
        socket.incoming.send("""{"event": "started"}""")
        assertEquals("STOP", socket.text())
        done.join()
        assertTrue(socket.closed)
    }

    @Test fun probeReportsRefusalAndEarlyClose() {
        runBlocking {
            val refused = Socket()
            refused.incoming.send("""{"header":{"event":"task-failed","error_code":"Arrearage"},"payload":{}}""")
            val e = runCatching { probeLiveAsr(BailianProtocol("fun-asr-realtime"), { refused }) }.exceptionOrNull()
            assertTrue((e as LiveAsrError).auth)
            val closed = Socket().also { it.incoming.close() }
            assertTrue(runCatching { probeLiveAsr(FunAsrProtocol(), { closed }) }.exceptionOrNull() is IOException)
        }
        assertThrows(Exception::class.java) { runBlocking { probeLiveAsr(FunAsrProtocol(), { Socket() }, timeoutMs = 20) } }
    }

    @Test fun joinAddsSpacesOnlyBetweenLatinWords() {
        assertEquals("\u4f60\u597d\u4e16\u754c", joinAsr(listOf("\u4f60\u597d", "\u4e16\u754c")))
        assertEquals("hello world", joinAsr(listOf("hello", "", "world")))
        assertEquals("hello.World", joinAsr(listOf("hello.", "World")))
        assertEquals("", joinAsr(emptyList()))
    }
}
