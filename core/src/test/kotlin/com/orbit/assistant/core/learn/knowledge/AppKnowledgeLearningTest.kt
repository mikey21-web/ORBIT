package com.orbit.assistant.core.learn.knowledge

import com.orbit.assistant.core.agent.FailKind
import com.orbit.assistant.core.agent.FakeModel
import com.orbit.assistant.core.agent.RunOutcome
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.StopReason
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.assembly.knownTools
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppKnowledgeLearningTest {
    private val store = KnowledgeStore(KnowledgeStore.loadBundled())
    private val app = store.byPackage("com.taobao.idlefish")!!
    private val facts = "- \u9996\u9875\u9876\u90e8\u7684\u641c\u7d22\u6846\u8fdb\u5165\u641c\u7d22\u9875,\u7ed3\u679c\u5206\u5546\u54c1\u548c\u7528\u6237\u4e24\u4e2a\u6807\u7b7e\u3002\n- \u300c\u6211\u7684\u300d\u9875\u91cc\u7684\u300c\u6211\u53d1\u5e03\u7684\u300d\u5217\u51fa\u81ea\u5df1\u6302\u51fa\u7684\u5546\u54c1\u3002"
    private val unreviewed = TaskState.Succeeded("\u5df2\u67e5\u770b", verified = false, reviewed = false)

    /** [results] \u6bcf\u4e00\u6b65\u7684\u7ed3\u679c;\u9ed8\u8ba4\u90fd\u751f\u6548\u3002 */
    private fun events(vararg results: String = Array(5) { """{"ok":true}""" }, extra: List<RunEvent> = emptyList()): List<RunEvent> {
        val out = mutableListOf<RunEvent>()
        val names = listOf("phone_launch_app", "phone_tap", "phone_tap", "phone_scroll", "phone_tap", "phone_back", "phone_back")
        results.forEachIndexed { i, r ->
            val name = names[i]
            out += RunEvent.ModelReply(i.toLong(), i + 1, "", name,
                if (i == 0) """{"package":"com.taobao.idlefish"}""" else """{"x":500,"y":500}""", null, null, null)
            out += RunEvent.ToolResult((i + 20).toLong(), i + 1, name, r, !r.contains("false") && !r.contains("unchanged"), null)
        }
        return out + extra
    }

    private fun model(reply: String) = FakeModel(ModelReply(listOf(Part.Text(reply)), StopReason.EndTurn, null))
    private fun request(m: FakeModel) = m.requests.single().single().parts.filterIsInstance<Part.Text>().single().text

    private fun draft(m: FakeModel, ev: List<RunEvent>, end: TaskState = unreviewed, outcome: RunOutcome = RunOutcome.Done,
        current: AppKnowledgeDraft? = null, goal: String = "\u67e5\u770b\u95f2\u9c7c") = runBlocking {
        AppKnowledgeDrafter(m).draft(AppRunInput("r1", goal, end, outcome, ev, knownTools()), app, store.builtIn(app.name), current, "d1", 5)
    }

    @Test fun doneRunAddsFactsWithExistingKnowledgeInRequest() {
        val m = model(facts)
        val d = draft(m, events())!!
        assertEquals(AppKnowledgeStage.Draft, d.stage)
        assertEquals("xianyu", d.appName)
        assertEquals("\u95f2\u9c7c", d.display)
        assertEquals(facts, d.markdown)
        assertFalse(d.lesson)
        assertNull(d.revises)
        val req = request(m)
        assertTrue(req, req.contains("\u804a\u4e00\u804a")) // \u5185\u7f6e\u8bf4\u660e\u7684\u6b63\u6587
        assertTrue(req, req.contains("phone_tap"))
    }

    @Test fun nothingWorthAddingYieldsNothing() {
        assertNull(draft(model("NONE"), events()))
        assertNull(draft(model("  "), events()))
    }

    @Test fun repliesThatAreNotAFactListAreRejected() {
        assertNull(draft(model("---\nname: xianyu\n---\n## \u662f\u4ec0\u4e48\n\u95f2\u9c7c\u3002"), events()))
        assertNull(draft(model("- \u641c\u7d22\u9875\u91cc\u70b9 `phone_fly` \u80fd\u98de\u3002"), events()))
        assertNull(draft(model((1..20).joinToString("\n") { "- \u7b2c $it \u6761\u4e8b\u5b9e\u5199\u5728\u8fd9\u91cc\u3002" }), events()))
    }

    @Test fun revisionOfCurrentSupplement() {
        val current = AppKnowledgeDraft("d0", "xianyu", "com.taobao.idlefish", "- \u65e7\u7684\u4e00\u6761\u3002", "r0", AppKnowledgeStage.Trial, 1)
        val m = model(facts)
        val d = draft(m, events(), current = current)!!
        assertEquals("d0", d.revises)
        assertTrue(request(m).contains("\u65e7\u7684\u4e00\u6761"))
        // \u6539\u5b8c\u548c\u539f\u6765\u4e00\u6837:\u4e0d\u7b97\u4fee\u8ba2
        assertNull(draft(model("- \u65e7\u7684\u4e00\u6761\u3002"), events(), current = current))
    }

    @Test fun failureReasonIsSentAsIs() {
        val bad = """{"ok":false,"error":"obscured"}"""
        val m = model("NONE")
        draft(m, events("""{"ok":true}""", bad, bad), TaskState.Failed("\u627e\u4e0d\u5230\u300c\u6211\u53d1\u5e03\u7684\u300d\u5165\u53e3", FailKind.GaveUp), RunOutcome.Unknown)
        assertTrue(request(m), request(m).contains("\u627e\u4e0d\u5230\u300c\u6211\u53d1\u5e03\u7684\u300d\u5165\u53e3"))
        assertTrue(request(m).contains("not_done"))
    }

    @Test fun verifiedNotesAndAPlainDoneRunAskNothing() {
        val verified = AppKnowledgeDraft("d0", "xianyu", "com.taobao.idlefish", "- \u65e7\u7684\u4e00\u6761\u3002", "r0", AppKnowledgeStage.Verified, 1)
        val m = model(facts)
        assertNull(draft(m, events(), current = verified))
        assertTrue(m.requests.isEmpty())
        // \u78d5\u7eca\u7684\u7167\u6837\u8bf7
        val bad = """{"ok":false,"error":"obscured"}"""
        assertTrue(draft(model(facts), events("""{"ok":true}""", bad, bad), current = verified) != null)
    }

    @Test fun olderFullAppMdSupplementCanBeRevised() {
        val old = AppKnowledgeDraft("d0", "xianyu", "com.taobao.idlefish", "---\nname: xianyu\n---\n## \u754c\u9762\n\u9996\u9875\u9876\u90e8\u6709\u641c\u7d22\u5165\u53e3\u3002", "r0", AppKnowledgeStage.Trial, 1)
        assertEquals("- \u9996\u9875\u9876\u90e8\u6709\u641c\u7d22\u5165\u53e3\u3002", AppKnowledgeDrafter.facts(old.markdown))
        val m = model("- \u9996\u9875\u9876\u90e8\u6709\u641c\u7d22\u5165\u53e3\u3002\n- \u300c\u6211\u7684\u300d\u9875\u91cc\u6709\u300c\u6211\u53d1\u5e03\u7684\u300d\u3002")
        assertEquals("d0", draft(m, events(), current = old)!!.revises)
        assertTrue(request(m).contains("- \u9996\u9875\u9876\u90e8\u6709\u641c\u7d22\u5165\u53e3\u3002"))
    }

    @Test fun revisionOnTrialShadowsThePreviousOne() {
        val v1 = AppKnowledgeDraft("v1", "xianyu", "p", "- a", "r", AppKnowledgeStage.Verified, 1)
        val v2 = AppKnowledgeDraft("v2", "xianyu", "p", "- b", "r", AppKnowledgeStage.Trial, 2, revises = "v1")
        assertEquals("v2", AppKnowledgeTrial.inUse(listOf(v1, v2), "xianyu")?.id)
        assertEquals("v1", AppKnowledgeTrial.inUse(listOf(v1, v2.copy(stage = AppKnowledgeStage.Archived)), "xianyu")?.id)
        assertEquals("v1", AppKnowledgeTrial.inUse(listOf(v1, v2.copy(stage = AppKnowledgeStage.Draft)), "xianyu")?.id)
    }

    @Test fun failedAndBumpyRunsLearnLessons() {
        val bad = """{"ok":false,"error":"obscured"}"""
        val ok = """{"ok":true}"""
        // \u6ca1\u529e\u6210:\u653e\u5f03\u6216\u6b65\u6570\u7528\u5b8c\u7684,\u52a8\u8fc7\u51e0\u6b65\u5c31\u5b66
        val gaveUp = model(facts)
        val lesson = draft(gaveUp, events(ok, bad, ok), TaskState.Failed("\u627e\u4e0d\u5230\u300c\u6211\u53d1\u5e03\u7684\u300d\u5165\u53e3", FailKind.GaveUp), RunOutcome.Unknown)!!
        assertTrue(lesson.lesson)
        val req = request(gaveUp)
        assertTrue(req, req.contains("\u6ca1\u529e\u6210") && req.contains("obscured"))
        assertTrue(draft(model(facts), events(ok, ok, ok), TaskState.Succeeded("\u53ea\u770b\u4e86\u4e00\u90e8\u5206", verified = false, reviewed = false), RunOutcome.Partial)!!.lesson)
        // \u529e\u6210\u4e86\u4f46\u78d5\u7eca:\u52a8\u4f5c\u4e0d\u591f\u6570\u4e5f\u5b66
        val bumpy = draft(model(facts), events(ok, bad, bad))!!
        assertTrue(bumpy.lesson)
        assertTrue(draft(model(facts), events(ok, ok, ok, ok, ok, ok, ok), unreviewed)!!.lesson) // \u8fd4\u56de\u4e86\u4e24\u6b21
    }

    @Test fun runsThatTeachNothingAboutTheAppAskNoModel() {
        val ok = """{"ok":true}"""
        val cases = listOf(
            Triple(events(), TaskState.Cancelled as TaskState, RunOutcome.Unknown),
            Triple(events(), unreviewed, RunOutcome.Unknown),
            Triple(events(), TaskState.Succeeded("ok", verified = false, note = "x"), RunOutcome.Done), // \u6838\u67e5\u8dd1\u8fc7\u6ca1\u901a\u8fc7
            Triple(events(), TaskState.Failed("\u6a21\u578b\u51fa\u9519", FailKind.Model), RunOutcome.Unknown),
            Triple(events(ok, ok, ok), unreviewed, RunOutcome.Done), // \u987a\u5229\u529e\u6210\u3001\u52a8\u4f5c\u592a\u5c11
            Triple(events(ok, ok), TaskState.Failed("x", FailKind.GaveUp), RunOutcome.Unknown), // \u4e00\u4e24\u6b65\u5c31\u505c\u4e0b
            Triple(events(extra = listOf(RunEvent.Takeover(50, "login", "skipped", 10, 0))), unreviewed, RunOutcome.Done),
            Triple(events(extra = listOf(RunEvent.Takeover(50, "payment", "user_finished", 10, 4))), unreviewed, RunOutcome.Done),
            Triple(events(extra = listOf(RunEvent.Replay(50, "r", 1, 3, true, ""))), unreviewed, RunOutcome.Done),
        )
        for ((ev, end, outcome) in cases) {
            val m = model(facts)
            assertNull("$end $outcome", draft(m, ev, end, outcome))
            assertTrue("$end $outcome", m.requests.isEmpty())
        }
    }

    @Test fun touchedAppsAreThoseActedIn() {
        val ev = events() + listOf(
            RunEvent.ModelReply(80, 9, "", "phone_launch_app", """{"package":"com.tencent.mm"}""", null, null, null),
            RunEvent.ToolResult(81, 9, "phone_launch_app", """{"ok":true}""", true, null),
            RunEvent.ModelReply(82, 10, "", "phone_launch_app", """{"package":"com.unknown.app"}""", null, null, null),
            RunEvent.ToolResult(83, 10, "phone_launch_app", """{"ok":true}""", true, null),
        )
        assertEquals(listOf("xianyu", "wechat"), AppKnowledgeDrafter.touched(ev, knownTools(), store).map { it.name })
    }

    @Test fun lessonsNeedTwoBadTrialsInARow() {
        val done = AppKnowledgeDraft("d1", "xianyu", "p", facts, "r", AppKnowledgeStage.Trial, 1)
        assertEquals(AppKnowledgeStage.Verified, AppKnowledgeTrial.next(done, good = true).stage)
        assertEquals(AppKnowledgeStage.Archived, AppKnowledgeTrial.next(done, good = false).stage)
        val lesson = done.copy(lesson = true)
        val once = AppKnowledgeTrial.next(lesson, good = false)
        assertEquals(AppKnowledgeStage.Trial, once.stage)
        assertEquals(AppKnowledgeStage.Archived, AppKnowledgeTrial.next(once, good = false).stage)
        assertEquals(AppKnowledgeStage.Verified, AppKnowledgeTrial.next(once, good = true).stage)
    }
}
