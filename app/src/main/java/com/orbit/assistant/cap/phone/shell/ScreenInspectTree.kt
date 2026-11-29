package com.orbit.assistant.cap.phone.shell

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** \u53ea\u8bfb\u8bfb\u5c4f\u65f6\u770b\u5230\u7684\u4e00\u4e2a\u63a7\u4ef6;\u771f\u673a\u4e0a\u5305\u7740 AccessibilityNodeInfo,\u6d4b\u8bd5\u91cc\u6362\u6210\u5047\u7684\u3002 */
internal interface InspectNode {
    val packageName: CharSequence?
    val className: CharSequence?
    val resourceId: String?
    val text: CharSequence?
    val description: CharSequence?
    val isPassword: Boolean
    /** left, top, right, bottom(\u5c4f\u5e55\u5750\u6807)\u3002 */
    val bounds: IntArray
    val isClickable: Boolean
    val isEditable: Boolean
    val isEnabled: Boolean
    val isVisible: Boolean
    val childCount: Int
    fun child(index: Int): InspectNode?
    /** \u7528\u5b8c\u4ea4\u8fd8(\u65e7\u7cfb\u7edf\u4e0a\u8981\u56de\u6536\u8282\u70b9)\u3002 */
    fun release()
}

/**
 * \u4e00\u6b21\u8bfb\u5c4f\u7684\u4e0a\u9650:\u63a7\u4ef6\u603b\u6570\u3001\u6811\u7684\u6df1\u5ea6\u3001\u6bcf\u6bb5\u6587\u5b57\u7684\u957f\u5ea6,\u4ee5\u53ca\u6574\u6b21\u8f93\u51fa\u7684\u5927\u81f4\u5b57\u7b26\u6570([maxOutput],
 * \u6bcf\u4e2a\u63a7\u4ef6\u6309 [ScreenInspectTree.NODE_OVERHEAD] \u4e2a\u5b57\u7b26\u7684\u5b57\u6bb5\u5f00\u9500\u52a0\u4e0a\u5404\u6bb5\u6587\u5b57\u7b97)\u3002\u8d85\u51fa\u54ea\u4e00\u9879\u5c31\u8bb0\u8fdb [truncatedBy]\u3002
 */
internal class InspectBudget(
    val maxNodes: Int = ScreenInspectTree.MAX_NODES,
    val maxDepth: Int = ScreenInspectTree.MAX_DEPTH,
    val maxText: Int = ScreenInspectTree.MAX_TEXT,
    val maxOutput: Long = ScreenInspectTree.MAX_OUTPUT,
) {
    var nodes = 0
    /** \u5df2\u7ecf\u5199\u51fa\u7684\u5927\u81f4\u5b57\u7b26\u6570\u3002 */
    var output = 0L
    /** \u56e0\u4e3a\u54ea\u51e0\u9879\u4e0a\u9650\u622a\u65ad\u4e86:`nodes`\u3001`depth`\u3001`text`\u3001`output`(\u6309\u5148\u540e)\u3002 */
    val truncatedBy = LinkedHashSet<String>()
    val truncated: Boolean get() = truncatedBy.isNotEmpty()

    fun cut(reason: String) { truncatedBy += reason }

    /** \u518d\u5199 [chars] \u4e2a\u5b57\u7b26\u8fd8\u5728\u603b\u4e0a\u9650\u5185\u5c31\u8bb0\u4e0a\u5e76\u8fd4\u56de\u771f;\u5426\u5219\u8bb0\u4e0b\u622a\u65ad\u3002 */
    fun charge(chars: Long): Boolean {
        if (output + chars > maxOutput) {
            cut(ScreenInspectTree.CUT_OUTPUT)
            return false
        }
        output += chars
        return true
    }
}

/**
 * \u628a\u63a7\u4ef6\u6811\u5199\u6210 JSON\u3002\u5bc6\u7801\u6846(\u4ee5\u53ca\u5b83\u4e0b\u9762\u7684\u6240\u6709\u5b50\u63a7\u4ef6)\u4e0d\u5199\u6587\u5b57\u548c\u63cf\u8ff0,\u53ea\u6807 `password: true`;
 * \u8d85\u51fa [InspectBudget] \u7684\u90e8\u5206\u4e0d\u8bfb(\u8fde\u5b50\u8282\u70b9\u90fd\u4e0d\u53bb\u53d6),\u53ea\u8bb0\u4e0b\u622a\u65ad\u7684\u539f\u56e0\u3002
 */
