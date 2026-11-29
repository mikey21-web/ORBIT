package com.orbit.assistant.task.ui

import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.run.record.RunMetrics
import com.orbit.assistant.record.RunStore
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.io.File
import com.orbit.assistant.core.assembly.knownTools
import com.orbit.assistant.ui.components.TileTone
import com.orbit.assistant.chat.ui.ChatCopy
import com.orbit.assistant.settings.ui.StatusCopy
import com.orbit.assistant.ui.ToolLabels

enum class TagTone { Ok, Warn, Bad }

/** \u65f6\u95f4\u7ebf\u4e0a\u7684\u6807\u7b7e:\u5b88\u536b\u3001\u6838\u67e5\u3001\u786e\u8ba4\u3001\u63a5\u7ba1\u3001\u969c\u788d\u7684\u7ed3\u8bba\u3002 */
data class Tag(val text: String, val tone: TagTone)

/** \u5b9e\u9645\u6267\u884c\u5165\u53e3\u62a5\u51fa\u7684\u6d3b\u52a8;\u8fde\u7eed\u7684\u8bfb\u53d6\u53ef\u4ee5\u5408\u5728\u4e00\u884c,\u52a8\u4f5c\u4fdd\u6301\u9010\u6761\u53ef\u89c1\u3002 */
data class TimelineActivity(
    val kind: String,
    val label: String,
    val target: String?,
    val effect: String?,
    val count: Int = 1,
    val obsIds: List<Int> = emptyList(),
)

/** \u5df2\u8bb0\u5f55\u7684\u8017\u65f6\u3002\u6279\u91cf/\u811a\u672c\u7684\u5b50\u52a8\u4f5c\u5305\u542b\u5728\u5916\u5c42\u5de5\u5177\u8017\u65f6\u91cc\uff0c\u53ea\u8ba1\u4e00\u6b21\u3002 */
data class StepTiming(
    val modelMs: Long? = null,
    val toolMs: Long? = null,
    val retryMs: Long = 0,
) {
    val totalMs: Long? get() = if (modelMs != null && toolMs != null) modelMs + toolMs else null
}

/**
 * \u65f6\u95f4\u7ebf\u7684\u4e00\u884c\u3002[said] \u662f\u6a21\u578b\u8fd9\u4e00\u6b65\u8bf4\u7684\u8bdd(\u622a\u5230 80 \u5b57),[tool] \u662f\u5de5\u5177\u7684\u4e2d\u6587\u8bf4\u6cd5,
 * [detail] \u662f\u53c2\u6570\u91cc\u6700\u80fd\u8bf4\u660e\u5bf9\u8c61\u7684\u90a3\u4e00\u4e2a(\u8bb0\u5f55\u91cc\u5df2\u8131\u654f,\u539f\u6837\u663e\u793a),[screenshotId] \u662f\u8fd9\u4e00\u6b65\u5b58\u4e0b\u7684\u753b\u9762\u3002
 */
data class TimelineStep(
    val step: Int,
    val said: String,
    val tool: String?,
    val detail: String?,
    val result: String?,
    val tags: List<Tag>,
    val screenshotId: Int?,
    val activities: List<TimelineActivity> = emptyList(),
    val timing: StepTiming = StepTiming(),
)

