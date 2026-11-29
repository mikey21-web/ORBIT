package com.orbit.assistant.ui

import com.orbit.assistant.core.learn.teach.TeachPhase
import com.orbit.assistant.core.learn.teach.TeachSession
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.orbit.assistant.teach.ui.showDone

class TeachEntryTest {
    private fun saved(goal: String) = TeachSession(id = "s1", goal = goal, phase = TeachPhase.Saved)

    /** \u6536\u4e0b\u4ee5\u540e\u53c8\u5e26\u7740\u53e6\u4e00\u4e2a\u76ee\u6807\u8fdb\u6765:\u5148\u95ee\u65b0\u76ee\u6807,\u4e0d\u8981\u505c\u5728\u4e0a\u4e00\u4efd\u7684\u300c\u5df2\u5b66\u4f1a\u300d\u9875\u3002 */
    @Test fun aNewGoalBringsBackTheIntroInsteadOfTheOldDonePage() {
        assertFalse(showDone(saved("\u5728\u5c0f\u7ea2\u4e66\u641c\u88c5\u4fee"), "\u5728\u5730\u56fe\u91cc\u627e\u5145\u7535\u6869"))
    }

    @Test fun enteringWithoutANewGoalStaysOnTheDonePage() {
        assertTrue(showDone(saved("\u5728\u5c0f\u7ea2\u4e66\u641c\u88c5\u4fee"), null))
        assertTrue(showDone(saved("\u5728\u5c0f\u7ea2\u4e66\u641c\u88c5\u4fee"), ""))
        assertTrue(showDone(saved("\u5728\u5c0f\u7ea2\u4e66\u641c\u88c5\u4fee"), "\u5728\u5c0f\u7ea2\u4e66\u641c\u88c5\u4fee"))
    }

    @Test fun onlyTheSavedPageIsDone() {
        assertFalse(showDone(saved("\u76ee\u6807").copy(phase = TeachPhase.Recording), "\u522b\u7684\u76ee\u6807"))
        assertFalse(showDone(null, "\u522b\u7684\u76ee\u6807"))
    }
}
