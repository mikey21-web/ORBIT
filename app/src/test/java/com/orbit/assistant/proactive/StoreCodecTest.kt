package com.orbit.assistant.proactive

import com.orbit.assistant.core.proactive.NoticeJournal
import com.orbit.assistant.settings.KeyCipher
import java.io.File
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** \u56db\u4efd\u52a0\u5bc6\u5b58\u76d8\u8bfb\u4e0d\u51fa\u6765\u65f6:\u62ff\u5f97\u51fa\u8bc1\u636e\u662f\u574f\u4e86\u7684\u624d\u5220(\u6216\u53e6\u5b58),\u522b\u7684\u51fa\u9519\u6587\u4ef6\u4e00\u6982\u4e0d\u52a8(\u89c1 [StoreCodec])\u3002 */
class StoreCodecTest {
    @get:Rule val tmp = TemporaryFolder()
    private val dir get() = File(tmp.root, "proactive")

    private class Failing(val error: () -> Exception) : KeyCipher {
        override fun encrypt(plain: ByteArray) = plain
        override fun decrypt(data: ByteArray): ByteArray = throw error()
    }
    private val identity = object : KeyCipher {
        override fun encrypt(plain: ByteArray) = plain
        override fun decrypt(data: ByteArray) = data
    }

    /** \u56db\u4efd\u5b58\u76d8:\u6587\u4ef6\u540d,\u548c\u62ff\u4e00\u4e2a cipher \u53bb\u8bfb\u5b83\u3002 */
    private val stores: List<Pair<String, (KeyCipher) -> Any?>> = listOf(
        DigestFile.FILE to { c -> DigestFile(tmp.root, c).load() },
        NoticeJournalFile.FILE to { c -> NoticeJournalFile(tmp.root, c).load() },
        TopicPoolFile.FILE to { c -> TopicPoolFile(tmp.root, c).load() },
        ContactPoolFile.FILE to { c -> ContactPoolFile(tmp.root, c).load() },
    )

    private fun seed(name: String, text: String = "encrypted bytes that are perfectly fine") =
        File(dir, name).apply { parentFile.mkdirs(); writeText(text) }

    // \u53d6\u94a5\u3001\u89e3\u5bc6\u8fd9\u4e00\u6b65\u51fa\u7684\u9519,\u9664\u4e86\u300c\u8ba4\u8bc1\u6ca1\u8fc7\u300d\u300c\u77ed\u5f97\u4e0d\u6210\u5bc6\u6587\u300d,\u90fd\u4e0d\u8bf4\u660e\u5bc6\u6587\u574f\u4e86:\u7167\u5e38\u629b\u51fa,\u6587\u4ef6\u539f\u6837\u7559\u7740
    @Test fun troubleWhileDecryptingLeavesEveryStoreAlone() {
        val troubles: List<() -> Exception> = listOf(
            { IOException("transient keystore load failure") },
            { java.security.KeyStoreException("busy") },
            { java.security.ProviderException("keystore daemon died") },
            { java.security.InvalidKeyException("user not authenticated") },
            { javax.crypto.IllegalBlockSizeException("keystore operation failed") },
            { javax.crypto.BadPaddingException("not a tag failure") },
            { IllegalStateException("cipher not initialised") },
        )
        for ((name, load) in stores) for (trouble in troubles) {
            tmp.root.listFiles()?.forEach { it.deleteRecursively() }
            val f = seed(name)
            val what = "$name / ${trouble().javaClass.simpleName}"
            try {
                load(Failing(trouble))
                fail(what)
            } catch (e: Exception) {
                assertEquals(what, trouble().javaClass, e.javaClass)
            }
            assertTrue(what, f.exists())
            assertEquals(what, listOf(name), dir.list()!!.toList())
        }
    }

