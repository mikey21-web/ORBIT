package com.orbit.assistant.cap.phone.display

import android.hardware.display.DisplayManager
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.ParcelFileDescriptor
import android.os.Build
import android.view.Display
import android.view.KeyEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.cap.phone.a11y.DeviceSupport
import com.orbit.assistant.cap.phone.a11y.AndroidScreen
import com.orbit.assistant.shell.IOrbitShell
import com.orbit.assistant.cap.phone.PhoneServices
import com.orbit.assistant.cap.phone.shell.BuiltinShellConnection
import com.orbit.assistant.cap.phone.shell.ShellService
import com.orbit.assistant.task.AppMuter
import com.orbit.assistant.task.AudioMute
import com.orbit.assistant.task.MarkerStore
import com.orbit.assistant.task.PrefsMarker
import com.orbit.assistant.task.ShellAudio
import com.orbit.assistant.core.screen.uistate.ActionResult
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith

/** \u771f\u673a\u6d4b\u8bd5:\u9700\u8981\u5185\u7f6e\u52a9\u624b\u5728\u8fd0\u884c(\u5df2\u914d\u5bf9\u3001\u65e0\u7ebf\u8c03\u8bd5\u5f00\u7740)\u3002 */
@RunWith(AndroidJUnit4::class)
class AgentDisplayTest {
    // \u6574\u4e2a\u6d4b\u8bd5\u7c7b\u5171\u7528\u4e00\u6761\u8fde\u63a5,\u4e0e App \u91cc\u957f\u671f\u6301\u6709\u4e00\u6761\u8fde\u63a5\u7684\u7528\u6cd5\u4e00\u81f4
    companion object {
        private const val SETTINGS = "com.android.settings"
        private const val SHELL_PROCESS = "com.orbit.assistant:helper"
        private lateinit var connection: BuiltinShellConnection

        @BeforeClass
        @JvmStatic
        fun bindShell() {
            val phone = PhoneServices.of(InstrumentationRegistry.getInstrumentation().targetContext)
            connection = BuiltinShellConnection(phone.hub) { phone.shellManager.engine.need() }
            InstrumentationRegistry.getInstrumentation().runOnMainSync { connection.bind() }
            awaitShell()
        }

        @AfterClass
        @JvmStatic
        fun unbindShell() {
            InstrumentationRegistry.getInstrumentation().runOnMainSync { connection.unbind() }
        }

        private fun awaitShell(): IOrbitShell =
            DeviceSupport.awaitShell(connection)
    }

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val shell: IOrbitShell get() = awaitShell()
    private var display: AgentDisplay? = null

    @After
    fun tearDown() {
        display?.release()
    }

    private fun newDisplay() = AgentDisplay(shell, 720, 1600, 320, InstrumentationRegistry.getInstrumentation().targetContext.getSystemService(android.hardware.display.DisplayManager::class.java)).also { display = it }

    @Test
    fun createsVersionAppropriatePublicDisplay() {
        val d = newDisplay()
        val dm = context.getSystemService(DisplayManager::class.java)
        val shown = dm.getDisplay(d.displayId)
        assertNotNull("display ${d.displayId} not visible to the app", shown)
        assertEquals(0, shown.flags and Display.FLAG_PRIVATE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            assertTrue("display is not trusted", shown.flags and displayFlagTrusted() != 0)
        }
    }

    @Test
    fun startsSettingsOnDisplay() {
        val d = newDisplay()
        assertEquals(ShellService.START_OK, shell.startApp(d.displayId, SETTINGS))
        val task = pollUntil(5_000) { shell.topTaskId(d.displayId).takeIf { it != -1 } }
        assertNotNull("no task on display ${d.displayId}", task)
    }

