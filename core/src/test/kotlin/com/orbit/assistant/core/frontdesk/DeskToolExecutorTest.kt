package com.orbit.assistant.core.frontdesk

import com.orbit.assistant.core.agent.FailKind
import com.orbit.assistant.core.agent.TaskState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeskToolExecutorTest {
    /** \u5047\u7684\u4efb\u52a1\u7aef\u53e3:\u8bb0\u4e0b\u6536\u5230\u7684\u8c03\u7528,\u6d3e\u51fa\u53bb\u7684\u4efb\u52a1\u6309\u987a\u5e8f\u7f16\u53f7 t1\u3001t2…;[queueAt] \u975e\u7a7a\u65f6\u6d3e\u5355\u7ed3\u679c\u662f\u6392\u961f\u3002 */
    private class FakePort : DeskTaskPort {
        data class Dispatch(val words: String, val note: String, val parent: String)

        val dispatched = mutableListOf<Dispatch>()
        val steered = mutableListOf<Pair<String, String>>()
        val answered = mutableListOf<Pair<String, String>>()
        val cancelled = mutableListOf<String>()
        val states = HashMap<String, MutableStateFlow<TaskState>>()
        val positions = HashMap<String, Int>()
        var queueAt: Int? = null
        var accept = true

        override fun dispatch(words: String, note: String, parentConversation: String): DispatchOutcome {
            dispatched += Dispatch(words, note, parentConversation)
            val id = "t${dispatched.size}"
            states[id] = MutableStateFlow(TaskState.Idle)
            return queueAt?.let { DispatchOutcome.Queued(id, it) } ?: DispatchOutcome.Started(id)
        }

        /** \u5e26\u6587\u4ef6\u6d3e\u7684:\u5b50\u4f1a\u8bdd\u7f16\u53f7 f1\u3001f2…,[prepare] \u7ed9\u51fa\u7684\u539f\u8bdd\u8bb0\u5728 [withFiles]\u3002 */
        val withFiles = mutableListOf<Pair<String, String>>()

        override suspend fun dispatchWithFiles(parentConversation: String, prepare: suspend (child: String) -> String?): DispatchOutcome {
            val id = "f${withFiles.size + 1}"
            val words = prepare(id) ?: return DispatchOutcome.Failed("files_not_ready")
            withFiles += id to words
            states[id] = MutableStateFlow(TaskState.Idle)
            return queueAt?.let { DispatchOutcome.Queued(id, it) } ?: DispatchOutcome.Started(id)
        }

        override fun state(taskId: String): StateFlow<TaskState>? = states[taskId]
        override fun queuePosition(taskId: String): Int? = positions[taskId]
        override fun steer(taskId: String, words: String): Boolean = accept.also { steered += taskId to words }
        override fun answer(taskId: String, words: String): Boolean = accept.also { answered += taskId to words }
        override fun cancel(taskId: String): Boolean = accept.also { cancelled += taskId }
    }

    private var now = 1_000_000L
    private val port = FakePort()
    private val ledger = DeskLedger()
    private val notified = mutableListOf<DeskTaskEntry>()
    /** \u6838\u5bf9\u7528\u6237\u539f\u8bdd:[said] \u7ed9\u6d3e\u5355\u3001\u8865\u8bdd\u3001\u56de\u7b54,[saidNow] \u7ed9\u53d6\u6d88;\u9ed8\u8ba4\u8ba4\u6a21\u578b\u7ed9\u7684\u90a3\u6bb5\u672c\u8eab\u3002 */
    private var said: (String) -> String? = { it }
    private var saidNow: (String) -> String? = { it }
    private val words = object : DeskWords {
        override fun said(fragment: String) = this@DeskToolExecutorTest.said(fragment)
        override fun saidNow(fragment: String) = this@DeskToolExecutorTest.saidNow(fragment)
    }

    private fun executor(words: DeskWords = this.words) = DeskToolExecutor(
        tasks = port, ledger = ledger, words = words, clock = { now },
        conversationId = "c1", onDispatched = { notified += it },
    )

    private fun args(vararg pairs: Pair<String, String>): JsonObject = buildJsonObject { pairs.forEach { (k, v) -> put(k, v) } }

    private fun run(name: String, vararg pairs: Pair<String, String>) =
        runBlocking { executor().execute(name, args(*pairs)) }

    private fun JsonObject.str(key: String) = get(key)?.jsonPrimitive?.content

    private fun dispatch(words: String = "\u5e2e\u6211\u8ba2\u660e\u5929\u7684\u4f1a\u8bae\u5ba4") =
        run(DeskTools.DISPATCH, "words" to words, "note" to "\u4e0a\u5348\u5341\u70b9\u5de6\u53f3", "title" to "\u8ba2\u4f1a\u8bae\u5ba4")

    @Test
    fun dispatchRejectsUnverifiedWords() {
        said = { null }
        val result = dispatch()
        assertEquals(buildJsonObject { put("status", "rejected"); put("reason", "words_not_verified") }, result)
        assertTrue(port.dispatched.isEmpty())
        assertTrue(ledger.all().isEmpty())
    }

    @Test
    fun dispatchPassesWordsAndNoteSeparately() {
        val result = dispatch()
        assertEquals(buildJsonObject { put("status", "started"); put("task_id", "t1") }, result)
        assertEquals(listOf(FakePort.Dispatch("\u5e2e\u6211\u8ba2\u660e\u5929\u7684\u4f1a\u8bae\u5ba4", "\u4e0a\u5348\u5341\u70b9\u5de6\u53f3", "c1")), port.dispatched)
        val entry = DeskTaskEntry("t1", "\u8ba2\u4f1a\u8bae\u5ba4", "\u5e2e\u6211\u8ba2\u660e\u5929\u7684\u4f1a\u8bae\u5ba4", now)
        assertEquals(listOf(entry), ledger.all())
        assertEquals(listOf(entry), notified)
    }

    @Test
    fun dispatchQueuedReportsPosition() {
        port.queueAt = 2
        val result = dispatch()
        assertEquals(buildJsonObject { put("status", "queued"); put("task_id", "t1"); put("position", 2) }, result)
        assertEquals(1, ledger.all().size)
    }

    @Test
    fun dispatchFailureIsNotRecorded() {
        val failing = object : DeskTaskPort by port {
            override fun dispatch(words: String, note: String, parentConversation: String) = DispatchOutcome.Failed("no_model")
        }
        val result = runBlocking {
            DeskToolExecutor(failing, ledger, words, { now }, "c1", { notified += it })
                .execute(DeskTools.DISPATCH, args("words" to "\u67e5\u5929\u6c14", "title" to "\u5929\u6c14"))
        }
        assertEquals(buildJsonObject { put("status", "failed"); put("reason", "no_model") }, result)
        assertTrue(ledger.all().isEmpty())
        assertTrue(notified.isEmpty())
    }

    @Test
    fun dispatchSameWordsTwiceReturnsExistingTask() {
        dispatch()
        now += DISPATCH_DEDUPE_MS - 1
        val again = dispatch()
        assertEquals(buildJsonObject { put("status", "already_dispatched"); put("task_id", "t1") }, again)
        assertEquals(1, port.dispatched.size)

        now += 2
        val later = dispatch()
        assertEquals("started", later.str("status"))
        assertEquals("t2", later.str("task_id"))
        assertEquals(2, port.dispatched.size)
    }

    @Test
    fun answerAndAddRequireVerifiedWords() {
        dispatch()
        said = { null }
        val rejected = buildJsonObject { put("status", "rejected"); put("reason", "words_not_verified") }
        assertEquals(rejected, run(DeskTools.ANSWER, "task_id" to "t1", "words" to "\u9009\u7b2c\u4e8c\u4e2a"))
        assertEquals(rejected, run(DeskTools.ADD, "task_id" to "t1", "words" to "\u987a\u4fbf\u8ba2\u5348\u996d"))
        assertTrue(port.answered.isEmpty())
        assertTrue(port.steered.isEmpty())

        said = { it }
        val ok = buildJsonObject { put("status", "ok") }
        assertEquals(ok, run(DeskTools.ANSWER, "task_id" to "t1", "words" to "\u9009\u7b2c\u4e8c\u4e2a"))
        assertEquals(ok, run(DeskTools.ADD, "task_id" to "t1", "words" to "\u987a\u4fbf\u8ba2\u5348\u996d"))
        assertEquals(listOf("t1" to "\u9009\u7b2c\u4e8c\u4e2a"), port.answered)
        assertEquals(listOf("t1" to "\u987a\u4fbf\u8ba2\u5348\u996d"), port.steered)
    }

    @Test
    fun portRefusalIsNotAccepted() {
        dispatch()
        port.accept = false
        val refused = buildJsonObject { put("status", "not_accepted") }
        assertEquals(refused, run(DeskTools.ANSWER, "task_id" to "t1", "words" to "\u597d"))
        assertEquals(refused, run(DeskTools.CANCEL, "task_id" to "t1", "words" to "\u522b\u8ba2\u4e86"))
    }

    @Test
    fun cancelGoesToPort() {
        dispatch()
        assertEquals(buildJsonObject { put("status", "ok") }, run(DeskTools.CANCEL, "task_id" to "t1", "words" to "\u522b\u8ba2\u4e86"))
        assertEquals(listOf("t1"), port.cancelled)
    }

    @Test
    fun unknownTaskIdIsRejected() {
        dispatch()
        val unknown = buildJsonObject { put("status", "unknown_task") }
        assertEquals(unknown, run(DeskTools.ADD, "task_id" to "t9", "words" to "\u987a\u4fbf\u8ba2\u5348\u996d"))
        assertEquals(unknown, run(DeskTools.ANSWER, "task_id" to "t9", "words" to "\u597d"))
        assertEquals(unknown, run(DeskTools.CANCEL, "task_id" to "t9"))
        assertEquals(unknown, run(DeskTools.CANCEL))
        assertTrue(port.steered.isEmpty() && port.answered.isEmpty() && port.cancelled.isEmpty())
    }

    @Test
    fun askOwnerIsNotHandledHere() {
        assertEquals(buildJsonObject { put("status", "unsupported") }, run(DeskTools.ASK_OWNER, "question" to "\u53ef\u4ee5\u5417"))
        assertEquals(buildJsonObject { put("status", "unsupported") }, run("tap"))
    }

    @Test
    fun toolSetsCarryOnlyHandoffTools() {
        fun names(set: DeskToolSet) = DeskTools.specs(set).map { LlmBrain.toolSpec(it).name }.toSet()
        assertEquals(setOf("dispatch_task", "add_to_task", "answer_task", "cancel_task"), names(DeskToolSet.User))
        assertEquals(setOf("ask_owner"), names(DeskToolSet.Phone))
        val dispatchSpec = LlmBrain.toolSpec(DeskTools.specs(DeskToolSet.User).first { LlmBrain.toolSpec(it).name == DeskTools.DISPATCH })
        assertFalse(dispatchSpec.description.startsWith("\""))
    }

    @Test
    fun wordsDescriptionIsVerbatimRule() {
        val withWords = DeskTools.specs(DeskToolSet.User).filter { it.getValue("parameters").jsonObject.getValue("properties").jsonObject.containsKey("words") }
        assertEquals(setOf(DeskTools.DISPATCH, DeskTools.ADD, DeskTools.ANSWER, DeskTools.CANCEL), withWords.map { it.str("name") }.toSet())
        withWords.forEach {
            val words = it.getValue("parameters").jsonObject.getValue("properties").jsonObject.getValue("words").jsonObject
            assertEquals("\u7528\u6237\u8bf4\u8fc7\u7684\u539f\u8bdd\uff0c\u9010\u5b57\u7167\u6284\uff0c\u4e0d\u8981\u6539\u5199", words.str("description"))
        }
    }

    @Test
    fun lookupNamesAreUnsupported() {
        val unsupported = buildJsonObject { put("status", "unsupported") }
        assertEquals(unsupported, run("check_tasks"))
        assertEquals(unsupported, run("web_search", "query" to "\u660e\u5929\u5929\u6c14"))
        assertEquals(unsupported, run("recall_memory", "query" to "\u5ea7\u4f4d"))
        assertTrue(port.dispatched.isEmpty() && port.steered.isEmpty() && port.answered.isEmpty() && port.cancelled.isEmpty())
    }

    @Test
    fun dedupeIgnoresFinishedTask() {
        val finished = listOf(TaskState.Succeeded("\u8ba2\u597d\u4e86"), TaskState.Failed("\u6ee1\u4e86", FailKind.GaveUp), TaskState.Cancelled)
        var latest = dispatch().str("task_id")!!
        finished.forEachIndexed { i, state ->
            // \u4e0a\u4e00\u4ef6\u540c\u8bdd\u4efb\u52a1\u5df2\u7ecf\u7ed3\u675f:30 \u79d2\u5185\u518d\u8bf4\u540c\u4e00\u53e5,\u5f53\u65b0\u4efb\u52a1\u6d3e\u3002
            port.states.getValue(latest).value = state
            now += 1_000
            val again = dispatch()
            assertEquals("started", again.str("status"))
            assertEquals("t${i + 2}", again.str("task_id"))
            latest = again.str("task_id")!!
        }
        // \u6700\u540e\u6d3e\u51fa\u7684\u90a3\u4ef6\u8fd8\u5728\u8dd1:\u540c\u4e00\u53e5\u8bdd\u4ecd\u7136\u8ba4\u6210\u91cd\u590d\u3002
        port.states.getValue("t4").value = TaskState.Running(step = 1, note = "tap")
        now += 1_000
        assertEquals(buildJsonObject { put("status", "already_dispatched"); put("task_id", "t4") }, dispatch())
    }

    @Test
    fun dispatchThrowingPortGivesFailed() {
        val throwing = object : DeskTaskPort by port {
            override fun dispatch(words: String, note: String, parentConversation: String): DispatchOutcome = error("service gone")
        }
        val result = runBlocking {
            DeskToolExecutor(throwing, ledger, words, { now }, "c1", { notified += it })
                .execute(DeskTools.DISPATCH, args("words" to "\u67e5\u5929\u6c14", "title" to "\u5929\u6c14"))
        }
        assertEquals(buildJsonObject { put("status", "failed"); put("reason", "service gone") }, result)
        assertTrue(ledger.all().isEmpty())
        assertTrue(notified.isEmpty())
    }

    @Test
    fun ledgerFindMatchesWordsWithinWindow() {
        ledger.add(DeskTaskEntry("a", "A", "\u67e5\u5929\u6c14", 100))
        ledger.add(DeskTaskEntry("b", "B", "\u67e5\u5929\u6c14", 200))
        assertEquals("b", ledger.find("\u67e5\u5929\u6c14", since = 150)?.taskId)
        assertEquals("b", ledger.find(" \u67e5\u5929\u6c14 ", since = 0)?.taskId)
        assertNull(ledger.find("\u67e5\u5929\u6c14", since = 201))
        assertNull(ledger.find("\u8ba2\u673a\u7968", since = 0))
    }
    // \u5e26\u6587\u4ef6\u7684\u4e00\u53e5:\u7528\u6237\u6253\u7684\u8bdd\u7167\u6837\u8981\u6838\u5bf9;\u6d3e\u6210\u4e00\u4ef6\u65b0\u4efb\u52a1,\u767b\u8bb0\u8fdb\u8d26\u672c\u3001\u4ea4\u7ed9\u524d\u53f0\u8ddf\u8fdb,\u548c dispatch_task \u540c\u5f62
    @Test
    fun dispatchWithFilesChecksWordsAndRecordsTheTask() {
        val result = runBlocking { executor().dispatchWithFiles("\u770b\u770b\u8fd9\u4efd\u5408\u540c", "\u770b\u5408\u540c") { child -> "\u770b\u770b\u8fd9\u4efd\u5408\u540c\n\u9644\u4ef6:$child/a.pdf" } }
        assertEquals(buildJsonObject { put("status", "started"); put("task_id", "f1") }, result)
        assertEquals(listOf("f1" to "\u770b\u770b\u8fd9\u4efd\u5408\u540c\n\u9644\u4ef6:f1/a.pdf"), port.withFiles)
        val entry = DeskTaskEntry("f1", "\u770b\u5408\u540c", "\u770b\u770b\u8fd9\u4efd\u5408\u540c", now)
        assertEquals(listOf(entry), ledger.all())
        assertEquals(listOf(entry), notified)
        assertTrue(port.dispatched.isEmpty())

        said = { null }
        val rejected = runBlocking { executor().dispatchWithFiles("\u4e0d\u662f\u7528\u6237\u8bf4\u7684", "x") { "\u4e0d\u662f\u7528\u6237\u8bf4\u7684" } }
        assertEquals("rejected", rejected.str("status"))
        assertEquals(1, port.withFiles.size)
    }

    // \u53ea\u53d1\u4e86\u6587\u4ef6\u3001\u6ca1\u5199\u8bdd:\u6ca1\u6709\u8981\u6838\u5bf9\u7684\u539f\u8bdd,\u7167\u6837\u6d3e;\u6587\u4ef6\u6ca1\u653e\u8fdb\u53bb\u65f6\u56de failed,\u4e0d\u767b\u8bb0
    @Test
    fun dispatchWithFilesWithoutWordsAndFailedPrepare() {
        said = { null }
        val onlyFiles = runBlocking { executor().dispatchWithFiles("", "a.pdf") { "\u9644\u4ef6:a.pdf" } }
        assertEquals("started", onlyFiles.str("status"))
        assertEquals("a.pdf", ledger.all().single().title)
        val failed = runBlocking { executor().dispatchWithFiles("", "b.pdf") { null } }
        assertEquals(buildJsonObject { put("status", "failed"); put("reason", "files_not_ready") }, failed)
        assertEquals(1, ledger.all().size)
    }

    // \u4ea4\u7ed9\u540e\u53f0\u7684\u662f\u7247\u6bb5\u6240\u5728\u7684\u6574\u53e5:\u6458\u6389\u5426\u5b9a\u8bcd\u6539\u4e0d\u4e86\u7528\u6237\u7684\u610f\u601d
    @Test
    fun dispatchHandsOverTheWholeSentence() {
        val sentence = "\u4e0d\u8981\u5220\u9664\u90a3\u4e9b\u7167\u7247\uff0c\u5148\u5e2e\u6211\u770b\u770b\u6709\u591a\u5c11\u5f20"
        said = { f -> sentence.takeIf { f in it } }
        assertEquals("started", dispatch("\u5220\u9664\u90a3\u4e9b\u7167\u7247").str("status"))
        assertEquals(sentence, port.dispatched.single().words)
        assertEquals(sentence, ledger.all().single().words)
    }

    @Test
    fun addAndAnswerHandOverTheWholeSentence() {
        dispatch()
        val sentence = "\u4e0d\u662f\u8fd9\u5bb6\uff0c\u6362\u6210\u697c\u4e0b\u90a3\u5bb6"
        said = { f -> sentence.takeIf { f in it } }
        run(DeskTools.ADD, "task_id" to "t1", "words" to "\u6362\u6210\u697c\u4e0b\u90a3\u5bb6")
        run(DeskTools.ANSWER, "task_id" to "t1", "words" to "\u697c\u4e0b\u90a3\u5bb6")
        assertEquals(listOf("t1" to sentence), port.steered)
        assertEquals(listOf("t1" to sentence), port.answered)
    }

    // \u4e00\u53e5\u8bdd\u529e\u4e24\u4ef6\u4e8b:\u4e24\u4ef6\u90fd\u5e26\u6574\u53e5,\u4e0d\u56e0\u4e3a\u539f\u8bdd\u76f8\u540c\u88ab\u5f53\u6210\u91cd\u590d;\u540c\u4e00\u4ef6\u518d\u6d3e\u4e00\u6b21\u624d\u7b97\u91cd\u590d
    @Test
    fun oneSentenceCanStartTwoTasks() {
        val sentence = "\u5e2e\u6211\u8ba2\u65e5\u6599,\u518d\u67e5\u6c47\u7387"
        said = { f -> sentence.takeIf { f in it } }
        val first = run(DeskTools.DISPATCH, "words" to "\u5e2e\u6211\u8ba2\u65e5\u6599", "title" to "\u8ba2\u65e5\u6599")
        val second = run(DeskTools.DISPATCH, "words" to "\u518d\u67e5\u6c47\u7387", "title" to "\u67e5\u6c47\u7387")
        assertEquals(listOf("started", "started"), listOf(first.str("status"), second.str("status")))
        assertEquals(listOf(sentence, sentence), port.dispatched.map { it.words })
        val again = run(DeskTools.DISPATCH, "words" to "\u518d\u67e5\u6c47\u7387", "title" to "\u67e5\u6c47\u7387")
        assertEquals(buildJsonObject { put("status", "already_dispatched"); put("task_id", "t2") }, again)
    }

    // \u53d6\u6d88\u4e5f\u8981\u7528\u6237\u8fd9\u4e00\u8f6e\u7684\u539f\u8bdd:\u6ca1\u5e26\u3001\u6216\u53ea\u662f\u4e4b\u524d\u8bf4\u8fc7\u7684,\u90fd\u4e0d\u505c
    @Test
    fun cancelNeedsTheCurrentTurnsWords() {
        dispatch()
        val rejected = buildJsonObject { put("status", "rejected"); put("reason", "words_not_verified") }
        assertEquals(rejected, run(DeskTools.CANCEL, "task_id" to "t1"))
        saidNow = { null }
        assertEquals(rejected, run(DeskTools.CANCEL, "task_id" to "t1", "words" to "\u522b\u8ba2\u4e86"))
        assertTrue(port.cancelled.isEmpty())
        saidNow = { it }
        assertEquals(buildJsonObject { put("status", "ok") }, run(DeskTools.CANCEL, "task_id" to "t1", "words" to "\u522b\u8ba2\u4e86"))
        assertEquals(listOf("t1"), port.cancelled)
    }

    // \u4e0d\u662f\u7528\u6237\u5f00\u53e3\u7684\u4e00\u8f6e(\u6c47\u62a5):\u4ec0\u4e48\u539f\u8bdd\u90fd\u4e0d\u8ba4,\u56db\u4e2a\u5de5\u5177\u90fd\u4e0d\u52a8\u540e\u53f0
    @Test
    fun noWordsAreAcceptedOnAReportTurn() {
        dispatch()
        val none = executor(DeskWords.None)
        val rejected = buildJsonObject { put("status", "rejected"); put("reason", "words_not_verified") }
        runBlocking {
            assertEquals(rejected, none.execute(DeskTools.DISPATCH, args("words" to "\u5e2e\u6211\u8ba2\u660e\u5929\u7684\u4f1a\u8bae\u5ba4", "title" to "x")))
            assertEquals(rejected, none.execute(DeskTools.ADD, args("task_id" to "t1", "words" to "\u987a\u4fbf\u8ba2\u5348\u996d")))
            assertEquals(rejected, none.execute(DeskTools.ANSWER, args("task_id" to "t1", "words" to "\u8ba1\u7b97\u5668")))
            assertEquals(rejected, none.execute(DeskTools.CANCEL, args("task_id" to "t1", "words" to "\u522b\u8ba2\u4e86")))
            assertEquals(rejected, none.dispatchWithFiles("\u770b\u770b\u8fd9\u4efd\u5408\u540c", "x") { "\u770b\u770b\u8fd9\u4efd\u5408\u540c" })
        }
        assertEquals(1, port.dispatched.size)
        assertTrue(port.steered.isEmpty() && port.answered.isEmpty() && port.cancelled.isEmpty() && port.withFiles.isEmpty())
    }
}
