package com.orbit.assistant.proactive

import com.orbit.assistant.core.proactive.ContactPoolData
import com.orbit.assistant.core.proactive.ContactRelation
import com.orbit.assistant.core.proactive.ContactType
import com.orbit.assistant.core.proactive.ObservedContact
import com.orbit.assistant.settings.AesGcmKeyCipher
import java.io.File
import javax.crypto.KeyGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ContactPoolFileTest {
    @get:Rule val tmp = TemporaryFolder()

    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private fun file(k: javax.crypto.SecretKey = key) = ContactPoolFile(tmp.root, AesGcmKeyCipher { k }) { 1_761_200_000_000L }
    private val bin get() = File(tmp.root, "proactive/contacts.bin")

    private val data = ContactPoolData(
        contacts = listOf(
            ObservedContact(
                "bdeadbeef00000000", "com.chat", "\u738b\u5c0f\u660e", 1L, 2L,
                typeVotes = mapOf(ContactType.Person to listOf(20_000L)),
                relationVotes = mapOf(ContactRelation.Friend to listOf(20_000L, 20_001L), ContactRelation.Unknown to listOf(20_002L)),
                days = listOf(20_000L, 20_001L, 20_002L), topics = listOf("k1"), userRelation = ContactRelation.Classmate,
            ),
        ),
        blocked = listOf("b0123456789abcdef"),
    )

    @Test fun roundTripOwnFileAndNoPlaintext() {
        assertEquals(ContactPoolData(), file().load())
        file().save(data)
        assertEquals(data, file().load())
        assertEquals(ContactRelation.Classmate, file().load().contacts.single().relation)
        // \u548c\u8bdd\u9898\u6c60\u5404\u662f\u5404\u7684\u6587\u4ef6\u3001\u5404\u7528\u5404\u7684\u5bc6\u94a5
        assertFalse(File(tmp.root, "proactive/topics.bin").exists())
        assertNotEquals(TopicPoolFile.KEY_ALIAS, ContactPoolFile.KEY_ALIAS)
        val bytes = bin.readBytes()
        for (needle in listOf("\u738b\u5c0f\u660e", "com.chat", "classmate").map { it.toByteArray(Charsets.UTF_8) }) {
            assertFalse(bytes.indices.any { i -> i + needle.size <= bytes.size && needle.indices.all { bytes[i + it] == needle[it] } })
        }
    }

    @Test fun brokenFileIsSetAsideAndStartsEmpty() {
        file().save(data)
        val other = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        assertEquals(ContactPoolData(), file(other).load())
        assertFalse(bin.exists())
        assertEquals(1, File(tmp.root, "proactive").listFiles { f -> f.name.startsWith("contacts.bin.broken-") }.orEmpty().size)
        file().save(data)
        assertEquals(data, file().load())
    }

    // \u7528\u6237\u5220\u4e86\u4e1c\u897f\u65f6:\u53e6\u5b58\u7684\u65e7\u6587\u4ef6\u5220\u6389,\u73b0\u5728\u7684\u90a3\u4efd\u4e0d\u52a8
    @Test fun dropBrokenRemovesOnlyTheSetAsideCopies() {
        file().save(data)
        bin.writeBytes(byteArrayOf(1, 2, 3))
        file().load()
        file().save(data)
        val dir = File(tmp.root, "proactive")
        assertEquals(1, dir.listFiles { f -> f.name.startsWith("contacts.bin.broken-") }!!.size)
        file().dropBroken()
        assertEquals(listOf("contacts.bin"), dir.list()!!.toList())
        assertEquals(data, file().load())
        // \u6ca1\u6709\u53ef\u5220\u7684\u4e5f\u4e0d\u51fa\u9519
        file().dropBroken()
    }

    // \u300c\u6e05\u7a7a\u5168\u90e8\u300d:\u6587\u4ef6\u3001\u4e34\u65f6\u6587\u4ef6\u3001\u53e6\u5b58\u7684\u65e7\u6587\u4ef6\u90fd\u5220\u6389;\u76ee\u5f55\u8fd8\u6ca1\u6709\u65f6\u4e5f\u4e0d\u51fa\u9519
    @Test fun wipeRemovesEverything() {
        file().wipe()
        file().save(data)
        bin.writeBytes(byteArrayOf(1, 2, 3))
        file().load()
        file().save(data)
        val dir = File(tmp.root, "proactive")
        File(dir, "contacts.bin.tmp").writeBytes(byteArrayOf(9))
        file().wipe()
        assertEquals(emptyList<String>(), dir.list()!!.toList())
        assertEquals(ContactPoolData(), file().load())
    }
}
