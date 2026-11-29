package com.orbit.assistant.about.ui

import org.junit.Rule
import com.orbit.assistant.i18n.ChineseTexts
import com.orbit.assistant.about.CheckStatus
import com.orbit.assistant.about.ReleaseInfo
import com.orbit.assistant.about.UpdateState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AboutCopyTest {
    @get:Rule val texts = ChineseTexts()

    private val r020 = ReleaseInfo("0.2.0", "Orbit 0.2.0", "- \u65b0", "2026-11-05", "https://github.com/mikey21-web/ORBIT/releases/tag/v0.2.0", null)
    private val r010 = r020.copy(version = "0.1.0")

    @Test
    fun checkRowStates() {
        assertEquals(AboutCopy.CheckValue(null), AboutCopy.checkValue(UpdateState()))
        assertTrue(AboutCopy.checkValue(UpdateState(status = CheckStatus.Checking)).spinner)
        // \u8fde\u4e0d\u4e0a\u4f46\u65e9\u5148\u67e5\u5230\u8fc7\u65b0\u7248:\u7167\u6837\u63d0\u793a\u6709\u65b0\u7248
        assertTrue(AboutCopy.checkValue(UpdateState(latest = r020, update = r020, status = CheckStatus.Failed)).dot)
    }
}
