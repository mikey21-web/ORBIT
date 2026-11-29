package com.orbit.assistant.cap.web

import android.os.Build
import android.util.Log
import android.view.KeyEvent
import com.orbit.assistant.core.cap.web.cdp.CdpGeometry
import com.orbit.assistant.core.screen.uistate.CdpKeys
import com.orbit.assistant.core.cap.web.cdp.CdpSession
import com.orbit.assistant.core.screen.uistate.KeyCombo
import com.orbit.assistant.core.cap.web.cdp.InputTrack
import com.orbit.assistant.core.cap.web.cdp.SelectOutcome
import com.orbit.assistant.core.cap.web.cdp.input
import com.orbit.assistant.core.cap.web.cdp.InputPacing
import com.orbit.assistant.core.cap.web.cdp.mouseWheel
import com.orbit.assistant.core.cap.web.cdp.wheelInPlace
import com.orbit.assistant.core.cap.web.cdp.typeText
import com.orbit.assistant.core.cap.web.cdp.mouseClick
import com.orbit.assistant.core.cap.web.cdp.mouseDoubleClick
import com.orbit.assistant.core.cap.web.cdp.mouseDrag
import com.orbit.assistant.core.cap.web.cdp.mouseMove
import com.orbit.assistant.core.cap.web.cdp.pressCombo
import com.orbit.assistant.core.cap.web.cdp.selectOptionAt
import com.orbit.assistant.core.cap.web.cdp.viewportCssWidth
import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.core.screen.visual.FrameGrid
import com.orbit.assistant.core.screen.uistate.ElementLocator
import com.orbit.assistant.core.screen.uistate.ScreenCheck
import com.orbit.assistant.core.screen.uistate.ScreenDiagnosis
import com.orbit.assistant.core.screen.uistate.ScreenFacts
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import com.orbit.assistant.core.screen.uistate.UiElement
import com.orbit.assistant.core.screen.uistate.Verification
import com.orbit.assistant.core.cap.web.DEVTOOLS_UNAVAILABLE
import com.orbit.assistant.core.cap.web.CapturedResponse
import com.orbit.assistant.core.cap.web.DevtoolsUnavailable
import com.orbit.assistant.core.cap.web.DownloadInfo
import com.orbit.assistant.core.cap.web.ElementProbe
import com.orbit.assistant.core.cap.web.EvalJs
import com.orbit.assistant.core.cap.web.NavResult
import com.orbit.assistant.core.cap.web.cdp.CdpConnectionClosedException
import com.orbit.assistant.core.cap.web.PageText
import com.orbit.assistant.core.cap.web.PageRead
import com.orbit.assistant.core.cap.web.ScriptBridge
import com.orbit.assistant.core.cap.web.ScriptRun
import com.orbit.assistant.cap.web.cdp.PageScriptRunner
import com.orbit.assistant.core.cap.web.cdp.ReadScriptRunner
import com.orbit.assistant.core.cap.web.SiteModeResult
import com.orbit.assistant.core.cap.web.KEEP_OPEN_HOURS
import com.orbit.assistant.core.cap.web.KeepOpenResult
import com.orbit.assistant.core.cap.web.WebTabIsUsers
import com.orbit.assistant.core.cap.web.TabInfo
import com.orbit.assistant.core.cap.web.WebBarrier
import com.orbit.assistant.core.cap.web.WebFacts
import com.orbit.assistant.core.cap.web.DialogAnswer
import com.orbit.assistant.core.cap.web.NO_DIALOG
import com.orbit.assistant.core.cap.web.WebDialogOpen
import com.orbit.assistant.core.cap.web.WebPoint
import com.orbit.assistant.core.cap.web.WebPort
import com.orbit.assistant.core.cap.web.WebTabCrashed
import com.orbit.assistant.core.cap.web.WebTabHandedOver
import com.orbit.assistant.core.cap.web.WebUrlPolicy
import com.orbit.assistant.core.cap.web.SettlePolicy
import com.orbit.assistant.core.cap.web.WaitKind
import com.orbit.assistant.core.cap.web.WaitOutcome
import com.orbit.assistant.cap.web.cdp.NetworkTracker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import java.util.WeakHashMap
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * \u7f51\u9875\u7aef\u53e3:\u5728\u5f53\u524d\u6807\u7b7e\u4e0a\u5b9e\u73b0\u548c\u624b\u673a\u540c\u4e00\u5957\u8bfb\u5c4f\u4e0e\u52a8\u4f5c\u3002
 * \u70b9\u51fb\u3001\u6ed1\u52a8\u3001\u6253\u5b57\u3001\u6309\u952e\u90fd\u8d70\u771f\u5b9e\u8f93\u5165,\u4e8b\u540e\u8bda\u5b9e\u6838\u5b9e\u3002\u6807\u7b7e\u6709 DevTools \u4f1a\u8bdd\u65f6\u70b9\u51fb\u3001\u6309\u952e\u3001\u63d2\u5165\u6587\u5b57\u8d70\u5b83\u7684\u9f20\u6807\u952e\u76d8(\u684c\u9762\u7248\u7f51\u9875\u8981\u771f\u5b9e\u9f20\u6807\u8bed\u4e49),
 * \u6ca1\u6709\u6216\u8c03\u7528\u5931\u8d25\u65f6\u8d70 [WebInput] \u7684\u539f\u751f\u89e6\u6478\u548c\u6309\u952e;\u6eda\u52a8\u59cb\u7ec8\u8d70\u539f\u751f\u6ed1\u52a8(DevTools \u6eda\u8f6e\u5728\u540e\u53f0\u6807\u7b7e\u4f1a\u5361\u6b7b\u9875\u9762\u8f93\u5165)\u3002\u6838\u5b9e:
 * \u300c\u53d8\u4e86\u6ca1\u6709\u300d\u6bd4\u8f83\u5730\u5740\u3001\u9875\u9762\u53d8\u52a8\u8ba1\u6570\u548c\u5143\u7d20\u6811\u6307\u7eb9,\u7b49\u9875\u9762\u5b89\u9759(\u8fde\u7eed 500 \u6beb\u79d2\u65e0\u53d8\u52a8\u4e14\u4e3b\u6587\u6863\u4e0d\u5728\u52a0\u8f7d)\u3001\u81f3\u591a 3 \u79d2;
 * \u6807\u7b7e\u6709 DevTools \u4f1a\u8bdd\u65f6,\u672c\u6b21\u52a8\u4f5c\u53d1\u51fa\u7684\u8bf7\u6c42\u8fd8\u5728\u9014\u5c31\u518d\u7b49\u5b83\u4eec\u3001\u5408\u8ba1\u81f3\u591a 5 \u79d2([settle]),\u7b49\u4e0d\u5230\u5728\u7ed3\u679c\u91cc\u8bb0 settled=false;
 * \u6362\u4e86\u4e3b\u673a\u540d\u8bb0\u5728 appSwitched;\u6253\u5b57\u540e\u56de\u8bfb,\u6298\u53e0\u7a7a\u767d\u540e\u6574\u6bb5\u6bd4\u8f83,\u5bc6\u7801\u6846\u4e0d\u8bfb\u503c(UNKNOWN)\u3002
 * \u7f16\u53f7:snapshotId \u5f62\u5982 w<\u6807\u7b7e>-<n>,\u9875\u9762\u811a\u672c\u6309\u5feb\u7167\u53f7\u4fdd\u7559\u7f16\u53f7\u8868;\u5143\u7d20\u5df2\u4e0d\u5728\u65f6\u6309\u89d2\u8272\u3001\u540d\u5b57\u3001\u4f4d\u7f6e\u5728\u65b0\u6811\u91cc\u627e\u552f\u4e00\u5bf9\u5e94\u8005\u3002
 * \u6807\u7b7e\u7531 [currentTab] \u63d0\u4f9b(\u6807\u7b7e\u6c60\u63a5\u624b\u540e\u662f\u5f53\u524d\u4efb\u52a1\u7684\u5f53\u524d\u6807\u7b7e)\u3002
 * \u5f53\u524d\u6807\u7b7e\u662f\u501f\u6765\u7684(\u7528\u6237\u5728\u6d4f\u89c8\u5668\u9875\u4e0a\u770b\u7740\u7684\u90a3\u4e00\u4e2a,\u89c1 [WebTabPool.attachExternal])\u65f6:\u5b83\u4e0d\u5728\u7f51\u9875\u663e\u793a\u4e0a,\u622a\u56fe\u76f4\u63a5\u753b\u8fd9\u4e2a\u89c6\u56fe;
 * \u8bfb\u5c4f\u524d\u628a\u7528\u6237\u7684\u53cc\u6307\u653e\u5927\u7f29\u56de\u6574\u9875(\u7f16\u53f7\u7684\u5750\u6807\u6309\u6574\u9875\u7b97);\u505c\u7559\u65f6\u4e0d\u8f7b\u6eda;\u6253\u5f00\u7f51\u5740\u53e6\u5f00\u65b0\u6807\u7b7e,\u4e0d\u628a\u7528\u6237\u7684\u8fd9\u4e00\u9875\u6362\u8d70\u3002
 * \u8bfb\u811a\u672c(web_evaluate_js\u3001\u7ad9\u70b9\u547d\u4ee4)\u5728\u5f53\u524d\u6807\u7b7e\u7684\u8bfb\u53d6\u4e16\u754c\u91cc\u53ea\u8bfb\u5730\u8dd1,\u6bcf\u4e2a\u6807\u7b7e\u4e00\u4e2a [ReadScriptRunner]\u3002
 */
