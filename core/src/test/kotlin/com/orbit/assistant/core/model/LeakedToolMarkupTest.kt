package com.orbit.assistant.core.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * \u6a21\u578b\u628a\u5de5\u5177\u8c03\u7528\u6807\u8bb0\u5410\u8fdb\u6b63\u6587\u65f6\u7684\u6e05\u6d17\u4e0e\u8fd8\u539f\u3002
 * \u6837\u672c\u6309\u5b9e\u9645\u89c1\u8fc7\u7684\u6cc4\u6f0f\u8f93\u51fa(\u53cc\u7ad6\u7ebf DSML\u3001\u8c03\u7528\u540d memory_write,\u4e00\u4e2a\u4e0d\u5b58\u5728\u7684\u5de5\u5177)\u3002
 */
class LeakedToolMarkupTest {
    private val bars = "\uff5c\uff5c"
    private val dsml = "<${bars}DSML${bars} calls>" +
        "<${bars}DSML${bars} invoke name=\"memory_write\">" +
        "<${bars}DSML${bars} parameter name=\"content\" string=\"true\">\u5230\u624b\u4ef7=\u97e9\u5143×0.9160125-2681.25</${bars}DSML${bars} parameter>" +
        "<${bars}DSML${bars} parameter name=\"reason\" string=\"true\">\u7528\u6237\u8981\u6c42\u628a\u516c\u5f0f\u5199\u8fdb\u8bb0\u5fc6</${bars}DSML${bars} parameter>" +
        "</${bars}DSML${bars} invoke></${bars}DSML${bars} calls>"

    @Test fun recoversDoubledPipeDsmCalls() {
        val scan = LeakedToolMarkup.scan(dsml)
        assertEquals(1, scan.calls.size)
        assertEquals("memory_write", scan.calls[0].name)
        assertEquals("", scan.text)
        val args = Json.parseToJsonElement(scan.calls[0].argsJson).jsonObject
        assertEquals("\u5230\u624b\u4ef7=\u97e9\u5143×0.9160125-2681.25", args["content"]!!.jsonPrimitive.content)
        assertEquals("\u7528\u6237\u8981\u6c42\u628a\u516c\u5f0f\u5199\u8fdb\u8bb0\u5fc6", args["reason"]!!.jsonPrimitive.content)
    }

    @Test fun recoversCanonicalSinglePipeAndJsonParameter() {
        val text = "<\uff5cDSML\uff5cinvoke name=\"phone_tap\">" +
            "<\uff5cDSML\uff5cparameter name=\"ref\" string=\"true\">a1</\uff5cDSML\uff5cparameter>" +
            "<\uff5cDSML\uff5cparameter name=\"count\" string=\"false\">3</\uff5cDSML\uff5cparameter>" +
            "</\uff5cDSML\uff5cinvoke>"
        val scan = LeakedToolMarkup.scan(text)
        assertEquals("phone_tap", scan.calls.single().name)
        val args = Json.parseToJsonElement(scan.calls.single().argsJson).jsonObject
        assertEquals("a1", args["ref"]!!.jsonPrimitive.content)
        assertEquals("3", args["count"]!!.jsonPrimitive.content)
    }

    @Test fun stripsWrapperOnlyMarkup() {
        val scan = LeakedToolMarkup.scan("<${bars}DSML${bars} calls>\n<${bars}DSML${bars} function_calls>\n\u4eca\u5929\u7684\u5929\u6c14\u4e0d\u9519")
        assertTrue(scan.calls.isEmpty())
        assertEquals("\u4eca\u5929\u7684\u5929\u6c14\u4e0d\u9519", scan.text)
    }

    @Test fun keepsTextAroundTheMarkup() {
        val text = "\u5148\u8bf4\u4e00\u53e5\n$dsml\n\u540e\u9762\u8fd8\u6709\u4e00\u53e5"
        val scan = LeakedToolMarkup.scan(text)
        assertEquals(1, scan.calls.size)
        assertTrue(scan.text.contains("\u5148\u8bf4\u4e00\u53e5"))
        assertTrue(scan.text.contains("\u540e\u9762\u8fd8\u6709\u4e00\u53e5"))
        assertFalse(scan.text.contains("DSML"))
    }

    @Test fun recoversJsonToolCallBlock() {
        val text = "<tool_call>\n{\"name\":\"phone_tap\",\"arguments\":{\"ref\":\"a1\"}}\n</tool_call>"
        val scan = LeakedToolMarkup.scan(text)
        assertEquals("phone_tap", scan.calls.single().name)
        assertEquals("{\"ref\":\"a1\"}", scan.calls.single().argsJson)
        assertEquals("", scan.text)
    }

    @Test fun plainTextIsUntouched() {
        val text = "2 < 3\uff0c\u4eca\u5929\u5929\u6c14\u4e0d\u9519\uff0c\u7528 <b> \u6807\u7b7e\u4e5f\u884c"
        val scan = LeakedToolMarkup.scan(text)
        assertEquals(text, scan.text)
        assertTrue(scan.calls.isEmpty())
        assertEquals(text, LeakedToolMarkup.stripMarkup(text))
    }

