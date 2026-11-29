package com.orbit.assistant.proactive

import com.orbit.assistant.core.proactive.NoticeJournal
import com.orbit.assistant.core.proactive.NoticeJournalData
import com.orbit.assistant.settings.KeyCipher
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * \u901a\u77e5\u65e5\u5fd7(\u5f53\u65e5\u6d88\u606f\u5f52\u7eb3\u7528\u7684\u901a\u77e5\u539f\u6587,\u89c1 [com.orbit.assistant.core.proactive.NoticeJournal])\u6574\u4efd\u52a0\u5bc6\u6210
 * `proactive/journal.bin`(AES-GCM,\u6b63\u5f0f\u7528 `KeystoreKeyCipher("orbit-proactive-journal")`),\u548c\u8bdd\u9898\u6c60\u3001\u8054\u7cfb\u4eba\u5404\u7528\u5404\u7684\u5bc6\u94a5\u3002
 * \u91cc\u9762\u662f\u901a\u77e5\u7684\u6807\u9898\u548c\u6b63\u6587,\u6700\u591a\u7559\u4e24\u5929\u3002\u5199\u4e34\u65f6\u6587\u4ef6\u540e\u539f\u5b50\u6539\u540d\u3002
 *
 * \u548c\u8bdd\u9898\u6c60\u4e0d\u540c\u7684\u4e00\u70b9:\u786e\u5b9e\u574f\u4e86\u7684\u6587\u4ef6**\u76f4\u63a5\u5220\u6389**,\u4e0d\u6539\u540d\u53e6\u5b58——\u8fd9\u662f\u522b\u4eba\u53d1\u6765\u7684\u539f\u6587,\u4e0d\u7559\u4e00\u4efd\u770b\u4e0d\u89c1\u3001\u5220\u4e0d\u6389\u7684\u526f\u672c\u3002
 * \u8fd9\u4f1a\u513f\u8bfb\u4e0d\u4e86\u7684(\u5bc6\u94a5\u5e93\u5fd9\u3001\u53d6\u94a5\u51fa\u9519)\u7167\u5e38\u629b\u51fa,\u6587\u4ef6\u4e0d\u52a8(\u54ea\u4e9b\u7b97\u574f\u89c1 [StoreCodec]);\u4e00\u76f4\u8bfb\u4e0d\u4e86\u3001\u6587\u4ef6\u53c8\u5df2\u4e24\u5929\u6ca1\u5199\u8fc7\u7684,\u5220\u6389\u3002
 */
class NoticeJournalFile(dir: File, private val cipher: KeyCipher, private val clock: () -> Long = System::currentTimeMillis) : NoticeJournalStore {
    private val poolDir = File(dir, "proactive")
    private val file = File(poolDir, FILE)
    private val tmp = File(poolDir, "$FILE.tmp")

    /** \u8bfb\u51fa\u6765;\u6ca1\u6709\u6587\u4ef6\u3001\u6216\u6587\u4ef6\u574f\u4e86(\u5df2\u5220)\u4e3a null\u3002 */
    @Synchronized
    override fun load(): NoticeJournalData? {
        if (!file.exists()) return null
        val data = try {
            StoreCodec.read(file.readBytes(), cipher, NoticeJournalData.serializer(), VERSION)
        } catch (e: Exception) {
            // \u8fd9\u4f1a\u513f\u8bfb\u4e0d\u4e86:\u6587\u4ef6\u4e0d\u52a8,\u7167\u5e38\u629b\u51fa\u3002\u4f46\u539f\u6587\u53ea\u8be5\u7559\u4e24\u5929——\u8fd9\u4efd\u6587\u4ef6\u4e24\u5929\u6ca1\u88ab\u5199\u8fc7,\u91cc\u9762\u5c31\u5168\u662f\u8fc7\u4e86\u671f\u7684,
            // \u4e00\u76f4\u8bfb\u4e0d\u4e86\u4e5f\u4e0d\u80fd\u8ba9\u5b83\u4e00\u76f4\u8eba\u7740:\u5220\u6389
            if (clock() - file.lastModified() > NoticeJournal.KEEP_MS) wipe()
            throw e
        }
        if (data == null) wipe()
        return data
    }

    @Synchronized
    override fun save(data: NoticeJournalData) {
        poolDir.mkdirs()
        val bytes = cipher.encrypt(StoreCodec.write(NoticeJournalData.serializer(), data, VERSION))
        FileOutputStream(tmp).use { it.write(bytes); it.fd.sync() }
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }

    /** \u6574\u4efd\u5220\u6389(\u6587\u4ef6\u548c\u4e34\u65f6\u6587\u4ef6);\u8bfb\u4e0d\u51fa\u6765\u65f6\u4e5f\u80fd\u5220\u3002 */
    @Synchronized
    override fun wipe() {
        for (f in listOf(file, tmp)) if (f.exists() && !f.delete()) throw IOException("could not delete ${f.name}")
    }

    companion object {
        /** \u8fd9\u4efd\u5b58\u76d8\u73b0\u5728\u7684\u5199\u6cd5\u662f\u7b2c\u51e0\u7248;\u8bfb\u5230\u66f4\u65b0\u7684\u5c31\u4e0d\u78b0(\u89c1 [StoreCodec])\u3002\u6539\u4e86\u5199\u6cd5\u3001\u65e7\u4ee3\u7801\u8bfb\u4e86\u4f1a\u51fa\u9519\u6216\u4e22\u4e1c\u897f\u65f6\u52a0\u4e00\u3002 */
        const val VERSION = 1
        const val FILE = "journal.bin"
        const val KEY_ALIAS = "orbit-proactive-journal"
    }
}
