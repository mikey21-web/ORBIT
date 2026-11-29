package com.orbit.assistant.core.agent

import com.orbit.assistant.core.action.ActionExecutor
import com.orbit.assistant.core.action.ActionRecorder
import com.orbit.assistant.core.assembly.toolDispatcher
import com.orbit.assistant.core.safety.gate.ConfirmationGate
import com.orbit.assistant.core.safety.guard.OperationGuards
import com.orbit.assistant.core.run.record.RunSink
import com.orbit.assistant.core.testing.BATCHABLE
import com.orbit.assistant.core.tool.FakeScreen
import com.orbit.assistant.core.tool.Until
import com.orbit.assistant.core.screen.uistate.PageDialog
import com.orbit.assistant.core.screen.uistate.ScreenPort
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import com.orbit.assistant.core.screen.uistate.UiElement
import com.orbit.assistant.core.screen.uistate.UiWindowTree
import com.orbit.assistant.core.screen.uistate.WebInfo
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** \u4e00\u5c4f\u7684\u6837\u5b50:\u5305\u540d\u3001\u5143\u7d20\u540d\u5b57\u3001\u7a97\u53e3(\u7f16\u53f7, \u7c7b\u578b, \u5305\u540d)\u3001\u9875\u9762\u3002 */
private data class Look(
    val pkg: String = "com.x",
    val names: List<String> = listOf("\u641c\u7d22\u6846"),
    val windows: List<Triple<Int, String, String>> = listOf(Triple(1, "application", "com.x")),
    val web: WebInfo? = null,
)

/** \u5c4f\u5e55\u6309\u865a\u62df\u65f6\u95f4\u6362:[frames] \u662f (\u4ece\u7b2c\u51e0\u6beb\u79d2\u8d77, \u6837\u5b50),\u8bfb\u5c4f\u51e0\u6b21\u90fd\u4e0d\u5f71\u54cd\u770b\u5230\u4ec0\u4e48\u3002 */
private class TimedScreen(private val now: () -> Long, vararg val frames: Pair<Long, Look>) : ScreenPort by FakeScreen() {
    val calls = mutableListOf<String>()
    var stableCalls = 0
    var changeCalls = 0
    private var reads = 0
    private fun current(): Look = frames.last { it.first <= now() }.second
    private fun build(id: String): ScreenSnapshot {
        val l = current()
        return ScreenSnapshot(id, l.pkg, l.names.mapIndexed { i, n ->
            UiElement("@e${i + 1}", "button", n, 540, 100 + i * 100, listOf(0, i * 40, 999, i * 40 + 30), null, true, false, false)
        }, 1080, 2400, web = l.web, windows = l.windows.map { (id, type, p) -> UiWindowTree(id, type, 0, null, p, true, true, emptyList()) })
    }
    override suspend fun snapshot(): ScreenSnapshot = build("p${++reads}")
    override suspend fun peek(): ScreenSnapshot = build("peek")
    override suspend fun back() = com.orbit.assistant.core.screen.uistate.ActionResult.Ok(changed = true).also { calls += "back" }
    override suspend fun waitStable(timeoutMs: Long): Boolean { stableCalls++; return true }
    override suspend fun awaitChange(timeoutMs: Long): Boolean { changeCalls++; kotlinx.coroutines.delay(timeoutMs); return false }
}

class BatchWaitTest {
    private val sink = object : RunSink { override fun event(e: com.orbit.assistant.core.run.record.RunEvent) {} }
    private fun JsonObject.s(k: String) = this[k]!!.jsonPrimitive.content
    private fun JsonObject.entries() = this["steps"]!!.jsonArray.map { it.jsonObject }
    private fun JsonObject.wait() = this["wait"]!!.jsonObject

    private fun TestScope.runner(s: ScreenPort, steer: () -> Boolean = { false }): BatchRunner {
        val d = toolDispatcher(s)
        val clock = { testScheduler.currentTime }
        return BatchRunner(d, OperationGuards(), ActionExecutor(d, OperationGuards(), ConfirmationGate(), gate = {}, recorder = ActionRecorder(sink, clock)), steerWaiting = steer)
    }
    private fun back(until: Until? = null) = BatchStep("phone_back", "{}", until)

    private val loading = Look(names = listOf("\u52a0\u8f7d\u4e2d"))
    private val results = Look(names = listOf("\u641c\u7d22\u7ed3\u679c", "\u7b2c\u4e00\u6761"))

    @Test fun conditionMetAfterSomePollsContinuesWithoutTheModel() = runTest {
        val s = TimedScreen({ testScheduler.currentTime }, 0L to loading, 2_600L to results)
        val r = runner(s)
        val out = r.run(listOf(back(Until(appears = "\u641c\u7d22\u7ed3\u679c")), back()), "c1").content
        assertEquals("true", out.s("ok"))
        assertEquals(listOf("back", "back"), s.calls)
        val w = out.entries()[0].wait()
        assertEquals("true", w.s("met"))
        assertTrue(w["waited_ms"]!!.jsonPrimitive.long in 2_600L..3_200L)
        assertTrue(s.changeCalls >= 3)
        assertEquals(w["waited_ms"]!!.jsonPrimitive.long, r.waitedMs)
    }

