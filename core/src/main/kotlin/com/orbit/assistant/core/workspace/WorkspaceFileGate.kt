package com.orbit.assistant.core.workspace

import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.channels.Channels
import java.util.UUID

/**
 * \u5bbf\u4e3b\u4fa7\u8fdb\u51fa\u6c99\u7bb1\u76ee\u5f55(\u5de5\u4f5c\u533a\u3001\u6280\u80fd\u76ee\u5f55\u3001\u6839\u6587\u4ef6\u7cfb\u7edf)\u7684\u6587\u4ef6\u90fd\u8fc7\u8fd9\u4e00\u9053\u3002
 *
 * \u6c99\u7bb1\u91cc\u7684\u547d\u4ee4\u548c Orbit \u662f\u540c\u4e00\u4e2a\u7528\u6237,\u968f\u65f6\u80fd\u628a\u6587\u4ef6\u6216\u76ee\u5f55\u6362\u6210\u7b26\u53f7\u94fe\u63a5\u3001\u786c\u94fe\u63a5\u6216 FIFO,\u6240\u4ee5\u300c\u5148\u6309\u8def\u5f84\u68c0\u67e5\u3001\u518d\u6309\u8def\u5f84\u4f7f\u7528\u300d
 * \u6321\u4e0d\u4f4f\u3002\u8fd9\u91cc\u6bcf\u4e00\u6bb5\u90fd\u76f8\u5bf9\u4e0a\u4e00\u6bb5\u5df2\u7ecf\u6253\u5f00\u7684\u76ee\u5f55\u53e5\u67c4\u6253\u5f00\u3001\u4e0d\u8ddf\u968f\u94fe\u63a5;\u6700\u540e\u7684\u6587\u4ef6\u53ea\u6253\u5f00\u4e00\u6b21,\u5728\u53e5\u67c4\u4e0a\u6838\u5b9e
 * (\u5b9e\u9645\u4f4d\u7f6e\u4ecd\u5728\u6839\u76ee\u5f55\u91cc\u3001\u662f\u666e\u901a\u6587\u4ef6\u3001\u53ea\u6709\u4e00\u4e2a\u786c\u94fe\u63a5),\u4e4b\u540e\u7684\u8bfb\u5199\u90fd\u5728\u8fd9\u540c\u4e00\u4e2a\u53e5\u67c4\u4e0a\u3002\u5220\u9664\u4e5f\u5148\u8fd9\u6837\u6838\u5b9e\u3002
 *
 * [rel] \u662f\u6839\u76ee\u5f55\u4e0b\u7684\u76f8\u5bf9\u8def\u5f84(`/` \u5206\u9694);`..`\u3001\u7a7a\u5b57\u8282\u4e00\u5f8b\u7b97\u8d8a\u754c\u3002\u9519\u8bef\u90fd\u629b [SandboxError],\u6d88\u606f\u91cc\u4e0d\u5e26\u5bbf\u4e3b\u8def\u5f84\u3002
 */
class WorkspaceFileGate(private val sys: FdSys) {

    /** \u8bfb:\u666e\u901a\u6587\u4ef6\u3001\u53ea\u6709\u4e00\u4e2a\u786c\u94fe\u63a5;[under] \u7ed9\u51fa\u65f6\u6587\u4ef6\u5fc5\u987b\u76f4\u63a5\u5728 `<root>/<under>/` \u91cc\u3002 */
    fun openRead(root: File, rel: String, under: String? = null): GatedFile = open(root, rel, under, OpenHow.READ, createDirs = false)

    /** \u65b0\u5efa(\u5df2\u6709\u540c\u540d\u7684\u62a5 file_exists,\u4ece\u4e0d\u8986\u76d6);\u7f3a\u7684\u76ee\u5f55\u9010\u6bb5\u5efa\u3002 */
    fun createNew(root: File, rel: String, under: String? = null): GatedFile = open(root, rel, under, OpenHow.CREATE_NEW, createDirs = true)

