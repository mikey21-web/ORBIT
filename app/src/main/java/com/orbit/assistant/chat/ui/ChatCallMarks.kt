package com.orbit.assistant.chat.ui

import com.orbit.assistant.chat.ConversationCall

/**
 * \u804a\u5929\u9875\u91cc\u8bed\u97f3\u901a\u8bdd\u7684\u90a3\u51e0\u884c\u6d45\u8272\u5c0f\u5b57:\u901a\u8bdd\u91cc\u8bf4\u7684\u8bdd\u7167\u5e38\u4e00\u8f6e\u8f6e\u6392\u5728\u5bf9\u8bdd\u91cc,\u524d\u540e\u5404\u4e00\u884c\u300c\u8bed\u97f3\u901a\u8bdd · 9:41\u300d\u300c\u901a\u8bdd\u7ed3\u675f · 3:12\u300d;
 * \u4e00\u53e5\u8bdd\u6ca1\u8bf4\u7684\u901a\u8bdd\u53ea\u5360\u4e00\u884c\u300c\u8bed\u97f3\u901a\u8bdd · 0:05 · \u6ca1\u6709\u8bf4\u8bdd\u300d,\u6309\u63a5\u901a\u65f6\u523b\u6392\u8fdb\u5bf9\u8bdd\u3002
 */
internal sealed interface CallMark {
    val call: ConversationCall
    /** \u901a\u8bdd\u91cc\u8bf4\u7684\u7b2c\u4e00\u8f6e\u524d\u9762\u90a3\u884c;\u8fd8\u5728\u901a\u8bdd\u91cc\u3001\u6216\u6ca1\u8bf4\u4e0a\u8bdd\u4f46\u8fd8\u6ca1\u6302\u7684,\u4e5f\u662f\u8fd9\u4e00\u884c\u3002 */
    data class Start(override val call: ConversationCall) : CallMark
    /** \u901a\u8bdd\u91cc\u8bf4\u7684\u6700\u540e\u4e00\u8f6e\u540e\u9762\u90a3\u884c\u3002 */
    data class End(override val call: ConversationCall) : CallMark
    /** \u6302\u4e86\u4e5f\u6ca1\u8bf4\u4e0a\u8bdd:\u53ea\u8fd9\u4e00\u884c\u3002 */
    data class Silent(override val call: ConversationCall) : CallMark
}

/** \u8fd9\u4e00\u884c\u5728\u5217\u8868\u91cc\u7684 key\u3002\u5f00\u5934\u90a3\u884c(\u548c\u6ca1\u8bf4\u8bdd\u90a3\u884c)\u7528 [callStartKey],\u4ece\u901a\u8bdd\u8bb0\u5f55\u8df3\u8fc7\u6765\u5c31\u8df3\u5230\u5b83\u3002 */
internal val CallMark.key: String
    get() = when (this) {
        is CallMark.End -> "call-end-${call.id}"
        else -> callStartKey(call.id)
    }

internal fun callStartKey(callId: String) = "call-$callId"

/** \u6bcf\u4e00\u8f6e\u524d\u9762\u8981\u63d2\u7684\u901a\u8bdd\u884c([before] \u6309\u8f6e\u6b21\u4e0b\u6807),\u548c\u6392\u5728\u6240\u6709\u8f6e\u6b21\u540e\u9762\u7684([tail])\u3002 */
internal class CallMarks(private val before: Map<Int, List<CallMark>>, val tail: List<CallMark>) {
    fun before(index: Int): List<CallMark> = before[index].orEmpty()
    fun isEmpty() = before.isEmpty() && tail.isEmpty()

    companion object {
        val None = CallMarks(emptyMap(), emptyList())
    }
}

/**
 * \u6309\u5b58\u4e0b\u7684\u8f6e\u6b21([Exchange.callId]\u3001[Exchange.atMs])\u548c\u901a\u8bdd\u8bb0\u5f55\u6392\u51fa\u901a\u8bdd\u884c\u3002
 * - \u6709\u8f6e\u6b21\u7684\u4e00\u901a:\u7b2c\u4e00\u8f6e\u524d\u4e00\u884c\u5f00\u5934,\u6700\u540e\u4e00\u8f6e\u540e\u4e00\u884c\u7ed3\u675f(\u8fd8\u6ca1\u6302\u7684\u4e0d\u753b\u7ed3\u675f);\u901a\u8bdd\u8bb0\u5f55\u4e22\u4e86\u4e5f\u7167\u6837\u753b\u5f00\u5934,\u65f6\u523b\u53d6\u7b2c\u4e00\u8f6e\u7684\u3002
 * - \u6ca1\u8f6e\u6b21\u7684\u4e00\u901a:\u6392\u5728\u63a5\u901a\u4e4b\u540e\u5b58\u4e0b\u7684\u7b2c\u4e00\u8f6e\u524d\u9762;\u540e\u9762\u6ca1\u6709\u5b58\u4e0b\u7684\u8f6e\u6b21\u5c31\u6392\u5728\u6700\u540e\u3002
 */
internal fun callMarks(exchanges: List<Exchange>, calls: List<ConversationCall>): CallMarks {
    if (calls.isEmpty() && exchanges.none { it.callId != null }) return CallMarks.None
    val byId = calls.associateBy { it.id }
    // (\u653e\u5728\u54ea\u4e00\u8f6e\u524d\u9762, \u6392\u5e8f\u65f6\u523b, \u884c);\u4e0b\u6807\u7b49\u4e8e\u8f6e\u6b21\u6570\u7684\u662f\u6392\u5728\u6700\u540e\u7684
    val placed = mutableListOf<Triple<Int, Long, CallMark>>()
    val segments = exchanges.withIndex().filter { it.value.callId != null }.groupBy { it.value.callId!! }
    segments.forEach { (id, rows) ->
        val first = rows.first().index
        val last = rows.last().index
        val call = byId[id] ?: ConversationCall(id, rows.first().value.atMs ?: 0L)
        placed += Triple(first, call.startMs, CallMark.Start(call))
        call.endMs?.let { placed += Triple(last + 1, it, CallMark.End(call)) }
    }
    calls.filter { it.id !in segments }.forEach { call ->
        val at = exchanges.indexOfFirst { ex -> ex.atMs.let { it == null || it > call.startMs } }.let { if (it < 0) exchanges.size else it }
        placed += Triple(at, call.startMs, if (call.endMs == null) CallMark.Start(call) else CallMark.Silent(call))
    }
    val sorted = placed.sortedWith(compareBy({ it.first }, { it.second }))
    val before = sorted.filter { it.first < exchanges.size }.groupBy({ it.first }, { it.third })
    return CallMarks(before, sorted.filter { it.first >= exchanges.size }.map { it.third })
}
