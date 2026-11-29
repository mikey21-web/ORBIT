package com.orbit.assistant.cap.web.cdp

import android.content.Context
import android.icu.util.ULocale
import android.os.Process
import android.os.SystemClock
import android.util.Log
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.webkit.ScriptHandler
import androidx.webkit.UserAgentMetadata
import androidx.webkit.WebViewCompat
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import com.orbit.assistant.core.cap.web.cdp.CdpDiscovery
import com.orbit.assistant.core.cap.web.cdp.CdpSession
import com.orbit.assistant.core.cap.web.cdp.CdpTransport
import com.orbit.assistant.core.cap.web.cdp.evaluate
import com.orbit.assistant.core.device.shell.DevtoolsSocket
import com.orbit.assistant.core.cap.web.WebUrlPolicy
import android.os.ParcelFileDescriptor
import com.orbit.assistant.cap.web.WebHost
import com.orbit.assistant.cap.web.WebTab
import com.orbit.assistant.i18n.AppLanguage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import com.orbit.assistant.cap.web.WebOwner

/**
 * \u6bcf\u4e2a\u7f51\u9875\u6807\u7b7e\u7684 DevTools \u4f1a\u8bdd\u5165\u53e3\u3002\u8fde\u4e0d\u4e0a(\u7cfb\u7edf\u4e0d\u652f\u6301\u3001\u88ab\u62e6\u3001\u6807\u7b7e\u5df2\u5173)\u65f6\u4e3a null,
 * \u8c03\u7528\u65b9\u9000\u56de\u6ce8\u5165\u811a\u672c\u7684\u505a\u6cd5\u3002\u6240\u6709\u6807\u7b7e\u9ed8\u8ba4\u684c\u9762\u7248,\u8fd9\u662f\u65b0\u7684\u57fa\u7ebf,\u4e0d\u4f9d\u8d56\u4f1a\u8bdd:\u6ca1\u6709\u4f1a\u8bdd\u65f6 WebView \u8bbe\u7f6e\u91cc\u7684
 * \u684c\u9762 UA\u3001UA-CH(\u652f\u6301\u65f6)\u548c\u5bbd\u89c6\u53e3\u7167\u6837\u751f\u6548,\u53ea\u662f\u5c11\u4e86\u4eff\u771f\u90a3\u4e00\u5c42(\u89c6\u53e3\u5bbd\u5ea6\u3001navigator.platform)\u3002
 *
 * \u8fde\u6cd5\u6309\u987a\u5e8f\u8bd5\u3001\u8bb0\u4f4f\u7ed3\u679c:\u76f4\u8fde\u672c\u8fdb\u7a0b\u7684 `webview_devtools_remote_<pid>`;\u88ab\u62d2\u5c31\u7ecf [relay] \u4ee3\u8fde(\u5185\u7f6e\u52a9\u624b,shell \u8eab\u4efd;\u7531\u88c5\u914d\u5c42\u7ed9);\u90fd\u4e0d\u884c\u5c31\u6ca1\u6709\u3002
 * \u8fdb\u7a0b\u91cc\u901a\u5e38\u4e00\u4efd(App \u7ed9\u51fa,\u89c1 [of]);\u6d4b\u8bd5\u53ef\u4ee5\u81ea\u5df1\u9020\u4e00\u4efd,\u6362\u4f1a\u8bdd\u6765\u6e90\u3001\u8fde\u6cd5\u90fd\u53ea\u5f71\u54cd\u81ea\u5df1\u3002
 * \u6bcf\u4e2a\u6807\u7b7e\u7b2c\u4e00\u6b21\u7528\u65f6\u5199\u4e0b\u6807\u8bb0\u3001\u9010\u4e2a\u76ee\u6807\u627e\u5230\u5b83\u5e76\u8bb0\u4f4f targetId,\u4e4b\u540e\u4e00\u76f4\u7528\u8fd9\u4e00\u6761\u4f1a\u8bdd;\u65ad\u4e86\u91cd\u8fde\u4e00\u6b21,\u518d\u4e0d\u884c\u8fd9\u4e2a\u6807\u7b7e\u964d\u7ea7(\u8fc7\u4e00\u9635\u518d\u8bd5)\u3002
 *
 * \u684c\u9762\u7248\u7f51\u9875\u4e5f\u5728\u8fd9\u91cc:\u6807\u7b7e\u4e00\u5efa\u597d\u5c31\u628a WebView \u8bbe\u7f6e\u6362\u6210\u684c\u9762 UA(\u8fde\u4e0d\u4e0a DevTools \u65f6\u7684\u9000\u8def)\u5e76\u5728\u6587\u6863\u5f00\u59cb\u6ce8\u5165\u8eab\u4efd\u8865\u4e01,
 * \u4f1a\u8bdd\u8fde\u4e0a\u540e\u518d\u7528\u4eff\u771f\u628a UA-CH\u3001\u89c6\u53e3\u3001\u89e6\u6478\u4e0e\u6307\u9488\u4e00\u5e76\u6362\u6210\u684c\u9762(\u89c1 [DesktopProfile]);\u6309\u7ad9\u70b9\u8bb0\u4f4f\u7684\u624b\u673a\u7248\u7ad9\u70b9\u90fd\u6362\u56de\u9ed8\u8ba4\u3002
 * \u7528\u6237\u5728 Orbit \u91cc\u9009\u5b9a\u4e86\u754c\u9762\u8bed\u8a00\u65f6,\u4e24\u79cd\u7248\u672c\u7684\u7f51\u9875\u90fd\u6309\u90a3\u79cd\u8bed\u8a00\u8bf7\u6c42(\u89c1 [PageLanguage]);\u8ddf\u968f\u7cfb\u7edf\u65f6\u4e0d\u52a8\u3002
 */
class WebDevtools(private val relay: ((String) -> ParcelFileDescriptor?)?) {
    enum class Route { Unknown, Direct, Relay, None }

    /** \u6d4b\u8bd5\u7528:\u53ea\u8d70\u76f4\u8fde / \u53ea\u8d70\u4ee3\u8fde / \u5f53\u4f5c\u8fde\u4e0d\u4e0a;null \u4e3a\u81ea\u52a8\u3002\u6539\u4e86\u4e4b\u540e\u8c03 [resetRoute]\u3002 */
    @Volatile var forceRoute: Route? = null

