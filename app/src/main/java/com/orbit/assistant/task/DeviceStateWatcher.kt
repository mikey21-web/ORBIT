package com.orbit.assistant.task

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.PowerManager
import android.view.Display
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * \u8bbe\u5907\u72b6\u6001:\u4e3b\u5c4f\u662f\u5426\u4e0d\u53ef\u64cd\u4f5c(\u7184\u5c4f\u6216\u9501\u5c4f),\u4ee5\u53ca Agent \u7684 App \u4efb\u52a1\u662f\u5426\u88ab\u7528\u6237\u632a\u5230\u4e86\u4e3b\u5c4f\u3002
 * \u7184\u5c4f\u540e\u7cfb\u7edf\u4f1a\u4e22\u5f03\u6ce8\u5165\u7684\u89e6\u6478,\u6240\u4ee5\u7184\u5c4f\u4e5f\u6309\u300c\u9501\u5c4f\u300d\u5904\u7406\u3002
 */
class DeviceStateWatcher(
    context: Context,
    private val topTaskId: (displayId: Int) -> Int,
) {
    private val appContext = context.applicationContext
    private val power = appContext.getSystemService(PowerManager::class.java)
    private val keyguard = appContext.getSystemService(KeyguardManager::class.java)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val lock = LockState({ LockState.Reading(power.isInteractive, keyguard.isKeyguardLocked, keyguard.isDeviceLocked) }, scope)
    val locked: StateFlow<Boolean> = lock.locked

    // \u53ea\u7528\u5e7f\u64ad\u5f53\u4f5c\u300c\u8be5\u91cd\u65b0\u770b\u4e00\u773c\u300d\u7684\u4fe1\u53f7,\u72b6\u6001\u672c\u8eab\u6bcf\u6b21\u90fd\u4ece\u7cfb\u7edf\u8bfb,\u4e0d\u9760\u5e7f\u64ad\u987a\u5e8f\u63a8\u65ad
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            lock.refresh()
        }
    }

    init {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            appContext.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            appContext.registerReceiver(receiver, filter)
        }
        lock.refresh() // \u6ce8\u518c\u524d\u540e\u4e4b\u95f4\u7684\u53d8\u5316
    }

    /**
     * \u8f6e\u8be2\u4e24\u5757\u5c4f\u6700\u4e0a\u9762\u7684\u4efb\u52a1:[taskId] \u4e0d\u5728\u865a\u62df\u5c4f\u6700\u4e0a\u9762\u3001\u5374\u5728\u4e3b\u5c4f\u6700\u4e0a\u9762,\u5c31\u662f\u88ab\u7528\u6237\u632a\u8d70\u4e86\u3002
     * \u6bcf\u6b21\u300c\u632a\u8d70\u300d\u53ea\u53d1\u4e00\u6b21,\u632a\u56de\u6765\u540e\u518d\u88ab\u632a\u8d70\u4f1a\u518d\u53d1\u3002\u67e5\u8be2\u5931\u8d25(shell \u65ad\u5f00)\u65f6\u8df3\u8fc7\u8fd9\u4e00\u8f6e\u3002
     */
    fun taskMovedAway(displayId: Int, taskId: Int): Flow<Unit> = flow {
        var away = false
        while (true) {
            val now = runCatching {
                isMovedAway(topTaskId(displayId), topTaskId(Display.DEFAULT_DISPLAY), taskId)
            }.getOrNull()
            if (now != null) {
                if (now && !away) emit(Unit)
                away = now
            }
            delay(POLL_MS)
        }
    }

    /** \u672c\u8fdb\u7a0b\u521a\u5b8c\u6210\u5524\u9192/\u89e3\u9501\u540e\u7acb\u523b\u91cd\u8bfb\uff0c\u4e0d\u7b49\u4e0b\u4e00\u6761\u7cfb\u7edf\u5e7f\u64ad\u3002 */
    fun refresh() = lock.refresh()

    fun close() {
        runCatching { appContext.unregisterReceiver(receiver) }
        scope.cancel()
    }

    companion object {
        const val POLL_MS = 500L

        internal fun isMovedAway(agentTop: Int, mainTop: Int, taskId: Int) =
            taskId >= 0 && agentTop != taskId && mainTop == taskId
    }
}

