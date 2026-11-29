package com.orbit.assistant.frontdesk

import com.orbit.assistant.chat.ConversationStore
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.frontdesk.DeskTools
import com.orbit.assistant.core.run.Delivery
import com.orbit.assistant.i18n.ChineseTexts
import com.orbit.assistant.task.ownResultNotice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * \u4e00\u4ef6\u4efb\u52a1\u6536\u5c3e\u65f6\u4efb\u52a1\u81ea\u5df1\u7684\u300c\u4efb\u52a1\u5b8c\u6210\u300d\u548c\u524d\u53f0\u515c\u5e95\u901a\u77e5\u52a0\u8d77\u6765\u7684\u6761\u6570:\u524d\u53f0\u6b64\u523b\u6b63\u8ddf\u7740\u8fd9\u6b21\u8fd0\u884c\u65f6\u53ea\u6709\u524d\u53f0\u90a3\u4e00\u6761;
 * \u524d\u53f0\u6ca1\u5728\u8ddf\u7684(\u5b50\u4f1a\u8bdd\u91cc\u76f4\u63a5\u5f00\u7684\u53e6\u4e00\u4ef6\u3001\u8fdb\u7a0b\u6ca1\u4e86\u4ee5\u540e\u8865\u9001\u7684\u3001\u524d\u53f0\u4f1a\u8bdd\u5df2\u5220\u7684)\u4efb\u52a1\u7167\u65e7\u81ea\u5df1\u53d1\u3002
 */
class DeskResultNoticeTest {
    @get:Rule val tmp = TemporaryFolder()
    @get:Rule val texts = ChineseTexts()

    private class FakeRun(override val conversationId: String, override val key: String, initial: TaskState) : DeskRun {
        val flow = MutableStateFlow(initial)
        override val state: StateFlow<TaskState> get() = flow
        override fun steer(words: String) = true
        override fun answer(words: String) {}
        override fun cancel() {}
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @After fun tearDown() = scope.cancel()

    private inner class Rig {
        val store = ConversationStore(tmp.newFolder())
        val runs = MutableStateFlow<List<DeskRun>>(emptyList())
        val notices = mutableListOf<DeskNotice>()
        val port = AppDeskTaskPort(store, runs, { runs.value }, { _, _, _ -> }, { 1 }, scope, { "\u6ca1\u5f00\u59cb" }, { "\u4e2d\u65ad\u4e86" })
        val registry = DeskRegistry(store, port, DeskNotifier(store) { synchronized(notices) { notices += it } }, { null })

        /** \u9875\u9762\u4e0d\u5728\u65f6\u7531\u524d\u53f0\u6d3e\u51fa\u4e00\u4ef6,\u8fd4\u56de\u5b50\u4f1a\u8bdd\u7f16\u53f7\u3002 */
        suspend fun dispatch(words: String): String =
            registry.executor("p", AnyWords).execute(DeskTools.DISPATCH, buildJsonObject { put("words", words) })["task_id"]!!.jsonPrimitive.content

        /** \u8fd0\u884c [run] \u4ee5 [end] \u6536\u5c3e,\u4efb\u52a1\u90a3\u8fb9\u6309 [ownResultNotice] \u51b3\u5b9a\u53d1\u4e0d\u53d1,\u8fd4\u56de\u5b83\u53d1\u4e86\u51e0\u6761(0 \u6216 1)\u3002 */
        fun taskNotices(run: FakeRun, end: TaskState, restored: Boolean = false): Int {
            val delivery = Delivery.Result("result:${run.key}", run.conversationId, "\u597d\u4e86", restored = restored)
            return if (ownResultNotice(delivery, run.key, end, registry::reportsEnding)) 1 else 0
        }

        fun deskNotices() = synchronized(notices) { notices.size }
    }

    private suspend fun eventually(what: String, check: () -> Boolean) {
        try {
            withTimeout(5_000) { while (!check()) delay(10) }
        } catch (e: Exception) {
            throw AssertionError("timed out waiting for $what", e)
        }
    }

    @Test fun aDeskFollowedRunNotifiesExactlyOnce() = runBlocking {
        val rig = Rig()
        val child = rig.dispatch("\u67e5\u5929\u6c14")
        val run = FakeRun(child, "k1", TaskState.Running(1, "\u6253\u5f00\u5929\u6c14"))
        rig.runs.value = listOf(run)
        eventually("port binds the run") { rig.port.followedTaskOf("k1") == child }

        val end = TaskState.Succeeded("\u6674")
        run.flow.value = end
        val own = rig.taskNotices(run, end)
        eventually("desk report") { rig.deskNotices() == 1 }
        assertEquals(0, own)
        assertEquals(1, rig.deskNotices() + own)
    }

