package com.orbit.assistant.core.frontdesk

import com.orbit.assistant.core.agent.Conversation
import com.orbit.assistant.core.agent.DeskTurn
import com.orbit.assistant.core.agent.Turn
import com.orbit.assistant.core.model.Part
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * \u7528\u6237\u773c\u91cc\u53ea\u6709 Orbit:\u6a21\u578b\u8bfb\u5f97\u5230\u7684\u5b57(\u56de\u8bdd\u3001\u901a\u8bdd\u3001\u7535\u8bdd\u7684\u63d0\u793a\u8bcd,\u6bcf\u8f6e\u7684\u80cc\u666f\u6807\u8bb0,\u5de5\u5177\u8bf4\u660e,\u7ed9\u4efb\u52a1\u7684\u4e4b\u524d\u51e0\u8f6e)
 * \u4e0d\u80fd\u5e26\u5185\u90e8\u5206\u5c42\u7684\u8bf4\u6cd5,\u5426\u5219\u6a21\u578b\u4f1a\u7167\u7740\u8bf4\u51fa\u300c\u4ea4\u7ed9\u540e\u53f0\u4e86\u300d\u3002\u552f\u4e00\u7684\u4f8b\u5916\u662f\u63d0\u793a\u8bcd\u91cc\u660e\u8bf4\u300c\u522b\u8fd9\u4e48\u8bf4\u300d\u7684\u90a3\u4e00\u6761\u3002
 */
class OneOrbitWordingTest {
    private val inside = listOf("front desk", "frontdesk", "backend", "back end", "background task", "\u524d\u53f0", "\u540e\u53f0")

    private fun assertNoInsideWords(where: String, text: String) {
        val lower = text.lowercase()
        for (word in inside) assertFalse("$where \u91cc\u51fa\u73b0\u4e86\u300c$word\u300d", word in lower)
    }

    /** \u53bb\u6389\u300c\u522b\u63d0\u5185\u90e8\u600e\u4e48\u505a\u300d\u90a3\u4e00\u6761(\u5b83\u5f97\u70b9\u540d\u8fd9\u4e9b\u8bcd),\u5176\u4f59\u90e8\u5206\u7167\u67e5\u3002 */
    private fun withoutTheDontSayRule(prompt: String): String {
        val start = prompt.indexOf("- Never mention how it works inside")
        assertTrue("\u63d0\u793a\u8bcd\u91cc\u7f3a\u300c\u522b\u63d0\u5185\u90e8\u600e\u4e48\u505a\u300d\u90a3\u4e00\u6761", start >= 0)
        val end = prompt.indexOf("\n- ", start + 1).takeIf { it > 0 } ?: prompt.length
        return prompt.removeRange(start, end)
    }

    @Test fun replyPromptsSpeakAsOneOrbit() {
        for (spoken in listOf(false, true)) {
            val prompt = DeskPrompt.user(spoken)
            assertTrue(prompt.startsWith(if (spoken) LlmBrain.SPOKEN_STYLE else "You are Orbit"))
            assertNoInsideWords("\u56de\u8bdd\u63d0\u793a\u8bcd(spoken=$spoken)", withoutTheDontSayRule(prompt))
        }
    }

    @Test fun phonePromptSpeaksAsOrbit() {
        assertNoInsideWords("\u7535\u8bdd\u63d0\u793a\u8bcd", DeskPrompt.phone("goal: x", "policy"))
    }

    @Test fun markersAndToolDescriptionsCarryNoInsideWords() {
        assertNoInsideWords("\u80cc\u666f\u6807\u8bb0", LlmBrain.BACKGROUND_PREFIX)
        for (set in DeskToolSet.entries) assertNoInsideWords("\u5de5\u5177\u8bf4\u660e $set", DeskTools.specs(set).joinToString("\n"))
    }

    @Test fun earlierTurnsShowOnlyOrbit() {
        val turns = listOf(
            Turn("\u5e2e\u6211\u8ba2\u660e\u5929\u7684\u65e5\u6599", "\u597d,\u6211\u53bb\u8ba2\u3002", DeskTurn.STATUS, deskTasks = listOf("c1")),
            Turn("\u987a\u4fbf\u67e5\u6c47\u7387", "", DeskTurn.STATUS, deskTasks = listOf("c2")),
            Turn("", "\u65e5\u6599\u8ba2\u597d\u4e86", DeskTurn.REPORT_STATUS, deskTasks = listOf("c1")),
        )
        val text = (Conversation.context(turns)!!.parts.single() as Part.Text).text
        assertNoInsideWords("\u4e4b\u524d\u51e0\u8f6e", text)
    }
}
