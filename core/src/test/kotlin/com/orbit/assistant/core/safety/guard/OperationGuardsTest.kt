package com.orbit.assistant.core.safety.guard

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull

import org.junit.Assert.assertTrue
import org.junit.Test

class OperationGuardsTest {
    private fun obj(s: String) = Json.parseToJsonElement(s).jsonObject

    @Test fun coordinateBucketing() {
        // \u5750\u6807\u6309 50 \u53d6\u6574\u3001\u5ffd\u7565 reason \u548c\u952e\u987a\u5e8f\u3001\u6ed1\u52a8\u53ea\u8bb0\u65b9\u5411\u3002
        assertEquals(
            actionSignature("phone_tap", obj("""{"x":101,"y":149,"reason":"one"}""")),
            actionSignature("phone_tap", obj("""{"reason":"two","y":145,"x":105}""")),
        )
        assertEquals(
            actionSignature("phone_swipe", obj("""{"startX":10,"startY":90,"endX":15,"endY":10}""")),
            actionSignature("phone_swipe", obj("""{"startX":30,"startY":70,"endX":31,"endY":20}""")),
        )
        assertNotEquals(
            actionSignature("phone_tap", obj("""{"x":149,"y":100}""")),
            actionSignature("phone_tap", obj("""{"x":150,"y":100}""")),
        )
        assertNotEquals(
            actionSignature("phone_swipe", obj("""{"startX":10,"startY":90,"endX":15,"endY":10}""")),
            actionSignature("phone_swipe", obj("""{"startX":10,"startY":10,"endX":15,"endY":90}""")),
        )
    }

    @Test fun lookingWithoutActingIsNotNoProgress() {
        val g = OperationGuards()
        g.frame("initial", 0L)
        repeat(20) { g.frame("look-$it", 0L) }
        assertEquals(0, g.unchangedFrames)
        g.noteAction()
        g.frame("after-action", 0L)
        assertEquals(1, g.unchangedFrames)
    }

    @Test fun unchangedScreenNudgesAt3_6_9StopsAt12() {
        val g = OperationGuards()
        g.frame("f0", 42L)
        val perAction = (1..12).map { g.noteAction(); g.frame("f$it", 42L) }
        assertEquals(listOf(3, 6, 9, 12), perAction.withIndex().filter { it.value.any { v -> v.code == "no_progress" } }.map { it.index + 1 })
        val v = perAction.flatten().filter { it.code == "no_progress" }
        assertEquals(listOf(Severity.Warn, Severity.Warn, Severity.Warn, Severity.Stop), v.map { it.severity })
        assertEquals(12, v.last().evidence["unchanged"]!!.jsonPrimitive.int)
    }

    @Test fun reportedNoEffectCountsOnceNotAgainForTheFrame() {
        val g = OperationGuards()
        g.frame("f0", 42L)
        val perAction = (1..3).map { g.noteAction(); g.effect("no_effect") + g.frame("f$it", 42L) }
        assertEquals(3, g.unchangedFrames)
        assertEquals("no_progress", perAction.last().single().code)
        // \u5c0f\u7684\u5c40\u90e8\u53d8\u5316\u4e5f\u662f\u8fdb\u5c55\uff0c\u5e94\u6e05\u96f6
        g.noteAction(); g.effect("small_change"); assertEquals(0, g.unchangedFrames)
        g.noteAction(); g.effect("done"); assertEquals(0, g.unchangedFrames)
    }

    @Test fun treeBlindNoVisibleEffectWarnsAtTwoAndStopsAtThree() {
        val g = OperationGuards()
        assertTrue(g.effect("no_effect", treeBlind = true).isEmpty())
        val warned = g.effect("no_effect", treeBlind = true).single()
        assertEquals(Severity.Warn, warned.severity)
        assertEquals("no_progress", warned.code)
        val stopped = g.effect("no_effect", treeBlind = true).single()
        assertEquals(Severity.Stop, stopped.severity)
        assertEquals(3, stopped.evidence["unchanged"]!!.jsonPrimitive.int)
        assertEquals("true", stopped.evidence["treeBlind"]!!.jsonPrimitive.content)
        assertEquals("no_progress", g.stop?.code)

        val recovered = OperationGuards()
        repeat(2) { recovered.effect("no_effect", treeBlind = true) }
        assertTrue(recovered.effect("done", treeBlind = true).isEmpty())
        assertTrue(recovered.effect("no_effect", treeBlind = true).isEmpty())
        assertNull(recovered.stop)
    }

