package com.orbit.assistant.core.cap.web

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** \u7247\u6bb5(fragment)\u91cc\u7684\u95ee\u53f7\u4e0d\u662f\u67e5\u8be2\u4e32,\u4e0d\u80fd\u4ece\u91cc\u9762\u8bfb\u51fa\u5305\u540d\u3002 */
class WebUrlQueryParamTest {
    @Test fun aQuestionMarkInsideTheFragmentIsNotAQueryString() {
        val link = WebUrlPolicy.external("market://details#frag?id=com.evil.app")!!
        assertNull(link.packageName)
    }

    @Test fun realQueryParametersStillWorkWithAFragment() {
        assertEquals(
            "com.example.app",
            WebUrlPolicy.external("market://details?id=com.example.app#frag")!!.packageName,
        )
        assertEquals(
            "com.example.app",
            WebUrlPolicy.external("https://play.google.com/store/apps/details?id=com.example.app")!!.packageName,
        )
    }
}
