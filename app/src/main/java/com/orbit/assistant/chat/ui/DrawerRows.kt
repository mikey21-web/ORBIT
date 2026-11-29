package com.orbit.assistant.chat.ui


import com.orbit.assistant.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.ExperimentalFoundationApi
import com.orbit.assistant.ui.components.OrbitDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import com.orbit.assistant.chat.DeleteImpact
import com.orbit.assistant.i18n.trPlural
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon

import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.orbit.assistant.ui.components.KeyboardDismissArea
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.toSize
import com.orbit.assistant.ui.components.keepsKeyboard
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import com.orbit.assistant.ui.components.OrbitTextField
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitRadius
import com.orbit.assistant.browser.ui.PageAskCopy
import com.orbit.assistant.ui.Route

/**
 * \u4e00\u6761\u5bf9\u8bdd:\u70b9\u5f00\u5b83;\u957f\u6309(\u5e26\u4e00\u4e0b\u632f\u52a8)\u5728\u539f\u5730\u5f39\u51fa\u5b83\u7684\u64cd\u4f5c\u83dc\u5355(\u7f6e\u9876\u3001\u6539\u540d\u3001\u5220\u9664)\u3002\u6362\u4e0d\u4e86\u5bf9\u8bdd\u65f6(\u4efb\u52a1\u8fdb\u884c\u4e2d\u3001\u6ca1\u5f00\u5e76\u884c)\u70b9\u4e0d\u5f00,\u957f\u6309\u7167\u6837\u80fd\u7528\u3002
 * \u8fd8\u6ca1\u5b58\u8fdb\u5bf9\u8bdd\u5217\u8868\u7684(\u6ca1\u6709\u7f16\u53f7)\u6ca1\u4e1c\u897f\u53ef\u6539,\u4e0d\u54cd\u5e94\u957f\u6309\u3002\u7f6e\u9876\u4e86\u7684\u6807\u9898\u524d\u6709\u4e2a\u5c0f\u56fe\u9489\u3002
 * \u591a\u9009\u6a21\u5f0f([selecting])\u4e0b\u70b9\u4e00\u884c\u662f\u52fe\u9009/\u53d6\u6d88,\u5de6\u8fb9\u51fa\u73b0\u52fe\u9009\u6846;\u6ca1\u5b58\u8fc7\u7684\u8349\u7a3f\u4e0d\u53c2\u4e0e\u3002
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun ConversationEntry(
    item: DrawerConversation,
    onOpen: (DrawerConversation) -> Unit,
    onActions: (DrawerConversation, Rect) -> Unit,
    /** \u641c\u7d22\u7ed3\u679c\u91cc\u9ad8\u4eae\u7684\u5173\u952e\u8bcd;\u666e\u901a\u5217\u8868\u4e3a\u7a7a\u3002 */
    terms: List<String> = emptyList(),
    selecting: Boolean = false,
    selected: Boolean = false,
    onToggleSelect: (DrawerConversation) -> Unit = {},
    /** \u6807\u9898\u524d\u663e\u4e0d\u663e\u793a\u5f52\u6863\u5c0f\u56fe\u6807;\u5f52\u6863\u89c6\u56fe\u91cc\u6bcf\u4e00\u884c\u90fd\u662f\u5f52\u6863\u7684,\u4e0d\u7528\u518d\u6807\u3002 */
    showArchivedMark: Boolean = true,
    /** \u975e\u9879\u76ee\u5206\u7ec4\u5217\u8868(\u8fdb\u884c\u4e2d/\u641c\u7d22/\u5f52\u6863)\u91cc\u628a\u6240\u5c5e\u9879\u76ee\u7528\u5c0f\u6587\u4ef6\u5939\u6807\u51fa\u6765\u3002 */
    showProjectMark: Boolean = false,
) {
    val c = OrbitTheme.colors
    val deletable = item.id != null
    val selectable = selecting && deletable
    val haptic = LocalHapticFeedback.current
    // \u8fd9\u4e00\u884c\u5728\u7a97\u53e3\u91cc\u7684\u4f4d\u7f6e\u548c\u5927\u5c0f(\u4e0d\u88c1\u6389\u6eda\u51fa\u5217\u8868\u7684\u90e8\u5206),\u83dc\u5355\u7167\u5b83\u6446\u51fa\u62ac\u8d77\u7684\u90a3\u4e00\u884c;\u53ea\u5728\u56de\u8c03\u91cc\u8bfb,\u4e0d\u5f15\u8d77\u91cd\u7ec4
    val bounds = remember { mutableStateOf(Rect.Zero) }
    val row: @Composable () -> Unit = {
        Column(
            Modifier.padding(horizontal = 12.dp).fillMaxWidth()
                .onGloballyPositioned { bounds.value = Rect(it.positionInWindow(), it.size.toSize()) }
                // \u4fa7\u6ed1\u65f6\u524d\u666f\u5fc5\u987b\u906e\u4f4f\u5f52\u6863\u5e95\u5c42\uff0c\u4e0d\u80fd\u8ba9\u6309\u94ae\u900f\u8fc7\u6807\u9898\u548c\u65f6\u95f4\u3002
                .background(c.bg, NavShape)
                // \u5f53\u524d\u5bf9\u8bdd\u94fa\u4e00\u5c42\u6d45\u7070,\u4e0d\u7528\u9634\u5f71\u5361\u7247
                .then(if (item.current) Modifier.background(c.fill, NavShape) else Modifier)
                .clip(NavShape)
                .then(
                    when {
                        selectable -> Modifier.toggleable(value = selected, role = Role.Checkbox, onValueChange = { onToggleSelect(item) })
                        // \u591a\u9009\u6a21\u5f0f\u91cc\u6ca1\u5b58\u8fc7\u7684\u8349\u7a3f\u4e0d\u54cd\u5e94,\u514d\u5f97\u70b9\u4e00\u4e0b\u9000\u51fa\u4fa7\u680f
                        selecting -> Modifier
                        deletable -> Modifier.combinedClickable(
                            onClickLabel = null,
                            onLongClickLabel = stringResource(R.string.drawer_actions),
                            // \u548c\u7cfb\u7edf\u91cc\u957f\u6309\u4e00\u6837\u632f\u4e00\u4e0b
                            onLongClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onActions(item, bounds.value) },
                            onClick = { if (item.enabled) onOpen(item) },
                        )
                        else -> Modifier.clickable(enabled = item.enabled, onClick = { onOpen(item) })
                    },
                )
                .testTag("conversation-row")
                .alpha(if (item.enabled || selectable) 1f else 0.45f)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (selectable) SelectMark(selected)
                Box(Modifier.weight(1f)) { ConversationRowContent(item, terms, showArchivedMark, showProjectMark) }
            }
        }
    }
    row()
}

