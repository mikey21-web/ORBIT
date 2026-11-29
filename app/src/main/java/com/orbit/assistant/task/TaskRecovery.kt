package com.orbit.assistant.task

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.orbit.assistant.settings.KeyCipher
import com.orbit.assistant.settings.KeystoreKeyCipher
import com.orbit.assistant.shell.IOrbitShell
import com.orbit.assistant.cap.phone.shell.AppAudioKey
import com.orbit.assistant.cap.phone.shell.SharedShell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap

/** \u6301\u4e45\u5316\u7684\u4e00\u7ec4\u300c\u539f\u503c\u300d;\u503c\u4e3a null \u8868\u793a\u539f\u672c\u6ca1\u6709\u8fd9\u4e00\u9879\u3002\u6ca1\u6709\u8bb0\u5f55\u65f6 [load] \u8fd4\u56de null\u3002 */
interface MarkerStore {
    fun load(): Map<String, String?>?
    fun save(values: Map<String, String?>)
    fun clear()
}

/** \u5b58\u5728 SharedPreferences \u91cc,\u540c\u6b65\u63d0\u4ea4:\u5fc5\u987b\u5148\u843d\u76d8\u518d\u53bb\u6539\u7cfb\u7edf\u72b6\u6001\u3002 */
class PrefsMarker(private val prefs: SharedPreferences, private val name: String) : MarkerStore {
    override fun load(): Map<String, String?>? {
        val keys = prefs.getStringSet("$name.keys", null) ?: return null
        return keys.associateWith { prefs.getString("$name.v.$it", null) }
    }

    override fun save(values: Map<String, String?>) {
        val e = prefs.edit()
        clearInto(e)
        e.putStringSet("$name.keys", values.keys.toSet())
        values.forEach { (k, v) -> e.putString("$name.v.$k", v) }
        e.commit()
    }

    override fun clear() {
        prefs.edit().also { clearInto(it) }.commit()
    }

    private fun clearInto(e: SharedPreferences.Editor) {
        prefs.all.keys.filter { it.startsWith("$name.") }.forEach { e.remove(it) }
    }
}

/** \u9759\u97f3\u6240\u9700\u7684 shell \u80fd\u529b\u3002\u53c2\u6570\u662f\u9759\u97f3\u7684\u952e(\u89c1 [AppAudioKey]):\u672c\u6765\u90a3\u4efd\u662f\u5305\u540d,\u53e6\u4e00\u4efd\u7528\u6237\u91cc\u7684\u90a3\u4efd\u5e26\u4e0a\u7528\u6237\u7f16\u53f7\u3002 */
interface AudioPort {
    /** \u5f53\u524d PLAY_AUDIO \u6a21\u5f0f;\u8bfb\u4e0d\u5230\u8fd4\u56de null\u3002 */
    fun mode(packageName: String): String?
    fun mute(packageName: String): Boolean
    fun setMode(packageName: String, mode: String): Boolean
}

class ShellAudio(private val shell: IOrbitShell) : AudioPort {
    override fun mode(packageName: String): String? = runCatching {
        val (pkg, user) = AppAudioKey.parse(packageName) ?: return null
        if (user == null) shell.getAudioMode(pkg) else shell.getAudioModeInUser(pkg, user)
    }.getOrNull()

    override fun mute(packageName: String): Boolean = runCatching {
        val (pkg, user) = AppAudioKey.parse(packageName) ?: return false
        if (user == null) shell.setAudioMuted(pkg, true) else shell.setAudioMutedInUser(pkg, user, true)
    }.getOrDefault(false)

    override fun setMode(packageName: String, mode: String): Boolean = runCatching {
        // \u4e0d\u5408\u683c\u5f0f\u7684\u952e\u5f53\u4f5c\u5df2\u6062\u590d:\u7559\u7740\u4e5f\u6062\u590d\u4e0d\u4e86
        val (pkg, user) = AppAudioKey.parse(packageName) ?: return true
        if (user == null) shell.setAudioMode(pkg, mode) else shell.setAudioModeInUser(pkg, user, mode)
    }.getOrDefault(false)
}

