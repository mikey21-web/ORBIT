package com.orbit.assistant.cap.web

import android.util.Log
import com.orbit.assistant.core.cap.web.cdp.CdpSession
import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.core.screen.uistate.ElementLocator
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import com.orbit.assistant.core.screen.uistate.UiElement
import com.orbit.assistant.core.cap.web.ElementProbe
import com.orbit.assistant.core.cap.web.PageTree
import com.orbit.assistant.core.screen.uistate.WebInfo
import com.orbit.assistant.core.screen.uistate.PageDialog
import com.orbit.assistant.core.cap.web.DIALOG_OPEN
import com.orbit.assistant.core.cap.web.WebUrlPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import com.orbit.assistant.cap.web.WebScreen.Ready
import com.orbit.assistant.cap.web.WebScreen.Snap
import com.orbit.assistant.cap.web.WebScreen.Companion.TAG
import com.orbit.assistant.cap.web.WebScreen.Companion.NO_TAB
import com.orbit.assistant.cap.web.WebScreen.Companion.TAB_CRASHED
import com.orbit.assistant.cap.web.WebScreen.Companion.HANDED_OVER
import com.orbit.assistant.cap.web.WebScreen.Companion.UNZOOM_STEPS
import com.orbit.assistant.cap.web.WebScreen.Companion.UNZOOM_SETTLE_MS
import com.orbit.assistant.cap.web.WebScreen.Companion.PINCH_PROBE

// \u7f51\u9875\u5c4f:\u8bfb\u9875\u5feb\u7167\u3001\u5bf9\u8bdd\u6846\u5feb\u7167\u3001\u5143\u7d20\u5b9a\u4f4d\u4e0e\u89c6\u53e3\u7f29\u653e
internal fun WebScreen.ready(): Ready {
    val tab = currentTab() ?: return Ready.Fail(ActionResult.Failed(if (crashedTab() != null) TAB_CRASHED else NO_TAB))
    if (tab.crashed) return Ready.Fail(ActionResult.Failed(TAB_CRASHED))
    // \u7528\u6237\u6b63\u5728\u63a5\u7ba1\u754c\u9762\u91cc\u64cd\u4f5c\u8fd9\u4e2a\u9875\u9762:Agent \u4e0d\u80fd\u540c\u65f6\u52a8\u5b83
    if (pool?.isLocked(tab.id) == true) return Ready.Fail(ActionResult.Failed(HANDED_OVER))
    // \u9875\u9762\u5f39\u6846\u6302\u7740\u65f6\u9875\u9762\u505c\u7740,\u70b9\u3001\u6253\u5b57\u90fd\u843d\u4e0d\u5230\u9875\u9762\u4e0a:\u5148\u56de\u8bdd
    if (tab.dialogs.current != null) return Ready.Fail(ActionResult.Failed(DIALOG_OPEN))
    return Ready.Tab(tab)
}

/** [fuse] \u4e3a\u771f\u4e14\u6807\u7b7e\u6709 DevTools \u4f1a\u8bdd\u65f6\u505a\u5143\u7d20\u878d\u5408;\u6838\u5b9e\u3001\u969c\u788d\u5224\u5b9a\u7528\u7684\u8bfb\u5c4f\u4e0d\u505a,\u4fdd\u6301\u5feb\u3002 */
internal suspend fun WebScreen.read(tab: WebTab, key: String?, id: String, fuse: Boolean = false): Snap {
    // \u5f39\u6846\u6302\u7740\u65f6\u9875\u9762\u811a\u672c\u505c\u7740,\u8bfb\u9875\u9762\u53ea\u4f1a\u7b49\u5230\u8d85\u65f6:\u53ea\u62a5\u5f39\u6846
    tab.dialogs.current?.let { d -> return dialogSnap(tab, id, d) }
    val s = script(tab)
    val urlBefore = url(tab)
    val mutBefore = s.mutationCount()
    val json = s.tree(key)
    val (w, h) = viewSize(tab)
    val urlAfter = url(tab)
    val root = runCatching { Json.parseToJsonElement(json) as? JsonObject }.getOrNull()
    val mut = (root?.get("mut") as? JsonPrimitive)?.longOrNull ?: mutBefore
    val vw = (root?.get("vw") as? JsonPrimitive)?.doubleOrNull?.takeIf { it > 0 }
    val info = WebInfo(urlAfter.orEmpty(), title(tab), tab.id, tab.httpErrorStatus)
    val parsed = PageTree.parse(json, w, h, id, info)
    val snapshot = parsed.copy(
        packageName = urlAfter?.let(WebUrlPolicy::host),
        changedDuringRead = urlBefore != urlAfter || mut != mutBefore,
    )
    val scale = vw?.let { w / it } ?: 1.0
    val session = if (fuse && snapshot.elements.isNotEmpty()) tab.devtools.session(tab) else null
    if (session != null) fused(tab, s, session, key, id, snapshot, scale, mut)?.let { return it }
    return Snap(id, tab, key, snapshot, locators(snapshot.elements), scale, mut)
}

