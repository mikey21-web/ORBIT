package com.orbit.assistant.chat

import com.orbit.assistant.core.agent.Turn
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import kotlin.coroutines.EmptyCoroutineContext

@OptIn(ExperimentalCoroutinesApi::class)
class ConversationDeleterTest {
    @get:Rule val tmp = TemporaryFolder()

    private val active = MutableStateFlow<List<String>>(emptyList())
    private val calls = mutableListOf<String>()
    /** \u5b9a\u65f6\u4efb\u52a1\u7f16\u53f7 → \u7ed1\u7740\u7684\u5bf9\u8bdd\u3002 */
    private val schedules = mutableMapOf("t1" to "a", "t2" to "a", "t3" to "b")
    private val workspaces = mutableSetOf("a", "b")

    private fun deleter(store: ConversationStore) = ConversationDeleter(
        store, active,
        cancelTasks = { calls += "cancel:$it" },
        schedulesOf = { id -> schedules.filterValues { it == id }.keys.sorted() },
        deleteWorkspace = { calls += "workspace:$it"; workspaces.remove(it) },
        stopWaitMs = 5_000,
        io = EmptyCoroutineContext,
    )

    private fun store(): ConversationStore = ConversationStore(tmp.newFolder()).also {
        it.append("a", Turn("\u67e5\u5929\u6c14", "\u6674", "succeeded"))
        it.setTitle("a", "\u5929\u6c14")
        it.append("b", Turn("\u8ba2\u7968", "\u597d\u4e86", "succeeded"))
    }

    @Test fun impactCountsRunningTaskAndSchedules() {
        val d = deleter(store())
        assertEquals(DeleteImpact(runningTask = false, schedules = 2), d.impact("a"))
        active.value = listOf("b")
        assertEquals(DeleteImpact(runningTask = true, schedules = 1), d.impact("b"))
        assertEquals(DeleteImpact(runningTask = false, schedules = 0), d.impact("c"))
    }

    /** \u6ca1\u6709\u4efb\u52a1\u5728\u8dd1:\u5220\u5b83\u7684\u5de5\u4f5c\u533a\u548c\u8bb0\u5f55,\u4fdd\u7559\u5b9a\u65f6\u4efb\u52a1;\u522b\u7684\u5bf9\u8bdd\u4e0d\u52a8;\u4e0d\u53bb\u505c\u4efb\u52a1\u3002 */
    @Test fun deletesRecordsAndWorkspaceButKeepsSchedules() = runTest {
        val store = store()
        store.setPinned("a", true, at = 1L)
        deleter(store).delete("a")
        assertEquals(listOf("workspace:a"), calls)
        assertEquals(mapOf("t1" to "a", "t2" to "a", "t3" to "b"), schedules)
        assertEquals(setOf("b"), workspaces)
        assertEquals(listOf("b"), store.list().map { it.id })
        assertEquals(null, store.title("a"))
        assertEquals(null, store.pinnedAt("a"))
    }

    /** \u6709\u4efb\u52a1\u5728\u8dd1:\u5148\u505c\u4efb\u52a1\u5e76\u7b49\u5b83\u6536\u5c3e(\u6536\u5c3e\u65f6\u5b58\u8fdb\u7684\u90a3\u4e00\u8f6e\u4e5f\u5220\u6389),\u7136\u540e\u624d\u5220\u6587\u4ef6\u3002 */
    @Test fun stopsTheRunningTaskAndWaitsForItToEnd() = runTest {
        val store = store()
        active.value = listOf("a", "b")
        val job = launch { deleter(store).delete("a") }
        runCurrent()
        assertEquals(listOf("cancel:a"), calls)
        assertTrue("a" in workspaces)
        // \u4efb\u52a1\u6536\u5c3e:\u5b58\u8fdb\u505c\u6b62\u7684\u90a3\u4e00\u8f6e,\u518d\u4ece\u8fdb\u884c\u4e2d\u62ff\u6389
        store.append("a", Turn("\u67e5\u5929\u6c14", "\u5df2\u505c\u6b62", "cancelled"))
        active.value = listOf("b")
        job.join()
        assertEquals("workspace:a", calls.last())
        assertEquals(listOf("b"), store.list().map { it.id })
        assertFalse("a" in workspaces)
    }