    private val _route = MutableStateFlow(Route.Unknown)
    /** \u6700\u8fd1\u4e00\u6b21\u68c0\u6d4b\u5230\u7684\u8fde\u6cd5;Unknown \u662f\u8fd8\u6ca1\u6d4b\u8fc7\u3002 */
    val route: StateFlow<Route> = _route.asStateFlow()

    private val _available = MutableStateFlow(false)
    /** \u73b0\u5728\u80fd\u7528 DevTools(\u8bca\u65ad\u4e0e\u754c\u9762\u7528)\u3002 */
    val available: StateFlow<Boolean> = _available.asStateFlow()

    @Volatile var provider: (WebTab) -> CdpSession? = this::cached

    /** \u5df2\u7ecf\u8fde\u597d\u7684\u4f1a\u8bdd;\u8fd8\u6ca1\u8fde\u5c31\u5728\u540e\u53f0\u5f00\u59cb\u8fde\u5e76\u5148\u8fd4\u56de null\u3002\u4e0d\u963b\u585e,\u4efb\u610f\u7ebf\u7a0b\u53ef\u8c03\u3002 */
    fun session(tab: WebTab): CdpSession? =
        // \u6362\u4e86\u6765\u6e90\u7684\u4f1a\u8bdd(\u6d4b\u8bd5\u81ea\u5907\u7684\u7b49)\u4e5f\u8981\u6309\u8fd9\u4e2a\u6807\u7b7e\u7684\u89c6\u53e3\u4eff\u771f\u6362\u7b97 Input \u5750\u6807
        provider(tab)?.also { s -> links[tab]?.let { s.inputScale = it.inputScale } }

    /** \u7b49\u4f1a\u8bdd\u8fde\u597d(\u81f3\u591a [timeoutMs]);\u8fde\u4e0d\u4e0a\u4e3a null\u3002\u4e0d\u8981\u5728\u6301\u6709\u4e3b\u7ebf\u7a0b\u7b49\u5f85\u7684\u5730\u65b9\u8c03\u3002 */
    suspend fun awaitSession(tab: WebTab, timeoutMs: Long = ATTACH_TIMEOUT_MS): CdpSession? {
        val link = links[tab] ?: return null
        return bounded(timeoutMs) { attach(link) }
    }

    /** \u8fd9\u4e2a\u6807\u7b7e\u73b0\u5728\u7528\u7684\u662f\u624b\u673a\u7248\u7f51\u9875\u3002 */
    fun isMobile(tab: WebTab): Boolean = links[tab]?.mobile ?: false

    /** \u8fd9\u4e2a\u6807\u7b7e\u7684 DevTools \u76ee\u6807 id;\u6ca1\u8fde\u4e0a\u8fc7\u4e3a null\u3002 */
    fun targetId(tab: WebTab): String? = links[tab]?.targetId

    // ---------- \u6807\u7b7e\u751f\u547d\u5468\u671f(WebTab \u8c03) ----------

