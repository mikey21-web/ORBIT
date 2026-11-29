package com.orbit.assistant.core.self

import com.orbit.assistant.core.prompt.Prompts
import com.orbit.assistant.core.action.ActionRisk
import com.orbit.assistant.core.action.Risk as ApprovalRisk
import com.orbit.assistant.core.tool.AgentTool
import com.orbit.assistant.core.tool.ArgError
import com.orbit.assistant.core.tool.Args
import com.orbit.assistant.core.tool.Concurrency
import com.orbit.assistant.core.tool.Risk
import com.orbit.assistant.core.tool.ToolContext
import com.orbit.assistant.core.tool.ToolDef
import com.orbit.assistant.core.tool.ToolExecution
import com.orbit.assistant.core.tool.Verb
import com.orbit.assistant.core.tool.argStr
import com.orbit.assistant.core.tool.bool
import com.orbit.assistant.core.tool.fail
import com.orbit.assistant.core.tool.ok
import com.orbit.assistant.core.tool.str
import com.orbit.assistant.core.workspace.SandboxPaths
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/**
 * \u81ea\u8eab\u5de5\u5177:\u8bfb\u81ea\u8eab\u72b6\u6001\u3001\u6253\u5f00\u81ea\u5df1\u7684\u9875\u9762/\u6587\u4ef6\u3001\u53d1\u901a\u77e5\u3001\u5199\u526a\u8d34\u677f\u3002
 *
 * \u8fd9\u4e9b\u5de5\u5177\u4e0d\u52a8\u5c4f\u5e55(offScreen),\u4e0d\u7ecf\u8fc7\u624b\u673a/\u7f51\u9875\u90a3\u5957\u5c4f\u5e55\u5173\u5361;\u5b83\u4eec\u7684\u6388\u6743\u662f\u7528\u6237\u8bbe\u7f6e\u91cc\u7684
 * \u300c\u5141\u8bb8 Orbit \u64cd\u4f5c\u81ea\u5df1\u7684\u754c\u9762\u300d,\u654f\u611f\u52a8\u4f5c\u8fd8\u8981\u5728 execute \u91cc\u7528 [com.orbit.assistant.core.tool.AskPort] \u5f53\u6b21\u95ee\u7528\u6237\u3002
 * \u624b\u673a\u5de5\u5177\u4ecd\u7136\u4e0d\u80fd\u78b0 Orbit \u81ea\u5df1\u7684\u5305(\u89c1 ConfirmDecision.ownApp),\u8fd9\u91cc\u4e0d\u662f\u7ed5\u8fc7\u5b83,\u800c\u662f\u53e6\u4e00\u6761\u6b63\u95e8\u3002
 */
internal interface SelfTool : AgentTool {
    override val offScreen: Boolean get() = true
    override fun available(ctx: ToolContext) = ctx.config.self != null
}

private fun port(ctx: ToolContext): SelfPort =
    ctx.config.self ?: error("self tools are only offered to UI tasks")

private fun operate(ctx: ToolContext): SelfPort =
    ctx.config.selfOperate ?: error("self tools are only offered when the user allows it")

/** \u53ea\u8bfb:\u81ea\u8eab\u72b6\u6001\u3002 */
internal object OrbitStatus : SelfTool {
    override val verb = Verb.SelfStatus
    override val label = "\u67e5\u770b\u81ea\u8eab\u72b6\u6001"
    override val risk = Risk.Read
    /** \u53ea\u8bfb\u3001\u4e0d\u78b0\u5c4f\u5e55;\u8d70\u53ea\u8bfb\u8c03\u7528\u90a3\u6761\u8def,\u4e0d\u7ecf\u8fc7\u5199\u64cd\u4f5c\u5165\u53e3\u3002 */
    override val offScreen = false
    override val concurrency = Concurrency.ParallelSafe
    override val def = ToolDef("orbit_status", Prompts.tool("orbit_status"))

    override suspend fun execute(a: Args, ctx: ToolContext): ToolExecution {
        val status = port(ctx).status()
        return ok { put("status", status.toJson()) }
    }
}

