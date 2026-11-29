package com.orbit.assistant.cap.sandbox

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.core.cap.sandbox.RootfsExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import org.tukaani.xz.XZInputStream
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * \u6c99\u7bb1\u539f\u751f\u7a0b\u5e8f\u771f\u673a\u5192\u70df:\u542f\u52a8\u5668\u81ea\u68c0\u3001PRoot \u4e0b\u8dd1 busybox \u4e0e shell \u7ba1\u9053\u3002
 * \u51b3\u5b9a\u300cnativeLibraryDir \u91cc\u7684 PRoot + \u8f7d\u5165\u5668\u300d\u65b9\u6848\u5728\u771f\u673a\u4e0a\u80fd\u5426\u6210\u7acb\u3002\u6839\u6587\u4ef6\u7cfb\u7edf\u7528\u968f APK \u81ea\u5e26\u7684\u90a3\u4efd\u3002
 */
@RunWith(AndroidJUnit4::class)
class SandboxSmokeTest {

    @Test
    fun busyboxEchoUnderProot() {
        val r = execInRootfs("/bin/busybox", "echo", "ok")
        assertEquals(r.output, 0, r.exitCode)
        assertEquals("ok", r.output.trim())
    }

    @Test
    fun shellPipelineWorks() {
        val r = execInRootfs("/bin/sh", "-c", "echo a | tr a b")
        assertEquals(r.output, 0, r.exitCode)
        assertEquals("b", r.output.trim())
    }

    private data class Result(val exitCode: Int, val output: String)

    private fun execInRootfs(vararg command: String): Result = exec(
        listOf(
            lib("liborbitrun.so"), "--",
            lib("libproot.so"), "--kill-on-exit", "--link2symlink", "-0",
            "-r", rootfs.absolutePath,
        ) + ProotDevices.bindArgs() + listOf("-b", "/proc", "-b", "/sys", "-w", "/") + command,
    )

    private fun exec(cmd: List<String>): Result {
        val pb = ProcessBuilder(cmd).redirectErrorStream(true)
        pb.environment().apply {
            clear()
            put("PROOT_LOADER", lib("libproot_loader.so"))
            put("PROOT_TMP_DIR", prootTmp.absolutePath)
            put("HOME", "/root")
            put("PATH", "/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin")
            put("LANG", "C.UTF-8")
            put("TMPDIR", "/tmp")
        }
        val p = pb.start()
        // \u53e6\u8d77\u7ebf\u7a0b\u8bfb\u8f93\u51fa,\u5426\u5219\u547d\u4ee4\u5361\u4f4f\u65f6 readText \u4f1a\u4e00\u76f4\u963b\u585e,\u8d85\u65f6\u5224\u65ad\u5c31\u5931\u6548\u4e86
        var out = ""
        val reader = thread { out = p.inputStream.bufferedReader().readText() }
        if (!p.waitFor(60, TimeUnit.SECONDS)) {
            p.destroyForcibly()
            fail("command timed out: $cmd")
        }
        reader.join()
        Log.i(TAG, "exit=${p.exitValue()} cmd=$cmd output=$out")
        return Result(p.exitValue(), out)
    }

    companion object {
        private const val TAG = "SandboxSmokeTest"
        private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
        internal val nativeLibDir get() = context.applicationInfo.nativeLibraryDir
        internal val rootfs get() = File(context.filesDir, "sandbox-smoke")
        internal val prootTmp get() = File(context.cacheDir, "proot-tmp")

        internal fun lib(name: String) = File(nativeLibDir, name).absolutePath

        /** \u81ea\u5df1\u89e3\u6839\u6587\u4ef6\u7cfb\u7edf\u7684\u8bbe\u5907\u6d4b\u8bd5\u7528\u8fd9\u5957\u76ee\u5f55,\u8ddf\u771f\u6b63\u88c5\u597d\u7684\u6c99\u7bb1(files/sandbox)\u5206\u5f00:\u6d4b\u8bd5\u4e0d\u5220\u4e5f\u4e0d\u6539\u5b83\u3002 */
        internal val testDirs get() = SandboxDirs(File(context.filesDir, "sandbox-test"), File(context.cacheDir, "proot-tmp-test"), File(nativeLibDir), AndroidFdSys.gate, SandboxOwner.of(context).sandboxTree)

        /** \u51c6\u5907 [testDirs]:\u89e3\u597d\u6839\u6587\u4ef6\u7cfb\u7edf,\u5efa\u597d\u8981\u7ed1\u5b9a\u7684\u76ee\u5f55(\u6280\u80fd\u76ee\u5f55\u7f3a\u4e86 PRoot \u4f1a\u5f80\u8f93\u51fa\u91cc\u5199\u8b66\u544a)\u3002 */
        internal fun prepareTestSandbox(): SandboxDirs = testDirs.also {
            it.skills.mkdirs()
            it.tmp.mkdirs()
            ensureRootfs(it.rootfs)
        }

        @BeforeClass
        @JvmStatic
        fun prepareRootfs() {
            Log.i(TAG, "nativeLibraryDir=$nativeLibDir")
            File(nativeLibDir).listFiles()?.forEach { Log.i(TAG, "  ${it.name} ${it.length()} bytes") }
            prootTmp.mkdirs()
            ensureRootfs(rootfs)
        }

        /** \u628a\u968f APK \u81ea\u5e26\u7684\u8fd0\u884c\u73af\u5883\u89e3\u5230 [dest](\u4e0d\u8054\u7f51);\u540c\u4e00\u7248\u672c\u5df2\u89e3\u597d\u7684\u4e0d\u91cd\u505a\u3002[dest] \u4e0d\u80fd\u662f\u88c5\u597d\u7684\u6c99\u7bb1\u3002 */
        internal fun ensureRootfs(dest: File) {
            check(dest.canonicalPath != SandboxDirs(context).rootfs.canonicalPath) { "tests must not unpack over the installed sandbox" }
            val marker = File(dest, ".smoke-ready")
            if (marker.isFile && marker.readText() == BundledRuntime.VERSION) {
                ProotDevices.prepareRootfsDev(dest, AndroidFdSys.gate)
                return
            }
            if (dest.exists()) RootfsExtractor.deleteTree(dest)
            context.assets.open(BundledRuntime.ASSET).use { RootfsExtractor.extractTar(XZInputStream(it.buffered()), dest) }
            ProotDevices.prepareRootfsDev(dest, AndroidFdSys.gate)
            marker.writeText(BundledRuntime.VERSION)
        }
    }
}
