package com.orbit.assistant.core.learn.replay

import com.orbit.assistant.core.tool.execute
import com.orbit.assistant.core.safety.guard.OperationGuards
import com.orbit.assistant.core.action.ActionExecutor
import com.orbit.assistant.core.action.ActionRecorder
import com.orbit.assistant.core.safety.gate.ConfirmationGate
import com.orbit.assistant.core.safety.gate.TargetAppRestoreFailed
import com.orbit.assistant.core.learn.knowledge.Link
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.run.record.RunSink
import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.core.screen.uistate.ScreenPort
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import com.orbit.assistant.core.screen.uistate.UiElement
import com.orbit.assistant.core.screen.uistate.Verification
import com.orbit.assistant.core.tool.FakeScreen
import com.orbit.assistant.core.tool.ToolDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.orbit.assistant.core.assembly.toolDispatcher

internal fun ui(ref: String, role: String, name: String, b: List<Int>, rid: String? = null, clickable: Boolean = true, editable: Boolean = false) =
    UiElement(ref, role, name, (b[0] + b[2]) / 2, (b[1] + b[3]) / 2, b, rid, clickable, editable, false)

/** \u6309\u9875\u9762\u8d70\u7684\u5047\u624b\u673a:\u6bcf\u9875\u4e00\u7ec4\u5143\u7d20,\u52a8\u4f5c\u6309\u300c\u5f53\u524d\u9875 + \u70b9\u4e86\u8c01\u300d\u6362\u9875;\u8bb0\u4e0b\u6240\u6709\u8f93\u5165\u7684\u5b57\u3002 */
internal class PagedScreen(pages: Map<String, List<UiElement>>, start: String = "launcher") : ScreenPort by FakeScreen() {
    val pages = pages.toMutableMap()
    var page = start
    var pkg: String? = null
    val typed = mutableListOf<String>()
    val taps = mutableListOf<String>()
    /** (\u9875, \u88ab\u70b9\u5143\u7d20\u540d) → \u65b0\u9875 */
    val links = mutableMapOf<Pair<String, String>, String>()
    val log = mutableListOf<String>()
    var failReads = false
    var protectedPage: String? = null
    private var n = 0
    private fun snap() = ScreenSnapshot("s${++n}", pkg, pages[page].orEmpty(), 1000, 1000, protected = page == protectedPage)
    override suspend fun snapshot(): ScreenSnapshot { log += "read"; if (failReads) error("unreadable"); return snap() }
    override suspend fun peek() = ScreenSnapshot("peek", pkg, pages[page].orEmpty(), 1000, 1000)
    override suspend fun openApp(packageName: String, cold: Boolean): ActionResult { pkg = packageName; page = "home"; return ActionResult.Ok() }
    override suspend fun tapRef(ref: String, snapshotId: String): ActionResult {
        val e = pages[page].orEmpty().first { it.ref == ref }
        taps += e.name
        val to = links[page to e.name] ?: return ActionResult.Ok(changed = false)
        page = to
        return ActionResult.Ok(changed = true)
    }
    override suspend fun typeText(ref: String?, snapshotId: String?, text: String): ActionResult {
        typed += text
        return ActionResult.Ok(verification = Verification.MATCH)
    }
}

internal class Events : RunSink {
    val all = mutableListOf<RunEvent>()
    override fun event(e: RunEvent) { all += e }
    override fun media(mediaId: Int, png: ByteArray) {}
}

