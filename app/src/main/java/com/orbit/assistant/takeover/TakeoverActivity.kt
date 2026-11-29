package com.orbit.assistant.takeover

import android.app.Activity
import android.os.Bundle
import com.orbit.assistant.task.TaskService

/** \u4e0d\u663e\u793a\u754c\u9762:\u628a\u901a\u77e5\u91cc\u70b9\u7684\u63a5\u7ba1\u6309\u94ae\u8f6c\u7ed9\u4efb\u52a1\u670d\u52a1\u540e\u7acb\u5373\u7ed3\u675f\u3002 */
class TakeoverActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val key = intent?.getIntExtra(TaskService.EXTRA_WAIT_KEY, -1)?.takeIf { it >= 0 }
        // \u6309\u94ae\u5c5e\u4e8e\u54ea\u4e2a\u4efb\u52a1;\u51e0\u4e2a\u4efb\u52a1\u540c\u65f6\u7b49\u63a5\u7ba1\u65f6\u4e0d\u80fd\u843d\u5230\u522b\u7684\u4efb\u52a1\u4e0a
        val run = intent?.getStringExtra(TaskService.EXTRA_RUN)
        when (intent?.action) {
            TaskService.ACTION_TAKE_OVER -> TaskService.takeOver(this, key, run)
            TaskService.ACTION_HAND_BACK -> TaskService.handBack(this, key, run)
            TaskService.ACTION_FINISHED_MYSELF -> TaskService.finishedMyself(this, key, run)
            TaskService.ACTION_SKIP -> TaskService.skip(this, key, run)
        }
        finish()
    }
}
