package com.orbit.assistant.cap.web

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import com.orbit.assistant.core.cap.web.WebUrlPolicy
import com.orbit.assistant.takeover.HandoverActivity
import com.orbit.assistant.task.TaskService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * \u7f51\u9875\u63a5\u7ba1:\u628a**\u540c\u4e00\u4e2a** WebView \u4ece\u540e\u53f0\u5bbf\u4e3b\u632a\u5230\u4e3b\u5c4f\u7684 [WebTakeoverPage] \u91cc\u7ed9\u7528\u6237\u64cd\u4f5c,\u7528\u5b8c\u653e\u56de\u3002
 * \u9875\u9762\u72b6\u6001(\u8868\u5355\u3001\u6eda\u52a8\u3001\u767b\u5f55\u6d41\u7a0b\u91cc\u7684\u4e00\u6b21\u6027\u4ee4\u724c)\u539f\u6837\u4fdd\u7559\u3002\u8fdb\u7a0b\u91cc\u540c\u4e00\u65f6\u95f4\u81f3\u591a\u4e00\u6b21\u63a5\u7ba1\u3002
 *
 * \u4e24\u79cd\u7528\u6cd5:
 * - \u4efb\u52a1\u63a5\u7ba1([show]):\u754c\u9762\u4e0a\u7684\u6309\u94ae\u7ecf [Session.onAction] \u4ea4\u7ed9\u4efb\u52a1\u670d\u52a1(\u5904\u7406\u597d\u4e86 / \u6211\u81ea\u5df1\u505a\u5b8c\u4e86 / \u53d6\u6d88\u4efb\u52a1 / \u8fd4\u56de\u952e\u5148\u653e\u7740);
 *   \u4ea4\u56de\u65f6\u7531\u63a5\u7ba1\u72b6\u6001\u673a\u8c03\u7528 [end],\u62ff\u5230\u63a5\u7ba1\u671f\u95f4\u7684\u64cd\u4f5c\u6b21\u6570\u4e0e\u9875\u9762\u6807\u9898,\u89c6\u56fe\u653e\u56de [Session.home]\u3002
 * - \u8bbe\u7f6e\u9875\u767b\u5f55([showLogin]):\u65b0\u5f00\u4e00\u4e2a\u770b\u5f97\u89c1\u7684\u6807\u7b7e,\u53ea\u6709\u300c\u5b8c\u6210\u300d;\u5b8c\u6210\u65f6\u770b\u4e00\u773c\u9875\u9762,\u6ca1\u770b\u51fa\u4ecd\u672a\u767b\u5f55\u5c31\u628a\u8be5\u7f51\u7ad9\u8bb0\u4e3a\u5df2\u767b\u5f55\u3002
 * \u4efb\u52a1\u63a5\u7ba1\u4ea4\u56de\u65f6\u8981\u9875\u9762\u4e0a\u770b\u5f97\u51fa\u5df2\u767b\u5f55([LoginProbe])\u624d\u8bb0,\u770b\u4e0d\u51fa\u4e0d\u8bb0(\u7528\u6237\u5904\u7406\u7684\u53ef\u80fd\u53ea\u662f\u9a8c\u8bc1\u7801)\u3002
 */
object WebHandover {
    enum class Action { HandBack, FinishedMyself, Cancel, PutAside, Done }

    /**
     * \u4e00\u6b21\u63a5\u7ba1\u3002[home] \u4e3a null \u65f6\u6ca1\u6709\u540e\u53f0\u5bbf\u4e3b(\u8bbe\u7f6e\u9875\u767b\u5f55),\u7ed3\u675f\u65f6\u9500\u6bc1\u6807\u7b7e\u3002[reason] \u4e3a null \u662f\u8bbe\u7f6e\u9875\u767b\u5f55\u6a21\u5f0f\u3002
     * [message] \u662f\u7ed9\u7528\u6237\u770b\u7684\u4e00\u53e5\u8bf4\u660e(\u542b\u4ed8\u6b3e\u4fe1\u606f\u65f6\u4e00\u5e76\u5e26\u4e0a)\u3002
     */
    class Session internal constructor(
        val tab: WebTab,
        val home: WebHost?,
        val reason: String?,
        val message: String?,
        val waitKey: Int,
        val onAction: (Action) -> Unit,
    ) {
        /** \u7528\u6237\u5728\u63a5\u7ba1\u754c\u9762\u91cc\u5bf9\u9875\u9762\u7684\u89e6\u6478\u4e0e\u6309\u952e\u6b21\u6570\u3002 */
        @Volatile var inputs: Int = 0
            internal set

        /** \u63a5\u7ba1\u754c\u9762\u5728\u4e3b\u7ebf\u7a0b\u4e0a\u968f\u65f6\u8bb0\u4e0b\u7684\u9875\u9762\u5730\u5740\u4e0e\u6807\u9898:\u7ed3\u675f\u65f6\u53ef\u80fd\u5728\u522b\u7684\u7ebf\u7a0b\u4e0a,\u8bfb\u4e0d\u4e86 WebView\u3002 */
        @Volatile var url: String? = null
            internal set
        @Volatile var title: String? = null
            internal set
        val loginMode: Boolean get() = reason == null
    }

