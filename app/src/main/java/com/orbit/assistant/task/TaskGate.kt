package com.orbit.assistant.task

import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.core.agent.GateReason
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.safety.gate.TargetAppRestoreFailed
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update

/**
 * AgentLoop \u5728\u6bcf\u4e2a\u4f1a\u6539\u52a8\u5c4f\u5e55\u7684\u5de5\u5177\u4e4b\u524d\u8c03\u7528 [pass]\u3002\u6309\u5148\u540e\u68c0\u67e5:
 * 1. \u624b\u673a\u64cd\u4f5c\u52a9\u624b\u4e0d\u53ef\u7528 → \u6682\u505c,\u7b49\u5b83\u6062\u590d\u4e14\u7528\u6237\u70b9\u300c\u7ee7\u7eed\u300d;
 * 2. \u4efb\u52a1\u88ab\u632a\u5230\u4e3b\u5c4f(\u7528\u6237\u5728\u4e3b\u5c4f\u6253\u5f00\u4e86\u8fd9\u4e2a App)→ \u6682\u505c,\u7528\u6237\u70b9\u300c\u7ee7\u7eed\u300d\u540e\u624d\u628a\u5b83\u632a\u56de\u865a\u62df\u5c4f;
 *    Orbit \u4e0d\u81ea\u5df1\u5224\u65ad\u7528\u6237\u662f\u5426\u7528\u5b8c,\u907f\u514d\u5728\u7528\u6237\u773c\u524d\u628a App \u62bd\u8d70;
 * 3. \u5c4f\u5e55\u7184\u706d\u6216\u9501\u5c4f → \u5b9a\u65f6\u4efb\u52a1\u53ca\u53e6\u884c\u6388\u6743\u7684\u5fae\u4fe1\u4efb\u52a1\u5c1d\u8bd5\u5524\u9192/\u89e3\u9501\uff0c\u5176\u4ed6\u4efb\u52a1\u7b49\u5f85\u89e3\u9501\uff1b\u4eae\u5c4f\u5e76\u89e3\u9501\u540e\u81ea\u52a8\u7ee7\u7eed\u3002
 * \u8fd9\u4e09\u6761\u53ea\u5728\u8fd9\u4e00\u6b65\u7528\u7684\u662f\u624b\u673a(phone \u4e3a true)\u65f6\u624d\u67e5:\u7f51\u9875\u3001\u6c99\u7bb1\u4e0a\u7684\u6b65\u9aa4\u4e0d\u9700\u8981\u52a9\u624b,\u4e0d\u4f1a\u88ab\u632a\u5230\u4e3b\u5c4f,
 * \u4e5f\u4e0d\u78b0\u4e3b\u5c4f(\u7f51\u9875\u5728 App \u81ea\u5df1\u7684\u79c1\u6709\u865a\u62df\u5c4f\u4e0a),\u7184\u5c4f\u3001\u9501\u5c4f\u65f6\u7167\u5e38\u5f00\u59cb\u548c\u7ee7\u7eed\u3002
 * \u53e6\u5916,\u7528\u6237\u5728\u6d4f\u89c8\u5668\u9875\u4e0a\u4eb2\u624b\u6478\u4e86\u501f\u7ed9\u4efb\u52a1\u7684\u9875\u9762([onUserOnPage])→ \u4e0d\u8bba\u54ea\u79cd\u5c4f\u90fd\u5148\u505c\u4e0b,\u7528\u6237\u70b9\u300c\u7ee7\u7eed\u300d\u518d\u63a5\u7740\u505a\u3002
 * \u4e0d\u78b0\u754c\u9762\u7684\u6b65\u9aa4(\u6a21\u578b\u63a8\u7406\u3001\u8bfb\u5c4f)\u4e0d\u7ecf\u8fc7\u8fd9\u91cc,\u7167\u5e38\u8fdb\u884c\u3002
 */
