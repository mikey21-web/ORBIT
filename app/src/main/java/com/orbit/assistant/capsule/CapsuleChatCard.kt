package com.orbit.assistant.capsule




import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.orbit.assistant.ui.MarkdownText
import com.orbit.assistant.chat.ui.ScreenCopy
import com.orbit.assistant.chat.ui.UserMessage
import com.orbit.assistant.ui.components.ScrollToBottomButton
import com.orbit.assistant.ui.components.glassSource
import com.orbit.assistant.ui.components.rememberGlassBackdrop
import com.orbit.assistant.ui.components.scrollListToBottom
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitShapes
import com.orbit.assistant.ui.theme.OrbitTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * \u5bf9\u8bdd\u5361\u7247:\u90a3\u4e2a\u5bf9\u8bdd\u7684\u6765\u56de\u5728\u4e2d\u95f4\u6eda;\u8981\u4f60\u56de\u7b54\u3001\u540c\u610f\u65f6\u6309\u94ae\u56fa\u5b9a\u5728\u6765\u56de\u4e0b\u9762,\u518d\u4e0b\u9762\u662f\u8f93\u5165\u6846\u548c\u300c\u56de\u5230 Orbit\u300d\u3002
 * \u4e0d\u5e26\u4efb\u52a1\u65f6\u662f\u7a7a\u95f2\u5361\u7247(\u6807\u9898\u680f\u80fd\u5207\u65b0\u5bf9\u8bdd)\u3002\u7a7a\u95f2\u65f6\u300c\u6559 Orbit\u300d\u6536\u5728\u8f93\u5165\u680f\u4e0a\u65b9\u7684\u7bad\u5934\u91cc,\u9ed8\u8ba4\u4e0d\u5c55\u5f00\u3002
 */
@Composable
internal fun ChatCard(
    card: CardView.Chat, thread: ChatThread?, actions: CardActions, elapsed: @Composable (Long?) -> String?,
    height: Dp, handle: Modifier, input: @Composable () -> Unit, queuedCount: Int = 0, onQueued: (() -> Unit)? = null,
) {
    val r = card.run
    CardFrame(height) {
        if (r == null) IdleHeader(card, actions, handle)
        else Header(
            ScreenCopy.plain(thread?.title ?: r.run.goal).ifBlank { "Orbit" },
            listOfNotNull(CapsuleCards.status(r.kind), elapsed(r.startedAt)).joinToString(" · "),
            actions, handle,
        )
        Box(Modifier.padding(top = 8.dp).weight(1f).fillMaxWidth()) {
            // \u6362\u4e86\u5bf9\u8bdd(\u7a7a\u95f2\u5361\u7247\u5207\u5230\u65b0\u5bf9\u8bdd)\u65f6\u4ece\u90a3\u4e2a\u5bf9\u8bdd\u7684\u6700\u65b0\u4e00\u95ee\u91cd\u65b0\u8bfb\u8d77
            if (thread != null) key(card.target) { ThreadList(thread, card.conversationId, actions) }
        }
        if (r != null) Pinned(card.content, r.run.key, actions)
        QueuedLine(queuedCount, onQueued)
        if (r == null) TeachShelf(actions::teach, actions::voiceChat)
        input()
        FooterLinks(actions, card.target?.let { id -> CardCopy.BACK_TO_ORBIT to { actions.openOrbit(id) } })
    }
}

/**
 * \u7a7a\u95f2\u5361\u7247\u8f93\u5165\u680f\u6b63\u4e0a\u65b9\u7684\u300c\u6559 Orbit\u300d:\u9ed8\u8ba4\u53ea\u7559\u4e00\u4e2a\u7bad\u5934,\u70b9\u5f00\u624d\u51fa\u73b0\u5165\u53e3,\u518d\u70b9\u6536\u8d77\u3002
 * \u6536\u8d77\u65f6\u7bad\u5934\u671d\u4e0a,\u5c55\u5f00\u65f6\u671d\u4e0b\u3002\u5b66\u4e60\u4e2d\u7684\u6d6e\u5c42\u4e0d\u8d70\u8fd9\u91cc\u3002
 */
