package com.orbit.assistant.calls

import com.orbit.assistant.R
import com.orbit.assistant.core.model.ModelRole
import com.orbit.assistant.settings.modelFor
import kotlinx.coroutines.CancellationException

// \u7535\u8bdd\u8fd0\u884c\u65f6:\u901a\u8bdd\u8bb0\u5f55\u4e0e\u901a\u8bdd\u6458\u8981
suspend fun CallRuntime.setHistoryHandled(id: String, handled: Boolean): CallActionResult = onMain {
    historyResult(records.setHandled(id, handled), if (handled) "\u5df2\u6807\u4e3a\u5df2\u5904\u7406" else "\u5df2\u6807\u4e3a\u5f85\u5904\u7406")
}

suspend fun CallRuntime.saveFollowUpDraft(id: String, text: String): CallActionResult = onMain {
    if (text.length > CallHistory.MAX_DRAFT_LENGTH) return@onMain fail(app.getString(R.string.calls_draft_save_failed))
    historyResult(records.saveFollowUpDraft(id, text), app.getString(R.string.calls_draft_saved))
}

suspend fun CallRuntime.deleteHistory(id: String): CallActionResult = onMain {
    historyResult(records.delete(id), "\u5df2\u5220\u9664\u901a\u8bdd\u8bb0\u5f55")
}

suspend fun CallRuntime.clearHistory(): CallActionResult = onMain {
    historyResult(records.clear(), "\u5df2\u6e05\u7a7a\u901a\u8bdd\u8bb0\u5f55")
}

internal fun CallRuntime.historyResult(result: CallHistory.Result, message: String): CallActionResult = when (result) {
    CallHistory.Result.SAVED -> ok(message)
    CallHistory.Result.NOT_FOUND -> fail("\u8fd9\u6761\u901a\u8bdd\u8bb0\u5f55\u5df2\u4e0d\u5b58\u5728")
    CallHistory.Result.WRITE_FAILED -> fail("\u65e0\u6cd5\u4fdd\u5b58\u901a\u8bdd\u8bb0\u5f55\u53d8\u66f4\uff0c\u8bf7\u91cd\u8bd5")
}

suspend fun CallRuntime.retrySummary(id: String): CallActionResult {
    if (!settings.state.value.summaryEnabled) {
        return CallActionResult(false, app.getString(R.string.calls_summary_cloud_consent))
    }
    val record = records.state.value.firstOrNull { it.id == id }
        ?: return CallActionResult(false, "\u627e\u4e0d\u5230\u8fd9\u6761\u901a\u8bdd\u8bb0\u5f55")
    if (record.transcript.isEmpty()) return CallActionResult(false, "\u6ca1\u6709\u53ef\u7528\u4e8e\u603b\u7ed3\u7684\u8f6c\u5199")
    return if (records.retryFailedSummary(id) { summarizeCall(id, it.transcript) }) CallActionResult(true, "\u6458\u8981\u5df2\u66f4\u65b0")
    else CallActionResult(false, app.getString(R.string.calls_summary_failed))
}

internal suspend fun CallRuntime.summarizeCall(id: String, transcript: List<CallTranscriptLine>): Boolean {
    val direction = records.state.value.firstOrNull { it.id == id }?.direction ?: CallDirection.INCOMING
    val summary = try {
        if (!settings.state.value.summaryEnabled) null
        else app.providers.modelFor(ModelRole.Main)?.let {
            CallSummaryGenerator.generate(it, transcript, direction) { settings.state.value.summaryEnabled }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
    return if (summary == null) {
        records.setSummary(id, null, SummaryStatus.FAILED)
        records.state.value.firstOrNull { it.id == id }?.let { notifications.updateCompletedSummary(id, it.number, it.direction, null, failed = true) }
        false
    } else {
        val saved = records.setSummary(id, summary, SummaryStatus.READY) == CallHistory.Result.SAVED
        if (saved) records.state.value.firstOrNull { it.id == id }?.let {
            notifications.updateCompletedSummary(id, it.number, it.direction, summary, failed = false)
        }
        saved
    }
}
