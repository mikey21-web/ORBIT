package com.orbit.assistant.chat.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.popup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.orbit.assistant.R
import com.orbit.assistant.chat.Project
import com.orbit.assistant.ui.components.GlassBlurSupported
import com.orbit.assistant.ui.components.floatShadow
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitShapes
import com.orbit.assistant.ui.theme.OrbitSize
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** \u957f\u6309\u83dc\u5355\u6446\u5728\u54ea:\u62ac\u8d77\u7684\u90a3\u4e00\u884c\u7684\u9876\u8fb9(\u53ef\u80fd\u4e3a\u4e86\u653e\u4e0b\u83dc\u5355\u632a\u8fc7)\u3001\u83dc\u5355\u7684\u9876\u8fb9\u3001\u83dc\u5355\u662f\u4e0d\u662f\u5728\u90a3\u4e00\u884c\u4e0a\u9762\u3002 */
internal data class MenuPlacement(val rowTop: Float, val menuTop: Float, val above: Boolean)

/**
 * \u957f\u6309\u83dc\u5355\u7684\u4f4d\u7f6e\u3002[top]\u3001[bottom] \u662f\u80fd\u653e\u4e1c\u897f\u7684\u4e0a\u4e0b\u8fb9(\u53bb\u6389\u72b6\u6001\u680f\u3001\u5bfc\u822a\u680f\u3001\u952e\u76d8)\u3002
 * \u90a3\u4e00\u884c\u5148\u632a\u8fdb\u8fd9\u4e2a\u8303\u56f4;\u4e0b\u9762\u653e\u5f97\u4e0b\u83dc\u5355\u5c31\u653e\u4e0b\u9762,\u4e0d\u7136\u4e0a\u9762\u653e\u5f97\u4e0b\u5c31\u653e\u4e0a\u9762;\u4e24\u8fb9\u90fd\u653e\u4e0d\u4e0b(\u952e\u76d8\u5360\u4e86\u5927\u534a\u5c4f)\u65f6\u628a\u90a3\u4e00\u884c\u5f80\u4e0a\u632a,
 * \u83dc\u5355\u63a5\u5728\u5b83\u4e0b\u9762,\u8fd8\u4e0d\u591f\u5c31\u8ba9\u90a3\u4e00\u884c\u9876\u5230\u6700\u4e0a\u9762\u3002
 */
internal fun placeMenu(rowTop: Float, rowHeight: Float, menuHeight: Float, gap: Float, top: Float, bottom: Float): MenuPlacement {
    val row = rowTop.coerceIn(top, max(top, bottom - rowHeight))
    if (row + rowHeight + gap + menuHeight <= bottom) return MenuPlacement(row, row + rowHeight + gap, above = false)
    if (row - gap - menuHeight >= top) return MenuPlacement(row, row - gap - menuHeight, above = true)
    val moved = max(top, bottom - menuHeight - gap - rowHeight)
    return MenuPlacement(moved, moved + rowHeight + gap, above = false)
}

/**
 * \u4fa7\u680f\u91cc\u957f\u6309\u4e00\u6761\u5bf9\u8bdd\u540e\u7684\u83dc\u5355(\u89c1 [LongPressMenu]):\u90a3\u4e00\u884c\u62ac\u8d77\u6210\u4e00\u5f20\u767d\u5361,\u83dc\u5355\u91cc\u662f\u7f6e\u9876 / \u53d6\u6d88\u7f6e\u9876\u3001
 * \u5f52\u6863 / \u53d6\u6d88\u5f52\u6863\u3001\u6539\u540d\u3001\u7ea2\u5b57\u5220\u9664\u3002\u5f52\u6863\u4e86\u7684\u5bf9\u8bdd\u4e0d\u5728\u4e3b\u5217\u8868\u91cc,\u6ca1\u6709\u7f6e\u9876\u53ef\u8c08;\u8fd8\u6ca1\u5b58\u8fc7\u7684\u8349\u7a3f\u548c\u6b63\u5728\u8dd1\u4efb\u52a1\u7684\u4e0d\u80fd\u5f52\u6863\u3002
 * [bounds] \u662f\u90a3\u4e00\u884c\u5728\u7a97\u53e3\u91cc\u7684\u4f4d\u7f6e\u548c\u5927\u5c0f\u3002
 */
