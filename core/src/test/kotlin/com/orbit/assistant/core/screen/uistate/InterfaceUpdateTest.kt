package com.orbit.assistant.core.screen.uistate

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InterfaceUpdateTest {
    private var port = 0
    /** \u540c\u540d\u5143\u7d20\u4f4d\u7f6e\u4e0d\u53d8\u3002 */
    private fun shot(names: List<String>, pkg: String = "com.x") = ScreenSnapshot("p${++port}", pkg,
        names.mapIndexed { i, n -> UiElement("@e${i + 1}", "button", n, 500, 100 + 80 * n.hashCode().mod(20), listOf(0, 0, 10, 10), null, true, false, false) }, 1000, 2000)
    private fun JsonObject.full() = this["full"]!!.jsonPrimitive.boolean
    private fun names(n: Int) = (1..n).map { "\u9879$it" }

    @Test fun addedRemovedChangedCounted() {
        val st = RefStabilizer()
        val a = st.next(shot(names(10)))
        // \u53bb\u6389\u98792,\u52a0\u4e00\u4e2a\u65b0\u7684;\u98791 \u7684 bounds \u53d8\u4e86(\u4f4d\u7f6e\u4e0d\u53d8,\u7f16\u53f7\u6cbf\u7528)
        val els = shot(names(10).filter { it != "\u98792" } + "\u65b0\u7684").let { s ->
            s.copy(elements = s.elements.map { if (it.name == "\u98791") it.copy(bounds = listOf(0, 0, 20, 20)) else it })
        }
        val b = st.next(els)
        val d = InterfaceUpdate.between(a, b, baseVisible = true)
        assertFalse(d.full())
        assertEquals("s2", d["snapshotId"]!!.jsonPrimitive.content)
        assertEquals("s1", d["base"]!!.jsonPrimitive.content)
        assertEquals("com.x", d["currentApp"]!!.jsonPrimitive.content)
        assertEquals(listOf("\u65b0\u7684"), d["added"]!!.jsonArray.map { it.jsonObject["name"]!!.jsonPrimitive.content })
        assertEquals(listOf(a.elements.single { it.name == "\u98792" }.ref), d["removed"]!!.jsonArray.map { it.jsonObject["ref"]!!.jsonPrimitive.content })
        assertEquals("\u98792", d["removed"]!!.jsonArray.single().jsonObject["name"]!!.jsonPrimitive.content)
        val changed = d["changed"]!!.jsonArray.single().jsonObject
        assertEquals("\u98791", changed["name"]!!.jsonPrimitive.content)
        assertNull(changed["was"]) // \u540d\u5b57\u6ca1\u53d8
        assertEquals(8, d["unchanged"]!!.jsonPrimitive.int)
        assertNull(d["elements"])
    }

    @Test fun appChangeSendsFull() {
        val st = RefStabilizer()
        val a = st.next(shot(names(10)))
        val b = st.next(shot(names(10), pkg = "com.y"))
        val d = InterfaceUpdate.between(a, b, baseVisible = true)
        assertTrue(d.full()); assertEquals(10, d["elements"]!!.jsonArray.size)
    }

    @Test fun largeDiffSendsFull() {
        val st = RefStabilizer()
        val a = st.next(shot(names(10)))
        val b = st.next(shot(names(4) + (1..6).map { "\u6362\u4e86$it" }))
        val d = InterfaceUpdate.between(a, b, baseVisible = true)
        assertTrue(d.full()); assertEquals(10, d["elements"]!!.jsonArray.size)
        assertNull(d["added"])
    }

    @Test fun nullBaseSendsFull() {
        val b = RefStabilizer().next(shot(names(3)))
        val d = InterfaceUpdate.between(null, b, baseVisible = true)
        assertTrue(d.full()); assertNull(d["base"])
        assertEquals("s1", d["snapshotId"]!!.jsonPrimitive.content)
    }

    @Test fun invisibleBaseSendsFull() {
        val st = RefStabilizer()
        val a = st.next(shot(names(10)))
        val b = st.next(shot(names(10)))
        assertTrue(InterfaceUpdate.between(a, b, baseVisible = false).full())
        assertFalse(InterfaceUpdate.between(a, b, baseVisible = true).full())
    }

    @Test fun diffUsesFullListsThenTruncates() {
        val st = RefStabilizer()
        val a = st.next(shot(names(10)))
        // \u53ea\u6709\u7b2c 10 \u4e2a\u53d8\u4e86:\u6309\u524d 2 \u4e2a\u6bd4\u8f83\u4f1a\u6f0f\u6389\u5b83
        val b = st.next(shot(names(10)).let { s -> s.copy(elements = s.elements.map { if (it.name == "\u987910") it.copy(bounds = listOf(0, 0, 30, 30)) else it }) })
        val d = InterfaceUpdate.between(a, b, baseVisible = true, maxElements = 2)
        assertFalse(d.full())
        assertEquals(listOf("\u987910"), d["changed"]!!.jsonArray.map { it.jsonObject["name"]!!.jsonPrimitive.content })
        assertEquals(9, d["unchanged"]!!.jsonPrimitive.int)
        val f = InterfaceUpdate.between(null, b, baseVisible = true, maxElements = 2)
        assertEquals(2, f["elements"]!!.jsonArray.size); assertTrue(f["truncated"]!!.jsonPrimitive.boolean)
    }
}
