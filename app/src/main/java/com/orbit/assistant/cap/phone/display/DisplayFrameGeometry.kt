package com.orbit.assistant.cap.phone.display

/** ROTATION_0/90/180/270 \u5206\u522b\u4e3a 0/1/2/3\u3002\u7269\u7406\u7f13\u51b2\u4e0d\u53d8,\u903b\u8f91\u5c4f\u5728\u56db\u5206\u4e4b\u4e00\u5708\u65f6\u4ea4\u6362\u5bbd\u9ad8\u3002 */
internal data class DisplayFrameGeometry(val bufferWidth: Int, val bufferHeight: Int, val rotation: Int) {
    private val sideways get() = rotation == 1 || rotation == 3
    val width: Int get() = if (sideways) bufferHeight else bufferWidth
    val height: Int get() = if (sideways) bufferWidth else bufferHeight

    /** \u89c6\u53e3\u4f7f\u7528\u65cb\u8f6c\u540e\u7684\u903b\u8f91\u5750\u6807\uff1b\u8c03\u6574\u7f13\u51b2\u533a\u65f6\u4fdd\u7559\u5f53\u524d\u65cb\u8f6c\u65b9\u5411\u3002 */
    fun resized(width: Int, height: Int): DisplayFrameGeometry =
        if (sideways) copy(bufferWidth = height, bufferHeight = width)
        else copy(bufferWidth = width, bufferHeight = height)

    /** \u6309\u77ed\u8fb9\u9650\u5236\u9884\u89c8:\u6a2a\u7ad6\u5c4f\u4fdd\u6301\u76f8\u8fd1\u7684\u50cf\u7d20\u91cf,\u907f\u514d\u6a2a\u5c4f\u53ea\u5269\u4e00\u6761\u4f4e\u5206\u8fa8\u7387\u753b\u9762\u3002 */
    fun previewWidth(shortSide: Int): Int =
        if (width > height) maxOf(1, (width.toLong() * shortSide / height).toInt()) else shortSide

    fun previewSize(maxWidth: Int): Pair<Int, Int> {
        val w = minOf(maxWidth, width)
        return w to maxOf(1, (height.toLong() * w / width).toInt())
    }
}
