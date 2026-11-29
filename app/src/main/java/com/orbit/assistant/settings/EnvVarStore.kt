package com.orbit.assistant.settings

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * \u8bbe\u7f6e › \u73af\u5883\u53d8\u91cf:\u540d\u5b57=\u503c \u7684\u952e\u503c\u5bf9,\u63d2\u4ef6\u811a\u672c\u548c\u63d0\u793a\u8bcd\u94a9\u5b50\u8dd1\u8d77\u6765\u65f6\u7ecf\u5b83\u62ff\u5230(\u5982 `ORBIT_TRANSLATE_BASE/KEY/MODEL`)\u3002
 * \u503c\u53ef\u80fd\u542b\u5bc6\u94a5,\u4f46\u6309\u300c\u529f\u80fd\u524d\u7f6e\u3001\u5b89\u5168\u540e\u7f6e\u300d\u6682\u5b58\u660e\u6587;\u52a0\u5bc6\u7559\u4f5c\u540e\u7f6e\u9879\u3002
 */
class EnvVarStore(private val dir: File) {
    private val file = File(dir, FILE)
    @Volatile private var cached: Map<String, String>? = null
    private val _changes = MutableStateFlow(emptyMap<String, String>())

    /** \u7ed9\u8bbe\u7f6e\u9875\u89c2\u5bdf\u7684\u5f53\u524d\u503c;\u6bcf\u6b21\u6539\u52a8\u540e\u66f4\u65b0\u3002 */
    val changes: StateFlow<Map<String, String>> get() = _changes.asStateFlow()

    @Synchronized fun all(): Map<String, String> {
        cached?.let { return it }
        val m = runCatching { read() }.getOrDefault(emptyMap())
        cached = m
        _changes.value = m
        return m
    }

    /** \u5b58\u4e0b [k]=[v];[v] \u4e3a\u7a7a\u7b49\u4e8e\u5220\u6389\u8fd9\u4e00\u6761\u3002 */
    fun set(k: String, v: String) {
        synchronized(this) {
            val next = all().toMutableMap()
            if (v.isEmpty()) next.remove(k) else next[k] = v
            write(next)
        }
    }

    fun remove(k: String) {
        synchronized(this) {
            val next = all().toMutableMap()
            next.remove(k)
            write(next)
        }
    }

    fun clear() {
        synchronized(this) { write(emptyMap()) }
    }

    private fun read(): Map<String, String> {
        if (!file.isFile) return emptyMap()
        val obj = Json.parseToJsonElement(file.readText()) as? JsonObject ?: return emptyMap()
        return obj.entries.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.contentOrNull?.let { k to it } }.toMap()
    }

    private fun write(m: Map<String, String>) {
        dir.mkdirs()
        val obj = buildJsonObject { m.forEach { (k, v) -> put(k, v) } }
        val tmp = File(dir, "$FILE.tmp")
        tmp.writeText(obj.toString())
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        cached = m
        _changes.value = m
    }

    companion object {
        private const val FILE = "env-vars.json"
        private val Json = Json { ignoreUnknownKeys = true }

        @Volatile private var instance: EnvVarStore? = null

        fun get(context: Context): EnvVarStore = instance ?: synchronized(this) {
            instance ?: EnvVarStore(File(context.applicationContext.filesDir, "settings")).also { instance = it }
        }
    }
}
