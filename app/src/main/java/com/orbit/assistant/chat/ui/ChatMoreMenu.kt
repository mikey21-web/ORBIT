package com.orbit.assistant.chat.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.orbit.assistant.R
import com.orbit.assistant.core.frontdesk.DeskTaskView
import com.orbit.assistant.ui.components.GlassBackdrop
import com.orbit.assistant.ui.components.GlassSurface
import com.orbit.assistant.ui.components.ListRow
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitShapes
import com.orbit.assistant.ui.theme.OrbitSize
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType

/** \u804a\u5929\u9875\u53f3\u4e0a\u89d2 ⋯:\u65b0\u5bf9\u8bdd\u3001\u901a\u8bdd\u8bb0\u5f55\u3001\u8fd9\u4e2a\u5bf9\u8bdd\u91cc\u7684\u4e8b\u3001\u901a\u8bdd\u8bbe\u7f6e\u3002 */
@Composable
internal fun ChatMoreMenu(
    backdrop: GlassBackdrop?,
    canSwitch: Boolean,
    onNew: () -> Unit,
    onRecords: () -> Unit,
    onTasks: () -> Unit,
    onCallSettings: () -> Unit,
    /** \u653e\u5728\u9876\u680f\u5171\u7528\u7684\u73bb\u7483\u5757\u91cc:\u53ea\u753b\u56fe\u6807,\u4e0d\u81ea\u5e26\u5e95\u3002 */
    bare: Boolean = false,
) {
    val c = OrbitTheme.colors
    var open by remember { mutableStateOf(false) }
    val label = stringResource(R.string.more)
    Box {
        if (bare) {
            TopBarIcon(OrbitIcons.More, label, "chat-more") { open = true }
        } else GlassSurface(modifier = Modifier.size(OrbitSize.IconButton), backdrop = backdrop, shape = CircleShape) {
            Box(
                Modifier.fillMaxSize().clip(CircleShape).clickable(onClickLabel = label) { open = true }.testTag("chat-more"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(OrbitIcons.More, label, Modifier.size(OrbitSize.Icon), tint = c.ink)
            }
        }
        DropdownMenu(open, { open = false }) {
            MenuRow(R.string.chat_new, OrbitIcons.New, "chat-menu-new", enabled = canSwitch) { open = false; onNew() }
            MenuRow(R.string.voicecall_records, OrbitIcons.Clock, "chat-menu-records") { open = false; onRecords() }
            MenuRow(R.string.chat_menu_tasks, OrbitIcons.ListChecks, "chat-menu-tasks") { open = false; onTasks() }
            MenuRow(R.string.voicecall_settings, OrbitIcons.Handset, "chat-menu-call-settings") { open = false; onCallSettings() }
        }
    }
}

/** \u9876\u680f\u4e09\u5757\u73bb\u7483\u7684\u5f62\u72b6:\u5706\u89d2\u6536\u4e00\u70b9,\u4e0d\u505a\u6210\u80f6\u56ca\u3002 */
internal val TopBarShape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp)

/** \u9876\u680f\u73bb\u7483\u5757\u91cc\u7684\u4e00\u4e2a\u56fe\u6807:\u6ca1\u6709\u81ea\u5df1\u7684\u5e95,\u6309\u4e0b\u53ea\u6709\u6c34\u6ce2\u3002 */
@Composable
internal fun TopBarIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tag: String,
    enabled: Boolean = true,
    badge: Boolean = false,
    onClick: () -> Unit,
) {
    val c = OrbitTheme.colors
    Box(
        Modifier.size(width = 44.dp, height = OrbitSize.IconButton + 4.dp).clip(TopBarShape)
            .clickable(enabled = enabled, role = androidx.compose.ui.semantics.Role.Button, onClickLabel = label, onClick = onClick)
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, Modifier.size(OrbitSize.Icon), tint = if (enabled) c.ink else c.ink3)
        if (badge) {
            Box(
                Modifier.align(Alignment.TopEnd).padding(top = 9.dp, end = 9.dp).size(8.dp)
                    .background(c.bg, CircleShape).padding(1.dp).background(c.accent, CircleShape),
            )
        }
    }
}

