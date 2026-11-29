package com.orbit.assistant.core.agent

import com.orbit.assistant.core.screen.uistate.ScreenJson
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import com.orbit.assistant.core.screen.uistate.UiElement
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.Test

/**
 * \u5143\u7d20\u5217\u8868\uff08\u9875\u9762\u7ed3\u6784\uff09\u7684\u6210\u672c\u5256\u6790\uff1a\u7528\u4e00\u5f20\u63a5\u8fd1\u771f\u5b9e\u7684\u5c4f\uff08\u51e0\u5341\u4e2a\u5143\u7d20\uff09\u6d4b
 * \u5f53\u524d\u5e8f\u5217\u5316\uff08bounds→size\uff0c\u65e0\u635f\uff09\u76f8\u5bf9\u65e7 bounds \u683c\u5f0f\u7684 token \u5dee\u5f02\u3002
 * \u53ea\u505a\u6d4b\u91cf\uff0c\u4e0d\u6539\u751f\u4ea7\u4ee3\u7801\u3002\u8dd1\u6cd5\uff1a./gradlew :core:test --tests '*ElementListCostTest' --info
 */
class ElementListCostTest {

    private fun realisticScreen(): ScreenSnapshot {
        val els = mutableListOf<UiElement>()
        var n = 0
        fun el(role: String, name: String, y: Int, clickable: Boolean = false, editable: Boolean = false, scrollable: Boolean = false) {
            n++
            val top = (y - 40).coerceAtLeast(0)
            val bottom = (y + 40).coerceAtMost(2400)
            els += UiElement("@e$n", role, name, 540, y * 24 / 10, listOf(0, top, 999, bottom), null, clickable, editable, scrollable)
        }
        // \u9876\u90e8\u680f + \u6807\u9898
        el("text", "\u8fd4\u56de", 60, clickable = true)
        el("text", "\u5546\u54c1\u8be6\u60c5", 60)
        el("text", "\u6536\u85cf", 60, clickable = true)
        el("image", "\u5546\u54c1\u4e3b\u56fe", 300)
        el("text", "\u3010\u65d7\u8230\u5e97\u3011\u65b0\u6b3e\u65e0\u7ebf\u964d\u566a\u8033\u673a \u4e3b\u52a8\u964d\u566a \u84dd\u72595.3 \u957f\u7eed\u822a", 460)
        el("text", "¥ 899", 560)
        el("text", "\u5df2\u552e 1.2\u4e07+", 620)
        // \u670d\u52a1\u6807\u7b7e\u4e00\u6392
        el("text", "\u5047\u4e00\u8d54\u5341", 700)
        el("text", "\u6781\u901f\u53d1\u8d27", 700)
        el("text", "7\u5929\u65e0\u7406\u7531", 700)
        // \u4f18\u60e0\u5238\u3001\u670d\u52a1
        el("text", "\u9886\u5238", 780, clickable = true)
        el("text", "\u6ee1899\u51cf100", 780)
        el("text", "\u670d\u52a1", 860, clickable = true)
        el("text", "\u652f\u6301\u5206\u671f · \u5b98\u65b9\u8d28\u4fdd", 860)
        // \u9009\u62e9\u89c4\u683c
        el("text", "\u989c\u8272\u5206\u7c7b", 940, clickable = true)
        el("text", "\u66dc\u77f3\u9ed1 · \u8c61\u7259\u767d · \u8fdc\u5cf0\u84dd", 940)
        el("text", "\u6570\u91cf", 1020, clickable = true)
        el("edit", "\u6570\u91cf 1", 1020, editable = true)
        // \u8bc4\u4ef7
        el("text", "\u5546\u54c1\u8bc4\u4ef7(2.3\u4e07+)", 1120, clickable = true)
        el("text", "\u97f3\u8d28\u5f88\u597d\uff0c\u964d\u566a\u6548\u679c\u660e\u663e\uff0c\u6234\u7740\u8212\u670d", 1200)
        el("text", "\u7eed\u822a\u7ed9\u529b\uff0c\u901a\u52e4\u4e00\u5468\u5145\u4e00\u6b21", 1260)
        // \u56fe\u6587\u8be6\u60c5
        el("text", "\u56fe\u6587\u8be6\u60c5", 1360, clickable = true)
        el("text", "\u5e97\u94fa\u63a8\u8350", 1460, clickable = true)
        el("text", "\u540c\u5e97\u597d\u7269", 1560, clickable = true)
        // \u731c\u4f60\u559c\u6b22\uff08\u53ef\u6eda\u52a8\u5217\u8868\uff09
        el("text", "\u731c\u4f60\u559c\u6b22", 1680)
        el("text", "\u76f8\u4f3c\u5546\u54c11 \u65e0\u7ebf\u8033\u673a \uffe5399", 1780)
        el("text", "\u76f8\u4f3c\u5546\u54c12 \u5934\u6234\u8033\u673a \uffe5599", 1880)
        el("text", "\u76f8\u4f3c\u5546\u54c13 \u8fd0\u52a8\u8033\u673a \uffe5299", 1980)
        el("text", "\u76f8\u4f3c\u5546\u54c14 \u5145\u7535\u76d2 \uffe5129", 2080)
        el("text", "\u76f8\u4f3c\u5546\u54c15 \u6536\u7eb3\u5305 \uffe559", 2180)
        // \u5e95\u90e8\u64cd\u4f5c\u680f
        el("text", "\u5e97\u94fa", 2360, clickable = true)
        el("text", "\u5ba2\u670d", 2360, clickable = true)
        el("text", "\u8d2d\u7269\u8f66", 2360, clickable = true)
        el("button", "\u52a0\u5165\u8d2d\u7269\u8f66", 2360, clickable = true)
        el("button", "\u7acb\u5373\u8d2d\u4e70", 2360, clickable = true)
        // \u5f39\u7a97\uff1a\u9009\u62e9\u89c4\u683c
        el("text", "\u9009\u62e9 \u989c\u8272\u5206\u7c7b / \u6570\u91cf", 1200)
        el("text", "\u66dc\u77f3\u9ed1", 1300, clickable = true)
        el("text", "\u8c61\u7259\u767d", 1300, clickable = true)
        el("text", "\u8fdc\u5cf0\u84dd", 1300, clickable = true)
        el("button", "\u786e\u8ba4", 1500, clickable = true)
        return ScreenSnapshot("s1", "com.example.shop", els, 1080, 2400)
    }