class TaskGate(
    private val locked: StateFlow<Boolean>,
    private val shellAvailable: StateFlow<Boolean>,
    /** \u5199\u64cd\u4f5c\u524d\u540c\u6b65\u91cd\u8bfb\u7cfb\u7edf\u9501\u5c4f\u72b6\u6001\uff0c\u907f\u514d\u7184\u5c4f\u5e7f\u64ad\u5c1a\u672a\u5904\u7406\u65f6\u653e\u884c\u3002 */
    private val refreshLocked: (() -> Unit)? = null,
    /** \u65e0\u4eba\u503c\u5b88\u4efb\u52a1\u9047\u5230\u9501\u5c4f\u65f6\u8c03\u7528;\u8fd4\u56de\u89e3\u9501\u72b6\u6001,\u8fd4\u56de\u524d\u5fc5\u987b\u6309\u7cfb\u7edf\u72b6\u6001\u5237\u65b0 [locked]\u3002 */
    private val unattendedUnlock: (suspend () -> String)? = null,
    private val unlockFailureMessage: () -> String = { tr(R.string.trigger_unlock_failed) },
    /** \u672c\u5730\u6388\u6743(\u672c\u673a\u5b58\u7740\u7684\u89e3\u9501\u6388\u6743)\u7684\u4efb\u52a1:\u89e3\u9501\u5931\u8d25\u540e\u5141\u8bb8\u8f6c\u4e3a\u7b49\u7528\u6237\u624b\u52a8\u89e3\u9501,\u800c\u4e0d\u662f\u5931\u8d25\u6536\u5c3e\u3002 */
    private val recoverUnlockFailure: () -> Boolean = { false },
    /** \u8f6c\u4e3a\u7b49\u7528\u6237\u624b\u52a8\u89e3\u9501\u65f6\u544a\u77e5\u4e00\u53e5(\u5e26\u4e0d\u542b\u51ed\u636e\u7684\u72b6\u6001\u7801),\u597d\u53d1\u63d0\u9192\u3002 */
    private val onRecoveryFailure: (String) -> Unit = {},
    private val moveBack: suspend () -> Boolean,
) {
    private val movedAway = MutableStateFlow(false)
    private val userOnPage = MutableStateFlow(false)
    private val resumes = MutableStateFlow(0)
    /** \u4efb\u52a1\u662f\u5426\u5df2\u7ecf\u81f3\u5c11\u505a\u8fc7\u4e00\u6b65(\u5173\u5361\u653e\u901a\u8fc7\u4e00\u6b21):\u5f00\u5c40\u90a3\u6b21\u89e3\u9501\u4e0d\u7b97\u300c\u4e2d\u9014\u9501\u5c4f\u300d\u3002 */
    private var hasPassed = false
    /** \u53d1\u73b0\u88ab\u632a\u8d70\u90a3\u4e00\u523b\u7684\u70b9\u51fb\u8ba1\u6570:\u4e4b\u540e\u70b9\u7684\u300c\u7ee7\u7eed\u300d\u90fd\u7b97\u6570,\u54ea\u6015 Agent \u8fd8\u6ca1\u8d70\u5230 gate\u3002 */
    @Volatile private var resumesAtMove = 0

    fun onTaskMovedAway() {
        if (!movedAway.value) resumesAtMove = resumes.value
        movedAway.value = true
    }

    /** \u5df2\u53d1\u73b0\u88ab\u632a\u8d70\u3001\u8fd8\u6ca1\u632a\u56de:\u4efb\u52a1\u670d\u52a1\u636e\u6b64\u7acb\u5373\u663e\u793a\u6682\u505c,\u4e0d\u5fc5\u7b49\u5230\u4e0b\u4e00\u4e2a\u6539\u52a8\u5c4f\u5e55\u7684\u5de5\u5177\u3002 */
    val movedAwayPending: Boolean get() = movedAway.value

    /**
     * \u7528\u6237\u5728\u6d4f\u89c8\u5668\u9875\u4e0a\u4eb2\u624b\u6478\u4e86\u501f\u7ed9\u4efb\u52a1\u7684\u9875\u9762(\u4ed6\u5728\u64cd\u4f5c,Orbit \u4e0d\u80fd\u540c\u65f6\u52a8):\u4e0b\u4e00\u4e2a\u4f1a\u6539\u52a8\u5c4f\u5e55\u7684\u5de5\u5177\u4e4b\u524d\u505c\u4e0b,
     * \u7b49\u7528\u6237\u70b9\u300c\u7ee7\u7eed\u300d;\u4efb\u52a1\u670d\u52a1\u636e\u6b64\u7acb\u5373\u663e\u793a\u6682\u505c\u3002
     */
    fun onUserOnPage() { userOnPage.value = true }

    /** \u7528\u6237\u5728\u501f\u51fa\u7684\u9875\u9762\u4e0a\u64cd\u4f5c\u3001\u8fd8\u6ca1\u70b9\u300c\u7ee7\u7eed\u300d\u3002 */
    val userOnPagePending: Boolean get() = userOnPage.value

    /** \u7528\u6237\u70b9\u4e86\u300c\u7ee7\u7eed\u300d\u3002\u53ea\u5bf9\u70b9\u51fb\u4e4b\u540e\u624d\u5f00\u59cb\u7684\u3001\u6216\u6b63\u5728\u8fdb\u884c\u7684\u6682\u505c\u6709\u6548;\u7528\u6237\u5728\u9875\u9762\u4e0a\u64cd\u4f5c\u7684\u90a3\u79cd\u6682\u505c\u5f53\u573a\u89e3\u9664\u3002 */
    fun resume() {
        resumes.update { it + 1 }
        userOnPage.value = false
    }

    /**
     * \u8fd4\u56de true \u8868\u793a\u8fd9\u6b21\u7b49\u5f85\u671f\u95f4\u53d1\u751f\u8fc7\u9501\u5c4f\u5468\u671f(\u4efb\u52a1\u5df2\u5f00\u59cb\u4e4b\u540e):\u8c03\u7528\u65b9\u636e\u6b64\u4f5c\u5e9f\u6309\u65e7\u5c4f\u5e55\u51c6\u5907\u597d\u7684\u52a8\u4f5c,
     * \u5148\u91cd\u8bfb\u73b0\u5728\u7684\u5c4f\u5e55\u3002\u5f00\u5c40\u7684\u7b2c\u4e00\u6b21\u89e3\u9501\u4e0d\u7b97\u3002
     */
    suspend fun pass(phone: () -> Boolean = { true }, setWaiting: (TaskState?) -> Unit): Boolean {
        var recoveredMidRun = false
        while (true) {
            refreshLocked?.invoke()
            val onPhone = phone()
            when {
                userOnPage.value -> {
                    setWaiting(TaskState.Held(paused(USER_ON_PAGE)))
                    userOnPage.first { !it }
                }
                onPhone && !shellAvailable.value -> {
                    pauseUntilResume(SHELL_DOWN, setWaiting)
                }
                onPhone && movedAway.value -> {
                    pauseUntilResume(MOVED_AWAY, setWaiting, seen = resumesAtMove)
                    try {
                        while (shellAvailable.value && !moveBack()) pauseUntilResume(MOVE_BACK_FAILED, setWaiting)
                    } catch (e: TargetAppRestoreFailed) {
                        movedAway.value = false
                        setWaiting(null)
                        throw e
                    }
                    if (shellAvailable.value) movedAway.value = false
                }
                onPhone && locked.value -> {
                    recoveredMidRun = recoveredMidRun || hasPassed
                    setWaiting(TaskState.Held(LOCKED))
                    if (unattendedUnlock == null) {
                        locked.first { !it }
                    } else {
                        val status = try { unattendedUnlock.invoke() }
                        catch (e: CancellationException) { throw e }
                        catch (_: Exception) { refreshLocked?.invoke(); "internal_error" }
                        // \u65e0\u4eba\u503c\u5b88\u65f6\u4e0d\u80fd\u65e0\u9650\u7b49\u7528\u6237\u6765\u89e3\u9501\uff1b\u53ea\u8ba4\u5237\u65b0\u540e\u7684\u7cfb\u7edf\u72b6\u6001\uff0c\u4e0d\u8ba4\u6d41\u7a0b\u81ea\u79f0\u6210\u529f\u3002
                        if (locked.value) {
                            // \u5df2\u5f00\u59cb\u7684\u672c\u5730\u6388\u6743\u4efb\u52a1\u4e0d\u6740\u3001\u4e5f\u4e0d\u91cd\u590d\u6ce8\u5165\u51ed\u636e:\u8f6c\u4e3a\u7b49\u7528\u6237\u624b\u52a8\u89e3\u9501
                            if (!hasPassed || !recoverUnlockFailure()) throw UnattendedLockException(unlockFailureMessage(), status)
                            onRecoveryFailure(status)
                            locked.first { !it }
                        }
                    }
                }
                else -> {
                    hasPassed = true
                    setWaiting(null)
                    return recoveredMidRun
                }
            }
        }
    }

    /** \u8981\u7528\u6237\u5728\u624b\u673a\u4e0a\u4eb2\u624b\u5904\u7406\u4e00\u6b65,\u5904\u7406\u597d\u4e86\u70b9\u300c\u7ee7\u7eed\u300d(\u754c\u9762\u4e0a\u7b97\u300c\u8981\u4f60\u5904\u7406\u300d)\u3002 */
    suspend fun pauseForUser(why: String, setWaiting: (TaskState?) -> Unit) {
        val seen = resumes.value
        setWaiting(TaskState.Held(GateReason("paused", why, resumable = true, needsYou = true)))
        resumes.first { it != seen }
    }

    /** [seen]:\u4ece\u8fd9\u4e2a\u70b9\u51fb\u8ba1\u6570\u4e4b\u540e\u7684\u300c\u7ee7\u7eed\u300d\u624d\u7b97;\u9ed8\u8ba4\u53d6\u5f53\u524d\u503c(\u5148\u8bb0\u4e0b\u518d\u663e\u793a\u6682\u505c,\u663e\u793a\u540e\u7acb\u523b\u70b9\u7684\u4e5f\u7b97)\u3002 */
    private suspend fun pauseUntilResume(why: String, setWaiting: (TaskState?) -> Unit, seen: Int = resumes.value) {
        setWaiting(TaskState.Held(paused(why)))
        resumes.first { it != seen }
    }

    companion object {
        /** \u9501\u5c4f\u6216\u7184\u5c4f:\u89e3\u9501\u540e\u81ea\u52a8\u7ee7\u7eed(\u8fd0\u884c\u8bb0\u5f55\u91cc\u8bb0\u6210 waiting_unlock)\u3002 */
        val LOCKED = GateReason("waiting_unlock")

        /** \u6682\u505c,\u7528\u6237\u70b9\u300c\u7ee7\u7eed\u300d\u540e\u624d\u63a5\u7740\u505a(\u8fd0\u884c\u8bb0\u5f55\u91cc\u8bb0\u6210 paused,\u5e26\u4e0a\u539f\u56e0)\u3002 */
        fun paused(why: String) = GateReason("paused", why, resumable = true)

        /** \u7b49\u7528\u6237\u5728\u624b\u673a\u4e0a\u52a8\u4e00\u4e0b\u624b(\u6bd4\u5982\u5728\u7cfb\u7edf\u7684\u9009\u62e9\u6846\u91cc\u9009\u4e00\u4e2a),\u52a8\u5b8c\u81ea\u52a8\u7ee7\u7eed(\u8fd0\u884c\u8bb0\u5f55\u91cc\u8bb0\u6210 waiting_user)\u3002 */
        fun userStep(why: String) = GateReason("waiting_user", why, needsYou = true)

        /** \u7cfb\u7edf\u5728\u7528\u6237\u5c4f\u4e0a\u95ee\u6253\u5f00 [app] \u7684\u54ea\u4e00\u4e2a\u65f6\u8bf7\u7528\u6237\u9009\u7684\u90a3\u53e5;\u540d\u5b57\u8bfb\u4e0d\u5230\u65f6\u4e0d\u8bf4\u540d\u5b57\u3002 */
        fun pickCopy(app: String?) = app?.let { tr(R.string.gate_pick_app, it) } ?: tr(R.string.gate_pick_system)

        /** \u9009\u51fa\u6765\u7684 [app] \u8981\u7528\u6237\u4eb2\u624b\u5904\u7406\u65f6\u7684\u90a3\u53e5\u3002 */
        fun finishCopy(app: String?) = app?.let { tr(R.string.gate_finish_app, it) } ?: tr(R.string.gate_finish_unknown)

        val MOVED_AWAY: String get() = tr(R.string.gate_moved_away)
        val MOVE_BACK_FAILED: String get() = tr(R.string.gate_move_back_failed)
        val SHELL_DOWN: String get() = tr(R.string.gate_shell_down)
        /** \u7528\u6237\u5728\u6d4f\u89c8\u5668\u9875\u4e0a\u4eb2\u624b\u64cd\u4f5c\u501f\u7ed9\u4efb\u52a1\u7684\u9875\u9762\u65f6\u6682\u505c\u7684\u539f\u56e0(\u754c\u9762\u636e\u6b64\u8ba4\u51fa\u8fd9\u79cd\u6682\u505c)\u3002 */
        val USER_ON_PAGE: String get() = tr(R.string.gate_user_on_page)
    }
}

/** \u65e0\u4eba\u503c\u5b88\u4efb\u52a1\u65e0\u6cd5\u901a\u8fc7\u7cfb\u7edf\u9501\u5c4f\uff1b\u4fdd\u7559\u4e0d\u542b\u51ed\u636e\u7684\u72b6\u6001\u7801,\u7531\u4efb\u52a1\u670d\u52a1\u8f6c\u6210\u6709\u7ed3\u679c\u901a\u77e5\u7684\u5931\u8d25\u7ec8\u6001\u3002 */
internal class UnattendedLockException(message: String, val status: String) : Exception("$message [$status]")
