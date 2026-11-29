package com.orbit.assistant.takeover

import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.safety.gate.TargetAppRestoreFailed
import com.orbit.assistant.core.tool.HandBack
import com.orbit.assistant.core.tool.HandBackOutcome
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** \u63a5\u7ba1\u8981\u7528\u5230\u7684\u8bbe\u5907\u80fd\u529b\u4e0e Agent \u52a8\u4f5c;\u7531\u4efb\u52a1\u670d\u52a1\u6309\u5f53\u524d\u4efb\u52a1\u5b9e\u73b0\u3002\u4efb\u52a1\u7f16\u53f7\u65e0\u6548\u65f6\u4e3a -1\u3002 */
interface TakeoverPort {
    /** Agent \u865a\u62df\u5c4f\u6700\u4e0a\u9762\u7684\u4efb\u52a1\u3002 */
    suspend fun agentTopTask(): Int
    /** launch_app \u6253\u5f00\u7684\u90a3\u4e2a\u4efb\u52a1\u4e0e\u5305\u3002 */
    suspend fun targetTask(): Int
    fun targetPackage(): String?
    suspend fun packageOf(taskId: Int): String?
    /** \u4efb\u52a1\u6240\u5728\u7684\u5c4f;\u4efb\u52a1\u5df2\u7ecf\u4e0d\u5728\u4e86(\u9875\u9762\u529e\u5b8c\u81ea\u5df1\u5173\u6389\u4e86)\u4e3a -1\u3002 */
    suspend fun displayOf(taskId: Int): Int
    suspend fun moveToMain(taskId: Int): Boolean
    suspend fun moveBack(taskId: Int): Boolean
    /** \u632a\u56de\u76ee\u6807 App\u3002\u65e7\u4efb\u52a1\u5df2\u6d88\u5931\u65f6\u6309\u540c\u4e00\u4efd App \u6062\u590d,\u6062\u590d\u4e0d\u4e86\u629b [TargetAppRestoreFailed]\u3002 */
    suspend fun restoreTarget(): Boolean
    /** \u5f00\u6216\u5173\u8be5 App \u7684\u58f0\u97f3\u3002 */
    fun setSound(packageName: String, on: Boolean)
    /** \u7528\u6237\u660e\u786e\u6062\u590d\u58f0\u97f3;\u5b9e\u73b0\u8981\u8fde\u540c\u672c\u6b21\u4efb\u52a1\u7684\u81ea\u52a8\u9759\u97f3\u89c4\u5219\u4e00\u8d77\u66f4\u65b0\u3002 */
    fun unmute(packageName: String) = setSound(packageName, true)
    /** \u7528\u6237\u660e\u786e\u518d\u9759\u4e0a;\u5b9e\u73b0\u4e0d\u8d70\u81ea\u52a8\u9759\u97f3\u7684\u5224\u5b9a(\u663e\u5f0f\u610f\u56fe\u4f18\u5148),\u5e76\u8fde\u540c\u672c\u6b21\u4efb\u52a1\u7684\u81ea\u52a8\u9759\u97f3\u89c4\u5219\u4e00\u8d77\u66f4\u65b0\u3002 */
    fun muteAgain(packageName: String) = setSound(packageName, false)
    /** \u5f00\u59cb\u6570\u7528\u6237\u5728\u4e3b\u5c4f\u4e0a\u5bf9\u8be5\u5305\u7684\u64cd\u4f5c;App \u4ea4\u5230\u7528\u6237\u624b\u4e0a\u65f6\u8c03\u7528\u3002 */
    fun watchInput(packageName: String)
    /** \u6b64\u523b\u6570\u5230\u7684\u64cd\u4f5c\u548c\u6240\u5728\u9875\u9762;\u6ca1\u5728\u6570\u65f6\u4e3a null\u3002 */
    suspend fun handoverActivity(): HandoverActivity?
    fun stopWatching()
    /** \u628a\u63a5\u7ba1\u7684\u7ed3\u5c40\u4ea4\u8fd8 Agent \u5faa\u73af\u3002 */
    suspend fun resume(result: HandBack)
    fun cancel()

