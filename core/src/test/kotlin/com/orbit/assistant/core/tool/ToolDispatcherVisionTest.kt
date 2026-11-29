package com.orbit.assistant.core.tool

import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.screen.vision.FRAME_A
import com.orbit.assistant.core.screen.vision.FRAME_B
import com.orbit.assistant.core.screen.vision.JvmTestImageOps
import com.orbit.assistant.core.screen.vision.LocScreen
import com.orbit.assistant.core.screen.vision.VisionService
import com.orbit.assistant.core.screen.vision.says
import com.orbit.assistant.core.screen.vision.uiEl
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.orbit.assistant.core.assembly.toolDispatcher
import com.orbit.assistant.core.screen.uistate.interfaces
import com.orbit.assistant.core.screen.uistate.ScreenDiagnosis

class ToolDispatcherVisionTest {
    private var seq = 0
    private fun call(name: String, args: String = "{}") = Part.ToolCall("v${++seq}", name, args)
    private fun JsonObject.s(k: String) = this[k]!!.jsonPrimitive.content
    private val wlan = uiEl("@e1", "WLAN", listOf(0, 100, 999, 160))

    private fun dispatcher(screen: LocScreen, vararg replies: Any) =
        toolDispatcher(screen, vision = VisionService(says(*replies), JvmTestImageOps))

    private suspend fun ToolDispatcher.locateWlan(): Pair<String, String> {
        val r = execute(call("phone_find_visually", """{"target":"WLAN","text":"WLAN"}""")).content
        assertEquals(r.toString(), "true", r.s("found"))
        return r.s("ref") to r.s("snapshotId")
    }

    private suspend fun ToolDispatcher.tapRef(ref: Pair<String, String>) =
        execute(call("phone_tap", """{"ref":"${ref.first}","snapshotId":"${ref.second}"}""")).content

    @Test fun toolsHiddenWithoutVision() = runTest {
        val plain = toolDispatcher(LocScreen()).definitions().map { it.name }
        assertFalse("phone_find_visually" in plain); assertFalse("phone_describe" in plain)
        assertEquals("unknown_tool", toolDispatcher(LocScreen()).execute(call("phone_find_visually", """{"target":"x"}""")).content.s("error"))
        val withVision = dispatcher(LocScreen()).definitions().map { it.name }
        assertTrue("phone_find_visually" in withVision); assertTrue("phone_describe" in withVision)
        // \u770b\u56fe\u6a21\u578b\u548c\u4e3b\u6a21\u578b\u80fd\u4e0d\u80fd\u770b\u56fe\u662f\u4e24\u56de\u4e8b:screenshot \u4ecd\u53ea\u8ddf\u7740\u4e3b\u6a21\u578b
        assertFalse("phone_screenshot" in withVision)
    }

    @Test fun locateResultShape() = runTest {
        val r = dispatcher(LocScreen(listOf(wlan))).execute(call("phone_find_visually", """{"target":"WLAN","text":"WLAN"}""")).content
        assertEquals("true", r.s("ok")); assertEquals("elements", r.s("source"))
        assertEquals("@v1", r.s("ref")); assertTrue(r.s("snapshotId").startsWith("loc_"))
        assertEquals(listOf(500, 130), listOf(r.s("x").toInt(), r.s("y").toInt()))
        assertEquals(4, r["box"]!!.jsonArray.size)
        val bad = dispatcher(LocScreen()).execute(call("phone_find_visually", """{"target":"x","text":"${"\u5b57".repeat(61)}"}""")).content
        assertEquals("invalid_arguments", bad.s("error"))
        val none = dispatcher(LocScreen(), "null", "null").execute(call("phone_find_visually", """{"target":"\u67d0\u4e2a\u56fe\u6807"}""")).content
        assertEquals("true", none.s("ok")); assertEquals("false", none.s("found")); assertEquals("not_found", none.s("reason"))
    }

    @Test fun tapVRefWorksWhenScreenSame() = runTest {
        val s = LocScreen(listOf(wlan))
        val d = dispatcher(s)
        val r = d.tapRef(d.locateWlan())
        assertEquals(r.toString(), "true", r.s("ok"))
        // \u767b\u8bb0\u7684\u662f 0–999 \u5750\u6807,\u6309\u5c4f\u5e55\u50cf\u7d20\u70b9(M1 \u7684\u5750\u6807\u70b9\u51fb,\u5e26\u52a8\u4f5c\u540e\u6838\u5b9e)
        assertEquals(listOf("540,312"), s.taps)
        assertEquals("true", r.s("changed"))
        assertEquals("WLAN", r.s("located"))
    }

