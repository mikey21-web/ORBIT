package com.orbit.assistant.cap.sandbox

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import com.orbit.assistant.chat.SharedFile
import com.orbit.assistant.core.workspace.GatedFile
import com.orbit.assistant.core.workspace.SandboxError
import com.orbit.assistant.core.cap.sandbox.ShareRules
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.security.MessageDigest

class FileTooLarge(val bytes: Long) : Exception("file is larger than ${ShareRules.MAX_BYTES shr 20} MB")

/** \u628a\u5de5\u4f5c\u533a\u91cc\u7684\u6587\u4ef6\u5b58\u5230\u624b\u673a\u7684\u300c\u4e0b\u8f7d/Orbit\u300d(MediaStore,\u4e0d\u9700\u8981\u5b58\u50a8\u6743\u9650)\u3002 */
class ShareExporter(private val context: Context) {
    /**
     * [file] \u5df2\u8fc7\u5173\u53e3\u6838\u5b9e(\u4e0d\u8ddf\u968f\u94fe\u63a5\u6253\u5f00\u4e00\u6b21,\u6309\u53e5\u67c4\u786e\u8ba4\u5728\u5b83\u81ea\u5df1\u7684\u5de5\u4f5c\u533a\u91cc\u3001\u662f\u666e\u901a\u6587\u4ef6\u3001\u53ea\u6709\u4e00\u4e2a\u786c\u94fe\u63a5);
     * \u8fd9\u91cc\u518d\u770b\u5927\u5c0f\u4e0d\u8d85\u8fc7 100 MB,\u7136\u540e\u4ece\u8fd9\u540c\u4e00\u4e2a\u53e5\u67c4\u590d\u5236\u3002\u68c0\u67e5\u4e4b\u540e\u88ab\u6362\u6210\u94fe\u63a5\u6216\u522b\u7684\u6587\u4ef6\u4e5f\u8bfb\u4e0d\u5230\u5916\u9762\u7684\u4e1c\u897f\u3002
     * \u8fd4\u56de\u5bfc\u51fa\u7684\u6587\u4ef6,\u5176\u4e2d savedAs \u662f "Download/Orbit/<\u5b9e\u9645\u540d\u5b57>"(\u91cd\u540d\u65f6\u7cfb\u7edf\u52a0\u5e8f\u53f7);\u4e0d\u4f1a\u628a Orbit \u7684\u79c1\u6709\u8def\u5f84\u4ea4\u51fa\u53bb\u3002
     */
    suspend fun export(file: GatedFile, requestedName: String): SharedFile = withContext(Dispatchers.IO) {
        if (!ShareRules.plainName(requestedName)) throw SandboxError("invalid_arguments", "name: must be a plain file name", recoverable = true)
        val name = ShareRules.fitName(requestedName)
        if (file.size > ShareRules.MAX_BYTES) throw FileTooLarge(file.size)
        copyOut(file.input(), name)
    }

    private suspend fun copyOut(input: InputStream, name: String): SharedFile {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.RELATIVE_PATH, "${android.os.Environment.DIRECTORY_DOWNLOADS}/Orbit/")
            mimeOf(name)?.let { put(MediaStore.Downloads.MIME_TYPE, it) }
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: throw IllegalStateException("MediaStore insert failed")
        val digest = MessageDigest.getInstance("SHA-256")
        var size = 0L
        try {
            resolver.openOutputStream(uri)!!.use { out ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    // \u4f1a\u8bdd\u5173\u4e86(\u4efb\u52a1\u53d6\u6d88\u3001\u547d\u4ee4\u7ed3\u675f)\u5c31\u4e0d\u518d\u5199\u4e0b\u53bb
                    currentCoroutineContext().ensureActive()
                    val n = input.read(buf)
                    if (n < 0) break
                    size += n
                    // \u68c0\u67e5\u4e4b\u540e\u6587\u4ef6\u53c8\u53d8\u5927\u4e86:\u540c\u6837\u6309\u4e0a\u9650\u7b97
                    if (size > ShareRules.MAX_BYTES) throw FileTooLarge(size)
                    out.write(buf, 0, n)
                    digest.update(buf, 0, n)
                }
            }
            currentCoroutineContext().ensureActive()
            resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
        } catch (e: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
        val actual = displayName(uri) ?: name
        return SharedFile(actual, size, "Download/Orbit/$actual", uri.toString(), digest.digest().joinToString("") { "%02x".format(it) })
    }

    /**
     * \u5220\u6389\u672c App \u5728\u300c\u4e0b\u8f7d/Orbit\u300d\u91cc\u7559\u4e0b\u7684\u3001\u6ca1\u5199\u5b8c\u7684\u6761\u76ee(\u5199\u5230\u4e00\u534a\u8fdb\u7a0b\u88ab\u6740\u4f1a\u7559\u4e0b IS_PENDING \u7684\u7a7a\u58f3)\u3002\u542f\u52a8\u65f6\u8c03\u7528\u3002
     */
    fun cleanPending() {
        val resolver = context.contentResolver
        val args = Bundle().apply {
            putString(ContentResolver.QUERY_ARG_SQL_SELECTION,
                "${MediaStore.MediaColumns.IS_PENDING} = 1 AND ${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ? AND ${MediaStore.MediaColumns.OWNER_PACKAGE_NAME} = ?")
            putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, arrayOf("${android.os.Environment.DIRECTORY_DOWNLOADS}/Orbit/%", context.packageName))
            putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_INCLUDE)
        }
        val ids = resolver.query(MediaStore.Downloads.EXTERNAL_CONTENT_URI, arrayOf(MediaStore.MediaColumns._ID), args, null)?.use { c ->
            buildList { while (c.moveToNext()) add(c.getLong(0)) }
        }.orEmpty()
        for (id in ids) runCatching { resolver.delete(ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, id), null, null) }
    }

    private fun displayName(uri: Uri): String? =
        context.contentResolver.query(uri, arrayOf(MediaStore.Downloads.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }

    private fun mimeOf(name: String): String? =
        name.substringAfterLast('.', "").lowercase().takeIf { it.isNotEmpty() }?.let { MimeTypeMap.getSingleton().getMimeTypeFromExtension(it) }
}