    @Test fun timeoutStopsWithReasonAndTheCondition() = runTest {
        val s = TimedScreen({ testScheduler.currentTime }, 0L to loading)
        val out = runner(s).run(listOf(back(Until(appears = "\u641c\u7d22\u7ed3\u679c", timeoutMs = 3_000)), back()), "c1").content
        assertEquals("expectation_unmet", out.s("reason"))
        val last = out.entries().last()
        assertEquals("\u641c\u7d22\u7ed3\u679c", last.s("expect"))
        assertEquals("timeout", last.wait().s("stopped"))
        assertTrue(last.wait()["waited_ms"]!!.jsonPrimitive.long >= 3_000)
        assertEquals(listOf("back"), s.calls)
    }

    @Test fun popupInTheSameAppStopsEarly() = runTest {
        val dialog = loading.copy(windows = listOf(Triple(1, "application", "com.x"), Triple(2, "application", "com.x")))
        val s = TimedScreen({ testScheduler.currentTime }, 0L to loading, 1_000L to dialog)
        val out = runner(s).run(listOf(back(Until(appears = "\u641c\u7d22\u7ed3\u679c")), back()), "c1").content
        assertEquals("popup", out.s("reason"))
        val w = out.entries().last().wait()
        assertEquals("popup", w.s("stopped"))
        assertTrue(w["waited_ms"]!!.jsonPrimitive.long < 3_000)
        assertEquals(listOf("back"), s.calls)
    }

    @Test fun anotherPackagesWindowIsASystemDialog() = runTest {
        val permission = loading.copy(windows = listOf(Triple(1, "application", "com.x"), Triple(7, "application", "android.permission.ui")))
        val s = TimedScreen({ testScheduler.currentTime }, 0L to loading, 500L to permission)
        val out = runner(s).run(listOf(back(Until(appears = "\u641c\u7d22\u7ed3\u679c"))), "c1").content
        assertEquals("system_dialog", out.s("reason"))
    }

    @Test fun appSwitchStopsEarlyUnlessItIsTheAppWaitedFor() = runTest {
        val other = Look(pkg = "com.other", names = listOf("\u522b\u7684"), windows = listOf(Triple(3, "application", "com.other")))
        val s = TimedScreen({ testScheduler.currentTime }, 0L to loading, 800L to other)
        val out = runner(s).run(listOf(back(Until(appears = "\u641c\u7d22\u7ed3\u679c")), back()), "c1").content
        assertEquals("app_switched", out.s("reason"))
        assertTrue(out.entries().last().wait()["waited_ms"]!!.jsonPrimitive.long < 2_000)
        val s2 = TimedScreen({ testScheduler.currentTime }, 0L to loading, 800L to other)
        val ok = runner(s2).run(listOf(back(Until(place = "com.other")), back()), "c2").content
        assertEquals("true", ok.s("ok"))
        assertEquals("true", ok.entries()[0].wait().s("met"))
    }

    @Test fun pageDialogStopsAtOnce() = runTest {
        val page = WebInfo("https://a.example/", "A", "t1", 200)
        val s = TimedScreen({ testScheduler.currentTime },
            0L to Look(pkg = "a.example", windows = emptyList(), web = page),
            700L to Look(pkg = "a.example", names = emptyList(), windows = emptyList(), web = page.copy(dialog = PageDialog(PageDialog.ALERT, "hi"))))
        val out = runner(s).run(listOf(back(Until(appears = "\u5b8c\u6210"))), "c1").content
        assertEquals("popup", out.s("reason"))
    }

    @Test fun webAddressChangeIsNotAnAppSwitch() = runTest {
        val page = WebInfo("https://a.example/", "A", "t1", 200)
        val s = TimedScreen({ testScheduler.currentTime },
            0L to Look(pkg = "a.example", windows = emptyList(), web = page),
            700L to Look(pkg = "b.example", names = listOf("\u5b8c\u6210"), windows = emptyList(), web = page.copy(url = "https://b.example/done")))
        val out = runner(s).run(listOf(back(Until(appears = "\u5b8c\u6210"))), "c1").content
        assertEquals("true", out.s("ok"))
        val s2 = TimedScreen({ testScheduler.currentTime },
            0L to Look(pkg = "a.example", windows = emptyList(), web = page),
            700L to Look(pkg = "b.example", windows = emptyList(), web = page.copy(url = "https://b.example/done")))
        assertEquals("true", runner(s2).run(listOf(back(Until(place = "/done"))), "c2").content.s("ok"))
    }

