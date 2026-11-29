package com.orbit.assistant.core.tool

import com.orbit.assistant.core.screen.observation.ObsKind
import com.orbit.assistant.core.model.Author
import com.orbit.assistant.core.agent.HistoryPruner
import com.orbit.assistant.core.agent.visibleReads
import com.orbit.assistant.core.model.Message
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.Role
import com.orbit.assistant.core.screen.vision.JvmTestImageOps
import com.orbit.assistant.core.screen.vision.VisionService
import com.orbit.assistant.core.screen.vision.says
import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.core.screen.uistate.ScreenPort
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import com.orbit.assistant.core.screen.uistate.UiElement
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.orbit.assistant.core.testing.TOOLS
import com.orbit.assistant.core.assembly.toolDispatcher

/** \u6bcf\u6b21\u8bfb\u5c4f\u6362\u4e0b\u4e00\u4efd\u5143\u7d20\u6e05\u5355(\u8bfb\u5b8c\u6700\u540e\u4e00\u4efd\u5c31\u4e00\u76f4\u662f\u5b83);\u540c\u540d\u5143\u7d20\u4f4d\u7f6e\u4e0d\u53d8\u3002 */
private class ListScreen(private vararg val screens: List<String>) : ScreenPort by FakeScreen() {
    val calls = mutableListOf<String>()
    var protectedPage = false
    var changing = false
    var shots = 0
    override suspend fun screenshotPng(): ByteArray { shots++; return byteArrayOf(9, 9) }
    var reads = 0
    var result: ActionResult = ActionResult.Ok(changed = true)
    private fun build(i: Int) = ScreenSnapshot("p${i + 1}", "com.x", screens[minOf(i, screens.size - 1)].mapIndexed { n, name ->
        UiElement("@e${n + 1}", "button", name, 500, 100 + 150 * (name.hashCode().mod(12)), listOf(0, 0, 10, 10), null, true, true, false)
    }, 1080, 2400, protected = protectedPage, changedDuringRead = changing)
    override suspend fun snapshot(): ScreenSnapshot = build(reads++)
    override suspend fun peek(): ScreenSnapshot = build(maxOf(0, reads - 1))
    override suspend fun tapRef(ref: String, snapshotId: String): ActionResult { calls += "tapRef $ref $snapshotId"; return result }
    override suspend fun back(): ActionResult { calls += "back"; return result }
    override suspend fun waitStable(timeoutMs: Long): Boolean { calls += "waitStable $timeoutMs"; return true }
}

class ToolDispatcherDiffTest {
    private fun call(name: String, args: String = "{}") = Part.ToolCall("c1", name, args)
    private fun JsonObject.s(k: String) = this[k]!!.jsonPrimitive.content
    private val ten = (1..10).map { "\u9879$it" }

    @Test fun phoneObserveDoesNotCutOffElementsAfterTwoHundred() = runTest {
        val s = ListScreen((1..240).map { "\u9879\u76ee$it" })
        val o = toolDispatcher(s).execute(call("phone_observe")).content
        assertEquals(240, o["elements"]!!.jsonArray.size)
        assertFalse(o["truncated"]!!.jsonPrimitive.boolean)
    }

    @Test fun tapResultCarriesScreenDiff() = runTest {
        val s = ListScreen(ten, ten.filter { it != "\u98793" } + "\u65b0\u7684")
        val d = toolDispatcher(s, inlineScreen = true)
        val o = d.execute(call("phone_observe")).content
        assertEquals("p1", o.s("snapshotId"))
        val r = d.execute(call("phone_tap", """{"ref":"@e1","snapshotId":"p1"}""")).content
        assertEquals(listOf("tapRef @e1 p1", "waitStable 1500"), s.calls)
        val screen = r["screen"]!!.jsonObject
        assertFalse(screen["full"]!!.jsonPrimitive.boolean)
        assertEquals("p2", screen.s("snapshotId")); assertEquals("p1", screen.s("base"))
        assertEquals(listOf("\u65b0\u7684"), screen["added"]!!.jsonArray.map { it.jsonObject.s("name") })
        val removed = screen["removed"]!!.jsonArray.single().jsonObject
        assertEquals("@e3", removed.s("ref")); assertEquals("\u98793", removed.s("name")); assertEquals("button", removed.s("role"))
        // \u4e0b\u4e00\u4e2a\u52a8\u4f5c\u7684\u7f16\u53f7\u6765\u81ea screen \u91cc\u7684\u8fd9\u4e00\u5c4f
        d.execute(call("phone_tap", """{"ref":"@e11","snapshotId":"p2"}"""))
        assertEquals("tapRef @e10 p2", s.calls[2])
    }

