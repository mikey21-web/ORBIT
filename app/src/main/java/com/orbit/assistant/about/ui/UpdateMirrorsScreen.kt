package com.orbit.assistant.about.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import com.orbit.assistant.ui.components.OrbitTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.orbit.assistant.R
import com.orbit.assistant.about.UpdateMirror
import com.orbit.assistant.about.UpdateMirrorError
import com.orbit.assistant.about.UpdateMirrorStore
import com.orbit.assistant.about.UpdateMirrors
import com.orbit.assistant.about.UpdateProbe
import com.orbit.assistant.ui.components.ButtonKind
import com.orbit.assistant.ui.components.FooterNote
import com.orbit.assistant.ui.components.GroupCard
import com.orbit.assistant.ui.components.ListRow
import com.orbit.assistant.ui.components.OrbitButton
import com.orbit.assistant.ui.components.OrbitDialog
import com.orbit.assistant.ui.components.OrbitSwitch
import com.orbit.assistant.ui.components.ReorderableRow
import com.orbit.assistant.ui.components.rememberReorderableRowsState
import com.orbit.assistant.ui.components.PageScaffold
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitSize
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.orbit.assistant.memory.ui.Link

/**
 * \u8bbe\u7f6e › \u5173\u4e8e › \u66f4\u65b0\u955c\u50cf:\u603b\u5f00\u5173\u3001\u53ef\u62d6\u52a8\u6392\u5e8f\u7684\u955c\u50cf\u5217\u8868\u3001\u589e\u5220\u6539\u548c\u300c\u6d4b\u8bd5\u300d\u3002
 * GitHub \u5b98\u65b9\u56fa\u5b9a\u6392\u5728\u6700\u540e,\u4e0d\u5728\u6b64\u5217\u8868\u91cc,\u4e5f\u4e0d\u80fd\u5220\u3002\u68c0\u67e5\u66f4\u65b0\u548c\u4e0b\u8f7d\u90fd\u6309\u8fd9\u91cc\u7684\u987a\u5e8f\u5c1d\u8bd5\u3002
 */
