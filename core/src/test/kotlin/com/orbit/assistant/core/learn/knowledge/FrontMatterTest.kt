package com.orbit.assistant.core.learn.knowledge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FrontMatterTest {
    @Test fun parsesListsAndQuotes() {
        val (m, body) = FrontMatter.parse("---\nname: wechat\nupdated: \"2026-10-08\"\naliases: [WeChat, 'we, chat', \"x\"]\n---\n\u6b63\u6587\n\u7b2c\u4e8c\u884c\n")
        assertEquals("wechat", m["name"])
        assertEquals("2026-10-08", m["updated"])
        assertEquals(listOf("WeChat", "we, chat", "x"), m["aliases"])
        assertEquals("\u6b63\u6587\n\u7b2c\u4e8c\u884c", body)
    }

    @Test fun noFrontMatterIsAllBody() {
        val (m, body) = FrontMatter.parse("\u53ea\u6709\u6b63\u6587")
        assertEquals(emptyMap<String, Any>(), m); assertEquals("\u53ea\u6709\u6b63\u6587", body)
    }

    @Test fun handlesBomCrLfCommentsAndQuotedCommas() {
        val (m, body) = FrontMatter.parse("\ufeff---\r\nname: demo\r\n# \u6ce8\u91ca: \u4e0d\u8fdb\u5934\u90e8\r\naliases: [\"a, b\", 'c']\r\n---\r\n\u6b63\u6587\r\n")
        assertEquals("demo", m["name"])
        assertEquals(listOf("a, b", "c"), m["aliases"])
        assertEquals("\u6b63\u6587", body)
    }

    @Test fun quotesAreOnlyStrippedWhenTheyWrapTheWholeValue() {
        val (m, _) = FrontMatter.parse("---\nname: 'demo'\nnote: \u524d\"\u5f15\u53f7\"\u540e\n---\n\u6b63\u6587")
        assertEquals("demo", m["name"])
        assertEquals("\u524d\"\u5f15\u53f7\"\u540e", m["note"])
    }

    @Test fun unterminatedHeaderIsAllBodyAndBlankKeysAreSkipped() {
        val (m, body) = FrontMatter.parse("---\nname: demo\n\u6b63\u6587\u6ca1\u6709\u7ed3\u675f\u6807\u8bb0")
        assertEquals(emptyMap<String, Any>(), m)
        assertTrue(body.startsWith("---"))
        val (m2, _) = FrontMatter.parse("---\n: \u7a7a\u952e\nname: demo\n---\n\u6b63\u6587")
        assertEquals("demo", m2["name"])
        assertEquals(1, m2.size)
    }
}
