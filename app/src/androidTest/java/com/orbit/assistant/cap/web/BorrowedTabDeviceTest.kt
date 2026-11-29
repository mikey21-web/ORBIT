package com.orbit.assistant.cap.web

import android.os.SystemClock
import android.view.WindowManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.webkit.WebViewAssetLoader
import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.coroutines.resume

/**
 * \u771f\u673a\u6d4b\u8bd5:\u501f\u6765\u7684\u6807\u7b7e(\u7528\u6237\u5728\u6d4f\u89c8\u5668\u9875\u4e0a\u770b\u7740\u7684\u90a3\u4e00\u4e2a)\u5f53\u4efb\u52a1\u7684\u5f53\u524d\u6807\u7b7e\u7528\u3002\u4e0d\u7ecf\u4efb\u52a1,\u76f4\u63a5\u62ff\u6807\u7b7e\u6c60\u548c\u7f51\u9875\u7aef\u53e3:
 * \u300c\u7528\u6237\u7684\u6807\u7b7e\u300d\u6302\u5728\u53e6\u4e00\u5757\u7f51\u9875\u663e\u793a\u4e0a(\u4ee3\u66ff\u6d4f\u89c8\u5668\u9875\u7684\u754c\u9762),\u501f\u8fdb\u4efb\u52a1\u7684\u6c60,\u7f51\u9875\u5de5\u5177\u5728\u5b83\u4e0a\u9762\u8bfb\u3001\u70b9;
 * \u501f\u6765\u7684\u4e0d\u6302\u5230\u4efb\u52a1\u7684\u663e\u793a\u4e0a\u3001\u4e0d\u7b97\u4e0a\u9650\u3001\u6253\u5f00\u7f51\u5740\u53e6\u5f00\u65b0\u6807\u7b7e;\u8fd8\u56de\u53bb\u548c\u4efb\u52a1\u7ed3\u675f\u90fd\u4e0d\u9500\u6bc1\u5b83;\u7528\u6237\u5173\u9875\u9762\u65f6\u4efb\u52a1\u6536\u4e0b\u5b83\u63a5\u7740\u7528\u3002
 * \u4e0d\u9700\u8981\u5185\u7f6e\u52a9\u624b,\u4e0d\u78b0\u4e3b\u5c4f\u3002
 */
@RunWith(AndroidJUnit4::class)
class BorrowedTabDeviceTest {
    private val instr = InstrumentationRegistry.getInstrumentation()
    private val ctx = instr.targetContext
    private lateinit var host: WebHost
    private lateinit var userHost: WebHost
    private lateinit var pool: WebTabPool
    private lateinit var userTab: WebTab
    private val task = "task-borrow"

    private fun fixture(name: String) = "https://appassets.androidplatform.net/assets/web-fixtures/$name"

    @Before
    fun setUp() {
        val bounds = ctx.getSystemService(WindowManager::class.java).currentWindowMetrics.bounds
        val dpi = ctx.resources.displayMetrics.densityDpi
        instr.runOnMainSync {
            val assets = WebViewAssetLoader.AssetsPathHandler(instr.context)
            val loaders = listOf(WebViewAssetLoader.Builder().addPathHandler("/assets/", assets).build())
            host = WebHost(ctx, bounds.width(), bounds.height(), dpi)
            userHost = WebHost(ctx, bounds.width(), bounds.height(), dpi)
            pool = WebTabPool(ctx, host, perTask = 2, budget = TabBudget(), assetLoaders = loaders)
            // \u7528\u6237\u7684\u6807\u7b7e:\u4e0d\u5f52\u6c60\u7ba1,\u6302\u5728\u81ea\u5df1\u7684\u90a3\u5757\u663e\u793a\u4e0a(\u6d4f\u89c8\u5668\u9875\u7684\u754c\u9762\u5728\u771f\u673a\u4e0a\u662f Activity \u7684\u7a97\u53e3)
            userTab = WebTab(ctx, "browser1", "user-browser", loaders)
            userTab.devtools.setHandOperated(userTab)
            userHost.attach(userTab, desktop = false)
        }
        runBlocking { assertTrue(userTab.load(fixture("inputs.html"))) }
    }

    @After
    fun tearDown() {
        instr.runOnMainSync {
            pool.close()
            if (!userTab.destroyed) userTab.destroy()
            host.close()
            userHost.close()
        }
    }

    private fun screen() = WebScreen(pool, task, host, SystemClock::uptimeMillis)
    private fun main(block: () -> Unit) = instr.runOnMainSync(block)

