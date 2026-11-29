package com.orbit.assistant.proactive

import com.orbit.assistant.core.proactive.NoticeEntry
import com.orbit.assistant.core.proactive.NoticeJournalData
import com.orbit.assistant.settings.AesGcmKeyCipher
import com.orbit.assistant.settings.KeyCipher
import java.io.File
import javax.crypto.KeyGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NoticeJournalFileTest {
    @get:Rule val tmp = TemporaryFolder()

    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private fun file(k: javax.crypto.SecretKey = key) = NoticeJournalFile(tmp.root, AesGcmKeyCipher { k })
    private val dir get() = File(tmp.root, "proactive")
    private val bin get() = File(dir, "journal.bin")

    private val data = NoticeJournalData(sinceMs = 5, entries = listOf(
        NoticeEntry("com.chat", 10, "\u5bb6\u957f\u7fa4", "\u738b\u8001\u5e08", "\u660e\u5929\u4e0b\u5348\u4e09\u70b9\u5f00\u4f1a", keyId = "ab12", sig = 7),
        NoticeEntry("com.bank", 11, "\u5230\u8d26\u901a\u77e5", null, "\u4f60\u6709\u4e00\u7b14\u65b0\u7684\u6536\u6b3e", keyId = "cd34", sig = 9, styled = false),
    ))

    @Test fun roundTripAndNoPlaintext() {
        assertNull(file().load())
        file().save(data)
        assertEquals(data, file().load())
        val bytes = bin.readBytes()
        for (needle in listOf("\u5bb6\u957f\u7fa4", "\u738b\u8001\u5e08", "\u660e\u5929\u4e0b\u5348\u4e09\u70b9\u5f00\u4f1a", "com.chat").map { it.toByteArray(Charsets.UTF_8) }) {
            assertFalse(bytes.indices.any { i -> i + needle.size <= bytes.size && needle.indices.all { bytes[i + it] == needle[it] } })
        }
    }

    // \u89e3\u4e0d\u5f00\u3001\u5185\u5bb9\u574f\u4e86\u7684\u6587\u4ef6\u76f4\u63a5\u5220\u6389,\u4e0d\u6539\u540d\u53e6\u5b58:\u539f\u6587\u4e0d\u7559\u4e00\u4efd\u770b\u4e0d\u89c1\u3001\u5220\u4e0d\u6389\u7684\u526f\u672c
    @Test fun brokenFileIsDeletedNotSetAside() {
        file().save(data)
        val other = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        assertNull(file(other).load())
        assertEquals(emptyList<String>(), dir.list()!!.toList())
        bin.writeBytes(byteArrayOf(1, 2, 3))
        assertNull(file().load())
        assertEquals(emptyList<String>(), dir.list()!!.toList())
        // \u4e4b\u540e\u7167\u5e38\u5b58\u53d6
        file().save(data)
        assertEquals(data, file().load())
    }

    // \u5bc6\u94a5\u5e93\u4e00\u65f6\u4e0d\u53ef\u7528\u4e0d\u662f\u574f\u6587\u4ef6:\u7167\u5e38\u629b\u51fa,\u6587\u4ef6\u4e0d\u52a8
    @Test fun keystoreTroubleLeavesTheFileAlone() {
        file().save(data)
        val busy = object : KeyCipher {
            override fun encrypt(plain: ByteArray) = throw java.security.KeyStoreException("busy")
            override fun decrypt(data: ByteArray): ByteArray = throw java.security.KeyStoreException("busy")
        }
        try {
            NoticeJournalFile(tmp.root, busy).load()
            fail()
        } catch (e: java.security.KeyStoreException) {}
        assertTrue(bin.exists())
        assertEquals(data, file().load())
    }

    @Test fun wipeRemovesTheFileAndItsTempAndIsSafeWhenNothingIsThere() {
        file().wipe()
        file().save(data)
        File(dir, "journal.bin.tmp").writeBytes(byteArrayOf(9))
        file().wipe()
        assertEquals(emptyList<String>(), dir.list()!!.toList())
        assertNull(file().load())
    }
}
