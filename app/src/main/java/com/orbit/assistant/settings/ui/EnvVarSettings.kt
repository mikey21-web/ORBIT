package com.orbit.assistant.settings.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import com.orbit.assistant.ui.components.OrbitTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.orbit.assistant.R
import com.orbit.assistant.settings.EnvVarStore
import com.orbit.assistant.ui.components.GroupCard
import com.orbit.assistant.ui.components.ListRow
import com.orbit.assistant.ui.components.OrbitDialog
import com.orbit.assistant.ui.components.PageScaffold
import com.orbit.assistant.ui.components.RowChevron
import com.orbit.assistant.ui.theme.OrbitTheme

/** \u8bbe\u7f6e › \u73af\u5883\u53d8\u91cf:\u63d2\u4ef6\u811a\u672c(\u5982 translate)\u8bfb\u7684\u540d\u5b57=\u503c\u952e\u503c\u5bf9;\u589e\u5220\u6539,\u7a7a\u503c\u5373\u5220\u9664\u3002 */
@Composable
fun EnvVarSettingsScreen(store: EnvVarStore, onBack: () -> Unit) {
    val vars by store.changes.collectAsState(initial = store.all())
    var adding by remember { mutableStateOf(false) }
    PageScaffold(stringResource(R.string.env_vars_title), onBack) {
        if (vars.isEmpty()) {
            Text(
                stringResource(R.string.env_vars_empty),
                Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                color = OrbitTheme.colors.ink3,
            )
        } else {
            GroupCard {
                vars.entries.forEachIndexed { i, (k, v) ->
                    ListRow(null, k, v, first = i == 0) {
                        Text(
                            "✕",
                            Modifier.clickable { store.remove(k) }.padding(horizontal = 12.dp, vertical = 4.dp),
                            color = OrbitTheme.colors.bad,
                        )
                    }
                }
            }
        }
        GroupCard {
            ListRow(null, stringResource(R.string.env_vars_add), first = true, onClick = { adding = true }) { RowChevron() }
        }
    }
    if (adding) {
        var name by remember { mutableStateOf("") }
        var value by remember { mutableStateOf("") }
        OrbitDialog(
            onDismissRequest = { adding = false },
            title = { Text(stringResource(R.string.env_vars_add)) },
            text = {
                Column {
                    OrbitTextField(
                        value = name, onValueChange = { name = it }, singleLine = true,
                        label = { Text(stringResource(R.string.env_vars_name)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OrbitTextField(
                        value = value, onValueChange = { value = it }, singleLine = true,
                        label = { Text(stringResource(R.string.env_vars_value)) },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { if (name.isNotBlank()) { store.set(name.trim(), value); adding = false } }) {
                    Text(stringResource(R.string.env_vars_add))
                }
            },
            dismissButton = { TextButton(onClick = { adding = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}
