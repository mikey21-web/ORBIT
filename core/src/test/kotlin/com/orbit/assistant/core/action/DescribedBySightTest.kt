package com.orbit.assistant.core.action

import com.orbit.assistant.core.agent.FakeModel
import com.orbit.assistant.core.assembly.toolDispatcher
import com.orbit.assistant.core.safety.gate.ConfirmationGate
import com.orbit.assistant.core.safety.guard.OperationGuards
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.StopReason
import com.orbit.assistant.core.prompt.Feedback
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.run.record.RunSink
import com.orbit.assistant.core.testing.field
import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.core.screen.uistate.ScreenPort
import com.orbit.assistant.core.screen.uistate.Verification
import com.orbit.assistant.core.screen.vision.JvmTestImageOps
import com.orbit.assistant.core.screen.vision.LocScreen
import com.orbit.assistant.core.screen.vision.VisionService
import com.orbit.assistant.core.screen.vision.uiEl
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** \u6309\u63cf\u8ff0\u6307\u8f93\u5165\u6846,\u800c\u6811\u8bfb\u4e0d\u51fa\u8fd9\u4e00\u5c4f:\u6539\u770b\u56fe\u627e\u8fd9\u4e2a\u6846,\u4e4b\u540e\u548c\u4f20 @vN \u4e00\u6837\u6838\u5bf9\u3001\u5224\u4e0d\u53ef\u9006\u3001\u7c98\u8d34\u6838\u5bf9\u3002 */
class DescribedBySightTest {
    private val sink = object : RunSink { override fun event(e: RunEvent) {} }

    /** \u4e00\u5c4f(\u9ed8\u8ba4\u6811\u91cc\u4ec0\u4e48\u90fd\u6ca1\u6709,\u5373\u6811\u4e0d\u80fd\u7528);\u8bb0\u4e0b\u7aef\u53e3\u6536\u5230\u7684\u6253\u5b57\u3002 */
    private class Blind(inner: LocScreen = LocScreen()) : ScreenPort by inner {
        val calls = mutableListOf<String>()
        override suspend fun typeText(ref: String?, snapshotId: String?, text: String): ActionResult { calls += "type $ref $text"; return ActionResult.Ok(changed = true) }
        override suspend fun typeAt(x: Int, y: Int, text: String): ActionResult {
            calls += "typeAt $x,$y $text"; return ActionResult.Ok(changed = true, verification = Verification.MATCH)
        }
        override suspend fun pressKey(keyCode: Int): ActionResult { calls += "key $keyCode"; return ActionResult.Ok() }
    }

    private fun model(vararg replies: String) = FakeModel(
        *replies.map { ModelReply(listOf(Part.Text(it)), StopReason.EndTurn, null) }.toTypedArray(), groundingVerified = false)

    private fun executor(screen: ScreenPort, vision: FakeModel) = ActionExecutor(
        toolDispatcher(screen, vision = VisionService(vision, JvmTestImageOps)), OperationGuards(), ConfirmationGate(), gate = {},
        recorder = ActionRecorder(sink))

    private suspend fun type(e: ActionExecutor, args: String) = e.run(Part.ToolCall("c", "phone_type_text", args), Origin.Model(1))

    private fun content(o: ActionOutcome): JsonObject = (o as ActionOutcome.Ran).content
    private fun JsonObject.s(k: String) = (this[k] as JsonPrimitive).content

