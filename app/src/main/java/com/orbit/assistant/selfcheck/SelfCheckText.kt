package com.orbit.assistant.selfcheck

import java.util.Locale

/**
 * \u81ea\u68c0\u8ba4\u81ea\u68c0\u9875\u4e0a\u7684\u6587\u5b57\u65f6\u7528\u7684\u6bd4\u6cd5\u3002\u8bfb\u5c4f\u7ed9\u7684\u6587\u5b57\u4e0d\u4e00\u5b9a\u548c\u9875\u9762\u4e0a\u5199\u7684\u4e00\u5b57\u4e0d\u5dee:\u6309\u94ae\u9ed8\u8ba4\u4f1a\u88ab\u7cfb\u7edf\u4e3b\u9898\u663e\u793a\u6210\u5168\u5927\u5199,
 * \u8bfb\u5c4f\u8bfb\u5230\u7684\u5c31\u662f\u5927\u5199;\u7a7a\u767d\u4e5f\u53ef\u80fd\u591a\u4e00\u4e2a\u3001\u5c11\u4e00\u4e2a,\u6216\u8005\u6362\u6210\u4e0d\u65ad\u884c\u7a7a\u683c\u3002\u6240\u4ee5\u5148\u628a\u4e24\u8fb9\u90fd\u89c4\u6574\u4e00\u904d\u518d\u6bd4:
 * \u524d\u540e\u7a7a\u767d\u53bb\u6389\u3001\u4e2d\u95f4\u7684\u7a7a\u767d\u5e76\u6210\u4e00\u4e2a\u666e\u901a\u7a7a\u683c\u3001\u5927\u5c0f\u5199\u4e0d\u5206\u3002
 */
internal object SelfCheckText {
    private val SPACES = Regex("[\\s\\p{Z}]+")

    /**
     * \u628a\u4efb\u610f\u5341\u8fdb\u5236\u6570\u5b57\u53d8\u4f53\u7edf\u4e00\u6210 ASCII \u6570\u5b57:\u963f\u62c9\u4f2f-\u5370\u5ea6\u6570\u5b57(٠-٩)\u3001\u6269\u5c55\u963f\u62c9\u4f2f-\u5370\u5ea6\u6570\u5b57(۰-۹)\u3001\u5168\u89d2\u6570\u5b57\u7b49\u3002
     * \u8bfb\u5c4f\u7ed9\u7684\u6587\u5b57\u5728\u963f\u62c9\u4f2f\u8bed\u7b49\u8bed\u8a00\u91cc\u4f1a\u628a\u6570\u5b57\u6309\u672c\u5730\u5199\u6cd5\u62a5\u56de\u6765,\u800c\u9875\u9762\u6a21\u677f\u548c\u522b\u5904\u4ee3\u7801\u6309 ASCII \u6570\u5b57\u7b97,\u4e0d\u7edf\u4e00\u5c31\u8ba4\u4e0d\u4e0a\u3002
     */
    fun digitsToAscii(s: String): String = buildString(s.length) {
        for (c in s) {
            val d = Character.digit(c, 10)
            append(if (d >= 0) ('0' + d) else c)
        }
    }

    fun normalize(s: String): String = digitsToAscii(s).replace(SPACES, " ").trim().uppercase(Locale.ROOT).lowercase(Locale.ROOT)

    fun same(a: String, b: String): Boolean = normalize(a) == normalize(b)

    fun contains(text: String, part: String): Boolean = normalize(text).contains(normalize(part))

    /**
     * \u5e26\u4e00\u4e2a\u6570\u5b57\u7684\u6587\u5b57(\u300c\u70b9\u4e86 %d \u6b21\u300d\u300c\u8ba1\u65f6 %d\u300d\u300c\u7b2c %d \u884c\u300d)\u3002[template] \u662f\u628a\u6570\u5b57\u6362\u6210 [sentinel] \u540e\u7684\u6574\u53e5;
     * \u8ba4\u7684\u65f6\u5019\u6570\u5b57\u524d\u540e\u4e24\u6bb5\u7167\u4e0a\u9762\u7684\u6bd4\u6cd5\u6bd4,\u4e2d\u95f4\u53ea\u80fd\u662f\u6570\u5b57\u3002
     */
    class Numbered(template: String, sentinel: String) {
        private val parts = normalize(template).split(normalize(sentinel))

        fun matches(s: String): Boolean {
            if (parts.size != 2) return false
            val (head, tail) = parts
            val n = normalize(s)
            if (n.length <= head.length + tail.length || !n.startsWith(head) || !n.endsWith(tail)) return false
            return n.substring(head.length, n.length - tail.length).all(Char::isDigit)
        }
    }
}
