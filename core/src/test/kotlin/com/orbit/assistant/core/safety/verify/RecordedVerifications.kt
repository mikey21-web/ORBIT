package com.orbit.assistant.core.safety.verify

import com.orbit.assistant.core.eval.RunFacts
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.testing.RECORDED_TOOLS
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * \u5f55\u4e0b\u6765\u7684\u8fd0\u884c\u91cc,\u6bcf\u6b21\u6838\u67e5(verifier \u4e8b\u4ef6)\u548c\u5b83\u6838\u7684\u90a3\u6b21\u6700\u7ec8\u56de\u7b54\u914d\u5bf9(\u65b0\u8bb0\u5f55\u662f\u4e0d\u5e26\u8c03\u7528\u7684\u56de\u590d,\u65e7\u8bb0\u5f55\u662f finish \u8c03\u7528,
 * \u89c1 [RunFacts.isFinalAnswer]),\u4e0d\u4f9d\u8d56\u4e24\u8005\u7684\u5148\u540e:\u5e73\u5e38\u7684\u4e00\u6b65\u5148\u6838\u67e5\u3001\u6838\u5b8c\u624d\u8bb0\u56de\u590d,\u6700\u540e\u4e00\u8f6e\u5148\u8bb0\u56de\u590d\u518d\u6838\u67e5\u3002
 *
 * - \u4e8b\u4ef6\u5e26 step:\u914d\u540c\u4e00\u6b65\u7684\u56de\u7b54\u3002
 * - \u65e7\u8bb0\u5f55\u6ca1\u6709 step:\u5b83\u4e4b\u540e\u7684\u7b2c\u4e00\u6761\u6a21\u578b\u56de\u590d\u662f\u8fd8\u6ca1\u914d\u8fc7\u7684\u56de\u7b54,\u5c31\u662f\u5b83(\u5148\u6838\u67e5\u540e\u8bb0\u56de\u590d);\u5426\u5219\u914d\u5b83\u4e4b\u524d\u6700\u8fd1\u7684\u3001\u8fd8\u6ca1\u914d\u8fc7\u7684\u56de\u7b54\u3002
 *
 * \u8fd4\u56de (verifier \u4e0b\u6807, \u56de\u7b54\u4e0b\u6807);\u914d\u4e0d\u4e0a\u7684\u6838\u67e5\u4e0d\u5728\u91cc\u9762\u3002
 */
internal object RecordedVerifications {
    fun pairs(events: List<RunEvent>): List<Pair<Int, Int>> {
        val used = mutableSetOf<Int>()
        fun finishAt(i: Int) = RunFacts.isFinalAnswer(events[i]) && i !in used
        val out = mutableListOf<Pair<Int, Int>>()
        events.forEachIndexed { v, e ->
            if (e !is RunEvent.Verifier) return@forEachIndexed
            val f = if (e.step != null) {
                events.indices.lastOrNull { finishAt(it) && (events[it] as RunEvent.ModelReply).step == e.step }
            } else {
                val next = (v + 1 until events.size).firstOrNull { events[it] is RunEvent.ModelReply }
                next?.takeIf(::finishAt) ?: (v - 1 downTo 0).firstOrNull(::finishAt)
            } ?: return@forEachIndexed
            used += f
            out += v to f
        }
        return out
    }

    /** \u6838\u67e5 [v] \u5f53\u65f6\u80fd\u7528\u7684\u6750\u6599:\u5b83\u4e4b\u524d\u7684\u4e8b\u4ef6,\u53bb\u6389\u88ab\u6838\u7684\u90a3\u6b21 finish \u81ea\u5df1\u7684\u56de\u590d\u548c\u7ed3\u679c(\u56de\u7b54\u4e0d\u80fd\u62ff\u6765\u8bc1\u660e\u81ea\u5df1)\u3002 */
    fun before(events: List<RunEvent>, v: Int, f: Int): List<RunEvent> {
        val step = (events[f] as RunEvent.ModelReply).step
        return events.subList(0, v).filterIndexed { i, e ->
            i != f && !(e is RunEvent.ToolResult && e.tool == "finish" && e.step == step)
        }
    }

    /** \u6838\u67e5\u5f53\u65f6\u80fd\u5bf9\u7167\u7684\u6587\u5b57:\u4e4b\u524d\u7684\u5168\u90e8\u8bfb\u5c4f\u6587\u5b57\u548c\u5de5\u5177\u7ed3\u679c\u91cc\u7684\u5168\u90e8\u5b57\u7b26\u4e32(\u89c1 [before])\u3002 */
    fun sources(events: List<RunEvent>, v: Int, f: Int): List<String> = before(events, v, f).mapNotNull { b ->
        when (b) {
            is RunEvent.Observed -> b.text.takeIf { b.kind == "read" }
            is RunEvent.ToolResult -> runCatching { strings(Json.parseToJsonElement(b.resultJson)).joinToString("\n") }.getOrDefault(b.resultJson)
            else -> null
        }
    }.filter { it.isNotBlank() }

    /**
     * \u6309\u8bc1\u636e\u8d26\u672c\u91cd\u5efa\u8fd0\u884c\u65f6\u6838\u67e5\u5668\u62ff\u5230\u7684\u6750\u6599:finish \u540e\u91cd\u8bfb\u7684\u4e00\u5c4f\u6ca1\u6709\u8bb0\u4e0b\u6765,\u7528\u6700\u540e\u4e00\u6b21\u8bfb\u5c4f\u4ee3\u66ff;
     * \u52a0\u4e0a\u8d26\u672c([RunFacts.ledger])\u6309\u56de\u7b54\u6311\u51fa\u7684\u6761\u76ee——\u548c\u8fd0\u884c\u65f6\u7684 [Verifier] \u7528\u540c\u4e00\u4e2a\u6311\u6cd5\u3002
     */
    fun ledgerSources(events: List<RunEvent>, v: Int, f: Int, goal: String, answer: String): List<String> {
        val seen = before(events, v, f)
        val fresh = seen.filterIsInstance<RunEvent.Observed>().lastOrNull { it.kind == "read" }?.text?.takeIf { it.isNotBlank() }
        return listOfNotNull(fresh) + RunFacts.ledger(seen, RECORDED_TOOLS).forAnswer(goal, answer).map { it.text }
    }

    /** \u88ab\u6838\u7684\u90a3\u6b21\u56de\u7b54:\u56de\u7b54\u662f\u4efb\u52a1\u7684\u7ed3\u5c40\u65f6\u53d6 task_ended \u91cc\u7684\u5168\u6587(\u56de\u590d\u91cc\u8bb0\u7684\u53ef\u80fd\u622a\u77ed\u4e86)\u3002 */
    fun answer(events: List<RunEvent>, f: Int): String? {
        val r = events[f] as RunEvent.ModelReply
        val last = events.indexOfLast(RunFacts::isFinalAnswer) == f
        val ended = events.filterIsInstance<RunEvent.TaskEnded>().lastOrNull()?.takeIf { last && r.tool == null && it.outcome == "succeeded" }
        return ended?.answerOrReason ?: RunFacts.answerOf(r)
    }

    fun arg(json: String?, key: String): String? = runCatching {
        ((Json.parseToJsonElement(json.orEmpty()) as JsonObject)[key] as? JsonPrimitive)?.contentOrNull
    }.getOrNull()

    private fun strings(e: JsonElement): List<String> = when (e) {
        is JsonPrimitive -> if (e.isString) listOf(e.content) else emptyList()
        is JsonArray -> e.flatMap(::strings)
        is JsonObject -> e.values.flatMap(::strings)
    }
}
