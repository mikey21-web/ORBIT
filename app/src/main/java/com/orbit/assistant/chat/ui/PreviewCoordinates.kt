package com.orbit.assistant.chat.ui

import kotlin.math.min

/** ContentScale.Fit + \u5c45\u4e2d\u663e\u793a\u7684\u9006\u53d8\u6362\uff1b\u7559\u767d\u3001\u975e\u6cd5\u5c3a\u5bf8\u548c\u753b\u9762\u5916\u7684\u89e6\u70b9\u4e00\u5f8b\u4e0d\u9001\u7ed9\u8bbe\u5907\u3002 */
internal fun previewPoint(x: Float, y: Float, viewWidth: Int, viewHeight: Int, imageWidth: Int, imageHeight: Int): Pair<Int, Int>? {
    if (viewWidth <= 0 || viewHeight <= 0 || imageWidth <= 0 || imageHeight <= 0 || !x.isFinite() || !y.isFinite()) return null
    val scale = min(viewWidth.toFloat() / imageWidth, viewHeight.toFloat() / imageHeight)
    val left = (viewWidth - imageWidth * scale) / 2f
    val top = (viewHeight - imageHeight * scale) / 2f
    val px = (x - left) / scale
    val py = (y - top) / scale
    if (px < 0 || py < 0 || px >= imageWidth || py >= imageHeight) return null
    return px.toInt() to py.toInt()
}
