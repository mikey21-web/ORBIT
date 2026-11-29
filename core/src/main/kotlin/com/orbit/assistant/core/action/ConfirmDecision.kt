package com.orbit.assistant.core.action

import com.orbit.assistant.core.safety.gate.ConfirmationGate
import com.orbit.assistant.core.safety.gate.ConfirmationRequest
import com.orbit.assistant.core.safety.gate.IrrevAction
import com.orbit.assistant.core.safety.gate.Irreversible
import com.orbit.assistant.core.safety.gate.IrreversibleDetector
import com.orbit.assistant.core.safety.gate.Permit
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import com.orbit.assistant.core.screen.uistate.interfaces
import com.orbit.assistant.core.tool.ToolDispatcher
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import com.orbit.assistant.core.tool.Verb
import com.orbit.assistant.core.run.RunProvenance

/** \u4e00\u6b21\u52a8\u4f5c\u6267\u884c\u524d\u7684\u5ba1\u6279\u7ed3\u8bba\u3002 */
sealed interface Decision {
    /** \u4e0d\u7528\u5224,\u6216\u5224\u8fc7\u653e\u884c(\u542b\u4ed8\u6b3e\u65f6\u7528\u6237\u7684\u540c\u610f\u5bf9\u4e0a\u4e86)\u3002 */
    data object Clear : Decision
    /** \u653e\u884c,\u4f46\u627e\u4e0d\u5230\u70b9\u5728\u54ea\u4e2a\u5143\u7d20\u4e0a:\u8fd0\u884c\u8bb0\u5f55\u91cc\u7559\u75d5\u3002 */
    data class Traced(val detail: String) : Decision
    /** \u627e\u4e0d\u5230\u70b9\u5728\u54ea\u4e2a\u5143\u7d20\u4e0a,\u8fd9\u4e00\u6765\u6e90\u4e0d\u76f2\u70b9\u3002 */
    data object Unresolved : Decision
    /**
     * \u8fd9\u4e00\u6b65\u8981\u7528\u6237\u8fd9\u4e00\u6b21\u7684\u540c\u610f(\u82b1\u94b1,\u6216 [ask] \u4e0d\u4e3a\u7a7a\u65f6\u662f\u5de5\u5177\u58f0\u660e\u8981\u95ee\u7684\u4e0d\u5728\u5c4f\u4e0a\u7684\u4e00\u6b65),\u6ca1\u6709\u53ef\u7528\u7684\u3002
     * \u6709 [ask] \u65f6\u8c03\u7528\u65b9\u80fd\u95ee\u4eba\u5c31\u5f53\u573a\u95ee(\u89c1 [FollowUp.approve])\u3002
     */
    data class Required(val hit: Irreversible, val ask: ConfirmationRequest? = null) : Decision
    /** \u6709\u540c\u610f,\u4f46\u548c\u8fd9\u4e00\u6b65\u5bf9\u4e0d\u4e0a;\u90a3\u6b21\u540c\u610f\u5df2\u4f5c\u5e9f\u3002 */
    data class Mismatch(val hit: Irreversible, val reason: String) : Decision
    /** \u8981\u82b1\u94b1,\u672c\u6b21\u8fd0\u884c\u5374\u95ee\u4e0d\u5230\u624b\u673a\u65c1\u7684\u7528\u6237,\u76f4\u63a5\u62d2\u7edd\u3002 */
    data class Denied(val hit: Irreversible) : Decision
    /** \u4f5c\u7528\u5728 Orbit \u81ea\u5df1\u8eab\u4e0a,\u4e0d\u505a\u3002 */
    data object OwnApp : Decision
}

/**
 * \u4e0d\u53ef\u9006\u5224\u5b9a\u3001\u5ba1\u6279\u4e0e\u540c\u610f\u6838\u5bf9\u3002\u6574\u4e2a\u4ee3\u7801\u5e93\u91cc\u53ea\u6709\u8fd9\u91cc\u8c03\u7528 [IrreversibleDetector] \u7684\u5224\u5b9a\u548c [ConfirmationGate.permits]
 * (\u6709\u6d4b\u8bd5\u5b88\u7740),\u5404\u6765\u6e90\u53ea\u5728 [OriginPolicy] \u91cc\u5199\u660e\u54ea\u91cc\u4e0d\u540c;\u95ee\u4e0d\u95ee\u7531 [ApprovalPolicy.decide] \u5b9a(\u4ed8\u6b3e\u548c\u5de5\u5177\u58f0\u660e\u8981\u95ee\u7684\u95ee)\u3002
 */