    /** \u6807\u7b7e\u521a\u5efa\u597d(\u4e3b\u7ebf\u7a0b):\u6253\u5f00\u8c03\u8bd5\u63a5\u53e3,\u6362\u6210\u684c\u9762\u7248\u7684 WebView \u8bbe\u7f6e,\u5173\u6389 X-Requested-With \u5934\u3002 */
    fun prepare(tab: WebTab, context: Context) {
        val st = tab.view.settings
        init(context, st)
        val link = Link(tab)
        links[tab] = link
        // \u89c6\u56fe\u6362\u4e86\u5927\u5c0f(\u6362\u4e86\u5bbf\u4e3b\u663e\u793a\u3001\u8fdb\u51fa\u63a5\u7ba1\u754c\u9762):\u684c\u9762\u7248\u7684\u89c6\u53e3\u7f29\u653e\u8ddf\u7740\u91cd\u7b97
        tab.view.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
            if (r - l != or - ol || b - t != ob - ot) onViewResized(link)
        }
        // REQUESTED_WITH_HEADER_ALLOW_LIST \u662f androidx.webkit \u7684\u516c\u5f00\u5e38\u91cf,lint \u8bef\u62a5\u4e3a\u5e93\u5185\u90e8\u53ef\u89c1
        @Suppress("RestrictedApi")
        if (WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) {
            runCatching { WebSettingsCompat.setRequestedWithHeaderOriginAllowList(st, emptySet()) }
        }
        applySettings(st, mobile = false)
        applyIdentityScript(link)
        link.acceptLanguage = chosenAcceptLanguage()
    }

    /** \u4e3b\u6587\u6863\u52a0\u8f7d\u524d(\u4e3b\u7ebf\u7a0b,\u53ef\u6302\u8d77):\u6309\u76ee\u6807\u7f51\u7ad9\u9009\u597d\u624b\u673a\u7248\u6216\u684c\u9762\u7248,\u5e76\u5c3d\u91cf\u5728\u7b2c\u4e00\u6b21\u5bfc\u822a\u524d\u8fde\u597d\u4f1a\u8bdd\u3001\u8bbe\u597d\u4eff\u771f\u3002 */
    suspend fun beforeLoad(tab: WebTab, url: String) {
        val link = links[tab] ?: return
        val mobile = wantsMobile(link, url) ?: false
        val changed = link.mobile != mobile
        if (changed) switchMode(link, mobile)
        // \u7528\u6237\u4e2d\u9014\u6362\u4e86 Orbit \u7684\u8bed\u8a00:\u5df2\u5f00\u7740\u7684\u6807\u7b7e\u5728\u4e0b\u4e00\u6b21\u4e3b\u6587\u6863\u52a0\u8f7d\u524d\u6362\u8fc7\u6765(\u8fd9\u91cc\u91cd\u8bbe\u4eff\u771f,\u8fd9\u4e00\u9875\u5c31\u6309\u65b0\u7684\u8bed\u8a00\u8bf7\u6c42)
        chosenAcceptLanguage().let { lang ->
            if (lang != link.acceptLanguage) {
                link.acceptLanguage = lang
                link.configured = null
            }
        }
        // \u8fde\u63a5\u4e0e\u4eff\u771f\u5728\u540e\u53f0\u505a,\u8fd9\u91cc\u81f3\u591a\u7b49\u4e00\u5c0f\u4f1a\u513f:\u5230\u70b9\u5c31\u7167\u5e38\u52a0\u8f7d(\u8fd9\u4e00\u9875\u5148\u6309 WebView \u8bbe\u7f6e\u7684\u9000\u8def\u8d70,\u8fde\u4e0a\u540e\u518d\u6362)
        bounded(BEFORE_LOAD_WAIT_MS) {
            val s = attach(link)
            if (s != null && link.configured != link.mobile) link.lock.withLock { configure(link, s) }
            s
        }
    }

    // \u5728\u72ec\u7acb\u7684\u534f\u7a0b\u91cc\u505a,\u8c03\u7528\u65b9\u7b49\u5230\u4e0a\u9650\u5c31\u8d70,\u4e0d\u4f1a\u88ab\u91cc\u9762\u7684\u963b\u585e\u8bfb\u5199\u62d6\u4f4f
    private suspend fun <T> bounded(timeoutMs: Long, block: suspend () -> T?): T? {
        val job = scope.async { block() }
        return withTimeoutOrNull(timeoutMs) { job.await() }
    }

    /**
     * \u4e3b\u6587\u6863\u5f00\u59cb\u52a0\u8f7d(\u4e3b\u7ebf\u7a0b):\u70b9\u94fe\u63a5\u3001\u8df3\u8f6c\u5230\u4e86\u53e6\u4e00\u79cd\u7248\u672c\u7684\u7f51\u7ad9\u65f6\u6362\u8fc7\u6765,\u5e76\u91cd\u65b0\u52a0\u8f7d\u4e00\u6b21\u3002
     * \u4e0d\u662f\u7f51\u9875(about:blank \u7b49)\u7684\u4e0d\u52a8\u3002
     */
    fun onPageStarted(tab: WebTab, url: String?) {
        val link = links[tab] ?: return
        if (url == null || !url.startsWith("http")) return
        link.loadedBeforeAttach = true
        val mobile = wantsMobile(link, url) ?: return
        if (link.mobile == mobile) return
        switchMode(link, mobile)
        scope.launch {
            link.session?.takeIf { !it.closed.value }?.let { runCatching { configure(link, it) } }
            withContext(Dispatchers.Main) { if (!tab.destroyed) tab.view.reload() }
        }
    }

    /**
     * \u8fd9\u4e2a\u6807\u7b7e\u81ea\u5df1\u5b9a\u6bcf\u4e2a\u7f51\u7ad9\u7528\u54ea\u4e00\u7248([policy] \u6536\u4e3b\u673a\u540d,\u8fd4\u56de true \u4e3a\u624b\u673a\u7248),\u4e0d\u518d\u770b\u6309\u7ad9\u70b9\u8bb0\u4f4f\u7684\u90a3\u4efd(Agent \u7684);
     * \u8bbe\u4e3a null \u6362\u56de\u90a3\u4efd\u3002\u53ea\u5f71\u54cd\u8fd9\u4e00\u4e2a\u6807\u7b7e,\u4e0b\u4e00\u6b21\u4e3b\u6587\u6863\u52a0\u8f7d\u65f6\u751f\u6548(\u5f53\u524d\u9875\u7531\u8c03\u7528\u65b9\u91cd\u65b0\u52a0\u8f7d)\u3002\u4e3b\u7ebf\u7a0b\u8c03\u7528\u3002
     */
    fun setModePolicy(tab: WebTab, policy: ((String?) -> Boolean)?) {
        links[tab]?.policy = policy
    }

    /**
     * \u8fd9\u4e2a\u6807\u7b7e\u7531\u7528\u6237\u4eb2\u624b\u770b\u3001\u4eb2\u624b\u70b9(\u6d4f\u89c8\u5668\u9875\u91cc\u7684\u6807\u7b7e):\u684c\u9762\u7248\u4e5f\u4e0d\u52a0\u89c6\u53e3\u4eff\u771f,\u9875\u9762\u80fd\u53cc\u6307\u7f29\u653e(\u89c1 [DesktopProfile.viewportCall])\u3002
     * \u4e0b\u4e00\u6b21\u914d\u7f6e\u4f1a\u8bdd\u65f6\u751f\u6548\u3002\u4e3b\u7ebf\u7a0b\u8c03\u7528\u3002
     */
    fun setHandOperated(tab: WebTab) {
        links[tab]?.handOperated = true
    }

    /** Agent \u7684\u6807\u7b7e\u6253\u5f00 [host] \u65f6\u7528\u4e0d\u7528\u624b\u673a\u7248(\u6309\u7ad9\u70b9\u8bb0\u4f4f\u7684\u90a3\u4efd;\u8fd8\u6ca1\u6709\u4efb\u4f55\u6807\u7b7e\u5efa\u597d\u65f6\u6309\u9ed8\u8ba4\u7684\u684c\u9762\u7248)\u3002 */
    fun agentWantsMobile(host: String?): Boolean = modes?.isMobile(host) ?: false

    // \u6807\u7b7e\u81ea\u5df1\u7684\u89c4\u5219\u4f18\u5148;\u6ca1\u6709\u5c31\u770b\u6309\u7ad9\u70b9\u8bb0\u4f4f\u7684\u90a3\u4efd,\u8fd8\u6ca1\u8bfb\u8fdb\u6765\u4e3a null
    private fun wantsMobile(link: Link, url: String): Boolean? {
        val host = WebUrlPolicy.host(url)
        link.policy?.let { return it(host) }
        return modes?.isMobile(host)
    }

    /** \u8fd9\u4e2a\u89c6\u56fe\u8be5\u6302\u5728\u684c\u9762\u89c6\u53e3\u5927\u5c0f\u7684\u5bbf\u4e3b\u663e\u793a\u4e0a(\u6240\u5728\u6807\u7b7e\u7528\u684c\u9762\u7248)\u3002\u4e0d\u8ba4\u8bc6\u7684\u89c6\u56fe\u4e3a false\u3002 */
    fun wantsDesktopHost(view: WebView): Boolean = links.values.firstOrNull { it.tab.view === view }?.let { !it.mobile } ?: false

    // \u4e3b\u7ebf\u7a0b:\u4e24\u5c42\u8bbe\u7f6e\u6362\u8fc7\u6765,\u6302\u5728\u5bbf\u4e3b\u4e0a\u7684\u89c6\u56fe\u6362\u5230\u5bf9\u5e94\u5927\u5c0f\u7684\u663e\u793a
    private fun switchMode(link: Link, mobile: Boolean) {
        link.mobile = mobile
        applySettings(link.tab.view.settings, mobile)
        applyIdentityScript(link)
        WebHost.followMode(link.tab)
    }

    /**
     * \u4e3b\u7ebf\u7a0b:\u684c\u9762\u7248\u5728\u6bcf\u4e2a\u6587\u6863(\u542b\u6846\u67b6)\u5f00\u59cb\u65f6\u6ce8\u5165\u8eab\u4efd\u8865\u4e01([DesktopProfile.identityScript]),\u624b\u673a\u7248\u64a4\u6389\u3002
     * \u7cfb\u7edf\u4e0d\u652f\u6301\u6587\u6863\u5f00\u59cb\u6ce8\u5165\u65f6\u7531\u4f1a\u8bdd\u4e0a\u7684 Page.addScriptToEvaluateOnNewDocument \u4ee3\u66ff(\u89c1 [configure])\u3002
     */
    private fun applyIdentityScript(link: Link) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return
        if (link.mobile) {
            link.identityScript?.let { runCatching { it.remove() } }
            link.identityScript = null
        } else if (link.identityScript == null) {
            link.identityScript = runCatching { WebViewCompat.addDocumentStartJavaScript(link.tab.view, DesktopProfile.identityScript(), setOf("*")) }
                .onFailure { Log.w(TAG, "identity script on tab ${link.tab.id}: ${it.message}") }.getOrNull()
        }
    }

    private fun onViewResized(link: Link) {
        if (link.mobile) return
        val s = link.session?.takeIf { !it.closed.value } ?: return
        scope.launch {
            link.lock.withLock {
                if (link.session === s && !link.mobile) runCatching { configure(link, s) }.onFailure { Log.w(TAG, "re-fit tab ${link.tab.id}: ${it.message}") }
            }
        }
    }

    /** \u6807\u7b7e\u5173\u4e86:\u65ad\u5f00\u4f1a\u8bdd\u3001\u5fd8\u6389\u5b83\u3002 */
    fun release(tab: WebTab) {
        val link = links.remove(tab) ?: return
        link.session?.let { s -> scope.launch { s.close() } }
        link.session = null
    }

    /** \u8bb0\u4e0b\u7ad9\u70b9\u7528\u624b\u673a\u7248\u8fd8\u662f\u684c\u9762\u7248;\u5f53\u524d\u9875\u8981\u7531\u8c03\u7528\u65b9\u91cd\u65b0\u52a0\u8f7d(\u52a0\u8f7d\u524d [beforeLoad] \u4f1a\u6362\u8fc7\u6765)\u3002 */
    fun setSiteMode(host: String, mobile: Boolean) {
        modes?.set(host, mobile)
    }

    /** \u6d4b\u8bd5\u7528:\u6362\u56de\u771f\u5b9e\u7684\u4f1a\u8bdd\u6765\u6e90(\u522b\u7684\u6d4b\u8bd5\u6362\u8fc7 [provider] \u6ca1\u6362\u56de\u65f6)\u3002 */
    fun resetProvider() {
        provider = this::cached
    }

    /** \u6d4b\u8bd5\u7528:\u5fd8\u6389\u68c0\u6d4b\u5230\u7684\u8fde\u6cd5,\u4e0b\u6b21\u91cd\u65b0\u68c0\u6d4b\u3002 */
    fun resetRoute() {
        path = null
        directFailed = false
        _route.value = Route.Unknown
        _available.value = false
    }

    // ---------- \u5185\u90e8 ----------

    private class Link(val tab: WebTab) {
        val lock = Mutex()
        @Volatile var session: CdpSession? = null
        @Volatile var targetId: String? = null
        @Volatile var mobile = false
        /** \u8fd9\u4e2a\u6807\u7b7e\u81ea\u5df1\u7684\u7248\u672c\u89c4\u5219(\u89c1 [setModePolicy]);null \u65f6\u6309\u7ad9\u70b9\u8bb0\u4f4f\u7684\u90a3\u4efd\u3002 */
        @Volatile var policy: ((String?) -> Boolean)? = null
        /** \u7528\u6237\u4eb2\u624b\u64cd\u4f5c\u7684\u6807\u7b7e(\u89c1 [setHandOperated]):\u4e0d\u52a0\u89c6\u53e3\u4eff\u771f\u3002 */
        @Volatile var handOperated = false
        /** \u7f51\u9875\u6309\u54ea\u79cd\u8bed\u8a00\u8bf7\u6c42(Accept-Language \u7684\u503c);null \u662f\u8ddf\u968f\u7cfb\u7edf\u3001\u4e0d\u8986\u76d6\u3002\u5efa\u6807\u7b7e\u548c\u6bcf\u6b21\u4e3b\u6587\u6863\u52a0\u8f7d\u524d\u6309 Orbit \u7684\u8bed\u8a00\u53d6\u3002 */
        @Volatile var acceptLanguage: String? = null
        /** \u4f1a\u8bdd\u4e0a\u5df2\u8bbe\u597d\u7684\u7248\u672c;null \u662f\u8fd8\u6ca1\u8bbe\u3002 */
        @Volatile var configured: Boolean? = null
        @Volatile var degradedAt = 0L
        @Volatile var loadedBeforeAttach = false
        @Volatile var everAttached = false
        /** \u5f53\u524d\u4eff\u771f\u4e0b Input \u57df\u5750\u6807\u4e0e CSS \u50cf\u7d20\u4e4b\u6bd4(\u89c1 [CdpSession.inputScale])\u3002 */
        @Volatile var inputScale = 1.0
        /** \u4e0d\u52a0\u89c6\u53e3\u4eff\u771f\u65f6\u9875\u9762\u7684 devicePixelRatio(WebView \u6bcf CSS \u50cf\u7d20\u5360\u51e0\u4e2a\u89c6\u56fe\u50cf\u7d20),\u53ca\u91cf\u5b83\u65f6\u89c6\u56fe\u6240\u5728\u7684\u663e\u793a\u3002 */
        @Volatile var baseDpr: Double? = null
        @Volatile var baseDprDisplay = -1
        /** \u8fd9\u6761\u4f1a\u8bdd\u4e0a\u5df2\u7ecf\u8bbe\u4e86\u89c6\u53e3\u4eff\u771f;\u8bbe\u540e\u9875\u9762\u8bfb\u5230\u7684 devicePixelRatio\u3002 */
        @Volatile var metricsSet = false
        @Volatile var emulatedDpr: Double? = null
        /** \u6587\u6863\u5f00\u59cb\u6ce8\u5165\u7684\u684c\u9762\u8eab\u4efd\u8865\u4e01(\u4e3b\u7ebf\u7a0b\u52a8);\u624b\u673a\u7248\u65f6\u4e3a null\u3002 */
        var identityScript: ScriptHandler? = null
        /** \u7cfb\u7edf\u4e0d\u652f\u6301\u6587\u6863\u5f00\u59cb\u6ce8\u5165\u65f6,\u5728\u8fd9\u6761\u4f1a\u8bdd\u4e0a\u767b\u8bb0\u7684\u540c\u4e00\u4efd\u8865\u4e01\u7684\u7f16\u53f7\u3002 */
        @Volatile var sessionScriptId: String? = null
    }

    /** \u4e00\u79cd\u8fde\u6cd5\u3002 */
    private class Path(val route: Route, val transport: CdpTransport)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val links = ConcurrentHashMap<WebTab, Link>()
    private val pathLock = Mutex()
    @Volatile private var path: Path? = null
    @Volatile private var directFailed = false
    @Volatile private var relayFailedAt = 0L
    @Volatile private var modes: SiteModes? = null
    @Volatile private var desktop: JsonObject? = null
    @Volatile private var desktopUa: String? = null
    @Volatile private var desktopMetadata: UserAgentMetadata? = null
    @Volatile private var defaultMetadata: UserAgentMetadata? = null
    /** WebView \u7684\u9ed8\u8ba4\u624b\u673a\u8eab\u4efd(UA \u4e0e CDP \u6837\u5b50\u7684 UA-CH):\u624b\u673a\u7248\u9009\u5b9a\u4e86\u8bed\u8a00\u65f6\u7167\u642c\u5b83,\u53ea\u6362\u8bed\u8a00\u3002 */
    @Volatile private var defaultUa: String = ""
    @Volatile private var defaultMetadataJson: JsonObject? = null
    @Volatile private var appContext: Context? = null
    @Volatile private var debuggingOn = false

    private val socketName: String get() = DevtoolsSocket.name(Process.myPid())

    @Synchronized
    private fun init(context: Context, st: WebSettings) {
        if (!debuggingOn) {
            WebView.setWebContentsDebuggingEnabled(true)
            debuggingOn = true
        }
        if (modes == null) modes = SiteModes(File(context.applicationContext.filesDir, "web"))
        if (appContext == null) appContext = context.applicationContext
        if (desktopUa != null) return
        val defaultUa = runCatching { WebSettings.getDefaultUserAgent(context) }.getOrDefault("")
        this.defaultUa = defaultUa
        val (major, full) = DesktopProfile.version(defaultUa) ?: ("120" to "120.0.0.0")
        val metadataOk = WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA)
        // \u7b2c\u4e00\u6b21\u6539\u8bbe\u7f6e\u4e4b\u524d\u53d6\u5185\u6838\u81ea\u5df1\u7684 UA-CH,\u624b\u673a\u7248\u7ad9\u70b9\u6362\u56de\u5b83
        val probe = if (metadataOk) runCatching { WebSettingsCompat.getUserAgentMetadata(st) }.getOrNull() else null
        val engine = probe?.brandVersionList?.map { Brand(it.brand, it.majorVersion, it.fullVersion) }
        val brands = DesktopProfile.brands(engine, major, full)
        defaultMetadata = probe
        defaultMetadataJson = probe?.let { m ->
            DesktopProfile.metadata(
                m.brandVersionList.map { Brand(it.brand, it.majorVersion, it.fullVersion) }, m.fullVersion.orEmpty(), m.platform.orEmpty(),
                m.platformVersion.orEmpty(), m.architecture.orEmpty(), m.model.orEmpty(), m.isMobile,
                if (m.bitness == UserAgentMetadata.BITNESS_DEFAULT) "" else m.bitness.toString(), m.isWow64,
            )
        }
        desktopMetadata = if (metadataOk) {
            UserAgentMetadata.Builder()
                .setBrandVersionList(brands.map { UserAgentMetadata.BrandVersion.Builder().setBrand(it.brand).setMajorVersion(it.major).setFullVersion(it.full).build() })
                .setFullVersion(full).setPlatform(DesktopProfile.PLATFORM).setPlatformVersion("").setArchitecture("x86")
                .setModel("").setMobile(false).setBitness(64).setWow64(false).build()
        } else null
        desktop = DesktopProfile.userAgentOverride(major, full, brands)
        desktopUa = DesktopProfile.userAgent(major)
    }

    /**
     * \u7528\u6237\u5728 Orbit \u91cc\u9009\u5b9a\u7684\u8bed\u8a00\u5bf9\u5e94\u7684 Accept-Language;\u8ddf\u968f\u7cfb\u7edf\u4e3a null\u3002\u6807\u7b7e\u5148\u6309 ICU \u7684\u5e38\u89c1\u5199\u6cd5\u8865\u5168
     * (en → en-Latn-US)\u518d\u5199\u6210\u8bf7\u6c42\u5934\u3002
     */
    private fun chosenAcceptLanguage(): String? {
        val tag = appContext?.let { runCatching { AppLanguage.current(it).tag }.getOrNull() } ?: return null
        return PageLanguage.acceptLanguage(ULocale.addLikelySubtags(ULocale.forLanguageTag(tag)).toLanguageTag())
    }

    // \u9000\u8def\u8fd9\u4e00\u5c42:UA\u3001UA-CH(\u652f\u6301\u65f6)\u3001\u5bbd\u89c6\u53e3\u3002\u4eff\u771f\u8fde\u4e0a\u540e\u4ee5\u4eff\u771f\u4e3a\u51c6(\u8bed\u8a00\u53ea\u6709\u4eff\u771f\u80fd\u8bbe,\u89c1 [attach] \u91cc\u7684\u91cd\u65b0\u52a0\u8f7d)
    private fun applySettings(st: WebSettings, mobile: Boolean) {
        st.userAgentString = if (mobile) null else desktopUa
        st.useWideViewPort = !mobile
        st.loadWithOverviewMode = !mobile
        val meta = if (mobile) defaultMetadata else desktopMetadata
        if (meta != null && WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA)) {
            runCatching { WebSettingsCompat.setUserAgentMetadata(st, meta) }
        }
    }

    private fun cached(tab: WebTab): CdpSession? {
        val link = links[tab] ?: return null
        link.session?.takeIf { !it.closed.value }?.let { return it }
        if (!tab.destroyed && !link.lock.isLocked && retryAllowed(link)) scope.launch { attach(link) }
        return null
    }

    private fun retryAllowed(link: Link) =
        link.degradedAt == 0L || SystemClock.elapsedRealtime() - link.degradedAt >= DEGRADED_RETRY_MS

    private suspend fun attach(link: Link): CdpSession? = link.lock.withLock {
        link.session?.takeIf { !it.closed.value }?.let { return it }
        val tab = link.tab
        if (tab.destroyed || tab.crashed || links[tab] !== link || !retryAllowed(link)) return null
        val p = path() ?: return null
        val s = try {
            link.targetId?.let { reopen(p, it) } ?: find(p, link)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "attach tab ${tab.id}: ${e.message}")
            null
        }
        if (s == null) {
            link.degradedAt = SystemClock.elapsedRealtime()
            // \u4ee3\u8fde\u8fd9\u6761\u8def\u53ef\u80fd\u5df2\u7ecf\u65ad\u4e86(\u52a9\u624b\u6ca1\u4e86):\u4e0b\u6b21\u91cd\u65b0\u68c0\u6d4b
            if (p.route == Route.Relay) invalidate(p)
            return null
        }
        link.session = s
        link.degradedAt = 0L
        link.configured = null
        // \u65b0\u4f1a\u8bdd\u4e0a\u6ca1\u6709\u4eff\u771f(\u65ad\u5f00\u65f6 WebView \u5df2\u64a4\u9500)
        link.metricsSet = false
        link.sessionScriptId = null
        runCatching { configure(link, s) }.onFailure { Log.w(TAG, "emulation on tab ${tab.id}: ${it.message}") }
        if (!link.everAttached && link.loadedBeforeAttach && (!link.mobile || link.acceptLanguage != null)) {
            // \u9875\u9762\u5728\u4eff\u771f\u8bbe\u597d\u4e4b\u524d\u5c31\u52a0\u8f7d\u4e86(\u5f39\u51fa\u7684\u6807\u7b7e\u3001\u7b2c\u4e00\u9875\u6ca1\u7b49\u5230\u4f1a\u8bdd\u7b49):\u6309\u684c\u9762\u7248\u6216\u9009\u5b9a\u7684\u8bed\u8a00\u91cd\u65b0\u52a0\u8f7d\u4e00\u6b21\u3002
            // WebView \u8bbe\u7f6e\u91cc\u6ca1\u6709\u8bed\u8a00\u8fd9\u4e00\u9879,\u53ea\u6709\u4eff\u771f\u80fd\u6362\u8bf7\u6c42\u5934,\u6240\u4ee5\u624b\u673a\u7248\u9009\u5b9a\u4e86\u8bed\u8a00\u65f6\u4e5f\u8981\u91cd\u8f7d
            withContext(Dispatchers.Main) { if (!tab.destroyed) tab.view.reload() }
        }
        link.everAttached = true
        watch(link, s)
        s
    }

    private suspend fun configure(link: Link, s: CdpSession) {
        val mobile = link.mobile
        if (mobile) {
            // \u8ddf\u968f\u7cfb\u7edf\u65f6\u7a7a UA \u5373\u64a4\u9500\u8986\u76d6,\u56de\u5230 WebView \u8bbe\u7f6e\u91cc\u7684(\u5df2\u6362\u56de\u9ed8\u8ba4);\u9009\u5b9a\u4e86\u8bed\u8a00\u65f6\u7167\u642c\u9ed8\u8ba4\u8eab\u4efd\u3001\u53ea\u6362\u8bed\u8a00
            s.send("Emulation.setUserAgentOverride", PageLanguage.mobileOverride(defaultUa, defaultMetadataJson, link.acceptLanguage), timeoutMs = CALL_TIMEOUT_MS)
            s.send("Emulation.clearDeviceMetricsOverride", timeoutMs = CALL_TIMEOUT_MS)
            link.metricsSet = false
            s.inputScale = 1.0
            link.inputScale = 1.0
            DesktopProfile.clearMediaCall().let { (m, p) -> runCatching { s.send(m, p, timeoutMs = CALL_TIMEOUT_MS) } }
            link.sessionScriptId?.let { id ->
                runCatching { s.send("Page.removeScriptToEvaluateOnNewDocument", buildJsonObject { put("identifier", id) }, timeoutMs = CALL_TIMEOUT_MS) }
                link.sessionScriptId = null
            }
        } else {
            // \u8fd8\u6ca1\u6392\u7248\u65f6\u6309\u5bbf\u4e3b\u9ed8\u8ba4\u7684\u684c\u9762\u89c6\u53e3\u5c3a\u5bf8
            val (size, display) = withContext(Dispatchers.Main) {
                val v = link.tab.view
                (if (v.width > 0 && v.height > 0) v.width to v.height else DesktopProfile.HOST_WIDTH to DesktopProfile.HOST_HEIGHT) to (v.display?.displayId ?: -1)
            }
            val (w, h) = size
            desktop?.let { s.send("Emulation.setUserAgentOverride", PageLanguage.withLanguage(it, link.acceptLanguage), timeoutMs = CALL_TIMEOUT_MS) }
            // \u89e6\u6478\u3001\u6307\u9488\u4e0e\u60ac\u505c:\u6bcf\u6761\u5355\u72ec\u53d1,\u5185\u6838\u4e0d\u8ba4\u7684\u90a3\u6761\u4e0d\u5f71\u54cd\u522b\u7684
            for ((m, p) in DesktopProfile.emulationCalls()) {
                runCatching { s.send(m, p, timeoutMs = CALL_TIMEOUT_MS) }.onFailure { Log.i(TAG, "$m not applied on tab ${link.tab.id}: ${it.message}") }
            }
            if (link.sessionScriptId == null && !WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                link.sessionScriptId = runCatching {
                    s.send("Page.addScriptToEvaluateOnNewDocument", buildJsonObject { put("source", DesktopProfile.identityScript()) }, timeoutMs = CALL_TIMEOUT_MS)["identifier"]
                        ?.jsonPrimitive?.contentOrNull
                }.getOrNull()
            }
            val hand = link.handOperated
            val fit = if (hand) null else DesktopProfile.fitScale(w, baseDpr(link, s, display).toFloat())
            DesktopProfile.viewportCall(hand, w, h, fit).let { (m, p) -> s.send(m, p, timeoutMs = CALL_TIMEOUT_MS) }
            link.metricsSet = !hand
            link.emulatedDpr = if (hand) null else readDpr(s)
            // \u7f29\u653e\u540e Input \u57df\u7684\u5750\u6807\u6309\u7f29\u653e\u524d\u7684\u89c6\u56fe(DIP)\u89e3\u91ca:\u8c03\u7528\u65b9\u7167\u65e7\u7ed9 CSS \u50cf\u7d20,\u53d1\u9001\u65f6\u4e58\u4e0a
            s.inputScale = fit ?: 1.0
            link.inputScale = s.inputScale
            Log.i(TAG, if (hand) "tab ${link.tab.id} desktop identity without viewport emulation (hand-operated)" else "tab ${link.tab.id} desktop viewport fitted to ${w}x$h view px (scale $fit)")
        }
        link.configured = mobile
    }

    /**
     * \u4e0d\u52a0\u4eff\u771f\u65f6 WebView \u6bcf CSS \u50cf\u7d20\u5360\u51e0\u4e2a\u89c6\u56fe\u50cf\u7d20\u3002\u5b83\u53d6\u51b3\u4e8e WebView \u8ba4\u7684\u663e\u793a\u5bc6\u5ea6,\u89c6\u56fe\u6362\u4e86\u663e\u793a\u53ef\u80fd\u5c31\u53d8,
     * \u6240\u4ee5\u6309\u663e\u793a\u8bb0;\u8981\u91cd\u91cf\u65f6\u5148\u64a4\u6389\u4eff\u771f,\u7b49\u9875\u9762\u8bfb\u5230\u7684\u503c\u79bb\u5f00\u4eff\u771f\u65f6\u7684\u503c\u518d\u53d6\u3002
     */
    private suspend fun baseDpr(link: Link, s: CdpSession, display: Int): Double {
        link.baseDpr?.takeIf { link.baseDprDisplay == display }?.let { return it }
        var v = if (link.metricsSet) {
            s.send("Emulation.clearDeviceMetricsOverride", timeoutMs = CALL_TIMEOUT_MS)
            link.metricsSet = false
            var cur: Double? = null
            val until = SystemClock.elapsedRealtime() + DPR_SETTLE_MS
            while (SystemClock.elapsedRealtime() < until) {
                cur = readDpr(s)
                if (cur != null && cur != link.emulatedDpr) break
                delay(DPR_POLL_MS)
            }
            cur
        } else readDpr(s)
        if (v == null || v <= 0) v = link.baseDpr ?: withContext(Dispatchers.Main) { link.tab.view.resources.displayMetrics.density.toDouble() }
        link.baseDpr = v
        link.baseDprDisplay = display
        return v
    }

    private suspend fun readDpr(s: CdpSession): Double? = runCatching {
        s.evaluate("devicePixelRatio", timeoutMs = CALL_TIMEOUT_MS)["value"]?.jsonPrimitive?.contentOrNull?.toDouble()
    }.getOrNull()

    private fun watch(link: Link, s: CdpSession) {
        scope.launch {
            s.closed.first { it }
            val tab = link.tab
            if (links[tab] !== link || tab.destroyed || tab.crashed || link.session !== s) return@launch
            link.session = null
            // \u6bcf\u6b21\u65ad\u7ebf\u5404\u91cd\u8fde\u4e00\u6b21;\u8fde\u4e0d\u4e0a\u8fd9\u4e2a\u6807\u7b7e\u964d\u7ea7,\u8fc7\u4e00\u9635\u518d\u8bd5
            delay(RECONNECT_BACKOFF_MS)
            if (attach(link) == null) Log.w(TAG, "tab ${tab.id} lost its devtools session and could not reconnect: degraded")
        }
    }

    /** \u5df2\u77e5 targetId:\u76f4\u63a5\u8fde\u56de\u53bb(\u6807\u7b7e\u4e0e\u76ee\u6807\u7684\u5bf9\u5e94\u8de8\u5bfc\u822a\u4e0d\u53d8)\u3002\u76ee\u6807\u6ca1\u4e86\u4e3a null\u3002 */
    private suspend fun reopen(p: Path, targetId: String): CdpSession? {
        val t = CdpDiscovery.list(p.transport, socketName, timeoutMs = DISCOVERY_TIMEOUT_MS).firstOrNull { it.id == targetId } ?: return null
        val ws = t.webSocketDebuggerUrl ?: return null
        return connect(p, ws)
    }

    private suspend fun find(p: Path, link: Link): CdpSession? {
        val tab = link.tab
        val marker = UUID.randomUUID().toString()
        if (!mark(tab, marker)) return null
        val claimed = links.values.mapNotNull { l -> l.targetId.takeIf { l !== link } }.toSet()
        val tabUrl = withContext(Dispatchers.Main) { tab.view.url }
        val candidates = TargetMatch.candidates(CdpDiscovery.list(p.transport, socketName, timeoutMs = DISCOVERY_TIMEOUT_MS), claimed, tabUrl)
        for (t in candidates) {
            val s = connect(p, t.webSocketDebuggerUrl!!) ?: continue
            val v = runCatching {
                s.evaluate(TargetMatch.READ_SCRIPT, timeoutMs = MARK_TIMEOUT_MS)["value"]?.jsonPrimitive?.contentOrNull
            }.getOrNull()
            if (TargetMatch.isMarker(v, marker)) {
                runCatching { s.evaluate(TargetMatch.CLEAR_SCRIPT, timeoutMs = MARK_TIMEOUT_MS) }
                link.targetId = t.id
                return s
            }
            s.close()
        }
        Log.w(TAG, "no devtools target carries tab ${tab.id}'s marker (${candidates.size} candidates)")
        return null
    }

    // \u63e1\u624b\u6709\u4e0a\u9650(\u5230\u70b9\u5173\u6d41),\u5361\u4f4f\u7684\u63e1\u624b\u4e0d\u4f1a\u4e00\u76f4\u5360\u7740\u6807\u7b7e\u7684\u9501
    private suspend fun connect(p: Path, webSocketUrl: String): CdpSession? =
        try {
            CdpSession.connect(p.transport, socketName, CdpDiscovery.webSocketPath(webSocketUrl), handshakeTimeoutMs = CONNECT_TIMEOUT_MS)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "devtools connect via ${p.route}: ${e.message}")
            null
        }

    /** \u5728\u6807\u7b7e\u5f53\u524d\u6587\u6863\u91cc\u5199\u4e0b\u6807\u8bb0(\u4e3b\u7ebf\u7a0b\u6267\u884c),\u7b49\u5b83\u6267\u884c\u5b8c\u3002 */
    private suspend fun mark(tab: WebTab, marker: String): Boolean {
        val done = CompletableDeferred<Boolean>()
        withContext(Dispatchers.Main) {
            if (tab.destroyed) done.complete(false)
            else tab.view.evaluateJavascript(TargetMatch.markScript(marker)) { done.complete(true) }
        }
        return withTimeoutOrNull(MARK_TIMEOUT_MS) { done.await() } ?: false
    }

    private suspend fun path(): Path? = pathLock.withLock {
        val forced = forceRoute
        if (forced == Route.None) return publish(null, Route.None)
        path?.let { if (forced == null || it.route == forced) return it }
        if (forced == Route.Direct || (forced == null && !directFailed)) {
            val direct = DirectTransport()
            if (probe(direct)) return publish(Path(Route.Direct, direct), Route.Direct)
            if (forced == null) {
                directFailed = true
                Log.i(TAG, "direct devtools connection refused; trying the phone helper")
            }
        }
        if (forced == Route.Relay || forced == null) {
            if (forced == null && SystemClock.elapsedRealtime() - relayFailedAt < RELAY_RETRY_MS && relayFailedAt != 0L) return publish(null, Route.None)
            relay?.let { open ->
                val t = RelayTransport(open)
                if (probe(t)) return publish(Path(Route.Relay, t), Route.Relay)
                relayFailedAt = SystemClock.elapsedRealtime()
            }
        }
        publish(null, Route.None)
    }

    private fun publish(p: Path?, r: Route): Path? {
        path = p
        _route.value = r
        _available.value = p != null
        return p
    }

    private suspend fun invalidate(p: Path) = pathLock.withLock {
        if (path === p) publish(null, Route.Unknown)
    }

    private suspend fun probe(t: CdpTransport): Boolean =
        runCatching { CdpDiscovery.version(t, socketName, timeoutMs = PROBE_TIMEOUT_MS) }.isSuccess

    companion object {
        private const val TAG = "OrbitDevtools"
        private const val ATTACH_TIMEOUT_MS = 3_000L
        /** \u7b2c\u4e00\u6b21\u5bfc\u822a\u524d\u7b49\u4f1a\u8bdd\u7684\u4e0a\u9650:\u8fde\u4e0d\u4e0a\u4e5f\u4e0d\u80fd\u628a\u6253\u5f00\u7f51\u9875\u62d6\u592a\u4e45\u3002 */
        private const val BEFORE_LOAD_WAIT_MS = 2_500L
        private const val PROBE_TIMEOUT_MS = 2_000L
        private const val DISCOVERY_TIMEOUT_MS = 3_000L
        private const val CONNECT_TIMEOUT_MS = 2_000L
        private const val MARK_TIMEOUT_MS = 2_000L
        private const val CALL_TIMEOUT_MS = 3_000L
        private const val RECONNECT_BACKOFF_MS = 500L
        private const val DPR_SETTLE_MS = 500L
        private const val DPR_POLL_MS = 50L
        /** \u964d\u7ea7\u7684\u6807\u7b7e\u8fc7\u8fd9\u4e48\u4e45\u518d\u8bd5\u4e00\u6b21(\u52a9\u624b\u53ef\u80fd\u91cd\u65b0\u8d77\u6765\u4e86)\u3002 */
        private const val DEGRADED_RETRY_MS = 60_000L
        /** \u4ee3\u8fde\u68c0\u6d4b\u5931\u8d25\u540e\u8fc7\u8fd9\u4e48\u4e45\u624d\u518d\u6d4b(\u52a9\u624b\u53ef\u80fd\u8fd8\u6ca1\u8d77\u6765)\u3002 */
        private const val RELAY_RETRY_MS = 15_000L

        /** \u8fdb\u7a0b\u91cc\u90a3\u4e00\u4efd(App \u7ed9\u51fa)\u3002 */
        fun of(context: Context): WebDevtools = WebOwner.of(context).webDevtools
    }
}
