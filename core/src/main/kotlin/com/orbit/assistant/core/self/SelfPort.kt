package com.orbit.assistant.core.self

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * \u6a21\u578b\u770b\u548c\u64cd\u4f5c Orbit \u81ea\u5df1\u7684\u552f\u4e00\u5165\u53e3(App \u5b9e\u73b0,\u6838\u5fc3\u53ea\u8ba4\u8fd9\u4e9b\u6570\u636e)\u3002
 *
 * \u624b\u673a\u90a3\u4e00\u5957\u5de5\u5177\u4e0d\u80fd\u78b0 Orbit \u81ea\u5df1\u7684\u5305(\u89c1 [com.orbit.assistant.core.action.ConfirmDecision] \u7684 ownApp):
 * \u4e0d\u81ea\u5df1\u7ed9\u81ea\u5df1\u70b9\u540c\u610f\u3001\u4e0d\u81ea\u5df1\u6539\u8bbe\u7f6e\u3002\u8fd9\u4e2a\u7aef\u53e3\u662f\u6b63\u95e8,\u53ea\u505a\u51e0\u4ef6\u660e\u786e\u7684\u4e8b:
 * \u8bfb\u81ea\u8eab\u72b6\u6001\u3001\u6253\u5f00\u81ea\u5df1\u7684\u9875\u9762/\u6587\u4ef6\u3001\u53d1\u901a\u77e5\u3001\u5199\u526a\u8d34\u677f\u3002\u6bcf\u4ef6\u90fd\u5728\u7528\u6237\u5f00\u5173\u548c\u5f53\u6b21\u540c\u610f\u4e4b\u4e0b\u3002
 */
interface SelfPort {
    /** \u6b64\u523b\u7684\u81ea\u8eab\u72b6\u6001\u3002\u53ea\u542b\u7ec4\u4ef6\u4e0e\u8ba1\u6570,\u4e0d\u542b Key/Token/\u5176\u4ed6\u5bf9\u8bdd\u5185\u5bb9/\u6d4f\u89c8\u5386\u53f2\u3002 */
    suspend fun status(): SelfStatus

    /** \u6253\u5f00 Orbit \u81ea\u5df1\u7684\u4e00\u9875\u3002\u524d\u53f0\u8fdb\u5bfc\u822a\u6808,\u540e\u53f0\u53d1\u901a\u77e5\u3002 */
    suspend fun openScreen(screen: SelfScreen, note: String? = null): SelfResult

    /** \u7528 App \u5185\u67e5\u770b\u5668\u6253\u5f00\u672c\u4efb\u52a1\u5de5\u4f5c\u533a\u91cc\u7684\u6587\u4ef6([path] \u5f62\u5982 /workspace/…)\u3002 */
    suspend fun openFile(path: String, name: String? = null): SelfResult

    /** \u7ed9\u7528\u6237\u53d1\u4e00\u6761\u901a\u77e5;[screen] \u4e0d\u4e3a null \u65f6\u5e26\u4e00\u4e2a\u300c\u67e5\u770b\u300d\u52a8\u4f5c\u3002 */
    suspend fun notify(title: String, body: String, screen: SelfScreen? = null): SelfResult

    /** \u628a\u6587\u5b57\u5199\u8fdb\u526a\u8d34\u677f;\u53ea\u5199\u4e0d\u8bfb\u3002 */
    suspend fun copy(text: String): Boolean

    // ---- \u7528\u6237\u6d4f\u89c8\u5668(B \u9636\u6bb5) ----

    /** \u7528\u6237\u6d4f\u89c8\u5668\u6b64\u523b\u7684\u6837\u5b50;\u53ea\u8bfb\u3002 */
    suspend fun browserState(): SelfBrowserState = SelfBrowserState()

    /** \u5728\u7528\u6237\u770b\u5f97\u89c1\u7684\u6d4f\u89c8\u5668\u91cc\u6253\u5f00\u4e00\u9875;[show] \u4e3a false \u65f6\u53ea\u653e\u8fdb\u540e\u53f0\u6807\u7b7e(\u9700\u8981\u591a\u6807\u7b7e)\u3002 */
    suspend fun openInBrowser(url: String, show: Boolean, reason: String?): SelfResult =
        SelfResult(ok = false, reason = "not_supported")

    /** \u7528\u6d4f\u89c8\u5668\u9ed8\u8ba4\u641c\u7d22\u5f15\u64ce\u641c\u7d22\u5e76\u6253\u5f00\u7ed3\u679c\u9875\u3002 */
    suspend fun searchInBrowser(query: String, show: Boolean): SelfResult =
        SelfResult(ok = false, reason = "not_supported")

    /** \u7ad9\u70b9\u767b\u8bb0\u8868:\u767b\u5f55\u72b6\u6001\u4e0e\u6700\u8fd1\u7684\u9a8c\u8bc1\u7801/\u98ce\u63a7\u8bb0\u5f55\u3002 */
    suspend fun sites(): List<SelfSite> = emptyList()

