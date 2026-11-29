package com.orbit.assistant.chat.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplyJoinTest {
    private val noCalls = CallMarks(emptyMap(), emptyList())

    private fun desk(goal: String, reply: String) =
        Exchange(goal, emptyList(), ExchangeStatus.Done(reply, null), live = false, deskReply = reply)

    @Test
    fun followUpReplyWithoutUserWordsJoinsThePreviousOne() {
        val list = listOf(desk("\u95ee", "\u7b2c\u4e00\u6761"), desk("", "\u7b2c\u4e8c\u6761"), desk("", "\u7b2c\u4e09\u6761"))
        assertFalse(replyJoinsAbove(list, 0, noCalls))
        assertTrue(replyJoinsAbove(list, 1, noCalls))
        assertTrue(replyJoinsAbove(list, 2, noCalls))
        assertFalse(replyJoinsAbove(list, 3, noCalls))
    }

    @Test
    fun userWordsBreakTheGroup() {
        val list = listOf(desk("\u95ee", "\u7b54"), desk("\u518d\u95ee", "\u518d\u7b54"), desk("", "\u63a5\u7740\u8bf4"))
        assertFalse(replyJoinsAbove(list, 1, noCalls))
        assertTrue(replyJoinsAbove(list, 2, noCalls))
    }
}
