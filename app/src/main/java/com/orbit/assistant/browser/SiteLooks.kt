package com.orbit.assistant.browser

import com.orbit.assistant.core.cap.web.WebUrlPolicy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.File

/**
 * \u4e00\u4e2a\u7f51\u7ad9\u5728\u6d4f\u89c8\u5668\u9875\u4e0a\u7684\u6837\u5b50:\u540d\u5b57([name],\u8bfb\u4e0d\u5230\u4e3a null)\u548c\u5b83\u7684\u6765\u5386([rank],\u89c1 [SiteNames]),
 * \u7f51\u7ad9\u56fe\u6807\u5b58\u4e0b\u7684\u65f6\u95f4([iconAtMs],\u6ca1\u6709\u56fe\u6807\u4e3a null;\u754c\u9762\u6309\u5b83\u5224\u65ad\u8981\u4e0d\u8981\u91cd\u8bfb\u56fe\u6807\u6587\u4ef6)\u3002
 */
data class SiteLook(val name: String?, val rank: Int, val iconAtMs: Long?)

/** \u754c\u9762\u4e0a\u753b\u4e00\u4e2a\u7f51\u7ad9\u8981\u7684\u5168\u90e8:\u540d\u5b57\u3001\u540d\u5b57\u7684\u7b2c\u4e00\u4e2a\u5b57\u3001\u5e95\u8272(\u6ca1\u6709\u56fe\u6807\u65f6\u7528)\u3001\u56fe\u6807\u6587\u4ef6\u548c\u5b83\u7684\u7248\u672c\u3002 */
data class SiteFace(val host: String, val name: String, val initial: String, val color: Long, val icon: File?, val iconAtMs: Long)

/**
 * \u7f51\u7ad9\u7684\u540d\u5b57\u548c\u56fe\u6807:\u7528\u6237\u5728\u6d4f\u89c8\u5668\u9875\u91cc\u6253\u5f00\u7f51\u9875\u65f6\u8bb0\u4e0b(\u540d\u5b57\u53d6\u81ea\u9875\u9762,\u56fe\u6807\u53d6\u81ea WebView \u6536\u5230\u7684\u7f51\u7ad9\u56fe\u6807),\u7ed9\u300c\u5e38\u7528\u7f51\u7ad9\u300d\u300c\u6700\u8fd1\u6253\u5f00\u300d\u7528\u3002
 * \u6309\u4e3b\u673a\u540d\u8bb0;\u540c\u65f6\u8bb0\u5230\u53ef\u6ce8\u518c\u57df\u540d\u4e0a(\u90a3\u8fb9\u8fd8\u6ca1\u6709\u66f4\u597d\u7684\u65f6),\u540c\u4e00\u7f51\u7ad9\u522b\u7684\u5b50\u57df\u540d\u7684\u9875\u9762\u4e5f\u8ba4\u5f97\u3002
 * \u540d\u5b57\u5b58\u5728 App \u79c1\u6709\u76ee\u5f55\u7684\u4e00\u4e2a JSON \u6587\u4ef6\u91cc,\u56fe\u6807\u662f\u65c1\u8fb9 icons \u76ee\u5f55\u91cc\u7684 PNG;\u6587\u4ef6\u574f\u4e86\u5c31\u4ece\u7a7a\u8868\u91cd\u65b0\u5f00\u59cb\u3002
 */
class SiteLooks(dir: File, private val clock: () -> Long = System::currentTimeMillis) {
    private val file = File(dir, FILE)
    private val iconDir = File(dir, ICONS)
    private val _entries = MutableStateFlow(load())

    /** \u4e3b\u673a\u540d → \u6837\u5b50\u3002 */
    val entries: StateFlow<Map<String, SiteLook>> = _entries.asStateFlow()

