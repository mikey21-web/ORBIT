package com.orbit.assistant.core.action

import com.orbit.assistant.core.safety.gate.IrrevAction
import com.orbit.assistant.core.safety.gate.Irreversible
import com.orbit.assistant.core.safety.gate.IrreversibleDetector
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import com.orbit.assistant.core.screen.uistate.UiElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import com.orbit.assistant.core.tool.Verb

/**
 * \u4e00\u4e2a\u52a8\u4f5c\u7684\u98ce\u9669\u3002[hit] \u662f\u4e0d\u53ef\u9006\u5224\u5b9a\u7684\u7ed3\u679c(\u4e0d\u7528\u5224\u6216\u6ca1\u547d\u4e2d\u4e3a null);[screen] \u662f\u5224\u5b9a\u6240\u4f9d\u636e\u7684\u90a3\u4e00\u5c4f,\u7528\u5230\u65f6\u624d\u8bfb\u3002
 * \u5de5\u5177\u81ea\u5df1\u58f0\u660e\u98ce\u9669\u4e4b\u540e\u6362\u6389\u5b9e\u73b0\u5373\u53ef,\u5224\u5b9a\u548c\u5ba1\u6279\u4e0d\u7528\u6539\u3002
 */
fun interface RiskJudge {
    fun assess(verb: Verb?, hit: Irreversible?, screen: () -> ScreenSnapshot?): Risk
}

/** \u6309\u73b0\u6709\u7684\u4e0d\u53ef\u9006\u5224\u5b9a\u548c\u8bfb\u5c4f\u4fe1\u53f7\u5206\u7ea7;\u82b1\u4e0d\u82b1\u94b1\u6309\u52a8\u4f5c\u7c7b\u522b\u548c\u5c4f\u4e0a\u7684\u91d1\u989d\u8ba4,\u4e0d\u6309 App\u3002 */
object ClassifiedRisk : RiskJudge {
    /** \u6539\u754c\u9762\u4e0a\u4e1c\u897f\u7684\u52a8\u4f5c;\u5176\u4f59\u5199\u64cd\u4f5c(\u8fd4\u56de\u3001\u6ed1\u52a8\u3001\u6253\u5f00 App\u3001\u6253\u5f00\u7f51\u5740)\u53ea\u662f\u5728\u754c\u9762\u95f4\u79fb\u52a8\u3002 */
    private val CHANGE_VERBS = setOf(Verb.Tap, Verb.TypeText, Verb.ClearText, Verb.PressKey, Verb.Upload, Verb.Interact)

    /** \u8fd9\u4e2a\u52a8\u4f5c\u4f1a\u6539\u754c\u9762\u4e0a\u7684\u4e1c\u897f(\u4e0d\u53ea\u662f\u5728\u754c\u9762\u95f4\u79fb\u52a8);\u4e0d\u53ef\u9006\u3001\u5bf9\u5916\u7684\u52a8\u4f5c\u4e5f\u90fd\u662f\u8fd9\u51e0\u79cd\u52a8\u4f5c\u505a\u51fa\u6765\u7684\u3002 */
    fun changesState(verb: Verb?): Boolean = verb in CHANGE_VERBS

    override fun assess(verb: Verb?, hit: Irreversible?, screen: () -> ScreenSnapshot?): Risk {
        val level = when (hit?.action) {
            null -> if (verb in CHANGE_VERBS) ActionRisk.Change else ActionRisk.Read
            IrrevAction.send, IrrevAction.submit -> ActionRisk.External
            IrrevAction.pay, IrrevAction.order, IrrevAction.delete -> ActionRisk.Irreversible
            IrrevAction.other -> ActionRisk.Unknown
        }
        if (hit == null) return Risk(level)
        // \u91d1\u989d\u662f\u9875\u9762\u5185\u5bb9,\u4e0d\u7b49\u4e8e\u8fd9\u4e00\u6b65\u8981\u82b1\u94b1\u3002\u660e\u786e\u4ed8\u6b3e/\u4e0b\u5355\u59cb\u7ec8\u62e6;\u5176\u4f59\u52a8\u4f5c\u8981\u6709\u5408\u8ba1\u6216\u4ed8\u6b3e\u9762\u677f\u7b49\u5e94\u4ed8\u4e0a\u4e0b\u6587\u3002
        val payment = when (hit.action) {
            IrrevAction.pay, IrrevAction.order -> true
            IrrevAction.send, IrrevAction.submit -> false
            else -> screen()?.let(IrreversibleDetector::hasPayableAmount) == true
        }
        return Risk(level, payment)
    }

    /** \u52a8\u4f5c\u843d\u5728\u54ea\u4e2a\u5143\u7d20\u4e0a:\u5e26\u7f16\u53f7\u7684\u6309\u7f16\u53f7\u627e,\u6253\u5b57\u843d\u5728\u6709\u7126\u70b9\u7684\u8f93\u5165\u6846,\u5750\u6807\u70b9\u51fb\u53d6\u5305\u542b\u8be5\u70b9\u7684\u6700\u5c0f\u5143\u7d20\u3002 */
    fun target(verb: Verb?, args: JsonObject, s: ScreenSnapshot): UiElement? {
        fun str(k: String) = (args[k] as? JsonPrimitive)?.contentOrNull
        str("ref")?.let { ref -> return s.elements.firstOrNull { it.ref == ref } }
        if (verb == Verb.TypeText || verb == Verb.ClearText) return s.elements.firstOrNull { it.focused && it.editable }
        val x = str("x")?.toDoubleOrNull() ?: return null
        val y = str("y")?.toDoubleOrNull() ?: return null
        return s.elements.filter { e -> e.bounds.size == 4 && x >= e.bounds[0] && x <= e.bounds[2] && y >= e.bounds[1] && y <= e.bounds[3] }
            .minByOrNull { (it.bounds[2] - it.bounds[0]).toLong() * (it.bounds[3] - it.bounds[1]) }
    }
}
