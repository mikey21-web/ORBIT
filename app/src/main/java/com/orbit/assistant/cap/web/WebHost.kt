package com.orbit.assistant.cap.web

import android.app.Presentation
import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Display
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.WebView
import android.widget.FrameLayout
import com.orbit.assistant.cap.web.cdp.DesktopProfile
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.nio.ByteBuffer

/** \u7f51\u9875\u6807\u7b7e\u6302\u5728\u54ea\u91cc:\u79c1\u6709\u663e\u793a\u4e0a\u7684 Presentation\u3001\u76f4\u63a5\u52a0\u5230\u8be5\u663e\u793a\u7684\u7a97\u53e3\u3001\u6216\u4e0d\u6302\u7a97\u53e3(\u9875\u9762\u53ef\u80fd\u6ca1\u5b8c\u5168\u6e32\u67d3)\u3002 */
enum class HostMode { Presentation, WindowManager, Detached }

/**
 * \u7f51\u9875\u6807\u7b7e\u7684\u540e\u53f0\u5bbf\u4e3b:App \u81ea\u5efa\u7684\u79c1\u6709\u865a\u62df\u663e\u793a(\u4e0d\u5e26 PUBLIC \u6807\u5fd7,\u4e0d\u7ecf shell \u8eab\u4efd\u7684\u52a9\u624b),
 * \u4e0a\u9762\u653e\u4e00\u4e2a\u7a97\u53e3\u627f\u8f7d\u5f53\u524d\u6807\u7b7e\u7684 WebView\u3002\u9875\u9762\u56e0\u6b64\u8ba4\u4e3a\u81ea\u5df1\u53ef\u89c1,\u5b9a\u65f6\u5668\u3001\u52a8\u753b\u5e27\u3001\u61d2\u52a0\u8f7d\u7167\u5e38\u8fd0\u8f6c;
 * \u663e\u793a\u7684\u753b\u9762\u8fdb ImageReader,\u53ea\u7ed9\u622a\u56fe\u548c\u89c6\u89c9\u5b9a\u4f4d\u7528\u3002
 *
 * \u4e24\u5757\u663e\u793a:\u624b\u673a\u7248\u6807\u7b7e\u6302\u5728\u4e0e\u4e3b\u5c4f\u4e00\u6837\u5927\u7684\u90a3\u5757\u4e0a;\u684c\u9762\u7248\u6807\u7b7e\u6302\u5728\u684c\u9762\u89c6\u53e3\u5927\u5c0f\u7684\u90a3\u5757\u4e0a\u3002\u6bcf\u5757\u90fd\u53ea\u5728\u6709\u6807\u7b7e\u8981\u7528\u65f6\u624d\u5efa
 * (\u684c\u9762\u7248\u662f\u9ed8\u8ba4,\u6240\u4ee5\u5efa\u5bbf\u4e3b\u65f6\u5148\u5efa\u5b83;\u5efa\u4e0d\u8d77\u6765\u5c31\u7528\u624b\u673a\u90a3\u5757),\u4e0d\u767d\u5efa\u3001\u767d\u62c6\u663e\u793a;
 * \u9875\u9762\u6309 1 CSS \u50cf\u7d20\u5bf9 1 \u50cf\u7d20\u753b,\u622a\u56fe\u6e05\u695a\u3001\u5750\u6807\u4e0d\u88ab\u538b\u7f29\u3002\u540c\u4e00\u65f6\u95f4\u53ea\u6302\u4e00\u4e2a\u89c6\u56fe,[width]\u3001[height]\u3001\u622a\u56fe\u90fd\u6309\u5b83\u6240\u5728\u7684\u90a3\u5757\u3002
 *
 * \u6784\u9020\u3001attach/detach\u3001close \u90fd\u5728\u4e3b\u7ebf\u7a0b\u8c03\u7528\u3002
 */
class WebHost(private val context: Context, widthPx: Int, heightPx: Int, densityDpi: Int) : Closeable {
    /** \u4e00\u5757\u79c1\u6709\u663e\u793a\u53ca\u5176\u4e0a\u7684\u7a97\u53e3\u3001\u5e27\u3002 */
    private inner class Layer(val width: Int, val height: Int, dpi: Int, name: String) {
        val reader: ImageReader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 3)
        val virtualDisplay: VirtualDisplay
        val container: FrameLayout
        val mode: HostMode
        var presentation: Presentation? = null
        var windowManager: WindowManager? = null