    /**
     * \u5f53\u524d\u754c\u9762\u662f\u7f51\u9875\u65f6,\u628a\u5f53\u524d\u6807\u7b7e(\u540c\u4e00\u4e2a\u9875\u9762)\u62ff\u5230\u4e3b\u5c4f\u7ed9\u7528\u6237:\u6210\u529f true,\u5931\u8d25 false;\u4e0d\u662f\u7f51\u9875\u754c\u9762\u4e3a null,\u8d70\u632a\u4efb\u52a1\u7684\u8001\u8def\u3002
     * [key] \u662f\u8fd9\u6b21\u7b49\u5f85\u7684\u7f16\u53f7,\u7f51\u9875\u63a5\u7ba1\u754c\u9762\u4e0a\u7684\u6309\u94ae\u5e26\u7740\u5b83\u3002
     */
    suspend fun showWeb(reason: String, key: Int): Boolean? = null

    /** \u628a\u7f51\u9875\u6807\u7b7e\u653e\u56de\u540e\u53f0,\u8fd4\u56de\u63a5\u7ba1\u671f\u95f4\u7684\u64cd\u4f5c\u6b21\u6570\u548c\u9875\u9762\u6807\u9898;[loggedIn] \u65f6\u628a\u5f53\u524d\u7f51\u7ad9\u8bb0\u4e3a\u300c\u7528\u6237\u767b\u5f55\u8fc7\u300d\u3002 */
    suspend fun returnWeb(loggedIn: Boolean): HandoverActivity? = null

    /** \u4e3b\u5c4f\u4e0a\u7684\u7f51\u9875\u754c\u9762\u6b64\u523b\u88ab\u5360\u7740(\u8bbe\u7f6e\u9875\u7684\u7f51\u7ad9\u767b\u5f55\u5f00\u7740):[showWeb] \u5931\u8d25\u65f6\u636e\u6b64\u544a\u8bc9\u7528\u6237\u300c\u5148\u628a\u90a3\u8fb9\u5f04\u5b8c\u300d\u800c\u4e0d\u662f\u300c\u632a\u52a8\u5931\u8d25\u300d\u3002 */
    fun webBusy(): Boolean = false
}

/**
 * \u4e3b\u5c4f\u4e00\u6b21\u53ea\u4ea4\u4e00\u4e2a App \u7ed9\u7528\u6237:\u51e0\u4e2a\u4efb\u52a1\u540c\u65f6\u8bf7\u6c42\u63a5\u7ba1\u65f6\u6309\u5148\u540e\u6392\u961f,\u53ea\u6709\u6392\u5728\u6700\u524d\u7684\u80fd\u300c\u6211\u6765\u5904\u7406\u300d\u3002
 * \u6392\u961f\u7684\u662f\u5404\u4efb\u52a1\u7684 [Takeover];[changes] \u6bcf\u6b21\u8fdb\u51fa\u961f\u90fd\u53d8,\u4efb\u52a1\u670d\u52a1\u636e\u6b64\u91cd\u753b\u901a\u77e5\u3002
 * \u6392\u5728\u540e\u9762\u7684\u4e0d\u8ba1\u7b49\u5f85\u65f6\u9650,\u6392\u5230\u6700\u524d\u65f6\u624d\u5f00\u59cb\u8ba1\u65f6(\u89c1 [Takeover.reachedFront])\u3002
 */
class TakeoverQueue {
    private val waiting = mutableListOf<Takeover>()
    private val _changes = MutableStateFlow(0)
    val changes: StateFlow<Int> = _changes.asStateFlow()

    @Synchronized fun join(owner: Takeover) {
        if (waiting.none { it === owner }) { waiting += owner; _changes.value++ }
    }

    fun leave(owner: Takeover) {
        val front = synchronized(this) {
            val wasFirst = waiting.firstOrNull() === owner
            if (!waiting.removeAll { it === owner }) return
            _changes.value++
            waiting.firstOrNull()?.takeIf { wasFirst }
        }
        front?.reachedFront()
    }

