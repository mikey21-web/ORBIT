package com.orbit.assistant.core.frontdesk

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeskBoardTest {
    @Test
    fun rendersEachPhaseOnItsOwnLine() {
        val views = listOf(
            DeskTaskView("t1", "\u8ba2\u4f1a\u8bae\u5ba4", DeskTaskPhase.Running, "\u627e\u65e5\u7a0b", null, listOf("\u6253\u5f00\u65e5\u5386", "\u627e\u65e5\u7a0b")),
            DeskTaskView("t2", "\u67e5\u5feb\u9012", DeskTaskPhase.Queued, null, 2),
            DeskTaskView("t3", "\u8ba2\u9910", DeskTaskPhase.NeedsYou, "\u8981\u8ba2\u54ea\u4e00\u95f4?", null, listOf("a", "b", "\u8981\u8ba2\u54ea\u4e00\u95f4?")),
            DeskTaskView("t4", "\u53eb\u8f66", DeskTaskPhase.Done, "\u8ba2\u597d\u4e86 A \u95f4", null, listOf("\u53eb\u8f66\u4e2d", "\u8ba2\u597d\u4e86 A \u95f4")),
            DeskTaskView("t5", "\u4e70\u7968", DeskTaskPhase.Failed, "\u4f1a\u8bae\u5ba4\u90fd\u6ee1\u4e86", null),
            DeskTaskView("t6", "\u53d1\u90ae\u4ef6", DeskTaskPhase.Cancelled, null, null),
        )
        assertEquals(
            listOf(
                "- task_id t1 · \u8ba2\u4f1a\u8bae\u5ba4 · running · \u6253\u5f00\u65e5\u5386 → \u627e\u65e5\u7a0b",
                "- task_id t2 · \u67e5\u5feb\u9012 · queued (position 2)",
                "- task_id t3 · \u8ba2\u9910 · needs_you · a → b → \u8981\u8ba2\u54ea\u4e00\u95f4?",
                "- task_id t4 · \u53eb\u8f66 · done · \u8ba2\u597d\u4e86 A \u95f4",
                "- task_id t5 · \u4e70\u7968 · failed · \u4f1a\u8bae\u5ba4\u90fd\u6ee1\u4e86",
                "- task_id t6 · \u53d1\u90ae\u4ef6 · cancelled",
            ).joinToString("\n"),
            DeskBoard.render(views),
        )
    }

    @Test
    fun runningWithoutRecentFallsBackToLine() {
        assertEquals(
            "- task_id t1 · \u8ba2\u4f1a\u8bae\u5ba4 · running · \u6253\u5f00\u65e5\u5386",
            DeskBoard.render(listOf(DeskTaskView("t1", "\u8ba2\u4f1a\u8bae\u5ba4", DeskTaskPhase.Running, "\u6253\u5f00\u65e5\u5386", null))),
        )
    }

    @Test
    fun tasksHeadingPointsToTaskCard() {
        assertTrue(DeskBackground.TASKS_HEADING.contains("task card"))
    }

    @Test
    fun memoryLookedUpOncePerUserText() = runBlocking {
        var views = listOf(DeskTaskView("t1", "\u8ba2\u4f1a\u8bae\u5ba4", DeskTaskPhase.Running, null, null))
        val asked = mutableListOf<String>()
        val background = deskBackground({ views }, { asked += it; "\u8bb0\u5fc6 ${asked.size}" })
        val first = background.render("\u5e2e\u6211\u8ba2\u4f4d\u5b50")!!
        views = listOf(DeskTaskView("t1", "\u8ba2\u4f1a\u8bae\u5ba4", DeskTaskPhase.Done, "\u8ba2\u597d\u4e86", null))
        val second = background.render("\u5e2e\u6211\u8ba2\u4f4d\u5b50")!!
        assertEquals(listOf("\u5e2e\u6211\u8ba2\u4f4d\u5b50"), asked)
        assertTrue(first.contains("\u8bb0\u5fc6 1") && second.contains("\u8bb0\u5fc6 1"))
        // \u4efb\u52a1\u677f\u6bcf\u6b21\u91cd\u753b:\u7b2c\u4e8c\u6b21\u5df2\u7ecf\u662f done\u3002
        assertTrue(second.contains("· done · \u8ba2\u597d\u4e86"))
        assertTrue(background.render("\u51e0\u70b9\uff1f")!!.contains("\u8bb0\u5fc6 2"))
        assertEquals(listOf("\u5e2e\u6211\u8ba2\u4f4d\u5b50", "\u51e0\u70b9\uff1f"), asked)
    }

    @Test
    fun queuedWithoutKnownPositionSaysQueued() {
        assertEquals("- task_id t1 · \u67e5\u5feb\u9012 · queued", DeskBoard.render(listOf(DeskTaskView("t1", "\u67e5\u5feb\u9012", DeskTaskPhase.Queued, null, null))))
    }

    @Test
    fun emptyBoardIsNull() {
        assertNull(DeskBoard.render(emptyList()))
    }

    @Test
    fun backgroundJoinsBoardAndMemory() = runBlocking {
        val views = listOf(DeskTaskView("t1", "\u8ba2\u4f1a\u8bae\u5ba4", DeskTaskPhase.Running, null, null))
        val asked = mutableListOf<String>()
        val both = deskBackground({ views }, { asked += it; "\u559c\u6b22\u9760\u7a97" }).render("\u5e2e\u6211\u8ba2\u4f4d\u5b50")!!
        assertEquals(listOf("\u5e2e\u6211\u8ba2\u4f4d\u5b50"), asked)
        assertEquals(
            DeskBackground.TASKS_HEADING + "\n- task_id t1 · \u8ba2\u4f1a\u8bae\u5ba4 · running\n\n" + DeskBackground.MEMORY_HEADING + "\n\u559c\u6b22\u9760\u7a97",
            both,
        )
        assertEquals(DeskBackground.MEMORY_HEADING + "\n\u559c\u6b22\u9760\u7a97", deskBackground({ emptyList() }, { "\u559c\u6b22\u9760\u7a97" }).render("x"))
        assertNull(deskBackground({ emptyList() }, { null }).render("x"))
        assertNull(deskBackground({ emptyList() }, { " " }).render("x"))
    }

    @Test
    fun failingMemoryLeavesBoard() = runBlocking {
        val views = listOf(DeskTaskView("t1", "\u8ba2\u4f1a\u8bae\u5ba4", DeskTaskPhase.Running, null, null))
        assertEquals(
            DeskBackground.TASKS_HEADING + "\n- task_id t1 · \u8ba2\u4f1a\u8bae\u5ba4 · running",
            deskBackground({ views }, { error("index broken") }).render("\u5e2e\u6211\u8ba2\u4f4d\u5b50"),
        )
    }

    @Test
    fun noMemoryLookupWithoutUserWords() = runBlocking {
        var asked = false
        assertNull(deskBackground({ emptyList() }, { asked = true; "x" }).render(""))
        assertEquals(false, asked)
    }
}
