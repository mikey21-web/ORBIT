package com.orbit.assistant.task.ui

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import android.icu.text.TimeZoneNames
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.i18n.uiLocale
import com.orbit.assistant.ui.components.EmptyNote
import com.orbit.assistant.ui.components.ListRow
import com.orbit.assistant.ui.components.OrbitDialog
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * \u65f6\u533a\u9009\u62e9:\u6309\u754c\u9762\u8bed\u8a00\u663e\u793a\u57ce\u5e02\u548c\u65f6\u533a\u540d,\u53ef\u6309\u57ce\u5e02\u3001\u7f16\u53f7\u3001\u65f6\u533a\u540d\u6216\u300c+8\u300d\u300cGMT+8\u300d\u8fd9\u6837\u7684\u504f\u79fb\u641c\u3002
 * \u51e0\u767e\u4e2a\u65f6\u533a\u7684\u672c\u5730\u5316\u540d\u5b57\u5728\u540e\u53f0\u7ebf\u7a0b\u5efa\u4e00\u6b21\u7d22\u5f15,\u8f93\u5165\u65f6\u53ea\u5728\u7d22\u5f15\u91cc\u7b5b,\u4e0d\u518d\u9010\u4e2a\u67e5\u540d\u5b57\u3002
 */
@Composable
internal fun PlanTimezonePickerDialog(
    currentZoneId: String,
    onDismiss: () -> Unit,
    onPicked: (String) -> Unit,
) {
    val locale = uiLocale()
    var query by remember { mutableStateOf("") }
    // \u7f16\u8f91\u5668\u6253\u5f00\u65f6\u5df2\u5728\u540e\u53f0\u9884\u70ed,\u901a\u5e38\u8fd9\u91cc\u76f4\u63a5\u62ff\u5230\u73b0\u6210\u7d22\u5f15;\u8fd8\u6ca1\u5efa\u597d\u5c31\u540e\u53f0\u5efa\u5b8c\u518d\u663e\u793a\u3002
    val index by produceState(PlanZoneIndex.cached(locale), locale) {
        if (value == null) value = withContext(Dispatchers.Default) { PlanZoneIndex.get(locale) }
    }
    val zones = remember(index, query, currentZoneId) {
        index?.let { PlanTimeFormat.searchZones(it, query, currentZoneId) }
    }
    OrbitDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(R.string.plans_timezone)) },
        text = {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val listMaxHeight = maxHeight * 0.52f
                Column(Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.fillMaxWidth().testTag("plan-zone-search"),
                        placeholder = { Text(tr(R.string.plans_timezone_search)) },
                        singleLine = true,
                    )
                    Spacer(Modifier.height(8.dp))
                    when {
                        zones == null -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(24.dp), color = OrbitTheme.colors.accent, strokeWidth = 2.dp)
                        }
                        zones.isEmpty() -> EmptyNote(tr(R.string.plans_timezone_empty))
                        else -> LazyColumn(Modifier.fillMaxWidth().heightIn(max = listMaxHeight).testTag("plan-zone-list")) {
                            items(zones, key = { it.id }) { entry ->
                                ListRow(
                                    icon = null,
                                    title = entry.city,
                                    subtitle = "${entry.displayName} · ${entry.offsetLabel}",
                                    first = entry === zones.first(),
                                    onClick = { onPicked(entry.id) },
                                    modifier = Modifier.testTag("plan-zone-${entry.id}"),
                                ) {
                                    if (entry.id == currentZoneId) {
                                        Icon(OrbitIcons.Check, null, Modifier.size(18.dp), tint = OrbitTheme.colors.accent)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.testTag("plan-zone-cancel")) { Text(tr(R.string.cancel)) }
        },
    )
}

/** \u9009\u4e2d\u65f6\u533a\u5728\u7f16\u8f91\u5668\u91cc\u7684\u8bf4\u6cd5:\u672c\u5730\u5316\u57ce\u5e02\u540d + \u504f\u79fb\u3002 */
internal fun zoneSummary(zoneId: String, locale: Locale): String {
    val city = runCatching { TimeZoneNames.getInstance(locale).getExemplarLocationName(zoneId) }.getOrNull()
    val offset = runCatching { PlanTimeFormat.zoneOffsetLabel(java.time.ZoneId.of(zoneId)) }.getOrNull()
    return listOfNotNull(city?.takeIf { it.isNotBlank() } ?: zoneId, offset).joinToString(" · ")
}

/**
 * \u6309\u754c\u9762\u8bed\u8a00\u5efa\u597d\u7684\u65f6\u533a\u7d22\u5f15,\u8fdb\u7a0b\u5185\u590d\u7528\u3002\u51e0\u767e\u4e2a\u65f6\u533a\u9010\u4e2a\u67e5\u672c\u5730\u5316\u57ce\u5e02\u540d\u548c\u65f6\u533a\u540d,\u771f\u673a\u4e0a\u7b2c\u4e00\u6b21\u8981\u51e0\u767e\u6beb\u79d2\u5230\u51e0\u79d2,
 * \u4e0d\u653e\u5728\u6bcf\u6b21\u6253\u5f00\u9009\u62e9\u5668\u65f6\u73b0\u67e5\u3002\u504f\u79fb\u968f\u590f\u4ee4\u65f6\u4f1a\u53d8,\u7d22\u5f15\u5b58\u4e00\u5c0f\u65f6\u540e\u91cd\u5efa\u3002\u540c\u4e00\u8bed\u8a00\u540c\u65f6\u53ea\u5efa\u4e00\u4efd,\u522b\u7684\u8c03\u7528\u65b9\u7b49\u5b83\u5efa\u5b8c\u3002
 * [get] \u4f1a\u963b\u585e,\u53ea\u5728\u540e\u53f0\u7ebf\u7a0b(\u6216\u6d4b\u8bd5\u7ebf\u7a0b)\u8c03\u7528\u3002
 */
internal object PlanZoneIndex {
    private const val MAX_AGE_MS = 3_600_000L
    private class Built(val atMs: Long, val zones: List<ZoneEntry>)
    private val built = java.util.concurrent.ConcurrentHashMap<Locale, Built>()
    private val building = Any()

    /** \u4e3b\u7ebf\u7a0b\u53ef\u8c03:\u53ea\u8bfb\u73b0\u6210\u7684,\u4e0d\u7b49\u6b63\u5728\u5efa\u7684\u90a3\u4efd\u3002 */
    fun cached(locale: Locale, nowMs: Long = System.currentTimeMillis()): List<ZoneEntry>? =
        built[locale]?.takeIf { nowMs - it.atMs < MAX_AGE_MS }?.zones

    fun get(locale: Locale): List<ZoneEntry> = synchronized(building) {
        val nowMs = System.currentTimeMillis()
        cached(locale, nowMs)?.let { return it }
        val names = TimeZoneNames.getInstance(locale)
        val zones = PlanTimeFormat.zoneIndex(
            locale,
            now = java.time.Instant.ofEpochMilli(nowMs),
            cityName = { id -> runCatching { names.getExemplarLocationName(id) }.getOrNull() },
        )
        built[locale] = Built(nowMs, zones)
        return zones
    }
}
