package com.orbit.assistant.core.export

/**
 * \u4e00\u6b21\u5bfc\u51fa\u7684\u9009\u62e9:\u5bf9\u8bdd\u7f16\u53f7\u3001\u52fe\u4e86\u54ea\u4e9b\u6d88\u606f\u5757\u3001\u5185\u5bb9\u9009\u9879\u3002
 * [allSelected] \u4e3a\u771f\u65f6 [blocks] \u4e0d\u53c2\u4e0e\u5224\u65ad(\u9ed8\u8ba4\u5168\u9009);\u7a7a\u96c6\u4e14 [allSelected] \u4e3a\u5047\u8868\u793a\u4ec0\u4e48\u4e5f\u4e0d\u8981\u3002
 */
data class ExportSelection(
    val conversationId: String,
    val blocks: Set<ExportBlockId> = emptySet(),
    val allSelected: Boolean = true,
)

@JvmInline
value class ExportBlockId(val value: String)

/** \u6d88\u606f\u5757\u7684\u7a33\u5b9a\u7f16\u53f7;\u5bf9\u8bdd\u662f\u8ffd\u52a0\u5199\u7684,\u8f6e\u6b21\u548c\u63d2\u8bdd\u4f4d\u7f6e\u5728\u5b58\u4e0b\u6765\u4ee5\u540e\u90fd\u4e0d\u518d\u53d8\u3002 */
object ExportIds {
    fun user(turn: Int) = ExportBlockId("u$turn")
    fun steer(turn: Int, index: Int) = ExportBlockId("m$turn-$index")
    fun answer(turn: Int) = ExportBlockId("r$turn")
    fun files(turn: Int) = ExportBlockId("f$turn")
}

enum class ExportKind { SingleFile, ZipBundle }

enum class ExportCapability {
    ToolSteps, Attachments, Screens, Timestamps, ModelName,
    Preview, Share, Paging, Streaming, Background, RequiresActivity,
}

/** \u7528\u6237\u80fd\u770b\u5230\u7684\u683c\u5f0f;\u540c\u4e00\u4e2a [id] \u53ef\u4ee5\u6ce8\u518c\u591a\u4e2a\u540e\u7aef\u5f15\u64ce\u3002 */
data class ExportFormat(
    val id: String,
    val nameKey: String,
    val mime: String,
    val extension: String,
    val defaultKind: ExportKind = ExportKind.SingleFile,
)

data class ExportDescriptor(
    val id: String,
    val formatId: String,
    val extension: String,
    val mime: String,
    val kind: ExportKind,
    val capabilities: Set<ExportCapability> = emptySet(),
    val presentationKeys: Set<String> = emptySet(),
    val maxBlocksPerVolume: Int? = null,
)

data class ExportContent(
    val includeToolSteps: Boolean = false,
    val includeAttachments: Boolean = true,
    val includeScreens: Boolean = true,
    val includeTimestamps: Boolean = false,
    val includeModel: Boolean = false,
    val includeSystemPrompt: Boolean = false,
    val redaction: RedactionLevel = RedactionLevel.Secrets,
)

data class ExportPresentation(
    val theme: ExportTheme = ExportTheme.Auto,
    val pageSize: PageSize = PageSize.A4,
    val imageQuality: Int = 85,
)

enum class ExportTheme { Auto, Light, Dark }
enum class PageSize { A4, Letter }
enum class RedactionLevel { Secrets, SecretsAndPii }

data class ExportWarning(val code: String, val detail: String)

enum class AssetKind { Image, File, UserScreen }

/** \u5e73\u53f0\u65e0\u5173\u7684\u8d44\u4ea7\u6765\u6e90;\u7531 app \u4fa7\u7684 [ExportAssetReader] \u6253\u5f00\u3002 */
sealed interface AssetRequest {
    data class Workspace(val path: String) : AssetRequest
    data class UserScreen(val screenId: String) : AssetRequest
    data class ContentUri(val uri: String) : AssetRequest
}

/** \u53ea\u5e26\u5143\u6570\u636e,\u4e0d\u628a\u5b57\u8282\u653e\u8fdb AST\u3002 */
data class ExportAsset(
    val id: String,
    val kind: AssetKind,
    val fileName: String,
    val mime: String,
    val sizeBytes: Long,
    val request: AssetRequest,
)

data class QuotedText(val from: QuoteSource, val text: String)

enum class QuoteSource { User, Orbit }

data class PageRef(val url: String, val title: String, val selection: String?)

data class ExportFileRef(
    val name: String,
    val sizeBytes: Long,
    val request: AssetRequest,
)

sealed interface AnswerOutcome {
    data object Succeeded : AnswerOutcome
    data class Unverified(val note: String?, val unconfirmed: List<String>) : AnswerOutcome
    data class Failed(val reason: String) : AnswerOutcome
    data class Cancelled(val summary: String?) : AnswerOutcome
}

data class ToolStep(
    val step: Int,
    val note: String?,
    val tool: String?,
    val argsJson: String?,
    val result: String?,
    val isError: Boolean,
    val durationMs: Long,
    val model: String?,
)

sealed interface ExportBlock {
    val id: ExportBlockId

    data class UserMessage(
        override val id: ExportBlockId,
        val text: String,
        val quote: QuotedText?,
        val page: PageRef?,
        val attachments: List<ExportAsset>,
        val screens: List<ExportAsset>,
        val atMs: Long?,
    ) : ExportBlock

    data class SteerMessage(
        override val id: ExportBlockId,
        val text: String,
        val interruptedText: String?,
        val finishedText: String?,
        val assets: List<ExportAsset> = emptyList(),
    ) : ExportBlock

    data class Answer(
        override val id: ExportBlockId,
        val markdown: String,
        val outcome: AnswerOutcome,
        val atMs: Long?,
        val model: String?,
        val toolSteps: List<ToolStep>,
        val files: List<ExportAsset>,
    ) : ExportBlock
}

data class ExportMeta(
    val conversationId: String,
    val title: String,
    val exportedAtMs: Long,
    val appVersion: String,
    val language: String,
)

data class ExportDocument(
    val meta: ExportMeta,
    val blocks: List<ExportBlock>,
    val assets: List<ExportAsset>,
    val warnings: List<ExportWarning> = emptyList(),
)
