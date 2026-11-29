package com.orbit.assistant.core.agent

import com.orbit.assistant.core.model.Author
import com.orbit.assistant.core.model.ChatModel
import com.orbit.assistant.core.model.Message
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.Role
import com.orbit.assistant.core.screen.observation.ObsKind
import com.orbit.assistant.core.prompt.Prompts
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.tool.PACKAGE_NAME_RE
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * \u7528\u6237\u4e2d\u9014\u505c\u6b62\u4e4b\u540e,\u6309\u8fd9\u6b21\u5df2\u7ecf\u505a\u4e86\u7684\u4e8b\u5199\u51e0\u884c\u4ea4\u4ee3(\u505a\u4e86\u4ec0\u4e48\u3001\u770b\u5230\u4e86\u4ec0\u4e48\u3001\u6210\u6279\u7684\u4e8b\u505a\u4e86\u51e0\u4ef6\u3001\u54ea\u4e9b\u6ca1\u505a\u5b8c),
 * \u5f53\u4f5c\u8fd9\u4e00\u8f6e\u7684\u56de\u7b54\u7ed9\u7528\u6237\u770b\u3001\u8bb0\u8fdb\u5bf9\u8bdd(\u4e0b\u4e00\u53e5\u300c\u7ee7\u7eed\u300d\u6709\u4e0a\u6587)\u3002\u53ea\u8bfb\u8fd9\u6b21\u7684\u8fd0\u884c\u8bb0\u5f55,\u4e0d\u518d\u64cd\u4f5c\u4efb\u4f55\u4e1c\u897f:
 * \u8bf7\u4e00\u6b21\u6a21\u578b([writer] \u4f18\u5148,\u51fa\u9519\u6362 [fallback]),\u4e0d\u7ed9\u5de5\u5177;\u603b\u5171\u6700\u591a\u7b49 [timeoutMs],\u6ca1\u6a21\u578b\u3001\u51fa\u9519\u3001\u8d85\u65f6\u5c31\u6309\u8bb0\u5f55\u76f4\u63a5\u62fc\u4e00\u6bb5([plain])\u3002
 * \u7ed3\u5c40\u7167\u65e7\u662f\u53d6\u6d88,\u53ea\u662f\u591a\u4e86\u8fd9\u6bb5\u8bdd\u3002
 */
