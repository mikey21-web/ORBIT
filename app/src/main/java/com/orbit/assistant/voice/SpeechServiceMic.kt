package com.orbit.assistant.voice

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.provider.Settings

/** \u4e00\u4e2a\u8bc6\u522b\u670d\u52a1\u6240\u5728\u7684\u5e94\u7528\u6709\u6ca1\u6709\u5f55\u97f3\u6743\u9650\u3002\u5b83\u548c Orbit \u662f\u4e24\u4e2a\u5e94\u7528,\u5404\u6709\u5404\u7684\u6743\u9650\u3002 */
enum class ServiceMic {
    /** \u7533\u8bf7\u4e86,\u4e5f\u7ed9\u4e86\u3002 */
    Granted,
    /** \u7533\u8bf7\u4e86,\u6ca1\u7ed9:\u5b83\u5f55\u4e0d\u4e86\u97f3\u3002 */
    Missing,
    /** \u6ca1\u7533\u8bf7\u5f55\u97f3\u6743\u9650(\u53ef\u80fd\u9760\u522b\u7684\u529e\u6cd5\u62ff\u97f3\u9891):\u4e0d\u4e0b\u7ed3\u8bba\u3002 */
    NotRequested,
    /** \u67e5\u4e0d\u5230(\u8fd9\u4e2a\u5e94\u7528\u770b\u4e0d\u89c1\u3001\u67e5\u8be2\u51fa\u9519)\u3002 */
    Unknown,
}

/** \u7f3a\u5f55\u97f3\u6743\u9650\u7684\u90a3\u4e2a\u8bc6\u522b\u670d\u52a1:[packageName] \u7ed9\u300c\u53bb\u8bbe\u7f6e\u300d\u7528,[label] \u662f\u7cfb\u7edf\u91cc\u5b83\u7684\u540d\u5b57,\u7ed9\u4eba\u770b\u3002 */
data class SpeechServiceTarget(val packageName: String, val label: String)

/**
 * \u8bc6\u522b\u670d\u52a1\u8bf4\u300c\u6ca1\u6709\u6743\u9650\u300d\u65f6,\u5206\u6e05\u7f3a\u6743\u9650\u7684\u662f\u8c01\u3002Orbit \u7684\u5f55\u97f3\u6743\u9650\u7ed9\u4e86,\u8bc6\u522b\u670d\u52a1(\u53e6\u4e00\u4e2a\u5e94\u7528)\u81ea\u5df1\u7684\u6ca1\u7ed9,\u5b83\u7167\u6837\u5f55\u4e0d\u4e86\u97f3——
 * \u8fd9\u65f6\u8ba9\u7528\u6237\u53bb Orbit \u7684\u6743\u9650\u9875\u662f\u6307\u9519\u4e86\u5730\u65b9\u3002
 *
 * \u53ea\u5728\u4e09\u6837\u90fd\u786e\u5b9a\u65f6\u624d\u8bf4\u662f\u8bc6\u522b\u670d\u52a1\u7f3a\u6743\u9650:Orbit \u81ea\u5df1\u6709\u5f55\u97f3\u6743\u9650;\u8fd9\u6b21\u7528\u7684\u662f\u54ea\u4e2a\u670d\u52a1\u8ba4\u5f97\u51fa\u6765;\u90a3\u4e2a\u5e94\u7528\u7533\u8bf7\u4e86\u5f55\u97f3\u6743\u9650\u5374\u6ca1\u62ff\u5230\u3002
 * \u6709\u4e00\u6837\u4e0d\u786e\u5b9a\u5c31\u4e0d\u4e0b\u8fd9\u4e2a\u7ed3\u8bba,\u7167\u539f\u6765\u7684\u8bf4\u6cd5\u3002\u53ea\u67e5\u8be2,\u4e0d\u66ff\u522b\u7684\u5e94\u7528\u7533\u8bf7\u6216\u6388\u4e88\u6743\u9650\u3002
 */
object SpeechServiceMic {
    /** \u7cfb\u7edf\u8bbe\u7f6e\u91cc\u300c\u9ed8\u8ba4\u7684\u8bc6\u522b\u670d\u52a1\u300d\u7684\u952e:\u6ca1\u6709\u516c\u5f00\u7684\u5e38\u91cf,\u7cfb\u7edf\u5141\u8bb8\u5e94\u7528\u8bfb\u5b83\u3002 */
    private const val DEFAULT_SERVICE = "voice_recognition_service"
    private const val LABEL_MAX = 40