@Composable
private fun MenuRow(text: Int, icon: androidx.compose.ui.graphics.vector.ImageVector, tag: String, enabled: Boolean = true, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(stringResource(text)) },
        leadingIcon = { Icon(icon, null, Modifier.size(18.dp)) },
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.testTag(tag),
    )
}

/** \u524d\u53f0\u5728\u8fd9\u4e2a\u5bf9\u8bdd\u91cc\u6d3e\u8fc7\u7684\u4e00\u4ef6\u4e8b:[goal] \u662f\u4ea4\u7ed9\u540e\u53f0\u7684\u539f\u8bdd,[view] \u662f\u5b83\u6b64\u523b\u8fd8\u5728\u524d\u53f0\u540d\u5355\u4e0a\u65f6\u7684\u6837\u5b50\u3002 */
internal data class DeskTaskItem(val taskId: String, val goal: String, val view: DeskTaskView?)

/**
 * \u8fd9\u4e2a\u5bf9\u8bdd\u91cc\u524d\u53f0\u6d3e\u8fc7\u7684\u6bcf\u4ef6\u4e8b,\u65b0\u6d3e\u7684\u5728\u4e0a\u3002\u6d3e\u5355\u8bb0\u5728\u6bcf\u4e00\u8f6e\u7684 [Exchange.deskTasks] \u91cc
 * (\u6c47\u62a5\u90a3\u4e00\u8f6e\u7684\u7b2c\u4e00\u4ef6\u662f\u88ab\u6c47\u62a5\u7684\u90a3\u4ef6,\u4e0d\u7b97\u65b0\u6d3e);\u8fd8\u5728\u524d\u53f0\u540d\u5355\u4e0a\u7684\u8865\u4e0a\u5b83\u6b64\u523b\u7684\u6837\u5b50\u3002
 */
internal fun deskTaskItems(exchanges: List<Exchange>, active: List<DeskTaskView>): List<DeskTaskItem> {
    val goals = LinkedHashMap<String, String>()
    exchanges.forEach { ex -> ex.deskCards.forEach { goals.putIfAbsent(it, ex.goal) } }
    active.forEach { goals.putIfAbsent(it.taskId, it.goal.orEmpty()) }
    val views = active.associateBy { it.taskId }
    return goals.map { (id, goal) ->
        val view = views[id]
        DeskTaskItem(id, view?.goal?.takeIf(String::isNotBlank) ?: goal, view)
    }.asReversed()
}

/** \u300c\u8fd9\u4e2a\u5bf9\u8bdd\u91cc\u7684\u4e8b\u300d:\u6bcf\u4ef6\u4e00\u884c(\u540d\u5b57\u3001\u539f\u8bdd\u3001\u8fd8\u5728\u529e\u7684\u6807\u9636\u6bb5);\u70b9\u4e00\u884c\u8fdb\u5b83\u7684\u8fd0\u884c\u8bb0\u5f55\u3002[titles] \u662f\u5404\u4ef6\u4f1a\u8bdd\u8d77\u597d\u7684\u6807\u9898\u3002 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DeskTasksSheet(items: List<DeskTaskItem>, titles: Map<String, String>, onPick: (DeskTaskItem) -> Unit, onDismiss: () -> Unit) {
    val c = OrbitTheme.colors
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.surface,
        shape = OrbitShapes.SheetTop,
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 8.dp).testTag("desk-tasks-sheet")) {
            Text(stringResource(R.string.chat_menu_tasks), Modifier.padding(horizontal = 16.dp), style = OrbitType.BodyStrong, color = c.ink)
            if (items.isEmpty()) {
                Text(
                    stringResource(R.string.desk_tasks_empty),
                    Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = OrbitType.Caption, color = c.ink3,
                )
            }
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 460.dp)) {
                itemsIndexed(items, key = { _, it -> it.taskId }) { i, item ->
                    val title = item.view?.title?.takeIf(String::isNotBlank) ?: titles[item.taskId] ?: item.goal
                    val phase = item.view?.let { deskPhaseStyle(it) }
                    ListRow(
                        OrbitIcons.ListChecks, title,
                        subtitle = item.goal.takeIf { it.isNotBlank() && it != title },
                        first = i == 0,
                        detail = phase?.label,
                        detailColor = phase?.fg ?: c.ink3,
                        onClick = { onPick(item) },
                        modifier = Modifier.testTag("desk-task-item"),
                    )
                }
            }
        }
    }
}
