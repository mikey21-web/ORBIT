package com.orbit.assistant.eval

import android.hardware.display.DisplayManager
import android.util.DisplayMetrics
import android.view.Display
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.cap.phone.a11y.AndroidScreen
import com.orbit.assistant.cap.phone.a11y.DeviceSupport
import com.orbit.assistant.core.eval.APP_CAPABILITIES
import com.orbit.assistant.core.eval.AppCapabilities
import com.orbit.assistant.core.eval.PROBE_ALLOWLIST
import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.cap.phone.display.AgentDisplay
import com.orbit.assistant.core.cap.web.WebUrlPolicy
import com.orbit.assistant.cap.web.PageScript
import com.orbit.assistant.cap.web.WebHost
import com.orbit.assistant.cap.web.WebSites
import com.orbit.assistant.cap.web.WebTab
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import java.io.File

/**
 * \u8bc4\u6d4b\u5668\u81ea\u5df1\u5bf9\u8bbe\u5907\u7684\u53ea\u8bfb\u67e5\u770b:\u767d\u540d\u5355\u63a2\u9488\u3001\u524d\u7f6e\u6761\u4ef6\u3001\u4efb\u52a1\u7ed3\u675f\u540e\u5728\u865a\u62df\u5c4f\u4e0a\u5f00 App \u627e\u5b57\u3002
 * [sh] \u4ee5 shell \u8eab\u4efd\u6267\u884c\u547d\u4ee4;[loggedIn] \u662f\u4eba\u5de5\u6807\u8bb0\u300c\u5df2\u767b\u5f55\u300d\u7684\u5305\u540d\u5217\u8868\u6587\u4ef6(\u4e00\u884c\u4e00\u4e2a\u5305\u540d)\u3002
 */
class EvalProbes(private val sh: (String) -> String, private val loggedIn: File) {

    /** \u53ea\u6267\u884c [PROBE_ALLOWLIST] \u91cc\u7684\u547d\u4ee4;\u4efb\u52a1\u6587\u4ef6\u5199\u4e0d\u8fdb\u4efb\u610f\u547d\u4ee4\u3002 */
    fun run(name: String): String {
        val cmd = PROBE_ALLOWLIST[name] ?: error("probe not in allowlist: $name")
        return sh(cmd).trim()
    }

    /**
     * \u8fd9\u53f0\u624b\u673a\u4e0a\u80fd\u5904\u7406\u67d0\u7c7b\u4e8b\u7684 App(\u89c1 [APP_CAPABILITIES]):\u6309\u6807\u51c6 Intent \u67e5,\u9ed8\u8ba4\u5904\u7406\u7684\u6392\u5728\u524d\u9762\u3002
     * \u547d\u4ee4\u53ea\u7531\u80fd\u529b\u8868\u62fc\u51fa,\u4efb\u52a1\u6587\u4ef6\u5199\u4e0d\u8fdb\u53bb\u3002\u6ca1\u6709\u6807\u51c6 Intent \u7684\u80fd\u529b\u8fd4\u56de\u7a7a\u3002
     */
    fun appCandidates(capability: String): List<String> = APP_CAPABILITIES[capability].orEmpty()
        .flatMap { i -> AppCapabilities.commands(i).flatMap { cmd -> AppCapabilities.packagesIn(runCatching { sh(cmd) }.getOrDefault("")) } }
        .distinct()

