package com.orbit.assistant.proactive

import com.orbit.assistant.core.proactive.NoticeInbox
import com.orbit.assistant.core.proactive.NoticeTriage
import com.orbit.assistant.core.proactive.ProactiveCall
import com.orbit.assistant.core.proactive.TargetedModel
import com.orbit.assistant.core.proactive.TriageConsent
import com.orbit.assistant.core.proactive.TriageCounts
import com.orbit.assistant.core.proactive.TriageGate
import com.orbit.assistant.core.proactive.TriageMark
import com.orbit.assistant.core.proactive.TriagePlan
import com.orbit.assistant.core.proactive.TriagePlanner
import com.orbit.assistant.core.proactive.TriageResult
import com.orbit.assistant.core.proactive.TriageTarget
import com.orbit.assistant.core.model.usage.ProactiveBudget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * \u5224\u5b9a\u8981\u7528\u7684\u3001App \u522b\u5904\u7684\u4e1c\u897f,\u90fd\u7531 OrbitApp \u7ecf lambda \u7ed9:\u5224\u5b9a\u5173\u7740\u65f6\u4e00\u6837\u90fd\u4e0d\u78b0(\u670d\u52a1\u5546\u914d\u7f6e\u3001\u7528\u91cf\u8d26\u672c)\u3002
 * [target] \u662f\u73b0\u5728\u4f1a\u7528\u7684\u670d\u52a1\u5546\u548c\u6a21\u578b(\u4e0d\u5efa\u6a21\u578b,\u7ed9\u754c\u9762\u548c\u95e8\u53e3\u7684\u68c0\u67e5);[model] \u5efa\u6a21\u578b,\u8fde\u540c\u5efa\u5b83\u7528\u7684\u90a3\u4e2a\u76ee\u6807
 * (\u540c\u4e00\u6b21\u8bfb\u914d\u7f6e,\u53d1\u8bf7\u6c42\u524d\u5bf9\u7740\u5b83\u67e5\u540c\u610f);[busy] \u662f\u300c\u6709\u4efb\u52a1\u5728\u8dd1\u300d\u3002
 */
class TriageHooks(
    val target: () -> TriageTarget?,
    /** \u5efa\u6a21\u578b\u3002\u53c2\u6570\u662f\u8fd9\u6b21\u8981\u53d1\u54ea\u4e00\u79cd\u8bf7\u6c42(\u56de\u590d\u4e0a\u9650\u8ddf\u7740\u5b83\u5b9a)\u3002 */
    val model: (ProactiveCall) -> TargetedModel?,
    val tokensToday: () -> Long,
    val callsToday: () -> Long,
    val usageVersion: () -> StateFlow<Long>,
    val busy: StateFlow<Boolean>,
)

enum class TriageStatus {
    Off,
    /** \u5224\u5b9a\u5f00\u7740,\u4f46\u4e3b\u52a8\u80fd\u529b\u6ca1\u5728\u770b\u5b88(\u5b8c\u5168\u9000\u51fa\u671f\u95f4):\u4ec0\u4e48\u90fd\u4e0d\u505a\u3002 */
    Paused,
    NoModel,
    NeedsConsent,
    /** \u300c\u5e94\u7528\u8bbf\u95ee\u300d\u8bbe\u7f6e\u8bfb\u4e0d\u51fa\u6765:\u4e0d\u77e5\u9053\u54ea\u4e9b App \u4e0d\u8ba9\u78b0,\u505c\u7740;\u5f85\u5224\u5b9a\u7684\u7559\u7740\u3002 */
    Suspended,
    /** \u8fde\u4e0d\u4e0a\u6a21\u578b(\u6216\u7b49\u5230\u8d85\u65f6\u4e5f\u6ca1\u56de\u5e94),\u6574\u4e2a\u505c\u4e00\u9635\u518d\u8bd5;\u5f85\u5224\u5b9a\u7684\u7559\u7740\u3002 */
    Unreachable,
    Locked,
    /** \u6709\u4efb\u52a1\u5728\u8dd1,\u7b49\u5b83\u7ed3\u675f\u3002 */
    Busy,
    /** \u5224\u5b9a\u90a3\u4efd Token \u4eca\u5929\u7528\u5b8c\u4e86(\u6216\u8bf7\u6c42\u65f6\u88ab\u62d2\u3001\u6309 Token \u7b97):\u660e\u5929\u7ee7\u7eed\u3002 */
    TokensUsedUp,
    /** \u5224\u5b9a\u90a3\u4efd\u8bf7\u6c42\u6b21\u6570\u4eca\u5929\u7528\u5b8c\u4e86:\u660e\u5929\u7ee7\u7eed\u3002 */
    CallsUsedUp,
    /** \u6709\u5f85\u5224\u5b9a\u7684\u5728\u7b49\u8fd9\u4e2a App \u51d1\u4e00\u6279,\u6216\u5224\u8fc7\u7684\u901a\u77e5\u6709\u4e86\u65b0\u5185\u5bb9\u3001\u5728\u7b49\u51b7\u5374\u5230\u70b9\u3002 */
    Waiting,
    Sending,
    Idle,
}