    /** \u4ece\u4e00\u4e2a\u5e94\u7528\u7533\u8bf7\u7684\u6743\u9650\u548c\u5404\u81ea\u7684\u6807\u8bb0\u91cc\u8bfb\u51fa\u5f55\u97f3\u6743\u9650\u7684\u60c5\u51b5\u3002 */
    fun of(requested: Array<String>?, flags: IntArray?): ServiceMic {
        val i = requested?.indexOf(Manifest.permission.RECORD_AUDIO) ?: -1
        if (i < 0) return ServiceMic.NotRequested
        val flag = flags?.getOrNull(i) ?: return ServiceMic.Unknown
        return if (flag and PackageInfo.REQUESTED_PERMISSION_GRANTED != 0) ServiceMic.Granted else ServiceMic.Missing
    }

    /**
     * \u8fd9\u6b21\u8bc6\u522b\u7528\u7684\u662f\u54ea\u4e2a\u5e94\u7528\u7684\u670d\u52a1\u3002\u70b9\u540d\u7684\u5c31\u662f\u5b83([namedPackage]);\u6ca1\u70b9\u540d\u7684\u662f\u7cfb\u7edf\u8bbe\u7684\u9ed8\u8ba4\u8bc6\u522b\u670d\u52a1([defaultPackage],
     * \u6ca1\u8bbe\u3001\u8bfb\u4e0d\u51fa\u6765\u4e3a null);\u672c\u673a\u8bc6\u522b([onDevice])\u7528\u7684\u662f\u7cfb\u7edf\u5185\u90e8\u6307\u5b9a\u7684\u670d\u52a1,\u4ece\u5916\u9762\u770b\u4e0d\u51fa\u662f\u54ea\u4e2a\u3002\u8ba4\u4e0d\u51fa\u6765\u4e3a null,\u4e0d\u62ff\u767b\u8bb0\u7684\u7b2c\u4e00\u4e2a\u53bb\u731c\u3002
     */
    fun used(namedPackage: String?, onDevice: Boolean, defaultPackage: () -> String?): String? =
        if (onDevice) null else namedPackage ?: defaultPackage()

    /** \u8ba4\u5b9a\u662f\u8bc6\u522b\u670d\u52a1\u7f3a\u5f55\u97f3\u6743\u9650\u65f6\u7ed9\u51fa\u5b83;\u6709\u4e00\u6837\u4e0d\u786e\u5b9a\u4e3a null(\u89c1\u7c7b\u6ce8\u91ca)\u3002 */
    fun missing(selfGranted: Boolean, servicePackage: String?, state: (String) -> ServiceMic, label: (String) -> String): SpeechServiceTarget? {
        if (!selfGranted || servicePackage.isNullOrBlank()) return null
        if (state(servicePackage) != ServiceMic.Missing) return null
        return SpeechServiceTarget(servicePackage, label(servicePackage))
    }

    /** [missing] \u63a5\u4e0a\u7cfb\u7edf:[namedPackage]\u3001[onDevice] \u662f\u8fd9\u4e00\u6b21\u8bc6\u522b\u5b9e\u9645\u7528\u7684\u5165\u53e3\u3002 */
    fun missing(context: Context, namedPackage: String?, onDevice: Boolean): SpeechServiceTarget? = missing(
        selfGranted = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED,
        servicePackage = used(namedPackage, onDevice) { defaultService(context)?.packageName },
        state = { state(context, it) },
        label = { label(context, it) },
    )

    /** \u7cfb\u7edf\u8bbe\u7684\u9ed8\u8ba4\u8bc6\u522b\u670d\u52a1;\u6ca1\u8bbe\u3001\u8bfb\u4e0d\u51fa\u6765\u4e3a null\u3002 */
    fun defaultService(context: Context): ComponentName? = try {
        Settings.Secure.getString(context.contentResolver, DEFAULT_SERVICE)?.takeIf { it.isNotBlank() }?.let(ComponentName::unflattenFromString)
    } catch (_: Exception) {
        null
    }

    fun state(context: Context, packageName: String): ServiceMic = try {
        val info = context.packageManager.getPackageInfo(packageName, PackageManager.GET_PERMISSIONS)
        of(info.requestedPermissions, info.requestedPermissionsFlags)
    } catch (_: Exception) {
        ServiceMic.Unknown
    }

    /** \u7cfb\u7edf\u91cc\u8fd9\u4e2a\u5e94\u7528\u7684\u540d\u5b57(\u522b\u7684\u5e94\u7528\u81ea\u5df1\u8d77\u7684,\u53ea\u5f53\u666e\u901a\u6587\u5b57\u663e\u793a,\u622a\u77ed);\u53d6\u4e0d\u5230\u7528\u5305\u540d\u3002 */
    fun label(context: Context, packageName: String): String = try {
        val pm = context.packageManager
        clean(pm.getApplicationInfo(packageName, 0).loadLabel(pm).toString()).ifEmpty { packageName }
    } catch (_: Exception) {
        packageName
    }

    internal fun clean(label: String): String = label.replace(Regex("\\s+"), " ").trim().take(LABEL_MAX)
}
