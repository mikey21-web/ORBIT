package com.orbit.assistant.chat

import com.orbit.assistant.core.agent.Turn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

class AutoArchiveTest {
    @get:Rule val tmp = TemporaryFolder()

    private val day = 24L * 60 * 60 * 1000

    private fun summary(id: String, updatedAt: Long, pinnedAt: Long? = null, archivedAt: Long? = null, restoredAt: Long? = null) =
        ConversationSummary(id, id, updatedAt, pinnedAt = pinnedAt, archivedAt = archivedAt, restoredAt = restoredAt)

    /** \u53ea\u6311\u6ca1\u5f52\u6863\u3001\u6ca1\u7f6e\u9876\u3001\u6700\u540e\u6539\u52a8\u65e9\u4e8e\u5206\u754c\u7ebf\u7684;\u5728\u8dd1\u7684\u548c\u5f53\u524d\u5728\u770b\u7684\u7559\u7740\u3002 */
    @Test fun candidatesOnlyTakeOldUnpinnedChats() {
        val now = 1_000_000_000_000L
        val cutoff = AutoArchive.cutoff(30, now)
        val all = listOf(
            summary("old", cutoff - 1),
            summary("edge", cutoff),
            summary("fresh", cutoff + 1),
            summary("pinned", cutoff - 5, pinnedAt = 1L),
            summary("archived", cutoff - 5, archivedAt = 2L),
            summary("running", cutoff - 5),
            summary("current", cutoff - 5),
        )
        assertEquals(listOf("old"), AutoArchive.candidates(all, cutoff, setOf("running", "current")))
    }

    /** \u624b\u52a8\u6062\u590d\u7684\u5bf9\u8bdd\u6709 N \u5929\u5bbd\u9650:\u521a\u6062\u590d\u7684\u4e0d\u6536,\u5bbd\u9650\u671f\u8fc7\u4e86\u624d\u53ef\u80fd\u518d\u6536\u8d70\u3002 */
    @Test fun candidatesGiveRestoredChatsAGracePeriod() {
        val now = 1_000_000_000_000L
        val cutoff = AutoArchive.cutoff(30, now)
        val all = listOf(
            summary("restored-now", cutoff - 40 * day, restoredAt = now - day),
            summary("restored-long-ago", cutoff - 40 * day, restoredAt = cutoff - 1),
        )
        assertEquals(listOf("restored-long-ago"), AutoArchive.candidates(all, cutoff))
    }

    /** \u6309\u8bbe\u7f6e\u628a\u8001\u5bf9\u8bdd\u771f\u7684\u5f52\u6863;\u65b0\u5bf9\u8bdd\u3001\u7f6e\u9876\u7684\u3001\u5728\u8dd1\u7684\u548c\u5f53\u524d\u5728\u770b\u7684\u90fd\u4e0d\u52a8\u3002 */
    @Test fun runArchivesOldChatsAndSkipsTheKeptOnes() {
        val dir = tmp.newFolder()
        val store = ConversationStore(dir)
        val now = System.currentTimeMillis()
        listOf("old", "fresh", "running", "pinned", "current").forEach {
            store.append(it, Turn("\u7b2c $it \u4e2a", "\u597d", "succeeded", atMs = if (it == "fresh") now else now - 40 * day))
        }
        store.setPinned("pinned", pinned = true)
        val old = now - 40 * day
        listOf("old", "running", "pinned", "current").forEach { File(dir, "$it.json").setLastModified(old) }

        assertEquals(
            1,
            AutoArchive.run(store, days = 30, running = listOf("running"), currentId = "current", now = now),
        )
        assertEquals(now, store.archivedAt("old"))
        assertNull(store.archivedAt("fresh"))
        assertNull(store.archivedAt("running"))
        assertNull(store.archivedAt("pinned"))
        assertNull(store.archivedAt("current"))
        // \u5df2\u7ecf\u5f52\u6863\u7684\u4e0d\u4f1a\u91cd\u590d\u5f52\u6863
        assertEquals(0, AutoArchive.run(store, days = 30, running = listOf("running"), currentId = "current", now = now + day))
    }

