package com.orbit.assistant.task

import com.orbit.assistant.core.agent.FailKind
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.settings.Provider

/**
 * \u4efb\u52a1\u56e0\u6a21\u578b\u5931\u8d25,\u800c\u4e3b\u6a21\u578b\u5728\u5b83\u90a3\u5bb6\u8fd8\u6ca1\u6d4b\u8bd5\u901a\u8fc7\u65f6([untested],\u89c1 [com.orbit.assistant.settings.ProviderStore.untestedMainProvider]):
 * \u5728\u539f\u56e0\u540e\u9762\u53e6\u8d77\u4e00\u884c,\u6307\u5411\u90a3\u5bb6\u7684\u300c\u91cd\u65b0\u6d4b\u8bd5\u300d([hint] \u62ff\u670d\u52a1\u5546\u540d\u5b57\u7ed9\u51fa\u8fd9\u4e00\u53e5)\u3002\u522b\u7684\u7ed3\u5c40\u539f\u6837\u8fd4\u56de\u3002
 */
internal object RetestHint {
    fun apply(end: TaskState, untested: Provider?, hint: (String) -> String): TaskState =
        if (end is TaskState.Failed && end.kind == FailKind.Model && untested != null) {
            end.copy(reason = end.reason + "\n" + hint(untested.name))
        } else end
}
