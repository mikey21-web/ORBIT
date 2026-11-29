package com.orbit.assistant.ui

import android.content.ClipData
import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.OrbitApp
import com.orbit.assistant.chat.SharedDraft
import java.io.ByteArrayOutputStream
import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import com.orbit.assistant.chat.ui.draft
import com.orbit.assistant.settings.ui.models.use

@RunWith(AndroidJUnit4::class)
class SharedImageDeviceTest {
    /** \u8d70\u771f\u5b9e ACTION_SEND\u3001\u7cfb\u7edf\u5185\u5bb9 URI \u548c\u751f\u4ea7 Activity,\u786e\u8ba4\u56fe\u7247\u53ea\u8fdb\u79c1\u6709\u8349\u7a3f,\u4e0d\u81ea\u52a8\u542f\u52a8\u4efb\u52a1\u3002 */
    @Test
    fun imageShareBecomesPrivateDraftWithoutStartingTask() {
        val encoded = ByteArrayOutputStream()
        val bitmap = Bitmap.createBitmap(2, 3, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(36, 102, 180)) }
        assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, encoded))
        bitmap.recycle()
        val bytes = encoded.toByteArray()
        checkFileShare(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "photo.png", "image/png", bytes, "\u56fe\u7247\u5206\u4eab\u8349\u7a3f\u9a8c\u8bc1", photo = true)
    }

    @Test
    fun pdfSharedViaClipDataKeepsItsNameAndCaption() {
        checkFileShare(MediaStore.Downloads.EXTERNAL_CONTENT_URI, "\u4f1a\u8bae\u8bb0\u5f55.pdf", "application/pdf",
            "%PDF-1.7\n%%EOF".toByteArray(), "\u8bf7\u603b\u7ed3\u4f1a\u8bae\u8bb0\u5f55", clipOnly = true)
    }

    @Test
    fun plainTextFileWithoutCaptionIsAnAttachment() {
        checkFileShare(MediaStore.Downloads.EXTERNAL_CONTENT_URI, "\u6e05\u5355.txt", "text/plain", "\u7b2c\u4e00\u9879".toByteArray(), "")
    }

    @Test
    fun multipleMixedFilesShareIntoOnePrivateDraftWithoutStartingTask() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val target = instrumentation.targetContext
        val app = target.applicationContext as OrbitApp
        val resolver = target.contentResolver
        val encoded = ByteArrayOutputStream()
        val bitmap = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(12, 160, 90)) }
        assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, encoded))
        bitmap.recycle()
        val photoBytes = encoded.toByteArray()
        val pdfBytes = "%PDF-1.7\n%%EOF".toByteArray()
        val photoName = "orbit-${SystemClock.elapsedRealtimeNanos()}-multi.png"
        val pdfName = "orbit-${SystemClock.elapsedRealtimeNanos()}-multi.pdf"
        val photoUri = requireNotNull(resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, photoName)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/png")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }))
        val pdfUri = requireNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, pdfName)
            put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }))
        try {
            resolver.openOutputStream(photoUri, "w")!!.use { it.write(photoBytes) }
            resolver.update(photoUri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            resolver.openOutputStream(pdfUri, "w")!!.use { it.write(pdfBytes) }
            resolver.update(pdfUri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                setPackage(target.packageName)
                type = "*/*"
                putExtra(Intent.EXTRA_TEXT, "\u4e00\u8d77\u6574\u7406\u8fd9\u4e24\u4efd\u6750\u6599")
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(photoUri, pdfUri))
                clipData = ClipData.newRawUri(photoName, photoUri).apply { addItem(ClipData.Item(pdfUri)) }
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            assertEquals(MainActivity::class.java.name, intent.resolveActivity(target.packageManager)?.className)
            val runsBefore = app.taskState.runs.value.map { it.runId.value }.toSet()
            var received: SharedDraft? = null
            val scenario = ActivityScenario.launch<MainActivity>(intent)
            try {
                val deadline = SystemClock.uptimeMillis() + 15_000
                while (SystemClock.uptimeMillis() < deadline) {
                    instrumentation.waitForIdleSync()
                    received = app.sharedDrafts.readAll().firstOrNull { d ->
                        d.attachments.map { it.name } == listOf(photoName, pdfName)
                    }
                    if (received != null) break
                    SystemClock.sleep(100)
                }
                assertNotNull("The production activity did not save the multi-file draft", received)
                val draft = requireNotNull(received)
                assertEquals("\u4e00\u8d77\u6574\u7406\u8fd9\u4e24\u4efd\u6750\u6599", draft.text)
                assertEquals(2, draft.attachments.size)
                assertTrue(draft.attachments[0].photo)
                assertEquals(false, draft.attachments[1].photo)
                assertArrayEquals(photoBytes, requireNotNull(app.sharedDrafts.attachmentFile(draft.attachments[0].fileName)).readBytes())
                assertArrayEquals(pdfBytes, requireNotNull(app.sharedDrafts.attachmentFile(draft.attachments[1].fileName)).readBytes())
                assertEquals(listOf(photoName, pdfName), app.chat.ui.value.attachments.map { it.name })
                assertEquals("Sharing multiple files must not start a task", runsBefore,
                    app.taskState.runs.value.map { it.runId.value }.toSet())
            } finally {
                received?.let { app.sharedDrafts.clear(it.conversationId) }
                runCatching { scenario.onActivity { it.finish() } }
            }
        } finally {
            resolver.delete(photoUri, null, null)
            resolver.delete(pdfUri, null, null)
        }
    }

    private fun checkFileShare(collection: Uri, name: String, mime: String, bytes: ByteArray, text: String,
        photo: Boolean = false, clipOnly: Boolean = false) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val target = instrumentation.targetContext
        val app = target.applicationContext as OrbitApp
        val resolver = target.contentResolver
        val displayName = "orbit-${SystemClock.elapsedRealtimeNanos()}-$name"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = requireNotNull(resolver.insert(collection, values))
        try {
            resolver.openOutputStream(uri, "w")!!.use { it.write(bytes) }
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            val intent = Intent(Intent.ACTION_SEND).apply {
                setPackage(target.packageName)
                type = mime
                if (text.isNotEmpty()) putExtra(Intent.EXTRA_TEXT, text)
                if (!clipOnly) putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newRawUri(displayName, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            assertEquals(MainActivity::class.java.name, intent.resolveActivity(target.packageManager)?.className)
            val runsBefore = app.taskState.runs.value.map { it.runId.value }.toSet()
            var received: SharedDraft? = null
            val scenario = ActivityScenario.launch<MainActivity>(intent)
            try {
                val deadline = SystemClock.uptimeMillis() + 15_000
                while (SystemClock.uptimeMillis() < deadline) {
                    instrumentation.waitForIdleSync()
                    received = app.sharedDrafts.readAll().firstOrNull { it.attachment?.name == displayName }
                    if (received != null) break
                    SystemClock.sleep(100)
                }
                assertNotNull("The production activity did not save the $mime draft", received)
                val draft = requireNotNull(received)
                assertEquals(text, draft.text)
                val attachment = requireNotNull(draft.attachment)
                assertEquals(photo, attachment.photo)
                assertEquals(bytes.size.toLong(), attachment.size)
                val privateCopy = requireNotNull(app.sharedDrafts.attachmentFile(attachment.fileName))
                assertArrayEquals(bytes, privateCopy.readBytes())
                val tray = app.chat.ui.value.attachments.single()
                assertEquals(photo, tray.photo)
                val trayUri = Uri.parse(tray.uri)
                resolver.query(trayUri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)!!.use {
                    assertTrue(it.moveToFirst())
                    assertEquals(displayName, it.getString(0))
                }
                val draftDir = File(target.filesDir, "shared-drafts").canonicalFile
                assertTrue(privateCopy.canonicalFile.toPath().startsWith(draftDir.toPath()))
                assertEquals("Sharing a draft must not start a task", runsBefore,
                    app.taskState.runs.value.map { it.runId.value }.toSet())
            } finally {
                received?.let { app.sharedDrafts.clear(it.conversationId) }
                runCatching { scenario.onActivity { it.finish() } }
            }
        } finally {
            resolver.delete(uri, null, null)
        }
    }

    /** \u754c\u9762\u5df2\u5728\u540e\u53f0\u5b58\u6d3b\u65f6\u6536\u5230\u5206\u4eab:\u7a7a\u8f93\u5165\u6846\u76f4\u63a5\u586b\u5165\u5f53\u524d\u4f1a\u8bdd,\u5df2\u6709\u8349\u7a3f\u65f6\u7b49\u5f85\u7528\u6237\u786e\u8ba4\u66ff\u6362\u6216\u53d6\u6d88\u3002 */
    @Test
    fun shareWhileActivityAliveTargetsCurrentConversationAndPromptsWhenDraftExists() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val target = instrumentation.targetContext
        val app = target.applicationContext as OrbitApp
        val launchIntent = Intent(target, MainActivity::class.java)
        val scenario = ActivityScenario.launch<MainActivity>(launchIntent)
        try {
            val conversationId = app.conversations.newConversation()
            scenario.onActivity {
                app.chat.openConversation(conversationId)
                app.chat.input("")
            }
            instrumentation.waitForIdleSync()

            val firstText = "\u540e\u53f0\u5206\u4eab\u76f4\u63a5\u8fdb\u5f53\u524d\u4f1a\u8bdd"
            val firstShare = Intent(Intent.ACTION_SEND).apply {
                setClassName(target.packageName, MainActivity::class.java.name)
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, firstText)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            target.startActivity(firstShare)
            val deadline1 = SystemClock.uptimeMillis() + 10_000
            while (SystemClock.uptimeMillis() < deadline1 && app.chat.ui.value.input != firstText) {
                instrumentation.waitForIdleSync()
                SystemClock.sleep(50)
            }
            assertEquals(conversationId, app.chat.ui.value.conversationId)
            assertEquals(firstText, app.chat.ui.value.input)
            assertNull(app.chat.ui.value.pendingSharedDraft)

            val secondText = "\u540e\u53f0\u5206\u4eab\u9700\u8981\u786e\u8ba4\u66ff\u6362"
            val secondShare = Intent(Intent.ACTION_SEND).apply {
                setClassName(target.packageName, MainActivity::class.java.name)
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, secondText)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            target.startActivity(secondShare)
            val deadline2 = SystemClock.uptimeMillis() + 10_000
            while (SystemClock.uptimeMillis() < deadline2 && app.chat.ui.value.pendingSharedDraft == null) {
                instrumentation.waitForIdleSync()
                SystemClock.sleep(50)
            }
            assertEquals(conversationId, app.chat.ui.value.conversationId)
            assertEquals(firstText, app.chat.ui.value.input)
            assertEquals(secondText, app.chat.ui.value.pendingSharedDraft?.text)

            val missingImage = Intent(Intent.ACTION_SEND).apply { type = "image/png" }
            scenario.onActivity { instrumentation.callActivityOnNewIntent(it, missingImage) }
            assertEquals(secondText, app.chat.ui.value.pendingSharedDraft?.text)
            assertEquals(secondText, app.sharedDrafts.readPending()?.text)

            scenario.onActivity { app.chat.confirmPendingSharedDraft() }
            instrumentation.waitForIdleSync()
            assertEquals(conversationId, app.chat.ui.value.conversationId)
            assertEquals(secondText, app.chat.ui.value.input)
            assertNull(app.chat.ui.value.pendingSharedDraft)
        } finally {
            app.chat.cancelPendingSharedDraft()
            app.chat.ui.value.conversationId?.let { app.sharedDrafts.clear(it) }
            runCatching { scenario.onActivity { it.finish() } }
        }
    }
}
