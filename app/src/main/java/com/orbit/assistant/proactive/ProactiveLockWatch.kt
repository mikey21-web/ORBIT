package com.orbit.assistant.proactive

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * \u4e3b\u52a8\u80fd\u529b\u81ea\u5df1\u7684\u9501\u5c4f\u72b6\u6001:\u7184\u5c4f\u65f6\u4e0d\u8ba9\u624b\u673a\u4e3a\u8fd9\u4e2a\u529f\u80fd\u9192\u4e00\u6b21\u3002
 *
 * \u72b6\u6001\u6bcf\u6b21\u90fd\u4ece\u7cfb\u7edf\u8bfb([read]:\u5c4f\u5e55\u4eae\u4e0d\u4eae\u3001\u9501\u5c4f\u754c\u9762\u5728\u4e0d\u5728),SCREEN_OFF / SCREEN_ON / USER_PRESENT \u5e7f\u64ad\u53ea\u5f53
 * \u300c\u8be5\u91cd\u65b0\u770b\u4e00\u773c\u300d,\u7531 [ProactiveRuntime] \u8f6c\u6765\u8c03 [refresh]\u3002\u7184\u5c4f\u65f6\u53ea\u7b49\u5e7f\u64ad,\u4ec0\u4e48\u90fd\u4e0d\u5b9a\u65f6\u505a\u3002
 * \u552f\u4e00\u8981\u8f6e\u8be2\u7684\u662f\u300c\u4eae\u7740\u4f46\u9501\u5c4f\u754c\u9762\u8fd8\u5728\u300d:\u6709\u7684\u89e3\u9501\u8def\u5b50\u5148\u53d1 USER_PRESENT\u3001\u9501\u5c4f\u754c\u9762\u8fc7\u4e00\u4f1a\u624d\u9000\u4e0b,\u4e4b\u540e\u4e0d\u518d\u6709\u5e7f\u64ad
 * (\u89c1 [com.orbit.assistant.task.LockState] \u4e0a\u9762\u7684\u8bf4\u660e)\u3002\u53ea\u5728\u8bfb\u5230\u8fd9\u79cd\u72b6\u6001\u3001\u4e14\u5728\u770b\u5b88([start] \u4e4b\u540e)\u65f6
 * \u6bcf [POLL_MS] \u518d\u8bfb\u4e00\u6b21;\u8bfb\u5230\u522b\u7684(\u7184\u5c4f\u6216\u5df2\u89e3\u9501)\u5c31\u505c\u6389\u8f6e\u8be2\u3002\u8981\u4e0d\u8981\u8f6e\u8be2\u7531\u7eaf\u51fd\u6570 [shouldPoll] \u51b3\u5b9a\u3002
 *
 * \u6240\u6709\u65b9\u6cd5\u90fd\u8981\u5728 [scope] \u90a3\u6761\u4e32\u884c\u7684\u534f\u7a0b\u4e0a\u8c03(\u5e7f\u64ad\u4e5f\u5148\u4e22\u5230\u90a3\u91cc),\u6240\u4ee5\u4e0d\u53e6\u52a0\u9501\u3002
 */
internal class ProactiveLockWatch(private val read: () -> Reading, private val scope: CoroutineScope) {
    data class Reading(val interactive: Boolean, val keyguardLocked: Boolean) {
        val locked get() = !interactive || keyguardLocked
    }

    private var active = false
    private val _locked = MutableStateFlow(true)
    /** \u7184\u5c4f\u6216\u9501\u5c4f;[start] \u4e4b\u524d\u6ca1\u8bfb\u8fc7,\u5f53\u9501\u7740(\u5b81\u53ef\u5c11\u8bfb)\u3002 */
    val locked: StateFlow<Boolean> = _locked.asStateFlow()

    /** \u6b63\u5728\u8dd1\u7684\u8f6e\u8be2;\u53ea\u6709\u300c\u5728\u770b\u5b88\u3001\u4eae\u7740\u3001\u9501\u5c4f\u754c\u9762\u8fd8\u5728\u300d\u65f6\u624d\u6709\u3002\u6d4b\u8bd5\u770b\u5b83\u3002 */
    internal var pollJob: Job? = null
        private set

    /** \u5f00\u59cb\u770b\u5b88:\u8bfb\u4e00\u6b21\u3002 */
    fun start() {
        active = true
        refresh()
    }

    /** \u505c\u6b62\u770b\u5b88:\u505c\u6389\u8f6e\u8be2;\u4e4b\u540e [refresh] \u7167\u6837\u8bfb,\u4f46\u4e0d\u518d\u5f00\u8f6e\u8be2\u3002 */
    fun stop() {
        active = false
        cancelPoll()
    }

    /** \u4ece\u7cfb\u7edf\u8bfb\u4e00\u6b21,\u5e76\u6309\u8bfb\u5230\u7684\u51b3\u5b9a\u5f00\u4e0d\u5f00\u3001\u505c\u4e0d\u505c\u8f6e\u8be2\u3002 */
    fun refresh() {
        val r = read()
        _locked.value = r.locked
        if (!shouldPoll(active, r)) cancelPoll()
        else if (pollJob?.isActive != true) pollJob = scope.launch { poll() }
    }

    /** \u8f6e\u8be2\u81ea\u5df1\u8bfb\u5230\u4e0d\u8be5\u518d\u8f6e\u8be2\u65f6\u76f4\u63a5\u9000\u51fa,\u4e0d\u7ecf [refresh] \u53d6\u6d88\u81ea\u5df1\u3002 */
    private suspend fun poll() {
        while (true) {
            delay(POLL_MS)
            val r = read()
            _locked.value = r.locked
            if (!shouldPoll(active, r)) {
                pollJob = null
                return
            }
        }
    }

    private fun cancelPoll() {
        pollJob?.cancel()
        pollJob = null
    }

    companion object {
        const val POLL_MS = 500L

        /** \u53ea\u6709\u5728\u770b\u5b88\u3001\u5c4f\u5e55\u4eae\u7740\u3001\u9501\u5c4f\u754c\u9762\u8fd8\u5728\u65f6\u624d\u8f6e\u8be2;\u7184\u5c4f\u4e00\u5f8b\u4e0d\u8f6e\u8be2(\u7b49 SCREEN_ON)\u3002 */
        fun shouldPoll(active: Boolean, r: Reading): Boolean = active && r.interactive && r.keyguardLocked
    }
}
