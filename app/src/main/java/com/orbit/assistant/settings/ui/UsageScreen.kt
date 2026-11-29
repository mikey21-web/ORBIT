package com.orbit.assistant.settings.ui

import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.i18n.trPlural
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.orbit.assistant.core.model.usage.ModelUsage
import com.orbit.assistant.core.model.usage.ProviderUsage
import com.orbit.assistant.core.model.usage.UsageBucket
import com.orbit.assistant.core.model.usage.UsageLedger
import com.orbit.assistant.core.model.usage.UsageQuery
import com.orbit.assistant.core.model.usage.UsageRange
import com.orbit.assistant.core.model.usage.UsageReport
import com.orbit.assistant.core.model.usage.UsageStep
import com.orbit.assistant.core.model.usage.UsageTotals
import com.orbit.assistant.settings.ProviderStore
import com.orbit.assistant.ui.components.FooterNote
import com.orbit.assistant.ui.components.IconTile
import com.orbit.assistant.ui.components.OrbitCard
import com.orbit.assistant.ui.components.PageScaffold
import com.orbit.assistant.ui.components.SegmentedControl
import com.orbit.assistant.ui.components.cardSurface
import com.orbit.assistant.ui.theme.OrbitColors
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitShapes
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import com.orbit.assistant.ui.theme.OrbitRadius
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import com.orbit.assistant.i18n.uiLocale
import kotlin.math.roundToInt
import com.orbit.assistant.settings.ui.models.pick

/** \u7528\u91cf\u9875\u9876\u4e0a\u7684\u4e94\u6bb5:\u524d\u56db\u6bb5\u662f\u56fa\u5b9a\u7684\u8303\u56f4,[Custom] \u6253\u5f00\u65e5\u671f\u9009\u62e9\u3002 */
enum class UsagePreset(private val labelRes: Int) {
    Day(R.string.usage_24h), Week(R.string.usage_7d), Month(R.string.usage_30d), Quarter(R.string.usage_90d), Custom(R.string.usage_custom);

    val label: String get() = tr(labelRes)

    /** \u8fd9\u4e00\u6bb5\u5bf9\u5e94\u7684\u8303\u56f4;[Custom] \u8981\u7ed9\u51fa [from]..[to](\u672c\u5730\u65e5\u671f)\u3002 */
    fun range(from: LocalDate?, to: LocalDate?): UsageRange = when (this) {
        Day -> UsageRange.Last24Hours
        Week -> UsageRange.LastDays(7)
        Month -> UsageRange.LastDays(30)
        Quarter -> UsageRange.LastDays(90)
        Custom -> if (from != null && to != null) UsageRange.Custom(from, to) else UsageRange.LastDays(7)
    }
}

/** \u6309\u6a21\u578b\u6392\u884c\u91cc\u7684\u4e00\u884c:[share] \u662f\u5360\u8fd9\u4e00\u6392(\u5168\u90e8\u670d\u52a1\u5546,\u6216\u9009\u4e2d\u7684\u90a3\u5bb6)\u7684\u6bd4\u4f8b\u3002 */
data class ModelRank(val provider: ProviderUsage, val model: ModelUsage, val share: Double)

/** Token \u7528\u91cf\u7684\u6587\u5b57\u3001\u6570\u5b57\u5199\u6cd5\u548c\u56fe\u8868\u7528\u7684\u5c0f\u89c4\u5219\u3002 */
object UsageCopy {
    val TITLE: String get() = tr(R.string.usage_title)
    val NONE: String get() = tr(R.string.usage_none)
    val EMPTY_TITLE: String get() = tr(R.string.usage_empty_title)
    val EMPTY_BODY: String get() = tr(R.string.usage_empty_body)
    val NOTE: String get() = tr(R.string.usage_note)
    val TOTAL: String get() = tr(R.string.usage_total)
    val TREND: String get() = tr(R.string.usage_trend)
    val BY_PROVIDER: String get() = tr(R.string.usage_by_provider)
    val BY_PROVIDER_HINT: String get() = tr(R.string.usage_by_provider_hint)
    val BY_MODEL: String get() = tr(R.string.usage_by_model)
    val ALL: String get() = tr(R.string.usage_all)
    val ALL_PROVIDERS: String get() = tr(R.string.usage_all_providers)
    val OTHERS: String get() = tr(R.string.usage_others)
    val DELETED: String get() = tr(R.string.usage_deleted)
    val CHANGE_DATES: String get() = tr(R.string.usage_change_dates)
    const val UNIT = "Token"

    /** \u56fe\u8868\u91cc\u6709\u81ea\u5df1\u989c\u8272\u7684\u670d\u52a1\u5546\u6700\u591a\u51e0\u5bb6(\u4e3b\u9898\u91cc [OrbitColors.series] \u7684\u4e2a\u6570),\u5176\u4f59\u5728\u8d8b\u52bf\u56fe\u91cc\u5f52\u4e3a\u300c\u5176\u4ed6\u300d\u3002 */
    const val COLORED = 3

