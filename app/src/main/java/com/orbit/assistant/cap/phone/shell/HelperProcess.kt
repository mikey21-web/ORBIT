package com.orbit.assistant.cap.phone.shell

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.AttributionSource
import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.ProviderInfo
import android.os.Binder
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.Process
import android.util.Log
import com.orbit.assistant.core.device.shell.HelperHandoff
import com.orbit.assistant.core.device.shell.HelperRestorePolicy
import com.orbit.assistant.core.device.shell.PermissionCommands
import com.orbit.assistant.core.device.shell.RestoreCommands
import com.orbit.assistant.core.device.shell.RestoreWish
import java.io.File
import java.lang.reflect.Proxy
import kotlin.system.exitProcess

/**
 * \u5185\u7f6e\u52a9\u624b\u8fdb\u7a0b\u7684\u5165\u53e3\u3002Orbit \u7ecf\u672c\u673a\u65e0\u7ebf\u8c03\u8bd5(adbd \u7684 exec: \u670d\u52a1)\u4ee5 shell \u8eab\u4efd\u542f\u52a8\u5b83:
 * `CLASSPATH=<base.apk> app_process /system/bin --nice-name=<\u5305\u540d>:helper com.orbit.assistant.shell.HelperMain <\u5305\u540d> <Orbit \u7684 uid> <\u7b7e\u540d\u6307\u7eb9>`,
 * \u4e00\u6b21\u6027\u53e3\u4ee4\u4ece\u6807\u51c6\u8f93\u5165\u8bfb\u4e00\u884c(\u89c1 [HelperHandoff.command])\u3002\u7535\u8111\u7ecf USB \u8c03\u8bd5\u8dd1\u300c\u7528\u7535\u8111\u542f\u52a8\u300d\u811a\u672c\u65f6\u8d77\u7684\u4e5f\u662f\u5b83,\u547d\u4ee4\u548c\u53c2\u6570\u76f8\u540c
 * (\u89c1 [HelperHandoff.usbScript]);\u5df2 root \u7684\u624b\u673a\u4e0a\u7ecf `su 2000 -c` \u4ee5 shell \u8eab\u4efd\u8d77\u7684\u4e5f\u662f\u5b83(\u89c1 [HelperHandoff.rootCommand])\u3002
 *
 * \u7279\u6743\u903b\u8f91\u5168\u5728 [ShellService];\u8fd9\u91cc\u53ea\u8d1f\u8d23\u628a\u5b83\u7684 Binder \u4ea4\u7ed9 Orbit,\u5e76\u4e14\u5728 Orbit \u8fdb\u7a0b\u7ed3\u675f\u540e\u4e0d\u9000\u51fa:
 * \u64a4\u6389 Orbit \u7559\u4e0b\u7684\u6539\u52a8,\u7b49 Orbit \u518d\u8d77\u6765\u65f6\u91cd\u65b0\u4ea4\u63a5\u3002Orbit \u6b7b\u540e\u4e00\u4f1a\u513f\u8fd8\u6ca1\u56de\u6765\u3001\u800c\u5b83\u4ea4\u6765\u7684\u5fc3\u613f([RestoreWish])\u8981\u62c9\u8d77\u6765\u65f6,
 * \u628a\u5b83\u7684\u65e0\u969c\u788d\u670d\u52a1\u5199\u56de\u7cfb\u7edf\u5217\u8868,\u518d\u7ecf\u4ea4\u63a5\u7528\u7684 provider \u628a\u5b83\u7684\u8fdb\u7a0b\u62c9\u8d77\u6765(\u89c1 [HelperRestorePolicy])\u3002
 */
object HelperProcess {
    private const val TAG = "OrbitHelper"

