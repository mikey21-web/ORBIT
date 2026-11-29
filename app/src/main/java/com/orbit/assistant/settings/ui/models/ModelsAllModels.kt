package com.orbit.assistant.settings.ui.models

import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import com.orbit.assistant.ui.components.OrbitDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.orbit.assistant.core.model.ModelRole
import com.orbit.assistant.core.model.OpenAiServiceTier
import com.orbit.assistant.settings.ModelOption
import com.orbit.assistant.settings.ModelOptions
import com.orbit.assistant.settings.Provider
import com.orbit.assistant.ui.components.BarIconButton
import com.orbit.assistant.ui.components.OrbitSwitch
import com.orbit.assistant.ui.components.FooterNote
import com.orbit.assistant.ui.components.GroupCard
import com.orbit.assistant.ui.components.Hairline
import com.orbit.assistant.ui.components.ListRow
import com.orbit.assistant.ui.components.PageBackground
import com.orbit.assistant.ui.components.PillTone
import com.orbit.assistant.ui.components.RadioRow
import com.orbit.assistant.ui.components.RowChevron
import com.orbit.assistant.ui.components.RowValue
import com.orbit.assistant.ui.components.SearchField
import com.orbit.assistant.ui.components.StatusPill
import com.orbit.assistant.ui.components.TopBar
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitRadius
import com.orbit.assistant.ui.theme.OrbitShapes
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType

/**
 * \u300c<\u670d\u52a1\u5546> · \u5168\u90e8\u6a21\u578b\u300d:\u641c\u7d22\u6846\u56fa\u5b9a\u5728\u9876\u680f\u4e0b\u9762,\u5217\u8868\u53ea\u5728\u4e0b\u9762\u6eda(\u6a21\u578b\u591a\u65f6\u6309\u9700\u6392\u7248);\u53f3\u4e0a\u89d2\u5237\u65b0\u91cd\u65b0\u5217\u4e00\u6b21\u3002
 * \u70b9\u6a21\u578b\u540c\u6837\u5f39\u51fa\u300c\u7528\u4f5c\u300d\u3002
 */
@Composable
fun AllModelsContent(ui: ModelSetupUi, p: Provider, actions: ProviderDetailActions, onBack: () -> Unit) {
    val c = OrbitTheme.colors
    var filter by rememberSaveable { mutableStateOf("") }
    var using by remember { mutableStateOf<String?>(null) }
    val state = ui.listing[p.id]
    val all = ui.sortedOptions(p)
    val q = filter.trim()
    val shown = all.filter { q.isEmpty() || it.id.contains(q, ignoreCase = true) }
    PageBackground {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars).windowInsetsPadding(WindowInsets.ime)) {
            TopBar(ModelsCopy.allModelsTitle(ModelsCopy.providerName(p)), OrbitIcons.Back, onBack, stringResource(R.string.back), right = {
                BarIconButton(OrbitIcons.Refresh, ModelsCopy.REFRESH, actions.refresh, enabled = state != ListState.Running)
            })
            Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 10.dp)) {
                SearchField(filter, { filter = it }, ModelsCopy.FILTER_HINT, Modifier.testTag("all-models-filter"))
            }
            when (state) {
                ListState.Running -> FooterNote(ModelsCopy.LISTING)
                is ListState.Failed -> FooterNote(ModelSetupCopy.failed(state.message), color = c.bad)
                else -> Unit
            }
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
                itemsIndexed(shown, key = { _, o -> o.id }) { i, o ->
                    Box(Modifier.fillMaxWidth().clip(rowShape(i, shown.size)).background(c.surface)) {
                        ModelListRow(o, ui.rolesOf(p.id, o.id), first = i == 0) { using = o.id }
                    }
                }
                item {
                    FooterNote(
                        if (q.isNotEmpty() && shown.isEmpty()) ModelsCopy.NO_MATCH else ModelsCopy.allModelsNote(all.size),
                        Modifier.padding(top = 10.dp),
                    )
                    GroupCard { ManualModel(p, state = null, first = true) { using = it } }
                }
            }
        }
    }
    using?.let { model -> UseAsSheet(ui, p, model, actions, onDismiss = { using = null }) }
}

/** \u4e00\u5f20\u5361\u62c6\u6210\u61d2\u52a0\u8f7d\u7684\u884c\u65f6,\u6bcf\u884c\u7684\u5706\u89d2:\u9996\u884c\u4e0a\u5706\u3001\u672b\u884c\u4e0b\u5706\u3002 */
private fun rowShape(i: Int, n: Int): RoundedCornerShape {
    val r = OrbitRadius.Card
    return RoundedCornerShape(topStart = if (i == 0) r else 0.dp, topEnd = if (i == 0) r else 0.dp,
        bottomStart = if (i == n - 1) r else 0.dp, bottomEnd = if (i == n - 1) r else 0.dp)
}

/** \u6a21\u578b\u4e00\u884c:\u6a21\u578b\u540d(\u7b49\u5bbd)\u548c\u6807\u7b7e,\u53f3\u8fb9\u6807\u7740\u5b83\u5728\u7ed9\u54ea\u4e9b\u7528\u9014\u5e72\u6d3b\u3002 */
@Composable
internal fun ModelListRow(o: ModelOption, roles: List<ModelRole>, first: Boolean, onClick: () -> Unit) {
    Column {
        if (!first) Hairline(start = 16.dp)
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onClick).testTag("model-${o.id}").padding(horizontal = 16.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(o.id, style = ModelIdStyle, color = OrbitTheme.colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Box(Modifier.padding(top = 4.dp)) { Tags(o, accent = false) }
            }
            roles.forEach { StatusPill(ModelsCopy.roleName(it), PillTone.Accent) }
            RowChevron()
        }
    }
}

