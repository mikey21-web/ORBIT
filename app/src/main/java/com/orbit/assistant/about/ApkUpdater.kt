package com.orbit.assistant.about

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Network
import android.net.Uri
import android.os.Environment
import androidx.core.content.FileProvider
import com.orbit.assistant.core.net.NetProxy
import okhttp3.OkHttpClient
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

enum class DownloadPhase { Idle, Downloading, Paused, Ready, Failed }

data class ApkDownloadState(
    val phase: DownloadPhase = DownloadPhase.Idle,
    val bytes: Long = 0,
    val total: Long = -1,
) {
    val percent: Int? get() = if (total > 0) ((bytes.toDouble() / total) * 100).toInt().coerceIn(0, 100) else null
}

/**
 * \u624b\u52a8\u76f4\u8fde\u4e0b\u8f7d\u4ea4\u7ed9\u7cfb\u7edf;\u4fdd\u5b58\u4efb\u52a1\u7f16\u53f7,\u8fdb\u7a0b\u91cd\u542f\u540e\u4ecd\u80fd\u67e5\u8be2\u3001\u53d6\u6d88\u6216\u5b89\u88c5\u3002\u65b9\u6cd5\u5728 IO \u7ebf\u7a0b\u8c03\u7528\u3002
 * \u6587\u4ef6\u653e\u5728\u672c\u5e94\u7528\u7684\u5916\u90e8\u4e13\u5c5e\u76ee\u5f55(\u522b\u7684 App \u8bfb\u5199\u4e0d\u5230),\u540c\u4e00\u65f6\u95f4\u53ea\u7559\u4e00\u4e2a;\u6362\u7248\u672c\u3001\u5220\u9664\u3001\u88c5\u597d\u540e\u90fd\u6e05\u6389\u3002
 * \u81ea\u52a8\u4e0b\u8f7d\u548c\u7ecf\u4ee3\u7406\u7684\u624b\u52a8\u4e0b\u8f7d\u7531 Orbit \u5728\u8fdb\u7a0b\u91cc\u6267\u884c,\u4ee5\u4fbf\u7ed1\u5b9a Wi-Fi \u6216\u4f7f\u7528\u5e94\u7528\u4ee3\u7406([ProxiedApkDownload])\u3002
 */
