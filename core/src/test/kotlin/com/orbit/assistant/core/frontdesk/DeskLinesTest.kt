package com.orbit.assistant.core.frontdesk

import org.junit.Assert.assertEquals
import org.junit.Test

class DeskLinesTest {
    // \u5355\u8bcd\u91cc\u7684\u6487\u53f7\u4e0d\u662f\u5f15\u53f7:\u300cdon't\u300d\u300cit's\u300d\u4e4b\u95f4\u90a3\u6bb5\u4e0d\u80fd\u88ab\u5f53\u6210\u5f15\u53f7\u6bb5\u5265\u6389
    @Test
    fun apostrophesInsideWordsAreNotQuotes() {
        assertEquals("I don't think it's ready", stripDetails("I don't think it's ready"))
    }

    @Test
    fun singleQuotedDetailsAreStillStripped() {
        assertEquals("Opened the event", stripDetails("Opened the event 'Dinner with Sam'"))
    }

    @Test
    fun quotedTitlesAndCoordinatesAreStripped() {
        assertEquals("\u6253\u5f00\u4e86 \u70b9\u4e86", stripDetails("\u6253\u5f00\u4e86\u300c\u5468\u4e94\u665a\u996d\u300d \u70b9\u4e86 [120, 340]"))
    }
}
