package com.orbit.assistant.cap.phone.shell

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import com.orbit.assistant.cap.phone.PhoneServices
import com.orbit.assistant.core.device.shell.HandoffDiagnostics
import com.orbit.assistant.core.device.shell.HandoffNonces
import com.orbit.assistant.core.device.shell.HelperHandoff
import com.orbit.assistant.core.device.shell.HelperRestoreReport
import com.orbit.assistant.core.device.shell.NonceSlots
import com.orbit.assistant.core.device.shell.NonceStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import android.os.ParcelFileDescriptor
import java.io.IOException
import com.orbit.assistant.shell.IOrbitShell

/**
 * Orbit \u8fdb\u7a0b\u91cc\u5185\u7f6e\u52a9\u624b Binder \u7684\u843d\u70b9\u3002\u52a9\u624b\u7ecf [HandoffProvider] \u4ea4\u6765 Binder,\u5728\u8fd9\u91cc\u6838\u5bf9\u540e\u6536\u4e0b;
 * \u7531 [com.orbit.assistant.cap.phone.PhoneServices] \u5efa\u4e00\u4efd(\u52a9\u624b\u53ea\u8ba4\u4e00\u4e2a\u8fdb\u7a0b\u91cc\u7684\u4e00\u4e2a\u843d\u70b9),
 * [BuiltinShellConnection] \u548c\u770b\u95e8\u72d7\u90fd\u770b\u5b83\u7684 [shell]\u3002
 */
