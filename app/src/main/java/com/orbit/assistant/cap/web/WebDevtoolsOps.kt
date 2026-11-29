package com.orbit.assistant.cap.web

import android.util.Log
import com.orbit.assistant.core.cap.web.cdp.CdpGeometry
import com.orbit.assistant.core.cap.web.cdp.CdpSession
import com.orbit.assistant.core.cap.web.cdp.CdpTimeoutException
import com.orbit.assistant.core.cap.web.cdp.InputOutcome
import com.orbit.assistant.core.cap.web.cdp.InputTrack
import com.orbit.assistant.core.cap.web.cdp.input
import com.orbit.assistant.core.cap.web.cdp.mouseClick
import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.core.screen.uistate.Relocation
import com.orbit.assistant.core.screen.uistate.UiElement
import com.orbit.assistant.core.screen.uistate.relocate
import com.orbit.assistant.core.cap.web.DEVTOOLS_UNAVAILABLE
import com.orbit.assistant.core.cap.web.ElementProbe
import com.orbit.assistant.core.cap.web.WebPoint
import com.orbit.assistant.core.cap.web.WebTabCrashed
import com.orbit.assistant.core.cap.web.WebTabHandedOver
import com.orbit.assistant.cap.web.cdp.NetworkTracker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.min
import kotlin.math.roundToInt
import com.orbit.assistant.cap.web.WebScreen.InputUncertain
import com.orbit.assistant.cap.web.WebScreen.PageState
import com.orbit.assistant.cap.web.WebScreen.Reach
import com.orbit.assistant.cap.web.WebScreen.Snap
import com.orbit.assistant.cap.web.WebScreen.Spot
import com.orbit.assistant.cap.web.WebScreen.Target
import com.orbit.assistant.cap.web.WebScreen.Companion.TAG
import com.orbit.assistant.cap.web.WebScreen.Companion.INPUT_TIMEOUT_MS
import com.orbit.assistant.cap.web.WebScreen.Companion.POLL_MS
import com.orbit.assistant.cap.web.WebScreen.Companion.UPLOAD_NOT_OPENED
import com.orbit.assistant.cap.web.WebScreen.Companion.OBSCURED
import com.orbit.assistant.cap.web.WebScreen.Companion.OFFSCREEN
import com.orbit.assistant.cap.web.WebScreen.Companion.DEVTOOLS_REF
import com.orbit.assistant.cap.web.WebScreen.Companion.STALE

// \u7f51\u9875\u5c4f:\u8c03\u8bd5\u534f\u8bae\u8fde\u63a5\u3001\u7f51\u7edc\u9759\u9ed8\u7b49\u5f85\u3001\u70b9\u51fb\u4e0e\u5750\u6807\u6362\u7b97
/** \u7f51\u7edc\u4e0e\u7b49\u5f85\u7528\u7684\u5f53\u524d\u6807\u7b7e:\u5d29\u6e83\u3001\u63a5\u7ba1\u4e2d\u7167\u8bfb\u9875\u7684\u89c4\u77e9\u629b\u51fa;\u6ca1\u6709\u6807\u7b7e\u4e3a null\u3002 */
internal fun WebScreen.netTab(): WebTab? {
    crashedTab()?.takeIf { currentTab() == null }?.let { throw WebTabCrashed(it) }
    val tab = currentTab() ?: return null
    if (tab.crashed) throw WebTabCrashed(tab.id)
    if (pool?.isLocked(tab.id) == true) throw WebTabHandedOver(tab.id)
    return tab
}

internal fun WebScreen.crashedTab(): String? = taskId?.let { pool?.crashedTab(it) }

internal fun WebScreen.uploadResult(r: ActionResult, handed: Boolean, prepared: WebFiles.Upload.Ok): ActionResult {
    if (r !is ActionResult.Ok) return r
    return if (handed) {
        r.copy(changed = true, hint = listOfNotNull(r.hint, "Gave ${prepared.names.size} file(s) to the page: ${prepared.names.joinToString()}.").joinToString(" "))
    } else {
        ActionResult.Failed(UPLOAD_NOT_OPENED)
    }
}

