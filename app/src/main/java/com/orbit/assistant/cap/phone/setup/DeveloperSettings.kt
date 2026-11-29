package com.orbit.assistant.cap.phone.setup

import android.content.ContentResolver
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings

/**
 * \u5f15\u5bfc\u8981\u770b\u7684\u7cfb\u7edf\u5f00\u5173,\u4ee5\u53ca\u8df3\u5230\u5bf9\u5e94\u8bbe\u7f6e\u9875\u7684 Intent\u3002
 * \u300cUSB \u8c03\u8bd5\u300d\u300c\u65e0\u7ebf\u8c03\u8bd5\u300d\u6ca1\u6709\u516c\u5f00\u7684\u8df3\u8f6c\u5165\u53e3:\u8fdb\u5f00\u53d1\u8005\u9009\u9879,\u5e76\u6309\u539f\u7248\u8bbe\u7f6e\u7684\u505a\u6cd5\u9ad8\u4eae\u90a3\u4e00\u884c;\u4e0d\u8ba4\u8fd9\u4e2a\u53c2\u6570\u7684\u624b\u673a\u5c31\u505c\u5728\u5f00\u53d1\u8005\u9009\u9879\u9876\u90e8\u3002
 */
object DeveloperSettings {
    /** \u539f\u7248\u7684\u5168\u5c40\u8bbe\u7f6e\u9879;\u672a\u516c\u5f00\u5e38\u91cf,\u6309\u540d\u5b57\u8bfb\u3002 */
    const val ADB_WIFI_ENABLED = "adb_wifi_enabled"
    /** \u539f\u7248\u5f00\u53d1\u8005\u9009\u9879\u91cc\u300c\u65e0\u7ebf\u8c03\u8bd5\u300d\u4e00\u884c\u7684 key,\u7528\u6765\u9ad8\u4eae\u3002 */
    private const val WIRELESS_DEBUGGING_KEY = "toggle_adb_wireless"
    /** \u539f\u7248\u5f00\u53d1\u8005\u9009\u9879\u91cc\u300cUSB \u8c03\u8bd5\u300d\u4e00\u884c\u7684 key\u3002 */
    private const val USB_DEBUGGING_KEY = "enable_adb"
    private const val EXTRA_FRAGMENT_ARG_KEY = ":settings:fragment_args_key"
    private const val EXTRA_SHOW_FRAGMENT_ARGS = ":settings:show_fragment_args"

    val developerOptionsUri: Uri = Settings.Global.getUriFor(Settings.Global.DEVELOPMENT_SETTINGS_ENABLED)
    val wirelessDebuggingUri: Uri = Settings.Global.getUriFor(ADB_WIFI_ENABLED)
    val usbDebuggingUri: Uri = Settings.Global.getUriFor(Settings.Global.ADB_ENABLED)