    @Test
    fun startAppRefusesAppVisibleOnMainScreen() {
        val d = newDisplay()
        shellCommand("am start -W -a android.settings.SETTINGS --display 0")
        try {
            val mainTop = pollUntil(5_000) { shell.topTaskId(Display.DEFAULT_DISPLAY).takeIf { it != -1 } }
            assertEquals(ShellService.START_IN_USE_ON_MAIN, shell.startApp(d.displayId, SETTINGS))
            Thread.sleep(1_000)
            assertEquals("main screen top task changed", mainTop, shell.topTaskId(Display.DEFAULT_DISPLAY))
            assertEquals(-1, shell.topTaskId(d.displayId))
        } finally {
            // \u6d4b\u8bd5\u81ea\u5df1\u5728\u4e3b\u5c4f\u6253\u5f00\u7684\u8bbe\u7f6e:\u56de\u684c\u9762\u5e76\u7ed3\u675f\u5b83,\u514d\u5f97\u6536\u5c3e\u52a8\u753b\u671f\u95f4\u4ecd\u7b97\u300c\u4e3b\u5c4f\u53ef\u89c1\u300d\u5f71\u54cd\u540e\u9762\u7684\u7528\u4f8b
            shellCommand("input -d 0 keyevent KEYCODE_HOME")
            shellCommand("am force-stop $SETTINGS")
        }
    }

    @Test
    fun frameArrives() {
        val d = newDisplay()
        shell.startApp(d.displayId, SETTINGS)
        val png = pollUntil(2_000) { d.latestFramePng() }
        assertNotNull(png)
        // PNG \u6587\u4ef6\u5934
        assertEquals(0x89.toByte(), png!![0])
        assertEquals('P'.code.toByte(), png[1])
    }

    @Test
    fun screenshotIsIsolatedFromDifferentMainDisplayContent() {
        shellCommand("am start -W -a android.settings.SETTINGS --display 0")
        try {
            val d = newDisplay()
            val screen = AndroidScreen(DeviceSupport.service(), shell, DeviceSupport.ready(d))
            val testPackage = InstrumentationRegistry.getInstrumentation().context.packageName
            shellCommand("am start -W --display ${d.displayId} -n $testPackage/${RotationTestActivity::class.java.name} --ei orientation ${ActivityInfo.SCREEN_ORIENTATION_PORTRAIT}")
            assertNotNull("settings did not open on main", pollUntil(5_000) {
                shell.topTaskId(Display.DEFAULT_DISPLAY).takeIf { it != -1 }
            })
            val mainState = DeviceSupport.mainScreenState(shell)
            val image = pollUntil(5_000) {
                val png = runBlocking { screen.screenshotPng() } ?: return@pollUntil null
                val bitmap = BitmapFactory.decodeByteArray(png, 0, png.size)
                if (bitmap.width == 720 && bitmap.height == 1600 && uprightCorners(bitmap)) bitmap
                else {
                    bitmap.recycle()
                    null
                }
            }
            assertNotNull("task screenshot did not contain the task display's color markers", image)
            image!!.recycle()
            assertEquals("capturing the task display changed main-screen focus", mainState, DeviceSupport.mainScreenState(shell))
        } finally {
            shellCommand("input -d 0 keyevent KEYCODE_HOME")
            shellCommand("am force-stop $SETTINGS")
        }
    }

