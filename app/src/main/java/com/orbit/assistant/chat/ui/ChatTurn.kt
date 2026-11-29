package com.orbit.assistant.chat.ui

import com.orbit.assistant.core.agent.GoalChecklist
import com.orbit.assistant.core.agent.QuoteMessage
import com.orbit.assistant.core.agent.AttachedPage
import com.orbit.assistant.ui.components.DirectionalIcon
import android.widget.Toast
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.orbit.assistant.R
import com.orbit.assistant.cap.web.KeptPage
import com.orbit.assistant.takeover.Takeover
import com.orbit.assistant.task.SteerNote
import com.orbit.assistant.task.SteerState
import com.orbit.assistant.task.unconsumed
import com.orbit.assistant.ui.components.floatShadow
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitShapes
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.orbit.assistant.browser.ui.SentPage
import com.orbit.assistant.settings.ui.StatusCopy
import com.orbit.assistant.ui.MarkdownModel
import com.orbit.assistant.ui.MarkdownText

/** \u8df3\u8f6c\u76ee\u6807\u884c\u7684\u77ed\u6682\u9ad8\u4eae:\u4e00\u6761\u5168\u5bbd\u6de1\u8272\u5e95,\u7ea6 1.8 \u79d2\u540e\u6e10\u9690\u3002 */
@Composable
internal fun JumpHighlight(active: Boolean, reduceMotion: Boolean, content: @Composable () -> Unit) {
    val c = OrbitTheme.colors
    val alpha by animateFloatAsState(if (active) 1f else 0f, if (reduceMotion) snap() else tween(260), label = "jump-highlight")
    Box(
        Modifier.fillMaxWidth()
            .background(c.accent.copy(alpha = 0.12f * alpha), OrbitShapes.Card),
    ) { content() }
}

internal fun LazyListScope.exchange(
    index: Int, ex: Exchange, conversationId: String?, stage: Takeover.Stage, vm: ChatViewModel, reduceMotion: Boolean, backgroundNote: Boolean,
    openRun: (String) -> Unit,
    kept: KeptPage? = null,
    /** \u4ece\u641c\u7d22\u6216\u6587\u4ef6\u5e93\u8df3\u8fc7\u6765\u65f6\u8981\u9ad8\u4eae\u7684\u884c key\u3002 */
    highlightKey: String? = null,
    /** \u7ec8\u6001\u540e\u7684\u4e24\u4e2a\u65b0\u8fd0\u884c\u5165\u53e3:true \u4ece\u6458\u8981\u65ad\u70b9\u7ee7\u7eed,false \u6309\u539f\u76ee\u6807\u91cd\u65b0\u5f00\u59cb\u3002 */
    recover: (Boolean) -> Unit = {},
    /** \u524d\u53f0\u56de\u7684\u8bdd\u7d27\u63a5\u5728\u4e0a\u4e00\u6761\u524d\u53f0\u56de\u8bdd\u4e0b\u9762(Orbit \u8fde\u53d1):\u5de6\u4e0a\u89d2\u6536\u5c0f\u3001\u548c\u4e0a\u4e00\u6761\u9760\u8fd1\u3002 */
    joinedAbove: Boolean = false,
    /** \u4e0b\u4e00\u6761\u524d\u53f0\u56de\u8bdd\u7d27\u63a5\u5728\u8fd9\u6761\u4e0b\u9762\u3002 */
    joinedBelow: Boolean = false,
) {
    // \u524d\u53f0\u7684\u4e00\u8f6e:\u7528\u6237\u7684\u8bdd\u3001\u524d\u53f0\u56de\u7684\u8bdd;\u4e0d\u8d70\u4efb\u52a1\u90a3\u5957\u6b65\u9aa4\u548c\u72b6\u6001\u5361
    if (ex.deskReply != null) {
        deskExchange(index, ex, conversationId, reduceMotion, highlightKey, joinedAbove, joinedBelow)
        return
    }
    if (ex.goal.isNotEmpty()) item("u$index") {
        JumpHighlight(highlightKey == "u$index", reduceMotion) { UserBubble(ex.goal, conversationId, key = "u$index") }
    }
    val paused = ex.status is ExchangeStatus.Paused || ex.status is ExchangeStatus.WaitingUnlock ||
        ex.status is ExchangeStatus.NeedsTakeover || ex.status is ExchangeStatus.NeedsConfirmation ||
        ex.status is ExchangeStatus.NeedsInput || ex.status is ExchangeStatus.Queued
    val active = ex.status.isActive()
    val answering = ex.status == ExchangeStatus.Working && !ex.draft.isNullOrBlank()
    // \u63d2\u8bdd:\u5e72\u6d3b\u4e2d\u4f5c\u4e3a\u53f3\u4fa7\u4e00\u6b65\u63d2\u8fdb\u6b65\u9aa4\u91cc(\u89c1 [StepLine]);\u6ca1\u5728\u8dd1\u6b65\u9aa4(\u7ed3\u675f\u4e86\u3001\u6216\u5728\u5199\u603b\u7ed3)\u65f6\u6536\u6210\u7d27\u8ddf
    // \u7528\u6237\u6d88\u606f\u4e0b\u9762\u7684\u4e00\u6761\u5f31\u5316\u5c0f\u5b57,\u548c\u524d\u9762\u7684\u4e3b\u5bf9\u8bdd\u533a\u5206\u4e3b\u4ece\u3002\u64a4\u56de\u7684\u63d2\u8bdd\u4e0d\u663e\u793a\u3002
    val steers = ex.steers.filterNot { it.state == SteerState.Withdrawn }
    if (active && !answering) {
        item("s$index") { WorkBlock(ex, steers.map { it.text }, reduceMotion, backgroundNote, openRun) }
    } else {
        steers.forEach { n ->
            item("m$index-${n.id}") {
                JumpHighlight(highlightKey == "m$index-${n.id}", reduceMotion) { SteerSupplement(n.text) }
            }
        }
    }
    ex.draft?.takeIf(String::isNotBlank)?.let { draft -> item("d$index") { DraftText(draft, ex.waitingForModel) } }
    item("r$index") {
        JumpHighlight(highlightKey == "r$index", reduceMotion) {
            StatusCard(ex.status, stage, vm, ex.recordedRun, "r$index", conversationId = conversationId, recover = recover)
        }
    }
    // \u8fd9\u4e00\u8f6e\u7ed3\u675f\u540e\u7559\u5728\u540e\u53f0\u8fd0\u884c\u7684\u90a3\u4e00\u9875:\u8fd8\u5f00\u7740\u662f\u7eff\u8272\u4e00\u884c(\u80fd\u5173),\u5173\u4e86\u662f\u4e00\u53e5\u539f\u56e0
    keptPageRow(index, ex, kept, vm::closeKeptPage)
    if (ex.audios.isNotEmpty()) item("au$index") { GeneratedAudioCards(ex.audios, vm) }
    if (ex.photos.isNotEmpty()) item("p$index") {
        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) { GeneratedPhotos(ex.photos, conversationId, 292.dp) }
    }
    if (ex.videos.isNotEmpty()) item("vi$index") { GeneratedVideoCards(ex.videos, vm) }
    if (ex.files.isNotEmpty()) item("f$index") {
        JumpHighlight(highlightKey == "f$index", reduceMotion) { FileCards(ex.files) }
    }
    learningNotes(index, ex, vm)
}

