package com.orbit.assistant.cap.web

import android.util.Log
import com.orbit.assistant.core.cap.web.WebUrlPolicy
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import java.net.URI
import java.util.concurrent.Executors

/** \u9875\u9762\u4e0a\u770b\u51fa\u7684\u767b\u5f55\u72b6\u6001\u3002 */
enum class LoginState { SignedIn, SignedOut, Unknown }

/**
 * \u5224\u65ad\u767b\u5f55\u72b6\u6001\u7528\u7684\u9875\u9762\u8ff9\u8c61,\u53ea\u53d6\u9875\u9762\u9876\u90e8\u8d26\u53f7\u533a(\u9875\u5934\u3001\u5bfc\u822a\u6761\u3001\u6a2a\u5e45,\u6216\u9875\u9762\u6700\u4e0a\u9762\u4e00\u622a)\u91cc\u770b\u5f97\u89c1\u7684\u4e1c\u897f:
 * [url] \u5f53\u524d\u5730\u5740;[passwordVisible] \u9875\u9762\u4e0a\u6709\u770b\u5f97\u89c1\u7684\u5bc6\u7801\u6846;[account] \u8d26\u53f7\u533a\u91cc\u770b\u5f97\u89c1\u7684\u94fe\u63a5\u3001\u6309\u94ae\u7684\u6587\u5b57;
 * [avatars] \u8d26\u53f7\u533a\u91cc\u770b\u5f97\u89c1\u7684\u5934\u50cf(\u8bc4\u8bba\u3001\u5217\u8868\u3001\u6587\u7ae0\u91cc\u7684\u4e0d\u7b97)\u3002
 */
data class LoginSignals(
    val url: String?,
    val passwordVisible: Boolean,
    val account: List<String>,
    val avatars: Int,
)

/**
 * \u901a\u7528\u7684\u767b\u5f55\u72b6\u6001\u5224\u65ad,\u4e0d\u8ba4\u5177\u4f53\u7f51\u7ad9:
 * - \u5df2\u767b\u5f55:\u8d26\u53f7\u533a\u91cc\u770b\u5f97\u89c1\u300c\u9000\u51fa\u767b\u5f55 / log out\u300d\u4e00\u7c7b\u7684\u94fe\u63a5(\u6574\u6761\u6587\u5b57\u5c31\u662f\u5b83\u3001\u6216\u4ee5\u5b83\u5f00\u5934),\u6216\u300c\u4e2a\u4eba\u4e2d\u5fc3 / my account\u300d\u4e00\u7c7b\u5165\u53e3,
 *   \u4e14\u6ca1\u6709\u770b\u5f97\u89c1\u7684\u767b\u5f55\u5165\u53e3;
 * - \u5df2\u9000\u51fa:\u770b\u5f97\u89c1\u5bc6\u7801\u6846,\u6216\u8d26\u53f7\u533a\u91cc\u770b\u5f97\u89c1\u300c\u767b\u5f55 / sign in\u300d\u5165\u53e3\u4e14\u6ca1\u6709\u8d26\u53f7\u5165\u53e3\u4e0e\u5934\u50cf;
 * - \u5934\u50cf\u53ea\u7528\u6765\u5426\u5b9a\u300c\u5df2\u9000\u51fa\u300d,\u81ea\u5df1\u4e0d\u80fd\u628a\u72b6\u6001\u5224\u6210\u5df2\u767b\u5f55;\u5730\u5740\u50cf\u767b\u5f55\u9875(\u5355\u70b9\u767b\u5f55\u3001\u901a\u884c\u8bc1\u8df3\u8f6c\u9014\u4e2d)\u65f6\u4e0d\u4e0b\u7ed3\u8bba\u3002
 * \u5176\u4f59\u662f [LoginState.Unknown]:\u767b\u8bb0\u8868\u4e0d\u52a8\u3002
 */
