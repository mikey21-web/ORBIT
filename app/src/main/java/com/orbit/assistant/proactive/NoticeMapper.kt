package com.orbit.assistant.proactive

import android.app.Notification
import android.os.Bundle
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import com.orbit.assistant.core.proactive.NoticeMessage
import com.orbit.assistant.core.proactive.NoticeRecord

/** \u4ece\u7cfb\u7edf\u901a\u77e5\u91cc\u539f\u6837\u53d6\u51fa\u7684\u51e0\u9879(\u90fd\u8fd8\u6ca1\u6e05\u6d17);[RawNotice.toRecord] \u662f\u7eaf\u51fd\u6570,\u53ef\u4ee5\u5728\u7535\u8111\u4e0a\u6d4b\u3002 */
data class RawNotice(
    val key: String,
    val packageName: String,
    /** \u7cfb\u7edf\u8bb0\u4e0b\u7684\u53d1\u51fa\u65f6\u95f4(StatusBarNotification.postTime),\u4e0d\u7528 App \u81ea\u5df1\u586b\u7684 `when`\u3002 */
    val postTime: Long,
    val title: String?,
    val bigText: String?,
    val text: String?,
    val messages: List<NoticeMessage>,
    val messagingStyle: Boolean,
    val flags: Int,
    val ongoing: Boolean,
    val clearable: Boolean,
    val category: String?,
    /** \u4f1a\u8bdd\u6837\u5f0f\u91cc\u7cfb\u7edf\u53e6\u7ed9\u7684\u4f1a\u8bdd\u540d(\u7fa4\u540d);\u6ca1\u6709\u4e3a null\u3002 */
    val conversationTitle: String? = null,
    /** \u4f1a\u8bdd\u6837\u5f0f\u91cc\u7cfb\u7edf\u8bf4\u7684\u300c\u8fd9\u662f\u4e0d\u662f\u7fa4\u804a\u300d;\u6ca1\u8bf4\u4e3a null\u3002 */
    val groupConversation: Boolean? = null,
    /** \u7cfb\u7edf\u7ed9\u8fd9\u6761\u901a\u77e5\u6392\u7684\u91cd\u8981\u7a0b\u5ea6(NotificationManager.IMPORTANCE_*);\u62ff\u4e0d\u5230\u4e3a null\u3002 */
    val importance: Int? = null,
) {
    /** \u6b63\u6587\u4f18\u5148\u53d6\u5c55\u5f00\u540e\u7684\u957f\u6587\u672c,\u6ca1\u6709\u518d\u53d6\u4e00\u884c\u7684\u6b63\u6587;\u6709\u4f1a\u8bdd\u6837\u5f0f\u6216\u5e26\u6d88\u606f\u5217\u8868\u7684\u7b97\u4f1a\u8bdd\u3002 */
    fun toRecord(): NoticeRecord = NoticeRecord(
        key = key,
        packageName = packageName,
        postedAtMs = postTime,
        title = title.orEmpty(),
        text = bigText?.takeIf { it.isNotBlank() } ?: text.orEmpty(),
        messages = messages,
        conversation = messagingStyle || messages.isNotEmpty(),
        ongoing = ongoing || flags and Notification.FLAG_ONGOING_EVENT != 0,
        groupSummary = flags and Notification.FLAG_GROUP_SUMMARY != 0,
        foregroundService = flags and Notification.FLAG_FOREGROUND_SERVICE != 0,
        clearable = clearable,
        category = category,
        // \u53ea\u6709\u5e26\u4f1a\u8bdd\u6837\u5f0f\u7684\u624d\u4fe1\u8fd9\u4e24\u9879:\u522b\u7684\u901a\u77e5\u91cc\u8fd9\u4e24\u4e2a\u952e\u6ca1\u6709\u7ea6\u5b9a\u7684\u610f\u601d
        group = groupConversation.takeIf { messagingStyle || messages.isNotEmpty() },
        conversationTitle = conversationTitle?.takeIf { messagingStyle || messages.isNotEmpty() },
        // \u300c\u9ed8\u8ba4\u300d\u4ee5\u4e0b(\u4f4e\u3001\u6700\u4f4e)\u662f\u4e0d\u51fa\u58f0\u7684;\u62ff\u4e0d\u5230\u91cd\u8981\u7a0b\u5ea6\u65f6\u5f53\u4f1a\u51fa\u58f0
        silent = importance != null && importance < IMPORTANCE_DEFAULT,
    )

    private companion object {
        /** NotificationManager.IMPORTANCE_DEFAULT\u3002 */
        const val IMPORTANCE_DEFAULT = 3
    }
}

/**
 * StatusBarNotification → [RawNotice]\u3002\u901a\u77e5\u7684 extras \u662f\u522b\u7684 App \u585e\u8fdb\u6765\u7684,\u8bfb\u7684\u65f6\u5019\u53ef\u80fd\u629b\u4efb\u4f55\u5f02\u5e38:
 * \u8c03\u7528\u65b9([read])\u6574\u4e2a\u515c\u4f4f,\u8bfb\u4e0d\u4e86\u5c31\u5f53\u6ca1\u6709\u8fd9\u6761\u3002
 */
object NoticeMapper {
    fun read(sbn: StatusBarNotification): RawNotice? = runCatching { readUnsafe(sbn) }.getOrNull()

    private fun readUnsafe(sbn: StatusBarNotification): RawNotice {
        val n = sbn.notification
        val extras = n.extras ?: Bundle.EMPTY
        val style = runCatching { NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(n) }.getOrNull()
        val messages = style?.messages?.map { m ->
            NoticeMessage(m.person?.name?.toString(), m.text?.toString().orEmpty(), m.timestamp)
        } ?: legacyMessages(extras)
        return RawNotice(
            key = sbn.key,
            packageName = sbn.packageName,
            postTime = sbn.postTime,
            title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
            bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString(),
            text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
            messages = messages,
            messagingStyle = style != null,
            flags = n.flags,
            ongoing = sbn.isOngoing,
            clearable = sbn.isClearable,
            category = n.category,
            conversationTitle = (style?.conversationTitle ?: extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE))?.toString(),
            groupConversation = if (extras.containsKey(Notification.EXTRA_IS_GROUP_CONVERSATION)) extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION)
                else style?.isGroupConversation?.takeIf { it },
        )
    }

    /** \u6ca1\u80fd\u53d6\u51fa\u4f1a\u8bdd\u6837\u5f0f\u65f6,\u76f4\u63a5\u8bfb EXTRA_MESSAGES \u91cc\u7684\u6bcf\u6761\u6d88\u606f(\u952e\u540d\u4e0e\u7cfb\u7edf Notification.MessagingStyle.Message \u4e00\u81f4)\u3002 */
    @Suppress("DEPRECATION")
    private fun legacyMessages(extras: Bundle): List<NoticeMessage> =
        runCatching { extras.getParcelableArray(Notification.EXTRA_MESSAGES) }.getOrNull().orEmpty().mapNotNull { p ->
            val b = p as? Bundle ?: return@mapNotNull null
            val text = b.getCharSequence("text")?.toString() ?: return@mapNotNull null
            NoticeMessage(b.getCharSequence("sender")?.toString(), text, b.getLong("time"))
        }
}
