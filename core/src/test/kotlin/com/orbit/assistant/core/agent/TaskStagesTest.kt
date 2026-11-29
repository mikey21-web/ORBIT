package com.orbit.assistant.core.agent

import com.orbit.assistant.core.assembly.toolDispatcher
import com.orbit.assistant.core.learn.knowledge.KnowledgeStore
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.StopReason
import com.orbit.assistant.core.screen.observation.Place
import com.orbit.assistant.core.tool.ToolExecution
import com.orbit.assistant.core.tool.Verb
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import com.orbit.assistant.core.testing.answerReply
import com.orbit.assistant.core.tool.FakeScreen
import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.core.screen.uistate.ScreenPort
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class TaskStagesTest {
    private val coffee = "\u6211\u4eca\u5929\u7ea6\u4e86\u670b\u53cb\u53bb\u5929\u76ee\u91cc\u559d\u5496\u5561\uff0c\u5e2e\u6211\u5728\u9ad8\u5fb7\u641c\u7d22\u67e5\u770b\u8be6\u7ec6\u5730\u5740\uff0c\u6253\u5f00\u5927\u4f17\u70b9\u8bc4\uff0c\u627e\u9644\u8fd1 1 \u516c\u91cc\u5185\u7684\u5496\u5561\u9986\uff0c\u627e\u4eba\u6c14\u6700\u9ad8\u7684\u90a3\u5bb6\u8bb0\u4e0b\u5e97\u540d\uff0c\u518d\u53bb\u5c0f\u7ea2\u4e66\u603b\u7ed3\u524d\u4e94\u6761\u7b14\u8bb0\uff0c\u770b\u770b\u5927\u5bb6\u63a8\u8350\u8fd9\u5bb6\u5e97\u7684\u54ea\u6b3e\u5496\u5561\u3002"
    private val amap = "com.autonavi.minimap"
    private val dianping = "com.dianping.v1"
    private val xhs = "com.xingin.xhs"
    // Ordinary words in the coffee request can also be launcher app names.
    private val installed = listOf(amap to "\u9ad8\u5fb7\u5730\u56fe", dianping to "\u5927\u4f17\u70b9\u8bc4", xhs to "\u5c0f\u7ea2\u4e66",
        "example.search" to "\u641c\u7d22", "example.notes" to "\u7b14\u8bb0")
    private fun stages(words: String) = TaskStages().apply { prepare(words, emptyList(), emptyList()) }

    @Test fun coffeeFollowsTaskToolsWithoutAnyProgressReports() = runTest {
        var pkg = "android"
        val screen = object : ScreenPort by FakeScreen() {
            override suspend fun openApp(packageName: String, cold: Boolean): ActionResult {
                pkg = packageName
                return ActionResult.Ok()
            }
            override suspend fun snapshot() = ScreenSnapshot("page", pkg, emptyList(), 1080, 2400)
            override suspend fun peek() = snapshot()
        }
        fun launch(p: String) = ModelReply(listOf(Part.ToolCall(p, "phone_launch_app", """{"package":"$p"}""")), StopReason.ToolUse, null)
        val model = FakeModel(launch(amap), launch(dianping), launch(xhs), answerReply("\u67e5\u8be2\u7ed3\u675f"))
        val seen = mutableListOf<String>()
        lateinit var tracker: TaskStages
        tracker = TaskStages { seen += tracker.current!!.compact }
        val end = AgentLoop(model, toolDispatcher(screen), "base", stages = tracker, reviewFinalAnswer = false,
            installedApps = { installed }, knowledge = KnowledgeStore(KnowledgeStore.loadBundled())).run(coffee)
        assertTrue(end.toString(), end is TaskState.Succeeded)
        assertEquals(listOf("1/3 \u9ad8\u5fb7", "2/3 \u70b9\u8bc4", "3/3 \u5c0f\u7ea2\u4e66"), seen)
        assertEquals(4, model.requests.size)
    }

    @Test fun incidentalAppNamesAreNotNavigationButGenuinelyNamedNotesStillCount() {
        fun first(words: String, apps: List<Pair<String, String>> = installed): String? =
            TaskStages().apply { prepare(words, apps, emptyList()) }.current?.compact
        assertEquals("1/3 \u9ad8\u5fb7", first(coffee))
        assertEquals("1/3 \u9ad8\u5fb7", first(coffee, installed.filter { it.second != "\u7b14\u8bb0" }))
        assertEquals("1/3 \u9ad8\u5fb7", first(coffee, installed.filter { it.second != "\u641c\u7d22" }))
        assertEquals("1/2 \u7b14\u8bb0", first("\u6253\u5f00\u7b14\u8bb0\u5199\u63d0\u7eb2\uff0c\u518d\u53bb\u5c0f\u7ea2\u4e66\u67e5\u8d44\u6599"))
        assertEquals("1/3 \u9ad8\u5fb7", first("\u9ad8\u5fb7 \u70b9\u8bc4 \u5c0f\u7ea2\u4e66"))
        assertNull(first("\u5728\u9ad8\u5fb7\u6216\u5927\u4f17\u70b9\u8bc4\u627e\u5e97\uff0c\u518d\u53bb\u5c0f\u7ea2\u4e66\u67e5\u8d44\u6599"))
        assertNull(first("\u770b\u770b\u9ad8\u5fb7\u3001\u5927\u4f17\u70b9\u8bc4\u548c\u5c0f\u7ea2\u4e66\u6709\u4ec0\u4e48\u533a\u522b"))
        assertNull(first("\u6bd4\u8f83\u4e00\u4e0b\u9ad8\u5fb7\u3001\u5927\u4f17\u70b9\u8bc4\u3001\u5c0f\u7ea2\u4e66\u7684\u533a\u522b"))
    }

    @Test fun fallbackCanAdvanceAcrossKnownAppsEvenWhenTheModelNeverReportsAStage() = runTest {
        val tracker = stages("\u5e2e\u6211\u67e5\u4e2a\u9002\u5408\u89c1\u9762\u7684\u5496\u5561\u9986")
        val model = FakeModel(answerReply("""[
            {"goal":"\u786e\u8ba4\u5730\u5740","label":"\u67e5\u5740","app":"\u9ad8\u5fb7\u5730\u56fe"},
            {"goal":"\u9009\u5496\u5561\u9986","label":"\u9009\u5e97","app":"\u5927\u4f17\u70b9\u8bc4"},
            {"goal":"\u770b\u7b14\u8bb0","label":"\u653b\u7565","app":"\u5c0f\u7ea2\u4e66"},
            {"goal":"\u6574\u7406\u63a8\u8350","label":"\u6c47\u603b","app":"\u5c0f\u7ea2\u4e66"}]"""))
        tracker.planIfNeeded("\u5e2e\u6211\u67e5\u4e2a\u9002\u5408\u89c1\u9762\u7684\u5496\u5561\u9986", model)
        fun observe(pkg: String, ok: Boolean = true) = tracker.action(Verb.Observe, buildJsonObject {},
            ToolExecution(buildJsonObject { put("ok", ok) }, place = Place.app(pkg)))
        assertEquals("1/4 \u67e5\u5740", tracker.current?.compact)
        observe(amap)
        observe(xhs)
        observe(dianping, ok = false)
        assertEquals("1/4 \u67e5\u5740", tracker.current?.compact)
        observe(dianping)
        assertEquals("2/4 \u9009\u5e97", tracker.current?.compact)
        observe(amap)
        observe(xhs)
        repeat(3) { observe(xhs) }
        assertEquals("3/4 \u653b\u7565", tracker.current?.compact)
        tracker.reported(4)
        assertEquals("4/4 \u6c47\u603b", tracker.current?.compact)
    }

    @Test fun onlyTaskOwnedEvidenceOfNextAppCanAdvanceAnExplicitPlan() {
        val tracker = stages(coffee)
        fun launch(p: String, failed: Boolean = false) = tracker.action(Verb.LaunchApp,
            buildJsonObject { put("package", p) }, ToolExecution(buildJsonObject { put("ok", !failed) }))
        fun observe(place: Place) = tracker.action(Verb.Observe, buildJsonObject {},
            ToolExecution(buildJsonObject { put("ok", true) }, place = place))
        launch(xhs)
        launch(dianping, failed = true)
        launch("android")
        tracker.reported(2)
        observe(Place.site(dianping))
        assertEquals(1, tracker.current!!.number)
        observe(Place.app(dianping))
        launch(amap)
        assertEquals("2/3 \u70b9\u8bc4", tracker.current!!.compact)
        launch(xhs)
        assertEquals("3/3 \u5c0f\u7ea2\u4e66", tracker.current!!.compact)
        assertEquals("1/3 \u9ad8\u5fb7", stages(coffee).current!!.compact)
    }

    @Test fun usesNamedOrderAliasesAndTheLocalRailwayAction() {
        assertEquals("1/3 \u67e5\u7968", stages("\u5148\u5728\u94c1\u8def12306\u67e5\u4f59\u7968\uff0c\u518d\u53bb\u643a\u7a0b\u770b\u9152\u5e97\uff0c\u6700\u540e\u53bb\u5c0f\u7ea2\u4e66\u627e\u653b\u7565").current?.compact)
        assertEquals("1/2 \u9000\u7968", stages("\u752812306\u9000\u7968\uff0c\u518d\u53bb\u643a\u7a0b\u8ba2\u9152\u5e97").current?.compact)
        assertEquals("1/2", stages("12306 → \u643a\u7a0b").current?.compact)
        assertEquals("\u94c1\u8def12306", stages("12306 → \u643a\u7a0b").current?.detail)
        assertEquals("1/2 \u643a\u7a0b", stages("\u643a\u7a0b → 12306").current?.compact)
        assertEquals("1/3 \u9ad8\u5fb7", stages("\u6309\u9ad8\u5fb7\u3001\u5927\u4f17\u70b9\u8bc4\u3001\u5c0f\u7ea2\u4e66\u7684\u987a\u5e8f\u67e5\u5496\u5561\u9986").current?.compact)
        assertEquals("1/3 \u67e5\u7968", stages("12306 \u67e5\u7968\uff0c\u643a\u7a0b\u770b\u9152\u5e97\uff0c\u5c0f\u7ea2\u4e66\u627e\u653b\u7565").current?.compact)
        assertEquals("1/2 \u67e5\u8be2", stages("12306 \u770b\u9000\u7968\u89c4\u5219\uff0c\u643a\u7a0b\u770b\u9152\u5e97").current?.compact)
        assertNull(stages("\u9ad8\u5fb7\u3001\u5927\u4f17\u70b9\u8bc4\u3001\u5c0f\u7ea2\u4e66\u54ea\u4e2a\u66f4\u597d\u7528\uff1f").current)
        assertNull(stages("\u53ef\u4ee5\u7528\u643a\u7a0b\u6216\u8005\u5c0f\u7ea2\u4e66\u67e5\u653b\u7565").current)
        assertNull(stages("\u6253\u5f00\u643a\u7a0b\u4e4b\u524d\u5148\u53bb\u5c0f\u7ea2\u4e66\u627e\u653b\u7565").current)
        assertNull(stages("\u770b\u770b\u643a\u7a0b\u548c\u5c0f\u7ea2\u4e66\u7684\u533a\u522b").current)
        val tracker = TaskStages()
        tracker.prepare("\u7528\u8f7b\u7b14\u8bb0\u5199\u63d0\u7eb2\uff0c\u518d\u6253\u5f00\u6708\u5386\u9009\u65e5\u671f", listOf("example.notes" to "\u8f7b\u7b14\u8bb0", "example.cal" to "\u6708\u5386"), emptyList())
        assertEquals("1/2 \u8f7b\u7b14\u8bb0", tracker.current?.compact)
    }

    @Test fun ambiguousTaskUsesOneToolFreePlanAndCanChangeOutcomeWithinOneApp() = runTest {
        fun wait(step: Int, say: String) = ModelReply(listOf(Part.Text(say), Part.ToolCall("c$step", "wait", """{"seconds":0.1}""")), StopReason.ToolUse, null)
        val model = FakeModel(wait(1, "\u5f00\u59cb"), answerReply("""[{"label":"\u67e5\u7968","goal":"\u67e5\u5217\u8f66\u4f59\u7968"},{"label":"\u6bd4\u4ef7","goal":"\u6bd4\u8f83\u7968\u4ef7"}]"""),
            wait(2, """<task_progress>{"stage":2}</task_progress>\u5f00\u59cb\u6bd4\u4ef7"""), answerReply("\u5df2\u6574\u7406"))
        val seen = mutableListOf<String>()
        lateinit var tracker: TaskStages
        tracker = TaskStages { seen += tracker.current!!.compact }
        val end = AgentLoop(model, toolDispatcher(FakeScreen()), "base", stages = tracker, reviewFinalAnswer = false).run("\u5e2e\u6211\u5b89\u6392\u5468\u672b\u7684\u51fa\u884c")
        assertTrue(end.toString(), end is TaskState.Succeeded)
        assertEquals(listOf("1/2 \u67e5\u7968", "2/2 \u6bd4\u4ef7"), seen)
        assertEquals(emptyList<String>(), model.offeredTools[1])
        assertTrue(model.requests[2].last().parts.filterIsInstance<Part.Text>().any { "\u6bd4\u8f83\u7968\u4ef7" in it.text })
        assertTrue(CompletionPlanBlock.extract("""<task_progress>{"stage":2}</task_progress>""").updates.isEmpty())
    }

    @Test fun missingOrMalformedPlansNeverInventTotalsAndUnknownLabelsStayOffChip() = runTest {
        for (raw in listOf("bad", "[]", """[{"label":"\u67e5\u7968"}]""")) {
            val tracker = stages("\u67e5\u4e00\u67e5")
            val model = FakeModel(answerReply(raw))
            repeat(2) { tracker.planIfNeeded("\u67e5\u4e00\u67e5", model) }
            assertNull(tracker.current)
            assertEquals(1, model.requests.size)
        }
        val tracker = stages("\u67e5\u4e00\u67e5")
        tracker.planIfNeeded("\u67e5\u4e00\u67e5", FakeModel(answerReply("""[{"goal":"\u7b2c\u4e00\u6bb5","label":"\u5f20\u5148\u751f"},{"goal":"\u7b2c\u4e8c\u6bb5","label":"\u6838\u5bf9"}]""")))
        assertEquals("1/2", tracker.current!!.compact)
        for (n in listOf(0, 3, 1)) tracker.reported(n)
        assertEquals(1, tracker.current!!.number)
        tracker.reported(2)
        tracker.reported(1)
        assertEquals(2, tracker.current!!.number)
    }
}
