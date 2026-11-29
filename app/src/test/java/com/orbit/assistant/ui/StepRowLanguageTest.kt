package com.orbit.assistant.ui

import com.orbit.assistant.R
import com.orbit.assistant.i18n.UiText
import com.orbit.assistant.i18n.UiTexts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import com.orbit.assistant.chat.ui.StepRow
import com.orbit.assistant.chat.ui.StepState

class StepRowLanguageTest {

    @Before
    fun setUp() {
        // \u5355\u6d4b\u6ca1\u6709 App \u8fdb\u7a0b\u88c5 UiText.source;\u7ed9 ui_locale \u5b9a\u6b7b\u4e00\u4e2a\u82f1\u6587\u503c,\u8ba9\u9ed8\u8ba4\u7684\u300c\u662f\u5426\u4e2d\u6587\u754c\u9762\u300d\u5224\u65ad\u7a33\u5b9a\u3002
        UiText.source = object : UiTexts {
            override fun string(id: Int, args: Array<out Any?>): String =
                if (id == R.string.ui_locale) "en" else ""

            override fun plural(id: Int, count: Int, args: Array<out Any?>): String = ""
        }
    }

    @Test
    fun testShouldHideChineseReasonInNonChineseLocale() {
        assertTrue(StepRow.shouldHideRawReason("\u70b9\u51fb\u641c\u7d22\u6309\u94ae\u67e5\u627e\u8054\u7cfb\u4eba Ved", isChineseLocale = false))
        assertTrue(StepRow.shouldHideRawReason("\u5728\u641c\u7d22\u6846\u8f93\u5165“ved”", isChineseLocale = false))
    }

    @Test
    fun testShouldKeepEnglishReasonInNonChineseLocale() {
        assertFalse(StepRow.shouldHideRawReason("Tap search button to find Ved", isChineseLocale = false))
        assertFalse(StepRow.shouldHideRawReason("Type \"ved\" in search box", isChineseLocale = false))
        assertFalse(StepRow.shouldHideRawReason("", isChineseLocale = false))
    }

    @Test
    fun testShouldKeepChineseReasonInChineseLocale() {
        assertFalse(StepRow.shouldHideRawReason("\u70b9\u51fb\u641c\u7d22\u6309\u94ae\u67e5\u627e\u8054\u7cfb\u4eba Ved", isChineseLocale = true))
    }

    @Test
    fun testShouldKeepJapaneseReasonInNonChineseLocale() {
        // \u65e5\u8bed\u754c\u9762\u4e0b\u6a21\u578b\u6309\u8bed\u8a00\u6307\u4ee4\u5199\u7684\u65e5\u8bed\u7528\u610f:\u542b\u6c49\u5b57\u4e5f\u542b\u5047\u540d,\u4e0d\u662f\u4e2d\u6587,\u4e0d\u8be5\u88ab\u9690\u85cf\u3002
        assertFalse(StepRow.shouldHideRawReason("\u691c\u7d22ボタンをタップして\u9023\u7d61\u5148を\u63a2す", isChineseLocale = false))
        assertFalse(StepRow.shouldHideRawReason("\u300c\u5fae\u4fe1\u300dアプリを\u958bく", isChineseLocale = false))
        // \u4e2d\u6587\u754c\u9762\u4e0b\u65e5\u8bed\u7528\u610f\u7167\u5e38\u663e\u793a(\u4e2d\u6587\u754c\u9762\u4ece\u4e0d\u9690\u85cf)\u3002
        assertFalse(StepRow.shouldHideRawReason("\u8a2d\u5b9aを\u958bいてBluetoothを\u78ba\u8a8dする", isChineseLocale = true))
    }

    @Test
    fun testShouldHideKanjiOnlyReasonInNonChineseLocale() {
        // \u7eaf\u6c49\u5b57\u65e0\u5047\u540d\u7684\u6587\u672c\u65e0\u6cd5\u4e0e\u4e2d\u6587\u533a\u5206,\u975e\u4e2d\u6587\u754c\u9762\u4e0b\u4ecd\u56de\u9000(\u6b8b\u4f59\u5c40\u9650,\u5982\u5b9e\u65ad\u8a00)\u3002
        assertTrue(StepRow.shouldHideRawReason("\u8a2d\u5b9a\u78ba\u8a8d", isChineseLocale = false))
    }

    @Test
    fun testStepRowTextFallback() {
        // \u754c\u9762\u8bed\u8a00\u4e3a\u82f1\u6587(\u4e0a\u9762\u88c5\u7684 ui_locale=en)\u65f6,\u6a21\u578b\u8f93\u51fa\u7684\u4e2d\u6587\u7528\u610f\u56de\u9000\u5230\u672c\u5730\u5316\u6807\u9898\u3002
        val rowFallback = StepRow(
            step = 1,
            title = "Tap · WeChat",
            subtitle = "",
            state = StepState.Ok,
            reason = "\u70b9\u51fb“\u5fae\u4fe1”\u5e94\u7528\u56fe\u6807",
        )
        assertEquals("Tap · WeChat", rowFallback.text)

        // \u6a21\u578b\u8f93\u51fa\u82f1\u6587\u7528\u610f\u65f6,\u59cb\u7ec8\u76f4\u63a5\u5c55\u793a\u3002
        val rowEnglish = StepRow(
            step = 1,
            title = "Tap · WeChat",
            subtitle = "",
            state = StepState.Ok,
            reason = "Tap \"WeChat\" icon to open app",
        )
        assertEquals("Tap \"WeChat\" icon to open app", rowEnglish.text)
    }

    @Test
    fun testStepRowTextShowsJapaneseReasonUnderJapaneseUi() {
        // \u65e5\u8bed\u754c\u9762(ui_locale=ja):\u6a21\u578b\u6309\u8bed\u8a00\u6307\u4ee4\u5199\u7684\u65e5\u8bed\u7528\u610f(\u542b\u6c49\u5b57)\u76f4\u63a5\u5c55\u793a,\u4e0d\u56de\u9000\u5230\u672c\u5730\u5316\u6807\u9898\u3002
        UiText.source = object : UiTexts {
            override fun string(id: Int, args: Array<out Any?>): String =
                if (id == R.string.ui_locale) "ja" else ""

            override fun plural(id: Int, count: Int, args: Array<out Any?>): String = ""
        }
        val row = StepRow(
            step = 1,
            title = "タップ · WeChat",
            subtitle = "",
            state = StepState.Ok,
            reason = "\u300c\u5fae\u4fe1\u300dアプリを\u958bく",
        )
        assertEquals("\u300c\u5fae\u4fe1\u300dアプリを\u958bく", row.text)
    }
}
