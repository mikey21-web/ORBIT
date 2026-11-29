package com.orbit.assistant.voicecall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceCallConversationTest {
    private val parents = mapOf("task-1" to "main")

    @Test fun `chatOpenOnPlainConversationCallContinuesIt`() {
        assertEquals("main", VoiceCallConversation.pick("main", parents::get) { error("\u4e0d\u8be5\u65b0\u5f00") })
    }

    @Test fun `chatOnForegroundTaskConversationCallResumesItAndKeepsEarlierCalls`() {
        assertEquals("main", VoiceCallConversation.pick("task-1", parents::get) { error("\u4e0d\u8be5\u65b0\u5f00") })
    }

    @Test fun `blankNewChatTakesNextCallAndReopensIt`() {
        var showing: String? = null
        val claim = { "fresh".also { showing = it } }
        val first = VoiceCallConversation.pick(showing, parents::get, claim)
        assertEquals("fresh", first)
        assertTrue(showing == "fresh")
        assertEquals(first, VoiceCallConversation.pick(showing, parents::get) { error("\u7b2c\u4e8c\u6b21\u4e0d\u8be5\u518d\u65b0\u5f00") })
    }
}
