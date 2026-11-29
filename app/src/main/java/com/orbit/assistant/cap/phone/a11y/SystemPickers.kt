package com.orbit.assistant.cap.phone.a11y

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.MediaStore
import android.provider.Settings

/**
 * \u76ee\u6807 App \u8c03\u8d77\u7684\u7cfb\u7edf\u754c\u9762\u6240\u5728\u7684\u5305(\u6743\u9650\u6846\u3001\u9009\u62e9\u5668\u3001\u6587\u4ef6\u548c\u7167\u7247\u9009\u62e9\u5668):\u51fa\u73b0\u5728\u524d\u53f0\u4e0d\u7b97\u88ab\u5207\u8d70\u3002
 * \u6309\u6807\u51c6 Intent \u89e3\u6790\u5f97\u5230,\u4e0d\u5199\u6b7b\u5305\u540d\u3002
 */
internal object SystemPickers {
    /** \u7cfb\u7edf\u81ea\u5e26\u7684\u9009\u62e9\u5668(ResolverActivity \u7b49)\u6240\u5728\u7684\u5305\u3002 */
    const val SYSTEM_PACKAGE = "android"
    private const val ACTION_REQUEST_PERMISSIONS = "android.content.pm.action.REQUEST_PERMISSIONS"

    fun intents(): List<Intent> = buildList {
        add(Intent(ACTION_REQUEST_PERMISSIONS))
        add(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain"), null))
        add(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Intent(MediaStore.ACTION_PICK_IMAGES))
    }

    fun settingsPackage(pm: PackageManager): String? =
        runCatching { pm.resolveActivity(Intent(Settings.ACTION_SETTINGS), 0)?.activityInfo?.packageName }.getOrNull()

    fun resolve(pm: PackageManager): Set<String> =
        intents().mapNotNull { runCatching { pm.resolveActivity(it, 0)?.activityInfo?.packageName }.getOrNull() }.toSet() + SYSTEM_PACKAGE
}
