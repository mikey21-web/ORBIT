package com.orbit.assistant.frontdesk

import com.orbit.assistant.task.SteerNote
import com.orbit.assistant.task.SteerState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * \u524d\u53f0\u7ed9\u5b50\u4efb\u52a1\u8865\u8bdd\u8d70\u672c\u673a\u63d2\u8bdd([com.orbit.assistant.task.TaskRun.steer]),\u4e0d\u8d70\u8fdc\u7a0b\u8ffd\u52a0:
 * \u8fdc\u7a0b\u8ffd\u52a0\u8981\u6c42\u4efb\u52a1\u5e26 MCP \u5916\u90e8\u7f16\u53f7,\u524d\u53f0\u6d3e\u51fa\u7684\u5b50\u4efb\u52a1\u6ca1\u6709,\u8d70\u90a3\u6761\u6c38\u8fdc\u8865\u4e0d\u8fdb\u53bb\u3002
 * \u771f\u7684 TaskRun \u8981\u8dd1\u7740\u7684\u4efb\u52a1\u670d\u52a1\u624d\u80fd\u5efa,JVM \u6d4b\u8bd5\u5efa\u4e0d\u4e86,\u8fd9\u91cc\u6309 TaskRun.steer \u8bb0\u4e0b\u7684\u53bb\u5411\u5224\u65ad\u6536\u6ca1\u6536\u4e0b\u3002
 */
class DeskSteerTest {
    private class Steers(private val outcome: SteerState) {
        val notes = mutableListOf<SteerNote>()
        fun steer(text: String, id: String) { notes += SteerNote(id, text, outcome) }
    }

    @Test fun receivedByInboxIsAccepted() {
        val run = Steers(SteerState.Received)
        assertTrue(steerLocally("\u987a\u4fbf\u770b\u660e\u5929", run::steer) { run.notes })
        assertEquals("\u987a\u4fbf\u770b\u660e\u5929", run.notes.single().text)
    }

    @Test fun deferredToNextIsAccepted() {
        val run = Steers(SteerState.Next)
        assertTrue(steerLocally("\u987a\u4fbf\u770b\u660e\u5929", run::steer) { run.notes })
    }

    @Test fun cancelledBecauseStoppedIsRefused() {
        val run = Steers(SteerState.Cancelled)
        assertFalse(steerLocally("\u987a\u4fbf\u770b\u660e\u5929", run::steer) { run.notes })
    }

    @Test fun missingNoteIsRefused() {
        assertFalse(steerLocally("\u987a\u4fbf\u770b\u660e\u5929", { _, _ -> }) { emptyList() })
    }
}
