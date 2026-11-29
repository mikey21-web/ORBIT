package com.orbit.assistant.capsule

import android.util.Log
import android.view.Gravity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.orbit.assistant.cap.phone.a11y.OverlayPlacement
import com.orbit.assistant.cap.phone.a11y.OverlayWindow
import com.orbit.assistant.cap.phone.a11y.ScreenAccessibility
import com.orbit.assistant.capsule.CapsuleController.Snapshot
import com.orbit.assistant.capsule.CapsuleController.Touch
import com.orbit.assistant.capsule.CapsuleController.Companion.TAG

// \u80f6\u56ca:\u6309\u72b6\u6001\u6e32\u67d3\u7a97\u53e3\u3001\u663e\u9690\u540c\u6b65\u4e0e\u590d\u4f4d
internal fun CapsuleController.render(s: Snapshot) {
    last = s
    val service = s.service
    if (windowOn != null && windowOn !== service) {
        talk.abort()
        window = null
        cardWindow = null
        panelWindow = null
        windowOn = null
    }
    val inputs = CapsuleInputs(
        s.runs, s.mode, s.orbitInForeground, screenInteractive = !s.locked,
        serviceAvailable = service != null && service !== failedOn, cardOpen = expanded, kept = s.kept, fullscreen = s.fullscreen,
        notices = s.notices,
    )
    val shown = model.update(inputs, System.currentTimeMillis()) as? CapsuleView.Shown
    schedule(model.nextChangeAt)
    if (shown == null || service == null) {
        val suppressed = s.mode == CapsuleMode.Off || service == null || service === failedOn ||
            s.fullscreen || s.orbitInForeground || s.locked
        hide(clearLastLook = s.mode == CapsuleMode.Off || !suppressed)
        return
    }
    // App \u5df2\u4ea4\u5230\u4f60\u624b\u4e0a:\u9876\u90e8\u90a3\u4e00\u6761\u4ee3\u66ff\u5361\u7247
    if (shown.kind == CapsuleKind.HandedOver) resetCard()
    view = shown
    card = if (expanded) CapsuleCards.of(model.cardRuns(), follow, idle, s.kept) else null
    if (expanded && card == null) resetCard()
    updateThread(card as? CardView.Chat, s.runs)
    // \u6362\u6210\u4e86\u6ca1\u6709\u8f93\u5165\u6846\u7684\u5185\u5bb9(\u4f8b\u5982\u53d8\u6210\u8981\u4f60\u540c\u610f):\u8f93\u5165\u6846\u6536\u8d77,\u7126\u70b9\u8fd8\u7ed9\u4e0b\u9762\u7684 App
    if (inputUi.open && card?.let(CapsuleCards::input) == null) closeInput()
    val detail = card as? CardView.Detail
    val keptCard = card as? CardView.Kept
    if (keptCard != null) watchKept(keptCard.page.id)
    else watchPreview(detail?.takeIf { CapsuleCards.showsScreen(it.content) }?.run?.run?.key)
    val nowLook = CapsuleLook.of(shown)
    val previousLook = look
    val wakeOnShow = CapsuleEdge.shouldWake(
        hideAtEdge = s.hideAtEdge,
        visible = previousLook != null,
        previous = previousLook ?: lastLook,
        current = nowLook,
    )
    if (nowLook != previousLook) resetTaps()
    look = nowLook
    if (wakeOnShow) wake() else fade()
    val w = window ?: openWindows(service)
    if (w == null) {
        fadeJob?.cancel()
        look = null
        lastActive = 0L
        edgeHidden = false
        view = null
        card = null
        _showing.value = false
        return
    }
    lastLook = nowLook
    applyDrag()
    place()
    _showing.value = true
}

