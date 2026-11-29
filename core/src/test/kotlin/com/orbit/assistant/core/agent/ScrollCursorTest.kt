package com.orbit.assistant.core.agent

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Q2 \u539f\u578b\u9a8c\u8bc1\uff1a\u6eda\u52a8\u627e\u66f4\u591a\uff08reveal\uff09\u65f6\uff0ccontentKey \u4ecd\u7a33\u3001\u5230\u5e95\u80fd\u505c\uff1bordinal \u4f4d\u7f6e\u4f9d\u8d56\u3001\u4e0d\u80fd\u5f53\u8de8\u5c4f\u952e\u3002
 *
 * \u6a21\u62df\u4e00\u4e2a\u53ef\u6eda\u52a8\u5217\u8868\uff1a`views` \u662f\u6eda\u52a8\u8fc7\u7a0b\u4e2d\u9010\u5c4f\u8bfb\u5230\u7684\u5143\u7d20\uff08\u6bcf\u6eda\u4e00\u6b21\uff0c\u7a97\u53e3\u4e0b\u79fb\u3001\u9732\u51fa\u65b0\u6761\u76ee\uff09\u3002
 */
class ScrollCursorTest {

    private fun el(ref: String, role: String, name: String): JsonObject = buildJsonObject {
        put("ref", JsonPrimitive(ref))
        put("role", JsonPrimitive(role))
        put("name", JsonPrimitive(name))
    }

    private fun view(vararg names: String): List<JsonObject> =
        names.mapIndexed { i, n -> el("@e${i + 1}", "ViewGroup", n) }

    /** \u9a71\u52a8\u4e00\u904d\uff1a\u6309\u6e38\u6807\u51b3\u5b9a\u505a/\u6eda\uff0c\u8fd4\u56de\u5904\u7406\u987a\u5e8f\u3001\u6700\u7ec8 done \u96c6\u5408\u4e0e\u6700\u540e\u4e00\u6b65\u3002 */
    private fun simulate(views: List<List<JsonObject>>, role: String?, text: String?): Triple<List<String>, Set<String>, ScrollCursor.Step> {
        val cursor = ScrollCursor(role, text)
        val order = mutableListOf<String>()
        var idx = 0
        var justScrolled = false
        var final: ScrollCursor.Step = ScrollCursor.Step.Scroll
        repeat(1000) {
            if (idx >= views.size) return Triple(order, cursor.done.toSet(), ScrollCursor.Step.Scroll)
            when (val s = cursor.advance(views[idx], justScrolled)) {
                is ScrollCursor.Step.DoNext -> {
                    order += s.item.contentKey
                    cursor.finish(s.item)
                    justScrolled = false
                }
                ScrollCursor.Step.Scroll -> { idx++; justScrolled = true }
                ScrollCursor.Step.End -> { final = s; return Triple(order, cursor.done.toSet(), final) }
            }
        }
        return Triple(order, cursor.done.toSet(), final)
    }

    /** 5 \u6761\u5185\u5bb9\u552f\u4e00\u7684\u5217\u8868\uff1a\u9010\u6761\u505a\u4e00\u904d\u3001\u6eda\u5230\u5e95\u3001\u51c6\u786e\u505c\u3002 */
    @Test
    fun revealsAndStopsAtEnd() {
        val views = listOf(view("A", "B", "C"), view("B", "C", "D"), view("C", "D", "E"), view("D", "E"))
        val (order, done, final) = simulate(views, "ViewGroup", null)

        // \u6bcf\u6761\u6070\u597d\u4e00\u6b21\uff0c\u6309\u53ef\u89c1\u987a\u5e8f A→E\uff1b\u6eda\u51fa\u5c4f\u7684 A/B/C \u6ca1\u6709\u91cd\u505a
        assertEquals(listOf("ViewGroup|A", "ViewGroup|B", "ViewGroup|C", "ViewGroup|D", "ViewGroup|E"), order)
        assertEquals(5, done.size)
        assertTrue(final is ScrollCursor.Step.End)
    }

    /** \u540c\u540d\u6761\u76ee\uff08contentKey \u76f8\u540c\uff09\u4f1a\u6536\u655b\u6210\u300c\u505a\u4e00\u6b21\u300d——\u5143\u7d20\u4fe1\u606f\u4e0d\u8db3\u4ee5\u8de8\u6eda\u52a8\u533a\u5206\u4e24\u6761\u540c\u540d\u6761\u76ee\uff0c\u8fd9\u662f\u5df2\u77e5\u8fb9\u754c\u3002 */
    @Test
    fun identicalContentCollapsesToOnce() {
        val cursor = ScrollCursor("ViewGroup", null)
        val two = listOf(el("@e1", "ViewGroup", "\u8fd0\u8425"), el("@e2", "ViewGroup", "\u8fd0\u8425"))

        val s1 = cursor.advance(two, false)
        assertTrue(s1 is ScrollCursor.Step.DoNext)
        cursor.finish((s1 as ScrollCursor.Step.DoNext).item)

        // \u7b2c\u4e8c\u6761\u540c\u540d\u6761\u76ee contentKey \u5df2\u88ab done\uff0c\u88ab\u5f53\u4f5c\u300c\u505a\u8fc7\u300d\u8df3\u8fc7\uff1b\u6839\u6cbb\u9760\u66f4\u7ec6\u7684 item \u5339\u914d\uff08\u8ba9 contentKey \u552f\u4e00\uff09
        val s2 = cursor.advance(two, false)
        assertTrue(s2 is ScrollCursor.Step.Scroll)
        assertEquals(setOf("ViewGroup|\u8fd0\u8425"), cursor.done)
    }

    /** ordinal \u662f\u4f4d\u7f6e\u4f9d\u8d56\u7684\uff1a\u6eda\u51fa\u4e00\u6761\u540c\u540d\u6761\u76ee\u540e\uff0c\u5269\u4e0b\u7684\u90a3\u6761 ordinal \u4ece 1 \u53d8 0\uff0c\u6240\u4ee5\u4e0d\u80fd\u5f53\u8de8\u5c4f\u952e\u3002 */
    @Test
    fun ordinalIsNotStableAcrossScroll() {
        val cursor = EachCursor()
        val first = cursor.match(listOf(el("@e1", "ViewGroup", "\u8fd0\u8425"), el("@e2", "ViewGroup", "\u8fd0\u8425"), el("@e3", "ViewGroup", "C")), "ViewGroup", null)
        assertEquals(listOf(0, 1, 0), first.map { it.ordinal })

        // \u6eda\u8fc7\u4e4b\u540e\uff1a\u7b2c\u4e00\u6761\u300c\u8fd0\u8425\u300d\u6eda\u51fa\u5c4f\uff0c\u5269\u4e0b\u7684\u90a3\u6761\u300c\u8fd0\u8425\u300dordinal \u53d8\u6210 0\uff08\u4f4d\u7f6e\u53d8\u4e86\uff0c\u952e\u8ddf\u7740\u53d8\uff09
        val after = cursor.match(listOf(el("@e9", "ViewGroup", "\u8fd0\u8425"), el("@e4", "ViewGroup", "C")), "ViewGroup", null)
        assertEquals(listOf(0, 0), after.map { it.ordinal })
        // \u4f46 contentKey \u6ca1\u53d8——\u5b83\u624d\u662f\u8de8\u5c4f\u8eab\u4efd
        assertEquals(listOf("ViewGroup|\u8fd0\u8425", "ViewGroup|C"), after.map { it.contentKey })
    }
}
