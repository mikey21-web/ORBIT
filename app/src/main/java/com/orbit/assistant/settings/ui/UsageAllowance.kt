package com.orbit.assistant.settings.ui

import android.util.Log
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.orbit.assistant.R
import com.orbit.assistant.core.model.ModelError
import com.orbit.assistant.core.model.usage.AllowanceMoney
import com.orbit.assistant.core.model.usage.AllowanceSource
import com.orbit.assistant.core.model.usage.ProviderAllowance
import com.orbit.assistant.core.model.usage.ProviderAllowanceClient
import com.orbit.assistant.core.model.usage.ResetPeriod
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.i18n.uiLocale
import com.orbit.assistant.settings.AllowanceRoute
import com.orbit.assistant.settings.Provider
import com.orbit.assistant.settings.ProviderStore
import com.orbit.assistant.settings.allowanceKey
import com.orbit.assistant.settings.matchesAllowanceConnection
import com.orbit.assistant.ui.components.GroupCard
import com.orbit.assistant.ui.components.ListRow
import com.orbit.assistant.ui.components.RowChevron
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.orbit.assistant.settings.ui.models.refresh

private val allowanceClient by lazy { ProviderAllowanceClient(ProviderStore.modelHttp) }

/**
 * \u4e00\u5bb6\u670d\u52a1\u5546\u4e00\u6b21\u4f59\u989d\u67e5\u8be2\u7684\u72b6\u6001:\u4ece\u52a0\u8f7d\u4e2d\u5230\u6709\u503c(\u6216\u67e5\u4e0d\u5230\u4e3a null)\u3002
 * [updated] \u662f\u4e0a\u6b21\u67e5\u5230\u7684\u65f6\u523b,\u8de8\u624b\u52a8\u5237\u65b0\u4fdd\u7559(\u5237\u65b0\u4e2d\u3001\u5237\u65b0\u5931\u8d25\u90fd\u8fd8\u663e\u793a\u4e0a\u4e00\u6b21\u7684\u65f6\u95f4),\u6362 Key \u624d\u6e05\u6389\u3002
 */
internal class AllowanceQuery internal constructor(source: AllowanceSource?, lastUpdated: MutableState<Instant?>) {
    var value: ProviderAllowance? by mutableStateOf(null)
    var updated: Instant? by lastUpdated
    var loading: Boolean by mutableStateOf(source != null)
}

/**
 * \u6302\u5728\u7ec4\u5408\u4e0a\u67e5\u4e00\u904d\u8fd9\u5bb6\u670d\u52a1\u5546\u7684\u989d\u5ea6:\u6253\u5f00\u6240\u5728\u754c\u9762\u624d\u8dd1,Key \u7248\u672c([revision])\u6216\u624b\u52a8 [refresh]
 * \u53d8\u4e86\u4f5c\u5e9f\u91cd\u6765;\u5217\u8868\u548c\u5bc6\u94a5\u53ef\u80fd\u5df2\u66f4\u65b0\u3001\u754c\u9762\u8fd8\u6ca1\u6765\u5f97\u53ca\u91cd\u7ec4\u65f6,\u7ed3\u679c\u7ecf [ProviderStore.matchesAllowanceConnection]
 * \u6838\u5bf9\u540e\u624d\u843d\u5730\u3002\u6ca1\u6709\u67e5\u8be2\u6e90([source] \u4e3a null)\u4e0d\u8dd1,loading \u4fdd\u6301 false\u3002
 */
@Composable
internal fun rememberAllowanceQuery(
    provider: Provider, source: AllowanceSource?, store: ProviderStore, revision: Long, refresh: Int = 0,
): AllowanceQuery {
    val lastUpdated = remember(provider.baseUrl, source, revision) { mutableStateOf<Instant?>(null) }
    val query = remember(provider.baseUrl, source, revision, refresh) { AllowanceQuery(source, lastUpdated) }
    if (source != null) {
        LaunchedEffect(provider.baseUrl, source, revision, refresh) {
            val result = try {
                withContext(Dispatchers.IO) {
                    store.allowanceKey(provider, revision)?.takeIf { it.isNotBlank() }?.let { allowanceClient.query(source, it) }
                }
            } catch (error: ModelError) {
                Log.w("OrbitAllowance", "\u67e5\u8be2\u670d\u52a1\u5546\u989d\u5ea6\u5931\u8d25\uff08${source.name}\uff0c${error.javaClass.simpleName}\uff09")
                null
            } catch (_: IllegalArgumentException) {
                Log.w("OrbitAllowance", "\u670d\u52a1\u5546\u989d\u5ea6\u8bf7\u6c42\u65e0\u6548\uff08${source.name}\uff09")
                null
            }
            // \u5217\u8868\u548c\u5bc6\u94a5\u7248\u672c\u53ef\u80fd\u5df2\u66f4\u65b0\uff0c\u4f46\u754c\u9762\u8fd8\u6ca1\u6765\u5f97\u53ca\u91cd\u7ec4\u3002
            if (store.matchesAllowanceConnection(provider, revision)) {
                query.value = result
                if (result != null) query.updated = Instant.now()
                query.loading = false
            }
        }
    }
    return query
}