@Composable
fun UpdateMirrorsScreen(store: UpdateMirrorStore, onBack: () -> Unit) {
    var ready by remember(store) { mutableStateOf(false) }
    LaunchedEffect(store) {
        withContext(Dispatchers.IO) { store.ensureLoaded() }
        ready = true
    }
    if (!ready) {
        PageScaffold(stringResource(R.string.about_mirror_sources), onBack) {
            CircularProgressIndicator(Modifier.padding(16.dp).size(24.dp), color = OrbitTheme.colors.accent)
        }
        return
    }
    val mirrors by store.mirrors.collectAsState()
    val enabled by store.enabled.collectAsState()
    val unreadable by store.unreadable.collectAsState()
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<UpdateMirror?>(null) }
    var deleting by remember { mutableStateOf<UpdateMirror?>(null) }
    var resetting by remember { mutableStateOf(false) }
    var actionError by remember { mutableStateOf<UpdateMirrorError?>(null) }
    val scope = rememberCoroutineScope()
    val c = OrbitTheme.colors
    val scroll = rememberScrollState()
    val reorder = rememberReorderableRowsState(
        ids = mirrors.map { it.id }, scroll = scroll,
        onStart = { actionError = null },
        onSave = { order ->
            val error = withContext(Dispatchers.IO) { store.reorder(order) }
            actionError = error
            error == null
        },
    )

    PageScaffold(
        stringResource(R.string.about_mirror_sources), onBack, scrollState = scroll,
        viewportModifier = Modifier.onGloballyPositioned { reorder.viewport = it.boundsInWindow() },
    ) {
        GroupCard {
            ListRow(
                OrbitIcons.Refresh,
                stringResource(R.string.about_mirror_download),
                note = stringResource(R.string.about_mirror_download_detail),
                first = true,
            ) {
                // \u5217\u8868\u8bfb\u4e0d\u51fa\u6765\u65f6\u4e0d\u80fd\u6539\u5f00\u5173,\u4e0d\u663e\u793a\u4e00\u4e2a\u70b9\u4e86\u6ca1\u53cd\u5e94\u7684\u63a7\u4ef6\u3002
                if (!unreadable) {
                    OrbitSwitch(enabled, { on ->
                        scope.launch {
                            actionError = withContext(Dispatchers.IO) { store.setEnabled(on) }
                        }
                    }, Modifier.testTag("mirrors-switch"))
                }
            }
        }

        if (unreadable) {
            FooterNote(stringResource(R.string.about_mirrors_unreadable), color = c.bad)
            OrbitButton(
                stringResource(R.string.about_mirrors_reset), { resetting = true },
                Modifier.fillMaxWidth().padding(horizontal = 16.dp), kind = ButtonKind.Tonal,
            )
        } else {
            GroupCard {
                if (mirrors.isEmpty()) {
                    ListRow(
                        OrbitIcons.Link,
                        stringResource(R.string.about_mirrors_empty),
                        stringResource(R.string.about_mirrors_empty_sub),
                        first = true,
                    )
                } else {
                    mirrors.forEachIndexed { index, mirror ->
                        key(mirror.id) {
                            ReorderableRow(reorder, mirror.id, index, "mirror-drag-${mirror.id}") { first, dragHandle ->
                                ListRow(
                                    OrbitIcons.Link, mirror.name, mirror.prefix, first = first,
                                    onClick = { if (!reorder.busy) editing = mirror },
                                ) {
                                    DeleteMirrorButton { if (!reorder.busy) deleting = mirror }
                                    dragHandle()
                                }
                            }
                        }
                    }
                }
                ListRow(
                    OrbitIcons.Plus, stringResource(R.string.about_mirrors_add),
                    first = false, onClick = { if (!reorder.busy) adding = true },
                )
            }

            GroupCard {
                ListRow(
                    OrbitIcons.Shield,
                    stringResource(R.string.about_mirrors_official),
                    first = true,
                )
            }

            actionError?.let { FooterNote(mirrorError(it), color = c.bad) }
            FooterNote(stringResource(R.string.about_mirrors_intro))
            if (mirrors.size > 1) FooterNote(stringResource(R.string.recommendations_drag_hint))
            OrbitButton(
                stringResource(R.string.about_mirrors_reset), { resetting = true },
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), kind = ButtonKind.Tonal,
            )
        }
    }

    if (adding || editing != null) {
        MirrorDialog(store, editing, onDismiss = { adding = false; editing = null })
    }
    deleting?.let { mirror ->
        OrbitDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.about_mirrors_delete_title)) },
            text = { Text(stringResource(R.string.about_mirrors_delete_body)) },
            confirmButton = {
                TextButton({
                    scope.launch {
                        val error = withContext(Dispatchers.IO) { store.delete(mirror.id) }
                        if (error == null) deleting = null else actionError = error
                    }
                }, Modifier.testTag("mirror-delete")) { Text(stringResource(R.string.about_mirrors_delete)) }
            },
            dismissButton = { TextButton({ deleting = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (resetting) {
        OrbitDialog(
            onDismissRequest = { resetting = false },
            title = { Text(stringResource(R.string.about_mirrors_reset_title)) },
            text = { Text(stringResource(R.string.about_mirrors_reset_body)) },
            confirmButton = {
                TextButton({
                    scope.launch {
                        val error = withContext(Dispatchers.IO) { store.resetDefaults() }
                        if (error == null) { resetting = false; actionError = null } else actionError = error
                    }
                }, Modifier.testTag("mirrors-reset")) { Text(stringResource(R.string.about_mirrors_reset)) }
            },
            dismissButton = { TextButton({ resetting = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun MirrorDialog(store: UpdateMirrorStore, initial: UpdateMirror?, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var prefix by remember { mutableStateOf(initial?.prefix.orEmpty()) }
    var error by remember { mutableStateOf<UpdateMirrorError?>(null) }
    var saving by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<Boolean?>(null) }
    val scope = rememberCoroutineScope()
    val c = OrbitTheme.colors
    val prefixOk = UpdateMirrors.normalizePrefix(prefix) != null

    fun save() {
        if (saving || !prefixOk) return
        saving = true
        error = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                if (initial == null) store.add(name, prefix) else store.update(initial.id, name, prefix)
            }
            saving = false
            if (result == null) onDismiss() else error = result
        }
    }

    fun test() {
        if (testing) return
        val normalized = UpdateMirrors.normalizePrefix(prefix) ?: return
        testing = true
        testResult = null
        scope.launch {
            val found = withContext(Dispatchers.IO) { UpdateProbe.test(normalized) }
            if (UpdateMirrors.normalizePrefix(prefix) == normalized) testResult = found != null
            testing = false
        }
    }

    OrbitDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(stringResource(if (initial == null) R.string.about_mirrors_add else R.string.about_mirrors_edit)) },
        text = {
            Column {
                OrbitTextField(
                    name, { name = it; error = null },
                    label = { Text(stringResource(R.string.about_mirrors_name)) },
                    singleLine = true,
                    enabled = !saving,
                    modifier = Modifier.fillMaxWidth(),
                )
                OrbitTextField(
                    prefix, { prefix = it; error = null; testResult = null },
                    label = { Text(stringResource(R.string.about_mirrors_prefix)) },
                    placeholder = { Text("https://") },
                    singleLine = true,
                    isError = prefix.isNotBlank() && !prefixOk,
                    enabled = !saving,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
                if (prefix.isNotBlank() && !prefixOk) {
                    Text(
                        stringResource(R.string.about_mirrors_invalid_prefix),
                        Modifier.padding(top = 4.dp), style = OrbitType.Hint, color = c.bad,
                    )
                }
                error?.let {
                    Text(mirrorError(it), Modifier.padding(top = 8.dp), style = OrbitType.Hint, color = c.bad)
                }
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton({ test() }, enabled = prefixOk && !testing && !saving, modifier = Modifier.testTag("mirror-test")) {
                        Text(stringResource(if (testing) R.string.about_mirrors_testing else R.string.about_mirrors_test))
                    }
                    testResult?.let { ok ->
                        Text(
                            stringResource(if (ok) R.string.about_mirrors_test_ok else R.string.about_mirrors_test_fail),
                            Modifier.padding(start = 4.dp), style = OrbitType.Hint,
                            color = if (ok) c.ok else c.ink3,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton({ save() }, Modifier.testTag("mirror-save"), enabled = !saving && prefixOk) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = { TextButton({ if (!saving) onDismiss() }) { Text(stringResource(R.string.cancel)) } },
        properties = DialogProperties(dismissOnClickOutside = false),
    )
}

/** \u884c\u5c3e\u7684\u5220\u9664\u3002\u5355\u72ec\u53ef\u70b9,\u4e0d\u4f1a\u8fde\u7740\u6253\u5f00\u7f16\u8f91\u3002 */
@Composable
private fun DeleteMirrorButton(onClick: () -> Unit) {
    val label = stringResource(R.string.about_mirrors_delete)
    Box(
        Modifier.size(OrbitSize.IconButton).clip(CircleShape).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(OrbitIcons.Trash, label, Modifier.size(OrbitSize.Icon), tint = OrbitTheme.colors.ink3)
    }
}

@Composable
private fun mirrorError(error: UpdateMirrorError): String = when (error) {
    UpdateMirrorError.InvalidName -> stringResource(R.string.about_mirrors_invalid_name)
    UpdateMirrorError.InvalidPrefix -> stringResource(R.string.about_mirrors_invalid_prefix)
    UpdateMirrorError.Duplicate -> stringResource(R.string.about_mirrors_duplicate)
    UpdateMirrorError.TooMany -> stringResource(R.string.about_mirrors_too_many, UpdateMirrors.MAX)
    UpdateMirrorError.SaveFailed -> stringResource(R.string.about_mirrors_save_failed)
    UpdateMirrorError.Unreadable -> stringResource(R.string.about_mirrors_unreadable)
}
