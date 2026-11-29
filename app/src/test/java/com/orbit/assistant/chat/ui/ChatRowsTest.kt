package com.orbit.assistant.chat.ui

import com.orbit.assistant.cap.phone.setup.PhoneSetupPrompt
import com.orbit.assistant.chat.SharedFile
import com.orbit.assistant.task.SteerNote
import com.orbit.assistant.task.SteerState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChatRowsTest {
    private fun count(
        exchanges: List<Exchange>,
        phoneSetupRow: Int? = null,
        hasBlocked: Boolean = false,
    ) = chatItemCount(exchanges, kept = null, phoneSetupRow, hasBlocked)

    @Test
    fun emptyAndBlockedStatesHaveTheirActualRows() {
        assertEquals(1, count(emptyList()))
        assertEquals(1, count(emptyList(), hasBlocked = true))
        assertEquals(1, count(emptyList(), phoneSetupRow = -1, hasBlocked = true))
    }

    @Test
    fun appendedTurnAdvancesTheTailBeforeLazyListMeasuresIt() {
        val previous = List(30) { Exchange("\u95ee\u9898 $it", emptyList(), ExchangeStatus.Done("\u56de\u7b54 $it", null), live = false) }
        val oldTail = count(previous) - 1
        val sent = previous + Exchange("\u521a\u53d1\u9001\u7684\u65b0\u4e00\u8f6e", emptyList(), ExchangeStatus.Working, live = true)
        // \u65b0\u4e00\u8f6e\u662f\u7528\u6237\u6c14\u6ce1\u3001\u5de5\u4f5c\u533a\u3001\u72b6\u6001\u884c\u4e09\u9879\u3002\u8fd9\u4e2a\u76ee\u6807\u53ea\u4f9d\u8d56\u5f53\u524d\u72b6\u6001,\u4e0e\u65e7\u5e03\u5c40\u91cc\u6709\u51e0\u9879\u65e0\u5173\u3002
        assertEquals(oldTail + 3, count(sent) - 1)
    }

    @Test
    fun streamingAnswerAndOptionalRowsStayAlignedWithTheDsl() {
        val working = Exchange("\u95ee", emptyList(), ExchangeStatus.Working, live = true, draft = "\u6b63\u5728\u56de\u7b54")
        assertEquals(3, count(listOf(working)))
        val done = working.copy(status = ExchangeStatus.Done("\u56de\u7b54", null), draft = null, runId = "run")
        assertEquals(2, count(listOf(done)))
        assertEquals(3, count(listOf(done), phoneSetupRow = -1))
        assertEquals(4, count(listOf(done), phoneSetupRow = -1, hasBlocked = true))
    }

    @Test
    fun setupLineFollowsTheTurnThatNeededThePhone() {
        val first = Exchange("\u5f00\u5e94\u7528", emptyList(), ExchangeStatus.Failed("\u624b\u673a\u64cd\u4f5c\u6ca1\u51c6\u5907\u597d"), live = false, runId = "run-1")
        val second = Exchange("\u804a\u4e24\u53e5", emptyList(), ExchangeStatus.Done("\u597d\u7684", null), live = false, runId = "run-2")
        val both = listOf(first, second)
        // \u6302\u5728\u89e6\u53d1\u5b83\u7684\u90a3\u4e00\u8f6e\u540e\u9762:\u7b2c\u4e00\u8f6e\u540e\u9762\u591a\u4e00\u884c,\u672b\u5c3e\u6ca1\u6709
        assertEquals(
            listOf("u0", "r0", "ps0", "u1", "r1"),
            chatItemKeys(both, kept = null, phoneSetupRow = phoneSetupRow(PhoneSetupPrompt.Need("c", "run-1"), "c", both), hasBlocked = false),
        )
        // \u914d\u4e0d\u4e0a\u5177\u4f53\u8f6e\u6b21(\u7f16\u53f7\u8fd8\u6ca1\u540c\u6b65\u8fdb\u6765):\u7167\u65e7\u6302\u5728\u6700\u540e
        assertEquals(
            listOf("u0", "r0", "u1", "r1", "phone-setup"),
            chatItemKeys(both, kept = null, phoneSetupRow = phoneSetupRow(PhoneSetupPrompt.Need("c", "run-9"), "c", both), hasBlocked = false),
        )
    }

    @Test
    fun setupLineStaysOutOfOtherConversationsAndEmptyLists() {
        val ex = Exchange("\u95ee", emptyList(), ExchangeStatus.Done("\u7b54", null), live = false, runId = "run-1")
        val list = listOf(ex)
        // \u522b\u7684\u5bf9\u8bdd\u89e6\u53d1\u7684:\u8fd9\u91cc\u4e0d\u663e\u793a
        assertEquals(null, phoneSetupRow(PhoneSetupPrompt.Need("other", "run-1"), "c", list))
        // \u672c\u5bf9\u8bdd\u3001\u7f16\u53f7\u5bf9\u5f97\u4e0a:\u8ddf\u5728\u90a3\u8f6e\u540e\u9762
        assertEquals(0, phoneSetupRow(PhoneSetupPrompt.Need("c", "run-1"), "c", list))
        // \u672c\u5bf9\u8bdd\u3001\u7f16\u53f7\u5bf9\u4e0d\u4e0a\u6216\u6ca1\u5f00\u51fa\u8bb0\u5f55:\u6302\u6700\u540e
        assertEquals(-1, phoneSetupRow(PhoneSetupPrompt.Need("c", "run-9"), "c", list))
        assertEquals(-1, phoneSetupRow(PhoneSetupPrompt.Need("c", null), "c", list))
        // \u6ca1\u6709\u89e6\u53d1\u3001\u6ca1\u6709\u8f6e\u6b21:\u90fd\u4e0d\u663e\u793a
        assertEquals(null, phoneSetupRow(null, "c", list))
        assertEquals(null, phoneSetupRow(PhoneSetupPrompt.Need("c", "run-1"), "c", emptyList()))
    }

    @Test
    fun keysListRowsInTheSameOrderTheDslEmitsThem() {
        val working = Exchange("\u95ee", emptyList(), ExchangeStatus.Working, live = true, draft = "\u6b63\u5728\u56de\u7b54")
        assertEquals(listOf("u0", "d0", "r0"), chatItemKeys(listOf(working), kept = null, phoneSetupRow = null, hasBlocked = false))

        val steer = SteerNote("s1", "\u6539\u6210\u9760\u7a97", SteerState.Joined, interrupted = "\u88ab\u6253\u65ad", finished = "\u6b63\u5728\u6539")
        val done = Exchange(
            "\u4e70\u7968", emptyList(), ExchangeStatus.Done("\u5b8c\u6210", null), live = false, runId = "run",
            steers = listOf(steer),
            files = listOf(SharedFile("a.txt", 1L, "a.txt", "content://a")),
        )
        assertEquals(
            listOf("u0", "m0-s1", "r0", "f0"),
            chatItemKeys(listOf(done), kept = null, phoneSetupRow = null, hasBlocked = false),
        )
    }

    @Test
    fun targetKeysPointAtTheRenderedRow() {
        val steer = SteerNote("s1", "\u6539\u6210\u9760\u7a97", SteerState.Joined, interrupted = "\u88ab\u6253\u65ad", finished = "\u6b63\u5728\u6539")
        val done = Exchange(
            "\u4e70\u7968", emptyList(), ExchangeStatus.Done("\u5b8c\u6210", null), live = false, runId = "run",
            steers = listOf(steer),
            files = listOf(SharedFile("a.txt", 1L, "a.txt", "content://a")),
        )
        val list = listOf(done)
        assertEquals("u0", chatTargetKey(list, ChatTarget.Message(0, null)))
        assertEquals("m0-s1", chatTargetKey(list, ChatTarget.Message(0, 0)))
        assertEquals("u0", chatTargetKey(list, ChatTarget.Reply(0, 0, interrupted = false)))
        assertEquals("u0", chatTargetKey(list, ChatTarget.Reply(0, 0, interrupted = true)))
        assertEquals("f0", chatTargetKey(list, ChatTarget.Files(0)))
        assertEquals("r0", chatTargetKey(list, ChatTarget.Status(0)))
        assertNull(chatTargetKey(list, ChatTarget.Message(1, null)))
    }

    @Test
    fun withdrawnSteerFallsBackToTheTurnStart() {
        val withdrawn = SteerNote("s1", "\u64a4\u56de\u7684\u8bdd", SteerState.Withdrawn)
        val done = Exchange("\u95ee", emptyList(), ExchangeStatus.Done("\u7b54", null), live = false, steers = listOf(withdrawn))
        assertEquals("u0", chatTargetKey(listOf(done), ChatTarget.Message(0, 0)))
    }
}
