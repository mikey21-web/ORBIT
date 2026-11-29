package com.orbit.assistant.chat.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.orbit.assistant.ui.theme.OrbitShapes
import com.orbit.assistant.ui.theme.OrbitType

/** \u8df3\u8f6c\u76ee\u6807\u884c\u9ad8\u4eae\u505c\u7559\u591a\u4e45(\u6beb\u79d2)\u3002 */
internal const val JUMP_HIGHLIGHT_MS = 1_800L

/** \u7ad6\u7ebf\u7684\u4f4d\u7f6e(\u4ece\u5de6\u8fb9\u7b97\u8d77);\u6b65\u9aa4\u70b9\u3001\u8f6c\u5708\u7684\u4e2d\u5fc3\u90fd\u5728\u8fd9\u6761\u7ebf\u4e0a\u3002 */
internal val StepRail = 8.dp

/** \u8f93\u5165\u680f\u5916\u58f3\u7684\u5de6\u53f3\u7559\u767d;\u7a7a\u6001\u7684\u63a8\u8350\u5361\u7247\u4e5f\u6309\u5b83\u548c\u8f93\u5165\u6846\u5de6\u53f3\u5bf9\u9f50\u3002 */
internal val ComposerInset = 12.dp

internal val FileTileShape = OrbitShapes.Tile
internal val EmptyLead = OrbitType.Value
/** \u7a7a\u5bf9\u8bdd\u7684\u95ee\u5019:\u6bd4\u5927\u6807\u9898\u8f7b\u4e00\u6863(\u4e2d\u7c97),\u5b57\u8ddd\u7565\u6536\u3002 */
internal val EmptyGreeting = OrbitType.LargeTitle.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, letterSpacing = (-0.3).sp)
internal val BubbleText = OrbitType.Body.copy(fontSize = 15.sp)
/** \u56de\u7b54:\u6b63\u6587\u5b57\u53f7,\u4e24\u7aef\u5bf9\u9f50(\u4e2d\u6587\u6574\u6bb5\u884c\u5c3e\u6574\u9f50,\u6700\u540e\u4e00\u884c\u9664\u5916)\u3002 */
/** Orbit \u56de\u7b54\u7684\u6b63\u6587:\u5de6\u5bf9\u9f50(\u4e24\u7aef\u5bf9\u9f50\u4f1a\u628a\u5b57\u6491\u5f00)\u3001\u884c\u9ad8\u7ea6 1.55 \u500d(\u6bb5\u5185\u7d27\u51d1,\u6bb5\u4e0e\u6bb5\u9760\u6bb5\u8ddd\u62c9\u5f00)\u3001\u5b57\u8ddd\u7565\u677e\u3002 */
internal val AnswerText = OrbitType.Body.copy(fontSize = 15.sp, lineHeight = 23.5.sp, letterSpacing = 0.2.sp, textAlign = TextAlign.Start)
internal val NowText = OrbitType.Value
internal val ClockText = OrbitType.Hint.copy(fontFeatureSettings = "tnum")
internal val StepText = OrbitType.Caption
internal val StepCurrentText = OrbitType.Caption.copy(fontWeight = FontWeight.Medium)
/** \u63d2\u8bdd\u6536\u6210\u7684\u5c0f\u5b57:14sp,\u6bd4\u6b63\u6587\u6de1\u4e00\u70b9\u70b9\u3002 */
internal val SupplementText = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal)
/** \u5e72\u6d3b\u4e2d\u63d2\u8bdd\u7684\u53f3\u4fa7\u80f6\u56ca:\u6bd4\u7528\u6237\u6c14\u6ce1\u5c0f\u4e00\u5708,\u53f3\u4e0b\u5c3e\u89d2\u3002 */
internal val SteerPillShape = RoundedCornerShape(14.dp, 14.dp, 5.dp, 14.dp)
internal val NoteText = OrbitType.Hint
internal val DoneText = OrbitType.Caption
internal val NeedTitle = OrbitType.Value.copy(fontWeight = FontWeight.SemiBold)
internal val CardBody = OrbitType.Body
private val PillText = OrbitType.Caption
private val ChipText = OrbitType.Hint.copy(fontWeight = FontWeight.Medium)
internal val FileName = OrbitType.Body.copy(fontWeight = FontWeight.Medium)
internal val FileMeta = OrbitType.Hint

/**
 * \u804a\u5929\u56de\u7b54\u7684 Markdown \u6392\u7248:\u6b63\u6587\u6df1\u7070\u3001\u52a0\u7c97\u7eaf\u9ed1,\u6bb5\u8ddd 14(\u6bd4\u884c\u8ddd\u591a\u51fa\u7ea6\u534a\u884c),\u6807\u9898\u4e0d\u653e\u5927,\u5217\u8868\u70b9\u6de1,
 * \u5f15\u7528\u548c\u884c\u5185\u4ee3\u7801\u662f\u6bd4\u56de\u7b54\u6c14\u6ce1\u6df1\u4e00\u7ea7\u7684\u6d45\u8272\u5e95\u3002
 */
internal fun chatMarkdownLook(c: com.orbit.assistant.ui.theme.OrbitColors): com.orbit.assistant.ui.MarkdownLook {
    val deeper = if (c.isDark) androidx.compose.ui.graphics.Color(0x14FFFFFF) else androidx.compose.ui.graphics.Color(0xFFE9EBEF)
    return com.orbit.assistant.ui.MarkdownLook(
        gap = 14,
        flatHeadings = true,
        bodyInk = if (c.isDark) androidx.compose.ui.graphics.Color(0xFFE2E2E6) else androidx.compose.ui.graphics.Color(0xFF2B2E34),
        strongInk = c.ink,
        markerInk = c.ink3,
        quoteFill = deeper,
        codeFill = deeper,
    )
}
