package com.orbit.assistant.core.agent

import com.orbit.assistant.core.model.Author
import com.orbit.assistant.core.model.Message
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.Role
import com.orbit.assistant.core.testing.TOOLS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContextRecoveryTest {
    private val task = Message(Role.User, listOf(Part.Text("\u628a\u6bcf\u4e00\u5c4f\u90fd\u770b\u4e00\u904d")), Author.User)
    private val state = ContextBuilder.envelope(ContextKind.RuntimeState, "\u8fd0\u884c\u65f6", "\u5f53\u524d\u754c\u9762:App com.x\n\u6b65\u6570:\u7b2c 3 \u6b65")

    private fun round(n: Int) = listOf(
        Message(Role.Assistant, listOf(Part.ToolCall("c$n", "phone_tap", """{"target":"\u6309\u94ae$n"}""")), Author.Orbit),
        Message(Role.Tool, listOf(Part.ToolResult("c$n", """{"ok":true,"pad":"${"x".repeat(400)}"}""", false)), Author.Orbit),
    )

    @Test fun restoresDuplicateUserLinesAndPinnedRule() {
        val user = Message(Role.User, listOf(Part.Text("\u518d\u770b\u4e00\u6b21")), Author.User)
        val rule = Message(Role.User, listOf(Part.Text(ContextBuilder.envelope(ContextKind.Memory, "\u7528\u6237", "\u53ea\u8bfb"))), Author.Orbit)
        assertEquals(listOf(user, user, rule), ContextRecovery.ensure(listOf(user, user, rule), listOf(user)))
    }

    // \u8fd0\u884c\u65f6\u72b6\u6001\u63a5\u5728\u63d2\u8bdd\u672b\u5c3e;\u6298\u53e0\u628a\u5b83\u53bb\u6389\u540e\u63d2\u8bdd\u4ecd\u7b97\u5728,\u4e0d\u518d\u88ab\u63a5\u5230\u6700\u65b0\u7684\u6d88\u606f\u540e\u9762
    @Test fun steerWithRuntimeStateStaysInPlaceAfterCompaction() {
        val steer = Message(Role.User, listOf(Part.Text("<user_interjection>\n\u987a\u4fbf\u770b\u4e0b\u8bbe\u7f6e"), Part.Text(state)), Author.User)
        val full = listOf(task) + (1..3).flatMap(::round) + steer + (4..20).flatMap(::round)
        for (structured in listOf(false, true)) {
            val compressed = ContextCompressor(TOOLS, structured = structured).compress(full, contextTokens = 1000).messages
            assertTrue(compressed.any { ContextCompressor.HEADER in it.toString() })
            val sent = ContextRecovery.ensure(full, compressed)
            assertEquals(compressed, sent)
            val at = sent.indexOfFirst { m -> m.author == Author.User && "\u987a\u4fbf\u770b\u4e0b\u8bbe\u7f6e" in m.toString() }
            assertEquals(1, sent.count { m -> m.author == Author.User && "\u987a\u4fbf\u770b\u4e0b\u8bbe\u7f6e" in m.toString() })
            // \u5728\u4fdd\u7559\u4e0b\u6765\u7684\u6700\u8fd1\u51e0\u6b65\u4e4b\u524d,\u6700\u540e\u4e00\u6761\u4ecd\u662f\u6700\u65b0\u7684\u5de5\u5177\u7ed3\u679c
            assertTrue(at < sent.indexOfFirst { it.role == Role.Assistant })
            assertEquals(full.last(), sent.last())
        }
    }

    @Test fun genuinelyMissingMessageGoesBackToItsPosition() {
        val steer = Message(Role.User, listOf(Part.Text("<user_interjection>\n\u6362\u4e2a\u57ce\u5e02"), Part.Text(state)), Author.User)
        val summary = Message(Role.User, listOf(Part.Text(ContextBuilder.envelope(ContextKind.Notice, "\u4e4b\u524d\u7684\u6b65\u9aa4", ContextCompressor.HEADER))), Author.Orbit)
        val full = listOf(task) + round(1) + steer + round(2) + round(3)
        val compressed = listOf(task, summary) + round(2) + round(3)
        val sent = ContextRecovery.ensure(full, compressed)
        assertEquals(listOf(task, summary, ContextBuilder.withoutRuntimeState(steer)) + round(2) + round(3), sent)
    }

    @Test fun neverInsertsBetweenACallAndItsResult() {
        val steer = Message(Role.User, listOf(Part.Text("<user_interjection>\n\u505c\u4e00\u4e0b")), Author.User)
        val r2 = round(2)
        // \u5b8c\u6574\u5386\u53f2\u91cc\u63d2\u8bdd\u5939\u5728\u8c03\u7528\u4e0e\u7ed3\u679c\u4e4b\u95f4(\u5e76\u884c\u5199\u5165\u65f6\u53ef\u80fd\u8fd9\u6837\u8bb0)
        val full = listOf(task) + r2[0] + steer + r2[1] + round(3)
        val sent = ContextRecovery.ensure(full, listOf(task) + r2 + round(3))
        assertEquals(listOf(task) + r2 + steer + round(3), sent)
    }
}
