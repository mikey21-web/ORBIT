package com.orbit.assistant.memory

import android.security.keystore.UserNotAuthenticatedException
import com.orbit.assistant.core.learn.memory.TaskMemory
import com.orbit.assistant.core.learn.memory.TaskMemoryPersistence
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
 * \u8de8\u4f1a\u8bdd\u4efb\u52a1\u6458\u8981\u52a0\u5bc6\u6210 `task_memory/task_memory.bin`(AES-GCM,\u5bc6\u94a5\u7531\u8c03\u7528\u65b9\u7ed9,\u6b63\u5f0f\u7528 `KeystoreKeyCipher("orbit-memory")`)\u3002
 * \u548c\u8bb0\u5fc6\u6587\u4ef6\u540c\u4e00\u5957\u505a\u6cd5:\u5199\u4e34\u65f6\u6587\u4ef6\u540e\u539f\u5b50\u6539\u540d,\u89e3\u4e0d\u5f00(\u5bc6\u94a5\u4e22\u4e86)\u6216\u5185\u5bb9\u574f\u4e86\u4e0d\u8986\u76d6\u3001\u6539\u540d\u53e6\u5b58\u3001\u4ece\u7a7a\u5f00\u59cb\u3002
 * \u8fd9\u662f\u673a\u5668\u5199\u7684\u7ecf\u9a8c\u7f13\u5b58,\u574f\u4e86\u9759\u9ed8\u4ece\u7a7a\u5f00\u59cb,\u4e0d\u5f39\u63d0\u793a\u3002
 */
class TaskMemoryFile(
    dir: File,
    private val cipher: KeyCipher,
    private val clock: () -> Long,
) : TaskMemoryPersistence {
    private val memDir = File(dir, "task_memory")
    private val file = File(memDir, FILE)
    private val tmp = File(memDir, "$FILE.tmp")
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(TaskMemory.serializer())

    @Synchronized
    override fun load(): List<TaskMemory> {
        if (!file.exists()) return emptyList()
        val bytes = file.readBytes()
        return try {
            json.decodeFromString(serializer, cipher.decrypt(bytes).toString(Charsets.UTF_8))
        } catch (e: Exception) {
            // \u5bc6\u94a5\u5e93\u4e00\u65f6\u4e0d\u53ef\u7528\u4e0d\u7b49\u4e8e\u6587\u4ef6\u574f\u4e86:\u629b\u51fa,\u4e0b\u6b21\u518d\u8bfb,\u7edd\u4e0d\u53e6\u5b58
            if (e is UserNotAuthenticatedException || e is KeyStoreException || e is ProviderException) throw e
            moveAside()
            emptyList()
        }
    }

    @Synchronized
    override fun save(items: List<TaskMemory>) {
        memDir.mkdirs()
        val bytes = cipher.encrypt(json.encodeToString(serializer, items).toByteArray(Charsets.UTF_8))
        FileOutputStream(tmp).use { it.write(bytes); it.fd.sync() }
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }

    /** \u300c\u5168\u90e8\u6e05\u9664\u300d:\u5220\u4efb\u52a1\u6458\u8981\u6587\u4ef6(\u542b\u53e6\u5b58\u7684\u574f\u6587\u4ef6)\u3002\u5bc6\u94a5\u91cd\u5efa\u7531\u8c03\u7528\u65b9\u5220\u522b\u540d\u540e\u505a\u3002 */
    @Synchronized
    fun wipe() {
        memDir.listFiles()?.forEach { it.delete() }
    }

    private fun moveAside() {
        val stamp = SimpleDateFormat("yyyyMMddHHmmss", Locale.US).format(clock())
        var target = File(memDir, "$FILE.broken-$stamp")
        var n = 1
        while (target.exists()) target = File(memDir, "$FILE.broken-$stamp-${n++}")
        Files.move(file.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
    }

    private companion object {
        const val FILE = "task_memory.bin"
    }
}