    // \u89e3\u5f00\u4e86(\u8ba4\u8bc1\u8fc7\u4e86)\u5374\u8bfb\u4e0d\u61c2:\u8fd9\u662f Orbit \u81ea\u5df1\u5199\u7684,\u591a\u534a\u662f\u522b\u7684\u7248\u672c\u7684\u5199\u6cd5——\u7167\u5e38\u629b\u51fa,\u6587\u4ef6\u4e0d\u52a8
    @Test fun contentThatDecryptsButCannotBeReadIsKept() {
        for ((name, load) in stores) for (text in listOf("{broken", """{"topics":"not a list","days":7,"entries":3,"contacts":1,"notes":2}""")) {
            tmp.root.listFiles()?.forEach { it.deleteRecursively() }
            val f = seed(name, text)
            try {
                load(identity)
                fail("$name / $text")
            } catch (e: kotlinx.serialization.SerializationException) {}
            assertEquals("$name / $text", listOf(name), dir.list()!!.toList())
            assertEquals(text, f.readText())
        }
    }

    // \u62ff\u5f97\u51fa\u8bc1\u636e\u7684\u624d\u7b97\u574f:\u8ba4\u8bc1\u6ca1\u8fc7\u3001\u77ed\u5f97\u4e0d\u6210\u5bc6\u6587\u3002\u539f\u6587\u548c\u5f52\u7eb3\u76f4\u63a5\u5220,\u8bdd\u9898\u548c\u8054\u7cfb\u4eba\u53e6\u5b58\u4e00\u4efd\u3001\u4ece\u7a7a\u5f00\u59cb
    @Test fun provenCorruptionIsHandledPerStore() {
        val proofs: List<Pair<String, KeyCipher>> = listOf(
            "tag" to Failing { javax.crypto.AEADBadTagException("mac check failed") },
            "short" to Failing { IllegalArgumentException("ciphertext too short") },
        )
        for ((name, load) in stores) for ((why, cipher) in proofs) {
            tmp.root.listFiles()?.forEach { it.deleteRecursively() }
            val f = seed(name, "{broken")
            val what = "$name / $why"
            val loaded = load(cipher)
            assertFalse(what, f.exists())
            val left = dir.list()!!.toList()
            if (name == TopicPoolFile.FILE || name == ContactPoolFile.FILE) {
                assertEquals(what, 1, left.size)
                assertTrue(what, left.single().startsWith("$name.broken-"))
            } else {
                assertEquals(what, emptyList<String>(), left)
            }
            if (name == NoticeJournalFile.FILE) assertNull(what, loaded)
        }
    }

    // \u901a\u77e5\u539f\u6587\u53ea\u8be5\u7559\u4e24\u5929:\u4e00\u76f4\u8bfb\u4e0d\u4e86\u3001\u6587\u4ef6\u53c8\u5df2\u4e24\u5929\u6ca1\u5199\u8fc7(\u91cc\u9762\u5168\u662f\u8fc7\u671f\u7684)\u5c31\u5220\u6389;\u8fd8\u65b0\u7740\u7684\u4e0d\u52a8
    @Test fun anUnreadableJournalDoesNotOutliveItsRetention() {
        var now = 1_800_000_000_000L
        val f = seed(NoticeJournalFile.FILE)
        f.setLastModified(now)
        val busy = Failing { java.security.KeyStoreException("busy") }
        fun load() = try {
            NoticeJournalFile(tmp.root, busy) { now }.load()
            fail()
        } catch (e: java.security.KeyStoreException) {}
        now += NoticeJournal.KEEP_MS
        load()
        assertTrue(f.exists())
        now += 1
        load()
        assertFalse(f.exists())
        // \u5f52\u7eb3\u7559\u5f97\u4e45,\u8bfb\u4e0d\u4e86\u591a\u4e45\u90fd\u4e0d\u5220
        val d = seed(DigestFile.FILE)
        d.setLastModified(1L)
        try {
            DigestFile(tmp.root, busy).load()
            fail()
        } catch (e: java.security.KeyStoreException) {}
        assertTrue(d.exists())
    }

    // ---- \u7248\u672c\u53f7 ----

