package com.orbit.assistant.task.ui

import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.core.run.record.PlaybackMark
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.record.RunStore
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

data class PlaybackStep(
    val step: Int, val tool: String?, val beforeId: Int?, val afterId: Int?,
    val mark: PlaybackMark? = null, val succeeded: Boolean = true, val legacy: Boolean = false,
    val callId: String? = null, val failure: String? = null, val elementClick: Boolean = false,
) {
    /** \u6ca1\u6709\u91c7\u96c6\u7684\u5e27\u4e0d\u662f\u4e22\u5931\u6587\u4ef6\uff0c\u4e5f\u4e0d\u751f\u6210\u7a7a\u767d\u64ad\u653e\u9879\u3002 */
    val frames: List<PlaybackFrame> get() = if (legacy) listOfNotNull(beforeId?.let { PlaybackFrame(it, null) })
        else listOfNotNull(beforeId?.let { PlaybackFrame(it, false) }, afterId?.let { PlaybackFrame(it, true) })
}

data class PlaybackFrame(val screenshotId: Int, val after: Boolean?)
data class ReplayFrame(val stepIndex: Int, val frame: PlaybackFrame, val mark: PlaybackMark?) {
    val resultOnly: Boolean get() = frame.after == true
}
data class ReportPage(val title: String, val stepIndex: Int, val screenshotId: Int)
data class PlaybackStage(val stepIndex: Int, val title: String, val screenshotId: Int? = null)
data class TaskReport(
    val header: TimelineHeader, val answer: String, val playback: List<PlaybackStep>,
    val frames: List<ReplayFrame> = emptyList(), val pages: List<ReportPage> = emptyList(),
    val stages: List<PlaybackStage> = emptyList(), val missingFrames: Int = 0,
)

/** \u53ea\u8bfb\u8fd0\u884c\u8bb0\u5f55\uff0c\u4e0d\u6301\u6709\u5de5\u5177\u5206\u53d1\u5668\u3001\u8bbe\u5907\u7aef\u53e3\u6216\u4efb\u52a1\u6267\u884c\u5165\u53e3\u3002 */
class TaskReportViewModel(private val store: RunStore, val runId: String) {
    fun load(): TaskReport? {
        val timeline = RunTimelineViewModel(store, runId).load() as? TimelineUi.Ready ?: return null
        val events = store.events(runId)
        val answer = store.summary(runId)?.answerOrReason
            ?: events.filterIsInstance<RunEvent.TaskEnded>().lastOrNull()?.answerOrReason.orEmpty()
        val steps = playbackSteps(events)
        val all = steps.flatMapIndexed { index, step -> step.frames.map {
            ReplayFrame(index, it, step.mark.takeIf { _ -> it.after == false })
        } }
        val available = all.filter { screen(it.frame.screenshotId)?.length()?.let { n -> n > 0 } == true }
        val pages = keyPages(events, answer, steps, available)
        val frames = available
        return TaskReport(timeline.header, answer, steps, frames, pages, stages(steps, frames, pages), all.size - available.size)
    }

    fun screen(id: Int): File? = store.screen(runId, id)

