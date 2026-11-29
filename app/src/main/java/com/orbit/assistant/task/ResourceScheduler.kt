package com.orbit.assistant.task

import com.orbit.assistant.cap.web.TabBudget
import com.orbit.assistant.core.screen.uistate.AppWait
import com.orbit.assistant.takeover.TakeoverQueue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.locks.ReentrantLock

/** \u8fdb\u7a0b\u5185\u7684\u5171\u4eab\u8d44\u6e90\u5165\u53e3\u3002TaskCenter \u7ba1\u8fd0\u884c\u961f\u5217\uff0c\u8fd9\u91cc\u7ba1\u8fd0\u884c\u4e4b\u95f4\u4f1a\u4e92\u76f8\u4e89\u7528\u7684\u8d44\u6e90\u3002 */
class ResourceScheduler(
    val tabBudget: TabBudget = TabBudget(),
    val takeoverQueue: TakeoverQueue = TakeoverQueue(),
    val clipboard: ReentrantLock = ReentrantLock(true),
) {
    /** App(\u5305\u540d,\u53e6\u4e00\u4efd\u7528\u6237\u7684\u5199\u6210\u300c\u5305\u540d@\u7528\u6237\u300d)→ \u5360\u7740\u5b83\u7684\u4efb\u52a1\u3002 */
    private val apps = HashMap<String, String>()
    /** \u6b63\u5728\u7b49\u522b\u7684\u4efb\u52a1\u653e\u5f00 App \u7684\u4efb\u52a1 → \u5b83\u7b49\u7684\u90a3\u4e2a App\u3002 */
    private val waiting = HashMap<String, String>()
    /** \u6709\u4efb\u52a1\u653e\u5f00\u4e86\u5b83\u5360\u7740\u7684 App \u5c31\u52a0\u4e00:\u7b49\u7740\u7684\u4efb\u52a1\u636e\u6b64\u9a6c\u4e0a\u518d\u770b\u4e00\u773c,\u4e0d\u7528\u7b49\u5230\u4e0b\u4e00\u6b21\u8f6e\u8be2\u3002 */
    private val released = MutableStateFlow(0L)

    /** \u5360\u7528\u4e0e\u68c0\u67e5\u5728\u540c\u4e00\u628a\u9501\u91cc\uff1bApp \u5df2\u88ab\u53e6\u4e00\u4efb\u52a1\u91ca\u653e\u6216\u5173\u95ed\u65f6\u5141\u8bb8\u63a5\u7ba1\u3002 */
    @Synchronized
    fun reserveApp(packageName: String, owner: String, holderActive: (String) -> Boolean, stillUsed: () -> Boolean): Boolean {
        if (!appFree(packageName, owner, holderActive, stillUsed)) return false
        apps[packageName] = owner
        return true
    }

    /** [owner] \u6b64\u523b\u80fd\u4e0d\u80fd\u5360 [packageName]:\u6ca1\u4eba\u5360\u3001\u81ea\u5df1\u5360\u7740\u3001\u5360\u7740\u7684\u4efb\u52a1\u5df2\u7ecf\u4e0d\u5728\u6216\u4e0d\u518d\u7528\u5b83([stillUsed] \u4e3a\u5047)\u3002\u53ea\u67e5\u4e0d\u5360\u3002 */
    @Synchronized
    fun appFree(packageName: String, owner: String, holderActive: (String) -> Boolean, stillUsed: () -> Boolean): Boolean {
        val holder = apps[packageName]
        return holder == null || holder == owner || !holderActive(holder) || !stillUsed()
    }

    @Synchronized fun releaseOwner(owner: String) {
        waiting.remove(owner)
        if (apps.values.removeAll { it == owner }) released.value++
    }

    @Synchronized fun appHolder(packageName: String): String? = apps[packageName]

    /**
     * [owner] \u7b49 [packageName] \u88ab\u653e\u5f00,\u6700\u591a [timeoutMs]\u3002[free] \u662f\u8c03\u7528\u65b9\u7684\u5b8c\u6574\u5224\u65ad(\u767b\u8bb0\u4e4b\u5916\u8fd8\u770b\u522b\u7684\u5c4f\u4e0a\u6709\u6ca1\u6709\u5b83),
     * \u6bcf [pollMs] \u770b\u4e00\u6b21,\u6709\u4efb\u52a1\u653e\u5f00 App \u65f6\u9a6c\u4e0a\u518d\u770b\u3002\u53ea\u7b49\u4e0d\u5360:\u7b49\u5230\u4e86\u8c03\u7528\u65b9\u81ea\u5df1\u518d\u53bb\u5360\u3001\u53bb\u5f00\u3002
     *
     * \u4e92\u76f8\u7b49\u7684\u4e0d\u7b49:\u5360\u7740\u5b83\u7684\u4efb\u52a1(\u987a\u7740\u300c\u8c01\u5728\u7b49\u8c01\u624b\u91cc\u7684 App\u300d\u4e00\u8def\u627e\u4e0b\u53bb)\u6700\u540e\u5728\u7b49 [owner] \u624b\u91cc\u7684 App \u65f6,
     * \u8fd4\u56de [AppWait.WouldDeadlock];\u67e5\u4e0e\u767b\u8bb0\u5728\u540c\u4e00\u628a\u9501\u91cc,\u4e24\u4e2a\u4efb\u52a1\u540c\u65f6\u5f00\u59cb\u7b49\u65f6\u540e\u6765\u7684\u90a3\u4e2a\u770b\u5f97\u89c1\u5148\u6765\u7684\u3002
     * [holderActive] \u8ba4\u5360\u7740\u7684\u4efb\u52a1\u8fd8\u5728\u4e0d\u5728(\u4e0d\u5728\u7684\u4e0d\u7b97\u5360\u7740)\u3002
     */
    suspend fun awaitApp(
        packageName: String, owner: String, timeoutMs: Long,
        holderActive: (String) -> Boolean, free: suspend () -> Boolean, pollMs: Long = POLL_MS,
    ): AppWait {
        if (!startWaiting(owner, packageName, holderActive)) return AppWait.WouldDeadlock
        try {
            return withTimeoutOrNull(timeoutMs) {
                while (!free()) {
                    val seen = released.value
                    withTimeoutOrNull(pollMs) { released.first { it != seen } }
                }
                AppWait.Free
            } ?: AppWait.TimedOut
        } finally {
            stopWaiting(owner)
        }
    }

    @Synchronized private fun startWaiting(owner: String, packageName: String, holderActive: (String) -> Boolean): Boolean {
        if (wouldDeadlock(owner, packageName, holderActive)) return false
        waiting[owner] = packageName
        return true
    }

    @Synchronized private fun stopWaiting(owner: String) {
        waiting.remove(owner)
    }

    /** \u4ece [packageName] \u7684\u5360\u7528\u8005\u8d77,\u987a\u7740\u300c\u5b83\u5728\u7b49\u8c01\u624b\u91cc\u7684 App\u300d\u5f80\u4e0b\u627e,\u7ed5\u56de [owner] \u5c31\u662f\u4e92\u76f8\u7b49\u3002 */
    private fun wouldDeadlock(owner: String, packageName: String, holderActive: (String) -> Boolean): Boolean {
        fun holderOf(pkg: String) = apps[pkg]?.takeIf(holderActive)
        var holder = holderOf(packageName)?.takeIf { it != owner } ?: return false
        val seen = HashSet<String>()
        while (seen.add(holder)) {
            val next = holderOf(waiting[holder] ?: return false) ?: return false
            if (next == owner) return true
            holder = next
        }
        return false
    }

    private companion object {
        /** \u522b\u7684\u5c4f\u4e0a\u7684 App \u81ea\u5df1\u5173\u6389\u4e0d\u4f1a\u901a\u77e5\u8fd9\u91cc:\u9694\u8fd9\u4e48\u4e45\u518d\u770b\u4e00\u773c\u3002 */
        const val POLL_MS = 1_000L
    }
}
