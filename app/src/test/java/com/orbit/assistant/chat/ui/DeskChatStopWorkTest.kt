package com.orbit.assistant.chat.ui

import com.orbit.assistant.cap.sandbox.ImportResult
import com.orbit.assistant.chat.BranchCopyResult
import com.orbit.assistant.chat.BranchWorkspace
import com.orbit.assistant.chat.ConversationStore
import com.orbit.assistant.chat.RetryAttachmentResult
import com.orbit.assistant.chat.RetryAttachmentStatus
import com.orbit.assistant.core.agent.DeskTurn
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.agent.Turn
import com.orbit.assistant.core.frontdesk.DeskBrain
import com.orbit.assistant.core.frontdesk.DeskLedger
import com.orbit.assistant.core.frontdesk.DeskReport
import com.orbit.assistant.core.frontdesk.DeskSink
import com.orbit.assistant.core.frontdesk.DeskTaskPort
import com.orbit.assistant.core.frontdesk.DeskToolExecutor
import com.orbit.assistant.core.frontdesk.DeskTools
import com.orbit.assistant.core.frontdesk.DispatchOutcome
import com.orbit.assistant.core.frontdesk.FrontDesk
import com.orbit.assistant.core.frontdesk.ReplyContext
import com.orbit.assistant.core.frontdesk.ReportPolicy
import com.orbit.assistant.i18n.ChineseTexts
import com.orbit.assistant.settings.AccessibilityState
import com.orbit.assistant.settings.Prerequisites
import com.orbit.assistant.settings.SystemStatus
import com.orbit.assistant.core.device.shell.BuiltinShellStatus
import com.orbit.assistant.takeover.Takeover
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.coroutines.CoroutineContext

/** \u505c\u6b62\u4f1a\u8bdd:\u9644\u4ef6\u51c6\u5907\u3001\u6c47\u62a5\u751f\u6210\u548c\u6700\u7ec8\u4fdd\u5b58\u7684\u53d6\u6d88\u8fb9\u754c\u3002 */
@OptIn(ExperimentalCoroutinesApi::class)
class DeskChatStopWorkTest {
    @get:Rule val texts = ChineseTexts()

    @get:Rule val tmp = TemporaryFolder()

    private val calls = mutableListOf<String>()
    private val actions = object : TaskActions {
        override fun start(goal: String, conversationId: String) { calls += "start:$goal" }
        override fun steer(conversationId: String, messageId: String, text: String) { calls += "steer:$text" }
        override fun enqueueFollowUp(conversationId: String, messageId: String, text: String, startIfIdle: Boolean): Boolean {
            calls += "queue:$text"
            return true
        }
        override fun cancel() { calls += "cancel" }
        override fun resume() {}
        override fun takeOver() {}
        override fun handBack() {}
        override fun finishedMyself() {}
        override fun skip() {}
        override fun answer(text: String) { calls += "answer:$text" }
        override fun answerIn(conversationId: String, text: String) { calls += "answer@$conversationId:$text" }
        override fun approve(key: Int) {}
        override fun decline(key: Int) {}
    }

    private val ready = SystemStatus(34, BuiltinShellStatus.Running, AccessibilityState.On, notificationsAllowed = true)
    private val ok = Prerequisites.check(ready, hasMainModel = true)

    /** \u540e\u53f0\u4efb\u52a1\u7aef\u53e3:\u6d3e\u51fa\u7684\u4efb\u52a1\u5404\u6709\u4e00\u6761\u53ef\u6539\u7684\u72b6\u6001\u6d41,\u7f16\u53f7 child-1\u3001child-2…… */
    private class FakePort : DeskTaskPort {
        val states = LinkedHashMap<String, MutableStateFlow<TaskState>>()
        val dispatched = mutableListOf<String>()
        val answered = mutableListOf<Pair<String, String>>()
        val cancelled = mutableListOf<String>()

        override fun dispatch(words: String, note: String, parentConversation: String): DispatchOutcome {
            val id = "child-${states.size + 1}"
            states[id] = MutableStateFlow(TaskState.Running(1, ""))
            dispatched += words
            return DispatchOutcome.Started(id)
        }

