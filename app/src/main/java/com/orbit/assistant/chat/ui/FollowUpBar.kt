package com.orbit.assistant.chat.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.task.QueuedFollowUp
import com.orbit.assistant.ui.theme.OrbitShapes
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType

/** \u8f93\u5165\u680f\u4e0a\u65b9\u6392\u7740\u7684\u8865\u5145\u6d88\u606f(\u6253\u65ad\u540e\u7559\u4e0b\u7684);\u6ca1\u4efb\u52a1\u65f6\u53ef\u4ece\u7b2c\u4e00\u4ef6\u5f00\u59cb\u3002\u804a\u5929\u8d70\u524d\u53f0\u540e\u4e0d\u518d\u6709\u300c\u5f15\u5bfc\u300d\u7bad\u5934\u3002 */
@Composable
fun FollowUpTray(
    items: List<QueuedFollowUp>,
    active: Boolean,
    onEdit: (String) -> Unit,
    onCancel: (String) -> Unit,
    onStartNow: () -> Unit,
    onActions: (QueuedFollowUp) -> Unit = {},
) {
    if (items.isEmpty()) return
    val c = OrbitTheme.colors
    Column(
        Modifier.fillMaxWidth().testTag("follow-up-tray").heightIn(max = 180.dp)
            .verticalScroll(rememberScrollState()).padding(bottom = 6.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        if (!active) {
            Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    tr(R.string.follow_up_count, items.size) + " · " + tr(R.string.follow_up_idle_hint),
                    Modifier.weight(1f), style = OrbitType.Hint, color = c.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    tr(R.string.follow_up_start_now), Modifier.clip(OrbitShapes.Pill)
                        .clickable(role = Role.Button, onClick = onStartNow).padding(horizontal = 8.dp, vertical = 4.dp),
                    style = OrbitType.Hint, color = c.accent,
                )
            }
        }
        items.forEach { item -> PendingRow(item, onActions) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PendingRow(
    item: QueuedFollowUp,
    onActions: (QueuedFollowUp) -> Unit,
) {
    val c = OrbitTheme.colors
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            ChatCopy.plainTitle(item.text),
            Modifier.weight(1f, fill = false).testTag("follow-up-bubble")
                .background(c.accent.copy(alpha = 0.14f), OrbitShapes.UserBubble).clip(OrbitShapes.UserBubble)
                .combinedClickable(
                    onLongClickLabel = stringResource(R.string.drawer_actions),
                    onLongClick = { onActions(item) },
                    onClick = {},
                )
                .padding(horizontal = 14.dp, vertical = 10.dp),
            style = OrbitType.Body, color = c.ink, maxLines = 3, overflow = TextOverflow.Ellipsis,
        )
    }
}
