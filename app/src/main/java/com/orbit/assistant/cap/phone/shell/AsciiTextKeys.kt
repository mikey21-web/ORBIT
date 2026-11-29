package com.orbit.assistant.cap.phone.shell

/** \u540c\u6b65\u952e\u76d8\u6ce8\u5165\u7684\u7ed3\u679c\u548c ASCII \u8303\u56f4;\u63a7\u5236\u5b57\u7b26\u53ef\u80fd\u89e6\u53d1\u7f16\u8f91\u5668\u7684\u5176\u4ed6\u52a8\u4f5c,\u4e0d\u4f5c\u4e3a\u6587\u5b57\u8f93\u5165\u3002 */
internal object AsciiTextKeys {
    const val NOT_SENT = 0
    const val DISPATCHED = 1
    const val UNCONFIRMED = 2

    fun supports(text: String): Boolean = text.length in 1..256 && text.all { it in ' '..'~' }
}
