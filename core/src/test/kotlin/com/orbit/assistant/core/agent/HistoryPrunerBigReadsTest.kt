package com.orbit.assistant.core.agent

import com.orbit.assistant.core.model.Author
import com.orbit.assistant.core.model.Message
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.Role
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import com.orbit.assistant.core.testing.TOOLS

/** \u8bfb\u5c4f\u4ee5\u5916\u7684\u5927\u7ed3\u679c(\u8bfb\u7f51\u9875\u3001\u547d\u4ee4\u8f93\u51fa\u3001\u8bfb\u6587\u4ef6……)\u6309\u540c\u4e00\u6761\u88c1\u526a\u7ebf\u88c1:\u7ebf\u524d\u7684\u53ea\u5269\u77ed\u5b57\u6bb5\u3002 */
class HistoryPrunerBigReadsTest {
    private fun round(id: String, tool: String, content: String) = listOf(
        Message(Role.Assistant, listOf(Part.ToolCall(id, tool, "{}")), Author.Orbit),
        Message(Role.Tool, listOf(Part.ToolResult(id, content, false)), Author.Orbit),
    )

    private fun page(i: Int, chars: Int, filler: String) = buildJsonObject {
        put("ok", true); put("url", "https://example.com/$i"); put("text", filler.repeat(chars / filler.length)); put("nextOffset", chars)
    }.toString()

    private fun results(ms: List<Message>) = ms.flatMap { it.parts }.filterIsInstance<Part.ToolResult>()

    @Test fun fivePageReadsOf30kFitA64kBudget() {
        val history = listOf(Message(Role.User, listOf(Part.Text("task")), Author.Orbit)) +
            (1..5).flatMap { round("c$it", "web_read_page", page(it, 30_000, "\u7f51\u9875\u6b63\u6587\u5185\u5bb9")) }
        assertTrue(TokenEstimate.of(history) > 64_000)
        val out = ContextCompressor(TOOLS).compress(history, contextTokens = 64_000).messages
        assertTrue("estimate ${TokenEstimate.of(out)}", TokenEstimate.of(out) < 64_000)
        val rs = results(out)
        // \u53ea\u7f29\u77ed\u65e7\u7ed3\u679c\u8fd8\u8d85:\u65e7\u7684\u8bfb\u53d6\u53ea\u5269\u77ed\u5b57\u6bb5(\u80fd\u6309 url/nextOffset \u518d\u8bfb)\u6216\u6298\u8fdb\u6458\u8981;\u6700\u8fd1\u4e00\u6b21\u539f\u6837
        for (r in rs.dropLast(1)) {
            val o = Json.parseToJsonElement(r.content) as JsonObject
            assertEquals(HistoryPruner.OMITTED_READ, o["text"]!!.jsonPrimitive.content)
            assertEquals(30_000, o["nextOffset"]!!.jsonPrimitive.content.toInt())
            assertTrue(o["url"]!!.jsonPrimitive.content.startsWith("https://"))
        }
        assertEquals(results(history).last().content, rs.last().content)
    }

    @Test fun sameRuleForEveryReadingToolAndReferenceIsKept() {
        val big = "x".repeat(10_000)
        val history = listOf(Message(Role.User, listOf(Part.Text("task")), Author.Orbit)) +
            round("a", "knowledge_read", buildJsonObject { put("content", big) }.toString()) +
            round("b", "run_command", buildJsonObject { put("output", big); put("exitCode", 0) }.toString()) +
            round("c", "read_file", buildJsonObject { put("content", big); put("path", "/workspace/a.txt"); put("nextOffset", 10) }.toString()) +
            round("d", "web_evaluate_js", buildJsonObject { put("result", JsonObject(mapOf("rows" to JsonPrimitive(big)))) }.toString()) +
            round("e", "run_bundled_script", "plain text output " + big) +
            round("f", "search_files", buildJsonObject { put("matches", big) }.toString()) +
            round("g", "phone_tap", "{\"ok\":true}")
        val rs = results(HistoryPruner.prune(history, TOOLS, HistoryPruner.Cut(2))).associateBy { it.callId }
        assertEquals(big, (Json.parseToJsonElement(rs["a"]!!.content) as JsonObject)["content"]!!.jsonPrimitive.content)
        assertTrue(HistoryPruner.OMITTED_READ in rs["b"]!!.content && "\"exitCode\":0" in rs["b"]!!.content)
        assertTrue(HistoryPruner.OMITTED_READ in rs["c"]!!.content && "/workspace/a.txt" in rs["c"]!!.content)
        // 7 \u6b21\u5f80\u8fd4:\u88c1\u526a\u7ebf\u5728\u7b2c 5 \u6b21\u4e4b\u540e,\u7ebf\u524d\u7684 b–e \u90fd\u88c1(\u53c2\u8003\u8d44\u6599 a \u9664\u5916),\u7ebf\u540e\u7684 f \u539f\u6837
        assertTrue(HistoryPruner.OMITTED_READ in rs["d"]!!.content)
        assertEquals(HistoryPruner.OMITTED_READ, rs["e"]!!.content)
        assertEquals(results(history).first { it.callId == "f" }.content, rs["f"]!!.content)
        // \u5c0f\u7ed3\u679c\u4e0d\u52a8
        val small = listOf(Message(Role.User, listOf(Part.Text("t")), Author.Orbit)) + (1..9).flatMap { round("s$it", "run_command", "{\"output\":\"ok\"}") }
        assertEquals(small, HistoryPruner.prune(small, TOOLS, HistoryPruner.Cut(2)))
    }
}
