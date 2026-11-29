package com.orbit.assistant.cap.phone.setup

import android.app.RemoteInput
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import com.orbit.assistant.cap.phone.a11y.ScreenAccessibility
import com.orbit.assistant.cap.phone.PhoneServices
import com.orbit.assistant.core.device.shell.BuiltinShellControl
import com.orbit.assistant.core.device.shell.PairingCode
import com.orbit.assistant.settings.OrbitPause
import com.orbit.assistant.settings.ui.PhoneSetupCopy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * \u4e00\u6b21\u914d\u5bf9\u7684\u5168\u8fc7\u7a0b:\u627e\u914d\u5bf9\u7a97\u53e3\u3001\u65e0\u969c\u788d\u5f00\u7740\u65f6\u81ea\u5df1\u8bfb\u914d\u5bf9\u7801([PairingCodeReader])\u3001
 * \u8bfb\u4e0d\u5230\u5c31\u5f39\u5e26\u8f93\u5165\u6846\u7684\u901a\u77e5\u3001\u628a\u7801\u4ea4\u7ed9\u5185\u7f6e\u52a9\u624b [control]\u3001\u663e\u793a\u7ed3\u679c\u3002
 * \u8ddf\u7740\u8fdb\u7a0b\u8d70,\u4e0d\u8ddf\u754c\u9762(\u7528\u6237\u5728\u7cfb\u7edf\u8bbe\u7f6e\u91cc\u770b\u914d\u5bf9\u7801\u65f6 Orbit \u7684\u754c\u9762\u5df2\u7ecf\u4e0d\u5728\u524d\u53f0):\u7531 [com.orbit.assistant.cap.phone.PhoneServices] \u5efa\u4e00\u4efd\u3002
 */
class PairingCoordinator(context: Context, private val control: BuiltinShellControl) {
    private val app = context.applicationContext
    /** \u914d\u5bf9\u3001\u91cd\u8bd5\u3001\u89e3\u9664\u914d\u5bf9\u8fd9\u7c7b\u52a8\u4f5c\u4e5f\u653e\u8fd9\u91cc\u8dd1:\u754c\u9762\u5173\u4e86\u4e5f\u8981\u505a\u5b8c\u3002 */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var watch: Job? = null
    private val deadline = SlidingDeadline(WINDOW_MS) { SystemClock.elapsedRealtime() }
    /** \u901a\u77e5\u4e0a\u6b64\u523b\u663e\u793a\u7684;\u518d\u6b21\u63d0\u9192\u524d\u5bf9\u4e00\u4e0b,\u5df2\u7ecf\u6362\u6210\u522b\u7684(\u6bd4\u5982\u521a\u586b\u4e86\u7801)\u5c31\u4e0d\u518d\u5f39\u65e7\u7684\u3002 */
    @Volatile private var shown: PairingNotice? = null
    private val _repairing = MutableStateFlow(false)
    /** \u7528\u6237\u70b9\u4e86\u300c\u91cd\u65b0\u914d\u5bf9\u300d\u4e14\u65b0\u7684\u914d\u5bf9\u8fd8\u6ca1\u5f00\u59cb:\u52a9\u624b\u5373\u4fbf\u5728\u8fd0\u884c\u4e5f\u8981\u7b49\u65b0\u914d\u5bf9\u3002 */
    val repairing: StateFlow<Boolean> = _repairing
    /**
     * \u586b\u4e86\u7801\u3001\u914d\u5bf9\u8fd8\u6ca1\u5f00\u59cb([submit] \u8d77,\u5230 [pair] \u628a\u72b6\u6001\u6539\u6210\u300c\u6b63\u5728\u914d\u5bf9\u300d\u4e3a\u6b62):\u8fd9\u6bb5\u65f6\u95f4\u901a\u77e5\u4e00\u5f8b\u662f\u300c\u6b63\u5728\u914d\u5bf9\u300d\u3002
     * [submit] \u91cc\u7684 [begin] \u8ba9\u627e\u7a97\u53e3\u7684\u72b6\u6001\u5f53\u573a\u56de\u5230\u300c\u5728\u627e\u300d,\u4e0d\u8fd9\u6837\u7684\u8bdd\u901a\u77e5\u4f1a\u6309\u586b\u7801\u524d\u7684\u72b6\u6001\u518d\u7b97\u4e00\u6761
     * (\u914d\u5bf9\u5931\u6548\u65f6\u662f\u300c\u914d\u5bf9\u5931\u6548\u4e86\u300d,\u586b\u9519\u7801\u540e\u91cd\u586b\u65f6\u662f\u53c8\u54cd\u4e00\u6b21\u7684\u8f93\u5165\u6846)\u3002\u8ddf\u7740\u72b6\u6001\u66f4\u65b0\u901a\u77e5\u4e5f\u4e0d\u5728\u8fd9\u65f6\u7ed3\u675f,\u89c1 [PairingNotice.follow]\u3002
     */
    @Volatile private var submitted = false