    fun developerOptions(cr: ContentResolver): Boolean =
        Settings.Global.getInt(cr, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1

    /** \u6ca1\u5199\u8fc7\u8fd9\u4e00\u9879(\u4ece\u6ca1\u5f00\u8fc7)\u6309\u5173\u7740\u7b97;\u8bfb\u4e0d\u51c6\u7684\u624b\u673a\u7531\u5f15\u5bfc\u9875\u7684\u300c\u6211\u5df2\u7ecf\u6253\u5f00\u4e86\u300d\u515c\u5e95\u3002 */
    fun wirelessDebugging(cr: ContentResolver): Boolean = Settings.Global.getInt(cr, ADB_WIFI_ENABLED, 0) == 1

    /**
     * \u7cfb\u7edf\u91cc\u6ca1\u6709\u65e0\u7ebf\u8c03\u8bd5\u8fd9\u4e00\u9879\u3002\u539f\u7248(\u5b89\u5353 11 \u8d77)\u5f00\u673a\u65f6\u603b\u4f1a\u628a\u8fd9\u9879\u8bbe\u7f6e\u6309\u5f53\u524d\u72b6\u6001\u5199\u6210 0 \u6216 1,\u6240\u4ee5\u5f00\u7740\u5173\u7740\u90fd\u8bfb\u5f97\u5230;
     * \u4e00\u76f4\u6ca1\u6709\u8fd9\u4e00\u9879,\u8bf4\u660e\u7cfb\u7edf\u6ca1\u5e26\u65e0\u7ebf\u8c03\u8bd5\u3002\u8bfb\u7684\u65f6\u5019\u51fa\u9519(\u7cfb\u7edf\u4e0d\u8ba9\u8bfb)\u4e0d\u4e0b\u7ed3\u8bba,\u6309\u6709\u7b97\u3002
     */
    fun wirelessDebuggingMissing(cr: ContentResolver): Boolean =
        runCatching { Settings.Global.getString(cr, ADB_WIFI_ENABLED) == null }.getOrDefault(false)

    /**
     * \u7cfb\u7edf\u91cc\u6253\u4e0d\u5f00\u300c\u5f00\u53d1\u8005\u9009\u9879\u300d\u9875:\u8df3\u8fc7\u53bb\u7684 Intent \u6ca1\u6709\u9875\u9762\u63a5(\u6709\u7684\u8fd0\u884c\u73af\u5883\u4e0d\u5e26\u5b89\u5353\u7684\u7cfb\u7edf\u8bbe\u7f6e)\u3002
     * \u95ee\u4e0d\u5230(\u7cfb\u7edf\u4e0d\u8ba9\u95ee)\u4e0d\u4e0b\u7ed3\u8bba,\u6309\u6709\u7b97\u3002
     */
    fun developerOptionsPageMissing(pm: PackageManager): Boolean =
        runCatching { pm.resolveActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS), 0) == null }.getOrDefault(false)

    /**
     * \u628a\u65e0\u7ebf\u8c03\u8bd5\u5f00\u5173\u5199\u6210\u6253\u5f00(\u8981\u6709\u4fee\u6539\u7cfb\u7edf\u8bbe\u7f6e\u7684\u6388\u6743)\u3002\u5199\u5165\u88ab\u62d2(\u629b\u5f02\u5e38\u6216\u8fd4\u56de false)\u8fd4\u56de false;
     * \u5199\u8fdb\u53bb\u4e4b\u540e\u7cfb\u7edf\u8fd8\u53ef\u80fd\u9a6c\u4e0a\u62e8\u56de\u53bb(\u89c1 [com.orbit.assistant.core.device.shell.WirelessDebuggingAutoOn]),\u7531\u8c03\u7528\u65b9\u518d\u8bfb\u3002
     */
    fun turnOnWirelessDebugging(cr: ContentResolver): Boolean =
        runCatching { Settings.Global.putInt(cr, ADB_WIFI_ENABLED, 1) }.getOrDefault(false)

    /**
     * \u628a\u65e0\u7ebf\u8c03\u8bd5\u5f00\u5173\u5199\u6210\u5173\u95ed(\u8981\u6709\u4fee\u6539\u7cfb\u7edf\u8bbe\u7f6e\u7684\u6388\u6743,\u548c\u6253\u5f00\u540c\u4e00\u6761\u8def)\u3002
     * \u53ea\u5173\u5f00\u5173,\u4e0d\u89e3\u9664\u914d\u5bf9:\u914d\u5bf9\u94a5\u5319\u3001\u7aef\u53e3\u7f13\u5b58\u548c\u7cfb\u7edf\u91cc\u7684\u6388\u6743\u8bb0\u5f55\u90fd\u7559\u7740,
     * \u518d\u6253\u5f00\u65f6\u76f4\u63a5\u7528\u5df2\u914d\u5bf9\u7684\u8fde\u63a5\u91cd\u8fde,\u4e0d\u7528\u91cd\u65b0\u914d\u5bf9\u3002\u5199\u5165\u88ab\u62d2\u8fd4\u56de false\u3002
     */
    fun turnOffWirelessDebugging(cr: ContentResolver): Boolean =
        runCatching { Settings.Global.putInt(cr, ADB_WIFI_ENABLED, 0) }.getOrDefault(false)

    fun usbDebugging(cr: ContentResolver): Boolean = Settings.Global.getInt(cr, Settings.Global.ADB_ENABLED, 0) == 1

    /** \u300c\u5173\u4e8e\u624b\u673a\u300d,\u7248\u672c\u53f7\u5728\u8fd9\u91cc(\u6709\u7684\u624b\u673a\u5728\u5b83\u4e0b\u9762\u7684\u300c\u8f6f\u4ef6\u4fe1\u606f\u300d\u91cc)\u3002 */
    fun aboutPhone(): List<Intent> = listOf(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS), Intent(Settings.ACTION_SETTINGS))

    fun developerOptionsPage(): List<Intent> = listOf(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS), Intent(Settings.ACTION_SETTINGS))

    fun usbDebuggingPage(): List<Intent> = highlighted(USB_DEBUGGING_KEY)

    fun wirelessDebuggingPage(): List<Intent> = highlighted(WIRELESS_DEBUGGING_KEY)

    private fun highlighted(key: String): List<Intent> {
        val highlight = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
            .putExtra(EXTRA_FRAGMENT_ARG_KEY, key)
            .putExtra(EXTRA_SHOW_FRAGMENT_ARGS, Bundle().apply { putString(EXTRA_FRAGMENT_ARG_KEY, key) })
        return listOf(highlight) + developerOptionsPage()
    }

    fun wifiPage(): List<Intent> = listOf(Intent(Settings.ACTION_WIFI_SETTINGS), Intent(Settings.ACTION_SETTINGS))
}
