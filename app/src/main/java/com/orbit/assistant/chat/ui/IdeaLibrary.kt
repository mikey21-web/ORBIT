package com.orbit.assistant.chat.ui

import android.content.Context
import org.json.JSONObject
import java.util.Locale
import kotlin.random.Random

/**
 * \u7a7a\u5bf9\u8bdd\u5e95\u90e8\u4e24\u6761\u6eda\u52a8\u6761\u7684\u6848\u4f8b\u5e93(`assets/chat/empty_ideas.json`)\u3002\u6309\u754c\u9762\u8bed\u8a00\u5404\u4e00\u5957:
 * \u4e2d\u6587\u754c\u9762\u7528\u56fd\u5185 App \u7684\u90a3\u5957(\u7b80\u4f53\u3001\u7e41\u4f53\u4e24\u79cd\u5199\u6cd5),\u5176\u4ed6\u8bed\u8a00\u7528\u6d77\u5916 App \u7684\u90a3\u5957,\u6587\u5b57\u662f\u8be5\u8bed\u8a00\u7684\u3002
 * \u6bcf\u6761\u7ed1\u5b9a\u5177\u4f53 App \u7684\u5305\u540d,\u624b\u673a\u4e0a\u88c5\u4e86\u624d\u663e\u793a,\u56fe\u6807\u7528\u90a3\u4e2a App \u81ea\u5df1\u7684\u3002
 */
internal object IdeaLibrary {
    private const val ASSET_PATH = "chat/empty_ideas.json"

    /** \u4e00\u6761\u6848\u4f8b:\u573a\u666f(\u5403\u559d\u3001\u8d2d\u7269……,\u53ea\u7528\u6765\u628a\u540c\u7c7b\u9519\u5f00)\u3001\u80fd\u63a5\u5b83\u7684\u5305\u540d(\u6309\u5148\u540e\u53d6\u7b2c\u4e00\u4e2a\u88c5\u4e86\u7684)\u3001\u8fd9\u6761\u8bdd\u3002 */
    data class Entry(val scene: String, val packages: List<String>, val text: String)

    @Volatile private var cached: JSONObject? = null

    fun load(context: Context, locale: Locale): List<Entry> = runCatching {
        val root = cached ?: JSONObject(context.assets.open(ASSET_PATH).use { it.readBytes().toString(Charsets.UTF_8) }).also { cached = it }
        val (set, key) = setFor(locale)
        val list = root.getJSONArray(set)
        (0 until list.length()).mapNotNull { i ->
            val e = list.getJSONObject(i)
            val texts = e.getJSONObject("text")
            val text = texts.optString(key).ifEmpty { texts.optString(if (set == "zh") "zh-Hans" else "en") }
            val pkgs = e.getJSONArray("packages").let { a -> (0 until a.length()).map(a::getString) }
            text.takeIf { it.isNotEmpty() }?.let { Entry(e.getString("scene"), pkgs, it) }
        }
    }.getOrDefault(emptyList())

    /** \u754c\u9762\u8bed\u8a00 → (\u7528\u54ea\u5957, \u53d6\u54ea\u79cd\u6587\u5b57)\u3002\u4e2d\u6587\u770b\u6587\u5b57\u4f53\u7cfb\u6216\u5730\u533a\u5206\u7b80\u7e41;\u5370\u5c3c\u8bed\u8001\u5199\u6cd5 in \u5f53 id\u3002 */
    internal fun setFor(locale: Locale): Pair<String, String> {
        val lang = locale.language.let { if (it == "in") "id" else it }
        if (lang == "zh") {
            val hant = locale.script == "Hant" || (locale.script.isEmpty() && locale.country in setOf("TW", "HK", "MO"))
            return "zh" to (if (hant) "zh-Hant" else "zh-Hans")
        }
        return "intl" to lang
    }

    /**
     * \u6392\u6210\u4e24\u6761:\u6bcf\u4e2a\u573a\u666f\u5185\u90e8\u6253\u4e71,\u573a\u666f\u4e4b\u95f4\u8f6e\u6d41\u53d6\u4e00\u6761(\u540c\u7c7b\u4e0d\u6328\u7740),
     * \u518d\u4e00\u6761\u7ed9\u7b2c\u4e00\u884c\u3001\u4e00\u6761\u7ed9\u7b2c\u4e8c\u884c\u3002[random] \u6bcf\u6b21\u6253\u5f00\u5bf9\u8bdd\u6362\u4e00\u4e2a,\u987a\u5e8f\u5e38\u770b\u5e38\u65b0\u3002
     */
    internal fun <T> arrange(items: List<T>, scene: (T) -> String, random: Random): List<List<T>> {
        val groups = items.groupBy(scene).values.map { it.shuffled(random).toMutableList() }.shuffled(random)
        val woven = buildList {
            while (groups.any { it.isNotEmpty() }) groups.forEach { g -> if (g.isNotEmpty()) add(g.removeAt(0)) }
        }
        return listOf(woven.filterIndexed { i, _ -> i % 2 == 0 }, woven.filterIndexed { i, _ -> i % 2 == 1 }).filter { it.isNotEmpty() }
    }
}
