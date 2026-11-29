package com.orbit.assistant.files.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.orbit.assistant.R
import com.orbit.assistant.cap.sandbox.SandboxDirs
import com.orbit.assistant.chat.AttachFilesProvider
import com.orbit.assistant.chat.SharedFile
import com.orbit.assistant.chat.SharedDraftCopy
import com.orbit.assistant.chat.WorkspaceResolver
import com.orbit.assistant.core.cap.sandbox.ShareRules
import com.orbit.assistant.ui.viewer.FileViewer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import com.orbit.assistant.chat.ui.AttachFiles
import com.orbit.assistant.chat.ui.ChatViewModel
import com.orbit.assistant.chat.ui.PendingAttachment
import com.orbit.assistant.settings.ui.models.use
import com.orbit.assistant.voice.ui.nameOf

/** \u6587\u4ef6\u5e93\u7684\u6765\u6e90\uff1b\u5de5\u4f5c\u533a\u8def\u5f84\u5fc5\u987b\u662f /workspace/ \u4e0b\u7684\u8def\u5f84\u3002 */
sealed interface LibraryFileHandle {
    data class Workspace(val conversationId: String, val path: String) : LibraryFileHandle
    data class Exported(val file: SharedFile) : LibraryFileHandle
}

enum class LibraryAttachmentResult { Added, Full, Unavailable, Failed }

/** \u6279\u91cf\u52a0\u5165\u524d\u7684\u89c4\u5212\uff1b[accepted] \u5df2\u53bb\u6389\u91cd\u590d\u6765\u6e90\u5e76\u622a\u5230\u76ee\u6807\u8349\u7a3f\u7684\u5269\u4f59\u69fd\u4f4d\u3002 */
data class LibraryAddPlan(
    val accepted: List<LibraryFileHandle>,
    val duplicates: Int,
    val overLimit: Int,
)

/** \u5df2\u7ecf\u590d\u5236\u597d\u3001\u7b49\u7740\u5408\u5e76\u7684\u4e00\u9879\uff1b[release] \u5728\u6ca1\u88ab\u6536\u4e0b\u65f6\u91ca\u653e\u526f\u672c\u3002 */
data class LibraryStaged(
    val attachment: PendingAttachment,
    val source: LibraryFileHandle,
    val release: () -> Unit,
)

/** \u4e00\u6279\u6587\u4ef6\u5408\u5e76\u8fdb\u8349\u7a3f\u7684\u7ed3\u679c\uff1b[unavailable] \u8868\u793a\u76ee\u6807\u8349\u7a3f\u6574\u6279\u6536\u4e0d\u4e0b\u3002 */
data class LibraryMergeResult(
    val added: Int,
    val duplicates: Int,
    val full: Int,
    val unavailable: Boolean = false,
)

/** \u6587\u4ef6\u5e93\u6279\u91cf\u52a0\u5165\u7684\u6700\u7ec8\u7ed3\u679c\uff0c\u4f9b\u754c\u9762\u6c47\u603b\u63d0\u793a\u3002 */
data class LibraryBatchOutcome(
    val added: Int,
    val duplicates: Int,
    val overLimit: Int,
    val failed: List<String>,
    val unavailable: Boolean = false,
) {
    val accepted: Int get() = added + duplicates
}

/** \u6587\u4ef6\u5e93\u591a\u9009\u5206\u4eab\u7684\u7ed3\u679c\uff1b[shared] \u662f\u4ea4\u7ed9\u7cfb\u7edf\u5206\u4eab\u9762\u677f\u7684\u6587\u4ef6\u6570\u3002 */
data class LibraryShareOutcome(val shared: Int, val failed: List<String>)

/** \u6587\u4ef6\u5e93\u64cd\u4f5c\u3002\u5de5\u4f5c\u533a\u6587\u4ef6\u7ecf\u95f8\u95e8\u590d\u5236\uff1b\u5bfc\u51fa\u6587\u4ef6\u9884\u89c8\u548c\u5206\u4eab\u4f7f\u7528\u539f MediaStore URI\u3002 */
object LibraryFileActions {
    private val startupLock = Any()
    private var orphanCleanupDone = false

    /** \u666e\u901a\u9644\u4ef6\u8349\u7a3f\u4e0d\u8de8\u8fdb\u7a0b\u6062\u590d\uff1b\u672c\u8fdb\u7a0b\u9996\u6b21\u521b\u5efa\u526f\u672c\u524d\u6e05\u7406\u4e0a\u6b21\u8fdb\u7a0b\u9057\u7559\u7684\u526f\u672c\u3002 */
    private fun cleanupOrphanedDraftCopies(context: Context) = synchronized(startupLock) {
        if (!orphanCleanupDone) {
            File(context.filesDir, "library-attachments").listFiles()?.forEach { it.deleteRecursively() }
            orphanCleanupDone = true
        }
    }

