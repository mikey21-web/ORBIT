package com.orbit.assistant.core.tool

import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.core.screen.uistate.ScreenDiagnosis
import com.orbit.assistant.core.screen.uistate.ScreenPort
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import com.orbit.assistant.core.screen.uistate.UiElement
import com.orbit.assistant.core.screen.vision.JvmTestImageOps
import com.orbit.assistant.core.screen.vision.ModelImage
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64
import com.orbit.assistant.core.assembly.toolDispatcher

/** \u4e00\u5c4f\u51e0\u4e2a\u6309\u94ae;[names] \u51b3\u5b9a\u5c4f\u4e0a\u7684\u5b57,\u622a\u56fe\u6309\u6b21\u8ba1\u6570\u3002 */
private class FrameScreen(var names: List<String> = listOf("\u641c\u7d22")) : ScreenPort by FakeScreen() {
    var shots = 0
    var secure = false
    var captureError: String? = null
    var empty = false
    var result: ActionResult = ActionResult.Ok(changed = true)
    val frame: ByteArray = JvmTestImageOps.encode(1224, 2700) { x, _ -> if (x < 600) 40 else 220 }
    private fun read() = ScreenSnapshot("p", if (empty) null else "com.x",
        if (empty) emptyList() else names.mapIndexed { i, n -> UiElement("@e${i + 1}", "button", n, 500, 100, listOf(0, 0, 10, 10),
            if (n.isBlank()) "com.x:id/control_$i" else null, true, false, false) },
        1224, 2700, protected = secure, hasWindow = !empty, captureError = captureError)
    override suspend fun snapshot() = read()
    override suspend fun peek() = read()
    override suspend fun screenshotPng(): ByteArray? {
        if (captureError != null) return null
        shots++
        return frame
    }
    override suspend fun isProtected() = secure
    override suspend fun tapXY(x: Int, y: Int) = result
    override suspend fun back() = result
    override suspend fun openApp(packageName: String, cold: Boolean) = result
}

class ToolDispatcherFrameTest {
    private fun call(name: String, args: String = "{}") = Part.ToolCall("c1", name, args)
    private fun JsonObject.s(k: String) = this[k]!!.jsonPrimitive.content

    @Test fun visionMainGetsFrameAfterSuccessfulAction() = runTest {
        val s = FrameScreen()
        val d = toolDispatcher(s, visionEnabled = true, imageOps = JvmTestImageOps)
        val r = d.execute(call("phone_tap", """{"x":500,"y":500}"""))
        assertEquals(1, r.images.size)
        val id = r.content.s("screenshotId")
        assertEquals(listOf<Int?>(id.toInt()), r.imageIds)
        // \u9644\u7684\u5e27\u767b\u8bb0\u8fdb\u56de\u770b,\u65e7\u56fe\u88ab\u88c1\u6389\u540e\u8fd8\u80fd\u627e\u56de
        val back = d.execute(call("view_past_screens", """{"ids":[$id]}"""))
        assertEquals(1, back.images.size)
        // \u53d1\u7ed9\u6a21\u578b\u65f6\u6309\u7edf\u4e00\u7f16\u7801:JPEG,\u957f\u8fb9 1280
        val part = d.modelImage(r.images.single(), r.imageIds.single())
        assertEquals("image/jpeg", part.mime)
        assertEquals(1280, maxOf(part.width, part.height))
        assertEquals(id.toInt(), part.screenshotId)
        assertEquals(part.width to part.height, JvmTestImageOps.size(Base64.getDecoder().decode(part.pngBase64)))
    }

    // \u52a8\u4f5c\u540e\u9644\u7684\u753b\u9762\u603b\u662f\u8fde\u540c\u540c\u4e00\u65f6\u523b\u3001\u53ef\u64cd\u4f5c\u7684\u5143\u7d20\u8868:\u6309\u91cc\u9762\u7684 ref/snapshotId \u5c31\u80fd\u70b9
    @Test fun frameComesWithTheActionableElementList() = runTest {
        val s = FrameScreen()
        val d = toolDispatcher(s, visionEnabled = true)
        val r = d.execute(call("phone_back"))
        val screen = r.content["screen"] as JsonObject
        assertEquals(r.content.s("screenshotId"), screen.s("screenshotId"))
        val el = screen["elements"]!!.jsonArray.single().jsonObject
        assertEquals("\u641c\u7d22", el.s("name"))
        val tap = d.execute(call("phone_tap", """{"ref":"${el.s("ref")}","snapshotId":"${screen.s("snapshotId")}"}"""))
        assertEquals(tap.content.toString(), "true", tap.content.s("ok"))
        // \u4ed8\u6b3e\u9875\u753b\u9762\u548c\u5143\u7d20\u8868\u90fd\u53ef\u7528
        val pay = FrameScreen(listOf("\u786e\u8ba4\u652f\u4ed8", "¥89.00"))
        val pr = toolDispatcher(pay, visionEnabled = true).execute(call("phone_back"))
        assertEquals(1, pr.images.size); assertTrue(pay.shots > 0)
        assertTrue((pr.content["screen"] as JsonObject)["elements"]!!.jsonArray.isNotEmpty())
    }

