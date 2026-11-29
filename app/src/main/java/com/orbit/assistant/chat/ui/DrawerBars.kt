package com.orbit.assistant.chat.ui


import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.ui.components.DirectionalIcon
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.material3.TextButton
import com.orbit.assistant.chat.DeleteBatch
import com.orbit.assistant.i18n.trPlural
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitSize
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import com.orbit.assistant.about.ui.UpdateDot

/** \u4fa7\u680f\u9876\u4e0a\u7684\u5c0f\u6309\u94ae:\u5e73\u65f6\u7684\u300c\u591a\u9009\u300d\u548c\u591a\u9009\u4e2d\u7684\u300c\u53d6\u6d88\u300d\u3002 */
@Composable
internal fun HeaderAction(text: String, tag: String, color: Color, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.testTag(tag), contentPadding = PaddingValues(horizontal = 10.dp)) {
        Text(text, style = OrbitType.Label, color = color)
    }
}

/** \u5f52\u6863\u89c6\u56fe\u9876\u4e0a\u7684\u4e00\u884c:\u8fd4\u56de\u666e\u901a\u4fa7\u680f,\u53f3\u8fb9\u5199\u7740\u6536\u8d77\u6765\u4e86\u51e0\u6761\u3002 */
@Composable
internal fun ArchiveHeader(count: Int, onBack: () -> Unit) {
    val c = OrbitTheme.colors
    Row(
        Modifier.fillMaxWidth().clip(NavShape).clickable(role = Role.Button, onClick = onBack)
            .padding(start = 12.dp, end = 20.dp, top = 8.dp, bottom = 4.dp)
            .testTag("drawer-archive-back"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(OrbitIcons.Back, null, Modifier.size(16.dp), tint = c.ink2)
        Text(stringResource(R.string.drawer_archived), Modifier.weight(1f), style = SectionText, color = c.ink3)
        if (count > 0) {
            Text(stringResource(R.string.drawer_archived_count, count), style = OrbitType.Hint, color = c.ink3, maxLines = 1, softWrap = false)
        }
    }
}

/** \u5f52\u6863\u89c6\u56fe\u91cc\u4e00\u6761\u90fd\u6ca1\u6709\u3002 */
@Composable
internal fun ArchiveEmpty() {
    Text(
        stringResource(R.string.drawer_archive_empty),
        Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 22.dp, bottom = 16.dp),
        style = OrbitType.Body, color = OrbitTheme.colors.ink3, textAlign = TextAlign.Center,
    )
}

/** \u4fa7\u680f\u5e95\u90e8\u7684\u300c\u5df2\u5f52\u6863\u300d\u5165\u53e3:\u8fdb\u53bb\u770b\u6536\u8d77\u6765\u7684\u5bf9\u8bdd\u3002 */
@Composable
internal fun ArchiveEntry(count: Int, onClick: () -> Unit) {
    val c = OrbitTheme.colors
    Row(
        Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 6.dp)
            .clip(NavShape).clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag("drawer-archive"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(OrbitIcons.Archive, null, Modifier.size(16.dp), tint = c.ink3)
        Text(stringResource(R.string.drawer_archived), Modifier.weight(1f), style = OrbitType.Body, color = c.ink2, maxLines = 1)
        Text("$count", Modifier.testTag("drawer-archive-count"), style = OrbitType.Hint, color = c.ink3, maxLines = 1, softWrap = false)
        DirectionalIcon(OrbitIcons.Chevron, null, Modifier.size(10.dp), tint = c.ink3)
    }
}

