package com.orbit.assistant.task

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.orbit.assistant.core.screen.uistate.AppWait
import kotlinx.coroutines.async
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

class ResourceSchedulerTest {
    @Test fun simultaneousAppClaimsHaveExactlyOneOwnerAndReleaseFreesIt() {
        val resources = ResourceScheduler()
        val start = CountDownLatch(1)
        val done = CountDownLatch(2)
        val wins = AtomicInteger()
        for (owner in listOf("a", "b")) Thread {
            start.await()
            if (resources.reserveApp("com.example", owner, { true }, { true })) wins.incrementAndGet()
            done.countDown()
        }.start()
        start.countDown()
        assertTrue(done.await(5, TimeUnit.SECONDS))
        assertEquals(1, wins.get())
        val first = resources.appHolder("com.example")!!
        resources.releaseOwner(first)
        assertTrue(resources.reserveApp("com.example", if (first == "a") "b" else "a", { true }, { true }))
    }

    @Test fun clipboardLeaseSerializesTwoTasks() {
        val resources = ResourceScheduler()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val secondFinished = CountDownLatch(1)
        val secondEntered = AtomicBoolean(false)
        val first = Thread {
            resources.clipboard.lock()
            try { entered.countDown(); release.await() } finally { resources.clipboard.unlock() }
        }
        val second = Thread {
            resources.clipboard.lock()
            try { secondEntered.set(true) } finally { resources.clipboard.unlock(); secondFinished.countDown() }
        }
        first.start()
        assertTrue(entered.await(5, TimeUnit.SECONDS))
        second.start()
        assertFalse(secondFinished.await(100, TimeUnit.MILLISECONDS))
        assertFalse(secondEntered.get())
        release.countDown()
        assertTrue(secondFinished.await(5, TimeUnit.SECONDS))
        first.join(5_000)
    }

    // ---------- \u7b49\u522b\u7684\u4efb\u52a1\u653e\u5f00 App ----------

    private val active: (String) -> Boolean = { true }

    /** \u300c\u767b\u8bb0\u91cc\u6ca1\u4eba\u5360\u300d\u5c31\u7b97\u653e\u5f00(\u6d4b\u8bd5\u91cc\u4e0d\u770b\u522b\u7684\u5c4f)\u3002 */
    private fun ResourceScheduler.freeFor(pkg: String, owner: String): suspend () -> Boolean = { appFree(pkg, owner, active, { true }) }

    /** \u5360\u7740\u7684\u4efb\u52a1\u4e00\u653e\u5f00,\u7b49\u7740\u7684\u9a6c\u4e0a\u9192\u6765(\u4e0d\u7528\u7b49\u5230\u4e0b\u4e00\u6b21\u8f6e\u8be2)\u3002 */
    @Test fun releaseWakesTheWaiter() = runTest {
        val r = ResourceScheduler()
        assertTrue(r.reserveApp("com.chat", "a", active, { true }))
        val waiter = async { r.awaitApp("com.chat", "b", 60_000, active, r.freeFor("com.chat", "b"), pollMs = 30_000) }
        advanceTimeBy(5_000)
        assertFalse(waiter.isCompleted)
        r.releaseOwner("a")
        runCurrent()
        assertEquals(AppWait.Free, waiter.await())
        assertTrue("\u9192\u6765\u8fdc\u65e9\u4e8e\u4e0b\u4e00\u6b21\u8f6e\u8be2", currentTime < 30_000)
        assertTrue(r.reserveApp("com.chat", "b", active, { true }))
    }

    /** \u5230\u65f6\u9650\u4ecd\u88ab\u5360\u7740:\u5982\u5b9e\u8bf4\u7b49\u4e0d\u5230,\u4e5f\u4e0d\u518d\u7b97\u5728\u7b49\u3002 */
    @Test fun waitingTimesOut() = runTest {
        val r = ResourceScheduler()
        assertTrue(r.reserveApp("com.chat", "a", active, { true }))
        assertEquals(AppWait.TimedOut, r.awaitApp("com.chat", "b", 3_000, active, r.freeFor("com.chat", "b")))
        assertEquals(3_000L, currentTime)
        // b \u4e0d\u518d\u767b\u8bb0\u4e3a\u5728\u7b49:a \u73b0\u5728\u53bb\u7b49 b \u624b\u91cc\u7684 App \u4e0d\u4f1a\u88ab\u5f53\u6210\u4e92\u76f8\u7b49
        assertTrue(r.reserveApp("com.mail", "b", active, { true }))
        assertEquals(AppWait.TimedOut, r.awaitApp("com.mail", "a", 1_000, active, r.freeFor("com.mail", "a")))
    }

