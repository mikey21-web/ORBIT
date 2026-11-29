package com.orbit.assistant.cap.phone.a11y

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.accessibilityservice.GestureDescription
import android.app.Notification
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Path
import android.os.Build
import android.util.Log
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import com.orbit.assistant.calls.onCallerLabelEvent
import com.orbit.assistant.core.screen.uistate.ScreenEvent
import kotlin.coroutines.resume
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.suspendCancellableCoroutine

/** Orbit \u7684\u65e0\u969c\u788d\u670d\u52a1:\u64cd\u4f5c\u548c\u4e8b\u4ef6\u8f6c\u7ed9\u5f53\u524d\u5df2\u8fde\u63a5\u5b9e\u4f8b,\u4efb\u52a1\u6301\u6709\u65e7\u5b9e\u4f8b\u65f6\u4e5f\u80fd\u5728\u91cd\u8fde\u540e\u6062\u590d\u3002 */
open class ScreenAccessibility : AccessibilityService() {

    private class DisplayEvent(val displayId: Int, val event: AccessibilityEvent)


    override fun onServiceConnected() {
        super.onServiceConnected()
        // \u4e0d\u5c11 App \u628a\u663e\u793a\u7ed3\u679c\u7684\u6587\u5b57\u63a7\u4ef6\u6807\u6210\u300c\u5bf9\u65e0\u969c\u788d\u4e0d\u91cd\u8981\u300d,\u4e0d\u8bfb\u5b83\u4eec\u5c31\u770b\u4e0d\u5230\u7ed3\u679c;\u914d\u7f6e\u6587\u4ef6\u91cc\u5df2\u58f0\u660e,
        // \u8fd9\u91cc\u518d\u6309\u8fd0\u884c\u65f6\u8865\u4e00\u6b21,\u9632\u6b62\u7cfb\u7edf\u6cbf\u7528\u65e7\u7684\u670d\u52a1\u914d\u7f6e
        serviceInfo?.let { info ->
            if (info.flags and AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS == 0) {
                info.flags = info.flags or AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
                serviceInfo = info
            }
        }
        _instance.value = this
        // \u914d\u5bf9\u65f6\u8bfb\u7801\u3001\u5f15\u5bfc\u9875\u6253\u52fe\u90fd\u770b\u5b83;\u8fde\u4e0a\u548c\u65ad\u5f00\u5404\u8bb0\u4e00\u53e5,\u6392\u67e5\u300c\u660e\u660e\u5f00\u7740\u5374\u5f53\u6ca1\u5f00\u300d
        Log.i(TAG, "accessibility service connected")
    }

    override fun onUnbind(intent: Intent?): Boolean {
        Log.i(TAG, "accessibility service unbound")
        clearInstance()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        clearInstance()
        super.onDestroy()
    }

    private fun clearInstance() {
        _instance.compareAndSet(this, null)
        overlayHost?.closeAll()
        overlayHost = null
    }

    private var overlayHost: OverlayHost? = null

