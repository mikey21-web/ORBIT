package com.orbit.assistant.chat.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import com.orbit.assistant.R
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.frontdesk.ActionKind
import com.orbit.assistant.core.frontdesk.DeskTaskView
import com.orbit.assistant.takeover.Takeover
import com.orbit.assistant.ui.components.ButtonKind
import com.orbit.assistant.ui.components.ButtonSize
import com.orbit.assistant.ui.components.OrbitButton
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import kotlinx.coroutines.flow.MutableStateFlow

/** \u524d\u53f0\u6d3e\u51fa\u53bb\u3001\u6b64\u523b\u8981\u4f60\u5904\u7406\u7684\u6bcf\u4ef6\u4efb\u52a1([DeskTaskView.need] \u4e0d\u4e3a\u7a7a)\u5728\u5bf9\u8bdd\u672b\u5c3e\u4e00\u5f20\u95ee\u9898\u5361;\u884c key \u89c1 [needCardKey]\u3002 */
internal fun LazyListScope.deskNeedRows(
    tasks: List<DeskTaskView>, highlightKey: String?, reduceMotion: Boolean,
    answer: (taskId: String, words: String) -> Unit, cancel: (taskId: String) -> Unit, vm: ChatViewModel,
) {
    tasks.filter { it.need != null }.forEach { view ->
        val key = needCardKey(view.taskId)
        item(key) {
            JumpHighlight(highlightKey == key, reduceMotion) {
                DeskNeedCard(view, key, { answer(view.taskId, it) }, { cancel(view.taskId) }, vm)
            }
        }
    }
}

/**
 * \u4e00\u4ef6\u4efb\u52a1\u5728\u7b49\u4f60:\u6709\u9009\u9879\u65f6\u300c\u8981\u4f60\u9009\u300d(\u70b9\u4e00\u4e2a\u76f4\u63a5\u56de\u7ed9\u8fd9\u4ef6\u4e8b,\u90fd\u4e0d\u662f\u5c31\u5728\u4e0b\u9762\u6253\u5b57);\u53ea\u95ee\u4e0d\u7ed9\u9009\u9879\u65f6\u300c\u8981\u4f60\u56de\u7b54\u300d;
 * \u8981\u4f60\u63a5\u7ba1\u3001\u540c\u610f\u4e00\u6b21\u6216\u5148\u529e\u597d\u4e00\u4ef6\u4e8b\u65f6,\u5c31\u5728\u8fd9\u5f20\u5361\u7247\u4e0a\u529e:\u548c\u804a\u5929\u9875\u540c\u4e00\u79cd\u6309\u94ae([NeedStatusCard]),\u53ea\u4f5c\u7528\u4e8e\u8fd9\u4e00\u4ef6,
 * \u4e0d\u518d\u8df3\u53bb\u522b\u7684\u9875\u9762\u3002\u8fd9\u4ef6\u4e8b\u7684\u72b6\u6001\u4e00\u65f6\u8bfb\u4e0d\u5230\u65f6\u53ea\u7ed9\u300c\u505c\u6b62\u8fd9\u4ef6\u4e8b\u300d\u3002
 */
@Composable
private fun DeskNeedCard(view: DeskTaskView, key: String, onAnswer: (String) -> Unit, onCancel: () -> Unit, vm: ChatViewModel) {
    val need = view.need ?: return
    if (need.action != null) {
        val idle = remember { MutableStateFlow<TaskState>(TaskState.Idle) }
        val none = remember { MutableStateFlow(Takeover.Stage.None) }
        val state by remember(view.taskId) { vm.runState(view.taskId) ?: idle }.collectAsState()
        val stage by remember(view.taskId) { vm.runStage(view.taskId) ?: none }.collectAsState()
        val status = ChatReduce.needStatus(state, vm.appLabel)
        if (status != null) {
            val heading = when (status) {
                is ExchangeStatus.NeedsConfirmation -> null
                is ExchangeStatus.NeedsTakeover -> stringResource(R.string.desk_need_takeover, view.title)
                else -> stringResource(R.string.desk_need_handle, view.title)
            }
            Box(Modifier.testTag(key)) { NeedStatusCard(status, stage, vm.deskNeedOps(view.taskId), heading) }
            return
        }
    }
    val options = need.options.orEmpty()
    val asking = need.action == null
    val title = when {
        asking && options.isNotEmpty() -> R.string.desk_need_choose
        asking -> R.string.desk_need_answer
        need.action == ActionKind.Takeover -> R.string.desk_need_takeover
        else -> R.string.desk_need_handle
    }
    val foot = when {
        asking && options.isNotEmpty() -> R.string.desk_need_choose_foot
        asking -> R.string.desk_need_answer_foot
        need.action == ActionKind.Takeover -> R.string.desk_need_takeover_foot
        else -> null
    }
    val body = need.prompt ?: view.line.orEmpty()
    Box(Modifier.testTag(key)) {
        NeedCard(
            stringResource(title, view.title), body,
            footer = foot?.let { res ->
                {
                    Text(
                        stringResource(res), Modifier.fillMaxWidth(), style = OrbitType.Hint, color = OrbitTheme.colors.ink3,
                        textAlign = TextAlign.Center,
                    )
                }
            },
            options = if (asking && options.isNotEmpty()) ({
                options.forEach { o -> OrbitButton(o, { onAnswer(o) }, Modifier.fillMaxWidth(), kind = ButtonKind.Tonal, size = ButtonSize.Medium) }
            }) else null,
            buttons = if (asking) null else ({
                CardButton(stringResource(R.string.desk_need_stop), onClick = onCancel)
            }),
        )
    }
}
