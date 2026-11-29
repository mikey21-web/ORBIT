package com.orbit.assistant.task

import android.content.Context
import android.os.PowerManager
import com.orbit.assistant.core.agent.TaskState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

interface WakeLockPort {
    fun acquire()
    fun release()
}

/**
 * \u4efb\u52a1\u5728\u8dd1\u65f6\u5c4f\u5e55\u4e0d\u7184\u706d:\u6301\u6709\u5c4f\u5e55 wake lock,\u4e0d\u6539\u4efb\u4f55\u7cfb\u7edf\u8bbe\u7f6e\u3001\u4e0d\u6539\u4eae\u5ea6\u3002
 * \u7184\u5c4f\u540e\u7cfb\u7edf\u4f1a\u4e22\u5f03\u6ce8\u5165\u7684\u89e6\u6478\u5e76\u968f\u540e\u4e0a\u9501,\u6240\u4ee5 Agent \u5e72\u6d3b\u671f\u95f4\u4e0d\u80fd\u8ba9\u5c4f\u5e55\u81ea\u52a8\u7184\u706d;
 * \u4f46\u7528\u6237\u6ca1\u5728\u64cd\u4f5c\u65f6\u5c4f\u5e55\u4e0d\u5fc5\u5168\u4eae,\u5230\u4e86\u7cfb\u7edf\u7684\u8d85\u65f6\u7167\u5e38\u53d8\u6697(\u89c1 [ScreenWakeLock])\u3002
 *
 * \u53ea\u5728 Running(\u542b\u7b49\u53e6\u4e00\u4e2a\u4efb\u52a1\u7528\u5b8c\u67d0\u4e2a App)\u548c\u6392\u5728\u522b\u7684\u4efb\u52a1\u540e\u9762\u7b49\u865a\u62df\u5c4f\u65f6\u6301\u6709\u3002\u7b49\u5f85\u63a5\u7ba1/\u56de\u7b54/\u7ee7\u7eed/\u89e3\u9501\u65f6\u5c4f\u5e55\u4e0d\u9700\u8981\u4e3a Agent \u4eae\u7740,
 * \u518d\u4fdd\u6301 [GRACE_MS](\u7528\u6237\u591a\u534a\u6b63\u8981\u5904\u7406,\u522b\u8ba9\u5c4f\u5e55\u5728\u4ed6\u773c\u524d\u7184\u6389)\u540e\u91ca\u653e,\u4efb\u52a1\u7ee7\u7eed\u8dd1\u65f6\u91cd\u65b0\u6301\u6709\u3002
 * \u7ed3\u675f\u3001\u5931\u8d25\u3001\u53d6\u6d88\u7acb\u5373\u91ca\u653e\u3002\u9501\u968f\u8fdb\u7a0b\u8d70:Orbit \u5f02\u5e38\u9000\u51fa\u65f6\u7cfb\u7edf\u81ea\u52a8\u6536\u56de,\u4e0d\u9700\u8981\u6301\u4e45\u5316\u6062\u590d\u3002
 * \u7528\u6237\u6309\u7535\u6e90\u952e\u7167\u6837\u80fd\u7184\u5c4f(\u6ca1\u5e26 ACQUIRE_CAUSES_WAKEUP),\u8fd9\u65f6 gate \u4f1a\u8ba9\u4efb\u52a1\u7b49\u5f85\u89e3\u9501\u3002
 *
 * \u4efb\u52a1\u7684 CPU \u9501([CpuWakeLock])\u7528\u540c\u4e00\u5957\u89c4\u5219,\u53ea\u662f keepThroughEnd:\u4ece\u5f00\u8dd1\u4e00\u76f4\u6491\u5230\u4efb\u52a1\u6536\u5c3e(\u7ed3\u679c\u9001\u8fbe\u3001\u8d26\u672c\u8bb0\u597d),
 * \u7b49\u4f60\u5904\u7406\u65f6\u540c\u6837\u8fc7\u4e86\u5bbd\u9650\u5c31\u653e\u5f00,\u4e0d\u8ba9\u4e00\u4e2a\u7b49\u56de\u7b54\u7684\u4efb\u52a1\u6574\u665a\u6491\u7740 CPU\u3002
 */
