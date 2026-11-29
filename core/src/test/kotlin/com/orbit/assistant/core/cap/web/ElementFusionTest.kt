package com.orbit.assistant.core.cap.web

import com.orbit.assistant.core.screen.uistate.UiElement
import com.orbit.assistant.core.cap.web.ElementFusion.AxNode
import com.orbit.assistant.core.cap.web.ElementFusion.Box
import com.orbit.assistant.core.cap.web.ElementFusion.Frame
import com.orbit.assistant.core.cap.web.ElementFusion.Input
import com.orbit.assistant.core.cap.web.ElementFusion.Origin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import com.orbit.assistant.core.screen.uistate.WebInfo

class ElementFusionTest {
    private val info = WebInfo("https://example.com/", "\u793a\u4f8b", "t1", 200)
    // \u89c6\u56fe 800x1600,\u9875\u9762 400x800 CSS \u50cf\u7d20:\u500d\u6570 2
    private val w = 800
    private val h = 1600
    private val scale = 2.0

    private fun page(vararg els: String): List<UiElement> =
        PageTree.parse("""{"els":[${els.joinToString(",")}],"vw":400,"vh":800,"dpr":2,"trunc":false,"mut":0}""", w, h, "w1-1", info).elements

    private fun el(r: String, n: String, x: Int, y: Int, ww: Int = 100, hh: Int = 30, c: Int = 0, e: Int = 0) =
        """{"r":"$r","n":"$n","x":$x,"y":$y,"w":$ww,"h":$hh,"c":$c,"e":$e,"s":0}"""

    private var order = 0
    private fun ax(
        id: String, backendId: Int?, role: String, name: String = "", parent: String? = "root", frame: String = MAIN,
        ignored: Boolean = false, states: Set<String> = emptySet(),
    ) = AxNode(id, parent, frame, order++, backendId, role, name, ignored, states)

    private fun root(frame: String = MAIN, id: String = "root") = ax(id, null, "RootWebArea", parent = null, frame = frame)

    private fun input(
        page: List<UiElement>, ids: List<Int?>, ax: List<AxNode> = emptyList(), owners: Map<Int, String> = emptyMap(),
        frames: List<Frame> = listOf(Frame(MAIN, null)), boxes: Map<Int, Box> = emptyMap(), onTop: Map<Int, Boolean> = emptyMap(),
        listeners: Set<Int> = emptySet(), budget: Int = ElementFusion.DEFAULT_BUDGET,
    ) = Input(page, ids, owners, frames, ax, boxes, onTop, listeners, scale, w, h, budget)

    private fun near(expected: Int, actual: Int, tol: Int = 3) = assertTrue("expected ~$expected got $actual", abs(expected - actual) <= tol)

    @Test fun withoutDevtoolsDataTheListIsUnchanged() {
        val p = page(el("button", "\u641c\u7d22", 10, 10, c = 1), el("text", "\u6b63\u6587", 10, 60))
        val r = ElementFusion.fuse(input(p, listOf(null, null)))
        assertEquals(p, r.elements)
        assertEquals(mapOf("@e1" to "@e1", "@e2" to "@e2"), r.pageRefs)
        assertTrue(r.backendIds.isEmpty())
        assertEquals(0, r.omitted)
        assertEquals(Origin.PAGE, r.origins["@e1"])
    }

    @Test fun nameRoleAndStatesComeFromAxWhenBothKnowTheElement() {
        val p = page(el("button", "", 10, 10, c = 1), el("link", "\u9996\u9875", 10, 60, c = 1), el("button", "\u63d0\u4ea4", 10, 110, c = 1))
        val a = listOf(
            root(),
            ax("1", 11, "button", "\u5173\u95ed\u5bf9\u8bdd\u6846", states = setOf("focused")),
            ax("2", 12, "link", "  \u56de\u5230\n\u9996\u9875  "),
            ax("3", 13, "button", "\u63d0\u4ea4", states = setOf("disabled")),
        )
        val r = ElementFusion.fuse(input(p, listOf(11, 12, 13), a))
        val (close, home, submit) = r.elements
        assertEquals("\u5173\u95ed\u5bf9\u8bdd\u6846", close.name)
        assertTrue(close.focused)
        assertEquals("\u56de\u5230 \u9996\u9875", home.name)
        assertFalse("AX \u8bf4\u7981\u7528", submit.clickable)
        // \u4f4d\u7f6e\u4ecd\u662f\u9875\u9762\u811a\u672c\u7684
        assertEquals(p[0].centerX, close.centerX); assertEquals(p[0].bounds, close.bounds)
        assertEquals(Origin.BOTH, r.origins["@e1"])
        assertEquals(mapOf("@e1" to 11, "@e2" to 12, "@e3" to 13), r.backendIds)
    }

