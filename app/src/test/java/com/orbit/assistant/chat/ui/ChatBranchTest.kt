package com.orbit.assistant.chat.ui

import com.orbit.assistant.core.agent.AttachedPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.orbit.assistant.settings.ui.models.Page

/** \u957f\u6309\u54ea\u4e00\u6761\u6d88\u606f\u80fd\u5206\u652f:\u53ea\u6709\u5df2\u7b54\u5b8c\u7684\u56de\u7b54,\u4e14\u8fd9\u4e2a\u5bf9\u8bdd\u6ca1\u6709\u4efb\u52a1\u5728\u8dd1\u3002 */
class ChatBranchTest {
    private fun exchange(status: ExchangeStatus) = Exchange("\u95ee", emptyList(), status, live = false)

    @Test fun aFinishedAnswerCanBranch() {
        val exchanges = listOf(exchange(ExchangeStatus.Done("\u7b54", null)), exchange(ExchangeStatus.Working))
        assertEquals(0, branchableTurn(exchanges, "r0", blocked = false))
    }

    @Test fun failedAndCancelledTurnsCanBranch() {
        assertEquals(0, branchableTurn(listOf(exchange(ExchangeStatus.Failed("\u51fa\u9519"))), "r0", blocked = false))
        assertEquals(0, branchableTurn(listOf(exchange(ExchangeStatus.Cancelled())), "r0", blocked = false))
    }

    @Test fun userMessagesSteersAndStatusCardsCannotBranch() {
        val exchanges = listOf(exchange(ExchangeStatus.Done("\u7b54", null)))
        assertNull(branchableTurn(exchanges, "u0", blocked = false))
        assertNull(branchableTurn(exchanges, "m0-steer", blocked = false))
        assertNull(branchableTurn(exchanges, "selectable-answer", blocked = false))
        assertNull(branchableTurn(exchanges, "r", blocked = false))
        assertNull(branchableTurn(exchanges, "r9", blocked = false))
    }

    @Test fun unfinishedTurnsCannotBranch() {
        assertNull(branchableTurn(listOf(exchange(ExchangeStatus.Working)), "r0", blocked = false))
        assertNull(branchableTurn(listOf(exchange(ExchangeStatus.WaitingUnlock)), "r0", blocked = false))
        assertNull(branchableTurn(listOf(exchange(ExchangeStatus.Queued("\u6392\u961f"))), "r0", blocked = false))
        assertNull(branchableTurn(listOf(exchange(ExchangeStatus.NeedsInput("\u95ee", null))), "r0", blocked = false))
        assertNull(branchableTurn(listOf(exchange(ExchangeStatus.Paused("\u7a0d\u7b49"))), "r0", blocked = false))
        assertNull(branchableTurn(listOf(exchange(ExchangeStatus.NeedsTakeover("\u4ed8\u6b3e", "\u8bf7\u63a5\u7ba1"))), "r0", blocked = false))
    }

    @Test fun aConversationWithARunningTaskCannotBranch() {
        val exchanges = listOf(exchange(ExchangeStatus.Done("\u7b54", null)))
        assertNull(branchableTurn(exchanges, "r0", blocked = true))
    }

    @Test fun onlyUserMessagesCanRetry() {
        val exchanges = listOf(exchange(ExchangeStatus.Done("\u7b54", null)))
        assertEquals(0, retryableTurn(exchanges, "u0", blocked = false))
        assertNull(retryableTurn(exchanges, "r0", blocked = false))
        assertNull(retryableTurn(exchanges, "m0-steer", blocked = false))
        assertNull(retryableTurn(exchanges, "u1", blocked = false))
        assertNull(retryableTurn(exchanges, "u", blocked = false))
        assertNull(retryableTurn(exchanges, "u0", blocked = true))
        assertNull(retryableTurn(listOf(exchange(ExchangeStatus.Done("\u7b54", null)).copy(goal = " ")), "u0", blocked = false))
    }