@Composable
internal fun ConversationMenu(
    item: DrawerConversation,
    bounds: Rect,
    progress: () -> Float,
    onPin: () -> Unit,
    onArchive: () -> Unit,
    onUnarchive: () -> Unit,
    onRename: () -> Unit,
    onTerminal: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit,
    onSelect: () -> Unit,
    onDismiss: () -> Unit,
) {
    val c = OrbitTheme.colors
    LongPressMenu(
        bounds, progress, pane = stringResource(R.string.drawer_actions), tag = "drawer-menu",
        entries = listOfNotNull(
            MenuEntry(stringResource(R.string.drawer_select), OrbitIcons.ListChecks, "drawer-menu-select", onClick = onSelect),
            if (item.archived) null else MenuEntry(stringResource(if (item.pinned) R.string.unpin else R.string.pin), OrbitIcons.Pin, "drawer-menu-pin", onClick = onPin),
            when {
                item.archived -> MenuEntry(stringResource(R.string.drawer_unarchive), OrbitIcons.Archive, "drawer-menu-unarchive", onClick = onUnarchive)
                item.saved && !item.running -> MenuEntry(stringResource(R.string.drawer_archive), OrbitIcons.Archive, "drawer-menu-archive", onClick = onArchive)
                else -> null
            },
            MenuEntry(stringResource(R.string.drawer_rename), OrbitIcons.Edit, "drawer-menu-rename", onClick = onRename),
            MenuEntry(stringResource(R.string.terminal_open), OrbitIcons.Terminal, "drawer-menu-terminal", onClick = onTerminal),
            MenuEntry(stringResource(R.string.export_conversation), OrbitIcons.Share, "drawer-menu-export", onClick = onExport),
            MenuEntry(stringResource(R.string.confirm_delete), OrbitIcons.Trash, "drawer-menu-delete", c.bad, onDelete),
        ),
        onDismiss = onDismiss,
    ) { LiftedRow(item) }
}

