package com.orbit.assistant.proactive

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.orbit.assistant.OrbitApp
import com.orbit.assistant.R
import com.orbit.assistant.cap.phone.a11y.launchableApps
import com.orbit.assistant.core.proactive.ContactRelation
import com.orbit.assistant.core.proactive.ContactType
import com.orbit.assistant.core.proactive.DayDigest
import com.orbit.assistant.core.proactive.DigestLine
import com.orbit.assistant.core.proactive.DigestNote
import com.orbit.assistant.core.proactive.DigestPool
import com.orbit.assistant.core.proactive.LearnLevel
import com.orbit.assistant.core.proactive.NoticeJournal
import com.orbit.assistant.core.proactive.ObservedContact
import com.orbit.assistant.core.proactive.ObservedTopic
import com.orbit.assistant.core.proactive.SpanDigest
import com.orbit.assistant.core.proactive.SpanKind
import com.orbit.assistant.core.proactive.TopicKind
import com.orbit.assistant.core.proactive.TopicPool
import com.orbit.assistant.core.proactive.TriageGate
import com.orbit.assistant.core.proactive.TriageTarget
import com.orbit.assistant.core.model.usage.ProactiveBudget
import com.orbit.assistant.ui.components.EmptyNote
import com.orbit.assistant.ui.components.FooterNote
import com.orbit.assistant.ui.components.GroupCard
import com.orbit.assistant.ui.components.GroupLabel
import com.orbit.assistant.ui.components.ListRow
import com.orbit.assistant.ui.components.OrbitDialog
import com.orbit.assistant.ui.components.PageBackground
import com.orbit.assistant.ui.components.PageScaffold
import com.orbit.assistant.ui.components.RowChevron
import com.orbit.assistant.ui.components.TopBar
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitRadius
import com.orbit.assistant.ui.theme.OrbitSpace
import com.orbit.assistant.ui.theme.OrbitTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * \u300cOrbit \u77e5\u9053\u4e86\u4ec0\u4e48\u300d\u91cc\u7684\u5404\u7ea7\u9875\u9762\u3002\u6700\u4e0a\u9762\u662f\u7d22\u5f15(\u6808\u662f\u7a7a\u7684):\u6bcf\u5929\u3001\u6bcf\u5468\u3001\u6bcf\u6708\u5404\u4e00\u884c,\u8bdd\u9898\u3001\u8054\u7cfb\u4eba\u3001\u6e05\u9664\u5404\u4e00\u4e2a\u5165\u53e3\u3002
 * \u5f80\u4e0b:\u67d0\u4e00\u5929([Day])\u3001\u67d0\u4e00\u5468\u6216\u67d0\u4e2a\u6708([Span])\u7684\u53e5\u5b50;\u518d\u5f80\u4e0b\u662f\u4e00\u53e5\u7684\u4f9d\u636e([DayLine]\u3001[SpanLine])\u548c\u4e00\u53e5\u5206\u6bb5\u5f52\u7eb3
 * \u90a3\u6bb5\u65f6\u95f4\u7684\u901a\u77e5\u539f\u6587([Note])\u3002
 *
 * \u7528\u7a33\u5b9a\u7684\u4e1c\u897f\u8ba4(\u54ea\u4e00\u5929\u3001\u54ea\u4e00\u5468\u3001\u54ea\u4e00\u53e5\u3001\u53e5\u5b50\u7684 id),\u4e0d\u7528\u5217\u8868\u91cc\u7684\u4f4d\u7f6e:\u4e0b\u9762\u7684\u6570\u636e\u968f\u65f6\u4f1a\u53d8(\u91cd\u505a\u3001\u5220\u9664\u5f80\u4e0a\u4f20\u3001\u5230\u671f)\u3002
 * \u6307\u7684\u4e1c\u897f\u4e0d\u5728\u4e86\u5c31\u9000\u56de\u4e0a\u4e00\u7ea7([KnowData.valid]),\u5220\u9664\u4e5f\u5c31\u4e0d\u4f1a\u843d\u5230\u300c\u73b0\u5728\u6392\u5728\u90a3\u4e2a\u4f4d\u7f6e\u4e0a\u7684\u53e6\u4e00\u6761\u300d\u5934\u4e0a\u3002
 */
internal sealed interface KnowPage {
    data object Topics : KnowPage
    data object Contacts : KnowPage
    data object Clear : KnowPage
    data class Day(val day: Long) : KnowPage
    data class Span(val kind: SpanKind, val start: Long) : KnowPage
    /** \u5f53\u65e5\u5f52\u7eb3\u91cc\u7684\u4e00\u53e5:\u770b\u5b83\u4f9d\u636e\u7684\u5206\u6bb5\u5f52\u7eb3\u3002 */
    data class DayLine(val day: Long, val line: DigestLine) : KnowPage
    /** \u5468\u3001\u6708\u5f52\u7eb3\u91cc\u7684\u4e00\u53e5:\u770b\u5b83\u51fa\u81ea\u54ea\u51e0\u5929\u3001\u54ea\u51e0\u5468\u3002 */
    data class SpanLine(val kind: SpanKind, val start: Long, val line: DigestLine) : KnowPage
    /** \u4e00\u53e5\u5206\u6bb5\u5f52\u7eb3:\u770b\u5b83\u90a3\u6bb5\u65f6\u95f4\u7684\u901a\u77e5\u539f\u6587\u3002 */
    data class Note(val id: String) : KnowPage
}

/** \u8fd9\u4e00\u9875\u5b58\u7740\u7684\u5f52\u7eb3(\u8fd0\u884c\u65f6\u90a3\u51e0\u6761\u6d41\u6b64\u523b\u7684\u503c),\u548c\u7531\u5b83\u7b97\u51fa\u6765\u7684:\u7d22\u5f15\u4e0a\u5217\u54ea\u4e9b\u3001\u67d0\u4e00\u9875\u6307\u7684\u4e1c\u897f\u8fd8\u5728\u4e0d\u5728\u3002 */
internal class KnowData(
    val today: Long,
    /** \u73b0\u5728\u80fd\u505a\u65b0\u7684\u5f52\u7eb3(\u603b\u5f00\u5173\u3001\u300c\u5f53\u65e5\u6d88\u606f\u5f52\u7eb3\u300d\u90fd\u5f00\u7740,\u6a21\u578b\u786e\u8ba4\u8fc7):\u4eca\u5929\u3001\u672c\u5468\u3001\u672c\u6708\u5373\u4f7f\u8fd8\u6ca1\u6709\u4e1c\u897f\u4e5f\u5404\u5360\u4e00\u884c\u3002 */
    val canMake: Boolean,
    val notes: List<DigestNote>,
    val days: List<DayDigest>,
    val weeks: List<SpanDigest>,
    val months: List<SpanDigest>,
) {
    fun spans(kind: SpanKind): List<SpanDigest> = if (kind == SpanKind.Week) weeks else months

    fun current(kind: SpanKind): Long = if (kind == SpanKind.Week) DigestPool.weekOf(today) else DigestPool.monthOf(today)

    fun day(day: Long): DayDigest? = days.firstOrNull { it.day == day }

    fun span(kind: SpanKind, start: Long): SpanDigest? = spans(kind).firstOrNull { it.start == start }

    /** \u7d22\u5f15\u4e0a\u300c\u6bcf\u5929\u300d\u5217\u7684\u65e5\u5b50,\u65b0\u7684\u5728\u524d:\u6709\u5f53\u65e5\u5f52\u7eb3\u7684\u3001\u8fd8\u6709\u5206\u6bb5\u5f52\u7eb3\u7684(\u5f52\u7eb3\u8fd8\u6ca1\u505a\u51fa\u6765\u3001\u6216\u88ab\u5220\u6389\u4e86,\u53e5\u5b50\u8fd8\u5728),\u80fd\u505a\u65f6\u52a0\u4e0a\u4eca\u5929\u3002 */
    fun dayKeys(): List<Long> =
        (days.map { it.day } + notes.map { it.day } + if (canMake) listOf(today) else emptyList()).distinct().sortedDescending()

    /** \u7d22\u5f15\u4e0a\u300c\u6bcf\u5468\u300d\u300c\u6bcf\u6708\u300d\u5217\u7684,\u65b0\u7684\u5728\u524d:\u5b58\u7740\u7684,\u80fd\u505a\u65f6\u52a0\u4e0a\u672c\u5468(\u672c\u6708)\u3002 */
    fun spanKeys(kind: SpanKind): List<Long> =
        (spans(kind).map { it.start } + if (canMake) listOf(current(kind)) else emptyList()).distinct().sortedDescending()

    fun valid(page: KnowPage): Boolean = when (page) {
        KnowPage.Topics, KnowPage.Contacts, KnowPage.Clear -> true
        is KnowPage.Day -> page.day in dayKeys()
        is KnowPage.Span -> page.start in spanKeys(page.kind)
        is KnowPage.DayLine -> day(page.day)?.lines?.contains(page.line) == true
        is KnowPage.SpanLine -> span(page.kind, page.start)?.lines?.contains(page.line) == true
        is KnowPage.Note -> notes.any { it.id == page.id }
    }
}

