package com.orbit.assistant.settings

import android.app.NotificationManager
import com.orbit.assistant.task.TaskService

/** \u4e00\u4e2a\u901a\u77e5\u9891\u9053\u73b0\u5728\u7684\u6837\u5b50(\u53ea\u770b\u7cfb\u7edf\u91cc\u7684\u91cd\u8981\u7a0b\u5ea6)\u3002 */
enum class ChannelLevel {
    /** \u9891\u9053\u88ab\u5173\u6389\u4e86(\u6216\u603b\u5f00\u5173\u5173\u7740)\u3002 */
    Off,
    /** \u4f1a\u5728\u5c4f\u5e55\u4e0a\u5f39\u51fa\u3002 */
    HeadsUp,
    /** \u53ea\u5b89\u9759\u5730\u8fdb\u901a\u77e5\u680f\u3002 */
    Quiet,
}

/** \u901a\u77e5\u9875\u91cc\u4e00\u4e2a\u9891\u9053\u7684\u4e00\u884c:[warn] \u4e3a\u771f\u8868\u793a\u548c\u671f\u671b\u4e0d\u4e00\u81f4(\u8be5\u5f39\u51fa\u7684\u6ca1\u5f39\u51fa),\u8981\u6807\u51fa\u6765\u3002 */
data class ChannelRow(val channelId: String, val level: ChannelLevel, val warn: Boolean)

/** \u901a\u77e5\u7684\u603b\u4f53\u60c5\u51b5,\u663e\u793a\u5728\u8bbe\u7f6e\u91cc\u300c\u901a\u77e5\u300d\u4e00\u884c\u7684\u53f3\u4fa7\u3002 */
sealed interface NotificationSummary {
    data object Normal : NotificationSummary
    /** [count] \u4e2a\u9891\u9053\u8be5\u5f39\u51fa\u5374\u6ca1\u5f39\u51fa\u3002 */
    data class Lowered(val count: Int) : NotificationSummary
    /** App \u7684\u901a\u77e5\u603b\u5f00\u5173\u5173\u7740\u3002 */
    data object AllOff : NotificationSummary
}

data class NotificationOverview(
    val appAllowed: Boolean,
    val attention: ChannelRow,
    val result: ChannelRow,
    val progress: ChannelRow,
    val summary: NotificationSummary,
) {
    companion object {
        /**
         * \u7531\u603b\u5f00\u5173\u548c\u4e09\u4e2a\u9891\u9053\u7684\u91cd\u8981\u7a0b\u5ea6\u5f97\u51fa\u6bcf\u884c\u72b6\u6001\u548c\u603b\u4f53\u72b6\u6001\u3002\u91cd\u8981\u7a0b\u5ea6\u4e3a\u7a7a\u8868\u793a\u9891\u9053\u8fd8\u6ca1\u5efa,\u6309\u5efa\u7acb\u65f6\u7684\u7ea7\u522b\u7b97\u3002
         * \u300c\u9700\u8981\u4f60\u5904\u7406\u300d\u300c\u4efb\u52a1\u7ed3\u679c\u300d\u5e94\u5f53\u5f39\u51fa,\u4e0d\u662f\u300c\u4f1a\u5f39\u51fa\u300d\u5c31\u6807\u8b66\u544a(\u5df2\u5173\u95ed\u4e5f\u7b97);\u300c\u4efb\u52a1\u8fdb\u5ea6\u300d\u5b89\u9759\u6216\u5173\u95ed\u90fd\u4e0d\u5f71\u54cd\u4efb\u52a1,\u4e0d\u6807\u3002
         * \u603b\u5f00\u5173\u5173\u7740\u65f6\u4e09\u884c\u90fd\u662f\u300c\u5df2\u5173\u95ed\u300d\u3001\u4e0d\u6807\u8b66\u544a(\u95ee\u9898\u5728\u603b\u5f00\u5173)\u3002
         */
        fun of(appAllowed: Boolean, attention: Int?, result: Int?, progress: Int?): NotificationOverview {
            fun row(id: String, importance: Int?, shouldPopUp: Boolean): ChannelRow {
                val level = if (!appAllowed) ChannelLevel.Off else levelOf(importance ?: initialImportance(id))
                return ChannelRow(id, level, warn = appAllowed && shouldPopUp && level != ChannelLevel.HeadsUp)
            }
            val a = row(TaskService.CHANNEL_ATTENTION, attention, shouldPopUp = true)
            val r = row(TaskService.CHANNEL_RESULT, result, shouldPopUp = true)
            val p = row(TaskService.CHANNEL_PROGRESS, progress, shouldPopUp = false)
            val lowered = listOf(a, r, p).count { it.warn }
            val summary = when {
                !appAllowed -> NotificationSummary.AllOff
                lowered > 0 -> NotificationSummary.Lowered(lowered)
                else -> NotificationSummary.Normal
            }
            return NotificationOverview(appAllowed, a, r, p, summary)
        }

        fun levelOf(importance: Int): ChannelLevel = when {
            importance == NotificationManager.IMPORTANCE_NONE -> ChannelLevel.Off
            importance >= NotificationManager.IMPORTANCE_HIGH -> ChannelLevel.HeadsUp
            else -> ChannelLevel.Quiet
        }

        private fun initialImportance(id: String): Int =
            TaskService.CHANNEL_IMPORTANCE[id] ?: NotificationManager.IMPORTANCE_DEFAULT
    }
}
