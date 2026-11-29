package com.orbit.assistant.task.ui

import com.orbit.assistant.R
import com.orbit.assistant.i18n.trPlural
import androidx.compose.ui.res.stringResource
import android.content.ActivityNotFoundException
import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.orbit.assistant.ui.components.EmptyNote
import com.orbit.assistant.ui.components.GroupCard
import com.orbit.assistant.ui.components.GroupLabel
import com.orbit.assistant.ui.components.ListRow
import com.orbit.assistant.ui.components.PageBackground
import com.orbit.assistant.ui.components.RowChevron
import com.orbit.assistant.ui.components.RowValue
import com.orbit.assistant.ui.components.StepItem
import com.orbit.assistant.ui.components.StepState
import com.orbit.assistant.ui.components.TileTone
import com.orbit.assistant.ui.components.TopBar
import com.orbit.assistant.ui.components.ValueTone
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import com.orbit.assistant.ui.theme.OrbitRadius
import com.orbit.assistant.ui.theme.OrbitShapes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.orbit.assistant.chat.ui.ChatCopy
import com.orbit.assistant.chat.ui.ChatTokensCopy
import com.orbit.assistant.settings.ui.UsageCopy
import com.orbit.assistant.settings.ui.models.use
import com.orbit.assistant.ui.MarkdownModel
import com.orbit.assistant.ui.MarkdownText

/**
 * \u4e00\u6b21\u8fd0\u884c\u7684\u65f6\u95f4\u7ebf(\u53ea\u8bfb):\u9876\u90e8\u662f\u76ee\u6807\u3001\u6807\u51c6\u3001\u4e00\u884c\u5c0f\u7ed3(\u70b9\u5f00\u770b\u65f6\u95f4\u53bb\u5411)\u548c\u7ed3\u5c40(\u6a21\u578b\u8c03\u7528\u6b21\u6570\u8fd9\u7c7b\u7ec6\u8282\u6536\u5728\u300c\u66f4\u591a\u8be6\u60c5\u300d\u91cc),
 * \u4e0b\u9762\u662f\u7ad6\u7ebf\u6b65\u9aa4,\u6bcf\u6b65\u4e00\u884c,\u70b9\u6709\u753b\u9762\u7684\u6b65\u9aa4\u770b\u5f53\u65f6\u7684\u753b\u9762\u3002
 */
/** \u4efb\u52a1\u8fd8\u5728\u8dd1\u65f6,\u8fd0\u884c\u8bb0\u5f55\u591a\u4e45\u91cd\u8bfb\u4e00\u6b21\u3002 */
private const val LIVE_REFRESH_MS = 1_000L