    /** \u6253\u5f00\u300c\u7ed9 Orbit \u767b\u5f55\u300d\u9875,\u8ba9\u7528\u6237\u81ea\u5df1\u767b\u5f55 [host]\u3002 */
    suspend fun loginSite(host: String): SelfResult = SelfResult(ok = false, reason = "not_supported")

    /** \u7528\u6237\u8bf4\u767b\u5f55\u597d\u4e86:\u6838\u5bf9\u4e00\u6b21\u5e76\u8bb0\u4e0b\u767b\u5f55\u72b6\u6001\u3002 */
    suspend fun confirmLogin(): SelfResult = SelfResult(ok = false, reason = "not_supported")

    /** \u5e38\u7528\u7f51\u7ad9:list / add / remove;[host] \u5728 add/remove \u65f6\u5fc5\u586b\u3002\u8fd4\u56de\u6539\u52a8\u540e\u7684\u5217\u8868\u3002 */
    suspend fun favorites(op: String, host: String?): List<SelfFavorite> = emptyList()

    /** \u6253\u5f00\u94fe\u63a5\u7684\u540c\u610f\u6587\u6848(\u7528 App \u5f53\u524d\u8bed\u8a00);[query] \u4e0d\u4e3a null \u65f6\u662f\u641c\u7d22\u3002 */
    fun browserConsent(url: String, query: String?, replaces: Boolean): SelfConsent = SelfConsent("", "", "")

    /** \u4ee3\u767b\u5f55\u7684\u540c\u610f\u6587\u6848\u3002 */
    fun loginConsent(host: String, replaces: Boolean): SelfConsent = SelfConsent("", "", "")
}

/** \u7528\u6237\u6d4f\u89c8\u5668\u6b64\u523b\u7684\u6837\u5b50;\u4e0d\u542b\u5386\u53f2\u3002 */
data class SelfBrowserState(
    val pageOpen: Boolean = false,
    val host: String? = null,
    val title: String? = null,
    val url: String? = null,
    /** \u8fd9\u4e00\u9875\u6b63\u501f\u7ed9\u4efb\u52a1(\u672c\u4efb\u52a1\u6216\u522b\u7684\u4efb\u52a1),\u4e0d\u80fd\u786c\u62a2\u3002 */
    val loaned: Boolean = false,
    /** \u662f\u5426\u652f\u6301\u591a\u6807\u7b7e(\u5355\u6807\u7b7e\u65f6 show=false \u4e0d\u884c)\u3002 */
    val multiTab: Boolean = false,
)

/** \u7ad9\u70b9\u767b\u8bb0\u8868\u7684\u4e00\u9879\u3002 */
data class SelfSite(val host: String, val loggedIn: Boolean, val challenged: Boolean = false)

/** \u5e38\u7528\u7f51\u7ad9\u7684\u4e00\u683c\u3002 */
data class SelfFavorite(val host: String, val loggedIn: Boolean)

/** \u4e00\u6b21\u540c\u610f\u7684\u6587\u6848\u4e0e\u4e24\u4e2a\u9009\u9879(\u5df2\u6309 App \u8bed\u8a00\u5199\u597d)\u3002 */
data class SelfConsent(val prompt: String, val allow: String, val deny: String)

/** Orbit \u81ea\u5df1\u7684\u9876\u5c42\u9875\u9762;\u53ea\u7ed9\u8fd9\u4e9b,\u4e0d\u7ed9\u6743\u9650/root/\u5f00\u53d1\u8005\u7b49\u9ad8\u7ea7\u5b50\u9875\u3002 */
enum class SelfScreen(val wire: String) {
    Chat("chat"),
    Settings("settings"),
    Memory("memory"),
    Plans("plans"),
    Browser("browser"),
    Models("models"),
    Usage("usage"),
    Screens("screens"),
    About("about"),
    ;

    companion object {
        fun of(wire: String?): SelfScreen? = entries.firstOrNull { it.wire == wire }
    }
}

/** \u4e00\u6b21\u81ea\u8eab\u64cd\u4f5c\u7684\u7ed3\u679c;\u539f\u56e0\u53ea\u5728\u5931\u8d25\u65f6\u51fa\u73b0,\u7ed9\u6a21\u578b\u770b\u3002 */
data class SelfResult(
    val ok: Boolean,
    val opened: Boolean = false,
    /** \u524d\u53f0\u5df2\u628a\u8bf7\u6c42\u4ea4\u7ed9\u754c\u9762(\u754c\u9762\u968f\u540e\u5904\u7406)\u3002 */
    val requested: Boolean = false,
    /** \u540e\u53f0\u5df2\u53d1\u901a\u77e5,\u7528\u6237\u70b9\u4e86\u624d\u8fdb\u3002 */
    val notified: Boolean = false,
    val foreground: Boolean = false,
    val reason: String? = null,
)

