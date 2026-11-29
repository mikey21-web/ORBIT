package com.orbit.assistant.core.screen.vision

import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * \u6d4b\u8bd5\u7528\u300c\u5047\u56fe\u300d:\u524d 8 \u5b57\u8282\u662f\u5bbd\u3001\u9ad8(\u5927\u7aef Int),\u540e\u9762\u6bcf\u50cf\u7d20\u4e00\u4e2a\u7070\u5ea6\u5b57\u8282\u3002
 * \u7eaf JVM \u89e3\u4e0d\u4e86 PNG,\u6d4b\u8bd5\u53ea\u9700\u8981\u4e00\u4e2a\u80fd\u88ab\u5404\u64cd\u4f5c\u4e00\u81f4\u5904\u7406\u7684\u683c\u5f0f\u3002
 */
object JvmTestImageOps : ImageOps {
    class Gray(val w: Int, val h: Int, val px: ByteArray) {
        operator fun get(x: Int, y: Int) = px[y * w + x].toInt() and 0xFF
    }

    fun encode(w: Int, h: Int, gray: (x: Int, y: Int) -> Int): ByteArray {
        val b = ByteBuffer.allocate(8 + w * h).putInt(w).putInt(h)
        for (y in 0 until h) for (x in 0 until w) b.put(gray(x, y).coerceIn(0, 255).toByte())
        return b.array()
    }

    fun decode(img: ByteArray): Gray {
        val b = ByteBuffer.wrap(img)
        val w = b.int; val h = b.int
        return Gray(w, h, img.copyOfRange(8, 8 + w * h))
    }

    private fun resample(g: Gray, w: Int, h: Int) = encode(w, h) { x, y -> g[x * g.w / w, y * g.h / h] }

    private fun toPx(n: Int, size: Int) = (n * (size - 1) / 999.0).roundToInt().coerceIn(0, size - 1)

    override fun size(img: ByteArray) = decode(img).let { it.w to it.h }

    override fun aHash(img: ByteArray): Long {
        val small = decode(resample(decode(img), 8, 8))
        val mean = small.px.sumOf { it.toInt() and 0xFF } / 64.0
        var h = 0L
        for (i in 0 until 64) if ((small.px[i].toInt() and 0xFF) >= mean) h = h or (1L shl i)
        return h
    }

    override fun toJpeg(img: ByteArray, maxSide: Int, quality: Int): ByteArray {
        val g = decode(img)
        val f = maxSide.toDouble() / max(g.w, g.h)
        return if (f >= 1.0) img else scale(img, f)
    }

    override fun drawFrame(img: ByteArray, box: IntArray, expandPx: Int, strokePx: Int): ByteArray {
        require(box.size == 4) { "box must be [l, t, r, b]" }
        val g = decode(img)
        val l = toPx(box[0], g.w) - expandPx; val t = toPx(box[1], g.h) - expandPx
        val r = toPx(box[2], g.w) + expandPx; val b = toPx(box[3], g.h) + expandPx
        // \u7070\u5ea6\u56fe\u91cc\u7528 255 \u4ee3\u8868\u7ea2\u6846
        return encode(g.w, g.h) { x, y ->
            val onX = x in l..r && (y in t until t + strokePx || y in b - strokePx + 1..b)
            val onY = y in t..b && (x in l until l + strokePx || x in r - strokePx + 1..r)
            if (onX || onY) 255 else g[x, y]
        }
    }

    override fun crop(img: ByteArray, box: IntArray): ByteArray {
        require(box.size == 4) { "box must be [l, t, r, b]" }
        val g = decode(img)
        val l = toPx(box[0], g.w); val t = toPx(box[1], g.h)
        val r = toPx(box[2], g.w); val b = toPx(box[3], g.h)
        return encode(r - l + 1, b - t + 1) { x, y -> g[l + x, t + y] }
    }

    override fun scale(img: ByteArray, factor: Double): ByteArray {
        val g = decode(img)
        return resample(g, max(1, (g.w * factor).roundToInt()), max(1, (g.h * factor).roundToInt()))
    }

    override fun pixels(img: ByteArray): IntArray =
        decode(img).px.map { val v = it.toInt() and 0xFF; (0xFF shl 24) or (v shl 16) or (v shl 8) or v }.toIntArray()

    override fun isMostlyBlack(img: ByteArray): Boolean {
        val px = decode(img).px
        return px.count { (it.toInt() and 0xFF) < 16 } >= px.size * 0.98
    }
}
