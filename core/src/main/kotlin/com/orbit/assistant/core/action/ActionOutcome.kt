package com.orbit.assistant.core.action

import com.orbit.assistant.core.prompt.Feedback
import com.orbit.assistant.core.safety.guard.GuardVerdict
import com.orbit.assistant.core.safety.gate.IrrevAction
import com.orbit.assistant.core.safety.gate.Irreversible
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import com.orbit.assistant.core.tool.ToolExecution
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** \u4e00\u6b21\u52a8\u4f5c\u8d70\u5b8c\u6267\u884c\u5165\u53e3\u7684\u7ed3\u5c40\u3002 */
sealed interface ActionOutcome {
    /** \u6267\u884c\u524d\u7684\u5b88\u536b\u7ed3\u8bba\u3002 */
    val before: List<GuardVerdict>

    /**
     * \u6ca1\u6709\u6267\u884c\u3002[code]:guard_stopped / guard_warning / confirmation_required / confirmation_mismatch / confirmation_declined /
     * approval_unavailable / target_unresolved / own_app\u3002
     * [content] \u662f\u4ea4\u7ed9\u8fd9\u6b21\u8c03\u7528\u65b9\u7684\u7ed3\u679c(\u811a\u672c\u5b50\u6b65\u3001\u6a21\u578b\u5355\u6b65\u7167\u5b83\u56de;\u6279\u548c\u56de\u653e\u6309 [code] \u81ea\u5df1\u8bf4\u660e)\u3002
     */
    data class Refused(
        val code: String, val content: JsonObject, override val before: List<GuardVerdict>, val hit: Irreversible? = null,
    ) : ActionOutcome

    /**
     * \u6267\u884c\u4e86\u3002[exec] \u662f\u6700\u7ec8\u7ed3\u679c(\u6a21\u578b\u5355\u6b65\u53ef\u80fd\u5df2\u6362\u6210\u7b49\u7528\u6237\u4e4b\u540e\u7684\u7ed3\u679c\u6216\u6838\u67e5\u9000\u56de);[after] \u662f\u6267\u884c\u540e\u7684\u5b88\u536b\u7ed3\u8bba
     * (\u9875\u9762\u811a\u672c\u7684\u5b50\u6b65\u7ed3\u8bba\u6392\u5728\u524d\u9762);[content] \u662f\u4ea4\u7ed9\u6a21\u578b\u3001\u4e5f\u8bb0\u8fdb\u8fd0\u884c\u8bb0\u5f55\u7684\u5185\u5bb9\u3002
     * [shotId]\u3001[picture]:[Frames.Caller] \u65f6\u7559\u7ed9\u8c03\u7528\u65b9\u5b58\u7684\u753b\u9762;[seen] \u662f\u8bb0\u8def\u7ebf\u951a\u70b9\u65f6\u52a8\u4f5c\u540e\u8bfb\u7684\u4e00\u5c4f(\u6ca1\u8bfb\u4e3a null)\u3002
     */
    data class Ran(
        val exec: ToolExecution, override val before: List<GuardVerdict>, val after: List<GuardVerdict>, val content: JsonObject,
        val durationMs: Long, val shotId: Int? = null, val picture: ByteArray? = null, val seen: ScreenSnapshot? = null,
    ) : ActionOutcome {
        val verdicts: List<GuardVerdict> get() = before + after
    }

    /** \u7b49\u7528\u6237\u65f6\u4efb\u52a1\u88ab\u53d6\u6d88\u4e86\u3002 */
    data class Cancelled(override val before: List<GuardVerdict>) : ActionOutcome
}

/** \u8fd9\u6b21\u8c03\u7528\u5bf9\u8c03\u7528\u65b9\u7684\u7ed3\u679c:\u6267\u884c\u4e86\u5c31\u662f\u6267\u884c\u7ed3\u679c,\u6ca1\u6267\u884c\u5c31\u662f\u62d2\u7edd\u8bf4\u660e\u3002 */
fun ActionOutcome.execution(): ToolExecution = when (this) {
    is ActionOutcome.Ran -> exec
    is ActionOutcome.Refused -> ToolExecution(content)
    is ActionOutcome.Cancelled -> ToolExecution(buildJsonObject { put("ok", false); put("error", "cancelled"); put("executed", false) })
}

