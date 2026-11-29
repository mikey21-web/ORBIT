package com.orbit.assistant.core.tool

import com.orbit.assistant.core.agent.AgentLoop
import com.orbit.assistant.core.agent.FakeModel
import com.orbit.assistant.core.safety.gate.IrreversibleDetector
import com.orbit.assistant.core.safety.gate.classify
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.StopReason
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.run.record.RunSink
import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.core.screen.uistate.ScreenPort
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import com.orbit.assistant.core.screen.uistate.UiElement
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.orbit.assistant.core.assembly.toolDispatcher
import com.orbit.assistant.core.screen.uistate.interfaces

/** \u6bcf\u6b21\u8bfb\u5c4f\u6362\u4e0b\u4e00\u4efd\u5143\u7d20\u6e05\u5355;\u7aef\u53e3\u7f16\u53f7\u6bcf\u5c4f\u4ece @e1 \u8d77,snapshotId \u662f p1\u3001p2…;\u540c\u540d\u5143\u7d20\u4f4d\u7f6e\u4e0d\u53d8\u3002 */
private class ScriptedScreen(private vararg val screens: List<String>) : ScreenPort by FakeScreen() {
    val calls = mutableListOf<String>()
    var reads = 0
    var result: ActionResult = ActionResult.Ok()
    private fun build(i: Int) = ScreenSnapshot("p${i + 1}", "com.x", screens[minOf(i, screens.size - 1)].mapIndexed { n, name ->
        UiElement("@e${n + 1}", "button", name, 500, 100 + 200 * name.hashCode().mod(10), listOf(0, 0, 10, 10), null, true, false, false)
    }, 1080, 2400)
    override suspend fun snapshot(): ScreenSnapshot = build(reads++)
    override suspend fun peek(): ScreenSnapshot = build(maxOf(0, reads - 1))
    override suspend fun tapRef(ref: String, snapshotId: String): ActionResult { calls += "tapRef $ref $snapshotId"; return result }
    override suspend fun typeText(ref: String?, snapshotId: String?, text: String): ActionResult { calls += "type $ref $snapshotId"; return result }
    override suspend fun clearText(ref: String?, snapshotId: String?): ActionResult { calls += "clear $ref $snapshotId"; return result }
}

class ToolDispatcherStableRefTest {
    private fun call(name: String, args: String = "{}") = Part.ToolCall("c1", name, args)
    private fun JsonObject.s(k: String) = this[k]!!.jsonPrimitive.content
    private fun JsonObject.refOf(name: String) =
        this["elements"]!!.jsonArray.map { it.jsonObject }.single { it.s("name") == name }.s("ref")

    @Test fun observeShowsModelRefsAndSnapshotIds() = runTest {
        val s = ScriptedScreen(listOf("\u641c\u7d22", "\u8fd4\u56de"), listOf("\u65b0\u7684", "\u641c\u7d22", "\u8fd4\u56de"))
        val d = toolDispatcher(s, stableRefs = true)
        val a = d.execute(call("phone_observe")).content
        val b = d.execute(call("phone_list_elements")).content
        assertEquals("p1", a.s("snapshotId")); assertEquals("p2", b.s("snapshotId"))
        assertEquals(a.refOf("\u641c\u7d22"), b.refOf("\u641c\u7d22"))
        assertEquals("@e3", b.refOf("\u65b0\u7684"))
    }