fun SelfResult.toJson(): JsonObject = buildJsonObject {
    put("ok", ok)
    if (opened) put("opened", true)
    if (requested) put("requested", true)
    if (notified) put("notified", true)
    put("foreground", foreground)
    reason?.let { put("reason", it) }
}

/**
 * \u81ea\u8eab\u72b6\u6001\u3002\u5b57\u6bb5\u90fd\u53ef\u7a7a:\u62ff\u4e0d\u5230\u7684\u4e0d\u5199,\u4e0d\u731c\u3002
 * \u540d\u79f0\u7c7b\u5b57\u6bb5(\u6a21\u578b\u540d\u3001MCP server \u540d\u3001\u7f51\u9875\u6807\u9898)\u6765\u81ea\u8bbe\u7f6e\u6216\u7f51\u7ad9,\u5f53\u6570\u636e\u770b,\u4e0d\u5f53\u6307\u4ee4\u3002
 */
data class SelfStatus(
    val appVersion: String = "",
    val appBuild: String = "",
    val beta: Boolean = false,
    val sdk: Int = 0,
    val selfOperate: Boolean = false,
    val selfConfigure: Boolean = false,
    val foreground: Boolean = false,
    val mainModel: String? = null,
    val accessibility: String = "",
    val builtinShell: String = "",
    val notificationsAllowed: Boolean = false,
    val batteryUnrestricted: Boolean? = null,
    val browserAvailable: Boolean = false,
    val webSearchConfigured: Boolean = false,
    /** \u7528\u6237\u6d4f\u89c8\u5668\u6b64\u523b\u7684\u7ad9\u70b9\u4e3b\u673a\u540d(\u53ea\u5728\u300c\u64cd\u4f5c\u81ea\u5df1\u300d\u6253\u5f00\u65f6\u7ed9)\u3002 */
    val userPageHost: String? = null,
    val userPageTitle: String? = null,
    val keptPages: Int = 0,
    /** \u672c\u5bf9\u8bdd\u6b63\u5728\u8dd1\u7684\u4efb\u52a1\u72b6\u6001;\u6ca1\u6709\u4e3a null\u3002 */
    val taskState: String? = null,
    val taskStep: Int? = null,
    /** \u5176\u4ed6\u5bf9\u8bdd\u6b63\u5728\u8dd1\u7684\u4efb\u52a1\u6570;\u53ea\u7ed9\u8ba1\u6570,\u4e0d\u7ed9\u5185\u5bb9\u3002 */
    val otherRuns: Int = 0,
    /** \u672c\u5bf9\u8bdd\u7684\u5b9a\u65f6\u4efb\u52a1\u6570\u3002 */
    val plans: Int = 0,
    /** \u6709\u65b0\u7248\u65f6\u7684\u7248\u672c\u53f7;\u6ca1\u6709\u4e3a null\u3002 */
    val updateVersion: String? = null,
    val sandbox: String = "",
    val mcpInbound: Boolean = false,
    /** \u5916\u90e8 MCP server \u7684\u540d\u5b57;\u4e0d\u5199\u5730\u5740\u3001Token\u3002 */
    val mcpServers: List<String> = emptyList(),
    val relayEnabled: Boolean = false,
)

fun SelfStatus.toJson(): JsonObject = buildJsonObject {
    putJsonObject("app") {
        put("version", appVersion)
        put("build", appBuild)
        put("beta", beta)
        put("sdk", sdk)
    }
    putJsonObject("self") {
        put("operate", selfOperate)
        put("configure", selfConfigure)
        put("foreground", foreground)
    }
    putJsonObject("model") {
        mainModel?.let { put("main", it) }
        put("configured", mainModel != null)
    }
    putJsonObject("phone") {
        put("accessibility", accessibility)
        put("builtinShell", builtinShell)
        put("notifications", notificationsAllowed)
        batteryUnrestricted?.let { put("batteryUnrestricted", it) }
    }
    putJsonObject("web") {
        put("browser", browserAvailable)
        put("webSearch", webSearchConfigured)
        userPageHost?.let {
            putJsonObject("userPage") {
                put("host", it)
                put("title", userPageTitle.orEmpty())
            }
        }
        put("keptPages", keptPages)
    }
    putJsonObject("sandbox") { put("status", sandbox) }
    putJsonObject("mcp") {
        put("inbound", mcpInbound)
        putJsonArray("servers") { mcpServers.forEach { add(JsonPrimitive(it)) } }
    }
    putJsonObject("relay") { put("enabled", relayEnabled) }
    putJsonObject("tasks") {
        taskState?.let { put("thisConversation", it) }
        taskStep?.let { put("step", it) }
        put("otherConversations", otherRuns)
    }
    putJsonObject("plans") { put("thisConversation", plans) }
    updateVersion?.let { putJsonObject("update") { put("available", it) } }
}