/**
 * \u7ed9\u754c\u9762\u7684:\u73b0\u5728\u7684\u72b6\u6001\u3001\u5404\u6761\u7684\u7ed3\u679c(\u6309\u901a\u77e5\u952e;\u53d1\u51fa\u65f6\u95f4\u5bf9\u4e0a\u7684\u662f\u8fd9\u6b21\u7684\u7ed3\u679c,\u6bd4\u8bb0\u5f55\u65e7\u7684\u662f\u51b7\u5374\u524d\u90a3\u6b21\u7684\u7ed3\u679c)\u3001\u51e0\u4e2a\u6570\u3002
 */
data class TriageState(
    val status: TriageStatus = TriageStatus.Off,
    val marks: Map<String, TriageMark> = emptyMap(),
    val counts: TriageCounts = TriageCounts(),
)

/**
 * \u5224\u5b9a\u7684\u8c03\u5ea6:\u5728 [ProactiveRuntime] \u90a3\u6761\u4e32\u884c\u534f\u7a0b\u4e0a\u8dd1,\u53ea\u5728\u770b\u5b88\u671f\u95f4([watch])\u6d3b\u7740\u3002
 *
 * \u7701\u7535:\u4e0d\u8f6e\u8be2\u3002\u6536\u4ef6\u7bb1\u53d8\u4e86\u3001\u9501\u5c4f\u72b6\u6001\u53d8\u4e86\u3001[TriageHooks.busy] \u53d8\u4e86\u3001\u5916\u90e8\u6539\u4e86\u5f00\u5173\u6216\u9884\u7b97([poke])\u65f6\u624d\u770b\u4e00\u904d([evaluate]);
 * \u8ba1\u65f6(\u51d1\u6279\u3001\u5224\u8fc7\u6216\u5224\u5931\u8d25\u7684\u901a\u77e5\u51b7\u5374\u5230\u70b9)\u53ea\u5728\u89e3\u9501\u65f6\u624d\u6709,\u4e00\u770b\u5230\u9501\u7740\u5c31\u53d6\u6d88,\u9501\u7740\u65f6\u5230\u70b9\u7684\u89e3\u9501\u540e\u518d\u770b;\u9501\u7740\u65f6\u6b63\u5728\u53d1\u7684\u8bf7\u6c42\u4e5f\u53d6\u6d88,\u90a3\u4e00\u6279\u7167\u65e7\u5f85\u5224\u5b9a(\u4e0d\u7b97\u5931\u8d25),\u89e3\u9501\u540e\u518d\u53d1\u3002
 * \u4e00\u6b21\u53ea\u53d1\u4e00\u6279,\u4e00\u6279\u53ea\u6709\u4e00\u4e2a App\u3002\u4e0d\u81ea\u52a8\u91cd\u8bd5:\u5931\u8d25\u7684\u90a3\u6279\u8bb0\u6210\u5931\u8d25,\u6309\u8fde\u7eed\u5931\u8d25\u7684\u6b21\u6570\u505c\u4e00\u6bb5,\u505c\u7740\u671f\u95f4\u7684\u66f4\u65b0\u4e0d\u53d1,
 * \u505c\u5b8c\u6709\u65b0\u5185\u5bb9\u624d\u518d\u5224;\u6ca1\u6709\u65b0\u5185\u5bb9\u5c31\u7b49\u7528\u6237\u70b9\u300c\u518d\u8bd5\u4e00\u6b21\u300d([retryFailed])\u624d\u518d\u53d1\u4e00\u6b21\u3002
 * \u9884\u7b97\u7528\u5b8c(\u8bf7\u6c42\u65f6\u88ab\u62d2,\u6216\u8d26\u672c\u90a3\u8fb9\u5df2\u5230\u4e0a\u9650)\u5c31\u5f53\u5929\u5b89\u9759\u505c\u4e0b\u3002
 * \u7ed3\u679c\u53ea\u5728\u5185\u5b58\u91cc([TriagePlanner]);\u65e5\u5fd7([log])\u53ea\u8bb0\u7ed3\u679c\u7c7b\u522b\u548c\u6761\u6570,\u4e0d\u8bb0\u901a\u77e5\u6587\u5b57\u548c\u7406\u7531\u3002
 */
