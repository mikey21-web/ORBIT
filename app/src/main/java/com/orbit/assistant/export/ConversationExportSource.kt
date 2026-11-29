package com.orbit.assistant.export

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import com.orbit.assistant.chat.SharedFile
import com.orbit.assistant.chat.WorkspaceResolver
import com.orbit.assistant.core.agent.Turn
import com.orbit.assistant.core.export.AssetKind
import com.orbit.assistant.core.export.AssetRequest
import com.orbit.assistant.core.export.ExportAsset
import com.orbit.assistant.core.export.ExportAssetReader
import com.orbit.assistant.core.export.ExportFileRef
import com.orbit.assistant.core.export.ExportRunRecord
import com.orbit.assistant.core.export.ExportSource
import com.orbit.assistant.core.export.ExportTurnRecord
import com.orbit.assistant.record.RunStore
import com.orbit.assistant.cap.sandbox.SandboxDirs
import com.orbit.assistant.core.workspace.GatedFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.FilterInputStream
import java.io.InputStream

/** \u628a\u5bf9\u8bdd\u6587\u4ef6\u3001\u8fd0\u884c\u8bb0\u5f55\u548c\u5de5\u4f5c\u533a\u8d44\u4ea7\u63a5\u7ed9\u7eaf core \u7684\u5bfc\u51fa\u6784\u5efa\u5668\u3002 */
class ConversationExportSource(
    context: Context,
    private val conversationId: String,
    internal val records: List<Pair<Turn, List<SharedFile>>>,
) : ExportSource, ExportAssetReader {
    private val app = context.applicationContext
    private val runs = RunStore(app)
    private val dirs = SandboxDirs(app)

    override suspend fun turns(conversationId: String): List<ExportTurnRecord> {
        require(conversationId == this.conversationId)
        return records.mapIndexed { index, (turn, files) ->
            ExportTurnRecord(
                index = index,
                userText = turn.userText,
                outcome = turn.outcome,
                status = turn.status,
                note = turn.note,
                unconfirmed = turn.unconfirmed,
                runId = turn.runId,
                atMs = turn.atMs,
                steers = turn.steers,
                interruptedReplies = turn.interruptedReplies,
                finishedReplies = turn.finishedReplies,
                files = files.map { f ->
                    ExportFileRef(f.name, f.size, AssetRequest.ContentUri(f.uri))
                },
            )
        }
    }

    override suspend fun run(runId: String): ExportRunRecord? = withContext(Dispatchers.IO) {
        val summary = runs.summary(runId) ?: return@withContext null
        ExportRunRecord(model = summary.model, startedAtMs = summary.startedAtMs, steps = RunEventToolSteps.of(runs.events(runId)))
    }

    override suspend fun resolve(request: AssetRequest): ExportAsset? = withContext(Dispatchers.IO) {
        val workspace = dirs.workspace(WorkspaceResolver.resolveFor(app, conversationId))
        when (request) {
            is AssetRequest.Workspace -> {
                // \u53ea\u8bfb\u5de5\u4f5c\u533a\u91cc\u7684\u76f8\u5bf9\u8def\u5f84;gate \u4f1a\u62d2\u7edd\u94fe\u63a5\u3001\u76ee\u5f55\u548c\u975e\u666e\u901a\u6587\u4ef6
                val rel = request.path.removePrefix("/workspace/")
                if (!request.path.startsWith("/workspace/") || rel.isEmpty()) return@withContext null
                val file = runCatching { dirs.gate.openRead(workspace, rel) }.getOrNull() ?: return@withContext null
                val size = file.size
                file.close()
                asset(request, nameOf(rel), size)
            }
            is AssetRequest.UserScreen -> {
                val rel = "screens/${request.screenId}.jpg"
                val file = runCatching { dirs.gate.openRead(workspace, rel) }.getOrNull() ?: return@withContext null
                val size = file.size
                file.close()
                asset(request, "screen-${request.screenId}.jpg", size)
            }
            is AssetRequest.ContentUri -> {
                val uri = Uri.parse(request.uri)
                var name = uri.lastPathSegment ?: "file"
                var size = 0L
                runCatching {
                    app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                        if (c.moveToFirst()) {
                            c.getString(0)?.let { name = it }
                            if (!c.isNull(1)) size = c.getLong(1)
                        }
                    }
                }
                // \u6253\u5f00\u4e00\u6b21\u786e\u8ba4\u8fd8\u80fd\u8bfb;\u771f\u6b63\u7684\u5b57\u8282\u5728\u6e32\u67d3\u65f6\u6309\u9700\u8bfb
                val readable = runCatching { app.contentResolver.openInputStream(uri)?.use { true } ?: false }.getOrDefault(false)
                if (!readable) null else asset(request, name, size)
            }
        }
    }

    override suspend fun open(asset: ExportAsset): InputStream? = withContext(Dispatchers.IO) {
        runCatching {
            val workspace = dirs.workspace(WorkspaceResolver.resolveFor(app, conversationId))
            when (val request = asset.request) {
                is AssetRequest.Workspace -> gated(dirs.gate.openRead(workspace, request.path.removePrefix("/workspace/")))
                is AssetRequest.UserScreen -> gated(dirs.gate.openRead(workspace, "screens/${request.screenId}.jpg"))
                is AssetRequest.ContentUri -> app.contentResolver.openInputStream(Uri.parse(request.uri))
            }
        }.getOrNull()
    }

    private fun gated(file: GatedFile): InputStream = object : FilterInputStream(file.input()) {
        override fun close() {
            super.close()
            file.close()
        }
    }

    private fun asset(request: AssetRequest, name: String, size: Long): ExportAsset {
        val mime = mimeOf(name)
        return ExportAsset(
            id = request.toString(),
            kind = if (mime.startsWith("image/")) AssetKind.Image else AssetKind.File,
            fileName = name,
            mime = mime,
            sizeBytes = size,
            request = request,
        )
    }

    private fun nameOf(rel: String) = rel.substringAfterLast('/')

    private fun mimeOf(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: when (ext) {
            "md" -> "text/markdown"
            "json" -> "application/json"
            else -> "application/octet-stream"
        }
    }
}
