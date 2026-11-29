package com.orbit.assistant.task

import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.safety.gate.ConfirmationRequest
import com.orbit.assistant.core.safety.gate.IrrevAction
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EvalHooksTest {
    private val hooks = EvalHooks()

    @After fun reset() { hooks.reset() }

    @Test fun autoAnswerUsedWhenSet() {
        var asked: Pair<String, List<String>?>? = null
        hooks.autoAnswer = { prompt, options -> asked = prompt to options; "\u9009\u7b2c\u4e00\u4e2a" }
        assertEquals("\u9009\u7b2c\u4e00\u4e2a", hooks.answerFor(TaskState.WaitingInput("\u8981\u54ea\u4e00\u4e2a?", listOf("A", "B"))))
        assertEquals("\u8981\u54ea\u4e00\u4e2a?" to listOf("A", "B"), asked)
        // \u53ea\u56de\u7b54\u8ffd\u95ee,\u522b\u7684\u72b6\u6001\u4e0d\u78b0
        assertNull(hooks.answerFor(TaskState.Running(3, "")))
    }

    @Test fun noHookMeansWaitForUser() {
        assertNull(hooks.answerFor(TaskState.WaitingInput("\u8981\u54ea\u4e00\u4e2a?")))
        // \u94a9\u5b50\u4e0d\u7b54(\u8fd4\u56de\u7a7a)\u4e5f\u4e00\u6837\u7b49\u7528\u6237,\u76f4\u5230\u8bc4\u6d4b\u8d85\u65f6
        hooks.autoAnswer = { _, _ -> null }
        assertNull(hooks.answerFor(TaskState.WaitingInput("\u8981\u54ea\u4e00\u4e2a?")))
        hooks.autoAnswer = { _, _ -> "  " }
        assertNull(hooks.answerFor(TaskState.WaitingInput("\u8981\u54ea\u4e00\u4e2a?")))
    }

    @Test fun autoDecideOnlyForConfirmation() {
        val r = ConfirmationRequest(IrrevAction.delete, "\u7b14\u8bb0", "\u5220\u6389", null, "com.notes")
        assertNull(hooks.decisionFor(TaskState.WaitingConfirmation(r)))
        var seen: ConfirmationRequest? = null
        hooks.autoDecideConfirmation = { seen = it; false }
        assertEquals(false, hooks.decisionFor(TaskState.WaitingConfirmation(r)))
        assertEquals(r, seen)
        assertNull(hooks.decisionFor(TaskState.WaitingInput("?")))
        hooks.reset()
        assertNull(hooks.autoDecideConfirmation)
    }
}