@Composable
internal fun UsageAllowanceCard(providers: List<Provider>, store: ProviderStore, onOpenUrl: (String) -> Unit) {
    if (providers.isEmpty()) return
    val routes = remember(providers) { providers.map { it to AllowanceRoute.forProvider(it) } }
    val revisions by store.providerKeyRevisions.collectAsState()
    var refresh by remember { mutableIntStateOf(0) }
    GroupCard {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(tr(R.string.usage_allowance_title), Modifier.weight(1f).padding(vertical = 12.dp),
                style = OrbitType.Body, color = OrbitTheme.colors.ink)
            if (routes.any { (_, route) -> route.source != null }) {
                TextButton(onClick = { refresh++ }) { Text(tr(R.string.refresh)) }
            }
        }
        routes.forEachIndexed { index, (provider, route) ->
            key(provider.id) {
                AllowanceRow(provider, route, store, revisions[provider.id] ?: 0L, refresh, index == 0, onOpenUrl)
            }
        }
    }
}

@Composable
private fun AllowanceRow(
    provider: Provider, route: AllowanceRoute, store: ProviderStore, revision: Long,
    refresh: Int, first: Boolean, onOpenUrl: (String) -> Unit,
) {
    val source = route.source
    val query = rememberAllowanceQuery(provider, source, store, revision, refresh)
    val link = route.dashboard?.let {
        val label = if (source == AllowanceSource.OpenRouter) R.string.usage_allowance_view_balance else R.string.chatgpt_manage_usage
        tr(label)
    }
    val current = query.value
    val subtitle = when {
        query.loading -> tr(R.string.usage_allowance_loading)
        current != null -> allowanceText(current)
        source != null -> tr(R.string.usage_allowance_unavailable)
        route.selfHosted -> tr(R.string.usage_allowance_self_hosted)
        link != null -> link
        else -> tr(R.string.usage_allowance_unsupported)
    }
    val lastUpdated = query.updated?.let {
        val formatter = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT).withLocale(uiLocale()).withZone(ZoneId.systemDefault())
        tr(R.string.usage_allowance_updated, formatter.format(it))
    }
    val detail = listOfNotNull(lastUpdated, link?.takeIf { source != null }).joinToString("\n")
    ListRow(icon = null, title = provider.name, subtitle = subtitle, detail = detail, first = first,
        onClick = route.dashboard?.let { url -> { onOpenUrl(url) } }) {
        if (route.dashboard != null) RowChevron()
    }
}

internal fun allowanceText(value: ProviderAllowance): String = when (value) {
    is ProviderAllowance.Balance -> tr(R.string.usage_allowance_balance, value.amounts.joinToString(" · ", transform = ::formatAmount))
    is ProviderAllowance.KeyLimit -> {
        val remaining = value.remaining
        if (remaining == null) tr(R.string.usage_allowance_no_key_limit) else {
            val reset = when (value.reset) {
                ResetPeriod.Daily -> tr(R.string.usage_allowance_reset_daily)
                ResetPeriod.Weekly -> tr(R.string.usage_allowance_reset_weekly)
                ResetPeriod.Monthly -> tr(R.string.usage_allowance_reset_monthly)
                null -> null
            }
            listOfNotNull(tr(R.string.usage_allowance_key_limit, formatAmount(remaining)), reset).joinToString(" · ")
        }
    }
}

private fun formatAmount(money: AllowanceMoney): String {
    val number = NumberFormat.getNumberInstance(uiLocale()).apply {
        maximumFractionDigits = money.amount.stripTrailingZeros().scale().coerceIn(2, 12)
        minimumFractionDigits = 2
    }
    return "${number.format(money.amount)} ${money.currency}"
}
