package com.orbit.assistant.device.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import com.orbit.assistant.R
import com.orbit.assistant.core.device.CredentialKind
import com.orbit.assistant.core.device.DeviceCredential
import com.orbit.assistant.settings.DeviceAccessSettings
import com.orbit.assistant.ui.components.ButtonKind
import com.orbit.assistant.ui.components.ButtonSize
import com.orbit.assistant.ui.components.FooterNote
import com.orbit.assistant.ui.components.GroupCard
import com.orbit.assistant.ui.components.GroupLabel
import com.orbit.assistant.ui.components.InputRow
import com.orbit.assistant.ui.components.ListRow
import com.orbit.assistant.ui.components.OrbitButton
import com.orbit.assistant.ui.components.OrbitSwitch
import com.orbit.assistant.ui.components.RadioRow
import com.orbit.assistant.ui.components.RowActions
import com.orbit.assistant.ui.components.TileTone
import com.orbit.assistant.ui.theme.OrbitIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * \u7535\u8111\u8fde\u63a5\u9875\u4e2d\u7684\u4e3b\u5c4f\u51c6\u5907\u8bbe\u7f6e;[localTasks] \u4e3a true \u65f6\u53d8\u4f53\u4e3a\u300c\u4efb\u52a1\u8fd0\u884c\u300d\u9875\u7684\u672c\u673a\u4efb\u52a1\u5f00\u5173:
 * \u7ec4\u540d/\u5f00\u5173\u884c/\u811a\u6ce8\u6362\u672c\u673a\u4efb\u52a1\u6587\u6848,\u7ed1\u5b9a\u7684\u662f\u72ec\u7acb\u7684 localEnabled \u5f00\u5173;\u51ed\u636e\u7f16\u8f91\u533a\u4e24\u4e2a\u53d8\u4f53\u6574\u6bb5\u5171\u7528\u3002
 * \u65b0\u51ed\u636e\u4e0d\u8fdb\u53ef\u6062\u590d\u72b6\u6001,\u4e0d\u663e\u793a\u65e7\u51ed\u636e;\u7f16\u8f91\u65f6\u7981\u6b62\u622a\u5c4f\u3002
 */
@Composable
fun DeviceAccessSection(settings: DeviceAccessSettings, localTasks: Boolean = false) {
    val config by settings.config.collectAsState()
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf(false) }
    var kind by remember { mutableStateOf(CredentialKind.Pin) }
    var value by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val window = LocalContext.current.activity()?.window
    DisposableEffect(editing, window) {
        val alreadySecure = window?.attributes?.flags?.and(WindowManager.LayoutParams.FLAG_SECURE) != 0
        if (editing) window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { if (editing && !alreadySecure) window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
    fun change(action: () -> Unit, done: () -> Unit = {}) {
        if (busy) return
        busy = true
        failed = false
        scope.launch {
            try { withContext(Dispatchers.IO) { action() }; done() }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { failed = true }
            finally { busy = false }
        }
    }
    fun closeEditor() { value = ""; repeat = ""; editing = false }

    GroupLabel(stringResource(if (localTasks) R.string.device_local_group else R.string.device_access_group))
    GroupCard {
        ListRow(if (localTasks) OrbitIcons.Phone else OrbitIcons.Desktop,
            stringResource(if (localTasks) R.string.device_local_title else R.string.device_access_title),
            note = stringResource(if (localTasks) R.string.device_local_sub else R.string.device_access_sub), first = true) {
            OrbitSwitch(if (localTasks) config.localEnabled else config.enabled,
                { on -> change({ if (localTasks) settings.setLocalEnabled(on) else settings.setEnabled(on) }) },
                Modifier.testTag(if (localTasks) "device-access-local-enabled" else "device-access-enabled"), enabled = !busy)
        }
        val subtitle = when {
            config.blocked -> R.string.device_access_blocked
            config.kind == CredentialKind.Pin -> R.string.device_access_pin_saved
            config.kind == CredentialKind.Password -> R.string.device_access_password_saved
            else -> R.string.device_access_no_credential
        }
        ListRow(OrbitIcons.Key, stringResource(R.string.device_access_credential), stringResource(subtitle),
            tone = if (config.blocked) TileTone.Bad else TileTone.Neutral,
            onClick = { if (!busy) { kind = config.kind ?: CredentialKind.Pin; editing = true } })
        if (config.kind != null && !editing) RowActions {
            OrbitButton(stringResource(R.string.device_access_clear), { change({ settings.clearCredential() }) }, kind = ButtonKind.Tonal, size = ButtonSize.Small, enabled = !busy)
        }
    }
    FooterNote(stringResource(if (localTasks) R.string.device_local_foot else R.string.device_access_foot))
    if (editing) {
        GroupCard {
            RadioRow(stringResource(R.string.device_access_pin), kind == CredentialKind.Pin, first = true,
                onClick = { kind = CredentialKind.Pin; value = ""; repeat = "" }, enabled = !busy)
            RadioRow(stringResource(R.string.device_access_password), kind == CredentialKind.Password,
                onClick = { kind = CredentialKind.Password; value = ""; repeat = "" }, enabled = !busy)
            InputRow(stringResource(R.string.device_access_value), value, { if (!busy) value = it.take(64) },
                stringResource(R.string.device_access_value_hint), secret = true,
                keyboard = if (kind == CredentialKind.Pin) KeyboardType.NumberPassword else KeyboardType.Password,
                modifier = Modifier.testTag("device-access-credential"))
            InputRow(stringResource(R.string.device_access_repeat), repeat, { if (!busy) repeat = it.take(64) },
                stringResource(R.string.device_access_repeat_hint), secret = true,
                keyboard = if (kind == CredentialKind.Pin) KeyboardType.NumberPassword else KeyboardType.Password,
                modifier = Modifier.testTag("device-access-repeat"))
            RowActions {
                OrbitButton(stringResource(R.string.device_access_save), {
                    val k = kind; val v = value
                    change({ settings.setCredential(k, v) }, ::closeEditor)
                }, size = ButtonSize.Small, enabled = !busy && value == repeat && DeviceCredential.valid(kind, value.toCharArray()))
                OrbitButton(stringResource(R.string.cancel), ::closeEditor, kind = ButtonKind.Tonal, size = ButtonSize.Small, enabled = !busy)
            }
        }
        FooterNote(stringResource(if (kind == CredentialKind.Pin) R.string.device_access_pin_hint else R.string.device_access_password_hint))
    }
    if (failed) FooterNote(stringResource(R.string.device_access_save_failed))
}

private fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.takeIf { it !== this }?.activity()
    else -> null
}
