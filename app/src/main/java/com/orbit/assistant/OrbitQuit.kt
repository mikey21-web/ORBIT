package com.orbit.assistant

import android.app.Activity
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.Process
import com.orbit.assistant.OrbitApp
import com.orbit.assistant.calls.CallStandbyRecoveryJob
import com.orbit.assistant.cap.sandbox.RuntimePreparer
import com.orbit.assistant.mcp.McpService
import com.orbit.assistant.sandbox.SandboxService
import com.orbit.assistant.settings.ChatGptSignInService
import com.orbit.assistant.settings.FeatureFlags
import com.orbit.assistant.task.TaskService
import com.orbit.assistant.task.TriggerRuntime
import com.orbit.assistant.wechat.WechatService

/**
 * \u5b8c\u5168\u9000\u51fa Orbit:\u7528\u6237\u6ed1\u6389\u754c\u9762\u3001\u6216\u8fdb\u7a0b\u88ab\u7cfb\u7edf\u56de\u6536\u65f6,\u65e0\u969c\u788d\u670d\u52a1\u8fd8\u5f00\u7740,\u60ac\u6d6e\u80f6\u56ca\u548c\u540e\u53f0\u4efb\u52a1\u4f1a\u4e00\u76f4\u5728\u3002
 * \u8fd9\u91cc\u7531\u7528\u6237\u660e\u786e\u70b9\u300c\u9000\u51fa\u300d\u6765\u505a\u4e00\u6b21\u771f\u6b63\u7684\u9000\u51fa:
 * \u8bb0\u4e0b\u9000\u51fa\u6807\u8bb0([FeatureFlags.quitRequested]),\u6536\u8d77\u6d6e\u5c42,\u505c\u6389\u4efb\u52a1\u3001\u7535\u8111\u8fde\u63a5\u548c\u51e0\u4e2a\u524d\u53f0\u670d\u52a1,\u6536\u6389\u901a\u77e5,\u6700\u540e\u7ed3\u675f\u8fdb\u7a0b\u3002
 * \u65e0\u969c\u788d\u670d\u52a1\u672c\u8eab\u4e0d\u5173(\u90a3\u662f\u7528\u6237\u81ea\u5df1\u7684\u7cfb\u7edf\u8bbe\u7f6e,\u4e0b\u6b21\u6253\u5f00 Orbit \u8fd8\u8981\u7528);\u7cfb\u7edf\u628a\u5b83\u91cd\u65b0\u7ed1\u8d77\u6765\u65f6,\u8fdb\u7a0b\u6309\u9000\u51fa\u6807\u8bb0\u5b89\u9759\u5730\u5f85\u7740,
 * \u4e0d\u753b\u80f6\u56ca\u3001\u4e0d\u8865\u8d77\u7535\u8111\u8fde\u63a5\u3001\u4e5f\u4e0d\u66ff\u7528\u6237\u6062\u590d,\u76f4\u5230\u7528\u6237\u81ea\u5df1\u6253\u5f00 Orbit([resume])\u3002
 */
object OrbitQuit {
    private val handler = Handler(Looper.getMainLooper())
    private var exit: Runnable? = null