    @Test
    fun openingAnotherAppNeverScreenshotsThePreviousAppsFrame() {
        val d = newDisplay()
        val screen = AndroidScreen(DeviceSupport.service(), shell, DeviceSupport.ready(d))
        val testPackage = InstrumentationRegistry.getInstrumentation().context.packageName
        // \u5148\u7559\u4e00\u5f20\u5e26\u56db\u4e2a\u660e\u786e\u8272\u5757\u7684\u65e7\u5e27,\u518d\u901a\u8fc7\u751f\u4ea7\u5165\u53e3\u51b7\u542f\u52a8\u53e6\u4e00\u4e2a App\u3002
        shellCommand("am start -W --display ${d.displayId} -n $testPackage/${RotationTestActivity::class.java.name} --ei orientation ${ActivityInfo.SCREEN_ORIENTATION_PORTRAIT}")
        val previous = pollUntil(5_000) {
            d.latestFramePng()?.takeIf { png ->
                val image = BitmapFactory.decodeByteArray(png, 0, png.size)
                try { uprightCorners(image) } finally { image.recycle() }
            }
        }
        assertNotNull("the previous app's frame never arrived", previous)

        val opened = runBlocking { screen.openApp(SETTINGS, cold = true) }
        assertTrue("openApp: $opened", opened is ActionResult.Ok)
        // \u4e0d\u7b49\u53e6\u4e00\u5e27:\u751f\u4ea7\u5165\u53e3\u8fd4\u56de\u540e,\u7b2c\u4e00\u6b21\u622a\u56fe\u5c31\u4e0d\u80fd\u8fd8\u662f\u542f\u52a8\u524d\u7684\u8272\u5757\u9875\u3002
        val png = runBlocking { screen.screenshotPng() }
        assertNotNull("the newly opened app has no servable frame", png)
        val image = BitmapFactory.decodeByteArray(png, 0, png!!.size)
        try {
            assertFalse("screenshot still contains the previous app's color markers", uprightCorners(image))
        } finally { image.recycle() }
    }

    @Test
    fun framesFlowEmits() = runBlocking {
        val d = newDisplay()
        shell.startApp(d.displayId, SETTINGS)
        val frame = withTimeoutOrNull(2_000) { d.frames.filterNotNull().first() }
        assertNotNull("no preview frame within 2s", frame)
        assertTrue("preview width ${frame!!.width} > 360", frame.width <= 360)    }

    @Test
    fun releaseClearsFrames() = runBlocking {
        val d = newDisplay()
        shell.startApp(d.displayId, SETTINGS)
        withTimeout(2_000) { d.frames.filterNotNull().first() }
        d.release()
        assertEquals(null, d.frames.value)
    }

    @Test
    fun appOrientationUpdatesPreviewScreenshotAndScreenCoordinates() = runBlocking {
        val d = newDisplay()
        val main = context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
        val mainRotation = main.rotation
        val mainState = DeviceSupport.mainScreenState(shell)
        val screen = AndroidScreen(DeviceSupport.service(), shell, DeviceSupport.ready(d))
        val testPackage = InstrumentationRegistry.getInstrumentation().context.packageName
        for (orientation in listOf(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT,
            ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE,
            ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT, ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)) {
            shellCommand("am start -W --display ${d.displayId} -f 0x30000000 " +
                "-n $testPackage/${RotationTestActivity::class.java.name} --ei orientation $orientation")
            val landscape = orientation == ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE ||
                orientation == ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
            val width = if (landscape) 1600 else 720
            val height = if (landscape) 720 else 1600
            val previewWidth = if (landscape) 800 else 360
            val preview = pollUntil(5_000) {
                d.frames.value?.takeIf { it.width == previewWidth && it.height == height * previewWidth / width && uprightCorners(it) }
            }
            assertNotNull("preview did not follow orientation $orientation: logical=${d.width}x${d.height}, " +
                "preview=${d.frames.value?.let { "${it.width}x${it.height}" }}", preview)
            assertEquals(width, d.width)
            assertEquals(height, d.height)
            val snapshot = screen.snapshot()
            assertEquals(width, snapshot.width)
            assertEquals(height, snapshot.height)
            val png = d.latestFramePng()!!
            val image = BitmapFactory.decodeByteArray(png, 0, png.size)
            try {
                assertEquals(width, image.width)
                assertEquals(height, image.height)
                assertTrue("PNG corners for orientation $orientation", uprightCorners(image))
            } finally { image.recycle() }
            assertTrue(shell.injectTap(d.displayId, width * 3 / 4, height * 3 / 4))
            assertNotNull("logical tap missed the bottom-right quadrant", pollUntil(3_000) {
                val image = d.latestFrameBitmap() ?: return@pollUntil null
                try { true.takeIf { nearColor(image.getPixel(width * 3 / 4, height * 3 / 4), Color.CYAN) } }
                finally { image.recycle() }
            })
            assertEquals("main display rotated", mainRotation, main.rotation)
            assertEquals("main screen focus changed", mainState, DeviceSupport.mainScreenState(shell))
        }
    }

