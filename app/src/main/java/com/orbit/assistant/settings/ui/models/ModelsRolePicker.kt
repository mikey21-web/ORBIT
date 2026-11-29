package com.orbit.assistant.settings.ui.models

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.orbit.assistant.core.model.ModelRole
import com.orbit.assistant.settings.ModelOption
import com.orbit.assistant.settings.Provider
import com.orbit.assistant.settings.ProviderPresets
import com.orbit.assistant.settings.RoleChoice
import com.orbit.assistant.ui.components.FooterNote
import com.orbit.assistant.ui.components.GroupCard
import com.orbit.assistant.ui.components.GroupLabel
import com.orbit.assistant.ui.components.InputRow
import com.orbit.assistant.ui.components.ListRow
import com.orbit.assistant.ui.components.RadioRow
import com.orbit.assistant.ui.components.SearchField
import com.orbit.assistant.ui.components.TileTone
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType

class RolePickerActions(
    /** (\u670d\u52a1\u5546 id, \u6a21\u578b\u540d) */
    val pick: (String, String) -> Unit = { _, _ -> },
    /** \u624b\u586b\u7684\u6a21\u578b\u540d(\u670d\u52a1\u5546 id, \u6a21\u578b\u540d):\u5148\u8bd5\u8c03\u7528,\u901a\u4e86\u624d\u9009\u3002 */
    val pickManual: (String, String) -> Unit = { _, _ -> },
    /** \u770b\u56fe\u3001\u8f7b\u91cf\u7684\u56fa\u5b9a\u9009\u9879(\u7528\u4e3b\u6a21\u578b\u3001\u4e0d\u7528)\u3002 */
    val choose: (RoleChoice) -> Unit = {},
    /** \u9009\u4e00\u4e2a\u6a21\u578b\u7ec4\u3002 */
    val chooseGroup: (String) -> Unit = {},
    /** \u6253\u5f00\u6a21\u578b\u7ec4\u7ba1\u7406\u9875\u3002 */
    val manageGroups: () -> Unit = {},
    val addProvider: () -> Unit = {},
)

/** \u9009\u62e9\u9875\u9876\u4e0a\u7684\u56fa\u5b9a\u9009\u9879:\u770b\u56fe\u300c\u7528\u4e3b\u6a21\u578b\u300d\u300c\u4e0d\u7528\u300d,\u8f7b\u91cf\u300c\u7528\u4e3b\u6a21\u578b\u300d;\u4e3b\u6a21\u578b\u6ca1\u6709\u3002 */
internal fun fixedChoices(role: ModelRole): List<RoleChoice> = when (role) {
    ModelRole.Main -> emptyList()
    ModelRole.Vision -> listOf(RoleChoice.SameAsMain, RoleChoice.Off)
    ModelRole.Light -> listOf(RoleChoice.SameAsMain)
}

/**
 * \u9009\u62e9\u5bf9\u8bdd\u7528\u9014\uff0c\u6309\u670d\u52a1\u5546\u5206\u7ec4\u5c55\u793a\u53ef\u9009\u6a21\u578b\u3002\u770b\u56fe\u3001\u8f7b\u91cf\u8fd8\u63d0\u4f9b\u56fa\u5b9a\u9009\u9879\u3002
 * \u9009\u4e3b\u6a21\u578b\u65f6\u5148\u8bd5\u8c03\u7528(\u89c1 [ModelSetupViewModel.pick]),\u8fdb\u5ea6\u548c\u539f\u56e0\u663e\u793a\u5728\u90a3\u4e00\u5bb6\u4e0b\u9762\u3002
 */
