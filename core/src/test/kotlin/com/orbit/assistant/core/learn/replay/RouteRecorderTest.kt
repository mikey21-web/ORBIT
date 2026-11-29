package com.orbit.assistant.core.learn.replay

import com.orbit.assistant.core.run.record.RunEvent
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.orbit.assistant.core.testing.TOOLS

class RouteRecorderTest {
    private val goal = "\u5728\u5907\u5fd8\u5f55\u91cc\u5199\u4eca\u5929\u5929\u6c14\u4e0d\u9519"
    private val home = Anchors("com.notes", listOf("\u5907\u5fd8\u5f55", "\u5168\u90e8\u7b14\u8bb0"))
    private val editor = Anchors("com.notes", listOf("\u65b0\u7b14\u8bb0", "\u5b8c\u6210"))
    private val newBtn = Selector("button", "\u65b0\u5efa", "n:id/new", listOf(800, 900, 999, 999), 0)
    private val field = Selector("edit", "", "n:id/body", listOf(0, 120, 999, 900), 0)

    private fun target(step: Int, tool: String, args: String, sel: Selector? = null, before: Anchors = home, after: Anchors = editor, effective: Boolean = true,
                       callId: String = "c$step", protected: Boolean = false) =
        RunEvent.ActionTarget(step.toLong(), step, tool, args, sel, before, after, effective, callId, protected)

    private fun result(step: Int, tool: String, json: String, callId: String = "c$step") =
        RunEvent.ToolResult(step.toLong(), step, tool, json, true, null, callId = callId)

    /** \u4e00\u6b21\u6838\u67e5\u901a\u8fc7\u7684\u6210\u529f\u8fd0\u884c;[middle] \u63d2\u5728\u52a8\u4f5c\u4e4b\u95f4\u3002 */
    private fun run(vararg middle: RunEvent, typed: String = "\u4eca\u5929\u5929\u6c14\u4e0d\u9519", typedResult: String = """{"ok":true,"typed":6,"secret":false,"verification":"match"}""",
                    goal: String = this.goal) = listOf(
        RunEvent.TaskStarted(0, goal, "m"),
        RunEvent.Criteria(1, listOf("\u5199\u4e86"), emptyList()),
        target(1, "phone_launch_app", """{"package":"com.notes"}""", before = Anchors(null, emptyList()), after = home),
        result(1, "phone_launch_app", """{"ok":true}"""),
        RunEvent.ToolResult(2, 2, "phone_observe", """{"ok":true,"currentApp":"com.notes"}""", null, 1),
        target(3, "phone_tap", """{"ref":"@e2","snapshotId":"s1"}""", newBtn),
        result(3, "phone_tap", """{"ok":true,"changed":true}"""),
        *middle,
        target(4, "phone_type_text", """{"ref":"@e9","snapshotId":"s2","text":"$typed"}""", field, before = editor, after = Anchors("com.notes", listOf("\u4fdd\u5b58"))),
        result(4, "phone_type_text", typedResult),
        // \u53e6\u4e00\u6b21\u8c03\u7528\u7684\u7ed3\u679c(\u540c\u4e00\u6b65\u53f7)\u4e0d\u80fd\u62ff\u6765\u914d\u5bf9
        result(4, "phone_type_text", """{"ok":true,"secret":false}""", callId = "other"),
        RunEvent.Verifier(5, "pass", "{}"),
        RunEvent.TaskEnded(6, "succeeded", "\u5199\u597d\u4e86"),
    )

    @Test fun recordsOnlyEffectiveWrites() {
        val events = run(
            target(3, "phone_tap", """{"x":10,"y":10}""", effective = false),
            result(3, "phone_tap", """{"ok":true,"changed":false}"""),
            target(3, "phone_scroll", """{"direction":"down"}""", effective = false),
        )
        val r = RouteRecorder.record(goal, events, nowMs = 99, tools = TOOLS)!!
        assertEquals(listOf("phone_launch_app", "phone_tap", "phone_type_text"), r.steps.map { it.tool })
        assertEquals(listOf("com.notes"), r.packages)
        assertEquals(99, r.lastUsedMs)
        // \u7f16\u53f7\u662f\u4e00\u6b21\u8bfb\u5c4f\u5185\u7684,\u8def\u7ebf\u91cc\u53ea\u7559\u9009\u62e9\u5668
        val tap = Json.parseToJsonElement(r.steps[1].argsJson).jsonObject
        assertFalse("ref" in tap); assertFalse("snapshotId" in tap)
        assertEquals(newBtn, r.steps[1].target)
    }

