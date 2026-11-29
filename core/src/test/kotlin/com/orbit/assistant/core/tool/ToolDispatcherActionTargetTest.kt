package com.orbit.assistant.core.tool

import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.learn.replay.Anchors
import com.orbit.assistant.core.learn.replay.Selector
import com.orbit.assistant.core.screen.uistate.ScreenPort
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import com.orbit.assistant.core.screen.uistate.UiElement
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import com.orbit.assistant.core.assembly.toolDispatcher
import com.orbit.assistant.core.screen.uistate.interfaces

private fun el(ref: String, role: String, name: String, b: List<Int>, clickable: Boolean = false, rid: String? = null, editable: Boolean = false) =
    UiElement(ref, role, name, 0, 0, b, rid, clickable, editable, false)

private class NotesScreen(private val inner: FakeScreen = FakeScreen()) : ScreenPort by inner {
    var current = listOf(
        el("@e1", "text", "\u5907\u5fd8\u5f55", listOf(0, 0, 999, 60)),
        el("@e2", "button", "\u65b0\u5efa", listOf(800, 900, 999, 999), clickable = true, rid = "n:id/new"),
        el("@e3", "text", "12:30", listOf(0, 60, 200, 100)),
        el("@e4", "text", "\u5168\u90e8\u7b14\u8bb0", listOf(0, 100, 999, 160)),
        el("@e5", "list", "", listOf(0, 160, 999, 900)),
        el("@e6", "button", "\u8d2d\u7269\u6e05\u5355", listOf(0, 200, 999, 260), clickable = true),
        el("@e7", "button", "¥ 25.00", listOf(0, 300, 999, 360), clickable = true),
    )
    var n = 0
    override suspend fun snapshot(): ScreenSnapshot { n++; return ScreenSnapshot("s$n", "com.notes", current, 1080, 2400) }
    override suspend fun peek(): ScreenSnapshot = ScreenSnapshot("p", "com.notes", current, 1080, 2400)
}

class ToolDispatcherActionTargetTest {
    private fun call(name: String, args: String = "{}") = Part.ToolCall("c1", name, args)

    @Test fun tapByRefCapturesSelectorAndAnchors() = runTest {
        val s = NotesScreen(); val d = toolDispatcher(s).also { it.captureTargets = true }
        d.execute(call("phone_observe"))
        d.execute(call("phone_tap", """{"ref":"@e2","snapshotId":"s1"}"""))
        val (target, before) = d.interfaces.lastActionTarget()!!
        assertEquals(Selector("button", "\u65b0\u5efa", "n:id/new", listOf(800, 900, 999, 999), 0, uniqueAtRecord = true), target)
        // \u65f6\u95f4\u6837\u5f0f\u7684\u5b57\u3001\u76ee\u6807\u81ea\u5df1\u3001\u5217\u8868\u91cc\u7684\u6761\u76ee\u90fd\u4e0d\u5f53\u951a\u70b9
        assertEquals(Anchors("com.notes", listOf("\u5907\u5fd8\u5f55", "\u5168\u90e8\u7b14\u8bb0")), before)
    }

    @Test fun coordinateTapCapturesElementAtPoint() = runTest {
        val s = NotesScreen(); val d = toolDispatcher(s).also { it.captureTargets = true }
        d.execute(call("phone_observe"))
        // \u843d\u5728\u5217\u8868(\u5927)\u548c\u300c\u8d2d\u7269\u6e05\u5355\u300d(\u5c0f)\u91cc:\u53d6\u6700\u5c0f\u7684\u90a3\u4e2a
        d.execute(call("phone_tap", """{"x":500,"y":230}"""))
        val (target, before) = d.interfaces.lastActionTarget()!!
        assertEquals(Selector("button", "\u8d2d\u7269\u6e05\u5355", null, listOf(0, 200, 999, 260), 0, uniqueAtRecord = true), target)
        // \u6709\u8d44\u6e90 ID \u7684\u6392\u524d\u9762
        assertEquals(listOf("\u65b0\u5efa", "\u5907\u5fd8\u5f55", "\u5168\u90e8\u7b14\u8bb0"), before.texts)
    }

