package com.orbit.assistant.ui.theme

import androidx.compose.ui.graphics.Color
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * \u4ece\u80cc\u666f\u56fe\u7247\u91cc\u53d6\u5f3a\u8c03\u8272:\u5148\u627e\u56fe\u4e0a\u6700\u4e3b\u8981\u7684\u9c9c\u8273\u989c\u8272\u7684\u8272\u76f8([hue]),
 * \u518d\u6309\u6df1\u6d45\u8272\u8c03\u51fa\u4e00\u4e2a\u4e0a\u9762\u653e\u767d\u5b57\u548c\u653e\u5728\u9875\u9762\u4e0a\u90fd\u770b\u5f97\u6e05\u7684\u989c\u8272([tone])\u3002\u7eaf\u8ba1\u7b97,\u4e0d\u78b0\u5b89\u5353\u3002
 */
object SkinAccent {
    /** \u9c9c\u8273\u7684\u50cf\u7d20\u81f3\u5c11\u5360\u8fd9\u4e48\u591a,\u624d\u7b97\u56fe\u4e0a\u6709\u4e3b\u8272;\u4e0d\u5230\u5c31\u5f53\u662f\u7070\u56fe,\u4e0d\u8ddf\u7740\u56fe\u7247\u53d6\u8272\u3002 */
    private const val MIN_SHARE = 0.05
    private const val BUCKETS = 36

    /** [pixels] \u662f ARGB\u3002\u56fe\u57fa\u672c\u662f\u7070\u7684(\u6216\u5168\u900f\u660e)\u65f6\u4e3a null\u3002 */
    fun hue(pixels: IntArray): Float? {
        val weight = DoubleArray(BUCKETS)
        val count = IntArray(BUCKETS)
        var total = 0
        for (p in pixels) {
            if ((p ushr 24 and 0xFF) < 128) continue
            total++
            val r = (p shr 16 and 0xFF) / 255f
            val g = (p shr 8 and 0xFF) / 255f
            val b = (p and 0xFF) / 255f
            val hi = max(r, max(g, b))
            val lo = min(r, min(g, b))
            val s = if (hi == 0f) 0f else (hi - lo) / hi
            if (s < 0.25f || hi < 0.2f) continue
            val bucket = (hueOf(r, g, b, hi, lo) / (360f / BUCKETS)).toInt().coerceIn(0, BUCKETS - 1)
            weight[bucket] += (s * hi).toDouble()
            count[bucket]++
        }
        if (total == 0) return null
        // \u76f8\u90bb\u4e09\u683c\u5408\u8d77\u6765\u6bd4,\u6b63\u597d\u843d\u5728\u4e24\u683c\u4ea4\u754c\u7684\u989c\u8272\u4e0d\u4f1a\u88ab\u5206\u6563
        fun at(i: Int) = (i + BUCKETS) % BUCKETS
        val best = (0 until BUCKETS).maxBy { weight[at(it - 1)] + weight[it] + weight[at(it + 1)] }
        val share = (count[at(best - 1)] + count[best] + count[at(best + 1)]).toDouble() / total
        if (share < MIN_SHARE) return null
        // \u4e09\u683c\u7684\u52a0\u6743\u5e73\u5747,\u4ee5\u4e2d\u95f4\u4e00\u683c\u4e3a\u51c6\u5904\u7406 0/360 \u7684\u63a5\u7f1d
        var sum = 0.0
        var w = 0.0
        for (d in -1..1) {
            val i = at(best + d)
            sum += (best + d + 0.5) * (360.0 / BUCKETS) * weight[i]
            w += weight[i]
        }
        return (((sum / w) % 360 + 360) % 360).toFloat()
    }

    /**
     * \u7528\u8272\u76f8 [hue] \u505a\u5f3a\u8c03\u8272,\u8fd4\u56de(\u5f3a\u8c03\u8272, \u4e0a\u9762\u7684\u6587\u5b57\u8272)\u3002
     * \u4e0a\u9762\u767d\u5b57\u7684\u5bf9\u6bd4\u5ea6\u4e0d\u4f4e\u4e8e\u9ed8\u8ba4\u84dd\u8272,\u548c\u9875\u9762\u80cc\u666f\u7684\u5bf9\u6bd4\u5ea6\u4e0d\u4f4e\u4e8e 3:1;\u5b9e\u5728\u8c03\u4e0d\u51fa\u6765\u65f6\u7528\u9ed8\u8ba4\u84dd\u8272\u3002
     */
    fun tone(hue: Float, dark: Boolean): Pair<Color, Color> {
        val base = if (dark) DarkColors else LightColors
        val floor = contrast(base.accent, base.onAccent)
        // \u4ece\u4eae\u5f80\u6697\u627e\u7b2c\u4e00\u4e2a\u767d\u5b57\u591f\u6e05\u695a\u7684;\u6df1\u8272\u4e0b\u518d\u8981\u6c42\u6bd4\u9875\u9762\u80cc\u666f\u4eae\u5f97\u591f
        var l = if (dark) 0.70f else 0.60f
        while (l >= 0.15f) {
            val c = Color.hsl(hue, 0.7f, l)
            if (contrast(c, Color.White) >= floor && contrast(c, base.bg) >= 3.0) return c to Color.White
            l -= 0.01f
        }
        return base.accent to base.onAccent
    }

    private fun hueOf(r: Float, g: Float, b: Float, hi: Float, lo: Float): Float {
        val d = hi - lo
        if (d == 0f) return 0f
        val h = when (hi) {
            r -> 60f * (((g - b) / d) % 6f)
            g -> 60f * ((b - r) / d + 2f)
            else -> 60f * ((r - g) / d + 4f)
        }
        return (h + 360f) % 360f
    }
}

/** WCAG 2 \u5bf9\u6bd4\u5ea6\u3002 */
internal fun contrast(a: Color, b: Color): Double {
    val la = luminance(a)
    val lb = luminance(b)
    return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
}

/** WCAG 2 \u76f8\u5bf9\u4eae\u5ea6(sRGB)\u3002 */
internal fun luminance(c: Color): Double {
    fun channel(v: Float): Double = if (v <= 0.03928f) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
    return 0.2126 * channel(c.red) + 0.7152 * channel(c.green) + 0.0722 * channel(c.blue)
}
