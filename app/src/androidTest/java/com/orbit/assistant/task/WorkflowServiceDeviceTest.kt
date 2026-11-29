package com.orbit.assistant.task

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.OrbitApp
import com.orbit.assistant.ChineseUi
import com.orbit.assistant.cap.phone.a11y.DeviceSupport
import com.orbit.assistant.cap.phone.a11y.DeviceSupport.pollUntil
import com.orbit.assistant.core.model.*
import com.orbit.assistant.core.prompt.Prompts
import com.orbit.assistant.core.safety.verify.Verifier
import com.orbit.assistant.workflow.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

/** Real TaskService and phone tool; only model responses are deterministic. No external message is sent. */
@RunWith(AndroidJUnit4::class)
class WorkflowServiceDeviceTest {
    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()
    @Test fun serviceOpensSettingsThenPassesResultToNextStep() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val app = context.applicationContext as OrbitApp
        val shell = DeviceSupport.shell()
        DeviceSupport.service()
        val launchCount = AtomicInteger()
        val judgeCount = AtomicInteger()
        var sawPrevious = false
        val model = object : ChatModel {
            override val capabilities = Capabilities(toolCalls = true, vision = false, contextTokens = 64_000, reasoning = false)
            override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>): ModelReply {
                fun reply(text: String) = ModelReply(listOf(Part.Text(text)), StopReason.EndTurn, null)
                if (system == Prompts.role("outcome_judge")) { judgeCount.incrementAndGet(); return reply("""{"outcome":"done","reason":"verified fixture"}""") }
                if (system == Prompts.role("conversation_title")) return reply("\u591a\u6b65\u9aa4\u771f\u673a\u6d4b\u8bd5")
                if (system == Prompts.role("intent_gate")) return reply("ACT")
                if (system == Verifier.PROMPT) return reply(ScriptedModel.PASS)
                if (tools.isEmpty()) return reply("[]")
                val text = messages.flatMap { it.parts }.filterIsInstance<Part.Text>().joinToString("\n") { it.text }
                if (text.contains("WORKFLOW_STEP_TWO")) {
                    sawPrevious = text.contains("SETTINGS_OPENED_724")
                    return reply("\u5df2\u6839\u636e\u4e0a\u4e00\u6b65\u7ed3\u679c\u6574\u7406\uff1a\u7cfb\u7edf\u8bbe\u7f6e\u5df2\u6253\u5f00\uff0c\u672a\u4fee\u6539\u4efb\u4f55\u8bbe\u7f6e\u3002")
                }
                if (launchCount.getAndIncrement() == 0) return ModelReply(listOf(Part.ToolCall("open-settings", "phone_launch_app", """{"package":"com.android.settings"}""")), StopReason.ToolUse, null)
                assertTrue(testTasks.agentDisplayId.value > 0)
                assertTrue(shell.topTaskId(testTasks.agentDisplayId.value) >= 0)
                return reply("SETTINGS_OPENED_724\uff1a\u5df2\u6253\u5f00\u7cfb\u7edf\u8bbe\u7f6e\uff0c\u6ca1\u6709\u4fee\u6539\u8bbe\u7f6e\u3002")
            }
        }
        val store = app.workflows.store
        store.load()
        assertFalse(app.taskState.busy.value)
        testTasks.modelFactory = { _, _ -> model }
        testTasks.lightModelFactory = { _, _ -> model }
        testTasks.visionModelFactory = { _, _ -> null }
        val template = store.saveTemplate(UUID.randomUUID().toString(), 0, "\u591a\u6b65\u9aa4\u771f\u673a\u9a8c\u8bc1", listOf(
            WorkflowStep(title = "\u6253\u5f00\u8bbe\u7f6e", instruction = "WORKFLOW_STEP_ONE \u6253\u5f00\u7cfb\u7edf\u8bbe\u7f6e\uff0c\u4e0d\u4fee\u6539\u4efb\u4f55\u8bbe\u7f6e\u3002"),
            WorkflowStep(title = "\u6574\u7406\u7ed3\u679c", instruction = "WORKFLOW_STEP_TWO \u6839\u636e\u4e0a\u4e00\u6b65\u7ed3\u679c\u5199\u4e00\u53e5\u603b\u7ed3\uff0c\u4e0d\u64cd\u4f5c\u624b\u673a\u3002")))
        var id: String? = null
        try {
            id = app.workflows.start(template, "\u53ea\u6d4b\u8bd5\u6253\u5f00\u548c\u603b\u7ed3")
            val runId = id
            val end = pollUntil(90_000) { store.data.value.runs.find { it.id == runId }?.takeIf { it.phase in listOf(WorkflowPhase.Completed, WorkflowPhase.Review) } }
            assertEquals(end.toString(), WorkflowPhase.Completed, end?.phase)
            assertTrue(sawPrevious)
            assertEquals(2, judgeCount.get())
            assertEquals(2, end!!.completed)
            assertTrue(end.result.contains("\u7cfb\u7edf\u8bbe\u7f6e\u5df2\u6253\u5f00"))
            pollUntil(10_000) { (!app.taskState.busy.value).takeIf { it } }
        } finally {
            TaskService.cancel(context)
            pollUntil(10_000) { (!app.taskState.busy.value).takeIf { it } }
            testTasks.modelFactory = TaskEnvironment.defaultModelFactory
            testTasks.lightModelFactory = TaskEnvironment.defaultLightModelFactory
            testTasks.visionModelFactory = TaskEnvironment.defaultVisionModelFactory
            id?.let { runCatching { store.deleteRun(it) } }
            store.deleteTemplate(template.id, template.revision)
        }
    }
}
