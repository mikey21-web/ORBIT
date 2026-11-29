package com.orbit.assistant.core.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LeakedToolCallTest {
    // \u548c\u771f\u5b9e\u5de5\u5177\u5217\u8868\u4e00\u6837,\u628a wait\u3001find \u8fd9\u79cd\u4e5f\u662f\u5e38\u7528\u8bcd\u7684\u5de5\u5177\u540d\u6392\u5728\u524d\u9762
    private val tools = listOf("wait", "find", "ask_user", "web_read_page", "phone_observe")

    /** XML \u5199\u6cd5\u7684\u8c03\u7528,\u670d\u52a1\u7aef\u6ca1\u89e3\u6790,\u539f\u6837\u6210\u4e86\u6b63\u6587\u3002 */
    @Test fun xmlStyleCallIsFound() {
        val text = "<tool_call>\n<function=ask_user>\n<parameter=question>\n\u60f3\u5148\u786e\u8ba4\u4e00\u4e0b:\u662f\u8981\u5f00\u6237,\u8fd8\u662f\u4e86\u89e3\u96c6\u5408\u7ade\u4ef7?\n</parameter>\n</function>\n</tool_call>"
        assertEquals("ask_user", LeakedToolCall.find(text, tools))
    }

    @Test fun jsonStyleCallIsFound() {
        val text = "<tool_call>\n{\"name\": \"web_read_page\", \"arguments\": {}}\n</tool_call>"
        assertEquals("web_read_page", LeakedToolCall.find(text, tools))
    }

    @Test fun otherMarkersAreFound() {
        assertEquals("phone_observe", LeakedToolCall.find("[TOOL_CALLS][{\"name\": \"phone_observe\", \"arguments\": {}}]", tools))
        assertEquals("phone_observe", LeakedToolCall.find("<\uff5ctool▁calls▁begin\uff5c><\uff5ctool▁call▁begin\uff5c>function<\uff5ctool▁sep\uff5c>phone_observe", tools))
    }

    /** \u7528\u6237\u95ee\u7684\u5c31\u662f\u8fd9\u4e9b\u683c\u5f0f:\u56de\u7b54\u91cc\u63d0\u5230\u6807\u8bb0,\u4f46\u6ca1\u63d0\u5230\u8fd9\u6b21\u7684\u4efb\u4f55\u5de5\u5177,\u662f\u6b63\u5e38\u56de\u7b54\u3002 */
    @Test fun markupWithoutAKnownToolIsNotALeak() {
        assertNull(LeakedToolCall.find("\u6709\u7684\u6a21\u578b\u5199\u5de5\u5177\u8c03\u7528\u65f6\u7528 `<tool_call>` \u5305\u8d77\u6765,\u91cc\u9762\u662f `<function=\u540d\u5b57>`\u3002", tools))
    }

    /** \u56de\u7b54\u91cc\u63d0\u5230\u5de5\u5177\u540d(\u4f8b\u5982\u8bf4\u660e\u505a\u8fc7\u4ec0\u4e48),\u6ca1\u6709\u8c03\u7528\u6807\u8bb0,\u4e5f\u4e0d\u7b97\u3002 */
    @Test fun toolNameWithoutMarkupIsNotALeak() {
        assertNull(LeakedToolCall.find("\u6211\u7528 phone_observe \u770b\u8fc7\u5c4f\u5e55,\u5b89\u5353\u7248\u672c\u662f 14\u3002", tools))
    }

    /** \u6807\u8bb0\u524d\u9762\u7684\u8bdd\u91cc\u51fa\u73b0\u548c\u5de5\u5177\u540c\u540d\u7684\u5e38\u7528\u8bcd(wait\u3001find)\u4e0d\u7b97:\u62a5\u7684\u662f\u6807\u8bb0\u540e\u9762\u771f\u6b63\u88ab\u8c03\u7528\u7684\u90a3\u4e2a\u5de5\u5177\u3002 */
    @Test fun toolNameIsTakenAfterTheMarker() {
        val text = "Wait, let me find the page first.\n<tool_call>\n<function=web_read_page>\n</function>\n</tool_call>"
        assertEquals("web_read_page", LeakedToolCall.find(text, tools))
    }

    /** \u5de5\u5177\u540d\u53ea\u662f\u522b\u7684\u8bcd\u7684\u4e00\u90e8\u5206\u65f6\u4e0d\u7b97\u63d0\u5230\u4e86\u8fd9\u4e2a\u5de5\u5177\u3002 */
    @Test fun toolNameMustBeAWholeWord() {
        assertNull(LeakedToolCall.find("<tool_call>{\"name\": \"ask_user_later\"}</tool_call>", tools))
        assertNull(LeakedToolCall.find("<tool_call>{\"name\": \"my_ask_user\"}</tool_call>", tools))
    }
}