    private val plainJson = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
    private val topics = com.orbit.assistant.core.proactive.TopicPoolData(
        topics = listOf(com.orbit.assistant.core.proactive.ObservedTopic("k1", com.orbit.assistant.core.proactive.TopicKind.Interest, "\u5f92\u6b65", 1L, 2L)))
    private val contacts = com.orbit.assistant.core.proactive.ContactPoolData(
        contacts = listOf(com.orbit.assistant.core.proactive.ObservedContact("c1", "com.chat", "\u5f20\u4e09", 1L, 2L)))
    private val journal = com.orbit.assistant.core.proactive.NoticeJournalData(
        sinceMs = 5L, entries = listOf(com.orbit.assistant.core.proactive.NoticeEntry("com.chat", 6L, "t", text = "x")))
    private val digest = com.orbit.assistant.core.proactive.DigestData(
        days = listOf(com.orbit.assistant.core.proactive.DayDigest(20_000, 1L, listOf(com.orbit.assistant.core.proactive.DigestLine("\u4e00\u53e5", apps = listOf("com.chat"))))))

    /** \u6bcf\u4efd\u5b58\u76d8:\u6587\u4ef6\u540d\u3001\u52a0\u7248\u672c\u68c0\u67e5\u4e4b\u524d\u7684\u5199\u6cd5\u5199\u51fa\u6765\u7684\u5185\u5bb9(\u6ca1\u6709 version)\u3001\u5b58\u4e00\u904d\u3001\u8bfb\u4e00\u904d\u3002 */
    private class Case(val name: String, val old: String, val save: () -> Unit, val load: () -> Any?, val data: Any, val known: Int = 1)
    private fun cases() = listOf(
        Case(TopicPoolFile.FILE, plainJson.encodeToString(com.orbit.assistant.core.proactive.TopicPoolData.serializer(), topics),
            { TopicPoolFile(tmp.root, identity).save(topics) }, { TopicPoolFile(tmp.root, identity).load() }, topics, known = TopicPoolFile.VERSION),
        Case(ContactPoolFile.FILE, plainJson.encodeToString(com.orbit.assistant.core.proactive.ContactPoolData.serializer(), contacts),
            { ContactPoolFile(tmp.root, identity).save(contacts) }, { ContactPoolFile(tmp.root, identity).load() }, contacts),
        Case(NoticeJournalFile.FILE, plainJson.encodeToString(com.orbit.assistant.core.proactive.NoticeJournalData.serializer(), journal),
            { NoticeJournalFile(tmp.root, identity).save(journal) }, { NoticeJournalFile(tmp.root, identity).load() }, journal),
        Case(DigestFile.FILE, plainJson.encodeToString(com.orbit.assistant.core.proactive.DigestData.serializer(), digest),
            { DigestFile(tmp.root, identity).save(digest) }, { DigestFile(tmp.root, identity).load() }, digest),
    )
    private fun root(name: String) = kotlinx.serialization.json.Json.parseToJsonElement(File(dir, name).readText()) as kotlinx.serialization.json.JsonObject

    // \u624b\u673a\u4e0a\u73b0\u6709\u7684\u6587\u4ef6\u662f\u52a0\u7248\u672c\u68c0\u67e5\u4e4b\u524d\u5b58\u7684,\u91cc\u9762\u6ca1\u6709 version:\u56db\u4efd\u90fd\u7167\u5e38\u8bfb\u5f97\u51fa\u6765,\u5185\u5bb9\u4e00\u6837
    @Test fun filesWrittenBeforeTheVersionCheckStillLoad() {
        for (c in cases()) {
            tmp.root.listFiles()?.forEach { it.deleteRecursively() }
            assertFalse(c.name, "\"version\"" in c.old)
            seed(c.name, c.old)
            assertEquals(c.name, c.data, c.load())
            assertEquals(c.name, c.old, File(dir, c.name).readText())
        }
    }

    // \u5b58\u7684\u65f6\u5019\u6700\u5916\u5c42\u603b\u5199\u7740\u7248\u672c\u53f7(\u6570\u636e\u7c7b\u91cc\u7684\u9ed8\u8ba4\u503c\u5e8f\u5217\u5316\u65f6\u4f1a\u88ab\u7701\u6389,\u4e0d\u80fd\u9760\u5b83);\u5b58\u4e86\u518d\u8bfb\u5185\u5bb9\u4e00\u6837
    @Test fun everyStoreWritesItsVersion() {
        for (c in cases()) {
            tmp.root.listFiles()?.forEach { it.deleteRecursively() }
            c.save()
            assertEquals(c.name, kotlinx.serialization.json.JsonPrimitive(1), root(c.name)["version"])
            assertEquals(c.name, c.data, c.load())
        }
    }