    @Test fun screenshotIdUsedAsSnapshotIdGetsAPreciseError() = runTest {
        val d = toolDispatcher(FrameScreen(), visionEnabled = true)
        val shot = d.execute(call("phone_back")).content.s("screenshotId")
        for (sid in listOf("\"$shot\"", shot)) {
            val r = d.execute(call("phone_tap", """{"ref":"@e1","snapshotId":$sid}""")).content
            assertEquals("ref_expired", r.s("error"))
            assertTrue(r.s("message"), "is a screenshotId" in r.s("message") && "screen field" in r.s("message"))
            assertEquals("screenshot_id", r.s("cause"))
        }
    }

    @Test fun retiredRefSaysWhyItExpired() = runTest {
        val d = toolDispatcher(FrameScreen(), inlineScreen = true)
        val sid = d.execute(call("phone_observe")).content.s("snapshotId")
        val r = d.execute(call("phone_tap", """{"ref":"@e99","snapshotId":"$sid"}""")).content
        assertEquals("ref_expired", r.s("error"))
        assertEquals("ref_retired", r.s("cause"))
    }

    @Test fun unknownArgumentSaysWhatIsAllowed() = runTest {
        val r = toolDispatcher(FrameScreen()).execute(call("phone_tap", """{"text":"\u641c\u7d22"}""")).content
        assertEquals("invalid_arguments", r.s("error"))
        assertTrue(r.s("message"), "allowed: ref, snapshotId, x, y" in r.s("message") && "ref and snapshotId from the elements" in r.s("message"))
    }

    @Test fun everyScreenChangingToolAttaches() = runTest {
        val s = FrameScreen()
        val d = toolDispatcher(s, visionEnabled = true)
        for ((name, args) in listOf("phone_back" to "{}", "phone_launch_app" to """{"package":"com.x"}""", "phone_swipe" to """{"startX":1,"startY":1,"endX":9,"endY":9}""")) {
            assertEquals(name, 1, d.execute(call(name, args)).images.size)
        }
        // \u53ea\u8bfb\u7684\u5de5\u5177\u4e0d\u9644
        assertTrue(d.execute(call("phone_list_apps")).images.isEmpty())
    }

    @Test fun textOnlyMainUnchanged() = runTest {
        val s = FrameScreen()
        val r = toolDispatcher(s).execute(call("phone_tap", """{"x":500,"y":500}"""))
        assertTrue(r.images.isEmpty()); assertNull(r.content["screenshotId"]); assertEquals(0, s.shots)
    }

    @Test fun failedActionNoFrame() = runTest {
        val s = FrameScreen().apply { result = ActionResult.Failed("no_app_open") }
        val r = toolDispatcher(s, visionEnabled = true).execute(call("phone_back"))
        assertTrue(r.images.isEmpty()); assertEquals(0, s.shots)
    }

    @Test fun protectedAndEmptyScreensNotAttachedButPaymentScreenIs() = runTest {
        val secure = FrameScreen().apply { this.secure = true }
        assertTrue(toolDispatcher(secure, visionEnabled = true).execute(call("phone_back")).images.isEmpty())
        assertEquals(0, secure.shots)
        val pay = FrameScreen(listOf("\u786e\u8ba4\u652f\u4ed8", "¥89.00"))
        val d = toolDispatcher(pay, visionEnabled = true)
        val r = d.execute(call("phone_back"))
        assertEquals(1, r.images.size); assertTrue(pay.shots > 0); assertTrue(d.keepsRecallImages())
        // \u5c4f\u4e0a\u8fd8\u6ca1\u6709 App:\u6ca1\u4e1c\u897f\u53ef\u622a,\u4e0d\u662f\u9519\u8bef
        val empty = FrameScreen().apply { this.empty = true }
        assertTrue(toolDispatcher(empty, visionEnabled = true).execute(call("phone_back")).images.isEmpty())
    }

