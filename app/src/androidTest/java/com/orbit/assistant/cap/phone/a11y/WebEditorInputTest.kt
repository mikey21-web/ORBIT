package com.orbit.assistant.cap.phone.a11y

import android.app.UiAutomation
import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Bitmap
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.ui.MainActivity
import com.orbit.assistant.a11y.WebEditorTestActivity
import java.io.File
import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import com.orbit.assistant.core.screen.uistate.Verification
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * \u771f\u673a\u6d4b\u8bd5:\u7f51\u9875\u5bcc\u6587\u672c\u7f16\u8f91\u533a\u3002\u65e0\u969c\u788d\u7684 SET_TEXT \u53ea\u6539\u4e86\u7f51\u9875\u91cc\u7684\u6587\u5b57,\u7f16\u8f91\u5668\u6536\u4e0d\u5230 input \u4e8b\u4ef6,
 * App \u4f1a\u4ee5\u4e3a\u6ca1\u8f93\u5165(\u4f8b\u5982\u300c\u5b8c\u6210\u300d\u6309\u94ae\u4e0d\u4eae\u3001\u9000\u51fa\u65f6\u4e0d\u4fdd\u5b58)\u3002\u6253\u5b57\u5fc5\u987b\u8ba9\u7f16\u8f91\u5668\u6536\u5230\u771f\u6b63\u7684\u8f93\u5165\u3002
 */
@RunWith(AndroidJUnit4::class)
class WebEditorInputTest {
    private val agent = DeviceSupport.newAgent()
    private val screen get() = agent.screen

    @After
    fun tearDown() = agent.release()

    private fun snapUntil(timeoutMs: Long = 8_000, test: (ScreenSnapshot) -> Boolean): ScreenSnapshot = runBlocking {
        val end = System.currentTimeMillis() + timeoutMs
        var s = screen.snapshot()
        while (!test(s) && System.currentTimeMillis() < end) {
            Thread.sleep(200)
            s = screen.snapshot()
        }
        assertTrue("screen never matched: ${s.elements.map { it.name }}", test(s))
        s
    }

    private fun status(s: ScreenSnapshot) = s.elements.firstOrNull { it.name.startsWith("inputs=") }?.name

    @Test
    fun typingReachesTheWebEditor() = runBlocking<Unit> {
        DeviceSupport.startTestActivity(agent.display.displayId, WebEditorTestActivity::class.java)
        val s = snapUntil { snap -> snap.elements.any { it.editable } }
        val field = s.elements.first { it.editable }

        val r = screen.typeText(field.ref, s.snapshotId, "\u4f60\u597d Orbit")
        assertTrue("$r", r is ActionResult.Ok)
        assertEquals(Verification.MATCH, (r as ActionResult.Ok).verification)
        val after = snapUntil { snap -> status(snap)?.endsWith("text=\u4f60\u597d Orbit") == true }
        assertTrue(status(after)!!, !status(after)!!.startsWith("inputs=0"))

        // \u518d\u6253\u4e00\u6b21\u662f\u66ff\u6362,\u4e0d\u662f\u63a5\u5728\u540e\u9762
        val again = screen.typeText(after.elements.first { it.editable }.ref, after.snapshotId, "\u7b2c\u4e8c\u6b21")
        assertEquals(Verification.MATCH, (again as ActionResult.Ok).verification)
        val replaced = snapUntil { snap -> status(snap)?.endsWith("text=\u7b2c\u4e8c\u6b21") == true }

        val cleared = screen.clearText(replaced.elements.first { it.editable }.ref, replaced.snapshotId)
        assertTrue("$cleared", cleared is ActionResult.Ok)
        snapUntil { snap -> status(snap)?.endsWith("text=") == true }
    }

    /**
     * \u7528\u6237\u539f\u6765\u590d\u5236\u7684\u5185\u5bb9(\u5e26\u81ea\u5df1\u7684\u6807\u7b7e)\u5728\u6253\u5b57\u540e\u539f\u6837\u8fd8\u56de\u53bb\u3002Orbit \u7684\u754c\u9762\u5f00\u5728\u4e3b\u5c4f\u4e0a,\u8fd9\u6837\u6d4b\u8bd5\u8fdb\u7a0b\u8bfb\u5f97\u5230\u526a\u8d34\u677f;
     * \u8fd8\u539f\u540e\u622a\u4e00\u5f20\u4e3b\u5c4f\u56fe(files/shots/clip-restored.png),\u4eba\u5de5\u786e\u8ba4\u6ca1\u6709\u5f39\u300c\u5df2\u590d\u5236\u300d\u6d6e\u5c42\u3002
     */
    @Test
    fun pastingRestoresTheUsersClipboard() = runBlocking<Unit> {
        val instr = InstrumentationRegistry.getInstrumentation()
        val ctx = instr.targetContext
        ActivityScenario.launch(MainActivity::class.java).use {
            val cm = ctx.getSystemService(ClipboardManager::class.java)
            instr.runOnMainSync { cm.setPrimaryClip(ClipData.newPlainText("user-label", "\u7528\u6237\u539f\u6765\u590d\u5236\u7684 123")) }

            DeviceSupport.startTestActivity(agent.display.displayId, WebEditorTestActivity::class.java)
            val s = snapUntil { snap -> snap.elements.any { it.editable } }
            val r = screen.typeText(s.elements.first { it.editable }.ref, s.snapshotId, "\u7c98\u8d34\u6d4b\u8bd5")
            // \u8fd8\u539f\u521a\u53d1\u751f:\u300c\u5df2\u590d\u5236\u300d\u6d6e\u5c42\u82e5\u4f1a\u5f39,\u6b64\u523b\u5c31\u5728\u4e3b\u5c4f\u4e0a
            val shot = instr.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES).takeScreenshot()
            File(ctx.getExternalFilesDir(null), "shots").mkdirs()
            File(ctx.getExternalFilesDir(null), "shots/clip-restored.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 80, it) }
            assertEquals(Verification.MATCH, (r as ActionResult.Ok).verification)
            snapUntil { snap -> status(snap)?.endsWith("text=\u7c98\u8d34\u6d4b\u8bd5") == true }

            Thread.sleep(1500)
            var clip: ClipData? = null
            instr.runOnMainSync { clip = cm.primaryClip }
            assertEquals("user-label", clip?.description?.label?.toString())
            assertEquals("\u7528\u6237\u539f\u6765\u590d\u5236\u7684 123", clip?.getItemAt(0)?.text?.toString())

        }
    }
}