    /** \u4ece\u5f52\u6863\u91cc\u624b\u52a8\u6062\u590d\u7684\u8001\u5bf9\u8bdd,\u4e0b\u6b21\u81ea\u52a8\u5f52\u6863\u4e0d\u4f1a\u9a6c\u4e0a\u53c8\u6536\u8d70\u3002 */
    @Test fun runLeavesAJustRestoredChatAlone() {
        val dir = tmp.newFolder()
        val store = ConversationStore(dir)
        val now = System.currentTimeMillis()
        store.append("a", Turn("\u65e7\u5bf9\u8bdd", "\u597d", "succeeded", atMs = now - 40 * day))
        File(dir, "a.json").setLastModified(now - 40 * day)
        store.setArchived("a", true, at = now - 2 * day)
        assertTrue(store.setArchived("a", false, at = now))

        assertEquals(0, AutoArchive.run(store, days = 30, now = now))
        assertNull(store.archivedAt("a"))
    }

    @Test fun staleCandidatesDoNotArchiveRestoredOrUpdatedChats() {
        val dir = tmp.newFolder()
        val store = ConversationStore(dir)
        val now = System.currentTimeMillis()
        listOf("restored", "updated", "backdated", "pinned", "current", "deleted", "old").forEach {
            store.append(it, Turn("\u65e7\u6d88\u606f", "\u597d", "succeeded", atMs = now - 40 * day))
            assertTrue(File(dir, "$it.json").setLastModified(now - 40 * day))
        }
        val cutoff = AutoArchive.cutoff(30, now)
        val candidates = store.autoArchiveCandidates()
        assertEquals(7, candidates.size)

        store.setArchived("restored", true, at = now - day)
        store.setArchived("restored", false, at = now)
        store.append("updated", Turn("\u65b0\u6d88\u606f", "\u597d", "succeeded"))
        store.append("backdated", Turn("\u8865\u5b58\u7684\u6d88\u606f", "\u597d", "succeeded", atMs = now - 40 * day))
        store.setPinned("pinned", true)
        store.setCurrent(CurrentChat.Open("current"))
        store.delete("deleted")

        assertEquals(1, candidates.count { store.archiveIfStillEligible(it, cutoff, at = now) })
        assertNull(store.archivedAt("restored"))
        assertNull(store.archivedAt("updated"))
        assertNull(store.archivedAt("backdated"))
        assertNull(store.archivedAt("pinned"))
        assertNull(store.archivedAt("current"))
        assertNull(store.archivedAt("deleted"))
        assertEquals(now, store.archivedAt("old"))
    }

    /** \u626b\u63cf\u5df2\u8bfb\u53d6\u8fd0\u884c\u5217\u8868\u540e\u65e7\u5bf9\u8bdd\u624d\u5f00\u59cb\u4efb\u52a1\uff1a\u9010\u6761\u5f52\u6863\u524d\u91cd\u67e5\uff0c\u4e0d\u80fd\u62ff\u65e7\u5feb\u7167\u628a\u5b83\u6536\u8d70\u3002 */
    @Test fun taskStartingAfterRunningSnapshotIsRecheckedBeforeArchiving() {
        val dir = tmp.newFolder()
        val now = System.currentTimeMillis()
        val store = ConversationStore(dir)
        store.append("old", Turn("\u65e7\u6d88\u606f", "\u597d", "succeeded", atMs = now - 40 * day))
        val active = mutableListOf<String>()
        val runningSnapshot = active.toList()
        active.add("old") // \u6a21\u62df\u4efb\u52a1\u5728\u5feb\u7167\u4e4b\u540e\u5f00\u59cb\uff0c\u5e76\u5c1a\u672a\u8ffd\u52a0\u7ed3\u679c\u3002

        assertEquals(0, AutoArchive.run(
            store, days = 30, running = runningSnapshot, now = now,
            isRunning = { it in active },
        ))
        assertNull(store.archivedAt("old"))

        active.clear()
        assertEquals(1, AutoArchive.run(
            store, days = 30, running = runningSnapshot, now = now,
            isRunning = { it in active },
        ))
        assertEquals(now, store.archivedAt("old"))
    }

