package com.orbit.assistant.cap.sandbox

import com.orbit.assistant.core.workspace.SandboxTree
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import com.orbit.assistant.core.workspace.GatedFile
import com.orbit.assistant.core.workspace.SandboxPaths
import com.orbit.assistant.core.workspace.WorkspaceFileGate
import com.orbit.assistant.core.cap.sandbox.ShareRules
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream

/** \u9644\u52a0\u8fdb\u6765\u7684\u4e00\u6279\u6587\u4ef6:[added] \u662f (\u6c99\u7bb1\u8def\u5f84, \u5927\u5c0f),[rejected] \u662f\u6ca1\u6536\u4e0b\u7684\u6587\u4ef6\u540d(\u592a\u5927\u6216\u8bfb\u4e0d\u4e86)\u3002 */
data class ImportResult(
    val added: List<Pair<String, Long>>,
    val rejected: List<String>,
    val failures: List<AttachmentFailure> = rejected.map { AttachmentFailure(it, AttachmentFailureReason.IO_ERROR) },
)

data class AttachmentFailure(val name: String, val reason: AttachmentFailureReason)

enum class AttachmentFailureReason { TOO_LARGE, LOW_DEVICE_SPACE, WORKSPACE_LIMIT, IO_ERROR }

/** \u5355\u6587\u4ef6\u4e0e\u5de5\u4f5c\u533a\u4e24\u9053\u5b58\u50a8\u4e0a\u9650;\u8bbe\u7f6e\u91cc\u8c03\u6863\u540e\u7531\u8c03\u7528\u65b9\u6ce8\u5165,\u9ed8\u8ba4\u4e0e\u5386\u53f2\u5199\u6b7b\u503c\u4e00\u81f4\u3002 */
data class AttachmentLimits(
    val maxFileBytes: Long = Attachments.MAX_BYTES,
    val workspaceMaxBytes: Long = Attachments.WORKSPACE_MAX,
) {
    companion object { val DEFAULT = AttachmentLimits() }
}

/** \u7528\u6237\u5728\u804a\u5929\u91cc\u9644\u52a0\u7684\u6587\u4ef6:\u590d\u5236\u8fdb\u5f53\u524d\u5bf9\u8bdd\u5de5\u4f5c\u533a\u7684 inbox/,\u6c99\u7bb1\u91cc\u5728 /workspace/inbox/\u3002 */
object Attachments {
    const val MAX_BYTES = 200L shl 20
    const val MIN_FREE = 500L shl 20
    const val WORKSPACE_MAX = 4L shl 30
    private const val CHECK_EVERY = 16L shl 20
    private const val MAX_NAME = 120
    private const val TAG = "OrbitAttachments"