    /**
     * \u4ece\u8fd9\u91cc\u9000\u51fa\u3002\u754c\u9762\u5728\u524d\u53f0\u65f6\u4f20 Activity(\u987a\u5e26\u5173\u6389\u8fd9\u4e00\u5c4f);\u60ac\u6d6e\u80f6\u56ca\u7b49\u6ca1\u6709\u754c\u9762\u7684\u5730\u65b9\u4f20\u5e94\u7528\u4e0a\u4e0b\u6587\u3002
     * \u5148\u7acb\u523b\u6536\u8d77\u80f6\u56ca\u3001\u505c\u670d\u52a1,\u8fc7 [EXIT_DELAY_MS] \u518d\u6e05\u4e00\u904d\u901a\u77e5\u5e76\u7ed3\u675f\u8fdb\u7a0b,\u7559\u4e00\u70b9\u65f6\u95f4\u8ba9\u670d\u52a1\u505c\u4e0b\u6765\u7684\u5584\u540e\u505a\u5b8c
     * (\u4efb\u52a1\u670d\u52a1\u9500\u6bc1\u65f6\u4f1a\u6807\u4e2d\u65ad\u3001\u5173\u6389\u7559\u5728\u540e\u53f0\u7684\u90a3\u4e00\u9875)\u3002
     */
    fun quit(context: Context) {
        val app = context.applicationContext as OrbitApp
        FeatureFlags.get(app).setQuitRequested(true)
        // \u6d6e\u5c42\u6302\u5728\u65e0\u969c\u788d\u670d\u52a1\u4e0a,\u8fdb\u7a0b\u7ed3\u675f\u524d\u4e5f\u53ef\u80fd\u8fd8\u6d3b\u7740:\u5148\u5f53\u573a\u62c6\u6389,\u522b\u7b49\u8fdb\u7a0b
        runCatching { app.capsule.stopNow() }
        // \u5148\u64a4\u6389\u7cfb\u7edf\u95f9\u949f\u548c\u8fdb\u7a0b\u5185\u7684\u957f\u4efb\u52a1,\u518d\u505c\u524d\u53f0\u670d\u52a1;\u670d\u52a1\u88ab\u7cfb\u7edf\u91cd\u4ea4\u542f\u52a8\u8bf7\u6c42\u65f6\u4e5f\u4f1a\u6309\u9000\u51fa\u6807\u8bb0\u62d2\u7edd\u5de5\u4f5c
        runCatching { TriggerRuntime.suspendAlarms(app) }
        // \u6765\u7535\u5f85\u547d\u7684\u5468\u671f\u68c0\u67e5\u4e00\u5e76\u64a4\u6389;\u91cd\u65b0\u6253\u5f00 Orbit \u65f6\u6309\u539f\u6388\u6743\u518d\u6392\u4e0a
        CallStandbyRecoveryJob.reconcile(app, authorized = false)
        runCatching { RuntimePreparer.stop(app) }
        runCatching { app.wechat.stop() }
        // \u4e3b\u52a8\u80fd\u529b\u5f00\u7740\u65f6\u4e0d\u518d\u8bfb\u901a\u77e5:\u8bf7\u7cfb\u7edf\u89e3\u7ed1\u76d1\u542c,\u514d\u5f97\u7cfb\u7edf\u4e3a\u4e86\u5b83\u628a\u8fdb\u7a0b\u53c8\u62c9\u8d77\u6765
        runCatching { if (FeatureFlags.get(app).proactive()) app.proactive.pause() }
        runCatching { app.mcp.stopServer() }
        runCatching { app.chatGptSignIn.cancel() }
        runCatching { app.stopService(Intent(app, TaskService::class.java)) }
        runCatching { app.stopService(Intent(app, McpService::class.java)) }
        runCatching { app.stopService(Intent(app, WechatService::class.java)) }
        runCatching { app.stopService(Intent(app, SandboxService::class.java)) }
        runCatching { app.stopService(Intent(app, ChatGptSignInService::class.java)) }
        (context as? Activity)?.finishAndRemoveTask()
        runCatching { app.getSystemService(NotificationManager::class.java)?.cancelAll() }
        scheduleExit(app)
    }

    /**
     * \u7528\u6237\u53c8\u6253\u5f00\u4e86 Orbit:\u64a4\u6389\u8fd8\u6ca1\u6267\u884c\u7684\u9000\u51fa,\u6e05\u6389\u9000\u51fa\u6807\u8bb0,\u8ba9\u80f6\u56ca\u548c\u542f\u52a8\u65f6\u7565\u8fc7\u7684\u4e8b(\u6ca1\u7ed3\u675f\u7684\u8fd0\u884c\u7684\u5584\u540e\u3001
     * \u8fd0\u884c\u73af\u5883\u51c6\u5907)\u7167\u5e38\u3002\u8fdb\u7a0b\u5df2\u7ecf\u88ab\u7ed3\u675f\u3001\u7cfb\u7edf\u91cd\u65b0\u62c9\u8d77\u6765\u65f6\u8d70\u7684\u4e5f\u662f\u8fd9\u91cc\u3002
     */
    fun resume(context: Context) {
        exit?.let(handler::removeCallbacks)
        exit = null
        val app = context.applicationContext as OrbitApp
        val flags = FeatureFlags.get(app)
        if (!flags.quitRequested()) return
        flags.setQuitRequested(false)
        app.capsule.resume()
        app.resumeAfterQuit()
    }

    private fun scheduleExit(app: OrbitApp) {
        exit?.let(handler::removeCallbacks)
        val r = Runnable {
            exit = null
            // \u670d\u52a1\u505c\u4e0b\u6765\u65f6\u53ef\u80fd\u53c8\u53d1\u4e86\u4e00\u6761\u300c\u4efb\u52a1\u5df2\u4e2d\u65ad\u300d;\u6536\u5e72\u51c0\u518d\u8d70
            app.getSystemService(NotificationManager::class.java)?.cancelAll()
            Process.killProcess(Process.myPid())
        }
        exit = r
        handler.postDelayed(r, EXIT_DELAY_MS)
    }

    /** \u7ed9\u505c\u670d\u52a1\u3001\u5199\u5bf9\u8bdd\u7559\u4e00\u70b9\u65f6\u95f4;\u7528\u6237\u770b\u4e0a\u53bb\u662f\u70b9\u4e86\u5c31\u9000,\u4e0d\u4f1a\u6709\u660e\u663e\u505c\u987f\u3002 */
    private const val EXIT_DELAY_MS = 800L
}
