package com.orbit.assistant.task

import com.orbit.assistant.core.agent.FailKind
import com.orbit.assistant.core.agent.TaskState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * \u5faa\u73af\u81ea\u5df1\u62a5\u7684\u7ec8\u6001\u4e0d\u7ecf\u53d1\u5e03\u5199\u51fa\u53bb:\u7ec8\u6001\u53ea\u7531 TaskRun.end \u5728\u8bb0\u597d\u672c\u6b21\u8fd0\u884c\u7f16\u53f7\u4e4b\u540e\u5199,
 * \u5426\u5219\u754c\u9762\u5148\u6536\u5230\u7ed3\u675f,\u62ff\u5230\u7684\u8fd0\u884c\u7f16\u53f7\u662f\u7a7a\u7684,\u5361\u7247\u4e0a\u6ca1\u6709\u300c\u67e5\u770b\u8fc7\u7a0b\u300d\u3002
 */
class TaskPublishTest {
    @Test fun loopTerminalStatesAreNotPublished() {
        assertFalse(TaskService.loopMayPublish(TaskState.Succeeded("ok")))
        assertFalse(TaskService.loopMayPublish(TaskState.Failed("x", FailKind.GaveUp)))
        assertFalse(TaskService.loopMayPublish(TaskState.Cancelled))
        assertFalse(TaskService.loopMayPublish(TaskState.Idle))
        assertTrue(TaskService.loopMayPublish(TaskState.Running(1, "\u770b\u5c4f\u5e55", "phone_observe")))
        assertTrue(TaskService.loopMayPublish(TaskState.WaitingInput("\u54ea\u4e2a?", null)))
    }
}
