package com.orbit.assistant.browser

import com.orbit.assistant.cap.web.SiteEntry
import com.orbit.assistant.core.cap.web.WebUrlPolicy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File

/** \u300c\u5e38\u7528\u7f51\u7ad9\u300d\u91cc\u7684\u4e00\u683c:\u6253\u5f00\u65f6\u53bb\u7684\u4e3b\u673a\u540d\u3001\u5728 Orbit \u91cc\u662f\u5426\u767b\u5f55\u7740(\u8fd9\u4e2a\u7f51\u7ad9\u7684\u4efb\u4e00\u4e3b\u673a\u540d\u767b\u5f55\u7740\u5c31\u7b97)\u3002 */
data class FavoriteSite(val host: String, val loggedIn: Boolean)

/** \u7528\u6237\u5bf9\u300c\u5e38\u7528\u7f51\u7ad9\u300d\u7684\u6539\u52a8:\u81ea\u5df1\u52a0\u7684([pinned],\u6309\u52a0\u5165\u7684\u5148\u540e)\u548c\u4ece\u91cc\u9762\u79fb\u9664\u7684([hidden])\u3002 */
data class FavoriteEdits(val pinned: List<String> = emptyList(), val hidden: Set<String> = emptySet())

/**
 * \u6d4f\u89c8\u5668\u9875\u300c\u5e38\u7528\u7f51\u7ad9\u300d:\u7528\u6237\u81ea\u5df1\u52a0\u7684\u7f51\u7ad9\u5728\u524d,\u540e\u9762\u662f\u7ad9\u70b9\u767b\u8bb0\u8868\u91cc\u7684\u7f51\u7ad9(Agent \u548c\u7528\u6237\u8bbf\u95ee\u8fc7\u7684;\u767b\u5f55\u8fc7\u7684\u5728\u524d)\u3002
 * \u540c\u4e00\u7f51\u7ad9(\u540c\u4e00\u53ef\u6ce8\u518c\u57df\u540d)\u53ea\u5360\u4e00\u683c,\u6253\u5f00\u65f6\u53bb\u5176\u4e2d\u6700\u77ed\u7684\u4e3b\u673a\u540d\u3002
 *
 * \u53ea\u8bb0\u7528\u6237\u7684\u6539\u52a8,\u4e0d\u52a8\u7ad9\u70b9\u767b\u8bb0\u8868:\u4ece\u5e38\u7528\u91cc\u79fb\u9664\u53ea\u662f\u4e0d\u663e\u793a,\u767b\u5f55\u72b6\u6001\u3001Cookie \u548c Agent \u7528\u7684\u767b\u8bb0\u90fd\u7167\u65e7
 * (\u9000\u51fa\u767b\u5f55\u5728\u8bbe\u7f6e\u9875\u300c\u7f51\u7ad9\u767b\u5f55\u300d\u91cc\u505a);\u518d\u52a0\u56de\u6765\u5c31\u53c8\u663e\u793a\u3002
 * \u5b58\u5728 App \u79c1\u6709\u76ee\u5f55\u7684\u4e00\u4e2a JSON \u6587\u4ef6\u91cc;\u6587\u4ef6\u574f\u4e86\u5c31\u4ece\u7a7a\u8868\u91cd\u65b0\u5f00\u59cb\u3002
 */
class BrowserFavorites(dir: File) {
    private val file = File(dir, FILE)
    private val _edits = MutableStateFlow(load())

    val edits: StateFlow<FavoriteEdits> = _edits.asStateFlow()

    /** \u52a0\u5165\u5e38\u7528:\u653e\u5230\u81ea\u5df1\u52a0\u7684\u6700\u540e;\u4ee5\u524d\u79fb\u9664\u8fc7\u7684\u8fd9\u4e2a\u7f51\u7ad9\u91cd\u65b0\u663e\u793a\u3002 */
    @Synchronized
    fun add(host: String) {
        val h = norm(host) ?: return
        val site = siteKey(h)
        val e = _edits.value
        save(FavoriteEdits(e.pinned.filter { siteKey(it) != site } + h, e.hidden - site))
    }

    /** \u4ece\u5e38\u7528\u79fb\u9664:\u81ea\u5df1\u52a0\u7684\u53bb\u6389,\u767b\u8bb0\u8868\u91cc\u6765\u7684\u4e0d\u518d\u663e\u793a\u3002 */
    @Synchronized
    fun remove(host: String) {
        val h = norm(host) ?: return
        val site = siteKey(h)
        val e = _edits.value
        save(FavoriteEdits(e.pinned.filter { siteKey(it) != site }, e.hidden + site))
    }

