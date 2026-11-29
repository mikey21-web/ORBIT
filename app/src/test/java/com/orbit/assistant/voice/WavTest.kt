package com.orbit.assistant.voice

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WavTest {
    private fun ascii(b: ByteArray, off: Int) = String(b, off, 4, Charsets.US_ASCII)

    @Test
    fun `\u4e00\u79d2 16k \u5355\u58f0\u9053\u7f16\u7801\u51fa 44 \u5b57\u8282\u5934\u52a0 32000 \u5b57\u8282\u6570\u636e`() {
        val wav = Wav.encode(ShortArray(16000))
        assertEquals(44 + 32000, wav.size)
        val buf = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals("RIFF", ascii(wav, 0))
        assertEquals(36 + 32000, buf.getInt(4))
        assertEquals("WAVE", ascii(wav, 8))
        assertEquals("fmt ", ascii(wav, 12))
        assertEquals(16, buf.getInt(16))
        assertEquals(1, buf.getShort(20).toInt())
        assertEquals(1, buf.getShort(22).toInt())
        assertEquals(16000, buf.getInt(24))
        assertEquals(32000, buf.getInt(28))
        assertEquals(2, buf.getShort(32).toInt())
        assertEquals(16, buf.getShort(34).toInt())
        assertEquals("data", ascii(wav, 36))
        assertEquals(32000, buf.getInt(40))
    }

    @Test
    fun `\u91c7\u6837\u6309\u5c0f\u7aef\u5199\u5165`() {
        val wav = Wav.encode(shortArrayOf(0x0102, -2))
        assertArrayEquals(byteArrayOf(0x02, 0x01, 0xFE.toByte(), 0xFF.toByte()), wav.copyOfRange(44, 48))
    }

    @Test
    fun `\u9759\u97f3\u540c\u957f\u5ea6\u4e14\u6570\u636e\u5168\u96f6`() {
        val wav = Wav.silence(1000)
        assertEquals(44 + 32000, wav.size)
        assertTrue(wav.drop(44).all { it == 0.toByte() })
    }
}
