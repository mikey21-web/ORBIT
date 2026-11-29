package com.orbit.assistant.core.tool

import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.screen.uistate.ScreenPort
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import com.orbit.assistant.core.screen.uistate.UiElement
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.orbit.assistant.core.assembly.toolDispatcher

/** \u6bcf\u6b21\u8bfb\u5c4f\u6362\u4e00\u5c4f:\u7b2c n \u6b21\u7684\u5143\u7d20\u53eb\u300c\u7b2cn\u5c4f\u300d,\u622a\u56fe\u662f [n]\u3002 */
private class CountingScreen(private val inner: FakeScreen = FakeScreen()) : ScreenPort by inner {
    var n = 0
    var names: (Int) -> String = { "\u7b2c${it}\u5c4f" }
    var protectedAt: Set<Int> = emptySet()
    override suspend fun snapshot(): ScreenSnapshot {
        n++
        val el = UiElement("@e1", "text", names(n), 500, 500, listOf(0, 0, 999, 999), null, false, false, false)
        return ScreenSnapshot("s$n", "com.app$n", listOf(el), 1080, 2400, protected = n in protectedAt)
    }
    override suspend fun screenshotPng() = byteArrayOf(n.toByte())
}

class ToolDispatcherRecallTest {
    private var seq = 0
    private fun call(name: String, args: String = "{}") = Part.ToolCall("r${++seq}", name, args)
    private fun JsonObject.s(k: String) = this[k]!!.jsonPrimitive.content
    private suspend fun ToolDispatcher.recall(vararg ids: Int) = execute(call("view_past_screens", """{"ids":[${ids.joinToString()}]}"""))
    private fun shots(r: ToolExecution) = r.content["screenshots"]!!.jsonArray.map { it.jsonObject }

    @Test fun idsIncrementPerObservation() = runTest {
        val d = toolDispatcher(CountingScreen())
        val ids = (1..3).map { d.execute(call(if (it == 2) "phone_list_elements" else "phone_observe")).content.s("screenshotId").toInt() }
        assertEquals(listOf(1, 2, 3), ids)
        // \u52a8\u4f5c\u4e0d\u5360\u7f16\u53f7
        d.execute(call("phone_tap", """{"x":1,"y":1}"""))
        assertEquals("4", d.execute(call("phone_observe")).content.s("screenshotId"))
    }

    @Test fun keepsLast20() = runTest {
        val d = toolDispatcher(CountingScreen())
        repeat(25) { d.execute(call("phone_observe")) }
        val r = d.recall(5, 6, 25)
        assertEquals(listOf(6, 25), shots(r).map { it["id"]!!.jsonPrimitive.int })
        assertEquals(listOf(5), r.content["missing"]!!.jsonArray.map { it.jsonPrimitive.int })
    }

    @Test fun missingIdsReported() = runTest {
        val d = toolDispatcher(CountingScreen())
        d.execute(call("phone_observe"))
        val r = d.recall(1, 9)
        assertEquals("false", r.content.s("ok"))
        assertEquals(listOf(9), r.content["missing"]!!.jsonArray.map { it.jsonPrimitive.int })
        // \u627e\u4e0d\u5230\u7684\u5386\u53f2\u622a\u56fe\u4e0d\u7b97\u624b\u673a\u64cd\u4f5c\u5931\u8d25
        assertEquals("false", r.content.s("counts_as_failure"))
        assertEquals(1, shots(r).size)
        val all = d.recall(1)
        assertEquals("true", all.content.s("ok")); assertNull(all.content["missing"])
        // \u4e00\u6b21\u90fd\u6ca1\u8bfb\u8fc7\u5c4f(\u8fd8\u6ca1\u5f00 App):\u5168\u90e8\u627e\u4e0d\u5230,\u4e0d\u662f\u5f02\u5e38
        val none = toolDispatcher(CountingScreen()).recall(1)
        assertEquals("false", none.content.s("ok")); assertTrue(shots(none).isEmpty())
    }