/** \u5143\u7d20\u878d\u5408;DevTools \u8d85\u65f6\u3001\u51fa\u9519\u65f6\u4e3a null(\u8bb0\u4e0b\u539f\u56e0),\u8bfb\u5c4f\u7167\u7528\u9875\u9762\u811a\u672c\u7684\u7ed3\u679c\u3002 */
internal suspend fun WebScreen.fused(tab: WebTab, s: PageScript, session: CdpSession, key: String?, id: String, snapshot: ScreenSnapshot, scale: Double, mut: Long): Snap? {
    val outcome = try {
        ElementProbe(session).enrich(snapshot, s.refNodesExpression(key), scale)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        ElementProbe.Outcome.Skipped(e.message ?: e.javaClass.simpleName)
    }
    if (outcome !is ElementProbe.Outcome.Fused) {
        Log.i(TAG, "element fusion skipped on tab ${tab.id}: ${(outcome as ElementProbe.Outcome.Skipped).reason}")
        return null
    }
    Log.d(TAG, "element fusion $id: ${outcome.stats}")
    val r = outcome.result
    // \u8865\u4fe1\u606f\u671f\u95f4\u9875\u9762\u53c8\u52a8\u4e86:\u5982\u5b9e\u6807\u4e0a
    val moved = s.mutationCount() != mut
    val out = snapshot.copy(
        elements = r.elements,
        changedDuringRead = snapshot.changedDuringRead || moved,
        web = snapshot.web?.let { it.copy(truncated = it.truncated || r.omitted > 0, omitted = r.omitted) },
    )
    return Snap(id, tab, key, out, locators(out.elements), scale, mut, r.pageRefs, r.backendIds, outcome.anchors)
}

internal suspend fun WebScreen.dialogSnap(tab: WebTab, id: String, d: PageDialog): Snap {
    val u = url(tab).orEmpty()
    val (w, h) = viewSize(tab)
    val snapshot = ScreenSnapshot(id, WebUrlPolicy.host(u), emptyList(), w, h,
        web = WebInfo(u, title(tab), tab.id, tab.httpErrorStatus, dialog = d))
    return Snap(id, tab, null, snapshot, emptyList(), 1.0, 0L)
}

internal fun WebScreen.emptySnapshot(tab: WebTab?) = ScreenSnapshot(
    snapshotId = "w${tab?.id ?: "none"}-empty", packageName = null, elements = emptyList(),
    width = host.width, height = host.height, hasWindow = false,
)

// \u4e0a\u4e0b\u6587\u662f\u904d\u5386\u987a\u5e8f\u91cc\u524d\u9762\u6700\u8fd1\u4e00\u4e2a\u6709\u540d\u5b57\u7684\u5143\u7d20,\u9632\u6b62\u522b\u5904\u7684\u540c\u540d\u5143\u7d20\u9876\u4e0a\u6765\u88ab\u8bef\u8ba4
internal fun WebScreen.locators(elements: List<UiElement>): List<ElementLocator> {
    var last: String? = null
    return elements.map { e ->
        ElementLocator(e.role, e.name, e.resourceId, e.centerX, e.centerY, last, hint = e.hint).also {
            if (e.name.isNotBlank()) last = e.name
        }
    }
}

