package com.orbit.assistant.about

import android.content.ContentValues
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.core.content.FileProvider

/**
 * \u8d70\u7f51\u7edc\u4ee3\u7406\u65f6\u7531 Orbit \u81ea\u5df1\u4e0b\u7684\u5b89\u88c5\u5305,\u4ea4\u7ed9\u7cfb\u7edf\u5b89\u88c5\u5668\u7528\u7684 content:// \u5730\u5740(\u7cfb\u7edf\u4e0b\u8f7d\u670d\u52a1\u4e0b\u7684\u90a3\u4efd\u7531\u5b83\u81ea\u5df1\u7ed9\u5730\u5740)\u3002
 * \u53ea\u8986\u76d6\u66f4\u65b0\u5305\u76ee\u5f55(\u89c1 res/xml/update_files.xml),\u53ea\u8bfb,\u4e0d\u5bf9\u5916\u5bfc\u51fa,\u5b89\u88c5\u65f6\u4e34\u65f6\u6388\u6743\u3002
 */
class UpdateFilesProvider : FileProvider() {
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        if (mode != "r") throw SecurityException("read-only")
        return super.openFile(uri, mode)
    }

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
