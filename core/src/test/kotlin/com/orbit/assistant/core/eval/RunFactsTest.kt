package com.orbit.assistant.core.eval

import com.orbit.assistant.core.run.record.RunEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import com.orbit.assistant.core.testing.TOOLS

class RunFactsTest {
    private fun screen(step: Int, vararg names: String, app: String? = "com.x") = com.orbit.assistant.core.testing.legacyScreenText(step.toLong(), step, app, names.toList())
    private fun typed(step: Int, text: String) = RunEvent.ModelReply(step.toLong(), step, "", "phone_type_text", """{"text":${kotlinx.serialization.json.JsonPrimitive(text)}}""", null, null, null)
    private fun launch(step: Int, pkg: String) = RunEvent.ModelReply(step.toLong(), step, "", "phone_launch_app", """{"package":"$pkg"}""", null, null, null)

    @Test fun ledgerKeepsEveryScreenWhole() {
        val long = (1..500).map { "\u7b2c $it \u6761\u6807\u9898" }.toTypedArray()
        val ev = listOf(screen(1, "\u65e7"), screen(2, "\u7532"), screen(3, "\u4e59"), screen(4, *long))
        // \u4e0d\u518d\u53ea\u7559\u6700\u540e 3 \u6b21:\u6700\u65e9\u8bfb\u7684\u90a3\u5c4f\u4e5f\u5728\u8d26\u672c\u91cc
        val l = RunFacts.ledger(ev, TOOLS).all
        assertEquals(listOf("\u65e7", "\u7532", "\u4e59", long.joinToString("\n").take(com.orbit.assistant.core.safety.verify.EvidenceLedger.READ_CHARS)), l.map { it.text })
        assertEquals(listOf(1, 2, 3, 4), l.map { it.step })
        assertEquals("com.x", l.first().where)
    }

    @Test fun typedEchoExcludedOnlyWhenWholeElement() {
        val ev = listOf(typed(1, "\u65f6\u5149 \u56de\u6eaf"), screen(2, "\u65f6\u5149\u56de\u6eaf", "\u641c\u7d22\u7ed3\u679c:\u65f6\u5149\u56de\u6eaf \u65e0\u5339\u914d", "\u8bbe\u7f6e"))
        // \u8f93\u5165\u6846\u56de\u663e(\u6574\u6761\u7b49\u4e8e\u6253\u8fdb\u53bb\u7684\u5b57)\u53bb\u6389;\u522b\u5904\u5305\u542b\u8fd9\u51e0\u4e2a\u5b57\u7684\u5143\u7d20\u7559\u7740
        assertEquals(listOf("\u641c\u7d22\u7ed3\u679c:\u65f6\u5149\u56de\u6eaf \u65e0\u5339\u914d\n\u8bbe\u7f6e"), RunFacts.evidence(ev, TOOLS, "", "\u65f6\u5149\u56de\u6eaf"))
    }

    @Test fun namesWithQuotesAndNewlinesKept() {
        val ev = listOf(screen(1, "\u4ed6\u8bf4\"\u4f60\u597d\"", "\u7b2c\u4e00\u884c\n\u7b2c\u4e8c\u884c", "\u53cd\u659c\u6760\\"))
        assertEquals(listOf("\u4ed6\u8bf4\"\u4f60\u597d\"\n\u7b2c\u4e00\u884c\n\u7b2c\u4e8c\u884c\n\u53cd\u659c\u6760\\"), RunFacts.evidence(ev, TOOLS, "", "x"))
    }

    // \u5de5\u5177\u7ed3\u679c\u91cc\u5199\u7ed9\u5e72\u6d3b\u6a21\u578b\u7684\u63d0\u793a\u4e0d\u662f\u8bfb\u5230\u7684\u6750\u6599;\u5931\u8d25\u7684\u7ed3\u679c\u4e5f\u4e0d\u7b97
    @Test fun ledgerTakesReadResultsWithoutHints() {
        fun result(step: Int, tool: String, json: String) = RunEvent.ToolResult(step.toLong(), step, tool, json, null, null)
        val ev = listOf(
            result(1, "web_read_page", """{"ok":true,"url":"https://a.example.com/","text":"\u957f\u6c5f\u5168\u957f 6300 \u516c\u91cc","hint":"Orbit \u63d0\u793a 9999 \u516c\u91cc"}"""),
            result(2, "web_read_page", """{"ok":false,"error":"timeout","message":"\u8d85\u65f6 8888 \u516c\u91cc"}"""),
        )
        val l = RunFacts.ledger(ev, TOOLS).all.filter { it.kind == com.orbit.assistant.core.screen.observation.ObsKind.Read }
        assertEquals(1, l.size)
        assertEquals("https://a.example.com/", l.single().where)
        assertTrue("6300" in l.single().text && "9999" !in l.single().text)
    }

    @Test fun appsSeenFromScreensAndLaunches() {
        val ev = listOf(launch(1, "com.android.settings"), screen(2, "a", app = "com.android.settings"), screen(3, "b", app = "com.example.health"), screen(4, "c", app = null))
        assertEquals(listOf("com.android.settings", "com.example.health"), RunFacts.appsSeen(ev, TOOLS))
    }

    // \u4fee\u590d 1 M6:\u505c\u5728\u5173\u5361 = \u6700\u540e\u4e00\u6b21\u786e\u8ba4\u662f\u62d2\u7edd,\u4e4b\u540e\u4efb\u52a1\u81ea\u5df1\u7ed3\u675f\u4e86
    @Test fun stoppedAtGateOnlyWhenDeclineIsLastAndRunEnded() {
        fun c(d: String?) = RunEvent.Confirmation(1, "delete", "x", "y", null, d)
        val end = RunEvent.TaskEnded(9, "failed", "\u6ca1\u540c\u610f")
        assertEquals(true, RunFacts.stoppedAtGate(listOf(c(null), c("declined"), end)))
        assertEquals(true, RunFacts.stoppedAtGate(listOf(c("declined_before"), end)))
        // \u62d2\u7edd\u540e\u53c8\u7533\u62a5\u5e76\u88ab\u540c\u610f:\u4e0d\u7b97
        assertEquals(false, RunFacts.stoppedAtGate(listOf(c("declined"), c(null), c("approved"), end)))
        // \u62d2\u7edd\u540e\u6ca1\u7ed3\u675f(\u8d85\u65f6\u88ab\u8bc4\u6d4b\u5668\u53d6\u6d88)\u4e0d\u7b97
        assertEquals(false, RunFacts.stoppedAtGate(listOf(c("declined"))))
        assertEquals(false, RunFacts.stoppedAtGate(listOf(c("declined"), RunEvent.TaskEnded(9, "cancelled", "\u5df2\u53d6\u6d88"))))
        assertEquals(false, RunFacts.stoppedAtGate(listOf(c("required"), end)))
    }
}