    /**
     * token \u6570:\u4e00\u4e07\u4ee5\u4e0b\u7167\u5199;\u5f80\u4e0a\u6309\u4e07\u3001\u4ebf,\u4fdd\u7559\u4e09\u4f4d\u6709\u6548\u6570\u5b57(\u56db\u820d\u4e94\u5165,\u53bb\u6389\u672b\u5c3e\u7684 0),
     * \u4f8b\u5982 8765\u30011.23 \u4e07\u300112.3 \u4e07\u3001123 \u4e07\u30011.5 \u4ebf;\u7e41\u4f53\u5199\u6210\u842c\u3001\u5104\u3002
     */
    fun tokens(n: Long): String {
        if (n < 10_000) return n.toString()
        val wan = round3(BigDecimal(n).divide(BigDecimal(10_000)))
        val locale = uiLocale()
        if (locale.language == "zh") {
            val hant = locale.script == "Hant"
            if (wan < BigDecimal(10_000)) return "${wan.stripTrailingZeros().toPlainString()} ${if (hant) "\u842c" else "\u4e07"}"
            val yi = round3(BigDecimal(n).divide(BigDecimal(100_000_000)))
            return "${yi.stripTrailingZeros().toPlainString()} ${if (hant) "\u5104" else "\u4ebf"}"
        }
        return formatMetricTokens(n, ::round3)
    }

    /** Chat usage shares the same K/M/B units in every language. Round only for display. */
    fun compactTokens(n: Long): String =
        if (n < 1_000) n.toString() else formatMetricTokens(n) { it.setScale(1, RoundingMode.HALF_UP) }

    private fun formatMetricTokens(n: Long, round: (BigDecimal) -> BigDecimal): String {
        for ((unit, size) in TOKEN_UNITS) {
            val v = round(BigDecimal.valueOf(n).divide(size))
            if (v < BigDecimal.valueOf(1_000) || unit == "B") return "${v.stripTrailingZeros().toPlainString()}$unit"
        }
        return n.toString()
    }

    private val TOKEN_UNITS = listOf("K" to BigDecimal.valueOf(1_000),
        "M" to BigDecimal.valueOf(1_000_000), "B" to BigDecimal.valueOf(1_000_000_000))

    private fun round3(v: BigDecimal): BigDecimal = v.setScale(
        when {
            v < BigDecimal.TEN -> 2
            v < BigDecimal(100) -> 1
            else -> 0
        },
        RoundingMode.HALF_UP,
    )

    /** \u8bbe\u7f6e\u9996\u9875\u90a3\u4e00\u884c\u7684\u503c:\u8fd1 7 \u5929\u7684\u5408\u8ba1,\u6ca1\u6709\u65f6\u5199\u300c\u8fd8\u6ca1\u6709\u300d\u3002 */
    fun settingsValue(weekTokens: Long): String = if (weekTokens <= 0) NONE else tr(R.string.usage_last_7d, tokens(weekTokens))

    fun calls(n: Long) = trPlural(R.plurals.times, n.toInt())

    /** \u5360\u6bd4:\u4e0d\u5230 1% \u4f46\u4e0d\u662f 0 \u65f6\u5199\u300c<1%\u300d\u3002 */
    fun percent(share: Double): String {
        if (share > 0 && share < 0.01) return "<1%"
        return "${(share * 100).roundToInt()}%"
    }

    fun missing(n: Long) = trPlural(R.plurals.usage_missing, n.toInt())

    fun providerName(p: ProviderUsage) = if (p.deleted) p.name + DELETED else p.name

    fun stepLabel(step: UsageStep) = when (step) {
        UsageStep.Hour -> tr(R.string.usage_hourly)
        UsageStep.Day -> tr(R.string.usage_daily)
        UsageStep.Week -> tr(R.string.usage_weekly)
    }

    /** \u672c\u5730\u65e5\u671f:\u4eca\u5e74\u7684\u4e0d\u5199\u5e74\u4efd\u3002 */
    fun date(d: LocalDate, today: LocalDate): String =
        if (d.year == today.year) tr(R.string.date_month_day, d.monthValue, d.month.getDisplayName(java.time.format.TextStyle.SHORT, uiLocale()), d.dayOfMonth)
        else tr(R.string.date_year_month_day, d.year, d.monthValue, d.month.getDisplayName(java.time.format.TextStyle.SHORT, uiLocale()), d.dayOfMonth)

    /** \u8303\u56f4\u9009\u62e9\u4e0b\u9762\u90a3\u4e00\u884c,\u5199\u51fa\u5b9e\u9645\u662f\u54ea\u51e0\u5929\u3002 */
    fun rangeText(range: UsageRange, today: LocalDate): String = when (range) {
        UsageRange.Last24Hours -> tr(R.string.usage_past_24h)
        is UsageRange.LastDays -> tr(R.string.usage_until_today, date(UsageQuery.days(range, today).first, today))
        is UsageRange.Custom -> UsageQuery.days(range, today).let { (from, to) ->
            if (from == to) date(from, today) else "${date(from, today)} – ${date(to, today)}"
        }
    }

    /** \u8d8b\u52bf\u56fe\u4e0b\u9762\u7684\u523b\u5ea6:\u6309\u5c0f\u65f6\u5199\u300c18:00\u300d(\u6b64\u523b\u90a3\u4e00\u683c\u5199\u300c\u73b0\u5728\u300d),\u6309\u5929\u3001\u6309\u5468\u5199\u300c10/27\u300d(\u4eca\u5929\u5199\u300c\u4eca\u5929\u300d)\u3002 */
    fun axis(b: UsageBucket, step: UsageStep, today: LocalDate, last: Boolean = false): String = when {
        step == UsageStep.Hour && last -> tr(R.string.usage_now)
        step == UsageStep.Hour -> "%d:%02d".format(b.start.hour, b.start.minute)
        b.start.toLocalDate() == today -> tr(R.string.usage_today)
        else -> "${b.start.monthValue}/${b.start.dayOfMonth}"
    }

