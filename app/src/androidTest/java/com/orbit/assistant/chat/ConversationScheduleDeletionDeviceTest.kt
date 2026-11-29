package com.orbit.assistant.chat

import android.app.NotificationManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.OrbitApp
import com.orbit.assistant.core.agent.Turn
import com.orbit.assistant.core.trigger.TriggerDefinition
import com.orbit.assistant.task.TriggerRuntime
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** \u771f\u673a\u8d70 App \u7684\u751f\u4ea7\u63a5\u7ebf\u4e0e\u771f\u5b9e\u6587\u4ef6:\u5220\u5386\u53f2\u4e0d\u5220\u8ba1\u5212,\u4fdd\u7559\u4e0b\u6765\u7684\u63d0\u9192\u53ea\u5199\u4e00\u6bb5\u65b0\u5386\u53f2\u3002 */
@RunWith(AndroidJUnit4::class)
class ConversationScheduleDeletionDeviceTest {
    @Test
    fun deletedConversationKeepsItsPlanAndStartsFreshHistoryOnNextDelivery() = runBlocking {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as OrbitApp
        val suffix = UUID.randomUUID().toString()
        val conversationId = "test-delete-schedule-$suffix"
        val planId = "test-plan-$suffix"
        val nextAt = System.currentTimeMillis() + 3_600_000
        val plan = TriggerDefinition(
            id = planId,
            threadId = conversationId,
            goal = "\u5b9a\u65f6\u63d0\u9192",
            nextAtMs = nextAt,
            intervalMs = 86_400_000,
            reminderText = "\u65b0\u7684\u63d0\u9192",
        )
        val notifications = app.getSystemService(NotificationManager::class.java)
        try {
            app.conversations.append(conversationId, Turn("\u65e7\u4efb\u52a1", "\u65e7\u7ed3\u679c", "succeeded"))
            app.conversations.setTitle(conversationId, "\u65e7\u5386\u53f2")
            TriggerRuntime.schedule(app, plan)
            assertEquals(1, app.conversationDeleter.impact(conversationId).schedules)

            app.conversationDeleter.delete(conversationId)

            assertEquals(emptyList<Turn>(), app.conversations.turns(conversationId))
            assertEquals(null, app.conversations.title(conversationId))
            assertEquals(plan, TriggerRuntime.list(app).singleOrNull { it.id == planId })

            TriggerRuntime.runNow(app, planId)

            val turns = app.conversations.turns(conversationId)
            assertEquals(1, turns.size)
            assertEquals("\u5b9a\u65f6\u63d0\u9192", turns.single().userText)
            assertEquals("\u65b0\u7684\u63d0\u9192", turns.single().outcome)
            assertTrue(turns.single().runId?.startsWith("reminder:$planId:") == true)
            assertEquals(nextAt, TriggerRuntime.list(app).single { it.id == planId }.nextAtMs)
        } finally {
            TriggerRuntime.snapshot(app).windows.filter { it.triggerId == planId }.forEach {
                notifications.cancel(it.key.hashCode())
            }
            TriggerRuntime.remove(app, planId)
            app.conversations.delete(conversationId)
        }
    }
}
