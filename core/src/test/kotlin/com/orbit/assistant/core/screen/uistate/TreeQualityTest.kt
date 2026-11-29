package com.orbit.assistant.core.screen.uistate

import com.orbit.assistant.core.assembly.toolDispatcher
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.prompt.Feedback
import com.orbit.assistant.core.screen.vision.JvmTestImageOps
import com.orbit.assistant.core.tool.FakeScreen
import com.orbit.assistant.core.screen.vision.VisionService
import com.orbit.assistant.core.screen.vision.says
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TreeQualityTest {
    private fun el(i: Int, name: String, bounds: List<Int>, clickable: Boolean = false) =
        UiElement("@e$i", "TextView", name, 0, 0, bounds, null, clickable, false, false)

    /** \u7ad6\u7740\u6392\u4e00\u5217\u6709\u540d\u5b57\u7684\u5143\u7d20,\u6bcf\u4e2a 60 \u9ad8\u3002 */
    private fun rows(n: Int, top: Int = 100) = (0 until n).map { i -> el(i + 1, "\u7b2c${i + 1}\u884c", listOf(50, top + i * 60, 950, top + i * 60 + 50), clickable = true) }

    private fun shot(elements: List<UiElement>, nodes: List<UiTreeNode> = emptyList(), protected: Boolean = false, unreadable: String? = null) =
        ScreenSnapshot("p1", "com.example", elements, 1080, 2400, protected = protected, unreadableApp = unreadable,
            windows = if (nodes.isEmpty()) emptyList() else listOf(UiWindowTree(1, "application", 1, null, "com.example", true, true, nodes)))

    private fun line(text: String, top: Int, confidence: Float? = null) = VisibleTextLine(text, listOf(100, top, 600, top + 40), confidence)

    // ---- \u53ea\u770b\u6811 ----

    @Test fun protectedEmptyAndUnreadableTreesAreClassifiedWithoutOcr() {
        assertEquals(TreeCheck(TreeQuality.Protected), TreeAdequacy.ofTree(shot(rows(10), protected = true)))
        assertEquals(TreeCheck(TreeQuality.Unusable, "empty_elements"), TreeAdequacy.ofTree(shot(emptyList())))
        assertEquals(TreeCheck(TreeQuality.Unusable, "unreadable_window"), TreeAdequacy.ofTree(shot(emptyList(), unreadable = "com.example")))
        // \u6ca1\u6709\u7a97\u53e3\u4e5f\u6ca1\u6709 App:\u7a7a\u5c4f,\u6ca1\u4ec0\u4e48\u53ef\u8865
        assertEquals(TreeQuality.Adequate, TreeAdequacy.ofTree(ScreenSnapshot("p", null, emptyList(), 1080, 2400, hasWindow = false)).quality)
    }

    @Test fun unlabeledControlsArePartialOrUnusable() {
        val blank = (1..4).map { el(it, "", listOf(0, it * 100, 100, it * 100 + 50), clickable = true) }
        assertEquals(TreeCheck(TreeQuality.Unusable, "unlabeled_controls"), TreeAdequacy.ofTree(shot(blank)))
        assertEquals(TreeCheck(TreeQuality.Partial, "unlabeled_controls"), TreeAdequacy.ofTree(shot(blank + el(9, "\u6807\u9898", listOf(0, 0, 999, 80)))))
        // \u53ea\u6709\u4e00\u4e2a\u6ca1\u540d\u5b57\u7684\u53ef\u6eda\u52a8\u5bb9\u5668:\u6811\u91cc\u4e00\u4e2a\u5b57\u4e5f\u6ca1\u6709
        val list = UiElement("@e1", "RecyclerView", "", 0, 0, listOf(0, 0, 999, 999), null, false, false, true)
        assertEquals(TreeCheck(TreeQuality.Unusable, "no_text"), TreeAdequacy.ofTree(shot(listOf(list))))
    }

    @Test fun richTreeIsAdequateButSparseTreeNeedsOcr() {
        assertEquals(TreeCheck(TreeQuality.Adequate), TreeAdequacy.ofTree(shot(rows(8))))
        assertEquals(TreeCheck(null), TreeAdequacy.ofTree(shot(rows(3))))
    }

    @Test fun richNamedTreeIsNotDowngradedByUnlabeledControls() {
        // \u5546\u54c1\u9875:\u5927\u91cf\u5e26\u540d\u5b57\u7684\u6587\u672c(\u6807\u9898/\u4ef7\u683c),\u5c11\u6570\u53ef\u70b9\u63a7\u4ef6\u6ca1\u6709\u540d\u5b57——\u6811\u6587\u5b57\u5df2\u8db3\u591f,\u4e0d\u8be5\u56e0\u65e0\u540d\u63a7\u4ef6\u8f6c OCR
        val rich = (1..65).map { i -> el(i, "\u5546\u54c1$i", listOf(50, 100 + i * 30, 900, 120 + i * 30)) }
        val unnamedButton = el(70, "", listOf(0, 0, 999, 80), clickable = true)
        assertEquals(TreeCheck(TreeQuality.Adequate), TreeAdequacy.ofTree(shot(rich + unnamedButton)))
    }

    @Test fun largeTextlessAreaNeedsOcrUnlessItOnlyBacksNamedElements() {
        val named = rows(8)
        val textNodes = named.map { UiTreeNode("TextView", it.bounds, text = it.name) }
        // \u5c4f\u5e55\u4e0b\u534a\u4e00\u5927\u5757\u6ca1\u6709\u5b57\u7684\u753b\u5e03,\u6709\u540d\u5b57\u7684\u5143\u7d20\u90fd\u5728\u4e0a\u9762
        val canvas = UiTreeNode("View", listOf(0, 600, 999, 999))
        assertEquals(TreeCheck(null), TreeAdequacy.ofTree(shot(named, textNodes + canvas)))
        // \u57ab\u5728\u6574\u5c4f\u4e0b\u9762\u7684\u80cc\u666f\u56fe:\u6709\u540d\u5b57\u7684\u5143\u7d20\u90fd\u843d\u5728\u5b83\u91cc\u9762,\u4e0d\u7b97\u76f2\u533a
        val backdrop = UiTreeNode("ImageView", listOf(0, 0, 999, 999))
        assertEquals(TreeCheck(TreeQuality.Adequate), TreeAdequacy.ofTree(shot(named, listOf(backdrop) + textNodes)))
    }

    // ---- \u8bfb\u5b57\u4e4b\u540e ----

    @Test fun ocrTextOutsideTheTreeDecidesPartialOrAdequate() {
        val unsure = TreeCheck(null)
        assertEquals(TreeCheck(TreeQuality.Partial, "text_outside_tree"), TreeAdequacy.withText(unsure, listOf(line("\u7532", 100), line("\u4e59", 200), line("\u4e19", 300))))
        assertEquals(TreeCheck(TreeQuality.Adequate), TreeAdequacy.withText(unsure, listOf(line("\u7532", 100))))
        // \u6ca1\u8bfb\u5230\u5b57:\u7167\u65e7\u5224\u4e0d\u51c6,\u4e0d\u5199 treeQuality
        assertEquals(unsure, TreeAdequacy.withText(unsure, null))
        // \u6811\u5df2\u7ecf\u5224\u5b9a\u7684\u4e0d\u6539
        val empty = TreeCheck(TreeQuality.Unusable, "empty_elements")
        assertEquals(empty, TreeAdequacy.withText(empty, emptyList()))
    }

    @Test fun legibleDropsMisreadLines() {
        val lines = listOf(
            line("\u5f20\u4e09", 100), line("\u660e\u5929\u89c1", 150), line("12:30", 200), line("Tom", 250), line("OK", 300), line("¥89", 350),
            line("HA3)", 400), line("A", 450), line("・・・", 500), line("(1)", 550), line("5G", 600), line("\u6a21\u7cca\u7684\u5b57", 650, confidence = 0.2f),
        )
        assertEquals(listOf("\u5f20\u4e09", "\u660e\u5929\u89c1", "12:30", "Tom", "OK", "¥89"), VisibleText.legible(lines).map { it.text })
        // \u4ee5\u897f\u6587\u4e3a\u4e3b\u7684\u5c4f\u4e0a,\u77ed\u4e32\u7167\u7559
        assertEquals(listOf("HA3)", "5G", "Settings"), VisibleText.legible(listOf(line("HA3)", 100), line("5G", 200), line("Settings", 300))).map { it.text })
    }

    // ---- \u8bfb\u5c4f\u7ed3\u679c ----

    private class OcrScreen(var elements: List<UiElement>, val lines: List<VisibleTextLine>) : ScreenPort by FakeScreen() {
        var ocrReads = 0
        var shots = 0
        override suspend fun snapshot() = ScreenSnapshot("p1", "com.example", elements, 1080, 2400)
        override suspend fun peek() = snapshot()
        override suspend fun readVisibleText(): List<VisibleTextLine> { ocrReads++; return lines }
        override suspend fun screenshotPng(): ByteArray { shots++; return JvmTestImageOps.encode(108, 240) { _, _ -> 128 } }
    }

    private val chat = listOf(
        VisibleTextLine("\u5f20\u4e09", listOf(200, 100, 400, 140)),
        VisibleTextLine("\u660e\u5929\u89c1", listOf(200, 150, 500, 190)),
        VisibleTextLine("\u674e\u56db", listOf(200, 250, 400, 290)),
        VisibleTextLine("HA3)", listOf(20, 100, 120, 190)),
    )

    private fun JsonObject.s(k: String) = this[k]?.jsonPrimitive?.content

    @Test fun unusableTreeForTextOnlyModelGetsFilteredOcrWithCentersAndHint() = runTest {
        val s = OcrScreen(emptyList(), chat)
        val r = toolDispatcher(s).executeRead(Part.ToolCall("o", "phone_observe", "{}"))
        assertEquals("unusable", r.content.s("treeQuality"))
        assertEquals(Feedback["tree_poor"], r.content.s("hint"))
        val text = r.content["visibleText"]!!.jsonArray.map { it.jsonObject }
        assertEquals(listOf("\u5f20\u4e09", "\u660e\u5929\u89c1", "\u674e\u56db"), text.map { it.s("text") })
        assertEquals(listOf(300, 120), text.first()["center"]!!.jsonArray.map { it.jsonPrimitive.content.toInt() })
        assertNull(r.image)
    }

    @Test fun visionToolsAddFindVisuallyAdvice() = runTest {
        val r = toolDispatcher(OcrScreen(emptyList(), chat), vision = VisionService(says(), JvmTestImageOps))
            .executeRead(Part.ToolCall("o", "phone_observe", "{}"))
        val hint = r.content.s("hint")!!
        assertTrue(hint, hint.startsWith(Feedback["tree_poor"]) && "phone_find_visually" in hint)
    }

    @Test fun adequateTreeSkipsOcr() = runTest {
        val s = OcrScreen(rows(8), chat)
        val r = toolDispatcher(s).executeRead(Part.ToolCall("o", "phone_observe", "{}"))
        assertEquals(0, s.ocrReads)
        assertFalse("visibleText" in r.content)
        assertFalse("treeQuality" in r.content)
        assertFalse("hint" in r.content)
    }

    @Test fun seeingModelGetsScreenshotForUnusableTreeAndStillTheText() = runTest {
        val s = OcrScreen(emptyList(), chat)
        val r = toolDispatcher(s, visionEnabled = true, adaptiveVision = true).executeRead(Part.ToolCall("o", "phone_observe", "{}"))
        assertEquals("empty_elements", r.content.s("imageReason"))
        assertEquals("unusable", r.content.s("treeQuality"))
        assertTrue(r.image != null)
        assertEquals(3, r.content["visibleText"]!!.jsonArray.size)
    }

    @Test fun elementListAndFreshLookReadTextOnDemandWhenTreeIsPoor() = runTest {
        val s = OcrScreen(emptyList(), chat)
        val d = toolDispatcher(s)
        // phone_collect \u9010\u5c4f\u8bfb\u7684\u5c31\u662f list_elements:\u6811\u4e0d\u591f\u7528\u65f6\u7167\u6837\u5e26\u4e0a\u5c4f\u4e0a\u6587\u5b57
        val listed = d.executeRead(Part.ToolCall("l", "phone_list_elements", "{}"))
        assertEquals(3, listed.content["visibleText"]!!.jsonArray.size)
        // \u6838\u67e5\u524d\u518d\u770b\u4e00\u773c\u4e5f\u8bfb\u5c4f\u4e0a\u6587\u5b57
        val fresh = d.evidence().fresh.joinToString("\n") { it.text }
        assertTrue(fresh, "\u660e\u5929\u89c1" in fresh)
        // \u6811\u591f\u7528\u65f6\u4e0d\u8bfb\u5b57
        s.elements = rows(8)
        val before = s.ocrReads
        d.evidence()
        assertEquals(before, s.ocrReads)
    }
}
