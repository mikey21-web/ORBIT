package com.orbit.assistant.ui

import com.orbit.assistant.about.Diagnostics
import com.orbit.assistant.core.selfcheck.Advice
import com.orbit.assistant.core.selfcheck.CheckResult
import com.orbit.assistant.core.selfcheck.CheckStatus
import com.orbit.assistant.core.selfcheck.DeviceFacts
import com.orbit.assistant.core.selfcheck.SelfCheck
import com.orbit.assistant.core.selfcheck.SelfCheckReport
import com.orbit.assistant.core.selfcheck.SelfCheckState
import com.orbit.assistant.i18n.ChineseTexts
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class SelfCheckCopyTest {
    @get:Rule val texts = ChineseTexts()

    private val jargon = listOf("shell", "Binder", "uid", "adb", "SDK", "ABI")

    /** \u62a5\u544a\u8d70\u300c\u590d\u5236\u8bca\u65ad\u4fe1\u606f\u300d\u540c\u4e00\u5957\u8131\u654f:IP\u3001\u7aef\u53e3\u3001\u90ae\u7bb1\u3001\u50cf\u51ed\u636e\u7684\u503c\u90fd\u4e0d\u51fa\u73b0\u3002 */
    @Test
    fun reportIsSanitizedLikeDiagnostics() {
        val facts = DeviceFacts("Acme", "Phone 7", "14", 34, listOf("arm64-v8a"), 8L shl 30, 1080, 2400, true, "0.1.21", "abc1234")
        val state = SelfCheckState(
            SelfCheckState.Phase.Done,
            SelfCheck.entries.map { CheckResult(it, CheckStatus.Pass, "ok") }.toMutableList().also {
                it[SelfCheck.HELPER.ordinal] = CheckResult(SelfCheck.HELPER, CheckStatus.Fail, "connect 192.168.1.20:37011 failed, token=abcdef123456 me@example.com", Advice.Error)
            },
            facts, 30_000,
        )
        val text = SelfCheckReport.render(state, Diagnostics::sanitize)
        assertFalse(text.contains("192.168"))
        assertFalse(text.contains("me@example.com"))
        assertFalse(text.contains("abcdef123456"))
        assertTrue(text.contains("3 helper: FAIL — connect <ip> failed"))
    }
}