@Composable
private fun TeachShelf(onTeach: () -> Unit, onVoiceChat: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    val name = tr(R.string.teach_menu)
    val expandLabel = tr(R.string.teach_shelf_expand)
    val collapseLabel = tr(R.string.teach_shelf_collapse)
    val action = if (open) collapseLabel else expandLabel
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (open) Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            TextLink(name, onClick = onTeach)
            TextLink(tr(R.string.voicecall_menu), onClick = onVoiceChat)
        }
        Box(
            Modifier.testTag("capsule-teach-shelf").widthIn(min = 48.dp).height(28.dp).clip(OrbitShapes.Pill)
                .clickable(role = Role.Button, onClickLabel = action) { open = !open }
                .semantics {
                    contentDescription = name
                    stateDescription = action
                    if (open) collapse(collapseLabel) { open = false; true } else expand(expandLabel) { open = true; true }
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                OrbitIcons.Chevron, null,
                Modifier.size(16.dp).graphicsLayer { rotationZ = if (open) 90f else -90f },
                tint = OrbitTheme.colors.ink3,
            )
        }
    }
}

/**
 * \u5361\u7247\u6700\u5e95\u4e0b\u4e00\u884c:[primary](\u300c\u67e5\u770b\u8fc7\u7a0b\u300d\u300c\u56de\u5230 Orbit\u300d;\u7a7a\u95f2\u5361\u7247\u8fd8\u6ca1\u6709\u5bf9\u8bdd\u65f6\u6ca1\u6709)\u548c\u7070\u8272\u7684\u300c\u5173\u95ed\u60ac\u6d6e\u80f6\u56ca\u300d\u3002
 * \u53f3\u4e0a\u89d2\u7684 × \u53ea\u662f\u6536\u8d77;\u60f3\u8ba9\u80f6\u56ca\u4e0d\u518d\u51fa\u73b0\u7684\u4eba\u5728\u8fd9\u91cc\u5173,\u4e0d\u7528\u53bb\u627e\u8bbe\u7f6e\u3002
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FooterLinks(actions: CardActions, primary: Pair<String, () -> Unit>?) {
    FlowRow(
        Modifier.fillMaxWidth().padding(top = 6.dp),
        horizontalArrangement = Arrangement.Center,
    ) {
        primary?.let { (text, onClick) ->
            Row(Modifier.align(Alignment.CenterVertically), verticalAlignment = Alignment.CenterVertically) {
                TextLink(text, onClick = onClick)
                Text("·", style = Sub, color = OrbitTheme.colors.ink3)
            }
        }
        Box(Modifier.align(Alignment.CenterVertically)) {
            TextLink(CardCopy.HIDE_CAPSULE, OrbitTheme.colors.ink3, actions::hideCapsule)
        }
    }
}

/**
 * \u5bf9\u8bdd\u7684\u6765\u56de(\u65e7\u7684\u5728\u4e0a):\u6253\u5f00\u65f6\u6700\u65b0\u90a3\u53e5\u4f60\u8bf4\u7684\u8bdd\u505c\u5728\u9876\u4e0a;\u6eda\u5230\u9876\u5f80\u524d\u591a\u52a0\u8f7d\u51e0\u8f6e,\u5217\u8868\u6309\u6bcf\u6761\u7684 key \u505c\u5728\u539f\u5904;
 * \u5f80\u4e0b\u957f\u7684\u5b57\u53ea\u5728\u4f60\u672c\u6765\u5c31\u5728\u5e95\u90e8\u65f6\u8ddf\u7740\u5f80\u4e0b(\u540c\u5bf9\u8bdd\u9875);\u6765\u4e86\u65b0\u7684\u4e00\u95ee\u65f6\u6eda\u5230\u5b83\u3002[footer] \u6392\u5728\u6700\u540e\u4e00\u6761\u540e\u9762\u3002
 */