    private fun load(): FavoriteEdits {
        if (!file.isFile) return FavoriteEdits()
        return try {
            val o = Json.parseToJsonElement(file.readText()) as? JsonObject ?: return FavoriteEdits()
            fun list(k: String) = (o[k] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content?.let(::norm) }
            FavoriteEdits(list("pinned").distinct(), list("hidden").toSet())
        } catch (e: SerializationException) {
            FavoriteEdits()
        }
    }

    private fun save(e: FavoriteEdits) {
        _edits.value = e
        file.parentFile?.mkdirs()
        val json = buildJsonObject {
            put("pinned", JsonArray(e.pinned.map(::JsonPrimitive)))
            put("hidden", JsonArray(e.hidden.sorted().map(::JsonPrimitive)))
        }.toString()
        // \u5148\u5199\u4e34\u65f6\u6587\u4ef6\u518d\u6539\u540d,\u5199\u5230\u4e00\u534a\u88ab\u6740\u4e0d\u4f1a\u7559\u4e0b\u534a\u4e2a\u6587\u4ef6
        val tmp = File(file.parentFile, "$FILE.tmp")
        tmp.writeText(json)
        if (!tmp.renameTo(file)) {
            file.writeText(json)
            tmp.delete()
        }
    }

    companion object {
        /** \u7f51\u683c\u81f3\u591a\u8fd9\u4e48\u591a\u683c\u7f51\u7ad9(\u518d\u52a0\u4e00\u683c\u300c\uff0b\u300d,\u4e00\u884c\u56db\u4e2a\u6b63\u597d\u4e09\u884c)\u3002 */
        const val LIMIT = 11
        private const val FILE = "browser_favorites.json"

        private fun norm(host: String): String? {
            val s = host.trim()
            if (s.isEmpty()) return null
            return WebUrlPolicy.host(if ("://" in s) s else "https://$s")
        }

        /** \u540c\u4e00\u7f51\u7ad9\u7684\u6807\u8bb0:\u53ef\u6ce8\u518c\u57df\u540d,\u62ff\u4e0d\u51c6\u65f6\u662f\u4e3b\u673a\u540d\u672c\u8eab\u3002 */
        fun siteKey(host: String): String = WebUrlPolicy.registrable(host) ?: host

        /** \u5408\u6210\u7f51\u683c:\u81ea\u5df1\u52a0\u7684\u5728\u524d(\u6309\u52a0\u5165\u5148\u540e),\u518d\u6309\u767b\u8bb0\u8868\u7684\u987a\u5e8f;\u540c\u4e00\u7f51\u7ad9\u4e00\u683c,\u79fb\u9664\u8fc7\u7684\u4e0d\u663e\u793a,\u81f3\u591a [limit] \u683c\u3002 */
        fun combine(edits: FavoriteEdits, registry: List<SiteEntry>, limit: Int = LIMIT): List<FavoriteSite> {
            val bySite = registry.groupBy { siteKey(it.host) }
            fun loggedIn(site: String) = bySite[site].orEmpty().any { it.loggedInByUser }
            val out = LinkedHashMap<String, FavoriteSite>()
            for (h in edits.pinned) {
                val site = siteKey(h)
                if (site !in out) out[site] = FavoriteSite(h, loggedIn(site))
            }
            for (e in registry) {
                val site = siteKey(e.host)
                if (site in out || site in edits.hidden) continue
                val host = bySite[site].orEmpty().minBy { it.host.length }.host
                out[site] = FavoriteSite(host, loggedIn(site))
            }
            return out.values.take(limit)
        }

        /** [host] \u6240\u5728\u7684\u7f51\u7ad9\u5728 Orbit \u91cc\u662f\u5426\u767b\u5f55\u7740(\u767b\u8bb0\u8868\u91cc\u8fd9\u4e2a\u7f51\u7ad9\u7684\u4efb\u4e00\u4e3b\u673a\u540d\u767b\u5f55\u7740)\u3002 */
        fun loggedIn(registry: List<SiteEntry>, host: String): Boolean {
            val site = siteKey(host)
            return registry.any { it.loggedInByUser && siteKey(it.host) == site }
        }

        /** [host] \u6240\u5728\u7684\u7f51\u7ad9\u5728\u4e0d\u5728 [sites] \u91cc\u3002 */
        fun contains(sites: List<FavoriteSite>, host: String): Boolean {
            val site = siteKey(host)
            return sites.any { siteKey(it.host) == site }
        }
    }
}