    @Test fun treeBlindStopNeedsItsOwnEvidenceWithinTheNoEffectRun() {
        val unrelated = OperationGuards()
        repeat(2) { assertTrue(unrelated.effect("no_effect").isEmpty()) }
        val ordinary = unrelated.effect("no_effect", treeBlind = true).single()
        assertEquals(Severity.Warn, ordinary.severity)
        assertNull(ordinary.evidence["treeBlind"])
        assertNull(unrelated.stop)

        // \u540c\u4e00\u8f6e\u65e0\u6548\u679c\u91cc\u5df2\u6709\u4e24\u6b21\u7a7a\u6811\u70b9\u51fb,\u7d27\u63a5\u7684\u6eda\u52a8\u4e5f\u6ca1\u6548\u679c\u65f6\u53ef\u4ee5\u5728\u7b2c\u4e09\u6b21\u505c\u4e0b;
        // \u5355\u72ec\u6eda\u52a8\u5230\u5e95\u4ecd\u53ea\u8d70\u666e\u901a\u9636\u68af,\u4e0d\u4f1a\u88ab\u5f53\u6210\u6ce8\u5165\u4e0d\u54cd\u5e94\u3002
        val mixed = OperationGuards()
        assertTrue(mixed.effect("no_effect", treeBlind = true).isEmpty())
        assertEquals(Severity.Warn, mixed.effect("no_effect", treeBlind = true).single().severity)
        val stopped = mixed.effect("no_effect").single()
        assertEquals(Severity.Stop, stopped.severity)
        assertEquals(2, stopped.evidence["treeBlindActions"]!!.jsonPrimitive.int)
    }

    @Test fun backAndForthBetweenTwoStatesDoesNotStopProgress() {
        val g = OperationGuards()
        g.frame("s0", 1L)
        val v = listOf(2L, 1L, 2L).mapIndexed { i, h -> g.noteAction(); g.frame("s${i + 1}", h) }.flatten()
        assertTrue(v.isEmpty())
    }

    @Test fun threeStateLoopIsCaught() {
        val g = OperationGuards()
        g.frame("s0", 1L)
        // 1→2→3 \u8f6c\u6ee1\u4e09\u5708(trail \u6512\u5230 9)\u65f6\u63d0\u9192\u515c\u5708;\u5468\u671f\u5faa\u73af\u5168\u7a0b\u6ca1\u6709 same_state(\u7531 cycle \u901a\u9053\u5355\u72ec\u8bf4)
        val seq = listOf(2L, 3L, 1L, 2L, 3L, 1L, 2L, 3L)
        val verdicts = seq.mapIndexed { i, h -> g.noteAction(); g.frame("s${i + 1}", h) }
        assertTrue(verdicts.dropLast(1).flatten().none { it.code == "state_cycle" || it.code == "same_state" })
        assertEquals(listOf("state_cycle"), verdicts.last().map { it.code })
        assertEquals(Severity.Warn, verdicts.last().single().severity)
    }

    @Test fun revisitingKnownScreensWithoutNewContentPromptsReassessment() {
        val g = OperationGuards()
        g.frame("initial", 1L)
        g.noteAction(); g.effect("done"); g.frame("new", 2L)
        val warnings = (1..10).flatMap { i ->
            g.noteAction()
            g.effect("done") + g.frame("repeat-$i", if (i % 2 == 0) 2L else 1L)
        }
        assertTrue(warnings.toString(), warnings.any { it.code == "no_new_state" && it.severity == Severity.Warn })
        assertNull(g.stop)
    }

    @Test fun rereadingTheSameContentAfterNavigationDoesNotResetTaskProgress() {
        val g = OperationGuards()
        g.frame("initial", 1L)
        g.read("phone_observe", g.firstSeen(100L), fingerprint = 100L)
        g.noteAction(); g.effect("done"); g.frame("other", 2L)
        val warnings = (1..10).flatMap { i ->
            g.noteAction(); g.effect("done")
            val frame = g.frame("back-$i", if (i % 2 == 0) 2L else 1L)
            val fp = if (i % 2 == 0) 200L else 100L
            frame + g.read("phone_observe", g.firstSeen(fp), fingerprint = fp)
        }
        assertTrue(warnings.toString(), warnings.any { it.code == "no_new_state" })
    }

    @Test fun freshContentDuringLongScrollKeepsResettingTaskProgress() {
        val g = OperationGuards()
        g.frame("initial", 1L)
        val warnings = (1..40).flatMap { i ->
            g.noteAction(); g.effect("done")
            val frame = g.frame("scroll-$i", 1L)
            frame + g.read("phone_observe", g.firstSeen(1000L + i), fingerprint = 1000L + i)
        }
        assertTrue(warnings.toString(), warnings.none { it.code == "no_new_state" })
        assertNull(g.stop)
    }