    @Test fun nothingCapturedWhenOff() = runTest {
        val d = toolDispatcher(NotesScreen())
        d.execute(call("phone_observe"))
        d.execute(call("phone_tap", """{"ref":"@e2","snapshotId":"s1"}"""))
        assertNull(d.interfaces.lastActionTarget())
    }

    @Test fun editableTargetKeepsOnlyHintAndUnstableNamesDropped() = runTest {
        val s = NotesScreen(); val d = toolDispatcher(s).also { it.captureTargets = true }
        s.current = listOf(
            UiElement("@e1", "edit", "\u5f20\u4e09\u7684\u624b\u673a\u53f713800000000", 0, 0, listOf(0, 0, 999, 100), "n:id/body", false, true, false),
            UiElement("@e2", "edit", "\u641c\u7d22\u7b14\u8bb0", 0, 0, listOf(0, 100, 999, 200), "n:id/q", false, true, false, hint = true),
            el("@e3", "button", "\u5220\u9664 3 \u6761", listOf(0, 200, 999, 300), clickable = true, rid = "n:id/del"),
        )
        d.execute(call("phone_observe"))
        d.execute(call("phone_type_text", """{"ref":"@e1","snapshotId":"s1","text":"x"}"""))
        assertEquals(Selector("edit", "", "n:id/body", listOf(0, 0, 999, 100), 0, uniqueAtRecord = true), d.interfaces.lastActionTarget()!!.first)
        d.execute(call("phone_type_text", """{"ref":"@e2","snapshotId":"s1","text":"x"}"""))
        assertEquals("\u641c\u7d22\u7b14\u8bb0", d.interfaces.lastActionTarget()!!.first!!.name)
        d.execute(call("phone_tap", """{"ref":"@e3","snapshotId":"s1"}"""))
        assertEquals(Selector("button", "", "n:id/del", listOf(0, 200, 999, 300), 0, uniqueAtRecord = true), d.interfaces.lastActionTarget()!!.first)
    }

    @Test fun nonWriteHasNoTarget() = runTest {
        val d = toolDispatcher(NotesScreen()).also { it.captureTargets = true }
        d.execute(call("phone_tap", """{"ref":"@e2","snapshotId":"s1"}"""))
        d.execute(call("phone_observe"))
        assertNull(d.interfaces.lastActionTarget())
    }

    @Test fun backHasAnchorsButNoTarget() = runTest {
        val d = toolDispatcher(NotesScreen()).also { it.captureTargets = true }
        d.execute(call("phone_observe"))
        d.execute(call("phone_back"))
        val (target, before) = d.interfaces.lastActionTarget()!!
        assertNull(target)
        assertEquals("com.notes", before.packageName)
    }

    @Test fun afterAnchorsAreNewlyAppearedTexts() = runTest {
        val s = NotesScreen(); val d = toolDispatcher(s).also { it.captureTargets = true }
        d.execute(call("phone_observe"))
        d.execute(call("phone_tap", """{"ref":"@e2","snapshotId":"s1"}"""))
        s.current = listOf(
            el("@e1", "text", "\u5907\u5fd8\u5f55", listOf(0, 0, 999, 60)),
            el("@e8", "text", "\u65b0\u7b14\u8bb0", listOf(0, 60, 999, 120)),
            el("@e9", "edit", "\u5199\u70b9\u4ec0\u4e48", listOf(0, 120, 999, 900), editable = true),
            el("@e10", "button", "\u5b8c\u6210", listOf(800, 0, 999, 60), clickable = true),
        )
        // \u8f93\u5165\u6846\u91cc\u7684\u5b57\u662f\u5185\u5bb9\u4e0d\u662f\u754c\u9762,\u4e0d\u5f53\u951a\u70b9
        assertEquals(Anchors("com.notes", listOf("\u65b0\u7b14\u8bb0", "\u5b8c\u6210")), d.interfaces.actionAfter())
    }
}
