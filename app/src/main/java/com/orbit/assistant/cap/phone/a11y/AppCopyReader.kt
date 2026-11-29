package com.orbit.assistant.cap.phone.a11y

import com.orbit.assistant.cap.phone.shell.ShellService
import com.orbit.assistant.core.screen.uistate.AppCopies
import com.orbit.assistant.core.screen.uistate.AppCopy
import com.orbit.assistant.core.screen.uistate.AppProfiles
import com.orbit.assistant.core.screen.uistate.UserProfile
import com.orbit.assistant.shell.IOrbitShell

/** \u95ee\u5185\u7f6e\u52a9\u624b:\u80fd\u6253\u5f00\u7684\u53e6\u4e00\u4efd App(\u88c5\u5728\u5206\u8eab\u3001\u5de5\u4f5c\u8d44\u6599\u4e00\u7c7b\u7684\u53e6\u4e00\u4efd\u7528\u6237\u91cc)\u3002 */
internal object AppCopyReader {
    /** Orbit \u6240\u5728\u7684\u7528\u6237:\u672c\u6765\u90a3\u4efd App \u5728\u8fd9\u91cc;\u522b\u7684\u7528\u6237\u91cc\u7684\u662f\u53e6\u4e00\u4efd\u3002 */
    val myUser: Int get() = android.os.Process.myUid() / 100_000 // UserHandle.PER_USER_RANGE

    /**
     * \u5185\u7f6e\u52a9\u624b\u5224\u54ea\u51e0\u4efd\u7528\u6237\u80fd\u7528(\u89c4\u5219\u89c1 [AppCopies]),\u518d\u67e5\u90a3\u51e0\u4efd\u7528\u6237\u91cc\u88c5\u4e86\u4ec0\u4e48,\u548c\u5f53\u524d\u7528\u6237\u80fd\u6253\u5f00\u7684 [apps] \u5bf9\u4e0a;
     * \u540d\u5b57\u53d6 `pm list users` \u91cc\u7cfb\u7edf\u7ed9\u7684(\u968f\u7cfb\u7edf\u8bed\u8a00)\u3002\u95ee\u4e0d\u5230\u4e3a null,\u6ca1\u6709\u53e6\u4e00\u4efd\u4e3a\u7a7a\u3002
     */
    fun read(shell: IOrbitShell, apps: List<Pair<String, String>>): List<AppCopy>? {
        val ids = shell.appCopyUsers()?.getIntArray(ShellService.KEY_COPY_USERS) ?: return null
        if (ids.isEmpty()) return emptyList()
        val names = AppProfiles.parseUsers(shell.listUsers().orEmpty()).associate { it.id to it.name }
        val packages = ids.associateWith { AppProfiles.parsePackages(shell.listPackages(it) ?: return null) }
        return AppCopies.copies(apps, ids.map { UserProfile(it, names[it].orEmpty(), running = true) }, packages)
    }
}