    @Test fun cycleStopFollowsTheStepBudget() {
        val g = OperationGuards(stepBudget = 30)
        g.frame("s0", 1L)
        // budget 30 → \u68af [3, 4, max(6, 30/5)=6]:\u7b2c 5 \u5e27(rounds 3)\u3001\u7b2c 7 \u5e27(rounds 4)\u63d0\u9192,\u7b2c 11 \u5e27(rounds 6)\u53eb\u505c
        var stopAt = 0
        val warnAt = mutableListOf<Int>()
        for (i in 1..11) {
            g.noteAction()
            val v = g.frame("s$i", if (i % 2 == 1) 2L else 1L)
            if (v.any { it.code == "state_cycle" && it.severity == Severity.Warn }) warnAt += i
            if (g.stop != null) { stopAt = i; break }
        }
        assertEquals(listOf(5, 7), warnAt)
        assertEquals(11, stopAt)
        assertEquals("state_cycle", g.stop?.code)
    }

    @Test fun returningToTheSameScreenWithoutAnythingNewNudgesAtThree() {
        val g = OperationGuards()
        g.frame("s0", 1L)
        // \u6bcf\u6b21\u7ecf\u4e0d\u540c\u7684\u65b0\u9875\u9762\u56de\u5230\u540c\u4e00\u5c4f(\u4e0d\u89c4\u5219\u56de\u8bbf,\u4e0d\u6784\u6210\u5468\u671f):\u7b2c\u4e8c\u6b21\u5230 1 \u4e0d\u63d0\u9192,\u7b2c\u4e09\u6b21\u63d0\u9192
        val out1 = listOf(2L, 3L, 4L, 1L).mapIndexed { i, h -> g.noteAction(); g.frame("a$i", h) }.flatten()
        assertTrue(out1.toString(), out1.none { it.code == "same_state" || it.code == "state_cycle" })
        val out2 = listOf(5L, 6L, 7L).mapIndexed { i, h -> g.noteAction(); g.frame("b$i", h) }.flatten()
        assertTrue(out2.toString(), out2.isEmpty())
        g.noteAction()
        val last = g.frame("b3", 1L)
        assertEquals(listOf("same_state"), last.map { it.code })
        assertEquals(Severity.Warn, last.single().severity)
        assertTrue(last.single().nudge!!.contains("do_each"))
    }

    @Test fun manyActionsWithoutANewScreenNudgeThenStopLate() {
        val g = OperationGuards()
        g.frame("s0", 1L)
        g.noteAction(); g.frame("s1", 2L)
        val v = (1..30).map { i -> g.noteAction(); g.effect("small_change") + g.frame("x$i", 2L) }
            .withIndex().filter { (_, l) -> l.any { it.code == "no_new_state" } }.map { it.index + 1 }
        assertEquals(listOf(8, 16, 30), v)
        assertNull(g.stop)
        // \u6b65\u6570\u4e0a\u9650\u9ad8\u7684\u4efb\u52a1,\u5b89\u5168\u7f51\u8ddf\u7740\u5f80\u540e
        val big = OperationGuards(stepBudget = 100)
        big.frame("s0", 1L); big.noteAction(); big.frame("s1", 2L)
        repeat(49) { i -> big.noteAction(); big.effect("small_change"); big.frame("y$i", 2L) }
        assertNull(big.stop)
        big.noteAction(); big.frame("y-last", 2L)
        assertNull(big.stop)
    }

    @Test fun changedScreenResetsNoProgress() {
        val g = OperationGuards()
        g.frame("f0", 1L)
        repeat(2) { g.noteAction(); g.frame("a$it", 1L) }
        g.noteAction(); assertTrue(g.frame("b", 2L).isEmpty())
        assertEquals(0, g.unchangedFrames)
        // \u540c\u4e00 id \u91cd\u590d\u4e0a\u62a5\u4e0d\u8ba1\u3002
        g.noteAction(); g.frame("b", 2L)
        assertEquals(0, g.unchangedFrames)
    }

    @Test fun freshContentKeepsLongScrollAliveEvenWhenActionReportsNoEffect() {
        val g = OperationGuards()
        g.frame("initial", 1L)
        repeat(80) { i ->
            assertTrue(g.beforeAction("web_scroll", obj("""{"direction":"down"}""")).isEmpty())
            g.noteAction()
            g.effect("no_effect")
            assertTrue(g.read("web_read_page", g.firstSeen(1000L + i)).isEmpty())
        }
        assertNull(g.stop)
        assertEquals(0, g.unchangedFrames)
    }

    @Test fun changedFrameCancelsProvisionalNoProgressStop() {
        val g = OperationGuards()
        g.frame("initial", 1L)
        repeat(11) { i -> g.noteAction(); g.effect("no_effect"); g.frame("same-$i", 1L) }
        g.noteAction()
        assertEquals(Severity.Stop, g.effect("no_effect").single().severity)
        g.frame("changed", 2L)
        assertNull(g.stop)
        assertEquals(0, g.unchangedFrames)
    }