    /** \u5199:\u6ca1\u6709\u5c31\u5efa;\u5df2\u6709\u7684\u6838\u5b9e\u540e\u624d\u622a\u65ad([append] \u65f6\u63a5\u7740\u5199),\u6240\u4ee5\u622a\u65ad\u4e0d\u5230\u94fe\u8fdb\u6765\u7684\u522b\u7684\u6587\u4ef6\u3002 */
    fun openWrite(root: File, rel: String, append: Boolean): GatedFile {
        val g = open(root, rel, null, if (append) OpenHow.APPEND else OpenHow.WRITE, createDirs = true)
        if (!append) try { g.truncate() } catch (e: IOException) { g.close(); throw e }
        return g
    }

    /** \u5728 `<root>/<dir>/` \u91cc\u65b0\u5efa [name];\u91cd\u540d\u65f6\u4f9d\u6b21\u8bd5\u300cname (2).ext\u300d……,\u81f3\u591a [max] \u4e2a\u3002\u8fd4\u56de\u5b9e\u9645\u540d\u5b57\u4e0e\u53e5\u67c4\u3002 */
    fun createNumbered(root: File, dir: String, name: String, max: Int = 999): Pair<String, GatedFile> {
        for (n in 1..max) {
            val candidate = numbered(name, n)
            try {
                return candidate to createNew(root, "$dir/$candidate", under = dir)
            } catch (e: SandboxError) {
                if (e.code != FILE_EXISTS) throw e
            }
        }
        throw SandboxError(FILE_EXISTS, "Too many files with this name.", recoverable = true)
    }

    /** \u6838\u5b9e\u662f\u666e\u901a\u6587\u4ef6\u540e\u624d\u5220\u3002 */
    fun delete(root: File, rel: String, under: String? = null) {
        open(root, rel, under, OpenHow.READ, createDirs = false).use { it.delete() }
    }

    /** \u5efa\u597d\u76ee\u5f55(\u9010\u6bb5,\u4e0d\u8ddf\u968f\u94fe\u63a5)\u3002 */
    fun mkdirs(root: File, rel: String) {
        anchored(root, segments(rel), create = true) { _, _ -> }
    }

    /** \u76ee\u5f55\u91cc\u7684\u540d\u5b57;\u76ee\u5f55\u4e0d\u5b58\u5728\u4e3a\u7a7a\u3002 */
    fun list(root: File, rel: String): List<String> = try {
        anchored(root, segments(rel), create = false) { _, d -> sys.list(d) }
    } catch (e: SandboxError) {
        if (e.code == FILE_NOT_FOUND) emptyList() else throw e
    }

    /**
     * \u6574\u4e2a\u6362\u6389 [rel]:\u5728\u540c\u4e00\u76ee\u5f55\u91cc\u5199\u597d\u4e00\u4efd\u65b0\u7684\u518d\u6539\u540d\u76d6\u4e0a\u3002\u539f\u6765\u90a3\u4e00\u9879\u662f\u94fe\u63a5\u3001FIFO \u6216\u786c\u94fe\u63a5\u90fd\u53ea\u662f\u88ab\u6362\u6389,\u4e0d\u4f1a\u5199\u8fdb\u5b83\u6307\u5411\u7684\u4e1c\u897f\u3002
     */
    fun replace(root: File, rel: String, bytes: ByteArray, mode: Int = 420 /* 0644 */) {
        val segs = segments(rel)
        if (segs.isEmpty()) throw outside()
        anchored(root, segs.dropLast(1), create = true) { rootReal, dir ->
            val tmp = ".orbit-new-" + UUID.randomUUID()
            val f = file(dir, tmp, OpenHow.CREATE_NEW)
            try {
                f.use {
                    verify(it, rootReal, dir, tmp)
                    val buf = ByteBuffer.wrap(bytes)
                    while (buf.hasRemaining()) it.channel().write(buf)
                    sys.chmod(it, mode)
                }
                sys.rename(dir, tmp, segs.last())
            } catch (e: Exception) {
                runCatching { sys.remove(dir, tmp) }
                throw e
            }
        }
    }

    /** \u8ba9 [rel] \u6210\u4e3a\u6307\u5411 [target] \u7684\u7b26\u53f7\u94fe\u63a5(\u5df2\u662f\u5c31\u4e0d\u52a8);\u539f\u6765\u90a3\u4e00\u9879\u6574\u4e2a\u6362\u6389\u3002 */
    fun symlink(root: File, rel: String, target: String) {
        val segs = segments(rel)
        if (segs.isEmpty()) throw outside()
        anchored(root, segs.dropLast(1), create = true) { _, dir ->
            if (sys.readlink(dir, segs.last()) == target) return@anchored
            val tmp = ".orbit-link-" + UUID.randomUUID()
            sys.symlink(dir, tmp, target)
            try { sys.rename(dir, tmp, segs.last()) } catch (e: Exception) { runCatching { sys.remove(dir, tmp) }; throw e }
        }
    }

