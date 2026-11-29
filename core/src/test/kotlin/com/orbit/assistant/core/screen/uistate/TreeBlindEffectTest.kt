package com.orbit.assistant.core.screen.uistate

import com.orbit.assistant.core.prompt.Feedback
import com.orbit.assistant.core.tool.Verb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** \u6811\u8bfb\u4e0d\u51fa\u70b9\u7684\u90a3\u4e00\u5904\u65f6,\u770b\u4e0d\u51fa\u53d8\u5316\u7167\u5b9e\u8bf4\u300c\u770b\u4e0d\u51fa\u300d,\u4e0d\u8bf4\u300c\u591a\u534a\u6ca1\u70b9\u4e0a\u300d;\u79cd\u7c7b\u4ecd\u662f no_effect\u3002 */
class TreeBlindEffectTest {
    private val button = UiElement("@e1", "button", "\u8bbe\u7f6e", 500, 100, listOf(400, 50, 600, 150), null, true, false, false)
    private val before = ScreenSnapshot("s1", "com.example.chat", listOf(button), 1080, 2400)
    private val onButton = listOf(480, 80, 520, 120)
    private val offTree = listOf(480, 880, 520, 920)

    @Test fun unusableTreeIsBlindForTapsAndGestures() {
        assertTrue(ActionEffect.treeBlind(Verb.Tap, TreeQuality.Unusable, before, null, offTree))
        assertTrue(ActionEffect.treeBlind(Verb.Tap, TreeQuality.Unusable, before, button, null))
        assertTrue(ActionEffect.treeBlind(Verb.PhoneGesture, TreeQuality.Unusable, before, null, null))
        // \u8fd4\u56de\u3001\u6ed1\u52a8\u3001\u6309\u952e\u770b\u4e0d\u51fa\u53d8\u5316\u53e6\u6709\u8bf4\u6cd5
        assertFalse(ActionEffect.treeBlind(Verb.Back, TreeQuality.Unusable, before, null, null))
        assertFalse(ActionEffect.treeBlind(Verb.Swipe, TreeQuality.Unusable, before, null, offTree))
    }

    @Test fun partialTreeIsBlindOnlyOffItsElements() {
        assertTrue(ActionEffect.treeBlind(Verb.Tap, TreeQuality.Partial, before, null, offTree))
        assertFalse(ActionEffect.treeBlind(Verb.Tap, TreeQuality.Partial, before, null, onButton))
        assertFalse(ActionEffect.treeBlind(Verb.Tap, TreeQuality.Partial, before, button, onButton))
    }

    @Test fun adequateOrUnknownTreeKeepsTheUsualVerdict() {
        assertFalse(ActionEffect.treeBlind(Verb.Tap, TreeQuality.Adequate, before, null, offTree))
        assertFalse(ActionEffect.treeBlind(Verb.Tap, null, before, null, offTree))
    }

    @Test fun hintFollowsTheFlagAndKindStaysNoEffect() {
        val plain = ActionEffect(EffectKind.NoEffect)
        assertEquals(Feedback["effect.no_effect"], EffectFeedback.hint(plain, Verb.Tap, portSwitched = false))
        val blind = plain.copy(treeBlind = true)
        assertEquals(Feedback["effect.no_visible_change"], EffectFeedback.hint(blind, Verb.Tap, portSwitched = false))
        assertEquals("no_effect", blind.toJson()["kind"].toString().trim('"'))
        assertEquals("true", blind.toJson()["treeBlind"].toString())
        assertFalse("treeBlind" in plain.toJson())
    }
}