    @Test fun blindScreenFindsTheBoxBySightAndTypesThere() = runTest {
        val screen = Blind()
        val vision = model("""{"bbox_2d":[0,880,800,940],"seen":"\u8f93\u5165\u6846"}""", "\u662f")
        val c = content(type(executor(screen, vision), """{"element":"\u5e95\u90e8\u7684\u6d88\u606f\u8f93\u5165\u6846","text":"\u660e\u5929\u89c1"}"""))
        assertEquals(c.toString(), "true", c.s("ok"))
        // 0–999 \u7684\u6846\u4e2d\u5fc3\u6362\u6210\u50cf\u7d20,\u70b9\u4e00\u4e0b\u518d\u7c98\u8d34
        assertEquals(listOf("typeAt 432,2183 \u660e\u5929\u89c1"), screen.calls)
        assertEquals("true", c.s("foundBySight"))
        assertEquals("\u5e95\u90e8\u7684\u6d88\u606f\u8f93\u5165\u6846", c.s("resolvedFrom"))
        assertEquals("\u8f93\u5165\u6846", c.s("seen"))
        // \u53ea\u9760\u770b\u56fe\u3001\u6ca1\u6709\u4f50\u8bc1:\u7167\u6837\u6807\u51fa\u6765
        assertEquals("true", c.s("unverifiedPoint"))
        assertEquals(2, vision.requests.size)
    }

    @Test fun notSeenIsReportedAndNothingIsTyped() = runTest {
        val screen = Blind()
        val c = content(type(executor(screen, model("null", "null")), """{"element":"\u5e95\u90e8\u7684\u6d88\u606f\u8f93\u5165\u6846","text":"\u660e\u5929\u89c1"}"""))
        assertEquals("element_not_found", c.s("error"))
        assertTrue(c.s("message"), "not_found" in c.s("message") && Feedback["described.not_seen.retry"] in c.s("message"))
        assertTrue(screen.calls.isEmpty())
    }

    @Test fun boxFoundOnASendButtonIsUsedWithoutAsking() = runTest {
        // \u5224\u8fc7\u4e0d\u53ef\u9006:\u662f\u53d1\u9001,\u4e0d\u82b1\u94b1,\u4e0d\u5148\u95ee
        val screen = Blind()
        val vision = model("""{"bbox_2d":[800,880,999,940],"seen":"\u53d1\u9001"}""", "\u662f")
        val o = type(executor(screen, vision), """{"element":"\u53f3\u4e0b\u89d2\u7684\u6846","text":"\u660e\u5929\u89c1"}""")
        assertTrue("$o", o is ActionOutcome.Ran)
        assertTrue(screen.calls.isNotEmpty())
    }

    @Test fun readableTreeWithoutAMatchDoesNotLookBySight() = runTest {
        val inner = LocScreen(List(8) { i -> uiEl("@e$i", "\u8bbe\u7f6e\u9879$i", listOf(0, i * 100, 999, i * 100 + 80)) } +
            field("@e9", "\u641c\u7d22", y = 900))
        val screen = Blind(inner)
        val vision = model()
        val c = content(type(executor(screen, vision), """{"element":"\u6d88\u606f\u6846","text":"\u660e\u5929\u89c1"}"""))
        assertEquals("element_not_found", c.s("error"))
        assertTrue(c.s("message"), "phone_observe" in c.s("message"))
        assertTrue(vision.requests.isEmpty())
        assertTrue(screen.calls.isEmpty())
    }

    @Test fun namedCustomEditorInReadableTreeUsesVisualConfirmation() = runTest {
        val inner = LocScreen(List(8) { i -> uiEl("@e$i", "\u8bbe\u7f6e\u9879$i", listOf(0, i * 100, 999, i * 100 + 80)) } +
            uiEl("@e9", "\u6d88\u606f\u8f93\u5165\u533a", listOf(0, 880, 800, 940)).copy(role = "View", editable = false))
        val screen = Blind(inner)
        val box = """{"bbox_2d":[0,880,800,940],"seen":"\u6d88\u606f\u8f93\u5165\u533a"}"""
        val vision = model(box, "\u662f", box, "\u662f")
        val c = content(type(executor(screen, vision), """{"element":"\u6d88\u606f\u8f93\u5165\u533a","text":"\u660e\u5929\u89c1"}"""))
        assertEquals(c.toString(), "true", c.s("ok"))
        assertEquals(listOf("typeAt 432,2183 \u660e\u5929\u89c1"), screen.calls)
        assertEquals(4, vision.requests.size)
    }
}