    /** \u4e0d\u5728\u961f\u91cc\u7684(\u6ca1\u5728\u7b49\u63a5\u7ba1)\u4e5f\u7b97\u6700\u524d:\u5b83\u4e0d\u4f1a\u6321\u522b\u4eba,\u4e5f\u4e0d\u88ab\u522b\u4eba\u6321\u3002 */
    @Synchronized fun isFirst(owner: Any): Boolean = waiting.indexOfFirst { it === owner } <= 0

    /** [owner] \u524d\u9762\u8fd8\u6709\u51e0\u4e2a\u4efb\u52a1\u5728\u7b49\u7528\u6237\u5904\u7406;\u4e0d\u5728\u961f\u91cc\u4e3a -1\u3002 */
    @Synchronized fun ahead(owner: Any): Int = waiting.indexOfFirst { it === owner }

    /** \u6392\u5728 [owner] \u540e\u9762\u8fd8\u6709\u51e0\u4e2a\u4efb\u52a1\u7b49\u7528\u6237\u5904\u7406\u3002 */
    @Synchronized fun behind(owner: Any): Int {
        val i = waiting.indexOfFirst { it === owner }
        return if (i < 0) 0 else waiting.size - 1 - i
    }
}

/**
 * \u63a5\u7ba1\u7684\u72b6\u6001\u673a:Agent \u8bf7\u6c42\u63a5\u7ba1 → \u7b49\u5f85 →\u300c\u6211\u6765\u5904\u7406\u300d\u628a\u865a\u62df\u5c4f\u6700\u4e0a\u9762\u7684\u4efb\u52a1\u632a\u5230\u4e3b\u5c4f →
 * \u300c\u5904\u7406\u597d\u4e86\u300d/\u300c\u6211\u81ea\u5df1\u505a\u5b8c\u4e86\u300d\u632a\u56de\u5e76\u4ea4\u8fd8 Agent;\u300c\u8df3\u8fc7\u300d\u4e0d\u5904\u7406\u76f4\u63a5\u4ea4\u8fd8(App \u5728\u4e3b\u5c4f\u5c31\u5148\u632a\u56de);
 * \u4efb\u4f55\u65f6\u5019\u90fd\u53ef\u300c\u53d6\u6d88\u4efb\u52a1\u300d,\u53d6\u6d88\u65f6 App \u7559\u5728\u539f\u5904\u3002
 * \u6ca1\u4eba\u70b9\u300c\u6211\u6765\u5904\u7406\u300d\u65f6\u4fdd\u7559\u4efb\u52a1\u548c\u73b0\u573a,\u6bcf\u9694 [TAKEOVER_WAIT_TIMEOUT_MS] \u63d0\u9192\u4e00\u6b21,\u4e0d\u628a\u7b49\u5f85\u53d8\u6210\u5931\u8d25;
 * \u63a5\u624b\u4e4b\u540e\u4e0d\u518d\u8ba1\u65f6\u3002\u8ba1\u65f6\u8dd1\u5728 [scope] \u4e0a,[now] \u91cf\u63a5\u624b\u65f6\u957f;\u6d4b\u8bd5\u6362\u6210\u865a\u62df\u65f6\u95f4\u3002
 * \u7ed9\u4e86 [queue] \u65f6\u548c\u5176\u4ed6\u4efb\u52a1\u7684\u63a5\u7ba1\u6392\u961f,\u6392\u5728\u540e\u9762\u7684\u4e0d\u80fd\u300c\u6211\u6765\u5904\u7406\u300d\u3002
 */
