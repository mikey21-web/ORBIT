package com.orbit.assistant.cap.phone.shell

import android.content.ClipData
import android.content.Intent
import android.net.Uri

/** \u6587\u5b57\u5206\u4eab:\u5b89\u5353\u7684 ACTION_SEND,\u7c7b\u578b text/plain,\u6587\u5b57\u653e\u5728 EXTRA_TEXT,\u53ea\u4ea4\u7ed9\u4e00\u4e2a\u5305\u3002 */
object ShareIntent {
    const val TYPE = "text/plain"

    fun of(packageName: String, text: String): Intent = Intent(Intent.ACTION_SEND).setType(TYPE).putExtra(Intent.EXTRA_TEXT, text)
        .setPackage(packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** \u6587\u4ef6\u5206\u4eab:ACTION_SEND + EXTRA_STREAM,\u53ea\u4ea4\u7ed9\u4e00\u4e2a\u5305;content URI \u5141\u8bb8\u5bf9\u65b9\u8bfb\u53d6\u3002 */
    fun ofFile(packageName: String, uri: Uri, mime: String, text: String?): Intent = Intent(Intent.ACTION_SEND)
        .setType(mime)
        .putExtra(Intent.EXTRA_STREAM, uri)
        .setPackage(packageName)
        .apply {
            if (!text.isNullOrBlank()) putExtra(Intent.EXTRA_TEXT, text)
            setClipData(ClipData.newRawUri(null, uri))
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

    /**
     * \u7cfb\u7edf\u63a5\u53e3\u7528\u4e0d\u4e86\u65f6 `am start` \u7684\u53c2\u6570(\u4e0d\u7ecf shell \u89e3\u91ca,\u6587\u5b57\u539f\u6837\u4f5c\u4e00\u4e2a\u53c2\u6570)\u3002[component] \u662f\u8fd9\u4e2a\u5305\u53ea\u6709\u4e00\u4e2a\u6536\u5206\u4eab\u7684\u9875\u9762\u65f6
     * \u5b83\u7684\u77ed\u540d,\u76f4\u63a5\u6307\u5b9a;\u6709\u51e0\u4e2a\u65f6\u53ea\u9650\u5b9a\u5305,\u7531\u7cfb\u7edf\u95ee\u7528\u54ea\u4e00\u4e2a\u3002
     */
    fun amArgs(displayId: Int, packageName: String, text: String, component: String?): List<String> =
        listOf("am", "start", "--display", "$displayId", "-a", Intent.ACTION_SEND, "-t", TYPE, "--es", Intent.EXTRA_TEXT, text) +
            (component?.let { listOf("-n", it) } ?: listOf("-p", packageName))

    /** \u6587\u4ef6\u5206\u4eab\u7684 `am start` \u53c2\u6570:EXTRA_STREAM \u7528 `--eu` \u4f20,\u5e76\u5141\u8bb8\u5bf9\u65b9\u8bfb\u8fd9\u4e2a content URI\u3002 */
    fun amArgsFile(displayId: Int, packageName: String, uri: Uri, mime: String, text: String?, component: String?): List<String> =
        listOf("am", "start", "--display", "$displayId", "-a", Intent.ACTION_SEND, "-t", mime,
            "--eu", Intent.EXTRA_STREAM, uri.toString(), "--grant-read-uri-permission") +
            (text?.takeIf { it.isNotBlank() }?.let { listOf("--es", Intent.EXTRA_TEXT, it) } ?: emptyList()) +
            (component?.let { listOf("-n", it) } ?: listOf("-p", packageName))
}
