package com.orbit.assistant.settings.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.orbit.assistant.ui.components.OrbitTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.orbit.assistant.R
import com.orbit.assistant.cap.phone.a11y.launchableApps
import com.orbit.assistant.core.cap.phone.OperatingPace
import com.orbit.assistant.settings.FeatureFlags
import com.orbit.assistant.ui.components.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * \u8bbe\u7f6e › \u5e72\u6d3b\u65f6 › \u64cd\u4f5c\u8282\u594f › \u6309\u5e94\u7528\u8bbe\u7f6e:\u5217\u8868\u91cc\u6bcf\u4e2a App \u5355\u72ec\u4e00\u6863(\u5feb/\u6807\u51c6/\u50cf\u4eba),\u53ef\u589e\u53ef\u6539\u53ef\u5220;
 * \u6ca1\u5217\u5165\u7684\u8ddf\u968f\u5168\u5c40\u6863\u4f4d\u3002\u7b2c\u4e00\u6b21\u6253\u5f00\u65f6\u5185\u7f6e careful App \u5df2\u9884\u7f6e\u4e3a\u300c\u50cf\u4eba\u300d(\u89c1 [FeatureFlags.appPaceOverrides])\u3002
 */
@Composable
fun AppPaceScreen(global: OperatingPace, flags: FeatureFlags, onBack: () -> Unit) {
    val context = LocalContext.current
    var overrides by remember { mutableStateOf<Map<String, OperatingPace>?>(null) }
    var apps by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<String?>(null) }
    // \u6253\u5f00\u9875\u9762\u5c31\u8bfb\u4e00\u6b21(\u6ca1\u521d\u59cb\u5316\u8fc7\u4f1a\u628a\u5185\u7f6e careful App \u9884\u7f6e\u8fdb\u53bb);\u672c\u673a\u5e94\u7528\u6e05\u5355\u53e6\u8bfb,\u4e0d\u7528\u53d1\u7ed9\u4efb\u4f55\u6a21\u578b
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            runCatching { flags.appPaceOverrides() }.getOrElse { emptyMap() }.let { overrides = it }
            apps = runCatching { launchableApps(context.packageManager, context.packageName) }.getOrElse { emptyList() }
        }
    }
    fun apply(next: Map<String, OperatingPace>) {
        overrides = next
        flags.setAppPaceOverrides(next)
    }

    PageScaffold(stringResource(R.string.settings_pace_per_app), onBack) {
        FooterNote(stringResource(R.string.settings_pace_per_app_intro, paceName(global)))
        val list = overrides.orEmpty()
        if (list.isEmpty()) {
            FooterNote(stringResource(R.string.settings_pace_per_app_empty))
        } else {
            GroupCard {
                list.entries.sortedBy { it.key }.forEachIndexed { i, (pkg, pace) ->
                    val label = apps.firstOrNull { it.first == pkg }?.second ?: pkg
                    ListRow(
                        null, label, pkg, first = i == 0,
                        detail = paceName(pace),
                        onClick = { editing = pkg },
                    )
                }
            }
        }
        TextButton({ adding = true }) { Text(stringResource(R.string.settings_pace_per_app_add)) }
    }
    if (adding) AppPacePickerDialog(
        installed = apps,
        already = overrides.orEmpty().keys,
        onDismiss = { adding = false },
        onPick = { pkg ->
            adding = false
            editing = pkg
        },
    )
    editing?.let { pkg ->
        val current = overrides.orEmpty()[pkg]
        OrbitDialog(
            onDismissRequest = { editing = null },
            title = { Text(apps.firstOrNull { it.first == pkg }?.second ?: pkg) },
            text = {
                Column {
                    OperatingPace.entries.forEach { p ->
                        RadioRow(paceName(p), selected = p == current, onClick = {
                            apply(overrides.orEmpty() + (pkg to p))
                            editing = null
                        })
                    }
                    RadioRow(stringResource(R.string.settings_pace_per_app_remove), selected = false, onClick = {
                        apply(overrides.orEmpty() - pkg)
                        editing = null
                    })
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { editing = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** \u6dfb\u52a0 App:\u672c\u673a\u88c5\u4e86\u7684 App \u91cc\u641c\u4e00\u4e2a(\u5305\u540d\u6216\u540d\u5b57),\u5df2\u8bbe\u7f6e\u8fc7\u7684\u4e0d\u518d\u51fa\u73b0\u3002 */
@Composable
private fun AppPacePickerDialog(
    installed: List<Pair<String, String>>,
    already: Set<String>,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
) {
    var search by remember { mutableStateOf("") }
    val candidates = remember(installed, already, search) {
        installed.filter { (pkg, label) -> pkg !in already && (pkg.contains(search, true) || label.contains(search, true)) }
    }
    OrbitDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_pace_per_app_add)) },
        text = {
            Column {
                OrbitTextField(
                    search, { search = it }, singleLine = true,
                    label = { Text(stringResource(R.string.settings_pace_per_app_search)) },
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                )
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    if (candidates.isEmpty()) FooterNote(stringResource(R.string.settings_pace_per_app_none))
                    candidates.forEach { (pkg, label) ->
                        Row(
                            Modifier.fillMaxWidth().padding(top = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) { Text(label); FooterNote(pkg) }
                            TextButton({ onPick(pkg) }) { Text(stringResource(R.string.settings_pace_per_app_pick)) }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun paceName(p: OperatingPace): String = stringResource(
    when (p) {
        OperatingPace.FAST -> R.string.settings_pace_fast
        OperatingPace.STANDARD -> R.string.settings_pace_standard
        OperatingPace.HUMAN -> R.string.settings_pace_human
    },
)