    /** \u6b63\u6587\u91cc\u6709 `<` \u53c8\u63d0\u5230 DSML \u8fd9\u4e2a\u8bcd,\u4f46\u4e0d\u662f\u6807\u8bb0:\u4e00\u4e2a\u5b57\u4e5f\u4e0d\u5265\u3002 */
    @Test fun textMentioningDsmlAfterALessThanIsUntouched() {
        val text = "\u6bd4\u8f83 a<b \u65f6,\u987a\u4fbf\u8bf4\u8bf4 DSML \u8fd9\u79cd\u5199\u6cd5"
        assertEquals(text, LeakedToolMarkup.stripMarkup(text))
        assertEquals(text, LeakedToolMarkup.scan(text).text)
    }

    /** \u6536\u4e0d\u5168\u7684\u534a\u4e2a\u7ed3\u675f\u6807\u8bb0\u4e5f\u4e0d\u663e\u793a\u3002 */
    @Test fun partialClosingTagIsHiddenInPreview() {
        assertEquals("\u6211\u67e5\u4e00\u4e0b", LeakedToolMarkup.stripMarkup("\u6211\u67e5\u4e00\u4e0b</${bars}DSM"))
    }

    /** `<tool_call>` \u91cc\u4e0d\u662f\u5408\u6cd5 JSON(\u4f8b\u5982 XML \u5199\u6cd5):\u539f\u6837\u7559\u7740,\u4ea4\u7ed9 AgentLoop \u7684\u6f0f\u8c03\u7528\u68c0\u67e5,\u4e0d\u5265\u6210\u53ea\u5269\u524d\u9762\u4e00\u53e5\u3002 */
    @Test fun unparsableToolCallBlockIsKept() {
        val text = "\u6211\u67e5\u4e00\u4e0b\n<tool_call>\n<function=phone_observe>\n</function>\n</tool_call>"
        val reply = ModelReply(listOf(Part.Text(text)), StopReason.EndTurn, null)
        assertEquals(reply, LeakedToolMarkup.repair(reply))
    }

    @Test fun repairTurnsLeakedMarkupIntoToolUse() {
        val reply = ModelReply(listOf(Part.Text(dsml)), StopReason.EndTurn, null)
        val fixed = LeakedToolMarkup.repair(reply)
        assertEquals(StopReason.ToolUse, fixed.stopReason)
        assertTrue(fixed.parts.none { it is Part.Text })
        val call = fixed.parts.filterIsInstance<Part.ToolCall>().single()
        assertEquals("memory_write", call.name)
        assertTrue(call.id.isNotEmpty())
    }

    @Test fun repairLeavesNormalReplyAlone() {
        val reply = ModelReply(listOf(Part.Text("\u597d\u7684\uff0c\u5df2\u7ecf\u67e5\u5230\u4e86")), StopReason.EndTurn, null)
        assertEquals(reply, LeakedToolMarkup.repair(reply))
    }

    @Test fun repairKeepsThinkingAndTextAlongsideRecoveredCall() {
        val reply = ModelReply(
            listOf(Part.Thinking("\u60f3\u4e00\u60f3"), Part.Text("\u6211\u67e5\u4e00\u4e0b\n$dsml"), Part.Text("\u7b49\u4e00\u4e0b")),
            StopReason.EndTurn, null,
        )
        val fixed = LeakedToolMarkup.repair(reply)
        assertEquals(StopReason.ToolUse, fixed.stopReason)
        assertTrue(fixed.parts.contains(Part.Thinking("\u60f3\u4e00\u60f3")))
        val text = fixed.parts.filterIsInstance<Part.Text>().joinToString("") { it.text }
        assertTrue(text.contains("\u6211\u67e5\u4e00\u4e0b"))
        assertTrue(text.contains("\u7b49\u4e00\u4e0b"))
        assertFalse(text.contains("DSML"))
        assertEquals(1, fixed.parts.filterIsInstance<Part.ToolCall>().size)
    }

    @Test fun streamingPreviewNeverShowsMarkup() {
        // \u6d41\u5f0f\u9884\u89c8\u6309\u7d2f\u8ba1\u6587\u5b57\u9010\u5e27\u6e05\u6d17,\u6807\u8bb0\u843d\u5730\u524d\u7684\u90a3\u4e00\u5e27\u4e5f\u4e0d\u80fd\u5e26\u51fa\u4e71\u7801
        val frames = listOf(
            "\u6211\u67e5\u4e00\u4e0b\n<${bars}DSML",
            "\u6211\u67e5\u4e00\u4e0b\n$dsml",
        )
        for (f in frames) assertFalse(LeakedToolMarkup.stripMarkup(f).contains("DSML"))
    }
}
