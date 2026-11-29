package com.orbit.assistant.capsule

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CapsulePreviewTest {
    private class Frame(val pixels: String)

    @Test fun atMostOneFramePerIntervalKeepingTheLatest() = runTest {
        val source = MutableSharedFlow<Frame>(extraBufferCapacity = 16)
        val got = mutableListOf<String>()
        val job = launch { source.previewFrames(200).collect { got += it.pixels } }
        runCurrent()
        source.emit(Frame("1"))
        runCurrent()
        // 200 \u6beb\u79d2\u5185\u6765\u7684\u4e09\u5f20\u53ea\u7559\u6700\u540e\u4e00\u5f20
        source.emit(Frame("2"))
        source.emit(Frame("3"))
        source.emit(Frame("4"))
        advanceTimeBy(100)
        runCurrent()
        assertEquals(listOf("1"), got)
        advanceTimeBy(150)
        runCurrent()
        assertEquals(listOf("1", "4"), got)
        job.cancel()
    }

    @Test fun unchangedFramesAreNotPushed() = runTest {
        val source = MutableSharedFlow<Frame>(extraBufferCapacity = 16)
        val got = mutableListOf<String>()
        val job = launch { source.previewFrames(200) { a, b -> a.pixels == b.pixels }.collect { got += it.pixels } }
        runCurrent()
        val first = Frame("a")
        source.emit(first)
        advanceTimeBy(300)
        runCurrent()
        // \u540c\u4e00\u5f20\u3001\u5185\u5bb9\u4e00\u6837\u7684\u65b0\u62f7\u8d1d:\u90fd\u4e0d\u63a8
        source.emit(first)
        advanceTimeBy(300)
        runCurrent()
        source.emit(Frame("a"))
        advanceTimeBy(300)
        runCurrent()
        source.emit(Frame("b"))
        advanceTimeBy(300)
        runCurrent()
        assertEquals(listOf("a", "b"), got)
        job.cancel()
    }
}
