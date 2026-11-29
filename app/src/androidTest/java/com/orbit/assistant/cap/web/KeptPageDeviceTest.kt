package com.orbit.assistant.cap.web

import android.view.WindowManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.webkit.WebViewAssetLoader
import com.orbit.assistant.ChineseUi
import com.orbit.assistant.core.cap.web.KeptPageClose
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * \u771f\u673a\u6d4b\u8bd5:\u4efb\u52a1\u7ed3\u675f\u540e\u7559\u4e0b\u4e00\u9875\u63a5\u7740\u8fd0\u884c\u3002\u4e00\u5957\u4e0d\u6302\u5728\u4efb\u52a1\u4e0a\u7684\u7f51\u9875([WebStack],\u548c\u4efb\u52a1\u91cc\u4e00\u6837\u5efa),\u6253\u5f00\u672c\u5730\u7684\u8ba1\u65f6\u9875,
 * \u7528 web_keep_open \u90a3\u6761\u8def\u6807\u4e0b\u5b83,\u518d\u300c\u7ed3\u675f\u4efb\u52a1\u300d([WebStack.close]):\u90a3\u4e00\u9875\u4e0d\u968f\u4efb\u52a1\u5173,\u4ea4\u5230\u8fdb\u7a0b\u91cc\u90a3\u4e00\u4efd [PageKeeper],
 * \u9875\u9762\u91cc\u7684\u8ba1\u65f6\u5668\u548c\u753b\u9762\u5e27\u63a5\u7740\u6da8;\u6ca1\u6807\u7684\u4e00\u9875\u7167\u5e38\u5173;\u7559\u65b0\u7684\u4e00\u9875\u9876\u6389\u65e7\u7684;\u6700\u540e\u7ecf [PageKeeper] \u5173\u6389\u3002
 * \u79d2\u6570\u53ef\u7528 `-e keptRunSec N` \u8c03(\u9ed8\u8ba4 5)\u3002
 */
@RunWith(AndroidJUnit4::class)
class KeptPageDeviceTest {
    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()

    private val instr = InstrumentationRegistry.getInstrumentation()
    private val ctx = instr.targetContext
    private val keeper = WebOwner.of(ctx).pageKeeper
    private val stacks = mutableListOf<WebStack>()
    private val seconds = InstrumentationRegistry.getArguments().getString("keptRunSec")?.toLongOrNull()?.coerceIn(1, 120) ?: 5L

    @Before
    fun setUp() {
        instr.runOnMainSync { keeper.close(KeptPageClose.User) }
    }

    @After
    fun tearDown() {
        instr.runOnMainSync {
            stacks.forEach { runCatching { it.close() } }
            keeper.close(KeptPageClose.User)
        }
    }