/** \u5f53\u524d\u6807\u7b7e\u662f\u501f\u6765\u7684(\u5728\u7528\u6237\u7684\u754c\u9762\u91cc,\u4e0d\u5728\u7f51\u9875\u663e\u793a\u4e0a)\u3002 */
internal fun WebScreen.borrowed(tab: WebTab): Boolean = pool?.isExternal(tab.id) == true

/**
 * \u501f\u6765\u7684\u6807\u7b7e\u6b64\u523b\u7684\u6837\u5b50:\u628a\u89c6\u56fe\u672c\u8eab\u753b\u8fdb\u4e00\u5f20\u56fe(\u548c\u89c6\u56fe\u50cf\u7d20\u4e00\u4e00\u5bf9\u5e94,\u70b9\u6309\u5750\u6807\u7167\u7528),\u4e0d\u542b\u76d6\u5728\u5b83\u4e0a\u9762\u7684\u754c\u9762(\u5bf9\u8bdd\u9762\u677f)\u3002
 * \u89c6\u56fe\u8fd8\u6ca1\u6392\u7248\u65f6\u4e3a null\u3002
 */
internal suspend fun WebScreen.viewFrame(tab: WebTab): android.graphics.Bitmap? = withContext(Dispatchers.Main) {
    val v = tab.view
    if (tab.destroyed || v.width <= 0 || v.height <= 0) return@withContext null
    runCatching {
        android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888).also { v.draw(android.graphics.Canvas(it)) }
    }.onFailure { Log.w(TAG, "could not draw borrowed tab ${tab.id}", it) }.getOrNull()
}

/**
 * \u7528\u6237\u5728\u501f\u6765\u7684\u6807\u7b7e\u4e0a\u53cc\u6307\u653e\u5927\u8fc7:\u7f29\u56de\u6574\u9875\u518d\u8bfb\u5c4f\u3002\u9875\u9762\u811a\u672c\u6309\u6392\u7248\u89c6\u53e3\u62a5\u5750\u6807,\u653e\u5927\u540e\u770b\u5f97\u89c1\u7684\u53ea\u662f\u5176\u4e2d\u4e00\u5757,
 * \u4e0d\u7f29\u56de\u7f16\u53f7\u7684\u5750\u6807\u5c31\u5bf9\u4e0d\u4e0a\u5c4f\u5e55\u3002\u6ca1\u653e\u5927\u65f6\u4ec0\u4e48\u4e5f\u4e0d\u505a;\u7f29\u4e0d\u56de(\u9875\u9762\u7981\u6b62\u7f29\u653e\u7b49)\u5c31\u7167\u6837\u8bfb\u3002
 */
internal suspend fun WebScreen.unzoom(tab: WebTab) {
    if (!pinched(tab)) return
    repeat(UNZOOM_STEPS) {
        val more = withContext(Dispatchers.Main) { !tab.destroyed && tab.view.zoomOut() }
        delay(UNZOOM_SETTLE_MS)
        if (!more || !pinched(tab)) return
    }
}

// \u770b\u5f97\u89c1\u7684\u90a3\u5757(\u89c6\u89c9\u89c6\u53e3)\u6bd4\u6392\u7248\u89c6\u53e3\u7a84,\u6216\u632a\u5f00\u4e86:\u7528\u6237\u653e\u5927\u8fc7
internal suspend fun WebScreen.pinched(tab: WebTab): Boolean {
    val raw = kotlinx.coroutines.withTimeoutOrNull(UNZOOM_SETTLE_MS * 4) {
        kotlinx.coroutines.suspendCancellableCoroutine<String?> { c ->
            tab.view.post {
                if (tab.destroyed) c.resumeWith(Result.success(null))
                else tab.view.evaluateJavascript(PINCH_PROBE) { c.resumeWith(Result.success(it)) }
            }
        }
    }
    return raw?.trim('"') == "1"
}
