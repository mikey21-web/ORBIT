package com.orbit.assistant.browser

import com.orbit.assistant.core.agent.GateReason
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.i18n.ChineseTexts
import com.orbit.assistant.task.TaskGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class PageAskModelTest {
    @get:Rule val texts = ChineseTexts()

    private val running = TaskState.Running(1, "x")
    private val paused get() = TaskState.Held(TaskGate.paused(TaskGate.USER_ON_PAGE))
    private val asking = TaskState.WaitingInput("\u54ea\u4e2a\u989c\u8272?", listOf("\u9ed1", "\u767d"))

    @Test fun barPanelOrCard() {
        assertEquals(PageAskMode.Bar, PageAskModel.mode(null, open = false))
        assertEquals(PageAskMode.Panel, PageAskModel.mode(null, open = true))
        assertEquals(PageAskMode.Card, PageAskModel.mode(running, open = false))
        assertEquals(PageAskMode.Card, PageAskModel.mode(paused, open = false))
        assertEquals(PageAskMode.Panel, PageAskModel.mode(running, open = true))
        // \u7ed3\u675f\u4e86\u53c8\u6536\u8d77\u6765:\u56de\u5230\u8f93\u5165\u6761
        assertEquals(PageAskMode.Bar, PageAskModel.mode(TaskState.Cancelled, open = false))
    }

    @Test fun recognisesOnlyThePauseForTheUser() {
        assertTrue(PageAskModel.pausedForUser(paused))
        assertFalse(PageAskModel.pausedForUser(TaskState.Held(TaskGate.paused(TaskGate.MOVED_AWAY))))
        assertFalse(PageAskModel.pausedForUser(TaskState.Held(GateReason("waiting_unlock"))))
        assertFalse(PageAskModel.pausedForUser(running))
    }

    @Test fun glowsOnlyWhileActing() {
        assertTrue(PageAskModel.glow(running))
        assertFalse(PageAskModel.glow(paused))
        assertFalse(PageAskModel.glow(asking))
        assertFalse(PageAskModel.glow(null))
    }

    @Test fun panelCollapsesWhenYouTakeOverAndOpensWhenOrbitNeedsYou() {
        assertEquals(false, PageAskModel.follow(running, paused))
        assertNull(PageAskModel.follow(paused, paused))
        assertEquals(true, PageAskModel.follow(running, asking))
        assertNull(PageAskModel.follow(asking, asking))
        assertNull(PageAskModel.follow(paused, running))
        assertEquals(true, PageAskModel.follow(null, TaskState.Held(TaskGate.userStep("\u9009\u4e00\u4e0b"))))
    }
}
