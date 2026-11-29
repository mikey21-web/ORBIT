package com.orbit.assistant.chat

import android.content.ContentResolver
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import com.orbit.assistant.cap.sandbox.AttachmentFailure
import com.orbit.assistant.cap.sandbox.AttachmentFailureReason
import com.orbit.assistant.cap.sandbox.Attachments
import com.orbit.assistant.settings.FeatureFlags
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.util.UUID

/** \u6279\u91cf\u5bfc\u5165\u7cfb\u7edf\u5206\u4eab\u6587\u4ef6\u7684\u7ed3\u679c:\u6210\u529f\u590d\u5236\u7684\u8349\u7a3f\u4e0e\u5355\u9879\u5931\u8d25\u539f\u56e0\u3002 */
data class SharedDraftImportResult(
    val draft: SharedDraft,
    val failures: List<AttachmentFailure> = emptyList(),
)

/** \u628a\u7cfb\u7edf\u5206\u4eab\u7684\u6587\u4ef6\u590d\u5236\u5230\u79c1\u6709\u8349\u7a3f\u76ee\u5f55\uff0c\u4e0d\u4f9d\u8d56\u4e4b\u540e\u4ecd\u6709\u6548\u7684 URI \u6388\u6743\u3002 */
class SharedDraftImporter(private val context: Context, private val store: SharedDraftStore) {
    suspend fun attachment(text: String, uri: Uri, declaredType: String?): SharedDraft? =
        attachments(text, listOf(uri), declaredType)?.draft

    /**
     * \u590d\u5236\u4e00\u4e2a\u6216\u591a\u4e2a\u5916\u90e8\u5185\u5bb9 URI \u5230\u79c1\u6709\u8349\u7a3f\u76ee\u5f55\u3002
     * - \u81f3\u5c11\u6709\u4e00\u4e2a\u6587\u4ef6\u590d\u5236\u6210\u529f\u65f6\u8fd4\u56de\u8349\u7a3f\u4e0e\u5355\u9879\u5931\u8d25\u5217\u8868;\u5168\u90e8\u5931\u8d25\u8fd4\u56de null\u3002
     * - \u4e2d\u9014\u53d6\u6d88\u65f6\u5220\u9664\u5df2\u590d\u5236\u7684\u5168\u90e8\u79c1\u6709\u526f\u672c,\u4e0d\u7559\u4e0b\u5b64\u513f\u6587\u4ef6\u3002
     */
    suspend fun attachments(text: String, uris: List<Uri>, declaredType: String?): SharedDraftImportResult? {
        if (text.length > SharedDraftStore.MAX_TEXT_CHARS || uris.isEmpty()) return null
        val copiedFiles = mutableListOf<File>()
        return try {
            withContext(Dispatchers.IO) {
                val succeeded = mutableListOf<SharedDraftAttachment>()
                val failures = mutableListOf<AttachmentFailure>()
                for (uri in uris.take(SharedDraftStore.MAX_ATTACHMENTS)) {
                    currentCoroutineContext().ensureActive()
                    when (val outcome = copyOne(uri, declaredType, copiedFiles)) {
                        is SingleOutcome.Copied -> succeeded += outcome.attachment
                        is SingleOutcome.Failed -> failures += outcome.failure
                    }
                }
                if (succeeded.isEmpty()) {
                    copiedFiles.forEach { it.delete() }
                    return@withContext null
                }
                SharedDraftImportResult(SharedDraft("", text, succeeded), failures)
            }
        } catch (e: CancellationException) {
            // withContext \u5728\u590d\u5236\u521a\u5b8c\u6210\u3001\u7ed3\u679c\u5c1a\u672a\u4ea4\u7ed9\u754c\u9762\u7684\u90a3\u4e00\u523b\u4e5f\u53ef\u80fd\u88ab\u53d6\u6d88;\u8fd9\u4e9b\u526f\u672c\u8fd8\u6ca1\u7ed1\u5230\u8349\u7a3f,\u4e0d\u80fd\u7559\u4e0b\u3002
            copiedFiles.forEach { it.delete() }
            throw e
        } catch (e: Exception) {
            copiedFiles.forEach { it.delete() }
            null
        }
    }

    private sealed interface SingleOutcome {
        data class Copied(val attachment: SharedDraftAttachment) : SingleOutcome
        data class Failed(val failure: AttachmentFailure) : SingleOutcome
    }

