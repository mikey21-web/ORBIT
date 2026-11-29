package com.orbit.assistant.core.workspace

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/**
 * `files/sandbox/` \u8fd9\u68f5\u6811\u7684\u4e3b\u4eba:\u8c01\u8981\u5f80\u6811\u91cc\u5199,\u90fd\u5148\u5728\u8fd9\u91cc\u62ff\u5230\u8bb8\u53ef\u3002\u8fdb\u7a0b\u91cc\u4e00\u4efd,\u7531 App \u7ed9\u51fa,\u7ecf\u6784\u9020\u53c2\u6570\u4ea4\u7ed9\u8981\u5199\u7684\u5730\u65b9\u3002
 *
 * - [exclusive]:\u6539\u6811\u7684\u7ed3\u6784\u3001\u6216\u5220\u6574\u7247\u7684(\u5b89\u88c5/\u89e3\u5305/\u6362\u6839\u6587\u4ef6\u7cfb\u7edf\u3001\u91cd\u7f6e\u3001\u6e05\u7a7a\u6216\u5220\u6389\u5de5\u4f5c\u533a;App \u91cc\u7ecf `SandboxDirs.exclusiveWrite`)\u3002\u62ff\u5230\u65f6\u6ca1\u6709\u522b\u4eba\u5728\u5199\u3002
 * - [shared]:\u5f80\u5df2\u6709\u7684\u6811\u91cc\u6dfb\u4e1c\u897f\u7684(\u6280\u80fd\u540c\u6b65\u3001\u8dd1\u547d\u4ee4\u3001\u7f51\u9875\u4e0b\u8f7d\u3001\u9644\u4ef6\u5bfc\u5165)\u3002\u53ef\u4ee5\u540c\u65f6\u6709\u5f88\u591a\u4e2a,
 *   \u4f46\u548c [exclusive] \u4e92\u65a5:\u91cd\u7f6e\u5220\u5230\u4e00\u534a\u65f6,\u4e0d\u4f1a\u6709\u4eba\u53c8\u5728\u91cc\u9762\u5efa\u51fa\u76ee\u5f55(\u90a3\u6837\u6700\u540e\u7684 rmdir \u4f1a ENOTEMPTY)\u3002
 *
 * \u6709\u4eba\u5728\u7b49 [exclusive] \u65f6,\u65b0\u6765\u7684 [shared] \u4e5f\u6392\u5728\u5b83\u540e\u9762,\u91cd\u7f6e\u4e0d\u4f1a\u88ab\u6e90\u6e90\u4e0d\u65ad\u7684\u547d\u4ee4\u997f\u6b7b\u3002
 * \u540c\u4e00\u6761\u534f\u7a0b\u94fe\u91cc\u5df2\u7ecf\u62ff\u7740(\u4efb\u4e00\u79cd)\u65f6\u518d\u62ff\u76f4\u63a5\u653e\u884c,\u5d4c\u5957\u8c03\u7528\u4e0d\u4f1a\u81ea\u5df1\u9501\u6b7b\u81ea\u5df1\u3002
 *
 * - [lease]:\u957f\u9a7b\u8fdb\u7a0b(\u6c99\u7bb1\u91cc\u7684 stdio MCP server)\u7528\u7684 shared,\u6d3b\u591a\u4e45\u62ff\u591a\u4e45,\u4f46\u53ef\u4ee5\u88ab\u6536\u56de:
 *   [exclusive] \u4e00\u62ff\u5230\u5165\u53e3\u5c31\u6536\u56de\u6240\u6709\u79df\u7ea6(\u901a\u77e5\u6301\u6709\u8005\u505c\u6389\u8fdb\u7a0b,\u8bb8\u53ef\u5f53\u573a\u653e\u6389),\u4e0d\u4f1a\u88ab\u4e00\u4e2a\u957f\u9a7b\u8fdb\u7a0b\u6321\u4e0a\u51e0\u5341\u5206\u949f;
 *   \u6f0f\u5173\u7684\u79df\u7ea6\u4e5f\u6321\u4e0d\u4f4f\u91cd\u7f6e\u3002\u6362\u6839\u6587\u4ef6\u7cfb\u7edf\u3001\u6e05\u5de5\u4f5c\u533a\u4e4b\u540e\u8fdb\u7a0b\u672c\u6765\u4e5f\u8dd1\u4e0d\u4e0b\u53bb,\u505c\u6389\u6bd4\u8ba9\u5b83\u5728\u5220\u6389\u7684\u76ee\u5f55\u4e0a\u63a5\u7740\u8dd1\u5e72\u51c0\u3002
 */
class SandboxTree {
    /** \u62ff\u5230\u5b83\u624d\u80fd\u5f00\u59cb:[shared] \u53ea\u77ed\u6682\u6301\u6709,[exclusive] \u5168\u7a0b\u6301\u6709,\u6240\u4ee5\u5199\u8005\u6392\u961f\u65f6\u65b0\u8bfb\u8005\u4e5f\u7b49\u7740\u3002 */
    private val entry = Mutex()
    /** \u6709 [shared] \u5728\u7528\u65f6\u9501\u7740\u3002 */
    private val noShared = Mutex()
    private val count = Mutex()
    private var holders = 0

    /** \u8fd9\u6761\u534f\u7a0b\u94fe\u6b64\u523b\u62ff\u7740\u54ea\u51e0\u68f5\u6811\u7684\u8bb8\u53ef\u3002 */
    private class Held(val trees: Set<SandboxTree>) : AbstractCoroutineContextElement(Key) {
        companion object Key : CoroutineContext.Key<Held>
    }

