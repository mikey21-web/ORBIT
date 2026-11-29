package com.orbit.assistant.settings.ui

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.orbit.assistant.R
import com.orbit.assistant.cap.phone.PhoneServices
import com.orbit.assistant.cap.phone.setup.RootControl
import com.orbit.assistant.core.device.shell.RootGrant
import com.orbit.assistant.ui.components.FooterNote
import com.orbit.assistant.ui.components.GroupCard
import com.orbit.assistant.ui.components.GroupLabel
import com.orbit.assistant.ui.components.ListRow
import com.orbit.assistant.ui.components.OrbitDialog
import com.orbit.assistant.ui.components.OrbitSwitch
import com.orbit.assistant.ui.components.PageScaffold
import com.orbit.assistant.ui.components.RowValue
import com.orbit.assistant.ui.components.TileTone
import com.orbit.assistant.ui.components.ValueTone
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.settings.ui.models.refresh

/** \u8bbe\u7f6e › \u9ad8\u7ea7\u4e0e\u5176\u4ed6 › Root\u3002\u53ea\u6709\u9ad8\u7ea7\u9875\u68c0\u6d4b\u5230 su \u624d\u80fd\u8fdb\u5165;\u6253\u5f00\u65f6\u518d\u5237\u65b0\u4e00\u6b21\u80fd\u529b\u3002 */
@Composable
fun RootScreen(helperRow: Boolean, onBack: () -> Unit) {
    val context = LocalContext.current
    val root = remember { PhoneServices.of(context).shellManager.root }
    LaunchedEffect(Unit) { root.refresh() }
    val state by root.state.collectAsState()
    PageScaffold(PhoneSetupCopy.ROOT_GROUP, onBack) {
        if (state.suPresent) RootSection(state, helperRow, root::requestStart, root::setCommands)
    }
}

/** \u81ea\u52a8\u542f\u52a8\u6ca1\u6709\u5f00\u5173;\u9996\u6b21\u6216\u5931\u8d25\u540e\u70b9\u90a3\u4e00\u884c\u660e\u786e\u8bf7\u6c42\u3002Root \u547d\u4ee4\u5f00\u5173\u5f00\u542f\u524d\u5148\u5c55\u793a\u9ad8\u98ce\u9669\u786e\u8ba4\u3002 */
@Composable
fun RootSection(
    state: RootControl.State,
    helperRow: Boolean,
    onRequestStart: () -> Unit,
    onCommands: (Boolean) -> Unit,
) {
    var warn by remember { mutableStateOf(false) }
    val commandsTo = { on: Boolean -> if (on) warn = true else onCommands(false) }
    GroupCard {
        ListRow(
            OrbitIcons.Key, PhoneSetupCopy.ROOT_STATUS_TITLE, PhoneSetupCopy.rootStatusLine(state.startGrant), first = true,
        ) { RowValue(PhoneSetupCopy.ROOT_AVAILABLE, if (state.startGrant == RootGrant.Granted) ValueTone.Ok else ValueTone.Plain) }
    }
    if (helperRow) {
        GroupLabel(stringResource(R.string.settings_phone_ops))
        GroupCard {
            val request = state.startGrant != RootGrant.Granted && state.startGrant != RootGrant.Pending
            ListRow(
                OrbitIcons.Refresh, PhoneSetupCopy.ROOT_START, PhoneSetupCopy.rootStartLine(state.startGrant), first = true,
                tone = if (state.startGrant == RootGrant.Denied || state.startGrant == RootGrant.NoAnswer) TileTone.Warn else TileTone.Neutral,
                onClick = if (request) onRequestStart else null,
            ) { RowValue(PhoneSetupCopy.ROOT_AUTO, if (state.startGrant == RootGrant.Granted) ValueTone.Ok else ValueTone.Plain) }
        }
        FooterNote(PhoneSetupCopy.ROOT_NOTE)
    }
    GroupLabel(PhoneSetupCopy.ROOT_COMMANDS_GROUP)
    GroupCard {
        ListRow(
            OrbitIcons.Terminal, PhoneSetupCopy.ROOT_COMMANDS, PhoneSetupCopy.rootCommandsLine(state.commands, state.commandsGrant), first = true,
            tone = if (state.commands) TileTone.Warn else TileTone.Neutral,
            onClick = if (state.commandsGrant == RootGrant.Pending) null else ({ commandsTo(!state.commands) }),
        ) {
            OrbitSwitch(
                state.commands,
                if (state.commandsGrant == RootGrant.Pending) ({ _ -> }) else commandsTo,
                Modifier.testTag("root-commands"),
            )
        }
    }
    FooterNote(PhoneSetupCopy.ROOT_COMMANDS_NOTE)
    if (warn) {
        OrbitDialog(
            onDismissRequest = { warn = false },
            title = { Text(PhoneSetupCopy.ROOT_COMMANDS_TITLE) },
            text = { Text(PhoneSetupCopy.ROOT_COMMANDS_WARNING) },
            confirmButton = {
                TextButton({ warn = false; onCommands(true) }) { Text(PhoneSetupCopy.ROOT_COMMANDS_CONFIRM, color = OrbitTheme.colors.bad) }
            },
            dismissButton = { TextButton({ warn = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}