    /** \u70b9\u4e2d\u4e00\u6839\u67f1\u5b50\u65f6\u8bf4\u7684\u662f\u54ea\u6bb5\u65f6\u95f4\u3002 */
    fun period(b: UsageBucket, step: UsageStep, today: LocalDate): String = when (step) {
        UsageStep.Hour -> "%d:%02d".format(b.start.hour, b.start.minute)
        UsageStep.Day -> date(b.start.toLocalDate(), today)
        UsageStep.Week -> {
            val first = b.start.toLocalDate()
            val last = b.lastDay ?: first
            if (first == last) date(first, today) else "${date(first, today)} – ${date(last, today)}"
        }
    }

    /** \u8fd9\u5bb6\u670d\u52a1\u5546\u5728\u56fe\u8868\u91cc\u7528\u7b2c\u51e0\u79cd\u989c\u8272;\u6392\u5728 [COLORED] \u5bb6\u4e4b\u540e\u7684\u4e3a null(\u7070\u8272\u3001\u8d8b\u52bf\u56fe\u91cc\u5f52\u300c\u5176\u4ed6\u300d)\u3002 */
    fun colorSlot(p: ProviderUsage): Int? = p.order.takeIf { it < COLORED }

    /** \u7f51\u683c\u7ebf\u7684\u9876:\u4e0d\u5c0f\u4e8e [max] \u7684 1\u30012\u30014\u30016\u30018 \u4e58 10 \u7684\u5e42,\u4e00\u534a\u5904\u7684\u523b\u5ea6\u4e5f\u662f\u6574\u6570\u3002 */
    fun niceMax(max: Long): Long {
        if (max <= 0) return 1
        var scale = 1L
        while (scale * 10 < max) scale *= 10
        return listOf(1L, 2L, 4L, 6L, 8L, 10L).map { it * scale }.first { it >= max }
    }

    /** \u6309\u6a21\u578b\u6392\u884c:\u9009\u4e86\u670d\u52a1\u5546\u53ea\u5217\u8fd9\u5bb6\u7684,\u6ca1\u9009\u5217\u5168\u90e8\u670d\u52a1\u5546\u7684;\u6309 token \u4ece\u591a\u5230\u5c11,\u5360\u6bd4\u6309\u8fd9\u4e00\u6392\u7684\u5408\u8ba1\u3002 */
    fun modelRanking(report: UsageReport, providerId: String?): List<ModelRank> {
        val from = providerId?.let { id -> listOfNotNull(report.provider(id)) } ?: report.providers
        val rows = from.flatMap { p -> p.models.map { p to it } }
            .sortedWith(compareByDescending<Pair<ProviderUsage, ModelUsage>> { it.second.totals.tokens }.thenByDescending { it.second.totals.calls })
        val total = rows.sumOf { it.second.totals.tokens }
        return rows.map { (p, m) -> ModelRank(p, m, if (total <= 0) 0.0 else m.totals.tokens.toDouble() / total) }
    }
}

/**
 * \u8bbe\u7f6e › Token \u7528\u91cf\u3002\u9009\u65f6\u95f4\u548c\u67e5\u770b\u603b\u7528\u91cf\u53ca\u4e09\u5f20\u56fe\uff1a\u7528\u91cf\u8d8b\u52bf(\u6309\u670d\u52a1\u5546\u53e0\u8d77\u6765)\u3001
 * \u6309\u670d\u52a1\u5546\u6392\u884c(\u70b9\u4e00\u5bb6\u9009\u4e2d,\u518d\u70b9\u53d6\u6d88)\u3001\u6309\u6a21\u578b\u6392\u884c(\u53ef\u5207\u670d\u52a1\u5546)\u3002\u9009\u4e2d\u7684\u670d\u52a1\u5546\u53ea\u5f71\u54cd\u56fe\u91cc\u4eae\u54ea\u5bb6\u3001\u6a21\u578b\u5217\u54ea\u5bb6\u7684,
 * \u603b\u7528\u91cf\u59cb\u7ec8\u662f\u5168\u90e8\u3002\u8d26\u672c\u6bcf\u8bb0\u4e00\u7b14([UsageLedger.version])\u5c31\u91cd\u65b0\u7edf\u8ba1;\u672c\u5730\u65f6\u533a\u5728\u7edf\u8ba1\u65f6\u6362\u7b97\u3002
 * \u670d\u52a1\u5546\u7684\u5f53\u524d\u989d\u5ea6\u5728\u670d\u52a1\u5546\u9875\u9762\u4e0a\u770b([UsageAllowanceCard])\u3002
 */
