package com.orbit.assistant.chat.ui

import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.i18n.uiLocale
import com.orbit.assistant.core.model.usage.DeepSeekCost
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Currency
import com.orbit.assistant.settings.ui.UsageCopy

/** \u5bf9\u8bdd\u9875\u4e0a\u7684 token \u7528\u91cf:\u6bcf\u8f6e\u7ed3\u675f\u90a3\u4e00\u884c\u663e\u793a\u8fd9\u4e00\u8f6e\u7684\u7528\u91cf\u3002 */
object ChatTokensCopy {
    /** \u300c1.2 \u4e07 Token\u300d,\u5199\u6cd5\u548c Token \u7528\u91cf\u9875\u540c\u4e00\u4e2a\u3002 */
    fun amount(n: Long): String = "${UsageCopy.tokens(n)} ${UsageCopy.UNIT}"

    fun cost(estimate: DeepSeekCost): String {
        val min = estimate.minCny?.toBigDecimalOrNull() ?: return tr(R.string.chat_task_cost_unavailable)
        val max = estimate.maxCny?.toBigDecimalOrNull() ?: return tr(R.string.chat_task_cost_unavailable)
        val formatter = NumberFormat.getCurrencyInstance(uiLocale()).apply {
            currency = Currency.getInstance("CNY")
            minimumFractionDigits = 2
            maximumFractionDigits = 2
            roundingMode = RoundingMode.HALF_UP
        }
        val lower = formatter.format(min)
        val upper = formatter.format(max)
        val amount = if (lower == upper) lower else "$lower–$upper"
        val result = tr(R.string.chat_task_cost_estimate, amount)
        return if (estimate.partial) tr(R.string.chat_task_cost_partial, result) else result
    }
}