    @Test fun failedActionHasNoScreen() = runTest {
        val s = ListScreen(ten).apply { result = ActionResult.Failed("no_app_open") }
        val d = toolDispatcher(s, inlineScreen = true)
        d.execute(call("phone_observe"))
        val r = d.execute(call("phone_back")).content
        assertEquals("no_app_open", r.s("error")); assertNull(r["screen"])
        assertEquals(1, s.reads)
        // \u8bfb\u5c4f\u7c7b\u5de5\u5177\u4e0d\u5e26 screen
        assertNull(d.execute(call("phone_list_elements")).content["screen"])
    }

    @Test fun sendsFullWhenBaseNotVisible() = runTest {
        val s = ListScreen(ten)
        val d = toolDispatcher(s, inlineScreen = true)
        d.execute(call("phone_observe"))
        val a = d.execute(call("phone_back")).content["screen"]!!.jsonObject
        assertFalse(a["full"]!!.jsonPrimitive.boolean)
        // \u6a21\u578b\u770b\u5f97\u5230\u7684\u8bfb\u5c4f\u91cc\u6ca1\u6709\u4e0a\u4e00\u5c4f(s2):\u53d1\u5168\u91cf
        d.setVisibleObservations(setOf("p1"))
        val b = d.execute(call("phone_back")).content["screen"]!!.jsonObject
        assertTrue(b["full"]!!.jsonPrimitive.boolean)
        assertEquals(10, b["elements"]!!.jsonArray.size)
        // \u4e0a\u4e00\u5c4f(s3,\u5168\u91cf)\u770b\u5f97\u5230:\u53c8\u53d1\u5dee\u5f02
        d.setVisibleObservations(setOf("p3"))
        val c = d.execute(call("phone_back")).content["screen"]!!.jsonObject
        assertFalse(c["full"]!!.jsonPrimitive.boolean)
        assertEquals("p3", c.s("base"))
    }

    @Test fun sendsFullWhenLastFullScreenNotVisible() = runTest {
        // \u5dee\u5f02\u8981\u9760\u6700\u8fd1\u4e00\u6b21\u5168\u91cf\u8bfb\u5c4f\u624d\u770b\u5f97\u61c2:\u5b83\u88ab\u88c1\u6389(\u6216\u6298\u53e0)\u65f6,\u5373\u4f7f\u4e0a\u4e00\u5c4f\u8fd8\u5728\u4e5f\u53d1\u5168\u91cf
        val s = ListScreen(ten)
        val d = toolDispatcher(s, inlineScreen = true)
        d.execute(call("phone_observe"))
        d.execute(call("phone_back"))
        d.setVisibleObservations(setOf("p2"))
        assertTrue(d.execute(call("phone_back")).content["screen"]!!.jsonObject["full"]!!.jsonPrimitive.boolean)
    }

    @Test fun flagOffHasNoScreen() = runTest {
        val s = ListScreen(ten)
        val d = toolDispatcher(s)
        d.execute(call("phone_observe"))
        assertNull(d.execute(call("phone_back")).content["screen"])
        // \u7aef\u53e3\u5728\u52a8\u4f5c\u91cc\u5df2\u7b49\u8fc7\u754c\u9762(\u62a5\u4e86\u53d8\u6ca1\u53d8):\u5224\u6548\u679c\u65f6\u4e0d\u518d\u53e6\u7b49,\u4e5f\u4e0d\u53e6\u505a\u52a8\u4f5c
        assertEquals(listOf("back"), s.calls)
    }