class KeepAwake(
    private val lock: WakeLockPort,
    private val scope: CoroutineScope,
    /** \u5230\u4e86\u7ec8\u6001(\u548c\u5f00\u8dd1\u524d\u7684 Idle)\u4e5f\u63a5\u7740\u6301\u6709\u3001\u76f4\u5230 [close]:CPU \u9501\u8981\u6491\u5230\u7ed3\u679c\u9001\u8fbe\u3001\u5b9a\u65f6\u8d26\u672c\u8bb0\u597d;\u5c4f\u5e55\u9501\u4e0d\u7528\u3002 */
    private val keepThroughEnd: Boolean = false,
) {
    private var held = false
    private var pendingRelease: Job? = null
    private var closed = false

    @Synchronized
    fun onState(state: TaskState) {
        if (closed) return
        when (state) {
            is TaskState.Running -> hold()
            // \u6392\u5728\u522b\u7684\u4efb\u52a1\u540e\u9762\u7b49\u865a\u62df\u5c4f:\u8fd8\u5728\u5e72\u6d3b\u3001\u4e0d\u7528\u4f60\u5904\u7406,\u7167\u6837\u6301\u6709;
            // \u5bbd\u9650\u540e\u653e\u5f00\u7684\u8bdd,\u90a3\u4e2a\u4efb\u52a1\u4e00\u7ed3\u675f\u3001\u653e\u5f00\u5b83\u90a3\u4efd,\u5c4f\u5e55\u5c31\u53ef\u80fd\u5f53\u573a\u7184\u6389,\u63a5\u7740\u5efa\u5c4f\u5f00\u5e72\u65f6\u53ea\u80fd\u7b49\u89e3\u9501
            is TaskState.Held -> if (state.reason.queued) hold() else releaseLater()
            TaskState.Idle, is TaskState.Succeeded, is TaskState.Failed, TaskState.Cancelled -> if (keepThroughEnd) hold() else release()
            else -> releaseLater()
        }
    }

    private fun hold() {
        pendingRelease?.cancel()
        pendingRelease = null
        if (!held) {
            lock.acquire()
            held = true
        }
    }

    private fun releaseLater() {
        if (held && pendingRelease == null) {
            pendingRelease = scope.launch {
                delay(GRACE_MS)
                synchronized(this@KeepAwake) {
                    pendingRelease = null
                    release()
                }
            }
        }
    }

    @Synchronized
    fun release() {
        pendingRelease?.cancel()
        pendingRelease = null
        if (held) {
            lock.release()
            held = false
        }
    }

    /** \u4efb\u52a1\u7ed3\u675f:\u91ca\u653e\u5e76\u5ffd\u7565\u4e4b\u540e\u5230\u8fbe\u7684\u4efb\u4f55\u72b6\u6001(\u65c1\u8def\u534f\u7a0b\u91cc\u8fdf\u5230\u7684\u53d1\u5e03\u4e0d\u80fd\u91cd\u65b0\u62ff\u9501)\u3002 */
    @Synchronized
    fun close() {
        closed = true
        release()
    }

    companion object {
        const val GRACE_MS = 30_000L
    }
}

/**
 * \u51e0\u4e2a\u4efb\u52a1\u5171\u7528\u4e00\u628a\u5c4f\u5e55\u9501:\u6bcf\u4e2a\u4efb\u52a1\u62ff\u4e00\u4efd [lease],\u7b2c\u4e00\u4efd\u6301\u6709\u65f6\u83b7\u53d6\u3001\u6700\u540e\u4e00\u4efd\u653e\u5f00\u65f6\u91ca\u653e\u3002
 * \u6bcf\u4efd\u81ea\u5df1\u8bb0\u7740\u62ff\u6ca1\u62ff,\u91cd\u590d\u83b7\u53d6\u6216\u91ca\u653e\u4e0d\u4f1a\u591a\u7b97\u3002
 */
class SharedWakeLock(private val lock: WakeLockPort) {
    private var count = 0

    fun lease(): WakeLockPort = object : WakeLockPort {
        private var held = false

        override fun acquire() {
            synchronized(this@SharedWakeLock) {
                if (held) return
                held = true
                if (count++ == 0) lock.acquire()
            }
        }

        override fun release() {
            synchronized(this@SharedWakeLock) {
                if (!held) return
                held = false
                if (--count == 0) lock.release()
            }
        }
    }
}

/**
 * \u5c4f\u5e55\u9501\u7528 SCREEN_DIM_WAKE_LOCK:\u5c4f\u5e55\u4fdd\u6301\u5f00\u7740,\u7528\u6237\u4e00\u6bb5\u65f6\u95f4\u6ca1\u78b0\u624b\u673a\u65f6\u7531\u7cfb\u7edf\u7167\u5e38\u8c03\u6697,
 * \u7528\u6237\u4e00\u78b0\u53c8\u56de\u5230\u539f\u6765\u7684\u4eae\u5ea6\u3002\u4e0d\u6539\u7cfb\u7edf\u4eae\u5ea6,\u4e5f\u4e0d\u8c03\u4eae\u3002\u8c03\u6697\u65f6\u5c4f\u5e55\u4ecd\u662f\u5f00\u7740\u3001\u53ef\u4ea4\u4e92\u7684\u72b6\u6001,
 * \u6ce8\u5165\u7684\u89e6\u6478\u7167\u6837\u9001\u8fbe;Agent \u64cd\u4f5c\u7684\u662f\u53e6\u4e00\u5757\u865a\u62df\u663e\u793a\u5c4f,\u90a3\u8fb9\u7684\u8f93\u5165\u4e5f\u4e0d\u53d7\u4e3b\u5c4f\u660e\u6697\u5f71\u54cd\u3002
 * \u8fd9\u7c7b\u9501\u5df2\u6807\u4e3a\u5f03\u7528(\u63a8\u8350\u7a97\u53e3\u7684 FLAG_KEEP_SCREEN_ON),\u4f46 Orbit \u5728\u540e\u53f0\u8dd1\u4efb\u52a1\u65f6\u6ca1\u6709\u81ea\u5df1\u7684\u7a97\u53e3,
 * \u800c\u524d\u53f0\u670d\u52a1\u6301\u6709\u7684\u8fd9\u7c7b\u9501\u4ecd\u7136\u6709\u6548\u3002
 */
