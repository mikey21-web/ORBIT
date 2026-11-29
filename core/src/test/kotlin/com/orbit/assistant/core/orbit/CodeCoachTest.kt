package com.orbit.assistant.core.orbit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CodeCoachTest {
    @Test
    fun `finds kid explainable bugs and gives writing guide`() {
        val result = CodeCoach.analyze("if x = 1\n  print(x)", "python")

        assertEquals(2, result.lines.size)
        assertTrue(result.lines[0].plain.contains("yes/no"))
        assertTrue(result.issues.any { it.line == 1 && it.token == "colon" })
        assertTrue(result.issues.any { it.line == 1 && it.token == "=" })
        assertTrue(result.guide.any { it.startsWith("Line 1") })
        assertTrue(result.guide.any { it.contains("Say and type") })
        assertTrue(result.lines.none { it.plain.contains(Regex("[\\u4e00-\\u9fff]")) })
    }
}