    // \u66f4\u65b0\u7684\u7248\u672c\u5199\u7684\u6587\u4ef6:\u8bfb\u7684\u8fd9\u4e00\u5c42\u4e0d\u8ba4\u5f97\u5b83\u7684\u5199\u6cd5,\u4e0d\u8bfb\u8fdb\u6765\u3001\u4e0d\u6539\u3001\u4e0d\u53e6\u5b58\u3001\u4e0d\u5220——\u54ea\u6015\u6309\u73b0\u5728\u7684\u5199\u6cd5\u7167\u6837\u8bfb\u5f97\u8fdb\u6765
    // (\u8bfb\u8fdb\u6765\u518d\u5b58\u4e00\u904d\u4f1a\u6309\u65e7\u5199\u6cd5\u91cd\u5199,\u65b0\u7248\u672c\u52a0\u7684\u4e1c\u897f\u5c31\u6ca1\u4e86)\u3002
    // \u7528\u6237\u81ea\u5df1\u8981\u5220\u7684\u7167\u5220:\u300c\u6e05\u7a7a\u5168\u90e8\u300d\u3001\u6e05\u6389\u67d0\u4e2a App \u65f6\u8bfb\u4e0d\u51fa\u6765\u7684\u901a\u77e5\u539f\u6587\u3001\u5173\u6389\u5f00\u5173\u65f6\u7684\u539f\u6587,\u4ee5\u53ca\u539f\u6587\u4e24\u5929\u6ca1\u5199\u8fc7\u7684\u90a3\u6761\u89c4\u77e9
    @Test fun aNewerVersionIsRefusedAndLeftUntouched() {
        for (c in cases()) {
            tmp.root.listFiles()?.forEach { it.deleteRecursively() }
            val body = (kotlinx.serialization.json.Json.parseToJsonElement(c.old) as kotlinx.serialization.json.JsonObject)
            val newer = kotlinx.serialization.json.JsonObject(
                body + ("version" to kotlinx.serialization.json.JsonPrimitive(c.known + 1)) + ("newRequiredMeaning" to kotlinx.serialization.json.JsonPrimitive("preserve me")),
            ).toString()
            seed(c.name, newer)
            try {
                c.load()
                fail(c.name)
            } catch (e: NewerStoreVersion) {
                assertEquals(c.name, c.known + 1, e.found)
                assertEquals(c.name, c.known, e.known)
            }
            assertEquals(c.name, listOf(c.name), dir.list()!!.toList())
            assertEquals(c.name, newer, File(dir, c.name).readText())
        }
    }

    // \u7248\u672c\u53f7\u5199\u5f97\u4e0d\u6210\u6837\u5b50\u7684\u5f53\u8bfb\u4e0d\u61c2(\u6587\u4ef6\u4e0d\u52a8);\u4e0d\u6bd4\u73b0\u5728\u65b0\u7684\u7167\u5e38\u8bfb
    @Test fun oddVersionValues() {
        val c = cases().first()
        val body = (kotlinx.serialization.json.Json.parseToJsonElement(c.old) as kotlinx.serialization.json.JsonObject)
        fun with(version: kotlinx.serialization.json.JsonElement) = kotlinx.serialization.json.JsonObject(body + ("version" to version)).toString()
        for (bad in listOf(kotlinx.serialization.json.JsonPrimitive("2"), kotlinx.serialization.json.JsonPrimitive(1.5), kotlinx.serialization.json.JsonArray(emptyList()))) {
            tmp.root.listFiles()?.forEach { it.deleteRecursively() }
            val f = seed(c.name, with(bad))
            try {
                c.load()
                fail(bad.toString())
            } catch (e: kotlinx.serialization.SerializationException) {}
            assertTrue(bad.toString(), f.exists())
        }
        for (fine in listOf(0, 1)) {
            tmp.root.listFiles()?.forEach { it.deleteRecursively() }
            seed(c.name, with(kotlinx.serialization.json.JsonPrimitive(fine)))
            assertEquals(topics.topics, (c.load() as com.orbit.assistant.core.proactive.TopicPoolData).topics)
        }
    }
}