    private val main = Handler(Looper.getMainLooper())
    /** \u8bbe\u7f6e\u9875\u767b\u5f55\u70b9\u300c\u5b8c\u6210\u300d\u540e\u7b49\u9875\u9762\u56de\u8bdd\u7684\u4e0a\u9650\u3002 */
    private const val CONFIRM_WAIT_MS = 1_500L

    /** \u8bbe\u7f6e\u9875\u7684\u7f51\u7ad9\u767b\u5f55\u6b63\u5f00\u7740:\u4efb\u52a1\u7684\u7f51\u9875\u63a5\u7ba1\u8981\u7b49\u5b83\u5173\u6389\u3002 */
    val loginOpen: Boolean get() = _session.value?.loginMode == true
    private val _session = MutableStateFlow<Session?>(null)
    val session: StateFlow<Session?> = _session.asStateFlow()

    /**
     * \u4efb\u52a1\u63a5\u7ba1:\u6253\u5f00\u63a5\u7ba1\u754c\u9762,\u6807\u7b7e\u632a\u8fc7\u53bb\u3002\u5df2\u6709\u4e00\u6b21\u63a5\u7ba1\u5728\u8fdb\u884c\u3001\u6807\u7b7e\u4e0d\u5c5e\u4e8e [taskId] \u6216\u5df2\u4e0d\u80fd\u7528\u65f6\u8fd4\u56de false\u3002
     * [currentKey] \u7ed9\u51fa\u4efb\u52a1\u6b64\u523b\u7684\u7b49\u5f85\u7f16\u53f7:\u6309\u94ae\u6309\u4e0b\u65f6\u5b83\u5df2\u7ecf\u53d8\u4e86(\u8fd9\u6b21\u7b49\u5f85\u5df2\u8fc7\u53bb)\u5c31\u4e0d\u52a8\u4f5c\u3002
     */
    fun show(
        context: Context, tab: WebTab, home: WebHost, reason: String, message: String?, waitKey: Int, taskId: String,
        onAction: (Action) -> Unit = taskActions(context.applicationContext, waitKey, null),
        currentKey: (() -> Int?)? = null,
    ): Boolean {
        if (_session.value != null || tab.crashed || tab.destroyed || home.closed || tab.ownerTaskId != taskId) return false
        val guarded: (Action) -> Unit = { a ->
            val now = currentKey?.invoke()
            // \u300c\u53d6\u6d88\u4efb\u52a1\u300d\u4e0d\u8bba\u54ea\u4e00\u6b21\u7b49\u5f85\u90fd\u4f5c\u6570
            if (a != Action.Cancel && currentKey != null && now != waitKey) android.util.Log.i("OrbitWebHandover", "ignored $a for a past wait ($waitKey, now $now)")
            else onAction(a)
        }
        _session.value = Session(tab, home, reason, message, waitKey, guarded)
        context.startActivity(WebTakeoverPage.intent(context))
        return true
    }

    /** \u8bbe\u7f6e\u9875\u300c\u6253\u5f00\u767b\u5f55\u300d:\u5728\u4e3b\u5c4f\u6253\u5f00\u4e00\u4e2a\u770b\u5f97\u89c1\u7684\u6807\u7b7e,\u7528\u6237\u81ea\u5df1\u767b\u5f55,\u70b9\u300c\u5b8c\u6210\u300d\u7ed3\u675f\u3002\u4e3b\u7ebf\u7a0b\u8c03\u7528\u3002 */
    fun showLogin(context: Context, host: String, onDone: (String) -> Unit = { WebSites.registry(context).markLoggedIn(it) }): Boolean {
        if (_session.value != null) return false
        val url = "https://${host.trim().removePrefix("https://").removePrefix("http://").trimEnd('/')}/"
        if (WebUrlPolicy.checkNavigable(url) != null) return false
        val tab = WebTab(context.applicationContext, "login", "settings")
        tab.view.loadUrl(url)
        _session.value = Session(tab, null, null, null, -1) { action ->
            if (action != Action.Done) {
                end()
                return@Session
            }
            // \u6309\u94ae\u5728\u4e3b\u7ebf\u7a0b\u4e0a\u6309\u4e0b:\u7528\u6237\u8bf4\u5b8c\u6210\u4e86,\u9875\u9762\u4e0a\u6ca1\u770b\u51fa\u4ecd\u672a\u767b\u5f55\u5c31\u8bb0\u4e0b;\u8bfb\u5b8c\u518d\u5173\u6807\u7b7e
            val fallback = (tab.view.url ?: _session.value?.url)?.let(WebUrlPolicy::host)
            val decided = java.util.concurrent.atomic.AtomicBoolean(false)
            fun finish(host: String?, state: LoginState) {
                if (!decided.compareAndSet(false, true)) return
                if (host != null && state != LoginState.SignedOut) onDone(host)
                end()
            }
            LoginProbe.probe(tab) { host, state -> finish(host, state) }
            main.postDelayed({ finish(fallback, LoginState.Unknown) }, CONFIRM_WAIT_MS)
        }
        context.startActivity(WebTakeoverPage.intent(context))
        return true
    }