        override suspend fun dispatchWithFiles(parentConversation: String, prepare: suspend (child: String) -> String?): DispatchOutcome {
            val id = "child-${states.size + 1}"
            val words = prepare(id) ?: return DispatchOutcome.Failed("not_prepared")
            states[id] = MutableStateFlow(TaskState.Running(1, ""))
            dispatched += words
            return DispatchOutcome.Started(id)
        }

        override fun state(taskId: String): StateFlow<TaskState>? = states[taskId]
        override fun queuePosition(taskId: String): Int? = null
        override fun steer(taskId: String, words: String) = true
        override fun answer(taskId: String, words: String): Boolean { answered += taskId to words; return true }
        override fun cancel(taskId: String): Boolean { cancelled += taskId; return true }
    }

    /** \u6309\u811a\u672c\u56de\u8bdd\u7684\u524d\u53f0\u5927\u8111\u3002 */
    private class ScriptBrain(
        val onReply: suspend (String, ReplyContext) -> Unit,
        val onNotice: suspend (String, ReplyContext) -> Unit = { _, _ -> },
    ) : DeskBrain {
        val replies = mutableListOf<String>()
        val notices = mutableListOf<String>()
        val seeded = mutableListOf<List<Turn>>()
        override suspend fun reply(userText: String, ctx: ReplyContext) { replies += userText; onReply(userText, ctx) }
        override suspend fun lateResult(name: String, result: JsonObject, ctx: ReplyContext) {}
        override suspend fun notice(text: String, ctx: ReplyContext) { notices += text; onNotice(text, ctx) }
        override fun remember(assistantText: String) {}
        override fun seed(prior: List<Turn>) { seeded += prior }
    }

    private class Harness(
        val vm: ChatViewModel, val store: ConversationStore, val port: FakePort, val sunk: MutableList<Pair<String, DeskReport>>,
        val desk: (String) -> FrontDesk,
    )

    private class PausedIo(private val delegate: CoroutineDispatcher) : CoroutineDispatcher() {
        var paused = false
        private val waiting = mutableListOf<Pair<CoroutineContext, Runnable>>()
        override fun dispatch(context: CoroutineContext, block: Runnable) {
            if (paused) waiting += context to block else delegate.dispatch(context, block)
        }
        fun resume() {
            paused = false
            val ready = waiting.toList()
            waiting.clear()
            ready.forEach { (context, block) -> delegate.dispatch(context, block) }
        }
    }

    private fun TestScope.harness(
        brain: DeskBrain?,
        store: ConversationStore = ConversationStore(tmp.newFolder()),
        brains: () -> DeskBrain? = { brain },
        importAttachments: suspend (String, List<String>) -> ImportResult = { _, _ -> ImportResult(emptyList(), emptyList()) },
        branchWorkspace: BranchWorkspace? = null,
        title: suspend (String, String) -> Unit = { _, _ -> },
        io: CoroutineDispatcher = StandardTestDispatcher(testScheduler),
    ): Harness {
        val port = FakePort()
        val sunk = mutableListOf<Pair<String, DeskReport>>()
        val sink = object : DeskSink {
            override suspend fun record(conversationId: String, report: DeskReport) { sunk += conversationId to report }
        }
        val desks = HashMap<String, Pair<FrontDesk, DeskLedger>>()
        fun entry(id: String) = desks.getOrPut(id) {
            val ledger = DeskLedger()
            FrontDesk(id, backgroundScope, port, ledger, ReportPolicy({ 0L }), sink) to ledger
        }
        val deps = DeskChatDeps(
            desk = { entry(it).first },
            executor = { id, words ->
                val (desk, ledger) = entry(id)
                DeskToolExecutor(port, ledger, words, { 0L }, id) { desk.track(it.taskId, it.title) }
            },
            brain = { _, _ -> brains() },
            title = title,
        )
        val vm = ChatViewModel(backgroundScope, MutableStateFlow(TaskState.Idle), MutableStateFlow(Takeover.Stage.None), actions, store,
            io = io, desk = deps, sandboxReady = MutableStateFlow(true),
            importAttachments = importAttachments, branchWorkspace = branchWorkspace).also { runCurrent() }
        return Harness(vm, store, port, sunk) { entry(it).first }
    }

    private fun dispatch(words: String, title: String) = buildJsonObject { put("words", words); put("title", title) }