/**
 * \u63d2\u8bdd\u5206\u6210\u4e24\u6bb5:\u7b2c\u4e00\u53e5\u8fd8\u6ca1\u4ea4\u7ed9\u6a21\u578b\u7684([SteerState.unconsumed])\u4e4b\u524d\u7684,\u548c\u5b83\u8fde\u540c\u4e4b\u540e\u7684\u3002
 * \u6b63\u5728\u957f\u51fa\u6765\u7684\u56de\u7b54\u6392\u5728\u4e24\u6bb5\u4e2d\u95f4\u3002
 */
internal fun steersAroundDraft(steers: List<SteerNote>): Pair<List<SteerNote>, List<SteerNote>> {
    val visible = steers.filterNot { it.state == SteerState.Withdrawn }
    val first = visible.indexOfFirst { it.state.unconsumed }.let { if (it < 0) visible.size else it }
    return visible.take(first) to visible.drop(first)
}

/**
 * \u957f\u6309\u7684 [key] \u662f\u8fdb\u884c\u4e2d\u90a3\u4e00\u95ee\u4e00\u7b54\u91cc\u3001\u6a21\u578b\u8fd8\u6ca1\u53d6\u8d70\u7684\u624b\u673a\u63d2\u8bdd\u65f6\u7ed9\u51fa\u5b83,\u83dc\u5355\u636e\u6b64\u63d0\u4f9b\u64a4\u56de\u548c\u7f16\u8f91(\u7f16\u8f91\u53e6\u770b [editableSteer])\u3002
 * \u7535\u8111\u8ffd\u52a0\u7684([SteerNote.remote])\u4e0d\u7ed9:\u7f16\u8f91\u4f1a\u628a\u53ea\u5f52\u5f53\u524d\u4efb\u52a1\u7684\u8bdd\u53d8\u6210\u624b\u673a\u63d2\u8bdd\u3001\u53ef\u80fd\u8f6c\u6210\u4e0b\u4e00\u4ef6\u4e8b;\u64a4\u4e0d\u64a4\u7531\u7535\u8111\u5b9a\u3002
 */
