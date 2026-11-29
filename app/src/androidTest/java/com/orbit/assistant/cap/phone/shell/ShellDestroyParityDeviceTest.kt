package com.orbit.assistant.cap.phone.shell

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.IBinder
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.cap.phone.a11y.DeviceSupport
import com.orbit.assistant.cap.phone.a11y.DeviceSupport.SETTINGS
import com.orbit.assistant.cap.phone.a11y.DeviceSupport.pollUntil
import com.orbit.assistant.cap.phone.a11y.DeviceSupport.sh
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * destroy \u5355\u72ec\u4e00\u4e2a\u7c7b:\u5b83\u4f1a\u7ed3\u675f\u5916\u58f3\u8fdb\u7a0b\u3002\u53ea\u9a8c\u6536\u5b83\u81ea\u5df1\u80fd\u7559\u4e0b\u7684\u75d5\u8ff9——\u526a\u8d34\u677f\u8fd8\u539f\u3001\u9759\u97f3\u89e3\u9664\u3001\u865a\u62df\u5c4f\u91ca\u653e\u3001binder \u5931\u6548;
 * \u6536\u5c3e\u65f6\u7b49\u8fde\u63a5\u91cd\u65b0\u62ff\u5230\u4e00\u4e2a\u6d3b\u7684\u65b0\u5916\u58f3(\u8fdb\u7a0b\u6b7b\u540e\u7684\u81ea\u52a8\u6062\u590d),\u540e\u9762\u7684\u6d4b\u8bd5\u7c7b\u624d\u4e0d\u53d7\u5f71\u54cd\u3002
 */
@RunWith(AndroidJUnit4::class)
class ShellDestroyParityDeviceTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var probe: ShellProbe
    private var screen: ParityScreen? = null
    private var dead: IBinder? = null
    private var audioBefore = "default"
    private var clipBefore: String? = null

    @Before
    fun setUp() {
        probe = ShellProbe(context)
        DeviceSupport.shell().restoreClip()
        audioBefore = ParityAudio.mode(SETTINGS)
        clipBefore = ParityClip.text(context)
    }

    @After
    fun tearDown() {
        runCatching { probe.close() }
        // \u5916\u58f3\u5df2\u6b7b\u65f6 releaseDisplay \u4f1a\u629b\u5f02\u5e38,\u8fd9\u91cc\u53ea\u4e3a\u5173\u6389\u672c\u5730\u7684 ImageReader
        runCatching { screen?.close() }
        ParityAudio.set(SETTINGS, audioBefore)
        ParityClip.put(context, clipBefore)
        val old = dead ?: return
        val fresh = pollUntil(RECOVER_MS) {
            runCatching { DeviceSupport.shell() }.getOrNull()?.takeIf { it.asBinder() != old }
        }
        assertNotNull("no live shell came back after destroy", fresh)
        ParityScreen(fresh!!, 720, 1600, 320).close()
    }

    @Test
    fun destroyUndoesEverythingAndEndsTheProcess() {
        val shell = DeviceSupport.shell()
        val s = ParityScreen(shell, 720, 1600, 320).also { screen = it }
        sh("am start --display ${s.id} -f 0x18000000 -n ${ShellProbe.COMPONENT}")
        assertNotNull(probe.await { it.kind == ShellProbe.RESUMED && it.display == s.id })
        val baseline = ParityAudio.mode(SETTINGS)
        assertEquals(true, shell.setAudioMuted(SETTINGS, true))
        assertEquals("ignore", ParityAudio.mode(SETTINGS))
        ParityClip.put(context, "parity-user")
        assertEquals(ShellService.CLIP_SET, shell.setClipText("parity-ours"))

        val binder = shell.asBinder().also { dead = it }
        // \u8fdb\u7a0b\u5728\u56de\u590d\u524d\u5c31\u9000\u51fa,\u8c03\u7528\u65b9\u591a\u534a\u6536\u5230 DeadObjectException;\u6b63\u5e38\u8fd4\u56de\u4e5f\u7b97
        runCatching { shell.destroy() }

        assertNotNull("binder still alive", pollUntil(5_000) { true.takeIf { !binder.isBinderAlive } })
        val dm = context.getSystemService(DisplayManager::class.java)
        assertNotNull("display ${s.id} not released", pollUntil(5_000) { true.takeIf { dm.getDisplay(s.id) == null } })
        assertEquals("audio not unmuted", baseline, ParityAudio.mode(SETTINGS))
        assertEquals("clipboard not restored", "parity-user", ParityClip.text(context))
    }

    private companion object {
        // \u65b0\u540e\u7aef\u7531\u770b\u95e8\u72d7\u62c9\u8d77,\u95f4\u9694\u6bd4\u65e7\u540e\u7aef\u7684\u7acb\u5373\u91cd\u7ed1\u957f
        const val RECOVER_MS = 60_000L
    }
}
