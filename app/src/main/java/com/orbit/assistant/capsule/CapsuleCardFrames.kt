package com.orbit.assistant.capsule

import kotlinx.coroutines.delay

import androidx.compose.runtime.produceState

import com.orbit.assistant.chat.ui.KeptPageCopy

import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.orbit.assistant.task.ConfirmationCopy
import com.orbit.assistant.chat.ui.ScreenCopy
import com.orbit.assistant.ui.components.ButtonKind
import com.orbit.assistant.ui.components.OrbitLogo
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitShapes
import com.orbit.assistant.ui.theme.OrbitTheme

/** \u5361\u7247\u7684\u5e95:[fixed] \u65f6\u5c31\u662f [height] \u9ad8(\u5bf9\u8bdd\u5361\u7247),\u5426\u5219\u6309\u5185\u5bb9\u9ad8\u3001\u6700\u591a [height](\u4efb\u52a1\u5361\u7247)\u3002 */
@Composable
internal fun CardFrame(height: Dp, fixed: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    val c = OrbitTheme.colors
    Column(
        Modifier.testTag("capsule-card").width(cardWidth()).then(if (fixed) Modifier.height(height) else Modifier.heightIn(max = height))
            .glass(c, CardShape, need = false).padding(12.dp),
        content = content,
    )
}

/** \u6807\u9898\u680f(\u6309\u7740\u5b83\u80fd\u62d6\u5361\u7247,\u89c1 [CapsuleCard] \u7684 onHandle):\u5de6\u8fb9 Orbit \u56fe\u6807,\u4e2d\u95f4\u6807\u9898\u548c\u72b6\u6001,\u53f3\u8fb9\u6536\u8d77\u3002 */
@Composable
internal fun Header(title: String, sub: String, actions: CardActions, handle: Modifier) {
    val c = OrbitTheme.colors
    Row(handle.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OrbitLogo(28.dp, corner = 14.dp)
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
            Text(title, style = Title, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, style = Sub, color = c.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconButton(OrbitIcons.Power, tr(R.string.quit_title), actions::askQuit)
        IconButton(OrbitIcons.Close, CardCopy.COLLAPSE, actions::collapse)
    }
}

/** \u7a7a\u95f2\u5361\u7247\u7684\u6807\u9898\u680f:\u300c\u63a5\u7740\u300c…\u300d\u804a · \u65b0\u5bf9\u8bdd\u300d\u6216\u300c\u65b0\u5bf9\u8bdd · \u63a5\u7740\u4e0a\u6b21\u804a\u300d;\u6ca1\u6709\u4efb\u4f55\u5bf9\u8bdd\u65f6\u53ea\u6709\u300c\u65b0\u5bf9\u8bdd\u300d\u3002 */
@Composable
internal fun IdleHeader(card: CardView.Chat, actions: CardActions, handle: Modifier) {
    val c = OrbitTheme.colors
    val continuing = !card.fresh && card.conversationId != null
    Row(handle.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OrbitLogo(28.dp, corner = 14.dp)
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (continuing) tr(R.string.card_continuing, card.title.orEmpty().let(ScreenCopy::plain).let { if (it.length > TITLE_MAX) it.take(TITLE_MAX) + "…" else it }) else CardCopy.NEW_CHAT,
                Modifier.weight(1f, fill = false), style = Title, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (card.conversationId != null) {
                Text(" · ", style = Sub, color = c.ink3)
                TextLink(if (continuing) CardCopy.NEW_CHAT else CardCopy.CONTINUE_LAST) { actions.freshChat(continuing) }
            }
        }
        IconButton(OrbitIcons.Power, tr(R.string.quit_title), actions::askQuit)
        IconButton(OrbitIcons.Close, CardCopy.COLLAPSE, actions::collapse)
    }
}

@Composable
private fun IconButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(32.dp).clip(OrbitShapes.Pill).clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, Modifier.size(18.dp), tint = OrbitTheme.colors.ink3)
    }
}

