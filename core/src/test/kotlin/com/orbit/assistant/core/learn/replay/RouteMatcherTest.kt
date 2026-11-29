package com.orbit.assistant.core.learn.replay

import com.orbit.assistant.core.agent.FakeModel
import com.orbit.assistant.core.model.decision.DecisionModel
import com.orbit.assistant.core.model.decision.DecisionChoice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.StopReason
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal class MemRoutes(vararg r: Route) : RouteStore {
    val m = linkedMapOf<String, Route>().apply { r.forEach { put(it.id, it) } }
    override fun all() = m.values.toList()
    override fun put(r: Route) { m[r.id] = r }
    override fun remove(id: String) { m.remove(id) }
    override fun clear() = m.clear()
    override fun count() = m.size
}

class RouteMatcherTest {
    private fun text(s: String) = ModelReply(listOf(Part.Text(s)), StopReason.EndTurn, null)
    private val memo = Route("m", "\u5728\u5907\u5fd8\u5f55\u91cc\u5199{1}", 1, listOf("com.notes"), emptyMap(), emptyList(), lastUsedMs = 0)
    private val goal = "\u5728\u5907\u5fd8\u5f55\u91cc\u5199\u4eca\u5929\u5929\u6c14\u4e0d\u9519"

    @Test fun decisionSelectsValidatedRouteWithoutCallingTextModel() = runTest {
        val m = FakeModel()
        val selected = RouteMatcher(m, MemRoutes(memo), null, DecisionModel { _, _, options, applicable ->
            assertEquals(memo.template, options.getValue("route_0"))
            assertTrue(!applicable.isNullOrBlank())
            DecisionChoice("route_0", 0.96, 0.98)
        }).choose(goal)
        assertEquals(RouteChoice(memo, listOf("\u4eca\u5929\u5929\u6c14\u4e0d\u9519")), selected)
        assertTrue(m.requests.isEmpty())
    }

    @Test fun confidentSkipLeavesPlanningToMainModelWithoutCallingRouteFallback() = runTest {
        for (applicable in listOf(0.0, 0.99)) {
            val m = FakeModel(text("""{"route": 1, "slots": ["\u4eca\u5929\u5929\u6c14\u4e0d\u9519"]}"""))
            val decisions = mutableListOf<String>()
            val selected = RouteMatcher(m, MemRoutes(memo), null, DecisionModel { _, _, options, _ ->
                assertTrue("skip" in options)
                DecisionChoice("skip", 0.99, applicable)
            }, decisions::add).choose(goal)
            assertNull(selected)
            assertTrue(m.requests.isEmpty())
            assertEquals(listOf("skipped"), decisions)
        }
    }

    @Test fun decisionReceivesAndReturnsCompleteParameterWhitespace() = runTest {
        val content = "    indented\n"
        val route = memo.copy(template = "\u628a\u4ee5\u4e0b\u5185\u5bb9\u5199\u5165\u5907\u5fd8\u5f55\uff1a{1}")
        val m = FakeModel()
        val selected = RouteMatcher(m, MemRoutes(route), null, DecisionModel { state, _, _, _ ->
            assertEquals(JsonArray(listOf(JsonPrimitive(content))), state.jsonObject.getValue("routes")
                .jsonObject.getValue("route_0").jsonObject.getValue("boundParameters"))
            DecisionChoice("route_0", 0.99, 0.99)
        }).choose("\u628a\u4ee5\u4e0b\u5185\u5bb9\u5199\u5165\u5907\u5fd8\u5f55\uff1a$content")
        assertEquals(RouteChoice(route, listOf(content)), selected)
        assertTrue(m.requests.isEmpty())
    }

    @Test fun uncertainOrInapplicableDecisionFallsBackToOriginalSlotValidation() = runTest {
        for (decision in listOf(
            DecisionModel { _, _, _, _ -> DecisionChoice("skip", 0.5, 0.0) },
            DecisionModel { _, _, _, _ -> DecisionChoice("skip", Double.NaN, 0.0) },
            DecisionModel { _, _, _, _ -> DecisionChoice("route_0", 0.5, 0.99) },
            DecisionModel { _, _, _, _ -> DecisionChoice("route_0", 0.99, 0.2) },
            DecisionModel { _, _, _, _ -> DecisionChoice("route_0", 0.99) },
            DecisionModel { _, _, _, _ -> DecisionChoice("not_a_route", 1.0, 1.0) },
            DecisionModel { _, _, _, _ -> throw IllegalStateException("down") },
            DecisionModel { _, _, _, _ -> awaitCancellation() },
        )) {
            val m = FakeModel(text("""{"route": 1, "slots": ["\u4eca\u5929\u5929\u6c14\u4e0d\u9519"]}"""))
            assertEquals(RouteChoice(memo, listOf("\u4eca\u5929\u5929\u6c14\u4e0d\u9519")), RouteMatcher(m, MemRoutes(memo), null, decision).choose(goal))
            assertEquals(1, m.requests.size)
        }
    }

    @Test fun ambiguousSlotsSkipDecisionAndCancellationDoesNotStartFallback() = runTest {
        val ambiguous = memo.copy(template = "\u7ed9{1}\u53d1\u6d88\u606f\u8bf4{2}", slots = 2)
        var decisions = 0
        val m = FakeModel(text("""{"route":null}"""))
        assertNull(RouteMatcher(m, MemRoutes(ambiguous), null, DecisionModel { _, _, _, _ ->
            decisions++; DecisionChoice("route_0", 1.0, 1.0)
        }).choose("\u7ed9\u5f20\u4e09\u53d1\u6d88\u606f\u8bf4\u674e\u56db\u53d1\u6d88\u606f\u8bf4\u4f60\u597d"))
        assertEquals(0, decisions)
        val untouched = FakeModel()
        try {
            RouteMatcher(untouched, MemRoutes(memo), null, DecisionModel { _, _, _, _ -> throw CancellationException("stopped") }).choose(goal)
            org.junit.Assert.fail("cancellation was swallowed")
        } catch (_: CancellationException) {
            assertTrue(untouched.requests.isEmpty())
        }
    }