    @JvmStatic
    fun main(args: Array<String>) {
        if (args.size < 3) {
            Log.e(TAG, "usage: HelperMain <package> <uid> <cert-sha256> (nonce on stdin)")
            exitProcess(2)
        }
        val packageName = args[0]
        val appUid = args[1].toIntOrNull() ?: exitProcess(2)
        val certPin = args[2]
        // \u8bfb\u5b8c\u5c31\u5173:\u6807\u51c6\u8f93\u5165\u53ea\u7528\u6765\u9012\u53e3\u4ee4
        val launchNonce = runCatching { System.`in`.bufferedReader().readLine()?.trim() }.getOrNull()
        runCatching { System.`in`.close() }
        if (launchNonce.isNullOrEmpty()) {
            Log.e(TAG, "no nonce on stdin")
            exitProcess(2)
        }
        // ShellContext \u81ea\u5efa ActivityThread \u65f6\u8981\u6709\u4e3b\u7ebf\u7a0b Looper
        Looper.prepareMainLooper()
        val service = ShellService(allowedUid = appUid)
        // \u4e0a\u6b21\u5728\u9759\u97f3\u4e2d\u88ab\u6740\u3001\u6ca1\u6765\u5f97\u53ca\u6062\u590d\u7684 App,\u5148\u628a\u58f0\u97f3\u8fd8\u56de\u53bb
        service.recoverMuted()
        val helper = Helper(service, packageName, appUid, certPin)
        helper.start(launchNonce)
        Looper.loop()
    }

