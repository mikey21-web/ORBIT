package com.orbit.assistant.browser

import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.task.TaskGate
import com.orbit.assistant.task.TaskService.Companion.isActive

/** \u6d4f\u89c8\u5668\u9875\u5e95\u90e8\u6b64\u523b\u662f\u4ec0\u4e48:\u5e73\u65f6\u7684\u8f93\u5165\u6761\u3001\u534a\u5c4f\u5bf9\u8bdd\u9762\u677f\u3001\u6536\u8d77\u6765\u7684\u5c0f\u5361\u7247\u3002 */
enum class PageAskMode { Bar, Panel, Card }

/**
 * \u5728\u6d4f\u89c8\u5668\u9875\u4e0a\u95ee Orbit \u90a3\u4e00\u5757\u600e\u4e48\u663e\u793a(\u7eaf\u903b\u8f91)\u3002[state] \u662f\u8fd9\u4e00\u9875\u7684\u5bf9\u8bdd\u91cc\u6b64\u523b\u90a3\u4ef6\u4e8b\u7684\u72b6\u6001(\u6ca1\u6709\u4e3a null),
 * [open] \u662f\u9762\u677f\u5f00\u7740(\u7528\u6237\u95ee\u4e86\u3001\u70b9\u5f00\u4e86\u5c0f\u5361\u7247\u3001Orbit \u8981\u4f60\u56de\u8bdd\u65f6\u6253\u5f00;\u7528\u6237\u6536\u8d77\u3001\u4f60\u5728\u9875\u9762\u4e0a\u52a8\u624b\u65f6\u6536\u8d77)\u3002
 * - \u9762\u677f\u5f00\u7740\u5c31\u662f\u9762\u677f;
 * - \u6536\u7740\u3001\u90a3\u4ef6\u4e8b\u8fd8\u6ca1\u7ed3\u675f:\u5e95\u90e8\u4e00\u5f20\u5c0f\u5361\u7247(\u8bf4\u5b83\u6b64\u523b\u5728\u505a\u4ec0\u4e48);\u4f60\u5728\u9875\u9762\u4e0a\u52a8\u624b\u800c\u6682\u505c\u65f6\u5361\u7247\u5199\u300c\u5df2\u6682\u505c\u300d,\u9876\u4e0a\u4e00\u6761\u300c\u4f60\u5728\u64cd\u4f5c\uff0cOrbit \u5df2\u6682\u505c · \u7ee7\u7eed\u300d;
 * - \u5176\u4f59(\u6ca1\u6709\u4efb\u52a1\u3001\u5df2\u7ecf\u7ed3\u675f\u53c8\u6536\u8d77\u6765\u4e86):\u5e73\u65f6\u7684\u8f93\u5165\u6761\u3002
 */
object PageAskModel {
    fun mode(state: TaskState?, open: Boolean): PageAskMode = when {
        open -> PageAskMode.Panel
        state != null && state.isActive() -> PageAskMode.Card
        else -> PageAskMode.Bar
    }

    /** \u4f60\u5728\u9875\u9762\u4e0a\u4eb2\u624b\u64cd\u4f5c,Orbit \u505c\u7740\u7b49\u4f60\u70b9\u300c\u7ee7\u7eed\u300d\u3002 */
    fun pausedForUser(state: TaskState?): Boolean =
        state is TaskState.Held && state.reason.code == "paused" && state.reason.why == TaskGate.USER_ON_PAGE

    /** \u9875\u9762\u56db\u5468\u4eae\u4e00\u5708\u5149\u8fb9:Orbit \u6b63\u5728\u5e72\u6d3b(\u4e0d\u662f\u5728\u7b49\u4f60\u3001\u4e0d\u662f\u6682\u505c)\u3002 */
    fun glow(state: TaskState?): Boolean = state is TaskState.Running

    /** Orbit \u8981\u4f60\u56de\u8bdd(\u56de\u7b54\u3001\u540c\u610f\u3001\u63a5\u624b\u3001\u52a8\u4e00\u4e0b\u624b):\u4ece\u522b\u7684\u72b6\u6001\u8fdb\u5230\u8fd9\u91cc\u65f6\u9762\u677f\u81ea\u5df1\u6253\u5f00\u3002 */
    fun needsYou(state: TaskState?): Boolean = when (state) {
        is TaskState.WaitingInput, is TaskState.WaitingConfirmation, is TaskState.WaitingTakeover -> true
        is TaskState.Held -> state.reason.needsYou
        else -> false
    }

    /**
     * \u72b6\u6001\u4ece [before] \u53d8\u6210 [after] \u65f6\u9762\u677f\u8be5\u600e\u4e48\u53d8:true \u6253\u5f00\u3001false \u6536\u8d77\u3001null \u4e0d\u52a8\u3002
     * \u4f60\u5728\u9875\u9762\u4e0a\u52a8\u624b\u800c\u6682\u505c\u65f6\u6536\u8d77\u6210\u5c0f\u5361\u7247(\u8ba9\u5f00\u9875\u9762);Orbit \u65b0\u8981\u4f60\u56de\u8bdd\u65f6\u6253\u5f00\u3002
     */
    fun follow(before: TaskState?, after: TaskState?): Boolean? = when {
        pausedForUser(after) && !pausedForUser(before) -> false
        needsYou(after) && !needsYou(before) -> true
        else -> null
    }
}