/**
 * \u7f16\u53f7 → \u9875\u9762\u91cc\u8fd8\u5728\u7684\u5143\u7d20\u3002\u5feb\u7167\u91cc\u7684\u5143\u7d20\u8fd8\u8fde\u5728\u6587\u6863\u4e0a\u5c31\u76f4\u63a5\u7528(\u9875\u9762\u5143\u7d20\u6709\u771f\u5b9e\u8eab\u4efd,\u4e0d\u6015\u5217\u8868\u590d\u7528);
 * \u5df2\u4e0d\u5728(\u91cd\u65b0\u6e32\u67d3\u3001\u6362\u4e86\u9875\u9762)\u65f6\u91cd\u8bfb\u4e00\u5c4f,\u6309 M1 \u7684\u89c4\u5219\u627e\u552f\u4e00\u5bf9\u5e94\u8005,\u627e\u4e0d\u5230\u4e3a null(ref_expired)\u3002
 * \u4e24\u6761\u8def\u90fd\u4f1a\u628a\u5143\u7d20\u6eda\u8fdb\u89c6\u53e3\u4e2d\u592e\u3002
 */
internal suspend fun WebScreen.resolve(tab: WebTab, ref: String, snapshotId: String): Target? {
    val snap = synchronized(history) { history.firstOrNull { it.id == snapshotId } } ?: return null
    if (snap.tab !== tab || snap.key == null) return null
    val index = ref.removePrefix("@e").toIntOrNull()?.minus(1) ?: return null
    val element = snap.snapshot.elements.getOrNull(index) ?: return null
    val s = script(tab)
    val pageRef = snap.pageRef(ref)
    if (pageRef != null) {
        if (s.centerOf(pageRef, snap.key) != null) return Target(snap.key, pageRef, element, null, snap.scale)
    } else {
        devtoolsTarget(tab, snap, ref, snap.key, element, null)?.let { return it }
    }
    val key = "w${tab.id}-r${++internalReads}"
    val fresh = read(tab, key, key, fuse = true)
    val shortSide = min(fresh.snapshot.width, fresh.snapshot.height)
    val found = relocate(snap.locators[index], snap.locators, fresh.locators, shortSide) as? Relocation.Found ?: return null
    val ref = "@e${found.index + 1}"
    val now = fresh.snapshot.elements[found.index]
    val freshRef = fresh.pageRef(ref) ?: return devtoolsTarget(tab, fresh, ref, key, now, now.name)
    if (s.centerOf(freshRef, key) == null) return null
    return Target(key, freshRef, now, now.name, fresh.scale)
}

/** \u53ea\u6709\u65e0\u969c\u788d\u6811\u77e5\u9053\u7684\u5143\u7d20:\u7ecf DevTools \u6eda\u8fdb\u89c6\u53e3\u3001\u91cd\u65b0\u53d6\u6846;\u4f1a\u8bdd\u6ca1\u4e86\u3001\u5143\u7d20\u5df2\u4e0d\u5728\u65f6\u4e3a null\u3002 */
internal suspend fun WebScreen.devtoolsTarget(tab: WebTab, snap: Snap, ref: String, key: String, element: UiElement, relocatedTo: String?): Target? {
    val anchor = snap.anchors[ref] ?: return null
    val session = tab.devtools.session(tab) ?: return null
    val placed = ElementProbe(session).locate(anchor) ?: return null
    val (w, h) = viewSize(tab)
    val x = (placed.x * snap.scale).roundToInt()
    val y = (placed.y * snap.scale).roundToInt()
    val point = (x to y).takeIf { x in 0 until w && y in 0 until h }
    return Target(key, "$DEVTOOLS_REF${anchor.backendId}", element, relocatedTo, snap.scale, devtools = true, point = point, covered = placed.onTop == false,
        cssPoint = placed.x.roundToInt() to placed.y.roundToInt())
}

// \u76ee\u6807\u4e2d\u5fc3\u70b9\u4e0a\u771f\u662f\u5b83\u81ea\u5df1(\u6216\u5b83\u7684\u5b50\u5b59)\u624d\u70b9;\u88ab\u76d6\u4f4f\u65f6\u8bf4\u51fa\u76d6\u4f4f\u5b83\u7684\u662f\u4ec0\u4e48
internal suspend fun WebScreen.reachable(tab: WebTab, t: Target): Reach = if (t.devtools) {
    when {
        t.point == null || t.cssPoint == null -> Reach.Blocked(ActionResult.Failed(OFFSCREEN))
        t.covered -> Reach.Blocked(ActionResult.Failed(OBSCURED))
        else -> Reach.Point(t.point.first, t.point.second, t.cssPoint.first, t.cssPoint.second)
    }
} else when (val hit = script(tab).hitTest(t.ref, t.key)) {
    is HitResult.Hit -> Reach.Point(px(hit.x, t.scale), px(hit.y, t.scale), hit.x, hit.y)
    is HitResult.Obscured -> Reach.Blocked(
        ActionResult.Failed(OBSCURED, hint = hit.byName.takeIf { it.isNotBlank() }?.let { "Covered by \u300c$it\u300d." }),
    )
    HitResult.Offscreen -> Reach.Blocked(ActionResult.Failed(OFFSCREEN))
    HitResult.Gone -> Reach.Blocked(STALE)
}