    // \u5b50\u4f1a\u8bdd\u91cc\u6536\u5c3e\u540e\u7528\u6237\u76f4\u63a5\u6253\u5b57\u53c8\u5f00\u4e86\u4e00\u4ef6:\u524d\u53f0\u4e0d\u8ddf\u8fd9\u6b21\u8fd0\u884c,\u4efb\u52a1\u81ea\u5df1\u53d1\u3002
    @Test fun aRunTypedInTheChildNotifiesItself() = runBlocking {
        val rig = Rig()
        val child = rig.dispatch("\u67e5\u5929\u6c14")
        val first = FakeRun(child, "k1", TaskState.Running(1, "\u6253\u5f00\u5929\u6c14"))
        rig.runs.value = listOf(first)
        eventually("port binds the run") { rig.port.followedTaskOf("k1") == child }
        first.flow.value = TaskState.Succeeded("\u6674")
        eventually("desk report") { rig.deskNotices() == 1 }
        rig.runs.value = emptyList()

        val second = FakeRun(child, "k2", TaskState.Running(1, "\u518d\u67e5\u660e\u5929"))
        rig.runs.value = listOf(second)
        val end = TaskState.Succeeded("\u660e\u5929\u591a\u4e91")
        second.flow.value = end
        delay(200)
        assertEquals(1, rig.taskNotices(second, end))
        assertEquals("desk stays quiet about a run it does not follow", 1, rig.deskNotices())
    }

    // \u8fdb\u7a0b\u6ca1\u4e86\u4ee5\u540e\u6062\u590d\u3001\u8865\u9001\u7684\u7ed3\u679c:\u4efb\u52a1\u81ea\u5df1\u53d1,\u524d\u53f0\u6b64\u523b\u8ddf\u4e0d\u8ddf\u90fd\u4e00\u6837\u3002
    @Test fun aRecoveredResendNotifiesItself() = runBlocking {
        val rig = Rig()
        val child = rig.dispatch("\u67e5\u5929\u6c14")
        val run = FakeRun(child, "k1", TaskState.Running(1, "\u6253\u5f00\u5929\u6c14"))
        rig.runs.value = listOf(run)
        eventually("port binds the run") { rig.port.followedTaskOf("k1") == child }
        assertEquals(1, rig.taskNotices(run, TaskState.Succeeded("\u6674"), restored = true))
        assertTrue(ownResultNotice(Delivery.Result("result:k1", child, "\u6674", restored = true), null, TaskState.Idle) { _, _ -> true })
    }

    // \u524d\u53f0\u4f1a\u8bdd\u5220\u4e86(\u524d\u53f0\u5df2\u6536\u6389),\u6216\u8005\u7528\u6237\u81ea\u5df1\u53d6\u6d88\u7684(\u524d\u53f0\u4e0d\u8bf4),\u4efb\u52a1\u81ea\u5df1\u53d1\u3002
    @Test fun noLiveDeskOrACancelMeansTheTaskNotifies() = runBlocking {
        val rig = Rig()
        val child = rig.dispatch("\u67e5\u5929\u6c14")
        val run = FakeRun(child, "k1", TaskState.Running(1, "\u6253\u5f00\u5929\u6c14"))
        rig.runs.value = listOf(run)
        eventually("port binds the run") { rig.port.followedTaskOf("k1") == child }
        assertTrue(rig.registry.reportsEnding("k1", TaskState.Succeeded("\u6674")))
        assertFalse(rig.registry.reportsEnding("k1", TaskState.Cancelled))
        assertFalse(rig.registry.reportsEnding("k1", TaskState.Running(2, "\u8fd8\u5728\u505a")))
        rig.registry.forget("p")
        assertFalse(rig.registry.reportsEnding("k1", TaskState.Succeeded("\u6674")))
    }

    // \u524d\u53f0\u8ddf\u7740\u7684\u90a3\u4ef6\u505c\u4e0b\u6765\u95ee\u7528\u6237\u3001\u9875\u9762\u4e0d\u5728:\u53ea\u6709\u4efb\u52a1\u81ea\u5df1\u90a3\u6761\u5e26\u56de\u590d\u6846\u7684\u901a\u77e5;\u524d\u53f0\u4e0d\u5199\u884c(\u804a\u5929\u9875\u6709\u95ee\u9898\u5361),\u4e5f\u4e0d\u53e6\u53d1\u3002
    @Test fun aDeskFollowedQuestionWritesNoLineAndNoSecondNotification() = runBlocking {
        val rig = Rig()
        val child = rig.dispatch("\u8ba2\u7968")
        val run = FakeRun(child, "k1", TaskState.Running(1, "\u6253\u5f00\u8d2d\u7968"))
        rig.runs.value = listOf(run)
        eventually("port binds the run") { rig.port.followedTaskOf("k1") == child }
        run.flow.value = TaskState.WaitingInput("\u8981\u51e0\u70b9\u7684\u8f66?")
        eventually("the desk sees the question") {
            rig.registry.desk("p").active.value.any { it.taskId == child && it.need?.prompt == "\u8981\u51e0\u70b9\u7684\u8f66?" }
        }
        assertTrue(rig.store.turns("p").none { it.status == DeskNotifier.STATUS })
        assertEquals(0, rig.deskNotices())
    }
}
