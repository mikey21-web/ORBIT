package com.orbit.assistant.settings.ui.models

import com.orbit.assistant.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import com.orbit.assistant.ui.components.OrbitDialog
import com.orbit.assistant.ui.components.OrbitTextField
import androidx.compose.foundation.layout.padding
import com.orbit.assistant.ui.theme.OrbitShapes
import com.orbit.assistant.ui.components.InputRow
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.orbit.assistant.core.model.ModelRole
import com.orbit.assistant.settings.ModelContextSettings
import com.orbit.assistant.settings.MODEL_READ_TIMEOUT_SECONDS
import com.orbit.assistant.settings.ModelOption
import com.orbit.assistant.settings.ProviderConfig
import com.orbit.assistant.settings.RoleChoice
import com.orbit.assistant.ui.components.CapabilityTag
import com.orbit.assistant.ui.components.TagTone
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType

internal fun hasModelContextControl(ui: ModelSetupUi, role: ModelRole): Boolean =
    (ui.roles[role] is RoleChoice.Model || ui.roles[role] is RoleChoice.Group) && ui.configFor(role) != null

@Composable
internal fun ModelContextControl(ui: ModelSetupUi, role: ModelRole,
    onSave: (String, ModelContextSettings) -> Boolean, modifier: Modifier = Modifier,
) {
    // \u5177\u4f53\u6a21\u578b\u548c\u7ec4\u90fd\u80fd\u8bbe;\u7ec4\u5148\u7ed9\u6392\u5728\u6700\u524d\u7684\u6210\u5458,\u6210\u5458\u7ea7\u8bbe\u7f6e\u5728\u7ec4\u7f16\u8f91\u9875
    if (ui.roles[role] !is RoleChoice.Model && ui.roles[role] !is RoleChoice.Group) return
    val cfg = ui.configFor(role) ?: return
    val saved = ui.providerOf(cfg)?.contextSettings?.get(cfg.model) ?: ModelContextSettings()
    var open by rememberSaveable(cfg.id) { mutableStateOf(false) }
    ModelOptionButton(stringResource(R.string.model_context_title), "context-${role.name.lowercase()}", modifier) { open = true }
    if (!open) return
    ModelContextDialog(cfg, saved, "context", { settings -> onSave(cfg.id, settings) }) {
        open = false
    }
}

