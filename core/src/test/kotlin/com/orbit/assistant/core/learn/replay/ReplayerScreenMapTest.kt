package com.orbit.assistant.core.learn.replay

import com.orbit.assistant.core.action.ActionExecutor
import com.orbit.assistant.core.action.ActionRecorder
import com.orbit.assistant.core.safety.gate.ConfirmationGate
import com.orbit.assistant.core.safety.guard.OperationGuards
import com.orbit.assistant.core.run.record.RunSink
import com.orbit.assistant.core.screen.map.ScreenGraph
import com.orbit.assistant.core.screen.map.ScreenNode
import com.orbit.assistant.core.screen.map.Transition
import com.orbit.assistant.core.screen.map.TransitionEffect
import com.orbit.assistant.core.screen.uistate.ScreenPort
import com.orbit.assistant.core.assembly.toolDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplayerScreenMapTest {
    private val graph = ScreenGraph("com.notes", mapOf(
        "home" to ScreenNode("home", "com.notes", anchors = mapOf("\u5907\u5fd8\u5f55" to 1, "\u5168\u90e8\u7b14\u8bb0" to 1)),
        "editor" to ScreenNode("editor", "com.notes", anchors = mapOf("\u65b0\u7b14\u8bb0" to 1, "\u5b8c\u6210" to 1)),
        "settings" to ScreenNode("settings", "com.notes", anchors = mapOf("\u8bbe\u7f6e" to 1),
            transitions = mapOf("s-h" to Transition("tap", "\u8fd4\u56de", TransitionEffect.NAVIGATED, "home", 1))),
    ))

    private fun replayer(s: ScreenPort, sink: RunSink = Events(), gate: suspend () -> Unit = {}) =
        toolDispatcher(s).also { it.captureTargets = true }.let { d ->
            Replayer(d, ActionExecutor(d, OperationGuards(), ConfirmationGate(), gate, ActionRecorder(sink)), gate = gate, sink = sink, graph = graph)
        }

    @Test fun completesWhenLandingOnExpectedScreen() = runTest {
        val s = Notes.screen()
        val out = replayer(s).run(RouteChoice(Notes.route(), listOf("\u4eca\u5929\u5929\u6c14\u4e0d\u9519")))
        assertEquals(ReplayOutcome.Completed(3), out)
    }

    @Test fun divergesWhenLandingOnWrongScreenAfterRetry() = runTest {
        val s = Notes.screen()
        // \u70b9\u4e86\u300c\u65b0\u5efa\u300d\u5374\u53bb\u4e86\u8bbe\u7f6e\u9875\uff08changed=true\uff0c\u4f46\u843d\u9519\u5c4f\uff09
        s.pages["settings"] = listOf(ui("@e1", "text", "\u8bbe\u7f6e", listOf(0, 0, 999, 60), clickable = false))
        s.links["home" to "\u65b0\u5efa"] = "settings"
        val out = replayer(s).run(RouteChoice(Notes.route(), listOf("x")))
        assertTrue(out is ReplayOutcome.Diverged)
        val d = out as ReplayOutcome.Diverged
        assertEquals(1, d.done) // \u7b2c 2 \u6b65\uff08\u70b9\u300c\u65b0\u5efa\u300d\uff09\u5bf9\u4e0d\u4e0a
        assertTrue(d.executed) // \u8fd9\u4e00\u6b65\u771f\u7684\u6267\u884c\u8fc7
        assertNotNull(d.screenMap)
        assertTrue(d.screenMap!!.contains("\u8bbe\u7f6e"))
        assertTrue(d.screenMap!!.contains("\u4ece\u8fd9\u5c4f\u53ef\u8d70")) // \u4ea4\u8fd8\u6587\u6848\u542b\u300c\u843d\u5728\u54ea\u5c4f + \u4ece\u8fd9\u8d70\u300d
    }
}