    /** a \u5360\u7740\u804a\u5929\u3001\u5728\u7b49 b \u624b\u91cc\u7684\u90ae\u4ef6;b \u518d\u53bb\u7b49\u804a\u5929\u5c31\u662f\u4e92\u76f8\u7b49:b \u5f53\u573a\u4e0d\u7b49,a \u7167\u6837\u7b49\u7740\u3002 */
    @Test fun mutualWaitIsRefusedAtOnce() = runTest {
        val r = ResourceScheduler()
        assertTrue(r.reserveApp("com.chat", "a", active, { true }))
        assertTrue(r.reserveApp("com.mail", "b", active, { true }))
        val a = async { r.awaitApp("com.mail", "a", 60_000, active, r.freeFor("com.mail", "a")) }
        runCurrent()
        assertEquals(AppWait.WouldDeadlock, r.awaitApp("com.chat", "b", 60_000, active, r.freeFor("com.chat", "b")))
        assertEquals("\u6ca1\u7b49:\u65f6\u95f4\u6ca1\u8d70", 0L, currentTime)
        // b \u4e0d\u7b49\u3001\u505a\u5b8c\u6536\u5c3e\u653e\u6389\u90ae\u4ef6,a \u5c31\u7b49\u5230\u4e86
        r.releaseOwner("b")
        runCurrent()
        assertEquals(AppWait.Free, a.await())
    }

    /** \u4e09\u4e2a\u4efb\u52a1\u7ed5\u6210\u4e00\u5708(a \u7b49 b\u3001b \u7b49 c\u3001c \u518d\u7b49 a)\u540c\u6837\u8ba4\u5f97\u51fa;\u4e0d\u6210\u5708\u7684\u7167\u5e38\u7b49\u3002 */
    @Test fun longerCyclesAreFoundAndChainsWithoutCycleWait() = runTest {
        val r = ResourceScheduler()
        for ((pkg, owner) in listOf("p.a" to "a", "p.b" to "b", "p.c" to "c")) assertTrue(r.reserveApp(pkg, owner, active, { true }))
        val a = async { r.awaitApp("p.b", "a", 60_000, active, r.freeFor("p.b", "a")) }
        val b = async { r.awaitApp("p.c", "b", 60_000, active, r.freeFor("p.c", "b")) }
        runCurrent()
        assertEquals(AppWait.WouldDeadlock, r.awaitApp("p.a", "c", 60_000, active, r.freeFor("p.a", "c")))
        // d \u4e0d\u5360\u4e1c\u897f,\u7b49 a \u624b\u91cc\u7684\u4e0d\u6210\u5708
        val d = async { r.awaitApp("p.a", "d", 2_000, active, r.freeFor("p.a", "d")) }
        advanceTimeBy(2_001)
        assertEquals(AppWait.TimedOut, d.await())
        a.cancel(); b.cancel()
    }

    /** \u5360\u7740\u7684\u4efb\u52a1\u5df2\u7ecf\u4e0d\u5728\u4e86(\u6ca1\u6765\u5f97\u53ca\u653e\u5f00):\u4e0d\u7b97\u5360\u7740,\u4e5f\u4e0d\u7b97\u4e92\u76f8\u7b49\u3002 */
    @Test fun goneHolderDoesNotBlockOrDeadlock() = runTest {
        val r = ResourceScheduler()
        assertTrue(r.reserveApp("com.chat", "gone", active, { true }))
        val alive: (String) -> Boolean = { it != "gone" }
        assertEquals(AppWait.Free, r.awaitApp("com.chat", "b", 1_000, alive, { r.appFree("com.chat", "b", alive, { true }) }))
    }
}

