package com.orbit.assistant.files.ui

import android.text.format.DateFormat as AndroidDateFormat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.orbit.assistant.R
import com.orbit.assistant.ui.components.*
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import com.orbit.assistant.ui.theme.OrbitRadius
import com.orbit.assistant.ui.theme.OrbitShapes
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import com.orbit.assistant.chat.ui.sourceLabel
import com.orbit.assistant.memory.ui.Row

internal val LibraryTitleStyle = OrbitType.LargeTitle.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.4).sp)

/** \u6587\u4ef6\u5e93\u9876\u680f:\u548c\u5176\u5b83\u9875\u9762\u4e00\u6837,\u5de6\u8fb9\u8fd4\u56de\u3001\u6807\u9898\u5c45\u4e2d\u3001\u53f3\u8fb9\u300c\u591a\u9009\u300d\u3002 */
@Composable
internal fun LibraryTopBar(canSelect: Boolean, working: Boolean, onBack: () -> Unit, onSelect: () -> Unit) {
    val c = OrbitTheme.colors
    val enabled = canSelect && !working
    Box(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).height(60.dp)) {
        Text(
            stringResource(R.string.file_library_title), Modifier.align(Alignment.Center).padding(horizontal = 92.dp),
            style = OrbitType.Title, color = c.ink, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Row(
            Modifier.fillMaxSize().padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            BarIconButton(OrbitIcons.Back, stringResource(R.string.back), onBack)
            TextButton(
                onClick = onSelect, enabled = enabled,
                contentPadding = PaddingValues(horizontal = 12.dp),
                modifier = Modifier.testTag("file-library-select"),
            ) {
                Text(stringResource(R.string.file_library_select), style = OrbitType.Body, color = if (enabled) c.ink else c.ink3)
            }
        }
    }
}

/** \u591a\u9009\u9876\u680f:\u5de6\u8fb9\u53d6\u6d88\u3001\u4e2d\u95f4\u5df2\u9009\u6570\u91cf\u3001\u53f3\u8fb9\u5168\u9009 / \u53d6\u6d88\u5168\u9009\u3002 */
@Composable
internal fun LibrarySelectionTopBar(
    count: Int,
    allSelected: Boolean,
    canSelectAll: Boolean,
    working: Boolean,
    onCancel: () -> Unit,
    onSelectAll: () -> Unit,
) {
    val c = OrbitTheme.colors
    Box(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).height(60.dp)) {
        Text(
            if (count == 0) stringResource(R.string.file_library_select_title) else stringResource(R.string.file_library_selected_count, count),
            Modifier.align(Alignment.Center).padding(horizontal = 92.dp).testTag("file-library-selected-count"),
            style = OrbitType.Title, color = c.ink, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Row(
            Modifier.fillMaxSize().padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            TextButton(
                onClick = onCancel, enabled = !working,
                contentPadding = PaddingValues(horizontal = 12.dp),
                modifier = Modifier.testTag("file-library-select-cancel"),
            ) {
                Text(stringResource(R.string.cancel), style = OrbitType.Body, color = if (working) c.ink3 else c.accent)
            }
            TextButton(
                onClick = onSelectAll, enabled = !working && canSelectAll,
                contentPadding = PaddingValues(horizontal = 12.dp),
                modifier = Modifier.testTag("file-library-select-all"),
            ) {
                Text(
                    stringResource(if (allSelected) R.string.file_library_select_none else R.string.file_library_select_all),
                    style = OrbitType.Body, color = if (working || !canSelectAll) c.ink3 else c.accent, maxLines = 1,
                )
            }
        }
    }
}

