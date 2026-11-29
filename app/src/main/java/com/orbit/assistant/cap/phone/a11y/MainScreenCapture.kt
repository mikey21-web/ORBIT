package com.orbit.assistant.cap.phone.a11y

import android.graphics.Bitmap
import android.util.Log
import android.view.Display
import android.view.accessibility.AccessibilityWindowInfo
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import com.orbit.assistant.core.screen.uistate.normalize
import com.orbit.assistant.core.screen.user.CapturedScreen
import com.orbit.assistant.core.screen.user.UserScreen
import com.orbit.assistant.core.screen.user.UserScreenText
import com.orbit.assistant.media.BitmapImageOps
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream

/**
 * \u622a\u4e0b\u7528\u6237\u6b64\u523b\u5728\u4e3b\u5c4f\u4e0a\u770b\u7740\u7684\u90a3\u4e00\u5c4f,\u8fde\u540c\u524d\u53f0 App \u548c\u5c4f\u4e0a\u7684\u5b57(\u89c1 [UserScreenText]:\u5148\u8bfb\u65e0\u969c\u788d\u6811,\u4e0d\u591f\u7528\u65f6\u8ba4\u753b\u9762\u4e0a\u7684\u5b57)\u3002
 * \u5c4f\u4e0a\u6709\u9632\u622a\u5c4f\u7a97\u53e3(\u622a\u56fe\u62a5\u9519,\u6216\u622a\u51fa\u6765\u51e0\u4e4e\u5168\u9ed1\u800c\u5c4f\u4e0a\u6709 App \u7a97\u53e3)\u65f6\u4e0d\u7559\u753b\u9762,\u53ea\u8bb0\u4e0b\u662f\u54ea\u4e2a App\u3001\u622a\u4e0d\u5230\u3002
 * Orbit \u81ea\u5df1\u7684\u6d6e\u5c42\u8981\u4e0d\u8981\u5148\u85cf\u8d77\u6765\u7531\u8c03\u7528\u65b9\u5b9a(\u89c1 [OverlayWindow.hiddenWhile]);\u8bfb\u6811\u65f6\u6d6e\u5c42\u3001\u8f93\u5165\u6cd5\u672c\u6765\u5c31\u4e0d\u7b97\u3002
 */
internal object MainScreenCapture {
    private const val TAG = "OrbitScreenCapture"
    private const val JPEG_QUALITY = 88
    /** \u8ba4\u5b57\u6700\u591a\u7b49\u8fd9\u4e48\u4e45:\u8d85\u65f6\u5c31\u53ea\u7528\u6811\u91cc\u7684\u5b57\u3002 */
    private const val OCR_WAIT_MS = 4_000L

    sealed interface Result {
        class Captured(val shot: CapturedScreen) : Result
        /** \u524d\u53f0\u662f Orbit \u81ea\u5df1:\u4e0d\u622a\u3002 */
        data object Self : Result
        data object Unavailable : Result
    }

    /** \u53ea\u67e5\u770b\u7a97\u53e3\u6839\u7684\u5f52\u5c5e,\u4e0d\u904d\u5386\u6587\u672c;\u6709\u672a\u77e5\u5f52\u5c5e\u65f6\u62d2\u7edd\u5206\u4eab\u3002 */
    fun sourcePackages(service: ScreenAccessibility): Set<String>? {
        val windows = service.windowsOn(Display.DEFAULT_DISPLAY).filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
        if (windows.isEmpty()) return null
        val packages = windows.map { it.root?.packageName?.toString() }
        if (packages.any { it.isNullOrBlank() }) return null
        return packages.filterNotNull().toSet()
    }

    /** \u622a\u56fe(\u8c03\u7528\u65b9\u5df2\u628a\u6d6e\u5c42\u85cf\u597d)\u3002\u8bfb\u6811\u8981\u5728\u622a\u56fe\u7684\u540c\u4e00\u65f6\u523b:\u622a\u5b8c\u9a6c\u4e0a\u8bfb\u3002 */
    suspend fun shoot(service: ScreenAccessibility): Pair<ScreenAccessibility.MainShot, ScreenRead?> {
        val shot = service.takeMainScreenshot()
        val read = runCatching { readTree(service) }.getOrNull()
        return shot to read
    }