internal object Notes {
    val home = listOf(
        ui("@e1", "text", "\u5907\u5fd8\u5f55", listOf(0, 0, 999, 60), clickable = false),
        ui("@e2", "button", "\u65b0\u5efa", listOf(800, 900, 999, 999), rid = "n:id/new"),
        ui("@e3", "text", "\u5168\u90e8\u7b14\u8bb0", listOf(0, 60, 999, 120), clickable = false),
    )
    val editor = listOf(
        ui("@e1", "text", "\u65b0\u7b14\u8bb0", listOf(0, 0, 700, 60), clickable = false),
        ui("@e2", "button", "\u5b8c\u6210", listOf(800, 0, 999, 60)),
        ui("@e3", "edit", "", listOf(0, 100, 999, 900), rid = "n:id/body", editable = true),
    )
    val homeA = Anchors("com.notes", listOf("\u5907\u5fd8\u5f55", "\u5168\u90e8\u7b14\u8bb0"))
    val editorA = Anchors("com.notes", listOf("\u65b0\u7b14\u8bb0", "\u5b8c\u6210"))
    val steps = listOf(
        RouteStep("phone_launch_app", """{"package":"com.notes"}""", null, Anchors(null, emptyList()), homeA),
        RouteStep("phone_tap", "{}", Selector("button", "\u65b0\u5efa", "n:id/new", listOf(800, 900, 999, 999), 0, true), homeA, editorA),
        RouteStep("phone_type_text", """{"text":"{1}"}""", Selector("edit", "", "n:id/body", listOf(0, 100, 999, 900), 0, true), editorA, Anchors("com.notes", emptyList())),
    )
    fun route(steps: List<RouteStep> = this.steps) = Route("r1", "\u5728\u5907\u5fd8\u5f55\u91cc\u5199{1}", 1, listOf("com.notes"), emptyMap(), steps, lastUsedMs = 0)
    fun screen() = PagedScreen(mapOf("home" to home, "editor" to editor)).apply { links["home" to "\u65b0\u5efa"] = "editor" }
}

/** \u56de\u653e\u548c\u5faa\u73af\u91cc\u4e00\u6837:\u52a8\u4f5c\u7ecf\u6267\u884c\u5165\u53e3,\u540c\u4e00\u4efd\u5b88\u536b\u3001\u786e\u8ba4\u5173\u5361\u4e0e\u8bb0\u5f55\u3002 */
internal fun replayerOn(d: ToolDispatcher, sink: RunSink, gate: suspend () -> Unit = {}) =
    Replayer(d, ActionExecutor(d, OperationGuards(), ConfirmationGate(), gate, ActionRecorder(sink)), gate = gate, sink = sink)

class ReplayerTest {
    private fun replayer(s: ScreenPort, sink: RunSink = Events(), gate: suspend () -> Unit = {}) = toolDispatcher(s).also { it.captureTargets = true }.let { d ->
        replayerOn(d, sink, gate)
    }

    @Test fun completesWhenAllAnchorsMatch() = runTest {
        val s = Notes.screen(); val sink = Events()
        val out = replayer(s, sink).run(RouteChoice(Notes.route(), listOf("\u4eca\u5929\u5929\u6c14\u4e0d\u9519")))
        assertEquals(ReplayOutcome.Completed(3), out)
        assertEquals(listOf("\u4eca\u5929\u5929\u6c14\u4e0d\u9519"), s.typed)
        assertEquals(listOf("\u65b0\u5efa"), s.taps)
        val replays = sink.all.filterIsInstance<RunEvent.Replay>()
        assertEquals(3, replays.size); assertTrue(replays.all { it.matched })
        // \u56de\u653e\u7684\u52a8\u4f5c\u4e5f\u7559\u4e0b\u8def\u7ebf\u6240\u9700\u7684\u8bb0\u5f55,\u548c\u5de5\u5177\u7ed3\u679c\u6309\u8c03\u7528 id \u914d\u5bf9
        val targets = sink.all.filterIsInstance<RunEvent.ActionTarget>()
        assertEquals(3, targets.size)
        assertTrue(targets.all { t -> sink.all.filterIsInstance<RunEvent.ToolResult>().any { it.callId == t.callId && it.source == "replay" } })
    }

    @Test fun divergesOnMissingAnchor() = runTest {
        val s = Notes.screen()
        s.pages["home"] = listOf(Notes.home[1], ui("@e4", "text", "\u767b\u5f55", listOf(0, 0, 999, 60), clickable = false))
        val out = replayer(s).run(RouteChoice(Notes.route(), listOf("x\u5929\u6c14")))
        assertTrue(out is ReplayOutcome.Diverged); assertEquals(1, out.done)
        assertFalse((out as ReplayOutcome.Diverged).executed)
        assertTrue(s.taps.isEmpty()); assertTrue(s.typed.isEmpty())
    }

