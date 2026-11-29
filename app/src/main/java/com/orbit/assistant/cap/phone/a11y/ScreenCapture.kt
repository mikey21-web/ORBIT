package com.orbit.assistant.cap.phone.a11y

import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import com.orbit.assistant.core.screen.uistate.OpenedElsewhere
import com.orbit.assistant.core.screen.uistate.ScreenCheck
import com.orbit.assistant.core.screen.uistate.ScreenDiagnosis
import com.orbit.assistant.core.screen.uistate.ScreenEvent
import com.orbit.assistant.core.screen.uistate.ScreenFacts
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import com.orbit.assistant.core.screen.uistate.VisibleTextLine
import com.orbit.assistant.core.screen.visual.FrameGrid
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * \u8bfb\u5c4f / \u622a\u56fe / \u754c\u9762\u4e8b\u4ef6:\u628a Agent \u865a\u62df\u5c4f\u8bfb\u6210\u5feb\u7167\u4e0e\u6587\u5b57,\u622a\u5e27,\u76d1\u89c6\u754c\u9762\u4e8b\u4ef6\u3002
 * \u5171\u4eab [AndroidScreen] \u7684\u5b57\u6bb5\u4e0e\u65b9\u6cd5\u7ecf [screen] \u540e\u5411\u5f15\u7528\u8bbf\u95ee\u3002
 */
internal class ScreenCapture(private val screen: AndroidScreen) {

    internal fun windows() = screen.a11y.windowsOn(screen.displayId)
    /**
     * \u5e94\u7528\u8bbf\u95ee\u7684\u7a97\u53e3\u63a2\u9488:\u5c4f\u4e0a\u5404 App \u7a97\u53e3\u7684\u5f52\u5c5e,\u53ea\u8bfb\u6839\u8282\u70b9\u7684\u5305\u540d\u3001\u4e0d\u8bfb\u5185\u5bb9\u3002\u8bfb\u4e0d\u5230\u6839\u8282\u70b9\u7684\u90a3\u4e00\u9879\u4e3a null(\u5f52\u5c5e\u672a\u77e5);
     * \u6ca1\u6709 App \u7a97\u53e3\u65f6\u662f\u6700\u4e0a\u9762\u4efb\u52a1\u7684 App,\u4e5f\u6ca1\u6709\u5c31\u662f\u7a7a\u5c4f(\u7a7a\u5217\u8868)\u3002\u89c4\u5219\u548c\u8bfb\u5c4f\u7ed3\u679c\u91cc\u7684\u7a97\u53e3\u5f52\u5c5e\u4e00\u81f4\u3002
     */
    suspend fun accessPackages(): List<String?> = withContext(Dispatchers.IO) {
        if (!screen.hasDisplay) return@withContext emptyList()
        val packages = windows().filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            .map { it.root?.packageName?.toString() }
        packages.ifEmpty { listOfNotNull(foregroundTaskPackage()) }
    }

    internal fun read() = ScreenReader.read(windows(), screen.screenWidth, screen.screenHeight)
    internal fun treeHash() = ScreenReader.hash(windows())

    /** \u663e\u5f0f\u4f7f\u7528\u7cfb\u7edf\u547d\u4ee4\u6216\u4e8b\u4ef6\u5de5\u5177\u65f6\u6309\u9700\u5efa\u5c4f;\u666e\u901a\u4efb\u52a1\u7b49\u5230\u7b2c\u4e00\u6b21\u6253\u5f00 App \u624d\u5efa\u3002 */
    suspend fun ensureDisplay() { screen.display.get() }

    // ---------- \u8bfb\u5c4f ----------

    suspend fun snapshot(): ScreenSnapshot = capture(register = true)

    // \u4e0d\u8fdb\u7f16\u53f7\u767b\u8bb0\u8868:\u6a21\u578b\u624b\u91cc\u6700\u65b0\u7684 ref \u4ecd\u7136\u6709\u6548
    suspend fun peek(): ScreenSnapshot = capture(register = false)

    /** Device-local SMS verification needs the exact IDs, including IDs on labelled buttons. */
    internal suspend fun smsSnapshot(register: Boolean): ScreenSnapshot =
        capture(register, fullResourceIds = true)