    @Test fun fieldsKeepThePageNameThatCarriesTheValue() {
        val p = page(el("textbox", "\u90ae\u7bb1\uff1aa@b.c", 10, 10, e = 1), el("textbox", "\u5df2\u586b 6 \u4f4d", 10, 60, e = 1), el("textbox", "", 10, 110, e = 1))
        val a = listOf(root(), ax("1", 1, "textbox", "\u90ae\u7bb1"), ax("2", 2, "textbox", "\u5bc6\u7801"), ax("3", 3, "searchbox", "\u641c\u7d22\u7ad9\u5185"))
        val r = ElementFusion.fuse(input(p, listOf(1, 2, 3), a))
        assertEquals(listOf("\u90ae\u7bb1\uff1aa@b.c", "\u5df2\u586b 6 \u4f4d", "\u641c\u7d22\u7ad9\u5185"), r.elements.map { it.name })
        assertEquals(listOf("textbox", "textbox", "textbox"), r.elements.map { it.role })
        assertTrue(r.elements.all { it.editable })
    }

    @Test fun readonlyFromAxStopsEditing() {
        val p = page(el("textbox", "\u65e5\u671f", 10, 10, e = 1))
        val r = ElementFusion.fuse(input(p, listOf(1), listOf(root(), ax("1", 1, "textbox", "\u65e5\u671f", states = setOf("readonly")))))
        assertFalse(r.elements.single().editable)
    }

    @Test fun ignoredAxNodesAreNotTrusted() {
        val p = page(el("button", "\u83dc\u5355", 10, 10, c = 1))
        val a = listOf(root(), ax("1", 5, "generic", "\u522b\u7684\u540d\u5b57", ignored = true, states = setOf("disabled")))
        val e = ElementFusion.fuse(input(p, listOf(5), a)).elements.single()
        assertEquals("\u83dc\u5355", e.name)
        assertEquals("button", e.role)
        assertTrue(e.clickable)
    }

    @Test fun conflictingRoles() {
        val p = page(
            el("button", "\u76d1\u542c\u5668 div", 10, 10, c = 1),
            el("file", "\u9009\u62e9\u6587\u4ef6", 10, 60, c = 1),
            el("button", "\u8bbe\u7f6e", 10, 110, c = 1),
            el("text", "\u7b2c\u4e00\u7ae0", 10, 160),
            el("image", "\u5934\u50cf", 10, 210),
            el("frame", "\u5185\u5d4c\u9875\u9762:x.test", 10, 260),
        )
        val a = listOf(
            root(),
            ax("1", 1, "generic"),
            ax("2", 2, "button", "\u9009\u62e9\u6587\u4ef6"),
            ax("3", 3, "menuitem", "\u8bbe\u7f6e"),
            ax("4", 4, "heading", "\u7b2c\u4e00\u7ae0"),
            ax("5", 5, "link", "\u5934\u50cf"),
            ax("6", 6, "Iframe"),
        )
        val r = ElementFusion.fuse(input(p, listOf(1, 2, 3, 4, 5, 6), a))
        assertEquals(listOf("button", "file", "menuitem", "heading", "link", "frame"), r.elements.map { it.role })
        assertTrue("\u53d8\u6210\u94fe\u63a5\u5c31\u53ef\u70b9", r.elements[4].clickable)
        assertEquals("\u5185\u5d4c\u9875\u9762:x.test", r.elements[5].name)
    }

