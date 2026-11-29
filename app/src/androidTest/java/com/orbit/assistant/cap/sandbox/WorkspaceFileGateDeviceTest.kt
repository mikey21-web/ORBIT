package com.orbit.assistant.cap.sandbox

import android.system.Os
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.core.workspace.FdSys
import com.orbit.assistant.core.workspace.SandboxError
import com.orbit.assistant.core.workspace.WorkspaceFileGateContract
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** \u6309\u53e5\u67c4\u7684\u5b89\u5353\u5b9e\u73b0\u8dd1\u540c\u4e00\u5957\u5173\u53e3\u89c4\u5219,\u53e6\u52a0\u53ea\u5728\u771f\u673a\u4e0a\u6d4b\u5f97\u4e86\u7684:FIFO \u4e0d\u963b\u585e\u3001\u68c0\u67e5\u4e4b\u540e\u518d\u6362\u6587\u4ef6\u4e5f\u78b0\u4e0d\u5230\u5916\u9762\u3002 */
@RunWith(AndroidJUnit4::class)
class WorkspaceFileGateDeviceTest : WorkspaceFileGateContract() {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    override val sys: FdSys = AndroidFdSys
    override fun tempDir(): File = File(context.filesDir, "gate-test-${System.nanoTime()}").apply { mkdirs() }

    @After fun cleanUp() { tmp.deleteRecursively() }

    @Test fun fifoRefusedWithoutBlocking() {
        Os.mkfifo(File(ws, "pipe").path, 0x180)
        val begin = System.currentTimeMillis()
        for (op in listOf<() -> Unit>({ gate.openRead(ws, "pipe").close() }, { gate.openWrite(ws, "pipe", append = false).close() })) {
            try { op(); fail("FIFO accepted") } catch (e: SandboxError) { assertEquals("not_a_file", e.code) }
        }
        assertTrue("took ${System.currentTimeMillis() - begin} ms", System.currentTimeMillis() - begin < 3_000)
    }

    /** \u6253\u5f00\u4e4b\u540e\u628a\u76ee\u5f55\u6362\u6210\u6307\u5411\u5916\u9762\u7684\u94fe\u63a5:\u53e5\u67c4\u4e0a\u7684\u8bfb\u5199\u4ecd\u662f\u539f\u6765\u90a3\u4e2a\u6587\u4ef6,\u5916\u9762\u7684\u6587\u4ef6\u4e0d\u53d7\u5f71\u54cd\u3002 */
    @Test fun swapAfterOpenDoesNotRedirect() {
        File(ws, "d").mkdirs(); File(ws, "d/a.txt").writeText("inside")
        gate.openRead(ws, "d/a.txt").use { g ->
            assertTrue(File(ws, "d").renameTo(File(ws, "d-old")))
            Os.symlink(secret.path, File(ws, "d").path)
            assertEquals("inside", String(g.read(0, 100)))
        }
        val w = gate.createNew(ws, "e/new.txt")
        File(ws, "e").renameTo(File(ws, "e-old")); Os.symlink(secret.path, File(ws, "e").path)
        w.use { it.write("x".toByteArray()) }
        assertFalse(File(secret, "new.txt").exists())
        assertEquals("x", File(ws, "e-old/new.txt").readText())
    }

    /** /proc/self/fd \u8bfb\u51fa\u7684\u6839\u76ee\u5f55\u4e0e\u6587\u4ef6\u8def\u5f84\u540c\u51fa\u4e00\u6e90,/data/user/0 \u4e0e /data/data \u7684\u5199\u6cd5\u5dee\u522b\u4e0d\u5f71\u54cd\u5224\u65ad\u3002 */
    @Test fun realPathsComeFromTheHandle() {
        File(ws, "x.txt").writeText("1")
        gate.openRead(File(context.dataDir, ws.relativeTo(context.dataDir).path), "x.txt").use { assertEquals(1L, it.size) }
    }
}
