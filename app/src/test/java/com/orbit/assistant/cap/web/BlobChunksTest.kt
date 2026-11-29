package com.orbit.assistant.cap.web

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Base64

class BlobChunksTest {
    @Test fun declaredLengthCheckedBeforeAnyAllocation() {
        // 20 MB \u4e0a\u9650:\u62a5 Int.MAX_VALUE \u7684\u957f\u5ea6\u76f4\u63a5\u62d2,\u4e0d\u6309\u5b83\u5206\u914d
        assertEquals("too_large", BlobChunks(Int.MAX_VALUE, 20L shl 20).refusal())
        assertEquals("unreadable", BlobChunks(-1, 20L shl 20).refusal())
        assertNull(BlobChunks((BlobChunks.maxBase64(20L shl 20)).toInt(), 20L shl 20).refusal())
    }

    @Test fun chunksAreCappedAndCannotExceedTheDeclaredLength() {
        val c = BlobChunks(8, 100, chunk = 4)
        assertEquals("unreadable", c.add("12345")) // \u4e00\u6bb5\u8d85\u957f
        assertNull(c.add("aGVs"))
        assertNull(c.add("bG8="))
        assertEquals("unreadable", c.add("x")) // \u8d85\u51fa\u62a5\u7684\u957f\u5ea6
        assertArrayEquals("hello".toByteArray(), (c.finish() as BlobChunks.Outcome.Ok).bytes)
    }

    @Test fun decodedSizeStillChecked() {
        val b64 = Base64.getEncoder().encodeToString(ByteArray(12))
        val c = BlobChunks(b64.length, 10)
        assertNull(c.refusal())
        assertNull(c.add(b64))
        assertEquals("too_large", (c.finish() as BlobChunks.Outcome.Failed).error)
    }
}