    internal suspend fun capture(register: Boolean, fullResourceIds: Boolean = false): ScreenSnapshot = withContext(Dispatchers.IO) {
        if (!screen.hasDisplay) return@withContext ScreenSnapshot(snapshotId(), null, emptyList(), screen.screenWidth, screen.screenHeight, hasWindow = false)
        // \u4e0a\u4e00\u4e2a\u52a8\u4f5c\u8fc7\u4e86\u4e00\u4f1a\u513f\u624d\u5f00\u5230\u7528\u6237\u4e3b\u5c4f\u4e0a\u7684:\u5148\u632a\u56de\u6765\u518d\u8bfb(\u53ea\u5728\u6a21\u578b\u8981\u8bfb\u7684\u8fd9\u4e00\u5c4f\u4e0a\u505a,\u4e0d\u5728\u5224\u6548\u679c\u7684\u90a3\u4e00\u773c\u91cc\u505a)
        val late = if (register) screen.spill.lateSpill() else null
        val r = read()
        val after = treeHash()
        val foreground = if (r.topPackage == null) foregroundTaskPackage() else null
        val snap = NodeSnapshot(snapshotId(), r.entries)
        if (register) screen.ids.put(snap)
        ScreenSnapshot(
            snapshotId = snap.id,
            packageName = r.topPackage,
            elements = r.entries.map { entry ->
                if (fullResourceIds) entry.element.copy(resourceId = entry.locator.resourceId) else entry.element
            },
            width = screen.screenWidth,
            height = screen.screenHeight,
            changedDuringRead = after != r.hash,
            hasWindow = r.anyAppWindow,
            unreadableApp = foreground,
            windows = r.windows,
            // \u8fd8\u5728\u7b49\u7528\u6237\u5728\u4e3b\u5c4f\u4e0a\u9009:\u7167\u6837\u8bf4\u4e00\u58f0
            opened = late?.opened ?: screen.spill._userPick.value?.let { OpenedElsewhere(it.packageName, it.app, pulledBack = false, picker = true) },
            // \u9ed1\u5e27\u53ea\u8bf4\u660e\u753b\u9762\u4e0d\u53ef\u7528,\u4e0d\u80fd\u636e\u6b64\u58f0\u79f0\u7a97\u53e3\u9632\u622a\u5c4f;\u8bfb\u5c4f\u5143\u7d20\u4ecd\u53ef\u4f5c\u4e3a\u964d\u7ea7\u8def\u5f84\u3002
            captureError = if ((r.anyAppWindow || foreground != null) && frameServable() && screen.frameBlack() == true)
                ScreenDiagnosis.DISPLAY_CAPTURE_UNAVAILABLE else null,
        )
    }

