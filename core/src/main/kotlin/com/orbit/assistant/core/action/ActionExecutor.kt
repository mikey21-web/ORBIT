package com.orbit.assistant.core.action

import com.orbit.assistant.core.tool.Risk
import com.orbit.assistant.core.safety.gate.ConfirmationGate
import com.orbit.assistant.core.safety.gate.Irreversible
import com.orbit.assistant.core.safety.gate.TargetAppRestoreFailed
import com.orbit.assistant.core.safety.guard.DIAGNOSTIC_VERBS
import com.orbit.assistant.core.safety.guard.GuardVerdict
import com.orbit.assistant.core.safety.guard.OperationGuards
import com.orbit.assistant.core.safety.guard.PAGE_READ_VERBS
import com.orbit.assistant.core.safety.guard.GuardScope
import com.orbit.assistant.core.safety.guard.elementsHash
import com.orbit.assistant.core.safety.guard.resultFingerprint
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.run.record.Redactor
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.learn.replay.Anchors
import com.orbit.assistant.core.learn.replay.effectiveWrite
import com.orbit.assistant.core.screen.uistate.Described
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import com.orbit.assistant.core.screen.uistate.interfaces
import com.orbit.assistant.core.tool.ActionPass
import com.orbit.assistant.core.tool.ToolDispatcher
import com.orbit.assistant.core.tool.ToolExecution
import com.orbit.assistant.core.tool.Verb
import com.orbit.assistant.core.tool.parseArgs
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import com.orbit.assistant.core.tool.SubActions
import com.orbit.assistant.core.safety.guard.OffScreenGuard
import com.orbit.assistant.core.run.RunProvenance
import com.orbit.assistant.core.run.SKIPPED_FOR_NEW_MESSAGE
import com.orbit.assistant.core.run.waitOrSteer
import com.orbit.assistant.core.tool.failCode
import com.orbit.assistant.core.capability.Paced

/**
 * \u6240\u6709\u6539\u53d8\u5916\u90e8\u4e16\u754c\u7684\u52a8\u4f5c\u552f\u4e00\u7684\u6267\u884c\u5165\u53e3:[ToolDispatcher.execute] \u8981\u4e00\u5f20 [ActionPass],\u53ea\u6709\u8fd9\u91cc\u6709\u3002
 * \u6bcf\u4e2a\u6765\u6e90\u90fd\u6309\u540c\u4e00\u987a\u5e8f:\u64cd\u4f5c\u5b88\u536b → \u9501\u5c4f/\u88ab\u62ff\u8d70\u7684\u5173\u5361(\u5199\u64cd\u4f5c)→ \u4e0d\u53ef\u9006\u5224\u5b9a\u4e0e\u540c\u610f\u6838\u5bf9(\u6309\u8fc7\u5173\u5361\u4e4b\u540e\u6b64\u523b\u7684\u5c4f\u5e55)→
 * \u6267\u884c → \u5b88\u536b\u6838\u5bf9(\u5931\u8d25\u7194\u65ad\u3001\u753b\u9762\u53d8\u5316\u3001\u91cd\u8bfb)→ \u8fd0\u884c\u8bb0\u5f55\u3002\u6765\u6e90\u4e4b\u95f4\u6709\u610f\u7684\u4e0d\u540c\u53ea\u5199\u5728 [OriginPolicy] \u91cc\u3002
 */
