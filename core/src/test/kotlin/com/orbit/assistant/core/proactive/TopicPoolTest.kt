package com.orbit.assistant.core.proactive

import java.time.ZoneOffset
import kotlin.math.exp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TopicPoolTest {
    private val zone = ZoneOffset.UTC
    private val day = LearnTuning.DAY_MS
    private val t0 = 20_000 * day + 3_600_000L

    private fun ev(i: Int, at: Long = t0, pkg: String = "com.shop", outcome: LearnOutcome = LearnOutcome.None) =
        LearnEvent(i.toLong(), "k$i", pkg, at, "", "", outcome)

    private fun new(vararg idx: Int, kind: TopicKind = TopicKind.Shopping, label: String = "running shoes") =
        LearnSignal(idx.toList(), newKind = kind, newLabel = label)

    @Test fun evidenceIsPerAppAndDayNotPerEvent() {
        val p = TopicPool()
        // \u540c\u4e00\u5929\u540c\u4e00\u4e2a App \u7684\u5341\u6761\u53ea\u7b97\u4e00\u4efd
        val events = (0 until 10).map { ev(it, at = t0 + it * 60_000L) }
        val r = p.apply("com.shop", events, listOf(new(*(0 until 10).toList().toIntArray())), t0 + day / 2, zone)
        val t = p.all().single()
        assertEquals(1, t.evidenceCount)
        assertEquals(mapOf("com.shop" to listOf(20_000L)), t.evidence)
        assertEquals(1, r.applied)
        assertEquals((0 until 10).toSet(), r.byEvent.keys)
        assertFalse(t.established)
        // \u7b2c\u4e8c\u5929\u518d\u6765\u4e00\u6b21:\u4e24\u4efd\u8bc1\u636e,\u5df2\u786e\u7acb
        p.apply("com.shop", listOf(ev(0, at = t0 + day)), listOf(LearnSignal(listOf(0), topicId = t.id)), t0 + day, zone)
        val t2 = p[t.id]!!
        assertEquals(2, t2.evidenceCount)
        assertEquals(2, t2.days)
        assertTrue(t2.established)
        assertEquals(t0 + day, t2.lastSeenMs)
        assertEquals(t0 + day / 2, t2.firstSeenMs)
    }

    @Test fun secondAppSameDayIsMoreEvidenceButNotEstablished() {
        val p = TopicPool()
        p.apply("com.shop", listOf(ev(0)), listOf(new(0)), t0, zone)
        p.apply("com.mall", listOf(ev(0, pkg = "com.mall")), listOf(new(0)), t0, zone)
        val t = p.all().single()
        assertEquals(2, t.apps)
        assertEquals(2, t.evidenceCount)
        assertEquals(1, t.days)
        assertFalse(t.established)
    }

    // \u8bc1\u636e\u8bb0\u5230\u54ea\u4e2a App \u540d\u4e0b\u53ea\u770b\u8c03\u7528\u65b9\u7ed9\u7684\u5305\u540d:\u56de\u590d\u91cc\u5199\u4ec0\u4e48\u90fd\u5f71\u54cd\u4e0d\u5230(LearnSignal \u91cc\u6839\u672c\u6ca1\u6709 App \u8fd9\u4e00\u9879)
    @Test fun replyCannotAttributeEvidenceToAnotherApp() {
        val p = TopicPool()
        val parsed = NoticeLearn.parse(
            """{"signals":[{"ids":["n1"],"app":"com.bank","package":"com.bank","new":{"kind":"interest","label":"Hiking","app":"com.bank"}}]}""",
            1, emptyList(),
        )!!
        // \u4e8b\u4ef6\u4e0a\u5199\u7684\u5305\u540d\u4e5f\u4e0d\u7b97:\u53ea\u8ba4\u8fd9\u6279\u7684\u5305\u540d
        p.apply("com.shop", listOf(ev(0, pkg = "com.bank")), parsed.signals, t0, zone)
        assertEquals(setOf("com.shop"), p.all().single().evidence.keys)
    }

    @Test fun sameKindAndNormalizedLabelIsAReference() {
        val p = TopicPool()
        p.apply("com.shop", listOf(ev(0)), listOf(new(0, label = "Running Shoes")), t0, zone)
        p.apply("com.shop", listOf(ev(0, at = t0 + day)), listOf(new(0, label = "\uff52\uff55\uff4e\uff4e\uff49\uff4e\uff47\u3000shoes")), t0 + day, zone)
        p.apply("com.shop", listOf(ev(0, at = t0 + day)), listOf(new(0, label = "runningshoes")), t0 + day, zone)
        assertEquals(1, p.all().size)
        assertEquals("Running Shoes", p.all().single().label)
        // \u79cd\u7c7b\u4e0d\u540c\u5c31\u662f\u53e6\u4e00\u4e2a\u8bdd\u9898
        p.apply("com.shop", listOf(ev(0)), listOf(new(0, kind = TopicKind.Interest, label = "running shoes")), t0, zone)
        assertEquals(2, p.all().size)
        // \u540c\u4e00\u4e2a\u56de\u590d\u91cc\u4e24\u6761\u540c\u540d\u7684\u65b0\u8bdd\u9898\u4e5f\u53ea\u8d77\u4e00\u4e2a
        val q = TopicPool()
        q.apply("com.shop", listOf(ev(0), ev(1)), listOf(new(0, label = "Tea"), new(1, label = "tea")), t0, zone)
        assertEquals(1, q.all().size)
    }

    @Test fun outcomesAreCountedOncePerEventAndTopic() {
        val p = TopicPool()
        val events = listOf(ev(0, outcome = LearnOutcome.Opened), ev(1, outcome = LearnOutcome.Dismissed), ev(2))
        // \u540c\u4e00\u4e2a\u56de\u590d\u91cc\u4e24\u6761\u90fd\u843d\u5230\u540c\u4e00\u4e2a\u8bdd\u9898\u4e0a:\u540c\u6837\u7684\u901a\u77e5\u4e0d\u91cd\u590d\u7b97
        p.apply("com.shop", events, listOf(new(0, 1, 2), new(0, 1)), t0, zone)
        val id = p.all().single().id
        assertEquals(1, p[id]!!.opened)
        assertEquals(1, p[id]!!.dismissed)
        assertTrue(p.addOutcome(setOf(id, "gone"), LearnOutcome.Opened))
        assertEquals(2, p[id]!!.opened)
        assertFalse(p.addOutcome(setOf("gone"), LearnOutcome.Dismissed))
    }

    @Test fun deletedTopicIsNotResurrected() {
        val p = TopicPool()
        p.apply("com.shop", listOf(ev(0)), listOf(new(0)), t0, zone)
        val id = p.all().single().id
        assertTrue(p.delete(id))
        val r = p.apply("com.shop", listOf(ev(0)), listOf(LearnSignal(listOf(0), topicId = id)), t0, zone)
        assertTrue(p.all().isEmpty())
        assertEquals(1, r.missing)
        assertTrue(r.byEvent.isEmpty())
    }

    @Test fun strengthAndRetention() {
        val t = ObservedTopic("a", TopicKind.Interest, "x", t0, t0, mapOf("p" to listOf(1L, 2L), "q" to listOf(2L)), opened = 2, dismissed = 4)
        assertEquals(3 + 2 * LearnTuning.OPENED_BONUS - 4 * LearnTuning.DISMISSED_PENALTY, t.strength, 1e-9)
        assertEquals(1.0, t.retention(t0), 1e-9)
        val s = LearnTuning.STABILITY_DAYS * (1 + t.strength)
        assertEquals(exp(-10 / s), t.retention(t0 + 10 * day), 1e-9)
        // \u5212\u6389\u7684\u591a\u4e5f\u4e0d\u4f4e\u4e8e 0
        assertEquals(0.0, t.copy(dismissed = 100).strength, 0.0)
        // \u5f3a\u7684\u5fd8\u5f97\u6162
        val weak = t.copy(evidence = mapOf("p" to listOf(1L)), opened = 0, dismissed = 0)
        assertTrue(weak.retention(t0 + 20 * day) < t.retention(t0 + 20 * day))
    }

    @Test fun maintenanceForgetsFadedTopics() {
        val p = TopicPool()
        p.apply("com.shop", listOf(ev(0)), listOf(new(0, label = "old")), t0, zone)
        repeat(5) { d -> p.apply("com.shop", listOf(ev(0, at = t0 + d * day)), listOf(new(0, label = "strong")), t0 + d * day, zone) }
        assertEquals(5, p.all().first { it.label == "strong" }.days)
        // \u4e00\u4efd\u8bc1\u636e:S = 14 \u5929,\u7559\u5b58\u4f4e\u4e8e 0.1 \u8981 ln(10)×14 ≈ 32 \u5929
        assertTrue(p.maintain(t0 + 30 * day).isEmpty())
        val dropped = p.maintain(t0 + 33 * day)
        assertEquals(1, dropped.size)
        assertEquals(listOf("strong"), p.all().map { it.label })
    }

    @Test fun capEvictsLowestScoreFirst() {
        val p = TopicPool()
        repeat(LearnTuning.POOL_CAP) { i -> p.apply("com.shop", listOf(ev(0, at = t0 + i)), listOf(new(0, label = "t$i")), t0 + i, zone) }
        // \u8ba9 t5 \u53d8\u5f3a
        val strong = p.all().first { it.label == "t5" }.id
        p.apply("com.shop", listOf(ev(0, at = t0 + day)), listOf(LearnSignal(listOf(0), topicId = strong)), t0 + day, zone)
        p.apply("com.shop", listOf(ev(0, at = t0 + day)), listOf(new(0, label = "newcomer")), t0 + day, zone)
        assertEquals(LearnTuning.POOL_CAP, p.all().size)
        assertNull(p.all().firstOrNull { it.label == "t0" }) // \u6700\u65e7\u3001\u6700\u5f31\u7684\u88ab\u6324\u6389
        assertTrue(p.all().any { it.label == "t5" })
        assertTrue(p.all().any { it.label == "newcomer" })
    }

    @Test fun daysPerAppAreCapped() {
        var ev: Map<String, List<Long>> = emptyMap()
        repeat(80) { ev = TopicPool.addDays(ev, "p", listOf(it.toLong())) }
        assertEquals((20L until 80L).toList(), ev.getValue("p"))
        repeat(LearnTuning.APPS_PER_TOPIC + 3) { ev = TopicPool.addDays(ev, "a$it", listOf(100L + it)) }
        assertEquals(LearnTuning.APPS_PER_TOPIC, ev.size)
        assertFalse("p" in ev) // \u6700\u4e45\u6ca1\u51fa\u73b0\u7684 App \u5148\u4e22
    }

    @Test fun clearAppRemovesItsEvidenceAndOrphans() {
        val p = TopicPool()
        p.apply("com.shop", listOf(ev(0)), listOf(new(0, label = "only shop")), t0, zone)
        p.apply("com.shop", listOf(ev(0)), listOf(new(0, label = "both")), t0, zone)
        p.apply("com.mall", listOf(ev(0, pkg = "com.mall")), listOf(new(0, label = "both")), t0, zone)
        val dropped = p.clearApp("com.shop")
        assertEquals(1, dropped.size)
        assertEquals(listOf("both"), p.all().map { it.label })
        assertEquals(setOf("com.mall"), p.all().single().evidence.keys)
    }

    @Test fun sensitiveTopicsFollowTheSwitch() {
        val p = TopicPool()
        val flagged = LearnSignal(listOf(0), newKind = TopicKind.Interest, newLabel = "diabetes", sensitive = true)
        // \u5173\u7740:\u6807\u4e86\u654f\u611f\u7684\u65b0\u8bdd\u9898\u4e0d\u6536
        assertEquals(1, p.apply("com.health", listOf(ev(0)), listOf(flagged), t0, zone).missing)
        assertTrue(p.all().isEmpty())
        // \u5f00\u7740:\u6536\u4e0b\u5e76\u5e26\u7740\u6807\u8bb0
        p.apply("com.health", listOf(ev(0)), listOf(flagged), t0, zone, allowSensitive = true)
        val t = p.all().single()
        assertTrue(t.sensitive)
        // \u5173\u7740\u65f6\u5f15\u7528\u5b83\u3001\u6216\u8d77\u540c\u540d\u7684\u65b0\u8bdd\u9898,\u90fd\u4e0d\u52a0\u8bc1\u636e
        val r = p.apply("com.health", listOf(ev(0, at = t0 + day)),
            listOf(LearnSignal(listOf(0), topicId = t.id), new(0, kind = TopicKind.Interest, label = "Diabetes")), t0 + day, zone)
        assertEquals(2, r.missing)
        assertEquals(1, p[t.id]!!.evidenceCount)
        // \u5173\u7740\u65f6,\u540e\u6765\u624d\u5230\u7684\u70b9\u5f00/\u5212\u6389\u4e5f\u4e0d\u5f80\u654f\u611f\u8bdd\u9898\u4e0a\u8865
        assertFalse(p.addOutcome(setOf(t.id), LearnOutcome.Opened))
        assertEquals(0, p[t.id]!!.opened)
        assertTrue(p.addOutcome(setOf(t.id), LearnOutcome.Opened, allowSensitive = true))
        assertEquals(1, p[t.id]!!.opened)
        // \u5173\u7740\u65f6\u4e5f\u4e0d\u7ed9\u6a21\u578b\u770b
        assertTrue(p.strongest(t0).isEmpty())
        assertEquals(1, p.strongest(t0, includeSensitive = true).size)
        p.apply("com.shop", listOf(ev(0)), listOf(new(0)), t0, zone)
        assertEquals(setOf(t.id), p.deleteSensitive())
        assertEquals(listOf("running shoes"), p.all().map { it.label })
    }

    // \u7ed9\u6a21\u578b\u770b\u7684\u53ea\u6709 limit \u4e2a:\u8fd9\u4e00\u6279\u7684 App \u81ea\u5df1\u5370\u8bc1\u8fc7\u7684\u6392\u5728\u524d\u9762(\u54ea\u6015\u5f31),\u4e0d\u7136\u5b83\u518d\u63a8\u540c\u6837\u7684\u4e1c\u897f\u65f6\u6a21\u578b\u770b\u4e0d\u5230\u5df2\u6709\u7684\u90a3\u4e2a,\u53ea\u80fd\u53e6\u8d77\u4e00\u4e2a
    @Test fun theBatchAppsOwnTopicsAreShownFirst() {
        val p = TopicPool()
        // \u522b\u7684 App \u7684\u4e94\u4e2a\u8bdd\u9898,\u5404\u6709\u4e24\u5929\u7684\u8bc1\u636e(\u5f3a)
        for (i in 0 until 5) {
            p.apply("com.news", listOf(ev(0, pkg = "com.news")), listOf(new(0, label = "news $i")), t0, zone)
            p.apply("com.news", listOf(ev(0, at = t0 + day, pkg = "com.news")), listOf(new(0, label = "news $i")), t0 + day, zone)
        }
        // \u8fd9\u4e2a App \u7684\u4e24\u4e2a\u8bdd\u9898,\u5404\u53ea\u6709\u4e00\u5929(\u5f31)
        p.apply("com.shop", listOf(ev(0), ev(1)), listOf(new(0, label = "running shoes"), new(1, label = "tents")), t0, zone)
        val now = t0 + day
        // \u4e0d\u8bf4\u662f\u54ea\u4e2a App:\u53ea\u6309\u5f3a\u5ea6,\u4e09\u4e2a\u4f4d\u7f6e\u5168\u662f\u522b\u7684 App \u7684
        assertTrue(p.strongest(now, limit = 3).all { it.label.startsWith("news") })
        // \u8bf4\u4e86:\u5b83\u81ea\u5df1\u7684\u4e24\u4e2a\u90fd\u5728,\u6392\u5728\u524d\u9762;\u5269\u4e0b\u7684\u4f4d\u7f6e\u6309\u5f3a\u5ea6\u8865
        val shown = p.strongest(now, limit = 3, packageName = "com.shop")
        assertEquals(setOf("running shoes", "tents"), shown.take(2).map { it.label }.toSet())
        assertTrue(shown[2].label.startsWith("news"))
        // \u4f4d\u7f6e\u591f\u65f6\u4e00\u4e2a\u4e0d\u5c11
        assertEquals(7, p.strongest(now, packageName = "com.shop").size)
        // \u6ca1\u63a8\u8fc7\u4e1c\u897f\u7684 App:\u548c\u4e0d\u8bf4\u4e00\u6837
        assertEquals(p.strongest(now, limit = 3), p.strongest(now, limit = 3, packageName = "com.other"))
        // \u81ea\u5df1\u7684\u8bdd\u9898\u6bd4\u4f4d\u7f6e\u8fd8\u591a\u7684 App:\u53ea\u5360\u4e09\u5206\u4e4b\u4e8c(\u6311\u5b83\u81ea\u5df1\u6700\u5f3a\u7684),\u5269\u4e0b\u7684\u7ed9\u5176\u4f59\u7684\u91cc\u6700\u5f3a\u7684,\u4e0d\u628a\u522b\u7684 App \u7684\u5168\u6324\u51fa\u53bb
        // (\u300ctents\u300d\u518d\u6dfb\u4e24\u5929,\u6210\u4e86\u6700\u5f3a\u7684)
        p.apply("com.shop", listOf(ev(0, at = t0 - day)), listOf(new(0, label = "tents")), now, zone)
        p.apply("com.shop", listOf(ev(0, at = t0 + day)), listOf(new(0, label = "tents")), now, zone)
        val news = p.strongest(now, limit = 3, packageName = "com.news")
        assertEquals(listOf(true, true, false), news.map { it.label.startsWith("news") })
        assertEquals("tents", news[2].label)
        // \u516d\u4e2a\u4f4d\u7f6e:\u5b83\u81ea\u5df1\u7684\u5360\u56db\u4e2a,\u7b2c\u4e94\u4e2a\u662f\u522b\u4eba\u6700\u5f3a\u7684,\u6700\u540e\u4e00\u4e2a\u6309\u5f3a\u5ea6\u8f6e\u5230\u5b83\u81ea\u5df1\u5269\u4e0b\u7684\u90a3\u4e2a
        val six = p.strongest(now, limit = 6, packageName = "com.news")
        assertEquals(listOf(true, true, true, true, false, true), six.map { it.label.startsWith("news") })
        assertEquals("tents", six[4].label)
    }

    @Test fun dataRoundTrip() {
        val p = TopicPool()
        p.apply("com.shop", listOf(ev(0, outcome = LearnOutcome.Opened)), listOf(new(0)), t0, zone)
        val back = TopicPool(p.data())
        assertEquals(p.all(), back.all())
        back.apply("com.shop", listOf(ev(0)), listOf(new(0, label = "other")), t0, zone)
        assertEquals(2, back.all().map { it.id }.toSet().size)
    }

    // \u8bdd\u9898 id \u4e0d\u91cd\u7528:\u65b0\u8d77\u4e86\u8bdd\u9898\u5374\u6ca1\u5b58\u4e0a(\u8fdb\u7a0b\u6ca1\u4e86\u3001\u5b58\u76d8\u5931\u8d25),\u91cd\u65b0\u8bfb\u51fa\u65e7\u7684\u90a3\u4efd\u540e\u518d\u8d77\u7684\u8bdd\u9898\u4e0d\u80fd\u62ff\u5230\u540c\u4e00\u4e2a id——
    // \u522b\u5904(\u8054\u7cfb\u4eba\u4e0a\u8fde\u7740\u7684\u8bdd\u9898)\u53ef\u80fd\u8fd8\u8bb0\u7740\u90a3\u4e2a id,\u4f1a\u8fde\u5230\u4e0d\u76f8\u5e72\u7684\u8bdd\u9898\u4e0a
    @Test fun idsAreNotReusedAfterALostSave() {
        val p = TopicPool()
        p.apply("com.shop", listOf(ev(0)), listOf(new(0, label = "kept")), t0, zone)
        val saved = p.data()
        p.apply("com.shop", listOf(ev(0)), listOf(new(0, label = "lost")), t0, zone)
        val lost = p.all().first { it.label == "lost" }.id
        val back = TopicPool(saved)
        back.apply("com.shop", listOf(ev(0)), listOf(new(0, label = "later")), t0, zone)
        assertTrue(lost !in back.all().map { it.id })
        // \u6574\u4e2a\u6c60\u5b50\u6ca1\u4e86\u3001\u4ece\u7a7a\u7684\u91cd\u6765\u4e5f\u4e00\u6837
        val fresh = TopicPool()
        fresh.apply("com.shop", listOf(ev(0)), listOf(new(0, label = "again")), t0, zone)
        assertTrue(fresh.all().single().id !in p.all().map { it.id })
    }

    // \u7ed9\u7684 id \u548c\u5df2\u6709\u7684\u649e\u4e86\u5c31\u518d\u8981\u4e00\u4e2a
    @Test fun aCollidingNewIdIsNotUsed() {
        val ids = ArrayDeque(listOf("a", "a", "a", "b"))
        val p = TopicPool(newId = { ids.removeFirst() })
        p.apply("com.shop", listOf(ev(0), ev(1)), listOf(new(0, label = "one"), new(1, label = "two")), t0, zone)
        assertEquals(mapOf("one" to "a", "two" to "b"), p.all().associate { it.label to it.id })
    }

    // \u4e00\u6b21\u56de\u590d\u5bf9\u4e00\u4e2a\u8bdd\u9898\u6700\u591a\u8bb0\u4e00\u5929:\u8de8\u4e86\u5348\u591c\u7684\u4e00\u6279\u3001\u51e0\u6761\u5f52\u7eb3\u6307\u7740\u540c\u4e00\u4e2a\u8bdd\u9898,\u90fd\u4e0d\u80fd\u51ed\u4e00\u6b21\u5224\u65ad\u5c31\u51d1\u51fa\u300c\u5df2\u786e\u7acb\u300d
    @Test fun oneReplyCountsAsOneDayPerTopic() {
        val events = listOf(ev(0, at = t0), ev(1, at = t0 + day))
        val p = TopicPool()
        p.apply("com.shop", events, listOf(new(0, 1)), t0 + day, zone)
        // \u8bb0\u5728\u5f15\u7528\u7684\u901a\u77e5\u91cc\u6700\u65b0\u90a3\u6761\u7684\u65e5\u5b50\u4e0a
        assertEquals(mapOf("com.shop" to listOf(20_001L)), p.all().single().evidence)
        assertFalse(p.all().single().established)
        // \u62c6\u6210\u4e24\u6761\u540c\u540d\u7684\u65b0\u8bdd\u9898\u3001\u5404\u5f15\u7528\u4e00\u5929\u7684,\u4e5f\u4e00\u6837
        val q = TopicPool()
        q.apply("com.shop", events, listOf(new(0), new(1)), t0 + day, zone)
        assertEquals(mapOf("com.shop" to listOf(20_001L)), q.all().single().evidence)
        // \u4e00\u6761\u5f15\u7528\u5df2\u6709\u7684\u3001\u4e00\u6761\u65b0\u8d77\u540c\u540d\u7684,\u4e5f\u5e76\u5728\u4e00\u8d77\u7b97
        val r = TopicPool()
        r.apply("com.shop", listOf(ev(0, at = t0 - 5 * day)), listOf(new(0)), t0 - 5 * day, zone)
        val id = r.all().single().id
        val applied = r.apply("com.shop", events, listOf(LearnSignal(listOf(0), topicId = id), new(1)), t0 + day, zone)
        assertEquals(listOf(19_995L, 20_001L), r[id]!!.evidence.getValue("com.shop"))
        assertEquals(2, applied.applied)
        assertEquals(mapOf(0 to setOf(id), 1 to setOf(id)), applied.byEvent)
        assertEquals(t0 + day, r[id]!!.lastSeenMs)
    }

    // \u8bc1\u636e\u7684\u65e5\u5b50\u662f\u901a\u77e5\u53d1\u51fa\u7684\u90a3\u5929,\u4e0d\u662f\u5224\u65ad\u7684\u90a3\u5929:\u540c\u4e00\u5929\u7684\u901a\u77e5\u5206\u4e24\u5929\u5224,\u8fd8\u662f\u4e00\u5929
    @Test fun judgingOnAnotherDayAddsNoDay() {
        val p = TopicPool()
        p.apply("com.shop", listOf(ev(0, at = t0)), listOf(new(0)), t0, zone)
        p.apply("com.shop", listOf(ev(0, at = t0 + 60_000L)), listOf(new(0)), t0 + day, zone)
        assertEquals(1, p.all().single().days)
        assertFalse(p.all().single().established)
    }

    // \u7528\u6237\u5355\u72ec\u5220\u6389\u7684\u8bdd\u9898\u4e0d\u518d\u88ab\u5b66\u56de\u6765:\u540c\u540d\u7684\u65b0\u8bdd\u9898\u4e0d\u6536,\u4e0d\u7ba1\u5f52\u5230\u54ea\u4e00\u79cd\u3001\u5927\u5c0f\u5199\u548c\u7a7a\u767d\u600e\u4e48\u5199;\u522b\u7684\u540d\u5b57\u7167\u5e38\u6536
    @Test fun aDeletedTopicNameIsNotLearnedAgain() {
        val p = TopicPool()
        p.apply("com.shop", listOf(ev(0)), listOf(new(0)), t0, zone)
        assertTrue(p.delete(p.all().single().id))
        assertEquals(1, p.blockedCount)
        val r = p.apply("com.shop", listOf(ev(0), ev(1), ev(2)),
            listOf(new(0), new(1, kind = TopicKind.Interest, label = " Running  SHOES "), new(2, label = "trail shoes")), t0 + 1, zone)
        assertEquals(listOf("trail shoes"), p.all().map { it.label })
        assertEquals(2, r.blocked)
        assertEquals(1, r.applied)
        assertEquals(0, r.missing)
        assertEquals(setOf(2), r.byEvent.keys)
        // \u5b58\u4e0b\u6765\u7684\u53ea\u6709\u6307\u7eb9,\u6ca1\u6709\u5220\u6389\u7684\u90a3\u4e2a\u540d\u5b57;\u8bfb\u56de\u6765\u7167\u6837\u62e6
        val data = p.data()
        assertEquals(listOf(TopicPool.fingerprint("running shoes")), data.blocked)
        assertFalse(data.toString().contains("running shoes", ignoreCase = true))
        val back = TopicPool(data)
        back.apply("com.shop", listOf(ev(0)), listOf(new(0)), t0 + 2, zone)
        assertEquals(listOf("trail shoes"), back.all().map { it.label })
        // \u91cd\u65b0\u5141\u8bb8\u4e4b\u540e\u53ef\u4ee5\u518d\u5b66
        assertTrue(back.allowAgain())
        assertFalse(back.allowAgain())
        back.apply("com.shop", listOf(ev(0)), listOf(new(0)), t0 + 3, zone)
        assertEquals(listOf("trail shoes", "running shoes"), back.all().map { it.label })
    }

    // \u7559\u7740\u7684\u540c\u540d\u8bdd\u9898\u7167\u5e38\u7528:\u5148\u8ba4\u5df2\u6709\u7684,\u8981\u65b0\u8d77\u65f6\u624d\u770b\u662f\u4e0d\u662f\u5220\u6389\u8fc7\u7684\u540d\u5b57
    @Test fun aKeptTopicWithABlockedNameKeepsWorking() {
        val p = TopicPool()
        p.apply("com.shop", listOf(ev(0), ev(1)), listOf(new(0), new(1, kind = TopicKind.Interest)), t0, zone)
        val (shopping, interest) = p.all()
        assertTrue(p.delete(shopping.id))
        // \u540c\u540d\u3001\u53e6\u4e00\u79cd\u7684\u90a3\u4e2a\u8fd8\u5728:\u6a21\u578b\u518d\u63d0\u5b83(\u6309\u540d\u5b57\u65b0\u8d77)\u7b97\u5f15\u7528\u5b83,\u7167\u5e38\u52a0\u8bc1\u636e
        val r = p.apply("com.mail", listOf(ev(0, at = t0 + day, pkg = "com.mail")), listOf(new(0, kind = TopicKind.Interest)), t0 + day, zone)
        assertEquals(1, r.applied)
        assertEquals(0, r.blocked)
        assertEquals(setOf("com.shop", "com.mail"), p[interest.id]!!.evidence.keys)
        // \u5220\u6389\u7684\u90a3\u4e00\u79cd\u4e0d\u4f1a\u501f\u6b64\u56de\u6765
        assertEquals(1, p.apply("com.shop", listOf(ev(0)), listOf(new(0)), t0 + day, zone).blocked)
        assertEquals(1, p.all().size)
    }

    // \u53ea\u6709\u5355\u72ec\u5220\u624d\u8bb0\u300c\u4e0d\u518d\u8bb0\u5f55\u300d:\u6e05\u7a7a\u5168\u90e8\u3001\u6e05\u6389\u67d0\u4e2a App \u7684\u3001\u5220\u6389\u654f\u611f\u7684\u3001\u4e45\u4e86\u5fd8\u6389\u7684\u3001\u6570\u91cf\u6ee1\u4e86\u6324\u6389\u7684\u90fd\u4e0d\u8bb0
    @Test fun onlyASingleDeleteBlocksAName() {
        val cleared = TopicPool()
        cleared.apply("com.shop", listOf(ev(0)), listOf(new(0)), t0, zone)
        cleared.clear()
        val byApp = TopicPool()
        byApp.apply("com.shop", listOf(ev(0)), listOf(new(0)), t0, zone)
        assertEquals(1, byApp.clearApp("com.shop").size)
        val sensitive = TopicPool()
        sensitive.apply("com.shop", listOf(ev(0)), listOf(new(0).copy(sensitive = true)), t0, zone, allowSensitive = true)
        assertEquals(1, sensitive.deleteSensitive().size)
        val faded = TopicPool()
        faded.apply("com.shop", listOf(ev(0)), listOf(new(0)), t0, zone)
        assertEquals(1, faded.maintain(t0 + 400 * day).size)
        for (p in listOf(cleared, byApp, sensitive, faded)) {
            assertEquals(0, p.blockedCount)
            assertTrue(p.all().isEmpty())
            p.apply("com.shop", listOf(ev(0, at = t0 + 400 * day)), listOf(new(0)), t0 + 400 * day, zone, allowSensitive = true)
            assertEquals(1, p.all().size)
        }
        // \u6e05\u7a7a\u5168\u90e8\u662f\u91cd\u6765,\u4f46\u4e4b\u524d\u5355\u72ec\u5220\u8fc7\u7684\u540d\u5b57\u8fd8\u8bb0\u7740
        val both = TopicPool()
        both.apply("com.shop", listOf(ev(0), ev(1)), listOf(new(0), new(1, label = "tent")), t0, zone)
        both.delete(both.all().first { it.label == "tent" }.id)
        both.clear()
        assertEquals(1, both.blockedCount)
        // \u540d\u5355\u6709\u4e0a\u9650,\u591a\u4e86\u4e22\u6700\u65e9\u7684
        val many = TopicPool()
        repeat(LearnTuning.TOPIC_BLOCKED_CAP + 3) { i ->
            many.apply("com.shop", listOf(ev(0)), listOf(new(0, label = "topic $i")), t0, zone)
            many.delete(many.all().single().id)
        }
        assertEquals(LearnTuning.TOPIC_BLOCKED_CAP, many.blockedCount)
        assertEquals(0, many.apply("com.shop", listOf(ev(0)), listOf(new(0, label = "topic 0")), t0, zone).blocked)
        assertEquals(1, many.apply("com.shop", listOf(ev(0)), listOf(new(0, label = "topic 5")), t0, zone).blocked)
    }

    // \u65e7\u7248\u672c\u5b58\u4e0b\u6765\u7684(\u6ca1\u6709\u300c\u4e0d\u518d\u8bb0\u5f55\u300d\u7684\u540d\u5355):\u7167\u6837\u8bfb\u5f97\u51fa\u6765
    // ---- \u7528\u6237\u628a\u4e00\u4e2a\u8bdd\u9898\u5e76\u8fdb\u53e6\u4e00\u4e2a ----

    /**
     * \u4e24\u4e2a\u8bf4\u6cd5\u5dee\u4e0d\u591a\u7684\u8bdd\u9898,\u8fd4\u56de (a, b) \u7684 id\u3002a\u300ctrail shoes\u300d:com.shop \u4e24\u5929(\u6628\u5929\u3001\u4eca\u5929),\u70b9\u5f00 1\u3001\u5212\u6389 1\u3002
     * b\u300crunning shoes\u300d:com.shop \u4eca\u5929\u3001com.mall \u660e\u5929,\u70b9\u5f00 1\u3002
     */
    private fun twins(p: TopicPool): Pair<String, String> {
        p.apply("com.shop", listOf(ev(0, at = t0 - day, outcome = LearnOutcome.Opened)), listOf(new(0, label = "trail shoes")), t0 - day, zone)
        p.apply("com.shop", listOf(ev(0, outcome = LearnOutcome.Dismissed), ev(1)), listOf(new(0, label = "trail shoes"), new(1)), t0, zone)
        p.apply("com.mall", listOf(ev(0, at = t0 + day, pkg = "com.mall", outcome = LearnOutcome.Opened)), listOf(new(0)), t0 + day, zone)
        val (a, b) = p.all()
        return a.id to b.id
    }

    @Test fun mergingAddsOneTopicsEvidenceToTheOther() {
        val p = TopicPool()
        val (a, b) = twins(p)
        assertTrue(p.merge(a, b))
        val t = p.all().single()
        assertEquals(b, t.id)
        assertEquals("running shoes", t.label)
        assertEquals(TopicKind.Shopping, t.kind)
        // \u540c\u4e00\u4e2a App \u540c\u4e00\u5929\u4e24\u8fb9\u90fd\u6709\u7684\u53ea\u7b97\u4e00\u4efd
        assertEquals(mapOf("com.shop" to listOf(19_999L, 20_000L), "com.mall" to listOf(20_001L)), t.evidence)
        assertEquals(3, t.days)
        assertTrue(t.established)
        assertEquals(2, t.opened)
        assertEquals(1, t.dismissed)
        assertEquals(t0 - day, t.firstSeenMs)
        assertEquals(t0 + day, t.lastSeenMs)
        // \u5df2\u7ecf\u5e76\u6389\u7684\u3001\u540c\u4e00\u4e2a\u3001\u6ca1\u6709\u7684:\u4ec0\u4e48\u90fd\u4e0d\u505a
        assertFalse(p.merge(a, b))
        assertFalse(p.merge(b, b))
        assertFalse(p.merge(b, "nope"))
        assertEquals(t, p.all().single())
        // \u5e76\u6389\u4e0d\u662f\u5220\u6389:\u540d\u5b57\u4e0d\u8fdb\u300c\u4e0d\u518d\u8bb0\u5f55\u300d
        assertEquals(0, p.blockedCount)
    }

    // \u5e76\u6389\u7684\u90a3\u4e2a\u540d\u5b57,\u6a21\u578b\u4e4b\u540e\u518d\u65b0\u8d77(\u4e0d\u7ba1\u5f52\u5230\u54ea\u4e00\u79cd\u3001\u5927\u5c0f\u5199\u548c\u7a7a\u767d\u600e\u4e48\u5199):\u7b97\u5f15\u7528\u5e76\u8fdb\u53bb\u7684\u90a3\u4e2a,\u4e0d\u53e6\u8d77
    @Test fun aMergedAwayNameIsCountedOnTheTopicItWentInto() {
        val p = TopicPool()
        val (a, b) = twins(p)
        p.merge(a, b)
        val r = p.apply("com.shop", listOf(ev(0, at = t0 + 2 * day), ev(1, at = t0 + 2 * day)),
            listOf(new(0, kind = TopicKind.Interest, label = " Trail  SHOES "), new(1, label = "tents")), t0 + 2 * day, zone)
        assertEquals(setOf(b), r.byEvent.getValue(0))
        assertEquals(2, r.applied)
        assertEquals(listOf("running shoes", "tents"), p.all().map { it.label })
        assertEquals(20_002L, p[b]!!.evidence.getValue("com.shop").last())
        // \u5e76\u7684\u90a3\u4e00\u523b\u5728\u9014\u7684\u8bf7\u6c42,\u56de\u590d\u91cc\u5f15\u7528\u7684\u8fd8\u662f\u5e76\u6389\u7684\u90a3\u4e2a id:\u4e5f\u7b97\u5230\u5e76\u8fdb\u53bb\u7684\u90a3\u4e2a\u4e0a,\u4e0d\u4e22
        val late = p.apply("com.mall", listOf(ev(0, at = t0 + 3 * day, pkg = "com.mall")), listOf(LearnSignal(listOf(0), topicId = a)), t0 + 3 * day, zone)
        assertEquals(1, late.applied)
        assertEquals(0, late.missing)
        assertEquals(20_003L, p[b]!!.evidence.getValue("com.mall").last())
        // \u5b58\u4e0b\u6765\u7684\u53ea\u6709\u6307\u7eb9,\u6ca1\u6709\u5e76\u6389\u7684\u90a3\u4e2a\u540d\u5b57;\u5b58\u6210\u6587\u4ef6\u518d\u8bfb\u56de\u6765\u7167\u6837\u8ba4
        val data = p.data()
        assertEquals(mapOf(TopicPool.fingerprint("trail shoes") to b), data.merged)
        assertFalse(data.toString().contains("trail", ignoreCase = true))
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val back = TopicPool(json.decodeFromString(TopicPoolData.serializer(), json.encodeToString(TopicPoolData.serializer(), data)))
        back.apply("com.shop", listOf(ev(0, at = t0 + 4 * day)), listOf(new(0, label = "trail shoes")), t0 + 4 * day, zone)
        assertEquals(listOf("running shoes", "tents"), back.all().map { it.label })
        assertEquals(20_004L, back[b]!!.evidence.getValue("com.shop").last())
        assertEquals(data.merged, back.data().merged)
    }

    // \u5e76\u8fc7\u51e0\u56de\u7684:\u540d\u5b57\u4e00\u8def\u8ddf\u5230\u6700\u540e\u5e76\u8fdb\u53bb\u7684\u90a3\u4e2a;\u5355\u72ec\u5220\u6389\u5e76\u597d\u7684\u90a3\u4e2a,\u5e76\u8fdb\u8fc7\u5b83\u7684\u540d\u5b57\u4e5f\u90fd\u4e0d\u518d\u8bb0
    @Test fun mergedNamesFollowLaterMergesAndAreBlockedWithTheTopic() {
        val p = TopicPool()
        val four = listOf(new(0, label = "a"), new(1, label = "b"), new(2, label = "c"), new(3, label = "d"))
        p.apply("com.shop", listOf(ev(0), ev(1), ev(2), ev(3)), four, t0, zone)
        val (a, b, c, d) = p.all().map { it.id }
        assertTrue(p.merge(a, b))
        assertTrue(p.merge(b, c))
        assertEquals(mapOf(TopicPool.fingerprint("a") to c, TopicPool.fingerprint("b") to c), p.data().merged)
        // \u5728\u9014\u7684\u8bf7\u6c42\u5f15\u7528\u6700\u65e9\u5e76\u6389\u7684\u90a3\u4e2a:\u8ddf\u5230 c
        val late = p.apply("com.shop", listOf(ev(0, at = t0 + day)), listOf(LearnSignal(listOf(0), topicId = a)), t0 + day, zone)
        assertEquals(setOf(c), late.byEvent.getValue(0))
        // \u5220\u6389 c:a\u3001b\u3001c \u4e09\u4e2a\u540d\u5b57\u90fd\u4e0d\u518d\u8bb0;d \u4e0d\u53d7\u5f71\u54cd
        assertTrue(p.delete(c))
        assertEquals(3, p.blockedCount)
        assertTrue(p.data().merged.isEmpty())
        val r = p.apply("com.shop", listOf(ev(0), ev(1), ev(2), ev(3)), four, t0 + day, zone)
        assertEquals(3, r.blocked)
        assertEquals(1, r.applied)
        assertEquals(listOf(d), p.all().map { it.id })
        // \u91cd\u65b0\u5141\u8bb8\u4e4b\u540e\u53ef\u4ee5\u518d\u5b66(\u522b\u540d\u5df2\u7ecf\u6ca1\u4e86,\u662f\u65b0\u8d77\u7684\u8bdd\u9898)
        assertTrue(p.allowAgain())
        p.apply("com.shop", listOf(ev(0)), listOf(new(0, label = "a")), t0 + day, zone)
        assertEquals(listOf("d", "a"), p.all().map { it.label })
    }

    // \u300c\u4e0d\u518d\u8bb0\u5f55\u300d\u548c\u5e76\u6389\u662f\u540c\u4e00\u4e2a\u540d\u5b57\u4e0a\u7684\u4e24\u79cd\u51b3\u5b9a,\u540e\u505a\u7684\u7b97\u6570;\u5e76\u8fdb\u53bb\u7684\u8bdd\u9898\u4e0d\u662f\u5355\u72ec\u5220\u6389\u800c\u662f\u6e05\u6389\u7684,\u90a3\u4e2a\u540d\u5b57\u53ef\u4ee5\u91cd\u65b0\u5b66
    @Test fun aNameIsEitherBlockedOrMergedWhicheverTheUserDidLast() {
        val three = listOf(new(0), new(1, kind = TopicKind.Interest), new(2, label = "tents"))
        // \u540c\u540d\u7684\u4e24\u79cd:\u5220\u6389\u4e00\u79cd(\u540d\u5b57\u8fdb\u4e86\u300c\u4e0d\u518d\u8bb0\u5f55\u300d),\u518d\u628a\u7559\u7740\u7684\u90a3\u79cd\u5e76\u8fdb\u522b\u7684 → \u8fd9\u4e2a\u540d\u5b57\u6539\u6210\u7b97\u5230\u90a3\u8fb9
        val p = TopicPool()
        p.apply("com.shop", listOf(ev(0), ev(1), ev(2)), three, t0, zone)
        val (shopping, interest, tents) = p.all().map { it.id }
        assertTrue(p.delete(shopping))
        assertTrue(p.merge(interest, tents))
        assertEquals(0, p.blockedCount)
        val r = p.apply("com.shop", listOf(ev(0, at = t0 + day)), listOf(new(0)), t0 + day, zone)
        assertEquals(0, r.blocked)
        assertEquals(setOf(tents), r.byEvent.getValue(0))
        assertEquals(1, p.all().size)
        // \u53cd\u8fc7\u6765:\u540d\u5b57\u5e76\u6389\u4e4b\u540e,\u540c\u540d\u7684\u53e6\u4e00\u79cd\u88ab\u5355\u72ec\u5220\u6389 → \u8fd9\u4e2a\u540d\u5b57\u4e0d\u518d\u8bb0
        val q = TopicPool()
        q.apply("com.shop", listOf(ev(0), ev(1), ev(2)), three, t0, zone)
        val (s2, i2, t2) = q.all().map { it.id }
        assertTrue(q.merge(s2, t2))
        // \u7559\u7740\u7684\u540c\u540d\u90a3\u4e00\u79cd\u7167\u5e38\u7528(\u5148\u8ba4\u5df2\u6709\u7684)
        assertEquals(setOf(i2), q.apply("com.shop", listOf(ev(0)), listOf(new(0, kind = TopicKind.Interest)), t0, zone).byEvent.getValue(0))
        assertTrue(q.delete(i2))
        assertTrue(q.data().merged.isEmpty())
        assertEquals(1, q.apply("com.shop", listOf(ev(0, at = t0 + day)), listOf(new(0)), t0 + day, zone).blocked)
        assertEquals(listOf(t2), q.all().map { it.id })
        // \u5e76\u8fdb\u53bb\u7684\u8bdd\u9898\u88ab\u6e05\u6389\u4e86(\u4e0d\u662f\u5355\u72ec\u5220):\u522b\u540d\u8ddf\u7740\u4e0d\u7b97\u6570,\u90a3\u4e2a\u540d\u5b57\u7167\u5e38\u53ef\u4ee5\u518d\u5b66,\u4e5f\u4e0d\u8fdb\u300c\u4e0d\u518d\u8bb0\u5f55\u300d
        val c = TopicPool()
        val (a, b) = twins(c)
        c.merge(a, b)
        assertEquals(setOf(b), c.clearApp("com.shop") + c.clearApp("com.mall"))
        assertTrue(c.data().merged.isEmpty())
        assertEquals(0, c.blockedCount)
        c.apply("com.shop", listOf(ev(0)), listOf(new(0, label = "trail shoes")), t0, zone)
        assertEquals(listOf("trail shoes"), c.all().map { it.label })
        // \u6e05\u7a7a\u5168\u90e8\u4e5f\u4e00\u6837
        val e = TopicPool()
        val (x, y) = twins(e)
        e.merge(x, y)
        e.clear()
        assertTrue(e.data().merged.isEmpty())
        e.apply("com.shop", listOf(ev(0)), listOf(new(0, label = "trail shoes")), t0, zone)
        assertEquals(listOf("trail shoes"), e.all().map { it.label })
    }

    // \u6709\u4e00\u4e2a\u662f\u654f\u611f\u7684,\u5e76\u5b8c\u5c31\u662f\u654f\u611f\u7684(\u53ea\u4f1a\u53d8\u4e25);\u6bcf\u4e2a App \u7559\u7684\u5929\u6570\u3001\u4e00\u4e2a\u8bdd\u9898\u7559\u7684 App \u6570\u7167\u65e7\u6709\u4e0a\u9650
    @Test fun mergingKeepsTheStricterFlagAndTheCaps() {
        val p = TopicPool()
        val diabetes = new(0, kind = TopicKind.Interest, label = "Diabetes")
        p.apply("com.health", listOf(ev(0, pkg = "com.health")), listOf(diabetes.copy(sensitive = true)), t0, zone, allowSensitive = true)
        p.apply("com.shop", listOf(ev(0)), listOf(new(0)), t0, zone)
        val (sensitive, plain) = p.all().map { it.id }
        assertTrue(p.merge(sensitive, plain))
        assertTrue(p[plain]!!.sensitive)
        // \u300c\u654f\u611f\u7c7b\u63a8\u65ad\u300d\u5173\u7740\u65f6,\u5e76\u6389\u7684\u90a3\u4e2a\u540d\u5b57\u518d\u6765\u4e5f\u4e0d\u52a0\u8bc1\u636e(\u5e76\u8fdb\u53bb\u7684\u90a3\u4e2a\u662f\u654f\u611f\u7684\u4e86)
        val r = p.apply("com.health", listOf(ev(0, at = t0 + day, pkg = "com.health")), listOf(diabetes), t0 + day, zone)
        assertEquals(1, r.missing)
        assertEquals(2, p[plain]!!.evidenceCount)
        // \u4e0a\u9650:from \u6709 20 \u4e2a App(\u5404\u4e00\u5929,\u8d8a\u5f80\u540e\u8d8a\u65b0)\u548c\u4e00\u4e2a\u5171\u6709\u7684 App;into \u6709 5 \u4e2a\u66f4\u65b0\u7684 App \u548c\u90a3\u4e2a\u5171\u6709\u7684
        val cap = LearnTuning.APPS_PER_TOPIC
        val from = ObservedTopic("kx", TopicKind.Shopping, "x", 1, 2,
            (0 until cap - 1).associate { "com.a$it" to listOf(20_000L + it) } + ("com.same" to (0 until 60).map { 20_000L + it }))
        val into = ObservedTopic("ky", TopicKind.Shopping, "y", 3, 4,
            (0 until 5).associate { "com.b$it" to listOf(20_100L + it) } + ("com.same" to (30 until 90).map { 20_000L + it }))
        val q = TopicPool(TopicPoolData(topics = listOf(from, into)))
        assertTrue(q.merge("kx", "ky"))
        val e = q["ky"]!!.evidence
        assertEquals(cap, e.size)
        assertEquals((30 until 90).map { 20_000L + it }, e.getValue("com.same"))
        assertTrue((0 until 5).all { "com.b$it" in e })
        // from \u7684 19 \u4e2a\u91cc\u6700\u65e7\u7684 5 \u4e2a\u8ba9\u51fa\u4f4d\u7f6e
        assertTrue((0 until 5).none { "com.a$it" in e })
        assertTrue((5 until cap - 1).all { "com.a$it" in e })
    }

    // \u300c\u5e76\u5165\u300d\u65f6\u5217\u51fa\u6765\u7684\u5176\u4ed6\u8bdd\u9898:\u540d\u5b57\u50cf\u7684\u6392\u5728\u524d\u9762,\u5176\u4f59\u6309\u5f3a\u5ea6
    @Test fun lookAlikeNamesComeFirstWhenPickingWhereToMerge() {
        val p = TopicPool()
        p.apply("com.shop", listOf(ev(0), ev(1), ev(2), ev(3)),
            listOf(new(0, label = "AI \u7f16\u7a0b\u5de5\u5177"), new(1, label = "\u9732\u8425\u88c5\u5907"), new(2, label = "ai\u7f16\u7a0b\u52a9\u624b"), new(3, label = "\u7f16\u7a0b")), t0, zone)
        // \u300c\u9732\u8425\u88c5\u5907\u300d\u591a\u4e00\u5929\u8bc1\u636e(\u6700\u5f3a),\u540d\u5b57\u4e0d\u50cf,\u8fd8\u662f\u6392\u5728\u50cf\u7684\u540e\u9762
        p.apply("com.shop", listOf(ev(0, at = t0 + day)), listOf(new(0, label = "\u9732\u8425\u88c5\u5907")), t0 + day, zone)
        val all = p.all()
        val of = all.first { it.label == "AI \u7f16\u7a0b\u5de5\u5177" }
        assertEquals(listOf("ai\u7f16\u7a0b\u52a9\u624b", "\u7f16\u7a0b", "\u9732\u8425\u88c5\u5907"), TopicPool.mergeCandidates(of, all, t0 + day).map { it.label })
        // \u90fd\u4e0d\u50cf\u7684:\u6309\u5f3a\u5ea6
        val camping = all.first { it.label == "\u9732\u8425\u88c5\u5907" }
        assertEquals(3, TopicPool.mergeCandidates(camping, all, t0 + day).size)
        assertFalse(camping in TopicPool.mergeCandidates(camping, all, t0 + day))
    }

    @Test fun olderTopicFilesStillDecode() {
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        // \u540d\u5355\u662f\u7a7a\u7684\u65f6\u5019\u4e0d\u5199\u8fdb\u6587\u4ef6:\u8fd9\u5c31\u662f\u65e7\u7248\u672c\u6587\u4ef6\u7684\u6837\u5b50
        val old = json.encodeToString(TopicPoolData.serializer(), TopicPoolData(topics = listOf(ObservedTopic("k1", TopicKind.Shopping, "running shoes", 1, 2))))
        assertFalse(old, "blocked" in old)
        assertFalse(old, "merged" in old)
        val p = TopicPool(json.decodeFromString(TopicPoolData.serializer(), old))
        assertEquals(listOf("running shoes"), p.all().map { it.label })
        assertEquals(0, p.blockedCount)
    }
}
