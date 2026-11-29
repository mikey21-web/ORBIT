package com.orbit.assistant.cap.sandbox

import com.orbit.assistant.core.workspace.FdStat
import com.orbit.assistant.core.workspace.FdSys
import com.orbit.assistant.core.workspace.NioFdSys
import com.orbit.assistant.core.workspace.OpenFd
import com.orbit.assistant.core.workspace.SandboxTree
import com.orbit.assistant.core.workspace.WorkspaceFileGate
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SandboxUsageConcurrencyTest {
    private val tmp = Files.createTempDirectory("usage-concurrency").toFile()
    private val active = CopyOnWriteArrayList<String>()
    private val attempts = CopyOnWriteArrayList<String>()
    private var onDelete: (String) -> Unit = {}
    // Record entry into the real file gate; pretend the entry has already disappeared.
    private val gate = WorkspaceFileGate(object : FdSys by NioFdSys {
        override fun lstat(dir: OpenFd, name: String): FdStat? {
            attempts += name
            onDelete(name)
            return null
        }
    })
    private val dirs = SandboxDirs(File(tmp, "sandbox"), File(tmp, "cache"), File(tmp, "lib"), gate, SandboxTree())
    private val reader = SandboxUsageReader(dirs, { emptyList() }, { active })

    private fun workspace(id: String) = dirs.workspace(WorkspaceKey.Conversation(id)).apply { mkdirs() }

    @Test(timeout = 10_000) fun singleClearRechecksBusyAfterWaitingForTheTree() = runBlocking {
        val a = workspace("a")
        val locked = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val holder = launch { dirs.tree.exclusive { locked.complete(Unit); release.await() } }
        locked.await()
        val clearing = async(start = CoroutineStart.UNDISPATCHED) { reader.clear(a.name) }
        assertFalse(clearing.isCompleted)
        active += "a"
        release.complete(Unit)
        holder.join()
        assertFalse("A task started while cleanup was waiting", clearing.await())
        assertTrue(attempts.isEmpty())
    }

    @Test(timeout = 10_000) fun bulkClearRechecksBusyAfterWaitingForTheTree() = runBlocking {
        val a = workspace("a")
        val locked = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val holder = launch { dirs.tree.exclusive { locked.complete(Unit); release.await() } }
        locked.await()
        val clearing = async(start = CoroutineStart.UNDISPATCHED) { reader.clearAll() }
        assertFalse(clearing.isCompleted)
        active += "a"
        release.complete(Unit)
        holder.join()
        assertEquals(1, clearing.await())
        assertFalse(attempts.contains(a.name))
    }

    @Test(timeout = 10_000) fun cleanupWaitsForACommandHoldingASharedPermit() = runBlocking {
        val a = workspace("a")
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val command = launch { dirs.tree.shared { entered.complete(Unit); release.await() } }
        entered.await()
        val clearing = async(start = CoroutineStart.UNDISPATCHED) { reader.clear(a.name) }
        active += "a"
        release.complete(Unit)
        command.join()
        assertFalse(clearing.await())
        assertTrue(attempts.isEmpty())
    }

    @Test(timeout = 10_000) fun bulkClearRechecksEachWorkspaceBeforeDeletingIt() = runBlocking {
        workspace("a")
        workspace("b")
        val names = dirs.work.listFiles()!!.map { it.name }
        val second = names[1]
        onDelete = { if (it == names[0]) active += second.removePrefix("c-") }
        assertEquals(1, reader.clearAll())
        assertEquals(listOf(names[0]), attempts.toList())
    }

    @Test(timeout = 10_000) fun singleClearBlocksNewWorkspaceWrites() = runBlocking {
        verifyWritesWaitForCleanup { reader.clear(it.name) }
    }

    @Test(timeout = 10_000) fun bulkClearBlocksNewWorkspaceWrites() = runBlocking {
        verifyWritesWaitForCleanup { reader.clearAll() == 0 }
    }

    // \u5220\u5bf9\u8bdd\u65f6\u5220\u5de5\u4f5c\u533a\u8d70\u540c\u4e00\u6761\u72ec\u5360\u7684\u8def
    @Test(timeout = 10_000) fun conversationDeleteBlocksNewWorkspaceWrites() = runBlocking {
        verifyWritesWaitForCleanup { dirs.deleteWorkspace(WorkspaceKey.Conversation("a")); true }
    }

    // \u5220\u4e00\u4e2a\u6ca1\u5f80\u5de5\u4f5c\u533a\u5199\u8fc7\u4e1c\u897f\u7684\u5bf9\u8bdd(\u6ca1\u6709\u5de5\u4f5c\u533a):\u6ca1\u4e1c\u897f\u53ef\u5220,\u4e0d\u62ff\u72ec\u5360\u8bb8\u53ef,\u4e5f\u5c31\u4e0d\u6536\u56de\u522b\u7684\u5bf9\u8bdd\u5f00\u7740\u7684\u7ec8\u7aef\u3001stdio MCP server \u62ff\u7740\u7684\u79df\u7ea6
    @Test(timeout = 10_000) fun deletingAConversationWithoutAWorkspaceKeepsOtherLeases() = runBlocking {
        workspace("b")
        var revoked = false
        val lease = dirs.tree.lease(onRevoke = { revoked = true })
        try {
            dirs.deleteWorkspace(WorkspaceKey.Conversation("a"))
            assertFalse("No workspace to delete, nothing to revoke", revoked)
            assertTrue(attempts.isEmpty())
            dirs.deleteWorkspace(WorkspaceKey.Conversation("b"))
            assertTrue(revoked)
            assertEquals(listOf(dirs.workspace(WorkspaceKey.Conversation("b")).name), attempts.toList())
        } finally {
            lease.close()
        }
    }

    @Test(timeout = 10_000) fun conversationDeleteWaitsForACommandHoldingASharedPermit() = runBlocking {
        val a = workspace("a")
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val command = launch { dirs.tree.shared { entered.complete(Unit); release.await() } }
        entered.await()
        val deleting = async(start = CoroutineStart.UNDISPATCHED) { dirs.deleteWorkspace(WorkspaceKey.Conversation("a")) }
        assertFalse(deleting.isCompleted)
        assertTrue("Deletion must not start while a command still writes", attempts.isEmpty())
        release.complete(Unit)
        command.join()
        deleting.await()
        assertEquals(listOf(a.name), attempts.toList())
    }

    private suspend fun verifyWritesWaitForCleanup(clean: suspend (File) -> Boolean) = coroutineScope {
        val a = workspace("a")
        val deleting = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        onDelete = {
            deleting.complete(Unit)
            // Model a slow synchronous file operation on the IO dispatcher.
            runBlocking { release.await() }
        }
        val clearing = async { clean(a) }
        deleting.await()
        val writer = async(start = CoroutineStart.UNDISPATCHED) { dirs.tree.shared { true } }
        try {
            assertFalse("New commands and imports must wait until deletion finishes", writer.isCompleted)
        } finally {
            release.complete(Unit)
        }
        assertTrue(clearing.await())
        assertTrue(writer.await())
    }
}
