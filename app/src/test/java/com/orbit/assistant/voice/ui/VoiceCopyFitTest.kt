package com.orbit.assistant.voice.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** \u6309\u7740\u8bf4\u8bdd\u65f6\u5b57\u592a\u591a:\u53bb\u6389\u524d\u9762\u8bf4\u5b8c\u7684\u6574\u53e5,\u6700\u65b0\u7684\u5b57\u4e00\u76f4\u770b\u5f97\u89c1\u3002\u8fd9\u91cc\u6309\u5b57\u6570\u91cf\u300c\u653e\u4e0d\u653e\u5f97\u4e0b\u300d,\u754c\u9762\u4e0a\u6309\u771f\u5b9e\u6392\u7248\u91cf\u884c\u6570\u3002 */
class VoiceCopyFitTest {
    private fun fits(max: Int): (String, String) -> Boolean = { s, t -> (s + t).length <= max }

    @Test fun shortTextIsUntouched() {
        assertEquals("\u4f60\u597d\u3002" to "\u6253\u5f00", VoiceCopy.fitHeard("\u4f60\u597d\u3002", "\u6253\u5f00", fits(20)))
        assertEquals("" to "", VoiceCopy.fitHeard("", "", fits(0)))
    }

    @Test fun finishedSentencesAreDroppedFromTheFrontOneByOne() {
        val stable = "\u7b2c\u4e00\u53e5\u8bdd\u3002\u7b2c\u4e8c\u53e5\u8bdd\uff01\u7b2c\u4e09\u53e5\u8bdd\uff1f"
        // \u653e\u5f97\u4e0b\u540e\u4e24\u53e5\u548c\u8fd8\u5728\u8bf4\u7684
        assertEquals("…\u7b2c\u4e8c\u53e5\u8bdd\uff01\u7b2c\u4e09\u53e5\u8bdd\uff1f" to "\u7b2c\u56db", VoiceCopy.fitHeard(stable, "\u7b2c\u56db", fits(13)))
        // \u53ea\u653e\u5f97\u4e0b\u6700\u540e\u4e00\u53e5
        assertEquals("…\u7b2c\u4e09\u53e5\u8bdd\uff1f" to "\u7b2c\u56db", VoiceCopy.fitHeard(stable, "\u7b2c\u56db", fits(9)))
        // \u8bf4\u5b8c\u7684\u90fd\u653e\u4e0d\u4e0b:\u53ea\u7559\u8fd8\u5728\u8bf4\u7684
        assertEquals("…" to "\u7b2c\u56db\u53e5\u8bdd", VoiceCopy.fitHeard(stable, "\u7b2c\u56db\u53e5\u8bdd", fits(6)))
    }

    // \u8fd8\u5728\u8bf4\u7684\u90a3\u53e5\u81ea\u5df1\u5c31\u5f88\u957f:\u7559\u5b83\u7684\u672b\u5c3e
    @Test fun aLongCurrentSentenceKeepsItsEnd() {
        assertEquals("…" to "\u4e94\u516d\u4e03\u516b", VoiceCopy.fitHeard("\u8bf4\u5b8c\u4e86\u3002", "\u4e00\u4e8c\u4e09\u56db\u4e94\u516d\u4e03\u516b", fits(5)))
        assertEquals("…" to "", VoiceCopy.fitHeard("\u8bf4\u5b8c\u4e86\u3002", "\u4e00\u4e8c\u4e09", fits(1)))
    }

    // \u6ca1\u6709\u53e5\u53f7\u53ef\u65ad\u65f6(\u4e00\u6574\u6bb5\u8fd8\u6ca1\u5207\u53e5)\u76f4\u63a5\u7559\u672b\u5c3e
    @Test fun noSentenceBreakFallsBackToTheEnd() {
        assertEquals("…" to "\u4e01\u620a", VoiceCopy.fitHeard("\u7532\u4e59\u4e19\uff0c", "\u4e01\u620a", fits(3)))
    }

    @Test fun latinSentencesBreakAfterPeriods() {
        assertEquals("…Second one." to " third", VoiceCopy.fitHeard("First one. Second one.", " third", fits(20)))
    }
}