    @Test fun unbackedPointOnAnEmptyTreeIsTappableAndSaysSo() = runTest {
        // \u5b9a\u4f4d\u51c6\u5ea6\u6ca1\u9a8c\u8bc1\u8fc7\u7684\u770b\u56fe\u6a21\u578b,\u6811\u91cc\u4ec0\u4e48\u90fd\u6ca1\u6709:\u70b9\u7167\u6837\u80fd\u70b9,\u7ed3\u679c\u8bf4\u660e\u5b83\u6ca1\u4f50\u8bc1\u3001\u8981\u770b\u6548\u679c
        val model = com.orbit.assistant.core.agent.FakeModel(
            *listOf("""{"bbox_2d":[0,880,1000,940],"seen":"\u8f93\u5165\u6846"}""", "\u662f").map {
                com.orbit.assistant.core.model.ModelReply(listOf(Part.Text(it)), com.orbit.assistant.core.model.StopReason.EndTurn, null)
            }.toTypedArray(), groundingVerified = false)
        val s = LocScreen()
        val d = toolDispatcher(s, vision = VisionService(model, JvmTestImageOps))
        val found = d.execute(call("phone_find_visually", """{"target":"\u5e95\u90e8\u7684\u8f93\u5165\u6846"}""")).content
        assertEquals(found.toString(), "true", found.s("unverified"))
        val r = d.tapRef(found.s("ref") to found.s("snapshotId"))
        assertEquals(r.toString(), "true", r.s("unverifiedPoint"))
        assertTrue(r.s("hint"), com.orbit.assistant.core.prompt.Feedback["located.unverified"] in r.s("hint"))
        assertEquals(1, s.taps.size)
    }

    @Test fun tapVRefStaleWhenScreenChanged() = runTest {
        val s = LocScreen(listOf(wlan))
        val d = dispatcher(s)
        val ref = d.locateWlan()
        s.show(FRAME_B)
        assertEquals("ref_expired", d.tapRef(ref).s("error"))
        s.show(null)
        assertEquals("ref_expired", d.tapRef(ref).s("error"))
        s.show(FRAME_A)
        assertEquals("ref_expired", d.tapRef(ref.first to "loc_other").s("error"))
        assertTrue(s.taps.isEmpty())
        // \u753b\u9762\u53d8\u4e86\u7684 @v \u4e5f\u4e0d\u80fd\u62ff\u6765\u5f80\u90a3\u4e00\u70b9\u4e0a\u6253\u5b57
        s.show(FRAME_B)
        assertEquals("ref_expired", d.execute(call("phone_type_text", """{"text":"a","ref":"${ref.first}","snapshotId":"${ref.second}"}""")).content.s("error"))
        assertTrue(s.taps.isEmpty())
    }

    @Test fun writeClearsRegistry() = runTest {
        val s = LocScreen(listOf(wlan))
        val d = dispatcher(s)
        val ref = d.locateWlan()
        d.execute(call("phone_list_elements"))
        assertEquals("\u8bfb\u5c4f\u4e0d\u6e05\u7a7a", "true", d.tapRef(ref).s("ok"))
        val again = d.locateWlan()
        d.execute(call("phone_back"))
        assertEquals("ref_expired", d.tapRef(again).s("error"))
        assertEquals(listOf("540,312", "phone_back"), s.taps)
    }

    // \u590d\u5ba1\u5c0f\u9879:\u6362\u7b97\u50cf\u7d20\u6309\u6b64\u523b\u7684\u4e00\u5c4f,\u4e0d\u6309\u6a21\u578b\u4e0a\u6b21\u8bfb\u7684
    @Test fun tapVRefUsesFreshScreenSize() = runTest {
        val s = LocScreen(listOf(wlan))
        val d = dispatcher(s)
        val ref = d.locateWlan()
        d.execute(call("phone_list_elements"))
        s.width = 720; s.height = 1600
        assertEquals("true", d.tapRef(ref).s("ok"))
        assertEquals(listOf("360,208"), s.taps)
    }