    /** \u8bb0\u4e0b\u9875\u9762\u7ed9\u51fa\u7684\u540d\u5b57:\u6765\u5386\u4e0d\u6bd4\u5df2\u6709\u7684\u5dee\u624d\u6362\u3002 */
    @Synchronized
    fun named(host: String, name: String, rank: Int) {
        val n = name.trim().takeIf { it.isNotEmpty() } ?: return
        var map = _entries.value
        keys(host).forEachIndexed { i, h ->
            val cur = map[h]
            // \u4e3b\u673a\u540d\u672c\u8eab:\u540c\u6837\u53ef\u9760\u7684\u65b0\u540d\u5b57\u4e5f\u6362;\u53ef\u6ce8\u518c\u57df\u540d:\u53ea\u5728\u66f4\u53ef\u9760\u65f6\u6362(\u522b\u7684\u5b50\u57df\u540d\u7684\u9875\u9762\u4e0d\u62a2\u9996\u9875\u7684\u540d\u5b57)
            val replace = cur?.name == null || (if (i == 0) rank >= cur.rank else rank > cur.rank)
            if (replace && cur?.name != n) map = map + (h to SiteLook(n, rank, cur?.iconAtMs))
        }
        if (map != _entries.value) save(map)
    }

    /**
     * \u56fe\u6807\u5199\u8fdb [iconFile] \u4e4b\u524d\u5148\u95ee\u8fd9\u91cc:\u8981\u5b58\u5230\u54ea\u4e9b\u4e3b\u673a\u540d\u4e0a\u3002\u4e3b\u673a\u540d\u672c\u8eab\u6ca1\u6709\u56fe\u6807\u3001\u6216\u5b58\u4e86\u8d85\u8fc7 [ICON_REFRESH_MS] \u65f6\u5b58;
     * \u53ef\u6ce8\u518c\u57df\u540d\u8fd8\u6ca1\u6709\u56fe\u6807\u65f6\u4e5f\u5b58\u4e00\u4efd\u3002\u6bcf\u6253\u5f00\u4e00\u9875\u90fd\u4f1a\u6536\u5230\u56fe\u6807,\u8fd9\u6837\u4e0d\u4f1a\u6bcf\u6b21\u90fd\u91cd\u5199\u3002
     */
    @Synchronized
    fun iconTargets(host: String): List<String> = keys(host).filterIndexed { i, h ->
        val at = _entries.value[h]?.iconAtMs
        at == null || (i == 0 && clock() - at >= ICON_REFRESH_MS)
    }

    /** \u8fd9\u4e2a\u4e3b\u673a\u540d\u7684\u56fe\u6807\u6587\u4ef6(\u53ef\u80fd\u8fd8\u4e0d\u5b58\u5728)\u3002 */
    fun iconFile(host: String): File = File(iconDir, "${host.lowercase()}.png")

    /** \u56fe\u6807\u5df2\u7ecf\u5199\u8fdb [iconFile]\u3002 */
    @Synchronized
    fun iconSaved(host: String) {
        val h = host.lowercase()
        val cur = _entries.value[h]
        save(_entries.value + (h to SiteLook(cur?.name, cur?.rank ?: 0, clock())))
    }

    /** \u753b\u8fd9\u4e2a\u7f51\u7ad9\u8981\u7684\u6837\u5b50:\u5148\u627e\u4e3b\u673a\u540d\u672c\u8eab,\u518d\u627e\u53ef\u6ce8\u518c\u57df\u540d;\u90fd\u6ca1\u6709\u65f6\u540d\u5b57\u3001\u5e95\u8272\u6309\u4e3b\u673a\u540d\u63a8\u3002 */
    fun face(host: String): SiteFace = faceOf(host, _entries.value, ::iconFile)

    @Synchronized
    fun clear() {
        iconDir.listFiles()?.forEach { it.delete() }
        save(emptyMap())
    }