    @Test fun runsThatUsedTheBrowserAreNotRecorded() {
        // \u7f51\u9875\u4efb\u52a1:\u7528\u8fc7 web_navigate,\u4e4b\u540e\u5728\u7f51\u9875\u4e0a\u70b9\u7684\u662f\u5171\u7528\u7684 tap,\u4e5f\u4e0d\u8bb0
        val events = run(
            RunEvent.ModelReply(3, 3, "", "web_navigate", "{}", null, null, null),
            result(3, "web_navigate", """{"ok":true,"surface":"web"}"""),
        )
        assertNull(RouteRecorder.record(goal, events, 0, TOOLS))
    }

    @Test fun onlySucceededRunsMakeRoutes() {
        // \u529e\u6ca1\u529e\u6210\u7531\u8c03\u7528\u65b9\u6309 LearnGate \u5224;\u6ca1\u8dd1\u6838\u67e5\u7684\u8fd0\u884c\u7167\u6837\u8bb0\u5f97\u4e0b
        assertNotNull(RouteRecorder.record(goal, run().filter { it !is RunEvent.Verifier }, 1, TOOLS))
        val ended = run().map { if (it is RunEvent.TaskEnded) RunEvent.TaskEnded(6, "failed", "x") else it }
        assertNull(RouteRecorder.record(goal, ended, 1, TOOLS))
    }

    @Test fun typedTextInGoalBecomesSlot() {
        val r = RouteRecorder.record(goal, run(), 1, TOOLS)!!
        assertEquals("\u5728\u5907\u5fd8\u5f55\u91cc\u5199{1}", r.template)
        assertEquals(1, r.slots)
        val typed = Json.parseToJsonElement(r.steps[2].argsJson).jsonObject
        assertEquals("{1}", typed["text"]!!.jsonPrimitive.content)
        assertFalse(r.steps.any { "\u4eca\u5929\u5929\u6c14\u4e0d\u9519" in it.argsJson })
    }

    @Test fun typedTextNotASlotMeansNoRoute() {
        // \u4e0d\u5728\u539f\u8bdd\u91cc\u3001\u592a\u77ed\u3001\u5728\u539f\u8bdd\u91cc\u51fa\u73b0\u4e0d\u6b62\u4e00\u6b21\u3001\u88ab\u66f4\u957f\u7684\u69fd\u541e\u6389:\u90fd\u4e0d\u8bb0
        assertNull(RouteRecorder.record(goal, run(typed = "\u65e5\u8bb0"), 1, TOOLS))
        assertNull(RouteRecorder.record("\u5199\u4e2aa", run(typed = "a", goal = "\u5199\u4e2aa"), 1, TOOLS))
        val twice = "\u5199\u4eca\u5929\u5929\u6c14\u4e0d\u9519,\u4eca\u5929\u5929\u6c14\u4e0d\u9519"
        assertNull(RouteRecorder.record(twice, run(goal = twice), 1, TOOLS))
        val swallowed = run(target(3, "phone_type_text", """{"text":"\u5929\u6c14"}""", field, callId = "s"), result(3, "phone_type_text", """{"ok":true,"secret":false}""", callId = "s"))
        assertNull(RouteRecorder.record(goal, swallowed, 1, TOOLS))
    }

