package com.orbit.assistant.chat.ui

import com.orbit.assistant.chat.ConversationCall
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatCallMarksTest {
    private fun turn(at: Long, callId: String? = null) =
        Exchange("\u95ee $at", emptyList(), ExchangeStatus.Done("\u7b54 $at", null), live = false, callId = callId, atMs = at)

    private fun List<CallMark>.keys() = map { it.key }

    @Test
    fun `\u901a\u8bdd\u91cc\u7684\u51e0\u8f6e\u524d\u540e\u5404\u4e00\u884c\u5f00\u5934\u548c\u7ed3\u675f`() {
        val call = ConversationCall("a", 150L, 400L, ConversationCall.END_HANGUP, spoke = true)
        val list = listOf(turn(100), turn(200, "a"), turn(300, "a"), turn(500))
        val marks = callMarks(list, listOf(call))
        assertEquals(listOf("call-a"), marks.before(1).keys())
        assertTrue(marks.before(2).isEmpty())
        assertEquals("\u7ed3\u675f\u90a3\u884c\u6392\u5728\u901a\u8bdd\u6700\u540e\u4e00\u8f6e\u540e\u9762", listOf("call-end-a"), marks.before(3).keys())
        assertTrue(marks.tail.isEmpty())
    }

    @Test
    fun `\u8fd8\u5728\u901a\u8bdd\u91cc\u7684\u4e0d\u753b\u7ed3\u675f,\u901a\u8bdd\u5728\u6700\u540e\u65f6\u7ed3\u675f\u884c\u5728\u672b\u5c3e`() {
        val list = listOf(turn(100), turn(200, "a"))
        val live = callMarks(list, listOf(ConversationCall("a", 150L)))
        assertEquals(listOf("call-a"), live.before(1).keys())
        assertTrue(live.tail.isEmpty())
        val ended = callMarks(list, listOf(ConversationCall("a", 150L, 300L, spoke = true)))
        assertEquals(listOf("call-end-a"), ended.tail.keys())
    }

    @Test
    fun `\u6ca1\u8bf4\u8bdd\u7684\u901a\u8bdd\u6309\u63a5\u901a\u65f6\u523b\u6392\u8fdb\u5bf9\u8bdd,\u540e\u9762\u6ca1\u6709\u8f6e\u6b21\u5c31\u6392\u5728\u6700\u540e`() {
        val list = listOf(turn(100), turn(300))
        val silent = ConversationCall("s", 200L, 205L)
        val marks = callMarks(list, listOf(silent))
        assertEquals(listOf(CallMark.Silent(silent)), marks.before(1))
        val late = ConversationCall("t", 400L, 405L)
        assertEquals(listOf(CallMark.Silent(late)), callMarks(list, listOf(late)).tail)
        val ongoing = ConversationCall("u", 400L)
        assertEquals("\u8fd8\u6ca1\u6302\u7684\u7a7a\u901a\u8bdd\u753b\u6210\u5f00\u5934", listOf(CallMark.Start(ongoing)), callMarks(list, listOf(ongoing)).tail)
    }

    @Test
    fun `\u901a\u8bdd\u8bb0\u5f55\u4e22\u4e86\u4e5f\u753b\u5f00\u5934,\u65f6\u523b\u53d6\u7b2c\u4e00\u8f6e\u7684`() {
        val marks = callMarks(listOf(turn(100), turn(200, "x")), emptyList())
        val start = marks.before(1).single()
        assertTrue(start is CallMark.Start)
        assertEquals(200L, start.call.startMs)
    }

    @Test
    fun `\u6ca1\u6709\u901a\u8bdd\u65f6\u4ec0\u4e48\u90fd\u4e0d\u753b`() {
        assertTrue(callMarks(listOf(turn(100)), emptyList()).isEmpty())
    }

    @Test
    fun `\u901a\u8bdd\u884c\u8fdb\u5217\u8868\u7684 key,\u8df3\u5230\u901a\u8bdd\u843d\u5728\u5f00\u5934\u90a3\u884c`() {
        val call = ConversationCall("a", 150L, 400L, spoke = true)
        val list = listOf(turn(100), turn(200, "a"))
        val marks = callMarks(list, listOf(call))
        val keys = chatItemKeys(list, kept = null, phoneSetupRow = null, hasBlocked = false, calls = marks)
        val start = keys.indexOf("call-a")
        assertTrue(start > keys.indexOf("u0") && start < keys.indexOf("u1"))
        assertEquals("call-end-a", keys.last())
        assertEquals("call-a", chatTargetKey(list, ChatTarget.Call("a")))
        assertEquals(keys.size, chatItemCount(list, kept = null, phoneSetupRow = null, hasBlocked = false, calls = marks))
    }

    @Test
    fun `\u53ea\u6709\u4e00\u901a\u6ca1\u8bf4\u8bdd\u7684\u901a\u8bdd\u65f6\u4e0d\u663e\u793a\u7a7a\u5bf9\u8bdd`() {
        val marks = callMarks(emptyList(), listOf(ConversationCall("s", 1L, 5L)))
        val keys = chatItemKeys(emptyList(), kept = null, phoneSetupRow = null, hasBlocked = false, calls = marks)
        assertEquals(listOf("call-s"), keys)
    }
}
