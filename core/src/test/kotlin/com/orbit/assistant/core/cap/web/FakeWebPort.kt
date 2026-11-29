package com.orbit.assistant.core.cap.web

import com.orbit.assistant.core.screen.uistate.KeyCombo
import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.core.screen.uistate.ScreenCheck
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import com.orbit.assistant.core.screen.uistate.UiElement
import com.orbit.assistant.core.screen.uistate.WebInfo
import com.orbit.assistant.core.screen.uistate.PageDialog

/** \u5047\u7f51\u9875\u7aef\u53e3:\u8bb0\u5f55\u8c03\u7528,\u7ed3\u679c\u53ef\u6309\u6d4b\u8bd5\u6539\u3002\u8bfb\u5c4f\u7f16\u53f7 w<tab>-<n>,\u548c\u624b\u673a\u7684\u6c38\u4e0d\u76f8\u540c\u3002 */
class FakeWebPort : WebPort {
    val calls = mutableListOf<String>()
    var url = "https://shop.example.com/cart"
    var title = "\u8d2d\u7269\u8f66"
    var tabId = "t1"
    /** \u5f53\u524d\u6807\u7b7e\u7684\u7248\u672c(siteMode \u7684\u56de\u7b54)\u3002 */
    var mode: String? = "desktop"
    override suspend fun siteMode(): String? = mode
    var elements: List<UiElement> = listOf(
        UiElement("@e1", "button", "\u641c\u7d22", 540, 120, listOf(0, 0, 999, 100), "#go", true, false, false),
        UiElement("@e2", "file", "\u9009\u62e9\u6587\u4ef6", 540, 600, listOf(0, 200, 999, 300), "#pick", true, false, false),
    )
    var result: ActionResult = ActionResult.Ok(changed = true)
    var externalLink: ExternalLink? = null
    var crash = false
    var page = PageText(url, title, "\u6b63\u6587", listOf("\u4e0b\u4e00\u9875" to "https://shop.example.com/2"), emptyList(), false, null)
    var eval: EvalJs = EvalJs.Ok("42", false)
    var tabList = listOf(TabInfo("t1", url, title, true), TabInfo("t2", "https://example.org/", "\u5176\u4ed6", false))
    var downloadList = listOf(DownloadInfo("/workspace/downloads/a.pdf", 1234, "application/pdf", "done", null))
    var reads = 0
    var check: ScreenCheck? = null
    /** \u5f53\u524d\u6807\u7b7e\u6b63\u4ea4\u7ed9\u7528\u6237:\u8bfb\u9875\u3001\u6267\u884c\u811a\u672c\u3001\u6253\u5f00\u7f51\u5740\u3001\u5207\u6362\u6807\u7b7e\u90fd\u62a5 handed_over\u3002 */
    var handedOver = false
    var downloadsAvailable = true
    /** null:\u4e0d\u652f\u6301\u5207\u6362\u624b\u673a\u7248/\u684c\u9762\u7248(\u7528\u63a5\u53e3\u7684\u9ed8\u8ba4\u5b9e\u73b0)\u3002 */
    var siteModeHost: String? = null
    /** \u6709\u6ca1\u6709 DevTools:\u6ca1\u6709\u65f6\u7f51\u7edc\u8bb0\u5f55\u4e0e\u7b49\u7f51\u7edc\u7a7a\u95f2\u62a5\u4e0d\u53ef\u7528\u3002 */
    var devtools = false
    var captured: List<CapturedResponse> = emptyList()
    var waitOutcome = WaitOutcome(true, 120, url)
    /** \u9875\u9762\u5f39\u51fa\u3001\u7b49\u56de\u8bdd\u7684\u5f39\u6846;\u8bfb\u5c4f\u91cc\u5e26\u4e0a\u3002 */
    var dialog: PageDialog? = null
    override suspend fun answerDialog(accept: Boolean, text: String?): ActionResult {
        if (dialog == null) return ActionResult.Failed(NO_DIALOG)
        calls += "dialog $accept ${text ?: "-"}"
        dialog = null
        return result
    }
    /** \u505c\u7559\u65f6\u8f7b\u8f7b\u6eda\u4e00\u4e0b\u7684\u56de\u7b54:false \u8868\u793a\u8fd9\u4f1a\u513f\u4e0d\u4fbf\u6eda\u3002 */
    var idleOk = true
    /** \u8f7b\u8f7b\u6eda\u4e00\u4e0b\u65f6\u9875\u9762\u7684\u53d8\u5316(\u6d4b\u8bd5\u6309\u9700\u6362\u6389\u5143\u7d20)\u3002 */
    var onIdle: () -> Unit = {}
    override suspend fun idleScroll(fraction: Double): Boolean { calls += "idle $fraction"; if (idleOk) onIdle(); return idleOk }
    override suspend fun doubleTapRef(ref: String, snapshotId: String): ActionResult { calls += "doubleTapRef $ref $snapshotId"; return result }