    /** \u622a\u4e0b\u7684\u753b\u9762\u548c\u6811\u6574\u7406\u6210\u4e00\u5c4f(\u5728\u540e\u53f0:\u7f16\u7801\u3001\u8ba4\u5b57);[topInset]/[bottomInset] \u662f\u72b6\u6001\u680f\u3001\u5bfc\u822a\u6761\u5360\u6389\u7684\u50cf\u7d20\u3002 */
    suspend fun build(
        service: ScreenAccessibility, shot: ScreenAccessibility.MainShot, read: ScreenRead?,
        topInset: Int, bottomInset: Int, appLabel: (String) -> String,
    ): Result = withContext(Dispatchers.Default) {
        val pkg = read?.topPackage
        if (pkg == service.packageName) {
            (shot as? ScreenAccessibility.MainShot.Ok)?.bitmap?.recycle()
            return@withContext Result.Self
        }
        val now = System.currentTimeMillis()
        val label = pkg?.let(appLabel)
        when (shot) {
            is ScreenAccessibility.MainShot.Failed -> {
                Log.w(TAG, "screenshot failed: ${shot.code}")
                Result.Unavailable
            }
            ScreenAccessibility.MainShot.Secure -> Result.Captured(CapturedScreen(null, UserScreen("", now, pkg, label, blocked = true)))
            is ScreenAccessibility.MainShot.Ok -> {
                val bmp = shot.bitmap
                try {
                    val jpeg = ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }.toByteArray()
                    // \u5b89\u5353 12 \u4ee5\u524d\u9632\u622a\u5c4f\u7684\u7a97\u53e3\u622a\u51fa\u6765\u662f\u9ed1\u7684:\u5c4f\u4e0a\u6709 App \u7a97\u53e3\u800c\u753b\u9762\u51e0\u4e4e\u5168\u9ed1\u5c31\u5f53\u4f5c\u622a\u4e0d\u5230,\u4e0d\u53d1\u9ed1\u56fe
                    if (read?.anyAppWindow != false && BitmapImageOps.isMostlyBlack(jpeg)) {
                        return@withContext Result.Captured(CapturedScreen(null, UserScreen("", now, pkg, label, blocked = true)))
                    }
                    val snap = read?.let { snapshotOf(it, bmp.width, bmp.height) }
                    val ocr = if (snap != null && UserScreenText.needsOcr(snap)) recognize(bmp) else null
                    val (lines, fromOcr) = snap?.let {
                        UserScreenText.lines(it, ocr, top = normalize(topInset, bmp.height), bottom = normalize(bmp.height - bottomInset, bmp.height))
                    } ?: (emptyList<com.orbit.assistant.core.screen.user.ScreenLine>() to false)
                    Result.Captured(CapturedScreen(jpeg, UserScreen("", now, pkg, label, lines = lines, fromOcr = fromOcr)))
                } finally {
                    bmp.recycle()
                }
            }
        }
    }

    /** \u4e3b\u5c4f\u4e0a\u5c5e\u4e8e App \u7684\u7a97\u53e3(\u72b6\u6001\u680f\u3001\u5bfc\u822a\u680f\u3001\u8f93\u5165\u6cd5\u3001\u6d6e\u5c42\u4e0d\u7b97)\u8bfb\u6210\u5143\u7d20\u3002 */
    private fun readTree(service: ScreenAccessibility): ScreenRead {
        val windows = service.windowsOn(Display.DEFAULT_DISPLAY).filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
        val m = service.resources.displayMetrics
        val size = runCatching { service.overlays().area() }.getOrNull()
        return ScreenReader.read(windows, size?.width ?: m.widthPixels, size?.height ?: m.heightPixels)
    }

    private fun snapshotOf(r: ScreenRead, width: Int, height: Int) = ScreenSnapshot(
        snapshotId = "user-screen", packageName = r.topPackage, elements = r.entries.map { it.element },
        width = width, height = height, hasWindow = r.anyAppWindow, windows = r.windows,
    )

    private suspend fun recognize(bmp: Bitmap) = try {
        withTimeoutOrNull(OCR_WAIT_MS) { PhoneOcr.read(bmp.copy(Bitmap.Config.ARGB_8888, false)) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "text recognition failed", e)
        null
    }
}
