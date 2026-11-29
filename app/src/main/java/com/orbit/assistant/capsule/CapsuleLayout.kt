package com.orbit.assistant.capsule

import android.animation.ValueAnimator
import android.view.Gravity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.graphics.Rect
import com.orbit.assistant.cap.phone.a11y.OverlayPlacement
import com.orbit.assistant.ui.theme.animationsOff
import com.orbit.assistant.capsule.CapsuleController.Companion.EDGE_MARGIN_DP
import com.orbit.assistant.capsule.CapsuleController.Companion.TOP_GAP_DP
import com.orbit.assistant.capsule.CapsuleController.Companion.PILL_DP
import com.orbit.assistant.capsule.CapsuleController.Companion.BAR_DP
import com.orbit.assistant.capsule.CapsuleController.Companion.SNAP_MS

// \u80f6\u56ca:\u4f4d\u7f6e\u8ba1\u7b97\u3001\u62d6\u52a8\u4e0e\u8d34\u8fb9
/** \u80fd\u6446\u7684\u8303\u56f4;[ime] \u4e3a true \u65f6\u8ba9\u5f00\u8f93\u5165\u6cd5([at],\u9ed8\u8ba4\u662f\u6b64\u523b\u7684\u8f93\u5165\u6cd5\u4e0a\u8fb9)\u3002 */
internal fun CapsuleController.area(ime: Boolean = true, at: Int? = imeTop): DockArea? = windowOn?.overlays()?.area()?.let {
    val room = room()
    DockArea.of(it, margin = dp(EDGE_MARGIN_DP), gap = dp(TOP_GAP_DP), room = room)
        .let { a -> if (ime) a.above(at, dp(TOP_GAP_DP), room) else a }
}

/** \u5361\u7247\u7528\u7684\u8303\u56f4:\u8ba9\u5f00\u8fd9\u4e00\u8f6e\u8f93\u5165\u6cd5\u6700\u9ad8\u7684\u6837\u5b50;\u62fc\u97f3\u5019\u9009\u884c\u51fa\u6765\u3001\u6536\u56de\u53bb\u65f6\u5361\u7247\u4e0d\u8ddf\u7740\u53d8\u9ad8\u77ee\u3001\u4e0a\u4e0b\u632a\u3002 */
internal fun CapsuleController.cardArea(): DockArea? = area(at = cardImeTop)

internal fun CapsuleController.room() = dp(CapsuleShadowRoom.value.toInt())

internal fun CapsuleController.isBar() = view?.kind == CapsuleKind.HandedOver

/**
 * \u6309\u8bb0\u4e0b\u7684\u4f4d\u7f6e\u6446\u7a97\u53e3:\u80f6\u56ca\u8d34\u5728\u8bb0\u4e0b\u7684\u90a3\u4e00\u8fb9,\u300c\u4f60\u6765\u5904\u7406\u300d\u90a3\u4e00\u6761\u5728\u9876\u90e8\u6b63\u4e2d,\u5361\u7247\u5de6\u53f3\u5c45\u4e2d\u3001\u4e0a\u8fb9\u6309\u8bb0\u4e0b\u7684\u6bd4\u4f8b\u6446;
 * \u653e\u4e0d\u4e0b\u6216\u8f93\u5165\u6cd5\u76d6\u5230\u65f6\u5f80\u4e0a\u632a(\u5361\u7247\u6700\u9ad8\u9ad8\u5ea6\u540c\u65f6\u53d8\u77ee)\u3002\u5361\u7247\u6362\u4e86\u9ad8\u5ea6(\u6362\u5361\u7247\u3001\u5185\u5bb9\u53d8\u4e86)\u7a97\u53e3\u8ddf\u7740\u53d8,\u518d\u6446\u4e00\u6b21,\u4e0a\u8fb9\u4e0d\u52a8\u3002
 */
