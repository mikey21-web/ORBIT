package com.orbit.assistant.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.orbit.assistant.ui.theme.OrbitColors
import com.orbit.assistant.ui.theme.OrbitTheme

/** \u7ad6\u7ebf\u6b65\u9aa4\u4e0a\u4e00\u4e2a\u70b9\u7684\u72b6\u6001:\u5b8c\u6210\u662f\u7070\u70b9,\u5f53\u524d\u662f\u5e26\u5149\u5708\u7684\u84dd\u70b9,\u6682\u505c\u662f\u6a59\u70b9,\u51fa\u9519\u662f\u7ea2\u70b9\u3002 */
enum class StepState { Done, Current, Paused, Failed }

private fun StepState.color(c: OrbitColors) = when (this) {
    StepState.Done -> c.ink3
    StepState.Current -> c.accent
    StepState.Paused -> c.warnSolid
    StepState.Failed -> c.bad
}

private fun StepState.halo(c: OrbitColors) = when (this) {
    StepState.Done -> null
    StepState.Current -> c.accentSoft
    StepState.Paused -> c.warnSoft
    StepState.Failed -> c.badSoft
}

/**
 * \u7ad6\u7ebf\u6b65\u9aa4\u91cc\u7684\u4e00\u6b65:\u5de6\u8fb9\u4e00\u6761 1.5dp \u7684\u7ec6\u7ebf\u7a7f\u8fc7\u5404\u6b65,\u70b9\u753b\u5728 [dotY] \u9ad8\u5ea6(\u5bf9\u9f50\u7b2c\u4e00\u884c\u6587\u5b57\u7684\u4e2d\u7ebf);
 * \u7b2c\u4e00\u6b65\u7684\u7ebf\u4ece\u70b9\u5f00\u59cb\u3001\u6700\u540e\u4e00\u6b65\u7684\u7ebf\u5230\u70b9\u4e3a\u6b62,\u6b65\u9aa4\u4e4b\u95f4\u7ebf\u662f\u8fde\u7eed\u7684\u3002\u5185\u5bb9\u653e\u5728\u53f3\u8fb9,\u53ef\u4ee5\u6709\u591a\u884c\u3002
 */
@Composable
fun StepItem(
    state: StepState,
    first: Boolean,
    last: Boolean,
    modifier: Modifier = Modifier,
    dotY: Dp = 14.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = OrbitTheme.colors
    Row(modifier.height(IntrinsicSize.Min)) {
        Box(
            Modifier.width(GutterWidth).fillMaxHeight().drawBehind {
                val x = size.width / 2
                val y = dotY.toPx()
                val top = if (first) y else 0f
                val bottom = if (last) y else size.height
                drawLine(c.hair, Offset(x, top), Offset(x, bottom), strokeWidth = 1.5.dp.toPx())
                state.halo(c)?.let { drawCircle(it, 7.dp.toPx(), Offset(x, y)) }
                drawCircle(state.color(c), 4.dp.toPx(), Offset(x, y))
            },
        )
        Column(Modifier.weight(1f), content = content)
    }
}

private val GutterWidth = 20.dp
