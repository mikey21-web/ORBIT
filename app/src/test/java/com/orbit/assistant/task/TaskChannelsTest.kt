package com.orbit.assistant.task

import android.app.NotificationManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Test

class TaskChannelsTest {
    // \u4fee\u590d 1 M4:\u300c\u9700\u8981\u4f60\u300d\u9891\u9053(\u63a5\u7ba1\u3001\u63d0\u95ee\u3001\u786e\u8ba4\u5171\u7528)\u5efa\u6210\u9ad8\u4f18\u5148\u7ea7
    @Test fun attentionChannelCreatedHigh() {
        assertEquals(NotificationManager.IMPORTANCE_HIGH, TaskService.CHANNEL_IMPORTANCE[TaskService.CHANNEL_ATTENTION])
    }

    // \u7ed3\u679c\u8981\u5f39\u51fa\u4e00\u6b21,\u8fdb\u5ea6\u4fdd\u6301\u5b89\u9759
    @Test fun resultHighProgressQuiet() {
        assertEquals(NotificationManager.IMPORTANCE_HIGH, TaskService.CHANNEL_IMPORTANCE[TaskService.CHANNEL_RESULT])
        assertEquals(NotificationManager.IMPORTANCE_LOW, TaskService.CHANNEL_IMPORTANCE["task_progress"])
    }

    // \u65e7\u7ed3\u679c\u9891\u9053\u5efa\u6210\u4e86\u8f83\u4f4e\u7ea7\u522b\u3001\u8c03\u4e0d\u9ad8:\u6362\u65b0 id,\u65e7 id \u8981\u5220\u6389
    @Test fun resultChannelUsesNewIdAndOldIsDeleted() {
        assertEquals("task_result_v2", TaskService.CHANNEL_RESULT)
        assertEquals("task_result", TaskService.OLD_CHANNEL_RESULT)
        assertNotEquals(TaskService.OLD_CHANNEL_RESULT, TaskService.CHANNEL_RESULT)
        assertFalse(TaskService.CHANNEL_IMPORTANCE.containsKey(TaskService.OLD_CHANNEL_RESULT))
    }
}
