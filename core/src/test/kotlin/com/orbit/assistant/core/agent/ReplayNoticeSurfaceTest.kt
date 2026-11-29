package com.orbit.assistant.core.agent

import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.StopReason
import com.orbit.assistant.core.learn.replay.MemRoutes
import com.orbit.assistant.core.learn.replay.Notes
import com.orbit.assistant.core.learn.replay.PagedScreen
import com.orbit.assistant.core.learn.replay.RouteMatcher
import com.orbit.assistant.core.learn.replay.RouteStep
import com.orbit.assistant.core.learn.replay.Selector
import com.orbit.assistant.core.learn.replay.ui
import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.core.screen.uistate.ScreenPort
import com.orbit.assistant.core.testing.PromptSurface
import kotlinx.coroutines.runBlocking
import org.junit.Test
import com.orbit.assistant.core.assembly.toolDispatcher

/**
 * \u7ecf\u9a8c\u56de\u653e\u4ea4\u8fd8\u65f6\u544a\u8bc9\u6a21\u578b\u7684\u8bf4\u660e,\u6bcf\u79cd\u7ed3\u5c40\u4e00\u6761,\u7ecf\u771f\u7684 AgentLoop \u4ea7\u751f,\u539f\u6837\u5199\u8fdb\u91d1\u6837(prompt-surface/feedback-replay.txt)\u3002
 * \u91d1\u6837\u662f\u5728\u91cd\u6784\u524d\u7684\u4ee3\u7801\u4e0a\u751f\u6210\u7684:\u8bf4\u660e\u6539\u7531\u53cd\u9988\u76ee\u5f55\u62fc\u51fa\u540e\u5fc5\u987b\u4e00\u5b57\u4e0d\u5dee\u3002
 */
class ReplayNoticeSurfaceTest {
    private var seq = 0
    private fun call(name: String, args: String = "{}") = ModelReply(listOf(Part.ToolCall("m${++seq}", name, args)), StopReason.ToolUse, null)
    private fun text(s: String) = ModelReply(listOf(Part.Text(s)), StopReason.EndTurn, null)

    private class FailingTap(base: PagedScreen) : ScreenPort by base {
        override suspend fun tapRef(ref: String, snapshotId: String): ActionResult = ActionResult.Failed("obscured")
    }

    /** \u4ea4\u8fd8\u65f6\u8865\u8fdb\u5bf9\u8bdd\u7684\u8bf4\u660e(\u5e26\u300c\u6309\u4ee5\u5f80\u300d\u7684\u90a3\u6bb5\u6587\u5b57)\u3002 */
    private fun notice(screen: ScreenPort, route: com.orbit.assistant.core.learn.replay.Route = Notes.route()): String {
        val main = FakeModel(text("\u5199\u597d\u4e86"))
        runBlocking {
            AgentLoop(main, toolDispatcher(screen), "BASE", flags = SpeedFlags(replay = true),
                routes = RouteMatcher(FakeModel(text("""{"route": 1, "slots": ["\u4eca\u5929\u5929\u6c14\u4e0d\u9519"]}""")), MemRoutes(route), null)).run("\u5728\u5907\u5fd8\u5f55\u91cc\u5199\u4eca\u5929\u5929\u6c14\u4e0d\u9519")
        }
        return main.requests.first().flatMap { it.parts }.filterIsInstance<Part.Text>().map { it.text }.single { "following a way that worked before" in it || "earlier way of doing this" in it }
    }

    @Test fun everyReplayOutcome() {
        val items = mutableListOf<Pair<String, String>>()
        items += "completed" to notice(Notes.screen())
        items += "diverged, not executed" to notice(Notes.screen().apply {
            pages["home"] = listOf(ui("@e4", "text", "\u8bf7\u5148\u767b\u5f55", listOf(0, 0, 999, 60), clickable = false))
        })
        items += "diverged, executed without effect" to notice(Notes.screen().apply { links.clear() })
        items += "diverged with error code" to notice(FailingTap(Notes.screen()))
        val send = Notes.steps.take(1) + RouteStep("phone_tap", "{}", Selector("button", "\u63d0\u4ea4\u8ba2\u5355", "n:id/send", listOf(0, 900, 300, 999), 0, true), Notes.homeA, Notes.editorA)
        items += "stopped for confirmation" to notice(Notes.screen().apply {
            pages["home"] = Notes.home + ui("@e5", "button", "\u63d0\u4ea4\u8ba2\u5355", listOf(0, 900, 300, 999), rid = "n:id/send")
        }, Notes.route(send))
        PromptSurface.check("feedback-replay", PromptSurface.entries(items))
    }
}
