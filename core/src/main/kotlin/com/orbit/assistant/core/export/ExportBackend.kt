package com.orbit.assistant.core.export

import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream

enum class ExportPhase { Preparing, Rendering, Packaging, Delivering }

data class ExportProgress(
    val phase: ExportPhase,
    val done: Int,
    val total: Int,
    val bytesWritten: Long = 0,
)

/** \u540e\u7aef\u5f80\u6682\u5b58\u76ee\u5f55\u91cc\u5199\u6761\u76ee;\u8def\u5f84\u7531 [ExportNames.entryPath] \u6821\u9a8c\u3002 */
interface ExportSink {
    fun open(path: String): OutputStream
}

class DirectoryExportSink(private val root: File) : ExportSink {
    override fun open(path: String): OutputStream {
        val safe = ExportNames.entryPath(path)
        val file = File(root, safe)
        file.parentFile?.mkdirs()
        return FileOutputStream(file)
    }
}

interface ExportBackend {
    val descriptor: ExportDescriptor

    suspend fun render(
        document: ExportDocument,
        presentation: ExportPresentation,
        assets: ExportAssetReader,
        sink: ExportSink,
        progress: (ExportProgress) -> Unit,
    )
}

/** \u7528\u6237\u6309\u683c\u5f0f\u9009,\u8fd0\u884c\u65f6\u6309\u540e\u7aef\u8dd1;\u540c\u4e00 formatId \u53ef\u4ee5\u6709\u591a\u4e2a\u5f15\u64ce\u3002 */
class ExportRegistry(
    private val formats: List<ExportFormat>,
    private val backends: List<ExportBackend>,
) {
    init {
        require(formats.map { it.id }.toSet().size == formats.size) { "duplicate format id" }
        for (format in formats) {
            require(backends.any { it.descriptor.formatId == format.id }) { "no backend for ${format.id}" }
        }
    }

    fun formats(): List<ExportFormat> = formats

    fun format(id: String): ExportFormat? = formats.firstOrNull { it.id == id }

    fun defaultBackend(formatId: String): ExportBackend =
        backends.firstOrNull { it.descriptor.formatId == formatId } ?: error("no backend for $formatId")

    fun descriptors(): List<ExportDescriptor> = backends.map { it.descriptor }
}
