package com.orbit.assistant.ui

import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.orbit.assistant.core.trigger.TriggerDefinition
import com.orbit.assistant.core.trigger.editedTrigger
import com.orbit.assistant.core.trigger.toPlanDraft
import com.orbit.assistant.task.LocalScheduleAdmin
import com.orbit.assistant.task.TriggerRuntime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
import com.orbit.assistant.settings.ui.models.edit

/** \u6a21\u578b\u7ba1\u7406\u5bbf\u4e3b → \u672c\u673a\u5f52\u5c5e\u6821\u9a8c → \u6301\u4e45\u5316\u548c\u91cd\u6392\u671f\uff1b\u5de5\u5177\u89e3\u6790\u53e6\u7531 core \u5951\u7ea6\u6d4b\u8bd5\u8986\u76d6\u3002 */
@RunWith(AndroidJUnit4::class)
class ScheduleEditDeviceTest {
    @Test fun adminEditsTheSamePersistedPlanAndCannotEditAnotherConversation() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val id = UUID.randomUUID().toString()
        val owner = "schedule357-$id"
        val original = TriggerDefinition(id, owner, "old", System.currentTimeMillis() + 86_400_000,
            calendarTime = "08:00", calendarZone = "Asia/Shanghai", enabled = false)
        try {
            TriggerRuntime.schedule(context, original)
            val admin = LocalScheduleAdmin(context)
            val result = admin.edit(owner, id) { current ->
                editedTrigger(current.toPlanDraft().copy(content = "new", clock = "08:00,20:00"),
                    current, id, owner, System.currentTimeMillis())
            }
            assertNotNull(result)
            val saved = TriggerRuntime.list(context).single { it.id == id }
            assertEquals(owner, saved.threadId)
            assertEquals("new", saved.goal)
            assertFalse(saved.enabled)
            assertEquals(listOf("08:00", "20:00"), saved.calendarClocks())
            val reopened = com.orbit.assistant.task.FileTriggerStore(java.io.File(context.filesDir, "triggers-v3.json"))
            assertEquals(saved, reopened.get(id))
            val foreign = admin.edit("other", id) { error("must not edit a foreign plan") }
            assertNull(foreign)
            assertNull(TriggerRuntime.edit(context, owner, id) { it.copy(threadId = "other") })
            assertEquals(saved, TriggerRuntime.list(context).single { it.id == id })
        } finally {
            TriggerRuntime.remove(context, id)
        }
    }
}
