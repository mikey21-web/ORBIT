package com.orbit.assistant.teach

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import com.orbit.assistant.task.ConfirmationNotifier

/**
 * \u6309\u7cfb\u7edf\u610f\u56fe\u8bc6\u522b\u684c\u9762\u548c\u9ed8\u8ba4\u6d4f\u89c8\u5668,\u4e0d\u8ba4\u54c1\u724c\u3001\u4e0d\u5199\u6b7b\u5305\u540d\u3002
 * \u4efb\u4f55\u4e00\u6b65\u67e5\u4e0d\u5230\u90fd\u8fd4\u56de\u7a7a\u96c6/\u56de\u9000\u5305\u540d:\u6298\u53e0\u56e0\u6b64 fail-open,\u4e0d\u8bef\u5220\u6b65\u9aa4\u3002
 */
internal object TeachApps {
    fun launchers(context: Context): Set<String> = runCatching {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        context.packageManager.queryIntentActivities(home, 0).map { it.activityInfo.packageName }.toSet()
    }.getOrDefault(emptySet())

    fun defaultBrowsers(context: Context): Set<String> = runCatching {
        val view = Intent(Intent.ACTION_VIEW).apply { data = Uri.parse("http://") }
        context.packageManager.queryIntentActivities(view, PackageManager.MATCH_DEFAULT_ONLY)
            .map { it.activityInfo.packageName }.toSet()
    }.getOrDefault(emptySet())

    fun label(context: Context, packageName: String): String =
        runCatching { ConfirmationNotifier.appLabel(context, packageName) }.getOrDefault(packageName)
}