/** \u5404\u7ea7\u9875\u9762\u90fd\u8981\u7528\u7684\u90a3\u4e9b:\u6570\u636e\u3001\u600e\u4e48\u8d77\u540d\u5b57\u3001\u600e\u4e48\u5199\u65e5\u671f\u3001\u5f80\u4e0b\u4e00\u7ea7\u548c\u56de\u4e0a\u4e00\u7ea7\u3002 */
private class KnowUi(
    val runtime: ProactiveRuntime,
    val data: KnowData,
    val removedDays: Set<Long>,
    val removedSpans: Set<Pair<SpanKind, Long>>,
    val label: (String) -> String,
    val dayText: (Long) -> String,
    val monthText: (Long) -> String,
    val dateFormat: java.text.DateFormat,
    val timeFormat: java.text.DateFormat,
    /** \u300c\u5f52\u7eb3\u5230\u73b0\u5728\u300d\u8fd9\u4f1a\u513f\u70b9\u4e86\u4e5f\u505a\u4e0d\u4e86\u7684\u539f\u56e0;\u505a\u5f97\u4e86\u4e3a null\u3002 */
    val blockedNote: String?,
    val listState: (KnowPage) -> LazyListState,
    val open: (KnowPage) -> Unit,
    val up: () -> Unit,
) {
    /** \u4e00\u4e2a\u6708\u7684\u5f52\u7eb3\u7ba1\u7684\u662f\u7ed3\u675f\u5728\u8fd9\u4e2a\u6708\u7684\u90a3\u51e0\u5468,\u548c\u65e5\u5386\u4e0a\u7684\u6708\u4efd\u5dee\u51e0\u5929:\u628a\u5b9e\u9645\u7ba1\u5230\u7684\u65e5\u5b50\u5199\u51fa\u6765\u3002 */
    fun cover(month: Long): String = DigestPool.monthCover(month).let { "${dayText(it.first)} – ${dayText(it.last)}" }

    fun spanName(kind: SpanKind, start: Long): String =
        if (kind == SpanKind.Week) "${dayText(start)} – ${dayText(start + 6)}" else "${monthText(start)} (${cover(start)})"

    fun time(fromMs: Long, toMs: Long): String {
        val from = timeFormat.format(java.util.Date(fromMs))
        val to = timeFormat.format(java.util.Date(toMs))
        return if (to == from) from else "$from–$to"
    }

    fun noteSub(n: DigestNote): String = listOfNotNull(label(n.packageName), n.title, time(n.fromMs, n.toMs)).joinToString(" · ")

    fun apps(line: DigestLine): String = line.apps.joinToString(" · ") { label(it) }
}

/**
 * \u4e3b\u52a8\u80fd\u529b ›\u300cOrbit \u77e5\u9053\u4e86\u4ec0\u4e48\u300d:\u5f52\u7eb3\u51fa\u7684\u5185\u5bb9,\u548c\u5b83\u4eec\u7684\u5220\u9664\u3002\u5206\u51e0\u7ea7([KnowPage]):\u5148\u662f\u4e00\u9875\u7d22\u5f15,\u70b9\u8fdb\u53bb\u624d\u5217\u53e5\u5b50,
 * \u518d\u70b9\u4e00\u53e5\u770b\u5b83\u662f\u7167\u7740\u4ec0\u4e48\u5199\u7684\u3002\u8bbe\u7f6e\u90fd\u5728\u4e0a\u4e00\u9875([ProactiveScreen]);\u8fd9\u91cc\u4e0d\u770b\u5f00\u5173\u4e5f\u7167\u6837\u663e\u793a\u5b58\u7740\u7684\u4e1c\u897f(\u5173\u7740\u65f6\u4e1c\u897f\u8fd8\u7559\u7740),
 * \u53ea\u6709\u300c\u5f52\u7eb3\u5230\u73b0\u5728\u300d\u90a3\u51e0\u884c\u8981\u5f00\u7740\u3001\u6a21\u578b\u786e\u8ba4\u8fc7\u624d\u7ed9\u3002
 * \u53e5\u5b50\u3001\u6982\u8ff0\u3001\u8bdd\u9898\u540d\u3001\u540d\u5b57\u3001\u901a\u77e5\u539f\u6587\u90fd\u6765\u81ea\u522b\u5904(\u6a21\u578b\u7167\u7740\u901a\u77e5\u5199\u7684\u3001\u901a\u77e5\u91cc\u7684),\u4e00\u5f8b\u5f53\u666e\u901a\u6587\u5b57\u663e\u793a\u3002
 *
 * \u5b58\u7740\u7684\u4e1c\u897f\u80fd\u6709\u51e0\u767e\u884c(\u4e00\u5929\u51e0\u5341\u4e0a\u767e\u53e5\u5206\u6bb5\u5f52\u7eb3,\u8bdd\u9898\u3001\u8054\u7cfb\u4eba\u5404\u51e0\u767e\u4e2a):\u7d22\u5f15\u9875\u53ea\u6709\u5341\u51e0\u884c,\u957f\u7684\u5217\u8868\u90fd\u5728\u4e0b\u4e00\u7ea7,
 * \u4e00\u884c\u4e00\u9879\u6309\u9700\u6e32\u67d3([LazyPage]\u3001[card])\u3002
 */
