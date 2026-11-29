package com.orbit.assistant.cap.web.cdp

import com.orbit.assistant.core.cap.web.cdp.CdpException
import com.orbit.assistant.core.cap.web.cdp.CdpSession
import com.orbit.assistant.core.cap.web.cdp.CdpTimeoutException
import com.orbit.assistant.core.cap.web.cdp.mainFrameNavigated
import com.orbit.assistant.core.cap.web.DEVTOOLS_UNAVAILABLE
import com.orbit.assistant.core.cap.web.PageScriptProtocol
import com.orbit.assistant.core.cap.web.ScriptAbort
import com.orbit.assistant.core.cap.web.ScriptBridge
import com.orbit.assistant.core.cap.web.ScriptCall
import com.orbit.assistant.core.cap.web.ScriptRun
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * \u5728\u4e00\u4e2a\u6807\u7b7e\u7684\u4e3b\u6846\u67b6\u91cc\u5efa\u9694\u79bb\u4e16\u754c\u8dd1\u9875\u9762\u811a\u672c(web_script)\u3002
 * \u53d1\u4ef6\u7bb1\u53ea\u5728\u8fd9\u4e2a\u9694\u79bb\u4e16\u754c\u91cc,\u9875\u9762\u81ea\u5df1\u7684\u811a\u672c\u770b\u4e0d\u5230;\u6a21\u578b\u4ee3\u7801\u5728\u91cc\u9762\u62ff\u4e0d\u5230\u4efb\u4f55\u9875\u9762\u5bf9\u8c61(\u89c1 [PageScriptProtocol]),
 * \u811a\u672c\u7684\u6bcf\u4e2a `orbit.*` \u8c03\u7528\u653e\u8fdb\u53d1\u4ef6\u7bb1,\u7531\u4e00\u76f4\u6302\u7740\u7684\u53d6\u4ef6\u6c42\u503c([PageScriptProtocol.TAKE])\u4ea4\u56de\u6765,\u4e00\u6b21\u4e00\u4e2a\u4ea4\u7ed9 [ScriptBridge](Orbit \u7684\u52a8\u4f5c\u8def\u5f84),\u7ed3\u679c\u7528 `Runtime.evaluate` \u5728\u540c\u4e00\u4e2a\u4e16\u754c\u91cc\u56de\u4f20\u3002
 * \u515c\u5e95:\u811a\u672c\u53d1\u8d77\u7684\u7f51\u7edc\u8bf7\u6c42\u3001\u6ca1\u6709 orbit \u52a8\u4f5c\u5728\u505a\u65f6\u4e3b\u6846\u67b6\u7684\u8df3\u8f6c(\u540e\u8005\u5148 `Page.stopLoading`)\u90fd\u8ba9\u811a\u672c\u4ee5\u9519\u8bef\u7ed3\u675f\u3002
 * \u6574\u9875\u8df3\u8d70\u4f1a\u9500\u6bc1\u9694\u79bb\u4e16\u754c,\u811a\u672c\u5c31\u505c\u5728\u90a3\u91cc(\u8fd4\u56de [ScriptRun.Navigated])\u3002
 * \u65f6\u9650\u53ea\u7b97\u811a\u672c\u81ea\u5df1\u7684\u65f6\u95f4:orbit \u52a8\u4f5c\u5728\u505a(\u542b\u7b49\u9501\u5c4f\u5173\u5361)\u65f6\u4e0d\u8d70\u8868;\u5230\u65f6\u9650\u5148\u7b49\u624b\u4e0a\u7684\u52a8\u4f5c\u505a\u5b8c\u518d\u6536\u5c3e\u3002
 * [preflight] \u6bcf\u4e2a orbit \u8c03\u7528\u4e4b\u524d\u67e5\u4e00\u6b21\u6807\u7b7e(\u63a5\u7ba1\u4e2d\u3001\u5d29\u6e83),\u4e0d\u4e3a null \u5c31\u7ed3\u675f\u811a\u672c\u3002
 */