    /**
     * \u7ed3\u675f\u8fd9\u6b21\u63a5\u7ba1:\u754c\u9762\u5173\u6389,\u89c6\u56fe\u653e\u56de\u540e\u53f0\u5bbf\u4e3b(\u8bbe\u7f6e\u9875\u767b\u5f55\u5219\u9500\u6bc1\u6807\u7b7e)\u3002\u8fd4\u56de\u63a5\u7ba1\u671f\u95f4\u7684\u64cd\u4f5c\u6b21\u6570\u548c\u9875\u9762\u6807\u9898;
     * \u6ca1\u6709\u63a5\u7ba1\u5728\u8fdb\u884c\u65f6\u4e3a null\u3002[loggedIn](\u7528\u6237\u4ea4\u56de\u4e86)\u65f6\u89c6\u56fe\u653e\u56de\u540e\u770b\u4e00\u773c\u9875\u9762,\u770b\u5f97\u51fa\u5df2\u767b\u5f55\u624d\u5728 [registry] \u91cc\u8bb0\u4e0a\u3002\u4efb\u610f\u7ebf\u7a0b\u53ef\u8c03\u3002
     */
    fun end(loggedIn: Boolean = false, registry: SiteRegistry? = null, tab: WebTab? = null): HandoverActivity? {
        val s = _session.value ?: return null
        // [tab] \u7ed9\u4e86\u5c31\u53ea\u7ed3\u675f\u8fd9\u4e2a\u6807\u7b7e\u7684\u63a5\u7ba1(\u5e76\u884c\u65f6\u522b\u7684\u4efb\u52a1\u7684\u4e0d\u52a8);\u540c\u4e00\u6b21\u53ea\u7ed3\u675f\u4e00\u56de
        if (tab != null && s.tab !== tab) return null
        if (!_session.compareAndSet(s, null)) return null
        main.post {
            restore(s)
            if (loggedIn && registry != null) LoginProbe.probe(s.tab) { host, state ->
                if (state == LoginState.SignedIn) registry.markLoggedIn(host)
                else android.util.Log.i("OrbitWebHandover", "takeover on $host handed back; sign-in not confirmed ($state), not recorded")
            }
        }
        return HandoverActivity(s.inputs, s.title?.takeIf { it.isNotBlank() }, s.url?.takeIf { it.isNotBlank() })
    }

    /** \u89c6\u56fe\u653e\u56de\u540e\u53f0\u5bbf\u4e3b;\u6ca1\u6709\u5bbf\u4e3b(\u8bbe\u7f6e\u9875\u767b\u5f55)\u5c31\u9500\u6bc1\u3002 */
    internal fun restore(s: Session) {
        if (s.tab.destroyed) return
        val home = s.home
        if (home == null) {
            s.tab.destroy()
            return
        }
        // \u6807\u7b7e\u5d29\u6e83\u4e86\u6216\u5bbf\u4e3b\u5df2\u5173(\u4efb\u52a1\u5df2\u7ed3\u675f):\u4e0d\u5f80\u56de\u6302,\u7559\u7ed9\u6807\u7b7e\u6c60\u53bb\u6536\u62fe
        if (s.tab.crashed || home.closed) {
            (s.tab.view.parent as? android.view.ViewGroup)?.removeView(s.tab.view)
            return
        }
        home.attach(s.tab)
    }

    /** \u4efb\u52a1\u63a5\u7ba1\u7684\u6309\u94ae → \u4efb\u52a1\u670d\u52a1\u7684\u52a8\u4f5c,\u5e26\u7740\u8fd9\u6b21\u7b49\u5f85\u7684\u7f16\u53f7\u548c\u4efb\u52a1\u7f16\u53f7(\u591a\u4e2a\u4efb\u52a1\u540c\u65f6\u8dd1\u65f6\u53ea\u4f5c\u7528\u4e8e\u8fd9\u4e00\u4e2a)\u3002 */
    fun taskActions(context: Context, waitKey: Int, runKey: String?): (Action) -> Unit = { action ->
        when (action) {
            Action.HandBack, Action.Done -> TaskService.handBack(context, waitKey, runKey)
            Action.FinishedMyself -> TaskService.finishedMyself(context, waitKey, runKey)
            Action.Cancel -> TaskService.cancel(context, runKey)
            Action.PutAside -> TaskService.putAside(context, waitKey, runKey)
        }
    }
}
