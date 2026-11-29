package com.orbit.assistant.cap.phone.shell

import android.os.Binder
import com.orbit.assistant.cap.phone.shell.ShellService.Companion.MODE_RE
import com.orbit.assistant.cap.phone.shell.ShellService.Companion.parsePlayAudioMode

// \u52a9\u624b\u670d\u52a1:\u9759\u97f3\u3001\u97f3\u9891\u6a21\u5f0f\u4e0e\u901a\u8bdd\u97f3\u9891\u8eab\u4efd
internal fun ShellService.audioMuted(packageName: String, user: Int?, muted: Boolean): Boolean = synchronized(this.muted) {
    val key = AppAudioKey.of(packageName, user)
    if (muted) {
        if (!this.muted.contains(key)) {
            val (code, out) = appops("get", packageName, user)
            if (code != 0) return false
            this.muted.put(key, parsePlayAudioMode(out))
        }
        appops("set", packageName, user, "deny").first == 0
    } else {
        val ok = restoreAudioMode(packageName, user, AudioMuteLedger.restoreMode(this.muted[key]))
        if (ok) this.muted.remove(key)
        ok
    }
}

/** \u6309\u8bb0\u5f55\u7684\u952e\u5199\u56de\u4e00\u9879;\u952e\u4e0d\u5408\u683c\u5f0f\u7684\u5f53\u4f5c\u5df2\u5904\u7406,\u514d\u5f97\u4e00\u76f4\u7559\u7740\u3002 */
internal fun ShellService.writeRecorded(key: String, mode: String): Boolean {
    val (pkg, user) = AppAudioKey.parse(key) ?: return true
    return restoreAudioMode(pkg, user, mode)
}

internal fun ShellService.restoreAudioMode(packageName: String, user: Int?, mode: String): Boolean {
    if (appops("set", packageName, user, mode).first == 0) return true
    // \u6709\u4e9b\u7cfb\u7edf\u7981\u6b62 shell \u5199 AppOps\u3002\u9759\u97f3\u6ca1\u751f\u6548\u65f6\uff0c\u56de\u8bfb\u786e\u8ba4\u539f\u503c\u4ecd\u5728\u5c31\u80fd\u6e05\u6389\u8bb0\u5f55\u3002
    val (code, output) = appops("get", packageName, user)
    return code == 0 && AudioMuteLedger.readMode(output) == mode
}

/** [user] \u4e3a\u7a7a\u662f Orbit \u6240\u5728\u7684\u7528\u6237\u3002 */
internal fun ShellService.appops(verb: String, packageName: String, user: Int?, mode: String? = null): Pair<Int, String> {
    val u = (user ?: myUser).toString()
    return if (mode == null) sh("appops", verb, "--user", u, packageName, "PLAY_AUDIO")
    else sh("appops", verb, "--user", u, packageName, "PLAY_AUDIO", mode)
}

/** \u522b\u7684\u7528\u6237\u7f16\u53f7\u539f\u6837\u7ed9\u51fa;\u5c31\u662f Orbit \u6240\u5728\u7684\u7528\u6237\u65f6\u4e3a null(\u6309\u672c\u6765\u90a3\u4efd\u5904\u7406);\u4e0d\u5408\u6cd5\u65f6\u4e5f\u4e3a null,\u8c03\u7528\u65b9\u636e\u6b64\u62d2\u7edd\u3002 */
internal fun ShellService.otherUser(userId: Int): Int? = userId.takeIf { it >= 0 && it != myUser }

internal fun ShellService.audioMode(packageName: String, user: Int?): String? {
    val (code, out) = appops("get", packageName, user)
    return if (code == 0) parsePlayAudioMode(out) else null
}

internal fun ShellService.audioMode(packageName: String, user: Int?, mode: String): Boolean {
    if (!MODE_RE.matches(mode)) return false
    val ok = restoreAudioMode(packageName, user, AudioMuteLedger.restoreMode(mode))
    if (ok) synchronized(muted) { muted.remove(AppAudioKey.of(packageName, user)) }
    return ok
}

internal inline fun <T> ShellService.asCallAudioShell(block: () -> T): T {
    val identity = Binder.clearCallingIdentity()
    return try { block() } finally { Binder.restoreCallingIdentity(identity) }
}