/**
 * \u4efb\u52a1\u671f\u95f4\u5173\u6389\u76ee\u6807 App \u7684\u58f0\u97f3\u3002\u9759\u97f3\u524d\u628a\u539f\u6a21\u5f0f\u5199\u8fdb\u6301\u4e45\u5316\u8bb0\u5f55:shell \u670d\u52a1\u968f Orbit \u8fdb\u7a0b\u4e00\u8d77\u7ed3\u675f,
 * \u5b83\u5185\u5b58\u91cc\u7684\u539f\u503c\u4f1a\u4e22,\u53ea\u6709\u8fd9\u4efd\u8bb0\u5f55\u80fd\u8ba9\u4e0b\u6b21\u542f\u52a8\u65f6\u6062\u590d\u3002
 */
class AudioMute(private val port: AudioPort, private val store: MarkerStore) {
    @Synchronized
    fun mute(packageName: String): Boolean {
        val saved = store.load().orEmpty()
        if (packageName !in saved) {
            val prior = port.mode(packageName) ?: return false
            store.save(saved + (packageName to prior))
        }
        return port.mute(packageName)
    }

    /** \u53ea\u6062\u590d\u4e00\u4e2a App(\u7528\u6237\u63a5\u7ba1\u65f6\u8ba9\u5b83\u80fd\u51fa\u58f0);\u6062\u590d\u4e0d\u4e86\u5c31\u7559\u5728\u8bb0\u5f55\u91cc\u3002\u6ca1\u9759\u97f3\u8fc7\u7684\u89c6\u4e3a\u5df2\u6062\u590d\u3002 */
    @Synchronized
    fun restore(packageName: String): Boolean {
        val saved = store.load().orEmpty()
        if (packageName !in saved) return true
        if (!port.setMode(packageName, saved[packageName] ?: "default")) return false
        val left = saved - packageName
        if (left.isEmpty()) store.clear() else store.save(left)
        return true
    }

    /** \u6062\u590d\u8bb0\u5f55\u91cc\u7684\u5168\u90e8 App;\u6062\u590d\u4e0d\u4e86\u7684\u7559\u5728\u8bb0\u5f55\u91cc\u4e0b\u6b21\u518d\u8bd5\u3002 */
    @Synchronized
    fun restoreAll(setMode: (String, String) -> Boolean = port::setMode): Boolean {
        val saved = store.load() ?: return true
        val left = saved.filterNot { (pkg, mode) -> setMode(pkg, mode ?: "default") }
        if (left.isEmpty()) store.clear() else store.save(left)
        return left.isEmpty()
    }
}

/**
 * Orbit \u501f\u526a\u8d34\u677f\u7c98\u8d34\u671f\u95f4\u7528\u6237\u539f\u6765\u7684\u526a\u8d34\u677f\u6587\u5b57(\u548c Orbit \u653e\u8fdb\u53bb\u7684\u6587\u5b57)\u7684\u52a0\u5bc6\u7559\u5e95:\u5916\u58f3\u8fdb\u7a0b\u968f Orbit \u4e00\u8d77\u88ab\u6740\u65f6,
 * \u5b83\u5185\u5b58\u91cc\u7684\u539f\u526a\u8d34\u677f\u5c31\u6ca1\u4e86,\u4e0b\u6b21\u542f\u52a8\u53ea\u80fd\u9760\u8fd9\u4efd\u628a\u7528\u6237\u7684\u5185\u5bb9\u8fd8\u56de\u53bb\u3002\u7528 [cipher] \u52a0\u5bc6\u540e\u5b58\u6210\u4e00\u6bb5\u6587\u5b57,\u8fd8\u539f\u540e\u5220\u6389\u3002
 */
class ClipBackup(private val read: () -> String?, private val write: (String?) -> Unit, private val cipher: KeyCipher) {
    fun save(original: String, ours: String) {
        val plain = buildJsonObject { put("original", original); put("ours", ours) }.toString().toByteArray()
        write(Base64.getEncoder().encodeToString(cipher.encrypt(plain)))
    }