// \u6307\u7eb9\u4e0d\u7b97\u975e\u8f93\u5165\u6846\u7684\u7126\u70b9:\u70b9\u4e00\u4e0b\u6309\u94ae\u8ba9\u5b83\u83b7\u5f97\u7126\u70b9\u4e0d\u662f\u300c\u754c\u9762\u53d8\u4e86\u300d
internal suspend fun WebScreen.state(tab: WebTab): PageState {
    val snap = read(tab, null, "w${tab.id}-state").snapshot
    val fingerprint = snap.elements.map { e -> listOf(e.role, e.name, e.bounds, e.editable && e.focused) }.hashCode()
    // \u5f39\u6846\u6302\u7740\u65f6\u9875\u9762\u811a\u672c\u505c\u7740,\u53d8\u52a8\u8ba1\u6570\u8bfb\u4e0d\u5230
    val mutations = if (snap.web?.dialog != null) -1L else script(tab).mutationCount()
    return PageState(snap.web?.url, mutations, fingerprint)
}

/** \u52a8\u4f5c\u5f00\u59cb\u524d\u8c03:\u6709 DevTools \u65f6\u62ff\u5230(\u5fc5\u8981\u65f6\u6253\u5f00)\u8fd9\u4e2a\u6807\u7b7e\u7684\u7f51\u7edc\u8bb0\u5f55,\u5e76\u8bb0\u4e0b\u300c\u8fd9\u6b21\u52a8\u4f5c\u4ece\u8fd9\u91cc\u5f00\u59cb\u300d\u3002 */
internal suspend fun WebScreen.network(tab: WebTab): NetworkTracker? = NetworkTracker.of(tab, clock)?.also { it.markAction() }

/** \u8fde\u7eed [quietMs] \u6ca1\u6709\u9875\u9762\u53d8\u52a8\u3001\u5730\u5740\u4e0d\u53d8\u4e14\u4e3b\u6587\u6863\u4e0d\u5728\u52a0\u8f7d\u65f6\u4e3a\u5b89\u9759;\u5230 [capMs] \u8fd8\u4e0d\u5b89\u9759\u5c31\u8fd4\u56de false\u3002 */
internal suspend fun WebScreen.awaitQuiet(tab: WebTab, quietMs: Long, capMs: Long): Boolean {
    // \u9875\u9762\u5f39\u6846\u6302\u7740:\u9875\u9762\u505c\u7740,\u4e0d\u4f1a\u518d\u53d8,\u4e5f\u8bfb\u4e0d\u52a8
    if (tab.dialogs.current != null) return true
    val s = script(tab)
    val deadline = clock() + capMs
    var lastMut = s.mutationCount()
    var lastUrl = url(tab)
    var since = clock()
    while (true) {
        delay(POLL_MS)
        if (tab.crashed) return false
        // \u52a8\u4f5c\u5f39\u51fa\u4e86\u9875\u9762\u5f39\u6846:\u9875\u9762\u505c\u7740,\u4e0d\u4f1a\u518d\u53d8,\u4e5f\u8bfb\u4e0d\u52a8
        if (tab.dialogs.current != null) return true
        val m = s.mutationCount()
        val u = url(tab)
        val now = clock()
        if (m != lastMut || u != lastUrl) {
            lastMut = m
            lastUrl = u
            since = now
        }
        if (!tab.loading && now - since >= quietMs) return true
        if (now >= deadline) return false
    }
}

/** \u8fd9\u4e2a\u6807\u7b7e\u6b64\u523b\u80fd\u7528\u6765\u8f93\u5165\u7684\u4f1a\u8bdd;\u6ca1\u6709\u3001\u5df2\u65ad\u3001\u6216 Input \u5361\u4f4f\u8fc7\u7684\u4e3a null\u3002 */
internal fun WebScreen.devtools(tab: WebTab): CdpSession? {
    val s = runCatching { tab.devtools.session(tab) }.getOrNull()?.takeIf { !it.closed.value } ?: return null
    return s.takeIf { synchronized(inputStuck) { inputStuck[tab] } !== s }
}

