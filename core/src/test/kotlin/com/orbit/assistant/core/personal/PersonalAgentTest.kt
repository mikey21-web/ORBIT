package com.orbit.assistant.core.personal

import com.orbit.assistant.core.model.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class PersonalAgentTest {
    private class Store(initial: PersonalState = PersonalState()) : PersonalStore {
        override val state = MutableStateFlow(initial)
        override fun update(change: (PersonalState) -> PersonalState) { state.value = change(state.value) }
    }
    private class Actions : PersonalActions {
        val started = mutableListOf<Pair<String, String>>()
        val revised = mutableListOf<Pair<String, String>>()
        override fun start(conversationId: String, goal: String) { started += conversationId to goal }
        override fun revise(conversationId: String, instruction: String): String { revised += conversationId to instruction; return "\u5df2\u8865\u5145" }
        override fun cancel(conversationId: String) = "\u5df2\u8bf7\u6c42\u505c\u6b62"
        override fun remember(text: String, quote: String) = "\u5df2\u8bb0\u4f4f"
        override fun memory() = ""
    }
    private class Model(contextTokens: Int = 128_000, val block: suspend (List<Message>) -> ModelReply) : ChatModel {
        override val capabilities = Capabilities(true, false, contextTokens, false)
        override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>) = block(messages)
    }
    private fun text(value: String) = ModelReply(listOf(Part.Text(value)), StopReason.EndTurn, null)
    private fun call(id: String, name: String, args: String) = ModelReply(listOf(Part.ToolCall(id, name, args)), StopReason.ToolUse, null)
    private fun flatten(messages: List<Message>) = messages.flatMap { it.parts }.filterIsInstance<Part.Text>().joinToString("\n") { it.text }

    @Test fun chatDoesNotCreateWorkAndLaterTurnReceivesHistory() = runTest {
        val store = Store()
        val actions = Actions()
        val histories = mutableListOf<String>()
        val agent = PersonalAgent(store, backgroundScope, { Model { histories += flatten(it); text("\u63a5\u7740\u804a") } }, actions)
        agent.send("\u6628\u5929\u6211\u60f3\u505a\u4e00\u4e2a\u4e2a\u4eba\u52a9\u624b")
        runCurrent()
        agent.send("\u7ee7\u7eed\u6628\u5929\u90a3\u4e2a\u60f3\u6cd5")
        runCurrent()
        assertTrue(actions.started.isEmpty())
        assertEquals(2, histories.size)
        assertTrue(histories.last().contains("\u6628\u5929\u6211\u60f3\u505a\u4e00\u4e2a\u4e2a\u4eba\u52a9\u624b"))
        assertEquals(2, store.state.value.messages.count { it.role == "assistant" })
        assertTrue(store.state.value.messages.none { it.systemType != null })
    }

    @Test fun replyMetadataIsKeptOutOfConversationText() = runTest {
        val prefix = "[\u53d1\u9001\u65f6\u95f4\uff1a2026-11-05T05:30:00+08:00[Asia/Shanghai]]\n\u4efb\u52a1\u5df2\u53d7\u7406 [task-id]\uff1a\n"
        val previous = PersonalMessage("previous", "assistant", prefix + "\u4e0a\u6b21\u627e\u5230\u4e24\u7bc7\u3002", 1L)
        val receipt = PersonalMessage("receipt", "task", "\u6574\u7406\u9605\u8bfb\u6e05\u5355", 2L, "task-id")
        val store = Store(PersonalState(messages = listOf(previous, receipt)))
        val agent = PersonalAgent(store, backgroundScope, { Model { history ->
            assertEquals("\u4e0a\u6b21\u627e\u5230\u4e24\u7bc7\u3002\n\u63a5\u7740\u8bf4", flatten(history))
            text(prefix + "\u73b0\u5728\u627e\u5230\u7b2c\u4e09\u7bc7\u3002")
        } }, Actions())
        agent.send("\u63a5\u7740\u8bf4")
        runCurrent()
        assertEquals("\u4e0a\u6b21\u627e\u5230\u4e24\u7bc7\u3002", previous.conversationText())
        assertEquals("\u73b0\u5728\u627e\u5230\u7b2c\u4e09\u7bc7\u3002", store.state.value.messages.last().text)
        assertEquals("\u7528\u6237\u539f\u8bdd\u91cc\u63d0\u5230\u4e86\u4efb\u52a1\u5df2\u53d7\u7406", previous.copy(role = "user", text = "\u7528\u6237\u539f\u8bdd\u91cc\u63d0\u5230\u4e86\u4efb\u52a1\u5df2\u53d7\u7406").conversationText())
    }

    @Test fun delegatedTaskDoesNotBlockAnotherChatAndResultIsDeliveredOnce() = runTest {
        val store = Store()
        val actions = Actions()
        var invocation = 0
        val model = Model {
            when (invocation++) {
                0 -> call("c1", "delegate_task", """{"title":"\u6574\u7406\u8d44\u6599","goal":"\u67e5\u627e\u5f00\u6e90\u4e2a\u4eba\u52a9\u624b\u9879\u76ee"}""")
                1 -> text("\u4efb\u52a1\u5df2\u7ecf\u53d7\u7406\uff0c\u4f60\u53ef\u4ee5\u7ee7\u7eed\u804a\u3002")
                else -> text("\u6211\u4eec\u804a\u804a\u4f60\u7684\u65b0\u60f3\u6cd5\u3002")
            }
        }
        val agent = PersonalAgent(store, backgroundScope, { model }, actions)
        agent.send("\u5e2e\u6211\u67e5\u51e0\u4e2a\u5f00\u6e90\u4e2a\u4eba\u52a9\u624b\u9879\u76ee"); runCurrent()
        val task = store.state.value.tasks.single()
        assertEquals(1, actions.started.size)
        agent.send("\u5bf9\u4e86\uff0c\u6211\u60f3\u804a\u804a\u6700\u8fd1\u7684\u56f0\u60d1"); runCurrent()
        assertEquals(1, actions.started.size)
        assertTrue(store.state.value.messages.last().text.contains("\u65b0\u60f3\u6cd5"))
        agent.updateTask(task.id, "completed", result = "\u627e\u5230\u4e86\u4e24\u4e2a\u9879\u76ee")
        agent.updateTask(task.id, "completed", result = "\u627e\u5230\u4e86\u4e24\u4e2a\u9879\u76ee")
        assertEquals(1, store.state.value.messages.count { it.role == "assistant" && it.taskId == task.id })
        assertFalse(store.state.value.messages.single { it.role == "assistant" && it.taskId == task.id }.systemType != null)
        assertTrue(store.state.value.tasks.single().delivered)
    }

    @Test fun explicitAmendmentTargetsOwnedTaskWithoutCreatingNewOne() = runTest {
        val task = PersonalTask("owned", "thread", "\u8d44\u6599", "\u67e5\u8d44\u6599", "user", 1L, status = "running", detail = "\u7b49\u5f85\u5f00\u59cb", detailSystemType = "waiting")
        val store = Store(PersonalState(tasks = listOf(task)))
        val actions = Actions()
        var invocation = 0
        val agent = PersonalAgent(store, backgroundScope, { Model {
            if (invocation++ == 0) call("c1", "revise_task", """{"task_id":"owned","instruction":"\u53ea\u770b\u5f00\u6e90\u9879\u76ee"}""") else text("\u8303\u56f4\u5df2\u66f4\u65b0")
        } }, actions)
        agent.send("\u521a\u624d\u7684\u8d44\u6599\u53ea\u770b\u5f00\u6e90\u9879\u76ee"); runCurrent()
        assertEquals(listOf("thread" to "\u53ea\u770b\u5f00\u6e90\u9879\u76ee"), actions.revised)
        assertTrue(actions.started.isEmpty())
        assertEquals(1, store.state.value.tasks.size)
        assertEquals("task_amendment", store.state.value.tasks.single().detailSystemType)
        assertEquals("\u8865\u5145\uff1a\u53ea\u770b\u5f00\u6e90\u9879\u76ee", store.state.value.tasks.single().detail)
    }

    @Test fun duplicateDelegationInOneTurnCannotLaunchWorkTwice() = runTest {
        val store = Store()
        val actions = Actions()
        var invocation = 0
        val agent = PersonalAgent(store, backgroundScope, { Model {
            if (invocation++ < 2) call("c" + invocation, "delegate_task", """{"title":"\u8d44\u6599","goal":"\u67e5\u8d44\u6599"}""")
            else text("\u5df2\u53d7\u7406")
        } }, actions)
        agent.send("\u5e2e\u6211\u67e5\u8d44\u6599"); runCurrent()
        assertEquals(1, actions.started.size)
        assertEquals(1, store.state.value.tasks.size)
    }

    @Test fun invalidTaskIdCannotModifyAnotherConversation() = runTest {
        val actions = Actions()
        var invocation = 0
        val agent = PersonalAgent(Store(), backgroundScope, { Model {
            if (invocation++ == 0) call("c1", "revise_task", """{"task_id":"other","instruction":"\u6539\u4e00\u4e0b"}""") else text("\u627e\u4e0d\u5230\u8fd9\u9879\u4efb\u52a1")
        } }, actions)
        agent.send("\u6539\u4e00\u4e0b\u4efb\u52a1"); runCurrent()
        assertTrue(actions.revised.isEmpty())
    }

    @Test fun messageArrivingDuringReplyIsHandledOnNextTurn() = runTest {
        val store = Store()
        val release = CompletableDeferred<Unit>()
        var invocation = 0
        val histories = mutableListOf<String>()
        val agent = PersonalAgent(store, backgroundScope, { Model {
            histories += flatten(it)
            if (invocation++ == 0) release.await()
            text("\u56de\u590d" + invocation)
        } }, Actions())
        agent.send("\u7b2c\u4e00\u53e5"); runCurrent()
        agent.send("\u7b2c\u4e8c\u53e5"); runCurrent()
        assertEquals(2, store.state.value.messages.count { it.role == "user" })
        release.complete(Unit); runCurrent()
        assertEquals(2, histories.size)
        assertTrue(histories.last().contains("\u7b2c\u4e8c\u53e5"))
        assertFalse(store.state.value.messages.any { !it.handled })
    }

    @Test fun pendingMessagesBeyondTheHistoryLimitAreSentInOrder() = runTest {
        val sent = List(62) { "queued message $it" }
        assertPendingMessagesReachModel(sent)
    }

    @Test fun pendingMessagesBeyondTheTokenBudgetAreSentInOrder() = runTest {
        val sent = List(3) { "queued message $it " + "x".repeat(8_000) }
        assertPendingMessagesReachModel(sent, contextTokens = 6_000)
    }

    @Test fun oversizedPendingMessageIsLocalizedAndDoesNotBlockNextMessage() = runTest {
        val store = Store()
        val received = mutableListOf<String>()
        val agent = PersonalAgent(store, backgroundScope, { Model(6_000) { history ->
            received += flatten(history)
            text("reply")
        } }, Actions())
        agent.send("x".repeat(29_000))
        agent.send("next message")
        runCurrent()

        assertTrue(store.state.value.messages.any { it.error && it.systemType == "context_long" })
        assertTrue(received.any { it.contains("next message") })
        assertFalse(store.state.value.messages.any { it.role == "user" && !it.handled })
    }

    private fun TestScope.assertPendingMessagesReachModel(sent: List<String>, contextTokens: Int = 128_000) {
        val store = Store()
        val received = mutableListOf<String>()
        val model = Model(contextTokens) { history ->
            val pending = store.state.value.messages.filterNot { it.handled }.map { it.text }.toSet()
            received += history.filter { it.role == Role.User }
                .flatMap { it.parts }.filterIsInstance<Part.Text>().map { it.text }.filter { it in pending }
            text("reply")
        }
        val agent = PersonalAgent(store, backgroundScope, { model }, Actions())
        sent.forEach(agent::send)
        runCurrent()

        assertEquals(sent.size, received.size)
        assertEquals(sent, received)
        assertFalse(store.state.value.messages.any { !it.handled })
    }

    @Test fun restartDoesNotReplayPendingActionsAndRetainsHistory() = runTest {
        val store = Store(PersonalState(messages = listOf(PersonalMessage("pending", "user", "\u67e5\u8d44\u6599", 1, handled = false))))
        val actions = Actions()
        PersonalAgent(store, backgroundScope, { error("must not call model on recovery") }, actions)
        runCurrent()
        assertTrue(actions.started.isEmpty())
        assertTrue(store.state.value.messages.first().handled)
        assertTrue(store.state.value.messages.last().error)
        assertTrue(store.state.value.messages.last().systemType != null)
        assertFalse(store.state.value.messages.first().systemType != null)
    }

    @Test fun compactionAdvancesOnlyPastMessagesInTheSummaryRequest() = runTest {
        val messages = List(53) { i ->
            val body = if (i < 2) "entry-$i " + "x".repeat(26_000) else "entry-$i"
            PersonalMessage("old-$i", "user", body, i.toLong())
        }
        val store = Store(PersonalState(messages = messages))
        val inputs = mutableListOf<String>()
        val agent = PersonalAgent(store, backgroundScope, { Model { inputs += flatten(it); text("\u6458\u8981") } }, Actions())
        agent.send("\u7ee7\u7eed")
        runCurrent()

        assertEquals(1, store.state.value.covered)
        assertTrue(inputs.first().contains(messages[0].text))
        assertFalse(inputs.first().contains("entry-1 "))
        assertEquals(messages, store.state.value.messages.take(messages.size))
    }

    @Test fun oversizedHistoryEntryIsCoveredAfterAllItsPartsAreSummarized() = runTest {
        val marker = "end-of-long-entry"
        val messages = List(53) { i ->
            val body = if (i == 0) "x".repeat(51_000) + marker else "entry-$i"
            PersonalMessage("old-$i", "assistant", body, i.toLong())
        }
        val store = Store(PersonalState(messages = messages))
        val inputs = mutableListOf<String>()
        val agent = PersonalAgent(store, backgroundScope, { Model { inputs += flatten(it); text("\u6458\u8981") } }, Actions())
        agent.send("\u7ee7\u7eed")
        runCurrent()

        assertEquals(1, store.state.value.covered)
        assertTrue(inputs.dropLast(1).size > 1)
        assertTrue(inputs.dropLast(1).all { it.length <= 50_000 })
        assertTrue(inputs.dropLast(1).last().contains(marker))
    }

    @Test fun noModelIsAnHonestErrorNotASimulatedReply() = runTest {
        val store = Store()
        val agent = PersonalAgent(store, backgroundScope, { null }, Actions())
        agent.send("\u4f60\u597d"); runCurrent()
        assertTrue(store.state.value.messages.last().error)
        assertTrue(store.state.value.messages.last().text.contains("\u4e3b\u6a21\u578b"))
        assertTrue(store.state.value.messages.last().systemType != null)
    }

    @Test fun timeoutProducesPersistedSystemMessage() = runTest {
        val store = Store()
        val agent = PersonalAgent(store, backgroundScope, { Model { awaitCancellation() } }, Actions())
        agent.send("\u4f60\u597d")
        runCurrent()
        advanceTimeBy(150_001)
        runCurrent()
        val message = store.state.value.messages.last()
        assertTrue(message.error)
        assertTrue(message.systemType != null)
        assertTrue(message.text.contains("\u8d85\u65f6"))
        val restored = Json.decodeFromString<PersonalState>(Json.encodeToString(store.state.value))
        assertTrue(restored.messages.last().systemType != null)
    }

    @Test fun legacyRecordsAndOrdinaryMessagesAreNotInferredFromText() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val legacy = """{"messages":[{"id":"old","role":"assistant","text":"\u8fd9\u6b21\u56de\u590d\u8d85\u65f6\u4e86\u3002\u5df2\u6709\u4efb\u52a1\u4e0d\u4f1a\u56e0\u6b64\u91cd\u505a\uff0c\u4f60\u53ef\u4ee5\u7ee7\u7eed\u53d1\u6d88\u606f\u3002","at":1,"error":true}]}"""
        val state = json.decodeFromString<PersonalState>(legacy)
        assertFalse(state.messages.single().systemType != null)
        val ordinary = state.messages.single().copy(id = "normal", error = false)
        val system = ordinary.copy(id = "system", systemType = "timeout")
        val restored = json.decodeFromString<PersonalState>(json.encodeToString(state.copy(messages = listOf(ordinary, system))))
        assertFalse(restored.messages[0].systemType != null)
        assertTrue(restored.messages[1].systemType != null)
    }

    @Test fun cancelledTaskCannotLaterDeliverAFakeSuccess() = runTest {
        val task = PersonalTask("owned", "thread", "\u8d44\u6599", "\u67e5\u8d44\u6599", "user", 1L)
        val store = Store(PersonalState(tasks = listOf(task)))
        val agent = PersonalAgent(store, backgroundScope, { null }, Actions())
        agent.updateTask("owned", "cancelled", result = "\u7528\u6237\u505c\u6b62\u4e86")
        agent.updateTask("owned", "completed", result = "\u4e0d\u5e94\u9001\u8fbe")
        assertEquals("cancelled", store.state.value.tasks.single().status)
        assertEquals(listOf("\u7528\u6237\u505c\u6b62\u4e86"), store.state.value.messages.map { it.text })
    }

    @Test fun longConversationCreatesCheckpointWithoutDeletingOriginals() = runTest {
        val original = (1..56).map { PersonalMessage("old-" + it, if (it % 2 == 0) "assistant" else "user", "\u539f\u8bdd" + it, it.toLong()) }
        val store = Store(PersonalState(messages = original))
        var summaries = 0
        val model = object : ChatModel {
            override val capabilities = Capabilities(true, false, 128_000, false)
            override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>): ModelReply {
                if (tools.isEmpty()) { summaries++; return text("\u7528\u6237\u6b63\u5728\u63a2\u7d22\u4e00\u4e2a\u957f\u671f\u4e2a\u4eba\u52a9\u624b\uff0c\u5c1a\u672a\u6388\u6743\u884c\u52a8\u3002") }
                return text("\u6211\u4eec\u7ee7\u7eed\u804a")
            }
        }
        val agent = PersonalAgent(store, backgroundScope, { model }, Actions())
        agent.send("\u7ee7\u7eed\u521a\u624d\u7684\u60f3\u6cd5"); runCurrent()
        assertEquals(1, summaries)
        assertTrue(store.state.value.covered > 0)
        assertTrue(store.state.value.summary.contains("\u5c1a\u672a\u6388\u6743"))
        assertEquals(original, store.state.value.messages.take(56))
    }

    @Test fun legacyCancelledPlaceholderReceivesLateSummary() = runTest {
        val legacy = """{"tasks":[{"id":"owned","conversationId":"thread","title":"\u8d44\u6599","goal":"\u67e5\u8d44\u6599","sourceId":"user","at":1,"status":"cancelled","result":"\u5df2\u53d6\u6d88","delivered":true}],"messages":[{"id":"m","role":"assistant","text":"\u5df2\u53d6\u6d88","at":2,"taskId":"owned"}]}"""
        val json = Json { encodeDefaults = true }
        val restored = decodePersonalState(json, legacy)
        assertEquals("task_cancelled", restored.tasks.single().resultSystemType)
        assertTrue(restored.tasks.single().needsRefresh)
        val store = Store(decodePersonalState(json, json.encodeToString(restored)))
        val agent = PersonalAgent(store, backgroundScope, { null }, Actions())
        agent.updateTask("owned", "cancelled", result = "\u627e\u5230\u4e24\u4e2a\u9879\u76ee")
        assertEquals("\u627e\u5230\u4e24\u4e2a\u9879\u76ee", store.state.value.tasks.single().result)
        assertEquals("\u627e\u5230\u4e24\u4e2a\u9879\u76ee", store.state.value.messages.single().text)
        assertEquals(1, store.state.value.messages.size)
    }

    @Test fun migrationDoesNotMarkOrdinaryOrAlreadyRewrittenUnmarkedText() {
        val json = Json { encodeDefaults = true }
        val task = PersonalTask("owned", "thread", "\u8d44\u6599", "\u67e5\u8d44\u6599", "user", 1L, status = "cancelled", result = "\u5df2\u53d6\u6d88", delivered = true)
        val message = PersonalMessage("m", "assistant", "\u5df2\u53d6\u6d88", 2L, taskId = "owned")
        val current = PersonalState(tasks = listOf(task), messages = listOf(message))
        val rewritten = json.encodeToString(current)
        assertTrue(rewritten.contains("\"resultSystemType\":null"))
        assertTrue(rewritten.contains("\"systemType\":null"))
        val reopened = decodePersonalState(json, rewritten)
        assertEquals(current, reopened)
        assertFalse(reopened.tasks.single().needsRefresh)

        val legacyOrdinary = """{"tasks":[{"id":"owned","conversationId":"thread","title":"\u8d44\u6599","goal":"\u67e5\u8d44\u6599","sourceId":"user","at":1,"status":"cancelled","result":"\u666e\u901a\u7ed3\u679c","delivered":true}],"messages":[{"id":"m","role":"assistant","text":"\u666e\u901a\u7ed3\u679c","at":2,"taskId":"owned"}]}"""
        assertNull(decodePersonalState(json, legacyOrdinary).tasks.single().resultSystemType)
        assertNull(decodePersonalState(json, legacyOrdinary).messages.single().systemType)
    }

    @Test fun unmarkedCancellationTextIsNeverTreatedAsPlaceholder() = runTest {
        val task = PersonalTask("owned", "thread", "\u8d44\u6599", "\u67e5\u8d44\u6599", "user", 1L)
        val store = Store(PersonalState(tasks = listOf(task)))
        val agent = PersonalAgent(store, backgroundScope, { null }, Actions())
        agent.updateTask("owned", "cancelled", result = "\u5df2\u53d6\u6d88")
        agent.updateTask("owned", "cancelled", result = "\u4e0d\u5e94\u66ff\u6362")
        assertEquals("\u5df2\u53d6\u6d88", store.state.value.tasks.single().result)
        assertNull(store.state.value.tasks.single().resultSystemType)
        assertEquals("\u5df2\u53d6\u6d88", store.state.value.messages.single().text)
        assertNull(store.state.value.messages.single().systemType)
    }

    @Test fun lateStopSummaryUpdatesTheSameBubbleWithoutDuplicatingDelivery() = runTest {
        val task = PersonalTask("owned", "thread", "\u8d44\u6599", "\u67e5\u8d44\u6599", "user", 1L)
        val store = Store(PersonalState(tasks = listOf(task)))
        val agent = PersonalAgent(store, backgroundScope, { null }, Actions())
        agent.updateTask("owned", "cancelled", result = "\u5df2\u53d6\u6d88", resultSystemType = "task_cancelled")
        assertEquals("task_cancelled", store.state.value.messages.single().systemType)
        agent.updateTask("owned", "cancelled", result = "\u5df2\u53d6\u6d88", resultSystemType = "task_cancelled")
        assertEquals("task_cancelled", store.state.value.tasks.single().resultSystemType)
        agent.updateTask("owned", "cancelled", result = "\u627e\u5230\u4e24\u4e2a\u9879\u76ee\uff0c\u5c1a\u672a\u6574\u7406\u5b8c\u6210\u3002")
        assertEquals(1, store.state.value.messages.size)
        assertEquals("\u627e\u5230\u4e24\u4e2a\u9879\u76ee\uff0c\u5c1a\u672a\u6574\u7406\u5b8c\u6210\u3002", store.state.value.messages.single().text)
        assertNull(store.state.value.messages.single().systemType)
        assertNull(store.state.value.tasks.single().resultSystemType)
        assertEquals("cancelled", store.state.value.tasks.single().status)
    }

}