data class TimelineHeader(
    val goal: String,
    val criteria: List<String>,
    val outcome: String,
    /** \u7ed3\u5c40\u7684\u57fa\u8c03:\u5df2\u529e\u6210(\u7eff)\u3001\u6ca1\u529e\u6210(\u7ea2)\u3001\u53ea\u529e\u6210\u4e00\u90e8\u5206(\u9ec4)\u3001\u5176\u4f59(\u7070)\u3002 */
    val outcomeTone: TileTone = TileTone.Neutral,
    /** \u8fd9\u6b21\u8fd0\u884c\u8fd8\u6ca1\u7ed3\u675f:\u7ed3\u5c40\u3001\u6838\u67e5\u3001\u7edf\u8ba1\u90fd\u8fd8\u6ca1\u5199\u9f50,\u9875\u9762\u6309\u79d2\u63a5\u7740\u8bfb(\u89c1 [RunTimelineScreen])\u3002 */
    val running: Boolean = false,
    val verdict: String,
    val duration: String?,
    val modelCalls: Int,
    /** \u8fd9\u6b21\u8fd0\u884c\u7684\u6b65\u6570\u4e0a\u9650;\u4e0d\u9650\u5236\u6216\u65e7\u8bb0\u5f55\u4e3a null\u3002 */
    val stepLimit: Int? = null,
    /** \u8fd9\u6b21\u8fd0\u884c\u7528\u7684\u4eba\u683c(\u540d\u5b57 · \u4fee\u8ba2\u53f7);\u6ca1\u6709\u4e3a null\u3002 */
    val persona: String? = null,
    /** \u7528\u4e86\u51e0\u6b65(\u548c [stepLimit] \u4e00\u8d77\u663e\u793a);\u6b65\u6570\u7528\u5b8c\u540e\u7684\u6700\u540e\u4e00\u8f6e\u6536\u5c3e\u8bb0\u4f5c\u7b2c\u4e0a\u9650\u52a0\u4e00\u6b65,\u4e0d\u7b97\u4e00\u6b65,\u6240\u4ee5\u4e0d\u8d85\u8fc7\u4e0a\u9650\u3002 */
    val stepsUsed: Int = 0,
    /** \u6574\u4e2a\u8fd0\u884c\u5171\u4eab\u7684\u5df2\u62a5\u544a Token \u9884\u7b97\uff1b\u65e7\u8bb0\u5f55\u6216\u4e0d\u9650\u5236\u4e3a null\u3002 */
    val tokenBudget: Long? = null,
    /** \u5168\u90e8\u8ba1\u91cf\u8c03\u7528\u7684\u5df2\u62a5\u544a\u8f93\u5165\u52a0\u8f93\u51fa\uff1b\u8fd0\u884c\u4e2d\u5c1a\u65e0\u603b\u8ba1\u4e8b\u4ef6\u65f6\u5148\u663e\u793a\u4e3b\u5faa\u73af\u7528\u91cf\u3002 */
    val tokensUsed: Long = 0,
    val usedMemory: List<String> = emptyList(),
    /** \u8fd9\u6b21\u8fd0\u884c\u7684\u5c0f\u7ed3;\u8bb0\u5f55\u91cc\u6ca1\u6709\u5f00\u59cb\u4e8b\u4ef6\u65f6\u4e3a null(\u53ea\u663e\u793a\u7528\u65f6)\u3002 */
    val metrics: RunMetrics? = null,
    val confirmedIds: Set<Int>? = null,
)

sealed interface TimelineUi {
    data object Loading : TimelineUi
    /** \u8bb0\u5f55\u5df2\u88ab\u6e05\u7406(\u53ea\u4fdd\u7559\u6700\u8fd1 30 \u6b21)\u6216\u7f16\u53f7\u4e0d\u5bf9\u3002 */
    data object Expired : TimelineUi
    data class Ready(val header: TimelineHeader, val steps: List<TimelineStep>) : TimelineUi

    companion object {
        val EXPIRED_TEXT: String get() = tr(R.string.timeline_expired)
    }
}

