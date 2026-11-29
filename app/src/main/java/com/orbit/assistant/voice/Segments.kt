package com.orbit.assistant.voice

/**
 * \u6309\u4f4f\u671f\u95f4\u8bc6\u522b\u670d\u52a1\u81ea\u5df1\u7ed3\u675f\u4e00\u6bb5\u540e\u91cd\u5f00,\u628a\u5404\u6bb5\u62fc\u8d77\u6765\u3002
 * \u4e2d\u65e5\u6587\u6bb5\u4e4b\u95f4\u76f4\u63a5\u76f8\u8fde,\u5176\u4ed6\u6587\u5b57(\u82f1\u6587\u7b49)\u6bb5\u4e4b\u95f4\u52a0\u4e00\u4e2a\u7a7a\u683c\u3002\u7eaf\u903b\u8f91,\u4e0d\u78b0\u7cfb\u7edf\u3002
 */
class Segments {
    private var done = ""
    private var pending = ""

    /** \u5f53\u524d\u8fd9\u4e00\u6bb5\u7684\u4e2d\u95f4\u7ed3\u679c;\u8fd4\u56de\u5230\u6b64\u523b\u7684\u5168\u6587\u3002 */
    fun partial(text: String): String {
        pending = text.trim()
        return full()
    }

    /** \u5f53\u524d\u8fd9\u4e00\u6bb5\u8bc6\u522b\u5b8c\u4e86,[text] \u662f\u8fd9\u4e00\u6bb5\u7684\u6700\u7ec8\u6587\u5b57\u3002 */
    fun segmentDone(text: String) {
        done = join(done, text.trim())
        pending = ""
    }

    /** \u5df2\u5b8c\u6210\u7684\u5404\u6bb5\u52a0\u4e0a\u8fd8\u6ca1\u5b8c\u6210\u90a3\u6bb5\u7684\u4e2d\u95f4\u7ed3\u679c;\u677e\u5f00\u540e\u7b49\u4e0d\u5230\u6700\u7ec8\u7ed3\u679c\u65f6\u5c31\u7528\u5b83\u3002 */
    fun full(): String = join(done, pending).trim()

    companion object {
        /** \u672b\u5c3e\u8fd9\u4e48\u591a\u4e2a\u5b57(\u6309\u7801\u70b9)\u8fd8\u53ef\u80fd\u88ab\u8bc6\u522b\u670d\u52a1\u6539\u6389,\u754c\u9762\u4e0a\u753b\u5f97\u6de1\u4e00\u4e9b\u3002 */
        private const val TAIL = 4

        fun split(full: String): SpeechEvent.Partial {
            val n = full.codePointCount(0, full.length)
            if (n <= TAIL) return SpeechEvent.Partial("", full)
            val cut = full.offsetByCodePoints(0, n - TAIL)
            return SpeechEvent.Partial(full.substring(0, cut), full.substring(cut))
        }

        private fun join(a: String, b: String): String = when {
            a.isEmpty() -> b
            b.isEmpty() -> a
            noSpace(a.codePointBefore(a.length)) || noSpace(b.codePointAt(0)) || b.codePointAt(0).toChar() in ATTACHED -> a + b
            else -> "$a $b"
        }

        /** \u7d27\u8ddf\u524d\u6587\u3001\u524d\u9762\u4e0d\u52a0\u7a7a\u683c\u7684\u6807\u70b9\u3002 */
        private const val ATTACHED = ",.!?;:)"

        /** \u672c\u8eab\u662f\u7a7a\u767d,\u6216\u5c5e\u4e8e\u4e0d\u7528\u7a7a\u683c\u5206\u8bcd\u7684\u6587\u5b57(\u6c49\u5b57\u3001\u5047\u540d\u53ca\u5176\u5168\u89d2\u6807\u70b9)\u3002 */
        private fun noSpace(cp: Int): Boolean {
            if (Character.isWhitespace(cp)) return true
            when (Character.UnicodeScript.of(cp)) {
                Character.UnicodeScript.HAN, Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA -> return true
                else -> {}
            }
            val block = Character.UnicodeBlock.of(cp)
            return block == Character.UnicodeBlock.CJK_SYMBOLS_AND_PUNCTUATION ||
                block == Character.UnicodeBlock.HALFWIDTH_AND_FULLWIDTH_FORMS
        }
    }
}
