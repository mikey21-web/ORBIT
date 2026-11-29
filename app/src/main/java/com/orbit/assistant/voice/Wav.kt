package com.orbit.assistant.voice

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** \u628a 16 \u4f4d\u5355\u58f0\u9053 PCM \u5305\u6210\u6807\u51c6 WAV(44 \u5b57\u8282\u5934 + \u5c0f\u7aef\u6570\u636e),\u7ed9\u670d\u52a1\u5546\u7684\u8f6c\u6587\u5b57\u63a5\u53e3\u4e0a\u4f20\u7528\u3002 */
object Wav {
    const val RATE = 16_000
    private const val HEADER = 44

    fun encode(pcm16: ShortArray, rate: Int = RATE): ByteArray {
        val dataSize = pcm16.size * 2
        val buf = ByteBuffer.allocate(HEADER + dataSize).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("RIFF".toByteArray(Charsets.US_ASCII))
        buf.putInt(36 + dataSize)
        buf.put("WAVE".toByteArray(Charsets.US_ASCII))
        buf.put("fmt ".toByteArray(Charsets.US_ASCII))
        buf.putInt(16)              // fmt \u5757\u957f\u5ea6
        buf.putShort(1)             // PCM
        buf.putShort(1)             // \u5355\u58f0\u9053
        buf.putInt(rate)
        buf.putInt(rate * 2)        // \u6bcf\u79d2\u5b57\u8282\u6570 = \u91c7\u6837\u7387 × \u58f0\u9053 × 2 \u5b57\u8282
        buf.putShort(2)             // \u5757\u5bf9\u9f50
        buf.putShort(16)            // \u4f4d\u6df1
        buf.put("data".toByteArray(Charsets.US_ASCII))
        buf.putInt(dataSize)
        for (s in pcm16) buf.putShort(s)
        return buf.array()
    }

    /** \u4e00\u6bb5\u5168\u96f6\u7684\u9759\u97f3 WAV,\u7528\u6765\u8bd5\u63a2\u67d0\u4e2a\u6a21\u578b\u80fd\u4e0d\u80fd\u8f6c\u6587\u5b57(\u4e0d\u9700\u8981\u771f\u5f55\u97f3)\u3002 */
    fun silence(ms: Int, rate: Int = RATE): ByteArray = encode(ShortArray(rate * ms / 1000), rate)
}