    @Test fun stoppingDuringAttachmentImportKeepsTheDraftAndClearsImporting() = runTest {
        val gate = CompletableDeferred<Unit>()
        var cancelled = false
        val h = harness(ScriptBrain({ _, _ -> }), importAttachments = { _, _ ->
            try { gate.await() } catch (e: kotlinx.coroutines.CancellationException) { cancelled = true; throw e }
            ImportResult(listOf("/workspace/inbox/file.pdf" to 12L), emptyList())
        })
        h.vm.openConversation("c")
        runCurrent()
        h.vm.attach(listOf("content://x/file.pdf"))
        h.vm.input("analyze this file")
        runCurrent()
        assertTrue(h.vm.send(h.vm.ui.value.input, ok))
        runCurrent()
        assertTrue(h.vm.ui.value.importing)

        h.vm.stopAll()
        runCurrent()
        gate.complete(Unit)
        runCurrent()

        assertTrue(cancelled)
        assertFalse(h.vm.ui.value.importing)
        assertEquals("analyze this file", h.vm.ui.value.input)
        assertEquals(1, h.vm.ui.value.attachments.size)
        assertTrue(h.port.dispatched.isEmpty())
        assertTrue(h.store.turns("c").isEmpty())
    }

    @Test fun stoppingDuringFileCopyPreventsLaterDispatchAndSavesTheMessage() = runTest {
        val gate = CompletableDeferred<Unit>()
        var copying = false
        val workspace = object : BranchWorkspace {
            override suspend fun copyInbox(sourceId: String, targetId: String, maxBytes: Long): BranchCopyResult? = null
            override suspend fun copyInboxForRetry(sourceId: String, targetId: String, paths: List<String>, maxBytes: Long): List<RetryAttachmentResult> {
                copying = true
                gate.await()
                return paths.map { RetryAttachmentResult(it, RetryAttachmentStatus.COPIED, 12L) }
            }
        }
        val h = harness(ScriptBrain({ _, _ -> }), branchWorkspace = workspace,
            importAttachments = { _, _ -> ImportResult(listOf("/workspace/inbox/file.pdf" to 12L), emptyList()) })
        h.vm.openConversation("c")
        runCurrent()
        h.vm.attach(listOf("content://x/file.pdf"))
        runCurrent()
        assertTrue(h.vm.send("analyze this file", ok))
        runCurrent()
        assertTrue(copying)

        h.vm.stopAll()
        runCurrent()
        gate.complete(Unit)
        runCurrent()

        assertTrue(h.port.dispatched.isEmpty())
        assertTrue(h.vm.ui.value.exchanges.single().status is ExchangeStatus.Done)
        val saved = h.store.turns("c").single()
        assertTrue(saved.userText.contains("analyze this file"))
        assertTrue(saved.userText.contains("/workspace/inbox/file.pdf"))
        assertTrue(saved.deskTasks.isEmpty())
    }

    @Test fun stoppingImmediatelyAfterSendingFilesFinishesTheRow() = runTest {
        val gate = CompletableDeferred<Unit>()
        val workspace = object : BranchWorkspace {
            override suspend fun copyInbox(sourceId: String, targetId: String, maxBytes: Long): BranchCopyResult? = null
            override suspend fun copyInboxForRetry(sourceId: String, targetId: String, paths: List<String>, maxBytes: Long): List<RetryAttachmentResult> {
                gate.await()
                return paths.map { RetryAttachmentResult(it, RetryAttachmentStatus.COPIED, 12L) }
            }
        }
        val h = harness(ScriptBrain({ _, _ -> }), branchWorkspace = workspace,
            importAttachments = { _, _ -> ImportResult(listOf("/workspace/inbox/file.pdf" to 12L), emptyList()) })
        h.vm.openConversation("c")
        runCurrent()
        h.vm.attach(listOf("content://x/file.pdf"))
        runCurrent()
        assertTrue(h.vm.send("analyze this file", ok))
        h.vm.stopAll()
        runCurrent()

        assertTrue(h.port.dispatched.isEmpty())
        assertTrue(h.vm.ui.value.exchanges.single().status is ExchangeStatus.Done)
        assertEquals(1, h.store.turns("c").size)
    }

