package com.orbit.assistant.core.export

import com.orbit.assistant.core.run.record.Redactor

/**
 * \u5bfc\u51fa\u524d\u8131\u654f\u3002\u5bc6\u94a5\u6837\u5f0f\u6c38\u8fdc\u6309\u8fd0\u884c\u8bb0\u5f55\u90a3\u5957\u89c4\u5219\u5904\u7406([Redactor.text]);
 * \u624b\u673a\u53f7\u3001\u90ae\u7bb1\u3001\u79c1\u6709\u8def\u5f84\u53ea\u5728\u7528\u6237\u9009 [RedactionLevel.SecretsAndPii] \u65f6\u5904\u7406,\u907f\u514d\u9ed8\u8ba4\u8bef\u4f24\u6b63\u6587\u3002
 */
object ExportRedactor {
    private const val MASK = "***"

    private val EMAIL = Regex("""\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}\b""")
    private val PHONE_CN = Regex("""(?<!\d)1[3-9]\d{9}(?!\d)""")
    private val PHONE_INTL = Regex("""\+\d[\d ()-]{7,}\d""")
    private val PRIVATE_PATH = Regex("""(?<![\w])(?:/data/user/\d+/|/storage/emulated/\d+/|/sdcard/)[^\s"'<>]+""")

    fun apply(text: String, level: RedactionLevel): String {
        var out = Redactor.text(text)
        if (level == RedactionLevel.SecretsAndPii) {
            out = EMAIL.replace(out, MASK)
            out = PHONE_CN.replace(out, MASK)
            out = PHONE_INTL.replace(out, MASK)
            out = PRIVATE_PATH.replace(out, MASK)
        }
        return out
    }
}
