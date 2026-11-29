package com.orbit.assistant.cap.sandbox

import android.content.Context
import android.content.Intent
import android.util.Log
import com.orbit.assistant.core.cap.sandbox.SandboxStatus
import com.orbit.assistant.sandbox.SandboxService
import com.orbit.assistant.settings.FeatureFlags
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * \u5728\u540e\u53f0\u51c6\u5907\u8fd0\u884c\u73af\u5883:App \u542f\u52a8\u65f6\u3001Orbit \u5347\u7ea7\u540e\u3001\u91cd\u7f6e\u540e\u3001\u4efb\u52a1\u8981\u7528\u800c\u8fd8\u6ca1\u51c6\u5907\u597d\u65f6\u3002
 * \u5bf9\u7528\u6237\u4e0d\u53ef\u89c1,\u53ea\u5728\u51c6\u5907\u671f\u95f4\u6709\u4e00\u6761\u4f4e\u4f18\u5148\u7ea7\u7684\u4e2d\u6027\u901a\u77e5([SandboxForeground])\u3002\u4e0d\u8054\u7f51\u3002
 */
object RuntimePreparer {
    private const val TAG = "RuntimePreparer"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var job: Job? = null
    /** \u8fd9\u4e2a\u8fdb\u7a0b\u91cc\u51c6\u5907\u5931\u8d25\u8fc7:App \u542f\u52a8\u65f6\u4e0d\u518d\u81ea\u52a8\u91cd\u8bd5,\u4efb\u52a1\u8981\u7528\u65f6([ensure] \u7684 retryFailed)\u624d\u518d\u8bd5\u3002 */
    @Volatile private var failed = false

    /** \u6b63\u5728\u8fdb\u884c\u7684\u51c6\u5907;\u6ca1\u6709\u4e3a null\u3002 */
    val current: Job? get() = job?.takeIf { it.isActive }

    /** \u9700\u8981\u51c6\u5907\u5c31\u5f00\u59cb,\u8fd4\u56de\u8fd9\u6b21\u51c6\u5907(\u5df2\u5728\u51c6\u5907\u5c31\u8fd4\u56de\u90a3\u4e00\u4e2a);\u4e0d\u9700\u8981\u8fd4\u56de null\u3002 */
    @Synchronized
    fun ensure(context: Context, retryFailed: Boolean = false): Job? {
        if (FeatureFlags.get(context).quitRequested()) return null
        current?.let { return it }
        val app = context.applicationContext
        val state = SandboxState.get(app)
        if (!needsWork(state.status.value, state.installedVersion, BundledRuntime.VERSION, skipBroken = failed && !retryFailed)) return null
        val j = scope.launch {
            try {
                RootfsInstaller.create(app).install { _, _ -> }
                failed = false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failed = true
                Log.w(TAG, "runtime preparation failed", e)
            }
        }
        job = j
        // \u524d\u53f0\u670d\u52a1\u8ba9\u8fdb\u7a0b\u5728\u51c6\u5907\u671f\u95f4\u4e0d\u88ab\u56de\u6536,\u5e76\u663e\u793a\u4e2d\u6027\u901a\u77e5;\u540e\u53f0\u65f6\u7cfb\u7edf\u4e0d\u8ba9\u542f\u52a8\u524d\u53f0\u670d\u52a1,\u5c31\u53ea\u5728\u8fdb\u7a0b\u91cc\u51c6\u5907
        try {
            SandboxForeground.start(app)
        } catch (e: Exception) {
            Log.i(TAG, "preparing without the foreground notification: $e")
        }
        return j
    }

    /** \u5b8c\u5168\u9000\u51fa:\u53d6\u6d88\u89e3\u5305\u5e76\u64a4\u6389\u51c6\u5907\u901a\u77e5;\u8fdb\u5ea6\u6587\u4ef6\u4ecd\u7531\u5b89\u88c5\u5668\u6309\u539f\u5b50\u5199\u5165\u89c4\u5219\u4fdd\u7559,\u4e0b\u6b21\u6253\u5f00\u53ef\u91cd\u65b0\u51c6\u5907\u3002 */
    @Synchronized
    fun stop(context: Context) {
        job?.cancel()
        job = null
        context.applicationContext.stopService(Intent(context.applicationContext, SandboxService::class.java))
    }

    /** \u8981\u4e0d\u8981\u51c6\u5907:\u6ca1\u88c5\u3001\u88c5\u4e86\u65e7\u7248\u672c(Orbit \u5347\u7ea7\u4e86)\u3001\u51fa\u8fc7\u9519(\u9664\u975e [skipBroken])\u3002\u4e0d\u652f\u6301\u6216\u6b63\u5728\u8fdb\u884c\u7684\u4e0d\u52a8\u3002 */
    internal fun needsWork(status: SandboxStatus, installed: String?, bundled: String, skipBroken: Boolean): Boolean = when (status) {
        is SandboxStatus.Unsupported, is SandboxStatus.Installing -> false
        is SandboxStatus.Ready -> installed != bundled
        SandboxStatus.NotInstalled -> true
        is SandboxStatus.Broken -> !skipBroken
    }
}
