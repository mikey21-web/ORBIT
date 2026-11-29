package com.orbit.assistant.chat.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** \u4fa7\u680f\u957f\u6309\u83dc\u5355\u7684\u6446\u653e:\u4e0b\u9762\u653e\u5f97\u4e0b\u653e\u4e0b\u9762,\u653e\u4e0d\u4e0b\u653e\u4e0a\u9762,\u90fd\u653e\u4e0d\u4e0b\u628a\u90a3\u4e00\u884c\u5f80\u4e0a\u632a\u3002\u53ef\u7528\u8303\u56f4 100..1000,\u884c\u9ad8 50,\u83dc\u5355 150,\u95f4\u9694 8\u3002 */
class ConversationMenuPlacementTest {
    private fun place(rowTop: Float) = placeMenu(rowTop, rowHeight = 50f, menuHeight = 150f, gap = 8f, top = 100f, bottom = 1000f)

    @Test fun roomBelowPutsTheMenuBelow() {
        assertEquals(MenuPlacement(rowTop = 300f, menuTop = 358f, above = false), place(300f))
        // \u521a\u597d\u653e\u5f97\u4e0b:792 + 50 + 8 + 150 = 1000
        assertEquals(MenuPlacement(792f, 850f, above = false), place(792f))
    }

    @Test fun nearTheBottomPutsTheMenuAbove() {
        assertEquals(MenuPlacement(rowTop = 800f, menuTop = 642f, above = true), place(800f))
        assertEquals(MenuPlacement(940f, 782f, above = true), place(940f))
    }

    @Test fun aRowPartlyOffTheUsableAreaIsMovedIn() {
        // \u6eda\u5230\u72b6\u6001\u680f\u5e95\u4e0b\u7684\u4e00\u884c\u5148\u632a\u5230\u53ef\u7528\u8303\u56f4\u9876\u4e0a,\u83dc\u5355\u63a5\u5728\u4e0b\u9762
        assertEquals(MenuPlacement(100f, 158f, above = false), place(60f))
        // \u88ab\u952e\u76d8\u6321\u4f4f\u7684\u4e00\u884c\u632a\u5230\u53ef\u7528\u8303\u56f4\u5e95\u8fb9\u4ee5\u4e0a,\u83dc\u5355\u653e\u4e0a\u9762
        assertEquals(MenuPlacement(950f, 792f, above = true), place(990f))
    }

    @Test fun noRoomEitherSideMovesTheRowUp() {
        // \u53ef\u7528\u8303\u56f4\u53ea\u5269 100..400(\u952e\u76d8\u5360\u4e86\u5927\u534a\u5c4f):\u4e0a\u4e0b\u90fd\u653e\u4e0d\u4e0b,\u884c\u632a\u5230 400-150-8-50 = 192,\u83dc\u5355\u5728\u4e0b\u9762
        assertEquals(MenuPlacement(192f, 250f, above = false), placeMenu(200f, 50f, 150f, 8f, top = 100f, bottom = 400f))
        // \u518d\u5c0f\u4e5f\u4e0d\u8d8a\u8fc7\u9876\u8fb9
        assertEquals(MenuPlacement(100f, 158f, above = false), placeMenu(150f, 50f, 150f, 8f, top = 100f, bottom = 250f))
    }
}