    private fun load(): Map<String, SiteLook> {
        if (!file.isFile) return emptyMap()
        return try {
            (Json.parseToJsonElement(file.readText()) as? JsonObject)?.mapNotNull { (h, e) ->
                val o = e as? JsonObject ?: return@mapNotNull null
                val rank = (o["rank"] as? JsonPrimitive)?.intOrNull ?: 0
                // \u65e9\u5148\u6309\u522b\u7684\u9875\u9762\u7684\u6807\u9898\u8d77\u7684\u540d\u5b57\u53ef\u80fd\u662f\u9519\u7684(\u89c1 SiteNames):\u4e22\u6389,\u7b49\u9996\u9875\u6216\u58f0\u660e\u7684\u7f51\u7ad9\u540d\u91cd\u65b0\u8d77
                val name = (o["name"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { rank >= SiteNames.RANK_HOME_TITLE }
                h to SiteLook(name, if (name == null) 0 else rank, (o["iconAt"] as? JsonPrimitive)?.longOrNull)
            }?.toMap().orEmpty()
        } catch (e: SerializationException) {
            emptyMap()
        }
    }

    private fun save(map: Map<String, SiteLook>) {
        _entries.value = map
        file.parentFile?.mkdirs()
        val json = JsonObject(map.mapValues { (_, l) ->
            buildJsonObject {
                l.name?.let { put("name", it) }
                put("rank", l.rank)
                l.iconAtMs?.let { put("iconAt", it) }
            }
        }).toString()
        // \u5148\u5199\u4e34\u65f6\u6587\u4ef6\u518d\u6539\u540d,\u5199\u5230\u4e00\u534a\u88ab\u6740\u4e0d\u4f1a\u7559\u4e0b\u534a\u4e2a\u6587\u4ef6
        val tmp = File(file.parentFile, "$FILE.tmp")
        tmp.writeText(json)
        if (!tmp.renameTo(file)) {
            file.writeText(json)
            tmp.delete()
        }
    }

    companion object {
        private const val FILE = "browser_sites.json"
        private const val ICONS = "browser_icons"
        /** \u540c\u4e00\u4e3b\u673a\u540d\u7684\u56fe\u6807\u9694\u8fd9\u4e48\u4e45\u624d\u91cd\u5b58\u4e00\u6b21(\u7f51\u7ad9\u6362\u4e86\u56fe\u6807\u65f6\u8ddf\u4e0a)\u3002 */
        const val ICON_REFRESH_MS = 24L * 60 * 60 * 1000

        /** \u4e3b\u673a\u540d\u672c\u8eab,\u518d\u52a0\u4e0a\u5b83\u7684\u53ef\u6ce8\u518c\u57df\u540d(\u4e0d\u540c\u65f6)\u3002 */
        fun keys(host: String): List<String> {
            val h = host.trim().lowercase().removePrefix("www.")
            if (h.isEmpty()) return emptyList()
            val site = WebUrlPolicy.registrable(h)
            return if (site == null || site == h) listOf(h) else listOf(h, site)
        }

        fun faceOf(host: String, looks: Map<String, SiteLook>, iconFile: (String) -> File?): SiteFace {
            val found = keys(host).mapNotNull { looks[it] }
            val name = found.firstNotNullOfOrNull { it.name } ?: SiteNames.fallback(host)
            val iconKey = keys(host).firstOrNull { looks[it]?.iconAtMs != null }
            return SiteFace(
                host, name, SiteNames.initial(name), SiteTiles.color(host),
                iconKey?.let(iconFile), iconKey?.let { looks[it]?.iconAtMs } ?: 0L,
            )
        }
    }
}

/**
 * \u7f51\u7ad9\u7684\u540d\u5b57\u4ece\u54ea\u6765,\u8d8a\u53ef\u9760 [rank] \u8d8a\u5927:\u9875\u9762\u58f0\u660e\u7684\u7f51\u7ad9\u540d(og:site_name\u3001application-name)\u6700\u53ef\u9760;
 * \u9996\u9875\u7684\u6807\u9898\u6b21\u4e4b(\u591a\u534a\u4ee5\u7f51\u7ad9\u540d\u5f00\u5934)\u3002\u522b\u7684\u9875\u9762\u7684\u6807\u9898\u4e0d\u62ff\u6765\u8d77\u540d:\u91cc\u9762\u54ea\u4e00\u6bb5\u662f\u7f51\u7ad9\u540d\u8bf4\u4e0d\u51c6,\u767b\u5f55\u3001\u51fa\u9519\u8fd9\u7c7b\u9875\u9762\u7684\u6807\u9898
 * \u672b\u6bb5\u5e38\u662f\u300c\u7edf\u4e00\u767b\u5f55\u300d\u4e4b\u7c7b\u7684\u9875\u9762\u540d,\u4f1a\u628a\u7f51\u7ad9\u6539\u9519\u540d\u3002\u90fd\u6ca1\u6709\u65f6\u7528\u4e3b\u673a\u540d\u63a8\u4e00\u4e2a\u3002
 */
object SiteNames {
    const val RANK_DECLARED = 3
    /** \u6765\u5386\u4f4e\u4e8e\u5b83\u7684\u540d\u5b57(\u65e9\u5148\u6309\u522b\u7684\u9875\u9762\u7684\u6807\u9898\u8bb0\u4e0b\u7684)\u4e0d\u518d\u7528,\u8bfb\u8fdb\u6765\u65f6\u4e22\u6389(\u89c1 [SiteLooks])\u3002 */
    const val RANK_HOME_TITLE = 2
    /** \u540d\u5b57\u592a\u957f\u65f6\u622a\u5230\u8fd9\u4e48\u591a\u5b57(\u7f51\u683c\u91cc\u4e00\u683c\u653e\u4e0d\u4e0b\u66f4\u591a)\u3002 */
    const val MAX_LEN = 12

    /** \u6807\u9898\u91cc\u7f51\u7ad9\u540d\u548c\u9875\u9762\u540d\u4e4b\u95f4\u5e38\u7528\u7684\u5206\u9694:\u4e24\u8fb9\u5e26\u7a7a\u683c\u7684\u6a2a\u7ebf\u3001\u5192\u53f7,\u6216\u7ad6\u7ebf\u3001\u4e0b\u5212\u7ebf\u3001\u95f4\u9694\u53f7\u3002 */
    private val SEPARATORS = Regex("""\s+[-–—:\uff1a]\s+|\s*[|\uff5c_·•]\s*""")

    /** \u4ece\u9875\u9762\u4e0a\u8bfb\u5230\u7684\u4e1c\u897f\u9009\u4e00\u4e2a\u540d\u5b57\u548c\u5b83\u7684\u6765\u5386:\u58f0\u660e\u7684\u7f51\u7ad9\u540d,\u6216\u9996\u9875\u6807\u9898\u7684\u7b2c\u4e00\u6bb5;\u9009\u4e0d\u51fa\u4e3a null\u3002 */
    fun pick(declared: String?, title: String?, homePage: Boolean): Pair<String, Int>? {
        clean(declared)?.let { return it to RANK_DECLARED }
        if (!homePage) return null
        val first = title?.split(SEPARATORS)?.firstNotNullOfOrNull(::clean) ?: return null
        return first to RANK_HOME_TITLE
    }

    /** \u5728\u9875\u9762\u4e3b\u6846\u67b6\u91cc\u8bfb\u7f51\u7ad9\u540d\u548c\u6807\u9898\u7684\u53ea\u8bfb\u811a\u672c,\u7ed3\u679c\u662f {site, title} \u7684 JSON(\u7ecf evaluateJavascript \u518d\u5305\u4e00\u5c42\u5b57\u7b26\u4e32)\u3002 */
    val SCRIPT = """(function(){try{function m(s){var e=document.querySelector(s);return e&&e.content?String(e.content):'';}
return JSON.stringify({site:m('meta[property="og:site_name"]')||m('meta[name="application-name"]')||m('meta[name="apple-mobile-web-app-title"]'),title:String(document.title||'')});}catch(x){return null;}})()"""

    /** \u89e3\u6790 [SCRIPT] \u7684\u7ed3\u679c:(\u58f0\u660e\u7684\u7f51\u7ad9\u540d, \u6807\u9898);\u8bfb\u4e0d\u51fa\u4e3a null\u3002 */
    fun parse(raw: String?): Pair<String?, String?>? {
        val inner = runCatching { (Json.parseToJsonElement(raw ?: return null) as? JsonPrimitive)?.takeIf { it.isString }?.content }.getOrNull() ?: return null
        val o = runCatching { Json.parseToJsonElement(inner) as? JsonObject }.getOrNull() ?: return null
        fun str(k: String) = (o[k] as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }
        return str("site") to str("title")
    }

    /** \u8def\u5f84\u662f\u7a7a\u6216 / \u65f6\u7b97\u9996\u9875\u3002 */
    fun isHomePage(url: String): Boolean {
        val path = runCatching { java.net.URI(url.trim()).rawPath }.getOrNull().orEmpty()
        return path.isEmpty() || path == "/"
    }

    /** \u6ca1\u6709\u8bfb\u5230\u540d\u5b57\u65f6:\u53ef\u6ce8\u518c\u57df\u540d\u53bb\u6389\u540e\u7f00(shop.example.com → example);IP \u7b49\u539f\u6837\u3002 */
    fun fallback(host: String): String {
        val h = host.trim().lowercase().removePrefix("www.")
        if ('.' !in h || h.startsWith("[") || h.all { it.isDigit() || it == '.' }) return h
        WebUrlPolicy.registrable(h)?.let { return it.substringBefore('.') }
        return h.substringBeforeLast('.')
    }

    /** \u540d\u5b57\u7684\u7b2c\u4e00\u4e2a\u5b57(\u897f\u6587\u5927\u5199)\u3002 */
    fun initial(name: String): String {
        val cp = name.trim().codePointAt0() ?: return "?"
        return String(Character.toChars(cp)).uppercase()
    }

    private fun String.codePointAt0(): Int? = if (isEmpty()) null else codePointAt(0)

    private fun clean(s: String?): String? {
        val t = s?.replace(Regex("\\s+"), " ")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return if (t.length > MAX_LEN) t.take(MAX_LEN).trimEnd() else t
    }
}

/** \u6ca1\u6709\u56fe\u6807\u65f6\u7f51\u7ad9\u65b9\u5757\u7684\u5e95\u8272:\u6309\u4e3b\u673a\u540d(\u4e0d\u8ba1 www)\u56fa\u5b9a\u9009\u4e00\u4e2a,\u540c\u4e00\u7f51\u7ad9\u6bcf\u6b21\u90fd\u4e00\u6837\u3002 */
object SiteTiles {
    /** \u6df1\u6d45\u8272\u4e0b\u90fd\u538b\u5f97\u4f4f\u767d\u5b57\u7684\u51e0\u79cd\u989c\u8272(ARGB)\u3002 */
    val PALETTE = listOf(
        0xFFE5533D, 0xFFF08A24, 0xFFC9A100, 0xFF2E9E5B, 0xFF16A0A0,
        0xFF2F7DE1, 0xFF5B5BD6, 0xFF9A4FD0, 0xFFD6457F, 0xFF6B7280,
    )

    fun color(host: String): Long {
        val key = host.trim().lowercase().removePrefix("www.")
        // FNV-1a:\u76f8\u8fd1\u7684\u4e3b\u673a\u540d\u4e5f\u5206\u5f97\u5f00,\u6bcf\u6b21\u8fd0\u884c\u7ed3\u679c\u4e00\u6837
        var h = 0x811C9DC5.toInt()
        for (ch in key) h = (h xor ch.code) * 0x01000193
        return PALETTE[Math.floorMod(h, PALETTE.size)]
    }
}