/**
 * \u300c\u5b8c\u5168\u9000\u51fa\u300d\u7684\u786e\u8ba4:\u6807\u9898\u680f\u7684\u7535\u6e90\u6309\u94ae\u70b9\u8fc7\u540e\u66ff\u6389\u5361\u7247\u5185\u5bb9\u3002\u8bf4\u6e05\u695a\u4f1a\u53d1\u751f\u4ec0\u4e48:\u540e\u53f0\u4efb\u52a1\u505c\u4e0b\u3001\u80f6\u56ca\u548c\u901a\u77e5\u6536\u8d77,
 * \u4e0b\u6b21\u6253\u5f00 Orbit \u5c31\u56de\u6765\u3002\u300c\u53d6\u6d88\u300d\u56de\u5230\u521a\u624d\u90a3\u5f20\u5361\u7247,\u300c\u9000\u51fa\u300d\u4ea4\u7ed9 [CardActions.quit]\u3002
 * \u5361\u7247\u6309\u5185\u5bb9\u9ad8,\u6700\u77ee\u548c\u4efb\u52a1\u5361\u7247\u4e00\u6837,\u6700\u9ad8\u4e0d\u8d85\u8fc7 [height]\u3002
 */
@Composable
internal fun QuitCard(actions: CardActions, height: Dp = Dp.Unspecified) {
    val c = OrbitTheme.colors
    val quitLabel = tr(R.string.quit_title)
    CardFrame(height, fixed = false) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OrbitLogo(28.dp, corner = 14.dp)
            Text(tr(R.string.quit_title), Modifier.weight(1f), style = Title, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            IconButton(OrbitIcons.Close, CardCopy.COLLAPSE, actions::collapse)
        }
        Text(tr(R.string.quit_confirm_body), Modifier.padding(top = 10.dp), style = Body, color = c.ink2)
        Row(Modifier.padding(top = 12.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                Modifier.weight(1f).height(40.dp).testTag("capsule-quit-cancel").clip(OrbitShapes.Pill).background(c.fill)
                    .clickable(role = Role.Button, onClickLabel = tr(R.string.cancel)) { actions.cancelQuit() },
                contentAlignment = Alignment.Center,
            ) { Text(tr(R.string.cancel), style = Strong, color = c.ink) }
            // \u548c\u300c\u5173\u95ed\u7f51\u9875\u300d\u4e00\u6837:\u6de1\u7ea2\u5e95\u3001\u7ea2\u5b57,\u548c\u522b\u7684\u64cd\u4f5c\u5206\u5f00
            Box(
                Modifier.weight(1f).height(40.dp).testTag("capsule-quit").clip(OrbitShapes.Pill).background(c.badSoft)
                    .clickable(role = Role.Button, onClickLabel = quitLabel) { actions.quit() },
                contentAlignment = Alignment.Center,
            ) { Text(tr(R.string.quit_confirm_action), style = Strong, color = c.bad) }
        }
    }
}

