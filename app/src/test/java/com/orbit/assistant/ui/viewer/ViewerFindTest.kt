package com.orbit.assistant.ui.viewer

import com.orbit.assistant.ui.MarkdownModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewerFindTest {
    @Test fun textHitsKnowWhichChunkTheyAreIn() {
        val finds = findInChunks(listOf("a ok b", "ok ok"), "ok")
        assertEquals(listOf(TextHit(0, 2..3), TextHit(1, 0..1), TextHit(1, 3..4)), finds.hits)
        assertEquals(mapOf(0 to listOf(2..3), 1 to listOf(0..1, 3..4)), finds.byChunk)
        assertFalse(finds.more)
    }

    @Test fun textHitsAreCappedAndSaySo() {
        val finds = findInChunks(listOf("a".repeat(1_005)), "a")
        assertEquals(1_000, finds.hits.size)
        assertTrue(finds.more)
    }

    @Test fun emptyQueryHasNoHits() {
        assertEquals(emptyList<TextHit>(), findInChunks(listOf("anything"), "").hits)
        assertEquals(emptyList<BlockHit>(), findInBlocks(MarkdownModel.parse("# \u6807\u9898"), "").hits)
    }

    @Test fun markdownHitsPointAtTheBlockAndThePiece() {
        val blocks = MarkdownModel.parse("# \u6807\u9898\n\n\u6b63\u6587\u91cc\u7684 foo \u548c foo\n\n```\nfoo()\n```")
        val finds = findInBlocks(blocks, "foo")
        assertEquals(listOf(1, 1, 2), finds.hits.map { it.block })
        val paragraph = finds.hits.first().text
        assertTrue(paragraph.toString().contains("\u6b63\u6587\u91cc\u7684"))
        assertEquals(listOf(0, 1, 0), finds.hits.map { it.occurrence })
        // \u540c\u4e00\u6bb5\u6587\u5b57\u91cc\u4e24\u5904\u547d\u4e2d\u8ba4\u7684\u662f\u540c\u4e00\u6bb5;\u4ee3\u7801\u5757\u662f\u53e6\u4e00\u6bb5
        assertEquals(finds.hits[0].text, finds.hits[1].text)
        assertTrue(finds.hits[2].text !== finds.hits[0].text)
    }
}
