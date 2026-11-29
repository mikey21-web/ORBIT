package com.orbit.assistant.task

import android.view.Display
import com.orbit.assistant.cap.phone.a11y.AndroidScreen.TargetApp
import com.orbit.assistant.core.safety.gate.TargetAppRestoreFailed
import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.shell.IOrbitShell
import kotlinx.coroutines.flow.MutableStateFlow

/** \u8fd4\u56de false \u65f6\u4efb\u52a1\u4ecd\u5728\u4f46\u632a\u4e0d\u52a8\uff0c\u53ef\u4ee5\u91cd\u8bd5\uff1b\u6062\u590d\u4e0d\u4e86\u65f6\u628a\u539f\u56e0\u4ea4\u7ed9 Agent\u3002 */
internal suspend fun restoreTargetApp(
    target: MutableStateFlow<TargetApp?>,
    shell: IOrbitShell,
    agentDisplay: Int,
    fromMainOnly: Boolean = false,
    moveBack: suspend (Int) -> Boolean,
    relaunch: suspend (TargetApp) -> ActionResult,
): Boolean {
    val app = target.value ?: return true
    if (app.taskId >= 0) {
        val display = shell.displayOfTask(app.taskId)
        if (display >= 0) {
            if (display == agentDisplay || (fromMainOnly && display != Display.DEFAULT_DISPLAY)) return true
            if (moveBack(app.taskId)) return true
            // App \u53ef\u80fd\u6070\u597d\u5728\u67e5\u8be2\u4e0e\u632a\u52a8\u4e4b\u95f4\u91cd\u542f\u3002\u53ea\u5728\u65e7\u4efb\u52a1\u786e\u5b9e\u6d88\u5931\u65f6\u6309\u5305\u540d\u627e\u3002
            val after = shell.displayOfTask(app.taskId)
            if (after >= 0) return after == agentDisplay
        }
    }

    val replacement = shell.findTaskForPackage(app.packageName, app.userId, agentDisplay)
        ?: throw TargetAppRestoreFailed(app.packageName, "Couldn't look up the current task for ${app.packageName}.")
    if (replacement.isNotEmpty()) {
        val (id, display) = replacement
        if (display != agentDisplay) {
            if (display != Display.DEFAULT_DISPLAY) throw TargetAppRestoreFailed(
                app.packageName, "${app.packageName} is open on another display. Wait for it to become available or choose another way to continue.",
            )
            if (!moveBack(id)) return false
        }
        target.compareAndSet(app, app.copy(taskId = id))
        return true
    }

    val result = relaunch(app)
    val opened = target.value
    if (result is ActionResult.Ok && opened != null && opened.packageName == app.packageName &&
        (app.userId < 0 || opened.userId == app.userId) && opened.taskId >= 0 &&
        shell.displayOfTask(opened.taskId) == agentDisplay
    ) return true
    val reason = (result as? ActionResult.Failed)?.reason?.let { " ($it)" }.orEmpty()
    throw TargetAppRestoreFailed(
        app.packageName, "Couldn't reopen ${app.packageName} on Orbit's screen$reason. Open it before continuing or choose another way.",
    )
}
