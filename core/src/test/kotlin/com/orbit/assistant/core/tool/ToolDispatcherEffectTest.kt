package com.orbit.assistant.core.tool

import com.orbit.assistant.core.assembly.toolDispatcher
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.core.screen.uistate.EffectTuning
import com.orbit.assistant.core.screen.uistate.ScreenPort
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import com.orbit.assistant.core.screen.uistate.UiElement
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** \u5206\u53d1\u5668\u5224\u52a8\u4f5c\u6548\u679c:\u5f02\u6b65\u66f4\u65b0\u518d\u770b\u4e00\u6b21\u3001\u7aef\u53e3\u7b49\u8fc7\u5c31\u4e0d\u518d\u7b49\u3001\u591a\u82b1\u7684\u65f6\u95f4\u6709\u4e0a\u9650\u3001changed \u8ddf\u7740\u6548\u679c\u8d70\u3002 */
class ToolDispatcherEffectTest {
    private fun call(name: String, args: String = "{}") = Part.ToolCall("c1", name, args)
    private fun JsonObject.kind() = this["effect"]!!.jsonObject["kind"]!!.jsonPrimitive.content

    private fun page(vararg names: String) = ScreenSnapshot("p", "com.x", names.mapIndexed { i, n ->
        UiElement("@e${i + 1}", "text", n, 500, 100 + i * 100, listOf(0, 40 + i * 40, 999, 70 + i * 40), null, true, false, false)
    }, 1080, 2400)

    /** \u52a8\u4f5c [afterMs] \u6beb\u79d2\u4e4b\u540e\u754c\u9762\u624d\u6362\u6210 [later](\u5f02\u6b65\u66f4\u65b0);[peekMs] \u662f\u770b\u4e00\u773c\u8981\u82b1\u7684\u65f6\u95f4;[result] \u662f\u7aef\u53e3\u7684\u52a8\u4f5c\u7ed3\u679c\u3002 */
    private class LateScreen(
        val now: () -> Long, val first: ScreenSnapshot, val later: ScreenSnapshot, val afterMs: Long,
        val peekMs: Long = 0, val result: ActionResult = ActionResult.Ok(),
    ) : ScreenPort by FakeScreen() {
        var actedAt = Long.MAX_VALUE
        var settles = 0
        private fun current() = if (now() - actedAt >= afterMs) later else first
        override suspend fun snapshot() = current()
        override suspend fun peek(): ScreenSnapshot { if (peekMs > 0) delay(peekMs); return current() }
        override suspend fun waitStable(timeoutMs: Long): Boolean { settles++; return true }
        override suspend fun tapXY(x: Int, y: Int): ActionResult { actedAt = now(); return result }
        override suspend fun back(): ActionResult { actedAt = now(); return result }
    }

    @Test fun asyncUpdateIsCaughtByTheRecheck() = runTest {
        val s = LateScreen({ currentTime }, page("\u5217\u8868", "\u4e00", "\u4e8c"), page("\u8be6\u60c5", "\u4ef7\u683c", "\u52a0\u5165\u8d2d\u7269\u8f66", "\u8bc4\u4ef7"), afterMs = EffectTuning.RECHECK_MS / 2)
        val r = toolDispatcher(s).execute(call("phone_tap", """{"x":500,"y":500}"""))
        assertEquals("done", r.content.kind())
        assertEquals(true, r.changed)
    }

    @Test fun actionRecordsTheSourceAppWhenTheScreenChangesApps() = runTest {
        val s = LateScreen({ currentTime }, page("\u5217\u8868"), page("\u8bbe\u7f6e").copy(packageName = "com.android.settings"), afterMs = 0)
        val r = toolDispatcher(s, inlineScreen = false).execute(call("phone_tap", """{"x":500,"y":500}"""))
        assertEquals("place_changed", r.content.kind())
        assertEquals("com.x", r.record["actionApp"]?.jsonPrimitive?.content)
        assertEquals(null, r.content["actionApp"])
    }

    // \u52a8\u4f5c\u4e4b\u540e\u65b0\u51fa\u73b0\u300c\u5230\u4e0a\u9650\u4e86\u300d\u7684\u63d0\u793a:\u7ed3\u679c\u91cc\u5199 limitReached \u548c\u505c\u4e0b\u7684\u63d0\u793a;\u52a8\u4f5c\u524d\u5c31\u5728\u5c4f\u4e0a\u7684\u8bf4\u660e\u6587\u5b57\u4e0d\u7b97
    @Test fun limitNoticeAfterTheActionIsReported() = runTest {
        val s = LateScreen({ currentTime }, page("\u804c\u4f4d\u8be6\u60c5", "\u7acb\u5373\u6c9f\u901a"), page("\u804c\u4f4d\u8be6\u60c5", "\u7acb\u5373\u6c9f\u901a", "\u4eca\u65e5\u6c9f\u901a\u6b21\u6570\u5df2\u7528\u5b8c\uff0c\u660e\u5929\u518d\u6765\u5427"), afterMs = 0)
        val c = toolDispatcher(s).execute(call("phone_tap", """{"x":500,"y":500}""")).content
        assertEquals("\u4eca\u65e5\u6c9f\u901a\u6b21\u6570\u5df2\u7528\u5b8c\uff0c\u660e\u5929\u518d\u6765\u5427", c["limitReached"]!!.jsonPrimitive.content)
        assertTrue(c["hint"]!!.jsonPrimitive.content.contains("stop here"))
        val faq = LateScreen({ currentTime }, page("\u5e38\u89c1\u95ee\u9898", "\u6b21\u6570\u5df2\u8fbe\u4e0a\u9650\u600e\u4e48\u529e"), page("\u5e38\u89c1\u95ee\u9898", "\u6b21\u6570\u5df2\u8fbe\u4e0a\u9650\u600e\u4e48\u529e", "\u7b54\u6848"), afterMs = 0)
        assertEquals(null, toolDispatcher(faq).execute(call("phone_tap", """{"x":500,"y":500}""")).content["limitReached"])
    }

