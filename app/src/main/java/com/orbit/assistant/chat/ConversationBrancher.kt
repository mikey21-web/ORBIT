package com.orbit.assistant.chat

import android.content.Context
import com.orbit.assistant.cap.sandbox.SandboxDirs
import com.orbit.assistant.cap.sandbox.WorkspaceKey
import com.orbit.assistant.core.workspace.SandboxPaths
import com.orbit.assistant.core.workspace.SandboxError
import com.orbit.assistant.core.workspace.WorkspaceFileGate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardOpenOption
import java.util.UUID

/** \u590d\u5236\u5206\u652f\u5de5\u4f5c\u533a\u7684\u7ed3\u679c:[skipped] \u662f\u6ca1\u6536\u4e0b\u7684\u9879(\u7b26\u53f7\u94fe\u63a5\u3001\u8d8a\u754c\u8def\u5f84\u3001\u975e\u5e38\u89c4\u6587\u4ef6);[truncated] \u4e3a true \u65f6\u8d85\u8fc7\u4e0a\u9650\u3001\u4e00\u4e2a\u6587\u4ef6\u90fd\u6ca1\u590d\u5236\u3002 */
data class BranchCopyResult(
    val copied: Int,
    val skipped: Int = 0,
    /** \u8d85\u8fc7\u4e0a\u9650\u3001\u4e2d\u6b62\u590d\u5236\u3002 */
    val truncated: Boolean = false,
)

/** \u91cd\u65b0\u95ee\u65f6\uff0c\u6bcf\u4e2a\u8bf7\u6c42\u7684\u9644\u4ef6\u5728\u672c\u6b21\u590d\u5236\u4e2d\u7684\u7ed3\u679c\u3002 */
enum class RetryAttachmentStatus { COPIED, MISSING, OVER_LIMIT, FAILED }

data class RetryAttachmentResult(val path: String, val status: RetryAttachmentStatus, val sizeBytes: Long? = null)

/** \u5206\u652f\u65f6\u590d\u5236\u6e90\u5bf9\u8bdd\u7684\u5de5\u4f5c\u533a(\u53ea\u8981\u7528\u6237\u9644\u4ef6 inbox/);\u9636\u6bb5 2 \u7531\u5bf9\u8bdd\u89c6\u56fe\u6ce8\u5165\u3002 */
interface BranchWorkspace {
    /**
     * \u53ea\u590d\u5236\u6e90\u5bf9\u8bdd\u5de5\u4f5c\u533a\u7684 inbox/;\u76ee\u6807\u5de5\u4f5c\u533a\u4e0d\u5b58\u5728\u5c31\u5efa\u3002
     * \u6e90\u5de5\u4f5c\u533a/\u6c99\u7bb1\u4e0d\u53ef\u7528\u3001\u6e90\u6ca1\u6709 inbox \u65f6\u8fd4\u56de null;\u76ee\u6807\u5df2\u6709 inbox \u65f6\u4e0d\u8986\u76d6,\u8fd4\u56de skipped = 1\u3002
     */
    suspend fun copyInbox(
        sourceId: String,
        targetId: String,
        maxBytes: Long = 200L * 1024 * 1024,
    ): BranchCopyResult?

    /** \u590d\u5236\u4e00\u6b21 inbox\uff0c\u6309\u8f93\u5165\u987a\u5e8f\u8fd4\u56de\u6bcf\u4e2a\u6c99\u7bb1\u8def\u5f84\u7684\u7ed3\u679c\uff1b\u53ea\u6709\u672c\u6b21\u5b9e\u9645\u63d0\u4ea4\u7684\u6587\u4ef6\u624d\u662f COPIED\u3002 */
    suspend fun copyInboxForRetry(
        sourceId: String,
        targetId: String,
        paths: List<String>,
        maxBytes: Long = 200L * 1024 * 1024,
    ): List<RetryAttachmentResult> = paths.map { RetryAttachmentResult(it, RetryAttachmentStatus.FAILED) }