    /**
     * \u5220\u6389 `<root>/<rel>` \u6574\u68f5\u6811:\u6bcf\u4e00\u5c42\u90fd\u76f8\u5bf9\u4e0a\u4e00\u5c42\u7684\u53e5\u67c4\u6253\u5f00\u3001\u4e0d\u8ddf\u968f\u94fe\u63a5,\u94fe\u63a5\u53ea\u5220\u94fe\u63a5\u672c\u8eab\u3002
     * \u5220\u7684\u8fc7\u7a0b\u4e2d\u88ab\u6362\u6210\u94fe\u63a5\u7684\u76ee\u5f55\u4e0d\u4f1a\u88ab\u8ddf\u8fdb\u53bb\u3002\u53ea\u8bfb\u76ee\u5f55\u5148\u6539\u6210\u53ef\u5199\u3002
     */
    fun deleteTree(root: File, rel: String) {
        val segs = segments(rel)
        if (segs.isEmpty()) throw outside()
        try {
            anchored(root, segs.dropLast(1), create = false) { rootReal, dir -> removeEntry(dir, segs.last(), rootReal, 0) }
        } catch (e: SandboxError) {
            if (e.code != FILE_NOT_FOUND) throw e
        }
    }

    private fun removeEntry(dir: OpenFd, name: String, rootReal: String, depth: Int) {
        val st = sys.lstat(dir, name) ?: return
        if (st.kind == FdStat.Kind.DIR) {
            if (depth > MAX_DEPTH) throw IOException("directory tree too deep to delete")
            // \u6253\u5f00\u524d\u5148\u6309\u540d\u5b57\u628a\u76ee\u5f55\u6539\u6210\u53ef\u5199(\u4e0d\u6253\u5f00\u3001\u4e0d\u8ddf\u94fe\u63a5):\u53ea\u8bfb\u76ee\u5f55\u4e5f\u80fd\u6253\u5f00\u518d\u5220,\u800c\u4e0d\u662f\u5361\u5728 EACCES(#629)\u3002
            runCatching { sys.chmodAt(dir, name, 448 /* 0700 */) }
            val sub = try { sys.openDir(dir, name, create = false) } catch (e: FdSysException) { null }
            if (sub != null) sub.use {
                // \u5220\u7684\u8fc7\u7a0b\u4e2d\u88ab\u632a\u5230\u6839\u76ee\u5f55\u5916\u9762\u7684,\u4e0d\u8ddf\u7740\u5220
                if (!inside(it.realPath(), rootReal)) return
                runCatching { sys.chmod(it, 448 /* 0700 */) }
                for (child in sys.list(it)) removeEntry(it, child, rootReal, depth + 1)
            }
        }
        try { sys.remove(dir, name) } catch (e: FdSysException) { if (e.kind != FdSysException.Kind.NOT_FOUND) throw e }
    }

    private fun open(root: File, rel: String, under: String?, how: OpenHow, createDirs: Boolean): GatedFile {
        val segs = segments(rel)
        if (segs.isEmpty()) throw notAFile()
        if (under != null && segs.dropLast(1) != segments(under)) throw outside()
        val rootFd = openRoot(root)
        val rootReal: String
        val dir: OpenFd
        try {
            rootReal = rootFd.realPath()
            dir = walk(rootFd, segs.dropLast(1), createDirs)
        } catch (e: Exception) {
            rootFd.close()
            throw e
        }
        // \u4e4b\u540e dir \u5f52 GatedFile \u5173;dir \u4e0d\u662f\u6839\u76ee\u5f55\u672c\u8eab\u65f6\u6839\u76ee\u5f55\u53e5\u67c4\u8fd9\u91cc\u5c31\u5173
        if (dir !== rootFd) rootFd.close()
        try {
            if (under != null && dir.realPath() != rootReal.trimEnd('/') + "/" + segments(under).joinToString("/")) throw outside()
            val f = file(dir, segs.last(), how)
            try {
                return GatedFile(sys, dir, f, segs.last(), verify(f, rootReal, dir, segs.last()))
            } catch (e: Exception) {
                f.close()
                throw e
            }
        } catch (e: Exception) {
            dir.close()
            throw e
        }
    }

