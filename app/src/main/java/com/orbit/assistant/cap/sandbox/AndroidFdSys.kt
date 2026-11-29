package com.orbit.assistant.cap.sandbox

import android.os.ParcelFileDescriptor
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.system.StructStat
import com.orbit.assistant.core.workspace.FdStat
import com.orbit.assistant.core.workspace.FdSys
import com.orbit.assistant.core.workspace.FdSysException
import com.orbit.assistant.core.workspace.OpenFd
import com.orbit.assistant.core.workspace.OpenHow
import com.orbit.assistant.core.workspace.WorkspaceFileGate
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.channels.FileChannel

/**
 * [FdSys] \u7684\u5b89\u5353\u5b9e\u73b0:\u6bcf\u4e00\u6b65\u90fd open(O_NOFOLLOW),\u4e0b\u4e00\u6bb5\u7ecf `/proc/self/fd/<\u76ee\u5f55\u53e5\u67c4>/<\u540d\u5b57>` \u76f8\u5bf9\u5df2\u6253\u5f00\u7684\u76ee\u5f55\u8d70,
 * \u4e0d\u518d\u4ece\u8def\u5f84\u5f00\u5934\u91cd\u65b0\u89e3\u6790;\u5b9e\u9645\u4f4d\u7f6e\u8bfb `/proc/self/fd/N` \u7684\u94fe\u63a5,\u7c7b\u578b\u4e0e\u786c\u94fe\u63a5\u6570\u770b fstat\u3002
 * \u76ee\u5f55\u4e5f\u7528 O_RDONLY|O_NONBLOCK \u6253\u5f00\u518d\u6309 fstat \u5224\u7c7b\u578b(OsConstants \u6ca1\u6709 O_DIRECTORY,\u5404\u67b6\u6784\u7684\u503c\u4e5f\u4e0d\u540c)\u3002
 */
object AndroidFdSys : FdSys {
    /** \u624b\u673a\u4e0a\u552f\u4e00\u7684\u90a3\u9053\u5173\u53e3\u3002 */
    val gate: WorkspaceFileGate by lazy { WorkspaceFileGate(this) }

    private class Fd(val pfd: ParcelFileDescriptor, private val writable: Boolean) : OpenFd {
        private var ch: FileChannel? = null
        val proc: String get() = "/proc/self/fd/${pfd.fd}"

        override fun realPath(): String = errno { Os.readlink(proc) }
        override fun stat(): FdStat = errno { Os.fstat(pfd.fileDescriptor) }.toFdStat()

        // \u4ece FileDescriptor \u5efa\u7684\u6d41\u4e0d\u62e5\u6709\u5b83,\u5173\u6d41\u4e0d\u5173\u53e5\u67c4;\u53e5\u67c4\u7531 pfd \u5173
        override fun channel(): FileChannel = ch ?: (if (writable) FileOutputStream(pfd.fileDescriptor).channel else FileInputStream(pfd.fileDescriptor).channel).also { ch = it }

        override fun truncate(size: Long) = errno { Os.ftruncate(pfd.fileDescriptor, size) }

        override fun close() {
            runCatching { ch?.close() }
            runCatching { pfd.close() }
        }
    }

    private fun fd(dir: OpenFd) = dir as Fd
    private fun at(dir: OpenFd, name: String) = "${fd(dir).proc}/$name"

    private const val DIR_FLAGS = 0 // O_RDONLY
    private val NOFOLLOW_CLOEXEC get() = OsConstants.O_NOFOLLOW or OsConstants.O_CLOEXEC

    private fun open(path: String, flags: Int, mode: Int, writable: Boolean): Fd {
        val raw = errno { Os.open(path, flags, mode) }
        // \u8981 int \u53e5\u67c4\u53f7\u62fc /proc \u8def\u5f84:dup \u6210 ParcelFileDescriptor,\u539f\u53e5\u67c4\u968f\u5373\u5173\u6389
        return try { Fd(ParcelFileDescriptor.dup(raw), writable) } finally { runCatching { Os.close(raw) } }
    }

    private fun dir(path: String): Fd {
        val d = open(path, DIR_FLAGS or OsConstants.O_NONBLOCK or NOFOLLOW_CLOEXEC, 0, writable = false)
        if (d.stat().kind != FdStat.Kind.DIR) { d.close(); throw FdSysException(FdSysException.Kind.NOT_DIR) }
        return d
    }

    override fun openRoot(path: File): OpenFd = dir(path.path)

    override fun openDir(dir: OpenFd, name: String, create: Boolean): OpenFd {
        val p = at(dir, name)
        if (create) {
            try { Os.mkdir(p, 448 /* 0700 */) } catch (e: ErrnoException) { if (e.errno != OsConstants.EEXIST) throw map(e) }
        }
        return dir(p)
    }

