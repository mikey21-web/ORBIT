package com.orbit.assistant.proactive

import com.orbit.assistant.core.proactive.ObservedTopic
import com.orbit.assistant.core.proactive.TopicKind
import com.orbit.assistant.core.proactive.TopicPoolData
import com.orbit.assistant.settings.AesGcmKeyCipher
import java.io.File
import javax.crypto.KeyGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TopicPoolFileTest {
    @get:Rule val tmp = TemporaryFolder()

    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private fun file(k: javax.crypto.SecretKey = key) = TopicPoolFile(tmp.root, AesGcmKeyCipher { k }) { 1_761_200_000_000L }
    private val bin get() = File(tmp.root, "proactive/topics.bin")

    private val data = TopicPoolData(
        topics = listOf(
            ObservedTopic("k1", TopicKind.Shopping, "\u8dd1\u978b", 1L, 2L, mapOf("com.shop" to listOf(20_000L, 20_001L)), opened = 3, dismissed = 1),
            ObservedTopic("k7", TopicKind.Interest, "Diabetes", 3L, 4L, mapOf("com.health" to listOf(20_002L)), sensitive = true),
        ),
    )

    @Test fun roundTripAndNoPlaintext() {
        assertEquals(TopicPoolData(), file().load())
        file().save(data)
        assertEquals(data, file().load())
        val bytes = bin.readBytes()
        for (needle in listOf("\u8dd1\u978b", "com.shop", "Diabetes").map { it.toByteArray(Charsets.UTF_8) }) {
            assertFalse(bytes.indices.any { i -> i + needle.size <= bytes.size && needle.indices.all { bytes[i + it] == needle[it] } })
        }
    }

    // \u6709\u5e76\u6389\u7684\u8bdd\u9898\u540d\u7684\u6587\u4ef6\u5199\u6210\u7b2c 2 \u7248:\u53ea\u8ba4\u7b2c 1 \u7248\u7684\u4ee3\u7801\u8bfb\u5b83\u4f1a\u628a\u8fd9\u4e9b\u540d\u5b57\u4e22\u6389,\u6240\u4ee5\u8ba9\u5b83\u8ba4\u4e0d\u5f97\u3001\u4e0d\u53bb\u78b0;
    // \u6ca1\u6709\u7684\u65f6\u5019\u548c\u7b2c 1 \u7248\u5199\u51fa\u6765\u7684\u4e00\u6837,\u8fd8\u5199 1
    @Test fun aFileWithMergedNamesIsVersionTwo() {
        fun version() = kotlinx.serialization.json.Json.parseToJsonElement(AesGcmKeyCipher { key }.decrypt(bin.readBytes()).toString(Charsets.UTF_8))
            .let { (it as kotlinx.serialization.json.JsonObject)["version"].toString() }
        file().save(data)
        assertEquals("1", version())
        val merged = data.copy(merged = mapOf("0123456789abcdef" to "k1"))
        file().save(merged)
        assertEquals("2", version())
        // (\u6700\u5916\u5c42\u7684\u7248\u672c\u53f7\u4e5f\u8bfb\u8fdb\u4e86\u6570\u636e\u7c7b\u91cc\u90a3\u4e00\u9879;\u8bdd\u9898\u6c60\u4e0d\u770b\u5b83)
        assertEquals(merged.copy(version = 2), file().load())
        // \u5e76\u8fdb\u53bb\u7684\u8bdd\u9898\u6ca1\u4e86\u3001\u522b\u540d\u8ddf\u7740\u6ca1\u4e86\u4e4b\u540e,\u53c8\u662f\u7b2c 1 \u7248
        file().save(data)
        assertEquals("1", version())
    }

    @Test fun brokenFileIsSetAsideAndPoolStartsEmpty() {
        file().save(data)
        val other = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        assertEquals(TopicPoolData(), file(other).load())
        assertFalse(bin.exists())
        val aside = File(tmp.root, "proactive").listFiles { f -> f.name.startsWith("topics.bin.broken-") }.orEmpty()
        assertEquals(1, aside.size)
        // \u4e4b\u540e\u7167\u5e38\u5b58\u53d6
        file().save(data)
        assertEquals(data, file().load())
        bin.writeBytes(byteArrayOf(1, 2, 3))
        assertEquals(TopicPoolData(), file().load())
        assertTrue(File(tmp.root, "proactive").listFiles { f -> f.name.startsWith("topics.bin.broken-") }!!.size == 2)
    }

    // \u65e9\u5148\u7684\u6587\u4ef6\u91cc\u8fd8\u6709\u4e00\u4e2a\u5e8f\u53f7(\u540e\u6765 id \u6539\u6210\u968f\u673a\u7684,\u4e0d\u518d\u6709):\u7167\u5e38\u8bfb\u51fa\u6765,\u65e7\u7684 id \u539f\u6837\u7559\u7740
    @Test fun oldFileWithASequenceNumberStillLoads() {
        val old = """{"version":1,"seq":7,"topics":[{"id":"k7","kind":"interest","label":"Hiking","firstSeenMs":3,"lastSeenMs":4}]}"""
        bin.parentFile!!.mkdirs()
        bin.writeBytes(AesGcmKeyCipher { key }.encrypt(old.toByteArray(Charsets.UTF_8)))
        assertEquals(TopicPoolData(topics = listOf(ObservedTopic("k7", TopicKind.Interest, "Hiking", 3L, 4L))), file().load())
    }

    // \u7528\u6237\u5220\u4e86\u4e1c\u897f\u65f6:\u53e6\u5b58\u7684\u65e7\u6587\u4ef6\u5220\u6389,\u73b0\u5728\u7684\u90a3\u4efd\u4e0d\u52a8
    @Test fun dropBrokenRemovesOnlyTheSetAsideCopies() {
        file().save(data)
        bin.writeBytes(byteArrayOf(1, 2, 3))
        file().load()
        file().save(data)
        val dir = File(tmp.root, "proactive")
        assertEquals(1, dir.listFiles { f -> f.name.startsWith("topics.bin.broken-") }!!.size)
        file().dropBroken()
        assertEquals(listOf("topics.bin"), dir.list()!!.toList())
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
        File(dir, "topics.bin.tmp").writeBytes(byteArrayOf(9))
        file().wipe()
        assertEquals(emptyList<String>(), dir.list()!!.toList())
        assertEquals(TopicPoolData(), file().load())
    }
}