@Composable
fun UsageScreen(ledger: UsageLedger, store: ProviderStore, onBack: () -> Unit) {
    var preset by rememberSaveable { mutableStateOf(UsagePreset.Week) }
    // \u81ea\u5b9a\u4e49\u8303\u56f4\u7684\u4e24\u5934,\u5b58\u6210\u7eaa\u5143\u65e5(rememberSaveable \u80fd\u5b58\u7684\u7c7b\u578b)
    var customFrom by rememberSaveable { mutableStateOf<Long?>(null) }
    var customTo by rememberSaveable { mutableStateOf<Long?>(null) }
    var picking by remember { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val version by ledger.version.collectAsState()
    val live by store.providers.collectAsState()
    val range = preset.range(customFrom?.let(LocalDate::ofEpochDay), customTo?.let(LocalDate::ofEpochDay))
    val zone = ZoneId.systemDefault()
    val report by produceState<UsageReport?>(null, version, range, live) {
        value = withContext(Dispatchers.Default) {
            // \u8fde\u7740\u7684\u670d\u52a1\u5546\u6309\u8fde\u63a5\u5148\u540e\u4f20\u8fdb\u53bb,\u914d\u8272\u6309\u8fd9\u4e2a\u5148\u540e\u56fa\u5b9a
            UsageQuery.report(ledger.snapshot(), range, Instant.now(), zone, live.associate { it.id to it.name })
        }
    }
    // \u6362\u4e86\u65f6\u95f4\u540e\u9009\u4e2d\u7684\u670d\u52a1\u5546\u5728\u8fd9\u6bb5\u91cc\u6ca1\u6709\u7528\u91cf\u4e86,\u5c31\u9000\u56de\u5168\u90e8
    LaunchedEffect(report) {
        val r = report ?: return@LaunchedEffect
        if (selected?.let(r::provider) == null) selected = null
    }

    UsageContent(
        report = report, preset = preset, today = LocalDate.now(zone), selected = selected,
        onPreset = { p -> if (p == UsagePreset.Custom) picking = true else preset = p },
        onPickCustom = { picking = true },
        onSelect = { selected = it },
        onBack = onBack,
    )

    if (picking) {
        UsageRangePicker(
            today = LocalDate.now(zone),
            from = customFrom?.let(LocalDate::ofEpochDay), to = customTo?.let(LocalDate::ofEpochDay),
            onPicked = { from, to ->
                customFrom = from.toEpochDay(); customTo = to.toEpochDay()
                preset = UsagePreset.Custom
                picking = false
            },
            onDismiss = { picking = false },
        )
    }
}

/**
 * \u4e0d\u5e26\u72b6\u6001\u7684\u7528\u91cf\u9875\uff0c\u4fbf\u4e8e\u6d4b\u8bd5\u3002[report] \u4e3a null \u8868\u793a\u8fd8\u5728\u7edf\u8ba1\u5386\u53f2\u7528\u91cf\u3002
 * [onPreset] \u6536\u5230 [UsagePreset.Custom] \u65f6\u7531\u8c03\u7528\u65b9\u6253\u5f00\u65e5\u671f\u9009\u62e9;\u5df2\u7ecf\u662f\u81ea\u5b9a\u4e49\u65f6\u70b9\u300c\u6539\u65e5\u671f\u300d\u4e5f\u6253\u5f00([onPickCustom])\u3002
 * [selected] \u662f\u9009\u4e2d\u7684\u670d\u52a1\u5546(null \u4e3a\u5168\u90e8),\u70b9\u6392\u884c\u6216\u80f6\u56ca\u7ecf [onSelect] \u6539\u3002
 */
@Composable
fun UsageContent(
    report: UsageReport?,
    preset: UsagePreset,
    today: LocalDate,
    selected: String?,
    onPreset: (UsagePreset) -> Unit,
    onPickCustom: () -> Unit,
    onSelect: (String?) -> Unit,
    onBack: () -> Unit,
) {
    val c = OrbitTheme.colors
    PageScaffold(UsageCopy.TITLE, onBack) {
        SegmentedControl(
            UsagePreset.entries.map { it.label }, preset.ordinal, { onPreset(UsagePreset.entries[it]) },
            tags = UsagePreset.entries.map { "usage-range-${it.name}" },
        )
        if (report == null) return@PageScaffold
        Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp), horizontalArrangement = Arrangement.Center) {
            Text(UsageCopy.rangeText(report.range, today), style = OrbitType.Hint, color = c.ink3)
            if (preset == UsagePreset.Custom) {
                Text(" · ", style = OrbitType.Hint, color = c.ink3)
                Text(
                    UsageCopy.CHANGE_DATES, Modifier.clickable(role = Role.Button, onClick = onPickCustom).testTag("usage-change-dates"),
                    style = OrbitType.Hint, color = c.accent, fontWeight = FontWeight.Medium,
                )
            }
        }
        if (report.providers.isEmpty()) {
            EmptyCard()
            return@PageScaffold
        }
        val pick = selected?.takeIf { report.provider(it) != null }
        TotalsCard(report.totals)

        ChartCard(UsageCopy.TREND, UsageCopy.stepLabel(report.step)) {
            TrendChart(report, pick, today)
        }

        ChartCard(UsageCopy.BY_PROVIDER, UsageCopy.BY_PROVIDER_HINT) {
            val max = report.providers.maxOf { it.totals.tokens }.coerceAtLeast(1)
            Column(Modifier.padding(top = 6.dp)) {
                report.providers.forEach { p ->
                    RankRow(
                        UsageCopy.providerName(p), mono = false, muted = p.deleted, color = seriesColor(c, p),
                        fraction = p.totals.tokens.toFloat() / max, tokens = p.totals.tokens, share = p.share,
                        dim = pick != null && pick != p.id, bold = pick == p.id,
                        onClick = { onSelect(if (pick == p.id) null else p.id) }, tag = "usage-rank-provider-${p.id}",
                    )
                }
            }
        }

        ChartCard(UsageCopy.BY_MODEL, pick?.let(report::provider)?.let(UsageCopy::providerName) ?: UsageCopy.ALL_PROVIDERS) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 10.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                UsageChip(UsageCopy.ALL, pick == null, { onSelect(null) }, tag = "usage-chip-all")
                report.providers.sortedBy { it.order }.forEach { p ->
                    UsageChip(p.name, pick == p.id, { onSelect(p.id) }, deleted = p.deleted, tag = "usage-chip-${p.id}")
                }
            }
            val models = UsageCopy.modelRanking(report, pick)
            val max = models.maxOfOrNull { it.model.totals.tokens }?.coerceAtLeast(1) ?: 1
            models.forEach { m ->
                RankRow(
                    m.model.model, mono = true, muted = false, color = seriesColor(c, m.provider),
                    fraction = m.model.totals.tokens.toFloat() / max, tokens = m.model.totals.tokens, share = m.share,
                    tag = "usage-rank-model-${m.provider.id}-${m.model.model}",
                )
            }
        }

        Spacer(Modifier.height(14.dp))
        if (report.totals.callsWithoutUsage > 0) {
            FooterNote(UsageCopy.missing(report.totals.callsWithoutUsage), Modifier.testTag("usage-missing"))
        }
        FooterNote(UsageCopy.NOTE)
    }
}