/** \u6253\u5f00 Orbit \u81ea\u5df1\u7684\u4e00\u9875;\u53ea\u6539\u7528\u6237\u773c\u524d\u7684\u9875\u9762,\u4e0d\u6539\u4efb\u4f55\u8bbe\u7f6e\u3002 */
internal object OrbitOpenScreen : SelfTool {
    override val verb = Verb.SelfOpenScreen
    override val label = "\u6253\u5f00 Orbit \u7684\u9875\u9762"
    override val risk = Risk.Write
    override val def = ToolDef(
        "orbit_open_screen",
        Prompts.tool("orbit_open_screen"),
        mapOf(
            "screen" to str("Which Orbit screen to open.", SelfScreen.entries.map { it.wire }),
            "note" to str("Optional short reason shown to the user, in the user's language."),
        ),
        listOf("screen"),
    )

    override fun available(ctx: ToolContext) = ctx.config.selfOperate != null

    override suspend fun execute(a: Args, ctx: ToolContext): ToolExecution {
        val wire = a.str("screen")!!
        val screen = SelfScreen.of(wire) ?: throw ArgError("screen", "must be one of ${SelfScreen.entries.joinToString("|") { it.wire }}")
        val note = a.str("note", max = 200)
        return ToolExecution(operate(ctx).openScreen(screen, note).toJson())
    }
}

/** \u7528 App \u5185\u67e5\u770b\u5668\u6253\u5f00\u5de5\u4f5c\u533a\u91cc\u7684\u6587\u4ef6\u3002 */
internal object OrbitOpenFile : SelfTool {
    override val verb = Verb.SelfOpenFile
    override val label = "\u6253\u5f00\u6587\u4ef6"
    override val risk = Risk.Write
    override val def = ToolDef(
        "orbit_open_file",
        Prompts.tool("orbit_open_file"),
        mapOf(
            "path" to str("Sandbox path of a file under /workspace, e.g. /workspace/out/report.pdf."),
            "name" to str("Optional display name; defaults to the file name."),
        ),
        listOf("path"),
    )

    override fun available(ctx: ToolContext) = ctx.config.selfOperate != null

    override suspend fun execute(a: Args, ctx: ToolContext): ToolExecution {
        val path = a.str("path", max = 1000)!!
        if (!path.startsWith(SandboxPaths.WORKSPACE + "/") || path.split('/').any { it == ".." }) {
            return fail("invalid_path", "path must be a file under ${SandboxPaths.WORKSPACE}/")
        }
        val name = a.str("name", max = 200)
        return ToolExecution(operate(ctx).openFile(path, name).toJson())
    }
}

/** \u7ed9\u7528\u6237\u53d1\u4e00\u6761\u901a\u77e5;\u6bcf\u4efb\u52a1\u6700\u591a 3 \u6761\u3002 */
internal object OrbitNotify : SelfTool {
    override val verb = Verb.SelfNotify
    override val label = "\u53d1\u901a\u77e5"
    override val risk = Risk.Write
    override val def = ToolDef(
        "orbit_notify",
        Prompts.tool("orbit_notify"),
        mapOf(
            "title" to str("Short notification title, in the user's language."),
            "body" to str("What happened, in one or two sentences, in the user's language."),
            "screen" to str("Optional Orbit screen to open from the notification.", SelfScreen.entries.map { it.wire }),
        ),
        listOf("title", "body"),
    )

    override fun available(ctx: ToolContext) = ctx.config.selfOperate != null

    override suspend fun execute(a: Args, ctx: ToolContext): ToolExecution {
        if (ctx.selfNotifies >= MAX_NOTIFY) return fail("rate_limited", "At most $MAX_NOTIFY notifications per task.")
        val title = a.str("title", max = 120)!!
        val body = a.str("body", max = 500)!!
        val screen = a.str("screen")?.let { wire ->
            SelfScreen.of(wire) ?: throw ArgError("screen", "must be one of ${SelfScreen.entries.joinToString("|") { it.wire }}")
        }
        val result = operate(ctx).notify(title, body, screen)
        if (result.notified) ctx.selfNotifies++
        return ToolExecution(result.toJson())
    }

    private const val MAX_NOTIFY = 3
}

/** \u5199\u526a\u8d34\u677f;\u4e0d\u8bfb\u3002 */
internal object OrbitCopy : SelfTool {
    override val verb = Verb.SelfCopy
    override val label = "\u590d\u5236\u6587\u5b57"
    override val risk = Risk.Write
    override val def = ToolDef(
        "orbit_copy",
        Prompts.tool("orbit_copy"),
        mapOf("text" to str("The text to put on the clipboard.")),
        listOf("text"),
    )