object LoginProbe {
    private val LOGIN_PATH = Regex("""(^|[/_.-])(log-?in|sign-?in|sign_in|logon|passport|sso|oauth|authorize|auth/login|account/login|user/login)([/_.?#-]|$)""", RegexOption.IGNORE_CASE)
    /** \u6574\u6761\u6587\u5b57\u5c31\u662f\u5b83\u624d\u7b97(\u592a\u5e38\u89c1,\u4ee5\u5b83\u5f00\u5934\u7684\u591a\u534a\u662f\u522b\u7684\u610f\u601d,\u5982\u300c\u9000\u51fa\u5168\u5c4f\u300d)\u3002 */
    private val LOGOUT_EXACT = setOf("\u9000\u51fa", "\u6ce8\u9500", "logout", "signout")
    /** \u6574\u6761\u6587\u5b57\u662f\u5b83\u3001\u6216\u4ee5\u5b83\u5f00\u5934(\u540e\u9762\u81f3\u591a\u518d\u8ddf [LOGOUT_SLACK] \u4e2a\u5b57)\u3002 */
    private val LOGOUT = listOf("\u9000\u51fa\u767b\u5f55", "\u9000\u51fa\u8d26\u53f7", "\u5b89\u5168\u9000\u51fa", "\u6ce8\u9500\u767b\u5f55", "log out", "sign out", "log off")
    /** \u5e26\u8fd9\u4e9b\u5b57\u7684\u4e0d\u662f\u9000\u51fa\u94fe\u63a5(\u6ce8\u9500\u8d26\u53f7\u7684\u8bf4\u660e\u3001\u5e2e\u52a9\u9875)\u3002 */
    private val NOT_LOGOUT = listOf("\u8bf4\u660e", "\u5e2e\u52a9", "\u987b\u77e5", "\u534f\u8bae", "\u8d26\u53f7\u6ce8\u9500", "\u6ce8\u9500\u8d26\u53f7", "\u6ce8\u9500\u8d26\u6237", "help", "how to", "delete account")
    private val SIGN_IN = listOf("\u767b\u5f55", "\u767b\u5165", "\u8bf7\u767b\u5f55", "\u7acb\u5373\u767b\u5f55", "\u767b\u5f55/\u6ce8\u518c", "\u6ce8\u518c/\u767b\u5f55", "\u767b\u5f55 / \u6ce8\u518c", "\u6ce8\u518c / \u767b\u5f55", "log in", "login", "sign in", "signin", "sign in / register", "sign up / log in")
    private val ACCOUNT = listOf("\u4e2a\u4eba\u4e2d\u5fc3", "\u6211\u7684\u8d26\u53f7", "\u6211\u7684\u8d26\u6237", "\u8d26\u53f7\u8bbe\u7f6e", "\u8d26\u6237\u8bbe\u7f6e", "my account", "your account", "account settings")
    /** \u300c\u9000\u51fa\u300d\u7c7b\u8bcd\u540e\u9762\u6700\u591a\u518d\u8ddf\u51e0\u4e2a\u5b57\u8fd8\u7b97(\u5982\u300c\u9000\u51fa\u767b\u5f55 >\u300d\u300cLog out of Example\u300d\u4e0d\u7b97,\u592a\u957f\u7684\u662f\u53e5\u5b50)\u3002 */
    private const val LOGOUT_SLACK = 4

    fun classify(s: LoginSignals): LoginState {
        val texts = s.account.map(::norm)
        val logout = texts.any(::isLogout)
        val account = texts.any { t -> ACCOUNT.any { t == it || t.startsWith(it) } }
        val signIn = texts.any { it in SIGN_IN }
        // \u767b\u5f55\u3001\u5355\u70b9\u767b\u5f55\u3001\u6388\u6743\u9875\u591a\u662f\u8df3\u8f6c\u9014\u4e2d:\u4e0d\u4e0b\u7ed3\u8bba,\u767b\u8bb0\u8868\u4e0d\u52a8
        if (loginUrl(s.url)) return LoginState.Unknown
        if (s.passwordVisible && !logout) return LoginState.SignedOut
        if ((logout || account) && !signIn && !s.passwordVisible) return LoginState.SignedIn
        if (signIn && !logout && !account && s.avatars == 0) return LoginState.SignedOut
        return LoginState.Unknown
    }

    private fun isLogout(t: String) =
        NOT_LOGOUT.none { t.contains(it) } &&
            (t in LOGOUT_EXACT || LOGOUT.any { w -> t == w || (t.startsWith(w) && t.length <= w.length + LOGOUT_SLACK) })

    /** \u5730\u5740\u662f\u767b\u5f55\u3001\u5355\u70b9\u767b\u5f55\u6216\u6388\u6743\u9875:\u6309\u8def\u5f84\u8ba4(\u67e5\u8be2\u4e32\u91cc\u63d0\u5230 login \u4e0d\u7b97)\u3002 */
    fun loginUrl(url: String?): Boolean {
        val path = url?.let { runCatching { URI(it.trim()).rawPath }.getOrNull() } ?: return false
        return LOGIN_PATH.containsMatchIn(path)
    }

    private fun norm(t: String) = t.trim().lowercase().replace(Regex("\\s+"), " ")

