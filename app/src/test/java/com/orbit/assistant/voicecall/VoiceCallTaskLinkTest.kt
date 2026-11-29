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

    @Test fun `inProgressOpensCurrentlyRunningRun`() {
        assertEquals("run-3", VoiceCallTaskLink.runFor(DeskTaskPhase.Running, "run-3") { saved })
        assertEquals("run-3", VoiceCallTaskLink.runFor(DeskTaskPhase.NeedsYou, "run-3") { saved })
    }

    @Test fun `inProgressWithoutRunDoesNotBorrowPreviousOne`() {
        assertNull(VoiceCallTaskLink.runFor(DeskTaskPhase.Running, null) { saved })
    }

    @Test fun `queuedRunHasNotStartedFallsBackToConversation`() {
        assertNull(VoiceCallTaskLink.runFor(DeskTaskPhase.Queued, "run-3") { saved })
    }

    @Test fun `finishedOpensMostRecentRunInConversation`() {
        assertEquals("run-2", VoiceCallTaskLink.runFor(DeskTaskPhase.Done, null) { saved })
        assertEquals("run-2", VoiceCallTaskLink.runFor(DeskTaskPhase.Failed, null) { saved })
        assertEquals("run-3", VoiceCallTaskLink.runFor(DeskTaskPhase.Cancelled, "run-3") { error("\u5728\u8dd1\u7684\u90a3\u6b21\u8fd8\u5728,\u4e0d\u7528\u8bfb\u5b58\u50a8") })
        assertNull(VoiceCallTaskLink.runFor(DeskTaskPhase.Done, null) { emptyList() })
    }
}
