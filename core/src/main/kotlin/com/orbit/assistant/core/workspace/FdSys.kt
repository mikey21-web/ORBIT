package com.orbit.assistant.core.workspace

import java.io.Closeable
import java.io.File
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.BasicFileAttributes

/** \u53e5\u67c4\u6240\u6307\u6587\u4ef6\u7684\u7c7b\u578b\u4e0e\u8eab\u4efd(fstat/lstat)\u3002 */
data class FdStat(val kind: Kind, val nlink: Long, val size: Long, val dev: Long, val ino: Long) {
    enum class Kind { FILE, DIR, LINK, OTHER }
}

/** \u6253\u5f00\u4e00\u6b21\u5f97\u5230\u7684\u53e5\u67c4;\u5b9e\u9645\u662f\u54ea\u4e2a\u6587\u4ef6\u53ea\u770b\u53e5\u67c4\u672c\u8eab(\u5b89\u5353\u4e0a\u8bfb /proc/self/fd/N),\u4e0d\u518d\u6309\u8def\u5f84\u91cd\u8d70\u3002 */
interface OpenFd : Closeable {
    fun realPath(): String
    fun stat(): FdStat
    /** \u6587\u4ef6\u53e5\u67c4\u4e0a\u7684\u901a\u9053(\u8bfb\u6216\u5199,\u770b\u6253\u5f00\u65b9\u5f0f);\u76ee\u5f55\u6ca1\u6709\u3002 */
    fun channel(): FileChannel
    fun truncate(size: Long)
}

enum class OpenHow { READ, CREATE_NEW, WRITE, APPEND }

/** [FdSys] \u62a5\u7684\u7cfb\u7edf\u8c03\u7528\u9519\u8bef,\u7531 [WorkspaceFileGate] \u6362\u6210\u5de5\u5177\u5c42\u7684\u9519\u8bef\u7801\u3002 */
class FdSysException(val kind: Kind, cause: Throwable? = null) : IOException(kind.name, cause) {
    enum class Kind { NOT_FOUND, EXISTS, LINK, NOT_DIR, NOT_FILE }
}

/**
 * \u7cfb\u7edf\u8c03\u7528\u90a3\u4e00\u5c42\u3002\u5e26 dir \u7684\u8c03\u7528\u90fd\u4ee5\u90a3\u4e2a\u5df2\u6253\u5f00\u7684\u76ee\u5f55\u4e3a\u51c6,[name] \u662f\u5355\u6bb5\u540d\u5b57,\u6700\u540e\u4e00\u6bb5\u4e0d\u8ddf\u968f\u94fe\u63a5\u3002
 * \u5b89\u5353\u4e0a\u7684\u5b9e\u73b0\u5728 app(open O_NOFOLLOW + /proc/self/fd/N);[NioFdSys] \u662f JVM \u4e0a\u6309\u8def\u5f84\u7684\u8fd1\u4f3c,\u53ea\u7ed9 JVM \u6d4b\u8bd5\u7528\u3002
 */
interface FdSys {
    /** \u6839\u76ee\u5f55\u672c\u8eab(\u8c03\u7528\u65b9\u7ed9\u7684\u3001\u6c99\u7bb1\u78b0\u4e0d\u5230\u7684\u8def\u5f84);\u6700\u540e\u4e00\u6bb5\u662f\u94fe\u63a5\u65f6\u62a5 LINK\u3002 */
    fun openRoot(path: File): OpenFd
    fun openDir(dir: OpenFd, name: String, create: Boolean): OpenFd
    fun openFile(dir: OpenFd, name: String, how: OpenHow): OpenFd
    /** \u4e0d\u8ddf\u968f\u94fe\u63a5;\u4e0d\u5b58\u5728\u4e3a null\u3002 */
    fun lstat(dir: OpenFd, name: String): FdStat?
    fun readlink(dir: OpenFd, name: String): String?
    fun list(dir: OpenFd): List<String>
    /** \u5220\u6389\u8fd9\u4e00\u9879\u672c\u8eab(\u6587\u4ef6\u3001\u94fe\u63a5\u6216\u7a7a\u76ee\u5f55),\u4e0d\u8ddf\u968f\u94fe\u63a5\u3002 */
    fun remove(dir: OpenFd, name: String)
    /** \u540c\u4e00\u76ee\u5f55\u91cc\u6539\u540d,[to] \u5df2\u6709(\u6587\u4ef6\u6216\u94fe\u63a5)\u65f6\u6574\u4e2a\u6362\u6389\u3002 */
    fun rename(dir: OpenFd, from: String, to: String)
    fun symlink(dir: OpenFd, name: String, target: String)
    fun chmod(fd: OpenFd, mode: Int)
    /** \u6309\u540d\u5b57\u6539\u5b50\u9879\u6743\u9650\u3002\u5220\u6811\u524d\u7528\u6765\u628a\u53ea\u8bfb\u76ee\u5f55\u5148\u6539\u6210\u53ef\u5199(\u53ea\u5bf9 lstat \u786e\u8ba4\u662f\u76ee\u5f55\u7684\u9879\u8c03\u7528)\u3002 */
    fun chmodAt(dir: OpenFd, name: String, mode: Int)
}

/**
 * JVM \u4e0a\u7684\u8fd1\u4f3c\u5b9e\u73b0:\u6309\u8def\u5f84\u89e3\u6790,\u68c0\u67e5\u4e0e\u4f7f\u7528\u4e4b\u95f4\u6709\u7a7a\u9699\u3002\u53ea\u7528\u4e8e JVM \u5355\u5143\u6d4b\u8bd5(macOS \u4e0a\u6ca1\u6709 /proc/self/fd);
 * \u624b\u673a\u4e0a\u4e00\u5f8b\u7528 app \u91cc\u7684\u5b89\u5353\u5b9e\u73b0\u3002
 */
