package com.orbit.assistant.media

import com.orbit.assistant.runAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.orbit.assistant.cap.phone.a11y.DeviceSupport
import com.orbit.assistant.cap.phone.a11y.DeviceSupport.SETTINGS
import com.orbit.assistant.core.model.Capabilities
import com.orbit.assistant.core.model.ChatModel
import com.orbit.assistant.core.model.Message
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.StopReason
import com.orbit.assistant.core.model.ToolSpec
import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import com.orbit.assistant.core.tool.ToolDispatcher
import com.orbit.assistant.core.screen.vision.VisionService
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.roundToInt
import com.orbit.assistant.core.assembly.toolDispatcher

/**
 * phone_find_visually \u5728 Agent \u865a\u62df\u5c4f\u4e0a\u53ea\u8bfb\u6d4f\u89c8\u7cfb\u7edf\u8bbe\u7f6e(\u9700\u8981\u5185\u7f6e\u52a9\u624b\u4e0e\u65e0\u969c\u788d\u670d\u52a1)\u3002
 * \u6ca1\u6709\u771f\u7684\u770b\u56fe\u6a21\u578b:\u89c6\u89c9\u8def\u5f84\u7528\u811a\u672c\u6a21\u578b,\u6846\u6309\u63a7\u4ef6\u6811\u91cc\u300cWLAN\u300d\u90a3\u4e00\u884c\u7684\u5750\u6807\u7b97\u51fa\u6765\u3002
 */
@RunWith(AndroidJUnit4::class)
class LocateDeviceTest {
    private var agent: DeviceSupport.Agent? = null

    @After
    fun tearDown() {
        agent?.release()
    }

    /** \u4f9d\u6b21\u7ed9\u51fa\u56fa\u5b9a\u56de\u7b54\u7684\u89c6\u89c9\u6a21\u578b\u3002 */
    private class ScriptedVision(vararg answers: String, verified: Boolean = true) : ChatModel {
        override val capabilities = Capabilities(toolCalls = false, vision = true, contextTokens = 32_000, reasoning = false, groundingVerified = verified)
        private val answers = ArrayDeque(answers.toList())
        var asked = 0
        override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>): ModelReply {
            asked++
            return ModelReply(listOf(Part.Text(answers.removeFirst())), StopReason.EndTurn, null)
        }
    }

    private fun DeviceSupport.Agent.snapUntil(test: (ScreenSnapshot) -> Boolean): ScreenSnapshot = runBlocking {
        val end = System.currentTimeMillis() + 5_000
        var s = screen.snapshot()
        while (!test(s) && System.currentTimeMillis() < end) {
            Thread.sleep(200)
            s = screen.snapshot()
        }
        assertTrue("screen never matched: ${s.elements.map { it.name }}", test(s))
        s
    }

    private fun openSettingsHome(): Pair<DeviceSupport.Agent, ScreenSnapshot> {
        val a = DeviceSupport.newAgent().also { agent = it }
        val r = runBlocking { a.screen.openApp(SETTINGS) }
        assertTrue("openApp: $r", r is ActionResult.Ok)
        val home = a.snapUntil { s -> s.elements.any { it.name.trim() == "WLAN" } }
        // \u8fc7\u6e21\u52a8\u753b\u7ed3\u675f,\u4e24\u6b21\u622a\u56fe\u624d\u5bf9\u5f97\u4e0a
        Thread.sleep(1_000)
        return a to home
    }

    private fun ToolDispatcher.run(name: String, args: String): JsonObject =
        runBlocking { runAction(Part.ToolCall("d", name, args)).content }

    private fun JsonObject.s(k: String) = this[k]!!.jsonPrimitive.content

    private fun tapAndExpectWlanPage(a: DeviceSupport.Agent, d: ToolDispatcher, r: JsonObject) {
        val tap = d.run("phone_tap", """{"ref":"${r.s("ref")}","snapshotId":"${r.s("snapshotId")}"}""")
        assertEquals(tap.toString(), "true", tap.s("ok"))
        a.snapUntil { s -> s.elements.any { it.role == "Switch" } }
    }

    @Test
    fun treePathFindsWlan() {
        val (a, _) = openSettingsHome()
        val model = ScriptedVision()
        val d = toolDispatcher(a.screen, vision = VisionService(model, BitmapImageOps))
        val r = d.run("phone_find_visually", """{"target":"WLAN","text":"WLAN"}""")
        assertEquals(r.toString(), "true", r.s("found"))
        assertEquals("elements", r.s("source"))
        assertEquals("\u63a7\u4ef6\u6811\u547d\u4e2d\u4e0d\u95ee\u89c6\u89c9\u6a21\u578b", 0, model.asked)
        tapAndExpectWlanPage(a, d, r)
    }

    @Test
    fun visionPathTapsWlan() {
        val (a, home) = openSettingsHome()
        val row = home.elements.first { it.name.trim() == "WLAN" }.bounds
        // \u8bfb\u5c4f\u7684 0–999 \u6362\u6210\u6a21\u578b\u7528\u7684 0–1000
        val box = row.map { (it * 1000 / 999.0).roundToInt() }
        val model = ScriptedVision("""{"bbox_2d": [${box.joinToString(", ")}], "seen": "WLAN"}""", "\u662f")
        val d = toolDispatcher(a.screen, vision = VisionService(model, BitmapImageOps))
        // \u4e0d\u7ed9 text:\u4e0d\u8d70\u63a7\u4ef6\u6811
        val r = d.run("phone_find_visually", """{"target":"WLAN \u90a3\u4e00\u884c"}""")
        assertEquals(r.toString(), "true", r.s("found"))
        assertEquals("vision", r.s("source"))
        assertEquals(2, model.asked)
        tapAndExpectWlanPage(a, d, r)
    }

    @Test
    fun unverifiedVisionNeedsSecondLook() {
        val (a, home) = openSettingsHome()
        val row = home.elements.first { it.name.trim() == "WLAN" }.bounds
        val box = """{"bbox_2d": [${row.map { (it * 1000 / 999.0).roundToInt() }.joinToString(", ")}], "seen": "WLAN"}"""
        // \u5b9a\u4f4d\u51c6\u5ea6\u6ca1\u9a8c\u8bc1\u8fc7:\u518d\u6846\u4e00\u6b21\u3001\u4e24\u6b21\u590d\u770b\u90fd\u786e\u8ba4\u624d\u4ea4\u51fa\u53bb
        val model = ScriptedVision(box, "\u662f", box, "\u662f", verified = false)
        val d = toolDispatcher(a.screen, vision = VisionService(model, BitmapImageOps))
        val r = d.run("phone_find_visually", """{"target":"WLAN \u90a3\u4e00\u884c"}""")
        assertEquals(r.toString(), "true", r.s("found"))
        assertEquals(4, model.asked)
        tapAndExpectWlanPage(a, d, r)
    }
}
