package com.orbit.assistant.cap.phone.shell

import android.content.Context
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.media.ImageReader
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.core.device.shell.BuiltinShellStatus
import com.orbit.assistant.cap.phone.PhoneServices
import com.orbit.assistant.cap.phone.setup.BuiltinShellManager
import com.orbit.assistant.cap.sandbox.WorkspaceKey
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import com.orbit.assistant.shell.IOrbitShell

/**
 * \u771f\u673a\u6d4b\u8bd5:\u5185\u7f6e\u52a9\u624b\u7ecf\u65e0\u7ebf\u8c03\u8bd5\u8d77\u6765\u3001\u4ea4\u63a5 Binder\u3001\u5728\u81ea\u5df1\u7684\u865a\u62df\u5c4f\u4e0a\u6ce8\u5165\u70b9\u51fb,\u89e3\u7ed1\u540e\u52a9\u624b\u7559\u7740\u3001\u518d\u7ed1\u5b9a\u76f4\u63a5\u53ef\u7528\u3002
 * \u524d\u63d0:\u5b89\u5353 12+,\u65e0\u7ebf\u8c03\u8bd5\u5f00\u7740\u3002\u914d\u5bf9\u4e8c\u9009\u4e00:
 * - \u5e26 `-e pairingCode <6 \u4f4d\u7801>`(\u53ef\u52a0 `-e pairingPort <\u7aef\u53e3>`),\u6b64\u65f6\u7cfb\u7edf\u7684\u300c\u4f7f\u7528\u914d\u5bf9\u7801\u914d\u5bf9\u300d\u7a97\u53e3\u8981\u5f00\u7740;
 * - \u5df2\u7ecf\u7528 Orbit \u7684\u94a5\u5319\u914d\u5bf9\u8fc7:\u5e26 `-e assumePaired true`\u3002
 */