/** \u591a\u9009\u65f6\u7684\u5e95\u90e8\u64cd\u4f5c\u6761:\u5df2\u9009\u51e0\u6761\u3001\u5168\u9009 / \u53d6\u6d88\u5168\u9009\u3001\u5220\u9664;\u666e\u901a\u4fa7\u680f\u591a\u4e00\u4e2a\u300c\u5f52\u6863\u300d,\u5f52\u6863\u89c6\u56fe\u91cc\u6362\u6210\u300c\u53d6\u6d88\u5f52\u6863\u300d\u3002 */
@Composable
internal fun SelectBar(
    selectedCount: Int, allSelected: Boolean, onSelectAll: () -> Unit,
    archived: Boolean, onArchive: () -> Unit, onUnarchive: () -> Unit, onDelete: () -> Unit,
) {
    val c = OrbitTheme.colors
    Row(
        Modifier.fillMaxWidth().drawBehind { drawLine(c.hair, Offset(0f, 0f), Offset(size.width, 0f), 0.5.dp.toPx()) }
            .padding(start = 20.dp, end = 8.dp, top = 2.dp, bottom = 2.dp).testTag("drawer-select-bar"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            tr(R.string.drawer_selected_count, selectedCount), Modifier.weight(1f),
            style = OrbitType.Label, color = c.ink2, maxLines = 1, softWrap = false,
        )
        TextButton(onClick = onSelectAll, modifier = Modifier.testTag("drawer-select-all")) {
            Text(stringResource(if (allSelected) R.string.drawer_select_none else R.string.drawer_select_all), style = OrbitType.Label, color = c.accent)
        }
        if (archived) {
            TextButton(onClick = onUnarchive, enabled = selectedCount > 0, modifier = Modifier.testTag("drawer-unarchive-selected")) {
                Text(stringResource(R.string.drawer_unarchive), style = OrbitType.Label, color = if (selectedCount > 0) c.accent else c.ink3)
            }
        } else {
            TextButton(onClick = onArchive, enabled = selectedCount > 0, modifier = Modifier.testTag("drawer-archive-selected")) {
                Text(stringResource(R.string.drawer_archive), style = OrbitType.Label, color = if (selectedCount > 0) c.accent else c.ink3)
            }
        }
        TextButton(onClick = onDelete, enabled = selectedCount > 0, modifier = Modifier.testTag("drawer-delete-selected")) {
            Text(stringResource(R.string.confirm_delete), style = OrbitType.Label, color = if (selectedCount > 0) c.bad else c.ink3)
        }
    }
}

