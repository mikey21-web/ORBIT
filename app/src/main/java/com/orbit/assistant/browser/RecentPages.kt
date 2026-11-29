package com.orbit.assistant.browser

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.File

/** \u6700\u8fd1\u6253\u5f00\u7684\u4e00\u9875:\u7f51\u5740\u3001\u6807\u9898(\u8bfb\u4e0d\u5230\u65f6\u4e3a\u7a7a)\u3001\u6253\u5f00\u7684\u65f6\u95f4\u3002 */
data class RecentPage(val url: String, val title: String, val openedAtMs: Long)

/**
 * \u6d4f\u89c8\u5668\u9875\u7684\u5386\u53f2\u8bb0\u5f55:\u7528\u6237\u5728 Orbit \u7684\u6d4f\u89c8\u5668\u9875\u91cc\u6253\u5f00\u8fc7\u7684\u7f51\u9875,\u6700\u8fd1\u7684\u5728\u524d,\u81f3\u591a [limit] \u6761\u3002
 * \u540c\u4e00\u7f51\u5740(\u4e0d\u8ba1 # \u540e\u9762\u7684\u90e8\u5206)\u53ea\u7559\u4e00\u6761,\u518d\u6253\u5f00\u65f6\u632a\u5230\u6700\u524d\u3001\u6807\u9898\u6362\u6210\u65b0\u7684\u3002
 * \u8d77\u59cb\u9875\u53ea\u5217\u6700\u8fd1 [START_LIMIT] \u6761,\u5386\u53f2\u9875\u5217\u5168\u90e8\u3002
 * \u5b58\u5728 App \u79c1\u6709\u76ee\u5f55\u7684\u4e00\u4e2a JSON \u6587\u4ef6\u91cc;\u6587\u4ef6\u574f\u4e86\u5c31\u4ece\u7a7a\u8868\u91cd\u65b0\u5f00\u59cb\u3002
 */
class RecentPages(dir: File, private val limit: Int = LIMIT, private val clock: () -> Long = System::currentTimeMillis) {
    private val file = File(dir, FILE)
    private val _entries = MutableStateFlow(load())

    /** \u6700\u8fd1\u7684\u5728\u524d\u3002 */
    val entries: StateFlow<List<RecentPage>> = _entries.asStateFlow()

    @Synchronized
    fun add(url: String, title: String?) {
        val key = key(url)
        if (key.isEmpty()) return
        val page = RecentPage(url.trim(), title?.trim().orEmpty(), clock())
        val rest = _entries.value.filter { key(it.url) != key }
        save((listOf(page) + rest).take(limit))
    }

    /** \u5f53\u524d\u9875\u6807\u9898\u540e\u5230\u65f6\u8865\u4e0a:\u53ea\u6539\u5df2\u6709\u7684\u90a3\u4e00\u6761,\u4e0d\u632a\u4f4d\u7f6e\u3002 */
    @Synchronized
    fun retitle(url: String, title: String) {
        val key = key(url)
        val t = title.trim()
        if (t.isEmpty() || _entries.value.none { key(it.url) == key && it.title != t }) return
        save(_entries.value.map { if (key(it.url) == key) it.copy(title = t) else it })
    }

    /** \u5220\u6389\u4e00\u6761;\u6ca1\u6709\u8fd9\u4e00\u6761\u65f6\u4e3a false\u3002 */
    @Synchronized
    fun remove(url: String): Boolean {
        val key = key(url)
        val rest = _entries.value.filter { key(it.url) != key }
        if (rest.size == _entries.value.size) return false
        save(rest)
        return true
    }

    @Synchronized
    fun clear() {
        save(emptyList())
    }

    private fun key(url: String) = url.trim().substringBefore('#')

    private fun load(): List<RecentPage> {
        if (!file.isFile) return emptyList()
        return try {
            (Json.parseToJsonElement(file.readText()) as? JsonArray)?.mapNotNull { e ->
                val o = e as? JsonObject ?: return@mapNotNull null
                val url = (o["url"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return@mapNotNull null
                RecentPage(url, (o["title"] as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty(), (o["at"] as? JsonPrimitive)?.longOrNull ?: 0L)
            }.orEmpty().take(limit)
        } catch (e: SerializationException) {
            emptyList()
        }
    }

    private fun save(list: List<RecentPage>) {
        _entries.value = list
        file.parentFile?.mkdirs()
        val json = JsonArray(list.map { buildJsonObject { put("url", it.url); put("title", it.title); put("at", it.openedAtMs) } }).toString()
        // \u5148\u5199\u4e34\u65f6\u6587\u4ef6\u518d\u6539\u540d,\u5199\u5230\u4e00\u534a\u88ab\u6740\u4e0d\u4f1a\u7559\u4e0b\u534a\u4e2a\u6587\u4ef6
        val tmp = File(file.parentFile, "$FILE.tmp")
        tmp.writeText(json)
        if (!tmp.renameTo(file)) {
            file.writeText(json)
            tmp.delete()
        }
    }

    companion object {
        /** \u5386\u53f2\u8bb0\u5f55\u6700\u591a\u7559\u8fd9\u4e48\u591a\u6761\u3002 */
        const val LIMIT = 500
        /** \u8d77\u59cb\u9875\u300c\u6700\u8fd1\u6253\u5f00\u300d\u53ea\u5217\u8fd9\u4e48\u591a\u6761\u3002 */
        const val START_LIMIT = 10
        private const val FILE = "browser_recent.json"
    }
}
