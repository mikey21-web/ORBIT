package com.orbit.assistant.voicecall.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.orbit.assistant.R
import com.orbit.assistant.chat.ConversationCall
import com.orbit.assistant.chat.ui.ChatCopy
import com.orbit.assistant.chat.ui.callTime
import com.orbit.assistant.ui.components.ListRow
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitShapes
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType

/**
 * \u8fd9\u4e2a\u5bf9\u8bdd\u7684\u901a\u8bdd\u8bb0\u5f55,\u65b0\u7684\u5728\u4e0a:\u63a5\u901a\u65f6\u523b,\u4e0b\u9762\u4e00\u884c\u65f6\u957f(\u8fd8\u5728\u901a\u7684\u662f\u300c\u901a\u8bdd\u4e2d\u300d,\u6ca1\u8bf4\u8bdd\u7684\u6ce8\u660e)\u3002
 * \u70b9\u4e00\u6761\u5230\u804a\u5929\u91cc\u90a3\u4e00\u901a\u5f00\u5934,\u4e0d\u53e6\u5f00\u56de\u653e\u9875\u3002
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CallRecordsSheet(calls: List<ConversationCall>, current: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val c = OrbitTheme.colors
    val context = LocalContext.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.surface,
        shape = OrbitShapes.SheetTop,
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 8.dp).testTag("voicecall-records-sheet")) {
            Text(stringResource(R.string.voicecall_records), Modifier.padding(horizontal = 16.dp), style = OrbitType.BodyStrong, color = c.ink)
            Text(
                stringResource(if (calls.isEmpty()) R.string.voicecall_records_empty else R.string.voicecall_records_hint),
                Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = OrbitType.Caption, color = c.ink3,
            )
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                itemsIndexed(calls.asReversed(), key = { _, it -> it.id }) { i, call ->
                    val live = call.endMs == null && call.id == current
                    val detail = when {
                        live -> stringResource(R.string.voicecall_log_live)
                        call.endMs != null && !call.spoke -> "${ChatCopy.clock(call.durationMs ?: 0L)} · ${stringResource(R.string.voicecall_records_silent)}"
                        else -> call.durationMs?.let(ChatCopy::clock)
                    }
                    ListRow(
                        OrbitIcons.Handset, callTime(context, call.startMs), subtitle = detail, first = i == 0,
                        onClick = { onPick(call.id) },
                        modifier = Modifier.testTag("voicecall-record"),
                    )
                }
            }
        }
    }
}
