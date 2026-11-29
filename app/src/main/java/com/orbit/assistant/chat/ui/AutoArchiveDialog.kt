package com.orbit.assistant.chat.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.orbit.assistant.R
import com.orbit.assistant.chat.AutoArchive
import com.orbit.assistant.ui.components.OrbitDialog
import com.orbit.assistant.ui.components.RadioRow

/** \u81ea\u52a8\u5f52\u6863\u7684\u5929\u6570:\u5173\u95ed,\u6216\u51e0\u5929\u6ca1\u65b0\u6d88\u606f\u5c31\u6536\u8fdb\u5f52\u6863\u3002\u9009\u4e2d\u5373\u751f\u6548,\u5f52\u6863\u540e\u5728\u5f52\u6863\u89c6\u56fe\u91cc\u53ef\u4ee5\u6062\u590d\u3002 */
@Composable
internal fun AutoArchiveDialog(current: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    OrbitDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_auto_archive)) },
        text = {
            Column {
                Text(stringResource(R.string.settings_auto_archive_hint), Modifier.padding(bottom = 8.dp))
                AutoArchive.DAYS.forEachIndexed { index, days ->
                    RadioRow(
                        title = if (days <= 0) stringResource(R.string.state_off)
                        else pluralStringResource(R.plurals.settings_auto_archive_days, days, days),
                        selected = current == days,
                        onClick = { onPick(days) },
                        first = index == 0,
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.ok_got_it)) } },
    )
}
