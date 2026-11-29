package com.orbit.assistant.cap.phone.a11y

import com.orbit.assistant.i18n.AppLanguage
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.util.Log
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Choreographer
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityWindowInfo
import android.graphics.Rect
import android.view.KeyEvent
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import android.view.Display
import com.orbit.assistant.capsule.CapsuleAppBounds
import com.orbit.assistant.capsule.CapsuleFullscreen
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlin.coroutines.resume
import kotlin.math.hypot
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/**
 * \u6d6e\u5c42\u7a97\u53e3\u6446\u5728\u54ea:[gravity] \u7528 [android.view.Gravity] \u7684\u7ec4\u5408,[x]/[y] \u662f\u79bb\u90a3\u6761\u8fb9\u7684\u50cf\u7d20\u3002
 * \u5750\u6807\u6309\u6574\u5757\u5c4f\u5e55\u7b97(\u5305\u62ec\u72b6\u6001\u680f\u3001\u5218\u6d77\u548c\u5e95\u90e8\u624b\u52bf\u6761\u90a3\u51e0\u6761),\u8981\u907f\u5f00\u54ea\u91cc\u7531\u8c03\u7528\u65b9\u6309 [OverlayArea] \u5b9a\u3002
 */
data class OverlayPlacement(val gravity: Int, val x: Int = 0, val y: Int = 0)

/** \u6b64\u523b\u5c4f\u5e55(\u6309\u5f53\u524d\u65b9\u5411)\u7684\u5bbd\u9ad8,\u548c\u56db\u8fb9\u88ab\u72b6\u6001\u680f\u3001\u5218\u6d77\u3001\u5bfc\u822a\u680f\u6216\u624b\u52bf\u6761\u5360\u6389\u7684\u50cf\u7d20\u3002 */
data class OverlayArea(
    val width: Int, val height: Int,
    val insetLeft: Int = 0, val insetTop: Int = 0, val insetRight: Int = 0, val insetBottom: Int = 0,
)

/**
 * \u62d6\u52a8\u7a97\u53e3:\u624b\u6307\u6309\u4e0b\u540e\u79fb\u8fc7\u7cfb\u7edf\u7684\u89e6\u6478\u9608\u503c\u624d\u7b97\u62d6\u52a8,\u8fd9\u65f6\u7a97\u53e3\u91cc\u6b63\u6309\u7740\u7684\u6309\u94ae\u6536\u5230\u53d6\u6d88,\u4e0d\u4f1a\u518d\u5f53\u6210\u70b9\u6309\u3002
 * \u53ef\u4ee5\u53ea\u8ba9\u7a97\u53e3\u91cc\u7684\u4e00\u5757(\u628a\u624b,\u89c1 [OverlayWindow.draggable])\u80fd\u62d6,\u522b\u5904\u7684\u6ed1\u52a8\u7167\u5e38\u4ea4\u7ed9\u91cc\u9762\u7684\u5185\u5bb9(\u4f8b\u5982\u6eda\u52a8)\u3002
 * [move]/[end] \u7ed9\u7684\u662f\u624b\u6307\u81ea\u6309\u4e0b\u4ee5\u6765\u5728\u5c4f\u5e55\u4e0a\u79fb\u4e86\u591a\u5c11\u50cf\u7d20(\u6309\u5c4f\u5e55\u5750\u6807\u7b97,\u7a97\u53e3\u8ddf\u7740\u624b\u6307\u52a8\u4e5f\u4e0d\u4f1a\u6296)\u3002
 */
interface OverlayDrag {
    fun start()
    fun move(dx: Float, dy: Float)
    fun end(dx: Float, dy: Float)
}

/**
 * \u957f\u6309:\u624b\u6307\u6309\u4e0b\u540e\u4e0d\u52a8(\u6ca1\u79fb\u8fc7\u89e6\u6478\u9608\u503c)\u6ee1 holdMs \u624d\u7b97\u957f\u6309,\u5148\u79fb\u8fc7\u9608\u503c\u5c31\u662f\u62d6,\u4e4b\u540e\u4e0d\u518d\u7b97\u957f\u6309(\u89c1 [HoldGesture])\u3002
 * \u957f\u6309\u5f00\u59cb\u540e\u7a97\u53e3\u4e0d\u8ddf\u7740\u62d6,\u624b\u6307\u5728\u5c4f\u5e55\u4e0a\u7684\u4f4d\u7f6e(\u5c4f\u5e55\u5750\u6807)\u4ea4\u7ed9\u8fd9\u91cc;\u7a97\u53e3\u91cc\u6b63\u6309\u7740\u7684\u6309\u94ae\u8fd9\u65f6\u6536\u5230\u53d6\u6d88,\u5355\u51fb\u4e0d\u518d\u6210\u7acb\u3002
 */
interface OverlayHold {
    fun start(rawX: Float, rawY: Float)
    fun move(rawX: Float, rawY: Float)
    fun end(rawX: Float, rawY: Float)
    /** \u7cfb\u7edf\u628a\u8fd9\u4e32\u89e6\u6478\u6536\u8d70\u4e86(\u4f8b\u5982\u7a97\u53e3\u88ab\u62c6\u3001\u6765\u7535):\u8fd9\u6b21\u957f\u6309\u4e0d\u7b97\u6570\u3002 */
    fun cancel()
}