    private class Helper(
        private val service: ShellService,
        private val packageName: String,
        private val appUid: Int,
        private val certPin: String,
    ) {
        private val context: Context = ShellContext.create()
        private val authority = HelperHandoff.authority(packageName)
        private val userId = appUid / PER_USER_RANGE
        /** \u4ea4\u63a5\u3001Orbit \u6b7b\u4ea1\u5904\u7406\u90fd\u6392\u5728\u8fd9\u4e00\u6761\u7ebf\u7a0b\u4e0a,\u5f7c\u6b64\u4e0d\u4ea4\u9519,\u4e5f\u4e0d\u5835\u4e3b\u7ebf\u7a0b\u3002 */
        private val worker = Handler(HandlerThread("helper-handoff").apply { start() }.looper)
        /** \u4e0b\u6b21\u4ea4\u63a5\u7528\u7684\u53e3\u4ee4(Orbit \u4e0a\u6b21\u6536\u4e0b\u65f6\u6362\u53d1\u7684)\u3002 */
        private var nonce: String? = null
        /** Orbit \u8fdb\u7a0b\u4ea4\u7ed9\u6211\u4eec\u7684\u4ee4\u724c;\u4e3a null \u8868\u793a Orbit \u73b0\u5728\u4e0d\u5728\u3002 */
        private var appToken: IBinder? = null
        private var retrying = false
        /** Orbit \u6700\u540e\u4ea4\u6765\u7684\u5fc3\u613f;\u52a9\u624b\u521a\u8d77\u6765\u65f6\u4ec0\u4e48\u90fd\u4e0d\u505a\u3002 */
        private var wish = RestoreWish.NONE
        private val restorePolicy = HelperRestorePolicy()
        /** \u6bcf\u6b21 Orbit \u6b7b\u53bb\u52a0\u4e00:\u7b49\u7684\u8fd9\u4e00\u4f1a\u513f\u91cc Orbit \u56de\u6765\u53c8\u6b7b\u4e86,\u524d\u4e00\u6b21\u7684\u7b49\u5f85\u4f5c\u5e9f\u3002 */
        private var deaths = 0

        init {
            service.onRestoreWish = { flags ->
                worker.post {
                    val next = RestoreWish.fromFlags(flags)
                    if (next != wish) Log.i(TAG, "restore wish: $next")
                    wish = next
                }
            }
        }

        fun start(launchNonce: String) = worker.post {
            when (deliver(launchNonce)) {
                Outcome.Accepted -> {
                    // Orbit \u6536\u4e0b\u4e86\u8fd9\u4e00\u4e2a:\u4e4b\u524d\u8d77\u7684(\u6216\u6b8b\u7559\u7684)\u52a9\u624b\u5b9e\u4f8b\u90fd\u8be5\u8d70\u4e86
                    killOtherInstances()
                    watchUid()
                }
                Outcome.Rejected -> exitProcess(0)
                Outcome.Failed -> exitProcess(1)
            }
        }

        private enum class Outcome { Accepted, Rejected, Failed }

        /** \u7ecf ActivityManager \u62ff Orbit \u7684 provider(\u540c `content call` \u7684\u505a\u6cd5),\u628a Binder \u548c\u81ea\u62a5\u7684 uid/pid \u4ea4\u8fc7\u53bb\u3002 */
        @SuppressLint("PrivateApi", "DiscouragedPrivateApi")
        private fun deliver(n: String?): Outcome {
            if (n == null) return Outcome.Rejected
            // \u5305\u540d\u548c uid \u53ef\u80fd\u88ab\u91cd\u88c5\u7684\u522b\u7684 App \u5360\u7528:\u7b7e\u540d\u5bf9\u4e0d\u4e0a\u5c31\u4e0d\u4ea4 Binder,\u64a4\u6389\u6539\u52a8\u9000\u51fa
            if (!signedAsPinned()) {
                Log.e(TAG, "$packageName is missing or not signed with the pinned certificate; exiting")
                runCatching { service.releaseAll() }
                exitProcess(0)
            }
            val am = Class.forName("android.app.ActivityManager").getMethod("getService").invoke(null)!!
            val token = Binder()
            val holder = try {
                am.javaClass.getMethod(
                    "getContentProviderExternal", String::class.java, Int::class.javaPrimitiveType,
                    IBinder::class.java, String::class.java,
                ).invoke(am, authority, userId, token, TAG)
            } catch (t: Throwable) {
                Log.w(TAG, "getContentProviderExternal failed", t)
                return Outcome.Failed
            } ?: return Outcome.Failed
            try {
                // \u540c\u540d authority \u53ea\u53ef\u80fd\u5c5e\u4e8e\u4e00\u4e2a\u5305;\u8fd8\u662f\u6838\u5bf9\u4e00\u4e0b,\u4e0d\u628a Binder \u4ea4\u7ed9 Orbit \u4ee5\u5916\u7684 App
                val info = holder.javaClass.getField("info").get(holder) as? ProviderInfo
                if (info == null || info.packageName != packageName || info.applicationInfo?.uid != appUid) {
                    Log.e(TAG, "provider $authority does not belong to $packageName/$appUid")
                    return Outcome.Rejected
                }
                val provider = holder.javaClass.getField("provider").get(holder)!!
                val extras = Bundle().apply {
                    putString(HelperHandoff.KEY_NONCE, n)
                    putBinder(HelperHandoff.KEY_BINDER, service)
                    putInt(HelperHandoff.KEY_UID, Process.myUid())
                    putInt(HelperHandoff.KEY_PID, Process.myPid())
                    putString(HelperHandoff.KEY_APK, System.getProperty("java.class.path"))
                    restorePolicy.report(System.currentTimeMillis()).takeUnless { it.empty }?.let { r ->
                        putLong(HelperHandoff.KEY_RESTORED_AT, r.lastRestoredAtMs)
                        putInt(HelperHandoff.KEY_RESTORES, r.recent)
                        putLong(HelperHandoff.KEY_GAVE_UP_AT, r.gaveUpAtMs)
                    }
                }
                // \u5e26 AttributionSource \u7684 provider \u8c03\u7528\u4ece Android 12 \u8d77\u624d\u6709;\u66f4\u65e9\u7684\u7cfb\u7edf\u4ea4\u63a5\u4e0d\u4e86
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                    Log.w(TAG, "handoff needs Android 12+")
                    return Outcome.Failed
                }
                val call = provider.javaClass.methods.first {
                    it.name == "call" && it.parameterTypes.size == 5 && it.parameterTypes[0] == AttributionSource::class.java
                }
                val caller = AttributionSource.Builder(Process.myUid()).setPackageName(ShellContext.SHELL_PACKAGE).build()
                val result = call.invoke(provider, caller, authority, HelperHandoff.METHOD_ATTACH, null, extras) as Bundle?
                if (result?.getBoolean(HelperHandoff.KEY_ACCEPTED) != true) {
                    Log.w(TAG, "handoff rejected: ${result?.getString(HelperHandoff.KEY_REASON)}")
                    return Outcome.Rejected
                }
                val appBinder = result.getBinder(HelperHandoff.KEY_TOKEN) ?: return Outcome.Rejected
                nonce = result.getString(HelperHandoff.KEY_NEXT)
                appToken = appBinder
                try {
                    appBinder.linkToDeath({ worker.post { onAppDied(appBinder) } }, 0)
                } catch (t: Throwable) {
                    worker.post { onAppDied(appBinder) }
                }
                Log.i(TAG, "handed off to $packageName")
                return Outcome.Accepted
            } catch (t: Throwable) {
                Log.w(TAG, "handoff failed", t)
                return Outcome.Failed
            } finally {
                runCatching {
                    am.javaClass.getMethod(
                        "removeContentProviderExternalAsUser", String::class.java, IBinder::class.java, Int::class.javaPrimitiveType,
                    ).invoke(am, authority, token, userId)
                }
            }
        }