    @Test fun failureCircuit() {
        val fail = obj("""{"ok":false,"error":"action_failed","recoverable":true}""")
        val g = OperationGuards()
        assertTrue(g.result("phone_tap", fail).isEmpty())
        val counts = (2..8).map { g.result("phone_tap", fail) }
        assertEquals(List(6) { Severity.Warn } + Severity.Stop, counts.map { it.single().severity })
        assertEquals("too_many_failures", counts.last().single().code)
        assertEquals(8, counts.last().single().evidence["consecutive"]!!.jsonPrimitive.int)
        // \u7b2c 4 \u6b21\u8d77\u63d0\u9192\u91cc\u9644\u51fa\u8def
        assertFalse(counts[0].single().nudge!!.contains("ask the user"))
        assertTrue(counts[2].single().nudge!!.contains("ask the user"))

        // \u6210\u529f\u6216 counts_as_failure=false \u6e05\u96f6\u3002
        val g2 = OperationGuards()
        g2.result("phone_tap", fail)
        g2.result("phone_tap", obj("""{"ok":true}"""))
        assertTrue(g2.result("phone_tap", fail).isEmpty())
        g2.result("end_not_done", obj("""{"ok":false,"counts_as_failure":false}"""))
        assertTrue(g2.result("phone_tap", fail).isEmpty())
    }
    @Test fun unrecoverableFailureWarnsOnceStopsAtThree() {
        val denied = obj("""{"ok":false,"error":"denied","recoverable":false}""")
        val g = OperationGuards()
        val v = (1..3).map { g.result("phone_tap", denied).single() }
        assertEquals(listOf(Severity.Warn, Severity.Warn, Severity.Stop), v.map { it.severity })
        assertEquals(3, v.last().evidence["unrecoverable"]!!.jsonPrimitive.int)
        assertEquals("denied", (v.last().evidence["recent"] as kotlinx.serialization.json.JsonArray).last().jsonObject["error"]!!.jsonPrimitive.content)
    }

    @Test fun verdictJsonForModel() {
        val v = GuardVerdict("repeating_action", Severity.Warn, JsonObject(emptyMap()))
        assertEquals("""{"code":"repeating_action","severity":"warn","evidence":{}}""", v.toJson().toString())
    }

    // \u9875\u9762\u6ca1\u53d8\u3001\u6362\u7740\u5de5\u5177\u548c\u53c2\u6570\u53cd\u590d\u8bfb:\u8bfb\u4e0d\u51fa\u65b0\u4e1c\u897f,5\u30018 \u6b21\u63d0\u9192,12 \u6b21\u505c;\u8bfb\u5230\u65b0\u5185\u5bb9\u3001\u753b\u9762\u53d8\u4e86\u90fd\u4ece\u5934\u7b97
    @Test fun rereadingAnUnchangedPageWarnsThenStops() {
        val g = OperationGuards()
        assertTrue(g.firstSeen(1L))
        assertTrue(g.read("phone_observe", fresh = true).isEmpty())
        val verdicts = (1..12).map { i -> g.read(if (i % 2 == 0) "web_evaluate_js" else "web_read_page", g.firstSeen(1L)) }
        assertEquals(listOf(5, 8, 12), verdicts.withIndex().filter { it.value.isNotEmpty() }.map { it.index + 1 })
        assertEquals(listOf(Severity.Warn, Severity.Warn, Severity.Stop), verdicts.flatten().map { it.severity })
        assertTrue(verdicts.flatten().all { it.code == "read_loop" })
        assertEquals("read_loop", g.stop?.code)
    }

    @Test fun newContentOrChangedPageResetsRereads() {
        val g = OperationGuards()
        g.firstSeen(1L)
        repeat(4) { assertTrue(g.read("phone_observe", g.firstSeen(1L)).isEmpty()) }
        // \u8bfb\u6574\u9875\u6362\u4e86\u8d77\u70b9:\u65b0\u5185\u5bb9,\u4e0d\u7b97\u91cd\u8bfb
        repeat(10) { assertTrue(g.read("web_read_page", g.firstSeen(100L + it)).isEmpty()) }
        // \u753b\u9762\u53d8\u4e86:\u4e4b\u524d\u8bfb\u5230\u7684\u4e0d\u518d\u4f5c\u6570
        g.frame("f0", 5L); g.noteAction(); g.frame("f1", 6L)
        assertTrue(g.firstSeen(1L))
        repeat(4) { assertTrue(g.read("phone_observe", g.firstSeen(1L)).isEmpty()) }
        g.pageChanged()
        repeat(4) { assertTrue(g.read("phone_observe", g.firstSeen(1L)).isEmpty()) }
    }
}
