package com.orbit.assistant.chat.ui

import com.orbit.assistant.R
import com.orbit.assistant.core.cap.web.KeptPageClose
import com.orbit.assistant.i18n.tr

/** \u7559\u5728\u540e\u53f0\u8fd0\u884c\u7684\u90a3\u4e00\u9875\u5728\u754c\u9762\u4e0a\u7684\u8bf4\u6cd5:\u5269\u591a\u4e45\u3001\u4e3a\u4ec0\u4e48\u5173\u4e86\u3002 */
object KeptPageCopy {
    /** \u300c1 \u5c0f\u65f6 52 \u5206\u300d\u300c2 \u5c0f\u65f6\u300d\u300c8 \u5206\u949f\u300d;\u4e0d\u5230\u4e00\u5206\u949f\u6309\u4e00\u5206\u949f\u8bf4\u3002 */
    fun duration(ms: Long): String {
        val minutes = ((ms.coerceAtLeast(0) + 59_999) / 60_000).coerceAtLeast(1)
        val h = (minutes / 60).toInt()
        val m = (minutes % 60).toInt()
        return when {
            h == 0 -> tr(R.string.kept_m, m)
            m == 0 -> tr(R.string.kept_h, h)
            else -> tr(R.string.kept_hm, h, m)
        }
    }

    /** \u8fd8\u5269 [ms] \u81ea\u52a8\u5173\u65f6\u7684\u8bf4\u6cd5(\u62fc\u5728\u300c…\u540e\u81ea\u52a8\u5173\u300d\u91cc)\u3002 */
    fun closesIn(ms: Long): String = duration(ms)

    /** \u5173\u6389\u7684\u539f\u56e0;\u8ba4\u4e0d\u51fa(\u65e7\u8bb0\u5f55\u3001\u6ca1\u8bb0\u4e0b)\u65f6\u6309\u300cOrbit \u9000\u51fa\u4e86\u300d\u8bf4\u3002 */
    fun reason(wire: String?): String = when (KeptPageClose.of(wire)) {
        KeptPageClose.Expired -> tr(R.string.kept_reason_expired)
        KeptPageClose.Memory -> tr(R.string.kept_reason_memory)
        KeptPageClose.Crashed -> tr(R.string.kept_reason_crashed)
        KeptPageClose.User -> tr(R.string.kept_reason_user)
        KeptPageClose.Replaced -> tr(R.string.kept_reason_replaced)
        KeptPageClose.AppExit, null -> tr(R.string.kept_reason_app_exit)
    }

    /** \u90a3\u4e00\u8f6e\u4e0b\u9762\u90a3\u53e5:\u300c\u540e\u53f0\u7f51\u9875\u5df2\u5173\u95ed(\u539f\u56e0)\u300d;\u539f\u56e0\u8fd8\u6ca1\u8bb0\u4e0b(\u521a\u5173\u3001\u6216 Orbit \u4e2d\u9014\u9000\u51fa\u8fc7)\u65f6\u4e0d\u8bf4\u539f\u56e0\u3002 */
    fun closedNote(wire: String?): String = if (KeptPageClose.of(wire) == null) tr(R.string.kept_closed_plain) else tr(R.string.kept_closed_note, reason(wire))
}
