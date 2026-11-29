package com.orbit.assistant.core.device.shell

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HelperLinkTest {
    private val source = MutableStateFlow<String?>(null)
    private val log = mutableListOf<String>()

    private fun TestScope.link() = HelperLink(
        source, backgroundScope,
        release = { log += "release $it" },
        need = { log += "need" },
    )

    @Test
    fun publishesOnlyWhileBound() = runTest {
        val l = link()
        source.value = "A"
        runCurrent()
        assertNull(l.shell.value)
        l.bind()
        runCurrent()
        assertEquals("A", l.shell.value)
        l.unbind()
        assertNull(l.shell.value)
        runCurrent()
        // \u89e3\u7ed1\u8ba9\u52a9\u624b\u64a4\u6389\u6539\u52a8,\u4f46\u52a9\u624b(\u548c\u5b83\u7684 Binder)\u8fd8\u5728
        assertEquals(listOf("release A"), log)
        assertEquals("A", source.value)
    }

    @Test
    fun asksForHelperWhenBoundWithoutOne() = runTest {
        val l = link()
        l.bind()
        runCurrent()
        assertEquals(listOf("need"), log)
        assertFalse(l.dropped.value)
        source.value = "A"
        runCurrent()
        assertEquals("A", l.shell.value)
    }

    @Test
    fun droppedAfterLossThenClearedOnReturn() = runTest {
        val l = link()
        source.value = "A"
        l.bind()
        runCurrent()
        source.value = null
        runCurrent()
        assertNull(l.shell.value)
        assertTrue(l.dropped.value)
        assertEquals(listOf("need"), log)
        source.value = "B"
        runCurrent()
        assertEquals("B", l.shell.value)
        assertFalse(l.dropped.value)
        source.value = null
        runCurrent()
        l.unbind()
        assertFalse(l.dropped.value)
        runCurrent()
        // \u65ad\u7740\u7684\u65f6\u5019\u89e3\u7ed1:\u6ca1\u6709\u80fd\u64a4\u9500\u7684\u5bf9\u8c61
        assertEquals(listOf("need", "need"), log)
    }

    @Test
    fun releaseOfPreviousBindingRunsBeforeTheNextPublish() = runTest {
        val l = link()
        source.value = "A"
        l.bind()
        runCurrent()
        l.unbind()
        l.bind()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            l.shell.collect { if (it != null) log += "publish $it" }
        }
        runCurrent()
        assertEquals(listOf("release A", "publish A"), log)
    }

    @Test
    fun reconnectOnlyWhenBoundAndMissing() = runTest {
        val l = link()
        l.reconnect()
        assertTrue(log.isEmpty())
        source.value = "A"
        l.bind()
        runCurrent()
        l.reconnect()
        assertTrue(log.isEmpty())
        source.value = null
        runCurrent()
        log.clear()
        l.reconnect()
        assertEquals(listOf("need"), log)
    }
}