@Composable
fun ProactiveLearnScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as OrbitApp
    val runtime = app.proactive
    val enabled by runtime.enabled.collectAsState()
    val state by runtime.learnState.collectAsState()
    val topics by runtime.learnTopics.collectAsState()
    val topicsBlocked by runtime.learnTopicsBlocked.collectAsState()
    val removedSpans by runtime.learnDigestRemoved.collectAsState()
    val removedDays by runtime.learnDigestRemovedDays.collectAsState()
    val consent by runtime.consent.collectAsState()
    val level by runtime.learnLevel.collectAsState()
    val limit by runtime.triageLimit.collectAsState()
    val digestOn by runtime.learnDigest.collectAsState()
    val notes by runtime.learnDigestNotes.collectAsState()
    val days by runtime.learnDigestDays.collectAsState()
    val weeks by runtime.learnDigestWeeks.collectAsState()
    val months by runtime.learnDigestMonths.collectAsState()
    val contactsView by runtime.learnContactsView.collectAsState()
    val contacts = contactsView.contacts
    var editRelation by remember { mutableStateOf<ObservedContact?>(null) }
    var merging by remember { mutableStateOf<ObservedTopic?>(null) }
    // \u6a21\u578b\u914d\u7f6e\u548c\u7528\u91cf\u8d26\u672c\u53ea\u5728\u4e3b\u52a8\u80fd\u529b\u5f00\u7740\u65f6\u624d\u78b0(\u548c\u4e3b\u52a8\u80fd\u529b\u9875\u4e00\u6837);\u8bdd\u9898\u548c\u5220\u9664\u5173\u7740\u65f6\u4e5f\u80fd\u7528
    var usageTick by remember { mutableStateOf(0) }
    val budgetOut = remember(enabled, state, limit, usageTick) {
        if (!enabled) false else runtime.triageUsage().let { (tokens, calls) ->
            ProactiveBudget.exhausted(tokens, calls, limit) != null
        }
    }
    if (enabled) {
        val version by remember { runtime.usageVersion() }.collectAsState()
        LaunchedEffect(version) { usageTick++ }
    }

    var target by remember { mutableStateOf<TriageTarget?>(null) }
    var targetRead by remember { mutableStateOf(0) }
    LaunchedEffect(enabled, consent, targetRead) { target = if (enabled) runtime.triageTarget() else null }
    LifecycleResumeEffect(Unit) {
        targetRead++
        // \u6253\u5f00(\u56de\u5230)\u672c\u9875\u65f6\u8bfb\u51fa\u8bdd\u9898\u6c60\u5e76\u6574\u7406\u4e00\u904d
        runtime.onLearn { open() }
        onPauseOrDispose {}
    }
    var confirmClearAll by remember { mutableStateOf(false) }
    var confirmClearApp by remember { mutableStateOf<String?>(null) }
    var labels by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    LaunchedEffect(Unit) {
        labels = withContext(Dispatchers.IO) {
            runCatching { launchableApps(app.packageManager, app.packageName) }.getOrDefault(emptyList()).toMap()
        }
    }
    fun label(pkg: String) = labels[pkg] ?: pkg
    val dateFormat = remember { android.text.format.DateFormat.getMediumDateFormat(context) }
    val timeFormat = remember { android.text.format.DateFormat.getTimeFormat(context) }
    // \u300c11\u67089\u65e5\u300d\u300c2026\u5e7411\u6708\u300d:\u6309\u7cfb\u7edf\u8bed\u8a00\u548c\u5386\u6cd5\u7684\u5199\u6cd5(\u7cfb\u7edf\u81ea\u5df1\u7684\u683c\u5f0f\u5668,\u4e0d\u62ff\u5b83\u7684\u5199\u6cd5\u53bb\u5582\u522b\u7684\u683c\u5f0f\u5668)
    val dayFormat = remember { android.icu.text.DateFormat.getInstanceForSkeleton("MMMd", java.util.Locale.getDefault()) }
    val monthFormat = remember { android.icu.text.DateFormat.getInstanceForSkeleton("yMMMM", java.util.Locale.getDefault()) }
    fun dayText(epochDay: Long): String = dayFormat.format(java.util.Date(java.time.LocalDate.ofEpochDay(epochDay).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()))
    fun monthText(epochDay: Long): String = monthFormat.format(java.util.Date(java.time.LocalDate.ofEpochDay(epochDay).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()))
    val gate = TriageGate.of(enabled, consent, target)
    // \u5df2\u7ecf\u5f52\u7eb3\u51fa\u7684\u4e1c\u897f\u5173\u4e86\u5f00\u5173\u4e5f\u8fd8\u7559\u7740(\u53ea\u662f\u4e0d\u518d\u505a\u65b0\u7684)\u3002\u300c\u5f52\u7eb3\u5230\u73b0\u5728\u300d\u90a3\u51e0\u884c\u53ea\u5728\u771f\u80fd\u505a\u7684\u65f6\u5019\u7ed9
    val canMake = enabled && digestOn && gate == TriageGate.Ready
    val blockedNote = makeBlocked(budgetOut, state.status)?.let { stringResource(it) }
    val today = java.time.LocalDate.now().toEpochDay()
    val data = remember(today, canMake, notes, days, weeks, months) { KnowData(today, canMake, notes, days, weeks, months) }

    // \u4e00\u7ea7\u4e00\u7ea7\u5f80\u4e0b\u8d70\u7684\u6808(\u7a7a\u7684\u662f\u7d22\u5f15)\u3002\u6307\u7684\u4e1c\u897f\u4e0d\u5728\u4e86\u7684\u90a3\u51e0\u7ea7\u4e0d\u663e\u793a,\u5e76\u4ece\u6808\u91cc\u53bb\u6389
    var stack by remember { mutableStateOf(listOf<KnowPage>()) }
    val shown = stack.dropLastWhile { !data.valid(it) }
    LaunchedEffect(shown, stack) { if (shown != stack) stack = shown }
    // \u5404\u7ea7\u9875\u9762\u6eda\u5230\u54ea\u513f\u4e86:\u4ece\u4e0b\u4e00\u7ea7\u56de\u6765\u65f6\u8fd8\u5728\u539f\u5904;\u90a3\u4e00\u7ea7\u4ece\u6808\u91cc\u51fa\u53bb\u4e86\u5c31\u4e0d\u7559
    val indexScroll = rememberScrollState()
    val listStates = remember { HashMap<KnowPage, LazyListState>() }
    LaunchedEffect(shown) { listStates.keys.retainAll(shown.toSet()) }
    val up = { if (shown.isEmpty()) onBack() else stack = shown.dropLast(1) }
    // \u8fd4\u56de\u5148\u9000\u56de\u4e0a\u4e00\u7ea7,\u5230\u7d22\u5f15\u4e86\u624d\u79bb\u5f00\u8fd9\u4e00\u9875
    BackHandler(onBack = up)
    var moreDays by remember { mutableStateOf(false) }
    var moreWeeks by remember { mutableStateOf(false) }
    var moreMonths by remember { mutableStateOf(false) }

    val ui = KnowUi(
        runtime, data, removedDays, removedSpans, ::label, ::dayText, ::monthText, dateFormat, timeFormat, blockedNote,
        listState = { listStates.getOrPut(it) { LazyListState() } },
        open = { stack = shown + it },
        up = up,
    )
    when (val page = shown.lastOrNull()) {
        null -> IndexPage(
            ui, indexScroll, topics.size, contacts.size,
            moreDays, { moreDays = true }, moreWeeks, { moreWeeks = true }, moreMonths, { moreMonths = true },
        )
        is KnowPage.Day -> DayPage(ui, page)
        is KnowPage.Span -> SpanPage(ui, page)
        is KnowPage.DayLine -> DayLinePage(ui, page)
        is KnowPage.SpanLine -> SpanLinePage(ui, page)
        is KnowPage.Note -> NotePage(ui, page)
        KnowPage.Topics -> TopicsPage(ui, topics, level, state.status == LearnStatus.StoreUnavailable) { merging = it }
        KnowPage.Contacts -> ContactsPage(ui, contacts, topics) { editRelation = it }
        KnowPage.Clear -> ClearPage(
            ui, remember(topics, contacts, notes, days, weeks, months, state.journalApps, labels) {
                clearableApps(topics, contacts, notes, days, weeks + months, state.journalApps).sortedBy { label(it).lowercase() }
            },
            topicsBlocked, contactsView.blocked, { confirmClearAll = true }, { confirmClearApp = it },
        )
    }

    if (confirmClearAll) {
        OrbitDialog(
            onDismissRequest = { confirmClearAll = false },
            title = { Text(stringResource(R.string.proactive_learn_clear_all)) },
            text = { Text(stringResource(R.string.proactive_learn_clear_all_body)) },
            confirmButton = {
                TextButton({
                    runtime.onLearn { clearAll() }
                    confirmClearAll = false
                }) { Text(stringResource(R.string.proactive_learn_delete)) }
            },
            dismissButton = { TextButton({ confirmClearAll = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    editRelation?.let { c ->
        // \u5173\u7cfb\u7531\u7528\u6237\u8bbe:\u5217\u51fa\u51e0\u79cd\u5173\u7cfb\u548c\u300c\u4e0d\u786e\u5b9a\u300d;\u300c\u4ea4\u56de\u7ed9 Orbit \u5224\u65ad\u300d\u662f\u6e05\u6389\u7528\u6237\u8bbe\u7684
        OrbitDialog(
            onDismissRequest = { editRelation = null },
            title = { Text(stringResource(R.string.proactive_learn_relation_title, c.name)) },
            text = {
                Column {
                    ContactRelation.entries.forEach { r ->
                        TextButton({
                            runtime.onLearn { setContactRelation(c.id, r) }
                            editRelation = null
                        }) { Text(stringResource(relationLabel(r)) + if (c.userRelation == r) " ✓" else "") }
                    }
                    if (c.userRelation != null) {
                        TextButton({
                            runtime.onLearn { setContactRelation(c.id, null) }
                            editRelation = null
                        }) { Text(stringResource(R.string.proactive_learn_relation_reset)) }
                    }
                }
            },
            // \u70b9\u4e00\u9879\u5c31\u8bbe\u597d\u5e76\u5173\u6389,\u6240\u4ee5\u53ea\u6709\u300c\u53d6\u6d88\u300d\u4e00\u4e2a\u6309\u94ae\u3002\u5b83\u8981\u653e\u5728 confirmButton \u4e0a:OrbitDialog \u603b\u4f1a\u753b\u51fa\u90a3\u4e00\u683c,
            // \u653e\u5728 dismissButton \u4e0a\u7684\u8bdd\u65c1\u8fb9\u4f1a\u591a\u51fa\u4e00\u4e2a\u6ca1\u6709\u5b57\u7684\u84dd\u8272\u6309\u94ae(\u548c\u300c\u5e94\u7528\u8bbf\u95ee\u300d\u91cc\u6539\u5206\u7c7b\u7684\u5f39\u7a97\u540c\u4e00\u4e2a\u5199\u6cd5)
            confirmButton = { TextButton({ editRelation = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    merging?.let { t ->
        // \u628a\u8fd9\u4e2a\u8bdd\u9898\u5e76\u8fdb\u53e6\u4e00\u4e2a:\u5217\u51fa\u5176\u4ed6\u8bdd\u9898(\u540d\u5b57\u50cf\u7684\u6392\u5728\u524d\u9762),\u70b9\u4e00\u4e2a\u5c31\u5e76\u597d\u5e76\u5173\u6389\u3002\u5e76\u4e86\u5206\u4e0d\u5f00,\u5f39\u7a97\u91cc\u5199\u660e\u3002
        // \u8bdd\u9898\u53ef\u4ee5\u6709\u51e0\u767e\u4e2a:\u5217\u8868\u9650\u9ad8\u3001\u80fd\u6eda\u3002
        // \u5148\u540e\u53ea\u5728\u5f39\u7a97\u6253\u5f00\u65f6\u6392\u4e00\u6b21:\u5f00\u7740\u7684\u65f6\u5019\u8bdd\u9898\u6c60\u4f1a\u53d8(\u6765\u4e86\u4e00\u6279\u5f52\u7eb3\u3001\u6709\u901a\u77e5\u88ab\u70b9\u5f00),\u8ddf\u7740\u91cd\u6392\u7684\u8bdd,
        // \u624b\u6307\u843d\u4e0b\u53bb\u7684\u90a3\u4e00\u884c\u53ef\u80fd\u5df2\u7ecf\u6362\u6210\u4e86\u522b\u7684\u8bdd\u9898,\u800c\u70b9\u4e00\u4e0b\u5c31\u5e76\u4e86\u3001\u5206\u4e0d\u5f00\u3002\u4e2d\u9014\u6ca1\u4e86\u7684\u8bdd\u9898\u4ece\u5217\u8868\u91cc\u53bb\u6389
        val order = remember(t.id) { TopicPool.mergeCandidates(t, topics, System.currentTimeMillis()).map { it.id } }
        val others = remember(order, topics) { topics.associateBy { it.id }.let { now -> order.mapNotNull(now::get) } }
        OrbitDialog(
            onDismissRequest = { merging = null },
            title = { Text(stringResource(R.string.proactive_learn_topic_merge_title, t.label)) },
            text = {
                Column {
                    Text(stringResource(R.string.proactive_learn_topic_merge_body))
                    LazyColumn(Modifier.heightIn(max = 320.dp).testTag("merge_targets")) {
                        items(others, key = { it.id }) { other ->
                            TextButton({
                                runtime.onLearn { mergeTopic(t.id, other.id) }
                                merging = null
                            }) { Text(other.label + " · " + stringResource(kindLabel(other.kind))) }
                        }
                    }
                }
            },
            // \u53ea\u6709\u300c\u53d6\u6d88\u300d\u4e00\u4e2a\u6309\u94ae,\u653e\u5728 confirmButton \u4e0a(\u540c\u4e0a\u9762\u6539\u5173\u7cfb\u7684\u5f39\u7a97)
            confirmButton = { TextButton({ merging = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    confirmClearApp?.let { pkg ->
        OrbitDialog(
            onDismissRequest = { confirmClearApp = null },
            title = { Text(stringResource(R.string.proactive_learn_clear_app, label(pkg))) },
            text = { Text(stringResource(R.string.proactive_learn_clear_app_body, label(pkg))) },
            confirmButton = {
                TextButton({
                    runtime.onLearn { clearApp(pkg) }
                    confirmClearApp = null
                }) { Text(stringResource(R.string.proactive_learn_delete)) }
            },
            dismissButton = { TextButton({ confirmClearApp = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

// ---- \u9875\u9762\u7684\u9aa8\u67b6:\u957f\u5217\u8868\u4e00\u884c\u4e00\u9879\u6309\u9700\u6e32\u67d3 ----

/** \u5e26\u8fd4\u56de\u7684\u9876\u680f\u4e0b\u9762\u4e00\u4e2a\u6309\u9700\u6e32\u67d3\u7684\u5217\u8868(\u548c [PageScaffold] \u4e00\u6837\u7684\u7559\u767d,\u53ea\u662f\u4e0d\u4e00\u6b21\u628a\u6240\u6709\u884c\u90fd\u753b\u51fa\u6765)\u3002 */
@Composable
private fun LazyPage(title: String, onBack: () -> Unit, state: LazyListState, content: LazyListScope.() -> Unit) {
    PageBackground {
        Column(Modifier.fillMaxSize()) {
            TopBar(title, OrbitIcons.Back, onBack, stringResource(R.string.back))
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars),
                state = state,
                contentPadding = PaddingValues(start = OrbitSpace.Page, end = OrbitSpace.Page, top = OrbitSpace.S4, bottom = OrbitSpace.S24),
                content = content,
            )
        }
    }
}

/** \u4e00\u5f20\u5361\u7247\u91cc\u7684\u5404\u9879:\u884c([row],\u6709\u5206\u9694\u7ebf)\u548c\u8bf4\u660e([note],\u6ca1\u6709)\u3002 */
private class CardRows {
    class Entry(val key: String?, val isRow: Boolean, val content: @Composable (first: Boolean) -> Unit)

    val entries = ArrayList<Entry>()

    /** [key]:\u8fd9\u4e00\u884c\u6307\u7684\u4e1c\u897f(\u53e5\u5b50\u7684 id \u4e4b\u7c7b),\u5217\u8868\u53d8\u4e86\u5b83\u4e5f\u8ba4\u5f97\u51fa\u662f\u540c\u4e00\u884c;\u6ca1\u6709\u5c31\u6309\u4f4d\u7f6e\u3002[first]:\u5b83\u524d\u9762\u8fd9\u5f20\u5361\u91cc\u8fd8\u6ca1\u6709\u522b\u7684\u884c\u3002 */
    fun row(key: String? = null, content: @Composable (first: Boolean) -> Unit) {
        entries += Entry(key, true, content)
    }

    fun note(content: @Composable () -> Unit) {
        entries += Entry(null, false) { content() }
    }
}

/** \u4e00\u5f20\u5361\u62c6\u6210\u61d2\u52a0\u8f7d\u7684\u884c\u65f6,\u6bcf\u884c\u7684\u5706\u89d2:\u9996\u884c\u4e0a\u5706\u3001\u672b\u884c\u4e0b\u5706\u3002 */
private fun cardRowShape(i: Int, n: Int): RoundedCornerShape {
    val r = OrbitRadius.Card
    return RoundedCornerShape(
        topStart = if (i == 0) r else 0.dp, topEnd = if (i == 0) r else 0.dp,
        bottomStart = if (i == n - 1) r else 0.dp, bottomEnd = if (i == n - 1) r else 0.dp,
    )
}

/**
 * \u61d2\u52a0\u8f7d\u5217\u8868\u91cc\u7684\u4e00\u5f20\u5206\u7ec4\u5361\u7247([GroupCard] \u7684\u6837\u5b50,\u62c6\u6210\u4e00\u884c\u4e00\u9879)\u3002[id] \u5728\u8fd9\u4e00\u9875\u91cc\u4e0d\u80fd\u91cd\u590d\u3002
 * \u5217\u8868\u91cc\u7684 key \u91cd\u4e86\u4f1a\u5d29,\u6240\u4ee5\u884c\u81ea\u5df1\u5e26\u7684 key \u4e07\u4e00\u91cd\u4e86(\u5b58\u7740\u7684\u6570\u636e\u91cc\u6709\u4e24\u4e2a\u4e00\u6837\u7684 id)\u5c31\u9000\u56de\u6309\u4f4d\u7f6e\u3002
 */
private fun LazyListScope.card(id: String, build: CardRows.() -> Unit) {
    val entries = CardRows().apply(build).entries
    if (entries.isEmpty()) return
    val firstRow = entries.indexOfFirst { it.isRow }
    val seen = HashSet<String>()
    val keys = entries.mapIndexed { i, e -> e.key?.let { "$id/k:$it" }?.takeIf(seen::add) ?: "$id/#$i" }
    itemsIndexed(entries, key = { i, _ -> keys[i] }, contentType = { _, e -> if (e.isRow) 1 else 0 }) { i, e ->
        Box(
            Modifier.fillMaxWidth().padding(bottom = if (i == entries.lastIndex) 12.dp else 0.dp)
                .clip(cardRowShape(i, entries.size)).background(OrbitTheme.colors.surface),
        ) { e.content(i == firstRow) }
    }
}

private fun LazyListScope.label(id: String, text: @Composable () -> String) {
    item(key = "label:$id", contentType = 2) { GroupLabel(text()) }
}

// ---- \u7d22\u5f15 ----

/** \u4e00\u4efd\u5f52\u7eb3\u5728\u7d22\u5f15\u4e0a\u7684\u90a3\u4e00\u884c\u5c0f\u5b57:\u6709\u6982\u8ff0\u5199\u6982\u8ff0;\u6ca1\u6709(\u8001\u7684\u3001\u88ab\u6e05\u6389\u4e86)\u5199\u300c\u51e0\u53e5 · \u54ea\u4e9b App\u300d;\u4e00\u53e5\u90fd\u6ca1\u6709\u7684\u5199 [empty]\u3002 */
@Composable
private fun digestSub(ui: KnowUi, brief: String, lines: List<DigestLine>, empty: Int): String = when {
    lines.isEmpty() -> stringResource(empty)
    brief.isNotEmpty() -> brief
    else -> (listOf(stringResource(R.string.proactive_know_lines, lines.size)) + lines.flatMap { it.apps }.distinct().take(3).map(ui.label)).joinToString(" · ")
}

@Composable
private fun dayTitle(ui: KnowUi, day: Long): String = when (day) {
    ui.data.today -> stringResource(R.string.proactive_learn_day_today)
    ui.data.today - 1 -> stringResource(R.string.proactive_learn_day_yesterday)
    else -> ui.dayText(day)
}

@Composable
private fun daySub(ui: KnowUi, day: Long): String {
    val d = ui.data.day(day)
    val count = ui.data.notes.count { it.day == day }
    return when {
        d != null -> digestSub(ui, d.brief, d.lines, R.string.proactive_learn_day_nothing)
        day in ui.removedDays -> stringResource(R.string.proactive_know_removed)
        count > 0 -> stringResource(R.string.proactive_know_pending, count)
        else -> stringResource(R.string.proactive_learn_empty)
    }
}

@Composable
private fun spanTitle(ui: KnowUi, kind: SpanKind, start: Long): String = when {
    start != ui.data.current(kind) -> ui.spanName(kind, start)
    kind == SpanKind.Week -> stringResource(R.string.proactive_learn_week_this)
    else -> stringResource(R.string.proactive_learn_month_this)
}

@Composable
private fun spanSub(ui: KnowUi, kind: SpanKind, start: Long): String {
    val d = ui.data.span(kind, start)
    return when {
        d != null -> digestSub(ui, d.brief, d.lines, R.string.proactive_learn_span_nothing)
        (kind to start) in ui.removedSpans -> stringResource(R.string.proactive_know_removed)
        else -> stringResource(R.string.proactive_learn_empty)
    }
}

/** \u7d22\u5f15\u4e0a\u5148\u5217\u51e0\u884c,\u66f4\u65e9\u7684\u70b9\u4e00\u4e0b\u518d\u5c55\u5f00(\u6bcf\u5929\u6700\u591a\u4e09\u5341\u591a\u884c\u3001\u6bcf\u5468\u4e8c\u5341\u591a\u884c,\u4e0d\u5fc5\u61d2\u52a0\u8f7d,\u4f46\u4e5f\u4e0d\u5fc5\u4e00\u4e0a\u6765\u5168\u6446\u51fa\u6765)\u3002 */
private const val INDEX_DAYS = 7
private const val INDEX_WEEKS = 4
private const val INDEX_MONTHS = 3

@Composable
private fun IndexPage(
    ui: KnowUi, scroll: ScrollState, topics: Int, contacts: Int,
    moreDays: Boolean, onMoreDays: () -> Unit, moreWeeks: Boolean, onMoreWeeks: () -> Unit, moreMonths: Boolean, onMoreMonths: () -> Unit,
) {
    PageScaffold(stringResource(R.string.proactive_learn_title), ui.up, scrollState = scroll) {
        @Composable
        fun <T> section(title: Int, keys: List<T>, shown: Int, more: Boolean, onMore: () -> Unit, row: @Composable (T, Boolean) -> Unit) {
            if (keys.isEmpty()) return
            GroupLabel(stringResource(title))
            GroupCard {
                val visible = if (more) keys else keys.take(shown)
                visible.forEachIndexed { i, k -> row(k, i == 0) }
                if (visible.size < keys.size) {
                    ListRow(null, stringResource(R.string.proactive_know_older, keys.size - visible.size), onClick = onMore)
                }
            }
        }
        section(R.string.proactive_know_days, ui.data.dayKeys(), INDEX_DAYS, moreDays, onMoreDays) { day, first ->
            ListRow(null, dayTitle(ui, day), daySub(ui, day), first = first, onClick = { ui.open(KnowPage.Day(day)) }) { RowChevron() }
        }
        for (kind in SpanKind.entries) {
            val week = kind == SpanKind.Week
            section(
                if (week) R.string.proactive_know_weeks else R.string.proactive_know_months, ui.data.spanKeys(kind),
                if (week) INDEX_WEEKS else INDEX_MONTHS, if (week) moreWeeks else moreMonths, if (week) onMoreWeeks else onMoreMonths,
            ) { start, first ->
                ListRow(null, spanTitle(ui, kind, start), spanSub(ui, kind, start), first = first, onClick = { ui.open(KnowPage.Span(kind, start)) }) { RowChevron() }
            }
        }
        GroupLabel(stringResource(R.string.proactive_learn_topics))
        GroupCard {
            ListRow(
                null, stringResource(R.string.proactive_know_topics), stringResource(R.string.proactive_know_count, topics),
                first = true, onClick = { ui.open(KnowPage.Topics) },
            ) { RowChevron() }
            ListRow(
                null, stringResource(R.string.proactive_learn_contacts), stringResource(R.string.proactive_know_count, contacts),
                onClick = { ui.open(KnowPage.Contacts) },
            ) { RowChevron() }
        }
        GroupCard {
            ListRow(null, stringResource(R.string.proactive_know_clear), first = true, onClick = { ui.open(KnowPage.Clear) }) { RowChevron() }
        }
    }
}

// ---- \u67d0\u4e00\u5929:\u5f53\u65e5\u5f52\u7eb3\u7684\u53e5\u5b50,\u548c\u8fd9\u4e00\u5929\u7684\u5206\u6bb5\u5f52\u7eb3 ----

@Composable
private fun DayPage(ui: KnowUi, page: KnowPage.Day) {
    val day = page.day
    val isToday = day == ui.data.today
    val d = ui.data.day(day)
    val mine = remember(ui.data.notes, day) { ui.data.notes.filter { it.day == day }.sortedByDescending { it.toMs } }
    val canMake = isToday && ui.data.canMake
    val title = if (isToday || day == ui.data.today - 1) dayTitle(ui, day) else stringResource(R.string.proactive_learn_day_of, ui.dayText(day))
    LazyPage(title, ui.up, ui.listState(page)) {
        card("digest") {
            dayNote(d, day in ui.removedDays, isToday, ui.data.canMake)?.let { text -> note { EmptyNote(stringResource(text)) } }
            d?.lines?.forEach { line ->
                row { first -> ListRow(null, line.text, ui.apps(line), first = first, onClick = { ui.open(KnowPage.DayLine(day, line)) }) { RowChevron() } }
            }
            // \u8fd9\u4e00\u5929\u7684\u53e5\u5b50\u592a\u591a\u3001\u6ca1\u80fd\u5168\u653e\u8fdb\u53bb\u7684:\u8bf4\u51fa\u6765,\u8fd9\u4e00\u4efd\u4e0d\u662f\u7167\u7740\u5168\u90e8\u5199\u7684
            if (d != null && d.leftOut > 0) note { EmptyNote(stringResource(R.string.proactive_learn_left_out, d.leftOut)) }
            if (canMake) row { first ->
                val made = d?.let { stringResource(R.string.proactive_learn_day_made, ui.timeFormat.format(java.util.Date(it.madeAtMs))) }
                // \u9884\u7b97\u7528\u5b8c\u4e86\u4e4b\u7c7b:\u70b9\u4e86\u4e5f\u53d1\u4e0d\u51fa\u53bb,\u5199\u660e\u539f\u56e0,\u4e0d\u7ed9\u6309\u94ae(\u7167\u6837\u80fd\u70b9\u7684\u8bdd,\u70b9\u4e86\u6ca1\u6709\u4efb\u4f55\u53cd\u5e94)
                ListRow(
                    null, stringResource(R.string.proactive_learn_day_make), ui.blockedNote ?: made, first = first,
                    onClick = if (ui.blockedNote != null) null else ({ ui.runtime.onLearn { digestToday() } }),
                ) {
                    if (ui.blockedNote == null) TextButton({ ui.runtime.onLearn { digestToday() } }, Modifier.testTag("proactive-learn-day-make")) {
                        Text(stringResource(R.string.proactive_learn_day_make_action))
                    }
                }
            }
            if (d != null) row { first ->
                ListRow(null, stringResource(R.string.proactive_learn_delete), first = first, onClick = { ui.runtime.onLearn { deleteDay(day) } })
            }
        }
        label("notes") {
            if (isToday) stringResource(R.string.proactive_learn_digest_today) else stringResource(R.string.proactive_learn_digest_of, ui.dayText(day))
        }
        card("notes") {
            if (mine.isEmpty()) note {
                EmptyNote(stringResource(if (isToday) R.string.proactive_learn_digest_empty else R.string.proactive_know_notes_gone))
            }
            mine.forEach { n -> row(n.id) { first -> NoteRow(ui, n, first) } }
        }
    }
}

/** \u4e00\u53e5\u5206\u6bb5\u5f52\u7eb3:\u70b9\u5f00\u770b\u5b83\u90a3\u6bb5\u65f6\u95f4\u7684\u901a\u77e5\u539f\u6587;\u53f3\u8fb9\u5220\u6389\u3002 */
@Composable
private fun NoteRow(ui: KnowUi, n: DigestNote, first: Boolean) {
    ListRow(null, n.text, ui.noteSub(n), first = first, onClick = { ui.open(KnowPage.Note(n.id)) }) {
        TextButton({ ui.runtime.onLearn { deleteNote(n.id) } }) { Text(stringResource(R.string.proactive_learn_delete)) }
    }
}

// ---- \u67d0\u4e00\u5468\u3001\u67d0\u4e2a\u6708 ----

@Composable
private fun SpanPage(ui: KnowUi, page: KnowPage.Span) {
    val kind = page.kind
    val start = page.start
    val isWeek = kind == SpanKind.Week
    val current = start == ui.data.current(kind)
    val d = ui.data.span(kind, start)
    val canMake = current && ui.data.canMake
    val title = when {
        current && isWeek -> stringResource(R.string.proactive_learn_week_this)
        current -> stringResource(R.string.proactive_learn_month_this) + " (${ui.cover(start)})"
        else -> stringResource(if (isWeek) R.string.proactive_learn_week_of else R.string.proactive_learn_month_of, ui.spanName(kind, start))
    }
    LazyPage(title, ui.up, ui.listState(page)) {
        card("digest") {
            spanNote(d, (kind to start) in ui.removedSpans, kind, canMake)?.let { text -> note { EmptyNote(stringResource(text)) } }
            d?.lines?.forEach { line ->
                // \u4e00\u53e5\u4e0b\u9762\u5199\u5b83\u662f\u54ea\u51e0\u5929\u7684(\u5468\u5f52\u7eb3)\u3001\u6765\u81ea\u54ea\u4e9b App
                val sub = ((if (isWeek) line.days.sorted().map(ui.dayText) else emptyList()) + line.apps.map(ui.label)).joinToString(" · ")
                row { first -> ListRow(null, line.text, sub, first = first, onClick = { ui.open(KnowPage.SpanLine(kind, start, line)) }) { RowChevron() } }
            }
            if (d != null && d.leftOut > 0) note { EmptyNote(stringResource(R.string.proactive_learn_left_out, d.leftOut)) }
            if (canMake) row { first ->
                val made = d?.let {
                    val at = java.util.Date(it.madeAtMs)
                    stringResource(R.string.proactive_learn_day_made, ui.dateFormat.format(at) + " " + ui.timeFormat.format(at))
                }
                val make = { ui.runtime.onLearn { if (isWeek) digestWeek() else digestMonth() } }
                ListRow(
                    null, stringResource(if (isWeek) R.string.proactive_learn_week_make else R.string.proactive_learn_month_make),
                    ui.blockedNote ?: made, first = first, onClick = if (ui.blockedNote != null) null else make,
                ) {
                    if (ui.blockedNote == null) TextButton(make, Modifier.testTag("proactive-learn-${kind.name.lowercase()}-make")) {
                        Text(stringResource(R.string.proactive_learn_day_make_action))
                    }
                }
            }
            if (d != null) row { first ->
                ListRow(null, stringResource(R.string.proactive_learn_delete), first = first, onClick = { ui.runtime.onLearn { deleteSpan(kind, start) } })
            }
        }
        // \u8fd9\u4e00\u5468\u7684\u5404\u5929(\u8fd9\u4e2a\u6708\u7684\u5404\u5468):\u8fd9\u4e00\u4efd\u8fd8\u6ca1\u505a\u51fa\u6765\u7684\u65f6\u5019,\u4ece\u8fd9\u91cc\u4e5f\u770b\u5f97\u5230\u8fd9\u6bb5\u65f6\u95f4\u91cc\u5df2\u7ecf\u6709\u7684\u4e1c\u897f
        if (isWeek) {
            val inWeek = ui.data.dayKeys().filter { DigestPool.weekOf(it) == start }
            if (inWeek.isNotEmpty()) {
                label("days") { stringResource(R.string.proactive_know_days) }
                card("days") {
                    inWeek.forEach { day ->
                        row(day.toString()) { first ->
                            ListRow(null, dayTitle(ui, day), daySub(ui, day), first = first, onClick = { ui.open(KnowPage.Day(day)) }) { RowChevron() }
                        }
                    }
                }
            }
        } else {
            val inMonth = ui.data.spanKeys(SpanKind.Week).filter { DigestPool.monthOfWeek(it) == start }
            if (inMonth.isNotEmpty()) {
                label("weeks") { stringResource(R.string.proactive_know_weeks) }
                card("weeks") {
                    inMonth.forEach { w ->
                        row(w.toString()) { first ->
                            ListRow(null, spanTitle(ui, SpanKind.Week, w), spanSub(ui, SpanKind.Week, w), first = first, onClick = { ui.open(KnowPage.Span(SpanKind.Week, w)) }) { RowChevron() }
                        }
                    }
                }
            }
        }
    }
}

// ---- \u4e00\u53e5\u7684\u4f9d\u636e ----

/** \u5f53\u65e5\u5f52\u7eb3\u91cc\u7684\u4e00\u53e5\u662f\u7167\u7740\u54ea\u51e0\u53e5\u5206\u6bb5\u5f52\u7eb3\u5199\u7684(\u53e5\u5b50\u4e0a\u8bb0\u7740\u5b83\u4eec\u7684 id;\u5206\u6bb5\u5f52\u7eb3\u53ea\u7559\u516b\u5929,\u8fc7\u671f\u7684\u3001\u5220\u6389\u7684\u8bf4\u4e2a\u6570)\u3002 */
@Composable
private fun DayLinePage(ui: KnowUi, page: KnowPage.DayLine) {
    val line = page.line
    val found = remember(ui.data.notes, line) { ui.data.notes.filter { it.id in line.notes }.sortedBy { it.fromMs } }
    val gone = line.notes.size - found.size
    LazyPage(stringResource(R.string.proactive_know_basis), ui.up, ui.listState(page)) {
        label("line") { stringResource(R.string.proactive_know_basis_line) }
        card("line") { row { first -> ListRow(null, line.text, ui.apps(line), first = first) } }
        label("notes") { stringResource(R.string.proactive_know_basis_notes) }
        card("notes") {
            if (found.isEmpty()) note { EmptyNote(stringResource(R.string.proactive_know_basis_none)) }
            found.forEach { n -> row(n.id) { first -> NoteRow(ui, n, first) } }
            if (found.isNotEmpty() && gone > 0) note { EmptyNote(stringResource(R.string.proactive_know_basis_gone, gone)) }
        }
    }
}

/**
 * \u5468\u3001\u6708\u5f52\u7eb3\u91cc\u7684\u4e00\u53e5\u51fa\u81ea\u54ea\u51e0\u5929\u3001\u54ea\u51e0\u5468:\u53e5\u5b50\u4e0a\u53ea\u8bb0\u5230\u300c\u54ea\u51e0\u5929(\u54ea\u51e0\u5468)\u300d,\u6ca1\u8bb0\u662f\u5176\u4e2d\u54ea\u4e00\u53e5,\u6240\u4ee5\u70b9\u5f00\u662f\u53bb\u90a3\u4e00\u5929(\u90a3\u4e00\u5468)\u7684\u9875\u9762\u3002
 * \u90a3\u4e00\u4efd\u5df2\u7ecf\u5230\u671f\u6216\u5220\u6389\u4e86\u7684\u53ea\u5199\u4e00\u53e5,\u4e0d\u80fd\u70b9\u3002
 */
@Composable
private fun SpanLinePage(ui: KnowUi, page: KnowPage.SpanLine) {
    val line = page.line
    val isWeek = page.kind == SpanKind.Week
    LazyPage(stringResource(R.string.proactive_know_basis), ui.up, ui.listState(page)) {
        label("line") { stringResource(R.string.proactive_know_basis_line) }
        card("line") { row { first -> ListRow(null, line.text, ui.apps(line), first = first) } }
        label("from") { stringResource(if (isWeek) R.string.proactive_know_basis_days else R.string.proactive_know_basis_weeks) }
        card("from") {
            val from = (if (isWeek) line.days else line.weeks).distinct().sorted()
            if (from.isEmpty()) note { EmptyNote(stringResource(R.string.proactive_know_basis_none)) }
            from.forEach { key ->
                row(key.toString()) { first ->
                    if (isWeek) {
                        val there = key in ui.data.dayKeys()
                        ListRow(
                            null, ui.dayText(key), if (there) daySub(ui, key) else stringResource(R.string.proactive_know_gone), first = first,
                            onClick = if (there) ({ ui.open(KnowPage.Day(key)) }) else null,
                        ) { if (there) RowChevron() }
                    } else {
                        val there = ui.data.span(SpanKind.Week, key) != null
                        ListRow(
                            null, ui.spanName(SpanKind.Week, key),
                            if (there) spanSub(ui, SpanKind.Week, key) else stringResource(R.string.proactive_know_gone), first = first,
                            onClick = if (there) ({ ui.open(KnowPage.Span(SpanKind.Week, key)) }) else null,
                        ) { if (there) RowChevron() }
                    }
                }
            }
        }
    }
}

/**
 * \u4e00\u53e5\u5206\u6bb5\u5f52\u7eb3\u662f\u7167\u7740\u54ea\u4e9b\u901a\u77e5\u5199\u7684\u3002\u53e5\u5b50\u53ea\u8bb0\u4e86 App\u3001\u4f1a\u8bdd\u540d\u548c\u8d77\u6b62\u65f6\u95f4,\u6240\u4ee5\u5217\u7684\u662f\u90a3\u4e2a\u4f1a\u8bdd(\u6ca1\u8bb0\u4f1a\u8bdd\u540d\u7684\u662f\u90a3\u4e2a App)
 * \u5728\u90a3\u6bb5\u65f6\u95f4\u91cc\u8fd8\u5b58\u7740\u7684\u901a\u77e5,\u53ef\u80fd\u6bd4\u5f53\u65f6\u4f9d\u636e\u7684\u591a\u51e0\u6bb5\u3002\u539f\u6587\u53ea\u7559\u4e24\u5929:\u6ca1\u6709\u4e86\u7684\u65f6\u5019\u8bf4\u6e05\u662f\u5230\u671f\u4e86\u3001\u5f00\u5173\u5173\u7740\u88ab\u5220\u4e86,\u8fd8\u662f\u8bfb\u4e0d\u51fa\u6765\u3002
 */
@Composable
private fun NotePage(ui: KnowUi, page: KnowPage.Note) {
    val n = ui.data.notes.firstOrNull { it.id == page.id } ?: return
    val raw by produceState<RawNotices?>(null, n) { value = ui.runtime.learnRaw(n) }
    LazyPage(stringResource(R.string.proactive_know_raw), ui.up, ui.listState(page)) {
        label("note") { stringResource(R.string.proactive_know_basis_line) }
        card("note") {
            row { first -> ListRow(null, n.text, ui.noteSub(n), first = first) }
            row { first ->
                ListRow(null, stringResource(R.string.proactive_know_delete_note), first = first, onClick = { ui.runtime.onLearn { deleteNote(n.id) } })
            }
        }
        label("raw") { stringResource(if (n.title != null) R.string.proactive_know_raw_label else R.string.proactive_know_raw_label_app) }
        card("raw") {
            when (val r = raw) {
                null -> Unit
                RawNotices.Off -> note { EmptyNote(stringResource(R.string.proactive_know_raw_off)) }
                RawNotices.Unavailable -> note { EmptyNote(stringResource(R.string.proactive_know_raw_unavailable)) }
                is RawNotices.Found -> {
                    if (r.entries.isEmpty()) note {
                        val expired = n.toMs < System.currentTimeMillis() - NoticeJournal.KEEP_MS
                        EmptyNote(stringResource(if (expired) R.string.proactive_know_raw_expired else R.string.proactive_know_raw_none))
                    }
                    r.entries.forEach { e ->
                        row { first ->
                            // \u53e5\u5b50\u6ca1\u8bb0\u4f1a\u8bdd\u540d\u7684:\u8fd9\u51e0\u6bb5\u53ef\u80fd\u6765\u81ea\u597d\u51e0\u4e2a\u4f1a\u8bdd,\u628a\u5404\u81ea\u7684\u4f1a\u8bdd\u540d\u5199\u51fa\u6765
                            val chat = e.title.takeIf { n.title == null && it.isNotBlank() }
                            ListRow(null, e.text, listOfNotNull(chat, e.sender, ui.timeFormat.format(java.util.Date(e.atMs))).joinToString(" · "), first = first)
                        }
                    }
                }
            }
        }
    }
}

// ---- \u8bdd\u9898\u3001\u8054\u7cfb\u4eba\u3001\u6e05\u9664 ----

@Composable
private fun TopicsPage(ui: KnowUi, topics: List<ObservedTopic>, level: LearnLevel, storeUnavailable: Boolean, onMerge: (ObservedTopic) -> Unit) {
    // \u53ea\u6709\u4e00\u4e2a\u8bdd\u9898\u65f6\u6ca1\u6709\u53ef\u5e76\u7684\u5bf9\u8c61,\u4e0d\u7ed9\u300c\u5e76\u5165\u300d
    val merge: ((ObservedTopic) -> Unit)? = if (topics.size > 1) onMerge else null
    // \u51e0\u5929\u7b97\u5df2\u786e\u7acb\u8ddf\u7740\u6fc0\u8fdb\u7a0b\u5ea6\u8d70\u3002\u53ea\u5728\u8bdd\u9898\u53d8\u4e86\u7684\u65f6\u5019\u91cd\u6392,\u4e0d\u662f\u6bcf\u6b21\u91cd\u7ec4\u90fd\u6392\u4e00\u904d
    val (sure, unsure) = remember(topics, level) {
        val now = System.currentTimeMillis()
        topics.sortedByDescending { it.score(now) }.partition { level.established(it) }
    }
    LazyPage(stringResource(R.string.proactive_know_topics), ui.up, ui.listState(KnowPage.Topics)) {
        card("sure") {
            if (sure.isEmpty()) note {
                EmptyNote(stringResource(if (storeUnavailable) R.string.proactive_learn_state_store else R.string.proactive_learn_empty))
            }
            sure.forEach { t -> row(t.id) { first -> TopicRow(t, first, ui.label, ui.dateFormat, merge?.let { { it(t) } }) { ui.runtime.onLearn { deleteTopic(t.id) } } } }
        }
        if (unsure.isNotEmpty()) {
            label("unsure") { stringResource(R.string.proactive_learn_unsure) }
            card("unsure") {
                unsure.forEach { t -> row(t.id) { first -> TopicRow(t, first, ui.label, ui.dateFormat, merge?.let { { it(t) } }) { ui.runtime.onLearn { deleteTopic(t.id) } } } }
            }
        }
    }
}

@Composable
private fun ContactsPage(ui: KnowUi, contacts: List<ObservedContact>, topics: List<ObservedTopic>, onRelation: (ObservedContact) -> Unit) {
    val (sure, unsure) = remember(contacts) {
        val now = System.currentTimeMillis()
        contacts.sortedByDescending { it.score(now) }.partition { it.established }
    }
    val topicLabels = remember(topics) { topics.associate { it.id to it.label } }
    LazyPage(stringResource(R.string.proactive_learn_contacts), ui.up, ui.listState(KnowPage.Contacts)) {
        card("sure") {
            if (sure.isEmpty()) note { EmptyNote(stringResource(R.string.proactive_learn_contacts_empty)) }
            sure.forEach { c ->
                row(c.id) { first -> ContactRow(c, first, ui.label, topicLabels, ui.dateFormat, { onRelation(c) }) { ui.runtime.onLearn { deleteContact(c.id) } } }
            }
        }
        if (unsure.isNotEmpty()) {
            label("unsure") { stringResource(R.string.proactive_learn_unsure) }
            card("unsure") {
                unsure.forEach { c ->
                    row(c.id) { first -> ContactRow(c, first, ui.label, topicLabels, ui.dateFormat, { onRelation(c) }) { ui.runtime.onLearn { deleteContact(c.id) } } }
                }
            }
        }
        item(key = "footer") { FooterNote(stringResource(R.string.proactive_learn_contacts_sub)) }
    }
}

@Composable
private fun ClearPage(
    ui: KnowUi, clearable: List<String>, topicsBlocked: Int, contactsBlocked: Int, onClearAll: () -> Unit, onClearApp: (String) -> Unit,
) {
    PageScaffold(stringResource(R.string.proactive_know_clear), ui.up) {
        GroupCard {
            // \u300c\u6e05\u7a7a\u5168\u90e8\u300d\u4e00\u76f4\u5728:\u9875\u9762\u4e0a\u4ec0\u4e48\u90fd\u6ca1\u5217\u51fa\u6765\u65f6\u4e5f\u53ef\u80fd\u6709\u4e1c\u897f——\u54ea\u4e00\u4efd\u5b58\u76d8\u8bfb\u4e0d\u51fa\u6765\u7684\u65f6\u5019,\u5b83\u53ea\u80fd\u9760\u6e05\u7a7a\u5220\u6389(\u89c1 StoreCodec)
            ListRow(null, stringResource(R.string.proactive_learn_clear_all), first = true, onClick = onClearAll)
            // \u6e05\u6389\u67d0\u4e2a App \u7684:\u6709\u8bdd\u9898\u8bc1\u636e\u3001\u6709\u8054\u7cfb\u4eba,\u6216\u5404\u7ea7\u5f52\u7eb3\u91cc\u6709\u5b83\u7684\u53e5\u5b50\u7684 App \u90fd\u5217\u51fa\u6765
            clearable.forEach { pkg ->
                ListRow(null, stringResource(R.string.proactive_learn_clear_app, ui.label(pkg)), onClick = { onClearApp(pkg) })
            }
        }
        if (topicsBlocked > 0 || contactsBlocked > 0) GroupCard {
            if (topicsBlocked > 0) {
                ListRow(
                    null, stringResource(R.string.proactive_learn_topics_allow_again), stringResource(R.string.proactive_learn_topics_blocked, topicsBlocked),
                    first = true, onClick = { ui.runtime.onLearn { allowDeletedTopics() } },
                )
            }
            if (contactsBlocked > 0) {
                ListRow(
                    null, stringResource(R.string.proactive_learn_contacts_allow_again), stringResource(R.string.proactive_learn_contacts_blocked, contactsBlocked),
                    first = topicsBlocked == 0, onClick = { ui.runtime.onLearn { allowDeletedContacts() } },
                )
            }
        }
    }
}

/** \u4e00\u4e2a\u8bdd\u9898:\u540d\u5b57(\u7eaf\u6587\u5b57)\u3001\u79cd\u7c7b\u3001\u54ea\u4e9b App \u5728\u51e0\u5929\u91cc\u5370\u8bc1\u8fc7\u3001\u4e0a\u6b21\u51fa\u73b0\u3001\u70b9\u5f00/\u5212\u6389\u51e0\u6b21;\u53f3\u8fb9\u5220\u6389\u3002 */
@Composable
private fun TopicRow(
    t: ObservedTopic, first: Boolean, label: (String) -> String, dateFormat: java.text.DateFormat, onMerge: (() -> Unit)?, onDelete: () -> Unit,
) {
    val apps = t.evidence.keys.joinToString(", ", transform = label)
    // \u8bdd\u9898\u540d\u6309\u7eaf\u6587\u5b57\u663e\u793a;\u654f\u611f\u7684\u5728\u540e\u9762\u52a0\u4e00\u4e2a\u7eaf\u6587\u5b57\u7684\u5c0f\u6807\u8bb0
    ListRow(
        null, if (t.sensitive) t.label + " · " + stringResource(R.string.proactive_learn_sensitive_tag) else t.label,
        stringResource(R.string.proactive_learn_topic_detail, stringResource(kindLabel(t.kind)), apps, t.days, dateFormat.format(java.util.Date(t.lastSeenMs))),
        first = first,
        detail = stringResource(R.string.proactive_learn_topic_outcomes, t.apps, t.opened, t.dismissed),
    ) {
        Row {
            if (onMerge != null) TextButton(onMerge) { Text(stringResource(R.string.proactive_learn_topic_merge)) }
            TextButton(onDelete) { Text(stringResource(R.string.proactive_learn_delete)) }
        }
    }
}

/**
 * \u4e00\u4e2a\u8054\u7cfb\u4eba:\u540d\u5b57(\u7eaf\u6587\u5b57)\u3001\u7c7b\u578b\u3001\u54ea\u4e2a App\u3001\u5173\u7cfb(\u731c\u7684\u6807\u300c\u731c\u6d4b\u300d,\u7528\u6237\u8bbe\u7684\u6807\u300c\u4f60\u8bbe\u5b9a\u7684\u300d)\u3001\u51fa\u73b0\u8fc7\u51e0\u5929\u3001\u4e0a\u6b21\u51fa\u73b0;
 * \u4e0b\u4e00\u884c\u662f\u8fde\u7740\u7684\u8bdd\u9898\u3002\u53f3\u8fb9\u6539\u5173\u7cfb\u3001\u5220\u6389\u3002
 */
@Composable
private fun ContactRow(
    c: ObservedContact,
    first: Boolean,
    label: (String) -> String,
    topicLabels: Map<String, String>,
    dateFormat: java.text.DateFormat,
    onRelation: () -> Unit,
    onDelete: () -> Unit,
) {
    val rel = stringResource(relationLabel(c.relation))
    val relation = when {
        c.userSet -> stringResource(R.string.proactive_learn_rel_user, rel)
        c.relation == ContactRelation.Unknown -> rel
        else -> stringResource(R.string.proactive_learn_rel_guess, rel)
    }
    val type = stringResource(if (c.type == ContactType.Group) R.string.proactive_learn_type_group else R.string.proactive_learn_type_person)
    val linked = c.topics.mapNotNull(topicLabels::get)
    ListRow(
        null, c.name,
        stringResource(R.string.proactive_learn_contact_detail, type, label(c.packageName), relation, c.days.size, dateFormat.format(java.util.Date(c.lastSeenMs))),
        first = first,
        detail = if (linked.isEmpty()) null else stringResource(R.string.proactive_learn_contact_topics, linked.joinToString(", ")),
    ) {
        Row {
            TextButton(onRelation) { Text(stringResource(R.string.proactive_learn_relation)) }
            TextButton(onDelete) { Text(stringResource(R.string.proactive_learn_delete)) }
        }
    }
}

private fun relationLabel(r: ContactRelation): Int = when (r) {
    ContactRelation.Family -> R.string.proactive_learn_rel_family
    ContactRelation.Partner -> R.string.proactive_learn_rel_partner
    ContactRelation.Friend -> R.string.proactive_learn_rel_friend
    ContactRelation.Colleague -> R.string.proactive_learn_rel_colleague
    ContactRelation.Classmate -> R.string.proactive_learn_rel_classmate
    ContactRelation.Other -> R.string.proactive_learn_rel_other
    ContactRelation.Unknown -> R.string.proactive_learn_rel_unknown
}

private fun kindLabel(k: TopicKind): Int = when (k) {
    TopicKind.Interest -> R.string.proactive_learn_kind_interest
    TopicKind.Follow -> R.string.proactive_learn_kind_follow
    TopicKind.Shopping -> R.string.proactive_learn_kind_shopping
    TopicKind.Service -> R.string.proactive_learn_kind_service
    TopicKind.Routine -> R.string.proactive_learn_kind_routine
}

/**
 * \u300c\u6e05\u7a7a\u6765\u81ea\u5b83\u7684\u300d\u5217\u54ea\u4e9b App:\u8bdd\u9898\u4e0a\u6709\u5b83\u7684\u8bc1\u636e\u3001\u6709\u5b83\u7684\u8054\u7cfb\u4eba,\u5206\u6bb5\u5f52\u7eb3\u3001\u5f53\u65e5(\u5468\u3001\u6708)\u5f52\u7eb3\u91cc\u6709\u4f9d\u636e\u8fc7\u5b83\u7684\u53e5\u5b50,
 * \u67d0\u4e00\u4efd\u5f52\u7eb3\u7684\u6982\u8ff0\u662f\u7167\u7740\u5b83\u7684\u53e5\u5b50\u5199\u7684(\u6982\u8ff0\u8fd8\u5728\u65f6\u624d\u7b97;\u5206\u6bb5\u5f52\u7eb3\u5230\u671f\u4e4b\u540e,\u5b83\u53ef\u80fd\u53ea\u5269\u5728\u6982\u8ff0\u91cc),
 * \u6216\u8005\u8fd8\u7559\u7740\u5b83\u7684\u901a\u77e5\u539f\u6587([raw])——\u521a\u6765\u4e86\u51e0\u6761\u901a\u77e5\u3001\u8fd8\u6ca1\u5f52\u7eb3\u51fa\u4efb\u4f55\u4e1c\u897f\u7684 App \u53ea\u6709\u539f\u6587,\u4e0d\u5217\u5b83\u5c31\u53ea\u80fd\u5168\u90e8\u6e05\u7a7a\u3002
 */
internal fun clearableApps(
    topics: List<com.orbit.assistant.core.proactive.ObservedTopic>,
    contacts: List<com.orbit.assistant.core.proactive.ObservedContact>,
    notes: List<com.orbit.assistant.core.proactive.DigestNote>,
    days: List<com.orbit.assistant.core.proactive.DayDigest>,
    spans: List<com.orbit.assistant.core.proactive.SpanDigest>,
    raw: Set<String> = emptySet(),
): Set<String> = LinkedHashSet<String>().apply {
    topics.forEach { addAll(it.evidence.keys) }
    contacts.forEach { add(it.packageName) }
    notes.forEach { add(it.packageName) }
    // \u6982\u8ff0\u6e05\u6389\u4e4b\u540e\u6765\u6e90\u8bb0\u5f55\u53ef\u80fd\u8fd8\u7559\u7740:\u53ea\u5728\u6982\u8ff0\u8fd8\u6709\u5b57\u65f6\u624d\u7b97,\u4e0d\u7136\u5217\u51fa\u6765\u7684 App \u5176\u5b9e\u5df2\u7ecf\u6ca1\u4e1c\u897f\u53ef\u6e05
    days.forEach { d ->
        d.lines.forEach { addAll(it.apps) }
        if (d.brief.isNotEmpty()) addAll(d.briefApps)
    }
    spans.forEach { s ->
        s.lines.forEach { addAll(it.apps) }
        if (s.brief.isNotEmpty()) addAll(s.briefApps)
    }
    addAll(raw)
}

/**
 * \u67d0\u4e00\u5929\u7684\u9875\u9762\u4e0a,\u5f53\u65e5\u5f52\u7eb3\u90a3\u5f20\u5361\u7247\u9876\u4e0a\u7684\u4e00\u53e5\u8bf4\u660e;\u4e0d\u7528\u8bf4\u4e3a null(\u6709\u53e5\u5b50)\u3002\u9875\u9762\u4e0a\u5199\u7684\u8981\u662f\u771f\u7684:
 * \u8bf4\u300c\u4f1a\u81ea\u52a8\u5f52\u7eb3\u300d\u300c\u70b9\u4e0b\u9762\u8fd9\u4e00\u884c\u300d\u7684\u90a3\u51e0\u53e5,\u53ea\u5728\u73b0\u5728\u771f\u80fd\u505a([canMake]:\u603b\u5f00\u5173\u3001\u300c\u5f53\u65e5\u6d88\u606f\u5f52\u7eb3\u300d\u90fd\u5f00\u7740,\u6a21\u578b\u786e\u8ba4\u8fc7)\u65f6\u624d\u7528\u3002
 */
internal fun dayNote(digest: DayDigest?, removed: Boolean, isToday: Boolean, canMake: Boolean): Int? = when {
    digest != null -> if (digest.lines.isEmpty()) R.string.proactive_learn_day_nothing else null
    // \u88ab\u5220\u6389\u7684:\u4e0d\u4f1a\u518d\u81ea\u52a8\u505a\u4e86\u3002\u4eca\u5929\u7684\u5728\u80fd\u505a\u7684\u65f6\u5019\u53ef\u4ee5\u70b9\u4e0b\u9762\u90a3\u4e00\u884c\u505a\u56de\u6765
    removed -> if (isToday && canMake) R.string.proactive_learn_span_removed else R.string.proactive_know_removed
    !canMake -> R.string.proactive_learn_empty
    isToday -> R.string.proactive_learn_day_none
    else -> R.string.proactive_know_day_pending
}

/** \u67d0\u4e00\u5468(\u67d0\u4e2a\u6708)\u7684\u9875\u9762\u4e0a,\u90a3\u5f20\u5361\u7247\u9876\u4e0a\u7684\u4e00\u53e5\u8bf4\u660e;[canMake] \u662f\u300c\u8fd9\u662f\u672c\u5468(\u672c\u6708),\u800c\u4e14\u73b0\u5728\u80fd\u505a\u300d\u3002 */
internal fun spanNote(digest: SpanDigest?, removed: Boolean, kind: SpanKind, canMake: Boolean): Int? = when {
    digest != null -> if (digest.lines.isEmpty()) R.string.proactive_learn_span_nothing else null
    removed -> if (canMake) R.string.proactive_learn_span_removed else R.string.proactive_know_removed
    !canMake -> R.string.proactive_learn_empty
    kind == SpanKind.Week -> R.string.proactive_learn_week_none
    else -> R.string.proactive_learn_month_none
}

/**
 * \u624b\u52a8\u300c\u5f52\u7eb3\u5230\u73b0\u5728\u300d\u8fd9\u4f1a\u513f\u4e3a\u4ec0\u4e48\u505a\u4e0d\u4e86(\u8981\u663e\u793a\u7684\u90a3\u53e5\u8bdd);\u505a\u5f97\u4e86\u4e3a null\u3002
 * \u9884\u7b97\u7528\u5b8c\u4e86——\u6309\u8d26\u672c\u7b97\u51fa\u6765\u7684([budgetOut]),\u6216\u8005\u8bf7\u6c42\u65f6\u88ab\u62d2\u3001\u6267\u884c\u5668\u8bb0\u7740\u4eca\u5929\u4e0d\u518d\u53d1([LearnStatus.BudgetUsedUp]);
 * \u300c\u5e94\u7528\u8bbf\u95ee\u300d\u8bbe\u7f6e\u8bfb\u4e0d\u51fa\u6765\u3001\u6574\u4e2a\u505c\u7740\u3002\u8fd9\u4e9b\u65f6\u5019\u70b9\u4e86\u6309\u94ae\u4e5f\u4e0d\u4f1a\u53d1\u8bf7\u6c42,\u9875\u9762\u8981\u8bf4\u51fa\u6765\u800c\u4e0d\u662f\u6ca1\u6709\u53cd\u5e94\u3002
 */
internal fun makeBlocked(budgetOut: Boolean, status: LearnStatus): Int? = when {
    status == LearnStatus.Suspended -> R.string.proactive_status_access
    budgetOut || status == LearnStatus.BudgetUsedUp -> R.string.proactive_learn_state_budget
    else -> null
}