    /** \u5728\u7528\u6237\u5c4f\u5e55\u4e0a\u753b\u6d6e\u5c42\u7528\u7684\u5bbf\u4e3b(\u53ea\u5728\u4e3b\u7ebf\u7a0b\u7528);\u670d\u52a1\u65ad\u5f00\u65f6\u5b83\u52a0\u7684\u7a97\u53e3\u4e00\u8d77\u62c6\u6389\u3002 */
    fun overlays(): OverlayHost = overlayHost ?: OverlayHost(this).also { overlayHost = it }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (instance.value !== this) return
        // \u53ea\u6570\u4e3b\u5c4f\u4e0a\u7684\u7528\u6237\u4ea4\u4e92,\u4e0d\u7559\u6587\u5b57\u7b49\u5185\u5bb9;\u56de\u9501\u4e49\u52a1\u636e\u6b64\u5224\u65ad\u7528\u6237\u6709\u6ca1\u6709\u63a5\u7740\u7528\u624b\u673a
        if (event.eventType in MAIN_INTERACTIONS && displayOf(event) == Display.DEFAULT_DISPLAY) mainInteractions.incrementAndGet()
        if (event.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED) windowChanges.tryEmit(Unit)
        if (event.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED || event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            windowGeneration.incrementAndGet()
        }
        val app = application as? com.orbit.assistant.OrbitApp
        // Do not copy local consent fields or privately filled code events into teaching/observers.
        if (app != null && (app.appAccess.sensitiveUi && event.packageName?.toString() == app.packageName ||
                app.phone.smsLogin.isPrivate(event.packageName?.toString()) ||
                app.phone.smsLogin.privateLoginActive && event.eventType == AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED)) return
        val access = app?.appAccess?.current()
        if (access != null && access.denial(event.packageName?.toString()) != null) return
        app?.runningCalls?.onCallerLabelEvent(this, event)
        if (app != null && app.teachReady && app.teach.wantsEvents()) {
            val displayId = displayOf(event)
            if (displayId != Display.INVALID_DISPLAY) {
                com.orbit.assistant.teach.TeachEvents.capture(event, displayId)?.let(app.teach::offer)
            }
        }
        if (event.eventType == AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED && notifications.subscriptionCount.value > 0) {
            val notification = event.parcelableData as? Notification
            val title = notification?.extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()
            val body = notification?.extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()
            val text = listOfNotNull(title, body).joinToString(" ").ifBlank { event.text.joinToString(" ") }
            notifications.tryEmit(ScreenEvent("notification", event.packageName?.toString(), text.take(2_000)))
        }
        // \u6ca1\u4eba\u8ba2\u9605\u5c31\u4e0d\u590d\u5236\u3001\u4e0d\u67e5\u5c4f\u53f7,\u4e8b\u4ef6\u5f88\u5bc6
        if (events.subscriptionCount.value == 0) return
        val displayId = displayOf(event)
        if (displayId == Display.INVALID_DISPLAY) return
        // API 33 \u4ee5\u4e0b\u7cfb\u7edf\u4f1a\u5728\u56de\u8c03\u8fd4\u56de\u540e\u56de\u6536\u4e8b\u4ef6\u5bf9\u8c61,\u8ba2\u9605\u65b9\u5f02\u6b65\u8bfb\u53d6\u524d\u5148\u590d\u5236\u4e00\u4efd
        val copy = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) AccessibilityEvent(event) else @Suppress("DEPRECATION") AccessibilityEvent.obtain(event)
        events.tryEmit(DisplayEvent(displayId, copy))
    }

    override fun onInterrupt() = Unit

    /** \u6307\u5b9a\u5c4f\u4e0a\u7684\u7a97\u53e3;\u8be5\u5c4f\u6ca1\u6709\u7a97\u53e3(\u6216\u4e0d\u5b58\u5728)\u65f6\u4e3a\u7a7a\u5217\u8868\u3002 */
    fun windowsOn(displayId: Int): List<AccessibilityWindowInfo> {
        val service = instance.value ?: return emptyList()
        // getWindowsOnAllDisplays \u662f\u5b89\u5353 11 \u8d77\u624d\u6709\u7684;\u66f4\u65e9\u7684\u7cfb\u7edf\u53ea\u6709\u4e3b\u5c4f\u90a3\u4e00\u4efd getWindows\u3002
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) return service.windowsOnAllDisplays[displayId].orEmpty()
        if (displayId != Display.DEFAULT_DISPLAY) return emptyList()
        @Suppress("DEPRECATION")
        val main = service.windows
        return main.orEmpty()
    }

    /** \u5728\u6307\u5b9a\u5c4f\u4e0a\u6cbf [path] \u505a\u4e00\u6b21\u5355\u6307\u624b\u52bf;\u5b8c\u6210\u8fd4\u56de true,\u88ab\u53d6\u6d88\u6216\u65e0\u6cd5\u4e0b\u53d1\u8fd4\u56de false\u3002 */
    suspend fun gesture(displayId: Int, path: Path, durationMs: Long): Boolean {
        return gesture(displayId, listOf(path), durationMs)
    }

    suspend fun gesture(displayId: Int, paths: List<Path>, durationMs: Long): Boolean =
        dispatch(displayId, paths.map { GestureDescription.StrokeDescription(it, 0, durationMs.coerceAtLeast(1)) })

    /** \u5728\u540c\u4e00\u70b9\u4e0a\u8fde\u70b9 [count] \u4e0b(\u4e00\u6b21\u624b\u52bf\u91cc\u5148\u540e\u51e0\u7b14):\u6bcf\u4e0b\u6309\u4f4f [holdMs],\u4e24\u4e0b\u4e4b\u95f4\u9694 [gapMs]\u3002 */
    suspend fun taps(displayId: Int, x: Float, y: Float, count: Int, holdMs: Long, gapMs: Long): Boolean {
        val at = Path().apply { moveTo(x, y) }
        return dispatch(displayId, (0 until count).map { i -> GestureDescription.StrokeDescription(at, i * (holdMs + gapMs), holdMs.coerceAtLeast(1)) })
    }

    private suspend fun dispatch(displayId: Int, strokes: List<GestureDescription.StrokeDescription>): Boolean {
        val service = instance.value ?: return false
        // \u624b\u52bf\u6307\u5b9a\u5c4f\u8981 Android 11;\u66f4\u65e9\u53ea\u80fd\u5728\u4e3b\u5c4f\u4e0a\u505a
        val builder = GestureDescription.Builder()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) builder.setDisplayId(displayId)
        else if (displayId != Display.DEFAULT_DISPLAY) return false
        val gesture = builder
            .apply { strokes.forEach(::addStroke) }
            .build()
        suspend fun send(): Boolean = suspendCancellableCoroutine { cont ->
            val callback = object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription) {
                    if (cont.isActive) cont.resume(true)
                }

                override fun onCancelled(gestureDescription: GestureDescription) {
                    if (cont.isActive) cont.resume(false)
                }
            }
            if (!service.dispatchGesture(gesture, callback, null) && cont.isActive) cont.resume(false)
        }
        // \u6ce8\u5165\u662f\u5728\u7528\u6237\u5c4f\u5e55\u4e0a\u64cd\u4f5c\u522b\u7684 App,\u4e0d\u662f\u64cd\u4f5c Orbit \u81ea\u5df1\u7684\u6d6e\u5c42;\u6240\u6709\u5355\u70b9\u3001\u53cc\u51fb\u548c\u62d6\u52a8\u7edf\u4e00\u9694\u79bb
        return service.overlayHost?.passInjectedGesturesThrough { send() } ?: send()
    }

    /** \u622a\u4e00\u5f20\u7528\u6237\u5c4f\u5e55(\u4e3b\u5c4f)\u7684\u7ed3\u679c:\u753b\u9762,\u6216\u5c4f\u4e0a\u6709\u9632\u622a\u5c4f\u7a97\u53e3,\u6216\u622a\u4e0d\u5230(\u9519\u8bef\u7801)\u3002 */
    sealed interface MainShot {
        class Ok(val bitmap: Bitmap) : MainShot
        data object Secure : MainShot
        data class Failed(val code: Int) : MainShot
    }

    /**
     * \u622a\u4e00\u5f20\u4e3b\u5c4f(\u7528\u6237\u770b\u7740\u7684\u90a3\u5757\u5c4f,\u5305\u62ec Orbit \u81ea\u5df1\u7684\u6d6e\u5c42:\u8981\u4e0d\u8981\u85cf\u8d77\u6765\u7531\u8c03\u7528\u65b9\u5b9a)\u3002\u7cfb\u7edf\u9650\u5236\u4e24\u6b21\u622a\u56fe\u81f3\u5c11\u9694\u4e00\u4f1a\u513f,
     * \u592a\u5feb\u65f6\u7b49\u4e00\u79d2\u518d\u622a\u4e00\u6b21\u3002\u753b\u9762\u662f\u8f6f\u4ef6\u4f4d\u56fe(\u53ef\u4ee5\u8bfb\u50cf\u7d20\u3001\u7f16\u7801)\u3002
     */
    suspend fun takeMainScreenshot(): MainShot {
        val first = screenshotOnce()
        if (first !is MainShot.Failed || first.code != ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT) return first
        kotlinx.coroutines.delay(SCREENSHOT_INTERVAL_MS)
        return screenshotOnce()
    }

    private suspend fun screenshotOnce(): MainShot = suspendCancellableCoroutine { cont ->
        val service = instance.value
        if (service == null) {
            cont.resume(MainShot.Failed(ERROR_TAKE_SCREENSHOT_NO_ACCESSIBILITY_ACCESS))
            return@suspendCancellableCoroutine
        }
        // takeScreenshot \u662f\u5b89\u5353 11 \u8d77\u624d\u6709\u7684;\u66f4\u65e9\u7684\u7cfb\u7edf\u5f53\u4f5c\u622a\u4e0d\u5230,\u4e0d\u8ba9\u80f6\u56ca\u7684\u622a\u5c4f\u8def\u5f84\u5d29\u6389\u3002
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            cont.resume(MainShot.Failed(ERROR_TAKE_SCREENSHOT_INTERNAL_ERROR))
            return@suspendCancellableCoroutine
        }
        service.takeScreenshot(Display.DEFAULT_DISPLAY, service.mainExecutor, object : TakeScreenshotCallback {
            override fun onSuccess(result: ScreenshotResult) {
                val shot = runCatching {
                    result.hardwareBuffer.use { buffer ->
                        val hw = Bitmap.wrapHardwareBuffer(buffer, result.colorSpace) ?: return@runCatching null
                        hw.copy(Bitmap.Config.ARGB_8888, false).also { hw.recycle() }
                    }
                }.getOrNull()
                if (cont.isActive) cont.resume(shot?.let(MainShot::Ok) ?: MainShot.Failed(ERROR_TAKE_SCREENSHOT_INTERNAL_ERROR))
            }

            override fun onFailure(errorCode: Int) {
                // \u5c4f\u4e0a\u6709\u9632\u622a\u5c4f\u7a97\u53e3:\u5b89\u5353 14 \u8d77\u6709\u4e13\u95e8\u7684\u9519\u8bef\u7801;\u66f4\u65e9\u7684\u7cfb\u7edf\u622a\u51fa\u6765\u662f\u9ed1\u7684,\u7531\u8c03\u7528\u65b9\u770b\u753b\u9762\u5224\u65ad
                val secure = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && errorCode == ERROR_TAKE_SCREENSHOT_SECURE_WINDOW
                if (cont.isActive) cont.resume(if (secure) MainShot.Secure else MainShot.Failed(errorCode))
            }
        })
    }

    /**
     * \u53d1\u751f\u5728\u6307\u5b9a\u5c4f\u4e0a\u7684\u65e0\u969c\u788d\u4e8b\u4ef6\u3002\u901a\u9053\u8de8\u5b9e\u4f8b\u4fdd\u7559,\u53ea\u6709\u5f53\u524d\u8fde\u63a5\u7684\u670d\u52a1\u53d1\u5e03\u4e8b\u4ef6\u3002
     */
    fun eventsFor(displayId: Int): Flow<AccessibilityEvent> =
        events.filter { it.displayId == displayId }.map { it.event }

    fun notificationEvents(): Flow<ScreenEvent> = notifications

    /** \u7a97\u53e3\u53d8\u4e86\u7684\u4fe1\u53f7(\u89c1 [windowChanges]);\u901a\u9053\u8de8\u670d\u52a1\u5b9e\u4f8b\u4fdd\u7559\u3002 */
    fun windowChanges(): Flow<Unit> = windowChanges

    /**
     * \u4e8b\u4ef6\u6240\u5728\u7684\u5c4f\u3002API 33 \u8d77\u4e8b\u4ef6\u81ea\u5e26\u5c4f\u53f7;\u66f4\u65e9\u7684\u7cfb\u7edf\u6309\u4e8b\u4ef6\u7684\u7a97\u53e3\u53f7\u53bb\u5404\u5c4f\u7a97\u53e3\u91cc\u627e,
     * \u627e\u4e0d\u5230(\u5982\u6ca1\u6709\u7a97\u53e3\u53f7\u7684\u901a\u77e5\u7c7b\u4e8b\u4ef6)\u5c31\u4e22\u5f03\u3002
     */
    private fun displayOf(event: AccessibilityEvent): Int {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return event.displayId
        val windowId = event.windowId
        if (windowId == -1) return Display.INVALID_DISPLAY
        // \u5b89\u5353 11 \u8d77\u624d\u6709\u300c\u5404\u5c4f\u7684\u7a97\u53e3\u300d;\u66f4\u65e9\u7684\u7cfb\u7edf\u53ea\u6709\u4e3b\u5c4f\u4e00\u4efd,\u53ea\u5728\u4e3b\u5c4f\u91cc\u627e\u3002
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            @Suppress("DEPRECATION")
            val main = windows
            return if (main.any { it.id == windowId }) Display.DEFAULT_DISPLAY else Display.INVALID_DISPLAY
        }
        val all = windowsOnAllDisplays
        for (i in 0 until all.size()) {
            if (all.valueAt(i).any { it.id == windowId }) return all.keyAt(i)
        }
        return Display.INVALID_DISPLAY
    }

    companion object {
        private const val EVENT_BUFFER = 64
        /** \u4e24\u6b21\u622a\u56fe\u4e4b\u95f4\u7cfb\u7edf\u8981\u6c42\u7684\u95f4\u9694(\u5b89\u5353\u539f\u7248\u662f\u4e00\u79d2)\u3002 */
        private const val SCREENSHOT_INTERVAL_MS = 1_000L

        // \u4fdd\u6301\u70ed\u6d41:\u8c03\u7528\u65b9\u7528 UNDISPATCHED \u5148\u8ba2\u9605\u518d\u64cd\u4f5c,\u4e0d\u8981\u56e0\u670d\u52a1\u5207\u6362\u5f15\u5165\u5f02\u6b65\u8ba2\u9605\u7a97\u53e3\u3002
        // \u4e8b\u4ef6\u53ea\u4f5c\u89c2\u5bdf\u7528,\u8ba2\u9605\u65b9\u5904\u7406\u4e0d\u8fc7\u6765\u65f6\u4e22\u6700\u65e7\u7684,\u4e0d\u963b\u585e\u7cfb\u7edf\u56de\u8c03
        private val events = MutableSharedFlow<DisplayEvent>(
            extraBufferCapacity = EVENT_BUFFER,
            onBufferOverflow = BufferOverflow.DROP_OLDEST,
        )
        /** \u7a97\u53e3\u53d8\u4e86(\u52a0\u4e0a\u3001\u62ff\u6389\u3001\u632a\u52a8,\u5305\u62ec\u8f93\u5165\u6cd5\u5f39\u51fa\u6536\u8d77):\u53ea\u662f\u4e2a\u4fe1\u53f7,\u8ba2\u9605\u65b9\u81ea\u5df1\u53bb\u8bfb\u7a97\u53e3\u3002 */
        private val windowChanges = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
        private val windowGeneration = java.util.concurrent.atomic.AtomicLong()

        /** \u7a97\u53e3\u6bcf\u52a0\u4e0a\u3001\u62ff\u6389\u3001\u6362\u9875\u4e00\u6b21\u5c31\u52a0\u4e00(\u4efb\u4f55\u5c4f\u4e0a\u7684\u90fd\u7b97);\u53ea\u7528\u6765\u5224\u65ad\u300c\u7a97\u53e3\u81ea\u4e0a\u6b21\u4ee5\u6765\u53d8\u6ca1\u53d8\u300d,\u503c\u672c\u8eab\u6ca1\u6709\u542b\u4e49\u3002 */
        fun windowGeneration(): Long = windowGeneration.get()

        /** \u4e3b\u5c4f\u4e0a\u7528\u6237\u52a8\u8fc7\u624b\u7684\u6b21\u6570(\u70b9\u51fb\u3001\u957f\u6309\u3001\u6eda\u52a8\u3001\u6539\u5b57\u3001\u89e6\u6478\u5f00\u59cb);\u4e0d\u7559\u4e8b\u4ef6\u5185\u5bb9,\u53ea\u6570\u6b21\u6570\u3002 */
        private val mainInteractions = java.util.concurrent.atomic.AtomicLong()
        private val MAIN_INTERACTIONS = setOf(
            AccessibilityEvent.TYPE_VIEW_CLICKED, AccessibilityEvent.TYPE_VIEW_LONG_CLICKED,
            AccessibilityEvent.TYPE_VIEW_SCROLLED, AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED,
            AccessibilityEvent.TYPE_TOUCH_INTERACTION_START,
        )

        /** \u4e3b\u5c4f\u4ea4\u4e92\u7684\u5f53\u524d\u8ba1\u6570;\u53ea\u7528\u6765\u5224\u65ad\u300c\u81ea\u4e0a\u6b21\u4ee5\u6765\u7528\u6237\u52a8\u6ca1\u52a8\u8fc7\u4e3b\u5c4f\u300d,\u503c\u672c\u8eab\u6ca1\u6709\u542b\u4e49\u3002 */
        fun mainInteractionCount(): Long = mainInteractions.get()
        private val notifications = MutableSharedFlow<ScreenEvent>(
            extraBufferCapacity = EVENT_BUFFER,
            onBufferOverflow = BufferOverflow.DROP_OLDEST,
        )

        private const val TAG = "OrbitA11y"
        private val _instance = MutableStateFlow<ScreenAccessibility?>(null)
        /** \u5df2\u8fde\u63a5\u7684\u670d\u52a1\u5b9e\u4f8b;\u670d\u52a1\u672a\u5f00\u542f\u6216\u5df2\u65ad\u5f00\u65f6\u4e3a null\u3002 */
        val instance: StateFlow<ScreenAccessibility?> = _instance.asStateFlow()
    }
}