@Composable
fun RunTimelineScreen(vm: RunTimelineViewModel, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    // \u8fd8\u5728\u8dd1\u5c31\u6bcf\u79d2\u518d\u8bfb\u4e00\u6b21\u8fd0\u884c\u8bb0\u5f55(\u4e0d\u81ea\u52a8\u6eda\u5230\u5e95:\u7528\u6237\u7ffb\u5230\u54ea\u5c31\u505c\u5728\u54ea)
    val ui by produceState<TimelineUi>(TimelineUi.Loading, vm) {
        while (true) {
            val next = withContext(Dispatchers.IO) { vm.load() }
            value = next
            if ((next as? TimelineUi.Ready)?.header?.running != true) break
            delay(LIVE_REFRESH_MS)
        }
    }
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val saveLog = rememberLauncherForActivityResult(CreateDocument("application/x-ndjson")) { uri ->
        if (uri != null) scope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    val log = vm.usageLog()
                    checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).bufferedWriter().use { it.write(log) }
                }.isSuccess
            }
            Toast.makeText(context, if (saved) R.string.timeline_exported else R.string.timeline_export_failed, Toast.LENGTH_SHORT).show()
        }
    }

    PageBackground {
        Column(Modifier.fillMaxSize()) {
            TopBar(stringResource(R.string.timeline_title), left = OrbitIcons.Back, leftLabel = stringResource(R.string.back), onLeft = onBack)
            when (val u = ui) {
                TimelineUi.Loading -> Unit
                TimelineUi.Expired -> EmptyNote(TimelineUi.EXPIRED_TEXT, Modifier.padding(top = 80.dp))
                is TimelineUi.Ready -> LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottom + 16.dp),
                ) {
                    item("header") {
                        HeaderGroup(u.header, u.steps.size) {
                            try {
                                saveLog.launch("orbit-usage-${vm.runId}.jsonl")
                            } catch (_: ActivityNotFoundException) {
                                Toast.makeText(context, R.string.timeline_export_failed, Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                    item("trace") { RunTraceSection(vm.runId) }
                    if (u.steps.isNotEmpty()) {
                        item("label") { GroupLabel(trPlural(R.plurals.timeline_total_steps, u.steps.size)) }
                        item("steps") {
                            GroupCard {
                                Column(Modifier.padding(start = 16.dp)) {
                                    u.steps.forEachIndexed { i, s ->
                                        TimelineRow(s, first = i == 0, last = i == u.steps.lastIndex, vm)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeaderGroup(h: TimelineHeader, stepCount: Int, onExport: () -> Unit) {
    val c = OrbitTheme.colors
    var more by rememberSaveable { mutableStateOf(false) }
    // 1. \u7ed3\u679c\u603b\u89c8:\u4e00\u773c\u770b\u6e05\u529e\u6ca1\u529e\u6210 + \u76ee\u6807 + \u7528\u65f6/\u6b65\u6570/Token
    ResultSummaryCard(h, stepCount)
    // 2. \u5b8c\u6210\u6807\u51c6(\u6709\u624d\u663e\u793a)
    if (h.criteria.isNotEmpty()) {
        GroupCard {
            Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 13.dp, bottom = 13.dp)) {
                val ids = h.confirmedIds
                Text(if (ids == null) stringResource(R.string.timeline_criteria) else
                    stringResource(R.string.chat_confirmed_goals, ids.size, h.criteria.size), style = OrbitType.Label, color = c.ink3)
                h.criteria.forEachIndexed { i, text ->
                    Text(
                        if (ids != null) "${if (i + 1 in ids) "✓" else "○"}  $text" else if (h.criteria.size > 1) "${i + 1}. $text" else text, Modifier.padding(top = 4.dp),
                        style = OrbitType.Caption, color = c.ink2,
                    )
                }
            }
        }
    }
    // 3. \u6280\u672f\u8be6\u60c5(\u6298\u53e0):\u6a21\u578b\u6765\u56de\u3001Token\u3001\u6b65\u6570\u4e0a\u9650\u8fd9\u4e9b\u7ec6\u8282\u6536\u8d77\u6765
    GroupCard {
        ListRow(null, stringResource(R.string.timeline_more), onClick = { more = !more }) {
            RowValue(if (more) stringResource(R.string.collapse) else stringResource(R.string.expand))
            RowChevron()
        }
        if (more) {
            h.metrics?.let { RunMetricsSummary(it) }
            h.metrics?.deepSeekCost?.let { cost ->
                ListRow(null, stringResource(R.string.timeline_cost)) { RowValue(ChatTokensCopy.cost(cost)) }
            }
            h.stepLimit?.let { limit ->
                ListRow(null, stringResource(R.string.timeline_step_limit)) {
                    RowValue(stringResource(R.string.timeline_step_limit_value, h.stepsUsed, limit))
                }
            }
            h.persona?.let { persona ->
                ListRow(null, stringResource(R.string.persona_title)) { RowValue(persona) }
            }
            h.tokenBudget?.let { limit ->
                ListRow(null, stringResource(R.string.timeline_token_budget)) {
                    RowValue(stringResource(R.string.timeline_token_budget_value, UsageCopy.tokens(h.tokensUsed), UsageCopy.tokens(limit)))
                }
            }
            if (h.verdict != stringResource(R.string.verify_none)) ListRow(null, stringResource(R.string.timeline_check)) { RowValue(h.verdict) }
            ListRow(null, stringResource(R.string.timeline_model_calls)) { RowValue(trPlural(R.plurals.times, h.modelCalls)) }
            if (h.usedMemory.isNotEmpty()) {
                ListRow(null, stringResource(R.string.timeline_memory_used)) { RowValue(trPlural(R.plurals.items, h.usedMemory.size)) }
                Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)) {
                    h.usedMemory.forEach { memory ->
                        Text("· $memory", Modifier.padding(top = 3.dp), style = OrbitType.Hint, color = c.ink2)
                    }
                }
            }
            ListRow(null, stringResource(R.string.timeline_export), note = stringResource(R.string.timeline_export_hint), onClick = onExport) { RowChevron() }
            Text(
                stringResource(R.string.timeline_timing_note),
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp),
                style = OrbitType.Hint, color = c.ink3,
            )
        }
    }
}

/** \u7ed3\u679c\u603b\u89c8\u5361:\u5de6\u8fb9\u5706\u5f62\u72b6\u6001\u56fe\u6807 + \u7ed3\u5c40\u4e00\u53e5 + \u76ee\u6807,\u4e0b\u9762\u5206\u9694\u7ebf\u548c\u7528\u65f6/\u6b65\u6570/Token \u4e09\u680f,\u4e00\u773c\u770b\u6e05\u529e\u6ca1\u529e\u6210\u3002 */
@Composable
private fun ResultSummaryCard(h: TimelineHeader, stepCount: Int) {
    val c = OrbitTheme.colors
    val icon = when (h.outcomeTone) {
        TileTone.Ok -> OrbitIcons.Check
        TileTone.Bad -> OrbitIcons.Close
        else -> OrbitIcons.Info
    }
    val title = if (h.running) stringResource(R.string.timeline_running) else h.outcome
    GroupCard {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val (bg, fg) = h.outcomeTone.colors(c)
            Box(Modifier.size(36.dp).background(bg, CircleShape), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(20.dp), tint = fg)
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = OrbitType.BodyStrong, color = c.ink)
                if (h.goal.isNotBlank()) Text(
                    MarkdownModel.toPlainText(h.goal), Modifier.padding(top = 2.dp),
                    style = OrbitType.Caption, color = c.ink3, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Box(Modifier.fillMaxWidth().height(0.5.dp).background(c.hair))
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
            SummaryStat(stringResource(R.string.timeline_duration), h.duration ?: "—")
            SummaryStat(stringResource(R.string.metrics_steps), stepCount.toString())
            SummaryStat(UsageCopy.UNIT, UsageCopy.tokens(h.tokensUsed))
        }
    }
}

@Composable
private fun RowScope.SummaryStat(label: String, value: String) {
    val c = OrbitTheme.colors
    Column(Modifier.weight(1f)) {
        Text(label, style = OrbitType.Hint, color = c.ink3)
        Text(value, Modifier.padding(top = 2.dp), style = OrbitType.BodyStrong, color = c.ink, maxLines = 1)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TimelineRow(s: TimelineStep, first: Boolean, last: Boolean, vm: RunTimelineViewModel) {
    val c = OrbitTheme.colors
    var open by rememberSaveable(s.step) { mutableStateOf(false) }
    val shot = s.screenshotId
    val failed = s.result?.startsWith(stringResource(R.string.result_error_prefix)) == true
    val hasMore = s.said.isNotEmpty() || s.activities.isNotEmpty() || s.tags.isNotEmpty() || shot != null
    // \u7ecf MCP \u7684\u4e00\u6b65:\u6807\u9898\u8bf4\u8fde\u63a5\u5668\u540d,\u4e0d\u9732\u51fa MCP \u5de5\u5177\u7684\u539f\u59cb\u540d\u5b57
    val mcpLabels = s.activities.filter { it.kind == "mcp" }.map { it.label }.distinct()
    val title = if (mcpLabels.isNotEmpty()) mcpLabels.joinToString(" · ")
        else listOfNotNull(s.tool, s.detail).joinToString(" · ")
            .ifEmpty { s.activities.firstOrNull()?.let { listOfNotNull(it.label, it.target).joinToString(" · ") }.orEmpty() }
    StepItem(
        if (failed) StepState.Failed else StepState.Done, first, last,
        Modifier.then(if (hasMore) Modifier.clickable { open = !open } else Modifier),
        dotY = 20.dp,
    ) {
        Column(Modifier.fillMaxWidth().padding(end = 16.dp, top = 11.dp, bottom = 11.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.step_number, s.step), style = OrbitType.Label, color = c.ink3)
                Text(
                    title, Modifier.weight(1f).padding(start = 8.dp),
                    style = OrbitType.Body, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                s.result?.let { result ->
                    val (bg, fg) = when {
                        failed -> c.badSoft to c.bad
                        result == stringResource(R.string.result_effective) -> c.okSoft to c.ok
                        else -> c.neutralSoft to c.ink2
                    }
                    Text(
                        result, Modifier.padding(start = 8.dp).background(bg, OrbitShapes.Pill).padding(horizontal = 8.dp, vertical = 2.dp),
                        style = OrbitType.Hint, fontWeight = FontWeight.SemiBold, color = fg, maxLines = 1,
                    )
                }
                if (hasMore) Icon(OrbitIcons.Chevron, null, Modifier.size(16.dp).padding(start = 2.dp), tint = c.ink3)
            }
            Text(RunTimelineViewModel.timingLabel(s.timing), Modifier.padding(top = 2.dp), style = OrbitType.Hint, color = c.ink3)
            if (open && hasMore) {
                if (s.said.isNotEmpty()) {
                    MarkdownText(s.said, OrbitType.Caption.copy(color = c.ink2), Modifier.padding(top = 9.dp))
                }
                s.activities.forEach { a ->
                    val action = if (a.count > 1) trPlural(R.plurals.timeline_viewed_times, a.count) else a.label
                    val effect = ChatCopy.effectLabel(a.effect)
                    Text(
                        listOfNotNull(action, a.target?.takeIf(String::isNotBlank), effect.takeIf(String::isNotBlank)).joinToString(" · "),
                        Modifier.padding(top = 3.dp), style = OrbitType.Caption, color = c.ink2,
                    )
                }
                if (s.tags.isNotEmpty()) {
                    FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        s.tags.forEach { TagChip(it) }
                    }
                }
                if (shot != null) Shot(vm, shot, s.step)
            }
        }
    }
}

@Composable
private fun TagChip(t: Tag) {
    val c = OrbitTheme.colors
    val (bg, fg) = when (t.tone) {
        TagTone.Ok -> c.okSoft to c.ok
        TagTone.Warn -> c.warnSoft to c.warn
        TagTone.Bad -> c.badSoft to c.bad
    }
    Text(
        t.text, Modifier.background(bg, OrbitShapes.Pill).padding(horizontal = 8.dp, vertical = 2.dp),
        style = OrbitType.Hint, fontWeight = FontWeight.SemiBold, color = fg,
    )
}

/** \u5f53\u65f6\u7684\u753b\u9762:\u5728\u540e\u53f0\u7ebf\u7a0b\u89e3\u7801;\u6587\u4ef6\u5df2\u88ab\u6e05\u7406\u65f6\u53ea\u8bf4\u4e00\u53e5\u3002 */
@Composable
private fun Shot(vm: RunTimelineViewModel, id: Int, step: Int) {
    val image by produceState<ImageBitmap?>(null, id) {
        value = withContext(Dispatchers.IO) { vm.screen(id)?.let { BitmapFactory.decodeFile(it.path) }?.asImageBitmap() }
    }
    val shape = OrbitShapes.Chip
    image?.let {
        Image(
            it, stringResource(R.string.timeline_step_screen, step),
            Modifier.padding(top = 8.dp).widthIn(max = 220.dp).clip(shape).background(OrbitTheme.colors.fill, shape),
            contentScale = ContentScale.FillWidth,
        )
    }
}
