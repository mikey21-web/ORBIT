package com.orbit.assistant.core.model.chatgpt.check

import com.orbit.assistant.core.model.chatgpt.ChatGptAuth
import com.orbit.assistant.core.model.chatgpt.ChatGptSession
import com.orbit.assistant.core.model.chatgpt.ChatGptTokens
import com.orbit.assistant.core.model.chatgpt.SignInException
import com.orbit.assistant.core.model.chatgpt.SignInFailure
import com.orbit.assistant.core.model.chatgpt.signInWithChatGpt
import com.orbit.assistant.core.model.Author
import com.orbit.assistant.core.model.Capabilities
import com.orbit.assistant.core.model.ListedModel
import com.orbit.assistant.core.model.Message
import com.orbit.assistant.core.model.ModelCatalog
import com.orbit.assistant.core.model.ModelError
import com.orbit.assistant.core.model.ModelListResult
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.ResponsesModel
import com.orbit.assistant.core.model.Role
import com.orbit.assistant.core.model.ToolSpec
import com.orbit.assistant.core.model.Usage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import java.time.OffsetDateTime
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/**
 * \u684c\u9762\u4e0a\u628a\u300c\u7528 ChatGPT \u767b\u5f55\u300d\u6574\u6761\u8def\u8d70\u4e00\u904d:\u7528 App \u540c\u4e00\u5957\u767b\u5f55\u3001\u5217\u6a21\u578b\u548c Responses \u4ee3\u7801,\u5bf9\u7740 OpenAI \u7684\u771f\u5b9e\u670d\u52a1,
 * \u597d\u5728\u4e0a\u624b\u673a\u4e4b\u524d\u5148\u786e\u8ba4\u670d\u52a1\u7aef\u8fd9\u4e00\u4fa7\u6ca1\u95ee\u9898\u3002\u7528\u6cd5\u89c1 docs/dev/chatgpt-signin-check.md\u3002
 *
 * \u672c\u673a\u6807\u8bc6\u548c\u6ce8\u518c\u5230\u7684 client_id \u5b58\u5728 ~/.orbit-dev/chatgpt-check/(\u76ee\u5f55 0700),\u591a\u6b21\u8fd0\u884c\u6cbf\u7528,\u548c App \u4e00\u6837\u3002
 * \u4ee4\u724c\u3001\u6388\u6743\u7801\u3001ID \u4ee4\u724c\u4e00\u5f8b\u4e0d\u6253\u5370;\u9ed8\u8ba4\u53ea\u5728\u5185\u5b58\u91cc,`--keep` \u624d\u5199\u5230\u540c\u4e00\u76ee\u5f55\u7684 session.json(0600)\u3002
 *
 * \u53c2\u6570:`--timeout=<\u79d2>` \u7b49\u56de\u8c03\u591a\u4e45(\u9ed8\u8ba4 300);`--model=<slug>` \u6307\u5b9a\u6a21\u578b;`--keep` \u4fdd\u5b58\u767b\u5f55\u3002
 */
fun main(args: Array<String>) {
    val opts = args.associate { a -> a.removePrefix("--").let { it.substringBefore('=') to it.substringAfter('=', "") } }
    val timeoutSec = opts["timeout"]?.toLongOrNull()?.takeIf { it > 0 } ?: 300L
    val ok = runBlocking { Check(timeoutSec, opts["model"]?.takeIf { it.isNotBlank() }, "keep" in opts).run() }
    exitProcess(if (ok) 0 else 1)
}

private class Check(private val timeoutSec: Long, private val modelArg: String?, private val keep: Boolean) {
    private val dir = File(System.getProperty("user.home"), ".orbit-dev/chatgpt-check")
    private val hostFile = File(dir, "host.json")
    private val sessionFile = File(dir, "session.json")
    private val json = Json { ignoreUnknownKeys = true }
    private val http = OkHttpClient.Builder().readTimeout(120, TimeUnit.SECONDS).build()
    private val auth = ChatGptAuth(http)
    private val results = mutableListOf<Pair<String, Boolean>>()

