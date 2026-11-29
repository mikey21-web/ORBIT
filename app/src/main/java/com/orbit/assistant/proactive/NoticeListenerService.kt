package com.orbit.assistant.proactive

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.orbit.assistant.OrbitApp

/**
 * \u4e3b\u52a8\u80fd\u529b\u7684\u901a\u77e5\u76d1\u542c\u3002\u7ec4\u4ef6\u9ed8\u8ba4\u662f\u505c\u7528\u7684,\u529f\u80fd\u6253\u5f00\u65f6\u624d\u7531 [ProactiveRuntime] \u542f\u7528(\u7cfb\u7edf\u300c\u901a\u77e5\u4f7f\u7528\u6743\u300d\u5217\u8868\u91cc\u624d\u6709 Orbit)\u3002
 * \u8fd9\u91cc\u53ea\u628a\u7cfb\u7edf\u56de\u8c03\u8f6c\u7ed9 [ProactiveRuntime],\u8fde\u4e0a\u4e4b\u524d\u4ec0\u4e48\u90fd\u4e0d\u505a\u3002
 */
class NoticeListenerService : NotificationListenerService() {
    private val runtime get() = (application as OrbitApp).proactive

    override fun onListenerConnected() {
        runtime.onConnected(this)
    }

    override fun onListenerDisconnected() {
        // \u65ad\u5f00\u4e4b\u540e\u4e0d\u80fd\u518d\u8c03\u8fd9\u4e2a\u76d1\u542c\u7684\u4efb\u4f55\u65b9\u6cd5;\u4e4b\u540e\u53ea\u80fd\u7531 [ProactiveRuntime] \u7ecf\u9759\u6001\u7684 requestRebind \u8bf7\u7cfb\u7edf\u91cd\u7ed1
        runtime.onDisconnected(this)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?, rankingMap: RankingMap?) {
        sbn?.let(runtime::onPosted)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?, rankingMap: RankingMap?, reason: Int) {
        // \u7528\u6237\u70b9\u5f00\u3001\u5212\u6389\u3001\u6e05\u7a7a:\u5df2\u7ecf\u770b\u8fc7\u4e86,\u4ece\u6536\u4ef6\u7bb1\u91cc\u53bb\u6389;App \u81ea\u5df1\u64a4\u56de\u3001\u8d85\u65f6\u7b49\u4e0d\u7b97
        if (sbn != null && reason in SEEN_REASONS) runtime.onSeen(sbn.key, reason)
    }

    /** \u8bf7\u7cfb\u7edf\u89e3\u7ed1;\u53ea\u5728\u8fde\u7740\u65f6\u6709\u6548,\u4e0d\u5728\u8fde\u7740\u65f6\u8c03\u7528\u4f1a\u629b\u5f02\u5e38,\u8fd9\u91cc\u541e\u6389\u3002\u8fd4\u56de\u8bf7\u6c42\u6709\u6ca1\u6709\u53d1\u51fa\u53bb\u3002 */
    fun unbindQuietly(): Boolean = runCatching { requestUnbind() }.isSuccess

    /**
     * \u901a\u77e5\u680f\u91cc\u73b0\u6709\u7684\u901a\u77e5;\u8bfb\u4e0d\u51fa\u6765\u4e3a null——\u7cfb\u7edf\u53ef\u80fd\u7ed9 null,\u4e5f\u53ef\u80fd\u629b\u5f02\u5e38(\u8fd8\u6ca1\u8fde\u4e0a\u3001\u521a\u65ad\u5f00)\u3002
     * \u8bfb\u4e0d\u51fa\u6765\u548c\u300c\u901a\u77e5\u680f\u662f\u7a7a\u7684\u300d\u8981\u5206\u5f00:\u524d\u8005\u8fd9\u6b21\u8865\u6536\u7b49\u4e8e\u6ca1\u505a,\u8fd8\u5f97\u518d\u8bd5\u3002
     */
    fun activeOrNull(): Array<StatusBarNotification>? = runCatching { activeNotifications }.getOrNull()

    /** \u7cfb\u7edf\u7ed9\u8fd9\u6761\u901a\u77e5\u6392\u7684\u91cd\u8981\u7a0b\u5ea6(NotificationManager.IMPORTANCE_*);\u8bfb\u4e0d\u51fa\u6765(\u8fd8\u6ca1\u8fde\u4e0a\u3001\u7cfb\u7edf\u6ca1\u7ed9)\u4e3a null\u3002 */
    fun importanceOf(key: String): Int? = runCatching {
        val ranking = Ranking()
        if (currentRanking.getRanking(key, ranking)) ranking.importance else null
    }.getOrNull()

    companion object {
        val SEEN_REASONS = setOf(REASON_CLICK, REASON_CANCEL, REASON_CANCEL_ALL)
    }
}