/**
 * \u4e00\u4e32\u89e6\u6478\u7b97\u70b9\u6309\u3001\u62d6\u52a8\u8fd8\u662f\u957f\u6309(\u7eaf\u903b\u8f91,\u65f6\u949f\u7531\u8c03\u7528\u65b9\u7ba1):[down] \u540e\u5148\u662f [Kind.Tap](\u8fd8\u53ef\u80fd\u662f\u70b9\u6309);
 * \u624b\u6307\u79bb\u6309\u4e0b\u5904\u8d85\u8fc7 [slopPx] \u5c31\u662f [Kind.Drag];\u8fd8\u662f Tap \u65f6\u5230\u70b9([timeout])\u5c31\u662f [Kind.Hold]\u3002\u5b9a\u4e0b\u62d6\u6216\u957f\u6309\u540e\u4e0d\u518d\u53d8,\u4e0b\u4e00\u6b21 [down] \u91cd\u6765\u3002
 */
class HoldGesture(private val slopPx: Float) {
    enum class Kind { Tap, Drag, Hold }

    var kind = Kind.Tap
        private set

    fun down(): Kind {
        kind = Kind.Tap
        return kind
    }

    /** \u624b\u6307\u6b64\u523b\u79bb\u6309\u4e0b\u5904 [dist] \u50cf\u7d20\u3002 */
    fun move(dist: Float): Kind {
        if (kind == Kind.Tap && dist > slopPx) kind = Kind.Drag
        return kind
    }

    fun timeout(): Kind {
        if (kind == Kind.Tap) kind = Kind.Hold
        return kind
    }
}

/**
 * \u501f\u65e0\u969c\u788d\u670d\u52a1\u5728\u7528\u6237\u7684\u5c4f\u5e55(\u4e3b\u5c4f)\u4e0a\u753b\u6d6e\u5c42:\u7a97\u53e3\u7c7b\u578b\u662f\u65e0\u969c\u788d\u6d6e\u5c42,\u4e0d\u9700\u8981\u300c\u663e\u793a\u5728\u5176\u4ed6\u5e94\u7528\u4e0a\u5c42\u300d\u6743\u9650\u3002
 * \u53ea\u7ba1\u673a\u5236:\u52a0\u7a97\u53e3\u3001\u6362\u4f4d\u7f6e\u3001\u62d6\u52a8\u3001\u5207\u6362\u80fd\u4e0d\u80fd\u63a5\u6536\u952e\u76d8\u3001\u62c6\u7a97\u53e3;\u753b\u4ec0\u4e48\u7531\u8c03\u7528\u65b9\u7ed9\u7684 Compose \u5185\u5bb9\u51b3\u5b9a\u3002
 * \u7a97\u53e3\u53ea\u6709\u5185\u5bb9\u90a3\u4e48\u5927,\u5185\u5bb9\u4ee5\u5916\u7684\u5730\u65b9\u7167\u5e38\u4ea4\u7ed9\u4e0b\u9762\u7684 App\u3002
 * \u670d\u52a1\u65ad\u5f00\u65f6\u7531 [ScreenAccessibility] \u8c03 [closeAll],\u7a97\u53e3\u8ddf\u7740\u62c6\u6389\u3002\u53ea\u5728\u4e3b\u7ebf\u7a0b\u7528\u3002
 */
class OverlayHost internal constructor(private val service: ScreenAccessibility) {
    private val windows = mutableListOf<OverlayWindow>()
    private val injectedGestures = InjectedGestures { isolate ->
        forEachGestureWindow(windows.toList()) { it.isolateInjectedGestures(isolate) }
    }