    @Test fun stoppingFilesWaitingToSaveKeepsTheDispatchedTaskOnce() = runTest {
        val gate = CompletableDeferred<Unit>()
        val brain = ScriptBrain({ _, ctx -> ctx.say("partial"); gate.await() })
        val workspace = object : BranchWorkspace {
            override suspend fun copyInbox(sourceId: String, targetId: String, maxBytes: Long): BranchCopyResult? = null
            override suspend fun copyInboxForRetry(sourceId: String, targetId: String, paths: List<String>, maxBytes: Long): List<RetryAttachmentResult> =
                paths.map { RetryAttachmentResult(it, RetryAttachmentStatus.COPIED, 12L) }
        }
        val h = harness(brain, branchWorkspace = workspace,
            importAttachments = { _, _ -> ImportResult(listOf("/workspace/inbox/file.pdf" to 12L), emptyList()) })
        h.vm.openConversation("c")
        runCurrent()
        assertTrue(h.vm.send("first", ok))
        runCurrent()
        h.vm.attach(listOf("content://x/file.pdf"))
        runCurrent()
        assertTrue(h.vm.send("analyze this file", ok))
        runCurrent()
        assertEquals(1, h.port.dispatched.size)

        h.vm.stopAll()
        runCurrent()

        val saved = h.store.turns("c")
        assertEquals(2, saved.size)
        assertEquals("first", saved.first().userText)
        assertEquals(listOf("child-1"), saved.last().deskTasks)
        assertTrue(h.vm.ui.value.exchanges.all { it.status is ExchangeStatus.Done })
    }

    @Test fun stoppingAnEmptyReportRemovesThePendingRowAndHandsItToTheFallback() = runTest {
        val gate = CompletableDeferred<Unit>()
        val brain = ScriptBrain({ text, ctx -> ctx.callTool(DeskTools.DISPATCH, dispatch(text, "task")) },
            { _, _ -> gate.await() })
        val h = harness(brain)
        h.vm.openConversation("c")
        h.vm.pageShown(true)
        runCurrent()
        assertTrue(h.vm.send("work", ok))
        runCurrent()
        h.port.states.getValue("child-1").value = TaskState.Failed("failure", com.orbit.assistant.core.agent.FailKind.Environment)
        runCurrent()
        assertEquals(2, h.vm.ui.value.exchanges.size)

        h.vm.stopAll()
        runCurrent()

        assertEquals(1, h.vm.ui.value.exchanges.size)
        assertEquals(1, h.store.turns("c").size)
        // \u4e00\u4e2a\u5b57\u6ca1\u8bf4\u5c31\u88ab\u505c:\u5931\u8d25\u8fd9\u4ef6\u4e8b\u4ea4\u7ed9\u515c\u5e95,\u4e0d\u80fd\u5c31\u6b64\u4e22\u6389
        assertEquals(listOf("child-1"), h.sunk.map { it.second.event.taskId })
    }

    @Test fun stoppingWhileASuccessReportWaitsForTheReplyKeepsTheResult() = runTest {
        val gate = CompletableDeferred<Unit>()
        var replies = 0
        val brain = ScriptBrain({ text, ctx ->
            replies++
            if (replies == 1) ctx.callTool(DeskTools.DISPATCH, dispatch(text, "task"))
            else { ctx.say("thinking"); gate.await() }
        })
        val h = harness(brain)
        h.vm.openConversation("c")
        h.vm.pageShown(true)
        runCurrent()
        assertTrue(h.vm.send("work", ok))
        runCurrent()
        // \u7b2c\u4e8c\u53e5\u6b63\u5728\u56de\u8bdd\u3001\u5360\u7740\u56de\u8bdd\u9501;\u8fd9\u65f6\u540e\u53f0\u4efb\u52a1\u529e\u597d\u4e86,\u6c47\u62a5\u6392\u5728\u9501\u540e\u9762
        assertTrue(h.vm.send("another question", ok))
        runCurrent()
        h.port.states.getValue("child-1").value = TaskState.Succeeded("task result")
        runCurrent()

        h.vm.stopAll()
        runCurrent()

        val saved = h.store.turns("c")
        val result = saved.single { it.status == DeskTurn.REPORT_STATUS }
        assertTrue(result.outcome.contains("task result"))
        assertEquals(listOf("child-1"), result.deskTasks)
        assertTrue(h.vm.ui.value.exchanges.any { it.deskReply.orEmpty().contains("task result") })
        assertTrue(h.vm.ui.value.exchanges.all { it.status is ExchangeStatus.Done })
        assertTrue(h.sunk.isEmpty())
    }