    // \u63d0\u793a\u6761\u6765\u5f97\u665a\u4e00\u70b9(\u7b2c\u4e00\u6b21\u770b\u6ca1\u6709\u3001\u91cd\u770b\u65f6\u624d\u6709)\u4e5f\u7b97
    @Test fun lateLimitToastIsCaughtByTheRecheck() = runTest {
        val s = LateScreen({ currentTime }, page("\u5217\u8868"), page("\u5217\u8868", "\u64cd\u4f5c\u8fc7\u4e8e\u9891\u7e41\uff0c\u8bf7\u7a0d\u540e\u518d\u8bd5"), afterMs = EffectTuning.RECHECK_MS / 2)
        val c = toolDispatcher(s).execute(call("phone_tap", """{"x":500,"y":500}""")).content
        assertEquals("\u64cd\u4f5c\u8fc7\u4e8e\u9891\u7e41\uff0c\u8bf7\u7a0d\u540e\u518d\u8bd5", c["limitReached"]!!.jsonPrimitive.content)
    }

    @Test fun stillNothingAfterTheRecheckIsNoEffect() = runTest {
        val s = LateScreen({ currentTime }, page("\u5217\u8868"), page("\u5217\u8868"), afterMs = 0)
        val r = toolDispatcher(s).execute(call("phone_tap", """{"x":500,"y":500}"""))
        assertEquals("no_effect", r.content.kind())
        assertEquals(false, r.changed)
    }

    @Test fun currentAdequateTreeOverridesAnEarlierUnusableRead() = runTest {
        var empty = true
        val s = object : ScreenPort by FakeScreen() {
            private fun current() = if (empty) ScreenSnapshot("empty", "com.x", emptyList(), 1080, 2400)
            else page("\u4e00", "\u4e8c", "\u4e09", "\u56db", "\u4e94", "\u516d")
            override suspend fun snapshot() = current()
            override suspend fun peek() = current()
        }
        val d = toolDispatcher(s)
        assertEquals("unusable", d.execute(call("phone_observe")).content["treeQuality"]!!.jsonPrimitive.content)
        empty = false
        val c = d.execute(call("phone_tap", """{"x":500,"y":500}""")).content
        assertEquals("no_effect", c.kind())
        assertEquals(null, c["effect"]!!.jsonObject["treeBlind"])
    }

    @Test fun portThatAlreadyWaitedIsNotWaitedForAgain() = runTest {
        val s = LateScreen({ currentTime }, page("\u5217\u8868"), page("\u8be6\u60c5", "\u4ef7\u683c", "\u52a0\u5165\u8d2d\u7269\u8f66"), afterMs = 0, result = ActionResult.Ok(changed = true))
        val r = toolDispatcher(s).execute(call("phone_back"))
        assertEquals("done", r.content.kind())
        assertEquals(0, s.settles)
    }

    @Test fun portSaysChangedIsNeverReportedAsNoEffect() = runTest {
        val s = LateScreen({ currentTime }, page("\u5217\u8868"), page("\u5217\u8868"), afterMs = 0, result = ActionResult.Ok(changed = true))
        val c = toolDispatcher(s).execute(call("phone_back")).content
        assertEquals("small_change", c.kind())
        assertEquals("true", c["changed"]!!.jsonPrimitive.content)
    }

    @Test fun portSaysUnchangedButTheInterfaceChangedFollowsTheEffect() = runTest {
        val s = LateScreen({ currentTime }, page("\u5217\u8868"), page("\u8be6\u60c5", "\u4ef7\u683c", "\u52a0\u5165\u8d2d\u7269\u8f66"), afterMs = 0, result = ActionResult.Ok(changed = false))
        val r = toolDispatcher(s).execute(call("phone_back"))
        assertEquals("done", r.content.kind())
        assertEquals(true, r.changed)
        assertEquals("true", r.content["changed"]!!.jsonPrimitive.content)
    }

    @Test fun extraTimePerActionIsBounded() = runTest {
        // \u770b\u4e00\u773c\u8981 2 \u79d2\u7684\u6162\u7aef\u53e3:\u5224\u6548\u679c\u6700\u591a\u591a\u82b1 BUDGET_MS,\u5230\u4e86\u5c31\u6309\u7aef\u53e3\u7684\u4e8b\u5b9e\u4e0b\u7ed3\u8bba
        val s = LateScreen({ currentTime }, page("\u5217\u8868"), page("\u5217\u8868"), afterMs = 0, peekMs = 2_000, result = ActionResult.Ok(changed = true))
        val d = toolDispatcher(s)
        val start = currentTime
        val c = d.execute(call("phone_back")).content
        val spent = currentTime - start
        // \u52a8\u4f5c\u524d\u770b\u4e00\u773c\u3001\u52a8\u4f5c\u540e\u7684\u5224\u65ad\u5404\u6709\u4e0a\u9650
        assertTrue("spent $spent", spent <= EffectTuning.PROBE_MS + EffectTuning.BUDGET_MS)
        assertEquals("small_change", c.kind())
    }
}
