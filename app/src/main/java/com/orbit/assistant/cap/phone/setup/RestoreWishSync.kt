package com.orbit.assistant.cap.phone.setup

import android.util.Log
import com.orbit.assistant.cap.phone.shell.HelperHub
import com.orbit.assistant.capsule.CapsuleMode
import com.orbit.assistant.core.device.shell.A11yObservation
import com.orbit.assistant.core.device.shell.RecoveryCapability
import com.orbit.assistant.core.device.shell.RecoveryConsent
import com.orbit.assistant.core.device.shell.RestoreWish
import com.orbit.assistant.core.device.shell.RestoreWishSender
import com.orbit.assistant.shell.IOrbitShell
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.launch

/**
 * \u628a\u300cOrbit \u88ab\u6740\u540e\u8981\u4e0d\u8981\u62c9\u8d77\u6765\u300d([RestoreWish])\u4ea4\u7ed9\u5185\u7f6e\u52a9\u624b:\u80f6\u56ca\u6a21\u5f0f\u3001\u6709\u6ca1\u6709\u4efb\u52a1\u5728\u8dd1\u3001\u300c\u66ff\u6211\u6253\u5f00\u65e0\u969c\u788d\u300d\u3001
 * \u7cfb\u7edf\u5217\u8868\u91cc\u6709\u6ca1\u6709 Orbit \u7684\u65e0\u969c\u788d\u670d\u52a1\u3001\u7528\u6237\u662f\u4e0d\u662f\u70b9\u4e86\u5b8c\u5168\u9000\u51fa,\u4efb\u4e00\u53d8\u4e86\u3001\u6216\u6362\u4e86\u52a9\u624b,\u5c31\u7ecf [IOrbitShell.setRestoreWish] \u518d\u4ea4\u4e00\u6b21\u3002
 * \u52a9\u624b\u8bfb\u4e0d\u5230 Orbit \u7684\u8bbe\u7f6e,Orbit \u6b7b\u540e\u53ea\u6309\u6700\u540e\u4ea4\u5230\u7684\u8fd9\u4e00\u4efd\u884c\u4e8b\u3002
 */
class RestoreWishSync(
    private val hub: HelperHub,
    private val capsuleMode: Flow<CapsuleMode>,
    private val taskRunning: Flow<Boolean>,
    private val consent: Flow<RecoveryConsent>,
    private val accessibility: Flow<A11yObservation>,
    /** \u7528\u6237\u70b9\u4e86\u300c\u5b8c\u5168\u9000\u51fa\u300d:\u54ea\u6015\u80f6\u56ca\u662f\u300c\u4e00\u76f4\u663e\u793a\u300d\u3001\u54ea\u6015\u8fd8\u6709\u4efb\u52a1\u5728\u8dd1,\u4e5f\u4e0d\u8ba9\u52a9\u624b\u628a Orbit \u62c9\u8d77\u6765\u3002 */
    private val quit: Flow<Boolean>,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sender = RestoreWishSender<IOrbitShell> { shell, wish ->
        runCatching { shell.setRestoreWish(wish.flags) }
            .onFailure { Log.w(TAG, "cannot hand the restore wish to the helper", it) }
            .isSuccess
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun start() {
        var lastOn: Boolean? = null
        // \u5217\u8868\u91cc\u6ca1\u4e86 Orbit \u7684\u670d\u52a1\u8981\u8fc7\u4e00\u4f1a\u513f\u624d\u4ea4\u51fa\u53bb:\u8fdb\u7a0b\u88ab\u5f3a\u884c\u505c\u6b62\u65f6\u7cfb\u7edf\u4f1a\u5148\u62ff\u6389\u5b83,\u4e0d\u80fd\u8ba9\u8fd9\u4e00\u4e0b\u628a\u5fc3\u613f\u6539\u6389;
        // \u4e00\u76f4\u6ca1\u6709(\u7528\u6237\u5728\u7cfb\u7edf\u8bbe\u7f6e\u91cc\u5173\u6389\u4e86)\u624d\u4e0d\u66ff\u4ed6\u5199\u56de
        val accessibilityOn = accessibility.map { it.enabled }.distinctUntilChanged().mapLatest { on ->
            if (!on && lastOn == true) delay(OFF_SETTLE_MS)
            lastOn = on
            on
        }
        val wishes = combine(capsuleMode, taskRunning, consent, accessibilityOn, quit) { mode, busy, c, on, quit ->
            RestoreWish.of(mode == CapsuleMode.Always && !quit, busy && !quit, c.wants(RecoveryCapability.Accessibility), on, quit)
        }.distinctUntilChanged()
        scope.launch { combine(hub.shell, wishes, ::Pair).collect { (shell, wish) -> sender.update(shell, wish) } }
    }

    private companion object {
        const val TAG = "OrbitRestoreWish"
        const val OFF_SETTLE_MS = 3_000L
    }
}