    private fun stack(task: String): WebStack {
        val bounds = ctx.getSystemService(WindowManager::class.java).currentWindowMetrics.bounds
        lateinit var s: WebStack
        instr.runOnMainSync {
            val loader = WebViewAssetLoader.Builder().addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(instr.context)).build()
            s = WebStack.create(ctx, task, bounds.width(), bounds.height(), ctx.resources.displayMetrics.densityDpi, listOf(loader))
            s.keepOrigin = { KeptOrigin("conv-$task", "run-$task", "\u6253\u5f00\u8ba1\u65f6\u9875,\u6302\u7740\u522b\u5173") }
        }
        stacks += s
        return s
    }

    private fun open(s: WebStack) = runBlocking { s.screen.navigate(TICKER, newTab = false) }.also { assertTrue("ticker loaded", it.loaded) }

    /** \u9875\u9762\u91cc\u6b64\u523b\u7684\u8ba1\u6570(\u8ba1\u65f6\u5668, \u753b\u9762\u5e27)\u3002 */
    private fun counts(tab: WebTab): Pair<Long, Long> {
        val latch = CountDownLatch(1)
        var raw = ""
        instr.runOnMainSync { tab.view.evaluateJavascript("window.ticks + ',' + window.frames") { raw = it; latch.countDown() } }
        assertTrue("page answered", latch.await(5, TimeUnit.SECONDS))
        val (a, b) = raw.trim('"').split(',')
        return a.toLong() to b.toLong()
    }

    /** \u4efb\u52a1\u7ed3\u675f(\u548c TaskRun \u6536\u5c3e\u4e00\u6837\u5728\u4e3b\u7ebf\u7a0b\u4e0a\u5173)\u3002 */
    private fun endTask(s: WebStack) {
        instr.runOnMainSync { s.close() }
        stacks -= s
    }

    @Test
    fun keptPageKeepsRunningAfterTheTaskEnds() {
        val s = stack("keep-1")
        open(s)
        val tab = s.pool.current("keep-1")!!
        val r = runBlocking { s.screen.keepOpen(true, "\u6d4b\u8bd5:\u63a5\u7740\u8fd0\u884c") }!!
        assertTrue(r.keep)
        assertEquals("appassets.androidplatform.net", r.host)
        assertNull("nothing kept before", r.replaces)
        endTask(s)

        // \u4efb\u52a1\u7684\u6c60\u5173\u4e86,\u8fd9\u4e00\u9875\u6ca1\u5173:\u4ea4\u5230\u4e86 PageKeeper,\u8fd8\u6302\u5728\u5b83\u90a3\u5757\u663e\u793a\u4e0a
        assertFalse("kept tab not destroyed at task end", tab.destroyed)
        assertTrue(tab === keeper.keptTab())
        val page = keeper.page.value!!
        assertEquals("conv-keep-1", page.conversationId)
        assertEquals("run-keep-1", page.runId)
        assertEquals("appassets.androidplatform.net" to null, keeper.recordFor("run-keep-1"))
        assertNotNull("still on its display", tab.view.parent)

        // \u9875\u9762\u63a5\u7740\u8dd1:\u8ba1\u65f6\u5668\u3001\u753b\u9762\u5e27\u90fd\u5728\u6da8
        val before = counts(tab)
        Thread.sleep(seconds * 1_000)
        val after = counts(tab)
        assertTrue("timer advanced ${before.first} -> ${after.first}", after.first - before.first >= seconds * 5)
        assertTrue("frames advanced ${before.second} -> ${after.second}", after.second > before.second)
        // \u753b\u4e2d\u753b\u540c\u4e00\u6765\u6e90\u7684\u753b\u9762\u4e5f\u6709
        assertNotNull("live frame", runBlocking { keeper.frames().let { f -> kotlinx.coroutines.withTimeoutOrNull(5_000) { f.first { it != null } } } })

        // \u7ecf PageKeeper \u5173\u6389:\u6807\u7b7e\u9500\u6bc1,\u8bb0\u4e0b\u539f\u56e0
        instr.runOnMainSync { assertTrue(keeper.close(KeptPageClose.User)) }
        assertTrue(tab.destroyed)
        assertNull(keeper.page.value)
        assertEquals("appassets.androidplatform.net" to "user", keeper.recordFor("run-keep-1"))
    }

    @Test
    fun unmarkedPagesCloseWithTheTask() {
        val s = stack("plain")
        open(s)
        val tab = s.pool.current("plain")!!
        endTask(s)
        assertTrue(tab.destroyed)
        assertNull(keeper.page.value)
    }

    @Test
    fun takenBackMarkClosesWithTheTask() {
        val s = stack("back")
        open(s)
        val tab = s.pool.current("back")!!
        runBlocking { s.screen.keepOpen(true, "x") }
        assertFalse(runBlocking { s.screen.keepOpen(false, "\u4e0d\u7528\u4e86") }!!.keep)
        endTask(s)
        assertTrue(tab.destroyed)
        assertNull(keeper.page.value)
    }

    @Test
    fun keepingAnotherPageClosesTheOldOne() {
        val a = stack("first")
        open(a)
        val first = a.pool.current("first")!!
        runBlocking { a.screen.keepOpen(true, "x") }
        endTask(a)
        val b = stack("second")
        open(b)
        // \u5df2\u7ecf\u7559\u7740\u4e00\u9875:\u7ed3\u679c\u91cc\u8bf4\u6e05\u4f1a\u9876\u6389\u5b83
        assertEquals("appassets.androidplatform.net", runBlocking { b.screen.keepOpen(true, "y") }!!.replaces)
        endTask(b)
        assertTrue("old kept page closed", first.destroyed)
        assertEquals("conv-second", keeper.page.value?.conversationId)
        assertEquals("appassets.androidplatform.net" to "replaced", keeper.recordFor("run-first"))
    }

    private companion object {
        const val TICKER = "https://appassets.androidplatform.net/assets/web-fixtures/ticker.html"
    }
}
