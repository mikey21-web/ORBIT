package com.orbit.assistant.core.testing

import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.core.screen.uistate.ScreenPort
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import com.orbit.assistant.core.screen.uistate.UiElement

/** \u5267\u672c\u91cc\u7684\u4e00\u5c4f\u3002 */
data class Screen(val app: String, val elements: List<UiElement>)

fun button(ref: String, name: String, y: Int = 500) =
    UiElement(ref, "button", name, 540, y * 24 / 10, listOf(0, y - 40, 999, y + 40), null, true, false, false)

fun label(ref: String, name: String, y: Int = 200) =
    UiElement(ref, "text", name, 540, y * 24 / 10, listOf(0, y - 40, 999, y + 40), null, false, false, false)

fun field(ref: String, name: String, y: Int = 900, hint: Boolean = true) =
    UiElement(ref, "edit", name, 540, y * 24 / 10, listOf(0, y - 40, 999, y + 40), null, true, true, false, hint = hint)

/**
 * \u6309\u5267\u672c\u6362\u5c4f\u7684\u624b\u673a\u5c4f\u5e55:\u8bfb\u5c4f(\u7f16\u53f7 s1\u3001s2…)\u7ed9\u51fa\u5f53\u524d\u4e00\u5c4f;\u6bcf\u4e2a\u5199\u64cd\u4f5c\u53d6 [results] \u91cc\u7684\u4e0b\u4e00\u4e2a\u7ed3\u679c(\u7528\u5b8c\u4e3a Ok(changed=true)),
 * \u7ed3\u679c\u662f\u753b\u9762\u53d8\u4e86\u7684 Ok \u5c31\u6362\u5230\u4e0b\u4e00\u5c4f(\u6700\u540e\u4e00\u5c4f\u4e4b\u540e\u505c\u5728\u6700\u540e\u4e00\u5c4f)\u3002\u4e0d\u767b\u8bb0\u7f16\u53f7\u7684 peek \u7f16\u53f7 p1\u3001p2…\u3002
 */
class ScriptedScreen(private val screens: List<Screen>, results: List<ActionResult> = emptyList()) : ScreenPort {
    private val results = ArrayDeque(results)
    private var index = 0
    private var reads = 0
    private var peeks = 0
    val calls = mutableListOf<String>()
    val current: Screen get() = screens[index]

    private fun read(id: String) = ScreenSnapshot(id, current.app, current.elements, 1080, 2400)
    override suspend fun snapshot() = read("s${++reads}")
    override suspend fun peek() = read("p${++peeks}")
    override suspend fun screenshotPng(): ByteArray? = null

    private fun act(what: String): ActionResult {
        calls += what
        val r = results.removeFirstOrNull() ?: ActionResult.Ok(changed = true)
        if (r is ActionResult.Ok && r.changed != false && index < screens.lastIndex) index++
        return r
    }

    override suspend fun tapRef(ref: String, snapshotId: String) = act("tap $ref $snapshotId")
    override suspend fun tapXY(x: Int, y: Int) = act("tapXY $x $y")
    override suspend fun typeText(ref: String?, snapshotId: String?, text: String) = act("type $ref $text")
    override suspend fun clearText(ref: String?, snapshotId: String?) = act("clear $ref")
    override suspend fun scroll(ref: String?, snapshotId: String?, down: Boolean) = act("scroll $down")
    override suspend fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Long) = act("phone_swipe")
    override suspend fun back() = act("phone_back")
    override suspend fun pressKey(keyCode: Int) = act("key $keyCode")
    override suspend fun openApp(packageName: String, cold: Boolean) = act("open $packageName")
    override suspend fun waitStable(timeoutMs: Long) = true
    override suspend fun listApps() = screens.map { it.app }.distinct().map { it to it }
}
