package com.orbit.assistant.calls

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Build
import com.orbit.assistant.R
import com.orbit.assistant.task.TaskService
import com.orbit.assistant.ui.MainActivity

/**
 * \u7535\u8bdd\u91cc\u8bf7\u793a\u4e3b\u4eba:\u95ee\u9898\u767b\u8bb0\u8fdb [questions](\u5199\u8fdb\u8fd9\u901a\u7535\u8bdd\u6240\u5c5e\u7684\u4f1a\u8bdd [conversationId]),
 * \u540c\u65f6\u5728\u8bf7\u793a\u9891\u9053([CallNotifications.OWNER_ASK_CHANNEL],\u9ad8\u91cd\u8981\u6027,\u4f1a\u5f39\u51fa)\u53d1\u4e00\u6761\u5e26\u76f4\u63a5\u56de\u590d(RemoteInput,\u6807\u51c6 API)\u7684\u901a\u77e5\u3002
 * \u4e3b\u4eba\u5728\u4f1a\u8bdd\u91cc\u56de\u3001\u6216\u5728\u901a\u77e5\u91cc\u56de,\u5148\u5230\u7684\u7b97\u6570;\u53e6\u4e00\u8fb9\u968f\u5373\u4f5c\u5e9f(\u901a\u77e5\u64a4\u6389)\u3002
 * \u9891\u9053\u88ab\u5173\u4e86:\u95ee\u9898\u7167\u6837\u8fdb\u4f1a\u8bdd(\u90a3\u4e00\u884c\u63d0\u9192\u53bb\u6253\u5f00),\u901a\u8bdd\u544a\u8bc9\u5bf9\u65b9\u56de\u5934\u7b54\u590d;\u8fde\u4f1a\u8bdd\u4e5f\u6ca1\u6709\u624d\u7b97\u6ca1\u9001\u5230\u3002
 */
internal class OwnerAskNotifier(
    private val context: Context,
    private val questions: OwnerQuestions,
    private val conversationId: String?,
) : OwnerAsk {
    private var token: String? = null

    override fun ask(question: String, onReply: (String) -> Unit): OwnerReach {
        // \u53c8\u95ee\u4e86\u4e00\u53e5:\u65e7\u7684\u90a3\u4e2a\u6084\u6084\u6362\u6389(\u65b0\u95ee\u9898\u90a3\u4e00\u884c\u4f1a\u5199\u8fdb\u4f1a\u8bdd)
        token?.let {
            questions.cancel(it)
            dismiss(context)
        }
        token = null
        val ready = CallNotifications(context).ownerAskReady()
        val handle = questions.open(conversationId, question, notified = ready) { reply ->
            dismiss(context)
            onReply(reply)
        }
        token = handle.token
        if (ready && post(context, handle.token, question, conversationId)) return OwnerReach.Notified
        if (conversationId != null) return OwnerReach.InConversation
        cancel()
        return OwnerReach.Unreachable
    }

    /** \u901a\u8bdd\u7ed3\u675f:\u8fd8\u6ca1\u56de\u7684\u95ee\u9898\u64a4\u6389,\u4f1a\u8bdd\u91cc\u8865\u4e00\u884c\u300c\u5df2\u64a4\u56de\u300d,\u901a\u77e5\u4e00\u5e76\u64a4\u6389\u3002 */
    override fun cancel() {
        val id = token ?: return
        token = null
        questions.withdraw(id)
        dismiss(context)
    }

    companion object {
        const val KEY_REPLY = "owner_reply"
        const val EXTRA_TOKEN = "owner_ask_token"
        const val EXTRA_CONVERSATION = "owner_ask_conversation"
        const val ACTION_REPLY = "com.orbit.assistant.calls.OWNER_REPLY"
        private const val NOTIFICATION_ID = 90_118

        /** \u901a\u77e5\u91cc\u56de\u4e86\u4e00\u53e5:\u5bf9\u5f97\u4e0a\u5c31\u4ea4\u7ed9\u63d0\u95ee\u65b9;\u7a7a\u56de\u590d\u4e0d\u7b97,\u539f\u6837\u518d\u53d1\u4e00\u6b21\u8ba9\u4e3b\u4eba\u91cd\u586b(\u7cfb\u7edf\u7b49\u7740\u8fd9\u6761\u901a\u77e5\u66f4\u65b0,\u4e0d\u7136\u56de\u590d\u6846\u4e00\u76f4\u8f6c\u5708)\u3002 */
        fun deliver(context: Context, questions: OwnerQuestions, token: String?, reply: String?, conversationId: String?) {
            if (token == null) return
            if (questions.answer(token, reply.orEmpty())) return
            questions.question(token)?.let { post(context, token, it, conversationId) }
        }

        private fun dismiss(context: Context) {
            context.getSystemService(NotificationManager::class.java)?.let { runCatching { it.cancel(NOTIFICATION_ID) } }
        }

        private fun post(context: Context, token: String, question: String, conversationId: String?): Boolean = runCatching {
            val input = RemoteInput.Builder(KEY_REPLY).setLabel(context.getString(R.string.calls_owner_ask_hint)).build()
            // RemoteInput \u8981\u5f80 Intent \u91cc\u586b\u56de\u590d,PendingIntent \u5fc5\u987b\u53ef\u53d8;Intent \u6307\u660e\u63a5\u6536\u65b9,\u4e0d\u5bfc\u51fa
            val replyIntent = Intent(context, OwnerReplyReceiver::class.java).setAction(ACTION_REPLY)
                .putExtra(EXTRA_TOKEN, token).putExtra(EXTRA_CONVERSATION, conversationId)
            val reply = PendingIntent.getBroadcast(
                context, NOTIFICATION_ID, replyIntent, PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val action = Notification.Action.Builder(null, context.getString(R.string.calls_owner_ask_reply), reply)
                .addRemoteInput(input)
                .setAllowGeneratedReplies(false)
                .setSemanticAction(Notification.Action.SEMANTIC_ACTION_REPLY)
            // \u9501\u7740\u5c4f\u4e5f\u80fd\u76f4\u63a5\u56de,\u5bf9\u65b9\u8fd8\u5728\u7535\u8bdd\u90a3\u5934\u7b49
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) action.setAuthenticationRequired(false)
            // \u70b9\u5f00:\u6709\u6240\u5c5e\u4f1a\u8bdd\u5c31\u8fdb\u4f1a\u8bdd(\u5728\u90a3\u91cc\u4e5f\u80fd\u56de),\u6ca1\u6709\u5c31\u8fdb AI \u7535\u8bdd\u9875
            val open = if (conversationId != null) TaskService.openApp(context, conversationId)
            else PendingIntent.getActivity(context, NOTIFICATION_ID, Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(MainActivity.EXTRA_OPEN_CALLS, true), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val notification = Notification.Builder(context, CallNotifications.OWNER_ASK_CHANNEL)
                .setSmallIcon(android.R.drawable.sym_action_call)
                .setContentTitle(context.getString(R.string.calls_owner_ask_title))
                .setContentText(question)
                .setStyle(Notification.BigTextStyle().bigText(question))
                .setCategory(Notification.CATEGORY_MESSAGE)
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(open)
                .addAction(action.build())
                .build()
            val nm = context.getSystemService(NotificationManager::class.java) ?: return false
            nm.notify(NOTIFICATION_ID, notification)
            true
        }.getOrDefault(false)
    }
}