    /** \u6839\u76ee\u5f55\u53e5\u67c4 → \u9010\u6bb5\u6253\u5f00\u5230 [segs] \u6307\u7684\u76ee\u5f55;\u4e2d\u95f4\u7684\u53e5\u67c4\u7528\u5b8c\u5373\u5173\u3002 */
    private fun walk(rootFd: OpenFd, segs: List<String>, create: Boolean): OpenFd {
        var cur = rootFd
        for (s in segs) {
            val next = try { sys.openDir(cur, s, create) } catch (e: FdSysException) {
                if (cur !== rootFd) cur.close()
                throw map(e, dirStep = true)
            }
            if (cur !== rootFd) cur.close()
            cur = next
        }
        return cur
    }

    private fun <T> anchored(root: File, segs: List<String>, create: Boolean, block: (String, OpenFd) -> T): T {
        val rootFd = openRoot(root)
        try {
            val rootReal = rootFd.realPath()
            val dir = walk(rootFd, segs, create)
            try {
                if (!inside(dir.realPath(), rootReal) && dir !== rootFd) throw outside()
                return block(rootReal, dir)
            } finally {
                if (dir !== rootFd) dir.close()
            }
        } finally {
            rootFd.close()
        }
    }

    private fun openRoot(root: File): OpenFd = try { sys.openRoot(root) } catch (e: FdSysException) { throw map(e, dirStep = true) }

    private fun file(dir: OpenFd, name: String, how: OpenHow): OpenFd =
        try { sys.openFile(dir, name, how) } catch (e: FdSysException) { throw map(e, dirStep = false) }

    /** \u5728\u53e5\u67c4\u4e0a\u6838\u5b9e:\u5b9e\u9645\u4f4d\u7f6e\u5c31\u662f\u6253\u5f00\u5b83\u7684\u90a3\u4e2a\u76ee\u5f55\u91cc\u7684\u90a3\u4e2a\u540d\u5b57\u3001\u5728\u6839\u76ee\u5f55\u91cc;\u666e\u901a\u6587\u4ef6;\u53ea\u6709\u4e00\u4e2a\u786c\u94fe\u63a5\u3002 */
    private fun verify(f: OpenFd, rootReal: String, dir: OpenFd, name: String): FdStat {
        val real = f.realPath()
        if (!inside(real, rootReal) || real != dir.realPath().trimEnd('/') + "/" + name) throw outside()
        val st = f.stat()
        if (st.kind != FdStat.Kind.FILE) throw notAFile()
        if (st.nlink != 1L) throw SandboxError(LINKED_FILE, "The file has more than one hard link, so Orbit does not use it; copy it (cp) and use the copy.", recoverable = true)
        return st
    }

    private fun map(e: FdSysException, dirStep: Boolean): SandboxError = when (e.kind) {
        FdSysException.Kind.NOT_FOUND -> SandboxError(FILE_NOT_FOUND, "The file does not exist.", recoverable = true)
        FdSysException.Kind.EXISTS -> SandboxError(FILE_EXISTS, "A file with this name already exists.", recoverable = true)
        FdSysException.Kind.NOT_DIR -> SandboxError(FILE_NOT_FOUND, "A folder on this path is not a folder.", recoverable = true)
        FdSysException.Kind.LINK ->
            if (dirStep) SandboxError(NOT_A_FILE, "A folder on this path is a link; Orbit's file tools do not follow links. Use the real path.", recoverable = true)
            else notAFile()
        FdSysException.Kind.NOT_FILE -> notAFile()
    }

    private fun outside() = SandboxError(OUTSIDE, "The file is outside the allowed folder.", recoverable = true)
    private fun notAFile() = SandboxError(NOT_A_FILE, "Not a regular file (a directory, link or special file).", recoverable = true)

