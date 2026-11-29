package com.orbit.assistant.cap.phone.a11y

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.orbit.assistant.core.cap.phone.WheelMath
import com.orbit.assistant.core.screen.uistate.ElementLocator
import com.orbit.assistant.core.screen.uistate.UiElement
import com.orbit.assistant.core.screen.uistate.UiStates
import com.orbit.assistant.core.screen.uistate.UiTreeNode
import com.orbit.assistant.core.screen.uistate.UiWindowTree
import com.orbit.assistant.core.screen.uistate.ambiguousFieldReadback
import com.orbit.assistant.core.screen.uistate.normalize

/**
 * \u8bfb\u4e00\u6b21\u5c4f\u7684\u7ed3\u679c\u3002[hash] \u8986\u76d6\u6240\u6709\u53ef\u89c1\u8282\u70b9(\u542b\u6807\u6210\u300c\u5bf9\u65e0\u969c\u788d\u4e0d\u91cd\u8981\u300d\u7684)\u7684\u6587\u5b57\u3001\u7c7b\u578b\u3001\u4f4d\u7f6e\u3001\u52fe\u9009\u3001
 * \u8f93\u5165\u7126\u70b9\u548c\u5149\u6807/\u9009\u533a,\u7528\u6765\u5224\u65ad\u754c\u9762\u53d8\u6ca1\u53d8:\u70b9\u8f93\u5165\u6846\u53ea\u6362\u4e86\u7126\u70b9\u4e5f\u7b97\u53d8\u4e86\u3002
 */
internal class ScreenRead(
    val entries: List<NodeEntry>,
    val hash: Long,
    val texts: List<String>,
    val passwordField: Boolean,
    val hasAppWindow: Boolean,
    val topPackage: String?,
    val windows: List<UiWindowTree> = emptyList(),
    /** \u6709\u5e94\u7528\u7a97\u53e3(\u4e0d\u7ba1\u6839\u8282\u70b9\u8bfb\u4e0d\u8bfb\u5f97\u5230)\u3002 */
    val anyAppWindow: Boolean = hasAppWindow,
)

/** \u4ece\u67d0\u5757\u5c4f\u7684\u7a97\u53e3\u91cc\u8bfb\u51fa\u5143\u7d20\u5217\u8868\u3001\u754c\u9762\u6307\u7eb9\u548c\u8bca\u65ad\u7528\u7684\u6587\u5b57\u3002 */
internal object ScreenReader {
    private const val MIN_SIZE = 5
    private const val MAX_DEPTH = 80
    private const val AGGREGATE_MAX = 60

    // \u8f93\u5165\u6cd5\u4e0e\u65e0\u969c\u788d\u6d6e\u5c42\u4e0d\u5c5e\u4e8e\u88ab\u64cd\u4f5c\u7684 App
    private val SKIPPED_TYPES = setOf(
        AccessibilityWindowInfo.TYPE_INPUT_METHOD,
        AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY,
        AccessibilityWindowInfo.TYPE_MAGNIFICATION_OVERLAY,
        AccessibilityWindowInfo.TYPE_SPLIT_SCREEN_DIVIDER,
    )

    /** \u4ece\u4e0a\u5230\u4e0b\u6392\u597d\u7684\u3001\u5c5e\u4e8e\u754c\u9762\u5185\u5bb9\u7684\u7a97\u53e3\u3002 */
    fun contentWindows(windows: List<AccessibilityWindowInfo>): List<AccessibilityWindowInfo> =
        windows.filter { it.type !in SKIPPED_TYPES }.sortedByDescending { it.layer }

    // \u6700\u4e0a\u9762\u7684\u5e94\u7528\u7a97\u53e3\u53ef\u80fd\u662f\u8bfb\u4e0d\u5230\u5185\u5bb9\u7684\u6d6e\u5c42(\u5f39\u51fa\u83dc\u5355\u3001\u8f93\u5165\u6846\u7684\u9009\u5b57\u6d6e\u7a97\u7b49),\u8df3\u8fc7\u5b83\u4eec
    fun topPackage(windows: List<AccessibilityWindowInfo>): String? =
        contentWindows(windows).filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            .firstNotNullOfOrNull { it.root?.packageName?.toString() }