    /**
     * \u52a0\u4e00\u4e2a\u5305\u4f4f\u5185\u5bb9\u5927\u5c0f\u7684\u6d6e\u5c42\u7a97\u53e3\u3002\u5e73\u65f6\u4e0d\u62a2\u7126\u70b9\u3001\u70b9\u4e0d\u5230\u7684\u5730\u65b9\u7167\u5e38\u4ea4\u7ed9\u4e0b\u9762\u7684 App;
     * [onOutside] \u7ed9\u4e86\u65f6,\u5728\u7a97\u53e3\u5916\u9762\u6309\u4e0b\u4f1a\u901a\u77e5\u5b83(\u6536\u8d77\u5361\u7247\u7528)\u3002[touchable] \u4e3a false \u65f6\u7a97\u53e3\u53ea\u753b\u3001\u4e0d\u63a5\u89e6\u6478(\u6309\u5728\u4e0a\u9762\u7b49\u4e8e\u6309\u5728\u4e0b\u9762\u7684 App \u4e0a)\u3002
     * \u52a0\u4e0d\u4e0a(\u670d\u52a1\u5df2\u65ad\u5f00\u3001\u7cfb\u7edf\u4e0d\u8ba9)\u65f6\u8fd4\u56de null,\u4e0d\u629b\u9519\u3002
     */
    fun open(
        placement: OverlayPlacement,
        onOutside: (() -> Unit)? = null,
        touchable: Boolean = true,
        secure: Boolean = false,
        content: @Composable () -> Unit,
    ): OverlayWindow? {
        val owners = OverlayOwners()
        val frame = OverlayFrame(service).apply {
            setViewTreeLifecycleOwner(owners)
            setViewTreeSavedStateRegistryOwner(owners)
            setViewTreeViewModelStoreOwner(owners)
            addView(
                ComposeView(AppLanguage.wrap(service)).apply { setContent(content) },
                FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT),
            )
            this.onOutside = onOutside
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                (if (touchable && !injectedGestures.isolated) 0 else WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE) or
                (if (secure) WindowManager.LayoutParams.FLAG_SECURE else 0),
            PixelFormat.TRANSLUCENT,
        ).apply {
            // \u6309\u6574\u5757\u5c4f\u5e55\u6446,\u4e0d\u8ba9\u7cfb\u7edf\u518d\u628a\u7a97\u53e3\u6324\u8fdb\u72b6\u6001\u680f\u3001\u5bfc\u822a\u680f\u4ee5\u5185:\u8981\u907f\u5f00\u54ea\u91cc\u7531\u8c03\u7528\u65b9\u6309 area() \u5b9a\u3002
            // fitInsetsTypes \u662f\u5b89\u5353 11 \u8d77\u624d\u6709\u7684;\u66f4\u65e9\u7684\u7cfb\u7edf\u6ca1\u6709\u8fd9\u9879,\u7a97\u53e3\u672c\u6765\u5c31\u6309\u6574\u5757\u5c4f\u5e55\u6446\u3002
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) fitInsetsTypes = 0
            // \u4f38\u8fdb\u5218\u6d77\u5f97\u7528 ALWAYS(\u5b89\u5353 11 \u8d77);\u66f4\u65e9\u7684\u7cfb\u7edf\u7528 SHORT_EDGES,\u7ad6\u5c4f\u4e0b\u540c\u6837\u80fd\u753b\u5230\u5218\u6d77\u533a\u3002
            layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            place(placement)
        }
        val window = OverlayWindow(this, frame, params, owners, touchable)
        owners.start()
        return try {
            wm().addView(frame, params)
            windows += window
            window
        } catch (e: RuntimeException) {
            // \u670d\u52a1\u521a\u65ad\u5f00\u65f6\u7a97\u53e3\u4ee4\u724c\u5df2\u5931\u6548,\u6216\u7cfb\u7edf\u4e0d\u5141\u8bb8\u8fd9\u7c7b\u7a97\u53e3:\u5f53\u4f5c\u6ca1\u6709\u6d6e\u5c42
            Log.w(TAG, "overlay unavailable", e)
            owners.destroy()
            null
        }
    }

    /** \u6b64\u523b\u5c4f\u5e55\u7684\u5927\u5c0f\u548c\u56db\u8fb9\u88ab\u7cfb\u7edf\u680f\u3001\u5218\u6d77\u5360\u6389\u7684\u90e8\u5206(\u8f6c\u5c4f\u540e\u8ddf\u7740\u53d8)\u3002\u8bfb\u4e0d\u5230\u65f6\u9000\u56de\u663e\u793a\u5c3a\u5bf8,\u4e0a\u4e0b\u5404\u7559\u4e00\u6761\u72b6\u6001\u680f\u5e38\u89c1\u7684\u9ad8\u5ea6\u3002 */
    fun area(): OverlayArea = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) fallbackArea() else runCatching {
        val m = wm().currentWindowMetrics
        val i = m.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
        OverlayArea(m.bounds.width(), m.bounds.height(), i.left, i.top, i.right, i.bottom)
    }.getOrElse { fallbackArea() }

    private fun fallbackArea(): OverlayArea {
        val d = service.resources.displayMetrics
        val bar = (FALLBACK_INSET_DP * d.density).toInt()
        return OverlayArea(d.widthPixels, d.heightPixels, insetTop = bar, insetBottom = bar)
    }

    /**
     * \u7528\u6237\u5c4f\u5e55\u4e0a\u8f93\u5165\u6cd5\u7684\u4e0a\u8fb9(\u5c4f\u5e55\u5750\u6807);\u6ca1\u5f39\u51fa\u65f6\u4e3a null\u3002\u4e0d\u8bba\u8f93\u5165\u6cd5\u662f\u5bf9\u7740\u54ea\u4e2a App \u5f39\u7684(\u5305\u62ec Orbit \u81ea\u5df1\u7684\u6d6e\u5c42),
     * \u80f6\u56ca\u548c\u5361\u7247\u90fd\u636e\u6b64\u8ba9\u5f00\u3002\u7a97\u53e3\u4e00\u53d8\u5c31\u91cd\u8bfb,\u8bfb\u4e0d\u5230\u7a97\u53e3\u65f6\u5f53\u4f5c\u6ca1\u5f39\u51fa\u3002
     */
    fun imeTop(): Flow<Int?> = service.windowChanges().onStart { emit(Unit) }
        .map { readImeTop() }
        .distinctUntilChanged()

    /** Enabled only for the optional fullscreen preference. No screenshots, text or app content. */
    fun fullscreenChanges(): Flow<Boolean> = flow {
        while (currentCoroutineContext().isActive) {
            // \u8bfb\u7a97\u53e3\u5c3a\u5bf8\u548c\u72b6\u6001\u680f\u53ef\u89c1\u6027\u8981 Android 11;\u66f4\u65e9\u7684\u7cfb\u7edf\u4e0d\u8bc6\u522b\u5168\u5c4f
            emit(if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) false else runCatching {
                val metrics = wm().currentWindowMetrics
                val windows = service.windowsOn(Display.DEFAULT_DISPLAY)
                val app = windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }.maxByOrNull { it.layer }
                val bounds = app?.let { Rect().also(it::getBoundsInScreen) }
                val safe = metrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars() or WindowInsets.Type.displayCutout())
                CapsuleFullscreen.matches(metrics.bounds.width(), metrics.bounds.height(),
                    metrics.windowInsets.isVisible(WindowInsets.Type.statusBars()),
                    bounds?.let { CapsuleAppBounds(it.left, it.top, it.right, it.bottom) },
                    safe.bottom, safe.left, safe.top, safe.right)
            }.getOrDefault(false))
            delay(500)
        }
    }.distinctUntilChanged()

    private fun readImeTop(): Int? = runCatching {
        service.windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
            ?.let { w -> Rect().also(w::getBoundsInScreen) }
            ?.takeIf { !it.isEmpty }?.top
    }.getOrNull()

    /**
     * \u81ea\u6709\u6ce8\u5165\u624b\u52bf\u6267\u884c\u671f\u95f4\u8ba9\u6240\u6709\u6d6e\u5c42\u4e0d\u63a5\u89e6\u6478,\u624b\u52bf\u843d\u5230\u80f6\u56ca\u6216\u5361\u7247\u7684\u4f4d\u7f6e\u4e5f\u4ea4\u7ed9\u4e0b\u9762\u7684 App\u3002
     * \u7ed3\u675f\u540e\u6062\u590d\u6bcf\u4e2a\u7a97\u53e3\u539f\u672c\u80fd\u4e0d\u80fd\u63a5\u89e6\u6478;\u539f\u672c\u4e0d\u63a5\u89e6\u6478\u7684\u9762\u677f\u4e0d\u4f1a\u88ab\u8bef\u6539\u6210\u53ef\u89e6\u6478\u3002\u5d4c\u5957\u624b\u52bf\u53ea\u5728\u5916\u5c42\u7ed3\u675f\u65f6\u6062\u590d\u3002
     * \u8c03\u7528\u65b9\u53d6\u6d88\u534f\u7a0b\u65f6\u4e5f\u7b49\u7cfb\u7edf\u624b\u52bf\u6536\u5c3e\u518d\u6062\u590d:\u53d6\u6d88\u7b49\u5f85\u5e76\u4e0d\u4f1a\u64a4\u6389\u5df2\u7ecf\u6ce8\u5165\u7cfb\u7edf\u7684\u89e6\u6478\u3002
     */
    suspend fun <T> passInjectedGesturesThrough(block: suspend () -> T): T = injectedGestures.passThrough(block)

    /** \u62c6\u6389\u5168\u90e8\u6d6e\u5c42(\u670d\u52a1\u65ad\u5f00\u65f6)\u3002 */
    fun closeAll() {
        windows.toList().forEach(OverlayWindow::close)
    }

    internal fun wm(): WindowManager = service.getSystemService(WindowManager::class.java)

    internal fun forget(window: OverlayWindow) {
        windows.remove(window)
    }

    private companion object {
        const val TAG = "OrbitOverlay"
        const val FALLBACK_INSET_DP = 24
    }
}

