package com.orbit.assistant.task.ui

import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.i18n.trPlural
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.orbit.assistant.core.run.record.RunMetrics
import com.orbit.assistant.core.run.record.RunMetricsStore
import com.orbit.assistant.core.run.record.RunStats
import com.orbit.assistant.ui.components.ButtonKind
import com.orbit.assistant.ui.components.ButtonSize
import com.orbit.assistant.ui.components.EmptyNote
import com.orbit.assistant.ui.components.FooterNote
import com.orbit.assistant.ui.components.GroupCard
import com.orbit.assistant.ui.components.GroupLabel
import com.orbit.assistant.ui.components.ListRow
import com.orbit.assistant.ui.components.OrbitButton
import com.orbit.assistant.ui.components.PageScaffold
import com.orbit.assistant.ui.components.RowActions
import com.orbit.assistant.ui.components.RowValue
import com.orbit.assistant.ui.components.SegmentedControl
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.roundToLong
import com.orbit.assistant.settings.ui.UsageCopy

/** \u8fd0\u884c\u5c0f\u7ed3\u548c\u8fd0\u884c\u7edf\u8ba1\u7684\u8bf4\u6cd5\u3002token \u6570\u7528 Token \u7528\u91cf\u9875\u540c\u4e00\u79cd\u5199\u6cd5([UsageCopy.tokens])\u3002 */
object RunMetricsCopy {
    val MODEL: String get() = tr(R.string.metrics_model)
    val OBSERVE: String get() = tr(R.string.metrics_observe)
    val ACT: String get() = tr(R.string.metrics_act)
    val OTHER: String get() = tr(R.string.metrics_other)
    val STATS_TITLE: String get() = tr(R.string.metrics_title)
    val STATS_SUBTITLE: String get() = tr(R.string.metrics_sub)
    val STATS_EMPTY: String get() = tr(R.string.metrics_empty)
    val STATS_NOTE: String get() = tr(R.string.metrics_note, RunMetricsStore.DEFAULT_KEEP)
    val COPY: String get() = tr(R.string.metrics_copy)
    val SHARE: String get() = tr(R.string.metrics_share)

    /** \u7edf\u8ba1\u8303\u56f4:\u6700\u8fd1 10 / 30 / 100 \u6b21,\u6216\u5b58\u4e0b\u7684\u5168\u90e8(null)\u3002 */
    val RANGES: List<Int?> = listOf(10, 30, 100, null)
    val RANGE_LABELS get() = listOf(tr(R.string.metrics_last_10), trPlural(R.plurals.metrics_runs, 30), trPlural(R.plurals.metrics_runs, 100), tr(R.string.usage_all))

    /** \u65f6\u957f:\u4e00\u5206\u949f\u4ee5\u5185\u5230 0.1 \u79d2(\u300c3.2 \u79d2\u300d\u300c45 \u79d2\u300d),\u5f80\u4e0a\u300c2 \u5206 13 \u79d2\u300d,\u4e00\u5c0f\u65f6\u4ee5\u4e0a\u300c1 \u5c0f\u65f6 5 \u5206\u300d\u3002 */
    fun duration(ms: Long): String {
        val t = ms.coerceAtLeast(0)
        if (t < 59_950) {
            val tenths = Math.round(t / 100.0)
            return tr(R.string.duration_seconds_decimal, if (tenths % 10 == 0L) "${tenths / 10}" else String.format(Locale.ROOT, "%.1f", tenths / 10.0))
        }
        val s = Math.round(t / 1000.0)
        if (s < 3600) return tr(R.string.duration_m_s, s / 60, s % 60)
        return tr(R.string.duration_h_m, s / 3600, s % 3600 / 60)
    }

    /** \u65f6\u95f4\u7ebf\u9876\u4e0a\u90a3\u4e00\u884c:\u300c\u5171 2 \u5206 13 \u79d2 · \u548c\u6a21\u578b\u6765\u56de 14 \u6b21 · 8.6 \u4e07 Token · \u7b2c\u4e00\u6b21\u53cd\u9988 3.2 \u79d2\u300d\u3002 */
    fun summaryLine(m: RunMetrics): String = listOfNotNull(
        tr(R.string.metrics_total, duration(m.totalMs)),
        trPlural(R.plurals.metrics_round_trips, m.modelCalls),
        "${UsageCopy.tokens(m.tokens)} ${UsageCopy.UNIT}",
        m.firstFeedbackMs?.let { tr(R.string.metrics_first_feedback_at, duration(it)) },
    ).joinToString(" · ")