    private suspend fun js(tab: WebTab, script: String): String = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { c -> tab.view.evaluateJavascript(script) { c.resume(it) } }
    }

    private fun ScreenSnapshot.ref(resourceId: String): String =
        elements.firstOrNull { it.resourceId == resourceId }?.ref ?: error("$resourceId not in ${elements.map { it.resourceId }}")

    @Test
    fun webToolsActOnTheBorrowedTabWhereItIs() = runBlocking<Unit> {
        var attached = false
        main { attached = pool.attachExternal(task, userTab) }
        assertTrue(attached)
        main {
            assertSame(userTab, pool.current(task))
            assertTrue(pool.isExternal(userTab.id))
            // \u4e0d\u6302\u5230\u4efb\u52a1\u7684\u7f51\u9875\u663e\u793a\u4e0a,\u4e0d\u7b97\u4e0a\u9650
            assertSame(userHost, (userTab.view.parent as android.view.View).tag)
            assertEquals(0, pool.tabCount())
        }
        val s = screen()
        val snap = s.snapshot()
        assertTrue(snap.snapshotId.startsWith("wbrowser1-"))
        val r = s.tapRef(snap.ref("#counter"), snap.snapshotId)
        assertTrue("$r", r is ActionResult.Ok)
        assertEquals("1", js(userTab, "window.clicks"))
        assertEquals("true", js(userTab, "window.lastTrusted"))
        // \u622a\u56fe\u753b\u7684\u662f\u8fd9\u4e2a\u89c6\u56fe\u672c\u8eab
        assertNotNull(s.screenshotPng())
        // \u6253\u5f00\u7f51\u5740\u4e0d\u6362\u8d70\u7528\u6237\u7684\u8fd9\u4e00\u9875:\u53e6\u5f00\u65b0\u6807\u7b7e
        val nav = s.navigate(fixture("elements.html"), newTab = false)
        assertTrue(nav.newTab)
        main {
            assertNotSame(userTab, pool.current(task))
            assertTrue(userTab.view.url!!.endsWith("inputs.html"))
            assertEquals(1, pool.tabCount())
        }
        // \u5207\u56de\u6765\u7167\u6837\u80fd\u7528;\u4efb\u52a1\u7ed3\u675f\u65f6\u8fd8\u56de\u53bb,\u4e0d\u9500\u6bc1
        main { assertSame(userTab, pool.switchTo(task, userTab.id)) }
        main { pool.closeAll(task) }
        main {
            assertFalse(userTab.destroyed)
            assertFalse(pool.isExternal(userTab.id))
            assertSame(userHost, (userTab.view.parent as android.view.View).tag)
        }
    }

    @Test
    fun detachReturnsAndAdoptKeepsThePage() = runBlocking<Unit> {
        main { assertTrue(pool.attachExternal(task, userTab)) }
        // \u501f\u8fdb\u6765\u4e24\u6b21\u53ea\u662f\u5207\u8fc7\u53bb
        main { assertTrue(pool.attachExternal(task, userTab)) }
        // \u522b\u7684\u4efb\u52a1\u501f\u4e0d\u8d70\u540c\u4e00\u4e2a
        main { assertFalse(pool.attachExternal("other", userTab)) }
        main {
            assertTrue(pool.detachExternal(userTab.id))
            assertEquals(null, pool.current(task))
            assertFalse(userTab.destroyed)
            assertFalse(pool.detachExternal(userTab.id))
        }
        // \u7528\u6237\u5173\u6389\u9875\u9762:\u4efb\u52a1\u6536\u4e0b\u5b83\u5f53\u666e\u901a\u6807\u7b7e,\u6302\u5230\u4efb\u52a1\u7684\u663e\u793a\u4e0a,\u9875\u9762\u72b6\u6001\u8fd8\u5728
        js(userTab, "document.getElementById('counter').click()")
        main { assertTrue(pool.attachExternal(task, userTab)) }
        main {
            assertTrue(pool.detachExternal(userTab.id))
            assertTrue(pool.adopt(task, userTab, current = true))
            assertSame(userTab, pool.current(task))
            assertFalse(pool.isExternal(userTab.id))
            assertEquals(task, userTab.ownerTaskId)
            assertSame(host, (userTab.view.parent as android.view.View).tag)
            assertEquals(1, pool.tabCount())
        }
        assertEquals("1", js(userTab, "window.clicks"))
        // \u6536\u4e0b\u7684\u968f\u4efb\u52a1\u7ed3\u675f\u4e00\u8d77\u5173
        main { pool.closeAll(task) }
        main { assertTrue(userTab.destroyed) }
    }
}