    private fun uprightCorners(frame: Bitmap): Boolean =
        nearColor(frame.getPixel(frame.width / 4, frame.height / 4), Color.RED) &&
            nearColor(frame.getPixel(frame.width * 3 / 4, frame.height / 4), Color.GREEN) &&
            nearColor(frame.getPixel(frame.width / 4, frame.height * 3 / 4), Color.BLUE) &&
            nearColor(frame.getPixel(frame.width * 3 / 4, frame.height * 3 / 4), Color.YELLOW)

    private fun normalizedAudioMode(mode: String?): String? = if (mode == "default") "allow" else mode

    // Surface \u5408\u6210\u548c GPU \u8f6c\u5c4f\u53ef\u80fd\u628a\u901a\u9053\u7684 255 \u53d8\u4e3a 254;\u5bb9\u8bb8\u91cf\u5316\u8bef\u5dee,\u4ecd\u4e25\u683c\u533a\u5206\u56db\u4e2a\u8c61\u9650\u3002
    private fun nearColor(actual: Int, expected: Int): Boolean =
        kotlin.math.abs(Color.red(actual) - Color.red(expected)) <= 4 &&
            kotlin.math.abs(Color.green(actual) - Color.green(expected)) <= 4 &&
            kotlin.math.abs(Color.blue(actual) - Color.blue(expected)) <= 4

    @Test
    fun movesTaskBetweenVirtualDisplays() {
        val d = newDisplay()
        shell.startApp(d.displayId, SETTINGS)
        val task = pollUntil(5_000) { shell.topTaskId(d.displayId).takeIf { it != -1 } }!!
        // \u5728\u4e24\u5757\u865a\u62df\u5c4f\u4e4b\u95f4\u632a,\u4e0d\u78b0\u7528\u6237\u7684\u4e3b\u5c4f
        val other = AgentDisplay(shell, 720, 1600, 320, InstrumentationRegistry.getInstrumentation().targetContext.getSystemService(android.hardware.display.DisplayManager::class.java))
        try {
            assertTrue(shell.moveTask(task, other.displayId))
            assertEquals(task, pollUntil(3_000) { shell.topTaskId(other.displayId).takeIf { it == task } })
            assertNotEquals(task, shell.topTaskId(d.displayId))
        } finally {
            other.release()
        }
    }

    @Test
    fun coldStartDoesNotKillAppWithTaskOnAnotherScreen() {
        val d = newDisplay()
        // \u7528\u53e6\u4e00\u5757\u865a\u62df\u5c4f\u4ee3\u8868\u300cOrbit \u5c4f\u4ee5\u5916\u7684\u4efb\u52a1\u300d,\u4e0d\u78b0\u7528\u6237\u7684\u4e3b\u5c4f
        val other = AgentDisplay(shell, 720, 1600, 320, InstrumentationRegistry.getInstrumentation().targetContext.getSystemService(android.hardware.display.DisplayManager::class.java))
        try {
            assertEquals(ShellService.START_OK, shell.startApp(other.displayId, SETTINGS))
            assertNotNull(pollUntil(5_000) { shell.topTaskId(other.displayId).takeIf { it != -1 } })
            val pid = pollUntil(3_000) { shellCommand("pidof $SETTINGS").trim().takeIf { it.isNotEmpty() } }
            assertNotNull(pid)
            // \u53e6\u4e00\u5757\u5c4f\u4e5f\u662f Orbit \u7684\u5c4f(\u4ee3\u8868\u53e6\u4e00\u4e2a\u4efb\u52a1):\u76f4\u63a5\u62d2\u7edd\u3001\u4e0d\u5f3a\u505c,\u8fd4\u56de\u300c\u88ab\u522b\u7684\u4efb\u52a1\u5360\u7528\u300d
            assertEquals(ShellService.START_IN_USE_BY_OTHER, shell.restartApp(d.displayId, SETTINGS))
            assertEquals("settings process was killed", pid, shellCommand("pidof $SETTINGS").trim())
        } finally {
            other.release()
        }
    }