@Composable
fun RolePickerContent(ui: ModelSetupUi, role: ModelRole, actions: RolePickerActions, onBack: () -> Unit,
    titleOverride: String? = null, hintOverride: String? = null,
    pickedOverride: ((String, String) -> Boolean)? = null,
    exclude: ((String, String) -> Boolean)? = null,
    clearAction: (() -> Unit)? = null, clearSelected: Boolean = false,
) {
    val c = OrbitTheme.colors
    val providers = ui.providers
    val groups = providers.map { p -> p to ui.options(p) }
    Page(titleOverride ?: ModelsCopy.roleName(role), onBack) {
        val hint = hintOverride ?: ModelsCopy.roleHint(role)
        if (hint.isNotEmpty()) {
            Text(hint, Modifier.padding(top = 4.dp, bottom = 12.dp), style = OrbitType.Body, color = c.ink2)
        }
        if (ui.groups.isNotEmpty()) {
            GroupLabel(ModelsCopy.GROUPS)
            GroupCard {
                ui.groups.forEachIndexed { i, g ->
                    val ok = ui.usable(g, role)
                    RadioRow(
                        g.name, selected = ui.roles[role] == RoleChoice.Group(g.id),
                        onClick = { if (ok) actions.chooseGroup(g.id) }, first = i == 0, enabled = ok,
                        subtitle = if (ok) ModelsCopy.groupCount(g.enabledMembers.size)
                        else if (role == ModelRole.Vision) ModelsCopy.GROUP_VISION_NEEDS_EYES else ModelsCopy.GROUP_MAIN_NEEDS_TOOLS,
                    )
                }
            }
            GroupCard(Modifier.padding(top = 8.dp)) {
                ListRow(OrbitIcons.Plus, ModelsCopy.GROUPS, first = true, titleColor = c.accent, tone = TileTone.Accent, onClick = actions.manageGroups)
            }
        }
        val fixed = fixedChoices(role)
        if (fixed.isNotEmpty()) {
            GroupCard {
                fixed.forEachIndexed { i, choice ->
                    RadioRow(
                        ModelsCopy.choiceTitle(choice), selected = ui.roles[role] == choice, onClick = { actions.choose(choice) },
                        subtitle = ModelsCopy.choiceNote(role, choice), first = i == 0,
                    )
                }
            }
        }
        if (clearAction != null) {
            GroupCard {
                RadioRow(ModelsCopy.FALLBACK_CLEAR, selected = clearSelected, onClick = clearAction, first = true)
            }
        }
        ModelPickerRows(
            groups = groups,
            pick = actions.pick,
            isSelected = { providerId, model -> pickedOverride?.invoke(providerId, model) ?: ui.picked(role, providerId, model) },
            forVision = role == ModelRole.Vision,
            exclude = exclude,
            pickManual = actions.pickManual,
            manualState = ui.manualPick,
            listing = ui.listing,
        )
        if (providers.isEmpty()) FooterNote(ModelsCopy.ROLE_EMPTY)
        GroupCard(Modifier.padding(top = 8.dp)) {
            ListRow(OrbitIcons.Plus, ModelsCopy.ADD_PROVIDER, first = true, titleColor = c.accent, tone = TileTone.Accent, onClick = actions.addProvider)
        }
        FooterNote(ModelsCopy.PICKER_NOTE)
    }
}