    @Test fun stopsWhenTargetNotUnique() = runTest {
        // \u951a\u70b9\u90fd\u5728,\u4f46\u540c\u540d\u540c ID \u7684\u300c\u65b0\u5efa\u300d\u6709\u4e24\u4e2a(\u50cf\u5217\u8868\u91cc\u53e6\u4e00\u4e2a\u8054\u7cfb\u4eba\u7684\u540c\u540d\u6309\u94ae):\u4e0d\u80fd\u7167\u70b9
        val s = Notes.screen()
        s.pages["home"] = Notes.home + ui("@e9", "button", "\u65b0\u5efa", listOf(820, 880, 999, 980), rid = "n:id/new")
        val out = replayer(s).run(RouteChoice(Notes.route(), listOf("\u4eca\u5929\u5929\u6c14\u4e0d\u9519")))
        assertTrue(out is ReplayOutcome.Diverged); assertEquals(1, out.done)
        assertTrue(s.taps.isEmpty())
    }

    @Test fun stopsBeforeIrreversible() = runTest {
        val s = Notes.screen()
        s.pages["home"] = Notes.home + ui("@e5", "button", "\u63d0\u4ea4\u8ba2\u5355", listOf(0, 900, 300, 999), rid = "n:id/send")
        val steps = Notes.steps.take(1) + RouteStep("phone_tap", "{}", Selector("button", "\u63d0\u4ea4\u8ba2\u5355", "n:id/send", listOf(0, 900, 300, 999), 0, true), Notes.homeA, Notes.editorA)
        val out = replayer(s).run(RouteChoice(Notes.route(steps), listOf("x")))
        assertEquals(ReplayOutcome.StoppedForConfirmation(1), out)
        assertTrue(s.taps.isEmpty())
    }

    @Test fun typedTextOnlyFromRouteOrGoal() = runTest {
        val s = Notes.screen()
        val steps = Notes.steps + RouteStep("phone_type_text", """{"text":"\u56fa\u5b9a\u8bcd"}""", Notes.steps[2].target, Anchors("com.notes", listOf("\u65b0\u7b14\u8bb0")), Anchors("com.notes", emptyList()))
        val out = replayer(s).run(RouteChoice(Notes.route(steps), listOf("\u5468\u672b\u53bb\u722c\u5c71")))
        assertEquals(ReplayOutcome.Completed(4), out)
        // \u7aef\u53e3\u6536\u5230\u7684\u5b57\u53ea\u6709\u4e24\u79cd\u6765\u6e90:\u69fd\u503c(\u6765\u81ea\u672c\u6b21\u539f\u8bdd)\u4e0e\u8def\u7ebf\u91cc\u7684\u56fa\u5b9a\u6587\u5b57
        assertEquals(listOf("\u5468\u672b\u53bb\u722c\u5c71", "\u56fa\u5b9a\u8bcd"), s.typed)
    }

    @Test fun slotNamedTargetResolvedFromNewGoal() = runTest {
        val s = Notes.screen()
        s.pages["home"] = Notes.home + ui("@e6", "button", "\u8d2d\u7269", listOf(0, 200, 999, 260), rid = "n:id/folder") +
            ui("@e7", "button", "\u5de5\u4f5c", listOf(0, 260, 999, 320), rid = "n:id/folder")
        s.links["home" to "\u5de5\u4f5c"] = "editor"
        val steps = Notes.steps.take(1) + RouteStep("phone_tap", "{}", Selector("button", "{1}", "n:id/folder", listOf(0, 200, 999, 260), 0, true), Notes.homeA, Notes.editorA)
        val route = Route("r2", "\u6253\u5f00{1}\u6587\u4ef6\u5939", 1, listOf("com.notes"), emptyMap(), steps, lastUsedMs = 0)
        assertEquals(ReplayOutcome.Completed(2), replayer(s).run(RouteChoice(route, listOf("\u5de5\u4f5c"))))
        assertEquals(listOf("\u5de5\u4f5c"), s.taps)
    }