        /** Orbit \u8fdb\u7a0b\u6ca1\u4e86:\u5b83\u5efa\u7684\u5c4f\u3001\u9759\u97f3\u3001\u526a\u8d34\u677f\u6539\u52a8\u8ddf\u7740\u64a4\u6389(\u548c\u670d\u52a1\u7ed3\u675f\u65f6\u4e00\u6837),\u52a9\u624b\u672c\u8eab\u7559\u7740\u3002 */
        private fun onAppDied(token: IBinder) {
            if (appToken !== token) return
            appToken = null
            runCatching { service.releaseAll() }.onFailure { Log.w(TAG, "cleanup failed", it) }
            if (!installed()) {
                Log.i(TAG, "$packageName is gone; exiting")
                exitProcess(0)
            }
            Log.i(TAG, "$packageName died; waiting for it to come back")
            val death = ++deaths
            worker.postDelayed({ if (death == deaths) maybeRestore() }, HelperRestorePolicy.GRACE_MS)
        }

        /**
         * Orbit \u6b7b\u4e86\u4e00\u4f1a\u513f\u8fd8\u6ca1\u56de\u6765:\u6309\u5b83\u6700\u540e\u4ea4\u6765\u7684\u5fc3\u613f\u51b3\u5b9a\u62c9\u4e0d\u62c9\u3002\u62c9\u7684\u8bdd\u5148\u5199\u56de\u65e0\u969c\u788d\u670d\u52a1(\u88ab\u5f3a\u884c\u505c\u6b62\u65f6\u7cfb\u7edf\u4f1a\u628a\u5b83\u62ff\u6389),
         * \u518d\u91cd\u65b0\u4ea4\u63a5:\u62ff Orbit \u7684 provider \u65f6\u7cfb\u7edf\u4f1a\u628a\u5b83\u7684\u8fdb\u7a0b\u8d77\u6765(provider \u4e0d\u53d7\u540e\u53f0\u542f\u52a8\u9650\u5236,\u4e5f\u4e0d\u663e\u793a\u754c\u9762),
         * Application \u7167\u5e38\u521b\u5efa,\u80f6\u56ca\u548c\u522b\u7684\u670d\u52a1\u8ddf\u7740\u8d77\u6765\u3002shell \u80fd\u62ff\u4efb\u610f App \u7684 provider(`content` \u547d\u4ee4\u7528\u7684\u540c\u4e00\u6761\u8def)\u3002
         */
        private fun maybeRestore() {
            val now = System.currentTimeMillis()
            when (val d = restorePolicy.decide(wish, appBack = appToken != null || retrying, now, forceStopped = forceStopped())) {
                HelperRestorePolicy.Decision.Restore -> Unit
                HelperRestorePolicy.Decision.AppBack -> return
                else -> {
                    Log.i(TAG, "not restoring $packageName: $d")
                    return
                }
            }
            Log.i(TAG, "restoring $packageName (${restorePolicy.report(now).recent} in the last window)")
            if (wish.accessibility) restoreAccessibility()
            retrying = true
            redeliver(0)
        }

        /** \u5f3a\u884c\u505c\u6b62\u4f1a\u7531\u7cfb\u7edf\u8bb0\u4e0b stopped \u6807\u8bb0;\u8bfb\u53d6\u5931\u8d25\u65f6\u4e0d\u731c,\u7ef4\u6301\u539f\u6709\u7684\u5f02\u5e38\u6062\u590d\u8def\u5f84\u3002 */
        private fun forceStopped(): Boolean = runCatching {
            val info = context.packageManager.getApplicationInfo(packageName, 0)
            info.flags and android.content.pm.ApplicationInfo.FLAG_STOPPED != 0
        }.getOrElse { t ->
            Log.w(TAG, "cannot read stopped state of $packageName", t)
            false
        }

