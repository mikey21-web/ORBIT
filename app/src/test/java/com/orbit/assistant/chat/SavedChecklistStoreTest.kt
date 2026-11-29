package com.orbit.assistant.chat

import com.orbit.assistant.settings.AesGcmKeyCipher
import com.orbit.assistant.settings.KeyCipher
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import javax.crypto.KeyGenerator

class SavedChecklistStoreTest {
    @get:Rule val tmp = TemporaryFolder()
    private val file get() = File(tmp.root, "lists.bin")
    private val cipher = AesGcmKeyCipher { key }
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private fun store(c: KeyCipher = cipher) = SavedChecklistStore(file, c) { 1000L }

    @Test fun encryptedRevisionsAndSourcesSurviveReloadAndDeletion() {
        val store = store()
        val source = ChecklistSource("chat", "answer-1", "\u6570\u91cf\uff1a20\n\u4ea4\u671f\uff1a\u5f85\u786e\u8ba4")
        assertNull(store.save("id", 0, "\u91c7\u8d2d\u9700\u6c42", source.text, source))
        assertNull(store.save("id", 1, "\u91c7\u8d2d\u9700\u6c42", "\u6570\u91cf\uff1a30\n\u4ea4\u671f\uff1a\u5468\u4e94"))
        val reopened = store()
        assertTrue(reopened.load())
        assertEquals(store.items.value, reopened.items.value)
        val item = reopened.items.value.single()
        assertEquals(source, item.revisions[1].source)
        assertEquals(2, item.current.version)
        assertNull(item.current.source)
        assertFalse(file.readBytes().toString(Charsets.UTF_8).contains("\u91c7\u8d2d\u9700\u6c42"))
        assertNull(reopened.delete("id", 2))
        assertTrue(store().also { assertTrue(it.load()) }.items.value.isEmpty())
    }

    @Test fun failedEncryptionLeavesMemoryAndDiskUntouchedThenCanRetry() {
        var fail = false
        val storage = store(object : KeyCipher {
            override fun encrypt(plain: ByteArray) = if (fail) error("unavailable") else cipher.encrypt(plain)
            override fun decrypt(data: ByteArray) = cipher.decrypt(data)
        })
        assertNull(storage.save("id", 0, "\u539f\u6e05\u5355", "\u539f\u5185\u5bb9"))
        val before = file.readBytes()
        fail = true
        assertEquals(ChecklistError.SaveFailed, storage.save("id", 1, "\u66f4\u65b0", "\u65b0\u5185\u5bb9"))
        assertEquals(ChecklistError.SaveFailed, storage.delete("id", 1))
        assertArrayEquals(before, file.readBytes())
        assertEquals("\u539f\u5185\u5bb9", storage.items.value.single().current.body)
        fail = false
        assertNull(storage.save("id", 1, "\u66f4\u65b0", "\u65b0\u5185\u5bb9"))
        assertEquals(2, storage.items.value.single().current.version)
    }

    @Test fun corruptStorageCannotBeOverwrittenAndCanBeReadAfterRecovery() {
        assertNull(store().save("id", 0, "\u539f\u6e05\u5355", "\u539f\u5185\u5bb9"))
        val good = file.readBytes()
        file.writeBytes(byteArrayOf(1, 2, 3))
        val store = store()
        assertFalse(store.load())
        assertEquals(ChecklistError.ReadFailed, store.save("new", 0, "\u65b0\u6e05\u5355", "\u65b0\u5185\u5bb9"))
        assertArrayEquals(byteArrayOf(1, 2, 3), file.readBytes())
        file.writeBytes(good)
        assertTrue(store.load())
        assertEquals("\u539f\u6e05\u5355", store.items.value.single().current.title)
    }

    @Test fun staleEditorsAndDeletesCannotOverwriteNewerRevisions() {
        val store = store()
        assertNull(store.save("id", 0, "\u6e05\u5355", "\u7b2c\u4e00\u7248"))
        assertNull(store.save("id", 1, "\u6e05\u5355", "\u7b2c\u4e8c\u7248"))
        assertEquals(ChecklistError.Changed, store.save("id", 1, "\u8fc7\u671f\u7f16\u8f91", "\u65e7\u5185\u5bb9"))
        assertEquals(ChecklistError.Changed, store.delete("id", 1))
        assertEquals(ChecklistError.Changed, store.save("id", 0, "\u91cd\u540dID", "\u65e7\u5185\u5bb9"))
        assertEquals("\u7b2c\u4e8c\u7248", store.items.value.single().current.body)
        assertNull(store.delete("id", 2))
        assertEquals(ChecklistError.Missing, store.save("id", 2, "\u5220\u9664\u540e", "\u65e7\u5185\u5bb9"))
    }

    @Test fun boundsAndHistoryLimitKeepTheNewestVersions() {
        val store = store()
        assertEquals(ChecklistError.Blank, store.save("id", 0, " ", "\u5185\u5bb9"))
        assertEquals(ChecklistError.TooLong, store.save("id", 0, "\u6807\u9898", "\u5b57".repeat(SavedChecklistStore.CONTENT_MAX + 1)))
        repeat(12) { assertNull(store.save("id", it, "\u6e05\u5355", "\u7b2c${it + 1}\u7248")) }
        assertEquals((12 downTo 3).toList(), store.items.value.single().revisions.map { it.version })
        assertNull(store.save("id", 12, "\u6e05\u5355", "\u7b2c12\u7248"))
        assertEquals(12, store.items.value.single().current.version)
        repeat(SavedChecklistStore.MAX_LISTS - 1) { assertNull(store.save("other-$it", 0, "\u5176\u4ed6", "\u5185\u5bb9")) }
        assertEquals(ChecklistError.Full, store.save("extra", 0, "\u5176\u4ed6", "\u5185\u5bb9"))
    }

    @Test fun lineChangesPreserveDuplicatesAndDistinguishReordering() {
        assertEquals(ChecklistChanges(listOf("\u6570\u91cf\uff1a30"), listOf("\u6570\u91cf\uff1a20"), false),
            checklistChanges("\u6570\u91cf\uff1a20\n\u4ea4\u671f\uff1a\u5f85\u786e\u8ba4", "\u6570\u91cf\uff1a30\n\u4ea4\u671f\uff1a\u5f85\u786e\u8ba4"))
        assertEquals(listOf("\u76f8\u540c"), checklistChanges("\u76f8\u540c\n\u76f8\u540c", "\u76f8\u540c").removed)
        assertTrue(checklistChanges("A\nB", "B\nA").reordered)
        assertEquals(ChecklistChanges(emptyList(), emptyList(), false), checklistChanges("A", "A"))
    }
}
