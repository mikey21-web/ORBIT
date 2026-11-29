package com.orbit.assistant.chat.ui


import com.orbit.assistant.R
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.rotate
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.ExperimentalFoundationApi
import com.orbit.assistant.ui.components.OrbitDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import com.orbit.assistant.chat.Project
import com.orbit.assistant.chat.ProjectDeleteImpact
import com.orbit.assistant.i18n.trPlural
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import com.orbit.assistant.ui.theme.OrbitType

/** \u4fa7\u680f\u300c\u9879\u76ee\u300d\u6bb5\u5934\u4e0e\u300c\u65b0\u5efa\u9879\u76ee\u300d\u5165\u53e3\u3002 */
@Composable
internal fun ProjectsHeader(enabled: Boolean, onNewProject: () -> Unit) {
    val c = OrbitTheme.colors
    Row(Modifier.fillMaxWidth().padding(end = 12.dp), verticalAlignment = Alignment.Bottom) {
        Box(Modifier.weight(1f)) { SectionLabel(stringResource(R.string.drawer_projects)) }
        Row(
            Modifier.clip(NavShape).clickable(enabled = enabled, role = Role.Button, onClick = onNewProject)
                .alpha(if (enabled) 1f else 0.4f)
                .padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = 4.dp).testTag("drawer-new-project"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(OrbitIcons.Plus, null, Modifier.size(13.dp), tint = c.ink3)
            Text(stringResource(R.string.drawer_new_project), style = OrbitType.Hint, color = c.ink2)
        }
    }
}

/** \u4fa7\u680f\u91cc\u4e00\u4e2a\u9879\u76ee\u7684\u53ef\u6298\u53e0\u5206\u7ec4\u5934:\u70b9\u6309\u5c55\u5f00/\u6536\u8d77\uff0c\u53f3\u4fa7\u52a0\u53f7\u65b0\u5efa\u9879\u76ee\u5185\u5bf9\u8bdd\uff0c\u957f\u6309\u6253\u5f00\u9879\u76ee\u64cd\u4f5c\u83dc\u5355\u3002 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ProjectGroupHeader(
    project: Project,
    count: Int,
    collapsed: Boolean,
    canCreate: Boolean,
    onToggle: () -> Unit,
    onNewChat: () -> Unit,
    onActions: (Rect) -> Unit,
) {
    val c = OrbitTheme.colors
    val haptic = LocalHapticFeedback.current
    val bounds = remember { mutableStateOf(Rect.Zero) }
    Row(
        Modifier.padding(horizontal = 12.dp).fillMaxWidth()
            .onGloballyPositioned { bounds.value = Rect(it.positionInWindow(), it.size.toSize()) }
            .clip(NavShape)
            .combinedClickable(
                onLongClickLabel = stringResource(R.string.drawer_project_actions),
                onLongClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onActions(bounds.value) },
                onClick = onToggle,
            )
            .padding(horizontal = 10.dp, vertical = 7.dp)
            .testTag("project-header"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            OrbitIcons.Chevron, null,
            Modifier.size(12.dp).rotate(if (collapsed) 0f else 90f),
            tint = c.ink3,
        )
        Icon(OrbitIcons.Folder, null, Modifier.size(15.dp), tint = c.ink2)
        Text(project.name, Modifier.weight(1f), style = ConversationTitle, color = c.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (count > 0) Text("$count", style = OrbitType.Hint, color = c.ink3, maxLines = 1, softWrap = false)
        Box(
            Modifier.size(26.dp).clip(CircleShape)
                .clickable(enabled = canCreate, role = Role.Button, onClickLabel = stringResource(R.string.drawer_project_new_chat), onClick = onNewChat)
                .alpha(if (canCreate) 1f else 0.4f)
                .testTag("project-new-chat"),
            contentAlignment = Alignment.Center,
        ) {
            Icon(OrbitIcons.Plus, stringResource(R.string.drawer_project_new_chat), Modifier.size(14.dp), tint = c.ink2)
        }
    }
}

/** \u65b0\u5efa / \u91cd\u547d\u540d\u9879\u76ee\u7684\u8f93\u5165\u5f39\u7a97\u3002 */
@Composable
internal fun ProjectNameDialog(
    title: String,
    initial: String,
    confirmTag: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var value by remember(initial) { mutableStateOf(TextFieldValue(initial, TextRange(0, initial.length))) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val ok = value.text.isNotBlank()
    OrbitDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            KeyboardDismissArea {
                OrbitTextField(
                    value, { value = it },
                    Modifier.fillMaxWidth().focusRequester(focus).keepsKeyboard().testTag("project-name-field"),
                    placeholder = { Text(stringResource(R.string.drawer_project_name_hint)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (ok) onSave(value.text.trim()) }),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(value.text.trim()) }, Modifier.testTag(confirmTag), enabled = ok) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** \u5220\u9664\u9879\u76ee\u7684\u786e\u8ba4\u5f39\u7a97:\u5199\u660e\u4f1a\u5220\u9664\u9879\u76ee\u5185\u5168\u90e8\u5bf9\u8bdd\u4e0e\u5171\u4eab\u5de5\u4f5c\u533a\u6587\u4ef6\u3002 */
@Composable
internal fun DeleteProjectDialog(
    project: Project,
    impact: ProjectDeleteImpact,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val body = listOfNotNull(
        stringResource(R.string.drawer_project_delete_body, project.name),
        if (impact.runningTasks > 0) trPlural(R.plurals.drawer_delete_many_running, impact.runningTasks, impact.runningTasks) else null,
        if (impact.schedules > 0) trPlural(R.plurals.drawer_delete_many_schedules, impact.schedules, impact.schedules) else null,
    ).joinToString("\n")
    OrbitDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.drawer_project_delete_title)) },
        text = { Text(body, Modifier.testTag("delete-project-body")) },
        confirmButton = {
            TextButton(onClick = onConfirm, Modifier.testTag("confirm-delete-project")) {
                Text(stringResource(R.string.confirm_delete), color = OrbitTheme.colors.bad)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
