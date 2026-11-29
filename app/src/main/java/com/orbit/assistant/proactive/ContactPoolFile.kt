package com.orbit.assistant.proactive

import com.orbit.assistant.core.proactive.ContactPoolData
import com.orbit.assistant.settings.KeyCipher
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * \u5f52\u7eb3\u51fa\u6765\u7684\u8054\u7cfb\u4eba,\u6574\u4efd\u52a0\u5bc6\u6210 `proactive/contacts.bin`(AES-GCM,\u6b63\u5f0f\u7528 `KeystoreKeyCipher("orbit-proactive-contacts")`),
 * \u548c\u8bdd\u9898\u6c60([TopicPoolFile])\u5206\u5f00\u653e\u3001\u5404\u7528\u5404\u7684\u5bc6\u94a5\u3002\u91cc\u9762\u6709\u522b\u4eba\u7684\u663e\u793a\u540d(\u901a\u77e5\u6807\u9898)\u3001\u7c7b\u578b\u548c\u5173\u7cfb\u7684\u7968\u3001\u65e5\u5b50\u3001\u8fde\u7740\u7684\u8bdd\u9898 id,
 * \u8fd8\u6709\u5220\u6389\u540e\u300c\u4e0d\u518d\u8bb0\u5f55\u300d\u7684\u8eab\u4efd id;\u6ca1\u6709\u6d88\u606f\u539f\u6587\u3002\u7167 [com.orbit.assistant.memory.EncryptedMemoryFile] \u7684\u505a\u6cd5:
 * \u5199\u4e34\u65f6\u6587\u4ef6\u540e\u539f\u5b50\u6539\u540d;\u786e\u5b9e\u574f\u4e86\u5c31\u6539\u540d\u53e6\u5b58,\u4ece\u7a7a\u5f00\u59cb;\u8fd9\u4f1a\u513f\u8bfb\u4e0d\u4e86\u7684(\u5bc6\u94a5\u5e93\u5fd9\u3001\u53d6\u94a5\u51fa\u9519)\u7167\u5e38\u629b\u51fa,\u6587\u4ef6\u4e0d\u52a8(\u54ea\u4e9b\u7b97\u574f\u89c1 [StoreCodec])\u3002
 * \u53e6\u5b58\u7684\u65e7\u6587\u4ef6\u548c [TopicPoolFile] \u7684\u4e00\u6837,\u7528\u6237\u5220\u4e1c\u897f\u65f6\u4e00\u5e76\u5220\u6389\u3002
 */
class ContactPoolFile(dir: File, private val cipher: KeyCipher, private val clock: () -> Long = System::currentTimeMillis) : ContactPoolStore {
    private val poolDir = File(dir, "proactive")
    private val file = File(poolDir, FILE)
    private val tmp = File(poolDir, "$FILE.tmp")

    /** \u8bfb\u51fa\u6765;\u6ca1\u6709\u6587\u4ef6\u4e3a\u7a7a\u7684\u3002\u574f\u6587\u4ef6\u53e6\u5b58\u540e\u4e5f\u662f\u7a7a\u7684\u3002 */
    @Synchronized
    override fun load(): ContactPoolData {
        if (!file.exists()) return ContactPoolData()
        val bytes = file.readBytes() // \u8bfb\u4e0d\u4e86\u662f IO \u6545\u969c,\u7167\u5e38\u629b\u51fa
        return StoreCodec.read(bytes, cipher, ContactPoolData.serializer(), VERSION) ?: run {
            moveAside()
            ContactPoolData()
        }
    }

    @Synchronized
    override fun save(data: ContactPoolData) {
        poolDir.mkdirs()
        val bytes = cipher.encrypt(StoreCodec.write(ContactPoolData.serializer(), data, VERSION))
        FileOutputStream(tmp).use { it.write(bytes); it.fd.sync() }
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }

    /** \u5220\u6389\u53e6\u5b58\u7684\u65e7\u6587\u4ef6(`$FILE.broken-…`)\u3002 */
    @Synchronized
    override fun dropBroken() {
        poolDir.listFiles { f -> f.name.startsWith("$FILE.broken-") }.orEmpty().forEach(::delete)
    }

    /** \u6574\u4efd\u5220\u6389:\u6587\u4ef6\u3001\u4e34\u65f6\u6587\u4ef6\u3001\u53e6\u5b58\u7684\u65e7\u6587\u4ef6\u3002 */
    @Synchronized
    override fun wipe() {
        delete(file)
        delete(tmp)
        dropBroken()
    }

    private fun delete(f: File) {
        if (f.exists() && !f.delete()) throw IOException("could not delete ${f.name}")
    }

    private fun moveAside() {
        val stamp = SimpleDateFormat("yyyyMMddHHmmss", Locale.US).format(clock())
        var target = File(poolDir, "$FILE.broken-$stamp")
        var n = 1
        while (target.exists()) target = File(poolDir, "$FILE.broken-$stamp-${n++}")
        Files.move(file.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
    }

    companion object {
        /** \u8fd9\u4efd\u5b58\u76d8\u73b0\u5728\u7684\u5199\u6cd5\u662f\u7b2c\u51e0\u7248;\u8bfb\u5230\u66f4\u65b0\u7684\u5c31\u4e0d\u78b0(\u89c1 [StoreCodec])\u3002\u6539\u4e86\u5199\u6cd5\u3001\u65e7\u4ee3\u7801\u8bfb\u4e86\u4f1a\u51fa\u9519\u6216\u4e22\u4e1c\u897f\u65f6\u52a0\u4e00\u3002 */
        const val VERSION = 1
        const val FILE = "contacts.bin"
        const val KEY_ALIAS = "orbit-proactive-contacts"
    }
}
