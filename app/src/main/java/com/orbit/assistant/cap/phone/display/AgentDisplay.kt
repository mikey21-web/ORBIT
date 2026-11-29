package com.orbit.assistant.cap.phone.display

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import com.orbit.assistant.shell.IOrbitShell
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.ByteArrayOutputStream

/**
 * Agent \u4e13\u7528\u7684\u865a\u62df\u5c4f\u3002\u753b\u9762\u8f93\u51fa\u5230\u672c\u8fdb\u7a0b\u7684 ImageReader,\u622a\u56fe\u4e0d\u4f9d\u8d56\u65e0\u969c\u788d\u622a\u56fe\u63a5\u53e3\u3002
 * \u5e27\u5904\u7406\u9650\u901f\u5230 ≤10 \u5e27/\u79d2:\u6765\u5e27\u65f6\u82e5\u79bb\u4e0a\u6b21\u5904\u7406\u4e0d\u8db3 100ms \u5c31\u5ef6\u540e\u5230\u671f\u518d\u53d6\u6700\u65b0\u4e00\u5e27,
 * \u671f\u95f4\u65e7\u5e27\u7531 acquireLatestImage \u4e22\u5f03\u3002
 */
class AgentDisplay(
    private val shell: IOrbitShell,
    @Volatile private var bufferWidth: Int,
    @Volatile private var bufferHeight: Int,
    private var dpi: Int,
    private val displayManager: DisplayManager,
) {
    private val thread = HandlerThread("agent-display").apply { start() }
    private val handler = Handler(thread.looper)
    private var reader = ImageReader.newInstance(bufferWidth, bufferHeight, PixelFormat.RGBA_8888, 2)

    val displayId: Int

    // ImageReader \u4f7f\u7528\u5f53\u524d\u7f13\u51b2\u533a\u7684\u7269\u7406\u5c3a\u5bf8;\u5e94\u7528\u7684\u903b\u8f91\u5750\u6807\u968f\u865a\u62df\u5c4f\u65cb\u8f6c,\u4e0e\u4e3b\u5c4f\u7684\u65b9\u5411\u65e0\u5173\u3002
    private val geometry get() = DisplayFrameGeometry(bufferWidth, bufferHeight,
        displayManager.getDisplay(displayId)?.rotation ?: Surface.ROTATION_0)
    val width: Int get() = geometry.width
    val height: Int get() = geometry.height

    private val _frames = MutableStateFlow<Bitmap?>(null)
    /** \u5b9e\u65f6\u753b\u9762:\u9650\u901f ≤10 \u5e27/\u79d2,\u666e\u901a\u9884\u89c8\u77ed\u8fb9 ≤360\uff0c\u53cc\u680f\u8c03\u6574\u865a\u62df\u5c4f\u540e\u77ed\u8fb9 ≤720\u3002 */
    val frames: StateFlow<Bitmap?> = _frames.asStateFlow()

    private val frameLock = Any()
    private var fullFrame: Bitmap? = null // \u5e26\u884c\u586b\u5145\u7684\u6574\u5e27,\u5bbd = rowStride / pixelStride
    private var hasFrame = false
    private var frameGeometry = DisplayFrameGeometry(bufferWidth, bufferHeight, Surface.ROTATION_0)
    private var lastProcessedAt = 0L
    private var pending = false
    /** \u865a\u62df\u5c4f\u751f\u4ea7\u8005\u7684\u5355\u8c03\u65f6\u949f\u7eb3\u79d2\u65f6\u95f4\u6233\uff0c\u4e0e\u6574\u5e27\u548c\u7f29\u7565\u5e27\u4e00\u8d77\u5728 frameLock \u4e0b\u53d1\u5e03\u3002 */
    private var frameTimestampNanos = 0L
    @Volatile private var released = false

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private var previewLimit = 360
    internal val previewWidth get() = geometry.let { it.previewSize(it.previewWidth(previewLimit)).first }
    internal val previewHeight get() = geometry.let { it.previewSize(it.previewWidth(previewLimit)).second }

    private val process = Runnable {
        pending = false
        lastProcessedAt = SystemClock.uptimeMillis()
        processLatest()
    }

    init {
        val id = try {
            shell.createDisplay(reader.surface, bufferWidth, bufferHeight, dpi)
        } catch (t: Throwable) {
            closeLocal()
            throw t
        }
        if (id < 0) {
            closeLocal()
            throw IllegalStateException("createDisplay failed")
        }
        displayId = id
        reader.setOnImageAvailableListener({ schedule() }, handler)
        // \u5efa\u5c4f\u671f\u95f4\u53ef\u80fd\u5df2\u7ecf\u6709\u5e27\u6392\u8fdb\u6765;\u5148\u6709\u6b63\u786e\u7684\u5c4f\u53f7,\u518d\u5904\u7406\u8fd9\u4e9b\u5e27\u3002
        handler.post { schedule() }
    }

    /** \u5728\u5e27\u7ebf\u7a0b\u4e0a\u6362\u63a5\u6536\u5668\uff0c\u4fdd\u6301\u540c\u4e00 displayId \u548c\u5e94\u7528\u4efb\u52a1\uff1b\u5931\u8d25\u65f6\u7ee7\u7eed\u4f7f\u7528\u65e7\u753b\u9762\u3002 */
    suspend fun resize(newWidth: Int, newHeight: Int, newDpi: Int): Boolean = kotlin.coroutines.suspendCoroutine { continuation ->
        if (released) { continuation.resumeWith(Result.success(false)); return@suspendCoroutine }
        val posted = handler.post {
            if (released) { continuation.resumeWith(Result.success(false)); return@post }
            val target = geometry.resized(newWidth, newHeight)
            if (bufferWidth == target.bufferWidth && bufferHeight == target.bufferHeight && dpi == newDpi) {
                continuation.resumeWith(Result.success(true)); return@post
            }
            var next: ImageReader? = null
            val resized = try {
                next = ImageReader.newInstance(target.bufferWidth, target.bufferHeight, PixelFormat.RGBA_8888, 2)
                if (!shell.resizeDisplay(displayId, next.surface, target.bufferWidth, target.bufferHeight, newDpi)) false else {
                    reader.setOnImageAvailableListener(null, null)
                    reader.close()
                    synchronized(frameLock) {
                        previewLimit = 720
                        bufferWidth = target.bufferWidth
                        bufferHeight = target.bufferHeight
                        dpi = newDpi
                        fullFrame?.recycle()
                        fullFrame = null
                        hasFrame = false
                        frameTimestampNanos = 0L
                        _frames.value = null
                    }
                    reader = next
                    next = null
                    reader.setOnImageAvailableListener({ schedule() }, handler)
                    schedule()
                    true
                }
            } catch (_: Exception) { false }
            finally { next?.close() }
            continuation.resumeWith(Result.success(resized))
        }
        if (!posted) continuation.resumeWith(Result.success(false))
    }

    private fun schedule() {
        if (pending || released) return
        pending = true
        val wait = lastProcessedAt + FRAME_INTERVAL_MS - SystemClock.uptimeMillis()
        if (wait > 0) handler.postDelayed(process, wait) else handler.post(process)
    }

    private fun processLatest() {
        if (released) return
        val image = try {
            reader.acquireLatestImage()
        } catch (t: Throwable) {
            // \u6ca1\u62ff\u5230\u65b0\u5e27\u65f6\u6cbf\u7528\u73b0\u6709null/\u65b0\u9c9c\u5ea6\u4fdd\u62a4;\u7559\u4e0b\u53d6\u5e27\u5931\u8d25\u8bc1\u636e,\u4e0d\u628a\u65e7\u5e27\u5f53\u65b0\u5e27\u3002
            Log.w(TAG, "acquireLatestImage failed: ${t.javaClass.simpleName}", t)
            null
        } ?: return
        try {
            val plane = image.planes[0]
            val strideWidth = plane.rowStride / plane.pixelStride
            val capturedGeometry = geometry
            synchronized(frameLock) {
                var bmp = fullFrame
                if (bmp == null || bmp.width != strideWidth) {
                    bmp?.recycle()
                    bmp = Bitmap.createBitmap(strideWidth, bufferHeight, Bitmap.Config.ARGB_8888)
                    fullFrame = bmp
                }
                bmp!!.copyPixelsFromBuffer(plane.buffer.rewind())
                hasFrame = true
                // \u9650\u901f\u6216\u7ebf\u7a0b\u8c03\u5ea6\u4f1a\u5ef6\u540e\u6d88\u8d39\uff0c\u4e0d\u80fd\u628a\u590d\u5236\u4f4d\u56fe\u7684\u65f6\u523b\u8bb0\u6210\u5e27\u65f6\u523b\u3002
                frameTimestampNanos = image.timestamp
                frameGeometry = capturedGeometry
                _frames.value = uprightDisplayFrame(bmp, capturedGeometry, capturedGeometry.previewWidth(previewLimit), paint)
            }
        } finally {
            image.close()
        }
    }

    /** \u6700\u65b0\u4e00\u5e27\u7684\u6574\u5e45 PNG;\u8fd8\u6ca1\u6536\u5230\u753b\u9762\u65f6\u8fd4\u56de null\u3002 */
    fun latestFramePng(): ByteArray? {
        val crop = latestFrameBitmap() ?: return null
        return try {
            ByteArrayOutputStream().also { crop.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        } finally {
            crop.recycle()
        }
    }

    /** \u6700\u65b0\u5df2\u53d1\u5e03\u5e27\u7684\u5355\u8c03\u65f6\u949f\u7eb3\u79d2\u65f6\u95f4\u6233\u3002 */
    fun lastFrameAt(): Long? = synchronized(frameLock) {
        frameTimestampNanos.takeIf { !released && it > 0 }
    }

    /** OCR \u4f7f\u7528\u539f\u59cb\u5c3a\u5bf8\u7684\u753b\u9762\u526f\u672c\uff0c\u907f\u514d PNG \u7f16\u7801\u548c\u89e3\u7801\uff1b\u8c03\u7528\u65b9\u8d1f\u8d23 recycle\u3002 */
    fun latestFrameBitmap(): Bitmap? = synchronized(frameLock) {
        val bmp = fullFrame
        if (!hasFrame || bmp == null) null else uprightDisplayFrame(bmp, frameGeometry, paint = paint)
    }

    fun release() {
        if (released) return
        released = true
        runCatching { shell.releaseDisplay(displayId) }
        closeLocal()
        _frames.value = null
    }

    private fun closeLocal() {
        released = true
        handler.removeCallbacks(process)
        // \u5728\u5e27\u7ebf\u7a0b\u4e0a\u6536\u5c3e,\u907f\u514d\u4e0e\u6b63\u5728\u5904\u7406\u7684\u5e27\u5e76\u53d1
        handler.post {
            reader.close()
            synchronized(frameLock) {
                fullFrame?.recycle()
                fullFrame = null
                hasFrame = false
            }
        }
        thread.quitSafely()
    }

    private companion object {
        const val TAG = "AgentDisplay"
        const val FRAME_INTERVAL_MS = 100L
    }
}