/** [OverlayHost.open] \u52a0\u4e0a\u7684\u4e00\u4e2a\u7a97\u53e3\u3002\u62c6\u6389\u4e4b\u540e\u518d\u8c03\u7528\u4ec0\u4e48\u90fd\u4e0d\u505a\u3002 */
class OverlayWindow internal constructor(
    private val host: OverlayHost,
    private val frame: OverlayFrame,
    private val params: WindowManager.LayoutParams,
    private val owners: OverlayOwners,
    private val touchable: Boolean,
) {
    var isOpen = true
        private set

    /** \u7a97\u53e3\u6b64\u523b\u7684\u5bbd\u9ad8(\u50cf\u7d20);\u8fd8\u6ca1\u6392\u7248\u65f6\u4e3a 0\u3002 */
    val width: Int get() = frame.width
    val height: Int get() = frame.height

    /** \u6362\u4f4d\u7f6e\u3002 */
    fun place(placement: OverlayPlacement) {
        if (!isOpen || params.gravity == placement.gravity && params.x == placement.x && params.y == placement.y) return
        params.place(placement)
        update()
    }

    /**
     * \u80fd\u62d6\u52a8\u65f6\u7ed9 [drag],\u4e0d\u80fd\u62d6\u7ed9 null\u3002[handle] \u662f\u53ea\u6709\u6309\u5728\u8fd9\u5757\u91cc\u624d\u62d6(\u7a97\u53e3\u5185\u7684\u50cf\u7d20\u5750\u6807,\u4f8b\u5982\u5361\u7247\u7684\u6807\u9898\u680f),
     * \u4e3a null \u65f6\u6309\u5728\u54ea\u90fd\u80fd\u62d6;\u662f\u7a7a\u7684\u65f6\u54ea\u513f\u90fd\u4e0d\u80fd\u62d6\u3002
     */
    fun draggable(drag: OverlayDrag?, handle: Rect? = null) {
        if (!isOpen) return
        frame.drag = drag
        frame.handle = handle?.let(::Rect)
    }

    /**
     * \u80fd\u957f\u6309\u65f6\u7ed9 [hold],\u4e0d\u80fd\u7ed9 null:\u6309\u7740\u4e0d\u52a8 [holdMs] \u6beb\u79d2\u662f\u957f\u6309(\u548c [draggable] \u7684\u62d6\u52a8\u4e92\u65a5,\u5148\u52a8\u4e86\u5c31\u662f\u62d6)\u3002
     * \u957f\u6309\u5f00\u59cb\u65f6\u8f7b\u9707\u4e00\u4e0b,\u7a97\u53e3\u91cc\u7684\u6309\u94ae\u6536\u5230\u53d6\u6d88\u3002
     */
    fun holdable(hold: OverlayHold?, holdMs: Long = 400) {
        if (!isOpen) return
        frame.setHold(hold, holdMs)
    }

    /**
     * \u94fa\u6ee1\u6574\u5757\u5c4f\u5e55(\u4f8b\u5982\u6309\u4f4f\u8bf4\u8bdd\u65f6\u538b\u6697\u80cc\u540e\u7684\u90a3\u4e00\u5c42),\u6216\u56de\u5230\u5305\u4f4f\u5185\u5bb9\u5927\u5c0f\u3002\u5e73\u65f6\u7a7a\u7740\u7684\u7a97\u53e3\u5305\u4f4f\u5185\u5bb9\u5c31\u6ca1\u6709\u5927\u5c0f,
     * \u4e0d\u5360\u4e00\u5757\u6574\u5c4f\u7684\u753b\u5e03;\u8981\u94fa\u6ee1\u65f6\u624d\u94fa\u6ee1(\u5305\u4f4f\u5185\u5bb9\u7684\u7a97\u53e3\u7cfb\u7edf\u4f1a\u5148\u6309\u5bf9\u8bdd\u6846\u7684\u5bbd\u5ea6\u91cf,\u5185\u5bb9\u586b\u6ee1\u4e5f\u5230\u4e0d\u4e86\u6574\u5c4f)\u3002
     */
    fun setFullScreen(full: Boolean) {
        if (!isOpen) return
        val size = if (full) WindowManager.LayoutParams.MATCH_PARENT else WindowManager.LayoutParams.WRAP_CONTENT
        if (params.width == size && params.height == size) return
        params.width = size
        params.height = size
        update()
    }

    /** \u80fd\u63a5\u6536\u952e\u76d8\u65f6(\u89c1 [setFocusable])\u7528\u6237\u6309\u4e86\u8fd4\u56de\u952e;\u8f93\u5165\u6cd5\u5f00\u7740\u65f6\u8fd4\u56de\u952e\u5148\u6536\u8d77\u8f93\u5165\u6cd5,\u4e0d\u5230\u8fd9\u91cc\u3002 */
    fun onBack(onBack: (() -> Unit)?) {
        if (isOpen) frame.onBack = onBack
    }

    /** \u6309\u5230\u7a97\u53e3\u91cc\u9762(\u4e0d\u8bba\u6309\u5728\u54ea)\u65f6\u8c03 [onTouch]:\u8c03\u7528\u65b9\u636e\u6b64\u6062\u590d\u900f\u660e\u5ea6,\u5e76\u8bfb\u53d6\u8fd9\u6b21\u771f\u5b9e\u89e6\u6478\u7684\u843d\u70b9\u548c\u6765\u6e90\u3002 */
    fun onTouch(onTouch: ((MotionEvent) -> Unit)?) {
        if (isOpen) frame.onTouch = onTouch
    }

    /** \u6ce8\u5165\u624b\u52bf\u671f\u95f4\u4e34\u65f6\u4e0d\u63a5\u89e6\u6478;\u7ed3\u675f\u65f6\u6309\u8fd9\u4e2a\u7a97\u53e3\u521b\u5efa\u65f6\u7684 [touchable] \u6062\u590d\u3002 */
    internal fun isolateInjectedGestures(isolate: Boolean) {
        if (!isOpen) return
        val flags = if (touchable && !isolate) params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
            else params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        if (flags == params.flags) return
        params.flags = flags
        update()
    }

    /** \u5185\u5bb9\u5927\u5c0f\u53d8\u4e86(\u80f6\u56ca\u6362\u6210\u5361\u7247\u3001\u8f6c\u5c4f\u540e\u91cd\u6392)\u65f6\u8c03 [onResize],\u8c03\u7528\u65b9\u636e\u6b64\u91cd\u65b0\u6446\u4f4d\u7f6e\u3002 */
    fun onResize(onResize: (() -> Unit)?) {
        if (isOpen) frame.onResize = onResize
    }

    /**
     * \u6574\u4e2a\u7a97\u53e3\u663e\u793a\u6216\u9690\u85cf\u3002\u53ea\u628a Compose \u5185\u5bb9\u6e05\u7a7a\u4f1a\u7b49\u4e0b\u4e00\u6b21\u6392\u7248\u548c\u6362\u5e27,\u65e7\u5e27\u53ef\u80fd\u8fd8\u7559\u5728\u7cfb\u7edf\u7684\u7a97\u53e3\u753b\u5e03\u4e0a;
     * \u5173\u95ed\u3001\u4ea4\u66ff\u4e24\u4e2a\u7a97\u53e3\u65f6\u5fc5\u987b\u663e\u5f0f\u5207\u6362\u53ef\u89c1\u6027,\u4e0d\u80fd\u62ff\u7a7a\u5185\u5bb9\u5f53\u4f5c\u5df2\u7ecf\u4e0d\u53ef\u89c1\u3002
     */
    fun setVisible(visible: Boolean) {
        if (!isOpen) return
        frame.visibility = if (visible) View.VISIBLE else View.INVISIBLE
    }

    /**
     * \u80fd\u4e0d\u80fd\u63a5\u6536\u952e\u76d8:\u8981\u5728\u6d6e\u5c42\u91cc\u6253\u5b57\u65f6\u6253\u5f00(\u8f93\u5165\u6cd5\u624d\u4f1a\u5f39\u51fa\u6765\u5bf9\u7740\u5b83),\u6536\u8d77\u65f6\u7acb\u523b\u5173\u4e0a,\u628a\u7126\u70b9\u8fd8\u7ed9\u4e0b\u9762\u7684 App\u3002
     */
    fun setFocusable(focusable: Boolean) {
        if (!isOpen) return
        val flags = if (focusable) params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
            else params.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        if (flags == params.flags) return
        params.flags = flags
        params.softInputMode = if (focusable) {
            WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE or WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
        } else WindowManager.LayoutParams.SOFT_INPUT_STATE_UNSPECIFIED
        update()
    }

    /**
     * \u7a97\u53e3\u91cc\u7684\u4e1c\u897f\u5148\u85cf\u8d77\u6765,\u7b49\u5b83\u771f\u7684\u4ece\u5c4f\u5e55\u4e0a\u4e0b\u53bb\u4e86\u518d\u505a [block](\u4f8b\u5982\u622a\u7528\u6237\u7684\u5c4f\u5e55),\u505a\u5b8c\u518d\u663e\u793a\u51fa\u6765\u3002
     * \u300c\u771f\u7684\u4e0b\u53bb\u4e86\u300d:\u85cf\u8d77\u6765\u7684\u90a3\u4e00\u5e27\u753b\u597d\u3001\u4ea4\u7ed9\u7cfb\u7edf(\u5e27\u63d0\u4ea4\u56de\u8c03)\u4e4b\u540e,\u518d\u7b49 [GONE_FRAMES] \u4e2a\u5237\u65b0,\u5408\u6210\u5668\u6362\u4e0a\u4e86\u8fd9\u4e00\u5e27;
     * \u5e27\u63d0\u4ea4\u56de\u8c03\u6ca1\u6765(\u7a97\u53e3\u8fd9\u65f6\u4e0d\u753b)\u4e5f\u6700\u591a\u7b49 [GONE_WAIT_MS]\u3002\u7a97\u53e3\u672c\u8eab\u7559\u7740(\u4f4d\u7f6e\u3001\u72b6\u6001\u90fd\u4e0d\u53d8),\u53ea\u662f\u8fd9\u6bb5\u65f6\u95f4\u91cc\u662f\u900f\u660e\u7684\u3002
     */
    suspend fun <T> hiddenWhile(block: suspend () -> T): T {
        val content = frame.getChildAt(0)
        if (!isOpen || content == null) return block()
        content.visibility = View.INVISIBLE
        try {
            withTimeoutOrNull(GONE_WAIT_MS) {
                suspendCancellableCoroutine { cont ->
                    frame.viewTreeObserver.registerFrameCommitCallback { if (cont.isActive) cont.resume(Unit) }
                    frame.invalidate()
                }
            }
            repeat(GONE_FRAMES) {
                suspendCancellableCoroutine { cont -> Choreographer.getInstance().postFrameCallback { if (cont.isActive) cont.resume(Unit) } }
            }
            return block()
        } finally {
            if (isOpen) content.visibility = View.VISIBLE
        }
    }

    fun close() {
        if (!isOpen) return
        isOpen = false
        frame.release()
        host.forget(this)
        runCatching { host.wm().removeViewImmediate(frame) }
        owners.destroy()
    }

    private fun update() {
        runCatching { host.wm().updateViewLayout(frame, params) }.onFailure { close() }
    }

    private companion object {
        /** \u85cf\u8d77\u6765\u7684\u90a3\u4e00\u5e27\u4ea4\u7ed9\u7cfb\u7edf\u540e\u518d\u7b49\u51e0\u4e2a\u5237\u65b0:\u5408\u6210\u5668\u5728\u4e0b\u4e00\u4e2a\u5237\u65b0\u624d\u6362\u4e0a\u5b83\u3002 */
        const val GONE_FRAMES = 2
        const val GONE_WAIT_MS = 300L
    }
}