        /** \u628a Orbit \u7684\u65e0\u969c\u788d\u670d\u52a1\u8ffd\u52a0\u56de\u7cfb\u7edf\u5217\u8868\u3001\u6253\u5f00\u603b\u5f00\u5173;\u522b\u7684\u670d\u52a1\u4e0d\u52a8\u3002\u5931\u8d25\u53ea\u8bb0\u65e5\u5fd7,\u7167\u6837\u53bb\u62c9 Orbit(\u5b83\u8d77\u6765\u540e\u81ea\u5df1\u8fd8\u4f1a\u4fee)\u3002 */
        private fun restoreAccessibility() {
            val me = PermissionCommands.accessibilityService(packageName)
            val current = service.runCommand(PermissionCommands.READ_ACCESSIBILITY).getString("output")
            for (cmd in RestoreCommands.accessibility(current, me)) {
                val r = service.runCommand(cmd)
                if (r.getInt("exitCode", -1) != 0) {
                    Log.w(TAG, "restore accessibility: '$cmd' failed: ${r.getString("output")?.trim()}")
                    return
                }
            }
            Log.i(TAG, "accessibility service of $packageName written back")
        }

        @SuppressLint("DiscouragedPrivateApi")
        private fun installed(): Boolean = runCatching {
            context.packageManager.javaClass.getMethod("getPackageUidAsUser", String::class.java, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
                .invoke(context.packageManager, packageName, 0, userId)
            true
        }.getOrElse { t ->
            // \u5305\u4e0d\u5728\u4e86\u624d\u9000\u51fa;\u53cd\u5c04\u4e0d\u53ef\u7528\u65f6\u770b\u4e0d\u6e05,\u5f53\u4f5c\u8fd8\u5728
            val cause = (t as? java.lang.reflect.InvocationTargetException)?.targetException ?: t
            cause !is android.content.pm.PackageManager.NameNotFoundException
        }

        /**
         * \u76ef\u7740 Orbit \u7684 uid:\u8fdb\u7a0b\u91cd\u65b0\u8d77\u6765\u65f6(\u4ece\u4e0d\u5b58\u5728\u53d8\u6210\u4efb\u4e00\u72b6\u6001)\u7cfb\u7edf\u4f1a\u62a5\u4e00\u6b21,\u8fd9\u65f6\u628a Binder \u518d\u4ea4\u8fc7\u53bb\u3002
         * \u7528\u7684\u662f ActivityManager \u7684 uid \u91cd\u8981\u6027\u76d1\u542c(\u8981 PACKAGE_USAGE_STATS,shell \u6709),\u56de\u8c03\u5728 binder \u7ebf\u7a0b\u3002
         * \u6ce8\u518c\u4e0d\u4e0a\u65f6\u7531 Orbit \u90a3\u8fb9\u515c\u5e95:\u7b49\u4e0d\u5230\u4ea4\u63a5\u5c31\u7ecf adbd \u53e6\u8d77\u4e00\u4e2a\u52a9\u624b,\u65b0\u7684\u6536\u4e0b\u540e\u4f1a\u7ed3\u675f\u8fd9\u4e2a\u3002
         */
        @SuppressLint("PrivateApi", "DiscouragedPrivateApi")
        private fun watchUid() {
            runCatching {
                // \u7528 shell \u5305\u540d\u7684\u4e0a\u4e0b\u6587\u5efa ActivityManager:\u6ce8\u518c\u65f6\u7cfb\u7edf\u6309\u8c03\u7528\u65b9\u5305\u540d\u6838\u5bf9\u6743\u9650
                val manager = ActivityManager::class.java.getDeclaredConstructor(Context::class.java, Handler::class.java)
                    .apply { isAccessible = true }.newInstance(context, worker)
                val listenerClass = Class.forName("android.app.ActivityManager\$OnUidImportanceListener")
                val listener = Proxy.newProxyInstance(HelperProcess::class.java.classLoader, arrayOf(listenerClass)) { proxy, method, a ->
                    when (method.name) {
                        "onUidImportance" -> { onUidImportance(a[0] as Int, a[1] as Int); null }
                        "hashCode" -> System.identityHashCode(proxy)
                        "equals" -> proxy === a?.getOrNull(0)
                        "toString" -> "OrbitHelperUidListener"
                        else -> null
                    }
                }
                ActivityManager::class.java.getMethod("addOnUidImportanceListener", listenerClass, Int::class.javaPrimitiveType)
                    .invoke(manager, listener, ActivityManager.RunningAppProcessInfo.IMPORTANCE_CACHED)
            }.onFailure { Log.w(TAG, "cannot watch $packageName; relying on the app to restart the helper", it) }
        }

        private fun onUidImportance(uid: Int, importance: Int) {
            if (uid != appUid || importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_GONE) return
            worker.post { if (appToken == null && !retrying) redeliver(0) }
        }

        /** \u91cd\u65b0\u4ea4\u63a5;provider \u6682\u65f6\u4e0d\u53ef\u7528\u65f6\u9694\u4e00\u4f1a\u513f\u518d\u8bd5\u51e0\u6b21,\u8fd8\u4e0d\u884c\u5c31\u7b49\u4e0b\u4e00\u6b21 Orbit \u8d77\u6765\u3002 */
        private fun redeliver(attempt: Int) {
            if (appToken != null) return
            when (deliver(nonce)) {
                Outcome.Accepted -> retrying = false
                // Orbit \u4e0d\u8ba4\u8fd9\u4e2a\u52a9\u624b\u4e86(\u91cd\u88c5\u8fc7\u3001\u89e3\u9664\u4e86\u914d\u5bf9\u3001\u6216\u8005\u5df2\u7ecf\u6362\u4e86\u65b0\u7684):\u9000\u51fa
                Outcome.Rejected -> exitProcess(0)
                Outcome.Failed -> {
                    retrying = attempt + 1 < RETRY_DELAYS_MS.size
                    if (retrying) worker.postDelayed({ redeliver(attempt + 1) }, RETRY_DELAYS_MS[attempt + 1])
                }
            }
        }

        /** \u73b0\u5728\u88c5\u7740\u7684 [packageName] \u4ecd\u662f\u8fd9\u4e2a uid\u3001\u7b7e\u540d\u8bc1\u4e66\u6307\u7eb9\u4e0e\u542f\u52a8\u65f6 Orbit \u7ed9\u7684\u4e00\u81f4\u3002\u770b\u4e0d\u6e05\u4e00\u5f8b\u5f53\u4e0d\u4e00\u81f4\u3002 */
        @SuppressLint("DiscouragedPrivateApi")
        private fun signedAsPinned(): Boolean = runCatching {
            val pm = context.packageManager
            val flags = PackageManager.GET_SIGNING_CERTIFICATES
            val info = if (userId == 0) pm.getPackageInfo(packageName, flags)
            else pm.javaClass.getMethod("getPackageInfoAsUser", String::class.java, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
                .invoke(pm, packageName, flags, userId) as PackageInfo
            val signers = info.signingInfo?.apkContentsSigners?.map { it.toByteArray() }
            info.applicationInfo?.uid == appUid && HelperHandoff.certPin(signers) == certPin
        }.getOrElse { t ->
            Log.w(TAG, "cannot read signing info of $packageName", t)
            false
        }

        /** \u53ea\u8ba4\u8fdb\u7a0b\u540d\u5b8c\u5168\u76f8\u540c\u7684\u540c uid \u8fdb\u7a0b:\u522b\u7684 app_process \u4e0d\u80fd\u8bef\u4f24\u3002 */
        private fun killOtherInstances() {
            val me = Process.myPid()
            val name = HelperHandoff.processName(packageName)
            File("/proc").listFiles()?.forEach { dir ->
                val pid = dir.name.toIntOrNull() ?: return@forEach
                if (pid == me) return@forEach
                val cmdline = runCatching { File(dir, "cmdline").readBytes() }.getOrNull() ?: return@forEach
                val argv0 = String(cmdline.takeWhile { it != 0.toByte() }.toByteArray())
                if (argv0 == name) {
                    Log.i(TAG, "stopping older helper $pid")
                    Process.killProcess(pid)
                }
            }
        }

        companion object {
            private const val PER_USER_RANGE = 100_000
            private val RETRY_DELAYS_MS = longArrayOf(0, 1_000, 3_000, 10_000)
        }
    }
}