    companion object {
        const val FILE_NOT_FOUND = "file_not_found"
        const val FILE_EXISTS = "file_exists"
        const val NOT_A_FILE = "not_a_file"
        const val LINKED_FILE = "linked_file"
        const val OUTSIDE = "path_outside_workspace"
        private const val MAX_DEPTH = 256

        /** \u6839\u76ee\u5f55\u4e0b\u7684\u5404\u6bb5;`..`\u3001\u7a7a\u5b57\u8282\u8d8a\u754c\u3002 */
        fun segments(rel: String): List<String> {
            if ('\u0000' in rel) throw SandboxError(OUTSIDE, "The path is not allowed.", recoverable = true)
            return rel.split('/').filter { it.isNotEmpty() && it != "." }.onEach {
                if (it == "..") throw SandboxError(OUTSIDE, "The path is not allowed.", recoverable = true)
            }
        }

        /** \u300ca.csv\u300d→\u300ca (2).csv\u300d;\u6ca1\u6709\u6269\u5c55\u540d\u7684\u76f4\u63a5\u52a0\u5728\u540e\u9762\u3002 */
        fun numbered(name: String, n: Int): String {
            if (n <= 1) return name
            val dot = name.lastIndexOf('.')
            return if (dot > 0) "${name.substring(0, dot)} ($n)${name.substring(dot)}" else "$name ($n)"
        }

        internal fun inside(path: String, root: String): Boolean = path == root || path.startsWith(root.trimEnd('/') + "/")
    }
}

/** \u8fc7\u4e86 [WorkspaceFileGate] \u6838\u5b9e\u7684\u4e00\u4e2a\u6587\u4ef6;\u8bfb\u5199\u90fd\u5728\u8fd9\u4e2a\u53e5\u67c4\u4e0a\u3002[stat] \u662f\u6838\u5b9e\u65f6\u7684\u3002 */
class GatedFile internal constructor(
    private val sys: FdSys,
    private val dir: OpenFd,
    private val fd: OpenFd,
    val name: String,
    val stat: FdStat,
) : Closeable {
    val size: Long get() = stat.size

    fun channel() = fd.channel()

    /** \u4ece\u5934\u8bfb(\u6216\u4ece\u5f53\u524d\u4f4d\u7f6e);\u5173\u6389\u6d41\u4e0d\u5173\u53e5\u67c4\u3002 */
    fun input(): InputStream = object : java.io.FilterInputStream(Channels.newInputStream(fd.channel())) { override fun close() = Unit }

    fun output(): OutputStream = object : java.io.FilterOutputStream(Channels.newOutputStream(fd.channel())) {
        override fun write(b: ByteArray, off: Int, len: Int) = out.write(b, off, len)
        override fun close() = flush()
    }

    /** \u4ece [offset] \u8d77\u8bfb\u81f3\u591a [len] \u5b57\u8282,\u8bfb\u5230\u6587\u4ef6\u672b\u5c3e\u4e3a\u6b62\u3002 */
    fun read(offset: Long, len: Int): ByteArray {
        val buf = ByteBuffer.allocate(len)
        var pos = offset
        while (buf.hasRemaining()) {
            val n = fd.channel().read(buf, pos)
            if (n < 0) break
            pos += n
        }
        return buf.array().copyOf(buf.position())
    }

    fun write(bytes: ByteArray) {
        val buf = ByteBuffer.wrap(bytes)
        while (buf.hasRemaining()) fd.channel().write(buf)
    }

    fun currentSize(): Long = fd.channel().size()

    internal fun truncate() = fd.truncate(0)

    /** \u5220\u6389\u8fd9\u4e2a\u6587\u4ef6:\u76ee\u5f55\u91cc\u8fd9\u4e2a\u540d\u5b57\u4ecd\u662f\u540c\u4e00\u4e2a\u6587\u4ef6(\u8bbe\u5907\u53f7+inode)\u624d\u5220,\u6362\u6210\u4e86\u522b\u7684\u5c31\u4e0d\u52a8\u3002 */
    fun delete() {
        val now = sys.lstat(dir, name) ?: return
        if (now.dev != stat.dev || now.ino != stat.ino || now.kind != FdStat.Kind.FILE) return
        try { sys.remove(dir, name) } catch (e: FdSysException) { if (e.kind != FdSysException.Kind.NOT_FOUND) throw e }
    }

    override fun close() {
        runCatching { fd.close() }
        runCatching { dir.close() }
    }
}
