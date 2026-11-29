package com.orbit.assistant.cap.phone.shell

import android.annotation.SuppressLint
import android.os.Binder
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Parcel
import android.os.SystemClock
import android.util.Log
import java.util.concurrent.atomic.AtomicBoolean

/**
 * \u5185\u7f6e\u52a9\u624b\u91cc\u76ef\u7740\u4e3b\u5c4f\u7684\u90a3\u4e00\u4efd:Agent \u7684\u52a8\u4f5c\u524d\u540e\u4e00\u5c0f\u6bb5\u65f6\u95f4\u91cc,\u4e3b\u5c4f\u6700\u4e0a\u9762\u6362\u4e86\u54ea\u4e9b\u4efb\u52a1([MainScreenLog])\u3002
 * App \u4e0d\u662f\u4ece\u81ea\u5df1\u5728 Orbit \u5c4f\u4e0a\u7684\u9875\u9762\u3001\u800c\u662f\u4ece\u540e\u53f0(\u670d\u52a1\u3001\u901a\u77e5\u7684\u8df3\u8f6c\u3001\u7cfb\u7edf\u7684\u9009\u62e9\u5668)\u6253\u5f00\u53e6\u4e00\u4e2a App \u65f6,\u7cfb\u7edf\u628a\u5b83\u653e\u5230\u4e3b\u5c4f;
 * Orbit \u4e00\u4fa7\u636e\u8fd9\u4efd\u8bb0\u5f55\u8ba4\u51fa\u6765\u3001\u632a\u56de\u53bb\u3002
 *
 * \u4efb\u52a1\u4e00\u53d8\u5c31\u770b\u4e00\u6b21:\u5411\u7cfb\u7edf\u767b\u8bb0\u4efb\u52a1\u6808\u7684\u76d1\u542c(ITaskStackListener,shell \u6709\u7ba1\u7406\u4efb\u52a1\u7684\u6743\u9650),
 * \u76d1\u542c\u53ea\u5f53\u300c\u53d8\u4e86\u300d\u7684\u4fe1\u53f7\u7528,\u4e0d\u89e3\u6790\u53c2\u6570(\u5404\u7248\u672c\u7684\u65b9\u6cd5\u987a\u5e8f\u4e0d\u540c),\u6536\u5230\u5c31\u91cd\u770b\u4e00\u904d\u4efb\u52a1\u5217\u8868;
 * \u767b\u8bb0\u4e0d\u4e0a\u65f6\u9000\u56de\u5728\u76ef\u7740\u7684\u90a3\u6bb5\u65f6\u95f4\u91cc\u6bcf [POLL_MS] \u770b\u4e00\u6b21\u3002\u67e5\u8be2\u65f6([arrivals])\u518d\u5f53\u573a\u770b\u4e00\u6b21,\u4e0d\u6f0f\u6700\u540e\u7684\u6837\u5b50\u3002
 * \u4e0d\u5728\u76ef\u7740\u7684\u65f6\u5019\u4e0d\u770b\u4efb\u52a1\u5217\u8868\u3002
 */