    @Test fun expectAloneStillWorksAndTextAlreadyThereMatchesAtOnce() = runTest {
        val (steps, problem) = BatchRunner.parse("""{"steps":[{"tool":"phone_back","args":{},"expect":"\u641c\u7d22\u7ed3\u679c"}]}""", BATCHABLE.toSet(), BATCHABLE)
        assertNull(problem)
        assertEquals(Until(appears = "\u641c\u7d22\u7ed3\u679c", timeoutMs = Until.DEFAULT_MS), steps!!.single().until)
        val s = TimedScreen({ testScheduler.currentTime }, 0L to results)
        val out = runner(s).run(steps, "c1").content
        assertEquals("true", out.s("ok"))
        assertEquals(0L, out.entries()[0].wait()["waited_ms"]!!.jsonPrimitive.long)
        // \u4e0d\u5e26\u6761\u4ef6\u7684\u6b65\u4e0d\u7b49,\u7ed3\u679c\u91cc\u4e5f\u6ca1\u6709 wait
        val plain = runner(TimedScreen({ testScheduler.currentTime }, 0L to results)).run(listOf(back(), back()), "c2").content
        assertTrue(plain.entries().all { it["wait"] == null })
    }

    @Test fun waitsForTextToGo() = runTest {
        val s = TimedScreen({ testScheduler.currentTime }, 0L to loading, 1_500L to results)
        val out = runner(s).run(listOf(back(Until(gone = "\u52a0\u8f7d\u4e2d")), back()), "c1").content
        assertEquals("true", out.s("ok"))
        assertTrue(out.entries()[0].wait()["waited_ms"]!!.jsonPrimitive.long >= 1_500)
        // \u4ec0\u4e48\u90fd\u8bfb\u4e0d\u5230\u4e0d\u7b97\u300c\u5df2\u7ecf\u6ca1\u4e86\u300d
        val blank = TimedScreen({ testScheduler.currentTime }, 0L to Look(names = emptyList()))
        assertEquals("expectation_unmet", runner(blank).run(listOf(back(Until(gone = "\u52a0\u8f7d\u4e2d", timeoutMs = 2_000))), "c2").content.s("reason"))
    }

    @Test fun waitsForAStableScreenThroughThePort() = runTest {
        val s = TimedScreen({ testScheduler.currentTime }, 0L to results)
        val out = runner(s).run(listOf(back(Until(stable = true))), "c1").content
        assertEquals("true", out.s("ok"))
        assertTrue(s.stableCalls >= 1)
        assertEquals("true", out.entries()[0].wait().s("met"))
    }

    @Test fun newMessageCutsTheWaitShort() = runTest {
        var steer = false
        val s = TimedScreen({ testScheduler.currentTime }, 0L to loading)
        val r = runner(s) { steer || (testScheduler.currentTime >= 1_000).also { steer = it } }
        val out = r.run(listOf(back(Until(appears = "\u641c\u7d22\u7ed3\u679c")), back(), back()), "c1").content
        assertEquals(BatchRunner.NEW_MESSAGE, out.s("reason"))
        assertEquals(listOf("back"), s.calls)
        val e = out.entries()
        assertEquals("new_message", e[0].wait().s("stopped"))
        assertTrue(e[0].wait()["waited_ms"]!!.jsonPrimitive.long < 2_000)
        assertEquals(listOf(BatchRunner.NEW_MESSAGE, BatchRunner.NEW_MESSAGE), e.drop(1).map { it.s("error") })
        assertEquals(1, out["completed"]!!.jsonPrimitive.int)
        // \u6700\u540e\u4e00\u6b65\u7684\u7b49\u5f85\u88ab\u6253\u65ad:\u505c\u5728\u8fd9\u4e00\u6b65,\u8bf4\u6e05\u695a\u662f\u7b49\u5f85\u88ab\u6253\u65ad
        var steer2 = false
        val last = runner(TimedScreen({ testScheduler.currentTime }, 0L to loading)) { steer2 || (testScheduler.currentTime >= 1_000).also { steer2 = it } }
            .run(listOf(back(Until(appears = "\u641c\u7d22\u7ed3\u679c"))), "c2").content
        assertEquals(BatchRunner.NEW_MESSAGE, last.s("reason"))
        assertTrue(last.s("message"), "waiting for its condition was cut short" in last.s("message"))
        assertEquals("false", last.s("counts_as_failure"))
    }

    @Test fun parseChecksTheWaitFields() {
        val avail = BATCHABLE.toSet()
        fun p(step: String) = BatchRunner.parse("""{"steps":[{"tool":"phone_back","args":{},$step}]}""", avail, BATCHABLE)
        assertEquals(Until(gone = "\u52a0\u8f7d\u4e2d", place = "com.x", stable = true, timeoutMs = 12_500),
            p(""""expect_gone":"\u52a0\u8f7d\u4e2d","expect_app":"com.x","wait_stable":true,"timeout_s":12.5""").first!!.single().until)
        assertTrue(p(""""timeout_s":5""").second!!.contains("only goes with"))
        assertTrue(p(""""expect":"x","timeout_s":30""").second!!.contains("1-20"))
        assertTrue(p(""""expect":"x","timeout_s":"5"""").second!!.contains("timeout_s"))
        assertTrue(p(""""wait_stable":"yes"""").second!!.contains("wait_stable"))
        assertTrue(p(""""expect_gone":"  """").second!!.contains("expect_gone"))
        assertNull(p(""""wait_stable":false""").first!!.single().until)
        assertTrue(p(""""until":{}""").second!!.contains("unknown field"))
    }
}
