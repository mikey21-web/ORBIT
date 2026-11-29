package com.orbit.assistant.core.screen.uistate

import com.orbit.assistant.core.screen.visual.FrameChange
import com.orbit.assistant.core.tool.Verb
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** \u52a8\u4f5c\u6548\u679c\u6309\u524d\u540e\u4e24\u5c4f(\u5143\u7d20\u8868 + \u753b\u9762)\u5224:\u7ed3\u6784\u5dee\u5f02\u7684\u5206\u7c7b\u3001\u8f93\u5165\u8bfb\u56de\u3001\u6362\u5730\u65b9\u3002\u5c4f\u5e55\u53d6\u81ea\u771f\u5b9e\u8fd0\u884c\u91cc\u5e38\u89c1\u7684\u51e0\u79cd\u754c\u9762\u3002 */
class ActionEffectTest {
    private var n = 0
    private fun el(name: String, b: List<Int>, role: String = "text", editable: Boolean = false, focused: Boolean = false,
                   hint: Boolean = false, secret: Boolean = false, id: String? = null, states: Set<String> = emptySet()) =
        UiElement("@e${++n}", role, name, 0, 0, b, id, clickable = true, editable = editable, scrollable = false,
            hint = hint, focused = focused, secret = secret, states = states)

    private fun screen(pkg: String, vararg e: UiElement, web: WebInfo? = null) = ScreenSnapshot("s${++n}", pkg, e.toList(), 1080, 2400, web = web)

    /** \u8bbe\u7f6e\u4e3b\u9875:\u4e00\u5217\u6761\u76ee\u3002 */
    private fun settings(offset: Int = 0, vararg names: String = arrayOf("\u7f51\u7edc\u548c\u4e92\u8054\u7f51", "\u5df2\u8fde\u63a5\u7684\u8bbe\u5907", "\u5e94\u7528", "\u901a\u77e5", "\u7535\u6c60", "\u5b58\u50a8", "\u58f0\u97f3", "\u663e\u793a")) =
        screen("com.android.settings", *names.mapIndexed { i, s -> el(s, listOf(0, 100 + i * 100 - offset, 999, 180 + i * 100 - offset), id = "android:id/title") }.toTypedArray())

    private fun classify(verb: Verb, b: ScreenSnapshot, a: ScreenSnapshot, changed: Boolean? = null, frame: FrameChange? = null,
                         target: UiElement? = null, typed: String? = null, pressedEnter: Boolean = false, secret: Boolean = false, verified: Boolean = false,
                         loading: Boolean = false) =
        ActionEffect.classify(verb, b, a, PortFacts(changed, verified = verified, loading = loading), frame, target, typed, pressedEnter, secret)!!

    @Test fun identicalScreensAreNoEffect() {
        val e = classify(Verb.Tap, settings(), settings())
        assertEquals(EffectKind.NoEffect, e.kind)
        assertTrue(e.diff!!.none)
        assertEquals("no_effect", e.toJson()["kind"]!!.jsonPrimitive.content)
    }

    @Test fun openingASubPageIsDone() {
        val sub = screen("com.android.settings", el("\u7535\u6c60", listOf(0, 50, 999, 120)), el("\u7535\u6c60\u7528\u91cf", listOf(0, 200, 999, 260)),
            el("\u7701\u7535\u6a21\u5f0f", listOf(0, 300, 999, 360)), el("\u7535\u6c60\u767e\u5206\u6bd4", listOf(0, 400, 999, 460)))
        val e = classify(Verb.Tap, settings(), sub)
        assertEquals(EffectKind.Done, e.kind)
        assertTrue(e.diff!!.added >= 3 && e.diff!!.removed >= 3)
    }

    @Test fun scrollingMovesTheSameItems() {
        val e = classify(Verb.Scroll, settings(), settings(offset = 300))
        assertEquals(EffectKind.Done, e.kind)
        assertEquals(8, e.diff!!.moved)
        assertEquals(0, e.diff!!.added)
    }

