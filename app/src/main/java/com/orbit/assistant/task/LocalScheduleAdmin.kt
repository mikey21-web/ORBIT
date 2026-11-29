package com.orbit.assistant.task

import android.content.Context
import com.orbit.assistant.core.trigger.ScheduleAdmin
import com.orbit.assistant.core.trigger.TriggerDefinition
import com.orbit.assistant.core.trigger.EditedSchedule

class LocalScheduleAdmin internal constructor(
    private val plans: () -> List<TriggerDefinition>,
    private val changeEnabled: (String, Boolean) -> Boolean,
    private val delete: (String) -> Unit,
    private val changeTime: (String, Long) -> Unit,
    private val executeNow: (String) -> Unit,
    private val editPlan: (String, String, (TriggerDefinition) -> TriggerDefinition) -> EditedSchedule? = { _, _, _ -> null },
) : ScheduleAdmin {
    constructor(context: Context) : this(
        { TriggerRuntime.list(context) },
        { id, enabled -> TriggerRuntime.setEnabled(context, id, enabled) },
        { id -> TriggerRuntime.remove(context, id) },
        { id, atMs -> TriggerRuntime.reschedule(context, id, atMs) },
        { id -> TriggerRuntime.runNow(context, id) },
        { thread, id, change -> TriggerRuntime.edit(context, thread, id, change) },
    )

    // \u8ba1\u5212\u6309\u8bbe\u5907\u5168\u5c40\u53ef\u89c1,\u4e0d\u6309\u5bf9\u8bdd\u8fc7\u6ee4:\u62bd\u5c49\u91cc\u624b\u52a8\u5efa\u7684\u8ba1\u5212\u5404\u6302\u5728\u4e00\u4e2a\u65b0\u5efa\u5bf9\u8bdd\u4e0b,\u6309\u5bf9\u8bdd\u8fc7\u6ee4\u4f1a\u8ba9 AI \u5728\u522b\u7684\u5bf9\u8bdd\u91cc list \u4e0d\u5230(#478)
    override fun list(threadId: String): List<TriggerDefinition> = plans()

    private fun owned(threadId: String, id: String): Boolean = list(threadId).any { it.id == id }

    override fun setEnabled(threadId: String, id: String, enabled: Boolean): Boolean {
        if (!owned(threadId, id)) return false
        return changeEnabled(id, enabled)
    }

    override fun remove(threadId: String, id: String): Boolean {
        if (!owned(threadId, id)) return false
        delete(id)
        return true
    }

    override fun reschedule(threadId: String, id: String, atMs: Long): Boolean {
        if (!owned(threadId, id)) return false
        changeTime(id, atMs)
        return true
    }

    override fun runNow(threadId: String, id: String): Boolean {
        if (!owned(threadId, id)) return false
        executeNow(id)
        return true
    }

    override fun edit(threadId: String, id: String, change: (TriggerDefinition) -> TriggerDefinition): EditedSchedule? {
        // \u7f16\u8f91\u8981\u7528\u8ba1\u5212\u81ea\u5df1\u6240\u5c5e\u7684\u5bf9\u8bdd(\u5168\u5c40\u540e\u4e0d\u518d\u62ff\u5f53\u524d\u5bf9\u8bdd\u7684 threadId \u53bb\u5339\u914d)
        val own = plans().firstOrNull { it.id == id }?.threadId ?: return null
        return editPlan(own, id, change)
    }
}
