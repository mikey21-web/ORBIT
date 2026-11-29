package com.orbit.assistant.cap.web.cdp

import android.util.Log
import com.orbit.assistant.core.cap.web.cdp.CdpSession
import com.orbit.assistant.core.cap.web.CapturedResponse
import com.orbit.assistant.core.cap.web.NetworkLedger
import com.orbit.assistant.cap.web.WebTab
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.WeakHashMap

/**
 * \u4e00\u4e2a\u6807\u7b7e\u7684\u7f51\u7edc\u8bb0\u5f55:\u7b2c\u4e00\u6b21\u7528\u5230(\u52a8\u4f5c\u540e\u7684\u81ea\u52a8\u7b49\u5f85\u3001web_capture)\u65f6\u624d\u6253\u5f00 Network,
 * \u8ba2\u9605\u8fd9\u4e2a\u6807\u7b7e\u4f1a\u8bdd\u7684 `Network.*` \u4e8b\u4ef6\u5582\u7ed9 [NetworkLedger]\u3002\u4f1a\u8bdd\u65ad\u4e86\u6216\u6807\u7b7e\u5173\u4e86\u5c31\u505c,\u4e0b\u6b21\u7528\u5230\u65f6\u6309\u65b0\u4f1a\u8bdd\u91cd\u5efa\u3002
 * \u53ea\u6709\u4e00\u4e2a\u4f1a\u8bdd\u7684\u4e8b\u4ef6\u8fdb\u6765,\u6240\u4ee5\u4e0d\u5fc5\u518d\u6309\u6807\u7b7e\u7b5b;\u5b50\u4f1a\u8bdd(sessionId \u975e\u7a7a)\u7684\u8bf7\u6c42\u6309\u4f1a\u8bdd\u5206\u5f00\u8bb0\u3002
 */