    @Test fun onlyFocusMovingIsASmallChange() {
        val f = listOf(0, 100, 999, 180)
        val before = screen("com.shop", el("\u641c\u7d22", f, "edit", editable = true, hint = true, id = "q"), el("\u63a8\u8350", listOf(0, 300, 999, 400)))
        val after = screen("com.shop", el("\u641c\u7d22", f, "edit", editable = true, hint = true, focused = true, id = "q"), el("\u63a8\u8350", listOf(0, 300, 999, 400)))
        val e = classify(Verb.Tap, before, after)
        assertEquals(EffectKind.SmallChange, e.kind)
        assertTrue(e.diff!!.focusMoved)
    }

    @Test fun oneElementTogglingIsASmallChangeNotDone() {
        val before = settings(0, "\u84dd\u7259", "\u5df2\u5173\u95ed", "\u914d\u5bf9\u65b0\u8bbe\u5907")
        val after = settings(0, "\u84dd\u7259", "\u5df2\u5f00\u542f", "\u914d\u5bf9\u65b0\u8bbe\u5907")
        assertEquals(EffectKind.SmallChange, classify(Verb.Tap, before, after).kind)
    }

    @Test fun anotherAppInFrontIsPlaceChangedWithAppDetail() {
        val e = classify(Verb.Tap, settings(), screen("com.android.permissioncontroller", el("\u5141\u8bb8", listOf(0, 0, 10, 10))))
        assertEquals(EffectKind.PlaceChanged, e.kind)
        val j = e.toJson()
        assertEquals("place_changed", j["kind"]!!.jsonPrimitive.content)
        assertEquals("com.android.permissioncontroller", j["to"]!!.jsonPrimitive.content)
        assertEquals("com.android.permissioncontroller", j["app"]!!.jsonObject["package"]!!.jsonPrimitive.content)
    }

    @Test fun newAddressIsPlaceChangedWithWebDetailButAnchorIsNot() {
        val list = screen("shop.example.com", el("\u5546\u54c1\u4e00", listOf(0, 0, 999, 100)), web = WebInfo("https://shop.example.com/list", "\u5217\u8868", "t1", 200))
        val item = screen("shop.example.com", el("\u52a0\u5165\u8d2d\u7269\u8f66", listOf(0, 0, 999, 100)), web = WebInfo("https://shop.example.com/item/1", "\u5546\u54c1\u4e00", "t1", 200))
        val e = classify(Verb.Tap, list, item)
        assertEquals(EffectKind.PlaceChanged, e.kind)
        assertEquals("https://shop.example.com/item/1", e.toJson()["web"]!!.jsonObject["url"]!!.jsonPrimitive.content)
        // \u53ea\u6362\u4e86 # \u4e4b\u540e:\u540c\u4e00\u9875,\u6309\u7ed3\u6784\u5224
        val anchored = list.copy(web = list.web!!.copy(url = "https://shop.example.com/list#reviews"))
        assertEquals(EffectKind.NoEffect, classify(Verb.Tap, list, anchored).kind)
    }

    @Test fun typedTextIsReadBackFromTheField() {
        val f = listOf(0, 100, 999, 180)
        val field = el("\u641c\u7d22\u5546\u54c1", f, "edit", editable = true, hint = true, focused = true, id = "q")
        val before = screen("com.shop", field)
        val landed = screen("com.shop", el("\u5496\u5561\u8c46", f, "edit", editable = true, focused = true, id = "q"))
        val ok = classify(Verb.TypeText, before, landed, target = field, typed = "\u5496\u5561\u8c46")
        assertEquals(EffectKind.Done, ok.kind)
        assertEquals(Readback("\u5496\u5561\u8c46", secret = false, matches = true), ok.readback)
        assertEquals(1, ok.diff!!.edited)
        // \u6846\u91cc\u53d8\u6210\u4e86\u522b\u7684(\u88ab App \u6539\u5199\u3001\u622a\u65ad):\u8bfb\u56de\u4e0d\u4e00\u81f4,\u8981\u770b\u4e00\u773c
        val other = classify(Verb.TypeText, before, screen("com.shop", el("\u5496\u5561", f, "edit", editable = true, focused = true, id = "q")), target = field, typed = "\u5496\u5561\u8c46")
        assertEquals(EffectKind.SmallChange, other.kind)
        assertFalse(other.readback!!.matches)
        assertEquals("\u5496\u5561", other.toJson()["readback"]!!.jsonPrimitive.content)
        // \u4ec0\u4e48\u90fd\u6ca1\u8fdb\u53bb
        val nothing = classify(Verb.TypeText, before, before, target = field, typed = "\u5496\u5561\u8c46")
        assertEquals(EffectKind.NoEffect, nothing.kind)
        // \u53f7\u7801\u5206\u7ec4\u7684\u7a7a\u683c\u4e0d\u7b97\u4e0d\u4e00\u81f4
        val spaced = classify(Verb.TypeText, before, screen("com.shop", el("138 0000 0000", f, "edit", editable = true, focused = true, id = "q")), target = field, typed = "13800000000")
        assertTrue(spaced.readback!!.matches)
    }

