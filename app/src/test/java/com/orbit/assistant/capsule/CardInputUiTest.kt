package com.orbit.assistant.capsule

import com.orbit.assistant.core.screen.user.CapturedScreen
import com.orbit.assistant.core.screen.user.UserScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/** \u80f6\u56ca\u5361\u7247\u7684\u8f93\u5165\u6846:\u6536\u8d77\u65f6\u6ca1\u53d1\u51fa\u7684\u5b57\u7559\u7740,\u8bf4\u7684\u8bdd\u63a5\u5728\u540e\u9762\u3002 */
class CardInputUiTest {
    private val screen = PendingScreen(CapturedScreen(null, UserScreen("", 0L, "com.android.settings", "\u8bbe\u7f6e")), null)

    @Test fun collapsingKeepsTheDraftButClosesTheFieldAndDropsTheScreen() {
        val ui = CardInputUi(open = true, draft = "\u5e2e\u6211\u628a\u8fd9\u6bb5", screen = screen).collapsed()
        assertEquals("\u5e2e\u6211\u628a\u8fd9\u6bb5", ui.draft)
        assertFalse(ui.open)
        assertNull(ui.screen)
    }

    @Test fun spokenTextFollowsTheDraft() {
        assertEquals("\u5e2e\u6211\u628a\u8fd9\u6bb5\u8bdd\u53d1\u7ed9\u5c0f\u738b", CardInputUi(draft = "\u5e2e\u6211\u628a\u8fd9\u6bb5\u8bdd").withSpoken("\u53d1\u7ed9\u5c0f\u738b").draft)
        assertEquals("send it to Tom", CardInputUi(draft = "send it").withSpoken("to Tom").draft)
        assertEquals("\u53d1\u7ed9\u5c0f\u738b", CardInputUi().withSpoken("\u53d1\u7ed9\u5c0f\u738b").draft)
    }

    @Test fun spokenTextKeepsTheAttachedScreen() {
        assertSame(screen, CardInputUi(draft = "", screen = screen).withSpoken("\u8fd9\u4e2a\u600e\u4e48\u56de").screen)
    }
}
