package com.orbit.assistant.media

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.os.Bundle
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.InputStream

/**
 * \u5206\u4eab\u524d\u628a\u5de5\u4f5c\u533a\u91cc\u7684\u4e00\u4e2a\u6587\u4ef6(\u56fe\u7247\u3001\u89c6\u9891)\u590d\u5236\u5230\u300c\u4e0b\u8f7d/Orbit/share\u300d:MediaStore \u7684 content URI \u53ef\u4ee5\u88ab\u5bf9\u65b9 App \u8bfb\u53d6,
 * \u4e0d\u9700\u8981 FileProvider,\u4e5f\u4e0d\u9700\u8981\u5b58\u50a8\u6743\u9650\u3002\u590d\u5236\u51fa\u6765\u7684\u662f\u72ec\u7acb\u7684\u4e00\u4efd,\u4efb\u52a1\u7ed3\u675f\u3001\u5de5\u4f5c\u533a\u88ab\u6e05\u7406\u540e\u5bf9\u65b9\u4ecd\u80fd\u8bfb\u3002
 */
class ShareFileExporter(private val context: Context) {
    suspend fun save(bytes: ByteArray, mime: String, name: String): ShareableFile =
        ByteArrayInputStream(bytes).use { save(it, mime, name) }

    /** \u8fb9\u8bfb\u8fb9\u5199,\u4e0d\u628a\u6574\u4e2a\u6587\u4ef6\u8bfb\u8fdb\u5185\u5b58(\u89c6\u9891\u53ef\u4ee5\u6709\u51e0\u767e MB);\u534f\u7a0b\u53d6\u6d88\u65f6\u5220\u6389\u5199\u4e86\u4e00\u534a\u7684\u526f\u672c\u3002 */
    suspend fun save(input: InputStream, mime: String, name: String): ShareableFile = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val display = if (name.substringAfterLast('.', "").isEmpty()) "$name.${extensionOf(mime)}" else name
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, display)
            put(MediaStore.Downloads.RELATIVE_PATH, "$DIRECTORY/")
            put(MediaStore.Downloads.MIME_TYPE, mime)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("MediaStore insert failed")
        try {
            resolver.openOutputStream(uri)?.use { out ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                }
            } ?: throw IllegalStateException("MediaStore openOutputStream failed")
            resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
        } catch (e: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
        ShareableFile(uri, mime)
    }

    /** \u5220\u6389\u4e0a\u6b21\u8fdb\u7a0b\u7559\u4e0b\u7684\u3001\u6ca1\u5199\u5b8c\u7684\u5206\u4eab\u526f\u672c;\u542f\u52a8\u65f6\u8c03\u7528\u3002 */
    fun cleanPending() {
        val resolver = context.contentResolver
        val args = Bundle().apply {
            putString(ContentResolver.QUERY_ARG_SQL_SELECTION,
                "${MediaStore.MediaColumns.IS_PENDING} = 1 AND ${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ? AND ${MediaStore.MediaColumns.OWNER_PACKAGE_NAME} = ?")
            putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, arrayOf("$DIRECTORY/%", context.packageName))
            putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_INCLUDE)
        }
        val ids = resolver.query(MediaStore.Downloads.EXTERNAL_CONTENT_URI, arrayOf(MediaStore.MediaColumns._ID), args, null)?.use { c ->
            buildList { while (c.moveToNext()) add(c.getLong(0)) }
        }.orEmpty()
        for (id in ids) runCatching { resolver.delete(ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, id), null, null) }
    }

    private fun extensionOf(mime: String): String = shareExtension(mime)

    private companion object {
        const val DIRECTORY = "Download/Orbit/share"
    }
}

/** \u6ca1\u6709\u6269\u5c55\u540d\u7684\u5206\u4eab\u6587\u4ef6\u6309 MIME \u8865\u4e00\u4e2a;\u8ba4\u4e0d\u51fa\u7684\u56fe\u7247\u6309 png\u3001\u89c6\u9891\u6309 mp4\u3002 */
internal fun shareExtension(mime: String): String {
    val type = mime.substringBefore('/').lowercase()
    return when (mime.substringAfter('/', "").lowercase()) {
        "jpeg", "jpg" -> "jpg"
        "webp" -> "webp"
        "gif" -> "gif"
        "png" -> "png"
        "webm" -> "webm"
        "quicktime" -> "mov"
        "x-matroska" -> "mkv"
        "3gpp" -> "3gp"
        "mp4" -> "mp4"
        else -> if (type == "video") "mp4" else "png"
    }
}