class WebScreen(
    internal val currentTab: () -> WebTab?,
    internal val host: WebHost,
    internal val clock: () -> Long,
    internal val pool: WebTabPool? = null,
    internal val taskId: String? = null,
    /** \u4e0b\u8f7d\u4e0e\u4e0a\u4f20\u8d70\u7684\u5de5\u4f5c\u533a;\u4e3a\u7a7a\u65f6\u4e0b\u8f7d\u62a5\u4e0d\u53ef\u7528\u3001\u4e0a\u4f20\u62a5\u4e0d\u53ef\u7528\u3002 */
    internal val files: WebFiles? = null,
    /** \u6b64\u523b\u7559\u5728\u540e\u53f0\u7684\u90a3\u4e00\u9875(\u89c1 [PageKeeper]);\u4e3a\u7a7a\u65f6\u4e0d\u80fd\u7559\u9875,web_keep_open \u62a5\u4e0d\u53ef\u7528\u3002 */
    internal val keptNow: (() -> KeptPage?)? = null,
) : WebPort {
    /** \u4e00\u4e2a\u4efb\u52a1\u7684\u7f51\u9875\u7aef\u53e3:\u5f53\u524d\u6807\u7b7e\u53d6\u81ea\u6807\u7b7e\u6c60\u91cc\u8fd9\u4e2a\u4efb\u52a1\u7684\u5f53\u524d\u6807\u7b7e\u3002 */
    constructor(pool: WebTabPool, taskId: String, host: WebHost, clock: () -> Long, files: WebFiles? = null, keptNow: (() -> KeptPage?)? = null) :
        this({ pool.current(taskId) }, host, clock, pool, taskId, files, keptNow)

    /** \u6a21\u578b\u8981\u5728\u4efb\u52a1\u7ed3\u675f\u540e\u7559\u4e0b\u7684\u90a3\u4e00\u9875(web_keep_open):[tabId] \u662f\u54ea\u4e2a\u6807\u7b7e;\u4efb\u52a1\u7ed3\u675f\u65f6\u7531 [WebStack.close] \u53d6\u3002 */
    data class KeepMark(val tabId: String, val reason: String)

    @Volatile var keepMark: KeepMark? = null
        internal set

    internal val scripts = WeakHashMap<WebTab, PageScript>()
    internal val readers = WeakHashMap<WebTab, ReadScriptRunner>()
    internal val inputs = WeakHashMap<WebTab, WebInput>()
    /** Input \u8c03\u7528\u8d85\u65f6\u8fc7\u7684\u4f1a\u8bdd:\u540e\u53f0\u9875\u9762\u7684 Input \u53ef\u80fd\u6574\u4f53\u5361\u4f4f,\u540c\u4e00\u4e2a\u4f1a\u8bdd\u4e0d\u518d\u7528\u6765\u8f93\u5165,\u514d\u5f97\u6bcf\u4e2a\u52a8\u4f5c\u90fd\u7b49\u8d85\u65f6\u3002 */
    internal val inputStuck = WeakHashMap<WebTab, CdpSession>()
    /** DevTools \u9f20\u6807\u952e\u76d8\u7684\u8282\u594f:\u8f68\u8ff9\u3001\u6309\u4f4f\u65f6\u957f\u3001\u952e\u95f4\u9694\u3001\u6eda\u8f6e\u5206\u683c(\u89c1 [InputPacing])\u3002 */
    internal val pacing = InputPacing.human()
    internal val history = ArrayDeque<Snap>()
    internal var counter = 0
    internal var internalReads = 0

    /**
     * \u4e00\u6b21\u8bfb\u5c4f:\u4ea4\u7ed9\u6a21\u578b\u7684\u5143\u7d20\u3001\u8ba4\u5143\u7d20\u7528\u7684\u7279\u5f81\u3001CSS \u50cf\u7d20\u5230\u89c6\u56fe\u50cf\u7d20\u7684\u500d\u6570\u3002[key] \u662f\u9875\u9762\u91cc\u7f16\u53f7\u8868\u7684\u540d\u5b57\u3002
     * \u7ecf\u8fc7\u5143\u7d20\u878d\u5408\u65f6\u7f16\u53f7\u91cd\u6392:[pageRefs] \u662f\u5feb\u7167\u7f16\u53f7 → \u9875\u9762\u811a\u672c\u7f16\u53f7\u8868\u91cc\u7684\u7f16\u53f7(null \u8868\u793a\u4e24\u8005\u76f8\u540c),
     * \u53ea\u6709\u65e0\u969c\u788d\u6811\u6709\u7684\u5143\u7d20\u4e0d\u5728\u91cc\u9762,\u6539\u7528 [anchors] \u7ecf DevTools \u627e;[backendIds] \u662f\u80fd\u5bf9\u4e0a\u7684 DOM \u8282\u70b9\u53f7\u3002
     */
    internal class Snap(
        val id: String,
        val tab: WebTab,
        val key: String?,
        val snapshot: ScreenSnapshot,
        val locators: List<ElementLocator>,
        val scale: Double,
        val mutations: Long,
        val pageRefs: Map<String, String>? = null,
        val backendIds: Map<String, Int> = emptyMap(),
        val anchors: Map<String, ElementProbe.Anchor> = emptyMap(),
    ) {
        fun pageRef(ref: String): String? = if (pageRefs == null) ref else pageRefs[ref]
    }

    /**
     * \u7f16\u53f7\u89e3\u6790\u7684\u7ed3\u679c:\u9875\u9762\u91cc\u7684\u7f16\u53f7\u8868 [key] \u4e0e\u7f16\u53f7 [ref];\u7ecf\u8fc7\u91cd\u5b9a\u4f4d\u65f6 [relocatedTo] \u662f\u627e\u56de\u7684\u5143\u7d20\u73b0\u5728\u7684\u540d\u5b57\u3002
     * [devtools] \u4e3a\u771f\u8868\u793a\u5143\u7d20\u53ea\u6709\u65e0\u969c\u788d\u6811\u77e5\u9053(\u5982\u8de8\u6e90\u6846\u67b6\u91cc\u7684),[ref] \u4e0d\u5728\u9875\u9762\u811a\u672c\u7684\u8868\u91cc,
     * \u70b9\u7684\u4f4d\u7f6e\u662f [point](\u89c6\u56fe\u50cf\u7d20,\u4e0d\u5728\u89c6\u53e3\u91cc\u4e3a null),[covered] \u4e3a\u771f\u8868\u793a\u547d\u4e2d\u68c0\u6d4b\u843d\u5728\u522b\u7684\u5143\u7d20\u4e0a\u3002
     */
    internal class Target(
        val key: String,
        val ref: String,
        val element: UiElement,
        val relocatedTo: String?,
        val scale: Double,
        val devtools: Boolean = false,
        val point: Pair<Int, Int>? = null,
        val covered: Boolean = false,
        /** [point] \u5bf9\u5e94\u7684\u9876\u5c42\u89c6\u53e3 CSS \u50cf\u7d20(DevTools \u8f93\u5165\u7528)\u3002 */
        val cssPoint: Pair<Int, Int>? = null,
    )

    internal data class PageState(val url: String?, val mutations: Long, val fingerprint: Int)

    internal sealed interface Ready {
        class Tab(val tab: WebTab) : Ready
        class Fail(val result: ActionResult) : Ready
    }

    @Synchronized
    internal fun script(tab: WebTab) = scripts.getOrPut(tab) { PageScript(tab) }

    @Synchronized
    internal fun input(tab: WebTab) = inputs.getOrPut(tab) { WebInput(tab) }

    /** \u9875\u9762\u5f39\u6846\u6302\u7740\u65f6\u9875\u9762\u811a\u672c\u505c\u7740:\u8981\u8bfb\u9875\u9762\u7684\u8c03\u7528\u4e00\u5f8b\u7acb\u523b\u62a5 dialog_open,\u4e0d\u53bb\u7b49\u8d85\u65f6\u3002 */
    internal fun dialogGuard(tab: WebTab) {
        if (tab.dialogs.current != null) throw WebDialogOpen(tab.id)
    }

    override suspend fun snapshot(): ScreenSnapshot {
        val tab = currentTab()?.takeIf { !it.crashed } ?: return emptySnapshot(currentTab())
        if (borrowed(tab)) unzoom(tab)
        val id = "w${tab.id}-${nextId()}"
        val snap = read(tab, id, id, fuse = true)
        synchronized(history) {
            history.addFirst(snap)
            while (history.size > KEEP_SNAPSHOTS) history.removeLast()
        }
        return snap.snapshot
    }

    /** \u8bfb\u4e00\u5c4f\u4f46\u4e0d\u767b\u8bb0\u7f16\u53f7:\u6a21\u578b\u624b\u91cc\u7684\u7f16\u53f7\u4e0d\u53d7\u5f71\u54cd\u3002 */
    override suspend fun peek(): ScreenSnapshot {
        val tab = currentTab()?.takeIf { !it.crashed } ?: return emptySnapshot(currentTab())
        return read(tab, null, "w${tab.id}-peek", fuse = true).snapshot
    }

    /** \u8fd9\u4e00\u5c4f\u91cc [ref] \u5bf9\u5e94\u7684 DOM \u8282\u70b9\u53f7(backendNodeId);\u6ca1\u767b\u8bb0\u3001\u5bf9\u4e0d\u4e0a\u3001\u6ca1\u8d70 DevTools \u65f6\u4e3a null\u3002 */
    internal fun backendNodeId(ref: String, snapshotId: String): Int? =
        synchronized(history) { history.firstOrNull { it.id == snapshotId } }?.backendIds?.get(ref)

    override suspend fun screenshotPng(): ByteArray? {
        val tab = currentTab()?.takeIf { !it.crashed && borrowed(it) } ?: return withContext(Dispatchers.IO) { host.latestFramePng() }
        val bmp = viewFrame(tab) ?: return null
        return withContext(Dispatchers.IO) {
            java.io.ByteArrayOutputStream().use { out ->
                bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
                bmp.recycle()
                out.toByteArray()
            }
        }
    }

    override suspend fun frameGrid(): FrameGrid? {
        val tab = currentTab()?.takeIf { !it.crashed && borrowed(it) }
        val bmp = (if (tab != null) viewFrame(tab) else withContext(Dispatchers.IO) { host.latestFrame() }) ?: return null
        return withContext(Dispatchers.IO) { try { FrameGrid.sample(bmp.width, bmp.height, bmp::getPixel) } finally { bmp.recycle() } }
    }

    override suspend fun checkScreen(): ScreenCheck {
        val tab = currentTab()?.takeIf { !it.crashed } ?: return ScreenDiagnosis.classify(
            ScreenFacts(currentApp = null, hasWindow = false, readableElements = 0, changing = false, blackFrames = emptyList(), texts = emptyList(), passwordField = false),
        )
        val quiet = awaitQuiet(tab, QUIET_MS, CAP_MS)
        val snap = read(tab, null, "w${tab.id}-check").snapshot
        // \u5f39\u6846\u6302\u7740\u65f6\u9875\u9762\u811a\u672c\u8bfb\u4e0d\u52a8:\u53ea\u6309\u8bfb\u5c4f(\u91cc\u9762\u5e26\u7740\u5f39\u6846)\u5224
        val facts = if (tab.dialogs.current != null) PageFacts(false, emptyList()) else script(tab).facts()
        val site = snap.packageName
        return WebBarrier.classify(
            WebFacts(
                base = ScreenFacts(
                    currentApp = site,
                    hasWindow = true,
                    readableElements = snap.elements.count { it.meaningful },
                    changing = !quiet,
                    blackFrames = emptyList(),
                    texts = snap.elements.map { it.name }.filter { it.isNotBlank() },
                    passwordField = facts.passwordField,
                ),
                httpStatus = tab.httpErrorStatus,
                frameUrls = facts.frameUrls,
                host = site,
            ),
        )
    }

    override suspend fun waitStable(timeoutMs: Long): Boolean {
        val tab = currentTab()?.takeIf { !it.crashed } ?: return true
        return awaitQuiet(tab, QUIET_MS, timeoutMs)
    }

    /** \u9875\u9762\u7684\u4e0b\u4e00\u6b21\u53d8\u52a8(\u6587\u6863\u53d8\u52a8\u8ba1\u6570\u3001\u5730\u5740\u3001\u52a0\u8f7d\u4e2d\u3001\u5f39\u6846),\u548c\u7b49\u5b89\u9759\u540c\u4e00\u5957\u4fe1\u53f7;\u6ca1\u6709\u6807\u7b7e\u65f6\u7b49\u6ee1\u65f6\u9650\u3002 */
    override suspend fun awaitChange(timeoutMs: Long): Boolean {
        // \u9875\u9762\u5f39\u6846\u6302\u7740\u65f6\u9875\u9762\u505c\u7740,\u4e0d\u4f1a\u518d\u53d8,\u811a\u672c\u4e5f\u8bfb\u4e0d\u52a8
        val tab = currentTab()?.takeIf { !it.crashed && it.dialogs.current == null } ?: run { delay(timeoutMs.coerceAtLeast(0)); return false }
        val s = script(tab)
        val deadline = clock() + timeoutMs
        val mut = s.mutationCount()
        val was = url(tab) to tab.loading
        while (clock() < deadline) {
            delay(POLL_MS)
            if (tab.crashed || tab.dialogs.current != null || (url(tab) to tab.loading) != was || s.mutationCount() != mut) return true
        }
        return false
    }

    // ---------- \u52a8\u4f5c ----------

    override suspend fun tapRef(ref: String, snapshotId: String): ActionResult {
        val tab = when (val r = ready()) { is Ready.Fail -> return r.result; is Ready.Tab -> r.tab }
        val t = resolve(tab, ref, snapshotId) ?: return STALE
        val p = when (val hit = reachable(tab, t)) {
            is Reach.Point -> hit
            is Reach.Blocked -> return hit.result
        }
        return verified(tab, t.relocatedTo) {
            click(tab, p)
            true
        }
    }

    override suspend fun tapXY(x: Int, y: Int): ActionResult {
        val tab = when (val r = ready()) { is Ready.Fail -> return r.result; is Ready.Tab -> r.tab }
        return verified(tab) {
            val clicked = cdp(tab, "click") {
                val k = cssScale(tab)
                mouseClick(CdpGeometry.toCss(x, k), CdpGeometry.toCss(y, k))
            }
            if (!clicked) input(tab).tap(x, y)
            true
        }
    }

    override suspend fun doubleTapRef(ref: String, snapshotId: String): ActionResult {
        val tab = when (val r = ready()) { is Ready.Fail -> return r.result; is Ready.Tab -> r.tab }
        val t = resolve(tab, ref, snapshotId) ?: return STALE
        val p = when (val hit = reachable(tab, t)) {
            is Reach.Point -> hit
            is Reach.Blocked -> return hit.result
        }
        return verified(tab, t.relocatedTo) {
            if (!cdp(tab, "double click") { mouseDoubleClick(p.cssX.toDouble(), p.cssY.toDouble()) }) nativeDoubleTap(tab, p.x, p.y)
            true
        }
    }

    override suspend fun doubleTapXY(x: Int, y: Int): ActionResult {
        val tab = when (val r = ready()) { is Ready.Fail -> return r.result; is Ready.Tab -> r.tab }
        return verified(tab) {
            val clicked = cdp(tab, "double click") {
                val k = cssScale(tab)
                mouseDoubleClick(CdpGeometry.toCss(x, k), CdpGeometry.toCss(y, k))
            }
            if (!clicked) nativeDoubleTap(tab, x, y)
            true
        }
    }

    override suspend fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Long): ActionResult {
        val tab = when (val r = ready()) { is Ready.Fail -> return r.result; is Ready.Tab -> r.tab }
        return verified(tab) {
            input(tab).swipe(x1, y1, x2, y2, durationMs)
            true
        }
    }

    override suspend fun scroll(ref: String?, snapshotId: String?, down: Boolean): ActionResult {
        val tab = when (val r = ready()) { is Ready.Fail -> return r.result; is Ready.Tab -> r.tab }
        val s = script(tab)
        val (w, h) = viewSize(tab)
        val target = if (ref != null && snapshotId != null) resolve(tab, ref, snapshotId) ?: return STALE else null
        val cx: Int
        val cy: Int
        val distance: Int
        if (target != null) {
            val c = if (target.devtools) target.point ?: return STALE
            else s.centerOf(target.ref, target.key)?.let { px(it.first, target.scale) to px(it.second, target.scale) } ?: return STALE
            cx = c.first
            cy = c.second
            val heightPx = (target.element.bounds[3] - target.element.bounds[1]) * (h - 1) / 999
            distance = min(heightPx * 6 / 10, h / 2).coerceAtLeast(MIN_SCROLL_PX)
        } else {
            cx = w / 2
            cy = h / 2
            distance = h * 4 / 10
        }
        val before = s.scrollState(target?.ref, target?.key ?: PageScript.DEFAULT_KEY)
        // \u684c\u9762\u7248\u4e14\u6807\u7b7e\u6b63\u5728\u663e\u793a:\u7528\u9f20\u6807\u6eda\u8f6e\u4e00\u683c\u4e00\u683c\u5730\u6eda(\u684c\u9762\u8eab\u4efd\u4e0d\u51fa\u89e6\u6478);\u5426\u5219\u3001\u6216\u6eda\u8f6e\u53d1\u4e0d\u51fa\u53bb\u65f6\u7528\u539f\u751f\u6ed1\u52a8
        val wheeled = wheelable(tab) && try {
            cdp(tab, "wheel") {
                val k = cssScale(tab)
                mouseWheel(CdpGeometry.toCss(cx, k), CdpGeometry.toCss(cy, k), (if (down) distance else -distance) / k)
            }
        } catch (e: InputUncertain) {
            // \u6eda\u52a8\u4e0d\u662f\u4e0d\u53ef\u9006\u7684\u52a8\u4f5c:\u4e0d\u91cd\u505a,\u7167\u5e38\u6bd4\u8f83\u524d\u540e
            true
        }
        if (!wheeled) {
            val (from, to) = if (down) cy + distance / 2 to cy - distance / 2 else cy - distance / 2 to cy + distance / 2
            input(tab).swipe(cx, from, cx, to, SCROLL_SWIPE_MS)
        }
        awaitQuiet(tab, SCROLL_QUIET_MS, SCROLL_CAP_MS)
        val after = s.scrollState(target?.ref, target?.key ?: PageScript.DEFAULT_KEY)
        return ActionResult.Ok(
            changed = before != after,
            relocated = target?.relocatedTo != null,
            relocatedTo = target?.relocatedTo,
        )
    }

    /**
     * \u505c\u7559\u65f6\u987a\u624b\u8f7b\u8f7b\u6eda\u4e00\u4e0b\u6574\u9875:\u6709\u9875\u9762\u5f39\u6846\u3001\u8f93\u5165\u6cd5\u5f00\u7740\u3001\u8f93\u5165\u6846\u62ff\u7740\u7126\u70b9\u3001\u6807\u7b7e\u4e0d\u5728\u663e\u793a\u65f6\u4e0d\u6eda\u3002
     * \u684c\u9762\u7248\u7528\u6eda\u8f6e(\u6307\u9488\u4e0d\u52a8),\u5426\u5219\u7528\u4e00\u4e0b\u6162\u6162\u7684\u539f\u751f\u6ed1\u52a8;\u90fd\u4e0d\u79fb\u52a8\u9f20\u6807\u3001\u4e0d\u70b9\u3002
     */
    override suspend fun idleScroll(fraction: Double): Boolean {
        // \u7528\u6237\u770b\u7740\u7684\u90a3\u4e00\u9875\u4e0d\u66ff\u4ed6\u6eda
        val tab = (ready() as? Ready.Tab)?.tab?.takeIf { !borrowed(it) } ?: return false
        val shown = withContext(Dispatchers.Main) {
            val v = tab.view
            // WindowInsets.Type \u662f\u5b89\u5353 11 \u8d77\u624d\u6709\u7684;\u66f4\u65e9\u7684\u7cfb\u7edf\u4e0d\u5224\u65ad\u8f93\u5165\u6cd5,\u5176\u4f59\u6761\u4ef6\u7167\u65e7\u3002
            val ime = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                v.rootWindowInsets?.isVisible(android.view.WindowInsets.Type.ime()) == true
            v.isAttachedToWindow && v.isShown && v.windowVisibility == android.view.View.VISIBLE && !ime
        }
        if (!shown) return false
        if (script(tab).fieldValue(null) !is FieldValue.NotAField) return false
        val (w, h) = viewSize(tab)
        val distance = (h * kotlin.math.abs(fraction)).roundToInt()
        if (distance < 1) return false
        val down = fraction > 0
        val wheeled = wheelable(tab) && try {
            cdp(tab, "idle wheel") {
                val k = cssScale(tab)
                wheelInPlace(CdpGeometry.toCss(w / 2, k), CdpGeometry.toCss(h / 2, k), (if (down) distance else -distance) / k)
            }
        } catch (e: InputUncertain) {
            true
        }
        if (!wheeled) {
            val cy = h / 2
            val (from, to) = if (down) cy + distance / 2 to cy - distance / 2 else cy - distance / 2 to cy + distance / 2
            input(tab).swipe(w / 2, from, w / 2, to, IDLE_SWIPE_MS)
        }
        return true
    }

    override suspend fun back(): ActionResult = historyBack()

    override suspend fun historyBack(): ActionResult {
        val tab = when (val r = ready()) { is Ready.Fail -> return r.result; is Ready.Tab -> r.tab }
        if (!withContext(Dispatchers.Main) { tab.view.canGoBack() }) return ActionResult.Failed(NO_HISTORY)
        return verified(tab) {
            withContext(Dispatchers.Main) { tab.view.goBack() }
            true
        }
    }

    override suspend fun pressKey(keyCode: Int): ActionResult {
        val tab = when (val r = ready()) { is Ready.Fail -> return r.result; is Ready.Tab -> r.tab }
        if (keyCode !in ALLOWED_KEYS) return ActionResult.Failed(KEY_NOT_ALLOWED)
        return verified(tab) {
            val k = CdpKeys.forAndroid(keyCode)
            if (k == null || !cdp(tab, "key") { pressCombo(KeyCombo(emptyList(), k)) }) input(tab).key(keyCode)
            true
        }
    }

    // ---------- web_interact ----------

    override suspend fun hover(at: WebPoint): ActionResult {
        val tab = when (val r = ready()) { is Ready.Fail -> return r.result; is Ready.Tab -> r.tab }
        devtools(tab) ?: return ActionResult.Failed(DEVTOOLS_UNAVAILABLE)
        val p = when (val c = cssPoint(tab, at)) { is Spot.Fail -> return c.result; is Spot.At -> c }
        return verified(tab, p.relocatedTo, DEVTOOLS_UNAVAILABLE) { cdp(tab, "hover") { mouseMove(p.x, p.y) } }
    }

    /** \u5148\u89e3\u6790\u7ec8\u70b9(\u4f1a\u628a\u5b83\u6eda\u8fdb\u89c6\u53e3)\u518d\u89e3\u6790\u8d77\u70b9,\u6700\u540e\u518d\u91cf\u4e00\u6b21\u7ec8\u70b9;\u4e24\u5934\u4e0d\u80fd\u540c\u65f6\u5728\u89c6\u53e3\u91cc(\u76f8\u8ddd\u592a\u8fdc)\u65f6\u5982\u5b9e\u62a5 offscreen\u3002 */
    override suspend fun drag(from: WebPoint, to: WebPoint, steps: Int): ActionResult {
        val tab = when (val r = ready()) { is Ready.Fail -> return r.result; is Ready.Tab -> r.tab }
        devtools(tab) ?: return ActionResult.Failed(DEVTOOLS_UNAVAILABLE)
        (cssPoint(tab, to) as? Spot.Fail)?.let { return it.result }
        val a = when (val c = cssPoint(tab, from)) { is Spot.Fail -> return c.result; is Spot.At -> c }
        val b = when (val c = cssPoint(tab, to)) { is Spot.Fail -> return c.result; is Spot.At -> c }
        var native = false
        val r = verified(tab, a.relocatedTo ?: b.relocatedTo, DEVTOOLS_UNAVAILABLE) {
            cdp(tab, "drag") { native = mouseDrag(a.x, a.y, b.x, b.y, steps) }
        }
        return if (native && r is ActionResult.Ok) r.copy(hint = listOfNotNull(r.hint, "Dropped with the page's own drag and drop.").joinToString(" ")) else r
    }

    override suspend fun selectOption(ref: String, snapshotId: String, option: String): ActionResult {
        val tab = when (val r = ready()) { is Ready.Fail -> return r.result; is Ready.Tab -> r.tab }
        devtools(tab) ?: return ActionResult.Failed(DEVTOOLS_UNAVAILABLE)
        val p = when (val c = cssPoint(tab, WebPoint.Ref(ref, snapshotId))) { is Spot.Fail -> return c.result; is Spot.At -> c }
        var outcome: SelectOutcome? = null
        val r = verified(tab, p.relocatedTo, DEVTOOLS_UNAVAILABLE) {
            cdp(tab, "select") { outcome = selectOptionAt(p.x, p.y, option) }
        }
        return when (val o = outcome) {
            null -> r
            is SelectOutcome.Selected -> if (r !is ActionResult.Ok) r else r.copy(
                changed = r.changed == true || o.changed,
                verification = Verification.MATCH,
                hint = listOfNotNull(
                    r.hint,
                    "Selected ${JsonPrimitive(o.text)} (option text comes from the page)." + if (o.changed) "" else " It was already selected.",
                    "The arrow keys did not change it, so it was set by script; check that the page reacted.".takeIf { o.byScript },
                ).joinToString(" "),
            )
            SelectOutcome.NotASelect -> ActionResult.Failed(NOT_A_SELECT)
            SelectOutcome.Disabled -> ActionResult.Failed(SELECT_DISABLED)
            is SelectOutcome.OptionDisabled -> ActionResult.Failed(OPTION_DISABLED, hint = JsonPrimitive(o.text).toString())
            is SelectOutcome.NotApplied -> ActionResult.Failed(SELECT_NOT_APPLIED)
            is SelectOutcome.NoSuchOption -> ActionResult.Failed(
                NO_SUCH_OPTION,
                hint = "Options: " + o.available.take(MAX_LISTED_OPTIONS).joinToString(", ") { JsonPrimitive(it).toString() } +
                    if (o.available.size > MAX_LISTED_OPTIONS) " and ${o.available.size - MAX_LISTED_OPTIONS} more." else ".",
            )
        }
    }

    /** \u7ec4\u5408\u952e:\u6709 DevTools \u65f6\u8d70\u5b83\u7684\u952e\u76d8(\u4fee\u9970\u952e\u5404\u81ea\u6309\u4e0b\u62ac\u8d77),\u5426\u5219\u539f\u751f\u6309\u952e\u5e26\u4fee\u9970\u72b6\u6001\u3002 */
    override suspend fun answerDialog(accept: Boolean, text: String?): ActionResult {
        val tab = currentTab()?.takeIf { !it.crashed } ?: return ActionResult.Failed(if (crashedTab() != null) TAB_CRASHED else NO_TAB)
        if (pool?.isLocked(tab.id) == true) return ActionResult.Failed(HANDED_OVER)
        val before = url(tab)
        val answered = when (val a = tab.dialogs.answer(accept, text)) {
            DialogAnswer.NoDialog -> return ActionResult.Failed(NO_DIALOG)
            is DialogAnswer.Answered -> a
        }
        val settled = settle(tab)
        val after = url(tab)
        val hint = listOfNotNull(
            "Answered the page's ${answered.dialog.kind} dialog (${if (accept) "accept" else "dismiss"}).",
            "The text was not used: only an accepted prompt dialog takes text.".takeIf { answered.textIgnored },
        ).joinToString(" ")
        return ActionResult.Ok(
            changed = true,
            appSwitched = after?.let(WebUrlPolicy::host)?.takeIf { it != before?.let(WebUrlPolicy::host) },
            hint = hint, settled = settled,
        )
    }

    override suspend fun pressCombo(combo: KeyCombo): ActionResult {
        val tab = when (val r = ready()) { is Ready.Fail -> return r.result; is Ready.Tab -> r.tab }
        return verified(tab) {
            if (!cdp(tab, "key") { pressCombo(combo) }) input(tab).key(combo.key.androidKeyCode, combo.androidMeta)
            true
        }
    }

    override suspend fun typeText(ref: String?, snapshotId: String?, text: String): ActionResult =
        try { typeInto(ref, snapshotId, text) } catch (e: InputUncertain) { UNCERTAIN }

    override suspend fun clearText(ref: String?, snapshotId: String?): ActionResult =
        try { clearField(ref, snapshotId) } catch (e: InputUncertain) { UNCERTAIN }

    override suspend fun openApp(packageName: String, cold: Boolean): ActionResult =
        throw UnsupportedOperationException("the web surface cannot open apps")

    override suspend fun listApps(): List<Pair<String, String>> = throw UnsupportedOperationException("the web surface has no apps")

    // ---------- \u7f51\u9875\u72ec\u6709 ----------

    override suspend fun readPage(maxChars: Int, offset: Int, scrollLazy: Boolean): PageText {
        crashedTab()?.takeIf { currentTab() == null }?.let { throw WebTabCrashed(it) }
        val tab = currentTab() ?: return PageText("", "", "", emptyList(), emptyList(), false, null)
        if (tab.crashed) throw WebTabCrashed(tab.id)
        if (pool?.isLocked(tab.id) == true) throw WebTabHandedOver(tab.id)
        dialogGuard(tab)
        val raw = script(tab).readPage(maxChars, offset, scroll = scrollLazy)
        if (tab.crashed) throw WebTabCrashed(tab.id)
        val o = runCatching { Json.parseToJsonElement(raw) as? JsonObject }.getOrNull()
        fun str(k: String) = (o?.get(k) as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()
        fun pairs(k: String, a: String) = (o?.get(k) as? JsonArray).orEmpty().mapNotNull { e ->
            val m = e as? JsonObject ?: return@mapNotNull null
            val first = (m[a] as? JsonPrimitive)?.content.orEmpty()
            val url = (m["url"] as? JsonPrimitive)?.content ?: return@mapNotNull null
            first to url
        }
        return PageText(
            url = str("url").ifEmpty { url(tab).orEmpty() },
            title = str("title"),
            text = str("text"),
            links = pairs("links", "text"),
            images = pairs("images", "alt"),
            truncated = (o?.get("truncated") as? JsonPrimitive)?.booleanOrNull == true,
            nextOffset = (o?.get("nextOffset") as? JsonPrimitive)?.intOrNull,
        )
    }

    /** web_read_page:\u5f53\u524d\u6807\u7b7e\u6309 [digestTab] \u8bfb;\u7ed9\u4e86\u7f51\u5740\u65f6\u5728\u4e34\u65f6\u540e\u53f0\u6807\u7b7e\u91cc\u8bfb,\u4e0d\u52a8\u5f53\u524d\u6807\u7b7e\u3002 */
    override suspend fun read(req: PageRead): PageText {
        if (req.url != null) return readInBackground(req, req.url!!)
        crashedTab()?.takeIf { currentTab() == null }?.let { throw WebTabCrashed(it) }
        val tab = currentTab() ?: return PageText("", "", "", emptyList(), emptyList(), false, null)
        if (tab.crashed) throw WebTabCrashed(tab.id)
        if (pool?.isLocked(tab.id) == true) throw WebTabHandedOver(tab.id)
        dialogGuard(tab)
        return digestTab(tab, req)
    }

    /** \u8bfb\u811a\u672c:\u5728\u5f53\u524d\u6807\u7b7e\u771f\u5b9e\u9875\u9762\u7684\u8bfb\u53d6\u4e16\u754c\u91cc\u53ea\u8bfb\u5730\u8dd1(\u89c1 [ReadScriptRunner]);\u6bcf\u4e2a\u6807\u7b7e\u7559\u4e00\u4e2a,state \u8de8\u8c03\u7528\u4fdd\u7559\u3002\u6ca1\u6709 DevTools \u4f1a\u8bdd\u65f6\u62a5 devtools_unavailable\u3002 */
    override suspend fun evaluate(script: String, timeoutMs: Long, args: JsonObject?): EvalJs {
        crashedTab()?.takeIf { currentTab() == null }?.let { throw WebTabCrashed(it) }
        val tab = currentTab() ?: return EvalJs.Failed(NO_TAB, "No web page is open.")
        if (tab.crashed) throw WebTabCrashed(tab.id)
        if (pool?.isLocked(tab.id) == true) throw WebTabHandedOver(tab.id)
        dialogGuard(tab)
        val session = devtools(tab)
            ?: return EvalJs.Failed(DEVTOOLS_UNAVAILABLE, "This page has no DevTools connection, so read scripts cannot run here. Use web_read_page or web_observe instead.")
        val runner = readers[tab]?.takeIf { it.session === session } ?: ReadScriptRunner(session).also { readers[tab] = it }
        return try {
            runner.run(script, args, timeoutMs)
        } catch (e: CdpConnectionClosedException) {
            if (tab.crashed) throw WebTabCrashed(tab.id)
            EvalJs.Failed(DEVTOOLS_UNAVAILABLE, "The page's DevTools connection was lost.")
        }
    }

    /** web_script:\u5728\u5f53\u524d\u6807\u7b7e\u771f\u5b9e\u9875\u9762\u7684\u9694\u79bb\u4e16\u754c\u91cc\u8dd1;\u52a8\u4f5c\u7ecf [bridge] \u56de\u5230 Orbit \u7684\u52a8\u4f5c\u8def\u5f84\u3002\u6ca1\u6709 DevTools \u4f1a\u8bdd\u65f6\u62a5 devtools_unavailable\u3002 */
    override suspend fun runScript(code: String, timeoutMs: Long, bridge: ScriptBridge): ScriptRun {
        crashedTab()?.takeIf { currentTab() == null }?.let { throw WebTabCrashed(it) }
        val tab = currentTab() ?: return ScriptRun.Failed(NO_TAB, "No web page is open.")
        if (tab.crashed) throw WebTabCrashed(tab.id)
        if (pool?.isLocked(tab.id) == true) throw WebTabHandedOver(tab.id)
        dialogGuard(tab)
        val session = tab.devtools.session(tab)
            ?: return ScriptRun.Failed(DEVTOOLS_UNAVAILABLE, "This page has no DevTools connection, so page scripts cannot run here.")
        return try {
            // \u6bcf\u4e2a orbit \u52a8\u4f5c\u4e4b\u524d\u518d\u67e5\u4e00\u6b21:\u811a\u672c\u8dd1\u7740\u65f6\u9875\u9762\u53ef\u80fd\u4ea4\u7ed9\u4e86\u7528\u6237\u6216\u5d29\u4e86
            PageScriptRunner(session, preflight = {
                when {
                    tab.crashed -> ScriptRun.Failed("tab_crashed", "The page's tab crashed.")
                    pool?.isLocked(tab.id) == true -> ScriptRun.Failed("handed_over", "The user took over this page, so the script stopped.")
                    currentTab() !== tab -> ScriptRun.Failed("tab_changed", "The current tab changed, so the script stopped.")
                    else -> null
                }
            }).run(code, timeoutMs, bridge)
        } catch (e: CdpConnectionClosedException) {
            if (tab.crashed) throw WebTabCrashed(tab.id)
            ScriptRun.Failed(DEVTOOLS_UNAVAILABLE, "The page's DevTools connection was lost.")
        }
    }

    /**
     * \u6253\u5f00\u7f51\u5740:\u6ca1\u6709\u6807\u7b7e\u6216\u8981\u6c42\u65b0\u6807\u7b7e\u65f6\u5728\u6c60\u91cc\u5f00\u4e00\u4e2a,\u5426\u5219\u7528\u5f53\u524d\u6807\u7b7e\u3002\u7b49\u4e3b\u6587\u6863\u52a0\u8f7d\u5b8c(\u4e0a\u9650 20 \u79d2)\u518d\u7b49\u9875\u9762\u5b89\u9759
     * (\u811a\u672c\u8df3\u8f6c\u4e5f\u8ddf\u4e0a),\u8fd4\u56de\u8df3\u8f6c\u540e\u7684\u5b9e\u9645\u5730\u5740\u3001\u6807\u9898\u3001\u4e3b\u6587\u6863 HTTP \u72b6\u6001(\u62ff\u5f97\u5230\u65f6)\u548c\u62e6\u4e0b\u7684\u8df3 App \u94fe\u63a5\u3002
     */
    override suspend fun navigate(url: String, newTab: Boolean): NavResult {
        val pool = pool ?: throw UnsupportedOperationException(NO_POOL)
        val task = taskId!!
        var opened = false
        // \u7528\u6237\u6b63\u5728\u5904\u7406\u5f53\u524d\u9875\u9762\u65f6\u4e0d\u5728\u5b83\u4e0a\u9762\u6253\u5f00\u522b\u7684\u7f51\u5740
        pool.current(task)?.takeIf { !newTab && !borrowed(it) && pool.isLocked(it.id) }?.let { throw WebTabHandedOver(it.id) }
        // \u5f53\u524d\u9875\u9762\u5f39\u6846\u6302\u7740:\u5148\u56de\u8bdd,\u4e0d\u5728\u505c\u7740\u7684\u9875\u9762\u4e0a\u5f00\u522b\u7684\u7f51\u5740
        pool.current(task)?.takeIf { !newTab && !it.crashed && !borrowed(it) }?.let(::dialogGuard)
        // \u7528\u6237\u770b\u7740\u7684\u90a3\u4e00\u9875(\u501f\u6765\u7684)\u4e0d\u6362\u8d70:\u522b\u7684\u7f51\u5740\u53e6\u5f00\u65b0\u6807\u7b7e
        val tab = withContext(Dispatchers.Main) {
            pool.current(task)?.takeIf { !newTab && !it.crashed && !borrowed(it) } ?: pool.open(task, null).also { opened = true }
        }
        val net = network(tab)
        val downloadsBefore = files?.downloads?.count() ?: 0
        tab.load(url, NAVIGATE_TIMEOUT_MS)
        if (tab.crashed) throw WebTabCrashed(tab.id)
        // \u660e\u6587 http \u88ab\u62d2\u7edd:\u6362 https \u518d\u8bd5\u4e00\u6b21\u3002App \u7684\u7f51\u7edc\u5b89\u5168\u914d\u7f6e\u5df2\u5141\u8bb8\u660e\u6587,\u8fd9\u53ea\u662f\u9000\u8def(\u8bbe\u5907\u7b56\u7565\u6216 WebView \u4ecd\u62d2\u7edd\u65f6)
        var upgraded: String? = null
        if (tab.mainFrameError?.contains(CLEARTEXT) == true && url.startsWith("http://", ignoreCase = true)) {
            upgraded = url
            tab.load("https://" + url.substring("http://".length), NAVIGATE_TIMEOUT_MS)
            if (tab.crashed) throw WebTabCrashed(tab.id)
        }
        // \u6253\u5f00\u7684\u5176\u5b9e\u662f\u4e2a\u6587\u4ef6:\u4e0b\u8f7d\u8981\u5148\u95ee\u9875\u9762\u8981\u540d\u5b57\u624d\u767b\u8bb0,\u7b49\u5b83\u767b\u8bb0\u4e0a\u518d\u6570
        files?.downloads?.awaitNamed(DOWNLOAD_NAMING_CAP_MS)
        val download = files?.downloads?.since(downloadsBefore)?.lastOrNull()
        val error = tab.mainFrameError.takeIf { download == null && !tab.loadBecameDownload }
        // \u52a0\u8f7d\u4e2d\u9875\u9762\u5f39\u4e86\u6846:\u52a0\u8f7d\u7b49\u5f85\u5df2\u505c\u4e0b,\u9875\u9762\u505c\u7740,\u4e0d\u518d\u7b49\u4e5f\u4e0d\u518d\u8bfb
        val dialog = tab.dialogs.current
        val settled = if (tab.lastLoadFinished && error == null && dialog == null) settle(tab, net) else null
        if (tab.crashed) throw WebTabCrashed(tab.id)
        val status = tab.httpErrorStatus ?: if (error == null && download == null && dialog == null) script(tab).navStatus() else null
        return NavResult(
            tab = TabInfo(tab.id, url(tab).orEmpty(), title(tab), current = true),
            loaded = tab.lastLoadFinished && error == null && download == null && dialog == null,
            httpStatus = status,
            newTab = opened,
            externalLink = tab.lastExternalLink,
            settled = settled,
            netError = error,
            upgradedFrom = upgraded,
            download = download,
            dialog = dialog,
        )
    }

    override suspend fun tabs(): List<TabInfo> {
        val pool = pool ?: throw UnsupportedOperationException(NO_POOL)
        return withContext(Dispatchers.Main) { pool.list(taskId!!) }
    }

    /** \u53ea\u80fd\u5207\u5230\u672c\u4efb\u52a1\u7684\u6807\u7b7e;\u522b\u7684\u4efb\u52a1\u7684\u3001\u4e0d\u5b58\u5728\u7684\u4e3a null\u3002 */
    override suspend fun switchTab(tabId: String): TabInfo? {
        val pool = pool ?: throw UnsupportedOperationException(NO_POOL)
        // \u5f53\u524d\u9875\u9762\u5728\u7528\u6237\u624b\u4e0a:\u4e0d\u5207\u8d70(\u5207\u8d70\u4f1a\u628a\u5b83\u4ece\u63a5\u7ba1\u754c\u9762\u91cc\u6362\u4e0b\u6765)
        pool.current(taskId!!)?.takeIf { pool.isLocked(it.id) }?.let { throw WebTabHandedOver(it.id) }
        return withContext(Dispatchers.Main) {
            pool.switchTo(taskId!!, tabId) ?: return@withContext null
            pool.list(taskId).firstOrNull { it.tabId == tabId }
        }
    }

    /** \u53ea\u80fd\u5173\u672c\u4efb\u52a1\u7684\u6807\u7b7e\u3002 */
    override suspend fun closeTab(tabId: String): Boolean {
        val pool = pool ?: throw UnsupportedOperationException(NO_POOL)
        return withContext(Dispatchers.Main) {
            pool.close(taskId!!, tabId)
        }
    }

    /**
     * \u8bb0\u4e0b\u4efb\u52a1\u7ed3\u675f\u540e\u7559\u4e0b\u5f53\u524d\u8fd9\u4e00\u9875(\u53ea\u8bb0\u4e0b,\u6b64\u523b\u4ec0\u4e48\u4e5f\u4e0d\u52a8);[keep] \u4e3a false \u65f6\u64a4\u9500\u3002\u501f\u6765\u7684(\u7528\u6237\u81ea\u5df1\u7684)\u90a3\u4e00\u9875\u672c\u6765\u5c31\u4e0d\u968f\u4efb\u52a1\u5173,
     * \u4e0d\u7528\u7559\u3002\u53ea\u8bb0\u4e00\u9875:\u518d\u6807\u522b\u7684\u6807\u7b7e\u5c31\u6362\u6210\u5b83\u3002
     */
    override suspend fun keepOpen(keep: Boolean, reason: String): KeepOpenResult? {
        val now = keptNow ?: throw UnsupportedOperationException("no page keeper")
        val pool = pool ?: throw UnsupportedOperationException(NO_POOL)
        if (!keep) {
            val had = keepMark
            keepMark = null
            return KeepOpenResult(false, had?.tabId, null, null, null, KEEP_OPEN_HOURS)
        }
        val tab = currentTab() ?: return crashedTab()?.let { throw WebTabCrashed(it) }
        if (tab.crashed) throw WebTabCrashed(tab.id)
        if (pool.isExternal(tab.id)) throw WebTabIsUsers(tab.id)
        val (u, title) = withContext(Dispatchers.Main) { tab.view.url to tab.view.title }
        keepMark = KeepMark(tab.id, reason)
        Log.i(TAG, "tab ${tab.id} marked to keep running after the task")
        return KeepOpenResult(true, tab.id, u, title?.takeIf { it.isNotBlank() }, u?.let(WebUrlPolicy::host), KEEP_OPEN_HOURS, replaces = now()?.host)
    }

    override suspend fun siteMode(): String? =
        currentTab()?.takeIf { !it.crashed }?.let { if (it.devtools.isMobile(it)) "mobile" else "desktop" }

    /** \u8bb0\u4e0b\u5f53\u524d\u7ad9\u70b9\u7528\u54ea\u4e00\u7248,\u6309\u65b0\u7248\u672c\u91cd\u65b0\u6253\u5f00\u5f53\u524d\u9875\u5e76\u7b49\u5b83\u5b89\u9759\u3002 */
    override suspend fun setSiteMode(mobile: Boolean): SiteModeResult? {
        val tab = currentTab() ?: return crashedTab()?.let { throw WebTabCrashed(it) }
        if (tab.crashed) throw WebTabCrashed(tab.id)
        if (pool?.isLocked(tab.id) == true) throw WebTabHandedOver(tab.id)
        val u = url(tab)?.takeIf { it.startsWith("http") } ?: return null
        val site = WebUrlPolicy.host(u) ?: return null
        tab.devtools.setSiteMode(site, mobile)
        tab.load(u, NAVIGATE_TIMEOUT_MS)
        if (tab.crashed) throw WebTabCrashed(tab.id)
        if (tab.lastLoadFinished) awaitQuiet(tab, QUIET_MS, CAP_MS)
        return SiteModeResult(site, tab.devtools.isMobile(tab), tab.lastLoadFinished)
    }

    // ---------- \u7f51\u7edc\u8bb0\u5f55\u4e0e\u7b49\u5f85 ----------

    override suspend fun captures(urlContains: String?, method: String?, sinceLastAction: Boolean): List<CapturedResponse> {
        val tab = netTab() ?: return emptyList()
        val n = NetworkTracker.of(tab, clock) ?: throw DevtoolsUnavailable()
        return n.list(urlContains, method, sinceLastAction)
    }

    override suspend fun capture(id: String): CapturedResponse? {
        val tab = netTab() ?: return null
        val n = NetworkTracker.of(tab, clock) ?: throw DevtoolsUnavailable()
        return n.get(id)
    }

    /** \u6587\u5b57\u6761\u4ef6\u8bfb\u6574\u9875\u6b63\u6587(\u4e0d\u6eda\u52a8,\u4e0d\u52a8\u9875\u9762);\u7f51\u7edc\u7a7a\u95f2\u8981 DevTools\u3002 */
    override suspend fun waitFor(kind: WaitKind, value: String?, timeoutMs: Long): WaitOutcome {
        val start = clock()
        val tab = netTab() ?: return WaitOutcome(kind == WaitKind.TEXT_ABSENT, 0, null)
        if (kind == WaitKind.NETWORK_IDLE) {
            val n = NetworkTracker.of(tab, clock) ?: throw DevtoolsUnavailable()
            val met = n.awaitIdle(timeoutMs - (clock() - start))
            return WaitOutcome(met, clock() - start, url(tab))
        }
        val want = collapse(value.orEmpty())
        val deadline = start + timeoutMs
        while (true) {
            if (tab.crashed) throw WebTabCrashed(tab.id)
            val met = when (kind) {
                WaitKind.URL_CONTAINS -> url(tab).orEmpty().contains(value.orEmpty(), ignoreCase = true)
                else -> {
                    dialogGuard(tab)
                    val raw = script(tab).readPage(WAIT_TEXT_CHARS, 0, scroll = false)
                    val text = (runCatching { Json.parseToJsonElement(raw) as? JsonObject }.getOrNull()?.get("text") as? JsonPrimitive)?.content.orEmpty()
                    collapse(text).contains(want, ignoreCase = true) == (kind == WaitKind.TEXT_PRESENT)
                }
            }
            if (met || clock() >= deadline) return WaitOutcome(met, clock() - start, url(tab))
            delay(WAIT_POLL_MS)
        }
    }

    /** \u8ba9 [tab] \u7684\u9875\u9762\u811a\u672c\u628a\u4e00\u4e2a blob: \u7f51\u5740\u8bfb\u51fa\u6765(\u4e0b\u8f7d\u7528)\u3002 */
    internal suspend fun readBlob(tab: WebTab, url: String, maxBytes: Long): PageScript.Blob = script(tab).readBlob(url, maxBytes)

    /** \u9875\u9762\u5728\u6307\u5411 [url] \u7684\u94fe\u63a5\u4e0a\u7ed9\u7684\u4e0b\u8f7d\u540d(`<a download>`);\u6ca1\u6709\u3001\u6216\u9875\u9762\u8bfb\u4e0d\u5230\u65f6\u4e3a null\u3002 */
    internal suspend fun downloadName(tab: WebTab, url: String): String? = script(tab).downloadName(url)

    /** \u672c\u4efb\u52a1\u7684\u4e0b\u8f7d(\u6c99\u7bb1\u8def\u5f84\u3001\u5927\u5c0f\u3001\u7c7b\u578b\u3001\u72b6\u6001);\u6ca1\u6709\u5de5\u4f5c\u533a\u65f6\u62a5\u4e0d\u53ef\u7528\u3002 */
    override suspend fun downloads(): List<DownloadInfo> =
        files?.downloads?.list() ?: throw UnsupportedOperationException(DOWNLOADS_UNAVAILABLE)

    /**
     * \u4e0a\u4f20:\u5148\u628a\u5de5\u4f5c\u533a\u6587\u4ef6\u767b\u8bb0\u4e3a\u300c\u5f85\u4ea4\u300d,\u518d\u771f\u5b9e\u70b9\u4e00\u4e0b\u6587\u4ef6\u63a7\u4ef6;\u9875\u9762\u5f39\u51fa\u9009\u62e9\u6846\u65f6\u4ea4\u51fa\u8fd9\u4e9b\u6587\u4ef6\u3002
     * \u8def\u5f84\u4e0d\u5728\u5de5\u4f5c\u533a\u3001\u4e0d\u5b58\u5728(\u5de5\u5177\u5c42\u5df2\u68c0\u67e5,\u8fd9\u91cc\u4ea4\u51fa\u524d\u518d\u6838\u4e00\u6b21)\u5206\u522b\u62a5 path_outside_workspace / file_not_found\u3002
     * \u70b9\u4e86\u5374\u6ca1\u6709\u5f39\u51fa\u9009\u62e9\u6846:\u5982\u5b9e\u8bf4,\u5f85\u4ea4\u7684\u6587\u4ef6\u4f5c\u5e9f\u3002
     */
    override suspend fun upload(ref: String, snapshotId: String, paths: List<String>): ActionResult {
        val tab = when (val r = ready()) { is Ready.Fail -> return r.result; is Ready.Tab -> r.tab }
        val f = files ?: return ActionResult.Failed(UPLOAD_UNAVAILABLE)
        val t = resolve(tab, ref, snapshotId) ?: return STALE
        val prepared = when (val u = withContext(Dispatchers.IO) { f.prepareUpload(paths) }) {
            is WebFiles.Upload.Refused -> return ActionResult.Failed(u.error)
            is WebFiles.Upload.Ok -> u
        }
        // \u4ea4\u7ed9\u9875\u9762\u7684\u662f\u4e2d\u8f6c\u533a\u91cc\u7684\u526f\u672c:\u9009\u62e9\u6846\u53d6\u8d70\u4e86\u5c31\u7559\u4e00\u9635(\u9875\u9762\u63d0\u4ea4\u65f6\u624d\u8bfb),\u6ca1\u53d6\u8d70\u9a6c\u4e0a\u5220
        var handed = false
        try {
            val p = when (val hit = reachable(tab, t)) {
                is Reach.Point -> hit
                is Reach.Blocked -> return hit.result
            }
            withContext(Dispatchers.Main) { tab.pendingUpload = prepared.uris }
            val r = verified(tab, t.relocatedTo) {
                click(tab, p)
                true
            }
            handed = withContext(Dispatchers.Main) { (tab.pendingUpload == null).also { tab.pendingUpload = null } }
            return uploadResult(r, handed, prepared)
        } finally {
            f.release(prepared.staged, consumed = handed)
        }
    }

    /** [x]\u3001[y] \u662f view \u50cf\u7d20(\u539f\u751f\u89e6\u6478\u7528),[cssX]\u3001[cssY] \u662f\u9875\u9762\u89c6\u53e3\u7684 CSS \u50cf\u7d20(DevTools \u7528)\u3002 */
    internal sealed interface Reach {
        class Point(val x: Int, val y: Int, val cssX: Int, val cssY: Int) : Reach
        class Blocked(val result: ActionResult) : Reach
    }

    internal sealed interface Focus {
        /** [target] \u4e3a null \u8868\u793a\u6ca1\u7ed9\u7f16\u53f7,\u7528\u5f53\u524d\u7126\u70b9\u3002 */
        class Ok(val target: Target?) : Focus {
            val relocatedTo: String? get() = target?.relocatedTo
        }
        class Fail(val result: ActionResult) : Focus
    }

    /**
     * \u52a8\u4f5c\u4e4b\u540e\u7684\u7b49\u5f85\u3002\u9875\u9762\u5b89\u9759\u7167\u65e7\u7b49(\u4e0a\u9650 [CAP_MS]);\u6709 DevTools \u65f6,\u672c\u6b21\u52a8\u4f5c\u53d1\u51fa\u7684\u8bf7\u6c42\u8fd8\u5728\u9014\u624d\u5f80\u540e\u7b49,
     * \u5408\u8ba1\u81f3\u591a [SETTLE_CAP_MS](\u89c1 [SettlePolicy]),\u8fd4\u56de\u7f51\u7edc\u662f\u5426\u9759\u4e0b\u6765;\u6ca1\u6709 DevTools \u65f6\u8fd4\u56de null\u3002
     */
    internal suspend fun settle(tab: WebTab, net: NetworkTracker? = null): Boolean? {
        val n = net ?: NetworkTracker.of(tab, clock)
        if (n == null) {
            awaitQuiet(tab, QUIET_MS, CAP_MS)
            return null
        }
        return SettlePolicy.settle(clock, { cap -> awaitQuiet(tab, QUIET_MS, cap) }, n::actionBusy, CAP_MS, SETTLE_CAP_MS, POLL_MS)
    }

    /** \u53d1\u51fa\u8fc7 DevTools \u8f93\u5165\u4e8b\u4ef6\u540e\u5931\u8d25:\u9875\u9762\u53ef\u80fd\u5df2\u6536\u5230,\u8fd9\u6b21\u52a8\u4f5c\u4e0d\u80fd\u6362\u539f\u751f\u8f93\u5165\u518d\u505a\u4e00\u904d\u3002 */
    internal class InputUncertain : Exception()

    /**
     * \u6bcf\u4e2a CSS \u50cf\u7d20\u5360\u591a\u5c11 view \u50cf\u7d20:\u6309\u6d4f\u89c8\u5668\u7ed9\u7684\u89c6\u53e3\u5bbd(\u684c\u9762\u7248\u65f6\u662f\u4eff\u771f\u7684\u5bbd\u5ea6,\u4e0d\u662f view \u5bbd)\u3002
     * \u4e0d\u8bfb\u9875\u9762\u811a\u672c\u91cc\u7684 innerWidth:\u9875\u9762\u80fd\u6539\u5199\u5b83,\u628a\u70b9\u51fb\u5f15\u5230\u522b\u5904\u3002
     */
    internal suspend fun InputTrack.cssScale(tab: WebTab): Double = CdpGeometry.scale(viewSize(tab).first, viewportCssWidth())

    internal sealed interface Spot {
        class At(val x: Double, val y: Double, val relocatedTo: String?) : Spot
        class Fail(val result: ActionResult) : Spot
    }

    internal suspend fun url(tab: WebTab): String? = withContext(Dispatchers.Main) { tab.view.url }
    internal suspend fun title(tab: WebTab): String = withContext(Dispatchers.Main) { tab.view.title.orEmpty() }
    @Synchronized
    internal fun nextId() = ++counter

    internal companion object {
        const val TAG = "OrbitWebScreen"
        /** \u6bcf\u6b21 DevTools \u8f93\u5165\u8c03\u7528\u7684\u4e0a\u9650;\u540e\u53f0\u9875\u9762\u5361\u4f4f\u65f6\u4e0d\u4e3a\u5b83\u62d6\u4f4f\u52a8\u4f5c\u3002 */
        const val INPUT_TIMEOUT_MS = 3_000L
        const val MAX_LISTED_OPTIONS = 30
        val SELECT_ALL = CdpKeys.parseCombo("Control+A")!!
        val BACKSPACE = CdpKeys.parseCombo("Backspace")!!
        const val NOT_A_SELECT = "not_a_select"
        const val SELECT_DISABLED = "select_disabled"
        const val OPTION_DISABLED = "option_disabled"
        const val NO_SUCH_OPTION = "no_such_option"
        const val SELECT_NOT_APPLIED = "select_not_applied"
        val UNCERTAIN = ActionResult.Failed("input_uncertain")
        const val KEEP_SNAPSHOTS = 4
        const val QUIET_MS = 500L
        const val CAP_MS = 3_000L
        /** \u6709 DevTools \u65f6\u52a8\u4f5c\u540e\u7b49\u300c\u7f51\u7edc\u7a7a\u95f2 + \u9875\u9762\u5b89\u9759\u300d\u7684\u603b\u4e0a\u9650\u3002 */
        const val SETTLE_CAP_MS = 5_000L
        const val WAIT_POLL_MS = 250L
        /** \u8bfb\u9875\u524d\u7b49\u6b63\u6587\u7a33\u5b9a:\u6bcf [CONTENT_POLL_MS] \u53d6\u4e00\u6b21\u6837,\u8fde\u7eed\u8fd9\u4e48\u591a\u6b21\u4e0d\u53d8\u7b97\u7a33\u5b9a;\u4e00\u4e2a\u5b57\u90fd\u6ca1\u6709\u65f6\u8981\u66f4\u4e45\u3002 */
        const val CONTENT_POLL_MS = 250L
        const val CONTENT_STABLE_POLLS = 2
        const val CONTENT_EMPTY_POLLS = 6
        const val CONTENT_CAP_MS = 4_000L
        const val CONTENT_AFTER_SCROLL_CAP_MS = 2_500L
        /** \u5168\u8fdb\u7a0b\u540c\u65f6\u5f00\u7740\u7684\u8bfb\u9875\u540e\u53f0\u6807\u7b7e\u81f3\u591a\u51e0\u4e2a;\u591a\u7684\u6392\u961f\u3002 */
        const val BACKGROUND_READS = 3
        val backgroundReads = Semaphore(BACKGROUND_READS)
        const val BACKGROUND_CRASHED = "the page crashed while loading"
        const val BACKGROUND_DOWNLOAD = "the address is a file download, not a page"
        const val BACKGROUND_DIALOG = "the page opened a JavaScript dialog while loading"
        const val WAIT_TEXT_CHARS = 200_000
        /** \u95ee\u9875\u9762\u8981\u4e0b\u8f7d\u540d\u662f\u4e00\u6b21\u811a\u672c\u5f80\u8fd4,\u901a\u5e38\u51e0\u5341\u6beb\u79d2;\u9875\u9762\u5361\u4f4f\u65f6\u4e0d\u4e3a\u5b83\u62d6\u4f4f\u52a8\u4f5c\u7ed3\u679c\u3002 */
        const val DOWNLOAD_NAMING_CAP_MS = 1_500L
        const val POLL_MS = 100L
        const val FOCUS_QUIET_MS = 150L
        const val FOCUS_CAP_MS = 800L
        const val READBACK_QUIET_MS = 200L
        const val READBACK_CAP_MS = 1_500L
        const val SCROLL_SWIPE_MS = 300L
        /** \u505c\u7559\u65f6\u987a\u624b\u90a3\u4e00\u4e0b\u6ed1\u5f97\u6162\u4e9b,\u4e0d\u5e26\u51fa\u60ef\u6027\u3002 */
        const val IDLE_SWIPE_MS = 450L
        const val SCROLL_QUIET_MS = 300L
        const val SCROLL_CAP_MS = 2_000L
        const val MIN_SCROLL_PX = 40
        const val TYPE_ATTEMPTS = 2
        const val FOCUS_TAPS = 2

        const val NO_TAB = "no_tab_open"
        const val TAB_CRASHED = "tab_crashed"
        const val NO_HISTORY = "no_history"
        const val KEY_NOT_ALLOWED = "key_not_allowed"
        const val NO_FOCUS = "no_focus"
        const val NOT_EDITABLE = "not_editable"
        const val FOCUS_MOVED = "focus_moved"
        const val HANDED_OVER = "handed_over"
        const val UPLOAD_UNAVAILABLE = "upload_unavailable"
        const val UPLOAD_NOT_OPENED = "upload_not_opened"
        const val DOWNLOADS_UNAVAILABLE = "downloads are not available yet"
        const val OBSCURED = "obscured"
        const val OFFSCREEN = "offscreen"
        const val NO_POOL = "this web port has no tab pool"
        /** \u7f29\u56de\u53cc\u6307\u653e\u5927:\u81f3\u591a\u7f29\u51e0\u4e0b,\u6bcf\u4e0b\u4e4b\u540e\u7b49\u9875\u9762\u6362\u597d\u3002 */
        const val UNZOOM_STEPS = 12
        const val UNZOOM_SETTLE_MS = 120L
        /** \u89c6\u89c9\u89c6\u53e3\u6bd4\u6392\u7248\u89c6\u53e3\u7a84\u6216\u632a\u5f00\u4e86(\u7528\u6237\u653e\u5927\u8fc7)\u65f6\u4e3a "1"\u3002 */
        const val PINCH_PROBE = "(function(){var v=window.visualViewport;if(!v)return '0';" +
            "return (v.width<window.innerWidth*0.98||v.offsetLeft>1||v.offsetTop>1)?'1':'0';})()"
        const val NAVIGATE_TIMEOUT_MS = 20_000L
        /** \u7cfb\u7edf\u62d2\u7edd\u660e\u6587 http \u65f6\u6d4f\u89c8\u5668\u7ed9\u7684\u9519\u8bef\u7801\u3002 */
        internal const val CLEARTEXT = "ERR_CLEARTEXT_NOT_PERMITTED"
        /** \u53ea\u6709\u65e0\u969c\u788d\u6811\u77e5\u9053\u7684\u5143\u7d20\u5728 [Target.ref] \u91cc\u7684\u524d\u7f00;\u9875\u9762\u811a\u672c\u8ba4\u4e0d\u5f97\u5b83,\u6309\u7f16\u53f7\u67e5\u90fd\u5f53\u5143\u7d20\u4e0d\u5728\u3002 */
        const val DEVTOOLS_REF = "devtools:"
        val STALE = ActionResult.Failed("ref_expired")

        /** \u7f51\u9875\u4e0a\u53ea\u63a5\u53d7\u56de\u8f66\u3001\u9000\u683c\u3001\u5220\u9664\u3001Tab\u3001\u65b9\u5411\u952e\u3001\u7ffb\u9875\u952e\u3002 */
        val ALLOWED_KEYS = setOf(
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_DEL, KeyEvent.KEYCODE_FORWARD_DEL,
            KeyEvent.KEYCODE_TAB, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_PAGE_DOWN,
        )

        internal val BLANK = Regex("[\\s\\u200B\\u200C\\u200D\\uFEFF]+")
        fun collapse(s: String) = s.replace(BLANK, " ").trim()
    }
}