    fun read(windows: List<AccessibilityWindowInfo>, width: Int, height: Int): ScreenRead {
        val content = contentWindows(windows)
        val entries = mutableListOf<NodeEntry>()
        val texts = mutableListOf<String>()
        val seen = HashSet<String>()
        var hash = FNV_OFFSET
        var password = false
        var lastLabel: String? = null
        val rect = Rect()

        fun visit(n: AccessibilityNodeInfo, depth: Int, inList: Boolean): List<UiTreeNode> {
            if (depth > MAX_DEPTH) return emptyList()
            val visible = n.isVisibleToUser
            val editable = visible && canSetText(n)
            var ref: String? = null
            var clippedBounds = listOf(0, 0, 0, 0)
            if (visible) {
                n.getBoundsInScreen(rect)
                hash = mix(hash, n.className, n.text, n.contentDescription, rect.flattenToString(),
                    states(n))
                if (n.isPassword) password = true
                val own = if (n.isPassword) n.hintText?.toString()?.trim()?.ifEmpty { null } else ownLabel(n)
                own?.let(texts::add)
                clip(rect, width, height)
                clippedBounds = listOf(normalize(rect.left, width), normalize(rect.top, height),
                    normalize(rect.right, width), normalize(rect.bottom, height))
                val usable = rect.width() >= MIN_SIZE && rect.height() >= MIN_SIZE
                val interactive = n.isClickable || editable || n.isScrollable
                if (usable && (own != null || interactive)) {
                    val label = labelOf(n, own)
                    val role = roleOf(n)
                    if (seen.add("$role|$label|${rect.flattenToString()}")) {
                        val id = "@e${entries.size + 1}"
                        ref = id
                        val rid = n.viewIdResourceName
                        val element = UiElement(
                            ref = id, role = role, name = label,
                            centerX = rect.centerX(), centerY = rect.centerY(),
                            bounds = listOf(
                                normalize(rect.left, width), normalize(rect.top, height),
                                normalize(rect.right, width), normalize(rect.bottom, height),
                            ),
                            // \u8f93\u5165\u6846\u603b\u5e26\u4e0a\u8d44\u6e90 ID:\u56de\u8f66\u524d\u8981\u9760\u5b83\u8ba4\u51fa\u641c\u7d22\u6846(\u540d\u5b57\u5e38\u5e38\u53ea\u662f\u63a8\u8350\u8bcd)
                            resourceId = if (label.isEmpty() || editable) readableResourceId(rid) else null,
                            clickable = n.isClickable, editable = editable, scrollable = n.isScrollable,
                            hint = own != null && showingHint(n),
                            focused = n.isFocused,
                            secret = n.isPassword,
                            placeholder = if (editable) n.hintText?.toString()?.trim()?.ifEmpty { null } else null,
                            // \u5b89\u5353\u7684\u641c\u7d22\u6846\u63a7\u4ef6(SearchView \u91cc\u7684\u8f93\u5165\u6846)\u6309\u7c7b\u540d\u8ba4
                            searchField = editable && n.className?.toString()?.contains("Search", ignoreCase = true) == true,
                            states = uiStates(n),
                        )
                        val locator = ElementLocator(role, label, rid, rect.centerX(), rect.centerY(), lastLabel, element.hint, inList)
                        entries += NodeEntry(element, locator, n)
                        if (label.isNotEmpty()) lastLabel = label
                    }
                }
            }
            val childrenInList = inList || isList(n)
            val children = buildList {
                for (i in 0 until n.childCount) n.getChild(i)?.let { addAll(visit(it, depth + 1, childrenInList)) }
            }
            if (!visible) return children
            return listOf(UiTreeNode(
                role = roleOf(n), bounds = clippedBounds, ref = ref,
                text = n.text?.toString()?.takeUnless { n.isPassword || it.isBlank() },
                description = n.contentDescription?.toString()?.takeUnless { n.isPassword || it.isBlank() },
                hintText = n.hintText?.toString()?.takeUnless { it.isBlank() },
                resourceId = n.viewIdResourceName,
                clickable = n.isClickable, editable = editable, scrollable = n.isScrollable,
                checkable = n.isCheckable, checked = n.isChecked, selected = n.isSelected,
                enabled = n.isEnabled, focused = n.isFocused, secret = n.isPassword,
                wheel = isWheel(n),
                children = children,
            ))
        }

        val trees = content.map { w ->
            val root = w.root
            UiWindowTree(
                id = w.id,
                type = when (w.type) {
                    AccessibilityWindowInfo.TYPE_APPLICATION -> "application"
                    AccessibilityWindowInfo.TYPE_SYSTEM -> "system"
                    else -> "other"
                },
                layer = w.layer, title = w.title?.toString(), packageName = root?.packageName?.toString(),
                active = w.isActive, focused = w.isFocused,
                nodes = root?.let { visit(it, 0, false) }.orEmpty(),
            )
        }
        return ScreenRead(
            entries = entries,
            hash = hash,
            texts = texts,
            passwordField = password,
            hasAppWindow = content.any { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && it.root != null },
            anyAppWindow = content.any { it.type == AccessibilityWindowInfo.TYPE_APPLICATION },
            topPackage = topPackage(windows),
            windows = trees,
        )
    }

