package com.orbit.assistant.proactive

import com.orbit.assistant.chat.ConversationStore
import com.orbit.assistant.chat.CurrentChat
import com.orbit.assistant.core.agent.NoticeTurn
import com.orbit.assistant.core.agent.Turn
import com.orbit.assistant.core.proactive.NoticeHint
import com.orbit.assistant.core.proactive.NoticeHints
import com.orbit.assistant.core.proactive.NoticeRecord
import com.orbit.assistant.core.proactive.NoticeTalk
import com.orbit.assistant.core.proactive.TriageDecision
import com.orbit.assistant.core.proactive.TriageMark
import com.orbit.assistant.core.proactive.TriageVerdict
import com.orbit.assistant.settings.FeatureFlagsCapsuleTest
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class NoticeTalksTest {
    @get:Rule val tmp = TemporaryFolder()

    private val day = 86_400_000L
    private val t0 = 20_000 * day + 9 * 3_600_000L
    private val raw = FeatureFlagsCapsuleTest.MemoryPrefs()
    private val store by lazy { ConversationStore(tmp.newFolder("c")) }
    private var n = 0
    private fun talks(io: kotlinx.coroutines.CoroutineDispatcher = kotlinx.coroutines.Dispatchers.Unconfined) =
        NoticeTalks(store, ProactivePrefs(raw), { ZoneOffset.UTC }, { "id${++n}" }, io)

    @Test fun firstOpenStartsAConversationWithNoUserWords() {
        val t = talks()
        assertNull(t.today(t0))
        val id = t.post("picked 1", "Notifications · Oct 4", t0)
        val turn = store.turns(id).single()
        assertEquals("", turn.userText)
        assertEquals("picked 1", turn.outcome)
        assertEquals("succeeded", turn.status)
        assertEquals("notice:id1", turn.runId)
        assertTrue(NoticeTurn.isNotice(turn))
        // \u8bbe\u6210\u4e86\u5f53\u524d\u5bf9\u8bdd(\u60ac\u6d6e\u7a97\u7684\u5361\u7247\u63a5\u7740\u5b83),\u4fa7\u680f\u91cc\u6709\u3001\u6709\u6807\u9898
        assertEquals(CurrentChat.Open(id), store.currentChat())
        assertEquals("Notifications · Oct 4", store.list().single { it.id == id }.title)
        assertEquals(id, t.today(t0))
    }

    @Test fun sameDayContinuesInTheSameConversationEvenAfterTheUserReplied() {
        val t = talks()
        val id = t.post("picked 1", "title", t0)
        store.append(id, Turn("\u7b2c\u4e00\u6761\u5e2e\u6211\u56de\u4e2a\u597d\u7684", "\u5df2\u56de\u590d", "succeeded", runId = "run-1"))
        store.setCurrent(CurrentChat.Fresh)
        assertEquals(id, t.post("picked 2", "another title", t0 + 3 * 3_600_000L))
        assertEquals(listOf("picked 1", "\u5df2\u56de\u590d", "picked 2"), store.turns(id).map { it.outcome })
        assertEquals(listOf(true, false, true), store.turns(id).map(NoticeTurn::isNotice))
        assertEquals("title", store.title(id))
        assertEquals(CurrentChat.Open(id), store.currentChat())
        // \u6362\u4e00\u4e2a\u8fdb\u7a0b(\u540c\u4e00\u4efd\u8bb0\u5f55)\u4e5f\u63a5\u5f97\u4e0a
        assertEquals(id, talks().today(t0 + 4 * 3_600_000L))
    }

    @Test fun nextDayOrADeletedConversationStartsANewOne() {
        val t = talks()
        val first = t.post("a", "title", t0)
        assertNull(t.today(t0 + day))
        val second = t.post("b", "title 2", t0 + day)
        assertNotEquals(first, second)
        assertEquals(listOf("b"), store.turns(second).map { it.outcome })
        store.delete(second)
        assertNull(t.today(t0 + day))
        val third = t.post("c", "title 3", t0 + day)
        assertNotEquals(second, third)
    }

    // \u5206\u652f\u5e26\u7740\u63d0\u9192\u90a3\u4e00\u8f6e\u7684,\u65b0\u5bf9\u8bdd\u7167\u6837\u8ba4\u5f97\u51fa(\u4fdd\u62a4\u8ddf\u7740\u8d70);\u4ece\u63d0\u9192\u4e4b\u524d\u5206\u51fa\u53bb\u7684\u4e0d\u5e26
    @Test fun branchingKeepsTheNoticeTurn() {
        store.append("x", Turn("\u4f60\u597d", "\u4f60\u597d!", "succeeded", runId = "r0"))
        val prefs = ProactivePrefs(raw)
        prefs.hintTalk = "x" to 20_000L
        val id = talks().post("picked", "title", t0)
        assertEquals("x", id)
        store.append(id, Turn("\u5e2e\u6211\u56de\u4e00\u4e0b", "\u5df2\u56de\u590d", "succeeded", runId = "r1"))
        assertTrue(store.branch(id, "with", throughTurn = 2))
        assertTrue(NoticeTurn.tainted(store.turns("with")))
        assertTrue(store.branchBefore(id, "without", beforeTurn = 1))
        assertFalse(NoticeTurn.tainted(store.turns("without")))
        // \u91cd\u65b0\u8bfb(\u6362\u4e00\u4e2a\u8fdb\u7a0b)\u4e5f\u8fd8\u8ba4\u5f97
        assertTrue(NoticeTurn.tainted(ConversationStore(tmp.root.resolve("c")).turns(id)))
    }

    private fun rec(key: String, posted: Long) = NoticeRecord(key, "com.chat", posted, "t-$key", "x-$key")
    private fun board(vararg rs: NoticeRecord) = NoticeHints().also { h ->
        h.sync(rs.toList(), rs.associate { it.key to TriageMark.Done(it.postedAtMs, TriageVerdict(TriageDecision.Surface, "why")) }, true)
    }
    private fun draft(fresh: List<NoticeHint>) = if (fresh.isEmpty()) null else NoticeTalks.Draft(fresh.joinToString(",") { it.key }, "title", fresh.size)

    @Test fun openWritesTheUnseenOnesAndMarksThemSeen() = runTest {
        val t = talks()
        val h = board(rec("a", 1), rec("b", 2))
        val id = t.open(h, t0, ::draft)!!
        assertEquals(listOf("b,a"), store.turns(id).map { it.outcome })
        assertEquals(0, h.state.value.unseen)
        // \u6ca1\u6709\u65b0\u7684:\u4ec0\u4e48\u90fd\u4e0d\u5199,\u56de\u5230\u540c\u4e00\u4e2a\u5bf9\u8bdd
        assertEquals(id, t.open(h, t0 + 1, ::draft))
        assertEquals(1, store.turns(id).size)
        // \u4e00\u4e2a\u90fd\u6ca1\u6709\u3001\u4eca\u5929\u4e5f\u6ca1\u5f00\u8fc7:null
        assertNull(talks().open(NoticeHints(), t0 + day, ::draft))
    }

    // \u8fde\u70b9\u4e24\u4e0b\u3001\u4e24\u4e2a\u5165\u53e3\u540c\u65f6\u70b9:\u540c\u6837\u51e0\u6761\u53ea\u5199\u4e00\u904d
    @Test fun overlappingOpensWriteTheSameHintsOnce() = runTest {
        val io = StandardTestDispatcher(testScheduler)
        val t = talks(io)
        val h = board(rec("a", 1), rec("b", 2))
        val one = async { t.open(h, t0, ::draft) }
        val two = async { t.open(h, t0, ::draft) }
        advanceUntilIdle()
        val id = one.await()!!
        assertEquals(id, two.await())
        assertEquals(listOf("b,a"), store.turns(id).map { it.outcome })
        assertEquals(2, h.state.value.seenTotal)
    }

    // \u5199\u7684\u8fc7\u7a0b\u4e2d\u65b0\u6765\u7684\u63d0\u9192\u6ca1\u7ed9\u7528\u6237\u770b\u8fc7:\u4e0d\u7b97\u770b\u8fc7,\u4e0b\u6b21\u70b9\u5f00\u518d\u5199
    @Test fun hintsArrivingDuringTheWriteStayUnseen() = runTest {
        val t = talks()
        val a = rec("a", 1); val b = rec("b", 2)
        val h = board(a)
        val id = t.open(h, t0) { fresh ->
            h.sync(listOf(a, b), listOf(a, b).associate { it.key to TriageMark.Done(it.postedAtMs, TriageVerdict(TriageDecision.Surface, "why")) }, true)
            draft(fresh)
        }!!
        assertEquals(listOf("a"), store.turns(id).map { it.outcome })
        assertEquals(listOf("b"), h.state.value.list.filter { !it.seen }.map { it.key })
        assertEquals(id, t.open(h, t0 + 1, ::draft))
        assertEquals(listOf("a", "b"), store.turns(id).map { it.outcome })
    }

    // \u5199\u4e0d\u8fdb\u53bb:\u629b\u51fa\u6765,\u90a3\u51e0\u6761\u4e0d\u7b97\u770b\u8fc7
    @Test fun aFailedWriteLeavesTheHintsUnseen() = runTest {
        val h = board(rec("a", 1))
        try {
            talks().open(h, t0) { throw java.io.IOException("disk") }
            fail()
        } catch (e: java.io.IOException) {}
        assertEquals(1, h.state.value.unseen)
    }

    // \u4e00\u6761\u6d88\u606f\u6700\u591a\u5217 6 \u6761:\u7b2c 7 \u6761\u6ca1\u5199\u8fdb\u5bf9\u8bdd,\u5c31\u4e0d\u80fd\u7b97\u770b\u8fc7——\u5b83\u7559\u7740,\u63d0\u9192\u7684\u6570\u5b57\u8fd8\u5728,\u518d\u70b9\u4e00\u6b21\u63a5\u7740\u5217\u51fa\u6765
    @Test fun hintsThatDidNotFitInTheMessageStayUnseen() = runTest {
        val store = ConversationStore(tmp.newFolder("conversations-fit"))
        val talks = NoticeTalks(store, ProactivePrefs(FeatureFlagsCapsuleTest.MemoryPrefs()), { ZoneOffset.UTC }, io = Dispatchers.Unconfined)
        val records = (1..7).map { NoticeRecord("k$it", "com.chat", it.toLong(), "title$it", "unique-private-text-$it") }
        val board = NoticeHints().also { h ->
            h.sync(records, records.associate { it.key to TriageMark.Done(it.postedAtMs, TriageVerdict(TriageDecision.Surface, "why")) }, true)
        }
        val copy = NoticeTalk.Copy({ "showing $it" }, { "reason $it" }, { "and $it more" }, "reply if needed")
        // \u548c ProactiveRuntime.openHintTalk \u4e00\u6837\u7684\u5199\u6cd5
        val draft: (List<NoticeHint>) -> NoticeTalks.Draft? = { fresh ->
            NoticeTalk.compose(fresh.map { NoticeTalk.Item("chat", "09:00", it.title, it.text, it.reason) }, copy)
                ?.let { NoticeTalks.Draft(it.text, "notices", it.shown) }
        }
        assertEquals(7, board.state.value.unseen)
        val conversation = talks.open(board, 1_700_000_000_000, draft)!!
        val first = store.turns(conversation).single().outcome
        assertFalse("unique-private-text-1" in first)
        for (i in 2..7) assertTrue("$i", "unique-private-text-$i" in first)
        assertTrue("and 1 more" in first)
        assertEquals(1, board.state.value.unseen)
        // \u518d\u70b9\u4e00\u6b21:\u5269\u4e0b\u7684\u90a3\u4e00\u6761\u5217\u51fa\u6765,\u8fd9\u56de\u90fd\u770b\u8fc7\u4e86
        assertEquals(conversation, talks.open(board, 1_700_000_000_000, draft))
        val second = store.turns(conversation).last().outcome
        assertTrue("unique-private-text-1" in second)
        assertFalse("unique-private-text-2" in second)
        assertEquals(0, board.state.value.unseen)
        assertEquals(2, store.turns(conversation).size)
    }
}
