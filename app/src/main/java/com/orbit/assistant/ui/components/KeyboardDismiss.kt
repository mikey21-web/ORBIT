package com.orbit.assistant.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalFocusManager

/** \u4e00\u5757\u6536\u952e\u76d8\u533a\u57df\u91cc\u767b\u8bb0\u7684\u8f93\u5165\u533a:\u5728\u54ea\u513f\u3001\u5f53\u524d\u6709\u6ca1\u6709\u7126\u70b9\u3002 */
private class KeyboardKeeper {
    val bounds = HashMap<Any, Rect>()
    val focused = HashSet<Any>()
    var area: LayoutCoordinates? = null
    fun contains(at: Offset) = bounds.values.any { it.contains(at) }
}

private val LocalKeyboardKeeper = staticCompositionLocalOf<KeyboardKeeper?> { null }

/**
 * \u5728\u8f93\u5165\u533a\u5916\u9762\u70b9\u4e00\u4e0b\u6216\u62d6\u52a8,\u5c31\u6e05\u6389\u7126\u70b9\u3001\u6536\u8d77\u952e\u76d8\u3002\u624b\u52bf\u672c\u8eab\u4e0d\u62e6,\u5916\u9762\u7684\u6309\u94ae\u7167\u5e38\u70b9\u5f97\u5230\u3001\u5217\u8868\u7167\u5e38\u80fd\u6ed1\u3002
 * \u53ea\u5728\u767b\u8bb0\u8fc7\u7684\u8f93\u5165\u533a([keepsKeyboard])\u6709\u7126\u70b9\u65f6\u624d\u52a8\u624b,\u5e73\u65f6\u4e0d\u5f71\u54cd\u9009\u4e2d\u6587\u5b57\u4e4b\u7c7b\u7684\u64cd\u4f5c\u3002
 * \u5bf9\u8bdd\u6846\u662f\u5355\u72ec\u7684\u7a97\u53e3,\u91cc\u9762\u6709\u8f93\u5165\u6846\u7684\u8bdd\u8981\u518d\u5305\u4e00\u5c42\u3002
 */
@Composable
fun KeyboardDismissArea(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val keeper = remember { KeyboardKeeper() }
    val focus = LocalFocusManager.current
    Box(
        modifier.onGloballyPositioned { keeper.area = it }.pointerInput(keeper) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                if (keeper.focused.isEmpty()) return@awaitEachGesture
                val at = keeper.area?.takeIf { it.isAttached }?.localToRoot(down.position) ?: return@awaitEachGesture
                if (keeper.contains(at)) return@awaitEachGesture
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed || (change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                        focus.clearFocus()
                        break
                    }
                }
            }
        },
    ) {
        CompositionLocalProvider(LocalKeyboardKeeper provides keeper, content = content)
    }
}

/** \u6807\u51fa\u4e00\u5757\u8f93\u5165\u533a(\u8f93\u5165\u6846,\u6216\u8fde\u540c\u65c1\u8fb9\u6309\u94ae\u7684\u6574\u6761\u8f93\u5165\u680f):\u5728\u91cc\u9762\u70b9\u4e0d\u6536\u952e\u76d8\u3002 */
@Composable
fun Modifier.keepsKeyboard(): Modifier {
    val keeper = LocalKeyboardKeeper.current ?: return this
    val key = remember { Any() }
    DisposableEffect(keeper) {
        onDispose { keeper.bounds.remove(key); keeper.focused.remove(key) }
    }
    return this
        .onGloballyPositioned { keeper.bounds[key] = it.boundsInRoot() }
        .onFocusChanged { if (it.hasFocus) keeper.focused.add(key) else keeper.focused.remove(key) }
}
