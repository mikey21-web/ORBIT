package com.orbit.assistant.voicecall

import com.orbit.assistant.core.frontdesk.DeskWords

/** \u56de\u58f0\u7a97\u5bb9\u91cf:\u53ea\u4fdd\u7559\u52a9\u624b\u6700\u8fd1\u8bf4\u8fc7\u7684\u8fd9\u4e48\u591a\u4e2a\u5b57,\u66f4\u65e9\u7684\u5185\u5bb9\u4e0d\u518d\u53c2\u4e0e\u56de\u58f0\u5224\u5b9a\u3002 */
const val ECHO_WINDOW_CAPACITY_CHARS = 500

/**
 * \u8bed\u97f3\u8bf7\u6c42\u6267\u884c\u5b89\u5168\u95f8:\u901a\u8bdd\u91cc\u6a21\u578b\u8c03\u524d\u53f0\u5de5\u5177\u65f6\u5e26\u7684\u7528\u6237\u539f\u8bdd(words),\u5fc5\u987b\u5148\u8fc7\u8fd9\u4e94\u6761\u89c4\u5219\u624d\u5141\u8bb8\u6267\u884c,
 * \u5b81\u53ef\u62d2\u6267\u884c,\u4e0d\u53ef\u8bef\u6267\u884c\u3002
 *
 * ① \u65e0\u5f53\u8f6e\u8f6c\u5199 → Reject;② callId \u5df2\u89c1\u8fc7(\u542b\u8de8\u8f6e\u91cd\u653e)→ Reject;③ utterance \u5f52\u4e00\u5316\u540e\u4e0d\u662f\u5f53\u8f6e\u8f6c\u5199
 * \u7684\u5b50\u4e32 → Reject——\u5355\u5411\u5305\u542b:\u6a21\u578b\u53ef\u4ee5\u53ea\u6458\u7528\u6237\u8bf4\u7684\u7247\u6bb5,\u4e0d\u80fd\u5f80\u91cc\u6dfb\u7528\u6237\u6ca1\u8bf4\u7684\u8bdd;
 * ④ \u5f53\u8f6e\u6574\u53e5\u8f6c\u5199\u5927\u534a\u662f\u56de\u58f0\u7a97\u91cc\u52a9\u624b\u521a\u8bf4\u8fc7\u7684\u8bdd(\u64ad\u97f3\u56de\u6d41\u6210\u4e86\u7528\u6237\u8f6c\u5199)→ Reject\u3002\u6309\u6574\u53e5\u5224,\u4e0d\u6309\u6a21\u578b\u6458\u7684\u7247\u6bb5\u5224:
 * \u7528\u6237\u4ece\u521a\u5ff5\u7684\u95ee\u9898\u91cc\u6311\u4e00\u4e2a\u9009\u9879\u56de\u7b54(\u300c\u4e03\u70b9\u8fd8\u662f\u516b\u70b9?\u300d→\u300c\u4e03\u70b9\u5427\u300d)\u4e0d\u7b97\u56de\u58f0;\u592a\u77ed\u7684\u4e00\u53e5(\u4e0d\u5230
 * [ECHO_MIN_CHARS] \u4e2a\u5b57)\u5206\u4e0d\u6e05\u662f\u56de\u58f0\u8fd8\u662f\u7b80\u77ed\u56de\u7b54,\u4e5f\u4e0d\u7b97;
 * ⑤ \u901a\u8fc7 → Accept(\u7528\u6237\u6574\u53e5\u539f\u6587)\u3002\u4ea4\u7ed9\u540e\u53f0\u7684\u6c38\u8fdc\u662f\u6574\u53e5——\u6a21\u578b\u6458\u7247\u6bb5\u53ea\u7528\u6765\u6838\u5bf9,\u6458\u6389\u5426\u5b9a\u8bcd\u3001\u6761\u4ef6\u6539\u4e0d\u4e86\u7528\u6237\u7684\u610f\u601d\u3002
 * \u4e00\u53e5\u8bdd\u53ef\u4ee5\u529e\u51e0\u4ef6\u4e8b:\u653e\u884c\u4e0d\u6d88\u8d39\u8f6c\u5199,\u540c\u4e00\u8f6e\u91cc\u5404\u6b21\u8c03\u7528\u90fd\u5e26\u6574\u53e5,\u5404\u4ef6\u529e\u54ea\u90e8\u5206\u7531\u524d\u53f0\u7684\u6807\u9898\u3001\u5907\u6ce8\u8bf4\u660e;
 * \u7528\u6237\u4e0b\u4e00\u8f6e\u5f00\u53e3([onUserTurnStart])\u6216\u65b0\u8f6c\u5199\u767b\u8bb0\u65f6,\u4e0a\u4e00\u8f6e\u8f6c\u5199\u4f5c\u5e9f\u3002
 *
 * \u5b83\u4e5f\u662f\u8fd9\u901a\u7535\u8bdd\u7ed9\u524d\u53f0\u6267\u884c\u5668\u7684\u539f\u8bdd\u6838\u5bf9([DeskWords]):\u8fc7\u95f8\u65f6 words \u5df2\u6362\u6210\u6574\u53e5,\u6267\u884c\u65f6\u518d\u6838\u5bf9\u4e00\u904d\u662f\u653e\u884c\u8fc7\u7684\u3002
 *
 * @param echoWindow \u52a9\u624b\u5df2\u8bf4\u5185\u5bb9\u7684\u73af\u5f62\u7f13\u51b2,\u5bb9\u91cf [ECHO_WINDOW_CAPACITY_CHARS] \u5b57\u3002
 */
