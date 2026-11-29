package com.orbit.assistant.cap.phone.shell

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class DisplayOrientationWatchDeviceTest {
    @Test fun unavailableTaskListenerFallsBackToPollingAndStopsOnClose() {
        val calls = AtomicInteger()
        val twice = CountDownLatch(2)
        // \u65e0\u6ce8\u518c\u63a5\u53e3\u7684\u5bf9\u8c61\u6a21\u62df\u7cfb\u7edf\u4e0d\u63d0\u4f9b\u4efb\u52a1\u76d1\u542c;\u4e0d\u5411\u771f\u5b9e\u4efb\u52a1\u7ba1\u7406\u5668\u767b\u8bb0\u3002
        val watch = DisplayOrientationWatch(Any(), active = { true }) { calls.incrementAndGet(); twice.countDown() }
        try {
            assertTrue("polling fallback did not run", twice.await(4, TimeUnit.SECONDS))
        } finally { watch.close() }
        val atClose = calls.get()
        Thread.sleep(650)
        assertEquals("closed watcher kept polling", atClose, calls.get())
    }

    @Test fun pollingStopsOnceNoDisplayIsLeft() {
        val calls = AtomicInteger()
        val displays = AtomicBoolean(true)
        val first = CountDownLatch(1)
        val watch = DisplayOrientationWatch(Any(), active = { displays.get() }) { calls.incrementAndGet(); first.countDown() }
        try {
            assertTrue("polling fallback did not run", first.await(4, TimeUnit.SECONDS))
            // \u5c4f\u90fd\u653e\u6389\u4e86\u4f46\u8fd8\u6ca1 close:\u8f6e\u8be2\u81ea\u5df1\u505c
            displays.set(false)
            Thread.sleep(650)
            val stopped = calls.get()
            Thread.sleep(1_100)
            assertEquals("polling kept running without a display", stopped, calls.get())
        } finally { watch.close() }
    }
}
