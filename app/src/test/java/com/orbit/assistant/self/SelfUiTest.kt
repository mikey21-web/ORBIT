package com.orbit.assistant.self

import com.orbit.assistant.core.self.SelfScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** \u8fdb\u7a0b\u5185\u81ea\u8eab\u8bf7\u6c42:\u53ea\u7559\u6700\u65b0\u4e00\u6761,\u5904\u7406\u5b8c\u53ea\u6e05\u540c\u4e00\u6761\u3002 */
class SelfUiTest {
    @Test fun latestRequestWins() {
        val ui = SelfUi()
        ui.requestOpen(screen = SelfScreen.Settings)
        val last = ui.requestOpen(screen = SelfScreen.Browser)
        assertEquals(SelfScreen.Browser, ui.request.value?.screen)
        assertEquals(last, ui.request.value?.id)
    }

    @Test fun consumedOnlyClearsTheSameRequest() {
        val ui = SelfUi()
        val first = ui.requestOpen(screen = SelfScreen.Settings)
        ui.requestOpen(screen = SelfScreen.Memory)
        ui.consumed(first)
        assertEquals(SelfScreen.Memory, ui.request.value?.screen)
        ui.consumed(ui.request.value!!.id)
        assertNull(ui.request.value)
    }

    @Test fun fileRequestCarriesConversationAndPath() {
        val ui = SelfUi()
        ui.requestOpen(file = SelfFileRequest("c1", "/workspace/out/report.pdf", "report.pdf"))
        assertEquals("c1", ui.request.value?.file?.conversationId)
        assertEquals("/workspace/out/report.pdf", ui.request.value?.file?.path)
    }
}
