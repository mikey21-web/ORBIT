package com.orbit.assistant.calls

import com.orbit.assistant.core.agent.Turn
import com.orbit.assistant.frontdesk.DeskNotifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OwnerQuestionsTest {
    private val written = mutableListOf<Pair<String, Turn>>()
    private val questions = OwnerQuestions(
        write = { id, turn -> written += id to turn },
        askedLine = { question, notified -> "\u95ee\uff1a$question" + if (notified) "" else "\uff08\u901a\u77e5\u5173\u4e86\uff09" },
        answeredLine = { "\u5df2\u8f6c\u544a" },
        withdrawnLine = { "\u5df2\u64a4\u56de" },
    )

    @Test fun theQuestionLandsInTheOwnersConversation() {
        questions.open("chat-1", "\u80fd\u4e0d\u80fd\u6539\u5230\u5468\u65e5", notified = true) {}
        val (id, turn) = written.single()
        assertEquals("chat-1", id)
        assertEquals("", turn.userText)
        assertEquals("\u95ee\uff1a\u80fd\u4e0d\u80fd\u6539\u5230\u5468\u65e5", turn.outcome)
        assertEquals(DeskNotifier.STATUS, turn.status)
    }

    @Test fun theNextMessageInThatConversationAnswersAndTheNotificationReplyIsThenIgnored() {
        val answers = mutableListOf<String>()
        val handle = questions.open("chat-1", "\u51e0\u70b9\u5230", notified = true) { answers += it }
        assertFalse(questions.answerIn("chat-2", "\u4e03\u70b9"))
        assertTrue(questions.answerIn("chat-1", "\u4e03\u70b9"))
        assertEquals(listOf("\u4e03\u70b9"), answers)
        assertEquals("\u4e03\u70b9", written.last().second.userText)
        assertEquals("\u5df2\u8f6c\u544a", written.last().second.outcome)
        // \u5148\u5230\u7684\u7b97\u6570,\u95ee\u9898\u5df2\u7ecf\u6e05\u6389
        assertFalse(questions.answer(handle.token, "\u516b\u70b9"))
        assertFalse(questions.answerIn("chat-1", "\u4e5d\u70b9"))
        assertNull(questions.question(handle.token))
        assertEquals(listOf("\u4e03\u70b9"), answers)
    }

    @Test fun aNotificationReplyWinsAndIsRecordedInTheConversationToo() {
        val answers = mutableListOf<String>()
        val handle = questions.open("chat-1", "\u8981\u5305\u95f4\u5417", notified = true) { answers += it }
        assertTrue(questions.answer(handle.token, "\u4e0d\u8981"))
        assertEquals(listOf("\u4e0d\u8981"), answers)
        assertEquals("\u4e0d\u8981", written.last().second.userText)
        assertFalse(questions.answerIn("chat-1", "\u8981"))
    }

    @Test fun aCallWithoutAnOwnerConversationOnlyAnswersThroughTheNotification() {
        val answers = mutableListOf<String>()
        val handle = questions.open(null, "\u51e0\u4e2a\u4eba", notified = true) { answers += it }
        assertTrue(written.isEmpty())
        assertEquals("\u51e0\u4e2a\u4eba", questions.question(handle.token))
        assertTrue(questions.answer(handle.token, "\u56db\u4e2a"))
        assertEquals(listOf("\u56db\u4e2a"), answers)
        assertTrue(written.isEmpty())
    }

    @Test fun aQuietQuestionSaysSoInTheConversation() {
        questions.open("chat-1", "\u51e0\u70b9\u5230", notified = false) {}
        assertEquals("\u95ee\uff1a\u51e0\u70b9\u5230\uff08\u901a\u77e5\u5173\u4e86\uff09", written.single().second.outcome)
    }

    @Test fun cancelledQuestionsTakeNoAnswer() {
        val handle = questions.open("chat-1", "\u51e0\u70b9\u5230", notified = true) { error("no answer after cancel") }
        questions.cancel(handle.token)
        assertFalse(questions.answerIn("chat-1", "\u4e03\u70b9"))
        assertFalse(questions.answer(handle.token, "\u4e03\u70b9"))
        assertEquals(1, written.size)
    }

    @Test fun blankAnswersDoNotCount() {
        val handle = questions.open("chat-1", "\u51e0\u70b9\u5230", notified = true) { error("blank is not an answer") }
        assertFalse(questions.answerIn("chat-1", "  "))
        assertFalse(questions.answer(handle.token, ""))
        assertEquals("\u51e0\u70b9\u5230", questions.question(handle.token))
    }

    // \u7535\u8bdd\u6302\u4e86\u3001\u95ee\u9898\u8fd8\u6ca1\u56de:\u4f1a\u8bdd\u91cc\u8865\u4e00\u884c\u300c\u5df2\u64a4\u56de\u300d,\u4e4b\u540e\u5728\u8fd9\u91cc\u6253\u7684\u5b57\u7167\u5e38\u4ea4\u7ed9\u524d\u53f0,\u4e0d\u518d\u5f53\u6210\u56de\u7b54
    @Test fun aQuestionLeftOpenAtHangupIsWithdrawnInTheConversation() {
        val handle = questions.open("chat-1", "\u8981\u4e0d\u8981\u52a0\u8fa3", notified = true) { error("no answer after hangup") }
        questions.withdraw(handle.token)
        assertEquals(listOf("\u95ee\uff1a\u8981\u4e0d\u8981\u52a0\u8fa3", "\u5df2\u64a4\u56de"), written.map { it.second.outcome })
        assertEquals("", written.last().second.userText)
        assertEquals(DeskNotifier.STATUS, written.last().second.status)
        assertFalse(questions.answerIn("chat-1", "\u52a0"))
        // \u5df2\u56de\u7684\u3001\u5df2\u64a4\u7684\u518d\u64a4\u4e00\u6b21\u4e0d\u518d\u5199
        questions.withdraw(handle.token)
        val answered = questions.open("chat-1", "\u51e0\u70b9\u5230", notified = true) {}
        assertTrue(questions.answerIn("chat-1", "\u4e03\u70b9"))
        questions.withdraw(answered.token)
        assertEquals(4, written.size)
        // \u6ca1\u6709\u6240\u5c5e\u4f1a\u8bdd\u7684\u7535\u8bdd\u6ca1\u5730\u65b9\u5199
        questions.withdraw(questions.open(null, "\u51e0\u4e2a\u4eba", notified = true) {}.token)
        assertEquals(4, written.size)
    }
}