    /**
     * `installed:<\u5305\u540d>`\u3001`app:<\u80fd\u529b>`\u3001`signedIn:<\u5305\u540d\u6216\u7f51\u7ad9>`(\u65e7\u5199\u6cd5 `login:<\u5305\u540d>`\u3001`site:<\u4e3b\u673a\u540d>`)\u3002
     * \u767b\u5f55\u6001:\u7f51\u7ad9\u53ea\u8ba4\u7ad9\u70b9\u767b\u8bb0\u8868\u91cc\u300c\u7528\u6237\u5728 Orbit \u91cc\u767b\u5f55\u8fc7\u300d\u7684(\u5728\u8bbe\u7f6e\u300c\u7f51\u7ad9\u767b\u5f55\u300d\u91cc\u767b\u5f55\u8fc7);App \u53ea\u8ba4\u4eba\u5de5\u6807\u8bb0([loggedIn]),
     * \u8bc4\u6d4b\u5668\u4e0d\u66ff\u7528\u6237\u5224\u65ad App \u7684\u767b\u5f55\u6001(\u6ca1\u6709\u5bf9\u6240\u6709 App \u90fd\u53ef\u9760\u7684\u63a2\u6cd5)\u3002\u6ca1\u767b\u5f55\u7684\u9898\u8df3\u8fc7,\u539f\u56e0\u5199\u300c\u672a\u767b\u5f55\u300d\u3002
     */
    fun requirementMet(req: String): Pair<Boolean, String> {
        val kind = req.substringBefore(':')
        val pkg = req.substringAfter(':', "")
        when (kind) {
            "site" -> return siteSignedIn(pkg)?.let { if (it) true to "" else false to "\u672a\u767b\u5f55:$pkg \u6ca1\u6709\u5728\u8bbe\u7f6e\u300c\u7f51\u7ad9\u767b\u5f55\u300d\u91cc\u767b\u5f55\u8fc7" }
                ?: (false to "\u524d\u7f6e\u6761\u4ef6\u5199\u6cd5\u4e0d\u5bf9:$req")
            "signedIn" -> return if (siteSignedIn(pkg) == true || appMarked(pkg)) true to ""
                else false to "\u672a\u767b\u5f55:$pkg(\u7f51\u7ad9\u8981\u5728\u8bbe\u7f6e\u300c\u7f51\u7ad9\u767b\u5f55\u300d\u91cc\u767b\u5f55\u8fc7,App \u8981\u6807\u8bb0\u5728 ${loggedIn.name} \u91cc)"
            "app" -> return if (appCandidates(pkg).isNotEmpty()) true to "" else false to "\u8fd9\u53f0\u624b\u673a\u4e0a\u6ca1\u6709\u80fd\u5904\u7406\u300c$pkg\u300d\u7684 App"
        }
        if (!PACKAGE.matches(pkg)) return false to "\u524d\u7f6e\u6761\u4ef6\u5199\u6cd5\u4e0d\u5bf9:$req"
        return when (kind) {
            "installed" ->
                if (sh("pm path $pkg").contains("package:")) true to "" else false to "\u6ca1\u88c5 $pkg"
            "login" -> if (appMarked(pkg)) true to "" else false to "\u672a\u767b\u5f55:$pkg \u6ca1\u6709\u6807\u8bb0\u4e3a\u5df2\u767b\u5f55(${loggedIn.name})"
            else -> false to "\u4e0d\u8ba4\u8bc6\u7684\u524d\u7f6e\u6761\u4ef6:$req"
        }
    }

    /** \u4eba\u5de5\u6807\u8bb0\u4e3a\u5df2\u767b\u5f55\u7684 App(\u4e00\u884c\u4e00\u4e2a\u5305\u540d)\u3002 */
    private fun appMarked(pkg: String) = runCatching { loggedIn.readLines().map { it.trim() } }.getOrDefault(emptyList()).contains(pkg)

    /** \u7f51\u7ad9\u5728\u8bbe\u7f6e\u300c\u7f51\u7ad9\u767b\u5f55\u300d\u91cc\u767b\u5f55\u8fc7:\u540c\u4e00\u4e2a\u53ef\u6ce8\u518c\u57df\u540d\u624d\u7b97(\u8ba4\u4e0d\u51fa\u53ef\u6ce8\u518c\u57df\u540d\u65f6\u8981\u4e3b\u673a\u540d\u5b8c\u5168\u76f8\u540c);\u5199\u6cd5\u4e0d\u662f\u7f51\u7ad9\u65f6\u4e3a null\u3002 */
    private fun siteSignedIn(site: String): Boolean? {
        val host = WebUrlPolicy.host("https://$site") ?: return null
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val want = WebUrlPolicy.registrable(host) ?: host
        return WebSites.registry(ctx).list().any { it.loggedInByUser && (WebUrlPolicy.registrable(it.host) ?: it.host) == want }
    }

