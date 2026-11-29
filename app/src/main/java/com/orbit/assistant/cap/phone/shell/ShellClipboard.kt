package com.orbit.assistant.cap.phone.shell

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Process
import java.lang.reflect.Method

/**
 * shell \u8fdb\u7a0b\u76f4\u63a5\u8bbf\u95ee\u7cfb\u7edf\u526a\u8d34\u677f\u3002\u6709\u7684\u7cfb\u7edf\u91cc ClipboardManager \u8bfb\u526a\u8d34\u677f\u524d\u4f1a\u5148\u8bfb Settings,
 * \u4f46 app_process \u6ca1\u6709\u666e\u901a App \u7684\u8fdb\u7a0b\u767b\u8bb0,\u4e0d\u80fd\u7ecf ActivityThread \u83b7\u53d6 ContentProvider\u3002
 * Binder \u4ecd\u6309\u5305\u540d\u3001uid\u3001\u7528\u6237\u548c\u8bbe\u5907\u68c0\u67e5\u6743\u9650;\u8fd9\u91cc\u53ea\u907f\u5f00 Java \u5305\u88c5\u5c42\u989d\u5916\u7684 Settings \u67e5\u8be2\u3002
 * \u8ba4\u4e0d\u51fa\u7684\u63a5\u53e3(\u4f8b\u5982\u66f4\u65e9\u7248\u672c\u7684\u7b7e\u540d)\u9000\u56de ClipboardManager,\u884c\u4e3a\u4e0e\u4ee5\u524d\u4e00\u6837\u3002
 */
@SuppressLint("PrivateApi")
internal class ShellClipboard(private val context: Context) {
    private val manager: ClipboardManager by lazy {
        ClipboardManager::class.java.getDeclaredConstructor(Context::class.java, Handler::class.java)
            .apply { isAccessible = true }.newInstance(context, Handler(Looper.getMainLooper() ?: Looper.myLooper()!!))
    }
    private val service: Any? by lazy {
        runCatching {
            val binder = Class.forName("android.os.ServiceManager")
                .getMethod("getService", String::class.java).invoke(null, "clipboard") as IBinder
            Class.forName("android.content.IClipboard\$Stub")
                .getMethod("asInterface", IBinder::class.java).invoke(null, binder)
        }.getOrNull()
    }
    private val getClip by lazy { method("getPrimaryClip") }
    private val getDescription by lazy { method("getPrimaryClipDescription") }
    private val hasClip by lazy { method("hasPrimaryClip") }
    private val callerLabel by lazy {
        runCatching {
            val pm = context.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(ShellContext.SHELL_PACKAGE, 0)).toString()
        }.getOrDefault(ShellContext.SHELL_PACKAGE)
    }

    val primaryClip: ClipData?
        get() = getClip.let { if (it == null) manager.primaryClip else call(it) as ClipData? }
    val primaryClipDescription: ClipDescription?
        get() = getDescription.let { if (it == null) manager.primaryClipDescription else call(it) as ClipDescription? }
    fun hasPrimaryClip(): Boolean = hasClip.let { if (it == null) manager.hasPrimaryClip() else call(it) as Boolean }
    // \u5199\u5165\u4ecd\u8d70\u6846\u67b6\u539f\u6765\u7684 ClipData \u51c6\u5907\u548c\u6e05\u7a7a\u6d41\u7a0b,\u53ea\u66ff\u6362\u6709\u989d\u5916 Settings \u67e5\u8be2\u7684\u8bfb\u53d6\u8def\u5f84\u3002
    fun setPrimaryClip(clip: ClipData) = manager.setPrimaryClip(clip)
    fun clearPrimaryClip() = manager.clearPrimaryClip()

    /** \u6309\u80fd\u529b\u627e\u63a5\u53e3:\u5148\u8ba4\u539f\u7248\u7b7e\u540d,\u518d\u8ba4\u5df2\u77e5\u7684\u6269\u5c55\u7b7e\u540d;\u90fd\u4e0d\u662f\u5c31\u8fd4\u56de null,\u7531\u8c03\u7528\u65b9\u9000\u56de ClipboardManager\u3002 */
    private fun method(name: String): Method? {
        if (service == null) return null
        val type = runCatching { Class.forName("android.content.IClipboard") }.getOrNull() ?: return null
        val s = String::class.java
        val i = Int::class.javaPrimitiveType!!
        val candidates = listOf(
            // Android 14+:\u5305\u540d\u3001attributionTag\u3001userId\u3001deviceId
            arrayOf(s, s, i, i),
            // Android 12–13:\u5305\u540d\u3001attributionTag\u3001userId
            arrayOf(s, s, i),
            // \u6709\u7684\u7cfb\u7edf\u628a\u8bfb\u53d6\u6269\u6210:\u5305\u540d\u3001\u5e94\u7528\u540d\u3001\u9690\u79c1\u6808\u3001attributionTag\u3001userId\u3001deviceId\u3001\u662f\u5426\u7528\u6237\u64cd\u4f5c
            arrayOf(s, s, s, s, i, i, Boolean::class.javaPrimitiveType!!),
        )
        return candidates.firstNotNullOfOrNull { runCatching { type.getMethod(name, *it) }.getOrNull() }
    }

    private fun call(method: Method): Any? {
        val userId = Process.myUid() / 100_000
        val args: Array<Any?> = when (method.parameterTypes.size) {
            // \u540e\u53f0\u4fdd\u5b58/\u8fd8\u539f\u4e0d\u662f\u7528\u6237\u70b9\u300c\u7c98\u8d34\u300d,\u4e0d\u4f2a\u9020\u7528\u6237\u64cd\u4f5c;\u9690\u79c1\u6808\u4e0e\u6846\u67b6\u9ed8\u8ba4\u503c\u4e00\u6837\u4e3a\u7a7a\u3002
            7 -> arrayOf(ShellContext.SHELL_PACKAGE, callerLabel, "", null, userId, 0, false)
            // ShellContext \u662f\u9ed8\u8ba4\u8bbe\u5907\u7684\u7cfb\u7edf\u4e0a\u4e0b\u6587,\u4e0e\u539f ClipboardManager \u4f7f\u7528\u7684\u8bbe\u5907\u4e00\u81f4\u3002
            4 -> arrayOf(ShellContext.SHELL_PACKAGE, null, userId, 0)
            else -> arrayOf(ShellContext.SHELL_PACKAGE, null, userId)
        }
        return method.invoke(service, *args)
    }
}