/**
 * \u7528 DevTools \u505a\u4e00\u6b21\u8f93\u5165 [block]:\u505a\u5b8c\u4e3a true;\u4e00\u4e2a\u4e8b\u4ef6\u90fd\u6ca1\u9001\u51fa\u53bb(\u6ca1\u6709\u4f1a\u8bdd\u3001\u4f1a\u8bdd\u5df2\u65ad\u3001\u7b2c\u4e00\u53d1\u5c31\u88ab\u62d2)\u4e3a false,
 * \u8c03\u7528\u65b9\u53ef\u4ee5\u6539\u8d70\u539f\u751f\u8f93\u5165;\u9001\u51fa\u8fc7\u4e8b\u4ef6\u540e\u5931\u8d25(\u542b\u8d85\u65f6)\u629b [InputUncertain],\u6309\u7740\u7684\u952e\u5df2\u62ac\u8d77\u3002
 */
internal suspend fun WebScreen.cdp(tab: WebTab, what: String, block: suspend InputTrack.() -> Unit): Boolean {
    val s = devtools(tab) ?: return false
    return when (val o = s.input(INPUT_TIMEOUT_MS, pacing, block)) {
        is InputOutcome.Done -> true
        is InputOutcome.NotSent -> {
            stuckIfTimedOut(tab, s, o.error)
            Log.w(TAG, "devtools $what not sent, using native input", o.error)
            false
        }
        is InputOutcome.Uncertain -> {
            stuckIfTimedOut(tab, s, o.error)
            Log.w(TAG, "devtools $what failed after sending input; not retrying", o.error)
            throw InputUncertain()
        }
    }
}

/** \u6eda\u8f6e\u53ea\u7ed9\u684c\u9762\u7248\u3001\u4e14\u6b63\u6302\u5728\u7a97\u53e3\u4e0a\u663e\u793a\u7684\u6807\u7b7e\u7528:\u540e\u53f0(\u6ca1\u5728\u753b)\u7684\u9875\u9762\u4e0a\u6eda\u8f6e\u4f1a\u5361\u4f4f Input\u3002 */
internal suspend fun WebScreen.wheelable(tab: WebTab): Boolean = !tab.devtools.isMobile(tab) && withContext(Dispatchers.Main) {
    val v = tab.view
    v.isAttachedToWindow && v.isShown && v.windowVisibility == android.view.View.VISIBLE
}

internal fun WebScreen.stuckIfTimedOut(tab: WebTab, s: CdpSession, e: Throwable) {
    if (e is CdpTimeoutException) synchronized(inputStuck) { inputStuck[tab] = s }
}

internal suspend fun WebScreen.click(tab: WebTab, p: Reach.Point) {
    if (!cdp(tab, "click") { mouseClick(p.cssX.toDouble(), p.cssY.toDouble()) }) input(tab).tap(p.x, p.y)
}

/** \u843d\u70b9\u6362\u6210 CSS \u50cf\u7d20:\u7f16\u53f7\u6309\u70b9\u51fb\u7684\u89c4\u5219\u89e3\u6790\u5e76\u505a\u906e\u6321\u68c0\u67e5;\u5750\u6807\u662f view \u50cf\u7d20,\u6309\u6b64\u523b\u7684\u89c6\u53e3\u5bbd\u6362\u7b97\u3002 */
internal suspend fun WebScreen.cssPoint(tab: WebTab, at: WebPoint): Spot = when (at) {
    is WebPoint.Ref -> {
        val t = resolve(tab, at.ref, at.snapshotId)
        if (t == null) Spot.Fail(STALE) else when (val hit = reachable(tab, t)) {
            is Reach.Point -> Spot.At(hit.cssX.toDouble(), hit.cssY.toDouble(), t.relocatedTo)
            is Reach.Blocked -> Spot.Fail(hit.result)
        }
    }
    is WebPoint.Xy -> {
        val k = (devtools(tab)?.input(INPUT_TIMEOUT_MS) { cssScale(tab) } as? InputOutcome.Done)?.value
        if (k == null) Spot.Fail(ActionResult.Failed(DEVTOOLS_UNAVAILABLE)) else Spot.At(CdpGeometry.toCss(at.x, k), CdpGeometry.toCss(at.y, k), null)
    }
}

internal suspend fun WebScreen.viewSize(tab: WebTab): Pair<Int, Int> = withContext(Dispatchers.Main) {
    val v = tab.view
    if (v.width > 0 && v.height > 0) v.width to v.height else host.width to host.height
}

internal fun WebScreen.px(css: Int, scale: Double) = (css * scale).roundToInt()