class VoiceCallRequest(
    private val echoWindow: RingBuffer<String> = RingBuffer(ECHO_WINDOW_CAPACITY_CHARS),
) : DeskWords {
    /** offer \u8fc7\u7684 callId \u5373\u523b\u4f5c\u5e9f:\u5373\u4f7f\u5f53\u65f6\u88ab\u62d2,\u4e4b\u540e\u7528\u540c\u4e00 callId \u91cd\u653e\u4e5f\u4e00\u5f8b Reject\u3002 */
    private val seenCallIds = mutableSetOf<String>()

    /** \u5f53\u8f6e\u7528\u6237\u8f6c\u5199,\u53ea\u7559\u6700\u65b0\u4e00\u6761;\u7528\u6237\u4e0b\u4e00\u8f6e\u5f00\u53e3\u65f6\u4f5c\u5e9f\u3002 */
    private var currentTranscript: String? = null

    /** \u6700\u8fd1\u653e\u884c\u8fc7\u7684\u539f\u8bdd(\u8fc7\u95f8\u7684\u8f6c\u5199\u3001\u7528\u6237\u6253\u7684\u5b57),\u524d\u53f0\u6267\u884c\u5de5\u5177\u65f6\u636e\u6b64\u6838\u5bf9;\u53ea\u7559\u6700\u8fd1 [ACCEPTED_KEPT] \u6761\u3002 */
    private val accepted = ArrayDeque<String>()

    /** \u8fd9\u53e5\u662f\u6700\u8fd1\u653e\u884c\u8fc7\u7684\u7528\u6237\u539f\u8bdd\u65f6\u539f\u6837\u8fd4\u56de(\u8fc7\u95f8\u65f6\u5df2\u662f\u6574\u53e5)\u3002 */
    @Synchronized
    override fun said(fragment: String): String? = fragment.takeIf { it in accepted }

    /** \u53d6\u6d88\u53ea\u8ba4\u6700\u8fd1\u653e\u884c\u7684\u90a3\u4e00\u53e5:\u7528\u6237\u6b64\u523b\u8bf4\u7684,\u4e0d\u662f\u66f4\u65e9\u7684\u3002 */
    @Synchronized
    override fun saidNow(fragment: String): String? = fragment.takeIf { it == accepted.lastOrNull() }

    /** \u7528\u6237\u6253\u7684\u5b57\u672c\u5c31\u662f\u4eb2\u8ff0(\u95f8\u9632\u7684\u662f\u6a21\u578b\u4f2a\u9020),\u76f4\u63a5\u8bb0\u6210\u653e\u884c\u8fc7\u7684\u539f\u8bdd\u3002 */
    @Synchronized
    fun acceptTyped(text: String) {
        remember(text)
    }

    private fun remember(text: String) {
        if (accepted.lastOrNull() == text) return
        accepted.addLast(text)
        while (accepted.size > ACCEPTED_KEPT) accepted.removeFirst()
    }

    /** \u7528\u6237\u53c8\u5f00\u53e3\u4e86:\u4e0a\u4e00\u8f6e\u7684\u8f6c\u5199\u4e0d\u518d\u80fd\u6388\u6743\u4efb\u4f55\u8c03\u7528\u3002 */
    @Synchronized
    fun onUserTurnStart() {
        currentTranscript = null
    }

    /** \u767b\u8bb0\u5f53\u8f6e final+complete \u7684\u7528\u6237\u8f6c\u5199;\u65b0\u4e00\u8f6e\u8986\u76d6\u65e7\u8f6c\u5199\u3002 */
    @Synchronized
    fun onUserTranscript(text: String) {
        currentTranscript = text
    }

    @Synchronized
    fun offer(callId: String, utterance: String): VoiceCallDecision {
        if (!seenCallIds.add(callId)) return VoiceCallDecision.Reject
        val transcript = currentTranscript ?: return VoiceCallDecision.Reject
        val normalizedUtterance = normalizeForMatch(utterance)
        val normalizedTranscript = normalizeForMatch(transcript)
        // \u7a7a\u4e32\u662f\u4efb\u4f55\u4e32\u7684\u5b50\u4e32,\u5f52\u4e00\u5316\u540e\u4e3a\u7a7a\u5b81\u53ef\u62d2\u6267\u884c
        if (normalizedUtterance.isEmpty() || normalizedTranscript.isEmpty()) {
            return VoiceCallDecision.Reject
        }
        // ③ \u5355\u5411\u5305\u542b:\u6a21\u578b\u7ed9\u7684 utterance \u5fc5\u987b\u843d\u5728\u5f53\u8f6e\u8f6c\u5199\u91cc;\u6bd4\u8f6c\u5199\u8fd8\u957f\u5c31\u662f\u628a\u7528\u6237\u6ca1\u8bf4\u7684\u8bdd\u585e\u8fdb\u6765\u4e86
        if (normalizedUtterance !in normalizedTranscript) {
            return VoiceCallDecision.Reject
        }
        val echo = normalizeForMatch(echoWindow.snapshot().joinToString(""))
        if (isMostlyEcho(normalizedTranscript, echo)) return VoiceCallDecision.Reject
        remember(transcript)
        return VoiceCallDecision.Accept(transcript)
    }

    private companion object {
        const val ACCEPTED_KEPT = 16
    }
}