/**
 * \u6d6e\u5c42\u7a97\u53e3\u7684\u6839,\u91cc\u9762\u662f Compose \u5185\u5bb9\u3002\u6536\u7a97\u53e3\u5916\u7684\u6309\u4e0b([onOutside]);\u80fd\u62d6\u52a8\u65f6([drag])\u624b\u6307\u6309\u5728\u628a\u624b([handle],\u6ca1\u6709\u65f6\u6574\u4e2a\u7a97\u53e3)\u91cc\u3001
 * \u79fb\u8fc7\u89e6\u6478\u9608\u503c\u5c31\u628a\u8fd9\u4e32\u89e6\u6478\u622a\u4e0b\u6765,\u91cc\u9762\u7684\u6309\u94ae\u6536\u5230\u53d6\u6d88\u3002\u62d6\u52a8\u6309\u5c4f\u5e55\u5750\u6807\u7b97\u3002
 * \u80fd\u957f\u6309\u65f6([hold])\u6309\u4e0b\u5c31\u5f00\u59cb\u8ba1\u65f6,\u4e0d\u52a8\u6ee1\u65f6\u9650\u5c31\u622a\u4e0b\u8fd9\u4e32\u89e6\u6478\u4ea4\u7ed9 [hold](\u70b9\u6309\u548c\u62d6\u52a8\u90fd\u4e0d\u518d\u6210\u7acb)\u3002
 */