    /** \u53d1\u9001\u524d\u68c0\u67e5\u76ee\u6807\u5de5\u4f5c\u533a\u4e2d\u7684\u6587\u4ef6\u662f\u5426\u4ecd\u53ef\u5b89\u5168\u8bfb\u53d6\u3002COPIED \u8868\u793a\u5f53\u524d\u53ef\u8bfb\u3002 */
    suspend fun checkInboxAttachments(targetId: String, paths: List<String>): List<RetryAttachmentResult> =
        paths.map { RetryAttachmentResult(it, RetryAttachmentStatus.FAILED) }
}

/** \u624b\u673a\u4e0a\u7684\u5b9e\u73b0:\u4e24\u4e2a\u5de5\u4f5c\u533a\u90fd\u5728 files/sandbox/ \u91cc,\u590d\u5236\u65f6\u62ff\u540c\u4e00\u628a\u6811\u9501,\u548c\u91cd\u7f6e\u3001\u4efb\u52a1\u5171\u7528\u5de5\u4f5c\u533a\u4e92\u65a5\u3002 */
class AndroidBranchWorkspace(
    private val dirs: SandboxDirs,
    private val resolveWorkspace: (String) -> WorkspaceKey = WorkspaceKey::Conversation,
) : BranchWorkspace {
    constructor(context: Context) : this(SandboxDirs(context), WorkspaceResolver.resolver(context))

    override suspend fun copyInbox(sourceId: String, targetId: String, maxBytes: Long): BranchCopyResult? =
        dirs.tree.shared {
            withContext(Dispatchers.IO) {
                val src = resolveWorkspace(sourceId)
                val dst = resolveWorkspace(targetId)
                if (src == dst) return@withContext null
                val srcDir = dirs.workspace(src)
                val dstDir = dirs.workspace(dst)
                val inbox = copyInboxTree(srcDir, dstDir, maxBytes) ?: return@withContext null
                val audio = copyGeneratedAudioTree(srcDir, dstDir, maxBytes) ?: return@withContext inbox
                val images = copyGeneratedImagesTree(srcDir, dstDir, maxBytes) ?: return@withContext inbox
                BranchCopyResult(
                    copied = inbox.copied + audio.copied + images.copied,
                    skipped = inbox.skipped + audio.skipped + images.skipped,
                    truncated = inbox.truncated || audio.truncated || images.truncated,
                )
                val video = copyGeneratedVideoTree(srcDir, dstDir, maxBytes) ?: return@withContext inbox
                BranchCopyResult(inbox.copied + audio.copied + video.copied, inbox.skipped + audio.skipped + video.skipped,
                    inbox.truncated || audio.truncated || video.truncated)
            }
        }

    override suspend fun copyInboxForRetry(
        sourceId: String, targetId: String, paths: List<String>, maxBytes: Long,
    ): List<RetryAttachmentResult> = dirs.tree.shared {
        withContext(Dispatchers.IO) {
            val src = resolveWorkspace(sourceId)
            val dst = resolveWorkspace(targetId)
            if (src == dst) return@withContext checkRetryAttachments(dirs.workspace(dst), paths, dirs.gate)
            val context = currentCoroutineContext()
            copyRetryAttachments(dirs.workspace(src), dirs.workspace(dst), paths, maxBytes, dirs.gate) { context.ensureActive() }
        }
    }

    override suspend fun checkInboxAttachments(targetId: String, paths: List<String>): List<RetryAttachmentResult> =
        dirs.tree.shared { withContext(Dispatchers.IO) { checkRetryAttachments(dirs.workspace(resolveWorkspace(targetId)), paths, dirs.gate) } }
}

private const val INBOX = "inbox"
private const val INBOX_PREFIX = "${SandboxPaths.WORKSPACE}/inbox/"

private fun retryRelative(path: String): String? {
    if (!path.startsWith(INBOX_PREFIX)) return null
    val parts = path.removePrefix(INBOX_PREFIX).split('/')
    if (parts.any { it.isEmpty() || it == "." || it == ".." || '\\' in it || '\u0000' in it }) return null
    return "inbox/" + parts.joinToString("/")
}

private fun failureStatus(e: Exception): RetryAttachmentStatus =
    if (e is SandboxError && e.code == WorkspaceFileGate.FILE_NOT_FOUND) RetryAttachmentStatus.MISSING
    else RetryAttachmentStatus.FAILED

