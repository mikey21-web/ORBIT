package com.orbit.assistant.ui

import android.content.ContentValues
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.core.content.FileProvider

/**
 * \u4efb\u52a1\u62a5\u544a\u5206\u4eab\u7528\u7684\u4e34\u65f6\u6587\u4ef6\uff08cache/report-share/\uff0c\u89c1 res/xml/report_files.xml\uff09\u3002
 * \u53ea\u8bfb\uff1a\u5206\u4eab\u9762\u677f\u91cc\u7684\u63a5\u6536\u65b9\u62ff\u5230\u7684\u662f\u4e00\u6b21\u6027\u7684\u8bfb\u6388\u6743\uff0c\u4e0d\u5141\u8bb8\u6539\u5199\u6216\u5220\u9664\u3002
 */
class ReportFilesProvider : FileProvider() {
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        if (mode != "r") throw SecurityException("read-only")
        return super.openFile(uri, mode)
    }

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
