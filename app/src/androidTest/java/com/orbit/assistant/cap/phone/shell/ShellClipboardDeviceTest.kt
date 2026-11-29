package com.orbit.assistant.cap.phone.shell

import android.os.Looper
import android.os.Process
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.cap.phone.a11y.DeviceSupport.sh
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** \u5728\u771f\u5b9e shell uid \u4e0b\u8c03\u7528\u751f\u4ea7\u4ee3\u7801;\u4e0d\u4f9d\u8d56\u5df2\u8fd0\u884c\u7684\u52a9\u624b\u662f\u5426\u8fd8\u662f\u65e7\u7248\u672c\u3002 */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 31)
class ShellClipboardDeviceTest {
    @Test
    fun shellCanRoundTripChineseClipboardAndRestoreOriginal() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val classpath = listOf(instrumentation.targetContext, instrumentation.context)
            .joinToString(":") { it.applicationInfo.sourceDir }
        // executeShellCommand \u4e0d\u7ecf\u8fc7 shell:\u73af\u5883\u53d8\u91cf\u7528 env \u4f20,\u4e0d\u80fd\u5199 VAR=… \u548c\u91cd\u5b9a\u5411
        val output = sh("env CLASSPATH=$classpath app_process / ${ShellClipboardProbe::class.java.name}")
        assertTrue(output, output.lineSequence().any { it == ShellClipboardProbe.PASSED })
    }
}

/** app_process \u4ece\u88ab\u6d4b APK \u52a0\u8f7d\u751f\u4ea7\u4ee3\u7801,\u4e0d\u4f9d\u8d56\u5df2\u8fd0\u884c\u7684\u52a9\u624b\u662f\u5426\u8fd8\u662f\u65e7\u7248\u672c\u3002 */
object ShellClipboardProbe {
    const val PASSED = "shell-clipboard-passed"

    @JvmStatic
    fun main(args: Array<String>) {
        try {
            check(Process.myUid() == ShellContext.SHELL_UID)
            if (Looper.myLooper() == null) Looper.prepareMainLooper()
            val clipboard = ShellClipboard(ShellContext.create())
            val originalText = clipboard.primaryClip?.getItemAt(0)?.text?.toString()
            val shell = ShellService(ShellContext.SHELL_UID)
            try {
                val text = "Orbit \u4e2d\u6587\u8f93\u5165\u56de\u5f52"
                val result = shell.setClipText(text)
                check(result == ShellService.CLIP_SET) { "setClipText returned $result" }
                check(clipboard.primaryClip?.getItemAt(0)?.text?.toString() == text)
            } finally {
                // \u590d\u7528\u751f\u4ea7\u4ee3\u7801\u7684\u4fdd\u5b58/\u8fd8\u539f,\u4e0d\u8f93\u51fa\u7528\u6237\u526a\u8d34\u677f\u5185\u5bb9\u3002
                shell.restoreClip()
            }
            check(clipboard.primaryClip?.getItemAt(0)?.text?.toString() == originalText)
            println(PASSED)
            System.out.flush()
            // \u4e0d\u8d70 System.exit:\u526a\u8d34\u677f\u670d\u52a1\u7559\u4e0b\u7684\u7ebf\u7a0b\u4f1a\u8ba9\u5b83\u5361\u4f4f\u4e0d\u9000,\u6d4b\u8bd5\u5c31\u4e00\u76f4\u7b49\u7740
            Runtime.getRuntime().halt(0)
        } catch (t: Throwable) {
            t.printStackTrace()
            System.err.flush()
            Runtime.getRuntime().halt(1)
        }
    }
}