    /** \u89e3\u6790 [SCRIPT] \u7ecf evaluateJavascript \u56de\u6765\u7684\u7ed3\u679c(\u4e00\u4e2a JSON \u5b57\u7b26\u4e32\u5b57\u9762\u91cf);\u8bfb\u4e0d\u51fa\u4e3a null\u3002 */
    fun parse(raw: String?): LoginSignals? {
        val inner = runCatching { (Json.parseToJsonElement(raw ?: return null) as? JsonPrimitive)?.contentOrNull }.getOrNull() ?: return null
        val o = runCatching { Json.parseToJsonElement(inner) as? JsonObject }.getOrNull() ?: return null
        return LoginSignals(
            url = (o["url"] as? JsonPrimitive)?.contentOrNull,
            passwordVisible = (o["pw"] as? JsonPrimitive)?.booleanOrNull == true,
            account = (o["account"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content },
            avatars = (o["avatars"] as? JsonPrimitive)?.intOrNull ?: 0,
        )
    }

    /**
     * \u5728\u9875\u9762\u4e3b\u6846\u67b6\u91cc\u6536\u96c6\u8ff9\u8c61\u7684\u53ea\u8bfb\u811a\u672c:\u53ea\u8bfb DOM,\u4e0d\u6539\u9875\u9762\u3001\u4e0d\u53d1\u8bf7\u6c42\u3002\u6309\u6587\u6863\u987a\u5e8f\u81f3\u591a\u8d70 [SCAN_BUDGET] \u4e2a\u5143\u7d20;
     * \u8d26\u53f7\u533a\u662f\u9875\u5934 / \u5bfc\u822a / \u6a2a\u5e45\u91cc\u7684,\u6216\u9876\u8fb9\u5728\u9875\u9762\u6700\u4e0a\u9762 160 \u50cf\u7d20\u5185\u7684;\u8bc4\u8bba\u3001\u5217\u8868\u9879\u3001\u6587\u7ae0\u91cc\u7684\u5934\u50cf\u4e0d\u7b97\u3002
     */
    val SCRIPT = """(function(){try{
var out={url:location.href,pw:false,account:[],avatars:0},budget=$SCAN_BUDGET;
function vis(e){var r=e.getBoundingClientRect();if(r.width<2||r.height<2)return null;var c=getComputedStyle(e);return c.display!=='none'&&c.visibility!=='hidden'&&+c.opacity>0.05?r:null;}
function top(e,r){return r.top+scrollY<160||!!e.closest('header,nav,[role=banner],[role=navigation]');}
var w=document.createTreeWalker(document.body||document.documentElement,NodeFilter.SHOW_ELEMENT),e,n=0;
while((e=w.nextNode())&&n++<budget){var t=e.tagName,r;
if(t==='INPUT'){var y=(e.getAttribute('type')||'').toLowerCase();if(y==='password'&&!out.pw&&vis(e))out.pw=true;if(y!=='submit'&&y!=='button')continue;}
if(t==='A'||t==='BUTTON'||t==='INPUT'||e.getAttribute('role')==='button'||e.getAttribute('role')==='link'||e.getAttribute('role')==='menuitem'){
if(out.account.length>=60)continue;var s=String(e.innerText||e.value||e.getAttribute('aria-label')||e.getAttribute('title')||'').replace(/\s+/g,' ').trim();
if(s&&s.length<=24&&(r=vis(e))&&top(e,r))out.account.push(s);continue;}
if(t==='IMG'&&out.avatars<3){var k=(e.className&&typeof e.className==='string'?e.className:'')+' '+(e.getAttribute('alt')||'')+' '+(e.getAttribute('src')||'');
if(/avatar|\u5934\u50cf/i.test(k)&&(r=vis(e))&&top(e,r)&&!e.closest('article,li,[class*=comment],[class*=list],[class*=feed]'))out.avatars++;}}
return JSON.stringify(out);}catch(x){return null;}})()"""

    private const val SCAN_BUDGET = 4000
    private const val TAG = "OrbitLoginProbe"
    /** \u89e3\u6790\u3001\u5224\u65ad\u4e0e\u5199\u767b\u8bb0\u8868\u90fd\u653e\u5728\u5b83\u4e0a\u9762,\u4e0d\u5360\u4e3b\u7ebf\u7a0b\u3002 */
    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "orbit-login-probe").apply { isDaemon = true } }

    /**
     * \u4e3b\u7ebf\u7a0b\u8c03:\u5728 [tab] \u5f53\u524d\u9875\u9762\u4e0a\u770b\u4e00\u773c\u767b\u5f55\u72b6\u6001(\u811a\u672c\u5728\u9875\u9762\u91cc\u8dd1),\u89e3\u6790\u4e0e\u5224\u65ad\u5728\u540e\u53f0\u7ebf\u7a0b\u4e0a\u505a,\u56de\u8c03(\u7ad9\u70b9\u4e3b\u673a\u540d, \u72b6\u6001)\u4e5f\u5728\u540e\u53f0\u7ebf\u7a0b\u3002
     * \u6807\u7b7e\u5df2\u4e0d\u80fd\u7528\u3001\u8fd8\u5728\u52a0\u8f7d\u3001\u8bfb\u4e0d\u51fa\u3001\u8bfb\u7684\u65f6\u5019\u5df2\u6362\u5230\u522b\u7684\u7f51\u7ad9\u65f6\u4e0d\u56de\u8c03\u3002
     */
    fun probe(tab: WebTab, onResult: (String, LoginState) -> Unit) {
        if (tab.destroyed || tab.crashed || tab.loading) return
        val host = tab.view.url?.takeIf { it.startsWith("http") }?.let(WebUrlPolicy::host) ?: return
        tab.view.evaluateJavascript(SCRIPT) { raw ->
            worker.execute {
                val signals = parse(raw) ?: return@execute
                if (signals.url?.let(WebUrlPolicy::host) != host) return@execute
                val state = classify(signals)
                Log.i(TAG, "login probe $host: $state")
                onResult(host, state)
            }
        }
    }
}
