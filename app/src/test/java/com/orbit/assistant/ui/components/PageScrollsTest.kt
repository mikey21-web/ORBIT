package com.orbit.assistant.ui.components

import androidx.compose.runtime.saveable.SaverScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class PageScrollsTest {
    private enum class Page { Home, Advanced, Sandbox }

    // \u9996\u9875\u79bb\u5f00\u7ec4\u5408\u53bb\u4e86\u5b50\u9875(\u5176\u95f4\u53d6\u8fc7\u5b50\u9875\u7684\u72b6\u6001),\u56de\u6765\u62ff\u5230\u7684\u8fd8\u662f\u539f\u6765\u90a3\u4e00\u4efd,\u4f4d\u7f6e\u6ca1\u52a8
    @Test fun aPageKeepsItsScrollPositionWhileAnotherPageIsShown() {
        val scrolls = PageScrolls()
        val home = scrolls.of(Page.Home)
        home.dispatchRawDelta(600f)
        val sandbox = scrolls.of(Page.Sandbox)
        sandbox.dispatchRawDelta(150f)

        assertSame(home, scrolls.of(Page.Home))
        assertEquals(600, scrolls.of(Page.Home).value)
        assertEquals(150, sandbox.value)
    }

    // \u9875\u9762\u91cd\u5efa:\u5b58\u4e0b\u6765\u7684\u662f\u53d6\u8fc7\u7684\u5404\u9875\u7684\u4f4d\u7f6e,\u53d6\u56de\u6765\u63a5\u4e0a;\u6ca1\u5b58\u8fc7\u7684\u9875\u4ece 0 \u5f00\u59cb
    @Test fun savedPositionsComeBackAfterRecreation() {
        val scrolls = PageScrolls()
        scrolls.of(Page.Home).dispatchRawDelta(600f)
        scrolls.of(Page.Advanced).dispatchRawDelta(120f)

        val saved = with(PageScrolls.Saver) { with(AnyValue) { save(scrolls) } }
        val restored = PageScrolls.Saver.restore(saved!!)!!

        assertEquals(600, restored.of(Page.Home).value)
        assertEquals(120, restored.of(Page.Advanced).value)
        assertEquals(0, restored.of(Page.Sandbox).value)
    }

    private object AnyValue : SaverScope {
        override fun canBeSaved(value: Any) = true
    }
}