internal class OverlayFrame(context: Context) : FrameLayout(context) {
    var onOutside: (() -> Unit)? = null
    var onResize: (() -> Unit)? = null
    var onBack: (() -> Unit)? = null
    var onTouch: ((MotionEvent) -> Unit)? = null
    var drag: OverlayDrag? = null
    var handle: Rect? = null
    private var hold: OverlayHold? = null
    private var holdMs = 400L
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val gesture = HoldGesture(slop.toFloat())
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var tracking = false
    private var dragging = false
    private var holding = false
    /** \u957f\u6309\u5f00\u59cb\u65f6\u81ea\u5df1\u53d1\u7ed9\u91cc\u9762\u5185\u5bb9\u7684\u90a3\u4e2a\u53d6\u6d88:\u5b83\u7ecf\u8fc7 [track] \u65f6\u4e0d\u5f53\u6210\u7cfb\u7edf\u7684\u53d6\u6d88\u3002 */
    private var ownCancel = false
    private val holdTimer = Runnable(::holdReached)
    /** \u957f\u6309\u8ba1\u65f6\u8d70\u4e3b\u7ebf\u7a0b\u7684 Handler,\u4e0d\u8d70 View.postDelayed:\u540e\u8005\u5728\u7a97\u53e3\u8fd8\u6ca1\u6302\u4e0a\u65f6\u8981\u7b49\u6302\u4e0a\u624d\u8dd1\u3002 */
    private val timer = Handler(Looper.getMainLooper())

