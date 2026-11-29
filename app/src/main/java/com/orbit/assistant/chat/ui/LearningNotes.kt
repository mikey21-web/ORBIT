package com.orbit.assistant.chat.ui

import com.orbit.assistant.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import com.orbit.assistant.memory.ui.Link

/** \u7ed3\u679c\u5361\u7247\u4e0b\u7684\u5c0f\u5b57:\u8bb0\u4f4f\u4e86\u4ec0\u4e48\u3001\u5b66\u4f1a\u6216\u505c\u7528\u4e86\u54ea\u9879\u6280\u80fd,\u5404\u5e26\u6309\u94ae\u3002 */
internal fun LazyListScope.learningNotes(index: Int, ex: Exchange, vm: ChatViewModel) {
    val runId = ex.runId ?: return
    if (ex.memoryNotes.isEmpty() && ex.skillNotes.isEmpty()) return
    item("m$index") {
        Column(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, bottom = 8.dp).testTag("learning-notes")) {
            ex.memoryNotes.forEach { n ->
                NoteLine(vm.noteText(n)) {
                    if (n.pendingId != null) {
                        Link(stringResource(R.string.ok_yes)) { vm.approveNote(runId, n) }
                        Link(stringResource(R.string.no_thanks)) { vm.rejectNote(runId, n) }
                    } else if (n.undoToken != null) Link(stringResource(R.string.undo)) { vm.undoNote(runId, n) }
                }
            }
            ex.skillNotes.forEach { n ->
                NoteLine(n.text) {
                    if (n.draftId != null) Link(stringResource(R.string.take_a_look)) { vm.viewSkill(n) }
                    if (n.suspended != null) {
                        Link(stringResource(R.string.restore)) { vm.restoreSkill(runId, n) }
                        Link(stringResource(R.string.confirm_delete)) { vm.deleteSkill(runId, n) }
                    }
                }
            }
        }
    }
}

@Composable
private fun NoteLine(text: String, buttons: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), style = OrbitType.Hint, color = OrbitTheme.colors.ink3)
        buttons()
    }
}