/** \u4e00\u6b21\u8fd0\u884c\u7684\u53ea\u8bfb\u65f6\u95f4\u7ebf\u3002[load] \u8bfb\u76d8,\u8981\u5728\u540e\u53f0\u7ebf\u7a0b\u8c03\u3002 */
class RunTimelineViewModel(
    private val store: RunStore, val runId: String,
    private val toolLabels: ToolLabels = ToolLabels(knownTools()),
    private val resolveMemory: (List<String>) -> List<String> = { emptyList() },
    /**
     * \u8fd9\u6b21\u8fd0\u884c\u7684\u4efb\u52a1\u6b64\u523b\u8fd8\u5728\u8dd1\u3002\u6ca1\u6709\u7ed3\u675f\u8bb0\u5f55\u3001\u4efb\u52a1\u4e5f\u4e0d\u5728\u4e86(\u8fdb\u7a0b\u88ab\u6740\u3001\u8bb0\u5f55\u5199\u5230\u4e00\u534a)\u7684\u8fd0\u884c\u7b97\u5df2\u7ed3\u675f,
     * \u9875\u9762\u4e0d\u4e3a\u5b83\u4e00\u76f4\u6309\u79d2\u91cd\u8bfb\u3002
     */
    private val alive: (runId: String) -> Boolean = { false },
) {
    fun load(): TimelineUi {
        val summary = store.list().firstOrNull { it.id == runId }
        val events = store.events(runId)
        if (summary == null && events.isEmpty()) return TimelineUi.Expired
        val started = events.filterIsInstance<RunEvent.TaskStarted>().firstOrNull()
        val ended = events.filterIsInstance<RunEvent.TaskEnded>().lastOrNull()
        val startMs = summary?.startedAtMs ?: events.first().atMs
        val endMs = summary?.endedAtMs ?: ended?.atMs
        val metrics = RunMetrics.of(events, runId)
        val criteriaEvents = events.filterIsInstance<RunEvent.Criteria>()
        val goals = criteriaEvents.lastOrNull { it.confirmedIds != null }
        val header = TimelineHeader(
            goal = summary?.goal ?: started?.goal.orEmpty(),
            criteria = goals?.criteria ?: summary?.criteria?.takeIf { it.isNotEmpty() } ?: criteriaEvents.lastOrNull()?.criteria.orEmpty(),
            confirmedIds = goals?.confirmedIds,
            outcome = outcomeLabel(summary?.outcome ?: ended?.outcome,
                summary?.judged ?: events.filterIsInstance<RunEvent.OutcomeJudged>().lastOrNull()?.outcome),
            outcomeTone = outcomeTone(summary?.outcome ?: ended?.outcome,
                summary?.judged ?: events.filterIsInstance<RunEvent.OutcomeJudged>().lastOrNull()?.outcome,
                running = ended == null && summary?.endedAtMs == null && alive(runId)),
            // \u7ed3\u675f\u4e8b\u4ef6\u6216\u7ed3\u675f\u65f6\u95f4\u53ea\u8981\u6709\u4e00\u4e2a\u5c31\u7b97\u8dd1\u5b8c\u4e86;\u90fd\u6ca1\u6709\u65f6\u8fd8\u8981\u4efb\u52a1\u771f\u5728\u8dd1,\u754c\u9762\u636e\u6b64\u51b3\u5b9a\u8981\u4e0d\u8981\u6309\u79d2\u91cd\u8bfb
            running = ended == null && summary?.endedAtMs == null && alive(runId),
            verdict = verdictLabel(summary?.verdict ?: events.filterIsInstance<RunEvent.Verifier>().lastOrNull()?.verdict),
            duration = endMs?.let { duration(it - startMs) },
            modelCalls = events.count { it is RunEvent.ModelReply },
            stepLimit = started?.stepLimit,
            persona = events.filterIsInstance<RunEvent.State>().lastOrNull { it.name == "persona" }?.detail,
            stepsUsed = metrics?.steps?.let { n -> started?.stepLimit?.let { minOf(n, it) } ?: n } ?: 0,
            tokenBudget = started?.tokenBudget,
            tokensUsed = metrics?.let { m ->
                if (m.allInputTokens != null || m.allOutputTokens != null) (m.allInputTokens ?: 0) + (m.allOutputTokens ?: 0) else m.tokens
            } ?: 0,
            usedMemory = resolveMemory(events.filterIsInstance<RunEvent.MemoryUsed>().lastOrNull()?.ids.orEmpty()),
            metrics = metrics,
        )
        return TimelineUi.Ready(header, steps(events, toolLabels::label))
    }

    fun screen(screenshotId: Int): File? = store.screen(runId, screenshotId)

    fun usageLog(): String = store.usageLog(runId)

    companion object {
        const val SAID_MAX = 80

        /** \u6309\u6b65\u53f7\u5f52\u7ec4;\u6ca1\u6709\u6b65\u53f7\u7684\u4e8b\u4ef6(\u6838\u67e5\u3001\u786e\u8ba4\u3001\u63a5\u7ba1\u3001\u969c\u788d)\u6302\u5728\u5b83\u4e4b\u524d\u6700\u8fd1\u7684\u4e00\u6b65\u4e0a\u3002 */
        internal fun steps(events: List<RunEvent>, toolLabel: (String) -> String = { it }): List<TimelineStep> {
            val rows = LinkedHashMap<Int, TimelineStep>()
            val modelTimes = mutableMapOf<Int, Long>()
            val retryTimes = mutableMapOf<Int, Long>()
            val toolTimes = mutableMapOf<Int, MutableList<RunEvent.ToolResult>>()
            var current: Int? = null
            fun at(step: Int) = rows.getOrPut(step) { TimelineStep(step, "", null, null, null, emptyList(), null) }.also { current = step }
            fun tag(t: Tag) { current?.let { s -> rows[s] = rows.getValue(s).let { it.copy(tags = it.tags + t) } } }
            for (e in events) when (e) {
                // \u6539\u6d3e\u6389\u7684\u8f7b\u91cf\u6a21\u578b\u56de\u590d\u6ca1\u6267\u884c,\u4e0d\u8fdb\u6b65\u9aa4;\u8c03\u7528\u6b21\u6570\u7167\u7b97
                is RunEvent.ModelReply -> {
                    val elapsed = e.latencyMs.coerceAtLeast(0) + e.retryWaitMs.coerceAtLeast(0)
                    if (elapsed > 0) modelTimes[e.step] = modelTimes.getOrDefault(e.step, 0) + elapsed
                    if (e.retryWaitMs > 0) retryTimes[e.step] = retryTimes.getOrDefault(e.step, 0) + e.retryWaitMs
                    if (e.acted) {
                        val row = at(e.step)
                        val said = listOf(row.said, e.text.trim()).filter { it.isNotEmpty() }.joinToString(" ")
                        rows[e.step] = row.copy(
                            said = said,
                            tool = e.tool?.let(toolLabel) ?: row.tool,
                            detail = e.argsJson?.let(::detailOf) ?: row.detail,
                        )
                    }
                }
                is RunEvent.ToolResult -> {
                    toolTimes.getOrPut(e.step) { mutableListOf() } += e
                    val row = at(e.step)
                    rows[e.step] = row.copy(
                        result = resultLabel(e.resultJson, e.changed),
                        tags = row.tags + guardTags(e.resultJson),
                        screenshotId = row.screenshotId ?: e.screenshotId,
                    )
                }
                is RunEvent.Media -> at(e.step).let { rows[e.step] = it.copy(screenshotId = it.screenshotId ?: e.mediaId) }
                is RunEvent.Activity -> {
                    val row = at(e.step)
                    // \u7ecf MCP \u7684\u8c03\u7528\u81ea\u6210\u4e00\u79cd\u884c:\u8bf4\u8fde\u63a5\u5668\u540d,\u4e0d\u628a MCP \u5de5\u5177\u540d\u9732\u7ed9\u7528\u6237
                    val mcp = e.mcpConnector?.let(StatusCopy::calledMcp)
                    val next = TimelineActivity(if (mcp != null) "mcp" else e.kind, mcp ?: toolLabel(e.label), e.target, e.effect, obsIds = e.obsIds)
                    val last = row.activities.lastOrNull()
                    val activities = if (next.kind == "observe" && last?.kind == "observe" && last.target == e.target) {
                        row.activities.dropLast(1) + last.copy(count = last.count + 1, obsIds = (last.obsIds + e.obsIds).distinct())
                    } else row.activities + next
                    rows[e.step] = row.copy(activities = activities)
                }
                is RunEvent.Verifier -> tag(verifierTag(e.verdict))
                is RunEvent.Confirmation -> tag(
                    when (e.decision) {
                        "approved" -> Tag(tr(R.string.tag_approved), TagTone.Ok)
                        "declined", "declined_before" -> Tag(tr(R.string.tag_declined), TagTone.Bad)
                        else -> Tag(tr(R.string.tag_needs_ok), TagTone.Warn)
                    },
                )
                is RunEvent.Takeover -> tag(Tag(tr(R.string.tag_takeover), TagTone.Warn))
                is RunEvent.Barrier -> tag(Tag(tr(R.string.tag_barrier), TagTone.Warn))
                else -> Unit
            }
            return rows.values.map { row ->
                val results = toolTimes[row.step].orEmpty()
                // do_steps \u548c\u590d\u5408\u5de5\u5177\u4e5f\u4f1a\u8bb0\u5b50\u52a8\u4f5c;\u5916\u5c42\u7684 durationMs \u5df2\u5305\u542b\u5b83\u4eec\u3002
                val outer = results.filter { it.source == "model" && it.durationMs > 0 }
                val measured = (outer.ifEmpty { results.filter { it.durationMs > 0 } }).sumOf { it.durationMs }
                row.copy(
                    said = row.said,
                    timing = StepTiming(modelTimes[row.step], measured.takeIf { it > 0 }, retryTimes[row.step] ?: 0),
                )
            }
        }

        internal fun timingLabel(t: StepTiming): String {
            if (t.modelMs == null && t.toolMs == null) return tr(R.string.timing_unrecorded)
            return buildList {
                t.totalMs?.let { add(tr(R.string.timing_total, shortDuration(it))) }
                t.modelMs?.let { add(tr(R.string.timing_model, shortDuration(it))) }
                t.toolMs?.let { add(tr(R.string.timing_tool, shortDuration(it))) }
                if (t.retryMs > 0) add(tr(R.string.timing_retry, shortDuration(t.retryMs)))
            }.joinToString(" · ")
        }

        private fun shortDuration(ms: Long): String = when {
            ms < 1_000 -> tr(R.string.duration_ms, ms)
            ms < 60_000 -> tr(R.string.duration_seconds_decimal, "%.1f".format(java.util.Locale.ROOT, ms / 1_000.0))
            else -> duration(ms)
        }

        private fun clipSaid(s: String) = if (s.length <= SAID_MAX) s else s.take(SAID_MAX) + "…"

        private val DETAIL_KEYS = listOf("text", "package", "query", "key", "direction", "ref", "answer", "reason")

        private fun detailOf(argsJson: String): String? {
            val o = parse(argsJson) ?: return null
            return DETAIL_KEYS.firstNotNullOfOrNull { k -> (o[k] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } }?.let(::clipSaid)
        }

        // \u7ed3\u679c\u53ef\u80fd\u88ab\u622a\u77ed\u6210\u4e0d\u5408\u6cd5\u7684 JSON:ok / error \u53ea\u6309\u9876\u5c42\u952e\u7684\u5199\u6cd5\u627e(\u5143\u7d20\u6587\u5b57\u91cc\u7684\u5f15\u53f7\u662f\u8f6c\u4e49\u8fc7\u7684,\u4e0d\u4f1a\u8bef\u4e2d)
        private val NOT_OK = Regex(""""ok"\s*:\s*false""")
        private val NOT_COUNTED = Regex(""""counts_as_failure"\s*:\s*false""")
        private val ERROR = Regex(""""error"\s*:\s*"([a-z_]+)"""")

        /** \u56de\u653e\u6309\u5b9e\u9645\u8c03\u7528\u5339\u914d\u7ed3\u679c\u540e\u590d\u7528\u540c\u4e00\u4efd\u9519\u8bef\u8bd1\u540d\uff0c\u4e0d\u4ece\u8f6e\u6b21\u6216\u6a21\u578b\u8ba1\u5212\u731c\u5931\u8d25\u539f\u56e0\u3002 */
        internal fun failureLabel(json: String): String? {
            val parsed = parse(json)
            if (parsed != null && parsed["ok"] != JsonPrimitive(false)) return null
            if (parsed == null && !NOT_OK.containsMatchIn(json)) return null
            val code = (parsed?.get("error") as? JsonPrimitive)?.contentOrNull
                ?: ERROR.find(json)?.groupValues?.get(1)
            val message = (parsed?.get("message") as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
            val reason = ERROR_LABELS[code] ?: message?.let { com.orbit.assistant.core.run.record.Redactor.text(it).take(240) }
                ?: code?.takeIf { it.isNotBlank() }?.take(100)
            return reason?.let { tr(R.string.result_error_detail, it) }
        }

        private fun resultLabel(json: String, changed: Boolean?): String = when {
            // \u6309\u89c4\u77e9\u6ca1\u6536\u3001\u7ed3\u679c\u91cc\u5199\u660e\u4e0d\u8ba1\u5165\u5931\u8d25\u7684(\u5199\u8bb0\u5fc6\u65f6)\u4e0d\u662f\u51fa\u9519:\u53ea\u8bf4\u6ca1\u6536\u548c\u539f\u56e0,\u4e0d\u5e26\u300c\u51fa\u9519\u300d,\u8fd9\u4e00\u6b65\u4e5f\u5c31\u4e0d\u6807\u6210\u5931\u8d25\u3002
            // \u540c\u6837\u7684\u9519\u8bef\u7801\u522b\u7684\u5de5\u5177(\u5b58\u6280\u80fd\u3001\u6539\u8d44\u6599)\u7167\u65e7\u7b97\u5931\u8d25,\u7167\u65e7\u8bf4\u51fa\u9519
            NOT_OK.containsMatchIn(json) -> ERROR.find(json)?.groupValues?.get(1).let { code ->
                ChatCopy.declinedLabel(code)?.takeIf { NOT_COUNTED.containsMatchIn(json) }
                    ?: ERROR_LABELS[code]?.let { tr(R.string.result_error_detail, it) } ?: tr(R.string.result_error)
            }
            changed == true -> tr(R.string.result_effective)
            changed == false -> tr(R.string.result_unchanged)
            else -> tr(R.string.result_completed)
        }

        private fun guardTags(json: String): List<Tag> = guardObjects(json).mapNotNull { o ->
            val severity = (o["severity"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
            val what = (o["code"] as? JsonPrimitive)?.contentOrNull?.let { GUARD_LABELS[it] }
            val head = if (severity == "stop") tr(R.string.guard_stop) else tr(R.string.guard_warn)
            Tag(if (what == null) head else tr(R.string.guard_with_what, head, what), if (severity == "stop") TagTone.Bad else TagTone.Warn)
        }

        /**
         * \u7ed3\u679c\u91cc guard \u6570\u7ec4\u7684\u6bcf\u4e00\u9879\u3002\u5b8c\u6574\u7684 JSON \u76f4\u63a5\u89e3\u6790;\u88ab\u622a\u77ed\u65f6\u4ece `"guard":[` \u5f80\u540e\u9010\u4e2a\u53d6\u51fa\u5b8c\u6574\u7684\u5bf9\u8c61,
         * \u622a\u65ad\u5904\u90a3\u4e2a\u4e0d\u5b8c\u6574\u7684\u4e22\u6389\u3002
         */
        private fun guardObjects(json: String): List<JsonObject> {
            parse(json)?.let { o -> return (o["guard"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty() }
            val start = GUARD_START.findAll(json).lastOrNull()?.range?.last?.plus(1) ?: return emptyList()
            val out = mutableListOf<JsonObject>()
            var depth = 0
            var inString = false
            var escaped = false
            var from = -1
            for (i in start until json.length) {
                val c = json[i]
                when {
                    escaped -> escaped = false
                    inString -> if (c == '\\') escaped = true else if (c == '"') inString = false
                    c == '"' -> inString = true
                    c == '{' -> { if (depth == 0) from = i; depth++ }
                    c == '}' -> { depth--; if (depth == 0) parse(json.substring(from, i + 1))?.let(out::add) }
                    c == ']' && depth == 0 -> break
                }
            }
            return out
        }

        private val GUARD_START = Regex(""""guard"\s*:\s*\[""")

        private fun parse(s: String): JsonObject? = try {
            Json.parseToJsonElement(s) as? JsonObject
        } catch (e: SerializationException) {
            null
        }

        private val GUARD_LABELS get() = mapOf(
            "repeating_action" to tr(R.string.guard_repeating),
            "no_progress" to tr(R.string.guard_no_progress),
            "too_many_failures" to tr(R.string.guard_failures),
        )

        private val ERROR_LABELS get() = mapOf(
            "ref_expired" to tr(R.string.err_ref_expired),
            "no_app_open" to tr(R.string.err_no_app),
            "invalid_arguments" to tr(R.string.err_invalid_args),
            "operation_failed" to tr(R.string.err_op_failed),
            "unknown_tool" to tr(R.string.err_unknown_tool),
            "protected_content" to tr(R.string.err_protected),
            "confirmation_required" to tr(R.string.err_confirm_required),
            "confirmation_mismatch" to tr(R.string.err_confirm_mismatch),
            "confirmation_declined" to tr(R.string.err_confirm_declined),
            "action_not_applied" to tr(R.string.err_not_applied),
            "verification_failed" to tr(R.string.verify_failed),
            "parallel_tool_call_skipped" to tr(R.string.err_parallel_skipped),
            "screenshot_unavailable" to tr(R.string.err_no_screenshot),
            "display_capture_unavailable" to tr(R.string.err_no_screenshot),
            "vision_unavailable" to tr(R.string.err_vision),
            "payment_requires_takeover" to tr(R.string.err_payment),
            "finish_missing_evidence" to tr(R.string.err_no_evidence),
            "double_click_unsupported" to tr(R.string.err_double_click),
            "app_blocked" to tr(R.string.err_app_blocked),
            "app_access_unverified" to tr(R.string.err_app_unverified),
            "app_access_unavailable" to tr(R.string.err_app_unavailable),
            "app_access_protected" to tr(R.string.err_app_protected),
        )

        private fun verifierTag(verdict: String) = when (verdict) {
            "pass" -> Tag(tr(R.string.verify_passed), TagTone.Ok)
            "fail" -> Tag(tr(R.string.verify_failed), TagTone.Bad)
            else -> Tag(tr(R.string.verify_unverified), TagTone.Warn)
        }

        private fun verdictLabel(verdict: String?) = if (verdict == null) tr(R.string.verify_none) else verifierTag(verdict).text

        /** \u7ed3\u5c40\u7684\u57fa\u8c03:\u5df2\u529e\u6210\u7eff\u3001\u6ca1\u529e\u6210\u7ea2\u3001\u53ea\u529e\u6210\u4e00\u90e8\u5206/\u505a\u4e0d\u4e86\u9ec4\u3001\u8fdb\u884c\u4e2d\u6216\u6ca1\u6838\u5b9e\u7684\u7070\u3002 */
        private fun outcomeTone(outcome: String?, judged: String?, running: Boolean): TileTone = when {
            running -> TileTone.Neutral
            outcome == "failed" || outcome == "error" -> TileTone.Bad
            judged == "partial" || judged == "not_possible" -> TileTone.Warn
            outcome == "succeeded" -> TileTone.Ok
            else -> TileTone.Neutral
        }

        /** [judged]:\u4ea4\u51fa\u56de\u7b54\u540e\u5224\u7684\u7ed3\u5c40;\u56de\u7b54\u5982\u5b9e\u8bf4\u6ca1\u529e\u6210\u3001\u53ea\u529e\u4e86\u4e00\u90e8\u5206\u7684\u6309\u5b83\u5199\u3002 */
        private fun outcomeLabel(outcome: String?, judged: String?) = when {
            outcome != "succeeded" && outcome != "unverified" -> outcomeLabel(outcome)
            judged == "partial" -> tr(R.string.outcome_partial)
            judged == "not_possible" -> tr(R.string.outcome_not_possible)
            else -> outcomeLabel(outcome)
        }

        private fun outcomeLabel(outcome: String?) = when (outcome) {
            "succeeded" -> tr(R.string.outcome_succeeded)
            "unverified" -> tr(R.string.outcome_unverified)
            "failed" -> tr(R.string.outcome_failed)
            "cancelled" -> tr(R.string.steer_cancelled)
            "error" -> tr(R.string.result_error)
            null -> tr(R.string.outcome_unfinished)
            else -> outcome
        }

        internal fun duration(ms: Long): String {
            val s = (ms / 1000).coerceAtLeast(0)
            return if (s < 60) tr(R.string.duration_s, s) else tr(R.string.duration_m_s, s / 60, s % 60)
        }
    }
}
