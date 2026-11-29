package com.orbit.assistant.ui

import androidx.compose.runtime.saveable.SaverScope
import org.junit.Assert.assertEquals
import org.junit.Test

class PageStatesTest {
    private val none: (String) -> Boolean = { false }

    @Test fun deeperPagesAreDroppedWhenGoingBack() {
        // \u8bbe\u7f6e(2) → \u6a21\u578b(3):\u8fd4\u56de\u8bbe\u7f6e\u65f6\u6a21\u578b\u9875\u51fa\u6808,\u8bbe\u7f6e\u9875\u81ea\u5df1\u7559\u7740
        assertEquals(listOf("Models"), PageStates.stalePages(mapOf("Chat" to 1, "Settings" to 2, "Models" to 3), "Settings", 2, none))
    }

    @Test fun ancestorsSurviveGoingDeeper() {
        assertEquals(emptyList<String>(), PageStates.stalePages(mapOf("Chat" to 1, "Settings" to 2), "Models", 3, none))
    }

    @Test fun sameLevelReplacementDropsTheOldPage() {
        // \u5bf9\u8bdd\u9875\u4e0a\u76f4\u63a5\u6362\u5230\u53e6\u4e00\u9875(\u4fa7\u680f\u5207\u9875):\u539f\u6765\u90a3\u9875\u5df2\u4e0d\u5728\u6808\u91cc
        assertEquals(listOf("Settings"), PageStates.stalePages(mapOf("Chat" to 1, "Settings" to 2), "Memory", 2, none))
    }

    @Test fun keptPagesSurviveReset() {
        val gone = PageStates.stalePages(mapOf("Chat" to 1, "Personal" to 2, "Settings" to 3), "Chat", 1) { it == "Personal" }
        assertEquals(listOf("Settings"), gone)
    }

    @Test fun depthsSurviveSaveAndRestore() {
        val scope = object : SaverScope { override fun canBeSaved(value: Any) = true }
        val depths = hashMapOf("Chat" to 1, "Detail(id=a:b, fromProviders=true)" to 2)
        val saved = with(PageStates.DepthsSaver) { scope.save(depths) }!!
        assertEquals(depths, PageStates.DepthsSaver.restore(saved))
    }
}
