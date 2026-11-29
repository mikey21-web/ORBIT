package com.orbit.assistant.frontdesk

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.util.Log
import com.orbit.assistant.R
import com.orbit.assistant.chat.ConversationStore
import com.orbit.assistant.core.agent.DeskTurn
import com.orbit.assistant.core.agent.Turn
import com.orbit.assistant.core.frontdesk.ActionKind
import com.orbit.assistant.core.frontdesk.DeskEvent
import com.orbit.assistant.core.frontdesk.DeskReport
import com.orbit.assistant.core.frontdesk.DeskSink
import com.orbit.assistant.core.frontdesk.ReportPolicy
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.i18n.trPlural
import com.orbit.assistant.task.TaskService
import com.orbit.assistant.ui.MarkdownModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

/** \u4e00\u6761\u8981\u53d1\u51fa\u53bb\u7684\u524d\u53f0\u901a\u77e5:\u70b9\u5f00\u8fdb [conversationId];[needsYou] \u4e3a true \u65f6\u8d70\u300c\u9700\u8981\u4f60\u5904\u7406\u300d\u9891\u9053\u3002 */
data class DeskNotice(val conversationId: String, val title: String, val text: String, val needsYou: Boolean)

/**
 * \u6ca1\u6709\u5165\u53e3\u5728\u7ebf\u65f6\u524d\u53f0\u7684\u515c\u5e95:\u6536\u5c3e\u4e86\u7684\u6c47\u62a5\u4f5c\u4e3a\u4e00\u884c\u524d\u53f0\u56de\u8bdd(`status = desk_report`)\u5199\u56de\u4f1a\u8bdd;\u54ea\u4e9b\u518d\u53d1\u4e00\u6761\u901a\u77e5\u7531
 * [ReportPolicy.notifies] \u5b9a(\u6536\u5c3e\u4e86\u7684\u3001\u524d\u7f6e\u6761\u4ef6\u4e0d\u6ee1\u8db3\u7684\u53d1;\u5f00\u59cb\u3001\u6392\u961f\u3001\u8fdb\u5ea6\u4e0d\u53d1;\u8981\u56de\u7b54\u3001\u786e\u8ba4\u3001\u63a5\u7ba1\u7684\u7531\u4efb\u52a1\u81ea\u5df1\u90a3\u6761
 * \u5e26\u6309\u94ae\u7684\u901a\u77e5\u63d0\u9192,\u8fd9\u91cc\u4e0d\u518d\u53d1)\u3002
 * \u5199\u54ea\u4e9b\u884c:\u53ea\u5199\u6536\u5c3e\u7684——\u529e\u597d\u4e86\u5199\u540e\u53f0\u7ed9\u7684\u5b8c\u6574\u7ed3\u679c\u539f\u6587,\u6ca1\u529e\u6210\u5199\u300c\u8fd9\u4ef6:\u6ca1\u529e\u6210…\u300d\u4e00\u53e5\u3002\u5f00\u59cb\u3001\u6392\u961f\u3001\u8fdb\u5ea6\u3001\u8981\u4f60\u5904\u7406\u4e0d\u5199
 * (\u804a\u5929\u9875\u7684\u8fdb\u5ea6\u6761\u548c\u95ee\u9898\u5361\u770b\u7684\u662f\u4efb\u52a1\u7684\u5b9e\u65f6\u72b6\u6001,\u4e0d\u9760\u4f1a\u8bdd\u91cc\u7684\u884c)\u3002\u524d\u53f0\u6b63\u8ddf\u7740\u7684\u90a3\u6b21\u8fd0\u884c\u6536\u5c3e\u65f6\u4efb\u52a1\u4e0d\u518d\u81ea\u5df1\u53d1\u300c\u4efb\u52a1\u5b8c\u6210\u300d
 * ([DeskRegistry.reportsEnding]),\u6240\u4ee5\u4e00\u4ef6\u4efb\u52a1\u529e\u5b8c\u53ea\u6709\u8fd9\u4e00\u6761\u3002
 * \u53ea\u6709\u8fd9\u6761\u4f1a\u8bdd\u6ca1\u6709\u5165\u53e3\u63a5\u7740\u65f6\u624d\u4f1a\u8d70\u5230\u8fd9\u91cc(\u7528\u6237\u6ca1\u5728\u770b\u5b83),\u6240\u4ee5\u4e0d\u7ba1 Orbit \u5728\u4e0d\u5728\u524d\u53f0\u90fd\u53d1\u3002
 */