    @Test fun crossOriginFrameElementsAreAddedAfterThePlaceholder() {
        val p = page(el("text", "\u4e0a\u9762", 10, 10), el("frame", "\u5185\u5d4c\u9875\u9762:pay.test", 20, 100, 300, 80), el("text", "\u4e0b\u9762", 10, 200))
        val a = listOf(
            root(), ax("t1", 1, "StaticText", "\u4e0a\u9762"), ax("f", 2, "Iframe"), ax("t2", 3, "StaticText", "\u4e0b\u9762"),
            root(XF, "xroot"),
            ax("xb", 79, "button", "CrossChild", parent = "xroot", frame = XF),
            ax("xt", 80, "StaticText", "CrossChild", parent = "xb", frame = XF),
            ax("xh", 81, "button", "Hidden", parent = "xroot", frame = XF, ignored = true),
            ax("xx", 82, "generic", "", parent = "xroot", frame = XF),
        )
        val inp = input(
            p, listOf(1, 2, 3), a, owners = mapOf(2 to XF), frames = listOf(Frame(MAIN, null), Frame(XF, MAIN)),
            boxes = mapOf(79 to Box(30.0, 110.0, 150.0, 150.0)), onTop = mapOf(79 to true),
        )
        val c = ElementFusion.candidates(inp)
        assertEquals(listOf(79), c.map { it.node.backendId })
        assertEquals(1, c.single().placeholder)
        assertEquals(2, c.single().ownerId)
        val r = ElementFusion.fuse(inp)
        assertEquals(listOf("\u4e0a\u9762", "\u5185\u5d4c\u9875\u9762:pay.test", "CrossChild", "\u4e0b\u9762"), r.elements.map { it.name })
        assertEquals((1..4).map { "@e$it" }, r.elements.map { it.ref })
        val b = r.elements[2]
        assertEquals("button", b.role)
        assertTrue(b.clickable)
        near(180, b.centerX); near(260, b.centerY)
        assertEquals(Origin.AX, r.origins["@e3"])
        assertNull("\u9875\u9762\u811a\u672c\u7684\u8868\u91cc\u6ca1\u6709\u5b83", r.pageRefs["@e3"])
        assertEquals("@e3", r.pageRefs["@e4"])
        assertEquals(79, r.backendIds["@e3"])
        assertEquals(mapOf("@e3" to 2), r.frameOwners)
    }

    @Test fun crossOriginBoxesAreClippedToThePlaceholder() {
        val p = page(el("frame", "\u5185\u5d4c\u9875\u9762:x.test", 0, 100, 200, 100))
        val a = listOf(
            root(), ax("f", 2, "Iframe"), root(XF, "xr"),
            ax("half", 10, "link", "\u534a\u622a", parent = "xr", frame = XF),
            ax("out", 11, "link", "\u6846\u5916", parent = "xr", frame = XF),
        )
        val r = ElementFusion.fuse(
            input(
                p, listOf(2), a, owners = mapOf(2 to XF), frames = listOf(Frame(MAIN, null), Frame(XF, MAIN)),
                boxes = mapOf(10 to Box(150.0, 180.0, 250.0, 220.0), 11 to Box(0.0, 300.0, 50.0, 320.0)),
            ),
        )
        assertEquals(listOf("\u5185\u5d4c\u9875\u9762:x.test", "\u534a\u622a"), r.elements.map { it.name })
        val half = r.elements[1]
        // \u53ef\u89c1\u90e8\u5206 CSS (150..200, 180..200) → \u89c6\u56fe (300..400, 360..400)
        near(350, half.centerX); near(380, half.centerY)
    }

    @Test fun crossOriginElementCoveredInsideTheFrameIsDropped() {
        val p = page(el("frame", "\u5185\u5d4c\u9875\u9762:x.test", 0, 100, 200, 100))
        val a = listOf(root(), ax("f", 2, "Iframe"), root(XF, "xr"), ax("b", 10, "button", "\u4ed8\u6b3e", parent = "xr", frame = XF))
        val r = ElementFusion.fuse(
            input(p, listOf(2), a, owners = mapOf(2 to XF), frames = listOf(Frame(MAIN, null), Frame(XF, MAIN)),
                boxes = mapOf(10 to Box(10.0, 110.0, 60.0, 130.0)), onTop = mapOf(10 to false)),
        )
        assertEquals(1, r.elements.size)
    }

    @Test fun framesNestedInsideACrossOriginFrameCount() {
        val p = page(el("frame", "\u5185\u5d4c\u9875\u9762:x.test", 0, 100, 200, 200))
        val a = listOf(root(), ax("f", 2, "Iframe"), root(XF, "xr"), root(XF2, "yr"), ax("b", 20, "checkbox", "\u540c\u610f", parent = "yr", frame = XF2))
        val r = ElementFusion.fuse(
            input(p, listOf(2), a, owners = mapOf(2 to XF), frames = listOf(Frame(MAIN, null), Frame(XF, MAIN), Frame(XF2, XF)),
                boxes = mapOf(20 to Box(10.0, 150.0, 30.0, 170.0))),
        )
        assertEquals(listOf("frame", "checkbox"), r.elements.map { it.role })
    }