        // pendingImage/copyScheduled/lastCopyAt/scratch \u53ea\u5728\u5e27\u7ebf\u7a0b\u4e0a\u52a8;frame \u7531 frameLock \u4fdd\u62a4,\u622a\u56fe\u4ece\u4efb\u610f\u7ebf\u7a0b\u8bfb
        val frameLock = Any()
        var frame: Bitmap? = null
        var pendingImage: Image? = null
        var copyScheduled = false
        var lastCopyAt = 0L
        var scratch: ByteBuffer? = null

        init {
            var vd: VirtualDisplay? = null
            var addedWindow: View? = null
            try {
                reader.setOnImageAvailableListener({ r -> onFrame(r) }, frameHandler)
                val dm = context.getSystemService(DisplayManager::class.java)
                // flags=0:\u79c1\u6709\u663e\u793a,\u53ea\u6709\u672c App \u80fd\u5f80\u4e0a\u653e\u5185\u5bb9
                vd = dm.createVirtualDisplay(name, width, height, dpi, reader.surface, 0)
                    ?: error("createVirtualDisplay returned null")
                val display = vd.display
                var chosen = HostMode.Detached
                var box = showPresentation(display)?.also { chosen = HostMode.Presentation }
                if (box == null) box = addWindow(display)?.also {
                    chosen = HostMode.WindowManager
                    addedWindow = it
                }
                if (box == null) {
                    Log.w(TAG, "web tabs run detached: pages may not fully render")
                    box = FrameLayout(context).apply { layoutParams = ViewGroup.LayoutParams(width, height) }
                }
                virtualDisplay = vd
                container = box
                mode = chosen
                // \u89c6\u56fe\u6302\u5728\u54ea\u4e2a\u5bbf\u4e3b\u4e0a,\u4ece\u5b83\u7684\u7236\u5bb9\u5668\u5c31\u80fd\u627e\u56de\u6765(\u6362\u7248\u672c\u65f6\u636e\u6b64\u6362\u663e\u793a)
                box.tag = this@WebHost
            } catch (e: Throwable) {
                reader.setOnImageAvailableListener(null, null)
                presentation?.let { p -> runCatching { p.dismiss() } }
                addedWindow?.let { w -> runCatching { windowManager?.removeViewImmediate(w) } }
                vd?.release()
                reader.close()
                throw e
            }
            Log.i(TAG, "web host $name on display ${virtualDisplay.display.displayId} mode=$mode ${width}x$height@$dpi")
        }

        val displayId: Int get() = virtualDisplay.display.displayId

        private fun showPresentation(display: Display): FrameLayout? {
            var p: Presentation? = null
            return try {
                p = Presentation(context, display)
                val c = FrameLayout(p.context)
                p.setContentView(c)
                p.show()
                presentation = p
                c
            } catch (e: Exception) {
                Log.w(TAG, "Presentation on private display failed, trying WindowManager", e)
                runCatching { p?.dismiss() }
                null
            }
        }