    override fun openFile(dir: OpenFd, name: String, how: OpenHow): OpenFd {
        val p = at(dir, name)
        // O_NONBLOCK:\u88ab\u6362\u6210 FIFO \u65f6\u6253\u5f00\u4e0d\u4f1a\u4e00\u76f4\u7b49\u5bf9\u7aef;\u4e4b\u540e\u6309 fstat \u62d2\u6389
        return when (how) {
            OpenHow.READ -> open(p, OsConstants.O_RDONLY or OsConstants.O_NONBLOCK or NOFOLLOW_CLOEXEC, 0, writable = false)
            OpenHow.CREATE_NEW -> open(p, OsConstants.O_WRONLY or OsConstants.O_CREAT or OsConstants.O_EXCL or NOFOLLOW_CLOEXEC, 384 /* 0600 */, writable = true)
            OpenHow.WRITE -> open(p, OsConstants.O_WRONLY or OsConstants.O_CREAT or OsConstants.O_NONBLOCK or NOFOLLOW_CLOEXEC, 384, writable = true)
            OpenHow.APPEND -> open(p, OsConstants.O_WRONLY or OsConstants.O_CREAT or OsConstants.O_APPEND or OsConstants.O_NONBLOCK or NOFOLLOW_CLOEXEC, 384, writable = true)
        }
    }

    override fun lstat(dir: OpenFd, name: String): FdStat? = try {
        Os.lstat(at(dir, name)).toFdStat()
    } catch (e: ErrnoException) {
        if (e.errno == OsConstants.ENOENT) null else throw map(e)
    }

    override fun readlink(dir: OpenFd, name: String): String? = try { Os.readlink(at(dir, name)) } catch (e: ErrnoException) { null }

    override fun list(dir: OpenFd): List<String> = File(fd(dir).proc).list()?.toList().orEmpty()

    // bionic \u7684 remove():unlink,\u662f\u76ee\u5f55\u65f6 rmdir;\u90fd\u4e0d\u8ddf\u968f\u6700\u540e\u4e00\u6bb5\u7684\u94fe\u63a5
    override fun remove(dir: OpenFd, name: String) = errno { Os.remove(at(dir, name)) }

    override fun rename(dir: OpenFd, from: String, to: String) = errno { Os.rename(at(dir, from), at(dir, to)) }

    override fun symlink(dir: OpenFd, name: String, target: String) = errno { Os.symlink(target, at(dir, name)) }

    override fun chmod(fd: OpenFd, mode: Int) = errno { Os.fchmod(fd(fd).pfd.fileDescriptor, mode) }

    // \u516c\u5f00\u7684 android.system.Os \u6ca1\u6709 fchmodat/lchmod\uff1b\u5220\u6811\u524d\u53ea\u5bf9 lstat \u786e\u8ba4\u8fc7\u662f\u76ee\u5f55\u7684\u9879\u8c03\u7528\uff0c
    // \u4e14\u8fd9\u91cc\u6539\u6210 0700 \u662f\u6536\u7d27\u6743\u9650\uff0c\u7528 chmod\uff08\u8ddf\u968f\u6700\u540e\u4e00\u6bb5\u94fe\u63a5\uff09\u7684\u98ce\u9669\u53ef\u63a5\u53d7\u3002
    override fun chmodAt(dir: OpenFd, name: String, mode: Int) =
        errno { Os.chmod(at(dir, name), mode) }

    private fun StructStat.toFdStat(): FdStat {
        val kind = when {
            OsConstants.S_ISREG(st_mode) -> FdStat.Kind.FILE
            OsConstants.S_ISDIR(st_mode) -> FdStat.Kind.DIR
            OsConstants.S_ISLNK(st_mode) -> FdStat.Kind.LINK
            else -> FdStat.Kind.OTHER
        }
        return FdStat(kind, st_nlink, st_size, st_dev, st_ino)
    }

    private inline fun <T> errno(block: () -> T): T = try { block() } catch (e: ErrnoException) { throw map(e) }

    private fun map(e: ErrnoException): Exception = when (e.errno) {
        OsConstants.ENOENT -> FdSysException(FdSysException.Kind.NOT_FOUND, e)
        OsConstants.ENOTDIR -> FdSysException(FdSysException.Kind.NOT_DIR, e)
        OsConstants.EEXIST -> FdSysException(FdSysException.Kind.EXISTS, e)
        OsConstants.ELOOP -> FdSysException(FdSysException.Kind.LINK, e)
        OsConstants.EISDIR, OsConstants.ENXIO -> FdSysException(FdSysException.Kind.NOT_FILE, e)
        else -> java.io.IOException(e.message, e)
    }
}