object NioFdSys : FdSys {
    private class Fd(val path: Path, private val ch: FileChannel?) : OpenFd {
        private val real = path.toRealPath().toString()
        override fun realPath() = real
        override fun stat(): FdStat = statOf(path) ?: throw FdSysException(FdSysException.Kind.NOT_FOUND)
        override fun channel(): FileChannel = ch ?: throw FdSysException(FdSysException.Kind.NOT_FILE)
        override fun truncate(size: Long) { channel().truncate(size) }
        override fun close() { ch?.close() }
    }

    private fun fd(dir: OpenFd) = dir as Fd

    private fun attrs(p: Path): BasicFileAttributes? =
        try { Files.readAttributes(p, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS) } catch (e: IOException) { null }

    private fun statOf(p: Path): FdStat? {
        val a = try { Files.readAttributes(p, "unix:mode,nlink,size,dev,ino", LinkOption.NOFOLLOW_LINKS) } catch (e: IOException) { return null }
        val mode = (a["mode"] as Int) and 0xF000
        val kind = when (mode) { 0x8000 -> FdStat.Kind.FILE; 0x4000 -> FdStat.Kind.DIR; 0xA000 -> FdStat.Kind.LINK; else -> FdStat.Kind.OTHER }
        return FdStat(kind, (a["nlink"] as Number).toLong(), (a["size"] as Number).toLong(), (a["dev"] as Number).toLong(), (a["ino"] as Number).toLong())
    }

    private fun dirAt(p: Path): Fd {
        val a = attrs(p) ?: throw FdSysException(FdSysException.Kind.NOT_FOUND)
        if (a.isSymbolicLink) throw FdSysException(FdSysException.Kind.LINK)
        if (!a.isDirectory) throw FdSysException(FdSysException.Kind.NOT_DIR)
        return Fd(p, null)
    }

    override fun openRoot(path: File): OpenFd = dirAt(path.toPath().toAbsolutePath())

    override fun openDir(dir: OpenFd, name: String, create: Boolean): OpenFd {
        val p = fd(dir).path.resolve(name)
        if (create && attrs(p) == null) runCatching { Files.createDirectory(p) }
        return dirAt(p)
    }

    override fun openFile(dir: OpenFd, name: String, how: OpenHow): OpenFd {
        val p = fd(dir).path.resolve(name)
        val a = attrs(p)
        if (a?.isSymbolicLink == true) throw FdSysException(if (how == OpenHow.CREATE_NEW) FdSysException.Kind.EXISTS else FdSysException.Kind.LINK)
        // NIO \u6253\u4e0d\u5f00 O_NONBLOCK:FIFO \u4e4b\u7c7b\u5148\u6309\u7c7b\u578b\u62d2\u6389,\u514d\u5f97\u8bfb\u5199\u65f6\u5361\u4f4f
        if (a != null && !a.isRegularFile) throw FdSysException(if (how == OpenHow.CREATE_NEW) FdSysException.Kind.EXISTS else FdSysException.Kind.NOT_FILE)
        val opts = when (how) {
            OpenHow.READ -> setOf(StandardOpenOption.READ)
            OpenHow.CREATE_NEW -> setOf(StandardOpenOption.WRITE, StandardOpenOption.CREATE_NEW)
            OpenHow.WRITE -> setOf(StandardOpenOption.WRITE, StandardOpenOption.CREATE)
            OpenHow.APPEND -> setOf(StandardOpenOption.WRITE, StandardOpenOption.CREATE, StandardOpenOption.APPEND)
        }
        val ch = try {
            FileChannel.open(p, opts + LinkOption.NOFOLLOW_LINKS)
        } catch (e: FileAlreadyExistsException) {
            throw FdSysException(FdSysException.Kind.EXISTS, e)
        } catch (e: NoSuchFileException) {
            throw FdSysException(FdSysException.Kind.NOT_FOUND, e)
        }
        return Fd(p, ch)
    }

    override fun lstat(dir: OpenFd, name: String): FdStat? = statOf(fd(dir).path.resolve(name))

    override fun readlink(dir: OpenFd, name: String): String? =
        runCatching { Files.readSymbolicLink(fd(dir).path.resolve(name)).toString() }.getOrNull()

    override fun list(dir: OpenFd): List<String> = Files.list(fd(dir).path).use { s -> s.map { it.fileName.toString() }.toList() }

    override fun remove(dir: OpenFd, name: String) {
        try { Files.delete(fd(dir).path.resolve(name)) } catch (e: NoSuchFileException) { throw FdSysException(FdSysException.Kind.NOT_FOUND, e) }
    }

    override fun rename(dir: OpenFd, from: String, to: String) {
        val d = fd(dir).path
        Files.move(d.resolve(from), d.resolve(to), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }

    override fun symlink(dir: OpenFd, name: String, target: String) {
        Files.createSymbolicLink(fd(dir).path.resolve(name), java.nio.file.Paths.get(target))
    }

    override fun chmod(fd: OpenFd, mode: Int) {
        Files.setPosixFilePermissions(fd(fd).path, perms(mode))
    }

    override fun chmodAt(dir: OpenFd, name: String, mode: Int) {
        Files.setPosixFilePermissions(fd(dir).path.resolve(name), perms(mode))
    }

    private fun perms(mode: Int) = java.nio.file.attribute.PosixFilePermissions.fromString(
        (0..8).joinToString("") { i -> if (mode and (1 shl (8 - i)) != 0) "rwx"[i % 3].toString() else "-" },
    )
}