    /** \u5373\u65f6\u68c0\u67e5\uff0c\u53ea\u4ee3\u8868\u68c0\u67e5\u65f6\u53ef\u8bfb\uff1b\u540e\u7eed\u64cd\u4f5c\u4ecd\u4f1a\u91cd\u65b0\u6253\u5f00\u6765\u6e90\u3002 */
    suspend fun isAvailable(context: Context, source: LibraryFileHandle): Boolean = withContext(Dispatchers.IO) {
        try {
            when (source) {
                is LibraryFileHandle.Workspace -> {
                    require(source.conversationId.isNotBlank())
                    val rel = requireNotNull(AttachFiles.relative(source.path))
                    val dirs = SandboxDirs(context)
                    dirs.gate.openRead(dirs.workspace(WorkspaceResolver.resolveFor(context, source.conversationId)), rel).use { it.input().read() }
                }
                is LibraryFileHandle.Exported -> {
                    val uri = Uri.parse(source.file.uri)
                    require(uri.scheme == "content" && uri.authority == "media")
                    requireNotNull(context.contentResolver.openInputStream(uri)).use { it.read() }
                }
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    suspend fun preview(context: Context, source: LibraryFileHandle): Boolean =
        show(context, source) { uri, name -> FileViewer.open(context, uri, name) }

    suspend fun share(context: Context, source: LibraryFileHandle): Boolean =
        show(context, source) { uri, name -> FileViewer.share(context, uri, name) }

    /**
     * \u591a\u9009\u5206\u4eab\uff1a\u5de5\u4f5c\u533a\u6587\u4ef6\u5148\u590d\u5236\u5230\u7f13\u5b58\u5e76\u6362\u6210 FileProvider URI\uff0c\u5bfc\u51fa\u6587\u4ef6\u76f4\u63a5\u7528\u539f URI\u3002
     * \u90e8\u5206\u6587\u4ef6\u51c6\u5907\u5931\u8d25\u65f6\u4ecd\u7136\u5206\u4eab\u5176\u4f59\u6587\u4ef6\uff0c\u5931\u8d25\u9879\u4ea4\u7ed9\u754c\u9762\u6c47\u603b\u3002
     */
    suspend fun shareAll(
        context: Context,
        sources: List<LibraryFileHandle>,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): LibraryShareOutcome {
        val caller = currentCoroutineContext()
        val staged = mutableListOf<File>()
        var opened = false
        return withContext(NonCancellable) {
            try {
                val uris = ArrayList<Uri>(sources.size)
                val failed = mutableListOf<String>()
                withContext(Dispatchers.Main.immediate) { onProgress(0, sources.size) }
                sources.forEachIndexed { index, source ->
                    caller.ensureActive()
                    val uri = prepareShare(context, source, staged)
                    if (uri == null) failed += nameOf(source) else uris += uri
                    withContext(Dispatchers.Main.immediate) { onProgress(index + 1, sources.size) }
                }
                if (uris.isEmpty()) return@withContext LibraryShareOutcome(0, failed)
                val started = withContext(Dispatchers.Main.immediate) {
                    caller.ensureActive()
                    startShare(context, uris)
                }
                if (!started) {
                    staged.forEach { runCatching { it.parentFile?.deleteRecursively() } }
                    return@withContext LibraryShareOutcome(0, sources.map(::nameOf))
                }
                opened = true
                LibraryShareOutcome(uris.size, failed)
            } catch (e: kotlinx.coroutines.CancellationException) {
                if (!opened) staged.forEach { runCatching { it.parentFile?.deleteRecursively() } }
                throw e
            } catch (_: Exception) {
                if (!opened) staged.forEach { runCatching { it.parentFile?.deleteRecursively() } }
                LibraryShareOutcome(0, sources.map(::nameOf))
            }
        }
    }

    private suspend fun prepareShare(
        context: Context,
        source: LibraryFileHandle,
        staged: MutableList<File>,
    ): Uri? = when (source) {
        is LibraryFileHandle.Exported ->
            if (isAvailable(context, source)) Uri.parse(source.file.uri) else null
        is LibraryFileHandle.Workspace -> {
            val copy = stage(context, source, forDraft = false) ?: return null
            staged += copy.file
            Uri.parse(copy.attachment.uri)
        }
    }

    private fun startShare(context: Context, uris: List<Uri>): Boolean = try {
        val send = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris.first())
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE)
                .putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        }.setType(shareMime(uris.map { runCatching { context.contentResolver.getType(it) }.getOrNull() }))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        // ClipData \u8ba9\u6388\u6743\u8986\u76d6\u6240\u6709 URI\uff1b\u90e8\u5206\u63a5\u6536\u65b9\u4e5f\u9760\u5b83\u62ff\u6587\u4ef6\u540d\u548c\u7c7b\u578b\u3002
        val clip = runCatching { ClipData.newUri(context.contentResolver, "", uris.first()) }
            .getOrElse { ClipData.newRawUri("", uris.first()) }
        uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
        send.clipData = clip
        context.startActivity(
            Intent.createChooser(send, context.getString(R.string.file_library_share))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        true
    } catch (_: Exception) {
        false
    }

    /** \u5148\u590d\u5236\u6765\u6e90\uff0c\u518d\u5728\u4e3b\u7ebf\u7a0b\u5408\u5e76\u76ee\u6807\u8349\u7a3f\uff1b\u590d\u5236\u671f\u95f4\u5207\u6362\u4f1a\u8bdd\u4e0d\u4f1a\u6539\u53d8\u76ee\u6807\u3002 */
    suspend fun addToDraft(context: Context, viewModel: ChatViewModel, targetConversationId: String,
                           source: LibraryFileHandle): LibraryAttachmentResult {
        val caller = currentCoroutineContext()
        return withContext(NonCancellable) {
            val copy = stage(context, source, forDraft = true) ?: return@withContext LibraryAttachmentResult.Failed
            var accepted = false
            try {
                val result = withContext(Dispatchers.Main.immediate) {
                    caller.ensureActive()
                    viewModel.addLibraryAttachment(targetConversationId, copy.attachment, source) { copy.file.parentFile?.deleteRecursively() }
                }
                accepted = result == LibraryAttachmentResult.Added
                result
            } finally {
                if (!accepted) copy.file.parentFile?.deleteRecursively()
            }
        }
    }

    /**
     * \u6279\u91cf\u52a0\u5165:\u5148\u6309\u76ee\u6807\u8349\u7a3f\u89c4\u5212,\u518d\u9010\u4e2a\u590d\u5236,\u6700\u540e\u4e00\u6b21\u5408\u5e76\u3002
     * \u590d\u5236\u671f\u95f4\u53d6\u6d88\u65f6,\u5f53\u524d\u6587\u4ef6\u590d\u5236\u5b8c\u5c31\u505c,\u6ca1\u5408\u5e76\u7684\u526f\u672c\u5168\u90e8\u91ca\u653e\u3002
     */
    suspend fun addAllToDraft(
        context: Context,
        viewModel: ChatViewModel,
        targetConversationId: String,
        sources: List<LibraryFileHandle>,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): LibraryBatchOutcome {
        val caller = currentCoroutineContext()
        return withContext(NonCancellable) {
            val plan = withContext(Dispatchers.Main.immediate) {
                caller.ensureActive()
                viewModel.planLibraryAttachments(targetConversationId, sources)
            } ?: return@withContext LibraryBatchOutcome(0, 0, 0, emptyList(), unavailable = true)
            val staged = mutableListOf<LibraryStaged>()
            val failed = mutableListOf<String>()
            // \u5408\u5e76\u8c03\u7528\u4e00\u65e6\u8fd4\u56de,\u526f\u672c\u5c31\u5f52 ChatViewModel \u7ba1;\u53d6\u6d88\u6216\u5f02\u5e38\u65f6\u53ea\u91ca\u653e\u8fd8\u6ca1\u5408\u5e76\u7684\u3002
            var committed = false
            try {
                withContext(Dispatchers.Main.immediate) { onProgress(0, plan.accepted.size) }
                plan.accepted.forEachIndexed { index, source ->
                    caller.ensureActive()
                    val copy = stage(context, source, forDraft = true)
                    if (copy == null) failed += nameOf(source)
                    else staged += LibraryStaged(copy.attachment, source) { copy.file.parentFile?.deleteRecursively() }
                    withContext(Dispatchers.Main.immediate) { onProgress(index + 1, plan.accepted.size) }
                }
                val merged = withContext(Dispatchers.Main.immediate) {
                    caller.ensureActive()
                    viewModel.addLibraryAttachments(targetConversationId, staged, plan.overLimit).also { committed = true }
                }
                LibraryBatchOutcome(
                    added = merged.added,
                    duplicates = plan.duplicates + merged.duplicates,
                    overLimit = plan.overLimit + merged.full,
                    failed = failed,
                    unavailable = merged.unavailable,
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                if (!committed) staged.forEach { runCatching { it.release() } }
                throw e
            } catch (_: Exception) {
                if (!committed) staged.forEach { runCatching { it.release() } }
                LibraryBatchOutcome(0, plan.duplicates, plan.overLimit, failed, unavailable = false)
            }
        }
    }

    private fun nameOf(source: LibraryFileHandle): String = when (source) {
        is LibraryFileHandle.Workspace -> source.path.substringAfterLast('/')
        is LibraryFileHandle.Exported -> source.file.name
    }

    private suspend fun show(context: Context, source: LibraryFileHandle, open: (Uri, String) -> Unit): Boolean {
        if (source is LibraryFileHandle.Exported) {
            if (!isAvailable(context, source)) return false
            return try {
                withContext(Dispatchers.Main.immediate) {
                    open(Uri.parse(source.file.uri), source.file.name)
                }
                true
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
        }
        val caller = currentCoroutineContext()
        return withContext(NonCancellable) {
            val copy = stage(context, source, forDraft = false) ?: return@withContext false
            var opened = false
            try {
                withContext(Dispatchers.Main.immediate) {
                    caller.ensureActive()
                    open(Uri.parse(copy.attachment.uri), copy.attachment.name)
                }
                opened = true
                true
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            } finally {
                if (!opened) copy.file.parentFile?.deleteRecursively()
            }
        }
    }

    /**
     * \u526f\u672c\u7684\u6587\u4ef6\u540d:\u8def\u5f84\u5206\u9694\u7b26\u548c\u63a7\u5236\u5b57\u7b26\u6362\u6210 `_`,\u6309 UTF-8 \u5b57\u8282\u622a\u77ed(\u6587\u4ef6\u540d\u4e0a\u9650 255 \u5b57\u8282,\u590d\u5236\u65f6\u8fd8\u8981\u63a5 `.tmp`),
     * \u4fdd\u7559\u6269\u5c55\u540d\u3001\u4e0d\u5288\u5f00\u5b57(\u653e\u8fdb\u8349\u7a3f\u3001\u9884\u89c8\u90fd\u6309\u6269\u5c55\u540d\u8ba4\u7c7b\u578b),\u548c\u5bfc\u51fa\u3001\u5bfc\u5165\u9644\u4ef6\u7528\u7684\u662f\u540c\u4e00\u4e2a\u51fd\u6570\u3002
     */
    internal fun copyName(raw: String): String =
        ShareRules.fitName(raw.replace(Regex("[\\\\/\\u0000-\\u001f]"), "_"))
            .takeUnless { it.isBlank() || it == "." || it == ".." } ?: "attachment"

    private data class Copy(val file: File, val attachment: PendingAttachment)

    private suspend fun stage(context: Context, source: LibraryFileHandle, forDraft: Boolean): Copy? =
        withContext(Dispatchers.IO + NonCancellable) {
            cleanupOrphanedDraftCopies(context)
            val name = copyName(when (source) {
                is LibraryFileHandle.Workspace -> source.path.substringAfterLast('/')
                is LibraryFileHandle.Exported -> source.file.name
            })
            val root = if (forDraft) File(context.filesDir, "library-attachments") else File(context.cacheDir, "library-viewing")
            if (!forDraft) {
                val cutoff = System.currentTimeMillis() - 24 * 60 * 60_000L
                root.listFiles()?.filter { it.lastModified() < cutoff }?.forEach { it.deleteRecursively() }
            }
            val dir = File(root, UUID.randomUUID().toString())
            try {
                check(dir.mkdirs())
                val file = File(dir, name)
                val tmp = File(dir, "$name.tmp")
                when (source) {
                    is LibraryFileHandle.Workspace -> {
                        require(source.conversationId.isNotBlank())
                        val rel = requireNotNull(AttachFiles.relative(source.path))
                        val dirs = SandboxDirs(context)
                        dirs.gate.openRead(dirs.workspace(WorkspaceResolver.resolveFor(context, source.conversationId)), rel).use { gated ->
                            SharedDraftCopy.copy(gated.input(), tmp, file) { dir.usableSpace }
                        }
                    }
                    is LibraryFileHandle.Exported -> {
                        val uri = Uri.parse(source.file.uri)
                        require(uri.scheme == "content" && uri.authority == "media")
                        requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                            SharedDraftCopy.copy(input, tmp, file) { dir.usableSpace }
                        }
                    }
                }
                dir.setLastModified(System.currentTimeMillis())
                val uri = FileProvider.getUriForFile(context, AttachFilesProvider.authority(context.packageName), file)
                Copy(file, PendingAttachment(uri.toString(), name, file.length()))
            } catch (_: Exception) {
                dir.deleteRecursively()
                null
            }
        }
}

/** \u5206\u4eab\u65f6\u7528\u7684 MIME\uff1a\u5168\u662f\u56fe\u7247\u7528 image/*\uff0c\u540c\u4e00\u7c7b\u578b\u7528\u5177\u4f53\u7c7b\u578b\uff0c\u6df7\u5408\u6216\u672a\u77e5\u7528 */*\u3002 */
internal fun shareMime(types: List<String?>): String {
    if (types.isEmpty() || types.any { it.isNullOrBlank() }) return "*/*"
    val known = types.filterNotNull()
    return when {
        known.size == 1 -> known.first()
        known.all { it.startsWith("image/") } -> "image/*"
        known.distinct().size == 1 -> known.first()
        else -> "*/*"
    }
}
