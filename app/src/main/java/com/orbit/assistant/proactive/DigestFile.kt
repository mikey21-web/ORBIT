package com.orbit.assistant.proactive

import com.orbit.assistant.core.proactive.DigestData
import com.orbit.assistant.settings.KeyCipher
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * \u5f53\u65e5\u6d88\u606f\u5f52\u7eb3\u6512\u4e0b\u7684\u53e5\u5b50(\u89c1 [com.orbit.assistant.core.proactive.DigestPool])\u6574\u4efd\u52a0\u5bc6\u6210 `proactive/digest.bin`
 * (AES-GCM,\u6b63\u5f0f\u7528 `KeystoreKeyCipher("orbit-proactive-digest")`)\u3002\u53e5\u5b50\u662f\u6a21\u578b\u7167\u7740\u901a\u77e5\u5199\u7684,\u8bf4\u7684\u662f\u522b\u4eba\u53d1\u6765\u7684\u4e8b:
 * \u548c\u901a\u77e5\u65e5\u5fd7\u4e00\u6837,\u786e\u5b9e\u574f\u4e86\u7684\u6587\u4ef6\u76f4\u63a5\u5220\u6389,\u4e0d\u6539\u540d\u53e6\u5b58;\u8fd9\u4f1a\u513f\u8bfb\u4e0d\u4e86\u7684(\u5bc6\u94a5\u5e93\u5fd9\u3001\u53d6\u94a5\u51fa\u9519)\u7167\u5e38\u629b\u51fa,\u6587\u4ef6\u4e0d\u52a8——
 * \u54ea\u4e9b\u7b97\u574f\u89c1 [StoreCodec]\u3002
 */
class DigestFile(dir: File, private val cipher: KeyCipher) : DigestStore {
    private val poolDir = File(dir, "proactive")
    private val file = File(poolDir, FILE)
    private val tmp = File(poolDir, "$FILE.tmp")

    @Synchronized
    override fun load(): DigestData {
        if (!file.exists()) return DigestData()
        val bytes = file.readBytes() // \u8bfb\u4e0d\u4e86\u662f IO \u6545\u969c,\u7167\u5e38\u629b\u51fa
        return StoreCodec.read(bytes, cipher, DigestData.serializer(), VERSION) ?: run {
            wipe()
            DigestData()
        }
    }

    @Synchronized
    override fun save(data: DigestData) {
        poolDir.mkdirs()
        val bytes = cipher.encrypt(StoreCodec.write(DigestData.serializer(), data, VERSION))
        FileOutputStream(tmp).use { it.write(bytes); it.fd.sync() }
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }

    @Synchronized
    override fun wipe() {
        for (f in listOf(file, tmp)) if (f.exists() && !f.delete()) throw IOException("could not delete ${f.name}")
    }

    companion object {
        /** \u8fd9\u4efd\u5b58\u76d8\u73b0\u5728\u7684\u5199\u6cd5\u662f\u7b2c\u51e0\u7248;\u8bfb\u5230\u66f4\u65b0\u7684\u5c31\u4e0d\u78b0(\u89c1 [StoreCodec])\u3002\u6539\u4e86\u5199\u6cd5\u3001\u65e7\u4ee3\u7801\u8bfb\u4e86\u4f1a\u51fa\u9519\u6216\u4e22\u4e1c\u897f\u65f6\u52a0\u4e00\u3002 */
        const val VERSION = 1
        const val FILE = "digest.bin"
        const val KEY_ALIAS = "orbit-proactive-digest"
    }
}
