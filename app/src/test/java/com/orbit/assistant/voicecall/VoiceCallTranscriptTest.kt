package com.orbit.assistant.voicecall

import com.orbit.assistant.chat.ConversationCall
import com.orbit.assistant.core.agent.Turn as ChatTurn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class VoiceCallTranscriptTest {

    private class Harness(conversationId: String? = "conv-9") {
        var now = 1_000L
        val appended = mutableListOf<Pair<String, ChatTurn>>()
        val recorded = mutableListOf<Pair<String, ConversationCall>>()
        val transcript = VoiceCallTranscript(
            conversationId = { conversationId },
            appendTurn = { id, turn -> appended += id to turn },
            nowMillis = { now },
            callId = "call-1",
            recordCall = { id, call -> recorded += id to call },
        )
    }

    @Test
    fun `\u805a\u5408\u95ee\u3001\u7b54\u3001\u65f6\u95f4`() {
        val h = Harness()
        h.transcript.onUser("\u660e\u5929\u5929\u6c14\u600e\u4e48\u6837")
        h.now = 2_000L
        h.transcript.onAssistant("\u660e\u5929\u6674\u5929")
        h.transcript.onAssistant("\u6700\u9ad8 25 \u5ea6")
        assertEquals(
            listOf(VoiceCallTranscript.Turn("\u660e\u5929\u5929\u6c14\u600e\u4e48\u6837", "\u660e\u5929\u6674\u5929\n\u6700\u9ad8 25 \u5ea6", 1_000L)),
            h.transcript.turns(),
        )
    }

    @Test
    fun `\u65b0\u4e00\u8f6e\u7528\u6237\u8bdd\u8bed\u95ed\u5408\u4e0a\u4e00\u8f6e`() {
        val h = Harness()
        h.transcript.onUser("\u7b2c\u4e00\u53e5")
        h.transcript.onAssistant("\u7b54\u4e00")
        h.now = 5_000L
        h.transcript.onUser("\u7b2c\u4e8c\u53e5")
        h.transcript.onAssistant("\u7b54\u4e8c")
        assertEquals(
            listOf(
                VoiceCallTranscript.Turn("\u7b2c\u4e00\u53e5", "\u7b54\u4e00", 1_000L),
                VoiceCallTranscript.Turn("\u7b2c\u4e8c\u53e5", "\u7b54\u4e8c", 5_000L),
            ),
            h.transcript.turns(),
        )
    }

    @Test
    fun `\u52a9\u624b\u5728\u7528\u6237\u5f00\u53e3\u524d\u8bf4\u7684\u8bdd\u805a\u6210\u7a7a\u95ee\u8f6e`() {
        val h = Harness()
        h.transcript.onAssistant("\u4f60\u597d\uff0c\u6211\u5728\u542c")
        assertEquals(listOf(VoiceCallTranscript.Turn("", "\u4f60\u597d\uff0c\u6211\u5728\u542c", 1_000L)), h.transcript.turns())
    }

    @Test
    fun `\u7a7a\u767d\u6587\u672c\u4e0d\u8fdb\u95e8`() {
        val h = Harness()
        h.transcript.onUser("")
        h.transcript.onAssistant("   ")
        assertTrue(h.transcript.turns().isEmpty())
    }

    @Test
    fun `\u7ed3\u675f\u5199\u56de\u53d1\u8d77\u4f1a\u8bdd——\u4e0e\u804a\u5929\u76f8\u540c\u7684\u5b58\u50a8\u5165\u53e3`() = runTest {
        val h = Harness()
        h.transcript.onUser("\u5e26\u732b\u53bb\u6253\u75ab\u82d7")
        h.transcript.onAssistant("\u597d\u7684\uff0c\u8bb0\u4e0b\u4e86")
        h.now = 3_000L
        h.transcript.onUser("\u987a\u4fbf\u4e70\u732b\u7cae")
        h.transcript.onAssistant("\u5df2\u52a0\u5165\u6e05\u5355")
        h.transcript.close()
        assertEquals(2, h.appended.size)
        val (id1, t1) = h.appended[0]
        assertEquals("conv-9", id1)
        assertEquals("\u5e26\u732b\u53bb\u6253\u75ab\u82d7", t1.userText)
        assertEquals("\u597d\u7684\uff0c\u8bb0\u4e0b\u4e86", t1.outcome)
        // \u901a\u8bdd\u91cc\u662f\u524d\u53f0\u5728\u56de\u8bdd:\u5199\u6210\u524d\u53f0\u7684\u4e00\u8f6e,\u53ea\u6d3e\u4e86\u5355\u6ca1\u56de\u8bdd\u7684\u90a3\u8f6e\u4e5f\u4e0d\u4f1a\u753b\u6210\u7a7a\u7684\u300c\u5b8c\u6210\u300d
        assertEquals(com.orbit.assistant.core.agent.DeskTurn.STATUS, t1.status)
        assertEquals(1_000L, t1.atMs)
        val (id2, t2) = h.appended[1]
        assertEquals("conv-9", id2)
        assertEquals("\u987a\u4fbf\u4e70\u732b\u7cae", t2.userText)
        assertEquals(3_000L, t2.atMs)
    }

    @Test
    fun `\u672b\u8f6e\u6709\u95ee\u65e0\u7b54\u4e0d\u5199\u6210\u7a7a outcome`() = runTest {
        val h = Harness()
        h.transcript.onUser("\u5e26\u732b\u53bb\u6253\u75ab\u82d7")
        h.transcript.onAssistant("\u597d\u7684\uff0c\u8bb0\u4e0b\u4e86")
        h.now = 3_000L
        h.transcript.onUser("\u987a\u4fbf\u4e70\u732b\u7cae") // \u901a\u8bdd\u5230\u8fd9\u5c31\u6302\u4e86,\u8fd9\u53e5\u6ca1\u7b49\u6765\u56de\u7b54
        h.transcript.close()
        assertEquals(1, h.appended.size)
        val (id, turn) = h.appended[0]
        assertEquals("conv-9", id)
        assertEquals("\u5e26\u732b\u53bb\u6253\u75ab\u82d7", turn.userText)
        assertEquals("\u597d\u7684\uff0c\u8bb0\u4e0b\u4e86", turn.outcome)
    }

    @Test
    fun `\u5168\u7a0b\u6709\u95ee\u65e0\u7b54\u4e00\u4e2a\u5b57\u4e5f\u4e0d\u5199`() = runTest {
        val h = Harness()
        h.transcript.onUser("\u5582\u5582\uff0c\u542c\u5f97\u5230\u5417")
        h.transcript.close()
        assertTrue(h.appended.isEmpty())
    }

    @Test
    fun `\u7a7a\u95ee\u8f6e\u4e0d\u5199\u56de`() = runTest {
        val h = Harness()
        h.transcript.onAssistant("\u4f60\u597d\uff0c\u6211\u5728\u542c")
        h.transcript.close()
        assertTrue(h.appended.isEmpty())
    }

    @Test
    fun `\u91cd\u590d\u7ed3\u675f\u4e0d\u91cd\u590d\u5199`() = runTest {
        val h = Harness()
        h.transcript.onUser("\u7b2c\u4e00\u53e5")
        h.transcript.onAssistant("\u7b54")
        h.transcript.close()
        h.transcript.close()
        assertEquals(1, h.appended.size)
    }

    @Test
    fun `\u6ca1\u6709\u53d1\u8d77\u4f1a\u8bdd\u65f6\u4e0d\u5199`() = runTest {
        val h = Harness(conversationId = null)
        h.transcript.onUser("\u7b2c\u4e00\u53e5")
        h.transcript.onAssistant("\u7b54")
        h.transcript.close()
        assertTrue(h.appended.isEmpty())
    }

    @Test
    fun `\u8c03\u7528\u65b9\u534f\u7a0b\u88ab\u53d6\u6d88\u65f6\u4ecd\u6279\u91cf\u5199\u5b8c`() = runTest {
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        val appended = mutableListOf<String>()
        val transcript = VoiceCallTranscript(
            conversationId = { "conv-9" },
            appendTurn = { _, turn ->
                appended += turn.userText
                if (appended.size == 1) scope.cancel() // \u5199\u5230\u4e00\u534a\u6574\u4e2a\u901a\u8bdd\u534f\u7a0b\u57df\u88ab\u64a4
                delay(1)
            },
            nowMillis = { 7L },
        )
        transcript.onUser("\u7b2c\u4e00\u53e5")
        transcript.onAssistant("\u7532")
        transcript.onUser("\u7b2c\u4e8c\u53e5")
        transcript.onAssistant("\u4e59")
        val job = scope.launch(start = CoroutineStart.UNDISPATCHED) { transcript.close() }
        advanceUntilIdle()
        job.join()
        assertEquals(listOf("\u7b2c\u4e00\u53e5", "\u7b2c\u4e8c\u53e5"), appended)
    }

    @Test
    fun `\u6d3e\u4e86\u4efb\u52a1\u7684\u8f6e\u6b21\u5e26\u4e0a\u4efb\u52a1\u7f16\u53f7\u5199\u56de,\u6ca1\u7b49\u6765\u56de\u7b54\u4e5f\u5199`() = runTest {
        val h = Harness()
        h.transcript.onTask("t0") // \u8fd8\u6ca1\u6709\u5f53\u8f6e:\u5ffd\u7565
        h.transcript.onUser("\u5e2e\u6211\u8ba2\u660e\u665a\u7684\u65e5\u6599")
        h.transcript.onTask("t1")
        h.transcript.onTask("t1")
        h.transcript.onUser("\u518d\u67e5\u4e00\u4e0b\u5929\u6c14")
        h.transcript.onTask("t2") // \u6d3e\u51fa\u53bb\u5c31\u6302\u4e86,\u8fd9\u53e5\u6ca1\u7b49\u6765\u56de\u7b54
        h.transcript.close()
        assertEquals(listOf(listOf("t1"), listOf("t2")), h.appended.map { it.second.deskTasks })
        assertEquals(listOf("\u5e2e\u6211\u8ba2\u660e\u665a\u7684\u65e5\u6599", "\u518d\u67e5\u4e00\u4e0b\u5929\u6c14"), h.appended.map { it.second.userText })
    }

    @Test
    fun `\u6bcf\u8f6e\u8bf4\u5b8c\u5c31\u5199,\u4e0d\u7b49\u6302\u65ad,\u6302\u65ad\u53ea\u8865\u6700\u540e\u4e00\u8f6e`() = runTest {
        val appended = mutableListOf<String>()
        val transcript = VoiceCallTranscript(
            conversationId = { "conv-9" },
            appendTurn = { _, turn -> appended += turn.userText + "=" + turn.outcome },
            nowMillis = { 7L },
            writeScope = this,
        )
        transcript.onUser("\u7b2c\u4e00\u53e5")
        transcript.onAssistant("\u7532")
        advanceUntilIdle()
        assertTrue("\u8fd8\u5728\u7b54\u7684\u8fd9\u4e00\u8f6e\u5148\u4e0d\u5199", appended.isEmpty())
        transcript.onUser("\u7b2c\u4e8c\u53e5") // \u7528\u6237\u5f00\u53e3\u8bf4\u4e0b\u4e00\u53e5:\u4e0a\u4e00\u8f6e\u8bf4\u5b8c\u4e86,\u9a6c\u4e0a\u5199
        advanceUntilIdle()
        assertEquals(listOf("\u7b2c\u4e00\u53e5=\u7532"), appended)
        transcript.onUser("\u7b2c\u4e09\u53e5") // \u7b2c\u4e8c\u53e5\u6ca1\u7b49\u6765\u56de\u7b54\u4e5f\u6ca1\u6d3e\u4efb\u52a1:\u4e0d\u5199
        transcript.onAssistant("\u4e19")
        advanceUntilIdle()
        assertEquals(listOf("\u7b2c\u4e00\u53e5=\u7532"), appended)
        transcript.close()
        assertEquals("\u6302\u65ad\u8865\u4e0a\u6700\u540e\u4e00\u8f6e,\u5df2\u5199\u8fc7\u7684\u4e0d\u91cd\u5199", listOf("\u7b2c\u4e00\u53e5=\u7532", "\u7b2c\u4e09\u53e5=\u4e19"), appended)
        transcript.close()
        assertEquals(2, appended.size)
    }

    @Test
    fun `\u5199\u8fdb\u4f1a\u8bdd\u7684\u6bcf\u4e00\u8f6e\u90fd\u5e26\u4e0a\u8fd9\u4e00\u901a\u7684\u7f16\u53f7`() = runTest {
        val h = Harness()
        h.transcript.onUser("\u51e0\u70b9\u4e86")
        h.transcript.onAssistant("\u4e5d\u70b9")
        h.transcript.close()
        assertEquals(listOf("call-1"), h.appended.map { it.second.callId })
    }

    @Test
    fun `\u63a5\u901a\u8bb0\u4e00\u6761\u6ca1\u7ed3\u675f\u7684\u901a\u8bdd,\u6302\u65ad\u8865\u4e0a\u7ed3\u675f\u3001\u539f\u56e0\u548c\u8bf4\u6ca1\u8bf4\u8bdd`() = runTest {
        val recorded = mutableListOf<ConversationCall>()
        var now = 5_000L
        val transcript = VoiceCallTranscript(
            conversationId = { "conv-9" },
            appendTurn = { _, _ -> },
            nowMillis = { now },
            writeScope = this,
            callId = "call-1",
            recordCall = { _, call -> recorded += call },
        )
        transcript.onConnected(4_000L)
        transcript.onConnected(4_500L) // \u91cd\u8fde\u518d\u63a5\u901a:\u4e0d\u6539\u63a5\u901a\u65f6\u523b,\u4e0d\u518d\u8bb0
        advanceUntilIdle()
        assertEquals(listOf(ConversationCall("call-1", 4_000L)), recorded)
        transcript.onUser("\u660e\u5929\u5929\u6c14")
        transcript.onAssistant("\u6674")
        now = 9_000L
        transcript.close(ConversationCall.END_IDLE)
        assertEquals(ConversationCall("call-1", 4_000L, 9_000L, ConversationCall.END_IDLE, spoke = true), recorded.last())
        assertEquals(2, recorded.size)
    }

    @Test
    fun `\u4e00\u53e5\u8bdd\u6ca1\u8bf4\u7684\u901a\u8bdd\u4e5f\u8bb0,\u6807\u6210\u6ca1\u8bf4\u8bdd`() = runTest {
        val h = Harness()
        h.transcript.onConnected(500L)
        h.transcript.onUser("\u5582") // \u6ca1\u7b49\u6765\u56de\u7b54:\u4e0d\u7b97\u8bf4\u4e0a\u8bdd
        h.transcript.close()
        val call = h.recorded.single().second
        assertFalse(call.spoke)
        assertEquals(500L, call.startMs)
        assertEquals(ConversationCall.END_HANGUP, call.endReason)
        assertTrue(h.appended.isEmpty())
    }

    @Test
    fun `\u6ca1\u63a5\u901a\u7684\u4e0d\u8bb0\u901a\u8bdd`() = runTest {
        val h = Harness()
        h.transcript.close()
        assertTrue(h.recorded.isEmpty())
    }
}
