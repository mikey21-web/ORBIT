package com.orbit.assistant.core.proactive

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplyJsonTest {
    private fun value(text: String) = (ReplyJson.ending(text) as ReplyJson.Ending.Value).element

    @Test fun normaliseStripsOneFenceAtEachEnd() {
        assertEquals("[1]", ReplyJson.normalise("  ```json\n[1]\n```  "))
        assertEquals("[1]", ReplyJson.normalise("```JSON\n[1]\n```"))
        assertEquals("[1]", ReplyJson.normalise("```\n[1]\n```"))
        // \u5148\u60f3\u4e00\u6bb5\u518d\u7ed9\u4ee3\u7801\u5757:\u5f00\u5934\u4e0d\u662f\u6807\u8bb0,\u53ea\u53bb\u6389\u7ed3\u5c3e\u7684
        assertEquals("thinking\n```json\n[1]", ReplyJson.normalise("thinking\n```json\n[1]\n```"))
        // \u5f00\u5934\u4e00\u884c\u4e0d\u662f\u4ee3\u7801\u5757\u6807\u8bb0(\u5e26\u4e86\u522b\u7684\u5b57)\u7684\u4e0d\u52a8
        assertEquals("```python\nx", ReplyJson.normalise("```python\nx"))
        assertEquals("{\"a\":1}", ReplyJson.normalise("\n{\"a\":1}\n"))
    }

    @Test fun theValueThatEndsTheReply() {
        assertEquals(Json.parseToJsonElement("""{"items":[]}"""), value("""{"a":1} then {"items":[]}"""))
        assertEquals(Json.parseToJsonElement("""[{"id":"n1"}]"""), value("""Look at [n1] first. [{"id":"n1"}]"""))
        // \u6700\u5916\u5c42\u7684\u90a3\u4e2a,\u4e0d\u662f\u91cc\u9762\u6700\u540e\u4e00\u4e2a
        assertEquals(Json.parseToJsonElement("""{"a":{"b":1}}"""), value("""{"a":{"b":1}}"""))
        assertTrue(value("""thinking {about it}... {"items":[{"id":"n1"}]}""") is JsonObject)
        assertTrue(value("""[{"id":"n1"},{"id":"n2"}]""") is JsonArray)
        // \u5b57\u7b26\u4e32\u91cc\u7684\u62ec\u53f7\u4e0d\u7b97
        assertEquals(Json.parseToJsonElement("""{"r":"a } b {"}"""), value("""x { y {"r":"a } b {"}"""))
    }

    @Test fun replyNotEndingInJson() {
        assertEquals(ReplyJson.Ending.None, ReplyJson.ending("""{"items":[]} Hope this helps."""))
        assertEquals(ReplyJson.Ending.None, ReplyJson.ending(""))
        assertEquals(ReplyJson.Ending.None, ReplyJson.ending("no json :}"))
        // \u6807\u51c6 JSON,\u4e0d\u5bbd\u677e:\u6ca1\u52a0\u5f15\u53f7\u7684\u4e0d\u7b97\u6570\u7ec4
        assertEquals(ReplyJson.Ending.None, ReplyJson.ending("These are fine: [n1, n2]"))
    }

    // \u590d\u8ff0\u7684\u901a\u77e5\u91cc\u7559\u4e86\u4e00\u4e2a\u6ca1\u5408\u4e0a\u7684\u5bf9\u8c61,\u540e\u9762\u63a5\u7740\u771f\u7684\u7b54\u6848:\u62fc\u4e0d\u6210\u4e00\u4e2a\u503c,\u8ba4\u7684\u662f\u771f\u7684\u7b54\u6848
    @Test fun anEchoedOpenObjectCannotSwallowTheAnswer() {
        val raw = """The text says {"items":[{"id":"n1","decision":"surface","reason":"x"}],"x":" and then
            |{"items":[{"id":"n1","decision":"ignore","reason":"promo"}]}""".trimMargin()
        assertEquals(Json.parseToJsonElement("""{"items":[{"id":"n1","decision":"ignore","reason":"promo"}]}"""), value(raw))
    }

    @Test fun tooManyStartsGivesUp() {
        val raw = "{x ".repeat(ReplyJson.MAX_STARTS) + """{"items":[]}"""
        assertEquals(ReplyJson.Ending.GaveUp, ReplyJson.ending(raw))
        val fits = "{x ".repeat(ReplyJson.MAX_STARTS - 1) + """{"items":[]}"""
        assertTrue(ReplyJson.ending(fits) is ReplyJson.Ending.Value)
    }
}
