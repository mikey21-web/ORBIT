package com.orbit.assistant.proactive

import com.orbit.assistant.core.proactive.DigestData
import com.orbit.assistant.core.proactive.DigestNote
import com.orbit.assistant.settings.AesGcmKeyCipher
import java.io.File
import javax.crypto.KeyGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DigestFileTest {
    @get:Rule val tmp = TemporaryFolder()

    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private fun file(k: javax.crypto.SecretKey = key) = DigestFile(tmp.root, AesGcmKeyCipher { k })
    private val dir get() = File(tmp.root, "proactive")
    private val data = DigestData(notes = listOf(DigestNote("d1", "com.chat", 20_000, 1, 2, 2, "\u5bb6\u957f\u7fa4", "\u738b\u8001\u5e08\u901a\u77e5\u660e\u5929\u5f00\u5bb6\u957f\u4f1a")))

    @Test fun roundTripAndNoPlaintext() {
        assertEquals(DigestData(), file().load())
        file().save(data)
        assertEquals(data, file().load())
        val bytes = File(dir, "digest.bin").readBytes()
        for (needle in listOf("\u5bb6\u957f\u7fa4", "\u738b\u8001\u5e08\u901a\u77e5\u660e\u5929\u5f00\u5bb6\u957f\u4f1a", "com.chat").map { it.toByteArray(Charsets.UTF_8) }) {
            assertFalse(bytes.indices.any { i -> i + needle.size <= bytes.size && needle.indices.all { bytes[i + it] == needle[it] } })
        }
    }

    // \u89e3\u4e0d\u5f00\u6216\u574f\u4e86\u7684\u6587\u4ef6\u76f4\u63a5\u5220\u6389(\u4e0d\u6539\u540d\u53e6\u5b58);\u4e4b\u540e\u7167\u5e38\u5b58\u53d6;\u6574\u4efd\u5220\u6389\u5728\u4ec0\u4e48\u90fd\u6ca1\u6709\u65f6\u4e5f\u4e0d\u51fa\u9519
    @Test fun brokenFileIsDeletedAndWipeIsSafe() {
        file().wipe()
        file().save(data)
        val other = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        assertEquals(DigestData(), file(other).load())
        assertEquals(emptyList<String>(), dir.list()!!.toList())
        file().save(data)
        file().wipe()
        assertEquals(emptyList<String>(), dir.list()!!.toList())
    }
}
