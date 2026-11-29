package com.orbit.assistant.settings.ui.models

import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.i18n.trPlural

/**
 * \u6a21\u578b\u8bbe\u7f6e\u91cc\u5bc6\u94a5\u6c60\u7684\u6587\u5b57\u4e2d,\u6309 Key \u6570\u91cf\u9009\u8bf4\u6cd5\u7684\u51e0\u5904(\u7eaf\u51fd\u6570,\u4fbf\u4e8e\u6d4b\u8bd5)\u3002
 * \u53ea\u5199\u4e00\u6b21\u7684\u9759\u6001\u6587\u6848\u5728\u754c\u9762\u4e0a\u76f4\u63a5\u7528 stringResource\u3002
 */
object KeyPoolCopy {
    /** \u300cN keys\u300d;\u5e26\u6570\u91cf\u7684\u5176\u4ed6\u8bf4\u6cd5\u90fd\u5f15\u7528\u5b83,\u5404\u8bed\u8a00\u6309\u81ea\u5df1\u7684\u590d\u6570\u89c4\u5219\u53d8\u5316\u3002 */
    fun keys(count: Int): String = trPlural(R.plurals.model_keys_count, count)

    /** \u670d\u52a1\u5546\u8be6\u60c5\u91cc\u5bc6\u94a5\u533a\u7684\u6807\u9898:\u6ca1\u914d Key\u3001\u4e00\u628a\u3001\u591a\u628a\u5404\u4e00\u79cd\u3002 */
    fun sectionTitle(count: Int): String = when (count) {
        0 -> tr(R.string.model_keys_title)
        1 -> tr(R.string.model_keys_pool_one)
        else -> tr(R.string.model_keys_pool_many, keys(count))
    }

    /** \u5bc6\u94a5\u533a\u4e0b\u9762\u7684\u811a\u6ce8:\u4e00\u628a Key \u65f6\u529d\u518d\u6dfb,\u591a\u628a\u65f6\u8bf4\u660e\u8f6e\u6362\u89c4\u5219;\u6ca1\u914d Key \u65f6\u6ca1\u6709\u3002 */
    fun footerNote(count: Int): String? = when {
        count > 1 -> tr(R.string.model_keys_rotate_note)
        count == 1 -> tr(R.string.model_keys_add_more_note)
        else -> null
    }

    /** \u6dfb\u52a0 Key \u5f39\u7a97\u91cc\u7c98\u8d34\u4e86\u591a\u628a Key \u65f6\u7684\u53cd\u9988\u3002 */
    fun detectedAdd(count: Int): String = tr(R.string.model_keys_detected_add, keys(count))

    /** \u66f4\u6362 Key \u5f39\u7a97\u91cc\u7c98\u8d34\u4e86\u591a\u628a Key \u65f6\u7684\u53cd\u9988\u3002 */
    fun detectedChange(count: Int): String = trPlural(R.plurals.model_keys_detected_change, count)

    /** \u63a5\u5165\u5411\u5bfc\u586b Key \u5904\u7c98\u8d34\u4e86\u591a\u628a Key \u65f6\u7684\u53cd\u9988\u3002 */
    fun detectedSetup(count: Int): String = tr(R.string.model_keys_detected_setup, keys(count))

    /** \u6dfb\u52a0 Key \u5f39\u7a97\u7684\u786e\u8ba4\u6309\u94ae:\u591a\u628a\u65f6\u5199\u660e\u628a\u6570,\u4e00\u628a\u65f6\u5c31\u662f\u300c\u4fdd\u5b58\u300d\u3002 */
    fun addConfirm(count: Int, save: String): String =
        if (count > 1) trPlural(R.plurals.model_key_add_count, count) else save

    /** \u670d\u52a1\u5546\u5217\u8868\u91cc\u4e00\u884c\u7684\u526f\u6807\u9898:\u6c60\u91cc\u6709\u591a\u628a Key \u65f6\u5728 [line] \u540e\u9762\u5e26\u4e0a\u5bc6\u94a5\u6c60\u8bf4\u660e,\u6700\u591a\u4e00\u628a\u65f6\u5c31\u662f [line]\u3002 */
    fun providerLine(line: String, count: Int): String =
        if (count > 1) tr(R.string.model_provider_line_pool, line, keys(count)) else line

    /**
     * \u670d\u52a1\u5546\u5165\u53e3\u7684\u526f\u6807\u9898:\u6ca1\u8fde\u670d\u52a1\u5546\u3001\u6c60\u91cc\u6709\u591a\u628a Key\u3001\u53ea\u6709\u670d\u52a1\u5546\u6570\u4e09\u79cd\u3002
     * \u670d\u52a1\u5546\u6570\u91cf\u6309\u5f53\u524d\u8bed\u8a00\u7684\u590d\u6570\u89c4\u5219\u8bf4,\u53ea\u6709\u4e00\u5bb6\u4f46\u6c60\u91cc\u6709\u591a\u628a\u65f6\u4e0d\u518d\u5199\u6210\u300c1 providers\u300d\u3002
     */
    fun providersSubtitle(providers: Int, keysInPool: Int): String {
        if (providers == 0) return tr(R.string.model_providers_none)
        val count = trPlural(R.plurals.models_providers_count, providers)
        return if (keysInPool > 1) tr(R.string.model_providers_keys_in_pool, count, keys(keysInPool)) else count
    }
}
