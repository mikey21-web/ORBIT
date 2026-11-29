package com.orbit.assistant

import androidx.test.platform.app.InstrumentationRegistry

/** \u8bbe\u5907\u6d4b\u8bd5\u4ece App \u6301\u6709\u7684 TaskCenter \u8bfb\u53d6\u72b6\u6001\uff1bTaskService \u53ea\u8d1f\u8d23 Android \u5bbf\u4e3b\u3002 */
object DeviceTaskState {
    private val center get() = (InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as OrbitApp).taskState
    val state get() = center.state
    val busy get() = center.busy
    val takeoverStage get() = center.takeoverStage
    val conversationId get() = center.conversationId
    val frames get() = center.frames
    val runs get() = center.runs
    val summarizing get() = center.summarizing
    val endedRunIds get() = center.endedRunIds
    fun run(conversationId: String) = center.run(conversationId)
}