@RunWith(AndroidJUnit4::class)
class BuiltinHelperDeviceTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val args = InstrumentationRegistry.getArguments()
    private val phone = PhoneServices.of(context)
    private val engine = phone.shellManager.engine

    private fun helperUp(): IOrbitShell = runBlocking {
        when {
            args.getString("pairingCode") != null && engine.status.value != BuiltinShellStatus.Running ->
                engine.startPairing(args.getString("pairingCode")!!, args.getString("pairingPort")?.toIntOrNull())
            else -> {
                if (args.getString("assumePaired") == "true") {
                    context.getSharedPreferences("builtin_shell", Context.MODE_PRIVATE).edit().putBoolean("paired", true).commit()
                }
                engine.retry()
                assumeTrue("not paired: pass -e pairingCode <code> or -e assumePaired true", engine.status.value != BuiltinShellStatus.NotPaired)
            }
        }
        assertEquals(BuiltinShellStatus.Running, engine.status.value)
        withTimeout(5_000) { phone.hub.shell.filterNotNull().first() }
    }

    private fun poll(timeoutMs: Long, check: () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            if (check()) return true
            Thread.sleep(100)
        }
        return check()
    }

    @Test
    fun fileBridgeReadsSharedStorageAndRejectsInvalidTargets() {
        val shell = helperUp()
        val dir = "/sdcard/Download/orbit-file-bridge-${android.os.Process.myPid()}"
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val hintPrefs = context.getSharedPreferences("device-hints-test-${android.os.Process.myPid()}", Context.MODE_PRIVATE)
        val hintStore = com.orbit.assistant.settings.DeviceDirectoryStore(hintPrefs, android.os.Process.myUid() / 100000)
        val testHub = HelperHub(context, hintStore, shell)
        fun command(cmd: String) {
            android.os.ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(cmd)).use { it.readBytes() }
        }
        try {
            // executeShellCommand \u4e0d\u7ecf\u8fc7 sh\uff0c\u4e0d\u80fd\u76f4\u63a5\u7528 ';' \u548c '>'\uff1b\u501f\u52a9 ${IFS} \u5728 sh -c \u5355\u53c2\u6570\u91cc\u5206\u9694\u3002
            command("mkdir -p $dir/subdir")
            command("sh -c printf\${IFS}bridge>$dir/sample.txt")
            hintStore.save(com.orbit.assistant.settings.DeviceDirectory(dir, "Test", "Files", "user"))
            assertTrue(testHub.syncDeviceFiles())
            assertEquals("denied", shell.listFiles(dir, null, 128).getString("status"))
            hintStore.setAuthorization(dir, true, true)
            assertTrue(testHub.syncDeviceFiles())
            assertEquals("denied", shell.listFiles("/sdcard/Download", null, 128).getString("status"))
            val listing = shell.listFiles(dir, null, 128)
            assertEquals("ok", listing.getString("status"))
            val names = listing.getStringArrayList("names")!!
            val types = listing.getIntArray("types")!!
            assertEquals(1, types[names.indexOf("sample.txt")])
            assertEquals(6L, listing.getLongArray("sizes")!![names.indexOf("sample.txt")])
            assertTrue(listing.getLongArray("modified")!![names.indexOf("sample.txt")] > 0)
            assertEquals(2, types[names.indexOf("subdir")])
            val opened = shell.openFile("$dir/sample.txt")
            assertEquals("ok", opened.getString("status"))
            val fd = opened.getParcelable<android.os.ParcelFileDescriptor>("fd")!!
            android.os.ParcelFileDescriptor.AutoCloseInputStream(fd).use {
                assertEquals("bridge", it.readBytes().toString(Charsets.UTF_8))
            }
            val workspaceId = "device-file-test-${android.os.Process.myPid()}"
            val dirs = com.orbit.assistant.cap.sandbox.SandboxDirs(context)
            val sandbox = com.orbit.assistant.cap.sandbox.AndroidSandbox(context, com.orbit.assistant.cap.sandbox.SandboxState.get(context))
            try {
                val importPrefs = context.getSharedPreferences("device-import-test-${android.os.Process.myPid()}", Context.MODE_PRIVATE)
                importPrefs.edit().clear().commit()
                val store = com.orbit.assistant.task.DeviceImportStore(importPrefs)
                val deviceFiles = com.orbit.assistant.task.AndroidDeviceFiles(testHub, dirs, sandbox, hintStore, store)
                val hint = runBlocking { deviceFiles.listDirectoryHints().single { it.path == dir } }
                assertEquals("ok", hint.status)
                val updated = runBlocking { deviceFiles.updateDirectoryDescription(dir, "Reports") }
                assertEquals("orbit", updated.source)
                assertEquals("Reports", hintStore.directories().single { it.path == dir }.description)
                val copied = runBlocking { deviceFiles.importFile("$dir/sample.txt", workspaceId) }
                assertEquals("/workspace/inbox/sample.txt", copied.path)
                assertEquals(6L, copied.size)
                val key = WorkspaceKey.Conversation(workspaceId)
                dirs.gate.openRead(dirs.workspace(key), "inbox/sample.txt").use {
                    assertEquals("bridge", it.input().readBytes().toString(Charsets.UTF_8))
                }
                val record = com.orbit.assistant.task.DeviceImportStore(importPrefs).list(workspaceId).single()
                assertEquals("$dir/sample.txt", record.sourcePath)
                assertEquals(copied.path, record.workspacePath)
                assertEquals(copied, runBlocking { deviceFiles.importFile("$dir/sample.txt", workspaceId) })
                assertEquals(record.id, store.list(workspaceId).single().id)
                java.io.File(dirs.workspace(key), "inbox/sample.txt").delete()
                val replacement = runBlocking { deviceFiles.importFile("$dir/sample.txt", workspaceId) }
                assertEquals(copied.path, replacement.path)
                assertEquals(2, store.list(workspaceId).size)
                importPrefs.edit().clear().commit()
            } finally {
                runBlocking { dirs.deleteWorkspace(WorkspaceKey.Conversation(workspaceId)) }
            }
            assertEquals("not_file", shell.openFile(dir).getString("status"))
            assertEquals("denied", shell.openFile("/dev/null").getString("status"))
            assertEquals("denied", shell.openFile("/data/data/file").getString("status"))
            assertEquals("not_found", shell.openFile("$dir/missing").getString("status"))
            assertEquals("not_directory", shell.listFiles("$dir/sample.txt", null, 128).getString("status"))
            assertEquals("invalid", shell.listFiles("relative", null, 128).getString("status"))
            val first = shell.listFiles(dir, null, 1)
            assertEquals(listOf("sample.txt"), first.getStringArrayList("names"))
            val second = shell.listFiles(dir, first.getString("next"), 1)
            assertEquals(listOf("subdir"), second.getStringArrayList("names"))
            assertNull(second.getString("next"))
            command("sh -c printf\${IFS}nested>$dir/subdir/Report.PDF")
            command("ln -s /data/local/tmp $dir/escape")
            command("ln -s $dir/subdir $dir/alias")
            if (shell.listFiles(dir, null, 128).getStringArrayList("names")!!.contains("alias")) {
                val invalidPolicy = shell.setDeviceFilePolicy(1, "test-link", 1, arrayOf("$dir/alias"), booleanArrayOf(true))
                assertEquals("invalid", invalidPolicy.getString("status"))
            }
            val search = shell.searchFiles(dir, "report", "pdf", -1, -1, 2, 100, 5000)
            assertEquals("ok", search.getString("status"))
            assertEquals(listOf("Report.PDF"), search.getStringArrayList("paths")!!.map { java.io.File(it).name })
            val future = shell.searchFiles(dir, "report", "pdf", System.currentTimeMillis() + 86400000, -1, 2, 100, 5000)
            assertTrue(future.getStringArrayList("paths")!!.isEmpty())
            assertEquals("invalid", shell.searchFiles(dir, null, null, 2, 1, 2, 100, 5000).getString("status"))
            val shallow = shell.searchFiles(dir, null, null, -1, -1, 0, 100, 5000)
            assertEquals("max_depth", shallow.getString("reason"))
            assertTrue(shallow.getBoolean("truncated"))
            val bounded = shell.searchFiles(dir, null, null, -1, -1, 2, 1, 5000)
            assertEquals("max_entries", bounded.getString("reason"))
            assertEquals(1, bounded.getInt("visited"))
            assertEquals("denied", shell.searchFiles("/data/local/tmp", null, null, -1, -1, 2, 10, 1000).getString("status"))
            hintStore.setAuthorization(dir, true, false)
            assertTrue(testHub.syncDeviceFiles())
            assertEquals("denied", shell.openFile("$dir/subdir/Report.PDF").getString("status"))
            assertEquals("ok", shell.openFile("$dir/sample.txt").also { it.getParcelable<android.os.ParcelFileDescriptor>("fd")?.close() }.getString("status"))
            hintStore.setAuthorization(dir, false, false)
            assertTrue(testHub.syncDeviceFiles())
            assertEquals("denied", shell.openFile("$dir/sample.txt").getString("status"))
            assertEquals("ok", shell.setDeviceFilePolicy(1, "test-revision", 2, arrayOf(dir), booleanArrayOf(true)).getString("status"))
            assertEquals("stale_policy", shell.setDeviceFilePolicy(1, "test-revision", 1, emptyArray(), booleanArrayOf()).getString("status"))
            assertEquals("stale_policy", shell.setDeviceFilePolicy(1, "test-revision", 2, emptyArray(), booleanArrayOf()).getString("status"))
        } finally {
            runCatching { hintStore.setAuthorization(dir, false, false); testHub.syncDeviceFiles() }
            hintPrefs.edit().clear().commit()
            command("rm -rf $dir")
        }
    }

    @Test
    fun helperRunsAsShellDrivesItsDisplayAndSurvivesUnbind() {
        assumeTrue(Build.VERSION.SDK_INT >= BuiltinShellManager.MIN_SDK)
        val shell = helperUp()
        val ids = shell.identity()
        assertEquals("helper uid", 2000, ids[0])
        assertTrue("helper pid", ids[1] > 0 && ids[1] != android.os.Process.myPid())

        val conn = BuiltinShellConnection(phone.hub) { engine.need() }
        val main = InstrumentationRegistry.getInstrumentation()
        main.runOnMainSync { conn.bind() }
        val bound = runBlocking { withTimeout(5_000) { conn.shell.filterNotNull().first() } }
        assertSame(shell, bound)

        val reader = ImageReader.newInstance(720, 1280, PixelFormat.RGBA_8888, 2)
        val dm = context.getSystemService(DisplayManager::class.java)
        try {
            val displayId = bound.createDisplay(reader.surface, 720, 1280, 320)
            assertTrue("createDisplay -> $displayId", displayId > 0)
            assertNotNull("display $displayId not visible", dm.getDisplay(displayId))
            assertTrue("injectTap", bound.injectTap(displayId, 100, 100))

            // \u89e3\u7ed1:\u5c4f\u88ab\u64a4\u6389,\u548c\u670d\u52a1\u7ed3\u675f\u4e00\u6837;\u52a9\u624b\u8fdb\u7a0b\u548c\u5b83\u7684 Binder \u8fd8\u5728
            main.runOnMainSync { conn.unbind() }
            assertNull(conn.shell.value)
            assertTrue("display not released on unbind", poll(5_000) { dm.getDisplay(displayId) == null })
            assertTrue("helper died on unbind", shell.asBinder().pingBinder())
            assertSame(shell, phone.hub.shell.value)

            // \u518d\u7ed1\u5b9a:\u76f4\u63a5\u62ff\u5230\u540c\u4e00\u4e2a\u52a9\u624b,\u8fd8\u80fd\u63a5\u7740\u7528
            main.runOnMainSync { conn.bind() }
            val again = runBlocking { withTimeout(5_000) { conn.shell.filterNotNull().first() } }
            assertSame(shell, again)
            val second = again.createDisplay(reader.surface, 720, 1280, 320)
            assertTrue("createDisplay after rebind -> $second", second > 0)
            assertTrue(again.injectTap(second, 50, 50))
        } finally {
            main.runOnMainSync { conn.unbind() }
            reader.close()
        }
    }
}