    suspend fun run(): Boolean {
        println("== Orbit:\u7528 ChatGPT \u767b\u5f55 · \u684c\u9762\u68c0\u67e5 ==")
        println("\u5de5\u4f5c\u76ee\u5f55:${dir.absolutePath}(\u4ee4\u724c\u4e0d\u6253\u5370;${if (keep) "--keep:\u7ed3\u675f\u65f6\u4fdd\u5b58\u767b\u5f55" else "\u9ed8\u8ba4\u4e0d\u4fdd\u5b58\u4ee4\u724c"})")
        prepareDir()
        val (hostId, savedClient) = registration()
        println("\u672c\u673a\u6807\u8bc6:${if (savedClient == null) "\u7b2c\u4e00\u6b21\u8fd0\u884c,\u5c06\u6ce8\u518c\u65b0\u7684 client" else "\u6cbf\u7528\u5df2\u6ce8\u518c\u7684 client"}")

        var session = signIn(hostId, savedClient) ?: return summary()
        val tokens = ChatGptTokens(auth, { session }, { session = it })

        val model = listModels(session.accessToken)
        if (model != null) {
            val caps = Capabilities(
                toolCalls = true, vision = model.vision ?: false,
                contextTokens = model.contextTokens ?: 128_000, reasoning = model.reasoning ?: false,
            )
            val responses = ResponsesModel(ChatGptAuth.API_BASE, tokens, model.id, caps, http, chatGptPlan = true)
            simpleCall(responses)
            toolRoundTrip(responses)
        }
        refresh(tokens) { session }
        if (keep) save(session)
        return summary()
    }

    // ---------- 1. \u672c\u673a\u6807\u8bc6 ----------

    private fun prepareDir() {
        dir.mkdirs()
        runCatching { Files.setPosixFilePermissions(dir.toPath(), PosixFilePermissions.fromString("rwx------")) }
    }

    private fun registration(): Pair<String, String?> {
        val saved = runCatching { json.parseToJsonElement(hostFile.readText()).jsonObject }.getOrNull()
        val host = saved?.get("hostId")?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
        val client = saved?.get("clientId")?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
        if (host != null) return host to client
        val fresh = ChatGptAuth.newHostId()
        writePrivate(hostFile, buildJsonObject { put("hostId", fresh) }.toString())
        return fresh to null
    }

    private fun rememberClient(hostId: String, clientId: String) {
        writePrivate(hostFile, buildJsonObject { put("hostId", hostId); put("clientId", clientId) }.toString())
        step("\u6ce8\u518c client(client_id \u5df2\u8bb0\u5230 ${hostFile.name})", true)
    }

    // ---------- 2–3. \u767b\u5f55 ----------

