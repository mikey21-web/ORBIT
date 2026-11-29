package com.orbit.assistant.settings.ui

import com.orbit.assistant.ui.components.OrbitDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import com.orbit.assistant.R
import com.orbit.assistant.core.remote.RelayGateway
import com.orbit.assistant.core.remote.RelayState
import com.orbit.assistant.mcp.McpRuntime
import com.orbit.assistant.settings.RelayConfig
import com.orbit.assistant.ui.components.ButtonKind
import com.orbit.assistant.ui.components.ButtonSize
import com.orbit.assistant.ui.components.FooterNote
import com.orbit.assistant.ui.components.GroupCard
import com.orbit.assistant.ui.components.InputRow
import com.orbit.assistant.ui.components.ListRow
import com.orbit.assistant.ui.components.OrbitButton
import com.orbit.assistant.ui.components.OrbitSwitch
import com.orbit.assistant.ui.components.RowActions
import com.orbit.assistant.ui.theme.OrbitIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.orbit.assistant.mcp.ui.CommandText
import com.orbit.assistant.memory.ui.Link

@Composable
internal fun RelaySection(runtime: McpRuntime, mcp: Boolean, onCopy: (String) -> Unit) {
    val config by runtime.relaySettings.config.collectAsState()
    val state by runtime.relayState.collectAsState()
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    fun change(action: suspend () -> Unit) {
        if (busy) return
        busy = true; failed = false
        scope.launch {
            try { withContext(Dispatchers.IO) { action() } }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { failed = true }
            finally { busy = false }
        }
    }
    RelayControls(config, state, busy, failed,
        onPair = { url, code -> change { runtime.pairRelay(url, code) } },
        onEnabled = { on -> change { runtime.setRelayEnabled(on) } },
        onDeviceAccess = { on -> change { runtime.setRelayDeviceAccess(on) } },
        onUnpair = { change { runtime.unpairRelay() } },
        onCopyAddress = { config.gateway?.let { onCopy(RelayGateway.parse(it).newBuilder().encodedPath(if (mcp) "/mcp" else "/").build().toString()) } },
        onCopyConfig = { change {
            runtime.relaySettings.pairing()?.let { p ->
                val text = if (mcp) McpRuntime.clientConfig(RelayGateway.parse(p.gateway).newBuilder().encodedPath("/mcp").build().toString(), runtime.settings.token())
                else "orbit connect --url ${p.gateway.removeSuffix("/")} --token-file /path/to/token"
                withContext(Dispatchers.Main) { onCopy(text) }
            }
        } }, mcp = mcp,
        onCopyToken = { change { val token = runtime.settings.token(); withContext(Dispatchers.Main) { onCopy(token) } } })
}

/** \u7eaf\u5c55\u793a\u4e0e\u7528\u6237\u52a8\u4f5c\u56de\u8c03,\u6d4b\u8bd5\u4e0d\u4f9d\u8d56\u771f\u5b9e\u7f51\u5173\u3002\u914d\u5bf9\u7801\u4e0d\u8fdb\u53ef\u6062\u590d\u72b6\u6001;\u65e7\u4ee4\u724c\u4e0d\u663e\u793a\u3002 */
@Composable
internal fun RelayControls(config: RelayConfig, state: RelayState, busy: Boolean, failed: Boolean,
    onPair: (String, String) -> Unit, onEnabled: (Boolean) -> Unit, onUnpair: () -> Unit,
    onCopyAddress: () -> Unit, onCopyConfig: () -> Unit, mcp: Boolean = true, onCopyToken: () -> Unit = {},
    onDeviceAccess: (Boolean) -> Unit = {}) {
    var gateway by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    if (!config.paired) {
        GroupCard {
            ListRow(OrbitIcons.Link, stringResource(R.string.relay_pair_title), note = stringResource(R.string.relay_pair_sub), first = true)
            InputRow(stringResource(R.string.relay_gateway), gateway, { if (!busy) gateway = it.take(2048) },
                "https://orbit.example.com", keyboard = KeyboardType.Uri, modifier = Modifier.testTag("relay-gateway"))
            InputRow(stringResource(R.string.relay_code), code, { if (!busy) code = it.take(64) },
                stringResource(R.string.relay_code_hint), secret = true, keyboard = KeyboardType.Password, modifier = Modifier.testTag("relay-code"))
            RowActions {
                OrbitButton(stringResource(if (busy) R.string.relay_busy else R.string.relay_pair), {
                    onPair(gateway.trim(), code.trim()); code = ""
                }, size = ButtonSize.Small, enabled = !busy && code.trim().length in 8..64 && runCatching { RelayGateway.parse(gateway) }.isSuccess,
                    modifier = Modifier.testTag("relay-pair"))
            }
        }
    } else {
        val status = when {
            !config.enabled -> R.string.relay_disabled
            state == RelayState.Online -> R.string.relay_online
            state == RelayState.Unauthorized -> R.string.relay_unauthorized
            state == RelayState.Incompatible -> R.string.relay_incompatible
            state == RelayState.Offline -> R.string.relay_offline
            else -> R.string.relay_connecting
        }
        GroupCard {
            ListRow(OrbitIcons.Link, stringResource(R.string.relay_enable), stringResource(status), first = true) {
                OrbitSwitch(config.enabled, onEnabled, Modifier.testTag("relay-enabled"), enabled = !busy)
            }
            ListRow(null, stringResource(R.string.relay_device_access), note = stringResource(R.string.relay_device_access_sub)) {
                OrbitSwitch(config.deviceAccess, onDeviceAccess, Modifier.testTag("relay-device-access"), enabled = !busy)
            }
            ListRow(null, stringResource(R.string.relay_gateway), config.gateway)
            RowActions {
                OrbitButton(stringResource(if (mcp) R.string.relay_copy_address else R.string.relay_copy_gateway), onCopyAddress, size = ButtonSize.Small, enabled = !busy)
                OrbitButton(stringResource(if (mcp) R.string.mcp_copy_config else R.string.mcp_copy_command), onCopyConfig, kind = ButtonKind.Tonal, size = ButtonSize.Small, enabled = !busy)
            }
            if (!mcp) RowActions {
                OrbitButton(stringResource(R.string.mcp_copy_token), onCopyToken, kind = ButtonKind.Tonal, size = ButtonSize.Small, enabled = !busy)
            }
            RowActions {
                OrbitButton(stringResource(R.string.relay_unpair), { confirm = true }, kind = ButtonKind.Text, size = ButtonSize.Small, enabled = !busy)
            }
        }
        if (!mcp) CommandText("orbit connect --url ${config.gateway!!.removeSuffix("/")} --token-file /path/to/token")
        FooterNote(stringResource(if (mcp) R.string.relay_client_help else R.string.relay_cli_help))
    }
    FooterNote(stringResource(R.string.relay_intro))
    if (failed) FooterNote(stringResource(R.string.relay_failed))
    if (confirm) OrbitDialog(onDismissRequest = { confirm = false },
        title = { Text(stringResource(R.string.relay_unpair)) }, text = { Text(stringResource(R.string.relay_unpair_body)) },
        confirmButton = { TextButton({ confirm = false; onUnpair() }) { Text(stringResource(R.string.relay_unpair)) } },
        dismissButton = { TextButton({ confirm = false }) { Text(stringResource(R.string.cancel)) } })
}
