package com.orbit.assistant.chat.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.orbit.assistant.R
import com.orbit.assistant.chat.ConversationStore
import com.orbit.assistant.chat.currentModelAllowance
import com.orbit.assistant.core.model.usage.ConversationUsage
import com.orbit.assistant.settings.AllowanceRoute
import com.orbit.assistant.settings.ModelChoice
import com.orbit.assistant.settings.Provider
import com.orbit.assistant.settings.ProviderStore
import com.orbit.assistant.settings.ui.allowanceText
import com.orbit.assistant.settings.ui.rememberAllowanceQuery
import com.orbit.assistant.settings.ui.UsageCopy
import com.orbit.assistant.ui.components.GroupLabel
import com.orbit.assistant.ui.components.RowChevron
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ConversationUsageSheet(
    id: String?, onDismiss: () -> Unit,
    /** \u300c\u67e5\u770b Token \u7528\u91cf\u300d:\u8df3\u5230\u8bbe\u7f6e\u91cc\u7684 Token \u7528\u91cf\u9875;\u4e0d\u4f20\u65f6\u8fd9\u884c\u7167\u5e38\u663e\u793a,\u70b9\u4e86\u53ea\u5173\u9762\u677f\u3002 */
    onOpenUsage: () -> Unit = {},
    /** \u4f9d\u8d56\u6ce8\u5165\u7559\u7ed9\u8bbe\u5907\u6d4b\u8bd5;\u4e0d\u4f20\u7528\u5e94\u7528\u91cc\u90a3\u4efd\u3002 */
    store: ProviderStore? = null,
    /** \u672c\u5bf9\u8bdd\u81ea\u5df1\u5b58\u7684\u4e3b\u6a21\u578b\u9009\u62e9(\u8f93\u5165\u6846\u4e0a\u65b9\u7684\u4e3b\u6a21\u578b\u5165\u53e3);\u4e0d\u4f20\u6309\u5168\u5c40\u4e3b\u6a21\u578b\u7b97\u3002 */
    mainOverride: ModelChoice? = null,
) {
    val c = OrbitTheme.colors
    BackHandler(onBack = onDismiss)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.surface, shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)) {
        ConversationUsageContent(id, onDismiss, onOpenUsage, store, mainOverride)
    }
}

/** \u9762\u677f\u6b63\u6587:\u9762\u677f\u672c\u8eab\u53ea\u662f ModalBottomSheet \u7684\u8584\u58f3,\u6b63\u6587\u5355\u72ec\u4e00\u5c42\u8ba9\u8bbe\u5907\u6d4b\u8bd5\u4e0d\u8fdb\u5bf9\u8bdd\u6846\u4e5f\u80fd\u6d4b\u3002 */
@Composable
internal fun ConversationUsageContent(
    id: String?, onDismiss: () -> Unit, onOpenUsage: () -> Unit, store: ProviderStore?, mainOverride: ModelChoice? = null,
) {
    val c = OrbitTheme.colors
    val context = LocalContext.current
    val providers = remember(context, store) { store ?: ProviderStore.get(context) }
    val updates = remember(id, context) {
        val usage = if (id == null) flowOf(ConversationUsage()) else ConversationStore.shared(context).observeUsage(id)
        usage.map { Result.success(it) }.catch { emit(Result.failure(it)) }
    }
    val result by updates.collectAsState(initial = null)
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding()
        .padding(start = 20.dp, end = 20.dp, bottom = 20.dp).testTag("conversation-usage-sheet")) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.chat_usage_title), Modifier.weight(1f), style = OrbitType.Title, color = c.ink)
            IconButton(onClick = onDismiss, modifier = Modifier.testTag("close-conversation-usage")) {
                Icon(OrbitIcons.Close, stringResource(R.string.report_close), tint = c.ink2)
            }
        }
        val usage = result?.getOrNull()
        when {
            usage != null -> {
                ConversationTokens(usage)
                CurrentModelSection(providers, mainOverride)
                RequestContextDetails(usage)
            }
            result == null -> CircularProgressIndicator(Modifier.padding(top = 12.dp).size(24.dp))
            else -> Text(stringResource(R.string.usage_allowance_unavailable), color = c.ink2)
        }
        // \u660e\u7ec6\u3001\u5386\u53f2\u548c\u5404\u5bb6\u5168\u91cf\u989d\u5ea6\u90fd\u7559\u5728\u300cToken \u7528\u91cf\u300d\u9875,\u9762\u677f\u53ea\u7ed9\u4e00\u4e2a\u5c31\u8fd1\u5165\u53e3
        UsageDetailLink { onDismiss(); onOpenUsage() }
    }
}

@Composable
private fun ConversationTokens(usage: ConversationUsage) {
    val c = OrbitTheme.colors
    val total = "${UsageCopy.compactTokens(usage.input + usage.output)} ${UsageCopy.UNIT}"
    Text(stringResource(if (usage.partial) R.string.chat_conversation_tokens_partial else R.string.chat_conversation_tokens, total),
        Modifier.padding(top = 16.dp), style = OrbitType.BodyStrong, color = c.ink)
    CountRow(stringResource(R.string.metrics_input_tokens), UsageCopy.compactTokens(usage.input))
    CountRow(stringResource(R.string.metrics_output_tokens), UsageCopy.compactTokens(usage.output))
    CountRow(stringResource(R.string.chat_cache_rate), usage.cacheRate?.let(UsageCopy::percent) ?: stringResource(R.string.trace_unknown))
    if (usage.cacheRate != null) Text(stringResource(R.string.chat_cache_coverage, UsageCopy.compactTokens(usage.cached),
        UsageCopy.compactTokens(usage.cacheReportedInput)), style = OrbitType.Hint, color = c.ink2)
}