    private suspend fun signIn(hostId: String, clientId: String?): ChatGptSession? {
        // \u53ea\u62ff\u4e0a\u6b21\u7684\u90ae\u7bb1\u5f53\u767b\u5f55\u63d0\u793a;\u4e0d\u5e26 ID \u4ee4\u724c,\u6253\u5370\u51fa\u6765\u7684\u6388\u6743\u5730\u5740\u91cc\u5c31\u4e0d\u4f1a\u6709\u4ee4\u724c
        val previous = if (sessionFile.isFile) ChatGptSession.fromJson(sessionFile.readText())?.signedOut() else null
        return try {
            val s = signInWithChatGpt(
                auth, hostId, clientId, previous,
                openBrowser = { url -> openBrowser(url) },
                onRegistered = { rememberClient(hostId, it) },
                page = ::callbackPage,
                timeoutMs = timeoutSec * 1000,
            )
            step("\u6536\u5230\u56de\u8c03(state \u6838\u5bf9\u901a\u8fc7)", true)
            step("\u7528\u6388\u6743\u7801\u6362\u4ee4\u724c", true)
            step("\u9a8c ID \u4ee4\u724c(\u7b7e\u540d\u3001\u7b7e\u53d1\u65b9\u3001\u53d7\u4f17\u3001\u8fc7\u671f\u3001nonce)", true)
            step("\u6388\u4e88\u4e86 ${ChatGptAuth.PLAN_SCOPE}", true)
            println("    \u6388\u4e88\u7684\u6743\u9650:${s.scopes.joinToString(" ")}")
            println("    \u8d26\u53f7:${s.email.ifEmpty { "(ID \u4ee4\u724c\u91cc\u6ca1\u6709\u90ae\u7bb1)" }}")
            println("    \u8bbf\u95ee\u4ee4\u724c\u6709\u6548\u671f:\u7ea6 ${(s.expiresAtMs - System.currentTimeMillis()) / 1000} \u79d2;\u5237\u65b0\u4ee4\u724c:${if (s.refreshToken.isNotEmpty()) "\u6709" else "\u6ca1\u6709"}")
            s
        } catch (e: CancellationException) {
            throw e
        } catch (e: SignInException) {
            step(signInStep(e.reason), false, explain(e))
            null
        } catch (e: Exception) {
            step("\u767b\u5f55", false, "${e::class.simpleName}: ${e.message}")
            null
        }
    }

    private fun openBrowser(url: String) {
        println("\u6388\u6743\u5730\u5740(\u4e0d\u542b\u4ee4\u724c):")
        println("    $url")
        val opened = runCatching {
            System.getProperty("os.name").lowercase().contains("mac") &&
                ProcessBuilder("open", url).inheritIO().start().waitFor(10, TimeUnit.SECONDS)
        }.getOrDefault(false)
        step(if (opened) "\u5df2\u5728\u9ed8\u8ba4\u6d4f\u89c8\u5668\u6253\u5f00\u6388\u6743\u9875" else "\u6ca1\u80fd\u81ea\u52a8\u6253\u5f00\u6d4f\u89c8\u5668,\u8bf7\u624b\u52a8\u590d\u5236\u4e0a\u9762\u7684\u5730\u5740\u6253\u5f00", opened, null, record = false)
        println("\u7b49\u5f85\u56de\u8c03…(\u6700\u591a $timeoutSec \u79d2;Ctrl+C \u653e\u5f03)")
    }

    private fun callbackPage(failure: SignInException?): String {
        val text = if (failure != null) "\u767b\u5f55\u6ca1\u6709\u6210\u529f(${failure.reason}),\u56de\u5230\u7ec8\u7aef\u770b\u539f\u56e0\u3002" else "\u767b\u5f55\u5b8c\u6210,\u53ef\u4ee5\u5173\u6389\u8fd9\u4e2a\u9875\u9762,\u56de\u5230\u7ec8\u7aef\u770b\u7ed3\u679c\u3002"
        return "<!doctype html><html><head><meta charset=\"utf-8\"><title>Orbit</title></head>" +
            "<body style=\"font-family:system-ui;margin:3em\"><p>$text</p></body></html>"
    }

    private fun signInStep(r: SignInFailure): String = when (r) {
        SignInFailure.Denied, SignInFailure.StateMismatch, SignInFailure.ClientMismatch, SignInFailure.NoClientId -> "\u6838\u5bf9\u56de\u8c03"
        SignInFailure.TimedOut -> "\u7b49\u5f85\u56de\u8c03"
        SignInFailure.Exchange, SignInFailure.CodeExpired, SignInFailure.Region, SignInFailure.Blocked -> "\u7528\u6388\u6743\u7801\u6362\u4ee4\u724c"
        SignInFailure.IdToken -> "\u9a8c ID \u4ee4\u724c"
        SignInFailure.NoPlanScope -> "\u6388\u4e88 ${ChatGptAuth.PLAN_SCOPE}"
        SignInFailure.Network -> "\u8fde\u63a5 OpenAI \u767b\u5f55\u670d\u52a1"
    }