    private fun read() = ScreenSnapshot("w$tabId-${++reads}", null, elements, 1080, 2400, web = WebInfo(url, title, tabId, 200, dialog = dialog))
    override suspend fun snapshot() = read().also { calls += "snapshot" }
    // \u548c\u771f\u5b9e\u7aef\u53e3\u4e00\u6837:\u770b\u4e00\u773c\u4e0d\u767b\u8bb0\u7f16\u53f7,\u4e0d\u7b97\u4e00\u6b21\u8bfb\u5c4f
    override suspend fun peek() = ScreenSnapshot("w$tabId-peek", null, elements, 1080, 2400, web = WebInfo(url, title, tabId, 200, dialog = dialog))
    override suspend fun screenshotPng(): ByteArray? = null
    override suspend fun tapRef(ref: String, snapshotId: String): ActionResult { calls += "tapRef $ref $snapshotId"; return result }
    override suspend fun tapXY(x: Int, y: Int): ActionResult { calls += "tapXY $x $y"; return result }
    override suspend fun typeText(ref: String?, snapshotId: String?, text: String): ActionResult { calls += "type $ref $text"; return result }
    override suspend fun clearText(ref: String?, snapshotId: String?): ActionResult { calls += "clear $ref"; return result }
    override suspend fun scroll(ref: String?, snapshotId: String?, down: Boolean): ActionResult { calls += "scroll"; return result }
    override suspend fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Long): ActionResult { calls += "swipe"; return result }
    override suspend fun back(): ActionResult { calls += "back"; return result }
    override suspend fun pressKey(keyCode: Int): ActionResult { calls += "key $keyCode"; return result }
    override suspend fun openApp(packageName: String, cold: Boolean): ActionResult { calls += "open $packageName"; return result }
    override suspend fun waitStable(timeoutMs: Long) = true
    override suspend fun listApps(): List<Pair<String, String>> = emptyList()
    override suspend fun checkScreen() = check

    override suspend fun navigate(url: String, newTab: Boolean): NavResult {
        calls += "navigate $url $newTab"
        if (crash) throw WebTabCrashed(tabId)
        if (handedOver) throw WebTabHandedOver(tabId)
        if (externalLink == null) this.url = url
        return NavResult(TabInfo(tabId, this.url, title, true), true, 200, newTab, externalLink)
    }
    override suspend fun readPage(maxChars: Int, offset: Int, scrollLazy: Boolean): PageText {
        if (handedOver) throw WebTabHandedOver(tabId)
        calls += "readPage $maxChars $offset" + if (scrollLazy) "" else " noscroll"; return page
    }
    /** web_read_page \u7684\u8d28\u91cf\u4fe1\u53f7;\u540e\u53f0\u8bfb\u7f51\u5740\u65f6 [readUrlError] \u4e0d\u4e3a\u7a7a\u5c31\u5f53\u6253\u4e0d\u5f00\u3002 */
    var quality: ReadQuality? = null
    var readUrlError: String? = null
    override suspend fun read(req: PageRead): PageText {
        if (req.url == null) return readPage(req.maxChars, req.offset, req.lazy).copy(quality = quality)
        calls += "readUrl ${req.url}" + if (req.unfold) " unfold" else ""
        return page.copy(url = req.url, quality = quality, netError = readUrlError)
    }
    /** \u6700\u8fd1\u4e00\u6b21\u8bfb\u811a\u672c\u6536\u5230\u7684\u53c2\u6570(\u7ad9\u70b9\u547d\u4ee4\u7684 args)\u3002 */
    var evalArgs: kotlinx.serialization.json.JsonObject? = null
    override suspend fun evaluate(script: String, timeoutMs: Long, args: kotlinx.serialization.json.JsonObject?): EvalJs {
        if (handedOver) throw WebTabHandedOver(tabId)
        evalArgs = args
        calls += "eval ${script.length}"; return eval
    }
    override suspend fun tabs() = tabList
    override suspend fun switchTab(tabId: String): TabInfo? {
        calls += "switch $tabId"
        if (handedOver) throw WebTabHandedOver(tabId)
        return tabList.firstOrNull { it.tabId == tabId }?.also { this.tabId = it.tabId }
    }
    override suspend fun closeTab(tabId: String): Boolean { calls += "close $tabId"; return tabList.any { it.tabId == tabId } }
    override suspend fun downloads(): List<DownloadInfo> {
        if (!downloadsAvailable) throw UnsupportedOperationException("downloads")
        return downloadList
    }
    override suspend fun upload(ref: String, snapshotId: String, paths: List<String>): ActionResult {
        calls += "upload $ref ${paths.joinToString(",")}"; return result
    }
    override suspend fun historyBack(): ActionResult { calls += "historyBack"; return result }
    /** \u80fd\u7559\u9875\u65f6(\u6709\u7559\u9875\u7684\u90a3\u4e00\u4efd);[keptHost] \u662f\u6b64\u523b\u5df2\u7ecf\u7559\u7740\u7684\u53e6\u4e00\u9875\u7684\u7ad9\u70b9\u3002 */
    var keepAvailable = false
    var keptHost: String? = null
    var usersPage = false
    override suspend fun keepOpen(keep: Boolean, reason: String): KeepOpenResult? {
        if (!keepAvailable) return super.keepOpen(keep, reason)
        calls += "keepOpen $keep $reason"
        if (crash) throw WebTabCrashed(tabId)
        if (usersPage) throw WebTabIsUsers(tabId)
        return KeepOpenResult(keep, tabId, url, title, "shop.example.com", KEEP_OPEN_HOURS, replaces = keptHost)
    }

    override suspend fun setSiteMode(mobile: Boolean): SiteModeResult? {
        val host = siteModeHost ?: return super.setSiteMode(mobile)
        calls += "siteMode ${if (mobile) "mobile" else "desktop"}"
        return SiteModeResult(host, mobile, reloaded = true)
    }

    override suspend fun hover(at: WebPoint): ActionResult { calls += "hover $at"; return result }
    override suspend fun drag(from: WebPoint, to: WebPoint, steps: Int): ActionResult { calls += "drag $from $to $steps"; return result }
    override suspend fun selectOption(ref: String, snapshotId: String, option: String): ActionResult { calls += "select $ref $snapshotId $option"; return result }
    override suspend fun pressCombo(combo: KeyCombo): ActionResult { calls += "combo $combo"; return result }
    override suspend fun captures(urlContains: String?, method: String?, sinceLastAction: Boolean): List<CapturedResponse> {
        if (!devtools) throw DevtoolsUnavailable()
        calls += "captures $urlContains $method $sinceLastAction"; return captured
    }
    override suspend fun capture(id: String): CapturedResponse? {
        if (!devtools) throw DevtoolsUnavailable()
        calls += "capture $id"; return captured.firstOrNull { it.id == id }
    }
    override suspend fun waitFor(kind: WaitKind, value: String?, timeoutMs: Long): WaitOutcome {
        calls += "wait ${kind.wire} $value $timeoutMs"
        if (kind == WaitKind.NETWORK_IDLE && !devtools) throw DevtoolsUnavailable()
        return waitOutcome
    }
}
