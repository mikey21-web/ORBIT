package com.orbit.assistant.settings

import com.orbit.assistant.core.device.shell.BuiltinShellStatus
import com.orbit.assistant.task.PauseState
import com.orbit.assistant.task.ResumeStep
import com.orbit.assistant.task.planResumeSteps
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * \u300c\u6682\u505c Orbit\u300d:\u6301\u4e45\u6807\u8bb0\u662f\u552f\u4e00\u7684\u771f\u76f8\u6765\u6e90,\u5199\u76d8\u6210\u529f\u624d\u7b97\u6570;\u6062\u590d\u6b65\u9aa4\u6309\u771f\u5b9e\u72b6\u6001\u7b97\u3002
 * \u6682\u505c/\u6062\u590d\u672c\u8eab\u8981\u8bfb\u7cfb\u7edf(\u65e0\u969c\u788d\u5217\u8868\u3001\u65e0\u7ebf\u8c03\u8bd5\u5f00\u5173),\u4e0d\u5728 JVM \u5355\u6d4b\u91cc\u8dd1;\u52a9\u624b\u7684\u6295\u5f71\u7531 core \u7684
 * BuiltinShellEnginePauseTest \u8986\u76d6\u3002
 */
class OrbitPauseTest {
    @Test
    fun setWritesToDiskBeforeTheValueChanges() {
        val disk = mutableListOf<Boolean>()
        val pause = OrbitPause(false) { disk += it; true }
        assertTrue(pause.set(true))
        assertTrue(pause.paused())
        assertTrue(pause.state.value)
        assertEquals(listOf(true), disk)
        // \u540c\u4e00\u4e2a\u503c\u4e0d\u518d\u5199\u76d8\u3002
        assertTrue(pause.set(true))
        assertEquals(listOf(true), disk)
    }

    @Test
    fun failedWriteLeavesTheFlagUnchanged() {
        val pause = OrbitPause(false) { false }
        assertFalse(pause.set(true))
        assertFalse(pause.paused())
        val paused = OrbitPause(true) { false }
        assertFalse(paused.set(false))
        assertTrue(paused.paused())
    }

    @Test
    fun restartReadsThePersistedFlag() {
        var disk = false
        OrbitPause(disk) { disk = it; true }.set(true)
        assertTrue(OrbitPause(disk) { disk = it; true }.paused())
    }

    private fun state(
        accessibility: AccessibilityState = AccessibilityState.On,
        wirelessDebugging: Boolean = true,
        helper: BuiltinShellStatus = BuiltinShellStatus.Running,
        helperPaired: Boolean = true,
    ) = PauseState(
        paused = false,
        accessibility = accessibility,
        wirelessDebugging = wirelessDebugging,
        helper = helper,
        helperPaired = helperPaired,
    )

    @Test
    fun everythingBackOnNeedsNoManualStep() {
        assertTrue(planResumeSteps(state()).isEmpty())
    }

    @Test
    fun accessibilityOffNeedsTheSettingsStep() {
        assertEquals(listOf(ResumeStep.OpenAccessibilitySettings), planResumeSteps(state(accessibility = AccessibilityState.Off)))
        // \u670d\u52a1\u5728\u5217\u8868\u91cc\u5374\u6ca1\u5728\u8dd1\u4e5f\u4e00\u6837:\u7528\u6237\u5f97\u53bb\u7cfb\u7edf\u8bbe\u7f6e\u91cc\u4eb2\u624b\u6253\u5f00\u3002
        assertEquals(
            listOf(ResumeStep.OpenAccessibilitySettings),
            planResumeSteps(state(accessibility = AccessibilityState.EnabledNotRunning)),
        )
    }

    @Test
    fun wirelessOffNeedsTheDeveloperOptionsStepOnlyForAPairedHelper() {
        assertEquals(listOf(ResumeStep.OpenWirelessDebuggingPage), planResumeSteps(state(wirelessDebugging = false)))
        // \u7ecf Shizuku \u6216 root \u8d77\u52a9\u624b\u3001\u4ece\u6ca1\u914d\u5bf9\u8fc7\u65e0\u7ebf\u8c03\u8bd5:\u4e0d\u8981\u6c42\u6253\u5f00\u5b83\u3002
        assertTrue(planResumeSteps(state(wirelessDebugging = false, helperPaired = false)).isEmpty())
    }

    @Test
    fun lostPairingNeedsRePairing() {
        assertEquals(
            listOf(ResumeStep.RePairHelper),
            planResumeSteps(state(helper = BuiltinShellStatus.NotPaired, helperPaired = false)),
        )
    }

    @Test
    fun pausedHelperWithSavedPairingNeedsNoRePairing() {
        // \u6682\u505c\u540e\u6062\u590d:\u52a9\u624b\u8fd8\u662f Paused\u3001\u914d\u5bf9\u8fd8\u5728,\u4e0d\u7528\u91cd\u65b0\u914d\u5bf9\u3002
        assertTrue(planResumeSteps(state(helper = BuiltinShellStatus.Paused)).isEmpty())
    }
}
