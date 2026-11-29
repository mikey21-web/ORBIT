package com.orbit.assistant.voice.ui

import android.content.Context
import android.content.res.Configuration
import com.orbit.assistant.R
import com.orbit.assistant.i18n.AppLanguage
import com.orbit.assistant.i18n.tr
import java.util.Locale

/** \u754c\u9762\u6709\u8fd9\u79cd\u8bed\u8a00\u7684\u7ffb\u8bd1:\u8bd5\u542c\u53e5\u5b50\u80fd\u7528\u97f3\u8272\u81ea\u5df1\u7684\u8bed\u8a00\u8bf4\u3002 */
internal fun hasUiTranslation(locale: Locale): Boolean {
    val code = AppLanguage.modernCode(locale.language)
    return code.isNotEmpty() && AppLanguage.entries.any { it.language == code }
}

/**
 * \u8bd5\u542c/\u6d4b\u8bd5\u7528\u7684\u4e00\u53e5\u8bdd,\u6765\u81ea\u5b57\u7b26\u4e32\u8d44\u6e90 voice_try_sample\u3002\u97f3\u8272\u5e26\u8bed\u8a00\u3001\u4e14\u754c\u9762\u6709\u8fd9\u79cd\u8bed\u8a00\u7684\u7ffb\u8bd1\u65f6\u7528\u90a3\u79cd\u8bed\u8a00,
 * \u5426\u5219(\u6ca1\u7ed9\u8bed\u8a00\u3001\u754c\u9762\u6ca1\u6709\u8fd9\u79cd\u8bed\u8a00)\u7528\u5f53\u524d\u754c\u9762\u8bed\u8a00,\u4e0d\u4e3a\u4efb\u4f55\u8bed\u8a00\u5728\u4ee3\u7801\u91cc\u5199\u6b7b\u53e5\u5b50\u3002
 */
internal fun voiceSample(context: Context, voiceLocale: Locale? = null): String {
    val locale = voiceLocale?.takeIf(::hasUiTranslation) ?: return tr(R.string.voice_try_sample)
    val config = Configuration(context.resources.configuration).apply { setLocale(locale) }
    return context.createConfigurationContext(config).getString(R.string.voice_try_sample)
}
