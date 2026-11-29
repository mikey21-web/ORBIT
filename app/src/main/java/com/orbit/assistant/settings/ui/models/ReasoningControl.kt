package com.orbit.assistant.settings.ui.models

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.orbit.assistant.R
import com.orbit.assistant.core.model.ModelRole
import com.orbit.assistant.settings.ReasoningOptions
import com.orbit.assistant.settings.RoleChoice
import com.orbit.assistant.ui.components.FooterNote
import com.orbit.assistant.ui.components.OrbitDialog
import com.orbit.assistant.ui.components.RowChevron
import com.orbit.assistant.ui.components.RadioRow
import com.orbit.assistant.ui.theme.OrbitShapes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.draw.clip
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType

/** \u6bcf\u4e2a\u7528\u9014\u81ea\u5df1\u7684\u6863\u4f4d;\u8ddf\u968f\u4e3b\u6a21\u578b\u65f6\u8bf4\u660e\u7ee7\u627f,\u663e\u5f0f\u9009\u540c\u4e00\u4e2a\u6a21\u578b\u4ecd\u80fd\u72ec\u7acb\u8bbe\u7f6e\u3002 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReasoningControl(ui: ModelSetupUi, role: ModelRole, modifier: Modifier = Modifier, onSelect: (String?) -> Unit) {
    val cfg = ui.configFor(role) ?: return
    val listed = ui.providerOf(cfg)?.models?.firstOrNull { it.id == cfg.model }
    val options = ReasoningOptions.of(cfg, listed) ?: return
    val selected = ui.roles.reasoningEffort(role)
    if (options.levels.isEmpty() && selected == null) return
    if (ui.roles[role] == RoleChoice.SameAsMain) {
        FooterNote(stringResource(R.string.model_reasoning_inherit), modifier)
        return
    }
    var open by remember(role, cfg.providerId, cfg.model) { mutableStateOf(false) }
    ModelOptionButton(
        stringResource(R.string.model_reasoning_title, reasoningLabel(selected)),
        "reasoning-${role.name.lowercase()}", modifier,
    ) { open = true }
    if (open) OrbitDialog(
        onDismissRequest = { open = false },
        title = { Text(stringResource(R.string.model_reasoning_title, ModelsCopy.roleName(role))) },
        text = {
            val c = OrbitTheme.colors
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // \u6863\u4f4d\u662f\u4e00\u7ec4\u5355\u9009,\u653e\u5728\u6d45\u5e95\u5757\u91cc;\u8bf4\u660e\u6536\u6210\u4e0b\u9762\u7684\u5c0f\u5b57
                Column(Modifier.fillMaxWidth().clip(OrbitShapes.Button).background(c.fill)) {
                    (listOf<String?>(null) + options.levels).forEachIndexed { i, effort ->
                        RadioRow(reasoningLabel(effort), selected == effort, {
                            onSelect(effort)
                            open = false
                        }, first = i == 0, modifier = Modifier.testTag("reasoning-option-${effort ?: "default"}"))
                    }
                }
                val notes = listOfNotNull(
                    stringResource(R.string.model_reasoning_note),
                    if (!options.fromProvider) stringResource(R.string.model_reasoning_unknown) else null,
                )
                if (selected != null && selected !in options.levels) Text(stringResource(R.string.model_reasoning_unavailable), style = OrbitType.Hint, color = c.warn)
                Text(notes.joinToString("\n"), style = OrbitType.Hint, color = c.ink3)
            }
        },
        confirmButton = { TextButton(onClick = { open = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

/** \u5361\u7247\u4e0b\u65b9\u7684\u8f7b\u91cf\u8bbe\u7f6e\u5165\u53e3\uff1a\u6ca1\u6709\u989d\u5916\u8868\u683c\u6216\u5e95\u8272\uff0c\u4fdd\u7559\u8db3\u591f\u7684\u70b9\u51fb\u9ad8\u5ea6\u3002 */
@Composable
internal fun ModelOptionButton(text: String, tag: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier.height(44.dp).clickable(onClick = onClick).testTag(tag).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Text(
            text, Modifier.weight(1f), style = OrbitType.Hint, color = OrbitTheme.colors.ink2,
            textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        RowChevron()
    }
}

internal fun hasReasoningAction(ui: ModelSetupUi, role: ModelRole): Boolean {
    if (ui.roles[role] == RoleChoice.SameAsMain) return false
    val cfg = ui.configFor(role) ?: return false
    val listed = ui.providerOf(cfg)?.models?.firstOrNull { it.id == cfg.model }
    val options = ReasoningOptions.of(cfg, listed) ?: return false
    return options.levels.isNotEmpty() || ui.roles.reasoningEffort(role) != null
}

@Composable
private fun reasoningLabel(effort: String?): String = when (effort) {
    null -> stringResource(R.string.model_reasoning_default)
    "none" -> stringResource(R.string.model_reasoning_none)
    "minimal" -> stringResource(R.string.model_reasoning_minimal)
    "low" -> stringResource(R.string.model_reasoning_low)
    "medium" -> stringResource(R.string.model_reasoning_medium)
    "high" -> stringResource(R.string.model_reasoning_high)
    "xhigh" -> stringResource(R.string.model_reasoning_xhigh)
    "max" -> stringResource(R.string.model_reasoning_max)
    else -> effort
}
