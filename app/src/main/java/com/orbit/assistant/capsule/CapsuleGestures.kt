package com.orbit.assistant.capsule

import android.util.Log
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.TransformOrigin
import com.orbit.assistant.task.TaskRun
import com.orbit.assistant.task.TaskService
import com.orbit.assistant.ui.theme.animationsOff
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.orbit.assistant.capsule.CapsuleController.Touch
import com.orbit.assistant.capsule.CapsuleController.Companion.TAG

// \u80f6\u56ca:\u70b9\u6309\u3001\u5c55\u5f00\u6536\u8d77\u4e0e\u5361\u7247\u52a8\u4f5c
/** \u80f6\u56ca\u4e0a\u95ea\u7740\u4e00\u53e5\u65f6\u70b9\u5b83:\u90a3\u53e5\u8bf4\u8981\u6253\u5f00 Orbit \u5c31\u6253\u5f00,\u5426\u5219\u53ea\u6536\u6389\u90a3\u53e5;\u8fd9\u4e00\u4e0b\u4e0d\u53c2\u4e0e\u5355\u51fb\u6216\u53cc\u51fb\u8ba1\u65f6\u3002 */
internal fun CapsuleController.tapCapsule() {
    val n = note
    clearNote()
    if (n != null) {
        resetTaps()
        if (n.opensOrbit) open(null)
        return
    }
    val touch = capsuleTouch
    capsuleTouch = null
    val age = touch?.let { SystemClock.uptimeMillis() - it.at }
    if (touch == null || age == null || age !in 0..taps.timeoutMs) {
        // \u8bfb\u5c4f\u76f4\u63a5\u6267\u884c onClick,\u6ca1\u6709 MotionEvent:\u5b83\u662f\u4e00\u6b21\u660e\u786e\u7684\u5355\u51fb,\u4e0d\u548c\u4e4b\u524d\u6478\u8fc7\u80f6\u56ca\u62fc\u6210\u53cc\u51fb
        resetTaps()
        expand()
        return
    }
    tap(touch)
}

/** \u771f\u5b9e\u89e6\u6478\u70b9\u4e00\u9897\u6216\u80f6\u56ca:\u4e24\u4e0b\u8981\u5728\u7cfb\u7edf\u65f6\u9650\u5185\u3001\u540c\u4e00\u4f4d\u7f6e\u9644\u8fd1\u4e14\u6765\u6e90\u76f8\u540c;\u5355\u51fb\u4ecd\u7b49\u53cc\u51fb\u65f6\u9650\u8fc7\u53bb\u518d\u5c55\u5f00\u3002 */
internal fun CapsuleController.tap(touch: Touch) {
    if (capturing) return
    when (taps.tap(touch.at, touch.x, touch.y, touch.source)) {
        DoubleTap.Tap.Double -> {
            tapJob?.cancel()
            previewScreen()
        }
        DoubleTap.Tap.First -> {
            tapJob?.cancel()
            tapJob = scope.launch {
                delay(taps.timeoutMs)
                if (taps.settle(SystemClock.uptimeMillis())) expand()
            }
        }
    }
}

/** \u5c55\u5f00\u5361\u7247(\u7a7a\u95f2\u56fe\u6807\u662f\u7a7a\u95f2\u5361\u7247)\u3002\u6bcf\u6b21\u5c55\u5f00\u90fd\u6309\u7528\u6237\u6b64\u523b\u5728\u54ea\u4e2a\u5bf9\u8bdd\u91cd\u8bfb\u4e00\u6b21\u7a7a\u95f2\u5361\u7247,\u4e0d\u62ff\u4e0a\u6b21\u90a3\u4efd\u3002 */
internal fun CapsuleController.expand() {
    val v = view ?: return
    // \u503c\u5f97\u63d0\u9192:\u5355\u51fb\u628a\u6311\u51fa\u6765\u7684\u51e0\u6761\u901a\u77e5\u5199\u8fdb\u4eca\u5929\u7684\u63d0\u9192\u5bf9\u8bdd(Orbit \u7684\u4e00\u6761\u6d88\u606f,\u4e0d\u8c03\u6a21\u578b),\u90a3\u4e2a\u5bf9\u8bdd\u6210\u4e3a\u5f53\u524d\u5bf9\u8bdd;
    // \u518d\u548c\u7a7a\u95f2\u65f6\u4e00\u6837\u5c55\u5f00\u5361\u7247,\u5361\u7247\u63a5\u7740\u7684\u5c31\u662f\u5b83\u3002\u6ca1\u5199\u6210(\u51fa\u4e86\u9519)\u4e5f\u7167\u5e38\u5c55\u5f00\u3002\u53cc\u51fb\u53d1\u5c4f\u5e55\u3001\u957f\u6309\u8bf4\u8bdd\u548c\u7a7a\u95f2\u65f6\u4e00\u6837
    if (v.kind == CapsuleKind.Notice) {
        scope.launch {
            com.orbit.assistant.proactive.NoticeHintList.openTalk(context)
            idle = loadIdle()
            open()
            refresh()
        }
        return
    }
    if (v.kind == CapsuleKind.Idle) {
        openIdle()
        return
    }
    open()
    refresh()
    scope.launch {
        val fresh = loadIdle()
        if (fresh != idle) {
            idle = fresh
            refresh()
        }
    }
}

