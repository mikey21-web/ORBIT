package com.orbit.assistant.memory

import com.orbit.assistant.core.learn.memory.TaskMemory
import com.orbit.assistant.core.learn.memory.TaskMemoryStep
import com.orbit.assistant.settings.AesGcmKeyCipher
import com.orbit.assistant.settings.KeyCipher
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import javax.crypto.KeyGenerator

class TaskMemoryFileTest {
    @get:Rule val tmp = TemporaryFolder()

    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val now = 1_761_200_000_000L
    private fun file(k: javax.crypto.SecretKey = key) = TaskMemoryFile(tmp.root, AesGcmKeyCipher { k }) { now }
    private val bin get() = File(tmp.root, "task_memory/task_memory.bin")
    private fun memDir() = File(tmp.root, "task_memory")

    private val items = listOf(
        TaskMemory("a", "\u5e2e\u5988\u5988\u4e70\u836f", "\u5df2\u4e0b\u5355", listOf("com.taobao"), listOf("example.com"), 1L, listOf(TaskMemoryStep(2L, "\u6253\u5f00", "\u836f\u623f\u9996\u9875"))),
        TaskMemory("b", "\u8ba2\u9152\u5e97", "\u6ca1\u529e\u6210", emptyList(), emptyList(), 3L, emptyList()),
    )

    private fun brokenFiles() = memDir().listFiles { f -> f.name.startsWith("task_memory.bin.broken-") }.orEmpty().toList()

    @Test fun roundTrip() {
        assertEquals(emptyList<TaskMemory>(), file().load()) // \u6ca1\u6709\u6587\u4ef6 = \u7a7a,\u4e0d\u7b97\u574f
        file().save(items)
        assertEquals(items, file().load())
    }

    @Test fun fileHasNoPlaintext() {
        file().save(items)
        val bytes = bin.readBytes()
        val needle = "\u4e70\u836f".toByteArray(Charsets.UTF_8)
        assertFalse(bytes.indices.any { i -> i + needle.size <= bytes.size && needle.indices.all { bytes[i + it] == needle[it] } })
    }

    @Test fun undecryptableMovedAsideNotOverwritten() {
        file().save(items)
        val original = bin.readBytes()
        val other = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val f = file(other)
        assertEquals(emptyList<TaskMemory>(), f.load())
        val broken = brokenFiles().single()
        val stamp = java.text.SimpleDateFormat("yyyyMMddHHmmss", java.util.Locale.US).format(now)
        assertEquals("task_memory.bin.broken-$stamp", broken.name)
        assertArrayEquals(original, broken.readBytes())
        assertFalse(bin.exists())
        // \u4e4b\u540e\u7684\u5199\u5165\u4e0d\u78b0\u53e6\u5b58\u7684\u6587\u4ef6
        f.save(items.take(1))
        assertArrayEquals(original, broken.readBytes())
        assertEquals(items.take(1), file(other).load())
    }

    @Test fun transientKeystoreErrorRethrownFileKept() {
        file().save(items)
        val original = bin.readBytes()
        val busy = object : KeyCipher {
            override fun encrypt(plain: ByteArray) = throw java.security.KeyStoreException("busy")
            override fun decrypt(data: ByteArray) = throw java.security.KeyStoreException("busy")
        }
        val f = TaskMemoryFile(tmp.root, busy) { now }
        assertTrue(runCatching { f.load() }.exceptionOrNull() is java.security.KeyStoreException)
        assertTrue(brokenFiles().isEmpty())
        assertArrayEquals(original, bin.readBytes())
        assertEquals(items, file().load())
    }

    @Test fun wipeRemovesFiles() {
        file().save(items)
        file(KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()).load() // \u4ea7\u751f\u4e00\u4efd\u53e6\u5b58
        file().save(items)
        val f = file()
        f.wipe()
        assertTrue(memDir().list().orEmpty().isEmpty())
        assertEquals(emptyList<TaskMemory>(), file().load())
    }
}
