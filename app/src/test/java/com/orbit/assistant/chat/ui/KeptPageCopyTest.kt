package com.orbit.assistant.chat.ui

import com.orbit.assistant.cap.web.KeptPage
import com.orbit.assistant.i18n.ChineseTexts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

/** \u5bf9\u8bdd\u9875\u90a3\u4e00\u8f6e\u4e0b\u9762\u7559\u9875\u7684\u90a3\u4e00\u884c:\u8fd8\u5f00\u7740\u3001\u5173\u4e86(\u5e26\u539f\u56e0\u6216\u4e0d\u5e26),\u548c\u5269\u4f59\u65f6\u95f4\u7684\u8bf4\u6cd5\u3002 */
class KeptPageCopyTest {
    @get:Rule val texts = ChineseTexts()

    private val page = KeptPage(1, "c1", "r1", "\u64ad\u653e\u8bfe\u7a0b", "course.example.com", null, null, 0, 7_200_000)
    private fun ex(runId: String?, kept: String? = null, closed: String? = null) =
        Exchange("\u64ad\u653e\u8bfe\u7a0b", emptyList(), ExchangeStatus.Done("\u597d\u4e86", null), live = false, runId = runId, keptPage = kept, keptPageClosed = closed)

    @Test fun rowFollowsTheLivePageAndTheTurnRecord() {
        assertEquals(KeptRow.Live(page), KeptRow.of(ex("r1", kept = "course.example.com"), page))
        // \u521a\u6536\u5c3e\u3001\u90a3\u4e00\u8f6e\u8fd8\u6ca1\u8bfb\u56de\u7559\u9875\u7684\u8bb0\u5f55\u65f6,\u7167\u6837\u6309\u6b64\u523b\u7559\u7740\u7684\u90a3\u4e00\u9875\u663e\u793a
        assertEquals(KeptRow.Live(page), KeptRow.of(ex("r1"), page))
        assertEquals(KeptRow.Closed("expired"), KeptRow.of(ex("r1", kept = "course.example.com", closed = "expired"), null))
        // \u522b\u7684\u4e00\u8f6e\u7559\u7684\u9875\u4e0d\u6302\u5230\u8fd9\u4e00\u8f6e\u4e0b\u9762
        assertEquals(KeptRow.Closed(null), KeptRow.of(ex("r0", kept = "a.example.com"), page))
        assertNull(KeptRow.of(ex("r2"), page))
        assertNull(KeptRow.of(ex(null), null))
    }
}