    @Test fun coordinateTapAfterDescriptionNeedsTarget() = runTest {
        val s = LocScreen(listOf(wlan))
        val d = dispatcher(s, "[\u5c4f\u5e55] \u8bbe\u7f6e")
        d.execute(call("phone_describe", """{"task":"\u6253\u5f00 WLAN","reason":"\u770b\u770b"}"""))
        val r = d.execute(call("phone_tap", """{"x":500,"y":130}""")).content
        assertEquals("invalid_arguments", r.s("error")); assertTrue(r.s("message"), "target" in r.s("message"))
        assertEquals("true", d.execute(call("phone_tap", """{"x":500,"y":130,"target":"WLAN"}""")).content.s("ok"))
        // \u5199\u64cd\u4f5c\u4e4b\u540e\u6062\u590d\u666e\u901a\u7684\u5750\u6807\u70b9\u51fb
        assertEquals("true", d.execute(call("phone_tap", """{"x":500,"y":130}""")).content.s("ok"))
        val vs = Json.parseToJsonElement("""{"x":1,"y":1,"target":"x"}""").jsonObject
        assertFalse(d.interfaces.actionTarget(d.declared("phone_tap"), vs).bySight)
    }

    @Test fun describeReturnsModelText() = runTest {
        val r = dispatcher(LocScreen(), "[\u5c4f\u5e55] \u8bbe\u7f6e\u9996\u9875\n[\u53ef\u4ea4\u4e92\u5143\u7d20]\n- WLAN | \u5217\u8868\u9879 | (500,130)")
            .execute(call("phone_describe", """{"task":"\u6253\u5f00 WLAN","reason":"\u5217\u8868\u91cc\u6ca1\u6709"}""")).content
        assertEquals("true", r.s("ok"))
        assertEquals("[\u5c4f\u5e55] \u8bbe\u7f6e\u9996\u9875\n[\u53ef\u4ea4\u4e92\u5143\u7d20]\n- WLAN | \u5217\u8868\u9879 | (500,130)", r.s("description"))
        assertEquals("invalid_arguments", dispatcher(LocScreen()).execute(call("phone_describe", """{"task":"x"}""")).content.s("error"))
        val prot = dispatcher(LocScreen(secure = true)).execute(call("phone_describe", """{"task":"x","reason":"y"}""")).content
        assertEquals("protected_content", prot.s("error"))
        val empty = dispatcher(LocScreen(emptyList(), null, hasWindow = false)).execute(call("phone_describe", """{"task":"x","reason":"y"}""")).content
        assertEquals("no_app_open", empty.s("error"))
        val broken = dispatcher(LocScreen(), com.orbit.assistant.core.model.ModelError.Network()).execute(call("phone_describe", """{"task":"x","reason":"y"}""")).content
        assertEquals("vision_unavailable", broken.s("error"))
    }

    @Test fun describeRejectsUnavailableCaptureWithoutCallingVision() = runTest {
        val model = says()
        val screen = LocScreen(captureError = ScreenDiagnosis.DISPLAY_CAPTURE_UNAVAILABLE)
        val d = toolDispatcher(screen, vision = VisionService(model, JvmTestImageOps))
        val r = d.execute(call("phone_describe", """{"task":"\u770b\u770b\u753b\u9762","reason":"\u8bfb\u5c4f\u4e3a\u7a7a"}""")).content
        assertEquals(ScreenDiagnosis.DISPLAY_CAPTURE_UNAVAILABLE, r.s("error"))
        assertEquals("false", r.s("recoverable"))
        assertTrue(model.requests.isEmpty())
    }

    @Test fun gateArgsResolveLocatedPoint() = runTest {
        val d = dispatcher(LocScreen(listOf(wlan)))
        val ref = d.locateWlan()
        val args = Json.parseToJsonElement("""{"ref":"${ref.first}","snapshotId":"${ref.second}"}""").jsonObject
        val g = d.interfaces.actionTarget(d.declared("phone_tap"), args).args
        assertEquals(listOf("500", "130", "WLAN", "WLAN"), listOf(g.s("x"), g.s("y"), g.s("target"), g.s("text")))
        assertTrue(d.interfaces.actionTarget(d.declared("phone_tap"), args).bySight)
        // \u522b\u7684\u70b9\u51fb\u3001\u4e0d\u8ba4\u8bc6\u7684 @v \u539f\u6837\u4ea4\u56de
        val e = Json.parseToJsonElement("""{"ref":"@e1","snapshotId":"s"}""").jsonObject
        assertEquals(e, d.interfaces.actionTarget(d.declared("phone_tap"), e).args)
        val gone = Json.parseToJsonElement("""{"ref":"@v9","snapshotId":"loc_x"}""").jsonObject
        assertEquals(gone, d.interfaces.actionTarget(d.declared("phone_tap"), gone).args)
    }
}
