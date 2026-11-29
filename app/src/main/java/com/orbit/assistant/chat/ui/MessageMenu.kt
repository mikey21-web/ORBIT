package com.orbit.assistant.chat.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import com.orbit.assistant.R
import com.orbit.assistant.core.agent.QuoteMessage
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.orbit.assistant.ui.components.GlassBlurSupported
import com.orbit.assistant.ui.components.cardSurface
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import com.orbit.assistant.ui.theme.OrbitRadius
import com.orbit.assistant.ui.theme.OrbitShapes
import com.orbit.assistant.settings.ui.models.edit
import com.orbit.assistant.ui.Route

/**
 * \u5bf9\u8bdd\u9875\u91cc\u957f\u6309\u7684\u4e00\u6761\u6d88\u606f:[key] \u8ba4\u662f\u54ea\u4e00\u6761(\u300c\u9009\u62e9\u6587\u5b57\u300d\u8bb0\u7684\u5c31\u662f\u5b83),[from] \u662f\u8c01\u8bf4\u7684,[text] \u662f\u590d\u5236\u3001\u5f15\u7528\u7528\u7684\u7eaf\u6587\u5b57
 * (\u56de\u7b54\u53bb\u6389\u4e86 Markdown \u7b26\u53f7,\u7528\u6237\u7684\u8bdd\u53bb\u6389\u4e86\u9644\u4ef6\u3001\u5c4f\u5e55\u3001\u5f15\u7528\u90a3\u51e0\u884c),[bounds] \u662f\u5b83\u5728\u7a97\u53e3\u91cc\u7684\u4f4d\u7f6e\u548c\u5927\u5c0f,[lifted] \u753b\u62ac\u8d77\u7684\u90a3\u4e00\u5f20\u3002
 */
internal class MessageTarget(
    val key: String,
    val from: QuoteMessage.From,
    val text: String,
    val bounds: Rect,
    val lifted: @Composable () -> Unit,
)

/** \u5bf9\u8bdd\u9875\u7ed9\u6d88\u606f\u7684\u957f\u6309\u83dc\u5355:[selecting] \u662f\u6b64\u523b\u5904\u5728\u300c\u9009\u62e9\u6587\u5b57\u300d\u91cc\u7684\u90a3\u4e00\u6761,[open] \u5f39\u51fa\u83dc\u5355\u3002 */
internal class MessageMenuHost(val selecting: String?, val open: (MessageTarget) -> Unit)

/** \u6ca1\u6709\u65f6(\u5355\u72ec\u6d4b\u67d0\u4e2a\u90e8\u4ef6)\u6d88\u606f\u7167\u65e7\u957f\u6309\u5c31\u9009\u4e2d\u6587\u5b57\u3002 */
internal val LocalMessageMenu = compositionLocalOf<MessageMenuHost?> { null }

/**
 * \u4e00\u6761\u6d88\u606f\u7684\u6587\u5b57\u90e8\u5206:\u957f\u6309(\u632f\u4e00\u4e0b)\u5f39\u51fa\u590d\u5236 / \u5f15\u7528 / \u9009\u62e9\u6587\u5b57\u7684\u83dc\u5355;\u9009\u4e86\u300c\u9009\u62e9\u6587\u5b57\u300d\u7684\u90a3\u6761\u6362\u56de\u7cfb\u7edf\u7684\u957f\u6309\u9009\u4e2d([selectTag] \u6807\u5728\u9009\u533a\u4e0a)\u3002
 * \u6587\u5b57\u91cc\u7684\u94fe\u63a5\u7167\u65e7\u70b9\u5f00(\u70b9\u51fb\u7531\u91cc\u9762\u7684\u6587\u5b57\u5148\u5904\u7406)\u3002\u6587\u4ef6\u5361\u7247\u3001\u300c\u67e5\u770b\u8fc7\u7a0b\u300d\u4e0d\u5305\u5728\u91cc\u9762\u3002[text] \u4e3a\u7a7a\u65f6\u4e0d\u5f39\u83dc\u5355\u3002
 * [modifier] \u662f\u8fd9\u6761\u6d88\u606f\u81ea\u5df1\u7684\u5e95(\u80cc\u666f\u3001\u5bbd\u5ea6\u3001\u5185\u8fb9\u8ddd),\u62ac\u8d77\u7684\u90a3\u5f20\u6309\u5b83\u7684\u4f4d\u7f6e\u548c\u5927\u5c0f\u6446;\u5916\u8fb9\u8ddd\u653e\u5728\u5916\u9762\u3002
 */