class Takeover(
    private val port: TakeoverPort,
    private val scope: CoroutineScope,
    private val queue: TakeoverQueue? = null,
    private val remind: () -> Unit = {},
    private val now: () -> Long = System::currentTimeMillis,
) {
    enum class Stage { None, Waiting, HandedOver }
    enum class Problem { MoveToMainFailed, MoveBackFailed, WebBusy }

    private val _stage = MutableStateFlow(Stage.None)
    val stage: StateFlow<Stage> = _stage.asStateFlow()
    private val _problem = MutableStateFlow<Problem?>(null)
    /** \u6700\u8fd1\u4e00\u6b21\u632a\u52a8\u5931\u8d25\u7684\u539f\u56e0,\u4e0b\u4e00\u6b21\u6210\u529f\u540e\u6e05\u7a7a\u3002 */
    val problem: StateFlow<Problem?> = _problem.asStateFlow()

    /** App \u5728\u7528\u6237\u624b\u4e0a(\u4e3b\u5c4f):\u8fd9\u65f6\u5b83\u4e0d\u5728\u865a\u62df\u5c4f\u4e0a\u662f\u6709\u610f\u7684,\u4e0d\u7b97\u300c\u88ab\u7528\u6237\u62ff\u8d70\u300d\u3002 */
    val handedOver: Boolean get() = _stage.value == Stage.HandedOver

    private val mutex = Mutex()
    /** \u5f53\u524d\u8fd9\u6b21\u7b49\u5f85,\u548c\u5df2\u7ecf\u4ea4\u8fd8\u7684\u90a3\u6b21;\u540c\u4e00\u4e2a\u72b6\u6001\u5728\u5faa\u73af\u5f80\u4e0b\u8d70\u4e4b\u524d\u88ab\u518d\u6b21\u53d1\u5e03\u65f6\u4e0d\u80fd\u91cd\u65b0\u8fdb\u5165\u7b49\u5f85\u3002 */
    @Volatile private var current: TaskState.WaitingTakeover? = null
    @Volatile private var answered: TaskState.WaitingTakeover? = null
    /** \u7b2c\u51e0\u6b21\u7b49\u5f85;\u901a\u77e5\u6309\u94ae\u5e26\u7740\u5b83,\u70b9\u5230\u7684\u82e5\u662f\u4e0a\u4e00\u6b21\u7b49\u5f85\u9057\u7559\u7684\u5c31\u4e0d\u7b97\u6570\u3002 */
    @Volatile var waitKey = 0
        private set
    /** \u4ea4\u5230\u7528\u6237\u624b\u4e0a\u7684\u662f\u7f51\u9875\u6807\u7b7e(\u4e0d\u662f\u632a\u5230\u4e3b\u5c4f\u7684\u4efb\u52a1)\u3002 */
    private var handedWeb = false
    /** \u632a\u5230\u4e3b\u5c4f\u7684\u4efb\u52a1\u548c\u5b83\u7684\u5305\u3002 */
    private var handed = -1
    private var handedPackage: String? = null
    private var handedAt = 0L
    private var timer: Job? = null

    fun onState(state: TaskState) {
        when (state) {
            is TaskState.WaitingTakeover -> if (state !== answered && _stage.value == Stage.None) {
                current = state
                queue?.join(this)
                waitKey++
                _problem.value = null
                _stage.value = Stage.Waiting
                // \u6392\u5728\u522b\u7684\u4efb\u52a1\u7684\u63a5\u7ba1\u540e\u9762\u65f6\u5148\u4e0d\u8ba1\u65f6:\u7528\u6237\u8fd8\u6ca1\u7a7a\u770b\u5b83
                if (queue == null || queue.isFirst(this)) armTimer(state)
            }
            // \u7b49\u5f85\u63a5\u7ba1\u65f6\u5faa\u73af\u505c\u5728\u90a3\u91cc,\u4e0d\u4f1a\u53d1\u5e03\u522b\u7684\u72b6\u6001;\u53d1\u5e03\u4e86\u522b\u7684\u5c31\u662f\u4ea4\u8fd8\u540e\u5f80\u4e0b\u8d70\u4e86,\u6216\u4efb\u52a1\u7ed3\u675f\u4e86
            else -> {
                stopTimer()
                if (_stage.value == Stage.HandedOver) port.stopWatching()
                current = null
                answered = null
                handedWeb = false
                queue?.leave(this)
                handed = -1
                handedPackage = null
                _stage.value = Stage.None
                _problem.value = null
            }
        }
    }

    /** \u300c\u6211\u6765\u5904\u7406\u300d\u3002 */
    suspend fun handOver(key: Int? = null): Boolean = mutex.withLock {
        if (_stage.value != Stage.Waiting || !keyMatches(key)) return false
        if (queue != null && !queue.isFirst(this)) return false
        // \u5148\u6807\u8bb0\u518d\u632a:\u8f6e\u8be2\u300c\u88ab\u632a\u8d70\u300d\u7684\u76d1\u89c6\u5668\u53ef\u80fd\u5728\u632a\u52a8\u521a\u5b8c\u6210\u65f6\u5c31\u770b\u5230
        _stage.value = Stage.HandedOver
        // \u7f51\u9875\u754c\u9762:\u628a\u540c\u4e00\u4e2a\u6807\u7b7e\u62ff\u5230\u773c\u524d,\u4e0d\u632a\u4efb\u52a1\u3001\u4e0d\u52a8\u58f0\u97f3
        when (port.showWeb(current?.reason ?: "other", waitKey)) {
            true -> {
                handedWeb = true
                stopTimer()
                handedAt = now()
                _problem.value = null
                return true
            }
            false -> {
                _stage.value = Stage.Waiting
                _problem.value = if (port.webBusy()) Problem.WebBusy else Problem.MoveToMainFailed
                return false
            }
            null -> Unit
        }
        // \u632a\u865a\u62df\u5c4f\u6700\u4e0a\u9762\u7684\u4efb\u52a1:App \u5e38\u628a\u767b\u5f55\u3001\u4ed8\u6b3e\u9875\u5f00\u5728\u53e6\u4e00\u4e2a\u4efb\u52a1\u91cc
        val id = port.agentTopTask().takeIf { it >= 0 } ?: port.targetTask()
        if (id >= 0) {
            if (!port.moveToMain(id)) {
                _stage.value = Stage.Waiting
                _problem.value = Problem.MoveToMainFailed
                return false
            }
            handed = id
            handedPackage = port.packageOf(id) ?: port.targetPackage()
        }
        stopTimer()
        handedAt = now()
        _problem.value = null
        handedPackage?.let {
            port.setSound(it, true)
            port.watchInput(it)
        }
        true
    }

    /** \u300c\u5904\u7406\u597d\u4e86\u300d:Agent \u5148\u8bfb\u5c4f\u6838\u5b9e\u518d\u7ee7\u7eed\u3002 */
    suspend fun handBack(key: Int? = null): Boolean = giveBack(HandBack(HandBackOutcome.complete), key)

    /** \u300c\u6211\u81ea\u5df1\u505a\u5b8c\u4e86\u300d:Agent \u4e0d\u518d\u64cd\u4f5c,\u53ea\u6838\u5b9e\u7ed3\u679c\u5e76\u7ed3\u675f\u3002 */
    suspend fun finishedMyself(key: Int? = null): Boolean = giveBack(HandBack(HandBackOutcome.complete, userFinished = true), key)

    /**
     * \u6d6e\u5c42\u6062\u590d\u58f0\u97f3\u53ea\u63a5\u7ba1\u771f\u6b63\u4ea4\u5230\u7528\u6237\u624b\u4e0a\u7684 App;\u7b49\u5f85\u63a5\u7ba1\u3001\u7f51\u9875\u63a5\u7ba1\u6216\u6ca1\u6709\u76ee\u6807\u5305\u90fd\u8fd4\u56de false,
     * \u8ba9\u8c03\u7528\u65b9\u8d70\u666e\u901a\u624b\u673a\u97f3\u9891\u8def\u5f84\u3002\u8fd4\u56de true \u8868\u793a\u8fd9\u6761\u63a5\u7ba1\u8def\u5f84\u5df2\u5904\u7406,\u4e0d\u4ee3\u8868 shell \u5199\u64cd\u4f5c\u4e00\u5b9a\u6210\u529f\u3002
     */
    @Synchronized
    fun unmute(): Boolean {
        if (_stage.value != Stage.HandedOver || handedWeb) return false
        val packageName = handedPackage ?: return false
        port.unmute(packageName)
        return true
    }

    /** \u6d6e\u5c42\u628a\u58f0\u97f3\u518d\u9759\u56de\u53bb;\u6761\u4ef6\u4e0e\u8def\u7531\u540c [unmute]\u3002 */
    @Synchronized
    fun muteBack(): Boolean {
        if (_stage.value != Stage.HandedOver || handedWeb) return false
        val packageName = handedPackage ?: return false
        port.muteAgain(packageName)
        return true
    }

    /** \u4ea4\u5230\u7528\u6237\u624b\u4e0a(\u4e0d\u662f\u7f51\u9875)\u7684\u90a3\u4e2a\u5305;\u5176\u4f59\u72b6\u6001\u4e3a null\u3002\u6d6e\u5c42\u7684\u58f0\u97f3\u5f00\u5173\u636e\u6b64\u53d6\u952e\u3002 */
    val handedOverPackage: String? get() = handedPackage.takeIf { _stage.value == Stage.HandedOver && !handedWeb }

    /** \u300c\u8df3\u8fc7\u300d:\u4e0d\u5904\u7406,\u544a\u8bc9 Agent \u6ca1\u6709\u53d1\u751f\u4ea4\u56de;App \u82e5\u5728\u4e3b\u5c4f\u5148\u632a\u56de,\u632a\u4e0d\u56de\u5c31\u4fdd\u6301\u539f\u72b6\u3002 */
    suspend fun skip(key: Int? = null): Boolean = giveBack(HandBack(HandBackOutcome.skipped), key)

    /**
     * \u7f51\u9875\u63a5\u7ba1\u754c\u9762\u4e0a\u6309\u4e86\u7cfb\u7edf\u8fd4\u56de\u952e =\u300c\u5148\u653e\u7740\u300d:\u6807\u7b7e\u653e\u56de\u540e\u53f0,\u4efb\u52a1\u56de\u5230\u7b49\u5f85\u63a5\u7ba1(\u901a\u77e5\u8fd8\u5728,\u53ef\u4ee5\u518d\u70b9\u300c\u6211\u6765\u5904\u7406\u300d),
     * \u7b49\u5f85\u4f1a\u91cd\u65b0\u6309\u95f4\u9694\u63d0\u9192\u3002\u53ea\u5728\u5df2\u7ecf\u63a5\u624b\u65f6\u6709\u6548\u3002
     */
    suspend fun putAside(key: Int? = null): Boolean = mutex.withLock {
        if (_stage.value != Stage.HandedOver || !handedWeb || !keyMatches(key)) return false
        port.returnWeb(loggedIn = false)
        handedWeb = false
        _stage.value = Stage.Waiting
        current?.let(::armTimer)
        true
    }

    /** \u300c\u53d6\u6d88\u4efb\u52a1\u300d:App \u82e5\u5728\u4e3b\u5c4f\u5c31\u7559\u5728\u4e3b\u5c4f,\u4e0d\u4ece\u7528\u6237\u773c\u524d\u62bd\u8d70;\u7f51\u9875\u6807\u7b7e\u5219\u653e\u56de\u540e\u53f0(\u4efb\u52a1\u7684\u6807\u7b7e\u968f\u540e\u5173\u6389)\u3002 */
    suspend fun cancel() = mutex.withLock {
        stopTimer()
        if (handedWeb) {
            port.returnWeb(loggedIn = false)
            handedWeb = false
        }
        if (_stage.value == Stage.HandedOver) port.stopWatching()
        handed = -1
        handedPackage = null
        _stage.value = Stage.None
        _problem.value = null
        queue?.leave(this)
        port.cancel()
    }

    /** \u6ca1\u5e26 key(\u5e94\u7528\u5185\u6309\u94ae)\u603b\u662f\u8ba4;\u5e26\u4e86\u7684\u5fc5\u987b\u662f\u5f53\u524d\u8fd9\u6b21\u7b49\u5f85\u3002 */
    private fun keyMatches(key: Int?) = key == null || key == waitKey

    private suspend fun giveBack(result: HandBack, key: Int?): Boolean = mutex.withLock {
        if (!keyMatches(key)) false else giveBackLocked(result)
    }

    private suspend fun giveBackLocked(given: HandBack): Boolean {
        val from = _stage.value
        if (from == Stage.None) return false
        var result = given
        if (from == Stage.HandedOver && handedWeb) {
            // \u4ea4\u56de(\u5b8c\u6210\u6216\u6211\u81ea\u5df1\u505a\u5b8c\u4e86)\u90fd\u7b97\u7528\u6237\u5728\u8fd9\u4e2a\u7f51\u7ad9\u4e0a\u767b\u5f55\u8fc7;\u8df3\u8fc7\u5219\u4e0d\u7b97
            val done = result.outcome == HandBackOutcome.complete
            val activity = port.returnWeb(loggedIn = done)
            if (done) result = result.copy(durationMs = now() - handedAt, inputCount = activity?.inputCount, stoppedAt = activity?.stoppedAt, url = activity?.url)
            handedWeb = false
        } else if (from == Stage.HandedOver) {
            // \u505c\u5728\u54ea\u4e00\u9875\u8981\u5728\u632a\u56de\u4e4b\u524d\u770b:\u632a\u56de\u540e\u5b83\u5c31\u4e0d\u5728\u4e3b\u5c4f\u4e86
            if (result.outcome == HandBackOutcome.complete) {
                val activity = port.handoverActivity()
                result = result.copy(durationMs = now() - handedAt, inputCount = activity?.inputCount, stoppedAt = activity?.stoppedAt)
            }
            // \u4ea4\u51fa\u53bb\u7684\u5176\u4ed6\u9875\u9762\u53ef\u80fd\u529e\u5b8c\u5c31\u5173\u6389\u4e86;launch_app \u7684\u76ee\u6807\u5373\u4f7f\u6362\u4e86\u4efb\u52a1\u7f16\u53f7\u4e5f\u8981\u6062\u590d
            val target = port.targetTask()
            if (handed >= 0 && handed != target && port.displayOf(handed) == MAIN_DISPLAY && !port.moveBack(handed)) {
                _problem.value = Problem.MoveBackFailed
                return false
            }
            try {
                if (target >= 0 && !port.restoreTarget()) {
                    _problem.value = Problem.MoveBackFailed
                    return false
                }
            } catch (e: TargetAppRestoreFailed) {
                result = result.copy(appReturnFailure = e.message)
            }
            port.stopWatching()
            setOfNotNull(handedPackage, port.targetPackage()).forEach { port.setSound(it, false) }
            handed = -1
            handedPackage = null
        }
        stopTimer()
        _problem.value = null
        _stage.value = Stage.None
        answered = current
        queue?.leave(this)
        port.resume(result)
        return true
    }

    /** \u524d\u9762\u7684\u63a5\u7ba1\u5904\u7406\u5b8c,\u8f6e\u5230\u8fd9\u4e00\u4e2a:\u4ece\u73b0\u5728\u8d77\u6309\u95f4\u9694\u63d0\u9192\u3002 */
    internal fun reachedFront() {
        val waiting = current
        if (_stage.value == Stage.Waiting && waiting != null && timer == null) armTimer(waiting)
    }

    private fun armTimer(state: TaskState.WaitingTakeover) {
        timer?.cancel()
        timer = scope.launch {
            while (true) {
                delay(TAKEOVER_WAIT_TIMEOUT_MS)
                val waiting = mutex.withLock {
                    // \u5df2\u7ecf\u63a5\u624b\u3001\u4ea4\u8fd8\u6216\u6362\u6210\u4e86\u4e0b\u4e00\u6b21\u7b49\u5f85\u65f6\u4e0d\u518d\u63d0\u9192\u3002
                    _stage.value == Stage.Waiting && current === state
                }
                if (!waiting) break
                remind()
            }
        }
    }

    private fun stopTimer() {
        timer?.cancel()
        timer = null
    }

    companion object {
        private const val MAIN_DISPLAY = 0
        /** \u8fd8\u6ca1\u70b9\u300c\u6211\u6765\u5904\u7406\u300d\u65f6\u91cd\u590d\u63d0\u9192\u7684\u95f4\u9694;\u63a5\u624b\u4e4b\u540e\u4e0d\u63d0\u9192,\u4efb\u52a1\u4e0d\u4f1a\u56e0\u7b49\u5f85\u800c\u5931\u8d25\u3002 */
        const val TAKEOVER_WAIT_TIMEOUT_MS = 15 * 60_000L
    }
}
