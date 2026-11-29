package com.orbit.assistant.task

import com.orbit.assistant.core.run.ManualControl

/** \u754c\u9762\u53ea\u4f9d\u8d56\u672c\u6b21\u8fd0\u884c\u7684\u63a7\u5236\u5165\u53e3\uff0c\u8bbe\u5907\u6d4b\u8bd5\u53ef\u66ff\u6362\u8f93\u5165\u7aef\u53e3\u3002 */
internal interface ScreenControl {
    val key: String
    val manualControl: ManualControl
    suspend fun beginScreenControl(): Boolean
    suspend fun continueAfterScreenControl()
    suspend fun resizeScreen(width: Int, height: Int): Boolean
    suspend fun touchScreen(width: Int, height: Int, x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Long, swipe: Boolean): Boolean
    suspend fun screenBack(width: Int, height: Int): Boolean
    suspend fun screenText(width: Int, height: Int, text: String): Boolean
}

/** \u624b\u673a\u9884\u89c8\u7ecf\u8fc7\u7f29\u653e\uff0c\u8f93\u5165\u7aef\u53e3\u4f7f\u7528\u5b8c\u6574\u865a\u62df\u5c4f\u50cf\u7d20\uff1b\u7f51\u9875\u4e5f\u8d70\u540c\u4e00\u6bd4\u4f8b\u8f6c\u6362\u3002 */
internal fun controlPoint(x: Int, y: Int, previewWidth: Int, previewHeight: Int, inputWidth: Int, inputHeight: Int): Pair<Int, Int> {
    require(previewWidth > 0 && previewHeight > 0 && inputWidth > 0 && inputHeight > 0)
    require(x in 0 until previewWidth && y in 0 until previewHeight)
    return (x.toLong() * inputWidth / previewWidth).toInt() to (y.toLong() * inputHeight / previewHeight).toInt()
}
