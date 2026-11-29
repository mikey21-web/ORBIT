package com.orbit.assistant.task

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** \u524d\u53f0\u6d3e\u6d3b\u65f6\u9644\u7684\u8865\u5145\u8bf4\u660e\u968f\u5f00\u59cb\u4efb\u52a1\u7684\u8bf7\u6c42\u4ea4\u7ed9\u670d\u52a1;\u4e0d\u9644\u5c31\u4e0d\u5e26\u8fd9\u4e00\u9879\u3002 */
class TaskServiceBriefTest {
    @Test fun startCarriesBrief() {
        val extras = TaskService.startExtras("\u8ba2\u660e\u65e9\u7684\u7968", conversationId = "c1", messageId = null, brief = "x").toMap()
        assertEquals("x", extras[TaskService.EXTRA_BRIEF])
        assertEquals("\u8ba2\u660e\u65e9\u7684\u7968", extras[TaskService.EXTRA_GOAL])
        assertEquals("c1", extras[TaskService.EXTRA_CONVERSATION])
        assertFalse(TaskService.EXTRA_MESSAGE_ID in extras)
        val plain = TaskService.startExtras("\u8ba2\u7968", conversationId = null, messageId = null, brief = null).toMap()
        assertFalse(TaskService.EXTRA_BRIEF in plain)
        assertFalse(TaskService.EXTRA_CONVERSATION in plain)
    }
}