    @Test fun secretFieldsAreNeverReadBack() {
        val f = listOf(0, 100, 999, 180)
        val pw = el("", f, "edit", editable = true, focused = true, secret = true, id = "pw")
        val after = screen("com.bank", el("••••••", f, "edit", editable = true, focused = true, secret = true, id = "pw"))
        val e = classify(Verb.TypeText, screen("com.bank", pw), after, target = pw, typed = "pw123456", secret = true)
        assertEquals(ActionEffect.HIDDEN, e.toJson()["readback"]!!.jsonPrimitive.content)
        assertFalse("pw123456" in e.toJson().toString())
    }

    @Test fun portVerifiedTypingIsDoneWhenTheFieldIsNotInTheTree() {
        val s = screen("com.x", el("\u6807\u9898", listOf(0, 0, 999, 100)))
        assertEquals(EffectKind.Done, classify(Verb.TypeText, s, s, typed = "hi", verified = true).kind)
        assertEquals(EffectKind.NoEffect, classify(Verb.TypeText, s, s, typed = "hi").kind)
    }

    @Test fun afterEnterTheFieldIsNotReadBack() {
        val f = listOf(0, 100, 999, 180)
        val field = el("\u641c\u7d22", f, "edit", editable = true, hint = true, focused = true, id = "q")
        val results = screen("com.shop", el("\u641c\u7d22", f, "edit", editable = true, hint = true, id = "q"), *(1..6).map { el("\u7ed3\u679c$it", listOf(0, 200 + it * 100, 999, 280 + it * 100)) }.toTypedArray())
        val e = classify(Verb.TypeText, screen("com.shop", field), results, target = field, typed = "\u5496\u5561", pressedEnter = true)
        assertNull(e.readback)
        assertEquals(EffectKind.Done, e.kind)
    }

    @Test fun clearedFieldReadsBackEmpty() {
        val f = listOf(0, 100, 999, 180)
        val full = el("\u65e7\u7684\u5b57", f, "edit", editable = true, focused = true, id = "q")
        val e = classify(Verb.ClearText, screen("com.x", full), screen("com.x", el("\u641c\u7d22", f, "edit", editable = true, hint = true, focused = true, id = "q")), target = full)
        assertEquals(EffectKind.Done, e.kind)
        assertEquals("", e.readback!!.text)
    }

    @Test fun frameDecidesWhenTheTreeSaysNothing() {
        val s = settings()
        // \u753b\u9762\u5728\u76ee\u6807\u5904\u53d8\u4e86\u4e00\u5757(\u5f00\u5173\u3001\u6d9f\u6f2a\u4e4b\u540e\u7684\u72b6\u6001):\u5c0f\u53d8\u5316
        assertEquals(EffectKind.SmallChange, classify(Verb.Tap, s, s, frame = FrameChange(0.02, 0.4)).kind)
        // \u53ea\u6709\u753b\u9762\u5728\u52a8\u800c\u5143\u7d20\u8868\u6ca1\u53d8:\u6700\u591a\u7b97\u5c0f\u53d8\u5316(\u89c6\u9891\u3001\u52a8\u753b\u4e0d\u5f53\u6210\u300c\u505a\u6210\u4e86\u300d)
        assertEquals(EffectKind.SmallChange, classify(Verb.Tap, s, s, frame = FrameChange(0.6, 0.6)).kind)
        // \u81ea\u7ed8\u754c\u9762(\u51e0\u4e4e\u6ca1\u6709\u5143\u7d20):\u5927\u9762\u79ef\u53d8\u4e86\u7b97\u505a\u6210\u4e86
        val drawn = screen("com.game")
        assertEquals(EffectKind.Done, classify(Verb.Tap, drawn, drawn, frame = FrameChange(0.6, null)).kind)
        assertEquals(EffectKind.NoEffect, classify(Verb.Tap, drawn, drawn, frame = FrameChange(0.0, 0.0)).kind)
    }

