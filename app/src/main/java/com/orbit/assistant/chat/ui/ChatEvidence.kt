package com.orbit.assistant.chat.ui

import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.i18n.trPlural
import com.orbit.assistant.core.run.record.RunEvent
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * \u7ed3\u679c\u5361\u7247\u4e0a\u7684\u56de\u7b54\u548c\u4f9d\u636e\u6587\u5b57,\u53ea\u4ece\u8fd9\u91cc\u53d6\u3002\u65b0\u7684\u56de\u7b54\u4e0d\u5e26\u4f9d\u636e\u6bb5(\u6765\u6e90\u7531\u4ee3\u7801\u4ece\u8bc1\u636e\u8d26\u672c\u91cc\u627e,\u89c1 [evidenceSource]);
 * \u65e7\u7684\u8fd0\u884c\u8bb0\u5f55\u3001\u5bf9\u8bdd\u6587\u4ef6\u91cc\u6a21\u578b\u81ea\u5df1\u5199\u5728\u672b\u5c3e\u7684\u300c\u4f9d\u636e:\u300d\u6bb5\u7167\u65e7\u62c6\u51fa\u6765\u3002[evidence] \u7ed9\u4e86\u5c31\u76f4\u63a5\u7528\u3002
 */
fun answerParts(answer: String, evidence: String? = null): Pair<String, String?> =
    evidence?.trim()?.takeIf { it.isNotEmpty() }?.let { answer.trim() to it } ?: splitEvidence(answer)

/**
 * \u56de\u7b54\u7684\u6765\u6e90:\u6240\u5728\u7684 App \u6216\u7f51\u7ad9([place],\u4e0d\u77e5\u9053\u65f6\u4e3a null)\u3001\u76f8\u5173\u7684\u753b\u9762\u7f16\u53f7,\u548c\u9010\u6761\u7684\u8bf4\u660e([items],\u300c\u7b2c 3 \u6b65 · 12306 · \u8f66\u6b21\u67e5\u8be2\u300d)\u3002
 * \u4ece\u8fd0\u884c\u8bb0\u5f55\u91cc\u53d6:\u6709\u4ee3\u7801\u8bb0\u4e0b\u7684\u6765\u6e90(sources \u4e8b\u4ef6)\u5c31\u7528\u5b83;\u65e7\u8bb0\u5f55\u7528\u6700\u540e\u5b58\u4e0b\u753b\u9762\u7684\u90a3\u4e00\u6b65\u3002
 */
data class EvidenceSource(val place: String?, val screenshots: List<Int>, val items: List<String> = emptyList())

/** \u89c1 [EvidenceSource];[appLabel] \u628a\u5305\u540d\u6362\u6210 App \u540d,\u7f51\u7ad9\u548c\u7f51\u5740\u663e\u793a\u57df\u540d\u3002 */
fun evidenceSource(events: List<RunEvent>, appLabel: (String) -> String = { it }): EvidenceSource {
    events.filterIsInstance<RunEvent.Sources>().lastOrNull()?.items?.takeIf { it.isNotEmpty() }?.let { list ->
        fun where(p: String?) = p?.let { placeLabel(it, appLabel) }
        val items = list.map { s -> listOfNotNull(tr(R.string.step_number, s.step), where(s.place), s.title).joinToString(" · ") }
        return EvidenceSource(list.asReversed().firstNotNullOfOrNull { where(it.place) }, list.flatMap { it.mediaIds }.distinct(), items)
    }
    val shots = events.filterIsInstance<RunEvent.Media>()
    val lastStep = shots.maxOfOrNull { it.step } ?: return EvidenceSource(null, emptyList())
    val final = shots.filter { it.step == lastStep }
    val place = shots.lastOrNull { it.place != null }?.place?.let { if (it.startsWith(SITE_PREFIX)) it.removePrefix(SITE_PREFIX) else appLabel(it) }
    return EvidenceSource(place, final.map { it.mediaId }.distinct())
}