internal fun checkRetryAttachments(workspace: File, paths: List<String>, gate: WorkspaceFileGate): List<RetryAttachmentResult> =
    paths.map { path ->
        val rel = retryRelative(path)
        if (rel == null) RetryAttachmentResult(path, RetryAttachmentStatus.FAILED)
        else try {
            gate.openRead(workspace, rel).use { RetryAttachmentResult(path, RetryAttachmentStatus.COPIED, it.currentSize()) }
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            RetryAttachmentResult(path, failureStatus(e))
        }
    }

/** \u4f18\u5148\u590d\u5236\u8bf7\u6c42\u9879\uff0c\u518d\u590d\u5236\u5176\u4f59\u5386\u53f2\u9644\u4ef6\uff1b\u6bcf\u4e2a\u76ee\u6807\u6587\u4ef6\u72ec\u7acb\u63d0\u4ea4\uff0c\u5931\u8d25\u4ec5\u5220\u9664\u672c\u6b21\u521b\u5efa\u7684\u6587\u4ef6\u3002 */
internal fun copyRetryAttachments(
    source: File, target: File, paths: List<String>, maxBytes: Long, gate: WorkspaceFileGate,
    ensureActive: () -> Unit = {},
): List<RetryAttachmentResult> {
    val requested = paths.distinct()
    val all = LinkedHashSet(requested)
    val inbox = File(source, INBOX)
    fun collect(dir: File, prefix: String) {
        ensureActive()
        if (Files.isSymbolicLink(dir.toPath())) return
        for (child in dir.listFiles().orEmpty().sortedBy { it.name }) {
            if (Files.isSymbolicLink(child.toPath())) continue
            val path = "$prefix${child.name}"
            if (child.isDirectory) collect(child, "$path/")
            else if (child.isFile && retryRelative(path) != null) all.add(path)
        }
    }
    collect(inbox, INBOX_PREFIX)
    var remaining = maxBytes.coerceAtLeast(0)
    val results = mutableMapOf<String, RetryAttachmentResult>()
    for (path in all) {
        ensureActive()
        val rel = retryRelative(path)
        if (rel == null) {
            results[path] = RetryAttachmentResult(path, RetryAttachmentStatus.FAILED)
            continue
        }
        var sourceOpened = false
        try {
            gate.openRead(source, rel).use { input ->
                sourceOpened = true
                if (input.currentSize() > remaining) {
                    results[path] = RetryAttachmentResult(path, RetryAttachmentStatus.OVER_LIMIT)
                } else {
                    if (!target.isDirectory && !target.mkdirs()) throw IOException("cannot create target workspace")
                    gate.createNew(target, rel).use { output ->
                        try {
                            var written = 0L
                            val buffer = ByteArray(64 * 1024)
                            val stream = input.input()
                            while (true) {
                                ensureActive()
                                val n = stream.read(buffer)
                                if (n < 0) break
                                if (n.toLong() > remaining - written) throw RetryLimitException()
                                output.write(if (n == buffer.size) buffer else buffer.copyOf(n))
                                written += n
                            }
                            remaining -= written
                            results[path] = RetryAttachmentResult(path, RetryAttachmentStatus.COPIED, written)
                        } catch (e: Throwable) {
                            output.delete()
                            throw e
                        }
                    }
                }
            }
        } catch (e: CancellationException) { throw e } catch (e: RetryLimitException) {
            results[path] = RetryAttachmentResult(path, RetryAttachmentStatus.OVER_LIMIT)
        } catch (e: Exception) {
            results[path] = RetryAttachmentResult(path, if (sourceOpened) RetryAttachmentStatus.FAILED else failureStatus(e))
        }
    }
    return paths.map { results.getValue(it) }
}

private class RetryLimitException : IOException()