    /** \u5728\u4e00\u5757\u65b0\u865a\u62df\u5c4f\u4e0a\u51b7\u542f\u52a8 [pkg](\u6216\u7528\u5b83\u6253\u5f00\u6df1\u94fe\u63a5),\u8bfb\u5c4f\u76f4\u5230\u770b\u5230 [text] \u6216\u8d85\u65f6\u3002 */
    suspend fun screenHas(pkg: String, text: String, deepLink: String?): Boolean {
        require(PACKAGE.matches(pkg)) { "bad package: $pkg" }
        val shell = DeviceSupport.shell()
        val metrics = DisplayMetrics().also {
            InstrumentationRegistry.getInstrumentation().targetContext.getSystemService(DisplayManager::class.java)
                .getDisplay(Display.DEFAULT_DISPLAY).getRealMetrics(it)
        }
        val display = AgentDisplay(shell, metrics.widthPixels, metrics.heightPixels, metrics.densityDpi, InstrumentationRegistry.getInstrumentation().targetContext.getSystemService(android.hardware.display.DisplayManager::class.java))
        try {
            val screen = AndroidScreen(DeviceSupport.service(), shell, DeviceSupport.ready(display))
            if (deepLink == null) {
                if (screen.openApp(pkg, cold = true) !is ActionResult.Ok) return false
            } else {
                // \u94fe\u63a5\u53ea\u5f53\u6570\u636e\u4f20\u7ed9 am,\u4e0d\u80fd\u5e26\u5f15\u53f7\u62fc\u51fa\u522b\u7684\u547d\u4ee4
                require('\'' !in deepLink && '\n' !in deepLink) { "bad deep link" }
                sh("am start --display ${display.displayId} -a android.intent.action.VIEW -d '$deepLink' -p $pkg")
            }
            val want = text.replace(WS, "")
            val end = System.currentTimeMillis() + SCREEN_WAIT_MS
            while (true) {
                val seen = screen.snapshot().elements.joinToString("") { it.name }.replace(WS, "")
                if (want in seen) return true
                if (System.currentTimeMillis() > end) return false
                delay(500)
            }
        } finally {
            display.release()
        }
    }

    /**
     * \u5728\u4e00\u4e2a\u65b0\u7684\u540e\u53f0\u7f51\u9875\u6807\u7b7e\u91cc\u6253\u5f00 [url],\u8bfb\u6574\u9875\u6587\u5b57(\u81f3\u591a [WEB_PAGES] \u6bb5),\u627e [text](\u5ffd\u7565\u7a7a\u767d)\u3002
     * \u7528 orbit \u7f51\u9875\u914d\u7f6e,\u767b\u5f55\u72b6\u6001\u548c Agent \u7528\u7684\u4e00\u6837\u3002
     */
    suspend fun webHas(url: String, text: String): Boolean {
        require(WebUrlPolicy.checkNavigable(url) == null) { "bad url: $url" }
        val instr = InstrumentationRegistry.getInstrumentation()
        val ctx = instr.targetContext
        val metrics = DisplayMetrics().also {
            ctx.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).getRealMetrics(it)
        }
        lateinit var host: WebHost
        lateinit var tab: WebTab
        withContext(Dispatchers.Main) {
            host = WebHost(ctx, metrics.widthPixels, metrics.heightPixels, metrics.densityDpi)
            tab = WebTab(ctx, "probe", "eval")
            host.attach(tab)
        }
        try {
            tab.load(url)
            val page = PageScript(tab)
            page.install()
            val want = text.replace(WS, "")
            var offset = 0
            repeat(WEB_PAGES) {
                val o = runCatching { Json.parseToJsonElement(page.readPage(30_000, offset)).jsonObject }.getOrNull() ?: return false
                val got = (o["text"] as? JsonPrimitive)?.content.orEmpty().replace(WS, "")
                if (want in got) return true
                offset = (o["nextOffset"] as? JsonPrimitive)?.intOrNull ?: return false
            }
            return false
        } finally {
            withContext(Dispatchers.Main + NonCancellable) {
                tab.destroy()
                host.close()
            }
        }
    }

    private companion object {
        const val WEB_PAGES = 5
        val PACKAGE = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+$")
        val WS = Regex("\\s+")
        const val SCREEN_WAIT_MS = 10_000L
    }
}