/** \u957f\u6309\u4fa7\u680f\u9879\u76ee\u5206\u7ec4\u5934\u540e\u7684\u83dc\u5355:\u5728\u9879\u76ee\u91cc\u65b0\u5bf9\u8bdd\u3001\u91cd\u547d\u540d\u3001\u6253\u5f00\u7ec8\u7aef\u3001\u5220\u9664\u9879\u76ee\u3002 */
@Composable
internal fun ProjectMenu(
    project: Project,
    bounds: Rect,
    progress: () -> Float,
    onNewChat: () -> Unit,
    onRename: () -> Unit,
    onTerminal: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val c = OrbitTheme.colors
    LongPressMenu(
        bounds, progress, pane = stringResource(R.string.drawer_project_actions), tag = "drawer-project-menu",
        entries = listOf(
            MenuEntry(stringResource(R.string.drawer_project_new_chat), OrbitIcons.New, "project-menu-new-chat", onClick = onNewChat),
            MenuEntry(stringResource(R.string.drawer_project_rename_title), OrbitIcons.Edit, "project-menu-rename", onClick = onRename),
            MenuEntry(stringResource(R.string.terminal_open), OrbitIcons.Terminal, "project-menu-terminal", onClick = onTerminal),
            MenuEntry(stringResource(R.string.confirm_delete), OrbitIcons.Trash, "project-menu-delete", c.bad, onDelete),
        ),
        onDismiss = onDismiss,
    ) {
        Box(
            Modifier
                .floatShadow(c, NavShape)
                .background(c.surface, NavShape)
                .clip(NavShape)
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                Icon(OrbitIcons.Folder, null, Modifier.size(16.dp), tint = c.ink2)
                Text(project.name, style = OrbitType.Body, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** \u957f\u6309\u83dc\u5355\u91cc\u7684\u4e00\u9879:\u6587\u5b57\u3001\u53f3\u8fb9\u7684\u56fe\u6807\u3001\u6d4b\u8bd5\u6807\u7b7e\u3001\u989c\u8272(\u4e3a null \u662f\u6b63\u6587\u8272)\u3002 */
internal class MenuEntry(val text: String, val icon: ImageVector, val tag: String, val color: Color? = null, val onClick: () -> Unit)

/**
 * \u957f\u6309\u67d0\u6837\u4e1c\u897f\u540e\u539f\u5730\u5f39\u51fa\u7684\u83dc\u5355(\u4fa7\u680f\u91cc\u7684\u5bf9\u8bdd\u3001\u5bf9\u8bdd\u9875\u91cc\u7684\u6d88\u606f\u5171\u7528):\u540e\u9762\u6574\u5c4f\u53d8\u6697(\u5b89\u5353 12 \u8d77\u8fd8\u6a21\u7cca,\u7531\u5916\u9762\u7ed9\u540e\u9762\u7684\u5185\u5bb9\u52a0,\u89c1 [MenuBlur]),
 * \u90a3\u6837\u4e1c\u897f\u539f\u5730\u300c\u62ac\u8d77\u300d([lifted],\u81ea\u5df1\u753b\u6210\u767d\u5361\u4e4b\u7c7b,\u7565\u5fae\u653e\u5927),\u4e0b\u9762(\u653e\u4e0d\u4e0b\u5c31\u4e0a\u9762)\u4e00\u5f20\u7a84\u4e00\u70b9\u7684\u767d\u5361\u5217\u51fa [entries],\u6587\u5b57\u5728\u5de6\u3001\u56fe\u6807\u5728\u53f3\u3002
 * \u70b9\u5916\u9762\u3001\u6309\u8fd4\u56de\u90fd\u6536\u8d77\u3002[progress] \u662f\u51fa\u73b0\u7684\u8fdb\u5ea6(0 \u5230 1),\u5916\u9762\u6309\u5173\u6ca1\u5173\u52a8\u753b\u51b3\u5b9a\u662f\u52a8\u7740\u8fc7\u53bb\u8fd8\u662f\u76f4\u63a5\u5230\u4f4d;
 * \u53ea\u5728\u7ed8\u5236\u3001\u6446\u653e\u65f6\u8bfb,\u52a8\u753b\u65f6\u4e0d\u91cd\u7ec4\u3002[bounds] \u662f\u90a3\u6837\u4e1c\u897f\u5728\u7a97\u53e3\u91cc\u7684\u4f4d\u7f6e\u548c\u5927\u5c0f:\u62ac\u8d77\u7684\u90a3\u5f20\u548c\u5b83\u4e00\u6837\u5bbd,\u9ad8\u6309\u81ea\u5df1\u7684\u5185\u5bb9,
 * \u6700\u9ad8\u534a\u5c4f(\u5f88\u957f\u7684\u56de\u7b54\u53ea\u62ac\u8d77\u5f00\u5934\u90a3\u4e00\u622a,\u7531 [lifted] \u81ea\u5df1\u88c1\u6389)\u3002[alignEnd] \u65f6\u83dc\u5355\u548c\u5b83\u7684\u53f3\u8fb9\u5bf9\u9f50(\u7528\u6237\u81ea\u5df1\u7684\u8bdd\u9760\u53f3)\u3002
 */
@Composable
internal fun LongPressMenu(
    bounds: Rect,
    progress: () -> Float,
    pane: String,
    tag: String,
    entries: List<MenuEntry>,
    onDismiss: () -> Unit,
    alignEnd: Boolean = false,
    lifted: @Composable () -> Unit,
) {
    val c = OrbitTheme.colors
    val insets = WindowInsets.safeDrawing
    val view = LocalView.current
    val close = stringResource(R.string.collapse)
    // \u80fd\u6a21\u7cca\u65f6\u540e\u9762\u5df2\u7ecf\u7cca\u4e86,\u6697\u4e00\u70b9\u5c31\u591f;\u4e0d\u80fd\u6a21\u7cca\u65f6\u53ea\u9760\u53d8\u6697\u628a\u540e\u9762\u538b\u4e0b\u53bb
    val dim = c.floatShadow.copy(alpha = if (GlassBlurSupported) 0.16f else 0.32f)
    BackHandler(onBack = onDismiss)
    Layout(
        content = {
            lifted()
            MenuCard {
                entries.forEachIndexed { i, e ->
                    if (i > 0) MenuDivider(c.hair)
                    MenuItem(e.text, e.icon, e.tag, e.color ?: c.ink, e.onClick)
                }
            }
        },
        modifier = Modifier.fillMaxSize()
            .drawBehind { drawRect(dim.copy(alpha = dim.alpha * progress())) }
            .pointerInput(Unit) { detectTapGestures { onDismiss() } }
            .semantics {
                paneTitle = pane
                isTraversalGroup = true
                dismiss(close) { onDismiss(); true }
            }
            .testTag(tag),
    ) { measurables, constraints ->
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        val rowW = bounds.width.roundToInt().coerceIn(0, w)
        val lifted = measurables[0].measure(Constraints(minWidth = rowW, maxWidth = rowW, maxHeight = (h / 2).coerceAtLeast(0)))
        val menuW = min(MenuWidth.roundToPx(), w).coerceAtLeast(0)
        val menu = measurables[1].measure(Constraints(minWidth = menuW, maxWidth = menuW, maxHeight = h))
        layout(w, h) {
            // \u90a3\u4e00\u884c\u7684\u4f4d\u7f6e\u662f\u7a97\u53e3\u5750\u6807;\u8fd9\u4e00\u5c42\u4e0d\u4e00\u5b9a\u4ece\u7a97\u53e3\u5de6\u4e0a\u89d2\u5f00\u59cb(\u6ca1\u6709\u94fa\u5230\u7cfb\u7edf\u680f\u5e95\u4e0b\u65f6)
            val origin = coordinates?.positionInWindow() ?: Offset.Zero
            val top = max(0f, insets.getTop(this@Layout) - origin.y)
            val bottom = min(h.toFloat(), view.rootView.height - insets.getBottom(this@Layout) - origin.y)
            val at = placeMenu(bounds.top - origin.y, lifted.height.toFloat(), menu.height.toFloat(), MenuGap.toPx(), top, bottom)
            val x = (bounds.left - origin.x).roundToInt()
            val menuX = (if (alignEnd) x + rowW - menuW else x).coerceIn(0, max(0, w - menuW))
            lifted.placeWithLayer(x, at.rowTop.roundToInt()) {
                scaleX = 1f + LiftScale * progress()
                scaleY = scaleX
            }
            menu.placeWithLayer(menuX, at.menuTop.roundToInt()) {
                val p = progress()
                alpha = p
                scaleX = 0.92f + 0.08f * p
                scaleY = scaleX
                transformOrigin = TransformOrigin(if (alignEnd) 1f else 0f, if (at.above) 1f else 0f)
            }
        }
    }
}

/** \u62ac\u8d77\u7684\u90a3\u4e00\u884c:\u548c\u4fa7\u680f\u91cc\u90a3\u4e00\u884c\u4e00\u6837\u7684\u5185\u5bb9,\u6362\u6210\u767d\u5e95\u5706\u89d2\u3001\u5e26\u9634\u5f71\u3002 */
@Composable
private fun LiftedRow(item: DrawerConversation) {
    val c = OrbitTheme.colors
    Box(
        Modifier
            .floatShadow(c, NavShape)
            .background(c.surface, NavShape)
            .clip(NavShape)
            .padding(horizontal = 12.dp, vertical = 9.dp),
    ) {
        ConversationRowContent(item)
    }
}

@Composable
private fun MenuCard(content: @Composable () -> Unit) {
    val c = OrbitTheme.colors
    Column(
        Modifier.floatShadow(c, OrbitShapes.Card).clip(OrbitShapes.Card)
            .background(c.surface)
            .border(0.5.dp, c.edge, OrbitShapes.Card)
            .semantics { popup() },
    ) { content() }
}

@Composable
private fun MenuItem(text: String, icon: ImageVector, tag: String, color: Color, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .testTag(tag)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, Modifier.weight(1f), style = OrbitType.Body, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Icon(icon, null, Modifier.padding(start = 12.dp).size(OrbitSize.Icon), tint = color)
    }
}

@Composable
private fun MenuDivider(color: Color) {
    Box(Modifier.fillMaxWidth().height(0.5.dp).background(color))
}

/** \u83dc\u5355\u51fa\u73b0\u65f6\u540e\u9762\u90a3\u5c42\u5185\u5bb9\u6a21\u7cca\u5230\u591a\u5c11(\u5b89\u5353 12 \u8d77)\u3002 */
internal val MenuBlur = 14.dp
private val MenuWidth = 220.dp
private val MenuGap = 8.dp
private const val LiftScale = 0.03f
