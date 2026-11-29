package com.orbit.assistant.chat.ui

import com.orbit.assistant.core.agent.DeskTurn
import com.orbit.assistant.core.agent.Turn
import com.orbit.assistant.core.frontdesk.DeskTaskPhase
import com.orbit.assistant.core.frontdesk.DeskTaskView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** \u300c\u8fd9\u4e2a\u5bf9\u8bdd\u91cc\u7684\u4e8b\u300d:\u524d\u53f0\u6d3e\u8fc7\u7684\u6bcf\u4ef6,\u65b0\u6d3e\u7684\u5728\u4e0a;\u6c47\u62a5\u90a3\u4e00\u8f6e\u88ab\u6c47\u62a5\u7684\u90a3\u4ef6\u4e0d\u91cd\u590d\u7b97\u3002 */
class DeskTaskItemsTest {
    private val exchanges = listOf(
        Turn("\u5e2e\u6211\u8ba2\u65e5\u6599,\u518d\u67e5\u6c47\u7387", "\u597d,\u4e24\u4ef6\u90fd\u4ea4\u7ed9\u540e\u9762\u4e86\u3002", DeskTurn.STATUS, deskTasks = listOf("c1", "c2")),
        Turn("", "\u8ba2\u65e5\u6599:\u529e\u597d\u4e86", DeskTurn.REPORT_STATUS, deskTasks = listOf("c1")),
        Turn("\u770b\u4e0b\u660e\u5929\u5929\u6c14", "\u597d\u3002", DeskTurn.STATUS, deskTasks = listOf("c3")),
    ).map(ChatReduce::fromTurn)

    @Test fun listsEveryDispatchedTaskNewestFirstWithItsWords() {
        val items = deskTaskItems(exchanges, emptyList())
        assertEquals(listOf("c3", "c2", "c1"), items.map { it.taskId })
        assertEquals("\u770b\u4e0b\u660e\u5929\u5929\u6c14", items[0].goal)
        assertEquals("\u5e2e\u6211\u8ba2\u65e5\u6599,\u518d\u67e5\u6c47\u7387", items[2].goal)
        assertNull(items[0].view)
    }

    @Test fun activeTasksCarryTheirViewAndOwnWords() {
        val view = DeskTaskView("c2", "\u67e5\u6c47\u7387", DeskTaskPhase.Running, line = null, position = null, goal = "\u67e5\u4e00\u4e0b\u7f8e\u5143\u6c47\u7387")
        val late = DeskTaskView("c9", "\u522b\u5904\u6d3e\u7684", DeskTaskPhase.Queued, line = null, position = 1)
        val items = deskTaskItems(exchanges, listOf(view, late))
        assertEquals(listOf("c9", "c3", "c2", "c1"), items.map { it.taskId })
        assertEquals(view, items[2].view)
        assertEquals("\u67e5\u4e00\u4e0b\u7f8e\u5143\u6c47\u7387", items[2].goal)
        assertEquals("", items[0].goal)
    }
}
