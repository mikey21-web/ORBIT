package com.orbit.assistant.core.safety.verify

import com.orbit.assistant.core.run.record.RunEvent
import org.junit.Assert.assertEquals
import org.junit.Test

class RecordedVerificationsTest {
    private var t = 0L
    private fun reply(step: Int, tool: String?, answer: String = "a$step") =
        RunEvent.ModelReply(++t, step, "", tool, if (tool == "finish") """{"answer":"$answer"}""" else "{}", null, null, null)
    private fun result(step: Int, tool: String) = RunEvent.ToolResult(++t, step, tool, """{"ok":true}""", null, null)
    private fun verifier(step: Int? = null) = RunEvent.Verifier(++t, "fail", "{}", step)

    // \u5e73\u5e38\u7684\u4e00\u6b65:\u6838\u67e5\u8bb0\u5728 finish \u56de\u590d\u4e4b\u524d;\u6700\u540e\u4e00\u8f6e:\u8bb0\u5728\u4e4b\u540e\u3002\u4e24\u79cd\u987a\u5e8f\u6df7\u5728\u4e00\u6761\u8bb0\u5f55\u91cc\u4e5f\u5404\u914d\u5404\u7684
    @Test fun legacyRecordsPairEitherOrder() {
        val ev = listOf(
            reply(1, "phone_observe"), result(1, "phone_observe"),
            verifier(), reply(2, "finish"), result(2, "finish"),
            reply(3, "phone_observe"), result(3, "phone_observe"),
            reply(4, "finish"), result(4, "finish"), verifier(),
        )
        assertEquals(listOf(2 to 3, 9 to 7), RecordedVerifications.pairs(ev))
    }

    // \u4e24\u6b21 finish \u7d27\u6328\u7740:\u5148\u6838\u67e5\u540e\u8bb0\u56de\u590d\u7684\u90a3\u6b21\u4e0d\u4f1a\u88ab\u914d\u5230\u4e0a\u4e00\u6b21 finish
    @Test fun backToBackFinishesDoNotSwap() {
        val ev = listOf(verifier(), reply(1, "finish"), result(1, "finish"), verifier(), reply(2, "finish"), result(2, "finish"))
        assertEquals(listOf(0 to 1, 3 to 4), RecordedVerifications.pairs(ev))
    }

    @Test fun stepPairsRegardlessOfPosition() {
        // \u5e26 step \u7684:\u6700\u540e\u4e00\u8f6e\u7684\u6838\u67e5(\u5728\u56de\u590d\u4e4b\u540e)\u540e\u9762\u8fd8\u8ddf\u7740\u522b\u7684 finish \u4e5f\u914d\u5bf9\u6b63\u786e
        val ev = listOf(reply(1, "finish"), result(1, "finish"), verifier(1), reply(2, "finish"), verifier(2))
        assertEquals(listOf(2 to 0, 4 to 3), RecordedVerifications.pairs(ev))
    }

    @Test fun evidenceExcludesTheCheckedFinishItself() {
        val ev = listOf(reply(1, "phone_observe"), result(1, "phone_observe"), reply(2, "finish"), result(2, "finish"), verifier(2))
        val (v, f) = RecordedVerifications.pairs(ev).single()
        assertEquals(listOf(ev[0], ev[1]), RecordedVerifications.before(ev, v, f))
    }
}