    @Test fun readableDocumentNeedsAHitTestBeforeAddingAxOnlyNodes() {
        val p = page(el("text", "\u6807\u9898", 10, 10), el("text", "\u5c3e", 10, 300))
        val a = listOf(root(), ax("t", 1, "StaticText", "\u6807\u9898"), ax("closed", 7, "button", "\u5c01\u95ed\u5f71\u5b50\u91cc\u7684\u6309\u94ae"), ax("t2", 2, "StaticText", "\u5c3e"))
        val boxes = mapOf(7 to Box(10.0, 100.0, 110.0, 140.0))
        val noHit = ElementFusion.fuse(input(p, listOf(1, 2), a, boxes = boxes))
        assertEquals(2, noHit.elements.size)
        val covered = ElementFusion.fuse(input(p, listOf(1, 2), a, boxes = boxes, onTop = mapOf(7 to false)))
        assertEquals(2, covered.elements.size)
        val ok = ElementFusion.fuse(input(p, listOf(1, 2), a, boxes = boxes, onTop = mapOf(7 to true)))
        assertEquals(listOf("\u6807\u9898", "\u5c01\u95ed\u5f71\u5b50\u91cc\u7684\u6309\u94ae", "\u5c3e"), ok.elements.map { it.name })
        assertEquals(mapOf("@e1" to "@e1", "@e3" to "@e2"), ok.pageRefs)
        assertTrue(ok.frameOwners.isEmpty())
    }

    @Test fun axOnlyNodesInsideAListedInteractiveElementAreNotCandidates() {
        val p = page(el("link", "\u5546\u54c1", 10, 10, 200, 100, c = 1))
        val a = listOf(root(), ax("l", 1, "link", "\u5546\u54c1"), ax("inner", 2, "button", "\u6536\u85cf", parent = "l"))
        val inp = input(p, listOf(1), a, boxes = mapOf(2 to Box(10.0, 10.0, 40.0, 40.0)), onTop = mapOf(2 to true))
        assertTrue(ElementFusion.candidates(inp).isEmpty())
        assertEquals(1, ElementFusion.fuse(inp).elements.size)
    }

    @Test fun axOnlyDuplicateOfAnUnmatchedPageElementIsDropped() {
        // \u9875\u9762\u811a\u672c\u7684\u5143\u7d20\u6ca1\u6362\u5230\u8282\u70b9\u53f7,\u65e0\u969c\u788d\u6811\u91cc\u540c\u4e00\u4e2a\u6309\u94ae\u5c31\u522b\u518d\u5217\u4e00\u904d
        val p = page(el("button", "\u767b\u5f55", 10, 10, 100, 40, c = 1))
        val a = listOf(root(), ax("b", 9, "button", "\u767b\u5f55"))
        val r = ElementFusion.fuse(input(p, listOf(null), a, boxes = mapOf(9 to Box(10.0, 10.0, 110.0, 50.0)), onTop = mapOf(9 to true)))
        assertEquals(1, r.elements.size)
    }

    @Test fun nestedSameNameAxOnlyNodesListedOnce() {
        val p = page(el("frame", "\u5185\u5d4c\u9875\u9762:x.test", 0, 0, 300, 300))
        val a = listOf(
            root(), ax("f", 2, "Iframe"), root(XF, "xr"),
            ax("link", 30, "link", "\u7ee7\u7eed", parent = "xr", frame = XF),
            ax("btn", 31, "button", "\u7ee7\u7eed", parent = "link", frame = XF),
            ax("twin", 32, "link", "\u7ee7\u7eed", parent = "xr", frame = XF),
        )
        val r = ElementFusion.fuse(
            input(p, listOf(2), a, owners = mapOf(2 to XF), frames = listOf(Frame(MAIN, null), Frame(XF, MAIN)),
                boxes = mapOf(30 to Box(10.0, 10.0, 110.0, 40.0), 31 to Box(12.0, 12.0, 108.0, 38.0), 32 to Box(10.0, 10.0, 110.0, 41.0))),
        )
        assertEquals(listOf("frame", "link"), r.elements.map { it.role })
    }

