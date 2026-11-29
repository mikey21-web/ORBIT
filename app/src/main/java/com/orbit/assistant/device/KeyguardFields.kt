package com.orbit.assistant.device

import com.orbit.assistant.core.device.CredentialKind

/**
 * \u901a\u7528\u89c4\u5219:\u53ea\u8ba4 SystemUI \u91cc\u5e26\u5bc6\u7801\u6807\u5fd7\u7684\u8f93\u5165\u6846;\u7f16\u8f91\u6846\u6309\u8f93\u5165\u7c7b\u578b\u533a\u5206 PIN(\u6570\u5b57)\u548c\u5bc6\u7801(\u975e\u6570\u5b57)\u3002
 * \u5b89\u5353\u539f\u7248\u9501\u5c4f\u7684 PIN \u6846\u662f\u81ea\u5df1\u753b\u7684(`pinEntry` / `PasswordTextView`),\u4e0d\u58f0\u660e editable,\u53ea\u6309\u539f\u7248\u7684\u8fd9\u7ec4\u540d\u5b57\u653e\u884c\u3002
 * \u7f16\u8f91\u6846\u6ca1\u58f0\u660e\u8f93\u5165\u7c7b\u578b(TYPE_NULL,\u952e\u76d8\u7531\u9875\u9762\u81ea\u5df1\u753b)\u65f6\u770b\u540c\u4e00\u7a97\u53e3\u91cc\u6709\u6ca1\u6709 0–9 \u9f50\u5168\u7684\u6570\u5b57\u952e:\u6709\u5c31\u662f PIN \u9875,\u6ca1\u6709\u6309\u5bc6\u7801\u9875\u7b97\u3002
 * \u5176\u4f59\u4e0d\u53ef\u7f16\u8f91\u7684\u63a7\u4ef6\u3001SIM PIN \u4e00\u5f8b\u4e0d\u8ba4,\u8ba4\u4e0d\u51c6\u5c31\u4e0d\u8f93\u5165\u3002
 */
internal object KeyguardFields {
    fun matches(kind: CredentialKind, id: String, className: String, password: Boolean, editable: Boolean, numeric: Boolean,
        untyped: Boolean = false, digitPad: Boolean = false): Boolean {
        if (!password || !id.startsWith("com.android.systemui:id/") || "sim" in id.lowercase()) return false
        val pinView = id == "com.android.systemui:id/pinEntry" &&
            (className == "com.android.keyguard.PasswordTextView" || untyped && digitPad)
        val pinField = numeric || untyped && digitPad
        return when (kind) {
            CredentialKind.Pin -> pinView || editable && pinField
            CredentialKind.Password -> editable && !pinField
        }
    }

    /** \u63a7\u4ef6\u7684\u6587\u5b57\u6216\u63cf\u8ff0\u662f\u4e00\u4f4d\u6570\u5b57(\u53ef\u5e26\u5b57\u6bcd\u6ce8\u97f3,\u5982\u300c2 ABC\u300d)\u65f6\u8fd4\u56de\u8fd9\u4f4d\u6570\u5b57,\u7528\u6765\u8ba4\u6570\u5b57\u952e\u76d8\u7684\u952e\u3002 */
    fun digitKey(text: String?, description: String?): Char? =
        listOfNotNull(text, description).firstNotNullOfOrNull { s ->
            s.trim().takeIf { it.isNotEmpty() && it[0] in '0'..'9' && (it.length == 1 || !it[1].isLetterOrDigit()) }?.get(0)
        }

    /** 0–9 \u90fd\u6709\u952e\u624d\u7b97\u6570\u5b57\u952e\u76d8\u3002 */
    fun isDigitPad(keys: Set<Char>): Boolean = ('0'..'9').all { it in keys }
}
