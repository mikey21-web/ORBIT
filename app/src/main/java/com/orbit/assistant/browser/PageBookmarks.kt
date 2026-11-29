package com.orbit.assistant.browser

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.File

/** \u5b58\u4e0b\u7684\u4e00\u9875\u4e66\u7b7e:\u7f51\u5740\u3001\u6807\u9898(\u53ef\u4ee5\u4e3a\u7a7a,\u663e\u793a\u65f6\u7528\u7f51\u7ad9\u540d)\u3001\u52a0\u5165\u7684\u65f6\u95f4;[edited] \u662f\u7528\u6237\u81ea\u5df1\u6539\u8fc7\u6807\u9898\u3002 */
data class PageBookmark(val url: String, val title: String, val addedAtMs: Long, val edited: Boolean = false)

/**
 * \u6d4f\u89c8\u5668\u9875\u7684\u4e66\u7b7e:\u7528\u6237\u81ea\u5df1\u4fdd\u5b58\u7684\u5177\u4f53\u7f51\u9875,\u6700\u8fd1\u52a0\u5165\u7684\u5728\u524d,\u540c\u4e00\u7f51\u5740(\u4e0d\u8ba1 # \u540e\u9762)\u53ea\u7559\u4e00\u6761,\u81f3\u591a [limit] \u6761\u3002
 * \u53ea\u6536 http/https \u7f51\u9875\u3002\u5b58\u5728 App \u79c1\u6709\u76ee\u5f55\u7684\u4e00\u4e2a JSON \u6587\u4ef6\u91cc;\u6587\u4ef6\u574f\u4e86\u5c31\u4ece\u7a7a\u8868\u91cd\u65b0\u5f00\u59cb\u3002
 */
class PageBookmarks(dir: File, private val limit: Int = LIMIT, private val clock: () -> Long = System::currentTimeMillis) {
    private val file = File(dir, FILE)
    private val _entries = MutableStateFlow(load())

    /** \u6700\u8fd1\u52a0\u5165\u7684\u5728\u524d\u3002 */
    val entries: StateFlow<List<PageBookmark>> = _entries.asStateFlow()

    /** \u52a0\u5165\u4e66\u7b7e;\u7f51\u5740\u4e0d\u662f http/https \u7f51\u9875\u65f6\u4e3a false\u3002\u540c\u4e00\u7f51\u5740\u518d\u5b58\u4e00\u6b21\u4f1a\u632a\u5230\u6700\u524d\u3001\u6807\u9898\u6362\u6210\u65b0\u7684\u3002 */
    @Synchronized
    fun add(url: String, title: String?): Boolean {
        val u = clean(url) ?: return false
        val key = key(u)
        val page = PageBookmark(u, title?.trim().orEmpty(), clock())
        save((listOf(page) + _entries.value.filter { key(it.url) != key }).take(limit))
        return true
    }

    /** \u5f53\u524d\u9875\u6807\u9898\u540e\u5230\u65f6\u8865\u4e0a:\u53ea\u6539\u5df2\u6709\u7684\u90a3\u4e00\u6761,\u4e0d\u632a\u4f4d\u7f6e;\u7528\u6237\u81ea\u5df1\u6539\u8fc7\u6807\u9898\u7684\u4e0d\u52a8\u3002 */
    @Synchronized
    fun retitle(url: String, title: String) {
        val key = key(url)
        val t = title.trim()
        if (t.isEmpty() || _entries.value.none { key(it.url) == key && !it.edited && it.title != t }) return
        save(_entries.value.map { if (key(it.url) == key) it.copy(title = t) else it })
    }

    /** \u7528\u6237\u81ea\u5df1\u6539\u6807\u9898;\u7a7a\u6807\u9898\u4e0d\u751f\u6548\u3002\u6539\u8fc7\u4e4b\u540e\u9875\u9762\u6807\u9898\u518d\u53d8\u4e5f\u4e0d\u8986\u76d6\u3002 */
    @Synchronized
    fun rename(url: String, title: String) {
        val t = title.trim()
        if (t.isEmpty()) return
        val key = key(url)
        if (_entries.value.none { key(it.url) == key }) return
        save(_entries.value.map { if (key(it.url) == key) it.copy(title = t, edited = true) else it })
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

    fun contains(url: String): Boolean = _entries.value.any { key(it.url) == key(url) }

    @Synchronized
    fun clear() = save(emptyList())

    private fun key(url: String) = url.trim().substringBefore('#')

    private fun clean(url: String): String? {
        val u = url.trim()
        if (!u.startsWith("http://") && !u.startsWith("https://")) return null
        val rest = u.substringAfter("://", "")
        return u.takeIf { rest.isNotEmpty() && !rest.startsWith("/") && !rest.startsWith("?") && !rest.startsWith("#") }
    }

    private fun load(): List<PageBookmark> {
        if (!file.isFile) return emptyList()
        return try {
            (Json.parseToJsonElement(file.readText()) as? JsonArray)?.mapNotNull { e ->
                val o = e as? JsonObject ?: return@mapNotNull null
                val url = (o["url"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.let(::clean) ?: return@mapNotNull null
                PageBookmark(
                    url,
                    (o["title"] as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty(),
                    (o["at"] as? JsonPrimitive)?.longOrNull ?: 0L,
                    (o["edited"] as? JsonPrimitive)?.booleanOrNull ?: false,
                )
            }.orEmpty().distinctBy { key(it.url) }.take(limit)
        } catch (e: SerializationException) {
            emptyList()
        }
    }

    private fun save(list: List<PageBookmark>) {
        _entries.value = list
        file.parentFile?.mkdirs()
        val json = JsonArray(list.map { buildJsonObject { put("url", it.url); put("title", it.title); put("at", it.addedAtMs); put("edited", it.edited) } }).toString()
        // \u5148\u5199\u4e34\u65f6\u6587\u4ef6\u518d\u6539\u540d,\u5199\u5230\u4e00\u534a\u88ab\u6740\u4e0d\u4f1a\u7559\u4e0b\u534a\u4e2a\u6587\u4ef6
        val tmp = File(file.parentFile, "$FILE.tmp")
        tmp.writeText(json)
        if (!tmp.renameTo(file)) {
            file.writeText(json)
            tmp.delete()
        }
    }

    companion object {
        const val LIMIT = 300
        private const val FILE = "browser_bookmarks.json"
    }
}