    companion object {
        const val FRAME_DURATION_MS = 2_400L
        const val TRANSITION_MS = 360

        internal fun playbackSteps(events: List<RunEvent>): List<PlaybackStep> {
            val recorded = events.filterIsInstance<RunEvent.TaskPlayback>()
            val results = events.filterIsInstance<RunEvent.ToolResult>()
            val targets = events.filterIsInstance<RunEvent.ActionTarget>()
            if (recorded.isNotEmpty()) return recorded.map { e ->
                val result = results.lastOrNull { it.step == e.step && it.tool == e.tool && it.callId == e.callId }
                val target = targets.lastOrNull { it.step == e.step && it.tool == e.tool && it.callId == e.callId }
                val elementClick = e.tool in setOf("phone_tap", "web_tap") && target?.let { isElementClick(it.argsJson) } == true
                val failure = if (e.succeeded) null else result?.let { RunTimelineViewModel.failureLabel(it.resultJson) }
                    ?: tr(R.string.playback_error_unknown)
                PlaybackStep(e.step, e.tool, e.beforeId, e.afterId,
                    e.mark?.takeIf { e.succeeded && it.valid() && e.beforeId != null }?.let { if (elementClick) it.copy(approximate = true) else it }, e.succeeded, callId = e.callId, failure = failure, elementClick = elementClick)
            }
            // \u65e7\u8bb0\u5f55\u6ca1\u6709\u5b9e\u9645\u52a8\u4f5c\u5750\u6807\uff0c\u4e0d\u4ece\u6a21\u578b\u8ba1\u5212\u63a8\u6d4b\u3002
            return events.filterIsInstance<RunEvent.Media>().distinctBy { it.mediaId }
                .map { PlaybackStep(it.step, null, it.mediaId, null, legacy = true) }
        }

        private fun isElementClick(args: String): Boolean {
            val o = runCatching { Json.parseToJsonElement(args) as? JsonObject }.getOrNull() ?: return false
            val ref = (o["ref"] as? JsonPrimitive)?.contentOrNull
            return ref?.let { !Regex("^@v[1-9]\\d*$").matches(it) } ?: ("element" in o)
        }

        /** \u5173\u952e\u9875\u548c\u9636\u6bb5\u6309\u8bc1\u636e\u622a\u56fe\u5b9a\u4f4d\uff0c\u4e0d\u80fd\u7528\u6253\u5f00\u5b83\u4e4b\u524d\u7684\u52a8\u4f5c\u753b\u9762\u4ee3\u66ff\u3002 */
        internal fun framePosition(frames: List<ReplayFrame>, screenshotId: Int?, stepIndex: Int = 0): Int {
            val exact = frames.indexOfFirst { it.frame.screenshotId == screenshotId }
            return if (exact >= 0) exact else frames.indexOfFirst { it.stepIndex >= stepIndex }.coerceAtLeast(0)
        }

        internal fun frameDuration(frame: ReplayFrame): Long =
            if (frame.frame.after == false) 1_200L else FRAME_DURATION_MS

        /** \u53ea\u9009\u6b63\u6587\u5f15\u7528\u8fc7\u7684\u9875\u9762\u6587\u5b57\uff0c\u5e76\u901a\u8fc7\u89c2\u6d4b\u7f16\u53f7→\u5b9e\u9645\u8c03\u7528\u5173\u8054\u622a\u56fe\uff0c\u4e0d\u80fd\u6309\u8f6e\u6b21\u731c\u6279\u6b21\u5b50\u52a8\u4f5c\u3002 */
        internal fun keyPages(events: List<RunEvent>, answer: String, steps: List<PlaybackStep>, frames: List<ReplayFrame>): List<ReportPage> {
            val normalizedAnswer = normalize(answer)
            val activities = events.filterIsInstance<RunEvent.Activity>()
            val pages = events.filterIsInstance<RunEvent.Observed>().mapNotNull { obs ->
                val activity = activities.firstOrNull { obs.id > 0 && obs.id in it.obsIds && it.callId != null } ?: return@mapNotNull null
                val index = steps.indexOfFirst { it.callId == activity.callId }
                if (index < 0) return@mapNotNull null
                val frame = frames.lastOrNull { it.stepIndex == index && it.frame.after == true } ?: return@mapNotNull null
                val title = (listOfNotNull(obs.title) + obs.text.lineSequence().toList()).map(String::trim)
                    .filter { it.length in 8..90 && '\t' !in it && !it.startsWith("\u5f53\u524d App:") }
                    .filter { normalize(it).length >= 8 && normalize(it) in normalizedAnswer }
                    .maxByOrNull { normalize(it).length } ?: return@mapNotNull null
                ReportPage(title, index, frame.frame.screenshotId)
            }.distinctBy { normalize(it.title) }.takeLast(4)
            if (pages.isNotEmpty()) return pages
            // \u6ca1\u6709\u53ef\u786e\u8ba4\u7684\u5f15\u7528\u9875\u9762\uff0c\u53ea\u627f\u8bfa\u8fd9\u662f\u8bb0\u5f55\u7ed3\u675f\u65f6\u7684\u753b\u9762\u3002
            return frames.lastOrNull()?.let { listOf(ReportPage(tr(R.string.report_final_page), it.stepIndex, it.frame.screenshotId)) }.orEmpty()
        }

        internal fun stages(steps: List<PlaybackStep>, frames: List<ReplayFrame>, pages: List<ReportPage>): List<PlaybackStage> {
            val available = frames.map { it.stepIndex }.distinct()
            if (available.isEmpty()) return emptyList()
            val result = mutableListOf(PlaybackStage(available.first(), tr(R.string.playback_stage_start)))
            available.firstOrNull { steps[it].tool in setOf("phone_type_text", "phone_clear_text", "web_type") }
                ?.let { result += PlaybackStage(it, tr(R.string.playback_stage_input)) }
            result += pages.map { PlaybackStage(it.stepIndex, it.title, it.screenshotId) }
            // \u540c\u4e00\u6b65\u65e2\u662f\u5f00\u59cb/\u8f93\u5165\u9636\u6bb5\u53c8\u6709\u8bc1\u636e\u9875\u65f6\uff0c\u4fdd\u7559\u80fd\u76f4\u8fbe\u8bc1\u636e\u7684\u5165\u53e3\u3002
            return result.asReversed().distinctBy { it.stepIndex }.sortedBy { it.stepIndex }
        }

        private fun normalize(s: String) = s.filter { it.isLetterOrDigit() }.lowercase()

        internal fun excerpt(answer: String): String {
            val text = answer.trim()
            return if (text.length <= 240) text else text.take(240).trimEnd() + "…"
        }
    }
}
