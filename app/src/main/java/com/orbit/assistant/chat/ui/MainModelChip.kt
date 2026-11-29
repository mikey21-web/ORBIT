package com.orbit.assistant.chat.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.orbit.assistant.R
import com.orbit.assistant.settings.ModelChoice
import com.orbit.assistant.ui.components.GlassSurface
import com.orbit.assistant.ui.components.RadioRow
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitShapes
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType

/** \u8f93\u5165\u6846\u4e0a\u65b9\u7684\u4e3b\u6a21\u578b\u5165\u53e3\uff1b\u6709\u4efb\u52a1\u5728\u8dd1\u65f6\u660e\u786e\u8bf4\u660e\u6539\u52a8\u4ece\u4e0b\u4e00\u4ef6\u5f00\u59cb\u3002 */
@Composable
fun MainModelChip(ui: MainModelUi, busy: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    if (!ui.available) return
    val c = OrbitTheme.colors
    Column(modifier.padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        GlassSurface(modifier = Modifier.testTag("main-model-chip").clickable(onClick = onClick)) {
            Row(
                Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(OrbitIcons.Spark, stringResource(R.string.chat_model_switch), Modifier.size(13.dp), tint = c.ink2)
                Text(
                    when {
                        ui.fallback -> ui.label?.let { stringResource(R.string.chat_model_chip_fallback, it) }
                        ui.override == null -> ui.label?.let { stringResource(R.string.chat_model_chip_follow_named, it) }
                            ?: stringResource(R.string.chat_model_chip_follow)
                        ui.group -> ui.label?.let { stringResource(R.string.chat_model_chip_group, it) }
                        else -> ui.label?.let { stringResource(R.string.chat_model_chip_model, it) }
                    } ?: stringResource(R.string.chat_model_chip_follow),
                    style = OrbitType.Hint,
                    color = c.ink2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Icon(OrbitIcons.Chevron, null, Modifier.size(11.dp), tint = c.ink3)
            }
        }
        if (busy) {
            Text(stringResource(R.string.chat_model_next_task), Modifier.padding(top = 3.dp), style = OrbitType.Hint, color = c.ink3)
        }
    }
}

/** \u672c\u5bf9\u8bdd\u7684\u4e3b\u6a21\u578b\u9009\u62e9\uff1b\u5931\u6548\u9009\u62e9\u7559\u5728\u5bf9\u8bdd\u6587\u4ef6\u91cc\uff0c\u4f46\u8fd9\u91cc\u53ea\u5217\u5f53\u524d\u80fd\u89e3\u6790\u7684\u9879\u3002 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainModelSheet(
    ui: MainModelUi,
    onPick: (ModelChoice?) -> Unit,
    onMore: () -> Unit,
    onDismiss: () -> Unit,
) {
    val c = OrbitTheme.colors
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.surface,
        shape = OrbitShapes.SheetTop,
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 8.dp).testTag("main-model-sheet")) {
            Text(stringResource(R.string.chat_model_sheet_title), Modifier.padding(horizontal = 16.dp), style = OrbitType.BodyStrong, color = c.ink)
            Text(stringResource(R.string.chat_model_sheet_note), Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = OrbitType.Caption, color = c.ink3)
            if (ui.fallback) {
                Text(stringResource(R.string.chat_model_unavailable), Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = OrbitType.Caption, color = c.warn)
            }
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 480.dp)) {
                item(key = "follow") {
                    RadioRow(
                        title = stringResource(R.string.chat_model_chip_follow),
                        subtitle = ui.globalLabel?.let { stringResource(R.string.chat_model_follow_note, it) }
                            ?: stringResource(R.string.chat_model_follow_none),
                        selected = ui.override == null,
                        first = true,
                        onClick = { onPick(null); onDismiss() },
                    )
                }
                items(ui.options, key = { it.choice.toString() }) { option ->
                    RadioRow(
                        title = option.title,
                        subtitle = listOfNotNull(
                            option.subtitle,
                            if (option.group) stringResource(R.string.chat_model_group_members, option.memberCount) else null,
                        ).joinToString(" · ").ifEmpty { null },
                        selected = option.choice == ui.override,
                        onClick = { onPick(option.choice); onDismiss() },
                    )
                }
                item(key = "more") {
                    RadioRow(title = stringResource(R.string.chat_model_more), selected = false, onClick = { onMore(); onDismiss() })
                }
            }
        }
    }
}