    @Test fun textOnlyModelGetsElementsText() = runTest {
        val d = toolDispatcher(CountingScreen(), recordFrames = true)
        d.execute(call("phone_observe"), step = 4); d.execute(call("phone_observe"))
        val r = d.recall(1)
        val s = shots(r).single()
        // step \u662f\u5faa\u73af\u7ed9\u7684\u8f6e\u6b21\u7f16\u53f7(\u548c\u6298\u53e0\u6458\u8981\u7684\u300c\u7b2c N \u6b65\u300d\u4e00\u81f4)
        assertEquals("1", s.s("id")); assertEquals("com.app1", s.s("app")); assertEquals("4", s.s("step"))
        assertFalse(d.keepsRecallImages())
        assertTrue(s.s("elementsText"), "\u7b2c1\u5c4f" in s.s("elementsText"))
        assertTrue(r.images.isEmpty()); assertNull(r.image)
        // \u622a\u5230 6000 \u5b57
        val long = CountingScreen().apply { names = { "\u5b57".repeat(9000) } }
        val dl = toolDispatcher(long)
        dl.execute(call("phone_list_elements"))
        assertTrue(shots(dl.recall(1)).single().s("elementsText").length <= 6000)
    }

    @Test fun visionModelGetsImagesAttached() = runTest {
        val d = toolDispatcher(CountingScreen(), visionEnabled = true)
        repeat(3) { d.execute(call("phone_observe")) }
        val r = d.recall(3, 1)
        assertEquals(2, r.images.size)
        assertArrayEquals(byteArrayOf(3), r.images[0]); assertArrayEquals(byteArrayOf(1), r.images[1])
        assertTrue(shots(r).all { it.s("imageAttached") == "true" && it["elementsText"] == null })
        // \u53ea\u8bfb\u5143\u7d20(phone_list_elements)\u90a3\u6b21\u6ca1\u6709\u622a\u56fe:\u7ed9\u6587\u5b57
        d.execute(call("phone_list_elements"))
        val t = d.recall(4)
        assertTrue(t.images.isEmpty()); assertTrue("\u7b2c4\u5c4f" in shots(t).single().s("elementsText"))
    }

    @Test fun protectedScreenIsHiddenButPaymentScreenCanBeRecalled() = runTest {
        val s = CountingScreen().apply { protectedAt = setOf(1); names = { if (it == 2) "\u786e\u8ba4\u652f\u4ed8 ¥12.00" else "\u7b2c${it}\u5c4f" } }
        val d = toolDispatcher(s, visionEnabled = true, recordFrames = true)
        repeat(3) { d.execute(call("phone_observe")) }
        val r = d.recall(1, 2, 3)
        assertEquals(2, r.images.size); assertArrayEquals(byteArrayOf(3), r.images.last())
        val byId = shots(r).associateBy { it.s("id") }
        assertFalse(byId.getValue("1").containsKey("imageAttached"))
        assertTrue(byId.getValue("2").containsKey("imageAttached"))
    }

    @Test fun badIdsAreBadArgs() = runTest {
        val d = toolDispatcher(CountingScreen())
        d.execute(call("phone_observe"))
        for (a in listOf("[0]", "[-1]", "[1,2,3,4,5,6]", "[]", "[1.5]", "[\"1\"]", "1")) {
            assertEquals(a, "invalid_arguments", d.execute(call("view_past_screens", """{"ids":$a}""")).content.s("error"))
        }
        assertEquals("invalid_arguments", d.execute(call("view_past_screens", "{}")).content.s("error"))
        assertEquals("true", d.execute(call("view_past_screens", """{"ids":[1],"reason":"\u518d\u770b\u4e00\u773c\u4ef7\u683c"}""")).content.s("ok"))
    }

    @Test fun recallImagesKeptOnlyForVisionModel() = runTest {
        val vision = toolDispatcher(CountingScreen(), visionEnabled = true)
        vision.execute(call("phone_observe"))
        assertTrue(vision.keepsRecallImages())
        val text = toolDispatcher(CountingScreen(), recordFrames = true)
        text.execute(call("phone_observe"))
        assertFalse(text.keepsRecallImages())
    }

    @Test fun alwaysOffered() {
        assertTrue("view_past_screens" in toolDispatcher(FakeScreen()).definitions().map { it.name })
        assertFalse(isWritingTool("view_past_screens", JsonObject(emptyMap())))
    }
}