    @Test fun targetNameInGoalBecomesSlot() {
        val memo = Selector("button", "\u5907\u5fd8\u5f55", null, listOf(0, 0, 100, 100), 0, uniqueAtRecord = true)
        val events = run(target(3, "phone_tap", """{"ref":"@e1","snapshotId":"s1","target":"\u5907\u5fd8\u5f55\u56fe\u6807"}""", memo, callId = "m"),
            result(3, "phone_tap", """{"ok":true,"changed":true}""", callId = "m"))
        val r = RouteRecorder.record(goal, events, 1, TOOLS)!!
        assertEquals("\u5728{1}\u91cc\u5199{2}", r.template)
        assertEquals(2, r.slots)
        val tap = r.steps.first { it.target?.role == "button" && it.target.resourceId == null }
        assertEquals(memo.copy(name = "{1}"), tap.target)
        // \u6a21\u578b\u5199\u7684 target \u63cf\u8ff0\u4e0d\u5b58
        assertFalse("target" in Json.parseToJsonElement(tap.argsJson).jsonObject)
        // \u4e00\u4e2a\u5b57\u7684\u540d\u5b57\u78b0\u5de7\u5728\u539f\u8bdd\u91cc:\u6ca1\u6cd5\u53ef\u9760\u7ed1\u69fd,\u4e0d\u8bb0
        val one = Selector("button", "\u5199", null, listOf(0, 0, 1, 1), 0)
        assertNull(RouteRecorder.record(goal, run(target(3, "phone_tap", "{}", one, callId = "w"), result(3, "phone_tap", """{"ok":true,"changed":true}""", callId = "w")), 1, TOOLS))
    }

    @Test fun targetNameContainingSlotValueIsDropped() {
        val sel = Selector("button", "\u53d1\u9001\u4eca\u5929\u5929\u6c14\u4e0d\u9519", "n:id/x", listOf(0, 0, 1, 1), 0, uniqueAtRecord = true)
        val events = run().toMutableList().apply {
            add(indexOfFirst { it is RunEvent.Verifier }, target(5, "phone_tap", "{}", sel, callId = "x"))
        }
        val t = RouteRecorder.record(goal, events, 1, TOOLS)!!.steps.last().target!!
        assertEquals("", t.name); assertFalse(t.uniqueAtRecord); assertEquals("n:id/x", t.resourceId)
    }

    @Test fun tooManyStepsMeansNoRoute() {
        val many = (1..MAX_ROUTE_STEPS).map { target(3, "phone_back", "{}", callId = "b$it") }.toTypedArray()
        assertNull(RouteRecorder.record(goal, run(*many), 1, TOOLS))
    }

    @Test fun takeoverOrInputOrConfirmationMeansNoRoute() {
        val spoilers = listOf(
            RunEvent.Takeover(3, "login", "skipped", 10, 0),
            RunEvent.State(3, "waiting_input", "\u54ea\u4e2a?"),
            RunEvent.State(3, "waiting_takeover", "\u8bf7\u767b\u5f55"),
            RunEvent.Confirmation(3, "send", "x", null, null, "declined"),
            RunEvent.Barrier(3, "payment"),
            RunEvent.ToolResult(3, 3, "request_confirmation", """{"ok":false,"error":"payment_requires_takeover"}""", null, null),
            RunEvent.ModelReply(3, 3, "", "web_navigate", "{}", null, null, null),
            target(3, "web_interact", "{}"),
            // \u7528\u8fc7\u6c99\u7bb1\u7684\u505a\u6cd5:\u8def\u7ebf\u53ea\u8bb0\u5c4f\u5e55\u64cd\u4f5c
            RunEvent.ToolResult(3, 3, "run_command", """{"ok":true,"exitCode":0}""", null, null),
            RunEvent.ModelReply(3, 3, "", "share_file", "{}", null, null, null),
        )
        assertNotNull(RouteRecorder.record(goal, run(), 1, TOOLS))
        for (e in spoilers) assertNull(e.toString(), RouteRecorder.record(goal, run(e), 1, TOOLS))
    }

