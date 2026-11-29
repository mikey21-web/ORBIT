package com.orbit.assistant.cap.phone.shell

import android.annotation.SuppressLint
import android.os.Binder
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Parcel
import android.util.Log

/**
 * \u53ea\u5728\u6709\u865a\u62df\u5c4f\u65f6\u76d1\u542c\u4efb\u52a1\u65b9\u5411\u3001\u7a97\u53e3\u5927\u5c0f\u53d8\u5316;\u4e0d\u8bfb\u5e94\u7528\u5185\u5bb9,\u4e0d\u6539\u53d8\u4efb\u52a1\u7126\u70b9\u3002
 * \u6ce8\u518c\u4e0d\u4e0a\u4efb\u52a1\u76d1\u542c\u65f6\u9000\u56de\u6bcf [POLL_MS] \u626b\u4e00\u6b21,\u53ea\u5728 [active](\u8fd8\u6709 Orbit \u7684\u5c4f)\u4e3a\u771f\u65f6\u626b;
 * \u5c4f\u653e\u5b8c\u540e\u7531 [close] \u505c\u4e0b,[active] \u53d8\u5047\u65f6\u8f6e\u8be2\u4e5f\u81ea\u5df1\u505c\u3002
 */
@SuppressLint("PrivateApi")
internal class DisplayOrientationWatch(
    private val taskManager: Any,
    private val active: () -> Boolean,
    private val onRequestedOrientation: (taskId: Int, orientation: Int) -> Unit = { _, _ -> },
    private val onTaskRemoved: (taskId: Int) -> Unit = {},
    private val sync: () -> Unit,
) {
    private val thread = HandlerThread("orbit-display-orientation").apply { start() }
    private val handler = Handler(thread.looper)
    @Volatile private var closed = false
    private val scan = CoalescedScan(
        schedule = { handler.postDelayed(it, 50) },
        cancel = { handler.removeCallbacks(it) },
        scan = { runCatching(sync).onFailure { Log.w("OrbitShell", "display orientation scan failed", it) } },
    )
    private val requestedOrientationTransactions = setOfNotNull(
        transactionCode("onActivityRequestedOrientationChanged"),
        transactionCode("onTaskRequestedOrientationChanged"),
    )
    private val taskRemovedTransaction = transactionCode("onTaskRemoved")
    private val signal = object : Binder() {
        init { attachInterface(null, TASK_LISTENER) }
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code in requestedOrientationTransactions) {
                runCatching {
                    data.enforceInterface(TASK_LISTENER)
                    onRequestedOrientation(data.readInt(), data.readInt())
                }.onFailure { Log.w("OrbitShell", "display orientation callback rejected", it) }
                scan.request()
                return true
            }
            if (code == taskRemovedTransaction) {
                runCatching {
                    data.enforceInterface(TASK_LISTENER)
                    onTaskRemoved(data.readInt())
                }.onFailure { Log.w("OrbitShell", "task removal callback rejected", it) }
                scan.request()
                return true
            }
            if (code in FIRST_CALL_TRANSACTION..LAST_CALL_TRANSACTION) {
                scan.request()
                return true
            }
            return super.onTransact(code, data, reply, flags)
        }
    }
    private val listener = runCatching {
        Class.forName("android.app.ITaskStackListener\$Stub")
            .getMethod("asInterface", IBinder::class.java).invoke(null, signal)
    }.getOrNull()
    private val listening = listener != null && runCatching {
        taskManager.javaClass.methods.first { it.name == "registerTaskStackListener" }.invoke(taskManager, listener)
    }.isSuccess
    private val poll = object : Runnable {
        override fun run() {
            if (closed || !active()) return
            scan.request()
            handler.postDelayed(this, POLL_MS)
        }
    }

    init { if (listening) scan.request() else handler.post(poll) }

    fun close() {
        closed = true
        scan.close()
        if (listening) runCatching {
            taskManager.javaClass.methods.first { it.name == "unregisterTaskStackListener" }.invoke(taskManager, listener)
        }
        handler.removeCallbacksAndMessages(null)
        thread.quitSafely()
    }

    private companion object {
        const val POLL_MS = 500L
        const val TASK_LISTENER = "android.app.ITaskStackListener"

        fun transactionCode(callback: String): Int? = runCatching {
            Class.forName("android.app.ITaskStackListener\$Stub")
                .getDeclaredField("TRANSACTION_$callback").apply { isAccessible = true }.getInt(null)
        }.getOrNull()
    }
}
