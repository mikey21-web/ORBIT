package com.orbit.assistant.media

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.orbit.assistant.core.screen.vision.ImageOps
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/** \u7528\u7cfb\u7edf Bitmap \u5b9e\u73b0\u7684\u56fe\u50cf\u5904\u7406;\u6539\u8fc7\u7684\u56fe\u6309 PNG \u8f93\u51fa(\u4e0d\u4e22\u7ec6\u8282),\u53ea\u6709 [toJpeg] \u51fa JPEG\u3002 */
object BitmapImageOps : ImageOps {
    /** \u4eae\u5ea6\u4f4e\u4e8e\u5b83\u7684\u50cf\u7d20\u7b97\u9ed1\u3002 */
    private const val BLACK_LUMA = 16
    private const val BLACK_SHARE = 0.98
    /** \u5224\u5168\u9ed1\u65f6\u6700\u591a\u62bd\u8fd9\u4e48\u591a\u4e2a\u70b9,\u6574\u5c4f\u9010\u70b9\u770b\u592a\u6162\u3002 */
    private const val SAMPLE_SIDE = 64

    private fun decode(img: ByteArray): Bitmap =
        BitmapFactory.decodeByteArray(img, 0, img.size) ?: throw IllegalArgumentException("not a decodable image")

    private inline fun <T> use(img: ByteArray, block: (Bitmap) -> T): T {
        val bmp = decode(img)
        try { return block(bmp) } finally { bmp.recycle() }
    }

    private fun Bitmap.encode(format: Bitmap.CompressFormat, quality: Int): ByteArray =
        ByteArrayOutputStream().also { compress(format, quality, it) }.toByteArray()

    /** \u7f16\u7801\u540e\u56de\u6536;\u7ed3\u679c\u53ef\u80fd\u5c31\u662f\u539f\u56fe(\u5c3a\u5bf8\u6ca1\u53d8\u65f6\u7cfb\u7edf\u76f4\u63a5\u8fd4\u56de\u539f\u56fe),\u91cd\u590d\u56de\u6536\u65e0\u5bb3\u3002 */
    private fun Bitmap.png(): ByteArray = try { encode(Bitmap.CompressFormat.PNG, 100) } finally { recycle() }

    private fun toPx(n: Int, size: Int) = (n * (size - 1) / 999.0).roundToInt().coerceIn(0, size - 1)

    private fun luma(c: Int) = (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000

    override fun size(img: ByteArray): Pair<Int, Int> {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(img, 0, img.size, o)
        require(o.outWidth > 0 && o.outHeight > 0) { "not a decodable image" }
        return o.outWidth to o.outHeight
    }

    /** \u6bcf\u5757\u53d6\u771f\u5e73\u5747:\u4e00\u6b65\u7f29\u5230 8×8 \u53ea\u662f\u62bd\u70b9,\u540c\u4e00\u753b\u9762\u4e24\u6b21\u7ed3\u679c\u53ef\u80fd\u4e0d\u540c\u3002\u9010\u884c\u8bfb,\u4e0d\u4e00\u6b21\u62ff\u6574\u5c4f\u50cf\u7d20\u3002 */
    override fun aHash(img: ByteArray): Long = use(img) { bmp ->
        val w = bmp.width; val h = bmp.height
        val sum = LongArray(64); val count = IntArray(64)
        val row = IntArray(w)
        for (y in 0 until h) {
            bmp.getPixels(row, 0, w, 0, y, w, 1)
            val by = y * 8 / h * 8
            for (x in 0 until w) {
                val i = by + x * 8 / w
                sum[i] += luma(row[x]); count[i]++
            }
        }
        val gray = DoubleArray(64) { if (count[it] == 0) 0.0 else sum[it].toDouble() / count[it] }
        val mean = gray.sum() / 64.0
        gray.foldIndexed(0L) { i, acc, g -> if (g >= mean) acc or (1L shl i) else acc }
    }

    override fun toJpeg(img: ByteArray, maxSide: Int, quality: Int): ByteArray = use(img) { bmp ->
        val f = maxSide.toDouble() / max(bmp.width, bmp.height)
        val out = if (f < 1.0) {
            Bitmap.createScaledBitmap(bmp, max(1, (bmp.width * f).roundToInt()), max(1, (bmp.height * f).roundToInt()), true)
        } else bmp
        try { out.encode(Bitmap.CompressFormat.JPEG, quality) } finally { if (out !== bmp) out.recycle() }
    }

    override fun drawFrame(img: ByteArray, box: IntArray, expandPx: Int, strokePx: Int): ByteArray = use(img) { bmp ->
        require(box.size == 4) { "box must be [l, t, r, b]" }
        val out = bmp.copy(Bitmap.Config.ARGB_8888, true)
        val half = strokePx / 2f
        // \u63cf\u8fb9\u4ee5\u7ebf\u4e3a\u4e2d\u5fc3;\u53f3\u3001\u4e0b\u8fb9\u7684\u50cf\u7d20\u683c\u662f [r, r+1),\u6240\u4ee5\u7ebf\u8981\u843d\u5728 r+1 \u4e0a,\u56db\u6761\u8fb9\u624d\u4e00\u6837\u5bbd\u4e14\u90fd\u5728\u6846\u5185
        val rect = RectF(
            toPx(box[0], out.width) - expandPx + half, toPx(box[1], out.height) - expandPx + half,
            toPx(box[2], out.width) + 1 + expandPx - half, toPx(box[3], out.height) + 1 + expandPx - half,
        )
        val paint = Paint().apply { color = Color.RED; style = Paint.Style.STROKE; strokeWidth = strokePx.toFloat() }
        Canvas(out).drawRect(rect, paint)
        out.png()
    }

    override fun crop(img: ByteArray, box: IntArray): ByteArray = use(img) { bmp ->
        require(box.size == 4) { "box must be [l, t, r, b]" }
        val l = toPx(box[0], bmp.width); val t = toPx(box[1], bmp.height)
        val r = toPx(box[2], bmp.width); val b = toPx(box[3], bmp.height)
        require(r >= l && b >= t) { "empty box" }
        Bitmap.createBitmap(bmp, l, t, r - l + 1, b - t + 1).png()
    }

    override fun scale(img: ByteArray, factor: Double): ByteArray = use(img) { bmp ->
        require(factor > 0) { "factor must be positive" }
        Bitmap.createScaledBitmap(bmp, max(1, (bmp.width * factor).roundToInt()), max(1, (bmp.height * factor).roundToInt()), true)
            .png()
    }

    override fun pixels(img: ByteArray): IntArray = use(img) { bmp ->
        IntArray(bmp.width * bmp.height).also { bmp.getPixels(it, 0, bmp.width, 0, 0, bmp.width, bmp.height) }
    }

    override fun isMostlyBlack(img: ByteArray): Boolean = use(img) { bmp ->
        val sx = max(1, bmp.width / SAMPLE_SIDE); val sy = max(1, bmp.height / SAMPLE_SIDE)
        var total = 0; var black = 0
        for (y in 0 until bmp.height step sy) for (x in 0 until bmp.width step sx) {
            total++
            if (luma(bmp.getPixel(x, y)) < BLACK_LUMA) black++
        }
        black >= total * BLACK_SHARE
    }
}
