package com.orbit.assistant.core.frontdesk

import com.orbit.assistant.core.agent.DeskTurn
import com.orbit.assistant.core.agent.Turn
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeskBackgroundTest {
    private val asked = mutableListOf<String>()
    private val background = deskBackground({ emptyList() }) { q -> asked += q; "- \u7528\u6237\u4e0d\u5403\u8fa3" }

    // \u5b9e\u65f6\u901a\u8bdd\u6ca1\u6709\u6bcf\u8f6e\u7684\u80cc\u666f\u9644\u6ce8:\u5f00\u573a\u753b\u4e00\u6b21,\u4efb\u52a1\u677f\u4e4b\u5916\u5e26\u4e0a\u6309\u8fd9\u6761\u4f1a\u8bdd\u6700\u8fd1\u4e00\u53e5\u7528\u6237\u539f\u8bdd\u68c0\u7d22\u7684\u8bb0\u5fc6
    @Test fun theOpeningCarriesMemoryForTheLatestUserWords() = runBlocking {
        val prior = listOf(
            Turn("\u5e2e\u6211\u8ba2\u65e5\u6599", "\u597d", DeskTurn.STATUS),
            Turn("\u660e\u5929\u8ba2\u4e2a\u5ddd\u83dc\u9986", "\u597d", DeskTurn.STATUS),
            Turn("", "\u8ba2\u597d\u4e86", DeskTurn.REPORT_STATUS),
        )
        val opening = background.opening(prior)!!
        assertEquals(listOf("\u660e\u5929\u8ba2\u4e2a\u5ddd\u83dc\u9986"), asked)
        assertTrue(opening, opening.contains(DeskBackground.MEMORY_HEADING))
        assertTrue(opening.contains("- \u7528\u6237\u4e0d\u5403\u8fa3"))
    }

    @Test fun aNewConversationOpensWithoutMemory() = runBlocking {
        assertNull(background.opening(emptyList()))
        assertTrue(asked.isEmpty())
    }
}
