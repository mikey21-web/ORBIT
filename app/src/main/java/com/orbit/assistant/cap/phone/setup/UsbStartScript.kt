package com.orbit.assistant.cap.phone.setup

import android.content.Context
import android.content.pm.PackageManager
import android.os.Process
import android.util.Log
import com.orbit.assistant.cap.phone.shell.HelperHub
import com.orbit.assistant.core.device.shell.HelperHandoff
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

/**
 * \u300c\u7528\u7535\u8111\u542f\u52a8\u300d\u7684\u811a\u672c:\u7535\u8111\u7ecf USB \u8c03\u8bd5\u8dd1 `adb shell sh <\u5916\u90e8\u6587\u4ef6\u76ee\u5f55>/usb-start.sh`,\u8d77\u7684\u662f\u548c\u65e0\u7ebf\u8c03\u8bd5\u540c\u4e00\u4e2a\u52a9\u624b,
 * \u4ea4\u63a5\u4e5f\u8d70\u540c\u4e00\u4e2a [HelperHub.offer](\u540c\u6837\u6838\u5bf9 shell \u8eab\u4efd\u3001\u53e3\u4ee4\u3001\u7b7e\u540d)\u3002
 * \u52a9\u624b\u4e0d\u5728\u65f6\u5199\u5e26\u4e00\u6b21\u6027\u53e3\u4ee4\u7684\u811a\u672c;\u52a9\u624b\u8fde\u7740\u65f6\u6362\u6210\u4e0d\u5e26\u53e3\u4ee4\u7684\u8bf4\u660e,\u78c1\u76d8\u4e0a\u4e0d\u7559\u80fd\u7528\u7684\u53e3\u4ee4\u3002
 * \u5916\u90e8\u6587\u4ef6\u76ee\u5f55 App \u81ea\u5df1\u5199\u4e0d\u7528\u6743\u9650,shell \u4e5f\u8bfb\u5f97\u5230;\u522b\u7684 App \u8bfb\u4e0d\u5230\u3002
 */
class UsbStartScript(context: Context, private val hub: HelperHub) {
    private val app = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var started = false

    /** \u811a\u672c\u5728\u624b\u673a\u4e0a\u7684\u4f4d\u7f6e;\u5916\u90e8\u5b58\u50a8\u6682\u65f6\u4e0d\u53ef\u7528\u65f6\u4e3a null\u3002 */
    private fun file(): File? = app.getExternalFilesDir(null)?.let { File(it, HelperHandoff.USB_SCRIPT) }

    /** \u7535\u8111\u4e0a\u8981\u8dd1\u7684\u90a3\u6761\u547d\u4ee4(\u5f15\u5bfc\u9875\u663e\u793a\u3001\u590d\u5236\u7684\u5c31\u662f\u5b83)\u3002 */
    fun command(): String =
        HelperHandoff.usbCommand(file()?.absolutePath ?: "/storage/emulated/0/Android/data/${app.packageName}/files/${HelperHandoff.USB_SCRIPT}")

    /** App \u542f\u52a8\u65f6\u8c03:\u8ddf\u7740\u52a9\u624b\u5728\u4e0d\u5728\u3001\u53e3\u4ee4\u6709\u6ca1\u6709\u88ab\u4f5c\u5e9f(\u89e3\u9664\u914d\u5bf9)\u91cd\u5199\u811a\u672c\u3002 */
    @Synchronized
    fun start() {
        if (started) return
        started = true
        scope.launch { HelperHandoff.usbScriptWrites(hub.shell, hub.nonceResets).collect { write(connected = it) } }
    }

    /** \u6709\u4eba\u8981\u7528\u52a9\u624b\u5374\u6ca1\u6709\u3001\u6253\u5f00\u5f15\u5bfc\u9875\u65f6\u8c03:\u518d\u5199\u4e00\u904d(\u53e3\u4ee4\u8fd8\u65b0\u5c31\u6cbf\u7528,\u89c1 [HelperHub.usbNonce])\u3002 */
    fun refresh() {
        scope.launch { write(connected = hub.shell.value != null) }
    }

    @Synchronized
    private fun write(connected: Boolean) {
        val f = file() ?: return
        val text = runCatching {
            HelperHandoff.usbFile(
                connected, app.applicationInfo.sourceDir, app.packageName, Process.myUid(), { ownCertPin(app) }, hub::usbNonce, f.absolutePath,
            )
        }.getOrElse {
            Log.w(TAG, "cannot build ${f.name}", it)
            return
        }
        // \u5148\u5199\u4e34\u65f6\u6587\u4ef6\u518d\u6539\u540d:\u7535\u8111\u90a3\u8fb9\u6b63\u5728\u8bfb\u65f6\u4e0d\u4f1a\u8bfb\u5230\u534a\u622a
        runCatching {
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.writeText(text)
            if (!tmp.renameTo(f)) {
                f.delete()
                check(tmp.renameTo(f)) { "rename failed" }
            }
        }.onFailure { Log.w(TAG, "cannot write ${f.name}", it) }
    }

    private companion object {
        const val TAG = "OrbitUsbStart"
    }
}

/** Orbit \u7b7e\u540d\u8bc1\u4e66\u7684\u6307\u7eb9:\u52a9\u624b\u6bcf\u6b21\u4ea4\u63a5\u524d\u90fd\u62ff\u5b83\u6838\u5bf9 Orbit(\u4e24\u79cd\u542f\u52a8\u65b9\u5f0f\u5171\u7528),\u53d6\u81ea\u672c App \u81ea\u5df1\u7684\u5b89\u88c5\u4fe1\u606f\u3002 */
internal fun ownCertPin(context: Context): String {
    val signers = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        .signingInfo?.apkContentsSigners?.map { it.toByteArray() }
    return HelperHandoff.certPin(signers) ?: error("cannot read own signing certificate")
}