/** \u6279\u91cf\u5f52\u6863\u7684\u7ed3\u679c:\u5f52\u6863\u4e86\u51e0\u4e2a;\u6709\u56e0\u4e3a\u5728\u8dd1\u4efb\u52a1\u6216\u662f\u5f53\u524d\u5bf9\u8bdd\u6ca1\u52a8\u7684,\u7167\u5b9e\u8bf4\u51e0\u4e2a\u6ca1\u5f52\u6863\u3002 */
@Composable
internal fun ArchiveStatusBar(batch: ArchiveBatch) {
    val c = OrbitTheme.colors
    val text = when {
        batch.archived <= 0 -> trPlural(R.plurals.drawer_archive_many_skipped, batch.skipped, batch.skipped)
        batch.skipped <= 0 -> trPlural(R.plurals.drawer_archive_many_done, batch.archived, batch.archived)
        else -> trPlural(R.plurals.drawer_archive_many_done, batch.archived, batch.archived) + " · " +
            trPlural(R.plurals.drawer_archive_many_skipped, batch.skipped, batch.skipped)
    }
    Row(
        Modifier.fillMaxWidth().drawBehind { drawLine(c.hair, Offset(0f, 0f), Offset(size.width, 0f), 0.5.dp.toPx()) }
            .padding(horizontal = 20.dp, vertical = 10.dp).testTag("drawer-archive-status"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(OrbitIcons.Archive, null, Modifier.size(14.dp), tint = if (batch.archived > 0) c.ok else c.ink3)
        Text(text, style = OrbitType.Hint, color = c.ink2, maxLines = 2)
    }
}

/** \u521a\u5f52\u6863\u4e00\u6761:\u5e95\u90e8\u5199\u6e05\u6536\u8d77\u4e86\u54ea\u4e2a\u5bf9\u8bdd,\u51e0\u79d2\u5185\u53ef\u4ee5\u64a4\u9500\u3002 */
@Composable
internal fun ArchiveUndoBar(undo: ArchiveUndo, onUndo: () -> Unit) {
    val c = OrbitTheme.colors
    Row(
        Modifier.fillMaxWidth().drawBehind { drawLine(c.hair, Offset(0f, 0f), Offset(size.width, 0f), 0.5.dp.toPx()) }
            .padding(start = 20.dp, end = 8.dp, top = 2.dp, bottom = 2.dp).testTag("drawer-archive-undo"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(OrbitIcons.Archive, null, Modifier.size(14.dp), tint = c.ink3)
        Text(
            tr(R.string.drawer_archive_done, undo.title), Modifier.weight(1f),
            style = OrbitType.Hint, color = c.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        TextButton(onClick = onUndo, modifier = Modifier.testTag("drawer-archive-undo-action")) {
            Text(stringResource(R.string.undo), style = OrbitType.Label, color = c.accent)
        }
    }
}

/** \u6279\u91cf\u5220\u9664\u7684\u8fdb\u5ea6\u548c\u7ed3\u679c:\u5220\u7684\u65f6\u5019\u662f\u300c\u6b63\u5728\u5220\u9664 N \u4e2a\u5bf9\u8bdd…\u300d,\u5220\u5b8c\u5199\u6210\u529f\u51e0\u6761\u3001\u5931\u8d25\u51e0\u6761\u3002 */
@Composable
internal fun DeleteStatusBar(batch: DeleteBatch) {
    val c = OrbitTheme.colors
    val deleted = batch.done - batch.failed
    val text = when {
        !batch.finished -> trPlural(R.plurals.drawer_delete_progress, batch.total, batch.total)
        batch.failed == 0 -> trPlural(R.plurals.drawer_delete_done, deleted, deleted)
        else -> trPlural(R.plurals.drawer_delete_partial, deleted, deleted, batch.failed)
    }
    Row(
        Modifier.fillMaxWidth().drawBehind { drawLine(c.hair, Offset(0f, 0f), Offset(size.width, 0f), 0.5.dp.toPx()) }
            .padding(horizontal = 20.dp, vertical = 10.dp).testTag("drawer-delete-status"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (batch.finished) {
            Icon(
                if (batch.failed == 0) OrbitIcons.Check else OrbitIcons.Exclaim, null, Modifier.size(14.dp),
                tint = if (batch.failed == 0) c.ok else c.bad,
            )
        }
        Text(text, style = OrbitType.Hint, color = c.ink2, maxLines = 2)
    }
}

@Composable
internal fun NavEntry(
    icon: ImageVector, text: String, modifier: Modifier = Modifier.fillMaxWidth(),
    enabled: Boolean = true, dot: Boolean = false, onClick: () -> Unit,
) {
    val c = OrbitTheme.colors
    Row(
        modifier.height(46.dp).clip(NavShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .alpha(if (enabled) 1f else 0.4f)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(icon, null, Modifier.size(OrbitSize.Icon), tint = c.ink2)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(text, style = OrbitType.Body, color = c.ink, maxLines = 1, softWrap = false)
            if (dot) UpdateDot()
        }
    }
}

/** \u4fa7\u680f\u641c\u7d22\u6846\u53f3\u8fb9\u7684\u65b0\u5bf9\u8bdd\u6309\u94ae:\u4e2d\u6027\u5706\u5e95 + \u6df1\u8272\u52a0\u53f7,\u548c\u9876\u680f ✚ \u4e00\u4e2a\u6837\u5b50\u3002 */
@Composable
internal fun NewConversationButton(enabled: Boolean, onClick: () -> Unit) {
    val c = OrbitTheme.colors
    Box(
        Modifier.size(38.dp).clip(CircleShape).background(c.fill)
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = stringResource(R.string.chat_new), onClick = onClick)
            .alpha(if (enabled) 1f else 0.4f),
        contentAlignment = Alignment.Center,
    ) {
        Icon(OrbitIcons.New, stringResource(R.string.chat_new), Modifier.size(18.dp), tint = c.ink)
    }
}

/** \u300c\u8fdb\u884c\u4e2d\u300d\u7684\u6bb5\u6807\u9898,\u53f3\u8fb9\u4e00\u4e2a\u300c\u540e\u53f0\u5c4f ›\u300d\u8fdb\u540e\u53f0\u5c4f\u9875(\u53ea\u6709\u6709\u4efb\u52a1\u5728\u8dd1\u65f6\u624d\u6709\u8fd9\u4e00\u6bb5)\u3002 */
@Composable
internal fun RunningLabel(onScreens: () -> Unit) {
    val c = OrbitTheme.colors
    Row(Modifier.fillMaxWidth().padding(end = 12.dp), verticalAlignment = Alignment.Bottom) {
        Box(Modifier.weight(1f)) { SectionLabel(stringResource(R.string.drawer_running)) }
        Row(
            Modifier.clip(NavShape).clickable(role = Role.Button, onClick = onScreens)
                .padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = 4.dp).testTag("drawer-screens"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(OrbitIcons.Screens, null, Modifier.size(14.dp), tint = c.ink3)
            Text(stringResource(R.string.drawer_screens), style = OrbitType.Hint, color = c.ink2)
            DirectionalIcon(OrbitIcons.Chevron, null, Modifier.size(10.dp), tint = c.ink3)
        }
    }
}

@Composable
internal fun SectionLabel(text: String) {
    Text(
        text, Modifier.padding(start = 24.dp, end = 24.dp, top = 14.dp, bottom = 6.dp),
        style = SectionText, color = OrbitTheme.colors.ink3,
    )
}
