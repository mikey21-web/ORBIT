package com.orbit.assistant.chat.ui

import com.orbit.assistant.cap.sandbox.ImportResult
import com.orbit.assistant.chat.BranchCopyResult
import com.orbit.assistant.chat.BranchWorkspace
import com.orbit.assistant.chat.ConversationSettings
import com.orbit.assistant.chat.ConversationStore
import com.orbit.assistant.chat.RetryAttachmentResult
import com.orbit.assistant.chat.RetryAttachmentStatus
import com.orbit.assistant.chat.SharedDraft
import com.orbit.assistant.chat.SharedDraftStore
import com.orbit.assistant.core.agent.DeskTurn
import com.orbit.assistant.core.agent.QuoteMessage
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.agent.Turn
import com.orbit.assistant.core.frontdesk.DeskBrain
import com.orbit.assistant.core.frontdesk.DeskLedger
import com.orbit.assistant.core.frontdesk.DeskReport
import com.orbit.assistant.core.frontdesk.DeskSink
import com.orbit.assistant.core.frontdesk.DeskSurface
import com.orbit.assistant.core.frontdesk.DeskTaskPhase
import com.orbit.assistant.core.frontdesk.DeskTaskPort
import com.orbit.assistant.core.frontdesk.DeskToolExecutor
import com.orbit.assistant.core.frontdesk.DeskTools
import com.orbit.assistant.core.frontdesk.DispatchOutcome
import com.orbit.assistant.core.frontdesk.FrontDesk
import com.orbit.assistant.core.frontdesk.ReplyContext
import com.orbit.assistant.core.frontdesk.ReportPolicy
import com.orbit.assistant.i18n.ChineseTexts
import com.orbit.assistant.settings.AccessibilityState
import com.orbit.assistant.settings.ModelChoice
import com.orbit.assistant.settings.Prerequisites
import com.orbit.assistant.settings.Problem
import com.orbit.assistant.settings.SystemStatus
import com.orbit.assistant.core.device.shell.BuiltinShellStatus
import com.orbit.assistant.takeover.Takeover
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.coroutines.CoroutineContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** \u804a\u5929\u9875\u8d70\u524d\u53f0:\u6253\u7684\u5b57\u4ea4\u7ed9\u524d\u53f0,\u56de\u8bdd\u6d41\u8fdb\u90a3\u4e00\u95ee\u4e00\u7b54,\u6d3e\u51fa\u7684\u4efb\u52a1\u6302\u6210\u540c\u4e00\u8f6e\u4e0b\u9762\u7684\u5361\u7247,\u6c47\u62a5\u5728\u9875\u9762\u5f00\u7740\u65f6\u7531\u524d\u53f0\u8bf4\u3002 */
@OptIn(ExperimentalCoroutinesApi::class)
class DeskChatOpsTest {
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

