package com.orbit.assistant.voicecall

import com.orbit.assistant.core.agent.Turn as ChatTurn
import com.orbit.assistant.core.frontdesk.DeskTaskPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoiceCallTaskLinkTest {
    private val saved = listOf(
        ChatTurn("\u5f00\u8bbe\u7f6e", "\u5f00\u597d\u4e86", "succeeded", runId = "run-1"),
        ChatTurn("\u518d\u770b\u4e0b\u84dd\u7259", "\u770b\u4e86", "succeeded", runId = "run-2"),
        ChatTurn("\u8c22\u8c22", "", "desk"),
    )

    @Test fun `\u5728\u529e\u7684\u6253\u5f00\u6b63\u5728\u8dd1\u7684\u90a3\u6b21`() {
        assertEquals("run-3", VoiceCallTaskLink.runFor(DeskTaskPhase.Running, "run-3") { saved })
        assertEquals("run-3", VoiceCallTaskLink.runFor(DeskTaskPhase.NeedsYou, "run-3") { saved })
    }

    @Test fun `\u5728\u529e\u5374\u8fd8\u6ca1\u8d77\u8fd0\u884c\u65f6\u4e0d\u62ff\u4e0a\u4e00\u6b21\u7684\u5192\u5145`() {
        assertNull(VoiceCallTaskLink.runFor(DeskTaskPhase.Running, null) { saved })
    }

    @Test fun `\u6392\u961f\u7684\u8fd8\u6ca1\u5f00\u8dd1,\u9000\u56de\u4f1a\u8bdd`() {
        assertNull(VoiceCallTaskLink.runFor(DeskTaskPhase.Queued, "run-3") { saved })
    }

    @Test fun `\u529e\u5b8c\u7684\u6253\u5f00\u4f1a\u8bdd\u91cc\u6700\u8fd1\u4e00\u6b21\u8fd0\u884c`() {
        assertEquals("run-2", VoiceCallTaskLink.runFor(DeskTaskPhase.Done, null) { saved })
        assertEquals("run-2", VoiceCallTaskLink.runFor(DeskTaskPhase.Failed, null) { saved })
        assertEquals("run-3", VoiceCallTaskLink.runFor(DeskTaskPhase.Cancelled, "run-3") { error("\u5728\u8dd1\u7684\u90a3\u6b21\u8fd8\u5728,\u4e0d\u7528\u8bfb\u5b58\u50a8") })
        assertNull(VoiceCallTaskLink.runFor(DeskTaskPhase.Done, null) { emptyList() })
    }
}