    /** (\u539f\u6765\u7684\u6587\u5b57, Orbit \u653e\u8fdb\u53bb\u7684\u6587\u5b57);\u6ca1\u6709\u7559\u5e95\u3001\u6216\u89e3\u4e0d\u5f00(\u5bc6\u94a5\u5df2\u6362)\u65f6\u4e3a null\u3002 */
    fun load(): Pair<String, String>? = runCatching {
        val data = read() ?: return null
        val o = Json.parseToJsonElement(String(cipher.decrypt(Base64.getDecoder().decode(data)))).jsonObject
        o.getValue("original").jsonPrimitive.content to o.getValue("ours").jsonPrimitive.content
    }.getOrNull()

    fun clear() = write(null)
}

/**
 * Orbit \u5f02\u5e38\u9000\u51fa\u540e\u7559\u4e0b\u7684\u7cfb\u7edf\u6539\u52a8(App \u9759\u97f3\u3001\u7c98\u8d34\u671f\u95f4\u6682\u65f6\u6362\u6389\u7684\u526a\u8d34\u677f),\u5728\u4e0b\u6b21\u542f\u52a8\u65f6\u6062\u590d\u3002
 * \u9759\u97f3\u8bb0\u5f55\u6bcf\u4e2a\u4efb\u52a1\u4e00\u4efd(\u6309 [TaskRun.key]),\u51e0\u4e2a\u4efb\u52a1\u540c\u65f6\u8dd1\u65f6\u5404\u8bb0\u5404\u7684\u5305\u3002
 * \u4efb\u52a1\u671f\u95f4\u7684\u6539\u52a8\u7531\u4efb\u52a1\u81ea\u5df1\u6536\u5c3e,\u6062\u590d\u53ea\u5904\u7406\u6ca1\u4eba\u6536\u5c3e\u7684\u90a3\u4e9b:\u8fd8\u5728\u8dd1\u7684\u4efb\u52a1([live])\u7684\u8bb0\u5f55\u4e0d\u52a8,
 * \u6709\u4efb\u52a1\u5728\u8dd1\u65f6\u4e5f\u4e0d\u8fd8\u539f\u526a\u8d34\u677f(\u90a3\u65f6\u5b83\u53ef\u80fd\u6b63\u501f\u7740\u526a\u8d34\u677f\u7c98\u8d34)\u3002
 * \u7531 App \u5efa\u4e00\u4efd\u3001\u7ecf [Owner] \u7ed9\u51fa([live] \u8981\u5728\u5404\u4efb\u52a1\u95f4\u5171\u7528);\u7b49\u52a9\u624b\u65f6\u7528\u8fdb\u7a0b\u91cc\u5171\u7528\u7684\u90a3\u6761 [sharedShell]\u3002
 */
class TaskRecovery(context: Context, private val sharedShell: SharedShell) {
    private val app = context.applicationContext
    private val clipCipher by lazy { KeystoreKeyCipher(CLIP_KEY_ALIAS) }

    /** \u6062\u590d\u4e0e\u4efb\u52a1\u5f00\u5de5\u65f6\u7684\u767b\u8bb0\u5171\u7528,\u4fdd\u8bc1\u4e8c\u8005\u4e0d\u4ea4\u9519\u3002 */
    val lock = Mutex()

    /** \u8fd8\u5728\u8dd1\u7684\u4efb\u52a1;\u8fdb\u7a0b\u88ab\u6740\u540e\u4e3a\u7a7a,\u6240\u6709\u8bb0\u5f55\u90fd\u5f52\u6062\u590d\u5904\u7406\u3002 */
    private val live = ConcurrentHashMap.newKeySet<String>()

    fun audioMute(shell: IOrbitShell, runKey: String) = AudioMute(ShellAudio(shell), marker(runKey))

    private fun marker(runKey: String) = PrefsMarker(prefs(), "${MUTED}_$runKey")

    /** \u73b0\u6709\u7684\u5168\u90e8\u9759\u97f3\u8bb0\u5f55\u540d(\u542b\u65e7\u7248\u7684\u90a3\u4e00\u4efd)\u3002 */
    private fun markerNames(): List<String> =
        prefs().all.keys.filter { it.startsWith(MUTED) && it.endsWith(".keys") }.map { it.removeSuffix(".keys") }

    private fun liveNames() = live.mapTo(HashSet()) { "${MUTED}_$it" }

