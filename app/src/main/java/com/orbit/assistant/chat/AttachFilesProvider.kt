package com.orbit.assistant.chat

import android.content.ContentValues
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.core.content.FileProvider

/**
 * \u5bf9\u8bdd\u9875\u9644\u4ef6\u7528\u7684 content:// \u5730\u5740(\u89c1 res/xml/attach_files.xml),\u4e0d\u5bf9\u5916\u5bfc\u51fa,\u53ea\u5728\u7528\u5230\u65f6\u4e34\u65f6\u6388\u6743:
 * - camera/:\u7cfb\u7edf\u76f8\u673a\u62cd\u7684\u7167\u7247\u5199\u5230\u8fd9\u91cc(\u62cd\u7167\u65f6\u6388\u6743\u76f8\u673a App \u5199\u8fd9\u4e00\u4e2a\u6587\u4ef6),\u53d1\u9001\u65f6\u518d\u590d\u5236\u8fdb\u5bf9\u8bdd\u5de5\u4f5c\u533a;
 * - viewing/:\u70b9\u5f00\u5df2\u53d1\u51fa\u7684\u7167\u7247\u3001\u6587\u4ef6\u65f6\u4ece\u5de5\u4f5c\u533a\u590d\u5236\u51fa\u6765\u7684\u4e00\u4efd,\u4ea4\u7ed9 App \u91cc\u7684\u67e5\u770b\u9875(\u6216\u7528\u6237\u9009\u7684\u522b\u7684 App)\u53ea\u8bfb\u6253\u5f00\u3002
 * \u5de5\u4f5c\u533a\u672c\u8eab\u4e0d\u5f00\u653e\u3002\u9664 camera/ \u5916\u53ea\u8bfb;\u4e0d\u8bb8\u5220\u3001\u4e0d\u8bb8\u63d2\u5165\u3002
 */
class AttachFilesProvider : FileProvider() {
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        if (mode != "r" && uri.pathSegments.firstOrNull() != CAMERA) throw SecurityException("read-only")
        return super.openFile(uri, mode)
    }

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

    companion object {
        /** \u548c attach_files.xml \u91cc\u7684 name \u4e00\u81f4:\u5730\u5740\u7684\u7b2c\u4e00\u6bb5\u3002 */
        const val CAMERA = "camera"

        fun authority(packageName: String) = "$packageName.attachfiles"
    }
}