    // ---------- 4. \u5217\u6a21\u578b ----------

    private suspend fun listModels(accessToken: String): ListedModel? {
        val listed = when (val r = ModelCatalog(http).openAiCompat(ChatGptAuth.API_BASE, accessToken)) {
            is ModelListResult.Ok -> r.models
            is ModelListResult.Failed -> {
                step("\u5217\u6a21\u578b(GET /v1/models)", false, r.message)
                return null
            }
        }
        step("\u5217\u6a21\u578b(GET /v1/models):${listed.size} \u4e2a", listed.isNotEmpty(), if (listed.isEmpty()) "\u5217\u8868\u662f\u7a7a\u7684" else null)
        listed.forEach { m ->
            val flags = listOfNotNull(
                m.contextTokens?.let { "\u4e0a\u4e0b\u6587 $it" }, m.vision?.let { if (it) "\u770b\u56fe" else "\u4e0d\u770b\u56fe" },
                m.reasoning?.takeIf { it }?.let { "\u63a8\u7406" }, m.toolCalls?.let { if (it) "\u5de5\u5177" else "\u65e0\u5de5\u5177" },
            )
            println("    ${m.id}${m.displayName.takeIf { it.isNotEmpty() && it != m.id }?.let { "  \u300c$it\u300d" }.orEmpty()}" +
                if (flags.isEmpty()) "" else "  (${flags.joinToString(",")})")
        }
        val chosen = if (modelArg != null) {
            listed.firstOrNull { it.id == modelArg } ?: ListedModel(modelArg).also { println("    \u6ce8\u610f:--model=$modelArg \u4e0d\u5728\u5217\u8868\u91cc,\u7167\u6837\u8bd5") }
        } else {
            // \u4f18\u5148\u6311\u63a8\u7406\u6a21\u578b:\u5de5\u5177\u8c03\u7528\u90a3\u4e00\u6b65\u8981\u987a\u5e26\u9a8c\u52a0\u5bc6\u601d\u8003\u7684\u56de\u653e
            listed.firstOrNull { it.usable && it.reasoning == true && it.toolCalls != false } ?: listed.firstOrNull { it.usable }
        }
        chosen?.let { println("    \u7528\u6a21\u578b:${it.id}") }
        return chosen
    }

    // ---------- 5. \u4e00\u6b21\u7b80\u5355\u8c03\u7528 ----------

    private suspend fun simpleCall(model: ResponsesModel) {
        val name = "Responses \u8c03\u7528"
        try {
            val reply = model.complete("", listOf(Message(Role.User, listOf(Part.Text("Reply with the single word: pong")), Author.User)), emptyList())
            val text = reply.text()
            step(name, text.isNotBlank(), if (text.isBlank()) "\u56de\u7b54\u662f\u7a7a\u7684" else null)
            println("    \u56de\u7b54:${text.trim().take(200)}")
            println("    ${usage(reply.usage)}")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            step(name, false, explain(e))
        }
    }

    // ---------- 6. \u5de5\u5177\u8c03\u7528\u5f80\u8fd4 ----------