internal object ScreenInspectTree {
    const val MAX_NODES = 2_500
    const val MAX_DEPTH = 60
    const val MAX_TEXT = 1_000
    /** \u6574\u6b21\u8f93\u51fa\u7684\u5b57\u7b26\u4e0a\u9650;CLI \u6700\u591a\u6536 4 MiB,\u6309 UTF-8 \u6bcf\u5b57\u7b26\u6700\u591a 3 \u5b57\u8282\u7559\u51fa\u4f59\u91cf\u3002 */
    const val MAX_OUTPUT = 1_000_000L
    /** \u4e00\u4e2a\u63a7\u4ef6\u9664\u6587\u5b57\u5916\u7684\u5b57\u6bb5(\u952e\u540d\u3001\u5e03\u5c14\u3001\u5750\u6807\u3001\u62ec\u53f7)\u5927\u7ea6\u5360\u7684\u5b57\u7b26\u6570\u3002 */
    const val NODE_OVERHEAD = 220L
    const val CUT_NODES = "nodes"
    const val CUT_DEPTH = "depth"
    const val CUT_TEXT = "text"
    const val CUT_OUTPUT = "output"

    /** [node] \u7531\u8fd9\u91cc\u4ea4\u8fd8;\u8d85\u51fa\u603b\u6570\u3001\u6df1\u5ea6\u6216\u8f93\u51fa\u4e0a\u9650\u65f6\u8fd4\u56de null\u3002 */
    fun node(node: InspectNode, budget: InspectBudget, depth: Int = 0, inSecret: Boolean = false): JsonObject? {
        try {
            if (budget.nodes >= budget.maxNodes) { budget.cut(CUT_NODES); return null }
            if (depth >= budget.maxDepth) { budget.cut(CUT_DEPTH); return null }
            val secret = inSecret || node.isPassword
            val fields = listOf(
                "package" to plain(node.packageName, budget),
                "class" to plain(node.className, budget),
                "resource_id" to plain(node.resourceId, budget),
                "text" to if (secret) JsonNull else plain(node.text, budget),
                "description" to if (secret) JsonNull else plain(node.description, budget),
            )
            val chars = NODE_OVERHEAD + fields.sumOf { (_, v) -> if (v is JsonNull) 0L else v.content.length.toLong() }
            if (!budget.charge(chars)) return null
            budget.nodes++
            val children = buildJsonArray {
                val count = node.childCount
                for (i in 0 until count) {
                    if (budget.nodes >= budget.maxNodes) { budget.cut(CUT_NODES); break }
                    if (depth + 1 >= budget.maxDepth) { budget.cut(CUT_DEPTH); break }
                    if (budget.output + NODE_OVERHEAD > budget.maxOutput) { budget.cut(CUT_OUTPUT); break }
                    val child = node.child(i) ?: continue
                    node(child, budget, depth + 1, secret)?.let { add(it) }
                }
            }
            return buildJsonObject {
                for ((k, v) in fields) put(k, v)
                put("password", secret)
                put("bounds", bounds(node.bounds))
                put("clickable", node.isClickable)
                put("editable", node.isEditable)
                put("enabled", node.isEnabled)
                put("visible", node.isVisible)
                put("children", children)
            }
        } finally {
            node.release()
        }
    }

    fun plain(value: CharSequence?, budget: InspectBudget): JsonPrimitive {
        if (value == null) return JsonNull
        val s = value.toString()
        if (s.length <= budget.maxText) return JsonPrimitive(s)
        budget.cut(CUT_TEXT)
        // \u4e0d\u628a\u4e00\u4e2a\u5b57\u7b26\u7684\u4ee3\u7406\u5bf9\u5207\u6210\u4e24\u534a
        val end = if (s[budget.maxText - 1].isHighSurrogate()) budget.maxText - 1 else budget.maxText
        return JsonPrimitive(s.substring(0, end))
    }

    /** \u7a97\u53e3\u7684\u8bfb\u53d6\u987a\u5e8f:\u83b7\u5f97\u7126\u70b9\u7684\u5728\u524d,\u5176\u6b21\u662f\u6d3b\u52a8\u7684,\u5176\u4f59\u6309\u663e\u793a\u5c4f\u3001\u7cfb\u7edf\u7ed9\u7684\u987a\u5e8f;\u9884\u7b97\u5148\u7ed9\u524d\u9762\u7684\u3002 */
    fun <W> windowOrder(windows: List<W>, focused: (W) -> Boolean, active: (W) -> Boolean): List<W> =
        windows.withIndex().sortedWith(
            compareBy<IndexedValue<W>>({ if (focused(it.value)) 0 else 1 }, { if (active(it.value)) 0 else 1 }, { it.index }),
        ).map { it.value }

    fun bounds(b: IntArray): JsonArray = buildJsonArray { for (v in b.take(4)) add(JsonPrimitive(v)) }
}