    /**
     * \u7a97\u53e3\u5185\u5bb9\u8bfb\u4e0d\u5230\u65f6(\u5b89\u5168\u7a97\u53e3\u3001\u542f\u52a8\u753b\u9762\u3001\u663e\u793a\u5728\u522b\u5904),\u6309 Agent \u5c4f\u4e0a\u6700\u4e0a\u9762\u7684\u4efb\u52a1\u8ba4\u524d\u53f0\u662f\u54ea\u4e2a App;
     * \u5c4f\u8fd8\u6ca1\u5efa\u3001\u6ca1\u6709\u4efb\u52a1\u6216\u95ee\u4e0d\u5230\u4e3a null\u3002
     */
    internal fun foregroundTaskPackage(): String? {
        if (!screen.hasDisplay) return null
        val task = runCatching { screen.shell.topTaskId(screen.displayId) }.getOrDefault(-1)
        if (task < 0) return null
        return runCatching { screen.shell.packageOfTask(task) }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    /**
     * Orbit \u5c4f\u4e0a\u6700\u4e0a\u9762\u7684\u90a3\u4e2a App(\u5305\u540d\u3001\u4efb\u52a1\u3001\u6240\u5c5e\u7528\u6237),\u6bcf\u6362\u4e00\u4e2a\u7ed9\u4e00\u6b21:\u8ba2\u9605\u65f6\u5148\u7ed9\u4e00\u6b21,\u4e4b\u540e\u7a97\u53e3\u4e00\u53d8(\u5f00\u4e86\u65b0\u9875\u9762\u3001
     * \u4ece\u522b\u7684 App \u91cc\u70b9\u5f00\u4e86\u53e6\u4e00\u4e2a App\u3001\u53e6\u4e00\u4efd\u9876\u4e0a\u6765)\u5c31\u91cd\u8bfb\u3002\u5c4f\u8fd8\u6ca1\u5efa\u3001\u6ca1\u6709\u4efb\u52a1\u65f6\u4e0d\u7ed9\u3002\u5728\u8c03\u7528\u65b9\u7684\u7ebf\u7a0b\u4e0a\u95ee\u5185\u7f6e\u52a9\u624b\u3002
     */
    fun foregroundApps(): Flow<AndroidScreen.TargetApp> = flow {
        emit(Unit)
        emitAll(screen.a11y.windowChanges())
    }.conflate().mapNotNull {
        if (!screen.hasDisplay) return@mapNotNull null
        val task = runCatching { screen.shell.topTaskId(screen.displayId) }.getOrDefault(-1)
        if (task < 0) return@mapNotNull null
        val pkg = runCatching { screen.shell.packageOfTask(task) }.getOrNull()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
        AndroidScreen.TargetApp(pkg, task, screen.userOf(task))
    }.distinctUntilChanged { a, b -> a.packageName == b.packageName && a.userId == b.userId }

    suspend fun screenshotPng(): ByteArray? = withContext(Dispatchers.IO) {
        // \u9ed1\u56fe\u6ca1\u6709\u53ef\u7528\u753b\u9762\u4fe1\u606f,\u4e5f\u4e0d\u80fd\u51ed\u5b83\u533a\u5206\u5b89\u5168\u7a97\u53e3\u548c\u5408\u6210\u5931\u8d25;\u4e0d\u8981\u4ea4\u7ed9\u6a21\u578b\u6216 OCR\u3002
        if (!frameServable() || screen.frameBlack() == true) return@withContext null
        screen.display.current?.latestFramePng()
    }
    /** \u6b64\u523b\u80fd\u4e0d\u80fd\u628a Agent \u5c4f\u7684\u6700\u65b0\u5e27\u4ea4\u7ed9\u6a21\u578b:\u542f\u52a8\u540e\u8fd8\u6ca1\u6536\u5230\u65b0\u5e27\u65f6\u4e0d\u7ed9,\u76f4\u5230\u65b0\u5e27\u5230\u8fbe\u624d\u89e3\u9664\u3002 */
    internal fun frameServable(): Boolean = when (FrameFreshness.serve({ screen.display.current?.lastFrameAt() }, screen.frameGuardSince)) {
        FrameFreshness.Serve.Guarded -> false
        FrameFreshness.Serve.Fresh -> {
            screen.frameGuardSince = null
            true
        }
    }

    /** \u7b49\u8fd9\u6b21\u753b\u9762\u53d8\u5316\u4e4b\u540e\u7684\u9996\u5e27;\u7b49\u4e0d\u5230\u4e5f\u7ee7\u7eed\u4fdd\u6301\u4fdd\u62a4,\u4e0d\u80fd\u628a\u65e7\u5e27\u653e\u884c\u3002 */
    internal suspend fun awaitFrameAfter(startedAt: Long) {
        screen.frameGuardSince = startedAt
        if (FrameFreshness.awaitNewFrame(
                { SystemClock.uptimeMillis() },
                ::delay,
                { screen.display.current?.lastFrameAt() },
                startedAt,
            )
        ) screen.frameGuardSince = null
    }

    /**
     * \u8ba4\u5c4f\u4e0a\u6587\u5b57\u3002\u81ea\u7ed8\u754c\u9762\u51e0\u4e4e\u6ca1\u6709\u65e0\u969c\u788d\u4e8b\u4ef6,\u4e8b\u4ef6\u5b89\u9759\u4e86\u753b\u9762\u53ef\u80fd\u8fd8\u5728\u8fc7\u6e21:\u5148\u7b49\u753b\u9762\u505c\u7a33\u518d\u8ba4;\u8ba4\u7684\u8fc7\u7a0b\u4e2d\u6362\u4e86\u6574\u9875\u5c31\u6309\u65b0\u7684\u4e00\u9875\u518d\u8ba4
     * (\u89c4\u5219\u89c1 [StillFrameRead])\u3002\u5c40\u90e8\u5728\u52a8(\u52a8\u56fe\u5934\u50cf\u3001\u5149\u6807)\u4e0d\u5f71\u54cd\u5b57\u7684\u4f4d\u7f6e,\u7167\u7528,\u4e0d\u518d\u6574\u4e2a\u4e22\u6389\u3002
     */
    suspend fun readVisibleText(): List<VisibleTextLine>? = withContext(Dispatchers.IO) {
        if (!screen.hasDisplay || !frameServable() || screen.frameBlack() == true) return@withContext null
        StillFrameRead.read(SystemClock::uptimeMillis, { delay(it) }, screen::frameSignature) {
            screen.display.current?.latestFrameBitmap()?.let { PhoneOcr.read(it) }
        }
    }

    suspend fun frameGrid(): FrameGrid? = withContext(Dispatchers.IO) {
        if (!frameServable()) return@withContext null
        val bmp = screen.display.current?.frames?.value ?: return@withContext null
        runCatching { FrameGrid.sample(bmp.width, bmp.height, bmp::getPixel) }.getOrNull()
    }

    suspend fun checkScreen(): ScreenCheck = withContext(Dispatchers.IO) {
        if (!screen.hasDisplay) return@withContext ScreenDiagnosis.classify(
            ScreenFacts(currentApp = null, hasWindow = false, readableElements = 0, changing = false, blackFrames = emptyList(), texts = emptyList(), passwordField = false),
        )
        // \u5148\u770b\u754c\u9762\u4f1a\u4e0d\u4f1a\u5b89\u9759\u4e0b\u6765:\u4e00\u76f4\u6709\u53d8\u5316\u5c31\u662f\u8fd8\u5728\u52a0\u8f7d
        val quiet = screen.withEventClock { clock -> clock.awaitQuiet(AndroidScreen.QUIET_MS, AndroidScreen.CHECK_CAP_MS) }
        // \u5b89\u9759\u65f6\u770b\u4e24\u6b21;\u6301\u7eed\u5168\u9ed1\u53ea\u62a5\u753b\u9762\u4e0d\u53ef\u7528,\u4e0d\u628a\u9ed1\u50cf\u7d20\u5f53\u6210\u9632\u622a\u5c4f\u7684\u8bc1\u636e
        val black = mutableListOf<Boolean>()
        screen.frameBlack()?.let(black::add)
        if (quiet) {
            screen.withEventClock { clock -> clock.awaitQuiet(AndroidScreen.SECOND_LOOK_QUIET_MS, AndroidScreen.SECOND_LOOK_CAP_MS) }
            screen.frameBlack()?.let(black::add)
        }
        val r = read()
        ScreenDiagnosis.classify(
            ScreenFacts(
                currentApp = r.topPackage,
                hasWindow = r.hasAppWindow,
                anyWindow = r.anyAppWindow,
                readableElements = r.entries.count { it.element.meaningful },
                changing = !quiet,
                blackFrames = black,
                texts = r.texts,
                passwordField = r.passwordField,
                foregroundApp = if (r.topPackage == null) foregroundTaskPackage() else null,
            ),
        )
    }

    suspend fun waitStable(timeoutMs: Long): Boolean = withContext(Dispatchers.IO) {
        if (!screen.hasDisplay) return@withContext true
        screen.withEventClock { clock -> clock.awaitQuiet(AndroidScreen.QUIET_MS, timeoutMs) }
    }

    /** \u8fd9\u5757\u865a\u62df\u5c4f\u7684\u4e0b\u4e00\u6761\u754c\u9762\u4e8b\u4ef6(\u60ac\u505c\u4e00\u7c7b\u4e0d\u7b97);\u5c4f\u8fd8\u6ca1\u5f00\u65f6\u7b49\u6ee1\u65f6\u9650\u3002 */
    suspend fun awaitChange(timeoutMs: Long): Boolean = withContext(Dispatchers.IO) {
        if (!screen.hasDisplay) { delay(timeoutMs.coerceAtLeast(0)); return@withContext false }
        withTimeoutOrNull(timeoutMs.coerceAtLeast(0)) { screen.a11y.eventsFor(screen.displayId).first { it.eventType and AndroidScreen.IGNORED_EVENTS == 0 } } != null
    }

    suspend fun waitFor(condition: String, value: String?, timeoutMs: Long): Boolean = withContext(Dispatchers.IO) {
        if (!screen.hasDisplay) return@withContext false
        if (condition == "stable") return@withContext waitStable(timeoutMs)
        if (condition !in setOf("appear", "disappear", "activity") || value.isNullOrBlank()) return@withContext false
        coroutineScope {
            val changed = Channel<Boolean>(Channel.CONFLATED)
            val job = launch(start = CoroutineStart.UNDISPATCHED) {
                screen.a11y.eventsFor(screen.displayId).collect { event ->
                    if (condition == "activity" && event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
                        event.className?.toString()?.contains(value, true) == true) changed.trySend(true)
                    else if (condition != "activity") changed.trySend(false)
                }
            }
            try {
                fun matched(): Boolean = when (condition) {
                    "activity" -> runCatching { screen.shell.topActivity(screen.displayId)?.contains(value, true) == true }.getOrDefault(false)
                    else -> {
                        val r = read()
                        val exists = r.windows.any { w ->
                            w.title?.contains(value, true) == true || w.nodes.any { n -> containsText(n, value) }
                        } || r.texts.any { it.contains(value, true) }
                        exists == (condition == "appear")
                    }
                }
                if (matched()) return@coroutineScope true
                withTimeoutOrNull(timeoutMs.coerceAtLeast(0)) {
                    while (true) {
                        val activityEvent = changed.receive()
                        if (condition == "activity") {
                            if (activityEvent) return@withTimeoutOrNull true
                        } else if (matched()) return@withTimeoutOrNull true
                    }
                    @Suppress("UNREACHABLE_CODE") false
                } ?: false
            } finally { job.cancel(); changed.close() }
        }
    }

    internal fun containsText(node: com.orbit.assistant.core.screen.uistate.UiTreeNode, text: String): Boolean =
        (!node.secret && (node.text?.contains(text, true) == true || node.description?.contains(text, true) == true)) ||
            node.children.any { containsText(it, text) }

    suspend fun nextEvent(kind: String, packageName: String?, timeoutMs: Long): ScreenEvent? = withContext(Dispatchers.IO) {
        if (kind == "notification") return@withContext withTimeoutOrNull(timeoutMs) {
            screen.a11y.notificationEvents().first { packageName == null || it.packageName == packageName }
        }
        if (!screen.hasDisplay) return@withContext null
        withTimeoutOrNull(timeoutMs) {
            val event = screen.a11y.eventsFor(screen.displayId).first { e ->
                (packageName == null || e.packageName?.toString() == packageName) && when (kind) {
                    "window" -> e.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || e.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED
                    "content" -> e.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED || e.eventType == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED
                    else -> true
                }
            }
            ScreenEvent(AccessibilityEvent.eventTypeToString(event.eventType), event.packageName?.toString(), event.text.joinToString(" ").take(2_000))
        }
    }

    suspend fun watchEvents(kind: String, packageName: String?, durationMs: Long, maxEvents: Int): List<ScreenEvent> = withContext(Dispatchers.IO) {
        if (kind != "notification" && !screen.hasDisplay) return@withContext emptyList()
        val collected = mutableListOf<ScreenEvent>()
        val stream = if (kind == "notification") screen.a11y.notificationEvents().filter { packageName == null || it.packageName == packageName }
        else screen.a11y.eventsFor(screen.displayId)
            .filter { event ->
                (packageName == null || event.packageName?.toString() == packageName) && when (kind) {
                    "window" -> event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || event.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED
                    "content" -> event.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED || event.eventType == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED
                    else -> true
                }
            }
            .map { event -> ScreenEvent(AccessibilityEvent.eventTypeToString(event.eventType), event.packageName?.toString(),
                event.text.joinToString(" ").ifBlank { event.className?.toString().orEmpty() }.take(2_000)) }
        withTimeoutOrNull(durationMs) { stream.take(maxEvents).collect { collected += it } }
        collected
    }
}