    private suspend fun toolRoundTrip(model: ResponsesModel) {
        val tool = ToolSpec(
            "get_time", "Returns the current local time as an ISO-8601 string.",
            """{"type":"object","properties":{},"additionalProperties":false}""",
        )
        val system = "You can call tools. When asked for the time, call get_time, then answer with the time it returned."
        val history = mutableListOf(Message(Role.User, listOf(Part.Text("What time is it now? Use the get_time tool.")), Author.User))
        try {
            val first = model.complete(system, history, listOf(tool))
            val call = first.parts.filterIsInstance<Part.ToolCall>().firstOrNull()
            if (call == null) {
                step("\u5de5\u5177\u8c03\u7528:\u6a21\u578b\u8c03\u7528 get_time", false, "\u6a21\u578b\u6ca1\u6709\u8c03\u7528\u5de5\u5177,\u76f4\u63a5\u56de\u7b54\u4e86:${first.text().take(120)}")
                return
            }
            step("\u5de5\u5177\u8c03\u7528:\u6a21\u578b\u8c03\u7528\u4e86 ${call.name}(\u53c2\u6570 ${call.argsJson.take(80)})", call.name == tool.name)
            println("    \u52a0\u5bc6\u601d\u8003:${if (call.opaque != null) "\u6709,\u4e0b\u4e00\u8f6e\u539f\u6837\u56de\u653e(store:false)" else "\u6ca1\u6709(\u6a21\u578b\u6ca1\u7ed9\u6216\u4e0d\u662f\u63a8\u7406\u6a21\u578b)"}")
            println("    ${usage(first.usage)}")
            val now = OffsetDateTime.now().withNano(0).toString()
            history += Message(Role.Assistant, first.parts, Author.Orbit)
            history += Message(Role.Tool, listOf(Part.ToolResult(call.id, """{"time":"$now"}""", isError = false)), Author.Orbit)
            val second = model.complete(system, history, listOf(tool))
            val text = second.text()
            val more = second.parts.any { it is Part.ToolCall }
            step("\u5de5\u5177\u8c03\u7528:\u6536\u5230 function_call_output \u540e\u4f5c\u7b54", text.isNotBlank() && !more,
                when { more -> "\u6a21\u578b\u53c8\u8c03\u7528\u4e86\u5de5\u5177"; text.isBlank() -> "\u56de\u7b54\u662f\u7a7a\u7684"; else -> null })
            println("    \u56de\u7b54:${text.trim().take(300)}")
            println("    ${usage(second.usage)}")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            step("\u5de5\u5177\u8c03\u7528\u5f80\u8fd4", false, explain(e))
        }
    }

    // ---------- 7. \u6362\u65b0\u4ee4\u724c ----------

    private suspend fun refresh(tokens: ChatGptTokens, current: () -> ChatGptSession) {
        val before = current()
        try {
            tokens.get(fresh = true)
            val after = current()
            step("\u7528\u5237\u65b0\u4ee4\u724c\u6362\u65b0\u4ee4\u724c", true)
            println("    \u8bbf\u95ee\u4ee4\u724c${if (after.accessToken != before.accessToken) "\u5df2\u66f4\u65b0" else "\u6ca1\u53d8"};" +
                "\u5237\u65b0\u4ee4\u724c${if (after.refreshToken != before.refreshToken) "\u5df2\u8f6e\u6362" else "\u6ca1\u53d8"};" +
                "\u65b0\u7684\u6709\u6548\u671f\u7ea6 ${(after.expiresAtMs - System.currentTimeMillis()) / 1000} \u79d2")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            step("\u7528\u5237\u65b0\u4ee4\u724c\u6362\u65b0\u4ee4\u724c", false, explain(e))
        }
    }

    private fun save(session: ChatGptSession) {
        writePrivate(sessionFile, session.toJson())
        println("\u5df2\u4fdd\u5b58\u767b\u5f55\u5230 ${sessionFile.absolutePath}(0600)")
    }

    // ---------- \u8f93\u51fa ----------

    private fun step(name: String, ok: Boolean, why: String? = null, record: Boolean = true) {
        println("${if (ok) "✓" else "✗"} $name")
        if (!ok && why != null) println("    \u539f\u56e0:$why")
        if (record) results += name to ok
    }

    private fun summary(): Boolean {
        val failed = results.filterNot { it.second }
        println()
        println("== \u5c0f\u7ed3:${results.size - failed.size}/${results.size} \u6b65\u901a\u8fc7 ==")
        failed.forEach { println("✗ ${it.first}") }
        return failed.isEmpty() && results.isNotEmpty()
    }

    private fun ModelReply.text() = parts.filterIsInstance<Part.Text>().joinToString("") { it.text }