/** \u5c55\u5f00\u5361\u7247:\u5148\u8bb0\u4e0b\u6b64\u523b\u90a3\u4e00\u9897\u7684\u65b9\u4f4d,\u5361\u7247\u4ece\u90a3\u8fb9\u957f\u51fa\u6765\u3002 */
internal fun CapsuleController.open() {
    if (!expanded) anchorY = placedY + (window?.height ?: 0) / 2
    expanded = true
    closing = false
    syncWindowVisibility()
}

/** \u56de\u5230 Orbit \u7684\u90a3\u4e2a\u5bf9\u8bdd(\u548c\u70b9\u901a\u77e5\u540c\u4e00\u4e2a\u5165\u53e3)\u3002 */
internal fun CapsuleController.open(conversationId: String?) {
    runCatching { context.startActivity(TaskService.openAppIntent(context, conversationId)) }
        .onFailure { Log.w(TAG, "could not open Orbit from capsule", it) }
}

/** \u70b9\u5728\u7a97\u53e3\u5916\u9762:\u5148\u5173\u6389\u653e\u5927\u7684\u753b\u9762,\u518d\u6536\u8d77\u5361\u7247\u3002 */
internal fun CapsuleController.outside() {
    when {
        zoomed -> zoom(false)
        expanded -> collapse()
    }
}

internal fun CapsuleController.freshChat(fresh: Boolean) {
    idle = idle?.copy(fresh = fresh)
    refresh()
}

/** \u6536\u8d77\u5361\u7247:\u8f93\u5165\u6846\u9a6c\u4e0a\u6536\u8d77(\u7126\u70b9\u8fd8\u7ed9\u4e0b\u9762\u7684 App),\u5361\u7247\u7f29\u56de\u90a3\u4e00\u9897\u7684\u65b9\u4f4d\u540e([closed])\u624d\u771f\u7684\u6536\u8d77;\u5173\u4e86\u52a8\u753b\u65f6\u76f4\u63a5\u6536\u8d77\u3002 */
internal fun CapsuleController.collapse() {
    if (!expanded) return
    closeInput()
    if (closing) return
    if (animationsOff(context) || card == null) {
        resetCard()
        refresh()
        return
    }
    closing = true
    syncWindowVisibility()
}

internal fun CapsuleController.closed() {
    if (!closing) return
    resetCard()
    refresh()
}

/** \u5361\u7247\u7f29\u653e\u7684\u539f\u70b9:\u90a3\u4e00\u9897\u505c\u9760\u7684\u90a3\u4e00\u8fb9,\u9ad8\u5ea6\u662f\u90a3\u4e00\u9897\u7684\u4e2d\u5fc3\u5728\u5361\u7247\u4e0a\u7684\u4f4d\u7f6e(\u8d85\u51fa\u5361\u7247\u65f6\u53d6\u4e0a\u4e0b\u8fb9)\u3002 */
internal fun CapsuleController.cardOrigin(size: Size): TransformOrigin {
    val y = if (size.height > 0f) ((anchorY - cardTop) / size.height).coerceIn(0f, 1f) else 0f
    return TransformOrigin(if (dock.side == DockSide.Right) 1f else 0f, y)
}

internal fun CapsuleController.runFor(key: String): TaskRun? = tasks.runs.value.firstOrNull { it.key == key }