/** \u4e00\u4e2a\u6a21\u578b\u914d\u7f6e\u7684\u4e0a\u4e0b\u6587\u7a97\u53e3/\u538b\u7f29\u89e6\u53d1\u70b9;\u7528\u9014\u9875\u548c\u7ec4\u7f16\u8f91\u9875\u5171\u7528\u3002[onSave] \u8fd4\u56de false \u65f6\u7559\u5728\u5bf9\u8bdd\u6846\u4e0a\u8bf4\u660e\u3002 */
@Composable
internal fun ModelContextDialog(
    cfg: ProviderConfig, saved: ModelContextSettings, tagPrefix: String,
    onSave: (ModelContextSettings) -> Boolean, onDismiss: () -> Unit,
) {
    var window by rememberSaveable(cfg.id) { mutableStateOf(saved.windowTokens?.toString().orEmpty()) }
    var trigger by rememberSaveable(cfg.id) { mutableStateOf(saved.triggerTokens?.toString().orEmpty()) }
    var readTimeout by rememberSaveable(cfg.id) { mutableStateOf(saved.readTimeoutSeconds?.toString().orEmpty()) }
    var saveFailed by remember { mutableStateOf(false) }
    fun positiveInt(text: String) = text.trim().takeIf { it.all { c -> c in '0'..'9' } }?.toIntOrNull()?.takeIf { it > 0 }
    val settings = ModelContextSettings(positiveInt(window), positiveInt(trigger),
        positiveInt(readTimeout)?.takeIf { it in MODEL_READ_TIMEOUT_SECONDS })
    val modelWindow = cfg.capabilities.contextTokens
    val limits = settings.limits(modelWindow)
    val badWindow = window.isNotBlank() && settings.windowTokens == null
    val badTrigger = trigger.isNotBlank() && (settings.triggerTokens == null || (!badWindow && settings.triggerTokens != limits.trigger))
    val badReadTimeout = readTimeout.isNotBlank() && settings.readTimeoutSeconds == null
    val keyboard = KeyboardOptions(keyboardType = KeyboardType.Number)
    OrbitDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.imePadding(),
        title = { Text(stringResource(R.string.model_context_title)) },
        text = {
            val c = OrbitTheme.colors
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${cfg.model} · ${stringResource(R.string.model_context_note)}", style = OrbitType.Hint, color = c.ink3)
                // \u4e09\u4e2a\u6570\u4e00\u7ec4\u653e\u5728\u6d45\u5e95\u5757\u91cc,\u548c\u8bbe\u7f6e\u9875\u7684\u8f93\u5165\u884c\u540c\u4e00\u5957;\u7559\u7a7a\u7528\u81ea\u52a8\u503c,\u5360\u4f4d\u91cc\u5199\u7740\u81ea\u52a8\u503c\u662f\u591a\u5c11
                Column(Modifier.fillMaxWidth().clip(OrbitShapes.Button).background(c.fill)) {
                    InputRow(stringResource(R.string.model_context_window), window, { window = it; saveFailed = false },
                        modelWindow.toString(), first = true, keyboard = KeyboardType.Number,
                        labelWidth = 150.dp, modifier = Modifier.testTag("$tagPrefix-window"))
                    InputRow(stringResource(R.string.model_context_trigger), trigger, { trigger = it; saveFailed = false },
                        limits.trigger.toString(), keyboard = KeyboardType.Number,
                        labelWidth = 150.dp, modifier = Modifier.testTag("$tagPrefix-trigger"))
                    InputRow(stringResource(R.string.model_context_read_timeout), readTimeout, { readTimeout = it; saveFailed = false },
                        "120", keyboard = KeyboardType.Number,
                        labelWidth = 150.dp, modifier = Modifier.testTag("context-read-timeout"))
                }
                val problem = when {
                    badWindow || badTrigger -> stringResource(R.string.model_context_integer)
                    badReadTimeout -> "${stringResource(R.string.model_context_integer)} (1–${MODEL_READ_TIMEOUT_SECONDS.last})"
                    saveFailed -> stringResource(R.string.model_context_save_failed)
                    else -> null
                }
                if (problem != null) Text(problem, style = OrbitType.Hint, color = c.bad)
                if (!badWindow && (trigger.isBlank() || settings.triggerTokens != null)) Text(
                    stringResource(R.string.model_context_effective, limits.window, limits.trigger) +
                        if (limits.usable > 0) " · " + stringResource(R.string.model_context_range, limits.minTrigger.coerceAtLeast(1), limits.usable) else "",
                    Modifier.testTag("$tagPrefix-effective"), style = OrbitType.Hint, color = c.ink3)
                Text(stringResource(R.string.reset), Modifier.clip(OrbitShapes.Chip)
                    .clickable { window = ""; trigger = ""; readTimeout = ""; saveFailed = false }
                    .padding(vertical = 6.dp), style = OrbitType.Label, color = c.ink2)
            }
        },
        confirmButton = { TextButton(onClick = {
            if (onSave(settings)) onDismiss() else saveFailed = true
        }, enabled = !badWindow && !badTrigger && !badReadTimeout, modifier = Modifier.testTag("$tagPrefix-save")) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** \u6a21\u578b\u7684\u80fd\u529b\u6807\u7b7e;[accent] \u4e3a\u5047\u65f6\u4e00\u5f8b\u4e2d\u6027\u8272(\u5217\u8868\u884c\u91cc\u5f3a\u8c03\u8272\u7559\u7ed9\u300c\u5728\u7528\u300d\u7684\u80f6\u56ca)\u3002 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Tags(o: ModelOption, forVision: Boolean = false, accent: Boolean = true) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        ModelSetupCopy.tags(o, forVision).forEach { (text, strong) -> CapabilityTag(text, if (strong && accent) TagTone.Accent else TagTone.Neutral) }
    }
}

internal val ModelIdStyle = OrbitType.Value.copy(fontWeight = FontWeight.Medium, fontFamily = FontFamily.Monospace)
