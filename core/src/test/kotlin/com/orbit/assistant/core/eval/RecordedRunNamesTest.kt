package com.orbit.assistant.core.eval

import com.orbit.assistant.core.assembly.legacyNames
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.testing.RECORDED_TOOLS
import com.orbit.assistant.core.testing.TOOLS
import com.orbit.assistant.core.safety.verify.RecordedVerifications
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * \u6539\u540d\u524d\u8bb0\u4e0b\u7684\u8fd0\u884c(\u5982\u8c03\u4f18\u7ec4\u90a3\u4e00\u665a\u7684\u8bb0\u5f55)\u6309\u65e7\u540d\u5bf9\u7167\u8868\u8bfb:\u8bc4\u6d4b\u4ece\u8bb0\u5f55\u91cc\u53d6\u7684\u4e8b\u5b9e\u3001\u6838\u67e5\u5f53\u65f6\u7684\u8bc1\u636e,
 * \u548c\u540c\u4e00\u6b21\u8fd0\u884c\u7528\u73b0\u5728\u7684\u540d\u5b57\u8bb0\u4e0b\u65f6\u4e00\u6a21\u4e00\u6837,\u91cd\u65b0\u6253\u5206\u7ed3\u679c\u4e0d\u53d8\u3002
 */
class RecordedRunNamesTest {
    private var t = 0L
    private fun screen(step: Int, app: String?, vararg names: String) = com.orbit.assistant.core.testing.legacyScreenText(++t, step, app, names.toList())
    private fun reply(step: Int, tool: String, args: String = "{}") = RunEvent.ModelReply(++t, step, "", tool, args, null, null, null)
    private fun result(step: Int, tool: String, json: String) = RunEvent.ToolResult(++t, step, tool, json, null, null)

    /** \u4e00\u6b21\u624b\u673a\u52a0\u7f51\u9875\u3001\u767b\u5f55\u63a5\u7ba1\u540e\u4ea4\u5377\u7684\u8fd0\u884c,\u7528\u73b0\u5728\u7684\u540d\u5b57\u8bb0\u4e0b\u3002 */
    private val current: List<RunEvent> = listOf(
        reply(1, "phone_launch_app", """{"package":"com.example.notes"}"""), result(1, "phone_launch_app", """{"ok":true}"""),
        screen(2, "com.example.notes", "\u65b0\u5efa", "\u641c\u7d22"), reply(2, "phone_type_text", """{"text":"\u4e70\u725b\u5976"}"""), result(2, "phone_type_text", """{"ok":true}"""),
        reply(3, "web_navigate", """{"url":"https://weather.example.com/"}"""), result(3, "web_navigate", """{"ok":true,"url":"https://weather.example.com/","title":"\u5929\u6c14"}"""),
        reply(4, "web_read_page"), result(4, "web_read_page", """{"ok":true,"text":"\u5317\u4eac \u6674 25℃"}"""),
        screen(5, "\u7f51\u7ad9 weather.example.com", "\u6b22\u8fce\u767b\u5f55", "\u8bf7\u8f93\u5165\u5bc6\u7801", "\u767b\u5f55"), reply(5, "handle_obstacle", """{"kind":"login"}"""),
        RunEvent.Barrier(++t, "login"), reply(6, "hand_to_user", """{"reason":"login","message":"\u8bf7\u767b\u5f55"}"""),
        RunEvent.State(++t, "waiting_takeover", "\u8bf7\u767b\u5f55"),
        screen(7, "\u7f51\u7ad9 weather.example.com", "\u5317\u4eac \u6674 25℃"), reply(8, "finish", """{"answer":"\u5317\u4eac\u6674 25℃\n\u4f9d\u636e:\u7f51\u9875\u6b63\u6587"}"""),
        RunEvent.Verifier(++t, "pass", "{}", step = 8),
    )

    /** \u540c\u4e00\u6b21\u8fd0\u884c\u5728\u6539\u540d\u524d\u8bb0\u4e0b\u7684\u6837\u5b50:\u6bcf\u4e2a\u6539\u8fc7\u540d\u7684\u5de5\u5177\u6362\u56de\u5b83\u7684\u65e7\u540d\u3002 */
    private val old: List<RunEvent> = run {
        val legacy = legacyNames()
        val former = legacy.names.flatMap { o -> legacy.replacements(o).map { it to o } }.toMap()
        fun back(n: String) = former[n] ?: n
        current.map { e ->
            when (e) {
                is RunEvent.ModelReply -> e.copy(tool = e.tool?.let(::back))
                is RunEvent.ToolResult -> e.copy(tool = back(e.tool))
                else -> e
            }
        }
    }

    private fun facts(events: List<RunEvent>, tools: com.orbit.assistant.core.tool.ToolIndex) = listOf(
        RunFacts.ledger(events, tools).all, RunFacts.appsSeen(events, tools), RunFacts.appsLaunched(events, tools),
        RunFacts.appsWrittenIn(events, tools), RunFacts.takeoverBarrier(events, tools),
    )

    @Test fun oldNamesRescoreLikeTheCurrentOnes() {
        assertNotEquals("the fixture must really use old names", current.map { (it as? RunEvent.ModelReply)?.tool }, old.map { (it as? RunEvent.ModelReply)?.tool })
        assertEquals(facts(current, TOOLS), facts(old, RECORDED_TOOLS))
        // \u4e0d\u6309\u5bf9\u7167\u8868\u8bfb,\u65e7\u8bb0\u5f55\u53d6\u5230\u7684\u4e8b\u5b9e\u5c31\u4e0d\u4e00\u6837(\u8fd9\u4e2a\u6d4b\u8bd5\u5b88\u5f97\u4f4f)
        assertNotEquals(facts(current, TOOLS), facts(old, TOOLS))
        // \u6838\u67e5\u5f53\u65f6\u7684\u8bc1\u636e\u4e5f\u4e00\u6837
        val (v, f) = RecordedVerifications.pairs(current).single()
        val answer = RecordedVerifications.answer(current, f).orEmpty()
        assertEquals(RecordedVerifications.ledgerSources(current, v, f, "", answer), RecordedVerifications.ledgerSources(old, v, f, "", answer))
    }
}
