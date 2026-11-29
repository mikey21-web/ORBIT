package com.orbit.assistant.core.action

import com.orbit.assistant.core.assembly.toolDispatcher
import com.orbit.assistant.core.cap.web.FakeWebPort
import com.orbit.assistant.core.safety.gate.ConfirmationGate
import com.orbit.assistant.core.safety.guard.OperationGuards
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.run.record.RunSink
import com.orbit.assistant.core.safety.gate.IrrevAction
import com.orbit.assistant.core.testing.button
import com.orbit.assistant.core.testing.field
import com.orbit.assistant.core.tool.FakeScreen
import com.orbit.assistant.core.tool.execute
import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.core.screen.uistate.PageDialog
import com.orbit.assistant.core.screen.uistate.ScreenPort
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** \u4e00\u5c4f:\u767b\u5f55\u3001\u4e24\u4e2a\u5173\u6ce8\u3001\u5220\u9664\u3001\u4e00\u4e2a\u641c\u7d22\u6846\u548c\u300c\u63d0\u4ea4\u8ba2\u5355\u300d;\u8bb0\u4e0b\u7aef\u53e3\u6536\u5230\u7684\u52a8\u4f5c\u3002 */
private class Shop : ScreenPort by FakeScreen() {
    val calls = mutableListOf<String>()
    private var reads = 0
    private val shown = listOf(
        button("@e1", "\u767b\u5f55", y = 100), button("@e2", "\u5173\u6ce8", y = 300), button("@e3", "\u5173\u6ce8", y = 400),
        button("@e4", "\u5220\u9664", y = 500), field("@e5", "\u641c\u7d22\u5546\u54c1", y = 700).copy(placeholder = "\u641c\u7d22\u5546\u54c1"),
        button("@e6", "\u63d0\u4ea4\u8ba2\u5355", y = 900),
    )
    override suspend fun snapshot() = ScreenSnapshot("s${++reads}", "com.shop", shown, 1080, 2400)
    override suspend fun peek() = ScreenSnapshot("peek", "com.shop", shown, 1080, 2400)
    override suspend fun tapRef(ref: String, snapshotId: String) = ActionResult.Ok(changed = true).also { calls += "tap $ref" }
    override suspend fun doubleTapRef(ref: String, snapshotId: String) = ActionResult.Ok(changed = true).also { calls += "double $ref" }
    override suspend fun typeText(ref: String?, snapshotId: String?, text: String) = ActionResult.Ok(changed = true).also { calls += "type $ref $text" }
}

/** \u6309\u63cf\u8ff0\u6307\u76ee\u6807:\u5148\u5728\u6b64\u523b\u90a3\u4e00\u5c4f\u91cc\u6362\u6210\u7f16\u53f7,\u4e4b\u540e\u5224\u5b9a\u3001\u5ba1\u6279\u3001\u6267\u884c\u548c\u6309\u7f16\u53f7\u7684\u4e00\u6837;\u5bf9\u4e0d\u4e0a\u5c31\u4e0d\u505a\u3002 */
class DescribedActionsTest {
    private val sink = object : RunSink { override fun event(e: com.orbit.assistant.core.run.record.RunEvent) {} }

    private fun executor(tools: com.orbit.assistant.core.tool.ToolDispatcher) =
        ActionExecutor(tools, OperationGuards(), ConfirmationGate(), gate = {}, recorder = ActionRecorder(sink))

    private suspend fun run(e: ActionExecutor, tool: String, args: String): ActionOutcome = e.run(Part.ToolCall("c", tool, args), Origin.Model(1))

    private fun content(o: ActionOutcome): JsonObject = (o as ActionOutcome.Ran).content

    @Test fun uniqueDescriptionActsOnThatElement() = runTest {
        val screen = Shop()
        val e = executor(toolDispatcher(screen))
        val o = run(e, "phone_tap", """{"element":"\u767b\u5f55"}""")
        assertEquals("$o", JsonPrimitive(true), content(o)["ok"])
        assertEquals(listOf("tap @e1"), screen.calls)
        run(e, "phone_type_text", """{"element":"\u641c\u7d22","text":"\u8033\u673a"}""")
        assertEquals("tap @e1|type @e5 \u8033\u673a", screen.calls.joinToString("|"))
    }

    @Test fun ambiguousDescriptionListsCandidatesAndDoesNothing() = runTest {
        val screen = Shop()
        val o = run(executor(toolDispatcher(screen)), "phone_tap", """{"element":"\u5173\u6ce8"}""")
        val c = content(o)
        assertEquals(JsonPrimitive("element_ambiguous"), c["error"])
        val message = (c["message"] as JsonPrimitive).content
        assertTrue(message, "2 elements" in message && "@e2" in message && "@e3" in message && "near \u300c" in message && "at [" in message)
        assertTrue(screen.calls.isEmpty())
    }

    @Test fun missingDescriptionSuggestsObserving() = runTest {
        val screen = Shop()
        val c = content(run(executor(toolDispatcher(screen)), "phone_tap", """{"element":"\u8d2d\u7269\u8f66"}"""))
        assertEquals(JsonPrimitive("element_not_found"), c["error"])
        assertTrue("phone_observe" in (c["message"] as JsonPrimitive).content)
        assertTrue(screen.calls.isEmpty())
    }