    override fun available(ctx: ToolContext) = ctx.config.selfOperate != null

    override suspend fun execute(a: Args, ctx: ToolContext): ToolExecution {
        val text = a.str("text", max = 4000)!!
        if (!operate(ctx).copy(text)) return fail("copy_failed", "The clipboard is not available.")
        return ok { put("copied", text.length) }
    }
}

/** \u5728\u7528\u6237\u770b\u5f97\u89c1\u7684\u6d4f\u89c8\u5668\u91cc\u6253\u5f00\u4e00\u9875;\u7528\u6237\u5f53\u6b21\u70b9\u5934\u624d\u5f00\u3002 */
internal object OrbitOpenInBrowser : SelfTool {
    override val verb = Verb.SelfOpenBrowser
    override val label = "\u5728\u6d4f\u89c8\u5668\u91cc\u6253\u5f00"
    override val risk = Risk.External
    override val approvalRisk = ApprovalRisk(ActionRisk.External)
    override val logged = true
    override val def = ToolDef(
        "orbit_open_in_browser",
        Prompts.tool("orbit_open_in_browser"),
        mapOf(
            "url" to str("http/https URL to open in the user's browser."),
            "show" to bool("Switch to the page now (default true). Background tabs need multi-tab support."),
        ),
        listOf("url"),
    )

    override fun available(ctx: ToolContext) = ctx.config.selfOperate != null

    override suspend fun execute(a: Args, ctx: ToolContext): ToolExecution {
        val url = a.str("url", max = SelfUrlPolicy.MAX_URL)!!.trim()
        SelfUrlPolicy.check(url)?.let { return fail("invalid_url", it) }
        val show = a.bool("show", true)
        val port = operate(ctx)
        val state = port.browserState()
        if (state.loaned) return fail("page_in_use", "That page is borrowed by a task right now; do not take it over.")
        if (!show && !state.multiTab) return fail("not_supported", "Background tabs need multi-tab; open the page in the browser instead.")
        if (ctx.selfBrowserOps >= MAX_BROWSER) return fail("rate_limited", "At most $MAX_BROWSER browser actions per task.")
        val ask = ctx.ask ?: return fail("needs_user", "No one can be asked to approve opening the page; nothing was opened.")
        val consent = port.browserConsent(url, null, state.pageOpen && !state.multiTab)
        ctx.selfBrowserOps++
        val answer = ask.awaitAnswer(consent.prompt, listOf(consent.allow, consent.deny))
        if (answer != consent.allow) return fail("declined", "The user did not approve opening the page.")
        return ToolExecution(port.openInBrowser(url, show, a.str("reason", max = 200)).toJson())
    }

    override fun logTarget(o: kotlinx.serialization.json.JsonObject, r: ToolExecution, ctx: ToolContext): String? =
        o.argStr("url")?.let(SelfUrlPolicy::host) ?: o.argStr("url")
}

/** \u7528\u6d4f\u89c8\u5668\u7684\u9ed8\u8ba4\u641c\u7d22\u5f15\u64ce\u641c\u7d22\u5e76\u6253\u5f00\u7ed3\u679c\u9875\u3002 */
internal object OrbitSearchInBrowser : SelfTool {
    override val verb = Verb.SelfSearch
    override val label = "\u5728\u6d4f\u89c8\u5668\u91cc\u641c\u7d22"
    override val risk = Risk.External
    override val approvalRisk = ApprovalRisk(ActionRisk.External)
    override val logged = true
    override val def = ToolDef(
        "orbit_search_in_browser",
        Prompts.tool("orbit_search_in_browser"),
        mapOf(
            "query" to str("What to search for, 1-200 characters."),
            "show" to bool("Switch to the results now (default true)."),
        ),
        listOf("query"),
    )

    override fun available(ctx: ToolContext) = ctx.config.selfOperate != null