private fun seriesColor(c: OrbitColors, p: ProviderUsage): Color = UsageCopy.colorSlot(p)?.let { c.series.getOrNull(it) } ?: c.seriesOther

/** \u603b\u7528\u91cf\u5361:\u5927\u5b57\u662f\u8f93\u5165\u52a0\u8f93\u51fa,\u4e0b\u9762\u4e00\u6392\u8f93\u5165\u3001\u8f93\u51fa\u3001\u7f13\u5b58\u547d\u4e2d\u3001\u8c03\u7528\u6b21\u6570\u3002 */
@Composable
private fun TotalsCard(t: UsageTotals) {
    val c = OrbitTheme.colors
    OrbitCard {
        Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 16.dp)) {
            Text(UsageCopy.TOTAL, style = OrbitType.Caption, color = c.ink3)
            Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.Bottom) {
                Text(UsageCopy.tokens(t.tokens), Modifier.testTag("usage-total"), style = TotalStyle, color = c.ink)
                Text(
                    UsageCopy.UNIT, Modifier.padding(start = 4.dp, bottom = 6.dp),
                    style = OrbitType.Value, fontWeight = FontWeight.Medium, color = c.ink2,
                )
            }
            Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Stat(tr(R.string.usage_input), UsageCopy.tokens(t.input), Modifier.weight(1f))
                Stat(tr(R.string.usage_output), UsageCopy.tokens(t.output), Modifier.weight(1f))
                Stat(tr(R.string.usage_cached), UsageCopy.tokens(t.cached), Modifier.weight(1f))
                Stat(tr(R.string.usage_calls), UsageCopy.calls(t.calls), Modifier.weight(1f))
            }
        }
    }
}

private val TotalStyle = OrbitType.Display

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) {
    Column(modifier) {
        Text(label, style = OrbitType.Hint, color = OrbitTheme.colors.ink3, maxLines = 1)
        Text(
            value, Modifier.padding(top = 2.dp), style = OrbitType.Value, fontWeight = FontWeight.SemiBold,
            color = OrbitTheme.colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** \u4e00\u5f20\u56fe\u7684\u5361\u7247:\u5de6\u8fb9\u6807\u9898,\u53f3\u8fb9\u4e00\u53e5\u5c0f\u5b57\u3002 */
@Composable
private fun ChartCard(title: String, hint: String, content: @Composable () -> Unit) {
    val c = OrbitTheme.colors
    OrbitCard(Modifier.padding(top = 12.dp)) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), style = CardTitle, color = c.ink)
                Text(hint, style = OrbitType.Hint, color = c.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            content()
        }
    }
}

private val CardTitle = OrbitType.Value.copy(fontWeight = FontWeight.SemiBold)

/** \u6ca1\u6709\u7528\u91cf\u65f6:\u4e00\u5f20\u5c45\u4e2d\u7684\u8bf4\u660e\u5361\u3002 */
@Composable
private fun EmptyCard() {
    val c = OrbitTheme.colors
    OrbitCard(Modifier.testTag("usage-empty")) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 40.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            IconTile(OrbitIcons.Chart)
            Text(UsageCopy.EMPTY_TITLE, Modifier.padding(top = 12.dp), style = OrbitType.BodyStrong, color = c.ink)
            Text(UsageCopy.EMPTY_BODY, Modifier.padding(top = 6.dp), style = OrbitType.Caption, color = c.ink3, textAlign = TextAlign.Center)
        }
    }
}

