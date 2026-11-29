package com.orbit.assistant.core.workspace

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

/** \u957f\u9a7b\u8fdb\u7a0b\u7684\u79df\u7ea6:\u5e73\u65f6\u548c shared \u4e00\u6837\u6321\u4f4f\u72ec\u5360\u7684,\u72ec\u5360\u7684\u4e00\u6765\u5c31\u6536\u56de,\u4e0d\u4f1a\u88ab\u6321\u4f4f\u3002 */
class SandboxTreeLeaseTest {
    @Test fun exclusiveRevokesLeaseInsteadOfWaiting() = runBlocking {
        val tree = SandboxTree()
        val stopped = AtomicInteger()
        val lease = tree.lease { stopped.incrementAndGet() }
        val r = withTimeout(5_000) { tree.exclusive { 42 } }
        assertEquals(42, r)
        assertEquals(1, stopped.get())
        assertTrue(lease.revoked)
        lease.close() // \u6536\u56de\u540e\u6301\u6709\u8005\u7167\u5e38\u5173,\u4e0d\u51fa\u9519
        assertEquals(1, stopped.get())
    }

    @Test fun closedLeaseFreesThePermitWithoutRevoking() = runBlocking {
        val tree = SandboxTree()
        val stopped = AtomicInteger()
        val lease = tree.lease { stopped.incrementAndGet() }
        lease.close()
        withTimeout(5_000) { tree.exclusive { } }
        assertEquals(0, stopped.get())
        assertFalse(lease.revoked)
    }

    /** \u72ec\u5360\u671f\u95f4\u8981\u7684\u79df\u7ea6\u6392\u5728\u5b83\u540e\u9762,\u62ff\u5230\u65f6\u6ca1\u88ab\u6536\u56de\u8fc7\u3002 */
    @Test fun leaseRequestedDuringExclusiveWaitsAndIsFresh() = runBlocking {
        val tree = SandboxTree()
        val stopped = AtomicInteger()
        val inside = kotlinx.coroutines.CompletableDeferred<Unit>()
        val release = kotlinx.coroutines.CompletableDeferred<Unit>()
        val ex = async(Dispatchers.Default) { tree.exclusive { inside.complete(Unit); release.await() } }
        inside.await()
        val pending = async(Dispatchers.Default) { tree.lease { stopped.incrementAndGet() } }
        delay(100)
        assertFalse(pending.isCompleted)
        release.complete(Unit)
        ex.await()
        val lease = withTimeout(5_000) { pending.await() }
        assertFalse(lease.revoked)
        assertEquals(0, stopped.get())
        lease.close()
    }

    /** \u666e\u901a\u7684 shared \u4ecd\u7136\u6321\u4f4f\u72ec\u5360\u7684;\u79df\u7ea6\u4e0d\u6539\u5b83\u3002 */
    @Test fun plainSharedStillBlocksExclusive() = runBlocking {
        val tree = SandboxTree()
        val inside = kotlinx.coroutines.CompletableDeferred<Unit>()
        val release = kotlinx.coroutines.CompletableDeferred<Unit>()
        val sh = async(Dispatchers.Default) { tree.shared { inside.complete(Unit); release.await() } }
        inside.await()
        val ex = async(Dispatchers.Default) { tree.exclusive { 1 } }
        delay(100)
        assertFalse(ex.isCompleted)
        release.complete(Unit)
        sh.await()
        assertEquals(1, withTimeout(5_000) { ex.await() })
    }
}
