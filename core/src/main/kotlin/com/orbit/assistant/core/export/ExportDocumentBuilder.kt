package com.orbit.assistant.core.export

import com.orbit.assistant.core.agent.AttachmentLines
import com.orbit.assistant.core.agent.Conversation
import com.orbit.assistant.core.agent.DeskTurn
import com.orbit.assistant.core.agent.AttachedPage
import com.orbit.assistant.core.agent.QuoteMessage
import com.orbit.assistant.core.run.record.Redactor
import com.orbit.assistant.core.screen.user.UserScreenMessage
import java.util.Locale

/**
 * \u628a\u5bf9\u8bdd\u3001\u8fd0\u884c\u8bb0\u5f55\u548c\u8d44\u4ea7\u89e3\u6790\u6210\u4e0e\u6e32\u67d3\u65e0\u5173\u7684 [ExportDocument]\u3002
 * \u5185\u5bb9\u8fc7\u6ee4\u53ea\u5728\u8fd9\u91cc\u505a\u4e00\u6b21:\u540e\u7aef\u62ff\u5230\u7684\u5c31\u662f\u6700\u7ec8\u8981\u5bfc\u51fa\u7684\u5185\u5bb9\u3002
 */
class ExportDocumentBuilder(
    private val source: ExportSource,
    private val labels: ExportLabels,
    private val appVersion: String,
    private val language: String,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private companion object {
        const val MAX_TOOL_TEXT = 2_000
    }

    private val assets = LinkedHashMap<String, ExportAsset>()
    private val usedNames = mutableSetOf<String>()
    private val warnings = mutableListOf<ExportWarning>()

    suspend fun build(
        conversationId: String,
        title: String,
        selection: ExportSelection,
        content: ExportContent,
    ): ExportDocument {
        assets.clear()
        usedNames.clear()
        warnings.clear()
        val turns = source.turns(conversationId)
        val blocks = mutableListOf<ExportBlock>()

        for (turn in turns) {
            if (selected(ExportIds.user(turn.index), selection)) {
                val parsed = parseMessage(turn.userText)
                blocks += ExportBlock.UserMessage(
                    id = ExportIds.user(turn.index),
                    text = redact(parsed.words, content),
                    quote = parsed.quote?.let { QuotedText(it.first, redact(it.second, content)) },
                    page = parsed.page?.let {
                        val url = ExportRedactor.apply(Redactor.network(it.url).url ?: it.url, content.redaction)
                        PageRef(url, redact(it.title, content), it.selection?.let { s -> redact(s, content) })
                    },
                    attachments = if (content.includeAttachments) {
                        parsed.attachments.mapNotNull { (path, _) -> asset(AssetRequest.Workspace(path), kindFor(path), path.substringAfterLast('/'), content) }
                    } else emptyList(),
                    screens = if (content.includeScreens) {
                        parsed.screens.mapNotNull { id -> asset(AssetRequest.UserScreen(id), AssetKind.UserScreen, "screen-$id.jpg", content) }
                    } else emptyList(),
                    atMs = turn.atMs.takeIf { content.includeTimestamps },
                )
            }

            turn.steers.forEachIndexed { i, raw ->
                val id = ExportIds.steer(turn.index, i)
                if (!selected(id, selection)) return@forEachIndexed
                val parsed = parseMessage(raw)
                val steerAssets = buildList {
                    if (content.includeScreens) parsed.screens.mapNotNullTo(this) { s -> asset(AssetRequest.UserScreen(s), AssetKind.UserScreen, "screen-$s.jpg", content) }
                    if (content.includeAttachments) parsed.attachments.mapNotNullTo(this) { (path, _) -> asset(AssetRequest.Workspace(path), kindFor(path), path.substringAfterLast('/'), content) }
                }
                blocks += ExportBlock.SteerMessage(
                    id = id,
                    text = redact(parsed.words, content),
                    interruptedText = turn.interruptedReplies.getOrNull(i)?.takeIf(String::isNotEmpty)?.let { redact(it, content) },
                    finishedText = turn.finishedReplies.getOrNull(i)?.takeIf(String::isNotEmpty)?.let { redact(it, content) },
                    assets = steerAssets,
                )
            }

            val answerId = ExportIds.answer(turn.index)
            if (!selected(answerId, selection)) continue
            val run = if (content.includeToolSteps || content.includeModel || content.includeTimestamps) {
                turn.runId?.let { source.run(it) }
            } else null
            if (content.includeToolSteps && turn.runId != null && run == null) {
                warnings += ExportWarning("run_record_missing", "turn ${turn.index}")
            }
            val atMs = if (content.includeTimestamps) {
                val t = turn.atMs ?: run?.startedAtMs
                if (t == null) warnings += ExportWarning("timestamp_unknown", "turn ${turn.index}")
                t
            } else null
            val steps = if (content.includeToolSteps) {
                run?.steps.orEmpty().map { s ->
                    s.copy(
                        note = s.note?.let { redact(it, content) },
                        argsJson = clip(s.argsJson, content),
                        result = clip(s.result, content),
                    )
                }
            } else emptyList()
            val files = if (content.includeAttachments) {
                turn.files.mapNotNull { f -> asset(f.request, AssetKind.File, f.name, content) }
            } else emptyList()
            blocks += ExportBlock.Answer(
                id = answerId,
                markdown = redact(answerMarkdown(turn), content),
                outcome = outcomeOf(turn, content),
                atMs = atMs,
                model = run?.model?.takeIf { content.includeModel },
                toolSteps = steps,
                files = files,
            )
        }

        val finalTitle = redact(title.trim().ifEmpty { turns.firstOrNull()?.userText?.take(80) ?: "Orbit" }, content)
        return ExportDocument(
            meta = ExportMeta(
                conversationId = conversationId,
                title = finalTitle,
                exportedAtMs = now(),
                appVersion = appVersion,
                language = language,
            ),
            blocks = blocks,
            assets = assets.values.toList(),
            warnings = warnings.toList(),
        )
    }

    private fun selected(id: ExportBlockId, selection: ExportSelection) = selection.allSelected || id in selection.blocks

    private fun outcomeOf(turn: ExportTurnRecord, content: ExportContent): AnswerOutcome = when (turn.status) {
        // \u524d\u53f0\u56de\u7684\u8bdd\u3001\u524d\u53f0\u7684\u6c47\u62a5\u90fd\u662f\u6b63\u5e38\u7684\u56de\u8bdd
        "succeeded", DeskTurn.STATUS, DeskTurn.REPORT_STATUS -> AnswerOutcome.Succeeded
        "unverified" -> AnswerOutcome.Unverified(
            turn.note?.let { redact(it, content) },
            turn.unconfirmed.map { redact(it, content) },
        )
        "cancelled" -> AnswerOutcome.Cancelled(
            turn.outcome.takeIf { it.isNotBlank() && it != Conversation.CANCELLED_OUTCOME }?.let { redact(it, content) },
        )
        else -> AnswerOutcome.Failed(redact(turn.outcome, content))
    }

    private suspend fun asset(request: AssetRequest, kind: AssetKind, preferredName: String, content: ExportContent): ExportAsset? {
        val key = when (request) {
            is AssetRequest.Workspace -> "ws:${request.path}"
            is AssetRequest.UserScreen -> "screen:${request.screenId}"
            is AssetRequest.ContentUri -> "uri:${request.uri}"
        }
        assets[key]?.let { return it }
        val resolved = source.resolve(request)
        if (resolved == null) {
            warnings += ExportWarning("asset_missing", redact(preferredName, content))
            return null
        }
        val rawName = resolved.fileName.ifEmpty { preferredName }
        val name = ExportNames.unique(ExportNames.safeFileName(redact(rawName, content)), usedNames)
        val asset = resolved.copy(id = key, kind = if (kind == AssetKind.File) resolved.kind else kind, fileName = name)
        assets[key] = asset
        return asset
    }

    /** \u5931\u8d25/\u53d6\u6d88\u7684\u539f\u56e0\u5df2\u7ecf\u653e\u5728 outcome \u91cc,\u6b63\u6587\u4e0d\u91cd\u590d;\u6210\u529f\u7684\u56de\u7b54\u548c\u672a\u6838\u5b9e\u7684\u56de\u7b54\u4fdd\u7559\u539f\u6587\u3002 */
    private fun answerMarkdown(turn: ExportTurnRecord): String = when (turn.status) {
        "failed", "cancelled" -> ""
        else -> turn.outcome
    }

    private fun kindFor(path: String): AssetKind = when (path.substringAfterLast('.', "").lowercase()) {
        "jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif" -> AssetKind.Image
        else -> AssetKind.File
    }

    private fun redact(text: String, content: ExportContent) = ExportRedactor.apply(text, content.redaction)

    private fun clip(text: String?, content: ExportContent): String? {
        val redacted = text?.let { redact(it, content) } ?: return null
        if (redacted.length <= MAX_TOOL_TEXT) return redacted
        return redacted.take(MAX_TOOL_TEXT) + " …(" + String.format(Locale.ROOT, labels.truncated, redacted.length) + ")"
    }

    private data class ParsedMessage(
        val words: String,
        val quote: Pair<QuoteSource, String>?,
        val page: AttachedPage.Page?,
        val screens: List<String>,
        val attachments: List<Pair<String, String>>,
    )

    /** \u7ec4\u5408\u6d88\u606f\u6309 \u7f51\u9875\u6765\u6e90 → \u5f15\u7528 → \u5c4f\u5e55 → \u9644\u4ef6 → \u6b63\u6587 \u7684\u987a\u5e8f\u62c6,\u540e\u9762\u7684\u89e3\u6790\u53ea\u770b\u5269\u4e0b\u7684\u5b57\u3002 */
    private fun parseMessage(raw: String): ParsedMessage {
        var text = raw
        val page = AttachedPage.parse(text).let { p -> p.page?.also { text = p.words } }
        val quote = QuoteMessage.parse(text).let { p ->
            p.quote?.also { text = p.words }?.let { q -> (if (q.from == QuoteMessage.From.Orbit) QuoteSource.Orbit else QuoteSource.User) to q.text }
        }
        val screens = UserScreenMessage.parse(text).let { p -> p.screens.also { if (it.isNotEmpty()) text = p.words } }
        val attachments = AttachmentLines.parse(text).let { p -> p.files.also { text = p.words } }
        return ParsedMessage(text.trim(), quote, page, screens, attachments)
    }
}
