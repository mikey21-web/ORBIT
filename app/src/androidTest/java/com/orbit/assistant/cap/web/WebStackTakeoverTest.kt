package com.orbit.assistant.cap.web

import org.junit.Rule
import com.orbit.assistant.ChineseUi
import android.view.Display
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.webkit.WebViewAssetLoader
import com.orbit.assistant.cap.phone.a11y.DeviceSupport
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.core.tool.HandBack
import com.orbit.assistant.core.tool.HandBackOutcome
import com.orbit.assistant.takeover.HandoverActivity
import com.orbit.assistant.takeover.Takeover
import com.orbit.assistant.takeover.TakeoverPort
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Collections
import kotlin.coroutines.resume

/**
 * \u771f\u673a\u6d4b\u8bd5:\u4efb\u52a1\u91cc\u771f\u5b9e\u7684\u7f51\u9875\u63a5\u7ba1\u8def\u5f84\u3002\u63a5\u7ba1\u72b6\u6001\u673a → \u4efb\u52a1\u7684\u63a5\u7ba1\u7aef\u53e3(\u548c TaskRun \u91cc\u540c\u6837\u59d4\u6258\u7ed9 [WebStack])
 * → \u6807\u7b7e\u9501\u4f4f\u3001\u540c\u4e00\u4e2a\u9875\u9762\u5230\u4e3b\u5c4f → \u7528\u6237\u70b9\u300c\u5904\u7406\u597d\u4e86\u300d→ \u4ea4\u8fd8\u72b6\u6001\u673a → \u6807\u7b7e\u653e\u56de\u3001\u89e3\u9501\u3001\u8ba1\u6570\u4e0e\u767b\u5f55\u6807\u8bb0\u4ea4\u7ed9 Agent\u3002
 */
@RunWith(AndroidJUnit4::class)
class WebStackTakeoverTest {
    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()

    private val instr = InstrumentationRegistry.getInstrumentation()
    private val ctx = instr.targetContext
    private lateinit var stack: WebStack
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val results: MutableList<HandBack> = Collections.synchronizedList(mutableListOf())
    private lateinit var takeover: Takeover