internal class TriageRunner(
    private val inbox: NoticeInbox,
    private val hooks: TriageHooks,
    private val on: () -> Boolean,
    private val consent: () -> TriageConsent?,
    private val budgetLimit: () -> Long,
    private val language: () -> String,
    private val clock: () -> Long = System::currentTimeMillis,
    private val planner: TriagePlanner = TriagePlanner(),
    private val log: (String) -> Unit = {},
    /** \u6bcf\u4e2a App \u6bcf\u5929\u6700\u591a\u63d0\u9192\u51e0\u4e2a\u4e0d\u540c\u7684\u4f1a\u8bdd(\u8ddf\u7740\u6fc0\u8fdb\u7a0b\u5ea6\u53d8)\u3002 */
    private val surfaceCap: () -> Int = { TriagePlanner.SURFACE_CAP_PER_APP },
    /** \u300c\u5e94\u7528\u8bbf\u95ee\u300d\u8bfb\u4e0d\u51fa\u6765:\u505c\u7740,\u4e0d\u53d1\u8bf7\u6c42;\u5f85\u5224\u5b9a\u7684\u7167\u65e7\u7559\u7740,\u8bfb\u5f97\u51fa\u6765\u4e86\u63a5\u7740\u5224\u3002 */
    private val suspended: () -> Boolean = { false },
    /** \u548c\u5f52\u7eb3\u5171\u7528\u7684\u8bf7\u6c42\u4f4d(\u4e00\u6b21\u53ea\u53d1\u4e00\u4e2a\u540e\u53f0\u8bf7\u6c42);\u4e0d\u7ed9\u5c31\u662f\u81ea\u5df1\u4e00\u4e2a\u3002 */
    private val slot: RequestSlot = RequestSlot(),
) {
    private val mutable = MutableStateFlow(TriageState())
    val state: StateFlow<TriageState> = mutable.asStateFlow()

    private var host: CoroutineScope? = null
    private var readLocked: () -> Boolean = { true }
    private var timer: Job? = null
    private var inFlight: Job? = null

    /**
     * \u8fde\u4e0d\u4e0a\u6a21\u578b(\u7f51\u7edc\u4e0d\u901a\u3001\u4ee3\u7406\u4e0d\u901a),\u6216\u8fde\u4e0a\u4e86\u5374\u7b49\u5230\u8d85\u65f6\u4e5f\u6ca1\u56de\u5e94\u65f6,\u6574\u4e2a\u505c\u4e00\u9635,\u4e0d\u662f\u53ea\u505c\u8fd9\u4e00\u6279\u7684\u90a3\u51e0\u6761\u901a\u77e5:\u8fd9\u548c\u901a\u77e5\u7684\u5185\u5bb9\u65e0\u5173,
     * \u53ea\u6309\u4f1a\u8bdd\u5404\u81ea\u51b7\u5374\u7684\u8bdd,\u6bcf\u6765\u4e00\u4e2a\u65b0\u4f1a\u8bdd\u90fd\u4f1a\u518d\u8fde\u4e00\u6b21(\u65b0\u4f1a\u8bdd\u4e0d\u5728\u51b7\u5374\u91cc),\u6765\u5f97\u591a\u7684\u65f6\u5019\u5c31\u662f\u4e0d\u505c\u5730\u91cd\u8fde\u3001\u767d\u8017\u8bf7\u6c42\u6b21\u6570\u3002
     * \u8fde\u7eed\u8fde\u4e0d\u4e0a\u51e0\u6b21\u505c\u5f97\u8d8a\u4e45([TriagePlanner.failureHoldMs])\u3002\u5224\u6210\u4e00\u6279\u3001\u7528\u6237\u70b9\u4e86\u91cd\u8bd5\u3001\u6362\u4e86\u670d\u52a1\u5546\u6216\u6a21\u578b\u3001\u91cd\u65b0\u5f00\u59cb\u770b\u5b88,\u90fd\u6e05\u6389\u3002
     * \u6ca1\u8fde\u4e0a\u7684\u90a3\u4e00\u6279\u7167\u65e7\u5f85\u5224\u5b9a,\u4e0d\u7b97\u5931\u8d25;\u8d85\u65f6\u7684\u90a3\u4e00\u6279\u7b97\u5931\u8d25(\u53ef\u80fd\u662f\u8fd9\u4e00\u6279\u672c\u8eab\u7684\u95ee\u9898,\u4e0d\u81ea\u52a8\u91cd\u53d1,\u7528\u6237\u53ef\u4ee5\u624b\u52a8\u518d\u8bd5)\u3002
     */
    private var unreachable = 0
    private var unreachableUntilMs = 0L
    /** \u505c\u4e0b\u65f6\u7528\u7684\u662f\u54ea\u4e00\u5bb6\u7684\u54ea\u4e2a\u6a21\u578b:\u6362\u4e86\u5c31\u4e0d\u518d\u505c\u3002\u6309\u670d\u52a1\u5546 id \u548c\u6a21\u578b\u540d\u8ba4(\u548c\u540c\u610f\u4e00\u6837),\u4e0d\u770b\u663e\u793a\u540d\u3001\u4e0d\u6bd4\u5bf9\u8c61\u3002 */
    private var unreachableTarget: TriageConsent? = null

    private fun reachableAgain() {
        unreachable = 0
        unreachableUntilMs = 0L
        unreachableTarget = null
    }

    /** \u6d4b\u8bd5\u770b:\u8ba1\u65f6(\u51d1\u6279\u6216\u51b7\u5374\u5230\u70b9)\u5728\u4e0d\u5728\u3002 */
    internal val timerActive: Boolean get() = timer?.isActive == true
    internal val requestActive: Boolean get() = inFlight?.isActive == true

    /**
     * \u770b\u5b88\u671f\u95f4\u4e00\u76f4\u8dd1;\u88ab\u53d6\u6d88(\u9501\u5c4f\u4e0d\u53d6\u6d88\u5b83,\u5173\u6389\u529f\u80fd\u3001\u5b8c\u5168\u9000\u51fa\u624d\u53d6\u6d88)\u65f6\u8ba1\u65f6\u548c\u8bf7\u6c42\u968f\u4e4b\u53d6\u6d88,\u6b63\u5728\u53d1\u7684\u90a3\u6279\u7167\u65e7\u5f85\u5224\u5b9a\u3002
     * [readLocked] \u6bcf\u6b21\u4ece\u7cfb\u7edf\u8bfb\u4e00\u6b21\u9501\u5c4f\u72b6\u6001(\u53d1\u8bf7\u6c42\u524d\u4e5f\u8bfb\u4e00\u6b21,\u4e0d\u53ea\u770b [locked] \u7684\u65e7\u503c)\u3002
     */
    suspend fun watch(locked: StateFlow<Boolean>, readLocked: () -> Boolean) {
        var mine: CoroutineScope? = null
        try {
            coroutineScope {
                mine = this
                // \u4e0a\u4e00\u6b21\u770b\u5b88\u7559\u4e0b\u7684(\u5b83\u7684\u6536\u5c3e\u53ef\u80fd\u8fd8\u6ca1\u8f6e\u5230)\u4e0d\u7b97\u6570:\u90a3\u4e00\u6279\u7167\u65e7\u5f85\u5224\u5b9a
                timer?.cancel()
                timer = null
                inFlight?.cancel()
                inFlight = null
                slot.release(this@TriageRunner)
                planner.abort()
                // \u91cd\u65b0\u5f00\u59cb\u770b\u5b88(\u5f00\u5173\u5173\u4e86\u53c8\u5f00\u3001\u56de\u5230\u524d\u53f0):\u4e0a\u4e00\u6b21\u56e0\u4e3a\u8fde\u4e0d\u4e0a\u800c\u505c\u7740\u7684\u4e0d\u63a5\u7740\u505c
                reachableAgain()
                host = this
                slot.listen(this@TriageRunner) { evaluate() }
                this@TriageRunner.readLocked = readLocked
                launch { inbox.state.collect { evaluate() } }
                launch { locked.collect { evaluate() } }
                launch { hooks.busy.collect { evaluate() } }
                awaitCancellation()
            }
        } finally {
            // \u505c\u4e86\u53c8\u9a6c\u4e0a\u91cd\u65b0\u5f00\u59cb\u770b\u5b88\u65f6,\u65b0\u7684\u90a3\u6b21\u53ef\u80fd\u5df2\u7ecf\u63a5\u624b:\u53ea\u6536\u62fe\u81ea\u5df1\u7684
            if (host === mine) {
                host = null
                timer = null
                inFlight = null
                planner.abort()
                publish(if (on()) TriageStatus.Paused else TriageStatus.Off)
                slot.unlisten(this)
                slot.release(this)
                slot.wakeOthers(this)
            }
        }
    }

    /** \u5f00\u5173\u3001\u540c\u610f\u3001\u9884\u7b97\u4e4b\u7c7b\u53d8\u4e86:\u91cd\u65b0\u770b\u4e00\u904d\u3002\u8981\u5728\u4e32\u884c\u534f\u7a0b\u4e0a\u8c03\u3002 */
    fun poke() {
        if (host != null) evaluate() else publish(if (on()) TriageStatus.Paused else TriageStatus.Off)
    }

    /**
     * \u4e0d\u518d\u6536\u7684 App(\u300c\u5e94\u7528\u8bbf\u95ee\u300d\u91cc\u7981\u7528\u4e86):\u6b63\u5728\u53d1\u7684\u662f\u5b83\u7684\u90a3\u4e00\u6279\u5c31\u53d6\u6d88(\u7167\u65e7\u5f85\u5224\u5b9a;\u8bb0\u5f55\u968f\u540e\u4ece\u6536\u4ef6\u7bb1\u91cc\u53bb\u6389,\u4e5f\u5c31\u4e0d\u518d\u53d1),
     * \u518d\u770b\u4e00\u904d\u3002\u8981\u5728\u4e32\u884c\u534f\u7a0b\u4e0a\u8c03,\u5728\u6536\u4ef6\u7bb1\u53bb\u6389\u8bb0\u5f55\u4e4b\u540e\u3002
     */
    fun dropApps(keep: (String) -> Boolean) {
        val pkg = planner.inFlightApp ?: return
        if (keep(pkg)) return
        stopRequest()
        poke()
    }

    /** \u300c\u5224\u5b9a\u5931\u8d25\u7684\u518d\u8bd5\u4e00\u6b21\u300d:\u70b9\u4e00\u6b21\u53ea\u591a\u8bd5\u4e00\u6b21\u3002\u8981\u5728\u4e32\u884c\u534f\u7a0b\u4e0a\u8c03\u3002 */
    fun retryFailed() {
        planner.retryFailed(clock())
        // \u7528\u6237\u5728\u7b49\u7ed3\u679c:\u8fde\u4e0d\u4e0a\u800c\u505c\u7740\u7684\u4e5f\u4e0d\u518d\u505c,\u9a6c\u4e0a\u518d\u8bd5
        reachableAgain()
        poke()
    }

    /** \u7528\u6237\u6539\u4e86\u9884\u7b97:\u4e0d\u518d\u8ba4\u4eca\u5929\u8bf7\u6c42\u65f6\u88ab\u62d2\u7684\u90a3\u6b21,\u6309\u8d26\u672c\u91cd\u65b0\u7b97\u3002 */
    fun budgetChanged() {
        planner.clearBudgetLatch()
        poke()
    }

    /** \u4e3b\u52a8\u80fd\u529b\u5173\u6389\u65f6:\u7ed3\u679c\u4e00\u5e76\u6e05\u6389(\u548c\u6536\u4ef6\u7bb1\u540c\u751f\u540c\u706d)\u3002 */
    fun clear() {
        stopRequest()
        timer?.cancel()
        timer = null
        planner.clear()
        publish(if (on()) TriageStatus.Paused else TriageStatus.Off)
    }

    /**
     * \u770b\u4e00\u904d\u73b0\u5728\u8be5\u505a\u4ec0\u4e48\u3002\u7528\u5230\u7684\u5916\u90e8\u4e1c\u897f(\u6a21\u578b\u914d\u7f6e\u3001\u7528\u91cf\u8d26\u672c)\u629b\u4e86\u5f02\u5e38\u4e5f\u4e0d\u80fd\u5e26\u57ae\u770b\u5b88(\u5b83\u548c\u9501\u5c4f\u7684\u770b\u5b88\u5728\u540c\u4e00\u4e2a\u4f5c\u4e1a\u91cc):
     * \u8bb0\u4e0b\u7c7b\u522b,\u5f53\u4f5c\u8fd9\u6b21\u4ec0\u4e48\u90fd\u4e0d\u505a\u3002
     */
    private fun evaluate() {
        try {
            evaluateOrThrow()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log("triage evaluate failed: ${e.javaClass.simpleName}")
            // \u5df2\u5f00\u4e86\u4e00\u6279\u3001\u8bf7\u6c42\u5374\u6ca1\u53d1\u51fa\u53bb:\u7b97\u8fd9\u6279\u5931\u8d25,\u514d\u5f97\u4e00\u76f4\u5361\u5728\u300c\u6b63\u5728\u53d1\u300d
            if (inFlight == null && planner.inFlightNow) planner.fail(clock())
            // \u5df2\u7ecf\u5728\u53d1\u7684\u8bf7\u6c42\u4e0d\u52a8:\u8bfb\u4e00\u4e0b\u914d\u7f6e\u51fa\u9519\u4e0d\u8bf4\u660e\u5b83\u8be5\u505c(\u505c\u4e86\u5b83\u5df2\u7ecf\u7b97\u8fc7\u94b1,\u56de\u5934\u8fd8\u5f97\u518d\u53d1\u4e00\u904d)\u3002\u53ea\u662f\u8fd9\u4e00\u56de\u4e0d\u53d1\u65b0\u7684\u3002
            // \u4f46\u53ea\u5728\u786e\u5b9e\u6ca1\u9501\u5c4f\u65f6\u624d\u7559\u7740:\u9501\u5c4f\u72b6\u6001\u8bfb\u4e0d\u51fa\u6765\u3001\u6216\u9501\u7740,\u7167\u65e7\u505c——\u9501\u5c4f\u4e0d\u53d1\u662f\u786c\u89c4\u77e9
            val unlocked = try { !readLocked() } catch (e: CancellationException) { throw e } catch (e: Exception) { false }
            if (inFlight != null && unlocked) publish(TriageStatus.Sending) else stopAndPublish(TriageStatus.Idle)
        }
    }

    private fun evaluateOrThrow() {
        val scope = host ?: return
        timer?.cancel()
        timer = null
        val now = clock()
        planner.sync(inbox.state.value, now)
        if (!on()) return stopAndPublish(TriageStatus.Off)
        if (suspended()) return stopAndPublish(TriageStatus.Suspended)
        if (readLocked()) return stopAndPublish(TriageStatus.Locked)
        when (TriageGate.of(true, consent(), hooks.target())) {
            TriageGate.NoModel -> return stopAndPublish(TriageStatus.NoModel)
            TriageGate.NeedsConsent -> return stopAndPublish(TriageStatus.NeedsConsent)
            else -> {}
        }
        // \u8fde\u4e0d\u4e0a\u6a21\u578b\u3001\u6b63\u505c\u7740:\u5230\u70b9\u518d\u770b(\u949f\u88ab\u5f80\u56de\u62e8\u4e86\u3001\u5269\u4e0b\u7684\u6bd4\u6700\u957f\u7684\u4e00\u7ea7\u8fd8\u957f\u7684\u4e0d\u7b97;\u6362\u4e86\u670d\u52a1\u5546\u6216\u6a21\u578b\u7684\u4e0d\u518d\u505c)
        if (unreachable > 0 && unreachableTarget?.covers(hooks.target()) != true) reachableAgain()
        val offlineFor = unreachableUntilMs - now
        if (unreachable > 0 && offlineFor > 0 && offlineFor <= TriagePlanner.BACKOFF_MS.last()) {
            timer = scope.launch {
                delay(offlineFor)
                timer = null
                evaluate()
            }
            return publish(TriageStatus.Unreachable)
        }
        when (val plan = planner.plan(unlocked = true, busy = hooks.busy.value, budgetLeft = budgetLeft(), nowMs = now)) {
            // \u5f52\u7eb3\u90a3\u8fb9\u6b63\u5728\u53d1:\u7b49\u5b83\u53d1\u5b8c(\u5b83\u53d1\u5b8c\u4f1a\u53eb\u8fd9\u8fb9\u518d\u770b\u4e00\u904d)
            is TriagePlan.Send -> if (slot.heldByOther(this)) publish(TriageStatus.Waiting) else send(scope, plan.packageName)
            is TriagePlan.WaitUntil -> {
                timer = scope.launch {
                    delay((plan.atMs - now).coerceAtLeast(0))
                    timer = null
                    evaluate()
                }
                publish(TriageStatus.Waiting)
            }
            is TriagePlan.Idle -> publish(when (plan.why) {
                TriagePlan.Why.Locked -> TriageStatus.Locked
                TriagePlan.Why.Nothing -> TriageStatus.Idle
                TriagePlan.Why.BudgetUsedUp -> budgetStatus()
                TriagePlan.Why.Busy -> TriageStatus.Busy
                TriagePlan.Why.InFlight -> TriageStatus.Sending
            })
        }
    }

    private fun send(scope: CoroutineScope, packageName: String) {
        val items = planner.begin(packageName)
        if (items.isEmpty()) return publish(TriageStatus.Idle)
        // \u540c\u610f\u662f\u5bf9\u7740\u8fd9\u4e00\u5bb6\u7684\u8fd9\u4e2a\u6a21\u578b\u7ed9\u7684:\u5bf9\u7740\u5efa\u6a21\u578b\u7528\u7684\u90a3\u4e2a\u76ee\u6807\u518d\u5bf9\u4e00\u6b21,\u56de\u6765\u65f6\u518d\u5bf9\u4e00\u6b21
        val consented = consent()
        // \u5efa\u6a21\u578b(\u8981\u89e3\u5bc6 Key)\u51fa\u9519\u7b97\u8fd9\u4e00\u6279\u5931\u8d25,\u4e0d\u7559\u7740\u5f85\u5224\u5b9a:\u5426\u5219\u6bcf\u6765\u4e00\u6761\u90fd\u518d\u51fa\u4e00\u6b21\u9519
        val built = try {
            hooks.model(ProactiveCall.Triage)
        } catch (e: Exception) {
            planner.fail(clock())
            log("triage model unavailable: ${e.javaClass.simpleName}")
            return publish(TriageStatus.Idle)
        }
        if (built == null || consented == null) {
            planner.abort()
            return publish(TriageStatus.NoModel)
        }
        // \u95e8\u53e3\u67e5\u8fc7\u4e4b\u540e\u914d\u7f6e\u53ef\u80fd\u53d8\u4e86:\u5efa\u6a21\u578b\u7528\u7684\u4e0d\u662f\u540c\u610f\u8fc7\u7684\u90a3\u4e2a,\u5c31\u4e0d\u53d1(\u7167\u65e7\u5f85\u5224\u5b9a,\u7b49\u7528\u6237\u91cd\u65b0\u786e\u8ba4)
        if (!consented.covers(built.target)) {
            planner.abort()
            log("triage not sent: target is not the consented one")
            return publish(TriageStatus.NeedsConsent)
        }
        val model = built.model
        val lang = language()
        publish(TriageStatus.Sending)
        // \u5148\u8bb0\u4e0b\u4f5c\u4e1a\u518d\u5f00\u59cb\u8dd1:\u8bf7\u6c42\u4f53\u91cc\u8981\u62ff\u5b83\u548c inFlight \u6bd4
        val job = scope.launch(start = CoroutineStart.LAZY) {
            // \u8fd9\u91cc\u629b\u51fa\u53bb\u4f1a\u5e26\u57ae\u6574\u4e2a\u770b\u5b88(\u9501\u5c4f\u3001\u5f52\u7eb3\u90fd\u5728\u91cc\u9762):\u8bfb\u56de\u590d\u65f6\u51fa\u4e86\u610f\u5916\u4e5f\u53ea\u7b97\u8fd9\u6279\u5931\u8d25
            val result = try {
                NoticeTriage(model, lang).triage(items)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("triage request failed: ${e.javaClass.simpleName}")
                TriageResult.Failed()
            }
            // \u5df2\u7ecf\u4e0d\u662f\u5728\u53d1\u7684\u90a3\u4e00\u4e2a(\u88ab\u53d6\u6d88\u4e86,\u6a21\u578b\u5374\u8fd8\u662f\u56de\u6765\u4e86;\u65b0\u7684\u4e00\u6279\u53ef\u80fd\u5df2\u7ecf\u5728\u53d1):\u4ec0\u4e48\u90fd\u4e0d\u52a8
            if (inFlight !== coroutineContext.job) return@launch
            inFlight = null
            slot.release(this@TriageRunner)
            // \u7528\u4e0a\u7ed3\u679c\u65f6\u4e5f\u4e00\u6837:\u51fa\u4e86\u610f\u5916\u5c31\u5f53\u8fd9\u6279\u5931\u8d25
            try {
                val now = clock()
                planner.sync(inbox.state.value, now)
                val stillConsented = runCatching { on() && consent() == consented && consented.covers(hooks.target()) }.getOrDefault(false)
                if (!stillConsented) {
                    planner.abort()
                    log("triage result dropped: consent or switch changed")
                } else when (result) {
                    is TriageResult.Judged -> {
                        planner.surfaceCap = surfaceCap()
                        planner.finish(result.verdicts, now)
                        reachableAgain()
                    }
                    is TriageResult.Failed -> {
                        // \u6ca1\u8fde\u4e0a:\u548c\u8fd9\u4e00\u6279\u7684\u5185\u5bb9\u65e0\u5173,\u8fd9\u4e00\u6279\u7167\u65e7\u5f85\u5224\u5b9a\u3002\u522b\u7684\u5931\u8d25\u8bb0\u5728\u8fd9\u4e00\u6279\u4e0a
                        if (result.unreachable) planner.abort() else planner.fail(now)
                        // \u6ca1\u8fde\u4e0a\u3001\u6216\u7b49\u5230\u8d85\u65f6\u4e5f\u6ca1\u56de\u5e94:\u6574\u4e2a\u505c\u4e00\u9635\u518d\u8bd5(\u89c1 unreachable)
                        if (result.unreachable || result.unanswered) {
                            unreachable++
                            unreachableUntilMs = now + TriagePlanner.failureHoldMs(unreachable)
                            unreachableTarget = TriageConsent.of(built.target)
                        }
                    }
                    TriageResult.BudgetExhausted -> planner.budgetExhausted(now)
                }
                // \u5931\u8d25\u7684\u5199\u660e\u662f\u54ea\u4e00\u79cd(\u6ca1\u8fde\u4e0a / \u56de\u590d\u8bfb\u4e0d\u61c2),\u53ea\u6709\u8fd9\u51e0\u4e2a\u5b57,\u6ca1\u6709\u5185\u5bb9
                val why = (result as? TriageResult.Failed)
                    ?.let { if (it.unreachable) " unreachable" else if (it.unanswered) " unanswered" else if (it.unreadable) " unreadable" else "" }.orEmpty()
                log("triage batch: ${result.javaClass.simpleName}$why, ${items.size} items")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("triage apply failed: ${e.javaClass.simpleName}")
                if (planner.inFlightNow) planner.fail(clock())
            }
            // \u5148\u770b\u81ea\u5df1\u8fd8\u6709\u6ca1\u6709\u8981\u53d1\u7684(\u5224\u5b9a\u5148),\u518d\u53eb\u7b49\u7740\u7684\u5f52\u7eb3
            evaluate()
            slot.wakeOthers(this@TriageRunner)
        }
        slot.take(this)
        inFlight = job
        job.start()
    }

    /** \u5224\u5b9a\u90a3\u4efd([ProactiveBudget.TRIAGE_SHARE_PERCENT]%)\u8fd8\u6709\u6ca1\u6709;\u6574\u4efd\u91cc\u4f59\u4e0b\u7684\u7559\u7ed9\u4e3b\u52a8\u80fd\u529b\u7684\u5176\u4ed6\u7528\u9014\u3002 */
    private fun budgetLeft(): Boolean = triageExhausted() == null

    private fun triageExhausted(): ProactiveBudget.Limit? =
        ProactiveBudget.triageExhausted(hooks.tokensToday(), hooks.callsToday(), budgetLimit())

    /**
     * \u505c\u4e0b\u662f\u56e0\u4e3a\u54ea\u4e00\u9879:\u5148\u770b\u5224\u5b9a\u90a3\u4efd;\u90a3\u4efd\u8fd8\u6709\u3001\u5374\u662f\u8bf7\u6c42\u65f6\u88ab\u62d2(\u5f53\u5929\u8bb0\u7740,\u522b\u7684\u7528\u9014\u628a\u6574\u4efd\u7528\u5b8c\u4e86)\u7684,\u770b\u6574\u4efd\u91cc\u54ea\u9879\u7528\u5b8c;
     * \u90fd\u770b\u4e0d\u51fa(\u8d26\u672c\u8fd8\u6ca1\u8ddf\u4e0a)\u6309 Token \u7b97\u3002
     */
    private fun budgetStatus(): TriageStatus {
        val limit = triageExhausted()
            ?: ProactiveBudget.exhausted(hooks.tokensToday(), hooks.callsToday(), budgetLimit())
            ?: ProactiveBudget.Limit.Tokens
        return if (limit == ProactiveBudget.Limit.Calls) TriageStatus.CallsUsedUp else TriageStatus.TokensUsedUp
    }

    /** \u53d6\u6d88\u6b63\u5728\u53d1\u7684\u8bf7\u6c42(\u9501\u5c4f\u3001\u5173\u6389\u3001\u6362\u4e86\u670d\u52a1\u5546):\u90a3\u4e00\u6279\u7167\u65e7\u5f85\u5224\u5b9a\u3002 */
    private fun stopRequest() {
        val job = inFlight ?: return
        inFlight = null
        job.cancel()
        planner.abort()
        log("triage request cancelled")
        slot.release(this)
        slot.wakeOthers(this)
    }

    private fun stopAndPublish(status: TriageStatus) {
        stopRequest()
        publish(status)
    }

    private fun publish(status: TriageStatus) {
        mutable.value = TriageState(status, planner.marks(), planner.counts())
    }
}