/** \u7b5b\u9009\u80f6\u56ca:\u63cf\u8fb9\u5706\u89d2\u3001\u5185\u5bb9\u5bbd\u5ea6;\u5c55\u5f00\u65f6\u6d6e\u51fa\u4e00\u5f20\u5706\u89d2\u83dc\u5355,\u9009\u4e2d\u9879\u7528\u5f3a\u8c03\u8272\u548c\u52fe\u6807\u51fa\u3002 */
@Composable
internal fun LibraryFilterPill(
    label: String,
    active: Boolean,
    expanded: Boolean,
    onToggle: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = OrbitTheme.colors
    val shape = RoundedCornerShape(OrbitRadius.Bubble)
    Box(modifier) {
        Row(
            Modifier.heightIn(min = 40.dp).clip(shape)
                // \u4e0d\u63cf\u8fb9:\u9009\u4e2d(\u6216\u5c55\u5f00)\u65f6\u5e95\u8272\u52a0\u6df1\u4e00\u7ea7,\u5176\u4f59\u662f\u767d\u5e95
                .background(if (active || expanded) (if (c.isDark) c.ink.copy(alpha = 0.2f) else c.greySoft) else c.surface)
                .clickable(role = Role.Button, onClick = onToggle)
                .padding(start = 14.dp, end = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                label, Modifier.weight(1f, fill = false),
                style = if (active) OrbitType.Caption.copy(fontWeight = FontWeight.Medium) else OrbitType.Caption, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Icon(OrbitIcons.Chevron, null, Modifier.size(13.dp).rotate(90f), tint = if (active) c.ink else c.ink3)
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = onDismiss,
            offset = DpOffset(0.dp, 6.dp),
            shape = OrbitShapes.Card,
            containerColor = c.surface,
            tonalElevation = 0.dp,
            shadowElevation = 10.dp,
            border = BorderStroke(0.5.dp, c.edge),
        ) {
            Column(Modifier.padding(6.dp).widthIn(min = 200.dp, max = 280.dp), content = content)
        }
    }
}

/** \u7b5b\u9009\u83dc\u5355\u91cc\u7684\u4e00\u884c:\u9009\u4e2d\u65f6\u6d45\u5f3a\u8c03\u5e95\u3001\u6587\u5b57\u5f3a\u8c03\u8272\u3001\u53f3\u7aef\u4e00\u4e2a\u52fe\u3002 */
@Composable
internal fun FilterMenuItem(label: String, selected: Boolean, onClick: () -> Unit) {
    val c = OrbitTheme.colors
    Row(
        Modifier.fillMaxWidth().clip(OrbitShapes.Chip)
            .background(if (selected) c.accentSoft else Color.Transparent)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            label, Modifier.weight(1f), style = OrbitType.Body,
            color = if (selected) c.accent else c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        if (selected) Icon(OrbitIcons.Check, null, Modifier.size(16.dp), tint = c.accent)
        else Spacer(Modifier.size(16.dp))
    }
}

@Composable
internal fun LibraryDayHeader(label: String) {
    Text(
        label, Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 13.dp, bottom = 5.dp),
        style = OrbitType.Label, color = OrbitTheme.colors.ink3,
    )
}

/** \u65e5\u671f\u5206\u7ec4\u6807\u9898,\u6309\u7cfb\u7edf\u8bed\u8a00\u663e\u793a\u6708\u65e5\u3002 */
@Composable
internal fun dayLabel(at: Long?): String {
    if (at == null) return stringResource(R.string.file_library_unknown_time)
    val locale = Locale.getDefault()
    val formatter = remember(locale) {
        DateTimeFormatter.ofPattern(AndroidDateFormat.getBestDateTimePattern(locale, "MMMd"), locale)
    }
    return formatter.format(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()))
}