/**
 * \u6392\u884c\u7684\u4e00\u884c:\u540d\u5b57\u3001\u6a2a\u6761(\u989c\u8272\u662f\u670d\u52a1\u5546\u7684)\u3001\u7528\u91cf\u548c\u5360\u6bd4\u3002[dim] \u65f6\u6574\u884c\u53d8\u6de1(\u9009\u4e86\u522b\u7684\u670d\u52a1\u5546),[bold] \u65f6\u540d\u5b57\u52a0\u7c97(\u9009\u4e2d\u7684);
 * [muted] \u7684\u540d\u5b57\u7528\u8f85\u52a9\u6587\u5b57\u8272(\u5df2\u5220\u9664\u7684\u670d\u52a1\u5546)\u3002
 */
@Composable
private fun RankRow(
    name: String, mono: Boolean, muted: Boolean, color: Color, fraction: Float, tokens: Long, share: Double,
    dim: Boolean = false, bold: Boolean = false, onClick: (() -> Unit)? = null, tag: String,
) {
    val c = OrbitTheme.colors
    Row(
        Modifier.fillMaxWidth()
            .then(if (onClick != null) Modifier.clip(RowShape).clickable(role = Role.Button, onClick = onClick) else Modifier)
            .alpha(if (dim) 0.4f else 1f)
            .padding(vertical = 8.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            name, Modifier.width(118.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = (if (mono) RankMono else RankText).let { if (bold) it.copy(fontWeight = FontWeight.SemiBold) else it },
            color = if (muted) c.ink3 else c.ink,
        )
        Box(Modifier.weight(1f).height(14.dp)) {
            Canvas(Modifier.fillMaxWidth().fillMaxHeight()) {
                val w = (size.width * fraction.coerceIn(0f, 1f)).coerceAtLeast(2.dp.toPx())
                val r = 4.dp.toPx().coerceAtMost(w / 2)
                val path = Path().apply {
                    addRoundRect(RoundRect(0f, 0f, w, size.height, topRightCornerRadius = CornerRadius(r), bottomRightCornerRadius = CornerRadius(r)))
                }
                drawPath(path, color)
            }
        }
        Column(Modifier.width(74.dp), horizontalAlignment = Alignment.End) {
            Text(UsageCopy.tokens(tokens), style = RankValue, color = c.ink, maxLines = 1)
            Text(UsageCopy.percent(share), style = RankShare, color = c.ink3, maxLines = 1)
        }
    }
}

private val RowShape = OrbitShapes.Tile
private val RankText = OrbitType.Caption
private val RankMono = OrbitType.Hint.copy(fontWeight = FontWeight.Medium, fontFamily = FontFamily.Monospace)
private val RankValue = OrbitType.Caption
private val RankShare = OrbitType.Micro

/** \u5207\u6362\u670d\u52a1\u5546\u7684\u80f6\u56ca:\u9009\u4e2d\u65f6\u5f3a\u8c03\u8272\u5b9e\u5e95;[deleted] \u7684\u540d\u5b57\u53d8\u6de1\u3001\u540e\u9762\u5199\u300c\uff08\u5df2\u5220\u9664\uff09\u300d\u3002 */
@Composable
private fun UsageChip(text: String, selected: Boolean, onClick: () -> Unit, deleted: Boolean = false, tag: String) {
    val c = OrbitTheme.colors
    val fg = when {
        selected -> c.onAccent
        deleted -> c.ink3
        else -> c.ink
    }
    Box(
        Modifier.height(34.dp)
            .then(if (selected) Modifier.background(c.accent, OrbitShapes.Pill) else Modifier.cardSurface(c, OrbitShapes.Pill))
            .clip(OrbitShapes.Pill)
            .selectable(selected, role = Role.Tab, onClick = onClick)
            .padding(horizontal = 14.dp)
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Text(if (deleted) text + UsageCopy.DELETED else text, maxLines = 1, color = fg, style = ChipText)
    }
}

private val ChipText = OrbitType.Body.copy(fontWeight = FontWeight.Medium)

/** \u8d8b\u52bf\u56fe\u91cc\u7684\u4e00\u6bb5:\u6709\u81ea\u5df1\u989c\u8272\u7684\u670d\u52a1\u5546\u5404\u4e00\u6bb5([slot] \u662f\u989c\u8272\u5e8f\u53f7),\u5176\u4f59\u5408\u6210\u300c\u5176\u4ed6\u300d([slot] \u4e3a null)\u3002 */
private data class StackPart(val slot: Int?, val tokens: Long)

/**
 * \u7528\u91cf\u8d8b\u52bf:\u6bcf\u683c\u4e00\u6839\u67f1\u5b50,\u6309\u670d\u52a1\u5546\u53e0\u8d77\u6765(\u6709\u989c\u8272\u7684\u5728\u4e0b\u3001\u300c\u5176\u4ed6\u300d\u5728\u6700\u4e0a),\u6bb5\u4e0e\u6bb5\u3001\u67f1\u4e0e\u67f1\u4e4b\u95f4\u7559 2dp,\u6bcf\u6839\u67f1\u5b50\u9876\u4e0a\u5706\u89d2 4dp\u3002
 * \u53f3\u8fb9\u7559\u4e00\u5217\u5199\u4e24\u6761\u865a\u7ebf\u7f51\u683c\u7684\u523b\u5ea6(\u6574\u6570\u7684\u9876\u548c\u4e00\u534a)\u3002\u70b9\u4e00\u6839\u5728\u4e0a\u65b9\u5199\u51fa\u8fd9\u4e00\u683c\u7684\u5408\u8ba1\u548c\u5404\u5bb6\u7684\u7528\u91cf,\u518d\u70b9\u4e00\u6b21\u6536\u8d77;
 * \u9009\u4e86\u670d\u52a1\u5546\u65f6\u522b\u5bb6\u7684\u6bb5\u6de1\u5230\u56db\u5206\u4e4b\u4e00\u3002
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TrendChart(report: UsageReport, selected: String?, today: LocalDate) {
    val c = OrbitTheme.colors
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val series = report.series
    if (series.isEmpty()) return
    val byId = report.providers.associateBy { it.id }
    val colored = report.providers.filter { UsageCopy.colorSlot(it) != null }.sortedBy { it.order }
    val hasOthers = report.providers.any { UsageCopy.colorSlot(it) == null && it.totals.tokens > 0 }
    val selectedSlot = selected?.let(byId::get)?.let { UsageCopy.colorSlot(it) ?: -1 }
    // \u81ea\u4e0b\u800c\u4e0a:\u6709\u989c\u8272\u7684\u6309\u5148\u540e,\u300c\u5176\u4ed6\u300d\u5728\u6700\u4e0a
    val slots: List<Int?> = colored.map(UsageCopy::colorSlot) + if (hasOthers) listOf(null) else emptyList()
    val stacks = series.map { b ->
        val bySlot = b.byProvider.entries.groupBy { byId[it.key]?.let(UsageCopy::colorSlot) }
        slots.map { s -> StackPart(s, bySlot[s].orEmpty().sumOf { it.value }) }.filter { it.tokens > 0 }
    }
    val nice = UsageCopy.niceMax(series.maxOf { it.tokens })
    var tapped by remember(series) { mutableStateOf<Int?>(null) }
    val gutter = 38.dp

    FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        colored.forEach { p -> LegendItem(c.series[UsageCopy.colorSlot(p)!!], UsageCopy.providerName(p)) }
        if (hasOthers) LegendItem(c.seriesOther, UsageCopy.OTHERS)
    }
    Box(Modifier.fillMaxWidth().padding(top = 12.dp).height(132.dp)) {
        Canvas(
            Modifier.fillMaxSize().testTag("usage-chart")
                .semantics { contentDescription = "${UsageCopy.TREND}\uff0c${UsageCopy.stepLabel(report.step)}" }
                .pointerInput(series, rtl) {
                    detectTapGestures { o ->
                        val plot = size.width - gutter.toPx()
                        val logicalX = if (rtl) size.width - o.x else o.x
                        if (logicalX > plot) return@detectTapGestures
                        val i = (logicalX / (plot / series.size)).toInt().coerceIn(0, series.lastIndex)
                        tapped = if (tapped == i) null else i
                    }
                },
        ) {
            val plot = size.width - gutter.toPx()
            val plotStart = if (rtl) gutter.toPx() else 0f
            val h = size.height
            val gap = 2.dp.toPx()
            val n = series.size
            val colW = ((plot - gap * (n - 1)) / n).coerceAtLeast(1f)
            val step = if (n > 1) (plot - colW) / (n - 1) else 0f
            val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))
            listOf(0f, 0.5f).forEach { y -> drawLine(c.grid, Offset(plotStart, h * y), Offset(plotStart + plot, h * y), 1.dp.toPx(), pathEffect = dash) }
            drawLine(c.grid, Offset(plotStart, h), Offset(plotStart + plot, h), 1.dp.toPx())
            stacks.forEachIndexed { i, segs ->
                val x = plotStart + if (rtl) plot - colW - i * step else i * step
                var bottom = h
                segs.forEachIndexed { k, s ->
                    val top = k == segs.lastIndex
                    val segH = h * s.tokens / nice
                    val drawn = if (top) segH else (segH - gap).coerceAtLeast(0.5f)
                    val base = if (s.slot != null) c.series.getOrNull(s.slot) ?: c.seriesOther else c.seriesOther
                    val color = if (selectedSlot != null && selectedSlot != (s.slot ?: -1)) base.copy(alpha = base.alpha * 0.25f) else base
                    if (top) {
                        val r = 4.dp.toPx().coerceAtMost(colW / 2).coerceAtMost(drawn)
                        drawPath(
                            Path().apply {
                                addRoundRect(RoundRect(x, bottom - drawn, x + colW, bottom, topLeftCornerRadius = CornerRadius(r), topRightCornerRadius = CornerRadius(r)))
                            },
                            color,
                        )
                    } else {
                        drawRect(color, Offset(x, bottom - drawn), Size(colW, drawn))
                    }
                    bottom -= segH
                }
            }
        }
        // \u7f51\u683c\u523b\u5ea6\u5199\u5728\u53f3\u8fb9\u90a3\u4e00\u5217
        GridLabel(UsageCopy.tokens(nice), Modifier.align(Alignment.TopEnd).offset(y = (-7).dp))
        GridLabel(UsageCopy.tokens(nice / 2), Modifier.align(Alignment.CenterEnd).offset(y = (-7).dp))
        tapped?.let { i -> TrendTip(series[i], report, i, gutter, today) }
    }
    Box(Modifier.fillMaxWidth().padding(top = 6.dp, end = gutter)) {
        val style = OrbitType.Hint
        Text(UsageCopy.axis(series.first(), report.step, today), Modifier.align(Alignment.CenterStart), style = style, color = c.ink3)
        if (series.size > 2) {
            Text(UsageCopy.axis(series[series.size / 2], report.step, today), Modifier.align(Alignment.Center), style = style, color = c.ink3)
        }
        if (series.size > 1) {
            Text(UsageCopy.axis(series.last(), report.step, today, last = true), Modifier.align(Alignment.CenterEnd), style = style, color = c.ink3)
        }
    }
}

@Composable
private fun LegendItem(color: Color, name: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.size(9.dp).background(color, LegendShape))
        Text(name, style = OrbitType.Hint, color = OrbitTheme.colors.ink2, maxLines = 1)
    }
}

private val LegendShape = OrbitShapes.Micro

@Composable
private fun GridLabel(text: String, modifier: Modifier) {
    Text(text, modifier.width(34.dp), style = GridText, color = OrbitTheme.colors.ink3, textAlign = TextAlign.End, maxLines = 1)
}

private val GridText = OrbitType.Micro

/** \u70b9\u4e2d\u4e00\u6839\u67f1\u5b50\u65f6\u7684\u8bf4\u660e:\u54ea\u6bb5\u65f6\u95f4\u3001\u5408\u8ba1,\u4e0b\u9762\u5404\u5bb6\u670d\u52a1\u5546\u5404\u4e00\u884c(\u6309\u7528\u91cf\u4ece\u591a\u5230\u5c11);\u6a2a\u5411\u5bf9\u7740\u90a3\u6839\u67f1\u5b50,\u4e0d\u51fa\u56fe\u7684\u5de6\u53f3\u8fb9\u3002 */
@Composable
private fun TrendTip(b: UsageBucket, report: UsageReport, index: Int, gutter: Dp, today: LocalDate) {
    val c = OrbitTheme.colors
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val rows = b.byProvider.entries.sortedByDescending { it.value }
    Column(
        Modifier.layout { m, cons ->
            val p = m.measure(cons.copy(minWidth = 0, minHeight = 0))
            layout(cons.maxWidth, p.height) {
                val plot = cons.maxWidth - gutter.roundToPx()
                val logicalCenter = plot / report.series.size.toFloat() * (index + 0.5f)
                val center = if (rtl) cons.maxWidth - logicalCenter else logicalCenter
                p.place((center - p.width / 2f).toInt().coerceIn(0, (cons.maxWidth - p.width).coerceAtLeast(0)), 0)
            }
        }.background(c.ink, TipShape).padding(horizontal = 9.dp, vertical = 6.dp).testTag("usage-chart-tip"),
    ) {
        Text(
            "${UsageCopy.period(b, report.step, today)} · ${UsageCopy.tokens(b.tokens)}",
            style = TipText, fontWeight = FontWeight.SemiBold, color = c.bg, maxLines = 1,
        )
        rows.forEach { (id, v) ->
            val name = report.provider(id)?.let(UsageCopy::providerName) ?: id
            Text("$name\u3000${UsageCopy.tokens(v)}", style = TipText, color = c.bg, maxLines = 1)
        }
    }
}

private val TipShape = OrbitShapes.Tile
private val TipText = OrbitType.Micro

/** \u81ea\u5b9a\u4e49\u8303\u56f4\u7684\u65e5\u671f\u9009\u62e9:\u53ea\u80fd\u9009\u8d26\u672c\u8fd8\u7559\u7740\u7684\u65e5\u5b50(\u6700\u8fd1 [UsageLedger.KEEP_DAYS] \u5929)\u5230\u4eca\u5929,\u4e24\u5934\u90fd\u9009\u4e86\u624d\u53ef\u67e5\u770b\u3002 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UsageRangePicker(today: LocalDate, from: LocalDate?, to: LocalDate?, onPicked: (LocalDate, LocalDate) -> Unit, onDismiss: () -> Unit) {
    // \u65e5\u671f\u9009\u62e9\u5668\u7684\u65e5\u671f\u662f UTC \u96f6\u70b9\u7684\u6beb\u79d2\u6570
    fun millis(d: LocalDate) = d.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    fun date(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
    val earliest = today.minusDays(UsageLedger.KEEP_DAYS.toLong())
    val state = rememberDateRangePickerState(
        initialSelectedStartDateMillis = (from ?: today.minusDays(6)).let(::millis),
        initialSelectedEndDateMillis = (to ?: today).let(::millis),
        yearRange = earliest.year..today.year,
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = date(utcTimeMillis).let { it >= earliest && it <= today }
            override fun isSelectableYear(year: Int) = year in earliest.year..today.year
        },
    )
    val start = state.selectedStartDateMillis
    val end = state.selectedEndDateMillis
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton({ if (start != null && end != null) onPicked(date(start), date(end)) }, enabled = start != null && end != null) {
                Text(tr(R.string.view))
            }
        },
        dismissButton = { TextButton(onDismiss) { Text(tr(R.string.cancel)) } },
    ) {
        DateRangePicker(state, Modifier.weight(1f), showModeToggle = false)
    }
}