    /** \u5355\u4e2a\u8282\u70b9\u5f53\u524d\u7684\u7279\u5f81(\u4e0d\u542b\u4e0a\u4e0b\u6587);\u8282\u70b9\u4e0d\u53ef\u89c1\u6216\u592a\u5c0f\u65f6\u4e3a null\u3002 */
    fun locatorOf(n: AccessibilityNodeInfo, width: Int, height: Int): ElementLocator? {
        if (!n.isVisibleToUser) return null
        val rect = Rect().also { n.getBoundsInScreen(it) }
        clip(rect, width, height)
        if (rect.width() < MIN_SIZE || rect.height() < MIN_SIZE) return null
        val own = ownLabel(n)
        return ElementLocator(
            roleOf(n), labelOf(n, own), n.viewIdResourceName, rect.centerX(), rect.centerY(), null,
            hint = own != null && showingHint(n), inList = inList(n),
        )
    }

    /**
     * \u770b\u4e0a\u53bb\u662f\u6eda\u8f6e\u9009\u62e9\u5668:\u539f\u7248\u7684\u6570\u5b57\u6eda\u8f6e\u63a7\u4ef6,\u6216\u80fd\u6eda\u3001\u91cc\u9762\u662f\u51e0\u9879\u5728\u6b63\u4e2d\u7ad6\u7740\u7b49\u8ddd\u6392\u5f00\u7684\u77ed\u503c(\u89c4\u5219\u89c1 [WheelMath.looksLikeWheel],
     * \u5b81\u53ef\u6f0f\u8ba4)\u3002\u6709\u4e00\u9879\u8bfb\u4e0d\u51fa\u5b57\u5c31\u4e0d\u7b97\u3002
     */
    fun isWheel(n: AccessibilityNodeInfo): Boolean {
        if (n.className?.toString()?.endsWith("NumberPicker") == true) return true
        if (!n.isScrollable || n.childCount !in 3..12) return false
        val box = Rect().also(n::getBoundsInScreen)
        val r = Rect()
        val items = mutableListOf<WheelMath.Item>()
        for (i in 0 until n.childCount) {
            val c = n.getChild(i) ?: continue
            if (!c.isVisibleToUser) continue
            val label = ownLabel(c) ?: c.takeIf { it.childCount == 1 }?.getChild(0)?.let(::ownLabel) ?: return false
            c.getBoundsInScreen(r)
            items += WheelMath.Item(label, r.centerX(), r.centerY())
        }
        return WheelMath.looksLikeWheel(items.sortedBy { it.centerY }, box.left, box.right)
    }

    /** \u5217\u8868\u7c7b\u5bb9\u5668:\u5b50\u9879\u4f1a\u590d\u7528,\u540c\u4e00\u4f4d\u7f6e\u53ef\u80fd\u6362\u6210\u522b\u7684\u6761\u76ee\u3002 */
    private fun isList(n: AccessibilityNodeInfo): Boolean {
        if (n.collectionInfo != null) return true
        val cls = n.className?.toString() ?: return false
        return cls.endsWith("RecyclerView") || cls.endsWith("ListView") || cls.endsWith("GridView")
    }

    private fun inList(n: AccessibilityNodeInfo): Boolean {
        var p = n.parent
        var depth = 0
        while (p != null && depth++ < MAX_DEPTH) {
            if (isList(p)) return true
            p = p.parent
        }
        return false
    }

    private fun clip(rect: Rect, width: Int, height: Int) {
        if (!rect.intersect(0, 0, width, height)) rect.setEmpty()
    }

    private fun roleOf(n: AccessibilityNodeInfo) = n.className?.toString()?.substringAfterLast('.')?.ifEmpty { null } ?: "View"

    fun labelOf(n: AccessibilityNodeInfo, own: String? = ownLabel(n)) = own ?: if (n.isClickable) descendantLabel(n) else ""