    /** \u8fd9\u4e00\u8f6e\u8fd8\u6ca1\u7ed3\u675f\u65f6\u7528\u6237\u7684\u8bdd\u4e5f\u4e0d\u80fd\u91cd\u65b0\u95ee:\u83dc\u5355\u4e0d\u663e\u793a,\u548c\u70b9\u4e86\u4e4b\u540e\u7684\u5224\u65ad\u4e00\u81f4\u3002 */
    @Test fun unfinishedTurnsCannotRetry() {
        listOf(
            ExchangeStatus.Working, ExchangeStatus.WaitingUnlock, ExchangeStatus.Queued("\u6392\u961f"),
            ExchangeStatus.NeedsInput("\u95ee", null), ExchangeStatus.Paused("\u7a0d\u7b49"), ExchangeStatus.NeedsTakeover("\u4ed8\u6b3e", "\u8bf7\u63a5\u7ba1"),
        ).forEach { status ->
            val exchanges = listOf(exchange(status))
            assertNull(retryableTurn(exchanges, "u0", blocked = false))
            assertFalse(canRetryAt(exchanges, 0, blocked = false))
        }
        assertEquals(0, retryableTurn(listOf(exchange(ExchangeStatus.Failed("\u51fa\u9519"))), "u0", blocked = false))
        assertEquals(0, retryableTurn(listOf(exchange(ExchangeStatus.Cancelled())), "u0", blocked = false))
    }

    /** \u83dc\u5355\u7528\u7684\u952e\u5224\u65ad\u548c\u52a8\u4f5c\u7528\u7684\u8f6e\u6b21\u5224\u65ad\u662f\u540c\u4e00\u4e2a:\u80fd\u663e\u793a\u5c31\u80fd\u505a,\u4e0d\u80fd\u505a\u5c31\u4e0d\u663e\u793a\u3002 */
    @Test fun menuAndActionAgree() {
        val statuses = listOf(ExchangeStatus.Done("\u7b54", null), ExchangeStatus.Working, ExchangeStatus.Queued("\u6392\u961f"), ExchangeStatus.Cancelled())
        for (status in statuses) for (blocked in listOf(true, false)) for (goal in listOf("\u95ee", " ")) {
            val exchanges = listOf(exchange(status).copy(goal = goal))
            assertEquals(canBranchAt(exchanges, 0, blocked), branchableTurn(exchanges, "r0", blocked) != null)
            assertEquals(canRetryAt(exchanges, 0, blocked), retryableTurn(exchanges, "u0", blocked) != null)
        }
    }

    @Test fun retryTextKeepsOnlyWhatTheUserWrote() {
        assertEquals("\u5e2e\u6211\u6539\u4e00\u4e0b", retryText("\u5e2e\u6211\u6539\u4e00\u4e0b"))
        assertEquals(
            "\u5e2e\u6211\u6539\u4e00\u4e0b",
            retryText("> [Quoting your earlier reply]\n> \u4e4b\u524d\u7684\u8bdd\n\n\u5e2e\u6211\u6539\u4e00\u4e0b"),
        )
        assertEquals("", retryText("\u9644\u4ef6:/workspace/inbox/a.pdf(1 KB)"))
        assertEquals("", retryText("[[screen:s1]]"))
        val page = AttachedPage.compose(AttachedPage.Page("https://a.example/", "\u9875", "\u9009\u4e2d\u7684\u5b57"), "\u5e2e\u6211\u6539\u4e00\u4e0b")
        assertEquals("\u5e2e\u6211\u6539\u4e00\u4e0b", retryText(page))
        assertFalse(needsReattach(page))
        assertTrue(needsReattach("[[screen:s1]]\n\u5e2e\u6211\u770b\u770b"))
        assertTrue(needsReattach("\u770b\u8fd9\u4e2a\n\u9644\u4ef6:/workspace/inbox/a.pdf(1 KB)"))
        assertFalse(needsReattach("\u53ea\u662f\u6587\u5b57"))
    }
}