/**
 * \u628a [source]/inbox \u590d\u5236\u5230 [target]/inbox:\u53ea\u6536\u666e\u901a\u6587\u4ef6,\u4e0d\u8ddf\u968f\u7b26\u53f7\u94fe\u63a5,\u8def\u5f84\u89c4\u8303\u5316\u540e\u5fc5\u987b\u4ecd\u5728\u5404\u81ea\u76ee\u5f55\u4e0b;
 * \u5148\u590d\u5236\u5230 target/.inbox-tmp-<uuid>,\u5168\u90e8\u6210\u529f\u540e\u518d\u6539\u540d\u3002\u8d85\u8fc7 [maxBytes] \u5c31\u4e2d\u6b62\u3001\u5220\u6389\u4e34\u65f6\u76ee\u5f55,\u8fd4\u56de
 * `BranchCopyResult(copied = 0, truncated = true)`,\u4e0d\u7559\u534a\u6210\u54c1\u3002
 * \u6e90\u6ca1\u6709 inbox \u8fd4\u56de null;\u76ee\u6807\u5df2\u6709 inbox \u4e0d\u8986\u76d6,\u8fd4\u56de `BranchCopyResult(copied = 0, skipped = 1)`;
 * \u590d\u5236\u4e2d\u51fa\u9519\u4e5f\u8fd4\u56de null\u3002\u4e0d\u62ff\u6811\u9501,\u624b\u673a\u5b9e\u73b0\u5728\u9501\u91cc\u8c03\u5b83\u3002
 */
internal fun copyInboxTree(source: File, target: File, maxBytes: Long): BranchCopyResult? =
    copyTree(source, target, INBOX, maxBytes, ".inbox-tmp-")

/** \u5206\u652f\u65f6\u628a\u8fd9\u4e00\u8f6e\u751f\u6210\u7684\u56fe\u4e5f\u5e26\u4e0a:\u590d\u5236 [source]/out/images \u5230 [target]/out/images(\u89c4\u5219\u540c inbox)\u3002 */
internal fun copyGeneratedImagesTree(source: File, target: File, maxBytes: Long): BranchCopyResult? =
    copyTree(source, target, "out/images", maxBytes, ".images-tmp-")

private fun copyTree(source: File, target: File, sub: String, maxBytes: Long, tmpPrefix: String): BranchCopyResult? {
    val sourceDir = File(source, sub)
    if (!sourceDir.isDirectory || Files.isSymbolicLink(sourceDir.toPath())) return null
    val sourceRoot = sourceDir.canonicalFile.toPath()
    if (!target.isDirectory && !target.mkdirs()) return null
    val dest = File(target, sub)
    if (dest.exists() || Files.isSymbolicLink(dest.toPath())) return BranchCopyResult(copied = 0, skipped = 1)
    dest.parentFile?.let { mkdirs(it.toPath()) }
    val tmp = File(target, "$tmpPrefix${UUID.randomUUID()}")
    if (!tmp.mkdirs()) return null
    val tmpRoot = tmp.canonicalFile.toPath()
    var copied = 0
    var skipped = 0
    var bytes = 0L
    var truncated = false

    fun walk(dir: File, rel: Path) {
        val children = dir.listFiles() ?: throw IOException("cannot list: $dir")
        for (child in children.sortedBy { it.name }) {
            if (truncated) return
            if (Files.isSymbolicLink(child.toPath())) {
                skipped++
                continue
            }
            val real = child.canonicalFile.toPath()
            if (!real.startsWith(sourceRoot)) {
                skipped++
                continue
            }
            val dst = tmpRoot.resolve(rel.resolve(child.name)).normalize()
            if (!dst.startsWith(tmpRoot)) {
                skipped++
                continue
            }
            when {
                child.isDirectory -> {
                    mkdirs(dst)
                    walk(child, rel.resolve(child.name))
                }
                child.isFile -> {
                    val written = copyFile(child, dst, maxBytes - bytes)
                    if (written == null) {
                        truncated = true
                        return
                    }
                    bytes += written
                    copied++
                }
                // \u7ba1\u9053\u3001\u5957\u63a5\u5b57\u7b49\u7528\u6237\u9644\u4ef6\u6ca1\u6709\u7684\u4e1c\u897f\u4e0d\u590d\u5236
                else -> skipped++
            }
        }
    }

    try {
        walk(sourceDir, Paths.get(""))
    } catch (e: Exception) {
        tmp.deleteRecursively()
        return null
    }
    if (truncated) {
        tmp.deleteRecursively()
        return BranchCopyResult(copied = 0, truncated = true)
    }
    if (!tmp.renameTo(dest)) {
        tmp.deleteRecursively()
        return null
    }
    return BranchCopyResult(copied, skipped)
}