    @Test fun stoppingAReportKeepsItsPartialTextAndAllowsLaterReports() = runTest {
        val gate = CompletableDeferred<Unit>()
        var cancelled = false
        var reports = 0
        val brain = ScriptBrain({ text, ctx -> ctx.callTool(DeskTools.DISPATCH, dispatch(text, "task")) },
            { _, ctx ->
                reports++
                if (reports == 1) {
                    ctx.say("partial report")
                    try { gate.await() } catch (e: kotlinx.coroutines.CancellationException) { cancelled = true; throw e }
                } else ctx.say("next report")
            })
        val h = harness(brain)
        h.vm.openConversation("c")
        h.vm.pageShown(true)
        runCurrent()
        assertTrue(h.vm.send("first work", ok))
        runCurrent()
        h.port.states.getValue("child-1").value = TaskState.Failed("failure", com.orbit.assistant.core.agent.FailKind.Environment)
        runCurrent()
        assertEquals(1, brain.notices.size)

        h.vm.stopAll()
        runCurrent()

        assertTrue(cancelled)
        assertTrue(h.vm.ui.value.exchanges.all { it.status is ExchangeStatus.Done })
        val saved = h.store.turns("c").last()
        assertEquals(DeskTurn.REPORT_STATUS, saved.status)
        assertEquals("partial report", saved.outcome)
        assertEquals(listOf("child-1"), saved.deskTasks)
        assertTrue(h.sunk.isEmpty())

        assertTrue(h.vm.send("second work", ok))
        runCurrent()
        h.port.states.getValue("child-2").value = TaskState.Failed("failure", com.orbit.assistant.core.agent.FailKind.Environment)
        runCurrent()
        assertEquals(2, brain.notices.size)
        assertEquals("next report", h.store.turns("c").last().outcome)
    }

    @Test fun stoppingAfterReportGenerationStillCompletesItsPendingSave() = runTest {
        val io = PausedIo(StandardTestDispatcher(testScheduler))
        val brain = ScriptBrain({ text, ctx -> ctx.callTool(DeskTools.DISPATCH, dispatch(text, "task")) },
            { _, ctx -> ctx.say("finished report"); io.paused = true })
        val h = harness(brain, io = io)
        h.vm.openConversation("c")
        h.vm.pageShown(true)
        runCurrent()
        assertTrue(h.vm.send("work", ok))
        runCurrent()
        h.port.states.getValue("child-1").value = TaskState.Failed("failure", com.orbit.assistant.core.agent.FailKind.Environment)
        runCurrent()
        assertEquals("finished report", h.vm.ui.value.exchanges.last().deskReply)
        assertEquals(1, h.store.turns("c").size)

        h.vm.stopAll()
        runCurrent()
        io.resume()
        runCurrent()

        assertEquals("finished report", h.store.turns("c").last().outcome)
        assertEquals(listOf("child-1"), h.store.turns("c").last().deskTasks)
        assertEquals(2, h.store.turns("c").size)
        assertTrue(h.sunk.isEmpty())
    }

    @Test fun stoppingASuccessReportStillCompletesItsPendingSave() = runTest {
        val io = PausedIo(StandardTestDispatcher(testScheduler))
        val h = harness(ScriptBrain({ text, ctx -> ctx.callTool(DeskTools.DISPATCH, dispatch(text, "task")) }), io = io)
        h.vm.openConversation("c")
        h.vm.pageShown(true)
        runCurrent()
        assertTrue(h.vm.send("work", ok))
        runCurrent()
        io.paused = true
        h.port.states.getValue("child-1").value = TaskState.Succeeded("task result")
        runCurrent()
        val report = h.vm.ui.value.exchanges.last().deskReply
        assertTrue(report.orEmpty().contains("task result"))
        assertEquals(1, h.store.turns("c").size)

        h.vm.stopAll()
        runCurrent()
        io.resume()
        runCurrent()

        assertEquals(report, h.store.turns("c").last().outcome)
        assertEquals(listOf("child-1"), h.store.turns("c").last().deskTasks)
        assertEquals(2, h.store.turns("c").size)
        assertTrue(h.sunk.isEmpty())
    }

}