    private suspend fun copyOne(uri: Uri, declaredType: String?, copiedFiles: MutableList<File>): SingleOutcome {
        var finalFile: File? = null
        var fallbackLabel = uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "file"
        return try {
            if (uri.scheme != ContentResolver.SCHEME_CONTENT) {
                return SingleOutcome.Failed(AttachmentFailure(Attachments.safeName(fallbackLabel), AttachmentFailureReason.IO_ERROR))
            }
            // Android \u8de8\u7528\u6237 URI \u7684 authority \u53ef\u4ee5\u662f\u300c\u7528\u6237\u7f16\u53f7@\u63d0\u4f9b\u65b9\u300d\u3002
            val authority = uri.authority.orEmpty().substringAfterLast('@')
            if (authority.isBlank() || authority == context.packageName || authority.startsWith("${context.packageName}.")) {
                return SingleOutcome.Failed(AttachmentFailure(Attachments.safeName(fallbackLabel), AttachmentFailureReason.IO_ERROR))
            }
            if (uri.path?.split('/')?.any { it == ".." } == true) {
                return SingleOutcome.Failed(AttachmentFailure(Attachments.safeName(fallbackLabel), AttachmentFailureReason.IO_ERROR))
            }
            val resolver = context.contentResolver
            val maxBytes = FeatureFlags.get(context).attachmentMaxBytes()
            val providerType = runCatching { resolver.getType(uri) }.getOrNull()?.substringBefore(';')?.trim()?.lowercase()
            var display: String? = null
            var declaredSize = -1L
            runCatching {
                resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        val nameColumn = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeColumn = c.getColumnIndex(OpenableColumns.SIZE)
                        if (nameColumn >= 0) display = c.getString(nameColumn)
                        if (sizeColumn >= 0 && !c.isNull(sizeColumn)) declaredSize = c.getLong(sizeColumn)
                    }
                }
            }
            val sourceName = display?.takeIf { it.isNotBlank() }
                ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { '.' in it }
            if (sourceName != null) fallbackLabel = sourceName
            if (declaredSize > maxBytes) {
                return SingleOutcome.Failed(AttachmentFailure(Attachments.safeName(fallbackLabel), AttachmentFailureReason.TOO_LARGE))
            }
            val mimeMap = MimeTypeMap.getSingleton()
            val suffix = sourceName?.substringAfterLast('.', "")?.lowercase()?.takeIf { it.matches(EXTENSION) }
            val mime = listOfNotNull(providerType, declaredType).firstOrNull {
                it.contains('/') && '*' !in it && it != "application/octet-stream"
            } ?: suffix?.let { mimeMap.getMimeTypeFromExtension(it) }
            val photo = mime?.startsWith("image/") == true || declaredType?.startsWith("image/") == true ||
                providerType?.startsWith("image/") == true
            if (photo && mime != null && !mime.startsWith("image/")) {
                return SingleOutcome.Failed(AttachmentFailure(Attachments.safeName(fallbackLabel), AttachmentFailureReason.IO_ERROR))
            }
            val extension = mime?.let { mimeMap.getExtensionFromMimeType(it) }?.takeIf { it.matches(EXTENSION) }
                ?: suffix ?: if (photo) "img" else "bin"
            val fallbackName = if (photo) "image.$extension" else "attachment.$extension"
            val name = Attachments.safeName(sourceName ?: fallbackName)
            fallbackLabel = name
            val fileName = "${UUID.randomUUID()}.$extension"
            val final = store.attachmentFile(fileName)
                ?: return SingleOutcome.Failed(AttachmentFailure(name, AttachmentFailureReason.IO_ERROR))
            finalFile = final
            copiedFiles += final
            val tmp = store.attachmentFile("$fileName.tmp")
                ?: return SingleOutcome.Failed(AttachmentFailure(name, AttachmentFailureReason.IO_ERROR)).also {
                    copiedFiles.remove(final)
                }
            val size = resolver.openInputStream(uri)?.use { input ->
                SharedDraftCopy.copy(input, tmp, final, maxBytes = maxBytes) { tmp.parentFile?.usableSpace ?: 0L }
            } ?: run {
                copiedFiles.remove(final)
                final.delete()
                return SingleOutcome.Failed(AttachmentFailure(name, AttachmentFailureReason.IO_ERROR))
            }
            if (photo) {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                final.inputStream().use { BitmapFactory.decodeStream(it, null, bounds) }
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                    copiedFiles.remove(final)
                    final.delete()
                    return SingleOutcome.Failed(AttachmentFailure(name, AttachmentFailureReason.IO_ERROR))
                }
            }
            SingleOutcome.Copied(SharedDraftAttachment(fileName, name, size, photo))
        } catch (e: CancellationException) {
            throw e
        } catch (e: SharedDraftCopyException) {
            finalFile?.let { copiedFiles.remove(it); it.delete() }
            SingleOutcome.Failed(AttachmentFailure(Attachments.safeName(fallbackLabel), e.reason))
        } catch (_: Exception) {
            finalFile?.let { copiedFiles.remove(it); it.delete() }
            SingleOutcome.Failed(AttachmentFailure(Attachments.safeName(fallbackLabel), AttachmentFailureReason.IO_ERROR))
        }
    }

    private companion object {
        val EXTENSION = Regex("[a-z0-9]{1,16}")
    }
}

internal class SharedDraftCopyException(val reason: AttachmentFailureReason, message: String) : IllegalStateException(message)

/** \u6709\u754c\u590d\u5236:\u6bcf\u4e2a\u5757\u90fd\u68c0\u67e5\u53d6\u6d88\u548c\u7a7a\u95f4;\u5931\u8d25\u6216\u53d6\u6d88\u65f6\u4e0d\u7559\u4e0b\u534a\u4efd\u4e34\u65f6\u6587\u4ef6\u3002 */
internal object SharedDraftCopy {
    suspend fun copy(
        input: InputStream,
        tmp: File,
        final: File,
        maxBytes: Long = Attachments.MAX_BYTES,
        minFree: Long = Attachments.MIN_FREE,
        freeBytes: () -> Long,
    ): Long {
        try {
            tmp.parentFile?.mkdirs()
            var size = 0L
            tmp.outputStream().use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    if (freeBytes() < minFree) throw SharedDraftCopyException(AttachmentFailureReason.LOW_DEVICE_SPACE, "storage low")
                    val n = input.read(buffer)
                    if (n < 0) break
                    size += n
                    if (size > maxBytes) throw SharedDraftCopyException(AttachmentFailureReason.TOO_LARGE, "too large")
                    output.write(buffer, 0, n)
                }
            }
            if (!tmp.renameTo(final)) throw SharedDraftCopyException(AttachmentFailureReason.IO_ERROR, "cannot finish")
            return size
        } catch (t: Throwable) {
            tmp.delete()
            throw t
        }
    }
}