@Composable
internal fun ThreadList(thread: ChatThread, conversationId: String?, actions: CardActions, footer: (@Composable () -> Unit)? = null) {
    val c = OrbitTheme.colors
    val backdrop = rememberGlassBackdrop()
    val density = LocalDensity.current
    val reduceMotion = OrbitTheme.reduceMotion
    val scope = rememberCoroutineScope()
    val state = rememberLazyListState(initialFirstVisibleItemIndex = thread.anchor)
    var following by remember { mutableStateOf(false) }
    var settled by remember { mutableStateOf(false) }
    var scrollingToBottom by remember { mutableStateOf(false) }
    var scrollToBottomJob by remember { mutableStateOf<Job?>(null) }
    LaunchedEffect(state) {
        snapshotFlow { state.layoutInfo.totalItemsCount }.first { it > 0 }
        following = !state.canScrollForward
        settled = true
        var wasScrolling = false
        snapshotFlow { state.isScrollInProgress to !state.canScrollForward }.collect { (scrolling, atEnd) ->
            if (!scrollingToBottom && (scrolling || wasScrolling)) following = atEnd
            wasScrolling = scrolling
        }
    }
    val canScrollForward by remember { derivedStateOf { state.canScrollForward } }
    val showScrollToBottom = settled && thread.items.isNotEmpty() && !following && canScrollForward
    val anchorKey = thread.items.getOrNull(thread.anchor)?.key
    var lastAnchor by remember { mutableStateOf(anchorKey) }
    LaunchedEffect(anchorKey) {
        if (anchorKey == lastAnchor) return@LaunchedEffect
        lastAnchor = anchorKey
        scrollToBottomJob?.cancel()
        state.scrollToItem(thread.anchor)
        following = !state.canScrollForward
    }
    // \u56de\u7b54\u6309 Markdown \u6392\u7248(\u6d41\u5f0f\u65f6\u5728\u540e\u53f0\u89e3\u6790),\u6392\u597d\u4e86\u9ad8\u5ea6\u624d\u53d8:\u6309\u6761\u6570\u548c\u6700\u540e\u4e00\u6761\u6392\u51fa\u6765\u7684\u9ad8\u5ea6\u8ddf,\u4e0d\u6309\u5b57\u6570
    LaunchedEffect(state) {
        snapshotFlow {
            val info = state.layoutInfo
            info.totalItemsCount to info.visibleItemsInfo.lastOrNull()?.takeIf { it.index == info.totalItemsCount - 1 }?.size
        }.collect { (n, _) ->
            if (following && !state.isScrollInProgress && n > 0) state.scrollToItem(n - 1, END_OFFSET)
        }
    }
    if (thread.hasEarlier) LaunchedEffect(thread.items.size) {
        snapshotFlow { state.firstVisibleItemIndex == 0 }.first { it }
        actions.loadEarlier()
    }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.testTag("capsule-thread").fillMaxSize().glassSource(backdrop), state = state) {
            items(thread.items, key = { it.key }) { item ->
                when (item) {
                    // \u5e26\u7740\u5c4f\u5e55\u7684\u90a3\u53e5:\u7f29\u7565\u56fe\u548c\u300c\u4f60\u6b64\u523b\u7684\u5c4f\u5e55 · App · \u65f6\u523b\u300d,\u9644\u8a00\u53e6\u8d77\u4e00\u4e2a\u6c14\u6ce1
                    is ThreadItem.User -> BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 8.dp), contentAlignment = Alignment.CenterEnd) {
                        val maxWidth = maxWidth
                        Column(horizontalAlignment = Alignment.End) {
                            UserMessage(conversationId, item.text, ThreadThumbWidth) { text ->
                                Text(
                                    text,
                                    Modifier.widthIn(max = maxWidth * 0.8f).background(c.accent, BubbleShape).padding(horizontal = 11.dp, vertical = 7.dp),
                                    style = Body, color = c.onAccent,
                                )
                            }
                            // \u63d2\u7684\u8bdd\u7684\u53bb\u5411(\u5df2\u6536\u5230\u3001\u5df2\u52a0\u5165\u3001\u4e0b\u4e00\u4ef6\u4e8b)
                            item.note?.let { Text(it, Modifier.padding(top = 2.dp, end = 4.dp), style = Sub, color = c.ink3) }
                        }
                    }
                    is ThreadItem.Note -> Text(
                        item.text, Modifier.padding(bottom = 4.dp), style = Sub,
                        color = if (item.kind.needsYou) c.warn else c.ink3, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                    // \u8868\u683c\u3001\u4ee3\u7801\u5757\u5728\u81ea\u5df1\u90a3\u5757\u91cc\u5de6\u53f3\u6ed1,\u4e0d\u6491\u5bbd\u5361\u7247;\u94fe\u63a5\u53e6\u5f00\u4efb\u52a1\u6253\u5f00,\u6d6e\u5c42\u91cc\u4e5f\u80fd\u70b9
                    is ThreadItem.Answer -> if (!item.cut) {
                        MarkdownText(item.text, Body.copy(color = c.ink), Modifier.fillMaxWidth().padding(bottom = 8.dp), streaming = item.streaming)
                    } else Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                        // \u88ab\u63d2\u8bdd\u6253\u65ad\u7684\u90a3\u6bb5:\u6de1\u8272,\u4e0b\u9762\u4e00\u884c\u5c0f\u5b57(\u548c\u5bf9\u8bdd\u9875\u540c\u4e00\u53e5\u8bdd)
                        MarkdownText(item.text, Body.copy(color = c.ink2), Modifier.fillMaxWidth(), streaming = false)
                        Text(tr(R.string.steer_interrupted_reply), Modifier.padding(top = 2.dp), style = Sub, color = c.ink3)
                    }
                }
            }
            // \u63a5\u5728\u6765\u56de\u540e\u9762\u7684\u4e00\u6bb5(\u6d4f\u89c8\u5668\u9875\u9762\u677f\u91cc\u6b64\u523b\u7684\u6b65\u9aa4):\u7d27\u8ddf\u7740\u6700\u540e\u4e00\u6761,\u8ddf\u5230\u5e95\u90e8\u65f6\u4e00\u8d77\u5f80\u4e0b
            footer?.let { f -> item(FOOTER_KEY) { f() } }
        }
        ScrollToBottomButton(
            visible = showScrollToBottom,
            onClick = {
                scrollToBottomJob?.cancel()
                following = true
                scrollToBottomJob = scope.launch {
                    scrollingToBottom = true
                    try {
                        scrollListToBottom(state, density, reduceMotion)
                        following = !state.canScrollForward
                    } finally {
                        scrollingToBottom = false
                    }
                }
            },
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 4.dp, bottom = 6.dp),
            backdrop = backdrop,
            reduceMotion = reduceMotion,
            buttonSize = KeySize,
            iconSize = 18.dp,
            tag = "capsule-scroll-to-bottom",
        )
    }
}

private const val FOOTER_KEY = "thread-footer"

/** \u5361\u7247\u6765\u56de\u91cc\u622a\u56fe\u7f29\u7565\u56fe\u7684\u5bbd\u3002 */
private val ThreadThumbWidth = 78.dp

/** \u8ddf\u5230\u5e95\u90e8\u65f6\u6eda\u5230\u6700\u540e\u4e00\u6761\u518d\u5f80\u4e0b\u8fd9\u4e48\u591a\u50cf\u7d20,\u7531\u5217\u8868\u5939\u5230\u771f\u6b63\u7684\u5e95\u3002 */
private const val END_OFFSET = 1_000_000