    init {
        addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
            if (r - l != or - ol || b - t != ob - ot) onResize?.invoke()
        }
    }

    /**
     * \u6362\u957f\u6309\u7684\u63a5\u6536\u65b9([hold] \u4e3a null \u662f\u4e0d\u80fd\u957f\u6309\u4e86)\u3002\u540c\u4e00\u4e2a\u63a5\u6536\u65b9\u518d\u88c5\u4e00\u6b21(\u6bcf\u6b21\u91cd\u753b\u90fd\u4f1a\u88c5)\u4ec0\u4e48\u90fd\u4e0d\u53d8;
     * \u6362\u4e86\u6216\u62ff\u6389\u65f6,\u6b63\u5728\u8fdb\u884c\u7684\u957f\u6309\u5148\u901a\u77e5\u65e7\u7684\u90a3\u4e2a\u53d6\u6d88,\u8fd9\u4e32\u89e6\u6478\u4e4b\u540e\u7684\u62ac\u8d77\u4e0d\u518d\u4ea4\u7ed9\u8c01——\u5426\u5219\u65e7\u7684\u90a3\u4e2a\u6c38\u8fdc\u7b49\u4e0d\u5230\u6536\u5c3e\u3002
     */
    fun setHold(hold: OverlayHold?, holdMs: Long) {
        this.holdMs = holdMs
        if (hold === this.hold) return
        val old = this.hold
        this.hold = hold
        timer.removeCallbacks(holdTimer)
        if (holding) {
            holding = false
            tracking = false
            old?.cancel()
        }
    }

    fun release() {
        timer.removeCallbacks(holdTimer)
        hold = null
        holding = false
        drag = null
        handle = null
        onResize = null
        onOutside = null
        onBack = null
        onTouch = null
        tracking = false
        dragging = false
    }

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_OUTSIDE) {
            val outside = onOutside ?: return false
            outside()
            return true
        }
        if (e.actionMasked == MotionEvent.ACTION_DOWN) onTouch?.invoke(e)
        return super.dispatchTouchEvent(e)
    }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        val back = onBack
        if (back != null && e.keyCode == KeyEvent.KEYCODE_BACK) {
            if (e.action == KeyEvent.ACTION_UP && !e.isCanceled) back()
            return true
        }
        return super.dispatchKeyEvent(e)
    }

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean = track(e) && (dragging || holding)

    /** \u6309\u5728\u5185\u5bb9\u91cc\u6ca1\u6709\u4e1c\u897f\u63a5\u7684\u5730\u65b9\u4e5f\u80fd\u62d6\u3002 */
    @SuppressLint("ClickableViewAccessibility") // \u62d6\u52a8\u53ea\u662f\u632a\u4f4d\u7f6e;\u8bfb\u5c4f\u65f6\u7528\u80f6\u56ca\u4e0a\u7684\u300c\u79fb\u5230\u53e6\u4e00\u8fb9\u300d
    override fun onTouchEvent(e: MotionEvent): Boolean = track(e)

    /** \u8ddf\u7740\u8fd9\u4e32\u89e6\u6478;\u8fd4\u56de true \u8868\u793a\u8fd8\u8981\u63a5\u7740\u6536(\u80fd\u62d6\u3001\u80fd\u957f\u6309\u7684\u65f6\u5019)\u3002 */
    private fun track(e: MotionEvent): Boolean {
        if (ownCancel) return true
        val d = drag
        val h = hold
        if (d == null && h == null) {
            timer.removeCallbacks(holdTimer)
            tracking = false
            dragging = false
            holding = false
            return false
        }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.rawX
                downY = e.rawY
                lastX = e.rawX
                lastY = e.rawY
                tracking = handle?.contains(e.x.toInt(), e.y.toInt()) ?: true
                dragging = false
                holding = false
                gesture.down()
                timer.removeCallbacks(holdTimer)
                if (tracking && h != null) timer.postDelayed(holdTimer, holdMs)
            }
            MotionEvent.ACTION_MOVE -> if (tracking) {
                lastX = e.rawX
                lastY = e.rawY
                val dx = e.rawX - downX
                val dy = e.rawY - downY
                if (holding) {
                    hold?.move(e.rawX, e.rawY)
                } else if (gesture.move(hypot(dx, dy)) == HoldGesture.Kind.Drag) {
                    timer.removeCallbacks(holdTimer)
                    if (d != null) {
                        if (!dragging) {
                            dragging = true
                            d.start()
                        }
                        d.move(dx, dy)
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                timer.removeCallbacks(holdTimer)
                val up = e.actionMasked == MotionEvent.ACTION_UP
                if (holding) {
                    if (up) hold?.end(e.rawX, e.rawY) else hold?.cancel()
                } else if (dragging) d?.end(e.rawX - downX, e.rawY - downY)
                tracking = false
                dragging = false
                holding = false
            }
        }
        return tracking
    }

    /** \u6309\u7740\u6ca1\u52a8\u5230\u4e86\u65f6\u9650:\u6210\u4e86\u957f\u6309\u3002\u91cc\u9762\u6b63\u6309\u7740\u7684\u6309\u94ae\u9a6c\u4e0a\u6536\u5230\u53d6\u6d88(\u4e0d\u7b49\u4e0b\u4e00\u4e2a\u89e6\u6478\u4e8b\u4ef6),\u70b9\u6309\u3001\u53cc\u51fb\u90fd\u4e0d\u518d\u6210\u7acb\u3002 */
    private fun holdReached() {
        val h = hold ?: return
        if (!tracking || dragging || gesture.timeout() != HoldGesture.Kind.Hold) return
        holding = true
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        val now = SystemClock.uptimeMillis()
        val cancel = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, 0f, 0f, 0)
        ownCancel = true
        try {
            super.dispatchTouchEvent(cancel)
        } finally {
            ownCancel = false
            cancel.recycle()
        }
        h.start(lastX, lastY)
    }
}

