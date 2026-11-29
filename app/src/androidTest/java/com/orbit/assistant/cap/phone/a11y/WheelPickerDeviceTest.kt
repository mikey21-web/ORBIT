package com.orbit.assistant.cap.phone.a11y

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.orbit.assistant.cap.phone.a11y.DeviceSupport.TEST_PACKAGE
import com.orbit.assistant.core.cap.phone.WheelMath
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import com.orbit.assistant.core.screen.uistate.UiElement
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * \u771f\u673a\u6d4b\u8bd5:\u5728 Agent \u865a\u62df\u5c4f\u4e0a\u6253\u5f00 [WheelPickerTestActivity],\u628a\u539f\u7248\u6570\u5b57\u6eda\u8f6e\u4ece 0 \u8f6c\u5230 40,\u4e00\u6b21\u8c03\u7528\u505a\u5b8c\u3002
 * \u300c\u9501\u4f4f\u300d\u90a3\u4e2a\u53ea\u80fd\u8d70\u65e0\u969c\u788d\u6eda\u52a8(\u4e00\u4e0b\u4e00\u683c,\u4ece 0 \u5f80\u56de\u8d70 20 \u683c\u6700\u8fd1);\u8bfb\u5c4f\u65f6\u4e24\u4e2a\u90fd\u6807\u6210\u6eda\u8f6e\u3002
 */
@RunWith(AndroidJUnit4::class)
class WheelPickerDeviceTest {
    private val agent = DeviceSupport.newAgent()
    private val screen get() = agent.screen

    @After
    fun tearDown() = agent.release()

    private fun open(): ScreenSnapshot {
        DeviceSupport.sh("am start --display ${agent.display.displayId} -n $TEST_PACKAGE/${WheelPickerTestActivity::class.java.name}")
        val s = DeviceSupport.pollUntil(8_000) {
            runBlocking { screen.snapshot() }.takeIf { s -> s.elements.count { it.role == "NumberPicker" } == 2 }
        }
        return s ?: error("wheel page never showed: ${runBlocking { screen.snapshot() }.elements.map { "${it.role}:${it.name}" }}")
    }

    /** \u539f\u7248\u6570\u5b57\u6eda\u8f6e\u5728\u8bfb\u5c4f\u91cc\u4e0d\u5e26\u540d\u5b57:\u6309\u4f4d\u7f6e\u8ba4,\u9875\u9762\u4e0a\u5de6\u8fb9\u662f\u300c\u5206\u300d\u3001\u53f3\u8fb9\u662f\u300c\u9501\u4f4f\u300d(\u89c1 [WheelPickerTestActivity])\u3002 */
    private fun ScreenSnapshot.picker(label: String): UiElement {
        val pickers = elements.filter { it.role == "NumberPicker" }.sortedBy { it.centerX }
        check(pickers.size == 2) { "expected 2 NumberPickers, got ${pickers.map { it.centerX }}" }
        return if (label == WheelPickerTestActivity.MINUTES) pickers[0] else pickers[1]
    }

    private fun flatten(n: com.orbit.assistant.core.screen.uistate.UiTreeNode): List<com.orbit.assistant.core.screen.uistate.UiTreeNode> =
        listOf(n) + n.children.flatMap(::flatten)

    /** \u518d\u8ba9\u5de5\u5177\u8c03\u5230\u540c\u4e00\u4e2a\u503c\u4e00\u6b21:\u6eda\u8f6e\u771f\u7684\u5df2\u7ecf\u505c\u5728\u90a3\u91cc,\u5c31\u4e00\u4e0b\u90fd\u4e0d\u7528\u52a8\u3001\u8d77\u70b9\u5c31\u662f\u5b83\u3002 */
    private suspend fun assertStaysAt(label: String, value: String) {
        val s = screen.snapshot()
        val again = screen.setWheel(s.picker(label).ref, s.snapshotId, value)
        assertTrue("$again", again.reached && again.attempts == 0 && WheelMath.matches(again.from, value))
    }

    @Test
    fun wheelsAreMarkedInTheTree() = runBlocking<Unit> {
        val s = open()
        val wheels = s.windows.flatMap { it.nodes }.flatMap(::flatten).filter { it.wheel }
        assertEquals(2, wheels.size)
    }

    @Test
    fun lockedWheelReaches40From0ByStepping() = runBlocking<Unit> {
        val s = open()
        val o = screen.setWheel(s.picker(WheelPickerTestActivity.LOCKED).ref, s.snapshotId, "40")
        assertTrue("$o", o.reached)
        assertEquals("actions", o.method)
        assertEquals("00", o.from)
        assertTrue("$o", WheelMath.matches(o.value, "40"))
        // 0 → 40 \u5f80\u56de\u8d70 20 \u683c\u6700\u8fd1;\u6bcf\u683c\u4e00\u4e0b,\u8bfb\u56de\u4e0d\u53e6\u7b97
        assertTrue("$o", o.attempts in 20..24)
        assertStaysAt(WheelPickerTestActivity.LOCKED, "40")
    }

    @Test
    fun typableWheelReaches40() = runBlocking<Unit> {
        val s = open()
        val o = screen.setWheel(s.picker(WheelPickerTestActivity.MINUTES).ref, s.snapshotId, "40")
        assertTrue("$o", o.reached)
        assertTrue("$o", o.method in setOf("text", "actions"))
        assertStaysAt(WheelPickerTestActivity.MINUTES, "40")
        // \u53e6\u4e00\u4e2a\u6eda\u8f6e\u6ca1\u88ab\u52a8\u8fc7
        assertStaysAt(WheelPickerTestActivity.LOCKED, "0")
    }

    @Test
    fun valueNotOnTheWheelIsReportedNotForced() = runBlocking<Unit> {
        val s = open()
        val o = screen.setWheel(s.picker(WheelPickerTestActivity.LOCKED).ref, s.snapshotId, "75")
        assertTrue("$o", !o.reached)
        assertTrue("$o", o.value != null)
    }
}