/** \u8fd0\u884c\u8bb0\u5f55\u91cc\u7f51\u9875\u90a3\u4e00\u5c4f\u7684\u300c\u5730\u65b9\u300d\u5199\u6210\u300c\u7f51\u7ad9 <\u57df\u540d>\u300d\u3002 */
internal const val SITE_PREFIX = "\u7f51\u7ad9 "

/** \u6765\u6e90\u91cc\u7684\u5730\u65b9:\u300c\u7f51\u7ad9 \u57df\u540d\u300d\u548c\u7f51\u5740\u663e\u793a\u57df\u540d,\u5305\u540d\u6362\u6210 App \u540d,\u522b\u7684(\u547d\u4ee4\u3001\u6587\u4ef6)\u539f\u6837\u3002 */
private fun placeLabel(place: String, appLabel: (String) -> String): String = when {
    place.startsWith(SITE_PREFIX) -> place.removePrefix(SITE_PREFIX)
    place.startsWith("http://") || place.startsWith("https://") -> runCatching { java.net.URI(place).host }.getOrNull() ?: place
    com.orbit.assistant.core.tool.PACKAGE_NAME_RE.matches(place) -> appLabel(place)
    else -> place
}

/** \u300c\u6765\u6e90\u300d\u90a3\u4e00\u884c:\u300c\u6765\u6e90 · 12306 · 2 \u5f20\u622a\u56fe\u300d;\u6ca1\u6709\u5730\u65b9\u3001\u6ca1\u6709\u622a\u56fe\u65f6\u7701\u6389\u90a3\u4e00\u6bb5\u3002 */
fun sourceLabel(source: EvidenceSource?): String = listOfNotNull(
    tr(R.string.source_label), source?.place, source?.screenshots?.size?.takeIf { it > 0 }?.let { trPlural(R.plurals.screenshots, it) },
).joinToString(" · ")

/**
 * \u628a\u7b54\u6848\u62c6\u6210\u300c\u7ed3\u8bba\u300d\u548c\u300c\u4f9d\u636e\u300d\u3002\u65e7\u7684\u8fd0\u884c\u8bb0\u5f55\u3001\u5bf9\u8bdd\u6587\u4ef6\u91cc,\u56de\u7b54\u7684\u6700\u540e\u4e00\u884c\u4ee5\u300c\u4f9d\u636e:\u300d\u5f00\u5934;
 * \u6a21\u578b\u4e0d\u4e00\u5b9a\u7167\u505a,\u6240\u4ee5\u4e5f\u8ba4\u300c\u8bc1\u636e / \u6765\u6e90\u300d\u548c\u53e5\u672b\u63a5\u7740\u5199\u7684\u60c5\u51b5,\u4e4b\u540e\u7684\u90fd\u7b97\u4f9d\u636e\u3002
 * \u8ba4\u4e0d\u51fa\u6765\u65f6\u6574\u6bb5\u90fd\u662f\u7ed3\u8bba,\u56de\u7b54\u4e0b\u9762\u4e0d\u653e\u300c\u6765\u6e90\u300d\u3002
 */
fun splitEvidence(answer: String): Pair<String, String?> {
    val m = EVIDENCE.find(answer) ?: return answer.trim() to null
    val evidence = answer.substring(m.range.last + 1).trim()
    val main = answer.substring(0, m.range.first + m.groupValues[1].length).trim()
    if (evidence.isEmpty() || main.isEmpty()) return answer.trim() to null
    return main to evidence
}

// \u6bb5\u9996\u6216\u53e5\u672b\u6807\u70b9\u4e4b\u540e,\u53ef\u5e26 markdown \u7684 **\u3001#\u3001- \u7b49\u524d\u7f00
private val EVIDENCE = Regex("""(^|\n|[\u3002.!\uff01?\uff1f]\s*)[\s*#>\-]*\**(?:\u4f9d\u636e|\u8bc1\u636e|\u6765\u6e90)\**\s*[:\uff1a]\**""")