    override suspend fun execute(a: Args, ctx: ToolContext): ToolExecution {
        val query = a.str("query", max = 200)!!.trim()
        if (query.isEmpty()) return fail("invalid_query", "query must not be blank")
        val show = a.bool("show", true)
        val port = operate(ctx)
        val state = port.browserState()
        if (state.loaned) return fail("page_in_use", "That page is borrowed by a task right now; do not take it over.")
        if (!show && !state.multiTab) return fail("not_supported", "Background tabs need multi-tab; open the results in the browser instead.")
        if (ctx.selfBrowserOps >= MAX_BROWSER) return fail("rate_limited", "At most $MAX_BROWSER browser actions per task.")
        val ask = ctx.ask ?: return fail("needs_user", "No one can be asked to approve the search; nothing was opened.")
        val consent = port.browserConsent("", query, state.pageOpen && !state.multiTab)
        ctx.selfBrowserOps++
        val answer = ask.awaitAnswer(consent.prompt, listOf(consent.allow, consent.deny))
        if (answer != consent.allow) return fail("declined", "The user did not approve the search.")
        return ToolExecution(port.searchInBrowser(query, show).toJson())
    }

    override fun logTarget(o: kotlinx.serialization.json.JsonObject, r: ToolExecution, ctx: ToolContext): String? = o.argStr("query")
}

/** \u7ad9\u70b9\u767b\u8bb0\u8868:\u54ea\u4e9b\u5df2\u767b\u5f55\u3001\u54ea\u4e9b\u6700\u8fd1\u88ab\u9a8c\u8bc1\u7801/\u98ce\u63a7\u62e6\u8fc7\u3002\u53ea\u8bfb\u3002 */
internal object OrbitSites : SelfTool {
    override val verb = Verb.SelfSites
    override val label = "\u67e5\u770b\u7f51\u7ad9\u767b\u5f55"
    override val risk = Risk.Read
    /** \u8d70\u53ea\u8bfb\u8c03\u7528\u90a3\u6761\u8def,\u4e0d\u78b0\u5c4f\u5e55\u3002 */
    override val offScreen = false
    override val concurrency = Concurrency.ParallelSafe
    override val def = ToolDef("orbit_sites", Prompts.tool("orbit_sites"))

    override fun available(ctx: ToolContext) = ctx.config.selfOperate != null

    override suspend fun execute(a: Args, ctx: ToolContext): ToolExecution {
        val sites = operate(ctx).sites()
        return ok {
            putJsonArray("sites") {
                sites.forEach { s ->
                    addJsonObject {
                        put("host", s.host)
                        put("loggedIn", s.loggedIn)
                        if (s.challenged) put("challenged", true)
                    }
                }
            }
        }
    }
}

/** \u7528\u6237\u6d4f\u89c8\u5668\u6b64\u523b\u7684\u9875\u9762;\u53ea\u8bfb\u3002 */
internal object OrbitUserPage : SelfTool {
    override val verb = Verb.SelfUserPage
    override val label = "\u67e5\u770b\u6b63\u5728\u770b\u7684\u7f51\u9875"
    override val risk = Risk.Read
    override val offScreen = false
    override val concurrency = Concurrency.ParallelSafe
    override val def = ToolDef("orbit_user_page", Prompts.tool("orbit_user_page"))

    override fun available(ctx: ToolContext) = ctx.config.selfOperate != null

    override suspend fun execute(a: Args, ctx: ToolContext): ToolExecution {
        val state = operate(ctx).browserState()
        return ok {
            put("pageOpen", state.pageOpen)
            state.host?.let { put("host", it) }
            state.title?.let { put("title", it) }
            state.url?.let { put("url", it) }
            put("loaned", state.loaned)
            put("multiTab", state.multiTab)
        }
    }
}

/** \u6253\u5f00\u300c\u7ed9 Orbit \u767b\u5f55\u300d\u9875,\u8ba9\u7528\u6237\u81ea\u5df1\u767b\u5f55\u3002 */
internal object OrbitLoginSite : SelfTool {
    override val verb = Verb.SelfLogin
    override val label = "\u8bf7\u4f60\u767b\u5f55\u7f51\u7ad9"
    override val risk = Risk.External
    override val approvalRisk = ApprovalRisk(ActionRisk.External)
    override val logged = true
    override val def = ToolDef(
        "orbit_login_site",
        Prompts.tool("orbit_login_site"),
        mapOf("host" to str("Site host to sign in to, e.g. example.com.")),
        listOf("host"),
    )

    override fun available(ctx: ToolContext) = ctx.config.selfOperate != null

