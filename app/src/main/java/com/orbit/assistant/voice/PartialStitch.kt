package com.orbit.assistant.voice

import kotlin.math.abs
import kotlin.math.floor

/**
 * \u4e00\u6bb5\u8bdd\u8bf4\u5f97\u957f\u3001\u8bc6\u522b\u670d\u52a1\u53ea\u89e3\u6700\u8fd1\u4e00\u622a(\u89e3\u7801\u7a97\u53e3)\u65f6,\u628a\u4e00\u4efd\u4efd\u4e2d\u95f4\u7ed3\u679c\u63a5\u6210\u5230\u6b64\u523b\u7684\u5168\u6587\u3002\u7eaf\u903b\u8f91\u3002
 *
 * [carried] \u662f\u5df2\u7ecf\u7559\u4f4f\u7684\u5b57,[tail] \u662f\u8fd8\u5728\u53d8\u7684\u90a3\u622a,\u754c\u9762\u4e0a\u4e24\u622a\u76f4\u63a5\u76f8\u8fde\u3002\u7a97\u53e3\u5f80\u540e\u632a\u4e86\u4e00\u4efd\u65b0\u7ed3\u679c\u8fdb\u6765\u65f6:
 * 1. \u5148\u627e\u65b0\u7ed3\u679c\u7684\u5f00\u5934\u843d\u5728\u5df2\u663e\u793a\u7684\u5b57\u91cc\u7684\u54ea\u4e2a\u4f4d\u7f6e:\u53ea\u6bd4\u5b57\u6bcd\u548c\u6570\u5b57(\u6807\u70b9\u3001\u7a7a\u683c\u3001\u5927\u5c0f\u5199\u4e0d\u7b97),
 *    \u62ff\u65b0\u7ed3\u679c\u5f00\u5934 [LOOK] \u4e2a\u5b57\u9010\u4e2a\u4f4d\u7f6e\u5bf9,\u5bf9\u4e0a\u6700\u591a\u7684\u90a3\u4e2a\u4f4d\u7f6e\u7b97\u6570(\u5141\u8bb8\u4e2a\u522b\u5b57\u88ab\u6539\u5199),\u4e00\u6837\u591a\u65f6\u53d6\u79bb\u6309\u65f6\u95f4\u4f30\u7684\u4f4d\u7f6e\u6700\u8fd1\u7684;
 *    \u5bf9\u4e0a\u7684\u4e0d\u5230\u4e00\u534a\u3001\u6216\u5c11\u4e8e 3 \u4e2a,\u5f53\u6ca1\u627e\u5230,\u9000\u56de\u6309\u65f6\u95f4\u6bd4\u4f8b\u4f30\u3002
 * 2. \u91cd\u53e0\u7684\u90a3\u622a\u91cc,\u5f00\u5934 [HOLD] \u4e2a\u5b57\u6cbf\u7528\u5df2\u663e\u793a\u7684:\u65b0\u7ed3\u679c\u7684\u5f00\u5934\u662f\u7a97\u53e3\u7684\u6700\u524d\u9762,\u524d\u6587\u88ab\u622a\u6389\u4e86,\u6700\u5bb9\u6613\u89e3\u9519\u3001\u89e3\u91cd;
 *    \u540c\u4e00\u622a\u5b57\u5728\u4e0a\u4e00\u4efd\u91cc\u524d\u9762\u8fd8\u6709\u4e0a\u6587,\u66f4\u53ef\u4fe1\u3002\u5f80\u540e\u627e\u5230\u4e24\u4efd\u8fde\u7740 [RUN] \u4e2a\u5b57\u4e00\u6837\u7684\u5730\u65b9\u624d\u6362\u6210\u65b0\u7ed3\u679c
 *    (\u4e24\u4efd\u53ef\u4ee5\u9519\u5f00 [SLACK] \u4e2a\u5b57;\u4e0d\u5728\u82f1\u6587\u5355\u8bcd\u6216\u6570\u5b57\u4e2d\u95f4\u6362)\u3002[REACH] \u4e2a\u5b57\u4e4b\u5185\u627e\u4e0d\u5230\u4e00\u6837\u7684,\u5c31\u4ece\u7a97\u53e3\u5f00\u5934\u6574\u4efd\u6362\u6210\u65b0\u7ed3\u679c\u3002
 *
 * \u53ea\u7528\u4e8e\u6309\u7740\u65f6\u7684\u9884\u89c8;\u6700\u7ec8\u6587\u5b57\u4e0d\u7ecf\u8fc7\u8fd9\u91cc\u3002
 */
internal class PartialStitch {
    /** \u5df2\u7ecf\u7559\u4f4f\u7684\u5b57:\u5e73\u65f6\u53ea\u5f80\u540e\u52a0;\u65b0\u7ed3\u679c\u548c\u5df2\u663e\u793a\u7684\u5bf9\u4e0d\u4e0a\u3001\u6216\u91cd\u53e0\u91cc\u627e\u4e0d\u5230\u4e00\u6837\u7684\u5730\u65b9\u65f6,\u9000\u56de\u5230\u7a97\u53e3\u5f00\u5934\u4e3a\u6b62\u3002 */
    var carried = ""
        private set

    /** \u8fd8\u5728\u53d8\u7684\u90a3\u622a\u3002 */
    var tail = ""
        private set

