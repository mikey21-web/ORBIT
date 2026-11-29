package com.orbit.assistant.cap.phone.a11y

import android.view.accessibility.AccessibilityNodeInfo
import com.orbit.assistant.core.cap.phone.PHONE_SNAPSHOT_PREFIX
import com.orbit.assistant.core.screen.uistate.ElementLocator
import com.orbit.assistant.core.screen.uistate.UiElement
import java.util.UUID

/** \u624b\u673a\u8bfb\u5c4f\u7684 snapshotId:\u624b\u673a\u7684\u524d\u7f00\u52a0\u968f\u673a\u4e32(\u770b\u7f16\u53f7\u5c31\u77e5\u9053\u662f\u624b\u673a\u7684,\u548c\u7f51\u9875\u7684\u5206\u5f97\u5f00)\u3002 */
internal fun snapshotId(): String = PHONE_SNAPSHOT_PREFIX + UUID.randomUUID()

/** \u5feb\u7167\u91cc\u7684\u4e00\u4e2a\u5143\u7d20:\u4ea4\u7ed9\u6a21\u578b\u7684 [element]\u3001\u8ba4\u5143\u7d20\u7528\u7684 [locator]\u3001\u53ef\u76f4\u63a5\u64cd\u4f5c\u7684 [node]\u3002 */
internal class NodeEntry(val element: UiElement, val locator: ElementLocator, val node: AccessibilityNodeInfo)

internal class NodeSnapshot(val id: String, val entries: List<NodeEntry>) {
    val locators: List<ElementLocator> get() = entries.map { it.locator }
}

/**
 * \u7f16\u53f7\u767b\u8bb0\u8868:\u6bcf\u6b21\u5feb\u7167\u91cd\u65b0\u7f16\u53f7(@e1 \u8d77),\u53ea\u8ba4\u6700\u8fd1\u51e0\u6b21\u5feb\u7167\u7684\u7f16\u53f7\u3002
 * \u6700\u65b0\u5feb\u7167\u7684\u7f16\u53f7\u53ef\u4ee5\u76f4\u63a5\u7528;\u66f4\u65e9\u7684\u5feb\u7167\u53ea\u62ff\u6765\u6309\u539f\u5143\u7d20\u7279\u5f81\u91cd\u65b0\u5b9a\u4f4d\u3002
 */
internal class NodeIds(private val keep: Int = 4) {
    sealed interface Lookup {
        class Current(val entry: NodeEntry, val snapshot: NodeSnapshot) : Lookup
        class Old(val entry: NodeEntry, val snapshot: NodeSnapshot) : Lookup
        data object Unknown : Lookup
    }

    private val history = ArrayDeque<NodeSnapshot>()

    @Synchronized
    fun put(snapshot: NodeSnapshot) {
        history.addFirst(snapshot)
        while (history.size > keep) history.removeLast()
    }

    @Synchronized
    fun clear() { history.clear() }

    @Synchronized
    fun current(): NodeSnapshot? = history.firstOrNull()

    @Synchronized
    fun lookup(ref: String, snapshotId: String): Lookup {
        val index = ref.removePrefix("@e").toIntOrNull()?.minus(1) ?: return Lookup.Unknown
        val i = history.indexOfFirst { it.id == snapshotId }
        if (i < 0) return Lookup.Unknown
        val snap = history[i]
        val entry = snap.entries.getOrNull(index) ?: return Lookup.Unknown
        return if (i == 0) Lookup.Current(entry, snap) else Lookup.Old(entry, snap)
    }
}