    @Test
    fun injectsInputOnDisplay() {
        val d = newDisplay()
        val mainTop = shell.topTaskId(Display.DEFAULT_DISPLAY)
        shell.startApp(d.displayId, SETTINGS)
        assertNotNull(pollUntil(5_000) { shell.topTaskId(d.displayId).takeIf { it != -1 } })
        val home = stableFrame(d)

        assertTrue(shell.injectTap(d.displayId, 360, 800))
        val afterTap = pollUntil(3_000) { d.latestFramePng()?.takeIf { !it.contentEquals(home) } }
        assertNotNull("tap had no visible effect on the virtual display", afterTap)
        val subPage = stableFrame(d)

        assertTrue(shell.injectKey(d.displayId, KeyEvent.KEYCODE_BACK))
        val afterBack = pollUntil(3_000) { d.latestFramePng()?.takeIf { !it.contentEquals(subPage) } }
        assertNotNull("BACK had no visible effect on the virtual display", afterBack)

        assertEquals("main screen top task changed", mainTop, shell.topTaskId(Display.DEFAULT_DISPLAY))
    }

    @Test
    fun mutesAndRestoresAudio() {
        val before = shell.getAudioMode(SETTINGS)
        assertNotNull(before)
        assertTrue(shell.setAudioMuted(SETTINGS, true))
        assertEquals("ignore", shell.getAudioMode(SETTINGS))
        assertTrue(shell.setAudioMuted(SETTINGS, false))
        assertEquals(normalizedAudioMode(before), normalizedAudioMode(shell.getAudioMode(SETTINGS)))
    }

    @Test
    fun appMuterLeavesAnUnrelatedPackageUntouchedAcrossTasks() {
        val other = DeviceSupport.TEST_PACKAGE
        val targetBefore = shell.getAudioMode(SETTINGS)
        val otherBefore = shell.getAudioMode(other)
        assertNotNull(targetBefore)
        assertNotNull(otherBefore)
        try {
            repeat(2) {
                // \u4e0e\u771f\u5b9e\u4efb\u52a1\u4e00\u81f4:\u6bcf\u4e00\u8f6e\u90fd\u6709\u65b0\u7684 AppMuter\u3001AudioMute \u548c\u72ec\u7acb\u8bb0\u5f55,\u4e0d\u80fd\u8de8\u4efb\u52a1\u590d\u7528\u5185\u5b58\u91cc\u7684 muted \u96c6\u3002
                var values: Map<String, String?>? = null
                val store = object : MarkerStore {
                    override fun load() = values
                    override fun save(v: Map<String, String?>) { values = v }
                    override fun clear() { values = null }
                }
                val audio = AudioMute(ShellAudio(shell), store)
                val muter = AppMuter(audio, enabled = { true }, mutable = { true }, onMainScreen = { _, _ -> false }, failed = {})
                muter.beforeOpen(SETTINGS, null)
                muter.opened(SETTINGS, null)
                assertEquals("target was not muted", "ignore", shell.getAudioMode(SETTINGS))
                assertEquals("unrelated package changed while target was muted", otherBefore, shell.getAudioMode(other))
                assertTrue(audio.restoreAll())
                assertEquals("target was not restored", normalizedAudioMode(targetBefore), normalizedAudioMode(shell.getAudioMode(SETTINGS)))
                assertEquals("unrelated package changed after cleanup", otherBefore, shell.getAudioMode(other))
            }
        } finally {
            if (targetBefore != null) shell.setAudioMode(SETTINGS, targetBefore)
        }
    }

