package com.orbit.assistant.cap.web

import android.view.WindowManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.webkit.WebViewAssetLoader
import com.orbit.assistant.cap.phone.a11y.DeviceSupport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import kotlin.coroutines.resume

/** \u771f\u673a\u6d4b\u8bd5:\u9000\u51fa\u4e00\u4e2a\u7f51\u7ad9\u53ea\u8fc7\u671f\u5b83\u7684 Cookie;\u5168\u90e8\u9000\u51fa\u6e05\u7a7a Cookie \u4e0e\u7f51\u9875\u5b58\u50a8\u3002\u7528 orbit \u7f51\u9875\u914d\u7f6e\u3002 */
@RunWith(AndroidJUnit4::class)
class WebLoginTest {
    @get:Rule val tmp = TemporaryFolder()
    private val instr = InstrumentationRegistry.getInstrumentation()
    private val ctx = instr.targetContext
    private lateinit var registry: SiteRegistry
    private lateinit var login: WebLogin

    @Before
    fun setUp() {
        registry = SiteRegistry(tmp.root)
        instr.runOnMainSync {
            login = WebLogin(WebTab.cookieManager(), WebTab.webStorage(), registry)
            login.logoutAll()
        }
    }

    @After
    fun tearDown() = instr.runOnMainSync { login.logoutAll() }

    private fun cookies(url: String): String? {
        var c: String? = null
        instr.runOnMainSync { c = WebTab.cookieManager().getCookie(url) }
        return c
    }

    private fun set(url: String, line: String) = instr.runOnMainSync { WebTab.cookieManager().setCookie(url, line) }

    @Test
    fun logoutExpiresCookiesForHost() {
        set("https://shop.example.com/", "sid=1; Path=/")
        set("https://shop.example.com/", "wide=1; Path=/; Domain=.example.com")
        set("https://news.example.org/", "keep=1; Path=/")
        registry.markLoggedIn("shop.example.com")
        registry.visited("news.example.org")
        var expired = 0
        instr.runOnMainSync { expired = login.logout("shop.example.com") }
        assertTrue("expired=$expired", expired >= 2)
        assertTrue(cookies("https://shop.example.com/").isNullOrEmpty())
        assertEquals("keep=1", cookies("https://news.example.org/"))
        assertEquals(listOf("news.example.org"), registry.list().map { it.host })
    }

    @Test
    fun logoutAllClearsCookiesAndStorage() = runBlocking<Unit> {
        val bounds = ctx.getSystemService(WindowManager::class.java).currentWindowMetrics.bounds
        lateinit var host: WebHost
        lateinit var tab: WebTab
        instr.runOnMainSync {
            host = WebHost(ctx, bounds.width(), bounds.height(), ctx.resources.displayMetrics.densityDpi)
            val loader = WebViewAssetLoader.Builder()
                .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(instr.context)).build()
            tab = WebTab(ctx, "t1", "task", listOf(loader))
            host.attach(tab)
        }
        try {
            val page = "https://appassets.androidplatform.net/assets/web-fixtures/host.html"
            assertTrue(tab.load(page))
            js(tab, "document.cookie = 'a=1; max-age=3600; path=/; secure'; localStorage.setItem('k', 'v')")
            assertNotNull(cookies(page))
            instr.runOnMainSync { login.logoutAll() }
            assertTrue(cookies(page).isNullOrEmpty())
            // \u7f51\u9875\u5b58\u50a8\u7684\u6e05\u9664\u662f\u5f02\u6b65\u7684:\u91cd\u65b0\u6253\u5f00\u9875\u9762\u540e\u8bfb
            val cleared = DeviceSupport.pollUntil(5_000) {
                runBlocking {
                    tab.load(page)
                    js(tab, "localStorage.getItem('k')")
                }.takeIf { it == "null" }
            }
            assertEquals("null", cleared)
            assertTrue(registry.list().isEmpty())
        } finally {
            instr.runOnMainSync {
                tab.destroy()
                host.close()
            }
        }
    }

    @Test
    fun logoutAllAlsoClearsSessionCookies() {
        set("https://shop.example.com/", "session=1; Path=/")
        assertEquals("session=1", cookies("https://shop.example.com/"))
        instr.runOnMainSync { WebSites.logoutAll(ctx) }
        assertTrue(cookies("https://shop.example.com/").isNullOrEmpty())
    }

    @Test
    fun registryOrderShownInSettings() {
        registry.visited("a.example.com")
        registry.markLoggedIn("b.example.com")
        assertFalse(registry.list().first().host == "a.example.com")
    }

    private suspend fun js(tab: WebTab, script: String): String = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { c -> tab.view.evaluateJavascript(script) { c.resume(it) } }
    }
}
