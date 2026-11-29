package com.orbit.assistant

import android.app.LocaleManager
import android.os.Build
import android.os.LocaleList
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.i18n.AppLanguage
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

/**
 * \u771f\u673a\u6d4b\u8bd5\u91cc\u628a Orbit \u7684\u754c\u9762\u56fa\u5b9a\u6210\u7b80\u4f53\u4e2d\u6587(\u65ad\u8a00\u5199\u7684\u662f\u7b80\u4f53\u4e2d\u6587):\u5b89\u5353 13 \u8d77\u7ecf\u7cfb\u7edf\u7684\u300c\u5e94\u7528\u8bed\u8a00\u300d\u4e34\u65f6\u6362\u6210\u7b80\u4f53\u4e2d\u6587,\u6d4b\u5b8c\u6362\u56de;
 * \u8981\u653e\u5728\u6700\u5916\u5c42(`@get:Rule(order = Int.MIN_VALUE)`),\u5728\u754c\u9762\u8d77\u6765\u4e4b\u524d\u6362\u597d\u3002
 * \u5b89\u5353 12 \u53ca\u4ee5\u524d\u6ca1\u6709\u5355\u4e2a App \u7684\u8bed\u8a00,\u6d4b\u8bd5\u754c\u9762\u8ddf\u7740\u7cfb\u7edf:\u8bf7\u5728\u7b80\u4f53\u4e2d\u6587\u7cfb\u7edf\u4e0a\u8dd1\u3002
 */
class ChineseUi : TestRule {
    override fun apply(base: Statement, description: Description): Statement = object : Statement() {
        override fun evaluate() {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return base.evaluate()
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val simplified = { context.resources.getString(R.string.ui_locale) == AppLanguage.SimplifiedChinese.tag }
            if (simplified()) return base.evaluate()
            val lm = context.getSystemService(LocaleManager::class.java)
            val before = lm.applicationLocales
            lm.applicationLocales = LocaleList.forLanguageTags(AppLanguage.SimplifiedChinese.tag)
            waitFor(simplified)
            try {
                base.evaluate()
            } finally {
                lm.applicationLocales = before
            }
        }
    }

    private fun waitFor(ok: () -> Boolean) {
        val until = SystemClock.uptimeMillis() + 5_000
        while (!ok() && SystemClock.uptimeMillis() < until) SystemClock.sleep(50)
    }
}