    /** \u6d6e\u5c42\u52a8\u4f5c\u6700\u7ec8\u7ecf\u8fc7\u7684\u771f\u5b9e\u97f3\u9891\u8def\u5f84\uff1a\u6062\u590d\u539f\u503c\uff0c\u800c\u4e14\u672c\u6b21\u4efb\u52a1\u4e0d\u518d\u81ea\u52a8\u9759\u97f3\u3002 */
    @Test
    fun manualUnmuteRestoresRealAudioAndSkipsLaterAutomaticMutes() {
        val prefs = context.getSharedPreferences("manual-unmute-device-test", 0)
        prefs.edit().clear().commit()
        val record = AudioMute(ShellAudio(shell), PrefsMarker(prefs, "audio"))
        val muter = AppMuter(
            record,
            enabled = { true },
            mutable = { it == SETTINGS },
            onMainScreen = { _, _ -> false },
            failed = { error("unexpected audio mute failure for $it") },
        )
        val before = shell.getAudioMode(SETTINGS)
        assertNotNull(before)
        try {
            muter.opened(SETTINGS, null)
            assertEquals("ignore", shell.getAudioMode(SETTINGS))
            assertTrue(muter.unmute(SETTINGS, null))
            assertEquals(normalizedAudioMode(before), normalizedAudioMode(shell.getAudioMode(SETTINGS)))
            muter.opened(SETTINGS, null)
            assertEquals(normalizedAudioMode(before), normalizedAudioMode(shell.getAudioMode(SETTINGS)))
        } finally {
            record.restoreAll()
            shell.setAudioMode(SETTINGS, before)
            prefs.edit().clear().commit()
        }
    }

    /** \u52a9\u624b\u8fdb\u7a0b\u88ab\u6740\u540e,\u770b\u95e8\u72d7\u91cd\u8d77\u52a9\u624b,\u8fde\u63a5\u62ff\u5230\u53ef\u7528\u7684\u65b0\u670d\u52a1\u3002 */
    @Test
    fun reconnectsAfterShellProcessDies() {
        val before = shell
        val pid = shellPid()
        assertNotNull("no $SHELL_PROCESS process", pid)
        shellCommand("kill $pid")
        val after = pollUntil(30_000) {
            connection.shell.value?.takeIf { it.asBinder() != before.asBinder() && it.asBinder().pingBinder() }
        }
        assertNotNull("shell did not come back after its process died", after)
        assertNotEquals(pid, shellPid())
        val d = AgentDisplay(after!!, 720, 1600, 320, InstrumentationRegistry.getInstrumentation().targetContext.getSystemService(android.hardware.display.DisplayManager::class.java)).also { display = it }
        assertTrue(d.displayId >= 0)
    }

    private fun shellPid(): Int? = shellCommand("ps -A -o PID,NAME").lines()
        .map { it.trim().split(Regex("\\s+")) }
        .firstOrNull { it.size == 2 && it[1] == SHELL_PROCESS }
        ?.get(0)?.toIntOrNull()

    private fun shellCommand(cmd: String): String {
        return DeviceSupport.sh(cmd)
    }

    /** \u7b49\u753b\u9762\u9759\u6b62(\u76f8\u9694 500ms \u7684\u4e24\u5e27\u4e00\u6837),\u8fd4\u56de\u8be5\u5e27\u3002 */
    private fun stableFrame(d: AgentDisplay): ByteArray {
        var last = pollUntil(2_000) { d.latestFramePng() }!!
        repeat(10) {
            Thread.sleep(500)
            val now = d.latestFramePng()!!
            if (now.contentEquals(last)) return now
            last = now
        }
        return last
    }

    // Display.FLAG_TRUSTED \u662f\u9690\u85cf\u5e38\u91cf(1 shl 7),\u53cd\u5c04\u53d6\u4e0d\u5230\u65f6\u7528\u5176\u6570\u503c
    private fun displayFlagTrusted(): Int =
        runCatching { Display::class.java.getField("FLAG_TRUSTED").getInt(null) }.getOrDefault(1 shl 7)

    private fun <T : Any> pollUntil(timeoutMs: Long, block: () -> T?): T? {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            block()?.let { return it }
            Thread.sleep(50)
        }
        return block()
    }
}