    fun pending(): Boolean =
        markerNames().any { it !in liveNames() } || (live.isEmpty() && prefs().getBoolean(CLIP_HELD, false))

    /** \u4efb\u52a1\u5f00\u5de5:\u5148\u6062\u590d\u6ca1\u4eba\u6536\u5c3e\u7684\u9057\u7559,\u518d\u767b\u8bb0\u4e3a\u5728\u8dd1\u3002 */
    suspend fun beginRun(shell: IOrbitShell, runKey: String) = lock.withLock {
        withContext(Dispatchers.IO) { recoverWith(shell) }
        live += runKey
    }

    /** \u4efb\u52a1\u6536\u5c3e(\u81ea\u5df1\u7684\u9759\u97f3\u5df2\u6062\u590d)\u4e4b\u540e\u8c03\u7528;\u6ca1\u6062\u590d\u6210\u7684\u7559\u5728\u8bb0\u5f55\u91cc,\u4e0b\u6b21\u7531\u6062\u590d\u5904\u7406\u3002 */
    fun endRun(runKey: String) {
        live -= runKey
    }

    /** \u7c98\u8d34\u671f\u95f4\u526a\u8d34\u677f\u662f Orbit \u7684;\u8fdb\u7a0b\u5728\u8fd9\u671f\u95f4\u7ed3\u675f,\u4e0b\u6b21\u542f\u52a8\u8ba9 shell \u628a\u7528\u6237\u539f\u6765\u7684\u526a\u8d34\u677f\u8fd8\u56de\u53bb\u3002 */
    fun markClipHeld(held: Boolean) {
        prefs().edit().putBoolean(CLIP_HELD, held).apply { if (!held) remove(CLIP_BACKUP) }.commit()
    }

    private fun clipBackup() = ClipBackup(
        { prefs().getString(CLIP_BACKUP, null) },
        { v -> prefs().edit().apply { if (v == null) remove(CLIP_BACKUP) else putString(CLIP_BACKUP, v) }.commit() },
        clipCipher,
    )

    /** \u6362\u526a\u8d34\u677f\u6210\u529f\u540e\u7559\u5e95;\u52a0\u5bc6\u5931\u8d25\u5c31\u4e0d\u7559(\u53ea\u662f\u5c11\u4e86\u8fdb\u7a0b\u88ab\u6740\u540e\u7684\u8fd8\u539f)\u3002 */
    fun saveClip(original: String, ours: String) {
        runCatching { clipBackup().save(original, ours) }.onFailure { Log.w(TAG, "clipboard backup not saved", it) }
    }

    /** \u5df2\u6301\u6709 [lock] \u65f6\u8c03\u7528\u3002 */
    fun recoverWith(shell: IOrbitShell) {
        val records = markerNames().associateWith { PrefsMarker(prefs(), it) }
        if (!restoreRuns(records, ShellAudio(shell), liveNames())) Log.w(TAG, "muted apps not restored yet")
        if (live.isNotEmpty()) return
        // shell \u8fdb\u7a0b\u8fd8\u5728\u5c31\u8fd8\u539f\u5b83\u8bb0\u7740\u7684\u539f\u526a\u8d34\u677f(\u526a\u8d34\u677f\u5df2\u88ab\u7528\u6237\u6362\u6389\u65f6\u5b83\u4e0d\u4f1a\u52a8);
        // shell \u4e5f\u88ab\u6740\u8fc7\u5c31\u6309\u52a0\u5bc6\u7559\u5e95\u8fd8\u539f,\u4e24\u6b65\u90fd\u53ea\u5728\u526a\u8d34\u677f\u4ecd\u662f Orbit \u7684\u65f6\u624d\u6362
        val inShell = runCatching { shell.restoreClip() }.getOrDefault(false)
        val fromBackup = restoreClip(clipBackup()) { o, u -> shell.restoreClipText(o, u) }
        if (inShell && fromBackup) markClipHeld(false)
    }