/** \u88ab\u62e6\u4e0b\u65f6\u4ea4\u7ed9\u8c03\u7528\u65b9\u7684\u8bf4\u660e,\u6309\u6765\u6e90\u7684\u8bf4\u6cd5\u5199\u3002 */
internal object Refusals {
    const val SINGLE_USE = "One approval lets through only the next matching action, and that action uses it up whether it succeeds or not."
    const val OWN_APP = "own_app"
    const val PAYMENT_TAKEOVER = "The user completes payment with their own hands; do not use request_confirmation: after opening the payment page, call hand_to_user(reason=payment), " +
        "with item as the product (variant, quantity), amount as the amount due shown on screen, and address as the delivery address."

    fun content(code: String, style: RefusalStyle, before: List<GuardVerdict>, hit: Irreversible?, reason: String?): JsonObject = when (style) {
        // \u6a21\u578b\u5355\u6b65\u88ab\u5b88\u536b\u53eb\u505c\u65f6\u4efb\u52a1\u5c31\u6b64\u7ed3\u675f,\u7528\u4e0d\u5230\u8bf4\u660e
        RefusalStyle.Model -> if (code == "approval_unavailable") notRun(code,
            "This step spends money, but this run cannot collect the user's approval. The action was not run. " +
                "Do not retry this action in this run; explain the limitation to the user.") {
            hit?.let { put("action", it.action.name); put("matched", it.matched) }
            put("counts_as_failure", false)
        } else if (hit == null) notRun(code, if (code == OWN_APP) Feedback["own_app"] else code) else {
            val blocked = if (reason != null) mismatch(hit, reason) else required(hit)
            if (before.isEmpty()) blocked else JsonObject(blocked + ("guard" to JsonArray(before.map { it.toJson() })))
        }
        RefusalStyle.Script -> {
            val message = when (code) {
                "guard_stopped" -> "Orbit's operation guard stopped the task."
                "guard_warning" -> "Orbit's operation guard flagged this action; it was not run."
                "confirmation_required" -> "this step spends money (${hit?.matched})"
                "confirmation_mismatch" -> "this payment step (${hit?.matched}) does not match what the user approved ($reason)"
                "approval_unavailable" -> "this step spends money and this run cannot get the user's approval; the action was not run"
                "target_unresolved" -> "that ref is not on the latest snapshot; call orbit.snapshot() again"
                OWN_APP -> Feedback["own_app"]
                else -> error("unknown refusal $code")
            }
            notRun(code, message) { hit?.let { put("action", it.action.name); put("matched", it.matched) } }
        }
        RefusalStyle.Code -> notRun(code, code)
    }

    /** \u8981\u7528\u6237\u540c\u610f\u7684\u4e00\u6b65(\u4e0d\u5728\u5c4f\u4e0a\u3001\u5de5\u5177\u58f0\u660e\u8981\u95ee\u7684),\u8fd9\u6b21\u8fd0\u884c\u5374\u95ee\u4e0d\u5230\u4eba\u3002 */
    fun unavailable(): JsonObject = buildJsonObject {
        put("ok", false); put("error", "approval_unavailable"); put("message", Feedback["approval.unavailable"])
        put("executed", false); put("recoverable", false); put("counts_as_failure", false)
    }

    private fun required(hit: Irreversible) = buildJsonObject {
        put("ok", false); put("error", "confirmation_required")
        put("action", hit.action.name); put("matched", hit.matched)
        put("message", if (hit.action == IrrevAction.pay) "This step is a payment, so it was not run. $PAYMENT_TAKEOVER"
            else "This step spends money (${hit.action.name}), so it was not run. First call request_confirmation saying where, what is bought and how much it costs, and do it after the user approves. $SINGLE_USE")
        put("recoverable", true); put("counts_as_failure", false)
    }

    private fun mismatch(hit: Irreversible, reason: String) = buildJsonObject {
        put("ok", false); put("error", "confirmation_mismatch")
        put("action", hit.action.name); put("matched", hit.matched); put("reason", reason)
        put("message", "This step does not match the action the user approved ($reason). That approval is void, and this step was not run. " +
            "If it still needs doing, call request_confirmation again describing this step truthfully, and do it right after the user approves.")
        put("recoverable", true); put("counts_as_failure", false)
    }

    private fun notRun(error: String, message: String, extra: JsonObjectBuilder.() -> Unit = {}) = buildJsonObject {
        put("ok", false); put("error", error); put("message", message); put("executed", false)
        extra()
    }
}