    private fun usage(u: Usage?) = u?.let { "\u7528\u91cf:\u8f93\u5165 ${it.inputTokens}(\u7f13\u5b58 ${it.cachedInputTokens}),\u8f93\u51fa ${it.outputTokens}" } ?: "\u7528\u91cf:\u670d\u52a1\u7aef\u6ca1\u7ed9"

    private fun writePrivate(f: File, text: String) {
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeText(text)
        runCatching { Files.setPosixFilePermissions(tmp.toPath(), PosixFilePermissions.fromString("rw-------")) }
        if (!tmp.renameTo(f)) {
            f.writeText(text)
            tmp.delete()
        }
    }
}

/** \u628a\u5df2\u77e5\u7684\u9519\u8bef\u8bf4\u6210\u4eba\u8bdd\u3002 */
private fun explain(e: Throwable): String = when (e) {
    is SignInException -> when (e.reason) {
        SignInFailure.Denied -> "\u6388\u6743\u9875\u8fd4\u56de\u4e86\u9519\u8bef(${e.message?.substringAfter(": ", "")}):" +
            "access_denied \u662f\u5728\u6388\u6743\u9875\u70b9\u4e86\u53d6\u6d88;\u6388\u6743\u9875\u82e5\u5199\u7740\u300c\u6240\u9700\u6743\u9650\u4e0d\u53ef\u7528\u300d,\u8bf4\u660e\u8d26\u53f7\u4e0d\u662f Plus \u6216 Pro,\u4e0d\u80fd\u628a\u5957\u9910\u989d\u5ea6\u7ed9\u5176\u4ed6 App"
        SignInFailure.StateMismatch -> "\u56de\u8c03\u91cc\u7684 state \u548c\u8fd9\u6b21\u53d1\u8d77\u7684\u4e0d\u4e00\u81f4(\u4e0d\u662f\u8fd9\u6b21\u767b\u5f55\u7684\u56de\u8c03)"
        SignInFailure.ClientMismatch -> "\u56de\u8c03\u7ed9\u51fa\u7684 client_id \u548c\u4fdd\u5b58\u7684\u4e0d\u4e00\u81f4:\u5220\u6389 ~/.orbit-dev/chatgpt-check/host.json \u91cc\u7684 clientId \u540e\u91cd\u6765"
        SignInFailure.NoClientId -> "\u7b2c\u4e00\u6b21\u6ce8\u518c,\u56de\u8c03\u91cc\u5374\u6ca1\u6709\u7ed9\u51fa client_id"
        SignInFailure.TimedOut -> "\u7b49\u56de\u8c03\u8d85\u65f6:\u6d4f\u89c8\u5668\u91cc\u6ca1\u6709\u5b8c\u6210\u767b\u5f55,\u6216\u56de\u8c03\u6ca1\u56de\u5230 127.0.0.1"
        SignInFailure.Exchange -> "\u6362\u4ee4\u724c\u88ab\u62d2(${e.message?.substringAfter(": ", "")}):redirect_uri \u6216 PKCE \u4e0d\u7b26,\u6216\u522b\u7684\u539f\u56e0"
        SignInFailure.CodeExpired -> "\u6362\u4ee4\u724c\u88ab\u62d2(${e.message?.substringAfter(": ", "")}):\u6388\u6743\u7801\u8fc7\u671f\u3001\u5df2\u7528\u8fc7\u6216\u548c\u8fd9\u6b21\u5bf9\u4e0d\u4e0a"
        SignInFailure.Region -> "\u6362\u4ee4\u724c\u88ab\u62d2(${e.message?.substringAfter(": ", "")}):\u5f53\u524d\u7f51\u7edc\u6240\u5728\u7684\u5730\u533a\u4e0d\u88ab\u652f\u6301"
        SignInFailure.Blocked -> "\u6362\u4ee4\u724c\u88ab\u62d2(${e.message?.substringAfter(": ", "")}):\u8fd4\u56de\u7684\u662f\u7f51\u9875\u4e0d\u662f JSON,\u8bf7\u6c42\u88ab\u9632\u62a4\u62e6\u4e0b\u4e86"
        SignInFailure.IdToken -> "ID \u4ee4\u724c\u6ca1\u901a\u8fc7\u6821\u9a8c(${e.message?.substringAfter(": ", "")})"
        SignInFailure.NoPlanScope -> "\u6ca1\u6388\u4e88 ${ChatGptAuth.PLAN_SCOPE}:\u8fd9\u4e2a\u8d26\u53f7\u7684\u5957\u9910\u4e0d\u80fd\u5728\u5176\u4ed6 App \u91cc\u7528\u989d\u5ea6(\u9700\u8981 Plus \u6216 Pro),\u6216\u6388\u6743\u65f6\u6ca1\u52fe\u9009"
        SignInFailure.Network -> "\u8fde\u4e0d\u4e0a OpenAI \u767b\u5f55\u670d\u52a1(${e.message?.substringAfter(": ", "")})"
    }
    is ModelError.ChatGptNotEligible -> "subscription_sharing_user_not_eligible:\u8fd9\u4e2a\u8d26\u53f7\u4e0d\u80fd\u5728\u5176\u4ed6 App \u91cc\u7528 ChatGPT \u989d\u5ea6(\u5957\u9910\u3001\u5730\u533a\u6216\u8d26\u53f7\u7b56\u7565\u4e0d\u5141\u8bb8)" +
        e.detail.takeIf { it.isNotEmpty() }?.let { ";\u670d\u52a1\u7aef\u8bf4:$it" }.orEmpty()
    is ModelError.ChatGptLimitReached -> "usage_limit_exceeded:ChatGPT \u5957\u9910\u7ed9\u5176\u4ed6 App \u7684\u989d\u5ea6\u5230\u4e86\u4e0a\u9650,\u7b49\u6062\u590d\u540e\u518d\u8bd5(\u7528\u91cf\u89c1 ${ChatGptAuth.USAGE_URL})"
    is ModelError.SignInExpired -> "\u5237\u65b0\u4ee4\u724c\u5df2\u4e0d\u80fd\u7528(\u88ab\u6ce8\u9500\u3001\u8fc7\u671f\u6216\u88ab\u91cd\u590d\u4f7f\u7528),\u8981\u91cd\u65b0\u767b\u5f55"
    is ModelError.Auth -> "\u4ee4\u724c\u88ab\u62d2\u6216\u5ba2\u6237\u7aef\u914d\u7f6e\u4e0d\u5bf9(401/403\u3001client_id \u4e0d\u8ba4)"
    is ModelError.ModelNotFound -> "model_not_found:\u8fd9\u4e2a\u8d26\u53f7\u7528\u4e0d\u4e86\u8fd9\u4e2a\u6a21\u578b,\u6362\u4e00\u4e2a(--model=…)"
    is ModelError.ContextTooLong -> "context_length_exceeded"
    is ModelError.Network -> "\u7f51\u7edc\u8fde\u63a5\u5931\u8d25:${e.cause?.message.orEmpty()}"
    is ModelError.Server -> "\u670d\u52a1\u7aef\u51fa\u9519(HTTP ${e.status}),\u7a0d\u540e\u518d\u8bd5"
    is ModelError.BadResponse -> if (e.message.orEmpty().contains("\u670d\u52a1\u7aef\u4e0d\u652f\u6301\u8bf7\u6c42\u91cc\u7684")) {
        "unsupported_capability:${e.message?.substringAfter("\u670d\u52a1\u7aef\u4e0d\u652f\u6301\u8bf7\u6c42\u91cc\u7684 ")?.let { "\u8bf7\u6c42\u91cc\u7684 `$it` \u8fd9\u4e00\u9879\u4e0d\u88ab\u652f\u6301" }}"
    } else e.message.orEmpty()
    else -> "${e::class.simpleName}: ${e.message}"
}
