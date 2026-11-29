package com.orbit.assistant.core.learn.memory

import java.text.Normalizer


internal object NumberText {
    private val CN_DIGIT = mapOf('\u96F6' to '0', '\u3007' to '0', '\u4E00' to '1', '\u4E8C' to '2', '\u4E09' to '3', '\u56DB' to '4',
        '\u4E94' to '5', '\u516D' to '6', '\u4E03' to '7', '\u516B' to '8', '\u4E5D' to '9')
    val CN_RUN = Regex("[\u96F6\u3007\u4E00\u4E8C\u4E09\u56DB\u4E94\u516D\u4E03\u516B\u4E5D\u5341\u767E\u5343]{3,}")
    private val SEPARATED = Regex("\\d(?:[\\s\\-.,]*\\d)+")
    private const val MIN_SEPARATED = 3

    fun collapse(s: String): String {
        val t = CN_RUN.replace(asciiDigits(Normalizer.normalize(s, Normalizer.Form.NFKC))) { m ->
            m.value.mapNotNull { CN_DIGIT[it] }.joinToString("").ifEmpty { m.value }
        }
        return SEPARATED.replace(t) { m ->
            val digits = m.value.filter(Char::isDigit)
            if (digits.length >= MIN_SEPARATED) digits else m.value
        }
    }

    
    private fun asciiDigits(s: String): String = buildString(s.length) {
        for (c in s) {
            append(if (Character.getType(c) == Character.DECIMAL_DIGIT_NUMBER.toInt()) '0' + Character.digit(c, 10) else c)
        }
    }
}