/** \u591a\u9009\u6a21\u5f0f\u4e0b\u6bcf\u884c\u5de6\u8fb9\u7684\u52fe\u9009\u6846:\u6ca1\u9009\u662f\u7a7a\u5fc3\u5706,\u9009\u4e86\u662f\u5b9e\u5fc3\u5706\u52a0\u4e00\u4e2a\u767d\u52fe\u3002 */
@Composable
private fun SelectMark(selected: Boolean) {
    val c = OrbitTheme.colors
    Box(
        Modifier.size(20.dp).clip(CircleShape)
            .then(if (selected) Modifier.background(c.accent) else Modifier)
            .border(1.5.dp, if (selected) c.accent else c.edge, CircleShape)
            .testTag("conversation-check"),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) Icon(OrbitIcons.Check, null, Modifier.size(13.dp), tint = c.onAccent)
    }
}

/** \u4e00\u6761\u5bf9\u8bdd\u91cc\u9762\u7684\u4e1c\u897f:\u8fdb\u884c\u4e2d\u7684\u5c0f\u5706\u70b9\u3001\u56fe\u9489\u3001\u6807\u9898\u3001\u65f6\u95f4,\u6709\u526f\u6807\u9898\u65f6\u4e0b\u9762\u4e00\u884c\u3002\u4fa7\u680f\u91cc\u90a3\u4e00\u884c\u548c\u957f\u6309\u62ac\u8d77\u7684\u90a3\u4e00\u5f20\u90fd\u7528\u5b83\u3002 */
@Composable
internal fun ConversationRowContent(
    item: DrawerConversation,
    terms: List<String> = emptyList(),
    showArchivedMark: Boolean = true,
    showProjectMark: Boolean = false,
) {
    val c = OrbitTheme.colors
    val title = remember(item.title, terms, c.accent) { highlighted(item.title, terms, c.accent) }
    val showProjectName = showProjectMark && !item.projectName.isNullOrBlank()
    Column {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            if (item.running) Box(Modifier.size(7.dp).background(c.accent, CircleShape))
            if (item.pinned) Icon(OrbitIcons.Pin, stringResource(R.string.drawer_pinned_mark), Modifier.size(14.dp).testTag("conversation-pin"), tint = c.ink3)
            if (showProjectMark && item.projectId != null && !showProjectName) Icon(OrbitIcons.Folder, stringResource(R.string.chat_project_shared), Modifier.size(14.dp).testTag("conversation-project"), tint = c.ink3)
            if (item.branch) Icon(OrbitIcons.Route, stringResource(R.string.chat_branch_origin), Modifier.size(14.dp).testTag("conversation-branch"), tint = c.ink3)
            if (item.archived && showArchivedMark) Icon(OrbitIcons.Archive, stringResource(R.string.drawer_archived), Modifier.size(14.dp).testTag("conversation-archived"), tint = c.ink3)
            Text(title, Modifier.weight(1f, fill = item.site == null), style = if (item.current) ConversationTitleCurrent else ConversationTitle, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (item.site != null) {
                Text(
                    PageAskCopy.WEB, Modifier.background(c.accentSoft, RoundedCornerShape(OrbitRadius.BubbleTail)).padding(horizontal = 6.dp).testTag("conversation-web"),
                    style = ConversationTag, color = c.accent, maxLines = 1,
                )
                Box(Modifier.weight(1f))
            }
            if (item.time.isNotEmpty()) {
                Text(item.time, Modifier.padding(start = 5.dp).testTag("conversation-time"), style = ConversationTime, color = c.ink3, maxLines = 1, softWrap = false)
            }
        }
        val sub = item.subtitle.ifEmpty { item.site.orEmpty() }
        if (showProjectName || sub.isNotEmpty()) {
            Row(
                Modifier.padding(top = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (showProjectName) {
                    Icon(OrbitIcons.Folder, stringResource(R.string.chat_project_shared), Modifier.size(12.dp).testTag("conversation-project"), tint = c.ink2)
                    Text(
                        item.projectName!!,
                        Modifier.weight(1f, fill = false),
                        style = ConversationTime, color = c.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    if (sub.isNotEmpty()) Text("·", style = ConversationTime, color = c.ink3)
                }
                if (sub.isNotEmpty()) {
                    val styled = remember(sub, terms, c.accent) { highlighted(sub, terms, c.accent) }
                    Text(styled, Modifier.weight(1f, fill = !showProjectName), style = ConversationTime, color = c.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** \u7ed9\u5bf9\u8bdd\u6539\u540d:\u8f93\u5165\u6846\u91cc\u662f\u73b0\u5728\u7684\u6807\u9898(\u6574\u6bb5\u9009\u4e2d,\u76f4\u63a5\u6253\u5b57\u5c31\u66ff\u6362);\u7a7a\u7684\u5b58\u4e0d\u4e86,\u4e24\u5934\u7a7a\u767d\u53bb\u6389\u3002 */
@Composable
internal fun RenameConversationDialog(title: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var value by remember(title) { mutableStateOf(TextFieldValue(title, TextRange(0, title.length))) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val ok = value.text.isNotBlank()
    OrbitDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.drawer_rename_title)) },
        text = {
            KeyboardDismissArea {
                OrbitTextField(
                    value, { value = it }, Modifier.fillMaxWidth().focusRequester(focus).keepsKeyboard().testTag("rename-conversation-field"),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (ok) onSave(value.text.trim()) }),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(value.text.trim()) }, Modifier.testTag("confirm-rename-conversation"), enabled = ok) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/**
 * \u5220\u5bf9\u8bdd\u524d\u7684\u786e\u8ba4:\u5199\u660e\u5220\u7684\u662f\u54ea\u4e2a\u5bf9\u8bdd;\u6709\u4efb\u52a1\u5728\u8dd1\u4f1a\u505c\u6389,\u7ed1\u7740\u5b9a\u65f6\u4efb\u52a1\u5219\u5199\u660e\u8ba1\u5212\u4f1a\u4fdd\u7559\u3002
 * \u548c\u522b\u5904\u5220\u4e1c\u897f\u7684\u786e\u8ba4\u4e00\u6837:\u53f3\u8fb9\u7ea2\u5b57\u300c\u5220\u9664\u300d,\u5de6\u8fb9\u300c\u53d6\u6d88\u300d\u3002
 */
@Composable
internal fun DeleteConversationDialog(title: String, impact: DeleteImpact, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val body = listOfNotNull(
        stringResource(R.string.drawer_delete_body, title),
        if (impact.runningTask) stringResource(R.string.drawer_delete_running) else null,
        if (impact.schedules > 0) trPlural(R.plurals.drawer_delete_schedules, impact.schedules) else null,
    ).joinToString("\n")
    OrbitDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.drawer_delete_title)) },
        text = { Text(body, Modifier.testTag("delete-conversation-body")) },
        confirmButton = {
            TextButton(onClick = onConfirm, Modifier.testTag("confirm-delete-conversation")) {
                Text(stringResource(R.string.confirm_delete), color = OrbitTheme.colors.bad)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/**
 * \u6279\u91cf\u5220\u5bf9\u8bdd\u524d\u7684\u786e\u8ba4:\u5199\u660e\u5c06\u5220\u9664\u51e0\u4e2a\u5bf9\u8bdd;\u5176\u4e2d\u6709\u4efb\u52a1\u5728\u8dd1\u7684\u4f1a\u505c\u6389,\u7ed1\u7740\u5b9a\u65f6\u4efb\u52a1\u7684\u5199\u660e\u8ba1\u5212\u4f1a\u4fdd\u7559\u3002
 * \u548c\u5355\u6761\u5220\u9664\u7684\u786e\u8ba4\u4e00\u6837:\u53f3\u8fb9\u7ea2\u5b57\u300c\u5220\u9664\u300d,\u5de6\u8fb9\u300c\u53d6\u6d88\u300d\u3002
 */
@Composable
internal fun DeleteManyConversationsDialog(
    count: Int, runningTasks: Int, schedules: Int,
    onConfirm: () -> Unit, onDismiss: () -> Unit,
) {
    val body = listOfNotNull(
        trPlural(R.plurals.drawer_delete_many_body, count, count),
        if (runningTasks > 0) trPlural(R.plurals.drawer_delete_many_running, runningTasks, runningTasks) else null,
        if (schedules > 0) trPlural(R.plurals.drawer_delete_many_schedules, schedules, schedules) else null,
    ).joinToString("\n")
    OrbitDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.drawer_delete_many_title)) },
        text = { Text(body, Modifier.testTag("delete-many-conversation-body")) },
        confirmButton = {
            TextButton(onClick = onConfirm, Modifier.testTag("confirm-delete-many-conversation")) {
                Text(stringResource(R.string.confirm_delete), color = OrbitTheme.colors.bad)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, Modifier.testTag("dismiss-delete-many-conversation")) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}