    fun startRepair() { _repairing.value = true }

    fun cancelRepair() { _repairing.value = false }

    /** \u5f00\u59cb\u4e00\u6b21\u914d\u5bf9:\u72b6\u6001\u4e00\u53d8\u6210\u300c\u6b63\u5728\u914d\u5bf9\u300d\u5c31\u7ed3\u675f\u91cd\u65b0\u914d\u5bf9\u7684\u7b49\u5f85(\u514d\u5f97\u88ab\u8fd0\u884c\u4e2d\u7684\u65e7\u72b6\u6001\u62a2\u5148\u5224\u6210\u5df2\u5b8c\u6210)\u548c\u586b\u7801\u540e\u7684\u7b49\u5f85([submitted])\u3002 */
    suspend fun pair(code: String, port: Int?) = coroutineScope {
        Log.i(TAG, "pairing with ${if (port != null) "port $port" else "the found port"}")
        val job = launch(start = CoroutineStart.UNDISPATCHED) { control.startPairing(code, port) }
        _repairing.value = false
        submitted = false
        job.join()
    }

    /** \u5f00\u59cb\u770b\u7740\u914d\u5bf9;\u5df2\u7ecf\u5728\u770b\u5c31\u628a\u65f6\u9650\u4ece\u73b0\u5728\u8d77\u91cd\u65b0\u7b97 [WINDOW_MS],\u4e0d\u91cd\u6765\u4e00\u904d(\u514d\u5f97\u901a\u77e5\u53c8\u4ece\u5934\u5f39)\u3002 */
    @Synchronized
    fun begin() {
        if (OrbitPause.get(app).paused()) {
            end()
            return
        }
        deadline.extend()
        control.startDiscovery()
        if (watch?.isActive == true) {
            Log.i(TAG, "already watching; deadline extended")
            return
        }
        Log.i(TAG, "watching for pairing (status ${control.status.value}, accessibility ${ScreenAccessibility.instance.value != null})")
        watch = scope.launch {
            val reader = launch { PairingCodeReader.run(app, control, this@PairingCoordinator) }
            val notices = launch {
                // \u4e09\u6837\u5404\u7531\u4e00\u4e2a\u534f\u7a0b\u9001\u8fdb combine,\u9001\u5230\u7684\u5148\u540e\u4e0d\u4e00\u5b9a\u662f\u6539\u7684\u5148\u540e(\u5148\u6539\u7684\u300c\u6b63\u5728\u914d\u5bf9\u300d\u53ef\u80fd\u540e\u5230):\u6bcf\u6b21\u90fd\u6309\u6b64\u523b\u7684\u503c\u7b97\u3002
                // \u6309\u5199\u5165\u7684\u53cd\u5e8f\u8bfb,\u8bfb\u5230\u540e\u5199\u7684\u503c\u65f6\u5148\u5199\u7684\u4e5f\u4e00\u5b9a\u8bfb\u5f97\u5230:submit \u5148\u5199 submitted \u518d\u8ba9\u627e\u7a97\u53e3\u7684\u72b6\u6001\u56de\u5230\u300c\u5728\u627e\u300d,
                // pair \u5148\u5199\u300c\u6b63\u5728\u914d\u5bf9\u300d\u518d\u6e05 repairing \u548c submitted
                combine(control.status, control.pairingDiscovery, _repairing) { _, _, _ ->
                    val d = control.pairingDiscovery.value
                    val pending = submitted
                    val r = _repairing.value
                    PairingNotice.follow(control.status.value, d, r, pending, paused = OrbitPause.get(app).paused())
                }
                    .distinctUntilChanged()
                    .onEach { (notice, done) -> Log.i(TAG, "notice ${notice?.let { it::class.simpleName } ?: "none"} (discovery ${control.pairingDiscovery.value}, status ${control.status.value})${if (done) "; done" else ""}") }
                    .transformWhile { emit(it.first); !it.second }
                    // \u72b6\u6001\u4e00\u53d8\u5c31\u4e22\u6389\u8fd8\u6ca1\u5230\u70b9\u7684\u5f39\u51fa\u548c\u518d\u6b21\u63d0\u9192
                    .collectLatest { notice -> notice?.let { post(it) } }
            }
            if (!deadline.await(notices)) {
                Log.i(TAG, "stopped watching: no pairing within ${WINDOW_MS / 60_000} min")
                notices.cancel()
                cancelNotice()
            }
            reader.cancel()
            control.stopDiscovery()
        }
    }

    /** \u53d1\u51fa [notice];\u6ca1\u4eba\u7406\u5c31\u9694\u4e00\u9635\u518d\u5f39,\u6b21\u6570\u6709\u4e0a\u9650\u3002 */
    private suspend fun post(notice: PairingNotice) {
        delay(PairingNotice.delayBefore(notice, autoRead = ScreenAccessibility.instance.value != null))
        show(notice)
        var sent = 0
        while (true) {
            delay(PairingNotice.realertAfter(notice, sent) ?: return)
            if (shown != notice) return
            show(notice)
            sent++
        }
    }