internal fun withdrawableSteer(exchanges: List<Exchange>, key: String): SteerNote? = exchanges.mapIndexedNotNull { i, ex ->
    if (ex.status.isActive()) ex.steers.firstOrNull { key == "m$i-${it.id}" && it.state.unconsumed && !it.remote } else null
}.firstOrNull()

internal fun ExchangeStatus.isActive() =
    this !is ExchangeStatus.Done && this !is ExchangeStatus.Failed && this !is ExchangeStatus.Cancelled

/**
 * \u7528\u6237\u7684\u8bdd:\u6de1\u84dd\u5e95\u6c14\u6ce1(\u6df1\u5b57),\u5706\u89d2 20\u3001\u53f3\u4e0b\u5c3e\u89d2 6,\u6700\u5bbd\u516b\u6210\u3002[note] \u662f\u63d2\u8bdd\u7684\u53bb\u5411\u3002
 * \u5e26\u7740\u7528\u6237\u6b64\u523b\u7684\u5c4f\u5e55\u65f6\u4e0a\u9762\u662f\u622a\u56fe\u7f29\u7565\u56fe\u548c\u300c\u4f60\u6b64\u523b\u7684\u5c4f\u5e55 · App · \u65f6\u523b\u300d,\u9644\u8a00\u5728\u4e0b\u9762\u7684\u6c14\u6ce1\u91cc(\u89c1 [UserMessage])\u3002
 * \u5e26\u7740\u9644\u4ef6\u65f6\u4e0a\u9762\u662f\u7167\u7247\u683c\u5b50\u548c\u6587\u4ef6\u5361\u7247(\u89c1 [SentAttachments]),\u70b9\u5f00\u5728 App \u91cc\u7684\u67e5\u770b\u9875\u770b;\u5199\u7684\u8bdd\u5728\u4e0b\u9762\u53e6\u8d77\u4e00\u4e2a\u6c14\u6ce1,\u8def\u5f84\u90a3\u51e0\u884c\u4e0d\u663e\u793a\u3002
 * \u5f15\u7528\u4e86\u524d\u9762\u7684\u6d88\u606f\u65f6\u6700\u4e0a\u9762\u662f\u5f15\u7684\u90a3\u6761(\u89c1 [SentQuote])\u3002\u957f\u6309\u6c14\u6ce1\u5f39\u51fa\u590d\u5236 / \u5f15\u7528 / \u9009\u62e9\u6587\u5b57([key] \u8ba4\u662f\u54ea\u4e00\u6761,\u89c1 [MessageArea])\u3002
 * \u5728\u6d4f\u89c8\u5668\u9875\u4e0a\u5bf9\u7740\u4e00\u9875\u95ee\u7684,\u6700\u4e0a\u9762\u662f\u300c\u7f51\u9875 · \u7f51\u7ad9\u300d\u548c\u9009\u4e2d\u7684\u5b57(\u89c1 [SentPage]),\u9875\u9762\u8bf4\u660e\u90a3\u51e0\u884c\u4e0d\u663e\u793a\u3002
 */
@Composable
internal fun UserBubble(text: String, conversationId: String?, note: String? = null, key: String = "") {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val paged = remember(text) { AttachedPage.parse(text) }
    val quoted = remember(text) { QuoteMessage.parse(paged.words) }
    val attached = remember(text) { AttachmentMessage.parse(quoted.words) }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 14.dp), contentAlignment = Alignment.CenterEnd) {
        val max = maxWidth * 0.8f
        Column(horizontalAlignment = Alignment.End) {
            paged.page?.let { SentPage(it, max) }
            quoted.quote?.let { SentQuote(it, max) }
            if (attached.hasAttachments) {
                SentAttachments(attached, conversationId, max) { item ->
                    val id = conversationId ?: return@SentAttachments
                    scope.launch { if (!AttachFiles.openSent(context, id, item.path)) Toast.makeText(context, AttachCopy.GONE, Toast.LENGTH_SHORT).show() }
                }
            }
            if (attached.hasAttachments && attached.words.isNotEmpty()) Spacer(Modifier.size(6.dp))
            if ((!attached.hasAttachments || attached.words.isNotEmpty()) && (paged.page == null || quoted.words.isNotEmpty())) UserMessage(conversationId, attached.words.takeIf { attached.hasAttachments } ?: quoted.words, ChatThumbWidth) { words ->
                // \u7528\u6237\u6c14\u6ce1\u662f\u5b9e\u8272\u6de1\u5f3a\u8c03\u8272 + \u6df1\u5b57:\u9009\u4e2d\u7684\u5e95\u8272\u7528\u7a0d\u6d53\u4e00\u70b9\u7684\u5f3a\u8c03\u8272,\u628a\u624b\u4ecd\u662f\u5f3a\u8c03\u8272(\u753b\u5728\u6c14\u6ce1\u5916\u9762)
                val colors = OrbitTheme.colors
                val bubble = colors.userBubble
                CompositionLocalProvider(LocalTextSelectionColors provides TextSelectionColors(colors.accent, colors.accent.copy(alpha = 0.3f))) {
                    MessageArea(
                        key, QuoteMessage.From.You, words, "selectable-user",
                        Modifier.widthIn(max = max).background(bubble, OrbitShapes.UserBubble),
                        lifted = { LiftedMessage(OrbitShapes.UserBubble, bubble) { UserBubbleText(words) } },
                    ) { UserBubbleText(words) }
                }
            }
            note?.let { Text(it, Modifier.padding(top = 3.dp, end = 4.dp), style = OrbitType.Hint, color = OrbitTheme.colors.ink3) }
        }
    }
}

