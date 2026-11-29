package com.orbit.assistant.web

import android.content.ContentValues
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.core.content.FileProvider

/**
 * \u628a\u5de5\u4f5c\u533a\u6587\u4ef6\u4ea4\u7ed9\u7f51\u9875\u6587\u4ef6\u9009\u62e9\u6846\u7528\u7684 content:// \u5730\u5740\u3002\u53ea\u8bfb:\u4e0d\u8bb8\u5199\u3001\u4e0d\u8bb8\u5220\u3001\u4e0d\u8bb8\u63d2\u5165;
 * \u53ea\u8986\u76d6\u6c99\u7bb1\u7684 work/ \u76ee\u5f55(\u89c1 res/xml/web_files.xml),\u4e0d\u5bf9\u5916\u5bfc\u51fa\u3002
 */
class WebFilesProvider : FileProvider() {
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        if (mode != "r") throw SecurityException("read-only")
        return super.openFile(uri, mode)
    }

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
