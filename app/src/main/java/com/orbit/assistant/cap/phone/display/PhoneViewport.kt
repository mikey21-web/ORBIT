package com.orbit.assistant.cap.phone.display

import kotlin.math.roundToInt

internal data class PhoneViewport(val width: Int, val height: Int, val dpi: Int)

/** \u50cf\u7d20\u6bd4\u4f8b\u8ddf\u968f\u53ef\u7528\u753b\u9762\u533a\uff1b\u5c0f\u4fa7\u680f\u964d\u4f4e\u663e\u793a\u5bc6\u5ea6\uff0c\u8ba9\u5e94\u7528\u81f3\u5c11\u62e5\u6709 320dp \u7684\u5e03\u5c40\u5bbd\u5ea6\u3002 */
internal fun phoneViewport(width: Int, height: Int, deviceDpi: Int): PhoneViewport {
    require(width > 0 && height > 0 && deviceDpi > 0)
    val scale = minOf(1f, 2048f / maxOf(width, height))
    val w = (width * scale).roundToInt().coerceAtLeast(1)
    val h = (height * scale).roundToInt().coerceAtLeast(1)
    val dpi = minOf(deviceDpi * scale, w * 160f / 320f).roundToInt().coerceIn(72, 1000)
    return PhoneViewport(w, h, dpi)
}
