package com.orbit.assistant.cap.phone.shell

import android.content.Context
import android.os.Bundle
import android.view.Display
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.cap.phone.a11y.AppCopyReader
import com.orbit.assistant.cap.phone.a11y.DeviceSupport
import com.orbit.assistant.cap.phone.a11y.DeviceSupport.TEST_PACKAGE
import com.orbit.assistant.cap.phone.a11y.DeviceSupport.pollUntil
import com.orbit.assistant.cap.phone.a11y.DeviceSupport.sh
import com.orbit.assistant.shell.IOrbitShell
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * \u4efb\u52a1\u7ed3\u675f\u65f6 Orbit \u5c4f\u4e0a\u7684 App \u600e\u4e48\u529e(IOrbitShell.finishDisplay):\u6ca1\u51fa\u58f0\u7684\u7559\u4e0b,\u632a\u5230\u4e3b\u5c4f\u6700\u540e\u9762\u3001\u4e0d\u5230\u7528\u6237\u773c\u524d;
 * \u4e0b\u6b21\u7ecf\u542f\u52a8\u5165\u53e3\u6253\u5f00\u65f6\u540c\u4e00\u4e2a\u4efb\u52a1\u632a\u56de Orbit \u7684\u5c4f;\u6b63\u5728\u51fa\u58f0\u7684\u3001\u6807\u4e86 close \u7684\u968f\u5c4f\u5173\u6389;\u6807\u4e86 keep \u7684\u51fa\u58f0\u4e5f\u7559\u4e0b\u3002
 * \u9700\u8981\u5916\u58f3\u5df2\u8fde\u4e0a\u3002\u7528\u6237\u7684\u4e3b\u5c4f\u4e0d\u8be5\u6709\u4efb\u4f55\u53d8\u5316(\u7126\u70b9\u3001\u7126\u70b9\u7a97\u53e3\u90fd\u4e0d\u53d8,\u7559\u4e0b\u7684\u4efb\u52a1\u770b\u4e0d\u89c1)\u3002
 */