/**
 * \u4e3b\u5c4f\u662f\u5426\u4e0d\u53ef\u64cd\u4f5c(\u7184\u5c4f\u6216\u9501\u5c4f)\u3002\u5e7f\u64ad\u6765\u4e86\u91cd\u8bfb\u4e00\u6b21;\u4f46\u89e3\u9501\u65f6\u7cfb\u7edf\u5148\u53d1 USER_PRESENT,
 * [android.app.KeyguardManager.isKeyguardLocked] \u8981\u7b49\u9501\u5c4f\u754c\u9762\u771f\u7684\u9000\u4e0b\u53bb\u624d\u53d8,\u8fd9\u4e00\u523b\u8bfb\u5230\u7684\u8fd8\u662f\u300c\u9501\u7740\u300d,
 * \u4e4b\u540e\u4e0d\u4f1a\u518d\u6709\u5e7f\u64ad\u3002\u6240\u4ee5\u53ea\u8981\u6709\u4eba\u5728\u770b\u8fd9\u4efd\u72b6\u6001\u3001\u4e14\u4e0a\u4e00\u6b21\u8bfb\u5230\u7684\u8fd8\u662f\u300c\u9501\u7740\u300d(\u7184\u5c4f\u4e5f\u662f\u9501\u7740\u7684\u4e00\u79cd),
 * \u5c31\u6bcf [DeviceStateWatcher.POLL_MS] \u91cd\u8bfb\u4e00\u6b21,\u76f4\u5230\u8bfb\u5230\u89e3\u9501\u3002\u7184\u5c4f\u671f\u95f4\u540c\u6837\u91cd\u8bfb:SCREEN_ON / USER_PRESENT
 * \u5728\u90e8\u5206 ROM \u4e0a\u4f1a\u6f0f\u53d1,\u82e5\u53ea\u7b49\u5e7f\u64ad,\u4eae\u5c4f\u89e3\u9501\u540e\u6ca1\u6709\u4efb\u4f55\u4e8b\u4ef6\u89e6\u53d1\u91cd\u8bfb,\u4efb\u52a1\u5c31\u6c38\u8fdc\u505c\u5728\u300c\u7b49\u4f60\u89e3\u9501\u624b\u673a\u300d(#638)\u3002
 * \u8f6e\u8be2\u7684\u5224\u636e\u7528 [Reading.locked](= \u7184\u5c4f\u6216 deviceLocked),\u800c\u4e0d\u662f keyguardLocked:\u90e8\u5206 ROM \u4e0a\u9501\u5c4f\u754c\u9762
 * \u5148\u4e8e\u8bbe\u5907\u89e3\u9501\u72b6\u6001\u9000\u4e0b\u53bb(keyguardLocked \u5df2\u53d8 false\u3001deviceLocked \u4ecd true),\u82e5\u53ea\u770b keyguardLocked \u4f1a\u63d0\u524d\u505c\u8f6e\u8be2,
 * \u4efb\u52a1\u5c31\u5361\u5728\u300c\u7b49\u4f60\u89e3\u9501\u624b\u673a\u300d(#590 / #627)\u3002
 */
internal class LockState(private val read: () -> Reading, scope: CoroutineScope) {
    data class Reading(val interactive: Boolean, val keyguardLocked: Boolean, val deviceLocked: Boolean) {
        /**
         * \u9501\u5c4f\u5224\u5b9a\u7528 [android.app.KeyguardManager.isDeviceLocked](\u8bbe\u5907\u662f\u5426\u771f\u88ab PIN/\u56fe\u6848/\u5bc6\u7801\u9501\u7740),
         * \u800c\u4e0d\u662f [android.app.KeyguardManager.isKeyguardLocked]\u3002\u540e\u8005\u5728\u90e8\u5206 ROM(\u5982 HyperOS)\u89e3\u9501\u540e\u4ecd\u4f1a\u62a5 true,
         * \u5bfc\u81f4\u4efb\u52a1\u4e00\u76f4\u505c\u5728\u300c\u7b49\u4f60\u89e3\u9501\u624b\u673a\u300d(#590)\u3002\u6ed1\u52a8\u89e3\u9501(\u65e0\u51ed\u636e)\u4e0d\u7b97\u300c\u9501\u7740\u300d,\u4efb\u52a1\u53ef\u4ee5\u81ea\u5df1\u6ed1\u5f00\u3002
         * [keyguardLocked] \u4ecd\u4fdd\u7559,\u53ea\u7528\u4e8e\u5224\u65ad\u9501\u5c4f\u754c\u9762\u662f\u5426\u8fd8\u5728\u9000\u4e0b\u53bb(\u8981\u4e0d\u8981\u7ee7\u7eed\u8f6e\u8be2\u91cd\u8bfb)\u3002
         */
        val locked get() = !interactive || deviceLocked
    }

    @Volatile private var last = read()
    private val _locked = MutableStateFlow(last.locked)
    val locked: StateFlow<Boolean> = _locked.asStateFlow()

    fun refresh() {
        last = read()
        _locked.value = last.locked
    }

    init {
        scope.launch {
            _locked.subscriptionCount.map { it > 0 }.distinctUntilChanged().collectLatest { watched ->
                if (watched) {
                    refresh() // \u8ba2\u9605\u521a\u5f00\u59cb\u5c31\u91cd\u8bfb\u4e00\u6b21,\u522b\u8ba9\u505c\u66f4\u7684\u65e7\u503c(\u6f0f\u6389\u7684\u4eae\u5c4f/\u89e3\u9501)\u591a\u6d3b\u4e00\u4e2a\u8f6e\u8be2\u5468\u671f
                    while (watched) {
                        delay(DeviceStateWatcher.POLL_MS)
                        if (last.locked) refresh()
                    }
                }
            }
        }
    }
}
