package com.orbit.assistant.core.proactive

import com.orbit.assistant.core.general.NOTICES_READ
import com.orbit.assistant.core.learn.memory.TaskMemory
import com.orbit.assistant.core.learn.memory.TaskMemoryRecorder
import com.orbit.assistant.core.run.record.RunEvent


object NoticeRuns {
    
    fun readNotices(events: List<RunEvent>, noticeTurnInContext: Boolean): Boolean =
        noticeTurnInContext || events.any { it is RunEvent.Activity && it.label == NOTICES_READ }

    
    fun summary(task: TaskMemory, events: List<RunEvent>, noticeTurnInContext: Boolean): TaskMemory =
        if (readNotices(events, noticeTurnInContext)) task.copy(conclusion = TaskMemoryRecorder.outcome(events)) else task
}