class HelperHub internal constructor(
    context: Context,
    private val directoryStore: com.orbit.assistant.settings.DeviceDirectoryStore = com.orbit.assistant.settings.DeviceDirectoryStore.get(context),
    initialShell: IOrbitShell? = null,
) {
    private val app = context.applicationContext
    /** \u7528\u6237\u6682\u505c\u4e86 Orbit:\u4ea4\u63a5\u4e00\u5f8b\u62d2\u7edd,\u89c1 [offer]\u3001[attachShizuku]\u3002\u8bfb\u6301\u4e45\u5316\u7684\u6682\u505c\u6807\u8bb0,\u6bcf\u6b21\u4ea4\u63a5\u65f6\u73b0\u8bfb\u3002 */
    private val pause = com.orbit.assistant.settings.OrbitPause.get(app)

    private val _shell = MutableStateFlow<IOrbitShell?>(initialShell)
    /** \u73b0\u5728\u624b\u91cc\u7684\u52a9\u624b\u63a5\u53e3;\u52a9\u624b\u8fdb\u7a0b\u6b7b\u4e86\u5c31\u53d8\u56de null\u3002 */
    val shell: StateFlow<IOrbitShell?> = _shell.asStateFlow()

    private val _restores = MutableStateFlow<HelperRestoreReport?>(null)
    /** \u52a9\u624b\u4ea4\u63a5\u65f6\u62a5\u6765\u7684\u300cOrbit \u88ab\u6740\u540e\u7531\u5b83\u62c9\u8d77\u6765\u300d\u7684\u8bb0\u5f55(\u8bca\u65ad\u4fe1\u606f\u7528);\u6ca1\u62c9\u8fc7\u4e3a null\u3002 */
    val restores: StateFlow<HelperRestoreReport?> = _restores.asStateFlow()

    private val handoffDiagnostics = HandoffDiagnostics()

    /** \u672c\u6b21\u542f\u52a8\u5c1d\u8bd5\u7684\u4ea4\u63a5\u62d2\u7edd;\u4e0d\u542b\u53e3\u4ee4\u3001Binder\u3001\u5305\u8def\u5f84\u6216\u5177\u4f53 UID\u3002 */
    val lastHandoffRejection: String? get() = handoffDiagnostics.lastRejection

    /** \u7ecf\u52a9\u624b\u4ee3\u8fde\u672c\u8fdb\u7a0b\u7684 WebView \u8c03\u8bd5\u5957\u63a5\u5b57;\u52a9\u624b\u4e0d\u5728\u65f6\u629b IOException,\u52a9\u624b\u62d2\u7edd\u6216\u8fde\u4e0d\u4e0a\u4e3a null\u3002 */
    fun openDevtoolsSocket(endpoint: String): ParcelFileDescriptor? {
        val sh = shell.value ?: throw IOException("phone helper is not running")
        return sh.openDevtoolsSocket(endpoint)
    }

    private val deviceFilesLock = Any()
    private val deviceFilesSession = java.util.UUID.randomUUID().toString()
    private val detachScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    /** Synchronize on every call, including after helper reconnection; never fall back to an old policy. */
    fun syncDeviceFiles(): Boolean = synchronized(deviceFilesLock) {
        val sh = shell.value ?: run { directoryStore.clearSync(); return@synchronized false }
        val snapshot = try { directoryStore.authorizationSnapshot() } catch (_: Exception) {
            directoryStore.clearSync(); return@synchronized false
        }
        syncDeviceFilesLocked(sh, snapshot)
    }

    private fun syncDeviceFilesLocked(sh: IOrbitShell, snapshot: com.orbit.assistant.settings.DeviceDirectoryAuthorizationSnapshot): Boolean {
        return try {
            val result = sh.setDeviceFilePolicy(1, deviceFilesSession, snapshot.revision, snapshot.directories.map { it.path }.toTypedArray(),
                snapshot.directories.map { it.includeSubdirectories }.toBooleanArray())
            val ok = result?.getString("status") == "ok" && result.getInt("protocol") == 1 &&
                result.getString("session") == deviceFilesSession && result.getLong("revision", -1) == snapshot.revision &&
                shell.value === sh && directoryStore.acknowledgeSynced(snapshot.revision)
            if (!ok) directoryStore.clearSync()
            ok
        } catch (_: Exception) { directoryStore.clearSync(); false }
    }

    private inline fun deviceFileCall(block: (IOrbitShell) -> Bundle): Bundle = synchronized(deviceFilesLock) {
        val sh = shell.value ?: return@synchronized Bundle().apply { putString("status", "policy_unsynced") }
        val snapshot = try { directoryStore.authorizationSnapshot() } catch (_: Exception) {
            directoryStore.clearSync(); return@synchronized Bundle().apply { putString("status", "policy_unsynced") }
        }
        if (!syncDeviceFilesLocked(sh, snapshot)) return@synchronized Bundle().apply { putString("status", "policy_unsynced") }
        val response = block(sh)
        val revision = try { directoryStore.authorizationSnapshot().revision } catch (_: Exception) { null }
        if (shell.value !== sh || revision != snapshot.revision) {
            response.getParcelable<ParcelFileDescriptor>("fd")?.close()
            directoryStore.clearSync()
            Bundle().apply { putString("status", "policy_changed") }
        } else response
    }

    /** \u4ee5\u52a9\u624b\u7684 shell \u6743\u9650\u5217\u76ee\u5f55;\u5b57\u6bb5\u53ca\u9519\u8bef\u89c1 IOrbitShell.listFiles\u3002 */
    fun listFiles(path: String, afterName: String?, limit: Int): Bundle = deviceFileCall { it.listFiles(path, afterName, limit) }

    fun searchFiles(path: String, name: String?, extension: String?, after: Long, before: Long, depth: Int, entries: Int, timeout: Int): Bundle =
        deviceFileCall { it.searchFiles(path, name, extension, after, before, depth, entries, timeout) }

    /** \u6210\u529f\u65f6\u8c03\u7528\u65b9\u987b\u5173\u95ed\u8fd4\u56de\u7684 fd\u3002 */
    fun openFile(path: String): Bundle = deviceFileCall { it.openFile(path) }

    /** \u4ea4\u7ed9\u52a9\u624b\u7684\u672c\u8fdb\u7a0b\u4ee4\u724c:Orbit \u8fdb\u7a0b\u4e00\u6b7b,\u52a9\u624b\u5c31\u4ece\u5b83\u7684\u6b7b\u4ea1\u901a\u77e5\u5f97\u77e5,\u64a4\u6389 Orbit \u7559\u4e0b\u7684\u6539\u52a8\u3002 */
    private val token = Binder()
    private val nonces: HandoffNonces by lazy { HandoffNonces(PrefsNonceStore(app), SystemClock::elapsedRealtime, System::currentTimeMillis) }

    /** \u7ecf adbd \u8d77\u65b0\u52a9\u624b\u524d\u8c03:\u8fd9\u4e2a\u4e00\u6b21\u6027\u53e3\u4ee4\u7ecf exec \u6d41\u7684\u6807\u51c6\u8f93\u5165\u4ea4\u7ed9\u52a9\u624b\u3002 */
    fun issueLaunchNonce(): String {
        handoffDiagnostics.launchStarted()
        return nonces.issueLaunch()
    }

    /** \u5199\u8fdb\u300c\u7528\u7535\u8111\u542f\u52a8\u300d\u811a\u672c\u7684\u4e00\u6b21\u6027\u53e3\u4ee4(\u89c1 [HandoffNonces.usbNonce]);\u4ea4\u63a5\u8d70\u7684\u662f\u540c\u4e00\u4e2a [offer]\u3002 */
    fun usbNonce(): String = nonces.usbNonce()

    /** \u53e3\u4ee4\u88ab\u6574\u4f53\u4f5c\u5e9f\u7684\u6b21\u6570(\u89c1 [HandoffNonces.resets]):\u300c\u7528\u7535\u8111\u542f\u52a8\u300d\u811a\u672c\u8ddf\u7740\u5b83\u91cd\u5199\u3002 */
    val nonceResets: StateFlow<Int> get() = nonces.resets

    /** \u89e3\u9664\u914d\u5bf9:\u53e3\u4ee4\u5168\u90e8\u4f5c\u5e9f(\u8fd8\u6d3b\u7740\u7684\u52a9\u624b\u4e0b\u6b21\u4ea4\u63a5\u4f1a\u88ab\u62d2\u7edd\u5e76\u9000\u51fa),\u624b\u91cc\u7684\u63a5\u53e3\u4e5f\u653e\u6389\u3002 */
    fun forget() {
        nonces.clear()
        handoffDiagnostics.clear()
        synchronized(deviceFilesLock) {
            _shell.value = null
            directoryStore.clearSync()
        }
    }

    /**
     * \u52a9\u624b\u6765\u4ea4\u63a5\u3002\u53ea\u6536 shell(uid 2000)\u3001\u81ea\u62a5 uid/pid \u4e0e\u8c03\u7528\u65b9\u4e00\u81f4\u3001\u8dd1\u7684\u662f\u5f53\u524d\u8fd9\u4efd APK\u3001\u53e3\u4ee4\u5bf9\u7684;
     * \u518d\u8c03\u4e00\u6b21 Binder \u786e\u8ba4\u5b83\u786e\u5b9e\u5728\u6765\u4ea4\u63a5\u7684\u8fd9\u4e2a\u8fdb\u7a0b\u91cc,\u6700\u540e\u624d\u7528\u6389\u53e3\u4ee4\u5e76\u6362\u53d1\u4e0b\u4e00\u679a\u3002
     */
    @Synchronized
    fun offer(extras: Bundle?, callingUid: Int, callingPid: Int): Bundle {
        val binder = extras?.getBinder(HelperHandoff.KEY_BINDER)
        HelperHandoff.check(
            callingUid, callingPid,
            reportedUid = extras?.getInt(HelperHandoff.KEY_UID, -1) ?: -1,
            reportedPid = extras?.getInt(HelperHandoff.KEY_PID, -1) ?: -1,
            helperApk = extras?.getString(HelperHandoff.KEY_APK),
            appApk = app.applicationInfo.sourceDir,
            hasBinder = binder != null,
        )?.let { return reject(callingUid, it) }
        // \u6682\u505c\u65f6\u4e0d\u78b0\u53e3\u4ee4\u4e5f\u4e0d\u78b0 Binder:\u52a9\u624b\u88ab\u62d2\u540e\u81ea\u5df1\u9000\u51fa,\u6062\u590d\u540e\u7531\u770b\u95e8\u72d7\u6309\u5df2\u914d\u5bf9\u7684\u8fde\u63a5\u91cd\u8d77
        if (pause.paused()) return reject(callingUid, HelperHandoff.Reject.Paused)
        val gate = nonces
        val nonce = extras?.getString(HelperHandoff.KEY_NONCE)
        // \u53e3\u4ee4\u4e0d\u5bf9\u5c31\u4e0d\u78b0\u5bf9\u65b9\u7ed9\u7684 Binder
        if (!gate.matches(nonce)) return reject(callingUid, HelperHandoff.Reject.BadNonce)
        val shell = IOrbitShell.Stub.asInterface(binder!!)
        val ids = runCatching { shell.identity() }.getOrNull()
        if (ids == null || ids.size < 2 || ids[0] != callingUid || ids[1] != callingPid) {
            return reject(callingUid, HelperHandoff.Reject.BinderElsewhere)
        }
        val next = gate.accept(nonce) ?: return reject(callingUid, HelperHandoff.Reject.BadNonce)
        try {
            binder.linkToDeath({ synchronized(deviceFilesLock) { if (_shell.compareAndSet(shell, null)) directoryStore.clearSync() } }, 0)
        } catch (e: Exception) {
            return reject(callingUid, HelperHandoff.Reject.NoBinder)
        }
        // \u6362\u4e86\u65b0\u7684\u52a9\u624b:\u65e7\u7684\u968f\u540e\u4f1a\u88ab\u65b0\u7684\u7ed3\u675f,\u5b83\u7684\u6b7b\u4ea1\u901a\u77e5\u56e0\u4e3a\u4e0d\u662f\u5f53\u524d\u8fd9\u4e2a\u800c\u88ab\u5ffd\u7565
        handoffDiagnostics.clear()
        synchronized(deviceFilesLock) {
            directoryStore.clearSync()
            _shell.value = shell
        }
        if (extras?.containsKey(HelperHandoff.KEY_RESTORED_AT) == true) {
            _restores.value = HelperRestoreReport(
                extras.getLong(HelperHandoff.KEY_RESTORED_AT), extras.getInt(HelperHandoff.KEY_RESTORES), extras.getLong(HelperHandoff.KEY_GAVE_UP_AT),
            )
        }
        Log.i(TAG, "helper pid $callingPid handed off")
        return Bundle().apply {
            putBoolean(HelperHandoff.KEY_ACCEPTED, true)
            putString(HelperHandoff.KEY_NEXT, next)
            putBinder(HelperHandoff.KEY_TOKEN, token)
        }
    }

    /**
     * Attach a helper binder obtained from Shizuku's UserService.
     * Verifies the remote identity runs as shell (2000) or root (0) and links death cleanup.
     */
    @Synchronized
    fun attachShizuku(binder: IBinder): IOrbitShell? {
        // \u542f\u52a8\u524d\u67e5\u8fc7\u6682\u505c\u3001Binder \u5374\u5728\u6682\u505c\u4e4b\u540e\u624d\u5230:\u4e0d\u6536,\u8c03\u7528\u65b9\u89c1 null \u4f1a\u89e3\u7ed1
        if (pause.paused()) {
            Log.w(TAG, "shizuku helper refused: Orbit is paused")
            return null
        }
        val shell = IOrbitShell.Stub.asInterface(binder) ?: return null
        val ids = runCatching { shell.identity() }.getOrNull()
        if (ids == null || ids.size < 2 || (ids[0] != HelperHandoff.SHELL_UID && ids[0] != 0)) {
            Log.w(TAG, "shizuku helper identity rejected: ${ids?.contentToString()}")
            return null
        }
        try {
            binder.linkToDeath(
                {
                    synchronized(deviceFilesLock) {
                        if (_shell.compareAndSet(shell, null)) directoryStore.clearSync()
                    }
                },
                0,
            )
        } catch (_: Exception) {
            return null
        }
        handoffDiagnostics.clear()
        synchronized(deviceFilesLock) {
            directoryStore.clearSync()
            _shell.value = shell
        }
        Log.i(TAG, "shizuku helper pid ${ids[1]} uid ${ids[0]} attached")
        return shell
    }

    /** Detach the Shizuku-backed helper and release any resources it held for Orbit. */
    fun detachShizuku(shell: IOrbitShell? = null) {
        val target = synchronized(deviceFilesLock) {
            val current = _shell.value
            if (shell == null || current === shell) {
                _shell.value = null
                directoryStore.clearSync()
                current
            } else {
                null
            }
        }
        if (target != null) {
            detachScope.launch { runCatching { target.releaseAll() } }
        }
    }

    private fun reject(callingUid: Int, why: HelperHandoff.Reject): Bundle {
        handoffDiagnostics.reject(why, callingUid)
        Log.w(TAG, "helper handoff rejected: ${handoffDiagnostics.lastRejection}")
        return Bundle().apply {
            putBoolean(HelperHandoff.KEY_ACCEPTED, false)
            putString(HelperHandoff.KEY_REASON, why.name)
        }
    }

    private companion object {
        const val TAG = "OrbitHelperHub"
        const val PREFS = "builtin_helper"
    }

    private class PrefsNonceStore(context: Context) : NonceStore {
        private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        override fun load() = NonceSlots(
            prefs.getString("resume", null), prefs.getString("launch", null), prefs.getLong("launchAt", 0),
            prefs.getString("usb", null), prefs.getLong("usbAt", 0),
        )
        // \u540c\u6b65\u5199:\u52a9\u624b\u62ff\u5230\u65b0\u53e3\u4ee4\u540e Orbit \u53ef\u80fd\u9a6c\u4e0a\u88ab\u6740,\u65b0\u8fdb\u7a0b\u8981\u8ba4\u5f97\u5b83
        override fun save(slots: NonceSlots) {
            prefs.edit().putString("resume", slots.resume).putString("launch", slots.launch).putLong("launchAt", slots.launchAt)
                .putString("usb", slots.usb).putLong("usbAt", slots.usbAt).commit()
        }
    }
}