class ScreenWakeLock(context: Context) : WakeLockPort {
    private val lock = context.getSystemService(PowerManager::class.java)
        .newWakeLock(LEVEL, "Orbit:task")
        .apply { setReferenceCounted(false) }

    override fun acquire() = lock.acquire(MAX_HOLD_MS)
    override fun release() { if (lock.isHeld) lock.release() }

    companion object {
        /** \u4fdd\u6301\u4eae\u5c4f\u4f46\u5141\u8bb8\u7cfb\u7edf\u6309\u8d85\u65f6\u8c03\u6697\u3002 */
        @Suppress("DEPRECATION")
        const val LEVEL = PowerManager.SCREEN_DIM_WAKE_LOCK

        /** \u515c\u5e95\u4e0a\u9650,\u9632\u6b62\u54ea\u6761\u8def\u5f84\u6f0f\u4e86\u91ca\u653e;\u6b63\u5e38\u7531\u4efb\u52a1\u72b6\u6001\u91ca\u653e\u3002 */
        private const val MAX_HOLD_MS = 6 * 60 * 60 * 1000L
    }
}

/**
 * CPU \u5524\u9192\u9501(PARTIAL_WAKE_LOCK):\u7184\u5c4f\u3001Doze \u91cc\u4e5f\u8ba9\u4efb\u52a1\u7684\u7f51\u7edc\u4e0e\u63a8\u7406\u63a5\u7740\u8d70,\u4e0d\u70b9\u4eae\u5c4f\u5e55\u3002
 * \u548c\u5c4f\u5e55\u9501\u4e00\u6837\u7531 [SharedWakeLock] \u5206\u6210\u6bcf\u4e2a\u4efb\u52a1\u5404\u6301\u4e00\u4efd\u3001\u6309\u4efb\u52a1\u72b6\u6001\u62ff\u653e(\u89c1 [KeepAwake] \u7684 keepThroughEnd);
 * [MAX_HOLD_MS] \u53ea\u662f\u6f0f\u4e86\u91ca\u653e\u65f6\u7684\u515c\u5e95\u3002
 */
class CpuWakeLock(context: Context, tag: String) : WakeLockPort {
    private val lock = context.getSystemService(PowerManager::class.java)
        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, tag)
        .apply { setReferenceCounted(false) }

    override fun acquire() = lock.acquire(MAX_HOLD_MS)
    override fun release() { if (lock.isHeld) lock.release() }

    companion object {
        private const val MAX_HOLD_MS = 6 * 60 * 60 * 1000L
    }
}

/**
 * \u5b9a\u65f6\u6d3e\u53d1\u5230\u4efb\u52a1\u670d\u52a1\u63a5\u624b\u4e4b\u95f4\u7684 CPU \u5524\u9192\u3002\u95f9\u949f\u5e7f\u64ad\u7ed3\u675f\u540e\u7cfb\u7edf\u5c31\u4e0d\u518d\u66ff App \u6491\u7740 CPU,
 * \u800c\u524d\u53f0\u670d\u52a1\u7684 onStartCommand\u3001\u4efb\u52a1\u62ff\u5230\u81ea\u5df1\u90a3\u4efd CPU \u9501\u90fd\u5728\u8fd9\u4e4b\u540e:\u6d3e\u53d1\u65b9([TaskService.startTrigger])\u5148\u62ff\u4e0a,
 * \u670d\u52a1\u5904\u7406\u5b8c\u8fd9\u6b21\u542f\u52a8(\u5f00\u8dd1\u3001\u6392\u961f\u6216\u56e0\u6682\u505c/\u9000\u51fa\u4e0d\u5f00)\u5c31\u653e\u5f00;\u670d\u52a1\u6ca1\u8d77\u6765\u65f6\u5230 [HANDOFF_MS] \u81ea\u52a8\u653e\u5f00\u3002
 * \u53ea\u6709\u8fd9\u4e00\u4e2a\u6d3e\u53d1\u7a97\u53e3\u8981\u6491,\u6240\u4ee5\u6574\u4e2a\u8fdb\u7a0b\u4e00\u628a\u3001\u4e0d\u8ba1\u6570:\u8fde\u7740\u6765\u4e24\u6b21\u5c31\u628a\u671f\u9650\u5f80\u540e\u63a8\u3002
 */
internal object TriggerHandoffWake {
    private var lock: PowerManager.WakeLock? = null

    @Synchronized fun hold(context: Context) {
        val l = lock ?: context.applicationContext.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Orbit:trigger-handoff")
            .apply { setReferenceCounted(false) }.also { lock = it }
        l.acquire(HANDOFF_MS)
    }

    @Synchronized fun release() { lock?.takeIf { it.isHeld }?.release() }

    const val HANDOFF_MS = 60_000L
}
