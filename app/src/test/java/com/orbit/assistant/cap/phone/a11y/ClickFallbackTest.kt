package com.orbit.assistant.cap.phone.a11y

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClickFallbackTest {
    private val w = 1080
    private val h = 2400

    @Test fun picksSmallestClickableTargetContainingPoint() {
        val card = ClickFallback.Candidate("card", 0, 200, 1080, 600, label = "Repository card")
        val star = ClickFallback.Candidate("star", 900, 240, 1040, 360, label = "Star")
        assertEquals("star", ClickFallback.pickTarget(960, 300, w, h, listOf(card, star)))
    }

    @Test fun rejectsLargeContainerScrollableAndWebView() {
        val fullScreen = ClickFallback.Candidate("root", 0, 0, 1080, 2200, label = "Container")
        val tallPane = ClickFallback.Candidate("tall", 0, 0, 500, 1300, label = "HalfHeight")
        val list = ClickFallback.Candidate("list", 0, 200, 1080, 500, scrollable = true)
        val web = ClickFallback.Candidate("web", 0, 200, 1080, 500, webView = true)
        assertNull(ClickFallback.pickTarget(200, 300, w, h, listOf(fullScreen, tallPane, list, web)))
    }

    @Test fun outwardButtonsAreNotRetriedOnSecondChannel() {
        assertTrue(ClickFallback.mayBeOutward("\u53d1\u9001", null))
        assertTrue(ClickFallback.mayBeOutward("\u7acb\u5373\u652f\u4ed8", null))
        assertTrue(ClickFallback.mayBeOutward("\u5220\u9664", null))
        assertTrue(ClickFallback.mayBeOutward("\u786e\u8ba4", null))
        assertTrue(ClickFallback.mayBeOutward("Submit", null))
        assertTrue(ClickFallback.mayBeOutward(null, "com.app:id/btn_send"))
        assertTrue(ClickFallback.mayBeOutward(null, "com.app:id/confirmButton"))

        assertFalse(ClickFallback.mayBeOutward("\u641c\u7d22", "com.github.android:id/search"))
        assertFalse(ClickFallback.mayBeOutward("Repositories", null))
        assertFalse(ClickFallback.mayBeOutward("\u8bbe\u7f6e", "com.app:id/settings_tab"))

        // \u53ef\u70b9\u63a7\u4ef6\u7684\u540d\u5b57\u957f\u4e5f\u7167\u6837\u8ba4:\u70b9\u4e4b\u524d\u7684\u4e0d\u53ef\u9006\u5224\u5b9a\u4e0d\u770b\u603b\u957f,\u6ca1\u540d\u5b57\u7684\u5bb9\u5668\u62ff\u7684\u662f\u5b50\u8282\u70b9\u7684\u5b57\u8fde\u8d77\u6765\u7684
        assertTrue(ClickFallback.mayBeOutward("Send message to Alice Johnson", null))
        assertTrue(ClickFallback.mayBeOutward("\u7acb\u5373\u652f\u4ed8 ¥1,299.00 (\u542b\u8fd0\u8d39¥12.00)", null))
        // \u4e0d\u53ef\u70b9\u7684\u957f\u6b63\u6587\u4e0d\u62e6;\u5f00\u5173\u8bcd\u6309\u5305\u542b\u6bd4,\u957f\u7684\u4e0d\u67e5
        assertFalse(ClickFallback.mayBeOutward("Post-processing runs on every frame before it is shown", null, clickable = false))
        assertFalse(ClickFallback.mayBeOutward("\u5173\u6ce8\u6211\u4eec\u7684\u516c\u4f17\u53f7,\u6bcf\u5468\u63a8\u9001\u6700\u65b0\u7684\u5f00\u6e90\u9879\u76ee\u548c\u5de5\u5177\u6559\u7a0b", null))

        val sendBtn = ClickFallback.Candidate("send", 800, 2100, 1040, 2220, label = "\u53d1\u9001")
        assertNull(ClickFallback.pickTarget(900, 2160, w, h, listOf(sendBtn)))
    }

    /** \u5f00\u5173\u7c7b\u6309\u94ae\u70b9\u7b2c\u4e8c\u6b21\u4f1a\u628a\u521a\u6253\u5f00\u7684\u72b6\u6001\u5173\u56de\u53bb(\u81ea\u7ed8\u56fe\u6807\u5728\u753b\u9762\u4e0a\u53c8\u770b\u4e0d\u51fa\u53d8\u5316),\u53ea\u80fd\u9760\u540d\u5b57\u62e6\u3002 */
    @Test fun statefulTogglesAreNotRetriedOnSecondChannel() {
        assertTrue(ClickFallback.mayBeOutward("\u6536\u85cf", null))
        assertTrue(ClickFallback.mayBeOutward("\u5df2\u5173\u6ce8", null))
        assertTrue(ClickFallback.mayBeOutward("\u70b9\u8d5e(12)", null))
        assertTrue(ClickFallback.mayBeOutward("\u9759\u97f3", null))
        assertTrue(ClickFallback.mayBeOutward("\u63a5\u542c", null))
        assertTrue(ClickFallback.mayBeOutward("Follow", null))
        assertTrue(ClickFallback.mayBeOutward(null, "com.app:id/btn_follow"))
        assertTrue(ClickFallback.mayBeOutward(null, "com.app:id/likeButton"))

        assertFalse(ClickFallback.mayBeOutward("\u5237\u65b0", "com.app:id/refresh"))
        assertFalse(ClickFallback.mayBeOutward("Repositories", null))
    }
}