    @Test fun describedTargetGoesThroughTheSameApproval() = runTest {
        val screen = Shop()
        val o = run(executor(toolDispatcher(screen)), "phone_tap", """{"element":"\u63d0\u4ea4\u8ba2\u5355"}""")
        o as ActionOutcome.Refused
        assertEquals("confirmation_required", o.code)
        assertEquals(IrrevAction.order, o.hit?.action)
        assertTrue(screen.calls.isEmpty())
        // \u5220\u9664\u4e0d\u82b1\u94b1:\u6309\u63cf\u8ff0\u627e\u5230\u5c31\u505a
        assertTrue(run(executor(toolDispatcher(screen)), "phone_tap", """{"element":"\u5220\u9664"}""") is ActionOutcome.Ran)
        assertEquals(listOf("tap @e4"), screen.calls)
    }

    @Test fun descriptionWithARefIsRejected() = runTest {
        val screen = Shop()
        val c = content(run(executor(toolDispatcher(screen)), "phone_tap", """{"element":"\u767b\u5f55","ref":"@e1","snapshotId":"s1"}"""))
        assertEquals(JsonPrimitive("invalid_arguments"), c["error"])
        assertTrue(screen.calls.isEmpty())
    }

    @Test fun partialMatchSaysWhatItResolvedTo() = runTest {
        val screen = Shop()
        val c = content(run(executor(toolDispatcher(screen)), "phone_tap", """{"element":"\u767b"}"""))
        assertEquals(JsonPrimitive(true), c["ok"])
        assertEquals(JsonPrimitive("\u767b"), c["resolvedFrom"])
        assertEquals(JsonPrimitive("\u767b\u5f55"), c["matched"])
        val exact = content(run(executor(toolDispatcher(Shop())), "phone_tap", """{"element":"\u767b\u5f55"}"""))
        assertTrue("resolvedFrom" !in exact)
    }

    @Test fun roleWithoutElementIsRejected() = runTest {
        val screen = Shop()
        val c = content(run(executor(toolDispatcher(screen)), "phone_tap", """{"role":"button","x":1,"y":1}"""))
        assertEquals(JsonPrimitive("invalid_arguments"), c["error"])
        assertTrue(screen.calls.isEmpty())
    }

    @Test fun describedTapWithAnOpenPageDialogIsRefused() = runTest {
        val web = FakeWebPort().apply { dialog = PageDialog(PageDialog.ALERT, "\u5df2\u4fdd\u5b58") }
        val c = content(run(executor(toolDispatcher(FakeScreen(), web = web)), "web_tap", """{"element":"\u641c\u7d22"}"""))
        assertEquals(JsonPrimitive("dialog_open"), c["error"])
        assertTrue(web.calls.none { it.startsWith("tap") })
    }

    @Test fun acceptingAnEmptyLeavePageDialogIsNotGated() = runTest {
        val web = FakeWebPort().apply { dialog = PageDialog(PageDialog.BEFORE_UNLOAD, "") }
        val o = run(executor(toolDispatcher(FakeScreen(), web = web)), "web_interact", """{"action":"dialog","answer":"accept"}""")
        assertTrue("$o", o is ActionOutcome.Ran)
        assertTrue(web.calls.toString(), "dialog true -" in web.calls)
    }

    @Test fun doubleTap() = runTest {
        val screen = Shop()
        run(executor(toolDispatcher(screen)), "phone_tap", """{"element":"\u767b\u5f55","clicks":2}""")
        assertEquals(listOf("double @e1"), screen.calls)
    }

    @Test fun webDescriptionAndDoubleTapUseTheSameShape() = runTest {
        val web = FakeWebPort()
        val e = executor(toolDispatcher(FakeScreen(), web = web))
        run(e, "web_tap", """{"element":"\u641c\u7d22","role":"button","clicks":2}""")
        assertTrue(web.calls.toString(), web.calls.any { it.startsWith("doubleTapRef @e1 ") })
    }

    @Test fun mirroredVerbsKeepTheSameArguments() {
        val specs = toolDispatcher(FakeScreen(), web = FakeWebPort()).definitions().associateBy { it.name }
        fun props(name: String) = (Json.parseToJsonElement(specs.getValue(name).parametersJsonSchema) as JsonObject)["properties"] as JsonObject
        for (verb in listOf("tap", "type_text")) {
            val phone = props("phone_$verb"); val web = props("web_$verb")
            assertEquals(verb, phone.keys, web.keys)
            assertTrue(verb, "element" in phone.keys && "role" in phone.keys)
            assertEquals(verb, phone.mapValues { (it.value as JsonObject)["type"] }, web.mapValues { (it.value as JsonObject)["type"] })
        }
        val actions = (props("web_interact")["action"] as JsonObject)["enum"].toString()
        assertTrue(actions, "\"dialog\"" in actions)
    }

    @Test fun pageDialogIsShownAndAnsweredWithoutAskingWhenItSpendsNoMoney() = runTest {
        val web = FakeWebPort().apply { dialog = PageDialog(PageDialog.CONFIRM, "\u786e\u5b9a\u5220\u9664\u8fd9\u6761\u8bb0\u5f55\u5417?") }
        val tools = toolDispatcher(FakeScreen(), web = web)
        val seen = tools.execute(Part.ToolCall("o", "web_observe", "{}")).content
        assertEquals(JsonPrimitive("\u786e\u5b9a\u5220\u9664\u8fd9\u6761\u8bb0\u5f55\u5417?"), (seen["dialog"] as JsonObject)["message"])
        val e = executor(tools)
        val accept = run(e, "web_interact", """{"action":"dialog","answer":"accept"}""")
        assertTrue("$accept", accept is ActionOutcome.Ran)
        assertTrue(web.calls.toString(), "dialog true -" in web.calls)
        val none = content(run(e, "web_interact", """{"action":"dialog","answer":"accept"}"""))
        assertEquals(JsonPrimitive("no_dialog"), none["error"])
    }
}
