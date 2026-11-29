package com.orbit.assistant.ui.viewer

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.orbit.assistant.ui.FIND_LIMIT
import com.orbit.assistant.ui.MdBlock
import com.orbit.assistant.ui.findRanges

/**
 * \u67e5\u770b\u9875\u7684\u67e5\u627e\u72b6\u6001:\u5f00\u6ca1\u5f00\u3001\u641c\u4ec0\u4e48\u3001\u547d\u4e2d\u591a\u5c11\u5904\u3001\u73b0\u5728\u7b2c\u51e0\u5904\u3002
 * \u547d\u4e2d\u5185\u5bb9\u7531\u6b63\u5728\u663e\u793a\u7684\u89c6\u56fe\u7b97\u597d,\u518d\u7528 [report] \u56de\u62a5;\u8f93\u5165\u6846\u548c\u8ba1\u6570\u6761\u53ea\u8bfb\u8fd9\u91cc\u3002
 */
internal class FindState {
    var active by mutableStateOf(false)
        private set
    var query by mutableStateOf("")
        private set
    var count by mutableStateOf(0)
        private set
    var index by mutableStateOf(0)
        private set

    /** \u547d\u4e2d\u592a\u591a,\u53ea\u6570\u5230\u4e86\u524d [FIND_LIMIT] \u5904\u3002 */
    var more by mutableStateOf(false)
        private set

    fun open() { active = true }

    fun close() {
        active = false
        query = ""
        count = 0
        index = 0
        more = false
    }

    /** \u6362\u4e86\u641c\u7d22\u8bcd\u5c31\u4ece\u7b2c\u4e00\u5904\u770b\u8d77;\u8ba1\u6570\u7b49\u89c6\u56fe\u7b97\u597d\u518d\u7ecf [report] \u586b\u8fdb\u6765\u3002 */
    fun updateQuery(value: String) {
        if (value == query) return
        query = value
        index = 0
    }

    fun next() { if (count > 0) index = (index + 1) % count }

    fun prev() { if (count > 0) index = (index + count - 1) % count }

    /** \u89c6\u56fe\u7b97\u5b8c\u8fd9\u4e00\u8f6e\u7684\u547d\u4e2d\u540e\u56de\u62a5\u3002 */
    fun report(hits: Int, more: Boolean) {
        count = hits
        this.more = more
        if (index >= count) index = 0
    }
}

/** \u6587\u672c\u7c7b\u6587\u4ef6\u91cc\u7684\u4e00\u5904\u547d\u4e2d:[chunk] \u662f\u7b2c\u51e0\u6bb5,range \u662f\u8fd9\u4e00\u6bb5\u91cc\u7684\u4f4d\u7f6e\u3002 */
internal data class TextHit(val chunk: Int, val range: IntRange)

/** \u6587\u672c\u7c7b\u6587\u4ef6\u7684\u5168\u90e8\u547d\u4e2d;\u4e5f\u8bb0\u7740\u662f\u4e0d\u662f\u56e0\u4e3a\u592a\u591a\u88ab\u622a\u65ad\u4e86\u3002 */
internal class TextFinds(val hits: List<TextHit>, val more: Boolean) {
    /** \u6bcf\u4e00\u6bb5\u91cc\u8981\u6807\u7684\u4f4d\u7f6e,\u6309\u6bb5\u5206\u597d,\u5217\u8868\u53ea\u7ed9\u770b\u5f97\u89c1\u7684\u51e0\u6bb5\u3002 */
    val byChunk: Map<Int, List<IntRange>> = hits.groupBy({ it.chunk }, { it.range })
}

/** \u5728\u5206\u6bb5\u663e\u793a\u7684\u6587\u672c\u91cc\u627e [query];\u4f4d\u7f6e\u6309\u6bb5\u7b97,\u8df3\u8f6c\u65f6\u5c31\u80fd\u76f4\u63a5\u53bb\u90a3\u4e00\u6bb5\u3002 */
internal fun findInChunks(chunks: List<String>, query: String): TextFinds {
    if (query.isEmpty()) return TextFinds(emptyList(), more = false)
    val hits = ArrayList<TextHit>()
    chunks.forEachIndexed { index, chunk ->
        findRanges(chunk, query, FIND_LIMIT + 1 - hits.size).forEach { hits += TextHit(index, it) }
        if (hits.size > FIND_LIMIT) return TextFinds(hits.take(FIND_LIMIT), more = true)
    }
    return TextFinds(hits, more = false)
}

/**
 * Markdown \u91cc\u7684\u4e00\u5904\u547d\u4e2d:[block] \u662f\u9876\u5c42\u7b2c\u51e0\u5757,[text] \u662f\u547d\u4e2d\u7684\u90a3\u6bb5\u6587\u5b57\u672c\u8eab,
 * [occurrence] \u662f\u5b83\u5728\u8fd9\u4e00\u6bb5\u91cc\u7b2c\u51e0\u6b21\u51fa\u73b0 —— \u663e\u793a\u65f6\u9760\u8fd9\u4e24\u4e2a\u8ba4\u51fa\u300c\u5f53\u524d\u8fd9\u4e00\u5904\u300d\u3002
 */
internal data class BlockHit(val block: Int, val text: CharSequence, val occurrence: Int)

/** Markdown \u7684\u5168\u90e8\u547d\u4e2d;\u4e5f\u8bb0\u7740\u662f\u4e0d\u662f\u56e0\u4e3a\u592a\u591a\u88ab\u622a\u65ad\u4e86\u3002 */
internal class BlockFinds(val hits: List<BlockHit>, val more: Boolean)

/** \u5728 Markdown \u7684\u5404\u6bb5\u6587\u5b57\u91cc\u627e [query];\u547d\u4e2d\u8bb0\u5728\u9876\u5c42\u7684\u5757\u4e0a,\u8df3\u8f6c\u65f6\u6eda\u5230\u90a3\u4e00\u5757\u3002 */
internal fun findInBlocks(blocks: List<MdBlock>, query: String): BlockFinds {
    if (query.isEmpty()) return BlockFinds(emptyList(), more = false)
    val hits = ArrayList<BlockHit>()
    val pieces = ArrayList<CharSequence>()
    blocks.forEachIndexed { index, block ->
        pieces.clear()
        block.textPieces(pieces)
        for (piece in pieces) {
            findRanges(piece, query, FIND_LIMIT + 1 - hits.size).forEachIndexed { occurrence, _ ->
                hits += BlockHit(index, piece, occurrence)
            }
            if (hits.size > FIND_LIMIT) return BlockFinds(hits.take(FIND_LIMIT), more = true)
        }
    }
    return BlockFinds(hits, more = false)
}

/** Markdown \u6309\u663e\u793a\u987a\u5e8f\u6392\u5f00\u7684\u5404\u6bb5\u6587\u5b57:\u6bb5\u843d\u3001\u6807\u9898\u3001\u4ee3\u7801\u3001\u5f15\u7528\u548c\u5217\u8868\u91cc\u7684\u5757\u3001\u8868\u683c\u7684\u683c\u3002 */
internal fun MdBlock.textPieces(out: MutableList<CharSequence>) {
    when (this) {
        is MdBlock.Para -> out += text
        is MdBlock.Heading -> out += text
        is MdBlock.Code -> out += code
        is MdBlock.Quote -> blocks.forEach { it.textPieces(out) }
        is MdBlock.ListBlock -> items.forEach { item -> item.forEach { it.textPieces(out) } }
        is MdBlock.Table -> {
            out += header
            rows.forEach { row -> out += row }
        }
        MdBlock.Rule -> Unit
    }
}