    /** \u7528\u65f6\u548c\u5360\u603b\u65f6\u957f\u7684\u6bd4\u4f8b\u3002 */
    fun share(ms: Long, totalMs: Long): String =
        if (totalMs <= 0) duration(ms) else "${duration(ms)} · ${UsageCopy.percent(ms.toDouble() / totalMs)}"

    /** \u70b9\u5f00\u540e\u7684\u7ec6\u76ee:\u65f6\u95f4\u53bb\u5411\u3001token\u3001\u6b65\u6570\u4e0e\u6b21\u6570\u3002 */
    fun breakdown(m: RunMetrics): List<Pair<String, String>> = buildList {
        add(MODEL to share(m.modelMs, m.totalMs))
        add(OBSERVE to share(m.observeMs, m.totalMs))
        add(ACT to share(m.actMs, m.totalMs))
        add(OTHER to share(m.otherMs, m.totalMs))
        if (m.retryWaitMs > 0) add(tr(R.string.metrics_retry_wait) to duration(m.retryWaitMs))
        add(tr(R.string.metrics_input_tokens) to UsageCopy.tokens(m.inputTokens))
        add(tr(R.string.metrics_output_tokens) to UsageCopy.tokens(m.outputTokens))
        add(tr(R.string.usage_cached) to UsageCopy.tokens(m.cachedTokens))
        if (m.callsWithoutUsage > 0) add(tr(R.string.metrics_no_usage) to trPlural(R.plurals.times, m.callsWithoutUsage))
        m.allCalls?.let { add(tr(R.string.metrics_all_calls) to trPlural(R.plurals.metrics_all_calls_value, it)) }
        m.allHttpCalls?.let { add(tr(R.string.metrics_all_http_calls) to trPlural(R.plurals.times, it)) }
        add(tr(R.string.metrics_steps) to trPlural(R.plurals.chat_steps_n, m.steps))
        add(tr(R.string.metrics_observe_act) to tr(R.string.metrics_observe_act_value, m.observeCalls, m.actCalls))
    }

    /** \u8fd0\u884c\u7edf\u8ba1\u7684\u5404\u884c\u3002 */
    fun statsRows(s: RunStats): List<Pair<String, String>> = listOf(
        tr(R.string.metrics_counted) to trPlural(R.plurals.metrics_n_runs, s.runs),
        tr(R.string.metrics_success_rate) to tr(R.string.metrics_success_value, UsageCopy.percent(s.successRate), s.succeeded, s.runs),
        tr(R.string.metrics_median_time) to duration(s.medianTotalMs),
        tr(R.string.metrics_median_feedback) to (s.medianFirstFeedbackMs?.let(::duration) ?: "—"),
        tr(R.string.metrics_avg_round_trips) to tr(R.string.metrics_avg_round_trips_value, String.format(Locale.ROOT, "%.1f", s.avgModelCalls)),
        tr(R.string.metrics_avg_tokens) to UsageCopy.tokens(s.avgTokens.roundToLong()),
    )

    /** \u65f6\u95f4\u53bb\u5411:\u5404\u9879\u4e4b\u548c\u5360\u603b\u65f6\u957f\u4e4b\u548c\u3002 */
    fun splitRows(s: RunStats): List<Pair<String, String>> = listOf(
        MODEL to UsageCopy.percent(ratio(s.modelMs, s.totalMs)),
        OBSERVE to UsageCopy.percent(ratio(s.observeMs, s.totalMs)),
        ACT to UsageCopy.percent(ratio(s.actMs, s.totalMs)),
        OTHER to UsageCopy.percent(ratio(s.otherMs, s.totalMs)),
    )

    fun copied(n: Int) = trPlural(R.plurals.metrics_copied, n)
    val EXPORT_FAILED: String get() = tr(R.string.metrics_export_failed)

    private fun ratio(a: Long, b: Long) = if (b <= 0) 0.0 else a.toDouble() / b
}