class ConfirmDecision(
    private val tools: ToolDispatcher,
    private val confirmations: ConfirmationGate?,
    private val approvals: ApprovalSettings = ApprovalSettings.ASK,
    private val risks: RiskJudge = ClassifiedRisk,
    private val recorder: ActionRecorder? = null,
    private val provenance: RunProvenance = RunProvenance(),
    /** \u5f00\u5de5\u5c31\u662f\u81ea\u4e3b\u6267\u884c(\u6ca1\u6709\u786e\u8ba4\u5173\u5361):\u4ed8\u6b3e\u4e5f\u4e0d\u95ee,\u754c\u9762\u76ee\u6807\u731c\u6d4b\u4e5f\u4e0d\u963b\u65ad\u52a8\u4f5c;\u4e2d\u9014\u6362\u6210\u81ea\u4e3b\u770b [ApprovalSettings.autonomous]\u3002 */
    private val autonomous: Boolean = false,
    /** Orbit \u81ea\u5df1\u7684\u5305\u540d:\u4f5c\u7528\u5728\u5b83\u4e0a\u9762\u7684\u5199\u64cd\u4f5c\u4e00\u5f8b\u4e0d\u505a(\u4e0d\u81ea\u5df1\u7ed9\u81ea\u5df1\u70b9\u540c\u610f\u3001\u6539\u8bbe\u7f6e)\u3002 */
    private val selfPackage: String? = null,
) {
    /**
     * \u521a\u5224\u8fc7\u7684\u8fd9\u4e00\u6b65\u662f\u5bf9\u5916\u52a8\u4f5c(\u53d1\u9001\u3001\u63d0\u4ea4:\u5224\u5b9a\u547d\u4e2d\u3001\u653e\u884c\u540e\u8981\u505a\u7684)\u65f6\u5b83\u6240\u5728\u7684\u7f51\u7ad9\u6216 App(\u89c1 [OutwardPacing.siteOf]),
     * \u6267\u884c\u5165\u53e3\u636e\u6b64\u548c\u4e0a\u4e00\u6b21\u5bf9\u5916\u52a8\u4f5c\u9694\u5f00;\u4e0d\u662f\u4e3a null\u3002\u81ea\u4e3b\u6267\u884c\u65f6\u4e5f\u8ba4(\u6309\u6a21\u578b\u624b\u91cc\u90a3\u4e00\u5c4f\u5224,\u4e0d\u53e6\u8bfb\u5c4f),\u8282\u594f\u4e0d\u56e0\u6b64\u5931\u6548\u3002
     */
    var outwardSite: String? = null
        private set

    /** \u5224\u5b9a\u653e\u5728\u9501\u5c4f\u7b49\u5f85\u4e4b\u540e:\u6309\u6b64\u523b\u91cd\u65b0\u8bfb\u7684\u4e00\u5c4f\u5224\u3002 */
    suspend fun judge(tool: String, args: JsonObject, origin: Origin): Decision {
        outwardSite = null
        if (autonomous || approvals.autonomous()) {
            val target = tools.gateTarget(tool)
            if (IrreversibleDetector.needsCheck(target, args)) {
                val aim = tools.interfaces.actionTarget(tools.declared(tool), args)
                outwardSite = outward(IrreversibleDetector.classify(target, aim.args, aim.aimed), aim.aimed)
            }
            return Decision.Clear
        }
        val policy = origin.policy
        val target = tools.gateTarget(tool)
        // \u8fd9\u4e00\u6b65\u843d\u5728\u54ea\u91cc\u7531\u754c\u9762\u4e00\u4fa7\u7ed9\u51fa;\u70b9\u770b\u56fe\u627e\u5230\u7684 @vN \u65f6\u53c2\u6570\u5df2\u6362\u6210\u5b83\u767b\u8bb0\u7684\u5750\u6807\u548c\u627e\u7684\u6587\u5b57
        val aim = tools.interfaces.actionTarget(tools.declared(tool), args)
        val checked = aim.args
        if (ownApp(tool, args, aim.aimed)) return Decision.OwnApp
        tools.approvalRisk(tool, checked)?.let { declared ->
            return approve(tool, checked, origin, null, declared, null, null, null) ?: Decision.Clear
        }
        if (confirmations == null && !policy.judgeWithoutGate) return Decision.Clear
        val verb = tools.verb(tool)
        val typing = if (verb == Verb.TypeText) (args["text"] as? JsonPrimitive)?.contentOrNull else null
        // \u6ca1\u6709\u53ef\u5224\u7684\u4e0d\u53ef\u9006\u5b57\u6837\u7684\u52a8\u4f5c(\u4e00\u822c\u6539\u52a8\u3001\u754c\u9762\u95f4\u79fb\u52a8)\u4e0d\u82b1\u94b1,\u4e0d\u7528\u95ee
        if (!IrreversibleDetector.needsCheck(target, args)) return Decision.Clear
        val snap = aim.aimed
        val fresh = aim.now()
        if (ownApp(tool, args, fresh)) return Decision.OwnApp
        // \u590d\u770b\u786e\u8ba4\u8fc7\u7684\u6240\u89c1\u6587\u5b57(@vN \u624d\u6709):\u8bfb\u5c4f\u91cc\u6ca1\u6709\u6587\u5b57\u65f6(\u81ea\u7ed8\u754c\u9762)\u4ed8\u6b3e\u7684\u540c\u610f\u6309\u5b83\u6838\u5bf9\u8c61
        val seen = aim.seen
        val hit = IrreversibleDetector.classify(target, checked, snap, fresh)
        val risk = risks.assess(verb, hit) { fresh ?: snap }
        outwardSite = outward(hit, fresh ?: snap)
        approve(tool, checked, origin, hit, risk, fresh ?: snap, typing, seen)?.let { return it }
        if (hit != null || !IrreversibleDetector.unresolved(target, checked, snap, fresh)) return Decision.Clear
        return if (policy.refuseUnresolved) Decision.Unresolved else Decision.Traced(unresolvedDetail(args, aim.readAgeMs, fresh != null))
    }

    /** \u547d\u4e2d\u7684\u662f\u53d1\u9001\u3001\u63d0\u4ea4\u65f6\u8fd9\u4e00\u5c4f\u7684\u7f51\u7ad9\u6216 App\u3002 */
    private fun outward(hit: Irreversible?, screen: ScreenSnapshot?): String? =
        if (hit?.action == IrrevAction.send || hit?.action == IrrevAction.submit) OutwardPacing.siteOf(screen?.packageName, screen?.web != null) else null

    /** \u5199\u64cd\u4f5c\u4f5c\u7528\u5728 Orbit \u81ea\u5df1\u8eab\u4e0a:\u5c4f\u4e0a\u662f Orbit,\u6216\u8981\u6253\u5f00 Orbit(\u542b\u5b83\u7684\u5e94\u7528\u8be6\u60c5\u9875)\u3002 */
    private fun ownApp(tool: String, args: JsonObject, screen: ScreenSnapshot?): Boolean {
        val self = selfPackage ?: return false
        if (!tools.writesScreen(tool)) return false
        if (screen?.packageName == self) return true
        return listOf("package", "uri").any { k -> (args[k] as? JsonPrimitive)?.contentOrNull?.let { self in it } == true }
    }

    /** \u6309\u6765\u6e90\u5224;\u8981\u82b1\u94b1\u65f6\u6838\u5bf9\u7528\u6237\u7684\u4e00\u6b21\u6027\u540c\u610f\u3002\u653e\u884c\u4e3a null\u3002 */
    private fun approve(
        tool: String, checked: JsonObject, origin: Origin, hit: Irreversible?, risk: Risk, screen: ScreenSnapshot?,
        typing: String?, seen: String?,
    ): Decision? {
        val policy = origin.policy
        // \u6ca1\u547d\u4e2d\u4e0d\u53ef\u9006\u5224\u5b9a\u7684(\u5de5\u5177\u81ea\u5df1\u58f0\u660e\u7684\u98ce\u9669):\u6709\u7533\u62a5\u6309\u7533\u62a5\u8bb0,\u5426\u5219\u6309\u52a8\u4f5c\u843d\u5728\u7684\u5143\u7d20\u8bb0\u6210\u300c\u5176\u4ed6\u300d
        val asked = hit ?: risk.ask?.let { Irreversible(it.action, it.content) } ?: Irreversible(IrrevAction.other,
            screen?.let { ClassifiedRisk.target(tools.verb(tool), checked, it) }?.name?.trim()?.takeIf { it.isNotEmpty() } ?: tool)
        // \u5bf9\u5916\u3001\u8981\u82b1\u94b1\u548c\u6ca1\u653e\u884c\u7684\u90fd\u8bb0\u4e0b;\u754c\u9762\u4e0a\u7684\u6539\u52a8\u4e0d\u8bb0
        fun audit(decision: String) {
            if (decision != "allowed" || risk.level.outward || risk.payment) recorder?.approval(origin, tool, asked, risk, decision)
        }
        when (ApprovalPolicy.decide(risk, provenance)) {
            Approval.Allow -> return null.also { audit("allowed") }
            Approval.Deny -> return Decision.Denied(asked).also { audit("denied") }
            Approval.Ask -> Unit
        }
        val required = Decision.Required(asked, risk.ask)
        val gate = confirmations?.takeIf { policy.usesGrant } ?: return required.also { audit("required") }
        val permit = risk.ask?.let { gate.permitsExactly(it, origin.step) } ?: gate.permits(asked, screen, origin.step, typing, listOfNotNull(seen))
        return when (val p = permit) {
            Permit.Allowed -> null.also { audit("allowed") }
            Permit.NoGrant -> required.also { audit("required") }
            is Permit.Mismatch -> Decision.Mismatch(asked, p.reason).also { audit("mismatch") }
        }
    }

    /** \u6267\u884c\u4e86\u4e00\u4e2a\u5199\u64cd\u4f5c:\u540c\u610f\u6309\u5b83\u7684\u89c4\u5219\u4f5c\u5e9f\u6216\u4fdd\u7559\u3002 */
    fun noteWrite(tool: String) {
        confirmations?.noteWrite(tools.verb(tool))
    }

    /** \u7559\u75d5:\u70b9\u7684\u662f\u54ea\u4e2a\u7f16\u53f7\u3001\u90a3\u6b21\u8bfb\u5c4f\u591a\u4e45\u4ee5\u524d,\u6216\u70b9\u7684\u5750\u6807\u3002 */
    private fun unresolvedDetail(args: JsonObject, readAgeMs: Long?, freshRead: Boolean): String {
        fun arg(k: String) = args[k]?.let { (it as? JsonPrimitive)?.contentOrNull ?: it.toString() }
        val ref = arg("ref")
        return if (ref != null) {
            val sid = arg("snapshotId")
            "ref=$ref snapshotId=$sid age=${readAgeMs?.let { "${it}ms" } ?: "unknown"}"
        } else "x=${arg("x")},y=${arg("y")} freshRead=$freshRead"
    }

    companion object {
        /**
         * \u4e0d\u8bfb\u5c4f\u7684\u9884\u5224(\u5927\u5c0f\u6a21\u578b\u5206\u5de5\u7528):\u6309\u4e0a\u4e00\u6b21\u8bfb\u5c4f,\u8fd9\u4e00\u6b65\u53ef\u80fd\u662f\u4e0d\u53ef\u9006\u7684,\u6216\u4e0d\u77e5\u9053\u70b9\u7684\u662f\u4ec0\u4e48(\u770b\u56fe\u5f97\u6765\u3001\u627e\u4e0d\u5230\u5143\u7d20);
         * \u8fd9\u6837\u7684\u4e00\u6b65\u4ea4\u4e3b\u6a21\u578b\u505a\u3002
         */
        fun mayBeIrreversible(tools: ToolDispatcher, tool: String, args: JsonObject): Boolean {
            val target = tools.gateTarget(tool)
            if (!IrreversibleDetector.needsCheck(target, args)) return false
            val aim = tools.interfaces.actionTarget(tools.declared(tool), args)
            val checked = aim.args
            val snap = aim.aimed
            return aim.bySight || IrreversibleDetector.classify(target, checked, snap) != null ||
                IrreversibleDetector.unresolved(target, checked, snap)
        }
    }
}