class ApkUpdater(
    private val context: Context,
    private val net: NetProxy = NetProxy.shared,
    /** \u5f53\u524d\u7684\u955c\u50cf\u8bbe\u7f6e;\u4e0b\u8f7d\u5f00\u59cb\u65f6\u53d6\u4e00\u6b21,\u4e0b\u8f7d\u9014\u4e2d\u6539\u5f00\u5173\u6216\u987a\u5e8f\u4e0d\u5f71\u54cd\u8fd9\u4e00\u6b21\u3002 */
    private val mirrorSettings: () -> MirrorSettings = { MirrorSettings.OFF },
) {
    private val manager = context.getSystemService(DownloadManager::class.java)
    private val prefs = context.getSharedPreferences("apk-update", Context.MODE_PRIVATE)
    private val directory: File get() = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
        ?: error("external files unavailable"), "updates")
    private val file: File? get() = prefs.getString("file", null)?.let { File(directory, it) }
    /** \u8fd9\u4e00\u4efd\u7531 Orbit \u81ea\u5df1\u4e0b\u8f7d\u3002 */
    private val viaApp: Boolean get() = prefs.getBoolean("viaApp", false)

    @Synchronized
    fun state(release: ReleaseInfo): ApkDownloadState =
        if (prefs.getString("url", null) != release.apkUrl) ApkDownloadState() else recorded()

    /** \u8bb0\u4e0b\u7684\u90a3\u4e2a\u4e0b\u8f7d\u4efb\u52a1\u73b0\u5728\u7684\u72b6\u6001;\u7cfb\u7edf\u91cc\u67e5\u4e0d\u5230\u8fd9\u4e2a\u4efb\u52a1\u7b97\u5931\u8d25\u3002 */
    private fun recorded(): ApkDownloadState {
        if (viaApp) return file?.let(proxied::state) ?: ApkDownloadState(DownloadPhase.Failed)
        val id = prefs.getLong("id", -1)
        manager.query(DownloadManager.Query().setFilterById(id))?.use { cursor ->
            if (cursor.moveToFirst()) {
                fun number(column: String) = cursor.getLong(cursor.getColumnIndexOrThrow(column))
                val phase = when (number(DownloadManager.COLUMN_STATUS).toInt()) {
                    DownloadManager.STATUS_PENDING, DownloadManager.STATUS_RUNNING -> DownloadPhase.Downloading
                    DownloadManager.STATUS_PAUSED -> DownloadPhase.Paused
                    DownloadManager.STATUS_SUCCESSFUL -> if (file?.isFile == true) DownloadPhase.Ready else DownloadPhase.Failed
                    else -> DownloadPhase.Failed
                }
                return ApkDownloadState(phase, number(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR), number(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
            }
        }
        return ApkDownloadState(DownloadPhase.Failed)
    }

    @Synchronized
    /** \u81ea\u52a8\u4e0b\u8f7d\u4f20\u5165\u5f53\u524d Wi-Fi\uff0c\u624b\u52a8\u4e0b\u8f7d\u6cbf\u7528\u7cfb\u7edf\u9ed8\u8ba4\u7f51\u7edc\u3002 */
    fun download(release: ReleaseInfo, wifi: Network? = null) {
        val official = requireNotNull(release.apkUrl)
        ApkIntegrity.requireOfficialUrl(official)
        val settings = mirrorSettings()
        val sources = UpdateMirrors.candidates(official, settings)
        sources.forEach { ApkIntegrity.requireTrustedDownloadUrl(it, official, settings.mirrors) }
        val proxy = net.proxyFor(Uri.parse(official).host.orEmpty())
        // \u4e0b\u8f7d\u7684\u300c\u8eab\u4efd\u300d\u59cb\u7ec8\u662f\u5b98\u65b9\u5730\u5740:\u955c\u50cf\u5f00\u5173\u6216\u987a\u5e8f\u53d8\u4e86,\u5df2\u7ecf\u4e0b\u597d\u7684\u540c\u4e00\u4efd\u5305\u4e0d\u7528\u91cd\u4e0b\u3002
        // \u300c\u6682\u505c\u300d\u4e0d\u7b97\u5728\u9014:\u7cfb\u7edf\u4e0b\u8f7d\u5668\u6709\u65f6\u4f1a\u5361\u5728\u6682\u505c\u4e0d\u81ea\u52a8\u6062\u590d,\u518d\u70b9\u4e0b\u8f7d\u5c31\u53d6\u6d88\u91cd\u4e0b,\u7ed9\u7528\u6237\u4e00\u4e2a\u624b\u52a8\u7eed\u4e0a\u7684\u53e3\u5b50\u3002
        if (prefs.getString("url", null) == official && state(release).phase in
            listOf(DownloadPhase.Downloading, DownloadPhase.Ready)) return
        cancel()
        val folder = directory
        check(folder.mkdirs() || folder.isDirectory)
        // \u8fdb\u7a0b\u88ab\u6740\u3001\u8bb0\u5f55\u4e22\u4e86\u65f6\u7559\u4e0b\u7684\u65e7\u6587\u4ef6\u4e5f\u4e00\u5e76\u6e05\u6389,\u76ee\u5f55\u91cc\u53ea\u7559\u8fd9\u4e00\u6b21\u7684\u3002
        folder.listFiles()?.forEach { it.delete() }
        // remove \u7684\u540e\u53f0\u6e05\u7406\u53ef\u80fd\u665a\u4e8e\u4e0b\u4e00\u6b21\u4e0b\u8f7d,\u4e0d\u80fd\u590d\u7528\u65e7\u4efb\u52a1\u7684\u6587\u4ef6\u540d\u3002
        val target = File(folder, "update-${UUID.randomUUID()}.apk")
        // \u955c\u50cf\u53ef\u80fd\u4e0d\u6b62\u4e00\u4e2a,\u8981\u5728\u4e00\u6b21\u4efb\u52a1\u91cc\u9010\u4e2a\u6362;\u7cfb\u7edf\u4e0b\u8f7d\u5668\u505a\u4e0d\u5230,\u6240\u4ee5\u5f00\u4e86\u955c\u50cf\u5c31\u7531 Orbit \u81ea\u5df1\u4e0b\u3002
        if (wifi != null || proxy != null || sources.size > 1) {
            check(prefs.edit().putBoolean("viaApp", true).putString("url", official).putString("file", target.name).commit()) { "could not save download" }
            proxied.start(sources, target, wifi) {
                verifyApk(it, release)
            }
            return
        }
        val url = official
        val request = DownloadManager.Request(Uri.parse(url))
            .setTitle("Orbit ${release.version}")
            .setMimeType("application/vnd.android.package-archive")
            // \u53ea\u5728\u4e0b\u8f7d\u4e2d\u663e\u793a\u901a\u77e5:\u5b8c\u6210\u540e\u7684\u901a\u77e5\u4e00\u70b9\u5c31\u4f1a\u7ed5\u8fc7\u4e0b\u9762\u7684\u6821\u9a8c\u76f4\u63a5\u6253\u5f00\u5b89\u88c5\u5305,\u6240\u4ee5\u4e0d\u7559\u3002
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
            .setDestinationUri(Uri.fromFile(target))
        val id = manager.enqueue(request)
        if (!prefs.edit().putLong("id", id).putString("url", url).putString("file", target.name).commit()) {
            manager.remove(id)
            error("could not save download")
        }
    }

    @Synchronized
    fun cancel() {
        if (viaApp) proxied.cancel()
        val id = prefs.getLong("id", -1)
        if (id != -1L) manager.remove(id)
        val target = file
        check(target == null || !target.exists() || target.delete())
        check(prefs.edit().clear().commit())
    }

    /** \u5df2\u7ecf\u88c5\u4e0a(\u6216\u88c5\u4e86\u66f4\u65b0\u7684\u7248\u672c)\u540e,\u4e0b\u597d\u7684\u5b89\u88c5\u5305\u6ca1\u7528\u4e86:\u542f\u52a8\u65f6\u6e05\u6389\u3002\u4e0b\u8f7d\u4e2d\u3001\u6682\u505c\u3001\u5931\u8d25\u7684\u7559\u7ed9\u5173\u4e8e\u9875\u5904\u7406\u3002 */
    @Synchronized
    fun dropInstalled() {
        val target = file ?: return
        if (recorded().phase != DownloadPhase.Ready) return
        val archive = archiveInfo(target, 0)
        if (archive != null && archive.longVersionCode > installedInfo(0).longVersionCode) return
        cancel()
    }

    /**
     * \u53ea\u63a5\u53d7\u672c\u5e94\u7528\u3001\u66f4\u9ad8\u7248\u672c\u3001\u540c\u4e00\u7b7e\u540d\u7684\u5b8c\u6574\u9644\u4ef6;\u6ca1\u901a\u8fc7\u5c31\u5220\u6389\u6587\u4ef6\u5e76\u629b [ApkRejected]\u3002
     * \u7cfb\u7edf\u5b89\u88c5\u5668\u4e4b\u540e\u8fd8\u4f1a\u518d\u9a8c\u7b7e\u540d\u5e76\u8981\u6c42\u7528\u6237\u786e\u8ba4\u3002
     */
    @Synchronized
    fun installIntent(release: ReleaseInfo): Intent {
        check(state(release).phase == DownloadPhase.Ready)
        ApkIntegrity.requireOfficialUrl(requireNotNull(release.apkUrl))
        val target = requireNotNull(file)
        try {
            verifyApk(target, release)
        } catch (e: ApkRejected) {
            cancel()
            throw e
        }
        val uri = if (viaApp) FileProvider.getUriForFile(context, "${context.packageName}.updatefiles", target)
            else manager.getUriForDownloadedFile(prefs.getLong("id", -1)) ?: error("missing APK")
        return Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    private fun verifyApk(target: File, release: ReleaseInfo) {
        ApkIntegrity.verify(target, release.apkSize, release.apkDigest)
        val archive = archiveInfo(target, SIGNING_FLAGS) ?: throw ApkRejected(ApkRejected.Reason.Corrupt)
        val installed = installedInfo(SIGNING_FLAGS)
        if (archive.packageName != context.packageName || archive.longVersionCode <= installed.longVersionCode) {
            throw ApkRejected(ApkRejected.Reason.NotNewer)
        }
        ApkIntegrity.requireReleaseVersion(archive.versionName, release.version)
        ApkIntegrity.requireSameSigner(installed.signers(), archive.signers(), archive.signerHistory())
    }

    @Suppress("DEPRECATION")
    private fun archiveInfo(target: File, flags: Int): PackageInfo? =
        context.packageManager.getPackageArchiveInfo(target.path, flags)

    @Suppress("DEPRECATION")
    private fun installedInfo(flags: Int): PackageInfo = context.packageManager.getPackageInfo(context.packageName, flags)

    /** \u5f53\u524d\u7b7e\u540d\u8bc1\u4e66;\u4e2a\u522b\u7cfb\u7edf\u8bfb\u5b89\u88c5\u5305\u65f6\u4e0d\u7ed9 signingInfo,\u9000\u56de\u65e7\u5b57\u6bb5 signatures\u3002 */
    @Suppress("DEPRECATION")
    private fun PackageInfo.signers(): Set<String> =
        (signingInfo?.apkContentsSigners ?: signatures).orEmpty().map { ApkIntegrity.sha256(it.toByteArray()) }.toSet()

    /** \u8f6e\u6362\u8fc7\u7b7e\u540d\u7684\u5305\u5e26\u7740\u5386\u53f2\u8bc1\u4e66;\u591a\u4e2a\u7b7e\u540d\u8005\u65f6\u6ca1\u6709\u5386\u53f2\u3002 */
    private fun PackageInfo.signerHistory(): Set<String> {
        val info = signingInfo ?: return emptySet()
        if (info.hasMultipleSigners()) return emptySet()
        return info.signingCertificateHistory.orEmpty().map { ApkIntegrity.sha256(it.toByteArray()) }.toSet()
    }

    private companion object {
        /** \u8fdb\u7a0b\u5185\u53ea\u4e0b\u8f7d\u4e00\u4efd\u66f4\u65b0\u3002 */
        val proxied by lazy {
            ProxiedApkDownload(NetProxy.shared.client(OkHttpClient.Builder().readTimeout(60, TimeUnit.SECONDS)))
        }

        @Suppress("DEPRECATION")
        const val SIGNING_FLAGS = PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES
    }
}