    @Test fun tapTranslatesToPortRef() = runTest {
        val s = ScriptedScreen(listOf("\u641c\u7d22", "\u8fd4\u56de"), listOf("\u65b0\u7684", "\u641c\u7d22", "\u8fd4\u56de"))
        val d = toolDispatcher(s, stableRefs = true)
        d.execute(call("phone_observe")); d.execute(call("phone_observe"))
        val r = d.execute(call("phone_tap", """{"ref":"@e2","snapshotId":"p2"}"""))
        // \u6a21\u578b\u7684 @e2(\u8fd4\u56de)\u5728\u7aef\u53e3\u7b2c\u4e8c\u5c4f\u662f @e3
        assertEquals(listOf("tapRef @e3 p2"), s.calls)
        assertEquals("true", r.content.s("ok"))
        assertNull(r.content["relocated"])
        assertNull(r.content["portRef"]) // \u7aef\u53e3\u7f16\u53f7\u4e0d\u7ed9\u6a21\u578b
        assertEquals("@e3", r.record.s("portRef"))
        assertEquals("p2", r.record.s("portSnapshotId"))
        d.execute(call("phone_type_text", """{"ref":"@e1","snapshotId":"p2","text":"x"}"""))
        d.execute(call("phone_clear_text", """{"ref":"@e1","snapshotId":"p2"}"""))
        assertEquals(listOf("tapRef @e3 p2", "type @e2 p2", "clear @e2 p2"), s.calls)
    }

    @Test fun olderSnapshotStillCurrentIsRelocated() = runTest {
        val s = ScriptedScreen(listOf("\u641c\u7d22", "\u8fd4\u56de"), listOf("\u65b0\u7684", "\u641c\u7d22", "\u8fd4\u56de"))
        val d = toolDispatcher(s, stableRefs = true)
        d.execute(call("phone_observe")); d.execute(call("phone_observe"))
        val r = d.execute(call("phone_tap", """{"ref":"@e1","snapshotId":"p1"}"""))
        assertEquals(listOf("tapRef @e2 p2"), s.calls)
        assertEquals("true", r.content.s("relocated"))
    }

    @Test fun staleRefReturnsStaleError() = runTest {
        val s = ScriptedScreen(listOf("\u641c\u7d22", "\u8fd4\u56de"), listOf("\u65b0\u7684"))
        val d = toolDispatcher(s, stableRefs = true)
        d.execute(call("phone_observe")); d.execute(call("phone_observe"))
        for (args in listOf("""{"ref":"@e1","snapshotId":"p1"}""")) {
            val r = d.execute(call("phone_tap", args))
            assertEquals("ref_expired", r.content.s("error"))
            assertTrue("Read the screen again" in r.content.s("message"))
        }
        assertEquals("ref_expired", d.execute(call("phone_type_text", """{"ref":"@e2","snapshotId":"p1","text":"x"}""")).content.s("error"))
        assertTrue(s.calls.isEmpty())
    }

    @Test fun gateSeesModelRefsInTheirSnapshot() = runTest {
        val s = ScriptedScreen(listOf("\u53d1\u9001", "\u8fd4\u56de"), listOf("\u65b0\u7684", "\u53d1\u9001", "\u8fd4\u56de"))
        val d = toolDispatcher(s, stableRefs = true)
        d.execute(call("phone_observe")); d.execute(call("phone_observe"))
        val args = Json.parseToJsonElement("""{"ref":"@e1","snapshotId":"p2"}""").jsonObject
        val snap = d.interfaces.actionTarget(d.declared("phone_tap"), args).aimed
        assertNotNull(snap); assertEquals("p2", snap!!.snapshotId)
        assertEquals("\u53d1\u9001", snap.elements.single { it.ref == "@e1" }.name)
        assertNotNull(IrreversibleDetector.classify("phone_tap", args, snap, d.interfaces.peek()))
        // \u65e7 snapshotId \u4f46\u7f16\u53f7\u4ecd\u5728\u6700\u65b0\u4e00\u5c4f:\u6309\u6700\u65b0\u4e00\u5c4f\u5224(\u771f\u6b63\u70b9\u4e0b\u53bb\u7684\u662f\u6700\u65b0\u4e00\u5c4f\u91cc\u7684\u5b83)
        val old = Json.parseToJsonElement("""{"ref":"@e1","snapshotId":"p1"}""").jsonObject
        assertTrue(d.interfaces.actionTarget(d.declared("phone_tap"), old).aimed!!.elements.any { it.name == "\u65b0\u7684" })
        assertNotNull(IrreversibleDetector.classify("phone_tap", old, d.interfaces.actionTarget(d.declared("phone_tap"), old).aimed, d.interfaces.peek()))
    }

