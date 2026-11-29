package com.orbit.assistant.core.cap.phone

import com.orbit.assistant.core.action.ActionExecutor
import com.orbit.assistant.core.action.ActionRecorder
import com.orbit.assistant.core.action.Origin
import com.orbit.assistant.core.action.execution
import com.orbit.assistant.core.assembly.toolDispatcher
import com.orbit.assistant.core.screen.uistate.IdleScroll
import com.orbit.assistant.core.safety.guard.OperationGuards
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.run.record.RunSink
import com.orbit.assistant.core.tool.FakeScreen
import com.orbit.assistant.core.tool.ToolDispatcher
import com.orbit.assistant.core.tool.ToolExecution
import com.orbit.assistant.core.tool.execute
import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.core.screen.uistate.ScreenPort
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import com.orbit.assistant.core.screen.uistate.UiElement
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * App \u91cc\u7684\u8282\u594f\u63a5\u5728\u6267\u884c\u5165\u53e3\u4e0a:\u5355\u6b65\u548c\u4e00\u6279\u91cc\u7684\u6bcf\u4e00\u6b65\u90fd\u5728\u52a8\u4f5c\u4e4b\u524d\u8865\u8db3\u505c\u7559,\u505c\u4e86\u591a\u4e45\u8bb0\u6210\u8fd9\u6b21\u8c03\u7528\u7684\u7b49\u5f85;
 * \u300c\u5feb\u300d\u4e0d\u505c;\u9650\u5236\u6d4f\u89c8\u5feb\u6162\u7684 App \u6362\u5c4f\u5230\u4e86\u4e0a\u9650\u5c31\u4e0d\u505a\u3001\u62a5 page_limit,\u6253\u5b57\u7167\u5e38,\u7528\u6237\u7b54\u8bdd\u540e\u63a5\u7740\u505a;\u505c\u7559\u91cc\u8f7b\u8f7b\u6eda\u8fc7\u53ea\u8fdb\u8fd0\u884c\u8bb0\u5f55\u3002
 */
class AppDwellTest {
    /** \u4e00\u4e2a App:\u6bcf\u70b9\u4e00\u4e0b\u6362\u4e00\u6574\u5c4f(\u516d\u6761\u4e0d\u540c\u7684\u5185\u5bb9);\u8bb0\u4e0b\u70b9\u3001\u6253\u5b57\u3001\u8f7b\u8f7b\u6eda\u4e86\u51e0\u4e0b\u3002 */
    private class Pages(private val pkg: String = "com.slow") : ScreenPort by FakeScreen() {
        var page = 0
        val calls = mutableListOf<String>()
        private fun shown() = (1..6).map { i ->
            UiElement("@e$i", "text", "\u7b2c${page}\u5c4f\u7684\u7b2c${i}\u6761\u5185\u5bb9", 540, 200 * i, listOf(0, 80 * i, 999, 80 * i + 60), null, true, i == 1, false)
        }
        override suspend fun snapshot() = ScreenSnapshot("s$page", pkg, shown(), 1080, 2400)
        override suspend fun peek() = snapshot()
        override suspend fun tapRef(ref: String, snapshotId: String): ActionResult { calls += "tap"; page++; return ActionResult.Ok(changed = true) }
        override suspend fun typeText(ref: String?, snapshotId: String?, text: String): ActionResult { calls += "type"; return ActionResult.Ok(changed = true) }
        override suspend fun back(): ActionResult { calls += "back"; page++; return ActionResult.Ok(changed = true) }
        override suspend fun idleScroll(fraction: Double): Boolean { calls += "idle"; return true }
    }

    private fun tools(screen: ScreenPort, pacing: AppPacing, idle: IdleScroll? = null): ToolDispatcher =
        toolDispatcher(screen, appPacing = { pacing }, appTempo = { if (it == "com.slow") AppTempo.CAREFUL else AppTempo.NORMAL }, appCapped = { it == "com.slow" }, appIdleScroll = { idle })

    private fun executor(t: ToolDispatcher) = ActionExecutor(t, OperationGuards(), null, gate = {}, recorder = ActionRecorder(RunSink.NONE))

    private suspend fun ActionExecutor.tap(t: ToolDispatcher): ToolExecution {
        val sid = t.execute(Part.ToolCall("o", "phone_observe", "{}")).content["snapshotId"]!!.jsonPrimitive.content
        return run(Part.ToolCall("t", "phone_tap", """{"ref":"@e2","snapshotId":"$sid"}"""), Origin.Model(1)).execution()
    }

    private fun ToolExecution.error() = (content["error"] as? JsonPrimitive)?.content

    @Test fun fastAddsNoDwell() = runTest {
        val screen = Pages()
        val t = tools(screen, OperatingPace.FAST.appPacing())
        val ex = executor(t)
        val start = currentTime
        repeat(5) { assertEquals(0L, ex.tap(t).waitMs) }
        // \u5c4f\u6570\u4e5f\u4e0d\u8bbe\u4e0a\u9650
        assertEquals(5, screen.page)
        assertEquals(0L, currentTime - start)
    }

    @Test fun perAppFastTempoSkipsDwellEvenWhenOthersWait() = runTest {
        // \u505c\u7559\u5f15\u64ce\u5f00\u7740(\u522b\u7684 App \u5728\u7b49),\u8fd9\u4e2a App \u8986\u76d6\u6210\u300c\u5feb\u300d:\u91cc\u9762\u4e0d\u505c\u4e5f\u4e0d\u770b\u4e0a\u9650
        val screen = Pages("com.quick")
        val t = toolDispatcher(screen, appPacing = { AppPacing.human(Random(3)) }, appTempo = { AppTempo.FAST }, appIdleScroll = { null })
        val ex = executor(t)
        val start = currentTime
        repeat(5) { assertEquals(0L, ex.tap(t).waitMs) }
        assertEquals(5, screen.page)
        assertEquals(0L, currentTime - start)
    }