internal class MainScreenWatch(
    private val taskManager: () -> Any,
    /** \u6b64\u523b\u6240\u6709\u5c4f\u4e0a\u7684\u4efb\u52a1,\u6309\u6700\u8fd1\u4f7f\u7528\u6392\u3002 */
    private val tasks: () -> List<MainScreenLog.Task>,
) {
    private val log = MainScreenLog()
    private val thread = HandlerThread("orbit-main-watch").apply { start() }
    private val handler = Handler(thread.looper)
    /** \u76ef\u5230\u4ec0\u4e48\u65f6\u5019(uptimeMillis)\u3002 */
    @Volatile private var until = 0L
    /** \u4efb\u52a1\u6808\u76d1\u542c\u767b\u8bb0\u4e0a\u4e86\u4e3a true,\u767b\u8bb0\u4e0d\u4e0a\u4e3a false,\u8fd8\u6ca1\u8bd5\u8fc7\u4e3a null\u3002 */
    @Volatile private var listening: Boolean? = null
    private val queued = AtomicBoolean(false)
    private val polling = AtomicBoolean(false)
    private val signal = StackSignal()

    /** \u4ece\u73b0\u5728\u8d77\u76ef [windowMs];\u8fd4\u56de\u6b64\u523b\u4e3b\u5c4f\u6700\u4e0a\u9762\u7684\u4efb\u52a1(\u6ca1\u6709\u4e3a -1)\u3002 */
    fun watch(windowMs: Int): Int {
        val now = SystemClock.uptimeMillis()
        val top = synchronized(log) {
            scanLocked(now, record = now < until)
            until = maxOf(until, now + windowMs.coerceIn(0, MAX_WINDOW_MS))
            log.topTaskId
        }
        if (listening == null) listening = register()
        if (listening == false && polling.compareAndSet(false, true)) handler.post(::poll)
        return top
    }

    /**
     * [since] \u4e4b\u540e\u4e3b\u5c4f\u5192\u5230\u6700\u4e0a\u9762\u7684\u4efb\u52a1,\u5148\u540e\u6392;\u6bcf\u6761\u53e6\u5e26\u6b64\u523b\u5b83\u5728\u54ea\u5757\u5c4f(\u4e0d\u5728\u4e86\u4e3a -1),\u548c\u8fd9\u4efd\u8bb0\u5f55\u662f\u9760\u76d1\u542c\u8fd8\u662f\u8f6e\u8be2\u5f97\u6765\u7684\u3002
     * \u5b57\u6bb5\u89c1 [toBundle]\u3002
     */
    fun arrivals(since: Long): Bundle = synchronized(log) {
        val now = SystemClock.uptimeMillis()
        if (now < until + GRACE_MS) scanLocked(now, record = true)
        toBundle(log.since(since), log::displayOf, listening == true)
    }

    fun close() {
        if (listening == true) runCatching {
            taskManager().javaClass.methods.first { it.name == "unregisterTaskStackListener" }.invoke(taskManager(), listener())
        }
        listening = null
        thread.quitSafely()
    }

    private fun scanLocked(now: Long, record: Boolean) {
        val list = try { tasks() } catch (t: Throwable) { Log.w(TAG, "cannot list tasks", t); return }
        log.scan(list, now, record)
    }

    private fun scan() {
        val now = SystemClock.uptimeMillis()
        if (now >= until) return
        synchronized(log) { scanLocked(now, record = true) }
    }

    /** \u4efb\u52a1\u6808\u53d8\u4e86:\u5408\u5e76\u4e00\u4e0b\u518d\u770b,\u4e00\u8fde\u4e32\u53d8\u5316\u53ea\u770b\u4e00\u6b21\u3002 */
    private fun onSignal() {
        if (SystemClock.uptimeMillis() >= until) return
        if (queued.compareAndSet(false, true)) handler.postDelayed({ queued.set(false); scan() }, COALESCE_MS)
    }

    private fun poll() {
        if (SystemClock.uptimeMillis() >= until) { polling.set(false); return }
        scan()
        handler.postDelayed(::poll, POLL_MS)
    }

    @SuppressLint("PrivateApi")
    private fun listener(): Any =
        Class.forName("android.app.ITaskStackListener\$Stub").getMethod("asInterface", IBinder::class.java).invoke(null, signal)!!

    private fun register(): Boolean = try {
        val am = taskManager()
        am.javaClass.methods.first { it.name == "registerTaskStackListener" && it.parameterTypes.size == 1 }.invoke(am, listener())
        Log.i(TAG, "task stack listener registered")
        true
    } catch (t: Throwable) {
        Log.w(TAG, "task stack listener unavailable, polling instead", t)
        false
    }

    /**
     * \u7cfb\u7edf\u6309 ITaskStackListener \u7684\u63a5\u53e3\u56de\u8c03\u8fc7\u6765\u7684 Binder\u3002\u53ea\u8ba4\u300c\u6765\u4e86\u4e00\u6b21\u56de\u8c03\u300d,\u4e0d\u8bfb\u53c2\u6570;
     * \u8fd9\u4e9b\u56de\u8c03\u90fd\u662f\u5355\u5411\u7684,\u4e0d\u7528\u56de\u8bdd\u3002\u63cf\u8ff0\u7b26\u7167\u63a5\u53e3\u7684\u540d\u5b57\u586b,\u7cfb\u7edf\u90a3\u8fb9\u6309\u5b83\u5305\u88c5\u3002
     */
    private inner class StackSignal : Binder() {
        init { attachInterface(null, DESCRIPTOR) }

        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code in FIRST_CALL_TRANSACTION..LAST_CALL_TRANSACTION) {
                onSignal()
                return true
            }
            return super.onTransact(code, data, reply, flags)
        }
    }

    companion object {
        private const val TAG = "OrbitShell"
        private const val DESCRIPTOR = "android.app.ITaskStackListener"
        const val POLL_MS = 100L
        private const val COALESCE_MS = 30L
        /** \u7a97\u53e3\u8fc7\u4e86\u4e4b\u540e\u518d\u67e5,\u4ecd\u5f53\u573a\u770b\u4e00\u6b21:Orbit \u90a3\u8fb9\u5224\u5b8c\u8981\u4e00\u70b9\u65f6\u95f4\u3002 */
        private const val GRACE_MS = 2_000L
        private const val MAX_WINDOW_MS = 30_000

        const val KEY_TASK = "task"
        const val KEY_PACKAGE = "package"
        const val KEY_USER = "user"
        const val KEY_AT = "at"
        const val KEY_FROM = "from"
        const val KEY_SAME_TASK = "sameTask"
        const val KEY_STANDARD = "standard"
        const val KEY_ACTIVITY = "activity"
        const val KEY_NOW = "now"
        const val KEY_LISTENING = "listening"

        /** \u4e00\u7ec4\u8bb0\u5f55\u6253\u6210\u5e73\u884c\u7684\u6570\u7ec4(Bundle \u91cc\u6ca1\u6709\u5bf9\u8c61\u5217\u8868);[now] \u662f\u4efb\u52a1\u6b64\u523b\u5728\u54ea\u5757\u5c4f\u3002 */
        fun toBundle(list: List<MainScreenLog.Arrival>, now: (Int) -> Int, listening: Boolean): Bundle = Bundle().apply {
            putIntArray(KEY_TASK, list.map { it.taskId }.toIntArray())
            putStringArray(KEY_PACKAGE, list.map { it.packageName }.toTypedArray())
            putIntArray(KEY_USER, list.map { it.userId }.toIntArray())
            putLongArray(KEY_AT, list.map { it.at }.toLongArray())
            putIntArray(KEY_FROM, list.map { it.from }.toIntArray())
            putBooleanArray(KEY_SAME_TASK, list.map { it.sameTask }.toBooleanArray())
            putBooleanArray(KEY_STANDARD, list.map { it.standard }.toBooleanArray())
            putStringArray(KEY_ACTIVITY, list.map { it.topActivity }.toTypedArray())
            putIntArray(KEY_NOW, list.map { now(it.taskId) }.toIntArray())
            putBoolean(KEY_LISTENING, listening)
        }
    }
}
