package com.orbit.assistant.ui

import org.junit.Rule
import com.orbit.assistant.i18n.ChineseTexts
import com.orbit.assistant.core.agent.SpeedFlags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.orbit.assistant.settings.ui.DeveloperSwitches

class DeveloperSwitchesTest {
    @get:Rule val texts = ChineseTexts()

    private val speed by lazy { DeveloperSwitches.speed(SpeedFlags.OFF) }
    private val experimental by lazy { DeveloperSwitches.experimental(SpeedFlags.OFF) }

    /** \u539f\u300c\u901f\u5ea6\u300d\u4e0b\u7684\u5f00\u5173,\u6bcf\u4e2a\u53ea\u5728\u4e00\u7ec4\u91cc\u51fa\u73b0\u4e00\u6b21,id \u4e0d\u91cd\u590d\u3002 */
    @Test
    fun switchesInTwoGroups() {
        assertEquals(
            listOf("adaptive-vision", "inline-screen", "batch-steps", "deep-links", "light-steps"),
            speed.map { it.id },
        )
        assertEquals(listOf("replay", "parallel-tasks", "structured-compaction", "tables-at-birth"), experimental.map { it.id })
        assertEquals(9, (speed + experimental).map { it.id }.toSet().size)
    }

    /** \u62e8\u52a8\u4e00\u4e2a\u5f00\u5173\u53ea\u6539\u5b83\u81ea\u5df1\u90a3\u4e00\u9879,\u5176\u4f59\u4fdd\u6301\u539f\u503c\u3002 */
    @Test
    fun toggleChangesOnlyItsOwnFlag() {
        val base = SpeedFlags(replay = true, deepLinks = true)
        (DeveloperSwitches.speed(base) + DeveloperSwitches.experimental(base)).forEach { sw ->
            val after = sw.change(!sw.checked)
            val changed = listOf(
                base.adaptiveVision != after.adaptiveVision, base.inlineScreen != after.inlineScreen,
                base.batchSteps != after.batchSteps, base.deepLinks != after.deepLinks, base.lightSteps != after.lightSteps,
                base.replay != after.replay, base.parallelTasks != after.parallelTasks,
                base.structuredCompaction != after.structuredCompaction, base.tablesAtBirth != after.tablesAtBirth,
            )
            assertEquals("${sw.id} should change exactly one flag", 1, changed.count { it })
        }
    }

    @Test
    fun checkedFollowsFlags() {
        assertTrue(DeveloperSwitches.experimental(SpeedFlags(replay = true)).first { it.id == "replay" }.checked)
        assertFalse(DeveloperSwitches.experimental(SpeedFlags.OFF).any { it.checked })
        assertFalse(DeveloperSwitches.speed(SpeedFlags.OFF).any { it.checked })
    }
}