    /**
     * \u542f\u52a8\u65f6\u8c03\u7528:\u6709\u9057\u7559\u6539\u52a8\u5c31\u7b49\u5185\u7f6e\u52a9\u624b\u8fde\u4e0a\u540e\u6062\u590d;\u7b49\u4e0d\u5230\u5c31\u7559\u5230\u4e0b\u6b21\u3002
     * \u7b49\u52a9\u624b\u65f6\u4e0d\u5360\u9501,\u514d\u5f97\u65b0\u4efb\u52a1\u8ddf\u7740\u7b49;\u62ff\u5230\u9501\u540e\u518d\u786e\u8ba4\u4e00\u6b21\u8fd8\u6709\u6ca1\u6709\u9057\u7559\u3002
     */
    suspend fun recover() {
        if (!pending()) return
        val connection = sharedShell.acquire()
        try {
            val shell = withTimeoutOrNull(SHELL_WAIT_MS) { connection.shell.filterNotNull().first() } ?: return
            lock.withLock { if (pending()) recoverWith(shell) }
        } finally {
            sharedShell.release()
        }
    }

    private fun prefs() = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** \u7ed9\u51fa\u8fdb\u7a0b\u91cc\u90a3\u4e00\u4efd\u7684 Application\u3002 */
    interface Owner {
        val taskRecovery: TaskRecovery
    }

    companion object {
        private const val TAG = "OrbitTask"
        private const val PREFS = "task_recovery"
        private const val SHELL_WAIT_MS = 60_000L
        private const val CLIP_HELD = "clip_held"
        private const val CLIP_BACKUP = "clip_backup"
        private const val CLIP_KEY_ALIAS = "orbit-clip-backup"
        /** \u6bcf\u4e2a\u4efb\u52a1\u7684\u9759\u97f3\u8bb0\u5f55\u540d\u662f muted_<\u4efb\u52a1 key>;\u65e7\u7248\u53ea\u6709\u4e00\u4efd,\u540d\u4e3a muted,\u7167\u6837\u6062\u590d\u3002 */
        private const val MUTED = "muted"

        fun of(context: Context): TaskRecovery = (context.applicationContext as? Owner)?.taskRecovery
            ?: error("the Application (${context.applicationContext.javaClass.name}) must implement TaskRecovery.Owner to give the task recovery")

        /** \u6062\u590d [records](\u8bb0\u5f55\u540d → \u8bb0\u5f55)\u91cc\u4e0d\u5c5e\u4e8e [live] \u7684\u5168\u90e8\u9759\u97f3;\u90fd\u6062\u590d\u4e86\u8fd4\u56de true\u3002 */
        fun restoreRuns(records: Map<String, MarkerStore>, port: AudioPort, live: Set<String>): Boolean {
            // \u540c\u4e00\u5305\u548c\u7528\u6237\u7684\u76f8\u540c\u539f\u503c\u53ea\u8bd5\u4e00\u6b21\u3002\u82e5\u9047\u5230\u4e0d\u540c\u7684\u539f\u503c\uff0c\u4ecd\u6309\u8bb0\u5f55\u987a\u5e8f\u6062\u590d\u3002
            val attempts = HashMap<String, Pair<String, Boolean>>()
            return records.filterKeys { it !in live }.values.map { store ->
                AudioMute(port, store).restoreAll { pkg, mode ->
                    val previous = attempts[pkg]
                    if (previous?.first == mode) previous.second
                    else port.setMode(pkg, mode).also { attempts[pkg] = mode to it }
                }
            }.all { it }
        }

        /** \u6309\u7559\u5e95\u628a\u7528\u6237\u539f\u6765\u7684\u526a\u8d34\u677f\u8fd8\u56de\u53bb;\u53ea\u6709\u5df2\u8fd8\u539f\u3001\u7528\u6237\u5df2\u590d\u5236\u522b\u7684\u6216\u6ca1\u6709\u7559\u5e95\u65f6\u624d\u5220\u6389\u7559\u5e95,\u8bfb\u4e0d\u5230\u65f6\u7559\u7ed9\u4e0b\u6b21\u3002 */
        fun restoreClip(backup: ClipBackup, restore: (original: String, ours: String) -> Boolean): Boolean {
            val (original, ours) = backup.load() ?: return true.also { backup.clear() }
            return runCatching { restore(original, ours) }
                .onSuccess { finished -> if (finished) backup.clear() }
                .getOrDefault(false)
        }
    }
}