    private fun resultWith(elements: JsonArray) = buildJsonObject {
        put("snapshotId", "s1")
        put("currentApp", "com.example.shop")
        put("elements", elements)
    }

    /** \u628a\u5f53\u524d size \u683c\u5f0f\u8fd8\u539f\u6210\u65e7 bounds \u683c\u5f0f\uff08[l,t,r,b]\uff09\uff0c\u6a21\u62df\u6539\u52a8\u524d\u53d1\u9001\u7684\u5185\u5bb9\u3002 */
    private fun toOldBounds(e: JsonElement): JsonElement {
        val o = e.jsonObject
        val c = o["center"]?.jsonObject
        val sz = o["size"] as? JsonArray
        val cx = (c?.get("x") as? JsonPrimitive)?.content?.toIntOrNull()
        val cy = (c?.get("y") as? JsonPrimitive)?.content?.toIntOrNull()
        val w = (sz?.getOrNull(0) as? JsonPrimitive)?.content?.toIntOrNull()
        val h = (sz?.getOrNull(1) as? JsonPrimitive)?.content?.toIntOrNull()
        return buildJsonObject {
            o.forEach { (k, v) ->
                if (k == "size" && cx != null && cy != null && w != null && h != null)
                    put("bounds", JsonArray(listOf(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2).map(::JsonPrimitive)))
                else put(k, v)
            }
        }
    }

    private fun dropField(elements: JsonArray, drop: String) = JsonArray(elements.map { e ->
        val o = e.jsonObject
        buildJsonObject { o.forEach { (k, v) -> if (k != drop) put(k, v) } }
    })