/** \u300c\u67e5\u770b\u8fc7\u7a0b\u300d\u9876\u4e0a\u7684\u4e00\u884c\u5c0f\u7ed3;\u70b9\u4e00\u4e0b\u5c55\u5f00\u65f6\u95f4\u53bb\u5411\u3001token \u548c\u6b65\u6570\u3002 */
@Composable
fun RunMetricsSummary(m: RunMetrics) {
    val c = OrbitTheme.colors
    var open by rememberSaveable { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().clickable(role = Role.Button) { open = !open }.testTag("run-metrics-summary")
            .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
    ) {
        Text(RunMetricsCopy.summaryLine(m), style = OrbitType.Caption, color = c.ink2)
        Text(if (open) tr(R.string.collapse) else tr(R.string.metrics_where_time), Modifier.padding(top = 2.dp), style = OrbitType.Hint, color = c.accent)
    }
    if (open) RunMetricsCopy.breakdown(m).forEach { (k, v) -> ListRow(null, k) { RowValue(v) } }
}

/** \u5f00\u53d1\u8005\u9009\u9879 › \u8fd0\u884c\u7edf\u8ba1:\u4ece\u5c0f\u7ed3\u5b58\u50a8\u91cc\u8bfb\u6700\u8fd1\u51e0\u6b21,\u7b97\u5e73\u5747\u548c\u4e2d\u4f4d\u6570;\u80fd\u628a\u8fd9\u51e0\u6b21\u7684\u5c0f\u7ed3\u590d\u5236\u6216\u5206\u4eab\u6210 JSON\u3002 */
@Composable
fun RunStatsScreen(store: RunMetricsStore, onBack: () -> Unit) {
    val context = LocalContext.current
    var range by rememberSaveable { mutableIntStateOf(1) }
    val all by produceState<List<RunMetrics>?>(null, store) { value = withContext(Dispatchers.IO) { store.all() } }
    val picked = remember(all, range) { all?.let { list -> RunMetricsCopy.RANGES[range]?.let { list.takeLast(it) } ?: list } }
    val stats = remember(picked) { picked?.takeIf { it.isNotEmpty() }?.let(RunStats::of) }
    RunStatsContent(
        stats, range, { range = it },
        onCopy = { picked?.let { copyJson(context, it) } },
        onShare = { picked?.let { shareJson(context, it) } },
        onBack = onBack,
        loaded = all != null,
    )
}

@Composable
fun RunStatsContent(
    stats: RunStats?,
    range: Int,
    onRange: (Int) -> Unit,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onBack: () -> Unit,
    loaded: Boolean = true,
) {
    PageScaffold(RunMetricsCopy.STATS_TITLE, onBack) {
        SegmentedControl(RunMetricsCopy.RANGE_LABELS, range, onRange, tags = RunMetricsCopy.RANGES.map { "run-stats-range-${it ?: "all"}" })
        if (!loaded) return@PageScaffold
        if (stats == null) {
            EmptyNote(RunMetricsCopy.STATS_EMPTY, Modifier.padding(top = 48.dp))
            return@PageScaffold
        }
        GroupLabel(tr(R.string.metrics_overview))
        GroupCard { RunMetricsCopy.statsRows(stats).forEachIndexed { i, (k, v) -> ListRow(null, k, first = i == 0) { RowValue(v) } } }
        GroupLabel(tr(R.string.metrics_time_split))
        GroupCard { RunMetricsCopy.splitRows(stats).forEachIndexed { i, (k, v) -> ListRow(null, k, first = i == 0) { RowValue(v) } } }
        GroupLabel(tr(R.string.metrics_export))
        GroupCard {
            ListRow(null, trPlural(R.plurals.metrics_summary_of, stats.runs), note = tr(R.string.metrics_summary_sub), first = true)
            RowActions {
                OrbitButton(RunMetricsCopy.COPY, onCopy, Modifier.testTag("run-stats-copy"), size = ButtonSize.Small)
                OrbitButton(RunMetricsCopy.SHARE, onShare, Modifier.testTag("run-stats-share"), kind = ButtonKind.Tonal, size = ButtonSize.Small)
            }
        }
        FooterNote(RunMetricsCopy.STATS_NOTE)
    }
}

private fun copyJson(context: Context, list: List<RunMetrics>) {
    val ok = runCatching {
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(RunMetricsCopy.STATS_TITLE, RunMetricsStore.export(list)))
    }.isSuccess
    Toast.makeText(context, if (ok) RunMetricsCopy.copied(list.size) else RunMetricsCopy.EXPORT_FAILED, Toast.LENGTH_SHORT).show()
}

private fun shareJson(context: Context, list: List<RunMetrics>) {
    runCatching {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, RunMetricsStore.export(list))
        context.startActivity(Intent.createChooser(send, RunMetricsCopy.STATS_TITLE))
    }.onFailure { Toast.makeText(context, RunMetricsCopy.EXPORT_FAILED, Toast.LENGTH_SHORT).show() }
}