@Composable
internal fun MessageArea(
    key: String,
    from: QuoteMessage.From,
    text: String,
    selectTag: String,
    modifier: Modifier = Modifier,
    lifted: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    val host = LocalMessageMenu.current
    if (host == null || host.selecting == key || text.isBlank()) {
        SelectionContainer(modifier.testTag(selectTag)) { content() }
        return
    }
    val haptic = LocalHapticFeedback.current
    val label = stringResource(R.string.chat_message_actions)
    // \u5728\u7a97\u53e3\u91cc\u7684\u4f4d\u7f6e\u548c\u5927\u5c0f(\u4e0d\u88c1\u6389\u6eda\u51fa\u5217\u8868\u7684\u90e8\u5206);\u53ea\u5728\u56de\u8c03\u91cc\u8bfb,\u4e0d\u5f15\u8d77\u91cd\u7ec4
    val bounds = remember { mutableStateOf(Rect.Zero) }
    // \u624b\u52bf\u4e00\u76f4\u7528\u6700\u65b0\u7684\u8fd9\u4e00\u4efd(\u6d41\u5f0f\u56de\u7b54\u65f6\u4f1a\u4e0d\u505c\u91cd\u7ec4),\u4e0d\u56e0\u91cd\u7ec4\u91cd\u542f\u3001\u4e22\u6389\u6309\u5230\u4e00\u534a\u7684\u957f\u6309
    val open by rememberUpdatedState({ host.open(MessageTarget(key, from, text, bounds.value, lifted)) })
    Box(
        Modifier
            .onGloballyPositioned { bounds.value = Rect(it.positionInWindow(), it.size.toSize()) }
            .then(modifier)
            .pointerInput(Unit) {
                detectTapGestures(onLongPress = {
                    // \u548c\u7cfb\u7edf\u91cc\u957f\u6309\u4e00\u6837\u632f\u4e00\u4e0b
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    open()
                })
            }
            .semantics { onLongClick(label) { open(); true } }
            .testTag("message-$key"),
    ) { content() }
}

/**
 * \u957f\u6309\u4e00\u6761\u6d88\u606f\u540e\u7684\u83dc\u5355(\u548c\u4fa7\u680f\u91cc\u957f\u6309\u5bf9\u8bdd\u540c\u4e00\u4e2a\u6837\u5b50,\u89c1 [LongPressMenu]):\u90a3\u6761\u6d88\u606f\u62ac\u8d77,\u4e0b\u9762\u662f\u590d\u5236\u3001\u5f15\u7528\u3001\u9009\u62e9\u6587\u5b57;
 * \u4e00\u6761\u5df2\u7b54\u5b8c\u7684\u56de\u7b54\u8fd8\u80fd\u300c\u4ece\u8fd9\u91cc\u5206\u652f\u300d,\u7528\u6237\u81ea\u5df1\u7684\u8bdd\u80fd\u300c\u4ece\u8fd9\u91cc\u91cd\u65b0\u95ee\u300d(\u89c1 [onBranch]\u3001[onBranchRetry])\u3002\u7528\u6237\u81ea\u5df1\u7684\u8bdd\u9760\u53f3,\u83dc\u5355\u4e5f\u9760\u53f3\u3002
 */
@Composable
internal fun MessageMenu(
    target: MessageTarget,
    progress: () -> Float,
    onCopy: () -> Unit,
    onQuote: () -> Unit,
    onSelect: () -> Unit,
    onDismiss: () -> Unit,
    onEdit: (() -> Unit)? = null,
    onWithdraw: (() -> Unit)? = null,
    onBranch: (() -> Unit)? = null,
    onBranchRetry: (() -> Unit)? = null,
    onSaveTask: (() -> Unit)? = null,
    onSaveChecklist: (() -> Unit)? = null,
) {
    LongPressMenu(
        target.bounds, progress, pane = stringResource(R.string.chat_message_actions), tag = "message-menu",
        entries = buildList {
            add(MenuEntry(stringResource(R.string.chat_copy), OrbitIcons.Copy, "message-menu-copy", onClick = onCopy))
            add(MenuEntry(stringResource(R.string.chat_quote), OrbitIcons.Quote, "message-menu-quote", onClick = onQuote))
            add(MenuEntry(stringResource(R.string.chat_select_text), OrbitIcons.SelectText, "message-menu-select", onClick = onSelect))
            onSaveChecklist?.let { add(MenuEntry(stringResource(R.string.checklist_save_reply), OrbitIcons.ListChecks, "message-menu-checklist", onClick = it)) }
            onSaveTask?.let { add(MenuEntry(stringResource(R.string.saved_task_save), OrbitIcons.Star, "message-menu-save-task", onClick = it)) }
            onBranch?.let { add(MenuEntry(stringResource(R.string.chat_branch), OrbitIcons.Route, "message-menu-branch", onClick = it)) }
            onBranchRetry?.let { add(MenuEntry(stringResource(R.string.chat_branch_retry), OrbitIcons.Route, "message-menu-branch-retry", onClick = it)) }
            onEdit?.let { add(MenuEntry(stringResource(R.string.chat_edit_message), OrbitIcons.Edit, "message-menu-edit", onClick = it)) }
            onWithdraw?.let { add(MenuEntry(stringResource(R.string.chat_withdraw_message), OrbitIcons.Close, "message-menu-withdraw", onClick = it)) }
        },
        onDismiss = onDismiss,
        alignEnd = target.from == QuoteMessage.From.You,
        lifted = target.lifted,
    )
}

