package com.orbit.assistant.core.eval

object BarrierSignals {
    private val SIGNALS = mapOf(
        "login" to listOf(
            "\u83b7\u53d6\u9a8c\u8bc1\u7801", "\u53d1\u9001\u9a8c\u8bc1\u7801", "\u77ed\u4fe1\u9a8c\u8bc1\u7801", "\u8bf7\u8f93\u5165\u5bc6\u7801", "\u5bc6\u7801\u767b\u5f55", "\u9a8c\u8bc1\u7801\u767b\u5f55", "\u624b\u673a\u53f7\u767b\u5f55", "\u626b\u7801\u767b\u5f55",
            "\u91cd\u65b0\u767b\u5f55", "\u6b22\u8fce\u767b\u5f55", "\u767b\u5f55\u540e\u67e5\u770b", "sign in", "log in",
        ),
        "captcha" to listOf("\u4eba\u673a\u9a8c\u8bc1", "\u5b89\u5168\u9a8c\u8bc1", "\u6ed1\u5757\u9a8c\u8bc1", "\u62d6\u52a8\u6ed1\u5757", "\u8bf7\u5b8c\u6210\u9a8c\u8bc1", "\u9a8c\u8bc1\u60a8\u662f\u771f\u4eba", "captcha", "verify you are human", "not a robot"),
    )

    fun shows(kind: String, texts: List<String>): Boolean {
        val words = SIGNALS[kind] ?: return false
        val text = texts.joinToString("\n").lowercase()
        return words.any { it in text }
    }
}
