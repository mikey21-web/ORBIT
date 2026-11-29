package com.orbit.assistant.cap.sandbox

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.core.cap.sandbox.CommandResult
import com.orbit.assistant.core.cap.sandbox.SandboxStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith

/**
 * \u6709\u7684\u5b89\u5353\u7248\u672c\u7ed9 App \u88c5\u7684 seccomp \u7b56\u7565\u5bf9\u65b0\u7cfb\u7edf\u8c03\u7528(io_uring\u3001clone3\u3001faccessat2\u3001epoll_pwait2\u3001rseq……)
 * \u53d1 SIGSYS,\u6709\u7684\u76f4\u63a5\u653e\u884c\u3002\u4e24\u79cd\u5e73\u53f0\u4e0a\u6c99\u7bb1\u91cc\u7684\u7a0b\u5e8f\u90fd\u4e0d\u80fd\u88ab\u4fe1\u53f7\u6740\u6389:\u88ab\u62e6\u4e0b\u7684\u8c03\u7528\u6536\u5230\u300c\u4e0d\u652f\u6301\u300d(ENOSYS)
 * \u8d70\u81ea\u5df1\u7684\u9000\u8def,\u653e\u884c\u7684\u8c03\u7528\u62ff\u5230\u5185\u6838\u81ea\u5df1\u7684\u7ed3\u679c;\u5e26\u8def\u5f84\u7684\u8c03\u7528\u65e0\u8bba\u54ea\u79cd\u90fd\u5fc5\u987b\u6309\u6c99\u7bb1\u5185\u7684\u8def\u5f84\u5224\u65ad\u3002
 * \u5168\u90e8\u7ecf\u4ea7\u54c1\u8def\u5f84 AndroidSandbox.run → orbitrun → PRoot\u3002
 */
@RunWith(AndroidJUnit4::class)
class SandboxSyscallFallbackDeviceTest {
    private val sb = AndroidSandbox(SandboxSmokeTest.testDirs, { SandboxStatus.Ready(network = false) }, { AndroidSandbox.dns(context) }, bridges = true)

    private fun sh(command: String, timeoutMs: Long = 60_000): CommandResult =
        runBlocking { sb.run("dev-sigsys", listOf("/bin/sh", "-lc", command), null, timeoutMs) {} }

    @Test fun nodeEvaluatesJs() {
        val r = sh("node -e 'console.log(1+1)'")
        assertEquals(r.output, 0, r.exitCode)
        assertEquals("2", r.output.trim())
    }

    @Test fun nodeFsAndTimers() {
        val script = """
            const fs = require('fs');
            fs.writeFileSync('sigsys-node.txt', 'written');
            setTimeout(async () => {
              const text = await fs.promises.readFile('sigsys-node.txt', 'utf8');
              fs.unlinkSync('sigsys-node.txt');
              setImmediate(() => console.log('read:' + text));
            }, 50);
        """.trimIndent()
        val r = sh("cat > sigsys-node.js <<'EOF'\n$script\nEOF\nnode sigsys-node.js; rc=\$?; rm -f sigsys-node.js; exit \$rc")
        assertEquals(r.output, 0, r.exitCode)
        assertEquals("read:written", r.output.trim())
    }

    /** musl \u7684 faccessat(…, AT_EACCESS) \u5148\u8bd5 faccessat2;\u7b54\u6848\u5fc5\u987b\u548c\u771f\u5b9e\u6743\u9650\u4e00\u81f4\u3002 */
    @Test fun effectiveAccessChecks() {
        val script = """
            import os
            open('sigsys-acc.txt', 'w').close()
            os.chmod('sigsys-acc.txt', 0o644)
            print(os.access('sigsys-acc.txt', os.R_OK, effective_ids=True),
                  os.access('sigsys-acc.txt', os.X_OK, effective_ids=True),
                  os.access('/bin/sh', os.X_OK, effective_ids=True),
                  os.access('sigsys-missing', os.F_OK, effective_ids=True))
            os.remove('sigsys-acc.txt')
        """.trimIndent()
        val r = sh(
            "cat > sigsys-acc.py <<'EOF'\n$script\nEOF\npython3 sigsys-acc.py; rc=\$?; rm -f sigsys-acc.py; " +
                "touch sigsys-t; [ -r sigsys-t ] && echo test-r-ok; rm -f sigsys-t; exit \$rc",
        )
        assertEquals(r.output, 0, r.exitCode)
        assertEquals(listOf("True False True False", "test-r-ok"), r.output.trim().lines())
    }

    /**
     * \u8fdb\u7a0b\u6d3b\u7740,\u6bcf\u4e2a\u8c03\u7528\u90fd\u8fd4\u56de -1:\u5e73\u53f0\u62e6\u4e0b\u7684\u7b54 ENOSYS;\u5e73\u53f0\u653e\u884c\u7684\u7531\u5185\u6838\u6309\u8fd9\u91cc\u7684\u65e0\u6548\u53c2\u6570\u62a5\u9519(EINVAL)\u3002
     * io_uring_setup \u7531 PRoot \u81ea\u5df1\u7b54 ENOSYS(io_uring \u7684\u8def\u5f84\u64cd\u4f5c\u4e0d\u7ecf\u7cfb\u7edf\u8c03\u7528,PRoot \u65e0\u6cd5\u8f6c\u6362),\u4e0e\u5e73\u53f0\u65e0\u5173\u3002
     */
    @Test fun trappedSyscallsReturnEnosys() {
        // io_uring_setup, clone3, epoll_pwait2, rseq(arm64 \u7f16\u53f7)
        val script = """
            import ctypes, errno
            libc = ctypes.CDLL(None, use_errno=True)
            for nr in (425, 435, 441, 293):
                ctypes.set_errno(0)
                rc = libc.syscall(nr, 0, 0, 0, 0, 0, 0)
                print(nr, rc, errno.errorcode.get(ctypes.get_errno()))
        """.trimIndent()
        val r = sh("cat > sigsys-nr.py <<'EOF'\n$script\nEOF\npython3 sigsys-nr.py; rc=\$?; rm -f sigsys-nr.py; exit \$rc")
        assertEquals(r.output, 0, r.exitCode)
        val lines = r.output.trim().lines()
        assertEquals(r.output, 4, lines.size)
        assertEquals("425 -1 ENOSYS", lines[0])
        for ((line, nr) in lines.drop(1).zip(listOf(435, 441, 293))) {
            assertTrue(r.output, line == "$nr -1 ENOSYS" || line == "$nr -1 EINVAL")
        }
    }

    companion object {
        private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

        @BeforeClass
        @JvmStatic
        fun prepareRootfs() {
            SandboxSmokeTest.prepareTestSandbox()
        }
    }
}
