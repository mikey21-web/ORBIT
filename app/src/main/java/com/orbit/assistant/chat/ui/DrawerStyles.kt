package com.orbit.assistant.chat.ui


import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.foundation.layout.size

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.orbit.assistant.ui.theme.OrbitType
import com.orbit.assistant.ui.theme.OrbitShapes

internal const val MENU_IN_MS = 200
internal const val MENU_OUT_MS = 140
internal val DrawerWidth = 360.dp

/** \u5361\u7247\u5148\u7eb5\u5411\u7f29\u77ed,\u8f6e\u5ed3\u5728\u5c4f\u5e55\u4e0a\u4ecd\u4fdd\u6301\u5706\u5f27,\u4e0d\u628a\u4e0a\u4e0b\u89d2\u538b\u6210\u692d\u5706\u3002 */
internal class DrawerCardShape(private val progress: Float) : Shape {
    override fun createOutline(size: androidx.compose.ui.geometry.Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val radius = with(density) { 32.dp.toPx() } * progress
        return Outline.Rounded(RoundRect(
            rect = Rect(Offset.Zero, size),
            cornerRadius = CornerRadius(radius, radius / (1f - 0.04f * progress)),
        ))
    }
}
internal val NavShape = OrbitShapes.Chip
internal val SectionText = OrbitType.Hint.copy(fontWeight = FontWeight.Medium)
// \u6807\u9898\u7528\u5e38\u89c4\u5b57\u91cd,\u4e00\u5217\u770b\u4e0b\u6765\u4e0d\u53d1\u9ed1;\u53ea\u6709\u5f53\u524d\u5bf9\u8bdd\u52a0\u7c97
internal val ConversationTitle = OrbitType.Body.copy(fontSize = 15.sp, letterSpacing = 0.1.sp)
internal val ConversationTitleCurrent = ConversationTitle.copy(fontWeight = FontWeight.Medium)
internal val ConversationTime = OrbitType.Hint.copy(fontSize = 11.5.sp)
internal val ConversationTag = OrbitType.Micro.copy(fontWeight = FontWeight.Medium)