internal fun CapsuleController.place() {
    val w = window ?: return
    if (dragging || snap?.isRunning == true) return
    val a = area() ?: return
    placeCard()
    val h = w.height.coerceAtLeast(dp(PILL_DP))
    if (isBar()) {
        placedY = CapsuleDocking.fitY(CapsuleDocking.y(barFraction, a, dp(BAR_DP)), a, h)
        w.place(OverlayPlacement(Gravity.TOP or Gravity.CENTER_HORIZONTAL, 0, placedY))
        return
    }
    // \u5361\u7247\u5c55\u5f00\u7740\u65f6\u8fd9\u4e2a\u7a97\u53e3\u662f\u7a7a\u7684,\u7167\u6837\u505c\u5728\u8fb9\u4e0a:\u6536\u8d77\u65f6\u4e00\u9897\u5c31\u5728\u539f\u5904\u51fa\u6765
    val d = dock
    // \u8f93\u5165\u6cd5\u76d6\u5230\u539f\u6765\u7684\u4f4d\u7f6e:\u80f6\u56ca\u548c\u5361\u7247\u90fd\u632a\u5230\u5b83\u4e0a\u9762,\u6536\u8d77\u540e\u56de\u539f\u5904
    val base = area(ime = false) ?: a
    val natural = CapsuleDocking.fitY(CapsuleDocking.y(d.fraction, base, dp(PILL_DP)), base, h)
    placedY = CapsuleDocking.fitY(natural, a, h)
    val side = if (d.side == DockSide.Left) Gravity.LEFT else Gravity.RIGHT
    val offset = if (edgeHidden) CapsuleEdge.offset(d.side, a, room()) else CapsuleDocking.edgeOffset(d.side, a)
    w.place(OverlayPlacement(Gravity.TOP or side, offset, placedY))
}

/**
 * \u6446\u5361\u7247\u7a97\u53e3:\u5de6\u53f3\u5c45\u4e2d\u3001\u4e0a\u8fb9\u6309\u8bb0\u4e0b\u7684\u6bd4\u4f8b\u3002\u5361\u7247\u6700\u9ad8\u9ad8\u5ea6\u6309\u5c4f\u5e55\u548c\u8f93\u5165\u6cd5\u5b9a,\u53d8\u4e86\u5185\u5bb9\u8ddf\u7740\u91cd\u6392,\u7a97\u53e3\u53d8\u4e86\u5c3a\u5bf8\u518d\u6446\u4e00\u6b21\u3002
 * \u8f93\u5165\u6cd5\u6309\u8fd9\u4e00\u8f6e\u6700\u9ad8\u7684\u6837\u5b50\u7b97([cardArea]):\u6253\u5b57\u65f6\u62fc\u97f3\u5019\u9009\u884c\u591a\u51fa\u6765\u4e00\u884c\u3001\u6536\u56de\u53bb,\u5361\u7247\u4e0d\u8ddf\u7740\u53d8\u9ad8\u77ee\u4e5f\u4e0d\u4e0a\u4e0b\u632a\u3002
 * \u521a\u5c55\u5f00\u3001\u7a97\u53e3\u8fd8\u7a7a\u7740\u65f6\u6309\u5361\u7247\u4f1a\u6709\u7684\u9ad8\u5ea6\u5148\u6446\u597d(\u5bf9\u8bdd\u5361\u7247\u56fa\u5b9a\u9ad8;\u4efb\u52a1\u5361\u7247\u6309\u5185\u5bb9\u9ad8,\u5148\u6309\u6700\u77ee\u7684\u7b97),\u5185\u5bb9\u51fa\u6765\u65f6\u4e0d\u7528\u518d\u632a\u3002
 */
internal fun CapsuleController.placeCard() {
    val w = cardWindow ?: return
    val c = card ?: return
    val a = cardArea() ?: return
    windowOn?.overlays()?.area()?.let { cardHeight = CardDocking.maxHeight(it.height, a, room()) }
    val base = area(ime = false) ?: a
    val expected = if (c is CardView.Chat) cardHeight + 2 * room() else dp(PILL_DP)
    cardY = CardDocking.y(cardFraction, base, a, cardFull(base), maxOf(w.height, expected))
    cardTop = cardY
    w.place(OverlayPlacement(Gravity.TOP or Gravity.CENTER_HORIZONTAL, 0, cardY))
}