    /** \u4e0a\u4e00\u4efd\u7ed3\u679c\u7684\u7a97\u53e3\u5f00\u5934\u843d\u5728 [carried] + [tail] \u91cc\u7684\u4f4d\u7f6e\u3002 */
    private var anchor = 0
    private var lastStart = 0L
    private var lastDuration = 0L
    private var seen = false

    /** \u6362\u4e86\u4e00\u6bb5\u8bdd(\u4e0a\u4e00\u6bb5\u5df2\u7ecf\u6574\u6bb5\u5b9a\u4e0b):\u4ece\u5934\u6765,\u4e0d\u548c\u4e0a\u4e00\u6bb5\u5bf9\u9f50\u3002 */
    fun reset() {
        carried = ""; tail = ""; anchor = 0; lastStart = 0; lastDuration = 0; seen = false
    }

    /** \u4e00\u4efd\u4e2d\u95f4\u7ed3\u679c [partial],\u5b83\u7684\u7a97\u53e3\u4ece [startMs] \u5230 [durationMs](\u7f3a\u4e86\u5c31\u6cbf\u7528\u4e0a\u4e00\u4efd\u7684);\u7a7a\u7684\u4e0d\u7b97\u3002 */
    fun feed(partial: String, startMs: Long?, durationMs: Long?) {
        if (partial.isEmpty()) return
        val start = startMs ?: lastStart
        if (seen && (start > lastStart || carried.isNotEmpty())) merge(partial, start)
        else { tail = partial; anchor = carried.length }
        seen = true
        lastStart = start
        lastDuration = durationMs ?: lastDuration
    }

    private fun merge(next: String, start: Long) {
        val shown = carried + tail
        val old = letters(shown)
        val new = letters(next)
        val from = old.indexOfFirst { it.index >= anchor }.let { if (it < 0) old.size else it }
        val span = lastDuration - lastStart
        val estimate = if (span > 0) from + (old.size - from) * ((start - lastStart).toDouble() / span) else from.toDouble()

        var at = -1
        var atScore = 0
        var atDistance = 0.0
        val look = minOf(LOOK, new.size)
        for (k in from until old.size) {
            val n = minOf(look, old.size - k)
            if (n < 2) break
            var score = 0
            for (i in 0 until n) if (old[k + i].char == new[i].char) score++
            if (score < minOf(3, n) || 2 * score < n) continue
            val distance = abs(k - estimate)
            if (at < 0 || score > atScore || (score == atScore && distance < atDistance)) { at = k; atScore = score; atDistance = distance }
        }
        if (at < 0) {
            // \u5bf9\u4e0d\u4e0a:\u6309\u65f6\u95f4\u6bd4\u4f8b\u4f30\u7a97\u53e3\u5f00\u5934
            val k = floor(estimate + 0.5).toInt().coerceIn(from, old.size)
            val cut = if (k < old.size) old[k].index else shown.length
            carried = shown.substring(0, cut); tail = next; anchor = cut
            return
        }
        val cut = old[at].index
        for (j in HOLD until HOLD + REACH) {
            for (shift in SHIFTS) {
                val i = at + j + shift
                if (i < at || i + RUN > old.size || j + RUN > new.size) continue
                if ((0 until RUN).any { old[i + it].char != new[j + it].char }) continue
                if (midWord(shown, old[i].index) || midWord(next, new[j].index)) continue
                carried = shown.substring(0, old[i].index); tail = next.substring(new[j].index); anchor = cut
                return
            }
        }
        carried = shown.substring(0, cut); tail = next; anchor = cut
    }

    private class Letter(val index: Int, val char: Char)

    private fun letters(text: String): List<Letter> =
        text.withIndex().filter { it.value.isLetterOrDigit() }.map { Letter(it.index, it.value.lowercaseChar()) }

    /** [index] \u5904\u662f\u4e0d\u662f\u82f1\u6587\u5355\u8bcd\u6216\u6570\u5b57\u7684\u4e2d\u95f4(\u524d\u4e00\u4e2a\u5b57\u7b26\u4e5f\u662f\u82f1\u6587\u5b57\u6bcd\u6216\u6570\u5b57)\u3002 */
    private fun midWord(text: String, index: Int): Boolean = index > 0 && latin(text[index]) && latin(text[index - 1])

    private fun latin(c: Char) = c.code < 128 && c.isLetterOrDigit()

    companion object {
        /** \u62ff\u65b0\u7ed3\u679c\u5f00\u5934\u8fd9\u4e48\u591a\u4e2a\u5b57\u53bb\u5bf9\u4f4d\u7f6e\u3002 */
        const val LOOK = 12

        /** \u91cd\u53e0\u90a3\u622a\u5f00\u5934\u8fd9\u4e48\u591a\u4e2a\u5b57\u6cbf\u7528\u5df2\u663e\u793a\u7684\u3002 */
        const val HOLD = 8

        /** \u4e4b\u540e\u8fd9\u4e48\u591a\u4e2a\u5b57\u4e4b\u5185\u627e\u4e24\u4efd\u4e00\u6837\u7684\u5730\u65b9\u3002 */
        const val REACH = 12

        /** \u8fde\u7740\u8fd9\u4e48\u591a\u4e2a\u5b57\u4e00\u6837\u624d\u6362\u3002 */
        const val RUN = 2

        /** \u4e24\u4efd\u6700\u591a\u9519\u5f00\u8fd9\u4e48\u591a\u4e2a\u5b57\u3002 */
        const val SLACK = 2

        private val SHIFTS = (-SLACK..SLACK).sortedBy { abs(it) }
    }
}