/**
 * \u70b9\u4e00\u4e2a\u6a21\u578b\u540e\u4ece\u5e95\u90e8\u6253\u5f00\u300c\u7528\u4f5c\u300d\u9762\u677f(\u624b\u586b\u7684\u6a21\u578b\u4e5f\u884c)\u3002\u4e0a\u9762\u662f\u5bf9\u8bdd\u7528\u9014,\u70b9\u4e86\u5c31\u7528:\u4e3b\u6a21\u578b\u5148\u8bd5\u8c03\u7528\u4e00\u6b21
 * (\u8bd5\u901a\u8fc7\u8fc7\u7684\u4e0d\u518d\u8bd5,\u89c1 [ModelSetupViewModel.useFromProvider]),\u8fdb\u5ea6\u548c\u539f\u56e0\u663e\u793a\u5728\u4e0b\u9762,\u6ca1\u901a\u8fc7\u4e0d\u6539\u3002
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun UseAsSheet(ui: ModelSetupUi, p: Provider, model: String, actions: ProviderDetailActions, onDismiss: () -> Unit) {
    val c = OrbitTheme.colors
    val option = ui.options(p).firstOrNull { it.id == model }
    val chatCapable = option != null
    val pick = ui.manualPick[p.id]
    val running = pick == ListState.Running
    // \u4e0a\u6b21\u5728\u522b\u5904\u4fdd\u5b58\u3001\u8bd5\u8c03\u7528\u7684\u7ed3\u679c\u4e0d\u5e26\u8fdb\u6765
    LaunchedEffect(p.id, model) { actions.clearPick() }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.surface, shape = OrbitShapes.SheetTop) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = 8.dp).testTag("use-as")) {
            Text(model, Modifier.padding(horizontal = 16.dp), style = ModelIdStyle, color = c.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(ModelsCopy.useAsSubtitle(ModelsCopy.providerName(p)), Modifier.padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 6.dp), style = OrbitType.Caption, color = c.ink3)
            if (chatCapable) {
                ModelRole.entries.forEachIndexed { i, role ->
                    val on = ui.picked(role, p.id, model)
                    RadioRow(
                        ModelsCopy.roleName(role), selected = on, first = i == 0, enabled = !running,
                        subtitle = if (on) ModelsCopy.IN_USE else ModelsCopy.roleWhat(role),
                        modifier = Modifier.testTag("model-use-${role.name.lowercase()}"),
                        onClick = { actions.use(role, model, onDismiss) },
                    )
                }
            } else {
                // \u76ee\u5f55\u91cc\u5199\u660e\u53ea\u6709\u522b\u7684\u63a5\u53e3\u7684\u6a21\u578b:\u5bf9\u8bdd\u7528\u9014\u4e0d\u5217(\u8bbe\u4e86\u4e5f\u529e\u4e0d\u4e86\u4e8b)
                FooterNote(tr(R.string.model_not_chat_capable), Modifier.testTag("use-as-not-chat-capable"))
            }
            when {
                running -> FooterNote(ModelSetupCopy.TESTING, Modifier.testTag("use-as-testing"))
                pick is ListState.Failed -> FooterNote(pick.message, Modifier.testTag("use-as-failed"), color = c.bad)
            }
            option?.let { o ->
                val usedForVision = ModelRole.Vision in ui.rolesOf(p.id, model)
                val sees = ModelOptions.seesImages(o.capabilities.vision, o.visionByUser, usedForVision)
                ListRow(null, ModelsCopy.SEES_IMAGES, ModelsCopy.seesNote(o, usedForVision)) {
                    OrbitSwitch(sees, { actions.setVision(model, it) }, Modifier.testTag("model-sees-images"))
                }
            }
            if (p.supportsServiceTier(model)) {
                ModelSpeedControl(p.serviceTiers[model]) { actions.setServiceTier(model, it) }
            }
            ListRow(null, ModelSetupCopy.CANCEL, titleColor = c.ink2, onClick = onDismiss)
        }
    }
}

@Composable
private fun ModelSpeedControl(selected: OpenAiServiceTier?, onSelect: (OpenAiServiceTier?) -> Boolean) {
    var open by remember { mutableStateOf(false) }
    var saveFailed by remember { mutableStateOf(false) }
    val title = stringResource(R.string.models_response_speed)
    ListRow(
        null, title, onClick = { saveFailed = false; open = true },
        modifier = Modifier.testTag("model-response-speed"),
    ) {
        RowValue(serviceTierLabel(selected))
        RowChevron()
    }
    if (open) OrbitDialog(
        onDismissRequest = { open = false },
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                FooterNote(stringResource(R.string.models_response_speed_note))
                (listOf(null) + OpenAiServiceTier.entries).forEachIndexed { index, tier ->
                    RadioRow(serviceTierLabel(tier), selected = selected == tier, first = index == 0, onClick = {
                        if (onSelect(tier)) open = false else saveFailed = true
                    })
                }
                if (saveFailed) FooterNote(stringResource(R.string.model_context_save_failed), color = OrbitTheme.colors.bad)
            }
        },
        confirmButton = { TextButton(onClick = { open = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun serviceTierLabel(tier: OpenAiServiceTier?): String = when (tier) {
    null -> stringResource(R.string.model_reasoning_default)
    OpenAiServiceTier.Fast -> "Fast"
    OpenAiServiceTier.Ultrafast -> "Ultrafast"
}