        private fun addWindow(display: Display): FrameLayout? {
            // createWindowContext \u662f\u5b89\u5353 11 \u8d77\u624d\u6709\u7684;\u66f4\u65e9\u7684\u7cfb\u7edf\u9000\u56de\u6ca1\u6709\u5bbf\u4e3b\u7684 WebView(\u7167\u5e38\u6e32\u67d3\u3001\u622a\u56fe)\u3002
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
            return try {
                val wctx = context.createDisplayContext(display)
                    .createWindowContext(WindowManager.LayoutParams.TYPE_PRIVATE_PRESENTATION, null)
                val wm = wctx.getSystemService(WindowManager::class.java)
                val c = FrameLayout(wctx)
                val lp = WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_PRIVATE_PRESENTATION,
                    0,
                    PixelFormat.OPAQUE,
                )
                wm.addView(c, lp)
                windowManager = wm
                c
            } catch (e: Exception) {
                Log.w(TAG, "WindowManager on private display failed, falling back to detached WebView", e)
                null
            }
        }

        fun copy(): Bitmap? = synchronized(frameLock) { frame?.let { Bitmap.createBitmap(it, 0, 0, width, height) } }

        /** \u5e27\u7ebf\u7a0b\u5df2\u505c\u4e4b\u540e\u8c03\u3002 */
        fun release() {
            reader.setOnImageAvailableListener(null, null)
            pendingImage?.close()
            pendingImage = null
            presentation?.let { p -> runCatching { p.dismiss() } }
            container.removeAllViews()
            windowManager?.let { wm -> runCatching { wm.removeViewImmediate(container) } }
            virtualDisplay.release()
            reader.close()
            synchronized(frameLock) {
                frame?.recycle()
                frame = null
            }
        }

        // \u6bcf\u6765\u4e00\u5e27\u53ea\u7559\u6700\u65b0\u4e00\u5f20,\u81f3\u591a\u6bcf 100 \u6beb\u79d2\u62f7\u4e00\u6b21;\u9759\u6001\u9875\u9762\u4e0d\u518d\u51fa\u65b0\u5e27,\u538b\u7740\u7684\u6700\u540e\u4e00\u5e27\u4e5f\u4f1a\u88ab\u62f7\u4e0b
        private fun onFrame(r: ImageReader) {
            try {
                val image = r.acquireLatestImage() ?: return
                pendingImage?.close()
                pendingImage = image
                if (!copyScheduled) {
                    copyScheduled = true
                    val wait = (FRAME_INTERVAL_MS - (SystemClock.uptimeMillis() - lastCopyAt)).coerceAtLeast(0)
                    frameHandler.postDelayed(::copyPending, wait)
                }
            } catch (e: Throwable) {
                Log.w(TAG, "frame acquire failed", e)
            }
        }

        private fun copyPending() {
            copyScheduled = false
            val image = pendingImage ?: return
            pendingImage = null
            try {
                val plane = image.planes[0]
                // \u884c\u5c3e\u53ef\u80fd\u6709\u5bf9\u9f50\u586b\u5145:\u4f4d\u56fe\u6309\u884c\u8de8\u5ea6\u5206\u914d\u4e00\u6b21\u53cd\u590d\u7528,\u622a\u56fe\u65f6\u518d\u88c1\u5230\u663e\u793a\u5bbd\u5ea6
                val stridePx = plane.rowStride / plane.pixelStride
                synchronized(frameLock) {
                    val cur = frame
                    val target = if (cur != null && cur.width == stridePx && cur.height == image.height) cur
                    else Bitmap.createBitmap(stridePx, image.height, Bitmap.Config.ARGB_8888).also { cur?.recycle() }
                    val src = plane.buffer.apply { rewind() }
                    val needed = target.byteCount
                    if (src.remaining() >= needed) target.copyPixelsFromBuffer(src)
                    else {
                        // \u6700\u540e\u4e00\u884c\u53ef\u80fd\u4e0d\u5e26\u586b\u5145,\u7f13\u51b2\u6bd4\u6574\u5757\u4f4d\u56fe\u77ed:\u5148\u57ab\u8fdb\u4e00\u5757\u7b49\u957f\u7684\u7f13\u51b2
                        val s = scratch?.takeIf { it.capacity() == needed } ?: ByteBuffer.allocateDirect(needed).also { scratch = it }
                        s.clear()
                        s.put(src)
                        s.rewind()
                        target.copyPixelsFromBuffer(s)
                    }
                    frame = target
                }
                lastCopyAt = SystemClock.uptimeMillis()
            } catch (e: Throwable) {
                Log.w(TAG, "frame copy failed", e)
            } finally {
                image.close()
            }
        }
    }

    private val phoneWidth = widthPx
    private val phoneHeight = heightPx
    private val phoneDpi = densityDpi
    private val frameThread: HandlerThread
    private val frameHandler: Handler
    private var phone: Layer? = null
    private var desktop: Layer? = null
    private var phoneFailed = false
    private var desktopFailed = false
    @Volatile private var active: Layer

    /** \u5f53\u524d\u6302\u7740\u7684\u90a3\u5757\u663e\u793a(\u4e5f\u5c31\u662f\u7f51\u9875\u89c6\u53e3)\u7684\u50cf\u7d20\u5c3a\u5bf8\u3002 */
    val width: Int get() = active.width
    val height: Int get() = active.height
    /** \u5f53\u524d\u6302\u7740\u7684\u90a3\u5757\u663e\u793a\u7684 id \u4e0e\u6302\u6cd5\u3002 */
    val displayId: Int get() = active.displayId
    val mode: HostMode get() = active.mode

    /** [close] \u4e4b\u540e\u4e3a true:\u4e0d\u80fd\u518d\u5f80\u4e0a\u6302\u89c6\u56fe\u3002 */
    @Volatile var closed: Boolean = false
        private set

    init {
        checkMain()
        frameThread = HandlerThread("orbit-web-frames").apply { start() }
        frameHandler = Handler(frameThread.looper)
        // \u65b0\u6807\u7b7e\u9ed8\u8ba4\u684c\u9762\u7248:\u5148\u5efa\u684c\u9762\u90a3\u5757;\u5efa\u4e0d\u8d77\u6765\u518d\u5efa\u624b\u673a\u90a3\u5757,\u4e24\u5757\u90fd\u4e0d\u884c\u5c31\u629b\u51fa(\u8c03\u7528\u65b9\u53ea\u7ed9\u624b\u673a\u754c\u9762)
        active = try {
            desktopLayer() ?: Layer(widthPx, heightPx, densityDpi, PHONE_NAME).also { phone = it }
        } catch (e: Throwable) {
            frameThread.quitSafely()
            frameThread.join()
            throw e
        }
    }

    /**
     * \u628a\u6807\u7b7e\u7684\u89c6\u56fe\u653e\u8fdb\u5bbf\u4e3b\u7a97\u53e3,\u66ff\u6362\u5df2\u6302\u7684\u90a3\u4e2a\u3002[desktop] \u4e3a true \u65f6\u6302\u5230\u684c\u9762\u89c6\u53e3\u90a3\u5757\u663e\u793a\u4e0a(\u5efa\u4e0d\u8d77\u6765\u5c31\u6302\u624b\u673a\u90a3\u5757);
     * \u9ed8\u8ba4\u6309\u8fd9\u4e2a\u6807\u7b7e\u73b0\u5728\u7528\u7684\u7248\u672c\u3002
     */
    fun attach(tab: WebTab, desktop: Boolean = tab.devtools.wantsDesktopHost(tab.view)) {
        val view = tab.view
        checkMain()
        if (closed) return
        val target = (if (desktop) desktopLayer() ?: phoneLayer() else phoneLayer() ?: desktopLayer()) ?: active
        if (view.parent === target.container) {
            active = target
            return
        }
        (view.parent as? ViewGroup)?.removeView(view)
        for (l in listOfNotNull(phone, this.desktop)) if (l !== target) l.container.removeAllViews()
        target.container.removeAllViews()
        target.container.addView(view, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        active = target
        if (target.mode == HostMode.Detached) layoutDetached(target, view)
    }

    fun detach(view: WebView) {
        checkMain()
        for (l in listOfNotNull(phone, desktop)) if (view.parent === l.container) l.container.removeView(view)
    }

    private fun phoneLayer(): Layer? {
        phone?.let { return it }
        if (phoneFailed) return null
        return try {
            Layer(phoneWidth, phoneHeight, phoneDpi, PHONE_NAME).also { phone = it }
        } catch (e: Throwable) {
            Log.w(TAG, "phone-size web display failed; mobile pages use the desktop-size display", e)
            phoneFailed = true
            null
        }
    }

    private fun desktopLayer(): Layer? {
        desktop?.let { return it }
        if (desktopFailed) return null
        return try {
            Layer(DesktopProfile.HOST_WIDTH, DesktopProfile.HOST_HEIGHT, DesktopProfile.HOST_DPI, "orbit-web-desktop").also { desktop = it }
        } catch (e: Throwable) {
            Log.w(TAG, "desktop-size web display failed; desktop pages use the phone-size display", e)
            desktopFailed = true
            null
        }
    }

    /** \u663e\u793a\u4e0a\u7684\u6700\u65b0\u4e00\u5e27(\u88c1\u5230\u663e\u793a\u5bbd\u5ea6\u7684\u526f\u672c),\u7ed9\u753b\u4e2d\u753b\u5c0f\u7a97\u7528;\u8fd8\u6ca1\u6709\u753b\u9762\u65f6\u4e3a null\u3002 */
    fun latestFrame(): Bitmap? = active.copy()

    /**
     * \u663e\u793a\u4e0a\u7684\u6700\u65b0\u4e00\u5e27(\u81f3\u591a\u665a\u7ea6 100 \u6beb\u79d2);\u8fd8\u6ca1\u6709\u753b\u51fa\u8fc7\u4efb\u4f55\u4e00\u5e27\u65f6\u4e3a null\u3002
     * PNG \u7f16\u7801\u8981\u51e0\u5341\u6beb\u79d2,\u522b\u5728\u4e3b\u7ebf\u7a0b\u8c03\u3002
     */
    fun latestFramePng(): ByteArray? {
        val bmp = active.copy() ?: return null
        return ByteArrayOutputStream().use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
            bmp.recycle()
            out.toByteArray()
        }
    }

    override fun close() {
        checkMain()
        if (closed) return
        closed = true
        // \u5148\u505c\u5e27\u7ebf\u7a0b,\u4e4b\u540e\u624d\u80fd\u5b89\u5168\u5173\u6389\u5b83\u624b\u91cc\u7684\u56fe\u548c reader
        phone?.reader?.setOnImageAvailableListener(null, null)
        desktop?.reader?.setOnImageAvailableListener(null, null)
        frameThread.quitSafely()
        frameThread.join()
        phone?.release()
        desktop?.release()
    }

    // \u4e0d\u6302\u7a97\u53e3\u65f6\u6ca1\u4eba\u7ed9\u89c6\u56fe\u6392\u7248,\u624b\u52a8\u6309\u663e\u793a\u5c3a\u5bf8\u91cf\u4e00\u6b21
    private fun layoutDetached(l: Layer, view: View) {
        val w = View.MeasureSpec.makeMeasureSpec(l.width, View.MeasureSpec.EXACTLY)
        val h = View.MeasureSpec.makeMeasureSpec(l.height, View.MeasureSpec.EXACTLY)
        l.container.measure(w, h)
        l.container.layout(0, 0, l.width, l.height)
        view.requestLayout()
    }

    private fun checkMain() = check(Looper.myLooper() == Looper.getMainLooper()) { "WebHost must be used on the main thread" }

    companion object {
        private const val TAG = "OrbitWebHost"
        private const val FRAME_INTERVAL_MS = 100L
        private const val PHONE_NAME = "orbit-web"

        /**
         * \u89c6\u56fe\u6240\u5728\u6807\u7b7e\u6362\u4e86\u624b\u673a\u7248/\u684c\u9762\u7248:\u5b83\u82e5\u6b63\u6302\u5728\u67d0\u4e2a\u5bbf\u4e3b\u4e0a,\u5c31\u6362\u5230\u5bf9\u5e94\u5927\u5c0f\u7684\u90a3\u5757\u663e\u793a\u4e0a\u3002\u4e0d\u8bba\u5f53\u521d\u662f\u8c01\u6302\u4e0a\u53bb\u7684\u3002
         * \u4e0d\u5728\u5bbf\u4e3b\u4e0a(\u63a5\u7ba1\u4e2d\u5728\u7528\u6237\u624b\u4e0a\u3001\u5728\u540e\u53f0)\u7684\u4e0d\u52a8,\u4e0b\u6b21\u6302\u4e0a\u65f6\u6309\u7248\u672c\u6302\u3002\u4e3b\u7ebf\u7a0b\u8c03\u7528\u3002
         */
        fun followMode(tab: WebTab) {
            val host = (tab.view.parent as? View)?.tag as? WebHost ?: return
            host.attach(tab)
        }
    }
}