/** \u6309\u670d\u52a1\u5546\u5206\u7ec4\u7684\u5355\u9009\u5217\u8868\u3002 */
@Composable
internal fun ModelPickerRows(
    groups: List<Pair<Provider, List<ModelOption>>>,
    pick: (String, String) -> Unit,
    isSelected: (String, String) -> Boolean,
    forVision: Boolean = false,
    exclude: ((String, String) -> Boolean)? = null,
    pickManual: ((String, String) -> Unit)? = null,
    manualState: Map<String, ListState> = emptyMap(),
    listing: Map<String, ListState> = emptyMap(),
) {
    val c = OrbitTheme.colors
    var filter by rememberSaveable { mutableStateOf("") }
    val q = filter.trim()
    if (groups.sumOf { it.second.size } > FILTER_FROM) {
        GroupLabel(ModelsCopy.PICK_FROM, Modifier.padding(top = 8.dp))
        Box(Modifier.padding(bottom = 4.dp)) {
            SearchField(filter, { filter = it }, ModelsCopy.FILTER_HINT, Modifier.testTag("model-filter"))
        }
    }
    var anyShown = false
    groups.forEach { (provider, options) ->
        val shown = options.filter { (q.isEmpty() || it.id.contains(q, ignoreCase = true)) && exclude?.invoke(provider.id, it.id) != true }
        if (shown.isEmpty() && (q.isNotEmpty() || pickManual == null)) return@forEach
        anyShown = true
        GroupLabel(ModelsCopy.providerName(provider))
        val manual = manualState[provider.id]
        GroupCard {
            shown.take(PICK_AT_MOST).forEachIndexed { i, option ->
                RadioRow(
                    option.id, selected = isSelected(provider.id, option.id),
                    onClick = { pick(provider.id, option.id) }, first = i == 0,
                    enabled = manual != ListState.Running, titleStyle = ModelIdStyle,
                    below = { Tags(option, forVision = forVision) },
                )
            }
            if (pickManual != null) {
                ManualModel(provider, manual, first = shown.isEmpty()) { pickManual(provider.id, it) }
            }
        }
        val state = listing[provider.id]
        when {
            manual is ListState.Failed -> FooterNote(manual.message, Modifier.testTag("manual-model-failed"), color = c.bad)
            // \u9009\u4e3b\u6a21\u578b\u5148\u8bd5\u8c03\u7528;\u624b\u586b\u90a3\u4e00\u884c\u81ea\u5df1\u663e\u793a\u8fdb\u5ea6
            manual == ListState.Running && shown.isNotEmpty() -> FooterNote(ModelSetupCopy.TESTING, Modifier.testTag("pick-probe-running"))
            state == ListState.Running -> FooterNote(ModelsCopy.LISTING)
            state is ListState.Failed -> FooterNote(ModelSetupCopy.failed(state.message), color = c.bad)
            shown.size > PICK_AT_MOST -> FooterNote(ModelsCopy.more(shown.size - PICK_AT_MOST))
        }
    }
    if (q.isNotEmpty() && !anyShown) FooterNote(ModelsCopy.NO_MATCH)
}

/** \u624b\u586b\u5217\u8868\u91cc\u627e\u4e0d\u5230\u7684\u6a21\u578b\u540d\uff0c\u7531\u8c03\u7528\u65b9\u5904\u7406\u63d0\u4ea4;[state] \u662f\u8fdb\u5ea6(\u8bbe\u4e3b\u6a21\u578b\u65f6\u5148\u8bd5\u8c03\u7528)\u3002 */
@Composable
internal fun ManualModel(p: Provider, state: ListState?, first: Boolean, onUse: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    val running = state == ListState.Running
    val enabled = name.isNotBlank() && !running
    val example = ModelSetupCopy.modelExample(ProviderPresets.forHost(p.baseUrl)?.kind ?: p.kind)
    InputRow(ModelsCopy.MODEL_NAME, name, { name = it }, example, first = first, modifier = Modifier.testTag("manual-model")) {
        Text(
            if (running) ModelSetupCopy.TESTING else ModelsCopy.USE, Modifier.clickable(enabled = enabled) { onUse(name.trim()) }.testTag("manual-model-use"),
            style = OrbitType.Label, color = if (enabled) OrbitTheme.colors.accent else OrbitTheme.colors.ink3,
        )
    }
}

private const val FILTER_FROM = 8
private const val PICK_AT_MOST = 80

/** \u670d\u52a1\u5546\u8be6\u60c5\u91cc\u6700\u591a\u653e\u51e0\u4e2a\u6a21\u578b;\u5176\u4f59\u8fdb\u300c\u5168\u90e8\u6a21\u578b\u300d\u9875\u3002 */
internal const val MODEL_PREVIEW = 3

// ---------- \u4e00\u4e2a\u670d\u52a1\u5546 ----------