    /** \u53ea\u7b97\u754c\u9762\u6307\u7eb9,\u4e0d\u5efa\u5143\u7d20\u8868(\u52a8\u4f5c\u524d\u540e\u6bd4\u5bf9\u7528)\u3002 */
    fun hash(windows: List<AccessibilityWindowInfo>): Long {
        var hash = FNV_OFFSET
        val rect = Rect()
        fun visit(n: AccessibilityNodeInfo, depth: Int) {
            if (depth > MAX_DEPTH) return
            if (n.isVisibleToUser) {
                n.getBoundsInScreen(rect)
                hash = mix(hash, n.className, n.text, n.contentDescription, rect.flattenToString(),
                    states(n))
            }
            for (i in 0 until n.childCount) n.getChild(i)?.let { visit(it, depth + 1) }
        }
        for (w in contentWindows(windows)) w.root?.let { visit(it, 0) }
        return hash
    }

    /** \u5224\u52a8\u4f5c\u6548\u679c\u7528\u7684\u63a7\u4ef6\u72b6\u6001(\u548c [hash] \u770b\u7684\u540c\u4e00\u6279)\u3002 */
    @Suppress("DEPRECATION")
    private fun uiStates(n: AccessibilityNodeInfo): Set<String> = buildSet {
        if (n.isChecked) add(UiStates.CHECKED)
        if (n.isSelected) add(UiStates.SELECTED)
        if (!n.isEnabled) add(UiStates.DISABLED)
    }

    // isChecked \u5728 API 36 \u8d77\u88ab\u4e09\u6001\u7684 checked \u53d6\u4ee3;minSdk 30 \u4ecd\u9700\u7528\u5b83
    @Suppress("DEPRECATION")
    private fun states(n: AccessibilityNodeInfo) =
        "${n.isChecked}${n.isSelected}${n.isEnabled}${n.isFocused}${n.textSelectionStart}:${n.textSelectionEnd}"

    /** \u8282\u70b9\u81ea\u5df1\u7684\u540d\u5b57:\u6587\u5b57(\u63d0\u793a\u8bed\u4e5f\u7b97,\u8f93\u5165\u6846\u9760\u5b83\u8bf4\u660e\u7528\u9014),\u6ca1\u6709\u5c31\u7528\u5185\u5bb9\u63cf\u8ff0\u3002 */
    fun ownLabel(n: AccessibilityNodeInfo): String? {
        val text = n.text?.toString()?.trim()
        if (!text.isNullOrEmpty()) return text
        val desc = n.contentDescription?.toString()?.trim()
        if (!desc.isNullOrEmpty()) return desc
        return n.hintText?.toString()?.trim()?.ifEmpty { null }
    }

    /**
     * \u8282\u70b9\u4e0a\u663e\u793a\u7684\u662f\u63d0\u793a\u8bed:\u7cfb\u7edf\u6807\u4e86 showingHintText,\u6216\u6ca1\u6709\u5b9e\u9645\u6587\u5b57\u3001\u540d\u5b57\u6765\u81ea\u63d0\u793a\u8bed,
     * \u6216\u62a5\u51fa\u7684\u6587\u5b57\u5c31\u662f\u63d0\u793a\u8bed\u672c\u8eab(\u6709\u7684\u8f93\u5165\u6846\u4e0d\u8bbe\u90a3\u4e2a\u6807\u8bb0)\u3002
     */
    private fun showingHint(n: AccessibilityNodeInfo): Boolean {
        if (n.isShowingHintText) return true
        val hint = n.hintText?.toString()?.trim()
        if (hint.isNullOrEmpty()) return false
        val text = n.text?.toString()?.trim()
        return if (text.isNullOrEmpty()) n.contentDescription.isNullOrBlank() else text == hint
    }

    /** \u8f93\u5165\u6846\u6b63\u5728\u663e\u793a\u7684\u63d0\u793a\u8bed;\u6ca1\u5728\u663e\u793a\u63d0\u793a\u8bed\u65f6\u4e3a null\u3002 */
    fun placeholderOf(n: AccessibilityNodeInfo): String? =
        if (showingHint(n)) n.text?.toString()?.trim()?.ifEmpty { null } ?: n.hintText?.toString()?.trim() else null

    /** Some accessibility providers expose the action without setting the editable flag. */
    fun canSetText(n: AccessibilityNodeInfo): Boolean =
        n.isEditable || n.actionList.any { it.id == AccessibilityNodeInfo.ACTION_SET_TEXT }

