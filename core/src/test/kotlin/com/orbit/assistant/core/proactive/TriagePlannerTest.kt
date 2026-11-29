package com.orbit.assistant.core.proactive

import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TriagePlannerTest {
    private val day = 86_400_000L
    private val t0 = 100 * day + 3_600_000L

    private fun rec(key: String, pkg: String, posted: Long = t0) = NoticeRecord(key, pkg, posted, "t", "x")

    private fun snap(vararg r: NoticeRecord) = NoticeInbox.Snapshot(r.toList(), 0, 0, 0)

    private fun planner() = TriagePlanner(zone = { ZoneOffset.UTC })

    private val send = { pkg: String -> TriagePlan.Send(pkg) }

    // ---- decide:\u7eaf\u51fd\u6570 ----

    @Test fun lockedNeverSendsNorWaits() {
        val p = mapOf("a" to PendingApp(0, 8))
        assertEquals(TriagePlan.Idle(TriagePlan.Why.Locked), TriagePlanner.decide(false, false, true, p, 1_000_000))
    }

    @Test fun busyWaitsBudgetStopsNothingIsIdle() {
        val p = mapOf("a" to PendingApp(0, 8))
        assertEquals(TriagePlan.Idle(TriagePlan.Why.Busy), TriagePlanner.decide(true, true, true, p, 1_000_000))
        assertEquals(TriagePlan.Idle(TriagePlan.Why.BudgetUsedUp), TriagePlanner.decide(true, false, false, p, 1_000_000))
        assertEquals(TriagePlan.Idle(TriagePlan.Why.Nothing), TriagePlanner.decide(true, false, true, emptyMap(), 1_000_000))
    }

    @Test fun batchesAfterTheWindowOrWhenFull() {
        val now = 1_000_000L
        val young = mapOf("a" to PendingApp(now - 5_000, 3), "b" to PendingApp(now - 1_000, 1))
        assertEquals(TriagePlan.WaitUntil(now - 5_000 + TriagePlanner.WINDOW_MS), TriagePlanner.decide(true, false, true, young, now))
        val full = young + ("b" to PendingApp(now - 1_000, 8))
        assertEquals(send("b"), TriagePlanner.decide(true, false, true, full, now))
        val old = mapOf("a" to PendingApp(now - 30_000, 1), "b" to PendingApp(now - 40_000, 1))
        assertEquals("\u5148\u5230\u70b9\u7684\u5148\u53d1", send("b"), TriagePlanner.decide(true, false, true, old, now))
    }

    // ---- \u72b6\u6001 ----

    @Test fun batchesArePerAppAndAtMostEight() {
        val p = planner()
        val recs = (1..10).map { rec("a$it", "com.a", t0 + it) } + (1..3).map { rec("b$it", "com.b", t0 + it) }
        p.sync(snap(*recs.toTypedArray()), t0)
        assertEquals(TriagePlan.Send("com.a"), p.plan(true, false, true, t0))
        val batch = p.begin("com.a")
        assertEquals(8, batch.size)
        assertTrue(batch.all { it.record.packageName == "com.a" })
        assertEquals((1..8).map { "a$it" }, batch.map { it.record.key })
        assertEquals(TriagePlan.Idle(TriagePlan.Why.InFlight), p.plan(true, false, true, t0))
        assertEquals(TriageCounts(pending = 5, sending = 8), p.counts())
    }

    @Test fun surfaceIsCappedPerAppPerDay() {
        assertEquals(10, TriagePlanner.SURFACE_CAP_PER_APP)
        val p = planner()
        val a = (1..11).map { rec("a$it", "com.a", t0 + it) }
        val b = listOf(rec("b1", "com.b", t0))
        p.sync(snap(*(a + b).toTypedArray()), t0)
        val surface = TriageVerdict(TriageDecision.Surface, "r")
        // 8 \u6761\u4e00\u6279,\u518d 3 \u6761\u4e00\u6279
        repeat(2) { p.begin("com.a").let { batch -> p.finish(batch.associate { it.record.key to surface }, t0) } }
        val decisions = a.map { (p.mark(it) as TriageMark.Done).verdict }
        assertEquals(10, decisions.count { it.decision == TriageDecision.Surface })
        assertEquals(TriageVerdict(TriageDecision.Ignore, note = TriageNote.SurfaceCapped), decisions.last())
        // \u522b\u7684 App \u4e0d\u53d7\u5f71\u54cd
        p.begin("com.b").let { batch -> p.finish(batch.associate { it.record.key to surface }, t0) }
        assertEquals(surface, (p.mark(b[0]) as TriageMark.Done).verdict)
        // \u7b2c\u4e8c\u5929\u91cd\u65b0\u7b97
        val next = rec("a99", "com.a", t0 + day)
        p.sync(snap(*(a + b + next).toTypedArray()), t0 + day)
        p.begin("com.a").let { batch -> p.finish(batch.associate { it.record.key to surface }, t0 + day) }
        assertEquals(surface, (p.mark(next) as TriageMark.Done).verdict)
    }

    // \u4e0a\u9650\u6309\u4f1a\u8bdd(\u901a\u77e5\u952e)\u7b97,\u4e0d\u6309\u5224\u5b9a\u7684\u6b21\u6570:\u540c\u4e00\u4e2a\u952e\u51b7\u5374\u540e\u53c8\u5224\u6210\u503c\u5f97\u63d0\u9192,\u4e0d\u518d\u5360\u4e00\u4e2a\u540d\u989d
    @Test fun surfaceCapCountsDistinctKeysNotVerdicts() {
        val p = planner()
        val chat = rec("chat", "com.a", t0)
        var at = t0
        repeat(12) { i ->
            judge(p, chat.copy(postedAtMs = at), surface, at)
            assertEquals("\u7b2c ${i + 1} \u6b21", surface, (p.mark(chat.copy(postedAtMs = at)) as TriageMark.Done).verdict)
            at += TriagePlanner.SURFACE_COOLDOWN_MS + 1
        }
        // \u53e6\u5916 9 \u4e2a\u4f1a\u8bdd\u8fd8\u6709\u540d\u989d(\u8fd9\u4e2a\u952e\u53ea\u5360\u4e86 1 \u4e2a),\u7b2c 10 \u4e2a\u6ca1\u6709
        val others = (1..10).map { rec("o$it", "com.a", at + it) }
        // judge \u6bcf\u6b21\u53ea\u7559\u8fd9\u4e00\u6761\u5728\u6536\u4ef6\u7bb1\u91cc:\u7ed3\u679c\u5f53\u573a\u53d6
        val verdicts = others.map { judge(p, it, surface, at); (p.mark(it) as TriageMark.Done).verdict }
        assertEquals(9, verdicts.count { it == surface })
        assertEquals(TriageNote.SurfaceCapped, verdicts.last().note)
        // \u5df2\u7ecf\u7b97\u8fc7\u7684\u952e\u5230\u4e86\u4e0a\u9650\u4e5f\u7167\u6837\u80fd\u63d0\u9192
        judge(p, chat.copy(postedAtMs = at + 100), surface, at + 100)
        assertEquals(surface, (p.mark(chat.copy(postedAtMs = at + 100)) as TriageMark.Done).verdict)
    }

    // \u4ece\u6536\u4ef6\u7bb1\u91cc\u6ca1\u4e86(\u7528\u6237\u5904\u7406\u6389\u3001\u7ed3\u679c\u88ab\u6e05\u6389)\u53c8\u51fa\u73b0\u7684\u540c\u4e00\u4e2a\u952e,\u5f53\u5929\u4e0d\u518d\u5360\u7b2c\u4e8c\u4e2a\u540d\u989d;\u8ba1\u6570\u71ac\u8fc7\u7ed3\u679c\u6e05\u7406,\u8fc7\u4e86\u5348\u591c\u91cd\u6765
    @Test fun aKeyThatComesBackTheSameDayKeepsItsOneSlot() {
        val p = planner()
        val keys = (1..10).map { rec("k$it", "com.a", t0 + it) }
        keys.forEach { judge(p, it, surface, t0) }
        p.sync(snap(), t0 + 1)
        assertTrue(p.marks().isEmpty())
        // \u56de\u6765\u7684 k1 \u8fd8\u662f\u5b83\u90a3\u4e2a\u540d\u989d;\u65b0\u7684\u952e\u6ca1\u6709\u540d\u989d\u4e86
        val back = keys.first().copy(postedAtMs = t0 + 1_000)
        judge(p, back, surface, t0 + 1_000)
        assertEquals(surface, (p.mark(back) as TriageMark.Done).verdict)
        val fresh = rec("new", "com.a", t0 + 2_000)
        judge(p, fresh, surface, t0 + 2_000)
        assertEquals(TriageNote.SurfaceCapped, (p.mark(fresh) as TriageMark.Done).verdict.note)
        // clear()(\u5173\u6389\u5224\u5b9a\u518d\u6253\u5f00)\u4e5f\u4e0d\u91cd\u7f6e\u5f53\u5929\u7684\u8ba1\u6570
        p.clear()
        val fresh2 = rec("new2", "com.a", t0 + 3_000)
        judge(p, fresh2, surface, t0 + 3_000)
        assertEquals(TriageNote.SurfaceCapped, (p.mark(fresh2) as TriageMark.Done).verdict.note)
        // \u672c\u5730\u65f6\u95f4\u8fc7\u4e86\u5348\u591c:\u91cd\u65b0\u7b97
        val tomorrow = (t0 / day + 1) * day
        val fresh3 = rec("new3", "com.a", tomorrow)
        judge(p, fresh3, surface, tomorrow)
        assertEquals(surface, (p.mark(fresh3) as TriageMark.Done).verdict)
    }

    @Test fun abortedBatchIsPendingAgainNotFailed() {
        val p = planner()
        val r = rec("a1", "com.a")
        p.sync(snap(r), t0)
        p.begin("com.a")
        assertTrue(p.pending().isEmpty())
        // \u8bf7\u6c42\u671f\u95f4\u6536\u4ef6\u7bb1\u6709\u53d8\u5316(\u9501\u5c4f\u524d\u540e\u7167\u5e38 sync)
        p.sync(snap(r), t0 + 1_000)
        p.abort()
        assertEquals(listOf(r), p.pending())
        assertNull(p.mark(r))
        assertEquals(TriageCounts(pending = 1), p.counts())
        // \u89e3\u9501\u540e\u4e0d\u7528\u518d\u7b49:\u5b83\u7684\u8ba1\u65f6\u8d77\u70b9\u8fd8\u5728
        assertEquals(TriagePlan.Send("com.a"), p.plan(true, false, true, t0 + TriagePlanner.WINDOW_MS))
    }

    @Test fun failedStaysFailedUntilRetriedOnce() {
        val p = planner()
        val r = rec("a1", "com.a")
        p.sync(snap(r), t0)
        p.begin("com.a")
        p.fail(t0)
        assertTrue(p.mark(r) is TriageMark.Failed)
        assertEquals(TriagePlan.Idle(TriagePlan.Why.Nothing), p.plan(true, false, true, t0 + 3_600_000))
        assertEquals(TriageCounts(failed = 1), p.counts())
        val later = t0 + 3_600_000
        assertEquals(1, p.retryFailed(later))
        p.sync(snap(r), later)
        assertEquals("\u518d\u8bd5\u4e00\u6b21\u4e0d\u7528\u518d\u7b49\u51d1\u6279", TriagePlan.Send("com.a"), p.plan(true, false, true, later))
        p.begin("com.a")
        p.fail(t0)
        assertTrue("\u518d\u5931\u8d25\u5c31\u53c8\u662f\u5931\u8d25,\u4e0d\u4f1a\u81ea\u5df1\u518d\u53d1", p.mark(r) is TriageMark.Failed)
        assertEquals(TriagePlan.Idle(TriagePlan.Why.Nothing), p.plan(true, false, true, later + day / 2))
    }

    @Test fun updateDuringTheRequestKeepsTheVerdictAndCoolsDown() {
        val p = planner()
        val v1 = rec("k", "com.a", t0)
        p.sync(snap(v1), t0)
        p.begin("com.a")
        // \u8bf7\u6c42\u671f\u95f4\u540c\u4e00\u6761\u901a\u77e5\u66f4\u65b0\u4e86:\u7ed3\u679c\u8bb0\u5728\u53d1\u51fa\u53bb\u7684\u90a3\u6b21\u4e0a,\u65b0\u5185\u5bb9\u5148\u51b7\u5374,\u4e0d\u9a6c\u4e0a\u518d\u5224
        val v2 = v1.copy(postedAtMs = t0 + 5)
        p.sync(snap(v2), t0 + 5)
        p.finish(mapOf("k" to remember), t0 + 6)
        p.sync(snap(v2), t0 + 6)
        assertNull(p.mark(v2))
        assertEquals(TriageMark.Done(t0, remember), p.marks()["k"])
        assertTrue(p.pending().isEmpty())
        assertEquals(listOf(v2), p.cooling())
        assertEquals(TriageCounts(cooling = 1), p.counts())
        assertEquals(TriagePlan.WaitUntil(t0 + 6 + min(2)), p.plan(true, false, true, t0 + 6))
        // \u6536\u4ef6\u7bb1\u91cc\u6ca1\u4e86:\u7ed3\u679c\u548c\u51b7\u5374\u90fd\u4e0d\u7559
        p.sync(snap(), t0 + 10)
        assertTrue(p.marks().isEmpty())
        assertEquals(TriageCounts(), p.counts())
    }

    @Test fun surfaceForANoticeUpdatedDuringTheRequestIsJudgedAgainSooner() {
        val p = planner()
        val v1 = rec("k", "com.a", t0)
        p.sync(snap(v1), t0)
        p.begin("com.a")
        val v2 = v1.copy(postedAtMs = t0 + 5)
        p.sync(snap(v2), t0 + 5)
        p.finish(mapOf("k" to surface), t0 + 6)
        p.sync(snap(v2), t0 + 6)
        // \u7ed3\u679c\u8bb0\u5728\u53d1\u51fa\u53bb\u7684\u90a3\u6b21\u4e0a,\u5bf9\u4e0d\u4e0a\u65b0\u7684\u53d1\u51fa\u65f6\u95f4:\u63d0\u9192\u51fa\u4e0d\u6765
        assertEquals(TriageMark.Done(t0, surface), p.marks()["k"])
        assertEquals(0, NoticeHints().apply { sync(listOf(v2), p.marks(), triageOn = true) }.state.value.unseen)
        // \u6240\u4ee5\u4e0d\u6309\u300c\u5df2\u7ecf\u6807\u51fa\u6765\u4e86\u300d\u51b7\u5374 30 \u5206\u949f,\u548c\u5ffd\u7565\u3001\u8bb0\u4e0b\u4e00\u6837 2 \u5206\u949f\u540e\u518d\u5224\u65b0\u5185\u5bb9
        val at = t0 + 6 + min(2)
        assertEquals(TriagePlan.WaitUntil(at), p.plan(true, false, true, t0 + 6))
        assertEquals(TriagePlan.WaitUntil(at + W), p.plan(true, false, true, at))
        assertEquals(TriagePlan.Send("com.a"), p.plan(true, false, true, at + W))
        assertEquals(listOf("k"), p.begin("com.a").map { it.record.key })
        p.finish(mapOf("k" to surface), at + W)
        p.sync(snap(v2), at + W)
        assertEquals(1, NoticeHints().apply { sync(listOf(v2), p.marks(), triageOn = true) }.state.value.unseen)
    }

    // ---- \u51b7\u5374 ----

    private val remember = TriageVerdict(TriageDecision.Remember, "r")
    private val surface = TriageVerdict(TriageDecision.Surface, "r")
    private fun min(n: Long) = n * 60_000L
    private val W = TriagePlanner.WINDOW_MS

    /** \u628a [r] \u5f53\u4e00\u6279\u53d1\u51fa\u53bb\u5e76\u5224\u6210 [v],\u5224\u5b9a\u65f6\u95f4 [at]\u3002 */
    private fun judge(p: TriagePlanner, r: NoticeRecord, v: TriageVerdict, at: Long) {
        p.sync(snap(r), at)
        assertEquals(listOf(TriageItem(r)), p.begin(r.packageName).map { it.copy(history = emptyList()) })
        p.finish(mapOf(r.key to v), at)
        p.sync(snap(r), at)
    }

    @Test fun updateRightAfterAVerdictWaitsForTheCooldown() {
        val p = planner()
        val v1 = rec("k", "com.a", t0)
        judge(p, v1, remember, t0)
        assertEquals(TriagePlan.Idle(TriagePlan.Why.Nothing), p.plan(true, false, true, t0))
        val v2 = v1.copy(postedAtMs = t0 + 20_000)
        p.sync(snap(v2), t0 + 20_000)
        assertTrue("\u66f4\u65b0\u4e0d\u9a6c\u4e0a\u5f85\u5224\u5b9a", p.pending().isEmpty())
        assertEquals(TriageCounts(cooling = 1), p.counts())
        assertEquals("\u53ea\u7b49\u51b7\u5374\u5230\u70b9", TriagePlan.WaitUntil(t0 + min(2)), p.plan(true, false, true, t0 + 20_000))
        assertEquals(TriagePlan.WaitUntil(t0 + min(2)), p.plan(true, false, true, t0 + min(2) - 1))
        // \u6b63\u597d\u5230\u70b9:\u5f85\u5224\u5b9a,\u4ece\u5230\u70b9\u8d77\u7167\u5e38\u51d1\u6279
        assertEquals(TriagePlan.WaitUntil(t0 + min(2) + W), p.plan(true, false, true, t0 + min(2)))
        assertEquals(listOf(v2), p.pending())
        assertEquals(TriageCounts(pending = 1), p.counts())
        assertEquals(TriagePlan.Send("com.a"), p.plan(true, false, true, t0 + min(2) + W))
    }

    @Test fun updateAfterTheCooldownEndedWaitsForTheWindowOnly() {
        val p = planner()
        val v1 = rec("k", "com.a", t0)
        judge(p, v1, remember, t0)
        val late = t0 + min(10)
        val v2 = v1.copy(postedAtMs = late)
        p.sync(snap(v2), late)
        assertEquals(listOf(v2), p.pending())
        assertEquals(TriagePlan.WaitUntil(late + TriagePlanner.WINDOW_MS), p.plan(true, false, true, late))
    }

    @Test fun backoffIs2_5_15_30_30AndSurfaceIs30() {
        val p = planner()
        var r = rec("k", "com.a", t0)
        var at = t0
        val waits = mutableListOf<Long>()
        repeat(5) {
            judge(p, r, remember, at)
            r = r.copy(postedAtMs = r.postedAtMs + 1)
            p.sync(snap(r), at + 1)
            val wake = (p.plan(true, false, true, at + 1) as TriagePlan.WaitUntil).atMs
            waits += wake - at
            assertEquals(TriagePlan.WaitUntil(wake + W), p.plan(true, false, true, wake))
            at = wake + W
            assertEquals(TriagePlan.Send("com.a"), p.plan(true, false, true, at))
        }
        assertEquals(listOf(min(2), min(5), min(15), min(30), min(30)), waits)
        assertEquals(min(30), TriagePlanner.cooldownMs(TriageDecision.Surface, 1))
        assertEquals(min(30), TriagePlanner.cooldownMs(TriageDecision.Surface, 3))
        assertEquals(min(2), TriagePlanner.cooldownMs(TriageDecision.Ignore, 1))
        // \u503c\u5f97\u63d0\u9192:30 \u5206\u949f
        val q = planner()
        val s1 = rec("s", "com.b", t0)
        judge(q, s1, surface, t0)
        q.sync(snap(s1.copy(postedAtMs = t0 + 1)), t0 + 1)
        assertEquals(TriagePlan.WaitUntil(t0 + min(30)), q.plan(true, false, true, t0 + 1))
    }

    @Test fun handledNotificationStartsFresh() {
        val p = planner()
        var r = rec("k", "com.a", t0)
        judge(p, r, remember, t0)
        r = r.copy(postedAtMs = t0 + 1)
        p.sync(snap(r), t0 + 1)
        assertEquals(TriagePlan.WaitUntil(t0 + min(2) + W), p.plan(true, false, true, t0 + min(2)))
        judge(p, r, remember, t0 + min(2) + W)
        // \u7528\u6237\u70b9\u5f00\u6216\u5212\u6389\u4e86:\u6536\u4ef6\u7bb1\u91cc\u6ca1\u4e86
        p.sync(snap(), t0 + min(3))
        assertTrue(p.marks().isEmpty())
        // \u540c\u4e00\u4e2a\u952e\u53c8\u6765\u4e86:\u662f\u65b0\u7684\u4e00\u6761,\u7167\u5e38\u51d1\u6279,\u4e4b\u540e\u7684\u51b7\u5374\u53c8\u4ece 2 \u5206\u949f\u8d77
        val again = r.copy(postedAtMs = t0 + min(4))
        p.sync(snap(again), t0 + min(4))
        assertEquals(listOf(again), p.pending())
        assertEquals(TriagePlan.WaitUntil(t0 + min(4) + TriagePlanner.WINDOW_MS), p.plan(true, false, true, t0 + min(4)))
        val at = t0 + min(5)
        judge(p, again, remember, at)
        p.sync(snap(again.copy(postedAtMs = at + 1)), at + 1)
        assertEquals(TriagePlan.WaitUntil(at + min(2)), p.plan(true, false, true, at + 1))
        // \u6e05\u7a7a\u4e5f\u4e00\u6837
        p.clear()
        p.sync(snap(again.copy(postedAtMs = at + 2)), at + 2)
        assertEquals(TriagePlan.WaitUntil(at + 2 + TriagePlanner.WINDOW_MS), p.plan(true, false, true, at + 2))
    }

    @Test fun waitsForTheEarlierOfWindowAndCooldown() {
        val p = planner()
        val k = rec("k", "com.a", t0)
        judge(p, k, remember, t0)
        val k2 = k.copy(postedAtMs = t0 + 1)
        // \u51b7\u5374 t0+2min \u5230\u70b9;\u522b\u7684 App \u7684\u65b0\u901a\u77e5\u5728\u51b7\u5374\u5feb\u5230\u70b9\u65f6\u624d\u6765,\u51d1\u6279\u665a\u4e8e\u51b7\u5374
        val other = rec("o", "com.b", t0 + min(2) - 5_000)
        p.sync(snap(k2, other), t0 + min(2) - 5_000)
        assertEquals(TriagePlan.WaitUntil(t0 + min(2)), p.plan(true, false, true, t0 + min(2) - 5_000))
        // \u51d1\u6279\u5148\u5230
        val q = planner()
        judge(q, k, remember, t0)
        val early = rec("o", "com.b", t0 + 1_000)
        q.sync(snap(k2, early), t0 + 1_000)
        assertEquals(TriagePlan.WaitUntil(t0 + 1_000 + TriagePlanner.WINDOW_MS), q.plan(true, false, true, t0 + 1_000))
    }

    @Test fun lockedHasNoWaitAndSendsAfterUnlock() {
        val p = planner()
        val k = rec("k", "com.a", t0)
        judge(p, k, remember, t0)
        val k2 = k.copy(postedAtMs = t0 + 1)
        p.sync(snap(k2), t0 + 1)
        assertEquals(TriagePlan.Idle(TriagePlan.Why.Locked), p.plan(false, false, true, t0 + 1))
        assertEquals(TriagePlan.Idle(TriagePlan.Why.Locked), p.plan(false, false, true, t0 + min(60)))
        // \u9884\u7b97\u7528\u5b8c\u3001\u6709\u4efb\u52a1\u5728\u8dd1\u65f6\u4e5f\u4e0d\u4e3a\u51b7\u5374\u8ba1\u65f6
        assertEquals(TriagePlan.Idle(TriagePlan.Why.BudgetUsedUp), p.plan(true, false, false, t0 + 1))
        assertEquals(TriagePlan.Idle(TriagePlan.Why.Busy), p.plan(true, true, true, t0 + 1))
        // \u89e3\u9501\u65f6\u51b7\u5374\u65e9\u5df2\u5230\u70b9:\u9a6c\u4e0a\u53d1
        assertEquals(TriagePlan.Send("com.a"), p.plan(true, false, true, t0 + min(60)))
    }

    @Test fun retryBypassesTheFailureHoldAndSuccessKeepsTheVerdictLadder() {
        val p = planner()
        val k = rec("k", "com.a", t0)
        judge(p, k, remember, t0)
        val k2 = k.copy(postedAtMs = t0 + 1)
        p.sync(snap(k2), t0 + 1)
        p.plan(true, false, true, t0 + min(2))
        val at = t0 + min(2) + W
        assertEquals(TriagePlan.Send("com.a"), p.plan(true, false, true, at))
        p.begin("com.a")
        p.fail(at)
        p.sync(snap(k2), at)
        assertTrue(p.mark(k2) is TriageMark.Failed)
        assertEquals(TriageCounts(failed = 1), p.counts())
        // \u518d\u8bd5\u4e00\u6b21\u4e0d\u7528\u7b49\u51b7\u5374;\u6210\u529f\u540e\u662f\u7b2c\u4e8c\u6b21\u5224\u5b9a:\u51b7\u5374 5 \u5206\u949f(\u5931\u8d25\u90a3\u6b21\u4e0d\u7b97)
        assertEquals(1, p.retryFailed(at + 10))
        p.sync(snap(k2), at + 10)
        assertEquals(TriagePlan.Send("com.a"), p.plan(true, false, true, at + 10))
        p.begin("com.a")
        p.finish(mapOf("k" to remember), at + 10)
        p.sync(snap(k2.copy(postedAtMs = at + 11)), at + 11)
        assertEquals(TriagePlan.WaitUntil(at + 10 + min(5)), p.plan(true, false, true, at + 11))
    }

    /** \u628a [r] \u5f53\u4e00\u6279\u53d1\u51fa\u53bb,\u5931\u8d25\u5728 [at]\u3002 */
    private fun failAt(p: TriagePlanner, r: NoticeRecord, at: Long) {
        p.sync(snap(r), at)
        assertEquals(listOf(r.key), p.begin(r.packageName).map { it.record.key })
        p.fail(at)
        p.sync(snap(r), at)
    }

    @Test fun failedKeyIsHeldThenRejudgedOnlyWithNewerContent() {
        val p = planner()
        val k = rec("k", "com.a", t0)
        failAt(p, k, t0)
        // \u6ca1\u6709\u65b0\u5185\u5bb9:\u4e00\u76f4\u662f\u5931\u8d25,\u4e0d\u81ea\u52a8\u91cd\u8bd5
        assertEquals(TriagePlan.Idle(TriagePlan.Why.Nothing), p.plan(true, false, true, t0 + day / 2))
        val q = planner()
        failAt(q, k, t0)
        val k2 = k.copy(postedAtMs = t0 + 1)
        q.sync(snap(k2), t0 + 1)
        assertTrue("\u505c\u7740\u671f\u95f4\u7684\u66f4\u65b0\u4e0d\u5f85\u5224\u5b9a", q.pending().isEmpty())
        assertEquals("\u754c\u9762\u4e0a\u8fd8\u662f\u5931\u8d25", TriageCounts(failed = 1), q.counts())
        assertTrue(q.marks()["k"] is TriageMark.Failed)
        assertEquals(TriagePlan.WaitUntil(t0 + min(2)), q.plan(true, false, true, t0 + 1))
        assertEquals(TriagePlan.Idle(TriagePlan.Why.Locked), q.plan(false, false, true, t0 + 1))
        assertEquals(TriagePlan.WaitUntil(t0 + min(2) + W), q.plan(true, false, true, t0 + min(2)))
        assertEquals(TriageCounts(pending = 1), q.counts())
        assertEquals(TriagePlan.Send("com.a"), q.plan(true, false, true, t0 + min(2) + W))
    }

    @Test fun consecutiveFailuresBackOff2_5_15_30_30AndSuccessResets() {
        val p = planner()
        var r = rec("k", "com.a", t0)
        var at = t0
        val holds = mutableListOf<Long>()
        repeat(5) {
            failAt(p, r, at)
            r = r.copy(postedAtMs = r.postedAtMs + 1)
            p.sync(snap(r), at + 1)
            val wake = (p.plan(true, false, true, at + 1) as TriagePlan.WaitUntil).atMs
            holds += wake - at
            at = wake + W
            assertEquals(TriagePlan.Send("com.a"), p.plan(true, false, true, at))
        }
        assertEquals(listOf(min(2), min(5), min(15), min(30), min(30)), holds)
        // \u5224\u6210\u529f\u4e00\u6b21:\u5931\u8d25\u6b21\u6570\u6e05\u96f6,\u4e4b\u540e\u6309\u5224\u5b9a\u51b7\u5374(\u7b2c\u4e00\u6b21\u5224\u5b9a,2 \u5206\u949f)
        judge(p, r, remember, at)
        r = r.copy(postedAtMs = r.postedAtMs + 1)
        p.sync(snap(r), at + 1)
        assertEquals(TriagePlan.WaitUntil(at + min(2)), p.plan(true, false, true, at + 1))
        p.plan(true, false, true, at + min(2))
        at += min(2) + W
        failAt(p, r, at)
        r = r.copy(postedAtMs = r.postedAtMs + 1)
        p.sync(snap(r), at + 1)
        assertEquals("\u53c8\u4ece 2 \u5206\u949f\u8d77", TriagePlan.WaitUntil(at + min(2)), p.plan(true, false, true, at + 1))
    }

    @Test fun manualRetryIgnoresTheHoldAndAFailureContinuesTheLadder() {
        val p = planner()
        val k = rec("k", "com.a", t0)
        failAt(p, k, t0)
        val k2 = k.copy(postedAtMs = t0 + 1)
        p.sync(snap(k2), t0 + 1)
        assertEquals(1, p.retryFailed(t0 + 2))
        p.sync(snap(k2), t0 + 2)
        assertEquals("\u9a6c\u4e0a\u53d1", TriagePlan.Send("com.a"), p.plan(true, false, true, t0 + 2))
        p.begin("com.a")
        p.fail(t0 + 2)
        p.sync(snap(k2), t0 + 2)
        assertEquals(TriageCounts(failed = 1), p.counts())
        val k3 = k.copy(postedAtMs = t0 + 3)
        p.sync(snap(k3), t0 + 3)
        assertEquals("\u7b2c\u4e8c\u6b21\u5931\u8d25:\u505c 5 \u5206\u949f", TriagePlan.WaitUntil(t0 + 2 + min(5)), p.plan(true, false, true, t0 + 3))
    }

    @Test fun removalForgetsTheFailureHold() {
        val p = planner()
        var k = rec("k", "com.a", t0)
        failAt(p, k, t0)
        k = k.copy(postedAtMs = t0 + 1)
        p.plan(true, false, true, t0 + min(2))
        failAt(p, k, t0 + min(2) + W)
        p.sync(snap(), t0 + min(3))
        assertTrue(p.marks().isEmpty())
        val again = k.copy(postedAtMs = t0 + min(4))
        p.sync(snap(again), t0 + min(4))
        assertEquals("\u65b0\u7684\u4e00\u6761:\u7167\u5e38\u51d1\u6279", listOf(again), p.pending())
        failAt(p, again, t0 + min(5))
        p.sync(snap(again.copy(postedAtMs = t0 + min(5) + 1)), t0 + min(5) + 1)
        assertEquals("\u5931\u8d25\u6b21\u6570\u4ece\u5934\u7b97", TriagePlan.WaitUntil(t0 + min(7)), p.plan(true, false, true, t0 + min(5) + 1))
    }

    @Test fun newKeyIsJudgedWhileAnotherKeyOfTheAppIsHeld() {
        val p = planner()
        val k = rec("k", "com.a", t0)
        failAt(p, k, t0)
        val held = k.copy(postedAtMs = t0 + 1)
        val fresh = rec("n", "com.a", t0 + 1)
        p.sync(snap(held, fresh), t0 + 1)
        assertEquals(listOf(fresh), p.pending())
        assertEquals(TriagePlan.Send("com.a"), p.plan(true, false, true, t0 + 1 + W))
        assertEquals(listOf("n"), p.begin("com.a").map { it.record.key })
    }

    @Test fun keyHandledDuringTheRequestGetsNoCooldown() {
        val p = planner()
        val k = rec("k", "com.a", t0)
        p.sync(snap(k), t0)
        p.begin("com.a")
        p.sync(snap(), t0 + 1)
        val back = k.copy(postedAtMs = t0 + 2)
        p.sync(snap(back), t0 + 2)
        p.finish(mapOf("k" to remember), t0 + 3)
        p.sync(snap(back), t0 + 3)
        assertNull(p.marks()["k"])
        assertEquals(listOf(back), p.pending())
    }

    @Test fun budgetLatchHoldsForTheDay() {
        val p = planner()
        val r = rec("a1", "com.a")
        p.sync(snap(r), t0)
        p.begin("com.a")
        p.budgetExhausted(t0)
        assertEquals(listOf(r), p.pending())
        val later = t0 + TriagePlanner.WINDOW_MS
        assertEquals(TriagePlan.Idle(TriagePlan.Why.BudgetUsedUp), p.plan(true, false, true, later))
        assertTrue(p.budgetLatched(later))
        assertFalse(p.budgetLatched(t0 + day))
        assertEquals(TriagePlan.Send("com.a"), p.plan(true, false, true, t0 + day))
        p.clearBudgetLatch()
        assertEquals(TriagePlan.Send("com.a"), p.plan(true, false, true, later))
    }

    @Test fun lockedWithPendingIsLocked() {
        val p = planner()
        p.sync(snap(rec("a1", "com.a")), t0)
        assertEquals(TriagePlan.Idle(TriagePlan.Why.Locked), p.plan(false, false, true, t0 + day))
    }

    // \u540c\u610f\u8ddf\u7740\u603b\u5f00\u5173\u8d70:\u5173\u6389\u5c31\u6e05\u6389(\u54ea\u6015\u540c\u65f6\u7ed9\u4e86\u8981\u786e\u8ba4\u7684\u6a21\u578b);\u6253\u5f00\u65f6\u70b9\u4e86\u540c\u610f\u7684\u8bb0\u4e0b\u90a3\u4e00\u5bb6;\u6253\u5f00\u65f6\u6ca1\u6709\u53ef\u786e\u8ba4\u7684\u4e0d\u52a8
    @Test fun consentFollowsTheMasterSwitch() {
        val t = TriageTarget("p1", "Provider", "m1")
        val had = TriageConsent("p0", "m0")
        assertEquals(null, TriageConsent.afterSwitch(on = false, confirmed = null, current = had))
        assertEquals(null, TriageConsent.afterSwitch(on = false, confirmed = t, current = had))
        assertEquals(TriageConsent("p1", "m1"), TriageConsent.afterSwitch(on = true, confirmed = t, current = null))
        // \u91cd\u65b0\u786e\u8ba4\u6362\u4e86\u4e00\u5bb6:\u8bb0\u65b0\u7684,\u4e0d\u7559\u65e7\u7684
        assertEquals(TriageConsent("p1", "m1"), TriageConsent.afterSwitch(on = true, confirmed = t, current = had))
        // \u6ca1\u914d\u6a21\u578b\u65f6\u6253\u5f00\u7684:\u6ca1\u6709\u540c\u610f,\u95f8\u95e8\u505c\u5728\u300c\u7b49\u786e\u8ba4\u300d,\u914d\u597d\u6a21\u578b\u4e5f\u4e0d\u4f1a\u81ea\u5df1\u653e\u884c
        val none = TriageConsent.afterSwitch(on = true, confirmed = null, current = null)
        assertEquals(null, none)
        assertEquals(TriageGate.NoModel, TriageGate.of(true, none, null))
        assertEquals(TriageGate.NeedsConsent, TriageGate.of(true, none, t))
        // \u5173\u6389\u518d\u6253\u5f00\u3001\u8fd9\u6b21\u6ca1\u70b9\u540c\u610f:\u4e0a\u4e00\u6b21\u7684\u540c\u610f\u5df2\u7ecf\u6e05\u4e86,\u4e0d\u4f1a\u6cbf\u7528
        val reopened = TriageConsent.afterSwitch(on = true, confirmed = null, current = TriageConsent.afterSwitch(false, null, had))
        assertEquals(TriageGate.NeedsConsent, TriageGate.of(true, reopened, t))
    }

    @Test fun consentMatchesProviderAndModel() {
        val t = TriageTarget("p1", "Provider", "m1")
        val c = TriageConsent.of(t)
        assertTrue(c.covers(t))
        assertTrue("\u6539\u540d\u4e0d\u7b97\u6362", c.covers(t.copy(providerName = "Renamed")))
        assertFalse(c.covers(t.copy(model = "m2")))
        assertFalse(c.covers(t.copy(providerId = "p2")))
        assertFalse(c.covers(null))
        assertEquals(TriageGate.Off, TriageGate.of(false, c, t))
        assertEquals(TriageGate.NoModel, TriageGate.of(true, c, null))
        assertEquals(TriageGate.NeedsConsent, TriageGate.of(true, null, t))
        assertEquals(TriageGate.NeedsConsent, TriageGate.of(true, c, t.copy(model = "m2")))
        assertEquals(TriageGate.Ready, TriageGate.of(true, c, t))
    }
}
