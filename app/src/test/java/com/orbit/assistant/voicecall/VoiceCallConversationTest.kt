package com.orbit.assistant.voicecall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceCallConversationTest {
    private val parents = mapOf("task-1" to "main")

    @Test fun `\u804a\u5929\u9875\u5f00\u7740\u4e00\u6761\u666e\u901a\u4f1a\u8bdd,\u901a\u8bdd\u63a5\u7740\u5b83`() {
        assertEquals("main", VoiceCallConversation.pick("main", parents::get) { error("\u4e0d\u8be5\u65b0\u5f00") })
    }

    @Test fun `\u804a\u5929\u9875\u505c\u5728\u524d\u53f0\u6d3e\u51fa\u7684\u4efb\u52a1\u4f1a\u8bdd\u91cc,\u901a\u8bdd\u63a5\u56de\u5b83\u7684\u524d\u53f0\u4f1a\u8bdd,\u4e4b\u524d\u7684\u901a\u8bdd\u8fd8\u5728`() {
        assertEquals("main", VoiceCallConversation.pick("task-1", parents::get) { error("\u4e0d\u8be5\u65b0\u5f00") })
    }

    @Test fun `\u804a\u5929\u9875\u662f\u7a7a\u767d\u65b0\u5bf9\u8bdd,\u5360\u4e0b\u4e00\u6761,\u804a\u5929\u9875\u4e5f\u505c\u5230\u8fd9\u6761\u4e0a,\u4e0b\u6b21\u6253\u5f00\u8fd8\u662f\u5b83`() {
        var showing: String? = null
        val claim = { "fresh".also { showing = it } }
        val first = VoiceCallConversation.pick(showing, parents::get, claim)
        assertEquals("fresh", first)
        assertTrue(showing == "fresh")
        assertEquals(first, VoiceCallConversation.pick(showing, parents::get) { error("\u7b2c\u4e8c\u6b21\u4e0d\u8be5\u518d\u65b0\u5f00") })
    }
}