    /**
     * \u8f93\u5165\u6846\u91cc\u7528\u6237\u53ef\u89c1\u7684\u5b9e\u9645\u6587\u5b57;\u663e\u793a\u7684\u662f\u63d0\u793a\u8bed\u65f6\u4e3a\u7a7a\u4e32,\u5bc6\u7801\u6846\u8bfb\u4e0d\u51fa\u65f6\u4e3a null\u3002
     * [placeholder] \u662f\u8f93\u5165\u524d\u770b\u5230\u7684\u63d0\u793a\u8bed:\u6709\u7684\u8f93\u5165\u6846\u6253\u5b57\u540e\u4e0d\u518d\u6807\u300c\u663e\u793a\u63d0\u793a\u8bed\u300d,\u5374\u4ecd\u628a\u5b83\u5f53\u6587\u5b57\u62a5\u51fa\u6765,\u8fd9\u65f6\u4e5f\u7b97\u7a7a\u3002
     * \u4f46\u8981\u8f93\u5165\u7684 [typing] \u672c\u8eab\u5c31\u7b49\u4e8e\u63d0\u793a\u8bed\u65f6,\u6ca1\u6807\u300c\u663e\u793a\u63d0\u793a\u8bed\u300d\u7684\u540c\u6837\u6587\u5b57\u5c31\u5f53\u4f5c\u5df2\u8f93\u5165\u3002
     * \u8bfb\u56de\u5448\u300c\u63d0\u793a\u8bed + \u7a7a\u767d + \u76ee\u6807\u6587\u5b57\u300d\u65f6\u65e0\u6cd5\u5206\u6e05\u6807\u7b7e\u548c\u7528\u6237\u6b63\u6587,\u8fd4\u56de null,\u4e0d\u5220\u524d\u7f00\u4e5f\u4e0d\u89e6\u53d1\u91cd\u5199\u3002
     */
    fun fieldText(n: AccessibilityNodeInfo, placeholder: String? = null, typing: String? = null): String? {
        if (n.isPassword) return null
        if (n.isShowingHintText) return ""
        val text = n.text?.toString() ?: return ""
        val shown = text.trim()
        if (typing != null && shown == typing.trim()) return text
        if (showingHint(n) || (placeholder != null && shown == placeholder)) return ""
        if (ambiguousFieldReadback(shown, placeholder, typing)) return null
        return text
    }

    /** \u6ca1\u540d\u5b57\u7684\u53ef\u70b9\u5bb9\u5668\u7528\u5b50\u8282\u70b9\u7684\u6587\u5b57\u5f53\u540d\u5b57\u3002 */
    private fun descendantLabel(n: AccessibilityNodeInfo): String {
        val parts = mutableListOf<String>()
        fun walk(c: AccessibilityNodeInfo, depth: Int) {
            if (depth > 6 || parts.joinToString(" ").length > AGGREGATE_MAX) return
            for (i in 0 until c.childCount) {
                val child = c.getChild(i) ?: continue
                if (!child.isVisibleToUser) continue
                ownLabel(child)?.let { if (it !in parts) parts += it }
                walk(child, depth + 1)
            }
        }
        walk(n, 0)
        val joined = parts.joinToString(" ")
        return if (joined.length > AGGREGATE_MAX) joined.take(AGGREGATE_MAX) + "…" else joined
    }

    /** `com.x:id/cart_icon` → `cart_icon`;\u6df7\u6dc6\u8fc7\u7684\u77ed\u540d\u8ba4\u4e0d\u51fa\u7528\u9014,\u4e0d\u7ed9\u3002 */
    private fun readableResourceId(id: String?): String? {
        val short = id?.substringAfterLast('/') ?: return null
        return short.takeIf { Regex("^[A-Za-z0-9_]{4,}$").matches(it) && Regex("[A-Za-z]{3}").containsMatchIn(it) }
    }

    private const val FNV_OFFSET = -0x340d631b7bdddcdbL
    private const val FNV_PRIME = 0x100000001b3L

    private fun mix(h0: Long, vararg parts: Any?): Long {
        var h = h0
        for (p in parts) {
            val s = p?.toString() ?: "\u0000"
            for (c in s) h = (h xor c.code.toLong()) * FNV_PRIME
            h = (h xor 0x1f) * FNV_PRIME
        }
        return h
    }
}