class NetworkTracker private constructor(
    private val session: CdpSession,
    private val clock: () -> Long,
) {
    private val ledger = NetworkLedger()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val bodyLock = Mutex()
    @Volatile var enabled = false
        private set

    // \u5148\u8ba2\u9605\u518d\u53d1 Network.enable:\u4e8b\u4ef6\u6d41\u4e0d\u91cd\u653e
    private suspend fun start(): Boolean {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            session.events.collect { e ->
                if (e.method.startsWith(NETWORK)) synchronized(ledger) { ledger.onEvent(e.method, e.params, clock(), e.sessionId) }
            }
        }
        scope.launch { session.closed.first { it }; close() }
        enabled = try {
            // \u6e32\u67d3\u8fdb\u7a0b\u66ff getResponseBody \u7559\u7684\u6b63\u6587\u4e5f\u8bbe\u4e0a\u9650:\u5355\u4e2a\u4e0e\u8d26\u672c\u6536\u7684\u4e0a\u9650\u4e00\u81f4(\u66f4\u5927\u7684\u53cd\u6b63\u4e0d\u53d6);
            // \u603b\u91cf\u7ed9\u8d26\u672c\u7684\u4e24\u500d,\u56fe\u7247\u811a\u672c\u7b49\u5c0f\u8d44\u6e90\u4e5f\u5360\u8fd9\u5757\u7f13\u51b2,\u7559\u70b9\u4f59\u5730\u8ba9\u63a5\u53e3\u54cd\u5e94\u4e0d\u88ab\u6324\u6389
            session.send(
                "Network.enable",
                buildJsonObject {
                    put("maxResourceBufferSize", ledger.maxBodyBytes)
                    put("maxTotalBufferSize", ledger.maxTotalBodyBytes * 2)
                },
                timeoutMs = CALL_TIMEOUT_MS,
            )
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Network.enable failed: ${e.message}")
            false
        }
        if (!enabled) scope.cancel()
        return enabled
    }

    val alive: Boolean get() = enabled && !session.closed.value

    fun markAction() = synchronized(ledger) { ledger.markAction() }

    fun idle(): Boolean = synchronized(ledger) { ledger.isIdle(clock()) }

    /** \u672c\u6b21\u52a8\u4f5c\u53d1\u51fa\u7684\u8bf7\u6c42\u8fd8\u5728\u9014(\u6216\u521a\u7ed3\u675f);\u4f1a\u8bdd\u65ad\u4e86\u5f53\u4f5c\u4e0d\u5fd9\u3002 */
    fun actionBusy(): Boolean = alive && synchronized(ledger) { ledger.actionBusy(clock()) }

    /** \u7b49\u5230\u7f51\u7edc\u7a7a\u95f2(\u65e0\u5728\u9014\u8bf7\u6c42\u4e14\u5b89\u9759 [NetworkLedger.quietMs]),\u81f3\u591a [capMs];\u5230\u65f6\u8fd8\u4e0d\u7a7a\u95f2\u8fd4\u56de false\u3002 */
    suspend fun awaitIdle(capMs: Long): Boolean {
        val deadline = clock() + capMs
        while (true) {
            if (!alive) return true
            if (idle()) return true
            if (clock() >= deadline) return false
            delay(POLL_MS)
        }
    }

    fun list(urlContains: String?, method: String?, sinceLastAction: Boolean): List<CapturedResponse> =
        synchronized(ledger) { ledger.list(urlContains, method, sinceLastAction) }

    /** \u53d6\u4e00\u4e2a\u54cd\u5e94;\u8be5\u6709\u6b63\u6587\u8fd8\u6ca1\u53d6\u65f6\u7528 `Network.getResponseBody` \u53d6\u56de(\u53d6\u4e0d\u5230\u5c31\u4e0d\u5e26\u6b63\u6587)\u3002 */
    suspend fun get(id: String): CapturedResponse? = bodyLock.withLock {
        val fetch = synchronized(ledger) { ledger.bodyToFetch(id) }
        if (fetch != null && alive) {
            try {
                val r = session.send(
                    "Network.getResponseBody",
                    buildJsonObject { put("requestId", fetch.requestId) },
                    fetch.sessionId,
                    CALL_TIMEOUT_MS,
                )
                val body = (r["body"] as? JsonPrimitive)?.content
                val b64 = (r["base64Encoded"] as? JsonPrimitive)?.boolean == true
                if (body != null) synchronized(ledger) { ledger.putBody(id, body, b64) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // \u9875\u9762\u5df2\u4e22\u6389\u8fd9\u4e2a\u54cd\u5e94(\u5bfc\u822a\u540e\u5e38\u89c1)\u3001\u6216\u8c03\u7528\u8d85\u65f6:\u7167\u5e38\u8fd4\u56de,\u4e0d\u5e26\u6b63\u6587
                Log.i(TAG, "getResponseBody $id failed: ${e.message}")
            }
        }
        synchronized(ledger) { ledger.get(id) }
    }

    fun close() {
        if (!scope.isActive) return
        val s = session
        if (enabled && !s.closed.value) {
            CoroutineScope(Dispatchers.IO).launch { runCatching { s.send("Network.disable", timeoutMs = CALL_TIMEOUT_MS) } }
        }
        enabled = false
        scope.cancel()
    }

    companion object {
        private const val TAG = "OrbitNetTrack"
        private const val NETWORK = "Network."
        private const val POLL_MS = 100L
        private const val CALL_TIMEOUT_MS = 3_000L

        private val trackers = WeakHashMap<WebTab, NetworkTracker>()
        private val creating = Mutex()

        /**
         * \u8fd9\u4e2a\u6807\u7b7e\u7684\u7f51\u7edc\u8bb0\u5f55,\u7b2c\u4e00\u6b21\u8c03\u7528\u65f6\u6253\u5f00 Network\u3002\u6ca1\u6709 DevTools \u4f1a\u8bdd\u3001\u6216\u6253\u5f00\u5931\u8d25\u65f6\u4e3a null(\u8c03\u7528\u65b9\u8d70\u8001\u8def)\u3002
         * \u4f1a\u8bdd\u6362\u4e86(\u91cd\u8fde)\u6216\u6807\u7b7e\u5df2\u5173\u65f6\u6309\u5f53\u524d\u4f1a\u8bdd\u91cd\u5efa\u3002
         */
        suspend fun of(tab: WebTab, clock: () -> Long): NetworkTracker? {
            if (tab.destroyed || tab.crashed) {
                release(tab)
                return null
            }
            val session = tab.devtools.session(tab) ?: return null
            return creating.withLock {
                synchronized(trackers) { trackers[tab] }?.takeIf { it.session === session && it.alive }?.let { return@withLock it }
                synchronized(trackers) { trackers.remove(tab) }?.close()
                val t = NetworkTracker(session, clock)
                if (!t.start()) return@withLock null
                synchronized(trackers) { trackers[tab] = t }
                t
            }
        }

        /** \u6807\u7b7e\u5173\u4e86:\u505c\u6389\u5b83\u7684\u8bb0\u5f55\u3002 */
        fun release(tab: WebTab) {
            synchronized(trackers) { trackers.remove(tab) }?.close()
        }
    }
}
