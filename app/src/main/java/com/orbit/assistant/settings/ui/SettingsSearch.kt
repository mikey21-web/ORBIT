package com.orbit.assistant.settings.ui

import androidx.annotation.StringRes
import java.text.Normalizer

/** \u641c\u7d22\u7ed3\u679c\u70b9\u5f00\u540e\u53bb\u54ea:\u8bbe\u7f6e\u91cc\u7684\u4e00\u4e2a\u5b50\u9875,\u6216\u4ea4\u7ed9\u8bbe\u7f6e\u5916\u9762\u6253\u5f00\u7684\u9875\u9762\u4e0e\u5f39\u7a97\u3002 */
internal sealed interface SettingsDestination {
    data class Page(val page: SettingsPage) : SettingsDestination
    data object Models : SettingsDestination
    data object Plans : SettingsDestination
    data object Files : SettingsDestination
    data object Personal : SettingsDestination
    data object Personas : SettingsDestination
    data object Memory : SettingsDestination
    data object AutoArchive : SettingsDestination
    data object About : SettingsDestination

    data object OrbitSystems : SettingsDestination
}

/** \u53ea\u5728\u67d0\u79cd\u80fd\u529b\u6216\u5f00\u5173\u5728\u65f6\u624d\u51fa\u73b0\u7684\u5165\u53e3;\u548c\u8bbe\u7f6e\u91cc\u5bf9\u5e94\u90a3\u4e00\u884c\u7684\u663e\u793a\u6761\u4ef6\u4e00\u4e00\u5bf9\u5e94\u3002 */
internal enum class SettingsRequirement {
    /** \u7cfb\u7edf\u7248\u672c\u591f\u5185\u7f6e\u52a9\u624b\u7528(\u300c\u6062\u590d\u4e0e\u4fee\u590d\u300d\u300c\u517c\u5bb9\u6027\u81ea\u68c0\u300d)\u3002 */
    Recovery,
    /** \u8fd9\u53f0\u624b\u673a\u652f\u6301\u6587\u4ef6\u4e0e\u8ba1\u7b97\u73af\u5883\u3002 */
    Sandbox,
    /** \u5916\u90e8 MCP \u670d\u52a1\u5668\u8bbe\u7f6e\u63a5\u8fdb\u6765\u4e86\u3002 */
    McpServers,
    /** \u624b\u673a\u4e0a\u6709 su\u3002 */
    Root,
    /** \u8c03\u8bd5\u7248\u4e0e\u6027\u80fd\u6d4b\u8bd5\u7248\u624d\u6709\u7684\u5f00\u53d1\u8005\u9009\u9879\u3002 */
    Developer,
    /** \u300c\u4e2a\u4eba\u52a9\u624b\u8bbe\u4e3a\u9996\u5c4f\u300d\u6253\u5f00\u7740\u3002 */
    PersonalStart,
    Personas,
    Memory,
}

/**
 * \u4e00\u6761\u641c\u7d22\u6761\u76ee:\u7a33\u5b9a\u7684 [id]\u3001\u70b9\u5f00\u53bb\u7684 [destination]\u3001\u6807\u9898\u548c\u5b83\u6240\u5728\u4f4d\u7f6e(\u7ec4\u540d\u3001\u4e0a\u7ea7\u9875)\u7684\u5b57\u7b26\u4e32\u8d44\u6e90\u3002
 * \u53ea\u5b58\u8d44\u6e90\u7f16\u53f7,\u663e\u793a\u4e0e\u5339\u914d\u65f6\u624d\u6309\u5f53\u524d\u754c\u9762\u8bed\u8a00\u53d6\u5b57,\u6362\u8bed\u8a00\u4e0d\u7528\u91cd\u5efa\u3002
 */
internal data class SettingsSearchEntry(
    val id: String,
    val destination: SettingsDestination,
    @StringRes val title: Int,
    val path: List<Int> = emptyList(),
    val requires: SettingsRequirement? = null,
)

/** \u4e00\u6761\u6761\u76ee\u6362\u6210\u5f53\u524d\u8bed\u8a00\u540e\u7684\u6837\u5b50:[path] \u662f\u300c\u7ec4 › \u4e0a\u7ea7\u9875\u300d\u8fde\u8d77\u6765\u7684\u4e00\u884c\u3002 */
internal data class SettingsSearchItem(val entry: SettingsSearchEntry, val title: String, val path: String)

/** \u4e00\u6761\u547d\u4e2d:\u6807\u9898\u548c\u4f4d\u7f6e\u91cc\u5404\u81ea\u8981\u9ad8\u4eae\u7684\u533a\u95f4(\u4e0b\u6807\u6307\u5411\u539f\u6587)\u3002 */
internal data class SettingsSearchHit(
    val item: SettingsSearchItem,
    val titleMatches: List<IntRange>,
    val pathMatches: List<IntRange>,
)

