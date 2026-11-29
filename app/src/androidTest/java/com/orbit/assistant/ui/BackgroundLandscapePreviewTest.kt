package com.orbit.assistant.ui

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.cap.phone.a11y.DeviceSupport
import com.orbit.assistant.cap.phone.display.RotationTestActivity
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import com.orbit.assistant.chat.ui.AgentPip
import com.orbit.assistant.chat.ui.PipUi
import com.orbit.assistant.settings.ui.models.use

/** \u771f\u5b9e\u540e\u53f0 Activity → ImageReader → Task \u9884\u89c8\u5e27 → \u5e94\u7528\u5185\u753b\u4e2d\u753b,\u68c0\u67e5\u6574\u6761\u94fe\u8def\u3002 */
@RunWith(AndroidJUnit4::class)
class BackgroundLandscapePreviewTest {
    @get:Rule val compose = createComposeRule()

    @Test fun landscapeActivityFillsLandscapePip() {
        val agent = DeviceSupport.newAgent()
        try {
            compose.setContent {
                val frame by agent.display.frames.collectAsState()
                AgentPip(PipUi(visible = true, expanded = true), frame, webContent = false, reduceMotion = true,
                    topInset = 0f, bottomInset = 120f, onExpand = {}, onCollapse = {}, onAttention = {})
            }
            val pkg = InstrumentationRegistry.getInstrumentation().context.packageName
            DeviceSupport.sh("am start -W --display ${agent.display.displayId} -n $pkg/${RotationTestActivity::class.java.name} --ei orientation 0")
            // \u8f6c\u5c4f\u65f6\u5bbd\u9ad8\u4f1a\u5148\u53d8,\u50cf\u7d20\u4ecd\u53ef\u80fd\u662f\u65e7\u5e27;\u7b49\u540e\u53f0 Activity \u7684\u56db\u4e2a\u8c61\u9650\u771f\u7684\u753b\u597d\u3002
            compose.waitUntil(10_000) { agent.display.frames.value?.let(::readyFrame) == true }
            compose.waitForIdle()
            compose.waitUntil(5_000) { compose.onAllNodesWithTag("pip-frame", useUnmergedTree = true).fetchSemanticsNodes().size == 1 }
            val captured = compose.onNodeWithTag("pip-frame", useUnmergedTree = true).captureToImage()
            val pixels = captured.toPixelMap()
            assertTrue("portrait preview", pixels.width > pixels.height)
            val red = pixels[pixels.width / 4, pixels.height / 4]
            val green = pixels[pixels.width * 3 / 4, pixels.height / 4]
            val blue = pixels[pixels.width / 4, pixels.height * 3 / 4]
            val yellow = pixels[pixels.width * 3 / 4, pixels.height * 3 / 4]
            assertTrue("top-left missing", red.red > .9f && red.green < .1f)
            assertTrue("top-right missing", green.green > .9f && green.red < .1f)
            assertTrue("bottom-left missing", blue.blue > .9f && blue.red < .1f)
            assertTrue("bottom-right black or cropped", yellow.red > .9f && yellow.green > .9f && yellow.blue < .1f)
            val dir = File(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null), "preview-tests").apply { mkdirs() }
            File(dir, "background-landscape-pip.png").outputStream().use {
                captured.asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        } finally { agent.release() }
    }

    private fun readyFrame(frame: Bitmap): Boolean {
        if (frame.width <= frame.height) return false
        val red = frame.getPixel(frame.width / 4, frame.height / 4)
        val green = frame.getPixel(frame.width * 3 / 4, frame.height / 4)
        val blue = frame.getPixel(frame.width / 4, frame.height * 3 / 4)
        val yellow = frame.getPixel(frame.width * 3 / 4, frame.height * 3 / 4)
        return Color.red(red) > 240 && Color.green(red) < 15 &&
            Color.green(green) > 240 && Color.red(green) < 15 &&
            Color.blue(blue) > 240 && Color.red(blue) < 15 &&
            Color.red(yellow) > 240 && Color.green(yellow) > 240 && Color.blue(yellow) < 15
    }
}