/** \u672c\u5bf9\u8bdd\u7684\u4e3b\u6a21\u578b\u548c\u5b83\u670d\u52a1\u5546\u7684\u4f59\u989d:\u9762\u677f\u6253\u5f00\u65f6\u73b0\u67e5,\u4e0d\u7f13\u5b58\u65e7\u503c;\u6ca1\u6709\u53ef\u7528\u7684\u4e3b\u6a21\u578b\u65f6\u6574\u4e2a\u533a\u4e0d\u663e\u793a\u3002 */
@Composable
private fun CurrentModelSection(store: ProviderStore, mainOverride: ModelChoice?) {
    val roles by store.roles.collectAsState()
    val configs by store.configs.collectAsState()
    val groups by store.groups.collectAsState()
    val providers by store.providers.collectAsState()
    val revisions by store.providerKeyRevisions.collectAsState()
    // \u6536\u96c6\u8fd9\u56db\u4e2a\u6d41\u53ea\u4e3a\u5728\u5168\u5c40\u9009\u62e9\u3001\u914d\u7f6e\u3001\u7ec4\u3001\u670d\u52a1\u5546\u53d8\u5316\u65f6\u91cd\u7b97;\u53d6\u503c\u4e0e\u89e3\u6790\u8986\u76d6\u8d70 store \u540c\u4e00\u523b\u7684\u5feb\u7167
    val current = remember(roles, configs, groups, providers, mainOverride) { currentModelAllowance(store, mainOverride) }
        ?: return
    GroupLabel(stringResource(R.string.chat_current_model), Modifier.padding(top = 12.dp))
    Text(current.modelLabel, Modifier.padding(top = 2.dp), style = OrbitType.BodyStrong, color = OrbitTheme.colors.ink)
    current.providers.forEach { provider ->
        AllowanceLine(provider, store, revisions[provider.id] ?: 0L)
    }
}

@Composable
private fun AllowanceLine(provider: Provider, store: ProviderStore, revision: Long) {
    val route = AllowanceRoute.forProvider(provider)
    val query = rememberAllowanceQuery(provider, route.source, store, revision)
    val current = query.value
    val value = when {
        query.loading -> stringResource(R.string.usage_allowance_loading)
        current != null -> allowanceText(current)
        route.source != null -> stringResource(R.string.usage_allowance_unavailable)
        route.selfHosted -> stringResource(R.string.usage_allowance_self_hosted)
        else -> stringResource(R.string.usage_allowance_unsupported)
    }
    CountRow(provider.name, value)
}

@Composable
private fun UsageDetailLink(onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp).clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.chat_usage_view_details)) { onClick() }
            .padding(vertical = 8.dp, horizontal = 2.dp)
            .testTag("conversation-usage-open-detail"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(stringResource(R.string.chat_usage_view_details), Modifier.weight(1f), style = OrbitType.Caption, color = OrbitTheme.colors.ink2)
        RowChevron()
    }
}

@Composable
private fun RequestContextDetails(usage: ConversationUsage) {
    val c = OrbitTheme.colors
    GroupLabel(stringResource(R.string.chat_request_context), Modifier.padding(top = 12.dp))
    val snapshot = usage.latest
    if (snapshot == null) {
        Text(stringResource(R.string.chat_no_context), style = OrbitType.Caption, color = c.ink2)
        return
    }
    Text(stringResource(R.string.chat_request_size, snapshot.model, snapshot.step, UsageCopy.compactTokens(snapshot.total),
        UsageCopy.compactTokens(snapshot.window.toLong())), style = OrbitType.Caption, color = c.ink2)
    val parts = listOf(R.string.chat_context_instructions to snapshot.instructions, R.string.chat_context_dialogue to snapshot.dialogue,
        R.string.chat_context_references to snapshot.references, R.string.chat_context_tools to snapshot.toolsAndMedia,
        R.string.chat_context_runtime to snapshot.runtime)
    val colors = c.series + listOf(c.seriesOther, c.ink)
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp).height(8.dp).clip(CircleShape)) {
        parts.forEachIndexed { index, (_, amount) ->
            if (amount > 0) Spacer(Modifier.fillMaxHeight().weight(amount.toFloat()).background(colors[index]))
        }
    }
    parts.forEachIndexed { index, (label, amount) ->
        val share = if (snapshot.total == 0L) 0.0 else amount.toDouble() / snapshot.total
        CountRow(stringResource(label), "${UsageCopy.compactTokens(amount)} · ${UsageCopy.percent(share)}", colors[index])
    }
}

@Composable
private fun CountRow(label: String, value: String, color: Color? = null) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (color != null) Spacer(Modifier.size(8.dp).background(color, CircleShape))
        Text(label, Modifier.weight(1f), style = OrbitType.Caption, color = OrbitTheme.colors.ink2)
        Text(value, style = OrbitType.Label, color = OrbitTheme.colors.ink)
    }
}