    @Test fun passwordInputMeansNoRoute() {
        assertNull(RouteRecorder.record(goal, run(typedResult = """{"ok":true,"typed":6,"secret":true}"""), 1, TOOLS))
        // \u7aef\u53e3\u6ca1\u8bf4\u4e0d\u662f\u5bc6\u7801\u6846:\u6309\u662f\u5904\u7406
        assertNull(RouteRecorder.record(goal, run(typedResult = """{"ok":true,"typed":6}"""), 1, TOOLS))
        assertNull(RouteRecorder.record(goal, run(typed = "***"), 1, TOOLS))
        val shielded = RunEvent.ToolResult(3, 3, "phone_observe", """{"ok":true,"currentApp":"com.notes","protected":true}""", null, null)
        assertNull(RouteRecorder.record(goal, run(shielded), 1, TOOLS))
        assertNull(RouteRecorder.record(goal, run(target(3, "phone_back", "{}", protected = true, callId = "p")), 1, TOOLS))
        // \u5bc6\u7801\u6846\u6838\u5bf9\u6309\u8c03\u7528\u914d\u5bf9:\u914d\u4e0d\u4e0a\u5c31\u4e0d\u8bb0
        val unpaired = run().map { if (it is RunEvent.ActionTarget && it.tool == "phone_type_text") it.copy(callId = "nobody") else it }
        assertNull(RouteRecorder.record(goal, unpaired, 1, TOOLS))
    }

    @Test fun anchorsExcludeNumbersAndTarget() {
        val noisy = Anchors("com.notes", listOf("\u5907\u5fd8\u5f55", "3\u6761\u65b0\u6d88\u606f", "\u65b0\u5efa", "\u4eca\u5929\u5929\u6c14\u4e0d\u9519\u7684\u65e5\u5b50", "\u4e00\u4e8c\u4e09\u56db\u4e94\u516d\u4e03\u516b\u4e5d\u5341\u4e00\u4e8c\u4e09"))
        val events = run().map {
            if (it is RunEvent.ActionTarget && it.tool == "phone_tap") it.copy(before = noisy, after = Anchors("com.notes", listOf("\u4eca\u5929\u5929\u6c14\u4e0d\u9519", "\u65b0\u7b14\u8bb0"))) else it
        }
        val tap = RouteRecorder.record(goal, events, 1, TOOLS)!!.steps[1]
        // \u6570\u5b57\u3001\u76ee\u6807\u81ea\u5df1\u3001\u542b\u8f93\u5165\u503c\u7684\u5b57\u90fd\u4e0d\u5f53\u951a\u70b9
        assertEquals(listOf("\u5907\u5fd8\u5f55"), tap.before.texts)
        assertEquals(listOf("\u65b0\u7b14\u8bb0"), tap.after.texts)
        assertTrue(RouteAnchors.stable("\u5168\u90e8\u7b14\u8bb0"))
        for (s in listOf("12:30", "¥25", "2026-10-23", "", "\u4e00\u4e8c\u4e09\u56db\u4e94\u516d\u4e03\u516b\u4e5d\u5341\u4e00\u4e8c\u4e09")) assertFalse(s, RouteAnchors.stable(s))
    }

    @Test fun noEffectiveStepMeansNoRoute() {
        val events = run().map { if (it is RunEvent.ActionTarget) it.copy(effective = false) else it }
        assertNull(RouteRecorder.record(goal, events, 1, TOOLS))
    }

    @Test fun incompleteBatchStepMeansNoRoute() {
        val gap = RunEvent.ActionTarget(3, 3, "phone_back", "{}", null, Anchors(null, emptyList()), Anchors(null, emptyList()), true, "c3.2",
            source = "batch", incomplete = true)
        assertNull(RouteRecorder.record(goal, run(gap), 1, TOOLS))
        // \u6279\u91cc\u53d6\u5230\u4e86\u76ee\u6807\u7684\u5b50\u6b65\u548c\u5355\u6b65\u4e00\u6837\u8bb0
        val sub = RunEvent.ActionTarget(3, 3, "phone_back", "{}", null, editor, editor, true, "c3.2", source = "batch")
        assertEquals(listOf("phone_launch_app", "phone_tap", "phone_back", "phone_type_text"), RouteRecorder.record(goal, run(sub, result(3, "phone_back", """{"ok":true,"changed":true}""", "c3.2")), 1, TOOLS)!!.steps.map { it.tool })
    }
}