    @Test fun measure() {
        val s = realisticScreen()
        val (full, _) = ScreenJson.elements(s, Int.MAX_VALUE)
        val oldBounds = JsonArray(full.map(::toOldBounds))
        val noSize = dropField(full, "size")
        val noCenter = dropField(full, "center")

        val fullRaw = resultWith(full).toString()
        val oldBoundsRaw = resultWith(oldBounds).toString()
        val noSizeRaw = resultWith(noSize).toString()
        val noCenterRaw = resultWith(noCenter).toString()
        val fullTable = ScreenElementTable.text(resultWith(full), true)
        val oldBoundsTable = ScreenElementTable.text(resultWith(oldBounds), true)

        val t = { x: String -> TokenEstimate.of(x) }
        val n = s.elements.size
        val sb = StringBuilder()
        sb.append("=== \u5143\u7d20\u5217\u8868\u6210\u672c\u5256\u6790\uff08$n \u4e2a\u5143\u7d20\uff0c\u4e00\u5f20\u771f\u5b9e\u5c4f\uff09 ===\n\n")
        sb.append("%-24s %8s %8s\n".format("\u5e8f\u5217\u5316\u65b9\u5f0f", "token", "\u76f8\u5bf9\u65e7\u683c\u5f0f"))
        sb.append("%-24s %8d %8s\n".format("\u65e7\u683c\u5f0f bounds\uff08\u6539\u52a8\u524d\uff09", t(oldBoundsRaw), "—"))
        sb.append("%-24s %8d %7.0f%%\n".format("\u5f53\u524d size\uff08\u65e0\u635f\uff0cD\uff09", t(fullRaw), t(fullRaw) * 100.0 / t(oldBoundsRaw)))
        sb.append("%-24s %8d %7.0f%%\n".format("\u518d\u53bb\u6389 size", t(noSizeRaw), t(noSizeRaw) * 100.0 / t(oldBoundsRaw)))
        sb.append("%-24s %8d %7.0f%%\n".format("\u518d\u53bb\u6389 center", t(noCenterRaw), t(noCenterRaw) * 100.0 / t(oldBoundsRaw)))
        sb.append("%-24s %8d %7.0f%%\n".format("\u65e7\u683c\u5f0f + \u8868\u683c\u538b\u7f29", t(oldBoundsTable), t(oldBoundsTable) * 100.0 / t(oldBoundsRaw)))
        sb.append("%-24s %8d %7.0f%%\n".format("\u5f53\u524d + \u8868\u683c\u538b\u7f29\uff08\u5df2\u5f00\uff09", t(fullTable), t(fullTable) * 100.0 / t(oldBoundsRaw)))
        sb.append("\n")

        fun fieldCost(drop: String): Int = t(fullRaw) - t(resultWith(dropField(full, drop)).toString())
        val perElem = t(fullRaw).toDouble() / n
        sb.append("\u6bcf\u4e2a\u5143\u7d20\u5e73\u5747 %6.1f token\uff1b\u5b57\u6bb5\u5360\u6bd4\uff08\u5f53\u524d JSON \u91cc\u53bb\u6389\u8be5\u5b57\u6bb5\u7701\u7684 token / \u5168\u91cf\uff09\uff1a\n".format(perElem))
        for (f in listOf("size", "center", "name", "role", "ref", "resourceId", "hint")) {
            val cost = fieldCost(f)
            if (cost > 0) sb.append("  %-12s %5d token  (%4.0f%%)\n".format(f, cost, cost * 100.0 / t(fullRaw)))
        }

        // \u6362\u7b97\u5230\u4e00\u6b21\u4efb\u52a1\uff1a8 \u6b21\u770b\u5c4f\u300116 \u8f6e\uff0c\u6bcf\u8f6e\u5168\u91cf\u91cd\u53d1\u4e00\u6b21\uff08\u5dee\u5206\u94fe\u6bcf 5 \u6b21\u65ad\u4e00\u6b21 ≈ \u5168\u91cf\u5360\u4e00\u90e8\u5206\uff0c\u8fd9\u91cc\u6309\u5168\u91cf\u8ba1\u662f\u4e0a\u754c\uff09
        val perScreenSave = t(oldBoundsRaw) - t(fullRaw)
        sb.append("\nD\uff08bounds→size\uff09\u6bcf\u5c4f\u7701 %d token\uff1b8 \u6b21\u770b\u5c4f ≈ \u7701 %d token\uff08%d \u8ba1\u4ef7\u5355\u4f4d\uff0c1.25× \u9996\u6b21\u5199\u5165\uff09\u3002\n".format(
            perScreenSave, perScreenSave * 8, (perScreenSave * 8 * 1.25).toInt()))
        println(sb)
    }
}