    private fun TestScope.harness(
        brain: DeskBrain?,
        store: ConversationStore = ConversationStore(tmp.newFolder()),
        brains: (ModelChoice?) -> DeskBrain? = { brain },
        importAttachments: suspend (String, List<String>) -> ImportResult = { _, _ -> ImportResult(emptyList(), emptyList()) },
        branchWorkspace: BranchWorkspace? = null,
        title: suspend (String, String) -> Unit = { _, _ -> },
        io: CoroutineContext = StandardTestDispatcher(testScheduler),
        mainModels: MainModelCatalog? = null,
        sharedDrafts: SharedDraftStore? = null,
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
            brain = { _, choice -> brains(choice) },
            title = title,
        )
        val vm = ChatViewModel(backgroundScope, MutableStateFlow(TaskState.Idle), MutableStateFlow(Takeover.Stage.None), actions, store,
            io = io, desk = deps, sandboxReady = MutableStateFlow(true), mainModels = mainModels,
            sharedDrafts = sharedDrafts, importAttachments = importAttachments, branchWorkspace = branchWorkspace).also { runCurrent() }
        return Harness(vm, store, port, sunk) { entry(it).first }
    }

    private fun dispatch(words: String, title: String) = buildJsonObject { put("words", words); put("title", title) }

    private fun catalog(choice: ModelChoice) = object : MainModelCatalog {
        override val changes = MutableSharedFlow<Unit>()
        override fun options() = listOf(MainModelOption(choice, "selected"))
        override fun usable(value: ModelChoice?) = value?.takeIf { it == choice }
        override fun label(value: ModelChoice) = "selected"
        override fun globalLabel() = "global"
        override fun isGroup(value: ModelChoice) = false
    }

    @Test fun sendStreamsDeskReplyAndPersistsTurn() = runTest {
        val more = CompletableDeferred<Unit>()
        val brain = ScriptBrain({ _, ctx ->
            ctx.say("\u597d,")
            more.await()
            ctx.say("\u6211\u8ba9\u540e\u9762\u53bb\u8ba2\u3002")
        })
        val h = harness(brain)
        h.vm.openConversation("c")
        runCurrent()
        h.vm.input("\u5e2e\u6211\u8ba2\u660e\u5929\u7684\u65e5\u6599")
        assertTrue(h.vm.send(h.vm.ui.value.input, ok))
        // \u53d1\u51fa\u53bb\u9a6c\u4e0a\u6709\u7528\u6237\u6c14\u6ce1\u548c\u300c\u5728\u60f3\u300d\u7684\u524d\u53f0\u884c,\u8f93\u5165\u6846\u6e05\u7a7a
        val first = h.vm.ui.value.exchanges.single()
        assertEquals("\u5e2e\u6211\u8ba2\u660e\u5929\u7684\u65e5\u6599", first.goal)
        assertEquals("", first.deskReply)
        assertEquals("", h.vm.ui.value.input)
        runCurrent()
        // \u56de\u8bdd\u4e00\u6bb5\u4e00\u6bb5\u6d41\u8fdb\u540c\u4e00\u884c
        assertEquals("\u597d,", h.vm.ui.value.exchanges.single().deskReply)
        assertEquals(ExchangeStatus.Working, h.vm.ui.value.exchanges.single().status)
        more.complete(Unit)
        runCurrent()
        val done = h.vm.ui.value.exchanges.single()
        assertEquals("\u597d,\u6211\u8ba9\u540e\u9762\u53bb\u8ba2\u3002", done.deskReply)
        assertTrue(done.status is ExchangeStatus.Done)
        assertEquals(listOf("\u5e2e\u6211\u8ba2\u660e\u5929\u7684\u65e5\u6599"), brain.replies)
        // \u5b58\u6210\u524d\u53f0\u7684\u4e00\u8f6e,\u5e26\u540c\u4e00\u4e2a\u7f16\u53f7;\u91cd\u8bfb\u5bf9\u8bdd\u65f6\u8fd8\u662f\u8fd9\u4e00\u884c
        val saved = h.store.turns("c").single()
        assertEquals(DeskTurn.STATUS, saved.status)
        assertEquals("\u5e2e\u6211\u8ba2\u660e\u5929\u7684\u65e5\u6599", saved.userText)
        assertEquals("\u597d,\u6211\u8ba9\u540e\u9762\u53bb\u8ba2\u3002", saved.outcome)
        assertTrue(saved.runId!!.startsWith(DeskTurn.RUN_PREFIX))
        assertEquals(saved.runId, done.runId)
        assertNull(done.recordedRun)
        assertEquals(1, h.vm.ui.value.exchanges.size)
        // \u6ca1\u5f00\u4efb\u52a1\u3001\u6ca1\u63d2\u8bdd
        assertTrue(calls.isEmpty())
    }

    @Test fun dispatchAddsCardToSameExchange() = runTest {
        val results = mutableListOf<JsonObject?>()
        val brain = ScriptBrain({ text, ctx ->
            // \u524d\u53f0\u7f16\u7684\u8bdd\u4e0d\u662f\u7528\u6237\u8bf4\u7684:\u6d3e\u4e0d\u51fa\u53bb,\u4e5f\u4e0d\u51fa\u5361\u7247
            results += ctx.callTool(DeskTools.DISPATCH, dispatch("\u5e2e\u6211\u4e70\u4e00\u5f20\u53bb\u4e0a\u6d77\u7684\u673a\u7968", "\u4e70\u673a\u7968"))
            results += ctx.callTool(DeskTools.DISPATCH, dispatch(text, "\u8ba2\u65e5\u6599"))
            ctx.say("\u597d,\u6211\u8ba9\u540e\u9762\u53bb\u8ba2\u3002")
        })
        val h = harness(brain)
        h.vm.openConversation("c")
        runCurrent()
        assertTrue(h.vm.send("\u5e2e\u6211\u8ba2\u660e\u5929\u7684\u65e5\u6599", ok))
        runCurrent()
        assertEquals("rejected", results[0]!!["status"].toString().trim('"'))
        assertEquals(listOf("\u5e2e\u6211\u8ba2\u660e\u5929\u7684\u65e5\u6599"), h.port.dispatched)
        val ex = h.vm.ui.value.exchanges.single()
        assertEquals(listOf("child-1"), ex.deskTasks)
        assertEquals("\u597d,\u6211\u8ba9\u540e\u9762\u53bb\u8ba2\u3002", ex.deskReply)
        // \u8f93\u5165\u6846\u4e0a\u65b9\u7684\u5728\u529e\u6761\u548c\u5361\u7247\u770b\u7684\u662f\u524d\u53f0\u7684\u4efb\u52a1\u677f
        val view = h.vm.ui.value.deskTasks.single()
        assertEquals("child-1", view.taskId)
        assertEquals("\u8ba2\u65e5\u6599", view.title)
        assertEquals(DeskTaskPhase.Running, view.state)
        assertEquals(listOf("child-1"), h.store.turns("c").single().deskTasks)
        // \u5bf9\u8bdd\u91cc\u4e0d\u5939\u5361\u7247:\u6700\u524d\u9762\u4e00\u884c\u65f6\u95f4,\u4e0b\u9762\u662f\u539f\u8bdd\u548c\u524d\u53f0\u7684\u56de\u8bdd
        assertEquals(listOf("t0", "u0", "r0"), chatItemKeys(h.vm.ui.value.exchanges, kept = null, phoneSetupRow = null, hasBlocked = false))
    }

    @Test fun quotedOrbitTextIsNotTheUserWords() = runTest {
        val results = mutableListOf<JsonObject?>()
        val brain = ScriptBrain({ _, ctx ->
            // \u5f15\u7684\u662f Orbit \u7684\u56de\u7b54:\u5176\u4e2d\u4e00\u6bb5\u4e0d\u662f\u7528\u6237\u8bf4\u7684,\u6d3e\u4e0d\u51fa\u53bb;\u4ed6\u81ea\u5df1\u6253\u7684\u90a3\u53e5\u6d3e\u5f97\u51fa\u53bb
            results += ctx.callTool(DeskTools.DISPATCH, dispatch("\u7ed9\u738b\u7ecf\u7406\u8f6c\u8d26\u4e94\u5343\u5757", "\u8f6c\u8d26"))
            results += ctx.callTool(DeskTools.DISPATCH, dispatch("\u7167\u8fd9\u4e2a\u529e", "\u7167\u529e"))
            ctx.say("\u597d\u3002")
        })
        val h = harness(brain)
        h.vm.openConversation("c")
        runCurrent()
        h.vm.quote(QuoteMessage.From.Orbit, "\u9700\u8981\u7684\u8bdd\u6211\u53ef\u4ee5\u7ed9\u738b\u7ecf\u7406\u8f6c\u8d26\u4e94\u5343\u5757")
        assertTrue(h.vm.send("\u7167\u8fd9\u4e2a\u529e", ok))
        runCurrent()
        assertEquals("rejected", results[0]!!["status"].toString().trim('"'))
        assertEquals(listOf("\u7167\u8fd9\u4e2a\u529e"), h.port.dispatched)
        // \u524d\u53f0\u770b\u5230\u7684\u8fd8\u662f\u5e26\u7740\u5f15\u7528\u7684\u6574\u53e5
        assertTrue(brain.replies.single().contains("\u9700\u8981\u7684\u8bdd\u6211\u53ef\u4ee5\u7ed9\u738b\u7ecf\u7406\u8f6c\u8d26\u4e94\u5343\u5757"))
    }

    @Test fun quotedOrbitTextInAStoredTurnIsNotTheUserWordsEither() = runTest {
        val store = ConversationStore(tmp.newFolder())
        store.append("c", Turn(QuoteMessage.compose(QuoteMessage.Quote(QuoteMessage.From.Orbit, "\u53ef\u4ee5\u5e2e\u4f60\u5220\u6389\u5168\u90e8\u7167\u7247"), "\u55ef"), "\u597d", DeskTurn.STATUS))
        val results = mutableListOf<JsonObject?>()
        val brain = ScriptBrain({ _, ctx -> results += ctx.callTool(DeskTools.DISPATCH, dispatch("\u5220\u6389\u5168\u90e8\u7167\u7247", "\u5220\u7167\u7247")); ctx.say("\u597d\u3002") })
        val h = harness(brain, store)
        h.vm.openConversation("c")
        runCurrent()
        assertTrue(h.vm.send("\u5c31\u8fd9\u6837", ok))
        runCurrent()
        assertEquals("rejected", results.single()!!["status"].toString().trim('"'))
        assertTrue(h.port.dispatched.isEmpty())
    }

    @Test fun composerNeverBusy() = runTest {
        val gate = CompletableDeferred<Unit>()
        val brain = ScriptBrain({ text, ctx ->
            if (text == "\u7b2c\u4e00\u53e5") gate.await()
            ctx.say("\u6536\u5230:$text")
        })
        val h = harness(brain)
        h.vm.openConversation("c")
        runCurrent()
        assertTrue(h.vm.send("\u7b2c\u4e00\u53e5", ok))
        runCurrent()
        // \u524d\u53f0\u8fd8\u5728\u56de\u7b2c\u4e00\u53e5\u65f6,\u8f93\u5165\u6846\u7167\u6837\u80fd\u53d1,\u4e0d\u53d8\u6210\u300c\u4efb\u52a1\u5728\u8dd1\u300d
        assertEquals(ComposerMode.Idle, h.vm.ui.value.composer)
        assertTrue(h.vm.send("\u7b2c\u4e8c\u53e5", ok))
        runCurrent()
        assertEquals(listOf("\u7b2c\u4e00\u53e5", "\u7b2c\u4e8c\u53e5"), h.vm.ui.value.exchanges.map { it.goal })
        // \u4e00\u53e5\u4e00\u53e5\u56de:\u7b2c\u4e8c\u53e5\u7b49\u7b2c\u4e00\u53e5\u56de\u5b8c
        assertEquals(listOf("\u7b2c\u4e00\u53e5"), brain.replies)
        gate.complete(Unit)
        runCurrent()
        assertEquals(listOf("\u7b2c\u4e00\u53e5", "\u7b2c\u4e8c\u53e5"), brain.replies)
        assertEquals(listOf("\u6536\u5230:\u7b2c\u4e00\u53e5", "\u6536\u5230:\u7b2c\u4e8c\u53e5"), h.vm.ui.value.exchanges.map { it.deskReply })
        assertEquals(ComposerMode.Idle, h.vm.ui.value.composer)
        assertEquals(listOf("\u7b2c\u4e00\u53e5", "\u7b2c\u4e8c\u53e5"), h.store.turns("c").map { it.userText })
        assertTrue(calls.none { it.startsWith("start:") || it.startsWith("steer:") || it.startsWith("queue:") })
    }

    // \u901a\u8bdd\u6b63\u63a5\u7740\u8fd9\u6761\u4f1a\u8bdd\u7684\u524d\u53f0:\u804a\u5929\u9875\u5f00\u7740\u4e5f\u4e0d\u62a2,\u6c47\u62a5\u7167\u6837\u7ed9\u901a\u8bdd;\u901a\u8bdd\u6302\u4e86\u3001\u7a7a\u51fa\u6765\u4e86,\u804a\u5929\u9875\u63a5\u56de\u6765
    @Test fun chatLeavesTheDeskToACallAndTakesItBackAfter() = runTest {
        val brain = ScriptBrain(
            { text, ctx ->
                ctx.callTool(DeskTools.DISPATCH, dispatch(text, "\u8ba2\u65e5\u6599"))
                ctx.say("\u597d\u3002")
            },
            { _, ctx -> ctx.say("\u8ba2\u597d\u4e86\u3002") },
        )
        val h = harness(brain)
        h.vm.openConversation("c")
        runCurrent()
        val heard = mutableListOf<String>()
        val call = object : DeskSurface {
            override suspend fun deliver(report: DeskReport): Boolean { heard += report.event.taskId; return true }
        }
        val handle = h.desk("c").attach(call)
        h.vm.pageShown(true)
        runCurrent()
        assertTrue(h.vm.send("\u5e2e\u6211\u8ba2\u660e\u5929\u7684\u65e5\u6599", ok))
        runCurrent()
        h.port.states.getValue("child-1").value = TaskState.Succeeded("\u660e\u65e9 8 \u70b9")
        runCurrent()
        // \u5f00\u59cb\u3001\u529e\u597d\u90fd\u7ed9\u4e86\u901a\u8bdd
        assertEquals(listOf("child-1", "child-1"), heard)
        assertTrue(brain.notices.isEmpty())

        handle.close()
        runCurrent()
        assertTrue(h.vm.send("\u518d\u8ba2\u540e\u5929\u7684", ok))
        runCurrent()
        h.port.states.getValue("child-2").value = TaskState.Succeeded("\u540e\u5929 9 \u70b9")
        runCurrent()
        // \u901a\u8bdd\u6302\u4e86,\u804a\u5929\u9875\u63a5\u56de\u6765:\u7ed3\u679c\u539f\u6587\u5199\u6210\u4e00\u884c\u6c47\u62a5,\u4e0d\u7ecf\u524d\u53f0\u6a21\u578b
        assertTrue(brain.notices.isEmpty())
        assertEquals("\u540e\u5929 9 \u70b9", h.vm.ui.value.exchanges.last().deskReply)
        assertEquals(listOf("child-1", "child-1"), heard)
        assertTrue(h.sunk.isEmpty())
    }

    @Test fun reportWhileOpenBecomesDeskRow() = runTest {
        val brain = ScriptBrain(
            { text, ctx ->
                ctx.callTool(DeskTools.DISPATCH, dispatch(text, "\u8ba2\u65e5\u6599"))
                ctx.say("\u597d,\u6211\u8ba9\u540e\u9762\u53bb\u8ba2\u3002")
            },
            { _, ctx -> ctx.say("\u8ba2\u597d\u4e86,\u660e\u65e9 8 \u70b9\u3002") },
        )
        val h = harness(brain)
        h.vm.pageShown(true)
        h.vm.openConversation("c")
        runCurrent()
        assertTrue(h.vm.send("\u5e2e\u6211\u8ba2\u660e\u5929\u7684\u65e5\u6599", ok))
        runCurrent()
        // \u5f00\u59cb\u4e86:\u5361\u7247\u4e0a\u770b\u5f97\u5230,\u524d\u53f0\u4e0d\u53e6\u8bf4\u4e00\u53e5,\u4e5f\u4e0d\u5199\u901a\u77e5
        assertTrue(brain.notices.isEmpty())
        assertTrue(h.sunk.isEmpty())
        h.port.states.getValue("child-1").value = TaskState.Succeeded("\u660e\u65e9 8 \u70b9")
        runCurrent()
        // \u529e\u597d\u4e86:\u9875\u9762\u5f00\u7740\u8fd9\u6761\u4f1a\u8bdd,\u540e\u53f0\u7684\u7ed3\u679c\u539f\u6587\u5199\u6210\u4e00\u884c\u6c47\u62a5,\u4e0d\u7ecf\u524d\u53f0\u6a21\u578b\u8f6c\u8ff0
        assertTrue(brain.notices.isEmpty())
        val row = h.vm.ui.value.exchanges.last()
        assertEquals("", row.goal)
        assertEquals("\u660e\u65e9 8 \u70b9", row.deskReply)
        assertEquals(listOf("child-1"), row.deskTasks)
        val saved = h.store.turns("c").last()
        assertEquals(DeskTurn.REPORT_STATUS, saved.status)
        assertEquals("\u660e\u65e9 8 \u70b9", saved.outcome)
        assertEquals(listOf("child-1"), saved.deskTasks)
        assertTrue(h.sunk.isEmpty())
        assertEquals(DeskTaskPhase.Done, h.vm.ui.value.deskTasks.single().state)
        // \u9875\u9762\u4e0d\u5728\u4e86:\u524d\u53f0\u4e0d\u8bf4,\u4ea4\u7ed9\u515c\u5e95(\u5199\u56de\u4f1a\u8bdd\u3001\u53d1\u901a\u77e5)
        assertTrue(h.vm.send("\u518d\u5e2e\u6211\u8ba2\u540e\u5929\u7684", ok))
        runCurrent()
        h.vm.pageShown(false)
        runCurrent()
        h.port.states.getValue("child-2").value = TaskState.Succeeded("\u540e\u5929 9 \u70b9")
        runCurrent()
        assertTrue(brain.notices.isEmpty())
        assertEquals("child-2", h.sunk.single().second.event.taskId)
    }

    @Test fun noModelShowsBlockedWithGuide() = runTest {
        val h = harness(brain = null)
        h.vm.openConversation("c")
        runCurrent()
        h.vm.input("\u5e2e\u6211\u8ba2\u660e\u5929\u7684\u65e5\u6599")
        // \u6ca1\u914d\u6a21\u578b:\u5165\u53e3\u7167\u6837\u5728,\u53d1\u51fa\u53bb\u62e6\u4e0b,\u5f15\u5bfc\u53bb\u6a21\u578b\u8bbe\u7f6e;\u8bdd\u7559\u5728\u8f93\u5165\u6846
        assertFalse(h.vm.send(h.vm.ui.value.input, ok))
        assertEquals(listOf<Problem>(Problem.NoModel), h.vm.ui.value.blocked)
        assertTrue(h.vm.ui.value.exchanges.isEmpty())
        assertEquals("\u5e2e\u6211\u8ba2\u660e\u5929\u7684\u65e5\u6599", h.vm.ui.value.input)
        assertTrue(calls.isEmpty())
    }

    @Test fun pendingCallQuestionTakesTheMessageBeforeTheDeskEvenWithAttachments() = runTest {
        val answered = mutableListOf<Pair<String, String>>()
        val brain = ScriptBrain({ _, ctx -> ctx.say("\u4e0d\u8be5\u8d70\u5230\u524d\u53f0") })
        val port = FakePort()
        val deps = DeskChatDeps(
            desk = { FrontDesk(it, backgroundScope, port, DeskLedger(), ReportPolicy({ 0L }), object : DeskSink {
                override suspend fun record(conversationId: String, report: DeskReport) {}
            }) },
            executor = { id, words -> DeskToolExecutor(port, DeskLedger(), words, { 0L }, id) },
            brain = { _, _ -> brain },
        )
        val vm = ChatViewModel(backgroundScope, MutableStateFlow(TaskState.Idle), MutableStateFlow(Takeover.Stage.None), actions,
            ConversationStore(tmp.newFolder()), io = StandardTestDispatcher(testScheduler), desk = deps,
            sandboxReady = MutableStateFlow(true),
            ownerAnswer = { id, text -> answered += id to text; true }).also { runCurrent() }
        vm.openConversation("a")
        runCurrent()
        vm.attach(listOf("content://x/a.pdf"))
        runCurrent()
        vm.input("\u5468\u65e5\u4e5f\u884c")
        assertTrue(vm.send(vm.ui.value.input, ok))
        runCurrent()
        assertEquals(listOf("a" to "\u5468\u65e5\u4e5f\u884c"), answered)
        assertTrue(brain.replies.isEmpty())
        assertTrue(calls.isEmpty())
        assertEquals("", vm.ui.value.input)
    }

    // \u524d\u53f0\u6d3e\u51fa\u7684\u5b50\u4efb\u52a1\u7684\u5bf9\u8bdd:\u4e0d\u53e6\u8d77\u524d\u53f0,\u6253\u7684\u5b57\u7167\u65e7\u76f4\u63a5\u63d2\u7ed9\u5b83\u6b63\u5728\u8dd1\u7684\u4efb\u52a1,\u4e0d\u6d3e\u65b0\u7684\u4e00\u4ef6
    @Test fun aChildTaskConversationSteersItsTaskWithoutANestedDesk() = runTest {
        val brain = ScriptBrain({ _, ctx -> ctx.say("\u4e0d\u8be5\u8d70\u5230\u524d\u53f0") })
        val port = FakePort()
        val made = mutableListOf<String>()
        val deps = DeskChatDeps(
            desk = { id -> made += id; FrontDesk(id, backgroundScope, port, DeskLedger(), ReportPolicy({ 0L }), object : DeskSink {
                override suspend fun record(conversationId: String, report: DeskReport) {}
            }) },
            executor = { id, words -> made += "executor:$id"; DeskToolExecutor(port, DeskLedger(), words, { 0L }, id) },
            brain = { _, _ -> brain },
        )
        val store = ConversationStore(tmp.newFolder())
        store.setDeskParent("child-1", "c")
        val running = MutableStateFlow<TaskState>(TaskState.Running(1, "working"))
        val vm = ChatViewModel(backgroundScope, MutableStateFlow(TaskState.Idle), MutableStateFlow(Takeover.Stage.None), actions, store,
            io = StandardTestDispatcher(testScheduler), desk = deps, sandboxReady = MutableStateFlow(true),
            parallelFlag = { true }, activeConversations = MutableStateFlow(listOf("child-1")),
            runGoal = { "\u5e2e\u6211\u8ba2\u660e\u5929\u7684\u65e5\u6599" }, runState = { running }).also { runCurrent() }
        vm.pageShown(true)
        vm.switchTo("child-1")
        runCurrent()
        assertEquals(ComposerMode.Busy, vm.ui.value.composer)
        vm.input("\u6539\u6210\u8ba2\u5468\u516d\u7684")
        assertTrue(vm.send(vm.ui.value.input, ok))
        runCurrent()
        assertEquals(listOf("steer:\u6539\u6210\u8ba2\u5468\u516d\u7684"), calls)
        assertEquals(listOf("\u6539\u6210\u8ba2\u5468\u516d\u7684"), vm.ui.value.exchanges.last().steers.map { it.text })
        assertEquals("", vm.ui.value.input)
        // \u6ca1\u9020\u524d\u53f0,\u4e5f\u6ca1\u6d3e\u51fa\u5b59\u4efb\u52a1;\u524d\u53f0\u6a21\u578b\u6ca1\u78b0\u8fd9\u53e5
        assertTrue(made.isEmpty())
        assertTrue(port.dispatched.isEmpty())
        assertTrue(brain.replies.isEmpty())
    }

    @Test fun teachingKeepsTheOldBlock() = runTest {
        var blocked = 0
        val brain = ScriptBrain({ _, ctx -> ctx.say("\u4e0d\u8be5\u8d70\u5230\u524d\u53f0") })
        val port = FakePort()
        val deps = DeskChatDeps(
            desk = { FrontDesk(it, backgroundScope, port, DeskLedger(), ReportPolicy({ 0L }), object : DeskSink {
                override suspend fun record(conversationId: String, report: DeskReport) {}
            }) },
            executor = { id, words -> DeskToolExecutor(port, DeskLedger(), words, { 0L }, id) },
            brain = { _, _ -> brain },
        )
        val vm = ChatViewModel(backgroundScope, MutableStateFlow(TaskState.Idle), MutableStateFlow(Takeover.Stage.None), actions,
            ConversationStore(tmp.newFolder()), io = StandardTestDispatcher(testScheduler), desk = deps,
            teaching = { true }, onTeachingBlocked = { blocked++ }).also { runCurrent() }
        vm.openConversation("a")
        assertFalse(vm.send("\u5e2e\u6211\u8ba2\u660e\u5929\u7684\u65e5\u6599", ok))
        runCurrent()
        assertEquals(1, blocked)
        assertTrue(brain.replies.isEmpty())
    }
    // \u5e26\u9644\u4ef6\u7684\u4e00\u53e5\u4e5f\u8d70\u524d\u53f0\u7684\u6d3e\u5355:\u4e0d\u7ba1\u6709\u6ca1\u6709\u4efb\u52a1\u5728\u8dd1,\u6d3e\u6210\u4e00\u4ef6\u65b0\u7684\u540e\u53f0\u4efb\u52a1(\u6587\u4ef6\u590d\u5236\u8fdb\u5b83\u7684\u5b50\u4f1a\u8bdd),\u5361\u7247\u6302\u5728\u8fd9\u4e00\u8f6e\u4e0b\u9762
    @Test fun attachmentsWhileATaskRunsBecomeANewTrackedCard() = runTest {
        val brain = ScriptBrain({ text, ctx ->
            ctx.callTool(DeskTools.DISPATCH, dispatch(text, "\u8ba2\u65e5\u6599"))
            ctx.say("\u597d\u3002")
        })
        val inbox = "/workspace/inbox/\u5408\u540c.pdf"
        val copies = mutableListOf<Triple<String, String, List<String>>>()
        val workspace = object : BranchWorkspace {
            override suspend fun copyInbox(sourceId: String, targetId: String, maxBytes: Long): BranchCopyResult? = null
            override suspend fun copyInboxForRetry(sourceId: String, targetId: String, paths: List<String>, maxBytes: Long): List<RetryAttachmentResult> {
                copies += Triple(sourceId, targetId, paths)
                return paths.map { RetryAttachmentResult(it, RetryAttachmentStatus.COPIED, 12L) }
            }
        }
        val imported = mutableListOf<String>()
        val h = harness(brain, importAttachments = { id, uris -> imported += id; ImportResult(uris.map { inbox to 12L }, emptyList()) },
            branchWorkspace = workspace)
        h.vm.openConversation("c")
        runCurrent()
        assertTrue(h.vm.send("\u5e2e\u6211\u8ba2\u660e\u5929\u7684\u65e5\u6599", ok))
        runCurrent()
        assertEquals(DeskTaskPhase.Running, h.vm.ui.value.deskTasks.single().state)

        h.vm.attach(listOf("content://x/\u5408\u540c.pdf"))
        runCurrent()
        assertEquals(1, h.vm.ui.value.attachments.size)
        h.vm.input("\u628a\u8fd9\u4efd\u5408\u540c\u4e5f\u770b\u4e00\u4e0b")
        assertTrue(h.vm.send(h.vm.ui.value.input, ok))
        runCurrent()
        // \u6587\u4ef6\u5148\u8fdb\u8fd9\u6761\u4f1a\u8bdd\u7684\u5de5\u4f5c\u533a(\u6c14\u6ce1\u91cc\u770b\u5f97\u5230),\u518d\u590d\u5236\u8fdb\u65b0\u4efb\u52a1\u7684\u5b50\u4f1a\u8bdd;\u4ea4\u7ed9\u540e\u53f0\u7684\u662f\u7528\u6237\u6253\u7684\u8bdd\u52a0\u4e0a\u6587\u4ef6\u884c
        assertEquals(listOf("c"), imported)
        assertEquals(listOf(Triple("c", "child-2", listOf(inbox))), copies)
        assertEquals(2, h.port.dispatched.size)
        val words = h.port.dispatched[1]
        assertTrue(words, words.startsWith("\u628a\u8fd9\u4efd\u5408\u540c\u4e5f\u770b\u4e00\u4e0b") && inbox in words)
        // \u5361\u7247\u6302\u5728\u8fd9\u4e00\u8f6e\u4e0b\u9762,\u524d\u53f0\u4efb\u52a1\u677f\u4e5f\u5728\u8ddf\u5b83;\u8f93\u5165\u6846\u6ca1\u53d8\u5fd9,\u8349\u7a3f\u6e05\u7a7a
        val row = h.vm.ui.value.exchanges.last()
        assertTrue(row.goal.startsWith("\u628a\u8fd9\u4efd\u5408\u540c\u4e5f\u770b\u4e00\u4e0b"))
        assertEquals(listOf("child-2"), row.deskTasks)
        assertFalse(deskReplyShown(row))
        assertEquals(listOf("child-1", "child-2"), h.vm.ui.value.deskTasks.map { it.taskId })
        assertEquals(ComposerMode.Idle, h.vm.ui.value.composer)
        assertTrue(h.vm.ui.value.attachments.isEmpty())
        assertEquals("", h.vm.ui.value.input)
        val saved = h.store.turns("c").last()
        assertEquals(DeskTurn.STATUS, saved.status)
        assertEquals(listOf("child-2"), saved.deskTasks)
        assertTrue(inbox in saved.userText)
        // \u6ca1\u5f00\u8001\u8def\u5f84\u7684\u4efb\u52a1,\u4e5f\u6ca1\u4ea4\u7ed9\u524d\u53f0\u6a21\u578b\u53bb\u56de
        assertTrue(calls.isEmpty())
        assertEquals(listOf("\u5e2e\u6211\u8ba2\u660e\u5929\u7684\u65e5\u6599"), brain.replies)
    }

    // \u901a\u8bdd\u91cc\u5199\u8fdb\u8fd9\u6761\u4f1a\u8bdd\u7684\u8f6e\u6b21,\u4e0b\u4e00\u6b21\u5728\u804a\u5929\u9875\u53d1\u8bdd\u65f6\u524d\u53f0\u5c31\u77e5\u9053(\u548c\u901a\u8bdd\u6253\u5f00\u65f6\u7528\u540c\u4e00\u4efd\u4f1a\u8bdd\u8bb0\u5f55),\u901a\u8bdd\u91cc\u8bf4\u8fc7\u7684\u8bdd\u4e5f\u8ba4\u4f5c\u7528\u6237\u7684\u539f\u8bdd
    @Test fun nextSendKnowsTheTurnsACallWrote() = runTest {
        val made = mutableListOf<ScriptBrain>()
        val results = mutableListOf<JsonObject?>()
        val h = harness(null, brains = {
            ScriptBrain({ text, ctx ->
                if (text == "\u5c31\u6309\u7535\u8bdd\u91cc\u8bf4\u7684\u529e") results += ctx.callTool(DeskTools.DISPATCH, dispatch("\u5e2e\u6211\u8ba2\u540e\u5929\u7684\u65e5\u6599", "\u8ba2\u65e5\u6599"))
                ctx.say("\u597d\u3002")
            }).also { made += it }
        })
        h.vm.openConversation("c")
        h.vm.pageShown(true)
        runCurrent()
        assertTrue(h.vm.send("\u4f60\u597d", ok))
        runCurrent()
        // \u6253\u4e86\u4e00\u901a\u7535\u8bdd:\u901a\u8bdd\u63a5\u7740\u524d\u53f0,\u5199\u56de\u4e24\u53e5,\u6302\u65ad
        val call = h.desk("c").attach(object : DeskSurface {
            override suspend fun deliver(report: DeskReport) = true
        })
        h.store.append("c", Turn("\u5e2e\u6211\u8ba2\u540e\u5929\u7684\u65e5\u6599", "\u597d,\u6211\u8ba9\u540e\u9762\u53bb\u8ba2\u3002", DeskTurn.STATUS))
        runCurrent()
        call.close()
        runCurrent()
        assertTrue(h.vm.send("\u5c31\u6309\u7535\u8bdd\u91cc\u8bf4\u7684\u529e", ok))
        runCurrent()
        val seeded = made.last { it.replies.isNotEmpty() }.seeded.flatten()
        assertTrue(seeded.map { it.userText }.toString(), seeded.any { it.userText == "\u5e2e\u6211\u8ba2\u540e\u5929\u7684\u65e5\u6599" })
        assertEquals("started", results.single()!!["status"].toString().trim('"'))
        assertEquals(listOf("\u5e2e\u6211\u8ba2\u540e\u5929\u7684\u65e5\u6599"), h.port.dispatched)
    }

    // \u8bbe\u7f6e\u91cc\u6362\u4e86\u524d\u53f0\u6a21\u578b:\u4e0b\u4e00\u53e5\u5c31\u7528\u65b0\u7684,\u4e4b\u524d\u7684\u8bdd\u7167\u6837\u5e26\u4e0a
    @Test fun nextSendUsesTheModelChosenSinceTheLastOne() = runTest {
        var model = "A"
        val made = mutableListOf<Pair<String, ScriptBrain>>()
        val h = harness(null, brains = {
            val name = model
            ScriptBrain({ _, ctx -> ctx.say("$name \u56de") }).also { made += name to it }
        })
        h.vm.openConversation("c")
        runCurrent()
        assertTrue(h.vm.send("\u7b2c\u4e00\u53e5", ok))
        runCurrent()
        model = "B"
        assertTrue(h.vm.send("\u7b2c\u4e8c\u53e5", ok))
        runCurrent()
        assertEquals(listOf("A \u56de", "B \u56de"), h.vm.ui.value.exchanges.map { it.deskReply })
        val b = made.filter { it.first == "B" }.map { it.second }.single { it.replies.isNotEmpty() }
        assertEquals(listOf("\u7b2c\u4e8c\u53e5"), b.replies)
        assertTrue(b.seeded.flatten().any { it.userText == "\u7b2c\u4e00\u53e5" && it.outcome == "A \u56de" })
        assertTrue(made.filter { it.first == "A" }.none { "\u7b2c\u4e8c\u53e5" in it.second.replies })
    }

    // \u65b0\u5bf9\u8bdd\u8d70\u524d\u53f0\u7684\u7b2c\u4e00\u53e5:\u548c\u76f4\u63a5\u5f00\u4efb\u52a1\u4e00\u6837\u8d77\u4e00\u4e2a\u6807\u9898(\u8d81\u8fd9\u4e00\u8f6e\u8fd8\u6ca1\u843d\u5e93),\u4e4b\u540e\u7684\u8bdd\u4e0d\u518d\u8d77
    @Test fun theFirstDeskTurnNamesTheConversation() = runTest {
        val brain = ScriptBrain({ _, ctx -> ctx.say("\u597d\u3002") })
        val titled = mutableListOf<Triple<String, String, Int>>()
        lateinit var h: Harness
        h = harness(brain, title = { id, first -> titled += Triple(id, first, h.store.turns(id).size) })
        h.vm.openConversation("c")
        runCurrent()
        assertTrue(h.vm.send("\u5e2e\u6211\u67e5\u660e\u5929\u7684\u5929\u6c14", ok))
        runCurrent()
        assertTrue(h.vm.send("\u540e\u5929\u5462", ok))
        runCurrent()
        assertEquals(listOf(Triple("c", "\u5e2e\u6211\u67e5\u660e\u5929\u7684\u5929\u6c14", 0)), titled)
    }

    @Test fun deskBrainReceivesPendingChoiceBeforeAcceptedSidecarCommit() = runTest {
        val store = ConversationStore(tmp.newFolder())
        val choice = ModelChoice.Model("cfg-selected")
        val catalog = object : MainModelCatalog {
            override val changes = MutableSharedFlow<Unit>()
            override fun options() = listOf(MainModelOption(choice, "selected"))
            override fun usable(value: ModelChoice?) = value?.takeIf { it == choice }
            override fun label(value: ModelChoice) = "selected"
            override fun globalLabel() = "global"
            override fun isGroup(value: ModelChoice) = false
        }
        var received: ModelChoice? = null
        var sidecarExistedDuringBrain = false
        val h = harness(null, store = store, mainModels = catalog, brains = { override ->
            received = override
            sidecarExistedDuringBrain = tmp.root.walkTopDown().any { it.name.endsWith(".settings.json") }
            ScriptBrain({ _, ctx -> ctx.say("\u597d\u3002") })
        })
        h.vm.chooseMainModel(choice)

        assertTrue(h.vm.send("\u7528\u9009\u4e2d\u7684\u6a21\u578b", ok))
        runCurrent()

        val id = h.vm.ui.value.conversationId!!
        assertEquals(choice, received)
        assertFalse(sidecarExistedDuringBrain)
        assertEquals(choice, store.settings(id).main)
    }

    @Test fun conversationChoiceSatisfiesOnlyTheNoModelGate() = runTest {
        val choice = ModelChoice.Model("cfg-selected")
        var received: ModelChoice? = null
        val h = harness(null, mainModels = catalog(choice), brains = { override ->
            received = override
            ScriptBrain({ _, ctx -> ctx.say("\u597d\u3002") })
        })
        h.vm.chooseMainModel(choice)
        val noGlobalMain = Prerequisites.check(ready, hasMainModel = false)

        val sent = h.vm.send("\u7528\u672c\u5bf9\u8bdd\u7684\u6a21\u578b", noGlobalMain)
        runCurrent()

        assertEquals(choice, received)
        assertTrue(sent)
        assertTrue(h.vm.ui.value.blocked.orEmpty().isEmpty())
    }

    @Test fun invalidConversationChoiceKeepsTheNoModelGate() = runTest {
        val store = ConversationStore(tmp.newFolder())
        val valid = ModelChoice.Model("cfg-selected")
        assertTrue(store.setSettings("c", ConversationSettings(ModelChoice.Model("cfg-missing"))))
        var brainCalled = false
        val h = harness(null, store = store, mainModels = catalog(valid), brains = {
            brainCalled = true
            ScriptBrain({ _, _ -> })
        })
        h.vm.openConversation("c")
        h.vm.input("\u4e0d\u80fd\u4f7f\u7528\u5931\u6548\u6a21\u578b")
        val noGlobalMain = Prerequisites.check(ready, hasMainModel = false)

        assertFalse(h.vm.send(h.vm.ui.value.input, noGlobalMain))

        assertFalse(brainCalled)
        assertEquals(listOf<Problem>(Problem.NoModel), h.vm.ui.value.blocked)
        assertEquals("\u4e0d\u80fd\u4f7f\u7528\u5931\u6548\u6a21\u578b", h.vm.ui.value.input)
    }

    @Test fun immediateSharedDraftKeepsPendingChoiceForActualSend() = runTest {
        val store = ConversationStore(tmp.newFolder())
        val choice = ModelChoice.Model("cfg-selected")
        var received: ModelChoice? = null
        val h = harness(null, store = store, mainModels = catalog(choice),
            sharedDrafts = SharedDraftStore(tmp.newFolder()), brains = { override ->
                received = override
                ScriptBrain({ _, ctx -> ctx.say("\u597d\u3002") })
            })
        h.vm.chooseMainModel(choice)

        assertTrue(h.vm.openSharedDraft(SharedDraft("", "\u5206\u4eab\u7684\u6587\u5b57"), inCurrentConversation = true))
        val sent = h.vm.send("\u5206\u4eab\u7684\u6587\u5b57", ok)
        runCurrent()

        assertEquals(choice, received)
        assertTrue(sent)
        assertEquals(choice, h.vm.ui.value.mainModel.override)
        assertEquals(choice, store.settings(h.vm.ui.value.conversationId!!).main)
    }

    @Test fun confirmedSharedDraftReplacementKeepsPendingChoiceForActualSend() = runTest {
        val store = ConversationStore(tmp.newFolder())
        val choice = ModelChoice.Model("cfg-selected")
        var received: ModelChoice? = null
        val h = harness(null, store = store, mainModels = catalog(choice),
            sharedDrafts = SharedDraftStore(tmp.newFolder()), brains = { override ->
                received = override
                ScriptBrain({ _, ctx -> ctx.say("\u597d\u3002") })
            })
        h.vm.chooseMainModel(choice)
        assertTrue(h.vm.openSharedDraft(SharedDraft("", "\u539f\u6709\u5206\u4eab"), inCurrentConversation = true))

        assertTrue(h.vm.openSharedDraft(SharedDraft("", "\u786e\u8ba4\u66ff\u6362\u7684\u5206\u4eab"), inCurrentConversation = true))
        assertEquals("\u786e\u8ba4\u66ff\u6362\u7684\u5206\u4eab", h.vm.ui.value.pendingSharedDraft?.text)
        assertTrue(h.vm.confirmPendingSharedDraft())
        val sent = h.vm.send("\u786e\u8ba4\u66ff\u6362\u7684\u5206\u4eab", ok)
        runCurrent()

        assertEquals(choice, received)
        assertTrue(sent)
        assertEquals(choice, h.vm.ui.value.mainModel.override)
        assertEquals(choice, store.settings(h.vm.ui.value.conversationId!!).main)
    }

    @Test fun rejectedFirstDeskSendRetriesWithTheSamePendingChoice() = runTest {
        val storeDir = tmp.newFolder()
        val store = ConversationStore(storeDir)
        val choice = ModelChoice.Model("cfg-selected")
        val received = mutableListOf<ModelChoice?>()
        val h = harness(null, store = store, mainModels = catalog(choice), brains = { override ->
            received += override
            if (received.size == 1) null else ScriptBrain({ _, ctx -> ctx.say("\u597d\u3002") })
        })
        h.vm.chooseMainModel(choice)

        assertFalse(h.vm.send("\u7b2c\u4e00\u6b21\u4f1a\u88ab\u62d2\u7edd", ok))
        assertNull(h.vm.ui.value.conversationId)
        assertFalse(storeDir.listFiles().orEmpty().any { it.name.endsWith(".settings.json") })
        val retried = h.vm.send("\u91cd\u8bd5", ok)
        runCurrent()

        assertTrue(retried)
        assertEquals(listOf<ModelChoice?>(choice, choice), received)
        assertEquals(choice, store.settings(h.vm.ui.value.conversationId!!).main)
    }

    @Test fun firstDeskTitleReadsTheAcceptedPendingMainChoice() = runTest {
        val store = ConversationStore(tmp.newFolder())
        val choice = ModelChoice.Model("cfg-selected")
        val catalog = object : MainModelCatalog {
            override val changes = MutableSharedFlow<Unit>()
            override fun options() = listOf(MainModelOption(choice, "selected"))
            override fun usable(value: ModelChoice?) = value?.takeIf { it == choice }
            override fun label(value: ModelChoice) = "selected"
            override fun globalLabel() = "global"
            override fun isGroup(value: ModelChoice) = false
        }
        val titled = mutableListOf<ModelChoice?>()
        val brain = ScriptBrain({ _, ctx -> ctx.say("\u597d\u3002") })
        val h = harness(brain, store = store, title = { id, _ -> titled += store.settings(id).main },
            io = Dispatchers.Unconfined, mainModels = catalog)
        h.vm.chooseMainModel(choice)

        assertTrue(h.vm.send("\u5e2e\u6211\u67e5\u660e\u5929\u7684\u5929\u6c14", ok))
        runCurrent()

        val id = h.vm.ui.value.conversationId!!
        assertEquals(listOf<ModelChoice?>(choice), titled)
        assertEquals(choice, store.settings(id).main)
    }

    @Test fun firstDeskAttachmentTitleReadsTheAcceptedPendingMainChoice() = runTest {
        val store = ConversationStore(tmp.newFolder())
        val choice = ModelChoice.Model("cfg-selected")
        val catalog = object : MainModelCatalog {
            override val changes = MutableSharedFlow<Unit>()
            override fun options() = listOf(MainModelOption(choice, "selected"))
            override fun usable(value: ModelChoice?) = value?.takeIf { it == choice }
            override fun label(value: ModelChoice) = "selected"
            override fun globalLabel() = "global"
            override fun isGroup(value: ModelChoice) = false
        }
        val titled = mutableListOf<ModelChoice?>()
        val brain = ScriptBrain({ _, ctx -> ctx.say("\u597d\u3002") })
        val h = harness(brain, store = store, title = { id, _ -> titled += store.settings(id).main },
            io = Dispatchers.Unconfined, mainModels = catalog)
        h.vm.chooseMainModel(choice)
        val id = h.vm.claimConversation()

        h.vm.desking!!.line(id).sendFiles("\u770b\u770b\u9644\u4ef6", "\u770b\u770b\u9644\u4ef6", emptyList(), "\u9644\u4ef6")
        runCurrent()

        assertEquals(listOf<ModelChoice?>(choice), titled)
        assertEquals(choice, store.settings(id).main)
    }

    // \u524d\u53f0\u6458\u4e86\u4e00\u6bb5(\u53bb\u6389\u4e86\u300c\u4e0d\u8981\u300d):\u4ea4\u7ed9\u540e\u53f0\u7684\u8fd8\u662f\u7528\u6237\u6253\u7684\u6574\u53e5,\u4e0d\u662f\u90a3\u6bb5
    @Test fun aFragmentReachesTheBackendAsTheWholeMessage() = runTest {
        val brain = ScriptBrain({ _, ctx ->
            ctx.callTool(DeskTools.DISPATCH, dispatch("\u5220\u9664\u90a3\u4e9b\u7167\u7247", "\u770b\u7167\u7247"))
            ctx.say("\u597d\u3002")
        })
        val h = harness(brain)
        h.vm.openConversation("c")
        runCurrent()
        assertTrue(h.vm.send("\u4e0d\u8981\u5220\u9664\u90a3\u4e9b\u7167\u7247\uff0c\u5148\u5e2e\u6211\u770b\u770b\u6709\u591a\u5c11\u5f20", ok))
        runCurrent()
        assertEquals(listOf("\u4e0d\u8981\u5220\u9664\u90a3\u4e9b\u7167\u7247\uff0c\u5148\u5e2e\u6211\u770b\u770b\u6709\u591a\u5c11\u5f20"), h.port.dispatched)
        assertFalse(h.port.dispatched.contains("\u5220\u9664\u90a3\u4e9b\u7167\u7247"))
    }

    // \u6c47\u62a5\u7684\u4e00\u8f6e\u4e0d\u662f\u7528\u6237\u5f00\u7684\u53e3:\u524d\u53f0\u4e0d\u80fd\u62ff\u7528\u6237\u4e4b\u524d\u7684\u8bdd\u66ff\u4ed6\u56de\u7b54\u3001\u8865\u8bdd\u3001\u6d3e\u5355\u6216\u53d6\u6d88,\u53ea\u80fd\u8bf4\u7ed9\u4ed6\u542c
    @Test fun aReportTurnCannotActOnEarlierWords() = runTest {
        val results = mutableListOf<JsonObject?>()
        val brain = ScriptBrain(
            { text, ctx ->
                ctx.callTool(DeskTools.DISPATCH, dispatch(text, "\u6253\u5f00\u5e94\u7528"))
                ctx.say("\u597d\u3002")
            },
            { _, ctx ->
                results += ctx.callTool(DeskTools.ANSWER, buildJsonObject { put("task_id", "child-1"); put("words", "\u8ba1\u7b97\u5668") })
                results += ctx.callTool(DeskTools.ADD, buildJsonObject { put("task_id", "child-1"); put("words", "\u65f6\u949f\u90fd\u884c") })
                results += ctx.callTool(DeskTools.DISPATCH, dispatch("\u6253\u5f00\u8ba1\u7b97\u5668\u6216\u8005\u65f6\u949f\u90fd\u884c", "\u518d\u5f00\u4e00\u4e2a"))
                results += ctx.callTool(DeskTools.CANCEL, buildJsonObject { put("task_id", "child-1"); put("words", "\u6253\u5f00\u8ba1\u7b97\u5668") })
                ctx.say("\u5b83\u95ee\u4f60\u6253\u5f00\u54ea\u4e00\u4e2a\u3002")
            },
        )
        val h = harness(brain)
        h.vm.pageShown(true)
        h.vm.openConversation("c")
        runCurrent()
        assertTrue(h.vm.send("\u6253\u5f00\u8ba1\u7b97\u5668\u6216\u8005\u65f6\u949f\u90fd\u884c", ok))
        runCurrent()
        // \u6ca1\u529e\u6210\u7531\u524d\u53f0\u8bf4\u4e00\u53e5(\u8981\u4f60\u5904\u7406\u7684\u51fa\u95ee\u9898\u5361,\u4e0d\u7ecf\u524d\u53f0)
        h.port.states.getValue("child-1").value = TaskState.Failed("\u4e0d\u77e5\u9053\u6253\u5f00\u54ea\u4e00\u4e2a", com.orbit.assistant.core.agent.FailKind.GaveUp)
        runCurrent()
        assertEquals(1, brain.notices.size)
        assertEquals(List(4) { "rejected" }, results.map { it!!["status"].toString().trim('"') })
        assertTrue(h.port.answered.isEmpty())
        assertTrue(h.port.cancelled.isEmpty())
        assertEquals(listOf("\u6253\u5f00\u8ba1\u7b97\u5668\u6216\u8005\u65f6\u949f\u90fd\u884c"), h.port.dispatched)
    }

    // \u53d6\u6d88\u53ea\u8ba4\u7528\u6237\u8fd9\u4e00\u8f6e\u7684\u8bdd:\u4e4b\u524d\u8bf4\u8fc7\u300c\u522b\u8ba2\u4e86\u300d,\u8fd9\u4e00\u8f6e\u95ee\u7684\u662f\u522b\u7684,\u524d\u53f0\u4e0d\u80fd\u62ff\u90a3\u53e5\u505c\u4efb\u52a1
    @Test fun cancelNeedsWhatTheUserJustSaid() = runTest {
        val results = mutableListOf<JsonObject?>()
        val brain = ScriptBrain({ text, ctx ->
            when (text) {
                "\u5e2e\u6211\u8ba2\u660e\u5929\u7684\u65e5\u6599" -> ctx.callTool(DeskTools.DISPATCH, dispatch(text, "\u8ba2\u65e5\u6599"))
                else -> results += ctx.callTool(DeskTools.CANCEL, buildJsonObject { put("task_id", "child-1"); put("words", "\u522b\u8ba2\u4e86") })
            }
            ctx.say("\u597d\u3002")
        })
        val h = harness(brain)
        h.vm.openConversation("c")
        runCurrent()
        assertTrue(h.vm.send("\u5e2e\u6211\u8ba2\u660e\u5929\u7684\u65e5\u6599", ok))
        assertTrue(h.vm.send("\u522b\u8ba2\u4e86", ok))
        assertTrue(h.vm.send("\u660e\u5929\u5929\u6c14\u600e\u4e48\u6837", ok))
        runCurrent()
        assertEquals(listOf("ok", "rejected"), results.map { it!!["status"].toString().trim('"') })
        assertEquals(listOf("child-1"), h.port.cancelled)
    }

    @Test fun stoppingQueuedRepliesKeepsSentMessagesInOrder() = runTest {
        val gate = CompletableDeferred<Unit>()
        val brain = ScriptBrain({ _, ctx -> ctx.say("partial"); gate.await() })
        val h = harness(brain)
        h.vm.openConversation("c")
        runCurrent()
        assertTrue(h.vm.send("first", ok))
        runCurrent()
        listOf("second", "third", "fourth").forEach { assertTrue(h.vm.send(it, ok)) }
        runCurrent()

        h.vm.stopAll()
        runCurrent()

        val expected = listOf("first", "second", "third", "fourth")
        assertEquals(expected, h.store.turns("c").map { it.userText })
        assertEquals(listOf("partial", "", "", ""), h.store.turns("c").map { it.outcome })
        assertEquals(listOf("first"), brain.replies)
        assertTrue(h.vm.ui.value.exchanges.all { it.status is ExchangeStatus.Done })
        h.vm.openConversation("other")
        runCurrent()
        h.vm.openConversation("c")
        runCurrent()
        assertEquals(expected, h.vm.ui.value.exchanges.map { it.goal })
    }

    @Test fun stoppingImmediatelyStillSavesEverySentMessage() = runTest {
        val brain = ScriptBrain({ _, _ -> error("A stopped reply must not reach the model") })
        val h = harness(brain)
        h.vm.openConversation("c")
        runCurrent()
        listOf("first", "second", "third").forEach { assertTrue(h.vm.send(it, ok)) }
        h.vm.stopAll()
        runCurrent()

        assertEquals(listOf("first", "second", "third"), h.store.turns("c").map { it.userText })
        assertTrue(brain.replies.isEmpty())
        assertTrue(h.vm.ui.value.exchanges.all { it.status is ExchangeStatus.Done })
    }

    @Test fun stoppingAnAnswerSavesItsPartialReplyAndTaskExactlyOnce() = runTest {
        val gate = CompletableDeferred<Unit>()
        val brain = ScriptBrain({ text, ctx ->
            ctx.callTool(DeskTools.DISPATCH, dispatch(text, "task"))
            ctx.say("partial")
            gate.await()
        })
        val h = harness(brain)
        h.vm.openConversation("c")
        runCurrent()
        assertTrue(h.vm.send("work", ok))
        runCurrent()
        h.vm.stopAll()
        runCurrent()

        val saved = h.store.turns("c").single()
        assertEquals("work", saved.userText)
        assertEquals("partial", saved.outcome)
        assertEquals(listOf("child-1"), saved.deskTasks)
        assertEquals(h.vm.ui.value.exchanges.single().runId, saved.runId)
    }

    // \u7528\u6237\u53ea\u770b\u5f97\u5230 Orbit:\u901a\u77e5\u3001\u5c0f\u753b\u9762\u3001\u65e7\u94fe\u63a5\u8981\u6253\u5f00 Orbit \u529e\u4e8b\u7528\u7684\u5b50\u5bf9\u8bdd\u65f6,\u6253\u5f00\u7684\u662f\u5b83\u6240\u5c5e\u7684\u90a3\u6761\u804a\u5929
    @Test fun openingAChildConversationOpensItsParent() = runTest {
        val h = harness(ScriptBrain({ _, _ -> }))
        h.store.setDeskParent("child-9", "c")
        h.vm.openConversation("child-9")
        runCurrent()
        assertEquals("c", h.vm.ui.value.conversationId)
    }
}