    @Test fun noCandidatesNoModelCall() = runTest {
        val m = FakeModel()
        assertNull(RouteMatcher(m, MemRoutes(memo), null).choose("\u6253\u5f00\u8ba1\u7b97\u5668\u7b97\u4e00\u4e0b"))
        assertTrue(m.requests.isEmpty())
        assertNull(RouteMatcher(m, MemRoutes(), null).choose(goal))
        assertTrue(m.requests.isEmpty())
    }

    @Test fun choosesWithSlotsFromGoal() = runTest {
        val m = FakeModel(text("""\u597d\u7684 {"route": 1, "slots": ["\u4eca\u5929\u5929\u6c14\u4e0d\u9519"]}"""))
        assertEquals(RouteChoice(memo, listOf("\u4eca\u5929\u5929\u6c14\u4e0d\u9519")), RouteMatcher(m, MemRoutes(memo), null).choose(goal))
        assertEquals(1, m.requests.size)
    }

    @Test fun slotNotInGoalRejected() = runTest {
        val m = FakeModel(text("""{"route": 1, "slots": ["\u660e\u5929\u5f00\u4f1a"]}"""))
        assertNull(RouteMatcher(m, MemRoutes(memo), null).choose(goal))
    }

    @Test fun slotsMustAlignWithTemplate() = runTest {
        val msg = memo.copy(id = "c", template = "\u7ed9{1}\u53d1\u6d88\u606f\u8bf4{2}", slots = 2)
        // \u300c\u5f20\u4e09\u300d\u53ea\u662f\u300c\u5f20\u4e09\u4e30\u300d\u7684\u4e00\u90e8\u5206:\u586b\u56de\u6a21\u677f\u5f97\u4e0d\u5230\u539f\u8bdd
        assertNull(RouteMatcher(FakeModel(text("""{"route": 1, "slots": ["\u5f20\u4e09", "\u665a\u4e0a\u597d"]}""")), MemRoutes(msg), null).choose("\u7ed9\u5f20\u4e09\u4e30\u53d1\u6d88\u606f\u8bf4\u665a\u4e0a\u597d"))
        // \u539f\u8bdd\u591a\u4e86\u6a21\u677f\u91cc\u6ca1\u6709\u7684\u8981\u6c42
        assertNull(RouteMatcher(FakeModel(text("""{"route": 1, "slots": ["\u4eca\u5929\u5929\u6c14\u4e0d\u9519"]}""")), MemRoutes(memo), null).choose("\u5728\u5907\u5fd8\u5f55\u91cc\u5199\u4eca\u5929\u5929\u6c14\u4e0d\u9519\u5e76\u7f6e\u9876"))
        // \u69fd\u503c\u5728\u539f\u8bdd\u91cc\u51fa\u73b0\u4e0d\u6b62\u4e00\u6b21
        assertNull(RouteMatcher(FakeModel(text("""{"route": 1, "slots": ["\u597d", "\u597d"]}""")), MemRoutes(msg), null).choose("\u7ed9\u597d\u53d1\u6d88\u606f\u8bf4\u597d"))
        // \u53ea\u5dee\u7a7a\u767d:\u7b97\u540c\u4e00\u53e5
        assertEquals(RouteChoice(msg, listOf("\u5f20\u4e09\u4e30", "\u665a\u4e0a\u597d")),
            RouteMatcher(FakeModel(text("""{"route": 1, "slots": ["\u5f20\u4e09\u4e30", "\u665a\u4e0a\u597d"]}""")), MemRoutes(msg), null).choose("\u7ed9 \u5f20\u4e09\u4e30 \u53d1\u6d88\u606f\u8bf4\u665a\u4e0a\u597d"))
    }

    @Test fun malformedJsonIsNull() = runTest {
        for (bad in listOf("\u4e0d\u77e5\u9053", """{"route": "\u4e00"}""", """{"route": 1, "slots": ["a", "b"]}""", """{"route": 7, "slots": []}""", """{"route": null}""")) {
            assertNull(bad, RouteMatcher(FakeModel(text(bad)), MemRoutes(memo), null).choose(goal))
        }
        assertNull(RouteMatcher(FakeModel(RuntimeException("down")), MemRoutes(memo), null).choose(goal))
    }

    @Test fun disabledRoutesExcluded() {
        val off = memo.copy(id = "off", disabled = true)
        assertEquals(listOf("m"), RouteMatcher(FakeModel(), MemRoutes(memo, off), null).candidates(goal).map { it.id })
        assertTrue(RouteMatcher(FakeModel(), MemRoutes(off), null).candidates(goal).isEmpty())
    }

    @Test fun candidatesRankedAndLimited() {
        val routes = (1..7).map { memo.copy(id = "r$it", template = "\u5728\u5907\u5fd8\u5f55\u91cc\u5199{1}" + "\u5f88".repeat(it)) }
        val got = RouteMatcher(FakeModel(), MemRoutes(*routes.toTypedArray()), null).candidates(goal)
        assertEquals(listOf("r1", "r2", "r3", "r4", "r5"), got.map { it.id })
    }
}
