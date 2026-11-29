package com.orbit.assistant.core.run

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

class ResourceScopeTest {
    private val released = CopyOnWriteArrayList<String>()

    private inner class Res(val name: String) {
        fun release() { released += name }
    }

    /** \u5efa\u597d\u4e4b\u540e\u3001\u4ea4\u56de\u8c03\u7528\u65b9\u4e4b\u524d\u4efb\u52a1\u88ab\u53d6\u6d88:\u6362\u7ebf\u7a0b\u7684 withContext \u4ea4\u56de\u65f6\u629b\u53d6\u6d88,\u8d44\u6e90\u4ecd\u5f52\u4f5c\u7528\u57df,\u6536\u5c3e\u65f6\u653e\u6389\u3002 */
    @Test
    fun cancelledRightAfterCreationStillReleased() = runBlocking {
        val scope = ResourceScope()
        val outer = launch(Dispatchers.Default) {
            val task = currentCoroutineContext().job
            scope.acquire(Dispatchers.IO, Res::release) { Res("display").also { task.cancel() } }
            fail("cancellation should surface after creation")
        }
        outer.join()
        assertTrue(outer.isCancelled)
        scope.close()
        assertEquals(listOf("display"), released)
    }

    @Test
    fun normalPathReleasesOnceInReverseOrder() = runBlocking {
        val scope = ResourceScope()
        val a = scope.acquire(Dispatchers.IO, Res::release) { Res("a") }
        scope.acquire(Dispatchers.Default, Res::release) { Res("b") }
        scope.acquire(Dispatchers.IO, Res::release) { Res("c") }
        assertEquals("a", a.name)
        assertEquals(emptyList<String>(), released)
        scope.close()
        scope.close()
        assertEquals(listOf("c", "b", "a"), released)
    }

    /** \u653e\u6389\u4e5f\u5728\u767b\u8bb0\u65f6\u7ed9\u7684\u4e0a\u4e0b\u6587\u91cc\u505a(\u5982\u53ea\u80fd\u5728\u4e3b\u7ebf\u7a0b\u5173\u7684\u4e1c\u897f)\u3002 */
    @Test
    fun releaseRunsInAcquireContext() = runBlocking {
        val pool = Executors.newSingleThreadExecutor { Thread(it, "owner-thread") }
        try {
            val scope = ResourceScope()
            var thread: String? = null
            scope.acquire(pool.asCoroutineDispatcher(), { _: Res -> thread = Thread.currentThread().name }) { Res("web") }
            scope.close()
            assertTrue(thread.toString(), thread!!.startsWith("owner-thread"))
        } finally {
            pool.shutdown()
        }
    }

    /** \u4e00\u4e2a\u653e\u4e0d\u6389,\u5176\u4f59\u7167\u653e;\u7b2c\u4e00\u4e2a\u9519\u8bef\u5728\u5168\u90e8\u653e\u5b8c\u540e\u629b\u51fa\u3002 */
    @Test
    fun failingReleaseDoesNotSkipOthers() = runBlocking {
        val scope = ResourceScope()
        scope.acquire(Dispatchers.IO, Res::release) { Res("a") }
        scope.acquire(Dispatchers.IO, { _: Res -> throw IllegalStateException("boom") }) { Res("b") }
        scope.acquire(Dispatchers.IO, Res::release) { Res("c") }
        try {
            scope.close()
            fail("release failure should surface")
        } catch (e: IllegalStateException) {
            assertEquals("boom", e.message)
        }
        assertEquals(listOf("c", "a"), released)
    }

    /** \u4f5c\u7528\u57df\u5df2\u5173:\u518d\u5efa\u51fa\u6765\u7684\u7acb\u5373\u653e\u6389,\u8c03\u7528\u65b9\u62ff\u5230\u9519\u8bef\u800c\u4e0d\u662f\u4e00\u4e2a\u6ca1\u4eba\u7ba1\u7684\u8d44\u6e90\u3002 */
    @Test
    fun acquireAfterCloseReleasesImmediately() = runBlocking {
        val scope = ResourceScope()
        scope.close()
        try {
            scope.acquire(Dispatchers.IO, Res::release) { Res("late") }
            fail("closed scope should refuse")
        } catch (e: IllegalStateException) {
            assertTrue(e !is CancellationException)
        }
        assertEquals(listOf("late"), released)
    }

    /** \u591a\u4e2a\u7ebf\u7a0b\u540c\u65f6\u767b\u8bb0\u3001\u540c\u65f6\u5173:\u6bcf\u4e2a\u6070\u597d\u653e\u4e00\u6b21\u3002 */
    @Test
    fun concurrentAcquireAndCloseReleaseEachOnce() = runBlocking {
        repeat(50) { round ->
            released.clear()
            val scope = ResourceScope()
            val made = CopyOnWriteArrayList<String>()
            val jobs = (0 until 8).map { i ->
                async(Dispatchers.Default, start = CoroutineStart.DEFAULT) {
                    runCatching { scope.acquire(Dispatchers.IO, Res::release) { Res("$round-$i").also { made += it.name } } }
                }
            }
            val closers = (0 until 3).map { async(Dispatchers.Default) { scope.close() } }
            jobs.awaitAll()
            closers.awaitAll()
            scope.close()
            assertEquals(made.sorted(), released.sorted())
        }
    }

    @Test
    fun acquireReturnsCreatedObject() = runBlocking {
        val scope = ResourceScope()
        val r = Res("x")
        assertSame(r, scope.acquire(Dispatchers.IO, Res::release) { r })
        scope.close()
    }
}
