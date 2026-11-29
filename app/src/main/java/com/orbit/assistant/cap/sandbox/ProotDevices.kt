package com.orbit.assistant.cap.sandbox

import com.orbit.assistant.core.workspace.WorkspaceFileGate
import java.io.File

/**
 * PRoot \u91cc\u80fd\u770b\u5230\u7684 /dev\u3002\u4e0d\u7ed1\u6574\u4e2a /dev:`/dev/socket/`(\u6bd4\u5982 dnsproxyd,\u7ecf\u5b83\u80fd\u8ba9\u7cfb\u7edf\u66ff\u6c99\u7bb1\u505a\u57df\u540d\u89e3\u6790)
 * \u548c binder \u8bbe\u5907(`/dev/binder`\u3001`/dev/hwbinder`\u3001`/dev/vndbinder`,\u7ecf\u7cfb\u7edf\u670d\u52a1\u80fd\u628a\u6570\u636e\u5e26\u51fa\u53bb)
 * \u90fd\u80fd\u7ed5\u8fc7\u65ad\u7f51,\u6240\u4ee5\u53ea\u7ed1\u4e0b\u9762\u8fd9\u4e9b\u5b57\u7b26\u8bbe\u5907;`/dev/fd`\u3001`/dev/stdin` \u7b49\u5728\u6839\u6587\u4ef6\u7cfb\u7edf\u91cc\u5efa\u6210\u6307\u5411 /proc \u7684\u7b26\u53f7\u94fe\u63a5\u3002
 */
object ProotDevices {
    /** \u5bbf\u4e3b\u4e0a\u5b58\u5728\u624d\u7ed1;\u540c\u4e00\u8def\u5f84\u7ed1\u5230\u6c99\u7bb1\u91cc\u540c\u4e00\u4f4d\u7f6e\u3002 */
    val DEVICE_BINDS = listOf(
        "/dev/null",
        "/dev/zero",
        "/dev/random",
        "/dev/urandom",
        "/dev/tty",
        "/dev/ptmx",
        "/dev/pts",
    )

    /** \u6839\u6587\u4ef6\u7cfb\u7edf /dev \u91cc\u7684\u7b26\u53f7\u94fe\u63a5:\u540d\u5b57 → \u76ee\u6807\u3002 */
    val DEV_SYMLINKS = linkedMapOf(
        "fd" to "/proc/self/fd",
        "stdin" to "/proc/self/fd/0",
        "stdout" to "/proc/self/fd/1",
        "stderr" to "/proc/self/fd/2",
    )

    /** PRoot \u7684 `-b` \u53c2\u6570(\u53ea\u542b\u5bbf\u4e3b\u4e0a\u5b58\u5728\u7684\u8bbe\u5907)\u3002 */
    fun bindArgs(exists: (String) -> Boolean = { File(it).exists() }): List<String> =
        DEVICE_BINDS.filter(exists).flatMap { listOf("-b", it) }

    /** \u5728\u6839\u6587\u4ef6\u7cfb\u7edf\u91cc\u5efa /dev \u76ee\u5f55\u548c [DEV_SYMLINKS];\u5df2\u662f\u5bf9\u7684\u4e0d\u52a8\u3002\u7ecf\u5173\u53e3:dev \u88ab\u6362\u6210\u94fe\u63a5\u65f6\u4e0d\u4f1a\u5efa\u5230\u5916\u9762\u53bb\u3002 */
    fun prepareRootfsDev(rootfs: File, gate: WorkspaceFileGate) {
        for ((name, target) in DEV_SYMLINKS) gate.symlink(rootfs, "dev/$name", target)
    }
}