    override suspend fun execute(a: Args, ctx: ToolContext): ToolExecution {
        val raw = a.str("host", max = 300)!!.trim()
        val host = SelfUrlPolicy.hostOf(raw) ?: return fail("invalid_host", "host must be a site host such as example.com")
        val port = operate(ctx)
        val state = port.browserState()
        if (state.loaned) return fail("page_in_use", "That page is borrowed by a task right now; do not take it over.")
        if (ctx.selfBrowserOps >= MAX_BROWSER) return fail("rate_limited", "At most $MAX_BROWSER browser actions per task.")
        val ask = ctx.ask ?: return fail("needs_user", "No one can be asked to approve the sign-in page; nothing was opened.")
        val consent = port.loginConsent(host, state.pageOpen)
        ctx.selfBrowserOps++
        val answer = ask.awaitAnswer(consent.prompt, listOf(consent.allow, consent.deny))
        if (answer != consent.allow) return fail("declined", "The user did not approve opening the sign-in page.")
        return ToolExecution(port.loginSite(host).toJson())
    }

    override fun logTarget(o: kotlinx.serialization.json.JsonObject, r: ToolExecution, ctx: ToolContext): String? = o.argStr("host")
}

/** \u7528\u6237\u8bf4\u767b\u5f55\u597d\u4e86:\u6838\u5bf9\u4e00\u6b21\u5e76\u8bb0\u4e0b\u767b\u5f55\u72b6\u6001\u3002 */
internal object OrbitConfirmLogin : SelfTool {
    override val verb = Verb.SelfConfirmLogin
    override val label = "\u6838\u5bf9\u767b\u5f55"
    override val risk = Risk.Write
    override val logged = true
    override val def = ToolDef("orbit_confirm_login", Prompts.tool("orbit_confirm_login"))

    override fun available(ctx: ToolContext) = ctx.config.selfOperate != null

    override suspend fun execute(a: Args, ctx: ToolContext): ToolExecution =
        ToolExecution(operate(ctx).confirmLogin().toJson())
}

/** \u5e38\u7528\u7f51\u7ad9:list / add / remove;\u6539\u52a8\u53ef\u9006,\u4e0d\u8981\u5f53\u6b21\u540c\u610f\u3002 */
internal object OrbitFavorites : SelfTool {
    override val verb = Verb.SelfFavorites
    override val label = "\u5e38\u7528\u7f51\u7ad9"
    override val risk = Risk.Write
    override val logged = true
    override val def = ToolDef(
        "orbit_favorites",
        Prompts.tool("orbit_favorites"),
        mapOf(
            "op" to str("list (default), add, or remove.", listOf("list", "add", "remove")),
            "host" to str("Site host for add/remove, e.g. example.com."),
        ),
    )

    override fun available(ctx: ToolContext) = ctx.config.selfOperate != null

    override suspend fun execute(a: Args, ctx: ToolContext): ToolExecution {
        val op = a.str("op") ?: "list"
        if (op !in setOf("list", "add", "remove")) throw ArgError("op", "must be list, add or remove")
        val host = if (op == "list") null else {
            val raw = a.str("host", max = 300) ?: return fail("missing_host", "host is required for add and remove.")
            SelfUrlPolicy.hostOf(raw) ?: return fail("invalid_host", "host must be a site host such as example.com")
        }
        val list = operate(ctx).favorites(op, host)
        return ok {
            putJsonArray("favorites") {
                list.forEach { f ->
                    addJsonObject {
                        put("host", f.host)
                        put("loggedIn", f.loggedIn)
                    }
                }
            }
        }
    }

    override fun logTarget(o: kotlinx.serialization.json.JsonObject, r: ToolExecution, ctx: ToolContext): String? =
        listOfNotNull(o.argStr("op"), o.argStr("host")).joinToString(" ").ifEmpty { null }
}

private const val MAX_BROWSER = 5

internal object SelfGroup {
    val tools: List<AgentTool> = listOf(
        OrbitStatus, OrbitOpenScreen, OrbitOpenFile, OrbitNotify, OrbitCopy,
        OrbitOpenInBrowser, OrbitSearchInBrowser, OrbitSites, OrbitUserPage, OrbitLoginSite, OrbitConfirmLogin, OrbitFavorites,
    )
}