/** \u4efb\u52a1\u5361\u7247:\u6b64\u523b\u5728\u64cd\u4f5c App \u6216\u7f51\u9875\u7684\u90a3\u4ef6\u4e8b;\u6309\u5185\u5bb9\u9ad8,\u4e2d\u95f4\u90a3\u6bb5\u53d6\u5de6\u8fb9\u5c0f\u753b\u9762\u548c\u53f3\u8fb9\u6587\u5b57\u91cc\u9ad8\u7684\u90a3\u4e2a(\u6b65\u9aa4\u6700\u591a\u548c\u5c0f\u753b\u9762\u4e00\u6837\u9ad8)\u3002 */
@Composable
internal fun Detail(
    card: CardView.Detail, preview: Bitmap?, actions: CardActions, elapsed: @Composable (Long?) -> String?,
    height: Dp, handle: Modifier, input: @Composable () -> Unit, queuedCount: Int = 0, onQueued: (() -> Unit)? = null,
) {
    val c = OrbitTheme.colors
    val r = card.run
    val sub = listOfNotNull(CapsuleCards.status(r.kind), elapsed(r.startedAt)).joinToString(" · ")
    CardFrame(height, fixed = false) {
        Header(ScreenCopy.plain(r.run.goal).ifBlank { "Orbit" }, sub, actions, handle)
        val screen = preview?.takeIf { CapsuleCards.showsScreen(card.content) }
        // \u6b65\u9aa4\u90a3\u6bb5\u7684\u9ad8\u5ea6\u4e0a\u9650 = \u5c0f\u753b\u9762\u7684\u9ad8;\u8fd8\u6ca1\u6709\u753b\u9762\u65f6\u6309\u4e3b\u5c4f\u7684\u5bbd\u9ad8\u6bd4\u7b97\u540c\u6837\u7684\u9ad8,\u753b\u9762\u6765\u4e86\u4e0d\u8df3
        val config = LocalConfiguration.current
        val stepsMax = ScreenWidth / (screen?.let(::ratio) ?: ratio(config.screenWidthDp, config.screenHeightDp))
        Row(Modifier.padding(top = 10.dp).weight(1f, fill = false).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (screen != null) MiniScreen(screen) { actions.zoom(true) }
            Column(Modifier.weight(1f)) {
                val content = card.content
                // \u5e72\u6d3b\u4e2d\u7684\u6b65\u9aa4\u5355\u72ec\u6392(\u81ea\u5df1\u6eda\u3001\u6700\u591a\u548c\u5c0f\u753b\u9762\u4e00\u6837\u9ad8),\u6ca1\u6709\u8981\u4f60\u70b9\u7684\u6309\u94ae
                if (content is CardContent.Working) Steps(content.steps, stepsMax) else {
                    // \u6587\u5b57\u653e\u4e0d\u4e0b\u5c31\u5728\u8fd9\u4e00\u6bb5\u91cc\u6eda;\u8981\u4f60\u70b9\u7684\u6309\u94ae\u653e\u5728\u4e0b\u9762,\u4e0d\u8ddf\u7740\u6eda\u8d70
                    Column(
                        Modifier.testTag("capsule-scroll").weight(1f, fill = false).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        when (content) {
                            // \u5e72\u6d3b\u4e2d\u5728\u4e0a\u9762\u5355\u72ec\u6392
                            is CardContent.Working -> Unit
                            is CardContent.Takeover -> {
                                Text(content.need, style = Strong, color = c.warn)
                                if (content.body.isNotEmpty()) Text(content.body, style = Body, color = c.ink2)
                                content.queueLine?.let { Text(it, style = Sub, color = c.ink3) }
                            }
                            is CardContent.Confirm -> {
                                Text(content.title, style = Strong, color = c.warn)
                                Text(content.body, style = Body, color = c.ink2)
                                Text(ConfirmationCopy.NOTE, style = Sub, color = c.ink3)
                            }
                            is CardContent.Question -> Text(content.prompt, style = Body, color = c.ink)
                            is CardContent.Held -> Text(content.why, style = Body, color = c.ink2)
                            // \u7ed3\u675f\u4e86\u7684\u662f\u5bf9\u8bdd\u5361\u7247,\u4e0d\u5728\u8fd9\u91cc
                            is CardContent.Result -> Unit
                        }
                    }
                    Pinned(content, r.run.key, actions)
                }
            }
        }
        QueuedLine(queuedCount, onQueued)
        input()
        FooterLinks(actions, CardCopy.SEE_PROCESS to { actions.openOrbit(r.run.conversationId) })
    }
}

/**
 * \u7559\u5728\u540e\u53f0\u8fd0\u884c\u7684\u90a3\u4e00\u9875\u7684\u5361\u7247:\u6807\u9898\u300c\u540e\u53f0\u7f51\u9875 · \u8fd8\u5269 1 \u5c0f\u65f6 52 \u5206\u300d,\u5b9e\u65f6\u753b\u9762(\u5b83\u90a3\u5757\u663e\u793a\u7684\u6700\u65b0\u4e00\u5e27,\u70b9\u4e00\u4e0b\u653e\u5927),
 * \u7ad9\u70b9\u548c\u6765\u81ea\u54ea\u4e2a\u5bf9\u8bdd,\u4e0b\u9762\u300c\u6253\u5f00\u5bf9\u8bdd\u300d\u300c\u5173\u95ed\u7f51\u9875\u300d\u3002\u6309\u5185\u5bb9\u9ad8\u3002\u5269\u4e0b\u7684\u65f6\u95f4\u6bcf\u5206\u949f\u8d70\u4e00\u6b21\u3002
 */