    @Test fun eachActionWaitsAfterTheLastOneAndTheWaitIsRecorded() = runTest {
        val t = tools(Pages("com.plain"), OperatingPace.STANDARD.appPacing(Random(3)))
        val ex = executor(t)
        assertEquals(0L, ex.tap(t).waitMs)
        val before = currentTime
        val second = ex.tap(t)
        // \u4e0a\u4e00\u4e0b\u6362\u4e86\u4e00\u5c4f:\u65b0\u7684\u4e00\u5c4f\u7684\u8303\u56f4(\u6807\u51c6)
        assertTrue("${second.waitMs}", second.waitMs in AppPacing.Limits().newScreenMs.first..AppPacing.Limits().maxDwellMs)
        assertTrue(currentTime - before >= second.waitMs)
        // \u4e00\u6279\u91cc\u7684\u6bcf\u4e00\u6b65\u540c\u6837\u7ecf\u6267\u884c\u5165\u53e3\u505c
        val sid = t.execute(Part.ToolCall("o", "phone_observe", "{}")).content["snapshotId"]!!.jsonPrimitive.content
        val typed = ex.run(Part.ToolCall("b1", "phone_type_text", """{"ref":"@e1","snapshotId":"$sid","text":"\u4f60\u597d"}"""), Origin.Batch(2)).execution()
        assertTrue("${typed.waitMs}", typed.waitMs > 0)
    }

    @Test fun carefulAppsStopAtTheScreenBudgetUntilTheUserAnswers() = runTest {
        val screen = Pages()
        val t = tools(screen, AppPacing(Random(1), screenCap = 3))
        val ex = executor(t)
        repeat(3) { assertEquals(JsonPrimitive(true), ex.tap(t).content["ok"]) }
        // \u5df2\u6362\u4e86\u4e09\u5c4f:\u6362\u5c4f\u7684\u52a8\u4f5c\u4e0d\u505a,\u8bf4\u660e\u4e3a\u4ec0\u4e48\u505c
        val stopped = ex.tap(t)
        assertEquals("page_limit", stopped.error())
        assertTrue(stopped.content["message"].toString(), stopped.content["message"].toString().contains("ask_user"))
        assertTrue(stopped.content["message"].toString().contains("Orbit reached its per-task app screen budget"))
        val budget = stopped.content["navigationBudget"] as JsonObject
        assertEquals(JsonPrimitive("app_screens"), budget["scope"])
        assertEquals(JsonPrimitive("com.slow"), budget["target"])
        assertEquals(JsonPrimitive(3), budget["used"])
        assertEquals(JsonPrimitive(3), budget["limit"])
        assertEquals(3, screen.page)
        // \u6253\u5b57\u7167\u5e38
        val sid = t.execute(Part.ToolCall("o", "phone_observe", "{}")).content["snapshotId"]!!.jsonPrimitive.content
        assertEquals(JsonPrimitive(true), ex.run(Part.ToolCall("y", "phone_type_text", """{"ref":"@e1","snapshotId":"$sid","text":"a"}"""), Origin.Model(1)).execution().content["ok"])
        // \u7528\u6237\u7b54\u8fc7\u8bdd:\u63a5\u7740\u505a
        t.noteUserAnswer("\u8fd8\u8981\u63a5\u7740\u770b\u5417?", "\u7ee7\u7eed")
        assertEquals(JsonPrimitive(true), ex.tap(t).content["ok"])
        assertEquals(4, screen.page)
    }

    @Test fun ordinaryAppsHaveNoBudget() = runTest {
        val screen = Pages("com.plain")
        val t = tools(screen, AppPacing(Random(1), screenCap = 2))
        val ex = executor(t)
        repeat(4) { assertEquals(JsonPrimitive(true), ex.tap(t).content["ok"]) }
    }

    @Test fun idleScrollsHappenOnlyBeforeActionsThatDoNotAimAtAPlaceAndAreOnlyRecorded() = runTest {
        val screen = Pages()
        val t = tools(screen, AppPacing.human(Random(5)), IdleScroll(Random(6)))
        val ex = executor(t)
        ex.tap(t)
        // \u70b9\u6309\u5750\u6807\u6216\u7f16\u53f7\u7684\u52a8\u4f5c\u4e4b\u524d\u4e0d\u6eda
        ex.tap(t)
        assertTrue(screen.calls.none { it == "idle" })
        // \u8fd4\u56de\u4e0d\u6309\u5c4f\u4e0a\u7684\u4f4d\u7f6e:\u65b0\u7684\u4e00\u5c4f\u4e0a\u505c\u5f97\u591f\u4e45,\u505c\u7559\u91cc\u8f7b\u8f7b\u6eda\u51e0\u4e0b,\u53ea\u8fdb\u8fd0\u884c\u8bb0\u5f55
        val back = ex.run(Part.ToolCall("k", "phone_back", "{}"), Origin.Model(1)).execution()
        val idled = screen.calls.count { it == "idle" }
        assertTrue("$idled", idled > 0)
        assertEquals(JsonPrimitive(idled), back.record["idleScrolls"])
        assertTrue(back.content["idleScrolls"] == null)
    }
}