    @Test fun withoutTheBeforeScreenOnlyThePortAndFrameDecide() {
        val a = settings()
        assertEquals(EffectKind.NoEffect, ActionEffect.classify(Verb.Tap, null, a, PortFacts(changed = false), null)!!.kind)
        assertEquals(EffectKind.SmallChange, ActionEffect.classify(Verb.Tap, null, a, PortFacts(changed = true), null)!!.kind)
        assertNull(ActionEffect.classify(Verb.Tap, null, a, PortFacts(), null))
    }

    /** \u5f00\u5173\u4e00\u62e8:\u540d\u5b57\u3001\u4f4d\u7f6e\u90fd\u6ca1\u53d8,\u53ea\u6709\u63a7\u4ef6\u72b6\u6001\u53d8\u4e86\u3002 */
    @Test fun toggledSwitchIsSeenFromItsState() {
        val off = screen("com.android.settings", el("WLAN", listOf(0, 100, 999, 180), "Switch", id = "android:id/switch_widget"), el("\u5df2\u4fdd\u5b58\u7684\u7f51\u7edc", listOf(0, 300, 999, 380)))
        val on = screen("com.android.settings", el("WLAN", listOf(0, 100, 999, 180), "Switch", id = "android:id/switch_widget", states = setOf(UiStates.CHECKED)), el("\u5df2\u4fdd\u5b58\u7684\u7f51\u7edc", listOf(0, 300, 999, 380)))
        val e = classify(Verb.Tap, off, on)
        assertEquals(EffectKind.SmallChange, e.kind)
        assertEquals(1, e.diff!!.toggled)
        assertEquals(1, e.toJson()["toggled"]!!.jsonPrimitive.content.toInt())
    }

    /** \u62ff\u4e0d\u51c6\u65f6\u4e0d\u8bf4\u6ca1\u6548\u679c:\u7aef\u53e3\u6838\u5b9e\u5230\u53d8\u4e86,\u7ed3\u6784\u4e0a\u53c8\u770b\u4e0d\u51fa,\u81f3\u5c11\u662f\u5c0f\u53d8\u5316\u3002 */
    @Test fun portSaysChangedNeverReadsAsNoEffect() {
        val s = settings()
        assertEquals(EffectKind.SmallChange, classify(Verb.Tap, s, s, changed = true).kind)
        assertEquals(EffectKind.SmallChange, classify(Verb.Tap, s, s, changed = true, frame = FrameChange(0.0, 0.0)).kind)
    }

    @Test fun stillLoadingIsSmallChangeNotNoEffect() {
        val s = settings()
        val e = classify(Verb.Tap, s, s, loading = true)
        assertEquals(EffectKind.SmallChange, e.kind)
        assertTrue(e.loading)
        assertEquals(true, e.toJson()["mayStillBeLoading"]!!.jsonPrimitive.content.toBoolean())
        // \u754c\u9762\u4e0a\u6709\u8fdb\u5ea6\u6761
        val spinning = screen("com.shop", el("\u52a0\u8f7d\u4e2d", listOf(400, 400, 600, 600), "ProgressBar"))
        assertTrue(classify(Verb.Tap, spinning, spinning).loading)
        // \u8bfb\u7684\u65f6\u5019\u754c\u9762\u8fd8\u5728\u52a8
        assertEquals(EffectKind.SmallChange, classify(Verb.Tap, s, s.copy(changedDuringRead = true)).kind)
    }
}
