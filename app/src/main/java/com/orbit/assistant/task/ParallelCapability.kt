package com.orbit.assistant.task

import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr

/** \u6b64\u523b\u6700\u591a\u80fd\u540c\u65f6\u8dd1\u51e0\u4e2a\u4efb\u52a1;[reason] \u8bf4\u660e\u4e3a\u4ec0\u4e48\u53ea\u80fd\u4e00\u4e2a(\u8bbe\u7f6e\u9875\u663e\u793a),\u6ca1\u6709\u9650\u5236\u65f6\u4e3a\u7a7a\u3002 */
data class ParallelLimit(val max: Int, val reason: String?)

/**
 * \u6309\u8bbe\u5907\u80fd\u529b\u51b3\u5b9a\u5e76\u884c\u51e0\u4e2a\u4efb\u52a1:\u6bcf\u5757\u865a\u62df\u5c4f\u8981\u6709\u72ec\u7acb\u7126\u70b9(\u5b89\u5353 14+);\u4f4e\u5185\u5b58\u8bbe\u5907\u4e0d\u5e76\u884c;
 * \u7b2c\u4e8c\u5757\u5c4f\u8fd9\u6b21\u8fd0\u884c\u91cc\u5efa\u5931\u8d25\u8fc7\u5c31\u4e0d\u518d\u5c1d\u8bd5;\u5176\u4f59\u6309\u7528\u6237\u8bbe\u5b9a\u7684\u4e0a\u9650,\u9650\u5b9a\u5728 1–3\u3002
 */
object ParallelCapability {
    const val MIN_SDK = 34
    const val DEFAULT_MAX = 2
    private const val MAX = 3
    val SECOND_DISPLAY_FAILED: String get() = tr(R.string.parallel_second_display_failed)

    fun detect(sdk: Int, lowRam: Boolean, userMax: Int, secondDisplayFailed: Boolean): ParallelLimit = when {
        sdk < MIN_SDK -> ParallelLimit(1, tr(R.string.parallel_needs_14))
        lowRam -> ParallelLimit(1, tr(R.string.parallel_low_ram))
        secondDisplayFailed -> ParallelLimit(1, SECOND_DISPLAY_FAILED)
        else -> ParallelLimit(userMax.coerceIn(1, MAX), null)
    }
}