internal fun copyGeneratedAudioTree(source: File, target: File, maxBytes: Long): BranchCopyResult? =
    copyGeneratedTree(source, target, "out/audio", "audio", maxBytes)

internal fun copyGeneratedVideoTree(source: File, target: File, maxBytes: Long): BranchCopyResult? =
    copyGeneratedTree(source, target, "out/video", "video", maxBytes)

private fun copyGeneratedTree(source: File, target: File, outDir: String, tag: String, maxBytes: Long): BranchCopyResult? {
    val sourceInbox = File(source, outDir)
    if (!sourceInbox.isDirectory || Files.isSymbolicLink(sourceInbox.toPath())) return null
    val sourceRoot = sourceInbox.canonicalFile.toPath()
    if (!target.isDirectory && !target.mkdirs()) return null
    val dest = File(target, outDir)
    if (dest.exists() || Files.isSymbolicLink(dest.toPath())) return BranchCopyResult(copied = 0, skipped = 1)
    val tmp = File(target, ".$tag-tmp-${UUID.randomUUID()}")
    if (!tmp.mkdirs()) return null
    val tmpRoot = tmp.canonicalFile.toPath()
    var copied = 0
    var skipped = 0
    var bytes = 0L
    var truncated = false

    fun walk(dir: File, rel: Path) {
        val children = dir.listFiles() ?: throw IOException("cannot list: $dir")
        for (child in children.sortedBy { it.name }) {
            if (truncated) return
            if (Files.isSymbolicLink(child.toPath())) {
                skipped++
                continue
            }
            val real = child.canonicalFile.toPath()
            if (!real.startsWith(sourceRoot)) {
                skipped++
                continue
            }
            val dst = tmpRoot.resolve(rel.resolve(child.name)).normalize()
            if (!dst.startsWith(tmpRoot)) {
                skipped++
                continue
            }
            when {
                child.isDirectory -> {
                    mkdirs(dst)
                    walk(child, rel.resolve(child.name))
                }
                child.isFile -> {
                    val written = copyFile(child, dst, maxBytes - bytes)
                    if (written == null) {
                        truncated = true
                        return
                    }
                    bytes += written
                    copied++
                }
                // \u7ba1\u9053\u3001\u5957\u63a5\u5b57\u7b49\u7528\u6237\u9644\u4ef6\u6ca1\u6709\u7684\u4e1c\u897f\u4e0d\u590d\u5236
                else -> skipped++
            }
        }
    }

    try {
        walk(sourceInbox, Paths.get(""))
    } catch (e: Exception) {
        tmp.deleteRecursively()
        return null
    }
    if (truncated) {
        tmp.deleteRecursively()
        return BranchCopyResult(copied = 0, truncated = true)
    }
    if (!tmp.renameTo(dest)) {
        tmp.deleteRecursively()
        return null
    }
    return BranchCopyResult(copied, skipped)
}

/** \u590d\u5236\u4e00\u4e2a\u666e\u901a\u6587\u4ef6,\u6700\u591a\u5199 [max] \u5b57\u8282;\u8d85\u4e86\u8fd4\u56de null(\u4e34\u65f6\u76ee\u5f55\u7531\u8c03\u7528\u65b9\u6574\u4e2a\u5220\u6389)\u3002 */
private fun copyFile(source: File, dest: Path, max: Long): Long? {
    dest.parent?.let(::mkdirs)
    var total = 0L
    Files.newInputStream(source.toPath()).use { input ->
        Files.newOutputStream(dest, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE).use { output ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                total += n
                if (total > max) return null
                output.write(buf, 0, n)
            }
        }
    }
    return total
}

private fun mkdirs(path: Path) {
    val f = path.toFile()
    if (!f.isDirectory && !f.mkdirs()) throw IOException("cannot create directory: $path")
}