    @Test fun divergesWhenActionHasNoEffect() = runTest {
        val s = Notes.screen()
        s.links.clear() // \u70b9\u4e86\u300c\u65b0\u5efa\u300d\u6ca1\u53cd\u5e94,\u52a8\u4f5c\u540e\u951a\u70b9\u4e5f\u6ca1\u51fa\u73b0
        val out = replayer(s).run(RouteChoice(Notes.route(), listOf("x")))
        assertTrue(out is ReplayOutcome.Diverged); assertEquals(1, out.done)
        // \u70b9\u4e0b\u53bb\u4e86,\u53ea\u662f\u6ca1\u770b\u5230\u9884\u671f\u53d8\u5316:\u4ea4\u8fd8\u65f6\u8981\u8ba9\u6a21\u578b\u77e5\u9053\u8fd9\u4e00\u6b65\u5df2\u7ecf\u6267\u884c\u8fc7
        assertTrue((out as ReplayOutcome.Diverged).executed)
        assertEquals(listOf("\u65b0\u5efa"), s.taps)
    }

    @Test fun placeholderInAnyStringArgIsFilledOrRefused() = runTest {
        val s = Notes.screen()
        val bad = listOf(RouteStep("phone_launch_app", """{"package":"{2}"}""", null, Anchors(null, emptyList()), Notes.homeA))
        val out = replayer(s).run(RouteChoice(Notes.route(bad), listOf("x")))
        assertTrue(out is ReplayOutcome.Diverged); assertEquals(null, s.pkg)
        val ok = listOf(RouteStep("phone_launch_app", """{"package":"{1}"}""", null, Anchors(null, emptyList()), Notes.homeA))
        assertEquals(ReplayOutcome.Completed(1), replayer(s).run(RouteChoice(Notes.route(ok), listOf("com.notes"))))
        assertEquals("com.notes", s.pkg)
        val nested = listOf(RouteStep("phone_swipe", """{"startX":{"v":"{1}"}}""", null, Anchors(null, emptyList()), Notes.homeA))
        assertTrue(replayer(s).run(RouteChoice(Notes.route(nested), listOf("1"))) is ReplayOutcome.Diverged)
    }

    @Test fun gateBeforeReadAndProtectedPageSeenHidden() = runTest {
        val s = Notes.screen()
        val out = replayer(s, gate = { s.log += "gate" }).run(RouteChoice(Notes.route(), listOf("\u4eca\u5929\u5929\u6c14\u4e0d\u9519")))
        assertEquals(ReplayOutcome.Completed(3), out)
        assertEquals("gate", s.log.first())
        // \u6bcf\u6b65\u90fd\u5148\u8fc7\u5173\u5361\u518d\u8bfb\u5c4f
        assertEquals(3, s.log.windowed(2).count { it == listOf("gate", "read") })

        val p = Notes.screen().apply { protectedPage = "home" }
        val hidden = replayer(p).run(RouteChoice(Notes.route(), listOf("x"))) as ReplayOutcome.Diverged
        assertEquals("a protected page", hidden.seen)
    }

    @Test fun stableRefsTranslatedToPortRefs() = runTest {
        // \u7a33\u5b9a\u7f16\u53f7\u5f00\u7740:\u56de\u653e\u8bfb\u5230\u7684\u662f\u6a21\u578b\u7f16\u53f7(\u684c\u9762\u5148\u5360\u4e86\u51e0\u4e2a),\u70b9\u51fb\u8981\u7ecf\u5206\u53d1\u5668\u7ffb\u8bd1\u56de\u8fd9\u4e00\u5c4f\u7684\u7aef\u53e3\u7f16\u53f7
        val s = Notes.screen().apply {
            pages["launcher"] = listOf(ui("@e1", "text", "\u684c\u9762", listOf(0, 0, 999, 60), clickable = false), ui("@e2", "button", "\u76f8\u673a", listOf(0, 100, 200, 200)))
        }
        val sink = Events()
        val d = toolDispatcher(s, stableRefs = true).also { it.captureTargets = true }
        d.execute(com.orbit.assistant.core.model.Part.ToolCall("o", "phone_observe", "{}"))
        val out = replayerOn(d, sink)
            .run(RouteChoice(Notes.route(), listOf("\u4eca\u5929\u5929\u6c14\u4e0d\u9519")))
        assertEquals(ReplayOutcome.Completed(3), out)
        assertEquals(listOf("\u65b0\u5efa"), s.taps)
        assertEquals(listOf("\u4eca\u5929\u5929\u6c14\u4e0d\u9519"), s.typed)
        // \u8fd0\u884c\u8bb0\u5f55\u91cc\u4e24\u5957\u7f16\u53f7\u90fd\u6709:\u6a21\u578b\u7f16\u53f7\u4e0d\u662f\u7aef\u53e3\u7f16\u53f7
        val tap = sink.all.filterIsInstance<RunEvent.ToolResult>().single { it.tool == "phone_tap" && it.source == "replay" }
        assertTrue(tap.resultJson, "\"portRef\":\"@e2\"" in tap.resultJson)
    }

