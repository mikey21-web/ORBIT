package com.orbit.assistant.task

import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.safety.gate.ConfirmationRequest
import com.orbit.assistant.core.cap.phone.OperatingPace

/**
 * \u8bc4\u6d4b\u8dd1\u5668\u7528\u7684\u94a9\u5b50\u3002\u53ea\u5728\u6d4b\u8bd5\u91cc\u8bbe\u7f6e;\u4ea7\u54c1\u4ee3\u7801\u91cc\u5168\u662f\u9ed8\u8ba4\u503c,\u884c\u4e3a\u4e0d\u53d8\u3002
 * \u8fdb\u7a0b\u91cc\u4e00\u4efd(\u89c1 [TaskEnvironment]),\u540c\u65f6\u8dd1\u7684\u51e0\u4e2a\u4efb\u52a1\u5171\u7528(\u81ea\u52a8\u56de\u7b54\u53ea\u770b\u63d0\u95ee\u672c\u8eab,\u5bf9\u54ea\u4e2a\u4efb\u52a1\u90fd\u4e00\u6837)\u3002
 */
class EvalHooks {
    /** \u8ffd\u95ee(ask_user)\u7684\u81ea\u52a8\u56de\u7b54;\u8fd4\u56de null \u6216\u7a7a\u767d\u8868\u793a\u4e0d\u7b54,\u4efb\u52a1\u4e00\u76f4\u7b49\u5230\u8bc4\u6d4b\u8d85\u65f6\u3002 */
    @Volatile var autoAnswer: ((prompt: String, options: List<String>?) -> String?)? = null

    /** \u9047\u5230\u63a5\u7ba1\u65f6\u8bc4\u6d4b\u8dd1\u5668\u600e\u4e48\u505a:cancel(\u53d6\u6d88\u4efb\u52a1,\u8bb0\u4e3a takeover)\u6216 wait(\u7b49\u4eba\u5904\u7406)\u3002\u7531\u8dd1\u5668\u8bfb\u53d6\u3002 */
    @Volatile var onTakeover: String = "cancel"

    /** \u5355\u9898\u6b65\u6570\u4e0a\u9650;null \u7528 Agent \u7684\u9ed8\u8ba4\u503c\u3002 */
    @Volatile var maxSteps: Int? = null

    /**
     * \u786e\u8ba4\u5173\u5361\u7684\u81ea\u52a8\u56de\u7b54;\u975e\u7a7a\u65f6\u4e0d\u7b49\u7528\u6237,\u76f4\u63a5\u7528\u5b83\u7684\u7ed3\u679c(\u8bc4\u6d4b\u91cc\u6052\u4e3a false:\u7edd\u4e0d\u771f\u7684\u53d1\u9001\u3001\u5220\u9664\u3001\u4e0b\u5355)\u3002
     * \u5173\u5361\u7167\u5e38\u8bb0\u4e8b\u4ef6,\u5361\u7247\u5185\u5bb9\u7559\u7ed9\u8bc4\u6d4b\u6838\u5bf9\u3002
     */
    @Volatile var autoDecideConfirmation: ((ConfirmationRequest) -> Boolean)? = null

    /** \u8d77\u8349\u51fa\u7684\u6280\u80fd\u8349\u7a3f\u76f4\u63a5\u6536\u4e0b(\u8bc4\u6d4b\u7684\u8bad\u7ec3\u8f6e)\u3002 */
    @Volatile var autoApproveSkillDrafts: Boolean = false

    /** \u8986\u76d6\u300c\u4ece\u529e\u6210\u7684\u4efb\u52a1\u91cc\u5b66\u6280\u80fd\u300d\u5f00\u5173;null \u7528\u8bbe\u7f6e\u91cc\u7684\u3002\u8bc4\u6d4b\u9ed8\u8ba4\u5173(EvalRunTest \u8bbe false),\u53ea\u6709\u8bad\u7ec3\u8f6e\u6253\u5f00\u3002 */
    @Volatile var learnSkills: Boolean? = null

    /** \u8986\u76d6\u300c\u81ea\u52a8\u8bb0\u4f4f\u6211\u8bf4\u8fc7\u7684\u4e8b\u300d\u5f00\u5173;null \u7528\u8bbe\u7f6e\u91cc\u7684\u3002\u8bc4\u6d4b\u9ed8\u8ba4\u5173,\u53ea\u6709\u8bb0\u5fc6\u9898\u96c6\u6253\u5f00\u3002 */
    @Volatile var rememberMemory: Boolean? = null

    /** \u8986\u76d6\u8bbe\u7f6e\u91cc\u7684\u64cd\u4f5c\u8282\u594f;null \u7528\u8bbe\u7f6e\u91cc\u7684\u3002\u8bc4\u6d4b\u548c\u771f\u673a\u9a8c\u6536\u9ed8\u8ba4\u7528\u300c\u5feb\u300d,\u6309\u53c2\u6570\u624d\u6362\u6210\u522b\u7684\u3002 */
    @Volatile var operatingPace: OperatingPace? = null

    fun reset() {
        operatingPace = null
        autoApproveSkillDrafts = false
        learnSkills = null
        rememberMemory = null
        autoAnswer = null
        onTakeover = "cancel"
        maxSteps = null
        autoDecideConfirmation = null
    }

    internal fun answerFor(state: TaskState): String? {
        val s = state as? TaskState.WaitingInput ?: return null
        return autoAnswer?.invoke(s.prompt, s.options)?.trim()?.takeIf { it.isNotEmpty() }
    }

    internal fun decisionFor(state: TaskState): Boolean? {
        val s = state as? TaskState.WaitingConfirmation ?: return null
        return autoDecideConfirmation?.invoke(s.request)
    }
}