    /** \u4efb\u52a1\u8fdf\u8fdf\u4e0d\u6536\u5c3e:\u7b49\u5230\u4e0a\u9650\u7167\u6837\u5220\u3002 */
    @Test fun givesUpWaitingAfterTheLimit() = runTest {
        val store = store()
        active.value = listOf("a")
        val job = launch { deleter(store).delete("a") }
        advanceTimeBy(4_000)
        assertTrue("a" in workspaces)
        advanceTimeBy(2_000)
        job.join()
        assertEquals(emptyList<Turn>(), store.turns("a"))
        assertFalse("a" in workspaces)
    }

    /** \u4fdd\u7559\u4e0b\u6765\u7684\u8ba1\u5212\u4ee5\u540e\u89e6\u53d1\u65f6,\u5728\u539f\u7f16\u53f7\u4e0b\u53ea\u7559\u4e0b\u65b0\u7684\u7ed3\u679c,\u4e0d\u590d\u6d3b\u5df2\u5220\u9664\u7684\u5386\u53f2\u3002 */
    @Test fun futureScheduledResultStartsAFreshConversation() = runTest {
        val store = store()
        deleter(store).delete("a")
        store.append("a", Turn("\u6bcf\u5929\u67e5\u5929\u6c14", "\u4eca\u5929\u6674", "succeeded"))
        assertEquals(listOf("\u6bcf\u5929\u67e5\u5929\u6c14"), store.turns("a").map { it.userText })
        assertEquals(mapOf("t1" to "a", "t2" to "a", "t3" to "b"), schedules)
    }

    /** \u5de5\u4f5c\u533a\u5220\u4e0d\u6389(\u8bbe\u5907\u4e0d\u652f\u6301\u8fd0\u884c\u73af\u5883\u7b49)\u4e5f\u7167\u6837\u5220\u8bb0\u5f55\u3002 */
    @Test fun recordsAreDeletedEvenIfTheWorkspaceFails() = runTest {
        val store = store()
        ConversationDeleter(store, active, {}, { emptyList() }, { error("no sandbox") }, io = EmptyCoroutineContext).delete("a")
        assertEquals(listOf("b"), store.list().map { it.id })
    }

    @Test fun failedHistoryDeletionLeavesTheWorkspaceForRetry() = runTest {
        val dir = tmp.newFolder()
        val store = ConversationStore(dir)
        store.append("a", Turn("\u67e5\u5929\u6c14", "\u6674", "succeeded"))
        assertTrue(File(dir, "a.json.tmp").mkdir())

        assertTrue(runCatching { deleter(store).delete("a") }.exceptionOrNull() is IOException)
        assertTrue("a" in workspaces)
        assertTrue(calls.isEmpty())
    }

    @Test fun deletingProjectConversationDeletesHistoryButKeepsSharedWorkspace() = runTest {
        val store = store()
        store.setProject("a", "proj-shared")
        var removedImportFor: String? = null
        ConversationDeleter(
            store, active,
            cancelTasks = { calls += "cancel:$it" },
            schedulesOf = { emptyList() },
            deleteWorkspace = { calls += "workspace:$it"; workspaces.remove(it) },
            stopWaitMs = 5_000,
            io = EmptyCoroutineContext,
            onDeleted = { removedImportFor = it },
        ).delete("a")

        assertEquals(listOf("b"), store.list().map { it.id })
        assertNull(store.projectId("a"))
        assertTrue("\u9879\u76ee\u6210\u5458\u5220\u5bf9\u8bdd\u65f6\u4e0d\u80fd\u5220\u5171\u4eab\u5de5\u4f5c\u533a", "a" in workspaces)
        assertFalse(calls.any { it.startsWith("workspace:") })
        assertEquals("a", removedImportFor)
    }
}
