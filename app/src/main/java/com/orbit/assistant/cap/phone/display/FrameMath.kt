package com.orbit.assistant.cap.phone.display

import kotlin.math.abs

/**
 * \u753b\u9762\u7c97\u5224,\u53ea\u7528\u50cf\u7d20\u8bfb\u53d6\u51fd\u6570,\u4e0d\u4f9d\u8d56\u5b89\u5353\u7c7b(\u53ef\u5728 JVM \u4e0a\u6d4b)\u3002
 * [pixel] \u8fd4\u56de (x, y) \u5904\u7684 ARGB \u989c\u8272\u503c\u3002
 */
object FrameMath {
    const val GRID_W = 12
    const val GRID_H = 24
    private const val CELL_SAMPLES = 4
    private const val CELL_DELTA = 16
    private const val MIN_CELLS = 3
    private const val PAGE_SHARE = 0.25
    private const val BLACK_SAMPLES = 24
    private const val BLACK_LEVEL = 8

    /** \u628a\u753b\u9762\u5207\u6210 [GRID_W]×[GRID_H] \u683c,\u6bcf\u683c\u53d6 4×4 \u4e2a\u70b9\u7684\u5e73\u5747\u4eae\u5ea6\u3002 */
    fun lumaGrid(width: Int, height: Int, pixel: (Int, Int) -> Int): IntArray {
        val out = IntArray(GRID_W * GRID_H)
        val cw = width / GRID_W
        val ch = height / GRID_H
        if (cw == 0 || ch == 0) return out
        for (gy in 0 until GRID_H) for (gx in 0 until GRID_W) {
            var sum = 0L
            for (sy in 0 until CELL_SAMPLES) for (sx in 0 until CELL_SAMPLES) {
                sum += luma(pixel(gx * cw + sx * cw / CELL_SAMPLES, gy * ch + sy * ch / CELL_SAMPLES))
            }
            out[gy * GRID_W + gx] = (sum / (CELL_SAMPLES * CELL_SAMPLES)).toInt()
        }
        return out
    }

    /** \u6709\u8db3\u591f\u591a\u7684\u683c\u5b50\u660e\u663e\u53d8\u4eae\u6216\u53d8\u6697\u624d\u7b97\u753b\u9762\u53d8\u4e86,\u5149\u6807\u95ea\u70c1\u8fd9\u7c7b\u5c0f\u53d8\u5316\u4e0d\u7b97\u3002 */
    fun differs(a: IntArray?, b: IntArray?): Boolean {
        if (a == null || b == null || a.size != b.size) return false
        return a.indices.count { abs(a[it] - b[it]) > CELL_DELTA } >= MIN_CELLS
    }

    /** \u81f3\u5c11 [PAGE_SHARE] \u7684\u683c\u5b50\u53d8\u4e86:\u6362\u4e86\u4e00\u6574\u9875(\u6216\u6574\u5c4f\u5728\u52a8),\u4e0d\u662f\u5934\u50cf\u52a8\u56fe\u3001\u5149\u6807\u3001\u8fdb\u5ea6\u5708\u8fd9\u7c7b\u5c40\u90e8\u53d8\u5316\u3002 */
    fun pageChanged(a: IntArray?, b: IntArray?): Boolean {
        if (a == null || b == null || a.size != b.size) return false
        return a.indices.count { abs(a[it] - b[it]) > CELL_DELTA } >= a.size * PAGE_SHARE
    }

    /** \u5747\u5300\u53d6\u6837\u7684\u70b9\u91cc\u81f3\u5c11 99.5% \u6bcf\u4e2a\u901a\u9053\u90fd ≤ [BLACK_LEVEL] \u624d\u7b97\u5168\u9ed1\u3002 */
    fun isBlack(width: Int, height: Int, pixel: (Int, Int) -> Int): Boolean {
        if (width <= 1 || height <= 1) return false
        var dark = 0
        val total = BLACK_SAMPLES * BLACK_SAMPLES
        for (gy in 0 until BLACK_SAMPLES) for (gx in 0 until BLACK_SAMPLES) {
            val p = pixel(gx * (width - 1) / (BLACK_SAMPLES - 1), gy * (height - 1) / (BLACK_SAMPLES - 1))
            if ((p shr 16 and 0xff) <= BLACK_LEVEL && (p shr 8 and 0xff) <= BLACK_LEVEL && (p and 0xff) <= BLACK_LEVEL) dark++
        }
        return dark * 1000 >= total * 995
    }

    private fun luma(p: Int) = ((p shr 16 and 0xff) * 3 + (p shr 8 and 0xff) * 6 + (p and 0xff)) / 10
}
