package com.orbit.assistant.calls.briefing

import com.orbit.assistant.calls.CallTaskBrief
import com.orbit.assistant.calls.VolcRealtimeConfig
import com.orbit.assistant.calls.VolcRealtimeCredentials
import com.orbit.assistant.calls.VolcRealtimeEvent
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class VoiceBriefingControllerTest {
    private class Connection : VoiceBriefingConnection {
        val input = Channel<VolcRealtimeEvent>(Channel.UNLIMITED)
        override val events = input.receiveAsFlow()
        var closeStarted = false
        var closed = false
        val allowClose = CompletableDeferred<Unit>()
        override fun send(bytes: ByteArray) = !closeStarted
        override fun greet() = true
        override suspend fun closeAndAwait() {
            closeStarted = true
            allowClose.await()
            closed = true
        }
        fun final(text: String) { input.trySend(VolcRealtimeEvent.UserTranscript(text, true)) }
    }
    private class Audio : VoiceBriefingAudio {
        var stopped = false
        var closed = false
        var interrupts = 0
        var onFailure: ((String) -> Unit)? = null
        override suspend fun start(
            scope: CoroutineScope,
            mayUseAudio: () -> Boolean,
            send: (ByteArray) -> Boolean,
            onFailure: (String) -> Unit,
        ) {
            this.onFailure = onFailure
            check(mayUseAudio())
        }
        fun loseFocus() { onFailure?.invoke("\u97f3\u9891\u7126\u70b9\u5df2\u5931\u53bb\uff0c\u672a\u62e8\u53f7") }
        override fun enqueue(pcm: ByteArray) = Unit
        override fun interrupt(): Long { interrupts++; return 0L }
        override fun stopImmediately() { stopped = true }
        override suspend fun close() { closed = true }
    }
    private val credentials = VolcRealtimeCredentials(apiKey = "fake-test-only")

    @Test fun `cancel before scheduled session body releases operation and permits retry`() = runTest {
        val connection = Connection().also { it.allowClose.complete(Unit) }
        var connects = 0
        val controller = VoiceBriefingController(this, { _, _ -> connects++; connection }, { Audio() }, { true })
        assertTrue(controller.start("target", credentials, VolcRealtimeConfig(), canContinue = { true }) {})
        controller.cancel()
        runCurrent()
        assertEquals(0, connects)
        assertEquals(VoiceBriefingActivity.IDLE, controller.state.value.activity)
        assertTrue(controller.start("target", credentials, VolcRealtimeConfig(), canContinue = { true }) {})
        runCurrent()
        assertEquals(1, connects)
        controller.cancel()
        runCurrent()
        assertTrue(connection.closed)
        assertEquals(VoiceBriefingActivity.IDLE, controller.state.value.activity)
    }

    @Test fun `owner scope canceled during noncancellable shutdown cannot authorize`() = runTest {
        val owner = Job(coroutineContext[Job])
        val ownerScope = CoroutineScope(coroutineContext + owner)
        val connection = Connection()
        var dials = 0
        val controller = VoiceBriefingController(ownerScope, { _, _ -> connection }, { Audio() }, { true })
        controller.start("target", credentials, VolcRealtimeConfig(), CallTaskBrief("\u95ee\u4ef7\u683c"), { true }) { dials++ }
        runCurrent()
        connection.final("\u6211\u8bf4\u5b8c\u4e86\uff0c\u4f60\u53bb\u6253")
        runCurrent()
        assertTrue(connection.closeStarted)
        owner.cancel()
        connection.allowClose.complete(Unit)
        runCurrent()
        assertTrue(connection.closed)
        assertEquals(0, dials)
        assertEquals(VoiceBriefingActivity.IDLE, controller.state.value.activity)
    }

    @Test fun `precall conversation strips phone tools even from a reused call config`() = runTest {
        val connection = Connection().also { it.allowClose.complete(Unit) }
        var actual: VolcRealtimeConfig? = null
        val controller = VoiceBriefingController(this, { _, config -> actual = config; connection }, { Audio() }, { true })
        controller.start("target", credentials, VolcRealtimeConfig(speaker = "custom-speaker", model = "custom-model", enablePhoneDtmf = true), canContinue = { true }) {}
        runCurrent()
        assertEquals(false, actual?.enablePhoneDtmf)
        assertEquals("custom-speaker", actual?.speaker)
        assertEquals("custom-model", actual?.model)
        controller.cancel()
        runCurrent()
    }

    @Test fun `authorization waits for audio and provider close and is delivered only once`() = runTest {
        val connection = Connection()
        val audio = Audio()
        val briefs = mutableListOf<CallTaskBrief>()
        val controller = VoiceBriefingController(this, { _, _ -> connection }, { audio }, { true })
        controller.start("target+sim", credentials, VolcRealtimeConfig(), canContinue = { true }) {
            assertTrue(audio.closed)
            assertTrue(connection.closed)
            briefs.add(it)
        }
        runCurrent()
        connection.final("\u95ee\u8425\u4e1a\u65f6\u95f4\uff0c\u4e0d\u8981\u9884\u7ea6")
        connection.final("\u6211\u8bf4\u5b8c\u4e86\uff0c\u4f60\u53bb\u6253")
        connection.final("\u6211\u8bf4\u5b8c\u4e86\uff0c\u4f60\u53bb\u6253")
        runCurrent()
        assertTrue(audio.closed)
        assertTrue(connection.closeStarted)
        assertTrue(briefs.isEmpty())
        connection.allowClose.complete(Unit)
        runCurrent()
        assertEquals(1, briefs.size)
        assertEquals("\u95ee\u8425\u4e1a\u65f6\u95f4\uff0c\u4e0d\u8981\u9884\u7ea6", briefs.single().context)
        assertEquals(VoiceBriefingActivity.AUTHORIZED, controller.state.value.activity)
    }

    @Test fun `empty recognition and ordinary pauses keep three owner turns until explicit authorization`() = runTest {
        val connection = Connection().also { it.allowClose.complete(Unit) }
        val audio = Audio()
        val briefs = mutableListOf<CallTaskBrief>()
        val controller = VoiceBriefingController(this, { _, _ -> connection }, { audio }, { true })
        controller.start("target", credentials, VolcRealtimeConfig(), canContinue = { true }) { briefs.add(it) }
        runCurrent()

        listOf("\u95ee\u660e\u5929\u7684\u8425\u4e1a\u65f6\u95f4", "\u6539\u6210\u540e\u5929", "\u53ea\u95ee\u6e05\u695a\uff0c\u4e0d\u8981\u9884\u7ea6").forEach { instruction ->
            connection.input.trySend(VolcRealtimeEvent.UserSpeaking)
            connection.final(instruction)
            connection.input.trySend(VolcRealtimeEvent.UserSpeechEnded)
            connection.input.trySend(VolcRealtimeEvent.UserTranscriptionEmpty)
            connection.input.trySend(VolcRealtimeEvent.InputAudioCommitted)
            connection.input.trySend(VolcRealtimeEvent.AssistantTranscript("\u6211\u5728\u542c\u3002"))
            connection.input.trySend(VolcRealtimeEvent.AssistantTextEnded)
            connection.input.trySend(VolcRealtimeEvent.AssistantAudioEnded)
            runCurrent()
            advanceTimeBy(2_000)
            runCurrent()
            assertEquals(VoiceBriefingActivity.LISTENING, controller.state.value.activity)
            assertFalse(audio.stopped)
            assertFalse(connection.closeStarted)
            assertTrue(briefs.isEmpty())
        }
        connection.final("\u6211\u8bf4\u5b8c\u4e86\uff0c\u4f60\u53bb\u6253")
        runCurrent()
        assertEquals(1, briefs.size)
        assertEquals("\u95ee\u660e\u5929\u7684\u8425\u4e1a\u65f6\u95f4\n\u6539\u6210\u540e\u5929\n\u53ea\u95ee\u6e05\u695a\uff0c\u4e0d\u8981\u9884\u7ea6", briefs.single().context)
        assertEquals(VoiceBriefingActivity.AUTHORIZED, controller.state.value.activity)
        assertTrue(audio.closed)
        assertTrue(connection.closed)
    }

    @Test fun `empty recognition after partial authorization closes without promoting or erasing it`() = runTest {
        val connection = Connection().also { it.allowClose.complete(Unit) }
        val audio = Audio()
        var dials = 0
        val controller = VoiceBriefingController(this, { _, _ -> connection }, { audio }, { true })
        controller.start("target", credentials, VolcRealtimeConfig(), CallTaskBrief("\u95ee\u4ef7\u683c"), { true }) { dials++ }
        runCurrent()
        connection.input.trySend(VolcRealtimeEvent.UserTranscript("\u6211\u8bf4\u5b8c\u4e86\uff0c\u4f60\u53bb\u6253", isFinal = false))
        connection.input.trySend(VolcRealtimeEvent.UserSpeechEnded)
        connection.input.trySend(VolcRealtimeEvent.UserTranscriptionEmpty)
        connection.final("\u6211\u8bf4\u5b8c\u4e86\uff0c\u4f60\u53bb\u6253")
        runCurrent()
        assertEquals(VoiceBriefingActivity.IDLE, controller.state.value.activity)
        assertEquals("\u6211\u8bf4\u5b8c\u4e86\uff0c\u4f60\u53bb\u6253", controller.state.value.ownerPartial)
        assertEquals("", controller.state.value.ownerTranscript)
        assertEquals(0, dials)
        assertEquals("\u8fd9\u53e5\u8bdd\u672a\u5b8c\u6574\u8bc6\u522b\uff0c\u672a\u62e8\u53f7\uff1b\u8bf7\u91cd\u65b0\u5b8c\u6574\u4ea4\u4ee3", controller.state.value.message)
        assertTrue(audio.closed)
        assertTrue(connection.closed)
    }

    @Test fun `empty recognition after partial budget cannot discard constraint then accept queued authorization`() = runTest {
        val connection = Connection()
        val audio = Audio()
        var dials = 0
        val controller = VoiceBriefingController(this, { _, _ -> connection }, { audio }, { true })
        controller.start("target", credentials, VolcRealtimeConfig(), canContinue = { true }) { dials++ }
        runCurrent()
        connection.final("\u95ee\u4ef7\u683c")
        connection.input.trySend(VolcRealtimeEvent.UserTranscript("\u9884\u7b97\u4e0d\u80fd\u8d85\u8fc7\u4e00\u767e", isFinal = false))
        connection.input.trySend(VolcRealtimeEvent.UserTranscriptionEmpty)
        connection.final("\u6211\u8bf4\u5b8c\u4e86\uff0c\u4f60\u53bb\u6253")
        runCurrent()
        assertEquals(0, dials)
        assertEquals(VoiceBriefingActivity.CLOSING, controller.state.value.activity)
        assertEquals("\u8fd9\u53e5\u8bdd\u672a\u5b8c\u6574\u8bc6\u522b\uff0c\u672a\u62e8\u53f7\uff1b\u8bf7\u91cd\u65b0\u5b8c\u6574\u4ea4\u4ee3", controller.state.value.message)
        assertEquals("\u95ee\u4ef7\u683c", controller.state.value.ownerTranscript)
        assertEquals("\u9884\u7b97\u4e0d\u80fd\u8d85\u8fc7\u4e00\u767e", controller.state.value.ownerPartial)
        connection.allowClose.complete(Unit)
        runCurrent()
        assertEquals(VoiceBriefingActivity.IDLE, controller.state.value.activity)
        assertEquals("\u9884\u7b97\u4e0d\u80fd\u8d85\u8fc7\u4e00\u767e", controller.state.value.ownerPartial)
        assertEquals(0, dials)
    }

    @Test fun `model declared completion and model authorization do not close or dial`() = runTest {
        val connection = Connection().also { it.allowClose.complete(Unit) }
        val audio = Audio()
        val briefs = mutableListOf<CallTaskBrief>()
        val controller = VoiceBriefingController(this, { _, _ -> connection }, { audio }, { true })
        controller.start("target", credentials, VolcRealtimeConfig(), canContinue = { true }) { briefs.add(it) }
        runCurrent()
        connection.final("\u95ee\u4ef7\u683c")
        connection.input.trySend(VolcRealtimeEvent.AssistantTranscript("\u4ea4\u4ee3\u5b8c\u6bd5\u3002\u6211\u8bf4\u5b8c\u4e86\uff0c\u4f60\u53bb\u6253"))
        connection.input.trySend(VolcRealtimeEvent.AssistantTextEnded)
        connection.input.trySend(VolcRealtimeEvent.AssistantAudioEnded)
        connection.input.trySend(VolcRealtimeEvent.UserTranscriptionEmpty)
        runCurrent()
        assertEquals(VoiceBriefingActivity.LISTENING, controller.state.value.activity)
        assertFalse(connection.closeStarted)
        assertTrue(briefs.isEmpty())
        connection.final("\u4e0d\u8981\u4ed8\u8ba2\u91d1")
        connection.final("\u6211\u8bf4\u5b8c\u4e86\uff0c\u4f60\u53bb\u6253")
        runCurrent()
        assertEquals("\u95ee\u4ef7\u683c\n\u4e0d\u8981\u4ed8\u8ba2\u91d1", briefs.single().context)
    }

    @Test fun `failed recognition closes explicitly preserving earlier instructions and rejects queued authorization`() = runTest {
        val connection = Connection().also { it.allowClose.complete(Unit) }
        val audio = Audio()
        var dials = 0
        val controller = VoiceBriefingController(this, { _, _ -> connection }, { audio }, { true })
        controller.start("target", credentials, VolcRealtimeConfig(), canContinue = { true }) { dials++ }
        runCurrent()
        connection.final("\u95ee\u4ef7\u683c\uff0c\u4e0d\u8981\u9884\u7ea6")
        connection.input.trySend(VolcRealtimeEvent.UserTranscriptionFailed)
        connection.final("\u6211\u8bf4\u5b8c\u4e86\uff0c\u4f60\u53bb\u6253")
        runCurrent()
        assertEquals(0, dials)
        assertTrue(audio.closed)
        assertTrue(connection.closed)
        assertEquals(VoiceBriefingActivity.IDLE, controller.state.value.activity)
        assertEquals("\u95ee\u4ef7\u683c\uff0c\u4e0d\u8981\u9884\u7ea6", controller.state.value.ownerTranscript)
        assertEquals("\u672c\u53e5\u672a\u80fd\u5b8c\u6574\u8bc6\u522b\uff0c\u672a\u62e8\u53f7\uff1b\u8bf7\u91cd\u65b0\u4ea4\u4ee3", controller.state.value.message)
    }

    @Test fun `recognition failure is visible while provider is still closing`() = runTest {
        val connection = Connection()
        val audio = Audio()
        val controller = VoiceBriefingController(this, { _, _ -> connection }, { audio }, { true })
        controller.start("target", credentials, VolcRealtimeConfig(), canContinue = { true }) { fail("must not authorize") }
        runCurrent()
        connection.final("\u95ee\u4ef7\u683c\uff0c\u4e0d\u8981\u9884\u7ea6")
        connection.input.trySend(VolcRealtimeEvent.UserTranscriptionFailed)
        runCurrent()
        assertTrue(connection.closeStarted)
        assertFalse(connection.closed)
        assertEquals(VoiceBriefingActivity.CLOSING, controller.state.value.activity)
        assertEquals("\u672c\u53e5\u672a\u80fd\u5b8c\u6574\u8bc6\u522b\uff0c\u672a\u62e8\u53f7\uff1b\u8bf7\u91cd\u65b0\u4ea4\u4ee3", controller.state.value.message)
        assertEquals("\u95ee\u4ef7\u683c\uff0c\u4e0d\u8981\u9884\u7ea6", controller.state.value.ownerTranscript)
        connection.allowClose.complete(Unit)
        runCurrent()
        assertEquals(VoiceBriefingActivity.IDLE, controller.state.value.activity)
    }

    @Test fun `incomplete and late finals cannot silently omit instructions then authorize`() = runTest {
        listOf(
            VolcRealtimeEvent.UserTranscript("\u9884\u7b97\u4e00\u767e", true, isCompleteFinal = false),
            VolcRealtimeEvent.UserTranscript("\u9884\u7b97\u4e00\u767e", true, isCurrentTurn = false),
        ).forEach { unsafeFinal ->
            val connection = Connection().also { it.allowClose.complete(Unit) }
            val audio = Audio()
            var dials = 0
            val controller = VoiceBriefingController(this, { _, _ -> connection }, { audio }, { true })
            controller.start("target", credentials, VolcRealtimeConfig(), canContinue = { true }) { dials++ }
            runCurrent()
            connection.final("\u95ee\u4ef7\u683c\uff0c\u4e0d\u8981\u9884\u7ea6")
            connection.input.trySend(unsafeFinal)
            connection.final("\u6211\u8bf4\u5b8c\u4e86\uff0c\u4f60\u53bb\u6253")
            runCurrent()
            assertEquals(0, dials)
            assertTrue(audio.closed)
            assertTrue(connection.closed)
            assertEquals(VoiceBriefingActivity.IDLE, controller.state.value.activity)
            assertEquals("\u95ee\u4ef7\u683c\uff0c\u4e0d\u8981\u9884\u7ea6", controller.state.value.ownerTranscript)
            assertTrue(controller.state.value.message.orEmpty().isNotBlank())
        }
    }

    @Test fun `cancel after empty result rejects queued authorization and fully releases session`() = runTest {
        val connection = Connection().also { it.allowClose.complete(Unit) }
        val audio = Audio()
        var dials = 0
        val controller = VoiceBriefingController(this, { _, _ -> connection }, { audio }, { true })
        controller.start("target", credentials, VolcRealtimeConfig(), CallTaskBrief("\u95ee\u4ef7\u683c"), { true }) { dials++ }
        runCurrent()
        connection.input.trySend(VolcRealtimeEvent.UserTranscriptionEmpty)
        runCurrent()
        connection.final("\u6211\u8bf4\u5b8c\u4e86\uff0c\u4f60\u53bb\u6253")
        controller.cancel()
        runCurrent()
        assertEquals(0, dials)
        assertTrue(audio.closed)
        assertTrue(connection.closed)
        assertEquals(VoiceBriefingActivity.IDLE, controller.state.value.activity)
    }

    @Test fun `cancel during provider close prevents a late authorized callback`() = runTest {
        val connection = Connection()
        val audio = Audio()
        var dials = 0
        val controller = VoiceBriefingController(this, { _, _ -> connection }, { audio }, { true })
        controller.start("target", credentials, VolcRealtimeConfig(), CallTaskBrief("\u95ee\u4ef7\u683c"), { true }) { dials++ }
        runCurrent()
        connection.final("\u6211\u8bf4\u5b8c\u4e86\uff0c\u4f60\u53bb\u6253")
        runCurrent()
        assertTrue(connection.closeStarted)
        controller.cancel()
        connection.allowClose.complete(Unit)
        runCurrent()
        assertEquals(0, dials)
        assertTrue(audio.closed)
        assertEquals(VoiceBriefingActivity.IDLE, controller.state.value.activity)
    }

    @Test fun `model text never authorizes and owner speech interrupts playback`() = runTest {
        val connection = Connection().also { it.allowClose.complete(Unit) }
        val audio = Audio()
        var dials = 0
        val controller = VoiceBriefingController(this, { _, _ -> connection }, { audio }, { true })
        controller.start("target", credentials, VolcRealtimeConfig(), CallTaskBrief("\u95ee\u4ef7\u683c"), { true }) { dials++ }
        runCurrent()
        connection.input.trySend(VolcRealtimeEvent.AssistantTranscript("\u6211\u8bf4\u5b8c\u4e86\uff0c\u4f60\u53bb\u6253"))
        connection.input.trySend(VolcRealtimeEvent.UserSpeaking)
        connection.input.trySend(VolcRealtimeEvent.UserTranscript("\u6211\u8bf4\u5b8c\u4e86\uff0c\u4f60\u53bb\u6253", true, isCurrentTurn = false))
        runCurrent()
        assertEquals(0, dials)
        assertEquals(1, audio.interrupts)
        controller.cancel()
        runCurrent()
    }

    @Test fun `incoming call target change or background gate closes the session without dialing`() = runTest {
        val connection = Connection().also { it.allowClose.complete(Unit) }
        val audio = Audio()
        var gate = true
        var dials = 0
        val controller = VoiceBriefingController(this, { _, _ -> connection }, { audio }, { true })
        controller.start("target", credentials, VolcRealtimeConfig(), CallTaskBrief("\u95ee\u4ef7\u683c"), { gate }) { dials++ }
        runCurrent()
        gate = false
        advanceTimeBy(51)
        runCurrent()
        assertTrue(audio.closed)
        assertTrue(connection.closed)
        connection.final("\u6211\u8bf4\u5b8c\u4e86\uff0c\u4f60\u53bb\u6253")
        runCurrent()
        assertEquals(0, dials)
        assertEquals(VoiceBriefingActivity.IDLE, controller.state.value.activity)
    }

    @Test fun `handoff gate is rechecked after provider finishes closing`() = runTest {
        val connection = Connection()
        val audio = Audio()
        var gate = true
        var dials = 0
        val controller = VoiceBriefingController(this, { _, _ -> connection }, { audio }, { true })
        controller.start("target", credentials, VolcRealtimeConfig(), CallTaskBrief("\u95ee\u4ef7\u683c"), { gate }) { dials++ }
        runCurrent()
        connection.final("\u6211\u8bf4\u5b8c\u4e86\uff0c\u4f60\u53bb\u6253")
        runCurrent()
        gate = false
        connection.allowClose.complete(Unit)
        runCurrent()
        assertEquals(0, dials)
    }

    @Test fun `session and close have fixed timeout and no reconnection`() = runTest {
        val connection = Connection()
        val audio = Audio()
        var connects = 0
        var dials = 0
        val controller = VoiceBriefingController(this, { _, _ -> connects++; connection }, { audio }, { true }, 500)
        controller.start("target", credentials, VolcRealtimeConfig(), CallTaskBrief("\u95ee\u4ef7\u683c"), { true }) { dials++ }
        runCurrent()
        advanceTimeBy(5_100)
        runCurrent()
        assertEquals(1, connects)
        assertEquals(0, dials)
        assertTrue(audio.closed)
        assertEquals(VoiceBriefingActivity.IDLE, controller.state.value.activity)
    }

    @Test fun `focus loss while waiting immediately closes provider and rejects queued authorization`() = runTest {
        val connection = Connection().also { it.allowClose.complete(Unit) }
        val audio = Audio()
        var dials = 0
        val controller = VoiceBriefingController(this, { _, _ -> connection }, { audio }, { true })
        controller.start("target", credentials, VolcRealtimeConfig(), CallTaskBrief("\u95ee\u4ef7\u683c"), { true }) { dials++ }
        runCurrent()
        assertEquals(VoiceBriefingActivity.LISTENING, controller.state.value.activity)
        // Queue a final but revoke audio before the collector processes it. Do not advance the
        // 50ms gate watcher: focus loss must cancel the collector without waiting for polling.
        connection.final("\u6211\u8bf4\u5b8c\u4e86\uff0c\u4f60\u53bb\u6253")
        audio.loseFocus()
        runCurrent()
        assertTrue(audio.closed)
        assertTrue(connection.closed)
        assertEquals(0, dials)
        assertEquals(VoiceBriefingActivity.IDLE, controller.state.value.activity)
        assertEquals("\u97f3\u9891\u7126\u70b9\u5df2\u5931\u53bb\uff0c\u672a\u62e8\u53f7", controller.state.value.message)
    }

    @Test fun `focus loss closes idle provider without another event or watcher tick`() = runTest {
        val connection = Connection().also { it.allowClose.complete(Unit) }
        val audio = Audio()
        val controller = VoiceBriefingController(this, { _, _ -> connection }, { audio }, { true })
        controller.start("target", credentials, VolcRealtimeConfig(), canContinue = { true }) { fail("must not authorize") }
        runCurrent()
        audio.loseFocus()
        runCurrent()
        assertTrue(connection.closed)
        assertTrue(audio.closed)
        assertEquals(VoiceBriefingActivity.IDLE, controller.state.value.activity)
    }

    @Test fun `focus loss during authorization cleanup revokes already finalized task`() = runTest {
        val connection = Connection()
        val audio = Audio()
        var dials = 0
        val controller = VoiceBriefingController(this, { _, _ -> connection }, { audio }, { true })
        controller.start("target", credentials, VolcRealtimeConfig(), CallTaskBrief("\u95ee\u4ef7\u683c"), { true }) { dials++ }
        runCurrent()
        connection.final("\u6211\u8bf4\u5b8c\u4e86\uff0c\u4f60\u53bb\u6253")
        runCurrent()
        assertTrue(connection.closeStarted)
        assertTrue(audio.closed)
        assertEquals(0, dials)
        audio.loseFocus()
        connection.allowClose.complete(Unit)
        runCurrent()
        assertEquals(0, dials)
        assertEquals(VoiceBriefingActivity.IDLE, controller.state.value.activity)
        assertEquals("\u97f3\u9891\u7126\u70b9\u5df2\u5931\u53bb\uff0c\u672a\u62e8\u53f7", controller.state.value.message)
    }
}