    private suspend fun heldTrees() = currentCoroutineContext()[Held]?.trees.orEmpty()

    suspend fun <T> exclusive(block: suspend () -> T): T {
        val held = heldTrees()
        if (this in held) return block()
        return entry.withLock {
            revokeLeases()
            noShared.withLock { withContext(Held(held + this)) { block() } }
        }
    }

    /** \u767b\u8bb0\u7740\u7684\u79df\u7ea6(\u542b\u8fd8\u5728\u6392\u961f\u7684);[exclusive] \u62ff\u7740 [entry] \u65f6\u9010\u4e2a\u6536\u56de\u3002 */
    private val leases = LinkedHashSet<Lease>()

    /**
     * \u957f\u671f\u6301\u6709\u7684 shared \u8bb8\u53ef,[Lease.close] \u65f6\u653e\u6389\u3002[exclusive] \u8981\u7528\u65f6\u5148\u8c03 [onRevoke](\u5728 IO \u7ebf\u7a0b\u4e0a,\u53ef\u4ee5\u963b\u585e\u7740\u7b49\u8fdb\u7a0b\u9000\u51fa)
     * \u518d\u653e\u6389\u8bb8\u53ef;\u4e4b\u540e\u6301\u6709\u8005\u7167\u5e38 close \u4e0d\u51fa\u9519\u3002\u6392\u961f\u671f\u95f4\u88ab\u6536\u56de\u7684,\u6392\u5230\u90a3\u6b21 [exclusive] \u4e4b\u540e\u91cd\u65b0\u62ff,\u4ea4\u56de\u7684\u79df\u7ea6\u62ff\u5230\u65f6\u6ca1\u88ab\u6536\u56de\u8fc7\u3002
     * \u6301\u6709\u8005\u5728\u62ff\u5230\u79df\u7ea6\u4e4b\u540e\u542f\u52a8\u7684\u4e1c\u897f\u8981\u81ea\u5df1\u6838\u4e00\u6b21 [Lease.revoked]:\u6536\u56de\u53ef\u80fd\u6b63\u597d\u843d\u5728\u62ff\u5230\u548c\u542f\u52a8\u4e4b\u95f4\u3002
     */
    suspend fun lease(onRevoke: () -> Unit): Lease {
        check(this !in heldTrees()) { "lease() must not be called while holding the tree" }
        while (true) {
            val lease = Lease(onRevoke)
            // \u5148\u767b\u8bb0\u518d\u6392\u961f:\u6392\u5728\u5165\u53e3\u4e0a\u7684\u79df\u7ea6\u4e5f\u6536\u5f97\u5230,\u4e0d\u4f1a\u51fa\u73b0\u62ff\u5230\u4e86\u8bb8\u53ef\u5374\u6ca1\u767b\u8bb0\u3001\u6321\u4f4f\u91cd\u7f6e\u7684\u7a7a\u6863
            synchronized(leases) { leases += lease }
            val acquired = CompletableDeferred<Boolean>()
            val holder = CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
                try {
                    shared {
                        acquired.complete(lease.markHeld())
                        lease.released.await()
                    }
                } finally {
                    synchronized(leases) { leases -= lease }
                    acquired.complete(false)
                }
            }
            val ok = try {
                acquired.await()
            } catch (e: Throwable) {
                lease.close()
                holder.cancel()
                throw e
            }
            if (ok) return lease
        }
    }

    private suspend fun revokeLeases() {
        val all = synchronized(leases) { leases.toList() }
        if (all.isEmpty()) return
        withContext(Dispatchers.IO + NonCancellable) { for (l in all) l.revoke() }
    }

    /** \u89c1 [lease]\u3002 */
    class Lease internal constructor(private val onRevoke: () -> Unit) : java.io.Closeable {
        internal val released = CompletableDeferred<Unit>()
        private var held = false

        /** \u88ab [exclusive] \u6536\u56de\u8fc7;\u6536\u56de\u540e\u8bb8\u53ef\u5df2\u7ecf\u653e\u6389,\u6301\u6709\u8005\u4e0d\u8be5\u518d\u5f80\u6811\u91cc\u5199\u3002 */
        @Volatile var revoked = false
            private set

        /** \u62ff\u5230\u8bb8\u53ef\u65f6\u8c03:\u8fd9\u4e4b\u524d\u5df2\u88ab\u6536\u56de\u7684\u8fd4\u56de false\u3002 */
        internal fun markHeld(): Boolean = synchronized(this) { if (revoked) { released.complete(Unit); false } else { held = true; true } }

        internal fun revoke() {
            val wasHeld = synchronized(this) {
                if (revoked || released.isCompleted) return
                revoked = true
                held
            }
            // \u8fd8\u5728\u6392\u961f\u7684\u4e0d\u7528\u505c\u4ec0\u4e48:\u5b83\u4f1a\u6392\u5230\u8fd9\u6b21\u4e4b\u540e\u91cd\u65b0\u62ff
            if (wasHeld) runCatching { onRevoke() }
            released.complete(Unit)
        }

        override fun close() { released.complete(Unit) }
    }

    suspend fun <T> shared(block: suspend () -> T): T {
        val held = heldTrees()
        if (this in held) return block()
        entry.withLock { count.withLock { if (holders++ == 0) noShared.lock() } }
        try {
            return withContext(Held(held + this)) { block() }
        } finally {
            withContext(NonCancellable) { count.withLock { if (--holders == 0) noShared.unlock() } }
        }
    }
}