/**
 * \u6587\u4ef6\u884c:\u5de6\u8fb9\u7c7b\u578b\u5757(\u591a\u9009\u65f6\u6362\u6210\u52fe\u9009\u6846),\u4e2d\u95f4\u540d\u79f0\u3001\u7c7b\u578b/\u5927\u5c0f/\u6765\u6e90\u3001\u4f1a\u8bdd,
 * \u53f3\u8fb9\u300c…\u300d\u66f4\u591a\u64cd\u4f5c(\u591a\u9009\u65f6\u662f\u300c\u9884\u89c8\u300d)\u3002\u957f\u6309\u8fdb\u5165\u591a\u9009\u3002
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LibraryFileRow(
    item: LibraryRow,
    available: Boolean?,
    selected: Boolean,
    selecting: Boolean,
    working: Boolean,
    conversationLabel: String,
    /** \u8fd9\u4e2a\u6587\u4ef6\u81f3\u5c11\u6709\u4e00\u4e2a\u6765\u6e90\u5bf9\u8bdd\u5df2\u7ecf\u5f52\u6863:\u4f1a\u8bdd\u540d\u65c1\u8fb9\u6807\u51fa\u6765\u3002 */
    fromArchived: Boolean,
    sourceLabel: String,
    divider: Boolean,
    onOpen: () -> Unit,
    onLongPress: () -> Unit,
    onToggle: () -> Unit,
    onMore: () -> Unit,
) {
    val c = OrbitTheme.colors
    val shape = OrbitShapes.Chip
    Column(Modifier.fillMaxWidth()) {
        if (divider && !selected) {
            Box(Modifier.fillMaxWidth().padding(start = 70.dp, end = 4.dp).height(0.5.dp).background(c.hair))
        }
        Row(
            Modifier.fillMaxWidth().clip(shape)
                .then(if (selected) Modifier.background(c.accentSoft) else Modifier)
                .then(
                    if (selecting) Modifier.toggleable(
                        value = selected, enabled = !working, role = Role.Checkbox, onValueChange = { onToggle() },
                    ) else Modifier.combinedClickable(
                        enabled = !working, onClick = onOpen, onLongClick = onLongPress,
                    )
                )
                .testTag("file-library-row")
                .padding(start = 10.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selecting) {
                Box(Modifier.size(width = 48.dp, height = 54.dp), contentAlignment = Alignment.Center) {
                    Checkbox(
                        checked = selected,
                        onCheckedChange = null,
                        modifier = Modifier.size(23.dp).testTag("file-library-check"),
                        colors = CheckboxDefaults.colors(
                            checkedColor = c.accent,
                            uncheckedColor = c.ink3,
                            checkmarkColor = c.onAccent,
                        ),
                    )
                }
            } else {
                FileTypeTile(item.name)
            }
            Column(Modifier.weight(1f).padding(start = 12.dp, end = 4.dp)) {
                Text(item.name, style = OrbitType.BodyStrong, color = c.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    listOfNotNull(
                        fileBadge(item.name).second,
                        item.size.takeIf { it.isNotBlank() },
                        sourceLabel,
                        if (available == false) stringResource(R.string.file_library_missing) else null,
                    ).joinToString(" · "),
                    Modifier.padding(top = 3.dp),
                    style = OrbitType.Hint, color = if (available == false) c.bad else c.ink3,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                if (conversationLabel.isNotBlank()) {
                    Row(
                        Modifier.padding(top = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text(
                            conversationLabel, Modifier.weight(1f, fill = false),
                            style = OrbitType.Hint, color = c.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        if (fromArchived) ArchivedTag()
                    }
                }
            }
            if (selecting) {
                Box(
                    Modifier.width(56.dp).height(48.dp).clip(OrbitShapes.Tile).clickable(enabled = !working, onClick = onOpen),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(stringResource(R.string.file_library_preview), style = OrbitType.Label, color = c.accent)
                }
            } else {
                Box(
                    Modifier.width(56.dp).height(48.dp).clip(OrbitShapes.Tile).clickable(enabled = !working, onClick = onMore),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(OrbitIcons.More, stringResource(R.string.more), Modifier.size(20.dp), tint = c.ink3)
                }
            }
            Spacer(Modifier.width(4.dp))
        }
    }
}

/** \u6587\u4ef6\u6765\u81ea\u5df2\u5f52\u6863\u7684\u5bf9\u8bdd:\u4f1a\u8bdd\u540d\u65c1\u8fb9\u7684\u5c0f\u6807\u7b7e,\u548c\u4fa7\u680f\u91cc\u7684\u5f52\u6863\u56fe\u6807\u4e00\u4e2a\u610f\u601d\u3002 */
@Composable
private fun ArchivedTag() {
    val c = OrbitTheme.colors
    Row(
        Modifier.clip(RoundedCornerShape(OrbitRadius.BubbleTail)).background(c.accentSoft).padding(horizontal = 5.dp, vertical = 1.dp)
            .testTag("file-library-archived"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(OrbitIcons.Archive, null, Modifier.size(10.dp), tint = c.ink3)
        Text(stringResource(R.string.drawer_archived), style = OrbitType.Hint, color = c.ink3, maxLines = 1)
    }
}

/** \u6587\u4ef6\u7c7b\u578b\u5757:\u4e0a\u9762\u4e00\u4e2a\u56fe\u5f62,\u4e0b\u9762\u6269\u5c55\u540d\u3002 */
@Composable
internal fun FileTypeTile(name: String) {
    val c = OrbitTheme.colors
    val (icon, label) = fileBadge(name)
    Column(
        Modifier.size(width = 48.dp, height = 54.dp).clip(OrbitShapes.Chip).background(c.fill),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint = c.ink2)
        Text(
            label, Modifier.padding(top = 2.dp),
            style = OrbitType.Micro.copy(fontWeight = FontWeight.Medium, letterSpacing = 0.6.sp),
            color = c.ink2, maxLines = 1,
        )
    }
}

/** \u6587\u4ef6\u5757\u7684\u56fe\u5f62\u548c\u6269\u5c55\u540d;\u56fe\u7247\u3001\u4ee3\u7801\u3001\u6587\u6863\u5404\u4e00\u79cd\u56fe\u5f62\u3002 */
internal fun fileBadge(name: String): Pair<ImageVector, String> {
    val ext = name.substringAfterLast('.', "").uppercase(Locale.ROOT)
    val icon = if (LibraryFileType.of(name) == LibraryFileType.Image) OrbitIcons.Photo else when (ext) {
        "HTML", "HTM", "CSS", "JS", "JSX", "TS", "TSX", "JSON", "KT", "KTS", "JAVA", "PY", "SH",
        "XML", "YAML", "YML", "TOML", "GO", "RS", "RB", "C", "CPP", "H" -> OrbitIcons.Code
        else -> OrbitIcons.Doc
    }
    return icon to ext.take(4).ifBlank { "FILE" }
}

/** \u591a\u9009\u5e95\u90e8\u64cd\u4f5c\u6761:\u6b21\u6309\u94ae\u5206\u4eab,\u4e3b\u6309\u94ae\u628a\u6240\u9009\u52a0\u5165\u5f85\u53d1\u680f;\u8fdb\u884c\u4e2d\u663e\u793a\u8fdb\u5ea6\u3002 */
@Composable
internal fun LibraryBatchBar(
    count: Int,
    working: Boolean,
    sharing: Boolean,
    done: Int,
    total: Int,
    onShare: () -> Unit,
    onAdd: () -> Unit,
) {
    val c = OrbitTheme.colors
    val enabled = count > 0 && !working
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(0.5.dp).background(c.hair))
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 10.dp)
                .testTag("file-library-select-bar"),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier.height(48.dp).clip(OrbitShapes.Button).background(c.fill)
                    .clickable(enabled = enabled, role = Role.Button, onClick = onShare)
                    .testTag("file-library-share-selected")
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Icon(OrbitIcons.Share, null, Modifier.size(18.dp), tint = if (enabled) c.ink else c.ink3)
                Text(
                    stringResource(R.string.file_library_share), style = OrbitType.BodyStrong,
                    color = if (enabled) c.ink else c.ink3,
                )
            }
            Row(
                Modifier.weight(1f).height(48.dp).clip(OrbitShapes.Button)
                    .background(if (enabled) c.accent else c.accent.copy(alpha = 0.35f))
                    .clickable(enabled = enabled, role = Role.Button, onClick = onAdd)
                    .testTag("file-library-add-selected")
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                if (working) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = c.onAccent)
                    Text(
                        stringResource(if (sharing) R.string.file_library_sharing else R.string.file_library_adding, done, total),
                        Modifier.padding(start = 8.dp),
                        style = OrbitType.Label, color = c.onAccent, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                } else {
                    Icon(
                        OrbitIcons.ListPlus, null, Modifier.size(18.dp),
                        tint = if (enabled) c.onAccent else c.onAccent.copy(alpha = 0.6f),
                    )
                    Text(
                        if (count > 0) stringResource(R.string.file_library_add_selected, count) else stringResource(R.string.file_library_add),
                        Modifier.padding(start = 7.dp),
                        style = OrbitType.BodyStrong,
                        color = if (enabled) c.onAccent else c.onAccent.copy(alpha = 0.6f),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