private fun WindowManager.LayoutParams.place(p: OverlayPlacement) {
    gravity = p.gravity
    x = p.x
    y = p.y
}

/** Compose \u5728 Activity \u4e4b\u5916\u8981\u81ea\u5df1\u914d\u4e0a\u751f\u547d\u5468\u671f\u3001\u72b6\u6001\u4fdd\u5b58\u4e0e ViewModel \u7684\u5bbf\u4e3b;\u7a97\u53e3\u52a0\u4e0a\u65f6\u8fdb\u5165 RESUMED,\u62c6\u6389\u65f6\u9500\u6bc1\u3002 */
internal class OverlayOwners : SavedStateRegistryOwner, ViewModelStoreOwner {
    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry
    override val viewModelStore = ViewModelStore()

    fun start() {
        saved.performRestore(null)
        registry.currentState = Lifecycle.State.RESUMED
    }

    fun destroy() {
        if (registry.currentState == Lifecycle.State.DESTROYED) return
        // \u4ece\u6ca1\u542f\u52a8\u8fc7\u7684(\u52a0\u7a97\u53e3\u524d\u5c31\u5931\u8d25)\u4e5f\u8981\u5148\u8fdb\u5165 CREATED \u624d\u80fd\u9500\u6bc1
        if (registry.currentState == Lifecycle.State.INITIALIZED) registry.currentState = Lifecycle.State.CREATED
        registry.currentState = Lifecycle.State.DESTROYED
        viewModelStore.clear()
    }
}