    @Test fun inlineScreenIsRecallableAndRecorded() = runTest {
        val s = ListScreen(ten)
        val d = toolDispatcher(s, visionEnabled = true, recordFrames = true, inlineScreen = true)
        d.execute(call("phone_observe"))
        val r = d.execute(call("phone_back"))
        val id = r.content["screen"]!!.jsonObject.s("screenshotId")
        assertEquals("2", id)
        // \u80fd\u770b\u56fe\u7684\u4e3b\u6a21\u578b:\u52a8\u4f5c\u4e4b\u540e\u8fd9\u4e00\u5c4f\u7684\u753b\u9762\u968f\u7ed3\u679c\u53d1\u51fa,\u548c\u56de\u770b\u662f\u540c\u4e00\u5f20
        assertTrue(r.frame != null); assertTrue(r.image != null); assertEquals(listOf<Int?>(2), r.imageIds)
        assertEquals(10, r.screenElements!!.size)
        val back = d.execute(call("view_past_screens", """{"ids":[$id]}"""))
        assertEquals("true", back.content.s("ok")); assertEquals(1, back.images.size)
    }

    @Test fun inlineScreenFollowsProtectedAndPaymentRules() = runTest {
        val p = ListScreen(ten).apply { protectedPage = true }
        val d = toolDispatcher(p, visionEnabled = true, recordFrames = true, inlineScreen = true)
        val r = d.execute(call("phone_back"))
        assertNull(r.frame); assertEquals(0, p.shots)
        assertEquals("true", r.content["screen"]!!.jsonObject.s("protected"))
        // \u4ed8\u6b3e\u9875\u53ef\u4ee5\u7ed9\u6a21\u578b\u8bfb\u53d6\u3001\u56de\u770b
        val pay = ListScreen(listOf("\u786e\u8ba4\u652f\u4ed8", "¥89.00"))
        val v = toolDispatcher(pay, visionEnabled = true, recordFrames = true, inlineScreen = true)
        val b = v.execute(call("phone_back"))
        assertTrue(b.frame != null)
        assertTrue(v.keepsRecallImages())
    }

    @Test fun noFrameWithoutRecordingOrVision() = runTest {
        val s = ListScreen(ten)
        val r = toolDispatcher(s, inlineScreen = true).execute(call("phone_back"))
        assertNull(r.frame); assertEquals(0, s.shots)
        assertTrue(r.content["screen"]!!.jsonObject.containsKey("screenshotId"))
    }

    @Test fun sendsFullUnlessWholeChainVisible() = runTest {
        // \u771f\u5b9e\u88c1\u526a:\u88c1\u526a\u7ebf\u524d\u7684\u5dee\u5f02 d1\u3001d2 \u88ab\u88c1,\u7ebf\u524d\u6700\u8fd1\u7684\u5168\u91cf c1 \u4fdd\u7559,\u5dee\u5f02\u94fe\u65ad\u4e86;\u4e0b\u4e00\u6b21\u5fc5\u987b\u53d1\u5168\u91cf
        val s = ListScreen(ten)
        val d = toolDispatcher(s, inlineScreen = true)
        val h = mutableListOf(Message(Role.User, listOf(Part.Text("task")), Author.Orbit))
        suspend fun step(id: String, name: String, args: String = "{}"): JsonObject {
            val c = Part.ToolCall(id, name, args)
            val r = d.execute(c).content
            h += Message(Role.Assistant, listOf(c), Author.Orbit); h += Message(Role.Tool, listOf(Part.ToolResult(id, r.toString(), false)), Author.Orbit)
            return r
        }
        step("c1", "phone_observe")
        (1..2).forEach { step("d$it", "phone_back") }
        // \u4e0d\u5e26\u5c4f\u5e55\u7684\u5f80\u8fd4\u628a\u88c1\u526a\u7ebf\u63a8\u8fc7 d2
        (1..4).forEach { step("w$it", "wait", """{"seconds":0.$it}""") }
        val visible = visibleReads(HistoryPruner.prune(h, TOOLS, HistoryPruner.Cut(2)))
        assertTrue("$visible", "p1" in visible && "p2" !in visible && "p3" !in visible)
        d.setVisibleObservations(visible)
        assertTrue(step("d3", "phone_back")["screen"]!!.jsonObject["full"]!!.jsonPrimitive.boolean)
        d.setVisibleObservations(visibleReads(HistoryPruner.prune(h, TOOLS, HistoryPruner.Cut(2))))
        assertFalse(step("d4", "phone_back")["screen"]!!.jsonObject["full"]!!.jsonPrimitive.boolean)
    }

