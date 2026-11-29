package com.orbit.assistant.task

import com.orbit.assistant.core.agent.FailKind
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.settings.ProviderConfig
import com.orbit.assistant.settings.Provider
import org.junit.Assert.assertEquals
import org.junit.Test

class RetestHintTest {
    private val untested = Provider("p1", "Local", ProviderConfig.Kind.OpenAiCompat, "http://127.0.0.1:8000/v1", models = emptyList())
    private val hint = { name: String -> "retest $name" }

    /** \u6a21\u578b\u5931\u8d25\u3001\u4e3b\u6a21\u578b\u6ca1\u6d4b\u8bd5\u901a\u8fc7:\u539f\u56e0\u540e\u9762\u53e6\u8d77\u4e00\u884c\u6307\u5411\u90a3\u5bb6\u7684\u300c\u91cd\u65b0\u6d4b\u8bd5\u300d\u3002 */
    @Test fun modelFailureWithUntestedMainPointsToRetest() {
        val end = RetestHint.apply(TaskState.Failed("\u627e\u4e0d\u5230\u8be5\u6a21\u578b\u3002", FailKind.Model), untested, hint)
        assertEquals(TaskState.Failed("\u627e\u4e0d\u5230\u8be5\u6a21\u578b\u3002\nretest Local", FailKind.Model), end)
    }

    /** \u4e3b\u6a21\u578b\u6d4b\u8fc7\u4e86\u3001\u6216\u4e0d\u662f\u6a21\u578b\u7684\u95ee\u9898:\u539f\u6837\u8fd4\u56de\u3002 */
    @Test fun otherEndsStayAsTheyAre() {
        val model = TaskState.Failed("\u627e\u4e0d\u5230\u8be5\u6a21\u578b\u3002", FailKind.Model)
        assertEquals(model, RetestHint.apply(model, null, hint))
        val guard = TaskState.Failed("\u5df2\u5b89\u5168\u505c\u6b62\u3002", FailKind.Guard)
        assertEquals(guard, RetestHint.apply(guard, untested, hint))
        assertEquals(TaskState.Cancelled, RetestHint.apply(TaskState.Cancelled, untested, hint))
    }
}