/** \u52a0\u4e0a\u4e24\u4e2a\u7a97\u53e3(\u5148\u4e00\u9897\u7684,\u518d\u5361\u7247\u7684,\u5361\u7247\u5728\u4e0a\u9762);\u6709\u4e00\u4e2a\u52a0\u4e0d\u4e0a\u5c31\u90fd\u4e0d\u8981,\u9000\u56de\u901a\u77e5\u3002 */
internal fun CapsuleController.openWindows(service: ScreenAccessibility): OverlayWindow? {
    val overlays = service.overlays()
    // \u9762\u677f\u5148\u52a0,\u5728\u4e00\u9897\u4e0b\u9762:\u6309\u7740\u8bf4\u8bdd\u65f6\u538b\u6697\u7684\u90a3\u5c42\u4e0d\u76d6\u4f4f\u80f6\u56ca
    val panel = overlays.open(OverlayPlacement(Gravity.TOP or Gravity.LEFT), touchable = false) { VoicePanelOverlay() }
    val ball = overlays.open(OverlayPlacement(Gravity.TOP or Gravity.RIGHT)) { CapsuleOverlay() }
    val cardW = ball?.let { overlays.open(OverlayPlacement(Gravity.TOP or Gravity.CENTER_HORIZONTAL), ::outside) { CardOverlay() } }
    if (ball == null || cardW == null) {
        ball?.close()
        panel?.close()
        failedOn = service
        Log.w(TAG, "capsule overlay unavailable, falling back to notifications")
        return null
    }
    window = ball
    cardWindow = cardW
    panelWindow = panel
    windowOn = service
    syncWindowVisibility()
    // \u65b0\u52a0\u7684\u9762\u677f\u7a97\u53e3\u5148\u85cf\u8d77\u6765:\u6ca1\u5728\u8bf4\u8bdd\u65f6\u5b83\u4e0d\u8be5\u5728\u5c4f\u5e55\u4e0a\u7559\u4efb\u4f55\u4e1c\u897f
    syncPanelWindow()
    for (it in listOf(ball, cardW)) it.onResize(::place)
    ball.onTouch { e ->
        // Replacing the half-circle on ACTION_DOWN would turn the same touch into a full-ball click.
        if (!edgeHidden) wake()
        capsuleTouch = Touch(e.eventTime, e.rawX, e.rawY, e.source)
    }
    cardW.onTouch { wake() }
    cardW.onBack(::back)
    watchIme(service)
    return ball
}

internal fun CapsuleController.refresh() {
    last?.let(::render)
}

/**
 * \u5bf9\u8bdd [id] \u5220\u6389\u4e86:\u5b83\u521a\u7ed3\u675f\u7684\u4efb\u52a1\u9a6c\u4e0a\u4ece\u80f6\u56ca\u548c\u5361\u7247\u4e0a\u62ff\u6389,\u5361\u7247\u4e0d\u518d\u63a5\u7740\u5b83(\u521a\u5728\u5361\u7247\u91cc\u53d1\u4e86\u8bdd\u7684;\u7a7a\u95f2\u5361\u7247\u63a5\u7740\u7684,
 * \u5c55\u5f00\u7740\u65f6\u6362\u6210\u5f00\u65b0\u5bf9\u8bdd\u7684\u90a3\u5f20),\u5c55\u5f00\u7740\u7684\u5361\u7247\u6309 [CapsuleCards.of] \u91cd\u6311(\u4ec0\u4e48\u90fd\u6ca1\u6709\u5c31\u6536\u8d77)\u3002\u5220\u5bf9\u8bdd\u5148\u505c\u6389\u5b83\u7684\u4efb\u52a1\u3001
 * \u7b49\u5b83\u6536\u5c3e(\u6700\u591a 15 \u79d2)\u518d\u5220\u8bb0\u5f55,\u6240\u4ee5\u8fd9\u65f6\u5b83\u7684\u4efb\u52a1\u4e00\u822c\u5df2\u7ecf\u7ed3\u675f;\u7b49\u4e0d\u5230\u6536\u5c3e\u7684,\u6216\u8005\u6536\u5c3e\u4ee5\u540e\u3001\u5220\u8bb0\u5f55\u4e4b\u524d\u53c8\u5728\u5361\u7247\u91cc\u63a5\u7740\u8bf4\u7684
 * (\u4f1a\u5728\u8fd9\u4e2a\u5bf9\u8bdd\u91cc\u5f00\u4e00\u4ef6\u65b0\u4efb\u52a1),\u4e4b\u540e\u5b58\u8fdb\u7684\u90a3\u4e00\u8f6e\u4f1a\u628a\u5bf9\u8bdd\u91cd\u65b0\u5efa\u8d77\u6765,\u80f6\u56ca\u7167\u5e38\u663e\u793a\u5b83\u3002
 */
