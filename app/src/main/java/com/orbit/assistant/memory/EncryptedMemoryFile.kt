package com.orbit.assistant.memory

import android.security.keystore.UserNotAuthenticatedException
import com.orbit.assistant.core.learn.memory.MemoryItem
import com.orbit.assistant.core.learn.memory.MemoryPersistence
import com.orbit.assistant.settings.KeyCipher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.KeyStoreException
import java.security.ProviderException
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * \u6574\u4efd\u8bb0\u5fc6\u52a0\u5bc6\u6210 `memory/memory.bin`(AES-GCM,\u5bc6\u94a5\u7531\u8c03\u7528\u65b9\u7ed9,\u6b63\u5f0f\u7528 `KeystoreKeyCipher("orbit-memory")`)\u3002
 * \u5199\u4e34\u65f6\u6587\u4ef6\u540e\u539f\u5b50\u6539\u540d,\u6587\u4ef6\u8981\u4e48\u662f\u5b8c\u6574\u5bc6\u6587\u8981\u4e48\u4e0d\u53d8\u3002
 * \u89e3\u4e0d\u5f00(\u5bc6\u94a5\u4e22\u4e86)\u6216\u5185\u5bb9\u574f\u4e86:\u4e0d\u8986\u76d6,\u6539\u540d\u53e6\u5b58,\u4ece\u7a7a\u5f00\u59cb,[brokenNotice] \u7ed9\u754c\u9762\u63d0\u793a\u7528\u3002
 */
class EncryptedMemoryFile(
    dir: File,
    private val cipher: KeyCipher,
    private val clock: () -> Long,
) : MemoryPersistence {
    private val memDir = File(dir, "memory")
    private val file = File(memDir, FILE)
    private val tmp = File(memDir, "$FILE.tmp")
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(MemoryItem.serializer())

    private val _brokenNotice = MutableStateFlow<String?>(null)
    /** \u53e6\u5b58\u7684\u574f\u6587\u4ef6\u540d;null = \u6ca1\u51fa\u8fc7\u95ee\u9898\u3002 */
    val brokenNotice: StateFlow<String?> = _brokenNotice.asStateFlow()

    @Synchronized
    override fun load(): List<MemoryItem> {
        if (!file.exists()) return emptyList()
        val bytes = file.readBytes() // \u8bfb\u4e0d\u4e86\u662f IO \u6545\u969c,\u7167\u5e38\u629b\u51fa,\u4e0d\u5f53\u4f5c\u574f\u6587\u4ef6\u5904\u7406
        return try {
            json.decodeFromString(serializer, cipher.decrypt(bytes).toString(Charsets.UTF_8))
        } catch (e: Exception) {
            // \u5bc6\u94a5\u5e93\u4e00\u65f6\u4e0d\u53ef\u7528(\u6ca1\u89e3\u9501\u3001\u7e41\u5fd9)\u4e0d\u7b49\u4e8e\u6587\u4ef6\u574f\u4e86:\u629b\u51fa,\u4e0b\u6b21\u518d\u8bfb,\u7edd\u4e0d\u53e6\u5b58
            if (e is UserNotAuthenticatedException || e is KeyStoreException || e is ProviderException) throw e
            // \u5bc6\u94a5\u5931\u6548\u3001\u8ba4\u8bc1\u5931\u8d25\u3001\u622a\u65ad\u3001JSON \u574f:\u90fd\u53e6\u5b58,\u522b\u8ba9\u4e0b\u4e00\u6b21\u5199\u5165\u76d6\u6389
            moveAside()
            emptyList()
        }
    }

    @Synchronized
    override fun save(items: List<MemoryItem>) {
        memDir.mkdirs()
        val bytes = cipher.encrypt(json.encodeToString(serializer, items).toByteArray(Charsets.UTF_8))
        // \u5148\u843d\u5230\u78c1\u76d8\u518d\u6539\u540d:\u65ad\u7535\u65f6\u4e0d\u4f1a\u7559\u4e0b\u6539\u4e86\u540d\u5374\u662f\u7a7a\u7684\u6587\u4ef6
        FileOutputStream(tmp).use { it.write(bytes); it.fd.sync() }
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }

    /** \u300c\u5168\u90e8\u6e05\u9664\u300d:\u5220\u8bb0\u5fc6\u6587\u4ef6(\u542b\u53e6\u5b58\u7684\u574f\u6587\u4ef6)\u3002\u5bc6\u94a5\u91cd\u5efa\u7531\u8c03\u7528\u65b9\u5220\u522b\u540d\u540e\u505a\u3002 */
    @Synchronized
    fun wipe() {
        memDir.listFiles()?.forEach { it.delete() }
        _brokenNotice.value = null
    }

    private fun moveAside() {
        val stamp = SimpleDateFormat("yyyyMMddHHmmss", Locale.US).format(clock())
        var target = File(memDir, "$FILE.broken-$stamp")
        var n = 1
        while (target.exists()) target = File(memDir, "$FILE.broken-$stamp-${n++}")
        Files.move(file.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
        _brokenNotice.value = target.name
    }

    private companion object {
        const val FILE = "memory.bin"
    }
}