@Composable
internal fun KeptCard(card: CardView.Kept, preview: Bitmap?, actions: CardActions, height: Dp, handle: Modifier) {
    val c = OrbitTheme.colors
    val p = card.page
    val now by produceState(System.currentTimeMillis(), p.id) {
        while (true) {
            delay(KEPT_TICK_MS)
            value = System.currentTimeMillis()
        }
    }
    CardFrame(height, fixed = false) {
        Header(tr(R.string.kept_card_title), tr(R.string.kept_card_left, KeptPageCopy.duration(p.closesAt - now)), actions, handle)
        Column(Modifier.padding(top = 10.dp).weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (preview != null) {
                val image = remember(preview) { preview.asImageBitmap() }
                Box(
                    Modifier.testTag("kept-live").fillMaxWidth().aspectRatio(ratio(preview)).clip(ScreenShape)
                        .border(1.dp, c.glassEdge, ScreenShape).background(Color.Black)
                        .clickable(role = Role.Image, onClickLabel = CardCopy.SCREEN) { actions.zoom(true) }
                        .semantics { contentDescription = tr(R.string.kept_card_live) },
                ) {
                    Image(image, null, Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth)
                }
            }
            Text(p.host, style = Strong, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOf(tr(R.string.kept_card_from, ScreenCopy.plain(p.goal).let { if (it.length > TITLE_MAX) it.take(TITLE_MAX) + "…" else it }), tr(R.string.kept_card_live))
                    .joinToString(" · "),
                style = Sub, color = c.ink2, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
        Row(Modifier.padding(top = 12.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f).testTag("kept-open")) { Action(tr(R.string.kept_open_chat), ButtonKind.Tonal) { actions.openOrbit(p.conversationId) } }
            // \u5173\u95ed\u662f\u7ea2\u5b57\u7684\u6de1\u7ea2\u6309\u94ae,\u548c\u522b\u7684\u6309\u94ae\u5206\u5f00
            Box(
                Modifier.weight(1f).height(40.dp).testTag("kept-close").clip(OrbitShapes.Pill).background(c.badSoft)
                    .clickable(role = Role.Button, onClick = actions::closeKeptPage),
                contentAlignment = Alignment.Center,
            ) { Text(tr(R.string.kept_close), style = Strong, color = c.bad) }
        }
    }
}

private const val KEPT_TICK_MS = 30_000L

/** \u8981\u4f60\u70b9\u7684\u6309\u94ae(\u63a5\u7ba1\u3001\u540c\u610f\u3001\u9009\u9879\u3001\u7ee7\u7eed),\u56fa\u5b9a\u5728\u5361\u7247\u4e2d\u95f4\u90a3\u6bb5\u7684\u4e0b\u9762,\u4e0d\u8ddf\u7740\u6eda\u3002 */
@Composable
internal fun Pinned(content: CardContent?, key: String, actions: CardActions) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (content) {
            is CardContent.Takeover -> {
                Spacer(Modifier.height(0.dp))
                if (content.canTakeOver) Action(CardCopy.TAKE_OVER, ButtonKind.Primary) { actions.takeOver(key) }
                Action(CardCopy.STOP, ButtonKind.Tonal) { actions.stop(key) }
            }
            is CardContent.Confirm -> {
                Spacer(Modifier.height(0.dp))
                Action(CardCopy.APPROVE_ONCE_ONLY, ButtonKind.Primary) { actions.approve(key, content.key) }
                Action(CardCopy.DECLINE, ButtonKind.Tonal) { actions.decline(key, content.key) }
            }
            is CardContent.Question -> if (content.options.isNotEmpty()) {
                Spacer(Modifier.height(0.dp))
                content.options.forEach { o -> Action(o, ButtonKind.Tonal) { actions.answer(key, o) } }
            }
            is CardContent.Held -> if (content.resumable) {
                Spacer(Modifier.height(0.dp))
                Action(CardCopy.RESUME, ButtonKind.Primary) { actions.resume(key) }
            }
            else -> Unit
        }
    }
}