internal fun CapsuleController.forget(id: String) {
    model.forget(id)
    if (follow == id) follow = null
    if (idle?.conversationId == id) idle = if (expanded) CardView.Chat(null) else null
    refresh()
}

internal fun CapsuleController.hide(clearLastLook: Boolean = false) {
    resetTaps()
    snap?.cancel()
    fadeJob?.cancel()
    look = null
    if (clearLastLook) lastLook = null
    lastActive = 0L
    imeJob?.cancel()
    imeJob = null
    imeTop = null
    cardImeTop = null
    dragging = false
    edgeHidden = false
    talk.abort()
    talkIdle = null
    noteJob?.cancel()
    note = null
    window?.close()
    window = null
    cardWindow?.close()
    cardWindow = null
    panelWindow?.close()
    panelWindow = null
    windowOn = null
    view = null
    resetCard()
    card = null
    _showing.value = false
}

internal fun CapsuleController.resetCard() {
    expanded = false
    closing = false
    cardOut = false
    syncWindowVisibility()
    follow = null
    zoomed = false
    quitConfirm = false
    cardHandle = null
    closeInput()
    inputUi = inputUi.collapsed()
    watchPreview(null)
    updateThread(null, emptyList())
}

/** \u4e24\u4e2a\u7a97\u53e3\u4ea4\u66ff\u65f6\u663e\u5f0f\u663e\u9690;\u7a7a\u5185\u5bb9\u53ea\u8d1f\u8d23\u6392\u7248,\u4e0d\u627f\u62c5\u628a\u7cfb\u7edf\u7a97\u53e3\u65e7\u5e27\u64a4\u4e0b\u5c4f\u5e55\u7684\u804c\u8d23\u3002 */
internal fun CapsuleController.syncWindowVisibility() {
    val visible = capsuleWindowVisibility(expanded, cardOut, closing)
    window?.setVisible(visible.capsule)
    cardWindow?.setVisible(visible.card)
}

/**
 * \u8bf4\u8bdd\u9762\u677f\u7a97\u53e3:\u5728\u8bf4\u65f6\u94fa\u6ee1\u6574\u5c4f(\u538b\u6697\u80cc\u540e)\u3001\u624d\u663e\u51fa\u6765;\u6536\u8d77\u65f6\u5148\u663e\u5f0f\u8bbe\u4e3a\u4e0d\u53ef\u89c1\u518d\u7f29\u56de\u6ca1\u6709\u5927\u5c0f\u3002
 * \u548c\u4e00\u9897\u3001\u5361\u7247\u4e00\u6837,\u4e0d\u80fd\u62ff\u7a7a\u5185\u5bb9\u548c\u96f6\u5c3a\u5bf8\u5f53\u4f5c\u5df2\u7ecf\u4e0d\u53ef\u89c1:Compose \u5185\u5bb9\u6e05\u7a7a\u540e\u53ef\u80fd\u4e0d\u518d\u51fa\u65b0\u5e27,
 * \u7cfb\u7edf\u753b\u5e03\u4e0a\u4f1a\u7559\u7740\u6700\u540e\u4e00\u5e27\u300c\u8f6c\u6587\u5b57…\u300d,\u9762\u677f\u770b\u4e0a\u53bb\u5c31\u5361\u5728\u5c4f\u5e55\u4e0a\u4e86\u3002
 */
internal fun CapsuleController.syncPanelWindow() {
    val w = panelWindow ?: return
    if (talk.active) {
        w.setFullScreen(true)
        w.setVisible(true)
    } else {
        w.setVisible(false)
        w.setFullScreen(false)
    }
}