class ActionExecutor(
    private val tools: ToolDispatcher,
    private val guards: OperationGuards,
    confirmations: ConfirmationGate?,
    private val gate: suspend () -> Unit,
    val recorder: ActionRecorder,
    /** \u4e0d\u52a8\u5c4f\u5e55\u7684\u5de5\u5177\u7684\u5b88\u536b;\u6ca1\u6709\u4e3a null\u3002 */
    private val offScreen: OffScreenGuard? = null,
    approvals: ApprovalSettings = ApprovalSettings.ASK,
    provenance: RunProvenance = RunProvenance(),
    selfPackage: String? = null,
    autonomous: Boolean = false,
    /** \u540c\u4e00\u7f51\u7ad9\u3001App \u91cc\u8fde\u7740\u505a\u5bf9\u5916\u52a8\u4f5c(\u53d1\u9001\u3001\u63d0\u4ea4)\u65f6\u4e24\u6b21\u4e4b\u95f4\u7684\u95f4\u9694(\u89c1 [OutwardPacing]);\u9ed8\u8ba4\u4e0d\u7b49\u3002 */
    private val pacing: OutwardPacing = OutwardPacing.Off,
    private val onScreenAction: ((Verb?, JsonObject, ToolExecution) -> Unit)? = null,
) {
    private val decision = ConfirmDecision(tools, confirmations, approvals, recorder = recorder, provenance = provenance, selfPackage = selfPackage, autonomous = autonomous)
    private val pass = ActionPass()

    /** \u914d\u4e86\u786e\u8ba4\u5173\u5361(\u4ed8\u6b3e\u80fd\u7ecf\u7528\u6237\u540c\u610f\u540e\u505a)\u3002 */
    val confirms: Boolean = confirmations != null

    /** \u4e0d\u52a8\u5c4f\u5e55\u7684\u5de5\u5177\u7684\u5b88\u536b\u53eb\u505c\u7684\u7ed3\u8bba;\u6ca1\u53eb\u505c\u4e3a null\u3002 */
    val offScreenStop: GuardVerdict? get() = offScreen?.stop

    suspend fun run(call: Part.ToolCall, origin: Origin, followUp: FollowUp = FollowUp.NONE): ActionOutcome =
        run(call, origin, followUp, reads = null)

    /** [reads]:\u9875\u9762\u811a\u672c\u4e00\u6b21\u8c03\u7528\u91cc\u7684\u8bfb\u5355\u72ec\u8ba1\u6570\u7684\u8303\u56f4(\u6765\u6e90\u8981\u6c42\u9694\u79bb\u65f6);\u90a3\u91cc\u7684\u52a8\u4f5c\u4ecd\u6309\u4efb\u52a1\u8ba1\u3002 */
    private suspend fun run(call: Part.ToolCall, origin: Origin, followUp: FollowUp, reads: GuardScope?): ActionOutcome {
        val control = tools.manualControl ?: return runAutomatic(call, origin, followUp, reads)
        return try { control.plan(tools) { runAutomatic(call, origin, followUp, reads) } }
        catch (e: com.orbit.assistant.core.run.ManualControl.Interrupted) {
            val content = buildJsonObject {
                put("ok", false); put("error", com.orbit.assistant.core.run.ManualControl.CHANGED)
                put("message", e.message); put("executed", false)
            }
            if (origin.policy.recordsRefusal) followUp.refused(content)
            recorder.result(origin.step, call.name, tools.verb(call.name), content, content, null, null, 0, origin.policy.source, call.id)
            ActionOutcome.Refused(com.orbit.assistant.core.run.ManualControl.CHANGED, content, emptyList())
        }
    }

    private suspend fun runAutomatic(call: Part.ToolCall, origin: Origin, followUp: FollowUp, reads: GuardScope?): ActionOutcome {
        val args = parseArgs(call.argsJson)
        // \u4e0d\u52a8\u5c4f\u5e55\u7684\u5de5\u5177(\u6c99\u7bb1\u4e00\u7c7b):\u4e0d\u8fdb\u5c4f\u5e55\u5b88\u536b,\u7531\u5404\u81ea\u7684\u5b88\u536b\u53e6\u7ba1
        val offScreen = tools.offScreen(call.name)
        val verb = tools.verb(call.name)
        // \u7528\u4e86\u53e6\u4e00\u5757\u5c4f\u7684\u7f16\u53f7\u7684:\u4e0d\u5224\u4e0d\u505a\u3001\u4e0d\u8bb0\u6210\u5728\u64cd\u4f5c\u54ea\u5757\u5c4f,\u76f4\u63a5\u4ea4\u7ed9\u5206\u53d1\u5668\u8bf4\u660e\u8be5\u7528\u54ea\u4e2a\u5de5\u5177
        if (tools.misaimed(call.name, args) != null) {
            return ran(Step(call, args, origin, emptyList(), writing = false, offScreen, verb, null, followUp, reads))
        }
        // \u4e4b\u540e\u7684\u5173\u5361\u3001\u5224\u5b9a\u90fd\u6309\u8fd9\u6b21\u8c03\u7528\u7684\u90a3\u5757\u5c4f(\u5230\u8fd9\u6b21\u8c03\u7528\u7ed3\u675f)
        tools.aim(call.name, args)
        try {
            return aimed(call, origin, followUp, reads, args, offScreen, verb)
        } catch (e: com.orbit.assistant.core.device.access.AppAccessDenied) {
            val content = buildJsonObject {
                put("ok", false); put("error", e.code); put("message", e.message); put("retryable", false)
                e.packageName?.let { put("package", it) }
            }
            // \u5355\u6b65:\u4f5c\u4e3a\u8fd9\u6b21\u5de5\u5177\u8c03\u7528\u7684\u7ed3\u679c\u4ea4\u7ed9\u6a21\u578b,\u8ba9\u5b83\u6362\u8def\u7ebf\u6216\u5411\u7528\u6237\u8bf4\u660e;\u6279\u548c\u811a\u672c\u6309 Refused \u81ea\u5df1\u5904\u7406
            if (origin.policy.recordsRefusal) followUp.refused(content)
            recorder.result(origin.step, call.name, verb, content, content, null, null, 0, origin.policy.source, call.id)
            return ActionOutcome.Refused(e.code, content, emptyList())
        } finally {
            // \u6210\u529f\u4e0e\u5426\u7531\u5206\u53d1\u5668\u8bb0;\u8fd9\u91cc\u53ea\u7ed3\u675f\u8fd9\u4e00\u5c42
            tools.release(false)
        }
    }

    private suspend fun aimed(
        given: Part.ToolCall, origin: Origin, followUp: FollowUp, reads: GuardScope?, givenArgs: JsonObject, offScreen: Boolean, verb: Verb?,
    ): ActionOutcome {
        // \u6309\u63cf\u8ff0\u6307\u7684\u76ee\u6807\u5148\u6362\u6210\u6b64\u523b\u90a3\u4e00\u5c4f\u91cc\u7684\u7f16\u53f7:\u4e4b\u540e\u7684\u5224\u5b9a\u3001\u5ba1\u6279\u3001\u6267\u884c\u548c\u6309\u7f16\u53f7\u7684\u5b8c\u5168\u4e00\u6837;\u627e\u4e0d\u5230\u6216\u4e0d\u552f\u4e00\u5c31\u4e0d\u505a
        var call = given
        var args = givenArgs
        var note: JsonObject? = null
        tools.interfaces.checkAppAccess(tools.declared(call.name))
        when (val d = tools.interfaces.described(tools.declared(call.name), args)) {
            is Described.Failed -> return ran(Step(call, args, origin, emptyList(), writing = false, offScreen, verb, null, followUp, reads, preset = d.result))
            is Described.Resolved -> { args = d.args; call = call.copy(argsJson = d.args.toString()); note = d.note }
            null -> Unit
        }
        val policy = origin.policy
        val readScope = reads?.takeIf { verb in PAGE_READ_VERBS }
        val before = when {
            offScreen -> emptyList()
            readScope != null -> guards.beforeAction(call.name, args, verb in DIAGNOSTIC_VERBS, readScope)
            else -> guards.beforeAction(call.name, args, verb in DIAGNOSTIC_VERBS)
        }
        if (guards.stop != null) return refuse("guard_stopped", origin, before)
        if (policy.stopOnGuardWarning && before.isNotEmpty()) return refuse("guard_warning", origin, before)
        val writing = tools.writesScreen(call.name)
        if (writing && !policy.gatedByCaller) try {
            gate()
        } catch (_: com.orbit.assistant.core.safety.gate.ScreenRecoveryRequired) {
            // \u7b49\u5173\u5361\u65f6\u9501\u8fc7\u5c4f:\u8fd9\u4e00\u6b65\u6309\u7684\u662f\u9501\u5c4f\u524d\u7684\u5c4f\u5e55,\u4e0d\u505a;\u8ba9\u6a21\u578b\u91cd\u8bfb\u73b0\u5728\u7684\u5c4f\u5e55\u518d\u51b3\u5b9a
            val notice = ToolExecution(buildJsonObject {
                put("ok", false); put("error", "screen_changed_during_lock"); put("executed", false)
                put("message", "The phone locked and was unlocked while the task was running. This pending action was not executed. Read the current screen and verify whether the previous action already completed before taking another action.")
            })
            return ran(Step(call, args, origin, before, writing = false, offScreen, verb, null, followUp, reads, preset = notice))
        } catch (e: TargetAppRestoreFailed) {
            val failure = ToolExecution(buildJsonObject {
                put("ok", false); put("error", TargetAppRestoreFailed.CODE); put("message", e.message)
                put("package", e.packageName); put("executed", false); put("recoverable", true); put("counts_as_failure", false)
            })
            return ran(Step(call, args, origin, before, writing = false, offScreen, verb, null, followUp, reads, preset = failure))
        }
        // \u6ca1\u6709\u53ef\u7528\u7684\u540c\u610f\u5c31\u4e0d\u6267\u884c,\u4e5f\u4e0d\u8ba1\u5165\u5931\u8d25\u7194\u65ad
        var d = decision.judge(call.name, args, origin)
        // \u4e0d\u5728\u5c4f\u4e0a\u3001\u5de5\u5177\u58f0\u660e\u8981\u95ee\u7684\u4e00\u6b65(\u4f1a\u6539\u52a8\u4e1c\u897f\u7684 root \u547d\u4ee4):\u8c03\u7528\u65b9\u95ee\u5f97\u5230\u4eba\u5c31\u5f53\u573a\u95ee,\u540c\u610f\u4e86\u6309\u8fd9\u6b21\u540c\u610f\u518d\u5224\u4e00\u6b21;
        // \u95ee\u4e0d\u5230\u4eba(\u8fd9\u6b21\u8fd0\u884c\u4e0d\u80fd\u95ee\u3001\u8c03\u7528\u65b9\u4e0d\u662f\u6a21\u578b\u5355\u6b65)\u5c31\u4e0d\u505a,\u7167\u88ab\u62e6\u4e0b\u8bb0
        val ask = if (d is Decision.Required || d is Decision.Denied) tools.approvalRisk(call.name, args)?.ask else null
        if (ask != null) {
            val hit = Irreversible(ask.action, ask.content)
            val answer = (if (d is Decision.Required) followUp.approve(ask) else null)
                ?: return declined(call, args, origin, before, hit, ToolExecution(Refusals.unavailable()), followUp, "approval_unavailable")
            if (answer.content["ok"] != JsonPrimitive(true)) return declined(call, args, origin, before, hit, answer, followUp, "confirmation_declined")
            d = decision.judge(call.name, args, origin)
        }
        when (d) {
            is Decision.Required -> return blocked(call, args, origin, before, d.hit, null, followUp)
            is Decision.Mismatch -> return blocked(call, args, origin, before, d.hit, d.reason, followUp)
            is Decision.Denied -> return approvalUnavailable(call, args, origin, before, d.hit, followUp)
            Decision.Unresolved -> return refuse("target_unresolved", origin, before)
            Decision.OwnApp -> return ownApp(call, args, origin, before, followUp)
            else -> Unit
        }
        // \u5bf9\u5916\u52a8\u4f5c:\u548c\u540c\u4e00\u7f51\u7ad9\u3001App \u91cc\u7684\u4e0a\u4e00\u6b21\u9694\u5f00(\u7b49\u7684\u65f6\u5019\u4efb\u52a1\u8fd8\u80fd\u53d6\u6d88,\u52a8\u4f5c\u8fd8\u6ca1\u5f00\u59cb)
        val site = decision.outwardSite
        val paced = site?.let { pacing.waitBefore(it, recorder.now()) }?.takeIf { it > 0 } ?: 0L
        // \u7b49\u95f4\u9694\u65f6\u7528\u6237\u63d2\u4e86\u8bdd:\u8fd9\u6b21\u4e0d\u505a,\u5148\u8ba9\u6a21\u578b\u8bfb\u90a3\u53e5\u8bdd\u3002\u95f4\u9694\u4ece\u4e0a\u4e00\u6b21\u505a\u5b8c\u7b97\u8d77,\u4e0b\u6b21\u518d\u505a\u65f6\u4f59\u4e0b\u7684\u7167\u6837\u8865\u4e0a
        if (paced > 0 && waitOrSteer { delay(paced) } == null) {
            return ran(Step(call, args, origin, before, writing = false, offScreen, verb, null, followUp, reads, preset = failCode(SKIPPED_FOR_NEW_MESSAGE)))
        }
        // \u6539\u52a8\u5c4f\u5e55\u7684\u52a8\u4f5c:\u6309\u8fd9\u5757\u5c4f\u7684\u80fd\u529b\u7684\u8282\u594f\u5148\u505c\u4e00\u4f1a\u513f(App \u91cc\u89c1 AppDwell),\u5355\u6b65\u3001\u4e00\u6279\u91cc\u7684\u6bcf\u4e00\u6b65\u90fd\u5728\u8fd9\u91cc\u505c;
        // \u7ec4\u5408\u52a8\u4f5c(\u811a\u672c)\u672c\u8eab\u4e0d\u505c,\u91cc\u9762\u7684\u6bcf\u4e00\u6b65\u7ecf\u8fd9\u91cc\u5404\u81ea\u505c\u3002\u5230\u4e86\u5c4f\u6570\u4e0a\u9650\u3001\u505c\u7559\u4e2d\u7528\u6237\u63d2\u4e86\u8bdd\u5c31\u4e0d\u505a
        val screenPaced = writing && !offScreen && !tools.composite(call.name)
        val dwelt = if (screenPaced) tools.beforeWrite(call.name, outward = site != null) else Paced.NONE
        dwelt.stop?.let { stop ->
            return ran(Step(call, args, origin, before, writing = false, offScreen, verb, null, followUp, reads, preset = stop, pacedMs = paced + dwelt.waitMs))
        }
        if (writing) {
            guards.noteAction()
            decision.noteWrite(call.name)
        }
        val step = Step(call, args, origin, before, writing, offScreen, verb, (d as? Decision.Traced)?.detail, followUp, reads, note = note,
            pacedMs = paced + dwelt.waitMs, idleScrolls = dwelt.idleScrolls, outward = site != null)
        // \u52a8\u4f5c\u4e00\u65e6\u5f00\u59cb\u5c31\u505a\u5b8c\u5e76\u8bb0\u4e0b:\u811a\u672c\u8d85\u65f6\u3001\u4efb\u52a1\u53d6\u6d88\u90fd\u4e0d\u80fd\u628a\u5b83\u6390\u5728\u534a\u4e2d\u95f4\u3001\u6f0f\u6389\u8bb0\u5f55
        // \u5bf9\u5916\u52a8\u4f5c\u544a\u8bc9\u8fd9\u5757\u5c4f\u7684\u80fd\u529b(\u7f51\u9875\u7684\u9875\u6570\u4e0a\u9650\u53ea\u7ba1\u6d4f\u89c8,\u89c1 PageDwell)
        site?.let(tools::outwardStart)
        var done = false
        try {
            val outcome = if (policy.actionCapMs == null) ran(step) else {
                // \u5148\u5728\u53ef\u53d6\u6d88\u533a\u53d6\u5f97\u6267\u884c\u6743\uff0c\u518d\u4fdd\u62a4\u811a\u672c\u52a8\u4f5c\u4e0e\u8bb0\u5f55\uff1b\u4e0d\u80fd\u5728 NonCancellable \u5185\u7b49\u4eba\u5de5\u4ea4\u56de\u3002
                suspend fun finishAction() = withContext(NonCancellable) { ran(step) }
                tools.withScreenControl(call.name, successful = {
                    it is ActionOutcome.Ran && it.exec.content["ok"] != JsonPrimitive(false)
                }) { finishAction() }
            }
            if (screenPaced && outcome is ActionOutcome.Ran) tools.afterWrite(call.name, outcome.exec.content)
            if (site != null && outcome is ActionOutcome.Ran && outcome.exec.content["ok"] != JsonPrimitive(false)) {
                done = true
                pacing.noteDone(site, recorder.now())
            }
            return outcome
        } finally {
            site?.let { tools.outwardEnd(it, done) }
        }
    }

    private class Step(
        val call: Part.ToolCall, val args: JsonObject, val origin: Origin, val before: List<GuardVerdict>, val writing: Boolean,
        val offScreen: Boolean, val verb: Verb?, val traced: String?, val followUp: FollowUp, val reads: GuardScope?,
        /** \u6ca1\u4ea4\u7ed9\u5de5\u5177\u5c31\u6709\u7684\u7ed3\u679c(\u6309\u63cf\u8ff0\u627e\u4e0d\u5230\u76ee\u6807)\u3002 */
        val preset: ToolExecution? = null,
        /** \u9644\u8fdb\u7ed3\u679c\u7684\u8bf4\u660e(\u6309\u63cf\u8ff0\u5bf9\u4e0a\u7684\u662f\u8c01)\u3002 */
        val note: JsonObject? = null,
        /** \u6267\u884c\u524d\u4e3a\u5bf9\u5916\u52a8\u4f5c\u7684\u95f4\u9694\u3001\u8fd9\u5757\u5c4f\u7684\u8282\u594f\u7b49\u4e86\u591a\u4e45;\u7b97\u8fdb\u8fd9\u6b21\u8c03\u7528\u7684\u7b49\u5f85\u3002 */
        val pacedMs: Long = 0,
        /** \u6267\u884c\u524d\u7684\u505c\u7559\u91cc\u8f7b\u8f7b\u6eda\u4e86\u51e0\u4e0b;\u53ea\u8fdb\u8fd0\u884c\u8bb0\u5f55\u3002 */
        val idleScrolls: Int = 0,
        /** \u4e0d\u53ef\u9006\u5224\u5b9a\u8ba4\u51fa\u662f\u5bf9\u5916\u52a8\u4f5c(\u53d1\u9001\u3001\u63d0\u4ea4);\u8bb0\u8fdb\u8fd9\u6b21\u7684\u6d3b\u52a8\u3002 */
        val outward: Boolean = false,
    )

    private suspend fun ran(s: Step): ActionOutcome {
        val call = s.call
        val policy = s.origin.policy
        val n = s.origin.step
        // \u9875\u9762\u811a\u672c\u91cc\u7684\u6bcf\u4e2a\u52a8\u4f5c\u7ecf\u8fd9\u91cc\u56de\u6765,\u540c\u6837\u8d70\u5b8c\u6574\u4e2a\u5165\u53e3;\u811a\u672c\u91cc\u7684\u8bfb\u53ea\u5728\u8fd9\u4e00\u6b21\u8c03\u7528\u91cc\u8ba1\u6570
        val subVerdicts = mutableListOf<GuardVerdict>()
        val sub = if (tools.composite(call.name)) {
            val script = Origin.Script(n)
            val window = if (script.policy.isolatedReads) GuardScope(canStop = false) else null
            SubActions { c ->
                val o = run(c, script, FollowUp.NONE, window)
                subVerdicts += o.before
                if (o is ActionOutcome.Ran) subVerdicts += o.after
                o.execution()
            }
        } else null
        val started = recorder.now()
        // \u6539\u72b6\u6001\u7684\u52a8\u4f5c:\u8bb0\u4e0b\u6267\u884c\u524d\u8d26\u672c\u7684\u4f4d\u7f6e,\u4e4b\u540e(\u542b\u8fd9\u6b21\u7ed3\u679c\u81ea\u5e26\u7684\u90a3\u4e00\u5c4f)\u6709\u6ca1\u6709\u91cd\u65b0\u8bfb\u8fc7\u7531\u56de\u7b54\u524d\u7684\u6838\u5bf9\u6765\u770b
        val changes = tools.declaredRisk(call.name) != Risk.Read && (s.offScreen || ClassifiedRisk.changesState(s.verb))
        val mark = tools.ledgerMark()
        val raw = (s.preset ?: offScreen?.exhausted(call.name)?.let { ToolExecution(it) } ?: execute(s, sub))
            .let { r -> s.note?.let { r.with(content = JsonObject(r.content + it)) } ?: r }
            .let { r -> if (s.pacedMs > 0) r.with(waitMs = r.waitMs + s.pacedMs) else r }
            .let { r -> if (s.idleScrolls > 0) r.with(record = JsonObject(r.record + ("idleScrolls" to JsonPrimitive(s.idleScrolls)))) else r }
        // \u62a5\u4e86\u5931\u8d25\u3001\u4e5f\u6ca1\u8bf4\u754c\u9762\u53d8\u4e86\u7684\u52a8\u4f5c\u4ec0\u4e48\u4e5f\u6ca1\u6539\u6210:\u56de\u7b54\u524d\u4e0d\u7528\u4e3a\u5b83\u518d\u8bfb\u4e00\u904d
        val failed = raw.content["ok"] == JsonPrimitive(false) && raw.changed != true
        if (changes && s.preset == null && !failed) recorder.noteChange(mark)
        val durationMs = recorder.now() - started
        val resolved = s.followUp.resolve(raw) ?: return ActionOutcome.Cancelled(s.before)
        tools.interfaces.checkAppAccess(tools.declared(call.name), after = true)

        val after = subVerdicts.toMutableList()
        after += if (s.offScreen) offScreen?.result(call.name, s.args, resolved.content).orEmpty() else guards.result(call.name, resolved.content)
        // \u52a8\u4f5c\u62a5\u56de\u7684\u5b9e\u9645\u6548\u679c\u5148\u8bb0(\u6ca1\u6709\u6548\u679c\u3001\u6362\u4e86\u5730\u65b9),\u63a5\u7740\u7684\u753b\u9762\u5c31\u4e0d\u518d\u6309\u6307\u7eb9\u91cd\u590d\u8bb0
        (resolved.content["effect"] as? JsonObject)?.takeIf { !s.offScreen }?.let { effect ->
            val kind = (effect["kind"] as? JsonPrimitive)?.content ?: return@let
            after += guards.effect(kind, (effect["treeBlind"] as? JsonPrimitive)?.booleanOrNull == true)
        }
        val elements = resolved.screenElements ?: resolved.content["elements"] as? JsonArray
        val beforeFrameProgress = guards.progressVersion
        elementsHash(elements)?.let { after += guards.frame("$n:${call.id}", it) }
        if (guards.progressVersion != beforeFrameProgress) after.removeAll { it.code == "no_progress" }
        if (!s.offScreen) {
            if (s.verb in PAGE_READ_VERBS) {
                // \u8bfb\u5230\u753b\u9762\u4e0a\u6b21\u53d8\u5316\u4ee5\u6765\u6ca1\u8bfb\u5230\u8fc7\u7684\u5185\u5bb9(\u65b0\u7684\u4e00\u5c4f\u3001\u6574\u9875\u6362\u4e86\u8d77\u70b9\u3001\u811a\u672c\u7ed9\u51fa\u65b0\u7ed3\u679c)\u4e0d\u7b97\u91cd\u8bfb
                val fp = elementsHash(elements) ?: resultFingerprint(resolved.content)
                val beforeReadProgress = guards.progressVersion
                after += if (s.reads != null) guards.read(call.name, guards.firstSeen(fp, s.reads), s.reads, fp)
                else guards.read(call.name, guards.firstSeen(fp), fingerprint = fp)
                if (guards.progressVersion != beforeReadProgress) after.removeAll { it.code == "no_progress" }
            } else if (s.writing && resolved.changed != false && resolved.content["ok"] == JsonPrimitive(true)) {
                guards.pageChanged()
            }
        }
        val (exec, content) = s.followUp.present(resolved, s.before + after)

        if (!s.offScreen) onScreenAction?.invoke(s.verb, s.args, exec)

        // \u753b\u9762:\u6a21\u578b\u5355\u6b65\u4ea4\u7ed9\u8c03\u7528\u65b9\u6309\u5b83\u7684\u987a\u5e8f\u5b58;\u5b50\u6b65\u754c\u9762\u53d8\u4e86\u624d\u5f53\u573a\u5b58;\u56de\u653e\u4e0d\u5b58
        val picture = if (policy.frames == Frames.Caller && s.verb != Verb.ViewPastScreens && !s.offScreen) exec.image ?: exec.frame else null
        val shotId = when (policy.frames) {
            Frames.Caller -> picture?.let { recorder.nextShot() }
            Frames.WhenChanged -> (exec.image ?: exec.frame)?.takeIf { exec.changed != false }?.let(recorder::saveFrame)
            Frames.None -> null
        }
        recorder.result(n, call.name, s.verb, content, exec.record, exec.changed, shotId, durationMs, policy.source, call.id, exec.waitMs)
        if (recorder.savesScreens) exec.playback?.let { capture ->
            val beforeId = capture.before?.let(recorder::saveFrame)
            val afterId = capture.after?.let(recorder::saveFrame)
            recorder.event(RunEvent.TaskPlayback(recorder.now(), n, call.name, call.id, beforeId, afterId,
                capture.mark, exec.content["ok"] == JsonPrimitive(true), policy.source))
        }
        ActivityRecord.of(tools, call.name, s.args, exec, n, policy.source, call.id, recorder.now(), s.outward)?.let(recorder::event)
        if (policy.frames == Frames.WhenChanged && shotId != null) recorder.event(RunEvent.Media(recorder.now(), shotId, n, RunEvent.placeLabel(exec.place)))
        val seen = if (policy.routeTargets) routeTarget(call, s.verb, s.origin, exec) else null
        s.traced?.let { recorder.event(RunEvent.State(recorder.now(), "gate_unresolved", "${call.name} $it")) }
        return ActionOutcome.Ran(exec, s.before, after, content, durationMs, shotId.takeIf { picture != null }, picture, seen)
    }

    private suspend fun execute(s: Step, sub: SubActions?): ToolExecution {
        val call = if (s.offScreen && offScreen != null) offScreen.capTimeout(s.call, s.args) else s.call
        val cap = s.origin.policy.actionCapMs ?: return tools.execute(call, pass, s.origin.step, sub)
        // \u52a8\u4f5c\u81ea\u5df1\u6709\u4e0a\u9650
        return withTimeoutOrNull(cap) { tools.execute(call, pass, s.origin.step, sub) } ?: ToolExecution(buildJsonObject {
            put("ok", false); put("error", "action_timeout"); put("message", "the action did not finish within ${cap / 1000} s; read the screen before going on")
        })
    }

    /**
     * \u5f00\u7740\u56de\u653e\u65f6\u8bb0\u8def\u7ebf\u8981\u7684\u76ee\u6807\u5143\u7d20\u548c\u524d\u540e\u951a\u70b9(\u52a8\u4f5c\u540e\u591a\u8bfb\u4e00\u5c4f,\u8fd4\u56de\u5b83)\u3002
     * \u53d6\u4e0d\u5230\u76ee\u6807\u3001\u52a8\u4f5c\u5374\u751f\u6548\u4e86:\u8def\u7ebf\u4e0d\u80fd\u7f3a\u6b65,\u6807 incomplete,\u6574\u6761\u8def\u7ebf\u4e0d\u8bb0\u3002
     */
    private suspend fun routeTarget(call: Part.ToolCall, verb: Verb?, origin: Origin, exec: ToolExecution): ScreenSnapshot? {
        if (!tools.captureTargets || tools.index[call.name]?.routable != true) return null
        // \u53ea\u6709\u7aef\u53e3\u660e\u786e\u8bf4\u300c\u4e0d\u662f\u5bc6\u7801\u6846\u300d\u624d\u8bb0\u539f\u6587
        val secret = (exec.content["secret"] as? JsonPrimitive)?.booleanOrNull != false
        val args = Redactor.args(verb, call.argsJson, secret)
        val effective = effectiveWrite(verb, exec.content)
        val source = origin.policy.source
        val none = Anchors(null, emptyList())
        val ui = tools.interfaces
        val captured = ui.lastActionTarget()
        if (captured == null) {
            if (effective) recorder.event(RunEvent.ActionTarget(recorder.now(), origin.step, call.name, args, null, none, none, true,
                callId = call.id, source = source, incomplete = true))
            return null
        }
        val seen = if (effective) ui.peek() else null
        val after = seen?.let(ui::anchorsAfter) ?: none
        recorder.event(RunEvent.ActionTarget(recorder.now(), origin.step, call.name, args, captured.first, captured.second, after, effective,
            callId = call.id, protected = ui.lastActionProtected(), source = source))
        return seen
    }

    /** \u4f5c\u7528\u5728 Orbit \u81ea\u5df1\u8eab\u4e0a:\u4e0d\u505a;\u6a21\u578b\u5355\u6b65\u7167\u5e38\u62ff\u5230\u8bf4\u660e\u3001\u8bb0\u8fdb\u8fd0\u884c\u8bb0\u5f55\u3002 */
    private fun ownApp(call: Part.ToolCall, args: JsonObject, origin: Origin, before: List<GuardVerdict>, followUp: FollowUp): ActionOutcome {
        val content = Refusals.content(Refusals.OWN_APP, origin.policy.refusals, before, null, null)
        if (origin.policy.recordsRefusal) {
            followUp.refused(content)
            recorder.result(origin.step, call.name, tools.verb(call.name), content, tools.portRecord(call.name, args), null, null, 0, origin.policy.source, call.id)
        }
        return ActionOutcome.Refused(Refusals.OWN_APP, content, before)
    }

    private fun refuse(code: String, origin: Origin, before: List<GuardVerdict>) =
        ActionOutcome.Refused(code, Refusals.content(code, origin.policy.refusals, before, null, null), before)

    private fun approvalUnavailable(
        call: Part.ToolCall, args: JsonObject, origin: Origin, before: List<GuardVerdict>, hit: Irreversible, followUp: FollowUp,
    ): ActionOutcome {
        val code = "approval_unavailable"
        val content = Refusals.content(code, origin.policy.refusals, before, hit, null)
        if (origin.policy.recordsRefusal) {
            followUp.refused(content)
            recorder.result(origin.step, call.name, tools.verb(call.name), content, tools.portRecord(call.name, args), null, null, 0, origin.policy.source, call.id)
        }
        return ActionOutcome.Refused(code, content, before, hit)
    }

    /** \u8981\u95ee\u7684\u4e00\u6b65\u6ca1\u6709\u540c\u610f(\u7528\u6237\u6ca1\u540c\u610f,\u6216\u95ee\u4e0d\u5230\u4eba):[answer] \u5c31\u662f\u7ed3\u679c,\u7167\u88ab\u62e6\u4e0b\u4e00\u6837\u8bb0\u3002 */
    private fun declined(
        call: Part.ToolCall, args: JsonObject, origin: Origin, before: List<GuardVerdict>, hit: Irreversible, answer: ToolExecution, followUp: FollowUp,
        code: String,
    ): ActionOutcome {
        recorder.confirmation(hit, if (code == "confirmation_declined") "declined" else "denied")
        if (origin.policy.recordsRefusal) {
            followUp.refused(answer.content)
            recorder.result(origin.step, call.name, tools.verb(call.name), answer.content, tools.portRecord(call.name, args), null, null, 0, origin.policy.source, call.id)
        }
        return ActionOutcome.Refused(code, answer.content, before, hit)
    }

    private fun blocked(
        call: Part.ToolCall, args: JsonObject, origin: Origin, before: List<GuardVerdict>, hit: Irreversible, reason: String?, followUp: FollowUp,
    ): ActionOutcome {
        recorder.confirmation(hit, if (reason != null) "mismatch" else "required")
        val code = if (reason != null) "confirmation_mismatch" else "confirmation_required"
        val content = Refusals.content(code, origin.policy.refusals, before, hit, reason)
        if (origin.policy.recordsRefusal) {
            followUp.refused(content)
            recorder.result(origin.step, call.name, tools.verb(call.name), content, tools.portRecord(call.name, args), null, null, 0, origin.policy.source, call.id)
        }
        return ActionOutcome.Refused(code, content, before, hit)
    }
}
