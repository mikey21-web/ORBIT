package com.orbit.assistant.task

import androidx.test.platform.app.InstrumentationRegistry

/** \u771f\u673a\u6d4b\u8bd5\u7528:\u88ab\u6d4b App \u8fdb\u7a0b\u91cc\u90a3\u4e00\u4efd\u4efb\u52a1\u73af\u5883(\u6362\u6a21\u578b\u6765\u6e90\u3001\u8bc4\u6d4b\u94a9\u5b50\u3001\u770b\u5c4f\u5e55\u753b\u9762)\u3002 */
internal val testTasks: TaskEnvironment
    get() = TaskEnvironment.of(InstrumentationRegistry.getInstrumentation().targetContext)