    @Test fun clickListenersPromotePlainText() {
        val p = page(el("text", "\u5c55\u5f00\u5168\u90e8", 10, 10), el("text", "\u666e\u901a\u6bb5\u843d", 10, 60), el("button", "\u5df2\u53ef\u70b9", 10, 110, c = 1))
        val a = listOf(root(), ax("1", 1, "generic"), ax("2", 2, "paragraph"), ax("3", 3, "generic"))
        val inp = input(p, listOf(1, 2, 3), a, listeners = setOf(1))
        assertEquals(listOf(0, 1), ElementFusion.listenerProbes(inp))
        val r = ElementFusion.fuse(inp)
        assertEquals("button", r.elements[0].role)
        assertTrue(r.elements[0].clickable)
        assertEquals("text", r.elements[1].role)
        assertFalse(r.elements[1].clickable)
    }

    @Test fun budgetDropsLeastUsefulFirstAndCountsThem() {
        val p = page(
            el("text", "", 10, 0), el("button", "\u7532", 10, 40, c = 1), el("text", "\u8bf4\u660e\u4e00", 10, 80),
            el("button", "\u4e59", 10, 120, c = 1), el("text", "\u8bf4\u660e\u4e8c", 10, 160), el("link", "\u4e19", 10, 200, c = 1),
        )
        val r = ElementFusion.fuse(input(p, List(6) { null }, budget = 4))
        assertEquals(listOf("\u7532", "\u8bf4\u660e\u4e00", "\u4e59", "\u4e19"), r.elements.map { it.name })
        assertEquals((1..4).map { "@e$it" }, r.elements.map { it.ref })
        assertEquals(mapOf("@e1" to "@e2", "@e2" to "@e3", "@e3" to "@e4", "@e4" to "@e6"), r.pageRefs)
        assertEquals(2, r.omitted)
    }

    @Test fun budgetKeepsCrossOriginButtonsOverText() {
        val texts = (0 until 5).map { el("text", "\u6587$it", 10, 300 + it * 30) }
        val p = page(el("frame", "\u5185\u5d4c\u9875\u9762:x.test", 0, 0, 300, 200), *texts.toTypedArray())
        val a = listOf(root(), ax("f", 2, "Iframe"), root(XF, "xr"), ax("b", 10, "button", "\u652f\u4ed8", parent = "xr", frame = XF))
        val r = ElementFusion.fuse(
            input(p, listOf(2) + List(5) { null }, a, owners = mapOf(2 to XF), frames = listOf(Frame(MAIN, null), Frame(XF, MAIN)),
                boxes = mapOf(10 to Box(10.0, 10.0, 60.0, 40.0)), budget = 4),
        )
        assertEquals(listOf("\u5185\u5d4c\u9875\u9762:x.test", "\u652f\u4ed8", "\u65870", "\u65871"), r.elements.map { it.name })
        assertEquals(3, r.omitted)
    }

    @Test fun emptyPageStillGetsCrossOriginNothing() {
        // \u9875\u9762\u811a\u672c\u4e00\u4e2a\u5143\u7d20\u90fd\u6ca1\u5217:\u6ca1\u6709\u5360\u4f4d\u5c31\u6ca1\u6709\u8de8\u6e90\u6846\u67b6\u53ef\u8865,\u8bfb\u5f97\u5230\u7684\u6587\u6863\u91cc\u6ca1\u547d\u4e2d\u68c0\u6d4b\u4e5f\u4e0d\u8865
        val a = listOf(root(), ax("b", 1, "button", "x"))
        val r = ElementFusion.fuse(input(emptyList(), emptyList(), a, boxes = mapOf(1 to Box(0.0, 0.0, 10.0, 10.0))))
        assertTrue(r.elements.isEmpty())
    }

    @Test fun roleMapping() {
        assertEquals("textbox", ElementFusion.role("searchbox"))
        assertEquals("image", ElementFusion.role("img"))
        assertEquals("combobox", ElementFusion.role("PopUpButton"))
        assertEquals("button", ElementFusion.role("DisclosureTriangle"))
        assertEquals("frame", ElementFusion.role("Iframe"))
        assertNull(ElementFusion.role("generic"))
        assertNull(ElementFusion.role("StaticText"))
        assertNull(ElementFusion.role("LabelText"))
    }

    @Test fun subtreeIdsCoverDescendants() {
        val a = listOf(root(), ax("b", 5, "button", "x"), ax("s", 6, "StaticText", "x", parent = "b"), ax("o", 7, "button", "y"))
        assertEquals(setOf(5, 6), ElementFusion.subtreeIds(a, a[1]))
    }

    private companion object {
        const val MAIN = "MAIN"
        const val XF = "XFRAME"
        const val XF2 = "XFRAME2"
    }
}