class DeskNotifier(
    private val conversations: ConversationStore,
    private val notify: (DeskNotice) -> Unit,
) : DeskSink {
    override suspend fun record(conversationId: String, report: DeskReport) {
        val event = report.event
        if (event is DeskEvent.Queued) return
        val line = line(event)
        val outcome = rowText(report)
        if (outcome != null) withContext(Dispatchers.IO) {
            conversations.append(conversationId, Turn(userText = "", outcome = outcome, status = STATUS,
                runId = DeskTurn.RUN_PREFIX + UUID.randomUUID(), deskTasks = listOf(event.taskId)))
        }
        // \u54ea\u4e9b\u53d1\u901a\u77e5\u7531 ReportPolicy \u5b9a
        if (!ReportPolicy.notifies(event)) return
        val needsYou = event is DeskEvent.NeedsAnswer || event is DeskEvent.NeedsAction
        // \u901a\u77e5\u4e0d\u6e32\u67d3 Markdown:\u6b63\u6587\u53bb\u6389\u8bb0\u53f7;\u5199\u56de\u4f1a\u8bdd\u7684\u90a3\u4e00\u884c\u4fdd\u7559\u539f\u6587,\u804a\u5929\u9875\u7167\u5e38\u6e32\u67d3
        val text = MarkdownModel.toPlainText(line).ifBlank { line }
        notify(DeskNotice(conversationId, report.title, text, needsYou))
    }

    companion object {
        /** \u524d\u53f0\u515c\u5e95\u5199\u56de\u4f1a\u8bdd\u7684\u90a3\u4e00\u884c\u7684\u72b6\u6001\u3002 */
        const val STATUS = DeskTurn.REPORT_STATUS
        private const val TAG = "OrbitDesk"

        /**
         * \u6536\u5c3e\u7684\u6c47\u62a5\u5199\u56de\u4f1a\u8bdd\u7684\u90a3\u4e00\u884c:\u529e\u597d\u4e86\u662f\u5b8c\u6574\u7ed3\u679c\u539f\u6587(\u7ed3\u679c\u4e3a\u7a7a\u65f6\u9000\u56de\u300c\u8fd9\u4ef6:\u529e\u597d\u4e86\u300d),\u6ca1\u529e\u6210\u3001\u53d6\u6d88\u662f\u300c\u8fd9\u4ef6:…\u300d\u4e00\u53e5;
         * \u5f00\u59cb\u3001\u6392\u961f\u3001\u8fdb\u5ea6\u3001\u8981\u4f60\u5904\u7406\u4e0d\u5199\u884c,\u4e3a null\u3002
         */
        fun rowText(report: DeskReport): String? = when (val event = report.event) {
            is DeskEvent.Succeeded -> event.answer.trim().ifBlank { tr(R.string.desk_report_line, report.title, line(event)) }
            is DeskEvent.Failed, is DeskEvent.Cancelled -> tr(R.string.desk_report_line, report.title, line(event))
            else -> null
        }

        /** \u4e00\u4ef6\u4efb\u52a1\u8fd9\u6b21\u53d8\u5316\u7684\u4e00\u53e5\u8bdd(\u4e0d\u5e26\u4efb\u52a1\u540d),\u6309\u754c\u9762\u8bed\u8a00\u3002 */
        fun line(event: DeskEvent): String = when (event) {
            is DeskEvent.Started -> tr(R.string.desk_report_started)
            is DeskEvent.Queued -> trPlural(R.plurals.queue_ahead, event.position)
            is DeskEvent.Progress -> event.line
            is DeskEvent.NeedsAnswer -> tr(R.string.desk_report_needs_answer, event.prompt)
            is DeskEvent.NeedsAction -> tr(when (event.kind) {
                ActionKind.Confirm -> R.string.desk_report_needs_confirm
                ActionKind.Takeover -> R.string.desk_report_needs_takeover
                ActionKind.Prerequisite -> R.string.desk_report_needs_prerequisite
            })
            is DeskEvent.Succeeded -> tr(R.string.desk_report_succeeded, event.answer)
            is DeskEvent.Failed -> tr(R.string.desk_report_failed, event.reason)
            is DeskEvent.Cancelled -> tr(R.string.desk_report_cancelled)
        }

        /** \u7528\u4efb\u52a1\u901a\u77e5\u7684\u9891\u9053\u53d1\u51fa\u53bb:\u8981\u4f60\u5904\u7406\u7684\u8d70\u300c\u9700\u8981\u4f60\u5904\u7406\u300d,\u5176\u4f59\u8d70\u7ed3\u679c\u9891\u9053;\u70b9\u5f00\u8fdb\u90a3\u6761\u4f1a\u8bdd\u3002 */
        fun post(context: Context, notice: DeskNotice) {
            try {
                TaskService.ensureChannels(context)
                val channel = if (notice.needsYou) TaskService.CHANNEL_ATTENTION else TaskService.CHANNEL_RESULT
                context.getSystemService(NotificationManager::class.java).notify(TaskService.nextResultId(),
                    Notification.Builder(context, channel)
                        .setSmallIcon(R.drawable.ic_notification)
                        .setContentTitle(notice.title)
                        .setContentText(notice.text)
                        .setStyle(Notification.BigTextStyle().bigText(notice.text))
                        .setContentIntent(TaskService.openApp(context, notice.conversationId))
                        .setAutoCancel(true)
                        .build())
            } catch (e: Exception) {
                // \u53d1\u4e0d\u51fa\u901a\u77e5(\u6ca1\u6709\u901a\u77e5\u6743\u9650\u7b49)\u65f6\u6c47\u62a5\u5df2\u7ecf\u5199\u56de\u4f1a\u8bdd,\u6253\u5f00\u4f1a\u8bdd\u7167\u6837\u770b\u5f97\u5230\u3002
                Log.w(TAG, "could not post desk notice", e)
            }
        }
    }
}