/** \u6700\u9ad8\u7684\u5361\u7247(\u5bf9\u8bdd\u5361\u7247)\u5728\u6ca1\u8ba9\u8f93\u5165\u6cd5\u7684\u8303\u56f4 [base] \u91cc\u7684\u7a97\u53e3\u9ad8(\u542b\u9634\u5f71\u8fb9):\u5361\u7247\u4e0a\u8fb9\u7684\u6bd4\u4f8b\u6309\u5b83\u7b97\u3002 */
internal fun CapsuleController.cardFull(base: DockArea): Int =
    CardDocking.maxHeight(windowOn?.overlays()?.area()?.height ?: 0, base, room()) + 2 * room()

/**
 * \u80fd\u62d6\u54ea\u91cc:\u80f6\u56ca\u548c\u90a3\u4e00\u6761\u6574\u4e2a\u80fd\u62d6;\u5361\u7247\u53ea\u6709\u6309\u7740\u6807\u9898\u680f\u80fd\u62d6(\u4e2d\u95f4\u4e0a\u4e0b\u6ed1\u662f\u6eda\u52a8),\u653e\u5927\u753b\u9762\u65f6\u4e0d\u80fd\u62d6\u3002
 * \u4e00\u9897\u548c\u80f6\u56ca\u8fd8\u80fd\u957f\u6309\u8bf4\u8bdd(\u90a3\u4e00\u6761\u4e0d\u80fd;\u8bed\u97f3\u8f93\u5165\u8bbe\u6210\u4e0d\u7528\u65f6\u4e5f\u4e0d\u80fd,\u957f\u6309\u7167\u65e7\u662f\u70b9\u6309)\u3002
 */
internal fun CapsuleController.applyDrag() {
    window?.draggable(drag)
    val talkable = canTalk()
    // \u8bf4\u7740\u8bf4\u7740\u4e0d\u80fd\u8bf4\u4e86(\u4f8b\u5982\u8fd9\u65f6 App \u4ea4\u5230\u4f60\u624b\u4e0a\u3001\u80f6\u56ca\u6362\u6210\u90a3\u4e00\u6761):\u8fd9\u4e00\u6bb5\u4e22\u6389,\u4e0d\u53d1——\u7528\u6237\u6ca1\u673a\u4f1a\u677e\u5f00\u9009\u843d\u70b9
    if (!talkable && talk.active) talk.abort()
    window?.holdable(talkHold.takeIf { talkable }, CapsuleTalk.HOLD_MS)
    cardWindow?.draggable(cardDrag, cardHandle.takeIf { !zoomed } ?: Rect())
}

/** \u5361\u7247\u62a5\u6765\u6807\u9898\u680f\u7684\u4f4d\u7f6e\u3002 */
internal fun CapsuleController.onHandle(r: Rect) {
    if (r == cardHandle) return
    cardHandle = r
    applyDrag()
}

/** \u677e\u624b\u540e\u6ed1\u5230\u8fb9\u4e0a;\u5173\u4e86\u52a8\u753b\u65f6\u76f4\u63a5\u6446\u8fc7\u53bb\u3002 */
internal fun CapsuleController.snapTo(fromX: Int, y: Int, toX: Int) {
    val w = window ?: return
    placedY = y
    if (animationsOff(context) || fromX == toX) {
        place()
        return
    }
    snap = ValueAnimator.ofInt(fromX, toX).setDuration(SNAP_MS).apply {
        addUpdateListener { w.place(OverlayPlacement(Gravity.TOP or Gravity.LEFT, it.animatedValue as Int, y)) }
        addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: android.animation.Animator) {
                snap = null
                place()
            }
        })
        start()
    }
}

/** \u8bfb\u5c4f\u65f6\u4ee3\u66ff\u62d6\u52a8:\u6362\u5230\u53e6\u4e00\u8fb9\u3002 */
internal fun CapsuleController.swapSide() {
    resetTaps()
    dock = dock.copy(side = if (dock.side == DockSide.Left) DockSide.Right else DockSide.Left)
    flags.setCapsuleDock(dock)
    place()
}