    private fun show(notice: PairingNotice) {
        Log.i(TAG, "show notification ${notice::class.simpleName}")
        shown = notice
        PairingNotifier.show(app, notice)
    }

    private fun cancelNotice() {
        shown = null
        PairingNotifier.cancel(app)
    }

    @Synchronized
    fun end() {
        if (watch?.isActive == true) Log.i(TAG, "stopped watching")
        watch?.cancel()
        watch = null
        _repairing.value = false
        control.stopDiscovery()
        cancelNotice()
    }

    /**
     * \u901a\u77e5\u6216\u5f15\u5bfc\u9875\u91cc\u586b\u7684\u7801\u3002\u4e0d\u662f 6 \u4f4d\u6570\u5b57\u5c31\u539f\u5730\u63d0\u793a\u91cd\u586b\u3001\u4e0d\u53bb\u8bd5,\u8fd4\u56de null;\u5bf9\u7684\u8bdd\u9a6c\u4e0a\u6362\u6210\u300c\u6b63\u5728\u914d\u5bf9\u300d,\u514d\u5f97\u8f93\u5165\u6846\u4e00\u76f4\u8f6c\u5708,
     * \u8fd4\u56de\u8fd9\u6b21\u914d\u5bf9(\u901a\u77e5\u90a3\u8fb9\u636e\u6b64\u7b49\u5b83\u505a\u5b8c\u518d\u7ed3\u675f\u5e7f\u64ad,\u89c1 [PairingCodeInput])\u3002
     */
    fun submit(raw: String, port: Int?): Job? {
        val code = PairingCode.normalize(raw)
        if (code == null) {
            Log.i(TAG, "entered code is not 6 digits")
            show(PairingNotice.EnterCode(port, PhoneSetupCopy.NOTIFY_CODE_INVALID))
            return null
        }
        submitted = true
        begin()
        show(PairingNotice.Working)
        return scope.launch { pair(code, port) }
    }

    private companion object {
        const val TAG = "OrbitPairing"
        /** \u914d\u5bf9\u7a97\u53e3\u5f00\u7740\u7684\u65f6\u95f4\u6709\u9650;\u4ece\u6700\u540e\u4e00\u6b21 [begin] \u8d77\u8d85\u8fc7\u8fd9\u4e48\u4e45\u6ca1\u914d\u4e0a\u5c31\u4e0d\u518d\u627e,\u4e0b\u6b21 [begin] \u518d\u5f00\u59cb\u3002 */
        const val WINDOW_MS = 10 * 60_000L
    }
}

/**
 * \u901a\u77e5\u8f93\u5165\u6846\u7684\u843d\u70b9\u3002\u7cfb\u7edf\u53ef\u80fd\u51bb\u7ed3\u540e\u53f0\u7684 Orbit:\u6536\u5230\u5e7f\u64ad\u65f6\u5148\u89e3\u51bb\u5b83,\u5e7f\u64ad\u4e00\u7ed3\u675f\u53c8\u53ef\u80fd\u9a6c\u4e0a\u51bb\u4f4f,
 * \u914d\u5bf9\u505c\u5728\u534a\u8def\u3002\u6240\u4ee5\u7b49\u914d\u5bf9\u505a\u5b8c(\u6216\u6700\u591a [HOLD_MS])\u518d\u7ed3\u675f\u5e7f\u64ad,\u8fd9\u6bb5\u65f6\u95f4\u8fdb\u7a0b\u7b97\u5728\u5904\u7406\u5e7f\u64ad,\u4e0d\u4f1a\u88ab\u5f53\u6210\u540e\u53f0\u51bb\u4f4f\u3002
 */
open class PairingCodeInput : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val code = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(PairingNotifier.KEY_CODE)?.toString() ?: return
        val port = intent.getIntExtra(PairingNotifier.EXTRA_PORT, -1).takeIf { it > 0 }
        val pairing = PhoneServices.of(context).pairing
        val job = pairing.submit(code, port) ?: return
        val pending = goAsync()
        pairing.scope.launch {
            try {
                withTimeoutOrNull(HOLD_MS) { job.join() }
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        /** \u5e7f\u64ad\u6700\u77ed 10 \u79d2\u4e0d\u7ed3\u675f\u5c31\u7b97\u65e0\u54cd\u5e94,\u7559\u4f59\u91cf\u3002\u591f\u627e\u914d\u5bf9\u7aef\u53e3(5 \u79d2)\u518d\u914d\u5bf9;\u4e4b\u540e\u7684\u8fde\u63a5\u88ab\u51bb\u4f4f\u4e5f\u53ea\u662f\u665a\u4e00\u70b9,\u914d\u5bf9\u5df2\u7ecf\u8bb0\u4e0b\u4e86\u3002 */
        const val HOLD_MS = 8_000L
    }
}