    /** \u53bb\u6389\u8def\u5f84\u5206\u9694\u7b26\u3001\u63a7\u5236\u5b57\u7b26\u548c\u683c\u5f0f\u5b57\u7b26,\u4fdd\u7559\u4e2d\u6587\u4e0e\u7a7a\u683c,\u4e0d\u8d85\u8fc7 120 \u5b57;\u4ec0\u4e48\u90fd\u4e0d\u5269\u65f6\u53eb attachment\u3002 */
    fun safeName(display: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < display.length) {
            val cp = display.codePointAt(i)
            i += Character.charCount(cp)
            if (cp == '/'.code || cp == '\\'.code || ShareRules.hiddenChar(cp)) continue
            sb.appendCodePoint(cp)
        }
        val name = sb.toString().trim().trimStart('.')
        // \u6587\u4ef6\u7cfb\u7edf\u6309\u5b57\u8282\u7b97\u957f\u5ea6:\u4e2d\u6587\u540d 120 \u5b57\u4e5f\u53ef\u80fd\u8d85\u8fc7 255 \u5b57\u8282;\u622a\u77ed\u65f6\u4fdd\u7559\u6269\u5c55\u540d
        return ShareRules.fitName(name.ifEmpty { "attachment" }, maxChars = MAX_NAME)
    }

    /** \u5df2\u6709\u540c\u540d\u6587\u4ef6\u65f6\u52a0\u300c (2)\u300d\u300c (3)\u300d……,\u6269\u5c55\u540d\u7559\u5728\u6700\u540e\u3002 */
    fun numbered(name: String, n: Int): String = WorkspaceFileGate.numbered(name, n)

    /**
     * \u590d\u5236\u5230 [workspace] \u4e0b\u7684 inbox/;\u6bcf\u4e2a\u6587\u4ef6 ≤ [AttachmentLimits.maxFileBytes](\u8d85\u8fc7\u7684\u5220\u6389\u3001\u8bb0\u8fdb rejected)\u3002
     * \u6bcf\u4e2a\u6587\u4ef6\u5f00\u59cb\u524d(\u590d\u5236\u4e2d\u6bcf 16 MB \u4e5f)\u770b\u4e00\u6b21\u7a7a\u95f4:\u624b\u673a\u53ef\u7528\u7a7a\u95f4\u4f4e\u4e8e 500 MB\u3001\u6216\u5de5\u4f5c\u533a\u8d85\u8fc7 [AttachmentLimits.workspaceMaxBytes] \u5c31\u4e0d\u6536\u3002
     * \u7ecf [gate] \u5728 inbox/ \u91cc\u65b0\u5efa(\u4e0d\u8986\u76d6\u3001\u6309\u53e5\u67c4\u6838\u5b9e):inbox \u88ab\u6c99\u7bb1\u91cc\u7684\u547d\u4ee4\u6362\u6210\u94fe\u63a5\u4e5f\u5199\u4e0d\u51fa\u53bb;\u5931\u8d25\u65f6\u53ea\u5220\u81ea\u5df1\u5efa\u7684\u90a3\u4e2a\u6587\u4ef6\u3002
     */
    suspend fun importInto(
        context: Context, uris: List<Uri>, workspace: File, gate: WorkspaceFileGate, tree: SandboxTree,
        freeBytes: () -> Long = { workspace.usableSpace }, workspaceBytes: () -> Long = { 0L },
        limits: AttachmentLimits = AttachmentLimits.DEFAULT,
    ): ImportResult = tree.shared { withContext(Dispatchers.IO) { // \u5199\u8fdb files/sandbox/:\u548c\u91cd\u7f6e\u4e92\u65a5
        val added = mutableListOf<Pair<String, Long>>()
        val failures = mutableListOf<AttachmentFailure>()
        for (uri in uris) {
            currentCoroutineContext().ensureActive()
            val display = displayName(context, uri) ?: uri.lastPathSegment ?: "attachment"
            val base = safeName(display)
            val result = importOne(workspace, gate, base, freeBytes, workspaceBytes, {
                context.contentResolver.openInputStream(uri) ?: throw IOException("Cannot open attachment")
            }, logFailure = { e ->
                Log.w(TAG, "Attachment import failed for \"$base\" (${e.javaClass.simpleName}: ${e.message})")
            }, limits = limits)
            added += result.added
            failures += result.failures
        }
        ImportResult(added, failures.map { it.name }, failures)
    } }

    private fun roomFailure(freeBytes: () -> Long, workspaceBytes: () -> Long, limits: AttachmentLimits): AttachmentFailureReason? = when {
        freeBytes() < MIN_FREE -> AttachmentFailureReason.LOW_DEVICE_SPACE
        workspaceBytes() > limits.workspaceMaxBytes -> AttachmentFailureReason.WORKSPACE_LIMIT
        else -> null
    }

    internal suspend fun importOne(
        workspace: File, gate: WorkspaceFileGate, base: String,
        freeBytes: () -> Long, workspaceBytes: () -> Long, open: () -> InputStream,
        onCopied: (Pair<String, Long>) -> Unit = {},
        logFailure: (Exception) -> Unit = {}, limits: AttachmentLimits = AttachmentLimits.DEFAULT,
    ): ImportResult {
        fun failure(e: Exception): ImportResult {
            logFailure(e)
            val reason = (e as? AttachmentLimitException)?.reason ?: AttachmentFailureReason.IO_ERROR
            return ImportResult(emptyList(), listOf(base), listOf(AttachmentFailure(base, reason)))
        }
        val copied = try {
            roomFailure(freeBytes, workspaceBytes, limits)?.let { throw AttachmentLimitException(it) }
            copyOne(workspace, gate, base, { roomFailure(freeBytes, workspaceBytes, limits) }, open, limits.maxFileBytes)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return failure(e)
        }
        return copied.use { file ->
            try {
                currentCoroutineContext().ensureActive()
                val entry = try { file.entry() } catch (e: Exception) {
                    file.delete()
                    return@use failure(e)
                }
                onCopied(entry)
                ImportResult(listOf(entry), emptyList())
            } catch (e: Throwable) {
                file.delete()
                throw e
            }
        }
    }

    private class AttachmentLimitException(val reason: AttachmentFailureReason) : IOException("Attachment storage limit reached: $reason")

    /** Keep the exact handles until the phone accepts the task, so a failed batch leaves no partial input. */
    suspend fun <T> withTaskFiles(
        sources: List<Pair<String, File>>, workspace: File, gate: WorkspaceFileGate, tree: SandboxTree,
        room: () -> Boolean, limits: AttachmentLimits = AttachmentLimits.DEFAULT,
        launch: (List<Pair<String, Long>>) -> T,
    ): T = tree.shared {
        val created = mutableListOf<GatedFile>()
        try {
            for ((name, source) in sources) {
                if (!room()) throw IOException("Not enough space for task attachments")
                created += copyOne(workspace, gate, safeName(name), { if (room()) null else AttachmentFailureReason.IO_ERROR }, { source.inputStream() }, limits.maxFileBytes)
            }
            launch(created.map { it.entry() })
        } catch (e: Throwable) {
            created.forEach { it.delete() }
            throw e
        } finally { created.forEach { it.close() } }
    }

    private suspend fun copyOne(workspace: File, gate: WorkspaceFileGate, base: String, room: () -> AttachmentFailureReason?,
        open: () -> InputStream, maxFileBytes: Long = MAX_BYTES): GatedFile {
        workspace.mkdirs()
        val (_, g) = gate.createNumbered(workspace, INBOX, base, max = 1000)
        var size = 0L
        try {
            open().use { input ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val r = input.read(buf)
                    if (r < 0) break
                    size += r
                    if (size > maxFileBytes) throw AttachmentLimitException(AttachmentFailureReason.TOO_LARGE)
                    if (size % CHECK_EVERY < r) room()?.let { throw AttachmentLimitException(it) }
                    g.write(if (r == buf.size) buf else buf.copyOf(r))
                }
            }
            return g
        } catch (e: Throwable) {
            try { g.delete() } finally { g.close() }
            throw e
        }
    }

    private fun GatedFile.entry() = "${SandboxPaths.WORKSPACE}/$INBOX/$name" to currentSize()

    private const val INBOX = "inbox"

    private fun displayName(context: Context, uri: Uri): String? =
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()
}
