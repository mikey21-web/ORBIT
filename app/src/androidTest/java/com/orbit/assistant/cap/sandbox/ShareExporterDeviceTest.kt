package com.orbit.assistant.cap.sandbox

import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.core.workspace.SandboxError
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files

/** \u5bfc\u51fa\u5230\u300c\u4e0b\u8f7d/Orbit\u300d:\u7ecf MediaStore \u67e5\u5f97\u5230\u3001\u5927\u5c0f\u4e00\u81f4;\u8d85\u9650\u3001\u5de5\u4f5c\u533a\u5916\u3001\u94fe\u63a5\u4e00\u5f8b\u4e0d\u5bfc\u3002 */
@RunWith(AndroidJUnit4::class)
class ShareExporterDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val exporter = ShareExporter(context)
    private val ws = SandboxDirs(context).workspace(WorkspaceKey.Conversation("share-device-test")).apply { mkdirs() }
    private val exported = mutableListOf<String>()

    @After fun cleanUp() {
        for (uri in exported) runCatching { context.contentResolver.delete(android.net.Uri.parse(uri), null, null) }
        ws.deleteRecursively()
    }

    private fun expectError(code: String, block: suspend () -> Unit) = runBlocking {
        try { block(); fail("expected $code") } catch (e: SandboxError) { assertEquals(code, e.code) }
    }

    /** \u548c AndroidSandbox.share \u4e00\u6837:\u7ecf\u5173\u53e3\u6253\u5f00\u5de5\u4f5c\u533a\u91cc\u7684 [rel],\u518d\u4ece\u8fd9\u4e2a\u53e5\u67c4\u5bfc\u51fa\u3002 */
    private suspend fun export(rel: String, name: String) = AndroidFdSys.gate.openRead(ws, rel).use { exporter.export(it, name) }

    @Test fun exportsToDownloadsOrbit() = runBlocking {
        val f = File(ws, "out.txt").apply { writeText("\u4f60\u597d".repeat(1000)) }
        val name = "orbit-test-${System.currentTimeMillis()}.txt"
        val card = export(f.name, name)
        exported += card.uri
        val saved = card.savedAs
        assertTrue(saved, saved.startsWith("Download/Orbit/"))
        assertEquals(f.length(), card.size)
        context.contentResolver.query(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.Downloads.SIZE, MediaStore.Downloads.RELATIVE_PATH),
            "${MediaStore.Downloads.DISPLAY_NAME} = ?", arrayOf(saved.removePrefix("Download/Orbit/")), null,
        )!!.use { c ->
            assertTrue("not found in MediaStore", c.moveToFirst())
            assertEquals(f.length(), c.getLong(0))
            assertTrue(c.getString(1), c.getString(1).trimEnd('/').endsWith("Download/Orbit"))
        }
    }

    @Test fun tooLargeRejected() {
        val big = File(ws, "big.bin")
        RandomAccessFile(big, "rw").use { it.setLength(101L shl 20) }
        runBlocking {
            try { export("big.bin", "big.bin"); fail("exported a file over 100 MB") } catch (e: FileTooLarge) { }
        }
    }

    @Test fun outsideAndLinksRejected() {
        val outside = File(context.filesDir, "share-outside.txt").apply { writeText("secret") }
        try {
            expectError("path_outside_workspace") { export("../../../share-outside.txt", "x.txt") }
            val link = File(ws, "link.txt")
            Files.createSymbolicLink(link.toPath(), outside.toPath())
            // \u4e0d\u8ddf\u968f\u94fe\u63a5\u6253\u5f00:\u94fe\u63a5\u672c\u8eab\u6253\u4e0d\u5f00
            expectError("not_a_file") { export("link.txt", "x.txt") }
            File(ws, "out.txt").writeText("a")
            expectError("invalid_arguments") { export("out.txt", "a‮txt.exe") }
        } finally {
            outside.delete()
        }
    }

    /** \u68c0\u67e5\u4e4b\u540e\u6362\u6210 FIFO:\u4e0d\u8ddf\u968f\u3001\u4e0d\u963b\u585e\u5730\u6253\u5f00,\u6309\u7c7b\u578b\u62d2\u6389,\u4e0d\u4f1a\u5361\u5728\u8bfb\u4e0a\u3002 */
    @Test fun fifoRejectedWithoutBlocking() {
        val fifo = File(ws, "pipe.txt")
        android.system.Os.mkfifo(fifo.path, 0x180)
        val begin = System.currentTimeMillis()
        expectError("not_a_file") { export("pipe.txt", "pipe.txt") }
        assertTrue("took ${System.currentTimeMillis() - begin} ms", System.currentTimeMillis() - begin < 3_000)
    }

    /** \u6709\u591a\u4e2a\u786c\u94fe\u63a5\u7684\u6587\u4ef6\u4e0d\u5bfc(\u53ef\u80fd\u94fe\u7740 Orbit \u81ea\u5df1\u7684\u79c1\u6709\u6587\u4ef6)\u3002\u7cfb\u7edf\u4e0d\u8ba9\u5efa\u786c\u94fe\u63a5\u65f6\u8df3\u8fc7\u3002 */
    @Test fun hardLinkedFileRejected() {
        val secret = File(context.filesDir, "share-secret.txt").apply { writeText("secret") }
        val link = File(ws, "linked.txt")
        try {
            val made = runCatching { android.system.Os.link(secret.path, link.path) }.isSuccess
            org.junit.Assume.assumeTrue("hard links not allowed here", made)
            expectError("linked_file") { export("linked.txt", "linked.txt") }
        } finally {
            secret.delete()
        }
    }

    @Test fun installPackagesExported() = runBlocking {
        val suffix = System.currentTimeMillis()
        val apk = File(ws, "app.apk").apply { writeText("PK") }
        val apkName = "orbit-test-$suffix.apk"
        val apkCard = export(apk.name, apkName)
        exported += apkCard.uri
        assertEquals("Download/Orbit/$apkName", apkCard.savedAs)
        assertEquals(apk.length(), apkCard.size)
        assertEquals("PK", context.contentResolver.openInputStream(android.net.Uri.parse(apkCard.uri))!!.bufferedReader().use { it.readText() })

        File(ws, "out.txt").writeText("a")
        val aabName = "orbit-test-$suffix.aab"
        val aabCard = export("out.txt", aabName)
        exported += aabCard.uri
        assertEquals("Download/Orbit/$aabName", aabCard.savedAs)
        assertEquals("a", context.contentResolver.openInputStream(android.net.Uri.parse(aabCard.uri))!!.bufferedReader().use { it.readText() })
    }
}