/**
 * \u5185\u7f6e\u52a9\u624b\u4ea4\u63a5 Binder \u7684\u5165\u53e3\u3002\u8981\u5bf9 shell \u5f00\u653e\u6240\u4ee5\u662f exported,\u6e05\u5355\u91cc\u53e6\u8981\u6c42 INTERACT_ACROSS_USERS_FULL
 * (shell \u6709,\u666e\u901a App \u6ca1\u6709),\u666e\u901a App \u8fde provider \u90fd\u62ff\u4e0d\u5230;\u771f\u6b63\u7684\u628a\u5173\u5728 [HelperHub.offer]\u3002
 * \u843d\u70b9\u662f App \u7684\u90a3\u4e00\u4efd([PhoneServices.of]):App \u5bf9\u8c61\u5728 provider \u4e4b\u524d\u5c31\u6784\u9020\u597d\u4e86,\u4f46\u4ea4\u63a5\u8c03\u7528\u53ef\u80fd\u65e9\u4e8e\u6216\u4e0e Application.onCreate \u540c\u65f6\u5230\u8fbe;
 * \u5b89\u5168\u9760 OrbitApp.phone \u4e0e [HelperHub] \u91cc\u53e3\u4ee4\u90fd\u662f\u540c\u6b65\u7684 lazy(\u8c01\u5148\u5230\u8c01\u5efa\u3001\u53ea\u5efa\u4e00\u6b21),[HelperHub.offer] \u672c\u8eab\u4e5f\u52a0\u4e86\u9501,\u4e0d\u4f9d\u8d56 onCreate \u5148\u8dd1\u5b8c\u3002
 */
open class HandoffProvider : ContentProvider() {
    override fun onCreate() = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (method != HelperHandoff.METHOD_ATTACH) return null
        val ctx = context ?: return null
        return PhoneServices.of(ctx).hub.offer(extras, Binder.getCallingUid(), Binder.getCallingPid())
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
}