    @Test fun appendDoesNotWaitForArchiveReadAndInvalidatesCandidate() {
        val dir = tmp.newFolder()
        val now = System.currentTimeMillis()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val blockRead = AtomicBoolean(false)
        val failure = AtomicReference<Throwable>()
        val store = ConversationStore(dir, readConversation = { file ->
            if (blockRead.compareAndSet(true, false)) {
                entered.countDown()
                check(release.await(10, TimeUnit.SECONDS))
            }
            file.readText()
        })
        store.append("old", Turn("\u65e7\u6d88\u606f", "\u597d", "succeeded", atMs = now - 40 * day))
        blockRead.set(true)
        val archive = Thread { runCatching { AutoArchive.run(store, 30, now = now) }.onFailure(failure::set) }
        val append = Thread { runCatching { store.append("old", Turn("\u65b0\u6d88\u606f", "\u597d", "succeeded")) }.onFailure(failure::set) }
        archive.start()
        try {
            assertTrue(entered.await(10, TimeUnit.SECONDS))
            append.start()
            append.join(5_000)
            assertTrue("append should finish while archive read is blocked", !append.isAlive)
        } finally {
            release.countDown()
            archive.join(10_000)
            if (append.isAlive) append.join(10_000)
        }
        assertNull(failure.get())
        assertTrue(!archive.isAlive && !append.isAlive)
        assertNull(store.archivedAt("old"))
        assertEquals(2, store.turns("old").size)
    }

    @Test fun unchangedConversationsReuseMessageTimeAndWritesInvalidateIt() {
        val dir = tmp.newFolder()
        val now = System.currentTimeMillis()
        var reads = 0
        val store = ConversationStore(dir, readConversation = { file -> reads++; file.readText() })
        store.append("fresh", Turn("\u65b0\u6d88\u606f", "\u597d", "succeeded", runId = "run", atMs = now))

        assertEquals(0, AutoArchive.run(store, 30, now = now))
        assertEquals(1, reads)
        assertEquals(0, AutoArchive.run(store, 30, now = now))
        assertEquals(1, reads)

        store.updateTurn("fresh", "run") { it.copy(atMs = now - 40 * day) }
        val afterUpdate = reads
        assertEquals(1, AutoArchive.run(store, 30, now = now))
        assertEquals(afterUpdate + 1, reads)
        assertEquals(now, store.archivedAt("fresh"))
    }

    @Test fun changedLegacyFileTimeInvalidatesCachedFallback() {
        val dir = tmp.newFolder()
        val now = System.currentTimeMillis()
        val store = ConversationStore(dir)
        store.append("legacy", Turn("\u65e7\u683c\u5f0f", "\u597d", "succeeded", atMs = now))
        val legacy = File(dir, "legacy.json")
        legacy.writeText(legacy.readText().replace(Regex(",\\\"atMs\\\":\\d+"), ""))
        assertTrue(legacy.setLastModified(now))
        assertEquals(0, AutoArchive.run(store, 30, now = now))
        assertTrue(legacy.setLastModified(now - 40 * day))
        assertEquals(1, AutoArchive.run(store, 30, now = now))
    }

    @Test fun messageTimeSurvivesUpdatesAndBranchesWhileLegacyFallsBackToFileTime() {
        val dir = tmp.newFolder()
        val now = System.currentTimeMillis()
        val store = ConversationStore(dir)
        store.append("old", Turn("\u65e7\u6d88\u606f", "\u597d", "succeeded", runId = "run", atMs = now - 40 * day))
        store.updateTurn("old", "run") { it.copy(outcome = "\u540e\u53f0\u8865\u5199") }
        assertTrue(store.branch("old", "branch", 0))
        store.append("legacy", Turn("\u65e7\u683c\u5f0f", "\u597d", "succeeded", atMs = now - 40 * day))
        val legacy = File(dir, "legacy.json")
        legacy.writeText(legacy.readText().replace(Regex(",\\\"atMs\\\":\\d+"), ""))
        assertTrue(legacy.setLastModified(now - 40 * day))
        store.append("fresh", Turn("\u65b0\u6d88\u606f", "\u597d", "succeeded", atMs = now))

        assertEquals(3, AutoArchive.run(store, days = 30, now = now))
        listOf("old", "branch", "legacy").forEach { assertEquals(now, store.archivedAt(it)) }
        assertNull(store.archivedAt("fresh"))
    }

    /** \u5173\u7740(0 \u5929)\u65f6\u4e00\u6b21\u90fd\u4e0d\u8dd1\u3002 */
    @Test fun runDoesNothingWhenOff() {
        val dir = tmp.newFolder()
        val store = ConversationStore(dir)
        store.append("old", Turn("\u5f88\u4e45\u4ee5\u524d", "\u597d", "succeeded"))
        File(dir, "old.json").setLastModified(System.currentTimeMillis() - 400 * day)

        assertEquals(0, AutoArchive.run(store, days = 0))
        assertNull(store.archivedAt("old"))
        assertNotNull(ConversationStore(dir).list().singleOrNull { it.id == "old" })
    }
}
