package com.orbit.assistant.core.run.record

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RunEventClipTest {
    @Test fun resultUnderCapIsKept() {
        val s = "x".repeat(RunEvent.MAX_FIELD * 5)
        assertEquals(s, RunEvent.clipResult(s))
    }

    @Test fun resultOverCapIsCutWithMarkerNamingOriginalLength() {
        val s = "x".repeat(RunEvent.MAX_RESULT + 10)
        val out = RunEvent.clipResult(s)
        assertTrue(out.startsWith("x".repeat(RunEvent.MAX_RESULT)))
        assertTrue(out, out.endsWith("…(\u5df2\u622a\u77ed,\u539f\u957f ${s.length} \u5b57)"))
    }

    @Test fun plainFieldsStillClippedAtMaxField() {
        assertEquals(RunEvent.MAX_FIELD + "…(\u5df2\u622a\u77ed)".length, RunEvent.clip("x".repeat(RunEvent.MAX_FIELD + 1)).length)
    }
}