/**
 * \u5339\u914d\u4e0e\u6392\u5e8f:\u67e5\u8be2\u6309\u7a7a\u767d\u5207\u6210\u8bcd,\u6bcf\u4e2a\u8bcd\u90fd\u8981\u51fa\u73b0\u5728\u6807\u9898\u6216\u4f4d\u7f6e\u91cc\u3002
 * \u6392\u5e8f\u770b\u6bcf\u4e2a\u8bcd\u843d\u5728\u54ea:\u6807\u9898\u5f00\u5934\u3001\u6807\u9898\u91cc\u67d0\u4e2a\u8bcd\u7684\u5f00\u5934\u3001\u6807\u9898\u4e2d\u95f4\u3001\u53ea\u5728\u4f4d\u7f6e\u91cc,\u4f9d\u6b21\u9760\u540e;\u540c\u5206\u65f6\u6807\u9898\u77ed\u7684\u5728\u524d,\u518d\u6309\u767b\u8bb0\u987a\u5e8f\u3002
 * \u6bd4\u8f83\u524d\u628a\u5927\u5c0f\u5199\u548c\u62c9\u4e01\u5b57\u6bcd\u4e0a\u7684\u9644\u52a0\u7b26\u53f7\u53bb\u6389(\u8d8a\u5357\u8bed\u3001\u571f\u8033\u5176\u8bed\u3001\u897f\u8461\u8bed\u4e0d\u6253\u58f0\u8c03\u4e5f\u627e\u5f97\u5230),\u5176\u4ed6\u6587\u5b57\u539f\u6837\u6bd4\u8f83\u3002
 */
internal object SettingsSearch {
    fun search(items: List<SettingsSearchItem>, query: String): List<SettingsSearchHit> {
        val words = fold(query).split(WHITESPACE).filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        return items.mapNotNull { item -> score(item, words) }
            .sortedWith(compareBy<Pair<SettingsSearchHit, Int>> { it.second }.thenBy { it.first.item.title.length })
            .map { it.first }
    }

    private fun score(item: SettingsSearchItem, words: List<String>): Pair<SettingsSearchHit, Int>? {
        val title = fold(item.title)
        val path = fold(item.path)
        var total = 0
        for (w in words) {
            val at = title.indexOf(w)
            total += when {
                at == 0 -> 0
                at > 0 && wordStartIn(title, w) -> 1
                at > 0 -> 2
                path.contains(w) -> 3
                else -> return null
            }
        }
        return SettingsSearchHit(item, ranges(title, words), ranges(path, words)) to total
    }

    private fun wordStartIn(text: String, word: String): Boolean {
        var at = text.indexOf(word)
        while (at >= 0) {
            if (at == 0 || !text[at - 1].isLetterOrDigit()) return true
            at = text.indexOf(word, at + 1)
        }
        return false
    }

    /** [words] \u5728 [text] \u91cc\u51fa\u73b0\u7684\u6bcf\u4e00\u5904,\u91cd\u53e0\u6216\u76f8\u63a5\u7684\u5408\u5e76\u6210\u4e00\u6bb5\u3002 */
    private fun ranges(text: String, words: List<String>): List<IntRange> {
        val found = buildList {
            for (w in words) {
                var at = text.indexOf(w)
                while (at >= 0) {
                    add(at until at + w.length)
                    at = text.indexOf(w, at + 1)
                }
            }
        }.sortedBy { it.first }
        val merged = mutableListOf<IntRange>()
        for (r in found) {
            val last = merged.lastOrNull()
            if (last != null && r.first <= last.last + 1) merged[merged.lastIndex] = last.first..maxOf(last.last, r.last)
            else merged += r
        }
        return merged
    }

    /** \u9010\u5b57\u6298\u53e0\u6210\u5c0f\u5199\u3001\u53bb\u6389\u62c9\u4e01\u5b57\u6bcd\u7684\u9644\u52a0\u7b26\u53f7;\u957f\u5ea6\u4e0d\u53d8,\u547d\u4e2d\u7684\u4e0b\u6807\u53ef\u4ee5\u76f4\u63a5\u7528\u5728\u539f\u6587\u4e0a\u3002 */
    fun fold(text: String): String = buildString(text.length) { for (c in text) append(foldChar(c)) }

    private fun foldChar(c: Char): Char {
        if (c == 'đ' || c == 'Đ') return 'd'
        if (c == 'ı') return 'i'
        val base = Normalizer.normalize(c.toString(), Normalizer.Form.NFD)
        val stripped = if (base.length > 1 && base[0].code < LATIN_END && base.drop(1).all { Character.getType(it) == Character.NON_SPACING_MARK.toInt() }) base[0] else c
        return stripped.lowercaseChar()
    }

    private const val LATIN_END = 0x0250
    private val WHITESPACE = Regex("\\s+")
}