    @Test fun dumpElementsIsDiffBase() = runTest {
        val s = ListScreen(ten)
        val d = toolDispatcher(s, inlineScreen = true)
        d.execute(call("phone_list_elements"))
        val screen = d.execute(call("phone_back")).content["screen"]!!.jsonObject
        assertFalse(screen["full"]!!.jsonPrimitive.boolean); assertEquals("p1", screen.s("base"))
    }

    @Test fun protectedScreenHidesElementsButPaymentScreenShowsThem() = runTest {
        val p = ListScreen(ten)
        val d = toolDispatcher(p, inlineScreen = true)
        d.execute(call("phone_observe"))
        p.protectedPage = true
        val a = d.execute(call("phone_back")).content["screen"]!!.jsonObject
        assertEquals("true", a.s("protected")); assertTrue("hand_to_user" in a.s("hint"))
        assertNull(a["elements"]); assertNull(a["added"])
        p.protectedPage = false
        // \u4e4b\u540e\u4ece\u5168\u91cf\u91cd\u65b0\u5f00\u59cb
        assertTrue(d.execute(call("phone_back")).content["screen"]!!.jsonObject["full"]!!.jsonPrimitive.boolean)
        val pay = toolDispatcher(ListScreen(listOf("\u786e\u8ba4\u652f\u4ed8", "¥89.00")), inlineScreen = true)
        val b = pay.execute(call("phone_back")).content["screen"]!!.jsonObject
        assertEquals("true", b.s("full")); assertTrue(b["elements"]!!.jsonArray.isNotEmpty())
    }

    @Test fun changingScreenCarriesNote() = runTest {
        val s = ListScreen(ten).apply { changing = true }
        val screen = toolDispatcher(s, inlineScreen = true).execute(call("phone_back")).content["screen"]!!.jsonObject
        assertEquals("true", screen.s("screenChangedDuringRead")); assertTrue("Observe again" in screen.s("note"))
    }

    @Test fun evidenceSkipsRepeatedReads() = runTest {
        val s = ListScreen(ten)
        val d = toolDispatcher(s, vision = VisionService(says(), JvmTestImageOps), inlineScreen = true)
        d.execute(call("phone_observe"))
        repeat(5) { d.execute(call("phone_back")) }
        val reads = d.evidence().read(ObsKind.Read, ObsKind.Reply)
        // \u540c\u4e00\u5c4f\u8fde\u8bfb\u4e94\u6b21\u53ea\u8bb0\u4e00\u6761
        assertEquals(1, reads.count { "\u98791" in it })
    }

    @Test fun fullScreenAfterFiveDiffs() = runTest {
        val d = toolDispatcher(ListScreen(ten), inlineScreen = true)
        d.execute(call("phone_observe"))
        fun full(r: ToolExecution) = r.content["screen"]!!.jsonObject["full"]!!.jsonPrimitive.boolean
        repeat(5) { assertFalse(full(d.execute(call("phone_back")))) }
        assertTrue(full(d.execute(call("phone_back"))))
        assertFalse(full(d.execute(call("phone_back"))))
    }
}