@Composable
private fun UserBubbleText(words: String) {
    Text(words, Modifier.padding(horizontal = 13.dp, vertical = 9.dp), style = BubbleText, color = OrbitTheme.colors.ink)
}

/** \u957f\u6309\u62ac\u8d77\u7684\u90a3\u6761\u6d88\u606f:[color] \u5e95\u3001\u5e26\u9634\u5f71;\u592a\u957f\u65f6(\u6700\u9ad8\u534a\u5c4f)\u53ea\u9732\u5f00\u5934,\u4e0b\u9762\u88c1\u6389\u3002 */
@Composable
private fun LiftedMessage(shape: Shape, color: Color, content: @Composable () -> Unit) {
    Box(
        Modifier.floatShadow(OrbitTheme.colors, shape).background(color, shape).clip(shape)
            .wrapContentHeight(Alignment.Top, unbounded = true),
    ) { content() }
}

/** \u5bf9\u8bdd\u9875\u91cc\u622a\u56fe\u7f29\u7565\u56fe\u7684\u5bbd\u3002 */
private val ChatThumbWidth = 110.dp

/** \u6b63\u5728\u751f\u6210\u7684\u56de\u7b54:\u548c\u5b8c\u6210\u540e\u7684\u56de\u7b54\u4e00\u6837\u653e\u5728\u6de1\u7070\u5e95\u4e0a\u3002 */
@Composable
private fun DraftText(text: String, generating: Boolean) {
    MarkdownText(
        text, AnswerText.copy(color = OrbitTheme.colors.ink),
        Modifier.padding(bottom = ReplyGap).answerSurface(), streaming = generating,
    )
}

/** \u7ed3\u675f\u540e\u63d2\u8bdd\u6536\u6210\u7684\u5f31\u5316\u5c0f\u5b57:\u53f3\u5bf9\u9f50\u3001\u6bd4\u6b63\u6587\u6de1\u4e00\u70b9\u70b9,\u7d27\u8ddf\u7528\u6237\u6d88\u606f\u4e0b\u9762,\u548c\u4e3b\u56de\u7b54\u533a\u5206\u4e3b\u4ece\u3002 */
@Composable
private fun SteerSupplement(text: String) {
    Box(
        Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 6.dp),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Text(text, Modifier.padding(horizontal = 4.dp), style = SupplementText, color = OrbitTheme.colors.inkSoft)
    }
}

