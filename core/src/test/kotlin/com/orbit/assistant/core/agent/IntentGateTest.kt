package com.orbit.assistant.core.agent

import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import com.orbit.assistant.core.model.decision.DecisionModel
import com.orbit.assistant.core.model.decision.DecisionChoice
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IntentGateTest {
    @Test fun confidentDecisionSkipsGenerativeJudgeAndKeepsCurrentRequestSeparate() = runTest {
        val judge = FakeModel()
        val decision = DecisionModel { state, instructions, options, applicability ->
            assertEquals("\u73b0\u5728\u67e5\u4e00\u4e0b\u8ba2\u5355", state.jsonObject.getValue("currentMessage").jsonPrimitive.content)
            assertTrue(state.jsonObject.getValue("recentContext").jsonPrimitive.content.contains("\u6628\u5929\u7684\u8ba2\u5355"))
            assertEquals(setOf("DISCUSS", "READ", "ACT"), options.keys)
            assertTrue(instructions.contains("hypothetical"))
            assertNull(applicability)
            DecisionChoice("READ", 0.96)
        }
        val traces = mutableListOf<String>()
        assertEquals(IntentGate.Intent.Read, IntentGate(judge, decision = decision, onDecision = traces::add)
            .assess("\u73b0\u5728\u67e5\u4e00\u4e0b\u8ba2\u5355", listOf(Turn("\u6628\u5929\u7684\u8ba2\u5355", "\u770b\u8fc7\u4e86", "succeeded"))))
        assertTrue(judge.requests.isEmpty())
        assertEquals(listOf("selected:Read"), traces)
    }

    @Test fun uncertainInvalidAndFailedDecisionsUseExistingJudge() = runTest {
        val decisions = listOf(
            DecisionModel { _, _, _, _ -> DecisionChoice("ACT", 0.6) },
            DecisionModel { _, _, _, _ -> DecisionChoice("UNKNOWN", 1.0) },
            DecisionModel { _, _, _, _ -> DecisionChoice("ACT", Double.NaN) },
            DecisionModel { _, _, _, _ -> throw IllegalStateException("unavailable") },
        )
        for (decision in decisions) {
            val judge = FakeModel(com.orbit.assistant.core.testing.answerReply("DISCUSS"))
            assertEquals(IntentGate.Intent.Discuss, IntentGate(judge, decision = decision).assess("\u4ee5\u540e\u53ef\u4ee5\u505a\u5417", emptyList()))
            assertEquals(1, judge.requests.size)
        }
    }

    @Test fun decisionTimeoutFallsBackButCallerCancellationPropagates() = runTest {
        val judge = FakeModel(com.orbit.assistant.core.testing.answerReply("READ"))
        assertEquals(IntentGate.Intent.Read,
            IntentGate(judge, decision = DecisionModel { _, _, _, _ -> awaitCancellation() }).assess("\u67e5\u4e00\u4e0b", emptyList()))
        val untouched = FakeModel()
        try {
            IntentGate(untouched, decision = DecisionModel { _, _, _, _ -> throw CancellationException("stopped") })
                .assess("\u67e5\u4e00\u4e0b", emptyList())
            org.junit.Assert.fail("cancellation was swallowed")
        } catch (_: CancellationException) {
            assertTrue(untouched.requests.isEmpty())
        }
    }

    @Test fun classifierSeesCurrentMessageAndRecentContextWithoutTools() = runTest {
        val judge = FakeModel(com.orbit.assistant.core.testing.answerReply("DISCUSS"))
        val decision = IntentGate(judge).assess("\u4ee5\u540e\u53ef\u4ee5\u5e2e\u6211\u540c\u6b65\u53d1\u5e03\uff0c\u5bf9\u5427\uff1f",
            listOf(Turn("\u6253\u5f00\u4e24\u4e2a App \u770b\u770b", "\u770b\u8fc7\u4e86", "succeeded")))
        assertEquals(IntentGate.Intent.Discuss, decision)
        assertTrue(judge.offeredTools.single().isEmpty())
        val input = judge.requests.single().single().parts.single() as com.orbit.assistant.core.model.Part.Text
        assertTrue(input.text.contains("The user's current message:\n\u4ee5\u540e\u53ef\u4ee5\u5e2e\u6211\u540c\u6b65\u53d1\u5e03\uff0c\u5bf9\u5427\uff1f"))
        // \u4e0a\u4e00\u8f6e\u7684\u5bf9\u8bdd\u5728\u5f53\u524d\u7684\u8fd9\u53e5\u8bdd\u4e4b\u524d
        assertTrue(input.text, "\u6253\u5f00\u4e24\u4e2a App \u770b\u770b" in input.text)
        assertTrue(input.text, input.text.indexOf("\u6253\u5f00\u4e24\u4e2a App \u770b\u770b") < input.text.indexOf("The user's current message:"))
    }

    @Test fun onlyKnownIntentLabelsAreAccepted() {
        assertEquals(IntentGate.Intent.Read, IntentGate.parse(" READ "))
        assertEquals(IntentGate.Intent.Act, IntentGate.parse("ACT"))
        assertNull(IntentGate.parse("maybe"))
    }

    @Test fun fallsBackToMainModelWhenLightJudgeFails() = runTest {
        val light = FakeModel(IllegalStateException("unavailable"))
        val main = FakeModel(com.orbit.assistant.core.testing.answerReply("READ"))
        assertEquals(IntentGate.Intent.Read, IntentGate(light, main).assess("\u67e5\u4e00\u4e0b\u8ba2\u5355", emptyList()))
        assertTrue(light.offeredTools.single().isEmpty())
        assertTrue(main.offeredTools.single().isEmpty())
    }
}