    @Test fun captureFailureKeepsElementFallbackAndRejectsBlackImages() = runTest {
        val s = FrameScreen(listOf("\u641c\u7d22", "\u8bbe\u7f6e")).apply { captureError = ScreenDiagnosis.DISPLAY_CAPTURE_UNAVAILABLE }
        val d = toolDispatcher(s, visionEnabled = true, imageOps = JvmTestImageOps)
        val observed = d.execute(call("phone_observe"))
        assertEquals(ScreenDiagnosis.DISPLAY_CAPTURE_UNAVAILABLE, observed.content.s("captureError"))
        assertEquals(2, observed.content["elements"]!!.jsonArray.size)
        assertTrue(observed.images.isEmpty())
        assertNull(observed.content["protected"])
        assertEquals(0, s.shots)

        val screenshot = d.execute(call("phone_screenshot")).content
        assertEquals(ScreenDiagnosis.DISPLAY_CAPTURE_UNAVAILABLE, screenshot.s("error"))
        assertEquals("false", screenshot.s("recoverable"))
        assertTrue(screenshot.s("message").contains("cannot distinguish"))

        val action = d.execute(call("phone_back"))
        assertTrue(action.images.isEmpty())
        assertEquals(ScreenDiagnosis.DISPLAY_CAPTURE_UNAVAILABLE,
            (action.content["screen"] as JsonObject).s("captureError"))
        assertEquals(0, s.shots)
    }

    @Test fun inlineScreenAttachesItsOwnShotOnce() = runTest {
        val s = FrameScreen()
        val d = toolDispatcher(s, visionEnabled = true, inlineScreen = true)
        d.execute(call("phone_observe"))
        val before = s.shots
        val r = d.execute(call("phone_back"))
        // \u5e26\u5c4f\u5e55\u65f6\u7528\u8bfb\u5c4f\u90a3\u4e00\u5f20,\u4e0d\u53e6\u622a
        assertEquals(before + 1, s.shots)
        assertEquals(1, r.images.size)
        val screen = r.content["screen"] as JsonObject
        assertEquals(listOf<Int?>(screen.s("screenshotId").toInt()), r.imageIds)
    }

    @Test fun adaptiveVisionUsesElementsForReadableScreenAndKeepsRecordFrame() = runTest {
        val s = FrameScreen()
        val d = toolDispatcher(s, visionEnabled = true, adaptiveVision = true, recordFrames = true, inlineScreen = true)
        val observed = d.execute(call("phone_observe"))
        assertTrue(observed.images.isEmpty())
        assertEquals(1, s.shots) // \u8fd0\u884c\u8bb0\u5f55\u4ecd\u6709\u753b\u9762\uff0c\u4e0d\u7b49\u4e8e\u53d1\u7ed9\u6a21\u578b
        val action = d.execute(call("phone_back"))
        assertTrue(action.images.isEmpty())
        assertTrue("snapshotId" in action.content["screen"]!!.jsonObject)
        assertEquals(3, s.shots) // \u65b0\u589e\u64cd\u4f5c\u524d\u56de\u653e\u5e27\uff1b\u64cd\u4f5c\u540e\u590d\u7528\u5df2\u6709\u8bb0\u5f55\u5e27\uff0c\u4e0d\u91cd\u590d\u622a\u56fe
        assertTrue(action.playback?.before != null)
        assertTrue(action.playback?.after === action.frame)
        assertEquals(1, d.execute(call("phone_screenshot")).images.size) // \u6a21\u578b\u53d1\u73b0\u6b67\u4e49\u65f6\u4ecd\u53ef\u4e3b\u52a8\u8865\u56fe
    }

    @Test fun adaptiveVisionEscalatesUnreadableControlsButExplicitElementReadStaysTextOnly() = runTest {
        val s = FrameScreen(listOf("", "", "", ""))
        val d = toolDispatcher(s, visionEnabled = true, adaptiveVision = true, inlineScreen = true)
        val elements = d.execute(call("phone_list_elements"))
        assertTrue(elements.images.isEmpty())
        assertEquals(0, s.shots)
        val observed = d.execute(call("phone_observe"))
        assertEquals("unlabeled_controls", observed.content.s("imageReason"))
        assertEquals(1, observed.images.size)
        val action = d.execute(call("phone_back"))
        assertEquals(1, action.images.size)
        assertEquals("unlabeled_controls", action.content["screen"]!!.jsonObject.s("imageReason"))
    }

    @Test fun screenshotToolIsRecallable() = runTest {
        val d = toolDispatcher(FrameScreen(), visionEnabled = true)
        d.execute(call("phone_observe"))
        val r = d.execute(call("phone_screenshot"))
        val id = r.content.s("screenshotId").toInt()
        assertEquals(listOf<Int?>(id), r.imageIds)
        assertEquals(1, d.execute(call("view_past_screens", """{"ids":[$id]}""")).images.size)
    }

    @Test fun noOpsSendsOriginalWithSniffedType() {
        val png = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 13, 10, 26, 10, 0, 0, 0, 13,
            'I'.code.toByte(), 'H'.code.toByte(), 'D'.code.toByte(), 'R'.code.toByte(), 0, 0, 4, 200.toByte(), 0, 0, 10, 140.toByte())
        val p = ModelImage.part(png, null, 3)
        assertEquals("image/png", p.mime)
        assertEquals(1224 to 2700, p.width to p.height)
        assertEquals(3, p.screenshotId)
    }
}