/** \u5e72\u6d3b\u4e2d\u63d2\u8bdd\u4f5c\u4e3a\u300c\u53f3\u4fa7\u63d2\u5165\u7684\u4e00\u6b65\u300d:\u6de1\u84dd\u80f6\u56ca\u3001\u53f3\u5bf9\u9f50,\u548c\u5de6\u8fb9\u7684\u6a21\u578b\u6b65\u9aa4\u533a\u5206\u5f00\u3002 */
@Composable
private fun SteerStepPill(text: String) {
    val c = OrbitTheme.colors
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.End) {
        Text(
            text,
            Modifier.background(c.accentSoft, SteerPillShape).clip(SteerPillShape).padding(horizontal = 12.dp, vertical = 6.dp),
            style = StepText, color = c.ink, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Orbit \u7684\u4e00\u6bb5\u56de\u7b54:\u957f\u6309\u5f39\u51fa\u590d\u5236 / \u5f15\u7528 / \u9009\u62e9\u6587\u5b57(\u89c1 [MessageArea]),\u590d\u5236\u3001\u5f15\u7528\u7684\u662f\u53bb\u6389 Markdown \u7b26\u53f7\u7684\u7eaf\u6587\u5b57;
 * [modifier] \u662f\u56de\u7b54\u7684\u5e95,\u62ac\u8d77\u7684\u90a3\u5f20\u662f\u540c\u6837\u7684\u5b57\u653e\u5728\u767d\u5361\u4e0a\u3002\u9009\u62e9\u6587\u5b57\u65f6\u9009\u533a\u7684\u628a\u624b\u5728\u5355\u72ec\u7684\u5f39\u51fa\u7a97\u53e3\u91cc,\u62d6\u628a\u624b\u4e0d\u4f1a\u5e26\u51fa\u4fa7\u680f\u3002
 */
@Composable
internal fun AnswerArea(key: String, answer: String, modifier: Modifier, content: @Composable () -> Unit) {
    val plain = remember(answer) { MarkdownModel.toPlainText(answer) }
    MessageArea(
        key, QuoteMessage.From.Orbit, plain, "selectable-answer", modifier,
        lifted = {
            LiftedMessage(OrbitShapes.AnswerBubble, OrbitTheme.colors.surface) {
                MarkdownText(answer, AnswerText.copy(color = OrbitTheme.colors.ink), Modifier.padding(horizontal = 14.dp, vertical = 12.dp), streaming = false)
            }
        },
    ) { content() }
}

/** \u540c\u4e00\u53e5\u8bdd\u4e0b\u9762\u51e0\u6761\u56de\u590d\u4e4b\u95f4\u7684\u8ddd\u79bb\u3002 */
internal val ReplyGap = 8.dp

/**
 * Orbit \u56de\u7b54\u7684\u5e95:\u6d45\u8272\u4e0b\u662f\u6d45\u7070\u5b9e\u8272,\u6df1\u8272\u4e0b\u662f\u4eae\u4e00\u7ea7\u7684\u5b9e\u8272;\u4e0d\u53e0\u900f\u660e\u3001\u4e0d\u52a0\u9634\u5f71\u3002\u5de6\u4e0b\u5c3e\u89d2\u3002
 * \u77ed\u7684\u8d34\u7740\u5b57\u5bbd,\u957f\u7684\u94fa\u6ee1;\u524d\u53f0\u56de\u8bdd\u3001\u6c47\u62a5\u3001\u65e7\u5f0f\u56de\u7b54\u90fd\u7528\u8fd9\u4e00\u79cd\u3002
 */
@Composable
internal fun Modifier.answerSurface(joinedAbove: Boolean = false): Modifier =
    background(OrbitTheme.colors.answer, if (joinedAbove) OrbitShapes.AnswerBubbleJoined else OrbitShapes.AnswerBubble)
        .padding(horizontal = 13.dp, vertical = 10.dp)

/** Orbit \u8fde\u53d1\u65f6\u4e24\u6761\u56de\u8bdd\u4e4b\u95f4\u7684\u8ddd\u79bb\u3002 */
internal val JoinedReplyGap = 3.dp

/**
 * \u7b2c [i] \u8f6e\u524d\u53f0\u56de\u7684\u8bdd\u662f\u5426\u7d27\u63a5\u5728\u4e0a\u4e00\u8f6e\u524d\u53f0\u56de\u8bdd\u4e0b\u9762:\u8fd9\u4e00\u8f6e\u6ca1\u6709\u7528\u6237\u7684\u8bdd,\u4e0a\u4e00\u8f6e\u7684\u56de\u8bdd\u753b\u51fa\u6765\u4e86,
 * \u4e2d\u95f4\u4e5f\u6ca1\u6709\u65f6\u95f4\u7ebf\u3001\u901a\u8bdd\u7ebf\u9694\u5f00\u3002
 */
internal fun replyJoinsAbove(exchanges: List<Exchange>, i: Int, calls: CallMarks): Boolean {
    if (i <= 0 || i > exchanges.lastIndex) return false
    val ex = exchanges[i]
    val prev = exchanges[i - 1]
    if (ex.deskReply == null || ex.goal.isNotEmpty() || !deskReplyShown(ex) || !deskReplyShown(prev)) return false
    return calls.before(i).isEmpty() && timeMarkAt(exchanges, i, calls) == null
}

// ---------- \u8fdb\u5ea6 ----------

/**
 * \u8fdb\u884c\u4e2d:\u4e00\u884c\u72b6\u6001(\u547c\u5438\u70b9 + \u6b64\u523b\u7684\u8fdb\u5c55 + \u7528\u65f6),\u4e0b\u9762\u4e00\u6761\u7ad6\u7ebf\u6b65\u9aa4(\u505a\u5b8c\u7684\u7070\u70b9\u3001\u5f53\u524d\u7684\u84dd\u70b9;\u505c\u4e0b\u6765\u7b49\u4f60\u65f6\u5f53\u524d\u6b65\u662f\u6a59\u70b9)\u3002
 * \u5728\u540e\u53f0\u64cd\u4f5c\u624b\u673a\u65f6\u6700\u4e0b\u9762\u4e00\u884c\u5c0f\u5b57\u3002
 */
@Composable
internal fun WorkBlock(ex: Exchange, steers: List<String>, reduceMotion: Boolean, backgroundNote: Boolean, openRun: (String) -> Unit) {
    val c = OrbitTheme.colors
    val paused = ChatCopy.paused(ex.status)
    val elapsed = rememberElapsed(ex.startedAt)
    Column(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 24.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            BreathingDot(paused, reduceMotion)
            Text(
                ChatCopy.progressLine(ex), Modifier.weight(1f), style = NowText, color = c.ink,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            if (elapsed != null) Text(ChatCopy.clock(elapsed), style = ClockText, color = c.ink3)
        }
        ex.goals?.let { GoalChecklistRow(it, ex.runId) }
        if (ex.steps.isNotEmpty() || steers.isNotEmpty()) StepLine(ex.steps, ex.stepActions, steers, live = true, paused = paused)
        // \u8dd1\u7684\u65f6\u5019\u5c31\u80fd\u8fdb\u8fd0\u884c\u8fc7\u7a0b(\u9875\u9762\u6309\u79d2\u63a5\u7740\u957f);\u7ed3\u675f\u540e\u6536\u8fdb\u300c\u505a\u4e86 N \u6b65 · \u67e5\u770b\u8fc7\u7a0b\u300d\u90a3\u4e00\u884c
        ex.recordedRun?.let { id ->
            Row(
                Modifier.padding(top = 2.dp).clip(OrbitShapes.Pill).clickable(role = Role.Button) { openRun(id) }
                    .padding(horizontal = 4.dp, vertical = 4.dp).testTag("work-view-process"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.chat_view_process), style = DoneText, color = c.ink3)
                DirectionalIcon(OrbitIcons.Chevron, null, Modifier.size(12.dp), tint = c.ink3)
            }
        }
        if (backgroundNote) {
            Row(
                Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(OrbitIcons.Eye, null, Modifier.size(15.dp), tint = c.ink3)
                Text(ChatCopy.BACKGROUND_NOTE, style = NoteText, color = c.ink3)
            }
        }
    }
}

@Composable
private fun GoalChecklistRow(goals: GoalChecklist, runId: String?) {
    val c = OrbitTheme.colors
    var expanded by rememberSaveable(runId) { mutableStateOf(false) }
    Column {
        Row(
            Modifier.clickable(role = Role.Button) { expanded = !expanded }.padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(StatusCopy.goals(goals), style = NoteText, color = c.ink2)
            Icon(OrbitIcons.Chevron, null, Modifier.size(16.dp).rotate(if (expanded) -90f else 90f), tint = c.ink3)
        }
        if (expanded) goals.items.forEachIndexed { i, goal ->
            Text("${if (i + 1 in goals.confirmed) "✓" else "○"}  $goal", style = NoteText, color = c.ink2)
        }
    }
}

/** \u4ece [startedAt] \u8d77\u7684\u7528\u65f6,\u6bcf\u79d2\u66f4\u65b0;\u4e0d\u77e5\u9053\u5f00\u59cb\u65f6\u523b(\u4e3a 0)\u65f6\u4e3a null\u3002 */
@Composable
private fun rememberElapsed(startedAt: Long): Long? {
    if (startedAt <= 0L) return null
    val now by produceState(System.currentTimeMillis(), startedAt) {
        while (true) {
            value = System.currentTimeMillis()
            delay(1_000L - value % 1_000L)
        }
    }
    return (now - startedAt).coerceAtLeast(0L)
}

private enum class Dot { Done, Current, Paused, Dim }

/**
 * \u7ad6\u7ebf\u6b65\u9aa4\u3002[live] \u65f6\u6700\u540e\u4e00\u6b65\u6309\u4efb\u52a1\u6b64\u523b\u7684\u72b6\u6001\u6807\u84dd\u70b9\u6216\u6a59\u70b9;\u5728\u8dd1\u65f6\u53ea\u5217\u6700\u8fd1 [ChatCopy.VISIBLE_STEPS] \u6b65,
 * \u524d\u9762\u7684\u6536\u6210\u4e00\u884c,\u70b9\u5f00\u770b\u5168\u90e8\u3002
 */
@Composable
private fun StepLine(steps: List<StepRow>, actions: Map<Int, List<StepAction>>, steers: List<String>, live: Boolean, paused: Boolean) {
    val c = OrbitTheme.colors
    var all by rememberSaveable { mutableStateOf(!live) }
    // \u54ea\u51e0\u6b65\u70b9\u5f00\u4e86:\u6309\u8fd9\u4e00\u5c4f\u91cc\u7684\u5e8f\u53f7\u8bb0,\u5217\u8868\u53d8\u957f\u4e5f\u4e0d\u4e71
    val expanded = remember { mutableStateMapOf<Int, Boolean>() }
    // \u6b65\u6570\u591a\u5230\u503c\u5f97\u6536\u8d77\u6765(\u8d85\u8fc7\u8fd9\u4e00\u5c4f\u5217\u51fa\u7684\u6700\u8fd1\u51e0\u6b65)\u65f6,\u624d\u7ed9\u300c\u5c55\u5f00/\u6536\u8d77\u300d\u7684\u5f00\u5173
    val collapsible = steps.size > ChatCopy.VISIBLE_STEPS
    val hidden = if (all) 0 else (steps.size - ChatCopy.VISIBLE_STEPS).coerceAtLeast(0)
    Column(
        Modifier.padding(top = 6.dp).fillMaxWidth().drawBehind {
            val x = StepRail.toPx()
            drawLine(c.hair, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1.dp.toPx())
        },
    ) {
        // \u9876\u90e8\u5f00\u5173:\u6298\u53e0\u65f6\u300c\u524d\u9762\u8fd8\u6709 N \u6b65\u300d,\u5c55\u5f00\u65f6\u300c\u6536\u8d77\u300d,\u70b9\u4e00\u4e0b\u6765\u56de\u5207
        if (collapsible) {
            val label = if (all) stringResource(R.string.collapse) else ChatCopy.earlierSteps(hidden)
            StepItem(label, "", Dot.Dim, current = false, link = true, onClick = { all = !all })
        }
        val visible = steps.drop(hidden)
        visible.forEachIndexed { i, row ->
            val key = hidden + i
            val isLast = key == steps.lastIndex
            // \u7528\u6237\u63d2\u8bdd:\u53f3\u4fa7\u4e00\u6b65,\u63d2\u5728\u5b8c\u6210\u7684\u6b65\u9aa4\u548c\u5f53\u524d\u6b65\u4e4b\u95f4
            if (isLast) steers.forEach { SteerStepPill(it) }
            val dot = when {
                live && isLast && paused -> Dot.Paused
                live && isLast && row.state == StepState.Run -> Dot.Current
                row.state == StepState.Dim -> Dot.Dim
                else -> Dot.Done
            }
            val open = expanded[key] == true
            val detail = actions[row.step].orEmpty()
            StepItem(
                row.text, row.subtitle, dot, current = dot == Dot.Current || dot == Dot.Paused,
                actions = detail, open = open,
                // \u6709\u5177\u4f53\u52a8\u4f5c\u624d\u70b9\u5f97\u5f00:\u70b9\u5f00\u770b\u8fd9\u4e00\u6b65\u5b9e\u9645\u505a\u4e86\u4ec0\u4e48\u3001\u5bf9\u4ec0\u4e48\u3001\u7ed3\u679c\u5982\u4f55
                onClick = if (detail.isEmpty()) null else ({ expanded[key] = !open }),
            )
        }
        // \u8fd8\u6ca1\u6709\u4efb\u4f55\u6b65\u9aa4\u65f6(\u521a\u628a\u63d2\u8bdd\u4ea4\u7ed9\u4efb\u52a1)\u53ea\u663e\u793a\u63d2\u8bdd\u8fd9\u4e00\u6b65
        if (visible.isEmpty()) steers.forEach { SteerStepPill(it) }
        // \u5e95\u90e8\u300c\u6536\u8d77\u300d:\u5c55\u5f00\u540e\u6b65\u6570\u4e00\u591a,\u6ed1\u5230\u6700\u4e0b\u9762\u4e0d\u7528\u518d\u722c\u56de\u53bb\u4e5f\u80fd\u6536
        if (all && collapsible) {
            StepItem(stringResource(R.string.collapse), "", Dot.Dim, current = false, link = true, onClick = { all = false })
        }
    }
}

@Composable
private fun StepItem(
    text: String, subtitle: String, dot: Dot, current: Boolean, link: Boolean = false, onClick: (() -> Unit)? = null,
    actions: List<StepAction> = emptyList(), open: Boolean = false,
) {
    val c = OrbitTheme.colors
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Row(
        Modifier.fillMaxWidth()
            .then(
                if (onClick != null) {
                    Modifier.clickable(onClickLabel = stringResource(if (open) R.string.collapse else R.string.chat_expand_steps), onClick = onClick)
                } else Modifier,
            )
            .heightIn(min = 28.dp).padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(StepRail * 2), contentAlignment = Alignment.Center) { StepDot(dot) }
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text, style = if (current) StepCurrentText else StepText,
                color = when {
                    link -> c.accent
                    current -> c.ink
                    else -> c.ink2
                },
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotEmpty()) Text(subtitle, style = OrbitType.Hint, color = c.ink3, maxLines = 2, overflow = TextOverflow.Ellipsis)
            // \u70b9\u5f00:\u8fd9\u4e00\u6b65\u5b9e\u9645\u505a\u7684\u51e0\u4ef6\u4e8b,\u4e00\u4ef6\u4e00\u884c\u300c\u505a\u4e86\u4ec0\u4e48 · \u5bf9\u4ec0\u4e48 · \u7ed3\u679c\u300d,\u8bf4\u6cd5\u548c\u8fd0\u884c\u8fc7\u7a0b\u9875\u4e00\u6837
            if (open) actions.forEach { a ->
                Text(
                    ChatCopy.actionLine(a), Modifier.padding(top = 2.dp),
                    style = OrbitType.Hint, color = if (a.failed) c.bad else c.ink3, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        // \u80fd\u70b9\u5f00\u7684\u53ea\u6709\u6709\u52a8\u4f5c\u7684\u90a3\u4e9b:\u53f3\u8fb9\u4e00\u4e2a\u5c0f\u7bad\u5934,\u70b9\u5f00\u65f6\u671d\u4e0b
        if (actions.isNotEmpty()) DirectionalIcon(
            OrbitIcons.Chevron, null,
            Modifier.padding(start = 6.dp).size(12.dp).graphicsLayer { rotationZ = if (open) if (rtl) -90f else 90f else 0f },
            tint = c.ink3,
        )
    }
}

/** \u6b65\u9aa4\u70b9:6dp \u5b9e\u5fc3;\u5f53\u524d\u6b65\u5916\u9762\u4e00\u5708 3dp \u7684\u6de1\u8272\u5149\u73af\u3002 */
@Composable
private fun StepDot(dot: Dot) {
    val c = OrbitTheme.colors
    val (fill, ring) = when (dot) {
        Dot.Done -> c.ink3 to null
        Dot.Dim -> c.hair to null
        Dot.Current -> c.accent to c.accentSoft
        Dot.Paused -> c.warnSolid to c.warnSoft
    }
    // \u5e95\u8272\u5148\u76d6\u4f4f\u7ad6\u7ebf,\u70b9\u624d\u662f\u5e72\u51c0\u7684
    val bg = c.bg
    Box(
        Modifier.size(12.dp).drawBehind {
            val center = Offset(size.width / 2, size.height / 2)
            if (ring != null) {
                drawCircle(bg, 6.dp.toPx(), center)
                drawCircle(ring, 6.dp.toPx(), center)
            }
            drawCircle(fill, 3.dp.toPx(), center)
        },
    )
}

/** \u8f6c\u5708:\u6de1\u8272\u5706\u73af,\u9876\u4e0a\u4e00\u6bb5\u5b9e\u8272\u3002[spinning] \u4e3a\u5047(\u5173\u4e86\u52a8\u753b\u3001\u505c\u4e0b\u6765\u7b49\u4f60)\u65f6\u505c\u5728\u539f\u5904\u3002 */
@Composable
internal fun Spinner(modifier: Modifier, spinning: Boolean, track: Color, head: Color) {
    val turn = if (!spinning) 0f else rememberInfiniteTransition(label = "spin").animateFloat(
        0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart), label = "spin",
    ).value
    Box(
        modifier.graphicsLayer { rotationZ = turn }
            .border(2.dp, track, CircleShape)
            .border(
                2.dp,
                Brush.sweepGradient(0f to Color.Transparent, 0.62f to Color.Transparent, 0.63f to head, 0.88f to head, 0.89f to Color.Transparent),
                CircleShape,
            ),
    )
}

/** \u5e72\u6d3b\u90a3\u884c\u300c\u6d3b\u7740\u300d\u7684\u4fe1\u53f7:\u4e00\u9897\u547c\u5438\u7684\u5c0f\u70b9(\u6de1→\u5b9e\u3001\u5fae\u5fae\u653e\u5927);\u505c\u4e0b\u6765\u7b49\u4f60\u65f6\u53d8\u6a59\u3001\u9759\u6b62\u3002 */
@Composable
private fun BreathingDot(paused: Boolean, reduceMotion: Boolean) {
    val c = OrbitTheme.colors
    val active = !paused && !reduceMotion
    val breathe = if (active) rememberInfiniteTransition(label = "breathe").animateFloat(
        0f, 1f, infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breathe",
    ).value else 1f
    val scale = if (active) 0.8f + 0.38f * breathe else 1f
    val alpha = if (active) 0.28f + 0.72f * breathe else 1f
    Box(
        Modifier.padding(top = 5.dp).size(9.dp).graphicsLayer { scaleX = scale; scaleY = scale; this.alpha = alpha }
            .background(if (paused) c.warnSolid else c.accent, CircleShape),
    )
}
