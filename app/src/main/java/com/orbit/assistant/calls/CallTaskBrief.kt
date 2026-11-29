package com.orbit.assistant.calls

import kotlinx.serialization.Serializable
import java.util.Collections

/** The owner's objective for a single outgoing call. It does not record a business outcome. */
@Serializable
data class CallTaskBrief(
    val goal: String,
    val questions: List<String> = emptyList(),
    val context: String = "",
    val constraints: String = "",
) {
    /** Validate before dialing and detach the pending call from any mutable form inputs. */
    fun validatedSnapshot(): CallTaskBrief {
        val normalizedGoal = goal.trim()
        val normalizedContext = context.trim()
        val normalizedConstraints = constraints.trim()
        require(normalizedGoal.length in 1..MAX_GOAL_CHARS) { "\u672c\u6b21\u76ee\u6807\u9700\u4e3a 1–400 \u5b57" }
        require(questions.size <= MAX_QUESTIONS) { "\u672c\u6b21\u6700\u591a\u53ef\u6dfb\u52a0 8 \u9879\u5fc5\u95ee\u4e8b\u9879" }
        val normalizedQuestions = questions.map(String::trim)
        require(normalizedQuestions.all { it.length in 1..MAX_QUESTION_CHARS }) { "\u6bcf\u9879\u5fc5\u95ee\u4e8b\u9879\u9700\u4e3a 1–200 \u5b57" }
        require(normalizedContext.length <= MAX_CONTEXT_CHARS) { "\u672c\u6b21\u80cc\u666f\u6700\u591a 1000 \u5b57" }
        require(normalizedConstraints.length <= MAX_CONSTRAINT_CHARS) { "\u672c\u6b21\u8fb9\u754c\u6700\u591a 600 \u5b57" }
        return CallTaskBrief(normalizedGoal, Collections.unmodifiableList(normalizedQuestions),
            normalizedContext, normalizedConstraints)
    }

    override fun toString(): String = "CallTaskBrief(questions=${questions.size})"

    companion object {
        const val MAX_GOAL_CHARS = 400
        const val MAX_QUESTIONS = 8
        const val MAX_QUESTION_CHARS = 200
        const val MAX_CONTEXT_CHARS = 1_000
        const val MAX_CONSTRAINT_CHARS = 600
    }
}