sealed interface VoiceCallDecision {
    /** \u653e\u884c,\u643a\u5e26\u539f\u59cb(\u672a\u5f52\u4e00\u5316)\u7684\u5f53\u8f6e\u7528\u6237\u6574\u53e5\u8f6c\u5199\u3002 */
    data class Accept(val text: String) : VoiceCallDecision

    data object Reject : VoiceCallDecision
}

/** \u5f52\u4e00\u5316:\u53bb\u7a7a\u767d\u3001\u53bb\u6807\u70b9\u3001\u7edf\u4e00\u5c0f\u5199,\u53ea\u7559\u5b57\u6bcd\u4e0e\u6570\u5b57(\u542b CJK \u8868\u610f\u5b57\u7b26)\u3002 */
private fun normalizeForMatch(text: String): String =
    text.lowercase().filter(Char::isLetterOrDigit)

/** \u4e00\u53e5\u81f3\u5c11\u8fd9\u4e48\u591a\u4e2a\u5b57(\u5f52\u4e00\u5316\u540e)\u624d\u53ef\u80fd\u5224\u6210\u56de\u58f0\u3002 */
private const val ECHO_MIN_CHARS = 4

/** \u56de\u58f0\u76d6\u4f4f\u4e00\u53e5\u7684\u6bd4\u4f8b\u5230\u8fd9\u4e2a\u4efd\u4e0a,\u5c31\u5f53\u8fd9\u53e5\u662f\u64ad\u97f3\u56de\u6d41\u3002 */
private const val ECHO_COVER_RATIO = 0.8

/** \u5f52\u4e00\u5316\u540e\u7684\u6574\u53e5 [turn] \u91cc,\u548c\u56de\u58f0 [echo] \u6700\u957f\u7684\u4e00\u6bb5\u516c\u5171\u8fde\u7eed\u5185\u5bb9\u76d6\u4f4f\u4e86\u8fd9\u53e5\u7684\u5927\u534a(\u4e14\u8fd9\u6bb5\u4e0d\u592a\u77ed)\u3002 */
private fun isMostlyEcho(turn: String, echo: String): Boolean {
    if (turn.length < ECHO_MIN_CHARS || echo.isEmpty()) return false
    val covered = longestCommonRun(turn, echo)
    return covered >= ECHO_MIN_CHARS && covered >= turn.length * ECHO_COVER_RATIO
}

/** \u4e24\u4e32\u6700\u957f\u516c\u5171\u8fde\u7eed\u5b50\u4e32\u7684\u957f\u5ea6(\u6309\u884c\u6eda\u52a8\u7684\u52a8\u6001\u89c4\u5212)\u3002 */
private fun longestCommonRun(a: String, b: String): Int {
    var best = 0
    var previous = IntArray(b.length + 1)
    for (i in 1..a.length) {
        val row = IntArray(b.length + 1)
        for (j in 1..b.length) {
            if (a[i - 1] == b[j - 1]) {
                row[j] = previous[j - 1] + 1
                if (row[j] > best) best = row[j]
            }
        }
        previous = row
    }
    return best
}

/**
 * \u6309\u5b57\u7b26\u8ba1\u5bb9\u91cf\u7684\u73af\u5f62\u7f13\u51b2:\u9010\u6761\u8ffd\u52a0,\u603b\u5b57\u7b26\u6570\u8d85\u51fa [capacityChars] \u65f6\u4ece\u6700\u65e7\u6574\u6761\u4e22\u5f03;
 * \u5355\u6761\u8d85\u8fc7\u5bb9\u91cf\u53ea\u4fdd\u7559\u5c3e\u90e8\u6700\u8fd1\u7684\u5185\u5bb9\u3002
 */
class RingBuffer<T : CharSequence>(private val capacityChars: Int) {
    init {
        require(capacityChars > 0) { "capacityChars must be positive" }
    }

    private val entries = ArrayDeque<T>()
    private var totalChars = 0

    @Synchronized
    fun append(item: T) {
        if (item.isEmpty()) return
        if (item.length >= capacityChars) {
            @Suppress("UNCHECKED_CAST")
            val tail = item.subSequence(item.length - capacityChars, item.length) as T
            entries.clear()
            entries.addLast(tail)
            totalChars = tail.length
            return
        }
        entries.addLast(item)
        totalChars += item.length
        while (totalChars > capacityChars) {
            totalChars -= entries.removeFirst().length
        }
    }

    @Synchronized
    fun snapshot(): List<T> = entries.toList()
}