    @Before
    fun setUp() {
        val bounds = ctx.getSystemService(WindowManager::class.java).currentWindowMetrics.bounds
        instr.runOnMainSync {
            val loader = WebViewAssetLoader.Builder()
                .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(instr.context)).build()
            stack = WebStack.create(ctx, "run-1", bounds.width(), bounds.height(), ctx.resources.displayMetrics.densityDpi, listOf(loader))
        }
        // \u548c TaskRun \u7684\u63a5\u7ba1\u7aef\u53e3\u4e00\u6837:\u7f51\u9875\u90e8\u5206\u4ea4\u7ed9 WebStack,\u6309\u94ae\u52a8\u4f5c\u4ea4\u56de\u72b6\u6001\u673a
        val port = object : TakeoverPort {
            override suspend fun agentTopTask() = -1
            override suspend fun targetTask() = -1
            override fun targetPackage(): String? = null
            override suspend fun packageOf(taskId: Int): String? = null
            override suspend fun displayOf(taskId: Int) = -1
            override suspend fun moveToMain(taskId: Int) = false
            override suspend fun moveBack(taskId: Int) = false
            override suspend fun restoreTarget() = false
            override fun setSound(packageName: String, on: Boolean) {}
            override fun watchInput(packageName: String) {}
            override suspend fun handoverActivity(): HandoverActivity? = null
            override fun stopWatching() {}
            override suspend fun resume(result: HandBack) { results += result }
            override fun cancel() {}
            override suspend fun showWeb(reason: String, key: Int): Boolean? = withContext(Dispatchers.Main) {
                stack.showForTakeover(reason, "\u8bf7\u767b\u5f55\u793a\u4f8b\u5546\u57ce\n\u91d1\u989d:9.90", key, actions = { a ->
                    scope.launch {
                        when (a) {
                            WebHandover.Action.HandBack, WebHandover.Action.Done -> takeover.handBack(key)
                            WebHandover.Action.FinishedMyself -> takeover.finishedMyself(key)
                            WebHandover.Action.Cancel -> takeover.cancel()
                            WebHandover.Action.PutAside -> takeover.putAside(key)
                        }
                    }
                }) { takeover.waitKey }
            }
            override suspend fun returnWeb(loggedIn: Boolean): HandoverActivity? = withContext(Dispatchers.Main) { stack.returnFromTakeover(loggedIn) }
        }
        takeover = Takeover(port, scope)
    }

    @After
    fun tearDown() {
        scope.cancel()
        instr.runOnMainSync { stack.close() }
    }

    private suspend fun js(tab: WebTab, script: String): String = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { c -> tab.view.evaluateJavascript(script) { c.resume(it) } }
    }

    private fun displayOf(tab: WebTab): Int? {
        var id: Int? = null
        instr.runOnMainSync { id = tab.view.display?.displayId }
        return id
    }

    private fun click(tab: WebTab, label: String) {
        var target: Button? = null
        instr.runOnMainSync {
            fun walk(v: View) {
                if (v is Button && v.text == label) target = v
                if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
            }
            walk(tab.view.rootView)
        }
        assertNotNull("no button $label", target)
        instr.runOnMainSync { target!!.performClick() }
    }

    @Test
    fun realTakeoverPathLocksMovesAndReturnsTheSamePage() = runBlocking<Unit> {
        val s = stack.screen
        s.navigate("https://appassets.androidplatform.net/assets/web-fixtures/inputs.html", newTab = false)
        val snap = s.snapshot()
        val plain = snap.elements.first { it.resourceId == "#plain" }
        assertTrue(s.typeText(plain.ref, snap.snapshotId, "\u586b\u4e86\u4e00\u534a") is ActionResult.Ok)
        val tab = withContext(Dispatchers.Main) { stack.pool.current("run-1") }!!

        takeover.onState(TaskState.WaitingTakeover("login", "\u8bf7\u767b\u5f55\u793a\u4f8b\u5546\u57ce"))
        assertTrue(takeover.handOver())
        assertNotNull(DeviceSupport.pollUntil(5_000) { displayOf(tab)?.takeIf { it == Display.DEFAULT_DISPLAY } })
        assertTrue(withContext(Dispatchers.Main) { stack.pool.isLocked(tab.id) })
        // \u7528\u6237\u624b\u4e0a\u7684\u9875\u9762 Agent \u52a8\u4e0d\u4e86
        assertEquals(ActionResult.Failed("handed_over"), s.tapXY(10, 10))
        assertEquals("\u8bf7\u767b\u5f55\u793a\u4f8b\u5546\u57ce\n\u91d1\u989d:9.90", WebHandover.session.value?.message)
        assertEquals("\"\u586b\u4e86\u4e00\u534a\"", js(tab, "document.getElementById('plain').value"))

        DeviceSupport.pollUntil(3_000) { WebHandover.session.value?.url }
        click(tab, "\u5904\u7406\u597d\u4e86")
        assertNotNull(DeviceSupport.pollUntil(5_000) { results.firstOrNull() })
        assertNotNull(DeviceSupport.pollUntil(5_000) { displayOf(tab)?.takeIf { it == stack.host.displayId } })
        assertEquals(HandBackOutcome.complete, results.single().outcome)
        assertEquals("inputs", results.single().stoppedAt)
        assertFalse(withContext(Dispatchers.Main) { stack.pool.isLocked(tab.id) })
        assertEquals("\"\u586b\u4e86\u4e00\u534a\"", js(tab, "document.getElementById('plain').value"))
        assertTrue(WebSites.registry(ctx).list().any { it.host == "appassets.androidplatform.net" && it.loggedInByUser })
        assertEquals(Takeover.Stage.None, takeover.stage.value)
    }

    @Test
    fun closingTheStackWhileHandedOverReturnsAndUnlocksFirst() = runBlocking<Unit> {
        stack.screen.navigate("https://appassets.androidplatform.net/assets/web-fixtures/host.html", newTab = false)
        takeover.onState(TaskState.WaitingTakeover("login", "\u8bf7\u767b\u5f55"))
        assertTrue(takeover.handOver())
        instr.runOnMainSync { stack.close() }
        instr.waitForIdleSync()
        assertEquals(null, WebHandover.session.value)
        assertTrue(stack.screen.tabs().isEmpty())
    }
}