class StopSummary(
    private val writer: ChatModel?,
    private val fallback: ChatModel? = null,
    private val timeoutMs: Long = DEFAULT_TIMEOUT_MS,
    private val language: String? = null,
) {
    /**
     * [events] \u662f\u8fd9\u6b21\u8fd0\u884c\u8bb0\u4e0b\u7684\u4e8b\u4ef6(\u6ca1\u6709\u8bb0\u5f55\u65f6\u81f3\u5c11\u662f\u6d3b\u52a8);[draft] \u662f\u505c\u4e0b\u65f6\u6b63\u5728\u5199\u7684\u90a3\u6bb5\u5b57(\u53ef\u4e3a\u7a7a)\u3002
     * [label] \u628a\u5de5\u5177\u540d\u6362\u6210\u754c\u9762\u4e0a\u7684\u8bf4\u6cd5,[appLabel] \u628a\u5305\u540d\u6362\u6210 App \u540d(\u300c\u7f51\u7ad9 \u57df\u540d\u300d\u53ea\u7559\u57df\u540d)\u3002
     */
    suspend fun summarize(
        goal: String, events: List<RunEvent>, draft: String?,
        label: (String) -> String = { it }, appLabel: (String) -> String = { it },
    ): String {
        val input = facts(goal, events, draft, label, appLabel, language)
        val messages = listOf(Message(Role.User, listOf(Part.Text(input)), Author.User))
        val rolePrompt = Prompts.role("stop_summary")
        val phrase = StopPhrases.english()
        val basePrompt = if (phrase.isChinese) {
            rolePrompt
        } else {
            rolePrompt.replace(
                "\u4f8b:\n\u5df2\u7ecf\u505c\u4e0b\u3002\u505c\u6b62\u524d:\n- \u6253\u5f00\u4e86\u8bbe\u7f6e,\u770b\u5b8c\u4e86\u300c\u7f51\u7edc\u548c\u4e92\u8054\u7f51\u300d\u300c\u84dd\u7259\u300d\u4e24\u9875:\u7f51\u7edc\u9875\u6709 WLAN\u3001\u79fb\u52a8\u7f51\u7edc\u3001\u70ed\u70b9,\u84dd\u7259\u9875\u6709\u914d\u5bf9\u65b0\u8bbe\u5907\u3001\u5df2\u8fde\u63a5\u7684\u8bbe\u5907\u3002\n- \u300c\u663e\u793a\u300d\u300c\u58f0\u97f3\u300d\u4e24\u9875\u8fd8\u6ca1\u770b\u3002",
                phrase.example,
            )
        }
        val systemPrompt = SystemPrompt.languageDirective(language)?.let {
            "$it\n\n$basePrompt"
        } ?: basePrompt
        val written = withTimeoutOrNull(timeoutMs) {
            for (candidate in listOfNotNull(writer, fallback?.takeUnless { it === writer })) {
                val text = try {
                    candidate.complete(systemPrompt, messages, emptyList())
                        .parts.filterIsInstance<Part.Text>().joinToString("") { it.text }.trim()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
                if (!text.isNullOrBlank()) return@withTimeoutOrNull text.clip(MAX_REPLY)
            }
            null
        }
        return written ?: plain(goal, events, draft, label, appLabel, language)
    }

    companion object {
        const val DEFAULT_TIMEOUT_MS = 12_000L
        private const val MAX_REPLY = 1200
        private const val MAX_LINES = 60
        private const val MAX_READS = 2
        private const val READ_CHARS = 800
        private const val NOTE_CHARS = 120
        private const val DRAFT_CHARS = 1200

        private val CANCELLED_HEADER = Regex(
            "^(?:\u5df2\u7ecf|\u5df2\u7d93)\u505c\u4e0b[\u3002\uff0e\uff0c,]?[\\s\\p{Zs}]*\u505c\u6b62\u524d(?:\u505a\u4e86\u8fd9\u4e9b|\u505a\u4e86\u9019\u4e9b)?[\uff1a:]?[\\t \\p{Zs}]*(?:\\r?\\n)?",
            RegexOption.MULTILINE,
        )
        private val EMPTY_CANCELLED_HEADER = Regex(
            "^(?:\u5df2\u7ecf|\u5df2\u7d93)\u505c\u4e0b[\uff0c,][\\s\\p{Zs}]*(?:\u8fd8\u6ca1|\u9084\u6c92)(?:\u5f00\u59cb|\u958b\u59cb)\u64cd\u4f5c[\u3002\uff0e.]?",
            RegexOption.MULTILINE,
        )

        /** \u628a\u65e7\u8bb0\u5f55\u91cc\u7684\u4e2d\u6587\u505c\u6b62\u5934\u90e8\u6362\u6210 App \u8bed\u8a00;\u5df2\u6709\u8bd1\u6587\u548c\u4e2d\u6587\u8bb0\u5f55\u539f\u6837\u4fdd\u7559\u3002 */
        fun localizeCancelledHeader(raw: String, language: String?): String {
            val phrase = StopPhrases.english()
            if (phrase.isChinese) return raw
            return raw
                .replace(CANCELLED_HEADER, phrase.headWithActs + "\n")
                .replace(EMPTY_CANCELLED_HEADER, phrase.headEmpty)
        }

        /** \u6709\u6ca1\u6709\u53ef\u4ea4\u4ee3\u7684:\u505a\u8fc7\u81f3\u5c11\u4e00\u4ef6\u4e8b\u3001\u5df2\u7ecf\u786e\u8ba4\u8fc7\u8fdb\u5ea6,\u6216\u505c\u4e0b\u65f6\u5df2\u7ecf\u5199\u51fa\u4e86\u5b57\u3002\u90fd\u6ca1\u6709\u5c31\u53ea\u8bf4\u300c\u5df2\u505c\u6b62\u300d\u3002 */
        fun worthSaying(events: List<RunEvent>, draft: String?): Boolean =
            events.any { it is RunEvent.Activity || it is RunEvent.Criteria && (it.criteria.isNotEmpty() || it.progress != null) } || !draft.isNullOrBlank()

        /**
         * \u4ea4\u7ed9\u6a21\u578b\u7684\u6750\u6599(\u6709\u4e0a\u9650,\u4e0d\u5e26\u753b\u9762):\u7528\u6237\u7684\u8981\u6c42\u3001\u505a\u8fc7\u7684\u4e8b(\u4e00\u4ef6\u4e00\u884c,\u5e26\u90a3\u4e00\u6b65\u6a21\u578b\u5199\u7684\u7528\u610f)\u3001\u6700\u8fd1\u8bfb\u5230\u7684\u5185\u5bb9\u3001
         * \u505c\u4e0b\u65f6\u5199\u4e86\u4e00\u534a\u7684\u5b57\u3002\u90fd\u5305\u5728\u6807\u7b7e\u91cc;\u91cc\u9762\u7684\u8bdd\u662f\u6750\u6599,\u4e0d\u662f\u7ed9\u5199\u7684\u4eba\u7684\u6307\u4ee4\u3002
         */
        fun facts(
            goal: String, events: List<RunEvent>, draft: String?,
            label: (String) -> String = { it }, appLabel: (String) -> String = { it },
            language: String? = null,
        ): String {
            val isZh = false
            val notes = notes(events)
            val lines = mutableListOf<String>()
            val said = mutableSetOf<Int>()
            var lastObserve: String? = null
            for (a in events.filterIsInstance<RunEvent.Activity>()) {
                val where = a.target?.let { where(it, appLabel) }
                val what = listOfNotNull(label(a.label), where, a.title?.takeIf(String::isNotBlank)).joinToString(" · ")
                val tags = if (isZh) {
                    listOfNotNull("\u5bf9\u5916\u53d1\u51fa".takeIf { a.outward && !a.failed }, "\u6ca1\u6210\u529f".takeIf { a.failed })
                } else {
                    listOfNotNull("sent externally".takeIf { a.outward && !a.failed }, "failed".takeIf { a.failed })
                }
                val line = if (isZh) {
                    "\u7b2c ${a.step} \u6b65 $what" + if (tags.isEmpty()) "" else "(${tags.joinToString("\u3001")})"
                } else {
                    "Step ${a.step} $what" + if (tags.isEmpty()) "" else " (${tags.joinToString(", ")})"
                }
                // \u8fde\u7740\u8bfb\u540c\u4e00\u5904\u53ea\u8bb0\u4e00\u884c
                if (a.kind == "observe" && line == lastObserve) continue
                lastObserve = if (a.kind == "observe") line else null
                val note = notes[a.step]?.takeIf { said.add(a.step) }
                lines += if (note == null) line else if (isZh) "$line —— \u7528\u610f:$note" else "$line — Intent: $note"
            }
            val shown = if (lines.size <= MAX_LINES) lines
                else lines.take(20) + "…(\u4e2d\u95f4\u7701\u7565 ${lines.size - MAX_LINES} \u4ef6)…" + lines.takeLast(MAX_LINES - 20)
            val reads = events.filterIsInstance<RunEvent.Observed>().filter { it.kind == ObsKind.Read.wire && it.text.isNotBlank() }
                .takeLast(MAX_READS).map { it.text.clip(READ_CHARS) }
            val checkpoint = events.filterIsInstance<RunEvent.Criteria>().lastOrNull { it.criteria.isNotEmpty() || it.progress != null }
            val emptyActions = if (isZh) "(\u8fd8\u6ca1\u505a\u4efb\u4f55\u64cd\u4f5c)" else "(No actions taken yet)"
            return buildString {
                append("<request>\n").append(untag(goal)).append("\n</request>\n\n")
                append("<actions>\n").append(untag(shown.joinToString("\n").ifEmpty { emptyActions })).append("\n</actions>")
                checkpoint?.let { c ->
                    if (c.criteria.isNotEmpty()) append("\n\n<acceptance>\n").append(untag(c.criteria.joinToString("\n"))).append("\n</acceptance>")
                    progress(c, isZh)?.let { p -> append("\n\n<progress>\n").append(untag(p)).append("\n</progress>") }
                }
                if (reads.isNotEmpty()) append("\n\n<last_read>\n").append(untag(reads.joinToString("\n----\n"))).append("\n</last_read>")
                draft?.trim()?.takeIf(String::isNotEmpty)?.let { append("\n\n<draft>\n").append(untag(it.clip(DRAFT_CHARS))).append("\n</draft>") }
            }
        }

        /**
         * \u4e0d\u7ecf\u6a21\u578b\u7684\u4ea4\u4ee3,\u53ea\u6309\u8bb0\u5f55\u62fc:\u53bb\u8fc7\u54ea\u4e9b App \u548c\u7f51\u7ad9\u3001\u5404\u7c7b\u64cd\u4f5c\u505a\u4e86\u51e0\u6b21\u3001\u5bf9\u5916\u53d1\u51fa\u4e86\u51e0\u6b21(\u548c\u662f\u54ea\u4e9b,\u6309\u90a3\u4e00\u6b65\u7684\u7528\u610f)\u3001
         * \u51e0\u6b65\u6ca1\u6210\u529f\u3001\u505c\u4e0b\u65f6\u5199\u4e86\u4e00\u534a\u7684\u5b57;\u6700\u540e\u8bf4\u6ca1\u505a\u5b8c\u7684\u90e8\u5206\u6ca1\u6709\u63a5\u7740\u505a\u3002
         */
        fun plain(
            goal: String, events: List<RunEvent>, draft: String?,
            label: (String) -> String = { it }, appLabel: (String) -> String = { it },
            language: String? = null,
        ): String {
            val acts = events.filterIsInstance<RunEvent.Activity>()
            val notes = notes(events)
            val lines = mutableListOf<String>()
            val phrase = StopPhrases.english()
            val isZh = false
            val places = acts.mapNotNull { a -> a.target?.let { placeOf(it, appLabel) } }.distinct()
            val seen = acts.filter { it.kind == "observe" && !it.failed && !it.title.isNullOrBlank() }
                .map {
                    if (isZh) listOfNotNull(it.target?.let { t -> where(t, appLabel) }, it.title).joinToString("\u7684")
                    else listOfNotNull(it.target?.let { t -> where(t, appLabel) }, it.title).joinToString(" · ")
                }.distinct()
            val done = acts.filter { it.kind != "observe" && !it.failed && !it.outward }
                .groupingBy { label(it.label) }.eachCount()
            val outward = acts.filter { it.outward && !it.failed }
            val failed = acts.count { it.failed }
            val checkpoint = events.filterIsInstance<RunEvent.Criteria>().lastOrNull { it.criteria.isNotEmpty() || it.progress != null }
            if (isZh) {
                if (places.isNotEmpty()) lines += "\u53bb\u8fc7:" + list(places, 4)
                if (seen.isNotEmpty()) lines += "\u770b\u8fc7:" + list(seen, 4)
                if (done.isNotEmpty()) lines += "\u505a\u8fc7:" + done.entries.joinToString("\u3001") { (what, n) -> if (n > 1) "$what $n \u6b21" else what }
                checkpoint?.let { c ->
                    if (c.criteria.isNotEmpty()) lines += "\u9a8c\u6536:" + c.criteria.joinToString("\uff1b")
                    progress(c, isZh)?.let { lines += "\u5df2\u786e\u8ba4\u8fdb\u5ea6:$it" }
                }
                if (outward.isNotEmpty()) {
                    val where = outward.mapNotNull { a -> a.target?.let { placeOf(it, appLabel) } }.distinct()
                    val which = outward.map { it.step }.distinct().mapNotNull(notes::get).distinct()
                    lines += "\u5bf9\u5916\u53d1\u51fa\u4e86 ${outward.size} \u6b21" + (if (where.isEmpty()) "" else "(${where.joinToString("\u3001")})") +
                        (if (which.isEmpty()) "" else ":" + list(which, 5))
                }
                if (failed > 0) lines += "\u6709 $failed \u6b65\u6ca1\u6210\u529f"
                draft?.trim()?.takeIf(String::isNotEmpty)?.let { lines += "\u505c\u4e0b\u65f6\u6b63\u5728\u5199:" + it.clip(200) }
                val head = if (acts.isEmpty()) phrase.headEmpty else phrase.headWithActs
                val body = lines.joinToString("\n") { "- $it" }
                val tail = if (checkpoint?.complete == true) phrase.tailComplete(goal.trim().clip(40))
                    else phrase.tailIncomplete(goal.trim().clip(40))
                return listOf(head, body, tail).filter(String::isNotEmpty).joinToString("\n")
            } else {
                val sep = ", "
                if (places.isNotEmpty()) lines += phrase.visited + listOverflow(places, 4)
                if (seen.isNotEmpty()) lines += phrase.observed + listOverflow(seen, 4)
                if (done.isNotEmpty()) lines += phrase.actions + done.entries.joinToString(sep) { (what, n) -> if (n > 1) "$what ($n)" else what }
                checkpoint?.let { c ->
                    if (c.criteria.isNotEmpty()) lines += "Criteria: " + c.criteria.joinToString("; ")
                    progress(c, isZh)?.let { lines += phrase.confirmedProgress + it }
                }
                if (outward.isNotEmpty()) {
                    val where = outward.mapNotNull { a -> a.target?.let { placeOf(it, appLabel) } }.distinct()
                    val which = outward.map { it.step }.distinct().mapNotNull(notes::get).distinct()
                    lines += "${phrase.externalSent}${outward.size}" + (if (where.isEmpty()) "" else " (${where.joinToString(sep)})") +
                        (if (which.isEmpty()) "" else ": " + listOverflow(which, 5))
                }
                if (failed > 0) lines += "$failed ${phrase.stepsFailed}"
                draft?.trim()?.takeIf(String::isNotEmpty)?.let { lines += phrase.drafting + it.clip(200) }
                val head = if (acts.isEmpty()) phrase.headEmpty else phrase.headWithActs
                val body = lines.joinToString("\n") { "- $it" }
                val tail = if (checkpoint?.complete == true) phrase.tailComplete(goal.trim().clip(40))
                    else phrase.tailIncomplete(goal.trim().clip(40))
                return listOf(head, body, tail).filter(String::isNotEmpty).joinToString("\n")
            }
        }

        /** \u6d3b\u52a8\u5bf9\u8c61\u7ed9\u4eba\u770b\u7684\u8bf4\u6cd5:\u300c\u7f51\u7ad9 \u57df\u540d\u300d\u53ea\u7559\u57df\u540d,\u5305\u540d\u6362\u6210 App \u540d,\u522b\u7684(\u7f51\u5740\u3001\u67e5\u8be2\u8bcd)\u539f\u6837;\u7a7a\u7684\u4e3a null\u3002 */
        private fun where(target: String, appLabel: (String) -> String): String? = when {
            target.isBlank() -> null
            target.startsWith(SITE_PREFIX) -> target.removePrefix(SITE_PREFIX).trim()
            PACKAGE_NAME_RE.matches(target) -> appLabel(target)
            else -> target
        }.takeUnless { it.isNullOrBlank() }

        /** \u6d3b\u52a8\u5bf9\u8c61\u662f App \u6216\u7f51\u7ad9\u65f6\u5b83\u7684\u540d\u5b57;\u522b\u7684(\u7f51\u5740\u3001\u67e5\u8be2\u8bcd\u3001\u6587\u4ef6)\u4e3a null\u3002 */
        private fun placeOf(target: String, appLabel: (String) -> String): String? =
            if (target.startsWith(SITE_PREFIX) || PACKAGE_NAME_RE.matches(target)) where(target, appLabel) else null

        /** \u8fd0\u884c\u8bb0\u5f55\u91cc\u7f51\u9875\u90a3\u4e00\u5c4f\u7684\u5bf9\u8c61\u5199\u6210\u300c\u7f51\u7ad9 <\u57df\u540d>\u300d\u3002 */
        private const val SITE_PREFIX = "\u7f51\u7ad9 "

        private fun list(items: List<String>, max: Int) =
            items.take(max).joinToString("\u3001") + if (items.size > max) " \u7b49 ${items.size} \u5904" else ""

        /** \u975e\u4e2d\u6587\u91cc\u622a\u65ad\u540e\u8865\u4e00\u4e2a\u8ba1\u6570,\u522b\u9ed8\u9ed8\u4e22\u6389\u3002 */
        private fun listOverflow(items: List<String>, max: Int) =
            items.take(max).joinToString(", ") + if (items.size > max) " (+${items.size - max})" else ""

        /** \u6bcf\u4e00\u6b65\u6a21\u578b\u5199\u7684\u8bdd:\u5148\u7528\u56de\u590d\u91cc\u7684\u8fdb\u5ea6\u8bf4\u660e,\u6ca1\u6709\u7528\u8c03\u7528\u53c2\u6570\u91cc\u7684\u7528\u610f(reason)\u3002 */
        private fun notes(events: List<RunEvent>): Map<Int, String> {
            val out = mutableMapOf<Int, String>()
            for (r in events.filterIsInstance<RunEvent.ModelReply>()) {
                if (!r.acted || r.tool == null) continue
                val said = r.text.trim().ifEmpty { null } ?: reason(r.argsJson)
                said?.takeIf(String::isNotBlank)?.let { out[r.step] = it.replace('\n', ' ').clip(NOTE_CHARS) }
            }
            return out
        }

        private fun reason(argsJson: String?): String? = argsJson?.let {
            runCatching { (Json.parseToJsonElement(it) as? JsonObject)?.get("reason") as? JsonPrimitive }.getOrNull()?.contentOrNull?.trim()
        }

        private fun progress(c: RunEvent.Criteria, isZh: Boolean): String? {
            c.confirmedIds?.let { return if (isZh) "\u76ee\u6807 ${it.size}/${c.criteria.size}" else "goal ${it.size}/${c.criteria.size}" }
            val p = c.progress ?: return null
            val count = when {
                p.done != null && p.total != null -> "${p.done}/${p.total}"
                p.done != null -> if (isZh) "${p.done} \u4ef6" else "${p.done} item(s)"
                else -> null
            }
            return listOfNotNull(p.name.takeIf(String::isNotBlank), count, p.boundary?.takeIf(String::isNotBlank)).joinToString(" · ")
        }

        private val TAG = Regex("</?\\s*(request|actions|acceptance|progress|last_read|draft)\\s*>", RegexOption.IGNORE_CASE)

        /** \u6750\u6599\u91cc\u81ea\u5e26\u7684\u6807\u7b7e\u53bb\u6389,\u514d\u5f97\u5b83\u63d0\u524d\u6536\u53e3\u3001\u628a\u540e\u9762\u7684\u8bdd\u88c5\u6210\u5199\u7684\u4eba\u7684\u8f93\u5165\u3002 */
        private fun untag(s: String) = s.replace(TAG, "")

        private fun String.clip(max: Int) = if (length <= max) this else take(max) + "…"
    }
}

internal data class StopPhrase(
    val isChinese: Boolean,
    val headEmpty: String,
    val headWithActs: String,
    val visited: String,
    val observed: String,
    val actions: String,
    val confirmedProgress: String,
    val externalSent: String,
    val stepsFailed: String,
    val drafting: String,
    val tailComplete: (String) -> String,
    val tailIncomplete: (String) -> String,
    val example: String,
)

internal object StopPhrases {
    fun english(): StopPhrase = StopPhrase(
        isChinese = false,
        headEmpty = "Stopped before starting any actions.",
        headWithActs = "Stopped. Actions before stop:",
        visited = "Visited: ",
        observed = "Observed: ",
        actions = "Actions: ",
        confirmedProgress = "Confirmed progress: ",
        externalSent = "Sent externally: ",
        stepsFailed = "step(s) failed",
        drafting = "Drafting when stopped: ",
        tailComplete = { "“$it” reached acceptance criteria, but was stopped before normal finish." },
        tailIncomplete = { "“$it” incomplete parts were not continued." },
        example = "Example:\nStopped. Before stopping:\n- Opened Settings and checked Network & internet and Bluetooth.\n- Display and Sound have not been checked yet.",
    )

    fun forLanguage(tag: String?): StopPhrase {
        val t = tag?.trim()?.lowercase().orEmpty()
        return when {
            t.startsWith("zh-hant") || t.startsWith("zh-tw") || t.startsWith("zh-hk") -> StopPhrase(
                isChinese = true,
                headEmpty = "\u5df2\u7d93\u505c\u4e0b\uff0c\u9084\u6c92\u958b\u59cb\u64cd\u4f5c\u3002",
                headWithActs = "\u5df2\u7d93\u505c\u4e0b\u3002\u505c\u6b62\u524d\uff1a",
                visited = "\u53bb\u904e\uff1a",
                observed = "\u770b\u904e\uff1a",
                actions = "\u505a\u904e\uff1a",
                confirmedProgress = "\u5df2\u78ba\u8a8d\u9032\u5ea6\uff1a",
                externalSent = "\u5c0d\u5916\u767c\u51fa\u4e86",
                stepsFailed = "\u6b65\u6c92\u6210\u529f",
                drafting = "\u505c\u4e0b\u6642\u6b63\u5728\u5beb\uff1a",
                tailComplete = { "\u300c$it\u300d\u5df2\u78ba\u8a8d\u9054\u5230\u9a57\u6536\u689d\u4ef6\uff0c\u4f46\u4efb\u52d9\u6c92\u6709\u6b63\u5e38\u6536\u5c3e\u3002" },
                tailIncomplete = { "\u300c$it\u300d\u9084\u6c92\u505a\u5b8c\u7684\u90e8\u5206\u6c92\u6709\u63a5\u8457\u505a\u3002" },
                example = "\u4f8b:\n\u5df2\u7d93\u505c\u4e0b\u3002\u505c\u6b62\u524d:\n- \u6253\u958b\u4e86\u8a2d\u5b9a\uff0c\u770b\u5b8c\u4e86\u300c\u7db2\u8def\u548c\u7db2\u969b\u7db2\u8def\u300d\u300c\u85cd\u7259\u300d\u5169\u9801:\u7db2\u8def\u9801\u6709 WLAN\u3001\u884c\u52d5\u7db2\u8def\u3001\u71b1\u9ede\uff0c\u85cd\u7259\u9801\u6709\u914d\u5c0d\u65b0\u8a2d\u5099\u3001\u5df2\u9023\u7dda\u7684\u8a2d\u5099\u3002\n- \u300c\u986f\u793a\u300d\u300c\u8072\u97f3\u300d\u5169\u9801\u9084\u6c92\u770b\u3002",
            )
            t.startsWith("zh") || t.isEmpty() || t == "system" -> StopPhrase(
                isChinese = true,
                headEmpty = "\u5df2\u7ecf\u505c\u4e0b,\u8fd8\u6ca1\u5f00\u59cb\u64cd\u4f5c\u3002",
                headWithActs = "\u5df2\u7ecf\u505c\u4e0b,\u505c\u6b62\u524d\u505a\u4e86\u8fd9\u4e9b:",
                visited = "\u53bb\u8fc7:",
                observed = "\u770b\u8fc7:",
                actions = "\u505a\u8fc7:",
                confirmedProgress = "\u5df2\u786e\u8ba4\u8fdb\u5ea6:",
                externalSent = "\u5bf9\u5916\u53d1\u51fa\u4e86",
                stepsFailed = "\u6b65\u6ca1\u6210\u529f",
                drafting = "\u505c\u4e0b\u65f6\u6b63\u5728\u5199:",
                tailComplete = { "\u300c$it\u300d\u5df2\u786e\u8ba4\u8fbe\u5230\u9a8c\u6536\u6761\u4ef6,\u4f46\u4efb\u52a1\u6ca1\u6709\u6b63\u5e38\u6536\u5c3e\u3002" },
                tailIncomplete = { "\u300c$it\u300d\u8fd8\u6ca1\u505a\u5b8c\u7684\u90e8\u5206\u6ca1\u6709\u63a5\u7740\u505a\u3002" },
                example = "\u4f8b:\n\u5df2\u7ecf\u505c\u4e0b\u3002\u505c\u6b62\u524d:\n- \u6253\u5f00\u4e86\u8bbe\u7f6e,\u770b\u5b8c\u4e86\u300c\u7f51\u7edc\u548c\u4e92\u8054\u7f51\u300d\u300c\u84dd\u7259\u300d\u4e24\u9875:\u7f51\u7edc\u9875\u6709 WLAN\u3001\u79fb\u52a8\u7f51\u7edc\u3001\u70ed\u70b9,\u84dd\u7259\u9875\u6709\u914d\u5bf9\u65b0\u8bbe\u5907\u3001\u5df2\u8fde\u63a5\u7684\u8bbe\u5907\u3002\n- \u300c\u663e\u793a\u300d\u300c\u58f0\u97f3\u300d\u4e24\u9875\u8fd8\u6ca1\u770b\u3002",
            )
            t.startsWith("ja") -> StopPhrase(
                isChinese = false,
                headEmpty = "\u505c\u6b62しました\u3002\u64cd\u4f5cはまだ\u958b\u59cbされていません\u3002",
                headWithActs = "\u505c\u6b62しました\u3002\u505c\u6b62\u524d:",
                visited = "アクセス\u5148: ",
                observed = "\u78ba\u8a8d\u5185\u5bb9: ",
                actions = "\u5b9f\u884c\u64cd\u4f5c: ",
                confirmedProgress = "\u78ba\u8a8d\u6e08み\u9032\u6357: ",
                externalSent = "\u5916\u90e8\u9001\u4fe1\u56de\u6570: ",
                stepsFailed = "\u4ef6のステップが\u5931\u6557",
                drafting = "\u505c\u6b62\u6642の\u5165\u529b\u5185\u5bb9: ",
                tailComplete = { "\u300c$it\u300dは\u5b8c\u4e86\u6761\u4ef6を\u6e80たしましたが\u3001\u6b63\u5e38\u7d42\u4e86\u524dに\u505c\u6b62されました\u3002" },
                tailIncomplete = { "\u300c$it\u300dの\u6b8bりの\u64cd\u4f5cは\u7d99\u7d9aされませんでした\u3002" },
                example = "\u4f8b:\n\u505c\u6b62しました\u3002\u505c\u6b62\u524d:\n- \u8a2d\u5b9aを\u958bき\u3001\u300cネットワークとインターネット\u300d\u300cBluetooth\u300dを\u78ba\u8a8dしました\u3002\n- \u300cディスプレイ\u300d\u300c\u97f3\u300dはまだ\u78ba\u8a8dしていません\u3002",
            )
            t.startsWith("ko") -> StopPhrase(
                isChinese = false,
                headEmpty = "중지됨. 아직 작업을 시작하지 않았습니다.",
                headWithActs = "중지됨. 중지 전:",
                visited = "방문함: ",
                observed = "확인함: ",
                actions = "수행 작업: ",
                confirmedProgress = "확인된 진행 상황: ",
                externalSent = "외부 전송: ",
                stepsFailed = "개 단계 실패",
                drafting = "중지 시 작성 중: ",
                tailComplete = { "“$it” 기준을 충족했으나 정상 종료 전 중지되었습니다." },
                tailIncomplete = { "“$it” 미완료 부분은 계속 진행되지 않았습니다." },
                example = "예:\n중지됨. 중지 전:\n- 설정을 열고 '네트워크 및 인터넷', '블루투스'를 확인했습니다.\n- '디스플레이'와 '소리'는 아직 확인하지 않았습니다.",
            )
            t.startsWith("es") -> StopPhrase(
                isChinese = false,
                headEmpty = "Detenida antes de iniciar acciones.",
                headWithActs = "Detenida. Antes de detener:",
                visited = "Visitado: ",
                observed = "Observado: ",
                actions = "Acciones: ",
                confirmedProgress = "Progreso confirmado: ",
                externalSent = "Enviado externamente: ",
                stepsFailed = "paso(s) fallidos",
                drafting = "Escribiendo al detener: ",
                tailComplete = { "“$it” cumplió los criterios de aceptación, pero se detuvo antes de finalizar." },
                tailIncomplete = { "Las partes pendientes de “$it” no se continuaron." },
                example = "Ejemplo:\nDetenida. Antes de detener:\n- Se abrió Ajustes y se revisó Redes e Internet y Bluetooth.\n- Pantalla y Sonido aún no se han revisado.",
            )
            t.startsWith("pt") -> StopPhrase(
                isChinese = false,
                headEmpty = "Parado antes de iniciar ações.",
                headWithActs = "Parado. Antes de parar:",
                visited = "Visitado: ",
                observed = "Observado: ",
                actions = "Ações: ",
                confirmedProgress = "Progresso confirmado: ",
                externalSent = "Enviado externamente: ",
                stepsFailed = "etapa(s) com falha",
                drafting = "Digitando ao parar: ",
                tailComplete = { "“$it” atingiu os critérios de aceitação, mas foi interrompido antes do término normal." },
                tailIncomplete = { "As partes pendentes de “$it” não foram continuadas." },
                example = "Exemplo:\nParado. Antes de parar:\n- Abriu Configurações e verificou Rede e internet e Bluetooth.\n- Tela e Som ainda não foram verificados.",
            )
            t.startsWith("ru") -> StopPhrase(
                isChinese = false,
                headEmpty = "Остановлено до начала действий.",
                headWithActs = "Остановлено. До остановки:",
                visited = "Посещено: ",
                observed = "Просмотрено: ",
                actions = "Действия: ",
                confirmedProgress = "Подтвержденный прогресс: ",
                externalSent = "Отправлено наружу: ",
                stepsFailed = "шагов не удалось",
                drafting = "В процессе ввода при остановке: ",
                tailComplete = { "«$it» соответствует критериям приемки, но было остановлено до штатного завершения." },
                tailIncomplete = { "Незавершенные части «$it» не продолжались." },
                example = "Пример:\nОстановлено. До остановки:\n- Открыты настройки, проверены разделы «Сеть и интернет» и «Bluetooth».\n- Разделы «Экран» и «Звук» еще не проверялись.",
            )
            t.startsWith("ar") -> StopPhrase(
                isChinese = false,
                headEmpty = "تم الإيقاف قبل بدء أي إجراء.",
                headWithActs = "تم الإيقاف. قبل التوقف:",
                visited = "تمت زيارة: ",
                observed = "تمت مشاهدة: ",
                actions = "الإجراءات: ",
                confirmedProgress = "التقدم المؤكد: ",
                externalSent = "تم الإرسال خارجياً: ",
                stepsFailed = "خطوة لم تنجح",
                drafting = "كانت قيد الكتابة عند التوقف: ",
                tailComplete = { "استوفت \"$it\" معايير القبول ولكن تم الإيقاف قبل الإنهاء الطبيعي." },
                tailIncomplete = { "الأجزاء غير المكتملة من \"$it\" لم تتم متابعتها." },
                example = "مثال:\nتم الإيقاف. قبل التوقف:\n- تم فتح الإعدادات والتحقق من الشبكة والإنترنت والبلوتوث.\n- لم يتم التحقق من الشاشة والصوت بعد.",
            )
            t.startsWith("fa") -> StopPhrase(
                isChinese = false,
                headEmpty = "قبل از شروع هر اقدامی متوقف شد.",
                headWithActs = "متوقف شد. قبل از توقف:",
                visited = "بازدید شد: ",
                observed = "مشاهده شد: ",
                actions = "اقدامات: ",
                confirmedProgress = "پیشرفت تأییدشده: ",
                externalSent = "ارسال به بیرون: ",
                stepsFailed = "مرحله ناموفق بود",
                drafting = "در حال نوشتن هنگام توقف: ",
                tailComplete = { "«$it» معیارهای پذیرش را برآورده کرد اما پیش از پایان عادی متوقف شد." },
                tailIncomplete = { "بخش‌های ناتمام «$it» ادامه نیافت." },
                example = "مثال:\nمتوقف شد. قبل از توقف:\n- تنظیمات باز شد و «شبکه و اینترنت» و «بلوتوث» بررسی شد.\n- «نمایشگر» و «صدا» هنوز بررسی نشده‌اند.",
            )
            t.startsWith("tr") -> StopPhrase(
                isChinese = false,
                headEmpty = "İşlemlere başlamadan önce durduruldu.",
                headWithActs = "Durduruldu. Durdurulmadan önce:",
                visited = "Ziyaret edildi: ",
                observed = "Gözlemlendi: ",
                actions = "İşlemler: ",
                confirmedProgress = "Onaylanan ilerleme: ",
                externalSent = "Dışarıya gönderildi: ",
                stepsFailed = "adım başarısız oldu",
                drafting = "Durdurulduğunda yazılıyordu: ",
                tailComplete = { "“$it” kabul kriterlerini karşıladı ancak normal bitişten önce durduruldu." },
                tailIncomplete = { "“$it” için tamamlanmayan kısımlar devam ettirilmedi." },
                example = "Örnek:\nDurduruldu. Durdurulmadan önce:\n- Ayarlar açıldı, Ağ ve internet ile Bluetooth kontrol edildi.\n- Ekran ve Ses henüz kontrol edilmedi.",
            )
            t.startsWith("id") || t.startsWith("in") -> StopPhrase(
                isChinese = false,
                headEmpty = "Dihentikan sebelum memulai tindakan apa pun.",
                headWithActs = "Dihentikan. Sebelum berhenti:",
                visited = "Dikunjungi: ",
                observed = "Dilihat: ",
                actions = "Tindakan: ",
                confirmedProgress = "Kemajuan terkonfirmasi: ",
                externalSent = "Terkirim ke luar: ",
                stepsFailed = "langkah gagal",
                drafting = "Sedang diketik saat berhenti: ",
                tailComplete = { "“$it” telah memenuhi kriteria penerimaan, tetapi dihentikan sebelum selesai normal." },
                tailIncomplete = { "Bagian dari “$it” yang belum selesai tidak dilanjutkan." },
                example = "Contoh:\nDihentikan. Sebelum berhenti:\n- Membuka Setelan dan memeriksa Jaringan & internet serta Bluetooth.\n- Tampilan dan Suara belum diperiksa.",
            )
            else -> StopPhrase(
                isChinese = false,
                headEmpty = "Stopped before starting any actions.",
                headWithActs = "Stopped. Actions before stop:",
                visited = "Visited: ",
                observed = "Observed: ",
                actions = "Actions: ",
                confirmedProgress = "Confirmed progress: ",
                externalSent = "Sent externally: ",
                stepsFailed = "step(s) failed",
                drafting = "Drafting when stopped: ",
                tailComplete = { "“$it” reached acceptance criteria, but was stopped before normal finish." },
                tailIncomplete = { "“$it” incomplete parts were not continued." },
                example = "Example:\nStopped. Before stopping:\n- Opened Settings and checked Network & internet and Bluetooth.\n- Display and Sound have not been checked yet.",
            )
        }
    }
}
