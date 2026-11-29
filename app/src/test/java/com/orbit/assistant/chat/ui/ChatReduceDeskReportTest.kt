package com.orbit.assistant.chat.ui

import com.orbit.assistant.core.agent.DeskTurn
import com.orbit.assistant.core.agent.Turn
import com.orbit.assistant.frontdesk.DeskNotifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** \u524d\u53f0\u5199\u8fdb\u4f1a\u8bdd\u7684\u8f6e\u6b21\u91cd\u8bfb\u51fa\u6765:\u524d\u53f0\u7684\u4e00\u95ee\u4e00\u7b54\u5e26\u7740\u5b83\u6d3e\u51fa\u7684\u4efb\u52a1,\u6c47\u62a5\u662f\u4e00\u53e5\u6b63\u5e38\u7684\u56de\u8bdd,\u4e0d\u662f\u5931\u8d25\u3002 */
class ChatReduceDeskReportTest {
    @Test fun deskReportRowRendersAsAReply() {
        val exchange = ChatReduce.fromTurn(Turn(userText = "", outcome = "\u8ba2\u7968\uff1a\u529e\u597d\u4e86\uff1a\u660e\u65e9 8 \u70b9", status = DeskNotifier.STATUS))
        val status = exchange.status
        assertTrue("desk_report \u4e0d\u80fd\u663e\u793a\u6210\u5931\u8d25: $status", status is ExchangeStatus.Done)
        assertEquals("\u8ba2\u7968\uff1a\u529e\u597d\u4e86\uff1a\u660e\u65e9 8 \u70b9", (status as ExchangeStatus.Done).answer)
        assertEquals("", exchange.goal)
        // \u753b\u6210\u4e00\u53e5\u524d\u53f0\u56de\u8bdd
        assertEquals("\u8ba2\u7968\uff1a\u529e\u597d\u4e86\uff1a\u660e\u65e9 8 \u70b9", exchange.deskReply)
    }

    @Test fun deskTurnRestoresBubbleReplyAndCards() {
        val ex = ChatReduce.fromTurn(Turn("\u5e2e\u6211\u8ba2\u65e5\u6599,\u518d\u67e5\u6c47\u7387", "\u597d,\u4e24\u4ef6\u90fd\u4ea4\u7ed9\u540e\u9762\u4e86\u3002", DeskTurn.STATUS, runId = "desk:1",
            deskTasks = listOf("c1", "c2")))
        assertEquals("\u5e2e\u6211\u8ba2\u65e5\u6599,\u518d\u67e5\u6c47\u7387", ex.goal)
        assertEquals("\u597d,\u4e24\u4ef6\u90fd\u4ea4\u7ed9\u540e\u9762\u4e86\u3002", ex.deskReply)
        assertEquals(listOf("c1", "c2"), ex.deskTasks)
        assertTrue(ex.status is ExchangeStatus.Done)
        assertEquals("desk:1", ex.runId)
        assertEquals(null, ex.recordedRun)
    }

    @Test fun restoredDeskRowsKeepOrderAndNoEmptyDoneBubble() {
        val turns = listOf(
            Turn("\u5e2e\u6211\u8ba2\u65e5\u6599", "\u597d,\u6211\u8ba9\u540e\u9762\u53bb\u8ba2\u3002", DeskTurn.STATUS, runId = "desk:1", deskTasks = listOf("c1")),
            // \u53ea\u6d3e\u4e86\u5355\u3001\u524d\u53f0\u4e00\u53e5\u8bdd\u6ca1\u8bf4(\u901a\u8bdd\u91cc\u5e38\u89c1):\u53ea\u6709\u7528\u6237\u6c14\u6ce1,\u4e0d\u753b\u7a7a\u7684\u300c\u5b8c\u6210\u300d
            Turn("\u987a\u4fbf\u67e5\u6c47\u7387", "", DeskTurn.STATUS, deskTasks = listOf("c2")),
            Turn("", "\u8ba2\u65e5\u6599:\u529e\u597d\u4e86", DeskTurn.REPORT_STATUS, deskTasks = listOf("c1")),
            Turn("\u8c22\u8c22", "\u4e0d\u5ba2\u6c14\u3002", DeskTurn.STATUS, runId = "desk:3"),
        )
        val exchanges = turns.map(ChatReduce::fromTurn)
        assertEquals(listOf("\u597d,\u6211\u8ba9\u540e\u9762\u53bb\u8ba2\u3002", "", "\u8ba2\u65e5\u6599:\u529e\u597d\u4e86", "\u4e0d\u5ba2\u6c14\u3002"), exchanges.map { it.deskReply })
        assertTrue(exchanges.all { it.status is ExchangeStatus.Done })
        assertTrue(deskReplyShown(exchanges[0]))
        assertTrue(!deskReplyShown(exchanges[1]))
        // \u6c47\u62a5\u90a3\u4e00\u884c\u6307\u7684\u662f\u6d3e\u8fc7\u7684\u90a3\u4ef6,\u4e0d\u7b97\u65b0\u6d3e(\u300c\u8fd9\u4e2a\u5bf9\u8bdd\u91cc\u7684\u4e8b\u300d\u4e0d\u91cd\u590d\u5217);\u5bf9\u8bdd\u91cc\u4e0d\u5939\u4efb\u52a1\u5361\u7247
        assertEquals(emptyList<String>(), exchanges[2].deskCards)
        assertEquals("c1", exchanges[2].deskRef)
        assertEquals(
            listOf("u0", "r0", "u1", "r1", "r2", "u3", "r3"),
            chatItemKeys(exchanges, kept = null, phoneSetupRow = null, hasBlocked = false),
        )
    }
}