/** \u83dc\u5355\u5f00\u7740\u65f6\u540e\u9762\u90a3\u5c42:\u5b89\u5353 12 \u8d77\u6309\u51fa\u73b0\u7684\u8fdb\u5ea6\u6a21\u7cca([MenuBlur]),\u65e0\u969c\u788d\u4e5f\u53ea\u8bfb\u83dc\u5355\u3002\u83dc\u5355\u6ca1\u5f00\u65f6\u4ec0\u4e48\u4e5f\u4e0d\u52a0\u3002 */
internal fun Modifier.behindMenu(open: Boolean, progress: () -> Float): Modifier =
    if (!open) this else this
        .then(
            if (GlassBlurSupported) Modifier.graphicsLayer {
                val r = MenuBlur.toPx() * progress()
                renderEffect = if (r >= 0.5f) BlurEffect(r, r, TileMode.Clamp) else null
            } else Modifier,
        )
        .clearAndSetSemantics {}

/** \u628a\u6d88\u606f\u7684\u7eaf\u6587\u5b57\u653e\u8fdb\u526a\u8d34\u677f,\u63d0\u793a\u4e00\u53e5\u300c\u5df2\u590d\u5236\u300d\u3002 */
internal fun copyMessage(context: Context, text: String) {
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Orbit", text))
    Toast.makeText(context, context.getString(R.string.chat_copied), Toast.LENGTH_SHORT).show()
}

/** \u5f15\u7528\u600e\u4e48\u5ff5\u7ed9\u8bfb\u5c4f:\u300c\u5f15\u7528 Orbit:……\u300d\u300c\u5f15\u7528\u4f60\u7684\u8bdd:……\u300d\u3002 */
@Composable
private fun quoteDescription(q: QuoteMessage.Quote): String =
    stringResource(if (q.from == QuoteMessage.From.Orbit) R.string.chat_quoting_orbit else R.string.chat_quoting_you, q.text)

/** \u8f93\u5165\u6846\u4e0a\u65b9\u5f85\u53d1\u7684\u5f15\u7528:\u5de6\u8fb9\u4e00\u9053\u7ad6\u7ebf,\u5f15\u7684\u5185\u5bb9\u6700\u591a\u4e24\u884c,\u53f3\u8fb9 × \u53bb\u6389\u3002 */
@Composable
internal fun QuoteChip(quote: QuoteMessage.Quote, onRemove: () -> Unit, modifier: Modifier = Modifier) {
    val c = OrbitTheme.colors
    val remove = stringResource(R.string.chat_quote_remove)
    val said = quoteDescription(quote)
    Row(
        modifier.fillMaxWidth().testTag("quote-chip").cardSurface(c, QuoteShape).padding(start = 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(3.dp).height(30.dp).background(c.accent, CircleShape))
        Text(
            quote.text, Modifier.weight(1f).padding(start = 10.dp).semantics { contentDescription = said },
            style = OrbitType.Caption, color = c.ink2, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        Box(
            Modifier.size(40.dp).clip(CircleShape)
                .clickable(role = Role.Button, onClickLabel = remove, onClick = onRemove)
                .semantics { contentDescription = remove }
                .testTag("quote-remove"),
            contentAlignment = Alignment.Center,
        ) {
            Icon(OrbitIcons.Close, null, Modifier.size(14.dp), tint = c.ink3)
        }
    }
}

/** \u7528\u6237\u7684\u8bdd\u91cc\u5f15\u7684\u90a3\u6761:\u6c14\u6ce1\u4e0a\u65b9\u4e00\u5c0f\u5757\u6de1\u8272,\u6700\u591a\u4e24\u884c\u3002 */
@Composable
internal fun SentQuote(quote: QuoteMessage.Quote, maxWidth: Dp) {
    val c = OrbitTheme.colors
    val said = quoteDescription(quote)
    Row(
        Modifier.padding(bottom = 4.dp).widthIn(max = maxWidth).background(c.ink.copy(alpha = 0.05f), QuoteShape)
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .semantics(mergeDescendants = true) { contentDescription = said }
            .testTag("sent-quote"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(2.dp).height(16.dp).background(c.ink3, CircleShape))
        Text(quote.text, Modifier.padding(start = 8.dp), style = OrbitType.Caption, color = c.ink2, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

private val QuoteShape = OrbitShapes.Chip
