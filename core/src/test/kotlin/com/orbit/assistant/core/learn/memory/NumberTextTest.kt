package com.orbit.assistant.core.learn.memory

import org.junit.Assert.assertEquals
import org.junit.Test

/** \u8bb0\u5fc6\u6821\u9a8c\u4e0e\u6280\u80fd\u8131\u654f\u5171\u7528\u7684\u6570\u5b57\u5f52\u4e00\u5316:\u4e0d\u540c\u8bed\u8a00\u5199\u51fa\u7684\u5341\u8fdb\u5236\u6570\u5b57\u5fc5\u987b\u843d\u5230\u540c\u4e00\u4e32 ASCII\u3002 */
class NumberTextTest {
    @Test fun separatesAndCollapsesAsciiDigits() {
        assertEquals("13800138000", NumberText.collapse("138 0013 8000"))
        assertEquals("1234", NumberText.collapse("1,234"))
        assertEquals("123", NumberText.collapse("1.2.3"))
        assertEquals("12345", NumberText.collapse("\uff11\uff12\uff13\uff14\uff15"))
    }

    @Test fun chineseDigitRunsCollapseToAscii() {
        assertEquals("13800138000", NumberText.collapse("\u4e00\u4e09\u516b\u96f6\u96f6\u4e00\u4e09\u516b\u96f6\u96f6\u96f6"))
        assertEquals("\u5341\u767e\u5343", NumberText.collapse("\u5341\u767e\u5343"))
    }

    @Test fun nonAsciiDecimalDigitsAreNormalizedBeforeCollapsing() {
        assertEquals("123456", NumberText.collapse("١٢٣ ٤٥٦"))   // Arabic-Indic
        assertEquals("123456", NumberText.collapse("۱۲۳ ۴۵۶"))   // Extended Arabic-Indic (Persian)
        assertEquals("123456", NumberText.collapse("१२३ ४५६"))   // Devanagari
        assertEquals("123456", NumberText.collapse("\uff11\uff12\uff13 \uff14\uff15\uff16")) // fullwidth, separated
        assertEquals("13800138000", NumberText.collapse("١٣٨ 0013 ٨٠٠٠"))
    }

    @Test fun shortGroupsAndPlainTextStayAsTheyAre() {
        assertEquals("1 2", NumberText.collapse("1 2"))
        assertEquals("\u9a8c\u8bc1\u7801 ab12", NumberText.collapse("\u9a8c\u8bc1\u7801 ab12"))
        assertEquals("", NumberText.collapse(""))
    }
}
