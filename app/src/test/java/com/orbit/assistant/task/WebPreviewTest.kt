package com.orbit.assistant.task

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebPreviewTest {
    // \u53ea\u5728\u540e\u53f0\u4e34\u65f6\u6807\u7b7e\u91cc\u8bfb\u7f51\u9875:\u7f51\u9875\u663e\u793a\u4e0a\u6ca1\u6709\u6807\u7b7e,\u4e0d\u7b97\u5728\u7f51\u9875\u4e0a,\u5c0f\u7a97\u4e0d\u51fa\u6765(\u4ee5\u524d\u4f1a\u662f\u4e00\u5757\u767d\u5e95)
    @Test fun backgroundReadsAloneDoNotOpenThePreview() {
        val p = WebPreview.of(onWeb = true, hasTab = false, handedOver = false)
        assertEquals(WebPreview.NoPage, p)
        assertFalse(p.open)
    }

    // \u6253\u5f00\u4e86\u770b\u5f97\u89c1\u7684\u9875\u9762:\u653e\u753b\u9762
    @Test fun aVisibleTabShowsItsFrames() {
        val p = WebPreview.of(onWeb = true, hasTab = true, handedOver = false)
        assertEquals(WebPreview.Frames, p)
        assertTrue(p.open)
    }

    // \u9875\u9762\u5728\u7528\u6237\u624b\u4e0a:\u8fd8\u7b97\u5728\u7f51\u9875\u4e0a,\u4e0d\u653e\u753b\u9762
    @Test fun handedOverPageStaysOpenWithoutFrames() {
        val p = WebPreview.of(onWeb = true, hasTab = true, handedOver = true)
        assertEquals(WebPreview.Hidden, p)
        assertTrue(p.open)
    }

    @Test fun notOnTheWebIsOff() {
        assertEquals(WebPreview.Off, WebPreview.of(onWeb = false, hasTab = true, handedOver = false))
        assertEquals(WebPreview.Off, WebPreview.of(onWeb = false, hasTab = false, handedOver = true))
    }
}