@RunWith(AndroidJUnit4::class)
class AppsAfterTaskDeviceTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val shell: IOrbitShell get() = DeviceSupport.shell()
    private val screens = mutableListOf<ParityScreen>()
    private lateinit var probe: ShellProbe

    @Before fun setUp() { probe = ShellProbe(context) }

    @After fun tearDown() {
        screens.forEach { runCatching { it.close() } }
        // \u7559\u5728\u4e3b\u5c4f\u540e\u9762\u7684\u63a2\u9488\u4efb\u52a1:\u632a\u56de\u4e00\u5757\u65b0\u5c4f\u518d\u968f\u5c4f\u5173\u6389(\u5c31\u662f\u4e0b\u6b21\u6253\u5f00\u7684\u90a3\u6761\u8def)
        runCatching { ParityScreen(shell, 720, 1600, 320).use { s -> shell.startApp(s.id, TEST_PACKAGE); Thread.sleep(500) } }
        runCatching { probe.close() }
    }

    private fun newScreen() = ParityScreen(shell, 720, 1600, 320).also { screens += it }

    /** \u4e3b\u5c4f\u6b64\u523b\u7684\u7126\u70b9(\u6700\u4e0a\u5c42\u7126\u70b9\u5c4f\u3001\u7126\u70b9\u7a97\u53e3\u3001\u7126\u70b9 Activity),\u4e0d\u542b\u300c\u6700\u4e0a\u9762\u7684\u4efb\u52a1\u300d:\u6709\u7684\u7cfb\u7edf\u6309\u6700\u8fd1\u4f7f\u7528\u6392\u4efb\u52a1\u3002 */
    private fun mainFocus(): String = DeviceSupport.mainScreenState(shell).substringBefore(" topTask=")

    private fun Bundle.kept() = getStringArray(AppsAfterTask.KEY_KEPT)?.toList().orEmpty()
    private fun Bundle.closed() = getStringArray(AppsAfterTask.KEY_CLOSED)?.toList().orEmpty()

    private fun probeOn(displayId: Int, component: String): Int {
        sh("am start --display $displayId -f 0x18000000 -n $component")
        return (probe.await { it.kind == ShellProbe.RESUMED && it.display == displayId }
            ?: error("probe did not come up on display $displayId: ${probe.all()}")).task
    }

    @Test fun quietAppStaysBehindOnMainAndReopenBringsTheSameTaskBack() {
        val s = newScreen()
        assertEquals(ShellService.START_OK, shell.startApp(s.id, TEST_PACKAGE))
        val task = probe.await { it.kind == ShellProbe.RESUMED && it.display == s.id }?.task ?: error("probe did not come up: ${probe.all()}")
        val before = mainFocus()

        val result = shell.finishDisplay(s.id, emptyArray(), emptyArray())
        assertNotNull(result)
        val note = result!!.getString(AppsAfterTask.KEY_NOTE)
        if (note?.contains(AppsAfterTask.NOTE_MOVE_UNSUPPORTED) == true) {
            // \u8fd9\u53f0\u7cfb\u7edf\u632a\u4e0d\u4e86:\u7167\u65e7\u968f\u5c4f\u5173\u6389
            assertEquals(listOf("$TEST_PACKAGE:${AppsAfterTask.Why.MoveUnsupported.wire}"), result.closed())
            assertNotNull(pollUntil(5_000) { true.takeIf { shell.displayOfTask(task) == -1 } })
            return
        }
        assertEquals("note=$note closed=${result.closed()}", listOf(TEST_PACKAGE), result.kept())
        assertEquals(Display.DEFAULT_DISPLAY, pollUntil(5_000) { shell.displayOfTask(task).takeIf { it == Display.DEFAULT_DISPLAY } })
        // \u4e0d\u5230\u7528\u6237\u773c\u524d:\u770b\u4e0d\u89c1\u3001\u7126\u70b9\u6ca1\u53d8
        assertFalse("kept task is visible on the main screen", shell.visibleOnMainScreen(TEST_PACKAGE, AppCopyReader.myUser))
        assertEquals("main screen focus changed", before, mainFocus())
        // \u5728\u6700\u8fd1\u4efb\u52a1\u91cc:\u7cfb\u7edf\u7684\u4efb\u52a1\u5217\u8868\u91cc\u8fd8\u6709\u5b83
        // \u6700\u8fd1\u4efb\u52a1\u7684\u8bb0\u5f55\u91cc\u6bcf\u4e2a\u4efb\u52a1\u5199\u6210 Task{… #<\u7f16\u53f7> …}
        assertTrue("kept task is gone from recents", Regex("#$task\\b").containsMatchIn(sh("dumpsys activity recents")))

        // \u4e0b\u6b21\u6253\u5f00:\u540c\u4e00\u4e2a\u4efb\u52a1\u632a\u56de Orbit \u7684\u65b0\u5c4f
        val s2 = newScreen()
        probe.clear()
        assertEquals(ShellService.START_OK, shell.startApp(s2.id, TEST_PACKAGE))
        assertEquals(s2.id, pollUntil(5_000) { shell.displayOfTask(task).takeIf { it == s2.id } })
        assertNotNull("probe did not come back on ${s2.id}: ${probe.all()}",
            probe.await { it.kind == ShellProbe.RESUMED && it.display == s2.id && it.task == task })
        assertEquals("main screen focus changed", before, mainFocus())
    }

    @Test fun playingAppIsClosedByDefault() {
        val s = newScreen()
        val task = probeOn(s.id, AUDIO_PROBE)
        // \u64ad\u653e\u5668\u62a5\u5230\u97f3\u9891\u670d\u52a1\u8981\u4e00\u4f1a\u513f
        Thread.sleep(PLAYER_SETTLE_MS)
        val result = shell.finishDisplay(s.id, emptyArray(), emptyArray())!!
        assertEquals("kept=${result.kept()}", listOf("$TEST_PACKAGE:${AppsAfterTask.Why.Playing.wire}"), result.closed())
        assertNotNull("playing task outlived the display", pollUntil(5_000) { true.takeIf { shell.displayOfTask(task) == -1 } })
    }

    @Test fun keepMarkKeepsAPlayingApp() {
        val s = newScreen()
        val task = probeOn(s.id, AUDIO_PROBE)
        Thread.sleep(PLAYER_SETTLE_MS)
        val result = shell.finishDisplay(s.id, arrayOf(TEST_PACKAGE), emptyArray())!!
        if (result.getString(AppsAfterTask.KEY_NOTE)?.contains(AppsAfterTask.NOTE_MOVE_UNSUPPORTED) == true) return
        assertEquals(listOf(TEST_PACKAGE), result.kept())
        assertEquals(Display.DEFAULT_DISPLAY, pollUntil(5_000) { shell.displayOfTask(task).takeIf { it == Display.DEFAULT_DISPLAY } })
        assertFalse(shell.visibleOnMainScreen(TEST_PACKAGE, AppCopyReader.myUser))
    }

    @Test fun closeMarkClosesAQuietApp() {
        val s = newScreen()
        val task = probeOn(s.id, ShellProbe.COMPONENT)
        val result = shell.finishDisplay(s.id, emptyArray(), arrayOf(TEST_PACKAGE))!!
        assertEquals(listOf("$TEST_PACKAGE:${AppsAfterTask.Why.Marked.wire}"), result.closed())
        assertNotNull(pollUntil(5_000) { true.takeIf { shell.displayOfTask(task) == -1 } })
    }

    @Test fun refusesDisplaysItDidNotCreate() {
        assertEquals(null, shell.finishDisplay(Display.DEFAULT_DISPLAY, emptyArray(), emptyArray()))
    }

    private companion object {
        const val AUDIO_PROBE = "com.orbit.assistant.test/com.orbit.assistant.shell.AudioProbeActivity"
        const val PLAYER_SETTLE_MS = 1_000L
    }
}
