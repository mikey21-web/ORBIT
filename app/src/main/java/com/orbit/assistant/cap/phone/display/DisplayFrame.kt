package com.orbit.assistant.cap.phone.display

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect

/**
 * \u7cfb\u7edf\u628a\u903b\u8f91\u753b\u9762\u987a\u65f6\u9488\u65cb\u8f6c\u5230\u56fa\u5b9a\u7684\u7269\u7406\u7f13\u51b2;\u53cd\u5411\u8f6c\u56de\u6765,\u8ba9\u9884\u89c8\u3001PNG \u548c OCR \u90fd\u7528\u5e94\u7528\u7684\u903b\u8f91\u5750\u6807\u3002
 * \u76f4\u63a5\u753b\u5230\u76ee\u6807\u5c3a\u5bf8,\u4e0d\u4e3a\u6bcf\u5f20\u9884\u89c8\u53e6\u5efa\u4e00\u5f20\u5168\u5c3a\u5bf8\u7684\u4e2d\u95f4\u56fe;\u6e90\u77e9\u5f62\u4e0d\u542b ImageReader \u7684\u884c\u586b\u5145\u3002
 */
internal fun uprightDisplayFrame(
    buffer: Bitmap,
    geometry: DisplayFrameGeometry,
    maxWidth: Int = geometry.width,
    paint: Paint = Paint(Paint.FILTER_BITMAP_FLAG),
): Bitmap {
    val (width, height) = geometry.previewSize(maxWidth)
    val result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    Canvas(result).apply {
        scale(width.toFloat() / geometry.width, height.toFloat() / geometry.height)
        when (geometry.rotation) {
            1 -> { translate(0f, geometry.bufferWidth.toFloat()); rotate(-90f) }
            2 -> { translate(geometry.bufferWidth.toFloat(), geometry.bufferHeight.toFloat()); rotate(180f) }
            3 -> { translate(geometry.bufferHeight.toFloat(), 0f); rotate(90f) }
        }
        val content = Rect(0, 0, geometry.bufferWidth, geometry.bufferHeight)
        drawBitmap(buffer, content, content, paint)
    }
    return result
}