    @Test fun flagOffPassesRefsThrough() = runTest {
        val s = ScriptedScreen(listOf("\u641c\u7d22"))
        val d = toolDispatcher(s)
        assertEquals("p1", d.execute(call("phone_observe")).content.s("snapshotId"))
        val r = d.execute(call("phone_tap", """{"ref":"@e1","snapshotId":"p1"}"""))
        assertEquals(listOf("tapRef @e1 p1"), s.calls)
        assertNull(r.record["portRef"])
        assertNull(r.record["portSnapshotId"])
    }

    @Test fun runRecordKeepsBothRefs() {
        val events = mutableListOf<RunEvent>()
        val sink = object : RunSink {
            override fun event(e: RunEvent) { events += e }
            override fun media(mediaId: Int, png: ByteArray) {}
        }
        fun reply(c: Part.ToolCall) = ModelReply(listOf(c), StopReason.ToolUse, null)
        val m = FakeModel(
            reply(Part.ToolCall("a", "phone_observe", "{}")),
            reply(Part.ToolCall("b", "phone_observe", "{}")),
            reply(Part.ToolCall("c", "phone_tap", """{"ref":"@e2","snapshotId":"p2"}""")),
            com.orbit.assistant.core.testing.answerReply("\u597d\u4e86"),
        )
        val s = ScriptedScreen(listOf("\u641c\u7d22", "\u8fd4\u56de"), listOf("\u65b0\u7684", "\u641c\u7d22", "\u8fd4\u56de"))
        kotlinx.coroutines.runBlocking {
            AgentLoop(m, toolDispatcher(s, stableRefs = true), "BASE", sink = sink).run("\u770b\u770b")
        }
        val tap = events.filterIsInstance<RunEvent.ToolResult>().single { it.tool == "phone_tap" }
        val rec = Json.parseToJsonElement(tap.resultJson).jsonObject
        assertEquals("@e3", rec.s("portRef")); assertEquals("p2", rec.s("portSnapshotId"))
        assertFalse(m.requests.any { msgs -> msgs.any { msg -> msg.parts.any { it is Part.ToolResult && "portRef" in it.content } } })
    }

    @Test fun gateBlockedResultRecordsPortRef() {
        val events = mutableListOf<RunEvent>()
        val sink = object : RunSink {
            override fun event(e: RunEvent) { events += e }
            override fun media(mediaId: Int, png: ByteArray) {}
        }
        fun reply(c: Part.ToolCall) = ModelReply(listOf(c), StopReason.ToolUse, null)
        val m = FakeModel(
            reply(Part.ToolCall("a", "phone_observe", "{}")),
            reply(Part.ToolCall("b", "phone_observe", "{}")),
            reply(Part.ToolCall("c", "phone_tap", """{"ref":"@e1","snapshotId":"p2"}""")),
            com.orbit.assistant.core.testing.answerReply("\u6ca1\u53d1"),
        )
        val s = ScriptedScreen(listOf("\u63d0\u4ea4\u8ba2\u5355", "\u8fd4\u56de"), listOf("\u65b0\u7684", "\u63d0\u4ea4\u8ba2\u5355", "\u8fd4\u56de"))
        kotlinx.coroutines.runBlocking {
            AgentLoop(m, toolDispatcher(s, stableRefs = true), "BASE", sink = sink,
                confirmations = com.orbit.assistant.core.safety.gate.ConfirmationGate()).run("\u770b\u770b")
        }
        assertTrue(s.calls.isEmpty())
        val tap = events.filterIsInstance<RunEvent.ToolResult>().single { it.tool == "phone_tap" }
        val rec = Json.parseToJsonElement(tap.resultJson).jsonObject
        assertEquals("@e2", rec.s("portRef")); assertEquals("p2", rec.s("portSnapshotId"))
    }
}