    private fun linkRoute() = Notes.route(listOf(
        RouteStep("phone_open_link", """{"uri":"notes://new","package":"com.notes"}""", null, Anchors(null, emptyList()), Notes.editorA),
    ))

    private class LinkScreen(val result: ActionResult) : ScreenPort by Notes.screen() {
        var opened = 0
        override suspend fun openLink(action: String?, uri: String?, packageName: String?): ActionResult { opened++; return result }
    }

    // \u8def\u7ebf\u91cc\u8bb0\u7740\u7684\u94fe\u63a5\u6b64\u523b\u4e0d\u5728\u53c2\u8003\u8d44\u6599\u91cc:\u4e0d\u53bb\u5f00,\u4ea4\u8fd8\u65f6\u8bf4\u660e\u6ca1\u6267\u884c
    @Test fun linkNoLongerAllowedStopsBeforeOpening() = runTest {
        val s = LinkScreen(ActionResult.Ok(changed = true))
        val d = toolDispatcher(s, deepLinks = true).also { it.captureTargets = true }
        val out = replayerOn(d, Events()).run(RouteChoice(linkRoute(), emptyList()))
        assertTrue(out is ReplayOutcome.Diverged)
        assertFalse((out as ReplayOutcome.Diverged).executed)
        assertEquals(0, s.opened)
    }

    // \u7b49\u5f85\u671f\u95f4\u53d1\u751f\u8fc7\u9501\u5c4f\u5468\u671f:\u8def\u7ebf\u4e0d\u518d\u53ef\u4fe1,\u4e00\u6b65\u4e5f\u4e0d\u6267\u884c\u5c31\u4ea4\u8fd8\u6a21\u578b\u91cd\u8bfb
    @Test fun lockCycleDuringWaitDivergesBeforeAnyStep() = runTest {
        val s = Notes.screen()
        val out = replayer(s, gate = { throw com.orbit.assistant.core.safety.gate.ScreenRecoveryRequired() })
            .run(RouteChoice(Notes.route(), listOf("x")))
        assertTrue(out is ReplayOutcome.Diverged)
        assertEquals(0, (out as ReplayOutcome.Diverged).done)
        assertFalse(out.executed)
        assertTrue(s.taps.isEmpty()); assertTrue(s.typed.isEmpty())
    }

    @Test fun targetRestoreFailureReturnsToModelBeforeAnyStep() = runTest {
        val s = Notes.screen()
        val message = "Could not reopen com.notes."
        val out = replayer(s, gate = { throw TargetAppRestoreFailed("com.notes", message) })
            .run(RouteChoice(Notes.route(), listOf("x"))) as ReplayOutcome.Diverged
        assertEquals(0, out.done)
        assertFalse(out.executed)
        assertEquals("target_app_restore_failed", out.error)
        assertEquals(message, out.seen)
        assertTrue(s.taps.isEmpty())
    }

    // \u6267\u884c\u524d\u5c31\u88ab\u62d2(\u53e6\u4e00\u4e2a\u4efb\u52a1\u5360\u7740 App):executed \u4e3a\u5047,\u9519\u8bef\u7801\u4ea4\u7ed9\u6a21\u578b
    @Test fun preExecutionRejectionIsNotExecuted() = runTest {
        val s = LinkScreen(ActionResult.Failed("app_in_use_by_other_task"))
        val d = toolDispatcher(s, deepLinks = true).also { it.captureTargets = true; it.allowLinks(listOf(Link("\u65b0\u5efa\u7b14\u8bb0", "notes://new", "com.notes"))) }
        val out = replayerOn(d, Events()).run(RouteChoice(linkRoute(), emptyList()))
        out as ReplayOutcome.Diverged
        assertFalse(out.executed)
        assertEquals("app_in_use_by_other_task", out.error)
        assertEquals(1, s.opened)
    }
}
