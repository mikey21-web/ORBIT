package com.orbit.assistant.chat.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.orbit.assistant.R
import com.orbit.assistant.ui.MarkdownText
import com.orbit.assistant.ui.theme.OrbitShapes
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType

/**
 * \u524d\u53f0\u7684\u4e00\u8f6e\u5728\u5bf9\u8bdd\u91cc\u7684\u51e0\u884c(\u6309\u539f\u578b):\u7528\u6237\u7684\u8bdd(\u6c47\u62a5\u90a3\u4e00\u8f6e\u6ca1\u6709)\u3001\u524d\u53f0\u56de\u7684\u8bdd(\u548c\u522b\u7684\u56de\u7b54\u4e00\u6837\u7684\u6d45\u7070\u5757,\u9876\u4e0a\u53ef\u5e26\u4e00\u4e2a\u5de5\u5177\u5c0f\u6807\u7b7e)\u3002
 * \u524d\u53f0\u6d3e\u51fa\u53bb\u7684\u4efb\u52a1\u4e0d\u5728\u5bf9\u8bdd\u91cc\u753b\u5361\u7247,\u770b\u8f93\u5165\u6846\u4e0a\u65b9\u7684\u8fdb\u5ea6\u6761;\u8981\u4f60\u5904\u7406\u65f6\u5bf9\u8bdd\u672b\u5c3e\u4e00\u5f20\u95ee\u9898\u5361\u3002\u884c key \u4e0e [chatItemKeys] \u4e00\u81f4\u3002
 */
internal fun LazyListScope.deskExchange(
    index: Int, ex: Exchange, conversationId: String?, reduceMotion: Boolean, highlightKey: String?,
    joinedAbove: Boolean = false, joinedBelow: Boolean = false,
) {
    if (ex.goal.isNotEmpty()) item("u$index") {
        JumpHighlight(highlightKey == "u$index", reduceMotion) { UserBubble(ex.goal, conversationId, key = "u$index") }
    }
    item("r$index") {
        JumpHighlight(highlightKey == "r$index", reduceMotion) { DeskReply(ex, "r$index", reduceMotion, joinedAbove, joinedBelow) }
    }
}

/**
 * \u524d\u53f0\u56de\u7684\u8bdd:\u6d45\u7070\u5757,\u77ed\u7684\u8d34\u5b57\u5bbd\u3001\u957f\u7684\u94fa\u6ee1;\u5728\u60f3\u65f6\u5757\u91cc\u4e09\u4e2a\u70b9\u52a0\u300c\u5728\u60f3\u300d,\u8fb9\u8bf4\u8fb9\u957f(\u672b\u5c3e\u5e26\u5149\u6807);
 * \u6ca1\u8bf4\u51fa\u8bdd\u5c31\u6536\u5c3e\u7684\u90a3\u4e00\u8f6e(\u53ea\u6d3e\u4e86\u5355)\u6574\u884c\u4e0d\u753b\u3002
 */
@Composable
private fun DeskReply(ex: Exchange, key: String, reduceMotion: Boolean, joinedAbove: Boolean, joinedBelow: Boolean) {
    if (!deskReplyShown(ex)) return
    val c = OrbitTheme.colors
    val text = ex.deskReply.orEmpty()
    val working = ex.status == ExchangeStatus.Working
    Column(Modifier.fillMaxWidth().padding(bottom = if (joinedBelow) JoinedReplyGap else ReplyGap).testTag("desk-reply")) {
        ex.deskTool?.let { tool ->
            Text(
                tool, Modifier.padding(bottom = 4.dp).background(c.fill, OrbitShapes.Chip).padding(horizontal = 8.dp, vertical = 1.dp),
                style = OrbitType.Micro, color = c.ink3, maxLines = 1,
            )
        }
        when {
            text.isNotBlank() && working -> MarkdownText(text, AnswerText.copy(color = c.ink), Modifier.answerSurface(joinedAbove), streaming = true)
            text.isNotBlank() -> AnswerArea(key, text, Modifier.answerSurface(joinedAbove)) { MarkdownText(text, AnswerText.copy(color = c.ink)) }
            working -> Thinking(reduceMotion)
        }
        if (ex.status is ExchangeStatus.Failed) {
            Text(stringResource(R.string.desk_reply_failed), Modifier.padding(top = 2.dp), style = OrbitType.Caption, color = c.ink3)
        }
    }
}

/** \u8fd8\u6ca1\u5f00\u53e3:\u7070\u5757\u91cc\u4e09\u4e2a\u8d77\u4f0f\u7684\u70b9\u52a0\u4e00\u53e5\u300c\u5728\u60f3\u300d\u3002 */
@Composable
private fun Thinking(reduceMotion: Boolean) {
    val c = OrbitTheme.colors
    Row(Modifier.answerSurface(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ThinkingDots(reduceMotion)
        Text(stringResource(R.string.desk_thinking), style = OrbitType.Caption, color = c.ink3, maxLines = 1)
    }
}

/** \u524d\u53f0\u5728\u60f3:\u4e09\u4e2a\u4f9d\u6b21\u8d77\u4f0f\u7684\u5c0f\u70b9;\u5173\u4e86\u52a8\u753b\u65f6\u9759\u6b62\u3002 */
@Composable
private fun ThinkingDots(reduceMotion: Boolean) {
    val c = OrbitTheme.colors
    Row(
        Modifier.padding(vertical = 6.dp, horizontal = 2.dp).clearAndSetSemantics {},
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        repeat(3) { i ->
            val phase = if (reduceMotion) 1f else rememberInfiniteTransition(label = "desk-think").animateFloat(
                0f, 1f,
                infiniteRepeatable(tween(600, easing = FastOutSlowInEasing), RepeatMode.Reverse, StartOffset(i * 150)),
                label = "desk-think-$i",
            ).value
            Box(
                Modifier.size(6.dp).graphicsLayer {
                    alpha = 0.25f + 0.75f * phase
                    translationY = -3.dp.toPx() * phase
                }.background(c.ink3, CircleShape),
            )
        }
    }
}