class PageScriptRunner(
    private val session: CdpSession,
    private val sessionId: String? = null,
    private val preflight: suspend () -> ScriptRun.Failed? = { null },
) {

    suspend fun run(code: String, timeoutMs: Long, bridge: ScriptBridge): ScriptRun = coroutineScope {
        val world = PageScriptProtocol.WORLD_PREFIX + UUID.randomUUID()
        val outcome = CompletableDeferred<ScriptRun>()
        val calls = Channel<ScriptCall>(Channel.UNLIMITED)
        // \u62ff\u7740\u5b83\u65f6\u6709\u4e00\u4e2a\u52a8\u4f5c\u5728\u505a;\u6536\u5c3e\u524d\u8981\u7b49\u5b83\u505a\u5b8c,\u52a8\u4f5c\u4e0d\u80fd\u505a\u5230\u4e00\u534a\u88ab\u6253\u65ad
        val busy = Mutex()
        val context = AtomicInteger(-1)
        val gone = AtomicBoolean(false)
        val mainFrame = AtomicReference<String?>(null)
        val reader = AtomicInteger(-1)

        // \u5148\u8ba2\u9605\u518d\u5efa\u4e16\u754c:\u4e8b\u4ef6\u6d41\u4e0d\u91cd\u653e
        launch(start = CoroutineStart.UNDISPATCHED) {
            session.events.collect { e ->
                if (e.sessionId != sessionId) return@collect
                val p = e.params
                when (e.method) {
                    "Runtime.executionContextDestroyed" -> if (p.int("executionContextId") == context.get()) gone.set(true)
                    "Runtime.executionContextsCleared" -> gone.set(true)
                    // \u4e0d\u5f00 Runtime \u65f6\u6ca1\u6709\u4e0a\u4e0b\u6587\u9500\u6bc1\u7684\u4e8b\u4ef6:\u4e3b\u6846\u67b6\u6362\u4e86\u6587\u6863,\u4e16\u754c\u5c31\u6ca1\u4e86
                    "Page.frameNavigated" -> if (mainFrameNavigated(p, mainFrame.get())) gone.set(true)
                    "Network.requestWillBeSent" -> if (context.get() >= 0 && PageScriptProtocol.requestFromScript(p)) {
                        outcome.complete(ScriptRun.Failed(BLOCKED_NETWORK, "the script sent a network request (${p.requestUrl()}); scripts may only read the page"))
                    }
                    "Page.frameRequestedNavigation" -> {
                        val frame = mainFrame.get() ?: return@collect
                        if (context.get() >= 0 && !outcome.isCompleted && PageScriptProtocol.navigationOutsideAction(p, frame, busy.isLocked)) {
                            launch { runCatching { session.send("Page.stopLoading", JsonObject(emptyMap()), sessionId, STEP_TIMEOUT_MS) } }
                            outcome.complete(ScriptRun.Failed(BLOCKED_NAVIGATION, "the page tried to navigate to ${p.str("url").orEmpty()} while no orbit action was running; it was stopped. Use orbit.navigate or orbit.tap to move between pages"))
                        }
                    }
                }
            }
        }

        try {
            val contextId = try {
                setUp(world).let { w -> mainFrame.set(w.frameId); reader.set(w.reader); context.set(w.script); w.script }
            } catch (e: CdpException) {
                return@coroutineScope ScriptRun.Failed(DEVTOOLS_UNAVAILABLE, "could not prepare the page for scripts: ${e.errorMessage}")
            } catch (e: CdpTimeoutException) {
                return@coroutineScope ScriptRun.Failed(DEVTOOLS_UNAVAILABLE, "the page did not answer in time")
            }

            // \u4e00\u76f4\u6302\u7740\u4e00\u4e2a\u53d6\u4ef6:\u811a\u672c\u7684 orbit \u8c03\u7528\u4e00\u6761\u6761\u4ea4\u56de\u6765;\u6536\u5c3e(__orbitEnd)\u4ea4\u56de null,\u4e16\u754c\u6ca1\u4e86\u6c42\u503c\u5931\u8d25,\u90fd\u5c31\u6b64\u505c
            launch {
                while (!outcome.isCompleted) {
                    val r = try {
                        session.send("Runtime.evaluate", buildJsonObject {
                            put("expression", PageScriptProtocol.TAKE); put("contextId", contextId)
                            put("awaitPromise", true); put("returnByValue", true)
                        }, sessionId, Long.MAX_VALUE)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        break
                    }
                    val payload = ((r["result"] as? JsonObject)?.get("value") as? JsonPrimitive)?.takeIf { it.isString }?.content ?: break
                    val call = PageScriptProtocol.parseCall(payload) ?: continue
                    if (call.op == "log") call.args.str("text")?.let(bridge::log) else calls.trySend(call)
                }
            }

            launch {
                outcome.complete(try {
                    // \u4e0d\u8bbe\u4e0a\u9650:\u65f6\u9650\u7531\u4e0b\u9762\u7684\u8868\u7ba1(\u52a8\u4f5c\u5728\u505a\u65f6\u4e0d\u8d70\u8868)
                    val r = session.send("Runtime.evaluate", buildJsonObject {
                        put("expression", PageScriptProtocol.run(code)); put("contextId", contextId)
                        put("awaitPromise", true); put("returnByValue", true)
                    }, sessionId, Long.MAX_VALUE)
                    val details = r["exceptionDetails"] as? JsonObject
                    when {
                        gone.get() -> ScriptRun.Navigated
                        details != null -> PageScriptProtocol.error(details).let { (m, line) -> ScriptRun.Failed("script_error", m, line) }
                        else -> ScriptRun.Done((r["result"] as? JsonObject)?.get("value")?.let { it as? JsonPrimitive }?.takeIf { it.isString }?.content)
                    }
                } catch (e: CdpException) {
                    // \u4e16\u754c\u968f\u6574\u9875\u8df3\u8f6c\u6ca1\u4e86,\u811a\u672c\u7684 Promise \u4e5f\u5c31\u6ca1\u4e86
                    if (gone.get() || CONTEXT_GONE.containsMatchIn(e.errorMessage)) ScriptRun.Navigated else ScriptRun.Failed("script_error", e.errorMessage)
                })
            }

            launch {
                for (c in calls) {
                    val stop = busy.withLock {
                        if (outcome.isCompleted) return@withLock true
                        preflight()?.let { outcome.complete(it); return@withLock true }
                        val result = try {
                            bridge.call(c.op, c.args).let { r -> (r["read"] as? JsonObject)?.let { readPage(reader.get(), it) } ?: r }
                        } catch (a: ScriptAbort) {
                            outcome.complete(ScriptRun.Failed(a.error, a.message.orEmpty()))
                            return@withLock true
                        }
                        if (gone.get()) { outcome.complete(ScriptRun.Navigated); return@withLock true }
                        try {
                            session.send("Runtime.evaluate", buildJsonObject {
                                put("expression", PageScriptProtocol.settle(c.id, result)); put("contextId", contextId)
                            }, sessionId, STEP_TIMEOUT_MS)
                            false
                        } catch (e: CdpException) {
                            outcome.complete(ScriptRun.Navigated)
                            true
                        } catch (e: CdpTimeoutException) {
                            outcome.complete(ScriptRun.Failed("timeout", "the page stopped answering"))
                            true
                        }
                    }
                    if (stop) break
                }
            }

            // \u53ea\u5728\u6ca1\u6709\u52a8\u4f5c\u5728\u505a\u65f6\u8d70\u8868
            launch {
                var left = timeoutMs
                while (left > 0) {
                    delay(TICK_MS)
                    if (!busy.isLocked) left -= TICK_MS
                }
                outcome.complete(ScriptRun.Failed("timeout", "the script did not finish within $timeoutMs ms"))
            }

            val result = outcome.await()
            busy.withLock { }
            result
        } finally {
            withContext(NonCancellable) {
                if (context.get() >= 0 && !gone.get()) {
                    val ended = try {
                        session.send("Runtime.evaluate", buildJsonObject { put("expression", PageScriptProtocol.END); put("contextId", context.get()) }, sessionId, STEP_TIMEOUT_MS)
                        true
                    } catch (e: CdpTimeoutException) {
                        false
                    } catch (e: Exception) {
                        true
                    }
                    // \u6536\u5c3e\u90fd\u7b49\u4e0d\u5230\u56de\u5e94:\u811a\u672c\u5728\u8dd1\u540c\u6b65\u6b7b\u5faa\u73af,\u5360\u7740\u9875\u9762\u3002\u53ea\u5728\u8fd9\u65f6\u6253\u65ad(\u6ca1\u5728\u8dd1\u65f6\u6253\u65ad\u4f1a\u8bef\u4f24\u9875\u9762\u4e0b\u4e00\u6bb5\u811a\u672c)
                    if (!ended) runCatching { session.send("Runtime.terminateExecution", JsonObject(emptyMap()), sessionId, STEP_TIMEOUT_MS) }
                }
            }
            coroutineContext.cancelChildren()
        }
    }

    private class Worlds(val frameId: String, val script: Int, val reader: Int)

    /** \u5728\u8bfb\u53d6\u4e16\u754c\u91cc\u7167\u6821\u9a8c\u8fc7\u7684\u53c2\u6570\u8bfb DOM,\u53ea\u62ff\u56de\u7eaf\u6570\u636e\u3002 */
    private suspend fun readPage(ctx: Int, spec: JsonObject): JsonObject {
        val r = session.send("Runtime.evaluate", buildJsonObject {
            put("expression", PageScriptProtocol.read(spec)); put("contextId", ctx); put("returnByValue", true)
        }, sessionId, STEP_TIMEOUT_MS)
        val v = (r["result"] as? JsonObject)?.get("value") as? JsonObject
        if (r["exceptionDetails"] != null || v == null) return buildJsonObject { put("ok", false); put("error", "read_failed"); put("message", "the page could not be read") }
        if (v.toString().length > READ_RESULT_MAX_CHARS) return buildJsonObject {
            put("ok", false); put("error", "too_large"); put("message", "the result is too large; ask for fewer items (limit), fewer fields or a smaller maxChars")
        }
        return v
    }

    /**
     * \u5efa\u4e24\u4e2a\u9694\u79bb\u4e16\u754c:\u811a\u672c\u4e16\u754c(\u53d1\u4ef6\u7bb1\u3001`orbit`\u3001\u8dd1\u6a21\u578b\u4ee3\u7801,\u62ff\u4e0d\u5230\u9875\u9762\u5bf9\u8c61)\u548c\u8bfb\u53d6\u4e16\u754c(\u53ea\u6709 Orbit \u56fa\u5b9a\u7684\u8bfb\u53d6\u5668)\u3002
     */
    private suspend fun setUp(world: String): Worlds {
        // \u4e0d\u5f00 Runtime:\u5f00\u7740\u5b83\u65f6\u9875\u9762\u80fd\u5bdf\u89c9\u5230\u8c03\u8bd5\u5668(\u6709\u7684\u7f51\u7ad9\u56e0\u6b64\u4e00\u76f4\u91cd\u8f7d);\u9694\u79bb\u4e16\u754c\u548c\u6c42\u503c\u90fd\u4e0d\u9700\u8981\u5b83
        // \u515c\u5e95\u8981\u770b\u7684\u4e8b\u4ef6:\u8df3\u8f6c\u8bf7\u6c42\u3001\u7f51\u7edc\u8bf7\u6c42(\u5df2\u5f00\u7740\u7684\u518d\u5f00\u4e00\u6b21\u65e0\u59a8)
        session.send("Page.enable", JsonObject(emptyMap()), sessionId, STEP_TIMEOUT_MS)
        session.send("Network.enable", JsonObject(emptyMap()), sessionId, STEP_TIMEOUT_MS)
        val frameId = session.send("Page.getFrameTree", JsonObject(emptyMap()), sessionId, STEP_TIMEOUT_MS)["frameTree"]
            ?.jsonObject?.get("frame")?.jsonObject?.get("id")?.jsonPrimitive?.content
            ?: throw CdpException(0, "no main frame", "Page.getFrameTree")
        val ctx = session.send("Page.createIsolatedWorld", buildJsonObject {
            put("frameId", frameId); put("worldName", world)
            // \u534f\u8bae\u91cc\u7684\u53c2\u6570\u540d\u5c31\u662f\u8fd9\u4e48\u62fc\u7684
            put("grantUniveralAccess", false)
        }, sessionId, STEP_TIMEOUT_MS)["executionContextId"]?.jsonPrimitive?.intOrNull
            ?: throw CdpException(0, "no execution context", "Page.createIsolatedWorld")
        install(ctx, PageScriptProtocol.PRELUDE)
        val readerCtx = session.send("Page.createIsolatedWorld", buildJsonObject {
            put("frameId", frameId); put("worldName", PageScriptProtocol.READER_WORLD_PREFIX + world.removePrefix(PageScriptProtocol.WORLD_PREFIX))
            put("grantUniveralAccess", false)
        }, sessionId, STEP_TIMEOUT_MS)["executionContextId"]?.jsonPrimitive?.intOrNull
            ?: throw CdpException(0, "no execution context", "Page.createIsolatedWorld")
        install(readerCtx, PageScriptProtocol.READER)
        return Worlds(frameId, ctx, readerCtx)
    }

    /** \u88c5\u4e0d\u4e0a\u5c31\u4e0d\u8dd1\u6a21\u578b\u4ee3\u7801\u3002 */
    private suspend fun install(ctx: Int, source: String) {
        val r = session.send("Runtime.evaluate", buildJsonObject {
            put("expression", source); put("contextId", ctx); put("returnByValue", true)
        }, sessionId, STEP_TIMEOUT_MS)
        (r["exceptionDetails"] as? JsonObject)?.let { throw CdpException(0, PageScriptProtocol.error(it).first, "Runtime.evaluate") }
    }

    private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.int(k: String) = (this[k] as? JsonPrimitive)?.intOrNull
    private fun JsonObject.requestUrl() = ((this["request"] as? JsonObject)?.get("url") as? JsonPrimitive)?.contentOrNull?.take(200).orEmpty()

    private companion object {
        const val STEP_TIMEOUT_MS = 3_000L
        const val TICK_MS = 100L
        const val READ_RESULT_MAX_CHARS = 200_000
        const val BLOCKED_NETWORK = "blocked_network"
        const val BLOCKED_NAVIGATION = "blocked_navigation"
        val CONTEXT_GONE = Regex("context|destroyed|Inspected target navigated", RegexOption.IGNORE_CASE)
    }
}
